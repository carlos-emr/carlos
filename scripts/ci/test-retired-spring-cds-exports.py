#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Exercise the retired Spring exporters in a clean checkout of their final revision.

Run alongside test-retired-cds-exports.py. The two revisions share historical
cases, but the Spring revision also checks chart isolation and failed report writes.
"""

import argparse
from pathlib import Path
import subprocess
import tempfile

from junit_evidence import read_surefire


REFERENCE = "a1ba233e9c28d6f34220ebc5121e7d8f2dd0efd0"
PACKAGE = "io.github.carlos_emr.carlos.demographic.pageUtil."
SUITES = {
    PACKAGE + "Cds4SigInterpretationUnitTest": 7,
    PACKAGE + "CdsEmbeddedLabDocumentUnitTest": 14,
    PACKAGE + "CdsNeurologicalExamUnitTest": 12,
    PACKAGE + "CdsXmlTextUnitTest": 6,
    PACKAGE + "DemographicExportControllerCdsConformanceUnitTest": 4,
    PACKAGE + "DemographicExportControllerCodeSystemAllowlistTest": 10,
    PACKAGE + "DemographicExportControllerDocumentCarryUnitTest": 29,
    PACKAGE + "DemographicExportControllerDosageFormatUnitTest": 23,
    PACKAGE + "DemographicExportControllerDosageXmlUnitTest": 93,
    PACKAGE + "DemographicExportControllerEmailUnitTest": 8,
    PACKAGE + "DemographicExportControllerEpisodeCodeUnitTest": 3,
    PACKAGE + "DemographicExportControllerHrmReportUnitTest": 17,
    PACKAGE + "DemographicExportControllerLabDocumentUnitTest": 15,
    PACKAGE + "DemographicExportControllerPatientOutcomeUnitTest": 16,
    PACKAGE + "DemographicExportControllerPreventionSourceUnitTest": 5,
    PACKAGE + "DemographicExportControllerRequestMethodUnitTest": 2,
    PACKAGE + "DemographicExportControllerTemplateValidationUnitTest": 15,
    PACKAGE + "DemographicExportControllerTemporaryDirectoryUnitTest": 5,
    PACKAGE + "HL7CreateFileUnitTest": 1,
    PACKAGE + "RourkeExportControllerUnitTest": 37,
    PACKAGE + "RourkeExportPageJspIntegrationTest": 1,
    "io.github.carlos_emr.carlos.utility.LegacyXmlBeansCompatibilityIntegrationTest": 5,
}
SPRING_CASES = {
    PACKAGE + "DemographicExportControllerPatientOutcomeUnitTest":
        "shouldKeepAppointmentsOnTheirOwnChart_whenExportingSeveralPatients",
    PACKAGE + "DemographicExportControllerTemporaryDirectoryUnitTest":
        "shouldCloseTheReportFiles_whenWritingThemFails",
}


def check_sources(reference):
    def git(*args):
        return subprocess.check_output(["git", *args], cwd=reference, text=True).strip()

    if (Path(__file__).resolve().is_relative_to(reference)
            or Path(git("rev-parse", "--show-toplevel")).resolve() != reference
            or git("rev-parse", "HEAD") != REFERENCE
            or git("status", "--porcelain", "--untracked-files=all")):
        raise SystemExit("Expected an isolated, clean checkout of " + REFERENCE)
    for suite in SUITES:
        source = reference / "src/test/java" / (suite.replace(".", "/") + ".java")
        if not source.is_file():
            raise SystemExit("Missing reference suite " + suite)


def verify_reports(reports):
    expected = {"TEST-" + suite + ".xml" for suite in SUITES}
    if {path.name for path in reports.glob("TEST-*.xml")} != expected:
        raise SystemExit("Incomplete or unexpected Spring export suites")
    for suite, count in SUITES.items():
        cases = read_surefire(reports / ("TEST-" + suite + ".xml"), suite)
        if len(cases) != count or any(case.outcome != "pass" for case in cases):
            raise SystemExit("Missing, failed or skipped Spring export tests in " + suite)
        if suite in SPRING_CASES and SPRING_CASES[suite] not in {case.name for case in cases}:
            raise SystemExit("Missing Spring regression " + SPRING_CASES[suite])


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--reference", type=Path, required=True)
    parser.add_argument("--check-sources", action="store_true", help="Check the pinned sources only")
    args = parser.parse_args()
    reference = args.reference.resolve(strict=True)
    check_sources(reference)
    if args.check_sources:
        return
    if not Path("/proc/self/fd").is_dir():
        raise SystemExit("Run on Linux with /proc available for the report handle regression")
    with tempfile.TemporaryDirectory(prefix="cds-spring-reference-") as temp:
        subprocess.run([
            "mvn", "-B", "-C", "-Dtest.forkCount=1", "-Dtest.reportsDirectory=" + temp,
            "-Dtest=" + ",".join(sorted(SUITES)), "clean", "test-compile", "surefire:test",
        ], cwd=reference, check=True)
        verify_reports(Path(temp))
    print(f"{sum(SUITES.values())} historical Spring tests passed in {len(SUITES)} suites")


if __name__ == "__main__":
    main()
