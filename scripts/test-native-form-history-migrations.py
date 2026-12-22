#!/usr/bin/env python3
# SPDX-License-Identifier: AGPL-3.0-only
# Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
"""Run the 1.0.59.102 and .103 upgrade cases on a disposable local MariaDB server."""
import itertools
import os
from pathlib import Path
import shutil
import subprocess
import unittest
import uuid

ROOT = Path(__file__).resolve().parents[1] / 'database/mysql/migration'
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
