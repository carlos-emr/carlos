#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Check service and XML providers independently on the test and application classpaths."""
import argparse
import json
import os
from pathlib import Path
import re
import subprocess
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
    "com/ctc/wstx/",
)
STAX_SERVICES = {
    f"META-INF/services/javax.xml.stream.XML{kind}Factory": f"com.fasterxml.aalto.stax.{kind}FactoryImpl"
    for kind in ("Input", "Output", "Event")
}
STAX_CLASSES = tuple(name.replace(".", "/") + ".class" for name in STAX_SERVICES.values()) + (
    "org/codehaus/stax2/XMLStreamWriter2.class",)
WOODSTOX = re.compile(r"woodstox[-.]", re.IGNORECASE)
EXPECTED = ("org/springframework/web/servlet/DispatcherServlet.class",) + STAX_CLASSES + tuple(STAX_SERVICES)
METRO = "com/sun/xml/ws/"
MODEL_PROVIDER = METRO + "spi/ProviderImpl.class"
PACKAGES = RETIRED + EXPECTED + (METRO, MODEL_PROVIDER)


def check_descriptor(origin, name, data):
    lines = (line.partition("#")[0].strip() for line in data.decode("utf-8").splitlines())
    providers = [line for line in lines if line]
    if any(line.startswith("com.ctc.wstx.") for line in providers):
        raise ValueError(f"Stale Woodstox registration in {origin}: {name}")
    if name in STAX_SERVICES and providers != [STAX_SERVICES[name]]:
        raise ValueError(f"Unexpected StAX registration in {origin}: {name} {providers}")


def inventory(paths):
    providers = {package: {} for package in PACKAGES}

    def inspect(path, entry, read):
        name = VERSIONED.sub("", entry)
        if name.startswith("META-INF/services/") and not name.endswith("/"):
            check_descriptor(path, name, read())
        elif not name.endswith(".class"):
            return
        for package in PACKAGES:
            if name == package or (package.endswith("/") and name.startswith(package)):
                providers[package].setdefault(path, set()).add(name)

    for path in paths:
        if path.is_dir():
            for item in path.rglob("*"):
                if item.is_file():
                    inspect(path, item.relative_to(path).as_posix(), item.read_bytes)
        else:
            if WOODSTOX.match(path.name):
                raise ValueError(f"Retired service library: {path}")
            with ZipFile(path) as archive:
                for entry in archive.infolist():
                    inspect(path, entry.filename, lambda item=entry: archive.read(item))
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
        woodstox = (group, entry["artifactId"]) == ("com.fasterxml.woodstox", "woodstox-core")
        if woodstox or group in retired or group.startswith(retired_prefixes) or (
                group == "com.sun.xml.ws" and entry["scope"] != "test"):
            raise SystemExit(f"Retired service dependency in lock: {group}:{entry['artifactId']}")
    groups = {
        "test": [target / "classes", target / "test-classes", *classpath(test_classpath)],
        "WAR": web_paths(web_inf),
    }
    for label, paths in groups.items():
        if not replacement_ready(report(label, paths), test=label == "test"):
            raise SystemExit(f"Unexpected service providers in {label}")
    return groups


def web_paths(web_inf):
    return [web_inf / "classes", *sorted((web_inf / "lib").glob("*.jar"))]


def probe_xml(paths, java="java"):
    probe = Path(__file__).parent / "io/github/carlos_emr/carlos/ci/XmlProviders.java"
    subprocess.run([java, "-cp", os.pathsep.join(map(str, paths)), probe], check=True, timeout=90)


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
    groups = check_release(args.test_classpath, args.web_inf, Path("dependencies-lock.json"))
    for label, paths in groups.items():
        print(f"Checking {label} XML provider discovery", flush=True)
        probe_xml(paths)


if __name__ == "__main__":
    main()
