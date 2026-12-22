# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Every Maven run that builds a release refuses a download that is not on the committed list."""
import contextlib
import hashlib
import importlib.util
import io
from pathlib import Path
import re
import tempfile
import unittest
from unittest import mock

ROOT = Path(__file__).resolve().parents[2]
SPEC = importlib.util.spec_from_file_location("maven_trusted_checksums", ROOT / "scripts/maven_trusted_checksums.py")
checksums = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(checksums)

ENFORCING = {
    "-Daether.artifactResolver.postProcessor.trustedChecksums=true",
    "-Daether.artifactResolver.postProcessor.trustedChecksums.checksumAlgorithms=SHA-512",
    "-Daether.artifactResolver.postProcessor.trustedChecksums.failIfMissing=true",
    "-Daether.trustedChecksumsSource.summaryFile=true",
    "-Daether.trustedChecksumsSource.summaryFile.originAware=false",
}
LINE = re.compile(r"^[0-9a-f]{128}  [A-Za-z0-9._+~-]+(?:/[A-Za-z0-9._+~-]+)+$")


def workflow_step(workflow, name):
    source = (ROOT / ".github/workflows" / workflow).read_text()
    steps = dict(re.findall(r"^      - name: ([^\n]+)\n(.*?)(?=^      - |\Z)", source, re.M | re.S))
    return steps[name]


class EnforcementFlagsTest(unittest.TestCase):
    def test_flags_refuse_unlisted_and_changed_artifacts(self):
        for project, directory in checksums.PROJECTS.items():
            with self.subTest(project=project):
                flags = checksums.enforce_args(project)
                self.assertEqual(set(flags) - ENFORCING,
                                 {f"-Daether.trustedChecksumsSource.summaryFile.basedir={ROOT / directory}"})
                self.assertFalse([flag for flag in flags if "record" in flag])

    def test_root_moves_only_where_the_list_is_read(self):
        flags = checksums.enforce_args("carlos", "/workspace")
        self.assertIn("-Daether.trustedChecksumsSource.summaryFile.basedir=/workspace/.mvn/checksums", flags)

    def test_a_missing_list_is_an_error_not_an_unenforced_build(self):
        with tempfile.TemporaryDirectory() as folder, \
                mock.patch.dict(checksums.PROJECTS, {"carlos": str(Path(folder) / "absent")}):
            err = io.StringIO()
            with contextlib.redirect_stdout(io.StringIO()) as out, contextlib.redirect_stderr(err):
                self.assertEqual(checksums.main(["args", "carlos"]), 1)
            self.assertEqual(out.getvalue(), "")
            self.assertIn("::error::", err.getvalue())


class CommittedListTest(unittest.TestCase):
    def entries(self, project):
        return (checksums.checksum_dir(project) / checksums.CHECKSUM_FILE).read_text().splitlines()

    def test_lists_are_sorted_well_formed_and_unique(self):
        for project in checksums.PROJECTS:
            with self.subTest(project=project):
                lines = self.entries(project)
                self.assertGreater(len(lines), 50)
                for line in lines:
                    self.assertRegex(line, LINE)
                paths = [line.split()[1] for line in lines]
                self.assertEqual(paths, sorted(paths))
                self.assertEqual(len(paths), len(set(paths)))
                self.assertFalse([path for path in paths if ".." in path.split("/")])

    def test_lists_pin_the_plugins_the_build_commands_name(self):
        group, artifact, version = checksums.CYCLONEDX.split(":")
        cyclonedx = f"{group.replace('.', '/')}/{artifact}/{version}/{artifact}-{version}.jar"
        self.assertIn(cyclonedx, [line.split()[1] for line in self.entries("carlos")])
        lock = "se/vandmo/dependency-lock-maven-plugin/1.1.1/dependency-lock-maven-plugin-1.1.1.jar"
        for project in checksums.PROJECTS:
            with self.subTest(project=project):
                self.assertIn(lock, [line.split()[1] for line in self.entries(project)])

    def test_recorder_names_the_release_sbom_plugin_version(self):
        step = workflow_step("publish-release.yml", "Build the WAR and CycloneDX SBOM from a clean checkout")
        self.assertEqual(re.findall(r"org\.cyclonedx:cyclonedx-maven-plugin:[^:\s]+", step), [checksums.CYCLONEDX])


class BuildsEnforceTest(unittest.TestCase):
    def test_release_war_and_sbom_build_enforces_every_maven_run(self):
        step = workflow_step("publish-release.yml", "Build the WAR and CycloneDX SBOM from a clean checkout")
        self.assertIn("set -euo pipefail", step)
        self.assertIn("pinned=$(python3 scripts/maven_trusted_checksums.py args carlos --root /workspace"
                      " | tr '\\n' ' ')", step)
        runs = [line.strip() for line in step.splitlines() if re.match(r"\s*mvn\s", line)]
        self.assertEqual(len(runs), 3)
        for run in runs:
            with self.subTest(run=run):
                self.assertTrue(run.startswith("mvn $pinned "), run)

    def test_ci_build_job_enforces_so_a_bump_fails_on_its_own_pull_request(self):
        step = workflow_step("maven-project.yml", "Build project (no tests)")
        # No pipe: the container shell has no pipefail, so a failing script must fail the assignment.
        self.assertIn("pinned=$(python3 scripts/maven_trusted_checksums.py args carlos)\n", step)
        runs = re.findall(r"^\s*mvn [^\n]*", step, re.M)
        self.assertEqual(len(runs), 2, runs)
        for run in runs:
            with self.subTest(run=run):
                self.assertIn(" $pinned ", run)
        self.assertIn("dependency-lock-maven-plugin:check", runs[0])
        self.assertIn("package war:exploded", runs[1])

    def test_debian_rules_enforces_the_carlos_build_and_the_pinned_drugref(self):
        rules = (ROOT / "debian/rules").read_text()
        builds = re.findall(r"\$\(MVN\)[^\n]*", rules)
        self.assertEqual(len(builds), 2)
        for build in builds:
            with self.subTest(build=build):
                self.assertIn("$$pinned", build)
        carlos = rules.index('pinned="$$(python3 $(CURDIR)/scripts/maven_trusted_checksums.py args carlos)"')
        self.assertLess(carlos, rules.index("$(MVN) $(MVN_FLAGS) $$pinned clean package"))
        # DrugRef is pinned when it is built from debian/drugref.pin, not from a developer's DRUGREF_SRC.
        fetched = re.search(r'if \[ -z "\$\$src" \]; then \\\n(.*?)\tfi; \\', rules, re.S).group(1)
        self.assertIn("debian/fetch-drugref.sh", fetched)
        self.assertIn('pinned="$$(python3 $(CURDIR)/scripts/maven_trusted_checksums.py args drugref)"', fetched)


class AuditTest(unittest.TestCase):
    def recording(self, folder, files, *, sha512=None, sha1=None, sidecars=None):
        repository, recording = Path(folder) / "repository", Path(folder) / "recording"
        for name, data in files.items():
            path = repository / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(data)
            published = hashlib.sha1(data, usedforsecurity=False).hexdigest()
            sidecar = (sidecars or {}).get(name, published + "  " + path.name)
            if sidecar is not None:
                Path(str(path) + ".sha1").write_text(sidecar)
        (repository / "g/a/1/_remote.repositories").write_text("a-1.jar>central=\n")
        checksums.write_list(recording / "checksums.sha512",
                             sha512 if sha512 is not None else
                             {n: hashlib.sha512(d).hexdigest() for n, d in files.items()})
        checksums.write_list(recording / "checksums.sha1",
                             sha1 if sha1 is not None
                             else {n: hashlib.sha1(d, usedforsecurity=False).hexdigest() for n, d in files.items()})
        return repository, recording / "checksums.sha512", recording / "checksums.sha1"

    FILES = {"g/a/1/a-1.jar": b"jar", "g/a/1/a-1.pom": b"<project/>"}

    def test_a_complete_recording_that_matches_published_checksums_passes(self):
        with tempfile.TemporaryDirectory() as folder:
            self.assertEqual(checksums.audit(*self.recording(folder, self.FILES)), 2)

    def test_audit_refuses_gaps_and_disagreements(self):
        files = self.FILES
        cases = {
            "unrecorded download": dict(sha512={"g/a/1/a-1.jar": hashlib.sha512(b"jar").hexdigest()},
                                        sha1={"g/a/1/a-1.jar": hashlib.sha1(b"jar", usedforsecurity=False).hexdigest()}),
            "wrong sha512": dict(sha512={n: "0" * 128 for n in files}),
            "published sha1 differs": dict(sidecars={"g/a/1/a-1.jar": "0" * 40}),
            "nothing published": dict(sidecars={"g/a/1/a-1.pom": None}),
        }
        for name, options in cases.items():
            with self.subTest(case=name), tempfile.TemporaryDirectory() as folder:
                with self.assertRaises(checksums.ChecksumError):
                    checksums.audit(*self.recording(folder, files, **options))


if __name__ == "__main__":
    unittest.main()
