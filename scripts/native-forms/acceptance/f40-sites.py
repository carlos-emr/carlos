# Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
# SPDX-License-Identifier: AGPL-3.0-or-later
"""Prepare disposable F40 test sites from the pinned external package. Never target a clinic."""
import hashlib
import json
from pathlib import Path
import sys
from zipfile import ZipFile


def sites(assembled, root):
    digest = "b05440349e200c2a3a1a849739374ec3beeedb33df3e19cf20bfa40e3c566f50"
    generation = "20260101000001-000000000001"
    package, = json.loads((assembled / "grants-for-review.json").read_text())["packages"]
    if package["id"] != "mental-health" or package["manifest"] != digest:
        raise ValueError("Expected the F40 review package")
    package.update(state="active", path=f"packages/mental-health/3.0.1-{digest[:12]}")
    source = dict(key="formMentalHealth", label="Mental Health", names=["Mental Health"], write="append",
                  access={"denyWhenExcluded": ["_formMentalHealth"]},
                  relations={"record": dict(table="formMentalHealth", id="ID", patient="demographic_no",
                                            author="provider_no", created="formCreated", edited="formEdited")})
    root.mkdir(mode=0o700)
    with ZipFile(assembled / "mental-health-3.0.1.zip") as archive:
        if hashlib.sha256(archive.read("manifest.json")).hexdigest() != digest:
            raise ValueError("Unexpected manifest")
        for case in ("active", "removed", "unreadable", "unapproved"):
            site = root / case
            folder = site / "generations" / generation
            folder.mkdir(parents=True)
            if case != "removed":
                archive.extractall(folder / package["path"])
            grants = [] if case in ("removed", "unapproved") else [package]
            policy = dict(format=1, generation=generation, packages=grants)
            (folder / "policy.json").write_text(json.dumps(policy))
            (folder / "inventory.json").write_text(json.dumps(dict(format=1, sources=[source])))
            (site / "CURRENT").write_text("invalid\n" if case == "unreadable" else generation + "\n")


if __name__ == "__main__":
    sites(Path(sys.argv[1]), Path(sys.argv[2]))
