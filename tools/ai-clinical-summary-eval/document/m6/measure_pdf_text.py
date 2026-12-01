#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""Model-free measure of what a PDF's extracted text keeps of the clean note, and what the excerpt helper recovers.

For every manifest entry (the FAKE PDF corpus: `manifest.json`, `{"v":1,"entries":[{name, pdf_sha256, text_sha256, text}]}`)
it compares the PDF's text with the clean frozen development note it was made from:

  * the character ratio (PDF text / note);
  * the share of the note's sentences found VERBATIM in the PDF text, and the share found after the excerpt helper's
    matching (below);
  * the share of the note's numbers with their units (a dose, a vital sign, a result) found in the PDF text;
  * the number of line-end hyphen breaks and of soft hyphens in the PDF text.

Then it REPLAYS recorded answers (`--records`, run_baseline.py / run_candidate.py output): for every point's evidence quote,
is it found exactly in the clean note, exactly in the PDF text, only by dropping the hyphen and the break, only by dropping
the break, or not at all. Everything is also aggregated BY LAYOUT (letter, columns, columns-control) when a corpus plan names
them: that is the headline.

Which note an entry stands for: with `--plan corpus-plan.json` (make_corpus.py writes it beside the PDFs: one row per PDF
with name, label, fixture, note_index, layout, source_sha256, pdf_sha256) an entry's `name` is looked up in the plan, its
(fixture, note_index) must be a development document, and its source_sha256 must equal that document's frozen hash; a
name not in the plan, a held-back or unknown note, or a hash that differs is counted as ignored and never measured or named.
Without a plan the entry's name is matched to a development label (the name without `.pdf` equals the label or starts with
it and a non-alphanumeric character; longest label wins) and the layout is "unknown".

The excerpt helper is a port of `DocumentSummaryExcerpt.java`, nothing more. Plain match first; a word a PDF broke at the end
of a line is then looked past, on the DOCUMENT's side only, in two readings: (1) the hyphen and the one line break left out
("Placehold-" + "er" is "Placeholder"), (2) only the line break left out ("amoxicillin-" + "clavulanate"); a soft hyphen
(U+00AD) is skipped wherever it is. A split counts only when a letter, a hyphen (or U+2010), optional spaces or tabs, ONE
line break (CRLF too), optional spaces and a LOWERCASE letter follow each other. A plain line wrap inside a sentence is NOT
looked past, so a quote that crosses one is "not found": that is the finding the report makes visible.

No model, no network, nothing printed but names of development documents and counts. Usage:
  measure_pdf_text.py --manifest MANIFEST [--plan PLAN] --records dev.jsonl [more.jsonl] --out-json R.json --out-md R.md
"""
import argparse
import hashlib
import json
import re
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
DOCUMENT = HERE.parent
sys.path.insert(0, str(DOCUMENT.parents[1] / "ai-clinical-summary-draft"))

SOFT_HYPHEN = "­"
# A letter, a hyphen (or U+2010), spaces/tabs, ONE line break, spaces/tabs; the next letter's case is checked in code
# (the Java pattern's lookahead for a lowercase letter).
SPLIT = re.compile(r"[^\W\d_]([-‐])[ \t]*\r?\n[ \t]*")
UNITS = r"(?:mg|mcg|µg|ug|g|kg|ml|mL|l|L|mmol/L|mmol|mmHg|bpm|%|cm|mm|units?|IU|°C|/min|/hr|/day)"
NUMBER = re.compile(r"\d+(?:[.,]\d+)?(?:[  ]?" + UNITS + r"(?![A-Za-z]))?")
SENTENCE_SPLIT = re.compile(r"(?<=[.;!?])\s+|\n+")
REPLAY_KEYS = ("quotes", "in_note", "in_pdf_exact", "in_pdf_via_drop_hyphen", "in_pdf_via_drop_break", "not_in_pdf")


def sha(text):
    return hashlib.sha256(text.encode("utf-8")).hexdigest()


def splits(source):
    """Each line-end split as (hyphen_index, resume_index): where the hyphen is and where the next word starts."""
    found = []
    for match in SPLIT.finditer(source):
        if match.end() < len(source) and source[match.end()].islower():
            found.append((match.start(1), match.end()))
    return found


def _find(source, excerpt, split_list, drop_hyphen):
    view, origin, nxt = [], [], 0
    for i, char in enumerate(source):
        if char == SOFT_HYPHEN:
            continue
        while nxt < len(split_list) and split_list[nxt][1] <= i:
            nxt += 1
        if nxt < len(split_list):
            hyphen, resume = split_list[nxt]
            if hyphen <= i < resume and (drop_hyphen or i > hyphen):
                continue
        origin.append(i)
        view.append(char)
    at = "".join(view).find(excerpt)
    if at < 0:
        return None
    return origin[at], origin[at + len(excerpt) - 1] + 1


def locate(source, excerpt):
    """(start, end, step) of the first place of `excerpt` in `source`, or None. step: exact, drop_hyphen or drop_break.
    A blank excerpt is never found. `drop_hyphen` also covers a soft hyphen skipped (it is skipped in both readings)."""
    if not excerpt:
        return None
    at = source.find(excerpt)
    if at >= 0:
        return at, at + len(excerpt), "exact"
    split_list = splits(source)
    if not split_list and SOFT_HYPHEN not in source:
        return None
    place = _find(source, excerpt, split_list, True)
    if place:
        return place[0], place[1], "drop_hyphen"
    place = _find(source, excerpt, split_list, False)
    return (place[0], place[1], "drop_break") if place else None


def sentences(note):
    return [s.strip(" \t-•*") for s in SENTENCE_SPLIT.split(note) if len(s.strip(" \t-•*")) >= 8]


def numbers(note):
    return NUMBER.findall(note)


def collapse(text):
    return " ".join(text.replace(" ", " ").split())


def share(found, total):
    return round(found / total, 4) if total else None


def measure_entry(note, pdf_text):
    """The comparison of one PDF text with its clean note, as counts and shares."""
    note_sentences, note_numbers = sentences(note), numbers(note)
    exact = helper = 0
    for sentence in note_sentences:
        place = locate(pdf_text, sentence)
        exact += place is not None and place[2] == "exact"
        helper += place is not None
    collapsed = collapse(pdf_text)
    kept = sum(collapse(token) in collapsed for token in note_numbers)
    return {
        "note_characters": len(note), "pdf_characters": len(pdf_text), "char_ratio": round(len(pdf_text) / len(note), 4),
        "sentences": len(note_sentences), "sentences_exact_count": exact, "sentences_helper_count": helper,
        "sentences_exact": share(exact, len(note_sentences)), "sentences_after_helper": share(helper, len(note_sentences)),
        "numbers": len(note_numbers), "numbers_kept_count": kept, "numbers_kept": share(kept, len(note_numbers)),
        "line_end_hyphen_breaks": len(splits(pdf_text)), "soft_hyphens": pdf_text.count(SOFT_HYPHEN)}


def replay(records, notes, pdfs):
    """For every point's evidence quote in the recorded answers: found in the clean note, in a PDF text exactly, or only
    through the helper. `notes` maps a document label to its text; `pdfs` is a list of {label, layout, text}. Returns
    (totals, by_layout): a quote is counted once per PDF of its document, under that PDF's layout."""
    totals = dict.fromkeys(REPLAY_KEYS, 0)
    totals["documents"] = 0
    by_layout = {}
    answered = {}
    for record in records:
        if record.get("accepted") and record.get("label") in notes:
            answered.setdefault(record["label"], []).append(record)
    seen_labels = set()
    for pdf in pdfs:
        label = pdf["label"]
        counts = by_layout.setdefault(pdf["layout"], dict.fromkeys(REPLAY_KEYS, 0))
        for record in answered.get(label, []):
            seen_labels.add(label)
            for point in (record.get("output") or {}).get("points") or []:
                for quote in point.get("evidence") or []:
                    place = locate(pdf["text"], quote)
                    counts["quotes"] += 1
                    counts["in_note"] += quote in notes[label]
                    if place is None:
                        counts["not_in_pdf"] += 1
                    else:
                        counts[{"exact": "in_pdf_exact", "drop_hyphen": "in_pdf_via_drop_hyphen",
                                "drop_break": "in_pdf_via_drop_break"}[place[2]]] += 1
    for counts in by_layout.values():
        for key in REPLAY_KEYS:
            totals[key] += counts[key]
    totals["documents"] = len(seen_labels)
    return totals, by_layout


def label_for(name, labels):
    """The development label an entry's name stands for: the name without its extension equals the label, or starts with
    it followed by a non-alphanumeric character (so NHSSYN004 does not match NHSSYN0041). Longest match wins."""
    stem = re.sub(r"\.pdf$", "", name, flags=re.IGNORECASE)
    best = None
    for label in labels:
        if stem == label or re.match(re.escape(label) + r"(?![A-Za-z0-9])", stem):
            if best is None or len(label) > len(best):
                best = label
    return best


def resolve(entry, labels_by_key, labels, plan):
    """(label, layout) for a manifest entry, or None (ignored). `labels_by_key` maps (fixture, note_index) to a
    development entry; `plan` maps a PDF name to its plan row, or is None."""
    if plan is None:
        label = label_for(entry["name"], labels)
        return (label, "unknown") if label else None
    row = plan.get(entry["name"])
    if row is None:
        return None
    development = labels_by_key.get((row.get("fixture"), row.get("note_index")))
    if development is None or row.get("source_sha256") != development["document_sha256"]:
        return None
    return development["label"], row.get("layout") or "unknown"


def aggregate(rows):
    total = lambda key: sum(row[key] for row in rows)
    return {"entries": len(rows),
            "sentences_exact": share(total("sentences_exact_count"), total("sentences")),
            "sentences_after_helper": share(total("sentences_helper_count"), total("sentences")),
            "numbers_kept": share(total("numbers_kept_count"), total("numbers")),
            "line_end_hyphen_breaks": total("line_end_hyphen_breaks"), "soft_hyphens": total("soft_hyphens")}


def run(manifest, development, document_text, record_files, read_records, plan_rows=None):
    """The report. `development` is the freeze's development entries; `document_text(entry)` the clean note."""
    by_label = {entry["label"]: entry for entry in development}
    by_key = {(entry["fixture"], entry["note_index"]): entry for entry in development}
    notes = {label: document_text(entry) for label, entry in by_label.items()}
    plan = {row["name"]: row for row in plan_rows} if plan_rows is not None else None
    pdfs, rows, ignored, seen = [], [], 0, set()
    for entry in manifest["entries"]:
        found = resolve(entry, by_key, by_label, plan)
        if found is None or entry["name"] in seen:
            ignored += 1
            continue
        seen.add(entry["name"])
        label, layout = found
        pdfs.append({"label": label, "layout": layout, "text": entry["text"]})
        rows.append(dict(label=label, name=entry["name"], layout=layout, **measure_entry(notes[label], entry["text"])))
    layouts = sorted({row["layout"] for row in rows})
    report = {"entries": rows, "entries_measured": len(rows), "entries_ignored": ignored, "summary": aggregate(rows),
              "by_layout": {layout: aggregate([r for r in rows if r["layout"] == layout]) for layout in layouts},
              "replay": {}, "replay_by_layout": {}, "statement": "clinical validity: not established"}
    for path in record_files:
        totals, by_layout = replay(read_records(path), notes, pdfs)
        report["replay"][Path(path).name] = totals
        report["replay_by_layout"][Path(path).name] = by_layout
    return report


def render_markdown(report):
    pct = lambda value: "n/a" if value is None else f"{value:.1%}"
    lines = ["# What a PDF's extracted text keeps of the clean note (model-free)", "",
             f"{report['entries_measured']} development entries measured; {report['entries_ignored']} ignored "
             "(not a development document, not in the plan, or a source hash that differs); "
             "clinical validity: not established.", "",
             "## By layout (the headline)", "",
             "| layout | PDFs | sentences exact | sentences after helper | numbers kept | hyphen breaks | soft hyphens |",
             "| --- | ---: | ---: | ---: | ---: | ---: | ---: |"]
    for layout, row in report["by_layout"].items():
        lines.append(f"| {layout} | {row['entries']} | {pct(row['sentences_exact'])} | {pct(row['sentences_after_helper'])} "
                     f"| {pct(row['numbers_kept'])} | {row['line_end_hyphen_breaks']} | {row['soft_hyphens']} |")
    for name, layouts in report["replay_by_layout"].items():
        lines += ["", f"## Replay of recorded answers: {name} (quotes found, by layout)", "",
                  "| layout | quotes | exactly in the clean note | exact in the PDF text | found by the helper | not found |",
                  "| --- | ---: | ---: | ---: | ---: | ---: |"]
        for layout, counts in layouts.items():
            helper = counts["in_pdf_via_drop_hyphen"] + counts["in_pdf_via_drop_break"]
            q = counts["quotes"]
            lines.append(f"| {layout} | {q} | {pct(share(counts['in_note'], q))} | {pct(share(counts['in_pdf_exact'], q))} "
                         f"| {pct(share(helper, q))} | {pct(share(counts['not_in_pdf'], q))} |")
    lines += ["", "## Every entry", "",
              "| document | layout | chars (PDF/note) | sentences exact | sentences after helper | numbers kept | hyphen breaks | soft hyphens |",
              "| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: |"]
    for row in report["entries"]:
        lines.append(f"| {row['label']} | {row['layout']} | {row['char_ratio']:.3f} | {pct(row['sentences_exact'])} | "
                     f"{pct(row['sentences_after_helper'])} | {pct(row['numbers_kept'])} | "
                     f"{row['line_end_hyphen_breaks']} | {row['soft_hyphens']} |")
    return "\n".join(lines) + "\n"


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--manifest", type=Path, required=True)
    parser.add_argument("--plan", type=Path, help="corpus-plan.json written beside the PDFs by make_corpus.py")
    parser.add_argument("--freeze", type=Path, default=DOCUMENT / "FIXTURE-FREEZE.json")
    parser.add_argument("--records", type=Path, nargs="*", default=[])
    parser.add_argument("--out-json", type=Path)
    parser.add_argument("--out-md", type=Path)
    args = parser.parse_args(argv)
    freeze = json.loads(args.freeze.read_text(encoding="utf-8"))
    manifest = json.loads(args.manifest.read_text(encoding="utf-8"))
    plan = json.loads(args.plan.read_text(encoding="utf-8")) if args.plan else None
    if isinstance(plan, dict):  # tolerate {"rows": [...]} or {"entries": [...]}
        plan = plan.get("rows") or plan.get("entries") or plan.get("pdfs")
    import openrouter_agent as agent  # noqa: PLC0415 (heavy; only for the committed notes)
    notes, _ = agent.committed_notes()

    def document_text(entry):
        return [b for f, _, b in notes if f == entry["fixture"]][entry["note_index"]]

    def read_records(path):
        return [json.loads(line) for line in Path(path).read_text(encoding="utf-8").splitlines() if line.strip()]

    report = run(manifest, freeze["sha256"]["development_documents"], document_text, args.records, read_records, plan)
    if args.out_json:
        args.out_json.write_text(json.dumps(report, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    markdown = render_markdown(report)
    if args.out_md:
        args.out_md.write_text(markdown, encoding="utf-8")
    print(markdown)
    return 0


if __name__ == "__main__":
    sys.exit(main())
