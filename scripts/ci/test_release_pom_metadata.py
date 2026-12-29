# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""The release tag validation reads project.version and project.scm.tag without Maven."""
import contextlib
import io
from pathlib import Path
import re
import tempfile
import unittest

import release_pom_metadata

ROOT = Path(__file__).resolve().parents[2]
WORKFLOW = ROOT / ".github/workflows/publish-release.yml"
VALIDATE_STEP = "Validate CalVer, annotation, source branch, and Maven metadata"


def pom(body):
    return ('<?xml version="1.0" encoding="UTF-8"?>\n'
            '<project xmlns="http://maven.apache.org/POM/4.0.0">\n'
            '  <modelVersion>4.0.0</modelVersion>\n' + body + '</project>\n')


class ReleasePomMetadataTest(unittest.TestCase):
    def run_script(self, text, field):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "pom.xml"
            path.write_text(text)
            out, err = io.StringIO(), io.StringIO()
            with contextlib.redirect_stdout(out), contextlib.redirect_stderr(err):
                status = release_pom_metadata.main(["--field", field, str(path)])
            return status, out.getvalue(), err.getvalue()

    def test_reads_the_literal_version_and_scm_tag(self):
        text = pom('  <groupId>g</groupId><artifactId>a</artifactId>\n'
                   '  <version> 2026.08.0-beta11 </version>\n'
                   '  <dependencies><dependency><version>9.9</version></dependency></dependencies>\n'
                   '  <scm><tag>2026.08.0-beta11</tag></scm>\n')
        self.assertEqual(self.run_script(text, "version"), (0, "2026.08.0-beta11\n", ""))
        self.assertEqual(self.run_script(text, "scm-tag"), (0, "2026.08.0-beta11\n", ""))

    def test_refuses_what_only_maven_could_resolve(self):
        cases = {
            "parent": pom('  <parent><groupId>g</groupId><artifactId>p</artifactId><version>1</version></parent>\n'
                          '  <version>1</version><scm><tag>1</tag></scm>\n'),
            "property": pom('  <version>1</version><scm><tag>${project.version}</tag></scm>\n'),
            "missing": pom('  <version>1</version>\n'),
            "blank": pom('  <version>1</version><scm><tag> </tag></scm>\n'),
            "namespace": '<project><version>1</version><scm><tag>1</tag></scm></project>\n',
            "malformed": '<project',
            "doctype": '<!DOCTYPE project>\n' + pom('  <version>1</version><scm><tag>1</tag></scm>\n'),
            "entity": '<!DOCTYPE project [<!ENTITY fake "1">]>\n'
                      + pom('  <version>&fake;</version><scm><tag>&fake;</tag></scm>\n'),
        }
        for name, text in cases.items():
            with self.subTest(case=name):
                status, out, err = self.run_script(text, "scm-tag")
                self.assertEqual((status, out), (1, ""))
                self.assertTrue(err.startswith("::error::"), err)

    def test_repository_pom_is_readable_without_maven(self):
        for field in release_pom_metadata.FIELDS:
            with self.subTest(field=field):
                self.assertTrue(release_pom_metadata.read_field(ROOT / "pom.xml", field))

    def test_release_tag_validation_runs_no_maven(self):
        source = WORKFLOW.read_text()
        start = source.index("\n  validate:\n")
        job = source[start:re.compile(r"(?m)^  [^\s#]").search(source, start + 2).start()]
        self.assertIsNone(re.search(r"(?<![\w.-])mvn(?![\w.-])|setup-java", job),
                          "the release tag validation must not wait on Maven Central")
        # defusedxml comes from the hash-pinned CI requirements, installed before validation runs.
        install = job.index("--require-hashes -r scripts/ci/requirements.txt")
        self.assertLess(install, job.index(VALIDATE_STEP))
        step = job[job.index(VALIDATE_STEP):]
        for field in ("version", "scm-tag"):
            with self.subTest(field=field):
                self.assertIn(f"python3 scripts/ci/release_pom_metadata.py --field {field}", step)


if __name__ == "__main__":
    unittest.main()
