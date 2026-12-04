# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later
"""Keep the build container's Maven runs behind the Maven Central rate-limit wrapper.

Maven Central answers GitHub-hosted runners with HTTP 429. Plain Maven then backs off for
about five minutes per request before it gives up, so a job that has to fetch two
artifacts spends ten minutes and fails with no build or test evidence at all. The
dev-container wrapper caps that backoff and retries the same command once through the
Google Cloud mirror of Central; a failure that is not a Central 429 is never retried.
"""
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]
WRAPPER = '/workspace/.github/actions/dev-container/bin/mvn'
# `make` (.devcontainer/development/scripts/make) calls `mvn` by name.
PATH_EXPORT = 'export PATH="/workspace/.github/actions/dev-container/bin:$PATH"'
WORKFLOWS = ('cds-transfer.yml', 'cds-import-native.yml', 'cds-export-resources.yml', 'maven-project.yml')
# Verbatim from a CDS job that Central throttled (only the timestamp prefix removed).
CENTRAL_RATE_LIMIT = (
    '[ERROR] Non-resolvable import POM: The following artifacts could not be resolved: '
    'org.springframework:spring-framework-bom:pom:7.0.11 (absent): Could not transfer artifact '
    'org.springframework:spring-framework-bom:pom:7.0.11 from/to central '
    '(https://repo.maven.apache.org/maven2): transfer failed for '
    'https://repo.maven.apache.org/maven2/org/springframework/spring-framework-bom/7.0.11/'
    'spring-framework-bom-7.0.11.pom, status: 429 @ line 500, column 25')


def workflow(name):
    return (ROOT / '.github' / 'workflows' / name).read_text()


def run_blocks(text):
    """Each step's run: value, inline or block, as written in the workflow."""
    lines = text.splitlines()
    for index, line in enumerate(lines):
        match = re.match(r'^(\s*)(?:- )?run:(.*)$', line)
        if match:
            block = [match.group(2)]
            for following in lines[index + 1:]:
                if following.strip() and len(following) - len(following.lstrip()) <= len(match.group(1)):
                    break
                block.append(following)
            yield '\n'.join(block)


class CiMavenRateLimitTest(unittest.TestCase):
    def test_workflows_run_container_maven_only_through_the_wrapper(self):
        for name in WORKFLOWS:
            with self.subTest(workflow=name):
                text = workflow(name)
                bare = re.findall(r'(?<![\w./-])mvn(?![\w.-])', text)
                self.assertEqual(bare, [], name + ' must run Maven through ' + WRAPPER)
                self.assertIn(WRAPPER, text)

    def test_container_make_targets_find_the_wrapper_first_on_path(self):
        targets = []
        for name in WORKFLOWS:
            for block in run_blocks(workflow(name)):
                targets.extend((name, block, match) for match in re.finditer(r'^\s*make\b.*$', block, re.M))
        self.assertTrue(targets)
        for name, block, match in targets:
            with self.subTest(workflow=name, target=match.group(0).strip()):
                script = re.search(r"bash -e?c '", block)
                # Single quotes, so $PATH is the container's and not the runner's.
                self.assertIsNotNone(script, 'make must run in a single-quoted container script')
                self.assertIn(PATH_EXPORT, block[script.end():match.start()])

    def test_native_tier_runs_its_maven_commands_through_the_wrapper(self):
        invocations = [(name, line.strip()) for name in WORKFLOWS
                       for line in workflow(name).splitlines()
                       if 'scripts/ci/run-cds-native-tier.py' in line]
        self.assertTrue(invocations)
        for name, line in invocations:
            with self.subTest(workflow=name, invocation=line):
                self.assertIn('--maven ' + WRAPPER, line)

    def run_wrapper(self, first_output, first_status):
        """Run the real wrapper over a recording Maven that fails only its first call."""
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            binary = root / 'bin'
            binary.mkdir()
            maven = binary / 'mvn'
            maven.write_text('#!' + sys.executable + '''
import json, os, sys
from pathlib import Path
path = Path(os.environ['MVN_TEST_CALLS'])
calls = json.loads(path.read_text()) if path.exists() else []
calls.append(sys.argv[1:])
path.write_text(json.dumps(calls))
if len(calls) == 1:
    print(os.environ['MVN_TEST_FIRST_OUTPUT'])
    sys.exit(int(os.environ['MVN_TEST_FIRST_STATUS']))
''')
            maven.chmod(0o755)
            calls = root / 'calls.json'
            environment = dict(os.environ, PATH=str(binary) + os.pathsep + os.environ['PATH'],
                               MVN_TEST_CALLS=str(calls), MVN_TEST_FIRST_OUTPUT=first_output,
                               MVN_TEST_FIRST_STATUS=str(first_status))
            completed = subprocess.run(
                ['bash', str(ROOT / '.github/actions/dev-container/bin/mvn'), '-B', '-q', 'surefire:test'],
                env=environment, capture_output=True, text=True, timeout=30)
            return completed, json.loads(calls.read_text())

    def test_wrapper_retries_a_quiet_central_rate_limit_once_through_the_mirror(self):
        completed, calls = self.run_wrapper(CENTRAL_RATE_LIMIT, 1)
        self.assertEqual(completed.returncode, 0, completed.stdout + completed.stderr)
        self.assertEqual(len(calls), 2)
        for call in calls:
            self.assertIn('-Daether.connector.http.retryHandler.intervalMax=10000', call)
            self.assertEqual(call[-3:], ['-B', '-q', 'surefire:test'])
        self.assertNotIn('--settings', calls[0])
        settings = Path(calls[1][calls[1].index('--settings') + 1]).resolve()
        self.assertEqual(settings, ROOT / '.github/actions/dev-container/maven-alternate-central-settings.xml')

    def test_wrapper_never_repeats_a_run_that_failed_for_another_reason(self):
        completed, calls = self.run_wrapper('[ERROR] Tests run: 3, Failures: 1, Errors: 0, Skipped: 0', 1)
        self.assertEqual(completed.returncode, 1)
        self.assertEqual(len(calls), 1)


if __name__ == '__main__':
    unittest.main()
