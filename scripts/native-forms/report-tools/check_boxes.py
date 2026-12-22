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
# https://github.com/carlos-emr/carlos
"""Checks that every printed box takes its ordinary answers: python3 check_boxes.py [--reasons FILE] [--unknown] PACKAGE_DIRECTORY…

An answer that does not fit is printed on the added page, and the form shows a letter in its place. That is for unusual answers: a birth
weight, a blood pressure or a word of the form's own list has to be readable on the form itself, at 5.5 points or more. The question
decides what is ordinary: the words of its choices, suggestions and dialogs, and otherwise the first entry of ORDINARY that fits its text.
The check also reports a box that reaches over a ruled line or a printed word beside it, and an answer that covers a caption of the package.

--reasons   {"PACKAGE_DIRECTORY_NAME": {"regular expression of questions": "why the box stays as it is"}}
--unknown   also lists the boxes whose question fits no entry, with their width, for a person to judge

The exit status is 1 when a box without a reason is left. Needs pdftoppm and pdftotext, Pillow, and the DejaVu and Liberation fonts.
"""
import functools
import json
import re
import sys
from pathlib import Path

from PIL import ImageFont

sys.path.insert(0, str(Path(__file__).resolve().parent))
from printed_columns import Paper, asset  # noqa: E402

READABLE, STEP = 5.5, .25  # points
OVER = 1.5  # points that a box may reach over a line
CAPITAL = .72  # height of a capital letter
COVERS = .3, 1  # points that an answer may reach into a caption, sideways and up or down
DATES = ['31/12/2026', '2026-12-31']
ORDINARY = [(re.compile(pattern, re.IGNORECASE), values) for pattern, values in (
    (r'\b(tele)?phone|\bfax\b|\btel\b', ['604-555-0199 x1234']),
    (r'\be-?mail', ['fake.patient@example.org']),
    (r'postal code', ['V6T 1Z4']),
    (r'health (card |care )?number|\bPHN\b|\bHIN\b', ['9123 456 789']),
    (r'blood pressure|\bBP\b', ['120/80', '160/110']),
    (r'birth ?weight', ['3.500', '10.25', '7.5 lbs']),
    (r'\bweight\b|\bwt\b', ['102.5']),
    (r'\bBMI\b|body mass', ['32.45']),
    (r': days$', ['6']),
    (r': weeks$', ['38+4']),  # the paper has the word
    (r'\bgest|\bweeks\b|\bwks\b|\bGA\b', ['38+4', '38w+4', '38 wks']),
    (r'\burine\b', ['++++']),
    (r'length of stay', ['120']),
    (r'fundal|\bheight\b|\blength\b|circumference|\bht\b', ['102.5']),
    (r'signature', ['Jacqueline Vandenberg']),
    (r'\bage\b', ['38']),
    (r'\btime\b|\bhours?\b', ['23:59']),
    (r'\bday/month/year\b', DATES),
    (r'\bday$', ['31']),
    (r'\bmonth$', ['12']),
    (r'\byear$', ['2026']),
    (r'\bdates?\b|\bwhen\b|\bLMP\b|\bEDD\b', DATES),
    (r'\bvaccin', ['Meningococcal']),
    (r'surname|last name', ['FAKE-Vandenberg']),
    (r'(given|first) name', ['Jacqueline']),
    (r'\bname\b|physician|midwife|doctor|provider|signed', ['Jacqueline Vandenberg']),
    (r'\b(number|total|score|count)\b', ['100']),
)]
FACES = {'sans': ('DejaVuSans.ttf', 'DejaVuSans-Bold.ttf'), 'serif': ('DejaVuSerif.ttf', 'DejaVuSerif-Bold.ttf'), 'mono': ('LiberationMono-Regular.ttf', 'LiberationMono-Bold.ttf')}


@functools.cache
def face(family, bold):
    bundled = Path(__file__).resolve().parents[3] / 'src/main/resources/fonts/liberation' / FACES[family][bold]
    return ImageFont.truetype(str(bundled) if bundled.exists() else FACES[family][bold], 1000)


class Package:
    def __init__(self, folder):
        self.folder, self.name = folder, folder.resolve().name
        self.questions, self.words = {}, {}
        for name in ('form', 'behaviour', 'layout', 'reports'):
            file = folder / f'{name}.json'
            setattr(self, name, json.loads(file.read_text(encoding='utf-8')) if file.exists() else {})
        self.collect(self.form)
        self.lists()

    def collect(self, node):
        if isinstance(node, dict):
            if isinstance(node.get('id'), str) and isinstance(node.get('type'), str):
                self.questions[node['id']] = node
            for value in node.values():
                self.collect(value)
        elif isinstance(node, list):
            for value in node:
                self.collect(value)

    def lists(self):
        """The words that a question offers: its own options, the suggestions of its field, and the choices of the dialogs that write to it."""
        for name, question in self.questions.items():
            self.offer(name, question.get('options', []), ('display', 'text', 'label', 'code'))
        for name, field in self.layout.get('fields', {}).items():
            if isinstance(field, dict):
                self.offer(name, field.get('suggestions', []), ('value',))
        commands = {name: [step['options'] for step in walk(command, 'do', 'choose') if isinstance(step.get('options'), list)] for name, command in self.behaviour.get('commands', {}).items()}
        for call in walk(self.behaviour, 'command'):
            command = call['command'] if isinstance(call['command'], dict) else {'name': call['command']}
            targets = [value for value in command.get('with', {}).values() if isinstance(value, str) and value in self.questions]
            for options in commands.get(command.get('name'), []):
                for target in targets:
                    self.offer(target, options, ('value',))

    def offer(self, question, options, names):
        for option in options:
            word = option if isinstance(option, str) else next((option[name] for name in names if isinstance(option.get(name), str)), '')
            if word:
                self.words.setdefault(question, {})[word if isinstance(option, str) else option.get('code', option.get('value', word))] = word

    def ordinary(self, name):
        """What somebody usually answers, or None when nothing is known about it."""
        question = self.questions.get(name, {})
        kind = question.get('type', 'string')
        if name in self.words and kind == 'choice':
            return list(self.words[name])
        offered = list(self.words.get(name, {}).values())  # a suggestion is not the only answer to a question for a text
        if kind == 'date':
            return offered + ['2026-12-31']
        if kind == 'decimal':
            return offered + ['102.5']
        if kind in ('boolean', 'text'):
            return offered
        text = question.get('text')
        text = text if isinstance(text, str) else re.sub(r'(?<=[a-z])(?=[A-Z])|_|(?<=\D)(?=\d)', ' ', name)
        values = next((values for pattern, values in ORDINARY if pattern.search(text)), None)
        longest = question.get('maxLength', 1000)
        return offered + [value for value in values or [] if len(value) <= longest] or None  # nobody can type more

    def texts(self, value):
        """What an expression prints for ordinary answers; None in the list stands for an answer of which nothing is known."""
        if isinstance(value, (str, int, float)):
            return [str(value)]
        if not isinstance(value, dict) or not value:
            return []
        rule, parts = next(iter(value.items()))
        if rule == 'item':
            known = self.ordinary(parts)
            return [None] if known is None else known
        parts = parts if isinstance(parts, list) else [parts]
        if rule == 'format':
            return [re.sub('y+', '2026', parts[1]).replace('MM', '12').replace('dd', '31')]
        if rule == 'if':
            return [text for part in parts[1:] for text in self.texts(part)]
        if rule == 'first':
            return [text for part in parts for text in self.texts(part)]
        if rule == 'map':
            return list(parts[1].values())
        if rule in ('concat', 'join'):
            between, parts = (parts[0], parts[1:]) if rule == 'join' else ('', parts)
            known = [[text for text in self.texts(part) if text is not None] for part in parts]
            return [between.join(max(texts, key=len) for texts in known if texts)]
        if rule in ('text', 'trim', 'upper', 'lower', 'number'):
            return self.texts(parts[0])
        return ['102.5'] if rule == 'round' else [None]


def walk(node, key, value=None):
    if isinstance(node, dict):
        if key in node and value in (None, node[key]):
            yield node
        for child in node.values():
            yield from walk(child, key, value)
    elif isinstance(node, list):
        for child in node:
            yield from walk(child, key, value)


class Box:
    """One text of a sheet. All sizes are in points of the paper."""

    def __init__(self, report, mark, scale, size):
        wide, self.tall = size
        self.scale, self.fromBottom = scale, report.get('origin', 'top') == 'bottom'
        font = {**report.get('font', {}), **mark.get('font', {})}
        self.mark = mark
        self.face = face(font.get('family', 'sans'), bool(font.get('bold')))
        self.size = font.get('size', 10) * scale
        self.smallest = mark.get('minSize', font.get('size', 10)) * scale
        x, align = mark['x'] * scale, mark.get('align', 'left')
        room = {'left': wide - x, 'center': 2 * min(x, wide - x), 'right': x}[align]
        self.width = mark['width'] * scale if 'width' in mark else room
        self.height = mark['height'] * scale if 'height' in mark else float('inf')
        self.leading = mark.get('leading', font.get('size', 10)) * scale

    def fits(self, text, size):
        wide = self.width / size
        lines = [line for part in text.splitlines() for line in self.wrapped(part, wide)] if self.mark.get('wrap') else [text]
        ascent, descent = self.face.getmetrics()
        tall = (ascent + descent) / 1000 * size + self.leading * size / self.size * (len(lines) - 1)
        return max(map(self.long, lines), default=0) <= wide + .01 and tall <= self.height + .01

    def long(self, text):
        return self.face.getlength(text, features=['-kern', '-liga']) / 1000

    def wrapped(self, text, wide):
        lines, line = [], ''
        for word in re.findall(r'.+?(?:\s+|(?<=\w[-\u2010])(?=\w)|$)', text):
            if line and self.long((line + word).rstrip()) > wide:
                lines.append(line.rstrip())
                line = ''
            line += word
        return [*lines, line.rstrip()]

    def area(self, text, size):
        """Where the first line of a text stands: left, right, top and bottom in points from the upper left corner."""
        wide, x, down = self.long(text.split('\n')[0]) * size, self.mark['x'] * self.scale, self.mark['y'] * self.scale
        if self.fromBottom:
            down = self.tall - down
        base = down + (self.face.getmetrics()[0] / 1000 * size if self.mark.get('anchor') == 'top' else 0)
        left = x - {'left': 0, 'center': .5, 'right': 1}[self.mark.get('align', 'left')] * wide
        return left, left + wide, base - CAPITAL * size, base

    def largest(self, text):
        """The size at which the engine prints the text on the form, or None."""
        size = self.size
        while not self.fits(text, size):
            if size <= self.smallest:
                return None
            size = max(size - STEP, self.smallest)
        return size


def sheets(package):
    for name, report in package.reports.get('reports', {}).items():
        for sheet in report['sheets']:
            marks = [mark for mark in sheet.get('marks', []) if mark['kind'] == 'text' and 'rotate' not in mark]
            if marks:
                yield name, report, sheet, marks


def paper(package, report, sheet):
    """The printed page and the points of one unit of its marks."""
    background = sheet.get('background')
    if not background:
        return None, 1
    file = asset(package.folder, background['asset'])
    if report.get('unit') == 'px':
        found = Paper(file, background.get('page', 1), *background.get('size', (None, None)), sheet['size'][0])
        return found, sheet['size'][0] / found.width
    return Paper(file, background.get('page', 1), *sheet['size']), 1


def covered(box, sizes, captions):
    """The caption that an ordinary answer would be printed over, and how far."""
    for text, size in sizes.items():
        left, right, top, bottom = box.area(text, size or box.smallest)
        for caption in captions:
            words = caption.mark['text']
            from_, to, high, low = caption.area(words, caption.size)
            over = min(right, to) - max(left, from_)
            if over > COVERS[0] and min(bottom, low) - max(top, high) > COVERS[1]:
                return f'reaches {over:.1f} pt over the words "{words}"'
    return None


def check(package):
    """Yields (question, place and complaint, whether it is a fault) for each box."""
    for name, report, sheet, marks in sheets(package):
        art, scale = paper(package, report, sheet)
        if art:
            art.draw([mark for mark in sheet['marks'] if mark['kind'] in ('line', 'box')])
        captions = [Box(report, mark, scale, sheet['size']) for mark in sheet['marks'] if mark['kind'] == 'caption' and isinstance(mark['text'], str) and not mark.keys() & {'rotate', 'when'}]
        for mark in marks:
            box = Box(report, mark, scale, sheet['size'])
            question = mark['value'].get('item') if isinstance(mark['value'], dict) else None
            question = question if isinstance(question, str) else ', '.join(sorted({found['item'] for found in walk(mark['value'], 'item') if isinstance(found['item'], str)}))
            place = f'{name}/{sheet["id"]} {question} at {mark["x"]:g},{mark["y"]:g} width {round(box.width / scale, 1):g}'
            texts = package.texts(mark['value'])
            if None in texts:
                yield question, f'{place} ({package.questions.get(question, {}).get("text", "")}) has no ordinary answer', False
            texts = list(filter(None, dict.fromkeys(texts)))
            sizes = {text: box.largest(text) for text in texts}
            bad = {text: size for text, size in sizes.items() if size is None or size < min(READABLE, box.size) - .01}
            words = covered(box, sizes, captions)
            if words:
                yield question, f'{place} {words}', True
            beside = art and report.get('origin', 'top') == 'top' and mark.get('anchor', 'baseline') == 'baseline'
            low, high = art.column(mark['x'], mark['y'], box.size / scale) if beside else (float('-inf'), float('inf'))
            free = f'; the paper is free from {low:.1f} to {high:.1f}' if beside else ''
            if bad:
                small, none = ([text for text, size in bad.items() if bool(size) == fits] for fits in (True, False))
                said = [f'does not take {json.dumps(none, ensure_ascii=False)[1:-1]}'] if none else []
                said += [f'takes "{text}" only at {bad[text]:.2f} pt' for text in small]
                yield question, f'{place} {", ".join(said)}{free}', True
            if beside:
                wide = box.width if 'width' in mark else max((box.long(line) * box.size for text in texts for line in text.splitlines()), default=0)
                left = mark['x'] - {'left': 0, 'center': .5, 'right': 1}[mark.get('align', 'left')] * wide / scale
                over = max(low - left, left + wide / scale - high) * scale
                if wide and over > OVER:
                    yield question, f'{place} reaches {over:.1f} pt over what is printed beside it{free}', True


def main(arguments):
    unknown, reasons = '--unknown' in arguments, {}
    arguments = [argument for argument in arguments if argument != '--unknown']
    if '--reasons' in arguments:
        at = arguments.index('--reasons')
        reasons = json.loads(Path(arguments[at + 1]).read_text(encoding='utf-8'))
        del arguments[at:at + 2]
    if not arguments:
        sys.exit(__doc__)
    left = 0
    for folder in arguments:
        package = Package(Path(folder))
        own, used, wrong, blind, alike = reasons.get(package.name, {}), set(), 0, 0, {}
        for question, words, fault in check(package):
            blind += not fault
            pattern = next((pattern for pattern in own if re.fullmatch(pattern, question)), None) if fault else None
            if fault:
                used.add(pattern)
                wrong += pattern is None
            if pattern is None and (fault or unknown):
                # The rows of a table have the same fault: the first one is enough to see it.
                alike.setdefault((fault, re.sub(r'\d+', '#', re.sub(r' at \S+| from \S+ to \S+', '', words))), []).append(words)
        for (fault, _), all_ in alike.items():
            print('   ' if fault else '  ?', all_[0] + (f' (and {len(all_) - 1} like it)' if len(all_) > 1 else ''))
        for pattern in own.keys() - used:
            wrong += 1
            print(f'    nothing is wrong with {pattern}, which has a reason')
        boxes = sum(len(marks) for *_, marks in sheets(package))
        print(f'{package.name}: {boxes} boxes, {wrong} to change, {len(used - {None})} reasons, {blind} without an ordinary answer')
        left += wrong
    return left == 0


if __name__ == '__main__':
    sys.exit(0 if main(sys.argv[1:]) else 1)
