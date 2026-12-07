#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-2.0-or-later
"""Verify export coverage rulings and their exact canonical physical-schema binding.

New tables require an explicit ruling. This tool never guesses patient ownership,
classifies a populated source as operational, or qualifies a clinical engine.

DOCUMENT tables are exported as CARLOS data-summary Reports: each must be captured with the
Reports category, keeps a reviewed patient scope and is read through the pinned physical
contract, so it has no separate source-schema descriptor. The only other category that may
capture one is LaboratoryResults: the legacy-format laboratory report tables, whose reports a
job without Reports still writes in Reports (owner decision 2026-11-14). LISTED tables belong to removed
features: populated patient rows are listed in the encrypted ReadMe and never exported. Both
dispositions require a written ruling note.
"""
import argparse
import hashlib
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
DISPOSITIONS = {'MAPPED_SOURCE', 'REFERENCE', 'OPERATIONAL', 'ACCESS_CONTROL', 'REQUIRE_EMPTY',
                'DOCUMENT', 'LISTED'}
OWNED = {'REQUIRE_EMPTY', 'ACCESS_CONTROL', 'DOCUMENT', 'LISTED'}
CATALOGUE = ROOT / 'src/main/resources/cds-export/source-catalogue.json'
SCOPE = ROOT / 'src/main/resources/cds-export/source-schema/clinical_source_catalogue.json'


def require(condition, message):
    """A refusal that python -O or PYTHONOPTIMIZE cannot strip, unlike assert."""
    if not condition:
        raise SystemExit('CDS export source catalogue: ' + str(message))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--refresh-contract-hashes', action='store_true',
                        help='refresh exact physical hashes after explicit table rulings have been reviewed')
    args = parser.parse_args()
    catalogue = json.loads(CATALOGUE.read_text())
    require(catalogue['format'] == 1, 'source catalogue verification failed')
    actual = set()
    contracts = {}
    for province in ('on', 'bc'):
        path = ROOT / 'database/mysql/schema-contract' / (province + '.json')
        contract = json.loads(path.read_text())
        contracts[province] = contract
        require(contract['format'] == 2 and contract['province'] == province, 'source catalogue verification failed')
        actual.update(row[0] for row in contract['schema']['tables'])
        digest = hashlib.sha256(path.read_bytes()).hexdigest()
        if args.refresh_contract_hashes:
            catalogue['profiles'][province]['physicalContractSha256'] = digest
        else:
            require(catalogue['profiles'][province]['physicalContractSha256'] == digest, province + ' contract drift')
    require(actual == set(catalogue['tables']), 'Every physical table requires its own explicit ruling')
    require(set(catalogue['tables'].values()) <= DISPOSITIONS, 'source catalogue verification failed')
    # A clinical remainder makes a row of an otherwise non-clinical table clinical: on an
    # ACCESS_CONTROL table it holds the patient, on a DOCUMENT table only such rows are records.
    for field, allowed in [('patientScopes', OWNED),
                           ('clinicalRemainders', {'ACCESS_CONTROL', 'DOCUMENT'})]:
        mapping = catalogue[field]
        require(isinstance(mapping, dict), 'source catalogue verification failed')
        for table, names in mapping.items():
            require(catalogue['tables'][table] in allowed, 'source catalogue verification failed')
            require(isinstance(names, list) and 1 <= len(names) <= 4 and len(set(names)) == len(names), 'source catalogue verification failed')
            for province in ('on', 'bc'):
                contract = contracts[province]
                if table not in {row[0] for row in contract['schema']['tables']}:
                    continue
                columns = {row[1]: row[2] for row in contract['schema']['columns'] if row[0] == table}
                require(set(names) <= set(columns), table + ' scope column drift')
                if field == 'patientScopes':
                    require(all(columns[name].startswith(('tinyint(', 'smallint(', 'mediumint(', 'int(', 'bigint(', 'varchar('))
                               for name in names), table + ' owner type drift')
    local = catalogue.get('localOperationalTables', {})
    require(isinstance(local, dict) and len(local) <= 32, 'source catalogue verification failed')
    for table, rationale in local.items():
        # Package-created tables outside the Flyway contract; a contract table keeps its ruling.
        require(re.fullmatch(r'[A-Za-z_][A-Za-z0-9_]{0,63}', table) and table not in actual, table)
        require(isinstance(rationale, str) and rationale.strip() and len(rationale) <= 512, table)
    for table, disposition in catalogue['tables'].items():
        if disposition == 'ACCESS_CONTROL':
            require(table in catalogue['patientScopes'] and table in catalogue['clinicalRemainders'], 'source catalogue verification failed')
    notes = catalogue.get('rulingNotes', {})
    reports = set(catalogue['requiredScopes'].get('Reports', []))
    laboratory_results = set(catalogue['requiredScopes'].get('LaboratoryResults', []))
    for table, disposition in catalogue['tables'].items():
        if disposition in ('DOCUMENT', 'LISTED'):
            note = notes.get(table)
            require(isinstance(note, str) and note.strip(), table + ' needs a ruling note')
        if disposition == 'DOCUMENT':
            require((table in reports) != (table in laboratory_results),
                    table + ' must be captured with Reports or (for legacy lab reports) LaboratoryResults exclusively')
    for category, names in catalogue['requiredScopes'].items():
        for name in names:
            if catalogue['tables'].get(name) == 'DOCUMENT':
                require(category in ('Reports', 'LaboratoryResults'),
                        name + ' is a data summary of Reports (and of LaboratoryResults for legacy lab reports) only')
    declared = {name for names in catalogue['requiredScopes'].values() for name in names
                if catalogue['tables'].get(name) != 'DOCUMENT'}
    mapped = set()
    for name in declared:
        descriptor = json.loads((ROOT / 'src/main/resources/cds-export/source-schema' / (name + '.json')).read_text())
        if descriptor['engine'] == 'InnoDB':
            mapped.add(descriptor['table'])
    require(all(table in mapped for table, ruling in catalogue['tables'].items() if ruling == 'MAPPED_SOURCE'), 'source catalogue verification failed')
    scope = json.loads(SCOPE.read_text())
    if args.refresh_contract_hashes:
        CATALOGUE.write_text(json.dumps(catalogue, indent=2) + '\n')
        scope['columns'][0]['expression'] = hashlib.sha256(CATALOGUE.read_bytes()).hexdigest()
        SCOPE.write_text(json.dumps(scope, indent=2) + '\n')
    require(scope['columns'][0]['expression'] == hashlib.sha256(CATALOGUE.read_bytes()).hexdigest(), 'source catalogue verification failed')
    print('Export source catalogue verified: ' + str(len(actual)) + ' explicit table rulings; clinical qualification remains separate.')


if __name__ == '__main__':
    main()
