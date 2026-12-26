# Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
# SPDX-License-Identifier: AGPL-3.0-or-later
#
# This program is free software: you can redistribute it and/or modify
# it under the terms of the GNU Affero General Public License as
# published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
#
# This program is distributed in the hope that it will be useful,
# but WITHOUT ANY WARRANTY; without even the implied warranty of
# MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
# GNU Affero General Public License for more details.
#
# You should have received a copy of the GNU Affero General Public License
# along with this program. If not, see <https://www.gnu.org/licenses/>.
#
# CARLOS EMR Project
# https://github.com/carlos-emr/carlos
"""Strict JSON and the JSON Schema subset of the native form specification. Standard library only.

The application checks the same files with the same rules in form/engine/spec. Both sides run the
cases of src/test/resources/native-forms/schema-cases.json.
"""
import json
import re
from pathlib import Path

SPEC = Path(__file__).resolve().parents[2] / 'src/main/resources/native-forms/spec/v1'
MAX_DEPTH = 60
DISCRIMINATORS = ('kind', 'do', 'backend')
ANNOTATIONS = {'$schema', '$id', '$comment', '$defs', 'title', 'description'}
KEYWORDS = {'$ref', 'type', 'enum', 'const', 'pattern', 'minLength', 'maxLength', 'minimum', 'maximum', 'properties', 'required',
            'additionalProperties', 'propertyNames', 'minProperties', 'maxProperties', 'items', 'prefixItems', 'minItems',
            'maxItems', 'uniqueItems', 'oneOf', 'allOf', 'not'}


class Refused(Exception):
    """A file breaks the specification. Names the file, the JSON pointer and the rule."""

    def __init__(self, file, pointer, message):
        super().__init__(f'{file}{"#" + pointer if pointer else ""}: {message}')

    @classmethod
    def all(cls, problems):
        """One exception with a line for each problem."""
        if len(problems) == 1:
            return problems[0]
        together = cls('', '', '')
        together.args = '\n'.join(map(str, problems)),
        return together


def read_json(data, file):
    """UTF-8, no duplicate key, no trailing text, no non-finite number, bounded depth."""
    def unique(pairs):
        result = dict(pairs)
        if len(result) != len(pairs):
            seen = set()
            name = next(key for key, _ in pairs if key in seen or seen.add(key))
            raise Refused(file, '', f'duplicate key "{name[:80]}"')
        return result

    def constant(name):
        raise Refused(file, '', f'{name} is not a JSON number')

    def decimal(text):
        number = float(text)
        if number in (float('inf'), float('-inf')):
            constant('A number that is too large')
        return number
    try:
        if data.startswith(b'\xef\xbb\xbf'):
            raise Refused(file, '', 'starts with a byte order mark')
        value = json.loads(data.decode('utf-8'), object_pairs_hook=unique, parse_constant=constant, parse_float=decimal)
    except (ValueError, RecursionError) as failure:
        raise Refused(file, '', f'is not strict UTF-8 JSON: {failure}') from None
    if depth(value) > MAX_DEPTH:
        raise Refused(file, '', f'is nested deeper than {MAX_DEPTH} levels')
    return value


def depth(value):
    level, result = [value], 0
    while level:
        containers = [entry for entry in level if isinstance(entry, (dict, list))]
        result += bool(containers)
        level = [child for entry in containers for child in (entry.values() if isinstance(entry, dict) else entry)]
    return result


def pointer(parent, key):
    return f'{parent}/{str(key).replace("~", "~0").replace("/", "~1")}'


def same(left, right):
    """JSON equality: 1 equals 1.0, but true is not 1."""
    return isinstance(left, bool) == isinstance(right, bool) and left == right


def is_type(value, name):
    if isinstance(value, bool):
        return name == 'boolean'
    match name:
        case 'integer':
            return isinstance(value, int) or isinstance(value, float) and value.is_integer()
        case 'number':
            return isinstance(value, (int, float))
        case 'string':
            return isinstance(value, str)
        case 'object':
            return isinstance(value, dict)
        case 'array':
            return isinstance(value, list)
        case 'null':
            return value is None
    return False


def listed(schema, name):
    value = schema.get(name, [])
    return value if isinstance(value, list) else [value]


class Schemas:
    """The schema files of the specification, or of another directory."""

    def __init__(self, directory=SPEC):
        self.files = {path.name: read_json(path.read_bytes(), path.name) for path in sorted(Path(directory).glob('*.schema.json'))}

    def errors(self, name, value, file, at=''):
        """Every violation, in document order. The name can end with # and the pointer of a part of the schema."""
        return list(self._check(*self._target(name, None), value, file, at))

    def require(self, name, value, file, at=''):
        failures = self.errors(name, value, file, at)
        if failures:
            raise Refused.all(failures)

    def _resolve(self, schema, home):
        while isinstance(schema, dict) and '$ref' in schema and not (schema.keys() - {'$ref', '$comment'}):
            schema, home = self._target(schema['$ref'], home)
        return schema, home

    def _target(self, reference, home):
        file, _, path = reference.partition('#')
        home = file or home
        schema = self.files[home]
        for key in path.split('/')[1:]:
            schema = schema[key.replace('~1', '/').replace('~0', '~')]
        return schema, home

    def _check(self, schema, home, value, file, at):
        schema, home = self._resolve(schema, home)
        if schema is True:
            return
        if schema is False:
            yield Refused(file, at, 'is not allowed here')
            return
        unknown = schema.keys() - ANNOTATIONS - KEYWORDS
        if unknown:
            raise ValueError(f'{home}: unsupported schema keyword {sorted(unknown)}')
        if '$ref' in schema:
            yield from self._check(*self._target(schema['$ref'], home), value, file, at)
        if 'type' in schema and not any(is_type(value, name) for name in listed(schema, 'type')):
            yield Refused(file, at, f'must be {" or ".join(listed(schema, "type"))}')
            return
        if 'const' in schema and not same(value, schema['const']):
            yield Refused(file, at, f'must be {json.dumps(schema["const"])}')
        if 'enum' in schema and not any(same(value, entry) for entry in schema['enum']):
            yield Refused(file, at, f'must be one of {", ".join(map(json.dumps, schema["enum"]))}')
        if isinstance(value, str):
            yield from self._text(schema, value, file, at)
        elif isinstance(value, dict):
            yield from self._object(schema, home, value, file, at)
        elif isinstance(value, list):
            yield from self._array(schema, home, value, file, at)
        elif isinstance(value, (int, float)) and not isinstance(value, bool):
            if value < schema.get('minimum', value):
                yield Refused(file, at, f'must be at least {schema["minimum"]}')
            if value > schema.get('maximum', value):
                yield Refused(file, at, f'must be at most {schema["maximum"]}')
        for part in schema.get('allOf', ()):
            yield from self._check(part, home, value, file, at)
        if 'not' in schema and not any(self._check(schema['not'], home, value, file, at)):
            # Such a rule can say in words what it forbids. Its pattern would tell an author nothing.
            words = schema['not'].get('description')
            yield Refused(file, at, 'contains something that is not allowed' + (f': {words}' if words else ''))
        if 'oneOf' in schema:
            yield from self._one_of(schema['oneOf'], home, value, file, at)

    @staticmethod
    def _text(schema, value, file, at):
        if len(value) < schema.get('minLength', 0):
            yield Refused(file, at, f'must have at least {schema["minLength"]} characters')
        if len(value) > schema.get('maxLength', len(value)):
            yield Refused(file, at, f'must have at most {schema["maxLength"]} characters')
        # As in ECMAScript, $ is the end of the text and not the place before a final line break.
        if 'pattern' in schema and not re.search(schema['pattern'].replace('$', r'\Z'), value):
            yield Refused(file, at, f'must match {schema["pattern"]}')

    def _object(self, schema, home, value, file, at):
        for name in schema.get('required', ()):
            if name not in value:
                yield Refused(file, at, f'needs "{name}"')
        if len(value) < schema.get('minProperties', 0):
            yield Refused(file, at, f'must have at least {schema["minProperties"]} entries')
        if len(value) > schema.get('maxProperties', len(value)):
            yield Refused(file, at, f'must have at most {schema["maxProperties"]} entries')
        known, other = schema.get('properties', {}), schema.get('additionalProperties', True)
        for name, entry in value.items():
            place = pointer(at, name)
            if 'propertyNames' in schema and any(self._check(schema['propertyNames'], home, name, file, place)):
                yield Refused(file, place, f'"{name[:80]}" is not a valid name here')
            elif name in known:
                yield from self._check(known[name], home, entry, file, place)
            elif other is False:
                yield Refused(file, place, f'unknown entry "{name[:80]}"')
            else:
                yield from self._check(other, home, entry, file, place)

    def _array(self, schema, home, value, file, at):
        if len(value) < schema.get('minItems', 0):
            yield Refused(file, at, f'must have at least {schema["minItems"]} entries')
        if len(value) > schema.get('maxItems', len(value)):
            yield Refused(file, at, f'must have at most {schema["maxItems"]} entries')
        if schema.get('uniqueItems') and len({json.dumps(entry, sort_keys=True) for entry in value}) < len(value):
            yield Refused(file, at, 'has a repeated entry')
        first = schema.get('prefixItems', [])
        for index, entry in enumerate(value):
            rule = first[index] if index < len(first) else schema.get('items', True)
            yield from self._check(rule, home, entry, file, pointer(at, index))

    def _one_of(self, branches, home, value, file, at):
        """Report the errors of the branch that the author meant, or else of the one with the fewest, not that no branch matches."""
        left = [self._resolve(branch, home) for branch in branches]
        if isinstance(value, dict):
            for key in DISCRIMINATORS:
                names = [self._names(branch, key) for branch, _ in left]
                if key not in value or not any(names):
                    continue
                left = [branch for branch, known in zip(left, names) if any(same(value[key], name) for name in known or ())]
                if not left:
                    known = sorted({str(name) for entry in names for name in entry or ()})
                    yield Refused(file, pointer(at, key), f'must be one of {", ".join(known)}')
                    return
        typed = [branch for branch in left if 'type' not in branch[0] or any(is_type(value, name) for name in listed(branch[0], 'type'))]
        if not typed:
            yield Refused(file, at, f'must be {" or ".join(sorted({name for branch, _ in left for name in listed(branch, "type")}))}')
            return
        if len(typed) > 1 and isinstance(value, dict):
            typed = [branch for branch in typed if all(name in value for name in branch[0].get('required', ()))] or typed
        if len(typed) == 1:
            yield from self._check(*typed[0], value, file, at)
            return
        failures = [list(self._check(*branch, value, file, at)) for branch in typed]
        if failures.count([]) == 1:
            return
        nearest = [found for found in failures if len(found) == min(map(len, failures))]
        yield from nearest[0] if len(nearest) == 1 else [Refused(file, at, f'must have exactly one of its {len(branches)} forms')]

    @staticmethod
    def _names(branch, key):
        rule = branch.get('properties', {}).get(key, {})
        return [rule['const']] if 'const' in rule else rule.get('enum')
