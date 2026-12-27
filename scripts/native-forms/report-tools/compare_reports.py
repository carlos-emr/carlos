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
"""Compares two PDF reports of the same answers page by page: python3 compare_reports.py BEFORE.pdf AFTER.pdf [IMAGE_DIRECTORY]

Prints for every page the share of the ink of each report that has no ink of the other one beside it, the regions with the most of it,
the words that only one report has, and the word that moved the most. An image shows what is only in the first report in red and what is
only in the second in blue. Needs pdftoppm and pdftotext, and Pillow. The exit status is 1 when a word is missing or the pages differ in number.
"""
import collections
import html
import re
import subprocess
import sys
import tempfile
from pathlib import Path

from PIL import Image, ImageChops, ImageFilter

DPI, DARK, CELL = 100, 170, 25


def rasters(file):
    with tempfile.TemporaryDirectory() as folder:
        subprocess.run(['pdftoppm', '-gray', '-r', str(DPI), str(file), f'{folder}/page'], check=True)
        return [Image.open(page).convert('L').point(lambda value: 255 if value < DARK else 0) for page in sorted(Path(folder).iterdir())]


def words(file):
    """For every page the positions of each word, in points from the upper left corner."""
    text = subprocess.run(['pdftotext', '-bbox', str(file), '-'], check=True, capture_output=True, text=True).stdout
    pages = []
    for page in text.split('<page ')[1:]:
        found = collections.defaultdict(list)
        for left, top, right, bottom, word in re.findall(r'<word xMin="([-\d.]+)" yMin="([-\d.]+)" xMax="([-\d.]+)" yMax="([-\d.]+)">(.*?)</word>', page):
            found[html.unescape(word)].append((float(left), float(bottom)))
        pages.append(found)
    return pages


def alone(ink, other):
    """The ink that has none of the other page within one pixel."""
    return ImageChops.subtract(ink, other.filter(ImageFilter.MaxFilter(3)))


def share(part, whole):
    return part.histogram()[255] / max(1, whole.histogram()[255])


def regions(part, count=4):
    """The cells of the page with the most of this ink, as points from the upper left corner."""
    small = part.reduce(CELL)
    cells = sorted(((value, at) for at, value in enumerate(small.get_flattened_data() if hasattr(small, 'get_flattened_data') else small.getdata())), reverse=True)[:count]
    points = CELL * 72 / DPI
    return [f'{round(at % small.width * points)},{round(at // small.width * points)}' for value, at in cells if value > 3]


def split_elsewhere(word, page):
    """Whether a word is on the page all the same: extraction may join or split words that touch."""
    return word in ''.join(part for _, _, part in sorted((round(bottom), left, part) for part, places in page.items() for left, bottom in places))


def moved(before, after):
    """Pairs equal words by their distance; what is left over is in one report only."""
    missing, added, farthest = collections.Counter(), collections.Counter(), (0, '')
    for word in before.keys() | after.keys():
        first, second = list(before.get(word, ())), list(after.get(word, ()))
        pairs = sorted((abs(a[0] - b[0]) + abs(a[1] - b[1]), i, j) for i, a in enumerate(first) for j, b in enumerate(second))
        left, right = set(range(len(first))), set(range(len(second)))
        for distance, i, j in pairs:
            if i in left and j in right:
                left.remove(i)
                right.remove(j)
                farthest = max(farthest, (distance, f'{word} by {second[j][0] - first[i][0]:+.1f},{second[j][1] - first[i][1]:+.1f}'))
        missing[word] += len(left) if left and not split_elsewhere(word, after) else 0
        added[word] += len(right) if right and not split_elsewhere(word, before) else 0
    return +missing, +added, farthest


def compare(before, after, images=None):
    old, new = rasters(before), rasters(after)
    result = {'pages': (len(old), len(new)), 'compared': []}
    for number, (first, second, one, two) in enumerate(zip(old, new, words(before), words(after)), 1):
        if first.size != second.size:
            second = second.resize(first.size)
        only, fresh = alone(first, second), alone(second, first)
        missing, added, farthest = moved(one, two)
        result['compared'].append({'page': number, 'gone': share(only, first), 'new': share(fresh, second), 'regions': regions(ImageChops.lighter(only, fresh)),
                                   'missing': missing, 'added': added, 'farthest': farthest})
        if images:
            Path(images).mkdir(parents=True, exist_ok=True)
            faint = ImageChops.invert(ImageChops.lighter(first, second)).point(lambda value: 200 if value == 0 else 255)
            picture = Image.merge('RGB', (faint, faint, faint))
            picture.paste((220, 0, 0), mask=only)
            picture.paste((0, 60, 220), mask=fresh)
            picture.save(Path(images) / f'{Path(after).stem}-{number}.png')
    return result


def main(before, after, images=None):
    result = compare(before, after, images)
    print(f'pages {result["pages"][0]} and {result["pages"][1]}')
    listed = lambda found: ', '.join(f'{word}*{count}' if count > 1 else word for word, count in list(found.items())[:25]) or '-'
    for page in result['compared']:
        print(f'page {page["page"]}: ink only before {page["gone"]:.2%}, only after {page["new"]:.2%}, at {" ".join(page["regions"]) or "-"}; '
              f'farthest word {page["farthest"][1] or "-"}\n  only before: {listed(page["missing"])}\n  only after: {listed(page["added"])}')
    return int(result['pages'][0] != result['pages'][1] or any(page['missing'] for page in result['compared']))


if __name__ == '__main__':
    if len(sys.argv) not in (3, 4):
        sys.exit(__doc__)
    sys.exit(main(*sys.argv[1:]))
