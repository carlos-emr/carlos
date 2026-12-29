#!/usr/bin/env python3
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
# https://github.com/carlos-emr/carlos
"""Checks that every printed box takes its ordinary answers: python3 check_boxes.py [--reasons FILE] [--unknown] PACKAGE_DIRECTORY…

An answer that does not fit is printed on the added page, and the form shows a letter in its place. That is for unusual answers: a birth
weight, a blood pressure or a word of the form's own list has to be readable on the form itself, at 5.5 points or more. The question
decides what is ordinary: the words of its choices, suggestions and dialogs, and otherwise the first entry of ORDINARY that fits its text.
Each finding is of one kind:

size        an ordinary answer goes to the added page, or is printed too small to read
column      the box reaches over a ruled line or a printed word of the paper beside it
ink         the box reaches over letters that only the picture of the paper shows, because the art has no words for them, or out of the
            ruled frame of the form; or a text begins on something that is printed
word        an ordinary answer covers a word that the package prints
neighbour   the box reaches into the box of another answer, or over a place for a tick
edge        the box reaches beyond the paper, or into the margin that printers cannot reach

--reasons   {"PACKAGE_DIRECTORY_NAME": {"KIND": {"regular expression of questions": "why it stays as it is"}}}
            A reason holds for its kind alone. One that nothing is wrong with is a fault itself, and so is, in a run over several
            packages, one for a package that is not among them.
--unknown   also lists the boxes whose question fits no entry, with their width, for a person to judge

The exit status is 0 when every finding has a reason and every reason a finding, otherwise 1. Needs pdftoppm and pdftotext, Pillow, and the DejaVu and Liberation fonts.
"""
import functools
import json
import re
import sys
from pathlib import Path

from PIL import ImageFont

sys.path.insert(0, str(Path(__file__).resolve().parent))
from printed_columns import CAPITAL, Paper, asset  # noqa: E402

READABLE, STEP = 5.5, .25  # points
OVER = 1.5  # points that a box may reach over a line
COVERS = .3, 1  # points that an answer may reach into a caption, sideways and up or down
CROSSES = 1.5, 1  # points that a box may reach into the next one, sideways and up or down
MARGIN = 6  # points at the edge that printers leave white
BEGINS = 1.2  # points at the edge of a box where a ruled line cuts the first letter
TICK, TICK_BOX = .75, 16  # width of a tick as a part of its size, and points of the largest box to tick
KINDS = 'size', 'column', 'ink', 'word', 'neighbour', 'edge'
DATES = ['31/12/2026', '2026-12-31']
NOTE = 'Hypertension'  # a text of several lines can be anything, but one word has to fit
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
        if kind == 'boolean':
            return offered
        if kind == 'text':
            return offered + [NOTE]
        text = question.get('text')
        text = text if isinstance(text, str) else re.sub(r'(?<=[a-z])(?=[A-Z])|_|(?<=\D)(?=\d)', ' ', name)
        values = next((values for pattern, values in ORDINARY if pattern.search(text)), None)
        longest = question.get('maxLength', 1000)
        return offered + [value for value in values or [] if len(value) <= longest] or None  # nobody can type more

    def closed(self, value):
        """Whether the ordinary answers are all that an expression can print, because the form gives the words."""
        if not isinstance(value, dict) or not value:
            return True
        rule, parts = next(iter(value.items()))
        if rule == 'item':
            return self.questions.get(parts, {}).get('type') in ('choice', 'date', 'boolean')
        if rule in ('map', 'format'):
            return True
        parts = parts if isinstance(parts, list) else [parts]
        return rule in ('if', 'first', 'concat', 'join') and all(map(self.closed, parts[1:] if rule in ('if', 'join') else parts))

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


def upwards(report):
    """Whether the report measures from the lower edge, which the engine does when nothing is said."""
    return report.get('origin', 'bottom') == 'bottom'


class Box:
    """One text of a sheet. All sizes are in points of the paper."""

    def __init__(self, report, mark, scale, size):
        wide, self.tall = size
        self.scale, self.fromBottom = scale, upwards(report)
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
        lines = [line for part in text.splitlines() for line in self.wrapped(part, wide)] if self.mark.get('wrap', 'height' in self.mark) else [text]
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
        return self.place(self.long(text.split('\n')[0]) * size, size)

    def place(self, wide, size, high=None):
        """The same for the letters in a box of this width, and of this height when it is not for one line."""
        x, down = self.mark['x'] * self.scale, self.mark['y'] * self.scale
        if self.fromBottom:
            down = self.tall - down
        ascent, descent = (part / 1000 * size for part in self.face.getmetrics())
        high = high or ascent + descent
        top = down - {'top': 0, 'middle': high / 2, 'bottom': high}.get(self.mark.get('anchor'), ascent)
        left = x - {'left': 0, 'center': .5, 'right': 1}[self.mark.get('align', 'left')] * wide
        return left, left + wide, top + ascent - CAPITAL * size, top + high - descent

    def whole(self, texts, closed):
        """The box itself. Without a width, or when nothing else can stand in it, only as much of it as the longest ordinary answer needs."""
        needed = max((self.long(line) * self.size for text in texts for line in text.splitlines()), default=0)
        wide = needed if 'width' not in self.mark else min(needed, self.width) if closed else self.width
        return self.place(wide, self.size, self.height if 'height' in self.mark else None)

    @functools.cached_property
    def lines(self):
        """The base line of each line that the box has room for, from the upper edge of the paper."""
        ascent, descent = (part / 1000 * self.size for part in self.face.getmetrics())
        several = self.mark.get('wrap', 'height' in self.mark) and self.height < float('inf')
        most = max(1, 1 + int((self.height + .01 - ascent - descent) / self.leading)) if several else 1
        found = set()
        for count in {1, most}:
            first = self.place(0, self.size, ascent + descent + self.leading * (count - 1))[2] + CAPITAL * self.size
            found |= {round(first + self.leading * line, 2) for line in range(count)}
        return sorted(found)

    def largest(self, text):
        """The size at which the engine prints the text on the form, or None."""
        size = self.size
        while not self.fits(text, size):
            if size <= self.smallest:
                return None
            size = max(size - STEP, self.smallest)
        return size


def flat(marks):
    """The marks of a sheet, and those of its tables as they stand in the first row."""
    return [inner for mark in marks for inner in (flat(mark['marks']) if mark['kind'] == 'rows' else [mark])]


def sheets(package):
    for name, report in package.reports.get('reports', {}).items():
        for sheet in report['sheets']:
            sheet = {**sheet, 'marks': flat(sheet.get('marks', []))}
            marks = [mark for mark in sheet['marks'] if mark['kind'] == 'text' and 'rotate' not in mark]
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


def tick(report, mark, scale, size):
    """The place of a tick or of a small box, like the box of an answer."""
    up = upwards(report)
    if mark['kind'] == 'box':
        left, wide, high = (mark[name] * scale for name in ('x', 'width', 'height'))
        top = size[1] - mark['y'] * scale - high if up else mark['y'] * scale
        return left, left + wide, top, top + high
    own = mark.get('size', 10) * scale
    x, down, wide = mark['x'] * scale, mark['y'] * scale, own * TICK
    down = size[1] - down if up else down
    left = x - {'left': 0, 'center': .5, 'right': 1}[mark.get('align', 'left')] * wide
    top = down - {'top': 0, 'middle': .5}.get(mark.get('anchor'), 1) * CAPITAL * own
    return left, left + wide, top, top + CAPITAL * own


def crossed(own, others):
    """The next answer or tick that a box reaches into, and how far."""
    found = [(min(own[1], place[1]) - max(own[0], place[0]), name) for name, place in others if min(own[3], place[3]) - max(own[2], place[2]) > CROSSES[1]]
    over, name = max(found, default=(0, ''))
    return f'reaches {over:.1f} pt into {name}' if over > CROSSES[0] else None


def beyond(own, size):
    """How far a box reaches into the white margin or off the paper."""
    over = max(MARGIN - own[0], own[1] - size[0] + MARGIN, MARGIN - own[2], own[3] - size[1] + MARGIN)
    if over <= 0:
        return None
    return f'reaches {over - MARGIN:.1f} pt beyond the paper' if over > MARGIN else f'ends {MARGIN - over:.1f} pt from the edge of the paper'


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


def between(art, box, scale, drawn):
    """What the paper leaves free to the left and to the right, in its own unit, at the height of each line of the box."""
    free = [art.column(box.mark['x'], line / scale, box.size / scale, box.mark.get('align', 'left'), drawn) for line in box.lines]
    return max(low for low, _ in free), min(high for _, high in free)


def begins(art, box, scale):
    """What is printed at the place where a line of the box begins, ends or has its middle."""
    x, align, size = box.mark['x'], box.mark.get('align', 'left'), box.size / scale
    for line in box.lines:
        on = art.under(x, line / scale, size, align)
        if on:
            return f'stands on printed letters from {on[0]:.1f} to {on[1]:.1f}'
        for left, right in art.lines(line / scale, size) if align != 'center' else ():
            if (left < x + BEGINS / scale and right > x) if align == 'left' else (left < x and right > x - BEGINS / scale):
                return f'{"begins" if align == "left" else "ends"} on the ruled line at {left:.1f} to {right:.1f}'
    return None


def names(mark):
    """The questions that a mark prints."""
    value = mark.get('value', mark.get('when'))
    found = {found['item'] for found in walk(value, 'item') if isinstance(found['item'], str)}
    return ', '.join(sorted(found or {f'{found["var"]}.{found["field"]}' for found in walk(value, 'var') if 'field' in found}))


def check(package):
    """Yields (question, kind, place, complaint) for each box; the kind is None when only nothing is known about its answers."""
    for name, report, sheet, marks in sheets(package):
        art, scale = paper(package, report, sheet)
        if art:
            art.draw([mark for mark in sheet['marks'] if mark['kind'] in ('line', 'box')])
        captions = [Box(report, mark, scale, sheet['size']) for mark in sheet['marks'] if mark['kind'] == 'caption' and isinstance(mark['text'], str) and not mark.keys() & {'rotate', 'when'}]
        boxes = []
        for mark in marks:
            box = Box(report, mark, scale, sheet['size'])
            texts = package.texts(mark['value'])
            known = list(filter(None, dict.fromkeys(texts)))
            boxes.append((mark, box, names(mark), None in texts, known, box.whole(known, package.closed(mark['value']))))
        small = [mark for mark in sheet['marks'] if mark['kind'] == 'mark' or mark['kind'] == 'box' and max(mark['width'], mark['height']) * scale <= TICK_BOX and mark.get('fill') != '#ffffff']
        ticks = [(names(mark), tick(report, mark, scale, sheet['size'])) for mark in small]
        for at, (mark, box, question, unknown, texts, whole) in enumerate(boxes):
            place = f'{name}/{sheet["id"]} {question} at {mark["x"]:g},{mark["y"]:g} width {round(box.width / scale, 1):g}'
            if unknown:
                yield question, None, place, f'({package.questions.get(question, {}).get("text", "")}) has no ordinary answer'
            sizes = {text: box.largest(text) for text in texts}
            bad = {text: size for text, size in sizes.items() if size is None or size < min(READABLE, box.size) - .01}
            words = covered(box, sizes, captions)
            if words:
                yield question, 'word', place, words
            low, high = between(art, box, scale, False) if art else (float('-inf'), float('inf'))
            first, last = between(art, box, scale, True) if art else (low, high)
            free = f'; the paper is free from {first:.1f} to {last:.1f}' if art else ''
            if bad:
                small, none = ([text for text, size in bad.items() if bool(size) == fits] for fits in (True, False))
                said = [f'does not take {json.dumps(none, ensure_ascii=False)[1:-1]}'] if none else []
                said += [f'takes "{text}" only at {bad[text]:.2f} pt' for text in small]
                yield question, 'size', place, f'{", ".join(said)}{free}'
            if art and whole[1] > whole[0]:
                over, more = (max(left * scale - whole[0], whole[1] - right * scale) for left, right in ((low, high), (first, last)))
                if over > OVER:
                    yield question, 'column', place, f'reaches {over:.1f} pt over what is printed beside it{free}'
                on = begins(art, box, scale)
                if on:
                    yield question, 'ink', place, on
                elif more > max(over, OVER):
                    yield question, 'ink', place, f'reaches {more:.1f} pt over drawn letters or the frame{free}'
            # Texts at one place stand there one at a time, and so do a text and the ticks of its own question.
            others = [(f'the box of {other[2]}', other[5]) for later, other in enumerate(boxes) if later != at and (other[0]['x'], other[0]['y']) != (mark['x'], mark['y'])
                      and other[2] != question and (whole[0], at) < (other[5][0], later)]
            others += [(f'the tick of {asked}' if asked else 'a box to tick', area) for asked, area in ticks if asked != question]
            reached = crossed(whole, others) if whole[1] > whole[0] else None
            if reached:
                yield question, 'neighbour', place, reached
            outside = beyond(whole, sheet['size']) if whole[1] > whole[0] else None
            if outside:
                yield question, 'edge', place, outside


def reason(own, kind, question):
    """The pattern of the reasons that allows a finding, or None."""
    return next((pattern for pattern in own.get(kind, {}) if re.fullmatch(pattern, question)), None)


def main(arguments):
    unknown, reasons = '--unknown' in arguments, {}
    arguments = [argument for argument in arguments if argument != '--unknown']
    if '--reasons' in arguments:
        at = arguments.index('--reasons')
        reasons = json.loads(Path(arguments[at + 1]).read_text(encoding='utf-8'))
        del arguments[at:at + 2]
        for name, own in reasons.items():
            if own.keys() - set(KINDS) or not all(isinstance(kind, dict) and all(isinstance(why, str) and why.strip() for why in kind.values()) for kind in own.values()):
                sys.exit(f'{name}: a reason stands under one of {", ".join(KINDS)}, as a pattern of questions with a text')
    if not arguments:
        sys.exit(__doc__)
    left, checked = 0, set()
    for folder in arguments:
        package = Package(Path(folder))
        checked.add(package.name)
        own, used, wrong, blind, alike = reasons.get(package.name, {}), set(), 0, 0, {}
        for question, kind, place, words in check(package):
            blind += kind is None
            pattern = reason(own, kind, question)
            if kind and pattern:
                used.add((kind, pattern))
                continue
            wrong += kind is not None
            if kind or unknown:
                # The rows of a table have the same fault: the first one is enough to see it.
                alike.setdefault((kind, re.sub(r'\d+', '#', re.sub(r' at \S+| from \S+ to \S+', '', f'{place} {words}'))), []).append(f'{place} {words}')
        for (kind, _), all_ in alike.items():
            print(f'  {kind or "?":10}', all_[0] + (f' (and {len(all_) - 1} like it)' if len(all_) > 1 else ''))
        for kind, pattern in sorted({(kind, pattern) for kind, patterns in own.items() for pattern in patterns} - used):
            wrong += 1
            print(f'  {kind:10} nothing is wrong with {pattern}, which has a reason')
        boxes = sum(len(marks) for *_, marks in sheets(package))
        print(f'{package.name}: {boxes} boxes, {wrong} to change, {len(used)} reasons, {blind} without an ordinary answer')
        left += wrong
    for name in sorted(reasons.keys() - checked) if len(arguments) > 1 else ():
        left += 1
        print(f'{name}: has reasons, but it was not checked')
    return left == 0


if __name__ == '__main__':
    sys.exit(0 if main(sys.argv[1:]) else 1)
