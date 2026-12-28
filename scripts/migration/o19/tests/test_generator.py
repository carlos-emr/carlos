# SPDX-License-Identifier: AGPL-3.0-or-later
# Copyright (C) 2026 CARLOS Contributors
"""Contracts of the repo-side manifest generator that the shipped modules
depend on: Flyway version ordering, ADD COLUMN IF NOT EXISTS parsing, and
the credential-key filter that keeps stock secrets out of the manifest.

Run (from the repository root):
    python3 -m unittest discover -s scripts/migration/o19/tests -t .
"""

import importlib.util
import contextlib
import io
import os
import re
import runpy
import sys
import tempfile
import types
import unittest
import json
from unittest import mock
from pathlib import Path

from carlos_ctl import o19etl, o19map_schema, o19roles

ROOT = Path(__file__).resolve().parents[4]
GEN = ROOT / "scripts" / "migration" / \
    "o19" / "generate_manifests.py"


def load_generator():
    spec = importlib.util.spec_from_file_location("generate_manifests", GEN)
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


class TestExplicitSourceCommit(unittest.TestCase):
    def test_quoted_reference_column_names_keep_spaces(self):
        """BC reference columns must not collapse into a single phantom Fee field."""
        schema = load_generator().Schema()
        schema.apply_create("sample", "`Fee Item` VARCHAR(255), `Fee Item Description` TEXT")
        self.assertEqual(schema.tables["sample"],
                         {"Fee Item": "VARCHAR(255)", "Fee Item Description": "TEXT"})

    def test_quoted_column_names_unescape_doubled_backticks(self):
        """A quoted name containing a backtick must not consume its declaration."""
        schema = load_generator().Schema()
        schema.apply_create("sample", "`legacy``name` VARCHAR(255), ordinary INT")
        self.assertEqual(schema.tables["sample"],
                         {"legacy`name": "VARCHAR(255)", "ordinary": "INT"})

    def test_block_comment_apostrophes_do_not_hide_or_invent_ddl(self):
        """Comments cannot change quote state or create executable declarations."""
        generator = load_generator()
        sql = "/* clinic's CREATE TABLE fake(id INT); */ CREATE TABLE real(id INT /* patient's note */);"
        statements = list(generator.walk_ddl(sql))
        self.assertEqual([(s.kind, s.table) for s in statements], [("create", "real")])
        self.assertIn("id INT", statements[0].body)
        sql = "/* clinic's comment */\n-- doctor's note\nCREATE TABLE real(id INT);"
        statements = list(generator.walk_ddl(generator.strip_line_comments(sql)))
        self.assertEqual([(s.kind, s.table) for s in statements], [("create", "real")])

    def test_escaped_quotes_do_not_expose_literal_ddl(self):
        """Both MySQL quote escape forms keep embedded DDL inside its literal."""
        generator = load_generator()
        for literal in (r"'clinic\'s ALTER TABLE fake ADD value INT;'", "'clinic''s ALTER TABLE fake ADD value INT;'", "'/* clinic comment */ ALTER TABLE fake ADD value INT;'"):
            with self.subTest(literal=literal):
                sql = "SET @sql=" + literal + "; CREATE TABLE real(id INT);"
                statements = list(generator.walk_ddl(sql))
                self.assertEqual([(s.kind, s.table) for s in statements], [("create", "real")])

    def test_dynamic_ddl_fragments_are_not_column_declarations(self):
        """Only the real ALTER following a CONCAT changes the parsed schema."""
        generator = load_generator()
        sql = "CREATE TABLE sample(id INT, value TEXT); SET @sql=CONCAT('ALTER TABLE sample MODIFY value LONGTEXT', ' NOT NULL'); ALTER TABLE sample MODIFY value MEDIUMTEXT;"
        statements = list(generator.walk_ddl(sql))
        self.assertEqual([s.kind for s in statements], ["create", "alter"])
        self.assertEqual(statements[1].body.strip(), "MODIFY value MEDIUMTEXT")

    def test_modify_tracks_type_default_nullability_and_position(self):
        schema = load_generator().Schema()
        schema.apply_create("sample", "id INT, value VARCHAR(1), tail INT")
        schema.apply_alter("sample", "MODIFY COLUMN `VALUE` VARCHAR(255) NOT NULL DEFAULT 'x' AFTER tail")
        self.assertEqual(list(schema.tables["sample"]), ["id", "tail", "value"])
        self.assertEqual(schema.tables["sample"]["value"], "VARCHAR(255) NOT NULL DEFAULT 'x'")
        schema.apply_alter("sample", "MODIFY value MEDIUMTEXT NULL FIRST")
        self.assertEqual(list(schema.tables["sample"]), ["value", "id", "tail"])
        self.assertEqual(schema.tables["sample"]["value"], "MEDIUMTEXT NULL")

    def test_modify_preserves_quoted_identifiers_and_unescapes_backticks(self):
        schema = load_generator().Schema()
        schema.feed("CREATE TABLE sample (`Fee Item` VARCHAR(1), `legacy``name` VARCHAR(1), tail INT);"
                    "ALTER TABLE sample MODIFY COLUMN `FEE ITEM` MEDIUMTEXT NULL FIRST,"
                    " MODIFY `legacy``name` TEXT NOT NULL AFTER tail;")
        self.assertEqual(list(schema.tables["sample"]), ["Fee Item", "tail", "legacy`name"])
        self.assertEqual(schema.tables["sample"]["Fee Item"], "MEDIUMTEXT NULL")
        self.assertEqual(schema.tables["sample"]["legacy`name"], "TEXT NOT NULL")

    def test_quoted_columns_survive_add_change_and_drop(self):
        for column_keyword in ("", "COLUMN "):
            with self.subTest(column_keyword=column_keyword):
                schema = load_generator().Schema()
                schema.feed("CREATE TABLE sample (id INT, `Fee Item` TEXT);")
                schema.apply_alter("sample", f"ADD {column_keyword}`legacy``name` INT PRIMARY KEY AFTER `Fee Item`")
                self.assertEqual(schema.tables["sample"], {"id": "INT", "Fee Item": "TEXT", "legacy`name": "INT PRIMARY KEY"})
                self.assertEqual(schema.pks["sample"], ["legacy`name"])
                schema.apply_alter("sample", f"CHANGE {column_keyword}`LEGACY``NAME` `renamed value` BIGINT")
                self.assertEqual(schema.tables["sample"], {"id": "INT", "Fee Item": "TEXT", "renamed value": "BIGINT"})
                self.assertEqual(schema.pks["sample"], ["renamed value"])
                schema.apply_alter("sample", f"DROP {column_keyword}`RENAMED VALUE`")
                self.assertEqual(schema.tables["sample"], {"id": "INT", "Fee Item": "TEXT"})
                self.assertNotIn("sample", schema.pks)

    def test_parenthesized_add_and_drop_accept_quoted_reserved_columns(self):
        schema = load_generator().Schema()
        schema.feed("CREATE TABLE sample (id INT);"
                    "ALTER TABLE sample ADD (`Fee Item` TEXT, `legacy``name` INT, `key` INT);"
                    "ALTER TABLE sample DROP COLUMN `legacy``name`, DROP COLUMN `key`;")
        self.assertEqual(schema.tables["sample"], {"id": "INT", "Fee Item": "TEXT"})

    def test_empty_or_malformed_source_commit_is_refused_before_generation(self):
        generator = load_generator()
        for commit in ("", "abc", "A" * 40):
            with self.subTest(commit=commit):
                errors = io.StringIO()
                with mock.patch.object(sys, "argv", [str(GEN), "--oscar-src", "unused", "--oscar-commit", commit]), \
                        mock.patch.object(generator, "build_profile") as build, \
                        contextlib.redirect_stderr(errors), self.assertRaises(SystemExit) as refusal:
                    generator.main()
                self.assertEqual(refusal.exception.code, 2)
                self.assertIn("--oscar-commit must be a full lowercase commit SHA", errors.getvalue())
                build.assert_not_called()


#: the parsed CARLOS schema, kept because the parse is the expensive
#: thing in this module (~30 s over the whole Flyway set) and more than
#: one class needs the real column definitions
_CARLOS_SCHEMA = []


def carlos_schema(gen):
    """CARLOS's own columns as the generator reads them: common + on,
    in Flyway order, `tables[t][col]` holding the whole definition."""
    if not _CARLOS_SCHEMA:
        _CARLOS_SCHEMA.append(gen.load_schema(gen.carlos_migration_files(
            [gen.MIGRATION_DIR / "common", gen.MIGRATION_DIR / "on"])))
    return _CARLOS_SCHEMA[0]


@unittest.skipUnless(GEN.is_file(), "generator not in this checkout")
class TestGenerator(unittest.TestCase):

    """Contracts of the repo-side manifest generator.

    Flyway ordering, the CREATE/ALTER parsing the CARLOS side is built
    from, the seed counters the pristine gate depends on, and the
    secret-key filter that keeps stock credentials out of the shipped
    manifest."""
    @classmethod
    def setUpClass(cls):
        cls.gen = load_generator()

    def test_ctl_module_rejects_unapproved_names(self):
        for name in ("os", "o19props", "o19_preflight.extra", "../o19_preflight", ""):
            with self.subTest(name=name), self.assertRaises(ValueError):
                self.gen.ctl_module(name)

    def test_ctl_module_loads_standalone_properties_parser(self):
        module = self.gen.ctl_module("o19_preflight")
        self.assertEqual(module.__name__, "carlos_ctl.o19_preflight")
        self.assertEqual(dict(module.parse_properties_text("key=value\n")),
                         {"key": "value"})

    def test_verification_scripts_prefer_checkout_to_installed_cli(self):
        checkout = "/fixture/pinned-checkout"
        installed = "/usr/lib/carlos-ctl"
        for script in ("verify_client_transport.py", "verify_sql_semantics.py", "tests/__init__.py"):
            for present in (False, True):
                initial = [p for p in sys.path if p not in (checkout, installed)]
                if present:
                    initial.append(checkout)
                with self.subTest(script=script, checkout_already_in_path=present), \
                        mock.patch.dict(os.environ, CARLOS_CTL_SRC=checkout), \
                        mock.patch("os.path.isdir", return_value=True), \
                        mock.patch.object(sys, "path", initial[:]):
                    # Import the real verification script without invoking main:
                    # no database connection is opened by these modules.
                    runpy.run_path(str(GEN.parent / script))
                    self.assertEqual(sys.path[0], checkout)
                    self.assertEqual(sys.path[-1], installed)
                    self.assertEqual(sys.path.count(checkout), 1)

    def test_generator_moves_explicit_checkout_ahead_of_existing_paths(self):
        checkout = "/fixture/pinned-checkout"
        with mock.patch.dict(os.environ, CARLOS_CTL_SRC=checkout), \
                mock.patch.object(self.gen, "CTL_SRC", None), \
                mock.patch.object(Path, "is_dir", return_value=True), \
                mock.patch.object(sys, "path", ["/another-checkout", checkout]):
            self.gen.ctl_module("o19_preflight")
            self.assertEqual(sys.path, [checkout, "/another-checkout", "/usr/lib/carlos-ctl"])

    def test_flyway_files_sort_by_numeric_version(self):
        names = ["V1.0.10__a.sql", "V1.0.2__b.sql", "V1__base.sql",
                 "V1.0.9__c.sql", "V1.0.13__d.sql"]
        ordered = sorted((Path(n) for n in names),
                         key=self.gen.flyway_version)
        self.assertEqual([p.name for p in ordered],
                         ["V1__base.sql", "V1.0.2__b.sql", "V1.0.9__c.sql",
                          "V1.0.10__a.sql", "V1.0.13__d.sql"])

    def test_migration_dirs_are_merged_in_version_order(self):
        files = self.gen.carlos_migration_files(
            [self.gen.MIGRATION_DIR / "common",
             self.gen.MIGRATION_DIR / "on"])
        versions = [self.gen.flyway_version(f) for f in files]
        self.assertEqual(versions, sorted(versions))
        self.assertTrue(files[0].name.startswith("V1__"))

    def test_add_column_if_not_exists_records_the_real_column(self):
        schema = self.gen.Schema("skip")
        schema.feed("CREATE TABLE t (id INT NOT NULL PRIMARY KEY);\n"
                    "ALTER TABLE t ADD COLUMN IF NOT EXISTS direction "
                    "VARCHAR(8) NOT NULL DEFAULT 'out';\n"
                    "ALTER TABLE t ADD IF NOT EXISTS `flag` TINYINT;\n")
        cols = schema.tables["t"]
        self.assertIn("direction", cols)
        self.assertIn("flag", cols)
        self.assertNotIn("IF", cols)
        self.assertNotIn("if", cols)

    def test_parenthesized_add_column_form_is_parsed(self):
        schema = self.gen.Schema("skip")
        schema.feed("CREATE TABLE t (id INT NOT NULL PRIMARY KEY);\n"
                    "ALTER TABLE t ADD COLUMN (a INT, b VARCHAR(5));\n"
                    "ALTER TABLE t ADD (c DATE);\n")
        self.assertEqual(sorted(schema.tables["t"]), ["a", "b", "c", "id"])

    def test_tab_after_double_dash_starts_a_comment(self):
        stripped = self.gen.strip_line_comments(
            "SELECT 1;\n--\tCREATE TABLE gone (x INT);\nSELECT 2;\n")
        self.assertNotIn("gone", stripped)
        self.assertIn("SELECT 2", stripped)

    def test_seed_counter_ignores_comments_between_tuples(self):
        text = ("INSERT INTO `t` VALUES\n(1,'a'),\n(2,'b'),\n"
                "-- a note between tuples\n(3,'c');\n")
        stripped = self.gen.strip_line_comments(text)
        self.assertEqual(self.gen.count_insert_rows(stripped), {"t": 3})

    def test_seed_counter_counts_insert_ignore_tuples(self):
        # forward migrations seed whole lookup tables with INSERT IGNORE
        # (V1.0.5: bed_type, lst_*); skipping them left copy-class floors
        # of 0 that every Flyway-built target violated at P0
        text = ("INSERT INTO `t` VALUES (1,'a'),(2,'b');\n"
                "INSERT IGNORE INTO `t` (a, b) VALUES (3,'c');\n"
                "INSERT IGNORE INTO `u` VALUES (1,'z');\n")
        self.assertEqual(self.gen.count_insert_rows(text), {"t": 3, "u": 1})

    def test_seed_string_column_reads_the_quoted_field(self):
        text = ("INSERT INTO `secRole` VALUES (1,'doctor','doctor'),"
                "(2,'Site Manager','Site Manager'),\n(3,'O\\'Neil','x'),"
                "(4,'O''Brien','x'),(5,'back\\\\slash','x');\n"
                "INSERT INTO `other` VALUES (9,'nope','n');\n")
        self.assertEqual(self.gen.seed_string_column(
            text, "secRole", ["role_no", "role_name", "description"], "role_name"),
                         ["doctor", "Site Manager", "O'Neil", "O'Brien",
                          "back\\slash"])

    def test_prevention_type_map_parses_direct_updates_only(self):
        text = ("UPDATE preventions SET prevention_type = 'Inf' WHERE "
                "prevention_type = 'Flu';\n"
                "UPDATE preventions SET prevention_type = 'Inf' WHERE "
                "prevention_type = 'Influenza';\n"
                "UPDATE preventionsExt pe JOIN preventions p ON pe.id = p.id "
                "SET pe.val = 'x' WHERE p.prevention_type NOT IN ('Inf');\n")
        self.assertEqual(self.gen.parse_prevention_type_map(text),
                         {"Flu": "Inf", "Influenza": "Inf"})
        with self.assertRaises(SystemExit):
            self.gen.parse_prevention_type_map(
                text + "UPDATE preventions SET prevention_type = 'Var' "
                       "WHERE prevention_type = 'Flu';\n")

    def test_prevention_items_parser_reads_item_names(self):
        xml = ('<items><item\n  name="Inf"\n  desc="flu"/>'
               '<item name="Var" desc="v"/><other name="no"/></items>')
        self.assertEqual(self.gen.parse_prevention_items(xml),
                         ["Inf", "Var"])

    def test_secret_key_filter(self):
        secret = ("db_password", "hcv.service.pass", "clinicaid_api_key",
                  "hcv.service.conformanceKey", "PGP_KEY", "email.password",
                  "hcv.service.user", "TOMCAT_KEYSTORE_PASSWORD")
        plain = ("password_min_length", "mandatory_password_reset",
                 "casemgmt.note.password.enabled", "email.host",
                 "billregion", "IGNORE_PASSWORD_REQUIREMENTS")
        for k in secret:
            self.assertTrue(self.gen.is_secret_key(k), k)
        for k in plain:
            self.assertFalse(self.gen.is_secret_key(k), k)

    def test_divergent_carlos_defaults_are_derived_from_the_shipped_file(
            self):
        # the manifest's CARLOS_DEFAULTS must come from the file the deb
        # installs as /etc/carlos-emr/carlos.properties, not from a
        # hand-kept list: an edit there changes what wins after cutover
        from carlos_ctl import o19map_props
        carlos = self.gen.parse_properties(self.gen.CARLOS_PROPERTIES)
        ov = self.gen.load_module(GEN.parent / "overrides_props.py")
        derived = self.gen.divergent_carlos_defaults(
            o19map_props.O19_DEFAULTS, carlos, ov)
        self.assertEqual(derived, o19map_props.CARLOS_DEFAULTS)
        self.assertIn("CONSULTATION_AUTO_INCLUDE_ALLERGIES", derived)
        # a key whose stock values agree is not divergent
        self.assertNotIn("billregion", derived)

    def test_only_carry_keys_become_divergent_carlos_defaults(self):
        ov = types.SimpleNamespace(
            KEYS={"kept": {"d": "carry"},
                  "owned": {"d": "deploy-owned"},
                  "same": {"d": "carry"}},
            PREFIX_RULES=[("pfx.", {"d": "carry"})])
        derived = self.gen.divergent_carlos_defaults(
            {"kept": "a", "owned": "a", "same": "a", "pfx.k": "a",
             "absent": "a"},
            {"kept": "b", "owned": "b", "same": "a", "pfx.k": "b"},
            ov)
        self.assertEqual(derived, {"kept": "b", "pfx.k": "b"})

    def test_exempt_keys_are_not_listed_as_divergent_carlos_defaults(self):
        ov = types.SimpleNamespace(
            KEYS={"kept": {"d": "carry"}, "exempt": {"d": "carry"}},
            PREFIX_RULES=[],
            DIVERGENCE_REPORT_EXEMPT={"exempt": "why"})
        derived = self.gen.divergent_carlos_defaults(
            {"kept": "a", "exempt": "a"}, {"kept": "b", "exempt": "b"}, ov)
        self.assertEqual(derived, {"kept": "b"})

    def test_every_exempt_key_is_a_divergent_carry_key(self):
        # an exemption that no longer suppresses anything is stale curation
        carlos = self.gen.parse_properties(self.gen.CARLOS_PROPERTIES)
        ov = self.gen.load_module(GEN.parent / "overrides_props.py")
        from carlos_ctl import o19map_props
        for key in ov.DIVERGENCE_REPORT_EXEMPT:
            self.assertEqual(self.gen.overlay_disposition(key, ov), "carry", key)
            self.assertNotEqual(o19map_props.O19_DEFAULTS[key],
                                carlos[key], key)
            self.assertNotIn(key, o19map_props.CARLOS_DEFAULTS, key)

    def test_bundle_renames_are_verified_against_the_carlos_bundle(self):
        # a target that does not exist would carry a token resolving to ""
        # into every signed note, so it must not be emitted at all
        from carlos_ctl import o19map_props
        carlos = self.gen.parse_properties(self.gen.CARLOS_RESOURCE_BUNDLE)
        for old, new in o19map_props.BUNDLE_KEY_RENAMES.items():
            self.assertIn(new, carlos, old)
            self.assertNotIn(old, carlos, old)

    def test_bundle_renames_drop_keys_carlos_no_longer_defines(self):
        ov = types.SimpleNamespace(
            BUNDLE_PREFIX_RENAMES=[("oldNs.", "newNs.")])
        renames = self.gen.bundle_key_renames(
            {"oldNs.kept": "x", "oldNs.gone": "y", "other.key": "z"},
            {"newNs.kept": "x", "other.key": "z"}, ov)
        self.assertEqual(renames, {"oldNs.kept": "newNs.kept"})

    def test_a_stale_or_pointless_bundle_rename_is_refused(self):
        stale = types.SimpleNamespace(
            BUNDLE_PREFIX_RENAMES=[("noSuchNs.", "newNs.")])
        with self.assertRaises(SystemExit):
            self.gen.bundle_key_renames({"oldNs.k": "x"}, {}, stale)
        pointless = types.SimpleNamespace(
            BUNDLE_PREFIX_RENAMES=[("oldNs.", "newNs.")])
        with self.assertRaises(SystemExit):
            self.gen.bundle_key_renames(
                {"oldNs.k": "x"}, {"oldNs.k": "x", "newNs.k": "x"},
                pointless)

    def test_generated_manifests_carry_no_wall_clock_stamp(self):
        for name in self.gen.MANIFEST_FILES.values():
            text = (self.gen.MANIFEST_DIR / name).read_text(encoding="utf-8")
            self.assertNotIn("GENERATED_AT", text)
            self.assertNotIn("generated_at", text)

    def test_seed_rows_fill_listed_or_positional_columns(self):
        """Read INSERT tuples by their column list, or by position."""
        text = ("insert into appointment_status (status, description) "
                "values ('a', 'One'),('b','Two');\n"
                "INSERT INTO `appointment_status` VALUE ('f','Six',NULL,3);")
        rows = self.gen.seed_rows(text, "appointment_status",
                                  ["status", "description", "color", "n"])
        self.assertEqual(rows, [
            {"status": "a", "description": "One"},
            {"status": "b", "description": "Two"},
            {"status": "f", "description": "Six", "color": None, "n": 3}])

    def test_seed_rows_refuse_what_they_cannot_read_exactly(self):
        """A stock value must be exact, never approximated."""
        with self.assertRaises(SystemExit):
            self.gen.seed_rows("insert into t values (now());", "t", ["a"])
        with self.assertRaises(SystemExit):
            self.gen.seed_rows("insert into t values (1, 2);", "t", ["a"])

    def test_seed_literals_decode_mariadb_string_escapes(self):
        self.assertEqual(self.gen.sql_scalar(r"'a\0\b\n\r\t\Z\\\'\"\%\_''b'"),
                         "a\0\b\n\r\t\x1a\\'\"\\%\\_'b")
        self.assertEqual(self.gen.sql_scalar('"double""quote"'), 'double"quote')
        with self.assertRaises(SystemExit):
            self.gen.sql_scalar(r"'unknown\q'")
        with self.assertRaises(SystemExit):
            self.gen.sql_scalar("'one' 'two'")

    def test_seed_string_column_honors_reordered_named_columns(self):
        sql = ("INSERT INTO appointment_status (`description`, `STATUS`) "
               "VALUES ('Confirmed','h');\n"
               "INSERT INTO appointment_status (description) VALUES ('No code');\n"
               "INSERT INTO appointment_status VALUES ('A','Active');")
        self.assertEqual(self.gen.seed_string_column(
            sql, "appointment_status", ["status", "description"], "status"), ["h", "A"])
        with self.assertRaises(SystemExit):
            self.gen.seed_string_column(
                "INSERT INTO appointment_status VALUES (LOWER('A'));",
                "appointment_status", ["status", "description"], "status")

    def test_stock_rows_detect_updates_relative_to_the_checkout(self):
        schema = self.gen.Schema()
        schema.apply_create("appointment_status", "status CHAR(1), description VARCHAR(20)")
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory) / "updates" / "oscar"
            (root / "updates").mkdir(parents=True)
            seed = root / "seed.sql"
            update = root / "updates" / "add_status.sql"
            seed.write_text("INSERT INTO appointment_status VALUES ('a','Active');")
            update.write_text("INSERT INTO appointment_status VALUE ('f','Future');")
            rows, fresh = self.gen.stock_rows(
                root, [seed, update], schema, "appointment_status", ["status", "description"])
        self.assertEqual(rows, [["a", "Active"], ["f", "Future"]])
        self.assertEqual(fresh, ["a"])

    def test_column_default_reads_the_declared_default(self):
        """An omitted column takes its default, or NULL if nullable."""
        self.assertEqual(self.gen.column_default(
            "t", "c", "int(1) NOT NULL default 0"), 0)
        self.assertEqual(self.gen.column_default(
            "t", "c", "varchar(5) default 'x'"), "x")
        self.assertIsNone(self.gen.column_default("t", "c", "varchar(5)"))
        with self.assertRaises(SystemExit):
            self.gen.column_default("t", "c", "char(1) NOT NULL")

    def test_shipped_status_rules_hold_both_stock_generations(self):
        """Issue #6479 A: upgraded and fresh OSCAR rows both count as
        stock, and CARLOS's own additions are named."""
        import json
        data = json.loads((self.gen.MANIFEST_DIR / "o19map_schema.json")
                          .read_text(encoding="utf-8"))
        rules = data["APPOINTMENT_STATUS_RULES"]
        self.assertEqual(rules["columns"][0], "status")
        self.assertEqual(rules["carlos_added"], ["f", "h"])
        stock = {tuple(r) for r in rules["stock"]}
        cols = rules["columns"]
        here = [r for r in stock if r[0] == "H"]
        self.assertEqual(len(here), 2, here)
        self.assertIn(None, {r[cols.index("short_letters")] for r in here})
        self.assertIn(("f", "Custumized 6"), {r[:2] for r in stock})
        entry = data["TABLES"]["appointment_status"]
        self.assertEqual(entry["exact_keys"], ["status"])
        self.assertEqual(entry["clinic_wins"]["cols"], cols[1:])
        self.assertEqual(entry["clinic_wins"]["stock"], rules["stock"])
        preflight = json.loads((self.gen.MANIFEST_DIR / "o19_preflight.json")
                               .read_text(encoding="utf-8"))
        self.assertEqual(preflight["APPOINTMENT_STATUS_RULES"], rules)

    def test_shipped_code_tables_are_merged_and_checked(self):
        """Issue #6479 B/C: lab mappings and code tables carry the
        clinic's own rows, and every registry code table is checked."""
        import json
        data = json.loads((self.gen.MANIFEST_DIR / "o19map_schema.json")
                          .read_text(encoding="utf-8"))
        self.assertEqual(data["DX_CODE_TABLES"], {
            "icd9": "icd9", "icd10": "icd10", "ichppccode": "ichppccode"})
        profiles = [data] + list(data["PROFILES"].values())
        for profile in profiles:
            tables = profile["TABLES"]
            for name in ("icd9", "icd10", "ichppccode", "OscarCode",
                         "measurementMap"):
                with self.subTest(province=profile["O19_PROFILE"], table=name):
                    self.assertEqual(tables[name]["class"], "merge")
            self.assertEqual(tables["measurementMap"]["merge_keys"],
                             ["lab_type", "ident_code", "loinc_code"])

    def test_shipped_manifests_carry_the_format_and_kind(self):
        """Require the supported envelope format and kind for every shipped manifest."""
        # the loader in carlos-ctl refuses anything else before reading a
        # data key; the envelope is the whole cross-package contract
        import json
        for kind, name in self.gen.MANIFEST_FILES.items():
            data = json.loads((self.gen.MANIFEST_DIR / name).read_text(
                encoding="utf-8"))
            self.assertEqual(data["format"], self.gen.manifest_format(kind),
                             name)
            self.assertEqual(data["kind"], kind, name)

    def test_shipped_manifests_are_what_the_emitter_writes(self):
        # emit_json is the only writer: byte-stable re-serialisation of
        # the checked-in content (the --check contract, minus the O19
        # checkout the tables themselves need)
        import json
        for kind, name in self.gen.MANIFEST_FILES.items():
            text = (self.gen.MANIFEST_DIR / name).read_text(encoding="utf-8")
            data = json.loads(text)
            body = {k: v for k, v in data.items()
                    if k not in ("format", "kind", "generator")}
            self.assertEqual(self.gen.emit_json(kind, body), text, name)

    def test_the_preflight_block_renders_from_the_shipped_manifest(self):
        # the checked-in JSON must render to a block the standalone file
        # can carry (79 columns, every name present)
        import json
        text = (self.gen.MANIFEST_DIR / "o19_preflight.json").read_text(
            encoding="utf-8")
        data = json.loads(text)
        block = self.gen.render_preflight_block(data)
        for name in self.gen.PREFLIGHT_BLOCK_NAMES:
            self.assertIn("\n{0} = ".format(name), block)
        self.assertTrue(block.startswith(self.gen.MARKER_BEGIN))
        self.assertTrue(block.endswith(self.gen.MARKER_END))

    def test_the_cli_renders_the_block_byte_for_byte_like_the_generator(self):
        # carlos_ctl.o19manifest.render_preflight_block is a copy of the
        # generator's; --write-standalone depends on the two agreeing
        import json
        from carlos_ctl import o19manifest
        data = json.loads((self.gen.MANIFEST_DIR / "o19_preflight.json")
                          .read_text(encoding="utf-8"))
        self.assertEqual(o19manifest.render_preflight_block(data),
                         self.gen.render_preflight_block(data))
        self.assertEqual(tuple(o19manifest.PREFLIGHT_BLOCK_NAMES),
                         tuple(self.gen.PREFLIGHT_BLOCK_NAMES))
        self.assertEqual(tuple(o19manifest.PREFLIGHT_PROFILE_NAMES),
                         tuple(self.gen.PREFLIGHT_PROFILE_NAMES))


@unittest.skipUnless(GEN.is_file(), "generator not in this checkout")
class TestTheDdlParser(unittest.TestCase):

    """Parse cases where getting it wrong drops a column silently.

    A column the parser cannot see is not copied, not listed as
    `dropped`, not shadow-captured and invisible to the unruled-rename
    gate -- a silent data drop, not a parse warning."""

    @classmethod
    def setUpClass(cls):
        cls.gen = load_generator()

    def parse(self, ddl, mode="union"):
        schema = self.gen.Schema(mode)
        schema.feed(ddl)
        return schema

    def test_alter_table_if_exists_only_changes_profiles_with_the_table(self):
        ddl = ("ALTER TABLE IF EXISTS ereferral_request "
               "ADD COLUMN IF NOT EXISTS needs_in_person_visit TINYINT(1) NOT NULL DEFAULT 0;")
        ontario = self.parse("CREATE TABLE ereferral_request (id BIGINT);" + ddl)
        self.assertEqual(list(ontario.tables["ereferral_request"]), ["id", "needs_in_person_visit"])
        self.assertEqual(self.parse(ddl).tables, {})

    def test_a_backticked_reserved_word_is_a_column_not_a_constraint(self):
        # MySQL requires the quoting precisely so a column may be called
        # `key`; O19 has one (phr_document_ext.`key`)
        s = self.parse("CREATE TABLE t (`id` int, `key` varchar(255), "
                       "`value` text, PRIMARY KEY (`id`));")
        self.assertEqual(sorted(s.tables["t"]), ["id", "key", "value"])
        self.assertEqual(s.pks["t"], ["id"])

    def test_an_unquoted_constraint_clause_is_still_not_a_column(self):
        # the other direction: the fix must not turn KEY/UNIQUE clauses
        # into columns called "key" and "unique"
        s = self.parse("CREATE TABLE t (id int, name varchar(20), "
                       "PRIMARY KEY (id), KEY name_idx (name), "
                       "UNIQUE KEY u (name));")
        self.assertEqual(sorted(s.tables["t"]), ["id", "name"])
        self.assertEqual(s.pks["t"], ["id"])

    def test_a_primary_key_with_an_index_prefix_keeps_the_bare_name(self):
        s = self.parse("CREATE TABLE t (`code` varchar(64), "
                       "PRIMARY KEY (`code`(20)));")
        self.assertEqual(s.pks["t"], ["code"])

    # --- the three defects the MariaDB oracle found -------------------
    # scripts/migration/o19/verify_ddl_parse.py replays this corpus
    # through a real server and compares; each case below is one
    # disagreement it reported, kept here so the suite catches a
    # regression without needing a database.

    def test_a_primary_key_names_the_column_whatever_its_case(self):
        # update-hsfo.sql declares `ID` and writes `PRIMARY KEY (id)`.
        # MySQL resolves the reference case-insensitively, so the key is
        # `ID`; recording `id` left pks[t][0] naming no column at all,
        # and the surrogate-key check looks that name up in tables[t].
        s = self.parse("CREATE TABLE t (ID int(10) NOT NULL "
                       "auto_increment, x varchar(10), PRIMARY KEY (id));")
        self.assertEqual(s.pks["t"], ["ID"])
        self.assertIn(s.pks["t"][0], s.tables["t"])

    def test_a_primary_key_naming_no_column_is_dropped(self):
        # MySQL refuses such a CREATE outright, so carrying the name
        # forward could only mislead a later lookup
        s = self.parse("CREATE TABLE t (a int, PRIMARY KEY (nosuch));")
        self.assertNotIn("t", s.pks)

    def test_an_add_primary_key_may_carry_an_index_name(self):
        # update-2012-10-30.sql writes `ADD PRIMARY KEY
        # billcenter_code(billcenter_code)`. MySQL accepts the name and
        # discards it; the parser used to reject the whole clause, so
        # billcenter came out with no primary key at all.
        s = self.parse(
            "CREATE TABLE billcenter (billcenter_code varchar(10) NOT NULL,"
            " x int);"
            "ALTER TABLE billcenter ADD PRIMARY KEY"
            " billcenter_code(billcenter_code);")
        self.assertEqual(s.pks["billcenter"], ["billcenter_code"])

    def test_an_unnamed_add_primary_key_still_parses(self):
        # the optional name must not eat the column list
        s = self.parse("CREATE TABLE t (a int NOT NULL, b int NOT NULL);"
                       "ALTER TABLE t ADD PRIMARY KEY (a, b);")
        self.assertEqual(s.pks["t"], ["a", "b"])

    def test_add_column_after_lands_where_mysql_puts_it(self):
        # 27 ALTERs in the O19 corpus position a column this way;
        # appending instead describes a table the clinic does not have
        s = self.parse(
            "CREATE TABLE vacancy (id int, templateId int, status int);"
            "ALTER TABLE vacancy ADD vacancyName VARCHAR(255) NOT NULL "
            "AFTER id;")
        self.assertEqual(list(s.tables["vacancy"]),
                         ["id", "vacancyName", "templateId", "status"])
        # ...and the position clause is not left inside the type text,
        # which default_nondefault_expr() and the surrogate-key check read
        self.assertNotIn("AFTER", s.tables["vacancy"]["vacancyName"])

    def test_add_column_first_lands_at_the_front(self):
        s = self.parse("CREATE TABLE t (a int, b int);"
                       "ALTER TABLE t ADD COLUMN z int FIRST;")
        self.assertEqual(list(s.tables["t"]), ["z", "a", "b"])

    def test_add_column_after_an_unknown_column_still_keeps_it(self):
        # a real server would refuse the statement, so there is no right
        # position to choose -- but losing the column would be worse
        s = self.parse("CREATE TABLE t (a int);"
                       "ALTER TABLE t ADD COLUMN z int AFTER nosuch;")
        self.assertEqual(list(s.tables["t"]), ["a", "z"])

    def test_change_column_matches_the_name_case_insensitively(self):
        # update-2012-11-11.sql: `change name name varchar(100)` against a
        # column declared NAME renames it to lowercase. Matching
        # case-sensitively left the old spelling standing.
        s = self.parse("CREATE TABLE t (TEMPLATE_ID int, NAME varchar(50));"
                       "ALTER TABLE t CHANGE name name varchar(100) NOT "
                       "NULL;")
        self.assertEqual(list(s.tables["t"]), ["TEMPLATE_ID", "name"])

    def test_a_renamed_column_takes_the_primary_key_with_it(self):
        # the other half of the case-insensitive CHANGE fix: leaving the old
        # spelling in pks names a column that no longer exists, and the
        # surrogate-key detection looks that name up in tables[t]
        s = self.parse("CREATE TABLE t (ID int, x int, PRIMARY KEY (id));"
                       "ALTER TABLE t CHANGE id ident int NOT NULL;")
        self.assertEqual(s.pks["t"], ["ident"])
        self.assertIn(s.pks["t"][0], s.tables["t"])

    def test_dropping_the_key_column_drops_the_key(self):
        s = self.parse("CREATE TABLE t (ID int, x int, PRIMARY KEY (id));"
                       "ALTER TABLE t DROP COLUMN ID;")
        self.assertEqual(list(s.tables["t"]), ["x"])
        self.assertNotIn("t", s.pks)

    def test_drop_primary_key_actually_drops_it(self):
        # invisible until the oracle compared keys on ALTERs: seven tables
        # in the O19 update history drop their key this way, and the
        # generic DROP COLUMN branch never sees the clause because its
        # keyword guard excludes "primary"
        s = self.parse("CREATE TABLE t (sdate date, p varchar(6), "
                       "PRIMARY KEY (sdate));"
                       "ALTER TABLE t DROP PRIMARY KEY;")
        self.assertNotIn("t", s.pks)

    def test_an_added_column_can_declare_the_key_inline(self):
        s = self.parse("CREATE TABLE t (sdate date, PRIMARY KEY (sdate));"
                       "ALTER TABLE t DROP PRIMARY KEY;"
                       "ALTER TABLE t ADD COLUMN id int(6) NOT NULL "
                       "auto_increment primary key;")
        self.assertEqual(s.pks["t"], ["id"])
        self.assertIn("id", s.tables["t"])

    def test_add_primary_key_as_its_own_clause(self):
        # reportTemplates drops the key and re-adds it in one statement
        s = self.parse("CREATE TABLE t (templateid int, x int);"
                       "ALTER TABLE t CHANGE templateid templateid int(11) "
                       "NOT NULL auto_increment, ADD PRIMARY KEY(templateid);")
        self.assertEqual(s.pks["t"], ["templateid"])

    def test_drop_column_matches_the_name_case_insensitively(self):
        s = self.parse("CREATE TABLE t (a int, NAME varchar(50));"
                       "ALTER TABLE t DROP COLUMN name;")
        self.assertEqual(list(s.tables["t"]), ["a"])


@unittest.skipUnless(GEN.is_file(), "generator not in this checkout")
class TestTheDdlOracleStaysUsable(unittest.TestCase):

    """verify_ddl_parse.py is a maintainer tool with no CI job, so the
    cheapest thing that keeps it from rotting is checking that it still
    imports and that its pure helpers still do what the oracle needs.

    The comparison itself needs a MariaDB and is not run here; see
    scripts/migration/o19/README.md."""

    @classmethod
    def setUpClass(cls):
        spec = importlib.util.spec_from_file_location(
            "verify_ddl_parse", GEN.parent / "verify_ddl_parse.py")
        cls.mod = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(cls.mod)

    def test_a_create_is_retargeted_at_the_probe_table(self):
        # the probe name is what lets one statement be replayed without
        # colliding with the real table or an earlier revision of itself
        for sql in ("CREATE TABLE `t` (a int)",
                    "create table if not exists t (a int)",
                    "CREATE TABLE IF NOT EXISTS `t` (a int)"):
            got = self.mod.probe_create(sql, "p7")
            self.assertTrue(got.startswith("CREATE TABLE `p7` ("), got)
            self.assertNotIn("`t`", got)

    def test_an_alter_is_retargeted_at_the_probe_table(self):
        for sql in ("ALTER TABLE t ADD c int", "ALTER TABLE IF EXISTS `t` ADD c int"):
            self.assertEqual(self.mod.probe_alter(sql, "p7"), "ALTER TABLE `p7` ADD c int")

    def test_both_oracle_failures_are_reported_not_just_the_first(self):
        """An unbuildable probe used to `return 1` before the
        DISAGREEMENTS block, so a run carrying one of each printed the
        lesser finding, dropped the scratch schema holding the greater
        one, and left the maintainer reading "fix scaffold()" with no
        hint that the parse also disagreed with MariaDB."""
        mismatch = ("create", "oscarinit.sql", "demographic",
                    ["a"], ["b"], None, None)
        out, err, rc, keep = self.mod.summarise(9, 1, 2, [mismatch], "scr")
        text = "\n".join(out)
        self.assertIn("DISAGREEMENTS (1)", text)
        self.assertIn("NOT CHECKED", "\n".join(err))
        self.assertEqual(rc, 1)
        # and the schema that holds the disagreement survives the run
        self.assertTrue(keep)
        self.assertIn("kept for inspection", text)

    def test_the_oracle_says_ok_only_when_everything_was_checked(self):
        out, err, rc, keep = self.mod.summarise(9, 1, 0, [], "scr")
        self.assertIn("OK - the generator's parse agrees", "\n".join(out))
        self.assertEqual((rc, keep, err), (0, False, []))
        # an unchecked statement is never a pass, and never says OK
        out, err, rc, keep = self.mod.summarise(9, 1, 2, [], "scr")
        self.assertNotIn("OK -", "\n".join(out))
        self.assertEqual((rc, keep), (1, False))

    def test_a_setup_failure_exits_with_the_documented_status(self):
        # the module docstring reserves 1 for "the parse disagreed" and 2
        # for a usage or connection error; `raise SystemExit("text")`
        # exits 1, which would report a dead client as a generator bug
        with self.assertRaises(SystemExit) as caught:
            self.mod.fail("no server")
        self.assertEqual(caught.exception.code, 2)

    def test_a_password_in_argv_is_named_back_to_the_operator(self):
        # the message quotes what it refuses, so a bare --password must
        # come back as --password and not as the first two characters
        self.assertEqual(self.mod.reject_credential_args(
            ["--password"]), ["--password"])
        self.assertEqual(self.mod.reject_credential_args(
            ["--password=hunter2"]), ["--password"])
        self.assertEqual(self.mod.reject_credential_args(["-phunter2"]), ["-p"])
        # the BARE form is the one that makes the client PROMPT, which in
        # a scripted oracle run means an indefinite wait on stdin
        self.assertEqual(self.mod.reject_credential_args(["-p"]), ["-p"])

    def test_passwords_containing_equals_are_not_reflected(self):
        self.assertEqual(self.mod.reject_credential_args([
            "-pSECRET=tail", "--passwordSECRET=tail", "--password=SECRET=tail",
        ]), ["-p", "--password", "--password"])

    def test_an_innocent_client_argument_is_left_alone(self):
        # --protocol starts with "-p" too; refusing it would block a
        # legitimate invocation
        self.assertEqual(self.mod.reject_credential_args(
            ["-uroot", "--protocol=tcp", "--socket=/run/m.sock"]), [])

    def test_the_scaffold_preserves_column_order_and_quotes_names(self):
        got = self.mod.scaffold("p1", ["id", "we`ird"])
        self.assertEqual(
            got,
            "CREATE TABLE `p1` (`id` varchar(1), `we``ird` varchar(1)) "
            "ENGINE=MyISAM;")
        self.assertEqual(self.mod.scaffold("p1", []), "")

    def test_the_scaffold_can_build_the_widest_form_in_the_corpus(self):
        """A probe the server refuses is a statement the oracle never
        checks, and the widest tables are the encounter forms -- exactly
        where a mis-parsed column is a clinical field silently dropped.

        Both limits are real and both were hit: at varchar(191) the
        65535-byte row cap refused every table past 85 columns, and on
        InnoDB the 1017-column cap refused the forms past that. The
        oracle now counts an unbuildable probe as a failure, so this
        test is the database-free half of the same guard."""
        wide = ["c{0}".format(i) for i in range(1515)]
        got = self.mod.scaffold("p1", wide)
        widths = set(int(w) for w in re.findall(r"varchar\((\d+)\)", got))
        self.assertEqual(widths, {1}, "one declared width, and a narrow one")
        # utf8mb4 charges 4 bytes per character plus a 2-byte length
        row_bytes = len(wide) * (max(widths) * 4 + 2)
        self.assertLess(row_bytes, 65535,
                        "the probe would be refused: row size too large")
        self.assertIn("ENGINE=MyISAM", got,
                      "InnoDB stops at 1017 columns; the corpus goes past it")


@unittest.skipUnless(GEN.is_file(), "generator not in this checkout")
class TestTheEntityNameCheckerReadsTheRightMember(unittest.TestCase):

    """check-entity-names.py compares each entity's Java property against
    the DB column the manifest carries, so reading the WRONG property
    turns the audit into noise -- and silently: a mismatch it invents is
    indistinguishable from one it found.

    JPA reads @Column from the field or from the getter, per entity. On a
    getter-annotated entity the field pattern used to win anyway, because
    `return providerNo;` in the getter body has the shape of a
    declaration and the search is not anchored -- so the annotation was
    bound to a field belonging to a different property further down the
    400-character window."""

    @classmethod
    def setUpClass(cls):
        spec = importlib.util.spec_from_file_location(
            "check_entity_names", GEN.parent / "check-entity-names.py")
        cls.mod = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(cls.mod)

    def entity(self, body):
        import tempfile
        tmp = tempfile.TemporaryDirectory(prefix="o19entity-")
        self.addCleanup(tmp.cleanup)
        path = Path(tmp.name) / "E.java"
        path.write_text('@Entity\n@Table(name = "e")\n'
                        'public class E {\n' + body + "\n}\n",
                        encoding="utf-8")
        return self.mod.parse_entity(str(path))

    def test_a_getter_annotation_binds_to_that_getter(self):
        # the shape that misread: the getter's own body, then another
        # property's field, inside one 400-character window
        got = self.entity(
            '    @Column(name = "provider_no")\n'
            '    public String getProviderNo() {\n'
            '        return this.providerNo;\n'
            '    }\n'
            '    public void setProviderNo(String v) {\n'
            '        this.providerNo = v;\n'
            '    }\n'
            '    private String otherThing;\n')
        self.assertEqual(got[2], {"providerNo": "provider_no"})

    def test_a_getter_returning_its_field_plainly_binds_to_the_getter(self):
        # `return name;` IS `<type> <name>;` to a pattern that does not
        # know Java statements from declarations
        got = self.entity(
            '    @Column(length = 255)\n'
            '    public String getName() {\n'
            '        return name;\n'
            '    }\n'
            '    private String status;\n')
        self.assertEqual(got[2], {"name": "name"})

    def test_a_statement_is_not_read_as_a_declaration(self):
        """FIELD_RE itself, not parse_entity.

        Driving this through an entity proves nothing: the nearest-member
        rule picks the getter first, so the assertion passes with or
        without the boundary guard. The regex has to be asked directly --
        `re.search` is unanchored, so a bare keyword list is satisfied by
        starting one character in and matching `eturn providerNo;`."""
        self.assertIsNone(self.mod.FIELD_RE.search("        return "
                                                   "providerNo;\n"))
        self.assertIsNone(self.mod.FIELD_RE.search("        throw ex;\n"))
        # and a real declaration is still found
        self.assertEqual(
            self.mod.FIELD_RE.search("    private String lastName;")
            .group(1), "lastName")
        self.assertEqual(
            self.mod.FIELD_RE.search("    Integer formId;").group(1),
            "formId")

    def test_a_getter_shaped_comment_does_not_win(self):
        # a Javadoc example between the annotation and the real field
        # would otherwise be the nearest match
        got = self.entity(
            '    @Column(name = "last_name")\n'
            '    /** e.g. public String getSomethingElse() { } */\n'
            '    private String lastName;\n')
        self.assertEqual(got[2], {"lastName": "last_name"})

    def test_a_url_in_an_annotation_is_not_read_as_a_comment(self):
        # `//` inside a string literal: a regex masker blanks to end of
        # line from there and the member vanishes from the audit without
        # a word -- the same mistake the Java `#` stripper had
        got = self.entity(
            '    @Column(name = "u")\n'
            '    @Doc(url = "http://example/x") private String u;\n')
        self.assertEqual(got[2], {"u": "u"})

    def test_a_real_comment_is_still_blanked(self):
        # the masker must not become a no-op in the process
        got = self.entity(
            '    @Column(name = "last_name")\n'
            '    // public String getSomethingElse() { }\n'
            '    private String lastName;\n')
        self.assertEqual(got[2], {"lastName": "last_name"})

    def test_a_field_annotation_still_binds_to_the_field(self):
        # the ordinary case must not regress: the field sits right after
        # the annotation, so it wins on position
        got = self.entity(
            '    @Column(name = "last_name")\n'
            '    private String lastName;\n'
            '    public String getLastName() { return lastName; }\n')
        self.assertEqual(got[2], {"lastName": "last_name"})

    def test_a_package_private_field_still_binds(self):
        # composite-id classes declare `Integer formId;` with no modifier
        got = self.entity(
            '    @Column(name = "form_id")\n'
            '    Integer formId;\n')
        self.assertEqual(got[2], {"formId": "form_id"})


@unittest.skipUnless(GEN.is_file(), "generator not in this checkout")
class TestTheSqlSemanticsOracleStaysUsable(unittest.TestCase):

    """verify_sql_semantics.py is a maintainer tool with no CI job, so
    the cheapest guard against rot is that it still imports and still
    describes the table it drives.

    The scenarios themselves need a MariaDB; see
    scripts/migration/o19/README.md."""

    @classmethod
    def setUpClass(cls):
        spec = importlib.util.spec_from_file_location(
            "verify_sql_semantics",
            GEN.parent / "verify_sql_semantics.py")
        cls.mod = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(cls.mod)

    def test_password_refusals_contain_only_constant_flag_names(self):
        self.assertEqual(self.mod.reject_credential_args([
            "-pSECRET=tail", "--passwordSECRET=tail", "--password=SECRET=tail",
            "--password", "-p", "--protocol=tcp",
        ]), ["-p", "--password", "--password", "--password", "-p"])

    def test_exact_medication_transfer_requires_a_capable_verifier_on_both_sides(self):
        for source, destination in ((3, 3), (3, 4), (4, 3)):
            with self.subTest(source=source, destination=destination), \
                    mock.patch.object(self.mod.o19_preflight, "DIGEST_FORMAT", source), \
                    mock.patch.object(self.mod.o19digest, "DIGEST_FORMAT", destination):
                client = mock.Mock()
                failures = self.mod.check_medication_dump(client, "scratch_src", "scratch_dst", "")
                self.assertEqual(len(failures), 1)
                self.assertIn("format 4", failures[0])
                self.assertEqual(client.mock_calls, [])

    def test_old_cli_skips_only_the_optional_exact_repair_check(self):
        client = mock.Mock()
        output = io.StringIO()
        with mock.patch.object(self.mod, "o19_preflight", types.SimpleNamespace()), \
                contextlib.redirect_stdout(output):
            failures = self.mod.check_exact_special_repair(
                client, "scratch_src", "scratch_dst", required=False)
        self.assertEqual(failures, [])
        self.assertIn("SKIPPED", output.getvalue())
        self.assertIn("--require-exact-special-repair", output.getvalue())
        self.assertEqual(client.mock_calls, [])

    def test_requiring_exact_repair_fails_with_an_old_cli(self):
        client = mock.Mock()
        with mock.patch.object(self.mod, "o19_preflight", types.SimpleNamespace()):
            failures = self.mod.check_exact_special_repair(
                client, "scratch_src", "scratch_dst", required=True)
        self.assertEqual(len(failures), 1)
        self.assertIn("lacks the scoped drugs.special repair", failures[0])
        self.assertEqual(client.mock_calls, [])

    def test_main_passes_the_explicit_exact_repair_requirement(self):
        for required in (False, True):
            argv = ["--require-exact-special-repair"] if required else []
            with self.subTest(required=required), \
                    mock.patch.object(self.mod, "Client") as client, \
                    mock.patch.object(self.mod, "same_statement_visibility"), \
                    mock.patch.object(self.mod, "_run_checks", return_value=0) as run, \
                    contextlib.redirect_stdout(io.StringIO()):
                client.return_value.run.return_value = (0, "test server", "")
                self.assertEqual(self.mod.main(argv), 0)
                self.assertEqual(run.call_args.args[1].require_exact_special_repair,
                                 required)

    def test_it_drives_a_table_the_manifest_still_calls_merge(self):
        # if consultationServices ever stops being merge-class, or loses
        # its surrogate key, the script would be checking nothing
        entry = o19map_schema.TABLES[self.mod.TABLE]
        self.assertEqual(entry["class"], "merge")
        self.assertEqual(entry["merge_keys"], self.mod.ENTRY["merge_keys"])
        self.assertEqual(entry["surrogate_pk"],
                         self.mod.ENTRY["surrogate_pk"])
        self.assertEqual(entry["cols"], self.mod.ENTRY["cols"])

    def test_the_fk_oracle_drives_the_shipped_consent_entries(self):
        # the fixture merges consentType and copies Consent through its
        # id map; if either shipped entry drifts, the oracle proves a
        # shape the import no longer runs
        parent = o19map_schema.TABLES["consentType"]
        self.assertEqual(parent["merge_keys"],
                         self.mod.FK_PARENT_ENTRY["merge_keys"])
        self.assertEqual(parent["surrogate_pk"],
                         self.mod.FK_PARENT_ENTRY["surrogate_pk"])
        self.assertEqual(set(self.mod.FK_PARENT_ENTRY["cols"]),
                         set(parent["cols"]))
        self.assertEqual(o19map_schema.TABLES["Consent"]["fk_remap"],
                         self.mod.FK_CHILD_ENTRY["fk_remap"])

    def test_the_charset_samples_all_survive_a_cp1252_round_trip(self):
        # MySQL's latin1 is CP1252: a sample whose UTF-8 bytes are not
        # decodable as CP1252 could not be stored by a real O19 either, so
        # it would be checking a case that cannot happen
        for good in self.mod.CHARSET_SAMPLES:
            good.encode("utf-8").decode("cp1252")

    def test_a_prefix_that_is_not_an_identifier_is_refused(self):
        # the prefix reaches SQL unquoted and the script DROPs what it
        # builds from it
        self.assertIsNotNone(self.mod.prefix_problem("a`b"))
        self.assertIsNotNone(self.mod.prefix_problem(""))
        self.assertIsNone(self.mod.prefix_problem("carlos_merge_verify"))

    def test_a_prefix_that_would_overrun_the_schema_name_is_refused(self):
        # MariaDB refuses a schema name over 64 characters, and the
        # longest suffix is `_arch`; without this the run dies as ERROR
        # 1102 from the first DROP, which reads like a broken server
        self.assertIsNone(self.mod.prefix_problem("p" * self.mod.MAX_PREFIX))
        self.assertIsNotNone(
            self.mod.prefix_problem("p" * (self.mod.MAX_PREFIX + 1)))
        self.assertEqual(self.mod.MAX_PREFIX + len("_arch"), 64)

    def test_every_scenario_states_why_it_exists(self):
        # a scenario with no stated reason is a scenario nobody can judge
        self.assertGreaterEqual(len(self.mod.SCENARIOS), 4)
        for sc in self.mod.SCENARIOS:
            self.assertTrue(sc.why.strip(), sc.name)
            self.assertTrue(sc.stage.strip(), sc.name)


class TestPreservedColumnsFitTheRow(unittest.TestCase):
    """Every CARLOS table the manifest widens must have room for the
    columns it will gain, measured against the REAL migration schema.

    The import adds `import_archived_<col>` to live tables, and MySQL
    refuses an ALTER that would push a row past 65,535 declared bytes --
    in the middle of the table loop, with the import part-written.

    A BOUND, not the exact sum: the added column keeps its O19 source
    type, which this checkout cannot see, so each is measured at 1 KB
    (a varchar(255) in utf8mb4 -- the widest ordinary shape an O19 text
    column takes). A curation that dropped something wider still trips
    `oversized_rows` at run time, which is the real safety net; what
    this pins is that the manifest today is nowhere near the ceiling, so
    the runtime refusal stays the rare case it is meant to be.
    """

    #: what one added column is measured at: a varchar(255) in utf8mb4,
    #: which is the widest ordinary shape an O19 text column takes. A
    #: TEXT would count 10 bytes, so this is the generous direction.
    PER_COLUMN_BYTES = 255 * 4 + 2

    @classmethod
    def setUpClass(cls):
        cls.gen = load_generator()
        cls.carlos = carlos_schema(cls.gen)

    def test_every_widened_table_stays_inside_the_row_limit(self):
        worst = (0, None)
        for table, entry in sorted(o19map_schema.TABLES.items()):
            dropped = entry.get("dropped") or {}
            if not dropped or table not in self.carlos.tables:
                continue
            current = sum(o19etl.column_bytes(t)
                          for t in self.carlos.tables[table].values())
            after = current + self.PER_COLUMN_BYTES * len(dropped)
            self.assertLess(after, o19etl.MAX_ROW_BYTES,
                            "{0}: {1} bytes after {2} preserved column(s)"
                            .format(table, after, len(dropped)))
            worst = max(worst, (after, table))
        # the measurement, not just the bound: if this drifts toward the
        # ceiling the margin is worth re-reading rather than trusting
        self.assertLess(worst[0], o19etl.MAX_ROW_BYTES // 2,
                        "widest widened table is {1} at {0} bytes"
                        .format(*worst))


@unittest.skipUnless(GEN.is_file(), "generator not in this checkout")
class TestASurrogateKeyIsAnIntegerKey(unittest.TestCase):

    """A merge table's primary key is treated as a surrogate the ETL must
    reassign only when it really is an integer.

    `Schema.tables[t][col]` holds the whole column DEFINITION -- type,
    NOT NULL, DEFAULT and COMMENT, whitespace-collapsed -- so the
    substring test this replaces read `varchar(20) COMMENT 'appointment
    slug'`, `DEFAULT 'internal'` and `enum('Uninterested', ...)` as
    integers. The CARLOS schema already carries two such columns
    (appointment_status.short_letters, form_hsfo2_visit.PtView); neither
    is a single-column primary key today, which is the only reason this
    was latent rather than shipped.

    Read wrong, the refusal on the next branch is skipped and a
    `surrogate_pk` is emitted for a string column. `idmap_statements`
    then declares `old_id BIGINT NOT NULL PRIMARY KEY` and inserts that
    string into it: under the ETL's `sql_mode=''` non-numeric codes all
    coerce to 0, so the insert dies on a duplicate key mid-merge -- or,
    for numeric-prefixed codes, distinct keys collapse onto one id and
    every child row remapped through the map is re-pointed at the wrong
    parent.
    """

    @classmethod
    def setUpClass(cls):
        cls.gen = load_generator()

    def test_it_reads_the_type_and_not_the_comment(self):
        for definition in ("int(11) NOT NULL AUTO_INCREMENT", "bigint(20)",
                           "integer", "tinyint(1)", "smallint",
                           "mediumint(9)", "INT UNSIGNED"):
            self.assertTrue(self.gen.integer_column(definition), definition)
        for definition in ("varchar(20) NOT NULL COMMENT 'appointment "
                           "slug'", "varchar(8) DEFAULT 'internal'",
                           "enum('Uninterested','x')", "char(2)", "point",
                           "text COMMENT 'print this'", ""):
            self.assertFalse(self.gen.integer_column(definition), definition)

    def test_a_string_primary_key_is_refused_not_made_a_surrogate(self):
        o19 = self.gen.Schema("union")
        carlos = self.gen.Schema("skip")
        for schema in (o19, carlos):
            schema.tables["reasonCode"] = {
                "slug": "varchar(20) NOT NULL COMMENT 'appointment slug'",
                "code": "varchar(10)"}
            schema.pks["reasonCode"] = ["slug"]
        ov = types.SimpleNamespace(
            CLASS_MERGE={"reasonCode": ["code"]}, CLASS_REFERENCE=set(),
            ARCHIVE_PATIENT=set(), ARCHIVE_OTHER=set(), DROP=set(),
            B3_COLUMNS=set(), CHARSET_SCAN={}, CHUNK_TABLES=set())
        with self.assertRaises(SystemExit) as caught:
            self.gen.build_tables(o19, carlos, ov)
        self.assertIn("must equal its primary key", str(caught.exception))

    def test_the_shipped_surrogates_are_all_int_typed_columns(self):
        """The manifest that ships, read back through the same rule.

        Every `surrogate_pk` must be a column whose CARLOS TYPE the ETL
        can put in a `BIGINT` id map -- which means reading the type out
        of the CARLOS schema in this repository, not merely checking
        that the name appears in `cols`. Nothing here needs an OSCAR 19
        checkout, so it guards a PR as well as a regeneration."""
        carlos = carlos_schema(self.gen)
        surrogates = [(t, e["surrogate_pk"])
                      for t, e in o19map_schema.TABLES.items()
                      if e.get("surrogate_pk")]
        self.assertTrue(surrogates)
        for table, col in surrogates:
            definition = carlos.tables.get(table, {}).get(col)
            self.assertIsNotNone(
                definition,
                "{0}.{1} is not a CARLOS column".format(table, col))
            self.assertTrue(
                self.gen.integer_column(definition),
                "{0}.{1} is {2!r} — idmap_statements would declare "
                "old_id BIGINT and insert that into it".format(
                    table, col, definition))
            self.assertIn(col, o19map_schema.TABLES[table]["cols"],
                          "{0}.{1}".format(table, col))
            self.assertNotIn(col,
                             o19map_schema.TABLES[table]["merge_keys"],
                             "{0}.{1} is both the surrogate and a merge "
                             "key".format(table, col))


class TestForeignKeyRefusals(unittest.TestCase):
    """`build_tables` refuses to emit a manifest while a copied id names a
    table whose ids the import does not keep, and each ruling that lets
    it through means what it says.

    The defect this guards: `consentType` was ruled `reference` while
    `Consent.consent_type_id` was copied raw, and the two seeds disagree
    on id 1 -- so every clinic's integrator consent arrived filed as the
    demonstration consent, and P7 passed because the value was copied
    faithfully. Driven over synthetic two-table schemas: the shipped
    overlay has every case ruled, so the refusal is unreachable from it.
    """

    @classmethod
    def setUpClass(cls):
        cls.gen = load_generator()

    def overlay(self, **kw):
        ns = types.SimpleNamespace(
            CLASS_MERGE={}, CLASS_REFERENCE=set(), ARCHIVE_PATIENT=set(),
            ARCHIVE_OTHER=set(), DROP=set(), B3_COLUMNS=set(),
            CHARSET_SCAN={}, CHUNK_TABLES=set())
        for k, v in kw.items():
            setattr(ns, k, v)
        return ns

    def schemas(self, tables, int_cols=("id",)):
        """Both sides identical; `int_cols` are typed int so the generator
        can see a surrogate PK (its rule needs "int" in the PK's type)."""
        o19 = self.gen.Schema("union")
        carlos = self.gen.Schema("skip")
        for schema in (o19, carlos):
            for name, cols in tables.items():
                schema.tables[name] = {
                    c: ("int(11)" if c in int_cols else "varchar(20)")
                    for c in cols}
                schema.pks[name] = [list(cols)[0]]
        return o19, carlos

    #: the shape of the defect: a child whose column NAMES the parent
    FK_SHAPED = {"consentType": ["id", "type"],
                 "Consent": ["id", "consent_type_id"]}

    def build(self, ov, tables=None, **kw):
        o19, carlos = self.schemas(tables or self.FK_SHAPED, **kw)
        return self.gen.build_tables(o19, carlos, ov)

    def test_a_reference_parent_named_by_a_child_column_refuses(self):
        with self.assertRaises(SystemExit) as caught:
            self.build(self.overlay(CLASS_REFERENCE={"consentType"}))
        text = str(caught.exception)
        self.assertIn("unruled foreign key", text)
        self.assertIn("Consent.consent_type_id -> consentType", text)
        self.assertIn("reference", text)
        self.assertIn("NOT_FK", text)

    def test_a_surrogate_merge_parent_named_by_a_child_column_refuses(
            self):
        with self.assertRaises(SystemExit) as caught:
            self.build(self.overlay(CLASS_MERGE={"consentType": ["type"]}))
        text = str(caught.exception)
        self.assertIn("Consent.consent_type_id -> consentType", text)
        self.assertIn("surrogate", text)

    def test_an_fk_remap_ruling_lets_generation_through(self):
        tables = self.build(self.overlay(
            CLASS_MERGE={"consentType": ["type"]},
            FK_REMAP={"Consent": {"consent_type_id": "consentType"}}))
        self.assertEqual(tables["Consent"]["fk_remap"],
                         {"consent_type_id": "consentType"})
        self.assertEqual(tables["consentType"]["surrogate_pk"], "id")

    def test_a_not_fk_ruling_lets_generation_through(self):
        tables = self.build(self.overlay(
            CLASS_REFERENCE={"consentType"},
            NOT_FK={("Consent", "consent_type_id"):
                    "both seeds agree on every id (compared 2026-09)"}))
        self.assertEqual(tables["Consent"]["class"], "copy")
        self.assertNotIn("fk_remap", tables["Consent"])

    def test_a_blank_not_fk_reason_is_not_a_ruling(self):
        with self.assertRaises(SystemExit) as caught:
            self.build(self.overlay(
                CLASS_REFERENCE={"consentType"},
                NOT_FK={("Consent", "consent_type_id"): "   "}))
        self.assertIn("has no reason", str(caught.exception))

    def test_a_not_fk_ruling_that_no_longer_applies_is_stale(self):
        # the parent is copy-class here, so its ids ARE kept and nothing
        # is flagged: the ruling now excuses nothing
        with self.assertRaises(SystemExit) as caught:
            self.build(self.overlay(
                NOT_FK={("Consent", "consent_type_id"): "a reason"}))
        self.assertIn("stale entry", str(caught.exception))

    def test_a_column_ruled_both_ways_refuses(self):
        with self.assertRaises(SystemExit) as caught:
            self.build(self.overlay(
                CLASS_MERGE={"consentType": ["type"]},
                FK_REMAP={"Consent": {"consent_type_id": "consentType"}},
                NOT_FK={("Consent", "consent_type_id"): "a reason"}))
        self.assertIn("one ruling, not both", str(caught.exception))

    def test_a_parent_whose_ids_are_kept_is_not_flagged(self):
        with self.subTest("copy-class parent keeps its ids"):
            tables = self.build(self.overlay())
            self.assertEqual(tables["Consent"]["class"], "copy")
        with self.subTest("a merge on its own PK keeps its ids"):
            tables = self.build(
                self.overlay(CLASS_MERGE={"consentType": ["id"]}),
                int_cols=())
            self.assertNotIn("surrogate_pk", tables["consentType"])

    def test_the_convention_folds_case_and_underscores_and_nothing_else(
            self):
        parents = {"consenttype": "consentType",
                   "hrmcategory": "HRMCategory",
                   "criteriatype": "criteria_type",
                   "ticklercategory": "tickler_category"}
        by_name = self.gen.fk_parent_by_name
        self.assertEqual(by_name("consent_type_id", parents), "consentType")
        self.assertEqual(by_name("hrmCategoryId", parents), "HRMCategory")
        self.assertEqual(by_name("CRITERIA_TYPE_ID", parents),
                         "criteria_type")
        self.assertIsNone(by_name("id", parents))
        # the documented blind spot: `category_id` does not name
        # tickler_category by convention; it is ruled in FK_REMAP by hand
        self.assertIsNone(by_name("category_id", parents))


@unittest.skipUnless(GEN.is_file(), "generator not in this checkout")
class TestForeignKeyRulings(unittest.TestCase):
    """The shipped manifest, read by the generator's own rule.

    This is the copy that guards a pull request: the generator itself
    only runs with an O19 checkout, which CI does not have, so the rule
    is re-applied here to the manifest as shipped."""

    @classmethod
    def setUpClass(cls):
        cls.gen = load_generator()
        cls.flagged = cls.gen.flagged_fk_columns(o19map_schema.TABLES)

    def test_the_rule_still_sees_the_columns_it_was_written_for(self):
        """A rule that matched nothing would make the assertion below
        pass vacuously."""
        self.assertIn(("Consent", "consent_type_id", "consentType"),
                      self.flagged)
        self.assertIn(("LookupListItem", "lookupListId", "LookupList"),
                      self.flagged)

    def test_every_id_shaped_column_into_a_renumbered_parent_is_ruled(
            self):
        unruled = [
            "{}.{} -> {}".format(t, c, p) for t, c, p in self.flagged
            if c not in o19map_schema.TABLES[t].get("fk_remap", {})]
        self.assertEqual(
            unruled, [],
            "copied id(s) into a table whose ids the import does not "
            "keep, with no FK_REMAP: copied raw, each points at whichever "
            "CARLOS row happens to hold that id. Rule each in "
            "overrides_schema.py and regenerate.")

    def test_consent_rows_follow_their_type_through_the_id_map(self):
        parent = o19map_schema.TABLES["consentType"]
        self.assertEqual(parent["class"], "merge")
        self.assertEqual(parent["merge_keys"], ["type"])
        self.assertEqual(parent["surrogate_pk"], "id")
        self.assertEqual(o19map_schema.TABLES["Consent"]["fk_remap"],
                         {"consent_type_id": "consentType"})
        self.assertEqual(o19map_schema.SEED_ROW_COUNTS["consentType"], 2)

    def test_hrm_documents_follow_their_category_through_the_id_map(self):
        parent = o19map_schema.TABLES["HRMCategory"]
        self.assertEqual(parent["class"], "merge")
        self.assertEqual(parent["merge_keys"], ["subClassNameMnemonic"])
        self.assertEqual(parent["surrogate_pk"], "id")
        for child in ("HRMDocument", "HRMSubClass"):
            self.assertEqual(o19map_schema.TABLES[child]["fk_remap"],
                             {"hrmCategoryId": "HRMCategory"}, child)
        self.assertEqual(o19map_schema.SEED_ROW_COUNTS["HRMCategory"], 20)


class TestRenameRefusals(unittest.TestCase):
    """`build_tables` refuses to emit a manifest while a rename might be
    hiding, and each refusal has an escape hatch that actually works.

    Driven over synthetic two-table schemas rather than the real ones: the
    shipped overlay has every case ruled, so the refusals themselves are
    unreachable from it, and a check nobody can trip is not a check.
    """

    @classmethod
    def setUpClass(cls):
        cls.gen = load_generator()

    def overlay(self, **kw):
        """A minimal overlay: every bucket empty unless a test fills it."""
        ns = types.SimpleNamespace(
            CLASS_MERGE={}, CLASS_REFERENCE=set(), ARCHIVE_PATIENT=set(),
            ARCHIVE_OTHER=set(), DROP=set(), B3_COLUMNS=set(),
            CHARSET_SCAN={}, CHUNK_TABLES=set())
        for k, v in kw.items():
            setattr(ns, k, v)
        return ns

    def schemas(self, o19_tables, carlos_tables):
        o19 = self.gen.Schema("union")
        carlos = self.gen.Schema("skip")
        for schema, tables in ((o19, o19_tables), (carlos, carlos_tables)):
            for name, cols in tables.items():
                schema.tables[name] = {c: "varchar(20)" for c in cols}
                schema.pks[name] = [list(cols)[0]]
        return o19, carlos

    # -- columns ------------------------------------------------------
    #: `code` is dropped on the O19 side while CARLOS's `codeValue` is
    #: never written -- the exact shape of a rename the name matching
    #: cannot see.
    RENAME_SHAPED = ({"t": ["id", "code"]}, {"t": ["id", "codeValue"]})

    def build(self, ov, tables=None):
        o19, carlos = self.schemas(*(tables or self.RENAME_SHAPED))
        return self.gen.build_tables(o19, carlos, ov)

    def test_unruled_column_co_occurrence_refuses(self):
        with self.assertRaises(SystemExit) as caught:
            self.build(self.overlay())
        self.assertIn("unruled possible rename", str(caught.exception))
        self.assertIn("t.code", str(caught.exception))

    def test_a_column_ruling_lets_generation_through(self):
        tables = self.build(self.overlay(NOT_RENAMES={
            ("t", "code"): ("coincidence, not a rename", ("codeValue",))}))
        self.assertIn("code", tables["t"]["dropped"])

    def test_a_blank_column_reason_is_not_a_ruling(self):
        with self.assertRaises(SystemExit) as caught:
            self.build(self.overlay(
                NOT_RENAMES={("t", "code"): ("   ", ("codeValue",))}))
        self.assertIn("has no reason", str(caught.exception))

    def test_a_ruling_that_names_no_carlos_columns_is_not_a_ruling(self):
        # the shape check earns its place: a bare reason string is what
        # every ruling used to be, and read as a pair it would silently
        # become reason="c", covered="o" -- a ruling covering a column
        # named "o"
        # a non-sequence `covered` (a bare count, a None) must reach the
        # same refusal: iterating it raised TypeError, which is a
        # traceback where the maintainer should be told what to write
        for value in ("coincidence", ("only a reason",),
                      ("reason", "codeValue"), ("reason", 3),
                      ("reason", None), ("reason", {"codeValue"})):
            with self.assertRaises(SystemExit) as caught:
                self.build(self.overlay(
                    NOT_RENAMES={("t", "code"): value}))
            self.assertIn("NOT_RENAMES", str(caught.exception), repr(value))

    def test_a_new_carlos_column_re_opens_an_existing_ruling(self):
        """The hole this closes: CARLOS is the side still under Flyway
        development, so the column that appears opposite an already-ruled
        drop appears on THAT side -- and a ruling keyed by the O19 column
        alone would cover it without anyone having looked."""
        ruled = self.overlay(NOT_RENAMES={
            ("t", "code"): ("coincidence, not a rename", ("codeValue",))})
        grown = ({"t": ["id", "code"]},
                 {"t": ["id", "codeValue", "code_value"]})
        with self.assertRaises(SystemExit) as caught:
            self.build(ruled, tables=grown)
        text = str(caught.exception)
        self.assertIn("covers CARLOS t.{codeValue}", text)
        self.assertIn("code_value", text)

    def test_a_table_pair_filed_as_a_column_ruling_says_where_it_goes(self):
        # the bug this test exists for: (o19_table, carlos_table) in
        # NOT_RENAMES is read as (table, dropped_column) and dies as a
        # stale entry, so the documented escape hatch was unusable
        ov = self.overlay(NOT_RENAMES={
            ("t", "code"): ("ruled", ("codeValue",)),
            ("old_t", "new_t"): ("not a rename", ())})
        pair = ({"t": ["id", "code"], "old_t": ["a", "b", "c"]},
                {"t": ["id", "codeValue"], "new_t": ["a", "b", "c"]})
        with self.assertRaises(SystemExit) as caught:
            self.build(ov, tables=pair)
        self.assertIn("belongs in NOT_RENAMED_TABLES", str(caught.exception))

    # -- tables -------------------------------------------------------
    #: same three columns on both sides, one name each -- Jaccard 1.0
    TWIN_SHAPED = ({"old_t": ["a", "b", "c"]}, {"new_t": ["a", "b", "c"]})

    def test_unruled_table_twin_refuses(self):
        with self.assertRaises(SystemExit) as caught:
            self.build(self.overlay(), tables=self.TWIN_SHAPED)
        self.assertIn("possible table rename", str(caught.exception))
        self.assertIn("100% of their column names agree",
                      str(caught.exception))

    def test_a_table_ruling_lets_generation_through(self):
        tables = self.build(
            self.overlay(ARCHIVE_OTHER={"old_t"}, NOT_RENAMED_TABLES={
                ("old_t", "new_t"): "unrelated tables that share a shape"}),
            tables=self.TWIN_SHAPED)
        self.assertEqual(tables["old_t"]["class"], "archive")

    def test_a_blank_table_reason_is_not_a_ruling(self):
        with self.assertRaises(SystemExit) as caught:
            self.build(self.overlay(NOT_RENAMED_TABLES={
                ("old_t", "new_t"): ""}), tables=self.TWIN_SHAPED)
        self.assertIn("has no reason", str(caught.exception))

    # -- a ruling that inverted rather than went stale ----------------
    #
    # ARCHIVE_PATIENT / ARCHIVE_OTHER / DROP are read ONLY in the
    # o19_only loop. A table named there that CARLOS later gains stops
    # being O19-only, falls through to `class = "copy"`, and "removed
    # module, do not migrate" silently becomes "copy every clinic row
    # into the live table" -- with no warning and a --check that still
    # passes.

    SHARED = ({"t": ["id", "code"]}, {"t": ["id", "code"]})

    def test_a_drop_ruling_that_now_names_a_shared_table_refuses(self):
        with self.assertRaises(SystemExit) as caught:
            self.build(self.overlay(DROP={"t"}), tables=self.SHARED)
        self.assertIn("DROP names t", str(caught.exception))
        self.assertIn("exists on both sides", str(caught.exception))

    def test_an_archive_ruling_that_now_names_a_shared_table_refuses(self):
        for bucket in ("ARCHIVE_PATIENT", "ARCHIVE_OTHER"):
            with self.subTest(bucket=bucket):
                with self.assertRaises(SystemExit) as caught:
                    self.build(self.overlay(**{bucket: {"t"}}),
                               tables=self.SHARED)
                self.assertIn("{0} names t".format(bucket),
                              str(caught.exception))

    def test_an_o19_only_table_in_those_buckets_still_passes(self):
        # the ordinary case the buckets exist for: the refusal must fire
        # on the inversion, not on the rule working as intended
        tables = self.build(self.overlay(DROP={"gone"}),
                            tables=({"t": ["id"], "gone": ["id"]},
                                    {"t": ["id"]}))
        self.assertEqual(tables["gone"]["class"], "drop")

    def test_a_table_ruling_that_no_longer_applies_is_stale(self):
        # dead weight that would silently cover a FUTURE pair of the same
        # names, so it is an error rather than a warning
        with self.assertRaises(SystemExit) as caught:
            self.build(self.overlay(NOT_RENAMED_TABLES={
                ("gone", "also_gone"): "ruled long ago"}),
                tables=self.TWIN_SHAPED)
        self.assertIn("stale entry", str(caught.exception))

    def test_a_contained_small_table_is_not_flagged(self):
        # the threshold is Jaccard, not intersection-over-smaller. Here
        # every O19 column appears on the CARLOS side, so the containment
        # ratio is 1.0 and would flag; Jaccard is 4/8 and does not. That
        # difference is not academic -- scoring by the smaller side made
        # five audit-shaped tables "match" larger unrelated ones.
        tables = self.build(self.overlay(ARCHIVE_OTHER={"old_t"}), tables=(
            {"old_t": ["id", "a", "b", "c"]},
            {"new_t": ["id", "a", "b", "c", "d", "e", "f", "g"]}))
        self.assertEqual(tables["old_t"]["class"], "archive")


class TestEveryPrimitiveMappedColumnIsSupplied(unittest.TestCase):

    """A row the import writes must be one Hibernate can READ BACK.

    `Program.java` maps several columns as Java primitives that the
    CARLOS schema leaves nullable. Hibernate cannot hydrate NULL into a
    primitive, so a row the import inserts without them is not a row the
    application can load — measured by deploying CARLOS against a
    migrated database, where `ContextStartupListener` died with
    `NullPointerException ... Program$HibernateAccessOptimizer` and the
    whole webapp failed to deploy.

    Insertability is not readability, and only the entity and the schema
    together say which columns matter. This crosses them, so a future
    field added to `Program.java` — or a migration that makes another
    column nullable — fails here instead of at a clinic's cutover."""

    ENTITY = (ROOT / "src" / "main" / "java" / "io" / "github"
              / "carlos_emr" / "carlos" / "PMmodule" / "model"
              / "Program.java")

    @unittest.skipUnless(GEN.is_file(), "generator not in this checkout")
    def test_the_oscar_program_insert_names_every_primitive(self):
        gen = load_generator()
        carlos = carlos_schema(gen)
        columns = carlos.tables.get("program") or {}
        self.assertTrue(columns, "no `program` table in the CARLOS schema")
        # `Boolean` as well as `boolean`: the application unboxes both,
        # and the boxed pair (`enableEncounterTime`,
        # `enableEncounterTransportationTime`) is what made every
        # migrated chart's notes pane answer HTTP 500 after the
        # primitive-only cross had already been fixed.
        primitives = set(re.findall(
            r"private\s+(?:boolean|Boolean|int|long|double|float|short"
            r"|byte)\s+(\w+)", self.ENTITY.read_text(encoding="utf-8")))
        self.assertTrue(primitives, self.ENTITY)
        nullable = {c for c, definition in columns.items()
                    if "NOT NULL" not in definition.upper()}
        must_supply = sorted(primitives & nullable)
        # the cross-reference is only meaningful if it selects something
        self.assertTrue(must_supply, "no primitive field over a nullable "
                                     "column — has Program.java changed?")
        sql = o19roles.oscar_program_statement("carlos")
        # WHOLE column names, not a substring search of the column list.
        # This guard exists to fail when a NEW primitive field appears
        # over a nullable column, and a substring test lets exactly that
        # case through: `age` is inside `ageMin`, `fac` inside
        # `facilityId`, `ic` inside `hic`. None of the 22 columns is
        # currently a substring of another, so nothing passes spuriously
        # today -- the hazard is the field nobody has added yet, which
        # is the only kind this test is for.
        insert_columns = [c.strip().strip("`") for c
                          in sql.split("(", 1)[1].split(")", 1)[0].split(",")]
        for column in must_supply:
            self.assertIn(
                column, insert_columns,
                "Program.{0} is a Java primitive over a nullable column, "
                "so the row this insert writes cannot be loaded: "
                "Hibernate throws NullPointerException hydrating it and "
                "the webapp fails to deploy".format(column))


@unittest.skipUnless(GEN.is_file(), "generator not in this checkout")
class TestPrimitiveColumnManifest(unittest.TestCase):

    r"""`PRIMITIVE_COLUMNS` is the manifest's record of which columns a
    CARLOS JPA entity maps to a Java primitive.

    It exists because insertability is not readability: a NULL the
    schema permits is still a row Hibernate refuses to hydrate into an
    `int` field, and the page reading it answers HTTP 500. Measured on a
    migrated clinic -- every provider holding a message got a 500 on the
    schedule, from `messagelisttbl.destinationFacilityId`.

    These pin the fact rather than the mechanism: a new entity field, a
    migration that adds a column, or a scanner that stops seeing a
    declaration all change what the shipped manifest should say."""

    def test_the_shipped_manifest_matches_a_fresh_scan(self):
        gen = load_generator()
        scan = {"primitive_columns": gen.scan_primitive_columns(gen.JAVA_ROOT)}
        # A province-specific entity (for example BC's billingmaster) is
        # invisible when checking only the default Ontario profile.
        for province in gen.PROVINCES:
            with self.subTest(province=province):
                profile = o19map_schema.PROFILES.get(province, o19map_schema._DEFAULT_PROFILE)
                self.assertEqual(profile["O19_PROFILE"], province)
                carlos = (carlos_schema(gen) if province == "on" else
                          gen.load_schema(gen.carlos_schema_files(province)))
                copy_tables = sorted(
                    t for t, e in profile["TABLES"].items()
                    if e["class"] in ("copy", "merge"))
                expected = gen.primitive_columns(copy_tables, carlos, scan)
                self.assertEqual(profile["PRIMITIVE_COLUMNS"], expected)

    def test_a_missing_legacy_billing_appointment_stays_null_in_both_provinces(self):
        self.addCleanup(o19map_schema.bind, o19map_schema.O19_PROFILE)
        rows = [("billing", name, "int", "int(11)", "YES", "0", "NULL", "")
                for name in ("appointment_no", "clinic_no")]
        for province in ("on", "bc"):
            with self.subTest(province=province):
                self.assertEqual(o19map_schema.bind(province), province)
                columns = o19etl.introspect_columns(lambda query: rows, "target")["billing"]
                self.assertEqual(o19etl.sanitize_expr("s.`appointment_no`", columns["appointment_no"]),
                                 "s.`appointment_no`")
                self.assertEqual(o19etl.sanitize_expr("s.`clinic_no`", columns["clinic_no"]),
                                 "IFNULL(s.`clinic_no`, 0)")

    def test_boxed_note_and_admission_values_retain_null_in_both_provinces(self):
        # The public getters still return zero or false. The ORM now reads the
        # nullable fields, so ETL must preserve a missing value on copy and verification.
        self.addCleanup(o19map_schema.bind, o19map_schema.O19_PROFILE)
        nullable = {
            "casemgmt_note": {"locked": "char", "position": "int", "appointmentNo": "int"},
            "admission": {"automatic_discharge": "tinyint", "temporary_admission_flag": "tinyint"},
        }
        required = {"casemgmt_note": {"archived", "signed", "include_issue_innote"},
                    "admission": {"admission_from_transfer", "discharge_from_transfer"}}
        rows = [(table, field, dtype, dtype, "YES", "1" if dtype == "char" else "0", "NULL", "")
                for table, fields in nullable.items() for field, dtype in fields.items()]
        for province in ("on", "bc"):
            with self.subTest(province=province):
                self.assertEqual(o19map_schema.bind(province), province)
                columns = o19etl.introspect_columns(lambda query: rows, "target")
                for table, fields in nullable.items():
                    self.assertEqual(set(o19map_schema.PRIMITIVE_COLUMNS[table]), required[table])
                    for field in fields:
                        source = "s.`" + field + "`"
                        self.assertEqual(o19etl.sanitize_expr(source, columns[table][field]), source)

    def test_a_note_without_an_archived_flag_is_imported_as_not_archived(self):
        """The CPP boxes and the other active-note readers ask for
        `archived = 0`, so a note imported with NULL would disappear."""
        self.addCleanup(o19map_schema.bind, o19map_schema.O19_PROFILE)
        rows = [("casemgmt_note", "archived", "tinyint", "tinyint(1)", "YES", "0", "0", "")]
        for province in ("on", "bc"):
            with self.subTest(province=province):
                self.assertEqual(o19map_schema.bind(province), province)
                archived = o19etl.introspect_columns(lambda query: rows, "target")["casemgmt_note"]["archived"]
                self.assertEqual(o19etl.sanitize_expr("s.`archived`", archived), "IFNULL(s.`archived`, 0)")

    def test_stable_entities_with_default_table_names_are_readable_in_both_provinces(self):
        self.addCleanup(o19map_schema.bind, o19map_schema.O19_PROFILE)
        for province in ("on", "bc"):
            with self.subTest(province=province):
                o19map_schema.bind(province)
                columns = o19map_schema.PRIMITIVE_COLUMNS
                # CVCImmunization.generic is boxed, even though the getter
                # returns boolean. Do not turn a missing value into false.
                self.assertEqual(columns["CVCImmunization"], ["ispa", "versionId"])
                self.assertEqual(columns["CVCMedication"], ["isBrand", "versionId"])
                self.assertEqual(columns["AppointmentSearch"], ["active"])
                self.assertEqual(columns["EFormDocs"], ["document_no", "fdid"])
                self.assertEqual(columns["PreventionReport"], ["active", "archived"])

    def test_every_named_column_is_one_the_target_actually_has(self):
        for table, columns in o19map_schema.PRIMITIVE_COLUMNS.items():
            self.assertIn(table, o19map_schema.CARLOS_COLUMNS, table)
            for column in columns:
                self.assertIn(column,
                              o19map_schema.CARLOS_COLUMNS[table],
                              "{0}.{1}".format(table, column))

    def test_kept_columns_exist_and_stay_as_the_released_import_has_them(self):
        """Keep prevention flags and message routing aligned with the pinned CLI,
        and imported notes visible to the queries for `archived = 0`."""
        self.addCleanup(o19map_schema.bind, o19map_schema.O19_PROFILE)
        kept = load_generator().KEPT_PRIMITIVE_COLUMNS
        self.assertEqual(kept, {
            "casemgmt_note": ("archived",),
            "preventions": ("never", "refused"),
            "messagelisttbl": ("destinationFacilityId", "sourceFacilityId"),
        })
        for province in ("on", "bc"):
            with self.subTest(province=province):
                self.assertEqual(o19map_schema.bind(province), province)
                for table, columns in kept.items():
                    self.assertLessEqual(set(columns), set(o19map_schema.CARLOS_COLUMNS[table]))
                self.assertEqual(o19map_schema.PRIMITIVE_COLUMNS["messagelisttbl"],
                                 ["destinationFacilityId", "message", "remoteLocation", "sourceFacilityId"])
                for column in kept["messagelisttbl"]:
                    self.assertTrue(o19map_schema.TABLES["messagelisttbl"]["adaptive"][column]["primitive"])
                self.assertEqual(o19map_schema.PRIMITIVE_COLUMNS["preventions"],
                                 ["deleted", "never", "refused"])

    def test_only_copy_and_merge_tables_are_listed(self):
        for table in o19map_schema.PRIMITIVE_COLUMNS:
            self.assertIn(o19map_schema.TABLES[table]["class"],
                          ("copy", "merge"), table)


@unittest.skipUnless(GEN.is_file(), "generator not in this checkout")
class TestPrimitiveFieldScan(unittest.TestCase):

    """What the entity scan must NOT pick up.

    A column wrongly listed makes the import write a type zero where the
    clinic meant NULL, so every exclusion here is a data-integrity rule,
    not a tidiness one."""

    def scan(self, java: str):
        import tempfile
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            (root / "Thing.java").write_text(java, encoding="utf-8")
            return load_generator().scan_primitive_columns(root)

    def test_a_class_body_field_is_a_column(self):
        self.assertEqual(
            self.scan('@Table(name = "thing")\n'
                      'public class Thing {\n'
                      '    private int facilityId;\n'
                      '}\n'),
            {"thing": ["facilityId"]})

    def test_reviewed_default_entity_includes_package_fields_only_when_persistent(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            path = root / "CVCImmunization.java"
            path.write_text(
                '@jakarta.persistence.Entity\npublic class CVCImmunization {\n'
                '    @Id private Integer id;\n'
                '    boolean ispa;\n'
                '    private int versionId;\n'
                '    private Boolean generic;\n'
                '    public boolean isGeneric() { return generic; }\n'
                '    static int count;\n'
                '    @Transient\n    boolean cached;\n'
                '    // boolean commented;\n'
                '    void check() {\n        int local;\n    }\n'
                '}\n', encoding="utf-8")
            self.assertEqual(load_generator().scan_primitive_columns(root),
                             {"CVCImmunization": ["ispa", "versionId"]})

    def test_unreviewed_or_renamed_entity_never_gets_a_guessed_table(self):
        self.assertEqual(self.scan('@Entity public class Thing { private int count; }'), {})
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            path = root / "CVCImmunization.java"
            for declaration in ('@Entity(name = "Other")', '@Entity @Table(schema = "Other")',
                                '// @Entity\n', '@Entity class Extra {} @Entity'):
                with self.subTest(declaration=declaration):
                    path.write_text(declaration + ' public class CVCImmunization { private int count; }',
                                    encoding="utf-8")
                    self.assertEqual(load_generator().scan_primitive_columns(root), {})

    def test_a_local_variable_inside_a_method_is_not(self):
        self.assertEqual(
            self.scan('@Table(name = "thing")\n'
                      'public class Thing {\n'
                      '    public boolean equals(Object o) {\n'
                      '        private boolean matches = false;\n'
                      '        return matches;\n'
                      '    }\n'
                      '}\n'),
            {})

    def test_a_transient_field_is_not(self):
        self.assertEqual(
            self.scan('@Table(name = "thing")\n'
                      'public class Thing {\n'
                      '    @Transient\n'
                      '    private int cached;\n'
                      '}\n'),
            {})

    def test_a_column_annotation_renames_the_field(self):
        self.assertEqual(
            self.scan('@Table(name = "thing")\n'
                      'public class Thing {\n'
                      '    @Column(name = "facility_id")\n'
                      '    private int facilityId;\n'
                      '}\n'),
            {"thing": ["facility_id"]})

    def test_a_boxed_field_is_not_a_primitive(self):
        self.assertEqual(
            self.scan('@Table(name = "thing")\n'
                      'public class Thing {\n'
                      '    private Integer facilityId;\n'
                      '    private String name;\n'
                      '}\n'),
            {})

    def test_a_file_with_two_tables_is_skipped(self):
        """Field-to-table attribution would be a guess, and a guess here
        writes zeros into the wrong table."""
        self.assertEqual(
            self.scan('@Table(name = "one")\n'
                      'public class One { private int a; }\n'
                      '@Table(name = "two")\n'
                      'class Two { private int b; }\n'),
            {})

    def test_the_fully_qualified_table_annotation_counts(self):
        """28 entities in this tree spell it `@jakarta.persistence.Table`,
        `casemgmt_note` among them. Matching only the short form dropped
        the whole entity from the scan, and every migrated chart's notes
        pane then answered HTTP 500 on `casemgmt_note.locked`."""
        self.assertEqual(
            self.scan('@jakarta.persistence.Table(name = "thing")\n'
                      'public class Thing {\n'
                      '    private int facilityId;\n'
                      '}\n'),
            {"thing": ["facilityId"]})

    def test_a_primitive_getter_is_a_column_under_property_access(self):
        """CARLOS mixes field access and PROPERTY access. Under property
        access the FIELD carries no annotation and its name is not the
        column name -- `CaseManagementNote.includeissue` is
        `include_issue_innote` -- so the getters have to be read.

        The `@Id` on a getter is what says so: JPA reads access type
        from where the identifier is mapped."""
        self.assertEqual(
            self.scan('@jakarta.persistence.Table(name = "thing")\n'
                      'public class Thing {\n'
                      '    private int id;\n'
                      '    private boolean includeissue = true;\n'
                      '    @jakarta.persistence.Id\n'
                      '    public int getId() { return id; }\n'
                      '    @jakarta.persistence.Column('
                      'name = "include_issue_innote")\n'
                      '    public boolean isIncludeissue() {\n'
                      '        return includeissue;\n'
                      '    }\n'
                      '}\n'),
            {"thing": ["id", "include_issue_innote", "includeissue"]})

    def test_a_primitive_getter_over_a_boxed_field_is_not_a_column(self):
        """The finding this rule exists for.

        `BillingONPayment` holds `private Integer paymentTypeId` and
        exposes `public int getPaymentTypeId()`; its `@Id` is on a
        field, so Hibernate hydrates the FIELD, which takes NULL. Read
        as a primitive, the import would write 0 over a value the clinic
        left empty. `ConsentType.active` is the same shape."""
        self.assertEqual(
            self.scan('@Table(name = "thing")\n'
                      'public class Thing {\n'
                      '    @Id\n'
                      '    private Integer id;\n'
                      '    @Column(name = "payment_type_id")\n'
                      '    private Integer paymentTypeId;\n'
                      '    public int getPaymentTypeId() {\n'
                      '        return paymentTypeId;\n'
                      '    }\n'
                      '}\n'),
            {})

    def test_an_unannotated_primitive_getter_uses_the_property_name(self):
        self.assertEqual(
            self.scan('@Table(name = "thing")\n'
                      'public class Thing {\n'
                      '    @Id\n'
                      '    public String getCode() { return ""; }\n'
                      '    public int getPosition() { return 0; }\n'
                      '}\n'),
            {"thing": ["position"]})

    def test_a_class_level_access_annotation_outranks_the_id(self):
        """JPA lets an entity DECLARE its access type, and that beats
        where the identifier sits. Reading the annotation is what keeps
        `casemgmt_note` correct if it ever inherits its `@Id`."""
        self.assertEqual(
            self.scan('@Table(name = "thing")\n'
                      '@Access(AccessType.PROPERTY)\n'
                      'public class Thing {\n'
                      '    @Id\n'
                      '    private Integer id;\n'
                      '    private Boolean flag;\n'
                      '    @Column(name = "flag_col")\n'
                      '    public boolean isFlag() { return flag; }\n'
                      '}\n'),
            {"thing": ["flag_col"]})

    def test_a_class_level_field_access_annotation_is_honoured_too(self):
        # the other direction: an @Id on a getter does not make a
        # DECLARED field-access entity property-access
        self.assertEqual(
            self.scan('@Table(name = "thing")\n'
                      '@jakarta.persistence.Access('
                      'jakarta.persistence.AccessType.FIELD)\n'
                      'public class Thing {\n'
                      '    private int kept;\n'
                      '    @jakarta.persistence.Id\n'
                      '    public String getCode() { return ""; }\n'
                      '    public int getDropped() { return 0; }\n'
                      '}\n'),
            {"thing": ["kept"]})

    def test_the_named_access_form_is_read_too(self):
        """`value =` is optional in Java's single-element annotation
        syntax, so both spellings are legal and mean the same thing."""
        self.assertEqual(
            self.scan('@Table(name = "thing")\n'
                      '@Access(value = AccessType.PROPERTY)\n'
                      'public class Thing {\n'
                      '    @Id\n'
                      '    private Integer id;\n'
                      '    private Boolean flag;\n'
                      '    @Column(name = "flag_col")\n'
                      '    public boolean isFlag() { return flag; }\n'
                      '}\n'),
            {"thing": ["flag_col"]})

    def test_an_embedded_id_getter_is_property_access(self):
        """A composite key is still an identifier: `@EmbeddedId` on a
        getter says the entity is mapped through its getters exactly as
        `@Id` on one does."""
        self.assertEqual(
            self.scan('@Table(name = "thing")\n'
                      'public class Thing {\n'
                      '    @EmbeddedId\n'
                      '    public ThingPk getPk() { return null; }\n'
                      '    public int getPosition() { return 0; }\n'
                      '}\n'),
            {"thing": ["position"]})

    def test_an_entity_with_no_id_at_all_reads_fields_only(self):
        """A `@MappedSuperclass` fragment or an `@Embeddable` names no
        identifier. Field access is the conservative answer: it can only
        ever drop a column from the manifest, and a column missed is a
        NULL left alone."""
        self.assertEqual(
            self.scan('@Table(name = "thing")\n'
                      'public class Thing {\n'
                      '    private int kept;\n'
                      '    public int getDropped() { return 0; }\n'
                      '}\n'),
            {"thing": ["kept"]})

    def test_a_backtick_quoted_column_name_loses_its_quoting(self):
        """`Favorite.repeat` is spelled `@Column(name = "`repeat`")`:
        the backticks ask the provider to quote a reserved word, they
        are not part of the identifier. Passing them through produced a
        column name no CARLOS schema carries, and the caller then
        dropped a genuinely primitive column."""
        self.assertEqual(
            self.scan('@Table(name = "thing")\n'
                      'public class Thing {\n'
                      '    @Column(name = "`repeat`")\n'
                      '    private int repeat;\n'
                      '}\n'),
            {"thing": ["repeat"]})

    def test_a_transient_getter_is_not_a_column(self):
        self.assertEqual(
            self.scan('@Table(name = "thing")\n'
                      'public class Thing {\n'
                      '    @jakarta.persistence.Id\n'
                      '    public String getCode() { return ""; }\n'
                      '    @jakarta.persistence.Transient\n'
                      '    public int getCached() { return 0; }\n'
                      '}\n'),
            {})

    def test_a_brace_inside_a_string_does_not_move_the_class_body(self):
        self.assertEqual(
            self.scan('@Table(name = "thing")\n'
                      'public class Thing {\n'
                      '    private static final String Q = "{";\n'
                      '    private int facilityId;\n'
                      '}\n'),
            {"thing": ["facilityId"]})


class TestTheManifestVersionBindsAProfile(unittest.TestCase):

    """`SCHEMA_MAP_VERSION` is what `--resume` and `--cleanup` compare a
    workspace against, so it has to change whenever the rulings do.

    Two profiles differ in more than `TABLES` -- primitive columns, seed
    floors, CARLOS column lists -- and a digest taken over the tables
    alone would let two provinces whose classifications happened to
    coincide share a version. A workspace staged under one set of
    rulings could then be resumed under the other."""

    TABLES = {"t": {"class": "copy", "cols": ["a"]}}

    def versions(self, primitives=None):
        import sys
        gen = load_generator()
        sys.path.insert(0, str(GEN.parent))
        try:
            import overrides_schema as ov
        finally:
            sys.path.pop(0)
        return tuple(gen.schema_map_version(self.TABLES, ov, province, primitives or {})
                     for province in ("on", "bc"))

    def test_the_same_tables_under_two_provinces_differ(self):
        on, bc = self.versions()
        self.assertNotEqual(on, bc)

    def test_the_version_is_stable_for_one_province(self):
        self.assertEqual(self.versions()[0], self.versions()[0])

    def test_changing_null_coercion_invalidates_each_provinces_checkpoint(self):
        for before, after in zip(self.versions({"t": ["a"]}), self.versions()):
            self.assertNotEqual(before, after)

    def test_the_shipped_profiles_carry_distinct_versions(self):
        # the property that matters at run time, read off the manifest
        # the package actually ships
        default = o19map_schema.SCHEMA_MAP_VERSION
        for name, profile in o19map_schema.PROFILES.items():
            self.assertNotEqual(profile["SCHEMA_MAP_VERSION"], default, name)


class TestOnePackageCarriesEveryProvince(unittest.TestCase):

    """Emission of the second (and further) provincial profiles.

    debconf picks the province at install time from ONE .deb, so the
    manifest has to carry every profile and the caller selects with
    bind(). These tests pin the emitted shape: a profile per carried
    province, the default NOT duplicated inside PROFILES, a snapshot
    naming exactly the names bind() rebinds, and -- because
    o19_preflight.py is a 79-column file the lint gate covers -- a
    refusal rather than an overflowing line."""

    @classmethod
    def setUpClass(cls):
        cls.gen = load_generator()
        here = GEN.parent
        cls.ov = cls.gen.load_module(here / "overrides_schema.py")
        cls.props_ov = cls.gen.load_module(here / "overrides_props.py")

    def tables(self, predicate="`x` IS NOT NULL"):
        return {"thing": {"class": "copy", "cols": ["x"],
                          "patient_data": True,
                          "dropped": {"x": {"b3": True,
                                            "nondefault": predicate}}}}

    def emit(self, profiles=None, predicate="`x` IS NOT NULL"):
        def profile(name, tables, roles):
            return {"O19_PROFILE": name, "TABLES": tables, "STOCK_ROLE_NAMES": roles,
                    "SCHEMA_MAP_VERSION": self.gen.schema_map_version(tables, self.ov, name, {})}

        schema = profile("on", self.tables(predicate), ["doctor"])
        schema.update({
            "PROFILES": {name: profile(name, data["tables"], data["stock_role_names"])
                         for name, data in (profiles or {}).items() if name != "on"},
            "SUPPORTED_PROVINCES": list(self.ov.SUPPORTED_PROVINCES),
            "REQUIRED_TABLES": list(self.ov.REQUIRED_TABLES),
            "PREVENTION_TYPE_MAP": {},
        })
        return self.gen.render_preflight_block(
            self.gen.preflight_manifest_data(schema, self.props_ov))

    def test_a_second_province_is_emitted_and_the_default_is_not(self):
        block = self.emit({
            "on": {"tables": self.tables(), "stock_role_names": ["doctor"]},
            "bc": {"tables": self.tables(), "stock_role_names": ["nurse"]},
        })
        self.assertIn("PROFILE_BC = {", block)
        self.assertNotIn("PROFILE_ON = {", block)
        self.assertIn("PROFILES = {'bc': PROFILE_BC}", block)

    def test_with_no_second_province_profiles_is_empty(self):
        # bind() lives outside the block (hand-written in o19_preflight.py)
        # and still returns the default, so the callers need no
        # province-count special case
        block = self.emit({"on": {"tables": self.tables(),
                                  "stock_role_names": ["doctor"]}})
        self.assertIn("PROFILES = {}", block)
        self.assertNotIn("def bind(province):", block)

    def test_the_snapshot_names_exactly_what_bind_rebinds(self):
        """`_DEFAULT_PROFILE` is built from `_PROFILE_NAMES`. A name in
        PROFILES but missing from that tuple would be bound on the way
        out and never restored -- the one-way switch the snapshot
        exists to prevent."""
        block = self.emit({
            "on": {"tables": self.tables(), "stock_role_names": ["doctor"]},
            "bc": {"tables": self.tables(), "stock_role_names": ["nurse"]},
        })
        from carlos_ctl import o19_preflight
        emitted = list(o19_preflight._PROFILE_NAMES)
        self.assertEqual(emitted,
                         list(self.gen.PREFLIGHT_PROFILE_NAMES))
        # and every one of them really is written per province
        for name in emitted:
            self.assertIn("    {0!r}: ".format(name), block)

    def test_a_line_that_will_not_fit_79_columns_is_refused(self):
        """The preflight is hand-written at 79 columns and lint covers
        it, but its data is generated -- so an overflow has to fail
        HERE, naming the line, not as an E501 on a DO-NOT-EDIT file
        whose author is the generator."""
        long_predicate = "`" + "x" * 90 + "` IS NOT NULL"
        with self.assertRaises(SystemExit) as caught:
            self.emit(predicate=long_predicate)
        self.assertIn("79 columns", str(caught.exception))

    def test_shipped_phone_conversion_follows_the_compiled_field_registry(self):
        path = self.gen.MANIFEST_DIR / "o19map_schema.json"
        marker = json.loads(path.read_text(encoding="utf-8"))["PHONE_CONVERSION"]
        self.assertEqual(marker, self.gen.phone_conversion_section())
        self.assertEqual(marker["whole_columns"]["provider"], ["comments"])
        self.assertEqual(marker["added_row_keys"]["demographicExt"],
                         ["phone_preference", "phoneComment"])
        self.assertIn("hPhoneExt", marker["contact_keys"]["demographicExt"])
        self.assertIn("pref.fax", marker["contact_keys"]["property"])

    def test_the_shipped_schema_manifest_snapshot_matches_too(self):
        # the same contract on the schema loader: the names it snapshots
        # for bind() are the names the generator repeats per province
        self.assertEqual(list(o19map_schema._PROFILE_NAMES),
                         list(self.gen.PROFILE_NAMES))
        for province, profile in o19map_schema.PROFILES.items():
            self.assertEqual(sorted(profile), sorted(self.gen.PROFILE_NAMES),
                             province)


class TestAdaptiveColumnRulings(unittest.TestCase):

    """The CARLOS columns a map leaves unfilled: which the CLI may fill
    from a source's same-named column (`adaptive`), and which it may not
    (`held`, with the reason).

    Synthetic schemas, so each rule is seen deciding on its own; the
    shipped lists are checked in test_manifest_integrity.py."""

    @classmethod
    def setUpClass(cls):
        cls.gen = load_generator()

    def test_the_type_is_spelled_as_information_schema_spells_it(self):
        for definition, expected in (
                ("varchar(255) DEFAULT NULL", "varchar(255)"),
                ("INT(10) UNSIGNED NOT NULL AUTO_INCREMENT",
                 "int(10) unsigned"),
                ("integer NOT NULL", "int"),
                ("enum('A','b') NOT NULL DEFAULT 'A'", "enum('A','b')"),
                ("datetime DEFAULT CURRENT_TIMESTAMP", "datetime"),
                ("decimal(10, 2) NOT NULL", "decimal(10,2)"),
                ("tinyint(1) signed DEFAULT 0", "tinyint(1)"),
                ("bigint(20) unsigned zerofill", "bigint(20) unsigned zerofill"),
                # ZEROFILL is unsigned, and the server says so
                ("int(11) zerofill", "int(11) unsigned zerofill"),
                ("INT(5) ZEROFILL UNSIGNED NOT NULL", "int(5) unsigned zerofill"),
                ("tinyint zerofill", "tinyint unsigned zerofill"),
                # an ENUM or SET member is a value: case and inner spaces
                # stay; the server drops only its trailing spaces
                ("enum('Not Set','Yes') NOT NULL DEFAULT 'Not Set'",
                 "enum('Not Set','Yes')"),
                ("enum('in  side',' lead','trail  ')",
                 "enum('in  side',' lead','trail')"),
                ("ENUM ( 'a' , \"b\" ) DEFAULT 'a'", "enum('a','b')"),
                ("enum('a)b','c,d') COMMENT 'x'", "enum('a)b','c,d')"),
                ("enum('it''s','it\\'s','a\\\\b')",
                 "enum('it''s','it''s','a\\\\b')"),
                ("set('x','y') DEFAULT NULL", "set('x','y')"),
                # a list this cannot read gives no type, so the column is
                # archived rather than copied on a guess
                ("enum(a,b)", ""), ("enum('a\\nb')", ""), ("enum('a'", ""),
                ("", "")):
            with self.subTest(definition=definition):
                self.assertEqual(self.gen.column_base_type(definition),
                                 expected)

    def test_a_declaration_says_whether_the_column_holds_null(self):
        for definition, expected in (
                ("varchar(255) DEFAULT NULL", True),
                ("int(11)", True),
                ("int(11) NOT NULL DEFAULT 0", False),
                ("INT NOT  NULL", False),
                ("int PRIMARY KEY", False),
                ("tinyint(1) NULL", True),
                # a string literal is data, never the attribute
                ("varchar(20) DEFAULT 'not null'", True),
                ("varchar(20) COMMENT 'NOT NULL in OSCAR 15'", True),
                ("varchar(20) NOT NULL COMMENT 'may be null'", False),
                # a TIMESTAMP that says neither is the server's to decide
                ("timestamp", None),
                ("timestamp DEFAULT CURRENT_TIMESTAMP", None),
                ("timestamp NULL DEFAULT NULL", True),
                ("timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP", False),
                ("datetime", True), ("date NOT NULL", False)):
            with self.subTest(definition=definition):
                self.assertIs(self.gen.column_nullable(definition), expected)

    def test_a_guarded_widening_reaches_the_ruled_type_and_never_narrows(self):
        # V1.0.59.8.1 and V1.0.59.15 widen residentialCity in DDL built
        # with CONCAT, behind a length guard, which the parser masks; the
        # adaptive ruling states the type that results
        baseline = ("CREATE TABLE demographic (demographic_no INT NOT NULL,"
                    " residentialCity varchar(50) DEFAULT NULL,"
                    " PRIMARY KEY (demographic_no));\n"
                    "CREATE TABLE demographicArchive (id INT NOT NULL,"
                    " residentialCity varchar(50) DEFAULT NULL,"
                    " PRIMARY KEY (id));\n")
        with tempfile.TemporaryDirectory() as d:
            files = []
            for name, text in (
                    ("V1__baseline_schema.sql", baseline),
                    ("V1.0.59.8.1__cds_import_ledger.sql", "SELECT 1;\n"),
                    ("V1.0.59.15__cds_file_verification_epoch.sql",
                     "SELECT 1;\n")):
                files.append(Path(d) / name)
                files[-1].write_text(text, encoding="utf-8")
            carlos = self.gen.load_schema(files)
        for table in ("demographic", "demographicArchive"):
            with self.subTest(table=table):
                declared = carlos.tables[table]["residentialCity"]
                self.assertEqual(self.gen.column_base_type(declared),
                                 "varchar(80)")
                self.assertIs(self.gen.column_nullable(declared), True)

        schema = self.gen.Schema()
        schema.feed("CREATE TABLE w (c VARCHAR(120) NOT NULL DEFAULT '',"
                    " n VARCHAR(10) NOT NULL, t TEXT);\n")
        # wider storage stays as it is, and the reference is case-blind
        self.gen.widen_varchar(schema, "w", "C", 80)
        self.assertEqual(self.gen.column_base_type(schema.tables["w"]["c"]),
                         "varchar(120)")
        # the rest of the declaration is kept
        self.gen.widen_varchar(schema, "w", "n", 80)
        self.assertEqual(self.gen.column_base_type(schema.tables["w"]["n"]),
                         "varchar(80)")
        self.assertIs(self.gen.column_nullable(schema.tables["w"]["n"]), False)
        for column in ("t", "missing"):
            with self.subTest(column=column):
                with self.assertRaises(ValueError):
                    self.gen.widen_varchar(schema, "w", column, 80)

    def rulings(self, tables, extra_sql="", origins=None, primitives=None,
                held_columns=None):
        """classify_unfilled_columns over a two-file CARLOS migration set:
        a genesis baseline and one forward migration (`extra_sql`), with
        `held_columns` as the overlay's ADAPTIVE_HELD_COLUMNS."""
        baseline = (
            "CREATE TABLE t (id INT NOT NULL AUTO_INCREMENT, name VARCHAR(60),"
            " extra VARCHAR(255) DEFAULT NULL, code VARCHAR(10),"
            " g INT GENERATED ALWAYS AS (id + 1) VIRTUAL,"
            " parentId INT, PRIMARY KEY (id), UNIQUE KEY u_code (code));\n"
            "CREATE TABLE m (id INT NOT NULL, type VARCHAR(20), extra INT,"
            " PRIMARY KEY (id));\n"
            "CREATE TABLE security (security_no INT NOT NULL, mfaSecret"
            " VARCHAR(255), PRIMARY KEY (security_no));\n"
            "CREATE TABLE parent (id INT NOT NULL, PRIMARY KEY (id));\n")
        with tempfile.TemporaryDirectory() as d:
            files = [Path(d) / "V1__baseline_schema.sql",
                     Path(d) / "V1.0.3__forward.sql"]
            files[0].write_text(baseline, encoding="utf-8")
            files[1].write_text(extra_sql or "SELECT 1;\n", encoding="utf-8")
            carlos = self.gen.Schema()
            for f in files:
                self.gen.feed_schema_file(carlos, f)
            ov = types.SimpleNamespace(
                ADAPTIVE_LOGIN_TABLES={"security": "sign-in credentials"},
                CREDENTIAL_TABLES=(),
                ADAPTIVE_HELD_COLUMNS=held_columns or {})
            self.gen.classify_unfilled_columns(tables, carlos, files,
                                               origins or {}, ov, primitives)
        return tables

    def test_each_rule_holds_its_own_columns(self):
        tables = self.rulings(
            {"t": {"class": "copy", "cols": ["id", "name"]},
             "m": {"class": "merge", "cols": ["id", "type"]},
             "security": {"class": "copy", "cols": ["security_no"]},
             "parent": {"class": "reference", "cols": ["id"]}},
            extra_sql="ALTER TABLE t ADD COLUMN carlos_only TINYINT(1);\n",
            origins={"t.extra": "update-2019-03-11.sql"})
        t = tables["t"]
        self.assertEqual(t["adaptive"], {"extra": {
            "origin": "update-2019-03-11.sql", "type": "varchar(255)",
            "nullable": True}})
        self.assertEqual(t["held"]["code"], "unique key")
        self.assertEqual(t["held"]["g"], "generated column")
        self.assertIn("names parent ids", t["held"]["parentId"])
        self.assertIn("V1.0.3__forward.sql", t["held"]["carlos_only"])
        self.assertNotIn("id", t.get("held", {}))
        self.assertEqual(set(tables["m"]["held"]), {"extra"})
        self.assertIn("merge table", tables["m"]["held"]["extra"])
        self.assertNotIn("adaptive", tables["m"])
        self.assertIn("login table", tables["security"]["held"]["mfaSecret"])
        self.assertNotIn("adaptive", tables["security"])
        # a reference table's columns are never ruled: its rows never land
        self.assertNotIn("held", tables["parent"])

    def test_a_ruling_carries_carlos_nullability_and_primitives(self):
        tables = self.rulings(
            {"t": {"class": "copy", "cols": ["id", "name"]},
             "parent": {"class": "reference", "cols": ["id"]}},
            extra_sql=("ALTER TABLE t ADD COLUMN `count` INT NOT NULL "
                       "DEFAULT 0;\n"),
            origins={"t.count": "update-2015-01-01.sql",
                     "t.extra": "update-2019-03-11.sql"},
            primitives={"T": ["COUNT", "extra"], "other": ["x"]})
        # `count` is CARLOS's own (a forward migration), so it is held;
        # the rule is read on the dated-script column alone
        self.assertNotIn("count", tables["t"].get("adaptive", {}))
        self.assertEqual(tables["t"]["adaptive"]["extra"], {
            "origin": "update-2019-03-11.sql", "type": "varchar(255)",
            "nullable": True, "primitive": True})

    def test_a_filled_column_is_neither(self):
        tables = self.rulings(
            {"t": {"class": "copy", "cols": ["id", "name", "code", "parentId"],
                   "value_exprs": {"extra": "NULL"}}})
        self.assertNotIn("adaptive", tables["t"])
        self.assertEqual(set(tables["t"]["held"]), {"g"})

    def test_a_source_column_the_map_reads_or_drops_rules_its_namesake(self):
        # the dump's `extra` lands in `name` and its `code` is dropped, so
        # CARLOS's own `extra` and `code` are never filled from them
        tables = self.rulings(
            {"t": {"class": "copy", "cols": ["id", "name"],
                   "renames": {"name": "extra"},
                   "dropped": {"code": "superseded"}},
             "parent": {"class": "reference", "cols": ["id"]}})
        ruled = set(tables["t"].get("adaptive", {}))
        ruled.update(tables["t"].get("held", {}))
        self.assertFalse(ruled & {"extra", "code"})
        self.assertEqual(tables["t"]["held"]["g"], "generated column")

    def test_a_curated_column_is_held_with_its_reason(self):
        # `extra` would be adaptive; the overlay holds it, and its
        # neighbours keep their own rulings
        why = "an id in the source installation's own list"
        tables = self.rulings(
            {"t": {"class": "copy", "cols": ["id", "name"]},
             "parent": {"class": "reference", "cols": ["id"]}},
            held_columns={"t": {"EXTRA": why}})
        self.assertNotIn("adaptive", tables["t"])
        self.assertEqual(tables["t"]["held"]["extra"], why)
        self.assertEqual(tables["t"]["held"]["code"], "unique key")

    def test_a_curated_column_that_holds_nothing_is_refused(self):
        stale = (
            # not a CARLOS column
            ({"t": {"missing": "x"}}, "not a CARLOS column"),
            # not a copy-class table
            ({"m": {"extra": "x"}}, "not a copy-class"),
            # the map fills it
            ({"t": {"name": "x"}}, "the map fills"),
            # a key holds it first
            ({"t": {"code": "x"}}, "the map fills or another rule"))
        for held, message in stale:
            with self.subTest(held=held):
                with self.assertRaises(SystemExit) as cm:
                    self.rulings(
                        {"t": {"class": "copy", "cols": ["id", "name"]},
                         "m": {"class": "merge", "cols": ["id", "type"]},
                         "parent": {"class": "reference", "cols": ["id"]}},
                        held_columns=held)
                self.assertIn(message, str(cm.exception))

    def test_every_spelling_of_an_added_unique_key_is_read(self):
        # CARLOS's idempotent migrations add keys IF NOT EXISTS
        # (V1.0.59.30); a plain KEY is not unique
        with tempfile.TemporaryDirectory() as d:
            f = Path(d) / "V1.0.3__keys.sql"
            f.write_text(
                "ALTER TABLE a ADD UNIQUE KEY IF NOT EXISTS uq_a (x, y);\n"
                "ALTER TABLE b ADD CONSTRAINT c UNIQUE INDEX uq_b (p);\n"
                "ALTER TABLE c ADD UNIQUE IF NOT EXISTS (q);\n"
                "ALTER TABLE d ADD UNIQUE `uq d` (r), ADD KEY k (s);\n",
                encoding="utf-8")
            unique = self.gen.carlos_unique_columns([f])
        self.assertEqual(unique, {"a": {"x", "y"}, "b": {"p"}, "c": {"q"},
                                  "d": {"r"}})

    def test_a_generated_column_in_a_unique_key_is_held_as_generated(self):
        # nothing can write it, whatever key names it
        tables = self.rulings(
            {"t": {"class": "copy", "cols": ["id", "name"]},
             "parent": {"class": "reference", "cols": ["id"]}},
            extra_sql=("ALTER TABLE t ADD UNIQUE KEY IF NOT EXISTS uq_g "
                       "(g, name);\n"))
        self.assertEqual(tables["t"]["held"]["g"], "generated column")

    def test_a_primary_key_the_map_leaves_unfilled_is_held(self):
        tables = self.rulings({"t": {"class": "copy", "cols": ["name"]}})
        self.assertEqual(tables["t"]["held"]["id"], "primary key")

    def test_a_column_the_genesis_baseline_creates_is_not_carlos_own(self):
        with tempfile.TemporaryDirectory() as d:
            files = [Path(d) / "V1__baseline_schema.sql",
                     Path(d) / "V1.0.1__on_schema.sql",
                     Path(d) / "V1.0.3__later.sql"]
            files[0].write_text("CREATE TABLE a (id INT);\n", encoding="utf-8")
            files[1].write_text("ALTER TABLE a ADD b INT;\n", encoding="utf-8")
            files[2].write_text("ALTER TABLE a ADD c INT;\n"
                                "CREATE TABLE z (id INT);\n",
                                encoding="utf-8")
            added = self.gen.carlos_forward_columns(files)
        self.assertEqual(added, {("a", "c"): "V1.0.3__later.sql",
                                 ("z", "id"): "V1.0.3__later.sql"})


class TestSchemaPatchHistory(unittest.TestCase):

    """The dated scripts the CLI's source fingerprint looks for."""

    @classmethod
    def setUpClass(cls):
        cls.gen = load_generator()

    def history(self, oscar_scripts, later_scripts, **kwargs):
        with tempfile.TemporaryDirectory() as d:
            oscar = Path(d) / "oscar"
            updates = oscar / self.gen.O19_UPDATES_DIR
            updates.mkdir(parents=True)
            legacy = Path(d) / "legacy"
            legacy.mkdir()
            for folder, scripts in ((updates, oscar_scripts),
                                    (legacy, later_scripts)):
                for name, sql in scripts.items():
                    (folder / name).write_text(sql, encoding="utf-8")
            ov = types.SimpleNamespace(CARLOS_LEGACY_PATCHES_FROM="2025-08-13")
            with mock.patch.object(self.gen, "LEGACY_UPDATES_DIR", legacy):
                return self.gen.schema_patch_history(oscar, ov, **kwargs)

    def test_markers_are_what_each_script_left_standing(self):
        h = self.history(
            {"update-2010-01-01.sql": "CREATE TABLE a (id INT, x INT);",
             "update-2011-01-01.sql": "ALTER TABLE a ADD y INT;",
             "update-2012-01-01.sql": "ALTER TABLE a DROP COLUMN x;",
             "update-2012-06-01.sql": "INSERT INTO a VALUES (1, 2);",
             "update-2013-01-01-bc.sql": "CREATE TABLE bconly (id INT);"},
            {"update-2014-01-01.sql": "CREATE TABLE b (id INT);",
             "update-2011-01-01.sql": "ALTER TABLE a ADD ignored INT;",
             "update-2026-01-01.sql": "CREATE TABLE carlos_own (id INT);"})
        self.assertEqual(h["patches"], [
            ("update-2010-01-01.sql", "oscar", "", ("a",)),
            ("update-2011-01-01.sql", "oscar", "", ("a.y",)),
            ("update-2013-01-01-bc.sql", "oscar", "bc", ("bconly",)),
            ("update-2014-01-01.sql", "later", "", ("b",)),
        ])
        # a DROP-only script and a data-only one leave nothing to find
        self.assertEqual(h["unmarked"], 2)
        self.assertEqual(h["origin"]["a.y"], "update-2011-01-01.sql")
        self.assertEqual(h["origin"]["a.id"], "update-2010-01-01.sql")
        self.assertNotIn("a.x", h["origin"])
        self.assertNotIn("carlos_own", h["origin"])

    def test_the_order_inside_one_script_decides_what_it_leaves(self):
        # update-2011-04-01.sql drops DemographicContact, which no earlier
        # script made, and creates it: it is the origin of the table it
        # leaves. One that creates a table, or adds a column, and then
        # removes it is the origin of neither, and the same holds within
        # one ALTER's clauses.
        h = self.history(
            {"update-2010-01-01.sql": "CREATE TABLE b (id INT, n INT);",
             "update-2011-04-01.sql": "DROP TABLE if exists dc;\n"
                                      "create table dc (id INT, kind INT);",
             "update-2011-05-01.sql": "CREATE TABLE tmp (id INT);\n"
                                      "DROP TABLE tmp;",
             "update-2011-06-01.sql": "ALTER TABLE b DROP COLUMN n, "
                                      "ADD COLUMN n BIGINT;",
             "update-2011-07-01.sql": "ALTER TABLE b ADD COLUMN m INT, "
                                      "DROP COLUMN m;"}, {})
        self.assertEqual(h["patches"], [
            ("update-2010-01-01.sql", "oscar", "", ("b",)),
            ("update-2011-04-01.sql", "oscar", "", ("dc",)),
            ("update-2011-06-01.sql", "oscar", "", ("b.n",))])
        self.assertEqual(h["origin"]["dc"], "update-2011-04-01.sql")
        self.assertEqual(h["origin"]["dc.kind"], "update-2011-04-01.sql")
        self.assertEqual(h["origin"]["b.n"], "update-2011-06-01.sql")
        self.assertNotIn("tmp", h["origin"])
        self.assertNotIn("b.m", h["origin"])
        self.assertEqual(h["unmarked"], 2)

    def test_a_table_created_again_stays_its_first_creators(self):
        # update-2011-03-14.sql drops EyeformConsultationReport and creates
        # it with the columns update-2011-03-10.sql gave it: a database
        # stopped between the two has the table too, so the table is the
        # earlier script's, and the later one is marked only by what its
        # definition adds. `log` came from the install, and the scripts
        # before update-2010-07-07.sql only altered it: nothing tells the
        # columns its re-creation lists from ones the install had.
        h = self.history(
            {"update-2009-06-15.sql": "ALTER TABLE log ADD data TEXT;",
             "update-2010-07-07.sql": "create table log_temp like log;\n"
                                      "drop table log;\n"
                                      "CREATE TABLE log (id INT, action TEXT,"
                                      " data TEXT);\n"
                                      "drop table log_temp;",
             "update-2011-03-10.sql": "CREATE TABLE ecr (id INT, note TEXT);",
             "update-2011-03-14.sql": "DROP TABLE IF EXISTS ecr;\n"
                                      "CREATE TABLE ecr (id INT, note TEXT);",
             "update-2011-06-18.sql": "CREATE TABLE hrm (id INT, name TEXT);",
             "update-2011-07-19.sql": "DROP TABLE hrm;\n"
                                      "CREATE TABLE hrm (id INT, name TEXT, "
                                      "mnemonic TEXT);\n"
                                      "CREATE TABLE other (id INT);",
             "update-2012-04-24.sql": "CREATE TABLE vac (vacancy_id INT, "
                                      "name TEXT);",
             "update-2012-05-29.sql": "DROP TABLE vac;\n"
                                      "CREATE TABLE vac (id INT, name TEXT);",
             "update-2012-06-29.sql": "DROP TABLE vac;\n"
                                      "CREATE TABLE vac (id INT, name TEXT, "
                                      "made DATE);"}, {})
        self.assertEqual(h["patches"], [
            ("update-2009-06-15.sql", "oscar", "", ("log.data",)),
            ("update-2011-03-10.sql", "oscar", "", ("ecr",)),
            ("update-2011-06-18.sql", "oscar", "", ("hrm",)),
            ("update-2011-07-19.sql", "oscar", "", ("hrm.mnemonic", "other")),
            ("update-2012-04-24.sql", "oscar", "", ("vac",)),
            ("update-2012-05-29.sql", "oscar", "", ("vac.id",)),
            ("update-2012-06-29.sql", "oscar", "", ("vac.made",))])
        # the two re-creations that changed nothing
        self.assertEqual(h["unmarked"], 2)
        self.assertEqual(h["origin"]["ecr"], "update-2011-03-10.sql")
        self.assertEqual(h["origin"]["ecr.note"], "update-2011-03-10.sql")
        self.assertEqual(h["origin"]["hrm.name"], "update-2011-06-18.sql")
        self.assertEqual(h["origin"]["hrm.mnemonic"], "update-2011-07-19.sql")
        self.assertEqual(h["origin"]["vac.name"], "update-2012-04-24.sql")
        self.assertEqual(h["origin"]["log.data"], "update-2009-06-15.sql")
        # removed by a re-creation, or listed by one against a definition
        # the history cannot see
        for gone in ("vac.vacancy_id", "log", "log.action", "log_temp"):
            self.assertNotIn(gone, h["origin"])

    def test_install_scripts_alone_decide_a_scripts_province(self):
        # what main builds: OSCAR 19's oscarinit_bc.sql and the dated
        # update-2008-02-21.sql both create formBCAR2007, and an Ontario
        # install does not have it
        with tempfile.TemporaryDirectory() as d:
            oscar = Path(d) / "oscar"
            mysql = oscar / "database" / "mysql"
            for name in ("oscarinit.sql", "oscarinit_on.sql",
                         "oscarinit_bc.sql", "oscardata.sql",
                         "oscardata_on.sql", "oscardata_bc.sql", "icd9.sql",
                         "icd10.sql", "measurementMapData.sql",
                         "caisi/initcaisi.sql", "caisi/updates/x.sql",
                         "olis/olisinit.sql",
                         "rourke2009_from_oscarinit_bc.sql"):
                (mysql / name).parent.mkdir(parents=True, exist_ok=True)
                (mysql / name).write_text("", encoding="utf-8")
            (mysql / "oscarinit.sql").write_text(
                "CREATE TABLE shared (id INT);\n", encoding="utf-8")
            (mysql / "oscarinit_on.sql").write_text(
                "CREATE TABLE formonar (id INT);\n", encoding="utf-8")
            (mysql / "oscarinit_bc.sql").write_text(
                "CREATE TABLE formbcar2007 (id INT, n INT);\n",
                encoding="utf-8")
            scripts = {
                "update-2008-02-21.sql": "CREATE TABLE formBCAR2007 "
                                         "(id INT);",
                "update-2008-12-16.sql": "ALTER TABLE formBCAR2007 ADD "
                                         "column n INT;",
                "update-2009-01-01.sql": "ALTER TABLE shared ADD n INT;",
                "update-2012-04-24.sql": "CREATE TABLE vacancy (id INT);",
                "update-2012-05-29.sql": "ALTER TABLE vacancy ADD x INT;\n"
                                         "ALTER TABLE formonar ADD y INT;"}
            updates = mysql / "updates"
            updates.mkdir()
            for name, sql in scripts.items():
                (updates / name).write_text(sql, encoding="utf-8")
            tables = self.gen.province_install_tables(oscar)
            ov = types.SimpleNamespace(CARLOS_LEGACY_PATCHES_FROM="2025-08-13")
            legacy = Path(d) / "legacy"
            legacy.mkdir()
            with mock.patch.object(self.gen, "LEGACY_UPDATES_DIR", legacy):
                h = self.gen.schema_patch_history(oscar, ov,
                                                  province_tables=tables)
        self.assertIn("formbcar2007", tables["bc"])
        self.assertNotIn("formbcar2007", tables["on"])
        self.assertIn("shared", tables["on"] & tables["bc"])
        self.assertEqual(h["patches"], [
            ("update-2008-02-21.sql", "oscar", "bc", ("formbcar2007",)),
            ("update-2008-12-16.sql", "oscar", "bc", ("formbcar2007.n",)),
            ("update-2009-01-01.sql", "oscar", "", ("shared.n",)),
            ("update-2012-04-24.sql", "oscar", "", ("vacancy",)),
            # on a table any clinic can have and one only Ontario's
            # install has: a BC clinic that ran it shows the former only
            ("update-2012-05-29.sql", "oscar", "", ("vacancy.x",))])

    def test_a_later_script_is_not_credited_with_an_install_object(self):
        h = self.history({}, {"update-2014-01-01.sql":
                              "CREATE TABLE b (id INT);\n"
                              "ALTER TABLE c ADD n INT;"},
                         install_objects=frozenset({"b", "b.id"}))
        self.assertEqual(h["patches"], [
            ("update-2014-01-01.sql", "later", "", ("c.n",))])

    def test_a_script_on_one_provinces_tables_is_tagged_with_it(self):
        h = self.history(
            {"update-2010-01-01.sql": "ALTER TABLE formbc ADD n INT;",
             "update-2010-02-01.sql": "ALTER TABLE shared ADD n INT;",
             "update-2010-03-01.sql": "ALTER TABLE onlyhere ADD n INT;"}, {},
            province_tables={"on": frozenset({"shared"}),
                             "bc": frozenset({"shared", "formbc"})})
        self.assertEqual([(p[0], p[2]) for p in h["patches"]], [
            ("update-2010-01-01.sql", "bc"),
            ("update-2010-02-01.sql", ""),
            ("update-2010-03-01.sql", "")])

    def test_the_block_is_python_a_79_column_file_can_carry(self):
        import ast
        markers = tuple("long_table_name_{0}.column_{0}".format(i)
                        for i in range(6))
        history = {"unmarked": 3, "patches": [
            ("update-2010-01-01.sql", "oscar", "", ("a",)),
            ("update-2011-01-01(2).sql", "later", "bc", markers)]}
        block = self.gen.render_patch_block(history, "a" * 40)
        self.assertTrue(block.startswith(self.gen.PATCH_MARKER_BEGIN))
        self.assertTrue(block.endswith(self.gen.PATCH_MARKER_END))
        self.assertLessEqual(max(len(line) for line in block.split("\n")),
                             79)
        names = {}
        exec(compile(ast.parse(block), "<block>", "exec"), names)
        self.assertEqual(names["SCHEMA_PATCH_UNMARKED"], 3)
        self.assertEqual(names["SCHEMA_PATCHES"], tuple(history["patches"]))

    def test_a_long_script_is_marked_from_its_first_object_to_its_last(self):
        script = "".join("ALTER TABLE a ADD c{0} INT;\n".format(i)
                         for i in range(1, 10))
        h = self.history({"update-2010-01-01.sql": "CREATE TABLE a (id INT);",
                          "update-2011-01-01.sql": script}, {})
        self.assertEqual(h["patches"][1], (
            "update-2011-01-01.sql", "oscar", "",
            ("a.c1", "a.c2", "a.c4", "a.c5", "a.c7", "a.c9")))
        self.assertEqual(self.gen.spread_markers(["x", "y"]), ("x", "y"))
        self.assertEqual(len(self.gen.spread_markers(
            [str(i) for i in range(100)])), self.gen.PATCH_MARKER_LIMIT)

    def test_both_blocks_are_written_together_or_not_at_all(self):
        gen = self.gen
        old_data = "{0}\nOLD = 1\n{1}".format(gen.MARKER_BEGIN, gen.MARKER_END)
        new_data = "{0}\nNEW = 1\n{1}".format(gen.MARKER_BEGIN, gen.MARKER_END)
        with tempfile.TemporaryDirectory() as d:
            path = Path(d) / "o19_preflight.py"
            # the second block's end marker is missing
            text = ("a = 1\n" + old_data + "\nb = 2\n"
                    + gen.PATCH_MARKER_BEGIN + "\nP = 1\n")
            path.write_text(text, encoding="utf-8")
            os.chmod(path, 0o640)
            first = gen.replace_marked(text, new_data, where=path)
            with self.assertRaises(SystemExit):
                gen.replace_marked(first, "x", gen.PATCH_MARKER_BEGIN,
                                   gen.PATCH_MARKER_END, path)
            self.assertEqual(path.read_text(encoding="utf-8"), text)
            self.assertTrue(gen.rewrite_markers(path, new_data))
            self.assertIn("NEW = 1", path.read_text(encoding="utf-8"))
            self.assertEqual(path.stat().st_mode & 0o777, 0o640)
            self.assertEqual(sorted(p.name for p in Path(d).iterdir()),
                             ["o19_preflight.py"])

    def test_an_older_cli_without_the_block_is_recognised(self):
        self.assertFalse(self.gen.patch_block_expected("x = 1\n"))
        self.assertTrue(self.gen.patch_block_expected(
            "a\n" + self.gen.PATCH_MARKER_BEGIN + "\n"))


def _names_in_list(text, name):
    """The string entries of a generated `NAME = [...]` literal."""
    body = text.split("\n{0} = [".format(name), 1)[1].split("]", 1)[0]
    return re.findall(r"'([^']+)'", body)


if __name__ == "__main__":
    unittest.main()
