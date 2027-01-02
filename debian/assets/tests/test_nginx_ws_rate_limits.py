# SPDX-License-Identifier: AGPL-3.0-or-later
# Copyright (C) 2026 CARLOS Contributors
"""The packaged nginx front door rate-limits the /ws OAuth surfaces (issue #4429).

`/ws/services` and `/ws/oauth/authorize` once had no `limit_req`, so an
anonymous client could drive unbounded rejected-call traffic (each one a
synchronous audit insert) through the proxy. These checks pin that every
`limit_req` / `limit_conn` zone a location uses is declared at http level, and
that the routes named in the issue fall into a throttled location.

Run (from the repository root):
    python3 -m unittest discover -s debian/assets/tests
"""

import json
import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
SITE = ROOT / "debian" / "assets" / "nginx" / "carlos-emr.conf"
LIMITS = ROOT / "debian" / "assets" / "nginx" / "conf.d" / "carlos-emr-limits.conf"
SITE_HTTP = ROOT / "debian" / "assets" / "nginx" / "conf.d" / "carlos-emr-site-http.conf"
# Declarations added after 2026.08.0-beta11 shipped carlos-emr-site-http.conf.
ONEID_HTTP = ROOT / "debian" / "assets" / "nginx" / "conf.d" / "carlos-emr-oneid-http.conf"
SMART_HTTP = ROOT / "debian" / "assets" / "nginx" / "conf.d" / "carlos-emr-smart-http.conf"
MOBILE_HTTP = ROOT / "debian" / "assets" / "nginx" / "conf.d" / "carlos-emr-mobile-http.conf"
STATIC_HTTP = ROOT / "debian" / "assets" / "nginx" / "conf.d" / "carlos-emr-static-http.conf"
CAMERA_HTTP = ROOT / "debian" / "assets" / "nginx" / "conf.d" / "carlos-emr-camera-http.conf"
APPLICATION_HTTP = LIMITS.parent / "carlos-emr-application-http.conf"
# Every http-level file the package installs in /etc/nginx/conf.d.
HTTP_FILES = (LIMITS, SITE_HTTP, ONEID_HTTP, SMART_HTTP, MOBILE_HTTP, STATIC_HTTP, CAMERA_HTTP, APPLICATION_HTTP)
# Those that a published release has shipped.
PUBLISHED_HTTP_FILES = (LIMITS, SITE_HTTP)
HEADERS = ROOT / "debian" / "assets" / "nginx" / "snippets" / "carlos-emr-headers.conf"

# The zones carlos-emr-limits.conf declared in the last published release
# (2026.08.0-beta10). The file is a conffile: an operator who edited it keeps
# that copy across upgrades, so a zone the site needs that is added to it later
# is missing on their install and nginx refuses the site. New declarations go
# in a file no published release has shipped (carlos-emr-site-http.conf).
PUBLISHED_LIMITS_ZONES = frozenset({
    "carlos_login", "carlos_login_conn", "carlos_wsapi", "carlos_wsauth",
    "carlos_wsauth_conn", "carlos_wsrest", "carlos_wsrevoke", "carlos_wssoap",
    "carlos_wssoap_conn",
})
# The same for carlos-emr-site-http.conf, which 2026.08.0-beta11 and beta12 shipped.
PUBLISHED_SITE_HTTP_ZONES = frozenset({"carlos_wsservices_conn", "carlos_wsauthorize_conn"})
PUBLISHED_SITE_HTTP_MAPS = frozenset({"carlos_rate_limit_key", "carlos_enforcing_csp"})

# Zones builds of 2026.08 that were never released declared in their
# carlos-emr-limits.conf or carlos-emr-site-http.conf. Such a build's edited copy
# can be kept on upgrade, and nginx refuses a zone declared twice, so these names
# are never declared again.
UNRELEASED_LIMITS_ZONES = frozenset({"carlos_wsapi_conn", "carlos_wsconsent_conn",
                                     # 2026.09 development builds (ONE ID, #6440)
                                     "carlos_oneid", "carlos_oneid_conn",
                                     # carlos-emr-site-http.conf (mobile API, #7287)
                                     "carlos_mobile_auth_conn", "carlos_mobile_api_conn"})
# Log formats such builds declared there: nginx refuses a log format declared twice too.
UNRELEASED_LOG_FORMATS = frozenset({"carlos_redacted"})


def strip_comments(text):
    # Whole-line comments only: nginx also treats a mid-line `#` as a comment, but
    # a quoted location regex may legitimately contain " #", which a looser strip
    # would silently truncate.
    return "\n".join(re.sub(r"^\s*#.*$", "", ln) for ln in text.splitlines())


def declared_zones(files):
    text = "\n".join(strip_comments(f.read_text(encoding="utf-8")) for f in files)
    return re.findall(r"limit_(?:req|conn)_zone\s+\S+\s+zone=(\w+):", text)


def declared_maps(files):
    text = "\n".join(strip_comments(f.read_text(encoding="utf-8")) for f in files)
    return re.findall(r"(?m)^\s*map\s+\S+\s+\$(\w+)", text)


def throttled_locations():
    """[(regex, body)] for every `location ~*` block that sets limit_req."""
    text = strip_comments(SITE.read_text(encoding="utf-8"))
    out = []
    for m in re.finditer(r'location\s+~\*\s+"([^"]+)"\s*\{([^}]*)\}', text):
        if "limit_req " in m.group(2):
            out.append((m.group(1), m.group(2)))
    return out


def route_throttle(path):
    """The location body that handles `path`, as nginx would match it
    (first matching regex location, case-insensitive)."""
    text = strip_comments(SITE.read_text(encoding="utf-8"))
    for m in re.finditer(r'location\s+~\*\s+"([^"]+)"\s*\{([^}]*)\}', text):
        # nginx PCRE and Python agree on the constructs used here
        if re.search(m.group(1), path, re.IGNORECASE):
            return m.group(2)
    return None


class TestWsRateLimits(unittest.TestCase):

    def test_both_discovery_documents_have_the_discovery_limit(self):
        for name in ("smart-configuration", "openid-configuration"):
            with self.subTest(name=name):
                body = route_throttle(f"/carlos/fhir/r4/.well-known/{name}")
                self.assertIn("zone=carlos_smart_discovery ", body)
        self.assertNotIn("zone=carlos_smart_discovery ",
                         route_throttle("/carlos/fhir/r4/.well-known/other-configuration"))

    def test_mobile_throttles_preserve_the_json_error_contract(self):
        site = strip_comments(SITE.read_text(encoding="utf-8"))
        metadata = site.split("location = /.well-known/oauth-authorization-server/carlos {", 1)[1].split("}", 1)[0]
        for body in (metadata, route_throttle("/carlos/oauth2/token"), route_throttle("/carlos/mobile/v1/me")):
            self.assertIn("error_page 429 = @mobile_rate_limited;", body)
        handler = site.split("location @mobile_rate_limited {", 1)[1].split("\n    }", 1)[0]
        self.assertIn("default_type application/json;", handler)
        self.assertIn("include /etc/nginx/snippets/carlos-emr-headers.conf;", handler)
        self.assertIn("add_header Retry-After 1 always;", handler)
        self.assertIn("add_header X-Correlation-ID $carlos_mobile_correlation_id always;", handler)
        # The handler must answer with the throttle status itself and a body an app can parse.
        answer = re.search(r"return\s+(\d{3})\s+'([^']*)'\s*;", handler)
        self.assertIsNotNone(answer, "the mobile throttle handler returns no literal body")
        self.assertEqual(answer.group(1), "429")
        self.assertEqual(
            json.loads(answer.group(2)),
            {"error": "rate_limited", "correlationId": "$carlos_mobile_correlation_id"},
        )

    def test_declared_zones_cover_every_zone_in_use(self):
        limits = "\n".join(strip_comments(f.read_text(encoding="utf-8")) for f in HTTP_FILES)
        req_zones = set(re.findall(r"limit_req_zone\s+\S+\s+zone=(\w+):", limits))
        conn_zones = set(re.findall(r"limit_conn_zone\s+\S+\s+zone=(\w+):", limits))
        for _, body in throttled_locations():
            for z in re.findall(r"limit_req\s+zone=(\w+)", body):
                self.assertIn(z, req_zones)
            for z in re.findall(r"limit_conn\s+(\w+)\s", body):
                self.assertIn(z, conn_zones)

    def test_every_zone_is_declared_once_and_the_published_conffile_gains_none(self):
        declared = []
        for f in HTTP_FILES:
            text = strip_comments(f.read_text(encoding="utf-8"))
            declared += re.findall(r"limit_(?:req|conn)_zone\s+\S+\s+zone=(\w+):", text)
        # nginx refuses a zone declared twice
        self.assertEqual(len(declared), len(set(declared)))
        limits = strip_comments(LIMITS.read_text(encoding="utf-8"))
        in_limits = set(re.findall(r"limit_(?:req|conn)_zone\s+\S+\s+zone=(\w+):", limits))
        self.assertLessEqual(in_limits, PUBLISHED_LIMITS_ZONES)
        self.assertNotRegex(limits, r"(?m)^\s*map\s",
                            "a map the site needs belongs in carlos-emr-site-http.conf")
        self.assertFalse(set(declared) & UNRELEASED_LIMITS_ZONES)
        log_formats = []
        for f in HTTP_FILES:
            log_formats += re.findall(r"(?m)^\s*log_format\s+(\w+)", strip_comments(f.read_text(encoding="utf-8")))
        self.assertEqual(len(log_formats), len(set(log_formats)))
        self.assertFalse(set(log_formats) & UNRELEASED_LOG_FORMATS)
        # nginx uses the last of two maps for one variable: the new file must be
        # read after a kept limits file that still carries a stale copy.
        self.assertGreater(SITE_HTTP.name, LIMITS.name)
        self.assertGreater(SMART_HTTP.name, SITE_HTTP.name)

    def test_an_edited_copy_of_a_published_conffile_leaves_nothing_undeclared(self):
        # An operator who edited one of these files keeps the published copy. The new
        # site then finds only what that copy declares and what the other files bring:
        # nginx refuses an unknown variable or zone and does not start again.
        self.assertEqual(sorted(HTTP_FILES), sorted(LIMITS.parent.glob("*.conf")))
        new_files = [f for f in HTTP_FILES if f not in PUBLISHED_HTTP_FILES]
        site = strip_comments(SITE.read_text(encoding="utf-8"))
        zones = set(re.findall(r"limit_req\s+zone=(\w+)", site)) | set(re.findall(r"limit_conn\s+(\w+)\s", site))
        self.assertFalse(zones - PUBLISHED_LIMITS_ZONES - PUBLISHED_SITE_HTTP_ZONES - set(declared_zones(new_files)))

        readers = [SITE, HEADERS, *new_files]
        text = "\n".join(strip_comments(f.read_text(encoding="utf-8")) for f in readers)
        variables = set(re.findall(r"\$(carlos_\w+)", text)) - set(re.findall(r"\bset\s+\$(\w+)", text))
        self.assertFalse(variables - PUBLISHED_SITE_HTTP_MAPS - set(declared_maps(new_files)))

    def test_the_published_site_http_conffile_gains_nothing(self):
        self.assertLessEqual(set(declared_zones([SITE_HTTP])), PUBLISHED_SITE_HTTP_ZONES)
        self.assertLessEqual(set(declared_maps([SITE_HTTP])), PUBLISHED_SITE_HTTP_MAPS)

    def test_every_http_file_is_installed_and_its_zones_are_compared_on_upgrade(self):
        rules = (ROOT / "debian" / "rules").read_text(encoding="utf-8")
        scripts = [(ROOT / "debian" / name).read_text(encoding="utf-8")
                   for name in ("carlos-emr.preinst", "carlos-emr.postinst")]
        for f in HTTP_FILES:
            with self.subTest(file=f.name):
                self.assertRegex(rules, r"install -m 0644 debian/assets/nginx/conf\.d/" + re.escape(f.name)
                                 + r" \\\n\s*\$\(STAGE\)/etc/nginx/conf\.d/" + re.escape(f.name))
                if declared_zones([f]):
                    for script in scripts:
                        self.assertIn(":-/etc/nginx/conf.d/" + f.name + "}", script)

    def test_issue_4429_routes_are_throttled(self):
        for path in (
            "/carlos/ws/services/oauth/info",
            "/carlos/ws/services",
            "/carlos/ws/oauth/authorize",
            "/carlos/ws;x/services/demographics",
            "/carlos/ws/oauth;x/authorize",
            "/carlos;jsessionid=x/ws/services/x",
        ):
            with self.subTest(path=path):
                body = route_throttle(path)
                self.assertIsNotNone(body)
                self.assertIn("limit_req ", body)
                self.assertIn("limit_req_status 429", body)

    def test_previously_throttled_routes_stay_throttled(self):
        for path in ("/carlos/ws/LoginService", "/carlos/ws/oauth/initiate",
                     "/carlos/ws/oauth/token", "/carlos/login"):
            with self.subTest(path=path):
                self.assertIn("limit_req ", route_throttle(path) or "")

    def test_pages_and_assets_are_not_throttled(self):
        # The NAT "waiting room" rule: ordinary application traffic is unthrottled.
        # (The session REST API, /carlos/ws/rs, has a generous zone of its own:
        # test_nginx_front_door.TestSessionRestThrottle.)
        for path in ("/carlos/loginResource/a.js",
                     "/carlos/provider/providercontrol", "/carlos/ws/servicesfoo"):
            with self.subTest(path=path):
                self.assertNotIn("limit_req ", route_throttle(path) or "")

    def test_services_zone_is_separate_from_credential_zones(self):
        body = route_throttle("/carlos/ws/services/x")
        self.assertNotIn("zone=carlos_login", body)
        self.assertNotIn("zone=carlos_wsauth", body)

    def test_oauth_and_services_enforce_connection_ceilings_and_body_caps(self):
        for path in ("/carlos/ws/oauth/initiate", "/carlos/ws/oauth/token", "/carlos/ws/oauth/authorize"):
            with self.subTest(path=path):
                body = route_throttle(path) or ""
                self.assertIn("client_max_body_size 16k;", body)
                self.assertIn("limit_conn ", body)
                self.assertIn("limit_conn_status 429;", body)

        authorize_body = route_throttle("/carlos/ws/oauth/authorize") or ""
        self.assertIn("limit_conn carlos_wsauthorize_conn ", authorize_body)

        services_body = route_throttle("/carlos/ws/services/demographics") or ""
        self.assertIn("limit_conn carlos_wsservices_conn ", services_body)
        self.assertIn("limit_conn_status 429;", services_body)

    def test_connection_zones_are_not_shared_between_ws_routes(self):
        # nginx counts a limit_conn zone per key across every location using it, so
        # two routes sharing a zone starve each other (#6677 review): held
        # /ws/services connections would 429 the consent page from the same address.
        zones_by_route = {}
        for path in ("/carlos/ws/oauth/authorize", "/carlos/ws/services/demographics",
                     "/carlos/ws/oauth/token", "/carlos/ws/LoginService",
                     "/carlos/ws/DemographicService"):
            body = route_throttle(path) or ""
            zones = re.findall(r"limit_conn\s+(\w+)\s+\d+;", body)
            with self.subTest(path=path):
                self.assertEqual(len(zones), 1, f"{path} should use exactly one connection zone")
            zones_by_route[path] = zones[0] if zones else None
        self.assertNotEqual(zones_by_route["/carlos/ws/oauth/authorize"],
                            zones_by_route["/carlos/ws/services/demographics"])
        self.assertNotIn(zones_by_route["/carlos/ws/oauth/authorize"],
                         {zones_by_route["/carlos/ws/DemographicService"]})
        self.assertNotIn(zones_by_route["/carlos/ws/services/demographics"],
                         {zones_by_route["/carlos/ws/oauth/token"], zones_by_route["/carlos/ws/DemographicService"]})


if __name__ == "__main__":
    unittest.main()
