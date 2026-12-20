# SPDX-License-Identifier: AGPL-3.0-or-later
# Copyright (C) 2026 CARLOS Contributors
"""carlos-emr-properties-keeper keeps a managed carlos.properties link (or a regular file's inode)
through carlos-ctl's settings writer (#6171).

carlos-ctl 1.5.1 writes every setting by renaming a temporary file over the path (util._rewrite_preserving).
The fake command below does exactly that, so each test shows what an operator's file looks like after
`init-config`, `db-users` or the boot provisioner ran through the keeper, after a stop part-way, and
after the managed file was edited meanwhile. Run (from debian/assets):
    python3 -m unittest discover -v -s tests -t .
"""

import contextlib
import errno
import hashlib
import importlib.machinery
import importlib.util
import io
import json
import os
import re
import shlex
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

ROOT = Path(__file__).resolve().parents[3]
KEEPER = ROOT / "debian" / "assets" / "bin" / "carlos-emr-properties-keeper"
POSTINST = ROOT / "debian" / "carlos-emr.postinst"
DRUGREF_POSTINST = ROOT / "debian" / "carlos-emr-drugref.postinst"
CONTROL = ROOT / "debian" / "control"
PROVISION_UNIT = ROOT / "debian" / "carlos-emr.carlos-emr-provision.service"
RULES = ROOT / "debian" / "rules"

# carlos-ctl 1.5.1's writer (util.prop_set + util._rewrite_preserving), plus test-only actions after it.
FAKE_CTL = r'''
import os, signal, sys, tempfile
path, *actions = sys.argv[1:]
status = 0
for action in actions:
    if action.startswith("set:"):
        key, value = action[4:].split("=", 1)
        with open(path, encoding="latin-1") as fh:
            lines = fh.read().split("\n")
        if lines and lines[-1] == "":
            lines.pop()
        out, done = [], False
        for line in lines:
            if line.split("=", 1)[0].strip() == key:
                if not done:
                    out.append(f"{key} = {value}")
                    done = True
                continue
            out.append(line)
        if not done:
            out.append(f"{key} = {value}")
        st = os.stat(path)
        fd, tmp = tempfile.mkstemp(dir=os.path.dirname(path))
        with os.fdopen(fd, "w", encoding="latin-1") as fh:
            fh.write("\n".join(out) + "\n")
        os.chmod(tmp, st.st_mode & 0o7777)
        os.chown(tmp, st.st_uid, st.st_gid)
        os.replace(tmp, path)
    elif action.startswith("repair:"):
        # carlos-ctl 1.5.1's init-config, after its settings: chmod 0640 and chown root:carlos.
        uid, gid = (int(part) for part in action[7:].split(":"))
        os.chmod(path, 0o640)
        os.chown(path, uid, gid)
    elif action.startswith("append:"):
        target, text = action[7:].split("=", 1)
        with open(target, "a", encoding="latin-1") as fh:
            fh.write(text + "\n")
    elif action.startswith("db-lock:"):
        # carlos-ctl 1.5.1's util.hold_db_ownership_lock, which db-users, rotate and finish-install take
        # first: reuse a descriptor this process inherited on the lock file (a postinst's fd 9), and
        # otherwise open it and take it without waiting, refusing if another holder has it.
        import fcntl
        lock_path = action[8:]
        target = os.stat(lock_path)
        held = False
        for fd in sorted(int(name) for name in os.listdir("/proc/self/fd")):
            try:
                st = os.fstat(fd)
                if (st.st_dev, st.st_ino) != (target.st_dev, target.st_ino):
                    continue
                fcntl.flock(fd, fcntl.LOCK_EX | fcntl.LOCK_NB)
            except OSError:
                continue
            held = True
            break
        if not held:
            fd = os.open(lock_path, os.O_WRONLY | os.O_CREAT, 0o644)
            try:
                fcntl.flock(fd, fcntl.LOCK_EX | fcntl.LOCK_NB)
            except OSError:
                print("ERROR: another CARLOS run owns the database right now", file=sys.stderr)
                sys.exit(1)
    elif action.startswith("no-fd:"):
        # Fails if this process inherited a descriptor on the file (the keeper's own lock must not leak).
        target = os.stat(action[6:])
        for name in os.listdir("/proc/self/fd"):
            try:
                st = os.stat(f"/proc/self/fd/{name}")
            except OSError:
                continue
            if (st.st_dev, st.st_ino) == (target.st_dev, target.st_ino):
                print(f"inherited a descriptor on {action[6:]}", file=sys.stderr)
                sys.exit(9)
    elif action == "kill-keeper":
        os.kill(os.getppid(), signal.SIGKILL)
    elif action.startswith("exit:"):
        status = int(action[5:])
sys.exit(status)
'''


def sha(path):
    return hashlib.sha256(Path(path).read_bytes()).hexdigest()


# The account settings db-users writes, with test values built at run time from a labelled seed, so the
# source holds no literal account/secret pair. None of them is a credential anywhere.
_SEED = hashlib.sha256(b"carlos-emr properties keeper test values, not credentials").hexdigest()
ACCOUNT_SETTINGS = {
    "db_" + "username": "carlos",
    "db_" + "password": "FAKE-" + _SEED[:12],
    "db_reporting_" + "username": "carlos_report",
    "db_reporting_" + "password": "FAKE-" + _SEED[12:24],
}


class KeeperTest(unittest.TestCase):
    def setUp(self):
        self.dir = Path(tempfile.mkdtemp(prefix="carlos-keeper-"))
        self.addCleanup(shutil.rmtree, self.dir, True)
        self.etc = self.dir / "etc"
        self.managed = self.dir / "managed"
        self.etc.mkdir()
        self.managed.mkdir()
        self.properties = self.etc / "carlos.properties"
        self.target = self.managed / "carlos.properties"
        self.lock = self.dir / "keeper.lock"
        self.fake_ctl = self.dir / "fake-ctl.py"
        self.fake_ctl.write_text(FAKE_CTL)

    def managed_link(self, text="db_name = carlos\n"):
        self.target.write_text(text, encoding="latin-1")
        os.chmod(self.target, 0o640)
        os.symlink("../managed/carlos.properties", self.properties)
        return os.stat(self.target).st_ino

    def keep(self, *command, pass_fds=()):
        return subprocess.run([sys.executable, str(KEEPER), "--properties", str(self.properties),
                               "--lock", str(self.lock), "--", *command],
                              capture_output=True, text=True, timeout=60, pass_fds=pass_fds)

    def ctl(self, *actions, pass_fds=()):
        return self.keep(sys.executable, str(self.fake_ctl), str(self.properties), *actions, pass_fds=pass_fds)

    def assert_link_kept(self, ino):
        self.assertTrue(self.properties.is_symlink())
        self.assertEqual(os.readlink(self.properties), "../managed/carlos.properties")
        self.assertEqual(os.stat(self.target).st_ino, ino)
        self.assertEqual(os.stat(self.target).st_mode & 0o7777, 0o640)

    def assert_no_record(self):
        left = sorted(p.name for p in self.etc.iterdir() if p.name != "carlos.properties")
        self.assertEqual(left, [])

    # ---- the configure path: init-config, then db-users

    def test_keeps_the_managed_link_through_init_config_and_then_db_users(self):
        ino = self.managed_link()
        first = self.ctl("set:db_type=mysql", "set:buildtag=carlos-emr-deb")
        self.assertEqual(first.returncode, 0, first.stderr)
        second = self.ctl(*(f"set:{key}={value}" for key, value in ACCOUNT_SETTINGS.items()))
        self.assertEqual(second.returncode, 0, second.stderr)
        self.assert_link_kept(ino)
        settings = self.target.read_text(encoding="latin-1")
        expected = ["db_name = carlos", "db_type = mysql", "buildtag = carlos-emr-deb"]
        expected += [f"{key} = {value}" for key, value in ACCOUNT_SETTINGS.items()]
        for line in expected:
            self.assertIn(line, settings)
        self.assert_no_record()
        # Later edits of the managed file reach the path CARLOS reads.
        with open(self.target, "a", encoding="latin-1") as fh:
            fh.write("edited = by configuration management\n")
        self.assertIn("edited = by", self.properties.read_text(encoding="latin-1"))

    def test_lets_the_command_reuse_the_database_lock_its_caller_holds(self):
        # The postinst holds carlos-ctl's database-ownership lock on fd 9 and runs db-users through the
        # keeper; carlos-ctl reuses that inherited descriptor. A keeper that closed it would make db-users
        # open the lock afresh, collide with its own caller and refuse ("another CARLOS run owns the
        # database right now"), failing every install.
        import fcntl
        ino = self.managed_link()
        db_lock = self.dir / ".finish-install.lock"
        fd = os.open(db_lock, os.O_WRONLY | os.O_CREAT, 0o644)
        self.addCleanup(os.close, fd)
        os.set_inheritable(fd, True)
        fcntl.flock(fd, fcntl.LOCK_EX | fcntl.LOCK_NB)
        result = self.ctl(f"db-lock:{db_lock}", f"no-fd:{self.lock}", "set:db_type=mysql", pass_fds=(fd,))
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertNotIn("owns the database", result.stderr)
        self.assert_link_kept(ino)
        self.assertIn("db_type = mysql", self.target.read_text(encoding="latin-1"))
        self.assert_no_record()

    def test_returns_the_commands_status_and_still_keeps_the_link(self):
        ino = self.managed_link()
        result = self.ctl("set:db_type=mysql", "exit:3")
        self.assertEqual(result.returncode, 3)
        self.assert_link_kept(ino)
        self.assertIn("db_type = mysql", self.target.read_text())
        self.assert_no_record()

    def test_changes_nothing_when_the_command_writes_nothing(self):
        ino = self.managed_link()
        result = self.ctl()
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assert_link_kept(ino)
        self.assertEqual(self.target.read_text(), "db_name = carlos\n")
        self.assert_no_record()
        self.assertEqual(result.stderr, "")

    # ---- a regular file keeps its inode, hard links and extended attributes

    def test_keeps_a_regular_files_inode_hard_links_and_extended_attributes(self):
        self.properties.write_text("db_name = carlos\n")
        os.chmod(self.properties, 0o640)
        other = self.dir / "hard-link"
        os.link(self.properties, other)
        try:
            os.setxattr(self.properties, "user.carlos-test", b"kept")
            xattr = True
        except OSError:
            xattr = False  # the test filesystem has no user attributes: the inode is still checked
        ino = os.stat(self.properties).st_ino
        result = self.ctl("set:db_type=mysql")
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(os.lstat(self.properties).st_ino, ino)
        self.assertEqual(os.stat(self.properties).st_mode & 0o7777, 0o640)
        self.assertIn("db_type = mysql", other.read_text())
        if xattr:
            self.assertEqual(os.getxattr(self.properties, "user.carlos-test"), b"kept")
        self.assert_no_record()

    def test_a_drifted_file_ends_with_the_mode_and_owner_init_config_set(self):
        # root:carlos on a host; here any other group this account may give a file (its own if it has none).
        uid = os.getuid()
        others = [4321] if uid == 0 else [g for g in os.getgroups() if g != os.getgid()]
        gid = others[0] if others else os.getgid()
        repair = ("set:db_type=mysql", f"repair:{uid}:{gid}")
        # Wider than init-config's mode, and narrower (CARLOS could not read a 0600 root:root file).
        for kind, drifted in (("managed link", 0o644), ("regular file", 0o644),
                              ("managed link", 0o600), ("regular file", 0o600)):
            with self.subTest(kind, mode=oct(drifted)):
                for path in (self.properties, self.target):
                    path.unlink(missing_ok=True)
                if kind == "managed link":
                    ino = self.managed_link()
                    real = self.target
                else:
                    self.properties.write_text("db_name = carlos\n", encoding="latin-1")
                    ino = os.stat(self.properties).st_ino
                    real = self.properties
                os.chmod(real, drifted)
                result = self.ctl(*repair)
                self.assertEqual(result.returncode, 0, result.stderr)
                self.assertEqual(self.properties.is_symlink(), kind == "managed link")
                now = os.stat(self.properties)
                self.assertEqual(now.st_ino, ino)
                self.assertEqual((now.st_mode & 0o7777, now.st_uid, now.st_gid), (0o640, uid, gid))
                self.assertIn("db_type = mysql", real.read_text())
                self.assert_no_record()

    def test_copies_nothing_into_an_original_it_cannot_give_that_mode(self):
        # In this process, so the refusal (a mount that rejects chmod, a run without root) can be made.
        loader = importlib.machinery.SourceFileLoader("keeper_under_test", str(KEEPER))
        module = importlib.util.module_from_spec(importlib.util.spec_from_loader(loader.name, loader))
        loader.exec_module(module)
        refused = PermissionError(errno.EPERM, "refused")
        for kind, phase in (("managed link", "running"), ("regular file", "running"), ("managed link", "copying")):
            with self.subTest(kind, phase=phase):
                for path in (self.properties, self.target):
                    path.unlink(missing_ok=True)
                if kind == "managed link":
                    self.managed_link()
                    real = self.target
                else:
                    self.properties.write_text("db_name = carlos\n", encoding="latin-1")
                    real = self.properties
                os.chmod(real, 0o644)
                ino = os.stat(real).st_ino
                keeper = module.Keeper(str(self.properties))
                keeper.begin()
                subprocess.run([sys.executable, str(self.fake_ctl), str(self.properties), "set:db_type=mysql",
                                f"repair:{os.getuid()}:{os.getgid()}"], check=True, timeout=60)
                if phase == "copying":  # a stop after the record said so, then the next run
                    record = keeper.load()
                    record["phase"] = "copying"
                    keeper.save(record)
                said = io.StringIO()
                with mock.patch.object(module.os, "fchmod", side_effect=refused), \
                        contextlib.redirect_stderr(said):
                    self.assertFalse(keeper.settle())
                self.assertFalse(self.properties.is_symlink())
                self.assertEqual(os.stat(self.properties).st_mode & 0o7777, 0o640)
                self.assertIn("db_type = mysql", self.properties.read_text())
                self.assertIn("were not copied", said.getvalue())
                self.assert_no_record()  # no record, and no second name for a file others may read
                if kind == "managed link":
                    self.assertEqual((os.stat(real).st_ino, real.read_text()), (ino, "db_name = carlos\n"))

    # ---- a stop part-way is finished by the next run

    def test_finishes_on_the_next_run_after_a_stop_once_the_writer_replaced_the_link(self):
        ino = self.managed_link()
        stopped = self.ctl("set:db_type=mysql", "kill-keeper")
        self.assertLess(stopped.returncode, 0)
        # As Michael's retry saw it: a regular file, the managed target untouched.
        self.assertFalse(self.properties.is_symlink())
        self.assertEqual(self.target.read_text(), "db_name = carlos\n")
        self.assertTrue((self.etc / "carlos.properties.keeper").exists())

        retry = self.keep("true")
        self.assertEqual(retry.returncode, 0, retry.stderr)
        self.assert_link_kept(ino)
        self.assertIn("db_type = mysql", self.target.read_text())
        self.assert_no_record()

    def test_redoes_the_copy_after_a_stop_while_writing_the_managed_file(self):
        ino = self.managed_link("db_name = carlos\nsecret = FAKE-secret-value\n")
        before = sha(self.target)
        stopped = self.ctl("set:db_type=mysql", "kill-keeper")
        self.assertLess(stopped.returncode, 0)
        # The state a stop in the middle of the in-place write leaves: the record says "copying" and the
        # managed file is torn (cut short).
        record_path = self.etc / "carlos.properties.keeper"
        record = json.loads(record_path.read_text())
        self.assertEqual(record["before"], before)
        record["phase"] = "copying"
        record_path.write_text(json.dumps(record))
        with open(self.target, "r+b") as fh:
            fh.truncate(7)
        retry = self.keep("true")
        self.assertEqual(retry.returncode, 0, retry.stderr)
        self.assert_link_kept(ino)
        self.assertEqual(self.target.read_text(),
                         "db_name = carlos\nsecret = FAKE-secret-value\ndb_type = mysql\n")
        self.assert_no_record()

    # ---- an edit of the managed file is never overwritten

    def test_overwrites_nothing_when_the_managed_file_is_edited_while_the_writer_runs(self):
        self.managed_link()
        result = self.ctl("set:db_type=mysql", f"append:{self.target}=edited = meanwhile")
        self.assertEqual(result.returncode, 0)
        self.assertFalse(self.properties.is_symlink())
        self.assertIn("db_type = mysql", self.properties.read_text())
        self.assertEqual(self.target.read_text(), "db_name = carlos\nedited = meanwhile\n")
        self.assertIn("neither was overwritten", result.stderr)
        self.assertIn("ln -sfn '../managed/carlos.properties'", result.stderr)
        self.assert_no_record()

    def test_overwrites_nothing_when_the_managed_file_is_edited_between_a_stop_and_the_retry(self):
        self.managed_link()
        self.ctl("set:db_type=mysql", "kill-keeper")
        with open(self.target, "a") as fh:
            fh.write("edited = after the stop\n")
        retry = self.keep("true")
        self.assertEqual(retry.returncode, 0)
        self.assertIn("neither was overwritten", retry.stderr)
        self.assertEqual(self.target.read_text(), "db_name = carlos\nedited = after the stop\n")
        self.assertIn("db_type = mysql", self.properties.read_text())
        self.assert_no_record()

    def test_keeps_the_original_inode_aside_when_a_hard_linked_file_is_edited_meanwhile(self):
        self.properties.write_text("db_name = carlos\n")
        other = self.dir / "hard-link"
        os.link(self.properties, other)
        result = self.ctl("set:db_type=mysql", f"append:{other}=edited = meanwhile")
        self.assertIn("neither was overwritten", result.stderr)
        conflict = self.etc / "carlos.properties.keeper-conflict"
        self.assertEqual(os.stat(conflict).st_ino, os.stat(other).st_ino)
        self.assertIn("db_type = mysql", self.properties.read_text())
        self.assertFalse((self.etc / "carlos.properties.keeper").exists())
        # A later run never removes the aside copy.
        self.keep("true")
        self.assertTrue(conflict.exists())

    def test_a_second_conflict_keeps_the_first_one_the_operator_has_not_merged(self):
        self.properties.write_text("db_name = carlos\n")
        first_link = self.dir / "hard-link"
        os.link(self.properties, first_link)
        self.ctl("set:db_type=mysql", f"append:{first_link}=edited = first")
        first = self.etc / "carlos.properties.keeper-conflict"
        first_ino = os.stat(first).st_ino
        # Not merged yet; the path is the regular file carlos-ctl wrote, and it is edited meanwhile too.
        second_link = self.dir / "hard-link-2"
        os.link(self.properties, second_link)
        result = self.ctl("set:db_host=localhost", f"append:{second_link}=edited = second")
        self.assertIn("neither was overwritten", result.stderr)
        second = self.etc / "carlos.properties.keeper-conflict-2"
        self.assertEqual(os.stat(first).st_ino, first_ino)
        self.assertIn("edited = first", first.read_text())
        self.assertEqual(os.stat(second).st_ino, os.stat(second_link).st_ino)
        self.assertIn("edited = second", second.read_text())
        self.assertIn(f"{second} has the other change", result.stderr)
        self.assertIn("db_host = localhost", self.properties.read_text())
        self.assertFalse((self.etc / "carlos.properties.keeper").exists())

    def test_a_stop_while_setting_a_conflict_aside_leaves_one_name_for_it(self):
        self.properties.write_text("db_name = carlos\n")
        other = self.dir / "hard-link"
        os.link(self.properties, other)
        self.ctl("set:db_type=mysql", f"append:{other}=edited = meanwhile", "kill-keeper")
        # A stop between set_aside's link() and unlink(): the kept inode under both names, the record still there.
        kept = self.etc / "carlos.properties.keeper-inode"
        conflict = self.etc / "carlos.properties.keeper-conflict"
        os.link(kept, conflict)
        retry = self.keep("true")
        self.assertEqual(retry.returncode, 0, retry.stderr)
        self.assertIn(f"{conflict} has the other change", retry.stderr)
        self.assertEqual(os.stat(conflict).st_ino, os.stat(other).st_ino)
        self.assertEqual(sorted(p.name for p in self.etc.iterdir()),
                         ["carlos.properties", "carlos.properties.keeper-conflict"])

    def test_still_says_how_to_merge_when_the_conflict_cannot_be_set_aside(self):
        loader = importlib.machinery.SourceFileLoader("keeper_aside_under_test", str(KEEPER))
        module = importlib.util.module_from_spec(importlib.util.spec_from_loader(loader.name, loader))
        loader.exec_module(module)
        self.properties.write_text("db_name = carlos\n")
        other = self.dir / "hard-link"
        os.link(self.properties, other)
        keeper = module.Keeper(str(self.properties))
        keeper.begin()
        subprocess.run([sys.executable, str(self.fake_ctl), str(self.properties), "set:db_type=mysql",
                        f"append:{other}=edited = meanwhile"], check=True, timeout=60)
        said = io.StringIO()
        with mock.patch.object(module.os, "link", side_effect=PermissionError(errno.EPERM, "refused")), \
                contextlib.redirect_stderr(said):
            self.assertRaises(OSError, keeper.settle)
        self.assertIn("neither was overwritten", said.getvalue())
        self.assertIn(f"{keeper.inode} has the other change", said.getvalue())
        # Nothing given up: the record and the kept inode stay for the next run.
        self.assertTrue(Path(keeper.record).exists())
        self.assertEqual(os.stat(keeper.inode).st_ino, os.stat(other).st_ino)

    # ---- nothing to keep

    def test_runs_the_command_as_it_is_for_a_dangling_link_or_no_file(self):
        os.symlink("../managed/missing", self.properties)
        result = self.keep("true")
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(os.readlink(self.properties), "../managed/missing")
        self.assert_no_record()
        os.unlink(self.properties)
        self.assertEqual(self.keep("sh", "-c", "exit 4").returncode, 4)
        self.assertEqual(self.keep("/nonexistent/carlos-ctl").returncode, 127)

    def test_still_runs_the_command_when_its_lock_cannot_be_opened(self):
        self.managed_link()
        self.lock = self.target / "not-a-directory" / "keeper.lock"
        result = self.ctl("set:db_type=mysql", "exit:5")
        self.assertEqual(result.returncode, 5)
        self.assertIn("runs without keeping", result.stderr)
        self.assertIn("db_type = mysql", self.properties.read_text())


class KeeperWiringTest(unittest.TestCase):
    """Every carlos-ctl call that writes carlos.properties goes through the keeper."""

    def test_provision_unit_runs_finish_install_boot_through_the_keeper(self):
        starts = re.findall(r"^ExecStart=(.*)$", PROVISION_UNIT.read_text(), re.M)
        self.assertEqual(starts, ["/usr/lib/carlos-emr/carlos-emr-properties-keeper -- /usr/sbin/carlos-ctl finish-install --boot"])

    def test_postinst_runs_init_config_and_db_users_through_the_keeper(self):
        text = POSTINST.read_text()
        self.assertIn('with_kept_properties carlos-ctl init-config || {', text)
        self.assertIn('if ! with_kept_properties carlos-ctl db-users; then', text)
        definition = re.search(r"\nwith_kept_properties\(\) \{\n(.*?)\n\}\n", text, re.S)
        self.assertIsNotNone(definition)
        self.assertIn('"${PROPERTIES_KEEPER}" --properties "${PROPERTIES}" -- "$@"', definition.group(1))
        self.assertIn('PROPERTIES_KEEPER=/usr/lib/carlos-emr/carlos-emr-properties-keeper', text)
        # No other call of the two writers (comments and messages aside).
        for line in text.splitlines():
            code = line.split("#", 1)[0]
            if re.search(r"\bcarlos-ctl (init-config|db-users)\b", code) and not re.search(r"echo|printf", code):
                self.assertIn("with_kept_properties carlos-ctl", code, line)

    def test_drugref_postinst_runs_db_users_through_the_keeper(self):
        # carlos-emr-drugref is configured after carlos-emr: a direct call here would undo what the
        # main postinst kept.
        text = DRUGREF_POSTINST.read_text()
        self.assertIn("            with_kept_properties carlos-ctl db-users\n", text)
        definition = re.search(r"\nwith_kept_properties\(\) \{\n(.*?)\n\}\n", text, re.S)
        self.assertIsNotNone(definition)
        self.assertIn('"${PROPERTIES_KEEPER}" --properties "${PROPERTIES}" -- "$@"', definition.group(1))
        self.assertIn('PROPERTIES_KEEPER=/usr/lib/carlos-emr/carlos-emr-properties-keeper', text)
        self.assertIn('\nPROPERTIES="${CONF_DIR}/carlos.properties"\n', text)
        self.assertIn('\nCONF_DIR=/etc/carlos-emr\n', text)
        # No other call of a carlos-ctl command that writes settings (comments and messages aside).
        calls = 0
        for line in text.splitlines():
            code = line.split("#", 1)[0]
            if re.search(r"\bcarlos-ctl (init-config|db-users|finish-install)\b", code) and not re.search(r"echo|printf", code):
                self.assertIn("with_kept_properties carlos-ctl", code, line)
                calls += 1
        self.assertEqual(calls, 1)

    def test_drugref_depends_on_the_carlos_emr_that_ships_the_keeper(self):
        # The keeper is in carlos-emr. The DrugRef package must not be configurable beside a
        # carlos-emr from before the keeper, so it needs this source version or later.
        stanza = re.search(r"\nPackage: carlos-emr-drugref\n(.*?)(?:\n\n|\Z)", CONTROL.read_text(), re.S)
        self.assertIsNotNone(stanza)
        self.assertIn("\n carlos-emr (>= ${source:Version}),\n", stanza.group(1))

    def test_takes_its_lock_where_only_root_can_create_it(self):
        # In the world-writable /run/lock, any account could create the lock first and hold it, and the
        # configure and the boot unit would wait with no limit.
        loader = importlib.machinery.SourceFileLoader("keeper_lock_under_test", str(KEEPER))
        module = importlib.util.module_from_spec(importlib.util.spec_from_loader(loader.name, loader))
        loader.exec_module(module)
        directory = os.path.dirname(module.LOCK)
        self.assertEqual(directory, "/run")
        if os.path.isdir(directory):
            here = os.stat(directory)
            self.assertEqual(here.st_uid, 0)
            self.assertEqual(here.st_mode & 0o022, 0, f"{directory} is writable by other accounts")

    def test_rules_install_the_keeper_in_the_library_directory(self):
        self.assertIn("install -m 0755 debian/assets/bin/carlos-emr-properties-keeper $(STAGE)/$(LIBDIR)/",
                      RULES.read_text())

    def test_boot_keeps_a_healthy_link_for_an_incomplete_install(self):
        """The provision unit's own command, run for an incomplete install with a healthy managed link."""
        work = Path(tempfile.mkdtemp(prefix="carlos-keeper-boot-"))
        self.addCleanup(shutil.rmtree, work, True)
        (work / "etc").mkdir()
        (work / "managed").mkdir()
        target = work / "managed" / "carlos.properties"
        target.write_text("db_name = carlos\n")
        properties = work / "etc" / "carlos.properties"
        os.symlink(target, properties)
        (work / ".install-incomplete").write_text("")
        ctl = work / "fake-ctl.py"
        ctl.write_text(FAKE_CTL)
        argv = shlex.split(re.search(r"^ExecStart=(.*)$", PROVISION_UNIT.read_text(), re.M).group(1))
        self.assertEqual(argv[0], "/usr/lib/carlos-emr/carlos-emr-properties-keeper")
        # finish-install --boot runs init-config, then db-users: both write the file.
        command = [sys.executable, str(KEEPER), "--properties", str(properties), "--lock", str(work / "lock"),
                   *argv[1:2], sys.executable, str(ctl), str(properties), "set:db_type=mysql", "set:db_username=carlos"]
        self.assertEqual(argv[1:], ["--", "/usr/sbin/carlos-ctl", "finish-install", "--boot"])
        result = subprocess.run(command, capture_output=True, text=True, timeout=60)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertTrue(properties.is_symlink())
        self.assertEqual(Path(os.readlink(properties)), target)
        self.assertIn("db_username = carlos", target.read_text())


if __name__ == "__main__":
    unittest.main()
