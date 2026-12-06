# Copyright (C) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later
"""Download the exact independently released Carlos Lab Pull package."""
import argparse
import hashlib
from pathlib import Path
import re
import subprocess

from evidence_errors import EvidenceError

ROOT = Path(__file__).resolve().parents[2]
REPO = "carlos-emr/carlos-labpull"


def pinned_version(root):
    pin = root / "debian/carlos-labpull.pin"
    if not pin.exists():
        return None
    match = re.fullmatch(r"tag=([0-9]+\.[0-9]+\.[0-9]+)\n?", pin.read_text())
    if not match:
        raise EvidenceError("Invalid carlos-labpull release pin")
    return match[1]


def package_name(version):
    return f"carlos-labpull_{version}_all.deb"


def verify_provenance(package, version):
    subprocess.run(
        ["gh", "attestation", "verify", str(package), "--repo", REPO,
         "--signer-workflow", f"{REPO}/.github/workflows/release.yml",
         "--source-ref", f"refs/tags/{version}"],
        check=True,
    )


def fetch(version, destination):
    """Verify a published package before handing its bytes to release CI."""
    state = subprocess.check_output(
        ["gh", "release", "view", version, "--repo", REPO, "--json", "isDraft", "--jq", ".isDraft"],
        text=True,
    )
    if state.strip() != "false":
        raise EvidenceError(f"Carlos Lab Pull {version} must be published before CARLOS")

    name = package_name(version)
    destination.mkdir(parents=True, exist_ok=True)
    subprocess.run(
        ["gh", "release", "download", version, "--repo", REPO, "--dir", str(destination),
         "--pattern", name, "--pattern", name + ".sha256", "--clobber"],
        check=True,
    )
    package = destination / name
    with package.open("rb") as stream:
        digest = hashlib.file_digest(stream, "sha256").hexdigest()
    if (destination / (name + ".sha256")).read_text().strip() != f"{digest}  {name}":
        raise EvidenceError(f"Checksum mismatch for {name}")
    metadata = subprocess.check_output(
        ["dpkg-deb", "-f", str(package), "Package", "Version", "Architecture"], text=True,
    )
    if dict(line.split(": ", 1) for line in metadata.splitlines()) != {
        "Package": "carlos-labpull", "Version": version, "Architecture": "all",
    }:
        raise EvidenceError(f"Unexpected Debian package metadata for {name}")
    verify_provenance(package, version)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--destination", type=Path, help="Download and verify the pinned package here")
    args = parser.parse_args()
    version = pinned_version(ROOT)
    if version is None:
        parser.error("debian/carlos-labpull.pin is required")
    if args.destination is None:
        print(package_name(version))
    else:
        fetch(version, args.destination)


if __name__ == "__main__":
    main()
