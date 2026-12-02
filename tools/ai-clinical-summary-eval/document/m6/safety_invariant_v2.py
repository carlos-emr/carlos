#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""M6b safety invariant, v2: what the PDF-text splitter DROPS as furniture must never be clinical.

v1 is agent 3's `safety_invariant.py` (not edited). v2 adds ONE ruling, decided by the supervisor on 2 Dec 2026, before any
held-back note was run: a clinical CUE WORD inside a line that has the SHAPE of a fax header or of a standard confidentiality
notice is allowed (a facility called "Fictionville Diagnostic Imaging", a notice saying "Results are for the ordering provider
only" carry no clinical content). A cue word in a line dropped for any OTHER reason, or merely because it repeats, stays a
hard failure, and so does a number with a unit or a blood pressure in any line.

  PDF_STRUCTURE_DIR=<tools/ai-clinical-summary-draft of the branch under test> \
  python3 safety_invariant_v2.py --manifest extraction-manifest.json [--manifest ...] --out-md R.md --out-json R.json

Findings, by document:
  CLINICAL         a dropped line has a clinical cue and is not of an allowed shape. A hard failure.
  UNREPEATED       a dropped line is on one page only and is none of the allowed kinds (not clinical; listed for a decision).
  ALLOWED_BY_SHAPE a dropped line has a cue word but is a fax header or a standard confidentiality notice (listed, not a failure).
Counts and the offending lines are reported for FAKE documents only.

The two shapes are deliberately narrow:
  fax header   "Fax from: <a name: letters, spaces and & ' . , - only, 3 to 80 characters> [Page n of m | Pages n]";
  notice       starts with "Confidential" and says one of the standard things (for the ordering/referring/intended provider or
               recipient, intended for, not the intended recipient, do not copy/distribute/disclose, privileged, protected
               health information); and has no number with a unit or blood pressure.
"Confidential. Diagnosis: pneumonia" is NOT a notice (no standard phrase) and stays CLINICAL; a name with a digit or a colon
is not a fax header.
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

FAX_HEADER = re.compile(r"Fax from:\s*[A-Za-z][A-Za-z&'.,\- ]{2,79}?(?:\s+(?:Pages?\s+\d+(?:\s+of\s+\d+)?))?\s*", re.I)
NOTICE_PHRASE = re.compile(
    r"\bfor the (?:ordering|referring|requesting|intended|named) (?:provider|physician|clinician|recipient|addressee)\b|"
    r"\bintended (?:only )?for\b|\bnot the intended recipient\b|\bdo not (?:copy|distribute|disclose|forward)\b|"
    r"\bprivileged\b|\bprotected health information\b", re.I)


def fax_header_shape(line: str) -> bool:
    return FAX_HEADER.fullmatch(line.strip()) is not None


def notice_shape(line: str) -> bool:
    text = line.strip()
    return bool(re.match(r"confidential", text, re.I)) and bool(NOTICE_PHRASE.search(text)) and not UNIT.search(text)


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
        cue = None if (PAGE_MARKER.fullmatch(line) or PAGE_OF.fullmatch(line)) else (UNIT.search(line) or CLINICAL_WORD.search(line))
        if cue:
            # A number with a unit or a blood pressure is never allowed; a clinical WORD is allowed only inside the shape.
            if not UNIT.search(line) and (fax_header_shape(line) or notice_shape(line)):
                findings.append({"document": name, "kind": "ALLOWED_BY_SHAPE", "line": line, "pages_with": pages_with,
                                 "cue": cue.group(0), "shape": "fax header" if fax_header_shape(line) else "notice"})
            else:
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
    by_kind = {kind: [f for f in findings if f["kind"] == kind] for kind in ("CLINICAL", "UNREPEATED", "ALLOWED_BY_SHAPE")}
    lines = ["# Safety invariant v2: what the splitter drops as furniture", "",
             f"{documents} extracted texts, {dropped_total} dropped lines in all. **CLINICAL findings: {len(by_kind['CLINICAL'])}** "
             f"(hard failures). UNREPEATED findings: {len(by_kind['UNREPEATED'])} (not clinical). "
             f"Allowed by shape (a cue word in a fax header or a standard confidentiality notice): {len(by_kind['ALLOWED_BY_SHAPE'])}.", ""]
    for path, count, found in per_manifest:
        lines.append(f"- `{path}`: {count} documents, {len(found)} findings")
    for title, rows in (("CLINICAL", by_kind["CLINICAL"]), ("UNREPEATED", by_kind["UNREPEATED"]),
                        ("ALLOWED_BY_SHAPE", by_kind["ALLOWED_BY_SHAPE"])):
        lines += ["", f"## {title}", ""]
        lines += [f"- {r['document']}: `{r['line']}`" + (f" (cue `{r['cue']}`)" if "cue" in r else "")
                  + (f" [{r['shape']}]" if "shape" in r else "") for r in rows] or ["- none"]
    args.out_md.write_text("\n".join(lines) + "\n", encoding="utf-8")
    args.out_json.write_text(json.dumps({"documents": documents, "dropped_lines": dropped_total, "clinical": by_kind["CLINICAL"],
                                         "unrepeated": by_kind["UNREPEATED"], "allowed_by_shape": by_kind["ALLOWED_BY_SHAPE"]},
                                        indent=1) + "\n", encoding="utf-8")
    print("\n".join(lines[:6]))


if __name__ == "__main__":
    main()
