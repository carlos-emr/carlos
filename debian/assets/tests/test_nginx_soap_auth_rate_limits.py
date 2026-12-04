# SPDX-License-Identifier: AGPL-3.0-only
# Copyright (C) 2026 CARLOS Contributors
"""Every SOAP UsernameToken service sits behind the SOAP credential rate limit.

Each SOAP data service (ScheduleService, DemographicService, ...) checks a
WS-Security UsernameToken on every call, and that token may carry the account's
password, so every call is a password guess. Only /ws/LoginService used to be
in the `carlos_wsauth` zone, which left the same guess one URL away and
unthrottled. These checks read the endpoints from spring_ws.xml, so a new SOAP
endpoint that the nginx location does not name fails here.

/ws/rs (session REST), /ws/services (OAuth data API) and the OAuth consent page
are not SOAP credential routes and must stay out of this zone.

Run (from the repository root; CI runs the same unittest discovery through
scripts/ci/run-python-release-tests.py):
    python3 -m unittest discover -s debian/assets/tests
or this module alone:
    python3 -m unittest discover -s debian/assets/tests -p test_nginx_soap_auth_rate_limits.py
"""

import re
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
SITE = ROOT / "debian" / "assets" / "nginx" / "carlos-emr.conf"
SPRING_WS = ROOT / "src" / "main" / "resources" / "spring_ws.xml"

JAXWS = "{http://cxf.apache.org/jaxws}"
SOAP_AUTH_INTERCEPTOR = "authenticationInWSS4JInterceptor"
SOAP_AUTH_ZONE = "zone=carlos_wsauth "


def strip_comments(text):
    # Whole-line comments only, as in test_nginx_ws_rate_limits.py: a quoted
    # location regex may legitimately contain " #".
    return "\n".join(re.sub(r"^\s*#.*$", "", ln) for ln in text.splitlines())


def route_body(path):
    """The body of the first regex location nginx would pick for `path`."""
    text = strip_comments(SITE.read_text(encoding="utf-8"))
    for m in re.finditer(r'location\s+~\*\s+"([^"]+)"\s*\{([^}]*)\}', text):
        if re.search(m.group(1), path, re.IGNORECASE):
            return m.group(2)
    return None


def soap_endpoints():
    """(address, authenticated) for every jaxws:endpoint in spring_ws.xml."""
    tree = ET.parse(SPRING_WS)
    out = []
    for endpoint in tree.getroot().iter(JAXWS + "endpoint"):
        refs = [ref.get("bean") for ref in endpoint.iter() if ref.tag.endswith("ref")]
        out.append((endpoint.get("address"), SOAP_AUTH_INTERCEPTOR in refs))
    return out


class TestSoapAuthRateLimit(unittest.TestCase):

    def test_spring_ws_declares_the_expected_soap_surface(self):
        # Guards the parser: if it found nothing, every check below would pass vacuously.
        endpoints = dict(soap_endpoints())
        self.assertTrue(endpoints.get("/ScheduleService"))
        self.assertTrue(endpoints.get("/LabUploadService"))
        self.assertIn("/LoginService", endpoints)
        self.assertGreaterEqual(sum(1 for authed in endpoints.values() if authed), 12)

    def test_every_username_token_service_is_in_the_soap_auth_zone(self):
        for address, authenticated in soap_endpoints():
            if not authenticated:
                continue
            for path in (
                "/carlos/ws" + address,
                "/carlos/ws" + address + "?wsdl",
                "/carlos/ws;x" + address,
                "/carlos;jsessionid=x/ws" + address,
                "/carlos/ws" + address + ";x",
            ):
                with self.subTest(path=path):
                    body = route_body(path) or ""
                    self.assertIn(SOAP_AUTH_ZONE, body)
                    self.assertIn("limit_req_status 429", body)
                    self.assertIn("limit_conn carlos_wsauth_conn ", body)

    def test_login_service_and_oauth_credential_legs_keep_the_soap_auth_zone(self):
        for path in ("/carlos/ws/LoginService", "/carlos/ws/oauth/initiate",
                     "/carlos/ws/oauth/token"):
            with self.subTest(path=path):
                self.assertIn(SOAP_AUTH_ZONE, route_body(path) or "")

    def test_non_soap_ws_routes_stay_out_of_the_soap_auth_zone(self):
        for path in ("/carlos/ws/rs/schedule/x", "/carlos/ws/services/demographics",
                     "/carlos/ws/oauth/authorize", "/carlos/ws/ScheduleServiceX",
                     "/carlos/ws/rs/ScheduleService"):
            with self.subTest(path=path):
                self.assertNotIn(SOAP_AUTH_ZONE, route_body(path) or "")

    def test_loopback_only_system_info_service_is_still_refused(self):
        self.assertIn("return 404", route_body("/carlos/ws/SystemInfoService") or "")


if __name__ == "__main__":
    unittest.main()
