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
"""Run the original export tests in an isolated checkout of the last dual-writer revision."""

import argparse
from pathlib import Path
import subprocess
import tempfile
import xml.etree.ElementTree as ET

REFERENCE = "fe36b4c7da064b42d8d87e743bed4e2a402cdd1a"
ROOT = Path(__file__).resolve().parents[2]
JAVA = Path("java/io/github/carlos_emr/carlos/demographic/pageUtil")


def check_sources(reference):
    def git(*args):
        return subprocess.check_output(["git", *args], cwd=reference, text=True).strip()

    if (reference == ROOT or git("rev-parse", "HEAD") != REFERENCE
            or git("status", "--porcelain", "--untracked-files=all")):
        raise SystemExit("Expected an isolated, clean checkout of " + REFERENCE)
    previous = reference / "src/test" / JAVA
    archived = ROOT / "scripts/ci/fixtures/legacy-export" / JAVA
    files = sorted(archived.glob("*.java"))
    if len(files) != 23 or any(f.read_bytes() != (previous / f.name).read_bytes() for f in files):
        raise SystemExit("The archived tests and pinned reference differ")
    return {f.stem for f in files if f.name.endswith("Test.java")} | {"LegacyXmlBeansCompatibilityIntegrationTest"}


def verify_reports(reports, selected):
    suites = {}
    for path in reports.glob("TEST-*.xml"):
        suite = ET.parse(path).getroot()
        count = int(suite.attrib["tests"])
        if count < 1 or any(int(suite.attrib[key]) for key in ("failures", "errors", "skipped")):
            raise SystemExit("Historical suite failed or skipped tests")
        suites[suite.attrib["name"].split(".")[-1]] = count
    if set(suites) != selected or sum(suites.values()) != 326:
        raise SystemExit("Incomplete historical coverage")
    print("326 historical tests passed in 22 suites")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--reference", type=Path, required=True)
    parser.add_argument("--check-sources", action="store_true", help="Only compare the archived sources")
    args = parser.parse_args()
    reference = args.reference.resolve(strict=True)
    selected = check_sources(reference)
    if args.check_sources:
        return
    with tempfile.TemporaryDirectory(prefix="cds-reference-tests-") as temp:
        subprocess.run([
            "mvn", "-B", "-C", "-Dtest.forkCount=1", "-Dtest.reportsDirectory=" + temp,
            "-Dtest=" + ",".join(sorted(selected)), "clean", "test-compile", "surefire:test",
        ], cwd=reference, check=True)
        verify_reports(Path(temp), selected)


if __name__ == "__main__":
    main()
