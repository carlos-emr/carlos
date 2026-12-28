#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Run the native form database tests against a new Ontario or BC database.

The ordinary Java run has no database and skips these tests. The release plan names every skipped case under
`java-all` -> `routedSkips`. A test that also runs in memory is not skipped there, so its cases on the database stand
beside them under `databaseCases`, with the same layout. These two lists are the only place that names the tests: this
program takes the classes to run from them, and requires that each case passed. A class or a count is never repeated here,
in the workflow or elsewhere in the plan. test_native_form_databases.py compares the lists with the test sources.
"""
import argparse
import json
import os
from pathlib import Path
import re
import secrets
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
PLAN = ROOT / 'docs/testing/release-2026.08-verification.json'
CHECKS = {'on': 'java-native-form-store-on', 'bc': 'java-native-form-store-bc'}
SERVER = re.compile(r'jdbc:mariadb://([A-Za-z0-9.-]+):([0-9]{1,5})/')
# The tests find the database in one of these system properties.
PROPERTIES = ('native.forms.store.test.url', 'native.forms.operation.test.url')
RUNNER = 'io.github.carlos_emr.carlos.deb.FlywayRunner'


class Refused(Exception):
    """A reason that contains no credentials and no test data."""


def cases(route, passing=True):
    """The (container, name) pairs that a list names, or of the cases that must pass in place of them."""
    for case in route['cases']:
        case = {'name': case} if isinstance(case, str) else case
        for target in case.get('destinations', [case]) if passing else [case]:
            yield target.get('container', ''), target['name']


def selection(plan, province):
    """The check of the province, and by class the cases that must pass in it."""
    checks = {check['id']: check for check in plan['checks']}
    check = checks[CHECKS[province]]
    selected = {}
    for part in ('routedSkips', 'databaseCases'):
        for name, route in checks['java-all'].get(part, {}).items():
            if route['check'] in CHECKS.values():
                inapplicable = check.get('routedSkips', {}).get(name, {'cases': []})
                wanted = set(cases(route)) - set(cases(inapplicable, passing=False))
                if not route['cases']:
                    raise Refused('The release plan names a class without a case: ' + name)
                selected.setdefault(name, set()).update(wanted)
    if not selected:
        raise Refused('The release plan names no native form database test')
    return check, selected


def verify(plan, province, reports):
    """Refuse a failed, skipped or missing case. Return the number of cases that passed."""
    # The build container has no XML parser that is safe for reports, so only this part needs one.
    from release_verification import junit_results
    check, selected = selection(plan, province)
    found = []
    summary = junit_results(reports, check, cases_out=found)
    passed = {(case.classname, case.container, case.name) for case in found if case.outcome == 'pass'}
    missing = sorted({(name, *case) for name, wanted in selected.items() for case in wanted} - passed)
    if missing:
        raise Refused(f'{len(missing)} required cases did not pass, for example {missing[0][0]}: {missing[0][2]}')
    if not summary['ready']:
        raise Refused(f"{summary['failed']} failed cases, or skipped cases without a route in the release plan")
    return len(passed)


def run(plan, province, output, compiled):
    """Create the schema with the packaged migrations, run the classes on it and drop it."""
    classes = sorted(name.rsplit('.', 1)[-1] for name in selection(plan, province)[1])
    server = SERVER.fullmatch(os.environ.get('CARLOS_TEST_MARIADB_URL', ''))
    if not server:
        raise Refused('CARLOS_TEST_MARIADB_URL must be jdbc:mariadb://host:port/ of a disposable server')
    user = os.environ.get('CARLOS_TEST_MARIADB_USER', 'root')
    password = os.environ.get('CARLOS_TEST_MARIADB_PASSWORD', '')
    if not re.fullmatch(r'[A-Za-z0-9_-]+', user) or not re.fullmatch(r'[A-Za-z0-9_.-]*', password):
        raise Refused('The user and the password of the test server may contain only letters, digits, "_", "-" and "."')
    database = f'carlos_test_native_forms_{province}_{secrets.token_hex(6)}'
    url = server.group(0) + database
    output = output.resolve()
    output.mkdir(parents=True, exist_ok=True)

    def sql(statement):
        subprocess.run(['mariadb', '--host=' + server.group(1), '--port=' + server.group(2), '--protocol=tcp', '--user=' + user,
                        '--execute=' + statement], check=True, env={**os.environ, 'MYSQL_PWD': password})

    with tempfile.TemporaryDirectory() as work:
        runner = Path(work, 'runner')
        subprocess.run([sys.executable, ROOT / 'scripts/ci/prepare-flyway-runner.py', runner], check=True)
        # The character set of an installation. The migrations do not fit the default of a new server.
        sql(f'CREATE DATABASE {database} CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci')
        try:
            subprocess.run(['java', '-cp', f'{runner}/classes:{runner}/lib/*', RUNNER, 'migrate',
                            f'classpath:db/migration/common,classpath:db/migration/{province}'], check=True,
                           env={**os.environ, 'FLYWAY_URL': url, 'FLYWAY_USER': user, 'FLYWAY_PASSWORD': password})
            account = f'{url}?user={user}' + (f'&password={password}' if password else '')
            return subprocess.run([
                'mvn', '-B', '-ntp',
                *(['jacoco:prepare-agent', 'surefire:test'] if compiled else ['test']), 'jacoco:report',
                '-Dtest=' + ','.join(classes), '-Dtest.forkCount=1',
                *(f'-D{name}={account}' for name in PROPERTIES),
                f'-Dtest.reportsDirectory={output}/reports', f'-Djacoco.destFile={output}/jacoco.exec',
                f'-Djacoco.dataFile={output}/jacoco.exec', f'-Dtest.coverageDirectory={output}/coverage',
            ], cwd=ROOT, check=False).returncode
        finally:
            sql('DROP DATABASE IF EXISTS ' + database)


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('operation', choices=('run', 'verify'))
    parser.add_argument('province', choices=sorted(CHECKS))
    parser.add_argument('output', type=Path, help='directory of the lane, with reports/ and coverage/')
    parser.add_argument('--compiled', action='store_true', help='test the classes that an earlier step compiled')
    parser.add_argument('--verify-later', action='store_true',
                        help='for a container without defusedxml: the caller runs "verify" itself')
    args = parser.parse_args(argv)
    try:
        plan = json.loads(PLAN.read_text())
        if args.operation == 'run':
            status = run(plan, args.province, args.output, args.compiled)
            if status or args.verify_later:
                return status
        print(f"{CHECKS[args.province]}: {verify(plan, args.province, args.output / 'reports')} cases passed")
        return 0
    except Exception as failure:
        # The command line of a failed process can contain the credentials of the test server.
        reason = str(failure) if isinstance(failure, Refused) or type(failure).__name__ == 'EvidenceError' else type(failure).__name__
        print('Native form database tests refused: ' + reason, file=sys.stderr)
        return 1


if __name__ == '__main__':
    raise SystemExit(main())
