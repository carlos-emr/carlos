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

  pack.py pack   AUTHORING_DIR PACKAGE_DIR_OR_ZIP [--replace]
  pack.py check  DIR_OR_ZIP...
  pack.py unpack PACKAGE_DIR_OR_ZIP AUTHORING_DIR
  pack.py toolkit TOOLKIT_DIR_OR_ZIP

An authoring directory holds readable JSON: form.json (identity and questions by page), layout.json, behaviour.json,
registration.json, storage.json, reports.json, exports.json, locale/<language>.json, media/ and LICENSE.md. Only form.json and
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
import stat
import sys
import tempfile
import zipfile
import zlib
from pathlib import Path

from schema_check import SPEC, Refused, Schemas, read_json

BASE = 'https://carlos-emr.github.io/native-forms/'
PROFILE = BASE + 'StructureDefinition/native-questionnaire|1.0.0'
LAYOUT = BASE + 'StructureDefinition/native-layout'
CRITICAL = 'http://hl7.org/fhir/uv/sdc/StructureDefinition/sdc-rendering-criticalExtension'
ALGORITHM = {'url': 'http://hl7.org/fhir/StructureDefinition/artifact-versionAlgorithm',
             'valueCoding': {'system': 'http://hl7.org/fhir/version-algorithm', 'code': 'semver'}}
MAX_OCCURS = 'http://hl7.org/fhir/StructureDefinition/questionnaire-maxOccurs'
COMPANIONS = ('registration', 'behaviour', 'storage', 'reports', 'exports')
AUTHORED = re.compile(r'(?:alternates/[^/]+/)?(?:(form|layout|registration|behaviour|storage|reports|exports)[.]json|(locale)/[^/]+[.]json)')
STANDARD = {'type': 'carlos-modular', 'version': '1.0.0'}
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
    if directory.is_symlink() or not directory.is_dir():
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
            with entry.open('rb') as stream:
                data = files[name] = stream.read(MAX_FILE + 1)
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
            override = self.read(path)
            if {'legacyManifest', 'extensions'} & override.keys():
                raise Refused(path, '', 'only the primary form can set manifest metadata')
            form = self.form | override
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
        if target in self.package:
            raise Refused(target, '', 'two inputs produce the same file')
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
        # Emit the explicit v1 spelling for older readers. A supplied {"format": 1} is already
        # generic and must pass through take() byte for byte, like every signed companion.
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
        if not self.form.get('legacyManifest'):
            manifest['formStandard'] = STANDARD
        if 'extensions' in self.form:
            manifest['extensions'] = self.form['extensions']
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
    if any(len(data) > MAX_FILE for data in package.values()) or sum(map(len, package.values())) > MAX_PACKAGE:
        raise Refused('manifest.json', '', 'a file exceeds 16 MiB or the package exceeds 64 MiB')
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
    presentations, used = {}, set(RIGHTS).intersection(listed)
    for name, path in ({'': manifest['questionnaire']} | manifest.get('alternates', {})).items():
        if path not in package:
            raise Refused(path, '', 'is missing')
        resource = read_json(package[path], path)
        attachment = decode(resource, path)
        SCHEMAS.require('attachment.schema.json', attachment, path + '!native-layout')
        companions = {}
        use_media(attachment['layout'], package, used, path + '!native-layout')
        for role, link in companion_links(attachment):
            if listed.get(link['path']) != link['sha256']:
                raise Refused(path, '', f'binds {link["path"]} with a digest that the manifest does not have')
            schema = 'locale.schema.json' if '/' in role else role + '.schema.json'
            content = read_json(package[link['path']], link['path'])
            SCHEMAS.require(schema, content, link['path'])
            companions[role] = (link['path'], content)
            if role in ('reports', 'behaviour'):
                use_media(content, package, used, link['path'])
            used.add(link['path'])
        if 'exports' in companions:
            check_exports(resource, *companions['exports'])
        registration, settings = companions.get('registration', (None, {}))
        if 'chartExport' in settings:
            export = settings['chartExport']
            reports = companions.get('reports', (None, {}))[1].get('reports', {})
            if export['report'] not in reports:
                raise Refused(registration, '/chartExport/report', 'unknown report')
            if 'selection' in export and export['selection'] not in reports[export['report']].get('selections', {}):
                raise Refused(registration, '/chartExport/selection', 'unknown selection of this report')
        used.add(path)
        presentations[name] = path, resource, attachment
    for path in sorted(listed.keys() - used):
        raise Refused(path, '', 'is not used')
    return manifest, presentations


def use_media(node, package, used, file, pointer=''):
    """Follow image, report background, help and link assets across all presentations."""
    if isinstance(node, dict):
        path = node.get('asset')
        if isinstance(path, str) and (node.get('kind') == 'image' or node.get('do') == 'help'
                                     or node.get('to') == 'asset' or pointer.endswith('/background')):
            if path not in package or Path(path).suffix not in MEDIA:
                raise Refused(file, pointer + '/asset', f'missing media file {path}')
            if node.get('kind') == 'image' and path.endswith('.pdf'):
                raise Refused(file, pointer + '/asset', 'must be a PNG or JPEG file')
            used.add(path)
        for key, child in node.items():
            use_media(child, package, used, file, pointer + '/' + key)
    elif isinstance(node, list):
        for index, child in enumerate(node):
            use_media(child, package, used, file, f'{pointer}/{index}')


def check_exports(resource, path, settings):
    """Validate scalar references against this presentation's FHIR Questionnaire."""
    questions = {item['linkId']: item['type'] for page in resource.get('item', [])
                 for item in page.get('item', []) if item['type'] != 'group'}
    for name, spec in settings['exports'].items():
        seen = set()
        for index, field in enumerate(spec['fields']):
            pointer = f'/exports/{name}/fields/{index}'
            if field['name'] in seen:
                raise Refused(path, pointer, 'duplicate XML field')
            seen.add(field['name'])
            for line in field.get('textLines', []):
                if questions.get(line) not in ('string', 'text'):
                    raise Refused(path, pointer, 'expected a text question')
            if 'integerList' in field:
                slots = field['integerList']
                if slots['minimum'] > slots['maximum'] or questions.get(field['answer']) not in ('string', 'text'):
                    raise Refused(path, pointer, 'invalid integer list')
                for slot in slots['following']:
                    if slot in seen:
                        raise Refused(path, pointer, 'duplicate XML field')
                    seen.add(slot)
            if 'omitCode' in field:
                options = [option['valueCoding']['code'] for page in resource['item'] for item in page.get('item', [])
                           if item['linkId'] == field['answer'] for option in item.get('answerOption', [])]
                if field['omitCode'] not in options:
                    raise Refused(path, pointer, 'unknown choice code')
            if 'answer' in field:
                kind = questions.get(field['answer'])
                numeric = ('string',) if field.get('number') == 'wholeText' else ('decimal', 'integer')
                if not kind or 'date' in field and kind != 'date' or 'number' in field and kind not in numeric:
                    raise Refused(path, pointer, 'unknown or incompatible question')
            for tick in field.get('firstTicked', []):
                if questions.get(tick['answer']) != 'boolean':
                    raise Refused(path, pointer, 'expected a boolean question')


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
    if 'formStandard' not in manifest:
        identity['legacyManifest'] = True
    if 'extensions' in manifest:
        identity['extensions'] = manifest['extensions']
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


# Package transport

def read_package(source):
    """Read ZIP members in memory. Never extract names supplied by an archive."""
    if source.is_dir():
        return read_tree(source)
    if source.is_symlink() or not source.is_file() or source.stat().st_size > MAX_PACKAGE + (1 << 20):
        raise Refused(str(source), '', 'expected a package directory or a regular ZIP file of at most 65 MiB')
    files, total = {}, 0
    try:
        with zipfile.ZipFile(source) as archive:
            if len(archive.infolist()) > 257:
                raise Refused(str(source), '', 'more than 257 ZIP entries')
            for entry in archive.infolist():
                name = entry.filename
                if (entry.orig_filename != name or name in files or not name or name.startswith('/')
                        or '\\' in name or ':' in name or any(part in ('', '.', '..') for part in name.split('/'))
                        or stat.S_IFMT(entry.external_attr >> 16) not in (0, stat.S_IFREG)):
                    raise Refused(name, '', 'expected a unique relative path to a regular file')
                total += entry.file_size
                if not 0 < entry.file_size <= MAX_FILE or total > MAX_PACKAGE:
                    raise Refused(name, '', 'empty or oversized ZIP member or package')
                if entry.compress_type not in (zipfile.ZIP_DEFLATED, zipfile.ZIP_STORED) or entry.flag_bits & 1:
                    raise Refused(name, '', 'expected unencrypted stored or deflated ZIP content')
                with archive.open(entry) as stream:
                    data = stream.read(entry.file_size + 1)
                if len(data) != entry.file_size:
                    raise Refused(name, '', 'incomplete ZIP member')
                files[name] = data
    except (zipfile.BadZipFile, NotImplementedError, EOFError, UnicodeError, zlib.error) as error:
        raise Refused(str(source), '', 'cannot read package ZIP') from error
    return files


def distribute(files, target, replace=False):
    """Deterministic file-only ZIP with manifest at the root, or an unpacked directory."""
    if target.suffix.lower() != '.zip':
        return write(files, target, replace)
    if target.exists() and not replace:
        raise Refused(str(target), '', 'already exists')
    target.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=target.parent, prefix='.pack-') as staging:
        staged = Path(staging) / 'new.zip'
        with zipfile.ZipFile(staged, 'w') as archive:
            for name in sorted(files):
                info = zipfile.ZipInfo(name)
                info.create_system = 3
                info.external_attr = (stat.S_IFREG | 0o644) << 16
                archive.writestr(info, files[name], compress_type=zipfile.ZIP_DEFLATED)
        staged.replace(target)


def toolkit(target):
    """Ship only the generic authoring tools, licence and schemas, with their relative paths intact."""
    here = Path(__file__).resolve().parent
    root = here.parents[1]
    sources = [root / 'LICENSES/AGPL-3.0-or-later.txt', here / 'pack.py', here / 'schema_check.py', here / 'form.schema.json', *SPEC.glob('*.schema.json')]
    distribute({p.relative_to(root).as_posix(): p.read_bytes() for p in sources}, target)
    return str(target)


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
    if (directory / 'form.json').exists() and not (directory / 'manifest.json').exists():
        package = Build(read_tree(directory, authoring=True)).package
    else:
        package = read_package(directory)
    manifest, presentations = parts(package)
    try:
        questions = sum(len(page.get('item', [])) for page in presentations[''][1]['item'])
    except (TypeError, AttributeError, KeyError):
        raise Refused(manifest['questionnaire'], '/item', 'expected Questionnaire pages') from None
    standard = manifest.get('formStandard', STANDARD)
    media = sum(Path(name).suffix in MEDIA for name in package)
    return (f'{manifest["id"]} {manifest["release"]}: {questions} questions, {len(presentations)} presentation(s), '
            f'{media} media file(s), {standard["type"]} {standard["version"]}, manifest {digest(package["manifest.json"])}')


def pack(directory, target, replace):
    package = Build(read_tree(directory, authoring=True)).package
    parts(package)
    distribute(package, target, replace)
    return f'{target}: manifest {digest(package["manifest.json"])}'


def unpack(directory, target):
    write(unbuild(read_package(directory)), target)
    return str(target)


def main(arguments):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    commands = parser.add_subparsers(dest='command', required=True)
    for name, text in (('pack', 'authoring directory to package'), ('unpack', 'package to authoring directory')):
        command = commands.add_parser(name, help=text)
        command.add_argument('source', type=Path)
        command.add_argument('target', type=Path)
        if name == 'pack':
            command.add_argument('--replace', action='store_true', help='replace an existing package directory or ZIP')
    commands.add_parser('toolkit', help='export a standalone authoring toolkit').add_argument('source', type=Path, metavar='target')
    commands.add_parser('check', help='digests and schemas of packages or authoring directories').add_argument('source', type=Path, nargs='+')
    options = parser.parse_args(arguments)
    failed = 0
    for source in options.source if options.command == 'check' else [options.source]:
        try:
            match options.command:
                case 'pack':
                    print(pack(source, options.target, options.replace))
                case 'toolkit':
                    print(toolkit(source))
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
