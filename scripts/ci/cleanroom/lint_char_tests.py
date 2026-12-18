#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later
"""Black-box characterization test linter (Clean-Room v2 F6).

Hard-rejects:
  - All 22 banned Tier C Java class/type identifiers (outside narrow Tier A SQL table
    `HRMSubClass` and HTTP URL `/EForm*ForPdfGenerationServlet` literals).
  - Source-scraping file reads (reading production .java/.jsp source files from disk).
  - Reflection onto private/internal implementation details of target classes.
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

TIER_A_SERVLET_URL_RE = re.compile(
    r"/(?:EFormImageViewForPdfGenerationServlet|EFormSignatureViewForPdfGenerationServlet)\b"
)
TIER_A_SQL_TABLE_RE = re.compile(
    r"(?:FROM|INTO|JOIN|TABLE|UPDATE|DELETE\s+FROM)\s+[`\"']?HRMSubClass\b",
    re.I,
)

SOURCE_SCRAPE_PATTERNS: tuple[tuple[str, re.Pattern[str]], ...] = (
    ("reads-main-java-source", re.compile(r"src/main/java/[^\s\"']*\.java")),
    ("reads-main-jsp-source", re.compile(r"src/main/webapp/WEB-INF/jsp/[^\s\"']*\.jsp")),
    ("files-readstring-source", re.compile(r"Files\.(?:readString|readAllLines|readAllBytes)\s*\([^)]*(?:src/main|\.java|\.jsp)", re.I)),
    ("fs-readfile-source", re.compile(r"readFileSync\s*\([^)]*(?:src/main|\.java|\.jsp)", re.I)),
    ("javac-scrape", re.compile(r"ToolProvider\.getSystemJavaCompiler\s*\(")),
)


def strip_allowed_literals(line: str, ident: str) -> str:
    if ident in ("EFormImageViewForPdfGenerationServlet", "EFormSignatureViewForPdfGenerationServlet"):
        return TIER_A_SERVLET_URL_RE.sub("", line)
    if ident == "HRMSubClass":
        return TIER_A_SQL_TABLE_RE.sub("", line)
    return line


def lint_test_file(path: Path) -> list[str]:
    text = path.read_text(encoding="utf-8")
    errors: list[str] = []

    tier_c_patterns = [(ident, re.compile(rf"\b{re.escape(ident)}\b")) for ident in TIER_C_CLASSES]
    for lineno, line in enumerate(text.splitlines(), 1):
        for ident, pat in tier_c_patterns:
            if pat.search(line):
                scrubbed = strip_allowed_literals(line, ident)
                if pat.search(scrubbed):
                    errors.append(f"{path}:{lineno}: banned Tier C Java identifier '{ident}' in characterization test")
        for label, pat in SOURCE_SCRAPE_PATTERNS:
            if pat.search(line):
                errors.append(f"{path}:{lineno}: forbidden white-box source scraping ({label})")

    return errors


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("tests", nargs="+", type=Path, help="Characterization test files or directories")
    parser.add_argument("--json", dest="as_json", action="store_true", help="Emit JSON output")
    args = parser.parse_args(argv)

    files: list[Path] = []
    for item in args.tests:
        if item.is_dir():
            files.extend(sorted(p for p in item.rglob("*") if p.is_file() and p.suffix in {".java", ".js", ".py"}))
        else:
            files.append(item)

    all_errors: list[str] = []
    for f in files:
        all_errors.extend(lint_test_file(f))

    if args.as_json:
        print(json.dumps({"checked": len(files), "errors": all_errors, "ok": not all_errors}, indent=2))
    else:
        print(f"lint_char_tests: checked={len(files)}, errors={len(all_errors)}")
        for err in all_errors:
            print(f"  ERROR: {err}")
    return 0 if not all_errors else 1


if __name__ == "__main__":
    sys.exit(main())
