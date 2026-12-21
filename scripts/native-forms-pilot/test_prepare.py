# Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
# SPDX-License-Identifier: AGPL-3.0-only
"""Local refusal and fixture checks. No CARLOS checkout or database required."""

from pathlib import Path
from tempfile import TemporaryDirectory
import json
import unittest
from unittest.mock import patch

from fixture import CONTRACT, fixture, partitions, schema, synthetic
from prepare import (KIT, PATCH, PILOT, VIEW_JSP, VIEW_SCRIPT, VIEW_SCRIPTS, copy_build_inputs, digest, integrity,
                     new_tree, pinned_data, regular, update_integrity, verify_inventory, verify_questionnaire,
                     verify_shared_tools)
from profiles import BC_CONTRACT, BC_SCHEMA, PROFILES, rehearsal, source_rows


class PilotPreparationTest(unittest.TestCase):
    def setUp(self):
        temporary = TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.temp = Path(temporary.name).resolve()

    def copy_inputs(self, *, omit=None, first="a" * 40, last="a" * 40):
        # Independent examples from each build path. Omitting an input in the preparer
        # must be detectable even when it was also omitted from the internal existence check.
        inputs = {
            "pom.xml", "dependencies-lock.json", "jspc.xml", "src/main/resources/buildNumber.properties",
            "local_repo/test/pom.xml", "database/mysql/migration/common/V1__baseline_schema.sql",
            "database/mysql/schema-contract/schema.json", "scripts/fixtures/phone/test.json",
            "utils/checkstyle.xml", "docs/flowsheet.xsd", "docs/flowsheet.xsdconfig",
            ".github/spotbugs/spotbugs-exclude.xml", "NOTICE.md", "COPYING.md",
        }
        source = self.temp / "checkout"
        build = self.temp / "build"
        for name in inputs:
            dest = source / name
            dest.parent.mkdir(parents=True, exist_ok=True)
            dest.write_text("<artifactId>carlos</artifactId>" if name == "pom.xml" else name)
        commits = iter((first, last))

        def git_read(argv, **options):
            self.assertEqual(argv[:3], ["git", "-C", str(source)])
            if argv[3:] == ["rev-parse", "--show-toplevel"]:
                return str(source)
            if argv[3:] == ["rev-parse", "--verify", "HEAD^{commit}"]:
                return next(commits)
            self.assertEqual(argv[3:6], ["ls-files", "-z", "--"])
            roots = argv[6:]
            selected = [name for name in inputs if name != omit and
                        any(Path(name).is_relative_to(root) for root in roots)]
            return ("\x00".join(sorted(selected)) + "\x00").encode()

        with patch("prepare.subprocess.check_output", side_effect=git_read):
            copy_build_inputs(source, build)
        return build, inputs

    def test_complete_detached_build_includes_lock_and_source_revision(self):
        build, inputs = self.copy_inputs()
        for name in inputs:
            self.assertEqual((self.temp / "checkout" / name).read_bytes(), (build / name).read_bytes())
        self.assertEqual("-DbuildNumber=" + "a" * 40 + "\n", (build / ".mvn/maven.config").read_text())
        self.assertFalse((self.temp / "checkout/.mvn").exists())

    def test_missing_dependency_lock_is_refused(self):
        with self.assertRaisesRegex(ValueError, "Missing required CARLOS build files"):
            self.copy_inputs(omit="dependencies-lock.json")

    def test_changed_checkout_is_refused(self):
        with self.assertRaisesRegex(ValueError, "Source revision changed"):
            self.copy_inputs(last="b" * 40)

    def test_invalid_source_revision_is_refused(self):
        with self.assertRaisesRegex(ValueError, "full source commit"):
            self.copy_inputs(first="short")

    def test_existing_target_remains_untouched(self):
        old = self.temp / "old"
        old.mkdir()
        with self.assertRaises(ValueError):
            new_tree(old, KIT)
        self.assertEqual([], list(old.iterdir()))

    def test_symlink_cannot_reenter_a_checkout(self):
        checkout = self.temp / "checkout"
        checkout.mkdir()
        (checkout / ".git").write_text("gitdir: worktree\n")
        link = self.temp / "link"
        link.symlink_to(checkout, target_is_directory=True)
        with self.assertRaises(ValueError):
            new_tree(link / "nested", KIT)
        self.assertFalse((checkout / "nested").exists())

    def test_dangling_link_and_protected_directory_are_refused(self):
        link = self.temp / "missing"
        link.symlink_to(self.temp / "absent")
        with self.assertRaises(ValueError):
            new_tree(link, KIT)
        with self.assertRaises(ValueError):
            new_tree(self.temp / "new", self.temp)
        self.assertTrue(link.is_symlink())

    def test_unverified_input_rejected_before_build(self):
        (self.temp / "manifest.json").write_text("{}")
        with self.assertRaisesRegex(ValueError, "exact review-only"):
            pinned_data(self.temp)
        with self.assertRaisesRegex(ValueError, "Unknown physical schema"):
            schema(b"bad")
        self.assertEqual(PATCH, digest(regular(KIT / "wiring.patch")))

    def test_rehearsal_requires_the_reviewed_questionnaire_release_and_profile(self):
        profile = "https://carlos-emr.github.io/native-forms/StructureDefinition/native-questionnaire"
        versioned = profile + "|1.0.0"
        valid = {"resourceType": "Questionnaire", "version": "2.0.1", "meta": {"profile": [versioned]}}
        verify_questionnaire(valid, "2.0.1")
        for meta in (None, {}, {"profile": []}, {"profile": versioned}, {"profile": [profile]},
                     {"profile": [versioned, versioned]}, {"profile": [profile + "|2.0.0"]}):
            with self.subTest(meta=meta), self.assertRaisesRegex(ValueError, "Questionnaire version"):
                verify_questionnaire(dict(valid, meta=meta), "2.0.1")
        for version, release in (("2.0.0", "2.0.1"), ("2.0.1", "2.0.0"), ("2.0.0", "2.0.0")):
            with self.subTest(version=version, release=release), self.assertRaisesRegex(ValueError, "Questionnaire version"):
                verify_questionnaire(dict(valid, version=version), release)

    def test_pilot_catalog_and_optional_cds_reader_share_the_exact_manifest(self):
        from cds import APPEND, GUARD, JAVA
        from prepare import CATALOG, configure

        configure(self.temp, {})
        catalog = regular(self.temp / "catalog.json")
        self.assertEqual(CATALOG, digest(catalog))
        route, = json.loads(catalog)["releases"]
        self.assertEqual([PILOT], route["manifests"])
        self.assertEqual(PILOT, route["active"])
        for name, expected in ((JAVA.name, GUARD), ("append-fixture.sql", APPEND)):
            with self.subTest(name=name):
                payload = regular(KIT / "cds" / name)
                self.assertEqual(expected, digest(payload))
                self.assertIn(PILOT.encode(), payload)

    def test_integrity_refuses_stale_or_missing_markup(self):
        script = self.temp / VIEW_SCRIPT
        script.parent.mkdir(parents=True)
        script.write_bytes(b"before")
        before = integrity(script)
        (self.temp / VIEW_JSP).mkdir(parents=True)
        pages = [self.temp / VIEW_JSP / n for n in ("native.jsp", "specialized.jsp")]
        for page in pages:
            page.write_bytes(b'<script src="/js/native-forms/view.js" integrity="' + before + b'"></script>')
        with self.assertRaisesRegex(ValueError, "Missing detached component"):
            update_integrity(self.temp, before)
        script.write_bytes(b"after")
        update_integrity(self.temp, before)
        for page in pages:
            self.assertIn(integrity(script), regular(page))
            self.assertNotIn(before, regular(page))
        with self.assertRaisesRegex(ValueError, "Unverified host view"):
            update_integrity(self.temp, before)

    def test_detached_integrity_covers_every_changed_script_and_only_its_host_pages(self):
        expected = {"view.js", "navigation.js", "changes.js", "native.js"}
        self.assertEqual(expected, {script.name for script in VIEW_SCRIPTS})
        (self.temp / VIEW_SCRIPT.parent).mkdir(parents=True)
        (self.temp / VIEW_JSP).mkdir(parents=True)
        for script, names in VIEW_SCRIPTS.items():
            with self.subTest(script=script.name):
                path = self.temp / script
                path.write_bytes(b"original")
                before = integrity(path)
                path.write_bytes(b"patched")
                expected_pages = ("native.jsp",) if script.name == "native.js" else ("native.jsp", "specialized.jsp")
                self.assertEqual(expected_pages, names)
                pages = [self.temp / VIEW_JSP / name for name in names]
                version = b"?v=6" if script.name == "native.js" else b""
                url = b"/js/native-forms/" + script.name.encode() + version
                markup = b'<script src="' + url + b'" integrity="' + before + b'"></script>'
                for page in pages:
                    page.write_bytes(markup)
                pages[-1].write_bytes(markup * 2)
                with self.assertRaisesRegex(ValueError, "Unverified host view"):
                    update_integrity(self.temp, before, script)
                pages[-1].write_bytes(markup)
                for page in pages:
                    self.assertEqual(markup, regular(page))
                update_integrity(self.temp, before, script)
                for page in pages:
                    self.assertEqual(markup.replace(before, integrity(path)), regular(page))

    def test_versioned_editor_scripts_reject_stale_urls_and_pins(self):
        (self.temp / VIEW_SCRIPT.parent).mkdir(parents=True)
        (self.temp / VIEW_JSP).mkdir(parents=True)
        native = VIEW_SCRIPT.parent / "native.js"
        tools = VIEW_SCRIPT.parent / "tools.js"
        (self.temp / native).write_bytes(b"editor")
        (self.temp / tools).write_bytes(b"tools")
        before = integrity(self.temp / native)
        shared = integrity(self.temp / tools)
        (self.temp / native).write_bytes(b"detached editor")
        editor = b'<script src="/js/native-forms/native.js?v=6" integrity="' + before + b'"></script>'
        common = b'<script src="/js/native-forms/tools.js?v=3" integrity="' + shared + b'"></script>'
        page = self.temp / VIEW_JSP / "native.jsp"
        other = self.temp / VIEW_JSP / "specialized.jsp"
        page.write_bytes(common + editor)
        other.write_bytes(common)
        verify_shared_tools(self.temp)
        for invalid in self.invalid_references(common, b"?v=3", shared, before):
            with self.subTest(tools=invalid):
                other.write_bytes(invalid)
                with self.assertRaisesRegex(ValueError, "Unverified host view"):
                    verify_shared_tools(self.temp)
        other.write_bytes(common)
        for invalid in self.invalid_references(editor, b"?v=6", before, shared):
            with self.subTest(native=invalid):
                page.write_bytes(common + invalid)
                with self.assertRaisesRegex(ValueError, "Unverified host view"):
                    update_integrity(self.temp, before, native)
                self.assertEqual(common + invalid, regular(page))
        page.write_bytes(common + editor)
        update_integrity(self.temp, before, native)
        self.assertEqual(common + editor.replace(before, integrity(self.temp / native)), regular(page))
        verify_shared_tools(self.temp)
        self.assertEqual(common, regular(other))

    @staticmethod
    def invalid_references(script, version, pin, other_pin):
        unversioned = script.replace(version, b"")
        yield unversioned
        yield script + unversioned
        for wrong in (b"?v=1", b"?v=2", b"?v=3", b"?v=4", b"?v=5", b"?v=6", b"?v=7"):
            if wrong != version:
                yield script.replace(version, wrong)
        yield script.replace(version, version + b"&extra")
        yield script.replace(pin, other_pin)
        yield script.replace(b"sha384-", b"sha256-")

    def test_source_inventories_are_disjoint_where_storage_differs(self):
        build = KIT / "overlay"
        logical = schema(regular(build / CONTRACT))
        source = PROFILES["oscar-bc"].columns(build)
        self.assertEqual(813, len(source))
        self.assertEqual(525, len(logical.keys() & source.keys()))
        self.assertEqual(702, len(logical.keys() - source.keys()))
        extra = source.keys() - logical.keys()
        self.assertEqual(288, len(extra))
        self.assertEqual({("tinyint(1)", True)}, {source[key] for key in extra})
        self.assertEqual(279, sum(key.endswith("No") for key in extra))
        for key in extra:
            if key.endswith("No"):
                self.assertIn(key[:-2] + "Ok", logical.keys() & source.keys())
        with self.assertRaisesRegex(ValueError, "Unknown physical"):
            schema(regular(build / BC_CONTRACT) + b" ", BC_SCHEMA)

    def test_unreviewed_storage_inventory_refused_even_when_it_claims_authority(self):
        with self.assertRaisesRegex(ValueError, "Unreviewed physical inventory"):
            verify_inventory(json.dumps({"id": "rourke-2009", "authorizesWrites": True}))

    def test_latest_bc_revision_reproduces_the_four_state_oscar_save_regression(self):
        logical = schema(regular(KIT / "overlay" / CONTRACT))
        source = PROFILES["oscar-bc"].columns(KIT / "overlay")
        last = list(source_rows(source, logical))[-1]
        self.assertIn("`ID` = '734017'", last)
        extra = sorted(source.keys() - logical.keys())
        self.assertEqual(288, len(extra))
        for index, key in enumerate(extra):
            value = ("NULL", "'0'", "'1'", "'7'")[index % 4]
            self.assertIn(f"`{key}` = {value},", last)

    def test_rehearsal_scripts_refuse_unknown_sources_before_rename(self):
        build = self.temp / "application"
        for contract in (CONTRACT, BC_CONTRACT):
            (build / contract).parent.mkdir(parents=True, exist_ok=True)
            (build / contract).write_bytes(regular(KIT / "overlay" / contract))
        self.assertEqual({"carlos-on", "carlos-bc", "oscar-on", "oscar-bc"}, PROFILES.keys())
        for name, profile in PROFILES.items():
            with self.subTest(profile=name):
                rehearsal(self.temp, name, PILOT)
                install = (self.temp / "install-history.sql").read_text()
                seed = (self.temp / "seed-history.sql").read_text()
                self.assertEqual(3, seed.count("INSERT INTO formRourke2009 SET"))
                self.assertNotIn("RENAME TABLE", seed)
                before, ddl = install.split("RENAME TABLE formRourke2009 TO formRourke2009_archive;")
                self.assertIn("carlos_rourke_rehearsal", before)
                self.assertIn(profile.digest(profile.columns(build)), before)
                self.assertIn("ENGINE='" + profile.engine + "'", before)
                self.assertIn("SIGNAL SQLSTATE '45000'", before)
                self.assertEqual(13, ddl.count("CREATE TRIGGER"))
                self.assertEqual(4, ddl.count("FOREIGN KEY(ID)"))
                self.assertEqual(1227, ddl.count("NOT (BINARY CONVERT(v."))
                self.assertEqual(702 if profile.bc_flags else 0, ddl.count("NULL AS"))
                self.assertIn("'" + profile.origin + "',s.security_no", ddl)
                self.assertLess(ddl.index("INSERT INTO native_form_ledger"), ddl.index("SET phase='READY'"))
                self.assertIn("ROLLBACK; RESIGNAL", ddl)
                self.assertIn(PILOT, ddl)
                if profile.origin == "OSCAR19":
                    captured = (self.temp / "install-captured.sql").read_text()
                    self.assertIn("AUTO_INCREMENT=3", captured)
                    self.assertIn("archive_max=2 AND archive_rows=2", captured)
                    self.assertNotIn("INSERT INTO formRourke2009 SET", captured)
        with self.assertRaisesRegex(ValueError, "Invalid rehearsal release"):
            rehearsal(self.temp, "oscar-bc", "changed")

    def test_synthetic_ontario_source(self):
        fixture = synthetic(schema(regular(KIT / "overlay" / CONTRACT)))
        self.assertEqual(1227, len(fixture))
        self.assertEqual("Routine delivery", fixture["c_birthRemarks"])
        self.assertIsNone(fixture["c_famHistory"])
        self.assertEqual("", fixture["p1_pConcern1w"])
        self.assertEqual("1", fixture["p1_breastFeeding1wNotDiscussed"])

    def test_sequence_is_checked_before_rename_and_preserved_before_publishing(self):
        build = self.temp / "application"
        for contract in (CONTRACT, BC_CONTRACT):
            (build / contract).parent.mkdir(parents=True, exist_ok=True)
            (build / contract).write_bytes(regular(KIT / "overlay" / contract))
        fixture(self.temp, PILOT)
        rehearsal(self.temp, "oscar-bc", PILOT)
        boundaries = {"fixture": 734002, "install-captured": 3, "install-history": 734018, "install-empty": 1}
        for name, floor in boundaries.items():
            with self.subTest(script=name):
                sql = (self.temp / (name + ".sql")).read_text()
                before, after = sql.split("RENAME TABLE formRourke2009 TO formRourke2009_archive;")
                self.assertIn("SET @pilot_source_next", before)
                self.assertIn("@pilot_source_next IS NULL", before)
                self.assertIn("@pilot_source_next NOT BETWEEN 1 AND 2147483647", before)
                self.assertIn("@pilot_source_next <= (SELECT COALESCE(MAX(ID),0)", before)
                self.assertIn("COALESCE(MAX(ID),0), COUNT(*), 'PREPARING'", after)
                self.assertIn(f"GREATEST(@pilot_source_next, {floor})", after)
                self.assertIn("ALTER TABLE native_rourke2009 AUTO_INCREMENT=", after)
                self.assertLess(after.index("Revision sequence was not preserved"), after.index("SET phase='READY'"))
                if name == "install-empty":
                    self.assertIn("(SELECT COUNT(*) FROM formRourke2009) <> 0", before)
                    self.assertIn("archive_max=0 AND archive_rows=0", after)
                    self.assertNotIn("INSERT INTO formRourke2009 SET", sql)

    def test_invalid_partition_boundary_is_refused(self):
        for boundary in (None, 0, -1, True, 2147483648, "3"):
            with self.subTest(boundary=boundary):
                with self.assertRaisesRegex(ValueError, "Invalid revision boundary"):
                    partitions({}, {}, boundary)


if __name__ == "__main__":
    unittest.main()
