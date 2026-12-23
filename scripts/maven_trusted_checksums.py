#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Pin, by SHA-512, every file the release Maven builds download.

`dependencies-lock.json` pins the WAR's own dependencies, but not the Maven plugins that build
it, their dependencies, or the BOMs that POMs import. Any of those runs inside the build that
produces a published release. Maven Resolver's trusted checksums
(https://maven.apache.org/resolver/expected-checksums.html) close that gap. With the flags that
`args` prints, Maven refuses any artifact, whether downloaded now or already in the local
repository, whose SHA-512 differs from the committed list, and any artifact missing from it.
Which server delivered a file therefore no longer matters: Central, a mirror of Central, or a
repository a POM names.

    python3 scripts/maven_trusted_checksums.py args carlos     # the enforcement flags
    python3 scripts/maven_trusted_checksums.py record carlos   # re-record after a bump
    python3 scripts/maven_trusted_checksums.py record drugref --check-mirror

`record` builds from an empty local repository, with an empty settings.xml so no personal
mirror is used. It then audits what it downloaded: every file must be on the new list, and
every file's SHA-1 must equal the `.sha1` its repository publishes. Only then does it replace
the committed list. `--check-mirror` also rebuilds from a second empty repository through the
Google Cloud mirror of Central with the new list enforced, so a second source must deliver the
same bytes. Review the diff like any lock file. See docs/maven-trusted-checksums.md.
"""
import argparse
import hashlib
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[1]
CHECKSUM_FILE = "checksums.sha512"
PROJECTS = {
    # The CARLOS WAR and SBOM (publish-release.yml), the CI build job (maven-project.yml) and a
    # source package build (debian/rules without CARLOS_WAR).
    "carlos": ".mvn/checksums",
    # DrugRef, which debian/rules builds from debian/drugref.pin (deb-packages.yml).
    "drugref": "debian/drugref-maven-checksums",
}
# The release's SBOM goal names its plugin version on the command line, not in pom.xml.
CYCLONEDX = "org.cyclonedx:cyclonedx-maven-plugin:2.9.3"
DEPENDENCY_LOCK = "se.vandmo:dependency-lock-maven-plugin"
MIRROR_SETTINGS = ROOT / ".github/actions/dev-container/maven-alternate-central-settings.xml"
COMMON = (
    "-Daether.artifactResolver.postProcessor.trustedChecksums=true",
    "-Daether.trustedChecksumsSource.summaryFile=true",
    # One list, whichever repository served a file: the point is that the source does not matter.
    "-Daether.trustedChecksumsSource.summaryFile.originAware=false",
)


class ChecksumError(Exception):
    pass


def checksum_dir(project, root=ROOT):
    return Path(root) / PROJECTS[project]


def enforce_args_for(basedir):
    return [*COMMON,
            "-Daether.artifactResolver.postProcessor.trustedChecksums.checksumAlgorithms=SHA-512",
            "-Daether.artifactResolver.postProcessor.trustedChecksums.failIfMissing=true",
            f"-Daether.trustedChecksumsSource.summaryFile.basedir={basedir}"]


def enforce_args(project, root=None):
    """The flags that make Maven refuse anything not on the committed list.

    `root` is where the repository is mounted for the Maven that receives the flags (for
    example /workspace inside a container); the list itself is checked here."""
    pinned = checksum_dir(project) / CHECKSUM_FILE
    if not pinned.is_file() or not pinned.read_text().strip():
        raise ChecksumError(f"{PROJECTS[project]}/{CHECKSUM_FILE} is missing or empty; run `record {project}`")
    return enforce_args_for(checksum_dir(project, root or ROOT))


def record_args(basedir):
    return [*COMMON,
            "-Daether.artifactResolver.postProcessor.trustedChecksums.checksumAlgorithms=SHA-512,SHA-1",
            "-Daether.artifactResolver.postProcessor.trustedChecksums.record=true",
            f"-Daether.trustedChecksumsSource.summaryFile.basedir={basedir}"]


def read_list(path):
    entries = {}
    for number, line in enumerate(Path(path).read_text().splitlines(), 1):
        if not line.strip():
            continue
        parts = line.split()
        if len(parts) != 2:
            raise ChecksumError(f"{path}:{number}: expected '<checksum> <path>'")
        checksum, artifact = parts
        if artifact in entries:
            raise ChecksumError(f"{path}:{number}: {artifact} is listed twice")
        entries[artifact] = checksum.lower()
    return entries


def write_list(path, entries):
    Path(path).parent.mkdir(parents=True, exist_ok=True)
    Path(path).write_text("".join(f"{entries[a]}  {a}\n" for a in sorted(entries)))


def artifact_files(repository):
    """Every artifact file in a local repository, as repository-relative paths."""
    skipped_suffixes = (".sha1", ".md5", ".sha256", ".sha512", ".lastUpdated", ".asc")
    skipped_names = {"_remote.repositories", "resolver-status.properties"}
    for path in Path(repository).rglob("*"):
        if (path.is_file() and not path.name.endswith(skipped_suffixes)
                and path.name not in skipped_names and not path.name.startswith("maven-metadata")):
            yield path.relative_to(repository).as_posix()


def audit(repository, sha512, sha1):
    """Check a fresh recording before it replaces the committed list."""
    problems = []
    recorded, recorded_sha1 = read_list(sha512), read_list(sha1)
    downloaded = set(artifact_files(repository))
    if not recorded:
        problems.append("nothing was recorded")
    if set(recorded) != set(recorded_sha1):
        problems.append("the SHA-512 and SHA-1 recordings list different artifacts")
    problems += [f"downloaded but not recorded: {a}" for a in sorted(downloaded - set(recorded))]
    problems += [f"recorded but not downloaded: {a}" for a in sorted(set(recorded) - downloaded)]
    for artifact in sorted(set(recorded) & downloaded):
        data = (Path(repository) / artifact).read_bytes()
        if hashlib.sha512(data).hexdigest() != recorded[artifact]:
            problems.append(f"recorded SHA-512 does not match the downloaded file: {artifact}")
        published = Path(repository) / (artifact + ".sha1")
        if not published.is_file():
            problems.append(f"its repository published no .sha1: {artifact}")
            continue
        words = published.read_text().split()
        # SHA-1 only cross-checks the .sha1 the repository published; trust rests on SHA-512.
        actual = hashlib.sha1(data, usedforsecurity=False).hexdigest()
        if not words or words[0].lower() != actual or recorded_sha1.get(artifact) != actual:
            problems.append(f"SHA-1 differs from the .sha1 its repository published: {artifact}")
    if problems:
        raise ChecksumError("the recording failed its audit:\n  " + "\n  ".join(problems))
    return len(recorded)


def builds(project, workdir):
    """The Maven runs whose downloads the list must cover, as (directory, arguments)."""
    if project == "carlos":
        return [(ROOT, [f"{DEPENDENCY_LOCK}:check"]),
                (ROOT, ["clean", "-DskipTests=true", "-T", "1C", "package", "war:exploded"]),
                (ROOT, [f"{CYCLONEDX}:makeAggregateBom", "-DoutputFormat=json", "-DschemaVersion=1.6",
                        "-DincludeBomSerialNumber=true", "-DoutputReactorProjects=false",
                        "-DoutputName=carlos-checksum-record-cyclonedx"])]
    source = Path(workdir) / "drugref-src"
    if not (source / "pom.xml").is_file():
        pin = dict(line.split("=", 1) for line in (ROOT / "debian/drugref.pin").read_text().split()
                   if "=" in line)
        subprocess.run([str(ROOT / "debian/fetch-drugref.sh"), pin["ref"], str(source), pin.get("tag", "")],
                       check=True)
    lock = os.path.relpath(ROOT / "debian/drugref-dependencies-lock.json", source)
    # The same goals and flags as debian/rules.
    return [(source, ["-f", str(source / "pom.xml"), "-DskipTests=true", "-Dcheckstyle.skip=true",
                      "-Dmaven.compiler.fork=true", "-Dmaven.test.skip=true",
                      f"-DdependencyLock.filename={lock}", f"{DEPENDENCY_LOCK}:1.1.1:check", "clean", "package"])]


def run_builds(project, workdir, maven, repository, settings, flags):
    for directory, arguments in builds(project, workdir):
        command = [maven, "-B", "-ntp", f"-Dmaven.repo.local={repository}", "--settings", str(settings),
                   *flags, *arguments]
        print("+", " ".join(command), flush=True)
        subprocess.run(command, cwd=directory, check=True)


def record(project, maven="mvn", check_mirror=False, keep=False):
    workdir = Path(tempfile.mkdtemp(prefix=f"carlos-{project}-checksums-"))
    try:
        empty = workdir / "empty-settings.xml"
        empty.write_text('<settings xmlns="http://maven.apache.org/SETTINGS/1.0.0"/>\n')
        recording = workdir / "recording"
        run_builds(project, workdir, maven, workdir / "repository", empty, record_args(recording))
        count = audit(workdir / "repository", recording / CHECKSUM_FILE, recording / "checksums.sha1")
        candidate = workdir / "candidate"
        write_list(candidate / CHECKSUM_FILE, read_list(recording / CHECKSUM_FILE))
        print(f"Recorded {count} artifacts; each matches the .sha1 its repository published.")
        if check_mirror:
            run_builds(project, workdir, maven, workdir / "mirror-repository", MIRROR_SETTINGS,
                       enforce_args_for(candidate))
            print("The Google Cloud mirror of Central delivered the same bytes for every artifact.")
        target = checksum_dir(project) / CHECKSUM_FILE
        target.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(candidate / CHECKSUM_FILE, target)
        print(f"Wrote {target.relative_to(ROOT)}; review the diff before committing it.")
    finally:
        if keep:
            print(f"Kept {workdir}")
        else:
            shutil.rmtree(workdir, ignore_errors=True)


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    commands = parser.add_subparsers(dest="command", required=True)
    args_parser = commands.add_parser("args", help="print the enforcement flags, one per line")
    args_parser.add_argument("project", choices=sorted(PROJECTS))
    args_parser.add_argument("--root", help="the repository's path as the Maven that gets the flags sees it")
    record_parser = commands.add_parser("record", help="record the list again from an empty repository")
    record_parser.add_argument("project", choices=sorted(PROJECTS))
    record_parser.add_argument("--maven", default="mvn")
    record_parser.add_argument("--check-mirror", action="store_true")
    record_parser.add_argument("--keep", action="store_true", help="keep the temporary repositories")
    options = parser.parse_args(argv)
    try:
        if options.command == "args":
            print("\n".join(enforce_args(options.project, options.root)))
        else:
            record(options.project, options.maven, options.check_mirror, options.keep)
    except (ChecksumError, subprocess.CalledProcessError) as error:
        print(f"::error::{error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
