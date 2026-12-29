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
        self.config = self.root / "etc"
        self.state = self.root / "state"
        self.config.mkdir()
        self.props = self.config / "carlos.properties"
        self.props.write_bytes(b"# Synthetic configuration\n")
        self.keys = self.config / "cds-export-keys"
        (self.config / "carlos-emr.env").write_text("CARLOS_TZ='America/Vancouver'\n")
        self.configure = runpy.run_path(str(HELPER))["configure"]
        self.configure.__globals__.update(CONFIG=self.config, STATE=self.state)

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

        output = io.StringIO()
        with patch.object(Path, "lstat", metadata), patch("os.chown"), patch("os.fchown"), \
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

    def test_service_ancestry_is_only_valid_for_existing_private_data(self):
        self.run_setup(True)
        custom = self.state / "custom"
        custom.mkdir(mode=0o700)
        store = custom / "records"
        store.mkdir(mode=0o700)
        self.props.write_text(self.props.read_text().replace(str(self.state / "store"), str(store)))
        self.run_setup(True)
        self.run_setup(False)
        custom.chmod(0o770)
        self.assertIn("CDS_SETUP_DIRECTORY cds.export.store.local.root", self.run_setup(False, 2))
        custom.chmod(0o700)
        self.props.write_text(self.props.read_text().replace(str(self.keys), str(custom / "keys")))
        self.assertIn("CDS_SETUP_DIRECTORY cds.export.masterKeyRoot", self.run_setup(True, 2))
        self.assertFalse((custom / "keys").exists())

    def test_invalid_zone_and_symlink_leave_existing_files_alone(self):
        self.props.write_text("cds.export.clinicalZone=Nowhere/Fictional\n")
        self.assertIn("ZONE_INVALID", self.run_setup(True, 2))
        self.props.write_text("# Test\n")
        self.keys.symlink_to(self.config)
        self.assertIn("CDS_SETUP_DIRECTORY cds.export.masterKeyRoot", self.run_setup(True, 2))
        self.assertFalse((self.config / "local.key").exists())
        self.assertEqual(self.props.read_text(), "# Test\n")
