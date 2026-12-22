# SPDX-License-Identifier: AGPL-3.0-only
# Copyright (C) 2026 CARLOS Contributors
"""Agreements between the maintainer scripts and the backup script.

These two files are written by different hands at different times and
never import each other, so a rule stated in one can quietly stop being
true in the other. The one that matters most is the credential rule: the
postrm decides which files in the import workspace are secret enough to
shred on purge, and the nightly backup decides which files it copies
into a restic repository kept for up to a year. A file can be on both
lists, and for a while `o19-derived-carlos.properties` was -- shredded
as a credential store by one script, snapshotted for a year by the
other.

Run (from the repository root):
    python3 -m unittest discover -s debian/assets/tests
"""

import ast
import importlib.util
import os
import re
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
BACKUP = ROOT / "debian" / "assets" / "bin" / "carlos-emr-backup"
POSTRM = ROOT / "debian" / "carlos-emr.postrm"


class TestCdsPublishedDocumentMode(unittest.TestCase):
    def test_installed_qualification_accepts_only_shared_group_readable_documents(self):
        spec = importlib.util.spec_from_file_location("packaged_cds_document_gate", ROOT / "scripts/ci/run-cds-performance.py")
        gate = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(gate)
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            document = root / "owned-synthetic-report.pdf"
            document.write_bytes(b"synthetic packaging proof")
            document.chmod(0o600)
            with self.assertRaises(RuntimeError):
                gate.native_document_proof(document, root)
            document.chmod(0o640)
            self.assertEqual(gate.native_document_proof(document, root),
                             (document.stat().st_size, gate.digest(document)))


def backup_excludes():
    """Every `--exclude` argument the file-set `restic backup` passes,
    with the shell variables left as written."""
    text = BACKUP.read_text(encoding="utf-8")
    # the file-set invocation only: the db and binlog runs back up a
    # working directory this script made itself and exclude nothing
    block = text.split("restic backup --tag files", 1)
    if len(block) != 2:
        raise AssertionError(
            "no `restic backup --tag files` invocation in "
            "carlos-emr-backup -- this contract has lost its subject")
    block = block[1].split('"${targets[@]}"', 1)[0]
    return re.findall(r'--exclude "([^"]+)"', block)


def postrm_shredded_names():
    """The `-name` globs the postrm shreds out of the import workspace:
    the package's own statement of what in there is a credential."""
    text = POSTRM.read_text(encoding="utf-8")
    # Match recursive traversal and older depth-limited forms. Nested
    # backup layouts and immutable source snapshots require recursion.
    m = re.search(r'find(?:\s+-P)?\s+"\$\{STATE\}/o19-import"\s+(?:-maxdepth \d+\s+)?-type f(.*?)-exec', text,
                  re.S)
    if not m:
        raise AssertionError(
            "the postrm no longer shreds the import workspace by name -- "
            "this contract has lost its subject")
    return re.findall(r"-name '([^']+)'", m.group(1))


class TestSecretsAreNotBackedUp(unittest.TestCase):

    """Anything the postrm shreds as a credential must not be inside the
    restic file set, and the extracted bundle must not be either."""

    def test_every_file_the_postrm_shreds_is_excluded(self):
        names = postrm_shredded_names()
        self.assertTrue(names, "no shredded names parsed from the postrm")
        excluded = set(backup_excludes())
        # No exemptions. `oscar.properties` sits inside the excluded
        # bundle/ today, so "the directory covers it" was true -- and it
        # left the two scripts free to disagree the moment that file is
        # written anywhere else the postrm's recursive find reaches.
        # Require both root and nested exclusions for every credential name.
        for name in names:
            for directory in ("${O19_DIR}/", "${O19_DIR}/**/"):
                self.assertIn(
                    directory + name, excluded,
                    "the postrm shreds {0} from the import workspace because it "
                    "holds credentials, but the nightly backup copies it into "
                    "the restic repository, where the retention policy keeps it "
                    "for up to a year".format(directory + name))

    def test_the_extracted_bundle_is_excluded(self):
        # bundle/ is the clinic's whole database as plaintext SQL, their
        # documents tar and their oscar.properties. It exists from the
        # moment the bundle is opened until --cleanup, which spans the
        # mandatory pre-import snapshot, so without an exclusion every
        # import guarantees an unmanaged second copy of the entire
        # pre-migration record in the repository.
        excluded = {e.rsplit("/", 1)[-1] for e in backup_excludes()}
        for name in ("bundle", "bundle-assess", "bundle-sources", "bundle-assess-sources"):
            self.assertIn(
                name, excluded,
                "the extracted bundle directory {0}/ is not excluded from "
                "the nightly backup".format(name))

    def test_the_workspace_itself_is_still_backed_up(self):
        # the exclusions must not grow into "skip the whole workspace":
        # the CSV export of o19_archive and the run ledgers exist nowhere
        # else, and a restore without the ledgers cannot resume or clean
        # up the import
        text = BACKUP.read_text(encoding="utf-8")
        self.assertIn('targets+=("${O19_DIR}")', text)
        # against the PARSED list, not the file text: every --exclude
        # line ends in a ` \` continuation, so a literal match on
        # `--exclude "${O19_DIR}"` followed by a newline could never fire
        # and the guard passed no matter what was excluded
        self.assertNotIn("${O19_DIR}", backup_excludes())


class TestTheCarlosCtlPin(unittest.TestCase):

    """The asset build reads the tag and source tests require its exact commit.

    The installed CDS resource gate always requires the fallback commit, so
    it remains mandatory even after the tag is published.
    """

    PIN = ROOT / "debian" / "carlos-ctl.pin"

    def _fields(self):
        fields = {}
        for line in self.PIN.read_text(encoding="utf-8").splitlines():
            if line and not line.startswith("#"):
                key, _, value = line.partition("=")
                fields[key] = value
        return fields

    def test_the_tag_is_a_debian_native_version(self):
        tag = self._fields().get("tag")
        self.assertRegex(tag or "", r"^\d+\.\d+\.\d+(-[A-Za-z0-9.]+)?$")

    def test_fallback_names_one_full_commit(self):
        """Require the immutable CLI source commit used by installed CI."""
        # a branch name would move under the job; a short id is ambiguous
        fallback = self._fields().get("fallback")
        self.assertRegex(fallback or "", r"^[0-9a-f]{40}$")
        self.assertEqual(set(self._fields()) - {"tag", "fallback"}, set(),
                         "unknown key in debian/carlos-ctl.pin")

    def test_the_release_build_requires_the_published_asset(self):
        fetch = (ROOT / "debian" / "fetch-carlos-ctl.sh").read_text(encoding="utf-8")
        self.assertNotIn("fallback", fetch)


class TestTheDrugrefPin(unittest.TestCase):

    """debian/drugref.pin names the DrugRef revision carlos-emr-drugref is
    built from when no DRUGREF_SRC or DRUGREF_WAR is given. debian/rules
    reads it with sed and debian/fetch-drugref.sh checks that revision out,
    so a branch name would ship different code under one package version
    and a short id can become ambiguous (#5006 moved it by hand). tag= names
    the DrugRef release that commit is; test_drugref_release.py covers how
    the build holds the two together."""

    PIN = ROOT / "debian" / "drugref.pin"

    def _fields(self):
        fields = {}
        for line in self.PIN.read_text(encoding="utf-8").splitlines():
            if line and not line.startswith("#"):
                key, _, value = line.partition("=")
                self.assertNotIn(key, fields, f"{key}= appears twice in debian/drugref.pin")
                fields[key] = value
        return fields

    def test_the_ref_names_one_full_commit(self):
        fields = self._fields()
        self.assertIn("ref", fields, "debian/drugref.pin must hold exactly one ref= line")
        self.assertEqual(set(fields) - {"ref", "tag"}, set(), "unknown key in debian/drugref.pin")
        self.assertRegex(fields["ref"], r"^[0-9a-f]{40}$")

    def test_the_pin_names_a_drugref_release(self):
        # Without tag= the build takes the ref as given and checks neither the
        # release nor the WAR's stamp; drugref2026's release workflow
        # publishes only these tag shapes.
        fields = self._fields()
        self.assertIn("tag", fields, "debian/drugref.pin must name the DrugRef release in tag=")
        self.assertRegex(fields["tag"], r"^\d+\.\d+\.\d+(-[0-9A-Za-z.]+)?$")

    def test_the_build_reads_the_ref_the_way_the_pin_writes_it(self):
        rules = (ROOT / "debian" / "rules").read_text(encoding="utf-8")
        self.assertIn("DRUGREF_REF ?= $(shell sed -n 's/^ref=//p' debian/drugref.pin)", rules)
        self.assertIn('debian/fetch-drugref.sh "$(DRUGREF_REF)"', rules)


class TestPinnedCliWorkflowCheckout(unittest.TestCase):
    """Run both workflow checkout steps against a local Git repository."""

    WORKFLOWS = (ROOT / ".github/workflows/debian-python-tests.yml",
                 ROOT / ".github/workflows/script-regressions.yml")
    TAG = "1.1.0"

    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)
        self.mirror = self.root / "mirror"
        self.mirror.mkdir()
        self.git("init", "--quiet", "--initial-branch", "main")
        self.git("config", "user.name", "CARLOS workflow fixture")
        self.git("config", "user.email", "fixture@example.invalid")
        self.git("config", "commit.gpgsign", "false")
        (self.mirror / "version.txt").write_text("original fixture revision\n", encoding="utf-8")
        self.git("add", "version.txt")
        self.git("commit", "--quiet", "-m", "First fixture revision")
        self.expected = self.git("rev-parse", "HEAD")
        (self.mirror / "version.txt").write_text("other fixture revision\n", encoding="utf-8")
        self.git("commit", "--quiet", "-am", "Other fixture revision")
        self.other = self.git("rev-parse", "HEAD")
        self.pin = self.root / "debian/carlos-ctl.pin"
        self.pin.parent.mkdir()
        self.pin.write_text(f"tag={self.TAG}\nfallback={self.expected}\n", encoding="utf-8")
        scripts = self.root / "scripts/ci"
        scripts.mkdir(parents=True)
        for name in ("carlos_ctl_pin.py", "git_environment.py", "run-pinned-carlos-ctl-suite.py"):
            shutil.copyfile(ROOT / "scripts/ci" / name, scripts / name)
        self.config = self.root / "git-config"
        self.use_mirror(self.mirror)

    def git(self, *args, source=None):
        return subprocess.check_output(["git", *args], cwd=source or self.mirror, text=True).strip()

    def use_mirror(self, mirror):
        self.config.write_text(
            f'[url "{mirror.as_uri()}"]\n\tinsteadOf = https://github.com/carlos-emr/carlos-ctl.git\n',
            encoding="utf-8")

    def run_checkout(self, workflow):
        text = workflow.read_text(encoding="utf-8")
        match = re.search(
            r"^      - name: Check out the pinned carlos-ctl release\n"
            r"        run: (.+)$", text, re.M)
        self.assertIsNotNone(match, workflow.name)
        destination = self.root / workflow.stem
        result = subprocess.run(
            ["bash", "-e", "-c", match.group(1)], cwd=self.root,
            env={**os.environ, "CARLOS_CTL_SRC": str(destination), "GIT_ALLOW_PROTOCOL": "file",
                 "GIT_CONFIG_GLOBAL": str(self.config), "GIT_CONFIG_NOSYSTEM": "1"},
            capture_output=True, text=True)
        return result, destination

    def test_published_annotated_tag_matches_the_pinned_commit(self):
        self.git("tag", "-a", self.TAG, "-m", "Fixture release", self.expected)
        for workflow in self.WORKFLOWS:
            with self.subTest(workflow=workflow.name):
                result, destination = self.run_checkout(workflow)
                self.assertEqual(result.returncode, 0, result.stderr)
                self.assertEqual(self.git("rev-parse", "HEAD", source=destination), self.expected)
                self.assertIn(f"verified at {self.expected}", result.stdout)

    def test_published_prerelease_tag_matches_the_pinned_commit(self):
        tag = f"{self.TAG}-rc1"
        self.pin.write_text(f"tag={tag}\nfallback={self.expected}\n", encoding="utf-8")
        self.git("tag", tag, self.expected)
        result, destination = self.run_checkout(self.WORKFLOWS[0])
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(self.git("rev-parse", "HEAD", source=destination), self.expected)

    def test_moved_tag_is_rejected_even_when_the_pin_remains_fetchable(self):
        self.git("tag", "-a", self.TAG, "-m", "Original fixture release", self.expected)
        self.git("tag", "-f", "-a", self.TAG, "-m", "Moved fixture release", self.other)
        for workflow in self.WORKFLOWS:
            with self.subTest(workflow=workflow.name):
                result, destination = self.run_checkout(workflow)
                self.assertNotEqual(result.returncode, 0)
                self.assertIn(f"is at {self.other}. carlos-ctl.pin requires {self.expected}", result.stderr)
                self.assertFalse(destination.exists())

    def test_missing_tag_uses_the_exact_commit_even_with_a_same_named_branch(self):
        self.git("branch", self.TAG, self.other)
        for workflow in self.WORKFLOWS:
            with self.subTest(workflow=workflow.name):
                result, destination = self.run_checkout(workflow)
                self.assertEqual(result.returncode, 0, result.stderr)
                self.assertEqual(self.git("rev-parse", "HEAD", source=destination), self.expected)
                self.assertIn(f"::warning::carlos-ctl tag {self.TAG} is unpublished", result.stdout)

    def test_remote_failure_is_not_treated_as_an_unpublished_tag(self):
        self.use_mirror(self.root / "missing-mirror")
        for workflow in self.WORKFLOWS:
            with self.subTest(workflow=workflow.name):
                result, destination = self.run_checkout(workflow)
                self.assertNotEqual(result.returncode, 0)
                self.assertIn("ls-remote", result.stderr)
                self.assertNotIn("::warning::", result.stdout)
                self.assertFalse(destination.exists())

    def test_pin_requires_one_full_commit_even_when_tag_exists(self):
        self.git("tag", self.TAG, self.expected)
        for fallback in ("", "fallback=1234567\n", f"fallback={self.expected}\nfallback={self.other}\n"):
            self.pin.write_text(f"tag={self.TAG}\n{fallback}", encoding="utf-8")
            with self.subTest(fallback=fallback):
                result, destination = self.run_checkout(self.WORKFLOWS[0])
                self.assertNotEqual(result.returncode, 0)
                self.assertIn("::error::", result.stderr)
                self.assertFalse(destination.exists())

    def test_unpublishable_release_tags_are_rejected_before_checkout(self):
        for workflow, suffix in zip(self.WORKFLOWS, ("rc..1", "rc"), strict=True):
            tag = f"{self.TAG}-{suffix}"
            with self.subTest(tag=tag):
                self.pin.write_text(f"tag={tag}\nfallback={self.expected}\n", encoding="utf-8")
                result, destination = self.run_checkout(workflow)
                self.assertNotEqual(result.returncode, 0)
                self.assertIn("must name a carlos-ctl release tag", result.stderr)
                self.assertFalse(destination.exists())

    def test_pinned_suite_rejects_a_moved_local_tag_even_at_the_pinned_head(self):
        self.git("tag", self.TAG, self.other)
        self.git("checkout", "--quiet", "--detach", self.expected)
        result = subprocess.run(
            [sys.executable, "scripts/ci/run-pinned-carlos-ctl-suite.py", "--output", "out.json"],
            cwd=self.root, env={**os.environ, "CARLOS_CTL_SRC": str(self.mirror)},
            capture_output=True, text=True)
        self.assertNotEqual(result.returncode, 0)
        self.assertIn(f"is at {self.other}. carlos-ctl.pin requires {self.expected}", result.stderr)
        self.assertFalse((self.root / "out.json").exists())


class TestDebianPythonDependencyLock(unittest.TestCase):
    def test_workflow_requires_wheel_hashes_for_bcrypt(self):
        workflow = (ROOT / ".github/workflows/debian-python-tests.yml").read_text(encoding="utf-8")
        lock = ROOT / "debian/assets/tests/requirements.txt"
        self.assertIn(f"--require-hashes --only-binary=:all: -r {lock.relative_to(ROOT)}", workflow)
        self.assertRegex(lock.read_text(encoding="utf-8"),
                         r"(?m)^bcrypt==[0-9.]+ \\\n    --hash=sha256:[0-9a-f]{64}$")


class TestPostinstLintianBashismOverrides(unittest.TestCase):
    """#6336: each possible-bashism override names text the postinst still has.

    checkbashisms misreads embedded Python method calls as shell function
    declarations. A stale override (for code since removed) or a wildcard one
    silently widens the suppression, and lintian only runs in the package
    workflows, so the pairing is pinned here.
    """

    OVERRIDES = ROOT / "debian" / "carlos-emr.lintian-overrides"
    POSTINST = ROOT / "debian" / "carlos-emr.postinst"
    TAG = "possible-bashism-in-maintainer-script"
    NGINX_PATTERNS = (
        "link.lstat()", "link.unlink()", "query.stdout.splitlines()",
        "usedforsecurity=False).hexdigest()",
    )

    def bashism_overrides(self):
        found = []
        for number, line in enumerate(self.OVERRIDES.read_text(encoding="utf-8").splitlines(), 1):
            if line.lstrip().startswith("#") or self.TAG not in line:
                continue
            match = re.fullmatch(self.TAG + r" '([^']*)' \[([^\]]+)\]", line.strip())
            self.assertIsNotNone(match, f"line {number} is not '<tag> '<pattern>' [<scope>]': {line!r}")
            found.append((number, match.group(1), match.group(2)))
        return found

    def nginx_heredoc(self):
        text = self.POSTINST.read_text(encoding="utf-8")
        match = re.search(r"<<'NGINX_DEFAULT_SITE'\n(.*?)\nNGINX_DEFAULT_SITE\n", text, re.S)
        self.assertIsNotNone(match, "quoted NGINX_DEFAULT_SITE heredoc is missing from the postinst")
        return match.group(1)

    def test_each_override_matches_an_executable_python_call(self):
        postinst = self.POSTINST.read_text(encoding="utf-8")
        bind_ip = re.search(r'BIND_IP="\$\([^\n]*python3 -c \'\n(.*?)\n\' 2>/dev/null', postinst, re.S)
        self.assertIsNotNone(bind_ip, "BIND_IP normalization command is missing")
        calls = {
            ast.get_source_segment(body, node)
            for body in (self.nginx_heredoc(), bind_ip.group(1))
            for node in ast.walk(ast.parse(body))
            if isinstance(node, ast.Call)
        }
        for number, pattern, _scope in self.bashism_overrides():
            with self.subTest(line=number, pattern=pattern):
                self.assertTrue(any(call.endswith(pattern) for call in calls), pattern)

    def test_overrides_are_scoped_to_the_postinst_and_never_bare_wildcards(self):
        for number, pattern, scope in self.bashism_overrides():
            with self.subTest(line=number, pattern=pattern):
                self.assertEqual(scope, "postinst:*")
                self.assertGreaterEqual(len(pattern.strip("*? ")), 8)
                self.assertNotIn("*", pattern.replace("sys.stdin.read().strip()", ""))

    def test_nginx_default_site_overrides_are_exactly_the_four_python_calls(self):
        patterns = [pattern for _n, pattern, _s in self.bashism_overrides()]
        heredoc = self.nginx_heredoc()
        for pattern in self.NGINX_PATTERNS:
            with self.subTest(pattern=pattern):
                self.assertEqual(patterns.count(pattern), 1)
                self.assertIn(pattern, heredoc)
        self.assertNotIn("configuration.flush()", patterns)
        self.assertEqual(sorted(patterns),
                         sorted(list(self.NGINX_PATTERNS) + ["sys.stdin.read().strip()"]))


class TestRulesShipTheConfigurationPreflight(unittest.TestCase):
    """#6133 / #6336: debian/rules builds and installs both preflight artifacts.

    The service unit runs the root wrapper before start and the JVM loads the
    jar as an agent, so a package without either fails to start; only the
    installed lifecycle lanes would otherwise notice a wrong rules line.
    """

    RULES = ROOT / "debian" / "rules"

    def rules(self):
        return self.RULES.read_text(encoding="utf-8")

    def test_build_target_runs_the_preflight_jar_script_that_exists(self):
        text = self.rules()
        target = re.search(r"^override_dh_auto_build:.*?(?=^\S)", text, re.S | re.M)
        self.assertIsNotNone(target)
        self.assertIn("sh $(CURDIR)/debian/build-configuration-preflight.sh $(BUILDDIR)", target.group(0))
        self.assertTrue((ROOT / "debian" / "build-configuration-preflight.sh").is_file())

    def install_recipe(self):
        target = re.search(r"^override_dh_auto_install:.*?(?=^\S|\Z)", self.rules(), re.S | re.M)
        self.assertIsNotNone(target)
        return "\n".join(line for line in target.group(0).splitlines()
                         if line.startswith("\t") and not line.lstrip().startswith("#"))

    def test_wrapper_is_installed_executable_from_a_source_that_exists(self):
        self.assertIn("install -m 0755 debian/assets/bin/carlos-emr-config-preflight $(STAGE)/$(LIBDIR)/",
                      self.install_recipe())
        self.assertTrue((ROOT / "debian" / "assets" / "bin" / "carlos-emr-config-preflight").is_file())

    def test_jar_is_installed_non_executable_under_the_shared_lib_directory(self):
        self.assertIn(
            "install -m 0644 $(BUILDDIR)/carlos-configuration-preflight.jar $(STAGE)/$(SHAREDIR)/lib/",
            self.install_recipe())
        script = (ROOT / "debian" / "build-configuration-preflight.sh").read_text(encoding="utf-8")
        self.assertIn("carlos-configuration-preflight.jar", script)


class TestControlDeclaresTheJvmFontLibraries(unittest.TestCase):
    """#6485: the JVM font manager's native libraries stay explicit Depends.

    libharfbuzz0b and libfreetype6 are only Recommends of openjdk-25-jre-headless,
    so on a --no-install-recommends install they would arrive solely through the
    renderer's libpango-1.0-0 chain. Without them libfontmanager.so cannot load
    and every Jasper, OpenPDF and AWT font call fails.
    """

    CONTROL = ROOT / "debian" / "control"
    LIBRARIES = ("libharfbuzz0b", "libfreetype6")

    def carlos_emr_depends(self, control):
        stanza = next(s for s in control.split("\n\n")
                      if re.search(r"^Package: carlos-emr$", s, re.M))
        block = re.search(r"^Depends:([^\n]*(?:\n[ \t#][^\n]*)*)", stanza, re.M)
        self.assertIsNotNone(block)
        relations = " ".join(line.strip() for line in block.group(1).splitlines()
                             if not line.startswith("#"))
        names = []
        for relation in relations.split(","):
            relation = relation.strip()
            if relation and "|" not in relation:
                names.append(relation.split()[0])
        return names

    def test_font_libraries_are_explicit_depends_of_carlos_emr(self):
        depends = self.carlos_emr_depends(self.CONTROL.read_text(encoding="utf-8"))
        for library in self.LIBRARIES:
            with self.subTest(library=library):
                self.assertIn(library, depends)

    def test_wrapped_alternatives_do_not_count_as_required_dependencies(self):
        control = """Package: carlos-emr
Depends: libharfbuzz0b
# This is still part of the same comma-separated dependency relation.
 | replacement-library, libfreetype6 (>= 2)
"""
        self.assertEqual(self.carlos_emr_depends(control), ["libfreetype6"])


class TestOperatorDocsNameEveryReleasePackage(unittest.TestCase):
    """The download steps list every .deb a release needs, by name.

    2026.08.0-beta11 added the two ModSecurity backport packages. The download
    commands still listed the three files beta10 needed, with the new ones in a
    paragraph below, and apt refuses that set: Ubuntu 26.04 has no
    libmodsecurity3t64 (>= 3.0.17) to fetch. The set comes from debian/control,
    the pinned carlos-ctl release and debian/modsecurity.pin, so a package added
    to a release fails here until the operator is told to download it.
    """

    README = ROOT / "debian" / "carlos-emr.README.Debian"
    GUIDE = ROOT / "docs" / "install-deb.md"

    def release_packages(self):
        control = (ROOT / "debian" / "control").read_text(encoding="utf-8")
        names = re.findall(r"^Package: (\S+)$", control, re.M) + ["carlos-ctl"]
        if (ROOT / "debian" / "modsecurity.pin").exists():
            build = (ROOT / "debian" / "build-modsecurity.sh").read_text(encoding="utf-8")
            names += re.search(r"^for name in (.+); do$", build, re.M).group(1).split()
        return names

    def test_the_package_set_is_the_one_a_release_publishes(self):
        self.assertEqual(sorted(self.release_packages()),
                         ["carlos-ctl", "carlos-emr", "carlos-emr-drugref",
                          "libmodsecurity-dev", "libmodsecurity3t64"])

    def test_the_readme_download_command_fetches_every_package_and_checksum(self):
        text = self.README.read_text(encoding="utf-8")
        command = re.search(r"^  wget (?:.*\\\n)*.*$", text, re.M).group(0)
        for name in self.release_packages():
            with self.subTest(package=name):
                assets = re.findall(rf"\$R/{re.escape(name)}_\S+", command)
                self.assertEqual(len(assets), 2, assets)
                self.assertEqual(assets[1], assets[0] + ".sha256")

    def test_the_install_guide_lists_every_package(self):
        text = self.GUIDE.read_text(encoding="utf-8")
        install = text.split("\n## Install\n", 1)[1].split("\n## ", 1)[0]
        listed = re.findall(r"^- `([a-z0-9-]+)_<[a-z-]+>_(?:amd64|all)\.deb`$", install, re.M)
        self.assertEqual(sorted(listed), sorted(self.release_packages()))


if __name__ == "__main__":
    unittest.main()
