# SPDX-License-Identifier: AGPL-3.0-or-later
# Copyright (C) 2026 CARLOS Contributors
"""Regression tests for CATALINA_BASE ownership, ReadWritePaths, postinst
symlink hardening, and carlos-emr-tomcat fail-closed guards (issue #6679).

Run (from the repository root):
    python3 -m unittest discover -s debian/assets/tests
"""

import os
import pwd
import re
import shutil
import socket
import stat
import subprocess
import tempfile
import threading
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
TMPFILES = ROOT / "debian" / "carlos-emr.tmpfiles"
POSTINST = ROOT / "debian" / "carlos-emr.postinst"
SERVICE = ROOT / "debian" / "carlos-emr.carlos-emr.service"
LAUNCHER = ROOT / "debian" / "assets" / "bin" / "carlos-emr-tomcat"


def parse_tmpfiles():
    entries = {}
    for line in TMPFILES.read_text(encoding="utf-8").splitlines():
        stripped = line.strip()
        if not stripped or stripped.startswith("#"):
            continue
        parts = stripped.split()
        if len(parts) < 5:
            continue
        entries[parts[1]] = (parts[0], parts[2], parts[3], parts[4])
    return entries


def service_directives():
    lines = []
    for line in SERVICE.read_text(encoding="utf-8").splitlines():
        stripped = line.strip()
        if not stripped or stripped.startswith("#"):
            continue
        lines.append(stripped)
    return lines


def extract_catalina_base_block():
    text = POSTINST.read_text(encoding="utf-8")
    match = re.search(
        r"(# --- CATALINA_BASE -+\n.*?)(?=\n        # The context descriptor is a conffile)",
        text,
        re.S,
    )
    if match is None:
        raise AssertionError("could not locate CATALINA_BASE section in debian/carlos-emr.postinst")
    return match.group(1)


class TestTmpfilesCatalinaBoundaries(unittest.TestCase):
    def test_catalina_base_webapps_and_lib_are_root_owned(self):
        entries = parse_tmpfiles()
        self.assertEqual(entries.get("/var/lib/carlos-emr/catalina"), ("d", "0750", "root", "carlos"))
        self.assertEqual(entries.get("/var/lib/carlos-emr/catalina/webapps"), ("d", "0550", "root", "carlos"))
        self.assertEqual(entries.get("/var/lib/carlos-emr/catalina/lib"), ("d", "0750", "root", "carlos"))

    def test_only_runtime_state_subdirs_under_catalina_are_carlos_owned(self):
        entries = parse_tmpfiles()
        for subdir in ("work", "temp", "prefs"):
            with self.subTest(subdir=subdir):
                self.assertEqual(
                    entries.get(f"/var/lib/carlos-emr/catalina/{subdir}"),
                    ("d", "0750", "carlos", "carlos"),
                )
        # Ensure no unexpected carlos-owned paths sit under catalina/.
        carlos_owned = {
            path for path, (_t, _m, uid, _g) in entries.items()
            if path.startswith("/var/lib/carlos-emr/catalina") and uid == "carlos"
        }
        self.assertEqual(
            carlos_owned,
            {
                "/var/lib/carlos-emr/catalina/work",
                "/var/lib/carlos-emr/catalina/temp",
                "/var/lib/carlos-emr/catalina/prefs",
            },
        )


class TestServiceReadWritePaths(unittest.TestCase):
    EXPECTED_PATHS = [
        "/var/lib/carlos-emr/catalina/work",
        "/var/lib/carlos-emr/catalina/temp",
        "/var/lib/carlos-emr/catalina/prefs",
        "/var/lib/carlos-emr/heapdumps",
        "/var/lib/carlos-emr/CarlosDocument",
        "/var/log/carlos-emr/tomcat",
        "/run/carlos-emr",
        # The packaged ONE ID keystore directory, which the ONE ID administration
        # page writes keystores into; "-" because an install that never made
        # the directory must still start.
        "-/etc/carlos-emr/oneid-keystores",
        "-/var/lib/carlos-emr/cds-export/store",
        "-/var/lib/carlos-emr/cds-export/import",
        "-/var/lib/carlos-emr/cds-export/settings",
    ]

    def test_protect_system_strict_and_narrowed_read_write_paths(self):
        lines = service_directives()
        self.assertIn("ProtectSystem=strict", lines)
        rw_lines = [line.split("=", 1)[1] for line in lines if line.startswith("ReadWritePaths=")]
        self.assertEqual(len(rw_lines), 1, "expected a single ReadWritePaths= directive")
        paths = rw_lines[0].split()
        self.assertEqual(paths, self.EXPECTED_PATHS)
        for forbidden in (
            "/etc/carlos-emr/cds-export-keys",
            "/var/lib/carlos-emr/cds-export",
            "/var/lib/carlos-emr/cds-export/selection",
            "/var/lib/carlos-emr",
            "/var/lib/carlos-emr/catalina",
            "/var/lib/carlos-emr/catalina/webapps",
            "/var/lib/carlos-emr/catalina/lib",
            "/var/log/carlos-emr",
        ):
            self.assertNotIn(forbidden, paths)
            self.assertNotIn("-" + forbidden, paths)


class TestPostinstCatalinaBoundaries(unittest.TestCase):
    def setUp(self):
        self._tmp = tempfile.TemporaryDirectory(prefix="carlos-postinst-cat-")
        self.addCleanup(self._tmp.cleanup)
        self.root = Path(self._tmp.name)
        self.state = self.root / "var/lib/carlos-emr"
        self.conf_dir = self.root / "etc/carlos-emr"
        self.tomcat_logs = self.root / "var/log/carlos-emr/tomcat"
        self.state.mkdir(parents=True)
        (self.conf_dir / "tomcat").mkdir(parents=True)
        self.tomcat_logs.mkdir(parents=True)
        self.install_log = self.root / "install-calls.log"

        # Recording wrapper around `install` that verifies exact -d/-m/-o/-g
        # flags while applying mkdir + chmod without requiring root privileges.
        self.shim_dir = self.root / "bin"
        self.shim_dir.mkdir()
        install_shim = self.shim_dir / "install"
        install_shim.write_text(
            "#!/bin/sh\n"
            "set -eu\n"
            f'printf "%s\\n" "$*" >> "{self.install_log}"\n'
            "mode=''\n"
            "dir_mode=0\n"
            "while [ $# -gt 0 ]; do\n"
            "  case \"$1\" in\n"
            "    -d) dir_mode=1; shift ;;\n"
            "    -m) mode=\"$2\"; shift 2 ;;\n"
            "    -o|-g) shift 2 ;;\n"
            "    --) shift; break ;;\n"
            "    *) break ;;\n"
            "  esac\n"
            "done\n"
            "if [ \"$dir_mode\" = 1 ]; then\n"
            "  for target in \"$@\"; do\n"
            "    mkdir -p \"$target\"\n"
            "    [ -z \"$mode\" ] || chmod \"$mode\" \"$target\"\n"
            "  done\n"
            "fi\n",
            encoding="utf-8",
        )
        install_shim.chmod(0o755)

    def run_catalina_block(self, mountinfo_path=None, user=None):
        block = extract_catalina_base_block()
        # Relocate the fixed log path so we stay strictly inside self.root.
        block = block.replace("/var/log/carlos-emr/tomcat", str(self.tomcat_logs))
        if mountinfo_path is not None:
            block = block.replace("/proc/self/mountinfo", str(mountinfo_path))
        script = f'set -eu\nSTATE="{self.state}"\nCONF_DIR="{self.conf_dir}"\n{block}\n'
        env = {
            "PATH": f"{self.shim_dir}:{os.environ.get('PATH', '/usr/bin:/bin')}",
        }
        kwargs = {}
        if user is not None:
            kwargs["user"] = user
        return subprocess.run(
            ["/bin/sh", "-c", script],
            env=env,
            capture_output=True,
            text=True,
            timeout=15,
            check=False,
            **kwargs,
        )

    def recorded_installs(self):
        if not self.install_log.exists():
            return []
        return self.install_log.read_text(encoding="utf-8").splitlines()

    def test_postinst_has_valid_posix_sh_syntax(self):
        result = subprocess.run(
            ["/bin/sh", "-n", str(POSTINST)],
            capture_output=True,
            text=True,
            timeout=15,
        )
        self.assertEqual(result.returncode, 0, result.stderr)

    def test_postinst_non_systemd_fallback_defers_catalina_setup_to_hardened_block(self):
        text = POSTINST.read_text(encoding="utf-8")
        dirs_match = re.search(
            r"# --- directories -+\n(.*?)(?=\n        # The document skeleton)",
            text,
            re.S,
        )
        self.assertIsNotNone(dirs_match, "could not locate directories section in debian/carlos-emr.postinst")
        self.assertNotIn(
            "${STATE}/catalina",
            dirs_match.group(1),
            "non-systemd fallback must not run unguarded install -d on CATALINA_BASE paths before symlink sanitization",
        )
        self.assertIn("ln -sfnT ", text)

    def test_fresh_layout_sets_ownership_modes_and_symlinks(self):
        result = self.run_catalina_block()
        self.assertEqual(result.returncode, 0, result.stderr)
        calls = self.recorded_installs()
        self.assertIn(f"-d -m 0750 -o root -g carlos {self.state}/catalina", calls)
        self.assertIn(f"-d -m 0550 -o root -g carlos {self.state}/catalina/webapps", calls)
        self.assertIn(f"-d -m 0750 -o root -g carlos {self.state}/catalina/lib", calls)
        for runtime_dir in ("work", "temp", "prefs"):
            self.assertIn(f"-d -m 0750 -o carlos -g carlos {self.state}/catalina/{runtime_dir}", calls)
        self.assertEqual(stat.S_IMODE((self.state / "catalina").lstat().st_mode), 0o750)
        self.assertEqual(stat.S_IMODE((self.state / "catalina/webapps").lstat().st_mode), 0o550)
        self.assertEqual(stat.S_IMODE((self.state / "catalina/lib").lstat().st_mode), 0o750)
        for runtime_dir in ("work", "temp", "prefs"):
            self.assertEqual(stat.S_IMODE((self.state / f"catalina/{runtime_dir}").lstat().st_mode), 0o750)
        self.assertTrue((self.state / "catalina/conf").is_symlink())
        self.assertEqual(os.readlink(self.state / "catalina/conf"), str(self.conf_dir / "tomcat"))
        self.assertTrue((self.state / "catalina/logs").is_symlink())
        self.assertEqual(os.readlink(self.state / "catalina/logs"), str(self.tomcat_logs))

    def test_upgrade_replaces_planted_real_directories_at_conf_and_logs_without_shadowing(self):
        catalina = self.state / "catalina"
        (catalina / "conf").mkdir(parents=True)
        (catalina / "conf/server.xml").write_text("<RogueServer/>", encoding="utf-8")
        (catalina / "logs").mkdir(parents=True)
        (catalina / "logs/rogue.log").write_text("tampered", encoding="utf-8")

        result = self.run_catalina_block()
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn("replacing unexpected non-symlink path", result.stderr)
        # Must be direct symlinks — never a nested `conf/tomcat` inside a real dir.
        self.assertTrue((catalina / "conf").is_symlink())
        self.assertEqual(os.readlink(catalina / "conf"), str(self.conf_dir / "tomcat"))
        self.assertFalse((self.conf_dir / "tomcat/tomcat").exists())
        self.assertTrue((catalina / "logs").is_symlink())
        self.assertEqual(os.readlink(catalina / "logs"), str(self.tomcat_logs))

    def test_upgrade_replaces_redirected_conf_symlink_without_deleting_target(self):
        catalina = self.state / "catalina"
        catalina.mkdir(parents=True)
        evil_dir = self.root / "evil-conf"
        evil_dir.mkdir()
        marker = evil_dir / "keep-me"
        marker.write_text("intact", encoding="utf-8")
        (catalina / "conf").symlink_to(evil_dir)

        result = self.run_catalina_block()
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertTrue((catalina / "conf").is_symlink())
        self.assertEqual(os.readlink(catalina / "conf"), str(self.conf_dir / "tomcat"))
        self.assertEqual(marker.read_text(encoding="utf-8"), "intact")

    def test_upgrade_replaces_symlinked_catalina_subdirs_without_following_targets(self):
        catalina = self.state / "catalina"
        catalina.mkdir(parents=True)
        sentinel = self.root / "outside-sentinel"
        sentinel.mkdir()
        sentinel.chmod(0o700)
        (sentinel / "secret").write_text("untouched", encoding="utf-8")
        for name in ("webapps", "lib", "work", "temp", "prefs"):
            (catalina / name).symlink_to(sentinel)

        result = self.run_catalina_block()
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn("replacing unexpected symlink", result.stderr)
        for name, expected_mode in (
            ("webapps", 0o550),
            ("lib", 0o750),
            ("work", 0o750),
            ("temp", 0o750),
            ("prefs", 0o750),
        ):
            entry = catalina / name
            self.assertFalse(entry.is_symlink(), f"{name} must be a real directory")
            self.assertTrue(entry.is_dir())
            self.assertEqual(stat.S_IMODE(entry.lstat().st_mode), expected_mode)
        # Sentinel directory and contents were untouched.
        self.assertEqual(stat.S_IMODE(sentinel.lstat().st_mode), 0o700)
        self.assertEqual((sentinel / "secret").read_text(encoding="utf-8"), "untouched")

    def test_refuses_symlinked_catalina_base_root(self):
        outside = self.root / "outside-catalina"
        outside.mkdir()
        (self.state / "catalina").symlink_to(outside)

        result = self.run_catalina_block()
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("must be a real directory", result.stderr)

    def test_upgrade_removes_planted_webapps_entries_and_locks_mode(self):
        webapps = self.state / "catalina/webapps"
        (webapps / "evil").mkdir(parents=True)
        (webapps / "evil/shell.jsp").write_text("<% out.print(1); %>", encoding="utf-8")
        (webapps / "rogue.war").write_text("PK", encoding="utf-8")

        result = self.run_catalina_block()
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn("appBase must stay empty", result.stderr)
        self.assertEqual(list(webapps.iterdir()), [])
        self.assertEqual(stat.S_IMODE(webapps.lstat().st_mode), 0o550)

    def test_upgrade_removes_planted_catalina_bin_directory_and_symlink(self):
        catalina = self.state / "catalina"
        (catalina / "bin").mkdir(parents=True)
        (catalina / "bin/setenv.sh").write_text("echo pwned\n", encoding="utf-8")

        result = self.run_catalina_block()
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn("removing unexpected path", result.stderr)
        self.assertFalse((catalina / "bin").exists())
        self.assertFalse((catalina / "bin").is_symlink())

        # Also verify a symlinked catalina/bin is removed without touching its target.
        writable_target = self.root / "writable-bin-target"
        writable_target.mkdir()
        marker = writable_target / "keep"
        marker.write_text("intact", encoding="utf-8")
        (catalina / "bin").symlink_to(writable_target)

        result = self.run_catalina_block()
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn("removing unexpected symlink", result.stderr)
        self.assertFalse((catalina / "bin").exists())
        self.assertFalse((catalina / "bin").is_symlink())
        self.assertEqual(marker.read_text(encoding="utf-8"), "intact")

    def test_upgrade_removes_carlos_owned_lib_entries_and_preserves_operator_jars(self):
        lib = self.state / "catalina/lib"
        lib.mkdir(parents=True)
        operator_jar = lib / "operator-jdbc.jar"
        operator_jar.write_text("legit-driver", encoding="utf-8")
        evil_jar = lib / "evil-planted.jar"
        evil_jar.write_text("rogue-jar", encoding="utf-8")
        evil_dir = lib / "evil-classes"
        evil_dir.mkdir()
        (evil_dir / "Payload.class").write_text("bad", encoding="utf-8")
        outside_target = self.root / "outside-lib-target"
        outside_target.mkdir()
        outside_marker = outside_target / "keep"
        outside_marker.write_text("intact", encoding="utf-8")
        evil_link = lib / "evil-link.jar"
        evil_link.symlink_to(outside_target)

        # Shim `id` so `id -u carlos` succeeds in unprivileged CI and shim `find`
        # to simulate `-user carlos` matching `evil-*` entries while preserving
        # real `-P`, `-mindepth`, `-prune`, and `-exec rm -rf` semantics and
        # recording execution order relative to `install`.
        real_find = "/usr/bin/find"
        order_log = self.root / "order.log"
        (self.shim_dir / "id").write_text(
            "#!/bin/sh\n"
            "if [ \"$1\" = \"-u\" ] && [ \"$2\" = \"carlos\" ]; then\n"
            "  echo 999\n"
            "  exit 0\n"
            "fi\n"
            "exec /usr/bin/id \"$@\"\n",
            encoding="utf-8",
        )
        (self.shim_dir / "id").chmod(0o755)

        install_shim = self.shim_dir / "install"
        install_shim.write_text(
            install_shim.read_text(encoding="utf-8").replace(
                f'printf "%s\\n" "$*" >> "{self.install_log}"\n',
                f'printf "%s\\n" "$*" >> "{self.install_log}"\n'
                f'printf "INSTALL %s\\n" "$*" >> "{order_log}"\n',
            ),
            encoding="utf-8",
        )
        (self.shim_dir / "find").write_text(
            "#!/bin/sh\n"
            "set -eu\n"
            f'printf "FIND %s\\n" "$*" >> "{order_log}"\n'
            "has_user_carlos=0\n"
            "prev=''\n"
            "for arg in \"$@\"; do\n"
            "  if [ \"$prev\" = \"-user\" ] && [ \"$arg\" = \"carlos\" ]; then\n"
            "    has_user_carlos=1\n"
            "  fi\n"
            "  prev=\"$arg\"\n"
            "done\n"
            "if [ \"$has_user_carlos\" = 1 ]; then\n"
            "  # Translate `-user carlos` to `-name evil-*` so real find -P exercises\n"
            "  # `-mindepth 1`, `-prune`, `-print -quit`, and `-exec rm -rf`.\n"
            f'  exec python3 -c \'import os, sys; args = sys.argv[1:]; out = []; i = 0\n'
            'while i < len(args):\n'
            '    if args[i] == "-user" and i + 1 < len(args) and args[i + 1] == "carlos":\n'
            '        out.extend(["-name", "evil-*"]); i += 2\n'
            '    else:\n'
            '        out.append(args[i]); i += 1\n'
            f'os.execv("{real_find}", ["{real_find}"] + out)\' "$@"\n'
            "fi\n"
            f'exec "{real_find}" "$@"\n',
            encoding="utf-8",
        )
        (self.shim_dir / "find").chmod(0o755)

        result = self.run_catalina_block()
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn("removing service-owned entries", result.stderr)
        self.assertTrue(operator_jar.exists())
        self.assertEqual(operator_jar.read_text(encoding="utf-8"), "legit-driver")
        self.assertFalse(evil_jar.exists())
        self.assertFalse(evil_dir.exists())
        self.assertFalse(evil_link.exists())
        self.assertFalse(evil_link.is_symlink())
        self.assertEqual(outside_marker.read_text(encoding="utf-8"), "intact")

        # Verify ownership lockdown (`install -d -m 0750 -o root -g carlos .../lib`)
        # runs BEFORE `find -P .../lib -mindepth 1 -user carlos`.
        events = order_log.read_text(encoding="utf-8").splitlines()
        install_idx = next(
            i for i, line in enumerate(events)
            if line == f"INSTALL -d -m 0750 -o root -g carlos {lib}"
        )
        find_idx = next(
            i for i, line in enumerate(events)
            if line.startswith(f"FIND -P {lib} -xdev -mindepth 1 -user carlos")
        )
        self.assertLess(install_idx, find_idx)

    def _install_rm_recorder(self, log_path):
        real_rm = shutil.which("rm") or "/usr/bin/rm"
        rm_shim = self.shim_dir / "rm"
        rm_shim.write_text(
            "#!/bin/sh\n"
            "set -eu\n"
            f'printf "%s\\n" "$*" >> "{log_path}"\n'
            f'exec "{real_rm}" "$@"\n',
            encoding="utf-8",
        )
        rm_shim.chmod(0o755)

    def test_upgrade_refuses_direct_mountpoint_at_conf_or_logs_without_deleting(self):
        for link_name, filename, content in (
            ("logs", "audit.log", "audit-history"),
            ("conf", "server.xml", "<OperatorServer/>"),
        ):
            with self.subTest(link_name=link_name):
                catalina = self.state / "catalina"
                mounted_dir = catalina / link_name
                if mounted_dir.is_symlink():
                    mounted_dir.unlink()
                elif mounted_dir.exists():
                    shutil.rmtree(mounted_dir)
                mounted_dir.mkdir(parents=True, exist_ok=True)
                preserved = mounted_dir / filename
                preserved.write_text(content, encoding="utf-8")

                mountpoint_log = self.root / f"mountpoint-{link_name}.log"
                rm_log = self.root / f"rm-{link_name}.log"
                self._install_rm_recorder(rm_log)
                mp_shim = self.shim_dir / "mountpoint"
                mp_shim.write_text(
                    "#!/bin/sh\n"
                    f'printf "%s\\n" "$*" >> "{mountpoint_log}"\n'
                    "last=''\n"
                    'for arg in "$@"; do last="$arg"; done\n'
                    f'[ "$last" = "{mounted_dir}" ] && exit 0\n'
                    "exit 1\n",
                    encoding="utf-8",
                )
                mp_shim.chmod(0o755)

                result = self.run_catalina_block()
                self.assertNotEqual(result.returncode, 0)
                self.assertIn("has a mounted filesystem", result.stderr)
                self.assertIn("refusing to delete", result.stderr)
                self.assertIn(f"-q --nofollow -- {mounted_dir}", mountpoint_log.read_text(encoding="utf-8"))
                self.assertFalse(mounted_dir.is_symlink())
                self.assertEqual(preserved.read_text(encoding="utf-8"), content)
                rm_calls = rm_log.read_text(encoding="utf-8").splitlines() if rm_log.exists() else []
                self.assertFalse(any(str(mounted_dir) in call for call in rm_calls))

                # Clean up real dir for the next subTest iteration.
                shutil.rmtree(mounted_dir)

    def test_upgrade_preserves_all_cleanup_trees_when_bin_webapps_or_lib_contains_a_mount(self):
        for name in ("bin", "webapps", "lib"):
            for relative in ("", "child/volume"):
                with self.subTest(tree=name, mount=relative or "direct"):
                    self.state = self.root / f"state-{name}-{'nested' if relative else 'direct'}"
                    base = self.state / "catalina"
                    for tree in ("bin", "webapps", "lib"):
                        directory = base / tree
                        directory.mkdir(parents=True, mode=0o700)
                        (directory / "local").write_text(tree)
                    mounted = base / name / relative
                    mounted.mkdir(parents=True, exist_ok=True)
                    (mounted / "on-volume").write_text("site data")
                    mountinfo = self.state / "mountinfo"
                    mountinfo.write_text(
                        "1 0 8:1 / / rw - ext4 /dev/sda rw\n"
                        f"2 1 8:1 /bind {mounted} rw - ext4 /dev/sda rw\n")
                    removals = self.state / "removals"
                    self._install_rm_recorder(removals)
                    result = self.run_catalina_block(mountinfo_path=mountinfo)
                    self.assertNotEqual(result.returncode, 0)
                    self.assertIn(f"mounted filesystem at {mounted}", result.stderr)
                    self.assertFalse(removals.exists())
                    self.assertEqual((mounted / "on-volume").read_text(), "site data")
                    for tree in ("bin", "webapps", "lib"):
                        self.assertEqual((base / tree / "local").read_text(), tree)
                        self.assertEqual((base / tree).stat().st_mode & 0o777, 0o700)

    def test_upgrade_refuses_mountpoint_at_or_beneath_logs_detected_via_mountinfo(self):
        # Force mountpoint(1) to return 1 so detection is exercised solely via
        # /proc/self/mountinfo (as happens for nested mounts beneath logs).
        mp_shim = self.shim_dir / "mountpoint"
        mp_shim.write_text("#!/bin/sh\nexit 1\n", encoding="utf-8")
        mp_shim.chmod(0o755)

        cases = (
            ("direct", "", "", ""),
            ("nested", "archive", "archive", "shared:1 master:2"),
            ("nested-space", "legacy audit", "legacy\\040audit", "shared:1"),
            ("nested-backslash-octal", "dir\\040name", "dir\\134040name", "shared:1 master:2"),
        )
        for label, rel_subdir, escaped_subdir, optional_fields in cases:
            with self.subTest(case=label):
                catalina = self.state / "catalina"
                logs_dir = catalina / "logs"
                if logs_dir.is_symlink():
                    logs_dir.unlink()
                elif logs_dir.exists():
                    shutil.rmtree(logs_dir)
                logs_dir.mkdir(parents=True)
                sibling = logs_dir / "local.log"
                sibling.write_text("untouched-sibling", encoding="utf-8")
                mount_dir = logs_dir / rel_subdir if rel_subdir else logs_dir
                mount_dir.mkdir(parents=True, exist_ok=True)
                audit_file = mount_dir / "audit-2025.log"
                audit_file.write_text("preserved-audit-history", encoding="utf-8")

                real_logs = os.path.realpath(logs_dir)
                mountinfo_target = f"{real_logs}/{escaped_subdir}" if escaped_subdir else real_logs
                opt_segment = f" {optional_fields}" if optional_fields else ""
                mountinfo = self.root / f"mountinfo-{label}"
                mountinfo.write_text(
                    "1 0 8:1 / / rw,relatime shared:1 - ext4 /dev/sda1 rw\n"
                    f"42 1 8:2 / {mountinfo_target} rw,relatime{opt_segment} - ext4 /dev/sdb1 rw\n",
                    encoding="utf-8",
                )
                rm_log = self.root / f"rm-mountinfo-{label}.log"
                self._install_rm_recorder(rm_log)

                result = self.run_catalina_block(mountinfo_path=mountinfo)
                self.assertNotEqual(result.returncode, 0)
                self.assertIn("has a mounted filesystem", result.stderr)
                self.assertIn(os.path.realpath(mount_dir), result.stderr)
                self.assertFalse(logs_dir.is_symlink())
                self.assertEqual(sibling.read_text(encoding="utf-8"), "untouched-sibling")
                self.assertEqual(audit_file.read_text(encoding="utf-8"), "preserved-audit-history")
                rm_calls = rm_log.read_text(encoding="utf-8").splitlines() if rm_log.exists() else []
                self.assertFalse(any(str(logs_dir) in call for call in rm_calls))

    def test_upgrade_refuses_mount_at_logs_via_mountinfo_even_when_target_not_statable_and_through_symlinked_state(self):
        # 1. Stale NFS (ESTALE) / disconnected FUSE (ENOTCONN) simulation: target
        #    cannot satisfy `[ -e ]`, yet /proc/self/mountinfo lists a mount at
        #    catalina/logs. Detection must trigger before stat(2) / mountpoint(1).
        catalina = self.state / "catalina"
        catalina.mkdir(parents=True, exist_ok=True)
        logs_path = catalina / "logs"
        real_logs = os.path.join(os.path.realpath(catalina), "logs")
        mountinfo = self.root / "mountinfo-stale"
        mountinfo.write_text(
            "1 0 8:1 / / rw,relatime - ext4 /dev/sda1 rw\n"
            f"55 1 0:60 / {real_logs} rw,relatime shared:1 - nfs4 10.0.0.1:/logs rw\n",
            encoding="utf-8",
        )
        mountpoint_log = self.root / "mountpoint-stale.log"
        mp_shim = self.shim_dir / "mountpoint"
        mp_shim.write_text(
            "#!/bin/sh\n"
            f'printf "%s\\n" "$*" >> "{mountpoint_log}"\n'
            "exit 1\n",
            encoding="utf-8",
        )
        mp_shim.chmod(0o755)

        result = self.run_catalina_block(mountinfo_path=mountinfo)
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("has a mounted filesystem", result.stderr)
        self.assertIn(real_logs, result.stderr)
        self.assertFalse(logs_path.is_symlink())
        self.assertFalse(mountpoint_log.exists())

        # 2. Symlinked ${STATE} ancestor: mountinfo records the canonical realpath.
        real_state = self.root / "real-state-target"
        (real_state / "catalina/logs").mkdir(parents=True)
        preserved = real_state / "catalina/logs/audit.log"
        preserved.write_text("symlinked-state-audit", encoding="utf-8")
        symlink_state = self.root / "symlink-state"
        symlink_state.symlink_to(real_state)
        old_state = self.state
        self.state = symlink_state
        try:
            real_symlink_logs = os.path.realpath(real_state / "catalina/logs")
            mountinfo_sym = self.root / "mountinfo-symlink-state"
            mountinfo_sym.write_text(
                "1 0 8:1 / / rw,relatime - ext4 /dev/sda1 rw\n"
                f"56 1 8:3 / {real_symlink_logs} rw,relatime - ext4 /dev/sdc1 rw\n",
                encoding="utf-8",
            )
            result_sym = self.run_catalina_block(mountinfo_path=mountinfo_sym)
            self.assertNotEqual(result_sym.returncode, 0)
            self.assertIn("has a mounted filesystem", result_sym.stderr)
            self.assertIn(real_symlink_logs, result_sym.stderr)
            self.assertEqual(preserved.read_text(encoding="utf-8"), "symlinked-state-audit")
        finally:
            self.state = old_state

    def test_upgrade_ignores_sibling_prefix_mount_and_replaces_non_mounted_regular_files(self):
        # 1. A mount at `${real_logs}-archive` shares the string prefix without a
        #    `/` boundary and must NOT block replacing a non-mounted `logs` dir.
        catalina = self.state / "catalina"
        (catalina / "logs").mkdir(parents=True)
        (catalina / "logs/rogue.log").write_text("rogue", encoding="utf-8")
        # 2. Planted non-mounted regular file at `conf` (also guards against
        #    overlayfs reporting a distinct per-layer st_dev for regular files).
        (catalina / "conf").write_text("rogue-regular-file", encoding="utf-8")

        real_logs = os.path.realpath(catalina / "logs")
        mountinfo = self.root / "mountinfo-sibling-prefix"
        mountinfo.write_text(
            "1 0 8:1 / / rw,relatime shared:1 - ext4 /dev/sda1 rw\n"
            f"42 1 8:2 / {real_logs}-archive rw,relatime shared:2 - ext4 /dev/sdb1 rw\n",
            encoding="utf-8",
        )
        rm_log = self.root / "rm-sibling-regular.log"
        self._install_rm_recorder(rm_log)

        result = self.run_catalina_block(mountinfo_path=mountinfo)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertTrue((catalina / "conf").is_symlink())
        self.assertEqual(os.readlink(catalina / "conf"), str(self.conf_dir / "tomcat"))
        self.assertTrue((catalina / "logs").is_symlink())
        self.assertEqual(os.readlink(catalina / "logs"), str(self.tomcat_logs))
        rm_calls = rm_log.read_text(encoding="utf-8").splitlines()
        self.assertIn(f"-rf --one-file-system -- {catalina}/conf", rm_calls)
        self.assertIn(f"-rf --one-file-system -- {catalina}/logs", rm_calls)

        # Also test a planted non-mounted regular file at `logs` against the real
        # host/container mountinfo (including overlayfs in Docker CI).
        (catalina / "logs").unlink()
        (catalina / "logs").write_text("rogue-log-file", encoding="utf-8")
        result_file_logs = self.run_catalina_block()
        self.assertEqual(result_file_logs.returncode, 0, result_file_logs.stderr)
        self.assertTrue((catalina / "logs").is_symlink())
        self.assertEqual(os.readlink(catalina / "logs"), str(self.tomcat_logs))

    def test_upgrade_fails_closed_when_mountinfo_unreadable_empty_or_malformed(self):
        mp_shim = self.shim_dir / "mountpoint"
        mp_shim.write_text("#!/bin/sh\nexit 1\n", encoding="utf-8")
        mp_shim.chmod(0o755)

        empty_mountinfo = self.root / "empty-mountinfo"
        empty_mountinfo.write_text("", encoding="utf-8")
        missing_mountinfo = self.root / "no-such-mountinfo"
        short_mountinfo = self.root / "short-mountinfo"
        short_mountinfo.write_text("1 0 8:1 / /\n", encoding="utf-8")
        no_sep_mountinfo = self.root / "no-sep-mountinfo"
        no_sep_mountinfo.write_text("1 0 8:1 / / rw shared:1 ext4 /dev/sda1 rw\n", encoding="utf-8")
        truncated_after_sep = self.root / "truncated-after-sep-mountinfo"
        truncated_after_sep.write_text(
            "1 0 8:1 / / rw,relatime shared:1 - ext4\n",
            encoding="utf-8",
        )

        # Fresh install (absent conf and logs) must still succeed when /proc is
        # not mounted (e.g. minimal image build chroot) since nothing is removed.
        fresh_result = self.run_catalina_block(mountinfo_path=missing_mountinfo)
        self.assertEqual(fresh_result.returncode, 0, fresh_result.stderr)
        self.assertTrue((self.state / "catalina/conf").is_symlink())
        self.assertTrue((self.state / "catalina/logs").is_symlink())

        cases = (
            ("missing", missing_mountinfo),
            ("empty", empty_mountinfo),
            ("short", short_mountinfo),
            ("no-separator", no_sep_mountinfo),
            ("truncated-after-separator", truncated_after_sep),
        )
        for label, mountinfo_path in cases:
            with self.subTest(case=label):
                catalina = self.state / "catalina"
                logs_dir = catalina / "logs"
                if logs_dir.is_symlink():
                    logs_dir.unlink()
                elif logs_dir.exists():
                    shutil.rmtree(logs_dir)
                logs_dir.mkdir(parents=True)
                audit_file = logs_dir / "audit.log"
                audit_file.write_text("must-survive", encoding="utf-8")
                rm_log = self.root / f"rm-failclosed-{label}.log"
                self._install_rm_recorder(rm_log)

                result = self.run_catalina_block(mountinfo_path=mountinfo_path)
                self.assertNotEqual(result.returncode, 0)
                self.assertIn("could not verify mountpoints", result.stderr)
                self.assertFalse(logs_dir.is_symlink())
                self.assertEqual(audit_file.read_text(encoding="utf-8"), "must-survive")
                rm_calls = rm_log.read_text(encoding="utf-8").splitlines() if rm_log.exists() else []
                self.assertFalse(any(str(logs_dir) in call for call in rm_calls))

    def test_upgrade_fails_closed_when_nested_directory_walk_hits_permission_error(self):
        catalina = self.state / "catalina"
        logs_dir = catalina / "logs"
        unreadable = logs_dir / "unreadable"
        unreadable.mkdir(parents=True)
        sibling = logs_dir / "keep.log"
        sibling.write_text("must-not-be-removed", encoding="utf-8")

        def restore_permissions():
            if unreadable.exists():
                unreadable.chmod(0o700)

        self.addCleanup(restore_permissions)
        unreadable.chmod(0o000)

        rm_log = self.root / "rm-walk-error.log"
        self._install_rm_recorder(rm_log)

        run_user = None
        if os.geteuid() == 0:
            # Drop to `nobody` when running as root in a container so chmod 000
            # actually triggers PermissionError in Layer 4 os.scandir.
            nobody = pwd.getpwnam("nobody")
            run_user = "nobody"
            self.install_log.touch()
            rm_log.touch()
            for subdir in ("webapps", "lib", "work", "temp", "prefs"):
                (catalina / subdir).mkdir(exist_ok=True)
            for path in (
                self.root,
                self.shim_dir,
                self.root / "var",
                self.root / "var/lib",
                self.state,
                catalina,
                logs_dir,
                self.install_log,
                rm_log,
                *(catalina / s for s in ("webapps", "lib", "work", "temp", "prefs")),
            ):
                os.chown(path, nobody.pw_uid, nobody.pw_gid)
            self.root.chmod(0o755)

        result = self.run_catalina_block(user=run_user)
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("walk error under", result.stderr)
        self.assertIn("could not verify mountpoints", result.stderr)
        self.assertFalse(logs_dir.is_symlink())
        self.assertEqual(sibling.read_text(encoding="utf-8"), "must-not-be-removed")
        rm_calls = rm_log.read_text(encoding="utf-8").splitlines() if rm_log.exists() else []
        self.assertFalse(any(str(logs_dir) in call for call in rm_calls))

    def test_upgrade_replaces_non_mounted_conf_and_logs_with_one_file_system_and_ignores_symlink_to_mount(self):
        catalina = self.state / "catalina"
        (catalina / "conf").mkdir(parents=True)
        (catalina / "conf/server.xml").write_text("<RogueServer/>", encoding="utf-8")
        (catalina / "logs/sub").mkdir(parents=True)
        (catalina / "logs/rogue.log").write_text("tampered", encoding="utf-8")
        # A symlink inside a planted logs directory pointing to `/` (a mountpoint)
        # or to an external directory must neither block cleanup nor touch targets.
        (catalina / "logs/root-link").symlink_to("/")
        outside = self.root / "outside-keep"
        outside.mkdir()
        outside_marker = outside / "keep"
        outside_marker.write_text("intact", encoding="utf-8")
        (catalina / "logs/outside-link").symlink_to(outside)

        rm_log = self.root / "rm-non-mounted.log"
        self._install_rm_recorder(rm_log)

        result = self.run_catalina_block()
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertTrue((catalina / "conf").is_symlink())
        self.assertEqual(os.readlink(catalina / "conf"), str(self.conf_dir / "tomcat"))
        self.assertTrue((catalina / "logs").is_symlink())
        self.assertEqual(os.readlink(catalina / "logs"), str(self.tomcat_logs))
        self.assertEqual(outside_marker.read_text(encoding="utf-8"), "intact")

        rm_calls = rm_log.read_text(encoding="utf-8").splitlines()
        self.assertIn(f"-rf --one-file-system -- {catalina}/conf", rm_calls)
        self.assertIn(f"-rf --one-file-system -- {catalina}/logs", rm_calls)


class TestTomcatLauncherBoundaries(unittest.TestCase):
    def setUp(self):
        self._tmp = tempfile.TemporaryDirectory(prefix="carlos-launcher-guard-")
        self.addCleanup(self._tmp.cleanup)
        self.root = Path(self._tmp.name)

        # Minimal loopback listener so wait_for_db succeeds immediately when reached.
        self.sock = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
        self.sock.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        self.sock.bind(("127.0.0.1", 0))
        self.sock.listen(5)
        self.port = self.sock.getsockname()[1]
        self._stop = threading.Event()

        def accept_loop():
            self.sock.settimeout(0.2)
            while not self._stop.is_set():
                try:
                    conn, _ = self.sock.accept()
                    conn.close()
                except TimeoutError:
                    continue
                except OSError:
                    break

        self._thread = threading.Thread(target=accept_loop, daemon=True)
        self._thread.start()
        self.addCleanup(self._close_socket)

        source = LAUNCHER.read_text(encoding="utf-8")
        relocated = re.sub(
            r"/(?:etc/carlos-emr|var/lib/carlos-emr|usr/share/tomcat11|usr/share/carlos-emr|run/carlos-emr)\b",
            lambda m: str(self.root) + m.group(0),
            source,
        )
        self.launcher = self.root / "carlos-emr-tomcat"
        self.launcher.write_text(relocated, encoding="utf-8")
        self.launcher.chmod(0o755)

        for rel in (
            "etc/carlos-emr/tomcat",
            "var/lib/carlos-emr/catalina",
            "usr/share/tomcat11/bin",
            "usr/share/tomcat11/lib",
            "jdk/bin",
        ):
            (self.root / rel).mkdir(parents=True, exist_ok=True)
        (self.root / "etc/carlos-emr/carlos.properties").write_text("", encoding="utf-8")
        (self.root / "etc/carlos-emr/carlos-emr.env").write_text('CARLOS_JAVA_OPTS=""\n', encoding="utf-8")
        (self.root / "etc/carlos-emr/tomcat/server.xml").write_text("<Server/>", encoding="utf-8")
        (self.root / "var/lib/carlos-emr/catalina/conf").symlink_to(self.root / "etc/carlos-emr/tomcat")
        (self.root / "jdk/release").write_text('JAVA_VERSION="25"\nMODULES="java.base jdk.compiler java.sql"\n', encoding="utf-8")
        (self.root / "jdk/bin/java").symlink_to("/bin/true")

        self.started_marker = self.root / "catalina-started"
        catalina_sh = self.root / "usr/share/tomcat11/bin/catalina.sh"
        catalina_sh.write_text(
            f'#!/bin/sh\nset -eu\nprintf "STARTED %s\\n" "$1" > "{self.started_marker}"\n',
            encoding="utf-8",
        )
        catalina_sh.chmod(0o755)

    def _close_socket(self):
        self._stop.set()
        self.sock.close()
        self._thread.join(timeout=2)

    def run_launcher(self):
        return subprocess.run(
            ["bash", str(self.launcher), "run"],
            env={
                "PATH": os.environ.get("PATH", "/usr/bin:/bin"),
                "JAVA_HOME": str(self.root / "jdk"),
                "CARLOS_TZ": "UTC",
                "CARLOS_DB_PORT": str(self.port),
            },
            capture_output=True,
            text=True,
            timeout=15,
        )

    def test_rejects_reduced_java_runtime(self):
        (self.root / "jdk/release").write_text('JAVA_VERSION="25.0.5"\nMODULES="java.base java.compiler"\n', encoding="utf-8")
        # Keep a full host JDK from being selected as a fallback.
        self.launcher.write_text(self.launcher.read_text().replace("/usr/lib/jvm/", str(self.root / "jvm") + "/"))
        result = self.run_launcher()
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("jdk.compiler", result.stderr)
        self.assertFalse(self.started_marker.exists())

    def test_accepts_java_25_prerelease_and_build_suffixes_and_rejects_250(self):
        self.launcher.write_text(self.launcher.read_text().replace("/usr/lib/jvm/", str(self.root / "jvm") + "/"))
        for version in ('25-ea', '25+36'):
            if self.started_marker.exists():
                self.started_marker.unlink()
            (self.root / "jdk/release").write_text(
                f'JAVA_VERSION="{version}"\nMODULES="java.base jdk.compiler"\n', encoding="utf-8"
            )
            result = self.run_launcher()
            self.assertEqual(result.returncode, 0, f"{version}: {result.stderr}")
            self.assertTrue(self.started_marker.exists(), version)

        self.started_marker.unlink()
        (self.root / "jdk/release").write_text(
            'JAVA_VERSION="250.0.1"\nMODULES="java.base jdk.compiler"\n', encoding="utf-8"
        )
        result = self.run_launcher()
        self.assertNotEqual(result.returncode, 0)
        self.assertFalse(self.started_marker.exists())

    def test_starts_when_conf_symlink_resolves_to_etc_and_no_setenv_exists(self):
        result = self.run_launcher()
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertTrue(self.started_marker.exists())

    def test_fails_closed_when_conf_is_a_real_directory(self):
        conf = self.root / "var/lib/carlos-emr/catalina/conf"
        conf.unlink()
        conf.mkdir()
        (conf / "server.xml").write_text("<RogueServer/>", encoding="utf-8")

        result = self.run_launcher()
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("must be a symlink resolving to", result.stderr)
        self.assertFalse(self.started_marker.exists())

    def test_fails_closed_when_conf_symlink_points_elsewhere(self):
        rogue = self.root / "rogue-conf"
        rogue.mkdir()
        (rogue / "server.xml").write_text("<RogueServer/>", encoding="utf-8")
        conf = self.root / "var/lib/carlos-emr/catalina/conf"
        conf.unlink()
        conf.symlink_to(rogue)

        result = self.run_launcher()
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("must be a symlink resolving to", result.stderr)
        self.assertFalse(self.started_marker.exists())

    def test_fails_closed_when_conf_symlink_is_dangling(self):
        conf = self.root / "var/lib/carlos-emr/catalina/conf"
        conf.unlink()
        conf.symlink_to(self.root / "does-not-exist")

        result = self.run_launcher()
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("must be a symlink resolving to", result.stderr)
        self.assertFalse(self.started_marker.exists())

    def test_fails_closed_when_catalina_base_setenv_sh_exists(self):
        bin_dir = self.root / "var/lib/carlos-emr/catalina/bin"
        bin_dir.mkdir()
        pwned = self.root / "setenv-ran"
        setenv = bin_dir / "setenv.sh"
        setenv.write_text(f'touch "{pwned}"\nCATALINA_OPTS=""\n', encoding="utf-8")

        result = self.run_launcher()
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("bin/setenv.sh", result.stderr)
        self.assertFalse(pwned.exists())
        self.assertFalse(self.started_marker.exists())

    def test_fails_closed_when_catalina_base_setenv_sh_is_a_dangling_symlink(self):
        bin_dir = self.root / "var/lib/carlos-emr/catalina/bin"
        bin_dir.mkdir()
        (bin_dir / "setenv.sh").symlink_to(self.root / "missing-hook.sh")

        result = self.run_launcher()
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("bin/setenv.sh", result.stderr)
        self.assertFalse(self.started_marker.exists())

    def test_fails_closed_when_catalina_base_bin_directory_or_symlink_exists(self):
        bin_path = self.root / "var/lib/carlos-emr/catalina/bin"
        bin_path.mkdir()

        result = self.run_launcher()
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("/catalina/bin exists", result.stderr)
        self.assertFalse(self.started_marker.exists())

        bin_path.rmdir()
        writable_target = self.root / "writable-bin"
        writable_target.mkdir()
        bin_path.symlink_to(writable_target)

        result = self.run_launcher()
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("/catalina/bin exists", result.stderr)
        self.assertFalse(self.started_marker.exists())

    def test_fails_closed_when_catalina_base_is_a_symlink(self):
        catalina = self.root / "var/lib/carlos-emr/catalina"
        real_catalina = self.root / "real-catalina"
        catalina.rename(real_catalina)
        catalina.symlink_to(real_catalina)

        result = self.run_launcher()
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("must be a real directory, not a symlink", result.stderr)
        self.assertFalse(self.started_marker.exists())

    def test_fails_closed_when_webapps_is_symlink_or_non_empty(self):
        webapps = self.root / "var/lib/carlos-emr/catalina/webapps"
        outside = self.root / "outside-webapps"
        outside.mkdir()
        webapps.symlink_to(outside)

        result = self.run_launcher()
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("webapps must be a real directory, not a symlink", result.stderr)
        self.assertFalse(self.started_marker.exists())

        webapps.unlink()
        webapps.mkdir()
        (webapps / "evil.war").write_text("PK", encoding="utf-8")

        result = self.run_launcher()
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("appBase must stay empty", result.stderr)
        self.assertFalse(self.started_marker.exists())

    def test_fails_closed_when_lib_is_a_symlink(self):
        lib = self.root / "var/lib/carlos-emr/catalina/lib"
        outside = self.root / "outside-lib"
        outside.mkdir()
        lib.symlink_to(outside)

        result = self.run_launcher()
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("lib must be a real directory, not a symlink", result.stderr)
        self.assertFalse(self.started_marker.exists())


if __name__ == "__main__":
    unittest.main()
