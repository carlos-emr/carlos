#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Strict GPL-2.0-only compliance gate for CARLOS EMR release/2026.08 (Clean-Room v2 F9).

Enforces the locked scope:
  - ONLY files explicitly labeled GPL-2.0-only (and NOT GPL-2.0-or-later) PLUS the
    explicit GPL-2.0-only derivative files (SplitDocument2Action.java, SplitDocumentPdfWork.java).
  - Hard explicit GPL-2.0-only markers (SPDX GPL-2.0-only, indivica.ca/gplv2, WELL EMR GPLv2)
    are evaluated BEFORE GPL-2.0-or-later / other-license clauses so dual-header files fail closed.
  - Explicitly ignores no-license/headerless files, AGPL+ files, and other non-GPL-2.0-only
    licensed files (MIT OR GPLv2, CC-BY-SA, LGPL, Apache-2.0, etc.).
  - Enforces a strictly shrinking allowlist (`--base-allowlist`) with exact `expectedCount`
    verification (76 -> 0 at Batch 8).
"""
from __future__ import annotations

import argparse
import html
import json
import os
from pathlib import Path
import re
import subprocess
import sys

SCRIPT_DIR = Path(__file__).resolve().parent
DEFAULT_ALLOWLIST = SCRIPT_DIR / "cleanroom" / "gpl2_only_allowlist.json"
HEADER_READ_CAP = 65536

_SANITIZED_GIT_ENV_KEYS: tuple[str, ...] = (
    "GIT_DIR", "GIT_WORK_TREE", "GIT_INDEX_FILE", "GIT_OBJECT_DIRECTORY",
    "GIT_ALTERNATE_OBJECT_DIRECTORIES", "GIT_COMMON_DIR", "GIT_NAMESPACE",
    "GIT_SUPER_PREFIX", "GIT_PREFIX", "GIT_CONFIG_PARAMETERS",
    "GIT_CONFIG_COUNT", "GIT_CONFIG_GLOBAL", "GIT_CONFIG_SYSTEM",
)


def clean_git_env() -> dict[str, str]:
    env = dict(os.environ)
    for key in _SANITIZED_GIT_ENV_KEYS:
        env.pop(key, None)
    return env


VERBATIM_EXEMPT_PATHS: frozenset[str] = frozenset({
    "COPYING.md",
    "src/main/webapp/gpl.txt",
    "src/main/webapp/GPL-pt_BR.txt",
    "docs/archive/3RDPARTYLICENSES",
    "src/main/webapp/library/eforms/pdf/vendor/standard_fonts/LICENSE_LIBERATION",
    "src/main/resources/fonts/liberation/LICENSE.txt",
    "scripts/migration/o19/fixtures/PROVENANCE.md",
    "scripts/ci/check_gpl2_only_compliance.py",
    "scripts/ci/cleanroom/tests/test_cleanroom_v2.py",
})

VERBATIM_EXEMPT_PREFIXES: tuple[str, ...] = (
    "docs/legal/relicensing/",
    "docs/security/cleanroom/",
    "docs/static/javadoc/",
)

# Known explicit GPL-2.0-only Tier C derivative file pending deletion in Batch 6a
EXPLICIT_GPL2_DERIVATIVES: frozenset[str] = frozenset({
    "src/main/java/io/github/carlos_emr/carlos/documentManager/actions/SplitDocumentPdfWork.java",
})

# Content-based regression fingerprints catching confirmed copied GPL-2.0-only / unlicensed blocks
# (automatically clear once the file is excised/clean-room replaced)
COPIED_GPL2_FINGERPRINTS: tuple[tuple[str, re.Pattern[str]], ...] = (
    ("copied-indivica-pdf-table", re.compile(r"Add's the table 'add' to the table 'main'")),
    ("copied-indivica-note-perms", re.compile(r"formerly in NotePermissions2Action \(GPL2-only\)|This role definitely has access")),
    ("copied-indivica-clinic-logo", re.compile(r"\bbyte\[\]\s+faxLogImage\b")),
    ("copied-indivica-medvue-cdl", re.compile(r"Error getting OBX-11 observation status\"\s*\+\s*e")),
    ("copied-indivica-icl-alpha", re.compile(r"getOBXAbnormalFlag\(i,\s*\n\s*j\)\.equals\(\"L\"\)")),
    ("copied-indivica-inbox-sql", re.compile(r"else if \(patientSearch\) \{ // N\b")),
)

# Unlicensed explicit Indivica / WELL copyright headers lacking any GPL-2.0-or-later / MIT grant
UNLICENSED_VENDOR_COPYRIGHT_RE = re.compile(
    r"(?:copyright|©|\(c\)|company\s*:).{0,80}(?:indivica|well\s+emr|well\s+health)",
    re.I | re.S,
)

# Non-code metadata files inspected beyond leading header lines
TOP_LEVEL_METADATA_FILES: frozenset[str] = frozenset({
    "pom.xml",
    "README.md",
    "CONTRIBUTING.md",
    "src/main/webapp/gpl.htm",
})

# Code/config/template extensions inspected for leading license headers and full-body hard markers
HEADER_SCAN_EXTENSIONS: frozenset[str] = frozenset({
    ".java", ".jsp", ".jspf", ".jspx", ".js", ".mjs", ".cjs", ".ts", ".css", ".scss",
    ".sql", ".sh", ".py", ".xml", ".xsl", ".xslt", ".properties", ".txt", ".conf",
    ".rb", ".pl", ".vm", ".ftl", ".html", ".htm", ".cfg", ".ini", ".yml", ".yaml",
    ".tag", ".tagx", ".tld",
    ".drl", ".jrxml", ".xsd", ".wsdl", ".toml", ".service", ".timer",
    ".postinst", ".postrm", ".preinst", ".prerm", ".dockerfile",
})

# Extensionless executable/config files that carry license headers
HEADER_SCAN_EXACT_NAMES: frozenset[str] = frozenset({
    "archive/release/config",
    "debian/rules",
    "debian/copyright",
})

HEADER_SCAN_BASENAMES: frozenset[str] = frozenset({
    "Dockerfile",
    "Makefile",
})

BINARY_EXTENSIONS: frozenset[str] = frozenset({
    ".png", ".jpg", ".jpeg", ".gif", ".ico", ".bmp", ".webp", ".pdf", ".zip", ".gz",
    ".tar", ".jar", ".war", ".class", ".woff", ".woff2", ".ttf", ".otf", ".eot",
    ".svg", ".odg", ".odt", ".doc", ".docx", ".xls", ".xlsx", ".p12", ".jks", ".der",
    ".bin", ".exe", ".dll", ".so", ".dylib", ".mp3", ".mp4", ".wav", ".tif", ".tiff",
})

# Extract SPDX-License-Identifier expressions from comments (`: <expr>`) or TOML (`= "<expr>"`)
SPDX_IDENTIFIER_RE = re.compile(
    r"spdx-license-identifier\s*(?::\s*([^\r\n]+)|=\s*[\"']([^\"'\r\n]+)[\"'])",
    re.I,
)
_SPDX_TOKEN_RE = re.compile(r"\(|\)|[A-Za-z0-9.+_-]+")
_SPDX_GPL2_ONLY_IDS: frozenset[str] = frozenset({"gpl-2.0", "gpl-2.0-only"})


def _clean_spdx_expression(raw_expr: str) -> str:
    expr = raw_expr.strip()
    for delim in ("*/", "--!>", "-->", "--%>", "%>", "#"):
        idx = expr.find(delim)
        if idx != -1:
            expr = expr[:idx]
    expr = expr.strip().strip("\"'")
    # Strip trailing prose/punctuation that is not part of SPDX expressions
    expr = re.sub(r"[.,;]+$", "", expr).strip()
    return expr


def spdx_expression_requires_gpl2_only(raw_expr: str) -> bool:
    """Parse an SPDX license expression and return True if compliance requires GPL-2.0 or GPL-2.0-only.

    - Standalone `GPL-2.0` or `GPL-2.0-only` (with or without `WITH <exception>`) -> True.
    - Conjunction `A AND B` -> True if either side requires GPL-2.0-only.
    - Disjunction `A OR B` -> True only if BOTH sides require GPL-2.0-only (e.g. `MIT OR GPL-2.0-only` -> False).
    - Malformed expression containing a `GPL-2.0` / `GPL-2.0-only` token -> fail closed (True).
    """
    cleaned = _clean_spdx_expression(raw_expr)
    tokens = _SPDX_TOKEN_RE.findall(cleaned)
    if not tokens:
        return False

    pos = 0
    n = len(tokens)

    def parse_or() -> bool:
        nonlocal pos
        val = parse_and()
        while pos < n and tokens[pos].upper() == "OR":
            pos += 1
            rhs = parse_and()
            val = val and rhs
        return val

    def parse_and() -> bool:
        nonlocal pos
        val = parse_atom()
        while pos < n and tokens[pos].upper() == "AND":
            pos += 1
            rhs = parse_atom()
            val = val or rhs
        return val

    def parse_atom() -> bool:
        nonlocal pos
        if pos >= n:
            raise ValueError("unexpected end of SPDX expression")
        tok = tokens[pos]
        if tok == "(":
            pos += 1
            val = parse_or()
            if pos >= n or tokens[pos] != ")":
                raise ValueError("unclosed parenthesis in SPDX expression")
            pos += 1
            return val
        if tok == ")" or tok.upper() in ("AND", "OR", "WITH"):
            raise ValueError(f"unexpected SPDX token: {tok}")
        pos += 1
        requires = tok.lower() in _SPDX_GPL2_ONLY_IDS
        if pos < n and tokens[pos].upper() == "WITH":
            pos += 1
            if pos >= n or tokens[pos] in ("(", ")") or tokens[pos].upper() in ("AND", "OR", "WITH"):
                raise ValueError("missing SPDX exception after WITH")
            pos += 1
        return requires

    try:
        result = parse_or()
        if pos != n:
            raise ValueError(f"trailing SPDX tokens at {pos}")
        return result
    except ValueError:
        return any(t.lower() in _SPDX_GPL2_ONLY_IDS for t in tokens)


# Hard explicit GPL-2.0-only markers that MUST fail closed even if a GPL-2.0-or-later or other header was also pasted
HARD_GPL2_ONLY_PATTERNS: tuple[tuple[str, re.Pattern[str]], ...] = (
    ("indivica-gplv2", re.compile(r"indivica\.ca/gplv2|general\s+public\s+license\s+version\s+2\s*,\s*1991", re.I)),
    ("well-emr-gplv2", re.compile(r"well\s+emr\s+group.{0,400}general\s+public\s+license.{0,120}version\s+2\b", re.I | re.S)),
)

# Valid GPL-2.0-or-later markers (English + Spanish + French + Polish + Portuguese)
GPL2_OR_LATER_PATTERNS: tuple[re.Pattern[str], ...] = (
    re.compile(r"spdx-license-identifier\s*[:=]\s*[\"']?gpl-2\.0-or-later\b", re.I),
    re.compile(r"\bgpl-2\.0-or-later\b", re.I),
    re.compile(r"\bgpl\s*[- ]?v?2(?:\.0)?\s*\+", re.I),
    re.compile(r"\bgpl\s*(?:v(?:ersion)?\s*)?2(?:\.0)?\s+or\s+(?:\(?at\s+your\s+option\)?\s+)?(?:any\s+)?later\b", re.I),
    re.compile(r"general\s+public\s+license[^.;\n]{0,80}(?:version\s+2|v2)(?:\.0)?[^.;\n]{0,80}or\s+(?:\(?at\s+your\s+option\)?\s+)?(?:any\s+)?later(?:\s+version)?\b", re.I),
    re.compile(r"version\s+2(?:\.0)?\s+of\s+the\s+license[^.;\n]{0,80}or\s*\(?at\s+your\s+option\)?\s*any\s+later\s+version", re.I),
    re.compile(r"either\s+version\s+2(?:\.0)?\s+of\s+the\s+license[^.;\n]{0,80}any\s+later\s+version", re.I),
    # Spanish / French / Polish / Portuguese GPLv2+ equivalents (oscarResources_*.properties)
    re.compile(r"versi[oó]n\s+2(?:\.0)?\s+de\s+la\s+licencia[^.;\n]{0,100}(?:cualquier\s+versi[oó]n\s+posterior|o\s+posterior)", re.I),
    re.compile(r"version\s+2(?:\.0)?\s+de\s+la\s+licence[^.;\n]{0,100}(?:toute\s+version\s+ult[eé]rieure|ou\s+ult[eé]rieure)", re.I),
    re.compile(r"wersj[ia]\s+2(?:\.0)?\s+licencji[^.;\n]{0,100}(?:p[oó][zź]niejsz|kolejn)", re.I),
    re.compile(r"vers[aã]o\s+2(?:\.0)?\s+da\s+licen[cç]a[^.;\n]{0,100}(?:qualquer\s+vers[aã]o\s+posterior|ou\s+posterior)", re.I),
    re.compile(r"(?:licen[cç]a\s+p[uú]blica\s+geral|general\s+public\s+license)[^.;\n]{0,80}vers[aã]o\s+2(?:\.0)?[^.;\n]{0,80}posterior", re.I),
    re.compile(r"licence\s+publique\s+g[eé]n[eé]rale[^.;\n]{0,80}version\s+2(?:\.0)?[^.;\n]{0,80}ult[eé]rieure", re.I),
    re.compile(r"version\s+2(?:\.0)?\s+de\s+la\s+licence\s+publique\s+g[eé]n[eé]rale[^.;\n]{0,120}(?:toute\s+version\s+ult[eé]rieure|ou\s+ult[eé]rieure)", re.I),
    re.compile(r"licencia\s+p[uú]blica\s+general[^.;\n]{0,80}versi[oó]n\s+2(?:\.0)?[^.;\n]{0,80}posterior", re.I),
)

# Dual / other non-GPL-2.0-only licenses explicitly out of scope
OTHER_LICENSE_PATTERNS: tuple[re.Pattern[str], ...] = (
    re.compile(r"\bmit\b.{0,40}\bgpl\b|\bgpl\b.{0,40}\bmit\b", re.I),
    re.compile(r"\bmit\s+license\b", re.I),
    re.compile(r"\bdual\s+licensed\b", re.I),
    re.compile(r"\bagpl\b|\baffero\s+general\s+public\s+license\b", re.I),
    re.compile(r"\blgpl\b|\blesser\s+general\s+public\s+license\b", re.I),
    re.compile(r"\bgpl-?3\b|general\s+public\s+license[^.\n]{0,60}version\s+3", re.I),
    re.compile(r"\bcc-by-sa\b|creative\s+commons", re.I),
    re.compile(r"apache\s+license", re.I),
)

# Soft GPL-2.0-only prose indicators (evaluated after GPL2_OR_LATER_PATTERNS and OTHER_LICENSE_PATTERNS)
GPL2_ONLY_HEADER_PATTERNS: tuple[tuple[str, re.Pattern[str]], ...] = (
    ("gpl-version-2-only", re.compile(r"(?:gnu\s+)?general\s+public\s+license[^.\n]{0,80}(?:version\s+2(?:\.0)?|v2(?:\.0)?)\b", re.I)),
    ("released-under-gpl-v2", re.compile(r"(?:released|licensed|published|distributed)\s+under\s+(?:the\s+)?gpl\s*[- ]?v?2(?:\.0)?\b(?!\s*\+|\s*-\s*or\s*-\s*later)", re.I)),
    ("explicit-gpl2-only-label", re.compile(r"\bgpl\s*[- ]?v?2(?:\.0)?\s*[- ]?only\b", re.I)),
)

# Runtime UI license notices inside .properties key=value lines (English + Spanish + French + Portuguese)
PROPS_UI_GPL2_RE = re.compile(
    r"(?:(?:general\s+public\s+license|licencia\s+p[uú]blica\s+general|licence\s+publique\s+g[eé]n[eé]rale|licen[cç]a\s+p[uú]blica\s+geral)"
    r"[^.\n]{0,80}(?:version|versi[oó]n|vers[aã]o)\s+2(?:\.0)?\b"
    r"|(?:version|versi[oó]n|vers[aã]o)\s+2(?:\.0)?\s+(?:de\s+la|of\s+the|da)\s+"
    r"(?:general\s+public\s+license|licencia\s+p[uú]blica\s+general|licence\s+publique\s+g[eé]n[eé]rale|licen[cç]a\s+p[uú]blica\s+geral))",
    re.I,
)

METADATA_GPL2_RE = re.compile(
    r"\bgpl[- ]?v?2(?:\.0)?\b|\(gpl\)\s*v?2(?:\.0)?\b|general\s+public\s+license[^.\n]{0,60}(?:version\s+2(?:\.0)?|v2(?:\.0)?)\b",
    re.I,
)


def decode_text(raw: bytes, is_properties: bool = False) -> str:
    text = raw.decode("utf-8", errors="replace")
    if is_properties:
        text = re.sub(
            r"\\u([0-9a-fA-F]{4})",
            lambda m: chr(int(m.group(1), 16)),
            text,
        )
    return html.unescape(text)


def normalize_header(text: str, max_lines: int = 80) -> str:
    lines = text.splitlines()[:max_lines]
    cleaned: list[str] = []
    for line in lines:
        s = line.strip()
        s = re.sub(r"^(?:<!--|--|/\*\*?|<%--|#+|//+|;+)\s*", "", s)
        s = re.sub(r"^\*+\s*", "", s)
        for suffix in ("--!>", "-->", "--%>", "*/"):
            if s.endswith(suffix):
                s = s[:-len(suffix)].rstrip()
                break
        s = re.sub(r"\s+\*+\s+", " ", s)
        s = re.sub(r"\s+\*+$", "", s)
        cleaned.append(s)
    return re.sub(r"\s+", " ", " ".join(cleaned)).strip()


def is_verbatim_exempt(rel_path: str) -> bool:
    if rel_path in VERBATIM_EXEMPT_PATHS:
        return True
    if any(rel_path.startswith(prefix) for prefix in VERBATIM_EXEMPT_PREFIXES):
        # Restrict docs/ exemptions strictly to non-code files
        if rel_path.startswith(("docs/legal/relicensing/", "docs/security/cleanroom/")):
            if Path(rel_path).suffix.lower() in (".java", ".jsp", ".jspf", ".js", ".py"):
                return False
        return True
    return False


def check_metadata_file(rel_path: str, text: str) -> str | None:
    if rel_path == "pom.xml":
        m = re.search(r"<licenses>(.*?)</licenses>", text, re.S | re.I)
        if not m:
            return "pom-missing-licenses-block"
        block = re.sub(r"\s+", " ", m.group(1))
        if not any(p.search(block) for p in GPL2_OR_LATER_PATTERNS) and METADATA_GPL2_RE.search(block):
            return "pom-license-gpl-2.0-only"
        return None
    if rel_path == "README.md":
        for idx, line in enumerate(text.splitlines(), 1):
            if METADATA_GPL2_RE.search(line) and not any(p.search(line) for p in GPL2_OR_LATER_PATTERNS):
                return f"readme-gpl-2.0-only:L{idx}"
        return None
    if rel_path == "CONTRIBUTING.md":
        for idx, line in enumerate(text.splitlines(), 1):
            if METADATA_GPL2_RE.search(line) and not any(p.search(line) for p in GPL2_OR_LATER_PATTERNS):
                return f"contributing-gpl-2.0-only:L{idx}"
        return None
    if rel_path == "src/main/webapp/gpl.htm":
        # Inspect custom OSCAR/CARLOS preamble before verbatim FSF GPLv2 text
        split_m = re.search(r"<h2[^>]*>\s*GNU GENERAL PUBLIC LICENSE", text, re.I)
        preamble = text[:split_m.start()] if split_m else text
        # Strip leading HTML license comment (lines 1-25) so we inspect the rendered preamble body
        body_m = re.search(r"<body[^>]*>([\s\S]*)", preamble, re.I)
        body_txt = re.sub(r"\s+", " ", re.sub(r"<[^>]+>", " ", body_m.group(1))) if body_m else preamble
        if METADATA_GPL2_RE.search(body_txt) and not any(p.search(body_txt) for p in GPL2_OR_LATER_PATTERNS):
            return "gpl-htm-preamble-gpl-2.0-only"
        return None
    return None


def classify_file(rel_path: str, raw: bytes) -> str | None:
    """Return a non-empty violation reason if the file is explicit GPL-2.0-only or a tracked derivative."""
    if is_verbatim_exempt(rel_path):
        return None
    if rel_path in EXPLICIT_GPL2_DERIVATIVES:
        return "explicit-gpl2-derivative"

    suffix = Path(rel_path).suffix.lower()
    if suffix in BINARY_EXTENSIONS:
        return None

    if rel_path in TOP_LEVEL_METADATA_FILES:
        return check_metadata_file(rel_path, decode_text(raw))

    if rel_path.startswith("docs/") or rel_path.startswith("reports/") or suffix == ".md":
        return None

    if (
        suffix not in HEADER_SCAN_EXTENSIONS
        and rel_path not in HEADER_SCAN_EXACT_NAMES
        and Path(rel_path).name not in HEADER_SCAN_BASENAMES
    ):
        return None

    is_props = suffix == ".properties"
    full_text = decode_text(raw, is_properties=is_props)

    # 1. Unbounded full-body check for SPDX expressions, hard GPL-2.0-only markers, and copied-method fingerprints
    for m in SPDX_IDENTIFIER_RE.finditer(full_text):
        raw_expr = m.group(1) if m.group(1) is not None else m.group(2)
        if spdx_expression_requires_gpl2_only(raw_expr):
            return "spdx-gpl-2.0-only"
    for label, pattern in HARD_GPL2_ONLY_PATTERNS:
        if pattern.search(full_text):
            return label
    for label, pattern in COPIED_GPL2_FINGERPRINTS:
        if pattern.search(full_text):
            return label

    # 2. Check runtime UI license strings inside .properties key=value lines
    if is_props:
        for idx, ln in enumerate(full_text.splitlines(), 1):
            stripped = ln.lstrip()
            if not stripped or stripped.startswith(("#", "!", "/*", "*")) or "=" not in stripped:
                continue
            if PROPS_UI_GPL2_RE.search(stripped) and not any(p.search(stripped) for p in GPL2_OR_LATER_PATTERNS):
                return f"properties-ui-gpl-2.0-only:L{idx}"

    # 3. Leading header check (first 80 lines)
    bounded_text = full_text[:HEADER_READ_CAP]
    if is_props:
        comment_lines = [ln for ln in bounded_text.splitlines()[:80] if ln.lstrip().startswith(("#", "!"))]
        header = normalize_header("\n".join(comment_lines), max_lines=80)
    else:
        header = normalize_header(bounded_text, max_lines=80)

    if not header:
        return None

    if any(p.search(header) for p in GPL2_OR_LATER_PATTERNS):
        return None
    if any(p.search(header) for p in OTHER_LICENSE_PATTERNS):
        return None

    header_without_spdx = SPDX_IDENTIFIER_RE.sub("", header)
    for label, pattern in GPL2_ONLY_HEADER_PATTERNS:
        if pattern.search(header_without_spdx):
            return label

    # 4. Unlicensed explicit Indivica / WELL copyright header without any license grant
    if UNLICENSED_VENDOR_COPYRIGHT_RE.search(header):
        return "unlicensed-vendor-copyright"

    return None


def _read_bounded_bytes(rel_path: str, abs_path: Path) -> bytes:
    # Unbounded read for all non-binary scanned text files so late-file hard markers/fingerprints cannot hide
    if Path(rel_path).suffix.lower() in BINARY_EXTENSIONS:
        return b""
    return abs_path.read_bytes()


def iter_tracked_files(repo_root: Path) -> list[str]:
    out = subprocess.check_output(
        ["git", "-C", str(repo_root), "ls-files", "-z"],
        env=clean_git_env(),
    )
    return [p.decode("utf-8", errors="surrogateescape") for p in out.split(b"\0") if p]


def scan_repository(repo_root: Path) -> dict[str, str]:
    findings: dict[str, str] = {}
    for rel_path in iter_tracked_files(repo_root):
        abs_path = repo_root / rel_path
        if not abs_path.is_file() or abs_path.is_symlink():
            continue
        reason = classify_file(rel_path, _read_bounded_bytes(rel_path, abs_path))
        if reason is not None:
            findings[rel_path] = reason
    return findings


def scan_directory(root_dir: Path) -> dict[str, str]:
    """Pure-filesystem scan (no git required) used to validate CLEAN_BASE_SHA before commit."""
    findings: dict[str, str] = {}
    for root, dirs, files in os.walk(root_dir):
        dirs[:] = [d for d in dirs if d not in (".git", "target")]
        for fname in files:
            abs_path = Path(root) / fname
            if abs_path.is_symlink() or not abs_path.is_file():
                continue
            rel_path = abs_path.relative_to(root_dir).as_posix()
            reason = classify_file(rel_path, _read_bounded_bytes(rel_path, abs_path))
            if reason is not None:
                findings[rel_path] = reason
    return findings


def load_allowlist_entries(path: Path) -> dict[str, dict]:
    data = json.loads(path.read_text(encoding="utf-8"))
    if data.get("schemaVersion") != 1 or not isinstance(data.get("entries"), list):
        raise ValueError(f"Invalid allowlist schema in {path}")
    entries: dict[str, dict] = {}
    for item in data["entries"]:
        if isinstance(item, dict):
            p = str(item["path"])
            meta = item
        else:
            p = str(item)
            meta = {"path": p}
        if p in entries:
            raise ValueError(f"Duplicate allowlist path: {p}")
        entries[p] = meta
    expected = data.get("expectedCount")
    if expected is not None and (type(expected) is not int or expected != len(entries)):
        raise ValueError(f"Allowlist expectedCount ({expected}) != actual entries ({len(entries)}) in {path}")
    return entries


def load_allowlist(path: Path) -> set[str]:
    return set(load_allowlist_entries(path))


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repo", type=Path, default=Path.cwd(), help="Repository root")
    parser.add_argument("--allowlist", type=Path, default=DEFAULT_ALLOWLIST,
                        help="Path to shrinking GPL-2.0-only allowlist JSON")
    parser.add_argument("--base-allowlist", type=Path, default=None,
                        help="Optional PR-base allowlist JSON to enforce strict monotonic shrinkage")
    parser.add_argument("--zero-allowlist", action="store_true",
                        help="Fail if ANY explicit GPL-2.0-only file remains (Batch 8 strict mode)")
    parser.add_argument("--json", dest="as_json", action="store_true", help="Emit JSON summary")
    args = parser.parse_args(argv)

    repo_root = args.repo.resolve()
    findings = scan_repository(repo_root)
    head_entries = {} if args.zero_allowlist else load_allowlist_entries(args.allowlist)
    allowlist = set(head_entries)

    found_paths = set(findings)
    unexpected = sorted(found_paths - allowlist)
    stale = sorted(allowlist - found_paths)

    added_allowlist: list[str] = []
    removed_track1: list[str] = []
    if args.base_allowlist is not None:
        base_entries = load_allowlist_entries(args.base_allowlist)
        base_paths = set(base_entries)
        added_allowlist = sorted(allowlist - base_paths)
        removed_track1 = sorted(
            p for p in (base_paths - allowlist)
            if base_entries[p].get("category") == "track1-cleanroom"
        )

    ok = not unexpected and not stale and not added_allowlist
    report = {
        "totalDetected": len(findings),
        "allowlistCount": len(allowlist),
        "unexpected": [{"path": p, "reason": findings[p]} for p in unexpected],
        "staleAllowlistEntries": stale,
        "addedAllowlistEntries": added_allowlist,
        "removedTrack1Entries": removed_track1,
        "ok": ok,
    }
    if args.as_json:
        print(json.dumps(report, indent=2))
    else:
        print(
            f"GPL-2.0-only compliance scan: detected={len(findings)}, "
            f"allowlist={len(allowlist)}, unexpected={len(unexpected)}, "
            f"stale={len(stale)}, added={len(added_allowlist)}"
        )
        for item in report["unexpected"]:
            print(f"  UNEXPECTED: {item['path']} ({item['reason']})")
        for p in stale:
            print(f"  STALE_ALLOWLIST: {p}")
        for p in added_allowlist:
            print(f"  ALLOWLIST_GROWTH: {p}")

    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
