# Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
# SPDX-License-Identifier: AGPL-3.0-only
"""Check the detached CDS binding without a database or licensed package."""

import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from cds import (APPEND, CHECK, GUARD, JAVA, KIT, PATCH, PROFILE, PROFILES, TEST, bind_partition,
                 catalogue, contract, stage_rehearsal)
from fixture import ARCHIVE, CONTRACT, HEADER, TABLES, VIEW, schema
from prepare import PILOT, digest, regular


class PartitionCdsTest(unittest.TestCase):
    def test_reviewed_sources_are_pinned(self):
        self.assertEqual(PATCH, digest(regular(KIT / "cds-wiring.patch")))
        self.assertEqual(CHECK, digest(regular(KIT / "cds" / TEST.name)))
        guard = regular(KIT / "cds" / JAVA.name)
        self.assertEqual(GUARD, digest(guard))
        self.assertIn(PILOT.encode(), guard)
        self.assertEqual(APPEND, digest(regular(KIT / "cds/append-fixture.sql")))

    def test_append_uses_the_allocated_id_for_all_guides_and_the_receipt(self):
        sql = regular(KIT / "cds/append-fixture.sql").decode()
        self.assertIn("INSERT INTO native_rourke2009(demographic_no,", sql)
        self.assertIn("SET revision_id = LAST_INSERT_ID()", sql)
        self.assertIn("AUTO_INCREMENT BETWEEN 734018 AND revision_id", sql)
        self.assertEqual(4, sql.count("VALUES(revision_id"))
        self.assertIn("SELECT native_table,demographic_no,revision_id,", sql)

    def test_unreviewed_archive_refused_before_touching_assembly(self):
        for name in (*PROFILES, "other"):
            with self.assertRaisesRegex(ValueError, "Unreviewed archive"):
                bind_partition(Path("missing"), name, b"{}")

    def test_guide_and_historical_columns_are_lossless(self):
        fields = schema(regular(KIT / "overlay" / CONTRACT))
        original = json.dumps({"format": 2, "province": "on", "schema": {
            "columns": [[VIEW], ["other"]], "tables": [[VIEW, "Aria"], ["other", "InnoDB"]],
            "keys": [[VIEW, "PRIMARY"]]}}).encode()
        source = {"engine": "MyISAM", "columns": [
            ["ID", "int(10)", False, "PRI", None, "auto_increment", None, None],
            ["source_only", "text", True, "", None, "", "latin1", "latin1_swedish_ci"]]}
        descriptor = json.loads(contract(original, "on", source, fields))
        self.assertEqual(digest(original), descriptor["parentSha256"])
        result = descriptor["schema"]
        self.assertEqual({("other", "InnoDB"), (PROFILE, "InnoDB"), (ARCHIVE, "MyISAM"),
                          *((name, "InnoDB") for name in TABLES)}, set(map(tuple, result["tables"])))
        columns = result["columns"]
        self.assertEqual(["ID", "source_only"], [c[1] for c in columns if c[0] == ARCHIVE])
        self.assertEqual(["latin1", "latin1_swedish_ci"],
                         next(c[6:8] for c in columns if c[0] == ARCHIVE and c[1] == "source_only"))
        mounted = [c[1] for c in columns if c[0] in TABLES]
        self.assertCountEqual([*fields, "ID", "ID", "ID", "ID"], mounted)
        self.assertEqual(6, sum(c[0] == PROFILE for c in columns))
        for i, table in enumerate(TABLES):
            self.assertIn([table, "PRIMARY", 1, "ID", None, None, None], result["keys"])
            if i:
                self.assertTrue(all(c[1] == "ID" or c[1].startswith(f"p{i}_")
                                    for c in columns if c[0] == table))
        with self.assertRaisesRegex(ValueError, "Unexpected CDS source"):
            contract(original, "bc", source, fields)

    def test_all_patient_data_in_reports_with_no_direct_guide_ownership(self):
        source = {"tables": {VIEW: "DOCUMENT", "other": "REFERENCE"},
                  "requiredScopes": {"Reports": [VIEW]}, "rulingNotes": {VIEW: "legacy"},
                  "patientScopes": {VIEW: ["demographic_no"]}}
        result = json.loads(catalogue(source))
        self.assertEqual({ARCHIVE: ["demographic_no"], HEADER: ["demographic_no"]},
                         result["patientScopes"])
        self.assertCountEqual([ARCHIVE, *TABLES], result["requiredScopes"]["Reports"])
        self.assertEqual("OPERATIONAL", result["tables"][PROFILE])
        self.assertEqual("REFERENCE", result["tables"]["other"])
        self.assertNotIn(VIEW, result["tables"])
        for name in [ARCHIVE, *TABLES]:
            self.assertEqual("DOCUMENT", result["tables"][name])

    def test_disposable_sql_keeps_both_owned_database_guards(self):
        with TemporaryDirectory() as folder:
            root = Path(folder)
            original = b"COALESCE(DATABASE(),'') <> 'carlos_rourke_rehearsal'"
            seed = original + b"  `c_famHistory` = NULL," * 3
            (root / "seed-history.sql").write_bytes(seed)
            (root / "install-history.sql").write_bytes(original)
            stage_rehearsal(root)
            self.assertEqual(seed, (root / "seed-history.sql").read_bytes())
            self.assertEqual(original, (root / "install-history.sql").read_bytes())
            self.assertIn("REPEAT('été € ', 3000)", (root / "cds-seed-history.sql").read_text())
            for name in ("seed-history.sql", "install-history.sql", "append-fixture.sql"):
                self.assertIn(b"COALESCE(DATABASE(),'') <> 'cds_export_test'", (root / ("cds-" + name)).read_bytes())
            with self.assertRaises(FileExistsError):
                stage_rehearsal(root)

    def test_missing_disposable_guard_refused(self):
        with TemporaryDirectory() as folder:
            root = Path(folder)
            (root / "seed-history.sql").write_bytes(b"SELECT 1;")
            with self.assertRaisesRegex(ValueError, "Missing disposable"):
                stage_rehearsal(root)
            self.assertFalse((root / "cds-seed-history.sql").exists())


if __name__ == "__main__":
    unittest.main()
