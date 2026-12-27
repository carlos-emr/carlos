# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
from contextlib import redirect_stdout
from io import StringIO
import json
import tempfile
from pathlib import Path
import unittest
from zipfile import BadZipFile, ZipFile

from providers import EXPECTED, RETIRED, check_release, inventory, replacement_ready


class ProviderInventoryTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        self.api = self.jar("runtime.jar", *EXPECTED)

    def jar(self, name, *entries):
        path = self.root / name
        with ZipFile(path, "w") as archive:
            for entry in entries:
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
        for package in RETIRED:
            for prefix in ("", "META-INF/versions/25/"):
                hidden = self.jar("other.jar", prefix + package + "ServiceImpl.class")
                self.assertFalse(replacement_ready(inventory([self.api, hidden])))
        duplicate = self.jar("duplicate.jar", EXPECTED[0])
        self.assertFalse(replacement_ready(inventory([self.api, duplicate])))

    def test_release_gate_checks_lock_test_and_war_independently(self):
        web = self.root / "WEB-INF"
        (web / "classes").mkdir(parents=True)
        (web / "lib").mkdir()
        (web / "lib/api.jar").write_bytes(self.api.read_bytes())
        for folder in ("classes", "test-classes"):
            (self.root / "target" / folder).mkdir(parents=True)
        cp = self.root / "test.cp"
        cp.write_text(str(self.api))
        lock = self.root / "dependencies-lock.json"
        for coords in (("wsdl4j", "wsdl4j", "1.6.3"), ("org.glassfish.ha", "ha-api", "3.1.13")):
            lock.write_text(json.dumps({"dependencies": [{
                "groupId": coords[0], "artifactId": coords[1], "version": coords[2], "scope": "compile",
            }]}))
            with redirect_stdout(StringIO()):
                with self.assertRaisesRegex(SystemExit, "Retired service dependency"):
                    check_release(cp, web, lock, self.root / "target")
        with redirect_stdout(StringIO()):
            lock.write_text('{"dependencies":[]}')
            check_release(cp, web, lock, self.root / "target")
            duplicate = self.root / "target/test-classes/javax/wsdl/Part.class"
            duplicate.parent.mkdir(parents=True)
            duplicate.touch()
            with self.assertRaisesRegex(SystemExit, "Unexpected service providers"):
                check_release(cp, web, lock, self.root / "target")
            duplicate.unlink()
            extra = self.jar("WEB-INF/lib/extra.jar", "com/ibm/wsdl/DefinitionImpl.class")
            with self.assertRaisesRegex(SystemExit, "Unexpected service providers"):
                check_release(cp, web, lock, self.root / "target")
            extra.unlink()
            self.jar("WEB-INF/lib/ha.jar", "org/glassfish/ha/store/api/BackingStoreException.class")
            with self.assertRaisesRegex(SystemExit, "Unexpected service providers"):
                check_release(cp, web, lock, self.root / "target")

    def test_corrupt_jar_is_an_error(self):
        self.api.write_bytes(b"invalid")
        with self.assertRaises(BadZipFile):
            inventory([self.api])


if __name__ == "__main__":
    unittest.main()
