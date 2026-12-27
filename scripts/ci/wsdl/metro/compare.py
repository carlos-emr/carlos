# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Compare Metro XML contracts and keep exact byte checks for REST and the EasyWSDL control."""
import argparse
from collections import Counter
import csv
from pathlib import Path
import re
import subprocess
import xml.etree.ElementTree as ET


COUNTS = {"wsdl": 13, "call": 76, "fault": 8, "rest": 3, "profile": 6}
COMPATIBILITY = {"metadata": 5, "http": 6, "arguments": 9, "date": 75, "values": 30}
SOAP = {"call", "fault", "profile"}


def read_cases(directory, filename="cases.tsv", counts=None):
    with (directory / filename).open(newline="") as report:
        rows = list(csv.DictReader(report, delimiter="\t"))
    cases = {row["key"]: row for row in rows}
    if len(cases) != len(rows) or Counter(row["group"] for row in rows) != (counts or COUNTS):
        raise ValueError(f"Incomplete or repeated cases in {directory}")
    return cases


def schema_results(root):
    # Use one independent JDK process for all three replays. A missing verdict is an error.
    source = Path(__file__).with_name("WireSchema.java")
    process = subprocess.run(["java", str(source), str(root)], check=True, stdout=subprocess.PIPE, text=True)
    results = {}
    for line in process.stdout.splitlines():
        provider, key, valid = line.split("\t")
        if (provider, key) in results or valid not in ("true", "false"):
            raise ValueError(f"Invalid schema verdict for {provider} {key}")
        results[provider, key] = valid == "true"
    return results


def xml(body, group):
    # Element order, qualified names, cardinality, addresses and SOAP text are significant.
    # Only the published WSDL profile has element-only content with insignificant indentation.
    if b"<!DOCTYPE" in body:
        raise ValueError("Unexpected document type")
    return ET.canonicalize(body, rewrite_prefixes=True, strip_text=group == "wsdl",
                           qname_aware_attrs={"type", "ref", "element", "base", "binding", "message",
                                              "{http://www.w3.org/2001/XMLSchema-instance}type"},
                           qname_aware_tags={"faultcode"})


def content_type(value):
    # Only normalize the XML media type used here. Extra parameters remain observable.
    match = re.fullmatch(r'text/xml\s*;\s*charset\s*=\s*("?)(utf-8|utf-16|iso-8859-1)\1', value, re.IGNORECASE)
    if match:
        return "text/xml;charset=" + match[2].lower()
    return value


def compare(root, provider, schemas):
    control = read_cases(root / "control")
    trial = read_cases(root / provider)
    if control.keys() != trial.keys():
        raise ValueError("Control and trial used different requests")
    rows = []
    for key, baseline in control.items():
        candidate = trial[key]
        group = baseline["group"]
        if (baseline["expected"] != baseline["status"] or baseline["dispatch"] != "true"
                or baseline["exact"] != "true" or candidate["group"] != group
                or baseline["expected"] != candidate["expected"]):
            raise ValueError(f"Invalid control or case definition for {key}")
        schema = "-"
        if group in SOAP:
            requested = key if group == "profile" and key != "unknown" else "published"
            if baseline["profile"] != requested or "X-Carlos-XML-Profile" not in baseline["vary"].split(","):
                raise ValueError(f"Missing control XML profile headers for {key}")
            if not schemas["control", key]:
                raise ValueError(f"Control failed WSDL payload validation for {key}")
            requests = [(root / side / (key + ".request")).read_bytes() for side in ("control", provider)]
            if requests[0] != requests[1]:
                raise ValueError(f"Different SOAP requests for {key}")
            schema = schemas[provider, key]
        filename = key.replace("/", "_") + ".body"
        left, right = [(root / side / filename).read_bytes() for side in ("control", provider)]
        exact = left == right and candidate["exact"] == "true"
        structural = "-"
        if group != "rest":
            try:
                structural = xml(left, group) == xml(right, group)
            except (ValueError, ET.ParseError):
                structural = False
        metro_xml = provider == "trial" and group != "rest"
        headers = all(baseline[name] == candidate[name] for name in ("profile", "vary"))
        if metro_xml:
            headers &= content_type(baseline["contentType"]) == content_type(candidate["contentType"])
        else:
            headers &= baseline["contentType"] == candidate["contentType"]
        status = baseline["status"] == candidate["status"]
        dispatched = candidate["dispatch"] == "true"
        passed = (status and dispatched and headers and schema is not False
                  and (structural if metro_xml else exact))
        rows.append({"case": key, "group": group, "status": status, "dispatch": dispatched,
                     "body": exact, "headers": headers, "xml": structural, "schema": schema, "passed": passed})
    with (root / provider / "comparison.tsv").open("w", newline="") as output:
        writer = csv.DictWriter(output, fieldnames=rows[0].keys(), delimiter="\t")
        writer.writeheader()
        writer.writerows(rows)
    for group, total in COUNTS.items():
        items = [row for row in rows if row["group"] == group]
        matches = [f"{field}={sum(row[field] is True for row in items)}/{total}"
                   for field in ("status", "dispatch", "body", "headers", "xml", "schema", "passed")
                   if items[0][field] != "-"]
        print(provider, group, *matches)
    return all(row["passed"] for row in rows)


def compare_compatibility(root, provider):
    # Legacy date inputs deliberately extend the XSD. The Java probes require the
    # same decoded argument values and dispatch on each server before writing these rows.
    control, trial = (read_cases(root / side, "compatibility.tsv", COMPATIBILITY)
                      for side in ("control", provider))
    if control.keys() != trial.keys():
        raise ValueError("Different compatibility cases")
    failures = []
    for key, baseline in control.items():
        group = baseline["group"]
        left, right = ((root / side / (key + ".body")).read_bytes() for side in ("control", provider))
        if group == "values":
            expected = "synthetic" if key.startswith("values-LoginService.") else "Synthetic é <&>"
            if expected not in ET.fromstring(left).itertext():
                raise ValueError(f"Missing populated control response for {key}")
        candidate = trial[key]
        if provider == "easy":
            matches = left == right and baseline == candidate
        else:
            kind = "wsdl" if group == "metadata" else "call"
            matches = (xml(left, kind) == xml(right, kind)
                       and all(baseline[name] == candidate[name] for name in ("group", "status", "profile", "vary"))
                       and content_type(baseline["contentType"]) == content_type(candidate["contentType"]))
        if not matches:
            failures.append(key)
    print(provider, f"compatibility passed={len(control) - len(failures)}/{len(control)}", *failures)
    return not failures


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("root", type=Path)
    parser.add_argument("--report-only", action="store_true")
    args = parser.parse_args(argv)
    schemas = schema_results(args.root)
    if not compare(args.root, "easy", schemas) or not compare_compatibility(args.root, "easy"):
        raise SystemExit("CXF with EasyWSDL no longer matches the control")
    if not compare(args.root, "trial", schemas) or not compare_compatibility(args.root, "trial"):
        print("Metro differs from the published contracts. See trial/comparison.tsv and the response directories.")
        if not args.report_only:
            raise SystemExit(1)


if __name__ == "__main__":
    main()
