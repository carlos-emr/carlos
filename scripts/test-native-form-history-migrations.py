#!/usr/bin/env python3
# SPDX-License-Identifier: AGPL-3.0-or-later
# Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
"""Run the 1.0.59.100, .101, .102, .103, .134 and .137 upgrade cases on a disposable local MariaDB server."""
import itertools
import os
import re
from pathlib import Path
import shutil
import subprocess
import unittest
import uuid

ROOT = Path(__file__).resolve().parents[1] / 'database/mysql/migration'
BINDING = (ROOT / 'common/V1.0.59.134__native_form_binding.sql').read_text()
RECEIPTS = next((ROOT / 'common').glob('V1.0.59.100__*.sql')).read_text()
REQUISITION = (ROOT / 'on/V1.0.59.101__preserve_labreq07_order_fields.sql').read_text()
REQUISITION_TABLE = re.search(r'CREATE TABLE `formLabReq07` \(.*?\n\)[^;]*;', (ROOT / 'on/V1.0.1__on_schema.sql').read_text(), re.DOTALL).group()
OSCAR_REQUISITION = (ROOT.parent / 'updates/update-2009-01-26.sql').read_text()
CLINICIAN = {'copyLname': 32, 'copyFname': 32, 'copyAddress': 100}
INVOICE = (ROOT / 'common/V1.0.59.102__preserve_optional_invoice_history.sql').read_text()
ANTENATAL = (ROOT / 'on/V1.0.59.103__preserve_antenatal_2020_history.sql').read_text()
BCAR = ('formBCAR2020', 'formBCAR2020Data', 'formBCAR2020Text')
ALL = ('formInvoice', *BCAR)
PARTIAL = [subset for size in (1, 2) for subset in itertools.combinations(BCAR, size)]


class HistoryUpgrade(unittest.TestCase):
    def setUp(self):
        host = os.environ.get('MYSQL_HOST', 'localhost')
        self.assertIn(host, ('localhost', '127.0.0.1', '::1'))
        client = shutil.which('mariadb') or shutil.which('mysql')
        self.assertIsNotNone(client, 'A MariaDB/MySQL client is required')
        self.client = [client, '-N', '-B', '--default-character-set=utf8mb4', '--host=' + host,
                       '--user=' + os.environ.get('MYSQL_USER', 'root')]
        self.database = 'carlos_history_test_' + uuid.uuid4().hex
        self.sql(f'CREATE DATABASE `{self.database}` CHARACTER SET utf8mb4', select=False)
        self.addCleanup(self.sql, f'DROP DATABASE `{self.database}`', select=False)

    def sql(self, statement, *, select=True, refusal=None):
        result = subprocess.run(self.client + ([self.database] if select else []), input=statement,
                                text=True, capture_output=True, timeout=30, check=False)
        if refusal is None:
            self.assertEqual(result.returncode, 0, result.stderr)
        else:
            self.assertNotEqual(result.returncode, 0, 'Expected an explicit refusal')
            self.assertIn(refusal, result.stderr)
        return result.stdout.splitlines()

    def test_hsfo_visit_preserves_history_and_accepts_percentages(self):
        migration = (ROOT / 'common/V1.0.59.137__widen_hsfo_visit_a1c.sql').read_text()
        self.sql('CREATE TABLE form_hsfo2_visit (id INT PRIMARY KEY, A1C DOUBLE(3,3));'
                 'INSERT INTO form_hsfo2_visit VALUES (1, NULL), (2, 0.999);')
        self.sql(migration)
        self.sql("SET sql_mode='STRICT_ALL_TABLES'; INSERT INTO form_hsfo2_visit VALUES (3, 7.125);"
                 "SET sql_mode=''; INSERT INTO form_hsfo2_visit VALUES (4, 12.5);")
        self.sql(migration)
        self.assertEqual(self.sql('SELECT A1C FROM form_hsfo2_visit ORDER BY id'),
                         ['NULL', '0.999', '7.125', '12.5'])
        self.sql('ALTER TABLE form_hsfo2_visit MODIFY A1C DECIMAL(8,4)')
        before = self.sql('SHOW CREATE TABLE form_hsfo2_visit')
        self.sql(migration)
        self.assertEqual(self.sql('SHOW CREATE TABLE form_hsfo2_visit'), before)

    def test_reapplying_a_binding_preserves_the_first_decision(self):
        self.sql(BINDING)
        self.sql("INSERT INTO native_form_binding (form_key, backend, manifest_sha256, evidence, lastUpdateUser) "
                 "VALUES ('synthetic', 'GENERIC', REPEAT('a', 32), '{}', 'FAKE')")
        read = 'SELECT * FROM native_form_binding'
        before = self.sql(read)
        self.sql(BINDING)
        self.assertEqual(before, self.sql(read))
        self.sql('ALTER TABLE native_form_binding DROP CONSTRAINT ck_native_binding_writer')
        self.sql(BINDING, refusal='Review the conflicting native_form_binding')
        self.assertEqual(before, self.sql(read))

    def test_a_conflicting_binding_definition_is_not_adopted(self):
        self.sql('CREATE TABLE native_form_binding (form_key VARCHAR(128) PRIMARY KEY)')
        self.sql(BINDING, refusal='Review the conflicting native_form_binding')
        self.assertEqual(len(self.sql('SHOW COLUMNS FROM native_form_binding')), 1)

    def test_a_repeated_receipt_migration_keeps_every_receipt_and_adds_missing_note_storage(self):
        # A repaired or interrupted upgrade runs the statements again. A receipt ties a record to the release that wrote it.
        def shape(table):
            return self.sql(f'SHOW CREATE TABLE {table}')

        receipts = ("SELECT CONCAT_WS('|', native_table, demographic_no, record_id, form_key, edition, HEX(manifest_sha256), origin, security_no, provider_no, "
                    "COALESCE(editor_id, '-'), COALESCE(source_id, '-'), COALESCE(HEX(command_sha256), '-'), created_at, lastUpdateUser, lastUpdateDate) FROM native_form_ledger ORDER BY record_id")
        self.sql(RECEIPTS)
        notes = shape('native_form_note')
        self.sql("INSERT INTO native_form_ledger (native_table, demographic_no, record_id, form_key, edition, manifest_sha256, origin, security_no, provider_no, editor_id, source_id, command_sha256, "
                 "created_at, lastUpdateUser, lastUpdateDate) VALUES ('formFake', 7, 1, 'fake', '1', REPEAT('a', 32), 'OSCAR19', 1, '999998', NULL, NULL, NULL, '2020-01-02 03:04:05.000006', 'FAKE', '2020-01-02 03:04:05'), "
                 "('formFake', 7, 2, 'fake', '1', REPEAT('b', 32), 'MOUNTED', 1, '999998', '00000000-0000-0000-0000-000000000001', 1, REPEAT('c', 32), '2021-01-02 03:04:05.000006', 'FAKE', '2021-01-02 03:04:05'); "
                 "INSERT INTO native_form_note (form_class, demographic_no, form_id, note_key, note_text, lastUpdateUser) VALUES ('Fake', 7, 2, 'n', 'FAKE \u00e9\u4e2d', 'FAKE')")
        before = self.sql(receipts), shape('native_form_ledger')
        self.assertEqual(len(before[0]), 2)

        self.sql(RECEIPTS)
        self.assertEqual((self.sql(receipts), shape('native_form_ledger')), before)
        self.assertEqual(self.sql("SELECT HEX(note_text) FROM native_form_note"), ['FAKE \u00e9\u4e2d'.encode().hex().upper()])

        self.sql('DROP TABLE native_form_note')
        self.sql(RECEIPTS)
        self.assertEqual((self.sql(receipts), shape('native_form_ledger')), before)
        self.assertEqual(shape('native_form_note'), notes)

    def requisition(self):
        """Every column of every row as text."""
        names = self.sql("SELECT COLUMN_NAME FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'formLabReq07' ORDER BY ORDINAL_POSITION")
        rows = self.sql('SELECT ' + ', '.join(f"COALESCE(HEX(CONVERT(CAST(`{name}` AS CHAR) USING utf8mb4)), '-')" for name in names) + ' FROM formLabReq07 ORDER BY ID')
        return [dict(zip(names, row.split('\t'))) for row in rows]

    def clinician(self):
        return self.sql(
            "SELECT CONCAT_WS(' ', COLUMN_TYPE, CHARACTER_SET_NAME, COLLATION_NAME, IS_NULLABLE, COLUMN_DEFAULT) FROM information_schema.COLUMNS "
            "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'formLabReq07' AND COLUMN_NAME IN ('copyLname', 'copyFname', 'copyAddress')")

    def test_clinician_fields_of_an_oscar_requisition_are_widened_without_changing_a_row(self):
        for charset, mode in itertools.product(('utf8mb4', 'latin1'), ('', 'TRADITIONAL')):
            with self.subTest(charset=charset, mode=mode):
                self.sql(REQUISITION_TABLE + f'ALTER TABLE formLabReq07 CONVERT TO CHARACTER SET {charset};' + OSCAR_REQUISITION)
                texts = {name: ("FAKE \u00c9'\"\\ \u20ac  " + 'x' * size)[:size] for name, size in CLINICIAN.items()}
                values = ', '.join("CONVERT(X'" + text.encode().hex() + "' USING utf8mb4)" for text in texts.values())
                # The identifier 0, an impossible and an empty date, and a second row in which nothing was recorded.
                self.sql("SET sql_mode='ALLOW_INVALID_DATES,NO_AUTO_VALUE_ON_ZERO,STRICT_ALL_TABLES';"
                         'INSERT INTO formLabReq07 (ID, demographic_no, formCreated, birthDate, formEdited, copy2clinician, copyLname, copyFname, copyAddress) '
                         f"VALUES (0, 7, '2020-02-31', '0000-00-00', '2011-11-06 01:30:00', 1, {values}), (9, 7, NULL, NULL, '2012-01-02 03:04:05', NULL, NULL, '', NULL)")
                before = self.requisition()
                self.assertEqual(before[0]['copyLname'], texts['copyLname'].encode().hex().upper())

                self.assertEqual(self.sql(f"SET sql_mode='{mode}'; SET @given = @@sql_mode;{REQUISITION}SELECT @@sql_mode = @given"), ['1'])

                after = self.requisition()
                self.assertEqual(self.clinician(), ['mediumtext utf8mb4 utf8mb4_general_ci YES NULL'] * 3)
                added = after[0].keys() - before[0].keys()
                self.assertEqual(added, {'psa_free', 'psa_total', 'psa_insured', 'psa_uninsured', 'fobt_nonCCC', 'fobt_CCC'})
                self.assertEqual([{name: text for name, text in row.items() if name not in added} for row in after], before)
                self.assertEqual({row[name] for row in after for name in added}, {'-'})
                definition = self.sql('SHOW CREATE TABLE formLabReq07')
                self.sql(f"SET sql_mode='{mode}';" + REQUISITION)
                self.assertEqual(self.sql('SHOW CREATE TABLE formLabReq07'), definition)
                self.assertEqual(self.requisition(), after)
                self.sql('DROP TABLE formLabReq07')

    def test_clinician_fields_are_never_made_narrower(self):
        self.sql(REQUISITION_TABLE + 'ALTER TABLE formLabReq07 ADD copyAddress LONGTEXT CHARACTER SET latin1;'
                 "INSERT INTO formLabReq07 (demographic_no, copyAddress) VALUES (7, REPEAT('x', 17000000))")
        self.sql(REQUISITION)
        self.assertEqual(sorted(self.clinician()), ['longtext utf8mb4 utf8mb4_general_ci YES NULL'] + ['mediumtext utf8mb4 utf8mb4_general_ci YES NULL'] * 2)
        self.assertEqual(self.sql("SELECT LENGTH(copyAddress), copyAddress = REPEAT('x', 17000000) FROM formLabReq07"), ['17000000\t1'])

    def test_clinician_migration_restores_sql_mode_on_failure(self):
        # When formLabReq07 is missing, the migration must fail and its EXIT HANDLER must restore session settings.
        strict_fail = subprocess.run(
            self.client + [self.database],
            input=f"SET sql_mode='TRADITIONAL';\n{REQUISITION}",
            text=True, capture_output=True, timeout=30, check=False,
        )
        self.assertNotEqual(strict_fail.returncode, 0)
        self.assertIn('formLabReq07', strict_fail.stderr)
        # With --force, mariadb continues to the next statement in the same session so we can assert settings restored.
        result = subprocess.run(
            self.client + ['--force', self.database],
            input=(
                "SET sql_mode='TRADITIONAL', group_concat_max_len=1024, innodb_strict_mode=ON; "
                "SET @given_mode = @@sql_mode, @given_len = @@group_concat_max_len, @given_strict = @@innodb_strict_mode;\n"
                f"{REQUISITION}"
                "SELECT @@sql_mode = @given_mode, @@group_concat_max_len = @given_len, @@innodb_strict_mode = @given_strict;\n"
            ),
            text=True, capture_output=True, timeout=30, check=False,
        )
        self.assertIn('formLabReq07', result.stderr)
        self.assertEqual(result.stdout.splitlines(), ['1\t1\t1'])

    def test_fresh_and_repeated_creation(self):
        self.sql(INVOICE + ANTENATAL)
        definitions = self.sql('SHOW TABLES')
        self.assertCountEqual(definitions, ALL)
        self.sql(INVOICE + ANTENATAL)
        self.assertEqual(definitions, self.sql('SHOW TABLES'))
        self.assertEqual(self.sql('SHOW PROCEDURE STATUS WHERE Db=DATABASE()'), [])

    def test_custom_definitions_and_existing_values_are_never_replaced(self):
        for table in ALL:
            self.sql(f"CREATE TABLE {table} (legacy TEXT);"
                     f"INSERT INTO {table} VALUES (NULL),(''),('  '),('historical')")
        before = self.sql(';'.join(f'SHOW CREATE TABLE {name}' for name in ALL))
        self.sql(INVOICE + ANTENATAL)
        self.assertEqual(before, self.sql(';'.join(f'SHOW CREATE TABLE {name}' for name in ALL)))
        for table in ALL:
            self.assertCountEqual(self.sql(f"SELECT IFNULL(HEX(legacy),'-') FROM {table}"),
                                  ['-', '', '2020', '686973746F726963616C'])

    def test_empty_partial_creation_can_resume(self):
        for subset in PARTIAL:
            with self.subTest(existing=subset):
                self.sql(ANTENATAL)
                self.sql('DROP TABLE ' + ','.join(set(BCAR) - set(subset)))
                self.sql(ANTENATAL)
                self.assertCountEqual(self.sql('SHOW TABLES'), BCAR)

    def test_saved_header_or_answer_blocks_each_partial_family_before_creation(self):
        for subset in PARTIAL:
            for populated in subset:
                with self.subTest(existing=subset, populated=populated):
                    for table in subset:
                        self.sql(f'CREATE TABLE {table} (legacy TEXT)')
                    self.sql(f'INSERT INTO {populated} VALUES (NULL)')
                    self.sql(ANTENATAL, refusal='Incomplete formBCAR2020 history')
                    self.assertCountEqual(self.sql('SHOW TABLES'), subset)
                    self.assertEqual(self.sql(f'SELECT COUNT(*) FROM {populated} WHERE legacy IS NULL'), ['1'])
                    self.sql('DROP TABLE ' + ','.join(subset))

    def test_view_cannot_stand_in_for_a_physical_table(self):
        for name in ALL:
            with self.subTest(name=name):
                self.sql(f'CREATE VIEW {name} AS SELECT 1 AS example')
                self.sql(INVOICE if name == 'formInvoice' else ANTENATAL, refusal='Review')
                self.assertEqual(self.sql('SHOW TABLES'), [name])
                self.assertEqual(self.sql(f'SELECT example FROM {name}'), ['1'])
                self.sql(f'DROP VIEW {name}')

    def test_case_sensitive_site_cannot_hide_a_history_behind_an_empty_table(self):
        if self.sql('SELECT @@lower_case_table_names') != ['0']:
            self.skipTest('case-sensitive table names required')
        for name in ALL:
            with self.subTest(name=name):
                lower = name.lower()
                self.sql(f'CREATE TABLE {lower} (legacy INT); INSERT INTO {lower} VALUES (0)')
                self.sql(INVOICE if name == 'formInvoice' else ANTENATAL, refusal='Review')
                self.assertEqual(self.sql('SHOW TABLES'), [lower])
                self.assertEqual(self.sql(f'SELECT legacy FROM {lower}'), ['0'])
                self.sql(f'DROP TABLE {lower}')


if __name__ == '__main__':
    unittest.main()
