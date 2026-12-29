# Copyright (C) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Identify the Ubuntu ModSecurity backport shipped with a CARLOS release."""
from pathlib import Path
import re
import subprocess

from evidence_errors import EvidenceError


ROOT = Path(__file__).resolve().parents[2]
NAMES = ('libmodsecurity3t64', 'libmodsecurity-dev')


def versions(root=ROOT):
    pin = root / 'debian/modsecurity.pin'
    if not pin.exists():
        return {}
    matches = re.findall(r'^deb_version=(.*)$', pin.read_text(), re.M)
    if len(matches) != 1 or not re.fullmatch(r'[0-9][0-9a-z.+~\-]*', matches[0]):
        raise ValueError('ModSecurity backport needs exactly one pinned Debian version')
    return dict.fromkeys(NAMES, matches[0])


def install_paths(packages):
    return [packages[name]['path'] for name in NAMES if name in packages]


def verify_package(path, name, version):
    metadata = subprocess.check_output(
        ['dpkg-deb', '-f', '--', str(path), 'Package', 'Version', 'Architecture'], text=True, timeout=20)
    if metadata != f'Package: {name}\nVersion: {version}\nArchitecture: amd64\n':
        raise EvidenceError(f'Unexpected CARLOS ModSecurity backport package: {name}')


if __name__ == '__main__':
    for name, version in versions().items():
        print(f'{name}_{version}_amd64.deb')
