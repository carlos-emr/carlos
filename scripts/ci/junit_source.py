# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Read JUnit test methods for release-plan source checks."""
import re

# A comment, or a text, which is kept as "".
TEXT = re.compile(r'/\*.*?\*/|//[^\n]*|"""(?:\\.|[^\\])*?"""|"(?:\\.|[^"\\\n])*"|\'(?:\\.|[^\'\\\n])+\'', re.S)
ARGUMENTS = r'(?:\s*\((?:[^()]|\((?:[^()]|\([^()]*\))*\))*\))?'
ANNOTATION = r'@(?:org\.junit\.jupiter\.(?:api|params)\.)?(?:Test|ParameterizedTest|RepeatedTest|TestFactory|TestTemplate)\b'
METHOD = re.compile(ANNOTATION + ARGUMENTS + r'(?:\s*@[\w.]+' + ARGUMENTS + r')*\s+(?:[\w.]+(?:<[^(){};]*>)?(?:\[\])?\s+)+(\w+)\s*\(')


def java_test_methods(source):
    """Reject a source if any JUnit annotation cannot be matched to a test method."""
    code = TEXT.sub(lambda text: ' ' if text[0].startswith('/') else '""', source)
    names = METHOD.findall(code)
    count = len(re.findall(ANNOTATION, code))
    if len(names) != count:
        raise ValueError(f'{count} test annotations, but {len(names)} test methods were read')
    return set(names)
