# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
from contextlib import redirect_stdout
from io import StringIO
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

import compare


class ComparisonTest(unittest.TestCase):
    def setUp(self):
        work = TemporaryDirectory()
        self.addCleanup(work.cleanup)
        self.root = Path(work.name)
        self.enterContext(patch.object(compare, "COUNTS", {"call": 1}))
        self.enterContext(redirect_stdout(StringIO()))
        for provider in ("control", "easy", "trial"):
            self.write(provider)

    def write(self, provider, *, body=b'<s:body xmlns:s="urn:test"/>', status="200",
              dispatch="true", exact="true", profile="published"):
        path = self.root / provider
        path.mkdir(exist_ok=True)
        (path / "alive.body").write_bytes(body)
        (path / "cases.tsv").write_text(
            "key\tgroup\texpected\tstatus\texact\tdispatch\tprofile\tvary\tcontentType\n"
            f"alive\tcall\t200\t{status}\t{exact}\t{dispatch}\t{profile}\tX-Carlos-XML-Profile\ttext/xml\n")

    def test_matching_responses_pass(self):
        self.assertTrue(compare.compare(self.root, "trial"))

    def test_equivalent_xml_cannot_hide_changed_bytes(self):
        self.write("trial", body=b'<m:body xmlns:m="urn:test"/>')
        self.assertFalse(compare.compare(self.root, "trial"))
        self.assertIn("False\tTrue\tTrue", (self.root / "trial/comparison.tsv").read_text())

    def test_status_invocation_fixture_and_headers_are_independent(self):
        for change in (dict(status="500"), dict(dispatch="false"), dict(exact="false"), dict(profile="-")):
            with self.subTest(change):
                self.write("trial", **change)
                self.assertFalse(compare.compare(self.root, "trial"))

    def test_report_only_tolerates_only_metro_differences(self):
        self.write("trial", profile="-")
        with self.assertRaises(SystemExit):
            compare.main([str(self.root)])
        compare.main([str(self.root), "--report-only"])
        self.write("easy", profile="-")
        with self.assertRaisesRegex(SystemExit, "EasyWSDL"):
            compare.main([str(self.root), "--report-only"])

    def test_bad_baseline_or_incomplete_replay_is_an_error(self):
        self.write("control", profile="-")
        with self.assertRaisesRegex(ValueError, "control XML profile"):
            compare.compare(self.root, "trial")
        self.write("control", exact="false")
        with self.assertRaisesRegex(ValueError, "Invalid control"):
            compare.compare(self.root, "trial")
        self.write("control")
        path = self.root / "trial/cases.tsv"
        header, row = path.read_text().splitlines(keepends=True)
        for rows in (header, header + row + row):
            path.write_text(rows)
            with self.assertRaisesRegex(ValueError, "Incomplete or repeated"):
                compare.compare(self.root, "trial")


if __name__ == "__main__":
    unittest.main()
