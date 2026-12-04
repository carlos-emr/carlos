# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""install_kit.py against a fake machine: every file it writes lands in a temporary folder standing for `/`, and every
command, Ollama answer and user lookup is recorded and answered by the fake. Nothing here needs root or a network.

The real install, uninstall and reinstall are proven in a disposable Ubuntu 24.04 VM with the small stand-in model
(design §6); these tests pin what the install decides and writes, and every refusal.

Run: python3 -m unittest discover -s tools/clinic-ai-kit/tests -v
"""
import hashlib
import io
import json
import os
from pathlib import Path
import shutil
import signal
import subprocess
import sys
import tempfile
import unittest

KIT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(KIT))
import install_kit as ik  # noqa: E402

# A FAKE self-signed certificate (its key was discarded when it was made, 4 Dec 2026). It stands for CARLOS's.
FAKE_CARLOS_CERTIFICATE = """-----BEGIN CERTIFICATE-----
MIIBmjCCAT+gAwIBAgIUSAAvw4zA774h5aITcwk6KSrCJLgwCgYIKoZIzj0EAwIw
IjEgMB4GA1UEAwwXRkFLRSBDQVJMT1MgdGVzdCBjbGllbnQwHhcNMjYxMjA0MjA0
OTE2WhcNMzYxMjAxMjA0OTE2WjAiMSAwHgYDVQQDDBdGQUtFIENBUkxPUyB0ZXN0
IGNsaWVudDBZMBMGByqGSM49AgEGCCqGSM49AwEHA0IABDDqD8LzgMRJGpLkQHGb
1m4rdqtFH2Em38V1hMrL6XD1w+h8tv/2SJYqu/MdoVFaGIIpYfGtarAAtBz25j2T
4E+jUzBRMB0GA1UdDgQWBBQBNDLsSr50GXsVgja6fv+A0hkWmDAfBgNVHSMEGDAW
gBQBNDLsSr50GXsVgja6fv+A0hkWmDAPBgNVHRMBAf8EBTADAQH/MAoGCCqGSM49
BAMCA0kAMEYCIQDMlBb4NBgnBaTBTcAL6KG5JryjRWOvnG5H7dntre+c7gIhAMM5
eR5QBb6n6XiwtRxR6FLjW7zjpK5VjmG5o75H9Xxf
-----END CERTIFICATE-----
"""
FAKE_CARLOS_PIN = "2528292ed787864e494d35a91a16c25967b70fca302b4b4ab430f8cff37089db"
COMMIT = "43299ec7ab0eb3c252cfa916478292fa7f470a38"
CODE = "e7990e3d8e46c1dc345587abe22c49e25c30e7159325646c8830013f127f103c"
DIGEST = "a" * 64
OTHER_DIGEST = "b" * 64
RELEASE_BYTES = b"FAKE ollama release archive"
CARLOS_IP, LISTEN = "192.168.10.5", "192.168.10.40"


class FakeHost(ik.Host):
    """`/` is a temporary folder; commands, Ollama and users are answered from the fields below."""

    def __init__(self, root, workspace):
        super().__init__()
        self.root, self.workspace = root, workspace
        self.commands, self.owners = [], {}
        self.uid, self.arch = 0, "x86_64"
        self.users = set()
        self.ollama_version = "0.13.0"
        self.models = {}            # name -> digest the local Ollama lists
        self.pull_digest = DIGEST   # what a pull brings
        self.pull_status = "success"
        self.freeze_answer = (0, "GATEWAY FROZEN: clinic.gateway_code_sha256=" + CODE + "\n")
        self.notes_answer = (0, "GATEWAY NOTES: 1234 committed FAKE notes\n")
        self.check_answer = (0, "Local model verified\n")
        self.active, self.enabled = set(), set()
        self.hardware = [{"id": "ram", "status": "PASS"}]
        self.interfaces = ["127.0.0.1", LISTEN]
        self.downloads = []
        self.pull_window_seen = None
        self.answer = ""

    def ask(self, prompt):
        return self.answer

    def r(self, path):
        return path if path.startswith(self.workspace) else self.root + path

    # Files: real, under the fake root.
    def exists(self, path):
        return super().exists(self.r(path))

    def read(self, path):
        return super().read(self.r(path))

    def write(self, path, text, mode=0o644, owner=None):
        self.owners[path] = owner
        super().write(self.r(path), text, mode, None)

    def makedirs(self, path, mode=0o755, owner=None):
        self.owners[path] = owner
        super().makedirs(self.r(path), mode, None)

    def copy(self, source, target, mode=0o644):
        super().copy(self.r(source), self.r(target), mode)

    def symlink(self, target, link):
        super().symlink(target, self.r(link))

    def remove(self, path):
        super().remove(self.r(path))

    def remove_tree(self, path):
        super().remove_tree(self.r(path))

    def rename(self, source, target):
        super().rename(self.r(source), self.r(target))

    def sha256(self, path):
        return super().sha256(self.r(path))

    def download(self, url, target):
        self.downloads.append(url)
        Path(self.r(target)).write_bytes(RELEASE_BYTES)

    # Everything else: answered.
    def euid(self):
        return self.uid

    def machine(self):
        return self.arch

    def sleep(self, seconds):
        pass

    def now(self):
        return "2026-12-04T21:00:00Z"

    def hardware_items(self, model_path):
        return self.hardware

    def addresses(self):
        return list(self.interfaces)

    def user_exists(self, name):
        return name in self.users

    def run(self, argv, check=True, env=None, timeout=600):
        argv = list(argv)
        self.commands.append(argv)
        code, out = 0, ""
        if argv[0] == "useradd":
            self.users.add(argv[-1])
        elif argv[0] == "userdel":
            self.users.discard(argv[-1])
        elif argv[0] == "shred":
            os.unlink(self.r(argv[-1]))
        elif argv[:2] == ["systemctl", "disable"]:
            names = [a for a in argv[2:] if not a.startswith("--")]
            self.enabled.difference_update(names)
            self.active.difference_update(names)
        elif argv[0] == "tar":
            target = argv[argv.index("-C") + 1]
            os.makedirs(self.r(target) + "/bin", exist_ok=True)
            Path(self.r(target) + "/bin/ollama").write_text("FAKE")
        elif argv[:2] == ["systemctl", "is-active"]:
            code = 0 if argv[-1] in self.active else 3
        elif argv[:2] == ["systemctl", "is-enabled"]:
            code = 0 if argv[-1] in self.enabled else 1
        elif argv[:2] == ["systemctl", "enable"]:
            self.enabled.update(argv[2:])
        elif argv[:2] in (["systemctl", "restart"], ["systemctl", "start"]):
            self.active.update(argv[2:])
            if ik.OLLAMA_UNIT in argv[2:] and self.pull_window_seen is None and self.exists(ik.PULL_DROP_IN):
                self.pull_window_seen = True
        elif argv[0] == "/usr/bin/python3" and "gateway" in argv:
            code, out = self.freeze_answer
        elif argv[0] == "runuser" and "-c" in argv:
            code, out = self.notes_answer
        elif argv[0] == "runuser":
            code, out = self.check_answer
        if check and code != 0:
            raise ik.Refused("%s failed (exit %d): %s" % (" ".join(argv[:3]), code, out))
        return code, out

    def http(self, method, path, body=None, timeout=30):
        if path == "/api/version":
            return {"version": self.ollama_version}
        if path == "/api/tags":
            return {"models": [{"name": n, "model": n, "digest": d} for n, d in self.models.items()]}
        if path == "/api/pull":
            if self.pull_status == "success":
                self.models[body["model"]] = self.pull_digest
            return {"status": self.pull_status}
        if path == "/api/delete":
            self.models.pop(body["model"], None)
            return {}
        raise AssertionError(path)


def pins(**changes):
    value = {"gateway": {"commit": COMMIT, "code_sha256": CODE},
             "freeze": {"path": "tools/freeze.json", "sha256": None},
             "ollama": {"version": "0.13.0", "releases": {"amd64": {
                 "file": "ollama-linux-amd64.tgz", "sha256": hashlib.sha256(RELEASE_BYTES).hexdigest(),
                 "url": "https://example.invalid/ollama-linux-amd64.tgz"}}},
             "model": {"name": "qwen3.5:35b", "digest": DIGEST}, "seed": 1234}
    value.update(changes)
    return value


class Box(unittest.TestCase):
    """A fresh fake machine, a fake repository (the gateway, its resources, the freeze) and a fake kit."""

    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        base = Path(self.temp.name)
        self.root, self.repo = base / "root", base / "repo"
        self.root.mkdir()
        for folder in ("etc/systemd/system", "opt", "var/lib", "var/log", "run/systemd/system", "usr/share"):
            (self.root / folder).mkdir(parents=True)  # what every Ubuntu 24.04 machine already has
        gateway =self.repo / ik.GATEWAY_RELATIVE
        (gateway / "tests").mkdir(parents=True)
        for name in ("openrouter_agent.py", "local_mode.py", "prompt.txt", "output-schema.json", "README.md"):
            (gateway / name).write_text("FAKE " + name)
        (gateway / "tests" / "test_x.py").write_text("not copied")
        resources = self.repo / ik.RESOURCES_RELATIVE
        resources.mkdir(parents=True)
        for name in ik.RESOURCES:
            (resources / name).write_text("FAKE " + name)
        (self.repo / ik.SEED_RELATIVE).parent.mkdir(parents=True)
        (self.repo / ik.SEED_RELATIVE).write_text("FAKE seed")
        self.freeze_text = json.dumps({"gateway_identity": {"code_sha256": CODE}})
        (self.repo / "tools" / "freeze.json").write_text(self.freeze_text)
        self.kit = self.repo / "tools" / "clinic-ai-kit"
        self.kit.mkdir()
        (self.kit / "install_kit.py").write_text("FAKE kit file")
        (self.kit / "downloads").mkdir()
        (self.kit / "downloads" / "ollama-linux-amd64.tgz").write_bytes(RELEASE_BYTES)
        self.write_sums()
        self.host = FakeHost(str(self.root), self.temp.name)
        self.lines = []

    def write_sums(self):
        (self.kit / ik.SUMS).write_text("\n".join(ik.kit_sum_lines(str(self.kit))) + "\n")

    def pins(self, **changes):
        value = pins(**changes)
        if value["freeze"]["sha256"] is None:
            value["freeze"] = dict(value["freeze"], sha256=hashlib.sha256(self.freeze_text.encode()).hexdigest())
        return value

    def installer(self, **changes):
        return ik.Installer(self.host, self.pins(**changes), kit=str(self.kit), repo=str(self.repo),
                            say=self.lines.append)

    def install(self, **changes):
        return self.installer(**changes).install(CARLOS_IP, LISTEN)

    def refused(self, call, text):
        with self.assertRaises(ik.Refused) as caught:
            call()
        self.assertIn(text, str(caught.exception))
        return caught.exception

    def file(self, path):
        return (self.root / path.lstrip("/")).read_text()


class FreshInstall(Box):
    def test_a_fresh_box_gets_every_part_and_the_gateway_stays_off(self):
        code = self.install()
        self.assertEqual(code, CODE)
        self.assertTrue(self.lines[-1].startswith("INSTALLED: the gateway stays off until the keys exist"))
        self.assertEqual(self.host.users, {"ollama", "carlos-ai"})
        self.assertIn(ik.OLLAMA_UNIT, self.host.enabled)
        self.assertNotIn(ik.GATEWAY_UNIT, self.host.enabled)
        self.assertNotIn(ik.GATEWAY_UNIT, self.host.active)
        self.assertEqual(self.host.models, {"qwen3.5:35b": DIGEST})
        self.assertEqual(os.readlink(self.root / "opt/carlos-clinic-ai/current"), COMMIT[:12])

    def test_the_gateway_is_copied_in_the_repository_layout_without_its_subfolders(self):
        self.install()
        installed = self.root / ("opt/carlos-clinic-ai/%s" % COMMIT[:12])
        gateway = installed / ik.GATEWAY_RELATIVE
        self.assertEqual(sorted(os.listdir(gateway)),
                         ["README.md", "local_mode.py", "openrouter_agent.py", "output-schema.json", "prompt.txt"])
        self.assertEqual(sorted(os.listdir(installed / ik.RESOURCES_RELATIVE)), sorted(ik.RESOURCES))
        freeze_call = next(c for c in self.host.commands if c[0] == "/usr/bin/python3")
        self.assertEqual(freeze_call[1:3], ["-I", "-B"])
        # Checked in its staging folder, before it replaces anything.
        self.assertEqual(freeze_call[-1], "/opt/carlos-clinic-ai/%s.kit-new/%s" % (COMMIT[:12], ik.GATEWAY_RELATIVE))
        self.assertFalse((self.root / ("opt/carlos-clinic-ai/%s.kit-new" % COMMIT[:12])).exists())

    def test_the_synthetic_seed_the_gateway_parses_at_start_is_installed_and_read_as_the_gateway_user(self):
        self.install()
        installed = self.root / ("opt/carlos-clinic-ai/%s" % COMMIT[:12])
        self.assertEqual((installed / ik.SEED_RELATIVE).read_text(), "FAKE seed")
        notes_call = next(c for c in self.host.commands if c[0] == "runuser" and "-c" in c)
        self.assertEqual(notes_call[:7], ["runuser", "-u", "carlos-ai", "--", "/usr/bin/python3", "-I", "-B"])
        self.assertEqual(notes_call[-1], "/opt/carlos-clinic-ai/%s.kit-new/%s" % (COMMIT[:12], ik.GATEWAY_RELATIVE))

    def test_a_gateway_that_cannot_read_its_notes_is_not_installed_and_the_working_one_stays(self):
        self.install()
        self.host.notes_answer = (1, "FileNotFoundError: patients.sql")
        self.refused(self.install, "could not read its committed FAKE notes")
        self.assertFalse((self.root / ("opt/carlos-clinic-ai/%s.kit-new" % COMMIT[:12])).exists())
        self.assertEqual(os.readlink(self.root / "opt/carlos-clinic-ai/current"), COMMIT[:12])
        self.host.notes_answer = (0, "")
        self.refused(self.install, "could not read its committed FAKE notes")

    def test_the_config_says_what_the_pilot_runs_and_holds_no_key(self):
        self.install()
        config = json.loads(self.file(ik.CONFIG))
        self.assertEqual((config["prescreen"], config["prescreen_fence"]), (True, False))
        self.assertEqual((config["model"], config["ollama_digest"], config["seed"]), ("qwen3.5:35b", DIGEST, 1234))
        self.assertEqual((config["listen_address"], config["port"], config["ollama_url"]),
                         (LISTEN, 11437, "http://127.0.0.1:11434"))
        self.assertNotIn("api_key", config)
        self.assertNotIn("client_certificate_sha256", config, "the pin is set by --enable, from CARLOS's certificate")
        self.assertEqual(os.stat(self.root / ik.CONFIG.lstrip("/")).st_mode & 0o777, 0o600)
        self.assertEqual(self.host.owners[ik.CONFIG], "carlos-ai")
        self.assertEqual(self.host.owners[ik.ETC], "carlos-ai")

    def test_the_units_and_the_firewall_name_the_carlos_host_and_nothing_else(self):
        self.install()
        gateway = self.file(ik.UNIT_DIR + "/" + ik.GATEWAY_UNIT)
        self.assertIn("IPAddressDeny=any\nIPAddressAllow=localhost 192.168.10.5\n", gateway)
        self.assertIn("User=carlos-ai", gateway)
        self.assertIn("ExecStartPre=/usr/bin/python3 -E -s -B /opt/carlos-clinic-ai/current/", gateway)
        self.assertNotIn("python3 -I", gateway, "-I would leave the gateway's own folder off sys.path")
        ollama = self.file(ik.UNIT_DIR + "/" + ik.OLLAMA_UNIT)
        for line in ("OLLAMA_HOST=127.0.0.1:11434", "OLLAMA_NO_CLOUD=1", "OLLAMA_NUM_PARALLEL=1",
                     "OLLAMA_MAX_LOADED_MODELS=1", "OLLAMA_MAX_QUEUE=1", "IPAddressDeny=any",
                     "/opt/carlos-clinic-ai/ollama/0.13.0/bin/ollama serve"):
            self.assertIn(line, ollama)
        self.assertIn("Environment=HOME=/var/lib/carlos-clinic-ai/ollama\n"
                      "Environment=OLLAMA_MODELS=/var/lib/carlos-clinic-ai/ollama/models\n", ollama)
        self.assertIn("\nReadWritePaths=/var/lib/carlos-clinic-ai/ollama\n", ollama)
        self.assertNotIn("/usr/share/ollama", ollama, "a clinic Ollama's store is never the kit's")
        # The gateway user owns /etc/carlos-clinic-ai, so the rules root loads at boot must not live there.
        self.assertFalse(ik.FIREWALL_RULES.startswith(ik.ETC + "/"))
        self.assertIsNone(self.host.owners[ik.FIREWALL_RULES])
        self.assertIn("ExecStart=/usr/sbin/nft -f %s\n" % ik.FIREWALL_RULES,
                      self.file(ik.UNIT_DIR + "/" + ik.FIREWALL_UNIT))
        rules = self.file(ik.FIREWALL_RULES)
        self.assertIn("tcp dport 11437 ip saddr 192.168.10.5 accept\n        tcp dport 11437 drop", rules)
        self.assertIn('tcp dport 11434 iifname != "lo" drop', rules)

    def test_an_ipv6_carlos_host_gets_an_ip6_rule(self):
        self.assertIn("tcp dport 11437 ip6 saddr fd00::5 accept", ik.firewall_rules("fd00::5"))

    def test_the_pull_opens_the_ollama_network_only_while_it_runs(self):
        self.install()
        self.assertTrue(self.host.pull_window_seen, "Ollama must restart with the pull window open")
        self.assertFalse((self.root / ik.PULL_DROP_IN.lstrip("/")).exists(), "the window must be closed after")
        restarts = [c for c in self.host.commands if c[:2] == ["systemctl", "restart"] and ik.OLLAMA_UNIT in c]
        self.assertGreaterEqual(len(restarts), 3)

    def test_the_record_keeps_versions_digests_and_unit_hashes(self):
        self.install()
        record = json.loads(self.file(ik.RECORD))
        self.assertEqual((record["gateway"]["code_sha256"], record["model"]["digest"], record["ollama"]["version"]),
                         (CODE, DIGEST, "0.13.0"))
        self.assertFalse(record["gateway_enabled"])
        unit = self.file(ik.UNIT_DIR + "/" + ik.GATEWAY_UNIT)
        self.assertEqual(record["units_sha256"][ik.GATEWAY_UNIT], hashlib.sha256(unit.encode()).hexdigest())

    def test_the_release_is_downloaded_when_the_kit_lacks_it_and_still_checked(self):
        os.unlink(self.kit / "downloads" / "ollama-linux-amd64.tgz")
        self.write_sums()
        self.install()
        self.assertEqual(self.host.downloads, ["https://example.invalid/ollama-linux-amd64.tgz"])


class ReRun(Box):
    def test_a_second_run_repairs_without_fetching_again_and_keeps_the_pin(self):
        self.install()
        config = json.loads(self.file(ik.CONFIG))
        config["client_certificate_sha256"] = FAKE_CARLOS_PIN
        (self.root / ik.CONFIG.lstrip("/")).write_text(json.dumps(config))
        self.host.enabled.add(ik.GATEWAY_UNIT)
        (self.root / (ik.UNIT_DIR + "/" + ik.GATEWAY_UNIT).lstrip("/")).write_text("tampered")
        before = len(self.host.commands)
        self.install()
        later = self.host.commands[before:]
        self.assertFalse([c for c in later if c[0] == "tar"], "the pinned release is already in place")
        self.assertNotIn("/api/pull", str(later))
        self.assertEqual(json.loads(self.file(ik.CONFIG))["client_certificate_sha256"], FAKE_CARLOS_PIN)
        self.assertIn("IPAddressAllow=localhost 192.168.10.5", self.file(ik.UNIT_DIR + "/" + ik.GATEWAY_UNIT))
        self.assertIn(["systemctl", "restart", ik.GATEWAY_UNIT], later)
        self.assertTrue(self.lines[-1].startswith("INSTALLED: checked and repaired"))


class Refusals(Box):
    def test_not_root(self):
        self.host.uid = 1000
        self.refused(self.install, "sudo")

    def test_addresses(self):
        installer = self.installer()
        self.refused(lambda: installer.install(CARLOS_IP, "203.0.113.9"), "not a private clinic address")
        self.refused(lambda: installer.install(CARLOS_IP, "ai-box.local"), "not a name")
        self.refused(lambda: installer.install(LISTEN, LISTEN), "the same address")
        self.refused(lambda: installer.install(CARLOS_IP, "192.168.10.41"), "not on any interface")

    def test_a_damaged_or_extended_kit(self):
        (self.kit / "install_kit.py").write_text("changed")
        self.refused(self.install, "install_kit.py differs from SHA256SUMS")
        self.write_sums()
        (self.kit / "extra.sh").write_text("x")
        self.refused(self.install, "extra.sh is not in SHA256SUMS")

    def test_a_hardware_fail_or_a_stock_ollama(self):
        self.host.hardware = [{"id": "encryption", "status": "FAIL"}]
        self.refused(self.install, "check-hardware.sh fails on: encryption")
        self.host.hardware = []
        self.host.active.add("ollama.service")
        self.refused(self.install, "another Ollama")

    def test_a_release_that_does_not_match_its_pin_or_processor(self):
        (self.kit / "downloads" / "ollama-linux-amd64.tgz").write_bytes(b"tampered")
        self.write_sums()
        self.refused(self.install, "does not match its pinned sha256")
        self.host.arch = "riscv64"
        self.refused(self.install, "no Ollama release for this processor")

    def test_an_ollama_of_another_version(self):
        self.host.ollama_version = "0.12.9"
        self.refused(self.install, "reports version 0.12.9, not the pinned 0.13.0")

    def test_a_pulled_model_with_another_digest_is_removed_again(self):
        self.host.pull_digest = OTHER_DIGEST
        self.refused(self.install, "not the pinned aaaaaaaaaaaa; it was removed again")
        self.assertEqual(self.host.models, {})
        self.assertFalse((self.root / ik.PULL_DROP_IN.lstrip("/")).exists())

    def test_a_failed_pull_still_closes_the_window(self):
        self.host.pull_status = "error"
        self.refused(self.install, "pull did not succeed")
        self.assertFalse((self.root / ik.PULL_DROP_IN.lstrip("/")).exists())

    def test_a_model_already_there_with_another_digest_is_removed(self):
        self.host.models["qwen3.5:35b"] = OTHER_DIGEST
        self.refused(self.install, "had another digest")
        self.assertEqual(self.host.models, {})

    def test_the_freeze_must_be_the_pinned_file_and_name_the_pinned_gateway(self):
        changed = self.pins()
        changed["freeze"]["sha256"] = "c" * 64
        installer = ik.Installer(self.host, changed, kit=str(self.kit), repo=str(self.repo), say=self.lines.append)
        self.refused(lambda: installer.install(CARLOS_IP, LISTEN), "not the pinned one")
        self.refused(lambda: self.install(gateway={"commit": COMMIT, "code_sha256": "d" * 64}),
                     "not the one pins.json names")

    def test_a_freeze_bound_to_another_local_model(self):
        self.freeze_text = json.dumps({"gateway_identity": {"code_sha256": CODE},
                                       "local_confirmation": {"digest": OTHER_DIGEST, "seed": 1234}})
        (self.repo / "tools" / "freeze.json").write_text(self.freeze_text)
        self.refused(self.install, "local digest differs")

    def test_a_moved_gateway_is_refused_and_current_is_not_switched(self):
        self.host.freeze_answer = (1, "gateway extra.py: added since the freeze\nMOVED: 1 thing(s)\n")
        self.refused(self.install, "not the frozen one: gateway extra.py: added")
        self.assertFalse((self.root / "opt/carlos-clinic-ai/current").exists())

    def test_a_check_that_exits_zero_without_saying_frozen_is_not_trusted(self):
        self.host.freeze_answer = (0, "usage: freeze_v2.py [-h] {write,verify,sha,gateway}\n")
        self.refused(self.install, "not the frozen one")

    def test_a_refused_re_run_leaves_the_working_gateway_in_place(self):
        self.install()
        installed = self.root / ("opt/carlos-clinic-ai/%s" % COMMIT[:12]) / ik.GATEWAY_RELATIVE / "openrouter_agent.py"
        (self.repo / ik.GATEWAY_RELATIVE / "openrouter_agent.py").write_text("moved in the kit's copy")
        self.host.freeze_answer = (1, "gateway openrouter_agent.py: changed\nMOVED: 1 thing(s)\n")
        self.refused(self.install, "not the frozen one")
        self.assertEqual(installed.read_text(), "FAKE openrouter_agent.py")
        self.assertEqual(os.readlink(self.root / "opt/carlos-clinic-ai/current"), COMMIT[:12])
        self.assertFalse((self.root / ("opt/carlos-clinic-ai/%s.kit-new" % COMMIT[:12])).exists())


class Enable(Box):
    def ready(self):
        self.install()
        for path in (ik.SERVER_KEY, ik.SERVER_CERTIFICATE):
            (self.root / path.lstrip("/")).write_text("made by the IT person")
        self.cert = Path(self.temp.name) / "carlos.crt"
        self.cert.write_text(FAKE_CARLOS_CERTIFICATE)
        return self.installer()

    def test_enable_pins_the_certificate_checks_and_starts(self):
        installer = self.ready()
        installer.enable(str(self.cert))
        config = json.loads(self.file(ik.CONFIG))
        self.assertEqual(config["client_certificate_sha256"], FAKE_CARLOS_PIN)
        self.assertEqual(self.file(ik.CLIENT_CERTIFICATE), FAKE_CARLOS_CERTIFICATE)
        check = next(c for c in self.host.commands if c[0] == "runuser" and "check" in c)
        self.assertEqual(check[:3], ["runuser", "-u", "carlos-ai"])
        self.assertEqual(check[-3:], ["check", "--config", ik.CONFIG])
        self.assertIn(ik.GATEWAY_UNIT, self.host.enabled)
        record = json.loads(self.file(ik.RECORD))
        self.assertEqual((record["gateway_enabled"], record["carlos_certificate_sha256"]), (True, FAKE_CARLOS_PIN))
        self.assertTrue(self.lines[-1].startswith("ENABLED: the gateway serves 192.168.10.40:11437"))

    def test_the_pin_is_the_gateways_own_rule(self):
        self.assertEqual(ik.certificate_pin(FAKE_CARLOS_CERTIFICATE), FAKE_CARLOS_PIN)
        self.refused(lambda: ik.certificate_pin(FAKE_CARLOS_CERTIFICATE * 2), "exactly one certificate")
        self.refused(lambda: ik.certificate_pin("-----BEGIN CERTIFICATE-----\nnot base64\n-----END CERTIFICATE-----\n"),
                     "not a PEM certificate")

    def test_enable_refuses_before_the_install_or_the_keys(self):
        self.refused(lambda: self.installer().enable(None), "has not run")
        self.install()
        self.refused(lambda: self.installer().enable(None), "this machine's key is not at")

    def test_a_failed_check_starts_nothing(self):
        installer = self.ready()
        self.host.check_answer = (1, "client_certificate does not match")
        self.refused(lambda: installer.enable(str(self.cert)), "the gateway's own check refused")
        self.assertNotIn(ik.GATEWAY_UNIT, self.host.enabled)

    def test_an_api_key_in_the_config_is_refused(self):
        installer = self.ready()
        config = json.loads(self.file(ik.CONFIG))
        config["api_key"] = "FAKE"
        (self.root / ik.CONFIG.lstrip("/")).write_text(json.dumps(config))
        self.refused(lambda: installer.enable(str(self.cert)), "api_key")


# The FAKE certificate's public key, and its SPKI sha256 as `openssl pkey -pubin -outform DER | sha256sum` printed it.
FAKE_PUBLIC_KEY = """-----BEGIN PUBLIC KEY-----
MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEMOoPwvOAxEkakuRAcZvWbit2q0Uf
YSbfxXWEysvpcPXD6Hy2//ZIliq78x2hUVoYgilh8a1qsAC0HPbmPZPgTw==
-----END PUBLIC KEY-----
"""
FAKE_SPKI_PIN = "980250f61fd49ed256d22f4e59fd7a771128c9091eb988a6bc9c0ba487c2648d"


class MakeKey(Box):
    """keys-ai-machine.sh: runbook step 1 on the installed paths. openssl is answered by the fake."""

    def setUp(self):
        super().setUp()
        self.key_owner = ("carlos-ai", 0o600)
        original = self.host.run

        def run(argv, check=True, env=None, timeout=600):
            argv = list(argv)
            if argv[:4] == ["runuser", "-u", "carlos-ai", "--"] and argv[4] == "openssl":
                self.host.commands.append(argv)
                for flag in ("-keyout", "-out"):
                    Path(self.host.r(argv[argv.index(flag) + 1])).write_text("FAKE " + flag)
                return 0, ""
            if argv[:2] == ["openssl", "pkey"]:
                return 0, FAKE_PUBLIC_KEY
            if argv[:2] == ["openssl", "x509"]:
                return 0, "notAfter=Dec  4 21:00:00 2028 GMT\n"
            return original(argv, check, env, timeout)
        self.host.run = run
        self.host.owner_and_mode = lambda path: self.key_owner

    def test_the_key_is_made_by_the_gateway_user_for_the_recorded_address_and_pinned(self):
        self.install()
        pin = ik.make_key(self.host, self.lines.append)
        self.assertEqual(pin, FAKE_SPKI_PIN)
        made = next(c for c in self.host.commands if c[:2] == ["runuser", "-u"] and "req" in c)
        self.assertIn("subjectAltName=IP:%s" % LISTEN, made)
        self.assertEqual(made[made.index("-keyout") + 1], ik.SERVER_KEY)
        self.assertIn(["chmod", "600", ik.SERVER_KEY], self.host.commands)
        record = json.loads(self.file(ik.RECORD))
        self.assertEqual((record["server_key_spki_sha256"], record["server_certificate_expiry"]),
                         (FAKE_SPKI_PIN, "Dec  4 21:00:00 2028 GMT"))
        self.assertIn("  server pin:          " + FAKE_SPKI_PIN, self.lines)

    def test_a_key_is_never_overwritten(self):
        self.install()
        ik.make_key(self.host, self.lines.append)
        self.refused(lambda: ik.make_key(self.host, self.lines.append), "never overwritten")

    def test_a_key_that_is_not_the_gateway_users_alone_stops_everything(self):
        self.install()
        self.key_owner = ("root", 0o644)
        self.refused(lambda: ik.make_key(self.host, self.lines.append), "stop and call Ben")

    def test_before_the_install_or_without_root(self):
        self.refused(lambda: ik.make_key(self.host, self.lines.append), "has not run")
        self.host.uid = 1000
        self.refused(lambda: ik.make_key(self.host, self.lines.append), "sudo")

    def test_the_pin_is_the_spki_sha256(self):
        self.assertEqual(ik.spki_pin(FAKE_PUBLIC_KEY), FAKE_SPKI_PIN)
        self.refused(lambda: ik.spki_pin("not a key"), "did not print a public key")


class Uninstall(Box):
    def installed_and_enabled(self):
        self.install()
        for path in (ik.SERVER_KEY, ik.SERVER_CERTIFICATE):
            (self.root / path.lstrip("/")).write_text("made by the IT person")
        cert = Path(self.temp.name) / "carlos.crt"
        cert.write_text(FAKE_CARLOS_CERTIFICATE)
        self.installer().enable(str(cert))
        (self.root / ik.OLLAMA_MODELS.lstrip("/") / "blobs").mkdir(parents=True, exist_ok=True)

    def uninstall(self, destroy_keys=False):
        ik.uninstall(self.host, self.lines.append, destroy_keys)

    def test_it_removes_what_the_install_made_and_keeps_the_record_and_the_keys(self):
        self.installed_and_enabled()
        self.uninstall()
        self.assertEqual(self.host.models, {})
        self.assertIn(["systemctl", "disable", "--now", ik.GATEWAY_UNIT, ik.OLLAMA_UNIT, ik.FIREWALL_UNIT],
                      self.host.commands)
        self.assertIn(["nft", "delete", "table", "inet", "carlos_clinic_ai"], self.host.commands)
        for name in (ik.GATEWAY_UNIT, ik.OLLAMA_UNIT, ik.FIREWALL_UNIT):
            self.assertFalse((self.root / "etc/systemd/system" / name).exists(), name)
        self.assertFalse((self.root / "opt/carlos-clinic-ai").exists())
        self.assertFalse((self.root / ik.OLLAMA_HOME.lstrip("/")).exists())
        self.assertTrue((self.root / ik.RECORD.lstrip("/")).exists(), "the record beside the store is kept")
        self.assertNotIn("ollama", self.host.users, "the kit created it, so it goes")
        self.assertIn("carlos-ai", self.host.users, "it owns the kept keys")
        self.assertTrue((self.root / ik.SERVER_KEY.lstrip("/")).exists())
        record = json.loads(self.file(ik.RECORD))
        self.assertEqual((record["uninstalled_at"], record["keys_destroyed"], record["gateway_enabled"]),
                         ("2026-12-04T21:00:00Z", False, False))
        self.assertTrue(self.lines[-1].startswith("UNINSTALLED:"))

    def test_a_second_install_after_uninstall_succeeds_and_keeps_the_pin(self):
        self.installed_and_enabled()
        self.uninstall()
        self.install()
        self.assertTrue(self.lines[-1].startswith("INSTALLED: the gateway stays off"))
        self.assertEqual(json.loads(self.file(ik.CONFIG))["client_certificate_sha256"], FAKE_CARLOS_PIN)
        self.assertEqual(json.loads(self.file(ik.RECORD))["created_users"], ["carlos-ai", "ollama"])

    def test_an_ollama_user_that_was_there_before_is_left_alone(self):
        self.host.users.add("ollama")
        self.installed_and_enabled()
        self.uninstall()
        self.assertIn("ollama", self.host.users)
        self.assertNotIn(["userdel", "--remove", "ollama"], self.host.commands)

    def test_destroying_the_keys_needs_the_typed_words_and_otherwise_removes_nothing(self):
        self.installed_and_enabled()
        self.host.answer = "yes"
        self.refused(lambda: self.uninstall(destroy_keys=True), "confirmation did not match")
        self.assertTrue((self.root / "opt/carlos-clinic-ai").exists())
        self.assertEqual(self.host.models, {"qwen3.5:35b": DIGEST})
        self.host.answer = ik.DESTROY_WORDS
        self.uninstall(destroy_keys=True)
        shredded = [c[-1] for c in self.host.commands if c[0] == "shred"]
        self.assertEqual(shredded, [ik.SERVER_KEY, ik.SERVER_CERTIFICATE, ik.CLIENT_CERTIFICATE, ik.CONFIG])
        self.assertFalse((self.root / "etc/carlos-clinic-ai").exists())
        self.assertNotIn("carlos-ai", self.host.users)
        self.assertTrue(json.loads(self.file(ik.RECORD))["keys_destroyed"])

    def test_not_root_and_mixed_options_are_refused(self):
        self.host.uid = 1000
        self.refused(self.uninstall, "sudo")
        out = io.StringIO()
        self.assertEqual(ik.main(["--destroy-keys"], host=self.host, out=out), 1)
        self.assertIn("uninstall.sh only", out.getvalue())
        out = io.StringIO()
        self.assertEqual(ik.main(["--uninstall", "--listen", LISTEN], host=self.host, out=out), 1)
        self.assertIn("no install options", out.getvalue())


def drop_in(box):
    return box.root / ik.PULL_DROP_IN.lstrip("/")


class PullWindowNeverStaysOpen(Box):
    """A pull window a killed run left open is closed by the next run, and a SIGHUP or SIGTERM mid-pull closes it."""

    def leave_window_open(self):
        drop_in(self).parent.mkdir(parents=True, exist_ok=True)
        drop_in(self).write_text(ik.PULL_WINDOW)

    def test_a_rerun_with_the_model_already_present_closes_a_window_left_open(self):
        self.install()
        self.leave_window_open()
        self.host.commands.clear()
        self.install()
        self.assertFalse(drop_in(self).exists())
        self.assertIn("   closed a model-pull window an earlier run left open: the local Ollama has no outbound "
                      "internet again", self.lines)
        self.assertTrue(self.lines[-1].startswith("INSTALLED:"))
        first_reload = self.host.commands.index(["systemctl", "daemon-reload"])
        self.assertLess(first_reload, self.host.commands.index(["systemctl", "daemon-reload"], first_reload + 1),
                        "closed before services() reloads and restarts Ollama")

    def test_a_refused_rerun_still_closes_it_first(self):
        self.install()
        self.leave_window_open()
        self.host.active.add(ik.OLLAMA_UNIT)
        self.host.ollama_version = "0.12.9"   # the re-run is refused later, at services()
        self.host.commands.clear()
        self.refused(self.install, "not the pinned 0.13.0")
        self.assertFalse(drop_in(self).exists())
        self.assertEqual(self.host.commands[:2], [["systemctl", "daemon-reload"],
                                                  ["systemctl", "is-active", "--quiet", ik.OLLAMA_UNIT]])
        self.assertEqual(self.host.commands[2], ["systemctl", "restart", ik.OLLAMA_UNIT])

    def test_enable_closes_it_too(self):
        self.install()
        for path in (ik.SERVER_KEY, ik.SERVER_CERTIFICATE):
            (self.root / path.lstrip("/")).write_text("made by the IT person")
        cert = Path(self.temp.name) / "carlos.crt"
        cert.write_text(FAKE_CARLOS_CERTIFICATE)
        self.leave_window_open()
        self.installer().enable(str(cert))
        self.assertFalse(drop_in(self).exists())

    def test_a_sighup_mid_pull_closes_the_window_and_later_signals_cannot_interrupt_that(self):
        replaced = ik.stop_on_signals()
        self.addCleanup(lambda: [signal.signal(number, handler) for number, handler in replaced.items()])
        original = self.host.http

        def http(method, path, body=None, timeout=30):
            if path == "/api/pull":
                self.assertTrue(drop_in(self).exists())
                signal.raise_signal(signal.SIGHUP)   # the ssh session drops while the pull runs
            return original(method, path, body, timeout)
        self.host.http = http
        self.refused(self.install, "stopped by SIGHUP")
        self.assertFalse(drop_in(self).exists())
        self.assertEqual(self.host.commands[-2:], [["systemctl", "daemon-reload"], ["systemctl", "restart", ik.OLLAMA_UNIT]])
        self.assertIs(signal.getsignal(signal.SIGTERM), signal.SIG_IGN)

    def test_a_signal_during_the_closing_waits_until_ollama_has_restarted_without_the_window(self):
        replaced = ik.stop_on_signals()
        self.addCleanup(lambda: [signal.signal(number, handler) for number, handler in replaced.items()])
        original = self.host.run
        state = {"pulled": False, "sent": False}

        def run(argv, check=True, env=None, timeout=600):
            if state["pulled"] and not state["sent"] and argv == ["systemctl", "daemon-reload"]:
                state["sent"] = True
                signal.raise_signal(signal.SIGTERM)   # lands just after the drop-in was removed
            return original(argv, check, env, timeout)
        http = self.host.http

        def pull_then_note(method, path, body=None, timeout=30):
            answer = http(method, path, body, timeout)
            if path == "/api/pull":
                state["pulled"] = True
            return answer
        self.host.run, self.host.http = run, pull_then_note
        self.refused(self.install, "stopped by SIGTERM")
        self.assertTrue(state["sent"])
        self.assertFalse(drop_in(self).exists())
        self.assertEqual(self.host.commands[-2:], [["systemctl", "daemon-reload"], ["systemctl", "restart", ik.OLLAMA_UNIT]],
                         "the restart without the window ran before the signal was acted on")
        self.assertEqual(signal.pthread_sigmask(signal.SIG_BLOCK, []), set(), "nothing left blocked")

    def test_main_puts_the_previous_handlers_back(self):
        before = {number: signal.getsignal(number) for number in ik.STOP_SIGNALS}
        ik.main(["--carlos-ip", CARLOS_IP], host=self.host, out=io.StringIO())
        self.assertEqual({number: signal.getsignal(number) for number in ik.STOP_SIGNALS}, before)


class TheKitsOwnStoreAndUsers(Box):
    def test_a_clinic_ollama_store_is_never_used_or_removed(self):
        clinic = self.root / "usr/share/ollama/.ollama/models/blobs"
        clinic.mkdir(parents=True)
        (clinic / "sha256-clinic").write_text("a clinic's own model")
        self.host.users.add("ollama")
        self.install()
        self.assertEqual((self.host.owners[ik.OLLAMA_HOME], self.host.owners[ik.OLLAMA_MODELS]), ("ollama", "ollama"))
        ik.uninstall(self.host, self.lines.append)
        self.assertTrue((clinic / "sha256-clinic").exists())
        self.assertFalse((self.root / ik.OLLAMA_HOME.lstrip("/")).exists())

    def test_a_same_named_user_made_after_an_uninstall_is_never_deleted(self):
        self.install()
        ik.uninstall(self.host, self.lines.append)
        self.assertEqual(json.loads(self.file(ik.RECORD))["created_users"], ["carlos-ai"])
        self.host.users.add("ollama")        # the clinic installs its own Ollama afterwards
        self.install()
        self.assertEqual(json.loads(self.file(ik.RECORD))["created_users"], ["carlos-ai"])
        ik.uninstall(self.host, self.lines.append)
        self.assertIn("ollama", self.host.users)
        self.assertEqual([c for c in self.host.commands if c[0] == "userdel"], [["userdel", "ollama"]])

    def test_a_listed_user_that_is_gone_is_dropped_on_the_next_install(self):
        self.install()
        self.host.users.discard("ollama")    # removed by hand
        self.host.users.add("ollama-other")
        self.install()                       # makes it again, so it is the kit's again
        self.assertEqual(json.loads(self.file(ik.RECORD))["created_users"], ["carlos-ai", "ollama"])


class ReviewNits(Box):
    def test_the_gateway_commit_must_be_lowercase_hex(self):
        with tempfile.TemporaryDirectory() as folder:
            for commit in (COMMIT.upper(), "../../../tmp/x" + "a" * 26, "g" * 40):
                path = os.path.join(folder, "pins.json")
                Path(path).write_text(json.dumps(pins(gateway={"commit": commit, "code_sha256": CODE})))
                with self.assertRaises(ik.Refused):
                    ik.load_pins(path)

    def test_the_working_gateway_is_set_aside_until_the_checked_one_is_in_place(self):
        self.install()
        stale = self.root / ("opt/carlos-clinic-ai/%s.kit-old" % COMMIT[:12])
        stale.mkdir()                        # left by a run that died between the two renames
        self.host.commands.clear()
        self.install()
        self.assertFalse(stale.exists())
        self.assertEqual(os.readlink(self.root / "opt/carlos-clinic-ai/current"), COMMIT[:12])
        self.assertTrue((self.root / ("opt/carlos-clinic-ai/%s" % COMMIT[:12]) / ik.GATEWAY_RELATIVE).is_dir())

    def test_an_os_error_is_a_refusal_in_the_log_not_a_traceback(self):
        out = io.StringIO()
        code = ik.main(["--carlos-ip", CARLOS_IP, "--listen", LISTEN, "--pins", os.path.join(self.temp.name, "none")],
                       host=self.host, out=out)
        self.assertEqual(code, 1)
        self.assertTrue(out.getvalue().splitlines()[-1].startswith("REFUSED: FileNotFoundError"))

    def test_another_pins_file_is_test_only_and_recorded(self):
        path = os.path.join(self.temp.name, "other-pins.json")
        Path(path).write_text(json.dumps(self.pins()))
        out = io.StringIO()
        self.assertEqual(ik.main(["--pins", path, "--carlos-ip", CARLOS_IP], host=self.host, out=out), 1)
        self.assertTrue(out.getvalue().startswith("WARNING: a TEST-ONLY option is in use"))
        self.install(pins_file={"path": path, "sha256": "0" * 64, "kit_own": False})
        record = json.loads(self.file(ik.RECORD))
        self.assertTrue(record["test_only"])
        self.assertEqual(record["pins_file"]["path"], path)


def gateway_repository():
    """A repository holding the real gateway: this one once the kit sits on the AI chain, or the one beside
    CARLOS_EVAL_DOCUMENT_DIR (<repo>/tools/ai-clinical-summary-eval/document). None when neither has it."""
    candidates = [Path(ik.REPO)]
    if os.environ.get("CARLOS_EVAL_DOCUMENT_DIR"):
        candidates.append(Path(os.environ["CARLOS_EVAL_DOCUMENT_DIR"]).resolve().parents[2])
    for repo in candidates:
        if (repo / ik.GATEWAY_RELATIVE / "openrouter_agent.py").is_file() and (repo / ik.SEED_RELATIVE).is_file():
            return repo
    return None


class InstalledLayoutStarts(unittest.TestCase):
    """The real gateway, laid out exactly as the install copies it, finds its notes (NOTES_CHECK, the command install runs).
    Without the seed it does not: the gap a `check`-only test missed."""

    def layout(self, with_seed):
        repo = gateway_repository()
        if repo is None:
            self.skipTest("no repository with the gateway here (set CARLOS_EVAL_DOCUMENT_DIR)")
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        target = Path(temp.name)
        gateway = target / ik.GATEWAY_RELATIVE
        gateway.mkdir(parents=True)
        for path in (repo / ik.GATEWAY_RELATIVE).iterdir():
            if path.is_file() and not path.is_symlink():
                shutil.copyfile(path, gateway / path.name)
        (target / ik.RESOURCES_RELATIVE).mkdir(parents=True)
        for name in ik.RESOURCES:
            shutil.copyfile(repo / ik.RESOURCES_RELATIVE / name, target / ik.RESOURCES_RELATIVE / name)
        if with_seed:
            (target / ik.SEED_RELATIVE).parent.mkdir(parents=True)
            shutil.copyfile(repo / ik.SEED_RELATIVE, target / ik.SEED_RELATIVE)
        return subprocess.run([sys.executable, "-I", "-B", "-c", ik.NOTES_CHECK, str(gateway)],
                              capture_output=True, text=True, timeout=120, cwd=temp.name)

    def test_the_installed_layout_reads_its_notes(self):
        result = self.layout(with_seed=True)
        self.assertEqual(result.returncode, 0, result.stderr[-800:])
        self.assertRegex(result.stdout, r"^GATEWAY NOTES: [1-9][0-9]* committed FAKE notes$")

    def test_without_the_seed_the_gateway_could_not_start(self):
        result = self.layout(with_seed=False)
        self.assertNotEqual(result.returncode, 0)
        self.assertIn("patients.sql", result.stderr)


class Pins(unittest.TestCase):
    def write(self, folder, value):
        path = os.path.join(folder, "pins.json")
        Path(path).write_text(json.dumps(value))
        return path

    def test_an_unfilled_pin_is_named_and_refused(self):
        with tempfile.TemporaryDirectory() as folder:
            for field, change in (("model.digest", {"model": {"name": "qwen3.5:35b", "digest": None}}),
                                  ("model.seed", {"seed": None}), ("ollama.version", {"ollama": {"version": None}}),
                                  ("model.name", {"model": {"name": "qwen3.5:35b-cloud", "digest": DIGEST}})):
                value = pins(freeze={"path": "f.json", "sha256": "e" * 64}, **change)
                with self.assertRaises(ik.Refused) as caught:
                    ik.load_pins(self.write(folder, value))
                self.assertIn(field, str(caught.exception))

    def test_the_shipped_pins_refuse_until_the_pull_only_pin_and_the_freeze_exist(self):
        with self.assertRaises(ik.Refused) as caught:
            ik.load_pins(str(KIT / "pins.json"))
        self.assertIn("freeze.sha256", str(caught.exception))
        shipped = json.loads((KIT / "pins.json").read_text())
        self.assertEqual((shipped["gateway"]["commit"], shipped["gateway"]["code_sha256"]), (COMMIT, CODE))

    def test_the_test_model_replaces_the_model_and_is_marked(self):
        with tempfile.TemporaryDirectory() as folder:
            value = pins(freeze={"path": "f.json", "sha256": "e" * 64}, model={"name": None, "digest": None})
            loaded = ik.load_pins(self.write(folder, value), ("qwen3.5:2b", "f" * 64))
        self.assertEqual(loaded["model"], {"name": "qwen3.5:2b", "digest": "f" * 64, "test_only": True})


class CommandLine(Box):
    def test_usage_refusals_and_the_test_only_warning(self):
        for argv, text in ((["--carlos-ip", CARLOS_IP], "give --carlos-ip"),
                           (["--enable", "--listen", LISTEN], "--enable takes no")):
            out = io.StringIO()
            path = os.path.join(self.temp.name, "pins.json")
            Path(path).write_text(json.dumps(self.pins()))
            self.assertEqual(ik.main(argv + ["--pins", path, "--test-model", "qwen3.5:2b", "f" * 64],
                                     host=self.host, out=out), 1)
            lines = out.getvalue().splitlines()
            self.assertTrue(lines[0].startswith("WARNING: a TEST-ONLY option"))
            self.assertIn(text, lines[-1])

    def test_the_sums_skip_tests_caches_and_what_the_kit_writes(self):
        for name in ("tests/test_a.py", "__pycache__/x.pyc", "hardware-report.json"):
            target = self.kit / name
            target.parent.mkdir(exist_ok=True)
            target.write_text("x")
        self.assertEqual([line[66:] for line in ik.kit_sum_lines(str(self.kit))],
                         ["downloads/ollama-linux-amd64.tgz", "install_kit.py"])


if __name__ == "__main__":
    unittest.main()
