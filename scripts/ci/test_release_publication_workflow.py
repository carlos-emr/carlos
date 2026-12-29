# Copyright (C) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Run the release workflow's final Bash and server digest check against a local draft."""
import hashlib
import json
import os
from pathlib import Path
import re
import shlex
import subprocess
import sys
import tempfile
import textwrap
import unittest
import zipfile

from modsecurity_packages import versions as modsecurity_versions
from transaction_sbom import add_component, describe_jstl

ROOT = Path(__file__).resolve().parents[2]
REPO = "test/release"
PUBLISH = "Publish the release"
SKIP = "Skip if the release is already finalized"
CHECKOUT = "Checkout the tagged source"
TRUST = "Trust the tagged checkout for later git commands"
WAR = "Download and verify the release WAR"


def steps(filename):
    source = (ROOT / ".github/workflows" / filename).read_text()
    return dict(re.findall(r"^      - name: ([^\n]+)\n(.*?)(?=^      - |\Z)", source, re.M | re.S))


def fake_gh(args):
    state_file = Path(os.environ["TEST_RELEASE_STATE"])
    state = json.loads(state_file.read_text())
    endpoint = f"repos/{REPO}/releases"
    if args == ["api", "--paginate", "--slurp", endpoint + "?per_page=100"]:
        print(json.dumps([[{"id": 23, "tag_name": state["tag"], "draft": state["draft"]}]]))
    elif args == ["api", "--paginate", "--slurp", endpoint + "/23/assets?per_page=100"]:
        print(json.dumps([state["assets"]]))
    elif (args[:4] == ["api", "--paginate", endpoint + "?per_page=100", "--jq"]
          and len(args) == 5):
        print(*state["stable"], sep="\n")
    elif args[:5] == ["release", "view", state["tag"], "--repo", REPO]:
        print(str(state["draft"]).lower())
        for asset in state["assets"]:
            print(asset["name"])
    elif args[:5] == ["release", "edit", state["tag"], "--repo", REPO] and state["draft"]:
        state["edits"].append(args[5:])
        state["draft"] = False
        state_file.write_text(json.dumps(state))
    elif args[:5] == ["release", "download", state["tag"], "--repo", REPO]:
        war = f"carlos-{state['tag']}.war"
        if args[5:9] != ["--pattern", war, "--pattern", war + ".sha256"] or args[9:10] != ["--dir"]:
            raise SystemExit("Unexpected WAR download from the local release fixture: " + repr(args))
        folder = Path(args[10])
        folder.mkdir(parents=True, exist_ok=True)
        data = b"synthetic release WAR\n"
        (folder / war).write_bytes(data)
        (folder / (war + ".sha256")).write_text(f"{hashlib.sha256(data).hexdigest()}  {war}\n")
    elif args[:2] == ["attestation", "verify"]:
        state.setdefault("attestations", []).append(args[2:])
        state_file.write_text(json.dumps(state))
    else:
        raise SystemExit("Unexpected CLI request to the local release fixture: " + repr(args))


class ReleaseWorkflowTest(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.folder = Path(temporary.name)
        self.assets = self.folder / "download"
        self.assets.mkdir()
        self.state = self.folder / "state.json"
        self.envfile = self.folder / "github-env"
        gh = self.folder / "gh"
        gh.write_text("#!/bin/sh\nexec " + shlex.join([sys.executable, str(Path(__file__).resolve()), "--fake-gh"]) + ' "$@"\n')
        gh.chmod(0o700)
        self.workflow = steps("deb-packages.yml")

    def draft(self, tag, stable=()):
        version = tag.replace("-", ".")
        pin = next(line[4:] for line in (ROOT / "debian/carlos-ctl.pin").read_text().splitlines() if line.startswith("tag="))
        names = [f"carlos-{tag}.war", f"carlos-{tag}-cyclonedx.json", f"carlos-emr_{version}_amd64.deb",
                 f"carlos-emr-drugref_{version}_all.deb", f"carlos-ctl_{pin.replace('-', '.')}_all.deb"]
        names += [f"{name}_{version.replace('~', '.')}_amd64.deb" for name, version in modsecurity_versions().items()]
        remote = []
        for name in names:
            contents = f"synthetic {name}\n".encode()
            checksum = hashlib.sha256(contents).hexdigest()
            for path, data in ((name, contents), (name + ".sha256", f"{checksum}  {name}\n".encode())):
                (self.assets / path).write_bytes(data)
                remote.append({"name": path, "digest": "sha256:" + hashlib.sha256(data).hexdigest(), "state": "uploaded"})
        state = {"tag": tag, "draft": True, "assets": remote, "stable": list(stable), "edits": []}
        self.state.write_text(json.dumps(state))
        return state

    def run_step(self, name, tag, git_env=None):
        block = self.workflow[name].split("        run: |\n", 1)[1]
        command = textwrap.dedent(block).replace("/tmp/release-gate/bin/python", shlex.quote(sys.executable))
        command = command.replace("/tmp/promotion-assets", shlex.quote(str(self.assets)))
        command = command.replace("/tmp/release-war", shlex.quote(str(self.folder / "release-war")))
        inherited = os.environ
        if git_env is not None:
            # Only the test's own git configuration: an inherited GIT_* setting could trust the
            # fixture repository or point git somewhere else.
            inherited = {key: value for key, value in os.environ.items() if not key.startswith("GIT_")}
        env = {**inherited, "PATH": str(self.folder) + os.pathsep + os.environ["PATH"],
               "RELEASE_TAG": tag, "REPO": REPO, "GITHUB_ENV": str(self.envfile), "TEST_RELEASE_STATE": str(self.state),
               **(git_env or {})}
        return subprocess.run(["bash", "-c", command], cwd=ROOT, env=env, capture_output=True, text=True, timeout=30)

    def test_war_is_stamped_and_hashed_in_writable_release_staging(self):
        tag = "2030.08.0-beta1"
        commit = "a" * 40
        target = self.folder / "target"
        target.mkdir()
        war_name = f"carlos-{tag}.war"
        source = target / war_name
        properties = "WEB-INF/classes/carlos-build.properties"
        with zipfile.ZipFile(source, "w") as archive:
            archive.writestr(properties, "build.job=standalone\nbuild.number=1\n")
            archive.writestr("WEB-INF/classes/buildNumber.properties", f"git-sha-1={commit}\n")
        original = source.read_bytes()
        sbom_name = f"carlos-{tag}-cyclonedx.json"
        jar = ROOT / "local_repo/io/github/carlos_emr/carlos-jstl/1.0.0/carlos-jstl-1.0.0.jar"
        jstl = {"name": "carlos-jstl", "group": "io.github.carlos_emr", "version": "1.0.0", "bom-ref": "jstl",
                "hashes": [{"alg": "SHA-256", "content": hashlib.sha256(jar.read_bytes()).hexdigest()}]}
        (target / sbom_name).write_text(json.dumps({
            "bomFormat": "CycloneDX", "specVersion": "1.6",
            "metadata": {"component": {"bom-ref": "carlos"}},
            "components": [{"name": "hibernate-core", "bom-ref": "hibernate"}, jstl],
            "dependencies": [{"ref": "carlos", "dependsOn": ["hibernate", "jstl"]}],
        }))
        target.chmod(0o555)
        self.addCleanup(target.chmod, 0o755)
        (self.folder / "debian").symlink_to(ROOT / "debian", target_is_directory=True)
        # The step reads the pinned Maven download list before the container build.
        for tree in ("scripts", ".mvn"):
            (self.folder / tree).symlink_to(ROOT / tree, target_is_directory=True)
        (self.folder / "pom.xml").write_text(
            f'<project xmlns="http://maven.apache.org/POM/4.0.0"><version>{tag}</version></project>')

        block = steps("publish-release.yml")["Build the WAR and CycloneDX SBOM from a clean checkout"]
        shell = textwrap.dedent(block.split("        run: |\n", 1)[1])
        # The read-only target above stands in for the completed container build.
        result = subprocess.run(["bash", "-c", "docker() { return 0; }\n" + shell], cwd=self.folder,
                                env={**os.environ, "RELEASE_TAG": tag, "TAG_COMMIT": commit,
                                     "GITHUB_WORKSPACE": str(self.folder)}, capture_output=True, text=True, timeout=30)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(source.read_bytes(), original)
        staged = self.folder / "release-assets"
        with zipfile.ZipFile(staged / war_name) as archive:
            self.assertEqual(archive.read(properties).decode().splitlines(),
                             ["build.job=carlos-emr-deb", "build.number=2030.08.0~beta1"])
        staged_bom = json.loads((staged / sbom_name).read_text())
        hibernate, provider, subset = staged_bom["components"]
        self.assertEqual(provider["licenses"], [{"license": {"id": "Apache-2.0"}}])
        self.assertIn("GlassFish JSTL 3.0.1", provider["description"])
        provider["hashes"] = []
        with self.assertRaisesRegex(ValueError, "JSTL SBOM hash"):
            describe_jstl(staged_bom)
        staged_bom["components"].append({"name": "jakarta.servlet.jsp.jstl"})
        with self.assertRaisesRegex(ValueError, "only the CARLOS JSTL"):
            describe_jstl(staged_bom)
        self.assertEqual(hibernate["name"], "hibernate-core")
        self.assertEqual(subset["licenses"], [{"license": {"id": "Apache-2.0"}}])
        self.assertEqual(subset["bom-ref"], "pkg:generic/apache/tomcat@11.0.29#java/jakarta/transaction")
        subset_dir = ROOT / "third-party/tomcat-transaction"
        self.assertIn(subset["externalReferences"][1]["url"], (subset_dir / "README.md").read_text())
        self.assertIn("Files: third-party/tomcat-transaction/src/*", (ROOT / "debian/copyright").read_text())
        self.assertEqual(staged_bom["dependencies"], [
            {"ref": "carlos", "dependsOn": ["hibernate", "jstl", subset["bom-ref"]]},
            {"ref": subset["bom-ref"], "dependsOn": []},
        ])
        for name in (war_name, sbom_name):
            checksum = hashlib.sha256((staged / name).read_bytes()).hexdigest()
            self.assertEqual((staged / (name + ".sha256")).read_text(), f"{checksum}  {name}\n")

    def test_transaction_inventory_rejects_an_unlinked_or_competing_provider(self):
        bom = {"bomFormat": "CycloneDX", "specVersion": "1.6",
               "metadata": {"component": {"bom-ref": "carlos"}},
               "components": [], "dependencies": []}
        with self.assertRaisesRegex(ValueError, "CARLOS dependency graph"):
            add_component(bom)
        bom["dependencies"] = [{"ref": "carlos", "dependsOn": ["hibernate"]}]
        for name in ("jakarta.transaction-api", "sardine-api"):
            bom["components"] = [{"name": name, "bom-ref": name}]
            with self.assertRaisesRegex(ValueError, "duplicate transaction component"):
                add_component(bom)
        bom["components"] = [{"name": "hibernate-core", "bom-ref": "hibernate"}]
        add_component(bom)
        with self.assertRaisesRegex(ValueError, "duplicate transaction component"):
            add_component(bom)

    def test_normal_dispatch_builds_and_checks_every_asset_before_shared_publication(self):
        upstream = steps("publish-release.yml")
        create = "Create or resume the draft release"
        upload = "Upload and verify release assets"
        dispatch = "Dispatch the Debian package build that finalizes the release"
        self.assertEqual([name for name in upstream if name in (create, upload, dispatch)], [create, upload, dispatch])
        self.assertIn("--draft\n", upstream[create])
        self.assertIn("gh workflow run deb-packages.yml", upstream[dispatch])
        self.assertIn('--ref "refs/tags/$RELEASE_TAG"', upstream[dispatch])
        self.assertNotIn("qualification_run_id=", upstream[dispatch])

        stages = ["Download and verify the release WAR", "Build the packages", "Lintian gate", "Attest package provenance",
                  "Add the pinned carlos-ctl package to the release assets", "Upload and verify the release assets",
                  "Verify every completed draft asset before publication"]
        qualified = "Verify readiness before final publication (also on direct dispatch and retries)"
        self.assertEqual([name for name in self.workflow if name in (*stages, PUBLISH)], [*stages, PUBLISH])
        for name in stages:
            with self.subTest(step=name):
                self.assertIn("        if: env.SKIP != 'true' && env.QUALIFICATION_RUN == ''\n", self.workflow[name])
        self.assertIn("release_publication.py verify-assets", self.workflow[stages[-1]])
        self.assertIn("        if: env.SKIP != 'true' && env.QUALIFICATION_RUN != ''\n", self.workflow[qualified])
        self.assertIn("release_publication.py promote", self.workflow[qualified])
        self.assertLess(list(self.workflow).index(qualified), list(self.workflow).index(PUBLISH))
        self.assertIn("        if: env.SKIP != 'true'\n", self.workflow[PUBLISH])

    def test_prerelease_publishes_once_and_retry_detects_immutable_release(self):
        tag = "2030.08.0-beta1"
        self.draft(tag)
        result = self.run_step(PUBLISH, tag)
        self.assertEqual(result.returncode, 0, result.stderr)
        state = json.loads(self.state.read_text())
        self.assertFalse(state["draft"])
        self.assertEqual(state["edits"], [["--draft=false", "--prerelease=true", "--latest=false"]])
        result = self.run_step(SKIP, tag)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(self.envfile.read_text().strip(), "SKIP=true")
        self.assertEqual(json.loads(self.state.read_text())["edits"], state["edits"])

    def test_published_release_missing_one_backport_is_incomplete(self):
        tag = "2030.08.0-beta1"
        state = self.draft(tag)
        state["draft"] = False
        state["assets"] = [asset for asset in state["assets"] if not asset["name"].startswith("libmodsecurity-dev_")]
        self.state.write_text(json.dumps(state))
        result = self.run_step(SKIP, tag)
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("libmodsecurity-dev_", result.stdout)

    def test_late_missing_or_changed_draft_asset_prevents_publication_until_a_valid_retry(self):
        tag = "2030.08.0-rc1"
        original = self.draft(tag)
        for change in ("missing", "changed"):
            with self.subTest(change=change):
                state = json.loads(json.dumps(original))
                if change == "missing":
                    state["assets"].pop()
                else:
                    state["assets"][0]["digest"] = "sha256:" + "0" * 64
                self.state.write_text(json.dumps(state))
                result = self.run_step(PUBLISH, tag)
                self.assertNotEqual(result.returncode, 0)
                self.assertIn("Draft assets changed", result.stdout)
                self.assertEqual(json.loads(self.state.read_text()), state)
        self.state.write_text(json.dumps(original))
        result = self.run_step(PUBLISH, tag)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertFalse(json.loads(self.state.read_text())["draft"])

    def test_stable_latest_pointer_moves_only_for_the_newest_line(self):
        tag = "2030.08.1"
        for published, flag in (("2030.07.5", "--latest"), ("2030.09.0", "--latest=false")):
            with self.subTest(published=published):
                self.draft(tag, [published])
                result = self.run_step(PUBLISH, tag)
                self.assertEqual(result.returncode, 0, result.stderr)
                self.assertEqual(json.loads(self.state.read_text())["edits"], [["--draft=false", "--prerelease=false", flag]])

    def test_container_checkout_is_trusted_before_any_git_command(self):
        # The job runs as root in a container while the runner owns the workspace, so git refuses
        # the checkout once actions/checkout's own step is over: 2026.08.0-beta10's final asset
        # check failed on its git worktree that way.
        source = (ROOT / ".github/workflows/deb-packages.yml").read_text()
        self.assertIn("\n    container:\n", source)
        names = list(self.workflow)
        self.assertEqual(names[names.index(CHECKOUT) + 1], TRUST)
        self.assertEqual(textwrap.dedent(self.workflow[TRUST].split("        run: |\n", 1)[1]).strip(),
                         'git config --global --add safe.directory "$GITHUB_WORKSPACE"')
        # git substituted into another command's arguments fails silently (the WAR check once
        # verified with an empty --source-digest); an assignment stops the step under set -e.
        for match in re.finditer(r"\$\(git\b", source):
            with self.subTest(line=source.count("\n", 0, match.start()) + 1):
                self.assertRegex(source[:match.start()].rsplit("\n", 1)[-1], r"(?:^|\s)[A-Za-z_][A-Za-z0-9_]*=$")

    def test_war_provenance_names_the_checked_out_commit_or_stops(self):
        tag = "2030.08.0-beta1"
        self.draft(tag)
        source = Path(os.path.realpath(self.folder)) / "source"
        setup = {**{key: value for key, value in os.environ.items() if not key.startswith("GIT_")},
                 "GIT_CONFIG_GLOBAL": os.devnull, "GIT_CONFIG_NOSYSTEM": "1"}
        subprocess.run(["git", "init", "-q", str(source)], env=setup, check=True)
        subprocess.run(["git", "-C", str(source), "-c", "user.name=CARLOS CI", "-c", "user.email=ci@example.invalid",
                        "-c", "commit.gpgsign=false", "commit", "-q", "--allow-empty", "-m", "tagged source"],
                       env=setup, check=True)
        commit = subprocess.run(["git", "-C", str(source), "rev-parse", "HEAD"], env=setup, check=True,
                                capture_output=True, text=True).stdout.strip()
        # As in the release container: git takes the checkout for another user's, and only the
        # job's own global configuration can trust it.
        container = {"GIT_TEST_ASSUME_DIFFERENT_OWNER": "1", "GIT_CONFIG_GLOBAL": str(self.folder / "gitconfig"),
                     "GIT_CONFIG_NOSYSTEM": "1", "GITHUB_WORKSPACE": str(source)}

        result = self.run_step(WAR, tag, container)
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("dubious ownership", result.stderr)
        self.assertNotIn("attestations", json.loads(self.state.read_text()))

        for name in (TRUST, WAR):
            result = self.run_step(name, tag, container)
            self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(json.loads(self.state.read_text())["attestations"], [[
            f"carlos-{tag}.war", "--repo", REPO, "--signer-workflow", f"{REPO}/.github/workflows/publish-release.yml",
            "--source-digest", commit]])


if __name__ == "__main__":
    if sys.argv[1:2] == ["--fake-gh"]:
        fake_gh(sys.argv[2:])
    else:
        unittest.main()
