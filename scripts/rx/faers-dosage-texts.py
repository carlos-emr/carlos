#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
# SPDX-License-Identifier: AGPL-3.0-or-later
"""Collect the dosage texts of the FDA's adverse-event files for SigRecordedAnswersUnitTest.

usage: faers-dosage-texts.py OUTPUT.tsv faers_ascii_2014q4.zip [...]

The quarterly files are at https://fis.fda.gov/extensions/FPD-QDE-FAERS/FPD-QDE-FAERS.html. Name the quarters used in
src/test/resources/prescript/sig/README.md. Only the text of the column "dose_vbm" is kept, and only a text that occurs
in the reports of at least MIN_CASES different cases. One case can hold many drug records, so counting records would let
in the wording of a single person's report. A text with a full calendar date is left out as well, and so is a note that
is no direction, such as a last date, a batch number or a remark about a patient's records. The answer columns are left
empty; run the test with -Dcarlos.sig.record=true to fill them.
"""
import collections
import io
import re
import sys
import zipfile

MIN_CASES = 10
LONGEST = 300
FULL_DATE = re.compile(
    r"\b\d{1,2}[-/ ]?(?:JAN|FEB|MAR|APR|MAY|JUN|JUL|AUG|SEP|OCT|NOV|DEC)[A-Z]*[-/ ]?(?:19|20)\d\d\b"  # 01-JAN-2018
    r"|\b\d{1,2}[-/]\d{1,2}[-/](?:19|20)\d\d\b"  # 31/12/2026
    r"|\b(?:19|20)\d\d-?(?:0[1-9]|1[0-2])-?(?:0[1-9]|[12]\d|3[01])\b",  # 20261231
    re.IGNORECASE)
NO_DIRECTION = re.compile(
    r"\b(?:date|until|discontinued in)\b[-: ]{0,3}(?:19|20)\d\d$"  # Last Admin Date: 2024
    r"|\bexpiration date\b|\bNDC\b|\bbatch number\b"  # about the package
    r"|\blisted among\b",  # AVANDIA WAS NOT LISTED AMONG THE PATIENT'S RECORDS
    re.IGNORECASE)
HEADING = ["directions", "quantity", "reason", "dose", "frequency", "length", "question"]


def dosage_texts(archive):
    """Yield the case number and the dosage text of every drug record in one quarterly archive."""
    with zipfile.ZipFile(archive) as files:
        names = [name for name in files.namelist()
                 if name.lower().rsplit("/", 1)[-1].startswith("drug") and name.lower().endswith(".txt")]
        if len(names) != 1:
            raise ValueError(f"{archive}: expected one DRUG text file, found {len(names)}")
        with files.open(names[0]) as raw:
            lines = io.TextIOWrapper(raw, encoding="latin-1", newline="")
            heading = [name.strip().lower() for name in next(lines).rstrip("\r\n").split("$")]
            column = heading.index("dose_vbm")
            case = heading.index("caseid")
            for line in lines:
                cells = line.rstrip("\r\n").split("$")
                if len(cells) > column:
                    text = " ".join(cells[column].split())
                    if text:
                        yield cells[case], text


def main(arguments):
    if len(arguments) < 2:
        sys.exit(__doc__)
    output, *archives = arguments
    cases = collections.defaultdict(set)
    for archive in archives:
        for case, text in dosage_texts(archive):
            if len(text) > LONGEST or FULL_DATE.search(text) or NO_DIRECTION.search(text):
                continue
            if len(cases[text]) < MIN_CASES:
                cases[text].add(case)
    texts = sorted(text for text, found in cases.items() if len(found) >= MIN_CASES)
    with open(output, "w", encoding="utf-8", newline="\n") as table:
        table.write("\t".join(HEADING) + "\n")
        for text in texts:
            table.write(text + "\t" * (len(HEADING) - 1) + "\n")
    print(f"{len(texts)} texts from {len(archives)} files")


if __name__ == "__main__":
    main(sys.argv[1:])
