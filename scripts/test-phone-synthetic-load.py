#!/usr/bin/env python3
# SPDX-License-Identifier: AGPL-3.0-or-later
# Copyright (C) 2026 CARLOS Contributors
"""Run with python3 scripts/test-phone-synthetic-load.py.

For the native test also set CARLOS_TEST_PHONE_TEMPLATE, CARLOS_TEST_MARIADB_PORT,
CARLOS_TEST_MARIADB_USER and CARLOS_TEST_MARIADB_PASSWORD on a local disposable server.
"""
import os
from pathlib import Path
import runpy
import unittest
from unittest.mock import Mock, patch

loader = runpy.run_path(str(Path(__file__).with_name("phone-synthetic-load.py")))
create = loader["create_fixture"]
client = loader["client"]
tables = loader["TABLES"]


class PhoneSyntheticLoadTest(unittest.TestCase):
    def test_reject_invalid_templates_and_counts_before_connecting(self):
        query = Mock()
        for template in ("clinic", "carlos_test_", "carlos_test_bad.name", "carlos_test_bad`", "carlos_test_" + "x" * 53):
            with self.subTest(template=template), self.assertRaises(ValueError):
                create(query, template, 10000)
        for count in (4999, 15001, "5000", 5000.5):
            with self.subTest(count=count), self.assertRaises(ValueError):
                create(query, "carlos_test_empty", count)
        query.assert_not_called()

    def test_loopback_only_and_no_password_on_command_line(self):
        with patch("subprocess.run", return_value=Mock(stdout="ok", returncode=0)) as run:
            client(3355, "tester", "test-password")("SELECT 1;")
            command = run.call_args.args[0]
            self.assertEqual(command[:4], ["mariadb", "--no-defaults", "--protocol=TCP", "--host=127.0.0.1"])
            self.assertIn("--port=3355", command)
            self.assertNotIn("test-password", " ".join(command))
            self.assertEqual(run.call_args.kwargs["env"]["MYSQL_PWD"], "test-password")

    def test_require_mariadb_and_all_table_definitions_before_creating(self):
        for replies in (["8.4.0"], ["11.4-MariaDB", "demographic\ndemographicExt"]):
            query = Mock(side_effect=replies)
            with self.assertRaises(ValueError):
                create(query, "carlos_test_flyway", 10000)
            self.assertTrue(all(call.args[0].startswith("SELECT ") for call in query.call_args_list))

    def test_never_continue_if_schema_creation_failed(self):
        query = Mock(side_effect=["11.4-MariaDB", "\n".join(tables), RuntimeError("already exists")])
        with self.assertRaisesRegex(RuntimeError, "already exists"):
            create(query, "carlos_test_flyway", 10000)
        self.assertEqual(query.call_count, 3)
        self.assertRegex(query.call_args.args[0], r"^CREATE DATABASE `carlos_test_phone_[a-f0-9]{32}`")

    def test_repeatable_data_without_copying_rows_or_reusing_the_destination(self):
        names = set()
        for count in (5000, 10000, 15000):
            totals = [count, count // 10, count // 4, count // 5]
            query = Mock(side_effect=["11.4-MariaDB", "\n".join(tables), "", "\t".join(map(str, totals))])
            result = create(query, "carlos_test_flyway", count)
            names.add(result["database"])
            sql = query.call_args.args[0]
            self.assertIn(f"USE `{result['database']}`;", sql)
            self.assertEqual(sql.count(f"FROM seq_1_to_{count}"), 2)
            self.assertEqual(sql.count("LIKE `carlos_test_flyway`."), len(tables))
            self.assertNotIn("FROM `carlos_test_flyway`", sql)
            self.assertNotRegex(sql, r"(?i)\b(DROP|DELETE|TRUNCATE|REPLACE)\b")
        self.assertEqual(len(names), 3)

    @unittest.skipUnless(os.environ.get("CARLOS_TEST_PHONE_TEMPLATE"), "no local MariaDB template requested")
    def test_native_counts_and_empty_archive(self):
        query = client(int(os.environ["CARLOS_TEST_MARIADB_PORT"]), os.environ["CARLOS_TEST_MARIADB_USER"],
                       os.environ["CARLOS_TEST_MARIADB_PASSWORD"])
        result = create(query, os.environ["CARLOS_TEST_PHONE_TEMPLATE"], 5001)
        name = result["database"]
        self.assertRegex(name, r"^carlos_test_phone_[a-f0-9]{32}$")
        self.addCleanup(query, f"DROP DATABASE `{name}`;")
        self.assertEqual(result, dict(database=name, patients=5001, marked=500, extensions=1250,
                                      notes=1000, tables=20))
        counts = query(f"USE `{name}`; SELECT COUNT(*) FROM demographic; SELECT COUNT(*) FROM demographicExt;"
                       " SELECT COUNT(*) FROM phone_number_original; SELECT COUNT(*) FROM provider;")
        self.assertEqual(counts.splitlines(), ["5001", "5001", "0", "0"])


if __name__ == "__main__":
    unittest.main()
