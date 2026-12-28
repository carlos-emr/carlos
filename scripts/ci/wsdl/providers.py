#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Inventory both test and WAR providers for #7432."""
import argparse
import json
import os
from pathlib import Path
import re
from zipfile import ZipFile


VERSIONED = re.compile(r"^META-INF/versions/[0-9]+/")
RETIRED = (
    "javax/wsdl/",
    "com/ibm/wsdl/",
    "org/apache/cxf/",
    "org/ow2/easywsdl/",
    "org/glassfish/ha/",
    "org/glassfish/jersey/",
    "org/glassfish/hk2/",
    "jakarta/ws/rs/",
    "javax/ws/rs/",
    "com/fasterxml/jackson/jakarta/rs/",
)
EXPECTED = ("org/springframework/web/servlet/DispatcherServlet.class",)
METRO = "com/sun/xml/ws/"
MODEL_PROVIDER = METRO + "spi/ProviderImpl.class"
PACKAGES = RETIRED + EXPECTED + (METRO, MODEL_PROVIDER)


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


def replacement_ready(providers, *, test=False):
    # The WSDL model and reference clients use JAX-WS only on the test classpath.
    if test:
        if len(providers[MODEL_PROVIDER]) != 1 or len(providers[METRO]) != 1:
            return False
    elif providers[METRO]:
        return False
    return all(not providers[key] for key in RETIRED) and all(
        len(providers[key]) == 1 for key in EXPECTED)


def check_release(test_classpath, web_inf, lock, target=Path("target")):
    retired = {
        "org.apache.cxf",
        "javax.wsdl",
        "wsdl4j",
        "org.ow2.easywsdl",
        "org.glassfish.ha",
        "jakarta.ws.rs",
        "javax.ws.rs",
        "com.fasterxml.jackson.jakarta.rs",
    }
    retired_prefixes = ("org.glassfish.jersey", "org.glassfish.hk2")
    for entry in json.loads(lock.read_text())["dependencies"]:
        group = entry["groupId"]
        if group in retired or group.startswith(retired_prefixes) or (
                group == "com.sun.xml.ws" and entry["scope"] != "test"):
            raise SystemExit(f"Retired service dependency in lock: {group}:{entry['artifactId']}")
    groups = {
        "test": [target / "classes", target / "test-classes", *classpath(test_classpath)],
        "WAR": [web_inf / "classes", *sorted((web_inf / "lib").glob("*.jar"))],
    }
    for label, paths in groups.items():
        if not replacement_ready(report(label, paths), test=label == "test"):
            raise SystemExit(f"Unexpected service providers in {label}")


def report(label, paths):
    providers = inventory(paths)
    for package, owners in providers.items():
        listing = ", ".join(f"{path.name} ({len(names)})" for path, names in owners.items())
        print(f"{label} {package} {listing or 'absent'}")
    return providers


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("test_classpath", type=Path)
    parser.add_argument("web_inf", type=Path)
    args = parser.parse_args()
    check_release(args.test_classpath, args.web_inf, Path("dependencies-lock.json"))


if __name__ == "__main__":
    main()
