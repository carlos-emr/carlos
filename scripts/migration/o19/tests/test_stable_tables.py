# SPDX-License-Identifier: AGPL-3.0-only
# Copyright (C) 2026 CARLOS Contributors
"""Copy populated stable tables into disposable clones of the Flyway targets."""

import contextlib
import io
import os
from pathlib import Path
import re
import secrets
import tempfile
import unittest
import unittest.mock as mock
import uuid

from carlos_ctl import o19etl, o19import, o19map_schema, o19roles, reporting


DDL = Path(__file__).resolve().parents[1] / "fixtures/stable-tables.sql"
GRANTS = Path(__file__).resolve().parents[4] / "src/main/resources/db/reporting/carlos_report_grants.sql"

# Synthetic rows for each table. Keep related ids distinct so that a swapped
# column or a missing consultation-service remap shows up in the joins.
ROWS = """
INSERT INTO AppointmentSearch (id, searchName, fileContents, active) VALUES (1, 'Demo', X'00FF', 1);
INSERT INTO CVCImmunization (id, displayName, typicalDose, typicalDoseUofM, route, strength, shelfStatus)
    VALUES (2, 'Example', '1', 'mL', 'IM', 'sample', 'active');
INSERT INTO CVCMapping (id, oscarName, cvcSnomedId) VALUES (3, 'Flu', '123');
INSERT INTO CVCMedication (id, dinDisplayName) VALUES (4, 'Example');
INSERT INTO CVCMedicationGTIN VALUES (5, 4, '00001234');
INSERT INTO CVCMedicationLotNumber VALUES (6, 4, 'LOT-7', '2026-01-01');
INSERT INTO DHIRSubmissionLog (id, preventionId, status, clientRequestId, response, contentLocation)
    VALUES (7, 44, 'pending', 'request-7', 'ok', 'demo');
INSERT INTO DHIRSubmissionLog (id, preventionId, status, bundleId, clientRequestId) VALUES
    (31, 45, 'Error', 'accepted', NULL), (32, 46, ' error ', 'partial', '   '),
    (33, 47, 'Error', NULL, NULL), (34, 48, 'Error', 'rejected', 'request-34'),
    (35, 49, 'Submitted', 'sent', 'request-35'), (36, 50, 'Error', '', NULL),
    (37, 51, ' Submitted ', 'sent', 'request-37'), (38, 52, ' pending ', 'awaiting', NULL),
    (39, 53, ' sUbMiTtEd ', NULL, NULL), (40, 54, ' PeNdInG ', NULL, NULL),
    (41, 55, ' Error ', 'rejected', 'request-41'),
    (42, 56, CONCAT(CHAR(9), 'Error', CHAR(13,10)), 'accepted', NULL),
    (43, 57, 'Error', 'accepted', CHAR(9,10)),
    (44, 58, 'Error', CHAR(9,13), NULL),
    (45, 59, CONCAT(CHAR(10), 'PeNdInG', CHAR(9)), NULL, NULL),
    (46, 60, CONCAT(CHAR(13), 'Submitted', CHAR(10)), NULL, NULL);
INSERT INTO DocumentExtraReviewer (id, documentNo, reviewerProviderNo) VALUES (8, 77, '999901');
INSERT INTO EFormDocs VALUES
    (9, 66, 77, 'D', NULL, '2026-01-01', '999901'),
    (10, 66, 77, 'L', NULL, '2026-01-01', '999901'),
    (11, 66, 78, 'L', NULL, '2026-01-01', '999901'),
    (12, 66, 79, 'L', NULL, '2026-01-01', '999901'),
    (13, 66, 77, 'L', '1', '2026-01-01', '999901');
CREATE TABLE eform_data (fdid INT PRIMARY KEY, demographic_no INT, showLatestFormOnly BOOLEAN,
                         patient_independent BOOLEAN);
INSERT INTO eform_data VALUES (66, 999901, 0, 0);
CREATE TABLE patientLabRouting (id INT PRIMARY KEY, demographic_no INT, lab_no INT, lab_type CHAR(3), created DATETIME);
INSERT INTO patientLabRouting VALUES
    (1, 999901, 77, 'hl7', '2026-01-01'), (2, 999901, 77, 'HL7', '2026-01-01'),
    (3, 999902, 77, 'MDS', '2026-01-01'), (4, 999901, 78, 'MDS', '2026-01-01'),
    (5, 999901, 78, 'CML', '2026-01-01'), (6, 999902, 79, 'BCP', '2026-01-01');
CREATE TABLE consultationServices (serviceId INT PRIMARY KEY, serviceDesc VARCHAR(255), active CHAR(2));
INSERT INTO consultationServices VALUES (33, 'Referred', '1');
CREATE TABLE Facility (id INT PRIMARY KEY, disabled BOOLEAN);
INSERT INTO Facility VALUES (1, 0);
CREATE TABLE clinic (clinic_no INT PRIMARY KEY);
INSERT INTO clinic VALUES (1);
INSERT INTO ISO36612 VALUES (10, 'CA-ON', 'ON', 'CA');
INSERT INTO PreventionReport (id, reportName, json) VALUES (11, 'Report', '{}');
INSERT INTO consultationRequestsArchive (Id, requestId, serviceId, reason, lastUpdateDate)
    VALUES (12, 88, 33, 'Review', '2026-01-01');
ALTER TABLE consultationRequestsArchive ADD COLUMN clinicField VARCHAR(32);
UPDATE consultationRequestsArchive SET clinicField = 'preserve only' WHERE Id = 12;
INSERT INTO consultationRequestExtArchive VALUES (13, 55, 88, 'note', 'Demo', '2026-01-01', 12);
INSERT INTO erefer_attachment (id, demographic_no, created, archived)
    VALUES (14, 999901, NOW() - INTERVAL 20 MINUTE, 0), (15, 999901, NOW(), 1), (16, 999901, NOW(), NULL);
INSERT INTO erefer_attachment_data VALUES (14, 42, 'DOC');
CREATE TABLE demographic (demographic_no INT PRIMARY KEY);
INSERT INTO demographic VALUES (999901);
INSERT INTO formRourke2017 (ID, demographic_no, c_birthRemarks, formEdited)
    VALUES (15, 999901, 'Example', '2026-01-01');
INSERT INTO form_boolean_value VALUES
    ('formRourke2017', 15, 'p1_alcohol', 1), ('formRourke2017', 15, 'p1_smoking', 0),
    ('formRourke2017', 15, 'p1_other', NULL);
INSERT INTO rbt_groups VALUES (16, 45, 'Reports');
INSERT INTO formBCAR2020 (id, demographic_no, provider_no) VALUES (17, 999901, '999901');
INSERT INTO formBCAR2020Data (form_id, provider_no, page_no, field, val)
    VALUES (17, '999901', 2, 'sample', 'Y');
INSERT INTO formBCAR2020Text (form_id, provider_no, page_no, field, val)
    VALUES (17, '999901', 2, 'notes', 'Example');
"""

# Answers that no imported Rourke 2017 form owns: another edition's, one whose form is
# missing, and a form name that only a case-insensitive comparison accepts.
FOREIGN_ANSWERS = ("('formRourke2017', 16, 'p1_alcohol', 1)", "('formRourke2020', 1, 'p1_alcohol', 1)",
                   "('formrourke2017', 15, 'p1_otherName', 1)")
# Fixture tables around the stable ones. They are not under test here.
SUPPORT = {"eform_data", "patientLabRouting", "consultationServices", "Facility", "clinic", "demographic"}


class TestStableTableGrantList(unittest.TestCase):
    def test_pinned_cli_recognizes_all_known_preservation_columns(self):
        grants = reporting.read_grant_list(str(GRANTS))
        self.assertIsNotNone(grants)
        self.addCleanup(o19map_schema.bind, o19map_schema.O19_PROFILE)
        for province in ("on", "bc"):
            o19map_schema.bind(province)
            for table in ("CVCImmunization", "DHIRSubmissionLog", "erefer_attachment",
                          "HRMDocumentToDemographic", "HRMDocumentToProvider", "FaxClientLog"):
                with self.subTest(province=province, table=table):
                    # carlos-ctl 1.5.2 checks literal names, even for columns
                    # that MariaDB and the application hide by prefix.
                    hidden = {"import_archived_" + name.lower()
                              for name in o19map_schema.TABLES[table]["dropped"]}
                    self.assertTrue(hidden)
                    self.assertEqual(grants.reportable[table], hidden | {"import_archived_"})
            # The native form rule keeps no archived column. A database imported with
            # o19map-11 still has the parent ID, so the grant list goes on hiding it.
            self.assertNotIn("dropped", o19map_schema.TABLES["formRourke2017"])
        self.assertEqual(grants.reportable["formRourke2017"], {"import_archived_id", "import_archived_"})


@unittest.skipUnless(os.environ.get("CARLOS_TEST_MARIADB_SOCKET") and
                     os.environ.get("CARLOS_TEST_O19_REFERENCE_DB") and
                     os.environ.get("CARLOS_TEST_O19_REFERENCE_BC_DB"),
                     "requires disposable migrated Ontario and BC reference databases")
class TestStableTableImport(unittest.TestCase):
    def setUp(self):
        self.query = o19import.make_query(["--no-defaults", "--user=root",
                                          "--socket=" + os.environ["CARLOS_TEST_MARIADB_SOCKET"]])
        self.addCleanup(o19map_schema.bind, o19map_schema.O19_PROFILE)

    def database(self, charset="utf8mb4", name=None):
        # Never reuse or drop an existing staging schema.
        name = name or "stable_" + uuid.uuid4().hex
        self.query(f"CREATE DATABASE {name} CHARACTER SET {charset}")
        self.addCleanup(self.query, f"DROP DATABASE {name}")
        return name

    def copy(self, src, dst, archive, province):
        # Only the unrelated login and privilege setup is outside this fixture.
        # Drive the shipped table selection, prechecks, merge, copy and checkpoints.
        with tempfile.TemporaryDirectory() as state_dir, \
                mock.patch.object(o19etl, "ROLES_STEP_TABLES", ("Facility", "clinic")), \
                mock.patch.object(o19etl, "reconcile_seed_rows", return_value="999990"), \
                mock.patch.object(o19roles, "snapshot_statements", return_value=[]), \
                mock.patch.object(o19roles, "run_roles"):
            ctx = {"query": self.query, "query_etl": o19import.make_etl_query(self.query.base_argv),
                   "src_schema": src, "target_db": dst, "archive_schema": archive, "province": province,
                   "state_dir": state_dir, "report": mock.Mock(), "accepted": set(),
                   "admin_user": "fixtureadmin", "dev_target": True}
            # P2 sees the real spellings, before P4 normalizes staging.
            staged = {name.lower(): name for name in o19etl.introspect_columns(self.query, src)}
            self.assertEqual(o19import.preflight_width_problems(ctx, staged, [], set()), [])
            o19etl.run_etl(ctx, self.fail)

    def report_user(self):
        """A new reporting login: its name and a query function that runs as it."""
        user = "report_" + uuid.uuid4().hex
        password = secrets.token_hex(24)
        options = tempfile.NamedTemporaryFile(mode="w", encoding="utf-8")
        self.addCleanup(options.close)
        options.write(f"[client]\nuser={user}\npassword={password}\n")
        options.flush()
        self.query(f"CREATE USER '{user}'@'localhost' IDENTIFIED BY '{password}'")
        self.addCleanup(self.query, f"DROP USER '{user}'@'localhost'")
        return user, o19import.make_query(["--defaults-file=" + options.name,
                                           "--socket=" + os.environ["CARLOS_TEST_MARIADB_SOCKET"]])

    def staging(self):
        """The stable tables with their rows in latin1, which the copy converts.

        The pinned CLI accepts the native form tables only in utf8, so they are created in it.
        """
        ddl = DDL.read_text(encoding="utf-8")
        for table in ("form_boolean_value", "formRourke2017", "formBCAR2020", "formBCAR2020Data", "formBCAR2020Text"):
            ddl, found = re.subn(rf"(CREATE TABLE (?:IF NOT EXISTS )?`?{table}`? \(.*?\n\s*\));",
                                 r"\1 DEFAULT CHARSET=utf8mb3 COLLATE=utf8mb3_general_ci;", ddl, count=1, flags=re.DOTALL)
            self.assertEqual(found, 1, table)
        src = self.database("latin1", o19import.STAGING_SCHEMA)
        self.query(f"USE {src};\n" + ddl + ROWS)
        return src

    def reference(self, env):
        reference = os.environ[env]
        self.assertRegex(reference, r"^[A-Za-z0-9_]+$")
        return reference

    def target_clone(self, src, reference, tables):
        """An empty target with the migrated definitions of the tables under test."""
        dst = self.database()
        local = ("Facility", "clinic", "demographic")
        self.query("".join(f"CREATE TABLE {dst}.{t} LIKE {reference}.{t};"
                           for t in [*tables, "security"] if t not in local)
                   + "".join(f"CREATE TABLE {dst}.{t} LIKE {src}.{t};" for t in local)
                   # The manifest fills this column of CARLOS itself.
                   + f"ALTER TABLE {dst}.demographic ADD COLUMN program_id INT NOT NULL;"
                   + f"INSERT INTO {dst}.consultationServices VALUES (99, 'Referred', '1')")
        return dst

    def check_grants(self, dst, user, stable, reporter):
        # The template validator permits wildcards on tables whose only
        # exclusions are optional. Exercise MariaDB's actual expansion.
        self.assertEqual(reporter("SELECT m.* FROM CVCMapping m JOIN CVCImmunization c "
                                  "ON m.id = c.id LIMIT 0", dst), [])
        self.assertEqual(reporter("SELECT * FROM formRourke2017 LIMIT 0", dst), [])
        for table in ("CVCImmunization", "DHIRSubmissionLog", "consultationRequestsArchive",
                      "erefer_attachment"):
            with self.assertRaises(o19etl.QueryError) as denial:
                reporter(f"SELECT * FROM {table} LIMIT 0", dst)
            self.assertRegex(denial.exception.stderr, r"ERROR 114[23] ")
        for table in sorted(stable):
            where = f"User = '{user}' AND Db = '{dst}' AND Table_name = '{table}'"
            self.assertEqual(self.query(f"SELECT Table_priv FROM mysql.tables_priv WHERE {where} "
                                        "AND FIND_IN_SET('Select', Table_priv)"), [])
            readable = self.query(f"SELECT Column_name FROM mysql.columns_priv WHERE {where} "
                                  "AND FIND_IN_SET('Select', Column_priv)")
            expected = [] if table == "AppointmentSearch" else o19map_schema.CARLOS_COLUMNS[table]
            self.assertCountEqual([r[0] for r in readable], expected, table)

    def test_legacy_id_expressions_never_turn_malformed_strings_into_links(self):
        for province in ("on", "bc"):
            o19map_schema.bind(province)
            for table, columns in (("HRMDocumentToDemographic", ("demographicNo", "hrmDocumentId")),
                                   ("HRMDocumentToProvider", ("hrmDocumentId",)),
                                   ("FaxClientLog", ("requestId", "faxId"))):
                entry = o19map_schema.TABLES[table]
                for column in columns:
                    with self.subTest(province=province, table=table, column=column):
                        self.assertIn(column, entry["dropped"])
                        expression = entry["value_exprs"][column]
                        result = self.query(
                            f"SELECT COALESCE(CAST(({expression}) AS CHAR), 'missing') FROM "
                            f"(SELECT 1 n, ' +0027' AS `{column}` UNION ALL SELECT 2, '27abc' "
                            "UNION ALL SELECT 3, '' UNION ALL SELECT 4, '2147483648' "
                            "UNION ALL SELECT 5, NULL UNION ALL SELECT 6, '0') s ORDER BY n")
                        self.assertEqual(result, [["27"], ["missing"], ["missing"], ["missing"],
                                                  ["missing"], ["0"]])

    def test_live_rows_and_source_only_values_survive_the_copy(self):
        src = self.staging()
        source = o19etl.introspect_columns(self.query, src)
        # Snapshot every field before staging can change it, including the original ID,
        # SQL NULLs and the timestamp that MariaDB can update on a write.
        columns = list(source["formRourke2017"])
        self.assertEqual(len(columns), 161)
        projection = ", ".join(f"HEX(CAST(`{name}` AS BINARY))" for name in columns)
        original = self.query(f"SELECT {projection} FROM {src}.formRourke2017 ORDER BY ID")
        for province, env, routing in (("on", "CARLOS_TEST_O19_REFERENCE_DB", "normal"),
                                       ("bc", "CARLOS_TEST_O19_REFERENCE_BC_DB", "lowercase"),
                                       ("on", "CARLOS_TEST_O19_REFERENCE_DB", "absent")):
            with self.subTest(province=province, routing=routing):
                reference = self.reference(env)
                o19map_schema.bind(province)
                archive = self.database()
                tables = sorted(source.keys() & o19map_schema.TABLES.keys())
                stable = set(tables) - SUPPORT
                self.assertEqual(len(stable), 21)
                counts = self.query(" UNION ALL ".join(f"SELECT COUNT(*) FROM {reference}.{t}" for t in stable))
                self.assertEqual(counts, [["0"]] * len(stable))
                dst = self.target_clone(src, reference, tables)
                # A grant made on the empty deploy must not grow when P4 adds
                # columns. Reprovisioning after import must keep them hidden too.
                user, reporter = self.report_user()
                grant = f"USE {dst}; SET @carlos_report_user = '{user}';\n" + GRANTS.read_text(encoding="utf-8")
                self.query(grant)
                self.assertEqual(reporter("SELECT * FROM CVCImmunization LIMIT 0", dst), [])
                if routing == "lowercase":
                    self.query(f"RENAME TABLE {src}.EFormDocs TO {src}.eformdocs, "
                               f"{src}.patientLabRouting TO {src}.patientlabrouting")
                elif routing == "absent":
                    self.query(f"RENAME TABLE {src}.patientLabRouting TO {self.database()}.patientLabRouting")
                    # A same-named extension from a clinic fork is unverified.
                    self.query(f"ALTER TABLE {src}.EFormDocs ADD COLUMN lab_type VARCHAR(10)")
                    self.query(f"UPDATE {src}.EFormDocs SET lab_type = 'MDS' WHERE id = 10")
                self.copy(src, dst, archive, province)
                self.check_grants(dst, user, stable, reporter)
                self.query(grant)
                self.check_grants(dst, user, stable, reporter)
                self.assertEqual(self.query(f"SELECT import_archived_clinicField "
                                            f"FROM {dst}.consultationRequestsArchive"), [["preserve only"]])
                self.assertEqual(self.query(f"SELECT a.serviceId, e.value FROM {dst}.consultationRequestsArchive a "
                                            f"JOIN {dst}.consultationRequestExtArchive e "
                                            "ON e.consultationRequestArchiveId = a.Id"), [["99", "Demo"]])
                # Stable stores only the number, not the system that assigned it.
                # The single current route for 77 does not prove it was the original.
                self.assertEqual(self.query(f"SELECT id, document_no, IFNULL(lab_type, '-') "
                                            f"FROM {dst}.EFormDocs ORDER BY id"),
                                 [["9", "77", "-"], ["10", "77", "UNRESOLVED"],
                                  ["11", "78", "UNRESOLVED"], ["12", "79", "UNRESOLVED"],
                                  ["13", "77", "-"]])
                if routing == "absent":
                    self.assertEqual(self.query(f"SELECT import_archived_lab_type FROM {dst}.EFormDocs "
                                                "WHERE id = 10"), [["MDS"]])
                # Hibernate maps these nullable OSCAR columns to primitives.
                # Leave the nullable Boolean wrapper generic untouched.
                self.assertEqual(self.query(f"SELECT versionId, ispa, generic IS NULL FROM {dst}.CVCImmunization"),
                                 [["0", "0", "1"]])
                self.assertEqual(self.query(f"SELECT versionId, isBrand FROM {dst}.CVCMedication"), [["0", "0"]])
                self.assertEqual(self.query(f"SELECT active, archived FROM {dst}.PreventionReport"), [["0", "0"]])
                self.assertEqual(self.query(f"SELECT oscarName, cvcSnomedId FROM {dst}.CVCMapping"), [["Flu", "123"]])
                self.assertEqual(self.query(f"SELECT displayName, import_archived_route FROM {dst}.CVCImmunization"),
                                 [["Example", "IM"]])
                self.assertEqual(self.query(f"SELECT preventionId, status, clientRequestId, response, "
                                            f"import_archived_contentLocation FROM {dst}.DHIRSubmissionLog WHERE id = 7"),
                                 [["44", "pending", "request-7", "ok", "demo"]])
                self.assertEqual(self.query(f"SELECT id, status, import_archived_status FROM {dst}.DHIRSubmissionLog "
                                            "WHERE id BETWEEN 31 AND 41 ORDER BY id"),
                                 [["31", "pending", "Error"], ["32", "pending", " error "],
                                  ["33", "Error", "Error"], ["34", "Error", "Error"],
                                  ["35", "Submitted", "Submitted"], ["36", "Error", "Error"],
                                  ["37", "Submitted", " Submitted "], ["38", "pending", " pending "],
                                  ["39", "Submitted", " sUbMiTtEd "], ["40", "pending", " PeNdInG "],
                                  ["41", " Error ", " Error "]])
                # Compare archived bytes without embedding tabs or newlines in the CLI output.
                self.assertEqual(self.query(f"SELECT id, status, HEX(import_archived_status) "
                                            f"FROM {dst}.DHIRSubmissionLog WHERE id >= 42 ORDER BY id"),
                                 [["42", "pending", "094572726F720D0A"],
                                  ["43", "pending", "4572726F72"],
                                  ["44", "Error", "4572726F72"],
                                  ["45", "pending", "0A50654E64496E4709"],
                                  ["46", "Submitted", "0D5375626D69747465640A"]])
                self.assertEqual(self.query(f"SELECT id, archived, IFNULL(import_archived_archived, '-') "
                                            f"FROM {dst}.erefer_attachment ORDER BY id"),
                                 [["14", "1", "0"], ["15", "1", "1"], ["16", "1", "-"]])
                source = o19etl.introspect_columns(self.query, src)
                target = o19etl.introspect_columns(self.query, dst)
                copied = [t for t in tables if t in source and o19map_schema.TABLES[t]["class"] == "copy"]
                for table in copied:
                    self.assertEqual(self.query(f"SELECT COUNT(*) FROM {dst}.{table}"),
                                     self.query(f"SELECT COUNT(*) FROM {src}.{table}"), table)
                checked, errors = o19etl.copy_content_parity(self.query, src, dst, source, target,
                                                             archive_schema=archive)
                self.assertEqual(errors, [])
                self.assertEqual(len(checked), len(copied))
                self.assertFalse([line for line in checked if line.startswith(o19etl.UNCHECKED_PREFIX)])
                self.assertEqual(self.query(f"SELECT (SELECT COUNT(*) FROM {dst}.EFormDocs "
                                            "WHERE doctype = 'L' AND deleted IS NULL AND lab_type = 'UNRESOLVED'), "
                                            f"(SELECT COUNT(*) FROM {dst}.DHIRSubmissionLog "
                                            "WHERE LOWER(status) REGEXP '^[[:space:]]*pending[[:space:]]*$')"),
                                 [["3", "8"]])
                self.check_ocean_queue(dst)
                self.check_rourke_answers(dst, archive)
                self.assertCountEqual(o19etl.introspect_columns(self.query, dst)["formRourke2017"], columns)
                self.assertEqual(self.query(f"SELECT {projection} FROM {dst}.formRourke2017 ORDER BY ID"), original)

    def check_ocean_queue(self, dst):
        # Ocean takes the oldest unexpired active batch for the patient.
        self.query(f"INSERT INTO {dst}.erefer_attachment (id, demographic_no, created) VALUES (17, 999901, NOW()); "
                   f"INSERT INTO {dst}.erefer_attachment_data VALUES (17, 43, 'DOC')")
        self.assertEqual(self.query(f"SELECT d.lab_id FROM {dst}.erefer_attachment a "
                                    f"JOIN {dst}.erefer_attachment_data d ON a.id = d.erefer_attachment_id "
                                    "WHERE a.demographic_no = 999901 AND a.archived = 0 "
                                    "AND a.created > NOW() - INTERVAL 1 HOUR ORDER BY a.created, a.id"),
                         [["43"]])

    def test_answers_of_another_form_are_archived_while_rourke_2017_answers_copy_cleanly(self):
        """carlos-ctl 1.6+ archives foreign form_boolean_value rows instead of stopping the copy, keeping owned Rourke 2017 rows live."""
        src = self.staging()
        source = o19etl.introspect_columns(self.query, src)
        for province, env in (("on", "CARLOS_TEST_O19_REFERENCE_DB"), ("bc", "CARLOS_TEST_O19_REFERENCE_BC_DB")):
            reference = self.reference(env)
            o19map_schema.bind(province)
            tables = sorted(source.keys() & o19map_schema.TABLES.keys())
            for answer in FOREIGN_ANSWERS:
                with self.subTest(province=province, answer=answer):
                    dst = self.target_clone(src, reference, tables)
                    archive = self.database()
                    self.query(f"INSERT INTO {src}.form_boolean_value VALUES {answer}")
                    try:
                        self.copy(src, dst, archive, province)
                        ok, bad = o19etl.other_answers_parity(self.query, src, dst, archive, source)
                    finally:
                        self.query(f"DELETE FROM {src}.form_boolean_value WHERE (form_id, field_name) = "
                                   f"({', '.join(answer.split(', ')[1:3])})")
                    self.assertEqual(bad, [])
                    self.assertTrue(any("1 answer(s) outside the copy" in line for line in ok), ok)
                    self.assertEqual(self.answers(dst), self.ANSWERS)
                    self.assertEqual(self.query(f"SELECT COUNT(*) FROM {archive}.form_boolean_value"), [["1"]])
                    self.assertEqual(self.query(f"SELECT COUNT(*) FROM {dst}.import_archived_form_boolean_value"), [["1"]])
                    self.assertEqual(self.query(f"SELECT COUNT(*) FROM {src}.form_boolean_value"), [["3"]])

    ANSWERS = [["formRourke2017", "15", "p1_alcohol", "1"], ["formRourke2017", "15", "p1_other", "-"],
               ["formRourke2017", "15", "p1_smoking", "0"]]

    def answers(self, dst):
        return self.query(f"SELECT form_name, form_id, field_name, IFNULL(value, '-') "
                          f"FROM {dst}.form_boolean_value ORDER BY field_name")

    def check_rourke_answers(self, dst, archive):
        """Form and answers are live after the copy, and nothing of them went to an archive."""
        self.assertEqual(self.answers(dst), self.ANSWERS)
        self.assertEqual(self.query(f"SELECT ID, demographic_no, c_birthRemarks FROM {dst}.formRourke2017"),
                         [["15", "999901", "Example"]])
        # Without these two the startup import (ContextStartupListener) has nothing to do.
        self.assertEqual(self.query(
            "SELECT table_name FROM information_schema.tables WHERE table_name LIKE '%form_boolean_value' "
            f"AND table_schema IN ('{dst}', '{archive}')"), [["form_boolean_value"]])
        self.assertEqual(self.query(
            "SELECT column_name FROM information_schema.columns WHERE table_name = 'formRourke2017' "
            f"AND table_schema = '{dst}' AND column_name LIKE 'import%'"), [])

    def test_answers_archived_by_the_earlier_mapping_still_load_at_startup(self):
        """o19map-11 kept all answers in the archive. A database imported with it opens the forms of 2017 with them."""
        reference = self.reference("CARLOS_TEST_O19_REFERENCE_DB")
        dst = self.database()
        self.query(f"CREATE TABLE {dst}.formRourke2017 LIKE {reference}.formRourke2017;"
                   f"CREATE TABLE {dst}.form_boolean_value LIKE {reference}.form_boolean_value;"
                   f"CREATE TABLE {dst}.import_archived_form_boolean_value LIKE {reference}.form_boolean_value;"
                   f"ALTER TABLE {dst}.import_archived_form_boolean_value MODIFY form_name VARCHAR(50) "
                   "CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL;"
                   f"ALTER TABLE {dst}.formRourke2017 ADD COLUMN import_archived_ID INT(10) NULL;"
                   f"INSERT INTO {dst}.formRourke2017 (ID, demographic_no, formEdited, import_archived_ID) "
                   "VALUES (15, 999901, '2026-01-01', 15);"
                   f"INSERT INTO {dst}.import_archived_form_boolean_value VALUES "
                   "('formRourke2017', 15, 'p1_alcohol', 1), ('formRourke2017', 15, 'p1_smoking', 0), "
                   "('formRourke2017', 15, 'p1_other', NULL), " + ", ".join(FOREIGN_ANSWERS))
        startup = GRANTS.parents[1] / "o19/import-rourke-answers.sql"
        self.query(f"USE {dst};\n" + startup.read_text(encoding="utf-8"))
        # A later form can get the number of an answer whose own form was never imported.
        self.query(f"INSERT INTO {dst}.formRourke2017 (ID, demographic_no, formEdited) VALUES (16, 999902, NOW()); "
                   f"CREATE TABLE {dst}.formRourke2020 (ID INT AUTO_INCREMENT PRIMARY KEY, demographic_no INT); "
                   f"INSERT INTO {dst}.formRourke2020 (demographic_no) VALUES (999902)")
        self.assertEqual(self.answers(dst), self.ANSWERS)
        self.assertEqual(self.query(f"SELECT COUNT(*) FROM {dst}.import_archived_form_boolean_value"), [["6"]])
        # Query by Example keeps the archived parent ID out of its reach there.
        user, reporter = self.report_user()
        self.query(f"USE {dst}; SET @carlos_report_user = '{user}';\n" + GRANTS.read_text(encoding="utf-8"))
        with self.assertRaises(o19etl.QueryError) as denial:
            reporter("SELECT * FROM formRourke2017 LIMIT 0", dst)
        self.assertRegex(denial.exception.stderr, r"ERROR 114[23] ")
        self.assertEqual(reporter("SELECT ID, demographic_no FROM formRourke2017 WHERE ID = 15", dst),
                         [["15", "999901"]])
