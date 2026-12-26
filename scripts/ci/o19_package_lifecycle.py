# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Exercise a real, pre-copy OSCAR 19 import across the beta10 package upgrade."""
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess

from evidence_errors import EvidenceError
from installed_package_state import query
from lifecycle_baselines import candidate_cli
from modsecurity_packages import install_paths as modsecurity_paths

OSCAR_COMMIT = 'a7900d569d3faf741993e5e1da8c14021bbefede'
STATE = Path('/var/lib/carlos-emr/o19-import')
SCHEMA = Path('/usr/share/carlos-emr/schema/contracts')
BASELINES = Path(__file__).resolve().parents[2] / 'docs/testing/release-2026.08-lifecycle-baselines.json'
CANARY = 'OSCAR19 retained lab label'


def contract_digest(path):
    # The installed importer binds this canonical JSON representation in state.json.
    document = json.loads(path.read_text())
    return hashlib.sha256(json.dumps(document, sort_keys=True).encode()).hexdigest()


def require(condition, message):
    if not condition:
        raise EvidenceError(message)


def source_inputs(directory, province, run):
    # Fetch the same public OSCAR 19 revision documented with the rehearsal fixtures.
    source = directory / 'oscar19'
    run(['git', 'init', '--quiet', str(source)], 'o19-source-init')
    git = ['git', '-C', str(source), '-c', 'http.sslCAInfo=/session-ca.pem']
    run([*git, 'fetch', '--depth=1', '--no-tags', '--filter=blob:none',
         'https://bitbucket.org/oscaremr/oscar.git', OSCAR_COMMIT], 'o19-source-fetch')
    run([*git, 'checkout', OSCAR_COMMIT, '--', 'database/mysql',
         'src/main/webapp/share/javascript/eforms/editControl.js'], 'o19-source-checkout')
    fixtures = directory / 'inputs'
    run(['bash', 'scripts/migration/o19/build-o19-fixture.sh', '--oscar-src', str(source),
         '--province', province, '--out', str(fixtures), '--db', 'o19_fixture',
         '--with-beta10-width-canary'], 'o19-synthetic-source')
    # The general demonstration properties deliberately enable unsupported LDAP.
    # This synthetic clinic uses the local accounts provided by the SQL fixture.
    properties = fixtures / 'oscar.properties'
    properties.write_text(properties.read_text().replace('ldap.enabled=true', 'ldap.enabled=false'))
    standalone = directory / 'o19_preflight.py'
    run(['carlos-ctl', 'o19-preflight', '--write-standalone', str(standalone)], 'o19-source-assessment-tool')
    digests = fixtures / 'o19-digests.json'
    status = run(['python3', str(standalone), '--db', 'o19_fixture', '--province', province,
                  '--mysql-cmd', 'mariadb', '--mysql-arg=-uroot', '--properties', str(properties),
                  '--digests', str(digests), '--json', str(directory / 'assessment.json')], 'o19-assess', check=False)
    require(status in (0, 1) and digests.is_file(), 'Synthetic source failed the standalone assessment')
    # Only these reviewed findings of the synthetic corpus may be acknowledged.
    report = json.loads((directory / 'assessment.json').read_text())
    flags = {f.get('accept') for f in report['findings'] if f['severity'] == 'blocker'}
    require(flags <= {'archived-forms', 'unknown-as-archive', 'dropped-columns', 'charset-repair',
                      'olis-gone', 'carry-credentials', 'appointment-status-codes'},
            'Synthetic source has an unexpected assessment blocker')
    command = ['carlos-ctl', 'import-o19', '--admin-user', 'QualificationAdmin',
               '--dump', str(fixtures / 'o19-fixture.sql.gz'), '--documents', str(fixtures / 'o19-documents.tar.gz'),
               '--properties', str(properties), '--o19-digests', str(digests)]
    for flag in sorted(flags):
        command.extend(['--accept', flag])
    return command


def shipped_migrations(province):
    root = SCHEMA.parent / 'migration'
    versions = set()
    for area in ('common', province):
        paths = list((root / area).glob('V*__*.sql'))
        require(paths, 'Installed package has no ' + area + ' Flyway migrations')
        paths.extend((root / area).glob('V*__*.java'))
        versions.update(path.name[1:].split('__', 1)[0].replace('_', '.') for path in paths)
    return versions


def resumed_migrations_match(previous, applied, old_files, new_files):
    added = new_files - old_files
    ordered = sorted(added, key=lambda version: tuple(map(int, version.split('.'))))
    return old_files < new_files and '1.0.59.65' in added and applied == previous + ordered


def ledger():
    return json.loads((STATE / 'state.json').read_text())


def pre_copy_state(before, findings):
    blockers = [f for f in findings if f['severity'] == 'blocker' and not f.get('accept')]
    require(len(blockers) == 1 and blockers[0]['id'] == 'target-column-width'
            and 'measurementMap.lab_type' in blockers[0]['detail'],
            'Beta10 did not refuse the synthetic lab type at preflight')
    require(before['phases']['stage']['status'] == 'done' and before['phases']['backup']['status'] == 'done'
            and not before['phases']['backup'].get('skipped') and 'etl' not in before['phases'],
            'Beta10 did not retain a staged pre-copy import and its backup')
    progress_path = STATE / 'etl-progress.json'
    if progress_path.exists():
        progress = json.loads(progress_path.read_text())
        require(not progress.get('admin_provider_no') and not progress.get('tables'), 'Beta10 already began copying')


def require_drugref_deferral(returncode, log_path):
    guard = 'carlos-emr-drugref: ERROR: an OSCAR 19 import is in progress and owns the'
    failures = []
    guarded = False
    with log_path.open(encoding='utf-8', errors='replace') as lines:
        for line in lines:
            line = line.rstrip()
            if line == guard:
                guarded = True
            if line.startswith(('dpkg: error', 'E:')):
                failures.append(line)
    require(returncode == 100 and guarded and failures == [
        'dpkg: error processing package carlos-emr-drugref (--configure):',
        'E: Sub-process /usr/bin/dpkg returned an error code (1)'],
        'APT did not stop solely at the DrugRef import ownership guard')


def require_candidate_packages(version, drugref_state):
    cli_version = candidate_cli(json.loads(BASELINES.read_text()))['version']
    expected = {'carlos-ctl': (cli_version, 'installed'), 'carlos-emr': (version, 'installed'),
                'carlos-emr-drugref': (version, drugref_state)}
    rows = subprocess.check_output(['dpkg-query', '-W', '-f=${Package}\t${Version}\t${Status}\n',
                                    *expected], text=True, timeout=20).splitlines()
    require(set(rows) == {f'{pkg}\t{v}\tinstall ok {state}' for pkg, (v, state) in expected.items()},
            'Installed candidate versions or package configuration states differ')


def fixture_resume_flags(command, findings, document_details):
    accepted = {value for option, value in zip(command, command[1:]) if option == '--accept'}
    blockers = [row for row in findings if row['severity'] == 'blocker']
    pending = sorted(row.get('accept') or '' for row in blockers if row.get('accept') not in accepted)
    expected = {'missing-source-documents', 'unknown-as-archive'} - accepted
    require(pending == sorted(expected) and 'missing-source-documents' in expected,
            'Resume encountered an unexpected synthetic preflight finding')
    vendor = [row for row in blockers if row['id'] == 'B2-unknown-columns']
    require(len(vendor) == 1 and vendor[0].get('accept') == 'unknown-as-archive'
            and vendor[0].get('data') == {'lst_discharge_reason': ['id'], 'pharmacyInfo': ['ID']},
            'Synthetic vendor columns differ from the reviewed OSCAR 19 fixture')
    require(any(row['id'] == row.get('accept') == 'missing-source-documents' for row in blockers)
            and re.fullmatch(r"document ([1-9][0-9]*): 'demo_missing_scan\.pdf' absent from the OSCAR 19 backup; "
                             r"notice o19-source-unavailable-\1\.pdf", document_details.strip()) is not None,
            'Source attachment finding differs from the one deliberately omitted by the fixture')
    return [argument for flag in pending for argument in ('--accept', flag)]


def qualify(context, directory, run, assertions, log_directory):
    province = context['profile'].lower()
    require(context['baseline']['tag'] == '2026.08.0-beta10', 'OSCAR 19 recovery requires published beta10')
    old = contract_digest(SCHEMA / (province + '.json'))
    old_migrations = shipped_migrations(province)
    command = source_inputs(directory, province, run)
    run(['carlos-ctl', 'stop'], 'o19-stop-beta10')
    require(run(command, 'o19-beta10-import', check=False) != 0, 'Beta10 unexpectedly copied the oversized lab type')
    before = ledger()
    staging = "SELECT lab_type FROM o19_import.measurementMap WHERE ident_code='QUAL6954'"
    live = staging.replace('o19_import.', 'carlos.')
    history = 'SELECT version FROM carlos.flyway_schema_history WHERE success=1 ORDER BY installed_rank'
    previous_versions = query(history)
    pre_copy_state(before, json.loads((STATE / 'preflight.json').read_text())['findings'])
    require(before['inputs']['target_contract_sha256'] == old and query(staging) == [CANARY] and not query(live),
            'Beta10 ledger or data differs from the expected untouched target')
    assertions['pre-copy-refusal'] = True

    target = context['target']
    version = subprocess.check_output(['dpkg-deb', '-f', target['emr']['path'], 'Version'],
                                      text=True, timeout=20).strip()
    status = run(['apt-get', 'install', '-y', '--no-remove', *[target[n]['path'] for n in ('ctl', 'emr', 'drugref')],
                  *modsecurity_paths(target)],
                 'o19-package-upgrade', environment={**os.environ, 'DEBIAN_FRONTEND': 'noninteractive', 'LC_ALL': 'C'},
                 check=False)
    require_drugref_deferral(status, log_directory / 'o19-package-upgrade.log')
    require_candidate_packages(version, 'half-configured')
    new = contract_digest(SCHEMA / (province + '.json'))
    require(new != old and ledger() == before and query(history) == previous_versions
            and query(staging) == [CANARY] and not query(live)
            and subprocess.check_output(['systemctl', 'show', 'carlos-emr.service', '-p', 'ActiveState',
                                         '--value'], text=True).strip() == 'inactive',
            'Package upgrade failed to retain the old schema, stopped service and pre-copy ledger')
    assertions['deferred-package-upgrade'] = True

    # The first resumed preflight can now inspect the documents and vendor columns.
    # Inspect the exact synthetic findings before acknowledging either of them.
    require(run([*command, '--resume'], 'o19-resume-preflight', timeout=3600, check=False) == 1,
            'Candidate did not stop for the synthetic source acknowledgements')
    flags = fixture_resume_flags(command, json.loads((STATE / 'preflight.json').read_text())['findings'],
                                 (STATE / 'preflight-documents-details.txt').read_text())
    require('etl' not in ledger()['phases'] and query(staging) == [CANARY] and not query(live),
            'Resumed preflight wrote target rows before the fixture acknowledgements')
    run([*command, '--resume', *flags], 'o19-resume', timeout=3600)
    after = ledger()
    recoveries = after.get('package_recoveries', [])
    require(len(recoveries) == 1 and recoveries[0]['previous']['target_contract_sha256'] == old
            and recoveries[0]['current']['target_contract_sha256'] == after['inputs']['target_contract_sha256'] == new
            and after['phases']['stage'] == before['phases']['stage'] and after['phases']['verify']['status'] == 'done'
            and resumed_migrations_match(previous_versions, query(history), old_migrations, shipped_migrations(province))
            and query(live) == [CANARY] and query(staging) == [CANARY]
            and 'additional recovery backup taken' in (STATE / 'report.txt').read_text(),
            'Resume failed to prove backup, migration, ledger continuity and exactly one verified imported row')
    assertions['resumed-import-verified'] = True
    run(['dpkg', '--configure', 'carlos-emr-drugref'], 'o19-configure-drugref',
        environment={**os.environ, 'DEBIAN_FRONTEND': 'noninteractive'})
    require_candidate_packages(version, 'installed')
    require(not subprocess.check_output(['dpkg', '--audit'], text=True, timeout=30).strip(),
            'Package configuration is still incomplete after the import')
    assertions['drugref-configured-after-resume'] = True
    run(['carlos-ctl', 'start'], 'o19-start-beta11', timeout=420)
    return {'previousContract': old, 'currentContract': new, 'sourceRevision': OSCAR_COMMIT}
