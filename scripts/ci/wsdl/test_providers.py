# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
import tempfile
from pathlib import Path
import unittest
from zipfile import BadZipFile, ZipFile

from providers import inventory, replacement_ready


class ProviderInventoryTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        self.api = self.jar("api.jar", "javax/wsdl/Definition.class")

    def jar(self, name, entry):
        path = self.root / name
        with ZipFile(path, "w") as archive:
            archive.writestr(entry, b"fixture")
        return path

    def test_requires_one_owner_including_loose_classes(self):
        classes = self.root / "classes"
        duplicate = classes / "javax/wsdl/Message.class"
        duplicate.parent.mkdir(parents=True)
        duplicate.touch()
        self.assertTrue(replacement_ready(inventory([self.api])))
        self.assertFalse(replacement_ready(inventory([])))
        self.assertFalse(replacement_ready(inventory([classes])))
        self.assertFalse(replacement_ready(inventory([self.api, classes])))

    def test_detects_repackaged_and_multi_release_classes(self):
        for prefix in ("", "META-INF/versions/25/"):
            hidden = self.jar("other.jar", prefix + "com/ibm/wsdl/ServiceImpl.class")
            self.assertFalse(replacement_ready(inventory([self.api, hidden])))

    def test_corrupt_jar_is_an_error(self):
        self.api.write_bytes(b"invalid")
        with self.assertRaises(BadZipFile):
            inventory([self.api])


if __name__ == "__main__":
    unittest.main()
