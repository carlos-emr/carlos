# Copyright (C) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later
"""Negative controls for #7177. These tests run without a database or patient data."""
import io
import json
import tempfile
import unittest
from pathlib import Path

import temporal_contract as contract


class TemporalFieldsTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.expected = contract.expected_fields()
        with contract.FIELDS.open(encoding='utf-8', newline='') as source:
            cls.rows = contract.read_inventory(source)

    def test_release_fields_match_both_provinces(self):
        self.assertEqual([], list(contract.field_errors(self.rows, self.expected)))
        for province in ('ON', 'BC'):
            with self.subTest(province=province):
                pilot = {(r['table'], r['column']) for r in self.rows
                         if r['province'] == province and r['proposed_track'] == 'pilot'}
                self.assertEqual(contract.PILOT, pilot)

    def test_later_release_fields_reject_the_original_snapshot_in_both_provinces(self):
        for province in ('ON', 'BC'):
            for table, column in contract.FIELD_RELEASES:
                with self.subTest(province=province, table=table, column=column):
                    key = province, table, column
                    row = next(r for r in self.rows if (r['province'], r['table'], r['column']) == key)
                    stale = dict(row, release_commit=contract.RELEASE)
                    self.assertEqual([f'{province}.{table}.{column} requires the pinned release commit'],
                                     list(contract.field_errors([stale], {key: self.expected[key]})))

    def test_equal_counts_do_not_mask_a_missing_or_duplicated_field(self):
        altered = [self.rows[1], *self.rows[1:]]
        errors = list(contract.field_errors(altered, self.expected))
        self.assertTrue(any('missing inventory' in error for error in errors))
        self.assertTrue(any('duplicate inventory' in error for error in errors))

    def test_detects_storage_or_policy_change_at_same_key(self):
        for province in ('ON', 'BC'):
            row = next(r for r in self.rows if r['province'] == province and
                       (r['table'], r['column']) == ('measurements', 'dateObserved'))
            key = (province, 'measurements', 'dateObserved')
            for column, value in [('sql_type', 'timestamp(6)'), ('nullable', 'NO'),
                                  ('sql_default', '(no default)'), ('extra', 'on update current_timestamp()'),
                                  ('o19_mapping', 'not listed'), ('indexes', ''), ('primary_key', 'other'),
                                  ('check', 'ON UPDATE'), ('release_commit', 'a' * 40),
                                  ('proposed_track', 'review'), ('proposed_handling', ' ')]:
                with self.subTest(province=province, field=column):
                    errors = list(contract.field_errors([dict(row, **{column: value})],
                                                       {key: self.expected[key]}))
                    self.assertTrue(errors)

    def test_new_temporal_column_or_logical_field_requires_review(self):
        for column, sql_type in [('seen', 'datetime(6)'), ('at', 'timestamp(3)'),
                                 ('day', 'date'), ('start', 'time(6)'), ('y', 'year(4)'),
                                 ('collectionDate', 'varchar(64)')]:
            with self.subTest(column=column):
                self.assertIsNotNone(contract.classify('example', column, sql_type))
        self.assertIsNone(contract.classify('example', 'updateUser', 'varchar(64)'))
        self.assertEqual('precision tag', contract.classify('partial_date', 'format', 'varchar(10)'))

    def test_duplicate_header_and_extra_cells_cannot_be_ignored(self):
        with self.assertRaisesRegex(ValueError, 'header'):
            contract.read_inventory(io.StringIO(','.join(contract.HEADER) + ',release_commit\n'))
        self.assertEqual(['Malformed field inventory row'],
                         list(contract.field_errors([{**self.rows[0], None: ['extra']}], {})))

    def test_missing_raw_payload_cannot_vanish_from_both_sides(self):
        schema = json.loads((contract.ROOT / 'database/mysql/schema-contract/on.json').read_text())['schema']
        schema['columns'] = [r for r in schema['columns'] if r[:2] != ['hl7TextMessage', 'message']]
        with self.assertRaisesRegex(ValueError, 'hl7TextMessage.*message'):
            list(contract.schema_fields('ON', schema, {}))

    def test_ineligible_pilot_type_cannot_drop_out_of_discovery(self):
        schema = json.loads((contract.ROOT / 'database/mysql/schema-contract/bc.json').read_text())['schema']
        row = next(r for r in schema['columns'] if r[:2] == ['measurements', 'dateObserved'])
        row[2] = 'bigint'
        with self.assertRaisesRegex(ValueError, 'pilot field type'):
            list(contract.schema_fields('BC', schema, {}))


class ReviewKitTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        with contract.READERS.open(encoding='utf-8', newline='') as source:
            cls.readers = contract.read_inventory(source, contract.READER_HEADER)
        with contract.CHECKLIST.open(encoding='utf-8', newline='') as source:
            cls.gates = contract.read_inventory(source, contract.GATE_HEADER)

    def test_kit_is_order_independent(self):
        self.assertEqual([], list(contract.reader_errors(reversed(self.readers))))
        self.assertEqual([], list(contract.checklist_errors(reversed(self.gates))))

    def test_duplicate_reader_cannot_replace_missing_pair(self):
        errors = list(contract.reader_errors([self.readers[1], *self.readers[1:]]))
        self.assertTrue(any('Duplicate reader' in e for e in errors))
        self.assertTrue(any('snapshot' in e for e in errors))

    def test_invalid_references_or_decisions_cannot_pass_with_a_new_checksum(self):
        first = self.readers[0]
        for changes in ({'matches': '0'}, {'lines_in_first_20_matches': '2, 1'},
                        {'first_match': first['first_match'].replace(contract.RELEASE, 'main')},
                        {'first_match': first['first_match'] + '0'}, {'status': 'approved'},
                        {'release_path': 'other', 'first_match': first['first_match'].replace(first['release_path'], 'other')},
                        {'lexical_rule': 'unknown'}, {'release_path': None}, {None: ['extra']}):
            with self.subTest(changes=changes):
                rows = [{**first, **changes}, *self.readers[1:]]
                self.assertTrue(list(contract.reader_errors(rows)))

    def test_all_gates_must_be_present_exactly_once(self):
        errors = list(contract.checklist_errors([self.gates[1], *self.gates[1:]]))
        self.assertIn('Duplicate release gate T02', errors)
        self.assertIn('Missing release gate T01', errors)

    def test_template_cannot_grant_approval_or_lose_criteria(self):
        for key in contract.GATE_HEADER:
            with self.subTest(key=key):
                value = ' ' if key in ('review_role', 'exercise', 'acceptance') else 'PASS'
                rows = [{**self.gates[0], key: value}, *self.gates[1:]]
                self.assertTrue(list(contract.checklist_errors(rows)))
        for key in (None, 'reviewer'):
            rows = [{**self.gates[0], key: None}, *self.gates[1:]]
            self.assertTrue(list(contract.checklist_errors(rows)))

    def test_wrong_or_duplicated_headers_fail_closed(self):
        for header in (contract.READER_HEADER, contract.GATE_HEADER):
            with self.assertRaisesRegex(ValueError, 'header'):
                contract.read_inventory(io.StringIO(','.join((*header, 'status')) + '\n'), header)


class LabAccessTest(unittest.TestCase):
    def test_release_lab_access_matches_review_inventory(self):
        expected = contract.ACCESS.read_text(encoding='utf-8').splitlines()
        actual = list(contract.lab_access(contract.ROOT))
        self.assertEqual([], list(contract.access_errors(expected, actual)))
        self.assertTrue(any('apconfig.xml' in row for row in actual))
        paths = {row.split('\t', 1)[0] for row in actual}
        for writer in ('commn/dao/MeasurementDaoImpl', 'managers/MeasurementManager',
                       'managers/MeasurementManagerImpl', 'webserv/rest/MeasurementService'):
            self.assertIn(f'src/main/java/io/github/carlos_emr/carlos/{writer}.java', paths)

    def test_adding_removing_or_replacing_a_read_requires_review(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            source = root / 'src/main'
            source.mkdir(parents=True)
            java = source / 'Reader.java'
            java.write_text('a.getDateObserved();\n')
            expected = list(contract.lab_access(root))
            self.assertEqual(1, len(expected))
            java.write_text('// unrelated line\n    a.getDateObserved();\n')
            self.assertEqual(expected, list(contract.lab_access(root)))
            for body in ('b.getDateObserved();', 'a.getDateObserved();\na.getDateObserved();', ''):
                with self.subTest(body=body):
                    java.write_text(body)
                    self.assertTrue(list(contract.access_errors(expected, list(contract.lab_access(root)))))
            java.write_text('a.getDateObserved();\n')
            (source / 'query.xml').write_text('SELECT m.DATEOBSERVED FROM measurements m')
            (source / 'display.jsp').write_text('handler.getTimeStamp(i, j)')
            errors = list(contract.access_errors(expected, list(contract.lab_access(root))))
            self.assertEqual(['Review raw lab access in src/main/display.jsp',
                              'Review raw lab access in src/main/query.xml'], errors)

    def test_missing_or_duplicate_access_inventory_fails(self):
        self.assertTrue(list(contract.access_errors([], [])))
        self.assertTrue(list(contract.access_errors(['a', 'a'], ['a'])))

    def test_handles_properties_wire_contracts_cds_and_raw_source_reads(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            source = root / 'src/main/lab'
            source.mkdir(parents=True)
            for number, (suffix, token) in enumerate([
                    ('java', 'SELECT h.obrDate FROM Hl7TextInfo h'),
                    ('wsdl', '<element name="dateObserved" type="xsd:dateTime"/>'),
                    ('java', 'o.getDateTimeOfTheObservation()'), ('java', 'scalar(obr, 6, 0, 1)'),
                    ('java', 'scalar(obx, 14, 0, 1)'), ('java', 'lab.getExtVal("datetime")'),
                    ('sql', 'SELECT collectionDate FROM cds_laboratory_result'),
                    ('java', 'row.getCollectionPrecision()'), ('json', '"name": "requisitionDate"'),
                    ('xml', '<requisitionPrecision/>')]):
                (source / f'read{number}.{suffix}').write_text(token)
            (source / 'Unrelated.java').write_text('rs.getTimestamp("other")')
            expected = {p.name for p in source.glob('read*')}
            actual = {Path(line.partition('\t')[0]).name for line in contract.lab_access(root)}
            self.assertEqual(expected, actual)


if __name__ == '__main__':
    unittest.main()
