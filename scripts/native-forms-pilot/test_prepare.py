# Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
# SPDX-License-Identifier: AGPL-3.0-only
"""Local refusal and fixture checks. No CARLOS checkout or database required."""

from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from fixture import CONTRACT, schema, synthetic
from prepare import KIT, PATCH, digest, new_tree, pinned_data, regular


class PilotPreparationTest(unittest.TestCase):
    def setUp(self):
        temporary = TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.temp = Path(temporary.name).resolve()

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
