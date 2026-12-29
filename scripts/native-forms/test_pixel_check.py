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
"""Unit tests for scripts/native-form-pixel-check.py."""
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

from PIL import Image

SCRIPT = Path(__file__).resolve().parents[1] / 'native-form-pixel-check.py'


def write_png(path, color=(10, 20, 30)):
    Image.new('RGB', (4, 4), color).save(path, format='PNG')


class PixelCheckTest(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)
        self.ref = self.root / 'reference'
        self.cand = self.root / 'candidate'
        self.ref.mkdir()
        self.cand.mkdir()

    def run_cli(self, *args):
        return subprocess.run(
            [sys.executable, str(SCRIPT), str(self.ref), str(self.cand), *args],
            capture_output=True, text=True, check=False,
        )

    def test_repeatable_format_1_grants_accepts_matching_screenshots_and_detects_diffs(self):
        for name in ('alpha', 'rourke-2017'):
            write_png(self.ref / f'{name}.png', (1, 2, 3))
            write_png(self.cand / f'{name}.png', (1, 2, 3))
        grants_a = self.root / 'grants-general.json'
        grants_b = self.root / 'grants-rourke.json'
        grants_a.write_text(json.dumps({'format': 1, 'packages': [{'id': 'alpha'}]}))
        grants_b.write_text(json.dumps({'format': 1, 'packages': [{'id': 'rourke-2017'}]}))

        ok = self.run_cli('--grants', str(grants_a), '--grants', str(grants_b))
        self.assertEqual(ok.returncode, 0, ok.stderr)
        report = json.loads(ok.stdout)
        self.assertEqual(sorted(report), ['alpha', 'rourke-2017'])
        self.assertEqual(report['alpha']['differentPixels'], 0)

        write_png(self.cand / 'alpha.png', (9, 9, 9))
        diff = self.run_cli('--grants', str(grants_a), '--grants', str(grants_b))
        self.assertEqual(diff.returncode, 1, diff.stderr)
        self.assertEqual(json.loads(diff.stdout)['alpha']['differentPixels'], 16)

    def test_grants_rejects_duplicates_empty_packages_and_missing_screenshots(self):
        write_png(self.ref / 'alpha.png')
        write_png(self.cand / 'alpha.png')
        first = self.root / 'first.json'
        second = self.root / 'second.json'
        first.write_text(json.dumps({'format': 1, 'packages': [{'id': 'alpha'}]}))
        second.write_text(json.dumps({'format': 1, 'packages': [{'id': 'alpha'}]}))
        dup = self.run_cli('--grants', str(first), '--grants', str(second))
        self.assertEqual(dup.returncode, 2)
        self.assertIn('Duplicate form ID', dup.stderr)

        empty = self.root / 'empty.json'
        empty.write_text(json.dumps({'format': 1, 'packages': []}))
        self.assertEqual(self.run_cli('--grants', str(empty)).returncode, 2)

        extra = self.root / 'extra.json'
        extra.write_text(json.dumps({'format': 1, 'packages': [{'id': 'alpha'}, {'id': 'beta'}]}))
        self.assertEqual(self.run_cli('--grants', str(extra)).returncode, 2)

    def test_generation_reads_active_packages_only_and_ignores_history_or_revoked(self):
        write_png(self.ref / 'alpha.png')
        write_png(self.cand / 'alpha.png')
        gen = self.root / '20260102030405-abcdefabcdef'
        gen.mkdir()
        (gen / 'policy.json').write_text(json.dumps({
            'format': 1,
            'generation': gen.name,
            'packages': [
                {'id': 'alpha', 'state': 'active'},
                {'id': 'alpha', 'state': 'history'},
                {'id': 'retired-form', 'state': 'revoked'},
            ],
        }))
        ok = self.run_cli('--generation', str(gen))
        self.assertEqual(ok.returncode, 0, ok.stderr)
        self.assertEqual(list(json.loads(ok.stdout)), ['alpha'])

        (gen / 'policy.json').write_text(json.dumps({
            'format': 1,
            'generation': gen.name,
            'packages': [{'id': 'alpha', 'state': 'history'}],
        }))
        no_active = self.run_cli('--generation', str(gen))
        self.assertEqual(no_active.returncode, 2)
        self.assertIn('no active packages', no_active.stderr)

    def test_format_2_and_retired_catalog_flag_and_mutual_exclusion_exit_2(self):
        write_png(self.ref / 'alpha.png')
        write_png(self.cand / 'alpha.png')
        legacy = self.root / 'qualification-catalog.json'
        legacy.write_text(json.dumps({'format': 2, 'releases': [{'id': 'alpha'}]}))

        old_flag = self.run_cli('--catalog', str(legacy))
        self.assertEqual(old_flag.returncode, 2)

        fmt2_grants = self.run_cli('--grants', str(legacy))
        self.assertEqual(fmt2_grants.returncode, 2)
        self.assertIn('retired format 2', fmt2_grants.stderr)

        gen = self.root / 'gen'
        gen.mkdir()
        (gen / 'policy.json').write_text(json.dumps({'format': 2, 'releases': [{'id': 'alpha'}]}))
        fmt2_gen = self.run_cli('--generation', str(gen))
        self.assertEqual(fmt2_gen.returncode, 2)
        self.assertIn('retired format 2', fmt2_gen.stderr)

        grants = self.root / 'grants.json'
        grants.write_text(json.dumps({'format': 1, 'packages': [{'id': 'alpha'}]}))
        (gen / 'policy.json').write_text(json.dumps({'format': 1, 'packages': [{'id': 'alpha', 'state': 'active'}]}))
        both = self.run_cli('--grants', str(grants), '--generation', str(gen))
        self.assertEqual(both.returncode, 2)


if __name__ == '__main__':
    unittest.main()
