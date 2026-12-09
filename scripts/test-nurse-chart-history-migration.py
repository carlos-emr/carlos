#!/usr/bin/env python3
"""Verify common/V1.0.59.71 (nurses read the chart history sections) on disposable local MariaDB/MySQL schemas.

Requires CREATE DATABASE access. MYSQL_HOST must be local; MYSQL_USER defaults
to root. Credentials come from the client's option file or MYSQL_PWD.
"""
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later
import os
from pathlib import Path
import re
import shutil
import subprocess
import unittest
import uuid

ROOT = Path(__file__).resolve().parents[1] / 'database/mysql/migration'
MIGRATION = (ROOT / 'common/V1.0.59.71__nurses_read_chart_history_sections.sql').read_text()
BASELINE = (ROOT / 'common/V1__baseline_schema.sql').read_text()
SECTIONS = ('_newCasemgmt.familyHistory', '_newCasemgmt.medicalHistory',
            '_newCasemgmt.otherMeds', '_newCasemgmt.riskFactors')
NURSE_ROLES = ('Nurse Manager', 'RN', 'RPN', 'nurse')
# The roles both province seeds carry, plus the doctor and admin grants OSCAR seeded for these objects.
SEED_ROLES = ('admin', 'doctor', 'receptionist', 'Housing Worker') + NURSE_ROLES


class NurseChartHistoryMigration(unittest.TestCase):
    def setUp(self):
        host = os.environ.get('MYSQL_HOST', 'localhost')
        self.assertIn(host, ('localhost', '127.0.0.1', '::1'))
        client = shutil.which('mariadb') or shutil.which('mysql')
        self.assertIsNotNone(client, 'A MariaDB/MySQL client is required')
        self.command = [client, '-N', '-B', '--default-character-set=utf8mb4',
                        '--host=' + host, '--user=' + os.environ.get('MYSQL_USER', 'root')]
        self.database = 'carlos_nurse_history_test_' + uuid.uuid4().hex
        self.sql('CREATE DATABASE `' + self.database + '`', database=False)
        self.addCleanup(lambda: self.sql('DROP DATABASE `' + self.database + '`', database=False))
        # The two tables exactly as the genesis baseline defines them (collation included: role
        # names compare case-insensitively, which the spelling test depends on).
        for table in ('secRole', 'secObjPrivilege'):
            definition = re.search(r'CREATE TABLE `' + table + r'` \(.*?\n\) ENGINE=[^;]*;', BASELINE, re.S)
            self.assertIsNotNone(definition, table)
            self.sql(definition[0])

    def sql(self, statement, *, database=True):
        result = subprocess.run(self.command + ([self.database] if database else []),
                                input="SET SESSION sql_mode='STRICT_ALL_TABLES';\n" + statement,
                                capture_output=True, text=True, timeout=60)
        self.assertEqual(result.returncode, 0, result.stderr)
        return result.stdout.rstrip('\n')

    def seed(self, roles=SEED_ROLES):
        self.sql('INSERT INTO secRole (role_name, description) VALUES '
                 + ','.join(f"('{role}','{role}')" for role in roles))
        self.sql('INSERT INTO secObjPrivilege (roleUserGroup, objectName, privilege, priority, provider_no) VALUES '
                 + ','.join(f"('{role}','{section}','x',0,'999998')"
                            for role in ('admin', 'doctor') if role in roles for section in SECTIONS))

    def rows(self):
        return self.sql('SELECT roleUserGroup, objectName, privilege, priority, COALESCE(provider_no, \'NULL\') '
                        'FROM secObjPrivilege ORDER BY BINARY roleUserGroup, objectName').splitlines()

    def test_fresh_install_grants_read_on_the_four_sections_to_each_nurse_role_only(self):
        self.seed()
        before = self.rows()
        self.sql(MIGRATION)
        added = sorted(set(self.rows()) - set(before))
        self.assertEqual(added, sorted(f'{role}\t{section}\tr\t0\tNULL'
                                       for role in NURSE_ROLES for section in SECTIONS))
        # Doctor and admin keep their own rows; roles that are not nurses get nothing.
        self.assertTrue(set(before).issubset(self.rows()))
        self.assertEqual(self.sql("SELECT COUNT(*) FROM secObjPrivilege WHERE roleUserGroup IN "
                                  "('receptionist','Housing Worker')"), '0')

    def test_a_rerun_changes_nothing(self):
        self.seed()
        self.sql(MIGRATION)
        after = self.rows()
        self.sql(MIGRATION)
        self.assertEqual(self.rows(), after)

    def test_a_row_the_clinic_already_holds_for_a_nurse_role_and_section_is_kept(self):
        self.seed()
        # A clinic that denied Medical History to nurses and gave RN full rights on Other Meds.
        self.sql("INSERT INTO secObjPrivilege VALUES ('nurse','_newCasemgmt.medicalHistory','o',0,'999998'),"
                 "('RN','_newCasemgmt.otherMeds','x',1,NULL)")
        self.sql(MIGRATION)
        self.assertEqual(self.sql("SELECT privilege, priority, provider_no FROM secObjPrivilege "
                                  "WHERE roleUserGroup='nurse' AND objectName='_newCasemgmt.medicalHistory'"),
                         'o\t0\t999998')
        self.assertEqual(self.sql("SELECT privilege, priority FROM secObjPrivilege "
                                  "WHERE roleUserGroup='RN' AND objectName='_newCasemgmt.otherMeds'"), 'x\t1')
        self.assertEqual(self.sql("SELECT COUNT(*) FROM secObjPrivilege WHERE privilege='r'"), '14')

    def test_the_grant_carries_the_clinics_own_spelling_of_the_role(self):
        # The application matches role names exactly; a grant spelled 'nurse' would give a 'Nurse' login nothing.
        self.seed(('admin', 'doctor', 'Nurse', 'rpn'))
        self.sql(MIGRATION)
        self.assertEqual(self.sql("SELECT DISTINCT BINARY roleUserGroup FROM secObjPrivilege WHERE privilege='r' "
                                  "ORDER BY 1"), 'Nurse\nrpn')
        self.assertEqual(self.sql("SELECT COUNT(*) FROM secObjPrivilege WHERE privilege='r'"), '8')

    def test_a_clinic_without_nurse_roles_gets_no_rows(self):
        self.seed(('admin', 'doctor', 'receptionist'))
        before = self.rows()
        self.sql(MIGRATION)
        self.assertEqual(self.rows(), before)


if __name__ == '__main__':
    unittest.main()
