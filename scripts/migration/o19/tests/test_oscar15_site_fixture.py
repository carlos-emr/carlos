# SPDX-License-Identifier: AGPL-3.0-only
# Copyright (C) 2026 CARLOS Contributors
"""The OSCAR 15 site schema export and the results recorded from it agree.

fixtures/oscar15-site holds one clinic's schema export and the outputs
carlos-ctl recorded over an empty copy of it (expected/). Repeating that run
needs MariaDB and is done by the directory's reproduce.py --check. These
tests need no database: they pin the export's shape, the DDL reproduce.py
builds from it, and that expected/ was recorded from this export, so a
damaged or hand-edited file is caught here and not in a later
troubleshooting session.

Run (from the repository root):
    python3 -m unittest scripts.migration.o19.tests.test_oscar15_site_fixture
"""

import importlib.util
import json
import re
import unittest
from pathlib import Path

SITE = Path(__file__).resolve().parents[1] / "fixtures" / "oscar15-site"


def load_reproduce():
    spec = importlib.util.spec_from_file_location("oscar15_site_reproduce",
                                                  SITE / "reproduce.py")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


class TestOscar15SiteFixture(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.reproduce = load_reproduce()
        cls.columns = cls.reproduce.read_tsv(SITE / "columns.tsv")
        cls.indexes = cls.reproduce.read_tsv(SITE / "indexes.tsv")
        cls.foreign_keys = cls.reproduce.read_tsv(SITE / "foreign_keys.tsv")
        cls.declared = {(c["TABLE_NAME"], c["COLUMN_NAME"]): c["COLUMN_TYPE"]
                        for c in cls.columns}

    def test_the_export_has_the_size_the_readme_gives_for_the_workbook(self):
        self.assertEqual(len(self.columns), 15899)
        self.assertEqual(len({c["TABLE_NAME"] for c in self.columns}), 524)
        self.assertEqual(len(self.indexes), 986)
        self.assertEqual(len(self.foreign_keys), 32)
        self.assertEqual(len(self.declared), len(self.columns),
                         "a table names the same column twice")

    def test_every_index_and_foreign_key_names_an_exported_column(self):
        for row in self.indexes:
            self.assertIn((row["TABLE_NAME"], row["COLUMN_NAME"]), self.declared)
        for row in self.foreign_keys:
            self.assertIn((row["TABLE_NAME"], row["COLUMN_NAME"]), self.declared)
            self.assertIn((row["REFERENCED_TABLE_NAME"],
                           row["REFERENCED_COLUMN_NAME"]), self.declared)

    def test_the_rebuilt_schema_creates_every_table_with_its_primary_key(self):
        ddl, tables, columns = self.reproduce.schema_ddl("fixture_db")
        self.assertEqual((tables, columns), (524, 15899))
        self.assertEqual(len(re.findall(r"^CREATE TABLE ", ddl, re.MULTILINE)), 524)
        keyed = {row["TABLE_NAME"] for row in self.indexes
                 if row["INDEX_NAME"] == "PRIMARY"}
        self.assertEqual(len(re.findall(r"^  PRIMARY KEY \(", ddl, re.MULTILINE)),
                         len(keyed | {c["TABLE_NAME"] for c in self.columns
                                      if c["COLUMN_KEY"] == "PRI"}))
        # the DDL fills a database the caller created, and creates none:
        # reproduce.py drops only a database its own run created
        self.assertTrue(ddl.startswith("USE `fixture_db`;\n"))
        self.assertNotIn("CREATE DATABASE", ddl)

    def test_a_declaration_outside_the_grammar_never_reaches_the_ddl(self):
        accepted = self.reproduce.COLUMN_TYPE_RE
        for declared in ("int(11)", "int(10) unsigned zerofill",
                         "varchar(255)", "decimal(10,2)", "longtext",
                         "enum('Y','N')", "set('a','it''s','back\\\\slash')"):
            self.assertTrue(accepted.fullmatch(declared), declared)
        for declared in ("int(11); DROP DATABASE mysql", "int(11) -- x",
                         "varchar(20) DEFAULT 'x'", "enum('a')) ENGINE=x",
                         "enum('a\nb')", "geometry", ""):
            self.assertIsNone(accepted.fullmatch(declared), declared)
        row = {"TABLE_NAME": "t", "COLUMN_NAME": "c", "IS_NULLABLE": "YES",
               "EXTRA": "", "COLUMN_TYPE": "int(1); DROP TABLE t"}
        with self.assertRaises(SystemExit):
            self.reproduce.column_line(row)

    def test_client_arguments_put_option_files_first_and_refuse_passwords(self):
        args = type("Args", (), {"socket": "/s.sock", "user": "root",
                                 "mysql_arg": ["--protocol=socket",
                                               "--defaults-extra-file=/c.cnf"]})
        self.assertEqual(self.reproduce.client_args(args), [
            "--defaults-extra-file=/c.cnf", "--socket=/s.sock", "--user=root",
            "--protocol=socket"])
        refused = self.reproduce.refused_client_arg
        for given in (["-p"], ["--password"], ["--pass"], ["-psecret"],
                      ["--password=secret"], ["--passw=secret"]):
            shape = refused(given)
            self.assertIsNotNone(shape, given)
            self.assertNotIn("secret", shape)
        for given in (["--port=3307"], ["--pager=less"], ["--protocol=tcp"],
                      ["--defaults-extra-file=/c.cnf"], ["-uroot"], []):
            self.assertIsNone(refused(given), given)

    def test_a_run_never_writes_into_expected(self):
        under, expected = self.reproduce.under, self.reproduce.EXPECTED
        self.assertTrue(under(expected, expected))
        self.assertTrue(under(expected / "run", expected))
        self.assertTrue(under(expected / ".." / "expected", expected))
        self.assertFalse(under(expected.parent / "expected-run", expected))
        self.assertTrue(self.reproduce.DATABASE_RE.fullmatch("carlos_o15_x1"))
        self.assertIsNone(self.reproduce.DATABASE_RE.fullmatch("x`; DROP"))

    def test_the_recorded_ledger_was_built_from_this_export(self):
        ledger = json.loads((SITE / "expected" / "adaptation-ledger.json").read_text())
        self.assertEqual({t["table"] for t in ledger["tables"]},
                         {c["TABLE_NAME"] for c in self.columns})
        decided = [(t["table"], c) for t in ledger["tables"]
                   for c in t.get("columns", [])]
        counts = {}
        for table, column in decided:
            counts[column["decision"]] = counts.get(column["decision"], 0) + 1
            name = "{}.{}".format(table, column["column"])
            if column["decision"] == "absent":
                self.assertNotIn((table, column["column"]), self.declared, name)
                continue
            self.assertIn((table, column.get("source_column", column["column"])),
                          self.declared, name)
            if "source_type" in column:
                # an adaptive row names the dump's spelling apart from
                # CARLOS's; any other row's column IS the dump's
                source = column.get("source_column", column["column"])
                self.assertEqual(column["source_type"],
                                 self.declared[(table, source)], name)
        self.assertEqual(counts, {"adaptive": 11, "needs-ruling": 7,
                                  "dropped": 13, "absent": 4})


if __name__ == "__main__":
    unittest.main()
