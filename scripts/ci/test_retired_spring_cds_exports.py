# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Check the additional Spring export evidence with synthetic Surefire reports."""

import importlib.util
from pathlib import Path
import tempfile
import unittest
import xml.etree.ElementTree as ET


SPEC = importlib.util.spec_from_file_location(
    "spring_exports", Path(__file__).with_name("test-retired-spring-cds-exports.py"))
RUNNER = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(RUNNER)


class SpringExportEvidenceTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.reports = Path(folder.name)
        for suite, count in RUNNER.SUITES.items():
            self.report(suite, count)

    def report(self, suite, count, *, omit_required=False, outcome=None):
        root = ET.Element("testsuite", name=suite, tests=str(count), errors="0",
                          skipped=str(int(outcome == "skipped")), failures="0")
        for index in range(count):
            name = "FAKE" + str(index)
            if not index and not omit_required:
                name = RUNNER.SPRING_CASES.get(suite, name)
            case = ET.SubElement(root, "testcase", classname=suite, name=name)
            if not index and outcome:
                ET.SubElement(case, outcome)
        ET.ElementTree(root).write(self.reports / ("TEST-" + suite + ".xml"))

    def test_all_cases_required(self):
        self.assertEqual(len(RUNNER.SUITES), 22)
        self.assertEqual(sum(RUNNER.SUITES.values()), 328)
        RUNNER.verify_reports(self.reports)
        next(self.reports.glob("TEST-*.xml")).unlink()
        with self.assertRaisesRegex(SystemExit, "Incomplete"):
            RUNNER.verify_reports(self.reports)

    def test_another_case_cannot_replace_either_spring_regression(self):
        self.assertEqual(len(RUNNER.SPRING_CASES), 2)
        for suite in RUNNER.SPRING_CASES:
            with self.subTest(suite=suite):
                self.report(suite, RUNNER.SUITES[suite], omit_required=True)
                with self.assertRaisesRegex(SystemExit, "Missing Spring regression"):
                    RUNNER.verify_reports(self.reports)
                self.report(suite, RUNNER.SUITES[suite])

    def test_every_invocation_must_pass_without_a_skip_or_retry(self):
        suite = RUNNER.PACKAGE + "Cds4SigInterpretationUnitTest"
        self.report(suite, RUNNER.SUITES[suite] - 1)
        with self.assertRaisesRegex(SystemExit, "Missing, failed or skipped"):
            RUNNER.verify_reports(self.reports)
        for outcome in ("skipped", "flakyFailure", "rerunError"):
            with self.subTest(outcome=outcome):
                self.report(suite, RUNNER.SUITES[suite], outcome=outcome)
                with self.assertRaisesRegex(SystemExit, "Missing, failed or skipped"):
                    RUNNER.verify_reports(self.reports)


if __name__ == "__main__":
    unittest.main()
