# SPDX-FileCopyrightText: 2026 CARLOS Contributors
# SPDX-License-Identifier: AGPL-3.0-or-later
"""Run the installer demo decisions without touching any host services."""
from pathlib import Path
import re
import subprocess
from tempfile import TemporaryDirectory
import unittest


DEBIAN = Path(__file__).resolve().parents[2]
POSTINST = (DEBIAN / 'carlos-emr.postinst').read_text(encoding='utf-8')


class InstallDemo(unittest.TestCase):
    def test_demo_requires_an_explicit_yes_and_successful_migration(self):
        self.assertIn('Template: carlos-emr/install-demo-data\nType: boolean\nDefault: false',
                      (DEBIAN / 'carlos-emr.templates').read_text(encoding='utf-8'))
        branch = re.search(r'^ +if .*DEMO_DATA.*MIGRATION_OK.*then$[\s\S]+?^ +fi$',
                           POSTINST, re.MULTILINE).group()
        for answer, migrated, expected in [('true', '1', 'demo-data'), ('true', '0', ''),
                                            ('false', '1', ''), ('', '1', '')]:
            with self.subTest(answer=answer, migrated=migrated):
                script = 'carlos-ctl() { echo "$@"; }\nDEMO_DATA=$1 MIGRATION_OK=$2\n' + branch
                result = subprocess.check_output(['bash', '-ec', script, 'test', answer, migrated],
                                                 text=True)
                self.assertEqual(result.strip(), expected)

    def test_document_sources_follow_the_stored_province(self):
        selector = re.search(r'^select_demo_documents\(\) \{[\s\S]*?^\}', POSTINST, re.MULTILINE).group()
        with TemporaryDirectory() as tmp:
            root = Path(tmp)
            demo, env = root / 'demo', root / 'carlos-emr.env'
            for name in ['documents-on', 'documents-bc', 'documents']:
                (demo / name).mkdir(parents=True)
            # First upgrade replaces the old, now-empty package directory.
            # Reconfiguration must preserve files in either province's source.
            for code in ['on', 'on', 'bc', 'other', 'bc']:
                env.write_text(f'CARLOS_PROVINCE="{code}"\n', encoding='utf-8')
                script = selector + '\nSHARE=$1 ENV_FILE=$2\nselect_demo_documents'
                subprocess.run(['sh', '-ec', script, 'test', root, env], check=True)
                expected = 'documents-bc' if code == 'bc' else 'documents-on'
                self.assertEqual((demo / 'documents').readlink(), Path(expected))
                self.assertTrue((demo / 'documents').is_dir())
