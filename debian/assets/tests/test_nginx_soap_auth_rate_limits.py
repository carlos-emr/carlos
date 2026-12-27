# SPDX-License-Identifier: AGPL-3.0-or-later
# Copyright (C) 2026 CARLOS Contributors
"""Every SOAP UsernameToken service sits behind a per-address rate limit.

Each SOAP data service (ScheduleService, DemographicService, ...) checks a
WS-Security UsernameToken on every call, and that token may carry the account's
password, so every call is a password guess. Only /ws/LoginService used to be
throttled, which left the same guess one URL away and unthrottled. These checks
read the endpoints from web.xml, so a new SOAP endpoint that the nginx
location does not name fails here.

The data services are an integration's ordinary workload, so they get a zone
of their own (`carlos_wssoap`, the carlos-podman WAF's zone and rate) and do
not share `carlos_wsauth` with LoginService and the OAuth token legs: a busy
sync must not use up the budget another integration at the same address needs
to obtain or renew its credentials.

/ws/rs (session REST), /ws/services (OAuth data API) and the OAuth consent page
are not SOAP routes and must stay out of both zones.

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
WEB_XML = ROOT / "src" / "main" / "webapp" / "WEB-INF" / "web.xml"
WSDL_DIR = ROOT / "src" / "main" / "resources" / "wsdl" / "published"
LIMITS = ROOT / "debian" / "assets" / "nginx" / "conf.d" / "carlos-emr-limits.conf"
SITE_HTTP = ROOT / "debian" / "assets" / "nginx" / "conf.d" / "carlos-emr-site-http.conf"
ONEID_HTTP = ROOT / "debian" / "assets" / "nginx" / "conf.d" / "carlos-emr-oneid-http.conf"
SMART_HTTP = ROOT / "debian" / "assets" / "nginx" / "conf.d" / "carlos-emr-smart-http.conf"

SOAP_SERVLET = "io.github.carlos_emr.carlos.webserv.MetroSoapServlet"
CREDENTIAL_ZONE = "zone=carlos_wsauth "
SOAP_DATA_ZONE = "zone=carlos_wssoap "
CREDENTIAL_PATHS = ("/carlos/ws/LoginService", "/carlos/ws/oauth/initiate",
                    "/carlos/ws/oauth/token")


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


def limit_req_rates():
    """zone name -> requests per second, from the http-level limits file."""
    text = strip_comments(LIMITS.read_text(encoding="utf-8"))
    return {m.group(1): int(m.group(2)) for m in re.finditer(
        r"limit_req_zone\s+\S+\s+zone=(\w+):\S+\s+rate=(\d+)r/s;", text)}


def zone_keys():
    """zone name -> the key each limit_req_zone / limit_conn_zone counts by."""
    text = "\n".join(strip_comments(f.read_text(encoding="utf-8")) for f in (LIMITS, SITE_HTTP, ONEID_HTTP, SMART_HTTP))
    return {m.group(2): m.group(1) for m in re.finditer(
        r"limit_(?:req|conn)_zone\s+(\S+)\s+zone=(\w+):", text)}


def soap_endpoints():
    """The data services require UsernameToken. Login issues it and SystemInfo is local only."""
    root = ET.parse(WEB_XML).getroot()
    names = {servlet.findtext("{*}servlet-name") for servlet in root.findall("{*}servlet")
             if servlet.findtext("{*}servlet-class") == SOAP_SERVLET}
    for mapping in root.findall("{*}servlet-mapping"):
        if mapping.findtext("{*}servlet-name") in names:
            for pattern in mapping.findall("{*}url-pattern"):
                address = pattern.text.removeprefix("/ws")
                yield address, address.rstrip("/") not in {"/LoginService", "/SystemInfoService"}


class TestSoapAuthRateLimit(unittest.TestCase):

    def test_web_xml_maps_both_paths_for_every_published_service(self):
        # Guards the parser: if it found nothing, every check below would pass vacuously.
        endpoints = dict(soap_endpoints())
        expected = {"/" + wsdl.stem + suffix for wsdl in WSDL_DIR.glob("*.wsdl") for suffix in ("", "/")}
        self.assertEqual(set(endpoints), expected)
        self.assertTrue(endpoints.get("/ScheduleService"))
        self.assertTrue(endpoints.get("/LabUploadService"))
        self.assertIn("/LoginService", endpoints)
        self.assertGreaterEqual(sum(1 for authed in endpoints.values() if authed), 11)

    def test_every_username_token_service_is_in_the_soap_data_zone(self):
        for address, authenticated in soap_endpoints():
            if not authenticated or address == "/LoginService":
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
                    self.assertIn(SOAP_DATA_ZONE, body)
                    self.assertIn("limit_req_status 429", body)
                    # proxy_request_buffering is off, so a slow-drip body holds a
                    # Tomcat worker: these pre-auth routes need a connection ceiling.
                    self.assertIn("limit_conn carlos_wssoap_conn ", body)
                    self.assertIn("limit_conn_status 429", body)

    def test_soap_data_services_do_not_spend_the_credential_budget(self):
        for address, authenticated in soap_endpoints():
            if not authenticated or address == "/LoginService":
                continue
            with self.subTest(address=address):
                body = route_body("/carlos/ws" + address) or ""
                self.assertNotIn(CREDENTIAL_ZONE, body)
                self.assertNotIn("carlos_wsauth_conn", body)

    def test_login_service_and_oauth_credential_legs_keep_the_credential_zone(self):
        for path in CREDENTIAL_PATHS:
            with self.subTest(path=path):
                body = route_body(path) or ""
                self.assertIn(CREDENTIAL_ZONE, body)
                self.assertIn("limit_conn carlos_wsauth_conn ", body)
                self.assertNotIn(SOAP_DATA_ZONE, body)

    def test_soap_data_zone_is_declared_at_the_podman_rate(self):
        rates = limit_req_rates()
        self.assertEqual(rates.get("carlos_wssoap"), 20)
        self.assertEqual(rates.get("carlos_wsauth"), 10)

    def test_soap_zones_count_per_client_address(self):
        keys = zone_keys()
        for zone in ("carlos_wsauth", "carlos_wsauth_conn", "carlos_wssoap", "carlos_wssoap_conn"):
            with self.subTest(zone=zone):
                self.assertEqual(keys.get(zone), "$carlos_rate_limit_key")

    def test_non_soap_ws_routes_stay_out_of_the_soap_zones(self):
        for path in ("/carlos/ws/rs/schedule/x", "/carlos/ws/services/demographics",
                     "/carlos/ws/oauth/authorize", "/carlos/ws/ScheduleServiceX",
                     "/carlos/ws/rs/ScheduleService"):
            with self.subTest(path=path):
                body = route_body(path) or ""
                self.assertNotIn(CREDENTIAL_ZONE, body)
                self.assertNotIn(SOAP_DATA_ZONE, body)

    def test_loopback_only_system_info_service_is_still_refused(self):
        self.assertIn("return 404", route_body("/carlos/ws/SystemInfoService") or "")


if __name__ == "__main__":
    unittest.main()
