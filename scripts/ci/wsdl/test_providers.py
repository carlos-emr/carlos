# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
from contextlib import redirect_stdout
from io import StringIO
import json
import os
import tempfile
from pathlib import Path
import unittest
from zipfile import BadZipFile, ZipFile

from providers import (EXPECTED, METRO, MODEL_PROVIDER, RETIRED, STAX_CLASSES, STAX_SERVICES,
                       check_release, inventory, replacement_ready)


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
                archive.writestr(entry, STAX_SERVICES.get(entry, "fixture"))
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

    def test_requires_single_stax_provider_and_api(self):
        for marker in (*STAX_CLASSES, *STAX_SERVICES):
            with self.subTest(marker=marker):
                duplicate = self.jar("duplicate.jar", marker)
                self.assertFalse(replacement_ready(inventory([self.api, duplicate])))
                missing = self.jar("missing.jar", *(set(EXPECTED) - {marker}))
                self.assertFalse(replacement_ready(inventory([missing])))

    def test_rejects_stale_service_discovery(self):
        service = self.root / "classes/META-INF/services/javax.xml.stream.XMLOutputFactory"
        service.parent.mkdir(parents=True)
        service.write_text("com.ctc.wstx.stax.WstxOutputFactory")
        with self.assertRaisesRegex(ValueError, "Stale Woodstox registration"):
            inventory([self.root / "classes"])
        service.write_text("example.OtherFactory")
        with self.assertRaisesRegex(ValueError, "Unexpected StAX registration"):
            inventory([self.root / "classes"])

    def test_metro_only_allowed_as_a_single_test_provider(self):
        oracle = self.jar("oracle.jar", MODEL_PROVIDER)
        renamed = self.jar("renamed.jar", "META-INF/versions/25/" + METRO + "transport/http/HttpAdapter.class")
        self.assertFalse(replacement_ready(inventory([self.api]), test=True))
        self.assertTrue(replacement_ready(inventory([self.api, oracle]), test=True))
        self.assertFalse(replacement_ready(inventory([self.api, oracle, renamed]), test=True))
        for jar in (oracle, renamed):
            self.assertFalse(replacement_ready(inventory([self.api, jar])))

    def test_release_gate_checks_lock_test_and_war_independently(self):
        web = self.root / "WEB-INF"
        (web / "classes").mkdir(parents=True)
        (web / "lib").mkdir()
        (web / "lib/api.jar").write_bytes(self.api.read_bytes())
        for folder in ("classes", "test-classes"):
            (self.root / "target" / folder).mkdir(parents=True)
        cp = self.root / "test.cp"
        cp.write_text(os.pathsep.join([str(self.api), str(self.jar("oracle.jar", MODEL_PROVIDER))]))
        lock = self.root / "dependencies-lock.json"
        for coords in (("wsdl4j", "wsdl4j", "1.6.3"), ("org.glassfish.ha", "ha-api", "3.1.13"),
                       ("com.fasterxml.woodstox", "woodstox-core", "7.2.0"),
                       ("javax.ws.rs", "javax.ws.rs-api", "2.1.1"), ("jakarta.ws.rs", "jakarta.ws.rs-api", "3.1.0"),
                       ("com.sun.xml.ws", "jaxws-rt", "4.0.5")):
            lock.write_text(json.dumps({"dependencies": [{
                "groupId": coords[0], "artifactId": coords[1], "version": coords[2], "scope": "compile",
            }]}))
            with redirect_stdout(StringIO()), self.assertRaisesRegex(SystemExit, "Retired service dependency"):
                check_release(cp, web, lock, self.root / "target")
        with redirect_stdout(StringIO()):
            lock.write_text(json.dumps({"dependencies": [{
                "groupId": "com.sun.xml.ws", "artifactId": "jaxws-rt", "scope": "test",
            }]}))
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
