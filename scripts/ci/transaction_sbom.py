#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Complete the Tomcat and JSTL subset metadata before release signing."""
import argparse
import hashlib
import json
from pathlib import Path

COMPONENT = Path(__file__).resolve().parents[2] / "third-party/tomcat-transaction/component.json"


def describe_jstl(bom):
    """CycloneDX can resolve the local JAR without reading its POM and license."""
    providers = [item for item in bom["components"] if item["name"] in {
        "carlos-jstl", "jakarta.servlet.jsp.jstl-api", "jakarta.servlet.jsp.jstl", "taglibs-shade"}]
    if len(providers) != 1 or providers[0].get("group") != "io.github.carlos_emr" or (
            providers[0]["name"], providers[0]["version"]) != ("carlos-jstl", "1.0.0"):
        raise ValueError("expected only the CARLOS JSTL subset")
    provider = providers[0]
    root = COMPONENT.parents[2]
    artifact = root / "local_repo/io/github/carlos_emr/carlos-jstl/1.0.0/carlos-jstl-1.0.0.jar"
    if {"alg": "SHA-256", "content": hashlib.sha256(artifact.read_bytes()).hexdigest()} not in provider["hashes"]:
        raise ValueError("JSTL SBOM hash differs from local_repo")
    provider["licenses"] = [{"license": {"id": "Apache-2.0"}}]
    provider["description"] = ("Core, formatting and functions from Jakarta Tags API 3.0.2, "
                               "GlassFish JSTL 3.0.1 and Apache TomEE taglibs-shade 10.3.0. "
                               "See third-party/jstl for the file selection and Jakarta URI aliases.")


def add_component(bom):
    if bom["bomFormat"] != "CycloneDX" or bom["specVersion"] != "1.6":
        raise ValueError("expected a CycloneDX 1.6 release SBOM")
    component = json.loads(COMPONENT.read_text(encoding="utf-8"))
    ref = component["bom-ref"]
    root = bom["metadata"]["component"]["bom-ref"]
    dependencies = bom["dependencies"]
    parents = [edge for edge in dependencies if edge["ref"] == root]
    if len(parents) != 1 or not parents[0]["dependsOn"]:
        raise ValueError("missing or ambiguous CARLOS dependency graph")
    for existing in bom["components"]:
        if existing["bom-ref"] == ref or existing["name"] in {"jakarta.transaction-api", "sardine-api"}:
            raise ValueError(f"duplicate transaction component: {existing['name']}")
    if any(ref == edge["ref"] or ref in edge.get("dependsOn", []) for edge in dependencies):
        raise ValueError("unexpected existing transaction dependency")
    bom["components"].append(component)
    parents[0]["dependsOn"].append(ref)
    dependencies.append({"ref": ref, "dependsOn": []})


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("input", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    document = json.loads(args.input.read_text(encoding="utf-8"))
    add_component(document)
    describe_jstl(document)
    args.output.write_text(json.dumps(document, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
