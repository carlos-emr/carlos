# SPDX-License-Identifier: AGPL-3.0-or-later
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
import hashlib
import importlib.util
import os
import re
import shutil
import subprocess
import sys
import tempfile
import tomllib
import unittest
from pathlib import Path
from unittest import mock

ROOT = Path(__file__).resolve().parents[3]
BACKUP = ROOT / "debian" / "assets" / "bin" / "carlos-emr-backup"
POSTRM = ROOT / "debian" / "carlos-emr.postrm"


class TestCdsPublishedDocumentMode(unittest.TestCase):
    def test_installed_qualification_accepts_only_shared_group_readable_documents(self):
        spec = importlib.util.spec_from_file_location("packaged_cds_document_gate", ROOT / "scripts/ci/run-cds-performance.py")
        gate = importlib.util.module_from_spec(spec)
        with mock.patch.object(sys, "path", [str(ROOT / "scripts/ci"), *sys.path]):  # it imports its neighbours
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


FAKE_TOOLS = {
    # Lists a snapshot as restic does: a link is a link, and nothing behind it is taken.
    "restic": """
state="${HOME_DIR}/snapshots"; mkdir -p "${state}"; command="$1"; shift
places=(); tag=""
while [ $# -gt 0 ]; do
    case "$1" in
        --tag) tag="$2"; shift ;;
        --host|--exclude|--keep-*) shift ;;
        --target) target="$2"; shift ;;
        *) places+=("$1") ;;
    esac
    shift
done
case "${command} ${tag}" in
    "cat ") [ -e "${state}/config" ] ;;
    "init ") touch "${state}/config" ;;
    "backup files") printf '%s\\n' "${places[@]}" > "${state}/places"; find "${places[@]}" > "${state}/files" ;;
    "backup db") cp "${places[@]}" "${state}/db.sql" ;;
    "restore db") cp "${state}/db.sql" "${target}/" ;;
    "ls files") cat "${state}/files" ;;
esac
""",
    "mariadb": """
case "$*" in
    *"table_name IN ('native_form_ledger'"*) echo "${TABLES}" ;;
    *docfilename*) printf '%s' "${DOCUMENTS}" ;;
    *native_form_ledger*) printf '%s' "${RELEASES}" ;;
    *"table_name='"*) echo 1 ;;
    *demographic*) echo 5 ;;
    *"SHOW BINARY LOGS"*) echo "bin.000001 1" ;;
    *-e*) : ;;
    *) cat > /dev/null ;;
esac
""",
    "mariadb-dump": "echo '-- Dump completed'",
    "mail": 'printf "%s: " "$2"; cat',
    "curl": 'printf "%s\\n" "$@" >> "${HOME_DIR}/webhook"',
}


class TestLicencesOfTheSources(unittest.TestCase):
    """Check explicit AGPL notices and the effective licence of checksummed form migrations."""

    @staticmethod
    def attributions():
        """The paragraphs in their order: the patterns, where "*" also matches "/", and the licence."""
        for paragraph in re.split(r"\n\s*\n", (ROOT / "debian/copyright").read_text(encoding="utf-8")):
            files = re.search(r"^Files:((?:.*\n)(?:[ \t]+.*\n)*)", paragraph + "\n", re.M)
            licence = re.search(r"^License: *(\S+)", paragraph, re.M)
            if files and licence:
                patterns = [re.escape(glob).replace(r"\*", ".*").replace(r"\?", ".") for glob in files[1].split()]
                yield re.compile("(?:" + "|".join(patterns) + r")\Z"), licence[1]

    def test_every_file_with_the_header_is_named(self):
        attributions = list(self.attributions())
        self.assertGreater(len(attributions), 3)
        # Flyway validates the SQL bytes. Only an exact, explicit REUSE override can
        # supersede a migration's original version-only notice.
        metadata = tomllib.loads((ROOT / "database/mysql/REUSE.toml").read_text(encoding="utf-8"))
        overrides = {}
        for item in metadata["annotations"]:
            if item.get("precedence") != "override":
                continue
            paths = item["path"]
            for path in paths if isinstance(paths, list) else [paths]:
                if path.startswith("migration/") and not any(c in path for c in "*?"):
                    overrides["database/mysql/" + path] = item["SPDX-License-Identifier"]
        header = re.compile(r"SPDX-License-Identifier: *(AGPL-3\.0-(?:only|or-later))\b")
        seen, wrong = 0, []
        for top in ("database", "debian", "docs", "scripts", "src"):
            for directory, folders, names in os.walk(ROOT / top):
                folders[:] = [name for name in folders if name not in ("node_modules", "__pycache__", "target")]
                for path in (Path(directory, name) for name in names):
                    if path.is_symlink() or not path.is_file():
                        continue
                    with path.open("rb") as content:
                        match = header.search(content.read(3000).decode("utf-8", "replace"))
                    if not match:
                        continue
                    name = path.relative_to(ROOT).as_posix()
                    if match[1] != "AGPL-3.0-only" and not any(part in name for part in
                            ("/carlos/form/engine/", "/carlos/form/model/nativeforms/", "/native-form")):
                        continue
                    seen += 1
                    expected = overrides.get(name, match[1])
                    if expected == "GPL-3.0-or-later":
                        expected = "GPL-3+"
                    given = [licence for patterns, licence in attributions if patterns.match(name)][-1]
                    if given != expected:
                        wrong.append(f"{name}: {given}, expected {expected}")
        self.assertGreater(seen, 500)
        self.assertEqual([], sorted(wrong))


class FakeSite(unittest.TestCase):
    """Runs the whole backup script in a directory of its own, with a repository and a database that are not real."""

    def setUp(self):
        self.home = Path(tempfile.mkdtemp(prefix="carlos-backup-")).resolve()
        self.addCleanup(shutil.rmtree, self.home)
        self.store = self.home / "lib/CarlosDocument"
        self.forms = self.home / "lib/native-forms"
        for place in ("bin", "backups", "etc", "disk", "lib/CarlosDocument/carlos/document", "lib/native-forms"):
            (self.home / place).mkdir(parents=True)
        for name, body in FAKE_TOOLS.items():
            tool = self.home / "bin" / name
            tool.write_text("#!/bin/bash\n" + body, encoding="utf-8")
            tool.chmod(0o755)
        script = BACKUP.read_text(encoding="utf-8")
        for place, here in (("/etc/carlos-emr", "etc"), ("/var/backups/carlos-emr", "backups"),
                            ("/var/lib/carlos-emr", "lib"), ("/var/log/carlos-emr", "log")):
            script = script.replace(place, str(self.home / here))
        self.script = self.home / "bin" / "carlos-emr-backup"
        self.script.write_text(script, encoding="utf-8")
        self.settings("backup.env", "RESTIC_REPOSITORY=/fake\nRESTIC_PASSWORD=fake\nCARLOS_BACKUP_ALERT_EMAIL=fake\n")
        self.settings("carlos.properties", "")
        self.documents, self.releases, self.tables = [], [], "3"

    def settings(self, name, text):
        (self.home / "etc" / name).write_text(text, encoding="utf-8")

    def document(self, name, place=None):
        path = (place or self.store / "carlos/document") / name
        path.write_text("FAKE", encoding="utf-8")
        self.documents.append(name)
        return path

    def call(self, command):
        done = subprocess.run(
            ["bash", str(self.script), command], capture_output=True, text=True, check=False,
            env={"PATH": f"{self.home / 'bin'}:{os.environ['PATH']}", "HOME_DIR": str(self.home), "TABLES": self.tables,
                 "DOCUMENTS": "".join(name + "\n" for name in self.documents),
                 "RELEASES": "".join("\t".join(line) + "\n" for line in self.releases)})
        self.output = done.stdout + done.stderr
        return done

    def run_script(self, command):
        """Returns what the alerts say. A run without one has the stamp that a success leaves, and no other run has it."""
        stamp = self.home / "backups" / {"run": ".last-success", "verify": ".last-verify"}[command]
        stamp.unlink(missing_ok=True)
        done = self.call(command)
        alerts = [line for line in done.stdout.splitlines() if line.startswith("[CARLOS EMR] ")]
        self.assertEqual((done.returncode == 0, stamp.exists()), (not alerts, not alerts), self.output)
        for alert in alerts:  # a site without mail reads the reason in the journal
            self.assertIn(alert.removeprefix("[CARLOS EMR] "), done.stderr)
        return "\n".join(alerts)

    def both(self, expected):
        """The nightly run and the drill must both say it."""
        for command in ("run", "verify"):
            with self.subTest(command=command):
                self.assertIn(expected, self.run_script(command))

    def passes(self):
        self.assertEqual((self.run_script("run"), self.run_script("verify")), ("", ""))

    def places(self):
        listed = (self.home / "snapshots/places").read_text(encoding="utf-8").splitlines()
        return [str(Path(place).relative_to(self.home)) for place in listed]


class TestTheAddressOfTheRepository(FakeSite):
    def test_its_password_is_in_no_text(self):
        for sample in ("FAKE-word", "FAKE-w/rd", "FAKE-w@rd"):
            with self.subTest(sample=sample):
                self.settings("backup.env", f"RESTIC_REPOSITORY='rest:https://fake-user:{sample}@fake.host/carlos'\n"
                              "RESTIC_PASSWORD=fake\nCARLOS_BACKUP_ALERT_EMAIL=fake\n"
                              "CARLOS_BACKUP_ALERT_WEBHOOK=https://fake.host/\n")
                (self.home / "backups/.repo-known").unlink(missing_ok=True)
                (self.home / "snapshots/config").unlink(missing_ok=True)
                texts = [self.run_script("run") + self.output]
                (self.home / "snapshots/config").unlink()
                texts += [self.run_script("run"), self.output]
                self.call("status")
                texts += [self.output, (self.home / "webhook").read_text(encoding="utf-8")]
                for text in texts:
                    self.assertIn("rest:https://fake.host/carlos", text)
                    self.assertNotIn(sample, text)
                    self.assertNotIn("fake-user", text)


class TestDocumentsInTheBackup(FakeSite):
    def test_a_site_without_documents_and_a_site_with_all_of_them(self):
        self.passes()
        self.document("20260102030405fake letter.pdf")
        self.document("20260102030406FAKE-\u00e9.pdf")
        self.passes()
        self.assertEqual(self.places(), ["lib/CarlosDocument", "etc", "lib/native-forms"])

    def test_the_disk_of_the_documents_is_not_mounted(self):
        """The mount point is there and empty, so the snapshot has the path of the store."""
        for number in range(3):
            self.document(f"fake{number}.pdf")
        shutil.rmtree(self.store)
        self.store.mkdir()
        self.both("has the files of only 0 of 3 documents")
        # What arrives while the disk is away does not hide the rest.
        (self.store / "fake0.pdf").write_text("FAKE", encoding="utf-8")
        self.both("has the files of only 1 of 3 documents")
        self.store.joinpath("fake0.pdf").unlink()
        self.store.rmdir()
        self.assertIn(f"{self.store} is not there", self.run_script("run"))

    def test_the_store_is_a_link(self):
        self.document("fake.pdf")
        shutil.move(self.store, self.home / "disk/documents")
        self.store.symlink_to(self.home / "disk/documents")
        self.passes()
        self.assertEqual(self.places()[:2], ["lib/CarlosDocument", "disk/documents"])
        shutil.rmtree(self.home / "disk/documents")
        self.assertIn(f"{self.store} is not there", self.run_script("run"))

    def test_a_link_inside_the_store_leads_out_of_it(self):
        self.document("fake.pdf")
        (self.store / "carlos/also").symlink_to("document")
        self.passes()
        (self.store / "carlos/also").unlink()
        shutil.move(self.store / "carlos/document", self.home / "disk/document")
        (self.store / "carlos/document").symlink_to(self.home / "disk/document")
        self.both("1 symbolic link(s)")

    def test_the_snapshot_is_older_than_the_documents(self):
        self.document("before.pdf")
        self.passes()
        self.document("after.pdf")
        self.assertIn("lacks the files of 1 of 2 documents, and this host has them", self.run_script("verify"))
        self.assertNotIn(".pdf", self.output)

    def test_a_few_documents_whose_file_was_lost_long_ago(self):
        for number in range(3):
            self.document(f"fake{number}.pdf")
        self.documents.append("lost.pdf")
        self.passes()
        self.assertIn("1 of 4 documents have no file", self.output)
        self.assertNotIn("lost.pdf", self.output)

    def test_decoy_files_outside_the_document_store_cannot_hide_missing_documents(self):
        for number in range(2):
            self.document(f"fake{number}.pdf")
        # Remove documents from the store and place identically named decoys elsewhere in the backup.
        shutil.rmtree(self.store)
        self.store.mkdir()
        (self.home / "etc/fake0.pdf").write_text("FAKE decoy", encoding="utf-8")
        (self.forms / "fake1.pdf").write_text("FAKE decoy", encoding="utf-8")
        self.both("has the files of only 0 of 2 documents")
        # A pre-rename snapshot carrying legacy OscarDocument paths still counts.
        files = self.home / "snapshots/files"
        files.write_text(
            f"{self.home}/etc/carlos.properties\n"
            f"{self.home}/lib/OscarDocument/carlos/document/fake0.pdf\n"
            f"{self.home}/lib/OscarDocument/carlos/document/fake1.pdf\n",
            encoding="utf-8",
        )
        self.assertEqual(self.run_script("verify"), "")


class TestFormPackagesInTheBackup(FakeSite):
    """A saved form opens only with the release that wrote it."""

    def release(self, form, version, digest):
        place = self.forms / "generations/20260102030405-abcdefabcdef/packages" / form / f"{version}-{digest[:12]}"
        place.mkdir(parents=True)
        (place / "manifest.json").write_text("FAKE", encoding="utf-8")

    def earlier(self, place):
        path = self.home / place / "fake-before" / "manifest.json"
        path.parent.mkdir(parents=True)
        path.write_text("FAKE", encoding="utf-8")
        return path

    def test_the_settings_of_carlos_name_the_directories(self):
        for place in ("new", "old", "old.archive", "option"):
            (self.home / place).mkdir()
        (self.home / "old.json").touch()
        for separator in ("=", " = ", ":", " : ", " "):  # CARLOS reads the file with java.util.Properties
            with self.subTest(separator=separator):
                self.settings("carlos.properties", "".join(
                    f"{name}{separator}{self.home}/{value}\n" for name, value in (
                        ("carlosXforms.root", "no"), ("#carlos.forms.root", "no"), ("carlos.forms.rootless", "no"),
                        ("carlos.forms.root", "new/"), ("structured_forms_root", "old"),
                        ("structured_forms_catalog", "old.json"))))
                self.passes()
                self.assertEqual(self.places(), ["lib/CarlosDocument", "etc", "new", "old", "old.archive", "old.json"])
        self.settings("carlos-emr.env", f'CARLOS_JAVA_OPTS="-Xmx2g -Dcarlos.forms.root=/no -Dcarlos.forms.root={self.home}/option"\n')
        self.passes()
        self.assertEqual(self.places(), ["lib/CarlosDocument", "etc", "option", "old", "old.archive", "old.json"])
        # When structured_forms_root is unset and -Dcarlos.forms.root is a pre-v1 layout (no CURRENT/generations),
        # fall back to it and its .archive without duplicating the root directory itself.
        (self.home / "option.archive").mkdir()
        self.settings("carlos.properties", "")
        self.passes()
        self.assertEqual(self.places(), ["lib/CarlosDocument", "etc", "option", "option.archive"])
        # Once the root has a v1 generations/ directory (and no earlier catalog), do not alias EARLIER_FORMS to it.
        (self.home / "option/generations").mkdir()
        self.passes()
        self.assertEqual(self.places(), ["lib/CarlosDocument", "etc", "option"])

    def test_a_directory_that_a_setting_names_is_not_there(self):
        for name in ("carlos.forms.root", "structured_forms_root", "structured_forms_catalog"):
            with self.subTest(name=name):
                self.settings("carlos.properties", f"{name}: {self.home}/disk/forms\n")
                self.assertIn(f"{self.home}/disk/forms is not there", self.run_script("run"))
        self.settings("carlos.properties", "")
        self.forms.rmdir()  # no setting, and no package was ever installed
        self.passes()
        self.forms.symlink_to(self.home / "disk/forms")
        self.assertIn(f"{self.forms} is not there", self.run_script("run"))

    def test_unfinished_copies_are_left_out(self):
        self.assertIn("${FORMS_DIR}/generations/.*", backup_excludes())

    def test_a_missing_release_is_found(self):
        self.release("fake-visit", "1.0.0", "a" * 64)
        self.releases = [("package", "MOUNTED", "fake-visit", "a" * 64)]
        self.passes()
        (self.forms / f"generations/20260102030405-abcdefabcdef/packages/fake-visit/1.1.0-{'b' * 12}").mkdir()
        self.releases += [("package", "MOUNTED", "fake-visit", "b" * 64), ("package", "MOUNTED", "fake-other", "a" * 64)]
        self.both(f"saved records need: fake-visit {'b' * 64}, fake-other {'a' * 64}")

    def test_package_release_check_is_anchored_under_generations_and_rejects_decoys(self):
        digest = "a" * 64
        self.releases = [("package", "MOUNTED", "fake-visit", digest)]
        # Decoys outside FORMS_DIR/generations/ or inside hidden staging must not satisfy the check.
        for decoy in (
            self.home / f"etc/generations/20260102030405-abcdefabcdef/packages/fake-visit/1.0.0-{digest[:12]}/manifest.json",
            self.forms / f"packages/fake-visit/1.0.0-{digest[:12]}/manifest.json",
            self.forms / f"generations/.staging/packages/fake-visit/1.0.0-{digest[:12]}/manifest.json",
        ):
            decoy.parent.mkdir(parents=True, exist_ok=True)
            decoy.write_text("FAKE decoy", encoding="utf-8")
        self.both(f"saved records need: fake-visit {digest}")
        # A real package release under a symlinked FORMS_DIR succeeds on both run and verify.
        self.release("fake-visit", "1.0.0", digest)
        shutil.move(self.forms, self.home / "disk/native-forms")
        self.forms.symlink_to(self.home / "disk/native-forms")
        self.passes()

    def test_a_site_that_never_installed_a_form_package(self):
        """Its ledger has records of the forms that CARLOS had before. They are not in the directory of the packages."""
        used = self.earlier("before")
        digests = [hashlib.sha256(b"FAKE").hexdigest(), "c" * 64, "d" * 64]
        self.releases = [("earlier", "CARLOS", "fake-before", digest) for digest in digests]
        for self.tables in ("0", "1", "3"):  # without the ledger, and before and after the migration of the packages
            self.passes()
        self.settings("carlos.properties", f"structured_forms_root={self.home}/before\n")
        # The host has two of the three, so the backup must have them. The third emits a warning.
        self.earlier("before.archive/" + "c" * 64)
        self.passes()
        self.assertIn(f"WARNING: unregistered CARLOS form release fake-before {digests[2]}", self.output)
        files = self.home / "snapshots/files"
        listing = files.read_text(encoding="utf-8")
        files.write_text(listing.replace(f"{used}\n", ""), encoding="utf-8")
        self.assertIn(f"saved records need: fake-before {digests[0]}", self.run_script("verify"))
        files.write_text(listing.replace("c" * 64, "e" * 64), encoding="utf-8")
        self.assertIn(f"saved records need: fake-before {digests[1]}", self.run_script("verify"))
        shutil.move(self.home / "before", self.home / "disk/before")
        (self.home / "before").symlink_to(self.home / "disk/before")
        self.passes()

    def test_unregistered_oscar19_carlos_and_mounted_ledger_origins(self):
        digest_pkg = "1" * 64
        digest_absent = "2" * 64
        # Unregistered OSCAR19 row whose release is installed under FORMS_DIR/generations/ passes when backed up,
        # and fails when present on host yet missing from the backup snapshot.
        self.release("fake-o19", "1.0.0", digest_pkg)
        self.releases = [("earlier", "OSCAR19", "fake-o19", digest_pkg)]
        self.passes()
        files = self.home / "snapshots/files"
        files.write_text(
            "\n".join(line for line in files.read_text(encoding="utf-8").splitlines() if "fake-o19" not in line) + "\n",
            encoding="utf-8",
        )
        self.assertIn(f"saved records need: fake-o19 {digest_pkg}", self.run_script("verify"))
        # Unregistered OSCAR19 row absent from both stores on host warns explicitly without alerting.
        self.releases = [("earlier", "OSCAR19", "fake-o19", digest_absent)]
        self.passes()
        self.assertIn(f"WARNING: unregistered OSCAR19 form release fake-o19 {digest_absent}", self.output)
        # MOUNTED row absent from both stores fails closed.
        self.releases = [("earlier", "MOUNTED", "fake-mounted", digest_absent)]
        self.both(f"saved records need: fake-mounted {digest_absent}")

    def test_the_disk_of_the_earlier_forms_is_not_mounted(self):
        self.settings("carlos.properties", f"structured_forms_root={self.home}/disk\n")
        self.passes()
        self.releases = [("earlier", "CARLOS", "fake-before", "c" * 64)]
        self.both("saved records need: fake-before " + "c" * 64)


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


class TestSecretsAreNotBackedUp(FakeSite):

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
        (self.home / "lib/o19-import").mkdir()
        self.passes()
        self.assertIn("lib/o19-import", self.places())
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


class TestProxyParamsReachUpgradedServers(unittest.TestCase):

    """proxy-params.conf is not a conffile, so dpkg never updates it.

    carlos-ctl init-config does, and only when the hash of the installed file is
    one it knows a release shipped. Any other file counts as edited and is kept.
    carlos-ctl did not know the version that 2026.08.0-alpha13 to beta12
    shipped, so later changes to it would have reached new installs only.
    """

    def test_a_change_to_the_file_is_also_made_known_to_carlos_ctl(self):
        proxy_params = ROOT / "debian" / "assets" / "nginx" / "proxy-params.conf"
        self.assertEqual(
            hashlib.sha256(proxy_params.read_bytes()).hexdigest(),
            "f57f9eb30384a943263453e92e27002c47e723cbfdceed3a5fb1fd4e6aa396f2",
            "proxy-params.conf changed. If a release has shipped the version with the hash expected here, "
            "add that hash to _STOCK_PROXY_PARAMS_SHA256 in carlos-ctl (carlos_ctl/config.py) and require "
            "the version of carlos-ctl that has it. Then expect the new hash here.")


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


class TestCopyrightLeadsToEveryLicenceText(unittest.TestCase):
    """debian/copyright must not send a reader to a licence file that the system does not have (#7453)."""

    # /usr/share/common-licenses in base-files 14ubuntu6.3 (Ubuntu 26.04). There is no AGPL in it.
    COMMON = {"Apache-2.0", "Artistic", "BSD", "CC0-1.0", "GFDL", "GFDL-1.2", "GFDL-1.3", "GPL", "GPL-1", "GPL-2",
              "GPL-3", "LGPL", "LGPL-2", "LGPL-2.1", "LGPL-3", "MPL-1.1", "MPL-2.0"}

    def setUp(self):
        self.copyright = (ROOT / "debian/copyright").read_text(encoding="utf-8")

    def test_named_common_licences_exist(self):
        named = set(re.findall(r"/usr/share/common-licenses/([\w.+-]*\w)", self.copyright))
        self.assertIn("GPL-2", named)
        self.assertEqual(set(), named - self.COMMON)

    def test_agpl_text_is_included_whole(self):
        lines = [line[1:] for line in self.copyright.splitlines()]
        packaged = "\n".join("" if line == "." else line for line in lines)
        text = (ROOT / "src/main/webapp/agpl-3.0.txt").read_text(encoding="utf-8").strip()
        self.assertIn("END OF TERMS AND CONDITIONS", text)
        self.assertIn(text, packaged)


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


class TestNoModsecurityVersionFloor(unittest.TestCase):
    """carlos-emr installs on the ModSecurity engine Ubuntu 26.04 ships.

    2026.08.0-beta11 required libmodsecurity3t64 (>= 3.0.17) while Ubuntu had
    3.0.14, so apt refused an upgrade given only the three CARLOS packages.
    A floor would also refuse a fix Ubuntu backports to 3.0.14.
    """

    def test_carlos_emr_sets_no_floor_on_the_engine(self):
        control = (ROOT / "debian" / "control").read_text(encoding="utf-8")
        relations = "\n".join(line for line in control.splitlines()
                              if not line.startswith("#"))
        self.assertIn("libnginx-mod-http-modsecurity,", relations)
        self.assertEqual(re.findall(r"libmodsecurity\S*\s*\([^)]*\)", relations), [])


if __name__ == "__main__":
    unittest.main()
