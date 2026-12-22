# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
import importlib.util
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
from xml.sax.saxutils import quoteattr

SPEC = importlib.util.spec_from_file_location('native_form_databases', Path(__file__).with_name('native-form-databases.py'))
LANE = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(LANE)
STORE, LOADER = 'example.StoreIntegrationTest', 'example.LoaderIntegrationTest'


class NativeFormDatabasesTest(unittest.TestCase):
    # A case that no province can run for one of its two column types.
    other_type = {'name': 'cuts[2]', 'destinations': [{'name': 'cuts[1]'}]}

    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.reports = Path(temporary.name)
        on, bc = LANE.CHECKS['on'], LANE.CHECKS['bc']
        self.plan = {'checks': [
            {'id': 'java-all', 'routedSkips': {
                STORE: {'check': on, 'cases': [{'name': 'keeps', 'destinations': [{'name': 'keeps[1]'}, {'name': 'keeps[2]'}]}]},
                LOADER: {'check': on, 'cases': ['reads', 'readsOntario', self.other_type, 'cuts[1]']},
                'example.Other': {'check': 'elsewhere', 'cases': ['other']}}},
            {'id': on, 'routedSkips': {LOADER: {'check': bc, 'cases': [self.other_type]}}},
            {'id': bc, 'routedSkips': {LOADER: {'check': on, 'cases': ['readsOntario', self.other_type]}}}]}

    def report(self, name, **outcomes):
        cases = ''.join(f'<testcase classname={quoteattr(name)} name={quoteattr(case)}>{"" if outcome == "pass" else f"<{outcome}/>"}</testcase>'
                        for case, outcome in outcomes.items())
        count = list(outcomes.values()).count
        self.reports.joinpath(f'TEST-{name}.xml').write_text(
            f'<testsuite name={quoteattr(name)} tests="{len(outcomes)}" failures="{count("failure")}" errors="0" skipped="{count("skipped")}">{cases}</testsuite>')

    def test_accepts_every_case_and_the_registered_skips(self):
        cuts = {'cuts[1]': 'pass', 'cuts[2]': 'skipped'}
        self.report(STORE, **{'keeps[1]': 'pass', 'keeps[2]': 'pass'})
        self.report(LOADER, reads='pass', readsOntario='pass', **cuts)
        self.assertEqual(LANE.verify(self.plan, 'on', self.reports), 5)
        self.report(LOADER, reads='pass', readsOntario='skipped', **cuts)
        self.assertEqual(LANE.verify(self.plan, 'bc', self.reports), 4)
        with self.assertRaisesRegex(LANE.Refused, 'LoaderIntegrationTest: readsOntario'):
            LANE.verify(self.plan, 'on', self.reports)
        self.report(LOADER, reads='pass', readsOntario='pass', **{'cuts[1]': 'skipped', 'cuts[2]': 'skipped'})
        with self.assertRaisesRegex(LANE.Refused, r'LoaderIntegrationTest: cuts\[1\]'):
            LANE.verify(self.plan, 'on', self.reports)

    def test_refuses_a_missing_class_a_missing_case_and_a_failure(self):
        self.report(STORE, **{'keeps[1]': 'pass', 'keeps[2]': 'pass'})
        with self.assertRaisesRegex(LANE.Refused, 'LoaderIntegrationTest: cuts'):
            LANE.verify(self.plan, 'bc', self.reports)
        self.report(LOADER, reads='pass', readsOntario='pass', **{'cuts[1]': 'pass'})
        self.report(STORE, **{'keeps[1]': 'pass'})
        with self.assertRaisesRegex(LANE.Refused, r'StoreIntegrationTest: keeps\[2\]'):
            LANE.verify(self.plan, 'on', self.reports)
        self.report(STORE, **{'keeps[1]': 'pass', 'keeps[2]': 'pass', 'added': 'failure'})
        with self.assertRaisesRegex(LANE.Refused, '1 failed'):
            LANE.verify(self.plan, 'on', self.reports)

    def test_release_plan_requires_both_provinces_and_every_case_once(self):
        plan = json.loads(LANE.PLAN.read_text())
        checks = {check['id']: check for check in plan['checks']}
        required = {name for row in plan['workstreams'] for name in row['requiredChecks']}
        for province, check in LANE.CHECKS.items():
            with self.subTest(province=province):
                self.assertIn(check, required)
                self.assertEqual(checks[check]['command'], ['python3', 'scripts/ci/native-form-databases.py', 'run', province, '{run}'])
                # The routed cases are the only list. A count here would be a second one.
                self.assertNotIn('requiredFamilies', checks[check])
                self.assertNotIn('minimumCases', checks[check])
                for name in LANE.selection(plan, province)[1]:
                    self.assertTrue((LANE.ROOT / 'src/test/java' / (name.replace('.', '/') + '.java')).is_file(), name)

    def test_unsafe_server_settings_never_reach_a_command(self):
        for name, value in (('URL', 'jdbc:mariadb://localhost:3306/openo'), ('URL', 'jdbc:mariadb://localhost:3306/?password=x'),
                            ('USER', 'root;'), ('PASSWORD', 'a&b')):
            environment = {'CARLOS_TEST_MARIADB_URL': 'jdbc:mariadb://localhost:3306/', 'CARLOS_TEST_MARIADB_' + name: value}
            with self.subTest(name=name), patch.dict(LANE.os.environ, environment), patch.object(LANE.subprocess, 'run') as started:
                with self.assertRaises(LANE.Refused):
                    LANE.run(self.plan, 'on', self.reports, True)
                started.assert_not_called()


if __name__ == '__main__':
    unittest.main()
