#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""Every refused document of PDF (or clean-note) run files, by the check that fired. No model, no network.

For each refused record it reads the review trace's last entry (what the host's mechanical checks and the reviewer reported on
the last draft) and the record's error, and names the check: negation (meaning_checks "contradicts the source"), actor (a person
the source never names), side (a side the source does not give), numeric (a number the citations do not hold), status_word (the
Java host's rule), clinical_label (an inferred label such as fever), generalizes, lexical (a point without a word of its
quote), guard (a long document the host cannot split), or review (the reviewer's own issue: nothing the host's code can name).
A refusal is listed under every check present in it. The flagged text is the issue itself, which quotes the phrase the check
fired on; documents are FAKE and development-only (a record from the holdout split is refused by this tool).

  refusal_breakdown.py --out-md R.md --out-json R.json RUN1.jsonl [RUN2.jsonl ...]
"""
import argparse
import json
import sys
from collections import Counter, defaultdict
from pathlib import Path

CHECKS = (
    ("negation", "contradicts the source"),
    ("actor", "introduces a person"),
    ("side", "introduces a side"),
    ("numeric", "includes a numeric value absent"),
    ("status_word", "states a status"),
    ("clinical_label", "introduces a clinical label"),
    ("generalizes", "generalizes specific findings"),
)
# The hollow-document refusal (document_distill.NO_STRUCTURE_REFUSAL): "its sections could not be recognised".
GUARD_MARK = "its sections could not be recognised"
LEXICAL_MARK = "lacks lexical support"


def name_of(record):
    return record.get("name") or record.get("label") or "?"


def classify(record):
    """The sorted set of checks that fired in a refused record, and the (check, issue text) pairs."""
    issues, error = [], str(record.get("error") or "")
    for entry in record.get("review_trace") or []:
        if isinstance(entry, dict) and isinstance(entry.get("issues"), list):
            issues = entry["issues"]  # the LAST entry that carries issues
    found, pairs = set(), []
    for issue in dict.fromkeys(issues):
        matched = False
        for check, mark in CHECKS:
            if mark in issue:
                found.add(check)
                pairs.append((check, issue))
                matched = True
        if not matched:
            found.add("review")
            pairs.append(("review", issue))
    if GUARD_MARK in error:
        found.add("guard")
        pairs.append(("guard", error))
    if LEXICAL_MARK in error:
        found.add("lexical")
        pairs.append(("lexical", error))
    if not found:
        found.add("other")
        pairs.append(("other", error[:200]))
    return sorted(found), pairs


def run(paths):
    refused, runs = [], {}
    for path in paths:
        records = [json.loads(line) for line in Path(path).read_text(encoding="utf-8").splitlines() if line.strip()]
        if any(r.get("split") == "holdout" for r in records):
            sys.exit("development records only")
        runs[Path(path).name] = {"documents": len(records), "answered": sum(1 for r in records if r.get("accepted"))}
        for record in records:
            if record.get("accepted"):
                continue
            checks, pairs = classify(record)
            refused.append({"run": Path(path).name, "document": name_of(record), "layout": record.get("layout", ""),
                            "checks": checks, "issues": pairs})
    return runs, refused


def render(runs, refused):
    per_check = Counter(check for r in refused for check in r["checks"])
    only_review = sum(1 for r in refused if r["checks"] == ["review"])
    lines = ["# Refusals by the check that fired", "",
             "| run | documents | answered | refused |", "| --- | ---: | ---: | ---: |"]
    for name, row in runs.items():
        lines.append(f"| {name} | {row['documents']} | {row['answered']} | {row['documents'] - row['answered']} |")
    lines += ["", f"{len(refused)} refusals; a refusal is counted under every check present in it. "
              f"Refusals with ONLY the reviewer's issues: {only_review}.", "",
              "| check | refusals |", "| --- | ---: |"]
    lines += [f"| {check} | {count} |" for check, count in sorted(per_check.items(), key=lambda kv: (-kv[1], kv[0]))]
    by_document = defaultdict(list)
    for r in refused:
        by_document[(r["document"], r["layout"])].append(r)
    lines += ["", "## By document", "", "| document | layout | refused in runs | checks |", "| --- | --- | ---: | --- |"]
    for (document, layout), rows in sorted(by_document.items()):
        checks = sorted({c for r in rows for c in r["checks"]})
        lines.append(f"| {document} | {layout} | {len(rows)} | {', '.join(checks)} |")
    lines += ["", "## Every refusal, with what the check flagged", ""]
    for r in refused:
        lines.append(f"- **{r['document']}** ({r['layout']}, {r['run']}): {', '.join(r['checks'])}")
        for check, issue in r["issues"][:4]:
            lines.append(f"  - `{check}`: {issue[:300]}")
    return "\n".join(lines) + "\n"


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--out-md", type=Path, required=True)
    parser.add_argument("--out-json", type=Path, required=True)
    parser.add_argument("runs", type=Path, nargs="+")
    args = parser.parse_args()
    runs, refused = run(args.runs)
    args.out_md.write_text(render(runs, refused), encoding="utf-8")
    args.out_json.write_text(json.dumps({"runs": runs, "refused": refused}, indent=1, ensure_ascii=False) + "\n", encoding="utf-8")
    print(render(runs, refused).split("## By document")[0])


if __name__ == "__main__":
    main()
