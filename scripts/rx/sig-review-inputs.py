#!/usr/bin/env python3
# SPDX-FileCopyrightText: 2026 CARLOS Contributors
# SPDX-License-Identifier: AGPL-3.0-or-later
"""Print the unscored selection for #7628, using only the original directions as input.

Run from the repository root. Compare exact wording before assigning a group, and retain
file order within groups. PX numbers refer to source lines including the header.
"""
import re
import subprocess

REVISION = "a04c3719cec7f016a23eac99db2bb241a82ce1e8"
ROOT = "src/test/resources/prescript/sig/"
GROUPS = (
    re.compile(r"\bpuis\b.*\bpuis\b", re.I),
    re.compile(r"\bjour\s+\d+\b", re.I),
    re.compile(r"\b(?:lundi|mardi|mercredi|jeudi|vendredi|samedi|dimanche)s?\b", re.I),
    re.compile(r"\bpuis\b", re.I),
)


def git(*args):
    return subprocess.check_output(["git", *args], encoding="utf-8").splitlines()


def directions(path):
    header, *lines = git("show", f"{REVISION}:{path}")
    if header.split("\t")[0] != "directions":
        raise ValueError(f"Missing directions column in {path}")
    return [line.partition("\t")[0] for line in lines]


def main():
    files = git("ls-tree", "-r", "--name-only", REVISION, ROOT + "answer-key/")
    known = {text for name in files if name.endswith(".tsv") for text in directions(name)}
    groups = [[] for _ in GROUPS]
    for number, text in enumerate(directions(ROOT + "recorded/pxcorpus.tsv"), 2):
        if text in known:
            continue
        for pattern, group in zip(GROUPS, groups):
            if pattern.search(text):
                group.append((number, text))
                break
    if list(map(len, groups)) != [13, 15, 11, 66]:
        raise ValueError("Unexpected selection at pinned revision")
    print("""<!-- SPDX-FileCopyrightText: 2022 Ali Can Kocabiyikoglu, François Portet, Prudence Gibert, Hervé Blanchon, Jean-Marc Babouchkine and Gaëtan Gavazzi -->
<!-- SPDX-FileCopyrightText: 2026 CARLOS Contributors -->
<!-- SPDX-License-Identifier: CC-BY-4.0 AND AGPL-3.0-or-later -->

# Independent review of French prescription directions

Use a separate copy per reviewer. Record your ID, date and language expertise.
No product selection is supplied. Record language, dose, units, timing, site, conditions,
duration, phase boundaries, product assumptions, first fill, upper bound, clarification,
save decision and risk for each ID. Leave unresolved readings open.

The original wording comes from [PxCorpus](https://doi.org/10.5281/zenodo.6482587),
Kocabiyikoglu, Portet, Gibert, Blanchon, Babouchkine and Gavazzi (2022),
[CC BY 4.0](https://creativecommons.org/licenses/by/4.0/). PX IDs identify lines in the
CARLOS transcript selection, including its header. The selection and order are new.
The source authors do not endorse this exercise.""")
    for batch, cases in enumerate((groups[0] + groups[1], groups[2] + groups[3]), 1):
        print(f"\n## Batch {batch}\n\n| ID | Directions |\n| --- | --- |")
        for number, text in cases:
            print(f"| PX-{number:04} | {text} |")


if __name__ == "__main__":
    main()
