#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later
"""Role C out-of-band dual-channel originality auditor (Clean-Room v2 F10).

Supports:
  - Java, JSP (scriptlet + HTML/JSTL split), and JavaScript lexers.
  - Cross-file comparison: compares new `.js` files against BOTH excised `.js` files AND
    `<script>` blocks extracted from excised `.jsp` files, plus corpus-wide many-to-many
    comparison across renamed Tier C / decomposed @Service classes.
  - Dual-channel Winnowing (raw token stream + identifier/literal-normalized structural stream)
    after filtering Tier A JPA/table annotations and standard import/package boilerplate.
  - Policy thresholds (F10):
      * < 40 non-boilerplate tokens -> routed to HUMAN_REVIEW (never automatic reject).
      * >= 30% containment -> REJECT (Role B redesign from spec ONLY).
      * > 15% containment OR >= 20 contiguous non-boilerplate tokens -> HUMAN_REVIEW.
      * Otherwise -> PASS.
"""
from __future__ import annotations

import argparse
import hashlib
from html.parser import HTMLParser
import json
from pathlib import Path
import re
import sys

JAVA_KEYWORDS = frozenset({
    "abstract", "assert", "boolean", "break", "byte", "case", "catch", "char", "class",
    "const", "continue", "default", "do", "double", "else", "enum", "extends", "final",
    "finally", "float", "for", "goto", "if", "implements", "import", "instanceof", "int",
    "interface", "long", "native", "new", "package", "private", "protected", "public",
    "record", "return", "sealed", "short", "static", "strictfp", "super", "switch",
    "synchronized", "this", "throw", "throws", "transient", "try", "var", "void",
    "volatile", "while", "yield", "permits", "non-sealed", "true", "false", "null",
})

JS_KEYWORDS = frozenset({
    "async", "await", "break", "case", "catch", "class", "const", "continue", "debugger",
    "default", "delete", "do", "else", "export", "extends", "false", "finally", "for",
    "function", "if", "import", "in", "instanceof", "let", "new", "null", "of", "return",
    "static", "super", "switch", "this", "throw", "true", "try", "typeof", "undefined",
    "var", "void", "while", "with", "yield",
})

TOKEN_RE = re.compile(
    r"//[^\n]*|/\*[\s\S]*?\*/|<%--[\s\S]*?--%>|<!--[\s\S]*?--!?>"
    r"|\"(?:\\.|[^\"\\])*\"|'(?:\\.|[^'\\])*'|`(?:\\.|[^`\\])*`"
    r"|\b\d+(?:\.\d+)?[lLfFdD]?\b"
    r"|[A-Za-z_$][A-Za-z0-9_$]*"
    r"|[{}()\[\];,.:?+\-*/%&|^!~<>]=?"
)

SCRIPTLET_RE = re.compile(r"<%(?!@|--|=)([\s\S]*?)%>")


class _ScriptSplitParser(HTMLParser):
    def __init__(self) -> None:
        super().__init__(convert_charrefs=False)
        self._in_script = False
        self.scripts: list[str] = []
        self.non_scripts: list[str] = []

    def handle_starttag(self, tag: str, attrs: list[tuple[str, str | None]]) -> None:
        if tag.lower() == "script":
            self._in_script = True
        else:
            self.non_scripts.append(self.get_starttag_text() or f"<{tag}>")

    def handle_endtag(self, tag: str) -> None:
        if tag.lower() == "script":
            self._in_script = False
        else:
            self.non_scripts.append(f"</{tag}>")

    def handle_data(self, data: str) -> None:
        if self._in_script:
            self.scripts.append(data)
        else:
            self.non_scripts.append(data)


def strip_java_boilerplate(text: str) -> str:
    lines = []
    for ln in text.splitlines():
        s = ln.strip()
        if s.startswith(("package ", "import ", "@Table(", "@Column(", "@Entity", "@Id", "@GeneratedValue", "@Override")):
            continue
        lines.append(ln)
    return "\n".join(lines)


def lex_tokens(text: str, lang: str) -> tuple[list[str], list[str]]:
    """Return (raw_tokens, normalized_tokens) excluding comments and whitespace."""
    if lang == "java":
        text = strip_java_boilerplate(text)
    keywords = JAVA_KEYWORDS if lang == "java" else JS_KEYWORDS
    raw: list[str] = []
    norm: list[str] = []
    for m in TOKEN_RE.finditer(text):
        tok = m.group(0)
        if tok.startswith(("//", "/*", "<%--", "<!--")):
            continue
        raw.append(tok)
        if tok[0] in ("\"", "'", "`"):
            norm.append("$STR")
        elif tok[0].isdigit():
            norm.append("$NUM")
        elif tok[0].isalpha() or tok[0] in ("_", "$"):
            norm.append(tok if tok in keywords else "$ID")
        else:
            norm.append(tok)
    return raw, norm


def extract_jsp_streams(text: str) -> tuple[str, str, str]:
    """Split a JSP into (scriptlet_java, inline_js, html_jstl)."""
    scriptlets = "\n".join(m.group(1) for m in SCRIPTLET_RE.finditer(text))
    no_scriptlets = SCRIPTLET_RE.sub("", text)
    parser = _ScriptSplitParser()
    parser.feed(no_scriptlets)
    parser.close()
    inline_js = "\n".join(parser.scripts)
    html_only = "".join(parser.non_scripts)
    return scriptlets, inline_js, html_only


def winnow_fingerprints(tokens: list[str], k: int = 7, w: int = 4) -> set[str]:
    if len(tokens) < k:
        return set()
    kgrams = [
        hashlib.sha256(" ".join(tokens[i:i + k]).encode("utf-8")).hexdigest()[:16]
        for i in range(len(tokens) - k + 1)
    ]
    if len(kgrams) <= w:
        return {min(kgrams)} if kgrams else set()
    fps: set[str] = set()
    for i in range(len(kgrams) - w + 1):
        fps.add(min(kgrams[i:i + w]))
    return fps


def longest_common_contiguous(a: list[str], b: list[str]) -> int:
    if not a or not b:
        return 0
    # Index 5-grams in b for fast exact contiguous span detection
    seed = 5
    if len(a) < seed or len(b) < seed:
        return 0
    positions: dict[tuple[str, ...], list[int]] = {}
    for j in range(len(b) - seed + 1):
        key = tuple(b[j:j + seed])
        positions.setdefault(key, []).append(j)
    best = 0
    for i in range(len(a) - seed + 1):
        key = tuple(a[i:i + seed])
        for j in positions.get(key, ()):
            length = seed
            while i + length < len(a) and j + length < len(b) and a[i + length] == b[j + length]:
                length += 1
            if length > best:
                best = length
    return best


def collect_corpus_streams(files: list[Path]) -> list[dict]:
    streams: list[dict] = []
    for p in sorted(files):
        text = p.read_text(encoding="utf-8", errors="replace")
        ext = p.suffix.lower()
        if ext == ".java":
            raw, norm = lex_tokens(text, "java")
            streams.append({"source": str(p), "channel": "java", "raw": raw, "norm": norm})
        elif ext in (".js", ".mjs", ".cjs"):
            raw, norm = lex_tokens(text, "js")
            streams.append({"source": str(p), "channel": "js", "raw": raw, "norm": norm})
        elif ext in (".jsp", ".jspf"):
            scriptlets, inline_js, html_only = extract_jsp_streams(text)
            if scriptlets.strip():
                r, n = lex_tokens(scriptlets, "java")
                streams.append({"source": f"{p}#scriptlet", "channel": "java", "raw": r, "norm": n})
            if inline_js.strip():
                r, n = lex_tokens(inline_js, "js")
                streams.append({"source": f"{p}#script", "channel": "js", "raw": r, "norm": n})
            if html_only.strip():
                r, n = lex_tokens(html_only, "js")
                streams.append({"source": f"{p}#html", "channel": "html", "raw": r, "norm": n})
    return streams


def audit_originality(new_files: list[Path], reference_files: list[Path]) -> dict:
    new_streams = collect_corpus_streams(new_files)
    ref_streams = collect_corpus_streams(reference_files)

    results: list[dict] = []
    rejected = 0
    review = 0

    for ns in new_streams:
        n_tokens = len(ns["raw"])
        n_raw_fp = winnow_fingerprints(ns["raw"])
        n_norm_fp = winnow_fingerprints(ns["norm"])

        best_raw_pct = 0.0
        best_norm_pct = 0.0
        best_contig = 0
        best_ref = None

        for rs in ref_streams:
            if rs["channel"] != ns["channel"]:
                continue
            r_raw_fp = winnow_fingerprints(rs["raw"])
            r_norm_fp = winnow_fingerprints(rs["norm"])
            raw_pct = (100.0 * len(n_raw_fp & r_raw_fp) / len(n_raw_fp)) if n_raw_fp else 0.0
            norm_pct = (100.0 * len(n_norm_fp & r_norm_fp) / len(n_norm_fp)) if n_norm_fp else 0.0
            contig = longest_common_contiguous(ns["raw"], rs["raw"])
            if max(raw_pct, norm_pct) > max(best_raw_pct, best_norm_pct) or contig > best_contig:
                best_raw_pct = max(best_raw_pct, raw_pct)
                best_norm_pct = max(best_norm_pct, norm_pct)
                best_contig = max(best_contig, contig)
                best_ref = rs["source"]

        peak = max(best_raw_pct, best_norm_pct)
        if n_tokens < 40 and (peak > 15.0 or best_contig >= 20):
            verdict = "HUMAN_REVIEW"
            review += 1
        elif peak >= 30.0:
            verdict = "REJECT"
            rejected += 1
        elif peak > 15.0 or best_contig >= 20:
            verdict = "HUMAN_REVIEW"
            review += 1
        else:
            verdict = "PASS"

        results.append({
            "source": ns["source"],
            "channel": ns["channel"],
            "tokens": n_tokens,
            "rawContainmentPct": round(best_raw_pct, 2),
            "normContainmentPct": round(best_norm_pct, 2),
            "longestContiguousTokens": best_contig,
            "closestReference": best_ref,
            "verdict": verdict,
        })

    return {
        "schemaVersion": 1,
        "checkedStreams": len(results),
        "rejected": rejected,
        "humanReview": review,
        "ok": rejected == 0,
        "results": results,
    }


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--new", nargs="+", type=Path, required=True, help="Clean-room output files/dirs")
    parser.add_argument("--ref", nargs="+", type=Path, required=True, help="Excised legacy reference files/dirs")
    parser.add_argument("--json", dest="as_json", action="store_true")
    args = parser.parse_args(argv)

    def expand(items: list[Path]) -> list[Path]:
        out: list[Path] = []
        for it in items:
            if it.is_dir():
                out.extend(p for p in it.rglob("*") if p.is_file() and p.suffix.lower() in {".java", ".js", ".mjs", ".cjs", ".jsp", ".jspf"})
            elif it.is_file():
                out.append(it)
        return out

    report = audit_originality(expand(args.new), expand(args.ref))
    if args.as_json:
        print(json.dumps(report, indent=2))
    else:
        print(
            f"audit_originality: streams={report['checkedStreams']}, "
            f"rejected={report['rejected']}, humanReview={report['humanReview']}"
        )
        for r in report["results"]:
            if r["verdict"] != "PASS":
                print(
                    f"  {r['verdict']}: {r['source']} (raw={r['rawContainmentPct']}%, "
                    f"norm={r['normContainmentPct']}%, contig={r['longestContiguousTokens']}, ref={r['closestReference']})"
                )
    return 0 if report["ok"] else 1


if __name__ == "__main__":
    sys.exit(main())
