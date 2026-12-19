# Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
# SPDX-License-Identifier: AGPL-3.0-only
"""Local refusal and fixture checks. No CARLOS checkout or database required."""

from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

from fixture import CONTRACT, schema, synthetic
from prepare import KIT, PATCH, copy_build_inputs, digest, new_tree, pinned_data, regular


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

    def test_synthetic_ontario_source(self):
        fixture = synthetic(schema(regular(KIT / "overlay" / CONTRACT)))
        self.assertEqual(1227, len(fixture))
        self.assertEqual("Routine delivery", fixture["c_birthRemarks"])
        self.assertIsNone(fixture["c_famHistory"])
        self.assertEqual("", fixture["p1_pConcern1w"])
        self.assertEqual("1", fixture["p1_breastFeeding1wNotDiscussed"])


if __name__ == "__main__":
    unittest.main()
