# SPDX-License-Identifier: GPL-2.0-or-later
# Copyright (C) 2026 CARLOS Contributors
"""Request-target rules of the packaged Tomcat connector (debian/assets/tomcat/server.xml).

  * rejectSuspiciousURIs on every connector: Tomcat refuses (400) the paths
    the Servlet 6 specification calls suspicious (an empty segment carrying a
    path parameter, a dot segment carrying one, an encoded dot segment, an
    encoded control character or "/") instead of normalising them into a path
    the nginx front door did not match.
  * relaxedQueryChars keeps "[" and "]" (Ocean Toolbar URLs) and "|{}^", and
    no longer admits a raw quote, "<", ">" or "`" in a query string.

Run (from the repository root):
    python3 -m unittest discover -s debian/assets/tests
"""

import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
SERVER_XML = ROOT / "debian" / "assets" / "tomcat" / "server.xml"


def connectors():
    found = list(ET.parse(SERVER_XML).getroot().iter("Connector"))
    assert found, "server.xml declares no Connector"
    return found


class TestConnectorRequestTargets(unittest.TestCase):

    def test_every_connector_rejects_suspicious_uris(self):
        for connector in connectors():
            with self.subTest(port=connector.get("port")):
                self.assertEqual(connector.get("rejectSuspiciousURIs"), "true")

    def test_relaxed_query_chars_keep_only_what_carlos_urls_send_raw(self):
        for connector in connectors():
            with self.subTest(port=connector.get("port")):
                relaxed = connector.get("relaxedQueryChars") or ""
                self.assertEqual(sorted(relaxed), sorted("[]|{}^"))
                for refused in ('"', "<", ">", "`"):
                    self.assertNotIn(refused, relaxed)

    def test_connector_stays_on_loopback(self):
        # The premise both rules rest on: nginx is the only client that can
        # reach this connector from off the host.
        for connector in connectors():
            with self.subTest(port=connector.get("port")):
                self.assertEqual(connector.get("address"), "127.0.0.1")


if __name__ == "__main__":
    unittest.main()
