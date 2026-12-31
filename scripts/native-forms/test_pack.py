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
"""Tests of the package tool: python3 -m unittest discover -s scripts/native-forms -p 'test_*.py'"""
import base64
import contextlib
import io
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import unittest
import zipfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import pack
from schema_check import MAX_DEPTH, Refused, Schemas, read_json

RESOURCES = Path(__file__).resolve().parents[2] / 'src/test/resources/native-forms'
AUTHORING, PACKED = RESOURCES / 'samples/authoring', RESOURCES / 'samples/packed'
NAMES = sorted(path.name for path in AUTHORING.iterdir())


def tree(directory):
    return {path.relative_to(directory).as_posix(): path.read_bytes() for path in directory.rglob('*') if path.is_file()}


class PackageTool(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)

    def run_tool(self, *arguments):
        with contextlib.redirect_stdout(io.StringIO()) as self.output, contextlib.redirect_stderr(io.StringIO()) as self.errors:
            return pack.main([str(argument) for argument in arguments])

    def copy(self, source):
        return Path(shutil.copytree(source, self.root / 'copy', dirs_exist_ok=True))

    def refused(self, directory, message):
        self.assertEqual(1, self.run_tool('check', directory))
        self.assertIn(message, self.errors.getvalue())

    def test_the_first_example_of_the_specification_makes_a_package(self):
        page = (Path(__file__).resolve().parents[2] / 'docs/native-forms/spec/README.md').read_text(encoding='utf-8')
        examples = [json.loads(example) for example in re.findall(r'```json\n(.*?)```', page, re.S)]
        form = self.root / 'form'
        form.mkdir()
        (form / 'form.json').write_text(json.dumps(examples[0]), encoding='utf-8')
        (form / 'LICENSE.md').write_text('FAKE\n', encoding='utf-8')
        self.assertEqual(0, self.run_tool('pack', form, self.root / 'package'))
        self.assertEqual(0, self.run_tool('check', self.root / 'package'))

    def test_chart_export_must_name_a_report_and_a_selection_of_that_report(self):
        source = self.copy(AUTHORING / 'first-form')
        registration = source / 'registration.json'
        settings = json.loads(registration.read_text(encoding='utf-8'))
        for report, selection, error in [('diary', None, None), ('missing', None, 'unknown report'),
                                         ('diary', 'missing', 'unknown selection')]:
            settings['chartExport'] = {'report': report}
            if selection:
                settings['chartExport']['selection'] = selection
            registration.write_text(json.dumps(settings), encoding='utf-8')
            result = self.run_tool('pack', source, self.root / (selection or report + '-paper'))
            self.assertEqual(1 if error else 0, result, self.errors.getvalue())
            if error:
                self.assertIn(error, self.errors.getvalue())

    def test_outside_format_is_checked_and_bound_to_the_questionnaire(self):
        form = self.copy(AUTHORING / 'first-form')
        field = {'name': 'Distance', 'answer': 'weight', 'number': 'whole'}
        document = {'format': 1, 'exports': {'trail': {'title': 'Route', 'type': 'xml', 'element': 'walk',
                                                        'records': 'latestOfEach', 'fields': [field]}}}
        path = form / 'exports.json'
        path.write_text(json.dumps(document), encoding='utf-8')
        self.assertEqual(0, self.run_tool('pack', form, self.root / 'made'), self.errors.getvalue())
        self.assertEqual(0, self.run_tool('unpack', self.root / 'made', self.root / 'restored'))
        self.assertEqual(document, json.loads((self.root / 'restored/exports.json').read_text()))
        field['answer'] = 'hasPain'
        path.write_text(json.dumps(document), encoding='utf-8')
        self.assertEqual(1, self.run_tool('pack', form, self.root / 'broken'))
        self.assertIn('incompatible question', self.errors.getvalue())

    def test_outside_lists_reserve_every_destination_and_check_each_source(self):
        form = self.copy(AUTHORING / 'first-form')
        rule = {'name': 'Start', 'answer': 'remarks',
                'integerList': {'following': ['End'], 'minimum': 1, 'maximum': 20}}
        fields = [rule, {'name': 'Note', 'textLines': ['painWhere', 'remarks']},
                  {'name': 'Status', 'unassessed': 'U'}]
        document = {'format': 1, 'exports': {'trail': {'title': 'Route', 'type': 'xml', 'element': 'walk',
                                                        'records': 'latestOfEach', 'fields': fields}}}
        path = form / 'exports.json'
        path.write_text(json.dumps(document), encoding='utf-8')
        self.assertEqual(0, self.run_tool('pack', form, self.root / 'made'), self.errors.getvalue())
        for bad in [{'name': 'End', 'answer': 'weight'}, {'name': 'Bad', 'textLines': ['weight', 'remarks']},
                    {'name': 'Bad', 'patient': 'name', 'date': 'iso'}, {'name': 'Bad', 'answer': 'weight', 'omitCode': 'X'},
                    {'name': 'Bad', 'answer': 'remarks', 'integerList': {'following': ['New'], 'minimum': 6, 'maximum': 2}}]:
            with self.subTest(bad=bad):
                fields.append(bad)
                path.write_text(json.dumps(document), encoding='utf-8')
                self.assertEqual(1, self.run_tool('pack', form, self.root / 'broken'))
                fields.pop()

    def test_default_storage_preserves_authored_bytes(self):
        source = self.copy(AUTHORING / 'visit-check')
        raw = b'{"format": 1}\n'
        (source / 'storage.json').write_bytes(raw)
        target = self.root / 'package'
        self.assertEqual(0, self.run_tool('pack', source, target), self.errors.getvalue())
        self.assertEqual(raw, (target / 'assets/storage.json').read_bytes())
        self.assertEqual(0, self.run_tool('check', target), self.errors.getvalue())

    def test_the_stored_packages_are_what_the_tool_makes(self):
        self.assertEqual(['episode-note', 'first-form', 'partly-stored', 'shape-map', 'visit-check'], NAMES)
        for name in NAMES:
            self.assertEqual(0, self.run_tool('pack', AUTHORING / name, self.root / name))
            self.assertEqual(tree(PACKED / name), tree(self.root / name))

    def test_unpacking_gives_a_directory_that_packs_to_the_same_bytes(self):
        for name in NAMES:
            self.assertEqual(0, self.run_tool('unpack', PACKED / name, self.root / name))
            self.assertEqual(0, self.run_tool('pack', self.root / name, self.root / (name + '-again')))
            self.assertEqual(tree(PACKED / name), tree(self.root / (name + '-again')))

    def test_standalone_toolkit_reproduces_zip_with_all_media_and_no_carlos_checkout(self):
        kit, output, rebuilt = self.root / 'kit', self.root / 'package.zip', self.root / 'rebuilt.zip'
        self.assertEqual(0, self.run_tool('toolkit', self.root / 'kit.zip'))
        with zipfile.ZipFile(self.root / 'kit.zip') as archive:
            self.assertFalse(any(Path(path).suffix in pack.MEDIA for path in archive.namelist()))
            archive.extractall(kit)
        tool = [sys.executable, 'scripts/native-forms/pack.py']
        subprocess.run([*tool, 'pack', AUTHORING / 'shape-map', output], check=True, cwd=kit, capture_output=True)
        self.assertEqual(tree(PACKED / 'shape-map'), pack.read_package(output))
        self.assertEqual(0, self.run_tool('check', output))
        self.assertIn('carlos-modular 1.0.0', self.output.getvalue())
        self.assertEqual(0, self.run_tool('unpack', output, self.root / 'unpacked'))
        self.assertEqual(0, self.run_tool('pack', self.root / 'unpacked', rebuilt))
        self.assertEqual(output.read_bytes(), rebuilt.read_bytes())
        self.assertEqual(1, self.run_tool('pack', AUTHORING / 'visit-check', output))
        self.assertEqual(output.read_bytes(), rebuilt.read_bytes())

    def test_original_v1_manifest_still_round_trips_byte_for_byte(self):
        package = tree(PACKED / 'shape-map')
        manifest = json.loads(package['manifest.json'])
        self.assertEqual({'type': 'carlos-modular', 'version': '1.0.0'}, manifest.pop('formStandard'))
        package['manifest.json'] = pack.encode(manifest)
        self.assertEqual(package, pack.Build(pack.unbuild(package)).package)

    def test_optional_metadata_is_opaque_bounded_and_preserved(self):
        source = tree(AUTHORING / 'shape-map')
        form = json.loads(source['form.json'])
        key = 'https://example.org/forms/publication'
        for value in ('v1:example', '', 42, 'a' * 65537):
            form['extensions'] = {key: value}
            source['form.json'] = pack.encode(form)
            if value == 'v1:example':
                package = pack.Build(source).package
                self.assertEqual(form['extensions'], json.loads(package['manifest.json'])['extensions'])
                self.assertEqual(package, pack.Build(pack.unbuild(package)).package)
            else:
                with self.assertRaises(Refused):
                    pack.Build(source)

    def test_an_archive_must_have_unique_regular_members(self):
        output = self.root / 'package.zip'
        for path in ('../escape', '/absolute', r'assets\image.png', 'assets//image.png', 'assets/./image.png'):
            with zipfile.ZipFile(output, 'w') as archive:
                archive.writestr(path, b'x')
            self.refused(output, 'unique relative path')
        with zipfile.ZipFile(output, 'w') as archive:
            archive.writestr('manifest.json', b'{}')
            with self.assertWarns(UserWarning):
                archive.writestr('manifest.json', b'{}')
        self.refused(output, 'unique relative path')
        output.write_bytes(output.read_bytes()[:-20])
        self.refused(output, 'cannot read package ZIP')

    def test_media_must_be_local_and_used_even_if_the_manifest_is_consistent(self):
        source = self.copy(AUTHORING / 'shape-map')
        grid = source / 'media/grid.png'
        grid.rename(source / 'media/other.png')
        self.refused(source, 'missing media file assets/grid.png')
        shutil.copy(source / 'media/other.png', grid)
        self.refused(source, 'assets/other.png: is not used')

    def test_the_result_does_not_depend_on_white_space_or_order_of_the_directory(self):
        copy = self.copy(AUTHORING / 'visit-check')
        for path in reversed(sorted(copy.rglob('*.json'))):
            path.write_text(json.dumps(json.loads(path.read_text()), ensure_ascii=False, indent=7) + '\n\n')
        (copy / '.DS_Store').write_bytes(b'x')
        (copy / 'review').mkdir()
        (copy / 'review/note.txt').write_text('left out')
        self.assertEqual(0, self.run_tool('pack', copy, self.root / 'result'))
        packed = json.loads((PACKED / 'visit-check/assets/questionnaire.json').read_text())
        self.assertEqual(packed['item'], json.loads((self.root / 'result/assets/questionnaire.json').read_text())['item'])
        self.assertEqual(tree(PACKED / 'visit-check').keys(), tree(self.root / 'result').keys())

    def test_an_alternate_has_only_the_files_that_differ(self):
        copy = self.copy(AUTHORING / 'visit-check')
        form = json.loads((copy / 'form.json').read_text())
        form['pages'][0]['text'] = 'Earlier visit'
        (copy / 'alternates/earlier').mkdir(parents=True)
        (copy / 'alternates/earlier/form.json').write_text(json.dumps({'pages': form['pages']}))
        registration = json.loads((copy / 'registration.json').read_text()) | {'presentations': [{'alternate': 'earlier', 'origins': ['oscar19']}]}
        (copy / 'registration.json').write_text(json.dumps(registration))
        self.assertEqual(0, self.run_tool('pack', copy, self.root / 'package'), self.errors.getvalue())
        manifest = json.loads((self.root / 'package/manifest.json').read_text())
        earlier = json.loads((self.root / 'package' / manifest['alternates']['earlier']).read_text())
        self.assertEqual('Earlier visit', earlier['item'][0]['text'])
        self.assertTrue(earlier['url'].endswith('/visit-check-earlier'))
        self.assertEqual(0, self.run_tool('unpack', self.root / 'package', self.root / 'source'))
        self.assertEqual(['alternates/earlier/form.json'], [path for path in tree(self.root / 'source') if path.startswith('alternates/')])
        self.assertEqual({'pages'}, set(json.loads((self.root / 'source/alternates/earlier/form.json').read_text())))

    def test_active_non_experimental_form_packs_and_unpacks_identically(self):
        copy = self.copy(AUTHORING / 'visit-check')
        form = json.loads((copy / 'form.json').read_text()) | {'status': 'active', 'experimental': False}
        (copy / 'form.json').write_text(json.dumps(form))
        self.assertEqual(0, self.run_tool('pack', copy, self.root / 'package'), self.errors.getvalue())
        packed = json.loads((self.root / 'package/assets/questionnaire.json').read_text())
        self.assertEqual('active', packed['status'])
        self.assertIs(False, packed['experimental'])
        self.assertEqual(0, self.run_tool('unpack', self.root / 'package', self.root / 'unpacked'), self.errors.getvalue())
        self.assertEqual(0, self.run_tool('pack', self.root / 'unpacked', self.root / 'repacked'), self.errors.getvalue())
        self.assertEqual(tree(self.root / 'package'), tree(self.root / 'repacked'))

    def test_retired_status_is_refused_in_authoring_form(self):
        copy = self.copy(AUTHORING / 'visit-check')
        form = json.loads((copy / 'form.json').read_text()) | {'status': 'retired'}
        (copy / 'form.json').write_text(json.dumps(form))
        self.refused(copy, '/status')

    def test_the_manifest_lists_the_settings_that_layout_and_behaviour_read(self):
        copy = self.copy(AUTHORING / 'visit-check')
        layout, behaviour = (json.loads((copy / name).read_text()) for name in ('layout.json', 'behaviour.json'))
        layout['pages'][0]['items'].append({'kind': 'value', 'value': {'concat': [{'fact': 'site.setting.clinic_no'}, {'fact': 'clinic.name'}]}})
        behaviour['prefill'].append({'item': 'comments', 'value': {'fact': 'user.setting.signature'}})
        (copy / 'layout.json').write_text(json.dumps(layout))
        (copy / 'behaviour.json').write_text(json.dumps(behaviour))
        self.assertEqual(0, self.run_tool('pack', copy, self.root / 'package'), self.errors.getvalue())
        path = self.root / 'package/manifest.json'
        manifest = json.loads(path.read_text())
        self.assertEqual(['site.setting.clinic_no', 'user.setting.signature'], manifest['requires']['settings'])
        self.assertNotIn('settings', json.loads((PACKED / 'visit-check/manifest.json').read_text())['requires'])
        del manifest['requires']['settings']
        path.write_text(json.dumps(manifest))
        self.refused(self.root / 'package', 'manifest.json#/requires/settings: must be ["site.setting.clinic_no","user.setting.signature"]')

    def test_a_package_directory_is_replaced_only_on_request_and_only_as_a_whole(self):
        target = self.root / 'package'
        self.assertEqual(0, self.run_tool('pack', AUTHORING / 'visit-check', target))
        self.assertEqual(1, self.run_tool('pack', AUTHORING / 'shape-map', target))
        self.assertIn('already exists', self.errors.getvalue())
        broken = self.copy(AUTHORING / 'shape-map')
        (broken / 'storage.json').write_text('{"format": 1, "backend": "unknown"}')
        self.assertEqual(1, self.run_tool('pack', broken, target, '--replace'))
        self.assertEqual(tree(PACKED / 'visit-check'), tree(target))
        self.assertEqual(0, self.run_tool('pack', AUTHORING / 'shape-map', target, '--replace'))
        self.assertEqual(tree(PACKED / 'shape-map'), tree(target))
        self.assertEqual({'copy', 'package'}, {path.name for path in self.root.iterdir()})

    def test_changed_added_and_missing_files_are_found(self):
        copy = self.copy(PACKED / 'shape-map')
        storage = (copy / 'assets/storage.json').read_bytes()
        (copy / 'assets/storage.json').write_bytes(storage + b' ')
        self.refused(copy, 'assets/storage.json: does not have the digest of the manifest')
        (copy / 'assets/storage.json').write_bytes(storage)
        (copy / 'assets/extra.png').write_bytes(b'x')
        self.refused(copy, 'assets/extra.png: is not listed in the manifest')
        (copy / 'assets/extra.png').unlink()
        (copy / 'assets/grid.png').unlink()
        self.refused(copy, 'assets/grid.png: is listed in the manifest but missing')

    def test_links_empty_and_disguised_files_are_refused(self):
        copy = self.copy(AUTHORING / 'shape-map')
        media = copy / 'media/grid.png'
        media.unlink()
        media.symlink_to(AUTHORING / 'shape-map/media/grid.png')
        self.refused(copy, 'media/grid.png: must be a plain file or directory')
        media.unlink()
        media.write_bytes(b'')
        self.refused(copy, 'media/grid.png: is empty')
        media.write_bytes(b'<html></html>')
        self.refused(copy, 'is not a PNG, JPEG or PDF file')

    @unittest.skipUnless(hasattr(os, 'mkfifo'), 'needs named pipes')
    def test_a_named_pipe_does_not_block_the_tool(self):
        copy = self.copy(AUTHORING / 'shape-map')
        os.mkfifo(copy / 'pipe')
        self.refused(copy, 'pipe: must be a plain file or directory')

    def test_an_unknown_entry_is_refused_with_its_place(self):
        copy = self.copy(AUTHORING / 'visit-check')
        form = json.loads((copy / 'form.json').read_text())
        form['pages'][0]['items'][0]['enableWhen'] = []
        (copy / 'form.json').write_text(json.dumps(form))
        self.refused(copy, 'form.json#/pages/0/items/0/enableWhen: unknown entry "enableWhen"')

    def test_every_problem_is_reported_in_one_run_with_the_name_of_the_authors_file(self):
        copy = self.copy(AUTHORING / 'visit-check')
        form, layout, behaviour = (json.loads((copy / name).read_text()) for name in ('form.json', 'layout.json', 'behaviour.json'))
        form['pages'][1]['items'][0]['max'] = 5000
        layout['controls']['comments'] = {'control': 'essay'}
        layout['pages'][0]['items'][0]['tag'] = 'script'
        behaviour['prefil'] = []
        for name, content in (('form.json', form), ('layout.json', layout), ('behaviour.json', behaviour)):
            (copy / name).write_text(json.dumps(content))
        (copy / 'locale/fr.json').write_text('{')
        (copy / 'behavior.json').write_text('{}')
        (copy / 'alternates/small').mkdir(parents=True)
        (copy / 'alternates/small/layout.json').write_text('{"pages": []}')
        (copy / 'LICENSE.md').unlink()
        self.assertEqual(1, self.run_tool('pack', copy, self.root / 'package'))
        self.assertEqual({'LICENSE.md: is missing', 'alternates/small/form.json: is missing', 'behavior.json: is not a file of an authoring directory',
                          'form.json#/pages/1/items/0/max: must be at most 1000', 'layout.json#/pages/0/items/0/tag', 'layout.json#/controls/comments/control',
                          'behaviour.json#/prefil: unknown entry "prefil"', 'locale/fr.json', 'alternates/small/layout.json#/pages: must have at least 1 entries'},
                         {re.sub(r'^(locale/fr.json|layout.json#[^:]*):.*', r'\1', line) for line in self.errors.getvalue().splitlines()})
        self.assertFalse((self.root / 'package').exists())

    def test_a_package_that_the_tool_would_write_differently_is_not_unpacked(self):
        copy = self.copy(PACKED / 'visit-check')
        questionnaire = copy / 'assets/questionnaire.json'
        content = questionnaire.read_bytes() + b'\n'
        questionnaire.write_bytes(content)
        manifest = (copy / 'manifest.json').read_text()
        listed = json.loads(manifest)['sha256']['assets/questionnaire.json']
        (copy / 'manifest.json').write_text(manifest.replace(listed, pack.digest(content)))
        self.assertEqual(0, self.run_tool('check', copy), self.errors.getvalue())
        self.assertEqual(1, self.run_tool('unpack', copy, self.root / 'source'))
        self.assertIn('was not made by this tool', self.errors.getvalue())
        self.assertFalse((self.root / 'source').exists())


class SchemaChecker(unittest.TestCase):
    def test_every_shared_case(self):
        schemas = Schemas()
        cases = read_json((RESOURCES / 'schema-cases.json').read_bytes(), 'schema-cases.json')['cases']
        self.assertGreater(len(cases), 30)
        for case in cases:
            with self.subTest(schema=case['schema'], pointer=case.get('pointer'), message=case.get('message')):
                errors = schemas.errors(case['schema'] + '.schema.json', case['value'], 'file')
                expected = [] if 'message' not in case else [str(Refused('file', case['pointer'], case['message']))]
                self.assertEqual(expected, [str(error) for error in errors[:1]])

    def test_json_that_two_readers_could_understand_differently_is_refused(self):
        for text in ('{"a": 1, "a": 1}', '{"a": {"b": 1, "\\u0062": 2}}', '[1] x', '[NaN]', '[Infinity]', '[1e999]', '', "{'a': 1}", '[1,]', '\ufeff[1]',
                     '[' * (MAX_DEPTH + 1) + ']' * (MAX_DEPTH + 1), '[' * 100000):
            with self.subTest(text=text[:20]), self.assertRaises(Refused):
                read_json(text.encode(), 'file')
        with self.assertRaises(Refused):
            read_json(b'["\xe9"]', 'file')

    def test_the_layout_attachment_is_checked_like_a_file(self):
        with self.assertRaises(Refused):
            pack.decode({'extension': [{'url': pack.LAYOUT, 'valueAttachment': {'data': base64.b64encode(b'{"a":1,"a":2}').decode()}}]}, 'file')


if __name__ == '__main__':
    unittest.main()
