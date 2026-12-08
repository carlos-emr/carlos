# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later
"""Exercise a real, pre-copy OSCAR 19 import across the beta10 package upgrade."""
import hashlib
import json
import os
from pathlib import Path
import subprocess

from evidence_errors import EvidenceError
from installed_package_state import query

OSCAR_COMMIT = 'a7900d569d3faf741993e5e1da8c14021bbefede'
STATE = Path('/var/lib/carlos-emr/o19-import')
SCHEMA = Path('/usr/share/carlos-emr/schema/contracts')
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


def qualify(context, directory, run, assertions):
    province = context['profile'].lower()
    require(context['baseline']['tag'] == '2026.08.0-beta10', 'OSCAR 19 recovery requires published beta10')
    old = contract_digest(SCHEMA / (province + '.json'))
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
    run(['apt-get', 'install', '-y', '--no-remove', *[target[n]['path'] for n in ('ctl', 'emr', 'drugref')]],
        'o19-package-upgrade', environment={**os.environ, 'DEBIAN_FRONTEND': 'noninteractive'})
    version = subprocess.check_output(['dpkg-query', '-W', '-f=${Version}', 'carlos-ctl'], text=True)
    new = contract_digest(SCHEMA / (province + '.json'))
    require(version == '1.3.9' and new != old and ledger() == before and query(history) == previous_versions
            and query(staging) == [CANARY] and not query(live)
            and subprocess.check_output(['systemctl', 'show', 'carlos-emr.service', '-p', 'ActiveState',
                                         '--value'], text=True).strip() == 'inactive',
            'Package upgrade failed to retain the old schema, stopped service and pre-copy ledger')
    assertions['deferred-package-upgrade'] = True

    run([*command, '--resume'], 'o19-resume', timeout=3600)
    after = ledger()
    recoveries = after.get('package_recoveries', [])
    require(len(recoveries) == 1 and recoveries[0]['previous']['target_contract_sha256'] == old
            and recoveries[0]['current']['target_contract_sha256'] == after['inputs']['target_contract_sha256'] == new
            and after['phases']['stage'] == before['phases']['stage'] and after['phases']['verify']['status'] == 'done'
            and query(history)[-1:] == ['1.0.59.65'] and query(live) == [CANARY] and query(staging) == [CANARY]
            and 'additional recovery backup taken' in (STATE / 'report.txt').read_text(),
            'Resume failed to prove backup, migration, ledger continuity and exactly one verified imported row')
    assertions['resumed-import-verified'] = True
    run(['carlos-ctl', 'start'], 'o19-start-beta11', timeout=420)
    return {'previousContract': old, 'currentContract': new, 'sourceRevision': OSCAR_COMMIT}
