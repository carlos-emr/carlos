# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Keep the licences of files whose outside authors did not agree to a new one.

A change that relabels whole directories does not see who wrote a file, so the exceptions
recorded in docs/legal/relicensing/outside-authors-2026-12-24.md are checked here.
"""
import json
import re
import tomllib
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
# In two pieces, so that licence tools do not read this line as the notice of this file.
SPDX = re.compile("SPDX-License-Identifier" + r":\s*([\w.+-]+)")

CHARTSPACE_TESTS = "src/test/java/io/github/carlos_emr/carlos/chartspace"
EXCEPTION_MAPPING_TESTS = "src/test/java/io/github/carlos_emr/carlos/webserv/rest/exceptionMapping"
# git blame does not name the author of the ChartSpace work: a maintainer carried it over from another
# pull request, and four later tests repeat parts of it. Only this list and the record say whose it is.
# The same applies to the 14 carried-over outside-author files.
STAYS_UNDER_THE_GPL = (
    "scripts/logout-redirect-playwright-checks.js",
    "scripts/chartspace-allergies.test.js",
    "scripts/chartspace-fake-dom.js",
    "scripts/chartspace-layout.test.js",
    "scripts/chartspace-medications.test.js",
    "scripts/chartspace-ocean.test.js",
    "scripts/chartspace-playwright-checks.js",
    "scripts/chartspace-preventions.test.js",
    "scripts/chartspace-rows.test.js",
    "scripts/chartspace-shell.test.js",
    "scripts/job-types-datatable-browser-check.js",
    "scripts/popup-link.test.js",
    f"{CHARTSPACE_TESTS}/AllergyBlockLoaderUnitTest.java",
    f"{CHARTSPACE_TESTS}/ChartSpaceParamsUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/admin/JobTypesJspRegressionTest.java",
    "src/test/java/io/github/carlos_emr/carlos/lab/ca/all/parsers/EpsilonFixtureCoverageUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/integration/mcedt/McedtBaseHrefUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/utility/AppointmentUtilUnitTest.java",
    f"{EXCEPTION_MAPPING_TESTS}/AccessDeniedExceptionMapperUnitTest.java",
    f"{EXCEPTION_MAPPING_TESTS}/ConversionExceptionMapperUnitTest.java",
    f"{EXCEPTION_MAPPING_TESTS}/ErrorResponseUnitTest.java",
    f"{EXCEPTION_MAPPING_TESTS}/ExceptionMapperIntegrationTest.java",
    f"{EXCEPTION_MAPPING_TESTS}/GeneralExceptionMapperUnitTest.java",
    f"{EXCEPTION_MAPPING_TESTS}/IllegalArgumentExceptionMapperUnitTest.java",
    f"{EXCEPTION_MAPPING_TESTS}/PatientDirectiveExceptionMapperUnitTest.java",
    f"{EXCEPTION_MAPPING_TESTS}/SecurityExceptionMapperUnitTest.java",
)

# Removed in cba445ecbba. Restoring this Open-O adaptation must also restore its GPL notice.
RETIRED_INTERCEPTOR_TEST = (
    "src/test/java/io/github/carlos_emr/carlos/integration/ebs/client/ng/DynamicWSS4JInInterceptorUnitTest.java"
)


def header(path):
    return "\n".join((ROOT / path).read_text(encoding="utf-8").splitlines()[:30])


def matches(pattern, name):
    """REUSE.toml globs: "**" crosses "/", "*" does not."""
    parts = re.split(r"(\*\*|\*)", pattern)
    regex = "".join({"**": ".*", "*": "[^/]*"}.get(part, re.escape(part)) for part in parts)
    return re.fullmatch(regex, name) is not None


def listed_licences(page):
    """The licences docs/REUSE.toml gives to a page under docs/."""
    tables = tomllib.loads((ROOT / "docs/REUSE.toml").read_text(encoding="utf-8"))["annotations"]
    return [table["SPDX-License-Identifier"] for table in tables
            for pattern in ([table["path"]] if isinstance(table["path"], str) else table["path"])
            if matches(pattern, page)]


class OutsideAuthorLicencesTest(unittest.TestCase):

    def test_code_goes_no_further_than_the_gpl(self):
        paths = STAYS_UNDER_THE_GPL
        if (ROOT / RETIRED_INTERCEPTOR_TEST).exists():
            paths += (RETIRED_INTERCEPTOR_TEST,)
        for path in paths:
            with self.subTest(path):
                text = header(path)
                self.assertEqual(["GPL-3.0-or-later"], SPDX.findall(text))
                self.assertNotRegex(text, "Affero|AGPL")
                # The reuse tool does not see a tag behind the copyright on one line. It then takes
                # the AGPL for the file from scripts/REUSE.toml.
                self.assertRegex(text, r"(?m)^\W*" + SPDX.pattern)

    def test_the_oauth_page_is_given_no_licence(self):
        self.assertEqual([], listed_licences("oauth-o19-compatibility.md"))
        self.assertEqual([], SPDX.findall(header("docs/oauth-o19-compatibility.md")))

    def test_the_pages_beside_it_keep_theirs(self):
        for page in ("oauth-configuration-contracts.md", "o19-import-deb.md", "o19-review-ledger.md",
                     "oneid-identity-profile.md", "opencode-workflow.md", "oscar19-legacy-adoption.md"):
            with self.subTest(page):
                self.assertEqual({"CC-BY-4.0"}, set(listed_licences(page)))

    def test_chartspace_registration_matches_the_browser_cli(self):
        # The original #4627 registration was removed. The browser script itself
        # is still covered by the GPL check above.
        manifest = json.loads((ROOT / "scripts/playwright-suite.json").read_text(encoding="utf-8"))
        package = json.loads((ROOT / "package.json").read_text(encoding="utf-8"))
        registrations = [row for row in manifest["checks"] if row["name"] == "chartspace"]
        self.assertEqual(1, len(registrations))
        entry = registrations[0]
        self.assertEqual("node " + entry["script"], package["scripts"]["test:chartspace-playwright"])
        self.assertIn("CHARTSPACE_DEMOGRAPHIC_NO", entry["env"])
        self.assertIn("core", entry["tiers"])
        self.assertFalse(entry["assertsDatabase"])

    def test_smaller_parts_are_named_in_the_file(self):
        for path, terms in {
                "docs/o19-import-deb.md": "not under CC BY 4.0",
                "docs/oscar19-to-carlos-migration-plan.md": "not under CC BY 4.0",
                "scripts/migration/o19/generate_manifests.py": "AGPL-3.0-only",
                "scripts/migration/o19/overrides_schema.py": "AGPL-3.0-only",
                "scripts/migration/o19/tests/test_manifest_integrity.py": "AGPL-3.0-only"}.items():
            with self.subTest(path):
                text = header(path)
                self.assertIn("José Martínez Ríos", text)
                self.assertIn(terms, text)


if __name__ == "__main__":
    unittest.main()
