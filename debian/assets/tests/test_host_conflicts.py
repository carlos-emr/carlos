# SPDX-License-Identifier: AGPL-3.0-or-later
# Copyright (C) 2026 CARLOS Contributors
# Modifications by CARLOS Contributors, 2026.
"""carlos-emr-host-conflicts: name, and where safe stop, what blocks the
front door (TCP 80/443) or MariaDB on a fresh install.

A 2026.08.0-beta2 fresh install on an Ubuntu 26.04 VM met another program
already on 0.0.0.0:80: the distribution's nginx could not start, the postinst
said only "nginx reload failed", and the tester could not tell what held the
port (#5439). These tests run the SHIPPED script over stubbed ss, ps, systemctl,
dpkg-query, kill, journalctl and mariadb, so every decision it makes (stop,
leave alone, explain) is pinned without touching the host. Run (from the
repository root):
    python3 -m unittest discover -s debian/assets/tests
"""

import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
SCRIPT = ROOT / "debian" / "assets" / "bin" / "carlos-emr-host-conflicts"
RULES = ROOT / "debian" / "rules"
POSTINST = ROOT / "debian" / "carlos-emr.postinst"
TEMPLATES = ROOT / "debian" / "carlos-emr.templates"

# One stub program for every command the script asks about the host. It reads
# the scenario from state.json, logs each call, and applies the effect of a
# stop (the listeners of a stopped unit or a killed process go away).
STUB = r'''
import json, os, sys
state_path = os.environ["HOST_STUB_STATE"]
with open(state_path) as fh:
    st = json.load(fh)
cmd = sys.argv[1]
args = sys.argv[2:]
with open(os.environ["HOST_STUB_LOG"], "a") as fh:
    fh.write(" ".join([cmd] + args) + "\n")

def save():
    with open(state_path, "w") as fh:
        json.dump(st, fh)

def proc(pid):
    return st.get("procs", {}).get(str(pid), {})

def stop(units):
    dead = {p for p, info in st.get("procs", {}).items() if info.get("unit") in units}
    for l in st["listeners"]:
        l["owners"] = [o for o in l.get("owners", []) if str(o["pid"]) not in dead
                       and not (o["pid"] == 1 and l.get("socket") in units)]
    st["listeners"] = [l for l in st["listeners"] if l["owners"]]
    save()

if cmd == "ss":
    if st.get("ss_fails"):
        sys.exit(1)
    port = args[-1].rsplit(":", 1)[1]
    for l in st["listeners"]:
        if l["addr"].rsplit(":", 1)[1] != port:
            continue
        users = ""
        if l.get("owners"):
            users = " users:(" + ",".join(
                '("%s",pid=%d,fd=6)' % (o["name"], o["pid"]) for o in l["owners"]) + ")"
        print("LISTEN 0      511    %s  0.0.0.0:*%s" % (l["addr"], users))
elif cmd == "ps":
    field = args[args.index("-o") + 1].rstrip("=")
    print(proc(args[args.index("-p") + 1]).get(field, "-" if field == "unit" else ""))
elif cmd == "snap":
    if args[:2] == ["stop", "--disable"]:
        stop(["snap.%s.service" % args[2]])
elif cmd == "systemctl":
    unit = args[-1]
    info = st.get("units", {}).get(unit, {})
    if args[0] == "stop":
        if info.get("stop_fails"):
            sys.exit(1)
        if not info.get("stop_leaves_active"):
            stop([unit])
        if info.get("stop_completes_with_error"):
            sys.exit(1)
    elif args[0] == "disable":
        sys.exit(1 if info.get("disable_fails") else 0)
    elif args[0] == "cat":
        print(info.get("unit_file", "[Install]\nWantedBy=multi-user.target"))
    elif args[0] == "is-enabled":
        print(info.get("enabled_after", "disabled"))
    elif args[0] == "mask":
        if info.get("mask_fails"):
            sys.exit(1)
    elif args[0] == "show":
        for prop in (arg.split("=", 1)[1] for arg in args if arg.startswith("--property=")):
            if prop in info.get("failed_properties", []):
                sys.exit(1)
            if prop == "ActiveState":
                active = any(any((o["pid"] == 1 and l.get("socket") == unit)
                                 or proc(o["pid"]).get("unit") == unit for o in l["owners"])
                             for l in st["listeners"])
                print("active" if active else "inactive")
                if info.get("restart_listener") and not active:
                    reads = info.get("inactive_state_reads", 0) + 1
                    info["inactive_state_reads"] = reads
                    if reads == 2:
                        # Restart immediately after the final batch sanity check.
                        st["listeners"].append(info["restart_listener"])
                    save()
            elif prop == "TriggeredBy":
                print(" ".join(socket for socket, details in st.get("units", {}).items()
                               if unit in details.get("Triggers", "").split()))
            else:
                print(info.get(prop, "no" if prop in ("NeedDaemonReload", "StopWhenUnneeded") else ""))
    elif args[0] == "is-active":
        state = st.get("mariadb_state", "active")
        print(state)
        sys.exit(0 if state == "active" else 3)
    elif args[0] == "list-sockets":
        for l in st["listeners"]:
            if l.get("socket"):
                print("%s %s %s" % (l["addr"], l["socket"], l.get("triggers", "")))
    elif args[0] == "list-unit-files":
        if st.get("unit_files_unavailable"):
            sys.exit(1)
        for name in st.get("unit_files", []):
            print(name, "enabled", "enabled")
elif cmd == "dpkg-query":
    pkg = st.get("dpkg", {}).get(args[-1])
    if not pkg:
        print("dpkg-query: no path found matching pattern " + args[-1], file=sys.stderr)
        sys.exit(1)
    print("%s: %s" % (pkg, args[-1]))
elif cmd == "kill":
    pid = args[-1]
    if st.get("kill_fails"):
        sys.exit(1)
    dead = {pid} | {p for p, info in st.get("procs", {}).items() if info.get("ppid") == pid}
    for l in st["listeners"]:
        l["owners"] = [o for o in l.get("owners", []) if str(o["pid"]) not in dead]
    st["listeners"] = [l for l in st["listeners"] if l["owners"]]
    save()
elif cmd == "journalctl":
    sys.stdout.write(st.get("journal", ""))
elif cmd == "timeout":
    os.execvp(args[1], args[1:])
elif cmd == "mariadb":
    sys.stderr.write(st.get("mariadb_stderr", ""))
    sys.exit(st.get("mariadb_rc", 0))
elif cmd == "sleep":
    pass
elif cmd == "policy-rc.d":
    sys.exit(st.get("policy_rc", 0))
'''

STUBBED = ("ss", "ps", "systemctl", "dpkg-query", "kill", "journalctl",
           "timeout", "mariadb", "sleep", "snap", "policy-rc.d")

APACHE_UNIT = {"FragmentPath": "/usr/lib/systemd/system/apache2.service"}
APACHE_DPKG = {"/usr/lib/systemd/system/apache2.service": "apache2"}
APACHE_STOP = ["systemctl stop apache2.service", "systemctl disable apache2.service"]
LIGHTTPD_STOP = ["systemctl stop lighttpd.socket", "systemctl disable lighttpd.socket",
                 "systemctl stop lighttpd.service", "systemctl disable lighttpd.service"]


def apache(addr, pid=100):
    return {"addr": addr, "owners": [{"name": "apache2", "pid": pid}]}


class HostConflictsCase(unittest.TestCase):

    def setUp(self):
        self.tmp = tempfile.mkdtemp(prefix="carlos-host-conflicts-")
        self.addCleanup(shutil.rmtree, self.tmp)
        self.bin = os.path.join(self.tmp, "bin")
        os.mkdir(self.bin)
        stub = os.path.join(self.tmp, "stub.py")
        with open(stub, "w") as fh:
            fh.write(STUB)
        for name in STUBBED:
            path = os.path.join(self.bin, name)
            with open(path, "w") as fh:
                fh.write('#!/bin/sh\nexec "%s" -I "%s" %s "$@"\n' % (sys.executable, stub, name))
            os.chmod(path, 0o755)
        self.state = os.path.join(self.tmp, "state.json")
        self.log = os.path.join(self.tmp, "calls.log")
        open(self.log, "w").close()

    def run_script(self, scenario, *args, cwd=None):
        with open(self.state, "w") as fh:
            json.dump(scenario, fh)
        env = {"PATH": self.bin + ":/usr/bin:/bin", "HOST_STUB_STATE": self.state,
               "HOST_STUB_LOG": self.log}
        return subprocess.run(["sh", str(SCRIPT)] + list(args), capture_output=True,
                              text=True, env=env, timeout=60, cwd=cwd)

    def calls(self):
        with open(self.log) as fh:
            return fh.read().splitlines()

    def run_after_approval(self, scenario, bind_ip="0.0.0.0"):
        plan = self.run_script(scenario, "front-door", "--plan", bind_ip)
        approved = " ".join(line.removeprefix("will-stop-unit: ") for line in plan.stdout.splitlines()
                            if line.startswith("will-stop-unit: "))
        return self.run_script(scenario, "front-door", "--approved", approved, bind_ip)

    def stops(self):
        return [c for c in self.calls() if c.startswith(
            ("systemctl disable", "systemctl stop", "systemctl mask", "kill ", "snap stop"))]


class TestFrontDoor(HostConflictsCase):

    def test_packaged_web_server_is_stopped_disabled_and_reported(self):
        r = self.run_after_approval({
            "listeners": [apache("*:80"), apache("*:443", pid=101)],
            "procs": {"100": {"unit": "apache2.service"}, "101": {"unit": "apache2.service"}},
            "units": {"apache2.service": APACHE_UNIT}, "dpkg": APACHE_DPKG,
        })
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertEqual(self.stops(), APACHE_STOP)
        lines = r.stdout.splitlines()
        self.assertEqual(len(lines), 1, r.stdout)
        self.assertTrue(lines[0].startswith("stopped: apache2.service (package apache2)"), lines[0])
        self.assertIn("*:80, *:443", lines[0])
        # The operator is told how to get it back, not only that it is gone.
        self.assertIn("sudo systemctl enable --now apache2.service", lines[0])

    def test_report_names_the_holder_and_changes_nothing(self):
        r = self.run_script({
            "listeners": [apache("0.0.0.0:80")],
            "procs": {"100": {"unit": "apache2.service"}},
            "units": {"apache2.service": APACHE_UNIT}, "dpkg": APACHE_DPKG,
        }, "front-door", "--report", "0.0.0.0")
        self.assertEqual(r.returncode, 1)
        self.assertEqual(self.stops(), [])
        self.assertIn("blocked: apache2 (pid 100, apache2.service) is listening on 0.0.0.0:80",
                      r.stdout)
        self.assertIn("sudo systemctl disable --now apache2.service", r.stdout)

    def test_nginx_service_own_listeners_are_not_a_conflict(self):
        r = self.run_after_approval({
            "listeners": [{"addr": "0.0.0.0:80", "owners": [{"name": "nginx", "pid": 300},
                                                            {"name": "nginx", "pid": 301}]}],
            "procs": {"300": {"unit": "nginx.service"}, "301": {"unit": "nginx.service"}},
        })
        self.assertEqual((r.returncode, r.stdout), (0, ""))
        self.assertEqual(self.stops(), [])

    def test_container_engine_is_never_stopped_even_when_packaged(self):
        r = self.run_after_approval({
            "listeners": [{"addr": "0.0.0.0:80", "owners": [{"name": "docker-proxy", "pid": 400}]}],
            "procs": {"400": {"unit": "docker.service"}},
            "units": {"docker.service": {"FragmentPath": "/usr/lib/systemd/system/docker.service"}},
            "dpkg": {"/usr/lib/systemd/system/docker.service": "docker.io"},
        })
        self.assertEqual(r.returncode, 1)
        self.assertEqual(self.stops(), [])
        self.assertIn("a Docker container publishes this port", r.stdout)

    def test_service_no_package_ships_is_stopped_too(self):
        # Whatever installed it, a system service on 80/443 keeps nginx down.
        r = self.run_after_approval({
            "listeners": [{"addr": "0.0.0.0:80", "owners": [{"name": "myweb", "pid": 500}]}],
            "procs": {"500": {"unit": "myweb.service"}},
            "units": {"myweb.service": {"FragmentPath": "/etc/systemd/system/myweb.service"}},
        })
        self.assertEqual(r.returncode, 0, r.stdout)
        self.assertEqual(self.stops(), ["systemctl stop myweb.service", "systemctl disable myweb.service"])
        self.assertIn("stopped: myweb.service (unit file /etc/systemd/system/myweb.service)",
                      r.stdout)

    def test_snap_service_is_stopped_through_snapd(self):
        # Ubuntu Server's installer offers the Nextcloud snap, which serves
        # 80/443. systemctl disable would be undone by the next snap refresh.
        r = self.run_after_approval({
            "listeners": [{"addr": "*:80", "owners": [{"name": "httpd", "pid": 800}]},
                          {"addr": "*:443", "owners": [{"name": "httpd", "pid": 800}]}],
            "procs": {"800": {"unit": "snap.nextcloud.apache.service"}},
        })
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertEqual(self.stops(), ["snap stop --disable nextcloud.apache"])
        self.assertIn("stopped: the nextcloud snap's nextcloud.apache service was listening "
                      "on *:80, *:443", r.stdout)
        self.assertIn("sudo snap start --enable nextcloud.apache", r.stdout)

    def test_container_engine_snap_is_never_stopped(self):
        r = self.run_after_approval({
            "listeners": [{"addr": "0.0.0.0:80", "owners": [{"name": "docker-proxy", "pid": 810}]}],
            "procs": {"810": {"unit": "snap.docker.dockerd.service"}},
        })
        self.assertEqual(r.returncode, 1)
        self.assertEqual(self.stops(), [])
        self.assertIn("Docker container", r.stdout)

    def test_service_that_cannot_be_disabled_is_masked(self):
        # A static unit has no [Install] section: disable leaves it able to
        # start at the next boot and take port 80 back from nginx.
        r = self.run_after_approval({
            "listeners": [apache("*:80")],
            "procs": {"100": {"unit": "apache2.service"}},
            "units": {"apache2.service": dict(APACHE_UNIT, enabled_after="static")},
            "dpkg": APACHE_DPKG,
        })
        self.assertEqual(r.returncode, 0, r.stdout)
        self.assertEqual(self.stops(), APACHE_STOP + ["systemctl mask apache2.service"])
        self.assertIn("it is stopped and masked", r.stdout)
        self.assertIn("sudo systemctl unmask apache2.service", r.stdout)

    def test_unit_whose_disable_fails_is_still_stopped(self):
        r = self.run_after_approval({
            "listeners": [apache("*:80")],
            "procs": {"100": {"unit": "apache2.service"}},
            "units": {"apache2.service": dict(APACHE_UNIT, disable_fails=True,
                                              enabled_after="enabled", mask_fails=True)},
            "dpkg": APACHE_DPKG,
        })
        self.assertEqual(r.returncode, 0, r.stdout)
        self.assertIn("systemctl stop apache2.service", self.stops())
        self.assertIn("could not be disabled or masked and may take the port again", r.stdout)

    def test_protected_unit_is_named_with_move_advice(self):
        r = self.run_after_approval({
            "listeners": [{"addr": "0.0.0.0:443", "owners": [{"name": "mariadbd", "pid": 900}]}],
            "procs": {"900": {"unit": "mariadb.service"}},
        })
        self.assertEqual(r.returncode, 1)
        self.assertEqual(self.stops(), [])
        self.assertIn("the installer never stops mariadb.service; move it to other ports", r.stdout)

    def test_listener_on_another_address_does_not_collide_with_a_lan_bind(self):
        r = self.run_after_approval({
            "listeners": [apache("127.0.0.1:80")],
            "procs": {"100": {"unit": "apache2.service"}},
            "units": {"apache2.service": APACHE_UNIT}, "dpkg": APACHE_DPKG,
        }, "192.168.1.10")
        self.assertEqual((r.returncode, r.stdout), (0, ""))
        self.assertEqual(self.stops(), [])

    def test_wildcard_listener_collides_with_a_lan_bind(self):
        r = self.run_after_approval({
            "listeners": [apache("0.0.0.0:443")],
            "procs": {"100": {"unit": "apache2.service"}},
            "units": {"apache2.service": APACHE_UNIT}, "dpkg": APACHE_DPKG,
        }, "192.168.1.10")
        self.assertEqual(r.returncode, 0, r.stdout)
        self.assertEqual(self.stops(), APACHE_STOP)

    def test_nginx_started_by_hand_is_named_never_signalled(self):
        # A process is not a service: it may serve other sites, and a PID read
        # a moment earlier is not a safe handle to signal.
        r = self.run_after_approval({
            "listeners": [{"addr": "0.0.0.0:80", "owners": [{"name": "nginx", "pid": 200},
                                                            {"name": "nginx", "pid": 201}]}],
            "procs": {
                "200": {"unit": "session-3.scope", "args": "nginx: master process nginx", "ppid": "1"},
                "201": {"unit": "session-3.scope", "args": "nginx: worker process", "ppid": "200"},
            },
        })
        self.assertEqual(r.returncode, 1)
        self.assertEqual(self.stops(), [])
        self.assertIn("blocked: nginx (pid 200, session-3.scope) is listening on 0.0.0.0:80", r.stdout)
        self.assertIn("started by hand", r.stdout)

    def test_programs_from_a_desktop_are_hand_started(self):
        for unit in ("user@1000.service", "app-gnome-org.gnome.Terminal-4242.scope"):
            with self.subTest(unit=unit):
                r = self.run_after_approval({
                    "listeners": [{"addr": "0.0.0.0:80", "owners": [{"name": "nginx", "pid": 210}]}],
                    "procs": {"210": {"unit": unit, "args": "nginx: master process nginx"}},
                })
                self.assertEqual(r.returncode, 1)
                self.assertEqual(self.stops(), [])
                self.assertIn("started by hand, not by a system service", r.stdout)
                self.assertNotIn("systemctl disable", r.stdout)

    def test_nginx_inside_a_container_is_never_killed(self):
        # A container with host networking shows its own nginx on the host's
        # port 80, in the container's scope; that is not a stray to kill.
        r = self.run_after_approval({
            "listeners": [{"addr": "0.0.0.0:80", "owners": [{"name": "nginx", "pid": 220}]}],
            "procs": {"220": {"unit": "docker-0123abcd.scope", "args": "nginx: master process nginx"}},
        })
        self.assertEqual(r.returncode, 1)
        self.assertEqual(self.stops(), [])
        self.assertIn("Docker container", r.stdout)

    def test_program_from_a_desktop_terminal_is_not_given_systemctl_advice(self):
        r = self.run_after_approval({
            "listeners": [{"addr": "0.0.0.0:80", "owners": [{"name": "node", "pid": 610}]}],
            "procs": {"610": {"unit": "user@1000.service"}},
        })
        self.assertEqual(r.returncode, 1)
        self.assertEqual(self.stops(), [])
        self.assertIn("started by hand", r.stdout)
        self.assertNotIn("systemctl disable", r.stdout)

    def test_program_from_a_login_session_is_named_not_killed(self):
        r = self.run_after_approval({
            "listeners": [{"addr": "0.0.0.0:80", "owners": [{"name": "python3", "pid": 600}]}],
            "procs": {"600": {"unit": "session-2.scope"}},
        })
        self.assertEqual(r.returncode, 1)
        self.assertEqual(self.stops(), [])
        self.assertIn("python3 (pid 600, session-2.scope) is listening on 0.0.0.0:80", r.stdout)
        self.assertIn("started by hand", r.stdout)

    def test_a_stop_that_fails_is_reported_as_blocked(self):
        unit = dict(APACHE_UNIT, stop_fails=True)
        r = self.run_after_approval({
            "listeners": [apache("*:80")],
            "procs": {"100": {"unit": "apache2.service"}},
            "units": {"apache2.service": unit}, "dpkg": APACHE_DPKG,
        })
        self.assertEqual(r.returncode, 1)
        self.assertIn("blocked: apache2 (pid 100, apache2.service)", r.stdout)
        self.assertNotIn("stopped:", r.stdout)

    def test_socket_activated_service_stops_its_socket_and_service(self):
        r = self.run_after_approval({
            "listeners": [{"addr": "[::]:80", "owners": [{"name": "systemd", "pid": 1}],
                           "socket": "lighttpd.socket", "triggers": "lighttpd.service"}],
            "units": {"lighttpd.socket": {"FragmentPath": "/usr/lib/systemd/system/lighttpd.socket",
                                          "Triggers": "lighttpd.service"}},
            "dpkg": {"/usr/lib/systemd/system/lighttpd.socket": "lighttpd"},
        })
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertEqual(self.stops(),
                         LIGHTTPD_STOP)

    def test_socket_and_the_service_it_started_are_handled_once(self):
        # ss names systemd (the socket) AND the service process it handed the
        # socket to as owners of the same listener.
        scenario = {
            "listeners": [{"addr": "[::]:80", "socket": "lighttpd.socket",
                           "triggers": "lighttpd.service",
                           "owners": [{"name": "systemd", "pid": 1},
                                      {"name": "lighttpd", "pid": 300}]}],
            "procs": {"300": {"unit": "lighttpd.service"}},
            "units": {"lighttpd.socket": {"FragmentPath": "/usr/lib/systemd/system/lighttpd.socket",
                                          "Triggers": "lighttpd.service"},
                      "lighttpd.service": {"FragmentPath": "/usr/lib/systemd/system/lighttpd.service"}},
            "dpkg": {"/usr/lib/systemd/system/lighttpd.socket": "lighttpd",
                     "/usr/lib/systemd/system/lighttpd.service": "lighttpd"},
        }
        plan = self.run_script(scenario, "front-door", "--plan", "0.0.0.0")
        self.assertEqual(plan.stdout.count("will-stop:"), 1, plan.stdout)
        self.assertNotIn("blocked:", plan.stdout)
        r = self.run_after_approval(scenario)
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertEqual(self.stops(),
                         LIGHTTPD_STOP)
        self.assertEqual(r.stdout.count("stopped:"), 2, r.stdout)

    def test_usrmerge_unit_registered_under_lib_is_recognised(self):
        r = self.run_after_approval({
            "listeners": [apache("*:80")],
            "procs": {"100": {"unit": "apache2.service"}},
            "units": {"apache2.service": APACHE_UNIT},
            "dpkg": {"/lib/systemd/system/apache2.service": "apache2"},
        })
        self.assertEqual(r.returncode, 0, r.stdout)
        self.assertEqual(self.stops(), APACHE_STOP)

    def test_unreadable_listeners_exit_2(self):
        r = self.run_after_approval({"listeners": [], "ss_fails": True})
        self.assertEqual(r.returncode, 2)
        self.assertEqual(self.stops(), [])

    def test_plan_lists_what_would_stop_and_what_would_be_left(self):
        r = self.run_script({
            "listeners": [apache("*:80"),
                          {"addr": "0.0.0.0:443", "owners": [{"name": "docker-proxy", "pid": 400}]}],
            "procs": {"100": {"unit": "apache2.service"}, "400": {"unit": "docker.service"}},
            "units": {"apache2.service": APACHE_UNIT}, "dpkg": APACHE_DPKG,
        }, "front-door", "--plan", "0.0.0.0")
        self.assertEqual(r.returncode, 1)
        self.assertEqual(self.stops(), [], "--plan must change nothing")
        lines = r.stdout.splitlines()
        self.assertEqual(lines[0], "will-stop: apache2.service (package apache2), on *:80")
        # The unit behind the line, for the caller to hand back as consent.
        self.assertEqual(lines[1], "will-stop-unit: apache2.service")
        self.assertEqual(len(lines), 3, r.stdout)
        self.assertTrue(lines[2].startswith("blocked: docker-proxy (pid 400, docker.service)"))

    def test_plan_lists_snaps_and_leaves_hand_started_nginx_blocked(self):
        r = self.run_script({
            "listeners": [{"addr": "*:443", "owners": [{"name": "httpd", "pid": 800}]},
                          {"addr": "0.0.0.0:80", "owners": [{"name": "nginx", "pid": 200}]}],
            "procs": {"800": {"unit": "snap.nextcloud.apache.service"},
                      "200": {"unit": "session-3.scope", "args": "nginx: master process nginx"}},
        }, "front-door", "--plan", "0.0.0.0")
        self.assertEqual(self.stops(), [])
        self.assertIn("will-stop: the nextcloud snap's nextcloud.apache service, on *:443", r.stdout)
        self.assertIn("blocked: nginx (pid 200, session-3.scope)", r.stdout)
        self.assertNotIn("will-stop: an nginx", r.stdout)

    def test_policy_rc_d_that_forbids_stopping_is_obeyed(self):
        # deb-systemd-invoke asks policy-rc.d before touching a service; an
        # image build or a staged install that forbids it must not lose a site.
        for code in (101, 106):
            with self.subTest(code=code):
                scenario = {
                    "listeners": [apache("*:80")],
                    "procs": {"100": {"unit": "apache2.service"}},
                    "units": {"apache2.service": APACHE_UNIT}, "dpkg": APACHE_DPKG,
                    "policy_rc": code,
                }
                plan = self.run_script(scenario, "front-door", "--plan", "0.0.0.0")
                self.assertNotIn("will-stop:", plan.stdout)
                r = self.run_after_approval(scenario)
                self.assertEqual(r.returncode, 1)
                self.assertEqual(self.stops(), [])
                self.assertIn("policy-rc.d forbids stopping services during this install", r.stdout)
                self.assertIn("policy-rc.d apache2 stop", self.calls())

    def test_policy_rc_d_that_allows_stopping_does_not_get_in_the_way(self):
        r = self.run_after_approval({
            "listeners": [apache("*:80")],
            "procs": {"100": {"unit": "apache2.service"}},
            "units": {"apache2.service": APACHE_UNIT}, "dpkg": APACHE_DPKG,
            "policy_rc": 0,
        })
        self.assertEqual(r.returncode, 0, r.stdout)
        self.assertEqual(self.stops(), APACHE_STOP)

    def test_socket_that_starts_a_protected_service_is_left_alone(self):
        r = self.run_after_approval({
            "listeners": [{"addr": "[::]:80", "owners": [{"name": "systemd", "pid": 1}],
                           "socket": "odd.socket", "triggers": "docker.service"}],
            "units": {"odd.socket": {"FragmentPath": "/usr/lib/systemd/system/odd.socket",
                                     "Triggers": "docker.service"}},
            "dpkg": {"/usr/lib/systemd/system/odd.socket": "odd"},
        })
        self.assertEqual(r.returncode, 1)
        self.assertEqual(self.stops(), [])
        self.assertIn("blocked:", r.stdout)

    def test_free_ports_print_nothing(self):
        r = self.run_after_approval({"listeners": []})
        self.assertEqual((r.returncode, r.stdout, r.stderr), (0, "", ""))


LIGHTTPD_SOCKET = {"addr": "[::]:443", "owners": [{"name": "systemd", "pid": 1}],
                   "socket": "lighttpd.socket", "triggers": "lighttpd.service"}
LIGHTTPD_UNITS = {"lighttpd.socket": {"FragmentPath": "/usr/lib/systemd/system/lighttpd.socket",
                                      "Triggers": "lighttpd.service"}}
LIGHTTPD_DPKG = {"/usr/lib/systemd/system/lighttpd.socket": "lighttpd"}


def apache_and(*extra, units=None, dpkg=None, procs=None):
    """apache2 on *:80 (what the operator was shown) plus EXTRA listeners."""
    return {
        "listeners": [apache("*:80")] + list(extra),
        "procs": {"100": {"unit": "apache2.service"}, **(procs or {})},
        "units": {"apache2.service": APACHE_UNIT, **(units or {})},
        "dpkg": {**APACHE_DPKG, **(dpkg or {})},
    }


class TestApprovedStop(HostConflictsCase):
    """--approved: consent binds to the plan that was shown (#6060).

    The postinst asks, the question can stay open indefinitely, and the stop
    run re-scans. A unit found by the re-scan that the operator never saw must
    be left running and named, not stopped and disabled."""

    def test_approved_unit_is_stopped(self):
        r = self.run_script(apache_and(), "front-door", "--approved", "apache2.service", "0.0.0.0")
        self.assertEqual(r.returncode, 0, r.stdout + r.stderr)
        self.assertEqual(self.stops(), APACHE_STOP)
        self.assertIn("stopped: apache2.service (package apache2)", r.stdout)

    def test_unit_that_appeared_after_the_plan_is_left_running_and_named(self):
        r = self.run_script(apache_and(
            {"addr": "0.0.0.0:443", "owners": [{"name": "caddy", "pid": 500}]},
            procs={"500": {"unit": "caddy.service"}},
            units={"caddy.service": {"FragmentPath": "/usr/lib/systemd/system/caddy.service"}},
            dpkg={"/usr/lib/systemd/system/caddy.service": "caddy"},
        ), "front-door", "--approved", "apache2.service", "0.0.0.0")
        self.assertEqual(r.returncode, 1, r.stdout)
        self.assertEqual(self.stops(), APACHE_STOP)
        self.assertIn("stopped: apache2.service", r.stdout)
        self.assertNotIn("stopped: caddy", r.stdout)
        self.assertIn("blocked: caddy (pid 500, caddy.service) is listening on 0.0.0.0:443", r.stdout)
        self.assertIn("it was not among the services approved for stopping", r.stdout)
        self.assertIn("sudo systemctl disable --now caddy.service", r.stdout)

    def test_empty_approval_stops_nothing(self):
        for approved in ("", " ", "\n"):
            with self.subTest(approved=approved):
                open(self.log, "w").close()
                r = self.run_script(apache_and(), "front-door", "--approved", approved, "0.0.0.0")
                self.assertEqual(r.returncode, 1, r.stdout)
                self.assertEqual(self.stops(), [])
                self.assertIn("blocked: apache2 (pid 100, apache2.service)", r.stdout)
                self.assertIn("not among the services approved", r.stdout)

    def test_approval_is_a_literal_unit_list_not_a_pattern(self):
        # Run where a glob WOULD match: a file named like the unit sits in the
        # working directory, so pathname expansion would turn "*" into approval.
        cwd = os.path.join(self.tmp, "cwd")
        os.mkdir(cwd)
        open(os.path.join(cwd, "apache2.service"), "w").close()
        for approved in ("*", "apache2.*", "apache2", "apache2.service.extra", "[a]pache2.service",
                         "?pache2.service"):
            with self.subTest(approved=approved):
                open(self.log, "w").close()
                r = self.run_script(apache_and(), "front-door", "--approved", approved, "0.0.0.0",
                                    cwd=cwd)
                self.assertEqual(self.stops(), [], r.stdout)
                self.assertEqual(r.returncode, 1, r.stdout)

    def test_approval_list_may_be_whitespace_or_newline_separated(self):
        for approved in ("caddy.service apache2.service", "caddy.service\napache2.service",
                         "\tapache2.service\t"):
            with self.subTest(approved=approved):
                open(self.log, "w").close()
                r = self.run_script(apache_and(), "front-door", "--approved", approved, "0.0.0.0")
                self.assertEqual(r.returncode, 0, r.stdout)
                self.assertEqual(self.stops(), APACHE_STOP)

    def test_approved_unit_no_longer_listening_is_not_touched(self):
        r = self.run_script({"listeners": []}, "front-door", "--approved", "apache2.service", "0.0.0.0")
        self.assertEqual((r.returncode, r.stdout), (0, ""))
        self.assertEqual(self.stops(), [])

    def test_snap_that_appeared_after_the_plan_is_not_stopped(self):
        r = self.run_script(apache_and(
            {"addr": "*:443", "owners": [{"name": "httpd", "pid": 800}]},
            procs={"800": {"unit": "snap.nextcloud.apache.service"}},
        ), "front-door", "--approved", "apache2.service", "0.0.0.0")
        self.assertEqual(r.returncode, 1, r.stdout)
        self.assertEqual(self.stops(), APACHE_STOP)
        self.assertNotIn("snap stop", "\n".join(self.calls()))
        self.assertIn("blocked: httpd (pid 800, snap.nextcloud.apache.service)", r.stdout)
        self.assertIn("not among the services approved", r.stdout)

    def test_approved_snap_is_stopped_through_snapd(self):
        r = self.run_script({
            "listeners": [{"addr": "*:443", "owners": [{"name": "httpd", "pid": 800}]}],
            "procs": {"800": {"unit": "snap.nextcloud.apache.service"}},
            "unit_files": ["snap.nextcloud.other.web.socket", "snap.nextcloud.apache-alt.timer"],
        }, "front-door", "--approved", "snap.nextcloud.apache.service", "0.0.0.0")
        self.assertEqual(r.returncode, 0, r.stdout)
        self.assertEqual(self.stops(), ["snap stop --disable nextcloud.apache"])

    def test_plan_names_and_lists_every_unit_a_socket_stop_takes_down(self):
        r = self.run_script({"listeners": [LIGHTTPD_SOCKET], "units": LIGHTTPD_UNITS,
                             "dpkg": LIGHTTPD_DPKG}, "front-door", "--plan", "0.0.0.0")
        self.assertEqual(self.stops(), [])
        self.assertEqual(r.stdout.splitlines(), [
            "will-stop: lighttpd.socket (package lighttpd) and the lighttpd.service it starts, on [::]:443",
            "will-stop-unit: lighttpd.socket",
            "will-stop-unit: lighttpd.service",
        ])

    def test_approved_socket_stops_with_its_approved_service(self):
        r = self.run_script({"listeners": [LIGHTTPD_SOCKET], "units": LIGHTTPD_UNITS,
                             "dpkg": LIGHTTPD_DPKG},
                            "front-door", "--approved", "lighttpd.socket lighttpd.service", "0.0.0.0")
        self.assertEqual(r.returncode, 0, r.stdout)
        self.assertEqual(self.stops(), LIGHTTPD_STOP)

    def test_socket_that_now_starts_an_unapproved_service_is_left_running(self):
        units = {"lighttpd.socket": dict(LIGHTTPD_UNITS["lighttpd.socket"],
                                         Triggers="lighttpd.service other.service")}
        r = self.run_script({"listeners": [LIGHTTPD_SOCKET], "units": units, "dpkg": LIGHTTPD_DPKG},
                            "front-door", "--approved", "lighttpd.socket lighttpd.service", "0.0.0.0")
        self.assertEqual(r.returncode, 1, r.stdout)
        self.assertEqual(self.stops(), [])
        self.assertIn("it starts other.service, which was not among the services approved", r.stdout)

    # ss lists a socket's owners highest pid first: the service's own process
    # before systemd (pid 1). Both orders are checked.
    OWNER_ORDERS = {"service first": [{"name": "lighttpd", "pid": 300}, {"name": "systemd", "pid": 1}],
                    "socket first": [{"name": "systemd", "pid": 1}, {"name": "lighttpd", "pid": 300}]}

    def socket_with_its_service(self, owners, triggers="lighttpd.service"):
        units = {"lighttpd.socket": dict(LIGHTTPD_UNITS["lighttpd.socket"], Triggers=triggers),
                 "lighttpd.service": {"FragmentPath": "/usr/lib/systemd/system/lighttpd.service"}}
        return {"listeners": [dict(LIGHTTPD_SOCKET, owners=owners)],
                "procs": {"300": {"unit": "lighttpd.service"}}, "units": units,
                "dpkg": {**LIGHTTPD_DPKG, "/usr/lib/systemd/system/lighttpd.service": "lighttpd"}}

    def test_service_of_an_unapproved_socket_is_not_stopped_on_its_own(self):
        # The socket would only start the service again: both stay up. Here the
        # socket now also starts other.service, which nobody approved.
        for order, owners in self.OWNER_ORDERS.items():
            with self.subTest(order=order):
                open(self.log, "w").close()
                r = self.run_script(self.socket_with_its_service(owners, "lighttpd.service other.service"),
                                    "front-door", "--approved", "lighttpd.socket lighttpd.service",
                                    "0.0.0.0")
                self.assertEqual(r.returncode, 1, r.stdout)
                self.assertEqual(self.stops(), [])
                self.assertNotIn("stopped:", r.stdout)

    def split_ports(self, service_port_first, triggers):
        """The service holds one port on its own; its socket holds the other.
        colliding scans :80 before :443, so the port each one is on decides
        which row the helper reads first (listing order would not)."""
        service_port, socket_port = ("80", "443") if service_port_first else ("443", "80")
        service = {"addr": "0.0.0.0:" + service_port, "owners": [{"name": "lighttpd", "pid": 300}]}
        socket_row = dict(LIGHTTPD_SOCKET, addr="[::]:" + socket_port)
        scenario = self.socket_with_its_service([], triggers)
        scenario["listeners"] = [service, socket_row]
        return scenario

    def test_service_on_another_port_than_its_unapproved_socket_is_not_stopped(self):
        # colliding scans 80 before 443, so the service's own :80 row comes first.
        for first in (True, False):
            with self.subTest(service_port_first=first):
                open(self.log, "w").close()
                r = self.run_script(self.split_ports(first, "lighttpd.service other.service"),
                                    "front-door", "--approved", "lighttpd.socket lighttpd.service",
                                    "0.0.0.0")
                self.assertEqual(r.returncode, 1, r.stdout)
                self.assertEqual(self.stops(), [])
                self.assertNotIn("stopped:", r.stdout)
                self.assertIn("blocked: lighttpd (pid 300, lighttpd.service) is listening on 0.0.0.0:"
                              + ("80" if first else "443"), r.stdout)

    def test_service_on_another_port_than_its_approved_socket_stops_with_it(self):
        for first in (True, False):
            with self.subTest(service_port_first=first):
                plan = self.run_script(self.split_ports(first, "lighttpd.service"), "front-door",
                                       "--plan", "0.0.0.0")
                self.assertEqual(plan.stdout.count("will-stop:"), 1, plan.stdout)
                open(self.log, "w").close()
                r = self.run_script(self.split_ports(first, "lighttpd.service"), "front-door",
                                    "--approved", "lighttpd.socket lighttpd.service", "0.0.0.0")
                self.assertEqual(r.returncode, 0, r.stdout)
                self.assertEqual(self.stops(),
                                 LIGHTTPD_STOP)

    def test_service_of_a_socket_left_for_a_protected_service_is_not_stopped_alone(self):
        # The socket also starts docker.service, so it is never stopped from
        # here; stopping lighttpd.service alone would only see it restarted.
        for mode in ((), ("--approved", "lighttpd.service")):
            for first in (True, False):
                with self.subTest(mode=mode, service_port_first=first):
                    open(self.log, "w").close()
                    args = ("--plan",) if not mode else mode
                    r = self.run_script(self.split_ports(first, "lighttpd.service docker.service"),
                                        "front-door", *args, "0.0.0.0")
                    self.assertEqual(r.returncode, 1, r.stdout)
                    self.assertEqual(self.stops(), [])
                    self.assertNotIn("will-stop", r.stdout)
                    self.assertIn("the socket that starts it is left running", r.stdout)
        # The legacy invocation reports conflicts without stopping any unit.
        open(self.log, "w").close()
        r = self.run_script(self.split_ports(True, "lighttpd.service docker.service"),
                            "front-door", "0.0.0.0")
        self.assertEqual(self.stops(), [])
        self.assertIn("the caller provided no approved unit list", r.stdout)

    def test_service_of_a_socket_policy_rc_d_keeps_up_is_not_stopped_alone(self):
        # policy-rc.d refuses the socket but not its service (a per-service
        # policy): the service stays up with the socket.
        # policy-rc.d is asked with the unit's name minus its suffix.
        policy = os.path.join(self.bin, "policy-rc.d")
        with open(policy, "w") as fh:
            fh.write('#!/bin/sh\ncase "$1" in lighttpd) exit 101 ;; esac\nexit 0\n')
        os.chmod(policy, 0o755)
        units = {"lighttpd.socket": {"FragmentPath": "/usr/lib/systemd/system/lighttpd.socket",
                                     "Triggers": "httpd-worker.service"},
                 "httpd-worker.service": {"FragmentPath": "/usr/lib/systemd/system/httpd-worker.service"}}
        scenario = {"listeners": [{"addr": "0.0.0.0:80", "owners": [{"name": "worker", "pid": 300}]},
                                  dict(LIGHTTPD_SOCKET)],
                    "procs": {"300": {"unit": "httpd-worker.service"}}, "units": units, "dpkg": {}}
        for args in (("--plan",), ("--approved", "lighttpd.socket httpd-worker.service")):
            with self.subTest(args=args):
                open(self.log, "w").close()
                r = self.run_script(scenario, "front-door", *args, "0.0.0.0")
                self.assertEqual(self.stops(), [], r.stdout)
                self.assertNotIn("will-stop", r.stdout)
                self.assertIn("blocked: worker (pid 300, httpd-worker.service)", r.stdout)
                self.assertIn("the socket that starts it is left running", r.stdout)
                self.assertIn("policy-rc.d forbids stopping services during this install", r.stdout)

    def two_sockets_one_service(self, order):
        """lighttpd.socket and lighttpd-alt.socket both start lighttpd.service,
        whose own process is also an owner of each. colliding scans :80 first,
        so ORDER (True: lighttpd.socket on :80) decides which socket is read
        first."""
        main_port, alt_port = ("80", "443") if order else ("443", "80")
        sockets = [{"addr": "0.0.0.0:" + main_port, "socket": "lighttpd.socket", "triggers": "lighttpd.service",
                    "owners": [{"name": "lighttpd", "pid": 300}, {"name": "systemd", "pid": 1}]},
                   {"addr": "0.0.0.0:" + alt_port, "socket": "lighttpd-alt.socket", "triggers": "lighttpd.service",
                    "owners": [{"name": "lighttpd", "pid": 300}, {"name": "systemd", "pid": 1}]}]
        units = {name: {"FragmentPath": "/usr/lib/systemd/system/" + name, "Triggers": "lighttpd.service"}
                 for name in ("lighttpd.socket", "lighttpd-alt.socket")}
        units["lighttpd.service"] = {"FragmentPath": "/usr/lib/systemd/system/lighttpd.service"}
        return {"listeners": sockets,
                "procs": {"300": {"unit": "lighttpd.service"}}, "units": units,
                "dpkg": {"/usr/lib/systemd/system/" + n: "lighttpd" for n in units}}

    def test_a_service_another_socket_left_up_also_starts_is_not_stopped(self):
        # Only lighttpd.socket (and its service) was approved; lighttpd-alt.socket
        # starts the same service and stays up, so stopping the service through
        # lighttpd.socket would only have the other socket start it again.
        for order in (True, False):
            with self.subTest(first_listed="lighttpd.socket" if order else "lighttpd-alt.socket"):
                open(self.log, "w").close()
                r = self.run_script(self.two_sockets_one_service(order), "front-door", "--approved",
                                    "lighttpd.socket lighttpd.service", "0.0.0.0")
                self.assertEqual(r.returncode, 1, r.stdout)
                self.assertEqual(self.stops(), [])
                self.assertIn("blocked: systemd (pid 1, lighttpd.socket)", r.stdout)
                self.assertIn("starts lighttpd.service, which was left running", r.stdout)
                self.assertIn("blocked: systemd (pid 1, lighttpd-alt.socket)", r.stdout)
                self.assertIn("lighttpd-alt.socket) is listening on 0.0.0.0:" + ("443" if order else "80")
                              + ", so nginx cannot serve the CARLOS front door; it was not among the "
                              "services approved", r.stdout)
                # The service was approved: it is held by its socket, not "unapproved".
                service = [l for l in r.stdout.splitlines() if "lighttpd.service)" in l]
                self.assertEqual(len(service), 1, r.stdout)
                self.assertIn("the socket that starts it is left running", service[0])

    def test_sockets_sharing_a_service_stop_together_when_all_are_approved(self):
        for order in (True, False):
            with self.subTest(order=order):
                plan = self.run_script(self.two_sockets_one_service(order), "front-door", "--plan",
                                       "0.0.0.0")
                unit_lines = [l.split(": ", 1)[1] for l in plan.stdout.splitlines()
                              if l.startswith("will-stop-unit: ")]
                self.assertEqual(len(unit_lines), len(set(unit_lines)), plan.stdout)
                units = sorted(unit_lines)
                self.assertEqual(units, ["lighttpd-alt.socket", "lighttpd.service", "lighttpd.socket"])
                open(self.log, "w").close()
                r = self.run_script(self.two_sockets_one_service(order), "front-door", "--approved",
                                    " ".join(units), "0.0.0.0")
                self.assertEqual(r.returncode, 0, r.stdout)
                stops = [c for c in self.stops() if c.startswith("systemctl stop ")]
                self.assertCountEqual(stops[:2], ["systemctl stop lighttpd-alt.socket",
                                                 "systemctl stop lighttpd.socket"])
                self.assertEqual(stops[2:], ["systemctl stop lighttpd.service"])

    def test_failed_socket_stop_keeps_its_service_on_the_other_port(self):
        for first in (True, False):
            for outcome in ("stop_fails", "stop_leaves_active"):
                with self.subTest(service_port_first=first, outcome=outcome):
                    open(self.log, "w").close()
                    scenario = self.split_ports(first, "lighttpd.service")
                    scenario["units"]["lighttpd.socket"][outcome] = True
                    result = self.run_script(scenario, "front-door", "--approved",
                                             "lighttpd.socket lighttpd.service", "0.0.0.0")
                    self.assertEqual(result.returncode, 1, result.stdout)
                    self.assertEqual(self.stops(), ["systemctl stop lighttpd.socket"])
                    self.assertIn("the socket that starts it is left running", result.stdout)

    def test_socket_confirmed_down_after_stop_error_allows_service_stop(self):
        scenario = self.split_ports(True, "lighttpd.service")
        scenario["units"]["lighttpd.socket"]["stop_completes_with_error"] = True
        result = self.run_after_approval(scenario)
        self.assertEqual(result.returncode, 0, result.stdout)
        self.assertEqual(self.stops(), LIGHTTPD_STOP)

    def test_service_confirmed_down_after_stop_error_is_disabled(self):
        scenario = apache_and()
        scenario["units"]["apache2.service"] = dict(APACHE_UNIT, stop_completes_with_error=True)
        result = self.run_after_approval(scenario)
        self.assertEqual(result.returncode, 0, result.stdout)
        self.assertEqual(self.stops(), APACHE_STOP)

    def test_socket_restarted_after_batch_check_keeps_its_service(self):
        for separate_port in (True, False):
            with self.subTest(separate_port=separate_port):
                open(self.log, "w").close()
                scenario = self.split_ports(True, "lighttpd.service") if separate_port else {
                    "listeners": [LIGHTTPD_SOCKET], "units": {"lighttpd.socket": dict(LIGHTTPD_UNITS["lighttpd.socket"])},
                    "dpkg": LIGHTTPD_DPKG,
                }
                scenario["units"]["lighttpd.socket"]["restart_listener"] = scenario["listeners"][-1]
                result = self.run_after_approval(scenario)
                self.assertEqual(result.returncode, 1, result.stdout)
                self.assertIn("lighttpd.socket", result.stdout)
                self.assertIn("before its service stop", result.stdout)
                self.assertEqual(self.stops(), LIGHTTPD_STOP[:2])

    def test_any_failed_socket_stop_keeps_their_shared_service(self):
        for order in (True, False):
            with self.subTest(failing_socket_first=order):
                open(self.log, "w").close()
                scenario = self.two_sockets_one_service(order)
                scenario["units"]["lighttpd.socket"]["stop_fails"] = True
                result = self.run_after_approval(scenario)
                self.assertEqual(result.returncode, 1, result.stdout)
                self.assertIn("systemctl stop lighttpd.socket", self.stops())
                self.assertFalse(any(c.endswith(" lighttpd.service") for c in self.stops()), self.stops())

    def test_failed_trigger_query_keeps_the_socket_and_its_service(self):
        scenario = self.split_ports(True, "lighttpd.service")
        scenario["listeners"].append(apache("127.0.0.2:80"))
        scenario["procs"]["100"] = {"unit": "apache2.service"}
        scenario["units"]["lighttpd.socket"]["failed_properties"] = ["Triggers"]
        plan = self.run_script(scenario, "front-door", "--plan", "0.0.0.0")
        self.assertIn("will-stop-unit: apache2.service", plan.stdout)
        self.assertNotIn("will-stop-unit: lighttpd.", plan.stdout)
        result = self.run_script(scenario, "front-door", "--approved",
                                 "lighttpd.socket lighttpd.service apache2.service", "0.0.0.0")
        self.assertEqual(result.returncode, 1, result.stdout)
        self.assertIn("its socket triggers could not be determined", result.stdout)
        self.assertIn("a colliding socket may still start it", result.stdout)
        self.assertEqual(self.stops(), APACHE_STOP)

    def test_stop_propagation_leaves_the_linked_units_for_manual_handling(self):
        for property_name in ("ConsistsOf", "RequiredBy", "RequisiteOf", "BoundBy", "PropagatesStopTo"):
            with self.subTest(property_name=property_name):
                scenario = apache_and()
                scenario["units"]["apache2.service"] = dict(APACHE_UNIT, **{property_name: "worker.service"})
                plan = self.run_script(scenario, "front-door", "--plan", "0.0.0.0")
                self.assertNotIn("will-stop:", plan.stdout)
                self.assertIn("would also stop worker.service", plan.stdout)
                result = self.run_script(scenario, "front-door", "--approved", "apache2.service", "0.0.0.0")
                self.assertEqual(result.returncode, 1, result.stdout)
                self.assertIn("would also stop worker.service", result.stdout)
                self.assertEqual(self.stops(), [])

    def test_wanted_unit_with_stop_when_unneeded_blocks_approved_service_stop(self):
        scenario = apache_and()
        scenario["units"]["apache2.service"] = dict(APACHE_UNIT, Wants="worker.service")
        scenario["units"]["worker.service"] = {"StopWhenUnneeded": "yes"}
        plan = self.run_script(scenario, "front-door", "--plan", "0.0.0.0")
        self.assertNotIn("will-stop:", plan.stdout)
        self.assertIn("could also stop worker.service (StopWhenUnneeded=yes)", plan.stdout)
        result = self.run_script(scenario, "front-door", "--approved", "apache2.service", "0.0.0.0")
        self.assertEqual(result.returncode, 1, result.stdout)
        self.assertIn("could also stop worker.service (StopWhenUnneeded=yes)", result.stdout)
        self.assertEqual(self.stops(), [])
        scenario["units"]["worker.service"]["StopWhenUnneeded"] = "no"
        result = self.run_after_approval(scenario)
        self.assertEqual(result.returncode, 0, result.stdout)
        self.assertEqual(self.stops(), APACHE_STOP)

    def test_snap_with_an_installed_activator_is_left_for_manual_handling(self):
        unit = "snap.nextcloud.apache.service"
        for activator in ("snap.nextcloud.apache.web.socket", "snap.nextcloud.apache.timer", None):
            with self.subTest(activator=activator):
                scenario = {
                    "listeners": [{"addr": "*:443", "owners": [{"name": "httpd", "pid": 800}]}],
                    "procs": {"800": {"unit": unit}},
                    "unit_files": [activator] if activator else [], "unit_files_unavailable": activator is None,
                }
                reason = ("the snap stop also affects " + activator if activator
                          else "its snap activator files could not be checked")
                plan = self.run_script(scenario, "front-door", "--plan", "0.0.0.0")
                self.assertNotIn("will-stop:", plan.stdout)
                self.assertIn(reason, plan.stdout)
                result = self.run_script(scenario, "front-door", "--approved", unit, "0.0.0.0")
                self.assertEqual(result.returncode, 1, result.stdout)
                self.assertIn(reason, result.stdout)
                self.assertEqual(self.stops(), [])

    def test_also_directive_uses_a_mask_only_on_the_approved_unit(self):
        scenario = apache_and()
        scenario["units"]["apache2.service"] = dict(
            APACHE_UNIT, enabled_after="enabled",
            unit_file="[Install]\nWantedBy=multi-user.target\n" + "Also \\" + "\n = worker.service\n")
        result = self.run_after_approval(scenario)
        self.assertEqual(result.returncode, 0, result.stdout)
        self.assertEqual(self.stops(), ["systemctl stop apache2.service", "systemctl mask apache2.service"])

    def test_legacy_caller_can_report_but_cannot_stop_after_its_prompt(self):
        plan = self.run_script(apache_and(), "front-door", "--plan", "0.0.0.0")
        self.assertIn("will-stop-unit: apache2.service", plan.stdout)
        result = self.run_script(apache_and(), "front-door", "0.0.0.0")
        self.assertEqual(result.returncode, 1, result.stdout)
        self.assertIn("blocked: apache2", result.stdout)
        self.assertIn("sudo dpkg-reconfigure carlos-emr", result.stdout)
        self.assertEqual(self.stops(), [])

    def test_a_socket_and_its_running_service_are_planned_once_in_either_order(self):
        for order, owners in self.OWNER_ORDERS.items():
            with self.subTest(order=order):
                plan = self.run_script(self.socket_with_its_service(owners), "front-door", "--plan",
                                       "0.0.0.0")
                self.assertEqual(plan.stdout.count("will-stop:"), 1, plan.stdout)
                self.assertIn("will-stop: lighttpd.socket (package lighttpd) and the lighttpd.service "
                              "it starts, on [::]:443", plan.stdout)
                self.assertEqual([l for l in plan.stdout.splitlines() if l.startswith("will-stop-unit:")],
                                 ["will-stop-unit: lighttpd.socket", "will-stop-unit: lighttpd.service"])
                self.assertNotIn("blocked:", plan.stdout)
                open(self.log, "w").close()
                r = self.run_script(self.socket_with_its_service(owners), "front-door", "--approved",
                                    "lighttpd.socket lighttpd.service", "0.0.0.0")
                self.assertEqual(r.returncode, 0, r.stdout)
                self.assertEqual(self.stops(),
                                 LIGHTTPD_STOP)

    def test_plan_units_round_trip_through_approved(self):
        scenario = apache_and(
            {"addr": "0.0.0.0:443", "owners": [{"name": "docker-proxy", "pid": 400}]},
            procs={"400": {"unit": "docker.service"}})
        plan = self.run_script(scenario, "front-door", "--plan", "0.0.0.0")
        units = " ".join(line.split(": ", 1)[1] for line in plan.stdout.splitlines()
                         if line.startswith("will-stop-unit: "))
        self.assertEqual(units, "apache2.service")
        r = self.run_script(scenario, "front-door", "--approved", units, "0.0.0.0")
        self.assertEqual(r.returncode, 1, r.stdout)
        self.assertEqual(self.stops(), APACHE_STOP)
        # The docker blocker keeps its own advice, not the approval wording.
        self.assertIn("blocked: docker-proxy (pid 400, docker.service)", r.stdout)
        self.assertNotIn("not among the services approved", r.stdout)

    def test_approved_without_a_list_is_a_usage_error(self):
        for args in (("--approved",), ("--approved", "0.0.0.0"),
                     ("--approved", "apache2.service", "--plan", "0.0.0.0")):
            with self.subTest(args=args):
                r = self.run_script(apache_and(), "front-door", *args)
                self.assertEqual(r.returncode, 2, r.stdout + r.stderr)
                self.assertEqual(self.stops(), [])
                self.assertIn("usage:", r.stderr)


class TestMariadbCause(HostConflictsCase):

    def test_missing_system_tables_are_not_hidden_by_aborting_or_systemd_warning(self):
        r = self.run_script({
            "mariadb_state": "failed", "listeners": [],
            "journal": "[ERROR] Can't open and lock privilege tables: Table 'mysql.servers' doesn't exist\n"
                       "[ERROR] Fatal error: Can't open and lock privilege tables: Table 'mysql.db' doesn't exist\n"
                       "[ERROR] Aborting\n"
                       "mariadb.service: Referenced but unset environment variable: MYSQLD_OPTS\n",
        }, "mariadb")
        self.assertEqual(r.returncode, 0)
        self.assertIn("mysql system tables are missing", r.stdout)
        self.assertIn("Missing MariaDB system tables", r.stdout)
        self.assertNotIn("last error: [ERROR] Aborting", r.stdout)
        self.assertEqual(self.stops(), [])

    def test_older_missing_table_error_does_not_replace_a_newer_failure(self):
        r = self.run_script({
            "mariadb_state": "failed", "listeners": [],
            "journal": "[ERROR] Table 'mysql.db' doesn't exist\n[ERROR] Aborting\n"
                       "[ERROR] InnoDB: Unsupported redo log format\n[ERROR] Aborting\n",
        }, "mariadb")
        self.assertIn("Unsupported redo log format", r.stdout)
        self.assertNotIn("mysql system tables are missing", r.stdout)

    def test_failed_server_names_what_holds_3306(self):
        r = self.run_script({
            "mariadb_state": "failed",
            "listeners": [{"addr": "127.0.0.1:3306", "owners": [{"name": "docker-proxy", "pid": 700}]}],
            "procs": {"700": {"unit": "docker.service"}},
        }, "mariadb")
        self.assertEqual(r.returncode, 0)
        self.assertIn("cause: mariadb.service is failed because port 3306 is taken: docker-proxy",
                      r.stdout)
        self.assertIn("Docker container", r.stdout)
        # Read-only: a database port is never freed from here.
        self.assertEqual(self.stops(), [])

    def test_failed_server_quotes_its_last_error(self):
        r = self.run_script({
            "mariadb_state": "failed", "listeners": [],
            "journal": "2026-10-29 10:39:21 0 [Note] Starting\n"
                       "2026-10-29 10:39:21 0 [ERROR] InnoDB: Unsupported redo log format\n",
        }, "mariadb")
        self.assertIn("cause: mariadb.service is failed (its last error: [ERROR] InnoDB: "
                      "Unsupported redo log format)", r.stdout)

    def test_root_with_a_password_is_explained(self):
        r = self.run_script({
            "mariadb_state": "active", "listeners": [], "mariadb_rc": 1,
            "mariadb_stderr": "ERROR 1045 (28000): Access denied for user 'root'@'localhost' "
                              "(using password: NO)\n",
        }, "mariadb")
        self.assertIn("root@localhost account was given a password", r.stdout)
        self.assertIn("MariaDB root access", r.stdout)
        # The fix is the distribution default, socket login with no root
        # password -- never "keep the (often SHA-1 mysql_native_password) one".
        self.assertIn("distribution default (socket login, no root password)", r.stdout)
        self.assertNotIn("keeping the password", r.stdout)

    def test_locked_root_is_not_called_a_password(self):
        r = self.run_script({
            "mariadb_state": "active", "listeners": [], "mariadb_rc": 1,
            "mariadb_stderr": "ERROR 4151 (HY000): Access denied, this account is locked\n",
        }, "mariadb")
        self.assertIn("root@localhost account is locked", r.stdout)
        self.assertNotIn("given a password", r.stdout)
        # A locked root cannot run ACCOUNT UNLOCK itself: point at the reset.
        self.assertIn("cannot log in to unlock itself", r.stdout)
        self.assertIn("--skip-grant-tables", r.stdout)

    def test_password_sent_by_an_option_file_is_explained(self):
        # Seen on a real MariaDB: CARLOS passes no password, so "using
        # password: YES" means /root/.my.cnf (or /etc/mysql [client]) sent one.
        r = self.run_script({
            "mariadb_state": "active", "listeners": [], "mariadb_rc": 1,
            "mariadb_stderr": "ERROR 1045 (28000): Access denied for user 'root'@'localhost' "
                              "(using password: YES)\n",
        }, "mariadb")
        self.assertIn("no unix-socket login", r.stdout)
        self.assertIn("/root/.my.cnf", r.stdout)
        self.assertIn("MariaDB root access", r.stdout)

    def test_other_access_denied_quotes_the_error(self):
        r = self.run_script({
            "mariadb_state": "active", "listeners": [], "mariadb_rc": 1,
            "mariadb_stderr": "ERROR 1698 (28000): Access denied for user 'root'@'localhost'\n",
        }, "mariadb")
        self.assertIn("refuses the system root user over the unix socket (ERROR 1698", r.stdout)
        self.assertNotIn("given a password", r.stdout)

    def test_server_that_answers_now_was_merely_late(self):
        r = self.run_script({"mariadb_state": "active", "listeners": []}, "mariadb")
        self.assertIn("answers root over the unix socket now", r.stdout)

    def test_still_starting(self):
        r = self.run_script({"mariadb_state": "activating", "listeners": []}, "mariadb")
        self.assertIn("still starting", r.stdout)

    def test_error_text_is_printed_verbatim(self):
        # dash's echo would turn \c into "stop printing" and \n into a newline.
        r = self.run_script({
            "mariadb_state": "active", "listeners": [], "mariadb_rc": 1,
            "mariadb_stderr": "ERROR 1105 (HY000): odd \\c path \\n here\n",
        }, "mariadb")
        self.assertIn("cause: MariaDB refused root: ERROR 1105 (HY000): odd \\c path \\n here",
                      r.stdout)


class TestShippedAndWired(unittest.TestCase):

    def test_shipped_file_is_executable_posix_sh(self):
        self.assertTrue(os.access(str(SCRIPT), os.X_OK))
        self.assertEqual(SCRIPT.read_text().splitlines()[0], "#!/bin/sh")
        if shutil.which("dash"):
            subprocess.run(["dash", "-n", str(SCRIPT)], check=True)

    def test_rules_install_it_beside_the_other_helpers(self):
        self.assertIn("install -m 0755 debian/assets/bin/carlos-emr-host-conflicts "
                      "$(STAGE)/$(LIBDIR)/carlos-emr-host-conflicts", RULES.read_text())

    def test_postinst_frees_the_front_door_before_init_config(self):
        text = POSTINST.read_text()
        gate = text.index('        if [ "${PROVISION_LOCK_HELD}" = 1 ]; then\n'
                          '            free_front_door "${2:-}"\n')
        self.assertLess(gate, text.index("carlos-ctl init-config ||"))

    def test_postinst_names_the_cause_when_mariadb_is_unreachable(self):
        text = POSTINST.read_text()
        branch = text[text.index("could not reach MariaDB as root over the unix socket"):]
        branch = branch[:branch.index("clear_incomplete")]
        self.assertIn("host_conflicts mariadb", text)
        self.assertIn('mark_incomplete "MariaDB was not reachable while the package was configured" '
                      '"${DB_CAUSE}"', branch)

    def test_marker_keeps_every_cause_of_the_run(self):
        # The beta2 run failed MariaDB first and nginx second; the marker kept
        # only the nginx line, and `carlos-ctl check` reported the lesser one.
        fn = re.search(r"\nmark_incomplete\(\) \{.*?\n\}", POSTINST.read_text(), re.S).group(0)
        with tempfile.TemporaryDirectory() as tmp:
            script = (f'STATE="{tmp}"\nINCOMPLETE_MARKER="$STATE/.install-incomplete"\n'
                      f'INCOMPLETE_REASONS=""\n{fn}\n'
                      'mark_incomplete "MariaDB was not reachable" "mariadb.service is failed"\n'
                      'mark_incomplete "nginx could not start" "apache2 holds *:80"\n'
                      'mark_incomplete "nginx could not start" "apache2 holds *:80"\n'
                      'mark_incomplete "the schema migration failed"\n')
            r = subprocess.run(["sh", "-c", script], capture_output=True, text=True)
            self.assertEqual(r.returncode, 0, r.stderr)
            body = Path(tmp, ".install-incomplete").read_text()
        self.assertIn("reason=MariaDB was not reachable (mariadb.service is failed); "
                      "nginx could not start (apache2 holds *:80); "
                      "the schema migration failed\n", body)
        self.assertEqual(body.count("reason="), 1)

    def test_marker_dedupe_is_literal_not_a_glob(self):
        fn = re.search(r"\nmark_incomplete\(\) \{.*?\n\}", POSTINST.read_text(), re.S).group(0)
        with tempfile.TemporaryDirectory() as tmp:
            script = (f'STATE="{tmp}"\nINCOMPLETE_MARKER="$STATE/.install-incomplete"\n'
                      f'INCOMPLETE_REASONS=""\n{fn}\n'
                      'mark_incomplete "nginx could not start" "apache2 holds *:80"\n'
                      'mark_incomplete "nginx could not start" "* holds *:80"\n')
            r = subprocess.run(["sh", "-c", script], capture_output=True, text=True)
            self.assertEqual(r.returncode, 0, r.stderr)
            body = Path(tmp, ".install-incomplete").read_text()
        self.assertIn("reason=nginx could not start (apache2 holds *:80); "
                      "nginx could not start (* holds *:80)\n", body)

    def test_the_error_dialog_lists_the_recorded_causes(self):
        self.assertIn("${reasons}", TEMPLATES.read_text())
        self.assertIn("db_subst carlos-emr/install-incomplete reasons", POSTINST.read_text())

    def test_a_note_says_which_services_were_stopped(self):
        templates = TEMPLATES.read_text()
        self.assertIn("Template: carlos-emr/stopped-port-conflicts\nType: note\n", templates)
        self.assertIn("${services}", templates)
        self.assertIn("db_input high carlos-emr/stopped-port-conflicts", POSTINST.read_text())


class TestPostinstConfirmation(unittest.TestCase):
    """free_front_door stops services only after an explicit operator opt-in."""

    PLAN = "will-stop: apache2.service (package apache2), on *:80"
    PLAN_UNIT = "will-stop-unit: apache2.service"
    # What free_front_door hands the stop run: the plan's units, and only them.
    FREE_CALL = "host_conflicts front-door --approved apache2.service 0.0.0.0"
    STOPPED = ("stopped: apache2.service (package apache2) was listening on *:80, which the "
               "CARLOS front door needs; it is stopped and disabled but still installed")

    @staticmethod
    def stop_runs(calls):
        """Every helper run that may stop something (anything but --plan)."""
        return [c for c in calls if c.startswith("host_conflicts front-door") and "--plan" not in c]

    def run_block(self, answer, plan=True, shown=True, old_version="", nginx_state="failed",
                  extra_blocked=""):
        text = POSTINST.read_text()
        fns = "\n".join(re.search(r"\n%s\(\) \{.*?\n\}" % name, text, re.S).group(0)
                        for name in ("join_lines", "log_action", "free_front_door"))
        with tempfile.TemporaryDirectory() as tmp:
            systemd = os.path.join(tmp, "systemd")
            os.mkdir(systemd)
            log = os.path.join(tmp, "calls")
            bindir = os.path.join(tmp, "bin")
            os.mkdir(bindir)
            with open(os.path.join(bindir, "logger"), "w") as fh:
                fh.write('#!/bin/sh\necho "logger $*" >> "%s"\n' % log)
            os.chmod(os.path.join(bindir, "logger"), 0o755)
            plan_out = self.PLAN if plan else ""
            script = f"""set -e
PATH="{bindir}:$PATH"
call() {{ echo "$*" >> "{log}"; }}
configured_bind_ip() {{ echo 0.0.0.0; }}
host_conflicts() {{
    call "host_conflicts $*"
    case "$2" in
        --plan) [ -z "{plan_out}" ] || printf '%s\\n' "{plan_out}" "{self.PLAN_UNIT}" ;;
        *) echo "{self.STOPPED}"; [ -z "{extra_blocked}" ] || echo "{extra_blocked}" ;;
    esac
}}
db_subst() {{ call "db_subst $*"; }}
db_fset() {{ call "db_fset $*"; }}
db_input() {{ call "db_input $*"; [ {1 if shown else 0} = 1 ] || return 30; }}
db_go() {{ call db_go; }}
db_get() {{ call "db_get $*"; RET="{answer}"; }}
systemctl() {{ [ "$1" = is-active ] || return 1; echo {nginx_state}; [ {nginx_state} = active ]; }}
{fns.replace("/run/systemd/system", systemd)}
free_front_door "{old_version}"
printf 'FREED=%s\n' "$FRONT_DOOR_FREED"
"""
            r = subprocess.run(["sh", "-c", script], capture_output=True, text=True)
            calls = Path(log).read_text().splitlines() if os.path.exists(log) else []
        self.assertEqual(r.returncode, 0, r.stderr)
        return r, calls

    def test_interactive_yes_stops_logs_and_reports(self):
        r, calls = self.run_block("true")
        self.assertIn("db_input high carlos-emr/stop-port-conflicts", calls)
        # The question lists exactly what would be stopped.
        self.assertIn("db_subst carlos-emr/stop-port-conflicts services "
                      "apache2.service (package apache2), on *:80", calls)
        self.assertIn("db_fset carlos-emr/stop-port-conflicts seen false", calls)
        self.assertLess(calls.index("db_input high carlos-emr/stop-port-conflicts"),
                        calls.index(self.FREE_CALL))
        self.assertIn("FREED=" + self.STOPPED[len("stopped: "):], r.stdout)
        self.assertIn("carlos-emr: apache2.service (package apache2) was listening", r.stderr)
        self.assertTrue(any(c.startswith("logger -t carlos-emr -p daemon.notice -- front door: "
                                         "apache2.service") for c in calls), calls)

    def test_interactive_no_changes_nothing_and_logs_the_refusal(self):
        r, calls = self.run_block("false")
        self.assertEqual(self.stop_runs(calls), [])
        self.assertIn("FREED=\n", r.stdout)
        self.assertIn("NOT stopping (declined): apache2.service", r.stderr)
        self.assertTrue(any("front door: declined to stop apache2.service" in c for c in calls), calls)

    def test_noninteractive_default_leaves_other_services_running(self):
        # db_input returns 30 when the question is not shown; db_get then
        # returns the stored value, which is the template default (false).
        r, calls = self.run_block("false", shown=False)
        self.assertEqual(self.stop_runs(calls), [])
        self.assertIn("FREED=\n", r.stdout)

    def test_noninteractive_explicit_preseed_permits_recovery(self):
        r, calls = self.run_block("true", shown=False)
        self.assertIn(self.FREE_CALL, calls)
        self.assertIn("FREED=" + self.STOPPED[len("stopped: "):], r.stdout)
        self.assertTrue(any(c.startswith("logger ") for c in calls), calls)
        self.assertIn("using saved/preseeded stop-port-conflicts=true", r.stderr)
        self.assertIn("new default does not reset saved answers", r.stderr)
        announcement = next(index for index, value in enumerate(calls)
                            if "saved answers are retained" in value)
        self.assertLess(announcement, calls.index(self.FREE_CALL))

    def test_nothing_to_stop_asks_nothing(self):
        r, calls = self.run_block("true", plan=False)
        self.assertFalse(any(c.startswith(("db_", "logger")) for c in calls), calls)
        self.assertEqual(self.stop_runs(calls), [])

    def test_upgrade_leaves_an_operator_stopped_nginx_and_its_replacement_alone(self):
        r, calls = self.run_block("true", old_version="2026.08.0~beta2", nginx_state="inactive")
        self.assertEqual([c for c in calls if c.startswith(("host_conflicts", "db_"))], [])
        self.assertIn("FREED=\n", r.stdout)
        self.assertIn("left as they are", r.stderr)

    def test_upgrade_with_a_failed_nginx_still_frees_the_ports(self):
        r, calls = self.run_block("true", old_version="2026.08.0~beta2", nginx_state="failed")
        self.assertIn(self.FREE_CALL, calls)

    def test_first_install_frees_the_ports_whatever_nginx_state(self):
        r, calls = self.run_block("true", old_version="", nginx_state="inactive")
        self.assertIn(self.FREE_CALL, calls)

    def test_the_stop_run_is_given_only_the_units_the_question_listed(self):
        r, calls = self.run_block("true")
        self.assertIn(self.FREE_CALL, calls)
        # No stop run without the approval list: that form stops whatever
        # qualifies at that moment.
        self.assertFalse([c for c in calls if c.startswith("host_conflicts front-door")
                          and "--plan" not in c and "--approved" not in c], calls)

    def test_what_the_stop_run_left_running_is_printed_and_journaled(self):
        blocked = ("blocked: caddy (pid 500, caddy.service) is listening on 0.0.0.0:443, so nginx "
                   "cannot serve the CARLOS front door; it was not among the services approved")
        r, calls = self.run_block("true", extra_blocked=blocked)
        self.assertIn("carlos-emr: NOT stopped: caddy (pid 500, caddy.service)", r.stderr)
        self.assertTrue(any(c.startswith("logger -t carlos-emr -p daemon.notice -- front door: "
                                         "not stopped: caddy") for c in calls), calls)
        # The approved service is still reported as stopped.
        self.assertIn("FREED=" + self.STOPPED[len("stopped: "):], r.stdout)

    def test_the_question_defaults_to_no(self):
        templates = TEMPLATES.read_text()
        block = templates[templates.index("Template: carlos-emr/stop-port-conflicts\n"):]
        self.assertTrue(block.startswith("Template: carlos-emr/stop-port-conflicts\n"
                                         "Type: boolean\nDefault: false\n"), block[:120])
        self.assertIn("${services}", block.split("\n\n")[0])


class TestPostinstWithTheShippedHelper(HostConflictsCase):
    """The postinst's free_front_door driving the SHIPPED helper, with a
    service taking port 443 while the question is open (#6060): the operator
    approved apache2 only, so only apache2 is stopped."""

    def run_postinst(self, before, after, answer="true"):
        text = POSTINST.read_text()
        fns = "\n".join(re.search(r"\n%s\(\) \{.*?\n\}" % name, text, re.S).group(0)
                        for name in ("host_conflicts", "join_lines", "log_action", "free_front_door"))
        systemd = os.path.join(self.tmp, "systemd")
        os.mkdir(systemd)
        after_path = os.path.join(self.tmp, "after.json")
        with open(after_path, "w") as fh:
            json.dump(after, fh)
        with open(self.state, "w") as fh:
            json.dump(before, fh)
        journal = os.path.join(self.tmp, "journal")
        with open(os.path.join(self.bin, "logger"), "w") as fh:
            fh.write('#!/bin/sh\necho "$*" >> "%s"\n' % journal)
        os.chmod(os.path.join(self.bin, "logger"), 0o755)
        asked = os.path.join(self.tmp, "asked")
        script = f"""set -e
HOST_CONFLICTS="{SCRIPT}"
configured_bind_ip() {{ echo 0.0.0.0; }}
db_subst() {{ printf '%s\\n' "$*" > "{asked}"; }}
db_fset() {{ :; }}
# The question is open: another service starts on 443 meanwhile.
db_input() {{ cp "{after_path}" "$HOST_STUB_STATE"; }}
db_go() {{ :; }}
db_get() {{ RET="{answer}"; }}
{fns.replace("/run/systemd/system", systemd)}
free_front_door ""
printf 'FREED=%s\\n' "$FRONT_DOOR_FREED"
"""
        env = {"PATH": self.bin + ":/usr/bin:/bin", "HOST_STUB_STATE": self.state,
               "HOST_STUB_LOG": self.log}
        r = subprocess.run(["sh", "-c", script], capture_output=True, text=True, env=env, timeout=60)
        self.assertEqual(r.returncode, 0, r.stderr)
        read = lambda path: Path(path).read_text() if os.path.exists(path) else ""
        return r, read(asked), read(journal)

    def test_a_service_that_starts_while_the_question_is_open_is_not_stopped(self):
        caddy = {"addr": "0.0.0.0:443", "owners": [{"name": "caddy", "pid": 500}]}
        after = apache_and(caddy, procs={"500": {"unit": "caddy.service"}},
                           units={"caddy.service": {"FragmentPath": "/usr/lib/systemd/system/caddy.service"}},
                           dpkg={"/usr/lib/systemd/system/caddy.service": "caddy"})
        r, asked, journal = self.run_postinst(apache_and(), after)
        self.assertIn("apache2.service (package apache2), on *:80", asked)
        self.assertNotIn("caddy", asked)
        self.assertEqual(self.stops(), APACHE_STOP)
        self.assertIn("FREED=apache2.service (package apache2) was listening on *:80", r.stdout)
        self.assertNotIn("caddy", r.stdout)
        self.assertIn("carlos-emr: NOT stopped: caddy (pid 500, caddy.service)", r.stderr)
        self.assertIn("not among the services approved", r.stderr)
        self.assertIn("front door: not stopped: caddy (pid 500, caddy.service)", journal)
        self.assertIn("front door: apache2.service (package apache2) was listening", journal)

    def test_an_unchanged_host_stops_exactly_what_was_listed(self):
        r, asked, journal = self.run_postinst(apache_and(), apache_and())
        self.assertEqual(self.stops(), APACHE_STOP)
        self.assertNotIn("NOT stopped", r.stderr)
        self.assertNotIn("not stopped", journal)

    def test_declined_stops_nothing_even_when_the_host_changed(self):
        caddy = {"addr": "0.0.0.0:443", "owners": [{"name": "caddy", "pid": 500}]}
        r, asked, journal = self.run_postinst(
            apache_and(), apache_and(caddy, procs={"500": {"unit": "caddy.service"}}), answer="false")
        self.assertEqual(self.stops(), [])
        self.assertIn("FREED=\n", r.stdout)
        self.assertIn("declined to stop apache2.service", journal)


DRUGREF_POSTINST = ROOT / "debian" / "carlos-emr-drugref.postinst"
README = ROOT / "debian" / "carlos-emr.README.Debian"


def _wait_loop(text):
    """The MariaDB wait loop a postinst runs before provisioning."""
    start = text.index("            while [ \"$(uptime_s)\" -lt \"${deadline}\" ]; do\n                mariadb_probe_rc=0")
    end = text.index("            done\n", start) + len("            done\n")
    return text[start:end]


class TestMariadbWaitStopsAtARefusal(unittest.TestCase):
    """A server that answers and refuses root will not change its mind: the
    beta2 tester waited out two whole minutes (carlos-emr's and DrugRef's)
    for an "Access denied" that was there from the first probe. A server that
    is still starting must still be waited for."""

    def run_loop(self, text, stderr, rc):
        # The probe runs inside $( ... ), a subshell: count probes in a file.
        with tempfile.TemporaryDirectory() as tmp:
            calls = os.path.join(tmp, "calls")
            script = f"""set -e
t=0
uptime_s() {{ echo "$t"; }}
sleep() {{ t=$((t + 2)); }}
timeout() {{ shift; "$@"; }}
mariadb() {{ echo x >> "{calls}"; printf '%s\\n' "{stderr}" >&2; return {rc}; }}
deadline=60
{_wait_loop(text)}
"""
            r = subprocess.run(["sh", "-c", script], capture_output=True, text=True)
            self.assertEqual(r.returncode, 0, r.stderr)
            with open(calls) as fh:
                return len(fh.read().splitlines())

    def check(self, path):
        text = path.read_text()
        for err in ("ERROR 1045 (28000): Access denied for user 'root'@'localhost' (using password: NO)",
                    "ERROR 1698 (28000): Access denied for user 'root'@'localhost'",
                    "ERROR 4151 (HY000): Access denied, this account is locked"):
            with self.subTest(path=path.name, err=err):
                self.assertEqual(self.run_loop(text, err, 1), 1)
        with self.subTest(path=path.name, err="not up yet"):
            starting = "ERROR 2002 (HY000): Can't connect to local server through socket"
            self.assertGreater(self.run_loop(text, starting, 1), 20)
        with self.subTest(path=path.name, err="answers"):
            self.assertEqual(self.run_loop(text, "", 0), 1)

    def test_carlos_emr_postinst(self):
        self.check(POSTINST)

    def test_drugref_postinst(self):
        self.check(DRUGREF_POSTINST)


class TestDrugrefNamesTheCause(unittest.TestCase):

    def run_notice(self, helper_output):
        text = DRUGREF_POSTINST.read_text()
        start = text.index('            DB_CAUSE=""\n')
        end = text.index("            echo \"carlos-emr-drugref: WARNING: The DrugRef database was NOT")
        with tempfile.TemporaryDirectory() as tmp:
            helper = Path(tmp, "helper")
            helper.write_text("#!/bin/sh\nprintf '%s\\n' " + json.dumps(helper_output) + "\n")
            helper.chmod(0o755)
            block = text[start:end].replace("/usr/lib/carlos-emr/carlos-emr-host-conflicts", str(helper))
            r = subprocess.run(["sh", "-c", "set -e\n" + block], capture_output=True, text=True)
        self.assertEqual(r.returncode, 0, r.stderr)
        return r.stderr

    def test_the_helpers_cause_replaces_did_not_answer(self):
        err = self.run_notice("cause: MariaDB is running, but its root@localhost account was given a password")
        self.assertIn("root could not use MariaDB: MariaDB is running, but its root@localhost", err)
        self.assertNotIn("did not answer", err)

    def test_no_cause_keeps_the_timeout_message(self):
        self.assertIn("did not answer within 60 seconds", self.run_notice(""))


class TestRootAccessDocumentation(unittest.TestCase):

    def test_readme_restores_the_distribution_default_not_a_password(self):
        text = README.read_text()
        section = text[text.index("MariaDB root access."):text.index("The schema is managed with Flyway.")]
        self.assertIn("IDENTIFIED VIA unix_socket\n             OR mysql_native_password USING 'invalid';", section)
        self.assertNotIn("USING PASSWORD(", section)
        self.assertIn("/root/.my.cnf", section)
        self.assertIn("--skip-grant-tables --skip-networking", section)


class TestCompatSymlinkWording(unittest.TestCase):
    """The existing store's layout cannot establish why its compat link is absent."""

    def run_heal(self, old_version):
        text = POSTINST.read_text()
        start = text.index('            elif [ -d "${STATE}/CarlosDocument" ] && [ ! -e "${STATE}/OscarDocument" ]; then')
        # Lift the branch as a standalone if, including its closing fi.
        end = text.index("\n            fi\n", start) + len("\n            fi\n")
        block = text[start + len("            el"):end]
        with tempfile.TemporaryDirectory() as tmp:
            os.mkdir(os.path.join(tmp, "CarlosDocument"))
            r = subprocess.run(["sh", "-c", f'set -- configure {old_version}\nSTATE="{tmp}"\n' + block],
                               capture_output=True, text=True)
            linked = os.path.islink(os.path.join(tmp, "OscarDocument"))
        self.assertEqual(r.returncode, 0, r.stderr)
        self.assertTrue(linked)
        return r.stdout

    def test_reinstall_after_purge_is_not_called_an_interrupted_rename(self):
        out = self.run_heal("")
        self.assertIn("compat symlink for the existing document store", out)
        self.assertNotIn("interrupted", out)

    def test_normal_upgrades_are_not_called_interrupted_renames(self):
        for old_version in ("2026.08.0~beta1", "2026.08.0~beta5"):
            with self.subTest(old_version=old_version):
                out = self.run_heal(old_version)
                self.assertIn("compat symlink for the existing document store", out)
                self.assertNotIn("interrupted", out)


if __name__ == "__main__":
    unittest.main()
