# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""The clinic AI machine mode (design v2): config refusals, the mutual-TLS listener, the real-text permission and
its hard rule (the OpenRouter gateway never accepts non-synthetic text). FAKE keys made per run with the openssl CLI,
FAKE text and a fake Ollama on 127.0.0.1; no real model, no network beyond loopback."""
import contextlib
import copy
import http.client
import io
import json
import os
from pathlib import Path
import select
import socket
import ssl
import struct
import subprocess
import sys
import tempfile
import threading
import time
import unittest
from unittest import mock
from unittest.mock import patch
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from uuid import uuid4

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))
sys.path.insert(0, str(Path(__file__).resolve().parent))
import chart_updates
import document_distill as distill
import document_fidelity as fidelity
import document_summary as document
import local_mode
import ollama_upstream
import openrouter_agent as agent
import prescreen

MODEL = "qwen3.5:35b"
DIGEST = "c" * 64
MARKER = "FAKE-MARKER-Q7Z3"
CLASSIFIER = ["sentences"]


def make_certificate(directory, name):
    key, certificate = directory / (name + ".key"), directory / (name + ".crt")
    subprocess.run(["openssl", "req", "-x509", "-newkey", "ec", "-pkeyopt", "ec_paramgen_curve:P-256", "-nodes",
                    "-keyout", str(key), "-out", str(certificate), "-days", "2", "-subj", "/CN=FAKE " + name,
                    "-addext", "subjectAltName=IP:127.0.0.1"], check=True, capture_output=True)
    os.chmod(key, 0o600)
    return key, certificate


def summary_answer(body):
    """The stand-in summariser answer for ``body``, built as the document-summary tests build theirs."""
    passages = document.source_passages(body)
    protected = distill.protected_ids(fidelity.prepare(body, compact=False))
    selected = next(ref for ref, text in passages.items()
                    if ref not in protected and text.startswith("Presenting Complaint"))
    return {"points": [{"text": passages[selected].strip(), "evidence_ids": [selected]}]}


def client_left(connection, seconds):
    """Waits up to ``seconds`` for the client to close ``connection`` (the fake's plain socket); True if it did."""
    deadline = time.monotonic() + seconds
    while time.monotonic() < deadline:
        readable, _, _ = select.select([connection], [], [], 0.05)
        if readable:
            try:
                if connection.recv(1, socket.MSG_PEEK) == b"":
                    return True
            except OSError:
                return True
    return False


class FakeOllama:
    """Answers the pre-screen (every sentence clinical), the review check (no issues) and the summariser."""

    def __init__(self, summary):
        self.paths, self.summary, self.digest = [], summary, DIGEST
        self.swap_after_chats = None   # a number: the served digest changes after that many chat answers (an `ollama pull`)
        # hold_seconds: the FIRST chat answers only after that long, unless its client (the gateway) leaves first, as a
        # real model stops generating when its client goes (recorded in hung_up).
        self.hold_seconds = None
        self.received, self.hung_up = threading.Event(), threading.Event()
        fake = self

        class Handler(BaseHTTPRequestHandler):
            def log_message(self, *_args):
                pass

            def answer(self, value):
                raw = json.dumps(value).encode("utf-8")
                self.send_response(200)
                self.send_header("Content-Type", "application/json")
                self.send_header("Content-Length", str(len(raw)))
                self.end_headers()
                self.wfile.write(raw)

            def do_GET(self):
                fake.paths.append(self.path)
                self.answer({"/api/tags": {"models": [{"name": MODEL, "digest": fake.digest}]},
                             "/api/version": {"version": "0.13.0"}}.get(self.path, {}))

            def do_POST(self):
                fake.paths.append(self.path)
                body = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
                if self.path == "/api/show":
                    self.answer({"details": {"family": "qwen"}})
                    return
                if fake.hold_seconds and not fake.received.is_set():
                    fake.received.set()
                    if client_left(self.connection, fake.hold_seconds):
                        fake.hung_up.set()
                        return
                required = body["format"].get("required")
                if required == CLASSIFIER:
                    sentences = json.loads(prescreen.unfence(body["messages"][1]["content"]))["sentences"]
                    content = {"sentences": [{"id": item["id"], "kind": "clinical"} for item in sentences]}
                else:
                    content = {"issues": []} if required == ["issues"] else fake.summary
                if fake.swap_after_chats is not None and fake.paths.count("/api/chat") >= fake.swap_after_chats:
                    fake.digest = "cd" * 32
                self.answer({"model": MODEL, "done": True, "done_reason": "stop", "prompt_eval_count": 900,
                             "eval_count": 50, "message": {"role": "assistant", "content": json.dumps(content)}})

        self.server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
        self.url = f"http://127.0.0.1:{self.server.server_address[1]}"
        threading.Thread(target=self.server.serve_forever, daemon=True).start()

    def close(self):
        self.server.shutdown()
        self.server.server_close()


class LocalModeTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.temporary = tempfile.TemporaryDirectory()
        cls.directory = Path(cls.temporary.name)
        cls.server_key, cls.server_certificate = make_certificate(cls.directory, "ai-machine")
        cls.client_key, cls.client_certificate = make_certificate(cls.directory, "carlos")
        cls.stranger_key, cls.stranger_certificate = make_certificate(cls.directory, "stranger")
        cls.other_key, _ = make_certificate(cls.directory, "other")
        cls.pin = local_mode.certificate_sha256(cls.client_certificate)

    @classmethod
    def tearDownClass(cls):
        cls.temporary.cleanup()

    def setUp(self):
        allowed = agent.SyntheticNotes()
        committed = next(body for fixture, _, body in allowed.notes
                         if fixture == "NHSSYN001" and "Presenting Complaint\n" in body and "Impression\n" in body)
        # A document that is NOT a committed synthetic note: the committed text plus one FAKE line. FAKE all the same.
        self.real_text = committed + "\n\n" + MARKER + " Telephone review arranged with the practice nurse.\n"
        self.assertFalse(any(self.real_text == body for _f, _d, body in allowed.notes))
        self.fake = FakeOllama(summary_answer(self.real_text))
        self.addCleanup(self.fake.close)

    def config(self, **changes):
        value = {"upstream": "ollama", "model": MODEL, "ollama_url": self.fake.url, "ollama_digest": DIGEST,
                 "seed": 7, "listen_address": "127.0.0.1", "port": 11500,
                 "tls_certificate": str(self.server_certificate), "tls_key": str(self.server_key),
                 "client_certificate": str(self.client_certificate), "client_certificate_sha256": self.pin}
        value.update(changes)
        return {key: item for key, item in value.items() if item is not None}

    def read(self, config):
        path = self.directory / ("config-" + uuid4().hex + ".json")
        agent.private_write(path, json.dumps(config))
        return agent.read_config(path)

    def gateway(self, config=None):
        config = config or self.read(self.config())
        transport = ollama_upstream.OllamaTransport(config["ollama_url"], MODEL, DIGEST, config["seed"])
        return agent.Gateway(config, transport=transport)

    def request(self, text, **changes):
        value = {"contract_version": 1, "request_id": str(uuid4()), "workflow": "single-document-summary",
                 "data_classification": "clinical-document", "instructions": document.PROMPT,
                 "output_schema": document.SCHEMA, "prescreen": "required",
                 "sources": [{"id": "document", "title": "Document", "text": text}]}
        value.update(changes)
        return value

    def chats(self):
        return [path for path in self.fake.paths if path == "/api/chat"]

    # --- config ---------------------------------------------------------------------------------------------------

    def test_an_openrouter_config_loads_unchanged_and_refuses_every_local_field(self):
        base = dict(agent.DEFAULTS, api_key="test-key-never-a-real-secret")
        self.assertEqual(base, self.read(base))
        self.assertEqual(base, self.read(dict(base, upstream="openrouter")))
        for field, value in (("tls_certificate", str(self.server_certificate)), ("tls_key", str(self.server_key)),
                             ("listen_address", "10.1.2.3"), ("ollama_digest", DIGEST),
                             ("client_certificate_sha256", self.pin), ("ollama_url", self.fake.url)):
            with self.subTest(field=field), self.assertRaises(ValueError):
                self.read(dict(base, **{field: value}))
        with self.assertRaises(ValueError):
            self.read(dict(base, upstream="ollama-cloud"))

    def test_a_local_config_loads_with_the_local_provider_and_the_pre_screen_on(self):
        config = self.read(self.config())
        self.assertEqual(("ollama", "ollama-local", True), (config["upstream"], config["provider"], config["prescreen"]))
        self.assertNotIn("api_key", config)

    def test_a_local_config_refuses_a_key_a_missing_setting_and_a_malformed_value(self):
        cases = {"an OpenRouter key": self.config(api_key="test-key-never-a-real-secret"),
                 "the pre-screen off": self.config(prescreen=False),
                 "a short digest": self.config(ollama_digest="c" * 63),
                 "an upper-case digest": self.config(ollama_digest="C" * 64),
                 "a cloud model": self.config(model="qwen3.5:35b-cloud"),
                 "a provider": self.config(provider="siliconflow"),
                 "an unknown field": self.config(real_text=True),
                 "a relative key path": self.config(tls_key="ai-machine.key"),
                 "a wrong client pin": self.config(client_certificate_sha256="d" * 64),
                 "a key for another certificate": self.config(tls_key=str(self.other_key))}
        for field in ("ollama_digest", "tls_certificate", "tls_key", "client_certificate_sha256", "listen_address",
                      "client_certificate", "seed"):
            cases["no " + field] = self.config(**{field: None})
        for url in ("http://localhost:11434", "http://10.0.0.5:11434", "https://127.0.0.1:11434",
                    "http://user:pw@127.0.0.1:11434", "http://127.0.0.1:11434/v1"):
            cases["ollama_url " + url] = self.config(ollama_url=url)
        for name, config in cases.items():
            with self.subTest(case=name), self.assertRaises(ValueError):
                self.read(config)

    def test_a_key_file_readable_by_others_is_refused(self):
        os.chmod(self.server_key, 0o644)
        try:
            with self.assertRaisesRegex(local_mode.ConfigError, "chmod 600"):
                self.read(self.config())
        finally:
            os.chmod(self.server_key, 0o600)

    def test_the_listen_address_must_be_a_private_or_loopback_ip_literal(self):
        for address in ("10.1.2.3", "172.16.0.5", "172.31.255.1", "192.168.1.20", "fd12::5", "127.0.0.1", "::1"):
            with self.subTest(address=address):
                self.assertEqual(address, local_mode.listen_address(address))
        for address in ("172.32.0.1", "8.8.8.8", "0.0.0.0", "::", "169.254.1.1", "fe80::1", "100.64.0.1",
                        "100.127.0.1", "224.0.0.1", "::ffff:10.0.0.1", "2001:4860::8888", "ai.clinic.lan", "", None):
            with self.subTest(address=address), self.assertRaises(local_mode.ConfigError):
                local_mode.listen_address(address)

    def test_config_messages_never_carry_a_path_or_a_value(self):
        secret_path = str(self.directory / "secret-dir-name" / "k.key")
        with self.assertRaises(local_mode.ConfigError) as refused:
            self.read(self.config(tls_key=secret_path, ollama_digest="Z" * 64))
        self.assertNotIn("secret-dir-name", str(refused.exception))
        self.assertNotIn("Z" * 8, str(refused.exception))

    # --- the mutual-TLS listener -------------------------------------------------------------------------------------

    def serve(self, handler, config=None, **attributes):
        config = config or self.read(self.config())
        server = local_mode.MutualTLSServer(dict(config, port=0), handler)
        for name, value in attributes.items():
            setattr(server, name, value)
        thread = threading.Thread(target=server.serve_forever, daemon=True)
        thread.start()

        def stop():
            server.shutdown()
            thread.join()
            server.server_close()
        self.addCleanup(stop)
        return server.server_address[1]

    def client_context(self, key=None, certificate=None, maximum=None):
        context = ssl.create_default_context(cafile=str(self.server_certificate))
        if maximum:
            context.maximum_version = maximum
        if certificate:
            context.load_cert_chain(str(certificate), str(key))
        return context

    def counting_handler(self):
        seen = []

        class Handler(BaseHTTPRequestHandler):
            def log_message(self, *_args):
                pass

            def do_GET(self):
                seen.append(self.path)
                self.send_response(200)
                self.send_header("Content-Length", "2")
                self.end_headers()
                self.wfile.write(b"ok")
        return Handler, seen

    def get(self, port, context):
        connection = http.client.HTTPSConnection("127.0.0.1", port, context=context, timeout=10)
        try:
            connection.request("GET", "/health")
            version = connection.sock.version()  # Before the read: the HTTP/1.0 answer closes the socket.
            response = connection.getresponse()
            return response.status, response.read(), version
        finally:
            connection.close()

    def assertRefused(self, port, context):
        with self.assertRaises((ssl.SSLError, OSError, http.client.HTTPException)):
            self.get(port, context)

    def test_the_pinned_carlos_certificate_is_served_over_tls_1_3(self):
        handler, seen = self.counting_handler()
        port = self.serve(handler)
        status, body, version = self.get(port, self.client_context(self.client_key, self.client_certificate))
        self.assertEqual((200, b"ok", "TLSv1.3"), (status, body, version))
        self.assertEqual(["/health"], seen)

    def test_no_certificate_a_strangers_certificate_and_tls_1_2_are_refused_before_any_request(self):
        handler, seen = self.counting_handler()
        port = self.serve(handler)
        self.assertRefused(port, self.client_context())
        self.assertRefused(port, self.client_context(self.stranger_key, self.stranger_certificate))
        self.assertRefused(port, self.client_context(self.client_key, self.client_certificate,
                                                     maximum=ssl.TLSVersion.TLSv1_2))
        self.assertEqual([], seen)

    def test_a_certificate_that_passes_the_handshake_but_not_the_pin_is_closed_unread(self):
        handler, seen = self.counting_handler()
        port = self.serve(handler, client_pin="0" * 64)  # The trusted certificate, but another pin: the pin decides.
        self.assertRefused(port, self.client_context(self.client_key, self.client_certificate))
        self.assertEqual([], seen)

    def test_plain_http_to_the_tls_port_is_never_read_as_a_request(self):
        handler, seen = self.counting_handler()
        port = self.serve(handler)
        with socket.create_connection(("127.0.0.1", port), timeout=10) as raw:
            raw.sendall(b"GET /health HTTP/1.0\r\n\r\n")
            try:
                answer = raw.recv(4096)
            except OSError:
                answer = b""
        self.assertNotIn(b"HTTP/1", answer)
        self.assertEqual([], seen)

    def test_a_client_trickling_its_handshake_is_cut_off_at_the_total_deadline(self):
        handler, seen = self.counting_handler()
        port = self.serve(handler)
        with mock.patch.object(local_mode, "HANDSHAKE_SECONDS", 1.5):
            started = time.monotonic()
            with socket.create_connection(("127.0.0.1", port), timeout=10) as raw:
                closed = False
                # One byte every 0.5 s: each read is well inside the per-read timeout, the whole is not.
                for byte in b"\x16\x03\x01\x02\x00\x01\x00\x01\xfc\x03\x03" * 4:
                    try:
                        raw.sendall(bytes([byte]))
                        time.sleep(0.5)
                    except OSError:
                        closed = True
                        break
                if not closed:
                    raw.settimeout(2)
                    try:
                        closed = raw.recv(1) == b""
                    except OSError:
                        closed = True
            elapsed = time.monotonic() - started
        self.assertTrue(closed)
        self.assertLess(elapsed, 6)   # cut off near 1.5 s, not after the 22 bytes' 11 s
        self.assertEqual([], seen)

    def test_connections_over_the_cap_are_closed_and_the_slots_come_back(self):
        handler, seen = self.counting_handler()
        with mock.patch.object(local_mode, "MAX_CONNECTIONS", 2), mock.patch.object(local_mode, "HANDSHAKE_SECONDS", 5):
            port = self.serve(handler)
            idle = [socket.create_connection(("127.0.0.1", port), timeout=10) for _ in range(2)]
            time.sleep(0.3)   # both accepted and holding a slot (silent: no ClientHello)
            with socket.create_connection(("127.0.0.1", port), timeout=5) as third:
                try:
                    over = third.recv(1) == b""
                except OSError:
                    over = True
            self.assertTrue(over)
            for raw in idle:
                raw.close()
            time.sleep(0.3)
            status, body, _ = self.get(port, self.client_context(self.client_key, self.client_certificate))
        self.assertEqual((200, b"ok"), (status, body))
        self.assertEqual(["/health"], seen)

    # --- /health and the real-text permission ------------------------------------------------------------------------

    def test_health_reports_the_local_mode_model_digest_and_permission_over_mutual_tls(self):
        gateway = self.gateway()
        port = self.serve(agent.handler_for(gateway))
        status, body, _ = self.get(port, self.client_context(self.client_key, self.client_certificate))
        health = json.loads(body)
        self.assertEqual(200, status)
        self.assertEqual({"service": "carlos-clinic-ai-gateway", "mode": "local", "upstream": "ollama-local",
                          "model": MODEL, "digest": DIGEST, "ollama_version": "0.13.0", "num_ctx": 32768,
                          "prescreen": True, "prescreen_fence": False, "real_text_permitted": True},
                         {key: value for key, value in health.items() if key != "code_sha256"})
        self.assertRegex(health["code_sha256"], "^[0-9a-f]{64}$")
        self.assertEqual([], self.chats())

    def test_health_reports_the_fence_setting_the_gateway_runs(self):
        # The fence changes the answers, and the private config is outside code_sha256: the freeze can only pin the setting
        # the pilot runs if /health says which one it is. Absent means the default, off.
        for fence, expected in ((None, False), (False, False), (True, True)):
            gateway = self.gateway(self.read(self.config(prescreen_fence=fence)))
            self.assertIs(expected, local_mode.health(gateway)["prescreen_fence"], fence)
        # Only a real boolean is accepted, so "false" can never be read as on (or reported as off).
        with self.assertRaises(ValueError):
            self.read(self.config(prescreen_fence="false"))

    def test_code_identity_covers_every_resource_the_gateway_reads(self):
        # A copy of the resources, so no file of the repository is changed: editing any one of the five the gateway
        # reads (document route, chart routes, synthetic allow-list corpus) changes the identity.
        names = ("document-summary-prompt.txt", "document-summary-schema.json", "chart-update-prompt.txt",
                 "chart-update-schema.json", "nhs-generation-fixtures.json")
        with tempfile.TemporaryDirectory() as temporary:
            copy_dir = Path(temporary)
            for name in names:
                (copy_dir / name).write_bytes((local_mode.RESOURCES / name).read_bytes())
            # code_identity is cached for the process; __wrapped__ is the uncached computation.
            identity = local_mode.code_identity.__wrapped__
            with patch.object(local_mode, "RESOURCES", copy_dir):
                original = identity()
                for name in names:
                    saved = (copy_dir / name).read_bytes()
                    (copy_dir / name).write_bytes(saved + b" ")
                    self.assertNotEqual(original, identity(), name)
                    (copy_dir / name).write_bytes(saved)
                self.assertEqual(original, identity())

    def test_real_text_is_summarised_end_to_end_through_the_local_model_with_the_pre_screen_proved(self):
        gateway = self.gateway()
        self.assertTrue(gateway.real_text_permitted)
        port = self.serve(agent.handler_for(gateway))
        output, error = io.StringIO(), io.StringIO()
        with contextlib.redirect_stdout(output), contextlib.redirect_stderr(error):
            connection = http.client.HTTPSConnection(
                "127.0.0.1", port, context=self.client_context(self.client_key, self.client_certificate), timeout=60)
            raw = json.dumps(self.request(self.real_text)).encode("utf-8")
            connection.request("POST", document.PATH, raw, {"Content-Type": "application/json"})
            response = connection.getresponse()
            status, answer = response.status, json.loads(response.read())
            connection.close()
        self.assertEqual(200, status, answer)
        self.assertEqual("completed", answer["status"])
        self.assertGreaterEqual(answer["prescreen"]["calls"], 1)
        self.assertEqual(0, answer["prescreen"]["flagged"])
        self.assertTrue(self.chats())
        self.assertTrue(set(self.fake.paths) <= {"/api/tags", "/api/show", "/api/version", "/api/chat"})
        # The document's text reaches no log line of the gateway.
        self.assertNotIn(MARKER, output.getvalue() + error.getvalue())

    def test_a_model_swapped_after_start_up_refuses_the_document_before_any_model_call(self):
        gateway = self.gateway()
        self.fake.digest = "cd" * 32   # `ollama pull` of the same tag while the gateway runs
        with self.assertRaises(ollama_upstream.LocalUpstreamError):
            gateway.run_document(self.request(self.real_text))
        self.assertEqual([], self.chats())
        self.fake.digest = DIGEST
        self.assertEqual("completed", gateway.run_document(self.request(self.real_text))["status"])

    def test_a_model_swapped_during_a_document_discards_the_answer(self):
        gateway = self.gateway()
        self.fake.swap_after_chats = 1
        with self.assertRaises(ollama_upstream.LocalUpstreamError):
            gateway.run_document(self.request(self.real_text))
        self.assertTrue(self.chats())

    def test_a_swapped_model_answers_502_over_the_listener(self):
        gateway = self.gateway()
        port = self.serve(agent.handler_for(gateway))
        self.fake.digest = "cd" * 32
        output = io.StringIO()
        with contextlib.redirect_stdout(output):
            connection = http.client.HTTPSConnection(
                "127.0.0.1", port, context=self.client_context(self.client_key, self.client_certificate), timeout=60)
            connection.request("POST", document.PATH, json.dumps(self.request(self.real_text)).encode("utf-8"),
                               {"Content-Type": "application/json"})
            response = connection.getresponse()
            status = response.status
            response.read()
            connection.close()
        self.assertEqual(502, status)
        self.assertEqual([], self.chats())
        self.assertNotIn(MARKER, output.getvalue())

    def listener(self, handler):
        """A local-mode listener for ``handler``, returned with its port (the slot counter is read off the server)."""
        server = local_mode.MutualTLSServer(dict(self.read(self.config()), port=0), handler)
        thread = threading.Thread(target=server.serve_forever, daemon=True)
        thread.start()

        def stop():
            server.shutdown()
            thread.join()
            server.server_close()
        self.addCleanup(stop)
        return server, server.server_address[1]

    def post(self, port, text):
        connection = http.client.HTTPSConnection(
            "127.0.0.1", port, context=self.client_context(self.client_key, self.client_certificate), timeout=60)
        connection.request("POST", document.PATH, json.dumps(self.request(text)).encode("utf-8"),
                           {"Content-Type": "application/json"})
        return connection

    def test_carlos_leaving_mid_call_stops_the_model_and_frees_the_slot(self):
        # CARLOS gave the request up (its deadline, or a user who cancelled; #6503) while the local model worked: the
        # model call is shut, so the model stops, nothing is answered, and the connection's slot comes back.
        server, port = self.listener(agent.handler_for(self.gateway()))
        self.fake.hold_seconds = 30
        printed, errors = io.StringIO(), io.StringIO()
        with contextlib.redirect_stdout(printed), contextlib.redirect_stderr(errors):
            connection = self.post(port, self.real_text)
            self.assertTrue(self.fake.received.wait(10))
            started = time.monotonic()
            connection.close()   # A plain TCP close, as a JVM gives up on a socket: no TLS close_notify.
            self.assertTrue(self.fake.hung_up.wait(5))
            self.assertLess(time.monotonic() - started, 5)   # The poll interval, not the 30 s hold.
            deadline = time.monotonic() + 5
            while server.slots._value != local_mode.MAX_CONNECTIONS and time.monotonic() < deadline:
                time.sleep(0.05)
            self.assertEqual(local_mode.MAX_CONNECTIONS, server.slots._value)
            deadline = time.monotonic() + 5
            while ollama_upstream.STOPPED not in printed.getvalue() and time.monotonic() < deadline:
                time.sleep(0.05)
        self.assertIn(ollama_upstream.STOPPED + "; nothing answered", printed.getvalue())
        self.assertEqual(["/api/chat"], self.chats())   # Nothing after the stopped call.
        self.assertEqual("", errors.getvalue())          # No traceback from writing to a closed connection.
        self.assertNotIn(MARKER, printed.getvalue())
        self.assertEqual(200, self.get(port, self.client_context(self.client_key, self.client_certificate))[0])

    def test_a_carlos_that_waits_for_a_slow_model_gets_its_answer(self):
        # The watch only stops a request whose client left: one that waits past several polls is answered as before.
        _server, port = self.listener(agent.handler_for(self.gateway()))
        self.fake.hold_seconds = 3 * local_mode.CLIENT_POLL_SECONDS + 0.5
        with contextlib.redirect_stdout(io.StringIO()) as printed:
            connection = self.post(port, self.real_text)
            response = connection.getresponse()
            body = json.loads(response.read())
            connection.close()
        self.assertEqual(200, response.status, body)
        self.assertEqual("completed", body["status"])
        self.assertTrue(self.fake.received.is_set())
        self.assertFalse(self.fake.hung_up.is_set())
        self.assertNotIn(ollama_upstream.STOPPED, printed.getvalue())

    def test_client_closed_reads_open_closed_and_reset_tls_connections(self):
        # The watch's own check, on real mutual-TLS sockets: open (nothing sent), closed (no close_notify), and reset.
        accepted, release = [], threading.Event()

        def hold(connection, _address, _server):
            # Stands in for the handler: keeps the pinned TLS connection open while the test reads it.
            accepted.append(connection)
            release.wait(10)

        _server, port = self.listener(hold)
        self.addCleanup(release.set)
        for how in ("open", "closed", "reset"):
            with self.subTest(how=how):
                accepted.clear()
                raw = socket.create_connection(("127.0.0.1", port), timeout=10)
                client = self.client_context(self.client_key, self.client_certificate).wrap_socket(
                    raw, server_hostname="127.0.0.1")
                deadline = time.monotonic() + 5
                while not accepted and time.monotonic() < deadline:
                    time.sleep(0.02)
                server_side = accepted[0]
                if how == "closed":
                    client.close()
                elif how == "reset":   # SO_LINGER 0: the close sends a TCP reset.
                    client.setsockopt(socket.SOL_SOCKET, socket.SO_LINGER, struct.pack("ii", 1, 0))
                    client.close()
                time.sleep(0.2)
                self.assertEqual(how != "open", local_mode.client_closed(server_side))
                self.assertEqual(how != "open", local_mode.client_closed(server_side))  # Asking again changes nothing.
                if how == "open":
                    client.close()

    def test_health_reports_the_live_digest_and_withdraws_the_permission_when_the_model_changes(self):
        gateway = self.gateway()
        self.assertEqual((DIGEST, True), (local_mode.health(gateway)["digest"], local_mode.health(gateway)["real_text_permitted"]))
        for broken in ("swapped", "gone", "unreachable"):
            if broken == "swapped":
                self.fake.digest = "cd" * 32
            elif broken == "gone":   # the configured model is no longer on the server
                self.fake.digest = DIGEST
                gateway.transport.model, model = "other:1b", gateway.transport.model
            else:
                gateway.transport.base, base = "http://127.0.0.1:9", gateway.transport.base
            report = local_mode.health(gateway)
            self.assertEqual((None, None, False), (report["digest"], report["ollama_version"], report["real_text_permitted"]),
                             broken)
            if broken == "gone":
                gateway.transport.model = model
            if broken == "unreachable":
                gateway.transport.base = base
        self.fake.digest = DIGEST
        self.assertTrue(local_mode.health(gateway)["real_text_permitted"])

    def test_the_openrouter_gateway_refuses_the_same_text_with_no_upstream_call(self):
        # THE hard rule: a gateway in OpenRouter mode never accepts non-synthetic text, whatever the request says.
        calls = []
        config = dict(agent.DEFAULTS, api_key="test-key-never-a-real-secret")
        gateway = agent.Gateway(config, transport=lambda *args: calls.append(args))
        self.assertFalse(gateway.real_text_permitted)
        for request in (self.request(self.real_text), self.request(self.real_text, prescreen=None)):
            request = {key: value for key, value in request.items() if value is not None}
            with self.subTest(prescreen="prescreen" in request), \
                    self.assertRaisesRegex(ValueError, "complete committed synthetic note"):
                gateway.run_document(request)
        self.assertEqual([], calls)

    def test_no_request_field_grants_the_permission_in_either_mode(self):
        openrouter = agent.Gateway(dict(agent.DEFAULTS, api_key="test-key-never-a-real-secret"),
                                   transport=lambda *_: self.fail("network"))
        for gateway in (self.gateway(), openrouter):
            for extra in ({"real_text": True}, {"mode": "local"}, {"real_text_permitted": True}):
                with self.subTest(extra=extra), self.assertRaisesRegex(ValueError, "Invalid document request fields"):
                    gateway.run_document(self.request(self.real_text, **extra))
        self.assertEqual([], self.chats())

    def test_the_permission_needs_a_verified_transport_for_the_configured_model(self):
        config = self.read(self.config())
        unverified = ollama_upstream.OllamaTransport(self.fake.url, MODEL, DIGEST, 7, verify=False)
        for transport in (agent.api_request, unverified, lambda *_: None):
            with self.subTest(transport=transport):
                self.assertFalse(agent.Gateway(config, transport=transport).real_text_permitted)
        self.assertFalse(agent.Gateway(dict(config, upstream="openrouter"),
                                       transport=self.gateway().transport).real_text_permitted)
        self.assertFalse(agent.Gateway(dict(config, ollama_digest="e" * 64),
                                       transport=self.gateway().transport).real_text_permitted)

    def test_the_chart_routes_keep_the_synthetic_check_in_local_mode(self):
        gateway = self.gateway()
        chart = {"contract_version": 1, "request_id": str(uuid4()), "workflow": "chart-update-proposals",
                 "data_classification": "clinical-document", "instructions": chart_updates.PROMPT,
                 "output_schema": chart_updates.SCHEMA,
                 "sources": [{"id": "document", "title": "Document", "text": self.real_text}]}
        with self.assertRaises(ValueError):
            gateway.run_chart_updates(chart)
        overview = {"contract_version": 1, "request_id": str(uuid4()), "workflow": "patient-overview",
                    "data_classification": "verified-synthetic", "instructions": gateway.prompt,
                    "output_schema": gateway.schema,
                    "sources": [{"id": "note-611", "patient_id": "demographic-3001",
                                 "title": "Signed encounter note (note-611)", "date": "2026-01-01",
                                 "text": self.real_text}]}
        with self.assertRaises(ValueError):
            gateway.run(overview)
        self.assertEqual([], self.chats())

    def test_the_openrouter_transport_refuses_a_local_config_before_building_a_request(self):
        with patch.object(agent, "build_opener", side_effect=AssertionError("network")) as opener:
            for endpoint in ("key", "chat/completions"):
                with self.subTest(endpoint=endpoint), self.assertRaisesRegex(ValueError, "never calls OpenRouter"):
                    agent.api_request(dict(self.read(self.config()), api_key="x" * 20), endpoint, {})
        opener.assert_not_called()

    # --- start-up -----------------------------------------------------------------------------------------------------

    def run_main(self, config, command="serve"):
        path = self.directory / ("main-" + uuid4().hex + ".json")
        agent.private_write(path, json.dumps(config))
        error = io.StringIO()
        with patch.object(sys, "argv", ["openrouter_agent.py", command, "--config", str(path)]), \
                patch.object(local_mode.MutualTLSServer, "serve_forever",
                             side_effect=AssertionError("a listener opened")), \
                contextlib.redirect_stderr(error), self.assertRaises(SystemExit) as exited:
            agent.main()
        return exited.exception.code, error.getvalue()

    def test_a_model_that_is_not_the_frozen_local_one_stops_start_up_before_any_listener(self):
        self.fake.digest = "f" * 64
        code, message = self.run_main(self.config())
        self.assertEqual(1, code)
        self.assertIn("digest differs", message)
        self.assertEqual([], self.chats())

    def test_check_verifies_the_model_and_sends_no_document(self):
        output = io.StringIO()
        path = self.directory / "check.json"
        agent.private_write(path, json.dumps(self.config()))
        with patch.object(sys, "argv", ["openrouter_agent.py", "check", "--config", str(path)]), \
                contextlib.redirect_stdout(output):
            agent.main()
        self.assertIn("Local model verified", output.getvalue())
        self.assertEqual([], self.chats())

    def test_a_bad_local_config_names_the_setting_not_the_generic_message(self):
        code, message = self.run_main(self.config(listen_address="8.8.8.8"))
        self.assertEqual(1, code)
        self.assertIn("listen_address must be a private clinic address", message)


if __name__ == "__main__":
    unittest.main()
