#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""Read-only hardware check for the machine that will run the CARLOS clinic AI (the local model and its gateway).

Run it through ``check-hardware.sh``. It installs nothing, needs no root, does not use the network and writes one file:
``hardware-report.json`` (unless ``--no-report``), which holds hardware facts only, never patient data or keys.

Every item prints one line, ``PASS``, ``WARN`` or ``FAIL``, then a verdict line. The exit code is 0 for PASS or PASS
with warnings, 1 if any item FAILs, 2 for a usage error. A FAIL stops ``install.sh``; a WARN is for the IT person to read.

The pilot supports Ubuntu 24.04 LTS only (decision B2, 4 Dec 2026). Every outside fact comes through ``System`` so the
unit tests can replay recorded command outputs; nothing here may assume the machine it is tested on.

The syntax stays Python 3.6-compatible on purpose: an interpreter older than 3.10 must still reach the ``tools`` FAIL
line rather than crash on a newer construct.
"""
import argparse
import datetime
import ipaddress
import json
import os
import platform
import shutil
import subprocess
import sys
import tempfile

PASS, WARN, FAIL = "PASS", "WARN", "FAIL"
GIB = 1024 ** 3
GB = 1000 ** 3
MIB = 1024 ** 2

# RAM is read from MemTotal, which is below the installed size (the kernel and firmware keep some): a 32 GB machine
# reports about 31 GiB and a 48 GB machine about 47 GiB. The floors sit under those, so the size classes in the
# design (FAIL below 32 GB, WARN 32-47 GB, PASS from 48 GB) hold for real machines.
RAM_FAIL_BELOW_GIB = 30
RAM_PASS_FROM_GIB = 45
# The model is about 24 GB on disk; a pull keeps a temporary copy beside it, plus logs.
DISK_FAIL_BELOW_GB = 50
DISK_PASS_FROM_GB = 80
CORES_PASS_FROM = 8
CORES_WARN_FROM = 4
# A "24 GB" card reports a little under 24 GiB (an RTX 4090 shows 24564 MiB).
GPU_PASS_FROM_MIB = 23 * 1024
DEFAULT_MODEL_PATH = "/usr/share/ollama"
SUPPORTED_OS = ("ubuntu", "24.04")
SUPPORTED_MACHINES = ("x86_64", "aarch64")
RFC1918 = tuple(ipaddress.ip_network(n) for n in ("10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16"))
REPORT_FORMAT = 1


class System:
    """The real machine. Every method is read-only; a missing file or command answers None, never raises."""

    def read(self, path):
        try:
            with open(path, encoding="utf-8", errors="replace") as handle:
                return handle.read()
        except OSError:
            return None

    def run(self, argv):
        """(returncode, stdout) of a command, or None when the command is not installed."""
        env = dict(os.environ, LC_ALL="C", LANG="C")
        try:
            done = subprocess.run(argv, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, stdin=subprocess.DEVNULL,
                                  universal_newlines=True, timeout=15, env=env)
        except (FileNotFoundError, PermissionError):
            return None
        except subprocess.TimeoutExpired:
            return (124, "")
        return (done.returncode, done.stdout)

    def which(self, name):
        return shutil.which(name)

    def env(self, name):
        return os.environ.get(name)

    def exists(self, path):
        return os.path.exists(path)

    def disk_free(self, path):
        return shutil.disk_usage(path).free

    def system(self):
        return platform.system()

    def machine(self):
        return platform.machine()

    def python_version(self):
        return tuple(sys.version_info[:3])


def item(ident, status, summary, **details):
    return {"id": ident, "status": status, "summary": summary, "details": details}


def meminfo_kib(text, key):
    for line in (text or "").splitlines():
        name, _, rest = line.partition(":")
        if name.strip() == key:
            parts = rest.split()
            if parts and parts[0].isdigit():
                return int(parts[0])
    return None


def os_release(text):
    values = {}
    for line in (text or "").splitlines():
        name, sep, value = line.partition("=")
        if sep:
            values[name.strip()] = value.strip().strip('"').strip("'")
    return values


def check_os(sys_):
    system, machine = sys_.system(), sys_.machine()
    if system != "Linux":
        return item("os", FAIL, "%s is not supported: the pilot needs Ubuntu 24.04 LTS" % (system or "this system"),
                    system=system)
    proc_version = sys_.read("/proc/version") or ""
    if "microsoft" in proc_version.lower() or sys_.env("WSL_DISTRO_NAME"):
        return item("os", FAIL, "Windows Subsystem for Linux is not supported: use a real Ubuntu 24.04 LTS machine",
                    system=system, wsl=True)
    if not sys_.exists("/run/systemd/system"):
        return item("os", FAIL, "systemd is not running: the install needs it for its services", system=system)
    if machine not in SUPPORTED_MACHINES:
        return item("os", FAIL, "%s processors are not supported (x86-64 or arm64 only)" % machine, machine=machine)
    release = os_release(sys_.read("/etc/os-release"))
    name = release.get("PRETTY_NAME") or release.get("NAME") or "an unknown Linux"
    details = {"os_id": release.get("ID"), "os_version": release.get("VERSION_ID"), "machine": machine}
    if (release.get("ID"), release.get("VERSION_ID")) == SUPPORTED_OS:
        return item("os", PASS, "%s on %s with systemd" % (name, machine), **details)
    return item("os", WARN, "%s is not the pilot's supported system (Ubuntu 24.04 LTS); the install is untested here"
                % name, **details)


def check_ram(sys_):
    total = meminfo_kib(sys_.read("/proc/meminfo"), "MemTotal")
    if total is None:
        return item("ram", FAIL, "could not read MemTotal from /proc/meminfo")
    gib = total * 1024 / GIB
    details = {"mem_total_kib": total}
    if gib < RAM_FAIL_BELOW_GIB:
        return item("ram", FAIL, "%.1f GiB: the model needs a machine with at least 32 GB" % gib, **details)
    if gib < RAM_PASS_FROM_GIB:
        return item("ram", WARN, "%.1f GiB: it fits, with little room for the 32K context; 48 GB is recommended"
                    % gib, **details)
    return item("ram", PASS, "%.1f GiB" % gib, **details)


def model_path(sys_, override):
    return override or sys_.env("OLLAMA_MODELS") or DEFAULT_MODEL_PATH


def existing_ancestor(sys_, path):
    """The path itself, or its nearest parent that exists: the install creates the model folder later."""
    current = os.path.abspath(path)
    while not sys_.exists(current):
        parent = os.path.dirname(current)
        if parent == current:
            break
        current = parent
    return current


def check_disk(sys_, override=None):
    wanted = model_path(sys_, override)
    checked = existing_ancestor(sys_, wanted)
    try:
        free = sys_.disk_free(checked)
    except OSError as error:
        return item("disk", FAIL, "could not read the free space at %s (%s)" % (checked, error.strerror),
                    model_path=wanted, checked_path=checked)
    free_gb = free / GB
    details = {"model_path": wanted, "checked_path": checked, "free_bytes": free}
    where = wanted if checked == wanted else "%s (checked at %s, which exists)" % (wanted, checked)
    if free_gb < DISK_FAIL_BELOW_GB:
        return item("disk", FAIL, "%.0f GB free for the model at %s: at least 50 GB is needed" % (free_gb, where),
                    **details)
    if free_gb < DISK_PASS_FROM_GB:
        return item("disk", WARN, "%.0f GB free for the model at %s: 80 GB is recommended" % (free_gb, where),
                    **details)
    return item("disk", PASS, "%.0f GB free for the model at %s" % (free_gb, where), **details)


def cpu_facts(text):
    """(has_avx2, cores, logical): cores counts distinct physical cores when the file says which they are."""
    logical, pairs, flags_seen, avx2 = 0, set(), False, False
    physical = core = None
    for block in (text or "").split("\n\n"):
        fields = {}
        for line in block.splitlines():
            name, sep, value = line.partition(":")
            if sep:
                fields[name.strip()] = value.strip()
        if "processor" not in fields:
            continue
        logical += 1
        physical, core = fields.get("physical id"), fields.get("core id")
        if physical is not None and core is not None:
            pairs.add((physical, core))
        if "flags" in fields:
            flags_seen = True
            avx2 = avx2 or "avx2" in fields["flags"].split()
    return (avx2 if flags_seen else None), (len(pairs) or logical), logical


def check_cpu(sys_):
    machine = sys_.machine()
    avx2, cores, logical = cpu_facts(sys_.read("/proc/cpuinfo"))
    details = {"machine": machine, "cores": cores, "logical_cpus": logical, "avx2": avx2}
    if not logical:
        return item("cpu", FAIL, "could not read /proc/cpuinfo", **details)
    if machine == "x86_64" and avx2 is None:
        return item("cpu", FAIL, "could not read the processor flags, so AVX2 (which the model server needs on "
                    "x86-64) is not confirmed", **details)
    if machine == "x86_64" and not avx2:
        return item("cpu", FAIL, "the processor has no AVX2, which the model server needs on x86-64", **details)
    count = "%d cores (%d threads)" % (cores, logical) if logical != cores else "%d cores" % cores
    if cores >= CORES_PASS_FROM:
        return item("cpu", PASS, count + (", AVX2" if machine == "x86_64" else ""), **details)
    if cores >= CORES_WARN_FROM:
        return item("cpu", WARN, count + ": it works, slower; 8 or more are recommended", **details)
    return item("cpu", WARN, count + ": very slow without a large GPU; 8 or more are recommended", **details)


def check_gpu(sys_):
    answer = sys_.run(["nvidia-smi", "--query-gpu=name,memory.total", "--format=csv,noheader,nounits"])
    if answer is None:
        return item("gpu", WARN, "no NVIDIA GPU found: the model runs on the processor, slower (the smoke test "
                    "measures the speed)", gpus=[])
    code, out = answer
    if code != 0:
        return item("gpu", WARN, "nvidia-smi is installed but failed (exit %d): treat it as no GPU" % code, gpus=[])
    gpus = []
    for line in out.splitlines():
        name, _, memory = line.rpartition(",")
        if name.strip() and memory.strip().isdigit():
            gpus.append({"name": name.strip(), "memory_mib": int(memory.strip())})
    if not gpus:
        return item("gpu", WARN, "nvidia-smi listed no GPU: the model runs on the processor, slower", gpus=[])
    best = max(gpus, key=lambda gpu: gpu["memory_mib"])
    if best["memory_mib"] >= GPU_PASS_FROM_MIB:
        return item("gpu", PASS, "%s, %.0f GiB" % (best["name"], best["memory_mib"] / 1024), gpus=gpus)
    return item("gpu", WARN, "%s, %.0f GiB: smaller than 24 GB, so the model runs partly on the processor, slower"
                % (best["name"], best["memory_mib"] / 1024), gpus=gpus)


def mount_source(sys_, path):
    answer = sys_.run(["findmnt", "-n", "-o", "SOURCE", "--target", path])
    if not answer or answer[0] != 0:
        return None
    source = answer[1].strip().splitlines()[0] if answer[1].strip() else ""
    # btrfs names a subvolume as /dev/nvme0n1p2[/@]: the device is the part before the bracket.
    return source.split("[", 1)[0] or None


def device_chain_types(sys_, device):
    """Every TYPE in the device's dependency chain (the device and what it sits on), or None if lsblk cannot say."""
    answer = sys_.run(["lsblk", "-J", "-s", "-o", "NAME,TYPE", device])
    if not answer or answer[0] != 0:
        return None
    try:
        tree = json.loads(answer[1])
    except ValueError:
        return None
    types, stack = [], list(tree.get("blockdevices") or [])
    while stack:
        node = stack.pop()
        types.append(node.get("type"))
        stack.extend(node.get("children") or [])
    return types or None


def check_encryption(sys_, override=None):
    places = [("system", "/"), ("model", existing_ancestor(sys_, model_path(sys_, override)))]
    results, seen = [], {}
    for role, path in places:
        source = mount_source(sys_, path)
        if source is None or not source.startswith("/dev/"):
            state = "unknown"
        elif source in seen:
            state = seen[source]
        else:
            types = device_chain_types(sys_, source)
            state = "unknown" if types is None else ("encrypted" if "crypt" in types else "not encrypted")
            seen[source] = state
        results.append({"role": role, "path": path, "source": source, "state": state})
    details = {"filesystems": results}
    if all(result["state"] == "encrypted" for result in results):
        return item("encryption", PASS, "the system and model filesystems are on encrypted (LUKS) devices", **details)
    # One sentence per device: the system and model folders usually share one filesystem.
    groups = []
    for result in results:
        if result["state"] == "encrypted":
            continue
        key = (result["source"], result["state"])
        for group in groups:
            if group[0] == key:
                if result["path"] not in group[1]:
                    group[1].append(result["path"])
                break
        else:
            groups.append((key, [result["path"]]))
    problems = []
    for (source, state), paths in groups:
        where = "%s (%s)" % (" and ".join(paths), source or "no block device")
        if state == "not encrypted":
            problems.append("%s %s not encrypted" % (where, "are" if len(paths) > 1 else "is"))
        else:
            problems.append("could not tell whether %s %s encrypted, so %s as not encrypted"
                            % (where, "are" if len(paths) > 1 else "is",
                               "they count" if len(paths) > 1 else "it counts"))
    return item("encryption", FAIL, "; ".join(problems) + ": full-disk encryption (LUKS) is required", **details)


def check_swap(sys_):
    text = sys_.read("/proc/meminfo")
    total, free = meminfo_kib(text, "SwapTotal"), meminfo_kib(text, "SwapFree")
    if total is None or free is None:
        return item("swap", WARN, "could not read swap use from /proc/meminfo")
    used = total - free
    if used > 0:
        return item("swap", WARN, "%d MiB of swap is in use now: the model must not be swapped out; close other "
                    "programs" % (used * 1024 // MIB), swap_used_kib=used)
    return item("swap", PASS, "no swap in use", swap_used_kib=0)


def private_ipv4(address):
    try:
        ip = ipaddress.ip_address(address)
    except ValueError:
        return False
    return ip.version == 4 and any(ip in network for network in RFC1918)


def ipv4_addresses(sys_):
    """[(interface or None, address)] of every IPv4 address on this machine except loopback, or None."""
    answer = sys_.run(["ip", "-j", "-4", "addr", "show"])
    if answer and answer[0] == 0:
        try:
            links = json.loads(answer[1] or "[]")
        except ValueError:
            links = None
        if links is not None:
            found = []
            for link in links:
                for info in link.get("addr_info") or []:
                    if info.get("family", "inet") == "inet" and info.get("local") and info.get("scope") != "host":
                        found.append((link.get("ifname"), info["local"]))
            return found
    answer = sys_.run(["hostname", "-I"])
    if answer and answer[0] == 0:
        return [(None, word) for word in answer[1].split() if ":" not in word and not word.startswith("127.")]
    return None


def check_network(sys_):
    found = ipv4_addresses(sys_)
    if found is None:
        return item("network", WARN, "could not list this machine's addresses (no `ip` or `hostname`): the IT "
                    "person confirms a reserved private address by hand")
    listed = [("%s on %s" % (address, interface)) if interface else address for interface, address in found]
    candidates = [entry for entry, (_, address) in zip(listed, found) if private_ipv4(address)]
    details = {"addresses": [{"interface": i, "address": a, "private": private_ipv4(a)} for i, a in found]}
    if not candidates:
        return item("network", FAIL, "no private (RFC 1918) IPv4 address%s: the gateway may listen on a private "
                    "address only" % ((" (found: %s)" % ", ".join(listed)) if listed else ""), **details)
    if len(candidates) > 1:
        return item("network", WARN, "%d private addresses: %s. The IT person picks the reserved one for --listen"
                    % (len(candidates), ", ".join(candidates)), **details)
    return item("network", PASS, "private address %s (confirm it is a DHCP reservation or static)" % candidates[0],
                **details)


def check_time(sys_):
    answer = sys_.run(["timedatectl", "show", "-p", "NTPSynchronized", "--value"])
    if not answer or answer[0] != 0:
        return item("time", WARN, "could not ask timedatectl whether the clock is synchronised: certificates need "
                    "a correct clock")
    if answer[1].strip() == "yes":
        return item("time", PASS, "the clock is synchronised (NTP)")
    return item("time", WARN, "the clock is not synchronised (NTP): certificates need a correct clock")


def check_tools(sys_):
    missing = []
    version = sys_.python_version()
    if tuple(version[:2]) < (3, 10):
        missing.append("python3 3.10 or newer (this is %s)" % ".".join(str(part) for part in version))
    for tool in ("openssl", "sha256sum"):
        if not sys_.which(tool):
            missing.append(tool)
    details = {"python": ".".join(str(part) for part in version)}
    if missing:
        return item("tools", FAIL, "missing: " + ", ".join(missing), **details)
    return item("tools", PASS, "python3 %s, openssl, sha256sum" % details["python"], **details)


def run_checks(sys_, model_path_override=None):
    return [
        check_os(sys_),
        check_ram(sys_),
        check_disk(sys_, model_path_override),
        check_cpu(sys_),
        check_gpu(sys_),
        check_encryption(sys_, model_path_override),
        check_swap(sys_),
        check_network(sys_),
        check_time(sys_),
        check_tools(sys_),
    ]


def verdict(items):
    failed = [entry["id"] for entry in items if entry["status"] == FAIL]
    warned = [entry["id"] for entry in items if entry["status"] == WARN]
    if failed:
        return FAIL, "FAIL: %s" % ", ".join(failed)
    if warned:
        return PASS, "PASS with %d warning%s: %s" % (len(warned), "" if len(warned) == 1 else "s", ", ".join(warned))
    return PASS, "PASS"


def write_report(path, report):
    """Write the report beside its final name, then rename, so a reader never sees half a file."""
    folder = os.path.dirname(os.path.abspath(path))
    handle, temporary = tempfile.mkstemp(prefix=".hardware-report.", suffix=".tmp", dir=folder)
    try:
        with os.fdopen(handle, "w", encoding="utf-8") as out:
            json.dump(report, out, indent=2, sort_keys=True)
            out.write("\n")
        os.replace(temporary, path)
    except BaseException:
        if os.path.exists(temporary):
            os.unlink(temporary)
        raise


def main(argv=None, sys_=None, now=None, out=None):
    parser = argparse.ArgumentParser(prog="check-hardware.sh", description="Read-only hardware check for the CARLOS "
                                     "clinic AI machine. Installs nothing; writes only the report.")
    parser.add_argument("--report", default="hardware-report.json", help="where to write the report "
                        "(default: hardware-report.json in the current folder)")
    parser.add_argument("--no-report", action="store_true", help="print the lines only; write no file")
    parser.add_argument("--model-path", help="where the model will be stored (default: $OLLAMA_MODELS, else %s)"
                        % DEFAULT_MODEL_PATH)
    args = parser.parse_args(argv)
    sys_ = sys_ or System()
    out = out or sys.stdout
    items = run_checks(sys_, args.model_path)
    for entry in items:
        out.write("%-4s  %-10s  %s\n" % (entry["status"], entry["id"], entry["summary"]))
    status, line = verdict(items)
    out.write("VERDICT: %s\n" % line)
    if not args.no_report:
        stamp = (now or datetime.datetime.now(datetime.timezone.utc)).strftime("%Y-%m-%dT%H:%M:%SZ")
        write_report(args.report, {"report": "carlos-clinic-ai-hardware", "format": REPORT_FORMAT,
                                   "checked_at": stamp, "verdict": status, "verdict_line": line, "items": items})
        out.write("report: %s\n" % os.path.abspath(args.report))
    return 1 if status == FAIL else 0


if __name__ == "__main__":
    sys.exit(main())
