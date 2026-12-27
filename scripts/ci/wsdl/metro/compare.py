# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Keep exact byte comparisons authoritative. XML normalization is diagnostic only."""
import argparse
from collections import Counter
import csv
from pathlib import Path
import xml.etree.ElementTree as ET


COUNTS = {"wsdl": 13, "call": 76, "fault": 8, "rest": 3, "profile": 6}


def read_cases(directory):
    with (directory / "cases.tsv").open(newline="") as report:
        rows = list(csv.DictReader(report, delimiter="\t"))
    cases = {row["key"]: row for row in rows}
    if len(cases) != len(rows) or Counter(row["group"] for row in rows) != COUNTS:
        raise ValueError(f"Incomplete or repeated cases in {directory}")
    return cases


def xml(body, group):
    # Only local synthetic fixtures. Preserve text in responses and resolve QName values.
    return ET.canonicalize(body, rewrite_prefixes=True, strip_text=group == "wsdl",
                           qname_aware_attrs={"type", "ref", "element", "base", "binding", "message"},
                           qname_aware_tags={"faultcode"})


def compare(root, provider):
    control = read_cases(root / "control")
    trial = read_cases(root / provider)
    if control.keys() != trial.keys():
        raise ValueError("Control and trial used different requests")
    rows = []
    for key, baseline in control.items():
        candidate = trial[key]
        group = baseline["group"]
        if (baseline["expected"] != baseline["status"] or baseline["dispatch"] != "true"
                or baseline["exact"] != "true" or candidate["group"] != group):
            raise ValueError(f"Invalid control or case definition for {key}")
        if group in ("call", "fault", "profile"):
            requested = key if group == "profile" and key != "unknown" else "published"
            if baseline["profile"] != requested or "X-Carlos-XML-Profile" not in baseline["vary"].split(","):
                raise ValueError(f"Missing control XML profile headers for {key}")
        filename = key.replace("/", "_") + ".body"
        left, right = [(root / side / filename).read_bytes() for side in ("control", provider)]
        exact = left == right and candidate["exact"] == "true"
        structural = "-"
        if group != "rest":
            try:
                structural = xml(left, group) == xml(right, group)
            except (ValueError, ET.ParseError):
                structural = False
        rows.append({"case": key, "group": group, "status": baseline["status"] == candidate["status"],
                     "dispatch": candidate["dispatch"] == "true", "body": exact, "xml": structural,
                     "headers": all(baseline[name] == candidate[name] for name in ("profile", "vary", "contentType"))})
    with (root / provider / "comparison.tsv").open("w", newline="") as output:
        writer = csv.DictWriter(output, fieldnames=rows[0].keys(), delimiter="\t")
        writer.writeheader()
        writer.writerows(rows)
    for group, total in COUNTS.items():
        items = [row for row in rows if row["group"] == group]
        matches = [f"{field}={sum(row[field] is True for row in items)}/{total}"
                   for field in ("status", "dispatch", "body", "headers", "xml")
                   if group != "rest" or field != "xml"]
        print(provider, group, *matches)
    return all(row[field] for row in rows for field in ("status", "dispatch", "body", "headers"))


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("root", type=Path)
    parser.add_argument("--report-only", action="store_true")
    args = parser.parse_args(argv)
    if not compare(args.root, "easy"):
        raise SystemExit("CXF with EasyWSDL no longer matches the control")
    matched = compare(args.root, "trial")
    if not matched:
        print("Metro differs from the published contracts. See trial/comparison.tsv and the response directories.")
        if not args.report_only:
            raise SystemExit(1)


if __name__ == "__main__":
    main()
