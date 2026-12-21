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
"""Compile reviewed CARLOS form sources into the constrained FHIR R4 Questionnaire format."""
import argparse
import base64
import copy
import json
import re
from pathlib import Path

BASE = 'https://carlos-emr.github.io/native-forms/'
LAYOUT = BASE + 'StructureDefinition/native-layout'
VERSION_ALGORITHM = 'http://hl7.org/fhir/StructureDefinition/artifact-versionAlgorithm'
ALGORITHM_SYSTEM = 'http://hl7.org/fhir/version-algorithm'
CRITICAL = 'http://hl7.org/fhir/uv/sdc/StructureDefinition/sdc-rendering-criticalExtension'
RIGHTS = ('Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-only '
          'for original CARLOS contributions. Clinical content and inherited material retain their '
          'applicable rights. See LICENSE.md.')
ROURKE = ('Rourke Baby Record. Use subject to the applicable licence and attribution in LICENSE.md. '
          'No additional rights are granted by this Questionnaire.')


def layouts(directory, files):
    """Require a distinct, declared Questionnaire for every installed layout."""
    result = {'form.json': ''}
    if 'assets/numeric-pages.json' in files:
        result['assets/numeric-pages.json'] = '-numeric'
    for path in sorted((directory / 'assets').glob('history-*.json')):
        suffix = path.stem.removeprefix('history-')
        name = f'assets/{path.name}'
        if name not in files or not re.fullmatch(r'[A-Za-z0-9_-]+', suffix) or suffix == 'numeric':
            raise ValueError(f'Invalid historical layout {path}')
        result[name] = '-' + suffix
    existing = {p.name for p in (directory / 'assets').glob('questionnaire*.json')}
    expected = {f'questionnaire{suffix}.json' for suffix in result.values()}
    if existing - expected:
        raise ValueError(f'Unbound Questionnaires in {directory}: {sorted(existing - expected)}')
    return result


def read(path):
    return json.loads(path.read_text(encoding='utf-8'))


def prompt(source, pointers):
    """Reuse only reviewed wording in the layout. Never promote a database key to a clinical prompt."""
    parts = []
    for pointer in pointers:
        current = source
        for step in pointer.split('/')[1:]:
            current = current[int(step)] if isinstance(current, list) else current[step]
        if not isinstance(current, str) or not current.strip():
            raise ValueError(f'Invalid text reference {pointer}')
        parts.append(' '.join(current.split()))
    return ' '.join(parts)


def question(key, field, source, names):
    kind = field['type']
    semantic = field.get('valueType')
    value_type = {'checkbox': 'boolean', 'radio': 'boolean', 'textarea': 'text',
                  'text': semantic or 'string', 'select': 'choice'}[kind]
    item = {'linkId': key, 'type': value_type}
    if key in names:
        item['text'] = prompt(source, names[key])
    for name in ['readOnly', 'required']:
        if name in field:
            item[name] = field.pop(name)
    if value_type in ('string', 'text') and 'maxlength' in field:
        item['maxLength'] = field.pop('maxlength')
    if kind == 'select':
        options = []
        for pos, (code, display) in enumerate(field.pop('options')):
            if code:
                # SDC sdc-base-2. Reused local codes can mean different things on other questions.
                system = BASE + 'CodeSystem/' + source['id'] + '/' + key
                options.append({'valueCoding': {'system': system, 'code': code, 'display': display}})
            elif not display and 'emptyOption' not in field:
                field['emptyOption'] = pos
            else:
                raise ValueError(f'Unrepresentable empty choice for {key}')
        if options:
            item['answerOption'] = options
        else:
            # A dynamic menu with only a blank placeholder has no invented coded answer set.
            item['type'] = 'string'
    return item


def compile_form(directory, filename, suffix, release, rourke):
    source = read(directory / filename)
    template = copy.deepcopy(source)
    extension = {'format': 1, 'template': template}
    for name in ('screen', 'presentation', 'rules', 'scoring', 'geometry'):
        variant = suffix if name == 'presentation' or (
            name == 'geometry' and (directory / 'assets' / f'geometry{suffix}.json').exists()) else ''
        asset = directory / 'assets' / f'{name}{variant}.json'
        if asset.exists():
            extension[name] = read(asset)
    names = extension.get('screen', {}).get('accessibleNames', {})
    groups = []
    for number, page in enumerate(template['pages'], 1):
        group = {'linkId': 'page-' + str(number), 'text': page.pop('label')}
        children = [question(key, field, source, names) for key, field in template['fields'].items()
                    if field['page'] == number]
        group['type'] = 'group' if children else 'display'
        if children:
            group['item'] = children
        groups.append(group)
    language = template.pop('locale')
    title = template.pop('title')
    data = json.dumps(extension, ensure_ascii=False, separators=(',', ':')).encode()
    attachment = {'contentType': 'application/json', 'data': base64.b64encode(data).decode('ascii')}
    extensions = [{'url': LAYOUT, 'valueAttachment': attachment}]
    # SDC sdc-2 and sdc-3. Package releases use plain major.minor.patch versions.
    if not re.fullmatch(r'(?:0|[1-9][0-9]*)(?:\.(?:0|[1-9][0-9]*)){2}', release):
        raise ValueError(f'Expected a numeric semantic version for {directory.name}')
    extensions.append({'url': VERSION_ALGORITHM,
                       'valueCoding': {'system': ALGORITHM_SYSTEM, 'code': 'semver'}})
    return {'resourceType': 'Questionnaire',
            'meta': {'profile': [BASE + 'StructureDefinition/native-questionnaire|1.0.0']},
            'implicitRules': CRITICAL, 'language': language,
            'extension': extensions,
            'modifierExtension': [{'url': CRITICAL, 'valueCanonical': LAYOUT}],
            'url': BASE + 'Questionnaire/' + directory.name + suffix,
            'version': release, 'title': title, 'status': 'draft', 'experimental': True,
            'copyright': ROURKE if rourke else RIGHTS, 'item': groups}


def verify_resource(output, resource):
    installed = read(output)
    if installed == resource:
        return
    raise ValueError(f'Questionnaire differs from the reviewed source in {output}')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--forms', required=True, type=Path)
    parser.add_argument('--rourke', required=True, type=Path)
    parser.add_argument('--write', action='store_true', help='write Questionnaire files before signing the package')
    args = parser.parse_args()
    total = 0
    count = 0
    for root, rourke in [(args.forms, False), (args.rourke, True)]:
        manifests = sorted(root.glob('*/manifest.json'))
        if not manifests:
            parser.error(f'No manifests in {root}')
        for path in manifests:
            directory = path.parent
            manifest = read(path)
            if 'form.json' not in manifest['sha256'] or not (directory / 'form.json').is_file():
                raise ValueError(f'Missing or undeclared primary form in {directory}')
            for source, suffix in layouts(directory, manifest['sha256']).items():
                resource = compile_form(directory, source, suffix, manifest['release'], rourke)
                output = directory / 'assets' / f'questionnaire{suffix}.json'
                if args.write:
                    output.write_text(json.dumps(resource, indent=2, ensure_ascii=False) + '\n', encoding='utf-8')
                else:
                    verify_resource(output, resource)
                count += 1
                total += sum(len(page.get('item', [])) for page in resource['item'])
    print(f'{count} FHIR Questionnaires, {total} answer bindings')


if __name__ == '__main__':
    main()
