# SPDX-License-Identifier: AGPL-3.0-or-later
# Copyright (C) 2026 CARLOS Contributors
"""Routing rules of the packaged nginx front door (debian/assets/nginx).

These pin what the site file does with a request, by reading it the way nginx
does (ngx_http_core_find_location): the server-level raw-URI guard first, then
an exact location, else the longest prefix location and the locations nested in
it, then, unless that prefix is `^~` or a nested exact or regex location
already answered, the regex locations in file order, and finally the prefix
chosen above. The request path is normalised as nginx normalises $uri
(percent-decoding, merged slashes, `.` and `..` resolved) before the location
match; the raw form is what the guard sees. Named locations, `if` blocks inside
locations and the other rewrite-phase directives are not modelled, except the
catch-all server's own `set` / `if` / `return` sequence, which
catch_all_answer() runs against nginx's $host and $server_addr values.

  * Plain HTTP answers an unknown Host with 444 from a catch-all that is the
    first server on the HTTP listeners, and never declares default_server
    (Debian's stock default site already does; two on one port stop nginx).
    A Host naming the server's own address, IPv4 or bracketed IPv6, is sent
    to HTTPS on that address with the request's path and query.
  * HTTPS answers an unknown Host with 444 from a catch-all of its own; the
    configured name, any IP address and localhost reach the application.
  * The HTTPS redirect is built from $server_name, never the client's Host.
  * JavaMelody (/carlos/monitoring and below) is refused at the edge.
  * A raw path segment that Tomcat would empty or collapse (`;x`, `.;x`,
    `%2e;x`) is refused before any path-scoped rule is consulted.
  * The session REST API (/carlos/ws/rs) has its own generous request zone,
    and SOAP token revocation within it (/carlos/ws/rs/soapTokens) has a zone
    the rest of that API cannot use up.
  * The CDS export download alone may wait 24 h for its first byte.

Run (from the repository root):
    python3 -m unittest discover -s debian/assets/tests
"""

import re
import unittest
from pathlib import Path
from urllib.parse import unquote

ROOT = Path(__file__).resolve().parents[3]
SITE = ROOT / "debian" / "assets" / "nginx" / "carlos-emr.conf"
LIMITS = ROOT / "debian" / "assets" / "nginx" / "conf.d" / "carlos-emr-limits.conf"
# Declarations no published release shipped live here, not in the conffile
# above, so an operator who kept an edited limits file still gets them.
SITE_HTTP = ROOT / "debian" / "assets" / "nginx" / "conf.d" / "carlos-emr-site-http.conf"
ONEID_HTTP = ROOT / "debian" / "assets" / "nginx" / "conf.d" / "carlos-emr-oneid-http.conf"
SMART_HTTP = ROOT / "debian" / "assets" / "nginx" / "conf.d" / "carlos-emr-smart-http.conf"
APPLICATION_HTTP = ROOT / "debian" / "assets" / "nginx" / "conf.d" / "carlos-emr-application-http.conf"
MOBILE_HTTP = ROOT / "debian" / "assets" / "nginx" / "conf.d" / "carlos-emr-mobile-http.conf"
STATIC_HTTP = ROOT / "debian" / "assets" / "nginx" / "conf.d" / "carlos-emr-static-http.conf"
CAMERA_HTTP = ROOT / "debian" / "assets" / "nginx" / "conf.d" / "carlos-emr-camera-http.conf"
PROXY_PARAMS = ROOT / "debian" / "assets" / "nginx" / "proxy-params.conf"
HTTP_FILES = (LIMITS, APPLICATION_HTTP, SITE_HTTP, ONEID_HTTP, SMART_HTTP, MOBILE_HTTP, STATIC_HTTP, CAMERA_HTTP)


def http_text():
    """The http-level declarations the package installs, all files together."""
    return "\n".join(f.read_text(encoding="utf-8") for f in HTTP_FILES)

LISTEN_HTTP = "/etc/carlos-emr/nginx/listen-http.conf"
LISTEN_HTTPS = "/etc/carlos-emr/nginx/listen-https.conf"
SERVER_NAME = "/etc/carlos-emr/nginx/server-name.conf"


def tokenize(text):
    """nginx configuration tokens: words, quoted strings (as ('q', text)) and
    the three punctuation tokens. A `#` starts a comment only at a token
    boundary, as in nginx, so a quoted regex may contain one."""
    tokens, i, n = [], 0, len(text)
    while i < n:
        c = text[i]
        if c.isspace():
            i += 1
        elif c == "#":
            while i < n and text[i] != "\n":
                i += 1
        elif c in "{};":
            tokens.append(c)
            i += 1
        elif c in "\"'":
            j, buf = i + 1, []
            while text[j] != c:
                if text[j] == "\\" and text[j + 1] == c:
                    buf.append(c)
                    j += 2
                    continue
                buf.append(text[j])
                j += 1
            tokens.append(("q", "".join(buf)))
            i = j + 1
        else:
            j = i
            while j < n and not text[j].isspace() and text[j] not in "{};\"'":
                j += 1
            tokens.append(text[i:j])
            i = j
    return tokens


def parse(tokens, pos=0):
    """[(directive, [args], children-or-None)] for one block."""
    items, current = [], []
    while pos < len(tokens):
        tok = tokens[pos]
        if tok == ";":
            items.append((current[0], current[1:], None))
            current, pos = [], pos + 1
        elif tok == "{":
            children, pos = parse(tokens, pos + 1)
            items.append((current[0], current[1:], children))
            current = []
        elif tok == "}":
            return items, pos + 1
        else:
            current.append(tok[1] if isinstance(tok, tuple) else tok)
            pos += 1
    return items, pos


def site():
    return parse(tokenize(SITE.read_text(encoding="utf-8")))[0]


def servers():
    return [children for name, _, children in site() if name == "server"]


def directives(block, name):
    return [args for d, args, _ in block if d == name]


def includes(block):
    return [args[0] for args in directives(block, "include")]


def https_servers():
    return [s for s in servers() if LISTEN_HTTPS in includes(s)]


def https_server():
    matches = [s for s in https_servers() if SERVER_NAME in includes(s)]
    assert len(matches) == 1, "exactly one named HTTPS server block"
    return matches[0]


def https_server_for(raw_host, configured="emr.clinic.example"):
    """The HTTPS server nginx hands a request to (ngx_http_find_virtual_server):
    the one with the exact name, else the first with a matching regex name, else
    the first server on the listeners. configured is what server-name.conf holds."""
    host = nginx_host(raw_host, "")
    named = [(n, s) for s in https_servers()
             for n in ([configured] if SERVER_NAME in includes(s) else [])
             + [a for args in directives(s, "server_name") for a in args]]
    for name, server in named:
        if name == host:
            return server
    for name, server in named:
        if name.startswith("~") and re.search(name[1:], host):
            return server
    return https_servers()[0]


def redirect_server():
    matches = [s for s in servers()
               if LISTEN_HTTP in includes(s) and SERVER_NAME in includes(s)]
    assert len(matches) == 1, "exactly one named plain-HTTP server block"
    return matches[0]


def normalise(raw_path):
    """$uri as nginx derives it from a request path: percent-decoded, repeated
    slashes merged, `.` and `..` segments resolved."""
    path = re.sub(r"/{2,}", "/", unquote(raw_path.split("?", 1)[0]))
    segments = path.split("/")[1:]
    out = []
    for i, segment in enumerate(segments):
        last = i == len(segments) - 1
        if segment in (".", ".."):
            if segment == ".." and out:
                out.pop()
            if last:
                out.append("")  # a trailing dot segment leaves a directory
            continue
        out.append(segment)
    return "/" + "/".join(out)


def find_location(block, uri):
    """The location nginx selects for uri among those directly inside block,
    descending into the nested locations of the one chosen, as
    ngx_http_core_find_location does. Returns ((modifier, pattern, body),
    final), or (None, False) when nothing matches; final is True when an
    exact or regex location ended the search, so outer regexes are skipped."""
    locations = [(args, body) for name, args, body in block if name == "location"]
    for args, body in locations:
        if args[0] == "=" and args[1] == uri:
            return ("=", args[1], body), True
    chosen = None
    for args, body in locations:
        if (len(args) == 1 or args[0] == "^~") and uri.startswith(args[-1]):
            if chosen is None or len(args[-1]) > len(chosen[1]):
                chosen = ("" if len(args) == 1 else args[0], args[-1], body)
    if chosen is not None:
        nested, final = find_location(chosen[2], uri)
        if final:
            return nested, True
        noregex = chosen[0] == "^~"
        chosen = nested or chosen
        if noregex:
            return chosen, False
    for args, body in locations:
        if args[0] in ("~", "~*"):
            flags = re.IGNORECASE if args[0] == "~*" else 0
            if re.search(args[1], uri, flags):
                nested, _ = find_location(body, uri)
                return nested or (args[0], args[1], body), True
    return chosen, False


def route(raw_path):
    """(modifier, pattern, body) of the block that answers raw_path in the
    HTTPS server: ('if', guard pattern, body) when the server-level raw-URI
    guard matches, else the location find_location selects."""
    server = https_server()
    for name, args, body in server:
        if name == "if" and args[:2] == ["($request_uri", "~"]:
            pattern = args[2]
            if pattern.endswith(")"):
                pattern = pattern[:-1]
            if re.search(pattern, raw_path):
                return ("if", pattern, body)
    selected, _ = find_location(server, normalise(raw_path))
    assert selected is not None, f"{raw_path} matches no location"
    return selected


def refused(code):
    return ("refused", code)


def proxied(zone=None):
    return ("proxied", zone)


def answer(raw_path):
    """What the front door does with a request for raw_path: refused(code)
    or proxied(limit_req zone or None)."""
    body = route(raw_path)[2]
    returns = directives(body, "return")
    if returns:
        return refused(returns[0][0])
    assert directives(body, "proxy_pass"), f"{raw_path} selects a location that neither returns nor proxies"
    zones = [a[0].split("=", 1)[1] for a in directives(body, "limit_req")]
    return proxied(zones[0] if zones else None)


def nginx_host(raw_host, server_name):
    """$host as nginx derives it from a Host header (ngx_http_validate_host):
    lower-cased, an IPv6 literal kept in its brackets, a port and one trailing
    dot dropped; the server's own name when the request has no Host."""
    if raw_host is None:
        return server_name
    host = raw_host.lower()
    if host.startswith("["):
        return host[:host.index("]") + 1]
    host = host.split(":", 1)[0]
    return host[:-1] if host.endswith(".") else host


def expand(value, variables):
    """A directive argument with its $name / ${name} variables substituted."""
    return re.sub(r"\$\{?(\w+)\}?", lambda m: variables[m.group(1)], value)


def condition_holds(args, variables):
    """An `if` condition as nginx's rewrite module evaluates it: a bare
    variable, = / != comparison, or a ~ / ~* / !~ / !~* regex match."""
    args = list(args)
    args[0] = args[0][1:]
    if args[-1] == ")":
        args.pop()
    else:
        args[-1] = args[-1][:-1]
    left = expand(args[0], variables)
    if len(args) == 1:
        return left not in ("", "0")
    operator, right = args[1], args[2]
    if operator in ("=", "!="):
        return (left == expand(right, variables)) == (operator == "=")
    flags = re.IGNORECASE if operator.endswith("*") else 0
    return bool(re.search(right, left, flags)) != operator.startswith("!")


def run_rewrite(block, variables):
    """(code, url) of the first `return` the block reaches, running its
    set / if / return directives in order; None if it falls through."""
    for name, args, body in block:
        if name == "set":
            variables[args[0][1:]] = expand(args[1], variables)
        elif name == "if":
            if condition_holds(args, variables):
                answered = run_rewrite(body, variables)
                if answered:
                    return answered
        elif name == "return":
            return (args[0], expand(args[1], variables) if len(args) > 1 else None)
        else:
            assert name in ("access_log", "add_header", "include", "listen", "server_name", "server_tokens"), (
                f"catch_all_answer() does not model the {name} directive")
    return None


def catch_all_answer(server_addr, host, request_uri):
    """What the plain-HTTP catch-all answers: ('308', url) or ('444', None).
    server_addr is the local address the connection arrived on as nginx's
    $server_addr gives it, without brackets even for IPv6 (ngx_sock_ntop
    with no port); host is the raw Host header, or None for none."""
    catch_all = servers()[0]
    name = directives(catch_all, "server_name")[0][0]
    variables = {"server_addr": server_addr, "request_uri": request_uri,
                 "host": nginx_host(host, name), "server_name": name}
    return run_rewrite(catch_all, variables)


def limit_req_zones():
    text = http_text()
    return {m.group(1): int(m.group(2))
            for m in re.finditer(r"^limit_req_zone\s+\S+\s+zone=(\w+):\S+\s+rate=(\d+)r/s;", text, re.M)}


class TestPlainHttpRedirect(unittest.TestCase):

    def test_redirect_is_built_from_the_configured_server_name(self):
        catch_all_location = [body for name, args, body in redirect_server()
                              if name == "location" and args == ["/"]][0]
        self.assertEqual(directives(catch_all_location, "return"),
                         [["308", "https://$server_name$request_uri"]])

    def test_no_redirect_in_the_site_echoes_the_client_host(self):
        text = SITE.read_text(encoding="utf-8")
        for line in text.splitlines():
            if re.match(r"\s*return\s+30\d", line):
                with self.subTest(line=line.strip()):
                    self.assertNotRegex(line, r"\$(host|http_host)\b")


def blocks(items):
    """Every block below `items`, however deep, with its own directives."""
    for _, _, children in items:
        if children is not None:
            yield children
            yield from blocks(children)


class TestQueryFreeAccessLog(unittest.TestCase):
    """Search values and sign-in codes travel in the query string. nginx.conf
    logs the whole request line for a server that names no access log itself."""

    def test_every_server_names_the_query_free_access_log(self):
        self.assertEqual(len(servers()), 4)
        for server in servers():
            with self.subTest(includes=includes(server)):
                self.assertEqual(directives(server, "access_log"),
                                 [["/var/log/nginx/carlos-emr-access.log", "carlos_query_free"]])

    def test_no_location_goes_back_to_another_access_log(self):
        for server in servers():
            for block in blocks(server):
                for args in directives(block, "access_log"):
                    self.assertIn(args[-1], ("carlos_query_free", "off"))

    def test_the_format_holds_neither_query_string_nor_referrer(self):
        formats = [args for name, args, _ in parse(tokenize(http_text()))[0]
                   if name == "log_format" and args[0] == "carlos_query_free"]
        self.assertEqual(len(formats), 1)
        self.assertNotRegex("".join(formats[0][1:]),
                            r"\$(request|request_uri|args|query_string|http_referer|arg_\w+)\b")


class TestRefusalsLeaveNoAddressInTheErrorLog(unittest.TestCase):
    """nginx writes the whole request line of a request its rate or connection
    limit refuses to the error log, at the level these directives name. The log
    takes `error` and above by default, so `warn` keeps the line out of it."""

    LEVELS = {"limit_req_log_level": [["warn"]], "limit_conn_log_level": [["warn"]]}

    def assert_levels(self, path, expected):
        body = route(path)[2]
        with self.subTest(path=path):
            self.assertTrue(directives(body, "limit_req"))
            self.assertEqual({name: directives(body, name) for name in expected}, expected)

    def test_connected_app_and_one_id_refusals_stay_out(self):
        for path in ("/carlos/fhir/r4/Patient", "/carlos/fhir/r4/metadata", "/carlos/fhir/r4/$process-message",
                     "/carlos/fhir/r4/.well-known/smart-configuration", "/carlos/fhir/r4/smart/jwks",
                     "/carlos/fhir/r4/smart/authorize", "/carlos/fhir/r4/smart/token", "/carlos/fhir/r4",
                     "/carlos/oneId/callback", "/carlos/oneId/backchannelLogout", "/carlos/oneId/login"):
            self.assert_levels(path, self.LEVELS)

    def test_soap_refusals_keep_the_entry_the_operator_guide_names(self):
        guide = (ROOT / "docs" / "soap-token-lifecycle.md").read_text(encoding="utf-8")
        self.assertIn("`limiting requests`", guide)
        for path in ("/carlos/ws/ScheduleService", "/carlos/ws/LoginService"):
            self.assert_levels(path, dict.fromkeys(self.LEVELS, []))

    def test_the_readme_names_the_error_log_as_sensitive(self):
        readme = " ".join((ROOT / "debian" / "carlos-emr.README.Debian").read_text(encoding="utf-8").split())
        self.assertIn("nginx's own error log (/var/log/nginx/error.log) can hold whole addresses, "
                      "query string included", readme)


class TestOneIdBodyLimit(unittest.TestCase):

    def test_one_id_routes_take_a_token_not_an_upload(self):
        # Anyone can reach these routes without signing in. The largest body the
        # application takes there is a logout notice, up to 32 KiB
        # (OneIdProtocolBoundaryFilter.MAX_LOGOUT_BYTES).
        for path in ("/carlos/oneId/backchannelLogout", "/carlos/oneId/callback", "/carlos/oneId/login",
                     "/carlos/oneId/directChallenge", "/carlos;x=1/oneId;y/connect"):
            with self.subTest(path=path):
                self.assertEqual(directives(route(path)[2], "client_max_body_size"), [["32k"]])

    def test_the_settings_page_with_its_keystores_keeps_the_ordinary_limit(self):
        self.assertEqual(directives(route("/carlos/admin/oneId/settings")[2], "client_max_body_size"), [])


class TestUnknownHostCatchAll(unittest.TestCase):

    def test_first_server_is_a_444_catch_all_on_the_http_listeners(self):
        first = servers()[0]
        self.assertIn(LISTEN_HTTP, includes(first))
        self.assertNotIn(SERVER_NAME, includes(first))
        self.assertEqual(directives(first, "return"), [["444"]])

    def test_catch_all_is_listed_before_the_redirect_server(self):
        # Without default_server, the default for an address:port is the
        # first server nginx loads that listens on it.
        ordered = servers()
        self.assertGreater(ordered.index(redirect_server()), 0)

    def test_site_never_declares_a_default_server(self):
        # Debian's stock /etc/nginx/sites-enabled/default already holds
        # `listen 80 default_server`; the postinst keeps a customised one. A
        # second default_server on the same address:port fails `nginx -t`.
        tokens = [t for t in tokenize(SITE.read_text(encoding="utf-8")) if isinstance(t, str)]
        self.assertNotIn("default_server", tokens)
        self.assertFalse([t for t in tokens if t.startswith("default_server")])

    # README.Debian section 5 supports reaching a LAN install by IP address.
    # The redirect target is the address the connection arrived on, never a
    # value the client chose, and only when the Host header names that same
    # address; every other unknown Host still gets 444.

    def test_a_client_that_typed_the_servers_own_ipv4_address_is_sent_to_https_on_it(self):
        self.assertEqual(
            catch_all_answer("192.0.2.10", "192.0.2.10", "/carlos/login?next=%2Fcarlos%2Fx&a=1"),
            ("308", "https://192.0.2.10/carlos/login?next=%2Fcarlos%2Fx&a=1"))
        self.assertEqual(catch_all_answer("192.0.2.10", "192.0.2.10:80", "/"),
                         ("308", "https://192.0.2.10/"))

    def test_a_client_that_typed_the_servers_own_ipv6_address_is_sent_to_https_on_it(self):
        # nginx keeps the URL brackets in $host but gives $server_addr bare;
        # the redirect writes the address in brackets, as a URL must.
        self.assertEqual(
            catch_all_answer("2001:db8::5", "[2001:db8::5]", "/carlos/login?next=%2Fcarlos%2Fx&a=1"),
            ("308", "https://[2001:db8::5]/carlos/login?next=%2Fcarlos%2Fx&a=1"))
        self.assertEqual(catch_all_answer("2001:db8::5", "[2001:DB8::5]:80", "/"),
                         ("308", "https://[2001:db8::5]/"))
        self.assertEqual(catch_all_answer("fe80::1", "[fe80::1]", "/carlos/?q=a%20b"),
                         ("308", "https://[fe80::1]/carlos/?q=a%20b"))

    def test_a_host_naming_any_other_address_or_name_gets_no_answer(self):
        cases = [
            ("192.0.2.10", "192.0.2.11"),
            ("192.0.2.10", "[192.0.2.10]"),
            ("192.0.2.10", "evil.example"),
            ("192.0.2.10", None),
            ("2001:db8::5", "[2001:db8::6]"),
            ("2001:db8::5", "2001:db8::5"),
            ("2001:db8::5", "[2001:db8:0::5]"),
            ("2001:db8::5", "evil.example"),
            ("2001:db8::5", "[evil.example]"),
            ("2001:db8::5", None),
        ]
        for server_addr, host in cases:
            with self.subTest(server_addr=server_addr, host=host):
                self.assertEqual(catch_all_answer(server_addr, host, "/x?y=1"), ("444", None))

    def test_catch_all_name_cannot_match_or_collide_with_a_real_host(self):
        names = [n for args in directives(servers()[0], "server_name") for n in args]
        self.assertEqual(len(names), 1)
        self.assertTrue(names[0].endswith(".invalid"), names)


class TestUnknownHttpsHostCatchAll(unittest.TestCase):

    def test_an_invented_host_never_reaches_the_application(self):
        for host in ("evil.example", "emr.clinic.example.evil.example", "xemr.clinic.example",
                     "localhost.evil.example", "192.0.2.10.evil.example", "1.2.3", "[evil.example]",
                     "", None):
            with self.subTest(host=host):
                server = https_server_for(host)
                self.assertEqual(directives(server, "return"), [["444"]])
                self.assertFalse([d for d, _, _ in server if d in ("location", "proxy_pass")])

    def test_the_configured_name_and_every_documented_address_reach_the_application(self):
        # README.Debian section 5: a clinic may use the server's IP address,
        # also through a router that forwards port 443 to it.
        for host in ("emr.clinic.example", "EMR.clinic.example:443", "emr.clinic.example.",
                     "192.168.1.10", "192.0.2.10:443", "127.0.0.1", "[2001:db8::5]", "[2001:DB8::5]:443",
                     "[::1]", "[::ffff:192.0.2.10]", "localhost"):
            with self.subTest(host=host):
                self.assertIn(SERVER_NAME, includes(https_server_for(host)))

    def test_https_catch_all_name_cannot_match_or_collide_with_another_server(self):
        names = [n for args in directives(https_servers()[0], "server_name") for n in args]
        self.assertEqual(len(names), 1)
        self.assertTrue(names[0].endswith(".invalid"), names)
        self.assertNotIn(names, directives(servers()[0], "server_name"))

    def test_https_catch_all_repeats_what_nginx_takes_from_the_default_server(self):
        # Without a TLS server name (every client given an IP address) nginx
        # uses the default server's certificate, TLS settings and header buffers.
        catch_all, main = https_servers()[0], https_server()
        self.assertNotIn(SERVER_NAME, includes(catch_all))
        settings = sorted({d for d, _, _ in main if d.startswith("ssl_")} | {"large_client_header_buffers"})
        self.assertIn("ssl_protocols", settings)
        for name in settings:
            with self.subTest(directive=name):
                self.assertEqual(directives(catch_all, name), directives(main, name))
        # A query can carry a sign-in code, whatever the Host.
        self.assertEqual(directives(catch_all, "access_log"), directives(main, "access_log"))

    def test_an_operator_can_add_a_name_without_editing_the_site(self):
        # A pattern that matches nothing is not an error, so the file is optional.
        self.assertIn("/etc/carlos-emr/nginx/https-names[.]conf", includes(https_server()))


class TestMonitoringIsRefused(unittest.TestCase):

    def test_javamelody_and_everything_below_it_is_refused(self):
        for path in ("/carlos/monitoring", "/carlos/monitoring?part=heap",
                     "/carlos/monitoring/", "/carlos/monitoring/x",
                     "/carlos;jsessionid=x/monitoring", "/carlos/monitoring;x",
                     "/CARLOS/Monitoring", "/carlos/%6Donitoring", "/carlos//monitoring",
                     "/carlos/x/../monitoring", "/carlos/%2e%2e/carlos/monitoring",
                     "/carlos/;x/monitoring", "/carlos/x/;y/../monitoring",
                     "/carlos/x/.;y/../monitoring"):
            with self.subTest(path=path):
                self.assertEqual(answer(path)[0], "refused")

    def test_other_routes_named_monitoring_still_reach_the_application(self):
        self.assertEqual(answer("/carlos/PageMonitoringService")[0], "proxied")

    def test_opt_in_hook_is_a_glob_after_the_refusal(self):
        # A glob that matches nothing is not an error, so the hook costs
        # nothing until an operator creates the file; listed after the refusal
        # so only an exact-match location in it can take precedence.
        server = https_server()
        hook = "/etc/carlos-emr/nginx/monitoring-access[.]conf"
        self.assertIn(hook, includes(server))
        positions = [i for i, (name, args, _) in enumerate(server)
                     if (name == "location" and "monitoring" in args[-1])
                     or (name == "include" and args == [hook])]
        self.assertEqual(len(positions), 2)
        self.assertEqual(server[positions[0]][0], "location")


class TestRawPathGuard(unittest.TestCase):

    def test_segments_tomcat_would_empty_or_collapse_are_refused(self):
        for path in ("/carlos/;x/login", "/carlos/x/;y/../login", "/carlos/x/.;y/../login",
                     "/carlos/x/%2e;y/../login", "/carlos/x/%2E%2E;y/login",
                     "/carlos/;x/mfa/loginMfa", "/carlos/;x/ws/LoginService",
                     "/;x/drugref2/DrugrefService", "/carlos/.;x/login",
                     "/carlos/..;x/drugref2/DrugrefService", "/carlos/;jsessionid=x"):
            with self.subTest(path=path):
                self.assertEqual(answer(path), refused("400"))

    def test_ordinary_matrix_parameters_and_query_strings_pass(self):
        for path, expected in (("/carlos/login;jsessionid=x", proxied("carlos_login")),
                               ("/carlos/file.;x", proxied()),
                               ("/carlos/provider/providercontrol?x=/;y", proxied()),
                               ("/carlos/ws/rs;x/a", proxied("carlos_wsrest"))):
            with self.subTest(path=path):
                self.assertEqual(answer(path), expected)

    def test_guard_runs_at_server_level_before_any_location(self):
        guards = [args for name, args, _ in https_server()
                  if name == "if" and args[:1] == ["($request_uri"]]
        self.assertEqual(len(guards), 1)


class TestSessionRestThrottle(unittest.TestCase):

    def test_zone_is_declared_and_generous(self):
        zones = limit_req_zones()
        self.assertIn("carlos_wsrest", zones)
        self.assertGreaterEqual(zones["carlos_wsrest"], 30)
        # its own budget: higher than every credential/API zone
        for other, rate in zones.items():
            if other != "carlos_wsrest":
                self.assertGreater(zones["carlos_wsrest"], rate, other)

    def test_every_session_rest_variant_uses_the_rest_zone(self):
        for path in ("/carlos/ws/rs", "/carlos/ws/rs/status/checkIfAuthed",
                     "/carlos/ws/rs/schedule/day/today", "/carlos/ws/rs;x/a",
                     "/carlos;jsessionid=x/ws/rs/a", "/carlos/ws;x/rs/a", "/carlos/WS/RS/a"):
            with self.subTest(path=path):
                self.assertEqual(answer(path), proxied("carlos_wsrest"))

    def test_rest_location_shares_the_application_connection_ceiling(self):
        _, _, body = route("/carlos/ws/rs/x")
        limits = directives(body, "limit_req")
        self.assertEqual(len(limits), 1)
        burst = int(re.search(r"burst=(\d+)", " ".join(limits[0])).group(1))
        self.assertGreaterEqual(burst, 100)
        self.assertIn("nodelay", limits[0])
        self.assertEqual(directives(body, "limit_req_status"), [["429"]])
        for path in ("/carlos/ws/rs/x", "/carlos/"):
            _, _, location = route(path)
            self.assertEqual(directives(location, "limit_conn"), [["carlos_application_conn", "96"]])
            self.assertEqual(directives(location, "limit_conn_status"), [["429"]])
            self.assertEqual(directives(location, "limit_conn_log_level"), [["warn"]])
        # add_header does not inherit into a block that declares its own
        self.assertIn("/etc/nginx/snippets/carlos-emr-headers.conf", includes(body))
        self.assertIn("/etc/carlos-emr/nginx/proxy-params.conf", includes(body))

    def test_names_that_only_start_with_rs_are_not_the_rest_api(self):
        self.assertNotEqual(answer("/carlos/ws/rsx"), proxied("carlos_wsrest"))
        self.assertNotEqual(answer("/carlos/ws/services/x"), proxied("carlos_wsrest"))


class TestSoapTokenRevocationThrottle(unittest.TestCase):
    """SOAP token revocation (/carlos/ws/rs/soapTokens) lives under the session
    REST API but has a request budget of its own. Otherwise a busy integration,
    or a flood, from the same address (a whole clinic behind one NAT) could use
    up the shared carlos_wsrest budget, and nginx would answer an
    administrator's revocation with 429 before the application saw it."""

    ZONE = "carlos_wsrevoke"

    def test_zone_is_declared_apart_from_the_session_rest_zone(self):
        zones = limit_req_zones()
        self.assertIn(self.ZONE, zones)
        self.assertIn("carlos_wsrest", zones)
        self.assertGreaterEqual(zones[self.ZONE], 1)

    def test_every_revocation_variant_uses_the_revocation_zone(self):
        for path in ("/carlos/ws/rs/soapTokens", "/carlos/ws/rs/soapTokens?securityId=7",
                     "/carlos/ws/rs/soapTokens;x", "/carlos/ws/rs/soapTokens/",
                     "/carlos/ws/rs;x/soapTokens", "/carlos/ws;x/rs/soapTokens",
                     "/carlos;jsessionid=x/ws/rs/soapTokens", "/carlos//ws/rs//soapTokens",
                     "/carlos/ws/rs/%73oapTokens", "/carlos/ws/rs/x/../soapTokens",
                     "/carlos/WS/RS/SOAPTOKENS"):
            with self.subTest(path=path):
                self.assertEqual(answer(path), proxied(self.ZONE))

    def test_other_session_rest_routes_keep_the_shared_rest_zone(self):
        for path in ("/carlos/ws/rs/soapTokensx", "/carlos/ws/rs/x/soapTokens",
                     "/carlos/ws/rs/status/checkIfAuthed", "/carlos/ws/rs"):
            with self.subTest(path=path):
                self.assertEqual(answer(path), proxied("carlos_wsrest"))

    def test_revocation_location_is_a_complete_proxy_without_a_connection_ceiling(self):
        _, _, body = route("/carlos/ws/rs/soapTokens")
        limits = directives(body, "limit_req")
        self.assertEqual(len(limits), 1)
        self.assertIn("nodelay", limits[0])
        self.assertEqual(directives(body, "limit_req_status"), [["429"]])
        self.assertEqual(directives(body, "limit_conn"), [])
        # add_header does not inherit into a block that declares its own
        self.assertIn("/etc/nginx/snippets/carlos-emr-headers.conf", includes(body))
        self.assertIn("/etc/carlos-emr/nginx/proxy-params.conf", includes(body))
        self.assertEqual(directives(body, "proxy_pass"), [["http://carlos_backend"]])


class TestCdsExportDownloadWait(unittest.TestCase):
    """A CDS export download is silent until every patient in it is re-checked,
    which can outlast proxy-params.conf's 300 s, so that one route waits 24 h."""

    DOWNLOAD = "/carlos/form/cdsExportDownload"

    def test_download_selects_its_nested_exact_location_and_waits_a_day(self):
        modifier, pattern, body = route(self.DOWNLOAD)
        self.assertEqual((modifier, pattern), ("=", self.DOWNLOAD))
        self.assertEqual(directives(body, "proxy_read_timeout"), [["24h"]])
        self.assertEqual(answer(self.DOWNLOAD), proxied())

    def test_download_location_is_nested_in_the_carlos_proxy_location(self):
        # Nested, it inherits every proxy setting of `location /carlos/`; at
        # server level it would inherit none of them.
        carlos_proxy = [body for name, args, body in https_server()
                        if name == "location" and args == ["/carlos/"]][0]
        self.assertIn(["=", self.DOWNLOAD], [args for name, args, _ in carlos_proxy if name == "location"])
        self.assertNotIn(["=", self.DOWNLOAD],
                         [args for name, args, _ in https_server() if name == "location"])

    def test_other_routes_keep_the_ordinary_timeout(self):
        for path in ("/carlos/form/cdsExportDownloadX", "/carlos/form/cdsExport",
                     "/carlos/form/cdsExportDownload/x", "/carlos/provider/providercontrol"):
            with self.subTest(path=path):
                modifier, pattern, body = route(path)
                self.assertEqual((modifier, pattern), ("", "/carlos/"))
                self.assertEqual(directives(body, "proxy_read_timeout"), [])


class TestCrawlerPolicy(unittest.TestCase):

    def test_https_sends_one_robots_header_even_on_local_errors(self):
        headers = SITE.parent / "snippets" / "carlos-emr-headers.conf"
        snippet = parse(tokenize(headers.read_text(encoding="utf-8")))[0]
        robots = [args for args in directives(snippet, "add_header")
                  if args[0].lower() == "x-robots-tag"]
        self.assertEqual(robots, [["X-Robots-Tag", "noindex, nofollow", "always"]])
        server = https_server()
        for block in [server, *blocks(server)]:
            # A local add_header stops nginx inheriting the server's headers.
            local = directives(block, "add_header")
            copies = includes(block).count("/etc/nginx/snippets/carlos-emr-headers.conf")
            if block is server or local or copies:
                self.assertEqual(copies, 1)
                self.assertFalse(any(args[0].lower() == "x-robots-tag" for args in local))
        # A nested location such as CDS download inherits proxy_hide_header from its parent.
        for name, _, block in server:
            if name == "location" and directives(block, "proxy_pass"):
                self.assertIn("/etc/carlos-emr/nginx/proxy-params.conf", includes(block))
                hidden = directives(block, "proxy_hide_header")
                if "/etc/nginx/snippets/carlos-emr-headers.conf" in includes(block):
                    hidden += directives(snippet, "proxy_hide_header")
                self.assertIn(["X-Robots-Tag"], hidden)

    def test_plain_http_redirects_also_discourage_indexing(self):
        for server in servers():
            if LISTEN_HTTP in includes(server):
                block = find_location(server, "/")[0][2] if SERVER_NAME in includes(server) else server
                self.assertIn(["X-Robots-Tag", "noindex, nofollow", "always"],
                              directives(block, "add_header"))

    def test_crawling_policy_is_optional_and_scoped_to_the_host_root(self):
        hook = "/etc/carlos-emr/nginx/robots[.]conf"
        server = https_server()
        self.assertEqual(includes(server).count(hook), 1)
        self.assertEqual(answer("/robots.txt"), refused("404"))
        # Exercise the exact opt-in example operators copy from the package guide.
        guide = (ROOT / "debian" / "carlos-emr.README.Debian").read_text(encoding="utf-8")
        example = re.search(r"location = /robots\.txt \{[^}]*\}", guide)
        self.assertIsNotNone(example)
        configured = server + parse(tokenize(example.group()))[0]
        location, _ = find_location(configured, "/robots.txt")
        self.assertEqual(location[:2], ("=", "/robots.txt"))
        self.assertEqual(directives(location[2], "default_type"), [["text/plain"]])
        self.assertEqual(directives(location[2], "return"), [["200", r"User-agent: *\nDisallow: /\n"]])
        for path in ("/robots.txt/other", "/other", "/carlos/login"):
            self.assertEqual(find_location(configured, path), find_location(server, path))


class TestCarlosScopedProxy(unittest.TestCase):
    """Issue #6679: front-door proxying is scoped strictly to /carlos; every
    unknown top-level path outside /, /favicon.ico, and /carlos answers 404 so
    no non-/carlos Tomcat context can ever be exposed."""

    def test_catch_all_location_returns_404_without_proxying(self):
        catch_alls = [body for name, args, body in https_server()
                      if name == "location" and args == ["/"]]
        self.assertEqual(len(catch_alls), 1)
        self.assertEqual(directives(catch_alls[0], "return"), [["404"]])
        self.assertEqual(directives(catch_alls[0], "proxy_pass"), [])

    def test_root_and_favicon_redirect_to_carlos(self):
        self.assertEqual(directives(route("/")[2], "return"), [["302", "/carlos/"]])
        self.assertEqual(directives(route("/favicon.ico")[2], "return"),
                         [["302", "/carlos/images/favicon.ico"]])

    def test_bare_and_subpath_carlos_routes_are_proxied(self):
        for path in ("/carlos", "/carlos/", "/carlos/index.jsp",
                     "/carlos/provider/providercontrol", "/carlos/images/favicon.ico"):
            with self.subTest(path=path):
                self.assertEqual(answer(path), proxied())

    def test_unknown_top_level_and_sibling_prefix_paths_return_404(self):
        for path in (
            "/other",
            "/evil/shell.jsp",
            "/ROOT/shell.jsp",
            "/shell.jsp",
            "/manager/html",
            "/carlos2",
            "/carlos2/shell.jsp",
            "/carlos-evil/index.jsp",
            "/carlosfoo",
            "/CARLOS/index.jsp",
            "/CARLOS/login",
            "/CARLOS/login.jsp",
            "/CARLOS;x/login",
            "/CARLOS/ws/rs/shell.jsp",
            "/CARLOS/WS/RS/a",
            "/CARLOS/WS/RS/SOAPTOKENS",
            "/CARLOS/ws/services/shell.jsp",
            "/Carlos/ws/LoginService/shell.jsp",
            "/carlos/../evil/shell.jsp",
            "/carlos/a/../../other",
            "/carlos/%2e%2e/evil",
            "/carlos;x/other",
            "/drugref2/DrugrefService",
        ):
            with self.subTest(path=path):
                self.assertEqual(answer(path), refused("404"))

    def test_matrix_and_dot_escape_attempts_out_of_carlos_are_refused(self):
        for path in ("/carlos/..;x/evil/shell.jsp", "/;x/evil/shell.jsp",
                     "/%2e;x/evil", "/carlos/.;x/../evil"):
            with self.subTest(path=path):
                self.assertEqual(answer(path), refused("400"))


class TestRouterModel(unittest.TestCase):
    """The helpers above must agree with nginx on paths whose answer is not in
    question, or every assertion built on them is meaningless."""

    def test_normalise_matches_nginx_uri_rules(self):
        for raw, uri in (("/carlos//x/../login", "/carlos/login"), ("/carlos/%6cogin", "/carlos/login"),
                         ("/carlos/./x/", "/carlos/x/"), ("/carlos/x?y=/../z", "/carlos/x"),
                         ("/carlos/x/..", "/carlos/"), ("/", "/")):
            with self.subTest(raw=raw):
                self.assertEqual(normalise(raw), uri)

    def test_find_location_follows_nginx_selection_order(self):
        # nginx's documented order: an exact match wins outright; otherwise the
        # longest prefix is remembered and its nested locations searched (a
        # nested exact or regex match wins); then, unless that prefix is `^~`,
        # the regexes of the enclosing block in file order; then the prefix.
        block = parse(tokenize("""
            location / {
                location = /a { return 201; }
                location ~ ^/b { return 202; }
                location /n/ { return 207; }
            }
            location ~ ^/a { return 203; }
            location ^~ /c { return 204; }
            location ~ ^/c { return 205; }
            location ~ ^/n/r { return 206; }
            location = /e { return 208; }
            location ~ ^/e { return 209; }
        """))[0]
        for uri, code in (("/a", "201"), ("/ax", "203"), ("/b", "202"), ("/c", "204"),
                          ("/n/x", "207"), ("/n/r", "206"), ("/e", "208"), ("/ex", "209")):
            with self.subTest(uri=uri):
                selected, _ = find_location(block, uri)
                self.assertEqual(directives(selected[2], "return"), [[code]])
        selected, final = find_location(block, "/d")
        self.assertEqual((selected[:2], final), (("", "/"), False))

    def test_existing_routes_resolve_as_before(self):
        self.assertEqual(answer("/drugref2/DrugrefService"), refused("404"))
        self.assertEqual(answer("/carlos/ws/SystemInfoService"), refused("404"))
        self.assertEqual(answer("/carlos/login"), proxied("carlos_login"))
        self.assertEqual(answer("/carlos/provider/providercontrol"), proxied())


class TestIpv6RateLimitKeyAndEnforcingCsp(unittest.TestCase):
    """Pins the #6777 IPv6 /64 rate-limit key mapping and #6642 enforcing
    form-action CSP policy in carlos-emr-smart-http.conf and carlos-emr-headers.conf,
    and every zone in either http-level file keying on the mapped address."""

    HEADERS = ROOT / "debian" / "assets" / "nginx" / "snippets" / "carlos-emr-headers.conf"

    def test_every_limit_zone_keys_on_normalized_ipv6_prefix_variable(self):
        site_http = SITE_HTTP.read_text(encoding="utf-8")
        self.assertRegex(site_http, r"map\s+\$binary_remote_addr\s+\$carlos_rate_limit_key\s*\{")
        self.assertIn(r'"~\A(?s)\x00{10}\xff\xff(.{4})\z" $1;', site_http)
        self.assertIn(r'"~\A(?s)(.{8}).{8}\z"             $1;', site_http)
        text = http_text()
        self.assertEqual(len(re.findall(r"^\s*map\s+\$binary_remote_addr\s+\$carlos_rate_limit_key\b", text, re.M)), 1)
        zones = re.findall(r"^limit_(?:req|conn)_zone\s+(\S+)\s+zone=(\w+):", text, re.M)
        self.assertGreaterEqual(len(zones), 11)
        for key, name in zones:
            with self.subTest(zone=name):
                self.assertEqual(key, "$carlos_rate_limit_key")

    def test_headers_snippet_and_csp_map_enforce_form_action_with_exact_route_exceptions(self):
        headers = self.HEADERS.read_text(encoding="utf-8")
        self.assertRegex(
            headers,
            re.compile(r"^add_header\s+Content-Security-Policy\s+\$carlos_enforcing_csp\s+always;", re.M),
        )

        http_level = parse(tokenize(http_text()))[0]
        csp_maps = [children for name, args, children in http_level
                    if name == "map" and args == ["$uri", "$carlos_enforcing_csp"]]
        self.assertEqual(len(csp_maps), 1)
        entries = [(d, args[0]) for d, args, _ in csp_maps[0]]
        defaults = [val for pat, val in entries if pat == "default"]
        self.assertEqual(
            defaults,
            ["frame-ancestors 'self'; base-uri 'self'; object-src 'none'; form-action 'self'"],
        )

        def resolve_csp(uri: str) -> str:
            for pat, val in entries:
                if pat.startswith("~*") and re.search(pat[2:], uri, re.IGNORECASE):
                    return val
            return defaults[0]

        for path in ("/carlos/login", "/carlos/provider/providercontrol",
                     "/carlos/ws/oauth/authorizeEvil", "/carlos/common/OntarioMDRedirectEvil"):
            with self.subTest(path=path):
                self.assertIn("form-action 'self'", resolve_csp(path))

        for path in ("/carlos/ws/oauth/authorize", "/carlos/ws/oauth/authorize/",
                     "/carlos;x=1/ws/oauth/authorize"):
            with self.subTest(path=path):
                policy = resolve_csp(path)
                self.assertEqual(policy, "frame-ancestors 'self'; base-uri 'self'; object-src 'none'")

        for path in ("/carlos/common/OntarioMDRedirect", "/carlos/common;x=1/OntarioMDRedirect"):
            with self.subTest(path=path):
                policy = resolve_csp(path)
                self.assertEqual(
                    policy,
                    "frame-ancestors 'self'; base-uri 'self'; object-src 'none'; form-action 'self' https://www.ontariomd.ca",
                )

    def test_preinst_and_postinst_detect_nginx_limit_zone_key_changes_for_restart(self):
        """Nginx rejects SIGHUP reload when an existing limit_req_zone or limit_conn_zone
        changes its key expression; preinst/postinst must detect the change and restart."""
        import subprocess
        import tempfile

        preinst = ROOT / "debian" / "carlos-emr.preinst"
        postinst = ROOT / "debian" / "carlos-emr.postinst"
        postinst_text = postinst.read_text(encoding="utf-8")
        # Extract the exact nginx_limit_zones_changed() function from postinst.
        fn_match = re.search(
            r"^nginx_limit_zones_changed\(\)\s*\{.*?^\}",
            postinst_text,
            re.M | re.S,
        )
        self.assertIsNotNone(fn_match, "nginx_limit_zones_changed helper missing from postinst")
        self.assertIn('if [ "${NGINX_LIMIT_ZONES_CHANGED}" = 1 ]; then', postinst_text)
        self.assertIn("NGINX_ACTION=restart", postinst_text)

        new_limits = LIMITS.read_text(encoding="utf-8")
        old_limits = new_limits.replace("$carlos_rate_limit_key", "$binary_remote_addr")

        with tempfile.TemporaryDirectory() as tmp:
            limits_path = Path(tmp) / "carlos-emr-limits.conf"
            site_http_path = Path(tmp) / "carlos-emr-site-http.conf"
            oneid_http_path = Path(tmp) / "carlos-emr-oneid-http.conf"
            smart_http_path = Path(tmp) / "carlos-emr-smart-http.conf"
            application_http_path = Path(tmp) / APPLICATION_HTTP.name
            mobile_http_path = Path(tmp) / "carlos-emr-mobile-http.conf"
            missing_path = Path(tmp) / "carlos-emr-limits-missing.conf"
            state_path = Path(tmp) / "preinst-nginx-limit-zones"
            env = {
                "PATH": "/usr/bin:/bin",
                "CARLOS_ALLOW_UPGRADE_DURING_CDS_IMPORT": "1",
                "CARLOS_NGINX_LIMITS_CONF": str(limits_path),
                "CARLOS_NGINX_SITE_HTTP_CONF": str(site_http_path),
                "CARLOS_NGINX_ONEID_HTTP_CONF": str(oneid_http_path),
                "CARLOS_NGINX_SMART_HTTP_CONF": str(smart_http_path),
                "CARLOS_NGINX_MOBILE_HTTP_CONF": str(mobile_http_path),
                "CARLOS_NGINX_APPLICATION_HTTP_CONF": str(application_http_path),
                "CARLOS_NGINX_LIMITS_MISSING_CONF": str(missing_path),
                "CARLOS_NGINX_LIMITS_STATE": str(state_path),
            }

            # Case 1: upgrade from $binary_remote_addr -> $carlos_rate_limit_key => changed (rc 0)
            limits_path.write_text(old_limits, encoding="utf-8")
            pre = subprocess.run(["/bin/sh", str(preinst), "upgrade", "2026.08.0~beta9"],
                                 capture_output=True, text=True, env=env, check=False)
            self.assertEqual(pre.returncode, 0, pre.stderr)
            self.assertTrue(state_path.is_file())

            limits_path.write_text(new_limits, encoding="utf-8")
            probe = subprocess.run(
                ["/bin/sh", "-c", fn_match.group(0) + "\nnginx_limit_zones_changed\n"],
                capture_output=True, text=True, env=env, check=False,
            )
            self.assertEqual(probe.returncode, 0, "changed zone keys must trigger nginx restart")
            self.assertFalse(state_path.exists(), "postinst check must clean up state file")

            # Case 2: subsequent upgrade with identical zone keys => unchanged (rc 1 -> reload)
            pre2 = subprocess.run(["/bin/sh", str(preinst), "upgrade", "2026.08.0~beta10"],
                                  capture_output=True, text=True, env=env, check=False)
            self.assertEqual(pre2.returncode, 0, pre2.stderr)
            probe2 = subprocess.run(
                ["/bin/sh", "-c", fn_match.group(0) + "\nnginx_limit_zones_changed\n"],
                capture_output=True, text=True, env=env, check=False,
            )
            self.assertEqual(probe2.returncode, 1, "identical zone keys must keep graceful reload")
            self.assertFalse(state_path.exists())

            def upgrade_then_probe(site_http_after):
                pre = subprocess.run(["/bin/sh", str(preinst), "upgrade", "2026.08.0"],
                                     capture_output=True, text=True, env=env, check=False)
                self.assertEqual(pre.returncode, 0, pre.stderr)
                site_http_path.write_text(site_http_after, encoding="utf-8")
                return subprocess.run(
                    ["/bin/sh", "-c", fn_match.group(0) + "\nnginx_limit_zones_changed\n"],
                    capture_output=True, text=True, env=env, check=False,
                ).returncode

            # Case 3: the zones in carlos-emr-site-http.conf are compared too, so a
            # later key change there restarts nginx rather than failing a reload.
            site_http = SITE_HTTP.read_text(encoding="utf-8")
            site_http_path.write_text(site_http, encoding="utf-8")
            self.assertEqual(upgrade_then_probe(site_http), 1)
            self.assertEqual(
                upgrade_then_probe(site_http.replace("$carlos_rate_limit_key", "$binary_remote_addr")), 0)

            # Case 4: the zones postinst declares for a kept limits file that
            # predates them (carlos-emr-limits-missing.conf) are compared too.
            site_http_path.write_text(site_http, encoding="utf-8")
            self.assertEqual(upgrade_then_probe(site_http), 1)
            pre4 = subprocess.run(["/bin/sh", str(preinst), "upgrade", "2026.08.0"],
                                  capture_output=True, text=True, env=env, check=False)
            self.assertEqual(pre4.returncode, 0, pre4.stderr)
            missing_path.write_text(
                "limit_req_zone $carlos_rate_limit_key zone=carlos_extra:10m rate=1r/s;\n",
                encoding="utf-8")
            probe4 = subprocess.run(
                ["/bin/sh", "-c", fn_match.group(0) + "\nnginx_limit_zones_changed\n"],
                capture_output=True, text=True, env=env, check=False,
            )
            self.assertEqual(probe4.returncode, 0, "a zone generated during the upgrade restarts nginx")
            self.assertEqual(upgrade_then_probe(site_http), 1, "the same generated zones reload")

            # Case 5: the zones in carlos-emr-oneid-http.conf are compared too.
            # An upgrade that first installs that file restarts nginx: its zones are new.
            oneid_http = ONEID_HTTP.read_text(encoding="utf-8")
            self.assertFalse(oneid_http_path.exists())
            pre5a = subprocess.run(["/bin/sh", str(preinst), "upgrade", "2026.08.0"],
                                   capture_output=True, text=True, env=env, check=False)
            self.assertEqual(pre5a.returncode, 0, pre5a.stderr)
            oneid_http_path.write_text(oneid_http, encoding="utf-8")
            probe5a = subprocess.run(
                ["/bin/sh", "-c", fn_match.group(0) + "\nnginx_limit_zones_changed\n"],
                capture_output=True, text=True, env=env, check=False,
            )
            self.assertEqual(probe5a.returncode, 0, "a new http-level file's zones restart nginx")
            self.assertEqual(upgrade_then_probe(site_http), 1)
            pre5 = subprocess.run(["/bin/sh", str(preinst), "upgrade", "2026.09.0"],
                                  capture_output=True, text=True, env=env, check=False)
            self.assertEqual(pre5.returncode, 0, pre5.stderr)
            oneid_http_path.write_text(oneid_http.replace("$carlos_rate_limit_key", "$binary_remote_addr"),
                                       encoding="utf-8")
            probe5 = subprocess.run(
                ["/bin/sh", "-c", fn_match.group(0) + "\nnginx_limit_zones_changed\n"],
                capture_output=True, text=True, env=env, check=False,
            )
            self.assertEqual(probe5.returncode, 0, "a key change in carlos-emr-oneid-http.conf restarts nginx")

            # Case 6: and so are those in carlos-emr-mobile-http.conf.
            for text, expected in ((MOBILE_HTTP.read_text(encoding="utf-8"), 0),
                                   (MOBILE_HTTP.read_text(encoding="utf-8"), 1),
                                   (MOBILE_HTTP.read_text(encoding="utf-8").replace(
                                       "$carlos_rate_limit_key", "$binary_remote_addr"), 0)):
                pre6 = subprocess.run(["/bin/sh", str(preinst), "upgrade", "2026.09.0"],
                                      capture_output=True, text=True, env=env, check=False)
                self.assertEqual(pre6.returncode, 0, pre6.stderr)
                mobile_http_path.write_text(text, encoding="utf-8")
                probe6 = subprocess.run(
                    ["/bin/sh", "-c", fn_match.group(0) + "\nnginx_limit_zones_changed\n"],
                    capture_output=True, text=True, env=env, check=False,
                )
                self.assertEqual(probe6.returncode, expected)

            # Case 7: and so are those in carlos-emr-application-http.conf.
            for text, expected in ((APPLICATION_HTTP.read_text(encoding="utf-8"), 0),
                                   (APPLICATION_HTTP.read_text(encoding="utf-8"), 1),
                                   (APPLICATION_HTTP.read_text(encoding="utf-8").replace(
                                       "$carlos_rate_limit_key", "$binary_remote_addr"), 0)):
                pre7 = subprocess.run(["/bin/sh", str(preinst), "upgrade", "2027.09.0"],
                                      capture_output=True, text=True, env=env, check=False)
                self.assertEqual(pre7.returncode, 0, pre7.stderr)
                application_http_path.write_text(text, encoding="utf-8")
                probe7 = subprocess.run(
                    ["/bin/sh", "-c", fn_match.group(0) + "\nnginx_limit_zones_changed\n"],
                    capture_output=True, text=True, env=env, check=False,
                )
                self.assertEqual(probe7.returncode, expected)


class TestChartSpaceCamera(unittest.TestCase):

    def test_front_door_owns_one_permissions_policy_and_keeps_other_features_off(self):
        headers = SITE.parent / "snippets" / "carlos-emr-headers.conf"
        block = parse(tokenize(headers.read_text(encoding="utf-8")))[0]
        policies = [args for args in directives(block, "add_header") if args[0].lower() == "permissions-policy"]
        self.assertEqual(policies, [[
            "Permissions-Policy", "camera=$carlos_camera, microphone=(), geolocation=(), payment=(), usb=()", "always",
        ]])
        proxy = parse(tokenize(PROXY_PARAMS.read_text(encoding="utf-8")))[0]
        self.assertIn(["Permissions-Policy"], directives(proxy, "proxy_hide_header"))

    def test_only_get_of_the_chartspace_page_allows_the_same_origin_camera(self):
        maps = [children for name, args, children in parse(tokenize(http_text()))[0]
                if name == "map" and args == ["$request_method:$request_uri", "$carlos_camera"]]
        self.assertEqual(len(maps), 1)
        default, exception = maps[0]
        self.assertEqual(default, ("default", ["()"], None))
        pattern, values, _ = exception
        self.assertEqual(values, ["(self)"])
        # A literal nginx map key or ~* would also match mixed-case paths.
        self.assertTrue(pattern.startswith("~^"))
        page = "/carlos/encounter/chartspace"
        for request in ("GET:" + page, "GET:" + page + "?demographicNo=1"):
            self.assertRegex(request, pattern[1:])
        for request in (
            "HEAD:" + page, "POST:" + page, "GET:" + page + "/", "GET:" + page + "/photo",
            "GET:" + page + "/block?ids=photos", "GET:" + page + "Extra", "GET:" + page + ";x=1",
            "GET:/carlos/encounter/ChartSpace", "GET:/carlos/?next=" + page,
        ):
            self.assertNotRegex(request, pattern[1:])


class TestStaticAssetCompressionAndCaching(unittest.TestCase):
    """Pins the #7452 / #7453 scoped static-asset gzip and private cache-policy
    rules in carlos-emr.conf, carlos-emr-headers.conf, and carlos-emr-static-http.conf."""

    HEADERS = ROOT / "debian" / "assets" / "nginx" / "snippets" / "carlos-emr-headers.conf"
    RULES = ROOT / "debian" / "rules"

    @staticmethod
    def _parse_map(variable_name):
        http_level = parse(tokenize(http_text()))[0]
        maps = [
            children
            for name, args, children in http_level
            if name == "map" and len(args) == 2 and args[1] == variable_name
        ]
        assert len(maps) == 1, f"expected exactly one map for {variable_name}, found {len(maps)}"
        entries = []
        default_value = None
        has_volatile = False
        for directive_name, args, _ in maps[0]:
            if directive_name == "volatile" and not args:
                has_volatile = True
                continue
            assert len(args) == 1, f"unexpected map entry {(directive_name, args)}"
            if directive_name == "default":
                default_value = args[0]
            else:
                entries.append((directive_name, args[0]))
        assert default_value is not None, f"map for {variable_name} lacks default"
        return has_volatile, default_value, entries

    @classmethod
    def _eval_map(cls, variable_name, key):
        _, default_value, entries = cls._parse_map(variable_name)
        for pattern, value in entries:
            if pattern.startswith("~*"):
                if re.search(pattern[2:], key, re.IGNORECASE):
                    return value
            elif pattern.startswith("~"):
                if re.search(pattern[1:], key):
                    return value
            elif pattern == key:
                return value
        return default_value

    def _cache_headers(self, method, status, uri, arg_v="", build=None):
        """build is the application's X-Carlos-Asset-Build; by default what the build that owns arg_v says."""
        if build is None:
            build = "current" if re.fullmatch(r"[0-9a-f]{10}", arg_v) else ""
        cc = self._eval_map("$carlos_cache_control", f"{method}:{status}:{build}:{uri}:{arg_v}")
        pragma = self._eval_map("$carlos_pragma", cc)
        return cc, pragma

    def test_packaging_installs_static_http_conf_without_limit_zones(self):
        rules = self.RULES.read_text(encoding="utf-8")
        self.assertRegex(
            rules,
            r"install -m 0644 debian/assets/nginx/conf\.d/carlos-emr-static-http\.conf \\\n"
            r"\s*\$\(STAGE\)/etc/nginx/conf\.d/carlos-emr-static-http\.conf",
        )
        static_http = STATIC_HTTP.read_text(encoding="utf-8")
        self.assertNotRegex(static_http, re.compile(r"^\s*limit_(?:req|conn)_zone\b", re.M))

        headers = self.HEADERS.read_text(encoding="utf-8")
        self.assertRegex(headers, r"(?m)^add_header\s+Cache-Control\s+\$carlos_cache_control\s+always;")
        self.assertRegex(headers, r"(?m)^add_header\s+Pragma\s+\$carlos_pragma\s+always;")

        cc_volatile, _, _ = self._parse_map("$carlos_cache_control")
        pragma_volatile, _, _ = self._parse_map("$carlos_pragma")
        self.assertTrue(cc_volatile, "$carlos_cache_control map must be volatile")
        self.assertTrue(pragma_volatile, "$carlos_pragma map must be volatile")

    def test_https_server_disables_gzip_by_default_and_places_static_gzip_last(self):
        server = https_server()
        self.assertEqual(directives(server, "gzip"), [["off"]],
                         "HTTPS server must explicitly set gzip off to protect dynamic PHI/CSRF pages against BREACH")

        locations = [(args, body) for name, args, body in server if name == "location"]
        gzip_indices = [
            i for i, (_, body) in enumerate(locations)
            if directives(body, "gzip") == [["on"]]
        ]
        self.assertEqual(len(gzip_indices), 1, "expected exactly one static gzip location")
        gzip_idx = gzip_indices[0]
        gzip_args, gzip_body = locations[gzip_idx]
        self.assertEqual(gzip_args[0], "~", "static gzip location must be case-sensitive regex")

        # Specific rate-limited routes precede the static regex. The general application
        # prefix has a connection budget too and intentionally follows the regex.
        for i, (args, body) in enumerate(locations):
            if args != ["/carlos/"] and (directives(body, "limit_req") or directives(body, "limit_conn")):
                self.assertLess(i, gzip_idx, "rate-limited locations must precede the static gzip regex")
        # The /carlos prefix locations must follow the static gzip regex.
        carlos_prefix_idx = next(i for i, (args, _) in enumerate(locations) if args == ["/carlos/"])
        self.assertLess(gzip_idx, carlos_prefix_idx)

        self.assertEqual(directives(gzip_body, "gzip_proxied"), [["any"]])
        self.assertEqual(directives(gzip_body, "gzip_comp_level"), [["6"]])
        self.assertEqual(directives(gzip_body, "gzip_min_length"), [["1024"]])
        self.assertEqual(directives(gzip_body, "gzip_vary"), [["on"]])
        gzip_types = set(directives(gzip_body, "gzip_types")[0])
        self.assertEqual(
            gzip_types,
            {"application/javascript", "text/javascript", "application/x-javascript", "text/css"},
        )
        self.assertEqual(directives(gzip_body, "proxy_intercept_errors"), [["on"]],
                         "static gzip location must intercept 403/404 so Tomcat HTML error pages are never compressed")
        self.assertEqual(
            directives(gzip_body, "error_page"),
            [["403", "=", "@carlos_static_403"], ["404", "=", "@carlos_static_404"]],
        )
        self.assertEqual(directives(gzip_body, "proxy_pass"), [["http://carlos_backend"]])
        self.assertIn("/etc/carlos-emr/nginx/proxy-params.conf", includes(gzip_body))
        self.assertEqual(directives(gzip_body, "add_header"), [],
                         "static gzip location must not declare add_header so server-level headers inherit")

        named = {args[0]: body for args, body in locations if len(args) == 1 and args[0].startswith("@")}
        for code, handler_name in (("403", "@carlos_static_403"), ("404", "@carlos_static_404")):
            self.assertIn(handler_name, named)
            handler_body = named[handler_name]
            self.assertEqual(directives(handler_body, "gzip"), [["off"]])
            self.assertEqual(directives(handler_body, "default_type"), [["text/plain"]])
            self.assertEqual([body for name, _, body in handler_body if name == "types"], [[]])
            self.assertEqual(directives(handler_body, "add_header"), [],
                             f"{handler_name} must inherit server-level security and no-store headers")
            returns = directives(handler_body, "return")
            self.assertEqual(len(returns), 1)
            self.assertEqual(returns[0][0], code)

    def test_gzip_routing_matches_only_vetted_static_js_and_css(self):
        should_gzip = (
            "/carlos/library/fullcalendar/7.2.0/fullcalendar.global.js",
            "/carlos/library/fullcalendar/7.2.0/fullcalendar-scheduler.global.js",
            "/carlos/library/fullcalendar/7.2.0/themes/classic/global.js",
            "/carlos/library/fullcalendar/7.2.0/locales/fr/global.js",
            "/carlos/library/fullcalendar/7.2.0/skeleton.css",
            "/carlos/library/bootstrap/5.3.8/css/bootstrap.min.css",
            "/carlos/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js",
            "/carlos/library/DataTables/Responsive-2.4.1/css/responsive.bootstrap5.min.css",
            "/carlos/library/jquery/jquery-3.7.1.min.js",
            "/carlos/library/jquery/jquery-ui-1.14.2.min.css",
            "/carlos/library/flatpickr/flatpickr.min.js",
            "/carlos/js/schedule-workspace/workspace-calendar.js",
            "/carlos/js/newEncounterLayout.js",
            "/carlos/js/newCaseManagementView.js",
            "/carlos/js/encounterLayout.js",
            "/carlos/css/schedule-workspace.css",
            "/carlos/css/encounterStyles.css",
            "/carlos/css/fontawesome-all.min.css",
            "/carlos/share/javascript/mainMenu.js",
            "/carlos/share/javascript/csrfTokenFetch.js",
            "/carlos/share/javascript/csrfTokenReady.js",
            "/carlos/share/javascript/select.js",
            "/carlos/share/css/global.css",
            "/carlos/share/calendar/calendar.js",
        )
        for path in should_gzip:
            with self.subTest(gzip=path):
                _, _, body = route(path)
                self.assertEqual(directives(body, "gzip"), [["on"]], f"expected gzip on for {path}")
                self.assertEqual(answer(path), proxied())

        must_not_gzip = (
            "/carlos/schedule/workspace",
            "/carlos/schedule/workspace/events",
            "/carlos/provider/providercontrol",
            "/carlos/webfonts/fa-solid-900.woff2",
            "/carlos/webfonts/fa-regular-400.ttf",
            "/carlos/images/carlos-logo.png",
            "/carlos/images/cal.gif",
            "/carlos/js/checkPassword.js.jsp",
            "/carlos/js/newCaseManagementView.js.jsp",
            "/carlos/js/validation_example.html",
            "/carlos/js/schedule-workspace/evil.jsp",
            "/carlos/css/evil;x=1.css",
            "/carlos/login",
            "/carlos/ws/LoginService",
            "/carlos/fhir/r4/Patient",
        )
        for path in must_not_gzip:
            with self.subTest(no_gzip=path):
                _, _, body = route(path)
                self.assertNotEqual(directives(body, "gzip"), [["on"]], f"must not gzip {path}")

    def test_build_hashed_asset_is_kept_only_when_the_answering_build_owns_the_hash(self):
        immutable = ("private, max-age=31536000, immutable", "")
        no_store = ("no-store", "no-cache")
        http_level = parse(tokenize(http_text()))[0]
        keys = [args[0] for name, args, _ in http_level
                if name == "map" and len(args) == 2 and args[1] == "$carlos_cache_control"]
        self.assertEqual(keys, ["$request_method:$status:$upstream_http_x_carlos_asset_build:$uri:$arg_v"],
                         "the map must read the key that the cases below build")

        for uri in ("/carlos/js/schedule-workspace/workspace-calendar.js", "/carlos/css/schedule-workspace.css",
                    "/carlos/js/newEncounterLayout.js", "/carlos/js/encounterLayout.js",
                    "/carlos/js/newCaseManagementView.js",
                    "/carlos/js/noteFormatToolbar.js", "/carlos/css/encounterStyles.css",
                    "/carlos/share/javascript/select.js",
                    "/carlos/share/javascript/mainMenu.js", "/carlos/css/topnav.css"):
            for status in ("200", "304"):
                with self.subTest(uri=uri, status=status):
                    self.assertEqual(self._cache_headers("GET", status, uri, "abcdef0123", "current"), immutable)
                    # Another WAR answers during an upgrade, or one from before the header.
                    for build in ("", "abcdef0123", "previous", "current:x", "CURRENT"):
                        self.assertEqual(self._cache_headers("GET", status, uri, "abcdef0123", build), no_store)

        # The header by itself makes nothing cacheable.
        for uri in ("/carlos/schedule/workspace/events", "/carlos/js/checkPassword.js.jsp",
                    "/carlos/js/newCaseManagementView.js.jsp", "/carlos/login"):
            with self.subTest(uri=uri):
                self.assertEqual(self._cache_headers("GET", "200", uri, "abcdef0123", "current"), no_store)

        proxy_directives = parse(tokenize(PROXY_PARAMS.read_text(encoding="utf-8")))[0]
        hidden = [args for name, args, _ in proxy_directives if name == "proxy_hide_header"]
        self.assertIn(["X-Carlos-Asset-Build"], hidden)
        temp_sizes = [args for name, args, _ in proxy_directives if name == "proxy_max_temp_file_size"]
        self.assertEqual(temp_sizes, [["0"]],
                         "proxy-params.conf must set proxy_max_temp_file_size 0 to prevent PHI disk spill")

    def test_cache_control_map_fails_closed_for_dynamic_errors_and_unversioned_assets(self):
        immutable = ("private, max-age=31536000, immutable", "")
        day_private = ("private, max-age=86400", "")
        no_store = ("no-store", "no-cache")

        for method in ("GET", "HEAD"):
            for status in ("200", "304"):
                for uri, arg_v, expected in (
                    ("/carlos/library/fullcalendar/7.2.0/fullcalendar.global.js", "", immutable),
                    ("/carlos/library/fullcalendar/7.2.0/themes/classic/theme.css", "", immutable),
                    ("/carlos/library/bootstrap/5.3.8/css/bootstrap.min.css", "", immutable),
                    ("/carlos/library/DataTables/DataTables-1.13.11/js/jquery.dataTables.min.js", "", immutable),
                    ("/carlos/library/DataTables/Responsive-2.4.1/css/responsive.bootstrap5.min.css", "", immutable),
                    ("/carlos/library/jquery/jquery-3.7.1.min.js", "", immutable),
                    ("/carlos/library/jquery/jquery-ui-1.14.2.min.js", "", immutable),
                    ("/carlos/library/jquery/jquery-ui-1.14.2.min.css", "", immutable),
                    ("/carlos/library/jquery/jquery-ui.structure-1.14.2.min.css", "", immutable),
                    ("/carlos/library/jquery/jquery-ui.theme-1.14.2.min.css", "", immutable),
                    ("/carlos/library/jquery/jquery.validate-1.21.0.min.js", "", immutable),
                    ("/carlos/js/schedule-workspace/workspace-calendar.js", "a1b2c3d4e5", immutable),
                    ("/carlos/js/newEncounterLayout.js", "a1b2c3d4e5", immutable),
                    ("/carlos/js/newCaseManagementView.js", "a1b2c3d4e5", immutable),
                    ("/carlos/js/encounterLayout.js", "a1b2c3d4e5", immutable),
                    ("/carlos/js/noteFormatToolbar.js", "a1b2c3d4e5", immutable),
                    ("/carlos/css/schedule-workspace.css", "0123456789", immutable),
                    ("/carlos/css/encounterStyles.css", "0123456789", immutable),
                    ("/carlos/share/javascript/mainMenu.js", "abcdef0123", immutable),
                    ("/carlos/share/javascript/csrfTokenFetch.js", "abcdef0123", immutable),
                    ("/carlos/share/javascript/csrfTokenReady.js", "abcdef0123", immutable),
                    ("/carlos/share/javascript/select.js", "abcdef0123", immutable),
                    ("/carlos/css/fontawesome-all.min.css", "abcdef0123", immutable),
                    ("/carlos/css/topnav.css", "abcdef0123", immutable),
                    ("/carlos/css/helpdetails.css", "abcdef0123", immutable),
                    ("/carlos/css/receptionistapptstyle.css", "abcdef0123", immutable),
                    ("/carlos/webfonts/fa-solid-900.woff2", "", day_private),
                    ("/carlos/webfonts/fa-regular-400.ttf", "", day_private),
                    ("/carlos/library/flatpickr/flatpickr.min.css", "", day_private),
                    ("/carlos/share/calendar/calendar.css", "", day_private),
                    ("/carlos/share/css/global.css", "", day_private),
                    ("/carlos/images/carlos-logo.png", "", day_private),
                    ("/carlos/images/favicon.ico", "", day_private),
                ):
                    with self.subTest(method=method, status=status, uri=uri, arg_v=arg_v):
                        self.assertEqual(self._cache_headers(method, status, uri, arg_v), expected)

        # Non-200/304 statuses (including LoginFilter 302 redirects) stay no-store.
        for status in ("301", "302", "400", "401", "403", "404", "429", "500"):
            with self.subTest(status=status):
                self.assertEqual(
                    self._cache_headers("GET", status, "/carlos/library/fullcalendar/7.2.0/fullcalendar.global.js", ""),
                    no_store,
                )
                self.assertEqual(
                    self._cache_headers("GET", status, "/carlos/js/schedule-workspace/workspace-calendar.js", "abcdef0123"),
                    no_store,
                )
                self.assertEqual(
                    self._cache_headers("GET", status, "/carlos/library/jquery/jquery-3.7.1.min.js", ""),
                    no_store,
                )

        # Mutating methods stay no-store even on 200.
        for method in ("POST", "PUT", "DELETE", "PATCH"):
            with self.subTest(method=method):
                self.assertEqual(
                    self._cache_headers(method, "200", "/carlos/library/fullcalendar/7.2.0/fullcalendar.global.js", ""),
                    no_store,
                )
                self.assertEqual(
                    self._cache_headers(method, "200", "/carlos/images/carlos-logo.png", ""),
                    no_store,
                )

        # Unversioned, malformed ?v=, JSPs, matrix params, and dynamic endpoints stay no-store.
        for uri, arg_v in (
            ("/carlos/js/schedule-workspace/workspace-calendar.js", ""),
            ("/carlos/js/schedule-workspace/workspace-calendar.js", "short"),
            ("/carlos/js/schedule-workspace/workspace-calendar.js", "ABCDEF0123"),
            ("/carlos/js/schedule-workspace/workspace-calendar.js", "01234567890"),
            ("/carlos/js/newEncounterLayout.js", ""),
            ("/carlos/js/newCaseManagementView.js", ""),
            ("/carlos/js/encounterLayout.js", ""),
            ("/carlos/css/encounterStyles.css", ""),
            ("/carlos/share/javascript/mainMenu.js", ""),
            ("/carlos/share/javascript/select.js", ""),
            ("/carlos/css/fontawesome-all.min.css", ""),
            ("/carlos/library/fullcalendar/7.2.0/fullcalendar.global.js", "abcdef0123"),
            ("/carlos/library/fullcalendar/latest/fullcalendar.global.js", ""),
            ("/carlos/library/fullcalendar/7.2.0/evil;x=1.js", ""),
            ("/carlos/library/fullcalendar/7.2.0/evil.jsp", ""),
            ("/carlos/library/DataTables/i18n/fr.json", ""),
            ("/carlos/library/DataTables/latest/jquery.dataTables.min.js", ""),
            ("/carlos/library/jquery/jquery-compat.js", ""),
            ("/carlos/library/jquery/jquery-3.7.1.min.js", "abcdef0123"),
            ("/carlos/library/flatpickr/flatpickr.min.js", "abcdef0123"),
            # Pinned by integrity hash without ?v=: a copy kept across an upgrade would be refused.
            ("/carlos/library/flatpickr/flatpickr.min.js", ""),
            ("/carlos/library/flatpickr/l10n/fr.js", ""),
            ("/carlos/share/calendar/calendar.js", ""),
            ("/carlos/share/calendar/calendar-setup.js", ""),
            ("/carlos/share/calendar/lang/calendar-en.js", ""),
            ("/carlos/images/evil.jsp", ""),
            ("/carlos/images/evil;x=1.png", ""),
            ("/carlos/js/checkPassword.js.jsp", "abcdef0123"),
            ("/carlos/js/newCaseManagementView.js.jsp", "abcdef0123"),
            ("/carlos/schedule/workspace", ""),
            ("/carlos/schedule/workspace/events", ""),
            ("/carlos/provider/providercontrol", ""),
            ("/carlos/fhir/r4/Patient", ""),
            ("/carlos/webfonts/fa-solid-900.woff2", "abcdef0123"),
        ):
            with self.subTest(no_store_uri=uri, arg_v=arg_v):
                self.assertEqual(self._cache_headers("GET", "200", uri, arg_v), no_store)

    def test_corp_header_emitted_once_and_preauth_body_sizes_bounded(self):
        headers = self.HEADERS.read_text(encoding="utf-8")
        self.assertRegex(
            headers,
            r'(?m)^add_header\s+Cross-Origin-Resource-Policy\s+"same-origin"\s+always;',
        )
        hidden = [args for name, args, _ in parse(tokenize(PROXY_PARAMS.read_text(encoding="utf-8")))[0]
                  if name == "proxy_hide_header"]
        self.assertIn(["Cross-Origin-Resource-Policy"], hidden)

        server = https_server()
        locations = [(args, body) for name, args, body in server if name == "location"]
        login_loc = next(body for args, body in locations if "forcepasswordreset" in " ".join(args))
        logout_loc = next(body for args, body in locations if "logout(?:Page)?" in " ".join(args))
        oneid_loc = next(body for args, body in locations if "/oneId" in " ".join(args))

        self.assertEqual(directives(login_loc, "client_max_body_size"), [["16k"]])
        self.assertEqual(directives(logout_loc, "client_max_body_size"), [["16k"]])
        self.assertEqual(directives(logout_loc, "limit_req"), [],
                         "logout must not share carlos_login rate-limit zones")
        self.assertEqual(directives(logout_loc, "limit_conn"), [],
                         "logout must not share carlos_login connection zones")
        self.assertEqual(directives(oneid_loc, "client_max_body_size"), [["32k"]])


if __name__ == "__main__":
    unittest.main()
