# SPDX-License-Identifier: AGPL-3.0-only
# Copyright (C) 2026 CARLOS Contributors
"""Run on a disposable host with the candidate carlos-emr package installed."""

import grp
import os
import re
import runpy
import shlex
import stat
import subprocess
import tempfile
import unittest
from pathlib import Path

SHARE = Path("/usr/share/carlos-emr")
POSTINST = Path("/var/lib/dpkg/info/carlos-emr.postinst")
SHIPPED = SHARE / "skel" / "carlos.properties"
KEY = "db_remove_abandoned_timeout"


class TestReportLeaseUpgrade(unittest.TestCase):
    def temp_dir(self):
        return tempfile.TemporaryDirectory(dir="/var/lib/carlos-emr")

    def configure(self, properties, *, options="", override=None, home=None, env_text="", env_mode=0o644, setenv=False,
                  alternate_webapp=False, with_reload=False, previous="1.0", locked=True):
        postinst = POSTINST.read_text(encoding="utf-8")
        block = re.search(r"^    # BEGIN REPORT_LEASE_UPGRADE\n.*?^    # END REPORT_LEASE_UPGRADE$",
                          postinst, re.M | re.S)
        self.assertIsNotNone(block, "the report lease migration is missing from postinst")
        script = block.group(0)
        if with_reload:
            start = postinst.rindex('if [ "$1" = configure ]; then\n', 0, block.start())
            script = postinst[start:block.end()] + "\nfi"
        with tempfile.TemporaryDirectory(dir=properties.parent) as directory:
            Path(directory).chmod(0o755)
            # The installed launcher reads options from this environment file.
            # Paths with spaces also exercise Catalina's nested argument quoting.
            site_file = Path(directory) / "site override.properties"
            if override is not None:
                site_file.write_bytes(override)
                site_file.chmod(0o644)
            literal_file = Path(directory) / "literal.properties"
            literal_file.symlink_to(site_file.name)
            user_home = Path(directory) / "home"
            user_home.mkdir()
            user_home.chmod(0o755)
            if home is not None:
                (user_home / "carlos.properties").write_bytes(home)
                (user_home / "carlos.properties").chmod(0o644)
            flags = options.format(site=shlex.quote(str(site_file)), home=shlex.quote(str(user_home)))
            env_file = Path(directory) / "carlos-emr.env"
            probe = Path(directory) / "read-only-probe"
            probe.touch()
            os.chown(probe, 0, grp.getgrnam("carlos").gr_gid)
            probe.chmod(0o660)
            extra = env_text.replace("{probe}", shlex.quote(str(probe))).replace("{literal}", str(literal_file))
            base = Path(directory) / "catalina"
            (base / "bin").mkdir(parents=True)
            base.chmod(0o755)
            (base / "bin").chmod(0o755)
            (base / "webapps").mkdir(mode=0o755)
            conf = base / "conf"
            (conf / "Catalina/localhost").mkdir(parents=True)
            for path in (base / "webapps", conf, conf / "Catalina", conf / "Catalina/localhost"):
                path.chmod(0o755)
            stock = Path("/etc/carlos-emr/tomcat")
            for name in ("server.xml", "context.xml", "catalina.properties", "Catalina/localhost/carlos.xml"):
                data = (stock / name).read_bytes()
                if alternate_webapp and name.endswith("carlos.xml"):
                    other = Path(directory) / "clinic-webapp"
                    other_classes = other / "WEB-INF/classes"
                    other_classes.mkdir(parents=True)
                    (other_classes / "carlos.properties").write_text("db_remove_abandoned_timeout=15\n")
                    data = data.replace(b'docBase="/usr/share/carlos-emr/webapp/carlos"',
                                        f'docBase="{other}"'.encode())
                    self.assertIn(str(other).encode(), data)
                (conf / name).write_bytes(data)
                (conf / name).chmod(0o644)
            tomcat_home = Path(directory) / "tomcat"
            (tomcat_home / "bin").mkdir(parents=True)
            tomcat_home.chmod(0o755)
            (tomcat_home / "bin").chmod(0o755)
            for name in ("catalina.sh", "setclasspath.sh"):
                (tomcat_home / "bin" / name).symlink_to(Path("/usr/share/tomcat11/bin") / name)
            if setenv:
                hook = base / "bin" / "setenv.sh"
                hook.write_text(f'CATALINA_OPTS="$CATALINA_OPTS -Dcarlos_override_properties={shlex.quote(str(site_file))}"\n')
                hook.chmod(0o644)
            if env_mode is not None:
                env_file.write_text(f"CATALINA_HOME={tomcat_home}\nCATALINA_BASE={base}\n"
                                    + "CARLOS_JAVA_OPTS=" + shlex.quote(flags) + "\n" + extra)
                env_file.chmod(env_mode)
            result = subprocess.run(
                ["/bin/sh", "-ec", script, "postinst", "configure", previous],
                env={"PATH": "/usr/sbin:/usr/bin:/sbin:/bin", "SHARE": str(SHARE),
                     "STATE": str(properties.parent), "PROVISION_LOCK_HELD": str(int(locked)),
                     "PROPERTIES": str(properties), "ENV_FILE": str(env_file)},
                capture_output=True, text=True, check=True,
            )
            self.assertEqual(probe.read_bytes(), b"", "configure executed a site environment command")
            if override is not None:
                self.assertEqual(site_file.read_bytes(), override)
            return result

    def warning_for(self, installed, *, expected=None, **launch):
        with self.temp_dir() as directory:
            Path(directory).chmod(0o711)
            properties = Path(directory) / "carlos.properties"
            properties.write_bytes(installed)
            gid = grp.getgrnam("carlos").gr_gid
            os.chown(properties, 0, gid)
            properties.chmod(0o640)
            result = self.configure(properties, **launch)
            self.assertEqual(properties.read_bytes(), installed if expected is None else expected)
            self.assertEqual(stat.S_IMODE(properties.stat().st_mode), 0o640)
            self.assertEqual((properties.stat().st_uid, properties.stat().st_gid), (0, gid))
            self.assertEqual(list(Path(directory).glob("carlos.properties.*")), [])
            return result.stderr

    def test_upgrade_adopts_shipped_timeout_and_preserves_other_bytes(self):
        before = b"# site settings\r\ndb_remove_abandoned = true\r\n"
        after = b"clinic.name=Cliniq\xfce"
        for old in (b"db_remove_abandoned_timeout = 15\n", b"db_remove_abandoned_timeout=15\r\n",
                    b"  db_remove_abandoned_timeout : 15  \r\n"):
            with self.subTest(old=old):
                self.assertEqual(self.warning_for(before + old + after, expected=before + after), "")

    def test_retries_after_lock_deferral_and_preserves_a_later_opt_back_to_15(self):
        with self.temp_dir() as directory:
            Path(directory).chmod(0o711)
            properties = Path(directory) / "carlos.properties"
            old = b"db_remove_abandoned_timeout = 15\n"
            properties.write_bytes(old)
            properties.chmod(0o644)
            self.configure(properties, locked=False)
            self.assertEqual(properties.read_bytes(), old)
            self.configure(properties)
            self.assertEqual(properties.read_bytes(), b"")
            properties.write_bytes(old)
            self.assertIn("resolves to 15 seconds", self.configure(properties).stderr)
            self.assertEqual(properties.read_bytes(), old)

    def test_fresh_install_leaves_a_subsequent_custom_setting_in_place(self):
        with self.temp_dir() as directory:
            Path(directory).chmod(0o711)
            properties = Path(directory) / "carlos.properties"
            properties.write_bytes(SHIPPED.read_bytes())
            properties.chmod(0o644)
            self.configure(properties, previous="")
            old = b"db_remove_abandoned_timeout = 15\n"
            properties.write_bytes(old)
            self.assertIn("resolves to 15 seconds", self.configure(properties).stderr)
            self.assertEqual(properties.read_bytes(), old)

    def test_fresh_install_records_marker_when_launch_is_unverifiable(self):
        with self.temp_dir() as directory:
            root = Path(directory)
            root.chmod(0o711)
            properties = root / "carlos.properties"
            properties.write_bytes(SHIPPED.read_bytes())
            properties.chmod(0o644)
            fresh = self.configure(properties, previous="",
                                   env_text="BASH_ENV=/unverifiable-launch\n")
            self.assertIn("could not verify", fresh.stderr)
            self.assertTrue((root / ".report-lease-default-migrated").exists())

            custom = b"db_remove_abandoned_timeout = 15\n"
            properties.write_bytes(custom)
            self.assertIn("resolves to 15 seconds", self.configure(properties).stderr)
            self.assertEqual(properties.read_bytes(), custom)

    def test_purge_then_reinstall_migrates_retained_stock_15_once(self):
        with self.temp_dir() as directory:
            root = Path(directory)
            root.chmod(0o711)
            properties = root / "carlos.properties"
            marker = root / ".report-lease-default-migrated"
            old = b"db_remove_abandoned_timeout = 15\nclinic.name=Retained\n"
            properties.write_bytes(old)
            properties.chmod(0o644)

            unavailable = self.configure(properties, previous="",
                                         env_text="BASH_ENV=/unverifiable-launch\n")
            self.assertIn("could not verify", unavailable.stderr)
            self.assertEqual(properties.read_bytes(), old)
            self.assertFalse(marker.exists())

            reinstall = self.configure(properties, previous="")
            self.assertEqual(reinstall.stderr, "")
            self.assertIn("migrated the old 15-second", reinstall.stdout)
            self.assertEqual(properties.read_bytes(), b"clinic.name=Retained\n")
            self.assertTrue(marker.exists())

            # A subsequent explicit opt-back to 15 is preserved.
            properties.write_bytes(old)
            later = self.configure(properties, previous="1.0")
            self.assertIn("resolves to 15 seconds", later.stderr)
            self.assertEqual(properties.read_bytes(), old)

    def test_keeps_a_stock_looking_continuation_and_duplicate_literals(self):
        stock = b"db_remove_abandoned_timeout = 15\n"
        self.assertEqual(self.warning_for(b"note=continued\\\n" + stock), "")
        self.assertIn("resolves to 15 seconds", self.warning_for(stock + stock))

    def test_separate_properties_do_not_migrate_or_mark_the_managed_file(self):
        old = b"db_remove_abandoned_timeout = 15\n"
        for launch in ({"env_text": "PROPERTIES={literal}\n"},
                       {"options": "-Dcarlos_override_properties={site}"}):
            with self.subTest(launch=launch), self.temp_dir() as directory:
                root = Path(directory)
                root.chmod(0o755)
                managed = root / "carlos.properties"
                marker = root / ".report-lease-default-migrated"
                managed.write_bytes(old)
                managed.chmod(0o644)
                self.assertIn("resolves to 15 seconds", self.configure(managed, override=old, **launch).stderr)
                self.assertFalse(marker.exists())
                safe = b"db_remove_abandoned_timeout = 420\n"
                self.assertEqual(self.configure(managed, override=safe, **launch).stderr, "")
                self.assertEqual(managed.read_bytes(), old)
                self.assertFalse(marker.exists())

    def test_unverifiable_launch_preserves_the_managed_file_without_marking_it(self):
        old = b"db_remove_abandoned_timeout = 15\n"
        for launch in ({"alternate_webapp": True}, {"setenv": True}, {"options": "-Duser.home=/tmp"},
                       {"env_text": "BASH_ENV=/private-marker\n"}):
            with self.subTest(launch=launch), self.temp_dir() as directory:
                root = Path(directory)
                root.chmod(0o755)
                managed = root / "carlos.properties"
                managed.write_bytes(old)
                managed.chmod(0o644)
                result = self.configure(managed, **launch)
                self.assertIn("could not verify", result.stderr)
                self.assertEqual(managed.read_bytes(), old)
                self.assertFalse((root / ".report-lease-default-migrated").exists())

    def test_fresh_install_with_separate_properties_preserves_a_later_custom_15(self):
        with self.temp_dir() as directory:
            root = Path(directory)
            root.chmod(0o755)
            managed = root / "carlos.properties"
            managed.write_bytes(SHIPPED.read_bytes())
            managed.chmod(0o644)
            fresh = self.configure(managed, previous="", override=b"db_remove_abandoned_timeout=420\n",
                                   env_text="PROPERTIES={literal}\n")
            self.assertEqual(fresh.stderr, "")
            self.assertTrue((root / ".report-lease-default-migrated").exists())

            old = b"db_remove_abandoned_timeout = 15\n"
            managed.write_bytes(old)
            self.assertIn("resolves to 15 seconds", self.configure(managed).stderr)
            self.assertEqual(managed.read_bytes(), old)

    def test_warns_when_an_upgrade_retains_the_previous_stock_setting(self):
        warning = self.warning_for(
            b"db_remove_abandoned = true\ndb_remove_abandoned_timeout = 15\n", locked=False
        )
        self.assertIn(KEY, warning)
        self.assertIn("resolves to 15 seconds", warning)
        self.assertIn("360", warning)
        self.assertIn("sudo carlos-ctl restart", warning)

    def test_accepts_the_shipped_service_environment_and_literal_assignments(self):
        stock = (SHARE / "skel" / "carlos-emr.env").read_text()
        settings = stock + "\nCARLOS_JAVA_OPTS='' # local setting\n"
        self.assertEqual("", self.warning_for(b"db_remove_abandoned_timeout=420\n", env_text=settings))

    def test_uses_packaged_defaults_only_when_the_optional_environment_file_is_absent(self):
        old = b"db_remove_abandoned_timeout=15\n"
        with self.temp_dir() as directory:
            root = Path(directory)
            root.chmod(0o755)
            properties = root / "carlos.properties"
            properties.write_bytes(old)
            properties.chmod(0o644)
            marker = root / ".report-lease-default-migrated"

            self.assertIn("could not verify", self.configure(properties, env_mode=0o600).stderr)
            self.assertEqual(properties.read_bytes(), old)
            self.assertFalse(marker.exists())

            self.assertEqual(self.configure(properties, env_mode=None).stderr, "")
            self.assertEqual(properties.read_bytes(), b"")
            self.assertTrue(marker.is_file())

    def test_preserves_a_site_specific_setting(self):
        self.assertEqual(self.warning_for(b"db_remove_abandoned_timeout = 17\n"), "")

    def test_uses_the_last_selected_file_instead_of_the_managed_file(self):
        flags = "-Dcarlos_override_properties=/missing -Dcarlos_override_properties={site}"
        unsafe = b"db_remove_abandoned_timeout=15\n"
        safe = b"db_remove_abandoned_timeout=420\n"
        self.assertIn("resolves to 15 seconds", self.warning_for(safe, options=flags, override=unsafe))
        self.assertEqual("", self.warning_for(unsafe, options=flags, override=safe))
        self.assertEqual("", self.warning_for(unsafe, options=flags, override=b""))

    def test_uses_the_literal_properties_path_selected_by_the_service_wrapper(self):
        warning = self.warning_for(b"db_remove_abandoned_timeout=420\n", env_text="PROPERTIES={literal}\n",
                                   override=b"db_remove_abandoned_timeout=15\n")
        self.assertIn("resolves to 15 seconds", warning)

    def test_service_home_loads_after_the_selected_override(self):
        flags = "-Duser.home={home} -Dcarlos_override_properties={site}"
        warning = self.warning_for(b"", options=flags, override=b"db_remove_abandoned_timeout=420\n",
                                   home=b"db_remove_abandoned_timeout=15\n")
        self.assertIn("resolves to 15 seconds", warning)

    def test_unreadable_selection_or_indirect_options_warn_without_exposing_values(self):
        for flags in ("-Dcarlos_override_properties={site}", "@/private-marker", "-Duser.dir=/private-marker"):
            with self.subTest(flags=flags):
                warning = self.warning_for(b"db_remove_abandoned_timeout=360\n", options=flags)
                self.assertIn("could not verify", warning)
                self.assertNotIn("private-marker", warning)

    def test_reports_that_a_catalina_startup_hook_can_change_the_selection(self):
        warning = self.warning_for(b"db_remove_abandoned_timeout=360\n", setenv=True,
                                   override=b"db_remove_abandoned_timeout=15\n")
        self.assertIn("could not verify", warning)

    def test_alternate_webapp_defaults_require_manual_verification(self):
        self.assertIn("could not verify", self.warning_for(b"", alternate_webapp=True))

    def test_replaced_tomcat_launch_scripts_require_manual_verification(self):
        safe = b"db_remove_abandoned_timeout=360\n"
        env_text = "CATALINA_HOME=/usr/share/tomcat11\n"
        stock_bin = Path("/usr/share/tomcat11/bin")
        self.assertEqual("", self.warning_for(safe, env_text=env_text))
        with tempfile.TemporaryDirectory(dir=stock_bin) as directory:
            for name in ("catalina.sh", "setclasspath.sh"):
                with self.subTest(script=name):
                    script = stock_bin / name
                    backup = Path(directory) / name
                    replacement = backup.with_suffix(".local")
                    os.link(script, backup)
                    replacement.write_bytes(backup.read_bytes() + b"\n# Locally replaced script.\n")
                    replacement.chmod(stat.S_IMODE(backup.stat().st_mode))
                    replacement.replace(script)
                    try:
                        self.assertIn("could not verify", self.warning_for(safe, env_text=env_text))
                    finally:
                        backup.replace(script)
        self.assertEqual("", self.warning_for(safe, env_text=env_text))

    def test_diverted_carlos_wrapper_preserves_the_lease_and_allows_retry(self):
        self.check_diverted_launcher("carlos-emr-tomcat")

    def test_diverted_carlos_preflight_preserves_the_lease_and_allows_retry(self):
        self.check_diverted_launcher("carlos-emr-config-preflight")

    def test_diverted_o19_guard_preserves_the_lease_and_allows_retry(self):
        self.check_diverted_launcher("carlos-emr-o19-guard")

    def test_diverted_config_recovery_guard_preserves_the_lease_and_allows_retry(self):
        self.check_diverted_launcher("carlos-emr-config-recovery-guard")

    def check_diverted_launcher(self, name):
        launcher = Path("/usr/lib/carlos-emr") / name
        legacy = b"db_remove_abandoned_timeout=15\n"
        with self.temp_dir() as configuration:
            root = Path(configuration)
            root.chmod(0o711)
            properties = root / "carlos.properties"
            properties.write_bytes(legacy)
            gid = grp.getgrnam("carlos").gr_gid
            os.chown(properties, 0, gid)
            properties.chmod(0o640)
            marker = root / ".report-lease-default-migrated"
            with tempfile.TemporaryDirectory(dir=launcher.parent) as directory:
                diverted = Path(directory) / launcher.name
                command = ["/usr/bin/dpkg-divert", "--local", "--rename", "--divert", str(diverted)]
                subprocess.run(command + ["--add", str(launcher)], check=True, capture_output=True)
                try:
                    launcher.write_bytes(diverted.read_bytes() + b"\n# Locally replaced launcher.\n")
                    launcher.chmod(0o755)
                    self.assertIn("could not verify", self.configure(properties).stderr)
                    self.assertEqual(properties.read_bytes(), legacy)
                    self.assertFalse(marker.exists())
                finally:
                    launcher.unlink(missing_ok=True)
                    subprocess.run(command + ["--remove", str(launcher)], check=True, capture_output=True)
            self.assertEqual(self.configure(properties).stderr, "")
            self.assertEqual(properties.read_bytes(), b"")
            self.assertTrue(marker.is_file())
            self.assertEqual(stat.S_IMODE(properties.stat().st_mode), 0o640)
            self.assertEqual((properties.stat().st_uid, properties.stat().st_gid), (0, gid))
            self.assertEqual(list(root.glob("carlos.properties.*")), [])

    def test_repeated_service_properties_preserve_the_lease_and_allow_retry(self):
        dropins = Path("/run/systemd/system/carlos-emr.service.d")
        created_directory = not dropins.exists()
        dropins.mkdir(exist_ok=True)
        reload_manager = ["/usr/bin/systemctl", "daemon-reload"]
        try:
            with self.temp_dir() as directory:
                root = Path(directory)
                root.chmod(0o755)
                clinic_env = root / "clinic.env"
                clinic_env.write_text("JAVA_TOOL_OPTIONS=-Duser.home=/var/lib/clinic\n")
                properties = root / "carlos.properties"
                legacy = b"db_remove_abandoned_timeout=15\n"
                marker = root / ".report-lease-default-migrated"
                for name, settings in (
                    ("EnvironmentFiles", f"EnvironmentFile=\nEnvironmentFile={clinic_env}\n"
                                         "EnvironmentFile=-/etc/carlos-emr/carlos-emr.env"),
                    ("ExecStartPreEx", "ExecStartPre=\nExecStartPre=/bin/true\n"
                                       "ExecStartPre=+/usr/lib/carlos-emr/carlos-emr-config-preflight reconcile"),
                ):
                    with self.subTest(property=name):
                        properties.write_bytes(legacy)
                        properties.chmod(0o644)
                        marker.unlink(missing_ok=True)
                        with tempfile.NamedTemporaryFile(mode="w", dir=dropins, suffix=".conf") as dropin:
                            dropin.write("[Service]\n" + settings + "\n")
                            dropin.flush()
                            os.chmod(dropin.name, 0o644)
                            subprocess.run(reload_manager, check=True)
                            shown = subprocess.check_output(
                                ["/usr/bin/systemctl", "show", "-p", name, "carlos-emr.service"], text=True)
                            self.assertEqual(len([line for line in shown.splitlines() if line.startswith(name + "=")]), 2)
                            self.assertIn("could not verify", self.configure(properties).stderr)
                            self.assertEqual(properties.read_bytes(), legacy)
                            self.assertFalse(marker.exists())
                        subprocess.run(reload_manager, check=True)
                        self.assertEqual(self.configure(properties).stderr, "")
                        self.assertEqual(properties.read_bytes(), b"")
                        self.assertTrue(marker.is_file())
        finally:
            if created_directory:
                dropins.rmdir()
            subprocess.run(reload_manager, check=True)

    def test_reloads_changed_unit_before_checking_a_retained_lease(self):
        dropins = Path("/run/systemd/system/carlos-emr.service.d")
        created_directory = not dropins.exists()
        dropins.mkdir(exist_ok=True)
        try:
            with tempfile.NamedTemporaryFile(mode="w", dir=dropins, prefix="lease-check-", suffix=".conf") as f:
                f.write("[Service]\n# Exercise an upgrade with new unit files on disk.\n")
                f.flush()
                os.chmod(f.name, 0o644)
                stale = subprocess.check_output(
                    ["/usr/bin/systemctl", "show", "--value", "-p", "NeedDaemonReload", "carlos-emr.service"],
                    text=True).strip()
                self.assertEqual(stale, "yes")
                warning = self.warning_for(b"db_remove_abandoned_timeout=15\n", with_reload=True, locked=False)
                self.assertIn("resolves to 15 seconds", warning)
        finally:
            if created_directory:
                dropins.rmdir()
            subprocess.run(["/usr/bin/systemctl", "daemon-reload"], check=True)

    def test_refuses_dynamic_environment_settings_without_executing_them(self):
        warning = self.warning_for(b"db_remove_abandoned_timeout=360\n",
                                   env_text='CARLOS_JAVA_OPTS="$(printf private-marker > {probe})"\n')
        self.assertIn("could not verify", warning)
        self.assertNotIn("private-marker", warning)

    def test_warns_when_a_path_would_be_hidden_in_the_service_mount_namespace(self):
        warning = self.warning_for(b"db_remove_abandoned_timeout=420\n", options="-Duser.home=/tmp")
        self.assertIn("could not verify", warning)

    def test_rejects_site_agents_that_can_change_system_properties(self):
        for option in ("-javaagent:/private-marker.jar", "-agentlib:private-marker", "-agentpath:/private-marker"):
            with self.subTest(option=option):
                warning = self.warning_for(b"db_remove_abandoned_timeout=360\n", options=option)
                self.assertIn("could not verify", warning)
                self.assertNotIn("private-marker", warning)

    def test_rejects_shell_startup_files_and_relative_wrapper_paths(self):
        for setting in ("BASH_ENV=/private-marker", "PROPERTIES=relative.properties"):
            with self.subTest(setting=setting):
                warning = self.warning_for(b"db_remove_abandoned_timeout=360\n", env_text=setting + "\n")
                self.assertIn("could not verify", warning)
                self.assertNotIn("private-marker", warning)

    def test_warns_when_tomcat_can_select_another_java_home_or_launcher(self):
        for key, value in (("JSSE_OPTS", "-Duser.home=/private-marker"),
                           ("CATALINA_LOGGING_CONFIG", "-Duser.home=/private-marker"),
                           ("LOGGING_MANAGER", "-Duser.home=/private-marker"),
                           ("_RUNJAVA", "/private-marker/bin/java"),
                           ("JAVA_HOME", "/private-marker")):
            with self.subTest(key=key):
                warning = self.warning_for(b"db_remove_abandoned_timeout=360\n", env_text=f"{key}={value}\n")
                self.assertIn("could not verify", warning)
                self.assertNotIn("private-marker", warning)

    def test_detects_jvm_options_in_a_real_systemd_drop_in(self):
        # Use a private, never-started unit on the disposable package test host.
        check = runpy.run_path("/usr/lib/carlos-emr/carlos-emr-report-lease-check")["service_environment_is_known"]
        reload_manager = ["/usr/bin/systemctl", "daemon-reload"]
        try:
            with tempfile.NamedTemporaryFile(mode="w", dir="/run/systemd/system", prefix="carlos-lease-test-",
                                             suffix=".service") as unit:
                unit.write("[Service]\nUser=carlos\nGroup=carlos\n"
                           "EnvironmentFile=-/etc/carlos-emr/carlos-emr.env\n"
                           "ExecCondition=+/usr/lib/carlos-emr/carlos-emr-o19-guard\n"
                           "ExecCondition=+/usr/lib/carlos-emr/carlos-emr-config-recovery-guard\n"
                           "ExecStartPre=+/usr/lib/carlos-emr/carlos-emr-config-preflight reconcile\n"
                           "ExecStart=/usr/lib/carlos-emr/carlos-emr-tomcat run\n")
                unit.flush()
                unit_path = Path(unit.name)
                unit_path.chmod(0o644)
                subprocess.run(reload_manager, check=True)
                self.assertTrue(check(unit_path.name))
                dropin = Path(unit.name + ".d")
                dropin.mkdir()
                conf = dropin / "site.conf"
                try:
                    for setting in ('Environment="JAVA_TOOL_OPTIONS=-Duser.home=/private-marker"',
                                    "SupplementaryGroups=adm", "ExtensionDirectories=/opt/site-overlay",
                                    "ExecCondition=/bin/true",
                                    # Dropping the recovery guard is also an unpackaged condition list.
                                    "ExecCondition=\nExecCondition=+/usr/lib/carlos-emr/carlos-emr-o19-guard",
                                    "ExecStartPre=+/usr/local/bin/stage-settings",
                                    "ExecStartPre=\nExecStartPre=/usr/lib/carlos-emr/carlos-emr-config-preflight reconcile"):
                        with self.subTest(setting=setting):
                            conf.write_text(f"[Service]\n{setting}\n")
                            subprocess.run(reload_manager, check=True)
                            self.assertFalse(check(unit_path.name))
                finally:
                    conf.unlink(missing_ok=True)
                    dropin.rmdir()
        finally:
            subprocess.run(reload_manager, check=True)

    def test_last_definition_wins(self):
        old = b"  db_remove_abandoned_timeout : 15  \r\n"
        custom = b"\tdb_remove_abandoned_timeout 420\r\n"
        self.assertEqual(self.warning_for(old + custom), "")
        self.assertIn("resolves to 15 seconds", self.warning_for(custom + old))

    def test_warns_for_a_continued_effective_timeout(self):
        installed = b"db_remove_abandoned_timeout=360\r\ndb_remove_abandoned_timeout = \\\r\n\t15\r\n"
        self.assertIn("resolves to 15 seconds", self.warning_for(installed))

    def test_uses_the_effective_spelling_of_an_escaped_key(self):
        stock = b"db_remove_abandoned_timeout=15\n"
        custom = b"db_remove_abandoned_time\\u006fut : 420\n"
        self.assertEqual(self.warning_for(stock + custom), "")
        self.assertIn("resolves to 15 seconds", self.warning_for(custom + stock))

    def test_current_skeleton_does_not_warn(self):
        shipped = SHIPPED.read_bytes()
        self.assertRegex(shipped, rb"(?m)^db_remove_abandoned_timeout\s*=\s*360$")
        self.assertEqual(self.warning_for(shipped), "")

    def test_warns_for_equivalent_15_second_values(self):
        for value in (b"015", b"+15", b"0x0f", b"${site.lease}", b"${missing.lease:15}"):
            with self.subTest(value=value):
                installed = b"site.lease=15\ndb_remove_abandoned_timeout=" + value + b"\n"
                self.assertIn("resolves to 15 seconds", self.warning_for(installed))

    def test_respects_a_referenced_site_override(self):
        self.assertEqual(self.warning_for(b"db_remove_abandoned_timeout=${site.lease}\nsite.lease=420\n"), "")

    def test_reports_an_uncheckable_value_without_printing_it(self):
        for value in (b"${private-marker}", b"private-marker", b"${db_remove_abandoned_timeout}"):
            with self.subTest(value=value):
                warning = self.warning_for(b"db_remove_abandoned_timeout=" + value + b"\n")
                self.assertIn("could not verify", warning)
                self.assertNotIn("private-marker", warning)


if __name__ == "__main__":
    unittest.main()
