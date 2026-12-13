#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later
"""Build the packaged Flyway runner and Java migrations for disposable CI databases."""
import argparse
import base64
import hashlib
import json
from pathlib import Path
import shutil
import subprocess

ROOT = Path(__file__).resolve().parents[2]
ARTIFACTS = {
    "flyway-core", "flyway-mysql", "mariadb-java-client", "slf4j-api",
    "spotbugs-annotations", "jsr305",
    "jackson-annotations", "jackson-core", "jackson-databind", "libphonenumber",
}


def download(path, target):
    """Use the build container's Central mirror only on HTTP 429, before running any tests."""
    command = ["curl", "--fail", "--silent", "--show-error", "--retry", "4",
               "--max-time", "90", "--output", str(target)]
    response = subprocess.run([*command, "--write-out", "%{http_code}",
                               "https://repo.maven.apache.org/maven2/" + path],
                              stdout=subprocess.PIPE, text=True, check=False)
    if response.returncode == 22 and response.stdout == "429":
        print("Central rate limited the Flyway dependency fetch. Retrying via the Google Cloud mirror.")
        subprocess.run([*command, "https://storage.googleapis.com/maven-central/maven2/" + path], check=True)
    else:
        response.check_returncode()


def libraries(destination, repository):
    """Use the same dependency versions and integrity checks as the application."""
    dependencies = json.loads((ROOT / "dependencies-lock.json").read_text())["dependencies"]
    # Flyway uses Jackson 2. Spring Security also ships Jackson 3 under the same artifact IDs.
    jars = [row for row in dependencies if row["artifactId"] in ARTIFACTS
            and (not row["artifactId"].startswith("jackson-") or row["groupId"] == "com.fasterxml.jackson.core")]
    if len(jars) != len(ARTIFACTS) or {row["artifactId"] for row in jars} != ARTIFACTS:
        raise ValueError("Flyway dependency missing or ambiguous in dependency lock")
    destination.mkdir()
    for row in jars:
        name, version = row["artifactId"], row["version"]
        file = name + "-" + version + ".jar"
        path = "/".join((row["groupId"].replace(".", "/"), name, version, file))
        target = destination / file
        if repository:
            shutil.copyfile(repository / path, target)
        else:
            download(path, target)
        digest = base64.b64encode(hashlib.sha512(target.read_bytes()).digest()).decode()
        if row["integrity"] != "sha512:" + digest:
            raise ValueError("Flyway dependency checksum mismatch: " + file)


def prepare(destination, repository):
    destination.mkdir()
    libraries(destination / "lib", repository)
    classes = destination / "classes"
    java = ROOT / "src/main/java"
    migration = java / "db/migration/common/V1_0_59_72__Convert_phone_numbers.java"
    package = Path("io/github/carlos_emr/carlos")
    runner = ROOT / "debian/assets/flyway-runner/src/main/java" / package / "deb/FlywayRunner.java"
    subprocess.run(["javac", "-proc:none", "--release", "25", "-encoding", "UTF-8",
                    "-cp", str(destination / "lib/*"), "-d", str(classes),
                    "-sourcepath", str(java), str(runner), str(migration),
                    str(java / package / "utility/MariaDbPreferredTlsPlugin.java")], check=True)
    shutil.copytree(ROOT / "database/mysql/migration", classes / "db/migration", dirs_exist_ok=True)
    for resource in ("META-INF/services/org.mariadb.jdbc.plugin.TlsSocketPlugin",
                     "phone/public-source-corrections.json"):
        source = "scripts/fixtures" if resource.startswith("phone/") else "src/main/resources"
        (classes / resource).parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(ROOT / source / resource, classes / resource)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("destination", type=Path, help="A new directory for the private class path")
    parser.add_argument("--repository", type=Path, help="Use an existing local Maven repository offline")
    args = parser.parse_args()
    prepare(args.destination, args.repository)
