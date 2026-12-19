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

"""Check the artifacts used as native-form comparators before a browser run."""

import argparse
from collections import Counter
from hashlib import sha256
import json
from pathlib import Path
import re
import sys
from xml.etree import ElementTree
from zipfile import BadZipFile, ZipFile

ROOT = Path(__file__).resolve().parents[2]
DOCS = ROOT / 'docs' / 'native-forms'
BUNDLED = ROOT / 'src/main/resources/native-forms/catalog.json'
OSCAR_5036 = '0caf2a0cbfd2a34d6224677115de9c737068dcd82fe5dc6d086abe205828da17'
OSCAR_ABSENT = {'rourke-2020': ['formrourke2020complete']}
PILOTS = {'rourke-2009': ['formrourke2009complete']}
ACTIONS = {
    'formVTForm': 'form/SetupForm',
    'formBPMH': 'formBPMH',
    'viewformwcb': 'billing/CA/BC/viewformwcb',
}
JSP = {
    'formBPMH': 'form/pharmaForms/formBPMH.jsp',
    'viewformwcb': 'billing/CA/BC/formwcb.jsp',
}
CLASSES = 'WEB-INF/classes/'
CONTROLLER = CLASSES + 'io/github/carlos_emr/carlos/form/structured/controller/NativeFormController.class'
CATALOG = CLASSES + 'native-forms/catalog.json'


def require(condition, message):
    if not condition:
        raise ValueError(message)


def read_catalog(data, version=2):
    catalog = json.loads(data)
    require(isinstance(catalog, dict) and type(catalog.get('format')) is int
            and catalog['format'] == version, 'invalid catalog version')
    rows = catalog.get('releases')
    require(isinstance(rows, list) and rows, 'missing catalog releases')
    views, owners = {}, set()
    for row in rows:
        require(isinstance(row, dict), 'invalid catalog row')
        key, names = row.get('id'), row.get('views')
        require(isinstance(key, str) and re.fullmatch(r'[a-z0-9-]+', key) and key not in views,
                f'duplicate or invalid release {key}')
        require(isinstance(names, list) and names, f'missing views for {key}')
        for name in names:
            require(isinstance(name, str) and re.fullmatch(r'[a-zA-Z0-9_]+', name) and name not in owners,
                    f'duplicate or invalid view for {key}')
            owners.add(name)
        views[key] = names
    return views


def inventory(docs):
    matrix = (docs / 'matrix.md').read_text(encoding='utf-8')
    forms = re.findall(
        r'^\| \[[^\]]+\]\(https://github.com/carlos-emr/carlos-forms(?:-rourke)?/tree/[^)]+/([\w-]+)\) \|',
        matrix, re.M)
    require(len(forms) == len(set(forms)) == 61, 'expected 61 distinct matrix workflows')
    catalog = read_catalog((docs / 'qualification-catalog.json').read_bytes())
    require(set(catalog).isdisjoint(PILOTS), 'reconcile pilot promotion with comparator inventory')
    views = catalog | PILOTS
    require(set(forms) == set(views), f'matrix differs from catalog {sorted(set(forms) ^ set(views))}')
    names = [name for group in views.values() for name in group]
    require(len(names) == len(set(names)) == 100, 'expected 100 distinct native views')
    for key, expected in OSCAR_ABSENT.items():
        require(views.get(key) == expected, f'reconcile OSCAR source exception for {key}')
    return views


def digest(path):
    result = sha256()
    with path.open('rb') as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b''):
            result.update(block)
    return result.hexdigest()


def inspect_war(archive, role, forms):
    """Report every missing artifact. Inspect the candidate independently of its fallback JSPs."""
    oscar = role == 'oscar'
    candidate = role == 'candidate'
    files = Counter(file.filename for file in archive.infolist() if not file.is_dir())
    faults = [f'duplicate {name}' for name, count in files.items() if count > 1]

    def check(name):
        if name not in files:
            faults.append('missing ' + name)
        elif archive.getinfo(name).file_size == 0:
            faults.append('empty ' + name)
        else:
            return True
        return False

    def check_class(name):
        check(CLASSES + name.replace('.', '/') + '.class')

    for name in files:
        if name.startswith('WEB-INF/lib/') and name.endswith('.jar'):
            check(name)
    classes = sum(name.startswith(CLASSES) and name.endswith('.class') for name in files)
    if not classes:
        faults.append('no application classes')
    if check('WEB-INF/web.xml'):
        root = ElementTree.fromstring(archive.read('WEB-INF/web.xml'))
        listeners = [(item.text or '').strip() for item in root.findall('.//{*}listener-class')]
        local = [name for name in listeners if name.startswith(('oscar.', 'org.oscarehr.', 'io.github.carlos_emr.'))]
        if not local:
            faults.append('no application listeners')
        for name in local:
            check_class(name)

    if candidate:
        for name in (CONTROLLER, 'WEB-INF/jsp/form/structured/native.jsp',
                     'WEB-INF/jsp/form/structured/specialized.jsp', 'js/native-forms/native.js'):
            check(name)
        if check(CATALOG):
            candidate_catalog = archive.read(CATALOG)
            if json.loads(candidate_catalog) != json.loads(BUNDLED.read_bytes()):
                faults.append('candidate differs from the bundled catalog')
            for key, names in read_catalog(candidate_catalog, version=1).items():
                if forms.get(key) != names:
                    faults.append('unexpected candidate catalog routes for ' + key)
    else:
        if CONTROLLER in files:
            faults.append('candidate supplied as baseline')
        prefix = '' if oscar else 'WEB-INF/jsp/'
        for key, names in forms.items():
            for view in names:
                name = prefix + JSP.get(view, f'form/{view}.jsp')
                if oscar and key in OSCAR_ABSENT:
                    if name in files:
                        faults.append('unexpected OSCAR source for ' + key)
                else:
                    check(name)
        configs = (['WEB-INF/struts-config.xml'] if oscar else
                   [CLASSES + 'struts-form.xml', CLASSES + 'struts-billing.xml'])
        routes = Counter()
        for name in configs:
            if not check(name):
                continue
            root = ElementTree.fromstring(archive.read(name))
            for action in root.findall('.//{*}action'):
                route = action.get('path' if oscar else 'name', '').lstrip('/')
                if route in ACTIONS.values():
                    routes[route] += 1
                    check_class(action.get('type' if oscar else 'class', ''))
        for view, route in ACTIONS.items():
            if routes[route] != 1:
                faults.append(f'{view} expected one action {route}, found {routes[route]}')
    require(not faults, f'{role}: ' + ', '.join(faults))
    return classes


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ('oscar', 'carlos', 'candidate'):
        parser.add_argument('--' + name, type=Path, required=True)
    args = parser.parse_args()
    forms = inventory(DOCS)
    summary = {}
    for role, path in vars(args).items():
        with ZipFile(path) as archive:
            classes = inspect_war(archive, role, forms)
            corrupt = archive.testzip()
            require(corrupt is None, f'{role} corrupt member {corrupt}')
        stamp = digest(path)
        if role == 'oscar':
            require(stamp == OSCAR_5036, 'OSCAR WAR differs from the pinned 19.5036 build')
        summary[role] = {'sha256': stamp, 'classes': classes}
    print(json.dumps({'artifacts': summary, 'workflows': len(forms),
                      'bundled': sorted(read_catalog(BUNDLED.read_bytes(), version=1)),
                      'views': sum(map(len, forms.values())), 'oscarAbsent': sorted(OSCAR_ABSENT),
                      'separatePilot': sorted(PILOTS), 'scope': 'static preflight only'}, indent=2))


if __name__ == '__main__':
    try:
        main()
    except (BadZipFile, ElementTree.ParseError, OSError, ValueError) as exc:
        sys.exit(f'Native-form comparator error: {exc}')
