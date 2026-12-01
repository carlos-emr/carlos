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
is it found exactly in the clean note, exactly in the PDF text, or only through the excerpt helper.

The excerpt helper is a port of `DocumentSummaryExcerpt.java` (agent3-summary-excerpt), nothing more. Plain match first; a
word a PDF broke at the end of a line is then looked past, on the DOCUMENT's side only, in two readings: (1) the hyphen and
the one line break left out ("Placehold-" + "er" is "Placeholder"), (2) only the line break left out
("amoxicillin-" + "clavulanate"); a soft hyphen (U+00AD) is skipped wherever it is. A split counts only when a letter, a hyphen
(or U+2010), optional spaces or tabs, ONE line break (CRLF too), optional spaces and a LOWERCASE letter follow each other.

No model, no network, nothing printed but names of development documents and counts. Only development documents are measured:
an entry whose name matches a held-back document is counted ("ignored") and never measured or named. Usage:
  measure_pdf_text.py --manifest MANIFEST --records dev.jsonl [more.jsonl] --out-json R.json --out-md R.md
"""
import argparse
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
    """The comparison of one PDF text with its clean note."""
    note_sentences, note_numbers = sentences(note), numbers(note)
    exact = helper = 0
    for sentence in note_sentences:
        place = locate(pdf_text, sentence)
        exact += place is not None and place[2] == "exact"
        helper += place is not None
    collapsed = collapse(pdf_text)
    kept_numbers = sum(collapse(token) in collapsed for token in note_numbers)
    return {
        "note_characters": len(note), "pdf_characters": len(pdf_text), "char_ratio": round(len(pdf_text) / len(note), 4),
        "sentences": len(note_sentences), "sentences_exact": share(exact, len(note_sentences)),
        "sentences_after_helper": share(helper, len(note_sentences)),
        "numbers": len(note_numbers), "numbers_kept": share(kept_numbers, len(note_numbers)),
        "line_end_hyphen_breaks": len(splits(pdf_text)), "soft_hyphens": pdf_text.count(SOFT_HYPHEN)}


def replay(records, notes, pdf_texts):
    """For every point's evidence quote in the recorded answers: found in the clean note, in the PDF text exactly, or only
    through the helper. `notes` and `pdf_texts` map a document label to its text; a label without a PDF is skipped."""
    totals = {"quotes": 0, "in_note": 0, "in_pdf_exact": 0, "in_pdf_via_drop_hyphen": 0, "in_pdf_via_drop_break": 0,
              "not_in_pdf": 0, "documents": 0}
    per_document = {}
    for record in records:
        label = record.get("label")
        if not record.get("accepted") or label not in pdf_texts or label not in notes:
            continue
        counts = dict.fromkeys(totals, 0)
        counts.pop("documents")
        for point in (record.get("output") or {}).get("points") or []:
            for quote in point.get("evidence") or []:
                counts["quotes"] += 1
                counts["in_note"] += quote in notes[label]
                place = locate(pdf_texts[label], quote)
                if place is None:
                    counts["not_in_pdf"] += 1
                else:
                    counts[{"exact": "in_pdf_exact", "drop_hyphen": "in_pdf_via_drop_hyphen",
                            "drop_break": "in_pdf_via_drop_break"}[place[2]]] += 1
        for key, value in counts.items():
            totals[key] += value
        totals["documents"] += 1
        per_document.setdefault(label, []).append(counts)
    return totals, per_document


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


def render_markdown(report):
    lines = ["# What a PDF's extracted text keeps of the clean note (model-free)", "",
             f"{report['entries_measured']} development entries measured; {report['entries_ignored']} ignored "
             "(not a development document); clinical validity: not established.", "",
             "| document | chars (PDF/note) | sentences exact | sentences after helper | numbers kept | hyphen breaks | soft hyphens |",
             "| --- | ---: | ---: | ---: | ---: | ---: | ---: |"]
    pct = lambda value: "n/a" if value is None else f"{value:.1%}"
    for row in report["entries"]:
        lines.append(f"| {row['label']} | {row['char_ratio']:.3f} | {pct(row['sentences_exact'])} | "
                     f"{pct(row['sentences_after_helper'])} | {pct(row['numbers_kept'])} | "
                     f"{row['line_end_hyphen_breaks']} | {row['soft_hyphens']} |")
    summary = report["summary"]
    lines += ["", f"**All entries:** sentences exact {pct(summary['sentences_exact'])}, after the helper "
              f"{pct(summary['sentences_after_helper'])}; numbers kept {pct(summary['numbers_kept'])}; "
              f"{summary['line_end_hyphen_breaks']} hyphen breaks, {summary['soft_hyphens']} soft hyphens.", ""]
    for name, totals in report.get("replay", {}).items():
        quotes = totals["quotes"]
        lines += [f"## Replay of recorded answers: {name}", "",
                  f"{totals['documents']} answered documents with a PDF, {quotes} evidence quotes.", "",
                  "| found | quotes | share |", "| --- | ---: | ---: |"]
        for key, title in (("in_note", "exactly in the clean note"), ("in_pdf_exact", "exactly in the PDF text"),
                           ("in_pdf_via_drop_hyphen", "in the PDF text only by dropping hyphen and break"),
                           ("in_pdf_via_drop_break", "in the PDF text only by dropping the break"),
                           ("not_in_pdf", "not found in the PDF text")):
            lines.append(f"| {title} | {totals[key]} | {pct(share(totals[key], quotes))} |")
        lines.append("")
    return "\n".join(lines)


def run(manifest, development, document_text, record_files, read_records):
    """The report. `development` is the freeze's development entries; `document_text(entry)` the clean note."""
    labels = {entry["label"]: entry for entry in development}
    notes = {label: document_text(entry) for label, entry in labels.items()}
    pdf_texts, rows, ignored = {}, [], 0
    for entry in manifest["entries"]:
        label = label_for(entry["name"], labels)
        if label is None or label in pdf_texts:
            ignored += 1
            continue
        pdf_texts[label] = entry["text"]
        rows.append(dict(label=label, name=entry["name"], **measure_entry(notes[label], entry["text"])))
    total = lambda key: sum(row[key] for row in rows)
    note_sentences = total("sentences")
    summary = {
        "sentences_exact": share(sum(round((r["sentences_exact"] or 0) * r["sentences"]) for r in rows), note_sentences),
        "sentences_after_helper": share(sum(round((r["sentences_after_helper"] or 0) * r["sentences"]) for r in rows),
                                        note_sentences),
        "numbers_kept": share(sum(round((r["numbers_kept"] or 0) * r["numbers"]) for r in rows), total("numbers")),
        "line_end_hyphen_breaks": total("line_end_hyphen_breaks"), "soft_hyphens": total("soft_hyphens")}
    report = {"entries": rows, "entries_measured": len(rows), "entries_ignored": ignored, "summary": summary,
              "replay": {}, "statement": "clinical validity: not established"}
    for path in record_files:
        totals, _ = replay(read_records(path), notes, pdf_texts)
        report["replay"][Path(path).name] = totals
    return report


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--manifest", type=Path, required=True)
    parser.add_argument("--freeze", type=Path, default=DOCUMENT / "FIXTURE-FREEZE.json")
    parser.add_argument("--records", type=Path, nargs="*", default=[])
    parser.add_argument("--out-json", type=Path)
    parser.add_argument("--out-md", type=Path)
    args = parser.parse_args(argv)
    freeze = json.loads(args.freeze.read_text(encoding="utf-8"))
    manifest = json.loads(args.manifest.read_text(encoding="utf-8"))
    import openrouter_agent as agent  # noqa: PLC0415 (heavy; only for the committed notes)
    notes, _ = agent.committed_notes()

    def document_text(entry):
        return [b for f, _, b in notes if f == entry["fixture"]][entry["note_index"]]

    def read_records(path):
        return [json.loads(line) for line in Path(path).read_text(encoding="utf-8").splitlines() if line.strip()]

    report = run(manifest, freeze["sha256"]["development_documents"], document_text, args.records, read_records)
    if args.out_json:
        args.out_json.write_text(json.dumps(report, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    markdown = render_markdown(report)
    if args.out_md:
        args.out_md.write_text(markdown + "\n", encoding="utf-8")
    print(markdown)
    return 0


if __name__ == "__main__":
    sys.exit(main())
