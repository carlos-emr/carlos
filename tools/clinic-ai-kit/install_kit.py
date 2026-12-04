#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""The clinic AI machine's install: the pinned Ollama, the pinned model, the frozen gateway, two services and the firewall.

Run as root through install.sh:
  install.sh --carlos-ip <CARLOS host IP> --listen <this machine's reserved private IP>   install, gateway disabled
  install.sh --enable --carlos-certificate <CARLOS's client certificate (PEM)>            after the IT key steps

Idempotent: a re-run checks every step and repairs what differs. It stops at the first failure and names it. Every
refusal is a safety check. It never makes a key (the IT key runbook does, on each machine) and never runs `curl | sh`.

Layout (uninstall.sh removes all but the record and the log):
  /opt/carlos-clinic-ai/ollama/<version>/          the pinned Ollama release, root-owned
  /opt/carlos-clinic-ai/<commit12>/                 the frozen gateway and its 5 resources, in the repository layout
  /opt/carlos-clinic-ai/current -> <commit12>
  /etc/carlos-clinic-ai/gateway.json (0600) + tls/  the config and the IT person's certificates, owned by carlos-ai
  /etc/systemd/system/carlos-clinic-ai-{ollama,gateway,firewall}.service
  /var/lib/carlos-clinic-ai/ollama/                 the kit's Ollama home and models (never /usr/share/ollama)
  /var/lib/carlos-clinic-ai/install-record.json     kept by uninstall
  /var/log/carlos-clinic-ai/install.log             kept by uninstall
"""
import argparse
import datetime
import hashlib
import ipaddress
import json
import os
import shutil
import signal
import ssl
import subprocess
import sys
import tempfile
import time
import urllib.request

KIT = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(os.path.dirname(KIT))
GATEWAY_RELATIVE = os.path.join("tools", "ai-clinical-summary-draft")
RESOURCES_RELATIVE = os.path.join("src", "main", "resources", "clinical", "summary")
RESOURCES = ("document-summary-prompt.txt", "document-summary-schema.json", "chart-update-prompt.txt",
             "chart-update-schema.json", "nhs-generation-fixtures.json")
# The FAKE synthetic seed. The gateway parses it when it starts (Gateway() → SyntheticNotes() → committed_notes()),
# cross-checked note by note against nhs-generation-fixtures.json, which is in the code identity. The seed itself is not:
# a wrong or damaged copy fails that cross-check, so the gateway refuses to start rather than run on it.
SEED_RELATIVE = os.path.join(".devcontainer", "db", "scripts", "nhs-synthetic", "patients.sql")
# Run with the staged gateway's own code: `openrouter_agent check` returns before the Gateway is built, so it cannot show
# that `serve` will find its notes. This does, without a model, a key or a listener.
NOTES_CHECK = ("import sys; sys.path.insert(0, sys.argv[1]); import openrouter_agent as a; "
               "print('GATEWAY NOTES: %d committed FAKE notes' % len(a.committed_notes()[0]))")
FREEZE_TOOL = os.path.join("tools", "ai-clinical-summary-eval", "document", "m8", "freeze_v2.py")

OPT = "/opt/carlos-clinic-ai"
ETC = "/etc/carlos-clinic-ai"
TLS = ETC + "/tls"
CONFIG = ETC + "/gateway.json"
STATE = "/var/lib/carlos-clinic-ai"
RECORD = STATE + "/install-record.json"
LOG_DIR = "/var/log/carlos-clinic-ai"
LOG = LOG_DIR + "/install.log"
UNIT_DIR = "/etc/systemd/system"
PULL_DROP_IN = "/run/systemd/system/carlos-clinic-ai-ollama.service.d/pull-window.conf"
OLLAMA_UNIT = "carlos-clinic-ai-ollama.service"
GATEWAY_UNIT = "carlos-clinic-ai-gateway.service"
FIREWALL_UNIT = "carlos-clinic-ai-firewall.service"
# Root-owned, outside /etc/carlos-clinic-ai: that folder belongs to the gateway user, who could otherwise replace the
# rules loaded at the next boot.
FIREWALL_RULES = OPT + "/firewall.nft"
NFT_TABLE = "carlos_clinic_ai"
GATEWAY_USER = "carlos-ai"
OLLAMA_USER = "ollama"
# The kit's Ollama keeps its home and models here, never in /usr/share/ollama: a clinic's own Ollama (stopped, or
# installed later) keeps its models there, and this kit must neither serve them nor remove them.
OLLAMA_HOME = STATE + "/ollama"
OLLAMA_MODELS = OLLAMA_HOME + "/models"
OLLAMA_ADDRESS = "127.0.0.1:11434"
OLLAMA_URL = "http://" + OLLAMA_ADDRESS
GATEWAY_PORT = 11437
SERVER_CERTIFICATE = TLS + "/ai-machine.crt"
SERVER_KEY = TLS + "/ai-machine.key"
CLIENT_CERTIFICATE = TLS + "/carlos.crt"
PRIVATE_NETWORKS = tuple(ipaddress.ip_network(n) for n in ("10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16", "fc00::/7"))
RECORD_FORMAT = 1
SUMS = "SHA256SUMS"
NOT_SUMMED = (SUMS, "hardware-report.json")  # the sums cover the kit as shipped, not what it writes


class Refused(Exception):
    """A safety check failed. The message names the one thing, never a key or a document."""


def sha256_file(path):
    digest = hashlib.sha256()
    with open(path, "rb") as handle:
        for block in iter(lambda: handle.read(1 << 20), b""):
            digest.update(block)
    return digest.hexdigest()


def hex64(value):
    return isinstance(value, str) and len(value) == 64 and all(c in "0123456789abcdef" for c in value)


# ---------------------------------------------------------------------------------------------------------------------
# Pins: what this kit installs, fixed before the day.

def load_pins(path, test_model=None):
    """The pinned values, or Refused naming the first one not yet filled in.

    `test_model` = (name, digest) replaces the model for the disposable-VM test (the 2B stand-in); never in a clinic."""
    with open(path, encoding="utf-8") as handle:
        pins = json.load(handle)
    model = dict(pins.get("model") or {})
    if test_model:
        model = {"name": test_model[0], "digest": test_model[1], "test_only": True}
    gateway, ollama, freeze = pins.get("gateway") or {}, pins.get("ollama") or {}, pins.get("freeze") or {}
    checks = (
        # 40 lowercase hex: its first 12 characters name a folder under /opt.
        ("gateway.commit", isinstance(gateway.get("commit"), str) and len(gateway["commit"]) == 40
         and all(c in "0123456789abcdef" for c in gateway["commit"])),
        ("gateway.code_sha256", hex64(gateway.get("code_sha256"))),
        ("freeze.path", isinstance(freeze.get("path"), str) and not os.path.isabs(freeze["path"])),
        ("freeze.sha256", hex64(freeze.get("sha256"))),
        ("ollama.version", isinstance(ollama.get("version"), str) and bool(ollama["version"])),
        ("ollama.releases", isinstance(ollama.get("releases"), dict) and bool(ollama["releases"])),
        ("model.name", isinstance(model.get("name"), str) and bool(model["name"])
         and not model["name"].endswith("cloud")),
        ("model.digest", hex64(model.get("digest"))),
        ("model.seed", type(pins.get("seed")) is int and 0 <= pins["seed"] < 2 ** 31),
    )
    for name, ok in checks:
        if not ok:
            raise Refused("pins.json: %s is not filled in yet (or is not valid); this kit cannot install until it is"
                          % name)
    for arch, release in ollama["releases"].items():
        if not (isinstance(release, dict) and isinstance(release.get("file"), str) and hex64(release.get("sha256"))
                and "/" not in release["file"]):
            raise Refused("pins.json: ollama.releases.%s needs a file name and its sha256" % arch)
    return {"gateway": gateway, "freeze": freeze, "ollama": ollama, "model": model, "seed": pins["seed"]}


# ---------------------------------------------------------------------------------------------------------------------
# The pure parts: addresses, file texts. Each is a function of the pins and the arguments, so the tests read them.

def private_address(value, what):
    try:
        address = ipaddress.ip_address(value)
    except ValueError:
        raise Refused("%s must be an IP address, not a name: %r" % (what, value)) from None
    if not any(address in network for network in PRIVATE_NETWORKS):
        raise Refused("%s %s is not a private clinic address (10/8, 172.16/12, 192.168/16, fc00::/7)" % (what, address))
    return str(address)


def gateway_unit(carlos_ip, commit):
    gateway = "%s/current/%s" % (OPT, GATEWAY_RELATIVE)
    # -E -s -B, not -I: the gateway imports its sibling modules from its own folder, which -I would leave off sys.path.
    python = "/usr/bin/python3 -E -s -B %s/openrouter_agent.py" % gateway
    return """\
# Written by the CARLOS clinic AI kit (install.sh). Do not edit: a re-run of install.sh rewrites it.
[Unit]
Description=CARLOS clinic AI gateway (frozen %(commit)s)
Requires=%(ollama)s %(firewall)s
After=%(ollama)s %(firewall)s network-online.target
Wants=network-online.target

[Service]
User=%(user)s
Group=%(user)s
Environment=PYTHONDONTWRITEBYTECODE=1
# The model is checked (listed, frozen digest, local) before the listener opens.
ExecStartPre=%(python)s check --config %(config)s
ExecStart=%(python)s serve --config %(config)s
Restart=on-failure
RestartSec=10
UMask=0077
NoNewPrivileges=yes
ProtectSystem=strict
ProtectHome=yes
PrivateTmp=yes
PrivateDevices=yes
ProtectKernelTunables=yes
ProtectKernelModules=yes
ProtectControlGroups=yes
RestrictAddressFamilies=AF_INET AF_INET6 AF_UNIX
# The gateway can reach the local model and the CARLOS host, and nothing else, even if the firewall is wrong.
IPAddressDeny=any
IPAddressAllow=localhost %(carlos)s

[Install]
WantedBy=multi-user.target
""" % {"commit": commit[:12], "ollama": OLLAMA_UNIT, "firewall": FIREWALL_UNIT, "user": GATEWAY_USER,
       "python": python, "config": CONFIG, "carlos": carlos_ip}


def ollama_unit(version):
    return """\
# Written by the CARLOS clinic AI kit (install.sh). Do not edit: a re-run of install.sh rewrites it.
[Unit]
Description=Ollama %(version)s for the CARLOS clinic AI gateway (loopback only)
After=network-online.target

[Service]
User=%(user)s
Group=%(user)s
# The same environment as the gateway's serve-local-model.sh: loopback, no cloud models, one request at a time.
Environment=HOME=%(home)s
Environment=OLLAMA_MODELS=%(models)s
Environment=OLLAMA_HOST=%(address)s
Environment=OLLAMA_NO_CLOUD=1
Environment=OLLAMA_NUM_PARALLEL=1
Environment=OLLAMA_MAX_LOADED_MODELS=1
Environment=OLLAMA_MAX_QUEUE=1
ExecStart=%(opt)s/ollama/%(version)s/bin/ollama serve
Restart=on-failure
RestartSec=5
NoNewPrivileges=yes
ProtectSystem=full
# The kit's own Ollama home and model store, never a clinic Ollama's own store.
ReadWritePaths=%(home)s
ProtectHome=yes
PrivateTmp=yes
# No network but this machine's own. install.sh opens it only while it pulls the model (a drop-in under /run, which a
# reboot also removes), as the IT runbook's step 6 asks: outbound internet for the model pull only, then closed.
IPAddressDeny=any
IPAddressAllow=localhost

[Install]
WantedBy=multi-user.target
""" % {"version": version, "user": OLLAMA_USER, "home": OLLAMA_HOME, "models": OLLAMA_MODELS,
       "address": OLLAMA_ADDRESS, "opt": OPT}


def close_pull_window(host, say):
    """Closes a model-pull window that an earlier run left open (it was killed mid-pull, so its `finally` never ran):
    removes the drop-in and restarts the local Ollama without it. Every install and enable starts with this, before
    anything else can return early. True when one was open."""
    if not host.exists(PULL_DROP_IN):
        return False
    host.remove(PULL_DROP_IN)
    host.run(["systemctl", "daemon-reload"])
    if host.run(["systemctl", "is-active", "--quiet", OLLAMA_UNIT], check=False)[0] == 0:
        host.run(["systemctl", "restart", OLLAMA_UNIT])
    say("   closed a model-pull window an earlier run left open: the local Ollama has no outbound internet again")
    return True


STOP_SIGNALS = (signal.SIGHUP, signal.SIGTERM)


def stop_on_signals():
    """SIGHUP (a dropped ssh session during the hours-long pull) and SIGTERM end Python without unwinding, so the pull
    window's `finally` would never close it. The first one becomes an exception instead, and any after it is ignored
    while that cleanup runs. Returns the handlers it replaced, for main() to put back."""
    def stop(signum, frame):
        for number in STOP_SIGNALS:
            signal.signal(number, signal.SIG_IGN)
        raise Refused("stopped by %s before the install finished; what it had opened was closed again. Run install.sh "
                      "again" % signal.Signals(signum).name)
    return {number: signal.signal(number, stop) for number in STOP_SIGNALS}


PULL_WINDOW = """\
# Written by the CARLOS clinic AI kit while it pulls the pinned model; removed again right after.
[Service]
IPAddressDeny=
"""


def firewall_rules(carlos_ip):
    """One nftables table of its own, so uninstall removes exactly these rules and nothing of the clinic's.

    A packet passes every table's hooks: an accept elsewhere (ufw, the clinic's own rules) cannot undo a drop here."""
    family = "ip6" if ipaddress.ip_address(carlos_ip).version == 6 else "ip"
    return """\
# Written by the CARLOS clinic AI kit (install.sh). Loaded by %(unit)s.
table inet %(table)s
delete table inet %(table)s
table inet %(table)s {
    chain input {
        type filter hook input priority filter; policy accept;
        tcp dport %(port)d %(family)s saddr %(carlos)s accept
        tcp dport %(port)d drop
        tcp dport 11434 iifname != "lo" drop
    }
}
""" % {"unit": FIREWALL_UNIT, "table": NFT_TABLE, "port": GATEWAY_PORT, "family": family, "carlos": carlos_ip}


def firewall_unit():
    return """\
# Written by the CARLOS clinic AI kit (install.sh). Do not edit: a re-run of install.sh rewrites it.
[Unit]
Description=CARLOS clinic AI firewall rules (nftables table %(table)s)
Before=%(gateway)s
After=network-pre.target

[Service]
Type=oneshot
RemainAfterExit=yes
ExecStart=/usr/sbin/nft -f %(rules)s
ExecStop=/usr/sbin/nft delete table inet %(table)s

[Install]
WantedBy=multi-user.target
""" % {"table": NFT_TABLE, "gateway": GATEWAY_UNIT, "rules": FIREWALL_RULES}


def gateway_config(pins, listen, previous=None):
    """gateway.json, every value but the key material. The CARLOS certificate's pin is kept from a previous config: it is
    set by `--enable`, once the IT person has the CARLOS certificate."""
    config = {
        "upstream": "ollama",
        "model": pins["model"]["name"],
        "ollama_url": OLLAMA_URL,
        "ollama_digest": pins["model"]["digest"],
        "seed": pins["seed"],
        "listen_address": listen,
        "port": GATEWAY_PORT,
        "tls_certificate": SERVER_CERTIFICATE,
        "tls_key": SERVER_KEY,
        "client_certificate": CLIENT_CERTIFICATE,
        # Written out, though they are the frozen gateway's defaults, so the file says what the pilot runs.
        "prescreen": True,
        "prescreen_fence": False,
    }
    pin = (previous or {}).get("client_certificate_sha256")
    if hex64(pin):
        config["client_certificate_sha256"] = pin
    return config


def certificate_pin(pem_text):
    """The sha256 of the DER form of exactly one PEM certificate: the gateway's own client_certificate_sha256 rule."""
    if pem_text.count("-----BEGIN CERTIFICATE-----") != 1:
        raise Refused("the CARLOS certificate file must hold exactly one certificate")
    try:
        der = ssl.PEM_cert_to_DER_cert(pem_text.strip() + "\n")
    except ValueError:
        raise Refused("the CARLOS certificate file is not a PEM certificate") from None
    return hashlib.sha256(der).hexdigest()


def kit_sum_lines(kit=KIT):
    """`<sha256>  <path>` for every file the kit ships (tests and caches excluded), sorted: SHA256SUMS's content."""
    lines = []
    for folder, folders, files in os.walk(kit):
        folders[:] = sorted(f for f in folders if f not in ("__pycache__", "tests"))
        for name in sorted(files):
            relative = os.path.relpath(os.path.join(folder, name), kit)
            if relative in NOT_SUMMED or name.endswith(".pyc"):
                continue
            lines.append("%s  %s" % (sha256_file(os.path.join(folder, name)), relative))
    return sorted(lines, key=lambda line: line[66:])


def sums_problems(kit=KIT):
    """What differs from the kit's SHA256SUMS. It guards against a partial or damaged copy; the pins it covers are checked
    again on their own (the freeze, the Ollama release, the model digest)."""
    path = os.path.join(kit, SUMS)
    if not os.path.isfile(path):
        return ["the kit has no %s" % SUMS]
    with open(path, encoding="utf-8") as handle:
        listed = sorted(line.rstrip("\n") for line in handle if line.strip())
    now = kit_sum_lines(kit)
    if listed == now:
        return []
    listed_paths = {line[66:]: line for line in listed}
    now_paths = {line[66:]: line for line in now}
    problems = []
    for name in sorted(set(listed_paths) | set(now_paths)):
        if name not in now_paths:
            problems.append("%s is missing" % name)
        elif name not in listed_paths:
            problems.append("%s is not in %s" % (name, SUMS))
        elif listed_paths[name] != now_paths[name]:
            problems.append("%s differs from %s" % (name, SUMS))
    return problems


# ---------------------------------------------------------------------------------------------------------------------
# The machine. Every action goes through Host, so the tests run the whole install against a fake one.

class Host:
    def __init__(self, log=print):
        self.log = log

    def euid(self):
        return os.geteuid()

    def machine(self):
        return os.uname().machine

    def run(self, argv, check=True, env=None, timeout=600):
        merged = dict(os.environ, LC_ALL="C", **(env or {}))
        try:
            result = subprocess.run(argv, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, universal_newlines=True,
                                    env=merged, timeout=timeout)
        except FileNotFoundError:
            if check:
                raise Refused("%s is not installed" % argv[0]) from None
            return 127, ""
        if check and result.returncode != 0:
            raise Refused("%s failed (exit %d): %s" % (" ".join(argv[:3]), result.returncode,
                                                         (result.stdout or "").strip()[-300:]))
        return result.returncode, result.stdout or ""

    def exists(self, path):
        return os.path.lexists(path)

    def read(self, path):
        try:
            with open(path, encoding="utf-8") as handle:
                return handle.read()
        except (FileNotFoundError, NotADirectoryError):
            return None

    def write(self, path, text, mode=0o644, owner=None):
        """Atomic: a temporary file in the same folder, its mode and owner set, then renamed over the target."""
        folder = os.path.dirname(path)
        handle, temporary = tempfile.mkstemp(prefix=".kit.", dir=folder)
        try:
            with os.fdopen(handle, "w", encoding="utf-8") as output:
                output.write(text)
            os.chmod(temporary, mode)
            if owner:
                shutil.chown(temporary, owner, owner)
            os.replace(temporary, path)
        except BaseException:
            if os.path.exists(temporary):
                os.unlink(temporary)
            raise

    def makedirs(self, path, mode=0o755, owner=None):
        os.makedirs(path, exist_ok=True)
        os.chmod(path, mode)
        if owner:
            shutil.chown(path, owner, owner)

    def copy(self, source, target, mode=0o644):
        shutil.copyfile(source, target)
        os.chmod(target, mode)

    def symlink(self, target, link):
        temporary = link + ".kit-new"
        if os.path.lexists(temporary):
            os.unlink(temporary)
        os.symlink(target, temporary)
        os.replace(temporary, link)

    def remove(self, path):
        if os.path.lexists(path):
            os.unlink(path)

    def remove_tree(self, path):
        shutil.rmtree(path)

    def rename(self, source, target):
        os.rename(source, target)

    def sha256(self, path):
        return sha256_file(path)

    def user_exists(self, name):
        return self.run(["getent", "passwd", name], check=False)[0] == 0

    def http(self, method, path, body=None, timeout=30):
        """JSON to and from the local Ollama only (loopback; the URL is fixed)."""
        data = json.dumps(body).encode("utf-8") if body is not None else None
        request = urllib.request.Request(OLLAMA_URL + path, data=data, method=method,
                                         headers={"Content-Type": "application/json"})
        with urllib.request.urlopen(request, timeout=timeout) as response:
            raw = response.read().decode("utf-8")
        return json.loads(raw) if raw.strip() else {}

    def download(self, url, target):
        with urllib.request.urlopen(url, timeout=60) as response, open(target, "wb") as output:
            shutil.copyfileobj(response, output)

    def sleep(self, seconds):
        time.sleep(seconds)

    def owner_and_mode(self, path):
        import pwd
        info = os.lstat(path)
        try:
            owner = pwd.getpwuid(info.st_uid).pw_name
        except KeyError:
            owner = str(info.st_uid)
        return owner, info.st_mode & 0o7777

    def ask(self, prompt):
        try:
            return input(prompt).strip()
        except EOFError:
            return ""

    def now(self):
        return datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")

    def hardware_items(self, model_path):
        sys.path.insert(0, KIT)
        import check_hardware
        return check_hardware.run_checks(check_hardware.System(), model_path)

    def addresses(self):
        """Every IP address on an interface now, as strings."""
        code, out = self.run(["ip", "-j", "addr", "show"], check=False)
        if code != 0:
            return []
        try:
            links = json.loads(out or "[]")
        except ValueError:
            return []
        return [info.get("local") for link in links for info in link.get("addr_info") or [] if info.get("local")]


# ---------------------------------------------------------------------------------------------------------------------
# The steps.

class Installer:
    def __init__(self, host, pins, kit=KIT, repo=REPO, say=print):
        self.host, self.pins, self.kit, self.repo, self.say = host, pins, kit, repo, say
        self.version = pins["ollama"]["version"]
        self.commit = pins["gateway"]["commit"]

    def step(self, text):
        self.say("== " + text)

    # 1. Preconditions ------------------------------------------------------------------------------------------------
    def preconditions(self, carlos_ip, listen, skip_hardware=False):
        self.step("1. preconditions")
        if self.host.euid() != 0:
            raise Refused("run install.sh with sudo")
        close_pull_window(self.host, self.say)
        carlos_ip = private_address(carlos_ip, "--carlos-ip")
        listen = private_address(listen, "--listen")
        if carlos_ip == listen:
            raise Refused("--carlos-ip and --listen are the same address: the AI machine is not the CARLOS host")
        if listen not in self.host.addresses():
            raise Refused("--listen %s is not on any interface of this machine now" % listen)
        problems = sums_problems(self.kit)
        if problems:
            raise Refused("the kit's files do not match %s: %s" % (SUMS, "; ".join(problems[:5])))
        if not skip_hardware:
            failed = [item["id"] for item in self.host.hardware_items(None) if item["status"] == "FAIL"]
            if failed:
                raise Refused("check-hardware.sh fails on: %s (run it to see why)" % ", ".join(failed))
        if self.host.run(["systemctl", "is-active", "--quiet", "ollama.service"], check=False)[0] == 0:
            raise Refused("another Ollama (ollama.service) is running: stop and disable it first; this kit runs its own "
                          "pinned one")
        return carlos_ip, listen

    # 2. Users and folders ----------------------------------------------------------------------------------------------
    def users(self):
        self.step("2. users and folders")
        # Users this kit created, kept across re-runs: uninstall removes only these, never an ollama user it found. An
        # entry whose user is gone is dropped: a same-named user made later is not this kit's.
        previous = json.loads(self.host.read(RECORD) or "{}").get("created_users") or []
        self.created_users = [name for name in previous if self.host.user_exists(name)]
        self.host.makedirs(STATE, 0o755)
        if not self.host.user_exists(OLLAMA_USER):
            self.host.run(["useradd", "--system", "--user-group", "--home-dir", OLLAMA_HOME, "--no-create-home",
                           "--shell", "/usr/sbin/nologin", OLLAMA_USER])
            self.created_users.append(OLLAMA_USER)
        # The kit's own store, whoever's `ollama` user runs it (the unit sets HOME and OLLAMA_MODELS to it).
        self.host.makedirs(OLLAMA_HOME, 0o750, OLLAMA_USER)
        self.host.makedirs(OLLAMA_MODELS, 0o750, OLLAMA_USER)
        if not self.host.user_exists(GATEWAY_USER):
            self.host.run(["useradd", "--system", "--user-group", "--no-create-home", "--home-dir", "/nonexistent",
                           "--shell", "/usr/sbin/nologin", GATEWAY_USER])
            self.created_users.append(GATEWAY_USER)
        for path, mode, owner in ((OPT, 0o755, None), (OPT + "/ollama", 0o755, None), (STATE, 0o755, None),
                                  (LOG_DIR, 0o750, None), (ETC, 0o700, GATEWAY_USER), (TLS, 0o700, GATEWAY_USER)):
            self.host.makedirs(path, mode, owner)

    # 3. Ollama, the pinned release -------------------------------------------------------------------------------------
    def ollama(self, release_dir=None):
        self.step("3. Ollama %s (pinned release, checked by sha256)" % self.version)
        arch = {"x86_64": "amd64", "aarch64": "arm64"}.get(self.host.machine())
        release = self.pins["ollama"]["releases"].get(arch or "")
        if release is None:
            raise Refused("pins.json has no Ollama release for this processor (%s)" % self.host.machine())
        target = "%s/ollama/%s" % (OPT, self.version)
        marker = target + "/.kit-release-sha256"
        if (self.host.read(marker) or "").strip() == release["sha256"]:
            self.say("   already installed")
            return
        source = os.path.join(release_dir or os.path.join(self.kit, "downloads"), release["file"])
        if not self.host.exists(source):
            if not release.get("url"):
                raise Refused("the Ollama release %s is not in the kit and pins.json gives no URL" % release["file"])
            self.host.makedirs(os.path.dirname(source), 0o755)
            self.say("   downloading %s" % release["url"])
            self.host.download(release["url"], source)
        if self.host.sha256(source) != release["sha256"]:
            raise Refused("the Ollama release %s does not match its pinned sha256" % release["file"])
        if self.host.exists(target):
            self.host.remove_tree(target)
        self.host.makedirs(target, 0o755)
        self.host.run(["tar", "--no-same-owner", "--no-same-permissions", "-C", target, "-xf", source])
        if not self.host.exists(target + "/bin/ollama"):
            raise Refused("the Ollama release did not hold bin/ollama")
        self.host.write(marker, release["sha256"] + "\n")

    # 4. Services and the firewall ------------------------------------------------------------------------------------------
    def services(self, carlos_ip):
        self.step("4. services and firewall (gateway installed, not started)")
        self.host.write(FIREWALL_RULES, firewall_rules(carlos_ip), 0o644)
        for name, text in ((FIREWALL_UNIT, firewall_unit()), (OLLAMA_UNIT, ollama_unit(self.version)),
                           (GATEWAY_UNIT, gateway_unit(carlos_ip, self.commit))):
            self.host.write(os.path.join(UNIT_DIR, name), text, 0o644)
        self.host.run(["systemctl", "daemon-reload"])
        self.host.run(["systemctl", "enable", FIREWALL_UNIT, OLLAMA_UNIT])
        self.host.run(["systemctl", "restart", FIREWALL_UNIT, OLLAMA_UNIT])
        self.wait_for_ollama()

    def wait_for_ollama(self, attempts=30):
        for _ in range(attempts):
            try:
                version = self.host.http("GET", "/api/version").get("version")
            except (OSError, ValueError):
                version = None
            if version is not None:
                if version != self.version:
                    raise Refused("the local Ollama reports version %s, not the pinned %s" % (version, self.version))
                return
            self.host.sleep(2)
        raise Refused("the local Ollama did not answer on %s" % OLLAMA_ADDRESS)

    # 5. The model ------------------------------------------------------------------------------------------------------
    def served_digest(self):
        name = self.pins["model"]["name"]
        for entry in self.host.http("GET", "/api/tags").get("models") or []:
            if name in (entry.get("name"), entry.get("model")):
                return entry.get("digest")
        return None

    def model(self, model_from=None):
        name, digest = self.pins["model"]["name"], self.pins["model"]["digest"]
        self.step("5. model %s, digest %s" % (name, digest[:12]))
        found = self.served_digest()
        if found == digest:
            self.say("   already present with the pinned digest")
            return
        if found is not None:
            self.host.http("DELETE", "/api/delete", {"model": name})
            raise Refused("the model on this machine had another digest (%s); it was removed. Run install.sh again to "
                          "fetch the pinned one" % str(found)[:12])
        if model_from:
            self.load_from_copy(model_from)
        else:
            self.pull(name)
        found = self.served_digest()
        if found != digest:
            if found is not None:
                self.host.http("DELETE", "/api/delete", {"model": name})
            raise Refused("the model fetched has digest %s, not the pinned %s; it was removed again"
                          % (str(found)[:12], digest[:12]))

    def pull(self, name):
        """The one time the local Ollama may reach the internet: a runtime drop-in lifts its IPAddressDeny for the pull,
        and is removed (and Ollama restarted without it) whatever the pull came to."""
        self.say("   pulling (outbound internet is open for the local Ollama until the pull ends)")
        self.host.makedirs(os.path.dirname(PULL_DROP_IN), 0o755)
        self.host.write(PULL_DROP_IN, PULL_WINDOW, 0o644)
        try:
            self.host.run(["systemctl", "daemon-reload"])
            self.host.run(["systemctl", "restart", OLLAMA_UNIT])
            self.wait_for_ollama()
            answer = self.host.http("POST", "/api/pull", {"model": name, "stream": False}, timeout=6 * 3600)
            if answer.get("status") != "success":
                raise Refused("the model pull did not succeed: %s" % str(answer.get("error") or answer)[:200])
        finally:
            # A first SIGHUP/SIGTERM arriving here would raise between removing the drop-in and restarting Ollama,
            # leaving the running Ollama with the window open and no drop-in for the next run to find. Held until the
            # window is closed, then delivered (and refused) as usual.
            held = signal.pthread_sigmask(signal.SIG_BLOCK, STOP_SIGNALS)
            try:
                self.host.remove(PULL_DROP_IN)
                self.host.run(["systemctl", "daemon-reload"])
                self.host.run(["systemctl", "restart", OLLAMA_UNIT])
                self.wait_for_ollama()
            finally:
                signal.pthread_sigmask(signal.SIG_SETMASK, held)
        self.say("   pull finished; outbound internet closed again for the local Ollama")

    def load_from_copy(self, folder):
        """The encrypted-USB route (B4): an Ollama `models` folder (manifests/ and blobs/), copied in, then checked by
        the same digest as a pull."""
        for part in ("manifests", "blobs"):
            if not os.path.isdir(os.path.join(folder, part)):
                raise Refused("--model-from %s is not an Ollama models folder (no %s/)" % (folder, part))
        models = OLLAMA_MODELS
        self.host.makedirs(models, 0o750, OLLAMA_USER)
        self.host.run(["cp", "-R", "--no-preserve=ownership", os.path.join(folder, "manifests"),
                       os.path.join(folder, "blobs"), models + "/"])
        self.host.run(["chown", "-R", "%s:%s" % (OLLAMA_USER, OLLAMA_USER), models])
        self.host.run(["systemctl", "restart", OLLAMA_UNIT])
        self.wait_for_ollama()

    # 6. The gateway, as frozen -------------------------------------------------------------------------------------------
    def gateway(self):
        target = "%s/%s" % (OPT, self.commit[:12])
        self.step("6. gateway %s, checked against the freeze" % self.commit[:12])
        freeze = os.path.join(self.repo, self.pins["freeze"]["path"])
        if not self.host.exists(freeze) or self.host.sha256(freeze) != self.pins["freeze"]["sha256"]:
            raise Refused("the freeze file %s is missing or not the pinned one" % self.pins["freeze"]["path"])
        frozen = json.loads(self.host.read(freeze))
        recorded = (frozen.get("gateway_identity") or {}).get("code_sha256")
        if recorded != self.pins["gateway"]["code_sha256"]:
            raise Refused("the freeze's gateway code identity is not the one pins.json names")
        local = frozen.get("local_confirmation") or {}
        for field, pinned in (("digest", self.pins["model"]["digest"]), ("seed", self.pins["seed"]),
                              ("ollama_version", self.version)):
            if field in local and local[field] != pinned and not self.pins["model"].get("test_only"):
                raise Refused("the freeze's local %s differs from pins.json's" % field)
        source = os.path.join(self.repo, GATEWAY_RELATIVE)
        # Rebuilt from the kit's own copy on every run (nothing already on the box is trusted), in a staging folder that
        # replaces the installed one only once the freeze check has passed: a refused re-run leaves the working gateway.
        staging = target + ".kit-new"
        gateway_dir = os.path.join(staging, GATEWAY_RELATIVE)
        resources_dir = os.path.join(staging, RESOURCES_RELATIVE)
        if self.host.exists(staging):
            self.host.remove_tree(staging)
        for folder in (staging, os.path.join(staging, "tools"), gateway_dir, os.path.join(staging, "src"),
                       os.path.join(staging, "src", "main"), os.path.join(staging, "src", "main", "resources"),
                       os.path.join(staging, "src", "main", "resources", "clinical"), resources_dir):
            self.host.makedirs(folder, 0o755)
        # Every top-level file of the gateway folder: the freeze names each .py, .txt and .json, and its check counts a
        # missing or an added one. The folders under it (tests, screenshots, quality data) are not read at run time.
        for name in sorted(os.listdir(source)):
            path = os.path.join(source, name)
            if os.path.isfile(path) and not os.path.islink(path):
                self.host.copy(path, os.path.join(gateway_dir, name), 0o644)
        for name in RESOURCES:
            self.host.copy(os.path.join(self.repo, RESOURCES_RELATIVE, name), os.path.join(resources_dir, name), 0o644)
        seed_dir = staging
        for part in os.path.dirname(SEED_RELATIVE).split(os.sep):
            seed_dir = os.path.join(seed_dir, part)
            self.host.makedirs(seed_dir, 0o755)
        self.host.copy(os.path.join(self.repo, SEED_RELATIVE), os.path.join(staging, SEED_RELATIVE), 0o644)
        code, out = self.host.run(["/usr/bin/python3", "-I", "-B", os.path.join(self.repo, FREEZE_TOOL), "gateway",
                                   "--freeze", freeze, "--gateway-dir", gateway_dir], check=False)
        if code != 0 or "GATEWAY FROZEN" not in out:
            self.host.remove_tree(staging)
            raise Refused("the installed gateway is not the frozen one: %s" % out.strip()[-400:])
        # As the gateway user, as `serve` will run: the notes it parses at start are there and match its corpus.
        # -I: with -c the current folder would come first on sys.path; the gateway folder is put there explicitly.
        code, out = self.host.run(["runuser", "-u", GATEWAY_USER, "--", "/usr/bin/python3", "-I", "-B", "-c",
                                   NOTES_CHECK, gateway_dir], check=False)
        if code != 0 or "GATEWAY NOTES:" not in out:
            self.host.remove_tree(staging)
            raise Refused("the installed gateway could not read its committed FAKE notes, so it would not start: %s"
                          % out.strip()[-400:])
        # The working copy is set aside, not deleted, until the checked one is in place. `current` points at nothing
        # only between the two renames, not for a whole tree removal; and the gateway then fails closed (it cannot
        # start). A run that dies there leaves `.kit-old`, which the next run clears before it renames again.
        aside = target + ".kit-old"
        if self.host.exists(aside):
            self.host.remove_tree(aside)
        if self.host.exists(target):
            self.host.rename(target, aside)
        self.host.rename(staging, target)
        self.host.symlink(self.commit[:12], OPT + "/current")
        if self.host.exists(aside):
            self.host.remove_tree(aside)
        return recorded

    # 7. The config ---------------------------------------------------------------------------------------------------
    def config(self, listen):
        self.step("7. config (no keys are made here: IT key runbook, steps 1 to 4)")
        previous = None
        text = self.host.read(CONFIG)
        if text:
            try:
                previous = json.loads(text)
            except ValueError:
                previous = None
        config = gateway_config(self.pins, listen, previous)
        self.host.write(CONFIG, json.dumps(config, indent=2, sort_keys=True) + "\n", 0o600, GATEWAY_USER)
        return config

    def record(self, carlos_ip, listen, code_sha256, enabled=False, pin=None):
        units = {name: hashlib.sha256((self.host.read(os.path.join(UNIT_DIR, name)) or "").encode("utf-8")).hexdigest()
                 for name in (OLLAMA_UNIT, GATEWAY_UNIT, FIREWALL_UNIT)}
        record = {"record": "carlos-clinic-ai-install", "format": RECORD_FORMAT, "written_at": self.host.now(),
                  "gateway": {"commit": self.commit, "code_sha256": code_sha256, "path": OPT + "/current"},
                  "freeze": self.pins["freeze"],
                  "ollama": {"version": self.version},
                  "model": dict(self.pins["model"]), "seed": self.pins["seed"],
                  "carlos_ip": carlos_ip, "listen": listen, "port": GATEWAY_PORT,
                  "units_sha256": units, "firewall_sha256": hashlib.sha256(
                      (self.host.read(FIREWALL_RULES) or "").encode("utf-8")).hexdigest(),
                  "gateway_enabled": enabled, "carlos_certificate_sha256": pin,
                  "created_users": sorted(set(getattr(self, "created_users", []))),
                  "pins_file": self.pins.get("pins_file"),
                  "test_only": bool(self.pins["model"].get("test_only"))
                  or not (self.pins.get("pins_file") or {}).get("kit_own", True)}
        self.host.write(RECORD, json.dumps(record, indent=2, sort_keys=True) + "\n", 0o644)
        return record

    # The whole install ---------------------------------------------------------------------------------------------
    def install(self, carlos_ip, listen, release_dir=None, model_from=None, skip_hardware=False):
        carlos_ip, listen = self.preconditions(carlos_ip, listen, skip_hardware)
        self.users()
        self.ollama(release_dir)
        self.services(carlos_ip)
        self.model(model_from)
        code_sha256 = self.gateway()
        config = self.config(listen)
        pin = config.get("client_certificate_sha256")
        enabled = self.host.run(["systemctl", "is-enabled", "--quiet", GATEWAY_UNIT], check=False)[0] == 0
        if enabled:
            # A re-run after --enable: restart so the gateway serves the (re)checked files.
            self.host.run(["systemctl", "restart", GATEWAY_UNIT])
        self.record(carlos_ip, listen, code_sha256, enabled, pin)
        if enabled:
            self.say("INSTALLED: checked and repaired; the gateway was restarted. clinic.gateway_code_sha256=%s"
                     % code_sha256)
        else:
            self.say("INSTALLED: the gateway stays off until the keys exist. Next: IT key runbook steps 1 to 4, then "
                     "sudo install.sh --enable --carlos-certificate <CARLOS's certificate>. "
                     "clinic.gateway_code_sha256=%s" % code_sha256)
        return code_sha256

    def enable(self, carlos_certificate):
        self.step("enable: the CARLOS certificate, the gateway's own check, then start")
        if self.host.euid() != 0:
            raise Refused("run install.sh with sudo")
        close_pull_window(self.host, self.say)
        record_text = self.host.read(RECORD)
        if not record_text:
            raise Refused("install.sh has not run on this machine yet")
        record = json.loads(record_text)
        for path, what in ((SERVER_KEY, "this machine's key"), (SERVER_CERTIFICATE, "this machine's certificate")):
            if not self.host.exists(path):
                raise Refused("%s is not at %s yet: IT key runbook, step 1" % (what, path))
        if carlos_certificate:
            pem = self.host.read(carlos_certificate)
            if pem is None:
                raise Refused("cannot read %s" % carlos_certificate)
            pin = certificate_pin(pem)
            self.host.write(CLIENT_CERTIFICATE, pem, 0o644, GATEWAY_USER)
        else:
            pem = self.host.read(CLIENT_CERTIFICATE)
            if pem is None:
                raise Refused("give --carlos-certificate <file>: the CARLOS certificate (never its key)")
            pin = certificate_pin(pem)
        config = json.loads(self.host.read(CONFIG))
        if "api_key" in config:
            raise Refused("gateway.json holds an api_key: a local-model gateway must not")
        config["client_certificate_sha256"] = pin
        self.host.write(CONFIG, json.dumps(config, indent=2, sort_keys=True) + "\n", 0o600, GATEWAY_USER)
        gateway = "%s/current/%s/openrouter_agent.py" % (OPT, GATEWAY_RELATIVE)
        code, out = self.host.run(["runuser", "-u", GATEWAY_USER, "--", "/usr/bin/python3", "-E", "-s", "-B", gateway,
                                   "check", "--config", CONFIG], check=False)
        if code != 0:
            raise Refused("the gateway's own check refused the config: %s" % out.strip()[-300:])
        self.host.run(["systemctl", "enable", GATEWAY_UNIT])
        self.host.run(["systemctl", "restart", GATEWAY_UNIT])
        for _ in range(15):
            if self.host.run(["systemctl", "is-active", "--quiet", GATEWAY_UNIT], check=False)[0] == 0:
                break
            self.host.sleep(2)
        else:
            raise Refused("the gateway did not start: journalctl -u %s" % GATEWAY_UNIT)
        record.update(gateway_enabled=True, carlos_certificate_sha256=pin, enabled_at=self.host.now())
        self.host.write(RECORD, json.dumps(record, indent=2, sort_keys=True) + "\n", 0o644)
        self.say("ENABLED: the gateway serves %s:%d to the CARLOS certificate %s only. Next: IT key runbook steps 5 to 7, "
                 "then the smoke test." % (record["listen"], GATEWAY_PORT, pin[:12]))


def spki_pin(public_pem):
    """sha256 of the DER SubjectPublicKeyInfo in a PEM public key: the runbook's
    `openssl pkey -in ai-machine.key -pubout -outform DER | sha256sum`, without piping binary through a shell."""
    import base64
    lines = [line.strip() for line in public_pem.strip().splitlines()]
    if not lines or lines[0] != "-----BEGIN PUBLIC KEY-----" or lines[-1] != "-----END PUBLIC KEY-----":
        raise Refused("openssl did not print a public key")
    return hashlib.sha256(base64.b64decode("".join(lines[1:-1]), validate=True)).hexdigest()


def make_key(host, say):
    """IT key runbook step 1 on the installed paths: this machine's key and certificate, made here by the gateway user
    and never copied. Refuses when a key is already there: a key is replaced only by the runbook's "Replacing a key"."""
    if host.euid() != 0:
        raise Refused("run keys-ai-machine.sh with sudo")
    record_text = host.read(RECORD)
    if not record_text:
        raise Refused("install.sh has not run on this machine yet")
    record = json.loads(record_text)
    if host.exists(SERVER_KEY) or host.exists(SERVER_CERTIFICATE):
        raise Refused("this machine already has a key (%s). A key is never overwritten: to replace it, follow the IT "
                      "key runbook, \"Replacing a key\"" % SERVER_KEY)
    listen = private_address(record.get("listen"), "the recorded --listen address")
    # Made by the gateway user itself, so the key is its own from the first byte (openssl writes it with mode 600).
    host.run(["runuser", "-u", GATEWAY_USER, "--", "openssl", "req", "-x509", "-newkey", "ec", "-pkeyopt",
              "ec_paramgen_curve:P-256", "-nodes", "-keyout", SERVER_KEY, "-out", SERVER_CERTIFICATE, "-days", "730",
              "-subj", "/CN=Clinic AI machine", "-addext", "subjectAltName=IP:%s" % listen])
    host.run(["chmod", "600", SERVER_KEY])
    host.run(["chmod", "644", SERVER_CERTIFICATE])
    owner, mode = host.owner_and_mode(SERVER_KEY)
    if owner != GATEWAY_USER or mode != 0o600:
        raise Refused("the new key is not %s's alone (owner %s, mode %o): stop and call Ben" % (GATEWAY_USER, owner, mode))
    pin = spki_pin(host.run(["openssl", "pkey", "-in", SERVER_KEY, "-pubout"])[1])
    expiry = host.run(["openssl", "x509", "-in", SERVER_CERTIFICATE, "-noout", "-enddate"])[1].strip()
    record.update(server_key_spki_sha256=pin, server_certificate_expiry=expiry.replace("notAfter=", ""),
                  key_made_at=host.now())
    host.write(RECORD, json.dumps(record, indent=2, sort_keys=True) + "\n", 0o644)
    say("KEY MADE on this machine (it never leaves it). For the pilot record (runbook step 1):")
    say("  server pin:          %s" % pin)
    say("  certificate expires: %s  (set a reminder 30 days before)" % expiry.replace("notAfter=", ""))
    say("Next: runbook step 2 on the CARLOS host, then copy only carlos-client.crt here and run "
        "sudo install.sh --enable --carlos-certificate <that file>")
    return pin


DESTROY_WORDS = "destroy the keys"


def uninstall(host, say, destroy_keys=False):
    """Removes what install.sh put on the machine, keeping the install record and the log (design §5).

    The model is removed through the local Ollama while it still runs. The keys and the config stay unless
    `destroy_keys` and a typed confirmation: a key is never restored, so a reinstall makes a new key and a new pin."""
    if host.euid() != 0:
        raise Refused("run uninstall.sh with sudo")
    record_text = host.read(RECORD)
    record = json.loads(record_text) if record_text else {}
    if destroy_keys and host.ask("Type '%s' to shred this machine's key and config: " % DESTROY_WORDS) != DESTROY_WORDS:
        raise Refused("the keys were not destroyed: the confirmation did not match. Nothing was removed")
    say("== 1. the model")
    model = (record.get("model") or {}).get("name")
    if model:
        try:
            host.http("DELETE", "/api/delete", {"model": model})
            say("   removed %s" % model)
        except (OSError, ValueError):
            say("   the local Ollama did not answer: the model files go with %s below" % OLLAMA_HOME)
    say("== 2. services and firewall")
    units = (GATEWAY_UNIT, OLLAMA_UNIT, FIREWALL_UNIT)
    host.run(["systemctl", "disable", "--now"] + list(units), check=False)  # the firewall unit's stop drops its table
    host.run(["nft", "delete", "table", "inet", NFT_TABLE], check=False)   # in case its unit was already gone
    for name in units:
        host.remove(os.path.join(UNIT_DIR, name))
    host.remove(PULL_DROP_IN)
    host.run(["systemctl", "daemon-reload"], check=False)
    say("== 3. files")
    # Only the kit's own store: a clinic Ollama's /usr/share/ollama is never touched.
    for path in (OPT, OLLAMA_HOME):
        if host.exists(path):
            host.remove_tree(path)
    created = list(record.get("created_users") or [])
    if OLLAMA_USER in created and host.user_exists(OLLAMA_USER):
        # No --remove: its home is the kit's store, removed above; nothing else of the user's is the kit's to delete.
        host.run(["userdel", OLLAMA_USER], check=False)
    if OLLAMA_USER in created and not host.user_exists(OLLAMA_USER):
        created.remove(OLLAMA_USER)
    if destroy_keys:
        say("== 4. keys and config (shredded)")
        for path in (SERVER_KEY, SERVER_CERTIFICATE, CLIENT_CERTIFICATE, CONFIG):
            if host.exists(path):
                host.run(["shred", "--remove", "--zero", path])
        if host.exists(ETC):
            host.remove_tree(ETC)
        if GATEWAY_USER in created and host.user_exists(GATEWAY_USER):
            host.run(["userdel", GATEWAY_USER], check=False)
        if GATEWAY_USER in created and not host.user_exists(GATEWAY_USER):
            created.remove(GATEWAY_USER)
    else:
        say("== 4. keys and config kept in %s (uninstall.sh --destroy-keys removes them)" % ETC)
    if record:
        # A user deleted here leaves the list: one made later under the same name is not this kit's to delete.
        record.update(uninstalled_at=host.now(), keys_destroyed=bool(destroy_keys), gateway_enabled=False,
                      created_users=sorted(created))
        host.write(RECORD, json.dumps(record, indent=2, sort_keys=True) + "\n", 0o644)
    say("UNINSTALLED: services, firewall rules, Ollama, the model and the gateway are gone; kept: %s and %s%s"
        % (RECORD, LOG, "" if destroy_keys else ", and the keys"))


def main(argv=None, host=None, out=None):
    out = out or sys.stdout
    parser = argparse.ArgumentParser(prog="install.sh", description="Install the CARLOS clinic AI machine (as root).")
    parser.add_argument("--carlos-ip", help="the CARLOS host's private IP")
    parser.add_argument("--listen", help="this machine's reserved private IP (a DHCP reservation or static)")
    parser.add_argument("--enable", action="store_true", help="after the IT key steps: pin the CARLOS certificate, "
                        "run the gateway's check and start it")
    parser.add_argument("--carlos-certificate", help="with --enable: the CARLOS client certificate (PEM; never a key)")
    parser.add_argument("--ollama-release-dir", help="a folder holding the pinned Ollama release file (default: the "
                        "kit's downloads/, else the pinned URL)")
    parser.add_argument("--model-from", help="an Ollama models folder copied from an encrypted USB drive, in place of "
                        "the pull (it is checked by the same digest)")
    parser.add_argument("--pins", default=os.path.join(KIT, "pins.json"),
                        help="TEST VMs ONLY, never in a clinic: another pins file (the kit's own is the one SHA256SUMS "
                        "covers)")
    parser.add_argument("--write-sums", action="store_true", help="kit maintainers: rewrite SHA256SUMS and stop")
    parser.add_argument("--make-key", action="store_true", help="(keys-ai-machine.sh) IT key runbook step 1: this "
                        "machine's key and certificate, made here")
    parser.add_argument("--uninstall", action="store_true", help="(uninstall.sh) remove everything but the install "
                        "record, the log and the keys")
    parser.add_argument("--destroy-keys", action="store_true", help="with --uninstall: also shred this machine's key "
                        "and config, after a typed confirmation")
    parser.add_argument("--test-model", nargs=2, metavar=("NAME", "DIGEST"),
                        help="TEST VMs ONLY, never in a clinic: install this small model in place of the pinned one")
    parser.add_argument("--skip-hardware-check", action="store_true",
                        help="TEST VMs ONLY, never in a clinic: a small VM fails the hardware check by design")
    args = parser.parse_args(argv)
    host = host or Host()

    def say(line):
        out.write(line + "\n")
        out.flush()
        try:
            if os.path.isdir(LOG_DIR) and host.euid() == 0:
                with open(LOG, "a", encoding="utf-8") as log:
                    log.write("%s %s\n" % (host.now(), line))
        except OSError:
            pass

    replaced = stop_on_signals()
    try:
        if args.write_sums:
            lines = kit_sum_lines()
            with open(os.path.join(KIT, SUMS), "w", encoding="utf-8") as handle:
                handle.write("\n".join(lines) + "\n")
            say("%s: %d files" % (SUMS, len(lines)))
            return 0
        if args.make_key:
            if args.carlos_ip or args.listen or args.enable or args.uninstall:
                raise Refused("keys-ai-machine.sh takes no other options")
            make_key(host, say)
            return 0
        if args.destroy_keys and not args.uninstall:
            raise Refused("--destroy-keys goes with uninstall.sh only")
        if args.uninstall:
            # Needs no pins: it removes what the record and the fixed paths say, whatever the kit's pins say now.
            if args.carlos_ip or args.listen or args.enable:
                raise Refused("uninstall takes no install options")
            uninstall(host, say, args.destroy_keys)
            return 0
        own_pins = os.path.realpath(args.pins) == os.path.realpath(os.path.join(KIT, "pins.json"))
        if args.test_model or args.skip_hardware_check or not own_pins:
            say("WARNING: a TEST-ONLY option is in use. This install is not a clinic install.")
        pins = load_pins(args.pins, args.test_model)
        # Which pins file was used, so the record shows an install from one SHA256SUMS does not cover.
        pins["pins_file"] = {"path": os.path.realpath(args.pins), "sha256": sha256_file(args.pins),
                             "kit_own": own_pins}
        installer = Installer(host, pins, say=say)
        if args.enable:
            if args.carlos_ip or args.listen:
                raise Refused("--enable takes no --carlos-ip or --listen: they were set by the install")
            installer.enable(args.carlos_certificate)
            return 0
        if not (args.carlos_ip and args.listen):
            raise Refused("give --carlos-ip <CARLOS host IP> and --listen <this machine's reserved IP>")
        installer.install(args.carlos_ip, args.listen, args.ollama_release_dir, args.model_from,
                          args.skip_hardware_check)
        return 0
    except Refused as refused:
        say("REFUSED: %s" % refused)
        return 1
    except OSError as error:
        # A missing file or a full disk: a refusal in the log too, not a bare traceback.
        say("REFUSED: %s: %s" % (type(error).__name__, error))
        return 1
    finally:
        for number, handler in replaced.items():
            signal.signal(number, handler)


if __name__ == "__main__":
    sys.exit(main())
