# SPDX-License-Identifier: AGPL-3.0-or-later
# Copyright (C) 2026 CARLOS Contributors
"""The BC billing reference seed (bc/V1.0.59.70, issue #6997) and the import.

A fresh BC install used to leave eight billing reference lists empty, so the
OSCAR 19 import copied a clinic's rows into empty tables. Seeding them changes
what the import finds on its target twice over: the stock-deploy gate (P0)
counts the rows, and an id-intact copy on top of them collides. These cases
run the pinned importer against a real Flyway-built BC database and prove both
ends: the fresh install is exactly the counted seed, and the import leaves a
clinic with its own lists, as it did before the seed existed.

Set CARLOS_TEST_MARIADB_SOCKET and CARLOS_TEST_O19_REFERENCE_BC_DB (a database
migrated from database/mysql/migration/common + bc) to run them.
"""

import os
import shutil
import subprocess
import tempfile
from types import SimpleNamespace
from unittest import TestCase, skipUnless
import uuid

from carlos_ctl import o19etl, o19import, o19map_schema

#: The lists the migration seeds, with the rows a fresh BC install holds.
SEEDED = {
    "billingstatus_types": 16,
    "billingtypes": 4,
    "billing_msp_servicecode_times": 47,
    "billing_service_code_conditions": 8,
    "billing_cdm_service_codes": 3,
    "ctl_billingservice_age_rules": 149,
    "teleplan_adj_codes": 70,
    "teleplan_refusal_code": 698,
}

#: A clinic's own rows, as an OSCAR 19 dump would carry them. Each list reuses
#: a key the seed holds (the surrogate id 1, or a status / bill type code)
#: with the clinic's own value, and adds a row the seed does not have.
CLINIC_ROWS = {
    "billingstatus_types": "('R','LOCALREJ','Clinic wording',1),('Q','LOCAL','Clinic status',2)",
    "billingtypes": "('MSP',9),('LOCAL',10)",
    "billing_msp_servicecode_times": "(1,'00112',1),(900,'LOCAL',0)",
    "billing_service_code_conditions": "(1,'14050','13050',7),(900,'LOCAL','13050',0)",
    "billing_cdm_service_codes": "(1,'401','LOCAL'),(900,'250','14050')",
    "ctl_billingservice_age_rules": "(1,2,3,'00010'),(900,0,18,'LOCAL')",
    "teleplan_adj_codes": "(1,'01','Clinic wording'),(900,'ZY','Clinic code')",
    "teleplan_refusal_code": "(1,'*A','Clinic wording'),(900,'~~','Clinic code')",
}


@skipUnless(os.environ.get("CARLOS_TEST_O19_REFERENCE_BC_DB")
            and os.environ.get("CARLOS_TEST_MARIADB_SOCKET")
            and shutil.which("mariadb"),
            "requires a disposable migrated BC reference database")
class TestBcBillingReferenceSeedImport(TestCase):
    def setUp(self):
        self.reference = os.environ["CARLOS_TEST_O19_REFERENCE_BC_DB"]
        self.assertRegex(self.reference, r"^[A-Za-z0-9_]+$")
        self.base = ["mariadb", "--no-defaults", "--protocol=socket", "--user=root",
                     "--socket=" + os.environ["CARLOS_TEST_MARIADB_SOCKET"]]
        self.profile = o19map_schema.PROFILES["bc"]

    def plain(self, sql):
        done = subprocess.run(self.base + ["--batch", "--skip-column-names"],
                              input=sql, text=True, capture_output=True, timeout=60)
        self.assertEqual(done.returncode, 0, done.stderr)
        return o19import.batch_rows(done.stdout)

    def live_counts(self, schema):
        return {table: int(self.plain("SELECT COUNT(*) FROM `{0}`.`{1}`".format(schema, table))[0][0])
                for table in SEEDED}

    def bind_bc(self):
        """The gate reads the bound profile; put the default back afterwards."""
        default = o19map_schema._DEFAULT_PROFILE["O19_PROFILE"]
        self.addCleanup(o19map_schema.bind, default)
        self.assertEqual(o19map_schema.bind("bc"), "bc")

    def test_a_fresh_bc_install_holds_exactly_the_seed_the_manifest_counts(self):
        """An empty list here is the regression; a miscount would refuse every BC import."""
        live = self.live_counts(self.reference)
        for table, rows in SEEDED.items():
            with self.subTest(table=table):
                self.assertEqual(live[table], rows)
                self.assertEqual(self.profile["SEED_ROW_COUNTS"].get(table), rows)

    def test_the_stock_deploy_gate_accepts_the_fresh_install_and_still_catches_a_used_list(self):
        self.bind_bc()
        live = self.live_counts(self.reference)
        self.assertEqual(o19import.pristine_violations(live), [])
        # one clinic-entered row, or one deleted, is no longer a stock deploy
        for delta in (1, -1):
            used = dict(live, teleplan_adj_codes=live["teleplan_adj_codes"] + delta)
            violations = o19import.pristine_violations(used)
            self.assertEqual(len(violations), 1, violations)
            self.assertTrue(violations[0].startswith("teleplan_adj_codes: "), violations)
        # and without the seed's count in the manifest the same install was refused
        uncounted = dict(o19map_schema.SEED_ROW_COUNTS)
        for table in SEEDED:
            uncounted.pop(table)
        saved = o19map_schema.SEED_ROW_COUNTS
        o19map_schema.SEED_ROW_COUNTS = uncounted
        try:
            self.assertEqual(len(o19import.pristine_violations(live)), len(SEEDED))
        finally:
            o19map_schema.SEED_ROW_COUNTS = saved

    def test_the_import_replaces_the_seed_with_the_clinics_own_rows(self):
        """Run the importer's copy of each list from a clinic dump onto the seeded target."""
        prefix = "carlos_bc_seed_test_" + uuid.uuid4().hex
        src, dst = prefix + "_src", prefix + "_dst"
        for schema in (src, dst):
            self.plain("CREATE DATABASE `{0}` CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci".format(schema))
            self.addCleanup(self.plain, "DROP DATABASE `{0}`".format(schema))
        for table, rows in CLINIC_ROWS.items():
            # the target as Flyway built it, seed included; the source as the clinic kept it
            self.plain("CREATE TABLE `{1}`.`{2}` LIKE `{0}`.`{2}`; "
                       "INSERT INTO `{1}`.`{2}` SELECT * FROM `{0}`.`{2}`; "
                       "CREATE TABLE `{3}`.`{2}` LIKE `{0}`.`{2}`; "
                       "INSERT INTO `{3}`.`{2}` VALUES {4}".format(self.reference, dst, table, src, rows))
        self.assertEqual(self.live_counts(dst), SEEDED)
        ledger = tempfile.TemporaryDirectory(prefix="bc-seed-test-")
        self.addCleanup(ledger.cleanup)
        states = {table: {} for table in SEEDED}
        run = SimpleNamespace(
            query=o19import.make_etl_query(self.base, statement_timeout=30),
            plain=self.plain, src=src, dst=dst, arch=dst,
            state_dir=ledger.name, progress={"tables": states},
            counts={"copy": 0}, seed_group=set(), admin_user="unused", admin_pn=None)
        run.src_info = o19etl.introspect_columns(self.plain, src)
        columns = o19etl.introspect_columns(self.plain, dst)
        for table in SEEDED:
            entry = self.profile["TABLES"][table]
            with self.subTest(table=table):
                self.assertEqual(entry["class"], "copy")
                o19etl.etl_copy_table(run, table, entry, states[table], columns[table], set())
                self.assertTrue(states[table]["done"])
                order = "1" if table in ("billingstatus_types", "billingtypes") else "id"
                select = "SELECT * FROM `{0}`.`{1}` ORDER BY {2}"
                self.assertEqual(self.plain(select.format(dst, table, order)),
                                 self.plain(select.format(src, table, order)))
        self.assertEqual(run.counts["copy"], len(SEEDED))
        self.assertEqual(self.live_counts(dst), {table: 2 for table in SEEDED})

    def test_the_same_copy_without_the_ruling_collides_with_the_seed(self):
        """What a plain copy does on the seeded target: the reason for replace_seed."""
        prefix = "carlos_bc_seed_test_" + uuid.uuid4().hex
        src, dst = prefix + "_src", prefix + "_dst"
        table = "teleplan_adj_codes"
        for schema in (src, dst):
            self.plain("CREATE DATABASE `{0}` CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci".format(schema))
            self.addCleanup(self.plain, "DROP DATABASE `{0}`".format(schema))
        self.plain("CREATE TABLE `{1}`.`{2}` LIKE `{0}`.`{2}`; "
                   "INSERT INTO `{1}`.`{2}` SELECT * FROM `{0}`.`{2}`; "
                   "CREATE TABLE `{3}`.`{2}` LIKE `{0}`.`{2}`; "
                   "INSERT INTO `{3}`.`{2}` VALUES {4}".format(self.reference, dst, table, src, CLINIC_ROWS[table]))
        ledger = tempfile.TemporaryDirectory(prefix="bc-seed-test-")
        self.addCleanup(ledger.cleanup)
        state = {}
        run = SimpleNamespace(
            query=o19import.make_etl_query(self.base, statement_timeout=30),
            plain=self.plain, src=src, dst=dst, arch=dst,
            state_dir=ledger.name, progress={"tables": {table: state}},
            counts={"copy": 0}, seed_group=set(), admin_user="unused", admin_pn=None)
        run.src_info = o19etl.introspect_columns(self.plain, src)
        columns = o19etl.introspect_columns(self.plain, dst)
        entry = dict(self.profile["TABLES"][table])
        entry.pop("replace_seed")
        with self.assertRaises(o19etl.QueryError) as raised:
            o19etl.etl_copy_table(run, table, entry, state, columns[table], set())
        self.assertIn("1062", str(raised.exception))
        self.assertFalse(state.get("done", False))
