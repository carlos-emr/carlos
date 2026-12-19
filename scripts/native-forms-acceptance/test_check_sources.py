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

from io import BytesIO
import json
from unittest import TestCase
from zipfile import ZipFile

import check_sources as sources


class ComparatorTests(TestCase):
    @classmethod
    def setUpClass(cls):
        cls.forms = sources.inventory(sources.DOCS)

    def baseline(self, *, oscar=True):
        listener = 'org.oscarehr.web.Listener' if oscar else 'io.github.carlos_emr.Listener'
        entries = {
            'WEB-INF/web.xml': f'<web-app><listener-class>{listener}</listener-class></web-app>',
            sources.CLASSES + listener.replace('.', '/') + '.class': 'listener',
            sources.CLASSES + 'example/Action.class': 'action',
        }
        for key, views in self.forms.items():
            if oscar and key == 'rourke-2020':
                continue
            for view in views:
                prefix = '' if oscar else 'WEB-INF/jsp/'
                entries[prefix + sources.JSP.get(view, f'form/{view}.jsp')] = 'view'
        if oscar:
            names = ('WEB-INF/struts-config.xml',)
            action = '<action path="/{}" type="example.Action"/>'
        else:
            names = (sources.CLASSES + 'struts-form.xml', sources.CLASSES + 'struts-billing.xml')
            action = '<action name="{}" class="example.Action"/>'
            entries[names[1]] = '<struts/>'
        entries[names[0]] = '<struts>' + ''.join(action.format(a) for a in sources.ACTIONS.values()) + '</struts>'
        return entries

    def inspect(self, files, role='oscar'):
        output = BytesIO()
        with ZipFile(output, 'w') as package:
            for name, content in files.items():
                package.writestr(name, content)
        with ZipFile(output) as package:
            return sources.inspect_war(package, role, self.forms)

    def test_source_exceptions_are_specific(self):
        self.assertEqual(2, self.inspect(self.baseline()))
        self.assertEqual(2, self.inspect(self.baseline(oscar=False), 'carlos'))
        files = self.baseline()
        files['form/formrourke2020complete.jsp'] = 'unexpected'
        with self.assertRaisesRegex(ValueError, 'unexpected OSCAR source'):
            self.inspect(files)

    def test_rejects_missing_pilot_page_and_secondary_page(self):
        for view in ('formrourke2009complete', 'formBCAR2020pg5'):
            with self.subTest(view):
                files = self.baseline()
                del files[f'form/{view}.jsp']
                with self.assertRaisesRegex(ValueError, view):
                    self.inspect(files)

    def test_fails_on_empty_library_and_missing_application_classes(self):
        files = {key: value for key, value in self.baseline().items() if not key.endswith('.class')}
        files['WEB-INF/lib/missing.jar'] = b''
        with self.assertRaisesRegex(ValueError, r'empty .*missing.jar.*no application classes.*Listener.class'):
            self.inspect(files)

    def test_checks_action_mapping_and_class(self):
        files = self.baseline()
        files['WEB-INF/struts-config.xml'] = '<struts/>'
        with self.assertRaisesRegex(ValueError, 'expected one action'):
            self.inspect(files)
        files = self.baseline()
        del files[sources.CLASSES + 'example/Action.class']
        with self.assertRaisesRegex(ValueError, 'Action.class'):
            self.inspect(files)

    def test_rejects_mislabelled_baselines(self):
        files = self.baseline(oscar=False)
        with self.assertRaisesRegex(ValueError, 'NativeFormController.class'):
            self.inspect(files, 'candidate')
        files[sources.CONTROLLER] = 'controller'
        with self.assertRaisesRegex(ValueError, 'candidate supplied as baseline'):
            self.inspect(files, 'carlos')

    def test_no_empty_or_duplicate_catalog_entries(self):
        row = {'id': 'example', 'views': ['sample']}
        for rows in ([], [row, row], [row, {'id': 'other', 'views': ['sample']}],
                     [{'id': 'example', 'views': []}], [dict(row, views=['../x'])]):
            with self.subTest(rows=rows), self.assertRaises(ValueError):
                sources.read_catalog(json.dumps({'format': 2, 'releases': rows}))

    def test_rejects_incomplete_bundled_catalog(self):
        files = self.baseline(oscar=False)
        for name in (sources.CONTROLLER, 'WEB-INF/jsp/form/structured/native.jsp',
                     'WEB-INF/jsp/form/structured/specialized.jsp', 'js/native-forms/native.js'):
            files[name] = 'file'
        files[sources.CATALOG] = sources.BUNDLED.read_bytes()
        self.assertEqual(3, self.inspect(files, 'candidate'))
        partial = json.loads(files[sources.CATALOG])
        partial['releases'].pop()
        files[sources.CATALOG] = json.dumps(partial)
        with self.assertRaisesRegex(ValueError, 'differs from the bundled catalog'):
            self.inspect(files, 'candidate')

    def test_each_source_probe_is_accounted_for(self):
        receipt = json.loads((sources.DOCS / 'evidence/oscar-19-replay.json').read_bytes())
        self.assertEqual(sources.OSCAR_5036, receipt['source']['warSha256'])
        self.assertEqual({'on5036', 'on5040', 'bc5040'}, set(receipt['profiles']))
        rows = receipt['workflows']
        self.assertCountEqual(self.forms.keys(), [r['id'] for r in rows])
        for row in rows:
            with self.subTest(workflow=row['id']):
                self.assertTrue(set(row['profiles']) <= set(receipt['profiles']))
                self.assertEqual(len(set(row['profiles'])), len(row['profiles']))
                self.assertEqual('on5036' in row['profiles'], 'on5040' in row['profiles'])
                self.assertEqual(row['id'] in sources.OSCAR_ABSENT, not row['profiles'])
                self.assertEqual(row['id'] in sources.OSCAR_ABSENT, row['observation'] == 'absent-source')
                self.assertGreaterEqual(row['appends'], 0)
                if row['probe'] == 'history':
                    self.assertEqual(2, row['appends'])
                    self.assertTrue(row['oldRowsUnchanged'] and row['oldUI'] and row['newUI'])
                if row['probe'] == 'rehabilitation':
                    self.assertEqual(row['appends'], len(row['post']))
                    self.assertTrue(row['oldRowsUnchanged'])
                    self.assertEqual('reopen-mismatch', row['observation'])
                    self.assertGreater(row['reopenMismatches'], 0)
                if row['id'] == 'bc-ar-2020':
                    self.assertEqual([1, 2, 3, 4, 5, 6, 1], row['pages'])
                    self.assertEqual([302] * 7, row['post'])
                    self.assertEqual([404, 404], row['attachmentBytes'])
        for name, profile in receipt['profiles'].items():
            with self.subTest(profile=name):
                tested = [r for r in rows if name in r['profiles']]
                self.assertEqual(16 if name == 'bc5040' else 49, len(tested))
                self.assertEqual(profile['workflowsWithRows'], sum(bool(r['appends']) for r in tested))
                appends = sum(r['appends'] for r in tested)
                self.assertEqual(profile['parentRows'], profile['seededParents'] + appends)
                missing = sum(r['appends'] for r in tested if r['id'] in profile['dumpExclusions'])
                self.assertEqual(profile['parentRows'], profile['dumpedParents'] + missing)
