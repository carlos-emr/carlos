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
"""Finds the printed column of a sheet that a text stands in, from the picture of the paper and its words.

A text may use its whole column, and no more: the ruled lines beside it, a box to tick, or the next printed word. The distance to the
next answer says little about that, because the lines of the paper often stand somewhere else. Needs pdftoppm and pdftotext, and Pillow.
"""
import itertools
import re
import subprocess
import tempfile

from PIL import Image, ImageDraw

PIXELS = 4  # for each point of the art
DARK, RULED = 130, .8  # a line is dark for this part of the height of the text
PALE = 175  # lighter words are a hint like DD MM YYYY, over which the answer is written
INK = .7  # of the height of a word is above the line that it may stand on
ABOVE, BELOW = .95, .2  # of the text beside its base line, as parts of its size
AIR = .7  # points between a line and the text
BESIDE = 1.5  # points that a text may begin before its line
LONG, THIN = 8, 1  # points: a longer stroke is a ruled line, and so is one that is not wider
TALL = 1.2  # points of ink above each other, more than a dotted line has
GAP = 2.5  # points between two letters of a word at most
CAPITAL = .72  # height of a capital letter
TOUCHES, ON_LINE = 1, .8  # points at the upper and the lower edge of a text where something may be printed
FRAME, SIDES, SAME = 60, 3, 1.5  # points of a line of the frame, how many of them end at one place, and points that they may differ


def asset(folder, name):
    """A file of a package that is not built yet, or of one that is."""
    places = folder / name, folder / 'media' / name.removeprefix('assets/'), folder / 'media' / name.rsplit('/', 1)[-1]
    return next((file for file in places if file.exists()), places[0])


def picture(file, page=1):
    """The page as an image, and its words as (word, left, top, right, bottom) in parts of its width and height."""
    if file.suffix != '.pdf':
        return Image.open(file).convert('RGB'), []
    with tempfile.TemporaryDirectory() as made:
        subprocess.run(['pdftoppm', '-q', '-r', str(72 * PIXELS), '-f', str(page), '-l', str(page), '-singlefile', '-png', str(file), f'{made}/page'], check=True)
        image = Image.open(f'{made}/page.png').convert('RGB')
    text = subprocess.run(['pdftotext', '-f', str(page), '-l', str(page), '-bbox', str(file), '-'], check=True, capture_output=True, text=True).stdout
    width, height = (float(value) for value in re.search(r'<page width="([\d.]+)" height="([\d.]+)"', text).groups())
    found = re.findall(r'<word xMin="([-\d.]+)" yMin="([-\d.]+)" xMax="([-\d.]+)" yMax="([-\d.]+)">(.*?)</word>', text)
    return image, [(word, float(left) / width, float(top) / height, float(right) / width, float(bottom) / height) for left, top, right, bottom, word in found]


def seen(word):
    """Whether letters are visible here. Art can hide a word under a white table, of which only the ruled lines cross its place."""
    pixels = word.tobytes()
    rows = (pixels[at:at + word.width] for at in range(0, len(pixels), word.width))
    return any(min(row) < PALE <= max(row) for row in rows)


class Paper:
    """One page. Places are in the unit of the sheet, from its upper left corner."""

    def __init__(self, file, page=1, width=None, height=None, paper=None):
        """The size counts in the unit of the sheet, by default one pixel of the art. paper: width of the sheet in points when the unit is not a point."""
        image, words = picture(file, page)
        width, height = (width, height) if width else image.size
        grey = image.convert('L')
        self.dark = grey.point(lambda value: 255 if value < DARK else 0)
        self.ink = grey.point(lambda value: 255 if value < PALE else 0)
        self.width, self.height = width, height
        self.scale = image.width / width, image.height / height
        self.point = width / paper if paper else 1
        # Lines to write on and lone signs are no neighbours: the answer stands on them.
        self.words = [(left * width, top * height, right * width, bottom * height) for word, left, top, right, bottom in words if re.search(r'\w', word) and '__' not in word
                      and seen(grey.crop((round(left * image.width), round(top * image.height), round(right * image.width) + 1, round((top + INK * (bottom - top)) * image.height) + 1)))]
        self.kept = {}

    def draw(self, marks):
        """Adds what the report itself draws on the paper before the answers: ruled lines, and white boxes that hide printed ones."""
        pen, hidden = ImageDraw.Draw(self.dark), ImageDraw.Draw(self.ink)
        for mark in marks:
            x, y = mark['x'], mark['y']
            if mark['kind'] == 'line' and x == mark['x2']:
                at = round(x * self.scale[0])
                pen.line([(at, y * self.scale[1]), (at, mark['y2'] * self.scale[1])], fill=255)
            elif mark['kind'] == 'box' and mark.get('fill') == '#ffffff' and 'when' not in mark:
                right, bottom = x + mark['width'], y + mark['height']
                for layer in pen, hidden:
                    layer.rectangle([x * self.scale[0], y * self.scale[1], right * self.scale[0], bottom * self.scale[1]], fill=0)
                self.words = [word for word in self.words if not (x <= (word[0] + word[2]) / 2 <= right and y <= (word[1] + word[3]) / 2 <= bottom)]
        self.kept.clear()

    def lines(self, y, size):
        """Left and right edge of each upright line beside a text on this base line."""
        top, bottom = (min(max(round(at * self.scale[1]), 0), self.dark.height) for at in (y - ABOVE * size, y + BELOW * size))
        key = top, bottom
        if key not in self.kept:
            row = self.dark.crop((0, top, self.dark.width, bottom)).resize((self.dark.width, 1), Image.Resampling.BOX).tobytes() if bottom > top else b''
            found, start = [], None
            for at, value in enumerate([*row, 0]):
                if value >= 255 * RULED:
                    start = at if start is None else start
                elif start is not None:
                    if (at - start) / self.scale[0] < 4 * self.point:  # wider is a black area
                        found.append((start / self.scale[0], at / self.scale[0]))
                    start = None
            self.kept[key] = found
        return self.kept[key]

    def letters(self, top, bottom):
        """Left and right edge of everything that is printed between two heights, except ruled lines. Art can hold its words as drawings."""
        wide, high = (self.point * scale for scale in self.scale)
        top, bottom = (min(max(round(at * self.scale[1]), 0), self.ink.height) for at in (top, bottom))
        key = 'letters', top, bottom
        if key not in self.kept:
            found, start, last = [], None, None
            if bottom > top:
                ruled = re.compile(rb'\xff{%d,}' % max(2, round(LONG * wide)))
                strip = self.ink.crop((0, top, self.ink.width, bottom)).tobytes()
                rows = [ruled.sub(lambda run: bytes(len(run[0])), strip[at:at + self.ink.width]) for at in range(0, len(strip), self.ink.width)]
                dark = Image.frombytes('L', (self.ink.width, bottom - top), b''.join(rows)).resize((self.ink.width, 1), Image.Resampling.BOX).tobytes()
                least = min(TALL * high / (bottom - top), .9) * 255
                strokes = [run.span() for run in re.finditer(rb'[^\0]+', dark) if max(run[0]) >= least]
                for left, right in [*strokes, (None, None)]:
                    if start is not None and (left is None or left - last > GAP * wide):
                        if last - start > THIN * wide:
                            found.append((start / self.scale[0], last / self.scale[0]))
                        start = None
                    start, last = left if start is None else start, right
            self.kept[key] = found
        return self.kept[key]

    @staticmethod
    def runs(mask, least):
        """(row, start, end) of the long lines in a mask, in its pixels."""
        line, pixels = re.compile(rb'\xff{%d,}' % round(least)), mask.tobytes()
        for row in range(mask.height):
            for run in line.finditer(pixels[row * mask.width:(row + 1) * mask.width]):
                yield row, run.start(), run.end()

    def frame(self):
        """Left, top, right and bottom of the form: the outermost upright lines, or where several ruled lines begin or end together. None at a side without."""
        if 'frame' not in self.kept:
            wide, high = (FRAME * self.point * scale for scale in self.scale)
            found = [(start / self.scale[0], end / self.scale[0], row / self.scale[1]) for row, start, end in self.runs(self.dark, wide)]
            upright = [row / self.scale[0] for row, _, _ in self.runs(self.dark.transpose(Image.Transpose.TRANSPOSE), high)]
            sides = []
            for side, outer in (0, min), (1, max):
                place = outer(upright, default=None)
                for at in sorted({run[side] for run in found}, reverse=outer is max):
                    heights = sorted({run[2] for run in found if abs(run[side] - at) <= SAME * self.point})
                    if 1 + sum(low - high > THIN * self.point for high, low in itertools.pairwise(heights)) >= SIDES:
                        place = at if place is None else outer(place, at)
                        break
                sides.append(place)
            heights = [run[2] for run in found] or [0]
            self.kept['frame'] = sides[0], min(heights), sides[1], max(heights)
        return self.kept['frame']

    def drawn(self, y, size):
        """What is printed at the height of a text on this base line. Letters may reach a little into it from above and from the line below."""
        return self.letters(y - (CAPITAL * size - TOUCHES * self.point), y - ON_LINE * self.point)

    def near(self, align):
        """How far a text may begin before its column, or end behind it."""
        return {'left': BESIDE, 'right': -BESIDE}.get(align, 0) * self.point

    def column(self, x, y, size, align='left', drawn=True):
        """Free places to the left and to the right of x, as far as the paper has nothing printed there and the frame of the form goes.
        drawn: whether letters count for which the art has no words."""
        near, air = self.near(align), AIR * self.point
        middle = y - .3 * size
        beside = self.lines(y, size) + [(left, right) for left, top, right, bottom in self.words if top < middle < bottom]
        if drawn:
            beside += self.drawn(y, size)
            left, top, right, bottom = self.frame()
            if top <= y <= bottom + BESIDE * self.point:
                # A text outside of the frame stands beside the form, or the art draws a part of its frame too pale to see.
                beside += [(at, at) for at, inside in ((left, left is not None and left <= x + near), (right, right is not None and right > x + near)) if inside]
        left = max((right for _, right in beside if right <= x + near), default=-air)
        right = min((left for left, right in beside if left > x + near), default=self.width + air)
        return left + air, right - air

    def under(self, x, y, size, align='left'):
        """The printed letters on which a text at this place would begin, or None."""
        near = self.near(align)
        return next(((left, right) for left, right in self.drawn(y, size) if left <= x + near < right), None)

    def inside(self, x, y, size, least):
        """x, or where the ruled column begins that stands less than this behind it: a print can begin a text in front of the left line of its own box."""
        behind = min(((left, right) for left, right in self.lines(y, size) if left > x + BESIDE * self.point), default=None)
        return x if behind is None or behind[0] - x >= least else round(behind[1] + AIR * self.point, 2)
