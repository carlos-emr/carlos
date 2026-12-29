#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
# SPDX-License-Identifier: AGPL-3.0-or-later
#
# This software is published under the GNU Affero General Public License.
# This program is free software; you can redistribute it and/or
# modify it under the terms of the GNU Affero General Public License
# as published by the Free Software Foundation; either version 3
# of the License, or (at your option) any later version.
#
# This program is distributed in the hope that it will be useful,
# but WITHOUT ANY WARRANTY; without even the implied warranty of
# MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
# GNU Affero General Public License for more details.
#
# CARLOS EMR Project
# https://github.com/carlos-emr/carlos
"""Refuse Tomcat APIs, ECJ and its adapters, AspectJ and competing XML providers.

The ECJ licence restriction (#7430) applies to every jar distributed in the WAR,
including jars outside WEB-INF/lib. Tomcat supplies its own JSP compiler.

Tomcat always loads jakarta.el, jakarta.servlet, jakarta.annotation and its own
org.apache.* packages from its lib/ directory, so a copy in WEB-INF/lib is never
used in the container. It only misleads what runs outside Tomcat: issue #5416
found the Expression Language 5.0.1 API shipping beside Tomcat 11's EL 6.0.
This check reads the built artifact itself, so it also catches a copy that
arrives inside another jar or under a different Maven coordinate.

The rules (scripts/fixtures/tomcat-container-packages.json) are shared with
ContainerApiPackagingUnitTest, which applies them to the dependency graph on
every build. See docs/container-provided-apis.md.

Usage:
    check-war-container-apis.py [--rules FILE] WAR_OR_EXPLODED_WEBAPP...

Exit status: 0 clean, 1 a container API or competing implementation is
bundled (including the standalone Xalan serializer), JSTL is missing, or the
application-owned transaction subset is invalid.
2 means the input or the rules file is unusable.
"""

import argparse
from collections import Counter
import hashlib
import io
import json
import os
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET
import zipfile
import zlib

DEFAULT_RULES = os.path.join(os.path.dirname(os.path.abspath(__file__)),
                             "fixtures", "tomcat-container-packages.json")
JSTL_JAR = "carlos-jstl-1.0.0.jar"
JSTL_PATH = Path(__file__).resolve().parents[1] / "local_repo/io/github/carlos_emr/carlos-jstl/1.0.0" / JSTL_JAR
JSTL_URIS = {prefix + family for prefix in ("jakarta.tags.", "http://java.sun.com/jsp/jstl/")
             for family in ("core", "fmt", "functions")}
JSTL_PACKAGES = ("jakarta/servlet/jsp/jstl/", "org/apache/taglibs/standard/")
FORBIDDEN_XML = re.compile(r"(?:^|/)org/apache/(?:xalan|bcel|xml/serializer)/")
TRANSACTIONS = Path(__file__).resolve().parents[1] / "third-party/tomcat-transaction"
TRANSACTION_JAR = re.compile(r"^(jakarta[.]transaction-api|sardine-api)(-.*)?[.]jar$", re.IGNORECASE)
COMPILER_JAR = re.compile(r"^(ecj|drools-ecj|jasperreports-jdt)(-.*)?\.jar$", re.IGNORECASE)
COMPILER_PACKAGES = ("org/eclipse/jdt/", "org/drools/ecj/", "net/sf/jasperreports/jdt/")
LIB = "WEB-INF/lib/"
CLASSES = "WEB-INF/classes/"
# A multi-release jar keeps per-JDK classes under META-INF/versions/<n>/; Tomcat
# resolves those to the same class names, so they are checked as such.
VERSIONED = re.compile(r"^META-INF/versions/[0-9]+/")
# What reading a damaged or unsupported archive member can raise: a bad header or CRC, a broken
# deflate stream, an unsupported compression method, an encrypted entry, a truncated file.
ARCHIVE_ERRORS = (zipfile.BadZipFile, zlib.error, NotImplementedError, RuntimeError, EOFError, OSError)


class UnusableInput(Exception):
    """The rules file or an artifact cannot be read; never treated as a pass."""


def load_rules(path):
    try:
        with open(path, encoding="utf-8") as handle:
            rules = json.load(handle)
    except (OSError, ValueError) as exc:
        raise UnusableInput(f"cannot read rules {path}: {exc}") from exc
    for key in ("containerPackages", "applicationPackages", "containerServices", "requiredClasses"):
        value = rules.get(key)
        if not isinstance(value, list) or not all(isinstance(item, str) and item for item in value):
            raise UnusableInput(f"rules {path}: '{key}' must be a list of non-empty strings")
    if not rules["containerPackages"] or not rules["requiredClasses"]:
        raise UnusableInput(f"rules {path}: containerPackages and requiredClasses must not be empty")
    for key in ("containerPackages", "applicationPackages"):
        for prefix in rules[key]:
            if not prefix.endswith("/") or prefix.startswith("/"):
                raise UnusableInput(f"rules {path}: '{prefix}' in {key} must be a relative package path ending in '/'")
    return rules


def container_package(entry, rules):
    """The container package an entry belongs to, or None for an application class."""
    if not entry.endswith(".class"):
        return None
    name = VERSIONED.sub("", entry)
    if name.endswith("module-info.class"):
        return None
    if any(name.startswith(prefix) for prefix in rules["applicationPackages"]):
        return None
    for prefix in rules["containerPackages"]:
        if name.startswith(prefix):
            return name.rsplit("/", 1)[0] + "/"
    return None


def check_compiler(origin, entries, findings, filename=None):
    if filename and COMPILER_JAR.fullmatch(os.path.basename(filename)):
        findings.append(f"{origin}: forbidden Eclipse compiler or adapter jar (#7430)")
    for entry in entries:
        if VERSIONED.sub("", entry).startswith(COMPILER_PACKAGES):
            findings.append(f"{origin}: forbidden Eclipse compiler or adapter entry {entry} (#7430)")
            break


def check_xml_providers(origin, entries, findings):
    """Refuse Saxon, XML Resolver, the standalone Xalan serializer and JAXP transformer registrations."""
    has_saxon = False
    has_xmlresolver = False
    has_serializer = False
    for entry in entries:
        name = VERSIONED.sub("", entry)
        if name.startswith("net/sf/saxon/"):
            has_saxon = True
        if name.startswith("org/xmlresolver/"):
            has_xmlresolver = True
        if name.startswith("org/apache/xml/serializer/") and name.endswith(".class"):
            has_serializer = True
        if name == "META-INF/services/javax.xml.transform.TransformerFactory":
            findings.append(f"{origin}: {name} overrides the JDK transformer")
    if has_saxon:
        findings.append(f"{origin}: bundles net/sf/saxon/")
    if has_xmlresolver:
        findings.append(f"{origin}: bundles org/xmlresolver/")
    if has_serializer:
        findings.append(f"{origin}: bundles org/apache/xml/serializer/ classes (#7635)")


def inspect_entries(origin, entries, rules, findings, found_required):
    """Record container classes and competing service files among one archive's entries."""
    packages = set()
    has_aspectj = False
    for entry in entries:
        package = container_package(entry, rules)
        if package:
            packages.add(package)
        if entry in rules["containerServices"]:
            findings.append(f"{origin}: {entry} installs a competing container implementation")
        name = VERSIONED.sub("", entry)
        if name.startswith("org/aspectj/") and name.endswith(".class"):
            has_aspectj = True
        if name in rules["requiredClasses"]:
            found_required.add(name)
    if has_aspectj:
        findings.append(f"{origin}: bundles prohibited org.aspectj classes (#7435)")
    for package in sorted(packages):
        findings.append(f"{origin}: bundles container package {package.rstrip('/').replace('/', '.')}")


def transaction_class(name):
    return name.endswith(".class") and VERSIONED.sub("", name).startswith("jakarta/transaction/")


def check_transactions(origin, entries, read, findings):
    """Only the 15 pinned sources may define transaction classes, directly in WEB-INF/classes."""
    try:
        sources = TRANSACTIONS / "src/main/java"
        pinned = set()
        for line in (TRANSACTIONS / "SHA256SUMS").read_text(encoding="ascii").splitlines():
            if not re.fullmatch(r"[0-9a-f]{64}  jakarta/transaction/[A-Za-z]+[.]java", line):
                raise UnusableInput("invalid Tomcat transaction source manifest")
            digest, name = line.split()
            if name in pinned or hashlib.sha256((sources / name).read_bytes()).hexdigest() != digest:
                raise UnusableInput(f"duplicate or modified Tomcat transaction source: {name}")
            pinned.add(name)
        if len(pinned) != 15 or pinned != {f.relative_to(sources).as_posix() for f in sources.rglob("*.java")}:
            raise UnusableInput("expected exactly the 15 pinned Tomcat transaction sources")

        counts = Counter(entries)
        expected = {name.removesuffix(".java") + ".class" for name in pinned}
        for name in sorted(expected | {name for name in counts if transaction_class(name)}):
            if name not in expected or counts[name] != 1:
                findings.append(f"{origin}: unexpected transaction class count for {name}: {counts[name]}")
            elif not read(name).startswith(b"\xca\xfe\xba\xbe"):
                findings.append(f"{origin}: invalid class file {name}")
        for filename in ("LICENSE", "NOTICE", "SHA256SUMS", "component.json"):
            path = "META-INF/tomcat-transaction/" + filename
            if counts[path] != 1 or read(path) != (TRANSACTIONS / filename).read_bytes():
                findings.append(f"{origin}: missing, duplicate or changed {path}")
    except (OSError, UnicodeError) as exc:
        raise UnusableInput(f"cannot verify transaction files for {origin}: {exc}") from exc


def check_jstl_classes(origin, entries, findings, provider=False):
    for entry in entries:
        name = VERSIONED.sub("", entry)
        if not provider and name.endswith(".class") and name.startswith(JSTL_PACKAGES):
            findings.append(f"{origin}: competing JSTL class {name}")
            break
    for entry in entries:
        name = VERSIONED.sub("", entry)
        if name.endswith(".class") and (name.startswith("org/eclipse/tags/shaded/") or FORBIDDEN_XML.search(name)):
            findings.append(f"{origin}: prohibited XML implementation or BCEL class {entry} (#7607)")
            break


def check_descriptor(origin, data, findings, providers=None):
    """Count only the pinned library. A second mapping can silently shadow its TLD."""
    try:
        root = ET.fromstring(data)
    except (ET.ParseError, LookupError, ValueError) as exc:
        raise UnusableInput(f"cannot read descriptor {origin}: {exc}") from exc
    for element in root.iter():
        if element.tag.split("}")[-1] not in ("uri", "taglib-uri"):
            continue
        uri = (element.text or "").strip()
        if uri in JSTL_URIS:
            if providers is None:
                findings.append(f"{origin}: competing JSTL mapping for {uri}")
            else:
                providers[uri] += 1


def web_descriptor(name):
    return name.startswith("WEB-INF/") and (name.endswith(".tld") or name == "WEB-INF/web.xml")


def jar_entries(origin, data, findings, providers=None, depth=0):
    try:
        with zipfile.ZipFile(io.BytesIO(data)) as jar:
            names = jar.namelist()
            if providers is not None and data != JSTL_PATH.read_bytes():
                findings.append(f"{origin}: differs from the pinned JSTL subset")
            if re.fullmatch(r"(?:jakarta[.]servlet[.]jsp[.]jstl(?:-api)?|taglibs-shade)(?:-.*)?[.]jar",
                            os.path.basename(origin.rsplit("!", 1)[-1]), re.IGNORECASE):
                findings.append(f"{origin}: prohibited JSTL jar")
            check_jstl_classes(origin, names, findings, providers is not None)
            if TRANSACTION_JAR.fullmatch(os.path.basename(origin.rsplit("!", 1)[-1])):
                findings.append(f"{origin}: competing transaction API jar")
            for member in jar.infolist():
                if member.filename.startswith("META-INF/") and member.filename.endswith(".tld"):
                    check_descriptor(f"{origin}!{member.filename}", jar.read(member), findings, providers)
                if transaction_class(member.filename):
                    findings.append(f"{origin}: competing transaction class {member.filename}")
                if member.filename.lower().endswith(".jar"):
                    if depth >= 4:
                        raise UnusableInput(f"excessive jar nesting in {origin}")
                    jar_entries(f"{origin}!{member.filename}", jar.read(member), findings, depth=depth + 1)
            return names
    except ARCHIVE_ERRORS as exc:
        raise UnusableInput(f"{origin} is not a readable jar: {exc}") from exc


def read_member(war, path, name):
    try:
        return war.read(name)
    except ARCHIVE_ERRORS as exc:
        raise UnusableInput(f"cannot read {getattr(name, 'filename', name)} from {path}: {exc}") from exc


def check_war_file(path, rules, providers):
    findings, found_required, jars = [], set(), 0
    try:
        war = zipfile.ZipFile(path)
    except ARCHIVE_ERRORS as exc:
        raise UnusableInput(f"cannot open {path}: {exc}") from exc
    with war:
        names = war.namelist()
        classes = [name[len(CLASSES):] for name in names if name.startswith(CLASSES) and not name.endswith("/")]
        check_jstl_classes(path, classes, findings)
        check_transactions(path, classes, lambda name: read_member(war, path, CLASSES + name), findings)
        inspect_entries(f"{path}!{CLASSES}", classes, rules, findings, found_required)
        check_compiler(f"{path}!{CLASSES}", classes, findings)
        check_xml_providers(f"{path}!{CLASSES}", classes, findings)
        for member in war.infolist():
            name = member.filename
            if web_descriptor(name):
                check_descriptor(name, read_member(war, path, member), findings)
            if not name.lower().endswith(".jar"):
                continue
            entries = jar_entries(name, read_member(war, path, member), findings,
                                  providers if name == LIB + JSTL_JAR else None)
            check_compiler(f"{path}!{name}", entries, findings, filename=name)
            check_xml_providers(f"{path}!{name}", entries, findings)
            if name.startswith(LIB) and name.endswith(".jar") and "/" not in name[len(LIB):]:
                jars += 1
                inspect_entries(f"{path}!{name}", entries, rules, findings, found_required)
    return findings, found_required, jars


def check_exploded(path, rules, providers):
    findings, found_required, jars = [], set(), 0
    classes_dir = os.path.join(path, *CLASSES.rstrip("/").split("/"))
    lib_dir = os.path.join(path, *LIB.rstrip("/").split("/"))
    if not os.path.isdir(lib_dir):
        raise UnusableInput(f"{path} has no {LIB}: not an exploded web application")
    classes = []
    for root, _dirs, files in os.walk(classes_dir):
        for file in files:
            classes.append(os.path.relpath(os.path.join(root, file), classes_dir).replace(os.sep, "/"))
    check_jstl_classes(path, classes, findings)
    check_transactions(path, classes, lambda name: (Path(classes_dir) / name).read_bytes(), findings)
    inspect_entries(os.path.join(path, CLASSES), classes, rules, findings, found_required)
    check_compiler(os.path.join(path, CLASSES), classes, findings)
    check_xml_providers(os.path.join(path, CLASSES), classes, findings)
    for root, _dirs, files in os.walk(path):
        for name in sorted(files):
            jar = os.path.join(root, name)
            if web_descriptor(Path(jar).relative_to(path).as_posix()):
                check_descriptor(jar, Path(jar).read_bytes(), findings)
            if not name.lower().endswith(".jar"):
                continue
            try:
                with open(jar, "rb") as handle:
                    entries = jar_entries(jar, handle.read(), findings,
                                          providers if root == lib_dir and name == JSTL_JAR else None)
            except OSError as exc:
                raise UnusableInput(f"cannot read {jar}: {exc}") from exc
            check_compiler(jar, entries, findings, filename=name)
            check_xml_providers(jar, entries, findings)
            if root == lib_dir and name.endswith(".jar"):
                jars += 1
                inspect_entries(jar, entries, rules, findings, found_required)
    return findings, found_required, jars


def check(path, rules):
    providers = Counter()
    if os.path.isdir(path):
        findings, found_required, jars = check_exploded(path, rules, providers)
    elif os.path.isfile(path):
        findings, found_required, jars = check_war_file(path, rules, providers)
    else:
        raise UnusableInput(f"{path} does not exist")
    if jars == 0:
        raise UnusableInput(f"{path} has no {LIB}*.jar: not a CARLOS web application")
    for uri in sorted(JSTL_URIS):
        if providers[uri] != 1:
            findings.append(f"{path}: expected one provider for {uri} in {JSTL_JAR}, found {providers[uri]}")
    for required in rules["requiredClasses"]:
        if required not in found_required:
            findings.append(f"{path}: {required} is missing; Tomcat provides no JSTL, so the WAR must ship it")
    return findings, jars


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__.split("\n", 1)[0])
    parser.add_argument("--rules", default=DEFAULT_RULES, help="rules JSON (default: %(default)s)")
    parser.add_argument("artifacts", nargs="+", metavar="WAR_OR_EXPLODED_WEBAPP")
    args = parser.parse_args(argv)
    status = 0
    try:
        rules = load_rules(args.rules)
        for artifact in args.artifacts:
            findings, jars = check(artifact, rules)
            if findings:
                status = 1
                for finding in findings:
                    print(f"FAIL {finding}", file=sys.stderr)
            else:
                print(f"PASS {artifact}: {jars} jars, no container-supplied API bundled, JSTL present")
    except (UnusableInput, OSError) as exc:
        print(f"ERROR {exc}", file=sys.stderr)
        return 2
    if status:
        print("Container APIs belong to Tomcat: give the dependency <scope>provided</scope> "
              "(see docs/container-provided-apis.md). Remove ECJ and its adapters, AspectJ, "
              "Saxon, XML Resolver, the standalone Xalan serializer and JAXP transformer providers. "
              "Check third-party/tomcat-transaction/ for #7627.", file=sys.stderr)
    return status


if __name__ == "__main__":
    sys.exit(main())
