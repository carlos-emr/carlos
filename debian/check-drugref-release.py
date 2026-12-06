#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-2.0-or-later
# Copyright (C) 2026 CARLOS Contributors
"""Require a DrugRef WAR built from the pin to be the release the pin names.

debian/rules runs this after building the ref in debian/drugref.pin, passing
the pin's tag=. DrugRef's build writes its pom.xml version into
META-INF/MANIFEST.MF as Implementation-Version, and its release workflow only
tags a commit whose version is the tag, so a WAR that says anything else was
built from a commit that is not that release.

    check-drugref-release.py <drugref2.war> <release-tag>
"""
import sys
import zipfile


def implementation_version(war):
    """Return the WAR manifest's Implementation-Version, or None."""
    with zipfile.ZipFile(war) as archive:
        try:
            manifest = archive.read('META-INF/MANIFEST.MF').decode('utf-8')
        except KeyError:
            return None
    # A manifest wraps long lines at 72 bytes; a continuation starts with one space.
    unwrapped = manifest.replace('\r\n', '\n').replace('\n ', '')
    for line in unwrapped.split('\n'):
        name, separator, value = line.partition(': ')
        if separator and name == 'Implementation-Version':
            return value.strip()
    return None


def main(argv):
    if len(argv) != 3:
        print(__doc__.strip().splitlines()[-1].strip(), file=sys.stderr)
        return 2
    war, release = argv[1], argv[2]
    version = implementation_version(war)
    if version != release:
        found = f'Implementation-Version {version}' if version else 'no Implementation-Version'
        print(f'check-drugref-release: {war} has {found}, but debian/drugref.pin names DrugRef release '
              f'{release}; pin the commit that release tags', file=sys.stderr)
        return 1
    print(f'DrugRef WAR is release {release}')
    return 0


if __name__ == '__main__':
    sys.exit(main(sys.argv))
