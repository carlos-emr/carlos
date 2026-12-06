# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later
"""Retain only source, package, browser and fixed upgrade assertion outcomes."""
import hashlib
import json
import os
import re
import subprocess
import sys
from pathlib import Path
from xml.etree import ElementTree as ET

SOURCE = 'df214105a353b61be7c4ffb9ecc755facc75c6ad'
TAG = '2026.08.0-beta10'
TARGET = '2026.09.0~snapshot32'
ZIP_ID = 15997185601
OLD = {
    'carlos-emr_2026.08.0.beta10_amd64.deb': 'a03b832ce89b9adfe8b07e968f9f4dcfab5bb4aff765c52a3e09684bfad05a5d',
    'carlos-emr-drugref_2026.08.0.beta10_all.deb': '4fd8d6fb2782d3864f0f8bc15667d2d4d1b1e688148b8f7286aae4020840f0e6',
    'carlos-ctl_1.3.7_all.deb': '1c5b5d8b0a0a8f13a99bdfc89c4b7f10107a2f0ebcb3218f1fd4941a04be9129',
}
CLI = 'carlos-ctl_1.3.7_all.deb'
NEW_NAMES = {CLI, f'carlos-emr_{TARGET}_amd64.deb', f'carlos-emr-drugref_{TARGET}_all.deb'}
CORE = {'retired-view-aliases', 'el-jstl-pages', 'legacy-calculator-bookmarks'}

def hashes(directory):
    result = {}
    for path in directory.glob('*.deb'):
        if path.is_symlink() or not path.is_file():
            raise ValueError('Unexpected package input')
        with path.open('rb') as stream:
            result[path.name] = hashlib.file_digest(stream, 'sha256').hexdigest()
    return result

def checked_target():
    candidate = hashes(Path(os.environ['DEBS_DIR']))
    if set(candidate) != NEW_NAMES or candidate[CLI] != OLD[CLI]:
        raise ValueError('Unexpected candidate packages')
    return candidate

def snapshot_versions(path):
    keys = {'pkg.carlos-emr', 'pkg.drugref', 'pkg.carlos-ctl'}
    if not path.is_file():
        return {}
    seen = {}
    for line in path.read_text(errors='replace').splitlines():
        name, _, value = line.partition('=')
        if name in keys:
            if name in seen or not re.fullmatch(r'[0-9][A-Za-z0-9.+~:-]{0,49}', value):
                return {}
            seen[name] = value
    return seen

def package_versions(directory, pins):
    names = {'carlos-emr': 'pkg.carlos-emr', 'carlos-emr-drugref': 'pkg.drugref', 'carlos-ctl': 'pkg.carlos-ctl'}
    result = {}
    for filename in pins:
        package = filename.split('_')[0]
        path = directory / filename
        actual = subprocess.check_output(['dpkg-deb', '-f', str(path), 'Package'], text=True).strip()
        version = subprocess.check_output(['dpkg-deb', '-f', str(path), 'Version'], text=True).strip()
        if actual != package or not re.fullmatch(r'[0-9][A-Za-z0-9.+~:-]{0,49}', version):
            raise ValueError('Invalid control record in a verified package')
        result[names[package]] = version
    return result

def preflight():
    root = Path(os.environ['RUNNER_TEMP'])
    gh = lambda path: json.loads(subprocess.check_output(['gh', 'api', 'repos/carlos-emr/carlos/' + path]))
    release = gh('releases/tags/' + TAG)
    pins = {a['name']: a['digest'] for a in release['assets'] if a['name'].endswith('.deb')}
    if release['tag_name'] != TAG or release['draft'] or pins != {n: 'sha256:' + v for n, v in OLD.items()}:
        raise ValueError('Published beta10 package identity changed')
    artifact = gh('actions/artifacts/' + str(ZIP_ID))
    if (artifact['name'] != 'pr-debs' or artifact['expired']
            or artifact['digest'] != 'sha256:655b1e3ae4be583a6ec83feb38eed80b49f8008997a7f7476d29d8439c20c7ee'
            or artifact['workflow_run']['id'] != 47670134914 or artifact['workflow_run']['head_sha'] != SOURCE):
        raise ValueError('Unexpected release package archive')
    if subprocess.check_output(['git', 'rev-parse', 'HEAD'], text=True).strip() != SOURCE:
        raise ValueError('Unexpected application checkout')
    candidate = checked_target()
    (root / 'verified-candidate-hashes.json').write_text(json.dumps(candidate))

def browser_evidence(directory, province):
    manifest = json.loads(Path('scripts/playwright-suite.json').read_text())['checks']
    smoke = {r['name'] for r in manifest if 'smoke' in r['tiers'] and not r.get('manual')
             and not r.get('profile') and {'all', province}.intersection(p.lower() for p in r['provinces'])}
    outcomes = []
    for report in sorted(directory.glob('suite-*.xml')):
        xml = report.read_bytes()
        if len(xml) > 3 * 1024 * 1024 or b'<!DOCTYPE' in xml or b'<!ENTITY' in xml:
            raise ValueError('Invalid browser report')
        cases = {}
        for case in ET.fromstring(xml).iter('testcase'):
            name = case.get('name')
            if name not in smoke | CORE or name in cases or case.get('classname') != 'playwright-suite':
                raise ValueError('Unknown or duplicated browser case')
            cases[name] = all(case.find(tag) is None for tag in ('error', 'failure', 'skipped'))
        outcomes.append({'cases': cases, 'junitSha256': hashlib.sha256(xml).hexdigest()})
    complete = (len(outcomes) == 2 and all(all(v['cases'].values()) for v in outcomes)
                and {frozenset(v['cases']) for v in outcomes} == {frozenset(smoke), frozenset(CORE)})
    return outcomes, complete

def collect(code):
    root = Path(os.environ['RUNNER_TEMP'])
    directory = Path(os.environ['LOG_DIR'])
    province = os.environ['CARLOS_PROVINCE']
    if province not in ('on', 'bc') or not 0 <= code <= 255:
        raise ValueError('Unexpected diagnostic context')
    data = {'source': SOURCE, 'artifactId': ZIP_ID, 'from': TAG, 'province': province, 'upgradeExit': code}
    dest = root / 'published-beta10-upgrade.json'
    dest.write_text(json.dumps(data))
    data['candidate'] = json.loads((root / 'verified-candidate-hashes.json').read_text())
    data['previous'] = hashes(directory / ('from-' + TAG))
    log = directory / 'upgrade-canaries.log'
    lines = log.read_text(errors='replace').splitlines() if log.is_file() else []
    counts = [m.groups() for line in lines if (m := re.fullmatch(r'== (\d+) passed, (\d+) failed ==', line.strip()))]
    data['contractCounts'] = [[int(ok), int(bad)] for ok, bad in counts]
    data['failedChecks'] = sum(line.startswith('FAIL ') for line in lines)
    data['nativeHealthFailure'] = any(line.strip() == 'FAIL carlos-ctl health check failed' for line in lines)
    apt_log = directory / 'upgrade.log'
    statuses = re.findall(r'^UPGRADE_RC=(\d+)$', apt_log.read_text(errors='replace'), re.M) if apt_log.is_file() else []
    data['packageTransactionSucceeded'] = statuses == ['0']
    data['versionsBefore'] = snapshot_versions(directory / 'upgrade-before.txt')
    data['versionsAfter'] = snapshot_versions(directory / 'upgrade-after.txt')
    data['publishedVersionsBefore'] = (data['previous'] == OLD and
        data['versionsBefore'] == package_versions(directory / ('from-' + TAG), OLD))
    data['candidateVersionsAfter'] = (data['candidate'] == checked_target() and
        data['versionsAfter'] == package_versions(Path(os.environ['DEBS_DIR']), data['candidate']))
    container = os.environ['CONTAINER']
    def inside(*command, timeout=45):
        return subprocess.run(['docker', 'exec', container, *command], capture_output=True, text=True, timeout=timeout)
    data['ubuntu2604Systemd'] = inside('sh', '-c', '. /etc/os-release && test "$ID/$VERSION_ID" = ubuntu/26.04 && test "$(cat /proc/1/comm)" = systemd && test -f /run/systemd/container').returncode == 0
    installed = inside('dpkg-query', '-W', '-f=${Package} ${db:Status-Status} ${Version}\\n', 'carlos-emr', 'carlos-emr-drugref', 'carlos-ctl')
    expected = {f'carlos-emr installed {TARGET}', f'carlos-emr-drugref installed {TARGET}', 'carlos-ctl installed 1.3.7'}
    data['targetVersionsInstalled'] = installed.returncode == 0 and set(installed.stdout.splitlines()) == expected
    props = 'usr/share/carlos-emr/webapp/carlos/WEB-INF/classes/carlos-build.properties'
    data['deployedBuildStampMatchesPackage'] = inside('cmp', '-s', '/root/upgrade-target/identity/' + props, '/' + props).returncode == 0
    if data['targetVersionsInstalled']:
        health = inside('carlos-ctl', 'check', timeout=180)
        data['independentHealthExit'] = health.returncode
        data['requiredRendererProfileMissing'] = 'AppArmor profile carlos-emr-chromium is NOT loaded' in health.stdout + health.stderr
    outcomes, complete = browser_evidence(directory, province)
    data['browserReports'] = outcomes
    data['completeBrowserSelection'] = complete
    data['ready'] = (code == 0 and data['previous'] == OLD and data['candidate'] == checked_target()
                     and data['ubuntu2604Systemd'] and data['targetVersionsInstalled']
                     and data['publishedVersionsBefore'] and data['candidateVersionsAfter']
                     and data.get('independentHealthExit') == 0
                     and data['deployedBuildStampMatchesPackage'] and data['packageTransactionSucceeded']
                     and len(counts) == 1 and int(counts[0][0]) > 0 and int(counts[0][1]) == 0
                     and data['failedChecks'] == 0 and complete)
    dest.write_text(json.dumps(data, indent=2) + '\n')
    print('Published beta10 upgrade', province, 'exit', code, 'complete', data['ready'])
    return 0 if data['ready'] else 1

if __name__ == '__main__':
    if sys.argv[1:] == ['preflight']:
        preflight()
    else:
        raise SystemExit(collect(int(sys.argv[1])))
