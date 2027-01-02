#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Inventory complete Git comparisons without GitHub's compare-file cap.

Candidate test names are discovery aids. Only explicit path bindings with real
test/source references count as ownership; execution/coverage gates remain separate.
"""
import argparse
import hashlib
import json
from pathlib import Path
import re
import subprocess
import sys

from junit_evidence import EvidenceError
from release_verification import DEFAULT_PLAN, ROOT, digest, load_plan, read_json, write_json
from migration_integrity import compare_shared, sql_objects
from lifecycle_baselines import required_baselines
from git_environment import separate_checkout_environment


def git(root, *args):
    return subprocess.check_output(["git", *args], cwd=root, env=separate_checkout_environment())


def comparison(root, base, head):
    # Disabling rename pairing preserves both names, including deleted interfaces/resources.
    fields = git(root, "diff", "--no-renames", "--name-status", "-z", base, head).split(b"\0")
    if fields[-1] != b"" or len(fields) % 2 != 1:
        raise EvidenceError("Invalid Git change inventory")
    return [(fields[i].decode("ascii"), fields[i + 1].decode("utf-8")) for i in range(0, len(fields) - 1, 2)]


# These inputs build or qualify shipped bytes outside the runtime source trees.
# Keep test-only scripts outside this set; the adapter tests also reconcile the
# scripts named by debian/rules so a new build input cannot silently escape.
RELEASE_BUILD_INPUTS = frozenset({
    "scripts/build/GenerateJdbcRows.java",
    "scripts/build/GenerateSigCatalogue.java",
    "scripts/build-demo-additive.sh",
    "scripts/check-demo-additive.sh",
    "scripts/ontario-clinic/browser.js",
    "scripts/ontario-clinic/requirements.txt",
    "scripts/ontario-clinic/requirements-audit.txt",
    "LICENSES/AGPL-3.0-or-later.txt",
    "scripts/schema-contract.py",
    "scripts/check-war-container-apis.py",
    "scripts/ci/check_service_war.py",
    "scripts/ci/wsdl/providers.py",
    "scripts/test-o19-input-lifecycle.py",
    "scripts/migration/o19/export-medication-floats.py",
    "scripts/migration/o19/generate_manifests.py",
    "scripts/ci/check-release-base-image.sh",
    "scripts/ci/transaction_sbom.py",
    "scripts/ci/installed_o19_manifests.py",
    # Every release Maven build refuses a download whose SHA-512 is not on this list.
    "scripts/maven_trusted_checksums.py",
    # The release builds' Maven, and the mirror it may use with the list above enforced.
    "scripts/release-maven/mvn",
    "scripts/release-maven/central-mirror-settings.xml",
    ".mvn/checksums/checksums.sha512",
    ".github/workflows/deb-packages.yml",
    ".github/workflows/publish-release.yml",
})


def runtime_path(path):
    # Match the non-recursive shell globs in debian/rules' stage-demo target.
    directory, _, name = path.rpartition("/")
    if directory == "scripts/ontario-clinic" and not name.startswith(".") and name.endswith((".py", ".sql", ".toml")):
        return True
    if directory == "docs" and name.startswith("ontario-demo") and name.endswith(".md"):
        return True
    return (path.startswith(("src/main/", "database/", ".devcontainer/", "local_repo/", "third-party/"))
            or path.startswith("debian/") and not path.startswith(("debian/assets/tests/", "debian/tests/"))
            or path in ("pom.xml", "package.json", "package-lock.json")
            or path in RELEASE_BUILD_INPUTS)


def inventory(plan, root=ROOT, head="HEAD"):
    resolved = git(root, "rev-parse", head).decode().strip()
    bindings = plan.get("pathBindings", {})
    checks = {check["id"] for check in plan["checks"]}
    workstreams = {work["id"] for work in plan["workstreams"]}
    for path, binding in bindings.items():
        if not binding.get("reason") or not binding.get("tests") or not binding.get("checks") or not binding.get("workstreams"):
            raise EvidenceError("Path binding lacks its concrete test, check, workstream or rationale")
        if set(binding["checks"]) - checks or set(binding.get("workstreams", [])) - workstreams:
            raise EvidenceError("Path binding names an unknown check/workstream")
        for test in binding["tests"]:
            file = root / test
            if Path(test).is_absolute() or ".." in Path(test).parts or not file.is_file():
                raise EvidenceError("Path binding references a missing test/source")
    candidates = {}
    for test in (root / "src/test/java").rglob("*.java"):
        stem = re.sub(r"(?:Unit|Integration|Endpoint)?Tests?$", "", test.stem)
        if stem:
            candidates.setdefault(stem, []).append(str(test.relative_to(root)))
    rows = []
    missing = set()
    for scope, base in plan["baselines"].items():
        for status, path in comparison(root, base, resolved):
            binding = bindings.get(path)
            # The development image copies the whole training directory before generating the database.
            production = runtime_path(path) or path.startswith("scripts/ontario-clinic/")
            if production and binding is None:
                missing.add(path)
            rows.append({"scope": scope, "base": base, "head": resolved, "status": status, "path": path,
                         "production": production, "ownership": binding,
                         "candidateTests": candidates.get(Path(path).stem, []) if path.endswith(".java") else []})
    main = plan["baselines"].get("currentMain")
    if not isinstance(main, str) or not main.strip():
        raise EvidenceError("Scope inventory requires the currentMain baseline")
    migrations = []
    if main:
        main_files = set(git(root, "ls-tree", "-r", "--name-only", main, "database/mysql/migration").decode().splitlines())
        release_files = set(git(root, "ls-tree", "-r", "--name-only", resolved, "database/mysql/migration").decode().splitlines())
        dispositions = plan.get("mainOnlyMigrationDispositions", {})
        for path in sorted(main_files - release_files):
            if not path.endswith(".sql"):
                continue
            migrations.append({"path": path, "sha256": hashlib.sha256(git(root, "show", main + ":" + path)).hexdigest(),
                               "disposition": dispositions.get(path)})
    unresolved = [row["path"] for row in migrations if not (
        isinstance(row["disposition"], dict)
        and row["disposition"].get("sha256") == row["sha256"]
        and isinstance(row["disposition"].get("reason"), str)
        and row["disposition"]["reason"].strip())]
    published = {}
    manifest = plan.get('lifecycleBaselineManifest')
    if manifest:
        if manifest != 'docs/testing/release-2026.08-lifecycle-baselines.json':
            raise EvidenceError('Unexpected published lifecycle baseline manifest')
        baselines = required_baselines(read_json(root / manifest))
        if baselines[0]['sourceCommit'] != main:
            raise EvidenceError('Published main source and scope baseline disagree')
        for baseline in baselines:
            minimum = len(sql_objects(root, baseline['sourceCommit']))
            if not minimum:
                raise EvidenceError('Published migration inventory is empty')
            published[baseline['tag']] = {'sourceCommit': baseline['sourceCommit'],
                **compare_shared(root, baseline['sourceCommit'], resolved, minimum=minimum)}
    else:
        published['currentMain'] = {'sourceCommit': main, **compare_shared(root, main, resolved)}
    return {"schemaVersion": 1, "head": resolved, "changes": rows,
            "unownedProductionPaths": sorted(missing), "mainOnlyMigrations": migrations,
            "unresolvedMainOnlyMigrations": unresolved, 'publishedMigrationIntegrity': published,
            "ready": not missing and not unresolved and all(row['ready'] for row in published.values())}


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--plan", type=Path, default=DEFAULT_PLAN)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--result-output", type=Path,
                        help="Write required command assertions and hash the underlying inventory")
    modes = parser.add_mutually_exclusive_group()
    modes.add_argument("--inventory-only", action="store_true", help="Generate review inventory without claiming coverage")
    modes.add_argument("--migration-integrity-only", action="store_true",
                       help="Require migration integrity while reporting path ownership as advisory")
    args = parser.parse_args(argv)
    args.output.unlink(missing_ok=True)
    try:
        result = inventory(load_plan(args.plan))
        assertions = {
            'main-only-migration-dispositions': not result['unresolvedMainOnlyMigrations'],
            'published-migrations-byte-identical': all(
                row['ready'] for row in result['publishedMigrationIntegrity'].values())}
        result['ownershipRequired'] = not args.migration_integrity_only
        if args.migration_integrity_only:
            result['ready'] = all(assertions.values())
        else:
            assertions['complete-production-ownership'] = not result['unownedProductionPaths']
        write_json(args.output, result)
        if args.result_output:
            if args.inventory_only:
                raise EvidenceError('Inventory-only discovery cannot produce qualification assertions')
            try:
                name = args.output.resolve().relative_to(args.result_output.parent.resolve()).as_posix()
            except ValueError as failure:
                raise EvidenceError('Scope inputs must be retained beside the command result') from failure
            write_json(args.result_output, {'schemaVersion': 1, 'assertions': assertions,
                'inputs': [{'path': name, 'sha256': digest(args.output)}]})
        print(json.dumps({"changedPathsAcrossScopes": len(result["changes"]),
                          "unownedProductionPaths": len(result["unownedProductionPaths"]),
                          "unresolvedMainOnlyMigrations": len(result["unresolvedMainOnlyMigrations"]),
                          "ownershipRequired": result['ownershipRequired'], "ready": result["ready"]}))
        return 0 if args.inventory_only or result["ready"] else 1
    except Exception as failure:
        print("Release scope refused: " + (str(failure) if isinstance(failure, EvidenceError) else type(failure).__name__), file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
