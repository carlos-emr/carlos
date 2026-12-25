#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-2.0-or-later
# Copyright (c) 2026. Magenta Health. All Rights Reserved.
#
# This software is published under the GPL GNU General Public License.
# This program is free software; you can redistribute it and/or
# modify it under the terms of the GNU General Public License
# as published by the Free Software Foundation; either version 2
# of the License, or (at your option) any later version.
#
# This program is distributed in the hope that it will be useful,
# but WITHOUT ANY WARRANTY; without even the implied warranty of
# MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
# GNU General Public License for more details.
#
# You should have received a copy of the GNU General Public License
# along with this program; if not, write to the Free Software
# Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
#
# This software was written for
# Magenta Health
# Toronto, Ontario, Canada
#
# Modifications by CARLOS Contributors, 2026.

"""
OWASP Encoding Validator Hook for Claude Code

This hook validates that JSP and Java files use proper OWASP encoding
to prevent XSS vulnerabilities.

Exit codes:
- 0: Safe patterns detected or non-applicable file
- 2: Unsafe patterns detected (blocks the operation with feedback)
"""

import json
import re
import sys
from collections import Counter

EL_RE = re.compile(r"\$\{([^}]+)\}")
# The retired OWASP encoder JSP taglib (#5477): its URIs, and its tag and EL function forms.
OWASP_TAGLIB_RE = re.compile(
    r"(?i:owasp\.encoder\.jakarta|OWASP_Java_Encoder_Project)|<e:for\w+|\be:for\w+\s*\(")
QUOTED_ATTRIBUTE = r"""(?:"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*')"""
CARLOS_ENCODE_TAG_RE = re.compile(
    rf"""<carlos:encode(?=[\s/>])(?P<attrs>(?:[^<>"']|{QUOTED_ATTRIBUTE})*)>""",
    re.DOTALL,
)
ATTRIBUTE_RE = re.compile(rf"(?:^|\s)(?P<name>[\w:-]+)\s*=\s*(?P<value>{QUOTED_ATTRIBUTE})", re.DOTALL)


def blank_jsp_comments(content: str, fragment: bool = True) -> str:
    """Blank JSP comments, which Jasper discards, keeping offsets and line breaks.

    HTML comments are kept: Jasper still evaluates EL inside them. Text after an unclosed
    ``<%--`` is blanked. With ``fragment`` (the edited text alone, when the file it
    changes cannot be read), the text may also start inside a comment, so text up to a
    ``--%>`` that no ``<%`` precedes is blanked too; a scriptlet ending ``--%>``
    (``<% i--%>``) is preceded by its own ``<%``, so it is not mistaken for one.
    scripts/lint/check-encoder-null-safety.py checks whole pages in CI.
    """
    chars = list(content)

    def blank(start: int, end: int) -> None:
        for i in range(start, end):
            if chars[i] != "\n":
                chars[i] = " "

    position = 0
    close = content.find("--%>")
    opener = content.find("<%")
    if fragment and close != -1 and (opener == -1 or close < opener):
        blank(0, close + 4)
        position = close + 4
    while (start := content.find("<%--", position)) != -1:
        end = content.find("--%>", start + 4)
        if end == -1:
            blank(start, len(content))
            break
        blank(start, end + 4)
        position = end + 4
    return "".join(chars)


def encoded_value_expressions(content: str) -> set[int]:
    """Locate expressions in the value attribute of a CARLOS encoder tag."""
    starts = set()
    for tag in CARLOS_ENCODE_TAG_RE.finditer(content):
        for attribute in ATTRIBUTE_RE.finditer(tag.group("attrs")):
            if attribute.group("name") == "value":
                start = tag.start("attrs") + attribute.start("value") + 1
                end = tag.start("attrs") + attribute.end("value") - 1
                starts.update(match.start() for match in EL_RE.finditer(content, start, end))
    return starts


def get_file_content_from_input(tool_input: dict) -> tuple[str, str]:
    """Extract file path and content from tool input."""
    file_path = tool_input.get("file_path", "")

    # For Write tool, content is in 'content' field
    # For Edit tool, new content is in 'new_string' field
    content = tool_input.get("content", "") or tool_input.get("new_string", "")

    return file_path, content


def find_jsp_issues(code: str) -> list[tuple[str, int, int]]:
    """
    Check JSP code, with its JSP comments already blanked, for unsafe EL expressions
    without OWASP encoding. Returns (message, start, end) for each issue found.

    Unsafe patterns:
    - ${param.xxx} - raw parameter access
    - ${requestScope.xxx} - raw request scope access
    - ${sessionScope.xxx} - raw session scope access
    - ${xxx} without Encode wrapper - any unencoded EL expression

    Safe patterns:
    - ${carlos:forHtml(...)}, ${carlos:forJavaScript(...)}, ... (null-safe CARLOS EL functions)
    - <carlos:encode value="${...}" context="..."/>
    - <c:out value="${...}"/>
    - ${fn:escapeXml(...)}

    Blocked: the OWASP encoder JSP taglib (owasp.encoder.jakarta[.advanced]) and its
    <e:forXxx> / ${e:forXxx(...)} forms. CARLOS no longer ships that library (#5477),
    so such a page fails to translate.

    JSP comments are not checked: Jasper discards them, so a comment that names the
    retired taglib or an EL expression is documentation, not code. Callers blank them
    with blank_jsp_comments() first.
    """
    content = code
    issues = []

    # One issue per occurrence, so an edit that adds another is told apart from the ones
    # the page already had (jsp_edit_issues).
    for match in OWASP_TAGLIB_RE.finditer(content):
        issues.append((
            f"CRITICAL: OWASP encoder JSP taglib or e:forXxx call: {match.group(0)}\n"
            "  CARLOS no longer ships that taglib (#5477); the page will not translate.\n"
            "  Use <%@ taglib uri=\"carlos\" prefix=\"carlos\" %> with <carlos:encode> or ${carlos:forXxx(...)}.",
            match.start(), match.end()))

    encoded_starts = encoded_value_expressions(content)

    # Safe wrappers that indicate proper encoding
    safe_wrappers = [
        r'Encode\.for\w+\s*\(',  # Encode.forHtml(), SafeEncode.forHtml(), etc.
        r'\bcarlos:for\w+\s*\(',  # Null-safe CARLOS EL functions: ${carlos:forHtml()}, etc.
        r'fn:escapeXml\s*\(',    # JSTL escapeXml function
    ]

    for match in EL_RE.finditer(content):
        if match.start() in encoded_starts:
            continue
        el_expr = match.group(0)
        el_content = match.group(1)

        # Skip if this is inside a safe wrapper
        is_safe = False

        # Check if expression uses safe encoding functions
        for safe_pattern in safe_wrappers:
            if re.search(safe_pattern, el_content):
                is_safe = True
                break

        if is_safe:
            continue

        # Check if this expression is inside a <c:out> tag.
        # Look backwards from the match to find if we're in a safe tag context
        start_pos = max(0, match.start() - 200)
        context_before = content[start_pos:match.start()]
        context_after = content[match.end():match.end() + 50]

        # Robust check: if <c:out is found before and a proper closing (/> or </c:out>) appears after
        has_cout_open_before = '<c:out' in context_before
        has_self_closing_after = bool(re.match(r'^["\']?\s*/>', context_after))
        has_cout_close_after = bool(re.search(r'</\s*c:out\s*>', context_after))
        if has_cout_open_before and (has_self_closing_after or has_cout_close_after):
            is_safe = True

        if is_safe:
            continue

        # Check for high-risk expressions (user input)
        high_risk_patterns = [
            r'param\.',           # Request parameters
            r'requestScope\.',    # Request scope
            r'sessionScope\.',    # Session scope
            r'cookie\.',          # Cookies
            r'header\.',          # Headers
            r'initParam\.',       # Init parameters
        ]

        is_high_risk = any(re.search(p, el_content) for p in high_risk_patterns)

        if is_high_risk:
            issues.append((
                f"CRITICAL: Unencoded user input in EL expression: {el_expr}\n"
                f"  This can lead to XSS vulnerabilities.\n"
                f"  Use: ${{carlos:forHtml({el_content})}} or <carlos:encode value=\"{el_expr}\"/>",
                match.start(), match.end()))
        else:
            # For other expressions, warn but be less strict
            # Check if it looks like it might contain user data
            if re.search(r'[Nn]ame|[Vv]alue|[Ii]nput|[Dd]ata|[Tt]ext|[Mm]essage|[Cc]omment', el_content):
                issues.append((
                    f"WARNING: Potentially unsafe EL expression: {el_expr}\n"
                    f"  If this contains user input, use OWASP encoding.\n"
                    f"  Suggested: ${{carlos:forHtml({el_content})}} or <carlos:encode value=\"{el_expr}\"/>",
                    match.start(), match.end()))

    return issues


def check_jsp_unsafe_patterns(content: str) -> list[str]:
    """Check JSP text on its own (a whole page, or edited text whose page is unknown)."""
    return [message for message, _, _ in find_jsp_issues(blank_jsp_comments(content))]


def jsp_edit_issues(file_path: str, tool_input: dict) -> list[str] | None:
    """
    Judge an Edit in the page it changes, or return None when that page is unavailable.

    The edited text alone cannot show whether it lies inside a JSP comment: both
    delimiters may sit outside it. So the edit is applied to the current file, JSP
    comments are blanked across the result, and an issue is reported when it overlaps
    the replaced text or is new to the page; the latter catches an edit that removes a
    <%-- and so exposes code the comment hid. Issues the page already had elsewhere are
    left to scripts/lint/check-encoder-null-safety.py.
    """
    old_string = tool_input.get("old_string") or ""
    new_string = tool_input.get("new_string") or ""
    if not old_string:
        return None
    try:
        with open(file_path, encoding="utf-8", errors="surrogateescape") as page:
            original = page.read()
    except OSError:
        return None
    if old_string not in original:
        return None

    pieces, spans, position, length = [], [], 0, 0
    while (index := original.find(old_string, position)) != -1:
        pieces.extend((original[position:index], new_string))
        length += index - position
        spans.append((length, length + len(new_string)))
        length += len(new_string)
        position = index + len(old_string)
        if not tool_input.get("replace_all"):
            break
    pieces.append(original[position:])
    updated = "".join(pieces)

    before = Counter(message for message, _, _ in find_jsp_issues(blank_jsp_comments(original, fragment=False)))
    reported = []
    for message, start, end in find_jsp_issues(blank_jsp_comments(updated, fragment=False)):
        if any(start < span_end and end > span_start for span_start, span_end in spans):
            reported.append(message)
        elif before[message] > 0:
            before[message] -= 1
        else:
            reported.append(message)
    return reported


def check_java_unsafe_patterns(content: str) -> list[str]:
    """
    Check Java content for unsafe output patterns without OWASP encoding.

    Unsafe patterns:
    - response.getWriter().write(userInput)
    - out.println(userInput) without encoding
    - PrintWriter writing raw strings with user data

    Safe patterns:
    - Encode.forHtml(userInput)
    - Encode.forJavaScript(userInput)
    - response.getWriter().write(Encode.forHtml(...))
    """
    issues = []

    # Pattern for direct output to response without encoding
    # Look for response.getWriter().write/print patterns
    output_patterns = [
        (r'response\s*\.\s*getWriter\s*\(\s*\)\s*\.\s*(?:write|print|println)\s*\(\s*(?!Encode\.)',
         "response.getWriter().write() without OWASP encoding"),
        (r'out\s*\.\s*(?:write|print|println)\s*\(\s*(?!Encode\.)',
         "out.print() without OWASP encoding"),
        # PrintWriter/Writer pattern - matches generic usage but will be filtered
        # to exclude known-safe patterns like System.out, System.err, logger, file I/O
        (r'\b\w+\s*\.\s*(?:write|print|println)\s*\(\s*(?!Encode\.|")',
         "PrintWriter/Writer output without OWASP encoding"),
    ]

    for pattern, description in output_patterns:
        # Use a single regex that both detects the pattern and captures the argument
        combined_pattern = pattern + r'([^)]+)\)'
        for match in re.finditer(combined_pattern, content):
            # Extract the full matched text to check for exclusions
            full_match = match.group(0)

            # Skip known-safe non-HTTP patterns
            # System I/O, logging, and file I/O don't pose XSS risks
            safe_patterns = [
                'System.out',      # Console output
                'System.err',      # Error output
                'logger.',         # Logger instances
                'log.',            # Log instances
                'LOG.',            # Uppercase log constants
                'fileWriter.',     # File I/O
                'bufferedWriter.', # Buffered file I/O
                'writer.',         # Generic file writers (lowercase convention)
                'Writer.',         # File writer classes
            ]
            if any(safe in full_match for safe in safe_patterns):
                continue

            # Extract the argument being written/printed
            output_content = match.group(1) if match.lastindex else ""
            stripped_output = output_content.strip()

            # Skip if it's a pure literal string with no concatenation
            if (
                stripped_output.startswith('"')
                and stripped_output.endswith('"')
                and '+' not in stripped_output
            ):
                continue

            issues.append(
                f"WARNING: {description}\n"
                f"  If outputting user data, wrap with Encode.forHtml() or appropriate encoder.\n"
                f"  Example: response.getWriter().write(Encode.forHtml(userInput))"
            )
            # Only need one warning per pattern; break after first unsafe match
            break
    return issues


def validate_content(file_path: str, content: str, tool_input: dict | None = None) -> tuple[bool, list[str]]:
    """
    Validate file content for OWASP encoding compliance.

    For an Edit (``tool_input`` with ``old_string``) of a JSP, the edit is judged in the
    page it changes when that page can be read; otherwise ``content`` is checked alone.

    Returns:
        (is_safe, issues): Tuple of safety status and list of issues found
    """
    # An Edit whose replacement is empty can still expose code, e.g. by deleting a <%--.
    if not file_path or (not content and not tool_input):
        return True, []

    issues = []

    # Check based on file type
    if file_path.endswith('.jsp'):
        edit_issues = jsp_edit_issues(file_path, tool_input) if tool_input else None
        issues.extend(edit_issues if edit_issues is not None else check_jsp_unsafe_patterns(content))
    elif file_path.endswith('.java'):
        issues.extend(check_java_unsafe_patterns(content))

    # Critical issues start with "CRITICAL:"
    has_critical = any(issue.startswith("CRITICAL:") for issue in issues)

    return not has_critical, issues


def main():
    """Main entry point for the hook."""
    try:
        # Read JSON input from stdin
        input_data = json.load(sys.stdin)

        # Extract tool input
        tool_input = input_data.get("tool_input", {})
        tool_name = input_data.get("tool_name", "")

        # Only process Edit and Write tools
        if tool_name not in ("Edit", "Write"):
            sys.exit(0)

        # Get file path and content
        file_path, content = get_file_content_from_input(tool_input)

        # Only check JSP and Java files
        if not (file_path.endswith('.jsp') or file_path.endswith('.java')):
            sys.exit(0)

        # Validate content; an Edit is judged in the file it changes
        is_safe, issues = validate_content(file_path, content, tool_input if tool_name == "Edit" else None)

        if issues:
            # Output feedback to stderr
            print("\n=== OWASP Encoding Validator ===", file=sys.stderr)
            print(f"File: {file_path}\n", file=sys.stderr)
            for issue in issues:
                print(f"{issue}\n", file=sys.stderr)

            if not is_safe:
                print("BLOCKED: Critical XSS vulnerability detected.", file=sys.stderr)
                print("Please use OWASP encoding for all user input.", file=sys.stderr)
                print("\nNull-safe CARLOS encoders (see CLAUDE.md, OWASP Encoding):", file=sys.stderr)
                print("  - <carlos:encode value=\"${...}\"/> / ${carlos:forHtmlContent()} - HTML body", file=sys.stderr)
                print("  - ${carlos:forHtmlAttribute()} - HTML attributes", file=sys.stderr)
                print("  - ${carlos:forJavaScript()} - JavaScript contexts", file=sys.stderr)
                print("  - SafeEncode.forXxx() - Java code and scriptlets", file=sys.stderr)
                sys.exit(2)
            else:
                print("WARNING: Potential issues detected but not blocking.", file=sys.stderr)
                print("Please review the warnings above.", file=sys.stderr)

        sys.exit(0)

    except json.JSONDecodeError as e:
        print(f"Error parsing JSON input: {e}", file=sys.stderr)
        sys.exit(0)  # Don't block on parse errors
    except Exception as e:
        print(f"Error in OWASP validation hook: {e}", file=sys.stderr)
        sys.exit(0)  # Don't block on unexpected errors


if __name__ == "__main__":
    main()
