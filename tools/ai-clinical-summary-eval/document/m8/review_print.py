#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""The BLINDED review sheet on paper, and the way typed verdicts come back from it (`review_sheet.py print` / `import`).

The second reviewer works from a printout. `print` turns a blinded `review.csv` (the one `review_sheet.py generate` writes) into one
printable page file: a cover, then one block per row with the row number, the statement, the document's passage, a marker when the
statement IS the document's own words, five boxes (Correct / Wrong / Not supported / Misleading quote / Shouldn't be here) and a
comment line. Nothing on it says which summary wrote a row, what kind of row it is, which rule flagged it, or the row's id: those
stay in the CSV and in the key file the reviewers never see (`--hints` adds the sheet's own flags and negated-finding hint, which
are about the passage, not about who wrote the row).

`import` reads the verdicts someone TYPED from the paper (one line per row: row number, box, optional comment and facts) and writes
the filled `review.csv` that `review_sheet.py check` reads. Every refusal of `check` still applies, and so does one more: the typed
file must carry the sheet code printed on every page, so verdicts typed from another printout cannot land on this sheet.

The blinded sheet has one word, `misleading`, for a quote that misleads and for a line that should not be there (the key says
which a row is, `review_sheet.normalised_verdict`). Both boxes write `misleading`; a tick in "Shouldn't be here" also writes
"[shouldn't be here]" in the note, so the distinction the reviewer made is not lost. A blank box is PENDING, never correct.
"""
import csv
import hashlib
import html
import re
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import review_sheet  # noqa: E402

# (box key, label on paper, the blinded sheet's verdict word it writes)
BOXES = (("correct", "Correct", "correct"), ("wrong", "Wrong", "wrong"), ("unsupported", "Not supported", "unsupported"),
         ("misleading_quote", "Misleading quote", "misleading"), ("not_here", "Shouldn't be here", "misleading"))
VERDICT_OF = {key: verdict for key, _label, verdict in BOXES}
NOT_HERE_NOTE = "[shouldn't be here]"
# What a person types, folded to letters only: the label, the blinded word, or the one letter of the box.
ALIASES = {"correct": "correct", "c": "correct", "wrong": "wrong", "w": "wrong",
           "notsupported": "unsupported", "unsupported": "unsupported", "n": "unsupported",
           "misleadingquote": "misleading_quote", "misleading": "misleading_quote", "m": "misleading_quote",
           "shouldntbehere": "not_here", "shouldnotbehere": "not_here", "s": "not_here"}
TYPED_COLUMNS = {"row", "verdict", "comment", "facts"}
CODE_LENGTH = 8


def sheet_code(rows):
    """Eight hex characters naming the sheet: the sha256 of its review ids in order. Printed on every page; a typed verdict file
    must give it back. It does not change when the sheet is filled in (the ids are locked columns)."""
    return hashlib.sha256("\n".join(row["review_id"] for row in rows).encode("utf-8")).hexdigest()[:CODE_LENGTH]


def read_blind_sheet(path):
    """The rows of a blinded sheet. A sheet with a `kind` column (the candidate-only sheet) is refused: it names what each row is."""
    try:
        rows = review_sheet.read_sheet(path, review_sheet.BLIND_FIELDS)
    except ValueError:
        raise ValueError("only a BLINDED sheet is printed or imported (generate it with --baseline-runs): "
                         "this one does not have the blinded sheet's columns") from None
    if not rows:
        raise ValueError("the sheet has no rows")
    return rows


def evidence_pieces(row):
    return [piece for piece in row["evidence"].split(review_sheet.SEPARATOR) if piece.strip()]


def is_own_words(row):
    """The statement is its passage word for word (what the host shows as the document's own words)."""
    return review_sheet.own_words_point({"text": row["text"], "evidence": evidence_pieces(row)})


STYLE = """
@page { size: Letter; margin: 14mm; }
body { font: 11pt/1.4 Georgia, 'Times New Roman', serif; color: #000; margin: 0; }
h1 { font-size: 16pt; margin: 0 0 6pt; } p { margin: 4pt 0; }
.cover { page-break-after: always; }
.cover li { margin: 3pt 0; }
.fields p { margin: 10pt 0; }
.row { border: 1.2pt solid #000; padding: 8pt 10pt; margin: 0 0 9pt; break-inside: avoid; page-break-inside: avoid; }
.head { display: flex; justify-content: space-between; font: bold 10pt/1.2 Arial, sans-serif; border-bottom: .6pt solid #000; padding-bottom: 3pt; margin-bottom: 5pt; }
.label { font: bold 8.5pt/1.2 Arial, sans-serif; text-transform: uppercase; letter-spacing: .04em; margin-top: 5pt; }
.statement { font-size: 12pt; font-weight: bold; margin: 2pt 0 4pt; }
.passage { margin: 2pt 0 2pt 8pt; padding-left: 7pt; border-left: 2.5pt solid #000; white-space: pre-wrap; }
.own { font: bold 9.5pt/1.3 Arial, sans-serif; border: .8pt dashed #000; padding: 2pt 5pt; margin: 4pt 0; display: inline-block; }
.hint { font: 9pt/1.3 Arial, sans-serif; margin: 2pt 0; }
.boxes { display: flex; flex-wrap: wrap; gap: 4pt 16pt; margin: 8pt 0 4pt; font: 10.5pt Arial, sans-serif; }
.box { display: inline-block; width: 11pt; height: 11pt; border: 1.2pt solid #000; vertical-align: -2pt; margin-right: 4pt; }
.comment { margin-top: 8pt; font: 9.5pt Arial, sans-serif; }
.line { display: inline-block; width: 78%; border-bottom: .6pt solid #000; height: 11pt; vertical-align: bottom; }
.facts { margin-top: 5pt; font: 9.5pt Arial, sans-serif; }
@media screen { body { max-width: 190mm; margin: 12mm auto; } }
"""

COVER = """<section class="cover">
<h1>Review sheet</h1>
<p><strong>Clinical validity: not established. Every note here is FAKE and synthetic.</strong></p>
<p>Sheet code <strong>{code}</strong> &middot; {count} rows &middot; you are not told which summary wrote a row, and the rows are in no particular order.</p>
<ol>
<li>Read the statement, then the passage from the document next to it. The passage is the document's own words.</li>
<li>Tick <strong>one</strong> box per row. Leave the row empty if you have not decided: an empty row is never read as correct.</li>
<li><strong>Correct</strong>: the statement says what the passage says. <strong>Wrong</strong>: it says something the passage contradicts or does not say.
<strong>Not supported</strong>: nothing in the passage supports it. <strong>Misleading quote</strong>: the words are the document's, but shown here they would mislead.
<strong>Shouldn't be here</strong>: a line added from the document that should not appear in the summary.</li>
<li>Where a row says "Facts", write the ids of the facts the statement confirms on the line. A right sentence alone confirms no fact.</li>
<li>Use the comment line for anything that does not fit a box.</li>
</ol>
<div class="fields"><p>Reviewer: <span class="line" style="width:45%"></span></p><p>Date: <span class="line" style="width:30%"></span></p></div>
</section>"""


def render(rows, hints=False):
    """The printable page file (HTML, to print from a browser) for the blinded ``rows``."""
    code, total = sheet_code(rows), len(rows)
    blocks = [COVER.format(code=code, count=total)]
    for number, row in enumerate(rows, 1):
        parts = [f'<div class="row"><div class="head"><span>Row {number} of {total}</span><span>{html.escape(row["document"])}</span>'
                 f'<span>Sheet {code}</span></div>',
                 '<div class="label">Statement</div>', f'<div class="statement">{html.escape(row["text"])}</div>']
        if is_own_words(row):
            parts.append("<div class=\"own\">This is the document's own words, copied (not written by the AI).</div>")
        else:
            parts.append('<div class="label">Passage from the document</div>')
            parts += [f'<div class="passage">{html.escape(piece)}</div>' for piece in evidence_pieces(row)]
        if hints:
            if row["flags"]:
                parts.append(f'<div class="hint">Note: {html.escape(row["flags"])}</div>')
            if row["mentions_negated"] == "yes":
                parts.append(f'<div class="hint">The passage records as negative: {html.escape(row["negated_in_source"])}</div>')
        parts.append('<div class="boxes">' + "".join(f'<span><span class="box"></span>{html.escape(label)}</span>'
                                                      for _key, label, _verdict in BOXES) + "</div>")
        if row["facts"].strip():
            parts.append(f'<div class="facts">Facts: {html.escape(row["facts"])} &middot; facts this statement confirms: '
                         '<span class="line" style="width:35%"></span></div>')
        parts.append('<div class="comment">Comment: <span class="line"></span></div></div>')
        blocks.append("".join(parts))
    return ("<!doctype html><html lang=\"en\"><head><meta charset=\"utf-8\"><title>Review sheet " + code + "</title><style>"
            + STYLE + "</style></head><body>" + "\n".join(blocks) + "</body></html>\n")


def fold(word):
    return re.sub(r"[^a-z]", "", (word or "").lower())


def read_typed(path):
    """The typed verdict lines: [{row, verdict, comment, facts}] as text. Refuses a column that is not one of the four."""
    with open(path, newline="", encoding="utf-8") as source:
        reader = csv.DictReader(source)
        names = reader.fieldnames or []
        if len(set(names)) != len(names) or not {"row", "verdict"} <= set(names) or not set(names) <= TYPED_COLUMNS:
            raise ValueError("the typed file's columns must be row, verdict and optionally comment and facts")
        lines = []
        for line in reader:
            if None in line:
                raise ValueError("a typed line has extra columns")
            lines.append({name: (line.get(name) or "").strip() for name in TYPED_COLUMNS})
        return lines


def fill(rows, typed, code, reviewer, date):
    """The sheet's rows with the typed verdicts written in (new dicts; ``rows`` is not changed). Refuses a wrong sheet code, a row
    number that is not on the sheet or is typed twice, a box that is not one of the five (or two in one line), a fact the row's
    own facts do not name, and a missing reviewer or date. A row not typed stays blank = pending."""
    if (code or "").strip().lower() != sheet_code(rows):
        raise ValueError("the sheet code is not the code of this sheet: the verdicts were typed from another printout")
    if not (reviewer or "").strip() or not (date or "").strip():
        raise ValueError("a reviewer and a date are needed")
    filled = [dict(row, verdict="", confirmed_facts="", reviewer="", date="", note="") for row in rows]
    seen = set()
    for line in typed:
        if not re.fullmatch(r"[1-9][0-9]*", line["row"]) or int(line["row"]) > len(rows):
            raise ValueError(f"typed row {line['row']!r} is not a row of this sheet (1 to {len(rows)})")
        number = int(line["row"])
        if number in seen:
            raise ValueError(f"row {number} is typed twice")
        seen.add(number)
        target = filled[number - 1]
        box = None
        if line["verdict"]:
            box = ALIASES.get(fold(line["verdict"]))
            if box is None:
                raise ValueError(f"row {number}: {line['verdict']!r} is not one of the five boxes (one box per row)")
            target["verdict"] = VERDICT_OF[box]
        note = " ".join(line["comment"].split())
        if box == "not_here":
            note = (note + " " + NOT_HERE_NOTE).strip()
        target["note"] = note
        facts = line["facts"].split()
        if facts and not set(facts) <= set(rows[number - 1]["facts"].split()):
            raise ValueError(f"row {number}: a fact the row's own facts do not name")
        target["confirmed_facts"] = " ".join(facts)
        if target["verdict"] or note or facts:
            target["reviewer"], target["date"] = reviewer.strip(), date.strip()
    # The filled sheet must be one `check` accepts: a self-check with the same rules (locked columns, one vocabulary).
    review_sheet.check_blind_sheet(filled, rows)
    return filled


def write_filled(path, rows):
    with Path(path).open("w", newline="", encoding="utf-8") as target:
        writer = csv.DictWriter(target, fieldnames=review_sheet.BLIND_FIELDS, extrasaction="ignore")
        writer.writeheader()
        writer.writerows(rows)


def run_print(sheet, out, hints=False):
    rows = read_blind_sheet(sheet)
    if Path(out).exists():
        raise ValueError("the print file exists: it is never overwritten")
    Path(out).write_text(render(rows, hints), encoding="utf-8")
    return {"rows": len(rows), "code": sheet_code(rows), "file": str(out)}


def run_import(sheet, typed, code, reviewer, date, out):
    rows = read_blind_sheet(sheet)
    if Path(out).exists():
        raise ValueError("the filled sheet exists: it is never overwritten")
    filled = fill(rows, read_typed(typed), code, reviewer, date)
    write_filled(out, filled)
    answered = sum(1 for row in filled if row["verdict"])
    return {"rows": len(rows), "answered": answered, "pending": len(rows) - answered, "code": sheet_code(rows)}
