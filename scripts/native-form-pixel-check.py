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


def _read_v1_document(path, label):
    if path.is_symlink() or not path.is_file():
        raise ValueError(f'{label} must be a regular JSON file')
    document = json.loads(path.read_bytes())
    if not isinstance(document, dict):
        raise ValueError(f'{label} must be a JSON object')
    fmt = document.get('format')
    if fmt == 2 or 'releases' in document:
        raise ValueError(f'{label} uses retired format 2; format 1 is required')
    if type(fmt) is not int or fmt != 1:
        raise ValueError(f'{label} must declare format 1')
    packages = document.get('packages')
    if not isinstance(packages, list) or not packages:
        raise ValueError(f'{label} must contain a non-empty packages list')
    return packages


def load_grants_ids(paths):
    ids = []
    seen = set()
    for path in paths:
        for entry in _read_v1_document(path, f'Grants file {path}'):
            if not isinstance(entry, dict):
                raise ValueError(f'Grants file {path} contains a non-object package entry')
            form_id = entry.get('id')
            if not isinstance(form_id, str) or not form_id:
                raise ValueError(f'Grants file {path} contains a package without a valid id')
            if form_id in seen:
                raise ValueError(f'Duplicate form ID in grants: {form_id}')
            seen.add(form_id)
            ids.append(form_id)
    return ids


def load_generation_ids(directory):
    if not directory.is_dir() or directory.is_symlink():
        raise ValueError('Generation path must be a regular directory')
    packages = _read_v1_document(directory / 'policy.json', 'Generation policy.json')
    ids = []
    seen = set()
    for entry in packages:
        if not isinstance(entry, dict):
            raise ValueError('Generation policy.json contains a non-object package entry')
        form_id = entry.get('id')
        state = entry.get('state')
        if not isinstance(form_id, str) or not form_id:
            raise ValueError('Generation policy.json contains a package without a valid id')
        if state not in {'active', 'history', 'revoked'}:
            raise ValueError(f'Generation policy.json has an invalid state for {form_id}')
        if state != 'active':
            continue
        if form_id in seen:
            raise ValueError(f'Duplicate active form ID in generation policy.json: {form_id}')
        seen.add(form_id)
        ids.append(form_id)
    if not ids:
        raise ValueError('Generation policy.json has no active packages')
    return ids


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('reference', type=Path)
    parser.add_argument('candidate', type=Path)
    selection = parser.add_mutually_exclusive_group()
    selection.add_argument('--grants', action='append', type=Path,
                           help='Require one screenshot per package ID in one or more format 1 grants.json files')
    selection.add_argument('--generation', type=Path,
                           help='Require one screenshot per active package ID in <generation>/policy.json (format 1)')
    args = parser.parse_args(argv)
    try:
        refs, targets = capture(args.reference), capture(args.candidate)
        if refs.keys() != targets.keys():
            raise ValueError('Reference and candidate screenshot names differ')
        expected = None
        if args.grants:
            expected = load_grants_ids(args.grants)
        elif args.generation:
            expected = load_generation_ids(args.generation)
        if expected is not None and (len(expected) != len(targets) or set(expected) != targets.keys()):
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
