#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Add the Tomcat sources invisible to the Maven dependency graph before release signing."""
import argparse
import json
from pathlib import Path

COMPONENT = Path(__file__).resolve().parents[2] / "third-party/tomcat-transaction/component.json"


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
    args.output.write_text(json.dumps(document, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
