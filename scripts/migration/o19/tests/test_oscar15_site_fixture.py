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
        self.assertIn("CREATE DATABASE `fixture_db` DEFAULT CHARACTER SET latin1;",
                      ddl)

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
                self.assertEqual(column["source_type"],
                                 self.declared[(table, column["source_column"])], name)
        self.assertEqual(counts, {"adaptive": 13, "needs-ruling": 5,
                                  "dropped": 13, "absent": 4})


if __name__ == "__main__":
    unittest.main()
