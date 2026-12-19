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
"""Compare paired native form screenshots. Exit 1 for any pixel difference, 2 for invalid evidence."""
import argparse
import hashlib
import json
from pathlib import Path

from PIL import Image, ImageChops


def inspect(reference, candidate):
    with Image.open(reference) as left, Image.open(candidate) as right:
        if left.format != 'PNG' or right.format != 'PNG' or left.size != right.size:
            raise ValueError(f'{reference.name} needs two PNGs at identical dimensions')
        if any(image.mode not in {'RGB', 'RGBA'} or image.is_animated for image in (left, right)):
            raise ValueError(f'{reference.name} needs two static RGB or RGBA screenshots')
        difference = ImageChops.difference(left.convert('RGBA'), right.convert('RGBA'))
        r, g, b, a = difference.split()
        mask = ImageChops.lighter(ImageChops.lighter(r, g), ImageChops.lighter(b, a))
        pixels = left.width * left.height - mask.histogram()[0]
        return dict(dimensions=list(left.size), differentPixels=pixels, boundingBox=mask.getbbox(),
                    referenceSha256=hashlib.sha256(reference.read_bytes()).hexdigest(),
                    candidateSha256=hashlib.sha256(candidate.read_bytes()).hexdigest())


def capture(directory):
    if not directory.is_dir() or directory.is_symlink():
        raise ValueError('A screenshot directory is required')
    files = {file.stem: file for file in directory.glob('*.png')}
    if not files or any(file.is_symlink() or not file.is_file() for file in files.values()):
        raise ValueError('A non-empty set of regular PNG files is required')
    return files


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('reference', type=Path)
    parser.add_argument('candidate', type=Path)
    parser.add_argument('--catalog', type=Path, help='Require exactly one initial screenshot per listed ID')
    args = parser.parse_args()
    try:
        refs, targets = capture(args.reference), capture(args.candidate)
        if refs.keys() != targets.keys():
            raise ValueError('Reference and candidate screenshot names differ')
        if args.catalog:
            ids = [entry['id'] for entry in json.loads(args.catalog.read_bytes())['releases']]
            if len(ids) != len(targets) or set(ids) != targets.keys():
                raise ValueError('Missing, duplicate or extra form IDs')
        output = {}
        for key in sorted(refs):
            if refs[key].samefile(targets[key]):
                raise ValueError(f'{key} references the same file twice')
            output[key] = inspect(refs[key], targets[key])
    except (OSError, ValueError, KeyError, TypeError) as error:
        parser.error(str(error))
    print(json.dumps(output, indent=2))
    return int(any(row['differentPixels'] for row in output.values()))


if __name__ == '__main__':
    raise SystemExit(main())
