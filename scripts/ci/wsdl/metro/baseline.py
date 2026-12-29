# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Restore the frozen synthetic HTTP fixtures without running any legacy libraries."""
import csv
import hashlib
import json
from pathlib import Path
import shutil
import sys


ROOT = Path(__file__).resolve().parents[4]
FIXTURES = ROOT / "src/test/resources/wsdl"
PUBLISHED = ROOT / "src/main/resources/wsdl/published"


def wsdl(service, slash=False):
    address = b"http://localhost/carlos/ws/" + service.encode()
    data = (PUBLISHED / (service + ".wsdl")).read_bytes()
    normalized = data.replace(b"http://127.0.0.1:18080", b"http://localhost")
    if address not in normalized:
        raise ValueError(f"Unexpected frozen address for {service}")
    return normalized.replace(address, address + b"/") if slash else normalized


def restore(root):
    target = root / "control"
    target.mkdir()
    http = FIXTURES / "http"
    fixtures = dict(line.split("=", 1) for line in (FIXTURES / "responses.properties").read_text().splitlines()
                    if line and not line.startswith("#"))
    bodies = json.loads((http / "bodies.json").read_text())
    for filename in ("cases.tsv", "compatibility.tsv"):
        shutil.copyfile(http / filename, target / filename)
        with (target / filename).open(newline="") as stream:
            for row in csv.DictReader(stream, delimiter="\t"):
                key, group = row["key"], row["group"]
                if group in ("wsdl", "metadata"):
                    data = wsdl(key if group == "wsdl" else "LoginService", key == "metadata-5")
                elif key in bodies:
                    value = bodies[key]
                    if value.startswith("@"):
                        value = bodies[value[1:]]
                    data = value.encode({"latin1": "iso-8859-1", "utf16": "utf-16-be"}.get(key, "utf-8"))
                else:
                    data = fixtures["SystemInfoService.isAlive" if group == "profile" else key].encode()
                (target / (key.replace("/", "_") + ".body")).write_bytes(data)
    # The envelope must match the original before the independent XSD check can use it.
    for line in (http / "requests.sha256").read_text().splitlines():
        expected, name = line.split()
        data = (root / "trial" / name).read_bytes()
        if hashlib.sha256(data).hexdigest() != expected:
            raise ValueError(f"SOAP request changed for {name}")
        (target / name).write_bytes(data)


if __name__ == "__main__":
    restore(Path(sys.argv[1]))
