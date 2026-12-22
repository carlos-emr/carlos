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
"""Checks the scales of charts against the numbers and lines printed on the sheet: python3 check_scales.py PACKAGE_DIRECTORY [IMAGE_DIRECTORY]

A point of a chart is only right when the scale of the plot in reports.json is the scale of the paper. For each axis this finds the row or
column of printed numbers that belongs to it, and the grid lines beside them, and prints how far the scale is from both. A sheet whose numbers
are pictures needs a file scales.json beside reports.json, {"plot": {"x": {"16": 67.3, "40": 178.1}, "y": {…}}}: the places of printed lines
as somebody measured them; the check then makes sure that there is a line. With an image directory, every chart is drawn with the scale in red.
Needs pdftoppm and pdftotext, and Pillow. The exit status is 1 when a scale does not fit or cannot be checked.
"""
import json
import re
import subprocess
import sys
import tempfile
from pathlib import Path

from PIL import Image, ImageDraw

PIXELS = 4  # for each point of the art
DARK, LINE = 130, .25  # a line is dark for a quarter of the chart
NEAR = 1.5  # points between a printed line and the scale
BESIDE = 3  # points between the middle of a printed number and its line
SAME = 2.5  # points between numbers of one row or column
FEW, MOST = 3, 2 / 3  # numbers of a row that have to agree


def art(folder, background):
    """The page as an image, and its numbers as (value, x, y) in parts of its width and height."""
    file = folder / background['asset']
    file = file if file.exists() else folder / 'media' / file.name
    if file.suffix != '.pdf':
        return Image.open(file).convert('RGB'), []
    page = str(background.get('page', 1))
    with tempfile.TemporaryDirectory() as made:
        subprocess.run(['pdftoppm', '-r', str(72 * PIXELS), '-f', page, '-l', page, '-singlefile', '-png', str(file), f'{made}/page'], check=True)
        image = Image.open(f'{made}/page.png').convert('RGB')
    text = subprocess.run(['pdftotext', '-f', page, '-l', page, '-bbox', str(file), '-'], check=True, capture_output=True, text=True).stdout
    width, height = (float(value) for value in re.search(r'<page width="([\d.]+)" height="([\d.]+)"', text).groups())
    found = re.findall(r'<word xMin="([-\d.]+)" yMin="([-\d.]+)" xMax="([-\d.]+)" yMax="([-\d.]+)">(\d+(?:\.\d+)?)</word>', text)
    return image, [(float(word), (float(left) + float(right)) / 2 / width, (float(top) + float(bottom)) / 2 / height) for left, top, right, bottom, word in found]


def place(axis, value):
    return axis['from'] + (value - axis['min']) * (axis['to'] - axis['from']) / (axis['max'] - axis['min'])


def lines(image, box, across):
    """Middle of every long dark line inside the box, in pixels."""
    size = (box[2] - box[0], 1) if across else (1, box[3] - box[1])
    dark = image.convert('L').crop(box).point(lambda value: 255 if value < DARK else 0).resize(size, Image.Resampling.BOX).tobytes()
    found, start = [], None
    for at, value in enumerate([*dark, 0]):
        if value > 255 * LINE:
            start = at if start is None else start
        elif start is not None:
            found.append(box[0 if across else 1] + (start + at) / 2)
            start = None
    return found


def rows(numbers):
    """Numbers (value, along, beside) that stand in one row or column."""
    group = []
    for number in sorted(numbers, key=lambda each: each[2]):
        if group and number[2] - group[-1][2] > SAME:
            yield group
            group = []
        group.append(number)
    if group:
        yield group


def check(name, plot, sheet, folder, images=None):
    """Yields one line of words for each axis, and whether it fits."""
    image, numbers = art(folder, plot.get('background') or sheet['background'])
    width, height = (image.width / PIXELS, image.height / PIXELS) if 'background' in plot else sheet['background'].get('size', sheet['size'])  # with the unit px, places are pixels of the background
    numbers = [(value, x * width, y * height) for value, x, y in numbers]
    scale = {'x': image.width / width, 'y': image.height / height}
    corner = {axis: sorted((plot[axis]['from'], plot[axis]['to'])) for axis in 'xy'}
    box = [round(corner['x'][0] * scale['x']) - 8, round(corner['y'][0] * scale['y']) - 8, round(corner['x'][1] * scale['x']) + 8, round(corner['y'][1] * scale['y']) + 8]
    file = folder / 'scales.json'
    measured = json.loads(file.read_text(encoding='utf-8')).get(name, {}) if file.exists() else {}
    drawn = ImageDraw.Draw(image) if images else None
    result = []
    for axis in 'xy':
        own = plot[axis]
        if own.get('type') == 'date':
            result.append((f'{name} {axis}: dates, not checked', False))
            continue
        found = [line / scale[axis] for line in lines(image, box, axis == 'x')]
        given = {float(value): at for value, at in measured.get(axis, {}).items()}
        if given:
            on = all(any(abs(at - line) <= NEAR / 2 for line in found) for at in given.values())
            away = max(abs(place(own, value) - at) for value, at in given.items())
            values, words = sorted(given), f'{len(given)} measured lines' + ('' if on else ', but not all of them are lines of the sheet')
            fits = on and len(given) > 1 and away <= NEAR
        else:
            inside = [(value, x, y) if axis == 'x' else (value, y, x) for value, x, y in numbers]
            inside = [each for each in inside if own['min'] <= each[0] <= own['max'] and corner[axis][0] - BESIDE <= each[1] <= corner[axis][1] + BESIDE]
            agree, row = max((([each for each in row if abs(place(own, each[0]) - each[1]) <= BESIDE], row) for row in rows(inside)), key=lambda pair: len(pair[0]), default=([], []))
            values = sorted({value for value, _, _ in agree})
            away = max((abs(place(own, value) - at) for value, at, _ in agree), default=0)
            words = f'{len(agree)} of {len(row)} printed numbers, {values[0]:g} to {values[-1]:g}' if values else 'no printed number'
            fits = len(values) >= FEW and len(agree) >= MOST * len(row)
        near = [min((abs(place(own, value) - line) for line in found), default=NEAR + 1) for value in values]
        near = [distance for distance in near if distance <= NEAR]
        fits = fits and len(near) >= FEW - 1
        unit = abs(own['max'] - own['min']) / abs(own['to'] - own['from'])
        result.append((f'{name} {axis}: {words}, at most {away:.1f} points ({away * unit:.2f} units) away'
                       + (f'; {len(near)} have a grid line, at most {max(near):.1f} points ({max(near) * unit:.2f} units) away' if near else '')
                       + ('' if fits else ' – THE SCALE DOES NOT FIT, or cannot be checked'), fits))
        for value in values if images else ():
            at = place(own, value) * scale[axis]
            for start in (box[1], box[3]) if axis == 'x' else (box[0], box[2]):
                drawn.line([(at, start - 20), (at, start + 20)] if axis == 'x' else [(start - 20, at), (start + 20, at)], fill='red', width=2)
                drawn.text((at + 4, start + 6) if axis == 'x' else (start + 6, at - 20), f'{value:g}', fill='red', font_size=20)
    if images:
        Path(images).mkdir(parents=True, exist_ok=True)
        image.crop((max(0, box[0] - 160), max(0, box[1] - 160), box[2] + 160, box[3] + 160)).save(Path(images) / f'{name}.png')
    return result


def main(folder, images=None):
    folder = Path(folder)
    source = json.loads((folder / 'reports.json').read_text(encoding='utf-8'))
    sheets = {mark['plot']: sheet for report in source['reports'].values() for sheet in report['sheets'] for mark in sheet.get('marks', []) if mark['kind'] == 'plot'}
    fine = True
    for name, plot in source.get('plots', {}).items():
        for words, fits in check(name, plot, sheets.get(name, {}), folder, images):
            print(words)
            fine &= fits
    return fine


if __name__ == '__main__':
    if len(sys.argv) not in (2, 3):
        sys.exit(__doc__)
    sys.exit(0 if main(*sys.argv[1:]) else 1)
