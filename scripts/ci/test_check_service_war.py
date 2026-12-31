# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Unit tests for scripts/ci/check_service_war.py."""
from hashlib import sha256
from io import BytesIO
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
from zipfile import ZipFile

import check_service_war


def _jar_bytes(*entries: str) -> bytes:
    buf = BytesIO()
    with ZipFile(buf, "w") as jar:
        for entry in entries:
            if entry in check_service_war.MAIL_DESCRIPTORS:
                jar.writestr(entry, "\n".join(check_service_war.MAIL_DESCRIPTORS[entry]))
            else:
                jar.writestr(entry, check_service_war.STAX_SERVICES.get(entry, "fixture"))
    return buf.getvalue()


class CheckServiceWarTest(unittest.TestCase):
    def _build_war(
        self,
        directory: str,
        extra_jars: dict[str, tuple[str, ...]] | None = None,
        extra_classes: tuple[str, ...] | None = None,
        omit: str | None = None,
    ) -> Path:
        war_path = Path(directory) / "carlos.war"
        with ZipFile(war_path, "w") as war:
            war.writestr("WEB-INF/lib/spring-webmvc.jar", _jar_bytes(*(check_service_war.REQUIRED - {omit})))
            for name, entries in (extra_jars or {}).items():
                war.writestr(f"WEB-INF/lib/{name}", _jar_bytes(*entries))
            for cls in (extra_classes or ()):
                war.writestr(f"WEB-INF/classes/{cls}", b"fixture")
        return war_path

    def test_rejects_form_lists_in_classes_or_a_library(self):
        with tempfile.TemporaryDirectory() as directory:
            name = "oscar/form/dataFiles/mhReferral/PsychiatricSymptoms.txt"
            for options in (dict(extra_classes=(name,)), dict(extra_jars={"legacy.jar": (name,)})):
                with self.assertRaisesRegex(ValueError, "Retired form answer list"):
                    check_service_war.check(self._build_war(directory, **options))

    def test_historical_ontario_snapshot_is_absent_from_the_checkout(self):
        snapshot = check_service_war.ROOT / "archive/config/MCEDT-WSDL-SNAPSHOT"
        self.assertFalse(any(path.is_file() for path in snapshot.rglob("*")))

    def test_accepts_published_services_without_ontario_contracts(self):
        with tempfile.TemporaryDirectory() as directory:
            check_service_war.check(self._build_war(directory, extra_classes=(
                "wsdl/published/BookingService.wsdl",
                "ca/ontario/health/edt/EDTService.class",
                "ca/ontario/health/hcv/HCValidationService.class",
            )))

    def test_rejects_ontario_contracts_and_test_schemas_in_war_or_dependency(self):
        for name in ("META-INF/ontario/hcv/other.wsdl", "ebs/fixture/edt.xsd",
                     "elsewhere/EDTService_2021-11-05.wsdl", "HCValidationService.xsd4.xsd"):
            with self.subTest(name=name), tempfile.TemporaryDirectory() as directory:
                with self.assertRaisesRegex(ValueError, "Ontario contract"):
                    check_service_war.check(self._build_war(directory, extra_classes=(name,)))
                with self.assertRaisesRegex(ValueError, "Ontario contract.*repackaged.jar"):
                    check_service_war.check(self._build_war(directory, {"repackaged.jar": (name,)}))

    def test_rejects_renamed_contract_in_public_web_resources_by_digest(self):
        with tempfile.TemporaryDirectory() as directory:
            war = self._build_war(directory)
            data = b"<synthetic/>"
            with ZipFile(war, "a") as archive:
                archive.writestr("public/renamed.xml", data)
            pins = {"original.xsd": sha256(data).hexdigest()}
            with patch.object(check_service_war, "_ontario_contracts", return_value=pins):
                with self.assertRaisesRegex(ValueError, "Ontario contract.*public/renamed.xml"):
                    check_service_war.check(war)

    def test_debian_checks_the_selected_war_after_both_source_and_prebuilt_branches(self):
        rules = (check_service_war.ROOT / "debian/rules").read_text()
        build = rules.split("override_dh_auto_build:", 1)[1].split("\noverride_", 1)[0]
        selection = build.split('if [ -n "$$CARLOS_WAR" ]; then', 1)[1]
        branches, after = selection.split("\n\tfi\n", 1)
        self.assertIn('cp -f "$$CARLOS_WAR" $(BUILDDIR)/carlos.war', branches)
        self.assertIn("cp -f target/carlos-*.war $(BUILDDIR)/carlos.war", branches)
        check = "\tpython3 -B $(CURDIR)/scripts/ci/check_service_war.py $(BUILDDIR)/carlos.war"
        self.assertIn(check, after.split("$(CURDIR)/debian/build-flyway-runner.sh", 1)[0].splitlines())

    def test_requires_one_mail_api_and_only_carlos_providers(self):
        with tempfile.TemporaryDirectory() as directory:
            for marker in (*check_service_war.MAIL_CLASSES, *check_service_war.MAIL_DESCRIPTORS):
                with self.subTest(marker=marker):
                    with self.assertRaisesRegex(ValueError, "Missing service classes"):
                        check_service_war.check(self._build_war(directory, omit=marker))
                    with self.assertRaisesRegex(ValueError, "Duplicate mail|Unexpected mail"):
                        check_service_war.check(self._build_war(directory, {"copy.jar": (marker,)}))
            for name in ("angus-mail", "jakarta.mail-api", "geronimo-mail_2.1_provider", "geronimo-mail_2.1_mail"):
                with self.assertRaisesRegex(ValueError, "Retired service library"):
                    check_service_war.check(self._build_war(directory, {name + "-1.jar": ()}))
            check_service_war.check(self._build_war(directory, {"angus-activation-2.0.3.jar": ()}))
            with self.assertRaisesRegex(ValueError, "Competing mail provider"):
                check_service_war.check(self._build_war(directory, {"other.jar": ("META-INF/javamail.default.providers",)}))

    def test_requires_spring_mvc_dispatcher(self):
        with tempfile.TemporaryDirectory() as directory:
            war = self._build_war(directory, omit="org/springframework/web/servlet/DispatcherServlet.class")
            with self.assertRaisesRegex(ValueError, "Missing service classes.*DispatcherServlet"):
                check_service_war.check(war)

    def test_requires_exactly_one_provider_and_api(self):
        for marker in (*check_service_war.STAX_CLASSES, *check_service_war.STAX_SERVICES):
            with self.subTest(marker=marker), tempfile.TemporaryDirectory() as directory:
                with self.assertRaisesRegex(ValueError, "Missing service classes"):
                    check_service_war.check(self._build_war(directory, omit=marker))
                with self.assertRaisesRegex(ValueError, "Duplicate StAX provider"):
                    check_service_war.check(self._build_war(directory, {"copy.jar": (marker,)}))

    def test_rejects_stale_discovery_even_without_the_implementation(self):
        with tempfile.TemporaryDirectory() as directory:
            war = self._build_war(directory)
            with ZipFile(war, "a") as archive:
                archive.writestr("WEB-INF/classes/META-INF/services/javax.xml.stream.XMLInputFactory",
                                 "# stale\n com.ctc.wstx.stax.WstxInputFactory # provider\n")
            with self.assertRaisesRegex(ValueError, "Stale Woodstox registration"):
                check_service_war.check(war)

    def test_rejects_retired_jars_and_repackaged_classes(self):
        cases = (
            ({"woodstox-core-7.2.0.jar": ("org/example/Empty.class",)}, (), "Retired service library"),
            ({"renamed.jar": ("META-INF/versions/25/com/ctc/wstx/X.class",)}, (), "retired service classes"),
            ({}, ("com/ctc/wstx/Reader.class",), "retired service classes"),
            ({"jaxws-rt-4.0.5.jar": ("org/example/Empty.class",)}, (), "Retired service library"),
            ({"repackaged.jar": ("META-INF/versions/25/com/sun/xml/ws/spi/ProviderImpl.class",)}, (),
             "retired service classes"),
            ({}, ("com/sun/xml/ws/transport/http/HttpAdapter.class",), "retired service classes"),
            ({"ha-api-3.1.13.jar": ("org/example/Empty.class",)}, (), "Retired service library"),
            ({"jersey-server-3.1.12.jar": ("org/example/Empty.class",)}, (), "Retired service library"),
            ({"javax.ws.rs-api-2.1.1.jar": ("org/example/Empty.class",)}, (), "Retired service library"),
            ({"repackaged.jar": ("META-INF/versions/25/javax/ws/rs/Path.class",)}, (), "retired service classes"),
            ({}, ("jakarta/ws/rs/Path.class",), "retired service classes"),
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
