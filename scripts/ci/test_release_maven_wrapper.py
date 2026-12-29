# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""The release builds wait out Maven Central rate limiting instead of failing a release.

scripts/release-maven/mvn repeats a Maven command that a Central 429 or 5xx failed before
any test started, after a growing wait. After CARLOS_RELEASE_MAVEN_CENTRAL_WAIT seconds it
switches to the Google Cloud mirror, but only for a command that enforces the pinned
SHA-512 list (docs/maven-trusted-checksums.md). These tests run it against a stand-in Maven
and a stand-in sleep, and check that both release workflows run Maven through it.
"""
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import unittest

from defusedxml import ElementTree

ROOT = Path(__file__).resolve().parents[2]
WRAPPER = ROOT / 'scripts/release-maven/mvn'
SETTINGS = ROOT / 'scripts/release-maven/central-mirror-settings.xml'
CI_SETTINGS = ROOT / '.github/actions/dev-container/maven-alternate-central-settings.xml'
sys.path.insert(0, str(ROOT / 'scripts'))
import maven_trusted_checksums  # noqa: E402

PINNED = maven_trusted_checksums.enforce_args_for('/workspace/.mvn/checksums')
CENTRAL_429 = (
    '[ERROR] Plugin se.vandmo:dependency-lock-maven-plugin:1.1.1 or one of its dependencies could not be resolved:\n'
    '[ERROR] \tThe following artifacts could not be resolved: se.vandmo:dependency-lock-maven-plugin:pom:1.1.1 '
    '(absent): Could not transfer artifact se.vandmo:dependency-lock-maven-plugin:pom:1.1.1 from/to central '
    '(https://repo.maven.apache.org/maven2): transfer failed for https://repo.maven.apache.org/maven2/'
    'se/vandmo/dependency-lock-maven-plugin/1.1.1/dependency-lock-maven-plugin-1.1.1.pom, status: 429')
CENTRAL_503 = CENTRAL_429.replace('status: 429', 'status: 503')
CENTRAL_404 = CENTRAL_429.replace('status: 429', 'status: 404')
MIRROR_429 = CENTRAL_429.replace('https://repo.maven.apache.org/maven2',
                                 'https://storage.googleapis.com/maven-central/maven2')
TEST_FAILURE = '[ERROR] Tests run: 3, Failures: 1, Errors: 0, Skipped: 0'
OTHER_FAILURE = '[ERROR] COMPILATION ERROR'
GOAL = ['-B', 'clean', 'package']


def workflow(name):
    return (ROOT / '.github/workflows' / name).read_text()


def step(text, name):
    start = text.index(f'- name: {name}\n')
    following = re.compile(r'(?m)^      - ').search(text, start + 1)
    return text[start:following.start() if following else len(text)]


def job(text, name):
    start = text.index(f'\n  {name}:\n')
    following = re.compile(r'(?m)^  [^\s#]').search(text, start + 2)
    return text[start:following.start() if following else len(text)]


class WrapperTest(unittest.TestCase):
    def run_wrapper(self, attempts, arguments, **environment):
        """attempts: (output, status) per Maven run; the last one repeats."""
        with tempfile.TemporaryDirectory() as folder:
            root = Path(folder)
            binary = root / 'bin'
            binary.mkdir()
            (binary / 'mvn').write_text('#!' + sys.executable + '''
import json, os, sys
from pathlib import Path
path = Path(os.environ['MVN_TEST_CALLS'])
calls = json.loads(path.read_text()) if path.exists() else []
calls.append(sys.argv[1:])
path.write_text(json.dumps(calls))
attempts = json.loads(os.environ['MVN_TEST_ATTEMPTS'])
output, status = attempts[min(len(calls), len(attempts)) - 1]
print(output)
sys.exit(status)
''')
            (binary / 'sleep').write_text('#!' + sys.executable + '''
import os, sys
with open(os.environ['MVN_TEST_SLEEPS'], 'a') as sleeps:
    sleeps.write(sys.argv[1] + '\\n')
''')
            for tool in binary.iterdir():
                tool.chmod(0o755)
            calls, sleeps = root / 'calls.json', root / 'sleeps'
            sleeps.write_text('')
            env = {key: value for key, value in os.environ.items() if not key.startswith('CARLOS_RELEASE_MAVEN_')}
            env.update(PATH=f'{WRAPPER.parent}{os.pathsep}{binary}{os.pathsep}{os.environ["PATH"]}',
                       MVN_TEST_CALLS=str(calls), MVN_TEST_SLEEPS=str(sleeps),
                       MVN_TEST_ATTEMPTS=json.dumps(attempts), **environment)
            completed = subprocess.run(['bash', str(WRAPPER), *arguments], env=env, cwd=root,
                                       capture_output=True, text=True, timeout=60)
            return (completed, json.loads(calls.read_text()) if calls.exists() else [],
                    [int(line) for line in sleeps.read_text().split()])

    def assertCentral(self, call):
        self.assertNotIn('--settings', call)

    def assertMirror(self, call):
        self.assertEqual(Path(call[call.index('--settings') + 1]).resolve(), SETTINGS)

    def test_a_central_429_is_waited_out_and_the_command_repeated(self):
        for refusal in (CENTRAL_429, CENTRAL_503):
            with self.subTest(refusal=refusal[-3:]):
                completed, calls, sleeps = self.run_wrapper([(refusal, 1), ('[INFO] BUILD SUCCESS', 0)], PINNED + GOAL)
                self.assertEqual(completed.returncode, 0, completed.stdout + completed.stderr)
                self.assertEqual(sleeps, [60])
                self.assertEqual(len(calls), 2)
                for call in calls:
                    self.assertCentral(call)
                    self.assertEqual(call[-len(PINNED + GOAL):], PINNED + GOAL)
                    self.assertIn('-Daether.connector.http.retryHandler.intervalMax=10000', call)

    def test_a_pinned_build_moves_to_the_mirror_after_the_central_wait(self):
        completed, calls, sleeps = self.run_wrapper(
            [(CENTRAL_429, 1), (CENTRAL_429, 1), (CENTRAL_429, 1), (CENTRAL_429, 1), ('[INFO] BUILD SUCCESS', 0)],
            PINNED + GOAL)
        self.assertEqual(completed.returncode, 0, completed.stdout + completed.stderr)
        # 60 + 120 + 240 = 420 s; another 300 s would pass the 600 s Central wait.
        self.assertEqual(sleeps, [60, 120, 240])
        for call in calls[:4]:
            self.assertCentral(call)
        self.assertMirror(calls[4])
        self.assertEqual(calls[4][-len(PINNED + GOAL):], PINNED + GOAL)
        self.assertIn('Google Cloud mirror', completed.stdout)

    def test_the_mirror_is_waited_out_too_until_the_total_wait(self):
        completed, calls, sleeps = self.run_wrapper(
            [(CENTRAL_429, 1)] * 4 + [(MIRROR_429, 2)], PINNED + GOAL)
        self.assertEqual(completed.returncode, 2)
        self.assertEqual(sleeps, [60, 120, 240, 300, 300, 300])  # 1,320 s; 300 more passes 1,500
        self.assertEqual([('--settings' in call) for call in calls], [False] * 4 + [True] * 4)
        self.assertIn('::error::', completed.stdout)

    def test_a_build_without_the_pinned_list_never_uses_the_mirror(self):
        unpinned = {
            'no list': GOAL,
            'recording': maven_trusted_checksums.record_args('/tmp/record') + GOAL,
            'partial list': [argument for argument in PINNED if 'failIfMissing' not in argument] + GOAL,
            'own settings': PINNED + ['--settings', '/tmp/settings.xml'] + GOAL,
            'own short settings': PINNED + ['-s/tmp/settings.xml'] + GOAL,
        }
        for name, arguments in unpinned.items():
            with self.subTest(case=name):
                completed, calls, sleeps = self.run_wrapper([(CENTRAL_429, 3)], arguments)
                self.assertEqual(completed.returncode, 3)
                self.assertEqual(sleeps, [60, 120, 240, 300, 300, 300])
                self.assertEqual(len(calls), 7)
                self.assertFalse([call for call in calls if str(SETTINGS) in call])

    def test_the_waits_follow_the_configured_limits(self):
        completed, calls, sleeps = self.run_wrapper(
            [(CENTRAL_429, 1), ('[INFO] BUILD SUCCESS', 0)], PINNED + GOAL, CARLOS_RELEASE_MAVEN_CENTRAL_WAIT='0')
        self.assertEqual((completed.returncode, sleeps), (0, []))
        self.assertMirror(calls[1])
        completed, calls, sleeps = self.run_wrapper([(CENTRAL_429, 4)], GOAL, CARLOS_RELEASE_MAVEN_TOTAL_WAIT='200')
        self.assertEqual((completed.returncode, sleeps, len(calls)), (4, [60, 120], 3))

    def test_any_other_failure_is_returned_at_once(self):
        for output in (OTHER_FAILURE, CENTRAL_404, TEST_FAILURE, CENTRAL_429 + '\n' + TEST_FAILURE,
                       CENTRAL_429.replace('[ERROR]', '[WARNING]') + '\n' + OTHER_FAILURE,
                       MIRROR_429):
            with self.subTest(output=output[:40]):
                completed, calls, sleeps = self.run_wrapper([(output, 5)], PINNED + GOAL)
                self.assertEqual((completed.returncode, len(calls), sleeps), (5, 1, []))

    def test_a_coloured_central_429_is_recognised(self):
        coloured = CENTRAL_429.replace('[ERROR]', '[\x1b[1;31mERROR\x1b[m]')
        completed, calls, sleeps = self.run_wrapper([(coloured, 1), ('', 0)], GOAL)
        self.assertEqual((completed.returncode, len(calls), sleeps), (0, 2, [60]))

    def test_release_mirror_settings_send_only_central_to_google(self):
        namespaces = {'s': 'http://maven.apache.org/SETTINGS/1.0.0'}

        def mirrors(path):
            return [(mirror.findtext('s:id', namespaces=namespaces), mirror.findtext('s:url', namespaces=namespaces),
                     mirror.findtext('s:mirrorOf', namespaces=namespaces))
                    for mirror in ElementTree.parse(path).getroot().iterfind('s:mirrors/s:mirror', namespaces)]
        self.assertEqual(mirrors(SETTINGS), [('central', 'https://storage.googleapis.com/maven-central/maven2',
                                              'central,A_maven.central')])
        self.assertEqual(mirrors(SETTINGS), mirrors(CI_SETTINGS))


class ReleaseWorkflowTest(unittest.TestCase):
    def test_the_release_war_and_sbom_are_built_through_the_release_wrapper(self):
        build = step(workflow('publish-release.yml'), 'Build the WAR and CycloneDX SBOM from a clean checkout')
        script = build[build.index('bash -euo pipefail -c "'):]
        export = script.index('export PATH=/workspace/scripts/release-maven:\\$PATH\n')
        runs = [match.start() for match in re.finditer(r'(?m)^\s+mvn ', script)]
        self.assertEqual(len(runs), 3)
        self.assertLess(export, runs[0])
        self.assertIn('test \\"\\$(command -v mvn)\\" = /workspace/scripts/release-maven/mvn', script[export:runs[0]])

    def test_the_debian_packages_are_built_through_the_release_wrapper_without_tokens(self):
        build = step(workflow('deb-packages.yml'), 'Build the packages')
        package = build.index('dpkg-buildpackage -us -uc -b')
        export = build.index('export PATH="$GITHUB_WORKSPACE/scripts/release-maven:$PATH"\n')
        self.assertLess(export, package)
        self.assertIn('test "$(command -v mvn)" = "$GITHUB_WORKSPACE/scripts/release-maven/mvn"', build[export:package])
        # The env -u line and its continued dpkg-buildpackage line.
        command = build[build.rindex('env -u', 0, package):package]
        for variable in ('GH_TOKEN', 'ACTIONS_ID_TOKEN_REQUEST_TOKEN', 'ACTIONS_ID_TOKEN_REQUEST_URL'):
            with self.subTest(variable=variable):
                self.assertIn(f'-u {variable}', command)

    def test_release_jobs_leave_room_to_wait_out_central(self):
        for name, job_name in (('publish-release.yml', 'package-and-publish'), ('deb-packages.yml', 'build-debs')):
            with self.subTest(workflow=name):
                minutes = int(re.search(r'timeout-minutes: (\d+)', job(workflow(name), job_name)).group(1))
                # Normal runs take under 10 minutes; one wrapper run may wait 25.
                self.assertGreaterEqual(minutes, 90)

    def test_ci_lints_the_release_wrapper(self):
        self.assertIn('scripts/release-maven/mvn', step(workflow('ci-validation.yml'), 'Lint CI shell helpers'))


if __name__ == '__main__':
    unittest.main()
