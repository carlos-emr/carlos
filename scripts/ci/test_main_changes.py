# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""The release must not be promoted while a change of main is still missing from it."""
import contextlib
import copy
import io
import json
from pathlib import Path
import subprocess
import tempfile
import unittest

import check_main_changes
from git_environment import separate_checkout_environment


class MainChangesTest(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)
        self.git('init', '--quiet', '--initial-branch=release')
        self.write('Taken.java', 'old')
        self.write('LeftOut.java', 'old')
        self.write('Removed.java', 'old')
        self.commit('base')
        self.git('switch', '--quiet', '-c', 'main')
        self.write('Taken.java', 'fixed on main')
        self.write('LeftOut.java', 'fixed on main')
        self.write('Removed.java', 'fixed on main')
        self.write('New.java', 'added on main')
        self.commit('main fixes')
        self.git('switch', '--quiet', 'release')
        (self.root / 'Removed.java').unlink()
        self.write('LeftOut.java', 'rewritten here')
        self.write('Untouched.java', 'release only')
        self.commit('release work')
        # Main is recorded as merged, but only one of its four changes is taken.
        self.git('merge', '--quiet', '--no-commit', '--strategy=ours', 'main')
        self.write('Taken.java', 'fixed on main')
        self.commit('merge main')
        self.record = {'schemaVersion': 1, 'merge': self.git('rev-parse', 'HEAD'),
            'changes': [{'id': 'fake-fix', 'source': '#1', 'behaviour': 'FAKE behaviour of main.',
                'status': 'missing', 'paths': ['LeftOut.java', 'New.java']}],
            'settled': {'Removed.java': 'FAKE reason why nothing is lost.'}}

    def git(self, *args):
        return subprocess.check_output(['git', '-c', 'user.name=Synthetic', '-c', 'user.email=synthetic@example.invalid',
            '-c', 'commit.gpgsign=false', *args], cwd=self.root, env=separate_checkout_environment(),
            stderr=subprocess.DEVNULL, text=True).strip()

    def write(self, name, text):
        (self.root / name).write_text(text + '\n')

    def commit(self, message):
        self.git('add', '--all')
        self.git('commit', '--quiet', '--message', message)

    def run_check(self, record=None):
        path = self.root / '.git' / 'record.json'
        path.write_text(json.dumps(record or self.record))
        output = io.StringIO()
        with contextlib.redirect_stdout(output):
            status = check_main_changes.main(['--record', str(path)], root=self.root)
        return status, output.getvalue()

    def test_lists_what_the_merge_left_out_and_not_what_it_took(self):
        self.assertEqual(check_main_changes.left_out(self.root, self.record['merge']),
            ['LeftOut.java', 'New.java', 'Removed.java'])

    def test_refuses_promotion_while_a_change_is_missing(self):
        status, output = self.run_check()
        self.assertEqual(status, 1)
        self.assertIn('fake-fix', output)
        self.assertIn('FAKE behaviour of main.', output)

    def test_passes_when_every_change_is_restored_with_a_test(self):
        self.write('RestoredTest.java', 'test')
        self.commit('restore')
        record = copy.deepcopy(self.record)
        record['changes'][0].update(status='restored', tests=['RestoredTest.java'])
        self.assertEqual(self.run_check(record)[0], 0)

    def test_restored_needs_a_test_that_exists(self):
        for tests in ([], ['AbsentTest.java'], None):
            with self.subTest(tests=tests):
                record = copy.deepcopy(self.record)
                record['changes'][0].update(status='restored', tests=tests)
                self.assertEqual(self.run_check(record)[0], 1)

    def test_a_left_out_path_that_the_record_does_not_name_is_reported(self):
        self.write('RestoredTest.java', 'test')
        self.commit('restore')
        record = copy.deepcopy(self.record)
        record['changes'][0].update(status='restored', tests=['RestoredTest.java'], paths=['LeftOut.java'])
        status, output = self.run_check(record)
        self.assertEqual(status, 1)
        self.assertIn('New.java', output)

    def test_a_path_taken_from_main_later_needs_no_entry(self):
        self.write('New.java', 'added on main')
        self.write('RestoredTest.java', 'test')
        self.commit('take the file of main')
        record = copy.deepcopy(self.record)
        record['changes'][0].update(status='restored', tests=['RestoredTest.java'], paths=['LeftOut.java'])
        self.assertEqual(self.run_check(record)[0], 0)

    def test_a_broken_record_never_passes(self):
        unknown_status = copy.deepcopy(self.record); unknown_status['changes'][0]['status'] = 'done'
        unknown_path = copy.deepcopy(self.record); unknown_path['changes'][0]['paths'].append('Untouched.java')
        no_reason = copy.deepcopy(self.record); no_reason['settled']['Removed.java'] = ' '
        no_merge = dict(self.record, merge=self.git('rev-parse', 'HEAD^1'))
        no_history = dict(self.record, merge='0' * 40)
        for record in (unknown_status, unknown_path, no_reason, no_merge, no_history):
            for change in record['changes']:
                if change['status'] == 'missing':
                    change.update(status='restored', tests=['Taken.java'])
            with self.subTest(record=record):
                self.assertEqual(self.run_check(record)[0], 1)

    def test_the_tracked_record_is_well_formed(self):
        record = json.loads(check_main_changes.DEFAULT_RECORD.read_text())
        self.assertEqual(check_main_changes.record_problems(record), [])


if __name__ == '__main__':
    unittest.main()
