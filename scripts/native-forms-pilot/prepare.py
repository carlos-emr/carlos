#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
# SPDX-License-Identifier: AGPL-3.0-only
"""Create a stand-alone test build without modifying the checkout or the licensed package."""

import argparse
import base64
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import stat
import subprocess
from fixture import fixture
from profiles import PROFILES, rehearsal

KIT = Path(__file__).resolve().parent
REVIEW = "e66e3881d9c118861df388c8668abd354b27897557fa2c63d8fcfc2c09278818"
PILOT = "7a66fcd1d8f9ad9ea6b2216c973c41d6ed059b2ad9648bbf82608f5e70a7c03b"
PATCH = "06470c9efd58c6bf8439a07017e476ff4dd78bba4a1fb1d089361235d13dfc90"
CATALOG = "945c10be33f9b62e7e38a9206d13955d9ad112c9db1347559faa7cb1ce076737"
QUESTIONNAIRE_PROFILE = "https://carlos-emr.github.io/native-forms/StructureDefinition/native-questionnaire|1.0.0"
BUILD_INPUTS = (
    "pom.xml", "dependencies-lock.json", "jspc.xml", "src", "local_repo", "database/mysql/migration",
    "database/mysql/schema-contract", "scripts/fixtures/phone", "utils/checkstyle.xml",
    "docs/flowsheet.xsd", "docs/flowsheet.xsdconfig", ".github/spotbugs/spotbugs-exclude.xml",
    "NOTICE.md", "COPYING.md",
)


def require(ok, message):
    if not ok:
        raise ValueError(message)


def digest(data):
    return hashlib.sha256(data).hexdigest()


def regular(path):
    require(stat.S_ISREG(path.lstat().st_mode), f"Expected regular file at {path}")
    return path.read_bytes()


def indented(value):
    return (json.dumps(value, ensure_ascii=False, indent=2) + "\n").encode("utf-8")


def verify_inventory(storage):
    """Require each host read contract to match the pinned package's physical inventory."""
    inventory = json.loads(storage)
    aliases = {"carlos-on": "carlos-on", "carlos-bc": "carlos-bc", "oscar19-5036-on": "oscar-on",
               "oscar19-5040-on": "oscar-on", "oscar19-5040-bc": "oscar-bc"}
    require(inventory.get("id") == "rourke-2009" and inventory.get("authorizesWrites") is False
            and inventory.get("columnKeys") == ["name", "type", "nullable", "key", "default", "extra", "charset", "collation"]
            and aliases.keys() == inventory["profiles"].keys(), "Unreviewed physical inventory")
    for package_key, host_key in aliases.items():
        profile = PROFILES[host_key]
        variant = inventory["variants"][inventory["profiles"][package_key]["formRourke2009"]]
        source = variant["columns"]
        columns = profile.columns(KIT / "overlay")
        require(variant["name"] == "formRourke2009" and variant["engine"] == profile.engine
                and [tuple(row[:3]) for row in source] == [(key, *spec) for key, spec in columns.items()]
                and all(row[7] == profile.collation if "char" in row[1] or row[1].endswith("text")
                        else row[7] is None for row in source), "Host and source schema inventories differ")


def verify_questionnaire(questionnaire, release):
    """Bind a fresh rehearsal to a single versioned profile and the reviewed package release."""
    meta = questionnaire.get("meta")
    require(questionnaire.get("resourceType") == "Questionnaire"
            and questionnaire.get("version") == release == "2.0.1"
            and isinstance(meta, dict) and meta.get("profile") == [QUESTIONNAIRE_PROFILE],
            "Expected the reviewed Questionnaire version and native profile")


def pinned_data(package):
    manifest = regular(package / "manifest.json")
    require(digest(manifest) == REVIEW, "Use the exact review-only Ontario package with continuation labels")
    metadata = json.loads(manifest)
    hashes = metadata["sha256"]
    content = {}
    for item in package.rglob("*"):
        require(not item.is_symlink(), "Unexpected link in form package")
        if item.is_dir() or item == package / "manifest.json":
            continue
        name = item.relative_to(package).as_posix()
        require(name in hashes, f"Unexpected form file {name}")
        content[name] = regular(item)
        require(digest(content[name]) == hashes[name], f"Unverified form file {name}")
    require(content.keys() == hashes.keys(), "Incomplete review package")
    verify_questionnaire(json.loads(content["assets/questionnaire.json"]), metadata["release"])
    verify_inventory(content["assets/storage.json"])

    # The source package stays in review. The canonical guide uses a distinct, pinned candidate contract.
    name = "assets/capabilities.json"
    capabilities = json.loads(content[name])
    require(capabilities["scope"] == "review", "Expected a review-only package")
    capabilities["scope"] = "candidate"
    required = set(capabilities["requires"])
    required.remove("provider-signature")
    required.remove("variant-storage")
    capabilities["requires"] = sorted(required | {"signature-text"})
    for check in capabilities["checks"]:
        if check["feature"] == "variant-storage":
            check.update(
                feature="historical-provenance",
                when="Open a verified legacy revision, append changes on all four pages and reopen each revision.",
                expect="Preserve raw values and source evidence across an immutable archive and transactional revisions.",
            )
    content[name] = indented(capabilities)
    metadata["sha256"][name] = digest(content[name])
    content["manifest.json"] = indented(metadata)
    require(digest(content["manifest.json"]) == PILOT, "Pilot manifest differs from the verified digest")
    return content


def new_tree(destination, *protected):
    # Refuse all existing destinations, dangling links, checkouts and nested output paths.
    require(destination.name not in {"", ".", ".."}, "Specify a fresh directory name")
    target = destination.parent.resolve(strict=True) / destination.name
    require(not os.path.lexists(target), "The target must not exist, even as an empty directory")
    require(all(not target.is_relative_to(root) for root in protected), "Choose an external build directory")
    for parent in target.parents:
        git = parent / ".git"
        require(not (git.is_file() or (git / "HEAD").exists()), "The target is inside a checkout")
    target.mkdir(mode=0o700)
    return target


def source_revision(command):
    commit = subprocess.check_output(command + ["rev-parse", "--verify", "HEAD^{commit}"], text=True).strip()
    require(re.fullmatch(r"(?:[a-f0-9]{40}|[a-f0-9]{64})", commit), "Expected a full source commit ID")
    return commit


def copy_build_inputs(source, build):
    # Only tracked build inputs are copied. In particular no ignored credentials or previous WARs.
    command = ["git", "-C", str(source)]
    root = subprocess.check_output(command + ["rev-parse", "--show-toplevel"], text=True)
    require(Path(root.strip()).resolve() == source, "Expected the root of a CARLOS checkout")
    revision = source_revision(command)
    paths = subprocess.check_output(command + ["ls-files", "-z", "--", *BUILD_INPUTS])
    build.mkdir()
    for name in paths.rstrip(b"\x00").split(b"\x00"):
        rel = Path(os.fsdecode(name))
        origin = source / rel
        require(not rel.is_absolute() and ".." not in rel.parts, "Unexpected source path")
        require(origin.resolve(strict=True) == origin and origin.is_file(), f"Expected tracked file {rel}")
        copy = build / rel
        copy.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(origin, copy)
    require(all((build / p).exists() for p in BUILD_INPUTS), "Missing required CARLOS build files")
    require(b"<artifactId>carlos</artifactId>" in regular(build / "pom.xml"), "Unexpected Maven project")
    require(source_revision(command) == revision, "Source revision changed during preparation")

    # Maven cannot infer the Git commit in an intentionally detached, metadata-free source tree.
    config = build / ".mvn"
    config.mkdir()
    (config / "maven.config").write_text(f"-DbuildNumber={revision}\n", encoding="ascii")


VIEW_SCRIPT = Path("src/main/webapp/js/native-forms/view.js")
VIEW_JSP = Path("src/main/webapp/WEB-INF/jsp/form/structured")
VIEW_TOOLS = VIEW_SCRIPT.parent / "tools.js"
SCRIPT_VERSIONS = {"native.js": b"?v=6", "tools.js": b"?v=3"}
SHARED_VIEWS = ("native.jsp", "specialized.jsp")
VIEW_SCRIPTS = {VIEW_SCRIPT.parent / script: pages for script, pages in {
    "view.js": SHARED_VIEWS,
    "navigation.js": SHARED_VIEWS,
    "changes.js": SHARED_VIEWS,
    "native.js": ("native.jsp",),
}.items()}


def integrity(script):
    return b"sha384-" + base64.b64encode(hashlib.sha384(regular(script)).digest())


def verified_reference(markup, script, pin):
    """Require one exact script URL and pin, rejecting a second, stale URL as well."""
    path = f"/js/native-forms/{script.name}".encode("ascii")
    version = SCRIPT_VERSIONS.get(script.name, b"")
    prefix = path + version + b'" integrity="'
    require(markup.count(path) == 1 and prefix + pin + b'"' in markup, "Unverified host view integrity")
    return prefix


def verify_shared_tools(build):
    """The rehearsal uses the host tools unchanged in both editors."""
    pin = integrity(build / VIEW_TOOLS)
    for jsp in SHARED_VIEWS:
        verified_reference(regular(build / VIEW_JSP / jsp), VIEW_TOOLS, pin)


def update_integrity(build, original, script=VIEW_SCRIPT):
    """Verify each original page pin before updating the corresponding detached script."""
    current = integrity(build / script)
    require(current != original, f"Missing detached component change in {script.name}")
    changes = {}
    for jsp in VIEW_SCRIPTS[script]:
        page = build / VIEW_JSP / jsp
        markup = regular(page)
        prefix = verified_reference(markup, script, original)
        changes[page] = markup.replace(prefix + original, prefix + current)
    for page, markup in changes.items():
        page.write_bytes(markup)


def assemble(source, build):
    copy_build_inputs(source, build)
    verify_shared_tools(build)
    originals = {script: integrity(build / script) for script in VIEW_SCRIPTS}
    patch = regular(KIT / "wiring.patch")
    require(digest(patch) == PATCH, "Unverified host amendments")
    apply = ["git", "apply", "--no-index", "--whitespace=error"]
    subprocess.run([*apply, "--check", "-"], input=patch, cwd=build, check=True)
    subprocess.run([*apply, "-"], input=patch, cwd=build, check=True)
    for script, original in originals.items():
        update_integrity(build, original, script)
    additions = KIT / "overlay"
    for origin in additions.rglob("*"):
        require(not origin.is_symlink(), "Unexpected link in overlay")
        if origin.is_dir():
            continue
        copy = build / origin.relative_to(additions)
        copy.parent.mkdir(parents=True, exist_ok=True)
        with copy.open("xb") as out:
            out.write(regular(origin))


def configure(target, content):
    release = target / "stage" / "rourke-2009"
    for name, data in content.items():
        output = release / name
        output.parent.mkdir(parents=True, exist_ok=True)
        output.write_bytes(data)
    catalog = indented({
        "format": 2,
        "releases": [{
            "id": "rourke-2009",
            "views": ["formrourke2009complete"],
            "formClass": "Rourke2009",
            "table": "formRourke2009",
            "family": "native-wide-visit",
            "manifests": [PILOT],
            "active": PILOT,
            "required": True,
        }],
    })
    require(digest(catalog) == CATALOG, "Catalog differs from the verified pilot fixture")
    (target / "catalog.json").write_bytes(catalog)
    (target / "pilot.properties").write_text(
        "# Isolated local pilot only. Never install in a clinical environment.\n"
        f"structured_forms_root={target}/stage\n"
        f"structured_forms_catalog={target}/catalog.json\n", encoding="ascii")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for key in ("source", "package", "target"):
        parser.add_argument("--" + key, type=Path, required=True)
    parser.add_argument("--source-profile", choices=PROFILES, help="Use a populated two-chart rehearsal")
    parser.add_argument("--cds-profile", choices=("carlos", "oscar-on", "oscar-bc"),
                        help="Add isolated CDS read support for the selected source")
    args = parser.parse_args()
    if args.cds_profile and args.cds_profile != (
            "carlos" if (args.source_profile or "carlos-on").startswith("carlos-") else args.source_profile):
        parser.error("CDS must match the immutable archive profile")
    source = args.source.resolve(strict=True)
    package = args.package.resolve(strict=True)
    require(re.fullmatch(r"[A-Za-z0-9_/.-]+", str(args.target.resolve())), "Use a plain local staging path")
    content = pinned_data(package)
    target = new_tree(args.target, source, package, KIT)
    assemble(source, target / "application")
    if args.cds_profile:
        from cds import bind_partition
        bind_partition(target / "application", args.cds_profile, content["assets/storage.json"])
    configure(target, content)
    if args.source_profile:
        rehearsal(target, args.source_profile, PILOT)
        if args.cds_profile:
            from cds import stage_rehearsal
            stage_rehearsal(target)
    else:
        fixture(target, PILOT)
    print(f"Prepared disposable pilot in {target}. No database or application was started.")


if __name__ == "__main__":
    main()
