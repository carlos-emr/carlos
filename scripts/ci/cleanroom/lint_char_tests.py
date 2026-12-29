#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Black-box characterization test linter (Clean-Room v2 F6).

Hard-rejects:
  - All 22 banned Tier C Java class/type identifiers (case-insensitive, outside narrow Tier A SQL
    table `HRMSubClass` and HTTP URL `/EForm*ForPdfGenerationServlet` literals without directory
    prefixes or file extensions).
  - Source-scraping file reads across single-line and multi-line Java/JS/Python patterns.
  - Reflection onto private/internal implementation details (`getDeclared*`, `setAccessible(true)`,
    `ReflectionTestUtils`, `MethodHandles.privateLookupIn`).
  - Zero checked files or missing paths (fail-closed).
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
    r"(?<!util)(?<!eform)(?<!carlos_emr/carlos)/(?:EFormImageViewForPdfGenerationServlet|EFormSignatureViewForPdfGenerationServlet)\b(?!\.(?:java|class|md)\b)",
    re.I,
)
TIER_A_SQL_TABLE_RE = re.compile(
    r"(?:FROM|INTO|JOIN|TABLE|UPDATE|DELETE\s+FROM)\s+[`\"']?HRMSubClass\b",
    re.I,
)

SOURCE_SCRAPE_PATTERNS: tuple[tuple[str, re.Pattern[str]], ...] = (
    ("reads-main-java-source", re.compile(r"src/main/java/[^\s\"']*\.java")),
    ("reads-main-jsp-source", re.compile(r"src/main/webapp/WEB-INF/jsp/[^\s\"']*\.jsp")),
    ("multiline-path-main-source", re.compile(r"Path\.of\s*\([^)]{0,200}[\"']src[\"']\s*,\s*[\"']main[\"']\s*,\s*[\"'](?:java|webapp)[\"']", re.S)),
    ("multiline-paths-get-main-source", re.compile(r"Paths\.get\s*\([^)]{0,200}(?:[\"']src[\"']\s*,\s*[\"']main[\"']\s*,\s*[\"'](?:java|webapp)[\"']|src/main/(?:java|webapp)/)", re.S)),
    ("resolve-main-source", re.compile(r"\.resolve\s*\([^)]{0,200}(?:src/main/(?:java|webapp)|[\"'](?:java|webapp)[\"']|\.(?:java|jsp|jspf)\b)", re.S)),
    ("new-file-main-source", re.compile(r"new\s+File\s*\([^)]{0,200}(?:src/main/(?:java|webapp)|[\"']src[\"']\s*,\s*[\"']main[\"']\s*,\s*[\"'](?:java|webapp)[\"'])", re.S)),
    ("files-read-source", re.compile(r"Files\.(?:readString|readAllLines|readAllBytes|lines|newBufferedReader)\s*\([\s\S]{0,200}?(?:src/main|\.java\b|\.jsp\b)", re.I)),
    ("filereader-source", re.compile(r"new\s+FileReader\s*\([\s\S]{0,200}?(?:src/main|\.java\b|\.jsp\b)", re.I)),
    ("fs-readfile-source", re.compile(r"(?:readFileSync|readFile)\s*\([\s\S]{0,200}?(?:src/main|\.java\b|\.jsp\b)", re.I)),
    ("python-open-source", re.compile(r"\b(?:open|read_text|read_bytes)\s*\([\s\S]{0,200}?(?:src/main|\.java\b|\.jsp\b)", re.I)),
    ("javac-scrape", re.compile(r"ToolProvider\.getSystemJavaCompiler\s*\(")),
)

REFLECTION_PATTERNS: tuple[tuple[str, re.Pattern[str]], ...] = (
    ("private-reflection-declared-member", re.compile(r"\.getDeclared(?:Field|Fields|Method|Methods|Constructor|Constructors)\s*\(")),
    ("private-reflection-set-accessible", re.compile(r"\.setAccessible\s*\(\s*true\s*\)")),
    ("private-reflection-try-set-accessible", re.compile(r"\.trySetAccessible\s*\(\s*\)")),
    ("private-reflection-test-utils", re.compile(r"\bReflectionTestUtils\.(?:getField|setField|invokeMethod)\s*\(")),
    ("private-reflection-spring-utils", re.compile(r"\bReflectionUtils\.(?:findField|findMethod|getField|setField|invokeMethod|makeAccessible|doWithFields|doWithMethods|doWithLocalFields|doWithLocalMethods)\s*\(")),
    ("private-reflection-field-utils", re.compile(r"\bFieldUtils\.(?:readField|readDeclaredField|readStaticField|readDeclaredStaticField|writeField|writeDeclaredField|writeStaticField|writeDeclaredStaticField|getField|getDeclaredField)\s*\(")),
    ("private-reflection-lookup", re.compile(r"\bMethodHandles\.privateLookupIn\s*\(")),
)


def strip_allowed_literals(line: str, ident: str) -> str:
    low = ident.lower()
    if low in ("eformimageviewforpdfgenerationservlet", "eformsignatureviewforpdfgenerationservlet"):
        return TIER_A_SERVLET_URL_RE.sub("", line)
    if low == "hrmsubclass":
        return TIER_A_SQL_TABLE_RE.sub("", line)
    return line


def lint_test_file(path: Path) -> list[str]:
    if not path.is_file():
        return [f"{path}: characterization test file not found"]
    text = path.read_text(encoding="utf-8")
    errors: list[str] = []

    tier_c_patterns = [(ident, re.compile(rf"\b{re.escape(ident)}\b", re.I)) for ident in TIER_C_CLASSES]
    for lineno, line in enumerate(text.splitlines(), 1):
        for ident, pat in tier_c_patterns:
            if pat.search(line):
                scrubbed = strip_allowed_literals(line, ident)
                if pat.search(scrubbed):
                    errors.append(f"{path}:{lineno}: banned Tier C Java identifier '{ident}' in characterization test")

    for label, pat in SOURCE_SCRAPE_PATTERNS:
        for m in pat.finditer(text):
            lineno = text[:m.start()].count("\n") + 1
            errors.append(f"{path}:{lineno}: forbidden white-box source scraping ({label})")

    for label, pat in REFLECTION_PATTERNS:
        for m in pat.finditer(text):
            lineno = text[:m.start()].count("\n") + 1
            errors.append(f"{path}:{lineno}: forbidden private reflection ({label})")

    return errors


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("tests", nargs="+", type=Path, help="Characterization test files or directories")
    parser.add_argument("--json", dest="as_json", action="store_true", help="Emit JSON output")
    args = parser.parse_args(argv)

    files: list[Path] = []
    all_errors: list[str] = []
    for item in args.tests:
        if item.is_dir():
            files.extend(sorted(p for p in item.rglob("*") if p.is_file() and p.suffix in {".java", ".js", ".py"}))
        elif item.is_file():
            files.append(item)
        else:
            all_errors.append(f"{item}: path not found")

    if not files:
        all_errors.append("lint_char_tests: zero test files checked (fail-closed)")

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
