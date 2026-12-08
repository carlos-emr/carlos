# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""check_hardware.py against recorded command outputs. Nothing here reads the machine the tests run on.

Two sources of outputs:
- fixtures/dev-wsl-capture-20261204/: REAL captures from the CARLOS development container (WSL2, Ubuntu 24.04 image,
  overlay root, no systemd, no `ip`), taken on 4 Dec 2026. It is the kind of machine the check must refuse.
- the GOOD_* strings below: hand-written in the exact formats of util-linux 2.39 `lsblk -J -s`, iproute2 `ip -j`,
  `findmnt -n -o SOURCE`, `nvidia-smi --format=csv,noheader,nounits` and the kernel's /proc files, for a machine that
  passes (no such machine was available to capture).

Run: python3 -m unittest discover -s tools/clinic-ai-kit/tests -v
"""
import io
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

KIT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(KIT))
import check_hardware as hw  # noqa: E402

CAPTURE = KIT / "tests" / "fixtures" / "dev-wsl-capture-20261204"


def captured(name):
    return (CAPTURE / name).read_text(encoding="utf-8")


def captured_command(name):
    """A capture saved as the command's stdout followed by a final `rc=N` line."""
    text = captured(name)
    body, _, last = text.rstrip("\n").rpartition("\n")
    if not last.startswith("rc="):
        body, last = "", text.strip()
    return (int(last[3:]), body + ("\n" if body else ""))


def meminfo(total_kib, swap_total=0, swap_free=0):
    return ("MemTotal:       %d kB\nMemFree:         1000000 kB\nMemAvailable:    2000000 kB\n"
            "SwapTotal:      %d kB\nSwapFree:       %d kB\n" % (total_kib, swap_total, swap_free))


def cpuinfo(physical_cores, threads_per_core=2, flags="fpu sse sse2 avx avx2 fma"):
    blocks, number = [], 0
    for core in range(physical_cores):
        for _ in range(threads_per_core):
            blocks.append("processor\t: %d\nvendor_id\t: GenuineIntel\nphysical id\t: 0\ncore id\t\t: %d\n"
                          "flags\t\t: %s\n" % (number, core, flags))
            number += 1
    return "\n".join(blocks) + "\n"


GOOD_OS_RELEASE = ('PRETTY_NAME="Ubuntu 24.04.1 LTS"\nNAME="Ubuntu"\nVERSION_ID="24.04"\n'
                   'VERSION="24.04.1 LTS (Noble Numbat)"\nID=ubuntu\nID_LIKE=debian\n')
GOOD_PROC_VERSION = "Linux version 6.8.0-49-generic (buildd@lcy02-amd64-103) (x86_64-linux-gnu-gcc-13) #49-Ubuntu SMP\n"
# LVM on LUKS, the Ubuntu installer's "encrypt the disk" layout, as `lsblk -J -s -o NAME,TYPE <lv>` prints it.
LVM_ON_LUKS = json.dumps({"blockdevices": [{"name": "ubuntu--vg-ubuntu--lv", "type": "lvm", "children": [
    {"name": "dm_crypt-0", "type": "crypt", "children": [
        {"name": "nvme0n1p3", "type": "part", "children": [{"name": "nvme0n1", "type": "disk"}]}]}]}]}, indent=3)
PLAIN_PARTITION = json.dumps({"blockdevices": [{"name": "sdb1", "type": "part", "children": [
    {"name": "sdb", "type": "disk"}]}]}, indent=3)
ONE_PRIVATE_ADDRESS = json.dumps([
    {"ifindex": 1, "ifname": "lo", "operstate": "UNKNOWN", "addr_info": [
        {"family": "inet", "local": "127.0.0.1", "prefixlen": 8, "scope": "host", "label": "lo"}]},
    {"ifindex": 2, "ifname": "enp3s0", "operstate": "UP", "addr_info": [
        {"family": "inet", "local": "192.168.10.40", "prefixlen": 24, "broadcast": "192.168.10.255",
         "scope": "global", "dynamic": True, "label": "enp3s0"}]}])


class FakeSystem:
    """The machine as recorded outputs. A command with no recording is 'not installed' (None), as on a real box."""

    def __init__(self, files=None, commands=None, tools=("openssl", "sha256sum"), env=None, exists=(),
                 free=None, system="Linux", machine="x86_64", python=(3, 12, 3)):
        self.files = dict(files or {})
        self.commands = dict(commands or {})
        self.tools = set(tools)
        self.environment = dict(env or {})
        self.paths = set(exists) | {"/"} | set(self.files)
        self.free = dict(free or {})
        self._system, self._machine, self._python = system, machine, python
        self.asked = []

    def read(self, path):
        return self.files.get(path)

    def run(self, argv):
        self.asked.append(tuple(argv))
        return self.commands.get(tuple(argv))

    def which(self, name):
        return "/usr/bin/" + name if name in self.tools else None

    def env(self, name):
        return self.environment.get(name)

    def exists(self, path):
        return path in self.paths

    def disk_free(self, path):
        if path not in self.free:
            raise OSError(2, "No such file or directory")
        return self.free[path]

    def system(self):
        return self._system

    def machine(self):
        return self._machine

    def python_version(self):
        return self._python


FINDMNT = ("findmnt", "-n", "-o", "SOURCE", "--target")
LSBLK = ("lsblk", "-J", "-s", "-o", "NAME,TYPE")
NVIDIA = ("nvidia-smi", "--query-gpu=name,memory.total", "--format=csv,noheader,nounits")
IP = ("ip", "-j", "-4", "addr", "show")
TIMEDATECTL = ("timedatectl", "show", "-p", "NTPSynchronized", "--value")


def good_box(**changes):
    """A 64 GB, 8-core, LUKS-encrypted Ubuntu 24.04 box with a 24 GB GPU: every item PASSes."""
    files = {"/proc/version": GOOD_PROC_VERSION, "/etc/os-release": GOOD_OS_RELEASE,
             "/proc/meminfo": meminfo(65_634_000), "/proc/cpuinfo": cpuinfo(8)}
    commands = {
        FINDMNT + ("/",): (0, "/dev/mapper/ubuntu--vg-ubuntu--lv\n"),
        FINDMNT + ("/var/lib",): (0, "/dev/mapper/ubuntu--vg-ubuntu--lv\n"),
        LSBLK + ("/dev/mapper/ubuntu--vg-ubuntu--lv",): (0, LVM_ON_LUKS),
        NVIDIA: (0, "NVIDIA GeForce RTX 4090, 24564\n"),
        IP: (0, ONE_PRIVATE_ADDRESS),
        TIMEDATECTL: (0, "yes\n"),
    }
    # Before the install, the kit's model store does not exist yet: /var/lib is its existing parent.
    options = dict(files=files, commands=commands, exists=("/run/systemd/system", "/var/lib"),
                   free={"/var/lib": 400 * hw.GB})
    for key, value in changes.items():
        if key in ("files", "commands") and isinstance(value, dict):
            merged = dict(options[key])
            merged.update(value)
            options[key] = merged
        else:
            options[key] = value
    return FakeSystem(**options)


def by_id(items):
    return {entry["id"]: entry for entry in items}


class GoodMachine(unittest.TestCase):
    def test_every_item_passes_and_the_exit_code_is_zero(self):
        out = io.StringIO()
        with tempfile.TemporaryDirectory() as folder:
            report_path = os.path.join(folder, "hardware-report.json")
            code = hw.main(["--report", report_path], sys_=good_box(), out=out)
            report = json.loads(Path(report_path).read_text(encoding="utf-8"))
        self.assertEqual(code, 0, out.getvalue())
        lines = out.getvalue().splitlines()
        self.assertEqual([line.split()[0] for line in lines[:10]], ["PASS"] * 10, out.getvalue())
        self.assertEqual(lines[10], "VERDICT: PASS")
        self.assertEqual([entry["id"] for entry in report["items"]],
                         ["os", "ram", "disk", "cpu", "gpu", "encryption", "swap", "network", "time", "tools"])
        self.assertEqual((report["report"], report["format"], report["verdict"]),
                         ("carlos-clinic-ai-hardware", 1, "PASS"))

    def test_the_report_holds_hardware_facts_only(self):
        with tempfile.TemporaryDirectory() as folder:
            report_path = os.path.join(folder, "hardware-report.json")
            hw.main(["--report", report_path], sys_=good_box(), out=io.StringIO())
            text = Path(report_path).read_text(encoding="utf-8")
            left = sorted(os.listdir(folder))
        self.assertEqual(left, ["hardware-report.json"], "the temporary file must be renamed, not left behind")
        for word in ("key", "password", "secret", "token", "demographic", "patient"):
            self.assertNotIn(word, text.lower())

    def test_the_default_report_goes_beside_the_kit_not_into_the_current_folder(self):
        written = []
        original = hw.write_report
        hw.write_report = lambda path, report: written.append(path)
        try:
            hw.main([], sys_=good_box(), out=io.StringIO())
        finally:
            hw.write_report = original
        self.assertEqual(written, [str(KIT / "hardware-report.json")])

    def test_no_report_writes_nothing(self):
        with tempfile.TemporaryDirectory() as folder:
            previous = os.getcwd()
            os.chdir(folder)
            try:
                code = hw.main(["--no-report"], sys_=good_box(), out=io.StringIO())
            finally:
                os.chdir(previous)
            self.assertEqual(os.listdir(folder), [])
        self.assertEqual(code, 0)


class RealDevContainerCapture(unittest.TestCase):
    """The development container, as captured: WSL, 23.5 GiB, overlay root, no systemd, no `ip`, no NTP answer."""

    def system(self):
        return FakeSystem(
            files={"/proc/version": captured("proc_version"), "/etc/os-release": captured("os-release"),
                   "/proc/meminfo": captured("meminfo"), "/proc/cpuinfo": captured("cpuinfo")},
            commands={FINDMNT + ("/",): captured_command("findmnt-root.txt"),
                      # /var/lib is on the same overlay root in the container (the capture is of /).
                      FINDMNT + ("/var/lib",): captured_command("findmnt-root.txt"),
                      LSBLK + ("overlay",): captured_command("lsblk-overlay.txt"),
                      ("hostname", "-I"): (0, captured("hostname-I.txt")),
                      TIMEDATECTL: captured_command("timedatectl.txt")},
            exists=("/var/lib",), free={"/var/lib": 773 * hw.GB})

    def test_it_is_refused_with_the_reasons_named(self):
        out = io.StringIO()
        code = hw.main(["--no-report"], sys_=self.system(), out=out)
        items = by_id(hw.run_checks(self.system()))
        self.assertEqual(code, 1)
        self.assertEqual(items["os"]["status"], hw.FAIL)
        self.assertIn("Windows Subsystem for Linux", items["os"]["summary"])
        self.assertEqual(items["ram"]["status"], hw.FAIL)
        self.assertIn("23.5 GiB", items["ram"]["summary"])
        self.assertEqual(items["encryption"]["status"], hw.FAIL)
        self.assertIn("could not tell whether / and /var/lib (overlay) are encrypted, so they count as not "
                      "encrypted", items["encryption"]["summary"], "one filesystem named once, not once per folder")
        self.assertEqual(items["time"]["status"], hw.WARN)
        self.assertEqual(items["cpu"]["status"], hw.WARN, "3 physical cores, AVX2 present")
        self.assertEqual(items["cpu"]["details"]["cores"], 3)
        self.assertTrue(items["cpu"]["details"]["avx2"])
        self.assertEqual(items["network"]["status"], hw.PASS, "172.18.0.4 via `hostname -I`, as `ip` is missing")
        self.assertEqual(out.getvalue().splitlines()[-1], "VERDICT: FAIL: os, ram, encryption")


class Os(unittest.TestCase):
    def status(self, **changes):
        return hw.check_os(good_box(**changes))

    def test_ubuntu_2404_on_arm64_passes(self):
        self.assertEqual(self.status(machine="aarch64")["status"], hw.PASS)

    def test_another_systemd_linux_is_a_warning(self):
        debian = 'PRETTY_NAME="Debian GNU/Linux 12 (bookworm)"\nID=debian\nVERSION_ID="12"\n'
        result = self.status(files={"/etc/os-release": debian})
        self.assertEqual(result["status"], hw.WARN)
        self.assertIn("Debian GNU/Linux 12", result["summary"])
        self.assertEqual(self.status(files={"/etc/os-release": GOOD_OS_RELEASE.replace("24.04", "22.04")})["status"],
                         hw.WARN)

    def test_no_systemd_wsl_other_systems_and_32_bit_arm_fail(self):
        self.assertEqual(self.status(exists=("/var/lib",))["status"], hw.FAIL)
        self.assertEqual(self.status(env={"WSL_DISTRO_NAME": "Ubuntu-24.04"})["status"], hw.FAIL)
        self.assertEqual(self.status(system="Darwin")["status"], hw.FAIL)
        self.assertEqual(self.status(system="Windows")["status"], hw.FAIL)
        self.assertEqual(self.status(machine="armv7l")["status"], hw.FAIL)


class Ram(unittest.TestCase):
    def status(self, kib):
        return hw.check_ram(good_box(files={"/proc/meminfo": meminfo(kib)}))["status"]

    def test_size_classes_follow_memtotal_not_the_label(self):
        self.assertEqual(self.status(30_000_000), hw.FAIL)   # 28.6 GiB: a 30 GB-class machine
        self.assertEqual(self.status(32_826_000), hw.WARN)   # 31.3 GiB: what a 32 GB machine reports
        self.assertEqual(self.status(47_100_000), hw.WARN)   # 44.9 GiB
        self.assertEqual(self.status(49_300_000), hw.PASS)   # 47.0 GiB: what a 48 GB machine reports
        self.assertEqual(self.status(65_634_000), hw.PASS)

    def test_each_floor_belongs_to_the_class_above_it(self):
        self.assertEqual(self.status(30 * 1024 * 1024), hw.WARN)       # exactly 30 GiB
        self.assertEqual(self.status(30 * 1024 * 1024 - 1), hw.FAIL)
        self.assertEqual(self.status(45 * 1024 * 1024), hw.PASS)       # exactly 45 GiB
        self.assertEqual(self.status(45 * 1024 * 1024 - 1), hw.WARN)

    def test_the_fail_line_speaks_of_usable_memory(self):
        # An APU that reserves memory for graphics shows ~29 GiB on a "32 GB" machine: say why it fails.
        summary = hw.check_ram(good_box(files={"/proc/meminfo": meminfo(30_400_000)}))["summary"]
        self.assertIn("usable", summary)
        self.assertIn("reserved for graphics", summary)

    def test_an_unreadable_meminfo_fails(self):
        self.assertEqual(hw.check_ram(good_box(files={"/proc/meminfo": None}))["status"], hw.FAIL)


class Disk(unittest.TestCase):
    def test_free_space_classes_in_decimal_gigabytes(self):
        for free, expected in ((49 * hw.GB, hw.FAIL), (79 * hw.GB, hw.WARN), (80 * hw.GB, hw.PASS)):
            result = hw.check_disk(good_box(free={"/var/lib": free}))
            self.assertEqual(result["status"], expected, result["summary"])

    def test_the_model_folder_is_checked_where_it_will_be_even_before_it_exists(self):
        result = hw.check_disk(good_box())
        self.assertEqual((result["details"]["model_path"], result["details"]["checked_path"]),
                         ("/var/lib/carlos-clinic-ai/ollama", "/var/lib"))
        # The same store the install configures (install_kit.OLLAMA_HOME), so the check traces the disk it will use.
        sys.path.insert(0, str(Path(hw.__file__).resolve().parent))
        import install_kit
        self.assertEqual(hw.DEFAULT_MODEL_PATH, install_kit.OLLAMA_HOME)

    def test_ollama_models_and_the_override_choose_the_path(self):
        system = good_box(env={"OLLAMA_MODELS": "/srv/models"}, exists=("/run/systemd/system", "/srv/models"),
                          free={"/srv/models": 30 * hw.GB})
        self.assertEqual(hw.check_disk(system)["status"], hw.FAIL)
        self.assertEqual(hw.check_disk(system, "/usr/share/ollama")["status"], hw.FAIL,
                         "the override wins, and /usr/share is not listed as existing on this box, so / is checked")


class Cpu(unittest.TestCase):
    def status(self, text, machine="x86_64"):
        return hw.check_cpu(good_box(files={"/proc/cpuinfo": text}, machine=machine))

    def test_cores_are_physical_cores_not_threads(self):
        self.assertEqual(self.status(cpuinfo(8, threads_per_core=2))["status"], hw.PASS)
        result = self.status(cpuinfo(4, threads_per_core=2))
        self.assertEqual(result["status"], hw.WARN)
        self.assertIn("4 cores (8 threads)", result["summary"])
        self.assertEqual(self.status(cpuinfo(2, threads_per_core=1))["status"], hw.WARN)

    def test_no_avx2_fails_on_x86_but_not_on_arm(self):
        no_avx2 = cpuinfo(8, flags="fpu sse sse2 avx")
        self.assertEqual(self.status(no_avx2)["status"], hw.FAIL)
        arm = "processor\t: 0\nFeatures\t: fp asimd aes\n\nprocessor\t: 1\nFeatures\t: fp asimd aes\n" * 4
        self.assertNotEqual(self.status(arm, machine="aarch64")["status"], hw.FAIL)

    def test_missing_flags_or_file_fail_rather_than_pass(self):
        flagless = "processor\t: 0\nvendor_id\t: GenuineIntel\n"
        self.assertIn("could not read the processor flags", self.status(flagless)["summary"])
        self.assertEqual(self.status(None)["status"], hw.FAIL)


class Gpu(unittest.TestCase):
    def status(self, answer):
        return hw.check_gpu(good_box(commands={NVIDIA: answer}))

    def test_a_24_gb_card_passes_and_a_smaller_or_missing_one_warns_never_fails(self):
        self.assertEqual(self.status((0, "NVIDIA RTX A5000, 24564\n"))["status"], hw.PASS)
        self.assertEqual(self.status((0, "NVIDIA GeForce RTX 4070, 12282\n"))["status"], hw.WARN)
        self.assertEqual(self.status(None)["status"], hw.WARN)
        self.assertEqual(self.status((9, ""))["status"], hw.WARN)

    def test_the_floor_is_exactly_23_gib(self):
        self.assertEqual(self.status((0, "NVIDIA Test, 23552\n"))["status"], hw.PASS)
        self.assertEqual(self.status((0, "NVIDIA Test, 23551\n"))["status"], hw.WARN)

    def test_the_largest_of_several_cards_counts(self):
        result = self.status((0, "NVIDIA T400, 2048\nNVIDIA GeForce RTX 3090, 24576\n"))
        self.assertEqual(result["status"], hw.PASS)
        self.assertEqual(len(result["details"]["gpus"]), 2)


class Encryption(unittest.TestCase):
    def test_lvm_on_luks_passes_for_both_filesystems(self):
        self.assertEqual(hw.check_encryption(good_box())["status"], hw.PASS)

    def test_a_model_disk_without_encryption_fails_by_name(self):
        system = good_box(commands={FINDMNT + ("/var/lib",): (0, "/dev/sdb1\n"),
                                    LSBLK + ("/dev/sdb1",): (0, PLAIN_PARTITION)})
        result = hw.check_encryption(system)
        self.assertEqual(result["status"], hw.FAIL)
        self.assertIn("/var/lib (/dev/sdb1) is not encrypted", result["summary"])

    def test_a_btrfs_subvolume_is_traced_to_its_device(self):
        system = good_box(commands={FINDMNT + ("/",): (0, "/dev/mapper/luks-root[/@]\n"),
                                    FINDMNT + ("/var/lib",): (0, "/dev/mapper/luks-root[/@]\n"),
                                    LSBLK + ("/dev/mapper/luks-root",): (0, json.dumps({"blockdevices": [
                                        {"name": "luks-root", "type": "crypt", "children": [
                                            {"name": "nvme0n1p2", "type": "part"}]}]}))})
        self.assertEqual(hw.check_encryption(system)["status"], hw.PASS)

    def test_what_cannot_be_traced_counts_as_not_encrypted(self):
        zfs = good_box(commands={FINDMNT + ("/",): (0, "rpool/ROOT/ubuntu_abc123\n")})
        self.assertEqual(hw.check_encryption(zfs)["status"], hw.FAIL)
        no_findmnt = FakeSystem(exists=("/var/lib",))
        self.assertEqual(hw.check_encryption(no_findmnt)["status"], hw.FAIL)
        broken_lsblk = good_box(commands={LSBLK + ("/dev/mapper/ubuntu--vg-ubuntu--lv",): (1, "")})
        self.assertEqual(hw.check_encryption(broken_lsblk)["status"], hw.FAIL)


SWAPS_HEADER = "Filename\t\t\t\tType\t\tSize\t\tUsed\t\tPriority\n"


class SwapEncryption(unittest.TestCase):
    """Memory paged out of the model can hold document text, so swap must be encrypted too (review, 4 Dec)."""

    def test_a_plain_swap_partition_beside_an_encrypted_root_fails_by_name(self):
        system = good_box(files={"/proc/swaps": SWAPS_HEADER + "/dev/sda3  partition\t8388604\t0\t-2\n"},
                          commands={LSBLK + ("/dev/sda3",): (0, json.dumps({"blockdevices": [
                              {"name": "sda3", "type": "part", "children": [{"name": "sda", "type": "disk"}]}]}))})
        result = hw.check_encryption(system)
        self.assertEqual(result["status"], hw.FAIL)
        self.assertIn("swap /dev/sda3 is not encrypted", result["summary"])

    def test_swap_on_luks_and_zram_pass_and_the_line_names_swap(self):
        system = good_box(files={"/proc/swaps": SWAPS_HEADER + "/dev/dm-1  partition\t8388604\t0\t-2\n"
                                 "/dev/zram0  partition\t4194300\t0\t100\n"},
                          commands={LSBLK + ("/dev/dm-1",): (0, json.dumps({"blockdevices": [
                              {"name": "cryptswap", "type": "crypt", "children": [{"name": "sda3", "type": "part"}]}]}))})
        result = hw.check_encryption(system)
        self.assertEqual(result["status"], hw.PASS, result["summary"])
        self.assertIn("and swap", result["summary"])
        self.assertEqual([r["state"] for r in result["details"]["filesystems"] if r["role"] == "swap"],
                         ["encrypted", "in memory"])

    def test_a_swap_file_is_traced_through_its_filesystem(self):
        on_root = good_box(files={"/proc/swaps": SWAPS_HEADER + "/swap.img  file\t2097148\t0\t-2\n"},
                           commands={FINDMNT + ("/swap.img",): (0, "/dev/mapper/ubuntu--vg-ubuntu--lv\n")})
        self.assertEqual(hw.check_encryption(on_root)["status"], hw.PASS)
        untraced = good_box(files={"/proc/swaps": SWAPS_HEADER + "/swap.img  file\t2097148\t0\t-2\n"})
        result = hw.check_encryption(untraced)
        self.assertEqual(result["status"], hw.FAIL)
        self.assertIn("swap /swap.img", result["summary"])

    def test_a_name_with_a_space_is_unescaped(self):
        self.assertEqual(hw.swap_areas(good_box(files={"/proc/swaps": SWAPS_HEADER + "/my\\040swap  file\t1\t0\t-2\n"})),
                         [("file", "/my swap")])


class Swap(unittest.TestCase):
    def test_swap_in_use_is_a_warning_and_none_passes(self):
        used = good_box(files={"/proc/meminfo": meminfo(65_634_000, swap_total=8_388_604, swap_free=8_000_000)})
        self.assertEqual(hw.check_swap(used)["status"], hw.WARN)
        idle = good_box(files={"/proc/meminfo": meminfo(65_634_000, swap_total=8_388_604, swap_free=8_388_604)})
        self.assertEqual(hw.check_swap(idle)["status"], hw.PASS)


class Network(unittest.TestCase):
    def ip(self, *addresses):
        return json.dumps([{"ifname": name, "addr_info": [{"family": "inet", "local": address, "scope": scope}]}
                           for name, address, scope in addresses])

    def status(self, answer, hostname=None):
        commands = {IP: answer}
        if hostname is not None:
            commands[("hostname", "-I")] = hostname
        return hw.check_network(good_box(commands=commands))

    def test_one_private_address_passes(self):
        self.assertEqual(self.status((0, ONE_PRIVATE_ADDRESS))["status"], hw.PASS)

    def test_two_candidates_warn_and_name_both(self):
        result = self.status((0, self.ip(("enp3s0", "10.0.5.20", "global"), ("docker0", "172.17.0.1", "global"))))
        self.assertEqual(result["status"], hw.WARN)
        self.assertIn("10.0.5.20 on enp3s0", result["summary"])
        self.assertIn("172.17.0.1 on docker0", result["summary"])

    def test_public_link_local_and_carrier_grade_nat_addresses_are_not_candidates(self):
        result = self.status((0, self.ip(("lo", "127.0.0.1", "host"), ("eth0", "203.0.113.9", "global"),
                                          ("eth1", "169.254.10.2", "link"), ("wg0", "100.64.0.7", "global"))))
        self.assertEqual(result["status"], hw.FAIL)
        self.assertNotIn("127.0.0.1", result["summary"])

    def test_a_public_address_beside_the_private_one_warns_ipv4_or_ipv6(self):
        result = self.status((0, self.ip(("enp3s0", "192.168.1.5", "global"), ("enp4s0", "93.184.216.34", "global"))))
        self.assertEqual(result["status"], hw.WARN)
        self.assertIn("public address (93.184.216.34 on enp4s0)", result["summary"])
        v6 = json.dumps([{"ifname": "enp3s0", "addr_info": [
            {"family": "inet6", "local": "2606:4700::1", "scope": "global"},
            {"family": "inet6", "local": "fd00::5", "scope": "global"},
            {"family": "inet6", "local": "fe80::1", "scope": "link"}]}])
        system = good_box(commands={("ip", "-j", "-6", "addr", "show"): (0, v6)})
        result = hw.check_network(system)
        self.assertEqual(result["status"], hw.WARN)
        self.assertIn("2606:4700::1 on enp3s0", result["summary"])
        self.assertNotIn("fd00::5", result["summary"])

    def test_without_ip_it_falls_back_to_hostname_and_then_warns(self):
        self.assertEqual(self.status(None, hostname=(0, "192.168.1.5 fd00::5 \n"))["status"], hw.PASS)
        self.assertEqual(self.status(None)["status"], hw.WARN)


class TimeAndTools(unittest.TestCase):
    def test_ntp_states(self):
        self.assertEqual(hw.check_time(good_box(commands={TIMEDATECTL: (0, "yes\n")}))["status"], hw.PASS)
        self.assertEqual(hw.check_time(good_box(commands={TIMEDATECTL: (0, "no\n")}))["status"], hw.WARN)
        self.assertEqual(hw.check_time(good_box(commands={TIMEDATECTL: None}))["status"], hw.WARN)

    def test_missing_tools_or_an_old_python_fail(self):
        self.assertEqual(hw.check_tools(good_box(tools=("sha256sum",)))["status"], hw.FAIL)
        old = hw.check_tools(good_box(python=(3, 9, 18)))
        self.assertEqual(old["status"], hw.FAIL)
        self.assertIn("3.9.18", old["summary"])


class Verdict(unittest.TestCase):
    def test_warnings_alone_still_exit_zero(self):
        out = io.StringIO()
        code = hw.main(["--no-report"], sys_=good_box(commands={NVIDIA: None, TIMEDATECTL: None}), out=out)
        self.assertEqual(code, 0)
        self.assertEqual(out.getvalue().splitlines()[-1], "VERDICT: PASS with 2 warnings: gpu, time")


class ShellWrapper(unittest.TestCase):
    def test_a_machine_without_python3_gets_a_fail_line_not_a_shell_error(self):
        done = subprocess.run(["/bin/sh", str(KIT / "check-hardware.sh"), "--no-report"], stdout=subprocess.PIPE,
                              stderr=subprocess.PIPE, universal_newlines=True, env={"PATH": "/nonexistent"})
        self.assertEqual(done.returncode, 1, done.stderr)
        self.assertEqual(done.stdout.splitlines(), ["FAIL  tools       missing: python3 3.10 or newer",
                                                    "VERDICT: FAIL: tools"])


if __name__ == "__main__":
    unittest.main()
