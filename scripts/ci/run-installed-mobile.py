#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-2.0-or-later
"""Exercise a disposable, seeded CARLOS clinic. Never log credentials or callback URLs."""

import argparse
import base64
import datetime
import hashlib
import hmac
import http.server
import json
import os
import secrets
import ssl
import struct
import sys
import threading
import time
import zoneinfo
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from urllib.parse import parse_qs, urlencode, urlsplit
from urllib.request import (
    HTTPErrorProcessor,
    HTTPSHandler,
    ProxyHandler,
    Request,
    build_opener,
)
from xml.sax.saxutils import escape

import release_verification as gate
from cryptography.hazmat.primitives import hashes
from cryptography.hazmat.primitives.asymmetric import ec, utils
from defusedxml import ElementTree
from playwright.sync_api import sync_playwright


class ClinicResponse(HTTPErrorProcessor):
    """Inspect the original response, including redirects and expected error statuses."""

    def https_response(self, request, response):
        return response


def post_to_clinic(url, tls, body, headers):
    """Use one fresh HTTPS connection, trust only the clinic CA and never forward the POST."""
    target = urlsplit(url)
    if target.scheme != "https" or target.hostname not in ("localhost", "127.0.0.1"):
        raise ValueError("A loopback HTTPS endpoint is required")
    context = ssl.create_default_context(
        cafile=os.environ.get("MOBILE_TEST_CA_FILE", tls / "test.pem")
    )
    opener = build_opener(
        ProxyHandler({}), HTTPSHandler(context=context), ClinicResponse()
    )
    return opener.open(
        Request(url, data=body, headers=headers, method="POST"), timeout=60
    )


def book_fixture_visit(base, tls, booking_id, password, start):
    """Use the existing SOAP scheduling integration on the synthetic loopback clinic."""
    end = start + datetime.timedelta(minutes=15)
    message = f"""<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/"
        xmlns:wsse="http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd"
        xmlns:ws="http://ws.oscarehr.org/">
        <s:Header><wsse:Security s:mustUnderstand="1"><wsse:UsernameToken>
        <wsse:Username>{booking_id}</wsse:Username>
        <wsse:Password Type="http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-username-token-profile-1.0#PasswordText">{escape(password)}</wsse:Password>
        </wsse:UsernameToken></wsse:Security></s:Header>
        <s:Body><ws:addAppointment><arg0>
        <appointmentEndDateTime>{end.isoformat()}</appointmentEndDateTime>
        <appointmentStartDateTime>{start.isoformat()}</appointmentStartDateTime>
        <billing/><demographicNo>7217</demographicNo><location/>
        <name>Synthetic visit</name><notes/><programId>10001</programId>
        <providerNo>999998</providerNo><reason/><resources/><status>t</status>
        <style/><type/>
        </arg0></ws:addAppointment></s:Body></s:Envelope>"""
    with post_to_clinic(
        base + "/ws/ScheduleService",
        tls,
        message.encode(),
        {"Content-Type": "text/xml; charset=utf-8", "SOAPAction": '""'},
    ) as response:
        assert response.status == 200
        result = ElementTree.fromstring(response.read(65536))
        assert (
            int(
                result.findtext(
                    ".//{http://ws.oscarehr.org/}addAppointmentResponse/return"
                )
            )
            > 0
        )


def run(args):
    if (
        not __debug__
        or os.environ.get("CARLOS_DISPOSABLE_HOST") != "true"
        or os.environ["CARLOS_SUITE_PROVINCE"] != args.profile
    ):
        raise ValueError(
            "An isolated synthetic clinic and enabled test assertions are required"
        )
    base = os.environ["BASE_URL"].rstrip("/")
    if urlsplit(base).scheme != "https" or urlsplit(base).hostname not in (
        "localhost",
        "127.0.0.1",
    ):
        raise ValueError("Use an isolated loopback HTTPS clinic")
    tls = Path(os.environ["MOBILE_TEST_TLS_DIR"])
    checks = {}
    failed_pages = []

    redirect = "https://localhost:9444/callback"
    password, pin, secret, booking_id, booking_password = (
        Path(os.environ["MOBILE_TEST_CREDENTIALS"]).read_text().splitlines()
    )

    assert booking_id.isascii() and booking_id.isdecimal() and int(booking_id) > 0
    assert int(booking_id) != 128 and booking_password

    def b64(b):
        return base64.urlsafe_b64encode(b).decode().rstrip("=")

    def sha(s):
        return b64(hashlib.sha256(s.encode()).digest())

    def js(d):
        return json.dumps(d, separators=(",", ":"), sort_keys=True)

    def status(p, label):
        print(label, flush=True)

    def login(p, facility=1):
        p.locator("#username").fill("mobilepilot")
        p.locator("#password").fill(password)
        if p.locator("#pin").is_visible():
            p.locator("#pin").fill(pin)
        p.locator("input[type=submit]").click()
        p.wait_for_load_state("domcontentloaded")
        status(p, "primary")
        b = hmac.digest(
            base64.b32decode(secret), struct.pack(">Q", int(time.time()) // 30), "sha1"
        )
        otp = (int.from_bytes(b[b[-1] & 15 :][:4], "big") & 0x7FFFFFFF) % 1000000
        p.locator("#otpInput").fill(f"{otp:06d}")
        p.wait_for_url(
            lambda u: "/login" not in urlsplit(u).path,
            wait_until="commit",
            timeout=80000,
        )
        p.wait_for_load_state("domcontentloaded")
        status(p, "MFA")
        selection = urlsplit(p.url).path.endswith("/select_facility")
        assert selection == args.test_facility_selection, (
            "Unexpected facility membership mode"
        )
        if selection:
            p.locator(
                f'form:has([name=selectedFacilityId][value="{facility}"]) button'
            ).click()

    key = ec.generate_private_key(ec.SECP256R1())
    pub = key.public_key().public_numbers()
    jwk = {
        "kty": "EC",
        "crv": "P-256",
        "x": b64(pub.x.to_bytes(32, "big")),
        "y": b64(pub.y.to_bytes(32, "big")),
    }
    jkt = sha(js(jwk))

    def proof(url, method, token=None):
        payload = {
            "htu": url.split("?")[0],
            "htm": method,
            "iat": int(time.time()),
            "jti": secrets.token_urlsafe(18),
        }
        if token:
            payload["ath"] = sha(token)
        data = (
            b64(js({"typ": "dpop+jwt", "alg": "ES256", "jwk": jwk}).encode())
            + "."
            + b64(js(payload).encode())
        )
        r, s = utils.decode_dss_signature(
            key.sign(data.encode(), ec.ECDSA(hashes.SHA256()))
        )
        return data + "." + b64(r.to_bytes(32, "big") + s.to_bytes(32, "big"))

    callback = []

    class Receiver(http.server.BaseHTTPRequestHandler):
        def log_message(self, *a):
            pass

        def do_GET(self):
            if urlsplit(self.path).path == "/callback":
                callback.append(parse_qs(urlsplit(self.path).query))
            self.send_response(200)
            self.end_headers()
            self.wfile.write(b"Callback received")

    server = http.server.ThreadingHTTPServer(("127.0.0.1", 9444), Receiver)
    ctx = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    ctx.minimum_version = ssl.TLSVersion.TLSv1_2
    ctx.load_cert_chain(tls / "test.pem", tls / "test.key")
    server.socket = ctx.wrap_socket(server.socket, server_side=True)
    threading.Thread(target=server.serve_forever, daemon=True).start()
    with sync_playwright() as pw:
        browser = pw.chromium.launch(
            executable_path=os.environ["MOBILE_TEST_CHROMIUM"], headless=True
        )

        version = browser.version
        gate.require_locked_chromium({version})
        checks["locked-chromium"] = True

        def tab(context=None, locale="en-CA"):
            context = context or browser.new_context(
                ignore_https_errors=True, locale=locale
            )
            p = context.new_page()
            p.set_default_timeout(90000)
            p.on(
                "response",
                lambda response: (
                    failed_pages.append(response.status)
                    if response.request.is_navigation_request()
                    and response.status >= 400
                    else None
                ),
            )
            p.on(
                "console",
                lambda m: (
                    print("Form action blocked", flush=True)
                    if "form-action" in m.text
                    else None
                ),
            )

            return p

        admin = tab()
        metadata = admin.request.get(
            "https://"
            + urlsplit(base).netloc
            + "/.well-known/oauth-authorization-server"
            + urlsplit(base).path
        )
        assert metadata.status == 200
        published = metadata.json()
        assert (
            published["issuer"] == base
            and published["authorization_endpoint"] == base + "/oauth2/authorize"
        )
        assert published["token_endpoint"] == base + "/oauth2/token" and published[
            "grant_types_supported"
        ] == ["authorization_code", "refresh_token"]
        assert published["response_modes_supported"] == ["query"]
        assert published["authorization_response_iss_parameter_supported"] is True
        checks["metadata"] = True
        admin.goto(base + "/", wait_until="domcontentloaded")
        login(admin)
        admin.goto(base + "/admin/mobile")
        status(admin, "admin")
        assert admin.locator("html").get_attribute("lang") == "en"
        assert admin.locator("#mobile-issuance").inner_text() == "Issuance is enabled."

        def enrol(admin):
            admin.locator("[name=login]").fill("128")
            admin.locator("[name=provider]").fill("999998")
            admin.locator("[name=facility]").fill("1")
            admin.locator("[name=key]").fill(jkt)
            admin.locator("[name=verified]").check()
            admin.locator("[value=enrol]").click()
            status(admin, "enrolled")
            assert jkt in admin.locator("body").inner_text()

        key_input = admin.locator("[name=key]")
        key_input.fill("a" * 64)
        assert key_input.input_value() == "a" * 64
        assert key_input.evaluate(
            "input => input.validity.patternMismatch && !input.reportValidity()"
        )
        enrol(admin)
        assert admin.locator("#mobile-registration").inner_text() == (
            "The client is registered and enabled."
        )
        assert (
            admin.get_by_role("button", name="Revoke device " + jkt[:12]).count() == 1
        )
        admin.context.close()
        p = tab(locale="fr-CA")
        verifier = secrets.token_urlsafe(40)
        state = secrets.token_urlsafe(24)
        common = {"client_id": "carlos-mobileapp", "redirect_uri": redirect}
        auth = dict(
            **common,
            state=state,
            scope="profile.read schedule.read patient.basic.read appointment.history.read",
            response_type="code",
            code_challenge=sha(verifier),
            code_challenge_method="S256",
            dpop_jkt=jkt,
        )
        invalid = dict(auth, redirect_uri=redirect + "/other")
        local = p.request.get(
            base + "/oauth2/authorize?" + urlencode(invalid), max_redirects=0
        )
        assert local.status == 400 and "location" not in local.headers
        if args.test_facility_selection:
            wrong = tab()
            other = dict(auth, state=secrets.token_urlsafe(24))
            wrong.goto(
                base + "/oauth2/authorize?" + urlencode(other),
                wait_until="domcontentloaded",
            )
            login(wrong, facility=2)
            wrong.wait_for_url(lambda u: urlsplit(u).path == "/callback")
            assert callback[-1] == {
                "state": [other["state"]],
                "iss": [base],
                "error": ["access_denied"],
            }
            wrong.context.close()
        p.goto(
            base + "/oauth2/authorize?" + urlencode(auth), wait_until="domcontentloaded"
        )
        # A second signed-out request shares the cookie but must not replace the first
        # tab's scopes or callback state when the first finishes login and MFA.
        other_tab = tab(p.context)
        other_tab.goto(
            base
            + "/oauth2/authorize?"
            + urlencode(
                dict(auth, state=secrets.token_urlsafe(24), scope="profile.read")
            ),
            wait_until="domcontentloaded",
        )
        first_id = p.locator("[name=mobileRequest]").input_value()
        second_id = other_tab.locator("[name=mobileRequest]").input_value()
        assert first_id and second_id and first_id != second_id
        login(p)
        assert p.locator("[value=approve]").is_visible()
        assert p.locator("html").get_attribute("lang") == "fr"
        assert p.locator("[value=approve]").inner_text() == "Approuver"
        assert p.locator("[value=deny]").inner_text() == "Refuser"
        assert sorted(p.locator("main li").all_text_contents()) == sorted(
            auth["scope"].split()
        )
        assert p.locator("[name=request]").input_value() == first_id
        checks["initiating-tab"] = True
        checks["facility-mode"] = True
        other_tab.close()
        p.locator("[value=approve]").click()
        p.wait_for_url(lambda u: urlsplit(u).path == "/callback", timeout=25000)
        cb = callback[-1]
        assert cb["state"] == [state] and cb["iss"] == [base] and len(cb["code"]) == 1
        url = base + "/oauth2/token"
        form = dict(
            **common,
            code=cb["code"][0],
            grant_type="authorization_code",
            code_verifier=verifier,
        )
        checks["mfa-and-consent"] = True
        assert p.request.post(url, form=form).status == 400
        assert (
            p.request.post(
                url,
                form=dict(form, code_verifier=secrets.token_urlsafe(40)),
                headers={"DPoP": proof(url, "POST")},
            ).status
            == 400
        )

        # Independent HTTPS connections exercise actual database serialization.
        # The harness accepts a self-signed certificate only on the disposable loopback clinic.
        def exchange(_):
            with post_to_clinic(
                url,
                tls,
                urlencode(form).encode(),
                {
                    "Content-Type": "application/x-www-form-urlencoded",
                    "DPoP": proof(url, "POST"),
                },
            ) as result:
                assert "no-store" in result.getheader("Cache-Control")
                return result.status, json.loads(result.read())

        with ThreadPoolExecutor(2) as pool:
            exchanges = list(pool.map(exchange, range(2)))
        outcomes = sorted(status for status, _ in exchanges)
        print("Concurrent exchange", outcomes, flush=True)
        assert outcomes == [200, 400]
        issued = next(data for status, data in exchanges if status == 200)
        assert set(issued) == {
            "token_type",
            "expires_in",
            "access_token",
            "refresh_token",
            "scope",
        }
        assert issued["token_type"] == "DPoP" and 0 < issued["expires_in"] <= 900
        assert set(issued["scope"].split()) == set(auth["scope"].split())
        token = issued["access_token"]
        refresh_token = issued["refresh_token"]
        checks["single-use-code"] = True

        def call(path, expected, method="GET"):
            url = base + "/mobile/v1" + path
            r = p.request.fetch(
                url,
                method=method,
                headers={
                    "Accept-Language": "de-DE,fr-CA;q=0.8,en;q=0",
                    "Authorization": "DPoP " + token,
                    "DPoP": proof(url, method, token),
                },
            )
            assert r.status == expected and "no-store" in r.headers["cache-control"]
            if expected != 204:
                assert r.headers["content-type"].startswith("application/json")
            if expected >= 400:
                assert set(r.json()) == {"error", "correlationId"}
                assert r.json()["correlationId"] == r.headers["x-correlation-id"]
                return r.json()
            if expected == 200:
                return r.json()

        def verified_clinic():
            profile = call("/me", 200)
            assert set(profile) == {
                "facility",
                "displayName",
                "timeZone",
                "features",
                "expiresAt",
            }
            for field in ("displayName", "facility"):
                assert isinstance(profile[field], str) and profile[field].strip()
            assert profile["features"] == auth["scope"].split()
            assert profile["timeZone"] == "America/Toronto"
            expiry = datetime.datetime.fromisoformat(profile["expiresAt"])
            assert expiry > datetime.datetime.now(datetime.UTC)
            return zoneinfo.ZoneInfo(profile["timeZone"])

        clinic = verified_clinic()
        assert (
            p.request.post(url, form=form, headers={"DPoP": proof(url, "POST")}).status
            == 400
        )
        # Rotate refresh token once and verify the new access token works.
        refreshed = p.request.post(
            url,
            form={
                "grant_type": "refresh_token",
                "client_id": "carlos-mobileapp",
                "refresh_token": refresh_token,
            },
            headers={"DPoP": proof(url, "POST")},
        )
        assert refreshed.status == 200
        refreshed_body = refreshed.json()
        assert set(refreshed_body) == {
            "token_type",
            "expires_in",
            "access_token",
            "refresh_token",
            "scope",
        }
        assert refreshed_body["access_token"] != token
        assert refreshed_body["refresh_token"] != refresh_token
        token = refreshed_body["access_token"]
        assert p.request.get(base + "/mobile/v1/me").status == 401
        assert (
            p.request.get(
                base + "/mobile/v1/me", headers={"Authorization": "Bearer " + token}
            ).status
            == 401
        )
        u = base + "/mobile/v1/me"
        h = {"Authorization": "DPoP " + token, "DPoP": proof(u, "GET", token)}
        assert (
            p.request.get(u, headers=h).status == 200
            and p.request.get(u, headers=h).status == 401
        )
        checks["exchange-and-proof"] = True
        today = datetime.datetime.now(clinic).date()

        def when(delta=0):
            return "/schedule?date=" + str(today + datetime.timedelta(days=delta))

        if "schedule.read" not in auth["scope"]:
            call(when(), 403)
        else:
            legend = call("/statuses", 200)
            assert set(legend) == {"items"}
            assert sorted(legend["items"], key=lambda item: item["code"]) == [
                {"code": "arrived", "label": "Arrivé"},
                {"code": "booked", "label": "Planifié"},
                {"code": "completed", "label": "Terminé"},
                {"code": "in_progress", "label": "En cours"},
            ]
            s = call(when(), 200)
            assert len(s["items"]) == 1
            a = s["items"][0]
            assert set(a) == {
                "appointmentRef",
                "start",
                "durationMinutes",
                "status",
                "patientLabel",
            }
            assert a["status"] == "booked" and a["durationMinutes"] == 15
            assert a["patientLabel"] == "Example, Test"
            current = datetime.datetime.combine(today, datetime.time(9, 30), clinic)
            assert a["start"] == current.isoformat()
            card = call("/appointments/" + a["appointmentRef"] + "/patient", 200)
            assert set(card) == {
                "patientRef",
                "name",
                "birthDate",
                "secondaryIdentifier",
            }
            assert (
                card["name"] == "Example, Test"
                and card["birthDate"] == "1984-02"
                and card["secondaryIdentifier"] == "CH7217"
            )
            path = "/patients/" + card["patientRef"] + "/appointments"
            history = call(path, 200)
            assert len(history["items"]) == 25 and history["nextCursor"]
            last = call(path + "?cursor=" + history["nextCursor"], 200)
            assert (
                last["items"][0]["status"] == "arrived"
                and len(last["items"]) == 1
                and not last["nextCursor"]
            )
            yesterday_base = datetime.datetime.combine(
                today - datetime.timedelta(days=1), datetime.time(8, 0), clinic
            )
            expected_page_one = [
                {"start": current.isoformat(), "status": "booked"},
                *[
                    {
                        "start": (
                            yesterday_base + datetime.timedelta(minutes=15 * idx)
                        ).isoformat(),
                        "status": "booked",
                    }
                    for idx in range(23, -1, -1)
                ],
            ]
            assert history["items"] == expected_page_one
            assert last["items"] == [
                {"start": yesterday_base.isoformat(), "status": "arrived"}
            ]
            assert last["nextCursor"] is None
            first = call(when(1), 200)
            assert len(first["items"]) == 25 and first["nextCursor"]
            assert all(row["status"] == "booked" for row in first["items"])
            second = call(when(1) + "&cursor=" + first["nextCursor"], 200)
            assert second["nextCursor"] is None and len(second["items"]) == 1
            assert second["items"][0]["status"] == "arrived"
            first_slot = datetime.datetime.combine(
                today + datetime.timedelta(days=1), datetime.time(8, 0), clinic
            )
            assert [r["start"] for r in first["items"] + second["items"]] == [
                (first_slot + datetime.timedelta(minutes=15 * index)).isoformat()
                for index in range(26)
            ]
            assert (
                len({row["appointmentRef"] for row in first["items"] + second["items"]})
                == 26
            )
            assert call(when(2), 503)["error"] == "facility_mapping_unavailable"
            assert call(when(3), 503)["error"] == "status_mapping_unavailable"
            assert call(when(-3), 503)["error"] == "status_mapping_unavailable"
            verified_clinic()
            assert call(when(4), 200)["items"] == []
            # This fixture write uses a separate synthetic SOAP integration account.
            # The mobile grant only reads the day before and after the booking.
            start = datetime.datetime.combine(
                today + datetime.timedelta(days=4), datetime.time(13, 30), clinic
            )
            book_fixture_visit(base, tls, booking_id, booking_password, start)
            booked = call(when(4), 200)["items"]
            assert len(booked) == 1
            assert booked[0]["start"] == start.isoformat()
            assert (
                booked[0]["durationMinutes"] == 15 and booked[0]["status"] == "booked"
            )
            assert booked[0]["patientLabel"] == a["patientLabel"]
            assert call(when(5), 503)["error"] == "status_mapping_unavailable"
            assert call(when(6), 200)["items"][0]["durationMinutes"] == 1
            assert call(when(7), 200)["items"][0]["durationMinutes"] == 15
            call(when(8), 400)
            call(when() + "&provider=999999", 400)
            call("/appointments/" + card["patientRef"] + "/patient", 404)
        checks["authorized-clinical-pages"] = True
        call("/logout", 204, "POST")
        call("/logout", 401, "POST")
        call("/me", 401)
        p.goto(base + "/admin/mobile")
        assert p.locator("[name=login]").is_visible()
        checks["logout-and-session"] = True
        auth["state"] = secrets.token_urlsafe(32)
        p.goto(
            base + "/oauth2/authorize?" + urlencode(auth), wait_until="domcontentloaded"
        )
        assert p.locator("[value=approve]").is_visible()
        p.locator("[value=deny]").click()
        p.wait_for_url(lambda u: urlsplit(u).path == "/callback")
        assert callback[-1] == {
            "state": [auth["state"]],
            "iss": [base],
            "error": ["access_denied"],
        }
        checks["denial-and-issuer"] = True
        # Consent is always required, even with a remembered staff session.
        for scopes in [
            "profile.read",
            "profile.read schedule.read",
            "profile.read schedule.read patient.basic.read",
        ]:
            auth["state"] = secrets.token_urlsafe(32)
            verifier = secrets.token_urlsafe(40)
            auth.update(scope=scopes, code_challenge=sha(verifier))
            p.goto(
                base + "/oauth2/authorize?" + urlencode(auth),
                wait_until="domcontentloaded",
            )
            p.locator("[value=approve]").click()
            p.wait_for_url(lambda u: urlsplit(u).path == "/callback")
            assert callback[-1]["iss"] == [base] and callback[-1]["state"] == [
                auth["state"]
            ]
            form.update(code=callback[-1]["code"][0], code_verifier=verifier)
            resp = p.request.post(url, form=form, headers={"DPoP": proof(url, "POST")})
            assert resp.status == 200
            token = resp.json()["access_token"]
            verified_clinic()
            if "schedule.read" not in scopes:
                call(when(), 403)
            else:
                visit = call(when(), 200)["items"][0]
                target = "/appointments/" + visit["appointmentRef"] + "/patient"
                if "patient.basic.read" not in scopes:
                    assert "patientLabel" not in visit
                    call(target, 403)
                else:
                    patient = call(target, 200)["patientRef"]
                    call("/patients/" + patient + "/appointments", 403)
            if "patient.basic.read" not in scopes:
                call("/logout", 204, "POST")
        checks["scope-narrowing"] = True
        p.goto(base + "/admin/mobile")
        device = p.locator("section").filter(has_text=jkt)
        device.locator("[value=device]").click()
        assert jkt not in p.locator("body").inner_text()
        call("/me", 401)
        enrol(p)
        p.locator("[value=client]").click()
        assert jkt not in p.locator("body").inner_text()
        assert p.locator("[name=login]").is_visible()
        assert (
            p.locator("#mobile-registration").inner_text() == "Le client est désactivé."
        )
        checks["withdrawal"] = True
        if failed_pages:
            print("Unexpected navigation status", sorted(failed_pages), flush=True)
        assert not failed_pages
        p.context.close()
        browser.close()
    server.shutdown()
    server.server_close()
    details = args.output.parent / "mobile-state.json"
    details.write_text(
        js(
            {
                "profile": args.profile,
                "browserVersion": version,
                "facilityMode": "multiple"
                if args.test_facility_selection
                else "single",
                "unapprovedSelectionDenied": args.test_facility_selection,
                "checks": checks,
            }
        )
    )
    args.output.write_text(
        js(
            {
                "schemaVersion": 1,
                "assertions": checks,
                "inputs": [
                    {
                        "path": details.name,
                        "sha256": hashlib.sha256(details.read_bytes()).hexdigest(),
                    }
                ],
            }
        )
    )


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--profile", choices=("ON", "BC"), required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument(
        "--test-facility-selection",
        action="store_true",
        help="Require both fixture memberships and verify the unapproved selection",
    )
    args = parser.parse_args()
    try:
        args.output.unlink(missing_ok=True)
        run(args)
    except Exception as failure:  # noqa: BLE001 - prevent URL disclosure for all test failures
        # Playwright exceptions can contain redirect queries. Emit only a code location.
        import traceback

        line = next(
            (
                f.lineno
                for f in reversed(traceback.extract_tb(failure.__traceback__))
                if f.filename == __file__
            ),
            0,
        )
        print(
            "Mobile acceptance failed",
            type(failure).__name__,
            "at line",
            line,
            file=sys.stderr,
        )
        sys.exit(1)
