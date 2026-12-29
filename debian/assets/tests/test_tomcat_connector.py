# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright (C) 2026 CARLOS Contributors
"""Request-target and timeout rules of the packaged Tomcat connector (debian/assets/tomcat/server.xml).

  * rejectSuspiciousURIs on every connector: Tomcat refuses (400) the paths
    the Servlet 6 specification calls suspicious (an empty segment carrying a
    path parameter, a dot segment carrying one, an encoded dot segment, an
    encoded control character or "/") instead of normalising them into a path
    the nginx front door did not match.
  * relaxedQueryChars keeps "[" and "]" (Ocean Toolbar URLs) and "|{}^", and
    no longer admits a raw quote, "<", ">" or "`" in a query string.
  * connectionTimeout is as long as nginx's own limit on the connection, so
    Tomcat does not cut off a large download that a slow browser is still
    taking. PackagedProxyKeepAliveRegressionTest holds the rule for idle
    connections.

Run (from the repository root):
    python3 -m unittest discover -s debian/assets/tests
"""

import re
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
SERVER_XML = ROOT / "debian" / "assets" / "tomcat" / "server.xml"
NGINX_PROXY_PARAMS = ROOT / "debian" / "assets" / "nginx" / "proxy-params.conf"


def connectors():
    found = list(ET.parse(SERVER_XML).getroot().iter("Connector"))
    assert found, "server.xml declares no Connector"
    return found


def remote_ip_valves():
    found = [
        valve
        for valve in ET.parse(SERVER_XML).getroot().iter("Valve")
        if valve.get("className") == "org.apache.catalina.valves.RemoteIpValve"
    ]
    assert found, "server.xml declares no RemoteIpValve"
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

    def test_remote_ip_valve_forwards_public_https_port_from_loopback_proxy(self):
        # nginx sends `Host $host` (without port) and `X-Forwarded-Port $server_port`.
        # Tomcat's RemoteIpValve must read X-Forwarded-Port so non-default HTTPS
        # deployments (e.g. :8443) report the real public port in getServerPort()
        # for strict same-origin CSRF checks while trusting only loopback proxies.
        valves = remote_ip_valves()
        self.assertEqual(len(valves), 1)
        valve = valves[0]
        self.assertEqual(valve.get("remoteIpHeader"), "X-Forwarded-For")
        self.assertEqual(valve.get("protocolHeader"), "X-Forwarded-Proto")
        self.assertEqual(valve.get("protocolHeaderHttpsValue"), "https")
        self.assertEqual(valve.get("portHeader"), "X-Forwarded-Port")
        self.assertEqual(
            valve.get("internalProxies"),
            r"127\.0\.0\.1|0:0:0:0:0:0:0:1|::1",
        )

        proxy_params = NGINX_PROXY_PARAMS.read_text(encoding="utf-8")
        self.assertRegex(
            proxy_params,
            re.compile(r"^\s*proxy_set_header\s+X-Forwarded-Port\s+\$server_port;", re.MULTILINE),
        )
        self.assertRegex(
            proxy_params,
            re.compile(r"^\s*proxy_set_header\s+X-Forwarded-Proto\s+\$scheme;", re.MULTILINE),
        )


class TestConnectorTimeouts(unittest.TestCase):

    def test_tomcat_waits_for_nginx_as_long_as_nginx_waits_for_tomcat(self):
        # With proxy_max_temp_file_size 0, a large download makes Tomcat wait for
        # the browser, and connectionTimeout is how long. At 20 s, and at 65 s on
        # the slowest lines, it cut off downloads that nginx was still sending.
        proxy_params = NGINX_PROXY_PARAMS.read_text(encoding="utf-8")
        nginx_waits = re.search(r"^\s*proxy_read_timeout\s+([0-9]+)s;", proxy_params, re.MULTILINE)
        for connector in connectors():
            with self.subTest(port=connector.get("port")):
                self.assertGreaterEqual(int(connector.get("connectionTimeout")), int(nginx_waits[1]) * 1000)


if __name__ == "__main__":
    unittest.main()
