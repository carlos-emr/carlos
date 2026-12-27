#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Inventory the resolved test path, EasyWSDL runtime and extracted CARLOS WAR for #7432."""
import argparse
import json
import os
from pathlib import Path
import re
from zipfile import ZipFile


VERSIONED = re.compile(r"^META-INF/versions/[0-9]+/")
PACKAGES = ("javax/wsdl/", "com/ibm/wsdl/", "org/ow2/easywsdl/")


def inventory(paths):
    providers = {package: {} for package in PACKAGES}
    for path in paths:
        if path.is_dir():
            entries = [item.relative_to(path).as_posix() for item in path.rglob("*.class")]
        else:
            with ZipFile(path) as archive:
                entries = archive.namelist()
        for entry in entries:
            if not entry.endswith(".class"):
                continue
            name = VERSIONED.sub("", entry)
            for package in PACKAGES:
                if name.startswith(package):
                    providers[package].setdefault(path, set()).add(name)
    return providers


def classpath(file):
    return [Path(name) for name in file.read_text().strip().split(os.pathsep) if name]


def replacement_ready(providers):
    """The independent API must have one owner. Linkage tests check its complete surface."""
    api = providers["javax/wsdl/"]
    if providers["com/ibm/wsdl/"] or len(api) != 1:
        return False
    return "javax/wsdl/Definition.class" in next(iter(api.values()))


def check_release(test_classpath, web_inf, lock, require_replacement, target=Path("target")):
    """Report the legacy dependency until cutover, then reject it even in test scope."""
    legacy = [entry for entry in json.loads(lock.read_text())["dependencies"]
              if (entry["groupId"], entry["artifactId"]) == ("wsdl4j", "wsdl4j")]
    for entry in legacy:
        print(f"Lock contains wsdl4j {entry['version']} ({entry['scope']})")
    groups = {
        "test": [target / "classes", target / "test-classes", *classpath(test_classpath)],
        "WAR": [web_inf / "classes", *sorted((web_inf / "lib").glob("*.jar"))],
    }
    ready = not legacy
    for label, paths in groups.items():
        providers = report(label, paths)
        if not require_replacement and providers["org/ow2/easywsdl/"]:
            raise SystemExit("Experimental EasyWSDL dependency leaked into CARLOS")
        ready &= replacement_ready(providers)
    if not ready:
        message = "WSDL replacement incomplete: check the lock, IBM classes and API owners above"
        if require_replacement:
            raise SystemExit(message)
        print(message)


def report(label, paths):
    providers = inventory(paths)
    for package, owners in providers.items():
        listing = ", ".join(f"{path.name} ({len(names)})" for path, names in owners.items())
        print(f"{label} {package} {listing or 'absent'}")
    return providers


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("test_classpath", type=Path)
    parser.add_argument("easy_classpath", type=Path, nargs="?", help="isolated trial only")
    parser.add_argument("web_inf", type=Path)
    parser.add_argument("--require-replacement", action="store_true",
                        help="fail on legacy classes or a missing, split or duplicate JSR 110 API")
    args = parser.parse_args()
    check_release(args.test_classpath, args.web_inf, Path("dependencies-lock.json"), args.require_replacement)
    if args.easy_classpath:
        providers = report("EasyWSDL", classpath(args.easy_classpath))
        api, legacy, easy = (providers[key] for key in PACKAGES)
        if legacy or api or not easy:
            raise SystemExit("Unexpected WSDL providers in isolated EasyWSDL runtime")


if __name__ == "__main__":
    main()
