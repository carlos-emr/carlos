#!/usr/bin/env python3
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
"""The chart comparison must isolate its pinned historical writer from the current WAR."""

import hashlib
import importlib.util
from pathlib import Path
import tempfile
from types import SimpleNamespace
import unittest
from unittest.mock import patch
import zipfile

SPEC = importlib.util.spec_from_file_location(
    "compare_cds_chart_exports", Path(__file__).with_name("compare-cds-chart-exports.py"))
COMPARE = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(COMPARE)
LEGACY = "WEB-INF/classes/io/github/carlos_emr/carlos/demographic/pageUtil/DemographicExportAction42Action.class"


class ChartComparisonTest(unittest.TestCase):
    def setUp(self):
        workspace = tempfile.TemporaryDirectory()
        self.addCleanup(workspace.cleanup)
        self.root = Path(workspace.name)
        self.reference = self.root / "reference.war"
        self.current = self.root / "current.war"
        for path in (self.reference, self.current):
            with zipfile.ZipFile(path, "w") as archive:
                archive.writestr("WEB-INF/web.xml", "<web-app/>")
                if path == self.reference:
                    archive.writestr(LEGACY, b"synthetic")
        self.digest = hashlib.sha256(self.reference.read_bytes()).hexdigest()

    def test_requires_the_trusted_reference_before_extracting_any_entry(self):
        target = self.root / "reference"
        with self.assertRaisesRegex(RuntimeError, "REFERENCE_WAR_MISMATCH"):
            COMPARE.unpack(self.reference, target, "0" * 64)
        self.assertEqual([], list(target.iterdir()))
        alias = self.root / "alias.war"
        alias.symlink_to(self.reference)
        with self.assertRaisesRegex(RuntimeError, "LOCAL_WAR_REQUIRED"):
            COMPARE.unpack(alias, self.root / "alias", self.digest)

    def test_keeps_historical_code_out_of_the_candidate(self):
        old, new = self.root / "old", self.root / "new"
        self.assertEqual(COMPARE.unpack(self.reference, old, self.digest), self.digest)
        self.assertNotEqual(COMPARE.unpack(self.current, new), self.digest)
        self.assertTrue((old / LEGACY).is_file())
        self.assertFalse((new / LEGACY).exists())
        with self.assertRaisesRegex(RuntimeError, "WRONG_WAR_ROLE"):
            COMPARE.unpack(self.reference, self.root / "wrong-current")
        with self.assertRaisesRegex(RuntimeError, "WRONG_WAR_ROLE"):
            COMPARE.unpack(self.current, self.root / "wrong-reference",
                           hashlib.sha256(self.current.read_bytes()).hexdigest())

    def test_rejects_unsafe_members_even_with_the_reference_digest(self):
        with zipfile.ZipFile(self.reference, "a") as archive:
            archive.writestr("../outside", b"synthetic")
        with self.assertRaisesRegex(RuntimeError, "UNSAFE_WAR_PATH"):
            COMPARE.unpack(self.reference, self.root / "old", hashlib.sha256(self.reference.read_bytes()).hexdigest())
        self.assertFalse((self.root / "outside").exists())

    def test_finishes_each_stack_before_the_next_and_checks_the_right_oracle(self):
        for imported, roster in ((False, False), (True, False), (False, True)):
            with self.subTest(imported=imported, roster=roster):
                options = SimpleNamespace(runtime_image="local", imported=imported, active_roster=roster)
                calls = []

                def provision(stack, directory, app, province, image, **mode):
                    self.assertEqual((directory, province, image), (self.root, "bc", "local"))
                    self.assertEqual(mode, dict(historical=app == self.reference, imported=imported, active_roster=roster))
                    calls.append(("start", app))
                    stack.callback(calls.append, ("stop", app))
                    if mode["historical"]:
                        return 7, None if imported else b"legacy"
                    return 7, b"current"

                with patch.object(COMPARE, "provision", provision), patch.object(COMPARE, "compare") as pair, \
                        patch.object(COMPARE, "compare_imported") as source:
                    COMPARE.compare_province(options, "bc", self.root, self.reference, self.current)
                self.assertEqual(calls, [(event, app) for app in (self.reference, self.current)
                                         for event in ("start", "stop")])
                if imported:
                    pair.assert_not_called()
                    source.assert_called_once_with(b"current", target_patient=7)
                else:
                    pair.assert_called_once_with(b"legacy", b"current")
                    source.assert_not_called()

    def test_different_synthetic_targets_must_not_be_compared(self):
        options = SimpleNamespace(runtime_image="local", imported=False, active_roster=False)
        with patch.object(COMPARE, "provision", side_effect=[(1, b"old"), (2, b"new")]), \
                patch.object(COMPARE, "compare") as pair:
            with self.assertRaisesRegex(RuntimeError, "FIXTURE_TARGET_CHANGED"):
                COMPARE.compare_province(options, "on", self.root, self.reference, self.current)
        pair.assert_not_called()


if __name__ == "__main__":
    unittest.main()
