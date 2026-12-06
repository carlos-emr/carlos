# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later
"""Prepare public release inputs or export aggregate results from a disposable lifecycle cell."""
import argparse
import json
import os
from pathlib import Path
import re
import subprocess
import sys

SOURCE = Path.cwd()
sys.path.insert(0, str(SOURCE / "scripts/ci"))

import release_verification as gate
from lifecycle_baselines import BASELINE_TAGS, required_baselines
from package_lifecycle import CELL_ASSERTIONS, validate_config, validate_inventory

RELEASE = "91ff0b4d243e466d5cd947362cd6e20ef342b1f7"
WAR = "carlos-2026.08.0-beta11-SNAPSHOT.war"
PREFIXES = {"emr": "carlos-emr_", "drugref": "carlos-emr-drugref_", "ctl": "carlos-ctl_"}


def prepare(private_dir, temp_dir):
    pins = gate.read_json(SOURCE / "docs/testing/release-2026.08-lifecycle-baselines.json")
    packages = {"target": {}}
    for baseline in required_baselines(pins):
        tag = baseline["tag"]
        directory = private_dir / tag
        directory.mkdir(mode=0o700)
        packages[tag] = {}
        for role, prefix in PREFIXES.items():
            asset, = [a for a in baseline["assets"] if a["name"].startswith(prefix) and a["name"].endswith(".deb")]
            name = asset["name"]
            url = "https://github.com/carlos-emr/carlos/releases/download/" + tag + "/" + name
            if name != Path(name).name or asset["url"] != url:
                raise ValueError("Invalid published asset location")
            path = directory / name
            subprocess.run(["curl", "--silent", "--show-error", "--fail", "--location", "--proto", "=https",
                            "--retry", "3", "--retry-all-errors", "--max-time", "420", "--output", str(path), url],
                           check=True)
            if path.stat().st_size != asset["bytes"] or gate.digest(path) != asset["sha256"]:
                raise ValueError("Published asset differs from the release manifest: " + name)
            packages[tag][role] = {"path": str(path), "sha256": asset["sha256"]}
    for role, prefix in PREFIXES.items():
        path, = (temp_dir / "candidates").glob(prefix + "*.deb")
        packages["target"][role] = {"path": str(path), "sha256": gate.digest(path)}
    browser = Path(subprocess.check_output(
        ["node", "-p", "require('playwright').chromium.executablePath()"], text=True).strip())
    if not browser.is_file():
        raise ValueError("The locked Chromium executable is unavailable")
    config = {"caFile": "/etc/ssl/certs/ca-certificates.crt", "packages": packages,
              "runtimeImage": (temp_dir / "image/id").read_text().strip(), "browserDirectory": str(browser.parent)}
    validate_config(config)
    gate.write_json(private_dir / "config.json", config)


def transition_diagnostics(directory):
    # Match errors against literal messages in the pinned release. Private text,
    # record keys, paths, and values never enter the public report.
    import ast
    filenames = ("run-installed-package-transition.py", "release_deployment.py", "installed_package_state.py",
                 "lifecycle_baselines.py", "release_verification.py")
    labels = set()
    for filename in filenames:
        tree = ast.parse((SOURCE / "scripts/ci" / filename).read_text())
        for node in ast.walk(tree):
            if (isinstance(node, ast.Call) and isinstance(node.func, ast.Name) and node.func.id == "EvidenceError"
                    and node.args and isinstance(node.args[0], ast.Constant) and isinstance(node.args[0].value, str)):
                labels.add(node.args[0].value)
    target = directory / "transition" / "transition-details.json"
    data = gate.read_json(target) if target.is_file() else {}
    names = {"package-pins-and-version-order", "predecessor-application-bound", "package-transaction-succeeded",
             "upgrade-contract-passed", "clinical-cells-preserved", "document-bytes-and-metadata-preserved",
             "encryption-key-preserved", "candidate-application-bound", "owned-file-canary-cleaned"}
    assertions = data.get("assertions", {})
    if assertions and (set(assertions) != names or not all(type(v) is bool for v in assertions.values())):
        raise ValueError("Unexpected package transition assertions")
    log = directory / "unchanged-upgrade-client.log"
    message = log.read_text(errors="replace") if log.is_file() else ""
    reason = data.get("failureReason")
    codes = {s for s in labels if s and (s == reason or s in message)}
    log_signals = ("No space left on device", "Permission denied", "ModuleNotFoundError",
                   "No such file or directory", "Read-only file system", "Failed to fetch",
                   "No usable sandbox", "No matching distribution found")
    return {"detailsPresent": bool(data), "transactionAttempted": data.get("transactionAttempted") is True,
            "assertions": assertions, "messagesFromRelease": sorted(codes),
            "failureType": data.get("failureType") if data.get("failureType") in
            ("EvidenceError", "FileNotFoundError", "PermissionError", "OSError", "TimeoutExpired",
             "CalledProcessError", "ValueError", "KeyError", "ProcessGroupFailure") else None,
            "fixedLogSignals": [s for s in log_signals if s in message]}


def canary_diagnostics(directory):
    path = directory / "unchanged-upgrade-client.json"
    if not path.is_file():
        return {"resultPresent": False}
    client = gate.read_json(path)
    if client.get("name") != "deb-upgrade-canaries" or client.get("outcome") not in ("FAIL", "PASS", "SKIP"):
        raise ValueError("Unexpected unchanged client result")
    stages = {
        "create retained appointment-add through the UI": "create-appointment",
        "create retained tickler-add through the UI": "create-tickler",
        "create retained note-save through the UI": "create-note",
        "create retained rx-save through the UI": "create-prescription",
        "upgrade the packages and verify the pre/post installation contract": "install-and-compare",
        "sign in again and reopen the retained patient, tasks, chart note and prescription": "reopen-after-install",
    }
    detail = str(client.get("detail") or "").lower()
    signals = {
        "timeout": ("timeout", "timed out"),
        "database": ("database query", "database connection"),
        "dialog": ("dialog",),
        "http": ("http ", "response",),
        "browserConsole": ("console",),
        "process": ("exit code", "exited",),
        "frontDoor": ("login", "sign in",),
        "packageInstall": ("installation", "installer"),
    }
    return {
        "resultPresent": True, "outcome": client["outcome"],
        "stage": stages.get(client.get("failedStep"), "unclassified"),
        "cleanupFailed": client.get("cleanupFailed") is True,
        "signals": {name: any(word in detail for word in words) for name, words in signals.items()},
        "transition": transition_diagnostics(directory),
    }


def summarize(private_dir, temp_dir, source):
    profile, role = os.environ["PROVINCE"], os.environ["ROLE"]
    if profile not in ("ON", "BC") or role not in {"clean", *BASELINE_TAGS}:
        raise ValueError("Invalid profile or role")
    evidence = private_dir / "evidence"
    result = {"applicationCommit": source["commit"], "province": profile, "role": role,
              "predecessor": BASELINE_TAGS.get(role), "passed": False}
    try:
        # The private cell may include credentials and database exports. Export only
        # named boolean assertions, artifact digests and static controller phase names.
        cell_path = evidence / role / "cell.json"
        if cell_path.is_file():
            cell = gate.read_json(cell_path)
            assertions = cell["assertions"]
            if set(assertions) != CELL_ASSERTIONS or any(type(v) != bool for v in assertions.values()):
                raise ValueError("Unexpected lifecycle assertions")
            result["assertions"] = assertions
            reason = cell.get("failureReason") or ""
            if re.fullmatch(r"Lifecycle phase failed: [a-z][a-z0-9-]{0,60}", reason):
                result["phase"] = reason.removeprefix("Lifecycle phase failed: ")
                if result["phase"] == "unchanged-upgrade-client":
                    result["canary"] = canary_diagnostics(cell_path.parent)
        receipt = gate.read_json(evidence / "receipt.json")
        if receipt["assertions"]["complete-lifecycle-core"] is not True:
            raise ValueError("The release lifecycle controller rejected this cell")
        config = validate_config(gate.read_json(private_dir / "config.json"))
        war_sha = gate.digest(temp_dir / "war" / WAR)
        package_sha = config["packages"]["target"]["emr"]["sha256"]
        inventory = gate.read_json(evidence / "lifecycle.json")
        validate_inventory(inventory, source, profile, war_sha, evidence, gate.read_json, gate.digest, [role],
                           target_package_hash=package_sha)
        if inventory["runtimeImage"] != config["runtimeImage"] or not all(result["assertions"].values()):
            raise ValueError("Cell differs from the verified environment")
        result.update(warSha256=war_sha, packageSha256=package_sha, image=config["runtimeImage"],
                      receiptSha256=gate.digest(evidence / "receipt.json"), cellSha256=gate.digest(cell_path),
                      passed=True)
    finally:
        (temp_dir / "public-lifecycle.json").write_text(json.dumps(result, indent=2, sort_keys=True) + "\n")


if __name__ == "__main__":
    command = argparse.ArgumentParser(description=__doc__)
    command.add_argument("action", choices=["prepare", "summary"])
    action = command.parse_args().action
    os.umask(0o077)
    source = gate.source_identity()
    if source["commit"] != RELEASE or source["clean"] is not True:
        raise SystemExit("Lifecycle requires the exact clean application commit")
    temp = Path(os.environ["RUNNER_TEMP"]).resolve()
    private = temp / "lifecycle-private"
    if action == "prepare":
        prepare(private, temp)
    else:
        summarize(private, temp, source)
