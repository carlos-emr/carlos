#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Check the table of page addresses against the sources, without a build.

PageRouteTableUnitTest writes the table from the running mappings and compares the two exactly. This check
finds the common mistakes in seconds: an address that no longer stands on its controller, a controller or a
handler that is gone, a page that does not exist, an address listed twice.
"""

import argparse
from pathlib import Path
import re
import sys

ROOT = Path(__file__).resolve().parent.parent
FEWEST_ROUTES = 1000
METHODS = re.compile(r"(?:DELETE|GET|HEAD|PATCH|POST|PUT)(?:,(?:DELETE|GET|HEAD|PATCH|POST|PUT))*\Z")
ACCESS = re.compile(r"right:[\w.]+(?:,[\w.]+)*:[rwud]|sign-in|public")
TARGET = re.compile(r"(?:[\w.-]+=)?(?:view:(/[^? ]+)\S*|forward:/\S+|redirect:/\S*|(?:status|error):\d{3})\Z")

# Answers that the code chooses from a closed list. PageRouteTableUnitTest (CHOSEN_FROM_A_LIST) names each list.
CHOSEN = {("/form/*", "computed:Optional.orElse"), ("/form/SetupForm", "view:/WEB-INF/jsp/form/form*.jsp"),
          ("/form/forwardshortcutname", "redirect:*"), ("/form/native", "redirect:*")}


def problems(table, java_root, web_root, fewest=FEWEST_ROUTES):
    """Every mistake in the table, one line each, and the number of addresses."""
    found, seen, sources = [], {}, {}
    for number, line in enumerate(table.read_text(encoding="utf-8").splitlines(), 1):
        if not line or line.startswith("#"):
            continue
        fields = line.split("\t")
        if len(fields) != 5 or "#" not in fields[2] or not fields[0].startswith("/") or not METHODS.match(fields[1]):
            found.append(f"{table.name}:{number}: not a row of address, methods, handler, flags and outcomes")
            continue
        address, methods, target, flags, outcomes = fields
        # Record the declaration that claims each HTTP method, including Spring's implicit HEAD.
        answered = {method: method for method in methods.split(",")}
        if "no-head" in flags.split():
            if methods != "GET":
                found.append(f"{address}: no-head belongs only on GET")
        elif "GET" in answered:
            answered.setdefault("HEAD", "GET")
        previous = seen.setdefault(address, {})
        duplicates = answered.keys() & previous.keys()
        # Name the GET declaration when its implicit HEAD collides with another handler.
        if "HEAD" in duplicates and "GET" in (previous["HEAD"], answered["HEAD"]):
            duplicates.remove("HEAD")
            duplicates.add("GET")
        if duplicates:
            found.append(f"{address}: listed twice for {', '.join(sorted(duplicates))}")
        previous.update(answered)
        who = [flag for flag in flags.split(" ") if flag.startswith(("right:", "sign-in", "public"))]
        if len(who) != 1 or not ACCESS.fullmatch(who[0]):
            found.append(f"{address}: cannot read who may use it: {flags}")

        controller, handler = target.split("#")
        source = java_root.joinpath(*controller.split(".")).with_suffix(".java")
        if source not in sources:
            sources[source] = source.read_text(encoding="utf-8") if source.is_file() else None
        text = sources[source]
        if text is None:
            found.append(f"{address}: no source file for {controller}")
        else:
            if f'"{address}"' not in text:
                found.append(f"{address}: does not stand in {source.name}")
            if not re.search(rf"\bpublic\s+(?:String|void)\s+{re.escape(handler)}\s*\(", text):
                found.append(f"{address}: {source.name} has no public method {handler}")

        for outcome in [] if outcomes == "-" else outcomes.split(" "):
            if (address, outcome) in CHOSEN:
                continue
            match = TARGET.match(outcome)
            if match is None:
                found.append(f"{address}: cannot read the outcome {outcome}")
            elif match.group(1) and not web_root.joinpath(match.group(1).lstrip("/")).is_file():
                found.append(f"{address}: no such page {match.group(1)}")
    if len(seen) < fewest:
        found.append(f"{table.name} holds only {len(seen)} addresses; restore it with PageRouteTableUnitTest")
    return found, len(seen)


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--table", type=Path, default=ROOT / "src/test/resources/mvc/page-routes.tsv")
    parser.add_argument("--java-source", type=Path, default=ROOT / "src/main/java")
    parser.add_argument("--web-source", type=Path, default=ROOT / "src/main/webapp")
    parser.add_argument("--fewest", type=int, default=FEWEST_ROUTES)
    args = parser.parse_args(argv)
    try:
        found, count = problems(args.table, args.java_source, args.web_source, args.fewest)
    except (OSError, UnicodeError) as error:
        found, count = [str(error)], 0
    for problem in found:
        print(f"ERROR: {problem}", file=sys.stderr)
    print(f"Page addresses checked: {count}, mistakes: {len(found)}")
    return 1 if found else 0


if __name__ == "__main__":
    sys.exit(main())
