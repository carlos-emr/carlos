# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
import importlib.util
import json
from pathlib import Path
import re
import tempfile
import unittest
from unittest.mock import patch
from xml.sax.saxutils import quoteattr

SPEC = importlib.util.spec_from_file_location('native_form_databases', Path(__file__).with_name('native-form-databases.py'))
LANE = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(LANE)
STORE, LOADER = 'example.StoreIntegrationTest', 'example.LoaderIntegrationTest'

# A comment, or a text, which is kept as "".
TEXT = re.compile(r'/\*.*?\*/|//[^\n]*|"""(?:\\.|[^\\])*?"""|"(?:\\.|[^"\\\n])*"|\'(?:\\.|[^\'\\\n])+\'', re.S)
ARGUMENTS = r'(?:\s*\((?:[^()]|\((?:[^()]|\([^()]*\))*\))*\))?'
ANNOTATION = r'@(?:Test|ParameterizedTest|RepeatedTest|TestFactory|TestTemplate)\b'
METHOD = re.compile(ANNOTATION + ARGUMENTS + r'(?:\s*@[\w.]+' + ARGUMENTS + r')*\s+(?:[\w.]+(?:<[^(){};]*>)?(?:\[\])?\s+)+(\w+)\s*\(')
# Reads the test classes only as classes, and needs no database.
READS_CLASSES = 'DatabaseConditionUnitTest'


def test_methods(source):
    """The names of the test methods in a Java source. A method that cannot be read is an error, not a gap."""
    code = TEXT.sub(lambda text: '' if text[0].startswith('/') else '""', source)
    names = METHOD.findall(code)
    if len(names) != len(re.findall(ANNOTATION, code)):
        raise ValueError(f'{len(re.findall(ANNOTATION, code))} test annotations, but {len(names)} test methods were read')
    return set(names)


def database_tests(root):
    """Every Java test that can meet the database: its test methods, by class name.

    Such a class names one of the properties, or uses a class that does. Whether it is skipped without a database says
    nothing: a test that also runs in memory would pass there and never be missed.
    """
    sources = {path: path.read_text() for path in root.rglob('*.java')}
    words = {path: set(re.findall(r'\w+', TEXT.sub(' ', source))) for path, source in sources.items()}
    found = {path for path, source in sources.items() if any(f'"{name}"' in source for name in LANE.PROPERTIES)}
    waiting = list(found)
    while waiting:
        name = waiting.pop().stem
        users = {path for path in sources if path not in found and name in words[path]}
        found |= users
        waiting += users
    tests = {path: test_methods(sources[path]) for path in found if path.stem != READS_CLASSES}
    return {'.'.join(path.relative_to(root).with_suffix('').parts): methods for path, methods in tests.items() if methods}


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

    def test_release_plan_names_every_database_test_and_no_other(self):
        tests = database_tests(LANE.ROOT / 'src/test/java')
        self.assertIn('io.github.carlos_emr.carlos.form.engine.store.MappedStoreIntegrationTest', tests)
        checks = {check['id']: check for check in json.loads(LANE.PLAN.read_text())['checks']}
        named = {}
        for part in ('routedSkips', 'databaseCases'):
            for name, route in checks['java-all'].get(part, {}).items():
                if route['check'] in LANE.CHECKS.values():
                    named.setdefault(name.split('$')[0], set()).update(re.match(r'\w+', case)[0] for _, case in LANE.cases(route, passing=False))
        with self.subTest('every class'):
            self.assertEqual(sorted(tests.keys() - named.keys()), [], 'database tests that no lane runs')
        for name, planned in sorted(named.items()):
            with self.subTest(name=name):
                methods = tests.get(name) or test_methods((LANE.ROOT / 'src/test/java' / (name.replace('.', '/') + '.java')).read_text())
                self.assertEqual(sorted(methods - planned), [], 'test methods that the plan does not name')
                self.assertEqual(sorted(planned - methods), [], 'test methods of the plan that are gone')

    def test_finds_a_database_test_that_also_runs_in_memory(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / 'a').mkdir()
            for name, source in {
                    'Chart': 'class Chart { static final String URL = "native.forms.operation.test.url"; }',
                    'InMemoryTest': """class InMemoryTest {
                        /** Not {@link Chart}: @Test void inAComment() { } */
                        List<Boolean> databases() { return System.getProperty(Chart.URL, "@Test void inAText()") ; }
                        @ParameterizedTest(name = "{0} (a) \\"b\\"") @MethodSource("databases") // Chart
                        void shouldRun_inBoth(boolean isServer) { }
                        @Test @DisplayName(") {") public void shouldRun_once() throws Exception { }
                        @TestFactory Stream<Map<String, DynamicTest>> shouldRun_forEach() { } }""",
                    'UserTest': 'class UserTest extends InMemoryTest { @Test void own() { } }',
                    'OtherTest': 'class OtherTest { /* Chart */ @Test void other() { String text = "Chart"; } }',
                    READS_CLASSES: 'class X { @Test void reads() { Chart.class.getName(); } }'}.items():
                (root / 'a' / (name + '.java')).write_text(source)
            self.assertEqual(database_tests(root), {'a.InMemoryTest': {'shouldRun_inBoth', 'shouldRun_once', 'shouldRun_forEach'}, 'a.UserTest': {'own'}})
        with self.assertRaisesRegex(ValueError, '1 test annotations, but 0'):
            test_methods('class Odd { @Test }')

    def test_a_case_that_also_runs_in_memory_is_required_on_the_database(self):
        both = 'example.BothIntegrationTest'
        self.plan['checks'][0]['databaseCases'] = {both: {'check': LANE.CHECKS['on'], 'cases': ['pairs[1]', 'pairs[2]', 'locksOfOntario[2]']}}
        self.plan['checks'][2]['routedSkips'][both] = {'check': LANE.CHECKS['on'], 'cases': ['locksOfOntario[2]']}
        self.assertIn(both, LANE.selection(self.plan, 'on')[1])
        self.report(STORE, **{'keeps[1]': 'pass', 'keeps[2]': 'pass'})
        self.report(LOADER, reads='pass', readsOntario='skipped', **{'cuts[1]': 'pass', 'cuts[2]': 'skipped'})
        # Without the property the class passes too, with one case less.
        self.report(both, **{'pairs[1]': 'pass', 'locksOfOntario[2]': 'skipped'})
        with self.assertRaisesRegex(LANE.Refused, r'1 required cases .* example.BothIntegrationTest: pairs\[2\]'):
            LANE.verify(self.plan, 'bc', self.reports)
        self.report(both, **{'pairs[1]': 'pass', 'pairs[2]': 'pass', 'locksOfOntario[2]': 'skipped'})
        self.assertEqual(LANE.verify(self.plan, 'bc', self.reports), 6)
        self.plan['checks'][0]['databaseCases'][both]['cases'] = []
        with self.assertRaisesRegex(LANE.Refused, 'without a case'):
            LANE.selection(self.plan, 'on')

    def test_unsafe_server_settings_never_reach_a_command(self):
        for name, value in (('URL', 'jdbc:mariadb://localhost:3306/openo'), ('URL', 'jdbc:mariadb://localhost:3306/?password=x'),
                            ('USER', 'root;'), ('PASSWORD', 'a&b')):
            environment = {'CARLOS_TEST_MARIADB_URL': 'jdbc:mariadb://localhost:3306/', 'CARLOS_TEST_MARIADB_' + name: value}
            with self.subTest(name=name), patch.dict(LANE.os.environ, environment), patch.object(LANE.subprocess, 'run') as started:
                with self.assertRaises(LANE.Refused):
                    LANE.run(self.plan, 'on', self.reports, True)
                started.assert_not_called()


    def test_workflow_checks_and_uploads_native_form_database_jacoco_artifacts(self):
        workflow = (LANE.ROOT / '.github/workflows/maven-project.yml').read_text()
        blocks = re.split(r'(?m)^      - name: ', workflow)
        verify_step = next(block for block in blocks if block.startswith('Verify native form storage against new Ontario and BC databases\n'))
        self.assertIn('for province in on bc; do', verify_step)
        self.assertIn('test -s "target/native-form-databases/$province/jacoco.exec"', verify_step)
        self.assertIn('test -s "target/native-form-databases/$province/coverage/jacoco.xml"', verify_step)
        upload_step = next(block for block in blocks if block.startswith('Preserve sanitized MariaDB test results\n'))
        self.assertIn('target/native-form-databases/*/coverage/jacoco.xml', upload_step)
        self.assertIn('target/native-form-databases/*/jacoco.exec', upload_step)


if __name__ == '__main__':
    unittest.main()
