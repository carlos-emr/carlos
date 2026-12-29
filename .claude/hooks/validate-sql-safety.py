#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (c) 2026. Magenta Health. All Rights Reserved.
#
# This software is published under the GPL GNU General Public License.
# This program is free software; you can redistribute it and/or
# modify it under the terms of the GNU General Public License
# as published by the Free Software Foundation; either version 3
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
Parameterized SQL Query Enforcer Hook for Claude Code

This hook validates that Java files use parameterized queries
to prevent SQL injection vulnerabilities.

Improvements over the original version:
- Adds safe-pattern allowlist to reduce false positives on legitimate
  dynamic JPQL/HQL query building (e.g. TicklerDaoImpl, BillingDaoImpl)
- Recognizes parameter placeholder concatenation (?N, :paramName) as safe
- Recognizes query-builder variable concatenation as safe (with param evidence)
- Recognizes entity/class name insertion (getSimpleName()) as safe
- Masks all Java comments (// and /* */) before scanning, so SQL in comments
  is ignored AND comment text can never serve as allowlisting evidence;
  text blocks (\"\"\"...\"\"\") are normalised to ordinary string literals so
  their content never starts a comment mask and SQL built inside a text
  block is still scanned
- Detects raw operands passed through calls with arguments (e.g.
  String.valueOf(userId)) and parenthesized operands (e.g. + (userId))
- Treats StringBuilder .append(rawValue) as concatenation, so an append chain
  cannot ride through on a named placeholder elsewhere in the statement
- Safety evidence (placeholders, class metadata) is scoped to the Java
  statement containing the match — evidence in another statement, on the
  same line, or elsewhere in the file never allowlists a raw-value concat
- Quote-sandwich SQL injection (value embedded between SQL quotes) is never
  allowlistable
- Any raw concatenated operand (not a builder var, counter, or class
  metadata) vetoes all allowlisting for its statement
- No file-wide bypass: setParameter usage elsewhere never whitelists other matches
- Requires SQL structure or an explicit query context before treating words
  such as FROM, SET and VALUES as SQL rather than ordinary English
- For Edit/MultiEdit, reconstructs from one pre-edit snapshot, warns about
  unchanged legacy findings, and blocks new/modified unsafe statements; Write
  continues to scan the complete supplied content

Exit codes:
- 0: Safe patterns detected or non-applicable file
- 2: Unsafe patterns detected (blocks the operation with feedback)
"""

import json
import hashlib
import re
import sys
from collections import Counter
from pathlib import Path


# ---------------------------------------------------------------------------
# Safe-pattern allowlist helpers
# ---------------------------------------------------------------------------

# Variable names that represent query fragments (not user input)
QUERY_BUILDER_VARS = re.compile(
    r'^(?:'
    r'query|hql|sql|jpql|buf|sb|sqlCommand|queryString|'
    r'whereClause|selectQuery|orderClause|groupClause|'
    r'providerQuery|startDateQuery|endDateQuery|demoQuery|'
    r'serviceCodeValues|conditions|'
    r'\w+Query|\w+Clause|\w+Sql|\w+Hql'
    r')$',
    re.IGNORECASE
)

# Patterns that indicate the concatenation is building a parameter placeholder
PARAM_PLACEHOLDER_PATTERNS = [
    # "?" + paramIndex / counter / i / idx  (positional parameter building)
    re.compile(r'\?\s*["\']\s*\+\s*(?:paramIndex|counter|index|idx|param\w*|i\b)', re.IGNORECASE),
    # .append("?").append(counter)  or  .append("?").append(paramIndex)
    re.compile(r'\.append\s*\(\s*["\']\?\s*["\']\s*\)\s*\.append\s*\(', re.IGNORECASE),
    # ?" + paramIndex  or  ?" + (paramIndex++)  or  ?" + (i + 1)
    re.compile(r'\?\s*["\']\s*\+\s*\(?(?:paramIndex|counter|index|idx|i)\b', re.IGNORECASE),
    # "= :").append(param)  (named parameter building)
    re.compile(r'[:=]\s*:\s*["\']\s*\)\s*\.append\s*\(', re.IGNORECASE),
    # ":paramName" or "= :paramName" inside a string literal (safe named param)
    re.compile(r'["\']\s*(?:=\s*)?:\w+\s*["\']\s*\+', re.IGNORECASE),
    # + ":paramName"  (concatenating a named param reference)
    re.compile(r'\+\s*["\']\s*(?:and|or|where)?\s+\w+\s*=\s*:\w+', re.IGNORECASE),
    # .append(" AND field = :").append(paramName)
    re.compile(r'=\s*:\s*["\']\s*\)\s*\.append\s*\(\s*\w+\s*\)', re.IGNORECASE),
]

# Patterns indicating entity/class name insertion (safe metadata)
CLASS_NAME_PATTERNS = [
    re.compile(r'getSimpleName\s*\(\s*\)'),
    re.compile(r'getName\s*\(\s*\)'),
    re.compile(r'\.class\s*\.'),
    re.compile(r'modelClass'),
    re.compile(r'\w+\.class\.getSimpleName'),
]

# Loop/parameter counter variable names used when building "?N" placeholders
SAFE_COUNTER_VARS = re.compile(
    r'^(?:[ijknx]|idx|index|pos|position|paramIndex|paramCount|counter|count)$',
    re.IGNORECASE
)

# Concatenation operands: an identifier chain whose segments may be method
# calls *with or without* arguments (so `String.valueOf(userId)` and
# `Objects.toString(userId)` are captured as raw operands), directly before or
# after a '+' that is not '++' or '+='.
_OPERAND_CHAIN = (
    r'[A-Za-z_$][\w$]*(?:\s*\([^()]*\))?'
    r'(?:\s*\.\s*[A-Za-z_$][\w$]*(?:\s*\([^()]*\))?)*'
)
_OPERAND_BEFORE = re.compile(r'(' + _OPERAND_CHAIN + r')\s*\+(?![+=])')
_OPERAND_AFTER = re.compile(r'(?<!\+)\+(?![+=])\s*(' + _OPERAND_CHAIN + r')')

# Parenthesized operands next to a '+', e.g. `+ (paramIndex++)` or `+ (userId)`.
_PAREN_BEFORE = re.compile(r'\(([^()]*)\)\s*\+(?![+=])')
_PAREN_AFTER = re.compile(r'(?<!\+)\+(?![+=])\s*\(([^()]*)\)')

# Java keywords / cast tokens that carry no user data inside a parenthesized
# operand and therefore must not be treated as concatenated values.
PAREN_IGNORED_TOKENS = frozenset({
    'int', 'long', 'short', 'byte', 'char', 'float', 'double', 'boolean',
    'new', 'true', 'false', 'null', 'instanceof',
})

# StringBuilder/StringBuffer appends are concatenation too: `.append(userId)`
# splices a raw value into the query exactly like `+ userId`.
_APPEND_CALL = re.compile(r'\.\s*append\s*\(')

# A string literal ending in ':' or '?' immediately before an `.append(...)`
# means the appended token is a parameter *name or index*, not a value
# (e.g. `.append("bd.serviceCode = :").append(param)` or `.append("?").append(counter)`).
_PLACEHOLDER_LITERAL_BEFORE = re.compile(r'["\'][^"\']*[:?]\s*["\']\s*\)\s*$')

# An argument that is nothing but a string literal carries no user data.
_ONLY_STRING_LITERAL = re.compile(r'"(?:[^"\\]|\\.)*"|\'(?:[^\'\\]|\\.)*\'')



# Fingerprints retain full text-block bytes rather than the normalized detector
# view. Escaped quotes must not end a Java literal or introduce fake scope.
_JAVA_FINGERPRINT_LITERAL = re.compile(
    r'"""(?:\\[\s\S]|(?!""")[^\\])*"""|' + _ONLY_STRING_LITERAL.pattern
)


def strip_line_comment(line: str) -> str:
    """Strip trailing // single-line comment from a Java line."""
    idx = line.find('//')
    if idx == -1:
        return line
    # Count double-quote characters before // to determine if inside a string
    before = line[:idx]
    if before.count('"') % 2 == 0:  # Even number of quotes = not inside string
        return line[:idx]
    return line



def mask_literal_statement_delimiters(content: str) -> str:
    """Hide Java delimiters inside string/char literals without moving offsets."""
    return _ONLY_STRING_LITERAL.sub(
        lambda literal: re.sub(r'[;{}]', ' ', literal.group(0)), content
    )


def statement_bounds(content: str, start: int, end: int, boundaries: str) -> tuple[int, int]:
    begin = max(boundaries.rfind(';', 0, start), boundaries.rfind('{', 0, start),
                boundaries.rfind('}', 0, start)) + 1
    term = boundaries.find(';', end)
    return begin, len(content) if term == -1 else term + 1


def get_statement_containing(
    content: str, start: int, end: int, boundaries: str | None = None
) -> str:
    """Extract the full Java statement containing the given match span.

    Expands backward to the previous Java statement boundary (';', '{' or '}')
    and forward to the next ';', ignoring delimiters inside literals.
    Placeholders or class metadata in a *different* statement on the same line
    must never allowlist this one, while evidence in the same statement that a
    truncated regex match missed still counts.
    """
    if boundaries is None:
        boundaries = mask_literal_statement_delimiters(content)
    begin, term = statement_bounds(content, start, end, boundaries)
    return content[begin:term]


def canonical_java(fragment: str) -> list:
    """Ignore layout outside literals while retaining every literal byte."""
    tokens, cursor = [], 0
    pattern = r'[\w$]+|>>>|>>|<<|==|!=|<=|>=|&&|\|\||\+\+|--|->|::|[^\s]'
    for literal in _JAVA_FINGERPRINT_LITERAL.finditer(fragment):
        tokens.extend(['code', token] for token in re.findall(pattern, fragment[cursor:literal.start()]))
        tokens.append(['literal', literal.group()])
        cursor = literal.end()
    tokens.extend(['code', token] for token in re.findall(pattern, fragment[cursor:]))
    return tokens


def finding_fingerprint(content: str, code: str, boundaries: str, match, description: str) -> str:
    """Bind a finding to its complete statement and enclosing Java blocks.

    Offsets and comments may move during an unrelated edit. A changed statement,
    duplicate occurrence or move into another method must still be treated as new.
    """
    begin, end = statement_bounds(content, match.start(), match.end(), boundaries)
    scopes, scope_parentheses, previous, parentheses = [], [], 0, 0
    for token in re.finditer(r'[{};()]', code[:begin]):
        value, position = token.group(), token.start()
        if value == '(':
            parentheses += 1
        elif value == ')':
            parentheses = max(0, parentheses - 1)
        elif value == '{':
            scopes.append(canonical_java(content[previous:position]))
            scope_parentheses.append(parentheses)
            previous = position + 1
        elif value == '}':
            if scopes:
                scopes.pop()
                scope_parentheses.pop()
            previous = position + 1
        # An outer call can remain open throughout a lambda body. Semicolons
        # end statements at the current block's depth, but not in for headers.
        elif parentheses == (scope_parentheses[-1] if scope_parentheses else 0):
            previous = position + 1
    evidence = [description, scopes, canonical_java(content[begin:end])]
    return hashlib.sha256(json.dumps(evidence, separators=(',', ':')).encode()).hexdigest()


def _mask_string_literals(text: str) -> str:
    """Replace double-quoted string literal contents with empty literals."""
    return re.sub(r'"(?:[^"\\]|\\.)*"', '""', text)


def find_concat_operands(statement: str) -> list[str]:
    """Return the non-literal operand expressions concatenated with '+'.

    String literals are masked first so identifiers inside them are ignored.
    Numeric literals are never captured (the operand regexes require an
    identifier start character). Method calls with arguments are captured as
    whole operands, and parenthesized operands contribute their identifier
    tokens, so raw values such as `String.valueOf(userId)` or `(userId)` are
    reliably detected.
    """
    masked = _mask_string_literals(statement)
    operands = []
    for pattern in (_OPERAND_BEFORE, _OPERAND_AFTER):
        for m in pattern.finditer(masked):
            operands.append(m.group(1).strip())
    for pattern in (_PAREN_BEFORE, _PAREN_AFTER):
        for m in pattern.finditer(masked):
            for token in re.findall(r'[A-Za-z_$][\w$]*', m.group(1)):
                if token not in PAREN_IGNORED_TOKENS:
                    operands.append(token)
    return operands


def _extract_call_argument(text: str, start: int) -> str:
    """Return the argument text of a call whose '(' ends at ``start``.

    Scans with balanced-parenthesis and string-literal awareness so nested
    calls such as ``.append(String.valueOf(userId))`` yield the full argument.
    """
    depth = 1
    i = start
    n = len(text)
    while i < n:
        c = text[i]
        if c == '"':
            i += 1
            while i < n and text[i] != '"':
                i += 2 if text[i] == '\\' else 1
        elif c == '(':
            depth += 1
        elif c == ')':
            depth -= 1
            if depth == 0:
                return text[start:i]
        i += 1
    return text[start:]


def find_append_operands(statement: str) -> list[str]:
    """Return the non-literal arguments appended to a StringBuilder/Buffer.

    ``sb.append("... WHERE name = ").append(userName)`` is concatenation with
    no '+' token, so the '+'-based operand scan cannot see it. Appends that
    follow a literal ending in ':' or '?' are skipped: those supply a
    parameter *name or index* (``.append("x = :").append(param)``), which is
    the documented safe placeholder-building idiom, not a value.
    """
    operands = []
    for m in _APPEND_CALL.finditer(statement):
        arg = _extract_call_argument(statement, m.end()).strip()
        if not arg or _ONLY_STRING_LITERAL.fullmatch(arg):
            continue
        if '+' in arg:
            # The argument is itself a concatenation (e.g.
            # `.append("... like ?" + paramIndex++)`); the '+'-based operand
            # scan already inspects each of its parts individually.
            continue
        if _PLACEHOLDER_LITERAL_BEFORE.search(statement[:m.start()]):
            continue
        operands.append(arg.rstrip('+-').strip())
    return operands


def is_safe_operand(operand: str) -> bool:
    """True if a concatenated operand is structurally safe (not user data).

    Safe operands are: query-builder variables (query fragments), loop /
    parameter counters used to build "?N" placeholders, and entity/class
    metadata expressions (getSimpleName() etc.). An operand that passes a
    non-counter value as a call argument (e.g. `String.valueOf(userId)`, or
    `query.append(userId)`) is never safe — the argument is the raw value.
    """
    for args in re.findall(r'\(([^()]*)\)', operand):
        for token in re.findall(r'[A-Za-z_$][\w$]*', args):
            if token in PAREN_IGNORED_TOKENS:
                continue
            if not SAFE_COUNTER_VARS.match(token):
                return False
    base = re.split(r'[.(]', operand, maxsplit=1)[0].strip()
    if QUERY_BUILDER_VARS.match(base):
        return True
    if SAFE_COUNTER_VARS.match(base):
        return True
    for pattern in CLASS_NAME_PATTERNS:
        if pattern.search(operand):
            return True
    return False


def has_raw_concat_operand(statement: str) -> bool:
    """True if the statement concatenates any operand that is not safe.

    Both `+` concatenation and StringBuilder `.append(...)` chaining are
    considered: a single raw operand (e.g. `+ userId` or `.append(userId)`)
    vetoes every allowlist check, because placeholders or metadata elsewhere
    in the statement must not excuse a raw value being spliced into SQL.
    """
    operands = find_concat_operands(statement) + find_append_operands(statement)
    return any(not is_safe_operand(op) for op in operands)


def mask_java_comments(content: str, *, normalize_text_blocks: bool = True) -> str:
    """Replace Java comment spans with spaces, preserving offsets and newlines.

    Masks // line comments and /* ... */ block comments while respecting string,
    text-block (\"\"\"...\"\"\") and char literals, so that (a) SQL inside comments is
    never flagged and (b) comment text (e.g. a trailing "// :id") can never be
    used as safety evidence to allowlist executable code on the same line.
    Unlike a line-level comment check, this correctly handles executable code
    that follows a closed block comment on the same line.

    Text blocks are additionally normalised to ordinary string literals so a
    query assembled from text-block fragments is still inspected. Fingerprint
    callers disable that normalization to retain the original literal bytes.
    """
    out = list(content)
    i = 0
    n = len(content)
    in_string = False
    in_char = False
    while i < n:
        c = content[i]
        if in_string:
            if c == '\\':
                i += 2
                continue
            if c == '"':
                in_string = False
            i += 1
            continue
        if in_char:
            if c == '\\':
                i += 2
                continue
            if c == "'":
                in_char = False
            i += 1
            continue
        if content.startswith('"""', i):
            # Java text block: its content is literal, so '//' and '/*' inside
            # it must not be treated as comment starts. It is rewritten in
            # place as an ordinary string literal (each three-quote delimiter
            # collapses to one quote, embedded double quotes are blanked) so
            # SQL built inside a text block is still scanned by the detectors.
            # Offsets and newlines are preserved; single quotes are kept so
            # quote-sandwich injection stays detectable.
            end = content.find('"""', i + 3)
            if end == -1:
                for k in range(i, n):
                    if out[k] != '\n':
                        out[k] = ' '
                i = n
                continue
            if not normalize_text_blocks:
                i = end + 3
                continue
            out[i] = out[i + 1] = ' '
            out[i + 2] = '"'
            for k in range(i + 3, end):
                if out[k] == '"':
                    out[k] = ' '
            out[end] = '"'
            out[end + 1] = out[end + 2] = ' '
            i = end + 3
            continue
        if c == '"':
            in_string = True
            i += 1
            continue
        if c == "'":
            in_char = True
            i += 1
            continue
        if c == '/' and i + 1 < n:
            nxt = content[i + 1]
            if nxt == '/':
                j = content.find('\n', i)
                if j == -1:
                    j = n
                for k in range(i, j):
                    out[k] = ' '
                i = j
                continue
            if nxt == '*':
                j = content.find('*/', i + 2)
                end = n if j == -1 else j + 2
                for k in range(i, end):
                    if out[k] != '\n':
                        out[k] = ' '
                i = end
                continue
        i += 1
    return ''.join(out)


def is_in_string_literal_context(line: str) -> bool:
    # Strip trailing // comments first (prevents comment-based bypasses)
    """Check if the line contains parameter placeholders inside string literals."""
    stripped = strip_line_comment(line)

    # Check for positional parameter in string concatenation: "?" + ...
    if re.search(r'["\']\s*\?\s*["\']\s*\+', stripped):
        return True

    # Check for positional parameter reference: ?1, ?2, etc.
    if re.search(r'\?\d+', stripped):
        return True

    # Check for named parameters INSIDE string literals only (between double-quotes)
    # This prevents matching :word in comments or unquoted variable names
    if re.search(r'"[^"]*:\w+[^"]*"', stripped):
        return True

    return False


def has_param_placeholder_in_context(statement: str) -> bool:
    """Check for parameter placeholder patterns within the statement.

    Only the statement containing the match is inspected — placeholder
    evidence in a different statement (even on the same line) must not
    allowlist an unrelated raw-value concat.
    """
    for pattern in PARAM_PLACEHOLDER_PATTERNS:
        if pattern.search(statement):
            return True
    return False


def has_class_name_insertion(statement: str) -> bool:
    """Check if the statement involves entity/class name insertion.

    Scoped to the statement so class metadata elsewhere in the file or in
    another statement cannot suppress an unrelated user-value concatenation.
    """
    for pattern in CLASS_NAME_PATTERNS:
        if pattern.search(statement):
            return True
    return False


def is_stringbuilder_entity_name_query(line: str, content: str) -> bool:
    """Allow StringBuilder queries whose dynamic FROM target is model metadata."""
    start_match = re.search(
        r'(\w+)\.append\s*\(\s*["\']\s*select\s+\w+\s+from\s*["\']\s*\)',
        line,
        re.IGNORECASE,
    )
    if not start_match:
        return False

    builder = re.escape(start_match.group(1))
    has_entity_metadata_append = re.search(
        rf'{builder}\.append\s*\(\s*(?:modelClass\.getSimpleName\(\)|\w+\.class\.getSimpleName\(\))\s*\)',  # nosemgrep: skills.code-injection.skill-ldap-injection.skill-ldap-injection -- SQL safety hook regex, not an LDAP filter; builder is escaped with re.escape().
        content,
    )
    has_query_creation = re.search(
        rf'(?:createQuery|createNativeQuery|createSQLQuery)\s*\(\s*{builder}\.toString\(\)\s*\)',  # nosemgrep: skills.code-injection.skill-ldap-injection.skill-ldap-injection -- SQL safety hook regex, not an LDAP filter; builder is escaped with re.escape().
        content,
        re.IGNORECASE,
    )
    return bool(has_entity_metadata_append and has_query_creation and has_parameterized_usage(content))



def has_parameterized_usage(content: str) -> bool:
    """Check for parameterized query usage patterns in the content."""
    indicators = [
        r'\.setParameter\s*\(',
        r'paramList\.add\s*\(',
        r'params\.put\s*\(',
        r'parameters\.put\s*\(',
        r'query\.setParameter',
        r'\?\d+',           # ?1, ?2 positional params
        r':\w+["\'\s,)]',   # :paramName in query strings
    ]
    for indicator in indicators:
        if re.search(indicator, content):
            return True
    return False


def is_safe_pattern(match_text: str, statement: str, content: str) -> bool:
    """Determine if a flagged match is actually a safe pattern.

    Evidence is evaluated against the Java statement containing the match
    (not the whole line or file). Any raw concatenated operand in the
    statement — a variable that is not a query-builder fragment, a
    placeholder counter, or class metadata — vetoes every allowlist check,
    so placeholders or metadata elsewhere in the statement can never excuse
    splicing a raw value into SQL.

    Args:
        match_text (str): The matched text (kept for reporting context).
        statement (str): The full statement containing the match.
        content (str): The full content, used for content-level evidence.

    Returns:
        bool: True if the match is considered safe, False otherwise.
    """
    # Note: comments are masked out of the content before scanning
    # (mask_java_comments), so matches can never originate from comment text
    # and comment text can never serve as safety evidence.

    # Veto: a raw operand concatenated anywhere in this statement makes it
    # unsafe regardless of any other evidence (e.g. `"... a = :a AND b = "
    # + userId` is still injectable through userId).
    if has_raw_concat_operand(statement):
        return False

    # 1. Parameter placeholder building within the statement
    if has_param_placeholder_in_context(statement):
        return True

    # 2. Entity/class name insertion within the statement
    if has_class_name_insertion(statement):
        return True

    # 3. StringBuilder query construction where the only dynamic FROM
    # target is model metadata and parameterized usage is present elsewhere.
    if is_stringbuilder_entity_name_query(statement, content):
        return True

    # 4. Statement has parameter placeholders inside string literals AND the
    # overall content uses parameterized queries. The raw-operand veto above
    # guarantees no unsafe variable rides along with the placeholders.
    if is_in_string_literal_context(statement) and has_parameterized_usage(content):
        return True

    # 5. Pure string literal + string literal concatenation (no variable
    # operands at all): splitting a long string across lines is safe.
    if re.search(r'["\']\s*\+\s*["\']', statement) and not find_concat_operands(statement):
        return True

    return False


# ---------------------------------------------------------------------------
# Core detection logic
# ---------------------------------------------------------------------------

def _read_existing_file(file_path: str) -> str:
    try:
        return Path(file_path).read_text(errors="replace")
    except OSError:
        return ""


def _apply_edit(content: str, old_string: str, new_string: str, replace_all: bool = False) -> str:
    if old_string == "":
        return content + new_string
    if old_string not in content:
        # Do not let a stale/mismatched edit become a hook bypass: scan the existing file plus the
        # proposed replacement text so newly introduced SQL still gets inspected.
        return content + "\n" + new_string
    return content.replace(old_string, new_string) if replace_all else content.replace(old_string, new_string, 1)


def get_file_content_from_input(tool_input: dict, tool_name: str,
                                existing_content: str | None = None) -> tuple[str, str]:
    """Extract file path and reconstruct the full post-edit content when possible."""
    file_path = tool_input.get("file_path", "")

    if tool_name == "Write":
        return file_path, tool_input.get("content", "")

    content = _read_existing_file(file_path) if existing_content is None else existing_content
    if tool_name == "Edit":
        content = _apply_edit(
            content,
            tool_input.get("old_string", ""),
            tool_input.get("new_string", ""),
            bool(tool_input.get("replace_all", False)),
        )
    elif tool_name == "MultiEdit":
        for edit in tool_input.get("edits", []):
            content = _apply_edit(
                content,
                edit.get("old_string", ""),
                edit.get("new_string", ""),
                bool(edit.get("replace_all", False)),
            )

    return file_path, content


def is_message_literal(statement: str, start: int) -> bool:
    """True when this literal belongs directly to an exception/logger message.

    Follow enclosing calls, rather than exempting the entire statement: a
    nested query call (including one whose name we do not know) must retain
    its own SQL context. Grouping and String.format only wrap the message.
    """
    prefix = _ONLY_STRING_LITERAL.sub('""', statement[:start])
    calls = []
    logger_ends = set()
    log_methods = {
        'trace', 'debug', 'info', 'warn', 'error', 'fatal',
        'log', 'logp', 'logrb', 'severe', 'warning', 'config', 'fine', 'finer', 'finest',
        'entering', 'exiting', 'throwing',
    }
    for match in re.finditer(r'[()]', prefix):
        if match.group() == ')':
            if calls and calls.pop() == 'logger_factory':
                logger_ends.add(match.start())
            continue
        before = prefix[:match.start()]
        method = re.search(r'([\w$]+)\s*$', before)
        name = method.group(1).lower() if method else ''
        receiver = before[:method.start()].rstrip() if method else ''
        receiver = receiver[:-1].rstrip() if receiver.endswith('.') else ''
        # Track the factory's matching ')' so nested factory arguments work,
        # without mistaking wrap(getLogger(...)).query(...) for a logger call.
        logger_call = name in log_methods and (
            re.search(r'\b(?:log|logger)$', receiver, re.IGNORECASE)
            or len(receiver) - 1 in logger_ends
        )
        if re.search(
            r'\bnew\s+(?:[\w$]+\.)*[\w$]*(?:Exception|Error)\s*$',
            before, re.IGNORECASE
        ) or logger_call:
            calls.append('message')
        elif re.search(r'\bString\s*\.\s*format\s*$', before):
            calls.append('format')
        elif name == 'getlogger':
            calls.append('logger_factory')
        elif method:
            calls.append('other')
        else:
            calls.append('group')
    for call in reversed(calls):
        if call not in {'group', 'format'}:
            return call == 'message'
    return False


def has_sql_context(statement: str) -> bool:
    """Require query structure, a query variable, or an actual SQL sink.

    A keyword alone is only a candidate: exception/log messages often contain
    'from', 'set' or 'values'. Inspect literal contents for SQL clauses, and
    masked Java code for sinks/assignments so prose cannot invent a sink.
    Context stays within this statement; a nearby query must not turn an
    unrelated message into SQL.
    """
    code = _mask_string_literals(statement)
    if re.search(
        r'\b(?:executeQuery|executeUpdate|execute|createQuery|createNativeQuery|'
        r'createSQLQuery|prepareStatement|prepareCall)\s*\(', code
    ):
        return True

    literals = re.finditer(r'"((?:[^"\\]|\\.)*)"', statement)
    # Query-named assignments/appends also cover incomplete fragments, e.g.
    # sql = "UPDATE " + table. Names supply context, never safety evidence.
    query_names = re.findall(r'\b([A-Za-z_$][\w$]*)\s*\+?=(?!=)', code)
    query_names.extend(re.findall(r'\b([A-Za-z_$][\w$]*)\s*\.\s*append\s*\(', code))
    # Generic builder names (sb/buf/conditions) are equally common for prose.
    if any(
        QUERY_BUILDER_VARS.fullmatch(name)
        and name.lower() not in {'sb', 'buf', 'conditions', 'servicecodevalues'}
        for name in query_names
    ):
        return True

    sql_structure = re.compile(
        # Expression predicates need not start with a bare column: lower(...),
        # CAST(...), CASE and quoted disjunctions can all embed raw values.
        # A bare quote also starts an IN-list value assembled by a generic
        # builder. Ordinary prose ending in a quote supplies neither signal.
        r"^\s*(?:(?:WHERE|AND|OR|ON)\b\s*)?(?:\(\s*)*"
        r"(?:[\w.$`]+\s*\(|CASE\b)[^;]*(?:[=<>!]|LIKE\b)\s*'\s*$|"
        r"^\s*'\s+(?:AND|OR)\b\s+[^;]*(?:[=<>!]|LIKE\b)\s*'\s*$|"
        # A literal containing only a clause starter is a query fragment, not
        # a keyword embedded in a sentence ("Error reading XML from ...").
        r'^\s*(?:SELECT|INSERT|UPDATE|DELETE|FROM|WHERE|INTO|VALUES|SET|JOIN)\s*$|'
        r'\bSELECT\b[^;]*\bFROM\b|'
        r'\bINSERT\s+INTO\b|\bDELETE\s+FROM\b|'
        r'\bUPDATE\s+[\w.$`]+\s+SET\b|'
        r'^\s*FROM\s+[\w.$`]+\b|'
        r'\b(?:WHERE|SET|ON)\s+[\w.$`]+\s*(?:[=<>!]|LIKE\b|IN\s*\(|IS\b|BETWEEN\b)|'
        r'\bVALUES\s*\(|\b(?:ORDER|GROUP)\s+BY\b|'
        # Predicates are often assembled before WHERE is added. In particular,
        # id = '\" + raw + "' must remain an always-unsafe quote sandwich.
        r'^\s*,?\s*(?:(?:WHERE|AND|OR|SET|ON)\b\s*)?'
        r'(?:\(\s*)*(?:NOT\b\s*(?:\(\s*)*)*[\w.$`]+\s*'
        r'(?:[=<>!]|LIKE\b|IN\s*\(|IS\b|BETWEEN\b)',
        re.IGNORECASE
    )
    return any(
        (sql_structure.search(literal.group(1))
         or (literal.group(1).strip() == "'"
             # A closing quote after + raw + is also a bare literal; it must
             # not turn ordinary prose ("Invalid values from '" + x + "'")
             # into SQL context. The opening IN-list quote is the signal.
             and not has_raw_concat_operand(statement[:literal.start()])))
        and not is_message_literal(statement, literal.start())
        for literal in literals
    )


def check_sql_injection_patterns(content: str, findings: list | None = None) -> list[str]:
    """def check_sql_injection_patterns(content: str) -> list[str]:
    
    Check Java content for SQL injection vulnerabilities.  This function analyzes
    the provided Java content for unsafe SQL patterns  that may lead to SQL
    injection vulnerabilities. It identifies various  patterns such as string
    concatenation, usage of String.format, and  direct variable inclusion in SQL
    queries. The function also checks for  known safe patterns to avoid false
    positives, ensuring that only  potentially dangerous constructs are flagged as
    issues.
    
    Args:
        content (str): The Java content to be analyzed for SQL injection patterns.
    """
    issues = []

    # Mask comments up front so (a) SQL inside comments is never flagged and
    # (b) comment text can never provide allowlisting evidence. Offsets are
    # preserved, so reported positions remain valid.
    evidence = mask_java_comments(content, normalize_text_blocks=False) if findings is not None else ''
    content = mask_java_comments(content)
    # Compute this once per file: SQL punctuation is literal data, not a Java
    # boundary, and rescanning literals for every candidate is needlessly costly.
    boundaries = mask_literal_statement_delimiters(content)
    # Braces/parentheses inside literal data must not invent Java scope. Only
    # metadata-producing edit comparisons need this second offset-preserving view.
    code = _ONLY_STRING_LITERAL.sub(lambda m: re.sub(r'[^\n]', ' ', m.group()), content) if findings is not None else ''

    # Broad candidates are confirmed against statement-local SQL context below.
    sql_keywords = r'\b(?:SELECT|INSERT|UPDATE|DELETE|FROM|WHERE|INTO|VALUES|SET|JOIN|ORDER\s+BY|GROUP\s+BY)\b'

    # Pattern 1: String concatenation with SQL keywords
    concat_pattern = rf'["\'][^"\']*{sql_keywords}[^"\']*["\']\s*\+\s*\w+'
    concat_pattern2 = rf'\w+\s*\+\s*["\'][^"\']*{sql_keywords}'
    concat_pattern3 = rf'["\'][^"\']*{sql_keywords}[^"\']*["\']\s*\+\s*["\'][^"\']*["\']\s*\+\s*\w+'

    # Pattern 2: String.format with SQL
    format_pattern = rf'String\s*\.\s*format\s*\(\s*["\'][^"\']*{sql_keywords}'

    # Pattern 3: StringBuilder/StringBuffer append with SQL
    builder_pattern = rf'(?:StringBuilder|StringBuffer)\s*\(\s*["\'][^"\']*{sql_keywords}'
    append_pattern = rf'\.append\s*\(\s*["\'][^"\']*{sql_keywords}'

    # Pattern 4: JDBC query sinks with concatenation (even without a keyword)
    execute_concat = r'(?:executeQuery|executeUpdate|execute|prepareStatement|prepareCall)\s*\(\s*"(?:[^"\\]|\\.)*"\s*\+'
    execute_concat2 = r'(?:executeQuery|executeUpdate|execute|prepareStatement|prepareCall)\s*\(\s*\w+\s*\+\s*["\']'

    # Pattern 5: createQuery/createNativeQuery with concatenation
    create_query_concat = r'(?:createQuery|createNativeQuery|createSQLQuery)\s*\(\s*"(?:[^"\\]|\\.)*"\s*\+'
    create_query_concat2 = r'(?:createQuery|createNativeQuery|createSQLQuery)\s*\(\s*\w+\s*\+\s*["\']'

    # Pattern 6: Direct variable in SQL string construction
    table_concat = r'["\']SELECT\s+\*?\s+FROM\s*["\']\s*\+\s*\w+'
    where_concat = r'["\']WHERE\s+\w+\s*=\s*["\']\s*\+\s*\w+'

    # Pattern 7: Quote-sandwich injection (value embedded between SQL single-quotes)
    # Catches: "... = '" + variable + "'" (classic SQL injection via quote embedding)
    # In Java source, this appears as a string ending with ' (single-quote before
    # the closing double-quote), then + variable +, then a string starting with '
    # Example: "WHERE name = '" + patientName + "' AND ..."
    quote_sandwich = r"""'"\s*\+\s*""" + _OPERAND_CHAIN + r"""\s*\+\s*"'"""

    patterns_to_check = [
        (concat_pattern, "String concatenation in SQL query", False),
        (concat_pattern2, "String concatenation in SQL query", False),
        (concat_pattern3, "Multiple string concatenation in SQL query", False),
        (format_pattern, "String.format() with SQL query", False),
        (builder_pattern, "StringBuilder with SQL query", False),
        (append_pattern, "StringBuilder.append() with SQL fragment", False),
        (execute_concat, "executeQuery() with string concatenation", False),
        (execute_concat2, "executeQuery() with string concatenation", False),
        (create_query_concat, "createQuery() with string concatenation", False),
        (create_query_concat2, "createQuery() with string concatenation", False),
        (table_concat, "Table name concatenation in SQL", False),
        (where_concat, "WHERE clause concatenation in SQL", False),
        # Quote-sandwich is never allowlistable: a raw variable embedded
        # between SQL quotes is injectable regardless of any parameter
        # placeholders or class metadata elsewhere in the statement.
        (quote_sandwich, "Value embedded between SQL quotes (injection)", True),
    ]

    # Java string literals may contain SQL single-quotes. Candidate discovery
    # must not stop at those quotes or require a keyword in a partial predicate.
    # The statement-local context and raw-operand checks still reject prose,
    # markup and constant/parameterized fragments rather than flagging them.
    java_literal = r'"(?:[^"\\]|\\.)*"'
    operand_patterns = [
        (java_literal + r'\s*\+(?![+=])', "Raw value concatenated with SQL"),
        (_OPERAND_CHAIN + r'\s*\+\s*' + java_literal, "Raw value concatenated with SQL"),
        (r'\.append\s*\(\s*' + java_literal, "Raw value appended to SQL"),
    ]
    requires_raw_operand = {pattern for pattern, _ in operand_patterns}
    patterns_to_check.extend((pattern, description, False) for pattern, description in operand_patterns)
    patterns_to_check.append((java_literal + r'\s*\.\s*formatted\s*\(',
                              "String.formatted() with SQL query", True))

    found_patterns = set()  # Avoid duplicate messages

    for pattern, description, always_unsafe in patterns_to_check:
        matches = re.finditer(pattern, content, re.IGNORECASE)
        for match in matches:
            match_text = match.group(0)

            # Get the full statement containing this match
            statement = get_statement_containing(content, match.start(), match.end(), boundaries)

            if not has_sql_context(statement):
                continue

            if pattern in requires_raw_operand and not has_raw_concat_operand(statement):
                continue

            # Skip if match is a safe pattern (never for always-unsafe patterns)
            if not always_unsafe and is_safe_pattern(match_text, statement, content):
                continue

            # Still flagged: report as issue
            start = max(0, match.start() - 20)
            end = min(len(content), match.end() + 20)
            context = content[start:end].replace('\n', ' ').strip()

            issue_key = f"{description}:{match.start()}"
            if issue_key not in found_patterns:
                found_patterns.add(issue_key)
                issues.append(
                    f"CRITICAL: {description}\n"
                    f"  Found: ...{context}...\n"
                    f"  This is vulnerable to SQL injection."
                )
                if findings is not None:
                    findings.append({'message': issues[-1], 'fingerprint':
                        finding_fingerprint(evidence, code, boundaries, match, description)})

    # Additional check: Look for dangerous patterns in query construction
    raw_query_patterns = [
        # Quoted SQL fragments concatenated around a raw variable.
        # Never allowlistable: quote-embedded raw value is injectable.
        (rf'["\'][^"\']*{sql_keywords}[^"\']*=\s*(["\'])\s*\+\s*\w+\s*\+\s*\1',  # nosemgrep: skills.code-injection.skill-sql-string-formatting.skill-sql-string-formatting -- detector regex for SQL safety hook, not SQL execution
         "String concatenation with quotes in SQL", True),
        # A SQL fragment concatenated with a variable during query assignment.
        (rf'\w+\s*=\s*["\'][^"\']*{sql_keywords}[^"\']*["\']\s*\+',
         "SQL query built with string concatenation", False),
    ]

    for pattern, description, always_unsafe in raw_query_patterns:
        matches = re.finditer(pattern, content, re.IGNORECASE)
        for match in matches:
            match_text = match.group(0)
            statement = get_statement_containing(content, match.start(), match.end(), boundaries)

            if not has_sql_context(statement):
                continue

            if not always_unsafe and is_safe_pattern(match_text, statement, content):
                continue

            start = max(0, match.start() - 10)
            end = min(len(content), match.end() + 10)
            context = content[start:end].replace('\n', ' ').strip()

            issue_key = f"{description}:{match.start()}"
            if issue_key not in found_patterns:
                found_patterns.add(issue_key)
                issues.append(
                    f"CRITICAL: {description}\n"
                    f"  Found: ...{context}...\n"
                    f"  This is vulnerable to SQL injection."
                )
                if findings is not None:
                    findings.append({'message': issues[-1], 'fingerprint':
                        finding_fingerprint(evidence, code, boundaries, match, description)})

    return issues


def validate_content(file_path: str, content: str, findings: list | None = None) -> tuple[bool, list[str]]:
    """
    Validate file content for SQL injection vulnerabilities.

    Returns:
        (is_safe, issues): Tuple of safety status and list of issues found
    """
    if not file_path or not content:
        return True, []

    issues = []

    # Only check Java files
    if file_path.endswith('.java'):
        issues.extend(check_sql_injection_patterns(content, findings))

    # All SQL injection issues are critical
    has_critical = len(issues) > 0

    return not has_critical, issues


def main():
    """Main entry point for the hook."""
    try:
        # Read JSON input from stdin
        input_data = json.load(sys.stdin)

        # Extract tool input
        tool_input = input_data.get("tool_input", {})
        tool_name = input_data.get("tool_name", "")

        # Only process Edit, Write, and MultiEdit tools
        if tool_name not in ("Edit", "Write", "MultiEdit"):
            sys.exit(0)

        # Read one immutable pre-edit snapshot for both reconstruction and the
        # comparison. Write always scans the entire supplied replacement.
        compare_existing = tool_name in ('Edit', 'MultiEdit')
        previous = _read_existing_file(tool_input.get('file_path', '')) if compare_existing else None
        file_path, content = get_file_content_from_input(tool_input, tool_name, previous)

        # Only check Java files
        if not file_path.endswith('.java'):
            sys.exit(0)

        # Validate content
        findings = [] if compare_existing else None
        is_safe, issues = validate_content(file_path, content, findings)
        if compare_existing:
            old_findings = []
            validate_content(file_path, previous, old_findings)
            available = Counter(finding['fingerprint'] for finding in old_findings)
            introduced, unchanged = [], 0
            for finding in findings:
                identity = finding['fingerprint']
                if available[identity]:
                    available[identity] -= 1
                    unchanged += 1
                else:
                    introduced.append(finding['message'])
            issues = introduced
            is_safe = not introduced
            if unchanged:
                print(f"WARNING: {unchanged} pre-existing SQL finding(s) remain in unchanged statements; "
                      "this edit is blocked only for new or modified unsafe SQL.", file=sys.stderr)

        if issues:
            # Output feedback to stderr
            print("\n=== Parameterized SQL Query Enforcer ===", file=sys.stderr)
            print(f"File: {file_path}\n", file=sys.stderr)
            for issue in issues:
                print(f"{issue}\n", file=sys.stderr)

            if not is_safe:
                print("BLOCKED: SQL injection vulnerability detected.", file=sys.stderr)
                print("Please use parameterized queries.\n", file=sys.stderr)
                print("Safe alternatives:", file=sys.stderr)
                print("  JPA/Hibernate:", file=sys.stderr)
                print('    createQuery("SELECT u FROM User u WHERE u.id = :id")', file=sys.stderr)
                print('      .setParameter("id", userId)', file=sys.stderr)
                print("\n  PreparedStatement:", file=sys.stderr)
                print('    PreparedStatement ps = conn.prepareStatement(', file=sys.stderr)
                print('        "SELECT * FROM users WHERE id = ?");', file=sys.stderr)
                print('    ps.setInt(1, userId);', file=sys.stderr)
                print("\n  Hibernate Criteria:", file=sys.stderr)
                print('    session.createCriteria(User.class)', file=sys.stderr)
                print('      .add(Restrictions.eq("id", userId));', file=sys.stderr)
                sys.exit(2)

        sys.exit(0)

    except json.JSONDecodeError as e:
        print(f"Error parsing JSON input: {e}", file=sys.stderr)
        sys.exit(0)  # Don't block on parse errors
    except Exception as e:
        print(f"Error in SQL safety hook: {e}", file=sys.stderr)
        sys.exit(0)  # Don't block on unexpected errors


if __name__ == "__main__":
    main()
