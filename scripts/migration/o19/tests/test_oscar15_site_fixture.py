# SPDX-License-Identifier: AGPL-3.0-or-later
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

import contextlib
import fcntl
import importlib.util
import io
import json
import os
import re
import subprocess
import sys
import tempfile
import unittest
import unittest.mock
from pathlib import Path

SITE = Path(__file__).resolve().parents[1] / "fixtures" / "oscar15-site"

#: names of the shape --write-expected gives the sets it stages
STAGED_ONE = ".expected.0123456789abcdef"
STAGED_TWO = ".expected.fedcba9876543210"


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

    def test_a_nullable_column_is_declared_null_on_any_server(self):
        # a bare TIMESTAMP is NOT NULL where explicit_defaults_for_timestamp
        # is off (MariaDB before 10.10); the export has two that hold NULL
        nullable = {(c["TABLE_NAME"], c["COLUMN_NAME"]) for c in self.columns
                    if c["COLUMN_TYPE"] == "timestamp"
                    and c["IS_NULLABLE"] == "YES"}
        self.assertEqual(nullable, {("vacancy", "dateClosed"),
                                    ("EFormReportTool", "dateLastPopulated")})
        row = {"TABLE_NAME": "vacancy", "COLUMN_NAME": "dateClosed",
               "IS_NULLABLE": "YES", "EXTRA": "", "COLUMN_TYPE": "timestamp"}
        self.assertEqual(self.reproduce.column_line(row),
                         "`dateClosed` timestamp NULL")
        self.assertEqual(self.reproduce.column_line(dict(row, IS_NULLABLE="NO")),
                         "`dateClosed` timestamp NOT NULL")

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

    def test_a_run_directory_is_absolute_however_it_is_given(self):
        # --write-expected takes the directory back out of the report by
        # text replacement: `out` would otherwise hit "without"
        for given in (Path("out"), Path("."), Path("a/../b")):
            with self.subTest(given=given):
                path = self.reproduce.run_directory(given)
                self.assertTrue(path.is_absolute())
                self.assertEqual(path, (Path.cwd() / given).resolve())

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
                                  "dropped": 20, "absent": 14})
        # Ten of the absent ones are the order fields that V1.0.59.101 keeps.
        self.assertEqual({(t, c["column"]) for t, c in decided if c["decision"] == "absent"},
                         {("DemographicContact", "programNo"), ("DigitalSignature", "ModuleType"),
                          ("lst_orgcd", "codeCsv"), ("lst_orgcd", "fullCode")}
                         | {("formLabReq07", name) for name in (
                             "copy2clinician", "copyAddress", "copyFname", "copyLname", "fobt_CCC",
                             "fobt_nonCCC", "psa_free", "psa_insured", "psa_total", "psa_uninsured")})
        self.assertEqual({c["column"] for t, c in decided
                          if t == "DHIRSubmissionLog" and c["decision"] == "dropped"},
                         {"contentLocation", "status"})


class TestTheExpectedSetIsReplacedWhole(unittest.TestCase):
    """--write-expected and --check against a scratch fixture directory:
    the advisory lock, the swap, and the recovery of a set an interrupted
    run left aside. Nothing here touches the real expected/."""

    def setUp(self):
        # load_reproduce() runs reproduce.py into a module of this test's
        # own, so pointing it at a scratch directory changes nothing that
        # any other test sees
        self.reproduce = load_reproduce()
        scratch = tempfile.TemporaryDirectory()
        self.addCleanup(scratch.cleanup)
        self.scratch = Path(scratch.name)
        self.here = self.scratch / "oscar15-site"
        self.here.mkdir(mode=0o755)
        self.expected = self.here / "expected"
        self.reproduce.HERE = self.here
        self.reproduce.EXPECTED = self.expected
        self.out = self.scratch / "run"
        self.out.mkdir()
        self.write_set(self.out, "new")
        (self.out / "preflight-source.txt").write_text(
            f"report of {self.out}\n", encoding="utf-8")

    def write_set(self, directory, marker):
        directory.mkdir(exist_ok=True)
        for name in self.reproduce.COMPARED:
            (directory / name).write_text(marker + " " + name + "\n",
                                          encoding="utf-8")

    @contextlib.contextmanager
    def held(self, mode, directory=None):
        """Another run's hold on the fixture directory (or `directory`) for
        the length of the with block, on a descriptor of its own: flock
        locks belong to the open file, so two in one process exclude each
        other as two processes would."""
        fd = os.open(directory or self.here, os.O_RDONLY)
        try:
            fcntl.flock(fd, mode)
            yield
        finally:
            # closing the descriptor releases the lock
            os.close(fd)

    def beside(self):
        return sorted(p.name for p in self.here.iterdir() if p.name != "expected")

    def quietly(self, function, *args):
        with contextlib.redirect_stdout(io.StringIO()) as printed:
            result = function(*args)
        return result, printed.getvalue()

    def main(self, *argv):
        """reproduce.py's main() with `argv`, as far as it gets without a
        database: a stand-in carlos-ctl checkout and manifest directory
        pass its first checks. Returns the SystemExit it ends with and what
        it wrote to stderr."""
        ctl = self.scratch / "ctl"
        (ctl / "carlos_ctl").mkdir(parents=True, exist_ok=True)
        (ctl / "carlos_ctl" / "o19_preflight.py").touch()
        manifests = self.scratch / "manifests"
        manifests.mkdir(exist_ok=True)
        (manifests / "o19map_schema.json").touch()
        command = ["reproduce.py", "--carlos-ctl", str(ctl),
                   "--manifest-dir", str(manifests), *argv]
        with (unittest.mock.patch.object(sys, "argv", command),
              contextlib.redirect_stderr(io.StringIO()) as errors,
              self.assertRaises(SystemExit) as ended):
            self.reproduce.main()
        return ended.exception, errors.getvalue()

    def test_an_out_in_this_directory_is_refused_before_anything_is_written(self):
        # expected/, and the names recovery removes, live in this directory
        for given in (self.here, self.expected, self.here / "run",
                      self.here / ".expected.mine", self.here / STAGED_ONE):
            with self.subTest(given=given):
                ended, errors = self.main("--out", str(given))
                self.assertEqual(ended.code, 2)
                self.assertIn("--out must be outside this fixture directory",
                              errors)
        self.assertEqual(self.beside(), [])
        self.assertFalse(self.expected.exists())

    def test_a_second_run_into_the_same_out_stops_before_it_removes_anything(self):
        before = {p.name: p.read_bytes() for p in self.out.iterdir()}
        with self.held(fcntl.LOCK_EX | fcntl.LOCK_NB, self.out):
            ended, _errors = self.main("--out", str(self.out))
        self.assertIn(f"{self.out.resolve()} is in use by another run",
                      str(ended.code))
        self.assertEqual({p.name: p.read_bytes() for p in self.out.iterdir()},
                         before)
        # the claim is the whole run's, and ends with it
        with self.reproduce.claim_run_directory(self.out):
            with self.assertRaises(SystemExit):
                with self.reproduce.claim_run_directory(self.out):
                    pass
        with self.reproduce.claim_run_directory(self.out):
            pass

    def test_a_staged_set_is_named_as_recovery_recognises_it(self):
        staged = self.reproduce.new_staging_directory()
        self.assertRegex(staged.name, r"\A\.expected\.[0-9a-f]{16}\Z")
        self.assertEqual(self.reproduce.sets_beside(), [staged])
        self.assertEqual(staged.stat().st_mode & 0o077, 0)
        self.assertEqual(list(staged.iterdir()), [])

    def test_a_directory_it_did_not_name_is_never_moved_or_removed(self):
        # a person's copy of expected/, and directories that only look like
        # a set this script stages or sets aside
        others = [".expected.bak", ".expected.mine.old",
                  ".expected.0123456789ABCDEF", STAGED_ONE + ".old.old"]
        for name in others:
            self.write_set(self.here / name, "theirs")
        (self.here / ".expected.mine.old" / "schema.sql").write_text(
            "-- a run's DDL\n", encoding="utf-8")
        code, printed = self.quietly(self.reproduce.check_expected, self.out)
        self.assertEqual((code, printed), (1, "check: FAILED: expected/ is missing\n"))
        _result, printed = self.quietly(self.reproduce.write_expected, self.out)
        self.assertEqual(printed, "")
        self.assertEqual(self.beside(), sorted(others))
        for name in others:
            self.assertEqual((self.here / name / "adaptation-ledger.txt").read_text(
                encoding="utf-8"), "theirs adaptation-ledger.txt\n", name)
        self.assertEqual((self.expected / "adaptation-ledger.txt").read_text(
            encoding="utf-8"), "new adaptation-ledger.txt\n")

    def test_the_run_replaces_expected_as_one_set_and_leaves_nothing_beside(self):
        self.write_set(self.expected, "old")
        self.quietly(self.reproduce.write_expected, self.out)
        for name in self.reproduce.COMPARED:
            self.assertEqual((self.expected / name).read_text(encoding="utf-8"),
                             "new " + name + "\n")
        self.assertEqual((self.expected / "preflight-source.txt").read_text(
            encoding="utf-8"), "report of <run directory>\n")
        self.assertEqual(self.beside(), [])
        self.assertEqual(self.expected.stat().st_mode & 0o777, 0o755)

    def test_a_second_writer_is_refused_at_once_and_changes_nothing(self):
        self.write_set(self.expected, "old")
        for mode in (fcntl.LOCK_SH, fcntl.LOCK_EX):
            with self.subTest(mode=mode), self.held(mode | fcntl.LOCK_NB):
                with self.assertRaises(SystemExit) as refused:
                    self.reproduce.write_expected(self.out)
                self.assertIn("in use", str(refused.exception))
        self.assertEqual((self.expected / "adaptation-ledger.txt").read_text(
            encoding="utf-8"), "old adaptation-ledger.txt\n")
        self.assertEqual(self.beside(), [])

    def test_checks_share_the_lock_and_a_writer_holds_it_alone(self):
        self.write_set(self.expected, "new")
        with self.held(fcntl.LOCK_SH | fcntl.LOCK_NB):
            # another check does not wait for this one
            code, printed = self.quietly(self.reproduce.check_expected,
                                         self.out)
            self.assertEqual(code, 0, printed)
        # a check's own hold refuses a writer
        with (self.reproduce.expected_lock(exclusive=False),
              self.assertRaises(SystemExit),
              self.reproduce.expected_lock(exclusive=True)):
            pass

    def test_a_lock_holder_that_dies_leaves_nothing_to_remove(self):
        # a writer killed mid-run used to leave its lock directory behind,
        # refusing every later run until it was removed by hand
        holder = ("import fcntl, os, sys\n"
                  "fd = os.open(sys.argv[1], os.O_RDONLY)\n"
                  "fcntl.flock(fd, fcntl.LOCK_EX)\n"
                  "os._exit(0)\n")
        subprocess.run([sys.executable, "-I", "-c", holder, str(self.here)],
                       check=True)
        self.quietly(self.reproduce.write_expected, self.out)
        self.assertEqual(self.beside(), [])
        self.assertTrue((self.expected / "adaptation-ledger.json").is_file())

    def test_a_set_left_aside_between_the_renames_is_put_back_first(self):
        # stopped after expected/ was set aside, before the new set took
        # its place: expected/ is missing, and a partial staging is left
        self.write_set(self.here / (STAGED_ONE + ".old"), "old")
        self.write_set(self.here / STAGED_ONE, "partial")
        code, printed = self.quietly(self.reproduce.check_expected, self.out)
        self.assertEqual(code, 1)
        self.assertIn("expected/ is missing", printed)
        self.assertIn(STAGED_ONE + ".old", printed)
        with self.reproduce.expected_lock(exclusive=True):
            done = self.reproduce.recover_expected()
        self.assertEqual(done, [
            (f"put back {STAGED_ONE}.old as expected/: an interrupted "
             "--write-expected had set it aside"),
            (f"removed {STAGED_ONE}, left by an interrupted "
             "--write-expected")])
        self.assertEqual((self.expected / "adaptation-ledger.txt").read_text(
            encoding="utf-8"), "old adaptation-ledger.txt\n")
        self.assertEqual(self.beside(), [])

    def test_the_writer_clears_what_a_stopped_run_left_beside_expected(self):
        # stopped after both renames (the set it replaced is still beside
        # the new one), and another stopped while staging
        self.write_set(self.expected, "current")
        self.write_set(self.here / (STAGED_ONE + ".old"), "older")
        self.write_set(self.here / STAGED_TWO, "partial")
        _result, printed = self.quietly(self.reproduce.write_expected, self.out)
        self.assertIn(f"removed {STAGED_TWO},", printed)
        self.assertIn(f"removed {STAGED_ONE}.old,", printed)
        self.assertEqual(self.beside(), [])
        self.assertEqual((self.expected / "adaptation-ledger.txt").read_text(
            encoding="utf-8"), "new adaptation-ledger.txt\n")

    def test_two_sets_aside_with_none_in_place_are_left_for_a_person(self):
        one, two = STAGED_ONE + ".old", STAGED_TWO + ".old"
        self.write_set(self.here / one, "one")
        self.write_set(self.here / two, "two")
        with self.assertRaises(SystemExit) as refused:
            self.quietly(self.reproduce.write_expected, self.out)
        self.assertIn(f"{one}, {two}", str(refused.exception))
        self.assertFalse(self.expected.exists())
        self.assertEqual(self.beside(), [one, two])
        code, printed = self.quietly(self.reproduce.check_expected, self.out)
        self.assertEqual(code, 1)
        self.assertIn(f"({one}, {two}): move the right one back to expected/ "
                      "by hand", printed)
        self.assertNotIn("puts back", printed)

    def test_history_fixture_checks_the_exact_reviewed_manifest_and_all_other_content(self):
        self.write_set(self.expected, "new")
        name = "adaptation-ledger.txt"
        (self.expected / name).write_text("manifest o19map-14+37148f37, province on\n")
        for version, province, expected in (("o19map-14+37148f37", "on", 0),
                                             ("o19map-14+aee1f7f3", "on", 1),
                                             ("o19map-14+dec31481", "on", 1),
                                             ("o19map-14+03e94ac3", "on", 1),
                                             ("o19map-14+facf14e0", "on", 1),
                                             ("o19map-13+11e82b0d", "on", 1),
                                             ("o19map-14+410dc7ca", "on", 1),
                                             ("o19map-14+4cf499e6", "on", 1),
                                             ("o19map-14+6931ec59", "on", 1),
                                             ("o19map-14+37148f37", "bc", 1)):
            (self.out / name).write_text(f"manifest {version}, province {province}\n")
            self.assertEqual(self.quietly(self.reproduce.check_expected, self.out)[0], expected)

    def test_a_check_reports_a_difference_against_the_recorded_set(self):
        self.write_set(self.expected, "new")
        self.assertEqual(self.quietly(self.reproduce.check_expected,
                                      self.out)[0], 0)
        (self.out / "adaptation-ledger.txt").write_text("changed\n",
                                                       encoding="utf-8")
        code, printed = self.quietly(self.reproduce.check_expected, self.out)
        self.assertEqual(code, 1)
        self.assertIn("DIFFERS: adaptation-ledger.txt", printed)


if __name__ == "__main__":
    unittest.main()
