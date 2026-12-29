#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""
check-encoder-null-safety.py

CI guard against the silent-failure classes introduced by the OWASP encoder
migration (PR #1787):

  Class A — missing taglib directive:
    A JSP that uses <e:forXxx> without declaring the OWASP encoder taglib
    compiles clean, and Jasper writes the tag out as literal template text
    instead of the encoded value. PR #1821 mass-fixed 311 such files.

  Class B — null-to-"null" rendering:
    Encode.forHtmlContent(null) returns the literal 4-character string
    "null". Any <e:forXxx value='<%= nullableExpr %>'/> renders "null" where
    the original <c:out> rendered empty.

  Class D — OWASP encoder JSP taglib declared:
    CARLOS no longer ships org.owasp.encoder:encoder-jakarta-jsp (#5477), so
    a JSP that declares its taglib (owasp.encoder.jakarta[.advanced], or the
    legacy OWASP_Java_Encoder_Project URI) fails JSP translation at runtime.

Fails the build if any non-commented JSP-family content (.jsp, .jspf, .jspx,
.tag, .tagf, .tagx) contains:
  1. <e:forXxx> tag in a file without the owasp.encoder.jakarta taglib
     directive.
  2. Any <e:forXxx> tag, or any e:forXxx(...) call anywhere inside an EL
     expression (${...} or #{...}), including one nested as the argument of
     another function such as ${carlos:forJavaScript(e:forUriComponent(x))}.
     Use the CARLOS null-safe wrappers (<carlos:encode>, ${carlos:forXxx}).
  3. Any <%= Encode.forXxx(...) %> scriptlet — use SafeEncode.forXxx.
  4. forHtmlContent inside an HTML attribute value (Class C).
  5. A declaration of the OWASP encoder JSP taglib (Class D). The allowlist
     cannot exempt this: the library is not in the WAR, so the page would
     fail to translate whatever the allowlist says.

JSP comments and XML comments in JSP documents are stripped before scanning.
Standard JSP HTML comments can still contain evaluated expressions.
Intentional runtime exceptions live in
scripts/lint/encode-null-safety-allowlist.txt (one glob per line).

Exit code: 0 if clean, 1 if any violation.
"""
from __future__ import annotations

import fnmatch
import re
import sys
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parent.parent.parent
ALLOWLIST_FILE = REPO_ROOT / "scripts" / "lint" / "encode-null-safety-allowlist.txt"
JS_EVENT_ATTR_ALLOWLIST_FILE = REPO_ROOT / "scripts" / "lint" / "encode-js-event-attr-allowlist.txt"
FORM_PROPERTY_ALLOWLIST_FILE = REPO_ROOT / "scripts" / "lint" / "encode-form-property-allowlist.txt"
JSP_ROOT = REPO_ROOT / "src" / "main" / "webapp"

# JSP-family sources Jasper translates. .jspx and .tag/.tagf/.tagx accept the same
# taglib directives, EL and encoder calls as .jsp/.jspf.
JSP_SUFFIXES = (".jsp", ".jspf", ".jspx", ".tag", ".tagf", ".tagx")

JSP_COMMENT_RE = re.compile(r"<%--.*?--%>", re.DOTALL)
XML_CDATA_OR_COMMENT_RE = re.compile(r"(?P<cdata><!\[CDATA\[.*?\]\]>)|<!--.*?-->", re.DOTALL)
XML_JSP_SUFFIXES = (".jspx", ".tagx")
TAG_RE = re.compile(r"<e:for[A-Za-z]+(?:\s|/>)")
# Immediate and deferred expression starts. The scanner checks backslash parity.
EL_START_RE = re.compile(r"[$#]\{")
# An OWASP e:forXxx( function call. The word boundary keeps another prefix that
# merely ends in "e" (node:forX, some_e:forX) from matching, while an operator
# or bracket in front of it (a-e:forX, (e:forX) still counts. Applied only to
# EL expression bodies, so a call nested as an argument of another function is
# caught as well as one leading the expression (#5477: the earlier pattern,
# \$\{\s*e:for..., let ${carlos:forJavaScript(e:forUriComponent(x))} through).
EL_E_CALL_RE = re.compile(r"\be:for[A-Za-z]+\s*\(")
ENCODE_SCRIPTLET_RE = re.compile(r"<%=\s*Encode\.for[A-Za-z]+\s*\(")
# Class C — context misuse: forHtmlContent inside an HTML attribute value.
# `forHtmlContent` does NOT escape `"` or `'`, so a value containing a quote
# breaks the markup. Several sites were fixed by hand in
# `billingONCorrection.jsp`; this regex catches the pattern so it can't
# recur on a future JSP migration.
#
# The earlier shape only matched when the EL expression was the FIRST thing
# inside the attribute value (e.g. `value="${carlos:forHtmlContent(x)}"`).
# Real-world misuse like `value="prefix-${carlos:forHtmlContent(x)}"` or
# `class="foo ${carlos:forHtmlContent(x)}"` would silently pass — the very
# recurrence vector the rule exists to prevent. The current shape matches
# `carlos:forHtmlContent(` anywhere inside an attribute value, by treating
# anything between the opening quote and the EL marker as opaque content.
HTML_ATTR_CONTENT_MISUSE_RE = re.compile(
    r"""=\s*(["'])(?:(?!\1).)*?\$\{\s*carlos:forHtmlContent\s*\(""",
    re.DOTALL,
)
HTML_ATTR_CARLOS_TAG_RE = re.compile(
    r"""=\s*(["'])(?:(?!(?:\1|>)).)*?<carlos:encode\b(?P<tag>.*?)/>""",
    re.DOTALL,
)
CARLOS_TAG_CONTEXT_RE = re.compile(r"""context\s*=\s*(["'])(?P<context>[^"']+)\1""")
TAGLIB_DECL_RE = re.compile(
    r"""<%@\s*taglib\s+[^%>]*uri\s*=\s*["']owasp\.encoder\.jakarta""",
    re.IGNORECASE,
)
# Class D — any taglib declaration whose URI names the OWASP encoder JSP
# library: the Jakarta editions (owasp.encoder.jakarta and
# owasp.encoder.jakarta.advanced) and the legacy javax-era URI. Covers the
# standard directive, the XML-syntax directive and a jspx/tagx xmlns binding
# (optionally urn:jsptld:-prefixed).
TAGLIB_DIRECTIVE_RE = re.compile(
    r"""<%@\s*taglib\b(?P<attrs>.*?)%>|<jsp:directive\.taglib\b(?P<xattrs>.*?)>""",
    re.DOTALL | re.IGNORECASE,
)
URI_ATTR_RE = re.compile(r"""\buri\s*=\s*(["'])(?P<uri>.*?)\1""", re.DOTALL | re.IGNORECASE)
XMLNS_RE = re.compile(r"""\bxmlns:[\w.-]+\s*=\s*(["'])(?P<uri>.*?)\1""", re.DOTALL)
OWASP_TAGLIB_URI_RE = re.compile(
    r"""owasp\.encoder\.jakarta|OWASP_Java_Encoder_Project""", re.IGNORECASE
)
# Class E — forJavaScript used inside a quoted HTML event attribute
# (on*="..." or on*='...'). OWASP's forJavaScript hex-escapes quotes and '&', so
# its output is not an injection in this position; the rule exists so every
# event-handler value uses the one encoder named for that context,
# forJavaScriptAttribute (EL/SafeEncode) or context="javaScriptAttribute", and a
# reviewer never has to re-derive why another JavaScript encoder is also safe there.
#
# The attribute-body alternatives below are mutually exclusive (a scriptlet ends at
# its FIRST %>, a <carlos:encode/> tag at its first >, and the plain-character
# branch never starts with '<' when one of those could), so an unterminated
# attribute is rejected in linear time instead of backtracking exponentially.
HTML_EVENT_ATTR_NAMES = (
    r"on(?:abort|afterprint|animationend|animationiteration|animationstart|auxclick|"
    r"beforeprint|beforeunload|blur|canplay|canplaythrough|change|click|close|"
    r"contextmenu|copy|cuechange|cut|dblclick|drag|dragend|dragenter|dragleave|"
    r"dragover|dragstart|drop|durationchange|emptied|ended|error|focus|focusin|"
    r"focusout|formdata|hashchange|input|invalid|keydown|keypress|keyup|load|"
    r"loadeddata|loadedmetadata|loadstart|message|mousedown|mouseenter|mouseleave|"
    r"mousemove|mouseout|mouseover|mouseup|mousewheel|offline|online|pagehide|"
    r"pageshow|paste|pause|play|playing|pointercancel|pointerdown|pointerenter|"
    r"pointerleave|pointermove|pointerout|pointerover|pointerup|popstate|progress|"
    r"ratechange|reset|resize|scroll|search|seeked|seeking|select|show|stalled|"
    r"storage|submit|suspend|timeupdate|toggle|touchcancel|touchend|touchmove|"
    r"touchstart|transitionend|unload|volumechange|waiting|wheel)"
)
EVENT_ATTR_DOUBLE_QUOTED_RE = re.compile(
    rf"""\b{HTML_EVENT_ATTR_NAMES}\s*=\s*"((?:<%(?:[^%]|%(?!>))*%>|<carlos:encode\b[^>]*/>|[^"<]|<(?!%|carlos:encode\b))*)" """,
    re.IGNORECASE | re.DOTALL | re.VERBOSE,
)
EVENT_ATTR_SINGLE_QUOTED_RE = re.compile(
    rf"""\b{HTML_EVENT_ATTR_NAMES}\s*=\s*'((?:<%(?:[^%]|%(?!>))*%>|<carlos:encode\b[^>]*/>|[^'<]|<(?!%|carlos:encode\b))*)' """,
    re.IGNORECASE | re.DOTALL | re.VERBOSE,
)
JS_IN_EVENT_ATTR_RE = re.compile(
    r"""carlos:forJavaScript\s*\(|SafeEncode\.forJavaScript\s*\(|<carlos:encode\b[^>]*\bcontext\s*=\s*["']javaScript["']"""
)
# Class F — raw <%= props.getProperty(...) %> output in clinical form JSPs
# (src/main/webapp/WEB-INF/jsp/form/). Use FormPropertyEncoder.propHtml /
# propAttr / propJs / propJsAttr / propChecked (or SafeEncode / <carlos:encode>).
ENCODE_PROP_VALUE_RE = re.compile(
    r"""<carlos:encode\b[^>]*\bvalue\s*=\s*["']\s*<%=\s*props\.getProperty\b"""
)
RAW_FORM_PROPERTY_RE = re.compile(r"""<%=\s*props\.getProperty\s*\(""")
# Two raw outputs print no text of the record, so Class F leaves them alone:
#  - a condition that chooses between two string literals ("selected" or "");
CONSTANT_CHOICE_RE = re.compile(
    r"""<%=\s*props\.getProperty\s*\((?:(?!%>).)*?\?\s*"(?:[^"\\]|\\.)*"\s*:\s*"(?:[^"\\]|\\.)*"\s*%>""", re.DOTALL)
#  - the state of a tick, bare in the tag of its box: FrmRecordHelp loads a tinyint column as the
#    text checked='checked' or as nothing, which works only without encoding. The outputs of a tag
#    that was not closed, and so takes in the next one, are reported.
JSP_ELEMENT_RE = re.compile(r"<%.*?%>", re.DOTALL)
# As in HTML, a quote opens a value only behind an equals sign.
INPUT_TAG_RE = re.compile(
    r"""<(input\b(?:=(?:\s*"[^"]*"|\s*'[^']*'|(?!\s*["']))|[^>=])*)>""", re.IGNORECASE)
TICK_BOX_RE = re.compile(r"""\btype\s*=\s*["']?(?:checkbox|radio)\b""", re.IGNORECASE)
QUOTED_VALUE_RE = re.compile(r"""=\s*(?:"[^"]*"|'[^']*')""")


def load_allowlist(path: Path = ALLOWLIST_FILE) -> list[str]:
    patterns: list[str] = []
    if path.exists():
        for raw in path.read_text().splitlines():
            # strip comments and whitespace
            trimmed = raw.split("#", 1)[0].strip()
            if trimmed:
                patterns.append(trimmed)
    return patterns


def is_allowlisted(rel: str, patterns: list[str]) -> bool:
    return any(fnmatch.fnmatch(rel, p) for p in patterns)


def el_expression_code(text: str):
    """Yield the expression code outside EL string literals.

    Scans to the brace that closes each expression, so a ``}`` inside an EL
    string literal or a nested map/set literal does not end it early.
    """
    pos = 0
    length = len(text)
    while True:
        start = EL_START_RE.search(text, pos)
        if start is None:
            return
        preceding = start.start()
        while preceding > 0 and text[preceding - 1] == "\\":
            preceding -= 1
        if (start.start() - preceding) % 2:
            pos = start.end()
            continue

        i = start.end()
        code_start = i
        code = []
        depth = 1
        quote = None
        while i < length:
            ch = text[i]
            if quote is not None:
                if ch == "\\":
                    i += 2
                    continue
                if ch == quote:
                    quote = None
                    code_start = i + 1
            elif ch in "'\"":
                code.append(text[code_start:i])
                quote = ch
            elif ch == "{":
                depth += 1
            elif ch == "}":
                depth -= 1
                if depth == 0:
                    break
            i += 1
        if quote is None:
            code.append(text[code_start:i])
        yield " ".join(code)
        pos = i + 1


def count_el_e_calls(text: str) -> int:
    """Count e:forXxx( calls anywhere inside EL expressions, nested or not."""
    return sum(len(EL_E_CALL_RE.findall(code)) for code in el_expression_code(text))


def owasp_taglib_declarations(text: str) -> list[str]:
    """Return the URIs of every OWASP encoder taglib declaration in ``text``."""
    uris: list[str] = []
    for directive in TAGLIB_DIRECTIVE_RE.finditer(text):
        attrs = directive.group("attrs")
        if attrs is None:
            attrs = directive.group("xattrs")
        for uri in URI_ATTR_RE.finditer(attrs):
            if OWASP_TAGLIB_URI_RE.search(uri.group("uri")):
                uris.append(uri.group("uri"))
    for binding in XMLNS_RE.finditer(text):
        if OWASP_TAGLIB_URI_RE.search(binding.group("uri")):
            uris.append(binding.group("uri"))
    return uris


def count_html_context_tag_attr_misuse(text: str) -> int:
    hits = 0
    for match in HTML_ATTR_CARLOS_TAG_RE.finditer(text):
        context = CARLOS_TAG_CONTEXT_RE.search(match.group("tag"))
        if context is None or context.group("context").lower() == "html":
            hits += 1
    return hits


def strip_script_blocks(text: str) -> str:
    """Remove <script ...>...</script> bodies in linear time without regex backtracking."""
    lower = text.lower()
    out: list[str] = []
    pos = 0
    length = len(text)
    while pos < length:
        start = lower.find("<script", pos)
        if start < 0:
            out.append(text[pos:])
            break
        after_name = start + 7
        if after_name < length and (lower[after_name].isalnum() or lower[after_name] in "_-"):
            out.append(text[pos:after_name])
            pos = after_name
            continue
        out.append(text[pos:start])
        # Scan past opening <script ...> tag (skipping <%...%> scriptlets)
        tag_end = after_name
        while tag_end < length:
            if text[tag_end:tag_end + 2] == "<%":
                jsp_end = text.find("%>", tag_end + 2)
                if jsp_end < 0:
                    return "".join(out)
                tag_end = jsp_end + 2
                continue
            if text[tag_end] == ">":
                tag_end += 1
                break
            tag_end += 1
        # Scan to matching </script ...> end tag
        close = lower.find("</script", tag_end)
        if close < 0:
            break
        close_end = lower.find(">", close + 8)
        if close_end < 0:
            break
        pos = close_end + 1
    return "".join(out)


def count_js_in_event_attr_misuse(text: str) -> int:
    # Strip <script> bodies in linear time so JS assignments are not scanned as HTML attributes.
    html_only = strip_script_blocks(text)
    hits = 0
    for match in EVENT_ATTR_DOUBLE_QUOTED_RE.finditer(html_only):
        hits += len(JS_IN_EVENT_ATTR_RE.findall(match.group(1)))
    for match in EVENT_ATTR_SINGLE_QUOTED_RE.finditer(html_only):
        hits += len(JS_IN_EVENT_ATTR_RE.findall(match.group(1)))
    return hits


def count_raw_form_property_outputs(rel: str, text: str) -> int:
    if not rel.startswith("src/main/webapp/WEB-INF/jsp/form/"):
        return 0
    cleaned = ENCODE_PROP_VALUE_RE.sub("<carlos:encode value=", text)
    cleaned = CONSTANT_CHOICE_RE.sub("", cleaned)
    hits = len(RAW_FORM_PROPERTY_RE.findall(cleaned))
    # One control character stands for each raw output; the quotes and angle brackets of all other JSP code go.
    marked = JSP_ELEMENT_RE.sub(lambda match: "\x01" if RAW_FORM_PROPERTY_RE.match(match.group()) else "", cleaned)
    for tag in INPUT_TAG_RE.findall(marked):
        if "<" not in tag and TICK_BOX_RE.search(tag):
            hits -= QUOTED_VALUE_RE.sub("", tag).count("\x01")
    return hits


def main() -> int:
    allowlist = load_allowlist(ALLOWLIST_FILE)
    js_event_allowlist = load_allowlist(JS_EVENT_ATTR_ALLOWLIST_FILE)
    form_prop_allowlist = load_allowlist(FORM_PROPERTY_ALLOWLIST_FILE)
    violations = 0
    classA_files = 0
    classB_tag_sites = 0
    classB_el_sites = 0
    classB_scriptlet_sites = 0
    classC_attr_sites = 0
    classD_files = 0
    classE_event_sites = 0
    classF_form_prop_sites = 0

    for path in sorted(JSP_ROOT.rglob("*")):
        if not path.is_file():
            continue
        if path.suffix not in JSP_SUFFIXES:
            continue
        rel = str(path.relative_to(REPO_ROOT))
        try:
            raw = path.read_text(encoding="utf-8", errors="surrogateescape")
        except OSError as exc:
            # An unreadable source must not pass silently as "clean".
            print(f"ERROR [unreadable]: {rel}: {exc}")
            violations += 1
            continue

        # Jasper evaluates EL in CDATA, including text that looks like an XML comment.
        if path.suffix in XML_JSP_SUFFIXES:
            text = XML_CDATA_OR_COMMENT_RE.sub(lambda match: match["cdata"] or " ", raw)
        else:
            text = JSP_COMMENT_RE.sub("", raw)

        # Class D: the OWASP encoder JSP taglib is declared. Checked before
        # the allowlist: the library is not shipped (#5477), so no exception
        # can make such a page translate.
        owasp_uris = owasp_taglib_declarations(text)
        if owasp_uris:
            print(f"ERROR [Class D — OWASP encoder taglib declared]: {rel}")
            print(f"       Declares {', '.join(sorted(set(owasp_uris)))}.")
            print(
                "       org.owasp.encoder:encoder-jakarta-jsp is not in the WAR (#5477):"
                " remove the directive and use <carlos:encode> / ${carlos:forXxx(...)}"
                " with <%@ taglib uri=\"carlos\" prefix=\"carlos\" %>."
            )
            classD_files += 1
            violations += 1

        if is_allowlisted(rel, allowlist):
            continue

        # Class A: tag used without matching taglib declaration.
        if TAG_RE.search(text):
            if not TAGLIB_DECL_RE.search(text):
                print(f"ERROR [Class A — missing taglib]: {rel}")
                print(
                    "       Uses <e:forXxx> without declaring the OWASP encoder taglib;"
                    " Jasper writes a tag with an undeclared prefix out as literal text."
                )
                print(
                    "       Migrate the tag to <carlos:encode value=\"...\" context=\"...\"/>"
                    " (the OWASP encoder taglib is no longer shipped, #5477)."
                )
                classA_files += 1
                violations += 1

        # Class B: tag leftover (use <carlos:encode>).
        tag_hits = len(TAG_RE.findall(text))
        if tag_hits:
            print(f"ERROR [Class B — <e:forXxx> tag]: {rel} ({tag_hits} site(s))")
            print("       Use <carlos:encode value=\"...\" context=\"...\"/>.")
            classB_tag_sites += tag_hits
            violations += 1

        # Class B: EL function leftover (use ${carlos:forXxx}).
        el_hits = count_el_e_calls(text)
        if el_hits:
            print(f"ERROR [Class B — ${{e:forXxx}} EL function]: {rel} ({el_hits} site(s))")
            print("       Use ${carlos:forXxx(...)}, including where e:forXxx(...) is nested"
                  " inside another function call.")
            classB_el_sites += el_hits
            violations += 1

        # Class B: Encode.forXxx scriptlet leftover (use SafeEncode.forXxx).
        scriptlet_hits = len(ENCODE_SCRIPTLET_RE.findall(text))
        if scriptlet_hits:
            print(
                f"ERROR [Class B — Encode.forXxx scriptlet]: {rel} ({scriptlet_hits} site(s))"
            )
            print("       Use SafeEncode.forXxx(...).")
            classB_scriptlet_sites += scriptlet_hits
            violations += 1

        # Class C: forHtmlContent used inside an HTML attribute value. The
        # `forHtmlContent` encoder does NOT escape quotes; a value containing
        # `"` or `'` breaks the markup. Use forHtmlAttribute for value="..."
        # contexts.
        attr_hits = len(HTML_ATTR_CONTENT_MISUSE_RE.findall(text))
        attr_hits += count_html_context_tag_attr_misuse(text)
        if attr_hits:
            print(
                f"ERROR [Class C — forHtmlContent in attribute context]: {rel} ({attr_hits} site(s))"
            )
            print("       Replace with ${carlos:forHtmlAttribute(...)} for value=\"...\" contexts.")
            classC_attr_sites += attr_hits
            violations += 1

        # Class E: forJavaScript inside double-quoted HTML event attributes.
        if not is_allowlisted(rel, js_event_allowlist):
            event_hits = count_js_in_event_attr_misuse(text)
            if event_hits:
                print(
                    f"ERROR [Class E — forJavaScript in HTML event attribute]: {rel} ({event_hits} site(s))"
                )
                print(
                    "       Replace with ${carlos:forJavaScriptAttribute(...)}, SafeEncode.forJavaScriptAttribute(...),"
                    " or <carlos:encode context=\"javaScriptAttribute\"/> inside double-quoted on*=\"...\" attributes."
                )
                classE_event_sites += event_hits
                violations += 1

        # Class F: raw <%= props.getProperty(...) %> output in clinical form JSPs.
        if not is_allowlisted(rel, form_prop_allowlist):
            form_prop_hits = count_raw_form_property_outputs(rel, text)
            if form_prop_hits:
                print(
                    f"ERROR [Class F — raw clinical form props.getProperty output]: {rel} ({form_prop_hits} site(s))"
                )
                print(
                    "       Use FormPropertyEncoder.propHtml / propAttr / propJs / propJsAttr / propChecked"
                    " (or SafeEncode / <carlos:encode>)."
                )
                classF_form_prop_sites += form_prop_hits
                violations += 1

    print()
    print("========================================")
    print("Encoder null-safety lint summary")
    print("========================================")
    print(f"Class A (missing taglib)                   : {classA_files} file(s)")
    print(f"Class B (<e:forXxx> tag leftover)          : {classB_tag_sites} site(s)")
    print(f"Class B (${{e:forXxx}} EL leftover)          : {classB_el_sites} site(s)")
    print(f"Class B (Encode.forXxx scriptlet leftover) : {classB_scriptlet_sites} site(s)")
    print(f"Class C (forHtmlContent in attr context)   : {classC_attr_sites} site(s)")
    print(f"Class D (OWASP encoder taglib declared)    : {classD_files} file(s)")
    print(f"Class E (forJavaScript in event attr)      : {classE_event_sites} site(s)")
    print(f"Class F (raw form props.getProperty)       : {classF_form_prop_sites} site(s)")
    print(f"Total violating files                      : {violations}")
    if violations == 0:
        print("Result: PASS")
        return 0
    else:
        print("Result: FAIL — see errors above.")
        print()
        print("If a Class A-C violation is intentional, add the file path (or a glob")
        print("pattern) to scripts/lint/encode-null-safety-allowlist.txt. Class D")
        print("cannot be allowlisted.")
        return 1


if __name__ == "__main__":
    sys.exit(main())
