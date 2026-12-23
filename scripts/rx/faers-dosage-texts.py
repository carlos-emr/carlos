#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
# SPDX-License-Identifier: AGPL-3.0-or-later
"""Collect the dosage texts of the FDA's adverse-event files for SigRecordedAnswersUnitTest.

usage: faers-dosage-texts.py OUTPUT.tsv faers_ascii_2014q4.zip [...]

The quarterly files are at https://fis.fda.gov/extensions/FPD-QDE-FAERS/FPD-QDE-FAERS.html. Only the text of the
column "dose_vbm" is kept, and only a text that occurs in at least MIN_USES drug records: nothing links it to a
report, a person or a drug. The answer columns are left empty; run the test with -Dcarlos.sig.record=true to fill them.
"""
import collections
import io
import sys
import zipfile

MIN_USES = 10
LONGEST = 300
HEADING = ["directions", "quantity", "reason", "dose", "frequency", "length", "question"]


def dosage_texts(archive):
    """Yield the dosage text of every drug record in one quarterly archive."""
    with zipfile.ZipFile(archive) as files:
        names = [name for name in files.namelist()
                 if name.lower().rsplit("/", 1)[-1].startswith("drug") and name.lower().endswith(".txt")]
        if len(names) != 1:
            raise ValueError(f"{archive}: expected one DRUG text file, found {len(names)}")
        with files.open(names[0]) as raw:
            lines = io.TextIOWrapper(raw, encoding="latin-1", newline="")
            heading = [name.strip().lower() for name in next(lines).rstrip("\r\n").split("$")]
            column = heading.index("dose_vbm")
            for line in lines:
                cells = line.rstrip("\r\n").split("$")
                if len(cells) > column:
                    text = " ".join(cells[column].split())
                    if text:
                        yield text


def main(arguments):
    if len(arguments) < 2:
        sys.exit(__doc__)
    output, *archives = arguments
    uses = collections.Counter()
    for archive in archives:
        uses.update(dosage_texts(archive))
    texts = sorted(text for text, count in uses.items() if count >= MIN_USES and len(text) <= LONGEST)
    with open(output, "w", encoding="utf-8", newline="\n") as table:
        table.write("\t".join(HEADING) + "\n")
        for text in texts:
            table.write(text + "\t" * (len(HEADING) - 1) + "\n")
    print(f"{len(texts)} texts from {len(archives)} files")


if __name__ == "__main__":
    main(sys.argv[1:])
