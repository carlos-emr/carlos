# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Unit tests for scripts/ci/check_service_war.py."""
from io import BytesIO
from pathlib import Path
import tempfile
import unittest
from zipfile import ZipFile

import check_service_war


def _jar_bytes(*entries: str) -> bytes:
    buf = BytesIO()
    with ZipFile(buf, "w") as jar:
        for entry in entries:
            jar.writestr(entry, b"fixture")
    return buf.getvalue()


class CheckServiceWarTest(unittest.TestCase):
    def _build_war(
        self,
        directory: str,
        extra_jars: dict[str, tuple[str, ...]] | None = None,
        extra_classes: tuple[str, ...] | None = None,
    ) -> Path:
        war_path = Path(directory) / "carlos.war"
        archive = check_service_war.ROOT / "archive/config/MCEDT-WSDL-SNAPSHOT"
        with ZipFile(war_path, "w") as war:
            war.writestr("WEB-INF/lib/metro-spring-webmvc.jar", _jar_bytes(*check_service_war.REQUIRED))
            for name, entries in (extra_jars or {}).items():
                war.writestr(f"WEB-INF/lib/{name}", _jar_bytes(*entries))
            for cls in (extra_classes or ()):
                war.writestr(f"WEB-INF/classes/{cls}", b"fixture")
            for service in ("edt", "hcv"):
                for snapshot in sorted((archive / service).iterdir()):
                    if snapshot.suffix in {".wsdl", ".xsd"}:
                        entry = "WEB-INF/classes/META-INF/ontario/" + snapshot.relative_to(archive).as_posix()
                        war.writestr(entry, snapshot.read_bytes())
        return war_path

    def test_accepts_war_with_metro_spring_webmvc_and_ontario_contracts(self):
        with tempfile.TemporaryDirectory() as directory:
            check_service_war.check(self._build_war(directory))

    def test_rejects_ha_api_jar_and_repackaged_glassfish_ha_classes(self):
        cases = (
            ({"ha-api-3.1.13.jar": ("org/example/Empty.class",)}, (), "Retired service library"),
            ({"jersey-server-3.1.12.jar": ("org/example/Empty.class",)}, (), "Retired service library"),
            ({"repackaged.jar": ("org/glassfish/ha/store/api/BackingStoreException.class",)}, (),
             "retired service classes"),
            ({"repackaged.jar": ("org/glassfish/jersey/servlet/ServletContainer.class",)}, (),
             "retired service classes"),
            ({"repackaged.jar": ("META-INF/versions/25/org/glassfish/ha/store/api/BackingStore.class",)}, (),
             "retired service classes"),
            ({}, ("org/glassfish/ha/store/api/BackingStoreException.class",), "retired service classes"),
        )
        for extra_jars, extra_classes, expected in cases:
            with (
                self.subTest(expected=expected, extra_jars=extra_jars, extra_classes=extra_classes),
                tempfile.TemporaryDirectory() as directory,
            ):
                war = self._build_war(directory, extra_jars=extra_jars, extra_classes=extra_classes)
                with self.assertRaisesRegex(ValueError, expected):
                    check_service_war.check(war)


if __name__ == "__main__":
    unittest.main()
