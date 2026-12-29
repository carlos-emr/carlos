#!/usr/bin/env python3
# Copyright 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Reproduce the CARLOS JSTL jar from verified local Maven Central inputs."""
import argparse
import hashlib
import os
from pathlib import Path
import subprocess
import tempfile
import zipfile

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
VERSION = "1.0.0"
JAR = ROOT / f"local_repo/io/github/carlos_emr/carlos-jstl/{VERSION}/carlos-jstl-{VERSION}.jar"
APIS = [
    "jakarta/servlet/jakarta.servlet-api/6.1.0/jakarta.servlet-api-6.1.0.jar",
    "jakarta/servlet/jsp/jakarta.servlet.jsp-api/4.0.0/jakarta.servlet.jsp-api-4.0.0.jar",
    "jakarta/el/jakarta.el-api/6.0.1/jakarta.el-api-6.0.1.jar",
]


def checked(data, digest, name, algorithm="sha256"):
    if hashlib.new(algorithm, data).hexdigest() != digest:
        raise ValueError(f"{algorithm} mismatch for {name}")
    return data


def select(inputs):
    archives = {}
    for line in (HERE / "archives.sha256").read_text().splitlines():
        digest, path = line.split()
        archive = inputs / Path(path).name
        checked(archive.read_bytes(), digest, path)
        archives[archive.name] = archive

    with zipfile.ZipFile(archives["taglibs-shade-10.3.0.jar"]) as upstream:
        if ((HERE / "LICENSE").read_bytes() != upstream.read("META-INF/LICENSE")
                or not (HERE / "NOTICE").read_bytes().startswith(upstream.read("META-INF/NOTICE"))):
            raise ValueError("missing Apache license or notice")

    selected = {}
    for line in (HERE / "SHA256SUMS").read_text().splitlines():
        if not line:
            continue
        if line.startswith("# "):
            archive = archives[line[2:]]
            continue
        digest, name = line.split()
        if name in selected or Path(name).is_absolute() or ".." in Path(name).parts:
            raise ValueError(f"invalid or repeated entry: {name}")
        with zipfile.ZipFile(archive) as jar:
            data = checked(jar.read(name), digest, name)
        if b"Apache License, Version 2.0" not in data:
            raise ValueError(f"missing Apache grant: {name}")
        selected[name] = data
    return selected


def alias(data):
    prefix = b"<uri>http://java.sun.com/jsp/jstl/"
    if data.count(prefix) != 1:
        raise ValueError("expected one legacy JSTL URI")
    return data.replace(prefix, b"<!-- Modified by CARLOS Contributors, 2026: Jakarta URI alias. -->\n"
                                b"    <uri>jakarta.tags.")


def build(inputs, repository, work):
    pins = {path: digest for digest, path in (line.split() for line in
            (ROOT / ".mvn/checksums/checksums.sha512").read_text().splitlines())}
    for path in APIS:
        checked((repository / path).read_bytes(), pins[path], path, "sha512")
    resources = {}
    sources = []
    for name, data in select(inputs).items():
        if name.endswith(".java"):
            source = work / name
            source.parent.mkdir(parents=True, exist_ok=True)
            source.write_bytes(data)
            sources.append(source)
        elif name.endswith(".properties"):
            resources[name] = data
        elif name in {"META-INF/c.tld", "META-INF/fmt.tld", "META-INF/fn.tld"}:
            resources[name.replace(".tld", "-old.tld")] = data
            resources[name] = alias(data)
        else:
            raise ValueError(f"unexpected resource: {name}")
    if len(sources) != 71 or len(resources) != 8:
        raise ValueError("incomplete JSTL selection")

    classes = work / "classes"
    subprocess.run(["javac", "--release", "25", "-proc:none", "-encoding", "UTF-8",
                    "-classpath", os.pathsep.join(str(repository / p) for p in APIS),
                    "-d", classes, *sorted(sources)], check=True)
    for path in classes.rglob("*.class"):
        resources[path.relative_to(classes).as_posix()] = path.read_bytes()
    for name in ("LICENSE", "NOTICE", "SHA256SUMS", "archives.sha256"):
        resources["META-INF/" + name] = (HERE / name).read_bytes()
    # Stored entries with fixed timestamps and order are independent of zlib and local time.
    output = work / JAR.name
    with zipfile.ZipFile(output, "w") as jar:
        for name, data in sorted(resources.items()):
            entry = zipfile.ZipInfo(name)
            entry.create_system = 3
            entry.external_attr = 0o100644 << 16
            jar.writestr(entry, data)
    return output.read_bytes()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("inputs", type=Path, help="directory with the four pinned archives")
    parser.add_argument("--repository", type=Path, default=Path.home() / ".m2/repository")
    parser.add_argument("--write", action="store_true", help="update local_repo instead of comparing")
    args = parser.parse_args()
    with tempfile.TemporaryDirectory() as directory:
        result = build(args.inputs, args.repository, Path(directory))
    if args.write:
        JAR.write_bytes(result)
        for path in (JAR, JAR.with_suffix(".pom")):
            digest = hashlib.sha1(path.read_bytes(), usedforsecurity=False).hexdigest()
            Path(str(path) + ".sha1").write_text(digest + "\n")
    elif JAR.read_bytes() != result:
        raise SystemExit("rebuild differs from local_repo")
    print(hashlib.sha256(result).hexdigest(), JAR.name)
