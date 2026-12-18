#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later
"""IEEE 830 & Canadian IP (Delrina/Cinar) clean-room specification linter (Clean-Room v2).

Hard-rejects all 22 banned Tier C Java class/type identifiers (allowing ONLY explicit
Tier A SQL table `HRMSubClass` and HTTP URLs `/EFormImageViewForPdfGenerationServlet` &
`/EFormSignatureViewForPdfGenerationServlet`), legacy code/line-number leaks, and
missing required IEEE 830 sections.
"""
from __future__ import annotations

import argparse
import json
from pathlib import Path
import re
import sys

SCRIPT_DIR = Path(__file__).resolve().parent
if str(SCRIPT_DIR.parent) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR.parent))

from cleanroom.inventory import TIER_C_CLASSES  # noqa: E402

REQUIRED_SECTIONS: tuple[str, ...] = (
    "Scope & Purpose",
    "External Contracts",
    "Behavioral Requirements",
    "Security & Privacy",
    "Acceptance Criteria",
)

# Narrow Tier A context allowances for the 3 dual-use identifiers
TIER_A_SQL_CONTEXT = re.compile(
    r"(?:table|@Table|FROM|JOIN|INTO|schema|SQL|DDL|MariaDB)\s+[`\"']?HRMSubClass[`\"']?|"
    r"[`\"']HRMSubClass[`\"']\s*(?:table|SQL|schema)",
    re.I,
)
TIER_A_SERVLET_URL_RE = re.compile(
    r"/(?:EFormImageViewForPdfGenerationServlet|EFormSignatureViewForPdfGenerationServlet)\b"
)

# Patterns that suggest dirty source-code leakage into a Role A specification
DIRTY_LEAK_PATTERNS: tuple[tuple[str, re.Pattern[str]], ...] = (
    ("legacy-line-citation", re.compile(r"\b(?:line|lines|L)\s*\d{2,4}\s*(?:[-–]\s*\d{2,4})?\s+of\s+(?:the\s+)?(?:original|legacy|old|existing)\b", re.I)),
    ("gpl2-only-header-copy", re.compile(r"indivica\.ca/gplv2|Copyright\s*\(c\)\s*20\d\d[^\n]*Indivica", re.I)),
    ("java-method-body", re.compile(r"```java\b[\s\S]{0,4000}?\b(?:private|protected)\s+(?:static\s+)?[\w<>]+\s+\w+\s*\([^)]*\)\s*\{", re.M)),
)


def strip_allowed_tier_a_occurrences(line: str, ident: str) -> str:
    if ident == "HRMSubClass":
        return TIER_A_SQL_CONTEXT.sub("", line)
    if ident in ("EFormImageViewForPdfGenerationServlet", "EFormSignatureViewForPdfGenerationServlet"):
        return TIER_A_SERVLET_URL_RE.sub("", line)
    return line


def lint_spec_file(path: Path) -> list[str]:
    text = path.read_text(encoding="utf-8")
    errors: list[str] = []

    # 1. Check required IEEE 830 headings
    headings = [m.group(1).strip().lower() for m in re.finditer(r"^#{1,3}\s+(.+)$", text, re.M)]
    for req in REQUIRED_SECTIONS:
        req_low = req.lower()
        if not any(req_low in h for h in headings):
            errors.append(f"{path}: missing required IEEE 830 section heading containing '{req}'")

    # 2. Hard-reject all 22 Tier C identifiers outside narrow Tier A contexts
    tier_c_patterns = [(ident, re.compile(rf"\b{re.escape(ident)}\b")) for ident in TIER_C_CLASSES]
    for lineno, line in enumerate(text.splitlines(), 1):
        for ident, pat in tier_c_patterns:
            if pat.search(line):
                scrubbed = strip_allowed_tier_a_occurrences(line, ident)
                if pat.search(scrubbed):
                    errors.append(f"{path}:{lineno}: banned Tier C identifier '{ident}' outside allowed Tier A context")

    # 3. Check dirty leakage patterns
    for label, pat in DIRTY_LEAK_PATTERNS:
        m = pat.search(text)
        if m:
            lineno = text[:m.start()].count("\n") + 1
            errors.append(f"{path}:{lineno}: potential dirty source leakage ({label})")

    return errors


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("specs", nargs="+", type=Path, help="Spec markdown files or directories")
    parser.add_argument("--json", dest="as_json", action="store_true", help="Emit JSON output")
    args = parser.parse_args(argv)

    files: list[Path] = []
    for item in args.specs:
        if item.is_dir():
            files.extend(sorted(item.rglob("*.md")))
        else:
            files.append(item)

    all_errors: list[str] = []
    for f in files:
        all_errors.extend(lint_spec_file(f))

    if args.as_json:
        print(json.dumps({"checked": len(files), "errors": all_errors, "ok": not all_errors}, indent=2))
    else:
        print(f"lint_spec: checked={len(files)}, errors={len(all_errors)}")
        for err in all_errors:
            print(f"  ERROR: {err}")
    return 0 if not all_errors else 1


if __name__ == "__main__":
    sys.exit(main())
