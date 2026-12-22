#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
# SPDX-License-Identifier: AGPL-3.0-only
#
# This program is free software: you can redistribute it and/or modify
# it under the terms of the GNU Affero General Public License as
# published by the Free Software Foundation, version 3 of the License.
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
"""Readers of the print layouts of earlier forms. Each returns stamps: marks of reports.json with y measured from the top of the
page, and beside them the names that the converter needs to bind a mark to a question:

key      name of the stored value, or none for a caption, a line or a box
literal  text that was printed instead of the value
fill     colour of a box that was printed instead of the value
code     stored value for which the literal or the box was printed, unless the question is a yes/no question
right    greatest x of the text
"""
import json
import re

import defusedxml.ElementTree as ET

# Height of a line of the bundled sans face from ascent to descent, for a font of size 1.
LINE = 1.164
SYMBOLS = {'X': 'x', 'x': 'x', '\u2713': 'check', '\u2714': 'check', '\u2715': 'cross', '\u2716': 'cross'}
FACES = {'HELVETICA': 'sans', 'TIMES': 'serif', 'COURIER': 'mono', 'ZAPFDINGBATS': 'symbol'}


class Unreadable(Exception):
    """A layout has a directive that this reader does not know. Nothing is skipped silently."""


def number(text):
    value = float(text)
    return int(value) if value == int(value) else value


# ---- java.util.Properties

ESCAPES = {'t': '\t', 'n': '\n', 'r': '\r', 'f': '\f'}


def properties(path):
    """Entries in file order; the last declaration of a name wins, as in Java."""
    with open(path, encoding='latin-1', newline='') as file:
        natural = re.split('\r\n|\r|\n', file.read())
    entries, line = {}, ''
    for part in natural:
        part = part.lstrip(' \t\f')
        if not line and (not part or part[0] in '#!'):
            continue
        line += part
        if len(line) - len(line.rstrip('\\')) & 1:
            line = line[:-1]
            continue
        name, value = entry(line)
        entries.pop(name, None)
        entries[name] = value
        line = ''
    return entries


def entry(line):
    end = 0
    while end < len(line) and line[end] not in '=: \t\f':
        end += 2 if line[end] == '\\' else 1
    rest = re.sub(r'^[ \t\f]*[=:]?[ \t\f]*', '', line[end:])
    return unescaped(line[:end]), unescaped(rest)


def unescaped(text):
    return re.sub(r'\\(u[0-9a-fA-F]{4}|.)', lambda found: chr(int(found[1][1:], 16)) if len(found[1]) == 5 else ESCAPES.get(found[1], found[1]), text)


def face(name):
    """BaseFont.HELVETICA_OBLIQUE;bold"""
    base, _, style = name.partition(';')
    base = base.split('.')[-1].upper()
    family = next((value for prefix, value in FACES.items() if base.startswith(prefix)), None)
    if family is None:
        raise Unreadable(f'unknown font {name}')
    font = {'family': family}
    if 'BOLD' in base or 'bold' in style:
        font['bold'] = True
    if 'OBLIQUE' in base or 'ITALIC' in base or 'italic' in style:
        font['italic'] = True
    return font


def placed_face(name):
    """The font of a placement file. The old program knew three names and printed every other one, also Times, in Courier."""
    base, _, style = name.partition(';')
    if not base.startswith('BaseFont.'):
        raise Unreadable(f'unknown font {name}')
    return face(name if base in ('BaseFont.HELVETICA', 'BaseFont.HELVETICA_OBLIQUE', 'BaseFont.ZAPFDINGBATS') else 'COURIER;' + style)


def placement(path, height):
    """name = align, x, y, rotation, font, size [, literal | fit, right | _, right, bottom, leading]; y from the top.
    __$line = x1, y1, x2, y2, weight and __$rectangle = left, bottom, right, top, _; y from the bottom."""
    drawn, stamps = [], []
    for key, value in properties(path).items():
        part = [piece.strip() for piece in value.rstrip(', \t').split(',')]  # as in Java, empty parts at the end do not count
        if key.startswith('__$'):
            if len(part) != 5:
                raise Unreadable(f'{key}: {value}')
            x, y, x2, y2 = map(number, part[:4])
            if key.startswith('__$rectangle'):
                drawn.insert(0, {'kind': 'box', 'x': x, 'y': height - y2, 'width': x2 - x, 'height': y2 - y, 'fill': '#ffffff'})
            else:
                drawn.append({'kind': 'line', 'x': x, 'y': height - y, 'x2': x2, 'y2': height - y2, 'weight': number(part[4])})
            continue
        if len(part) not in (6, 7, 8, 10):
            if len(part) == 1:  # a setting of the page, not a place
                stamps.append({'key': key, 'setting': value})
                continue
            raise Unreadable(f'{key}: {value}')
        stamp = {'key': key, 'x': number(part[1]), 'y': number(part[2]), 'font': {**placed_face(part[4]), 'size': number(part[5])}}
        if part[0] not in ('left', 'center', 'right'):
            raise Unreadable(f'{key}: {value}')
        if part[0] != 'left':
            stamp['align'] = part[0]
        if number(part[3]):
            stamp['rotate'] = number(part[3])
        if len(part) == 7:
            stamp['literal'] = part[6]
        elif len(part) == 8:
            stamp['right'] = number(part[7])
        elif len(part) == 10:
            # The first baseline is one leading below the top edge, and the last one may stand on the bottom edge.
            stamp.update(right=number(part[7]), bottom=number(part[8]), leading=number(part[9]))
        stamps.append(stamp)
    return drawn, stamps


# ---- print.json with baselines (format 1, "pdf-overlay")

def overlay(path, page):
    stamps = []
    for item in read(path)['pages'][page - 1]['placements']:
        known = {'field', 'x', 'y', 'font', 'fontSize', 'italic', 'rotation', 'align', 'endX', 'endY', 'lineHeight', 'mark'}
        if set(item) - known:
            raise Unreadable(f'{item["field"]}: {sorted(set(item) - known)}')
        stamp = {'key': item['field'], 'x': item['x'], 'y': item['y'], 'font': {**face(item['font']), 'size': item['fontSize']}}
        if item.get('italic'):
            stamp['font']['italic'] = True
        if item['align'] != 'left':
            stamp['align'] = {'centre': 'center'}.get(item['align'], item['align'])
        if item.get('rotation'):
            stamp['rotate'] = item['rotation']
        if 'mark' in item:
            stamp['literal'] = {'check': '\u2713', 'cross': '\u2715'}.get(item['mark'], item['mark'])
        if 'endX' in item:
            # y is the bottom of the box and endY its top.
            stamp.update(y=item['endY'], right=item['endX'], bottom=item['y'], leading=item['lineHeight'])
        stamps.append(stamp)
    return [], stamps


# ---- print.json with boxes

def boxes(path, page):
    """Text shrinks into its box line by line, 1.2 times its size apart; a mark is drawn when all its flags are set."""
    stamps = []
    for item in read(path)['pages'][page - 1]['placements']:
        place = {'x': item['x'], 'y': item['y'], 'width': item['width'], 'height': item['height']}
        if item['kind'] == 'text':
            stamps.append({'key': item['field'], **place, 'anchor': 'top', 'wrap': True, 'font': {'family': 'sans', 'size': number(item['fontSize'])}})
        elif item['kind'] == 'mark':
            for literal, name in (('\u2713', 'check'), ('\u2715', 'cross')):
                stamps.append({'key': '+'.join(item[name]), 'flags': item[name], 'literal': literal, **place})
        else:
            raise Unreadable(f'kind {item["kind"]}')
    return [], stamps


def read(path):
    with open(path, encoding='utf-8') as file:
        return json.load(file)


# ---- JasperReports 7

TOKEN = re.compile(r'\s*(?:\$P\{(?P<parameter>\w+)\}|"(?P<text>(?:[^"\\]|\\.)*)"|(?P<number>\d+)|(?P<word>[A-Za-z]\w*(?:\.\w+)*)|(?P<sign>&&|\|\||[()?:+>.,]))')


class Expression:
    """The few Java expressions that the templates use, as an expression of reports.json."""

    def __init__(self, source):
        self.tokens, at = [], 0
        source = source.strip()
        while at < len(source):
            found = TOKEN.match(source, at)
            if not found:
                raise Unreadable(f'expression {source[at:at + 40]}')
            self.tokens.append((found.lastgroup, found[found.lastgroup]))
            at = found.end()
        self.tokens.append((None, None))
        self.at = 0

    @staticmethod
    def read(source):
        reader = Expression(source)
        value = reader.choice()
        if reader.tokens[reader.at][0]:
            raise Unreadable(f'expression {source}')
        return value

    def take(self, sign):
        if self.tokens[self.at] != ('sign', sign):
            return False
        self.at += 1
        return True

    def expect(self, sign):
        if not self.take(sign):
            raise Unreadable(f'{sign} expected in an expression')

    def choice(self):
        test = self.all()
        if not self.take('?'):
            return test
        yes = self.choice()
        self.expect(':')
        no = self.choice()
        return choice(test, yes, no)

    def all(self):
        terms = [self.compared()]
        while self.take('&&'):
            terms.append(self.compared())
        return terms[0] if len(terms) == 1 else {'and': terms}

    def compared(self):
        left = self.joined()
        return {'gt': [left, self.joined()]} if self.take('>') else left

    def joined(self):
        parts = [self.value()]
        while self.take('+'):
            parts.append(self.value())
        return parts[0] if len(parts) == 1 else {'concat': parts}

    def value(self):
        kind, text = self.tokens[self.at]
        self.at += 1
        if (kind, text) == ('sign', '('):
            inner = self.choice()
            self.expect(')')
            return inner
        if kind == 'number':
            return int(text)
        if kind == 'text':
            return unescaped(text)
        if kind == 'word':
            self.expect('(')
            argument = self.choice()
            self.expect(')')
            tests = {'StringUtils.isBlank': 'missing', 'StringUtils.isNotBlank': 'answered', 'StringUtils.length': 'length'}
            if text not in tests:
                raise Unreadable(f'method {text}')
            return {tests[text]: argument}
        if kind != 'parameter':
            raise Unreadable('value expected in an expression')
        value = {'item': text}
        if self.take('.'):
            if self.tokens[self.at] != ('word', 'equals'):
                raise Unreadable('only equals is known for a parameter')
            self.at += 1
            self.expect('(')
            value = {'eq': [value, self.choice()]}
            self.expect(')')
        return value


def choice(test, yes, no):
    """A chain of comparisons of one value with constants becomes a table."""
    if 'eq' in test and isinstance(test['eq'][1], str) and isinstance(yes, str):
        subject, code = test['eq']
        if no == subject:
            return {'map': [subject, {code: yes}, subject]}
        if isinstance(no, dict) and 'map' in no and no['map'][0] == subject:
            return {'map': [subject, {code: yes, **no['map'][1]}, *no['map'][2:]]}
    if yes == '' and 'missing' in test:
        return {'if': [{'answered': test['missing']}, no, None]}
    return {'if': [test, yes or None, no or None]}


def template(path, _page):
    """Elements of the page header and of the bands lie below each other; a box that would grow keeps its height."""
    root = ET.parse(path, forbid_dtd=True).getroot()
    stamps, drawn, top = [], [], 0
    for section in root:
        name = section.tag.split('}')[-1]
        if name in ('property', 'import', 'query', 'parameter', 'field', 'variable'):
            continue
        if name not in ('background', 'pageHeader', 'detail'):
            raise Unreadable(f'section {name}')
        for band in section.findall('band') if name == 'detail' else [section]:
            when = band.findtext('printWhenExpression')
            for element in band.findall('element'):
                shape(element, top, drawn, stamps, Expression.read(when) if when else None)
            if name != 'background':
                top += int(band.get('height'))
    return drawn, stamps


def shape(element, top, drawn, stamps, shown):
    """shown is the condition of the band, or None."""
    kind = element.get('kind')
    x, y, width, height = (int(element.get(name)) for name in ('x', 'y', 'width', 'height'))
    y += top
    if kind == 'image':
        return
    if kind == 'line':
        pen = element.find('pen')
        drawn.append({'kind': 'line', **({'when': shown} if shown else {}), 'x': x, 'y': y, 'x2': x + width, 'y2': y, 'weight': number(pen.get('lineWidth', '1') if pen is not None else '1')})
        return
    paragraph = element.find('paragraph')
    left, right = (int(paragraph.get(name, '0')) if paragraph is not None else 0 for name in ('leftIndent', 'rightIndent'))
    align = {'Justified': 'Left'}.get(element.get('hTextAlign', 'Left'), element.get('hTextAlign', 'Left')).lower()
    size = number(element.get('fontSize', '10'))
    place = {'x': {'left': x + left, 'center': (2 * x + left + width - right) / 2, 'right': x + width - right}[align], 'width': width - left - right,
             'height': height, 'wrap': True, 'leading': round(size * LINE, 2), 'font': {'family': 'sans', 'size': size}}
    middle = element.get('vTextAlign', 'Top') == 'Middle'
    place.update(anchor='middle' if middle else 'top', y=y + height / 2 if middle else y)
    if align != 'left':
        place['align'] = align
    if element.get('bold') == 'true':
        place['font']['bold'] = True
    if kind == 'staticText':
        stamps.append({'key': None, 'text': element.findtext('text'), **({'when': shown} if shown else {}), **place})
        return
    if kind != 'textField':
        raise Unreadable(f'element {kind}')
    when = element.findtext('printWhenExpression')
    when = Expression.read(when) if when else shown
    if element.find('expression') is None:
        # A box to tick: nothing but its background, drawn when the test holds.
        if element.get('mode') != 'Opaque' or not when or 'eq' not in when:
            raise Unreadable('a field without an expression')
        stamps.append({'key': when['eq'][0]['item'], 'fill': element.get('backcolor'), 'code': when['eq'][1], 'x': x, 'y': y, 'width': width, 'height': height})
        return
    value = Expression.read(element.findtext('expression'))
    if isinstance(value, str) and when and 'eq' in when:
        stamps.append({'key': when['eq'][0]['item'], 'literal': value, 'code': when['eq'][1], **place})
        return
    stamp = {'key': value['item'] if set(value) == {'item'} else None, 'value': value, **place}
    if when:
        stamp['when'] = when
    if element.get('textAdjust') == 'ScaleFont':
        stamp['minSize'] = 6
    stamps.append(stamp)


READERS = {'placement': placement, 'overlay': overlay, 'boxes': boxes, 'template': template}
