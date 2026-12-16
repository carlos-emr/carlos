#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""M6b safety invariant for structure recovery: what the PDF-text splitter DROPS as furniture must never be clinical.

    PDF_STRUCTURE_DIR=<tools/ai-clinical-summary-draft of the branch under test> \
    python3 safety_invariant.py --manifest extraction-manifest.json [--manifest ...] --out-md R.md --out-json R.json

For every extracted text, `pdf_structure.boilerplate_lines(text)` is the set of stripped lines the splitter treats as
letterhead, footer or page furniture (the lines it keeps out of what the model sees). Each such line must be one of:
  - a "Page N:" marker or a "Page n of m" line,
  - a fax or telephone line (a number after Tel/Fax, or "Fax from:"),
  - a confidentiality notice, or
  - a line repeated on at least two pages,
AND must carry no clinical content. Findings, by document:
  CLINICAL   a dropped line has a clinical cue: a number with a unit, a blood pressure, or a clinical word (impression, plan,
             medication, diagnosis, history, allergy, examination, result, recommend, ...). A hard failure.
  UNREPEATED a dropped line is on one page only and is none of the allowed kinds (for example the clinic's name above its
             phone number on page 1): not clinical, but the rule as written would not allow it; listed for a decision.
Counts and the offending lines are reported for FAKE documents only (the lines are printed because they are the finding).
"""
from __future__ import annotations

import argparse
import importlib
import json
import os
import re
import sys
from pathlib import Path

PAGE_MARKER = re.compile(r"Page \d+:")
PAGE_OF = re.compile(r"Page \d+ of \d+")
PHONE_OR_FAX = re.compile(r"\b(?:Tel|Telephone|Phone|Fax)\b[ .:]*\+?\d[\d\-() ]{6,}|\bFax from:|\bFAX\b", re.I)
CONFIDENTIAL = re.compile(r"confidential", re.I)
UNIT = re.compile(r"\d\s?(?:mg|mcg|g/L|mmol|umol|mL|kg|cm|mm|bpm|%|mmHg|IU|mIU|pmol)\b|\b\d{2,3}/\d{2,3}\b", re.I)
CLINICAL_WORD = re.compile(
    r"\b(?:impression|plan|assessment|diagnos\w*|medications?|allerg\w*|examination|exam|findings?|results?|history|"
    r"recommend\w*|dose|prescri\w*|symptoms?|treatment|follow-up|discharge medications|observations?)\b", re.I)


def pages_of(text: str) -> list[str]:
    parts = re.split(r"(?m)^Page \d+:\s*$", text)
    return [p for p in parts[1:]] if len(parts) > 1 else [text]


def check(name: str, text: str, boilerplate) -> list[dict]:
    findings = []
    pages = pages_of(text)
    for line in sorted(boilerplate(text)):
        if not line.strip():
            continue
        pages_with = sum(1 for p in pages if line in (l.strip() for l in p.split("\n")))
        allowed = (PAGE_MARKER.fullmatch(line) or PAGE_OF.fullmatch(line) or PHONE_OR_FAX.search(line)
                   or CONFIDENTIAL.search(line) or pages_with >= 2)
        # A page marker or a Page n of m line carries no content by construction; every other line is read for cues.
        cue = None if (PAGE_MARKER.fullmatch(line) or PAGE_OF.fullmatch(line)) else (UNIT.search(line) or CLINICAL_WORD.search(line))
        if cue:
            findings.append({"document": name, "kind": "CLINICAL", "line": line, "pages_with": pages_with, "cue": cue.group(0)})
        elif not allowed:
            findings.append({"document": name, "kind": "UNREPEATED", "line": line, "pages_with": pages_with})
    return findings


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--manifest", type=Path, action="append", required=True)
    parser.add_argument("--out-md", type=Path, required=True)
    parser.add_argument("--out-json", type=Path, required=True)
    args = parser.parse_args()
    directory = os.environ.get("PDF_STRUCTURE_DIR")
    if not directory:
        sys.exit("set PDF_STRUCTURE_DIR to the tools/ai-clinical-summary-draft of the branch under test")
    sys.path.insert(0, directory)
    boilerplate = importlib.import_module("pdf_structure").boilerplate_lines
    documents, dropped_total, findings = 0, 0, []
    per_manifest = []
    for path in args.manifest:
        entries = json.loads(path.read_text(encoding="utf-8"))["entries"]
        found = []
        for entry in entries:
            documents += 1
            dropped_total += len(boilerplate(entry["text"]))
            found += check(f"{path.parent.name}/{entry['name']}", entry["text"], boilerplate)
        per_manifest.append((str(path), len(entries), found))
        findings += found
    clinical = [f for f in findings if f["kind"] == "CLINICAL"]
    unrepeated = [f for f in findings if f["kind"] == "UNREPEATED"]
    lines = ["# Safety invariant: what the splitter drops as furniture", "",
             f"{documents} extracted texts, {dropped_total} dropped lines in all. **CLINICAL findings: {len(clinical)}** (hard failures). "
             f"UNREPEATED findings: {len(unrepeated)} (not clinical; a line on one page only that is not a page marker, fax or phone line or confidentiality notice).", ""]
    for path, count, found in per_manifest:
        lines.append(f"- `{path}`: {count} documents, {len(found)} findings")
    for title, rows in (("CLINICAL", clinical), ("UNREPEATED", unrepeated)):
        lines += ["", f"## {title}", ""]
        lines += [f"- {r['document']}: `{r['line']}`" + (f" (cue `{r['cue']}`)" if "cue" in r else "") for r in rows] or ["- none"]
    args.out_md.write_text("\n".join(lines) + "\n", encoding="utf-8")
    args.out_json.write_text(json.dumps({"documents": documents, "dropped_lines": dropped_total, "clinical": clinical,
                                         "unrepeated": unrepeated}, indent=1) + "\n", encoding="utf-8")
    print("\n".join(lines[:6]))


if __name__ == "__main__":
    main()
