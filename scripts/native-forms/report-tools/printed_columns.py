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
"""Finds the printed column of a sheet that a text stands in, from the picture of the paper and its words.

A text may use its whole column, and no more: the ruled lines beside it, a box to tick, or the next printed word. The distance to the
next answer says little about that, because the lines of the paper often stand somewhere else. Needs pdftoppm and pdftotext, and Pillow.
"""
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
        self.width, self.height = width, height
        self.scale = image.width / width, image.height / height
        self.point = width / paper if paper else 1
        # Lines to write on and lone signs are no neighbours: the answer stands on them.
        self.words = [(left * width, top * height, right * width, bottom * height) for word, left, top, right, bottom in words if re.search(r'\w', word) and '__' not in word
                      and seen(grey.crop((round(left * image.width), round(top * image.height), round(right * image.width) + 1, round((top + INK * (bottom - top)) * image.height) + 1)))]
        self.kept = {}

    def draw(self, marks):
        """Adds what the report itself draws on the paper before the answers: ruled lines, and white boxes that hide printed ones."""
        pen = ImageDraw.Draw(self.dark)
        for mark in marks:
            x, y = mark['x'], mark['y']
            if mark['kind'] == 'line' and x == mark['x2']:
                at = round(x * self.scale[0])
                pen.line([(at, y * self.scale[1]), (at, mark['y2'] * self.scale[1])], fill=255)
            elif mark['kind'] == 'box' and mark.get('fill') == '#ffffff' and 'when' not in mark:
                right, bottom = x + mark['width'], y + mark['height']
                pen.rectangle([x * self.scale[0], y * self.scale[1], right * self.scale[0], bottom * self.scale[1]], fill=0)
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

    def column(self, x, y, size):
        """Free places to the left and to the right of x, as far as the paper has nothing printed there."""
        near, air = BESIDE * self.point, AIR * self.point
        middle = y - .3 * size
        beside = self.lines(y, size) + [(left, right) for left, top, right, bottom in self.words if top < middle < bottom]
        left = max((right for _, right in beside if right <= x + near), default=-air)
        right = min((left for left, right in beside if left > x + near), default=self.width + air)
        return left + air, right - air

    def inside(self, x, y, size, least):
        """x, or where the ruled column begins that stands less than this behind it: a print can begin a text in front of the left line of its own box."""
        behind = min(((left, right) for left, right in self.lines(y, size) if left > x + BESIDE * self.point), default=None)
        return x if behind is None or behind[0] - x >= least else round(behind[1] + AIR * self.point, 2)
