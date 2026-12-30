# Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
# SPDX-License-Identifier: AGPL-3.0-or-later
#
# This program is free software: you can redistribute it and/or modify
# it under the terms of the GNU Affero General Public License as
# published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
#
# This program is distributed in the hope that it will be useful,
# but WITHOUT ANY WARRANTY; without even the implied warranty of
# MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
# GNU Affero General Public License for more details.
#
# You should have received a copy of the GNU Affero General Public License
# along with this program. If not, see <https://www.gnu.org/licenses/>.
#
# CARLOS EMR Project
# https://github.com/carlos-emr/carlos
"""Exercise the installed setup script in a temporary file tree without root privileges."""
import contextlib
import io
import os
import runpy
import subprocess
import tempfile
import unittest
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import patch


HELPER = Path(__file__).resolve().parents[1] / "bin" / "carlos-emr-cds-setup"


class TestCdsExportSetup(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.root = Path(folder.name)
        self.root.chmod(0o750)
        self.config = self.root / "etc"
        self.state = self.root / "state"
        self.config.mkdir()
        self.config.chmod(0o750)
        self.props = self.config / "carlos.properties"
        self.props.write_bytes(b"# Synthetic configuration\n")
        self.props.chmod(0o640)
        self.keys = self.config / "cds-export-keys"
        (self.config / "carlos-emr.env").write_text("CARLOS_TZ='America/Vancouver'\n")
        self.configure = runpy.run_path(str(HELPER))["configure"]
        self.configure.__globals__.update(CONFIG=self.config, STATE=self.state)
        self.writable = ""
        self.blocked = set()

    def run_setup(self, repair, expected=0):
        # Simulate system ownership only. Exercise the actual file, mode, link and content checks.
        original = Path.lstat

        def metadata(path):
            st = original(path)
            values = list(st)
            if path in self.root.parents:
                values[0] &= ~0o022
            values[4] = 12345 if path.parent == self.state or self.state / "custom" in path.parents else 0
            values[5] = 23456
            return os.stat_result(values)

        def service_access(path, uid, gid, mode):
            def permits(item, required):
                info = metadata(item)
                shift = 6 if info.st_uid == uid else 3 if info.st_gid == gid else 0
                return item not in self.blocked and (info.st_mode >> shift) & required == required

            return permits(path, mode) and all(permits(item, os.X_OK) for item in path.parents
                                               if item.is_relative_to(self.root))

        output = io.StringIO()
        with patch.object(Path, "lstat", metadata), patch("os.chown"), patch("os.fchown"), \
                patch.dict(self.configure.__globals__, service_access=service_access), \
                patch("subprocess.run", return_value=SimpleNamespace(stdout=self.writable)), \
                patch("pwd.getpwnam", return_value=SimpleNamespace(pw_uid=12345, pw_gid=23456)), \
                contextlib.redirect_stdout(output):
            self.assertEqual(self.configure(repair), expected, output.getvalue())
        return output.getvalue()

    def test_status_only_reports_missing_setup(self):
        before = self.props.read_bytes()
        report = self.run_setup(False, 2)
        self.assertIn("CDS_SETUP_STATE", report)
        self.assertIn("CDS_SETUP_MISSING cds.export.clinicalZone", report)
        self.assertFalse(self.state.exists())
        self.assertFalse(self.keys.exists())
        self.assertEqual(before, self.props.read_bytes())

    def test_repair_is_idempotent_and_uses_the_clinic_zone(self):
        self.run_setup(True)
        original = self.props.read_bytes()
        self.assertIn(b"cds.export.clinicalZone=America/Vancouver", original)
        self.assertIn(b"cds.import.clinicalZone=America/Vancouver", original)
        for name in ("settings", "store", "import", "selection"):
            self.assertEqual((self.state / name).stat().st_mode & 0o777, 0o700)
        files = [self.keys / name for name in ("local.key", "delivery.hmac")]
        keys = [path.read_bytes() for path in files]
        self.assertTrue(all(len(key) == 32 for key in keys))
        self.assertTrue(all(path.stat().st_mode & 0o777 == 0o640 for path in files))
        self.assertTrue(keys[0] != keys[1])
        self.run_setup(True)
        self.assertIn("CDS_SETUP_READY", self.run_setup(False))
        self.assertTrue(keys == [path.read_bytes() for path in files])
        self.assertEqual(original, self.props.read_bytes())

    def test_lost_delivery_and_staging_keys_are_reported_separately_and_never_replaced(self):
        self.run_setup(True)
        for name, reason in (("delivery.hmac", "CDS_SETUP_RESTORE_DELIVERY_KEY"),
                             ("local.key", "CDS_SETUP_RESTORE_KEY")):
            file = self.keys / name
            saved = file.with_suffix(".backup")
            file.rename(saved)
            self.assertEqual(self.run_setup(False, 2).strip(), reason)
            self.assertEqual(self.run_setup(True, 2).strip(), reason)
            self.assertFalse(file.exists())
            saved.rename(file)

    def test_file_policy_site_keeps_existing_configuration(self):
        self.props.write_text("cds.export.clinicalZone=America/Toronto\ncds.export.enabled=true\n")
        self.run_setup(True)
        self.assertFalse((self.keys / "delivery.hmac").exists())
        self.assertFalse((self.state / "settings").exists())
        original = self.props.read_bytes()
        self.assertNotIn(b"settingsRoot", original)
        self.assertNotIn(b"Vancouver", original)
        self.run_setup(True)
        self.assertEqual(original, self.props.read_bytes())

    def test_escaped_zone_and_continuation_supply_the_same_clinic_zone_without_rewriting(self):
        original = (b"! keep operator settings\r\nother=unchanged\\:value\r\n"
                    b"cds.import.clinicalZone=America/Vancouver\r\n"
                    b"\tcds.import.clinicalZone : America\\u002fTor\\\r\n \fonto\r\n")
        self.props.write_bytes(original)
        self.assertIn("CDS_SETUP_MISSING cds.export.clinicalZone", self.run_setup(False, 2))
        self.assertEqual(original, self.props.read_bytes())
        self.run_setup(True)
        configured = self.props.read_bytes()
        self.assertTrue(configured.startswith(original))
        self.assertIn(b"\ncds.export.clinicalZone=America/Toronto\n", configured)
        for repair in (False, True):
            self.assertEqual(self.run_setup(repair).strip(), "CDS_SETUP_READY")
            self.assertEqual(configured, self.props.read_bytes())

    def test_decoded_roots_and_identifiers_select_the_existing_paths(self):
        self.run_setup(True)
        # A literal backslash, a supplementary character and a trailing space are part of this name.
        selection = self.state / "test\\folder \U0001f4c1 "
        selection.mkdir(mode=0o700)
        text = self.props.read_text().replace(str(self.state / "selection"),
                                             str(self.state) + r"/test\\folder\ \uD83D\uDCC1\ ")
        text = text.replace(str(self.root), str(self.root).replace("/", r"\u002F"))
        text = text.replace("America/Vancouver", r"America\/Vancouver")
        text = text.replace("=local\n", r"=loc\u0061l" + "\n")
        self.props.write_text(text)
        for repair in (False, True):
            self.assertEqual(self.run_setup(repair).strip(), "CDS_SETUP_READY")
            self.assertEqual(text, self.props.read_text())

    def assert_refused_before_provisioning(self, text, diagnostic):
        original = text.encode("latin1")
        self.props.write_bytes(original)
        for repair in (False, True):
            report = self.run_setup(repair, 2)
            self.assertIn(diagnostic, report.splitlines())
            self.assertNotIn("SENTINEL", report)
            self.assertEqual(original, self.props.read_bytes())
            self.assertFalse(self.state.exists())
            self.assertFalse(self.keys.exists())
            self.assertFalse((self.config / "cds-export-policy").exists())

    def test_malformed_escapes_and_ambiguous_keys_refuse_both_operations(self):
        for setting in (r"cds.export.clinicalZone=America\u00ZZToronto",
                        r"cds.export.clinicalZone=America\uu002fToronto",
                        r"cds.export.policyRoot=/SENTINEL\u12",
                        r"cds.export.selectionRoot=/SENTINEL\uD800",
                        r"cds.export.settings\u0052oot=/SENTINEL",
                        "cds.export.clinicalZone=America/SENTINEL\\"):
            with self.subTest(setting=setting):
                self.assert_refused_before_provisioning(setting + "\n", "CDS_SETUP_PROPERTIES")

    def test_dot_components_in_any_root_are_rejected_before_path_normalization(self):
        roots = {"cds.export.store.local.root": self.state / "store",
                 "cds.export.selectionRoot": self.state / "selection",
                 "cds.import.stagingRoot": self.state / "import",
                 "cds.export.settingsRoot": self.state / "settings",
                 "cds.export.policyRoot": self.config / "cds-export-policy",
                 "cds.export.masterKeyRoot": self.keys}
        for key, path in roots.items():
            for component in (".", r"\u002e", ".."):
                with self.subTest(key=key, component=component):
                    self.assert_refused_before_provisioning(
                        f"{key}={path.parent}/{component}/{path.name}\n", "CDS_SETUP_DIRECTORY " + key)

    def test_active_custom_store_must_be_an_absolute_normalized_path_without_controls(self):
        key = "cds.export.store.archive.root"
        for path in ("", "SENTINEL", "/SENTINEL/.", r"/SENTINEL\u002f..", "/SENTINEL\f",
                     r"/SENTINEL\t", r"/SENTINEL\n", r"/SENTINEL\u0000", r"/SENTINEL\u007f",
                     r"/SENTINEL\u009F", "/" + "a" * 8192):
            with self.subTest(path=path[:32]):
                self.assert_refused_before_provisioning(
                    f"cds.export.store.active=archive\n{key}={path}\n", "CDS_SETUP_DIRECTORY " + key)

    def test_root_length_is_measured_in_java_utf16_units(self):
        root = self.configure.__globals__["configured_root"]
        longest = "/a" + "\U0001f4c1" * 4095
        self.assertEqual(root(longest), Path(longest))
        with self.assertRaises(ValueError):
            root(longest + "b")
        self.assertEqual(root("//var///lib/"), Path("/var/lib"))

    def test_service_ancestry_is_only_valid_for_existing_private_data(self):
        self.run_setup(True)
        custom = self.state / "custom"
        custom.mkdir(mode=0o700)
        store = custom / "records"
        store.mkdir(mode=0o700)
        self.writable = str(custom)
        self.props.write_text(self.props.read_text().replace(str(self.state / "store"), str(store)))
        self.run_setup(True)
        self.run_setup(False)
        custom.chmod(0o770)
        self.assertIn("CDS_SETUP_DIRECTORY cds.export.store.local.root", self.run_setup(False, 2))
        custom.chmod(0o700)
        self.props.write_text(self.props.read_text().replace(str(self.keys), str(custom / "keys")))
        self.assertIn("CDS_SETUP_DIRECTORY cds.export.masterKeyRoot", self.run_setup(True, 2))
        self.assertFalse((custom / "keys").exists())

    def test_root_only_ancestor_and_unreadable_keys_refuse_readiness(self):
        self.run_setup(True)
        private = self.root / "private"
        private.mkdir(mode=0o700)
        keys = private / "keys"
        self.keys.rename(keys)
        self.props.write_text(self.props.read_text().replace(str(self.keys), str(keys)))
        for repair in (False, True):
            self.assertIn("CDS_SETUP_ACCESS cds.export.masterKeyRoot", self.run_setup(repair, 2))
        private.chmod(0o750)
        self.run_setup(False)
        for name in ("local.key", "delivery.hmac"):
            self.blocked = {keys / name}
            self.assertIn("CDS_SETUP_ACCESS", self.run_setup(True, 2))
        self.blocked = {self.config / "cds-export-policy"}
        self.assertIn("CDS_SETUP_ACCESS cds.export.policyRoot", self.run_setup(False, 2))
        self.blocked = {self.props}
        self.assertIn("CDS_SETUP_ACCESS carlos.properties", self.run_setup(False, 2))

    def test_service_probe_drops_privileges_before_access_and_fails_closed(self):
        access = self.configure.__globals__["service_access"]
        key = Path("/etc/carlos-emr/cds-export-keys/local.key")
        for allowed in (True, False):
            events = []

            def check(path, mode):
                events.append((path, mode))
                return allowed

            with patch("os.fork", return_value=0), \
                    patch("os.initgroups", side_effect=lambda *args: events.append(args)), \
                    patch("os.setgid", side_effect=lambda gid: events.append(gid)), \
                    patch("os.setuid", side_effect=lambda uid: events.append(uid)), \
                    patch("os.access", side_effect=check), patch("os._exit", side_effect=SystemExit) as exit_child:
                with self.assertRaises(SystemExit):
                    access(key, 12345, 23456, os.R_OK)
                self.assertEqual([("carlos", 23456), 23456, 12345, (key, os.R_OK)], events)
                exit_child.assert_called_once_with(0 if allowed else 1)
        with patch("os.fork") as fork:
            for root in ("/tmp", "/var/tmp", "/root", "/home", "/run/user"):
                self.assertFalse(access(Path(root) / "settings", 12345, 23456, os.W_OK))
            fork.assert_not_called()

    def test_managed_properties_preserve_link_target_and_file_policy(self):
        target = self.root / "managed.properties"
        self.props.write_text("cds.export.clinicalZone=America/Toronto\n")
        self.props.rename(target)
        link = Path("..") / target.name
        self.props.symlink_to(link)
        before = target.stat()
        self.run_setup(True)
        self.assertEqual(self.props.readlink(), link)
        self.assertEqual(before.st_ino, target.stat().st_ino)
        self.assertEqual(before.st_mode, target.stat().st_mode)
        self.assertNotIn("settingsRoot", target.read_text())
        self.assertIn("cds.import.clinicalZone=America/Toronto", target.read_text())
        current = target.read_bytes()
        self.run_setup(True)
        self.run_setup(False)
        self.assertEqual(current, target.read_bytes())

    def test_refuse_untrusted_managed_properties_before_creating_any_defaults(self):
        parent = self.root / "external"
        parent.mkdir(mode=0o750)
        target = parent / "managed.properties"
        self.props.rename(target)
        self.props.symlink_to(target)
        original = target.read_bytes()
        for directory_mode, file_mode in [(0o770, 0o640), (0o750, 0o660), (0o700, 0o640)]:
            parent.chmod(directory_mode)
            target.chmod(file_mode)
            for repair in (True, False):
                self.run_setup(repair, 2)
                self.assertFalse(self.state.exists())
                self.assertFalse(self.keys.exists())
                self.assertEqual(self.props.readlink(), target)
                self.assertEqual(target.read_bytes(), original)

    def test_concurrent_edit_or_link_retarget_prevents_append(self):
        target = self.config / "managed.properties"
        self.props.rename(target)
        self.props.symlink_to(target)
        other = self.config / "other.properties"
        other.write_bytes(target.read_bytes())
        append = self.configure.__globals__["append_defaults"]

        def changed(*args):
            target.write_bytes(b"# Concurrent edit\n")
            append(*args)

        def replaced(*args):
            self.props.unlink()
            self.props.symlink_to(other)
            append(*args)

        with patch.dict(self.configure.__globals__, append_defaults=changed):
            self.assertIn("CDS_SETUP_PROPERTIES", self.run_setup(True, 2))
        self.assertEqual(target.read_bytes(), b"# Concurrent edit\n")
        other.write_bytes(target.read_bytes())
        with patch.dict(self.configure.__globals__, append_defaults=replaced):
            self.assertIn("CDS_SETUP_PROPERTIES", self.run_setup(True, 2))
        self.assertEqual(other.read_bytes(), b"# Concurrent edit\n")
        self.assertEqual(self.props.readlink(), other)

    def test_custom_writes_require_a_service_grant_but_selection_is_read_only(self):
        self.run_setup(True)
        existing = self.props.read_text()
        for name, key in (("settings", "cds.export.settingsRoot"), ("import", "cds.import.stagingRoot"),
                          ("store", "cds.export.store.local.root"), ("selection", "cds.export.selectionRoot")):
            path = self.state / ("custom-" + name)
            path.mkdir(mode=0o700)
            self.props.write_text(existing.replace(str(self.state / name), str(path)))
            self.writable = str(self.state / "custom")
            if name != "selection":
                for repair in (False, True):
                    self.assertIn("CDS_SETUP_SANDBOX " + key, self.run_setup(repair, 2))
                self.writable = "-" + str(path)
            self.run_setup(False)
            self.run_setup(True)

    def test_custom_paths_fail_closed_without_systemd_confirmation(self):
        writable = self.configure.__globals__["service_writable"]
        with patch("subprocess.run", side_effect=subprocess.TimeoutExpired("systemctl", 5)) as call:
            self.assertTrue(writable(self.state / "store" / "local"))
            call.assert_not_called()
            self.assertFalse(writable(self.state / "custom"))

    def test_invalid_zone_and_symlink_leave_existing_files_alone(self):
        self.props.write_text("cds.export.clinicalZone=Nowhere/Fictional\n")
        self.assertIn("ZONE_INVALID", self.run_setup(True, 2))
        self.props.write_text("# Test\n")
        self.keys.symlink_to(self.config)
        self.assertIn("CDS_SETUP_DIRECTORY cds.export.masterKeyRoot", self.run_setup(True, 2))
        self.assertFalse((self.config / "local.key").exists())
        self.assertEqual(self.props.read_text(), "# Test\n")
