# SPDX-License-Identifier: AGPL-3.0-only
# Copyright (C) 2026 CARLOS Contributors
"""Copy populated stable tables into disposable clones of the Flyway targets."""

import os
from pathlib import Path
import subprocess
import unittest
import uuid

from carlos_ctl import o19etl, o19import, o19map_schema


DDL = Path(__file__).resolve().parents[1] / "fixtures/stable-tables.sql"

# One synthetic row per table. Keep related ids distinct so that a swapped
# column or a missing consultation-service remap shows up in the joins.
ROWS = """
INSERT INTO AppointmentSearch (id, searchName, fileContents, active) VALUES (1, 'Demo', X'00FF', 1);
INSERT INTO CVCImmunization (id, displayName, typicalDose, typicalDoseUofM, route, strength, shelfStatus)
    VALUES (2, 'Example', '1', 'mL', 'IM', 'sample', 'active');
INSERT INTO CVCMapping (id, oscarName, cvcSnomedId) VALUES (3, 'Demo', '123');
INSERT INTO CVCMedication (id, dinDisplayName) VALUES (4, 'Example');
INSERT INTO CVCMedicationGTIN VALUES (5, 4, '00001234');
INSERT INTO CVCMedicationLotNumber VALUES (6, 4, 'LOT-7', '2026-01-01');
INSERT INTO DHIRSubmissionLog (id, preventionId, response, contentLocation) VALUES (7, 44, 'ok', 'demo');
INSERT INTO DocumentExtraReviewer (id, documentNo, reviewerProviderNo) VALUES (8, 77, '999901');
INSERT INTO EFormDocs VALUES (9, 66, 77, 'D', '0', '2026-01-01', '999901');
INSERT INTO ISO36612 VALUES (10, 'CA-ON', 'ON', 'CA');
INSERT INTO PreventionReport (id, reportName, json) VALUES (11, 'Report', '{}');
INSERT INTO consultationRequestsArchive (Id, requestId, serviceId, reason, lastUpdateDate)
    VALUES (12, 88, 33, 'Review', '2026-01-01');
INSERT INTO consultationRequestExtArchive VALUES (13, 55, 88, 'note', 'Demo', '2026-01-01', 12);
INSERT INTO erefer_attachment (id, demographic_no) VALUES (14, 999901);
INSERT INTO erefer_attachment_data VALUES (14, 42, 'DOC');
INSERT INTO formRourke2017 (ID, demographic_no, c_birthRemarks, formEdited)
    VALUES (15, 999901, 'Example', '2026-01-01');
INSERT INTO form_boolean_value VALUES ('formRourke2017', 15, 'sample', 1);
INSERT INTO rbt_groups VALUES (16, 45, 'Reports');
INSERT INTO formBCAR2020 (id, demographic_no, provider_no) VALUES (17, 999901, '999901');
INSERT INTO formBCAR2020Data (form_id, provider_no, page_no, field, val)
    VALUES (17, '999901', 2, 'sample', 'Y');
INSERT INTO formBCAR2020Text (form_id, provider_no, page_no, field, val)
    VALUES (17, '999901', 2, 'notes', 'Example');
"""


@unittest.skipUnless(os.environ.get("CARLOS_TEST_MARIADB_SOCKET") and
                     os.environ.get("CARLOS_TEST_O19_REFERENCE_DB") and
                     os.environ.get("CARLOS_TEST_O19_REFERENCE_BC_DB"),
                     "requires disposable migrated Ontario and BC reference databases")
class TestStableTableImport(unittest.TestCase):
    def query(self, sql):
        client = ["mariadb", "--no-defaults", "--user=root", "--batch", "--skip-column-names",
                  "--socket=" + os.environ["CARLOS_TEST_MARIADB_SOCKET"]]
        result = subprocess.run(client, input=sql, text=True, capture_output=True, timeout=60)
        self.assertEqual(result.returncode, 0, result.stderr)
        return o19import.batch_rows(result.stdout)

    def database(self, charset):
        name = "stable_" + uuid.uuid4().hex
        self.query(f"CREATE DATABASE {name} CHARACTER SET {charset}")
        self.addCleanup(self.query, f"DROP DATABASE {name}")
        return name

    def counts(self, schema, tables):
        rows = self.query(" UNION ALL ".join(f"SELECT COUNT(*) FROM {schema}.{t}" for t in tables))
        return [int(row[0]) for row in rows]

    def test_live_rows_and_source_only_values_survive_the_copy(self):
        self.addCleanup(o19map_schema.bind, o19map_schema.O19_PROFILE)
        src = self.database("latin1")
        self.query(f"USE {src};\n" + DDL.read_text(encoding="utf-8") + ROWS)
        source = o19etl.introspect_columns(self.query, src)
        # Model a consultationServices merge that reassigned the clinic id.
        self.query(f"CREATE TABLE {src}.consultationServices (serviceId INT PRIMARY KEY);"
                   f"INSERT INTO {src}.consultationServices VALUES (33)")
        for province, env in (("on", "CARLOS_TEST_O19_REFERENCE_DB"),
                              ("bc", "CARLOS_TEST_O19_REFERENCE_BC_DB")):
            with self.subTest(province=province):
                reference = os.environ[env]
                self.assertRegex(reference, r"^[A-Za-z0-9_]+$")
                o19map_schema.bind(province)
                dst = self.database("utf8mb4")
                tables = sorted(source.keys() & o19map_schema.TABLES.keys())
                self.assertEqual(len(tables), 18 if province == "on" else 21)
                self.assertEqual(self.counts(reference, tables), [0] * len(tables))
                self.query(f"CREATE TABLE {dst}.consultationServices__idmap (old_id INT, new_id INT);"
                           f"INSERT INTO {dst}.consultationServices__idmap VALUES (33, 99);"
                           + "".join(f"CREATE TABLE {dst}.{t} LIKE {reference}.{t};" for t in tables))
                target = o19etl.introspect_columns(self.query, dst)
                entries = {}
                alters = []
                for t in tables:
                    entry, _ = o19etl.effective_entry(t, o19map_schema.TABLES[t], source[t])
                    self.assertEqual(o19etl.missing_required_columns(entry, target[t]), [], t)
                    plan = o19etl.archived_column_plan(entry, source[t])
                    alters.extend(o19etl.add_archived_column_statements(t, dst, plan, target[t]))
                    entries[t] = o19etl.with_archived_columns(entry, plan)
                self.query(";".join(alters))
                target = o19etl.introspect_columns(self.query, dst)
                self.query(";".join(o19etl.copy_statement(t, entries[t], src, dst, target[t],
                                                          archive_schema=dst) for t in tables))
                self.assertEqual(self.counts(dst, tables), [1] * len(tables))
                self.assertEqual(self.query(f"SELECT a.serviceId, e.value FROM {dst}.consultationRequestsArchive a "
                                            f"JOIN {dst}.consultationRequestExtArchive e "
                                            "ON e.consultationRequestArchiveId = a.Id"), [["99", "Demo"]])
                self.assertEqual(self.query(f"SELECT displayName, import_archived_route FROM {dst}.CVCImmunization"),
                                 [["Example", "IM"]])
                self.assertEqual(self.query(f"SELECT response, import_archived_contentLocation "
                                            f"FROM {dst}.DHIRSubmissionLog"), [["ok", "demo"]])
                checked, errors = o19etl.copy_content_parity(self.query, src, dst, source, target,
                                                             archive_schema=dst)
                self.assertEqual(errors, [])
                self.assertEqual(len(checked), len(tables))
                self.assertFalse([line for line in checked if line.startswith(o19etl.UNCHECKED_PREFIX)])
