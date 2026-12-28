# SPDX-License-Identifier: AGPL-3.0-or-later
# Copyright (C) 2026 CARLOS Contributors
"""Run the shipped postinst cutover against retained operator configuration."""

import base64
import errno
import grp
import os
import pwd
import re
import resource
import shlex
import signal
import stat
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
POSTINST = ROOT / "debian" / "carlos-emr.postinst"
SHIPPED = ROOT / "src" / "main" / "resources" / "carlos.properties"
ENTRY = (b"\n\n# Mandatory modern-chart cutover; retain this on rollback (#4793).\n"
         b"AbandonOldChart=true\n")


def migration_block():
    text = POSTINST.read_text(encoding="utf-8")
    match = re.search(r"^        # BEGIN MODERN_CHART_CUTOVER\n.*?"
                      r"^        # END MODERN_CHART_CUTOVER\n", text, re.S | re.M)
    if not match:
        raise AssertionError("postinst modern-chart cutover block is missing")
    return match.group(0)


class TestModernChartCutover(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.compilation = tempfile.TemporaryDirectory()
        cls.addClassCleanup(cls.compilation.cleanup)
        cls.classes = Path(cls.compilation.name)
        runtime = Path(os.environ.get("JAVA_HOME", "/usr")) / "bin"
        cls.java = runtime / "java"
        source = ROOT / "src/main/java/io/github/carlos_emr/carlos/config/PackagedConfigurationPreflight.java"
        fixture = ROOT / "debian/assets/tests/fixtures/ConfigurationPreflightFixture.java"
        subprocess.run([str(runtime / "javac"), "--release", "25", "-d", str(cls.classes),
                        str(source), str(fixture)], check=True, capture_output=True, text=True)

    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        self.properties = self.root / "carlos.properties"
        self.started = self.root / "application-started"

    def command(self, lock_held="1"):
        env = dict(os.environ, PROVISION_LOCK_HELD=lock_held,
                   PROPERTIES=str(self.properties), STARTED=str(self.started))
        launcher = shlex.join([str(self.java), "-cp", str(self.classes),
                               "io.github.carlos_emr.carlos.config.ConfigurationPreflightFixture"])
        block = migration_block().replace("/usr/lib/carlos-emr/carlos-emr-config-preflight reconcile",
                                          launcher + ' reconcile "$PROPERTIES"')
        return ["sh", "-c", "set -e\n" + block
                + '\nprintf started > "$STARTED"\n'], env

    def run_block(self, lock_held="1"):
        command, env = self.command(lock_held)
        return subprocess.run(command, env=env, capture_output=True,
                              text=True, check=False)

    def write_properties(self, setting):
        # Match the package's root:carlos-style mode: the application group
        # can read but cannot write, while the configuring owner can migrate.
        original = (b"# Keep operator comments and encrypted-data key\n"
                    b"db_name=clinic\nencryption.util.secret.key=unchanged-key==\n"
                    + setting + b"other=retained\n")
        self.properties.write_bytes(original)
        self.properties.chmod(0o640)
        return original

    def test_upgrades_absent_false_and_duplicate_settings_without_rewriting_data(self):
        for setting in (b"", b"AbandonOldChart=false\n",
                        b"AbandonOldChart=true\nAbandonOldChart=false\n",
                        b"AbandonOldChart : no\n",
                        b"AbandonOldCh\\u0061rt=off\n"):
            with self.subTest(setting=setting):
                original = self.write_properties(setting)
                before = self.properties.stat()
                result = self.run_block()
                self.assertEqual(result.returncode, 0, result.stderr)
                self.assertTrue(self.started.exists())
                self.assertEqual(self.properties.read_bytes(), original + ENTRY)
                after = self.properties.stat()
                self.assertEqual(stat.S_IMODE(after.st_mode), 0o640)
                self.assertEqual((after.st_uid, after.st_gid),
                                 (before.st_uid, before.st_gid))
                self.assertEqual(after.st_ino, before.st_ino,
                                 "a waiting Java key writer must retain the same inode")
                again = self.run_block()
                self.assertEqual(again.returncode, 0, again.stderr)
                self.assertEqual(self.properties.read_bytes(), original + ENTRY)

    def test_repeated_starts_preserve_read_only_site_pool_settings_for_rollback(self):
        for settings in (
            b"db_max_active=0\ndb_max_wait=-1\n",
            b"db_max_active=-2\ndb_max_wait=250\n",
            b"db_max_active=1\ndb_max_wait=1\n",
            b"db_max_wait=0\n",
            b"db_max_active=-3000000000\ndb_max_wait=-9223372036854775809\n",
            b"db_max_active=\\u001f-1\\u0001\n",
            b"db_max_active=-1\ndb_max_active=45\ndb_max_wait=90000\n",
            b"db_max_active=4\ndb_max_\\u0061ctive : -1\ndb_max_wait=2\\\n 49\n",
            b"# db_max_active=-1\ndb_max_wait=invalid\n",
        ):
            with self.subTest(settings=settings):
                original = self.write_properties(b"AbandonOldChart=true\ndb_max_idle=8\n"
                                                 b"db_remove_abandoned_timeout=15\n" + settings)
                inode = self.properties.stat().st_ino
                self.properties.chmod(0o440)
                try:
                    for _ in range(2):
                        result = self.run_block()
                        self.assertEqual(result.returncode, 0, result.stderr)
                        self.assertEqual(self.properties.read_bytes(), original)
                        self.assertEqual(self.properties.stat().st_ino, inode)
                finally:
                    self.properties.chmod(0o640)

    def test_legacy_pool_values_survive_chart_cutover_and_home_override(self):
        key = b"encryption.util.secret.key=" + base64.b64encode(bytes(range(32))) + b"\n"
        original = (key + b"AbandonOldChart=false\n# Preserve operator settings\n"
                    b"db_max_active=4\ndb_max_\\u0061ctive : -1\ndb_max_wait=2\\\n 49\n"
                    b"db_validationQuery=select 1\ndb_remove_abandoned_timeout=15\n")
        self.properties.write_bytes(original)
        home = self.root / "home.properties"
        override = b"AbandonOldChart=true\ndb_max_wait=0\n"
        home.write_bytes(override)
        home.chmod(0o440)
        command = [str(self.java), "-cp", str(self.classes),
                   "io.github.carlos_emr.carlos.config.ConfigurationPreflightFixture"]
        for _ in range(2):
            result = self.run_block()
            self.assertEqual(result.returncode, 0, result.stderr)
            subprocess.run([*command, "verify", str(self.properties), str(home)], capture_output=True, check=True)
        self.assertEqual(self.properties.read_bytes(), original + ENTRY)
        self.assertEqual(home.read_bytes(), override)
        # A previous deployment loads these files with Java Properties, managed file first.
        for paths, wait in [([self.properties], "249"), ([self.properties, home], "0")]:
            loaded = subprocess.run([*command, "legacy-pool", *map(str, paths)],
                                    capture_output=True, check=True, text=True)
            self.assertEqual(loaded.stdout.splitlines(), ["-1", wait, "select 1", "15", "true"])

    def test_preprovisioned_podman_properties_need_no_write(self):
        # Rendered shape of the Podman template, including the retired validation setting.
        original = (b"AbandonOldChart=true\ndb_type=mysql\ndb_driver=com.mysql.cj.jdbc.Driver\n"
                    b"db_uri=jdbc:mysql://127.0.0.1:3306/\n"
                    b"db_name=clinic?zeroDateTimeBehavior=round&useOldAliasMetadataBehavior=true"
                    b"&jdbcCompliantTruncation=false&characterEncoding=UTF-8&connectionCollation=utf8mb4_general_ci\n"
                    b"db_validationQuery=select 1\nencryption.util.secret.key="
                    + base64.b64encode(bytes(range(32))) + b"\n")
        self.properties.write_bytes(original)
        self.properties.chmod(0o440)
        command = [str(self.java), "-cp", str(self.classes),
                   "io.github.carlos_emr.carlos.config.ConfigurationPreflightFixture"]
        subprocess.run([*command, "verify", str(self.properties), str(self.root / "absent")],
                       capture_output=True, check=True)
        self.assertEqual(self.properties.read_bytes(), original)

    def test_interrupted_lock_wait_preserves_the_writer_and_all_site_bytes(self):
        original = self.write_properties(b"AbandonOldChart=false\ndb_max_wait=0\n")
        subprocess.run([str(self.java), "-cp", str(self.classes),
                        "io.github.carlos_emr.carlos.config.ConfigurationPreflightFixture",
                        "interrupt-locked", str(self.properties)], check=True, capture_output=True)
        self.assertEqual(self.properties.read_bytes(), original)
        self.assertEqual(self.run_block().returncode, 0)
        self.assertEqual(self.properties.read_bytes(), original + ENTRY)

    def test_managed_and_home_paths_can_share_one_read_only_inode(self):
        original = (b"AbandonOldChart=true\ndb_max_wait=249\nencryption.util.secret.key="
                    + base64.b64encode(bytes(range(24))) + b"\n")
        self.properties.write_bytes(original)
        self.properties.chmod(0o440)
        home = self.root / "home.properties"
        home.hardlink_to(self.properties)
        result = subprocess.run([str(self.java), "-cp", str(self.classes),
                                 "io.github.carlos_emr.carlos.config.ConfigurationPreflightFixture",
                                 "verify", str(self.properties), str(home)], check=True, capture_output=True)
        self.assertNotIn(b"loads after", result.stderr)
        self.assertEqual(self.properties.read_bytes(), original)

    def test_missing_or_unknown_mode_cannot_rewrite_the_file(self):
        original = self.write_properties(b"db_max_wait=0\n")
        for args in ([], ["normalize-pool", str(self.properties)]):
            result = subprocess.run([str(self.java), "-cp", str(self.classes),
                                     "io.github.carlos_emr.carlos.config.PackagedConfigurationPreflight",
                                     *args], capture_output=True)
            self.assertEqual(result.returncode, 2)
            self.assertIn(b"reconcile|verify", result.stderr)
            self.assertEqual(self.properties.read_bytes(), original)

    def test_partial_chart_append_restores_original_bytes_before_retry(self):
        original = self.write_properties(b"AbandonOldChart=false\ndb_max_active=-1\n")
        command, env = self.command()
        limit = len(original + ENTRY) - 3

        def limit_append():
            signal.signal(signal.SIGXFSZ, signal.SIG_IGN)
            resource.setrlimit(resource.RLIMIT_FSIZE, (limit, limit))

        failed = subprocess.run(command, env=env, capture_output=True, preexec_fn=limit_append)
        self.assertNotEqual(failed.returncode, 0)
        self.assertFalse(self.started.exists())
        self.assertEqual(self.properties.read_bytes(), original)
        self.assertEqual(self.run_block().returncode, 0)
        self.assertEqual(self.properties.read_bytes(), original + ENTRY)

    def test_public_preflight_refuses_untrusted_paths_and_verifies_overrides_read_only(self):
        command = [str(self.java), f"-Duser.home={self.root / 'unused-home'}", "-cp", str(self.classes),
                   "io.github.carlos_emr.carlos.config.PackagedConfigurationPreflight"]
        original = (b"AbandonOldChart=true\ndb_max_wait=10\nencryption.util.secret.key="
                    + base64.b64encode(bytes(range(32))) + b"\n")
        self.properties.write_bytes(original)
        self.properties.chmod(0o660)
        rejected = subprocess.run([*command, "reconcile", str(self.properties)], capture_output=True, text=True)
        self.assertEqual(rejected.returncode, 1, rejected.stderr)
        self.assertIn("not root-controlled", rejected.stderr)
        self.properties.chmod(0o440)
        subprocess.run([*command, "verify", str(self.properties)], capture_output=True, check=True)
        self.assertEqual(self.properties.read_bytes(), original)

    def test_malformed_java_properties_leave_legacy_pool_file_untouched(self):
        original = self.write_properties(b"db_max_active=-1\nother=\\uXX99\n")
        result = self.run_block()
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("Malformed Java properties", result.stderr)
        self.assertFalse(self.started.exists())
        self.assertEqual(self.properties.read_bytes(), original)

    def test_terminates_trailing_continuation_before_mandatory_setting(self):
        for ending in (b"\\", b"\\\n", b"\\\r", b"\\\r\n"):
            with self.subTest(ending=ending):
                original = b"other=retained" + ending
                self.properties.write_bytes(original)
                result = self.run_block()
                self.assertEqual(result.returncode, 0, result.stderr)
                self.assertEqual(self.properties.read_bytes(), original + ENTRY)

    def test_failure_refuses_start_without_creating_stub_configuration(self):
        result = self.run_block()
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("AbandonOldChart=true", result.stderr)
        self.assertIn("application will not be started", result.stderr)
        self.assertFalse(self.properties.exists())
        self.assertFalse(self.started.exists())

    def test_directory_source_refuses_start(self):
        self.properties.mkdir()
        result = self.run_block()
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("AbandonOldChart=true", result.stderr)
        self.assertFalse(self.started.exists())
        self.assertTrue(self.properties.is_dir())

    def test_deferred_configure_still_persists_the_flag(self):
        original = self.write_properties(b"AbandonOldChart=false\n")
        result = self.run_block(lock_held="0")
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(self.properties.read_bytes(), original + ENTRY)

    def test_effective_true_is_unchanged_even_when_other_settings_follow_it(self):
        original = self.write_properties(b"AbandonOldChart=true\n")
        result = self.run_block()
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(self.properties.read_bytes(), original)

    def test_actual_java_escape_and_continuation_semantics_select_true(self):
        for setting in (b"AbandonOldCh\\u0061rt : true\n", b"AbandonOldChart=tr\\\n ue\n"):
            with self.subTest(setting=setting):
                original = self.write_properties(setting)
                result = self.run_block()
                self.assertEqual(result.returncode, 0, result.stderr)
                self.assertEqual(self.properties.read_bytes(), original)

    def test_upgrade_status_agrees_with_actual_java_properties(self):
        source = (ROOT / 'scripts/deb-upgrade-baseline.sh').read_text()
        function = re.search(r'\nproperties_without_cutover\(\) \{.*?\n\}', source, re.S).group(0)
        cases = (b'AbandonOldChart=true\nother=retained\n', b'AbandonOldChart=false\n',
                 b'AbandonOldCh\\u0061rt : true\n', b'AbandonOldChart=tr\\\n ue\n',
                 b'AbandonOldChart=true\nAbandonOldCh\\art=false\n',
                 b'  ! AbandonOldChart=false\\\nAbandonOldChart=true\n',
                 b'AbandonOldChart\\ =true\n', b'AbandonOldChart=TRUE\r\n# later comment\n')
        for data in cases:
            with self.subTest(data=data):
                self.properties.write_bytes(data)
                expected = subprocess.run([str(self.java), '-cp', str(self.classes),
                    'io.github.carlos_emr.carlos.config.ConfigurationPreflightFixture', 'status', str(self.properties)],
                    capture_output=True, text=True, check=True).stdout
                actual = subprocess.run(['bash', '-c', function + '\nproperties_without_cutover status'],
                    env={**os.environ, 'CARLOS_ETC_DIR': str(self.root)}, capture_output=True, text=True, check=True).stdout
                self.assertEqual(actual, expected)

    def test_explicit_false_override_is_announced_without_printing_its_value(self):
        self.write_properties(b"AbandonOldChart=FAKE-sensitive-setting\n")
        result = self.run_block()
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn("overriding", result.stderr)
        self.assertNotIn("FAKE-sensitive-setting", result.stderr)

    def test_provisioning_flock_is_not_reacquired_by_the_prestart(self):
        import fcntl
        self.write_properties(b"AbandonOldChart=false\n")
        with (self.root / ".finish-install.lock").open("w") as held:
            fcntl.flock(held, fcntl.LOCK_EX)
            result = self.run_block(lock_held="0")
        self.assertEqual(result.returncode, 0, result.stderr)

    def test_service_user_verification_keeps_key_and_home_precedence(self):
        key = b"encryption.util.secret.key=" + base64.b64encode(bytes(range(16))) + b"\n"
        self.properties.write_bytes(key + b"AbandonOldChart=true\n")
        home = self.root / "home.properties"
        home.write_bytes(key + b"other=keep\ndb_max_wait=0\n")
        command = [str(self.java), "-cp", str(self.classes),
                   "io.github.carlos_emr.carlos.config.ConfigurationPreflightFixture",
                   "verify", str(self.properties), str(home)]
        result = subprocess.run(command, capture_output=True, text=True, check=False)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn("loads after", result.stderr)
        self.assertEqual(home.read_bytes(), key + b"other=keep\ndb_max_wait=0\n" + ENTRY)
        self.assertNotIn(key.decode().strip(), result.stderr)
        self.assertEqual(self.properties.read_bytes(), key + b"AbandonOldChart=true\n")

    def test_invalid_or_missing_key_refuses_without_creating_one(self):
        for key in (b"", b"encryption.util.secret.key=\n", b"encryption.util.secret.key=FAKE-invalid-secret\n",
                    b"encryption.util.secret.key=AQID\n"):
            with self.subTest(key=key):
                original = key + b"AbandonOldChart=true\n"
                self.properties.write_bytes(original)
                result = subprocess.run([str(self.java), "-cp", str(self.classes),
                    "io.github.carlos_emr.carlos.config.ConfigurationPreflightFixture",
                    "verify", str(self.properties), str(self.root / "missing-home")],
                    capture_output=True, text=True, check=False)
                self.assertNotEqual(result.returncode, 0)
                self.assertEqual(self.properties.read_bytes(), original)
                self.assertNotIn("FAKE-invalid-secret", result.stderr)

    def test_service_jvm_uses_the_override_and_refuses_a_different_loaded_key(self):
        build = ROOT / "debian/build-configuration-preflight.sh"
        subprocess.run(["sh", str(build), str(self.root)], cwd=ROOT, check=True, capture_output=True)
        self.properties.write_text("AbandonOldChart=true\n")
        override = self.root / "configured override.properties"
        override.write_text("AbandonOldChart=true\nencryption.util.secret.key=AAAAAAAAAAAAAAAAAAAAAA==\n")
        home = self.root / "home"
        home.mkdir()
        command = [str(self.java),
                   f"-javaagent:{self.root / 'carlos-configuration-preflight.jar'}={self.properties}",
                   f"-Dcarlos_override_properties={override}", f"-Duser.home={home}",
                   "-cp", str(self.classes), "io.github.carlos_emr.carlos.config.ConfigurationPreflightFixture",
                   "verify-loaded-key"]
        subprocess.run([*command, str(override)], check=True, capture_output=True)
        different = self.root / "different.properties"
        different.write_text("AbandonOldChart=true\nencryption.util.secret.key=AQAAAAAAAAAAAAAAAAAAAA==\n")
        refused = subprocess.run([*command, str(different)], capture_output=True, text=True)
        self.assertNotEqual(refused.returncode, 0)
        self.assertIn("packaged encryption key changed during startup", refused.stderr)
        missing = subprocess.run([*command, str(self.properties)], capture_output=True, text=True)
        self.assertNotEqual(missing.returncode, 0)
        self.assertIn("packaged encryption key changed during startup", missing.stderr)

    def test_parallel_configures_append_one_complete_entry(self):
        original = self.write_properties(b"AbandonOldChart=false\ndb_max_wait=100\n")
        command, env = self.command()
        processes = [subprocess.Popen(command, env=env, stdout=subprocess.PIPE,
                                      stderr=subprocess.PIPE, text=True)
                     for _ in range(2)]
        try:
            for process in processes:
                _, stderr = process.communicate(timeout=15)
                self.assertEqual(process.returncode, 0, stderr)
            self.assertEqual(self.properties.read_bytes(), original + ENTRY)
        finally:
            for process in processes:
                if process.poll() is None:
                    process.kill()
                process.wait(timeout=5)

    def test_cutover_runs_after_configuration_render_and_before_service_start(self):
        source = POSTINST.read_text(encoding="utf-8")
        cutover = source.index("# BEGIN MODERN_CHART_CUTOVER")
        self.assertGreater(cutover, source.index("carlos-ctl init-config ||"))
        self.assertGreater(cutover, source.index("if ! with_kept_properties carlos-ctl db-users; then"))
        self.assertLess(cutover, source.index('emr_verb=start', cutover))
        self.assertNotIn('if [ "${PROVISION_LOCK_HELD}" = 1 ]', migration_block())
        service = (ROOT / "debian/carlos-emr.carlos-emr.service").read_text()
        self.assertIn("ExecStartPre=+/usr/lib/carlos-emr/carlos-emr-config-preflight reconcile", service)
        launcher = (ROOT / "debian/assets/bin/carlos-emr-tomcat").read_text()
        self.assertIn("-javaagent:/usr/share/carlos-emr/lib/carlos-configuration-preflight.jar", launcher)

    def test_fresh_install_skeleton_explicitly_selects_modern_chart(self):
        settings = re.findall(r"^AbandonOldChart=(.*)$", SHIPPED.read_text(), re.M)
        self.assertEqual(settings, ["true"])

    def test_postinst_document_skeleton_refuses_planted_symlink_and_preserves_modes(self):
        postinst = POSTINST.read_text(encoding="utf-8")
        # Non-systemd fallback must never run root `install -d` on CarlosDocument/carlos.
        self.assertNotIn('"${STATE}/CarlosDocument" "${STATE}/CarlosDocument/carlos"', postinst)
        marker = 'python3 - "${SHARE}/document-skeleton/carlos" "${STATE}/CarlosDocument" <<\'PY\'\n'
        start = postinst.index(marker) + len(marker)
        end = postinst.index("\nPY\n", start)
        helper = postinst[start:end]

        run_as = {}
        target_uid = None
        target_gid = None
        if os.geteuid() == 0:
            try:
                pw = pwd.getpwnam("carlos")
                gr = grp.getgrnam("carlos")
                target_uid, target_gid = pw.pw_uid, gr.gr_gid
            except KeyError:
                pw = pwd.getpwnam("nobody")
                run_as = {"user": pw.pw_uid, "group": pw.pw_gid, "extra_groups": []}
                target_uid, target_gid = pw.pw_uid, pw.pw_gid
            self.root.chmod(0o755)

        def prepare_for_target(path, writable=False):
            if target_uid is None:
                return
            for root_dir, dirnames, filenames in os.walk(path, followlinks=False):
                os.chmod(root_dir, 0o755 if not writable else 0o2750)
                if writable:
                    os.chown(root_dir, target_uid, target_gid)
                for filename in filenames:
                    entry = os.path.join(root_dir, filename)
                    if not os.path.islink(entry):
                        os.chmod(entry, 0o644)
                        if writable:
                            os.chown(entry, target_uid, target_gid)

        skeleton = self.root / "skeleton-src"
        (skeleton / "billing" / "invoices").mkdir(parents=True)
        (skeleton / "incomingdocs" / "1" / "Fax").mkdir(parents=True)
        (skeleton / "billing" / "readme.txt").write_bytes(b"skeleton-file\n")
        prepare_for_target(skeleton, writable=False)

        def populate(document_store):
            return subprocess.run([sys.executable, "-c", helper, str(skeleton), str(document_store)],
                                  capture_output=True, text=True, check=False, **run_as)

        normal_doc = self.root / "normal-doc"
        normal_doc.mkdir()
        prepare_for_target(normal_doc, writable=True)
        ok = populate(normal_doc)
        self.assertEqual(ok.returncode, 0, ok.stderr)
        invoices = normal_doc / "carlos" / "billing" / "invoices"
        self.assertTrue(invoices.is_dir())
        self.assertEqual(invoices.stat().st_mode & 0o7777, 0o2750)
        copied = normal_doc / "carlos" / "billing" / "readme.txt"
        self.assertEqual(copied.read_bytes(), b"skeleton-file\n")
        self.assertEqual(copied.stat().st_mode & 0o7777, 0o640)

        # An upgrade must restore group traversal for carlos-backup without replacing documents.
        store_root = normal_doc / "carlos"
        copied.write_bytes(b"retained site content\n")
        if target_gid is not None:
            os.chown(store_root, -1, 0)
        store_root.chmod(0o700)
        upgrade = populate(normal_doc)
        self.assertEqual(upgrade.returncode, 0, upgrade.stderr)
        self.assertEqual(stat.S_IMODE(store_root.stat().st_mode), 0o2750)
        self.assertEqual(store_root.stat().st_gid, target_gid if target_gid is not None else os.getegid())
        self.assertEqual(copied.read_bytes(), b"retained site content\n")

        # An administrator may own a complete store and allow the service to traverse it.
        if target_gid is not None:
            os.chown(store_root, 0, target_gid)
            store_root.chmod(0o2750)
            managed = populate(normal_doc)
            self.assertEqual(managed.returncode, 0, managed.stderr)
            self.assertEqual(store_root.stat().st_uid, 0)
            self.assertEqual(stat.S_IMODE(store_root.stat().st_mode), 0o2750)

        # A missing child under a read-only parent must be named for the administrator.
        invoices.rmdir()
        invoices.parent.chmod(0o550)
        denied = populate(normal_doc)
        self.assertNotEqual(denied.returncode, 0)
        self.assertIn(str(invoices), denied.stderr)
        self.assertIn("dpkg --configure carlos-emr", denied.stderr)
        self.assertFalse(invoices.exists())
        invoices.parent.chmod(0o2750)
        self.assertEqual(populate(normal_doc).returncode, 0)
        self.assertTrue(invoices.is_dir())

        outside = self.root / "outside-root-target"
        outside.mkdir()
        prepare_for_target(outside, writable=True)
        attack_doc = self.root / "attack-doc"
        (attack_doc / "carlos").mkdir(parents=True)
        (attack_doc / "carlos" / "billing").symlink_to(outside, target_is_directory=True)
        prepare_for_target(attack_doc, writable=True)
        blocked = populate(attack_doc)
        self.assertNotEqual(blocked.returncode, 0)
        self.assertIn("'billing'", blocked.stderr)
        self.assertTrue(
            os.strerror(errno.ENOTDIR) in blocked.stderr
            or os.strerror(errno.ELOOP) in blocked.stderr,
            blocked.stderr,
        )
        self.assertFalse((outside / "invoices").exists())
        self.assertFalse((outside / "readme.txt").exists())

        # A dangling file symlink must not be followed to create a file outside the store.
        dangling_target = outside / "created-via-dangling-link.txt"
        file_attack_doc = self.root / "file-attack-doc"
        (file_attack_doc / "carlos" / "billing").mkdir(parents=True)
        (file_attack_doc / "carlos" / "billing" / "readme.txt").symlink_to(dangling_target)
        prepare_for_target(file_attack_doc, writable=True)
        dangling_run = populate(file_attack_doc)
        self.assertEqual(dangling_run.returncode, 0, dangling_run.stderr)
        self.assertFalse(dangling_target.exists())
        self.assertTrue((file_attack_doc / "carlos" / "billing" / "readme.txt").is_symlink())


if __name__ == "__main__":
    unittest.main()
