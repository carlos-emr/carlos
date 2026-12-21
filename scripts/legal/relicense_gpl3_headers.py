#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Move file-level "GPL version 2 or any later version" notices to version 3 or any later version.

release/2026.08 is moving to AGPL-3.0-or-later. Its files that grant GPL version 2 *or any later
version* take up the "later version" option: their notices now name version 3. This tool makes that
change and nothing else.

What it changes, and only inside the file's header (the comment lines before the first line of code,
within the first HEADER_LINES lines; XML, DOCTYPE, JSP directive and Java package lines do not end
the header):
  * the "2" of "version 2 [of the License], or (at your option) any later version" and its short
    forms ("version 2 or later", "GPL v2 or later", "GPLv2+", "GPL2+"), and
  * ``SPDX-License-Identifier: GPL-2.0-or-later`` (and ``GPL-2.0+``), which becomes ``GPL-3.0-or-later``.

What it never changes:
  * a file whose header grants GPL version 2 only (``GPL-2.0-only``, "version 2" with no "later",
    or one of the hard markers of scripts/ci/check_gpl2_only_compliance.py); the whole file is left;
  * LGPL and AGPL notices, and a file whose header mixes either with a GPL-2+ notice;
  * paths in relicense_exclusions.txt (Flyway migrations, write-protected trees, vendored code,
    licence texts, sealed records) and binary files;
  * text below the header, such as licence wording used as test data; it is reported as residual.

Bytes are handled as Latin-1, so encoding, BOM, line endings and every other byte stay as they were.

Usage (from the repository root):
  relicense_gpl3_headers.py --report out.tsv   # classify every tracked file, write no file
  relicense_gpl3_headers.py --apply            # rewrite the files classified "rewrite"
  relicense_gpl3_headers.py --check            # exit 1 while any file would still be rewritten
"""
from __future__ import annotations

import argparse
import fnmatch
import importlib.util
import re
import subprocess
import sys
from collections import Counter
from dataclasses import dataclass, field
from pathlib import Path

HEADER_LINES = 80
SCRIPT_DIR = Path(__file__).resolve().parent
EXCLUSIONS_FILE = SCRIPT_DIR / "relicense_exclusions.txt"
GATE_FILE = SCRIPT_DIR.parent / "ci" / "check_gpl2_only_compliance.py"

BINARY_EXTENSIONS = frozenset({
    ".png", ".jpg", ".jpeg", ".gif", ".ico", ".bmp", ".webp", ".pdf", ".zip", ".gz", ".tar",
    ".jar", ".war", ".class", ".woff", ".woff2", ".ttf", ".otf", ".eot", ".odg", ".odt", ".doc",
    ".docx", ".xls", ".xlsx", ".p12", ".jks", ".der", ".bin", ".exe", ".dll", ".so", ".mp3",
    ".mp4", ".wav", ".tif", ".tiff", ".jasper",
})
# Markdown and plain HTML only have <!-- --> comments: a "* " or "# " line there is content.
MARKUP_ONLY_EXTENSIONS = frozenset({".md", ".markdown", ".html", ".htm"})

# Separator between the words of a notice: whitespace and the comment markers a wrapped notice
# carries at the start of its next line. Possessive, so a long run cannot backtrack.
SEP = r"(?:[\s*#/;!]|<!--|-->|<%--|--%>|--|\bREM\b)++"
LATER = (rf"(?:,|{SEP})*+or(?:,|{SEP})*+(?:\(?at{SEP}your{SEP}option\)?(?:,|{SEP})*+)?"
         rf"(?:any{SEP})?later\b")

# Each pattern marks the digit to change with group "d"; "whole" replaces the whole match.
REWRITE_PATTERNS: tuple[tuple[re.Pattern[str], str], ...] = (
    (re.compile(rf"\bversion{SEP}(?P<d>2)(?!\d|\.[1-9])(?:\.0)?(?:,?{SEP}of{SEP}the{SEP}licen[cs]e)?{LATER}",
                re.I), "3"),
    (re.compile(rf"\bGPL ?v?(?P<d>2)\+", re.I), "3"),
    (re.compile(rf"\bGPL ?v(?P<d>2){LATER}", re.I), "3"),
    (re.compile(r"\bGPL-(?P<d>2)\.0-or-later\b", re.I), "3"),
    (re.compile(r"\b(?P<whole>GPL-2\.0\+)", re.I), "GPL-3.0-or-later"),
)

# A version-2 statement the rewrite patterns do not cover means "version 2 only" (refuse the file).
VERSION_2_ANY = re.compile(rf"\bversion{SEP}(?P<d>2)(?!\d|\.[1-9])", re.I)
GPL_2_ONLY_SHORT = re.compile(
    rf"\bGPL[ -]?v?(?P<d>2)(?:\.0)?(?![\d+]|\.\d|-or-later|{SEP}or{SEP}(?:any{SEP})?later)", re.I)
LESSER_OR_AFFERO = re.compile(r"\bLGPL|\bAGPL|Lesser\s+General|Library\s+General|\bAffero\b", re.I)
ANY_VERSION_2 = re.compile(rf"\bversion{SEP}2\b|\bGPL[ -]?v?2\b", re.I)

LINE_MARKERS = ("//", "#", "--", ";", "*", "REM ", "::")
BLOCK_OPENERS = (("/*", "*/"), ("<!--", "-->"), ("<%--", "--%>"), ("<%/*", "*/"))
DOCSTRING_OPENERS = ('"""', "'''")
# Lines that may precede or sit between header comments without ending the header.
PREAMBLE = re.compile(
    r"^(?:<\?xml\b|<!DOCTYPE\b|<%@|<fmt:set(?:Bundle|Locale)\b|package\s+[\w.]+\s*;|import\s+(?:static\s+)?[\w.*]+\s*;|@echo off\b)", re.I)
# Files that are nothing but a licence notice (header templates): every line is header.
WHOLE_FILE_HEADERS = ("utils/headers/*",)
# A "version 2" mention counts as a GPL statement only with GNU/GPL wording just before it, so an
# Apache "Version 2.0" or a "@version 2.0" tag never refuses a file.
GPL_CONTEXT = re.compile(r"GNU|GPL|General\s+Public|Licencia|Licence\s+publique", re.I)
GPL_CONTEXT_CHARS = 160


@dataclass
class Verdict:
    kind: str  # rewrite | gpl2-only | other-licence | excluded | no-notice
    rewrites: int = 0
    residual_lines: list[int] = field(default_factory=list)
    reason: str = ""


def _load_hard_markers() -> tuple[re.Pattern[str], ...]:
    """The fail-closed GPL-2.0-only markers, taken from the release gate so the two never drift."""
    spec = importlib.util.spec_from_file_location("check_gpl2_only_compliance", GATE_FILE)
    module = importlib.util.module_from_spec(spec)
    assert spec.loader is not None
    spec.loader.exec_module(module)
    return tuple(pattern for _, pattern in module.HARD_GPL2_ONLY_PATTERNS)


HARD_GPL2_ONLY = _load_hard_markers()


def _load_exclusions() -> list[str]:
    patterns = []
    for line in EXCLUSIONS_FILE.read_text(encoding="utf-8").splitlines():
        entry = line.split("#", 1)[0].strip()
        if entry:
            patterns.append(entry)
    return patterns


EXCLUSIONS = _load_exclusions()


def is_excluded(path: str) -> bool:
    name = path.rsplit("/", 1)[-1]
    for pattern in EXCLUSIONS:
        if pattern.startswith("name:"):
            if fnmatch.fnmatchcase(name, pattern[5:]):
                return True
        elif fnmatch.fnmatchcase(path, pattern):
            return True
    return False


def comment_lines(path: str, text: str) -> set[int]:
    """0-based indexes of the header's comment lines: those before the first line of code."""
    if any(fnmatch.fnmatchcase(path, pattern) for pattern in WHOLE_FILE_HEADERS):
        return set(range(min(HEADER_LINES, len(text.splitlines()))))
    markup_only = Path(path).suffix.lower() in MARKUP_ONLY_EXTENSIONS
    openers = (("<!--", "-->"),) if markup_only else BLOCK_OPENERS
    result: set[int] = set()
    block_end: str | None = None
    for index, line in enumerate(text.splitlines()[:HEADER_LINES]):
        stripped = line.strip().lstrip("\ufeff\xef\xbb\xbf")
        if block_end == ">":  # the rest of a multi-line <!DOCTYPE ...>
            if ">" in stripped:
                block_end = None
            continue
        if block_end is not None:
            result.add(index)
            if block_end in stripped:
                block_end = None
            continue
        if not stripped:
            continue
        opened = False
        candidates = list(openers)
        if not markup_only:
            candidates += [(quote, quote) for quote in DOCSTRING_OPENERS]
        for opener, closer in candidates:
            if stripped.startswith(opener):
                result.add(index)
                opened = True
                if closer not in stripped[len(opener):]:
                    block_end = closer
                break
        if opened:
            continue
        if not markup_only and stripped.startswith(LINE_MARKERS):
            result.add(index)
            continue
        if PREAMBLE.match(stripped):
            if stripped.upper().startswith("<!DOCTYPE") and ">" not in stripped:
                block_end = ">"
                continue
            # A directive can open the header comment on its own line: <%@ page ... %><%--
            for opener, closer in openers:
                at = stripped.find(opener)
                if at > 0:
                    result.add(index)
                    if closer not in stripped[at + len(opener):]:
                        block_end = closer
                    break
            continue
        break  # the first line of code ends the header
    return result


def _line_starts(text: str) -> list[int]:
    starts = [0]
    for match in re.finditer(r"\r\n|\r|\n", text):
        starts.append(match.end())
    return starts


def _line_of(starts: list[int], offset: int) -> int:
    lo, hi = 0, len(starts) - 1
    while lo < hi:
        mid = (lo + hi + 1) // 2
        if starts[mid] <= offset:
            lo = mid
        else:
            hi = mid - 1
    return lo


def _analyse(path: str, data: bytes) -> tuple[Verdict, list[tuple[int, int, str]]]:
    if is_excluded(path):
        return Verdict("excluded", reason="path"), []
    if Path(path).suffix.lower() in BINARY_EXTENSIONS or b"\0" in data[:8192]:
        return Verdict("excluded", reason="binary"), []
    text = data.decode("latin-1")
    starts = _line_starts(text)
    comments = comment_lines(path, text)

    edits: list[tuple[int, int, str]] = []
    covered: set[int] = set()
    residual: set[int] = set()
    for pattern, replacement in REWRITE_PATTERNS:
        for match in pattern.finditer(text):
            group = "whole" if "whole" in pattern.groupindex else "d"
            start, end = match.span(group)
            line = _line_of(starts, start)
            if line in comments:
                if start not in covered:
                    covered.add(start)
                    edits.append((start, end, replacement))
            else:
                residual.add(line + 1)

    header = "\n".join(text.splitlines()[i] for i in sorted(comments))
    verdict = Verdict("no-notice", residual_lines=sorted(residual))

    for marker in HARD_GPL2_ONLY:
        if marker.search(header):
            verdict.kind, verdict.reason = "gpl2-only", marker.pattern[:40]
            return verdict, []
    header_digits = {m.start("d") for m in VERSION_2_ANY.finditer(text)
                     if _line_of(starts, m.start("d")) in comments
                     and GPL_CONTEXT.search(text, max(0, m.start() - GPL_CONTEXT_CHARS), m.start())}
    header_digits |= {m.start("d") for m in GPL_2_ONLY_SHORT.finditer(text)
                      if _line_of(starts, m.start("d")) in comments}
    if header_digits - covered:
        verdict.kind, verdict.reason = "gpl2-only", "version 2 without later"
        return verdict, []
    if LESSER_OR_AFFERO.search(header) and (edits or ANY_VERSION_2.search(header)):
        verdict.kind, verdict.reason = "other-licence", "LGPL/AGPL in header"
        return verdict, []
    if edits:
        verdict.kind, verdict.rewrites = "rewrite", len(edits)
        return verdict, sorted(edits)
    return verdict, []


def classify(path: str, data: bytes) -> Verdict:
    return _analyse(path, data)[0]


def rewrite(path: str, data: bytes) -> bytes:
    verdict, edits = _analyse(path, data)
    if verdict.kind != "rewrite":
        return data
    text = data.decode("latin-1")
    for start, end, replacement in reversed(edits):
        text = text[:start] + replacement + text[end:]
    return text.encode("latin-1")


def tracked_files() -> list[str]:
    out = subprocess.run(["git", "ls-files", "-z"], check=True, capture_output=True).stdout
    return [p.decode("utf-8", "surrogateescape") for p in out.split(b"\0") if p]


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__.split("\n", 1)[0])
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--report", metavar="TSV")
    mode.add_argument("--apply", action="store_true")
    mode.add_argument("--check", action="store_true")
    parser.add_argument("paths", nargs="*", help="limit to these tracked paths")
    args = parser.parse_args(argv)

    counts: Counter[str] = Counter()
    rows: list[str] = []
    pending: list[str] = []
    for path in args.paths or tracked_files():
        file = Path(path)
        if not file.is_file() or file.is_symlink():
            continue
        data = file.read_bytes()
        verdict, edits = _analyse(path, data)
        counts[verdict.kind] += 1
        if verdict.kind != "excluded" or verdict.residual_lines:
            residual = ",".join(map(str, verdict.residual_lines))
            if verdict.kind != "no-notice" or residual:
                rows.append(f"{path}\t{verdict.kind}\t{verdict.rewrites}\t{verdict.reason}\t{residual}")
        if verdict.kind == "rewrite":
            pending.append(path)
            if args.apply:
                file.write_bytes(rewrite(path, data))

    for kind, count in sorted(counts.items()):
        print(f"{kind}\t{count}")
    if args.report:
        Path(args.report).write_text("path\tkind\trewrites\treason\tresidual_lines\n" + "\n".join(rows) + "\n",
                                     encoding="utf-8")
    if args.check and pending:
        print(f"{len(pending)} file(s) still carry a GPL-2+ header notice, e.g. {pending[0]}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
