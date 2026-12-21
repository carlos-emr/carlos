# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Curated distinct main and historical package baselines for release 2026.08."""
import re
from pathlib import Path
from evidence_errors import EvidenceError

BASELINE_TAGS = {'main': '2026.08.0-beta6', 'historical': '2026.08.0-beta5',
                 'previous': '2026.08.0-beta8', 'beta10': '2026.08.0-beta10'}
CANDIDATE_CLI_FLOOR = '1.5.5'
PACKAGE_PREFIXES = ('carlos-emr_', 'carlos-emr-drugref_', 'carlos-ctl_')


def matches(pattern, value):
    return isinstance(value, str) and re.fullmatch(pattern, value) is not None


def candidate_cli(document, pin=Path(__file__).resolve().parents[2] / 'debian/carlos-ctl.pin'):
    """Keep the shipped CLI independent of unchanged published predecessors."""
    text = pin.read_text()
    tags = re.findall(r'^tag=(.+)$', text, re.M)
    fallbacks = re.findall(r'^fallback=(.+)$', text, re.M)
    row = document.get('candidateCli') if isinstance(document, dict) else None
    common = {'tag', 'version', 'name', 'bytes', 'sha256'}
    source = isinstance(row, dict) and row.get('mode') == 'source-built'
    keys = common | ({'mode', 'sourceRepository', 'sourceCommit'} if source else {'url'})
    if (len(tags) != 1 or not matches(r'[0-9][0-9A-Za-z.+\-]*', tags[0])
            or not isinstance(row, dict)
            or set(row) != keys):
        raise EvidenceError('Candidate CLI requires its separate reviewed immutable package pin')
    tag = tags[0]
    name = 'carlos-ctl_' + tag.replace('-', '.') + '_all.deb'
    if (row['tag'] != tag or row['version'] != tag.replace('-', '~') or row['name'] != name
            or not matches(r'[0-9a-f]{64}', row['sha256'])
            or type(row['bytes']) is not int or row['bytes'] <= 0):
        raise EvidenceError('Candidate CLI differs from its shipped version or exact package identity')
    if source:
        if (len(fallbacks) != 1 or not matches(r'[0-9a-f]{40}', fallbacks[0])
                or row['sourceCommit'] != fallbacks[0]
                or row['sourceRepository'] != 'https://github.com/carlos-emr/carlos-ctl'):
            raise EvidenceError('Source-built candidate CLI differs from its exact companion source pin')
    elif row['url'] != 'https://github.com/carlos-emr/carlos-ctl/releases/download/' + tag + '/' + name:
        raise EvidenceError('Published candidate CLI differs from its exact release URL')
    return row


def required_baselines(document):
    if not isinstance(document, dict):
        raise EvidenceError('Lifecycle baseline document must be an object')
    candidate_cli(document)
    additional = document.get('additionalSupportedBaselines')
    if not isinstance(additional, list):
        raise EvidenceError('Distinct historical lifecycle baseline is required')
    rows = [document, *additional]
    if any(not isinstance(row, dict) or not isinstance(row.get('tag'), str)
           or not isinstance(row.get('sourceCommit'), str) or not isinstance(row.get('baselineRoles'), list)
           for row in rows):
        raise EvidenceError('Lifecycle baseline identity and roles are incomplete')
    by_tag = {row['tag']: row for row in rows}
    if (len(rows) != len(BASELINE_TAGS) or set(by_tag) != set(BASELINE_TAGS.values())
            or len({row['sourceCommit'] for row in rows}) != len(rows)
            or document['tag'] != BASELINE_TAGS['main'] or 'currentMain' not in document['baselineRoles']
            or 'supported-prior-release' not in by_tag[BASELINE_TAGS['historical']]['baselineRoles']
            or 'previous-release' not in by_tag[BASELINE_TAGS['previous']]['baselineRoles']
            or 'direct-predecessor' not in by_tag[BASELINE_TAGS['beta10']]['baselineRoles']):
        raise EvidenceError('Lifecycle requires independent current main, historical, beta8 and beta10 release pins')
    contracts = by_tag[BASELINE_TAGS['beta10']].get('o19ContractSha256')
    if (not isinstance(contracts, dict) or set(contracts) != {'ON', 'BC'}
            or any(not matches(r'[0-9a-f]{64}', value) for value in contracts.values())
            or contracts['ON'] == contracts['BC']):
        raise EvidenceError('Direct predecessor requires the published OSCAR 19 contracts for both provinces')
    for row in rows:
        if (not matches(r'[0-9a-f]{40}', row.get('sourceCommit'))
                or not matches(r'[0-9a-f]{40}', row.get('tagObject'))
                or row.get('provinces') not in (['ON', 'BC'], ['BC', 'ON'])
                or not matches(r'[0-9][0-9A-Za-z.+:~\-]*', row.get('cliVersion'))):
            raise EvidenceError('Lifecycle baseline provenance, provinces or actual CLI version is incomplete')
        assets = row.get('assets', [])
        if (not isinstance(assets, list) or any(not isinstance(asset, dict)
                or not isinstance(asset.get('name'), str) for asset in assets)
                or len({asset.get('name') for asset in assets}) != len(assets)):
            raise EvidenceError('Lifecycle package asset inventory is ambiguous')
        for prefix in PACKAGE_PREFIXES:
            if sum(asset.get('name', '').startswith(prefix) and asset['name'].endswith('.deb') for asset in assets) != 1:
                raise EvidenceError('Lifecycle baseline lacks a required pinned package')
        for asset in assets:
            name = asset.get('name', '')
            expected = 'https://github.com/carlos-emr/carlos/releases/download/' + row['tag'] + '/' + name
            if (not matches(r'[A-Za-z0-9.+~_-]+', name)
                    or not matches(r'[0-9a-f]{64}', asset.get('sha256'))
                    or type(asset.get('bytes')) is not int or asset['bytes'] <= 0
                    or asset.get('url') != expected):
                raise EvidenceError('Lifecycle asset lacks its exact published identity')
    return [by_tag[tag] for tag in BASELINE_TAGS.values()]


def select_baseline(document, tag=None):
    rows = required_baselines(document)
    tag = tag or document['tag']
    selected = [row for row in rows if row['tag'] == tag]
    if len(selected) != 1:
        raise EvidenceError('Requested lifecycle baseline is not in the reviewed pins')
    return selected[0]
