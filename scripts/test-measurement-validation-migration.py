#!/usr/bin/env python3
"""Check on disposable local MariaDB/MySQL schemas that seeded measurement types have the rule they mean.

measurementType.validation holds a validations.id without a foreign key, so a seed can name a rule
that does not exist; the next rule the application adds then takes that id. Covers
common/V1.0.59.125, which gives GAD7 and CRL a numeric rule, on both provinces' seed rows.

Requires CREATE DATABASE access. MYSQL_HOST must be local; MYSQL_USER defaults to root.
Credentials come from the client's option file or MYSQL_PWD.
"""
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
import os
from pathlib import Path
import re
import shutil
import subprocess
import unittest
import uuid

MIGRATIONS = Path(__file__).resolve().parents[1] / 'database/mysql/migration'
MIGRATION = next(MIGRATIONS.glob('common/V1.0.59.125__*.sql')).read_text()
BASELINE = (MIGRATIONS / 'common/V1__baseline_schema.sql').read_text()
# The earlier migrations that add or resolve a rule.
EARLIER = [next(MIGRATIONS.glob('common/V%s__*.sql' % version)).read_text() for version in ('1.0.32', '1.0.33')]
COLUMNS = 'name, regularExp, maxValue1, minValue, maxLength, minLength, isNumeric, isTrue, isDate'
# What the startup flowsheet import adds, in the order that gave these ids on a fresh install.
SOURCE_TEXT = "('CDS source text (no numeric inference)',NULL,NULL,NULL,NULL,NULL,NULL,NULL,NULL)"
YES = "('Yes','Yes',NULL,NULL,NULL,NULL,NULL,NULL,NULL)"
AT_LEAST_ZERO = "('Numeric Value greater than or equal to 0',NULL,0,0,0,0,1,0,0)"
ACTION_PLAN = "('Provided/Revised/Reviewed','Provided|Revised|Reviewed',NULL,NULL,NULL,NULL,NULL,NULL,NULL)"
STARTUP = (YES, AT_LEAST_ZERO, "('COPD Classification','Mild|Moderate|Severe',NULL,NULL,NULL,NULL,NULL,NULL,NULL)",
           "('Yes/Not Applicable','Yes|Not Applicable',NULL,NULL,NULL,NULL,NULL,NULL,NULL)", ACTION_PLAN)
DANGLING = ('SELECT t.type FROM measurementType t LEFT JOIN validations v ON v.id = t.validation '
            'WHERE v.id IS NULL ORDER BY t.type')


def definition(table):
    return re.search(r'CREATE TABLE `' + table + r'` \(.*?\n\)[^;]*;', BASELINE, re.S).group()


def seed(province, table):
    data = next((MIGRATIONS / province).glob('V1.0.2__*.sql')).read_text()
    return re.search(r'INSERT INTO `' + table + r'` VALUES\n.*?\);\n', data, re.S).group()


class MeasurementValidationMigration(unittest.TestCase):
    def setUp(self):
        host = os.environ.get('MYSQL_HOST', 'localhost')
        self.assertIn(host, ('localhost', '127.0.0.1', '::1'))
        client = shutil.which('mariadb') or shutil.which('mysql')
        self.assertIsNotNone(client, 'A MariaDB/MySQL client is required')
        self.command = [client, '-N', '-B', '--default-character-set=utf8mb4', '--host=' + host,
                        '--user=' + os.environ.get('MYSQL_USER', 'root')]

    def sql(self, statements, database=None):
        result = subprocess.run(self.command + ([database] if database else []), input=statements,
                                text=True, capture_output=True, timeout=120, check=False)
        self.assertEqual(result.returncode, 0, result.stderr)
        return result.stdout.strip()

    def installed(self, province, *rules):
        """A database with the seeded rows of a province, then the given rules in id order."""
        database = 'carlos_rule_test_' + uuid.uuid4().hex
        self.sql('CREATE DATABASE `' + database + '` CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci')
        self.addCleanup(lambda: self.sql('DROP DATABASE `' + database + '`'))
        self.sql('\n'.join([definition('validations'), definition('measurementType'),
                            seed(province, 'validations'), seed(province, 'measurementType')] + EARLIER), database)
        for rule in rules:
            self.sql('INSERT INTO validations (' + COLUMNS + ') VALUES ' + rule, database)
        return database

    def rule(self, database, measurement):
        return self.sql("SELECT CONCAT_WS('|', v.name, IFNULL(v.regularExp, ''), IFNULL(v.minValue, ''), "
                        "IFNULL(v.maxValue1, ''), IFNULL(v.isNumeric, '')) FROM measurementType t "
                        "JOIN validations v ON v.id = t.validation WHERE t.type = '" + measurement + "'", database)

    def rows(self, database, where='1=1'):
        return (self.sql('SELECT * FROM measurementType WHERE ' + where + ' ORDER BY id', database),
                self.sql('SELECT * FROM validations ORDER BY id', database))

    def assert_repaired(self, database):
        self.assertEqual(self.rule(database, 'GAD7'), 'Numeric Value: 0 to 21||0|21|1')
        self.assertEqual(self.rule(database, 'CRL'), 'Numeric Value greater than or equal to 0||0|0|1')
        self.assertEqual(self.sql(DANGLING, database), '')

    def test_every_seeded_type_has_a_rule_on_a_fresh_install(self):
        for province in ('on', 'bc'):
            with self.subTest(province=province):
                database = self.installed(province, SOURCE_TEXT)
                others = self.rows(database, "type NOT IN ('GAD7','CRL')")[0]
                self.assertEqual(self.sql(DANGLING, database), 'CRL\nGAD7')
                self.sql(MIGRATION, database)
                self.assert_repaired(database)
                self.assertEqual(self.rows(database, "type NOT IN ('GAD7','CRL')")[0], others)
                once = self.rows(database)
                self.sql(MIGRATION, database)
                self.assertEqual(self.rows(database), once)

    def test_an_install_whose_startup_took_the_ids_gets_the_numeric_rules(self):
        database = self.installed('on', SOURCE_TEXT, *STARTUP)
        self.assertEqual(self.rule(database, 'GAD7'), 'Yes|Yes|||')
        self.assertEqual(self.rule(database, 'CRL'), 'Provided/Revised/Reviewed|Provided|Revised|Reviewed|||')
        action_plan = self.rule(database, 'AACP')
        self.sql(MIGRATION, database)
        self.assert_repaired(database)
        self.assertEqual(self.rule(database, 'AACP'), action_plan)

    def test_a_rule_that_accepts_numbers_is_left_alone(self):
        """An adopted database can hold the rules the two ids came from, or a rule of its own."""
        own = "('Clinic score',NULL,27,0,NULL,NULL,1,NULL,NULL)"
        for rule in (AT_LEAST_ZERO, own):
            with self.subTest(rule=rule):
                database = self.installed('on', SOURCE_TEXT, rule, YES, YES, YES, rule)
                before = self.rows(database)
                self.sql(MIGRATION, database)
                self.assertEqual(self.rows(database), before)

    def test_an_existing_rule_with_the_same_definition_is_used(self):
        database = self.installed('on', SOURCE_TEXT, YES, "('GAD-7 total',NULL,21,0,0,0,1,0,0)")
        count = self.sql('SELECT COUNT(*) FROM validations', database)
        self.sql(MIGRATION, database)
        self.assertEqual(self.rule(database, 'GAD7'), 'GAD-7 total||0|21|1')
        self.assertEqual(self.sql('SELECT COUNT(*) FROM validations', database), count)

    def test_nothing_is_added_for_types_a_clinic_removed(self):
        database = self.installed('on', SOURCE_TEXT)
        self.sql("DELETE FROM measurementType WHERE type IN ('GAD7','CRL'); DELETE FROM validations WHERE id = 14",
                 database)
        before = self.rows(database)
        self.sql(MIGRATION, database)
        self.assertEqual(self.rows(database), before)

    def test_it_runs_under_the_collations_a_client_can_use(self):
        """A rule id that is not a number is a missing rule, not a conversion error in strict mode."""
        available = self.sql('SELECT collation_name FROM information_schema.collations')
        for collation in ('utf8mb4_general_ci', 'utf8mb4_unicode_ci', 'uca1400_ai_ci'):
            if collation not in available:
                continue
            with self.subTest(collation=collation):
                database = self.installed('bc', SOURCE_TEXT)
                self.sql("UPDATE measurementType SET validation = 'none' WHERE type = 'GAD7'; "
                         "UPDATE measurementType SET validation = '' WHERE type = 'CRL'", database)
                name = collation if collation.startswith('utf8mb4') else 'utf8mb4_' + collation
                self.sql("SET NAMES utf8mb4 COLLATE " + name + "; SET SESSION sql_mode = "
                         "'STRICT_TRANS_TABLES,NO_ZERO_IN_DATE,NO_ZERO_DATE,ERROR_FOR_DIVISION_BY_ZERO';\n"
                         + MIGRATION, database)
                self.assert_repaired(database)


if __name__ == '__main__':
    unittest.main()
