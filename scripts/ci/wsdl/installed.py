#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Check the disposable package installation's published WSDLs directly on Tomcat."""
import hashlib
from http.client import HTTPConnection
from pathlib import Path
import re


FIXTURES = Path(__file__).resolve().parents[3] / "src/test/resources/wsdl/responses.properties"


def check_contracts(host="127.0.0.1", port=18080):
    expected = re.findall(r"^([A-Za-z]+Service)=([0-9a-f]{64})$", FIXTURES.read_text(), re.MULTILINE)
    if len(expected) != 13 or len(dict(expected)) != 13:
        raise SystemExit("Expected exactly 13 distinct service digests")
    authority = f"http://{host}:{port}".encode()
    for service, digest in expected:
        path = f"/carlos/ws/{service}"
        connection = HTTPConnection(host, port, timeout=30)
        try:
            connection.request("GET", path + "?wsdl")
            response = connection.getresponse()
            if response.status != 200:
                raise SystemExit(f"{service} returned HTTP {response.status}")
            body = response.read()
        finally:
            connection.close()
        if authority + path.encode() not in body:
            raise SystemExit(f"{service} did not publish the requested address")
        actual = hashlib.sha256(body.replace(authority, b"http://localhost")).hexdigest()
        if actual != digest:
            raise SystemExit(f"{service} WSDL digest {actual} differs from {digest}")
    print(f"Matched {len(expected)} installed WSDLs against the release fixtures")


if __name__ == "__main__":
    check_contracts()
