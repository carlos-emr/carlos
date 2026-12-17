# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later
"""Check the exact manifest headers consumed by the shipped carlos-ctl."""
import argparse
import hashlib
import json
from pathlib import Path

CONTRACTS = {
    'o19map_schema.json': ('o19map-schema', 6),
    'o19map_schema.beta10.json': ('o19map-schema', 4),
    'o19map_props.json': ('o19map-props', 1),
    'o19_preflight.json': ('o19-preflight', 2),
    'stock-eform-assets.json': ('o19-stock-eform-assets', 1),
}


# Exact o19map_schema.json shipped by the published 2026.08.0-beta10 EMR package.
BETA10_SCHEMA_SHA256 = 'dbdddc3d9b2228024ae6fa7bf8d7fbbf78691eed2bae8319d7bf44ab3e8eefd9'


def unique_object(pairs):
    result = {}
    for key, value in pairs:
        if key in result:
            raise ValueError('Duplicate manifest key')
        result[key] = value
    return result


def verify_manifest(path, name):
    if name not in CONTRACTS:
        return {'file': name, 'problem': 'unregistered-manifest'}
    kind, version = CONTRACTS[name]
    path = Path(path)
    try:
        if not path.is_file() or path.stat().st_size > 32 * 1024 * 1024:
            raise ValueError('Manifest is missing or oversized')
        payload = path.read_bytes()
        if name == 'o19map_schema.beta10.json' and hashlib.sha256(payload).hexdigest() != BETA10_SCHEMA_SHA256:
            return {'file': name, 'problem': 'predecessor-manifest-digest-mismatch'}
        document = json.loads(payload.decode('utf-8'), object_pairs_hook=unique_object)
        if (not isinstance(document, dict) or document.get('kind') != kind
                or type(document.get('format')) is not int or document['format'] != version):
            raise ValueError('Manifest header differs from the shipped contract')
    except (OSError, ValueError):
        return {'file': name, 'expectedKind': kind, 'expectedFormat': version}
    return None


def verify(directory):
    problems = []
    formats = {}
    directory = Path(directory)
    for name in sorted(set(CONTRACTS) | {path.name for path in directory.glob('*.json')}):
        problem = verify_manifest(directory / name, name)
        if problem is not None:
            problems.append(problem)
        else:
            formats[name] = CONTRACTS[name][1]
    return {'ready': not problems, 'formats': formats, 'problems': problems}


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('directory', type=Path)
    result = verify(parser.parse_args().directory)
    print(json.dumps(result, sort_keys=True))
    raise SystemExit(0 if result['ready'] else 1)
