# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Keep the build container's Maven runs behind the Maven Central rate-limit wrapper.

Maven Central answers GitHub-hosted runners with HTTP 429. Plain Maven then backs off for
about five minutes per request before it gives up, so a job that has to fetch two
artifacts spends ten minutes and fails with no build or test evidence at all. The
dev-container wrapper caps that backoff and runs the same command once more through the
Google Cloud mirror of Central, but only when a Central 429 failed the build before any
test started: any other failure, or a run whose tests had started, is never repeated.

The package smoke build runs Maven through the same wrapper. The release builds do not:
what they build is published, so they use scripts/release-maven/mvn, which reaches the
mirror only with the pinned SHA-512 list enforced (test_release_maven_wrapper.py).
"""
import ast
import json
import os
from pathlib import Path, PurePosixPath
import re
import shlex
import subprocess
import sys
import tempfile
import textwrap
import unittest

from defusedxml import ElementTree

ROOT = Path(__file__).resolve().parents[2]
WRAPPER = '/workspace/.github/actions/dev-container/bin/mvn'
SETTINGS = ROOT / '.github/actions/dev-container/maven-alternate-central-settings.xml'
GOOGLE_CENTRAL = 'https://storage.googleapis.com/maven-central/maven2'
WORKFLOWS = ('cds-transfer.yml', 'cds-import-native.yml', 'cds-export-resources.yml',
             'cds-export-installed.yml', 'cds-import-performance.yml', 'cds-export-performance.yml',
             'maven-project.yml', 'sonarcloud.yml')
# The CDS harnesses run Maven in the build container from their --maven option. Its
# default, plain mvn, stays for runs outside these workflows (the native tier's release
# verifier, the documented manual runs), so each workflow passes the wrapper to the harness.
HARNESS_WORKFLOWS = {
    'scripts/ci/run-cds-native-tier.py': ('cds-transfer.yml', 'cds-import-native.yml'),
    'scripts/ci/run-cds-export-installed-ci.py': ('cds-export-installed.yml',),
    'scripts/ci/run-cds-performance-ci.py': ('cds-import-performance.yml', 'cds-export-performance.yml'),
}
# `make` (.devcontainer/development/scripts/make), a bare `mvn` and the Maven scripts in
# maven-project.yml look Maven up on PATH, so their container script must first put the
# wrapper on the container's own PATH: escaped in a double-quoted script, so that the
# runner's shell leaves it alone.
PATH_EXPORTS = {
    '"': r'export PATH=/workspace/.github/actions/dev-container/bin:\$PATH',
    "'": 'export PATH="/workspace/.github/actions/dev-container/bin:$PATH"',
}
CONTAINER_SCRIPT = re.compile(r'''docker exec [^\n]*?\bbash -e?c (["'])''')
# A container command and its backslash-continued lines; a token passed into it by name.
DOCKER_EXEC = re.compile(r'docker exec\b(?:[^\n]*\\\n)*[^\n]*')
TOKEN_ENV = re.compile(r'(?<!\S)(?:-e|--env)(?:[ \t]+|=)\w*TOKEN\w*(?!\w)', re.I)
# Every Maven command: bare, or behind any path, an absolute /usr/bin/mvn included.
MAVEN = re.compile(r'''(?<![\w.-])(?:[^\s'"=]*/)?mvn(?![\w.-])''')
# package-smoke.yml builds both packages with dpkg-buildpackage in a container job, where
# debian/rules runs a bare mvn, so the build step puts the wrapper first on the job
# container's own PATH. $GITHUB_WORKSPACE is the checkout's path in that container.
PACKAGE_SMOKE, PACKAGE_SMOKE_JOB = 'package-smoke.yml', 'build'
PACKAGE_PATH_EXPORT = 'export PATH="$GITHUB_WORKSPACE/.github/actions/dev-container/bin:$PATH"'
# What would hand that job a token: a secret, the job's own token, or an OIDC token
# (id-token, which write-all also grants).
TOKEN_SOURCE = re.compile(r'secrets\.|github\.token|id-token|write-all', re.I)
# The release builds keep plain Maven: their jobs hold GH_TOKEN and can mint the OIDC
# token behind the release attestations, and what they build is published. A Central
# 429 fails such a run, which the release process reruns (docs/release-process.md).
RELEASE_WORKFLOWS = ('deb-packages.yml', 'publish-release.yml')
# Verbatim from a CDS job that Central throttled (only the timestamp prefix removed). The
# package smoke build on main failed on the same line.
CENTRAL_RATE_LIMIT = (
    '[ERROR] Non-resolvable import POM: The following artifacts could not be resolved: '
    'org.springframework:spring-framework-bom:pom:7.0.11 (absent): Could not transfer artifact '
    'org.springframework:spring-framework-bom:pom:7.0.11 from/to central '
    '(https://repo.maven.apache.org/maven2): transfer failed for '
    'https://repo.maven.apache.org/maven2/org/springframework/spring-framework-bom/7.0.11/'
    'spring-framework-bom-7.0.11.pom, status: 429 @ line 500, column 25')
LOCK_PLUGIN_RATE_LIMIT = (
    '[ERROR] Plugin se.vandmo:dependency-lock-maven-plugin:1.1.1 or one of its dependencies could not be resolved:\n'
    '[ERROR] \tThe following artifacts could not be resolved: se.vandmo:dependency-lock-maven-plugin:pom:1.1.1 '
    '(absent): Could not transfer artifact se.vandmo:dependency-lock-maven-plugin:pom:1.1.1 from/to central '
    '(https://repo.maven.apache.org/maven2): transfer failed for https://repo.maven.apache.org/maven2/'
    'se/vandmo/dependency-lock-maven-plugin/1.1.1/dependency-lock-maven-plugin-1.1.1.pom, status: 429')
SUREFIRE_PROVIDER_RATE_LIMIT = (
    '[ERROR] Failed to execute goal org.apache.maven.plugins:maven-surefire-plugin:3.5.6:test '
    '(default-test) on project carlos: Failed to collect dependencies at '
    'org.apache.maven.surefire:surefire-junit-platform:jar:3.5.6: Could not transfer artifact '
    'org.apache.maven.surefire:surefire-junit-platform:pom:3.5.6 from/to central '
    '(https://repo.maven.apache.org/maven2): transfer failed for '
    'https://repo.maven.apache.org/maven2/org/apache/maven/surefire/surefire-junit-platform/3.5.6/'
    'surefire-junit-platform-3.5.6.pom, status: 429 -> [Help 1]')
# Verbatim from the build job Central throttled: its make runs Maven without -B, so the
# level tag is coloured.
BUILD_JOB_RATE_LIMIT = (
    '[\x1b[1;31mERROR\x1b[m]     Non-resolvable import POM: The following artifacts could not be '
    'resolved: org.springframework:spring-framework-bom:pom:7.0.11 (absent): Could not transfer artifact '
    'org.springframework:spring-framework-bom:pom:7.0.11 from/to central '
    '(https://repo.maven.apache.org/maven2): transfer failed for '
    'https://repo.maven.apache.org/maven2/org/springframework/spring-framework-bom/7.0.11/'
    'spring-framework-bom-7.0.11.pom, status: 429 @ line 500, column 25 -> \x1b[1m[Help 2]\x1b[m')
WAR_DESCRIPTOR_RATE_LIMIT = (
    '[WARNING] Failed to retrieve plugin descriptor for org.apache.maven.plugins:maven-war-plugin:3.5.1:\n'
    '\tThe following artifacts could not be resolved: org.apache.maven.plugins:maven-war-plugin:pom:3.5.1 '
    '(absent): Could not transfer artifact org.apache.maven.plugins:maven-war-plugin:pom:3.5.1 from/to central '
    '(https://repo.maven.apache.org/maven2): transfer failed for https://repo.maven.apache.org/maven2/'
    'org/apache/maven/plugins/maven-war-plugin/3.5.1/maven-war-plugin-3.5.1.pom, status: 429')
MISSING_WAR_PREFIX = "[\x1b[1;31mERROR\x1b[m] No plugin found for prefix 'war' in the current project and in the plugin groups"
# Verbatim from Maven 3.9.12 run with -q against a Central that answered 429, the plugin
# named by its coordinates (what the CDS harnesses now do). Quiet Maven prints the 429 itself.
DEPENDENCY_PLUGIN_RATE_LIMIT = (
    '[ERROR] Plugin org.apache.maven.plugins:maven-dependency-plugin:3.11.0 or one of its dependencies '
    'could not be resolved:\n'
    '[ERROR] \tThe following artifacts could not be resolved: '
    'org.apache.maven.plugins:maven-dependency-plugin:pom:3.11.0 (absent): Could not transfer artifact '
    'org.apache.maven.plugins:maven-dependency-plugin:pom:3.11.0 from/to central '
    '(https://repo.maven.apache.org/maven2): transfer failed for https://repo.maven.apache.org/maven2/'
    'org/apache/maven/plugins/maven-dependency-plugin/3.11.0/maven-dependency-plugin-3.11.0.pom, status: 429')
# The same run with the "dependency:" prefix: -q drops the descriptor warning that carries the
# 429 (WAR_DESCRIPTOR_RATE_LIMIT's kind), leaving only this, which the wrapper cannot retry.
QUIET_DEPENDENCY_PREFIX = (
    "[ERROR] No plugin found for prefix 'dependency' in the current project and in the plugin groups "
    '[org.apache.maven.plugins, org.codehaus.mojo] available from the repositories '
    '[local (/root/.m2/repository), central (https://repo.maven.apache.org/maven2)] -> [Help 1]')


def workflow(name):
    return (ROOT / '.github' / 'workflows' / name).read_text()


def workflow_job(text, job):
    """One job of a workflow, from its key under jobs: to the next job's key."""
    start = re.search(rf'(?m)^  {re.escape(job)}:[ \t]*$', text)
    if start is None:
        raise LookupError(f'no job {job!r} under jobs:')
    following = re.compile(r'(?m)^  [^\s#]').search(text, start.end())
    return text[start.start():following.start() if following else len(text)]


def workflow_run_commands(text):
    """Return shell command lines from workflow run steps, including YAML folded scalars."""
    for script in workflow_run_scripts(text):
        yield from script


def workflow_run_scripts(text):
    """Return each workflow run step's shell command lines, as workflow_run_commands reads them."""
    lines = text.splitlines()
    next_step = 0
    for index, line in enumerate(lines):
        if index < next_step:
            continue
        step = re.match(r'^ *(?:- +)?(?P<key>run:)[ \t]*(?P<value>.+)$', line)
        if not step:
            continue
        value = step['value']
        scalar = re.fullmatch(r'([|>])([-+]?[1-9]?|[1-9][-+]) *(?:#.*)?', value)
        if not scalar:
            yield [value]
            continue
        block = []
        for child in lines[index + 1:]:
            if child.strip() and len(child) - len(child.lstrip(' ')) <= step.start('key'):
                break
            block.append(child)
        next_step = index + len(block) + 1
        indent = next((int(flag) for flag in scalar[2] if flag in '123456789'), None)
        body = ('\n'.join(line[step.start('key') + indent:] for line in block)
                if indent is not None else textwrap.dedent('\n'.join(block)))
        if scalar[1] == '>':
            # Only adjacent nonempty lines at the scalar's indentation fold.
            body = re.sub(r'(?m)(^[^ \t\n][^\n]*)\n(?=[^ \t\n])', r'\1 ', body)
        yield body.replace('\\\n', '').splitlines()


def workflow_harness_maven_arguments(text, harness):
    invocation = re.compile(r'(?:^|(?<=[\s;&|()]))python3[ \t]+' + re.escape(harness) + r'(?=\s|$)')
    for line in workflow_run_commands(text):
        if line.lstrip().startswith('#'):
            continue
        for match in invocation.finditer(line):
            lexer = shlex.shlex(line[match.start():], posix=True, punctuation_chars=';&|()')
            lexer.whitespace_split = True
            arguments = []
            for argument in lexer:
                if not argument.strip(';&|()'):
                    break
                arguments.append(argument)
            maven = []
            for index, argument in enumerate(arguments):
                flag, separator, value = argument.partition('=')
                if flag != '--maven':
                    continue
                if not separator and index + 1 < len(arguments):
                    value = arguments[index + 1]
                maven.append(value)
            yield maven


def harness_maven_literals(tree):
    defaults = [keyword.value for node in ast.walk(tree)
                if isinstance(node, ast.Call) and node.args
                and isinstance(node.args[0], ast.Constant) and node.args[0].value == '--maven'
                for keyword in node.keywords if keyword.arg == 'default']
    literals = [node for node in ast.walk(tree)
                if isinstance(node, ast.Constant) and isinstance(node.value, str)
                and PurePosixPath(node.value).name == 'mvn']
    return defaults, [node.value for node in literals if node not in defaults]

def script_end(text, opener):
    """Where the container script that this CONTAINER_SCRIPT match opens is closed."""
    quote, end = opener.group(1), opener.end()
    while True:
        end = text.index(quote, end)
        if quote == "'" or text[end - 1] != '\\':
            return end
        end += 1


def wrapper_first_on_path(text, position):
    """Whether the command at this offset of a workflow runs in a container script that
    put the wrapper first on the container's PATH before reaching it."""
    for opener in CONTAINER_SCRIPT.finditer(text, 0, position):
        if position < script_end(text, opener):
            return PATH_EXPORTS[opener.group(1)] in text[opener.end():position]
    return False


def token_spans(text):
    """The workflow's container commands that pass a token in, with any script they run.

    Maven in such a command must never retry through the mirror: what the mirror serves
    would run in the same process as the token."""
    spans = []
    for command in DOCKER_EXEC.finditer(text):
        end = command.end()
        opener = CONTAINER_SCRIPT.match(text, command.start())
        if opener:
            end = max(end, script_end(text, opener))
        if TOKEN_ENV.search(text, command.start(), opener.end() if opener else end):
            spans.append((command.start(), end))
    return spans


def inside(spans, position):
    return any(start <= position < end for start, end in spans)


def central_urls(settings):
    """Where Maven fetches Central's artifacts and its plugins from under these settings."""
    namespaces = {'s': 'http://maven.apache.org/SETTINGS/1.0.0'}
    root = ElementTree.parse(settings).getroot()
    active = {(profile.text or '').strip()
              for profile in root.iterfind('s:activeProfiles/s:activeProfile', namespaces)}
    urls = {}
    for profile in root.iterfind('s:profiles/s:profile', namespaces):
        if profile.findtext('s:id', namespaces=namespaces) in active:
            for kind, element in (('repositories', 'repository'), ('pluginRepositories', 'pluginRepository')):
                for repository in profile.iterfind(f's:{kind}/s:{element}', namespaces):
                    if repository.findtext('s:id', namespaces=namespaces) == 'central':
                        urls[kind] = repository.findtext('s:url', namespaces=namespaces)
    for mirror in root.iterfind('s:mirrors/s:mirror', namespaces):
        mirrored = {pattern.strip() for pattern in mirror.findtext('s:mirrorOf', '', namespaces).split(',')}
        if '!central' not in mirrored and mirrored & {'*', 'central', 'external:*'}:
            # A mirror of Central answers every request for it, artifacts and plugins alike.
            urls = dict.fromkeys(('repositories', 'pluginRepositories'),
                                 mirror.findtext('s:url', namespaces=namespaces))
    return urls


class CiMavenRateLimitTest(unittest.TestCase):
    def test_workflows_run_maven_only_through_the_wrapper(self):
        for name in WORKFLOWS:
            text = workflow(name)
            commands = list(MAVEN.finditer(text))
            self.assertIn(WRAPPER, [command.group(0) for command in commands], name)
            tokens = token_spans(text)
            for command in commands:
                # Maven given a token runs without the wrapper (the test below).
                if command.group(0) == WRAPPER or inside(tokens, command.start()):
                    continue
                with self.subTest(workflow=name, maven=command.group(0)):
                    # A bare mvn is the wrapper only where the wrapper is first on PATH.
                    self.assertEqual(command.group(0), 'mvn', name + ' must run Maven through ' + WRAPPER)
                    self.assertTrue(wrapper_first_on_path(text, command.start()),
                                    name + ' runs a bare mvn without the wrapper first on PATH')

    def test_maven_given_a_token_never_retries_through_the_mirror(self):
        # SonarCloud compiles with the wrapper, fetches the scanner separately
        # from Central, then runs plain Maven offline with both tokens.
        given_tokens = []
        for name in WORKFLOWS:
            text = workflow(name)
            tokens = token_spans(text)
            for command in MAVEN.finditer(text):
                if not inside(tokens, command.start()):
                    continue
                given_tokens.append(name)
                with self.subTest(workflow=name, maven=command.group(0)):
                    self.assertEqual(command.group(0), 'mvn',
                                     name + ' passes a token to Maven run through ' + command.group(0))
                    self.assertFalse(wrapper_first_on_path(text, command.start()),
                                     name + ' passes a token to Maven with the wrapper first on PATH')
        self.assertIn('sonarcloud.yml', given_tokens)

    def test_sonar_prefetch_is_token_free_and_analysis_is_offline(self):
        steps = workflow('sonarcloud.yml').split('\n      - name: ')
        prefetch, = [step for step in steps if 'prefetch-sonar-scanner.sh' in step]
        scan, = [step for step in steps if 'id: sonar_scan' in step]
        self.assertLess(steps.index(prefetch), steps.index(scan))
        self.assertNotRegex(prefetch, TOKEN_SOURCE)
        self.assertNotIn('TOKEN', prefetch)
        self.assertEqual(list(workflow_run_commands(prefetch)), [
            'docker exec -e SONAR_SCANNER_VERSION carlos-tomcat-dev bash scripts/ci/prefetch-sonar-scanner.sh'])
        helper = (ROOT / 'scripts/ci/prefetch-sonar-scanner.sh').read_text()
        for marker in (WRAPPER, SETTINGS.name, GOOGLE_CENTRAL):
            self.assertNotIn(marker, helper)
            self.assertNotIn(marker, scan)
        command, = [line for line in workflow_run_commands(scan) if 'docker exec' in line]
        self.assertIn('-e GITHUB_TOKEN -e SONAR_TOKEN', command)
        self.assertIn('mvn -B -o "org.sonarsource.scanner.maven:sonar-maven-plugin:${SONAR_SCANNER_VERSION}:sonar"',
                      command)

    def test_sonar_prefetch_retries_only_central_throttling_and_installs_only_on_success(self):
        # Record the real helper's calls and stand in for the network and the clock.
        stub = """
            sleep() { echo "sleep $1" >> "$HOME/calls"; }
            mvn() {
                [[ "$MAVEN_OPTS" == *"-Duser.home=$PWD" && "$PWD" != "$HOME" ]] || return 99
                echo "mvn $*" >> "$HOME/calls"
                mkdir -p .m2/repository
                echo fresh > .m2/repository/plugin
                if (( ++attempt <= failures )); then
                    echo "$message" >&2
                    return 23
                fi
            }
            attempt=0
            source scripts/ci/prefetch-sonar-scanner.sh
        """
        for message, failures, delays, status in (
                (CENTRAL_RATE_LIMIT, 0, [], 0),
                (BUILD_JOB_RATE_LIMIT, 1, [2], 0),
                (DEPENDENCY_PLUGIN_RATE_LIMIT, 2, [2, 4], 0),
                (CENTRAL_RATE_LIMIT, 4, [2, 4, 8], 23),
                (CENTRAL_RATE_LIMIT.replace('429', '403'), 1, [], 23),
                (CENTRAL_RATE_LIMIT.replace('repo.maven.apache.org', 'other.example'), 1, [], 23)):
            with self.subTest(message=message, failures=failures), tempfile.TemporaryDirectory() as home:
                plugin = Path(home) / '.m2/repository/plugin'
                plugin.parent.mkdir(parents=True)
                plugin.write_text('cached')
                result = subprocess.run(['bash', '-c', stub], cwd=ROOT, capture_output=True, text=True, timeout=15,
                                        env=dict(os.environ, HOME=home, SONAR_SCANNER_VERSION='1.2.3',
                                                 message=message, failures=str(failures)))
                self.assertEqual(result.returncode, status, result.stdout + result.stderr)
                self.assertEqual(plugin.read_text().strip(), 'cached' if status else 'fresh')
                calls = (Path(home) / 'calls').read_text().splitlines()
                self.assertEqual(calls[1::2], [f'sleep {delay}' for delay in delays])
                self.assertEqual(calls[::2], [calls[0]] * (1 + len(delays)))
                self.assertEqual(shlex.split(calls[0]), [
                    'mvn', '-B', '-U', '-ntp', '-itr', '-Daether.connector.http.retryHandler.intervalMax=10000',
                    '-Dmaven.wagon.httpconnectionManager.maxBackoffSeconds=10',
                    'org.sonarsource.scanner.maven:sonar-maven-plugin:1.2.3:help'])

    def test_token_check_covers_continued_commands_and_their_container_scripts(self):
        continued = ('          docker exec -e MAVEN_OPTS=-Xmx2g \\\n'
                     '            -e SONAR_TOKEN carlos-tomcat-dev \\\n'
                     f'            {WRAPPER} -B verify\n'
                     '          mvn -B package\n')
        script = ('          docker exec --env=GITHUB_TOKEN carlos-tomcat-dev bash -c "\n'
                  f'            {PATH_EXPORTS[chr(34)]}\n'
                  '            mvn -B verify\n'
                  '          "\n'
                  '          mvn -B package\n')
        assigned = 'docker exec -e sonar_token="$SONAR_TOKEN" carlos-tomcat-dev mvn -B verify\n'
        untouched = 'docker exec -e MAVEN_OPTS=-Dsonar.token=x carlos-tomcat-dev mvn -B verify\n'
        for text, given in ((continued, [WRAPPER]), (script, ['mvn']), (assigned, ['mvn']),
                            (untouched, [])):
            with self.subTest(text=text):
                spans = token_spans(text)
                self.assertEqual([command.group(0) for command in MAVEN.finditer(text)
                                  if inside(spans, command.start())], given)

    def test_container_make_targets_find_the_wrapper_first_on_path(self):
        targets = [(name, text, target) for name in WORKFLOWS for text in [workflow(name)]
                   for target in re.finditer(r'^\s*make\b.*$', text, re.M)]
        self.assertTrue(targets)
        for name, text, target in targets:
            with self.subTest(workflow=name, target=target.group(0).strip()):
                self.assertTrue(wrapper_first_on_path(text, target.start()),
                                name + ' runs make without the wrapper first on the container PATH')

    def test_container_scripts_find_the_wrapper_first_on_path(self):
        text = workflow('maven-project.yml')
        for script in ('check-ci-permission-test.sh', 'compile-edit-appointment-jsp.sh'):
            with self.subTest(script=script):
                invocations = [match.start() for match in re.finditer(re.escape(f'bash scripts/{script}'), text)]
                self.assertEqual(len(invocations), 1)
                self.assertTrue(wrapper_first_on_path(text, invocations[0]))

    def test_package_smoke_builds_the_packages_with_the_wrapper_first_on_path(self):
        job = workflow_job(workflow(PACKAGE_SMOKE), PACKAGE_SMOKE_JOB)
        builds = [[line.strip() for line in script] for script in workflow_run_scripts(job)
                  if any(line.strip().startswith('dpkg-buildpackage') for line in script)]
        self.assertEqual(len(builds), 1)
        script = builds[0]
        build = next(index for index, line in enumerate(script) if line.startswith('dpkg-buildpackage'))
        self.assertIn(PACKAGE_PATH_EXPORT, script[:build],
                      PACKAGE_SMOKE + ' builds the packages without the wrapper first on PATH')

    def test_debian_rules_looks_maven_up_on_path(self):
        # dpkg-buildpackage reaches the wrapper only through debian/rules' one bare mvn.
        rules = (ROOT / 'debian' / 'rules').read_text()
        self.assertEqual([command.group(0) for command in MAVEN.finditer(rules)], ['mvn'],
                         'debian/rules runs Maven other than through its one bare mvn')
        self.assertRegex(rules, r'(?m)^MVN[ \t]*:=[ \t]*mvn[ \t]')

    def test_package_smoke_build_job_holds_no_token(self):
        # What the mirror serves runs in this job, so no part of it may hold a token.
        text = workflow(PACKAGE_SMOKE)
        job = workflow_job(text, PACKAGE_SMOKE_JOB)
        for part in (text[:text.index('\njobs:\n')], job):
            found = TOKEN_SOURCE.search(part)
            self.assertIsNone(found, PACKAGE_SMOKE + ' gives the package build a token')
        # Unless told otherwise, checkout leaves its token in .git/config for Maven's git child.
        checkouts = [step for step in re.split(r'(?m)^      - ', job)
                     if re.search(r'(?m)^\s*uses: actions/checkout@', step)]
        self.assertTrue(checkouts)
        for checkout in checkouts:
            with self.subTest(checkout=checkout.splitlines()[0]):
                self.assertRegex(checkout, r'(?m)^\s+persist-credentials: false[ \t]*$')

    def test_release_builds_never_use_the_ci_wrapper(self):
        # The CI wrapper retries through the mirror without the pinned list. The release
        # builds reach the mirror only through scripts/release-maven/mvn, with the list.
        for name in RELEASE_WORKFLOWS:
            text = workflow(name)
            for marker in ('.github/actions/dev-container/bin', SETTINGS.name, GOOGLE_CENTRAL):
                with self.subTest(workflow=name, marker=marker):
                    self.assertNotIn(marker, text, name + ' lets a release build fetch through the mirror')
            with self.subTest(workflow=name, marker='scripts/release-maven'):
                self.assertIn('scripts/release-maven', text)

    def test_cds_harnesses_run_their_maven_commands_through_the_wrapper(self):
        for harness, expected_workflows in HARNESS_WORKFLOWS.items():
            callers = set()
            for name in WORKFLOWS:
                for arguments in workflow_harness_maven_arguments(workflow(name), harness):
                    callers.add(name)
                    with self.subTest(workflow=name, harness=harness):
                        self.assertEqual(arguments, [WRAPPER])
            for name in expected_workflows:
                with self.subTest(workflow=name, harness=harness):
                    self.assertIn(name, callers, f'{name} must invoke {harness}')

    def test_harness_workflow_check_respects_folded_arguments_and_command_boundaries(self):
        harness = 'scripts/ci/run-cds-native-tier.py'
        start = f'      - run: >-\n          python3 {harness}\n'
        self.assertEqual(list(workflow_harness_maven_arguments(
            start + f'          --maven "{WRAPPER}"\n', harness)), [[WRAPPER]])
        self.assertEqual(list(workflow_harness_maven_arguments(
            start + f'\n          echo --maven {WRAPPER}\n', harness)), [[]])
        self.assertEqual(list(workflow_harness_maven_arguments(
            f'      - run: python3 {harness} && echo --maven {WRAPPER}\n', harness)), [[]])
        self.assertEqual(list(workflow_harness_maven_arguments(
            f'      - run: python3 {harness} --maven {WRAPPER};python3 {harness}\n', harness)),
            [[WRAPPER], []])
        literal = f'      - run: |\n          python3 {harness}'
        self.assertEqual(list(workflow_harness_maven_arguments(
            literal + f'\n          --maven {WRAPPER}\n', harness)), [[]])
        self.assertEqual(list(workflow_harness_maven_arguments(
            literal + ' \\' + f'\n          --maven={WRAPPER}\n', harness)), [[WRAPPER]])

    def test_cds_harnesses_start_every_maven_command_from_their_maven_option(self):
        for harness in HARNESS_WORKFLOWS:
            tree = ast.parse((ROOT / harness).read_text(), harness)
            defaults, hardcoded = harness_maven_literals(tree)
            with self.subTest(harness=harness):
                self.assertEqual([ast.literal_eval(default) for default in defaults], ['mvn'])
                self.assertEqual(hardcoded, [],
                                 harness + ' runs a hardcoded Maven instead of its --maven option')

    def test_cds_harnesses_name_the_dependency_plugin_by_its_coordinates(self):
        # No lifecycle phase binds maven-dependency-plugin, so a restored Maven cache can lack it
        # and a harness's classpath call fetches it. The harnesses run that call with -q, which
        # leaves a throttled prefix lookup as QUIET_DEPENDENCY_PREFIX: a 429 there failed the CDS
        # export job at FRESH_OWNED_DATABASE with no retry. By its coordinates the plugin fails
        # with the 429 itself (DEPENDENCY_PLUGIN_RATE_LIMIT), which the wrapper retries.
        for harness in HARNESS_WORKFLOWS:
            tree = ast.parse((ROOT / harness).read_text(), harness)
            prefixed = [node.value for node in ast.walk(tree)
                        if isinstance(node, ast.Constant) and isinstance(node.value, str)
                        and node.value.startswith('dependency:')]
            with self.subTest(harness=harness):
                self.assertEqual(prefixed, [], harness + ' runs the dependency plugin by its prefix')

    def test_wrapper_cannot_retry_a_quiet_prefix_lookup_central_throttled(self):
        # Why the harnesses name the plugin: this is all quiet Maven prints for that 429.
        completed, calls = self.run_wrapper(QUIET_DEPENDENCY_PREFIX, 1)
        self.assertEqual((completed.returncode, len(calls)), (1, 1))

    def test_performance_harness_finishes_maven_and_javac_before_creating_database_credentials(self):
        tree = ast.parse((ROOT / 'scripts/ci/run-cds-performance-ci.py').read_text())
        credential_lines = [node.lineno for node in ast.walk(tree)
                            if isinstance(node, ast.Call) and ast.unparse(node.func) == 'secrets.token_hex']
        self.assertEqual(len(credential_lines), 1)
        for executable in ('args.maven', "'javac'"):
            with self.subTest(executable=executable):
                command_lines = [node.lineno for node in ast.walk(tree)
                                 if isinstance(node, ast.Call) and ast.unparse(node.func) == 'build'
                                 and node.args and isinstance(node.args[0], ast.List) and node.args[0].elts
                                 and ast.unparse(node.args[0].elts[0]) == executable]
                self.assertTrue(command_lines)
                self.assertLess(max(command_lines), credential_lines[0])

    def test_harness_maven_check_rejects_hardcoded_executable_paths(self):
        tree = ast.parse("parser.add_argument('--maven', default='mvn')\n"
                         "build([args.maven, 'package'])\n"
                         "build(['/usr/bin/mvn', 'package'])\n"
                         "build(['tools/mvn', 'package'])\n")
        defaults, hardcoded = harness_maven_literals(tree)
        self.assertEqual([ast.literal_eval(default) for default in defaults], ['mvn'])
        self.assertEqual(hardcoded, ['/usr/bin/mvn', 'tools/mvn'])

    def run_wrapper(self, first_output, first_status, *, first_report=False, stale_report=False,
                    mirror_status=0, tee_status=0):
        """Run the real wrapper over a recording Maven with chosen results for both calls."""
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
    if os.environ['MVN_TEST_WRITE_REPORT'] == '1':
        reports = Path(os.environ['MVN_TEST_REPORTS'])
        reports.mkdir(exist_ok=True)
        (reports / 'TEST-fixture.xml').write_text('<testsuite tests="1" />')
    print(os.environ['MVN_TEST_FIRST_OUTPUT'])
    sys.exit(int(os.environ['MVN_TEST_FIRST_STATUS']))
sys.exit(int(os.environ['MVN_TEST_MIRROR_STATUS']))
''')
            maven.chmod(0o755)
            if tee_status:
                tee = binary / 'tee'
                tee.write_text('#!' + sys.executable + '''
import os, sys
from pathlib import Path
data = sys.stdin.buffer.read()
Path(sys.argv[1]).write_bytes(data)
sys.stdout.buffer.write(data)
sys.exit(int(os.environ['MVN_TEST_TEE_STATUS']))
''')
                tee.chmod(0o755)
            calls = root / 'calls.json'
            reports = root / 'reports'
            if stale_report:
                reports.mkdir()
                old_report = reports / 'TEST-stale.xml'
                old_report.write_text('<testsuite tests="1" />')
                os.utime(old_report, (1, 1))
            environment = dict(os.environ, PATH=str(binary) + os.pathsep + os.environ['PATH'],
                               MVN_TEST_CALLS=str(calls), MVN_TEST_FIRST_OUTPUT=first_output,
                               MVN_TEST_FIRST_STATUS=str(first_status),
                               MVN_TEST_WRITE_REPORT=str(int(first_report)), MVN_TEST_REPORTS=str(reports),
                               MVN_TEST_MIRROR_STATUS=str(mirror_status), MVN_TEST_TEE_STATUS=str(tee_status))
            command = ['bash', str(ROOT / '.github/actions/dev-container/bin/mvn')]
            if first_report or stale_report:
                command.append(f'-Dtest.reportsDirectory={reports}')
            completed = subprocess.run(
                command + ['-B', '-q', 'surefire:test'], env=environment, cwd=root,
                capture_output=True, text=True, timeout=30)
            return completed, json.loads(calls.read_text())

    def test_wrapper_retries_a_quiet_central_rate_limit_once_through_the_mirror(self):
        for message in (CENTRAL_RATE_LIMIT, SUREFIRE_PROVIDER_RATE_LIMIT, BUILD_JOB_RATE_LIMIT, LOCK_PLUGIN_RATE_LIMIT,
                        DEPENDENCY_PLUGIN_RATE_LIMIT):
            with self.subTest(message=message):
                completed, calls = self.run_wrapper(message, 1)
                self.assertEqual(completed.returncode, 0, completed.stdout + completed.stderr)
                self.assertEqual(len(calls), 2)
                for call in calls:
                    self.assertIn('-Daether.connector.http.retryHandler.intervalMax=10000', call)
                    self.assertEqual(call[-3:], ['-B', '-q', 'surefire:test'])
                self.assertNotIn('--settings', calls[0])
                settings = Path(calls[1][calls[1].index('--settings') + 1]).resolve()
                self.assertEqual(settings, SETTINGS)
                # The retry must not reach Central itself, for artifacts or for plugins.
                self.assertEqual(central_urls(settings),
                                 {'repositories': GOOGLE_CENTRAL, 'pluginRepositories': GOOGLE_CENTRAL})

    def test_retry_settings_mirror_every_request_for_central(self):
        # Only a mirror reaches the BOMs that a dependency's own POM imports: Maven fetches
        # them through that POM's central, the super POM's repo.maven.apache.org, whatever a
        # profile says. Mirroring only A_maven.central (the wss4j POM's name for
        # repo1.maven.org), a retry still fetched opentelemetry-bom, which HAPI FHIR's POM
        # imports, from Central itself. A wider pattern (*, external:*) would also send
        # repositories that are not Central's, such as Shibboleth's, to Google.
        namespaces = {'s': 'http://maven.apache.org/SETTINGS/1.0.0'}
        mirrors = [(mirror.findtext('s:url', namespaces=namespaces),
                    {pattern.strip() for pattern in mirror.findtext('s:mirrorOf', '', namespaces).split(',')})
                   for mirror in ElementTree.parse(SETTINGS).getroot().iterfind('s:mirrors/s:mirror', namespaces)]
        self.assertEqual(mirrors, [(GOOGLE_CENTRAL, {'central', 'A_maven.central'})])

    def test_wrapper_never_repeats_a_run_that_failed_for_another_reason(self):
        completed, calls = self.run_wrapper('[ERROR] Tests run: 3, Failures: 1, Errors: 0, Skipped: 0', 1)
        self.assertEqual(completed.returncode, 1)
        self.assertEqual(len(calls), 1)

    def test_wrapper_does_not_retry_after_a_recovered_rate_limit_warning(self):
        warning = CENTRAL_RATE_LIMIT.replace('[ERROR]', '[WARNING]')
        completed, calls = self.run_wrapper(warning + '\n[ERROR] Build failed for another reason', 3)
        self.assertEqual(completed.returncode, 3)
        self.assertEqual(len(calls), 1)

    def test_wrapper_retries_only_a_matching_throttled_plugin_prefix_before_tests(self):
        for diagnostic, error, retry in (
            (WAR_DESCRIPTOR_RATE_LIMIT, MISSING_WAR_PREFIX, True),
            ('', MISSING_WAR_PREFIX, False),
            (WAR_DESCRIPTOR_RATE_LIMIT, MISSING_WAR_PREFIX.replace("'war'", "'typo'"), False),
            (WAR_DESCRIPTOR_RATE_LIMIT.replace('429', '404'), MISSING_WAR_PREFIX, False),
            (WAR_DESCRIPTOR_RATE_LIMIT.replace('repo.maven.apache.org', 'example.org'), MISSING_WAR_PREFIX, False),
            (WAR_DESCRIPTOR_RATE_LIMIT, MISSING_WAR_PREFIX + '\n[INFO] Tests run: 1, Failures: 1', False),
        ):
            with self.subTest(diagnostic=diagnostic, error=error):
                completed, calls = self.run_wrapper(diagnostic + '\n' + error, 1)
                self.assertEqual((completed.returncode, len(calls)), (0, 2) if retry else (1, 1))

    def test_wrapper_keeps_the_original_test_failure_even_with_a_transfer_error(self):
        output = CENTRAL_RATE_LIMIT + '\n[ERROR] Tests run: 3, Failures: 1, Errors: 0, Skipped: 0'
        completed, calls = self.run_wrapper(output, 4)
        self.assertEqual(completed.returncode, 4)
        self.assertEqual(len(calls), 1)

    def test_wrapper_does_not_repeat_quiet_tests_that_already_wrote_a_report(self):
        completed, calls = self.run_wrapper(CENTRAL_RATE_LIMIT, 5, first_report=True)
        self.assertEqual(completed.returncode, 5)
        self.assertEqual(len(calls), 1)

    def test_wrapper_retries_a_colored_transfer_error_with_only_stale_reports(self):
        colored_error = CENTRAL_RATE_LIMIT.replace('[ERROR]', '[\x1b[1;31mERROR\x1b[m]')
        completed, calls = self.run_wrapper(colored_error, 6, stale_report=True)
        self.assertEqual(completed.returncode, 0, completed.stdout + completed.stderr)
        self.assertEqual(len(calls), 2)

    def test_wrapper_preserves_mirror_failure_without_a_third_attempt(self):
        completed, calls = self.run_wrapper(CENTRAL_RATE_LIMIT, 6, mirror_status=7)
        self.assertEqual(completed.returncode, 7)
        self.assertEqual(len(calls), 2)

    def test_wrapper_never_retries_from_a_failed_log_copy(self):
        for maven_status in (0, 6):
            with self.subTest(maven_status=maven_status):
                completed, calls = self.run_wrapper(CENTRAL_RATE_LIMIT, maven_status, tee_status=8)
                self.assertEqual(completed.returncode, 8)
                self.assertEqual(len(calls), 1)


if __name__ == '__main__':
    unittest.main()
