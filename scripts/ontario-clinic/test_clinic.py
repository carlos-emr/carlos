# SPDX-FileCopyrightText: 2026 CARLOS Contributors
# SPDX-License-Identifier: AGPL-3.0-or-later
"""Check that the training release can be built without a CARLOS checkout."""
from collections import Counter
from datetime import date
from pathlib import Path
from shutil import copyfile
from tempfile import TemporaryDirectory
import tomllib
import unittest
from unittest.mock import patch

import clinic


class TrainingRelease(unittest.TestCase):
    def test_standalone_build(self):
        license_id = 'AGPL-3.0-or-later'
        notice = ': '.join(('SPDX-License-Identifier', license_id))
        with TemporaryDirectory() as tmp:
            root = Path(tmp)
            license_file = Path('LICENSES') / (license_id + '.txt')
            (root / 'LICENSES').mkdir()
            copyfile(clinic.ROOT / license_file, root / license_file)
            output = root / 'training'
            with patch.object(clinic, 'ROOT', root):
                clinic.build(output, 2)
            self.assertEqual((output / license_file).read_bytes(), (root / license_file).read_bytes())
            sql = (output / 'clinic.sql').read_text()
            self.assertIn(notice, sql)
            self.assertIn(notice, (clinic.HERE / 'audit.sql').read_text())
            self.assertIn('SELECT form_html FROM eform', sql)
            self.assertNotIn('UPDATE eform', sql)
            self.assertNotIn('CREATE PROCEDURE', sql)
            self.assertIn('@rtl_fid', sql)
            self.assertIn('@focused_fid', sql)
            annotations = tomllib.loads((output / 'REUSE.toml').read_text())['annotations']
            for name in ['clinic.sql', 'FAKE-0001-oldchart-2022-05-17.pdf']:
                self.assertTrue((output / name).is_file())
                licenses = [rule['SPDX-License-Identifier'] for rule in annotations
                            if any(Path(name).match(pattern) for pattern in rule['path'])]
                self.assertEqual(licenses, [license_id])

    def test_split_install_uses_the_same_charts_after_native_form_setup(self):
        with TemporaryDirectory() as tmp:
            standalone, split = Path(tmp) / 'single', Path(tmp) / 'split'
            clinic.build(standalone, 20)
            clinic.build(split, 20, split=True)
            core = (split / 'clinic.sql').read_text()
            forms = (split / 'referrals.sql').read_text()
            self.assertIn('Requires an empty Ontario demo schema', core)
            self.assertNotIn('@rtl_fid', core)
            self.assertNotIn('eform_data', core)
            self.assertIn('@rtl_fid', forms)
            self.assertIn('@focused_fid', forms)
            self.assertIn('eform_data', forms)
            self.assertIn('consultdocs', forms)
            self.assertNotIn('INSERT INTO `demographic`', forms)
            for part in [core, forms]:
                self.assertEqual(part.count('START TRANSACTION;'), 1)
                self.assertTrue(part.endswith('COMMIT;\n'))
                for table in ['security', 'program_provider', 'provider_facility']:
                    self.assertNotIn('INSERT INTO `' + table + '`', part)
            # Only the guarded link scripts supply the two link tables in split mode.
            def rows(sql):
                return [line for line in sql.splitlines() if line.startswith('INSERT INTO ')
                        and not line.startswith(('INSERT INTO `program_provider`',
                                                 'INSERT INTO `provider_facility`'))]
            self.assertEqual(rows((standalone / 'clinic.sql').read_text()), rows(core + forms))
            self.assertEqual({p.name for p in standalone.glob('*.pdf')},
                             {p.name for p in split.glob('*.pdf')})

    def test_roster_prefix_is_stable(self):
        roster = list(clinic.roster(3000))
        self.assertEqual([n for n, _, _ in roster], list(range(1, 3001)))
        self.assertEqual(roster[:30], list(clinic.roster(30)))

    def test_full_schedule_moves_visits_past_closures(self):
        day = date(2025, 12, 24)
        slots = Counter()
        chart = clinic.Chart(3, date(1987, 6, 1), 'F', day, Path('.'), slots)
        slots[chart.provider, day] = clinic.DAY_MINUTES // 15
        self.assertEqual(chart.next_visit(day), date(2025, 12, 29))


if __name__ == '__main__':
    unittest.main()
