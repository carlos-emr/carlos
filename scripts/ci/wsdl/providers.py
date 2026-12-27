#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Inventory the resolved test path, EasyWSDL runtime and extracted CARLOS WAR for #7432."""
import argparse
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


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("test_classpath", type=Path)
    parser.add_argument("easy_classpath", type=Path)
    parser.add_argument("web_inf", type=Path)
    parser.add_argument("--require-replacement", action="store_true",
                        help="fail on legacy classes or a missing, split or duplicate JSR 110 API")
    args = parser.parse_args()
    groups = {
        "test": [Path("target/classes"), Path("target/test-classes"), *classpath(args.test_classpath)],
        "WAR": [args.web_inf / "classes", *sorted((args.web_inf / "lib").glob("*.jar"))],
        "EasyWSDL": classpath(args.easy_classpath),
    }
    failed = False
    for label, paths in groups.items():
        providers = inventory(paths)
        for package, owners in providers.items():
            listing = ", ".join(f"{path.name} ({len(names)})" for path, names in owners.items())
            print(f"{label} {package} {listing or 'absent'}")
        api, legacy, easy = (providers[key] for key in PACKAGES)
        if label == "EasyWSDL":
            # This claim about the isolated Maven runtime must hold even during the trial.
            failed |= bool(legacy or api or not easy)
        elif args.require_replacement:
            failed |= not replacement_ready(providers)
        elif easy:
            raise SystemExit("Experimental EasyWSDL dependency leaked into CARLOS")
    if failed:
        raise SystemExit("Unexpected WSDL providers")


if __name__ == "__main__":
    main()
