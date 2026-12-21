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
"""Check native form package integrity, schemas and references. Generate the review index."""
import argparse
from collections import Counter
import hashlib
from html import escape
import json
from pathlib import Path
import re
import sys

try:
    from jsonschema import Draft202012Validator
    from jsonschema.exceptions import SchemaError
except ImportError as exc:
    raise SystemExit("Install jsonschema 4.26.0 in your Python environment to run this check.") from exc

ROOT = Path(__file__).resolve().parents[1]
DOCS = ROOT / 'docs/native-forms'
OUTPUT = DOCS / 'specifications.md'
CATALOG = ROOT / 'src/main/resources/native-forms/catalog.json'
BRANCH = 'feature/configurable-native-forms'
SCHEMAS = ('manifest', 'form', 'capabilities', 'presentation', 'screen', 'rules', 'scoring', 'geometry')


def require(condition, message):
    if not condition:
        raise ValueError(message)


def unique_keys(items):
    result = {}
    for key, value in items:
        require(key not in result, f'Duplicate JSON property {key!r}')
        result[key] = value
    return result


def reject_constant(token):
    raise ValueError(f'Invalid JSON number {token}')


def decode(data, path):
    try:
        return json.loads(data.decode('utf-8'), object_pairs_hook=unique_keys, parse_constant=reject_constant)
    except (RecursionError, ValueError) as exc:
        raise ValueError(f'{path} {exc}') from exc


def validators():
    result = {}
    for path in sorted((DOCS / 'schema').glob('*.schema.json')):
        schema = decode(path.read_bytes(), path)
        require(schema['$schema'] == 'https://json-schema.org/draft/2020-12/schema', f'Unexpected dialect in {path}')
        require(schema['$id'] == f'https://carlos-emr.github.io/native-forms/v1/{path.name}', f'Wrong ID in {path}')
        Draft202012Validator.check_schema(schema)
        result[path.name.removesuffix('.schema.json')] = Draft202012Validator(schema)
    require(set(SCHEMAS) <= result.keys(), f'Missing schemas {set(SCHEMAS) - result.keys()}')
    return result


def validate(validator, value, path):
    try:
        error = next(validator.iter_errors(value), None)
    except RecursionError as exc:
        raise ValueError(f'{path} excessive JSON nesting') from exc
    if error:
        detail = error
        while detail.context:
            detail = max(detail.context, key=lambda e: len(e.absolute_path))
        raise ValueError(f'{path} {detail.json_path} {detail.message[:220]}')


def inventory(repos):
    matrix = (DOCS / 'matrix.md').read_text(encoding='utf-8')
    rows = re.findall(
        r'^\| \[([^\]]+)\]\(https://github.com/carlos-emr/(carlos-forms(?:-rourke)?)/tree/[^)]+/([\w-]+)\) \| (\d+) \|',
        matrix, re.M)
    keys = {key for _, _, key, _ in rows}
    require(len(rows) == len(keys) == 61, 'Reconcile the 61 unique native form workflows with matrix.md')
    for name, directory in repos.items():
        expected = {key for _, repo, key, _ in rows if repo == name}
        found = {p.name for p in directory.iterdir() if p.is_dir() and not p.name.startswith('.')}
        require(found == expected, f'{name} inventory differs from matrix.md for {sorted(found ^ expected)}')
    return rows


def catalog(path):
    policy = decode(path.read_bytes(), path)
    require(type(policy['format']) is int and policy['format'] == 2 and
            isinstance(policy['releases'], list) and 0 < len(policy['releases']) <= 512, f'Unexpected host policy {path}')
    releases = {}
    views = set()
    for route in policy['releases']:
        key = route['id']
        require(key not in releases, f'Repeated host policy for {key}')
        require(isinstance(route['required'], bool) and isinstance(route['views'], list)
                and 0 < len(route['views']) <= 128, f'Invalid route for {key}')
        hashes = route['manifests']
        require(isinstance(hashes, list) and 0 < len(hashes) == len(set(hashes)) <= 128
                and all(re.fullmatch('[0-9a-f]{64}', h) for h in hashes),
                f'Invalid manifest list for {key}')
        require(route.get('active') in hashes,
                f'Wrong active policy for {key}')
        for view in route['views']:
            require(view not in views, f'Repeated native route {view}')
            views.add(view)
        releases[key] = route
    return releases


def package(directory, schemas):
    require(not directory.is_symlink(), f'Unexpected symlink {directory}')
    files = {}
    for path in directory.rglob('*'):
        require(not path.is_symlink(), f'Unexpected symlink {path}')
        if not path.is_dir():
            require(path.is_file(), f'Unexpected file {path}')
            files[path.relative_to(directory).as_posix()] = path
    path = files.pop('manifest.json')
    raw = path.read_bytes()
    manifest = decode(raw, path)
    validate(schemas['manifest'], manifest, path)
    expected = manifest['sha256']
    require(files.keys() == expected.keys(), f'{path} unmatched files {sorted(files.keys() ^ expected.keys())}')
    payload = {}
    for name, file in files.items():
        data = file.read_bytes()
        require(hashlib.sha256(data).hexdigest() == expected[name], f'SHA-256 mismatch for {file}')
        if file.suffix == '.png' and 'assets/geometry.json' in files:
            # The installed-form service accepts only PNGs with a valid signature and bounded IHDR dimensions.
            require(len(data) >= 45 and data.startswith(b'\x89PNG\r\n\x1a\n\0\0\0\rIHDR'),
                    f'Invalid PNG header for {file}')
            width = int.from_bytes(data[16:20], 'big')
            height = int.from_bytes(data[20:24], 'big')
            require(0 < width * height <= 16_777_216, f'Invalid PNG dimensions for {file}')
        if file.suffix == '.json':
            value = decode(data, file)
            if file.stem in SCHEMAS:
                validate(schemas[file.stem], value, file)
            payload[name] = value
    return manifest, hashlib.sha256(raw).hexdigest(), payload


def text_at(form, pointer):
    """Schemas restrict pointer segments to literal keys and canonical array indices."""
    node = form
    for token in pointer.split('/')[1:]:
        node = node[int(token)] if isinstance(node, list) else node[token]
    require(isinstance(node, str) and node.strip(), f'Missing display text at {pointer}')
    return ' '.join(node.split())


def display(form, presentation, screen):
    for pointer in presentation.get('labels', {}):
        text_at(form, pointer)
    fields = form['fields']
    for key, paths in screen.get('accessibleNames', {}).items():
        require(key in fields, f'Unknown accessible name field {key}')
        name = ' '.join(text_at(form, path) for path in paths)
        require(len(name.encode('utf-16-le')) <= 4096 and not re.search(r'[\x00-\x1f\x7f-\x9f]', name),
                f'Invalid accessible name for {key}')
    for key in screen.get('textCounters', {}):
        require(fields[key]['type'] == 'textarea', f'Counter requires a textarea for {key}')


def geometry_items(items, depth=0, inline=False):
    """Traverse the closed layout tree in display order, keeping captions non-interactive."""
    require(depth <= 40, 'Excessive geometry nesting')
    for node in items:
        require(not inline or isinstance(node, str) or node['kind'] == 'element',
                'Interactive content in geometry caption')
        yield node
        if isinstance(node, dict) and 'items' in node:
            yield from geometry_items(node['items'], depth + 1, inline or node['kind'] == 'caption')


def geometry(payload, assets):
    """Check cross-file invariants that JSON Schema cannot express."""
    layout = payload['assets/geometry.json']
    form = payload['form.json']
    workflow = payload['assets/workflow.json']
    fields = form['fields']
    pages = layout['pages']
    count = len(pages)
    # native-form-questionnaire.py verifies the complete embedded layout against these assets.
    questionnaire = payload.get('assets/questionnaire.json')
    require(isinstance(questionnaire, dict) and questionnaire.get('resourceType') == 'Questionnaire',
            'Geometry requires a Questionnaire')
    require(isinstance(workflow, dict), 'Geometry requires a workflow')
    notes = workflow.get('referenceNotes') == 'assets/notes.pdf' and 'assets/notes.pdf' in assets
    require(type(layout['format']) is int and count == len(form['pages']), 'Invalid geometry format or page count')
    nav = layout['navigation']
    actions = workflow.get('pages', [])
    require(isinstance(actions, list) and all(isinstance(page, dict) for page in actions),
            'Invalid geometry workflow pages')
    if nav['mode'] == 'single':
        require(count == 1 and form['profile'] == 'simple' and len(actions) == 1, 'Invalid single-page geometry')
    elif nav['mode'] == 'variant':
        require(count == 2 == len(actions) and form['profile'] == 'simple', 'Invalid variant navigation')
    elif nav['mode'] == 'routed':
        require(count >= 2 and count == len(actions) and form['profile'] == 'simple', 'Invalid routed navigation')
    elif nav['mode'] == 'pager':
        require(len(nav['labels']) == len(nav['trailingLines']) == count == len(actions)
                and form['profile'] == 'simple', 'Incomplete record navigation')
    elif nav['mode'] in ('links', 'spread'):
        spread = nav['mode'] == 'spread'
        if spread:
            require(count > 1 and form['profile'] == 'visit-grid' and 'pages' not in workflow
                    and workflow.get('banner') == 'assets/banner.png' and 'assets/banner.png' in assets,
                    'Invalid combined guide')
        else:
            require(len(nav['labels']) == count, 'Unbound guide labels')
        require(all(nav['trailingNodes'] <= len(p['items']) for p in pages), 'Incomplete guide navigation')
        if nav.get('calendar') == 'text':
            require(all(not f.get('readOnly') for f in fields.values() if f.get('valueType') == 'date'),
                    'Manual dates must remain editable')
        if 'graphSides' in nav:
            require(len(nav['graphSides']) == count, 'Graph placement missing')
        labels = {'save': 'Save', 'saveExit': 'Save and Exit', 'exit': 'Exit', 'browserPrint': 'Print'}
        if spread:
            labels['about'] = 'About'
        positions = set()
        for item in nav.get('actionLabels', []):
            position = item['page'], item['side'], item['key']
            require(type(item['page']) is int and item['page'] <= count and position not in positions
                    and labels[item['key']] == item['text'].strip(), 'Unexpected guide action')
            positions.add(position)
    elif nav['mode'] == 'rows':
        links = [link for row in nav['rows'] for link in row]
        require(len(actions) == len(nav['labels']) == count, 'Unbound geometry navigation labels or workflow')
        require(all(type(link) is int for link in links) and sorted(links) == list(range(1, count + 1)),
                'Repeated or unreachable geometry page')
    else:
        if 'bannerWidth' in nav:
            require(workflow.get('banner') in assets and re.fullmatch(r'(?:[1-9][0-9]?|100)%', nav['bannerWidth']),
                    'Missing banner or invalid banner width')
        tail = nav['trailingNodes']
        require(type(tail) is int and all(tail <= len(page['items']) for page in pages), 'Invalid footer position')

    # Each action belongs to one control on its declared page, including the first key of a bulk action.
    manual = workflow.get('manualDates', [])
    require(isinstance(manual, list) and len(manual) == len(set(manual))
            and all(nav['mode'] == 'routed' and fields.get(key, {}).get('valueType') == 'date'
                    and not fields[key].get('readOnly') for key in manual), 'Invalid manually entered dates')
    expected = Counter((field['page'], 'calendar', key) for key, field in fields.items()
                       if field.get('valueType') == 'date' and nav.get('calendar') != 'text' and key not in manual)
    def resets(items):
        for item in items:
            if isinstance(item, dict):
                if item.get('kind') == 'reset':
                    yield item
                yield from resets(item.get('items', []))

    for number, panel in enumerate(form['pages'], 1):
        for node in resets(panel['items']):
            expected[number, 'reset', (tuple(node['keys']), node['value'])] += 1

    def writable_text(key, page=1):
        field = fields.get(key, {})
        require(nav['mode'] in ('single', 'pager', 'routed') and field.get('page') == page
                and field.get('type') == 'text' and not field.get('readOnly')
                and 'valueType' not in field and 'measurement' not in field, 'Invalid workflow field')
        return key

    catalogue = nav.get('surface') == 'catalogue'
    require(catalogue == ('catalogues' in workflow)
            and all(catalogue == ('print' in p) for p in pages), 'Unexpected catalogue report')
    for number, page in enumerate(pages if catalogue else [], 1):
        report = page['print']
        printed = Counter(d['key'] for d in report['details'])
        printed[report['comments']['key']] += 1
        groups = [g for g in workflow['catalogues'] if g['page'] == number]
        require(len(groups) == len(report['groups']), 'Mismatched printed groups')
        for group, row in zip(groups, report['groups']):
            require(group['keys'] and group['choices'] and group['keys'][0] == row['target']
                    and group['other'] == row['other'], 'Invalid printed slot')
            printed[writable_text(row['other'], number)] += 1
            for key in group['keys']:
                printed[writable_text(key, number)] += 1
            for code in group['choices']:
                expected[number, 'catalogue', (row['target'], code)] += 1
        require(printed == Counter(key for key, f in fields.items() if f['page'] == number),
                'Incomplete printed clinical fields')
    if 'growth' in workflow:
        require(nav['mode'] == 'single', 'Growth charts require a single sheet')
        expected[1, 'referenceLabel', None] += 1
        for series in workflow['growth']['selections']:
            for selection in series:
                expected[1, 'growthPrint', selection] += 1
    if 'secondaryProvider' in workflow:
        require(nav['mode'] == 'routed' and workflow['secondaryProvider'] != workflow.get('providerTarget'),
                'Invalid secondary provider')
        expected[1, 'provider', writable_text(workflow['secondaryProvider'])] += 1
    if 'providerTarget' in workflow:
        expected[1, 'provider', writable_text(workflow['providerTarget'])] += 1
    def expect_sync(targets, number):
        require(isinstance(targets, list) and targets and
                len({writable_text(key, number) for key in targets}) == len(targets), 'Invalid demographic fields')
        expected[number, 'sync', None] += 1

    if 'syncTargets' in workflow:
        require(count == 1, 'Unexpected demographic copy')
        expect_sync(workflow['syncTargets'], 1)
    if 'syncTargetsByPage' in workflow:
        groups = workflow['syncTargetsByPage']
        require(nav['mode'] in ('pager', 'routed') and isinstance(groups, list) and len(groups) == count, 'Invalid demographic groups')
        for number, targets in enumerate(groups, 1):
            expect_sync(targets, number)
    if 'timing' in workflow:
        date_times = workflow['timing']['dateTimes']
        require(isinstance(date_times, list) and (not date_times or count == 1), 'Invalid date and time fields')
        for key in date_times:
            expected[1, 'calendar', writable_text(key)] += 1
    for number, action in enumerate(actions, 1):
        for bulk in action.get('bulkChoices', []):
            expected[number, 'bulk', bulk['keys'][0]] += 1
        if 'multiSelect' in action:
            expected[number, 'multi', action['multiSelect']['key']] += 1
        for key in action.get('imports', {}):
            expected[number, 'imports', key] += 1
    require(all(total == 1 for total in expected.values()), 'Repeated workflow action')

    observations = workflow.get("worksheet", {})
    require((nav.get('surface') == 'observations') == bool(observations), 'Invalid observation surface')
    for group in ('facts', 'regions', 'clear'):
        keys = observations.get(group, [])
        require(not observations or (isinstance(keys, list) and keys and len(set(keys)) == len(keys)),
                'Invalid observation bindings')
        for key in keys:
            expected[1, group, key] += 1

    placed = set()
    mirrors = set()
    slots = Counter()
    clear_buttons = set()
    has_referral = False
    total = 0
    variant = nav['mode'] == 'variant'
    require(sum('savedPrint' in p for p in pages) == int('savedDetails' in workflow), 'Missing saved preview')
    for number, page in enumerate(pages, 1):
        if variant:
            expected[number, 'footer', None] += 1
        if 'savedPrint' in page:
            require(variant, 'Unexpected stored preview')
            keys = Counter(key for key, f in fields.items() if f['page'] == number)
            keys.update(workflow['savedDetails'])
            shown = Counter()
            for part in geometry_items(page['savedPrint']['items']):
                if isinstance(part, str):
                    continue
                require(part['kind'] in ('saved', 'element'), 'Unexpected preview control')
                if part['kind'] == 'saved':
                    shown[part['key']] += 1
            require(shown == keys and all(n == 1 for n in shown.values()), 'Incomplete stored preview')
        navigation = set()
        buttons = set()
        for node in geometry_items(page['items']):
            total += 1
            require(total <= 50_000, 'Too many geometry nodes')
            if isinstance(node, str):
                continue
            kind = node['kind']
            target = node.get('target')
            if target is not None:
                require(target in fields and fields[target]['page'] == number,
                        f'Invalid geometry target {target} on page {number}')
            require(kind != 'saved', 'Unexpected stored field')
            if kind in ('page', 'action', 'report', 'hint') or 'command' in node:
                require(nav['mode'] == 'routed', 'Unexpected record control')
            if 'region' in node:
                slots[number, 'regions', node['region']] += 1
            if 'whenFact' in node:
                require(node['whenFact'] in observations.get('facts', []), 'Invalid fact condition')
            if kind == 'fact':
                slots[number, 'facts', node['name']] = 1
            elif kind == 'toggle':
                require(observations and set(node['section']) <= {'details', *observations['regions']},
                        'Invalid region toggle')
            elif kind == 'clearChoice':
                require(fields[target]['type'] == 'radio', 'Invalid choice target')
                slots[number, 'clear', target] += 1
            elif kind == 'page':
                require(number != node['page'] <= count, 'Invalid linked page')
                if not node.get('view'):
                    navigation.add(node['page'])
            elif kind == 'action':
                buttons.add(node['action'])
            elif kind == 'footer':
                slots[number, 'footer', None] += 1
            elif kind == 'planner':
                require(variant, 'Unexpected planner')
            elif kind == 'display':
                record_detail = node['value'] not in ('age', 'sex')
                require(record_detail == (nav['mode'] == 'single'), 'Incompatible display context')
            elif kind == 'field':
                key = node['key']
                require(key in fields and fields[key]['page'] == number and key not in placed,
                        f'Unknown, duplicate or displaced field {key} on page {number}')
                if 'command' in node:
                    command = node['command']
                    unit = command['op'] == 'weight-unit'
                    require(not fields[key].get('readOnly') and fields[key]['type'] == ('select' if unit else 'text')
                            and all(q != key and fields.get(q, {}).get('type') == 'text'
                                    for q in command.get('inputs', [])), 'Invalid command operands')
                if 'rowSizing' in node:
                    require(fields[key]['type'] == 'textarea' and node['rowSizing'] == 'line-count',
                            'Invalid textarea sizing rule')
                if 'referral' in node:
                    mapping = node['referral']
                    require(nav['mode'] == 'single' and not has_referral, 'Invalid referral selection')
                    roles = {role: mapping[role] for role in ('name', 'address', 'phone', 'fax')}
                    roles['number'] = key
                    require(len(set(roles.values())) == len(roles), 'Duplicate referral destination')
                    for role, destination in roles.items():
                        field = fields.get(destination, {})
                        require(field.get('page') == number and not field.get('readOnly') and
                                'valueType' not in field and 'measurement' not in field and
                                (field.get('type') == 'text' or (role == 'address' and field.get('type') == 'textarea')),
                                'Invalid referral destination')
                    has_referral = True
                if 'suggestions' in node:
                    options = node['suggestions']
                    values = {item if isinstance(item, str) else item['value'] for item in options}
                    require(fields[key]['type'] == 'text' and len(values) == len(options),
                            f'Invalid or repeated suggestions for {key}')
                placed.add(key)
            elif kind == 'mirror':
                key = node['key']
                require(key in placed and fields[key]['page'] < number and (number, key) not in mirrors
                        and fields[key]['type'] in ('text', 'textarea'), f'Invalid mirror {key} on page {number}')
                mirrors.add((number, key))
            elif kind == 'reset':
                slots[number, 'reset', (tuple(node['keys']), node['value'])] += 1
            elif kind == 'caption':
                require(not node.get('notes') or notes, 'Missing reference notes for geometry caption')
                require(not target or fields[target].get('measurement') in ('WT', 'HT', 'HEAD', 'BP', 'HR'),
                        f'Unknown measurement for {target}')
            elif kind == 'image':
                require(node['asset'] in assets, f'Unknown geometry image {node["asset"]}')
            elif kind == 'icon' and node['icon'] == 'clear':
                require(target in fields and fields[target].get('valueType') == 'date' and target not in clear_buttons,
                        'Repeated or invalid clear button')
                clear_buttons.add(target)
            elif kind == 'icon' and node['icon'] == 'calendar':
                slots[number, 'calendar', target] += 1
            elif kind in ('growthPrint', 'referenceLabel'):
                slots[number, kind, node.get('selection')] += 1
            elif kind == 'catalogue':
                slots[number, kind, (target, node['code'])] += 1
            elif kind in ('bulk', 'multi', 'imports', 'provider', 'sync'):
                slots[number, kind, target] += 1
        if nav['mode'] == 'routed':
            require(navigation == set(range(1, count + 1)) - {number} and buttons == set(form['actions']),
                    'Routed page omits navigation or actions')
    require(placed == fields.keys(), f'Geometry omits fields {sorted(fields.keys() - placed)}')
    require(slots == expected,
            f'Geometry actions missing {sorted(expected - slots)}, unexpected {sorted(slots - expected)}')


def variants(payload, schemas, screen):
    """Check both legacy stored-page mappings and origin-specific releases."""
    workflow = payload['assets/workflow.json']
    alternatives = {}
    pages = set(workflow.get('storedPages', {}).values()) - {'form.json'}
    numeric = 'assets/numeric-pages.json'
    require(pages == ({numeric} if numeric in payload else set()), 'Missing or unbound stored pages')
    if numeric in payload:
        require('assets/geometry-numeric.json' in payload, 'Missing numeric page geometry')
        alternatives['numeric'] = 'assets/numeric-pages.json'
        validate(schemas['form'], payload[numeric], numeric)
    if 'sourceSpecificHistory' in workflow:
        origins = workflow['sourceSpecificHistory']
        require(isinstance(origins, dict) and origins, 'Missing historical inventory')
        require(len(set(origins.values())) == len(origins), 'Duplicate history reference')
        for name in set(origins.values()):
            match = re.fullmatch(r'assets/history-([A-Za-z0-9_-]+)[.]json', name)
            require(match and match[1] != 'numeric', 'Invalid history reference')
            alternatives[match[1]] = name
            validate(schemas['form'], payload[name], name)
            layout = f'assets/presentation-{match[1]}.json'
            if layout in payload:
                validate(schemas['presentation'], payload[layout], layout)
            display(payload[name], payload.get(layout, {}), screen)
    require({name for name in payload if name.startswith('assets/history-') and name.endswith('.json')}
            <= set(alternatives.values()),
            'Unbound history layout')
    require({name for name in payload if name.startswith('assets/presentation-') and name.endswith('.json')}
            <= {f'assets/presentation-{suffix}.json' for suffix in alternatives}, 'Unbound presentation')
    require({name for name in payload if name.startswith('assets/questionnaire-')} ==
            {f'assets/questionnaire-{suffix}.json' for suffix in alternatives},
            'Missing or unbound alternate Questionnaire')
    require({name for name in payload if name.startswith('assets/geometry-') and name.endswith('.json')} <=
            {f'assets/geometry-{suffix}.json' for suffix in alternatives if 'assets/geometry.json' in payload},
            'Unbound alternate geometry')
    return alternatives


def candidate_assets(payload, features):
    flow = payload['assets/workflow.json']
    require(flow['format'] == 1, 'Unknown workflow format')
    for section in [flow, *flow.get('pages', [])]:
        if isinstance(section, dict):
            require(section.get('pendingHostCapabilities', []) == [], 'Unresolved host requirements')
    screen = payload.get('assets/screen.json', {})
    require(('character-count' in features) == bool(screen.get('textCounters')), 'Counter declaration mismatch')
    scores = [rule for rule in flow.get('calculations', []) if rule.get('operation') == 'weightedSum']
    require(all(rule.get('transient') is True for rule in scores), 'Expected a transient weighted sum')
    if 'scores' in flow:
        require(isinstance(flow['scores'], list) and flow['scores'], 'Missing score terms')
    require(len(scores) + ('assets/scoring.json' in payload) + ('scores' in flow) == int('weighted-sum' in features),
            'Scoring declaration mismatch')
    require('assets/rules.json' not in payload or 'action-completion' in features, 'Undeclared completion rules')
    require('sourceSpecificHistory' not in flow or 'historical-provenance' in features, 'Undeclared historical variants')
    if 'assets/scoring.json' in payload:
        score = payload['assets/scoring.json']
        fields = payload['form.json']['fields']
        require(len(score['inputs']) == len(score['weights']), 'Different input and weight counts')
        require(all(fields[k]['type'] == 'checkbox' for k in score['inputs']) and score['output'] in fields,
                'Unresolved score bindings')


def verify_profiles(payload, release):
    require('assets/questionnaire.json' in payload, 'Missing primary Questionnaire')
    expected_profile = 'https://carlos-emr.github.io/native-forms/StructureDefinition/native-questionnaire|1.0.0'
    for name, resource in payload.items():
        if name.startswith('assets/questionnaire') and name.endswith('.json'):
            require(isinstance(resource, dict) and resource.get('resourceType') == 'Questionnaire'
                    and resource.get('version') == release and resource.get('meta') == {'profile': [expected_profile]},
                    f'{name} must declare specification v1 and the form release')


def audit(directory, title, count, schemas, qualification, bootstrap):
    key = directory.name
    manifest, digest, payload = package(directory, schemas)
    verify_profiles(payload, manifest['release'])
    form = payload['form.json']
    contract = payload['assets/capabilities.json']
    routes = payload['assets/routes.json']
    storage = payload['assets/storage.json']
    require(key == manifest['id'] == form['id'] == routes['id'] == storage['id'] ==
            payload['assets/qualification.json']['id'] == contract['form'], 'Mismatched package identity')
    require(contract['edition'] == form['edition'] == manifest['edition']
            and form['locale'] == manifest['language'] and form['license'] == manifest['license'],
            'Mismatched package metadata')
    require(title == routes['name'] and len(form['fields']) == int(count),
            'Chart label or field count differs from matrix')
    require(routes.get('table') == storage.get('parent', {}).get('table'), 'Route and storage disagree')
    features = set(contract['requires'])
    for number, check in enumerate(contract['checks'], start=1):
        require(check['feature'] in features, f'Check {number} references an undeclared feature')
        missing = set(check['fields']) - form['fields'].keys()
        require(not missing, f'Check {number} references unknown fields {sorted(missing)}')
    screen = payload.get('assets/screen.json', {})
    display(form, payload.get('assets/presentation.json', {}), screen)
    alternatives = variants(payload, schemas, screen)
    if 'assets/geometry.json' in payload:
        geometry(payload, manifest['sha256'])
        for suffix, legacy in alternatives.items():
            alternate = f'assets/geometry-{suffix}.json'
            if alternate in payload:
                validate(schemas['geometry'], payload[alternate], alternate)
            variant = dict(payload)
            variant['assets/geometry.json'] = payload.get(alternate, payload['assets/geometry.json'])
            variant['assets/questionnaire.json'] = payload[f'assets/questionnaire-{suffix}.json']
            variant['form.json'] = payload[legacy]
            geometry(variant, manifest['sha256'])
    require((contract['scope'] == 'candidate') == (key in qualification), 'Scope differs from qualification policy')
    if key in qualification:
        route = qualification[key]
        require(route['active'] == digest, 'Qualification digest differs from the active manifest')
        require(route['table'] == routes['table'], 'Qualification table differs from routes')
        if key in bootstrap:
            require(bootstrap[key]['active'] == digest, 'Bootstrap digest differs from the active manifest')
            require(bootstrap[key]['required'] is False, 'Bundled routes must remain optional')
            require(bootstrap[key].get('unmarked') == route.get('unmarked'), 'Unmarked history policies disagree')
            require(set(bootstrap[key]['manifests']) == set(route['manifests']), 'Approved manifest lists disagree')
            require(all(bootstrap[key][k] == route[k] for k in ('views', 'family', 'formClass', 'table')),
                    'Bootstrap and qualification routes disagree')
        if 'reference-document' in features:
            require('assets/notes.pdf' in manifest['sha256'], 'Reference document missing')
        candidate_assets(payload, features)
    return contract


def report(rows, bootstrap):
    counts = Counter(feature for _, _, spec in rows for feature in spec['requires'])
    cases = sum(len(spec['checks']) for _, _, spec in rows)
    gaps = sum(len(spec['gaps']) for _, _, spec in rows)
    out = [
        '# Native form specifications',
        '',
        f'The [inventory](matrix.md) covers **{len(rows)} workflows**. The packages declare **{len(counts)} features**, '
        f'**{cases} acceptance scenarios** and **{gaps} open findings**. Scenarios describe expected behavior. '
        'See [verification](verification.md) for actual test results and [the source review](capabilities.md) for legacy behavior.',
        '',
        'Each link opens the package requirements on the working branch. The feature list describes what the workflow needs, '
        'including operations that CARLOS may still need to implement. An empty findings list leaves the shared clinical, '
        'historical data, licensing and release checks in place.',
        '',
        f'The [bootstrap catalog](../../src/main/resources/native-forms/catalog.json) allows specific releases for '
        + ', '.join(f'`{key}`' for key in sorted(bootstrap)) + '. '
        'The [qualification catalog](qualification-catalog.json) pins a manifest for each candidate. '
        'A catalog entry alone establishes neither a deployed installation nor approval to retire the legacy workflow.',
    ]
    for scope, heading in [('candidate', 'Candidate adapters'), ('review', 'Review only')]:
        matches = [(title, repo, spec) for title, repo, spec in rows if spec['scope'] == scope]
        out.extend(['', f'## {heading} ({len(matches)})', '',
                    '| Form | Scenarios | Required features | Open findings |', '|---|---:|---|---|'])
        for title, repo, spec in matches:
            href = f"https://github.com/carlos-emr/{repo}/blob/{BRANCH}/{spec['form']}/assets/capabilities.json"
            required = ', '.join(sorted(spec['requires']))
            findings = ' '.join(escape(gap).replace('|', '&#124;') for gap in spec['gaps']) or 'None listed.'
            out.append(f"| [{title}]({href}) | {len(spec['checks'])} | {required} | {findings} |")
    out.extend([
        '', '## Reproduce this index', '',
        'Use Python 3.10 or later with [jsonschema 4.26.0](https://pypi.org/project/jsonschema/4.26.0/) and '
        'matching checkouts of both package repositories. From the CARLOS root, run the following command.', '',
        '```sh',
        'python3 scripts/native-form-specifications.py --forms ../carlos-forms --rourke ../carlos-forms-rourke --check',
        '```', '',
        'Omit `--check` to regenerate this page. The script reads both repositories, verifies the package hashes, '
        'validates the [CARLOS schemas](schema/), checks scenario references and compares candidate digests with host policy. '
        'CARLOS checks adapter support and localization separately. Clinical acceptance still requires '
        'running the scenarios with appropriate test records and reviewing the results.',
        ''
    ])
    return '\n'.join(out)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--forms', required=True, type=Path, help='carlos-forms checkout')
    parser.add_argument('--rourke', required=True, type=Path, help='carlos-forms-rourke checkout')
    parser.add_argument('--check', action='store_true', help='fail on a stale index without writing it')
    args = parser.parse_args()
    repos = {'carlos-forms': args.forms, 'carlos-forms-rourke': args.rourke}
    schemas = validators()
    entries = inventory(repos)
    qualification = catalog(DOCS / 'qualification-catalog.json')
    bootstrap = catalog(CATALOG)
    require(bootstrap.keys() <= qualification.keys() <= {key for _, _, key, _ in entries}, 'Unknown policy workflow')
    rows = []
    for title, repo, key, count in entries:
        try:
            spec = audit(repos[repo] / key, title, count, schemas, qualification, bootstrap)
        except (IndexError, KeyError, TypeError, ValueError) as exc:
            raise ValueError(f'Invalid package {key} ({exc})') from exc
        rows.append((title, repo, spec))
    result = report(rows, bootstrap)
    if args.check:
        require(OUTPUT.read_text(encoding='utf-8') == result, f'Stale {OUTPUT.name}, regenerate without --check')
    else:
        OUTPUT.write_text(result, encoding='utf-8')
    print(f'Validated {len(rows)} packages and {len(qualification)} candidate digests. '
          f'{"Checked" if args.check else "Updated"} {OUTPUT.name}.')


if __name__ == '__main__':
    try:
        main()
    except (OSError, ValueError, KeyError, TypeError, SchemaError) as error:
        sys.exit(str(error))
