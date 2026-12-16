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

For a reviewer who works from paper (a BLINDED sheet only; see review_print.py):
  review_sheet.py print --sheet DIR/review.csv --out DIR/print.html [--hints]
  review_sheet.py import --sheet DIR/review.csv --typed TYPED.csv --code SHEETCODE --reviewer NAME --date D --out DIR/filled.csv
`print` writes one page file (print it from a browser); `import` turns the verdicts typed from the paper into a filled sheet that
`check` reads. Neither needs the freeze, the runs or the key.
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
# The verdicts that fail the candidate (rule 1), in the order a row is counted under them. A host-added line that a reviewer
# calls wrongly added, a quote that misleads and a point that should have stayed are decided to fail BEFORE the run, not
# after: the freeze's decision rule says so.
FAILING_COUNTS = ("wrong", "unsupported", "quote_misleading", "wrongly_added", "should_have_stayed")
FAILING = set(FAILING_COUNTS)
SUMMARY_COUNTS = ("rows", "reviewers", "wrong", "unsupported", "vague", "pending", "quote_misleading", "should_have_stayed",
                  "wrongly_added", "correct", "other_ok")
SUMMARY_SCHEMA = 2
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


def covered_records(freeze, path, split):
    """The run file's records, refused unless they are EXACTLY the freeze's documents of the split, in its order, each once.
    (A run file with a record removed used to give a sheet without it, and `check` was satisfied: the removed record could
    have been a wrong answer.)"""
    records = common.read_jsonl(path)
    wanted = [e["document_sha256"] for e in freeze["documents"][split]]
    if len(records) != len(wanted):
        raise ValueError(f"a run file has {len(records)} records for {len(wanted)} documents: a record is missing or repeated")
    if [r.get("document_sha256") for r in records] != wanted:
        raise ValueError("a run file does not hold the freeze's documents, in the freeze's order")
    return records


def load_rows(freeze, runs, split, seed, facts=None, structural=False, meaning=None):
    scorer = _scorer()
    per_run = []
    for path in runs:
        per_run.append(rows_for_run(freeze, covered_records(freeze, path, split), seed, scorer, facts, structural, meaning))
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


def read_sheet(path, fields=None):
    fields = fields or FIELDS
    with open(path, newline="", encoding="utf-8") as source:
        reader = csv.DictReader(source)
        if reader.fieldnames is None or len(set(reader.fieldnames)) != len(reader.fieldnames):
            raise ValueError("duplicate or missing review columns")
        if set(reader.fieldnames) != set(fields):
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


def summarize(current, per_sheet, binding=None):
    """Counts only. A row counts under the FIRST failing verdict any reviewer gave it (wrong, unsupported, quote_misleading,
    wrongly_added, should_have_stayed: one of them fails the candidate even while other rows are pending); otherwise it is
    pending if ANY reviewer left it blank (or a sheet lacks it).

    The summary carries the `binding` it was made under (the freeze, the split, the run files and the sheets, by sha256):
    `tolerance.py` accepts a summary only for those, and refuses one with a key missing."""
    summary = {"schema": SUMMARY_SCHEMA, "rows": len(current), "reviewers": len(per_sheet), "wrong": 0, "unsupported": 0,
               "vague": 0, "pending": 0, "quote_misleading": 0, "should_have_stayed": 0, "wrongly_added": 0,
               "correct": 0, "other_ok": 0}
    for row in current:
        said = [sheet.get(row["review_id"], "") for sheet in per_sheet]
        failing = next((name for name in FAILING_COUNTS if name in said), None)
        if failing:
            summary[failing] += 1
        elif any(not v for v in said) or not said:
            summary["pending"] += 1
        elif "vague" in said:
            summary["vague"] += 1
        else:
            summary["correct" if row["kind"] in ("point", "citation_added") else "other_ok"] += 1
    summary["fails_the_candidate"] = any(summary[name] for name in FAILING_COUNTS)
    summary["binding"] = dict(binding or {})
    summary["statement"] = "clinical validity: not established"
    return summary


def validate_summary(summary, bindings, freeze_sha, split):
    """Refuse (ValueError) a review summary that is not COMPLETE and BOUND to these run files and this freeze.

    A summary with no keys, `{"rows": 0}`, or `{"wrong": 0}` is not "nothing wrong, nothing pending": rule 1 reads only a
    summary `check` wrote, with every count present, at least one row and one reviewer, counts that add up to the rows, and a
    binding equal to the freeze's sha256, the split and the sha256 of the candidate's (and, for a blinded sheet, the
    baseline's) three run files."""
    if not isinstance(summary, dict):
        raise ValueError("the review summary is not a summary")
    missing = [k for k in (*SUMMARY_COUNTS, "schema", "binding", "fails_the_candidate") if k not in summary]
    if missing:
        raise ValueError(f"the review summary lacks keys: {missing}")
    if summary["schema"] != SUMMARY_SCHEMA:
        raise ValueError("the review summary is of another version")
    for key in SUMMARY_COUNTS:
        if type(summary[key]) is not int or summary[key] < 0:
            raise ValueError(f"the review summary's {key} is not a count")
    if summary["rows"] < 1 or summary["reviewers"] < 1:
        raise ValueError("the review summary has no rows or no reviewer")
    parts = ("wrong", "unsupported", "quote_misleading", "should_have_stayed", "wrongly_added", "vague", "pending", "correct",
             "other_ok")
    if sum(summary[k] for k in parts) != summary["rows"]:
        raise ValueError("the review summary's counts do not add up to its rows")
    if summary["fails_the_candidate"] != any(summary[k] for k in FAILING_COUNTS):
        raise ValueError("the review summary's verdict does not follow from its counts")
    binding = summary["binding"]
    if bindings is None or freeze_sha is None or not isinstance(binding, dict):
        raise ValueError("a review summary is bound to the run files and the freeze, and they were not given")
    if binding.get("freeze_sha256") != freeze_sha or binding.get("split") != split:
        raise ValueError("the review summary was made for another freeze or split")
    if sorted(binding.get("candidate_runs_sha256") or []) != list(bindings["candidate_runs_sha256"]):
        raise ValueError("the review summary was made for other candidate run files")
    if binding.get("blinded") and sorted(binding.get("baseline_runs_sha256") or []) != list(bindings["baseline_runs_sha256"]):
        raise ValueError("the review summary was made for other baseline run files")


# ---- the BLINDED sheet: both sides' rows mixed, the key apart ----------------------------------------------------------------
#
# The candidate-only sheet names the candidate's behaviour (`kind` words such as `added_negative`, the `runs` column, the
# cover), so a reviewer who knows what the candidate adds reads it differently. The blinded sheet is built from the
# baseline's AND the candidate's runs: a row that both sides produced is ONE row, the order is a seeded shuffle that does not
# group by side, and the columns that would say which side wrote a row (`kind`, `runs`, `point` number) are not on it. Which
# side wrote each row, and the kind, are in a separate key file the reviewers never see; `check` reads it. One verdict
# vocabulary for every row: correct, wrong, unsupported, vague, misleading.
BLIND_FIELDS = ["review_id", "document", "text", "evidence", "flags", "negated_in_source", "mentions_negated", "facts",
                "verdict", "confirmed_facts", "reviewer", "date", "note"]
BLIND_LOCKED = ["review_id", "document", "text", "evidence", "flags", "negated_in_source", "mentions_negated", "facts"]
BLIND_VERDICTS = {"correct", "wrong", "unsupported", "vague", "misleading"}


def blind_id(freeze_print, row):
    """The row's content-bound id WITHOUT its kind or side: the same row from both sides has the same id."""
    return common.sha(common.canonical({"document": row["document"], "text": row["text"], "evidence": row["evidence"],
                                        "flags": row["flags"], "blinded": True, **freeze_print}))


def blind_rows(freeze, baseline_paths, candidate_paths, split, seed, facts=None, structural=False, meaning=None):
    """``(sheet rows, key)``: the rows of both sides mixed and shuffled, and the key {review_id: {arms, kinds, runs}}.

    A row only the candidate has (a host-added sentence, a point shown as the note's own words) carries no mark on the sheet
    that says so. Rows for points the candidate LEFT OUT cannot be blinded (a left-out point exists on one side only and is
    the thing being judged): they are refused here, to be reviewed on the candidate-only sheet."""
    scorer = _scorer()
    freeze_print = fingerprint(freeze)
    merged = {}
    for arm, paths in (("baseline", baseline_paths), ("candidate", candidate_paths)):
        for number, path in enumerate(paths, start=1):
            records = covered_records(freeze, path, split)
            for row in rows_for_run(freeze, records, seed, scorer, facts, structural, meaning):
                if row["kind"] == "left_out":
                    raise ValueError("the candidate left a point out: that row cannot be blinded; use the candidate-only sheet")
                rid = blind_id(freeze_print, row)
                entry = merged.setdefault(rid, {"row": row, "arms": set(), "kinds": set(), "runs": {"baseline": [], "candidate": []}})
                entry["arms"].add(arm)
                entry["kinds"].add(row["kind"])
                if number not in entry["runs"][arm]:
                    entry["runs"][arm].append(number)
    ordered = sorted(merged, key=lambda rid: (merged[rid]["row"]["mentions_negated"] != "yes", common.sha(f"{seed}:{rid}")))
    rows, key = [], {}
    for rid in ordered:
        row = merged[rid]["row"]
        rows.append({"review_id": rid, "document": row["document"], "text": row["text"], "evidence": row["evidence"],
                     "flags": row["flags"], "negated_in_source": row["negated_in_source"],
                     "mentions_negated": row["mentions_negated"], "facts": row["candidate_facts"], "verdict": "",
                     "confirmed_facts": "", "reviewer": "", "date": "", "note": ""})
        key[rid] = {"arms": sorted(merged[rid]["arms"]), "kinds": sorted(merged[rid]["kinds"]), "runs": merged[rid]["runs"]}
    return rows, key


def blind_cover(rows, seed, split):
    return "\n".join([
        f"# Review sheet ({split})", "",
        "Clinical validity: **not established**. Every note is FAKE and synthetic.", "",
        f"{len(rows)} rows. Sampling seed: `{seed}`. Every flagged point and every special row is here; of the others, **about "
        "one in five** (a seeded sample, so a rare error among the rest can be missed). The rows are in no particular order "
        "and you are not told which summary produced which.", "",
        "For each row write ONE word in `verdict` (blank means not yet reviewed, never correct):", "",
        "- `correct`: the text says what its quoted passage says", "",
        "- `wrong`: it says something the passage contradicts or does not say", "",
        "- `unsupported`: nothing in the passage supports it", "",
        "- `misleading`: the words are the note's, but shown here they would mislead (or a sentence added from the note "
        "should not be there)", "",
        "- `vague`: it is not wrong, but too loose to rely on", "",
        "One `wrong`, `unsupported` or `misleading` in the candidate's summary fails it. A right sentence is not a confirmed "
        "required fact: tick facts in `confirmed_facts` only from the row's `facts`. Write your name in `reviewer`.", ""])


def check_blind_sheet(sheet_rows, current):
    """The blinded sheet's check: the same refusals as `check_sheet`, one verdict vocabulary; {review_id: verdict}."""
    expected = {row["review_id"]: row for row in current}
    seen, verdicts = set(), {}
    for row in sheet_rows:
        rid = row["review_id"]
        if rid in seen:
            raise ValueError("duplicate review row")
        seen.add(rid)
        if rid not in expected:
            raise ValueError("unknown review row (a stale row, or one from another run or candidate)")
        for field in BLIND_LOCKED:
            if row.get(field) != str(expected[rid][field]):
                raise ValueError(f"an edited review row: {field} differs from the generated sheet")
        verdict = (row.get("verdict") or "").strip().lower()
        if verdict and verdict not in BLIND_VERDICTS:
            raise ValueError(f"verdict {verdict!r} is not one of {sorted(BLIND_VERDICTS)}")
        confirmed = (row.get("confirmed_facts") or "").strip()
        if confirmed and confirmed != "-" and not set(confirmed.split()) <= set(expected[rid]["facts"].split()):
            raise ValueError("a confirmed fact the row's facts do not name")
        verdicts[rid] = verdict
    return verdicts


def normalised_verdict(verdict, kinds):
    """The blinded `misleading` read by what the row is: a misleading quote, a wrongly added line, or (a plain point) wrong."""
    if verdict != "misleading":
        return verdict
    if "own_words" in kinds:
        return "quote_misleading"
    if any(kind.startswith("added_") for kind in kinds):
        return "wrongly_added"
    return "wrong"


def summarize_blind(rows, per_sheet, key, binding):
    """The summary of a blinded sheet: rule 1 reads the CANDIDATE's rows (a row both sides produced counts for the candidate);
    what the reviewers said about rows only the baseline produced is reported apart, as information."""
    candidate_rows, baseline_only = [], []
    for row in rows:
        entry = key[row["review_id"]]
        shaped = {"review_id": row["review_id"], "kind": "own_words" if "own_words" in entry["kinds"] else "point"}
        (candidate_rows if "candidate" in entry["arms"] else baseline_only).append((shaped, entry["kinds"]))
    normalised = [{r["review_id"]: normalised_verdict(sheet.get(r["review_id"], ""), kinds) for r, kinds in candidate_rows
                   + baseline_only} for sheet in per_sheet]
    summary = summarize([r for r, _ in candidate_rows], normalised, dict(binding, blinded=True))
    info = summarize([r for r, _ in baseline_only], normalised, None) if baseline_only else None
    summary["baseline_only_rows"] = {name: (info or {}).get(name, 0) for name in ("rows", *FAILING_COUNTS, "vague", "pending")}
    return summary


def validated_runs(freeze, freeze_sha, split, code, paths):
    """Refuse run files that are not that side's own runs of THIS freeze: the records' code, split, run, freeze hash, identity,
    configuration and served model are read, each file must be a different file with a different run number."""
    problems = []
    seen_shas, seen_runs = set(), set()
    for position, path in enumerate(paths, start=1):
        digest = common.file_sha(path)
        if digest in seen_shas:
            problems.append(f"{code} file {position} repeats another file")
        seen_shas.add(digest)
        records = common.read_jsonl(path)
        number = next(iter({r.get("run") for r in records}), None)
        if number in seen_runs:
            problems.append(f"{code} file {position} repeats run {number}")
        seen_runs.add(number)
        problems += [f"{code} file {position}: {p}" for p in common.run_problems(records, freeze, freeze_sha, split, code, number)]
    if problems:
        raise ValueError("the run files are not that side's runs of this freeze: " + "; ".join(problems[:6]))


def paper(argv):
    """`print` and `import`: the blinded sheet on paper and the typed verdicts back (see review_print.py). They read only the
    sheet, never the freeze, the runs or the key."""
    import review_print  # noqa: E402  (a module that imports this one)
    parser = argparse.ArgumentParser(prog="review_sheet.py", description=review_print.__doc__,
                                     formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = parser.add_subparsers(dest="command", required=True)
    printer = sub.add_parser("print", help="a printable page file for a blinded review.csv")
    printer.add_argument("--sheet", type=Path, required=True)
    printer.add_argument("--out", type=Path, required=True)
    printer.add_argument("--hints", action="store_true", help="also print the sheet's own flags and negated-finding hint")
    importer = sub.add_parser("import", help="typed verdicts from the paper -> the filled review.csv that `check` reads")
    importer.add_argument("--sheet", type=Path, required=True, help="the generated blinded review.csv")
    importer.add_argument("--typed", type=Path, required=True, help="CSV: row, verdict[, comment, facts]")
    importer.add_argument("--code", required=True, help="the sheet code printed on every page")
    importer.add_argument("--reviewer", required=True)
    importer.add_argument("--date", required=True)
    importer.add_argument("--out", type=Path, required=True)
    args = parser.parse_args(argv)
    try:
        if args.command == "print":
            result = review_print.run_print(args.sheet, args.out, args.hints)
        else:
            result = review_print.run_import(args.sheet, args.typed, args.code, args.reviewer, args.date, args.out)
    except ValueError as refused:
        print(f"REFUSED: {refused}")
        return 2
    print(json.dumps(result, sort_keys=True))
    return 0


def main(argv=None):
    argv = list(sys.argv[1:] if argv is None else argv)
    if argv and argv[0] in ("print", "import"):
        return paper(argv)
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = parser.add_subparsers(dest="command", required=True)
    for name in ("generate", "check"):
        step = sub.add_parser(name)
        step.add_argument("--freeze", type=Path, required=True)
        step.add_argument("--runs", type=Path, nargs="+", required=True)
        step.add_argument("--side", choices=("candidate", "local"), default="candidate",
                          help="whose runs --runs are: local for the gating local run(s) on the AI machine (plan D2)")
        step.add_argument("--split", choices=("development", "holdout"), required=True)
        step.add_argument("--seed")
        step.add_argument("--facts", type=Path)
        step.add_argument("--structural-own-words", action="store_true")
        step.add_argument("--candidate-tools", type=Path,
                          default=Path(os.environ.get("CARLOS_DRAFT_TOOLS") or ""),
                          help="the candidate's tools/ai-clinical-summary-draft, for the negation columns (meaning_checks.py); "
                               "use the SAME value for generate and check, or the locked columns differ")
    for name in ("generate", "check"):
        sub.choices[name].add_argument("--baseline-runs", type=Path, nargs="+",
                                       help="the baseline's run files: with them the sheet is BLINDED (both sides mixed, the key apart)")
        sub.choices[name].add_argument("--unblinded", action="store_true",
                                       help="the candidate-only sheet, with its kind and runs columns (not blinded)")
    sub.choices["generate"].add_argument("--out", type=Path, required=True)
    verify = sub.choices["check"]
    verify.add_argument("--sheet", type=Path, nargs="+", required=True)
    verify.add_argument("--key", type=Path, help="the blinded sheet's key.json (never given to the reviewers)")
    verify.add_argument("--out", type=Path)
    args = parser.parse_args(argv)
    text = args.freeze.read_text(encoding="utf-8")
    freeze = json.loads(text)
    freeze_sha = common.sha(text)
    seed = args.seed or default_seed(text)
    facts = json.loads(args.facts.read_text(encoding="utf-8")) if args.facts else None
    meaning = load_meaning(str(args.candidate_tools) if str(args.candidate_tools) not in ("", ".") else "")
    blinded = not args.unblinded
    if blinded and not args.baseline_runs:
        sys.exit("a blinded sheet is built from the baseline's runs as well: give --baseline-runs (or --unblinded)")
    try:
        validated_runs(freeze, freeze_sha, args.split, args.side, args.runs)
        if blinded:
            validated_runs(freeze, freeze_sha, args.split, "baseline", args.baseline_runs)
            rows, key = blind_rows(freeze, args.baseline_runs, args.runs, args.split, seed, facts, args.structural_own_words, meaning)
        else:
            rows = load_rows(freeze, args.runs, args.split, seed, facts, args.structural_own_words, meaning)
    except ValueError as refused:
        print(f"REFUSED: {refused}")
        return 2
    if args.command == "generate":
        args.out.mkdir(parents=True, exist_ok=True)
        if (args.out / "review.csv").exists():
            sys.exit("review.csv exists: a sheet in use is never overwritten")
        if blinded:
            with (args.out / "review.csv").open("w", newline="", encoding="utf-8") as target:
                writer = csv.DictWriter(target, fieldnames=BLIND_FIELDS, extrasaction="ignore")
                writer.writeheader()
                writer.writerows(rows)
            (args.out / "key.json").write_text(json.dumps({"rows": key, "seed": seed, "freeze_sha256": freeze_sha}, indent=1,
                                                         sort_keys=True) + "\n", encoding="utf-8")
            (args.out / "cover.md").write_text(blind_cover(rows, seed, args.split), encoding="utf-8")
        else:
            write_sheet(args.out / "review.csv", rows)
            (args.out / "cover.md").write_text(cover(rows, seed, args.split, len(args.runs)), encoding="utf-8")
        print(json.dumps({"rows": len(rows), "seed": seed, "blinded": blinded}))
        return 0
    binding = {"freeze_sha256": freeze_sha, "split": args.split,
               "candidate_runs_sha256": sorted(common.file_sha(p) for p in args.runs),
               "baseline_runs_sha256": sorted(common.file_sha(p) for p in (args.baseline_runs or [])),
               "sheets_sha256": sorted(common.file_sha(p) for p in args.sheet)}
    try:
        if blinded:
            if not args.key:
                sys.exit("--key (the blinded sheet's key.json) is needed to check a blinded sheet")
            key_file = json.loads(args.key.read_text(encoding="utf-8"))
            if key_file.get("freeze_sha256") != freeze_sha or set(key_file["rows"]) != {r["review_id"] for r in rows}:
                raise ValueError("the key is not the key of this sheet")
            sheets = [check_blind_sheet(read_sheet(path, BLIND_FIELDS), rows) for path in args.sheet]
            summary = summarize_blind(rows, sheets, key_file["rows"], binding)
        else:
            sheets = [check_sheet(read_sheet(path), rows) for path in args.sheet]
            summary = summarize(rows, sheets, binding)
    except ValueError as refused:
        print(f"REFUSED: {refused}")
        return 2
    if args.out:
        args.out.write_text(json.dumps(summary, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    print(json.dumps(summary, sort_keys=True))
    return 1 if summary["fails_the_candidate"] else 0


if __name__ == "__main__":
    sys.exit(main())
