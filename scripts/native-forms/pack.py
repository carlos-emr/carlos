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
"""Pack, check and unpack native form packages. Standard library only.

  pack.py pack   AUTHORING_DIR PACKAGE_DIR [--replace]
  pack.py check  DIR...
  pack.py unpack PACKAGE_DIR AUTHORING_DIR

An authoring directory holds readable JSON: form.json (identity and questions by page), layout.json, behaviour.json,
registration.json, storage.json, reports.json, locale/<language>.json, media/ and LICENSE.md. Only form.json and
LICENSE.md are required. alternates/<name>/ holds another presentation of the same answers, with only the files that differ.
A package is what CARLOS installs: the FHIR Questionnaire with its layout, companions, media and a manifest with every digest.
The same input always gives the same bytes. CARLOS checks references, types and rules again when it installs a package.
"""
import argparse
import base64
import hashlib
import json
import re
import shutil
import sys
import tempfile
from pathlib import Path

from schema_check import Refused, Schemas, read_json

BASE = 'https://carlos-emr.github.io/native-forms/'
PROFILE = BASE + 'StructureDefinition/native-questionnaire|1.0.0'
LAYOUT = BASE + 'StructureDefinition/native-layout'
CRITICAL = 'http://hl7.org/fhir/uv/sdc/StructureDefinition/sdc-rendering-criticalExtension'
ALGORITHM = {'url': 'http://hl7.org/fhir/StructureDefinition/artifact-versionAlgorithm',
             'valueCoding': {'system': 'http://hl7.org/fhir/version-algorithm', 'code': 'semver'}}
MAX_OCCURS = 'http://hl7.org/fhir/StructureDefinition/questionnaire-maxOccurs'
COMPANIONS = ('registration', 'behaviour', 'storage', 'reports')
AUTHORED = re.compile(r'(?:alternates/[^/]+/)?(?:(form|layout|registration|behaviour|storage|reports)[.]json|(locale)/[^/]+[.]json)')
IDENTITY = ('id', 'edition', 'release', 'title', 'language', 'region', 'license')
RIGHTS = ('LICENSE.md', 'NOTICE.md')
IGNORED = ('authoring', 'review')
MEDIA = {'.png': b'\x89PNG\r\n\x1a\n', '.jpg': b'\xff\xd8\xff', '.jpeg': b'\xff\xd8\xff', '.pdf': b'%PDF-'}
MAX_FILE, MAX_PACKAGE = 16 << 20, 64 << 20
SCHEMAS = Schemas()
SCHEMAS.files['form.schema.json'] = read_json((Path(__file__).parent / 'form.schema.json').read_bytes(), 'form.schema.json')


def compact(value):
    return json.dumps(value, ensure_ascii=False, separators=(',', ':'), allow_nan=False)


def pretty(value, indent='', width=140):
    """Readable JSON: a list or object stays on one line while it fits."""
    line = json.dumps(value, ensure_ascii=False, allow_nan=False)
    if not isinstance(value, (dict, list)) or not value or len(indent) + len(line) <= width:
        return line
    inner = indent + '  '
    if isinstance(value, dict):
        entries = [f'{inner}{json.dumps(key, ensure_ascii=False)}: {pretty(entry, inner, width)}' for key, entry in value.items()]
        return '{\n' + ',\n'.join(entries) + '\n' + indent + '}'
    return '[\n' + ',\n'.join(inner + pretty(entry, inner, width) for entry in value) + '\n' + indent + ']'


def encode(value):
    return (pretty(value) + '\n').encode()


def digest(data):
    return hashlib.sha256(data).hexdigest()


def read_tree(directory, authoring=False):
    """Every file below a directory by relative path. Links are refused. Notes and dot files of an author are left out."""
    files, total = {}, 0
    if not directory.is_dir():
        raise Refused(str(directory), '', 'is not a directory')
    waiting = [directory]
    while waiting:
        for entry in sorted(waiting.pop().iterdir()):
            name = entry.relative_to(directory).as_posix()
            if authoring and (entry.name.startswith('.') or name in IGNORED):
                continue
            if entry.is_symlink() or not (entry.is_dir() or entry.is_file()):
                raise Refused(name, '', 'must be a plain file or directory')
            if entry.is_dir():
                waiting.append(entry)
                continue
            data = files[name] = entry.read_bytes()
            total += len(data)
            if not data or len(data) > MAX_FILE or total > MAX_PACKAGE:
                raise Refused(name, '', 'is empty or larger than 16 MiB, or the package is larger than 64 MiB')
    return files


# Authoring directory to package

def code_system(form_id, link_id):
    return f'{BASE}CodeSystem/{form_id}/{link_id}'


def question(source, form_id):
    item = {'linkId': source['id'], 'type': source['type']}
    if 'text' in source:
        item['text'] = source['text']
    if source['type'] == 'group':
        if 'max' in source:
            item['extension'] = [{'url': MAX_OCCURS, 'valueInteger': source['max']}]
        return item | {'repeats': True, 'item': [question(child, form_id) for child in source['items']]}
    item |= {name: source[name] for name in ('required', 'readOnly', 'maxLength') if name in source}
    if 'options' in source:
        system = source.get('system', code_system(form_id, source['id']))
        item['answerOption'] = [{'valueCoding': {'system': system, 'code': option['code'], 'display': option['display']}}
                                for option in source['options']]
    return item


def questionnaire(form, suffix, attachment):
    pages = []
    for number, page in enumerate(form['pages'], 1):
        if page.get('id', f'page-{number}') != f'page-{number}':
            raise Refused('form.json', f'/pages/{number - 1}/id', f'must be "page-{number}"')
        item = {'linkId': f'page-{number}', 'text': page['text'], 'type': 'group' if 'items' in page else 'display'}
        if 'items' in page:
            item['item'] = [question(entry, form['id']) for entry in page['items']]
        pages.append(item)
    data = base64.b64encode(compact(attachment).encode()).decode()
    return {'resourceType': 'Questionnaire', 'meta': {'profile': [PROFILE]}, 'implicitRules': CRITICAL, 'language': form['language'],
            'extension': [{'url': LAYOUT, 'valueAttachment': {'contentType': 'application/json', 'data': data}}, ALGORITHM],
            'modifierExtension': [{'url': CRITICAL, 'valueCanonical': LAYOUT}],
            'url': f'{BASE}Questionnaire/{form["id"]}{suffix}', 'version': form['release'], 'title': form['title'],
            'status': form.get('status', 'draft'), 'experimental': form.get('experimental', True),
            'copyright': form['copyright'], 'item': pages}


def review(source):
    """Checks every file of an author under its own name, and reports all problems of all files at once."""
    names = {'form.json', 'LICENSE.md'} | {f'alternates/{path.split("/")[1]}/form.json' for path in source if path.startswith('alternates/')}
    problems = [Refused(path, '', 'is missing') for path in sorted(names - source.keys())]
    form = {}
    for path in sorted(source, key=lambda path: (path != 'form.json', path)):
        match = AUTHORED.fullmatch(path)
        if not match:
            if path not in RIGHTS and not path.startswith('media/'):
                problems.append(Refused(path, '', 'is not a file of an authoring directory'))
            continue
        role = match[1] or match[2]
        try:
            content = read_json(source[path], path)
        except Refused as problem:
            problems.append(problem)
            continue
        if role == 'form' and isinstance(content, dict):
            # An alternate only says what differs.
            content = form | content
            form = form or content
        problems += SCHEMAS.errors('attachment.schema.json#/properties/layout' if role == 'layout' else role + '.schema.json', content, path)
    if problems:
        raise Refused.all(problems)


class Build:
    """Package files by path, made from the files of an authoring directory."""

    def __init__(self, source):
        self.source, self.used, self.package = source, set(), {}
        review(source)
        self.form = self.read('form.json')
        shared = self.presentation('', '', self.form, {})
        alternates = {}
        for name in sorted({path.split('/')[1] for path in source if path.startswith('alternates/')}):
            path = f'alternates/{name}/form.json'
            form = self.form | self.read(path)
            if (form['id'], form['release']) != (self.form['id'], self.form['release']):
                raise Refused(path, '', 'must have the id and the release of the form')
            self.presentation(f'alternates/{name}/', name, form, shared)
            alternates[name] = f'assets/questionnaire-{name}.json'
        for path in source:
            if path in RIGHTS:
                self.take(path, path)
            elif path.startswith('media/'):
                self.take(path, 'assets/' + path.removeprefix('media/'))
        self.manifest(alternates)

    def read(self, path):
        self.used.add(path)
        return read_json(self.source[path], path)

    def take(self, path, target):
        self.used.add(path)
        return self.put(target, self.source[path])

    def put(self, target, data):
        self.package[target] = data
        return {'path': target, 'sha256': digest(data)}

    def presentation(self, prefix, name, form, shared):
        path = next((path for path in (prefix + 'layout.json', 'layout.json') if path in self.source), None)
        layout = self.read(path) if path else {
            'pages': [{'id': f'page-{number}', 'label': page['text']} for number, page in enumerate(form['pages'], 1)]}
        links = self.companions(prefix, f'assets/{name}/' if name else 'assets/', dict(shared))
        suffix = '-' + name if name else ''
        attachment = {'format': 1, 'layout': layout, 'companions': links}
        self.put(f'assets/questionnaire{suffix}.json', encode(questionnaire(form, suffix, attachment)))
        return links

    def companions(self, prefix, folder, links):
        defaults = {'registration': {'format': 1, 'entries': [{'id': self.form['id'], 'label': self.form['title']}]},
                    'behaviour': {'format': 1}, 'storage': {'format': 1, 'backend': 'generic'}}
        for role in COMPANIONS:
            if f'{prefix}{role}.json' in self.source:
                links[role] = self.take(f'{prefix}{role}.json', f'{folder}{role}.json')
            elif role not in links and role in defaults:
                links[role] = self.put(f'{folder}{role}.json', encode(defaults[role]))
        locales = [path for path in self.source if re.fullmatch(re.escape(prefix) + 'locale/[^/]+[.]json', path)]
        if locales:
            links['locales'] = {Path(path).stem: self.take(path, folder + path.removeprefix(prefix)) for path in locales}
        return links

    def manifest(self, alternates):
        manifest = {'format': 1, 'specification': '1.0.0'} | {name: self.form[name] for name in IDENTITY}
        manifest['questionnaire'] = 'assets/questionnaire.json'
        if alternates:
            manifest['alternates'] = alternates
        manifest['requires'] = requirements(self.package)
        manifest['sha256'] = {path: digest(self.package[path]) for path in sorted(self.package)}
        self.put('manifest.json', encode(manifest))


def requirements(package):
    """Everything that the site has to approve: the operations and the settings that the package really uses."""
    used = {'operations': operations(package)}
    found = set()

    def facts(node):
        for child in node.values() if isinstance(node, dict) else node if isinstance(node, list) else ():
            facts(child)
        if isinstance(node, dict) and isinstance(node.get('fact'), str) and re.match(r'(site[.]setting|site[.]settingList|user[.]setting)[.]', node['fact']):
            found.add(node['fact'])

    for path, data in package.items():
        if path.endswith('.json') and path != 'manifest.json':
            content = read_json(data, path)
            is_form = isinstance(content, dict) and content.get('resourceType') == 'Questionnaire'
            facts(decode(content, path) if is_form else content)
    return used | ({'settings': sorted(found)} if found else {})


def operations(package):
    """What the behaviour files really use."""
    result = set()
    for path, data in package.items():
        if path.endswith('/behaviour.json'):
            behaviour = read_json(data, path)
            SCHEMAS.require('behaviour.schema.json', behaviour, path)
            result |= {use['operation'] for use in [*behaviour.get('operations', {}).values(), *behaviour.get('effects', [])]}
    return sorted(result)


# Package to parts

def parts(package):
    """Manifest, and for every presentation its path, Questionnaire and attachment. Checks digests, file list and schemas."""
    if 'manifest.json' not in package:
        raise Refused('manifest.json', '', 'is missing')
    manifest = read_json(package['manifest.json'], 'manifest.json')
    SCHEMAS.require('manifest.schema.json', manifest, 'manifest.json')
    listed = manifest['sha256']
    for path in sorted(listed.keys() ^ (package.keys() - {'manifest.json'})):
        raise Refused(path, '', 'is listed in the manifest but missing' if path in listed else 'is not listed in the manifest')
    for path, expected in listed.items():
        if digest(package[path]) != expected:
            raise Refused(path, '', 'does not have the digest of the manifest')
        kind = Path(path).suffix
        if path not in RIGHTS and kind != '.json' and not (kind in MEDIA and package[path].startswith(MEDIA[kind])):
            raise Refused(path, '', 'is not a PNG, JPEG or PDF file with the right extension')
    required = requirements(package)
    for kind in ('operations', 'settings'):
        if manifest['requires'].get(kind, []) != required.get(kind, []):
            raise Refused('manifest.json', f'/requires/{kind}', f'must be {compact(required.get(kind, []))}')
    presentations, used = {}, {path for path in listed if not path.endswith('.json')}
    for name, path in ({'': manifest['questionnaire']} | manifest.get('alternates', {})).items():
        if path not in package:
            raise Refused(path, '', 'is missing')
        resource = read_json(package[path], path)
        attachment = decode(resource, path)
        SCHEMAS.require('attachment.schema.json', attachment, path + '!native-layout')
        for role, link in companion_links(attachment):
            if listed.get(link['path']) != link['sha256']:
                raise Refused(path, '', f'binds {link["path"]} with a digest that the manifest does not have')
            schema = 'locale.schema.json' if '/' in role else role + '.schema.json'
            SCHEMAS.require(schema, read_json(package[link['path']], link['path']), link['path'])
            used.add(link['path'])
        used.add(path)
        presentations[name] = path, resource, attachment
    for path in sorted(listed.keys() - used):
        raise Refused(path, '', 'is not used')
    return manifest, presentations


def companion_links(attachment):
    """Role and link of every companion. A locale has the role locale/<language>."""
    links = attachment['companions']
    return [(role, links[role]) for role in COMPANIONS if role in links] \
        + [('locale/' + language, link) for language, link in links.get('locales', {}).items()]


def decode(resource, path):
    try:
        data = next(entry['valueAttachment']['data'] for entry in resource['extension'] if entry['url'] == LAYOUT)
        return read_json(base64.b64decode(data, validate=True), path + '!native-layout')
    except (KeyError, TypeError, ValueError, StopIteration):
        raise Refused(path, '/extension', 'has no inline native layout') from None


def form_of(manifest, resource):
    """form.json from a Questionnaire. Building it again gives the same resource."""
    def entry(item):
        source = {'id': item['linkId'], 'type': item['type']} | ({'text': item['text']} if 'text' in item else {})
        if item['type'] == 'group':
            if 'extension' in item:
                source['max'] = item['extension'][0]['valueInteger']
            return source | {'items': [entry(child) for child in item['item']]}
        source |= {name: item[name] for name in ('required', 'readOnly', 'maxLength') if name in item}
        if 'answerOption' in item:
            codings = [option['valueCoding'] for option in item['answerOption']]
            if codings[0]['system'] != code_system(manifest['id'], item['linkId']):
                source['system'] = codings[0]['system']
            source['options'] = [{'code': coding['code'], 'display': coding['display']} for coding in codings]
        return source
    identity = {name: manifest[name] for name in IDENTITY} | {'title': resource['title'], 'language': resource['language']}
    lifecycle = ({'status': resource['status']} if resource.get('status', 'draft') != 'draft' else {}) \
        | ({'experimental': resource['experimental']} if resource.get('experimental', True) is not True else {})
    pages = [{'text': page['text']} | ({'items': [entry(item) for item in page['item']]} if 'item' in page else {}) for page in resource['item']]
    return {'format': 1} | identity | lifecycle | {'copyright': resource['copyright'], 'pages': pages}


def unbuild(package):
    """Authoring files of a package that this tool can build."""
    manifest, presentations = parts(package)
    source, shared = {}, {}
    for name, (path, resource, attachment) in presentations.items():
        prefix = f'alternates/{name}/' if name else ''
        try:
            form = form_of(manifest, resource)
        except (KeyError, IndexError, TypeError):
            raise Refused(path, '', 'is not a native form Questionnaire') from None
        if name:
            form = {key: value for key, value in form.items() if key == 'pages' or primary[key] != value}
        else:
            primary, layout = form, attachment['layout']
        source[prefix + 'form.json'] = encode(form)
        if not name or attachment['layout'] != layout:
            source[prefix + 'layout.json'] = encode(attachment['layout'])
        for role, link in companion_links(attachment):
            if shared.get(role) != link:
                source[f'{prefix}{role}.json'] = package[link['path']]
        shared = shared or dict(companion_links(attachment))
    for path, data in package.items():
        if Path(path).suffix in MEDIA:
            source['media/' + path.removeprefix('assets/')] = data
        elif path in RIGHTS:
            source[path] = data
    if Build(source).package != package:
        raise Refused('manifest.json', '', 'was not made by this tool: packing the result again would change it')
    return source


# Command line

def write(files, directory, replace=False):
    """All or nothing: a complete directory next to the target is renamed."""
    if directory.exists() and not replace:
        raise Refused(str(directory), '', 'already exists')
    directory.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=directory.parent, prefix='.pack-') as staging:
        staged = Path(staging) / 'new'
        for path, data in files.items():
            (staged / path).parent.mkdir(parents=True, exist_ok=True)
            (staged / path).write_bytes(data)
        if directory.exists():
            directory.rename(Path(staging) / 'old')
        staged.rename(directory)


def check(directory):
    files = read_tree(directory, authoring=(directory / 'form.json').exists())
    package = files if 'manifest.json' in files else Build(files).package
    manifest, presentations = parts(package)
    questions = sum(len(page.get('item', [])) for page in presentations[''][1]['item'])
    return (f'{manifest["id"]} {manifest["release"]}: {questions} questions, {len(presentations)} presentation(s), '
            f'manifest {digest(package["manifest.json"])}')


def pack(directory, target, replace):
    package = Build(read_tree(directory, authoring=True)).package
    parts(package)
    write(package, target, replace)
    return f'{target}: manifest {digest(package["manifest.json"])}'


def unpack(directory, target):
    write(unbuild(read_tree(directory)), target)
    return str(target)


def main(arguments):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    commands = parser.add_subparsers(dest='command', required=True)
    for name, text in (('pack', 'authoring directory to package'), ('unpack', 'package to authoring directory')):
        command = commands.add_parser(name, help=text)
        command.add_argument('source', type=Path)
        command.add_argument('target', type=Path)
        if name == 'pack':
            command.add_argument('--replace', action='store_true', help='replace an existing package directory')
    commands.add_parser('check', help='digests and schemas of packages or authoring directories').add_argument('source', type=Path, nargs='+')
    options = parser.parse_args(arguments)
    failed = 0
    for source in options.source if options.command == 'check' else [options.source]:
        try:
            match options.command:
                case 'pack':
                    print(pack(source, options.target, options.replace))
                case 'unpack':
                    print(unpack(source, options.target))
                case _:
                    print(check(source))
        except (Refused, OSError) as failure:
            print(failure, file=sys.stderr)
            failed = 1
    return failed


if __name__ == '__main__':
    sys.exit(main(sys.argv[1:]))
