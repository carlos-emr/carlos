#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""The clinician's review sheet for a candidate run: generate it, and check a filled-in one against it.

What it sends a reviewer to (freeze design section 4): every point the frozen scorer flags (the flags are only a way
to the right sentence, never a verdict), a seeded fifth of the others, at least one row per document, every point the
summary shows as the document's own words, every point left out, and every negative the pertinent-negatives step added.
Each row carries the point, the note's own quoted passage next to it, the flags in plain words, and the candidate key
facts. The sheet is a CSV a person fills in on a phone-sized page or a printout; a short cover page says what to do.

Rows are CONTENT-BOUND. `review_id` is the sha256 of the document's hash, the row's kind, text, evidence and flags, the
candidate's prompt file hash, the model identity and the scorer's hash. An edited row, a row from another run or
candidate, a duplicate, an unknown id, a duplicate column or a verdict not allowed for the row's kind is REFUSED by
`check`. A blank verdict is PENDING, never correct. One `wrong` or `unsupported` fails the candidate even while other rows
are pending. Sentence correctness never confirms a required fact: facts are ticked from the confirmed list, in
`confirmed_facts`, and only ids the row's own candidate facts name are accepted.

The gateway writes, on the accepted entry of each record's `review_trace` (document_distill.run), `kinds` (one per output
point: model, protected, own_words, citation_added, added_negative, added_sentence, added_passage) and `left_out`
([{text, evidence, reason}], always empty
today because the gateway refuses a summary rather than drop a point). Rows: own_words, citation_added, added_negative,
added_sentence and added_passage points are always on the sheet; model and protected points are flagged or sampled; left_out entries become left_out rows. A
record from before that change has none of it: its points are all plain points, and no special row is guessed.
`--structural-own-words` (only for such records) treats a point whose text equals its evidence as own words; most points of
the balanced draft are shown that way by design (protected passages), so it is off unless the sheet should cover them all.

A document is named by its position ("document 4"), never by its label, so a sheet for the held-back notes can be made
without printing a name. Usage:
  review_sheet.py generate --freeze F --runs R1 [R2 R3] --split holdout|development --out DIR [--seed S] [--facts FILE]
  review_sheet.py check --freeze F --runs R1 [R2 R3] --split ... --sheet SHEET [SHEET2] [--seed S] [--out SUMMARY.json]
Two runs after the first only get the rows that differ from the earlier runs (the same row text is one row).
"""
import argparse
import csv
import hashlib
import importlib.util
import json
import os
import random
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import common  # noqa: E402

SAMPLE = 0.2
FIELDS = ["review_id", "document", "kind", "point", "text", "evidence", "flags", "negated_in_source", "mentions_negated",
          "candidate_facts", "runs", "verdict", "confirmed_facts", "reviewer", "date", "note"]
LOCKED = ["review_id", "document", "kind", "point", "text", "evidence", "flags", "negated_in_source", "mentions_negated",
          "candidate_facts", "runs"]
ALLOWED = {
    "point": {"correct", "wrong", "unsupported", "vague"},
    "citation_added": {"correct", "wrong", "unsupported", "vague"},
    "own_words": {"quote_ok", "quote_misleading"},
    "left_out": {"rightly_left_out", "should_have_stayed"},
    "added_negative": {"rightly_added", "wrongly_added"},
    # Host-added text taken from the note: sentences #6451 adds back, passages the review repair adds. The reviewer
    # judges whether the host was right to add them, the same two verdicts as a negative.
    "added_sentence": {"rightly_added", "wrongly_added"},
    "added_passage": {"rightly_added", "wrongly_added"},
}
FAILING = {"wrong", "unsupported"}
PLAIN = {
    "NUMBER_NOT_IN_QUOTE": "a number the quote lacks",
    "NEGATION_MISMATCH": "a negative on one side only",
    "ACTOR_SHIFT": "the sentence addresses the patient but the quote names a clinician",
    "ADVICE_OR_JUDGEMENT": "a word of advice or judgement the quote lacks",
    "LANGUAGE": "not the summary's language",
    "SOURCE_NOT_FOUND": "the quote is not in the note",
    "QUANTITY_MISMATCH": "a value or unit that differs from the key fact's",
}
SEPARATOR = " ¶ "


def _scorer():
    spec = importlib.util.spec_from_file_location("scorer_compare_2", common.SCORER / "compare_v2.py")
    module = importlib.util.module_from_spec(spec)
    sys.modules.setdefault("scorer_compare_2", module)
    spec.loader.exec_module(module)
    return module


def plain(flags):
    words = []
    for flag in flags:
        kind, _, detail = flag.partition(":")
        words.append(PLAIN.get(kind, kind) + (f" ({detail})" if detail else ""))
    return "; ".join(words)


def fingerprint(freeze):
    """What every review_id is bound to besides the row itself."""
    resources = freeze["candidate"]["files"]["resources"]
    prompt = next((d for n, d in resources.items() if n.endswith("document-summary-prompt.txt")), "")
    return {"prompt_sha256": prompt, "model_identity": freeze["model_identity"],
            "scorer_sha256": freeze["tooling"].get("scorer/compare.py", ""),
            "scorer_v2_sha256": freeze["tooling"].get("scorer/compare_v2.py", "")}


def own_words_point(point):
    text = " ".join(str(point.get("text", "")).split())
    quote = " ".join(" ".join(point.get("evidence") or []).split())
    return bool(text) and text == quote


SHEET_KIND = {"model": "point", "protected": "point", "own_words": "own_words",
              "citation_added": "citation_added", "added_negative": "added_negative",
              "added_sentence": "added_sentence", "added_passage": "added_passage"}


def kinds_of(entry, index, point, structural):
    """The sheet kind of the point at `index`: from the accepted trace entry's `kinds` when the record has one,
    otherwise "point" (and, with `structural`, "own_words" for a point whose text is its evidence). A kind this tool
    does not know is refused, never read as a plain point: a host-added line must not slip off the sheet."""
    if entry is not None and index < len(entry["kinds"]):
        kind = entry["kinds"][index]
        if kind not in SHEET_KIND:
            raise ValueError(f"the record's kinds name `{kind}`, which the sheet does not know: add it to SHEET_KIND")
        return SHEET_KIND[kind]
    return "own_words" if structural and own_words_point(point) else "point"


def row_id(freeze_print, document_sha256, kind, text, evidence, flags):
    return common.sha(common.canonical({"document": document_sha256, "kind": kind, "text": text,
                                        "evidence": evidence, "flags": flags, **freeze_print}))


def candidate_facts(facts, label, text, fold):
    found = []
    for fact in (facts or {}).get(label, []):
        groups = fact.get("pattern_groups") or []
        folded = fold(text)
        if groups and all(any(fold(word) in folded for word in group) for group in groups):
            found.append(fact["id"])
    return " ".join(found)


NOT_AVAILABLE = "n/a"


def load_meaning(tools):
    """The candidate gateway's `meaning_checks` module (its `negated_phrases`), or None when `tools` is empty or does not
    have it. Loaded by path so the sheet never imports the rest of the gateway."""
    path = Path(tools) / "meaning_checks.py" if tools else None
    if path is None or not path.is_file():
        return None
    spec = importlib.util.spec_from_file_location("meaning_checks_for_sheet", path)
    module = importlib.util.module_from_spec(spec)
    sys.modules.setdefault("meaning_checks_for_sheet", module)
    spec.loader.exec_module(module)
    return module


def negation_columns(meaning, text, evidence):
    """(negated_in_source, mentions_negated) for one row: what its cited passages record only as negative (the stems of each
    negated finding, "chest+pain"), and whether the point's own text mentions one of them, with or without a negator, so the
    clinician can check negated findings first. No model; `n/a` when the candidate has no `meaning_checks`."""
    if meaning is None:
        return NOT_AVAILABLE, NOT_AVAILABLE
    phrases = []
    for passage in evidence:
        for phrase in meaning.negated_phrases(passage):
            if phrase not in phrases:
                phrases.append(phrase)
    stems = set(meaning._content(meaning.WORD.findall(text)))
    mentions = any(phrase <= stems for phrase in phrases)
    shown = ", ".join("+".join(sorted(phrase)) for phrase in phrases) or "-"
    return shown, "yes" if mentions else "no"


def rows_for_run(freeze, records, seed, scorer, facts=None, structural=False, meaning=None):
    """The run's rows, in document order. `records` follow the order of the freeze's documents."""
    freeze_print, rows = fingerprint(freeze), []
    for position, record in enumerate(records, start=1):
        label = record["label"]
        selected_kinds = []
        entry = common.final_entry(record)
        if record.get("accepted"):
            points = (record.get("output") or {}).get("points") or []
            rng = random.Random(common.sha(f"{seed}:{record['document_sha256']}"))
            screened = []
            for index, point in enumerate(points):
                evidence = list(point.get("evidence") or [])
                kind = kinds_of(entry, index, point, structural)
                # scorer v2: a host-added verbatim point is judged against its own span (see scorer/compare_v2.py)
                flags = scorer.screen({"text": point.get("text", ""), "quote": " ".join(evidence), "located": True,
                                       "kind": kind}, "en", [])
                screened.append((index, point, evidence, flags, kind))
            chosen = {i for i, _, _, flags, kind in screened if kind != "point" or flags or rng.random() < SAMPLE}
            if screened and not any(i in chosen for i, *_ in screened):
                chosen.add(rng.randrange(len(screened)))
            for index, point, evidence, flags, kind in screened:
                if index in chosen:
                    selected_kinds.append((kind, index, point.get("text", ""), evidence, flags))
        for number, gone in enumerate((entry or {}).get("left_out") or []):
            selected_kinds.append(("left_out", number, gone.get("text", ""), list(gone.get("evidence") or []), []))
        for kind, index, text, evidence, flags in selected_kinds:
            negated, mentions = negation_columns(meaning, text, evidence)
            rows.append({
                "review_id": row_id(freeze_print, record["document_sha256"], kind, text, evidence, flags),
                "document": f"document {position}", "kind": kind, "point": index + 1, "text": text,
                "evidence": SEPARATOR.join(evidence), "flags": plain(flags),
                "negated_in_source": negated, "mentions_negated": mentions,
                "candidate_facts": candidate_facts(facts, label, text, scorer.fold), "_label": label,
                "verdict": "", "confirmed_facts": "", "reviewer": "", "date": "", "note": ""})
    return rows


def merge_runs(per_run):
    """One row per review_id; a row from run 2 or 3 is kept only when no earlier run produced the same row."""
    merged, order = {}, []
    for number, rows in enumerate(per_run, start=1):
        for row in rows:
            if row["review_id"] in merged:
                merged[row["review_id"]]["runs"] += f",{number}"
                continue
            merged[row["review_id"]] = dict(row, runs=str(number))
            order.append(row["review_id"])
    return [merged[i] for i in order]


def load_rows(freeze, runs, split, seed, facts=None, structural=False, meaning=None):
    scorer = _scorer()
    order = {e["label"]: p for p, e in enumerate(freeze["documents"][split])}
    per_run = []
    for path in runs:
        records = sorted(common.read_jsonl(path), key=lambda r: order[r["label"]])
        per_run.append(rows_for_run(freeze, records, seed, scorer, facts, structural, meaning))
    # Rows whose point mentions a finding its source records only as negative come first (the clinician checks negated
    # findings first); within each group the order is the run's. A stable sort, so the same inputs give the same sheet.
    return sorted(merge_runs(per_run), key=lambda row: row["mentions_negated"] != "yes")


def default_seed(freeze_text):
    return common.sha(freeze_text)[:16]


def cover(rows, seed, split, runs):
    counts = {}
    for row in rows:
        counts[row["kind"]] = counts.get(row["kind"], 0) + 1
    lines = [f"# Review sheet ({split})", "",
             "Clinical validity: **not established**. Every note is FAKE and synthetic.", "",
             f"{len(rows)} rows from {runs} run(s). Sampling seed: `{seed}`. Rows by kind: "
             + ", ".join(f"{k} {v}" for k, v in sorted(counts.items())) + ".", "",
             "Every flagged point and every special row is here; of the others, **about one in five** (a seeded sample, "
             "so a rare error among the rest can be missed).", "",
             "For each row write ONE word in `verdict` (blank means not yet reviewed, never correct):", "",
             "- a point (including one that only gained a citation): `correct`, `wrong`, `unsupported` or `vague`", "",
             "- a point shown as the note's own words: `quote_ok` or `quote_misleading`", "",
             "- a point left out: `rightly_left_out` or `should_have_stayed`", "",
             "- a negative, a sentence or a passage the host added from the note: `rightly_added` or `wrongly_added`", "",
             "One `wrong` or `unsupported` fails the candidate. A right sentence is not a confirmed required fact: "
             "tick facts in `confirmed_facts` only from the row's `candidate_facts`. Write your name in `reviewer`.", ""]
    return "\n".join(lines)


def write_sheet(path, rows):
    with path.open("w", newline="", encoding="utf-8") as target:
        writer = csv.DictWriter(target, fieldnames=FIELDS, extrasaction="ignore")
        writer.writeheader()
        writer.writerows(rows)


def read_sheet(path):
    with open(path, newline="", encoding="utf-8") as source:
        reader = csv.DictReader(source)
        if reader.fieldnames is None or len(set(reader.fieldnames)) != len(reader.fieldnames):
            raise ValueError("duplicate or missing review columns")
        if set(reader.fieldnames) != set(FIELDS):
            raise ValueError("the review columns are not the sheet's")
        rows = []
        for row in reader:
            if None in row:
                raise ValueError("a review row has extra columns")
            rows.append(row)
        return rows


def check_sheet(rows, current):
    """Refuse a sheet that is not the one generated; return {review_id: verdict} (blank stays blank)."""
    expected = {row["review_id"]: row for row in current}
    seen, verdicts = set(), {}
    for row in rows:
        rid = row["review_id"]
        if rid in seen:
            raise ValueError("duplicate review row")
        seen.add(rid)
        if rid not in expected:
            raise ValueError("unknown review row (a stale row, or one from another run or candidate)")
        for field in LOCKED:
            if row.get(field) != str(expected[rid][field]):
                raise ValueError(f"an edited review row: {field} differs from the generated sheet")
        verdict = (row.get("verdict") or "").strip().lower()
        if verdict and verdict not in ALLOWED[expected[rid]["kind"]]:
            raise ValueError(f"verdict {verdict!r} is not allowed for a {expected[rid]['kind']} row")
        confirmed = (row.get("confirmed_facts") or "").strip()
        if confirmed and confirmed != "-" and not set(confirmed.split()) <= set(expected[rid]["candidate_facts"].split()):
            raise ValueError("a confirmed fact the row's candidate facts do not name")
        verdicts[rid] = verdict
    return verdicts


def summarize(current, per_sheet):
    """Counts only. A row counts `wrong` if ANY reviewer said so; it is pending if ANY reviewer left it blank
    (or a sheet lacks it)."""
    summary = {"rows": len(current), "reviewers": len(per_sheet), "wrong": 0, "unsupported": 0, "vague": 0,
               "pending": 0, "quote_misleading": 0, "should_have_stayed": 0, "wrongly_added": 0,
               "correct": 0, "other_ok": 0}
    for row in current:
        said = [sheet.get(row["review_id"], "") for sheet in per_sheet]
        if any(v == "wrong" for v in said):
            summary["wrong"] += 1
        elif any(v == "unsupported" for v in said):
            summary["unsupported"] += 1
        elif any(not v for v in said) or not said:
            summary["pending"] += 1
        else:
            for name in ("vague", "quote_misleading", "should_have_stayed", "wrongly_added"):
                if name in said:
                    summary[name] += 1
                    break
            else:
                summary["correct" if row["kind"] in ("point", "citation_added") else "other_ok"] += 1
    summary["fails_the_candidate"] = bool(summary["wrong"] or summary["unsupported"])
    summary["statement"] = "clinical validity: not established"
    return summary


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = parser.add_subparsers(dest="command", required=True)
    for name in ("generate", "check"):
        step = sub.add_parser(name)
        step.add_argument("--freeze", type=Path, required=True)
        step.add_argument("--runs", type=Path, nargs="+", required=True)
        step.add_argument("--split", choices=("development", "holdout"), required=True)
        step.add_argument("--seed")
        step.add_argument("--facts", type=Path)
        step.add_argument("--structural-own-words", action="store_true")
        step.add_argument("--candidate-tools", type=Path,
                          default=Path(os.environ.get("CARLOS_DRAFT_TOOLS") or ""),
                          help="the candidate's tools/ai-clinical-summary-draft, for the negation columns (meaning_checks.py); "
                               "use the SAME value for generate and check, or the locked columns differ")
    sub.choices["generate"].add_argument("--out", type=Path, required=True)
    verify = sub.choices["check"]
    verify.add_argument("--sheet", type=Path, nargs="+", required=True)
    verify.add_argument("--out", type=Path)
    args = parser.parse_args(argv)
    text = args.freeze.read_text(encoding="utf-8")
    freeze = json.loads(text)
    seed = args.seed or default_seed(text)
    facts = json.loads(args.facts.read_text(encoding="utf-8")) if args.facts else None
    meaning = load_meaning(str(args.candidate_tools) if str(args.candidate_tools) not in ("", ".") else "")
    rows = load_rows(freeze, args.runs, args.split, seed, facts, args.structural_own_words, meaning)
    if args.command == "generate":
        args.out.mkdir(parents=True, exist_ok=True)
        if (args.out / "review.csv").exists():
            sys.exit("review.csv exists: a sheet in use is never overwritten")
        write_sheet(args.out / "review.csv", rows)
        (args.out / "cover.md").write_text(cover(rows, seed, args.split, len(args.runs)), encoding="utf-8")
        print(json.dumps({"rows": len(rows), "seed": seed}))
        return 0
    try:
        sheets = [check_sheet(read_sheet(path), rows) for path in args.sheet]
    except ValueError as refused:
        print(f"REFUSED: {refused}")
        return 2
    summary = summarize(rows, sheets)
    if args.out:
        args.out.write_text(json.dumps(summary, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    print(json.dumps(summary, sort_keys=True))
    return 1 if summary["fails_the_candidate"] else 0


if __name__ == "__main__":
    sys.exit(main())
