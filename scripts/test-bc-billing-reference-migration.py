#!/usr/bin/env python3
"""Verify #6997 on disposable local MariaDB/MySQL schemas.

Requires CREATE DATABASE access. MYSQL_HOST must be local; MYSQL_USER defaults
to root. Credentials come from the client's option file or MYSQL_PWD.
"""
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
import hashlib
import os
from pathlib import Path
import re
import shutil
import subprocess
import unittest
import uuid

MIGRATIONS = Path(__file__).resolve().parents[1] / 'database/mysql/migration/bc'
MIGRATION = (MIGRATIONS / 'V1.0.59.70__seed_bc_billing_reference_data.sql').read_text()
# Independent oracle: the retired oscardata_bc.sql at 486b4607e3^, loaded into the
# tables as bc/V1.0.6 defines them. Per table: the columns that carry the list (no
# surrogate id), the columns that identify one entry, the row count, and the SHA-256
# of the HEX/NULL fields, tab/newline separated and ordered by the identifying
# columns. This catches a lost leading zero, a changed description or a missing row
# without shipping a second copy of the lists as a test fixture.
CATALOG = {
    'billingstatus_types': (('billingstatus', 'displayName', 'displayNameExt', 'sortOrder'), ('billingstatus',),
                            16, '0b960b85d4f862b2e50292b90f545a231e27439e4ebc3ae453125f5dcf1a31f0'),
    'billingtypes': (('billingtype', 'sortOrder'), ('billingtype',),
                     4, '9a72da788ab7b3369e0a97a48d62b9f349fb47fa9fc8d05e67358c9102f29c19'),
    'billing_msp_servicecode_times': (('billingservice_no', 'timeRange'), ('billingservice_no',),
                                      47, '55efbbfc4ae5b6a38c373de522097e10be88b55f02712fd19416b7f9d9d75e6f'),
    'billing_service_code_conditions': (('serviceCode', 'conditionCode', 'conditionInterval'),
                                        ('serviceCode', 'conditionCode'), 8, 'e5181a4a242c18b5a797ce139ce065d8d5577a4f23d1e62b17c788e560c2eb7f'),
    'billing_cdm_service_codes': (('cdmCode', 'serviceCode'), ('cdmCode', 'serviceCode'),
                                  3, '99c8bb160971273b54bf32e7dc4f48a377bee0c2ff3415128a269faac8896ff5'),
    'ctl_billingservice_age_rules': (('minAge', 'maxAge', 'service_code'), ('service_code',),
                                     149, '08208694254246d3e769af2dcc69035e144e630f77df1a23eaeab758a9e903fb'),
    'teleplan_adj_codes': (('adj_code', 'adj_desc'), ('adj_code',),
                           70, '33a446b27062d417dbe21cc8d8cfe7a925bbf614dbc95ac05f878837cf48f43c'),
    'teleplan_refusal_code': (('code', 'description'), ('code',),
                              698, 'a2cea3f41b62ecd1626f2b36d864889e39621418966572fcef2c9443799ef1d0'),
}
# The two lists keyed by their own code. The other six have a surrogate id.
CODE_KEYED = ('billingstatus_types', 'billingtypes')
# One entry of each list, as (identifying values, a locally edited copy of the row).
LOCAL = {
    'billingstatus_types': "('R','LOCAL','Local rejected',99)",
    'billingtypes': "('MSP',99)",
    'billing_msp_servicecode_times': "(900,'00112',1)",
    'billing_service_code_conditions': "(900,'14050','13050',42)",
    'billing_cdm_service_codes': "(900,'401','14052')",
    'ctl_billingservice_age_rules': "(900,5,6,'00010')",
    'teleplan_adj_codes': "(900,'01','Local wording')",
    'teleplan_refusal_code': "(900,'*A','Local wording')",
}
# The same entry as a predicate, to delete it or to read it back.
ENTRY = {
    'billingstatus_types': "billingstatus='R'",
    'billingtypes': "billingtype='MSP'",
    'billing_msp_servicecode_times': "billingservice_no='00112'",
    'billing_service_code_conditions': "serviceCode='14050' AND conditionCode='13050'",
    'billing_cdm_service_codes': "cdmCode='401' AND serviceCode='14052'",
    'ctl_billingservice_age_rules': "service_code='00010'",
    'teleplan_adj_codes': "adj_code='01'",
    'teleplan_refusal_code': "code='*A'",
}


class BcBillingReferenceMigration(unittest.TestCase):
    def setUp(self):
        host = os.environ.get('MYSQL_HOST', 'localhost')
        self.assertIn(host, ('localhost', '127.0.0.1', '::1'))
        client = shutil.which('mariadb') or shutil.which('mysql')
        self.assertIsNotNone(client, 'A MariaDB/MySQL client is required')
        self.command = [client, '-N', '-B', '--default-character-set=utf8mb4',
                        '--host=' + host, '--user=' + os.environ.get('MYSQL_USER', 'root')]
        self.database = 'carlos_bc_reference_test_' + uuid.uuid4().hex
        self.sql('CREATE DATABASE `' + self.database + '`', database=False)
        self.addCleanup(lambda: self.sql('DROP DATABASE `' + self.database + '`', database=False))
        schema = (MIGRATIONS / 'V1.0.6__restore_live_legacy_bc_tables_and_reference_data.sql').read_text()
        for table in CATALOG:
            definition = re.search(r'CREATE TABLE IF NOT EXISTS ' + table + r' \(.*?\n\) ?;', schema, re.S)
            self.assertIsNotNone(definition, table)
            self.sql(definition[0])

    def sql(self, statement, *, database=True):
        result = subprocess.run(self.command + ([self.database] if database else []),
                                input="SET SESSION sql_mode='STRICT_ALL_TABLES';\n" + statement,
                                capture_output=True, text=True, timeout=60)
        self.assertEqual(result.returncode, 0, result.stderr)
        return result.stdout.rstrip('\n')

    def snapshot(self, table, *, ids=False):
        columns, key, _, _ = CATALOG[table]
        columns = list(columns)
        if ids and table not in CODE_KEYED:
            columns.insert(0, 'id')
        fields = ','.join("COALESCE(HEX(" + column + "),'NULL')" for column in columns)
        order = ','.join(key) + ('' if table in CODE_KEYED else ',id')
        return self.sql(f'SELECT {fields} FROM {table} ORDER BY {order}')

    def snapshots(self):
        return {table: self.snapshot(table, ids=True) for table in CATALOG}

    def assert_catalog(self):
        for table, (_, _, count, digest) in CATALOG.items():
            with self.subTest(table=table):
                self.assertEqual(self.sql(f'SELECT COUNT(*) FROM {table}'), str(count))
                self.assertEqual(hashlib.sha256(self.snapshot(table).encode()).hexdigest(), digest)

    def test_empty_install_gets_exact_legacy_lists_and_reruns_without_changes(self):
        self.sql(MIGRATION)
        self.assert_catalog()
        before = self.snapshots()
        self.sql(MIGRATION)
        self.assertEqual(self.snapshots(), before)

    def test_empty_install_numbers_the_surrogate_rows_from_one_in_legacy_order(self):
        # The OSCAR 19 import requires a seeded table to hold exactly the counted seed
        # rows, and the legacy build numbered these rows 1..N.
        self.sql(MIGRATION)
        for table, (_, _, count, _) in CATALOG.items():
            if table in CODE_KEYED:
                continue
            with self.subTest(table=table):
                self.assertEqual(self.sql(f'SELECT MIN(id), MAX(id) FROM {table}'), f'1\t{count}')
        self.assertEqual(self.sql("SELECT adj_code FROM teleplan_adj_codes WHERE id IN (1,70) ORDER BY id"), '01\n39')
        self.assertEqual(self.sql("SELECT code FROM teleplan_refusal_code WHERE id=1"), '*A')

    def test_an_entry_the_clinic_already_holds_keeps_its_own_values_and_id(self):
        for table, row in LOCAL.items():
            self.sql(f'INSERT INTO {table} VALUES {row}')
        before = {table: self.snapshot(table, ids=True).splitlines() for table in CATALOG}
        self.sql(MIGRATION)
        for table, (_, _, count, _) in CATALOG.items():
            with self.subTest(table=table):
                # The clinic's row stands for its entry: the list is complete, with no second copy.
                self.assertEqual(self.sql(f'SELECT COUNT(*) FROM {table}'), str(count))
                self.assertEqual(self.sql(f'SELECT COUNT(*) FROM {table} WHERE {ENTRY[table]}'), '1')
                self.assertTrue(set(before[table]).issubset(self.snapshot(table, ids=True).splitlines()))
        after = self.snapshots()
        self.sql(MIGRATION)
        self.assertEqual(self.snapshots(), after)

    def test_a_clinic_only_entry_is_kept_beside_the_seed(self):
        self.sql("INSERT INTO billingstatus_types VALUES ('Q','LOCAL','Local status',99); "
                 "INSERT INTO billingtypes VALUES ('LOCAL',99); "
                 "INSERT INTO billing_msp_servicecode_times VALUES (1,'LOCAL',1); "
                 "INSERT INTO billing_service_code_conditions VALUES (1,'LOCAL','13050',0); "
                 "INSERT INTO billing_cdm_service_codes VALUES (1,'401','LOCAL'); "
                 "INSERT INTO ctl_billingservice_age_rules VALUES (1,1,2,'LOCAL'); "
                 "INSERT INTO teleplan_adj_codes VALUES (1,'ZZ','Local code'); "
                 "INSERT INTO teleplan_refusal_code VALUES (1,'~~','Local code')")
        before = {table: self.snapshot(table, ids=True).splitlines() for table in CATALOG}
        self.sql(MIGRATION)
        for table, (_, _, count, _) in CATALOG.items():
            with self.subTest(table=table):
                # Its id 1 was taken, so the seed rows are numbered after it.
                self.assertEqual(self.sql(f'SELECT COUNT(*) FROM {table}'), str(count + 1))
                self.assertTrue(set(before[table]).issubset(self.snapshot(table, ids=True).splitlines()))

    def test_missing_entries_are_added_without_duplicating_the_rest(self):
        self.sql(MIGRATION)
        for table in CATALOG:
            self.sql(f'DELETE FROM {table} WHERE {ENTRY[table]}')
        self.sql(MIGRATION)
        self.assert_catalog()

    def test_adopted_duplicate_entries_are_preserved_and_not_added_to(self):
        self.sql("INSERT INTO billing_msp_servicecode_times (billingservice_no,timeRange) VALUES ('00112',0),('00112',1); "
                 "INSERT INTO ctl_billingservice_age_rules (minAge,maxAge,service_code) VALUES (1,2,'00010'),(3,4,'00010'); "
                 "INSERT INTO teleplan_adj_codes (adj_code,adj_desc) VALUES ('01','Local A'),('01','Local B'); "
                 "INSERT INTO teleplan_refusal_code (code,description) VALUES ('*A','Local A'),('*A','Local B')")
        self.sql(MIGRATION)
        self.sql(MIGRATION)
        for table in ('billing_msp_servicecode_times', 'ctl_billingservice_age_rules',
                      'teleplan_adj_codes', 'teleplan_refusal_code'):
            with self.subTest(table=table):
                self.assertEqual(self.sql(f'SELECT COUNT(*) FROM {table}'), str(CATALOG[table][2] + 1))
                self.assertEqual(self.sql(f'SELECT COUNT(*) FROM {table} WHERE {ENTRY[table]}'), '2')
        self.assertEqual(self.sql("SELECT GROUP_CONCAT(adj_desc ORDER BY adj_desc) FROM teleplan_adj_codes WHERE adj_code='01'"),
                         'Local A,Local B')

    def test_a_code_differing_only_in_letter_case_counts_as_held(self):
        # The columns compare case-insensitively, as the lookups that read them do.
        self.sql("INSERT INTO teleplan_refusal_code (code,description) VALUES ('ad','Local wording')")
        self.sql(MIGRATION)
        self.assertEqual(self.sql("SELECT COUNT(*) FROM teleplan_refusal_code"), '698')
        self.assertEqual(self.sql("SELECT description FROM teleplan_refusal_code WHERE code='AD'"), 'Local wording')


if __name__ == '__main__':
    unittest.main()
