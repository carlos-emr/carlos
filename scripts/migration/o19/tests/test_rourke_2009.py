# SPDX-License-Identifier: AGPL-3.0-or-later
# Copyright (C) 2026 CARLOS Contributors
"""The 813-column BC form and the 1,227-column CARLOS form share 525 columns."""

import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import unittest
import uuid


ROOT = Path(__file__).resolve().parents[4]
MYSQL = ROOT / "database/mysql"
MIGRATION = (MYSQL / "migration/bc/V1.0.59.113__preserve_bc_rourke_2009_history.sql").read_text()
TABLE = "formRourke2009"


def columns(province="bc"):
    contract = json.loads((MYSQL / "schema-contract" / (province + ".json")).read_text())
    return [r for r in contract["schema"]["columns"] if r[0] == TABLE]


class TestRourke2009Map(unittest.TestCase):
    def test_both_editions_copy_null_flags_and_zero_dates_without_substitution(self):
        from carlos_ctl import o19etl
        schema = json.loads((ROOT / "debian/assets/o19-manifest/o19map_schema.json").read_text())
        flag = "p1_stoolUrine1wNotDiscussed"
        for province, count in (("on", 1227), ("bc", 1515)):
            with self.subTest(province=province):
                profile = schema if province == "on" else schema["PROFILES"][province]
                entry = profile["TABLES"][TABLE]
                self.assertEqual(entry["class"], "copy")
                self.assertEqual(entry["native_form"], "verbatim-v1")
                self.assertLessEqual(set(entry), {"class", "cols", "native_form", "charset_scan"})
                self.assertEqual(entry["cols"], profile["CARLOS_COLUMNS"][TABLE])
                self.assertEqual(len(set(entry["cols"])), count)
                self.assertEqual(set(entry["cols"]), {r[1] for r in columns(province)})
                self.assertIn(flag, profile["PRIMITIVE_COLUMNS"][TABLE])
                fields = {flag: {"primitive": True, "nullable": True, "type": "tinyint"},
                          "formCreated": {"nullable": True, "type": "date"}}
                for name in fields:
                    self.assertEqual(o19etl.written_expr(entry, name, fields), "s.`" + name + "`")

    def test_only_bc_combines_both_editions(self):
        schema = json.loads((ROOT / "debian/assets/o19-manifest/o19map_schema.json").read_text())
        self.assertGreaterEqual(schema["format"], 9)
        bc = schema["PROFILES"]["bc"]
        entry = bc["TABLES"][TABLE]
        original = schema["TABLES"][TABLE]["cols"]
        self.assertEqual(entry["cols"][:1227], original)
        # The entity scan still describes legacy JPA primitives. A verbatim
        # native history must leave absent answers NULL despite that metadata.
        from carlos_ctl import o19etl
        omitted = "p1_stoolUrine1wNotDiscussed"
        self.assertIn(omitted, bc["PRIMITIVE_COLUMNS"][TABLE])
        field = {"primitive": True, "nullable": True, "type": "tinyint", "default": None}
        effective = dict(entry, cols=[col for col in entry["cols"] if col != omitted])
        self.assertEqual(o19etl.primitive_supplied_columns(effective, {omitted: field}), [])
        # Original BC-only columns from oscaremr/oscar stable b425be066fa1,
        # database/mysql/rourke2009_from_oscarinit_bc.sql minus the CARLOS set.
        additions = [r for r in columns() if r[-1] > 1227]
        self.assertEqual(len(additions), 288)
        names = "|".join(sorted(r[1] for r in additions))
        self.assertEqual(hashlib.sha256(names.encode()).hexdigest(),
                         "e64ca980c9e541d45a3131816842a55bbbcb20e2c38199c921672944f0069061")
        for _, name, *shape, position in additions:
            self.assertEqual(shape, ["tinyint(1)", "YES", "NULL", "", None, None, None], name)

    def test_upgrade_guard_describes_the_existing_1227_columns(self):
        original = sorted((r for r in columns() if r[-1] <= 1227), key=lambda r: r[1])
        self.assertEqual(len(original), 1227)
        keys = {"ID": "PRI", "demographic_no": "MUL"}
        shape = "|".join(":".join((r[1], r[2], r[3], r[4] if r[4] is not None else "<null>",
                                   r[5], keys.get(r[1], ""), r[7] or "-")) for r in original)
        self.assertIn("IF shape = '" + hashlib.sha256(shape.encode()).hexdigest() + "'", MIGRATION)


@unittest.skipUnless(os.environ.get("CARLOS_TEST_O19_REFERENCE_BC_DB")
                     and os.environ.get("CARLOS_TEST_MARIADB_SOCKET"),
                     "requires a disposable migrated BC reference database")
class TestRourke2009Upgrade(unittest.TestCase):
    def test_only_the_unmodified_previous_target_is_extended(self):
        reference = os.environ["CARLOS_TEST_O19_REFERENCE_BC_DB"]
        self.assertRegex(reference, r"^[A-Za-z0-9_]+$")
        client = ["mariadb", "--no-defaults", "--user=" + os.environ.get("CARLOS_TEST_MARIADB_USER", "root"),
                  "--batch", "--skip-column-names", "--socket=" + os.environ["CARLOS_TEST_MARIADB_SOCKET"]]
        added = re.findall(r"ADD COLUMN `(\w+)`", MIGRATION)
        self.assertEqual(len(added), 288)
        for kind, engine, tweak, expected in (
            ("upgrade", "MyISAM", "", 1515),
            ("upgrade", "Aria", "", 1515),
            ("shorter table", "MyISAM", "DROP COLUMN p1_2ndhandsmoke", 1226),
            ("changed type", "MyISAM", "MODIFY COLUMN p1_2ndhandsmoke INT", 1227),
            ("unexpected extension", "MyISAM", "ADD COLUMN local_field INT", 1228),
            ("conflicting flag", "MyISAM", "ADD COLUMN p1_stoolUrine1wNo CHAR(1)", 1228),
        ):
            with self.subTest(kind=kind, engine=engine):
                db = "o19_rourke_" + uuid.uuid4().hex
                subprocess.run(client, input=f"CREATE DATABASE `{db}`;", text=True, check=True)
                try:
                    setup = (
                        f"CREATE TABLE {TABLE} LIKE `{reference}`.{TABLE};\n"
                        f"ALTER TABLE {TABLE} ENGINE={engine}, "
                        + ", ".join(f"DROP COLUMN `{name}`" for name in added) + ";\n"
                        + (f"ALTER TABLE {TABLE} {tweak};\n" if tweak else "")
                        + f"INSERT INTO {TABLE} (ID,demographic_no,c_birthRemarks) VALUES (1,7,'test');\n"
                        + "SET group_concat_max_len=1000;\n"
                    )
                    verify = (
                        f"SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() "
                        f"AND table_name='{TABLE}';\n"
                        f"SELECT c_birthRemarks,@@group_concat_max_len FROM {TABLE} WHERE ID=1;\n"
                    )
                    if expected == 1515:
                        verify += "SELECT " + " AND ".join(f"`{name}` IS NULL" for name in added) + f" FROM {TABLE};"
                    capture = subprocess.run(client + [db], input=setup + MIGRATION + MIGRATION + verify,
                                             capture_output=True, text=True, check=True)
                    self.assertEqual(capture.stdout.splitlines(),
                                     [str(expected), "test\t1000"] + (["1"] if expected == 1515 else []))
                finally:
                    subprocess.run(client, input=f"DROP DATABASE `{db}`;", text=True, check=True)
