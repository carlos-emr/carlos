# SPDX-License-Identifier: AGPL-3.0-only
# Copyright (C) 2026 CARLOS Contributors
"""The report-lease check's view of carlos-emr.service, without root or systemd.

`carlos-emr-report-lease-check` (run by the postinst) only trusts the service's settings when the
manager reports exactly the packaged startup hooks. These tests feed its
`service_environment_is_known` the `systemctl show` lines for the SHIPPED unit and for altered units,
so a new packaged hook that the check does not know about (the recovery guard, #6171) or a check
that stops refusing a site-added hook fails here, not only in the installed smoke test. Run (from
debian/assets):
    python3 -m unittest discover -v -s tests -t .
"""

import re
import runpy
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
CHECK = ROOT / "debian" / "assets" / "bin" / "carlos-emr-report-lease-check"
UNIT = ROOT / "debian" / "carlos-emr.carlos-emr.service"
PREFIX = "/usr/lib/carlos-emr/"

# systemctl show names each Exec*= setting's Ex property, one line per command.
EXEC_PROPERTIES = {"ExecCondition": "ExecConditionEx", "ExecStartPre": "ExecStartPreEx", "ExecStart": "ExecStartEx"}


def command_line(prop, command, flags):
    path = command.split(" ", 1)[0]
    return (f"{prop}={{ path={path} ; argv[]={command} ; flags={flags} ; start_time=[n/a] ; "
            "stop_time=[n/a] ; pid=0 ; code=(null) ; status=0/0 }")


def shipped_exec_lines():
    """The unit's own Exec lines, as systemctl would show them (a leading + is the privileged flag)."""
    lines = []
    for match in re.finditer(r"^(ExecCondition|ExecStartPre|ExecStart)=(\+?)(\S.*)$", UNIT.read_text(), re.M):
        setting, plus, command = match.groups()
        lines.append(command_line(EXEC_PROPERTIES[setting], command.strip(), "privileged" if plus else ""))
    return lines


class ServiceEnvironmentCheckTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.module = runpy.run_path(str(CHECK))
        cls.check = staticmethod(cls.module["service_environment_is_known"])
        cls.base = ["LoadState=loaded", "NeedDaemonReload=no", "User=carlos", "Group=carlos",
                    "EnvironmentFiles=/etc/carlos-emr/carlos-emr.env (ignore_errors=yes)",
                    "SupplementaryGroups=", "PassEnvironment=", "UnsetEnvironment=",
                    "Environment=LANG=C.UTF-8 LC_ALL=C.UTF-8"]
        cls.base += [f"{name}=" for name in cls.module["UNIT_FILE_OVERRIDES"]]

    def known(self, exec_lines, extra=()):
        shown = "\n".join([*self.base, *extra, *exec_lines]) + "\n"
        globals_ = self.check.__globals__
        original = globals_["systemctl"]
        globals_["systemctl"] = lambda *args: shown if args[0] == "show" else ""
        try:
            return self.check()
        finally:
            globals_["systemctl"] = original

    def test_accepts_the_shipped_unit(self):
        lines = shipped_exec_lines()
        self.assertEqual(4, len(lines), "the unit's startup hooks changed: update SERVICE_COMMANDS and this test")
        self.assertTrue(self.known(lines))

    def test_knows_every_packaged_hook_in_the_unit_order(self):
        packaged = [(prop, PREFIX + program + arguments, flags)
                    for prop, program, arguments, flags in self.module["SERVICE_COMMANDS"]]
        shown = [(m[1], m[2], m[3]) for m in
                 (re.match(r"(\w+)=\{ path=\S+ ; argv\[\]=(.+?) ; flags=(.*?) ;", line) for line in shipped_exec_lines())]
        self.assertEqual(packaged, shown)

    def test_refuses_altered_startup_hooks(self):
        o19, recovery, preflight, tomcat = shipped_exec_lines()
        cases = {
            "the recovery guard dropped": [o19, preflight, tomcat],
            "the guards reordered": [recovery, o19, preflight, tomcat],
            "an extra condition": [o19, recovery, command_line("ExecConditionEx", "/bin/true", ""), preflight, tomcat],
            "the recovery guard unprivileged": [o19, recovery.replace("flags=privileged", "flags="), preflight, tomcat],
            "the recovery guard twice": [o19, recovery, recovery, preflight, tomcat],
            "the recovery guard with an argument": [
                o19, command_line("ExecConditionEx", PREFIX + "carlos-emr-config-recovery-guard --skip", "privileged"),
                preflight, tomcat],
            "a diverted recovery guard": [o19, recovery.replace("recovery-guard", "recovery-guard.real"), preflight, tomcat],
            "a second pre-start command": [
                o19, recovery, preflight, command_line("ExecStartPreEx", "/usr/local/bin/stage-settings", "privileged"),
                tomcat],
        }
        for label, lines in cases.items():
            with self.subTest(label):
                self.assertFalse(self.known(lines))

    def test_still_refuses_a_repeated_setting_that_is_not_a_command(self):
        self.assertFalse(self.known(shipped_exec_lines(), extra=["User=carlos"]))


if __name__ == "__main__":
    unittest.main()
