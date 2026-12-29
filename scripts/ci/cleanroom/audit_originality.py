#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Role C out-of-band dual-channel originality auditor (Clean-Room v2 F10).

Supports:
  - Java (incl. Java 25 text blocks), JSP (scriptlet + expression + inline JS + HTML/JSTL split),
    JavaScript, CSS, tag/tagx, and SQL lexers.
  - Cross-file comparison AND corpus-union mosaic containment across all excised reference files
    in the same channel (detecting multi-file patchwork copying).
  - Dual-channel Winnowing (`k_raw=7`, `k_norm=15`, `w=4`) with independent reference attribution
    for raw %, normalized %, raw contiguous span, and normalized contiguous span.
  - Policy thresholds (F10):
      * 0 checked streams -> fail closed (`ok=False`).
      * < 40 non-boilerplate tokens -> routed to HUMAN_REVIEW (never automatic reject).
      * >= 30% pairwise OR mosaic containment -> REJECT.
      * > 15% containment OR >= 20 contiguous raw tokens OR >= 45 contiguous normalized tokens -> HUMAN_REVIEW.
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

SUPPORTED_EXTENSIONS: frozenset[str] = frozenset({
    ".java", ".js", ".mjs", ".cjs", ".jsp", ".jspf", ".css", ".tag", ".tagx", ".sql",
})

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

SQL_KEYWORDS = frozenset({
    "select", "from", "where", "join", "left", "right", "inner", "outer", "on", "and",
    "or", "not", "in", "is", "null", "group", "by", "order", "having", "limit", "offset",
    "insert", "into", "values", "update", "set", "delete", "as", "distinct", "union", "all",
    "case", "when", "then", "else", "end", "exists", "between", "like", "asc", "desc",
})

# Preserves Java 25 text blocks, multi-char operators (===, !==, ==, !=, <=, >=, &&, ||, ->, =>, ++, --, =),
# and comments for clean skipping.
TOKEN_RE = re.compile(
    r"//[^\n]*|/\*[\s\S]*?\*/|<%--[\s\S]*?--%>|<!--[\s\S]*?--!?>"
    r'|"""[\s\S]*?"""'
    r"|\"(?:\\.|[^\"\\])*\"|'(?:\\.|[^'\\])*'|`(?:\\.|[^`\\])*`"
    r"|\b\d+(?:\.\d+)?[lLfFdD]?\b"
    r"|[A-Za-z_$][A-Za-z0-9_$]*"
    r"|===|!==|==|!=|<=|>=|&&|\|\||->|=>|\+\+|--|[+\-*/%&|^]=|[{}()\[\];,.:?+\-*/%&|^!~<>=]"
)

SQL_TOKEN_RE = re.compile(
    r"--[^\n]*|/\*[\s\S]*?\*/"
    r"|\"(?:\\.|[^\"\\])*\"|'(?:''|\\.|[^'\\])*'"
    r"|\b\d+(?:\.\d+)?[lLfFdD]?\b"
    r"|[A-Za-z_$][A-Za-z0-9_$]*"
    r"|<>|!=|<=|>=|\|\||[{}()\[\];,.:?+\-*/%&|^!~<>=]"
)

HTML_SEGMENT_RE = re.compile(
    r"(?P<comment><!--[\s\S]*?--!?>|<%--[\s\S]*?--%>)"
    r"|(?P<tag></?[A-Za-z][A-Za-z0-9_:-]*(?:[^<>\"']|\"(?:\\.|[^\"\\])*\"|'(?:\\.|[^'\\])*')*/?>)"
)

HTML_TAG_TOKEN_RE = re.compile(
    r"</?[A-Za-z][A-Za-z0-9_:-]*|/?>"
    r"|\"(?:\\.|[^\"\\])*\"|'(?:\\.|[^'\\])*'"
    r"|\$\{[^}]*\}"
    r"|[A-Za-z_][A-Za-z0-9_:-]*"
    r"|="
)

HTML_TEXT_TOKEN_RE = re.compile(
    r"\$\{[^}]*\}"
    r"|[A-Za-z_][A-Za-z0-9_:-]*"
)

JSP_COMMENT_RE = re.compile(r"<%--[\s\S]*?--%>")
JSP_DIRECTIVE_RE = re.compile(r"<%@[\s\S]*?%>")
BOILERPLATE_ANNOTATIONS = (
    "@Table", "@Column", "@Entity", "@Id", "@GeneratedValue", "@Override",
    "@JoinColumn", "@OneToMany", "@ManyToOne", "@ManyToMany", "@Temporal", "@Transient",
)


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

    def handle_startendtag(self, tag: str, attrs: list[tuple[str, str | None]]) -> None:
        # Preserve self-closing tags without synthesizing fake closing tags
        if tag.lower() != "script":
            self.non_scripts.append(self.get_starttag_text() or f"<{tag}/>")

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
    """Strip package/import lines and balanced single- or multi-line JPA/Override annotations."""
    out: list[str] = []
    i = 0
    n = len(text)
    while i < n:
        # Strip line-start package/import statements
        line_start = (i == 0 or text[i - 1] == "\n")
        if line_start:
            j = i
            while j < n and text[j] in " \t":
                j += 1
            if text.startswith(("package ", "import "), j):
                nl = text.find("\n", j)
                i = n if nl == -1 else nl + 1
                continue
            matched_ann = next((ann for ann in BOILERPLATE_ANNOTATIONS if text.startswith(ann, j) and (
                j + len(ann) == n or not (text[j + len(ann)].isalnum() or text[j + len(ann)] == "_")
            )), None)
            if matched_ann is not None:
                k = j + len(matched_ann)
                while k < n and text[k] in " \t":
                    k += 1
                if k < n and text[k] == "(":
                    depth = 0
                    while k < n:
                        c = text[k]
                        if c in ('"', "'"):
                            q = c
                            k += 1
                            while k < n:
                                if text[k] == "\\":
                                    k += 2
                                    continue
                                if text[k] == q:
                                    k += 1
                                    break
                                k += 1
                            continue
                        if c == "(":
                            depth += 1
                        elif c == ")":
                            depth -= 1
                            if depth == 0:
                                k += 1
                                break
                        k += 1
                while k < n and text[k] in " \t\r":
                    k += 1
                if k < n and text[k] == "\n":
                    k += 1
                i = k
                continue
        out.append(text[i])
        i += 1
    return "".join(out)


def _lex_html_tokens(text: str) -> tuple[list[str], list[str]]:
    """Lex HTML structurally so quoted strings are recognized ONLY inside tag attributes."""
    raw_h: list[str] = []
    norm_h: list[str] = []

    def _emit_text(chunk: str) -> None:
        for tm in HTML_TEXT_TOKEN_RE.finditer(chunk):
            tok = tm.group(0)
            raw_h.append(tok)
            norm_h.append("$EL" if tok.startswith("${") else tok.lower())

    last_end = 0
    for seg in HTML_SEGMENT_RE.finditer(text):
        if seg.start() > last_end:
            _emit_text(text[last_end:seg.start()])
        if seg.group("tag") is not None:
            for tm in HTML_TAG_TOKEN_RE.finditer(seg.group("tag")):
                tok = tm.group(0)
                raw_h.append(tok)
                if tok[0] in ('"', "'"):
                    norm_h.append("$STR")
                elif tok.startswith("${"):
                    norm_h.append("$EL")
                else:
                    norm_h.append(tok.lower())
        last_end = seg.end()

    if last_end < len(text):
        _emit_text(text[last_end:])
    return raw_h, norm_h


def lex_tokens(text: str, lang: str) -> tuple[list[str], list[str]]:
    """Return (raw_tokens, normalized_tokens) excluding comments and whitespace."""
    if lang == "html":
        return _lex_html_tokens(text)

    if lang == "java":
        text = strip_java_boilerplate(text)
    if lang == "java":
        keywords = JAVA_KEYWORDS
        token_re = TOKEN_RE
    elif lang == "sql":
        keywords = SQL_KEYWORDS
        token_re = SQL_TOKEN_RE
    else:
        keywords = JS_KEYWORDS
        token_re = TOKEN_RE

    raw: list[str] = []
    norm: list[str] = []
    for m in token_re.finditer(text):
        tok = m.group(0)
        if tok.startswith(("//", "/*", "<%--", "<!--")) or (lang == "sql" and tok.startswith("--")):
            continue
        raw.append(tok)
        if tok[0] in ('"', "'", "`"):
            norm.append("$STR")
        elif tok[0].isdigit():
            norm.append("$NUM")
        elif tok[0].isalpha() or tok[0] in ("_", "$"):
            key = tok.lower() if lang == "sql" else tok
            norm.append(key if key in keywords else "$ID")
        else:
            norm.append(tok)
    return raw, norm


def _scan_jsp_blocks(text: str) -> tuple[list[str], str]:
    """Extract <% ... %>, <%= ... %>, and <%! ... %> blocks per JSP delimiter rules (first unescaped %>)."""
    java_chunks: list[str] = []
    html_parts: list[str] = []
    i = 0
    n = len(text)
    while i < n:
        pos = text.find("<%", i)
        if pos == -1:
            html_parts.append(text[i:])
            break
        html_parts.append(text[i:pos])
        # Skip JSP comments and directives (already stripped, defensive fallback)
        if text.startswith("<%--", pos):
            end = text.find("--%>", pos + 4)
            i = n if end == -1 else end + 4
            continue
        if text.startswith("<%@", pos):
            end = text.find("%>", pos + 3)
            i = n if end == -1 else end + 2
            continue
        start = pos + 3 if text.startswith("<%=", pos) or text.startswith("<%!", pos) else pos + 2
        j = start
        chunk_parts: list[str] = []
        seg_start = start
        closed = False
        while j < n:
            if text[j:j + 3] == "%\\>":
                chunk_parts.append(text[seg_start:j])
                chunk_parts.append("%>")
                j += 3
                seg_start = j
                continue
            if text[j:j + 2] == "%>":
                chunk_parts.append(text[seg_start:j])
                java_chunks.append("".join(chunk_parts))
                j += 2
                closed = True
                break
            j += 1
        if not closed:
            chunk_parts.append(text[seg_start:n])
            java_chunks.append("".join(chunk_parts))
        i = j
    return java_chunks, "".join(html_parts)


def extract_jsp_streams(text: str) -> tuple[str, str, str]:
    """Split a JSP into (scriptlet_and_expr_java, inline_js, html_jstl)."""
    cleaned = JSP_COMMENT_RE.sub("", text)
    cleaned = JSP_DIRECTIVE_RE.sub("", cleaned)
    java_chunks, no_scriptlets = _scan_jsp_blocks(cleaned)
    parser = _ScriptSplitParser()
    parser.feed(no_scriptlets)
    parser.close()
    return "\n".join(java_chunks), "\n".join(parser.scripts), "".join(parser.non_scripts)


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


def longest_common_contiguous(a: list[str], b: list[str], seed: int = 5) -> int:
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
            if i > 0 and j > 0 and a[i - 1] == b[j - 1]:
                continue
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
        elif ext in (".jsp", ".jspf", ".tag", ".tagx"):
            scriptlets, inline_js, html_only = extract_jsp_streams(text)
            if scriptlets.strip():
                r, n = lex_tokens(scriptlets, "java")
                streams.append({"source": f"{p}#scriptlet", "channel": "java", "raw": r, "norm": n})
            if inline_js.strip():
                r, n = lex_tokens(inline_js, "js")
                streams.append({"source": f"{p}#script", "channel": "js", "raw": r, "norm": n})
            if html_only.strip():
                r, n = lex_tokens(html_only, "html")
                streams.append({"source": f"{p}#html", "channel": "html", "raw": r, "norm": n})
        elif ext == ".css":
            raw, norm = lex_tokens(text, "js")
            streams.append({"source": str(p), "channel": "css", "raw": raw, "norm": norm})
        elif ext == ".sql":
            raw, norm = lex_tokens(text, "sql")
            streams.append({"source": str(p), "channel": "sql", "raw": raw, "norm": norm})
    return streams


def audit_originality(
    new_files: list[Path],
    reference_files: list[Path],
    *,
    k_raw: int = 7,
    k_norm: int = 15,
    w: int = 4,
) -> dict:
    skipped_new = sorted(str(p) for p in new_files if p.suffix.lower() not in SUPPORTED_EXTENSIONS)
    skipped_ref = sorted(str(p) for p in reference_files if p.suffix.lower() not in SUPPORTED_EXTENSIONS)
    new_streams = collect_corpus_streams(new_files)
    ref_streams = collect_corpus_streams(reference_files)

    # Precompute reference fingerprints and per-channel corpus unions once
    ref_by_channel: dict[str, list[dict]] = {}
    union_raw_by_channel: dict[str, set[str]] = {}
    union_norm_by_channel: dict[str, set[str]] = {}
    for rs in ref_streams:
        ch = rs["channel"]
        r_raw_fp = winnow_fingerprints(rs["raw"], k=k_raw, w=w)
        r_norm_fp = winnow_fingerprints(rs["norm"], k=k_norm, w=w)
        rs_pre = {**rs, "raw_fp": r_raw_fp, "norm_fp": r_norm_fp}
        ref_by_channel.setdefault(ch, []).append(rs_pre)
        union_raw_by_channel.setdefault(ch, set()).update(r_raw_fp)
        union_norm_by_channel.setdefault(ch, set()).update(r_norm_fp)

    results: list[dict] = []
    rejected = 0
    review = 0
    not_compared = 0

    for ns in new_streams:
        ch = ns["channel"]
        n_tokens = len(ns["raw"])
        n_raw_fp = winnow_fingerprints(ns["raw"], k=k_raw, w=w)
        n_norm_fp = winnow_fingerprints(ns["norm"], k=k_norm, w=w)

        best_raw_pct = 0.0
        best_raw_ref: str | None = None
        best_norm_pct = 0.0
        best_norm_ref: str | None = None
        best_raw_contig = 0
        best_raw_contig_ref: str | None = None
        best_norm_contig = 0
        best_norm_contig_ref: str | None = None

        channel_refs = ref_by_channel.get(ch, ())
        for rs in channel_refs:
            raw_pct = (100.0 * len(n_raw_fp & rs["raw_fp"]) / len(n_raw_fp)) if n_raw_fp else 0.0
            norm_pct = (100.0 * len(n_norm_fp & rs["norm_fp"]) / len(n_norm_fp)) if n_norm_fp else 0.0
            raw_contig = longest_common_contiguous(ns["raw"], rs["raw"], seed=5)
            norm_contig = longest_common_contiguous(ns["norm"], rs["norm"], seed=10)
            if raw_pct > best_raw_pct:
                best_raw_pct = raw_pct
                best_raw_ref = rs["source"]
            if norm_pct > best_norm_pct:
                best_norm_pct = norm_pct
                best_norm_ref = rs["source"]
            if raw_contig > best_raw_contig:
                best_raw_contig = raw_contig
                best_raw_contig_ref = rs["source"]
            if norm_contig > best_norm_contig:
                best_norm_contig = norm_contig
                best_norm_contig_ref = rs["source"]

        # Corpus-union mosaic containment across all excised references in this channel
        u_raw = union_raw_by_channel.get(ch, set())
        u_norm = union_norm_by_channel.get(ch, set())
        mosaic_raw_pct = (100.0 * len(n_raw_fp & u_raw) / len(n_raw_fp)) if n_raw_fp else 0.0
        mosaic_norm_pct = (100.0 * len(n_norm_fp & u_norm) / len(n_norm_fp)) if n_norm_fp else 0.0

        peak = max(best_raw_pct, best_norm_pct, mosaic_raw_pct, mosaic_norm_pct)
        closest_ref = best_raw_ref if best_raw_pct >= best_norm_pct else best_norm_ref
        if closest_ref is None:
            closest_ref = best_raw_contig_ref or best_norm_contig_ref

        if not channel_refs:
            verdict = "NOT_COMPARED"
            not_compared += 1
        elif n_tokens < 40:
            verdict = "HUMAN_REVIEW"
            review += 1
        elif peak >= 30.0:
            verdict = "REJECT"
            rejected += 1
        elif peak > 15.0 or best_raw_contig >= 20 or best_norm_contig >= 45:
            verdict = "HUMAN_REVIEW"
            review += 1
        else:
            verdict = "PASS"

        results.append({
            "source": ns["source"],
            "channel": ch,
            "tokens": n_tokens,
            "rawContainmentPct": round(best_raw_pct, 2),
            "normContainmentPct": round(best_norm_pct, 2),
            "mosaicRawContainmentPct": round(mosaic_raw_pct, 2),
            "mosaicNormContainmentPct": round(mosaic_norm_pct, 2),
            "longestContiguousTokens": best_raw_contig,
            "longestContiguousNormTokens": best_norm_contig,
            "closestReference": closest_ref,
            "closestRawRef": best_raw_ref,
            "closestNormRef": best_norm_ref,
            "closestRawContigRef": best_raw_contig_ref,
            "closestNormContigRef": best_norm_contig_ref,
            "verdict": verdict,
        })

    return {
        "schemaVersion": 2,
        "checkedStreams": len(results),
        "referenceStreams": len(ref_streams),
        "rejected": rejected,
        "humanReview": review,
        "notCompared": not_compared,
        "skippedNewFiles": skipped_new,
        "skippedReferenceFiles": skipped_ref,
        "ok": len(results) > 0 and len(ref_streams) > 0 and rejected == 0 and not_compared == 0,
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
            if not it.exists():
                raise FileNotFoundError(f"Audit path does not exist: {it}")
            if it.is_dir():
                out.extend(p for p in it.rglob("*") if p.is_file() and p.suffix.lower() in SUPPORTED_EXTENSIONS)
            elif it.is_file():
                out.append(it)
        return out

    report = audit_originality(expand(args.new), expand(args.ref))
    if args.as_json:
        print(json.dumps(report, indent=2))
    else:
        print(
            f"audit_originality: streams={report['checkedStreams']}, "
            f"rejected={report['rejected']}, humanReview={report['humanReview']}, "
            f"notCompared={report['notCompared']}"
        )
        if report["skippedNewFiles"]:
            print(f"  SKIPPED_NEW: {len(report['skippedNewFiles'])} unsupported file(s): {report['skippedNewFiles'][:5]}")
        if report["skippedReferenceFiles"]:
            print(f"  SKIPPED_REF: {len(report['skippedReferenceFiles'])} unsupported file(s): {report['skippedReferenceFiles'][:5]}")
        for r in report["results"]:
            if r["verdict"] != "PASS":
                print(
                    f"  {r['verdict']}: {r['source']} (raw={r['rawContainmentPct']}%, "
                    f"norm={r['normContainmentPct']}%, mosaicRaw={r['mosaicRawContainmentPct']}%, "
                    f"contig={r['longestContiguousTokens']}, normContig={r['longestContiguousNormTokens']}, "
                    f"ref={r['closestReference']})"
                )
    return 0 if report["ok"] else 1


if __name__ == "__main__":
    sys.exit(main())
