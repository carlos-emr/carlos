# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Read JUnit test methods for release-plan source checks."""
import re

# Comments and literals can contain apparent JUnit declarations or unmatched parentheses.
TEXT = re.compile(r'/\*.*?\*/|//[^\n]*|"""(?:\\.|[^\\])*?"""|"(?:\\.|[^"\\\n])*"|\'(?:\\.|[^\'\\\n])+\'', re.S)
JUNIT = re.compile(r'@(?:org\.junit\.jupiter\.(?:api|params)\.)?'
                   r'(?:Test|ParameterizedTest|RepeatedTest|TestFactory|TestTemplate)')
TOKEN = re.compile(r'@\s*[\w$]+(?:\s*\.\s*[\w$]+)*|[\w$]+|[^\s]')


def java_test_methods(source):
    """Read the method names used by the release routes, rejecting ambiguous or incomplete declarations."""
    # The first parenthesis outside annotations starts the method's parameter list.
    # This lets modifiers, type parameters and return-type annotations appear in any legal order.
    tokens = TOKEN.findall(TEXT.sub(' ', source))
    names = set()
    count = 0
    pending = False
    previous = None
    i = 0
    while i < len(tokens):
        token = tokens[i]
        i += 1
        if token.startswith('@'):
            if JUNIT.fullmatch(''.join(token.split())):
                count += 1
                pending = True
                previous = None
            if i < len(tokens) and tokens[i] == '(':
                depth = 1
                i += 1
                while depth and i < len(tokens):
                    if tokens[i] == '(':
                        depth += 1
                    elif tokens[i] == ')':
                        depth -= 1
                    i += 1
                if depth:
                    raise ValueError('Unclosed Java annotation arguments')
            continue
        if pending:
            if token == '(' and previous and re.fullmatch(r'[\w$]+', previous):
                if previous in names:
                    raise ValueError(f'Duplicate JUnit method name in release routes: {previous}')
                names.add(previous)
                pending = False
            elif token in {';', '=', '{', '}', '('}:
                pending = False
            previous = token
    if len(names) != count:
        raise ValueError(f'{count} test annotations, but {len(names)} test methods were read')
    return names
