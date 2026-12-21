#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""IEEE 830 & Canadian IP (Delrina/Cinar) clean-room specification linter (Clean-Room v2).

Hard-rejects:
  - All 22 banned Tier C Java class/type identifiers (case-insensitive, allowing ONLY explicit
    Tier A SQL table `HRMSubClass` and HTTP URLs `/EFormImageViewForPdfGenerationServlet` &
    `/EFormSignatureViewForPdfGenerationServlet` without directory prefixes or file extensions).
  - Legacy code/line-number leaks, local machine paths, verbatim multi-clause SQL/JPQL blocks,
    and optional `--legacy-repo` compound private-symbol leak checks.
  - Missing required IEEE 830 sections or zero checked files.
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

from cleanroom.inventory import TIER_C_CLASSES, TRACK1_TARGETS  # noqa: E402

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
    r"(?<!util)(?<!eform)(?<!carlos_emr/carlos)/(?:EFormImageViewForPdfGenerationServlet|EFormSignatureViewForPdfGenerationServlet)\b(?!\.(?:java|class|md)\b)",
    re.I,
)

# Patterns that suggest dirty source-code leakage or machine-path leakage into a Role A spec
DIRTY_LEAK_PATTERNS: tuple[tuple[str, re.Pattern[str]], ...] = (
    ("legacy-line-citation", re.compile(r"\b(?:line|lines|L)\s*\d{2,4}\s*(?:[-–]\s*\d{2,4})?\s+of\s+(?:the\s+)?(?:original|legacy|old|existing)\b", re.I)),
    ("gpl2-only-header-copy", re.compile(r"indivica\.ca/gplv2|Copyright\s*\(c\)\s*20\d\d[^\n]*Indivica", re.I)),
    ("local-machine-path", re.compile(r"file:///|/home/[A-Za-z0-9._-]+/|/Users/[A-Za-z0-9._-]+/")),
    ("java-method-body", re.compile(r"```java\b[\s\S]{0,4000}?\b(?:private|protected|public)\s+(?:static\s+)?[\w<>?\[\]]+\s+\w+\s*\([^)]*\)\s*\{", re.M)),
    ("verbatim-jpql-sql-block", re.compile(r"```(?:sql|jpql|hql)\b[\s\S]{0,4000}?\bSELECT\b[\s\S]{0,800}?\bFROM\b[\s\S]{0,800}?\bWHERE\b", re.I | re.M)),
)


def strip_allowed_tier_a_occurrences(line: str, ident: str) -> str:
    low = ident.lower()
    if low == "hrmsubclass":
        return TIER_A_SQL_CONTEXT.sub("", line)
    if low in ("eformimageviewforpdfgenerationservlet", "eformsignatureviewforpdfgenerationservlet"):
        return TIER_A_SERVLET_URL_RE.sub("", line)
    return line


def extract_legacy_private_compound_symbols(legacy_repo: Path) -> set[str]:
    """Extract compound private/pkg-private internal symbols from excised legacy targets."""
    symbols: set[str] = set()
    priv_decl = re.compile(
        r"\bprivate\s+(?:static\s+)?(?:final\s+)?[\w<>?\[\], ]+\s+([A-Za-z_][A-Za-z0-9_]*)\s*[=(;]"
    )
    for rel in TRACK1_TARGETS:
        if not rel.endswith(".java"):
            continue
        p = legacy_repo / rel
        if not p.is_file():
            continue
        src = p.read_text(encoding="utf-8", errors="replace")
        for m in priv_decl.finditer(src):
            sym = m.group(1)
            # Only flag compound camelCase (>=2 humps) or UPPER_SNAKE_CASE (>=2 segments) to avoid prose FPs
            is_upper_compound = "_" in sym and sym.isupper() and len(sym) >= 12
            is_camel_compound = len(re.findall(r"[A-Z][a-z]+", sym)) >= 2 and len(sym) >= 14
            if is_upper_compound or is_camel_compound:
                symbols.add(sym)
    return symbols


def lint_spec_file(path: Path, *, banned_private_symbols: set[str] | None = None) -> list[str]:
    if not path.is_file():
        return [f"{path}: specification file not found"]
    text = path.read_text(encoding="utf-8")
    errors: list[str] = []

    # 1. Check required IEEE 830 headings
    headings = [m.group(1).strip().lower() for m in re.finditer(r"^#{1,3}\s+(.+)$", text, re.M)]
    for req in REQUIRED_SECTIONS:
        req_low = req.lower()
        if not any(req_low in h for h in headings):
            errors.append(f"{path}: missing required IEEE 830 section heading containing '{req}'")

    # 2. Hard-reject all 22 Tier C identifiers (case-insensitive) outside narrow Tier A contexts
    tier_c_patterns = [(ident, re.compile(rf"\b{re.escape(ident)}\b", re.I)) for ident in TIER_C_CLASSES]
    for lineno, line in enumerate(text.splitlines(), 1):
        for ident, pat in tier_c_patterns:
            if pat.search(line):
                scrubbed = strip_allowed_tier_a_occurrences(line, ident)
                if pat.search(scrubbed):
                    errors.append(f"{path}:{lineno}: banned Tier C identifier '{ident}' outside allowed Tier A context")

    # 3. Check ALL dirty leakage pattern occurrences (finditer, not search!)
    for label, pat in DIRTY_LEAK_PATTERNS:
        for m in pat.finditer(text):
            lineno = text[:m.start()].count("\n") + 1
            errors.append(f"{path}:{lineno}: potential dirty source leakage ({label})")

    # 4. Optional legacy private compound-symbol leak scan
    if banned_private_symbols:
        for sym in sorted(banned_private_symbols):
            for m in re.finditer(rf"\b{re.escape(sym)}\b", text):
                lineno = text[:m.start()].count("\n") + 1
                errors.append(f"{path}:{lineno}: leaked legacy private internal symbol '{sym}'")

    return errors


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("specs", nargs="+", type=Path, help="Spec markdown files or directories")
    parser.add_argument("--legacy-repo", type=Path, default=None, help="Optional legacy repo to scan for leaked compound private symbols")
    parser.add_argument("--json", dest="as_json", action="store_true", help="Emit JSON output")
    args = parser.parse_args(argv)

    files: list[Path] = []
    all_errors: list[str] = []
    for item in args.specs:
        if item.is_dir():
            files.extend(sorted(item.rglob("*.md")))
        elif item.is_file():
            files.append(item)
        else:
            all_errors.append(f"{item}: path not found")

    if not files:
        all_errors.append("lint_spec: zero specification files checked (fail-closed)")

    banned_private = extract_legacy_private_compound_symbols(args.legacy_repo) if args.legacy_repo else None
    for f in files:
        all_errors.extend(lint_spec_file(f, banned_private_symbols=banned_private))

    if args.as_json:
        print(json.dumps({"checked": len(files), "errors": all_errors, "ok": not all_errors}, indent=2))
    else:
        print(f"lint_spec: checked={len(files)}, errors={len(all_errors)}")
        for err in all_errors:
            print(f"  ERROR: {err}")
    return 0 if not all_errors else 1


if __name__ == "__main__":
    sys.exit(main())
