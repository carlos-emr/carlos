# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""The loopback Ollama transport, against a fake Ollama on 127.0.0.1. FAKE text only; no real model."""
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
from pathlib import Path
import select
import socket
import sys
import threading
import time
import unittest
from unittest.mock import patch

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))
import ollama_upstream as local
import openrouter_agent as agent

MODEL = "qwen3.5:35b"
DIGEST = "a" * 64
SCHEMA = {"type": "object", "additionalProperties": False, "required": ["points"],
          "properties": {"points": {"type": "array", "items": {"type": "string"}}}}


def payload(**changes):
    value = {"model": "ignored/hosted-name", "stream": False, "temperature": 0, "max_tokens": 4096,
             "reasoning": {"enabled": False}, "provider": {"only": ["x"], "allow_fallbacks": False},
             "messages": [{"role": "system", "content": "FAKE system prompt."},
                          {"role": "user", "content": "FAKE document text."}],
             "response_format": {"type": "json_schema", "json_schema": {"name": "t", "strict": True, "schema": SCHEMA}}}
    value.update(changes)
    return value


HOLD_SECONDS = 10


def client_left(connection, received, seconds=HOLD_SECONDS):
    """Signals ``received``, then waits up to ``seconds`` for the client to close ``connection`` (a plain socket)."""
    received.set()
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
    def __init__(self):
        self.requests = []
        self.tags = {"models": [{"name": MODEL, "model": MODEL, "digest": DIGEST}]}
        self.show = {"details": {"family": "qwen"}}
        self.chat = {"model": MODEL, "done": True, "done_reason": "stop", "prompt_eval_count": 1200,
                     "eval_count": 40, "message": {"role": "assistant", "content": json.dumps({"points": ["FAKE point."]})}}
        self.redirect = False
        # hold: /api/chat answers only after HOLD_SECONDS, unless its client leaves first (recorded in hung_up), as a
        # real model would stop generating.
        self.hold = False
        self.received, self.hung_up = threading.Event(), threading.Event()
        fake = self

        class Handler(BaseHTTPRequestHandler):
            def log_message(self, *args):
                pass

            def answer(self, value):
                if fake.redirect:
                    self.send_response(302)
                    self.send_header("Location", "http://192.0.2.1/api/chat")
                    self.end_headers()
                    return
                raw = json.dumps(value).encode("utf-8")
                self.send_response(200)
                self.send_header("Content-Type", "application/json")
                self.send_header("Content-Length", str(len(raw)))
                self.end_headers()
                self.wfile.write(raw)

            def do_GET(self):
                fake.requests.append(("GET", self.path, None))
                self.answer({"/api/tags": fake.tags, "/api/version": {"version": "0.13.0"}}.get(self.path, {}))

            def do_POST(self):
                body = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
                fake.requests.append(("POST", self.path, body))
                if fake.hold and self.path == "/api/chat" and client_left(self.connection, fake.received):
                    fake.hung_up.set()
                    return
                self.answer(fake.show if self.path == "/api/show" else fake.chat)

        self.server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
        self.url = f"http://127.0.0.1:{self.server.server_address[1]}"
        threading.Thread(target=self.server.serve_forever, daemon=True).start()

    def close(self):
        self.server.shutdown()
        self.server.server_close()


class OllamaUpstreamTest(unittest.TestCase):
    def setUp(self):
        self.fake = FakeOllama()
        self.addCleanup(self.fake.close)
        self.config = {"model": MODEL, "timeout_seconds": 10}

    def transport(self):
        return local.OllamaTransport(self.fake.url, MODEL, DIGEST, seed=7)

    def test_maps_a_strict_schema_payload_to_native_chat_with_thinking_off_and_the_full_context(self):
        result = self.transport()(self.config, "chat/completions", payload())
        method, path, body = self.fake.requests[-1]
        self.assertEqual(("POST", "/api/chat"), (method, path))
        self.assertEqual(MODEL, body["model"])
        self.assertIs(False, body["think"])
        self.assertIs(False, body["stream"])
        self.assertEqual(SCHEMA, body["format"])
        self.assertEqual({"temperature": 0, "seed": 7, "num_predict": 4096, "num_ctx": 32768}, body["options"])
        self.assertNotIn("provider", body)
        self.assertNotIn("reasoning", body)
        self.assertEqual("ollama-local", result["provider"])
        self.assertEqual(MODEL, result["model"])
        self.assertEqual("stop", result["choices"][0]["finish_reason"])
        self.assertEqual({"points": ["FAKE point."]}, json.loads(result["choices"][0]["message"]["content"]))

    def test_checks_the_model_before_any_call(self):
        self.transport()
        self.assertEqual(["/api/tags", "/api/show", "/api/version"], [path for _m, path, _b in self.fake.requests])

    def test_gateway_complete_accepts_the_local_answer_unchanged(self):
        config = dict(agent.DEFAULTS, api_key="test-key-never-a-real-secret", model=MODEL, cache_seconds=0)
        gateway = agent.Gateway(config, transport=self.transport())
        self.assertEqual({"points": ["FAKE point."]}, gateway.complete(payload()))

    def test_reports_an_output_limit_as_length_so_the_gateway_refuses_the_draft(self):
        self.fake.chat = dict(self.fake.chat, done_reason="length")
        result = self.transport()(self.config, "chat/completions", payload())
        self.assertEqual("length", result["choices"][0]["finish_reason"])

    def test_refuses_an_answer_whose_prompt_may_have_been_cut(self):
        self.fake.chat = dict(self.fake.chat, prompt_eval_count=32768 - 4096)
        with self.assertRaisesRegex(local.LocalUpstreamError, "context"):
            self.transport()(self.config, "chat/completions", payload())

    def test_counts_a_system_prompt_the_cache_may_have_left_out_of_the_prompt_count(self):
        # A long system prompt reused from Ollama's cache is not in prompt_eval_count; at a count just under the
        # old limit the whole prompt may not fit, and the answer is refused. Without that prompt, it is accepted.
        system = "FAKE system prompt line.\n" * 200
        limit = 32768 - 4096
        bound = len(system.encode("utf-8")) + local.TEMPLATE_TOKENS_PER_MESSAGE
        long_system = payload(messages=[{"role": "system", "content": system},
                                        {"role": "user", "content": "FAKE document text."}])
        transport = self.transport()
        self.fake.chat = dict(self.fake.chat, prompt_eval_count=limit - 1)
        with self.assertRaisesRegex(local.LocalUpstreamError, "context"):
            transport(self.config, "chat/completions", long_system)
        self.fake.chat = dict(self.fake.chat, prompt_eval_count=limit - bound)
        with self.assertRaisesRegex(local.LocalUpstreamError, "context"):
            transport(self.config, "chat/completions", long_system)
        self.fake.chat = dict(self.fake.chat, prompt_eval_count=limit - bound - 1)
        self.assertEqual("stop", transport(self.config, "chat/completions", long_system)["choices"][0]["finish_reason"])
        only_document = payload(messages=[{"role": "user", "content": "FAKE document text."}])
        self.fake.chat = dict(self.fake.chat, prompt_eval_count=limit - 1)
        self.assertEqual("stop", transport(self.config, "chat/completions", only_document)["choices"][0]["finish_reason"])

    def test_refuses_an_answer_without_a_prompt_count(self):
        chat = dict(self.fake.chat)
        del chat["prompt_eval_count"]
        self.fake.chat = chat
        with self.assertRaises(local.LocalUpstreamError):
            self.transport()(self.config, "chat/completions", payload())

    def test_refuses_an_unexpected_stop_or_another_model(self):
        transport = self.transport()
        self.fake.chat = dict(self.fake.chat, done_reason="load")
        with self.assertRaises(local.LocalUpstreamError):
            transport(self.config, "chat/completions", payload())
        self.fake.chat = dict(self.fake.chat, done_reason="stop", model="other:1b")
        with self.assertRaises(local.LocalUpstreamError):
            transport(self.config, "chat/completions", payload())

    def test_refuses_anything_but_a_loopback_ip_literal(self):
        for url in ("http://localhost:11434", "http://10.0.0.5:11434", "https://127.0.0.1:11434", "http://127.0.0.1",
                    "http://user:pw@127.0.0.1:11434", "http://127.0.0.1:11434/v1", "http://127.0.0.1:11434?x=1",
                    "http://ollama.com:443", "http://0.0.0.0:11434", None):
            with self.subTest(url=url), self.assertRaises(ValueError):
                local.loopback_base(url)
        self.assertEqual("http://127.0.0.1:11434", local.loopback_base("http://127.0.0.1:11434/"))
        self.assertEqual("http://[::1]:11434", local.loopback_base("http://[::1]:11434"))

    def test_refuses_an_unlisted_model_a_wrong_digest_a_cloud_model_and_a_remote_one(self):
        self.fake.tags = {"models": []}
        with self.assertRaisesRegex(local.LocalUpstreamError, "not on the local"):
            self.transport()
        self.fake.tags = {"models": [{"name": MODEL, "digest": "b" * 64}]}
        with self.assertRaisesRegex(local.LocalUpstreamError, "digest"):
            self.transport()
        with self.assertRaisesRegex(local.LocalUpstreamError, "cloud"):
            local.OllamaTransport(self.fake.url, "gpt-oss:120b-cloud", DIGEST, seed=7)
        self.fake.tags = {"models": [{"name": MODEL, "digest": DIGEST}]}
        self.fake.show = {"remote_host": "https://ollama.com:443", "remote_model": "qwen3.5"}
        with self.assertRaisesRegex(local.LocalUpstreamError, "remotely"):
            self.transport()

    def test_never_follows_a_redirect(self):
        transport = self.transport()
        self.fake.redirect = True
        with self.assertRaisesRegex(local.LocalUpstreamError, "HTTP 302"):
            transport(self.config, "chat/completions", payload())

    def test_refuses_payloads_it_cannot_carry_faithfully(self):
        transport = self.transport()
        for bad in (payload(stream=True), payload(response_format={"type": "json_object"}), payload(response_format=None),
                    payload(max_tokens=0), payload(messages=[{"role": "tool", "content": "x"}]), payload(temperature="0")):
            with self.subTest(bad=bad), self.assertRaises(ValueError):
                transport(self.config, "chat/completions", bad)
        with self.assertRaises(ValueError):
            transport(dict(self.config, model="other:1b"), "chat/completions", payload())
        with self.assertRaises(ValueError):
            transport(self.config, "key", None)

    def test_refuses_an_invalid_digest_seed_or_model_name_before_any_call(self):
        for args in ((MODEL, "A" * 64, 7), (MODEL, "a" * 63, 7), (MODEL, DIGEST, -1), (MODEL, DIGEST, True), ("bad name", DIGEST, 7)):
            with self.subTest(args=args), self.assertRaises(ValueError):
                local.OllamaTransport(self.fake.url, *args)
        self.assertEqual([], self.fake.requests)

    def test_a_fired_switch_stops_the_model_call_and_the_model_sees_its_client_leave(self):
        # CARLOS gave the request up while the model was generating: the call is shut, so the model stops, and the
        # call ends with an error, never a partial answer.
        transport, cancel, outcome = self.transport(), local.Cancel(), {}
        self.fake.hold = True

        def call():
            with local.cancel_scope(cancel):
                try:
                    outcome["answer"] = transport(self.config, "chat/completions", payload())
                except local.LocalUpstreamError as error:
                    outcome["error"] = str(error)

        caller = threading.Thread(target=call)
        caller.start()
        self.assertTrue(self.fake.received.wait(5))
        started = time.monotonic()
        cancel.fire()
        caller.join(5)
        self.assertFalse(caller.is_alive())
        self.assertTrue(self.fake.hung_up.wait(5))
        self.assertLess(time.monotonic() - started, 5)   # Not the hold, not the call's own timeout.
        self.assertEqual({"error": local.STOPPED}, outcome)
        self.assertEqual(set(), cancel._open)

    def test_a_call_after_the_switch_fired_is_refused_before_any_request(self):
        transport, cancel = self.transport(), local.Cancel()
        before = len(self.fake.requests)
        cancel.fire()
        with local.cancel_scope(cancel), self.assertRaisesRegex(local.LocalUpstreamError, local.STOPPED):
            transport(self.config, "chat/completions", payload())
        self.assertEqual(before, len(self.fake.requests))

    def test_an_unfired_switch_changes_nothing_and_keeps_no_socket(self):
        transport, cancel = self.transport(), local.Cancel()
        with local.cancel_scope(cancel):
            result = transport(self.config, "chat/completions", payload())
        self.assertEqual({"points": ["FAKE point."]}, json.loads(result["choices"][0]["message"]["content"]))
        self.assertEqual(set(), cancel._open)
        self.assertFalse(cancel.fired)
        # Outside the block the request's switch is gone: a later call on this thread is not tied to it.
        cancel.fire()
        transport(self.config, "chat/completions", payload())

    def test_the_switch_keeps_the_no_proxy_and_no_redirect_rules(self):
        transport, cancel = self.transport(), local.Cancel()
        self.fake.redirect = True
        with local.cancel_scope(cancel), self.assertRaisesRegex(local.LocalUpstreamError, "HTTP 302"):
            transport(self.config, "chat/completions", payload())
        self.fake.redirect = False
        with local.cancel_scope(cancel), patch.dict("os.environ", {"http_proxy": "http://192.0.2.1:9",
                                                                   "HTTP_PROXY": "http://192.0.2.1:9"}):
            transport(self.config, "chat/completions", payload())   # Reached the loopback fake directly.
        self.assertEqual(("POST", "/api/chat"), self.fake.requests[-1][:2])


if __name__ == "__main__":
    unittest.main()
