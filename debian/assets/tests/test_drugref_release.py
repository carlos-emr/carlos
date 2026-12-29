# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 CARLOS Contributors
"""The DrugRef pin builds the release it names, from drugref2026's default branch.

debian/drugref.pin carries tag= (the DrugRef release) and ref= (the commit that
release names). debian/rules hands both to debian/fetch-drugref.sh, which refuses
a published tag naming another commit and, before the tag is published, a commit
the default branch does not hold; it then requires the built WAR's
Implementation-Version to be the tag (debian/check-drugref-release.py). These
tests run the script against a local bare repository standing in for
drugref2026, so they need git but no network.
"""
import importlib.util
import io
from contextlib import redirect_stderr, redirect_stdout
import os
import shutil
import subprocess
import tempfile
import unittest
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
FETCH = ROOT / "debian" / "fetch-drugref.sh"
CHECK = ROOT / "debian" / "check-drugref-release.py"
RULES = ROOT / "debian" / "rules"


def load_check():
    spec = importlib.util.spec_from_file_location("check_drugref_release", CHECK)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


@unittest.skipUnless(shutil.which("git"), "git is required")
class TestFetchDrugrefRelease(unittest.TestCase):

    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)
        self.env = dict(os.environ, GIT_CONFIG_NOSYSTEM="1", HOME=str(self.root),
                        GIT_AUTHOR_NAME="fixture", GIT_AUTHOR_EMAIL="fixture@example.invalid",
                        GIT_COMMITTER_NAME="fixture", GIT_COMMITTER_EMAIL="fixture@example.invalid")
        self.upstream = self.root / "drugref2026.git"
        work = self.root / "work"
        self.git(self.root, "init", "--quiet", "--bare", "--initial-branch", "main", str(self.upstream))
        self.git(self.root, "init", "--quiet", "--initial-branch", "main", str(work))
        self.git(work, "config", "commit.gpgsign", "false")
        self.git(work, "config", "tag.gpgsign", "false")
        self.earlier = self.commit(work, "earlier")
        self.released = self.commit(work, "release 1.0.0")
        self.git(work, "tag", "-a", "1.0.0", "-m", "Release 1.0.0", self.released)
        self.git(work, "tag", "-a", "0.9.0", "-m", "Release 0.9.0", self.earlier)
        self.git(work, "checkout", "--quiet", "-b", "pull-request", self.earlier)
        self.pull_request = self.commit(work, "only on a pull request branch")
        self.git(work, "push", "--quiet", str(self.upstream), "main", "pull-request", "--tags")

    def git(self, cwd, *args):
        return subprocess.run(["git", *args], cwd=cwd, env=self.env, check=True,
                              capture_output=True, text=True).stdout.strip()

    def commit(self, work, message):
        (work / "content.txt").write_text(message + "\n", encoding="utf-8")
        self.git(work, "add", "content.txt")
        self.git(work, "commit", "--quiet", "-m", message)
        return self.git(work, "rev-parse", "HEAD")

    def fetch(self, ref, tag=None, dest=None):
        dest = dest or self.root / "drugref-src"
        args = ["sh", str(FETCH), ref, str(dest)] + ([tag] if tag is not None else [])
        result = subprocess.run(args, env=dict(self.env, DRUGREF_REPO=str(self.upstream)),
                                capture_output=True, text=True)
        return result, dest

    def test_a_published_tag_naming_the_pinned_commit_builds(self):
        result, dest = self.fetch(self.released, "1.0.0")
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn(f"DrugRef release 1.0.0 verified at {self.released}", result.stdout)
        self.assertEqual(self.git(dest, "rev-parse", "HEAD"), self.released)

    def test_a_published_tag_naming_another_commit_is_refused(self):
        result, _ = self.fetch(self.earlier, "1.0.0")
        self.assertEqual(result.returncode, 1)
        self.assertIn(f"DrugRef release 1.0.0 is commit {self.released}", result.stderr)

    def test_an_unpublished_tag_builds_a_default_branch_commit_with_a_warning(self):
        result, dest = self.fetch(self.released, "1.0.1")
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn("WARNING: DrugRef release 1.0.1 is not published yet", result.stderr)
        self.assertEqual(self.git(dest, "rev-parse", "HEAD"), self.released)

    def test_an_unpublished_tag_refuses_a_commit_only_a_pull_request_holds(self):
        result, _ = self.fetch(self.pull_request, "1.0.1")
        self.assertEqual(result.returncode, 1)
        self.assertIn("is not on drugref2026's default branch", result.stderr)

    def test_an_incremental_build_checks_the_release_again(self):
        first, dest = self.fetch(self.earlier, "0.9.0")
        self.assertEqual(first.returncode, 0, first.stderr)
        moved, _ = self.fetch(self.earlier, "1.0.0", dest)
        self.assertEqual(moved.returncode, 1)
        self.assertIn("updating existing DrugRef2 checkout", moved.stdout)
        self.assertIn("DrugRef release 1.0.0 is commit", moved.stderr)
        again, _ = self.fetch(self.released, "1.0.0", dest)
        self.assertEqual(again.returncode, 0, again.stderr)
        self.assertIn("DrugRef release 1.0.0 verified", again.stdout)

    def test_an_incremental_build_discards_local_changes(self):
        # The checkout belongs to the build: a staged edit or a stray file left
        # in it would be built and stamped as the release, so it is dropped.
        first, dest = self.fetch(self.released, "1.0.0")
        self.assertEqual(first.returncode, 0, first.stderr)
        (dest / "content.txt").write_text("edited\n", encoding="utf-8")
        self.git(dest, "add", "content.txt")
        (dest / "content.txt").write_text("edited again\n", encoding="utf-8")
        (dest / "Stray.java").write_text("class Stray {}\n", encoding="utf-8")
        again, _ = self.fetch(self.released, "1.0.0", dest)
        self.assertEqual(again.returncode, 0, again.stderr)
        self.assertIn("DrugRef release 1.0.0 verified", again.stdout)
        self.assertEqual((dest / "content.txt").read_text(encoding="utf-8"), "release 1.0.0\n")
        self.assertFalse((dest / "Stray.java").exists())
        self.assertEqual(self.git(dest, "status", "--porcelain", "--ignored"), "")

    def test_without_a_tag_any_ref_builds_as_given(self):
        result, dest = self.fetch(self.pull_request)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertNotIn("DrugRef release", result.stdout + result.stderr)
        self.assertEqual(self.git(dest, "rev-parse", "HEAD"), self.pull_request)

    def test_a_failed_tag_lookup_fails_rather_than_skipping_the_tag_check(self):
        # The checkout succeeds; only the lookup of the release tag fails, as a
        # network error would. That must not read as "not published yet".
        wrappers = self.root / "bin"
        wrappers.mkdir()
        real_git = shutil.which("git")
        (wrappers / "git").write_text(
            f'#!/bin/sh\n[ "$1" = ls-remote ] && exit 128\nexec "{real_git}" "$@"\n', encoding="utf-8")
        (wrappers / "git").chmod(0o755)
        result = subprocess.run(["sh", str(FETCH), self.released, str(self.root / "drugref-src"), "1.0.0"],
                                env=dict(self.env, DRUGREF_REPO=str(self.upstream),
                                         PATH=f"{wrappers}{os.pathsep}{os.environ['PATH']}"),
                                capture_output=True, text=True)
        self.assertNotEqual(result.returncode, 0)
        self.assertNotIn("WARNING", result.stderr)
        self.assertNotIn("verified", result.stdout)


class TestCheckDrugrefRelease(unittest.TestCase):

    def setUp(self):
        self.check = load_check()
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)

    def war(self, manifest):
        path = self.root / "drugref2.war"
        with zipfile.ZipFile(path, "w") as archive:
            if manifest is not None:
                archive.writestr("META-INF/MANIFEST.MF", manifest)
            archive.writestr("WEB-INF/web.xml", "<web-app/>")
        return str(path)

    def run_check(self, war, release):
        stdout, stderr = io.StringIO(), io.StringIO()
        with redirect_stdout(stdout), redirect_stderr(stderr):
            code = self.check.main(["check-drugref-release.py", war, release])
        return code, stdout.getvalue(), stderr.getvalue()

    def test_a_war_stamped_with_the_release_passes(self):
        war = self.war("Manifest-Version: 1.0\r\nImplementation-Version: 1.0.0\r\n\r\n")
        self.assertEqual(self.run_check(war, "1.0.0")[0], 0)

    def test_a_snapshot_war_is_not_the_release(self):
        war = self.war("Manifest-Version: 1.0\r\nImplementation-Version: 1.0.1-SNAPSHOT\r\n\r\n")
        code, _, stderr = self.run_check(war, "1.0.1")
        self.assertEqual(code, 1)
        self.assertIn("Implementation-Version 1.0.1-SNAPSHOT", stderr)

    def test_a_war_without_a_version_is_refused(self):
        for manifest in (None, "Manifest-Version: 1.0\r\n\r\n"):
            with self.subTest(manifest=manifest):
                code, _, stderr = self.run_check(self.war(manifest), "1.0.0")
                self.assertEqual(code, 1)
                self.assertIn("no Implementation-Version", stderr)

    def test_a_wrapped_manifest_line_is_read_whole(self):
        version = "1.0.0-" + "a" * 70
        line = f"Implementation-Version: {version}"
        wrapped = line[:72] + "\r\n " + line[72:]
        war = self.war(f"Manifest-Version: 1.0\r\n{wrapped}\r\n\r\n")
        self.assertEqual(self.check.implementation_version(war), version)


@unittest.skipUnless(shutil.which("make"), "make is required")
class TestRulesPassTheTagOnlyForThePinnedRef(unittest.TestCase):

    PIN_REF = "0123456789abcdef0123456789abcdef01234567"

    def evaluate(self, **overrides):
        rules = RULES.read_text(encoding="utf-8").splitlines()
        lines = [line for line in rules
                 if line.startswith(("DRUGREF_REF ?=", "override DRUGREF_TAG :="))]
        self.assertEqual(len(lines), 2, "debian/rules must define DRUGREF_REF and override DRUGREF_TAG")
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "debian").mkdir()
            (root / "debian" / "drugref.pin").write_text(
                f"# fixture\ntag=1.0.0\nref={self.PIN_REF}\n", encoding="utf-8")
            (root / "Makefile").write_text(
                "\n".join(lines) + "\nprint:\n\t@echo 'ref=$(DRUGREF_REF) tag=$(DRUGREF_TAG)'\n",
                encoding="utf-8")
            env = {k: v for k, v in os.environ.items() if not k.startswith("DRUGREF_")}
            args = ["make", "--no-print-directory", "-s", "print"]
            args += [f"{key}={value}" for key, value in overrides.items()]
            return subprocess.run(args, cwd=root, env=env, check=True,
                                  capture_output=True, text=True).stdout.strip()

    def test_the_pinned_ref_is_built_as_the_pinned_release(self):
        self.assertEqual(self.evaluate(), f"ref={self.PIN_REF} tag=1.0.0")

    def test_naming_the_pinned_ref_explicitly_keeps_the_release_check(self):
        self.assertEqual(self.evaluate(DRUGREF_REF=self.PIN_REF), f"ref={self.PIN_REF} tag=1.0.0")

    def test_another_ref_is_built_as_given(self):
        self.assertEqual(self.evaluate(DRUGREF_REF="some-branch"), "ref=some-branch tag=")

    def test_a_command_line_tag_cannot_change_the_release_check(self):
        # A wrapper passing DRUGREF_TAG= through, empty, must not build the
        # pinned ref unchecked, and no tag can make another ref a release.
        self.assertEqual(self.evaluate(DRUGREF_TAG=""), f"ref={self.PIN_REF} tag=1.0.0")
        self.assertEqual(self.evaluate(DRUGREF_TAG="9.9.9"), f"ref={self.PIN_REF} tag=1.0.0")
        self.assertEqual(self.evaluate(DRUGREF_REF="some-branch", DRUGREF_TAG="1.0.0"),
                         "ref=some-branch tag=")

    def test_the_recipe_hands_the_tag_to_both_checks(self):
        rules = RULES.read_text(encoding="utf-8")
        self.assertIn('debian/fetch-drugref.sh "$(DRUGREF_REF)" $(BUILDDIR)/drugref-src "$(DRUGREF_TAG)"', rules)
        self.assertIn('python3 debian/check-drugref-release.py $(BUILDDIR)/drugref2.war.candidate "$$release"', rules)
        # DRUGREF_SRC and DRUGREF_WAR builds never set release, so they skip the check
        self.assertIn('release="$(DRUGREF_TAG)"', rules)


@unittest.skipUnless(shutil.which("make") and shutil.which("realpath"), "make and realpath are required")
class TestRulesStageOnlyAnAcceptedWar(unittest.TestCase):
    """Runs debian/rules' DrugRef build recipe with stand-ins for the fetch and
    Maven, and the real release check. override_dh_auto_install unpacks
    $(BUILDDIR)/drugref2.war, so neither a WAR the check rejected nor, after a
    failed build, the previous build's WAR may be left there."""

    PIN_REF = "0123456789abcdef0123456789abcdef01234567"

    MVN = "\n".join([
        "#!/usr/bin/env python3",
        "import os, sys, zipfile",
        'src = os.path.dirname(sys.argv[sys.argv.index("-f") + 1])',
        'with open(os.environ["STUB_MVN_ARGS"], "w") as args:',
        '    args.write("\\n".join(sys.argv[1:]) + "\\n")',
        'if os.environ.get("STUB_MVN_FAIL"):',
        '    sys.exit("stub mvn: the build failed")',
        'os.makedirs(os.path.join(src, "target"), exist_ok=True)',
        'with zipfile.ZipFile(os.path.join(src, "target", "drugref2.war"), "w") as war:',
        '    war.writestr("META-INF/MANIFEST.MF", "Manifest-Version: 1.0\\nImplementation-Version: "',
        '                 + os.environ["STUB_VERSION"] + "\\n")',
        "",
    ])

    FETCH = "\n".join([
        "#!/bin/sh",
        'printf "%s\\n" "$@" > "$STUB_FETCH_ARGS"',
        'mkdir -p "$2"',
        ': > "$2/pom.xml"',
        "",
    ])

    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)
        debian = self.root / "debian"
        debian.mkdir()
        shutil.copy(CHECK, debian / "check-drugref-release.py")
        (debian / "drugref-dependencies-lock.json").write_text("{}\n", encoding="utf-8")
        self.script(debian / "fetch-drugref.sh", self.FETCH)
        # The pinned DrugRef build reads its trusted-checksum flags from the real script.
        (self.root / "scripts").mkdir()
        shutil.copy(RULES.parent.parent / "scripts/maven_trusted_checksums.py", self.root / "scripts")
        (debian / "drugref-maven-checksums").mkdir()
        (debian / "drugref-maven-checksums/checksums.sha512").write_text(
            "0" * 128 + "  g/a/1/a-1.jar\n", encoding="utf-8")
        self.maven_args = self.root / "mvn-args"
        mvn = self.script(self.root / "mvn", self.MVN)
        self.build = self.root / "build"
        self.build.mkdir()
        self.staged = self.build / "drugref2.war"
        self.fetched = self.root / "fetch-args"
        rules = RULES.read_text(encoding="utf-8").splitlines()
        begin = rules.index("ifeq ($(SKIP_DRUGREF),)", rules.index("override_dh_auto_build:"))
        recipe = rules[begin:rules.index("endif", begin) + 1]
        (self.root / "Makefile").write_text(
            f"BUILDDIR := {self.build}\nMVN := {mvn}\nMVN_FLAGS :=\n\n.PHONY: drugref\ndrugref:\n" + "\n".join(recipe) + "\n",
            encoding="utf-8")
        self.check = load_check()

    @staticmethod
    def script(path, text):
        path.write_text(text, encoding="utf-8")
        path.chmod(0o755)
        return path

    def war(self, path, version):
        with zipfile.ZipFile(path, "w") as archive:
            archive.writestr("META-INF/MANIFEST.MF", f"Manifest-Version: 1.0\nImplementation-Version: {version}\n")
        return path

    def make(self, version, ref=PIN_REF, tag="1.0.0", **env):
        clean = {k: v for k, v in os.environ.items() if not k.startswith(("DRUGREF_", "STUB_"))}
        clean.update(STUB_VERSION=version, STUB_FETCH_ARGS=str(self.fetched), STUB_MVN_ARGS=str(self.maven_args), **env)
        return subprocess.run(["make", "--no-print-directory", "drugref", f"DRUGREF_REF={ref}", f"DRUGREF_TAG={tag}"],
                              cwd=self.root, env=clean, capture_output=True, text=True)

    def staged_version(self):
        return self.check.implementation_version(self.staged) if self.staged.exists() else None

    def test_the_pinned_release_is_staged_once_it_passes_the_check(self):
        result = self.make("1.0.0")
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(self.staged_version(), "1.0.0")
        self.assertFalse((self.build / "drugref2.war.candidate").exists())
        self.assertEqual(self.fetched.read_text(encoding="utf-8").splitlines(),
                         [self.PIN_REF, str(self.build / "drugref-src"), "1.0.0"])
        # A fetched DrugRef is built only from downloads on the committed checksum list.
        arguments = self.maven_args.read_text(encoding="utf-8").splitlines()
        self.assertIn("-Daether.artifactResolver.postProcessor.trustedChecksums.failIfMissing=true", arguments)
        self.assertIn("-Daether.trustedChecksumsSource.summaryFile.basedir="
                      + str(self.root / "debian/drugref-maven-checksums"), arguments)

    def test_a_war_the_release_check_rejects_is_not_staged(self):
        self.war(self.staged, "0.9.0")
        result = self.make("1.0.1-SNAPSHOT")
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("names DrugRef release 1.0.0", result.stderr)
        self.assertIsNone(self.staged_version())

    def test_a_failed_build_leaves_no_previous_war_to_stage(self):
        self.war(self.staged, "0.9.0")
        result = self.make("1.0.0", STUB_MVN_FAIL="1")
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("the build failed", result.stderr)
        self.assertIsNone(self.staged_version())

    def test_another_ref_is_staged_without_the_release_check(self):
        result = self.make("1.0.1-SNAPSHOT", ref="some-branch", tag="")
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(self.staged_version(), "1.0.1-SNAPSHOT")
        self.assertEqual(self.fetched.read_text(encoding="utf-8").splitlines(),
                         ["some-branch", str(self.build / "drugref-src"), ""])

    def test_a_local_checkout_and_a_prebuilt_war_are_staged_as_given(self):
        checkout = self.root / "checkout"
        checkout.mkdir()
        (checkout / "pom.xml").write_text("", encoding="utf-8")
        result = self.make("1.1.0-SNAPSHOT", DRUGREF_SRC=str(checkout))
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(self.staged_version(), "1.1.0-SNAPSHOT")
        self.assertFalse(self.fetched.exists())
        # A developer's own checkout is not the pinned DrugRef, so its downloads are not pinned.
        self.assertFalse([a for a in self.maven_args.read_text(encoding="utf-8").splitlines() if "aether" in a])
        prebuilt = self.war(self.root / "prebuilt.war", "1.2.0-SNAPSHOT")
        result = self.make("unused", DRUGREF_WAR=str(prebuilt))
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(self.staged_version(), "1.2.0-SNAPSHOT")
        self.assertFalse(self.fetched.exists())

    def test_a_prebuilt_war_at_a_path_the_recipe_clears_is_staged_not_deleted(self):
        # The previous build's WAR, or the candidate a failed release check
        # left behind, may be handed back as DRUGREF_WAR.
        for name in ("drugref2.war", "drugref2.war.candidate"):
            with self.subTest(name=name):
                prebuilt = self.war(self.build / name, "1.2.0-SNAPSHOT")
                result = self.make("unused", DRUGREF_WAR=str(prebuilt))
                self.assertEqual(result.returncode, 0, result.stderr)
                self.assertEqual(self.staged_version(), "1.2.0-SNAPSHOT")
                self.assertEqual(sorted(p.name for p in self.build.iterdir()), ["drugref2.war"])

    def test_a_missing_prebuilt_war_leaves_no_previous_war_to_stage(self):
        self.war(self.staged, "0.9.0")
        result = self.make("unused", DRUGREF_WAR=str(self.root / "missing.war"))
        self.assertNotEqual(result.returncode, 0)
        self.assertIsNone(self.staged_version())
        self.assertEqual(list(self.build.iterdir()), [])


if __name__ == "__main__":
    unittest.main()
