#!/usr/bin/env python3
# Copyright (C) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later
"""Compare the review inventory with CARLOS schema contracts and raw lab access.

Run from a checkout. --print-lab-access writes a proposed baseline to stdout
for review. Neither mode modifies files, opens a database or parses patient data.
"""
import argparse
import csv
import hashlib
import json
import re
import sys
from collections import defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
KIT = ROOT / 'docs/temporal/7177'
FIELDS = KIT / 'CARLOS-2026.08-temporal-fields.csv'
READERS = KIT / 'CARLOS-2026.08-reader-candidates.csv'
CHECKLIST = KIT / 'release-checklist.csv'
RELEASE = '489299ebf2ff31208d093583673bc5fb3b12df7f'
FIELD_RELEASES = {
    ('phone_number_original', 'created_at'): '07fca47e14af22397df4fcd44dcc8ceaaea16fde',
    ('chartspace_layout', 'lastUpdateDate'): '05274114a0ec614f8cde9874a92774f0082172ef',
}
PILOT_SCHEMA = '1a4fedce663cf85f73b5120d0df8575ab4f0157c'
PILOT_TABLES = {
    'lab_measurement_time', 'lab_temporal_attempt', 'lab_temporal_event', 'lab_temporal_report',
    'temporal_configuration', 'temporal_original', 'temporal_run',
}
READER_HEADER = ('release_path', 'lexical_rule', 'matches', 'lines_in_first_20_matches',
                 'first_match', 'status')
# The lexical search is a frozen snapshot. Pin its verified locations independently
# of the distributable SHA256SUMS so shallow CI checkouts need no historical tree.
READER_LOCATIONS = '6ab64f1ee64f1378483c54cd6e4d900ee9a3aec27dba31f65fb151a3a9459d6d'
GATE_HEADER = ('gate', 'area', 'review_role', 'exercise', 'acceptance', 'status', 'build_and_run',
               'environment_and_province', 'reviewer', 'restricted_evidence_reference', 'disposition')
GATE_AREAS = (
    'Scope', 'Installation', 'Zone', 'Pilot off', 'Evidence', 'Files', 'Routes', 'Clock semantics',
    'Collection', 'Cardinality', 'Persistence', 'Time boundaries', 'Atomicity', 'Recovery', 'Chain',
    'Permissions', 'Recency', 'Presentation', 'Clients', 'Reporting', 'Interchange', 'Backfill',
    'Verifier', 'Replay', 'Capacity', 'Rollback', 'CI', 'Cutover', 'Sign-off',
)
ACCESS = Path(__file__).with_name('temporal-lab-access.tsv')
TYPES = {'date', 'datetime', 'time', 'timestamp', 'year'}
TEXT_TYPES = {'varchar', 'char', 'tinytext', 'text', 'mediumtext', 'longtext'}
DATE_NAME = re.compile(
    r'date|time|dob|birth|_year$|_month$|_day$|_dt$|expiry|stamp|as_of|deceased|onset|precision',
    re.IGNORECASE)
OTHER_NAME = re.compile(
    r'updateuser|update_provider|updatedby|birth_order|birth_place|multiple_birth_indicator',
    re.IGNORECASE)
SPECIAL = {
    ('partial_date', 'format'): 'precision tag',
    ('preventionsExt', 'val'): 'key expiryDate',
    ('demographicExt', 'value'): 'key hc_renew_date to confirm',
    ('demographicExtArchive', 'value'): 'key hc_renew_date to confirm',
}
# Protect report, measurement and archived measurement projections. CDS lab
# dates have a separate authority, including their paired precision fields.
PILOT = {
    ('hl7TextInfo', 'obr_date'),
    ('measurements', 'dateObserved'),
    ('measurementsDeleted', 'dateObserved'),
    ('cds_laboratory_result', 'collectionDate'),
    ('cds_laboratory_result', 'collectionPrecision'),
    ('cds_laboratory_result', 'requisitionDate'),
    ('cds_laboratory_result', 'requisitionPrecision'),
}
# The temporal field search alone cannot discover payloads or logical keys.
LINKS = {
    'hl7TextMessage': {'lab_id', 'message', 'type', 'fileUploadCheck_id'},
    'hl7TextInfo': {'id', 'lab_no'},
    'patientLabRouting': {'id', 'lab_no', 'lab_type', 'demographic_no'},
    'cds_laboratory_result': {'id', 'demographicNo', 'sourceBlocked', 'sourcePath', 'nativeLabNo'},
    'measurements': {'id', 'demographicNo'},
    'measurementsExt': {'measurement_id', 'keyval', 'val'},
    'measurementsDeleted': {'id', 'originalId', 'demographicNo'},
    'labMeasurementFilingQueue': {'lab_no', 'patient_no'},
}
COMPARE = ('discovery', 'sql_type', 'nullable', 'sql_default', 'extra',
           'engine', 'primary_key', 'indexes', 'o19_mapping', 'check')
HEADER = ('province', 'table', 'column', *COMPARE, 'proposed_track', 'review_topic',
          'proposed_handling', 'release_commit')
# Include JPQL properties, template SQL and the two independent CDS date/precision pairs.
# Match the handler spelling getTimeStamp without flagging unrelated JDBC getTimestamp.
LAB_ACCESS = re.compile(
    rb'\b(?:getTimeStamp|ObservationTime|getDateTimeOfTheObservation|getObservationDateTime|'
    rb'request_datetime|getRequestDate|occurred_utc|sort_utc|lab_temporal_event|lab_measurement_time|'
    rb'(?i:(?:[gs]et)?(?:obr_?date|date_?observed|(?:collection|(?:lab)?requisition)'
    rb'_?(?:date(?:_?time)?|precision))))\b|\b(?:getExtVal|get|put)\(\s*"datetime"')
LAB_SOURCE = re.compile(
    rb'\b(?:getServiceDate|getRequestDate|getMsgDate(?:AsDate)?|getDateTimeOfMessage|'
    rb'getTimeOfAnEvent|observationDate|parseObservationDate|'
    rb'formatDateTime|timestampDigits|chartDate|getOBR|MSH-7|OBX-14|OBR-(?:6|7|14|22))\b|'
    rb'\bscalar\(\s*(?:obx\s*,\s*14|obr\s*,\s*(?:6|7|14|22))\b')
EXTENSIONS = {'.java', '.jsp', '.jspf', '.jspx', '.js', '.xml', '.sql', '.tag', '.tagx',
              '.wsdl', '.xsd', '.json'}


def classify(table, column, sql_type):
    base = sql_type.partition('(')[0].lower()
    if base in TYPES:
        return 'typed'
    if base in TEXT_TYPES and DATE_NAME.search(column) and not OTHER_NAME.search(column):
        return 'name match'
    return SPECIAL.get((table, column))


def schema_fields(province, schema, tables):
    """Yield key and physical characteristics, preserving SQL NULL vs no default."""
    engines = {row[0]: row[1] for row in schema['tables']}
    indexes = defaultdict(list)
    keys = defaultdict(list)
    for table, index, _, position, column, *_ in schema['indexes']:
        if index == 'PRIMARY':
            keys[table].append((position, column))
        indexes[table, column].append(f'{index}#{position}')
    seen = set()
    for table, column, sql_type, nullable, default, extra, *_ in schema['columns']:
        key = (province, table, column)
        if (table, column) in seen:
            raise ValueError(f'Duplicate schema column {key}')
        seen.add((table, column))
        kind = classify(table, column, sql_type)
        if not kind:
            if (table, column) in PILOT:
                raise ValueError(f'Unrecognized pilot field type {key} {sql_type}')
            continue
        target = tables.get(table, {})
        mapping = target['class'] if column in target.get('cols', ()) else 'not listed'
        checks = []
        if not keys[table]:
            checks.append('no primary key')
        if engines[table] != 'InnoDB':
            checks.append(engines[table])
        if 'on update' in extra.lower():
            checks.append('ON UPDATE')
        if kind == 'typed' and default not in (None, 'NULL') and not default.lower().startswith('current_timestamp'):
            checks.append('literal default')
        if column in target.get('value_exprs', {}):
            checks.append('mapping expression')
        yield key, (kind, sql_type, nullable, '(no default)' if default is None else default,
                    extra, engines[table], ' + '.join(name for _, name in sorted(keys[table])),
                    ' / '.join(indexes[table, column]), mapping, ' / '.join(checks))
    required = PILOT | set(SPECIAL) | {(t, c) for t, names in LINKS.items() for c in names}
    missing = required - seen
    if missing:
        raise ValueError(f'{province} missing source or association columns {sorted(missing)}')


def expected_fields():
    manifest = json.loads((ROOT / 'debian/assets/o19-manifest/o19map_schema.json').read_text())
    fields = {}
    for province in ('on', 'bc'):
        contract = json.loads((ROOT / f'database/mysql/schema-contract/{province}.json').read_text())
        if contract['province'] != province:
            raise ValueError(f'Incorrect schema province for {province}')
        # The top-level profile is Ontario. BC must have its own explicit profile.
        profile = manifest if province == 'on' else manifest['PROFILES']['bc']
        if profile['O19_PROFILE'] != province:
            raise ValueError(f'Incorrect import profile for {province}')
        fields.update(schema_fields(province.upper(), contract['schema'], profile['TABLES']))
    return fields


def read_inventory(source, header=HEADER):
    rows = csv.DictReader(source, strict=True)
    if tuple(rows.fieldnames or ()) != header:
        raise ValueError(f'Unexpected inventory header in {getattr(source, "name", "input")}')
    return list(rows)


def reader_errors(rows):
    seen = set()
    locations = []
    for number, row in enumerate(rows, 2):
        if None in row or None in row.values():
            yield f'Reader row {number} has the wrong number of columns'
            continue
        path, rule, count, lines, link, status = (row[name] for name in READER_HEADER)
        if any(char in path or char in rule for char in '\t\n\r'):
            yield f'Invalid path or rule at reader row {number}'
            continue
        if (path, rule) in seen:
            yield f'Duplicate reader {path} ({rule})'
        seen.add((path, rule))
        if status != 'review required':
            yield f'Reader row {number} cannot record a review decision'
        if not re.fullmatch(r'[1-9][0-9]*', count) or not re.fullmatch(r'[1-9][0-9]*(, [1-9][0-9]*)*', lines):
            yield f'Invalid reader references at row {number}'
            continue
        refs = [int(line) for line in lines.split(', ')]
        if refs != sorted(set(refs)) or len(refs) > min(20, int(count)):
            yield f'Invalid reader line sequence at row {number}'
        if link != f'https://github.com/carlos-emr/carlos/blob/{RELEASE}/{path}#L{refs[0]}':
            yield f'Invalid reader source link at row {number}'
        locations.append('\t'.join((path, rule, count, lines)))
    if hashlib.sha256('\n'.join(sorted(locations)).encode()).hexdigest() != READER_LOCATIONS:
        yield 'Reader paths, rules or matches differ from the verified release snapshot'


def checklist_errors(rows):
    expected = {f'T{i:02}': area for i, area in enumerate(GATE_AREAS, 1)}
    seen = set()
    for number, row in enumerate(rows, 2):
        if None in row or None in row.values():
            yield f'Checklist row {number} has the wrong number of columns'
            continue
        gate = row['gate']
        if gate in seen:
            yield f'Duplicate release gate {gate}'
        seen.add(gate)
        if expected.get(gate) != row['area']:
            yield f'Unknown or mislabelled release gate {gate}'
        if any(not row[key].strip() for key in ('review_role', 'exercise', 'acceptance')):
            yield f'Incomplete release criteria for {gate}'
        if row['status'] != 'BLOCKED' or any(row[key] for key in GATE_HEADER[6:]):
            yield f'Release gate {gate} must be BLOCKED with blank evidence in the template'
    for gate in sorted(expected.keys() - seen):
        yield f'Missing release gate {gate}'


def field_errors(rows, expected):
    seen = set()
    for row in rows:
        if None in row or None in row.values():
            yield 'Malformed field inventory row'
            return
        key = row['province'], row['table'], row['column']
        label = '.'.join(key)
        if key in seen:
            yield f'{label} duplicate inventory row'
        seen.add(key)
        if key not in expected:
            yield f'{label} obsolete inventory row'
            continue
        drift = [name for name, value in zip(COMPARE, expected[key], strict=True)
                 if row[name] != value]
        if drift:
            yield f'{label} changed {", ".join(drift)}'
        if row['proposed_track'] not in {'pilot', 'protect', 'review', 'identity', 'defer', 'triage'}:
            yield f'{label} invalid disposition'
        if (row['proposed_track'] == 'pilot') != (key[1:] in PILOT):
            yield f'{label} pilot scope mismatch'
        if not row['review_topic'].strip() or not row['proposed_handling'].strip():
            yield f'{label} requires a review topic and handling rule'
        revision = FIELD_RELEASES.get(key[1:], RELEASE)
        if key[1] in PILOT_TABLES:
            revision = PILOT_SCHEMA
            if row['proposed_track'] != 'protect':
                yield f'{label} must remain restricted'
        if row['release_commit'] != revision:
            yield f'{label} requires the pinned release commit'
    for key in sorted(expected.keys() - seen):
        yield f'{".".join(key)} missing inventory row'


def lab_access(root):
    """Pin matching statements by path. Keep multiplicity, ignore line numbers and indentation."""
    for path in sorted((root / 'src/main').rglob('*')):
        if path.suffix.lower() not in EXTENSIONS or path.name.endswith('.min.js') or not path.is_file():
            continue
        relative = path.relative_to(root).as_posix()
        lab = '/lab/' in relative or 'Laboratory' in path.name
        matches = [line.strip() for line in path.read_bytes().splitlines()
                   if LAB_ACCESS.search(line) or (lab and LAB_SOURCE.search(line))]
        if matches:
            digest = hashlib.sha256(b'\n'.join(sorted(matches))).hexdigest()
            yield f'{relative}\t{len(matches)}\t{digest}'


def access_errors(expected, current):
    previous, observed = set(expected), set(current)
    if not previous or len(previous) != len(expected):
        yield 'Missing or duplicated lab access inventory'
    for path in sorted({row.partition('\t')[0] for row in previous ^ observed}):
        yield f'Review raw lab access in {path}'


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--print-lab-access', action='store_true')
    args = parser.parse_args()
    current = list(lab_access(ROOT))
    if args.print_lab_access:
        print(*current, sep='\n')
        return 0
    fields = expected_fields()
    with FIELDS.open(encoding='utf-8', newline='') as source:
        errors = list(field_errors(read_inventory(source), fields))
    with READERS.open(encoding='utf-8', newline='') as source:
        readers = read_inventory(source, READER_HEADER)
        errors.extend(reader_errors(readers))
    with CHECKLIST.open(encoding='utf-8', newline='') as source:
        gates = read_inventory(source, GATE_HEADER)
        errors.extend(checklist_errors(gates))
    errors.extend(access_errors(ACCESS.read_text(encoding='utf-8').splitlines(), current))
    if errors:
        print(*errors, sep='\n', file=sys.stderr)
        return 1
    print(f'Checked {len(fields)} provincial field candidates, {len(current)} lab access paths, '
          f'{len(readers)} reader entries and {len(gates)} blocked release gates.')
    return 0


if __name__ == '__main__':
    sys.exit(main())
