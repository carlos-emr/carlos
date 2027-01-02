# SPDX-License-Identifier: AGPL-3.0-or-later
# Copyright (C) 2026 CARLOS Contributors
# test_oauth_access_tokens_remain_live_with_their_original_credentials, by José Martínez Ríos
# (#5395), was contributed under AGPL-3.0-only and stays under it.
# See docs/legal/relicensing/outside-authors-2026-12-24.md.
"""Integrity contract for the generated OSCAR 19 import manifests.

These tests gate what the manifest is allowed to ship: every table
consciously classified, every copy/merge column list grounded in the CARLOS
target schema, and the archive/drop policy invariants from
docs/oscar19-to-carlos-migration-plan.md §4. They compare the generated
manifests with the current migration sources — no database, no network.

Run (from the repository root):
    python3 -m unittest discover -s scripts/migration/o19/tests -t .
"""

import ast
import contextlib
import importlib.util
import io
import json
import re
import tempfile
import unittest
from pathlib import Path
from types import SimpleNamespace

from carlos_ctl import o19etl, o19import, o19manifest, o19map_props, o19map_schema, o19props


def load_generator():
    """The repo-side generator, for the overlay rulings it resolves --
    province scoping lives there, not in the overlay file."""
    path = (Path(__file__).resolve().parents[4] / "scripts" / "migration"
            / "o19" / "generate_manifests.py")
    spec = importlib.util.spec_from_file_location("generate_manifests",
                                                  path)
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


def profile_data(province=None):
    """The manifest's per-province names for `province`, or the
    module-level default when None.

    Read WITHOUT calling bind(): binding mutates module globals, and a
    test that leaves the manifest on another province leaks into every
    test that runs after it (which is exactly how the first cut of these
    tests failed)."""
    default = o19map_schema._DEFAULT_PROFILE
    if province is None or province == default["O19_PROFILE"]:
        return default
    return o19map_schema.PROFILES[province]


VALID_CLASSES = {"copy", "merge", "reference", "archive", "drop"}
VALID_DISPOSITIONS = {
    "carry", "carry-secret", "translate", "deploy-owned", "dropped-flag",
}


class TestPackagedTargetSchemaColumns(unittest.TestCase):

    def test_stable_tables_are_optional_and_copy_only_matching_source_columns(self):
        generator = load_generator()
        overlay = load_overrides()
        stable = generator.load_schema([OVERRIDES.parent / "fixtures/stable-tables.sql"])
        self.assertEqual(o19map_schema.O19_STABLE_SOURCE_COMMIT, overlay.STABLE_SOURCE_COMMIT)
        self.assertEqual(o19map_schema.O19_SOURCE_COMMIT, "a7900d569d3faf741993e5e1da8c14021bbefede")
        self.assertEqual(len(stable.tables), 21)
        baseline = generator.Schema("union")
        for province in generator.PROVINCES:
            profile = profile_data(province)
            combined = generator.with_stable_tables(baseline, stable, province, overlay)
            self.assertFalse(baseline.tables)
            self.assertFalse(baseline.pks)
            expected = combined.tables.keys()
            self.assertEqual(len(expected), 18 if province == "on" else 21)
            # The native form histories have a live destination in either province.
            native = stable.tables.keys() & generator.NATIVE_FORM_TABLES
            self.assertEqual(native, {"formRourke2017", "form_boolean_value", "formBCAR2020",
                                      "formBCAR2020Data", "formBCAR2020Text"})
            self.assertEqual(stable.tables.keys() & profile["TABLES"].keys(), expected | native)
            self.assertTrue((expected | native).isdisjoint(o19map_schema.REQUIRED_TABLES))
            for name in sorted(expected | native):
                with self.subTest(province=province, table=name):
                    entry = profile["TABLES"][name]
                    self.assertEqual(entry["class"], "copy")
                    source = stable.tables[name].keys()
                    target = profile["CARLOS_COLUMNS"][name]
                    if name in native:
                        # carlos-ctl refuses a native form rule that does more than copy.
                        self.assertEqual(entry["native_form"], "verbatim-v1")
                        self.assertLessEqual(entry.keys(), {"class", "cols", "native_form", "charset_scan"})
                        self.assertEqual(entry["cols"], target)
                        self.assertEqual(set(target), source)
                        self.assertNotIn(name, overlay.VALUE_EXPRS)
                        self.assertNotIn(name, overlay.PRESERVE_EXPRESSION_INPUTS)
                        continue
                    derived = overlay.VALUE_EXPRS.get(name, {})
                    self.assertEqual(entry.get("value_exprs", {}), derived)
                    self.assertEqual(entry["cols"], [c for c in target if c in source or c in derived])
                    self.assertEqual(set(entry.get("dropped", {})),
                                     (source - set(target)) | overlay.PRESERVE_EXPRESSION_INPUTS.get(name, set()))
                    self.assertFalse(entry.get("replace_seed"))
            self.assertEqual(profile["TABLES"]["consultationRequestsArchive"]["fk_remap"],
                             {"serviceId": "consultationServices"})
            self.assertEqual(profile["TABLES"]["EFormDocs"]["value_exprs"], overlay.VALUE_EXPRS["EFormDocs"])

    def test_stable_tables_require_a_live_target_and_cannot_override_the_baseline(self):
        generator = load_generator()
        overlay = load_overrides()
        stable = generator.load_schema([OVERRIDES.parent / "fixtures/stable-tables.sql"])
        baseline = generator.Schema("union")
        baseline.apply_create("EFormDocs", "clinic_column INT")
        with self.assertRaisesRegex(SystemExit, "EFormDocs already exists"):
            generator.with_stable_tables(baseline, stable, "on", overlay)
        # Exercise each guard independently. The real fixture is loaded by
        # with_stable_tables, only the simulated target lacks EFormDocs.
        target = generator.Schema()
        target.tables = {k: v for k, v in stable.tables.items() if k != "EFormDocs"}
        with self.assertRaisesRegex(SystemExit, "EFormDocs has no CARLOS target"):
            generator.with_stable_tables(generator.Schema(), target, "on", overlay)
        mismatched = SimpleNamespace(STABLE_COPY_TABLES={"common": {"EFormDocs"}})
        with self.assertRaisesRegex(SystemExit, "fixture and STABLE_COPY_TABLES differ"):
            generator.with_stable_tables(generator.Schema(), stable, "on", mismatched)

    def test_pristine_gate_refuses_any_preexisting_stable_rows(self):
        self.addCleanup(o19map_schema.bind, o19map_schema.O19_PROFILE)
        reviewed = load_overrides().STABLE_COPY_TABLES
        for province in ("on", "bc"):
            o19map_schema.bind(province)
            for table in sorted(reviewed["common"] | reviewed.get(province, set())):
                with self.subTest(province=province, table=table):
                    self.assertEqual(o19import.pristine_violations({table: 0}), [])
                    self.assertTrue(o19import.pristine_violations({table: 1}))

    def test_document_import_leaves_the_unrecorded_received_date_unset(self):
        for province in o19map_schema.SUPPORTED_PROVINCES:
            with self.subTest(province=province):
                profile = profile_data(province)
                document = profile["TABLES"]["document"]
                self.assertIn("receivedDate", profile["CARLOS_COLUMNS"]["document"])
                self.assertNotIn("receivedDate", document["cols"])
                self.assertNotIn("receivedDate", document.get("value_exprs", {}))
                self.assertIn("observationdate", document["cols"])
                self.assertIn("contentdatetime", document["cols"])

    def test_import_does_not_assign_verified_eform_signers(self):
        for province in o19map_schema.SUPPORTED_PROVINCES:
            with self.subTest(province=province):
                profile = profile_data(province)
                entry = profile["TABLES"]["eform_data"]
                self.assertIn("stamp_signer", profile["CARLOS_COLUMNS"]["eform_data"])
                self.assertIn("stamp_signer", entry["held"])
                self.assertNotIn("stamp_signer", entry["cols"])
                self.assertNotIn("stamp_signer", entry.get("value_exprs", {}))

    def test_ontario_import_does_not_infer_which_lines_were_deleted_with_a_bill(self):
        profile = profile_data("on")
        items = profile["TABLES"]["billing_on_item"]
        marker = "status_before_bill_delete"
        self.assertIn(marker, profile["CARLOS_COLUMNS"]["billing_on_item"])
        self.assertIn(marker, items["held"])
        self.assertIn("status", items["cols"])
        self.assertNotIn(marker, items["cols"])
        self.assertNotIn(marker, items.get("value_exprs", {}))

    def test_target_column_inventory_matches_current_migrations_for_every_profile(self):
        # The pinned upstream checkout is unavailable in normal CI. The target side
        # is local, so a new common/province migration must never leave the packaged
        # importer's destination-column metadata silently stale.
        """Check all native columns independently, then the shipped copy inventory."""
        generator = load_generator()
        for province in generator.PROVINCES:
            with self.subTest(province=province):
                schema = generator.load_schema(generator.carlos_schema_files(province))
                physical = json.loads((generator.REPO_ROOT / "database/mysql/schema-contract" /
                                       (province + ".json")).read_text())
                physical_columns = {}
                for row in physical["schema"]["columns"]:
                    physical_columns.setdefault(row[0], set()).add(row[1])
                discrepancies = {}
                for table in set(schema.tables) | set(physical_columns):
                    parsed = set(schema.tables.get(table, {}))
                    actual = physical_columns.get(table, set())
                    if parsed != actual:
                        discrepancies[table] = {"missing": sorted(actual - parsed),
                                                "unexpected": sorted(parsed - actual)}
                self.assertFalse(discrepancies,
                                 "Native schema inventory differs: " + repr(discrepancies))
                profile = profile_data(province)
                copied_tables = sorted(table for table, entry in profile["TABLES"].items()
                                       if entry["class"] in ("copy", "merge"))
                self.assertTrue(copied_tables, "import target inventory must not be empty")
                self.assertTrue(set(copied_tables).issubset(schema.tables),
                                "every import destination table must exist in current migrations")
                expected = {table: list(schema.tables[table]) for table in copied_tables}
                self.assertEqual(
                    profile["CARLOS_COLUMNS"], expected,
                    "Shipped {0} target columns differ from current Flyway migrations; "
                    "regenerate the OSCAR19 manifests from the pinned source".format(province))


class TestGalaxyNativeFormProfiles(unittest.TestCase):
    """Galaxy added these optional tables after the pinned upstream schema."""

    COMMON = {"formRourke2017": 161, "form_boolean_value": 4}
    INVOICE = {"formInvoice": 21}
    ANTENATAL = {"formBCAR2020": 5, "formBCAR2020Data": 6, "formBCAR2020Text": 6}

    @classmethod
    def setUpClass(cls):
        cls.generator = load_generator()
        fixture = Path(__file__).resolve().parents[1] / "fixtures" / "galaxy-native-tables.sql"
        cls.galaxy = cls.generator.load_schema([fixture, fixture.with_name("legacy-invoice.sql")])

    def test_optional_galaxy_tables_copy_every_column_verbatim_on_supported_profiles(self):
        preflight = o19manifest.load("o19-preflight")
        self.assertGreaterEqual(o19manifest.load("o19map-schema", include_format=True)["format"], 9)
        sizes = {**self.COMMON, **self.ANTENATAL, **self.INVOICE}
        self.assertEqual({name: len(cols) for name, cols in self.galaxy.tables.items()}, sizes)
        self.assertIn("start_of_gestation", self.galaxy.tables["formRourke2017"])
        self.assertEqual(self.galaxy.pks["form_boolean_value"], ["form_name", "form_id", "field_name"])
        for province in ("on", "bc"):
            profile = profile_data(province)
            checks = {**preflight, **preflight["PROFILES"].get(province, {})}
            # The format-8 contract preserves raw zero dates as well as NULL.
            marked = {table for table, entry in profile["TABLES"].items() if "native_form" in entry}
            self.assertEqual(marked, set(sizes) | {"formRourke2009"}, province)
            for table in sizes:
                with self.subTest(province=province, table=table):
                    self.assertNotIn(table, o19map_schema.REQUIRED_TABLES)
                    self.assertNotIn(table, checks["REQUIRED_TABLES"])
                    # Preserve NULL Apgar scores and flags, including the distinction
                    # between an explicit false, a NULL value and an absent row.
                    self.assertNotIn(table, profile["PRIMITIVE_COLUMNS"])
                    self.assertEqual(checks["KNOWN_TABLES"].get(table), "copy")
                    entry = profile["TABLES"][table]
                    self.assertEqual(entry["class"], "copy")
                    self.assertEqual(entry["native_form"], "verbatim-v1")
                    self.assertCountEqual(entry["cols"], self.galaxy.tables[table])
                    self.assertEqual(entry["cols"], profile["CARLOS_COLUMNS"][table])
                    # No expressions, dropped columns, remapping or row exclusions.
                    self.assertLessEqual(set(entry), {"class", "cols", "native_form", "charset_scan"})

    def test_generator_refuses_partial_or_transformed_rourke_2009_history(self):
        table = "formRourke2009"
        for province in ("on", "bc"):
            columns = profile_data(province)["CARLOS_COLUMNS"][table]
            target = SimpleNamespace(tables={table: dict.fromkeys(columns)})
            for entry in ({"class": "copy", "cols": columns[:-1]},
                          {"class": "copy", "cols": columns, "dropped": {"local": {}}}):
                with self.subTest(province=province, partial=len(entry["cols"]) < len(columns)):
                    with self.assertRaisesRegex(SystemExit, "formRourke2009"):
                        self.generator.mark_rourke_2009_history({table: entry}, target, province)

    def test_matching_importer_accepts_absent_or_complete_families_but_rejects_partial_history(self):
        from carlos_ctl import o19forms
        for province in ("on", "bc"):
            tables = profile_data(province)["TABLES"]
            self.assertEqual(o19forms.manifest_problems(tables, [], province), [])
            self.assertEqual(o19forms.manifest_problems(tables, self.INVOICE, province), [])
            self.assertTrue(o19forms.manifest_problems({}, self.INVOICE, province))
            for family in (self.COMMON, self.ANTENATAL):
                self.assertEqual(o19forms.manifest_problems(tables, family, province), [])
                for missing in family:
                    with self.subTest(province=province, missing=missing):
                        partial = set(family) - {missing}
                        problems = o19forms.manifest_problems(tables, partial, province)
                        self.assertEqual(len(problems), 1)
                        self.assertIn(missing, problems[0])

    def test_physical_destination_keeps_galaxy_types_widths_and_nullability(self):
        contracts = self.generator.REPO_ROOT / "database/mysql/schema-contract"
        for province in ("on", "bc"):
            physical = json.loads((contracts / (province + ".json")).read_text(encoding="utf-8"))
            for table, columns in self.galaxy.tables.items():
                with self.subTest(province=province, table=table):
                    # Parse only the declarations in the Galaxy fixture. A new
                    # modifier such as UNSIGNED needs an explicit contract review.
                    source = {}
                    for name, ddl in columns.items():
                        declaration = re.fullmatch(
                            r"(date|timestamp|text|(?:tinyint|int|char|varchar)\(\d+\))"
                            r"( NOT NULL)?(?: DEFAULT (?:NULL|0|''|CURRENT_TIMESTAMP))?"
                            r"(?: AUTO_INCREMENT| ON UPDATE CURRENT_TIMESTAMP)?", ddl, re.I)
                        self.assertIsNotNone(declaration, f"{table}.{name}: {ddl}")
                        source[name] = (declaration[1].lower(), declaration[2] is None)
                    target = {row[1]: (row[2], row[3] == "YES")
                              for row in physical["schema"]["columns"] if row[0] == table}
                    self.assertEqual(source, target)

    def test_generator_rejects_an_overlapping_source_with_different_columns(self):
        source = self.generator.Schema()
        source.tables["formRourke2017"] = {"ID": "int(10)"}
        with self.assertRaisesRegex(SystemExit, "formRourke2017"):
            self.generator.add_native_form_tables(source, self.galaxy, "on")

    def test_generator_accepts_the_stable_declarations_and_rejects_any_other_difference(self):
        """The stable branch spells some defaults differently. Anything else is another table."""
        load = lambda: self.generator.load_schema([OVERRIDES.parent / "fixtures/stable-tables.sql"])
        native = self.generator.native_form_schema()
        for province in ("on", "bc"):
            source = load()
            self.generator.add_native_form_tables(source, native, province)
            for table in self.generator.NATIVE_FORM_TABLES:
                self.assertEqual(source.tables[table], native.tables[table])
        self.assertNotEqual(load().tables["formRourke2017"], native.tables["formRourke2017"])
        for change in ("type", "nullable", "key"):
            with self.subTest(change=change):
                source = load()
                columns = source.tables["form_boolean_value"]
                if change == "type":
                    columns["form_id"] = columns["form_id"].replace("int", "bigint")
                elif change == "nullable":
                    columns["value"] += " NOT NULL"
                else:
                    source.pks["form_boolean_value"] = ["form_id"]
                with self.assertRaisesRegex(SystemExit, "form_boolean_value"):
                    self.generator.add_native_form_tables(source, native, "on")

    def test_generator_rejects_missing_destination_columns_instead_of_copying_a_subset(self):
        for province, table, key in (("on", "form_boolean_value", "value"),
                                     ("bc", "formBCAR2020Text", "val"),
                                     ("on", "formInvoice", "amountBilled")):
            with self.subTest(province=province, table=table):
                target = self.generator.Schema()
                target.tables = {name: cols.copy() for name, cols in self.galaxy.tables.items()}
                del target.tables[table][key]
                with self.assertRaisesRegex(SystemExit, table):
                    self.generator.add_native_form_tables(self.generator.Schema(), target, province)


class TestSchemaManifest(unittest.TestCase):

    """The shipped schema manifest, checked as data.

    Every table classified exactly once into a known class, every
    column mapping resolvable on both sides, and every curated overlay
    entry still describing the diff it was written for. A manifest that
    fails here would misroute a clinic's rows with no runtime error.

    Run once per SHIPPED PROFILE (see the subclasses at the end of the
    module). One package carries a profile per province and binds the
    host's at run time, so a check that only ever read the default
    profile would leave every other province's rulings unexamined --
    present in the package, ungated by anything but the province gate,
    and wrong the day the gate lifts. The province-specific content
    lives in TestTheOntarioProfile below; everything here is an
    invariant every profile owes."""

    #: None means the module-level (default) profile
    PROVINCE = None

    @classmethod
    def setUpClass(cls):
        data = profile_data(cls.PROVINCE)
        cls.province = data["O19_PROFILE"]
        cls.tables = data["TABLES"]
        cls.carlos_columns = data["CARLOS_COLUMNS"]
        cls.seed_row_counts = data["SEED_ROW_COUNTS"]
        cls.schema_map_version = data["SCHEMA_MAP_VERSION"]
        cls.stock_role_names = data["STOCK_ROLE_NAMES"]
        cls.primitive_columns = data["PRIMITIVE_COLUMNS"]

    def test_oauth_access_tokens_remain_live_with_their_original_credentials(self):
        entry = self.tables["ServiceAccessToken"]
        self.assertEqual(entry["class"], "copy")
        for name in ("id", "clientId", "tokenId", "tokenSecret", "issued", "lifetime", "providerNo", "scopes"):
            self.assertIn(name, entry["cols"])
        self.assertNotIn("value_exprs", entry)
        self.assertNotIn("charset_scan", entry)
        self.assertIn("ServiceAccessToken", o19map_schema.CREDENTIAL_TABLES)
        self.assertIn("lifetime", self.tables["ServiceClient"]["cols"])
        for name in ("SecurityToken", "ServiceRequestToken"):
            self.assertEqual(self.tables[name]["class"], "archive")

    def test_import_reconciles_clinic_settings_after_replacing_seed_facilities(self):
        # Flyway has already populated SystemPreferences from the installation seed.
        # The pinned importer needs every source field to recompute the four values.
        self.assertTrue(o19map_schema.clinic_settings_supported())
        facility = self.tables["Facility"]
        self.assertEqual(facility["class"], "copy")
        self.assertTrue(facility["replace_seed"])
        for name in ("disabled", "enableDigitalSignatures", "enableGroupNotes",
                     "enableEncounterTime", "rxInteractionWarningLevel"):
            self.assertIn(name, facility["cols"])
        self.assertNotIn("SystemPreferences", self.tables)

    def test_every_table_classified_once_with_valid_class(self):
        for table, entry in self.tables.items():
            self.assertIn(entry["class"], VALID_CLASSES,
                          "unshippable class for {}: {!r}"
                          .format(table, entry["class"]))

    def test_no_unknown_class_ships(self):
        unknown = [t for t, e in self.tables.items()
                   if e["class"] == "unknown"]
        self.assertEqual(unknown, [],
                         "unclassified O19 tables — curate them in "
                         "scripts/migration/o19/overrides_schema.py")

    def test_copy_and_merge_columns_exist_in_carlos_schema(self):
        for table, entry in self.tables.items():
            if entry["class"] not in ("copy", "merge"):
                continue
            carlos_cols = self.carlos_columns.get(table)
            self.assertIsNotNone(
                carlos_cols, "no CARLOS_COLUMNS for {}".format(table))
            for col in entry["cols"]:
                self.assertIn(col, carlos_cols,
                              "{}.{} not a CARLOS column".format(table, col))

    def test_copy_tables_have_columns(self):
        for table, entry in self.tables.items():
            if entry["class"] in ("copy", "merge"):
                self.assertTrue(entry["cols"],
                                "{} has an empty column map".format(table))

    def test_merge_tables_have_valid_merge_keys(self):
        for table, entry in self.tables.items():
            if entry["class"] != "merge":
                continue
            keys = entry.get("merge_keys")
            self.assertTrue(keys, "{} merge entry lacks merge_keys"
                            .format(table))
            for k in keys:
                self.assertIn(k, self.carlos_columns[table],
                              "merge key {}.{} not a CARLOS column"
                              .format(table, k))

    def test_chunk_by_is_a_copied_column(self):
        for table, entry in self.tables.items():
            chunk = entry.get("chunk_by")
            if chunk is not None:
                self.assertIn(chunk, entry["cols"],
                              "chunk column {}.{} is not copied"
                              .format(table, chunk))

    def test_charset_scan_columns_are_copied(self):
        for table, entry in self.tables.items():
            for col in entry.get("charset_scan", ()):
                self.assertIn(col, entry["cols"],
                              "charset_scan column {}.{} is not copied"
                              .format(table, col))

    def test_archive_patient_tables_carry_accept_class(self):
        for table, entry in self.tables.items():
            if entry.get("patient_data"):
                self.assertEqual(entry["class"], "archive", table)
                self.assertEqual(entry.get("accept_class"), "archived-forms",
                                 "{} patient-data archive needs the "
                                 "archived-forms accept class".format(table))

    def test_renames_map_onto_copied_columns(self):
        for table, entry in self.tables.items():
            for target in entry.get("renames", {}):
                self.assertIn(target, entry["cols"],
                              "rename target {}.{} is not copied"
                              .format(table, target))

    def test_dropped_columns_do_not_overlap_copied_sources(self):
        for table, entry in self.tables.items():
            if entry["class"] not in ("copy", "merge"):
                continue
            sources = {entry.get("renames", {}).get(c, c)
                       for c in entry["cols"] if c not in entry.get("value_exprs", {})}
            for col in entry.get("dropped", {}):
                self.assertNotIn(col, sources,
                                 "{}.{} is both copied and dropped"
                                 .format(table, col))

    def test_dropped_columns_have_nondefault_predicates(self):
        for table, entry in self.tables.items():
            for col, d in entry.get("dropped", {}).items():
                self.assertTrue(d.get("nondefault"),
                                "{}.{} lacks a nondefault predicate"
                                .format(table, col))

    def test_seed_deletes_target_copy_tables(self):
        copyish = {t for t, e in self.tables.items()
                   if e["class"] in ("copy", "merge")}
        for table, _where in o19map_schema.CARLOSDOC_SEED_DELETES:
            self.assertIn(table, copyish,
                          "seed delete targets non-copied table {}"
                          .format(table))

    def test_every_seeded_copy_table_reconciles_its_seeds(self):
        # a Flyway-seeded copy-class table WITHOUT seed handling collides
        # on PK the moment the clinic's rows arrive (found live in the M7
        # rehearsal on clinic_location) — every one must either replace
        # its seeds or be covered by the carlosdoc seed-delete script.
        deleted = {t for t, _ in o19map_schema.CARLOSDOC_SEED_DELETES}
        # collected, not asserted one at a time: the BC pass found four
        # of these and a fail-on-first test reported them one commit at
        # a time
        unreconciled = sorted(
            "{0} ({1} rows)".format(table, n)
            for table, n in self.seed_row_counts.items()
            for entry in [self.tables[table]]
            if entry["class"] == "copy" and n
            and not (entry.get("replace_seed") or table in deleted))
        self.assertEqual(
            unreconciled, [],
            "Flyway-seeded copy tables with neither replace_seed nor a "
            "seed delete in the {0!r} profile — their PKs will collide"
            .format(self.province))

    def test_seed_row_counts_cover_only_copy_and_merge_tables(self):
        copyish = {t for t, e in self.tables.items()
                   if e["class"] in ("copy", "merge")}
        for table in self.seed_row_counts:
            self.assertIn(table, copyish, table)

    def test_privilege_tables_are_merged_on_their_primary_key(self):
        # the role matrix: CARLOS grants win on collision, clinic-custom
        # roles / provider overrides / patient lockouts append (plan §4.5)
        priv = self.tables["secObjPrivilege"]
        self.assertEqual(priv["class"], "merge")
        self.assertEqual(priv["merge_keys"], ["roleUserGroup", "objectName"])
        self.assertNotIn("surrogate_pk", priv)
        self.assertIn("merge_exclude", priv)  # the dead-object list
        obj = self.tables["secObjectName"]
        self.assertEqual(obj["class"], "merge")
        self.assertEqual(obj["merge_keys"], ["objectName"])
        # secPrivilege is the token vocabulary and stays CARLOS-owned
        self.assertEqual(self.tables["secPrivilege"]["class"],
                         "reference")

    def test_property_and_gender_lists_merge_with_carlos_defaults(self):
        prop = self.tables["property"]
        self.assertEqual(prop["class"], "merge")
        self.assertEqual(prop["merge_keys"], ["name", "provider_no"])
        self.assertEqual(prop["surrogate_pk"], "id")
        self.assertIn("NULLIF", prop["value_exprs"]["provider_no"])
        gender = self.tables["lst_gender"]
        self.assertEqual(gender["class"], "merge")
        self.assertEqual(gender["merge_keys"], ["code"])

    def test_insert_ignore_seeded_lookups_keep_their_floors(self):
        # V1.0.5 seeds these copy-class tables with INSERT IGNORE only; a
        # floor of 0 made P0 refuse every Flyway-built host (review round)
        expected = {"bed_type": 1, "lst_sector": 4, "lst_organization": 3,
                    "lst_discharge_reason": 3, "lst_admission_status": 2,
                    "lst_program_type": 3}
        for table, floor in expected.items():
            self.assertEqual(self.seed_row_counts.get(table), floor,
                             table)
            self.assertEqual(self.tables[table]["class"], "copy")

    def test_appended_row_keys_are_raw_copied_columns(self):
        # row parity joins the appended-row keys raw; a charset repair or
        # value_expr on a key column would break the twin join silently
        for table, keys in o19etl.APPENDED_ROW_KEYS.items():
            entry = self.tables[table]
            self.assertEqual(entry["class"], "copy", table)
            for k in keys:
                self.assertIn(k, entry["cols"], table)
                self.assertNotIn(k, entry.get("value_exprs", {}), table)
                self.assertNotIn(k, entry.get("charset_scan", []), table)

    def test_merge_exclusions_name_dead_objects_only(self):
        # every excluded object is one no CARLOS code checks and no CARLOS
        # seed grants (the `_pmm%` pattern of the first cut caught live
        # objects); the list is explicit, never a wildcard
        exclude = self.tables["secObjPrivilege"]["merge_exclude"]
        self.assertNotRegex(exclude, r"(?i)\b(?:LIKE|REGEXP|RLIKE)\b")
        self.assertNotIn("%", exclude)
        # exactly the dead objects, nothing broader
        import re
        names = sorted(re.findall(r"'([^']*)'", exclude))
        self.assertEqual(names, sorted([
            "_admin.traceability", "_newCasemgmt.clearTempNotes",
            "_caisi.documentationWarning", "_caisi.documentationWarning ",
            "_pmm.editProgram.schedules", "_pmm.functionalCentre"]))
        self.assertIn("'_admin.traceability'", exclude)
        self.assertNotIn("'_admin.pmm'", exclude)  # seeded by CARLOS

    def test_prevention_map_case_collisions_are_the_known_ones(self):
        # 'dTap' -> 'Tdap' collides case-insensitively with the valid
        # pediatric code 'DTaP'; the importer and preflight compare BINARY,
        # so the collision is harmless — pin it so a new one is noticed
        known = {k.casefold(): k for k in o19map_schema.KNOWN_PREVENTION_TYPES}
        case_only = sorted(k for k in o19map_schema.PREVENTION_TYPE_MAP
                           if k.casefold() in known and known[k.casefold()]
                           != k)
        self.assertEqual(case_only, ["dTap"])
        for ambiguous in ("Pneumococcus", "Pneu", "dTaP", "Pneu-C-7"):
            self.assertNotIn(ambiguous, o19map_schema.PREVENTION_TYPE_MAP)
        self.assertEqual(o19map_schema.PREVENTION_TYPE_MAP["Flu"], "Inf")

    def test_startup_created_rows_name_copy_tables(self):
        # the seed script deletes them before the id-intact copy; a merge
        # table could not be cleared that way
        tables = [t for t, _ in o19map_schema.STARTUP_CREATED_ROWS]
        self.assertEqual(tables, ["site", "providersite",
                                  "program_provider", "program"])
        for table, where in o19map_schema.STARTUP_CREATED_ROWS:
            self.assertEqual(self.tables[table]["class"], "copy",
                             table)
            self.assertTrue(where.strip(), table)

    def test_role_and_prevention_constants_are_populated(self):
        self.assertIn("doctor", self.stock_role_names)
        self.assertIn("admin", self.stock_role_names)
        self.assertIn("HRMAdmin", self.stock_role_names)
        self.assertEqual(self.stock_role_names,
                         sorted(set(self.stock_role_names)))
        self.assertEqual(o19map_schema.PREVENTION_TYPE_MAP["Flu"], "Inf")
        for canonical in set(o19map_schema.PREVENTION_TYPE_MAP.values()):
            self.assertIn(canonical, o19map_schema.KNOWN_PREVENTION_TYPES,
                          "map targets a code PreventionItems.xml lacks")
        # the operator docs quote this value
        self.assertEqual(o19map_schema.ROLE_TEMPLATE_MIN_JACCARD, 0.3)

    def test_value_expr_targets_are_copied_columns(self):
        # a synthesized column that is not in `cols` is silently never
        # written (found in M8 on pharmacyInfo.uid)
        for table, entry in self.tables.items():
            for col in entry.get("value_exprs", {}):
                self.assertIn(col, entry["cols"],
                              "{0}.{1} has a value_exprs entry but is not "
                              "copied".format(table, col))

    def test_core_clinical_tables_are_copied(self):
        # The heart of a clinic record must never silently fall out of the
        # manifest through a parser or curation regression. These live in
        # the province-neutral schema, so every profile owes them; the
        # provincial billing stacks are checked per profile below.
        for table in ("demographic", "provider", "security", "appointment",
                      "casemgmt_note", "casemgmt_issue", "document", "drugs",
                      "allergies", "preventions", "measurements", "tickler",
                      "eform", "eform_data", "hl7TextMessage", "hl7TextInfo",
                      "consultationRequests", "dxresearch", "demographicExt"):
            self.assertIn(table, self.tables, table)
            self.assertEqual(self.tables[table]["class"], "copy",
                             "{} must be a straight copy".format(table))

    def test_big_tables_are_chunked(self):
        for table in ("hl7TextMessage", "document", "casemgmt_note",
                      "eform_data", "measurements"):
            self.assertTrue(self.tables[table].get("chunk_by"),
                            "{} must chunk".format(table))

    def test_manifest_identifiers_are_plain_word_characters(self):
        # the manifest's own names are interpolated as constants; this
        # pins that none of them would ever need quoting beyond backticks
        from carlos_ctl import o19etl
        for table, entry in self.tables.items():
            self.assertTrue(o19etl.IDENTIFIER_RE.match(table), table)
            names = list(entry.get("cols", [])) + list(
                entry.get("dropped", {})) + list(
                entry.get("renames", {}).values()) + list(
                entry.get("merge_keys", []))
            for name in names:
                self.assertTrue(o19etl.IDENTIFIER_RE.match(name),
                                "{0}.{1}".format(table, name))

    def test_version_token_is_not_calver_shaped(self):
        # Release 2026.08+ trains use CalVer; the manifest token must never
        # be mistakable for a CARLOS release version.
        v = self.schema_map_version
        p = o19map_props.PROPS_MAP_VERSION
        self.assertRegex(v, r"^o19map-\d+\+[0-9a-f]{8}$", v)
        self.assertRegex(p, r"^o19map-\d+\+[0-9a-f]{8}$", p)
        # same hand-maintained base; the suffix is derived from each
        # module's own content, so a classification change the author
        # forgot to bump still invalidates a --resume across it
        self.assertEqual(v.split("+")[0], p.split("+")[0])

    def test_the_version_suffix_tracks_the_classification(self):
        """Each token must describe its own emitted rules."""
        import hashlib
        digest = hashlib.sha256(
            repr([("__province__", self.province),
                  ("__primitive_columns__", sorted(self.primitive_columns.items()))]
                 + sorted(self.tables.items()))
            .encode("utf-8")).hexdigest()[:8]
        self.assertEqual(
            self.schema_map_version.split("+", 1)[1], digest,
            "regenerate the manifests: the shipped token does not "
            "describe the shipped TABLES, PRIMITIVE_COLUMNS and province")
        # PREFIX_RULES are pairs in the overlay and JSON arrays on disk.
        rules = (sorted(o19map_props.KEYS.items()),
                 [tuple(pair) for pair in o19map_props.PREFIX_RULES])
        self.assertEqual(
            o19map_props.PROPS_MAP_VERSION.split("+", 1)[1],
            hashlib.sha256(repr(rules).encode("utf-8")).hexdigest()[:8],
            "regenerate the properties token from KEYS and PREFIX_RULES")


class TestDroppedPrefixesTrackTheFileRules(unittest.TestCase):
    """The same prefix list prunes the clinic's `property` TABLE and
    reports dropped keys from oscar.properties. Maintained separately it
    drifts into a contradiction: keys dropped from the file while the
    matching rows survive in the table."""

    def test_every_dropped_flag_prefix_is_embedded(self):
        # Import mode and standalone export both overlay the CLI's fallback data
        # with the CARLOS package's manifest. Check the same data as the named keys below.
        installed = o19manifest.load("o19-preflight")
        derived = sorted(
            p for p, spec in o19map_props.PREFIX_RULES
            if spec.get("d") == "dropped-flag")
        self.assertEqual(sorted(installed["DROPPED_PROP_PREFIXES"]),
                         derived)

    def test_every_dropped_flag_key_is_embedded(self):
        # a key classified by NAME rather than by prefix has the same
        # problem one level down: dropped from oscar.properties while
        # its `property` table row survives and CARLOS reads it back
        # Import mode loads the installed CARLOS manifest over the CLI's embedded fallback.
        installed = o19manifest.load("o19-preflight")
        derived = sorted(k for k, spec in o19map_props.KEYS.items()
                         if spec.get("d") == "dropped-flag")
        self.assertEqual(sorted(installed["DROPPED_PROP_KEYS"]), derived)
        self.assertIn("NEW_BC_TELEPLAN", derived)
        self.assertTrue(derived)


class TestPreflightDriftLock(unittest.TestCase):
    """Installed preflight rulings must agree with the installed schema.

    The CLI and CARLOS packages version independently. Import mode loads
    CARLOS's manifest over the CLI release's embedded fallback; standalone
    export embeds that same installed manifest. Test those public paths
    without rebinding the preflight module other tests import.
    """

    def _load_preflight(self, path=None):
        from carlos_ctl import o19_preflight
        spec = importlib.util.spec_from_file_location(
            "preflight_manifest_contract", path or o19_preflight.__file__)
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)
        return module

    def _assert_schema_rulings(self, pf, schema):
        self.assertEqual(pf.SCHEMA_MAP_VERSION,
                         schema["SCHEMA_MAP_VERSION"])
        self.assertEqual(sorted(pf.CREDENTIAL_TABLES),
                         sorted(schema["CREDENTIAL_TABLES"]))
        self.assertEqual(
            pf.PATIENT_DATA_TABLES,
            sorted(t for t, e in schema["TABLES"].items()
                   if e.get("patient_data")))
        self.assertEqual(pf.KNOWN_TABLES,
                         {t: e["class"]
                          for t, e in schema["TABLES"].items()})
        b3 = {}
        for t, e in schema["TABLES"].items():
            for col, d in e.get("dropped", {}).items():
                if d.get("b3"):
                    b3.setdefault(t, {})[col] = \
                        d["nondefault"].replace("s.`", "`")
        self.assertEqual(pf.B3_FLAGGED_COLUMNS, b3)
        self.assertEqual(
            pf.CHARSET_SCAN,
            {t: e["charset_scan"] for t, e in schema["TABLES"].items()
             if e.get("charset_scan")})
        self.assertEqual(pf.STOCK_ROLE_NAMES, schema["STOCK_ROLE_NAMES"])
        generator = load_generator()
        historical = generator.parse_prevention_type_map(generator.read_sql(generator.PREVENTION_TYPE_SCRIPT))
        self.assertEqual(pf.LEGACY_PREVENTION_TYPES, sorted(historical))
        self.assertEqual(schema["PREVENTION_TYPE_MAP"], {old: new for old, new in historical.items()
                         if generator.EQUIVALENT_PREVENTION_CODES.get(old) == new})

    def _assert_all_profiles(self, pf, schema):
        self.assertEqual(sorted(pf.DROPPED_PROP_KEYS), sorted(
            key for key, rule in o19map_props.KEYS.items() if rule.get("d") == "dropped-flag"))
        default = schema["O19_PROFILE"]
        # Returning to the default must restore installed ON data after BC,
        # rather than the older snapshot embedded in the CLI release.
        for province in [default] + sorted(schema["PROFILES"]) + [default]:
            with self.subTest(province=province):
                expected = dict(schema)
                expected.update(schema["PROFILES"].get(province, {}))
                self.assertEqual(pf.bind(province), province)
                self._assert_schema_rulings(pf, expected)

    def test_installed_data_matches_schema_manifest_for_every_profile(self):
        pf = self._load_preflight()
        installed = o19manifest.load("o19-preflight")
        self.assertEqual(pf.load_manifest(installed),
                         installed["SCHEMA_MAP_VERSION"])
        self._assert_all_profiles(pf, o19manifest.load("o19map-schema"))

    def test_installed_manifest_replaces_stale_rulings_and_profile_defaults(self):
        pf = self._load_preflight()
        installed = o19manifest.load("o19-preflight")
        stale = json.loads(json.dumps(installed))
        for profile in [stale] + list(stale["PROFILES"].values()):
            profile["SCHEMA_MAP_VERSION"] = "o19map-3+older-rules"
            profile["KNOWN_TABLES"] = {"retired_only_table": "copy"}
        pf.load_manifest(stale)
        self.assertEqual(pf.KNOWN_TABLES, {"retired_only_table": "copy"})

        pf.load_manifest(installed)
        self._assert_all_profiles(pf, o19manifest.load("o19map-schema"))

    def test_standalone_export_embeds_installed_rulings_for_every_profile(self):
        with tempfile.TemporaryDirectory() as directory:
            path = str(Path(directory) / "o19_preflight.py")
            version = o19manifest.write_standalone_preflight(path)
            schema = o19manifest.load("o19map-schema")
            self.assertEqual(version, schema["SCHEMA_MAP_VERSION"])
            self._assert_all_profiles(self._load_preflight(path), schema)

    def test_populated_stable_tables_leave_the_unknown_archive_path_only_where_live(self):
        pf = self._load_preflight()
        pf.load_manifest(o19manifest.load("o19-preflight"))
        # Source servers can fold every table name to lower case.
        names = ["eformdocs", "consultationrequestsarchive", "formrourke2017",
                 "formbcar2020", "formonar2017", "systempreferences", "vendor_table"]
        for province in ("on", "bc"):
            with self.subTest(province=province):
                pf.bind(province)
                findings = []
                _, tables, *_ = pf.live_table_inventory(lambda sql: [(n,) for n in names], findings, "src")
                pf.check_unknown_tables(SimpleNamespace(tables=tables, count=lambda name: 1, findings=findings))
                self.assertEqual([f["id"] for f in findings], ["B2-unknown-tables"])
                # Either province has a live BC-AR 2020 destination since format 8.
                expected = {"formonar2017": 1, "systempreferences": 1, "vendor_table": 1}
                self.assertEqual(findings[0]["data"], expected)

    def test_previous_program_and_token_policies_cannot_resume_an_import(self):
        """Reject older program, credential, nullable billing, stable table and native form mappings."""
        from carlos_ctl import o19import
        schema = o19manifest.load("o19map-schema")
        for profile in [schema] + list(schema["PROFILES"].values()):
            current = profile["SCHEMA_MAP_VERSION"]
            with self.subTest(province=profile["O19_PROFILE"]):
                self.assertEqual(current.split("+", 1)[0], "o19map-14")
                prior_versions = [base + "+" + current.split("+", 1)[1] for base in
                                  ("o19map-3", "o19map-4", "o19map-5", "o19map-6", "o19map-7",
                                   "o19map-8", "o19map-9", "o19map-10", "o19map-11", "o19map-12", "o19map-13")]
                # Released beta 8 used the same base and coerced billing.appointment_no to zero.
                prior_versions.append({"on": "o19map-8+37a29865", "bc": "o19map-8+bfb0898a"}[
                    profile["O19_PROFILE"]])
                # o19map-8 as last shipped: it replaced clinic appointment statuses,
                # lab mappings and diagnosis codes with CARLOS's (issue #6479)
                prior_versions.append({"on": "o19map-8+96f81676", "bc": "o19map-8+8d3f9b03"}[
                    profile["O19_PROFILE"]])
                # These mappings left Galaxy form tables outside live copies.
                prior_versions.append({"on": "o19map-9+1b59f082", "bc": "o19map-9+a5399fc5"}[
                    profile["O19_PROFILE"]])
                prior_versions.append({"on": "o19map-10+e353d126", "bc": "o19map-10+2c2c1e91"}[
                    profile["O19_PROFILE"]])
                prior_versions.append({"on": "o19map-11+a5155435", "bc": "o19map-11+f1d1a2f0"}[
                    profile["O19_PROFILE"]])
                # Last CARLOS release-branch mapping before the Invoice and ON BC-AR rules.
                prior_versions.append({"on": "o19map-11+80935397", "bc": "o19map-11+ee974299"}[
                    profile["O19_PROFILE"]])
                # The stable tables went live here, but the Rourke 2017 answers were archived
                # and the Invoice, and Ontario's BC-AR, had no verified copy.
                prior_versions.append({"on": "o19map-11+88fa160d", "bc": "o19map-11+f5e13e31"}[
                    profile["O19_PROFILE"]])
                # Native form copies without the stable tables and the adaptive columns.
                prior_versions.append({"on": "o19map-12+9b55a721", "bc": "o19map-12+e0c38e8f"}[
                    profile["O19_PROFILE"]])
                # Previous copies replaced NULL flags in Ontario and omitted BC columns.
                prior_versions.append({"on": "o19map-13+11e82b0d", "bc": "o19map-13+d7da9e71"}[
                    profile["O19_PROFILE"]])
                # Before merging #7555, the native form map lacked HRMDocument.independent.
                prior_versions.append({"on": "o19map-14+6931ec59", "bc": "o19map-14+cade3be4"}[
                    profile["O19_PROFILE"]])
                # The review branch had that column but lacked the native form mappings.
                prior_versions.append({"on": "o19map-11+9886470c", "bc": "o19map-11+af451c3b"}[
                    profile["O19_PROFILE"]])
                # The previous Ontario map omitted the billing item deletion marker.
                if profile["O19_PROFILE"] == "on":
                    prior_versions.append("o19map-14+03e94ac3")
                # The preceding maps had no authenticated eForm stamp signer.
                prior_versions.append({"on": "o19map-14+dec31481", "bc": "o19map-14+9d0df547"}[
                    profile["O19_PROFILE"]])
                # Older copies treated HRM and fax identifiers as text.
                prior_versions.append({"on": "o19map-14+aee1f7f3", "bc": "o19map-14+84a82f11"}[
                    profile["O19_PROFILE"]])
                for previous in prior_versions:
                    state = {"inputs": {"schema_map_version": previous},
                             "phases": {"etl": {"status": "done"}}}
                    refusal = o19import.manifest_change_refusal(state, current)
                    self.assertIn(previous, refusal)
                    self.assertIn(current, refusal)
                    self.assertIn("reinstall the carlos-emr package version", refusal)
                    self.assertIn(previous, o19import.cleanup_manifest_refusal(state, current))
                    state["inputs"]["schema_map_version"] = current
                    self.assertIsNone(o19import.manifest_change_refusal(state, current))
                    self.assertIsNone(o19import.cleanup_manifest_refusal(state, current))

                    with tempfile.TemporaryDirectory() as directory:
                        progress = {"tables": {"program": {"done": True}},
                                    "dump_sha256": "same-fixture-dump",
                                    "schema_map_version": previous}
                        o19etl.save_progress(directory, progress)
                        ledger = Path(o19etl.progress_path(directory))
                        before = ledger.read_bytes()
                        self.assertEqual(o19etl.load_progress(
                            directory, "same-fixture-dump", previous), progress)
                        error = io.StringIO()
                        with contextlib.redirect_stderr(error), \
                                self.assertRaises(SystemExit) as caught:
                            o19etl.load_progress(directory, "same-fixture-dump", current)
                        self.assertEqual(caught.exception.code, 1)
                        self.assertIn(previous, error.getvalue())
                        self.assertIn(current, error.getvalue())
                        self.assertIn("restore the pre-import snapshot", error.getvalue())
                        self.assertEqual(ledger.read_bytes(), before)

                        progress["schema_map_version"] = current
                        o19etl.save_progress(directory, progress)
                        self.assertEqual(o19etl.load_progress(
                            directory, "same-fixture-dump", current), progress)


class TestPropsManifest(unittest.TestCase):

    """The shipped properties manifest, checked as data."""

    def test_clinical_switches_survive_file_and_table_migration_without_copying_pgp_commands(self):
        deployed = ("PGP_BIN", "PGP_CMD", "PGP_ENV")
        carried = ("consultation_indivica_attachment_enabled", "health_tracker",
                   "eform_generator_indivica_print_enabled", "eform_generator_indivica_fax_enabled",
                   "eform_generator_indivica_signature_enabled")
        installed = o19manifest.load("o19-preflight")
        for key in deployed:
            self.assertEqual(o19props.disposition(key)["d"], "deploy-owned")
        self.assertEqual(o19props.disposition("PGP_KEY")["d"], "carry-secret")
        for key in carried:
            self.assertEqual(o19props.disposition(key)["d"], "carry")
            self.assertNotIn(key, installed["DROPPED_PROP_KEYS"])
            self.assertFalse(key.startswith(tuple(installed["DROPPED_PROP_PREFIXES"])), key)
        self.assertEqual(o19props.disposition("eform_generator_indivica_unknown")["d"], "unknown")
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            source = root / "oscar.properties"
            target = root / "carlos.properties"
            target.write_text("billregion=ON\n")
            switches = {key: "true" if o19map_props.O19_DEFAULTS.get(key) != "true" else "false" for key in carried}
            source.write_text("".join(k + "=" + v + "\n" for k, v in switches.items())
                              + "".join(k + "=synthetic\n" for k in deployed))
            ctx = {"properties": str(source), "deploy_properties": str(target),
                   "state_dir": tmp, "state": {}, "province": "on", "dry_run": False}
            with contextlib.redirect_stdout(io.StringIO()):
                o19props.run_props(ctx)
            output = dict(o19props.load_clinic_properties(str(root / "o19-derived-carlos.properties")))
            self.assertEqual({k: output.get(k) for k in carried}, switches)
            self.assertFalse(set(deployed).intersection(output))

    def test_explicit_clinical_switches_reach_review_even_at_the_stock_off_value(self):
        keys = ("health_tracker", "eform_generator_indivica_print_enabled",
                "eform_generator_indivica_fax_enabled", "eform_generator_indivica_signature_enabled")
        for value in ("false", "true"):
            entries = [(key, value) for key in keys]
            translated = o19props.translate_all(entries, documents_root="/tmp/example")
            self.assertEqual(dict(translated["fragment"]), dict(entries))
            self.assertEqual({k: d for k, d, _ in translated["rows"]},
                             {key: "carry" for key in keys})
        self.assertEqual(o19props.translate_all([], documents_root="/tmp/example")["fragment"], [])

    def test_key_dispositions_are_valid(self):
        for key, spec in o19map_props.KEYS.items():
            self.assertIn(spec["d"], VALID_DISPOSITIONS, key)

    def test_prefix_dispositions_are_valid(self):
        for prefix, spec in o19map_props.PREFIX_RULES:
            self.assertIn(spec["d"], VALID_DISPOSITIONS, prefix)

    def test_explicit_multisites_survives_dry_run_and_import_without_changing_live_properties(self):
        cases = (("multisites=on", "on"), ("multisites=YeS", "YeS"), ("multisites=true", "true"),
                 ("multisites=on\nmultisites=off", "off"), ("# multisites=on", None), ("", None))
        for province in ("on", "bc"):
            for source_setting, expected in cases:
                with self.subTest(province=province, source_setting=source_setting), tempfile.TemporaryDirectory() as tmp:
                    root = Path(tmp)
                    source = root / "oscar.properties"
                    source.write_text("multioffice.formalize.provider.id=true\n" + source_setting + "\n")
                    target = root / "carlos.properties"
                    target_config = "billregion=" + province.upper() + "\nmultisites=off\n"
                    target.write_text(target_config)
                    fragment = root / "o19-derived-carlos.properties"
                    fragment.write_text("# previously reviewed\n")
                    ctx = {"properties": str(source), "deploy_properties": str(target),
                           "state_dir": tmp, "state": {}, "province": province}

                    for dry_run in (True, False):
                        ctx["dry_run"] = dry_run
                        with contextlib.redirect_stdout(io.StringIO()):
                            o19props.run_props(ctx)
                        output = root / (fragment.name + ".dry-run") if dry_run else fragment
                        translated = dict(o19props.load_clinic_properties(str(output)))
                        self.assertEqual(translated.get("multisites"), expected)
                        self.assertEqual(translated["multioffice.formalize.provider.id"], "true")
                        if dry_run:
                            self.assertEqual(fragment.read_text(), "# previously reviewed\n")
                        self.assertEqual(target.read_text(), target_config)
                    self.assertEqual(ctx["state"]["phases"]["props"]["unknown"], 0)

    def test_translate_keys_name_a_translator(self):
        for key, spec in o19map_props.KEYS.items():
            if spec["d"] == "translate":
                self.assertIn(spec.get("t"), ("docpath", "drugref"), key)

    def test_retired_clinic_label_is_reported_while_standard_label_printing_is_preserved(self):
        entries = [("showSexualHealthLabel", "true"), ("new_label_print", "true")]
        translated = o19props.translate_all(entries, documents_root="/tmp/example")
        self.assertEqual({k: d for k, d, _ in translated["rows"]},
                         {"showSexualHealthLabel": "dropped-flag", "new_label_print": "carry"})
        self.assertEqual(list(translated["fragment"]), [("new_label_print", "true")])

    def test_tickler_email_settings_are_reported_instead_of_carried(self):
        """CARLOS has no tickler e-mail. A clinic that used it in OSCAR 19 must
        read so in the import report, and its other tickler settings still come over."""
        dropped = ("tickler_email_enabled", "tickler_email_from_address", "tickler_email_subject",
                   "tickler_email_provider_enabled", "tickler_email_provider_from_address",
                   "tickler_email_provider_subject")
        carried = ("tickler_warn_period", "tickler_default_assigned_provider", "tickler.default_sort_order")
        # each value differs from the OSCAR 19 default, so that no baseline comparison hides the key
        entries = [(key, "FAKE-setting") for key in dropped + carried]
        translated = o19props.translate_all(entries, documents_root="/tmp/example")
        self.assertEqual({k: d for k, d, _ in translated["rows"]},
                         {**dict.fromkeys(dropped, "dropped-flag"), **dict.fromkeys(carried, "carry")})
        self.assertEqual(sorted(k for k, _ in translated["fragment"]), sorted(carried))

    def test_ldap_prefix_escalates(self):
        rules = dict(o19map_props.PREFIX_RULES)
        self.assertEqual(rules["ldap."]["advisory"], "ldap")

    def test_db_credentials_are_deploy_owned(self):
        for key in ("db_uri", "db_username", "db_password"):
            self.assertEqual(o19map_props.KEYS[key]["d"], "deploy-owned", key)

    def test_defaults_baseline_is_populated(self):
        self.assertGreater(len(o19map_props.O19_DEFAULTS), 300)
        self.assertIn("billregion", o19map_props.O19_DEFAULTS)

    #: Keys config.py writes where the deployment's value is only a
    #: DEFAULT and the clinic's own TRANSLATED value legitimately wins.
    #: Every entry is a `translate` key -- that is the invariant, not
    #: "document path", and the two are not the same set:
    #:
    #:   * the directories go through `translate_docpath`, which keeps
    #:     the clinic's own subdirectory names under the CARLOS document
    #:     root. That is where the documents phase actually restored the
    #:     files; the deb's generic default points at an empty one.
    #:   * `drugref_url` goes through the `drugref` translator instead.
    #:     It is not a path at all: a clinic pointing at its own DrugRef
    #:     service keeps that endpoint, and the deb's default is only
    #:     what a clinic without one gets.
    #:
    #: Anything NOT listed here that config.py writes must be
    #: deploy-owned.
    DEPLOY_DEFAULTS_THE_CLINIC_REFINES = {
        "INCOMINGDOCUMENT_DIR", "INVOICE_DIR", "drugref_url",
        "ONEDT_INBOX", "ONEDT_OUTBOX", "ONEDT_SENT", "ONEDT_ARCHIVE",
    }
    # Keys carlos-ctl/config.py still writes from before CARLOS retired the
    # feature; the props manifest drops any clinic copy rather than carrying it.
    RETIRED_DEPLOY_KEYS = {
        "log.purge.outputdir",
    }

    def test_every_key_the_deployment_writes_is_ruled(self):
        """config.py and the props overlay must agree on who owns a key.

        A key the deb provisions and the overlay also carries is a
        contradiction the fragment resolves the wrong way round: the
        fragment is applied AFTER carlos.properties, so the clinic's old
        value silently overrides the deployment's. `billregion` was
        exactly that -- invisible while only Ontario shipped, and on a BC
        host a clinic file still saying ON would have put the entire
        billing UI on the wrong province while the schema, the Flyway
        set and the manifest profile all stayed on BC."""
        config = (Path(o19map_schema.__file__).parent
                  / "config.py").read_text(encoding="utf-8")
        written = sorted(set(re.findall(
            r'prop_set\(PROPERTIES,\s*"([^"]+)"', config)))
        self.assertGreater(len(written), 15, "config.py parse found "
                                             "almost nothing")
        wrong = sorted(
            "{0}: {1}".format(key, o19map_props.KEYS.get(key, {}).get("d"))
            for key in written
            if key not in self.DEPLOY_DEFAULTS_THE_CLINIC_REFINES
            and key not in self.RETIRED_DEPLOY_KEYS
            and o19map_props.KEYS.get(key, {}).get("d") != "deploy-owned")
        self.assertEqual(
            wrong, [],
            "config.py provisions these but the props overlay does not "
            "rule them deploy-owned (or list them as a default the "
            "clinic's value refines)")
        for key in self.RETIRED_DEPLOY_KEYS:
            self.assertEqual(o19map_props.KEYS[key]["d"], "dropped-flag", key)

    def test_the_refinement_list_names_only_translated_keys(self):
        # the exemption is "the clinic's translated value is the right
        # one", so an entry that is not translated has no business here
        for key in self.DEPLOY_DEFAULTS_THE_CLINIC_REFINES:
            self.assertEqual(o19map_props.KEYS[key]["d"], "translate", key)

    def test_the_province_is_the_hosts_to_decide(self):
        self.assertEqual(o19map_props.KEYS["billregion"]["d"],
                         "deploy-owned")


OVERRIDES = Path(__file__).resolve().parents[4] / "scripts" / "migration" / \
    "o19" / "overrides_schema.py"


def load_overrides():
    """The curated overlay, loaded from the repo checkout.

    The rename rulings live there rather than in the shipped manifest, so
    these tests need both halves. The generator enforces the same contract
    at emission time -- but it needs an OSCAR 19 checkout to run, and CI
    has none, so this is the copy that actually guards a pull request.
    """
    spec = importlib.util.spec_from_file_location(
        "overrides_schema", OVERRIDES)
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


def co_occurrences():
    """(table, o19_column, [unfilled CARLOS columns]) for every table with
    BOTH an unmatched O19 column and a CARLOS column the copy never writes.

    That pair is the signature of a rename the name-matching missed: the
    O19 column falls into `dropped` and the CARLOS column takes its
    default, and each half looks deliberate on its own.
    """
    out = []
    for table, entry in sorted(o19map_schema.TABLES.items()):
        dropped = entry.get("dropped") or {}
        if not dropped:
            continue
        mapped = set(entry.get("cols") or ())
        unfilled = [c for c in o19map_schema.CARLOS_COLUMNS.get(table, ())
                    if c not in mapped]
        if not unfilled:
            continue
        for col in sorted(dropped):
            out.append((table, col, unfilled))
    return out


@unittest.skipUnless(OVERRIDES.is_file(), "overlay not in this checkout")
class TestRenameRulings(unittest.TestCase):
    """No column may be dropped opposite an unwritten CARLOS column
    without a human having said which it is."""

    @classmethod
    def setUpClass(cls):
        cls.ov = load_overrides()

    def test_every_co_occurrence_is_ruled(self):
        renames = getattr(self.ov, "RENAMES", {})
        not_renames = getattr(self.ov, "NOT_RENAMES", {})
        unruled = [
            "{0}.{1} (opposite {0}.{{{2}}})".format(t, c, ", ".join(u))
            for t, c, u in co_occurrences()
            if (t, c) not in not_renames
            and c not in renames.get(t, {}).values()]
        self.assertEqual(
            unruled, [],
            "a dropped O19 column sitting opposite an unwritten CARLOS "
            "column is how a rename hides -- each half reads as "
            "deliberate alone. Rule each one in overrides_schema.py, as "
            "RENAMES[table][carlos_col] = o19_col or as a NOT_RENAMES "
            "entry with a reason.")

    def test_no_ruling_names_a_column_that_is_not_dropped(self):
        # a stale ruling silently re-permits the very thing it was added
        # to rule on, so it is an error rather than dead weight
        stale = [
            "{0}.{1}".format(t, c)
            for (t, c) in getattr(self.ov, "NOT_RENAMES", {})
            if c not in (o19map_schema.TABLES.get(t, {}).get("dropped") or {})]
        self.assertEqual(stale, [], "NOT_RENAMES entries no longer describe "
                                    "a dropped column of a shared table")

    def test_every_ruling_carries_a_reason(self):
        blank = [k for k, v in getattr(self.ov, "NOT_RENAMES", {}).items()
                 if not (v[0] or "").strip()]
        self.assertEqual(blank, [],
                         "a ruling without a reason is not a ruling")

    def test_every_ruling_still_covers_the_columns_it_faces(self):
        """A ruling is about a PAIR, and CARLOS is the side still moving.
        Keyed by the O19 column alone, a Flyway migration that adds a
        column to an already-ruled table hands the new column the old
        ruling -- the clinic's data then lands only in the shadow copy
        while the live CARLOS column keeps its default, which is the
        rename this namespace exists to catch."""
        facing = dict(((t, c), u) for t, c, u in co_occurrences())
        stale = []
        for key, value in sorted(
                getattr(self.ov, "NOT_RENAMES", {}).items()):
            if key not in facing:
                continue        # ruled but no longer a co-occurrence
            covered, unfilled = sorted(value[1]), sorted(facing[key])
            if covered != unfilled:
                stale.append("{0}.{1}: covers {2}, now faces {3}".format(
                    key[0], key[1], covered, unfilled))
        self.assertEqual(
            stale, [],
            "a NOT_RENAMES ruling no longer describes the columns it "
            "faces. Re-read the pair and re-rule it in "
            "overrides_schema.py, listing the CARLOS columns it covers.")

    def test_every_table_ruling_names_one_side_of_the_diff(self):
        # the O19 side must be a table the manifest carries; the CARLOS
        # side must NOT be, since a shared table is not a rename candidate
        bad = []
        for pair, reason in getattr(
                self.ov, "NOT_RENAMED_TABLES", {}).items():
            o19_table, carlos_table = pair
            if o19_table not in o19map_schema.TABLES:
                bad.append("{}: O19 side is not in the manifest".format(pair))
            if carlos_table in o19map_schema.TABLES:
                bad.append("{}: CARLOS side is a shared table".format(pair))
            if not (reason or "").strip():
                bad.append("{}: no reason".format(pair))
        self.assertEqual(bad, [])

    def test_a_rename_names_real_columns_on_both_sides(self):
        bad = []
        for table, pairs in getattr(self.ov, "RENAMES", {}).items():
            entry = o19map_schema.TABLES.get(table, {})
            carlos_cols = set(o19map_schema.CARLOS_COLUMNS.get(table, ()))
            dropped = set(entry.get("dropped") or {})
            mapped = {entry.get("renames", {}).get(c, c)
                      for c in (entry.get("cols") or ())}
            for target, source in pairs.items():
                if target not in carlos_cols:
                    bad.append("{0}.{1} is not a CARLOS column".format(
                        table, target))
                if source not in dropped and source not in mapped:
                    bad.append("{0}.{1} is not an O19 column".format(
                        table, source))
        self.assertEqual(bad, [])


@unittest.skipUnless(OVERRIDES.is_file(), "overlay not in this checkout")
class TestOverlayRulingsReachTheManifest(unittest.TestCase):
    """The shipped manifest must still say what the overlay rules.

    The overlay is the human-edited half and the manifest is the
    generated half, but only the manifest ships in the package -- the
    ETL never reads overrides_schema.py. Regeneration needs an OSCAR 19
    checkout, which CI does not have, so an overlay edit committed
    without a regenerated manifest is inert: the reviewer reads the
    ruling, the import ignores it, and --check is never run to notice.
    These tests are that check, in the one place that runs on every PR.

    Both directions matter. Overlay-to-manifest catches a ruling that
    never landed; manifest-to-overlay catches a ruling that was deleted
    (or moved between buckets) while the manifest kept the old answer.
    An overlay name the manifest does not carry at all is skipped, not
    failed: a bucket may legitimately name a table this patch level of
    OSCAR 19 does not have -- the generator warns about those itself.
    """

    #: None means the module-level (default) profile
    PROVINCE = None

    @classmethod
    def setUpClass(cls):
        cls.ov = load_overrides()
        data = profile_data(cls.PROVINCE)
        cls.province = data["O19_PROFILE"]
        cls.tables = data["TABLES"]
        cls.schema_map_version = data["SCHEMA_MAP_VERSION"]
        # the overlay buckets AS THE GENERATOR RESOLVES THEM for this
        # province: PROVINCE_SCOPED removes rulings that belong to
        # another province and BY_PROVINCE adds this one's, so comparing
        # the raw overlay sets against a BC manifest would report every
        # scoped ruling as missing
        cls.rules = load_generator().TableRules(cls.ov, cls.province)

    def shared(self, names):
        """The overlay names that the manifest actually carries."""
        return sorted(n for n in names if n in self.tables)

    def assertClass(self, names, want, bucket):
        wrong = ["{0}: {1} not {2}".format(
            n, self.tables[n].get("class"), want)
            for n in self.shared(names)
            if self.tables[n].get("class") != want]
        self.assertEqual(wrong, [], self.stale(bucket))

    @staticmethod
    def stale(bucket):
        return ("overrides_schema.py {0} disagrees with the shipped "
                "manifest. The overlay was edited without regenerating: "
                "run generate_manifests.py --oscar-src <checkout> and "
                "commit debian/assets/o19-manifest/ with the overlay change."
                .format(bucket))

    def test_class_buckets_are_the_classes_the_manifest_ships(self):
        self.assertClass(self.rules.reference, "reference",
                         "CLASS_REFERENCE")
        self.assertClass(self.rules.archive_patient, "archive",
                         "ARCHIVE_PATIENT")
        self.assertClass(self.rules.archive_other, "archive", "ARCHIVE_OTHER")
        self.assertClass(self.rules.archive_shared, "archive",
                         "ARCHIVE_SHARED")
        self.assertClass(self.rules.drop, "drop", "DROP")
        self.assertClass(self.rules.merge_keys, "merge", "CLASS_MERGE")

    def test_no_manifest_class_is_ruled_by_a_bucket_that_lost_it(self):
        buckets = {
            "reference": set(self.rules.reference),
            "merge": set(self.rules.merge_keys),
            "drop": set(self.rules.drop),
            "archive": (set(self.rules.archive_patient)
                        | set(self.rules.archive_other)
                        | set(self.rules.archive_shared)),
        }
        orphan = sorted(
            "{0} is class {1} with no overlay entry".format(t, cls)
            for t, e in self.tables.items()
            for cls in [e.get("class")]
            if cls in buckets and t not in buckets[cls])
        self.assertEqual(orphan, [], self.stale("class buckets"))

    def test_merge_keys_are_the_overlay_keys_in_order(self):
        wrong = ["{0}: {1} not {2}".format(
            t, self.tables[t].get("merge_keys"), list(keys))
            for t, keys in sorted(self.rules.merge_keys.items())
            if t in self.tables
            and self.tables[t].get("merge_keys") != list(keys)]
        self.assertEqual(wrong, [], self.stale("CLASS_MERGE keys"))

    def test_patient_data_marks_exactly_the_patient_archive_bucket(self):
        want = set(self.shared(self.rules.archive_patient))
        got = set(t for t, e in self.tables.items() if e.get("patient_data"))
        self.assertEqual(got, want, self.stale("ARCHIVE_PATIENT"))

    def test_replace_seed_marks_exactly_the_replace_seed_bucket(self):
        want = set(self.shared(self.rules.replace_seed))
        got = set(t for t, e in self.tables.items() if e.get("replace_seed"))
        self.assertEqual(got, want, self.stale("REPLACE_SEED"))

    def test_chunked_tables_are_exactly_the_chunk_bucket(self):
        want = set(self.shared(self.rules.chunk_tables))
        got = set(t for t, e in self.tables.items() if e.get("chunk_by"))
        self.assertEqual(got, want, self.stale("CHUNK_TABLES"))

    def test_charset_scan_columns_are_the_overlay_columns(self):
        want = dict((t, list(c)) for t, c in self.rules.charset_scan.items()
                    if t in self.tables)
        got = dict((t, e["charset_scan"]) for t, e in self.tables.items()
                   if e.get("charset_scan"))
        self.assertEqual(got, want, self.stale("CHARSET_SCAN"))

    def test_fk_remaps_are_the_overlay_remaps(self):
        want = dict((t, dict(m)) for t, m in self.rules.fk_remap.items()
                    if t in self.tables)
        got = dict((t, e["fk_remap"]) for t, e in self.tables.items()
                   if e.get("fk_remap"))
        self.assertEqual(got, want, self.stale("FK_REMAP"))

    def test_pristine_tolerations_are_the_provinces_tolerations(self):
        # every tolerated table must exist in this profile and be
        # copy-class: the sweep it exempts only looks at copy tables, so
        # a name that is not one is an exemption that does nothing
        want = sorted(self.rules.pristine_tolerated)
        got = sorted(profile_data(
            self.PROVINCE)["PRISTINE_TOLERATED_TABLES"])
        self.assertEqual(got, want,
                         self.stale("PRISTINE_TOLERATED_TABLES"))
        for table in got:
            self.assertEqual(self.tables[table]["class"], "copy", table)

    def test_merge_exclusions_are_the_overlay_exclusions(self):
        want = dict((t, w) for t, w in self.rules.merge_exclude.items()
                    if t in self.tables)
        got = dict((t, e["merge_exclude"]) for t, e in self.tables.items()
                   if e.get("merge_exclude"))
        self.assertEqual(got, want, self.stale("MERGE_EXCLUDE"))

    def test_verbatim_overlay_constants_are_copied_through(self):
        # these are emitted unchanged, so equality is the whole contract
        # PRISTINE_TOLERATED_TABLES is NOT here: it became per-province
        # when a BC seed written as INSERT ... SELECT turned out to be
        # uncountable, and it is checked against the province's resolved
        # rules below instead
        for name in ("CREDENTIAL_TABLES",
                     "ROLE_TEMPLATE_MIN_JACCARD", "STARTUP_CREATED_ROWS",
                     "REQUIRED_TABLES", "CARLOSDOC_SEED_DELETES",
                     "SEED_PROVIDER_NO", "SEED_USER_NAME"):
            # JSON-shaped on both sides: the overlay writes tuples, the
            # shipped manifest carries them as lists
            self.assertEqual(json.loads(json.dumps(getattr(o19map_schema, name))),
                             json.loads(json.dumps(getattr(self.ov, name))),
                             self.stale(name))

    def test_the_map_version_carries_the_overlay_base_token(self):
        # the generator appends "+<digest of the emitted content>", so
        # the base is the part before it -- compared EXACTLY, because a
        # startswith would let an overlay bumped to o19map-21 pass
        # against a shipped manifest still built from o19map-2
        self.assertEqual(
            self.schema_map_version.rsplit("+", 1)[0],
            self.ov.SCHEMA_MAP_VERSION,
            self.stale("SCHEMA_MAP_VERSION"))


def static_value_expressions(case):
    module = ast.parse(OVERRIDES.read_text(encoding="utf-8"))
    assignments = [node for node in module.body if isinstance(node, ast.Assign)
                   and any(isinstance(t, ast.Name) and t.id == "VALUE_EXPRS" for t in node.targets)]
    case.assertEqual(len(assignments), 1)
    case.assertEqual(len(assignments[0].targets), 1)
    # The CLI also rejects later lookups or mutations of VALUE_EXPRS.
    references = [node for node in ast.walk(module)
                  if isinstance(node, ast.Name) and node.id == "VALUE_EXPRS"]
    case.assertEqual(references, assignments[0].targets)
    return assignments[0].value


@unittest.skipUnless(OVERRIDES.is_file(), "overlay not in this checkout")
class TestStaticConsentOverlay(unittest.TestCase):
    def test_consent_can_be_located_without_executing_the_overlay(self):
        # The pinned CLI locates Consent by literal table name, then reads
        # only that table's expressions with ast.literal_eval.
        expressions = static_value_expressions(self)
        self.assertIsInstance(expressions, ast.Dict)
        for table in expressions.values:
            self.assertIsInstance(table, ast.Dict)
        for mapping in ast.walk(expressions):
            if isinstance(mapping, ast.Dict):
                for key in mapping.keys:
                    self.assertIsInstance(key, ast.Constant, "Use literal keys without ** unpacking")
                    self.assertIsInstance(key.value, str)
                names = [key.value for key in mapping.keys]
                self.assertEqual(len(names), len(set(names)), "Duplicate overlay key")

        tables = [key.value for key in expressions.keys]
        self.assertIn("Consent", tables)
        consent = ast.literal_eval(expressions.values[tables.index("Consent")])
        self.assertIn("optout", consent)
        self.assertIn("Consent__live", consent["deleted"])


@unittest.skipUnless(OVERRIDES.is_file(), "overlay not in this checkout")
class TestTheConsentRulingIsInTheOverlay(unittest.TestCase):
    """One live Consent row per patient and consent type (#3845).

    Asserted on the OVERLAY, which the generator reads;
    TestTheShippedManifestRanksConsent asserts that the manifest
    generated from it carries the ruling. The ETL refuses an entry
    without it before any write (o19etl.consent_live_ranked,
    etl_precheck_problems)."""

    @classmethod
    def setUpClass(cls):
        cls.exprs = load_overrides().VALUE_EXPRS.get("Consent", {})

    def test_literal_tables_keep_the_legacy_identifier_conversions(self):
        overlay = load_overrides()
        for table, columns in overlay.LEGACY_IDS.items():
            with self.subTest(table=table):
                expected = {col: overlay.integer_id(col) for col in columns}
                self.assertEqual(overlay.VALUE_EXPRS[table], expected)

    def test_runtime_tables_and_consent_match_the_literal_overlay(self):
        expressions = static_value_expressions(self)
        tables = [key.value for key in expressions.keys]
        self.assertCountEqual(load_overrides().VALUE_EXPRS.keys(), tables)
        self.assertEqual(self.exprs, ast.literal_eval(expressions.values[tables.index("Consent")]))

    def test_a_null_optout_is_stored_as_an_opt_out(self):
        self.assertEqual(self.exprs.get("optout"), "COALESCE(s.`optout`, 1)")

    def test_a_row_the_helper_does_not_know_arrives_retired(self):
        self.assertTrue(self.exprs["deleted"].startswith("COALESCE((SELECT"))
        self.assertTrue(self.exprs["deleted"].endswith(", 1)"))

    def test_deleted_is_read_from_the_helper_the_etl_builds(self):
        self.assertEqual(
            self.exprs.get("deleted"),
            "COALESCE((SELECT r.`deleted` FROM {archive}.`Consent__live` r "
            "WHERE r.`id` = s.`id`), 1)")
        self.assertIn(o19etl.ARCHIVE_SLOT, self.exprs["deleted"])
        self.assertIn(o19etl.ident(o19etl.consent_live_table()),
                      self.exprs["deleted"])

    def test_the_etl_recognises_the_entry_the_generator_would_emit(self):
        entry = dict(o19map_schema.TABLES["Consent"],
                     value_exprs=dict(self.exprs))
        entry["cols"] = list(entry["cols"]) + [
            c for c in sorted(self.exprs) if c not in entry["cols"]]
        self.assertTrue(o19etl.consent_live_ranked(entry))

    def test_both_targets_are_carlos_columns(self):
        # the generator refuses an expression for a column CARLOS lacks
        for column in self.exprs:
            self.assertIn(column, o19map_schema.CARLOS_COLUMNS["Consent"])

    def test_no_window_function_is_in_an_expression(self):
        # P7 rebuilds them inside a WHERE
        for column, expr in self.exprs.items():
            self.assertNotIn("OVER", expr.upper().split(), column)


class TestTheShippedManifestRanksConsent(unittest.TestCase):

    """The ruling as the import runs it (#3845), in every profile.

    A manifest without it is refused at import, before the first write
    (o19etl.etl_precheck_problems): copied, it would store OSCAR 19's
    deleted rows live and a NULL optout as 0, an opt-in. A merge that
    took an older o19map_schema.py would pass every other test and fail
    every clinic's import, so this one reads what shipped."""

    #: the module-level default (Ontario) and every other profile
    PROFILE_NAMES = sorted({o19map_schema._DEFAULT_PROFILE["O19_PROFILE"]}
                           | set(o19map_schema.PROFILES))

    def entries(self):
        for province in self.PROFILE_NAMES:
            yield province, profile_data(province)["TABLES"]["Consent"]

    def test_both_provinces_are_covered(self):
        self.assertEqual(self.PROFILE_NAMES, ["bc", "on"])

    def test_every_profile_ranks_consent(self):
        for name, entry in self.entries():
            with self.subTest(profile=name):
                # a copy: a merge never builds the helper
                self.assertEqual(entry["class"], "copy")
                self.assertTrue(o19etl.consent_live_ranked(entry))

    @unittest.skipUnless(OVERRIDES.is_file(), "overlay not in this checkout")
    def test_every_profile_carries_the_overlays_expressions(self):
        exprs = load_overrides().VALUE_EXPRS["Consent"]
        for name, entry in self.entries():
            with self.subTest(profile=name):
                self.assertEqual(entry.get("value_exprs"), exprs)
                for column in exprs:
                    self.assertIn(column, entry["cols"])


class TestAdaptiveAndHeldColumns(unittest.TestCase):

    """The generated rulings on the CARLOS columns a map leaves unfilled
    (generate_manifests.py, "adaptive column mapping"): `adaptive` ones
    carlos-ctl may fill from a source's same-named column, `held` ones it
    may not. Read as plain manifest data, so these hold whichever
    carlos-ctl release is pinned."""

    def profiles(self):
        return [(p, profile_data(p)) for p in ("on", "bc")]

    def test_rulings_sit_only_on_tables_whose_rows_land(self):
        for province, data in self.profiles():
            for table, entry in data["TABLES"].items():
                with self.subTest(province=province, table=table):
                    if entry.get("adaptive"):
                        self.assertEqual(entry["class"], "copy")
                    if entry.get("held"):
                        self.assertIn(entry["class"], ("copy", "merge"))

    def test_every_ruled_column_is_a_carlos_column_the_map_leaves_alone(self):
        for province, data in self.profiles():
            carlos = data["CARLOS_COLUMNS"]
            for table, entry in data["TABLES"].items():
                adaptive = set(entry.get("adaptive") or {})
                held = set(entry.get("held") or {})
                if not adaptive and not held:
                    continue
                with self.subTest(province=province, table=table):
                    self.assertFalse(adaptive & held)
                    self.assertLessEqual(adaptive | held, set(carlos[table]))
                    mapped = {c.lower() for c in entry.get("cols", [])}
                    mapped.update(c.lower() for c in entry.get("dropped", {}))
                    mapped.update(c.lower()
                                  for c in entry.get("value_exprs", {}))
                    mapped.update(c.lower()
                                  for c in entry.get("renames", {}).values())
                    self.assertFalse(
                        {c.lower() for c in adaptive | held} & mapped)

    def test_every_carlos_column_the_map_leaves_unfilled_is_ruled(self):
        for province, data in self.profiles():
            for table, entry in data["TABLES"].items():
                if entry["class"] not in ("copy", "merge"):
                    continue
                with self.subTest(province=province, table=table):
                    ruled = {c.lower() for part in ("cols", "value_exprs",
                                                    "dropped", "adaptive",
                                                    "held")
                             for c in entry.get(part, ())}
                    ruled.update(c.lower()
                                 for c in entry.get("renames", {}).values())
                    self.assertEqual(
                        [], [c for c in data["CARLOS_COLUMNS"][table]
                             if c.lower() not in ruled])

    def test_every_adaptive_rule_names_a_type_and_its_origin(self):
        for province, data in self.profiles():
            for table, entry in data["TABLES"].items():
                for col, rule in (entry.get("adaptive") or {}).items():
                    with self.subTest(province=province,
                                      column=table + "." + col):
                        # CARLOS's declaration: its type, its nullability
                        # (null only where the server decides it, a bare
                        # TIMESTAMP) and `primitive` only when an entity
                        # reads the column as a Java primitive
                        self.assertLessEqual({"origin", "type", "nullable"},
                                             set(rule))
                        self.assertLessEqual(set(rule), {
                            "origin", "type", "nullable", "primitive"})
                        self.assertIn(rule["nullable"], (True, False, None))
                        if rule["nullable"] is None:
                            self.assertRegex(rule["type"].lower(),
                                             r"^timestamp\b")
                        self.assertIs(rule.get("primitive", True), True)
                        self.assertTrue(rule["type"])
                        self.assertEqual(rule["type"], rule["type"].strip())
                        self.assertRegex(
                            rule["origin"],
                            r"^(|update-\d{4}-\d{2}-\d{2}.*\.sql)$")

    def test_every_adaptive_rule_states_the_migrated_declaration(self):
        # carlos-ctl decides an adaptive copy from the ruling's type and
        # nullability, not from the target's (o19etl.adaptive_decisions),
        # so they must be what a migrated CARLOS database declares. The
        # physical contract is exported from one, independently of the
        # generator's model of the migrations: a guarded widening that
        # model misses (DDL built with CONCAT) would archive a column that
        # fits and report drift on every packaged import.
        root = Path(__file__).resolve().parents[4]
        for province, data in self.profiles():
            contract = json.loads(
                (root / "database" / "mysql" / "schema-contract"
                 / (province + ".json")).read_text(encoding="utf-8"))
            physical = {(row[0], row[1]): row
                        for row in contract["schema"]["columns"]}
            for table, entry in data["TABLES"].items():
                for col, rule in (entry.get("adaptive") or {}).items():
                    with self.subTest(province=province,
                                      column=table + "." + col):
                        row = physical.get((table, col))
                        self.assertIsNotNone(row)
                        self.assertEqual(rule["type"], row[2])
                        if rule["nullable"] is not None:
                            self.assertEqual(rule["nullable"],
                                             row[3] == "YES")

    def test_every_adaptive_text_rule_lands_in_utf8mb4(self):
        # carlos-ctl measures a TEXT source in bytes once in utf8mb4 and
        # copies text only into a utf8mb4 column, which stores any
        # character of any source as it was: P4 refuses a target column
        # in another character set (o19etl.adaptive_target_refusal). The
        # physical contract records what a migrated database declares
        # (CHARACTER_SET_NAME, the seventh field: scripts/schema-contract.py),
        # so a ruling onto a column in another set would refuse every
        # packaged import that carries the column.
        root = Path(__file__).resolve().parents[4]
        text = ("char", "varchar", "tinytext", "text", "mediumtext",
                "longtext")
        for province, data in self.profiles():
            contract = json.loads(
                (root / "database" / "mysql" / "schema-contract"
                 / (province + ".json")).read_text(encoding="utf-8"))
            physical = {(row[0], row[1]): row
                        for row in contract["schema"]["columns"]}
            ruled = 0
            for table, entry in data["TABLES"].items():
                for col, rule in (entry.get("adaptive") or {}).items():
                    if rule["type"].split("(")[0].lower() not in text:
                        continue
                    ruled += 1
                    with self.subTest(province=province,
                                      column=table + "." + col):
                        self.assertEqual(physical[(table, col)][6], "utf8mb4")
            # the rule has text columns to fill in both provinces, so the
            # check above is never vacuous
            self.assertGreater(ruled, 0, province)

    def test_login_and_credential_tables_copy_nothing_new(self):
        for province, data in self.profiles():
            for table in (tuple(load_overrides().ADAPTIVE_LOGIN_TABLES)
                          + tuple(o19map_schema.CREDENTIAL_TABLES)):
                entry = data["TABLES"].get(table) or {}
                self.assertFalse(entry.get("adaptive"),
                                 "{0}: {1}".format(province, table))

    def test_the_rulings_this_was_built_for(self):
        # the columns a clinic on an older OSCAR or on Open-O brings and
        # CARLOS has, and the ones it must not fill from them
        for province, data in self.profiles():
            tables = data["TABLES"]
            with self.subTest(province=province):
                self.assertEqual(
                    tables["preventions"]["adaptive"]["snomedId"]["origin"],
                    "update-2018-01-08.sql")
                self.assertIn("practitionerNoType",
                              tables["provider"]["adaptive"])
                self.assertIn("login table",
                              tables["security"]["held"]["mfaSecret"])
                self.assertIn(
                    "added by CARLOS",
                    tables["HRMDocumentToProvider"]["held"]
                    ["mrpDemographicNo"])
                self.assertIn("merge table",
                              tables["HRMCategory"]["held"]
                              ["sendingFacilityId"])
                # Open-O's gender and pronoun: the text lands, the ids of
                # the source's own lists do not
                for table in ("demographic", "demographicArchive"):
                    for text in ("gender", "pronoun"):
                        self.assertIn(text, tables[table]["adaptive"])
                    for ident in ("genderId", "pronounId"):
                        self.assertIn("own", tables[table]["held"][ident])

    def test_every_curated_hold_is_in_the_manifest(self):
        # the overlay's hand-written holds reach both provinces' rulings,
        # each with its reason, and none is also adaptive
        curated = load_overrides().ADAPTIVE_HELD_COLUMNS
        self.assertTrue(curated)
        for province, data in self.profiles():
            for table, cols in curated.items():
                entry = data["TABLES"][table]
                for col, reason in cols.items():
                    with self.subTest(province=province,
                                      column=table + "." + col):
                        self.assertEqual(entry["held"][col], reason)
                        self.assertNotIn(col, entry.get("adaptive") or {})


class TestTheOntarioProfile(unittest.TestCase):

    """What is true of the Ontario profile ALONE.

    Split out of TestSchemaManifest when the second profile shipped: a
    seed floor counted from Ontario's Flyway set, or a table only the
    Ontario CARLOS schema carries, is not an invariant every province
    owes -- asserting it against BC would fail for the right reason and
    the wrong test."""

    @classmethod
    def setUpClass(cls):
        cls.data = profile_data("on")
        cls.tables = cls.data["TABLES"]

    def test_the_ontario_billing_stack_is_copied(self):
        for table in ("billing_on_cheader1", "billing_on_item", "billing"):
            self.assertIn(table, self.tables, table)
            self.assertEqual(self.tables[table]["class"], "copy", table)

    def test_retired_worksheet_is_subtracted_from_seed_floor(self):
        self.assertEqual(self.data["SEED_ROW_COUNTS"]["encounterForm"], 98)
        self.assertEqual(profile_data("bc")["SEED_ROW_COUNTS"]["encounterForm"], 54)

    def test_privilege_seed_floor_reflects_later_deletions(self):
        # Release baseline grants, its explicit deletion, and the two independent
        # admin CDS SELECT seeds at 59.41/59.43. No develop-only portal/SMS seeds.
        self.assertEqual(self.data["SEED_ROW_COUNTS"]["secObjPrivilege"], 516)
        self.assertEqual(self.data["SEED_ROW_COUNTS"]["secObjectName"], 133)


class TestTheBritishColumbiaProfile(unittest.TestCase):

    """What is true of the BC profile ALONE.

    The BC surface was invisible before this pass: the generator read
    only `migration/common + on`, so 51 BC tables had no ruling AND were
    not reported as unknown. These pin the rulings that pass produced,
    including the two the plan named as actively wrong."""

    @classmethod
    def setUpClass(cls):
        cls.data = profile_data("bc")
        cls.tables = cls.data["TABLES"]

    def test_the_bc_billing_and_msp_stack_is_copied(self):
        # Teleplan/MSP claims, the BC billing core and WorkSafeBC: a
        # clinic's whole revenue history
        for table in ("billingmaster", "billing", "wcb",
                      "billing_msp_servicecode_times", "teleplanS00"):
            self.assertIn(table, self.tables, table)
            self.assertEqual(self.tables[table]["class"], "copy", table)

    def test_the_bc_antenatal_forms_are_copied_not_archived(self):
        """`formBCAR2007` is a LIVE table in the CARLOS BC schema.

        Ruled archive + patient_data against the Ontario schema (where
        CARLOS dropped it), which is correct there and actively wrong
        here: a BC clinic's antenatal records would have been moved to
        the archive schema and out of the application."""
        for table in ("formBCAR", "formBCAR2007"):
            self.assertEqual(self.tables[table]["class"], "copy", table)
            self.assertFalse(self.tables[table].get("patient_data"), table)

    def test_wcb_catalogs_merge_on_codes_after_the_reference_seed_migration(self):
        for table, key in (("wcb_bp_code", "code"), ("wcb_noi_code", "code"), ("wcb_side", "sidetype")):
            self.assertEqual(self.tables[table]["class"], "merge")
            self.assertEqual(self.tables[table]["merge_keys"], [key])

    def test_the_uncountable_join_seed_is_tolerated_and_replaced(self):
        """`serviceSpecialists` is seeded by an INSERT ... SELECT.

        V1.0.6 resolves professionalSpecialists.specType through
        consultationServices.serviceDesc, so the generator's count of
        literal VALUES tuples sees nothing while a stock BC deploy holds
        14209 rows. P0 requires a copy table to hold EXACTLY the seed
        count, so it refused every BC host with a blocker that has no
        --accept -- which the first BC rehearsal hit before any clinic
        could. Tolerated for the same reason `log` is, and replaced
        because its rows pair with professionalSpecialists' seed, which
        the import deletes."""
        self.assertIn("serviceSpecialists",
                      self.data["PRISTINE_TOLERATED_TABLES"])
        self.assertTrue(
            self.tables["serviceSpecialists"].get("replace_seed"))
        # and the Ontario profile does NOT tolerate it: there the table
        # is empty and an exact count is the stronger check
        self.assertNotIn("serviceSpecialists",
                         profile_data("on")["PRISTINE_TOLERATED_TABLES"])

    def test_the_bc_reference_catalogs_do_not_duplicate_the_seed(self):
        """Four BC-seeded catalogs that a plain copy would have wrecked.

        billinglocation has no key at all (code '00' and region 'BC' on
        every row, 26 repeated descriptions), so a copy would double
        every entry in the billing dropdown. The three directories carry
        AUTO_INCREMENT ids that clinic rows point at, so an id-intact
        copy over the seed collides on the PK."""
        self.assertEqual(self.tables["billinglocation"]["class"],
                         "reference")
        self.assertEqual(self.tables["billingvisit"]["merge_keys"],
                         ["visittype", "region"])
        for table in ("billingreferral", "pharmacyInfo",
                      "professionalSpecialists"):
            self.assertTrue(self.tables[table].get("replace_seed"), table)

    def test_the_bc_billing_reference_seed_gives_way_to_the_clinics_rows(self):
        """The eight lists bc/V1.0.59.70 seeds for a fresh install (#6997).

        They used to be empty on a Flyway-built target, so a plain copy
        carried the clinic's rows in. Seeded and still plain `copy`, P0
        would refuse every BC host ("16 row(s), expected 0") and an
        id-intact copy would collide on the primary key. Counted and
        replace_seed keeps both the gate and the import's result: the
        clinic's own lists, whole. A merge is deliberately not used:
        OSCAR 19's seed differs (fewer time and age rules, 281
        explanatory codes worded differently), so merging would change
        how an imported clinic's claims validate.

        The counts are the rows the migration writes as literal VALUES,
        which is what a fresh BC install holds."""
        seeded = {
            "billingstatus_types": 16,
            "billingtypes": 4,
            "billing_msp_servicecode_times": 47,
            "billing_service_code_conditions": 8,
            "billing_cdm_service_codes": 3,
            "ctl_billingservice_age_rules": 149,
            "teleplan_adj_codes": 70,
            "teleplan_refusal_code": 698,
        }
        tolerated = self.data["PRISTINE_TOLERATED_TABLES"]
        for table, rows in seeded.items():
            with self.subTest(table=table):
                self.assertEqual(self.tables[table]["class"], "copy")
                self.assertTrue(self.tables[table].get("replace_seed"))
                self.assertEqual(self.data["SEED_ROW_COUNTS"].get(table), rows)
                # counted exactly, so P0 still tells a used table from a
                # fresh one, and a dump without the table keeps the seed
                self.assertNotIn(table, tolerated)
        # Ontario has no such tables to seed: the ruling is BC's alone.
        on = profile_data("on")
        for table in seeded:
            with self.subTest(table=table, province="on"):
                self.assertNotIn(table, on["SEED_ROW_COUNTS"])
                self.assertFalse(
                    on["TABLES"].get(table, {}).get("replace_seed"))

    def test_privilege_seed_floor_is_counted_from_the_bc_migrations(self):
        # The release BC baseline seeds two more grants and one more object.
        self.assertEqual(self.data["SEED_ROW_COUNTS"]["secObjPrivilege"], 518)
        self.assertEqual(self.data["SEED_ROW_COUNTS"]["secObjectName"], 134)

    def test_no_ontario_only_table_leaks_into_the_bc_profile(self):
        # PROVINCE_SCOPED removals: these are Ontario CARLOS tables, and
        # a ruling written against them means the opposite here
        for table in ("billing_on_errorCode", "billing_on_cheader1",
                      "billing_on_item", "OLISProviderPreferences",
                      "formONAR"):
            self.assertNotIn(table, self.tables, table)


#: One TestSchemaManifest run per province the package carries beyond
#: the default. Generated rather than written out so a third profile is
#: covered the day it is emitted, instead of the day someone remembers.
for _province in sorted(o19map_schema.PROFILES):
    for _base in (TestSchemaManifest, TestOverlayRulingsReachTheManifest):
        _name = _base.__name__ + _province.upper()
        globals()[_name] = type(
            _name, (_base,),
            {"PROVINCE": _province,
             "__doc__": "{0} against the {1!r} profile."
                        .format(_base.__name__, _province)})


# unittest discovers class aliases too, including underscored loop variables.
# Keep each inherited ON/BC case once instead of rerunning the final base.
del _base

if __name__ == "__main__":
    unittest.main()
