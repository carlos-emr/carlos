# SPDX-License-Identifier: AGPL-3.0-or-later
# Copyright (C) 2026 CARLOS Contributors
"""An nginx limits file kept from an earlier release, on upgrade.

carlos-emr-limits.conf is a conffile, so an operator who tuned a rate there
keeps their copy on upgrade, and a copy from a release that predates a zone
does not declare it. nginx then refuses the whole configuration ("zero size
shared memory zone"): the upgrade cannot reload the front door, and nginx does
not start again at the next reboot. A copy kept from 2026.08.0-beta9 or earlier
lacks the four zones beta10 added.

postinst's reconcile_nginx_missing_zones() declares each zone the site uses
that no loaded http-level file declares, with this release's default, in
carlos-emr-limits-missing.conf. These tests run that function, as postinst
does (under `set -e`), against a temporary /etc/nginx tree. A stand-in for
`nginx -t` reports what nginx 1.28 reports for a zone declared twice; the
release qualification ran the real nginx over a kept copy from every 2026.08
tag.

Run (from the repository root):
    python3 -m unittest discover -s debian/assets/tests
"""

import re
import stat
import subprocess
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
POSTINST = ROOT / "debian" / "carlos-emr.postinst"
PREINST = ROOT / "debian" / "carlos-emr.preinst"
POSTRM = ROOT / "debian" / "carlos-emr.postrm"
RULES = ROOT / "debian" / "rules"
README = ROOT / "debian" / "carlos-emr.README.Debian"
NGINX_ASSETS = ROOT / "debian" / "assets" / "nginx"
SITE = NGINX_ASSETS / "carlos-emr.conf"
LIMITS = NGINX_ASSETS / "conf.d" / "carlos-emr-limits.conf"
SITE_HTTP = NGINX_ASSETS / "conf.d" / "carlos-emr-site-http.conf"
ONEID_HTTP = NGINX_ASSETS / "conf.d" / "carlos-emr-oneid-http.conf"
SMART_HTTP = NGINX_ASSETS / "conf.d" / "carlos-emr-smart-http.conf"
MOBILE_HTTP = NGINX_ASSETS / "conf.d" / "carlos-emr-mobile-http.conf"
STATIC_HTTP = NGINX_ASSETS / "conf.d" / "carlos-emr-static-http.conf"
GENERATED = "carlos-emr-limits-missing.conf"
PACKAGED_DEFAULTS = "/usr/share/carlos-emr/skel/carlos-emr-limits.conf"

# The zones 2026.08.0-beta10 added to carlos-emr-limits.conf.
ADDED_IN_BETA10 = ("carlos_wsrest", "carlos_wsrevoke", "carlos_wssoap", "carlos_wssoap_conn")


def postinst_functions(*names):
    text = POSTINST.read_text(encoding="utf-8")
    found = []
    for name in names:
        match = re.search(r"^" + re.escape(name) + r"\(\)\s*\{.*?^\}", text, re.M | re.S)
        if match is None:
            raise AssertionError(name + "() is missing from postinst")
        found.append(match.group(0))
    return "\n\n".join(found)


def declaration(zone, text=None):
    """The packaged declaration of `zone` on one line, as the generated file writes it."""
    text = LIMITS.read_text(encoding="utf-8") if text is None else text
    match = re.search(r"^\s*(limit_(?:req|conn)_zone\s[^;]*zone=" + zone + r":[^;]*);", text, re.M)
    if match is None:
        raise AssertionError(zone + " is not declared in the packaged limits file")
    return re.sub(r"\s+", " ", match.group(1)).strip() + ";"


def without_zones(text, zones):
    """`text` without the declarations of `zones`, as a copy from an older release."""
    for zone in zones:
        text, count = re.subn(
            r"^\s*limit_(?:req|conn)_zone\s[^;\n]*zone=" + zone + r":[^;\n]*;[^\n]*\n", "", text,
            flags=re.M)
        if count != 1:
            raise AssertionError(zone)
    return text


def kept_beta9_copy():
    """A beta9-era limits file an operator tuned: one rate halved, the beta10 zones absent."""
    tuned = re.sub(r"(zone=carlos_login:10m rate=)10r/s", r"\g<1>5r/s", LIMITS.read_text(encoding="utf-8"))
    return without_zones(tuned, ADDED_IN_BETA10)


# Stand-in for `nginx -t -c <nginx.conf>`. FAKE_DUPLICATES lists zone:kind
# pairs; while the generated file declares such a zone, the test fails with the
# message nginx 1.28 gives for that kind of second declaration. Otherwise
# FAKE_OTHER_ERROR, when set, fails the test; else it passes. Every call is
# logged.
FAKE_NGINX = r"""#!/bin/sh
echo "$*" >> "${FAKE_NGINX_LOG}"
generated="$(dirname "$3")/conf.d/carlos-emr-limits-missing.conf"
for entry in ${FAKE_DUPLICATES:-}; do
    zone="${entry%%:*}"
    kind="${entry#*:}"
    if [ -f "${generated}" ] && grep -q "zone=${zone}:" "${generated}"; then
        case "${kind}" in
            bound) echo "nginx: [emerg] limit_req_zone \"${zone}\" is already bound to key \"\$binary_remote_addr\" in /etc/nginx/local/zones.conf:1" >&2 ;;
            size) echo "nginx: [emerg] the size 20971520 of shared memory zone \"${zone}\" conflicts with already declared size 10485760 in /etc/nginx/local/zones.conf:2" >&2 ;;
            use) echo "nginx: [emerg] the shared memory zone \"${zone}\" is already declared for a different use in /etc/nginx/local/zones.conf:3" >&2 ;;
        esac
        echo "nginx: configuration file $3 test failed" >&2
        exit 1
    fi
done
if [ -n "${FAKE_OTHER_ERROR:-}" ]; then
    echo "nginx: [emerg] ${FAKE_OTHER_ERROR}" >&2
    echo "nginx: configuration file $3 test failed" >&2
    exit 1
fi
echo "nginx: configuration file $3 test is successful" >&2
exit 0
"""


class NginxTree:
    """A temporary /etc/nginx with the packaged site enabled and a stand-in nginx."""

    def __init__(self, tmp, limits_text, site_text=None):
        self.root = Path(tmp) / "etc-nginx"
        self.confd = self.root / "conf.d"
        self.bin = Path(tmp) / "bin"
        self.log = Path(tmp) / "nginx-calls.log"
        for directory in (self.confd, self.root / "sites-available", self.root / "sites-enabled", self.bin):
            directory.mkdir(parents=True)
        (self.root / "nginx.conf").write_text(
            "events {}\nhttp {\n    include conf.d/*.conf;\n    include sites-enabled/*;\n}\n",
            encoding="utf-8")
        self.limits = self.confd / "carlos-emr-limits.conf"
        if limits_text is not None:
            self.limits.write_text(limits_text, encoding="utf-8")
        (self.confd / "carlos-emr-site-http.conf").write_text(
            SITE_HTTP.read_text(encoding="utf-8"), encoding="utf-8")
        (self.confd / "carlos-emr-oneid-http.conf").write_text(
            ONEID_HTTP.read_text(encoding="utf-8"), encoding="utf-8")
        (self.confd / "carlos-emr-smart-http.conf").write_text(
            SMART_HTTP.read_text(encoding="utf-8"), encoding="utf-8")
        (self.confd / "carlos-emr-mobile-http.conf").write_text(
            MOBILE_HTTP.read_text(encoding="utf-8"), encoding="utf-8")
        (self.confd / "carlos-emr-static-http.conf").write_text(
            STATIC_HTTP.read_text(encoding="utf-8"), encoding="utf-8")
        site = self.root / "sites-available" / "carlos-emr"
        site.write_text(SITE.read_text(encoding="utf-8") if site_text is None else site_text,
                        encoding="utf-8")
        (self.root / "sites-enabled" / "carlos-emr").symlink_to(site)
        nginx = self.bin / "nginx"
        nginx.write_text(FAKE_NGINX, encoding="utf-8")
        nginx.chmod(0o755)
        self.generated = self.confd / GENERATED

    def reconcile(self, duplicates="", other_error="", defaults=LIMITS):
        env = {
            # The stand-in comes first, so the host's nginx is never run.
            "PATH": "{0}:/usr/bin:/bin".format(self.bin),
            "CARLOS_NGINX_DIR": str(self.root),
            "CARLOS_NGINX_LIMITS_DEFAULTS": str(defaults),
            "FAKE_NGINX_LOG": str(self.log),
            "FAKE_DUPLICATES": duplicates,
            "FAKE_OTHER_ERROR": other_error,
        }
        script = postinst_functions(
            "nginx_directives", "nginx_zone_declaration", "reconcile_nginx_missing_zones")
        return subprocess.run(
            ["/bin/sh", "-c", script + "\nset -e\nreconcile_nginx_missing_zones\necho reconciled\n"],
            capture_output=True, text=True, env=env, check=False)

    def generated_declarations(self):
        if not self.generated.exists():
            return None
        return [line for line in self.generated.read_text(encoding="utf-8").splitlines()
                if line and not line.startswith("#")]

    def nginx_calls(self):
        return self.log.read_text(encoding="utf-8").splitlines() if self.log.exists() else []


class TestKeptLimitsFileGetsTheZonesItLacks(unittest.TestCase):

    def assert_completed(self, result):
        self.assertEqual(result.returncode, 0, result.stderr)
        # postinst runs under set -e: the function must return, never abort configure.
        self.assertEqual(result.stdout.strip(), "reconciled", result.stderr)

    def test_a_kept_beta9_copy_gets_exactly_the_four_zones_beta10_added(self):
        with tempfile.TemporaryDirectory() as tmp:
            tree = NginxTree(tmp, kept_beta9_copy())
            result = tree.reconcile()
            self.assert_completed(result)
            self.assertEqual(tree.generated_declarations(),
                             [declaration(zone) for zone in ADDED_IN_BETA10])
            for zone in ADDED_IN_BETA10:
                self.assertIn(zone, result.stderr)
            self.assertIn(str(tree.generated), result.stderr)
            # The operator's tuned copy is never touched.
            self.assertEqual(tree.limits.read_text(encoding="utf-8"), kept_beta9_copy())
            self.assertEqual(len(tree.nginx_calls()), 1)
            self.assertIn("-c {0}".format(tree.root / "nginx.conf"), tree.nginx_calls()[0])

            again = tree.reconcile()
            self.assert_completed(again)
            self.assertEqual(tree.generated_declarations(),
                             [declaration(zone) for zone in ADDED_IN_BETA10])

    def test_the_generated_file_is_world_readable_and_leaves_no_temporary_file(self):
        with tempfile.TemporaryDirectory() as tmp:
            tree = NginxTree(tmp, kept_beta9_copy())
            self.assert_completed(tree.reconcile())
            self.assertEqual(stat.S_IMODE(tree.generated.stat().st_mode), 0o644)
            self.assertEqual(sorted(p.name for p in tree.confd.iterdir()),
                             ["carlos-emr-limits-missing.conf", "carlos-emr-limits.conf",
                              "carlos-emr-mobile-http.conf", "carlos-emr-oneid-http.conf",
                              "carlos-emr-site-http.conf",
                              "carlos-emr-smart-http.conf", "carlos-emr-static-http.conf"])
            header = tree.generated.read_text(encoding="utf-8")
            self.assertIn("edits here are lost", header)
            self.assertIn("delete this file", header)

    def test_the_current_limits_file_needs_nothing_and_a_stale_generated_file_goes(self):
        with tempfile.TemporaryDirectory() as tmp:
            tree = NginxTree(tmp, LIMITS.read_text(encoding="utf-8"))
            tree.generated.write_text(declaration("carlos_wsrest") + "\n", encoding="utf-8")
            result = tree.reconcile()
            self.assert_completed(result)
            self.assertFalse(tree.generated.exists())
            self.assertEqual(result.stderr, "")
            self.assertEqual(tree.nginx_calls(), [], "nothing generated, so nothing to test")

    def test_a_zone_the_operator_declares_in_a_loaded_file_is_not_declared_again(self):
        with tempfile.TemporaryDirectory() as tmp:
            tree = NginxTree(tmp, kept_beta9_copy())
            # Written over several lines, with a comment, as nginx allows.
            (tree.confd / "local-zones.conf").write_text(
                "limit_req_zone $carlos_rate_limit_key\n"
                "    zone=carlos_wsrest:20m   # doubled for the clinic's integrations\n"
                "    rate=80r/s;\n",
                encoding="utf-8")
            # An http-level declaration in another enabled site counts too.
            other_site = tree.root / "sites-enabled" / "intranet"
            other_site.write_text(
                "limit_conn_zone $binary_remote_addr zone=carlos_wssoap_conn:5m;\n"
                "server { listen 8081; }\n",
                encoding="utf-8")
            self.assert_completed(tree.reconcile())
            self.assertEqual(tree.generated_declarations(),
                             [declaration("carlos_wsrevoke"), declaration("carlos_wssoap")])

    def test_a_commented_out_declaration_counts_as_missing(self):
        with tempfile.TemporaryDirectory() as tmp:
            text = re.sub(r"^(limit_req_zone [^\n]*zone=carlos_wsrest:)", r"# \1",
                          LIMITS.read_text(encoding="utf-8"), flags=re.M)
            tree = NginxTree(tmp, text)
            self.assert_completed(tree.reconcile())
            self.assertEqual(tree.generated_declarations(), [declaration("carlos_wsrest")])

    def test_a_zone_named_after_other_limit_req_arguments_is_still_found(self):
        with tempfile.TemporaryDirectory() as tmp:
            site = SITE.read_text(encoding="utf-8").replace(
                "limit_req zone=carlos_wsrevoke burst=20 nodelay;",
                "limit_req burst=20\n            zone=carlos_wsrevoke nodelay;")
            self.assertNotIn("limit_req zone=carlos_wsrevoke", site)
            tree = NginxTree(tmp, without_zones(LIMITS.read_text(encoding="utf-8"), ["carlos_wsrevoke"]),
                             site_text=site)
            self.assert_completed(tree.reconcile())
            self.assertEqual(tree.generated_declarations(), [declaration("carlos_wsrevoke")])

    def test_a_zone_this_release_has_no_default_for_is_left_for_nginx_to_report(self):
        with tempfile.TemporaryDirectory() as tmp:
            site = SITE.read_text(encoding="utf-8").replace(
                "limit_req zone=carlos_wsrevoke burst=20 nodelay;",
                "limit_req zone=carlos_wsrevoke burst=20 nodelay;\n"
                "        limit_req zone=clinic_custom burst=5;\n"
                "        limit_conn clinic_custom_conn 4;")
            tree = NginxTree(tmp, LIMITS.read_text(encoding="utf-8"), site_text=site)
            result = tree.reconcile()
            self.assert_completed(result)
            self.assertIsNone(tree.generated_declarations())
            self.assertEqual(result.stderr, "")

    def test_a_zone_nginx_reports_declared_twice_is_dropped(self):
        # Declared in a file the scan does not read (one the operator includes
        # from elsewhere): nginx names each collision, one per test run.
        with tempfile.TemporaryDirectory() as tmp:
            tree = NginxTree(tmp, kept_beta9_copy())
            result = tree.reconcile(duplicates="carlos_wssoap:bound carlos_wsrest:size")
            self.assert_completed(result)
            self.assertEqual(tree.generated_declarations(),
                             [declaration("carlos_wsrevoke"), declaration("carlos_wssoap_conn")])
            self.assertEqual(len(tree.nginx_calls()), 3)
            self.assertNotIn("carlos_wssoap ", result.stderr)
            self.assertNotIn("carlos_wsrest", result.stderr)

    def test_when_nginx_reports_every_zone_declared_elsewhere_no_file_is_left(self):
        with tempfile.TemporaryDirectory() as tmp:
            tree = NginxTree(tmp, kept_beta9_copy())
            result = tree.reconcile(duplicates="carlos_wsrest:bound carlos_wsrevoke:use "
                                               "carlos_wssoap:size carlos_wssoap_conn:bound")
            self.assert_completed(result)
            self.assertFalse(tree.generated.exists())
            self.assertEqual(result.stderr, "")
            self.assertEqual(len(tree.nginx_calls()), 4)

    def test_an_unrelated_nginx_error_keeps_every_zone(self):
        with tempfile.TemporaryDirectory() as tmp:
            tree = NginxTree(tmp, kept_beta9_copy())
            result = tree.reconcile(other_error='unknown directive "this_is_not_a_directive"')
            self.assert_completed(result)
            self.assertEqual(tree.generated_declarations(),
                             [declaration(zone) for zone in ADDED_IN_BETA10])
            self.assertEqual(len(tree.nginx_calls()), 1)

    def test_a_deleted_limits_file_is_not_replaced_and_the_restore_command_is_named(self):
        with tempfile.TemporaryDirectory() as tmp:
            tree = NginxTree(tmp, None)
            tree.generated.write_text(declaration("carlos_wsrest") + "\n", encoding="utf-8")
            result = tree.reconcile()
            self.assert_completed(result)
            self.assertFalse(tree.generated.exists(),
                             "a generated file would collide with the restored copy")
            self.assertIn("sudo cp {0} {1}".format(LIMITS, tree.limits), result.stderr)
            self.assertIn("upstream", result.stderr)
            self.assertEqual(tree.nginx_calls(), [])

    def test_without_the_packaged_defaults_nothing_is_changed(self):
        with tempfile.TemporaryDirectory() as tmp:
            tree = NginxTree(tmp, kept_beta9_copy())
            tree.generated.write_text(declaration("carlos_wsrest") + "\n", encoding="utf-8")
            result = tree.reconcile(defaults=Path(tmp) / "absent.conf")
            self.assert_completed(result)
            self.assertEqual(tree.generated_declarations(), [declaration("carlos_wsrest")])


class TestPackagingWiresTheGeneratedFile(unittest.TestCase):

    def test_postinst_reconciles_after_enabling_the_site_and_before_testing_nginx(self):
        text = POSTINST.read_text(encoding="utf-8")
        enable = text.index("ln -sfn /etc/nginx/sites-available/carlos-emr /etc/nginx/sites-enabled/carlos-emr")
        call = text.index("\n        reconcile_nginx_missing_zones\n", enable)
        test = text.index("if nginx -t >/dev/null 2>&1; then", enable)
        self.assertLess(enable, call)
        self.assertLess(call, test)

    def test_postinst_reads_the_defaults_the_package_installs(self):
        self.assertIn(PACKAGED_DEFAULTS, POSTINST.read_text(encoding="utf-8"))
        rules = RULES.read_text(encoding="utf-8")
        self.assertRegex(rules, r"(?m)^SHAREDIR\s*:?=\s*usr/share/carlos-emr\s*$")
        self.assertRegex(
            rules,
            r"install -m 0644 debian/assets/nginx/conf\.d/carlos-emr-limits\.conf \\\n"
            r"\s*\$\(STAGE\)/\$\(SHAREDIR\)/skel/carlos-emr-limits\.conf")

    def test_preinst_and_postinst_count_the_generated_file_when_comparing_zones(self):
        default = "${CARLOS_NGINX_LIMITS_MISSING_CONF:-/etc/nginx/conf.d/carlos-emr-limits-missing.conf}"
        self.assertIn(default, PREINST.read_text(encoding="utf-8"))
        self.assertIn(default, POSTINST.read_text(encoding="utf-8"))

    def test_purge_removes_the_generated_file(self):
        text = POSTRM.read_text(encoding="utf-8")
        purge = re.search(r"^\s*purge\)(.*?)^\s*;;", text, re.M | re.S)
        self.assertIsNotNone(purge, "postrm has no purge branch")
        self.assertIn("rm -f /etc/nginx/conf.d/carlos-emr-limits-missing.conf", purge.group(1))

    def test_readme_explains_the_generated_file_and_how_to_restore_a_deleted_copy(self):
        text = " ".join(README.read_text(encoding="utf-8").split())
        self.assertIn("/etc/nginx/conf.d/carlos-emr-limits-missing.conf", text)
        self.assertIn("sudo cp {0} /etc/nginx/conf.d/".format(PACKAGED_DEFAULTS), text)
        self.assertIn("Zones you declare yourself are left out of that file", text)

    def test_readme_says_what_a_kept_site_http_file_loses(self):
        text = " ".join(README.read_text(encoding="utf-8").split())
        self.assertIn("Keeping your own /etc/nginx/conf.d/carlos-emr-limits.conf or carlos-emr-site-http.conf is safe",
                      text)
        self.assertIn("map $uri $carlos_enforcing_csp", SMART_HTTP.read_text(encoding="utf-8"))
        self.assertIn("make that change again in /etc/nginx/conf.d/carlos-emr-smart-http.conf", text)


if __name__ == "__main__":
    unittest.main()
