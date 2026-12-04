# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""Loopback-only Ollama transport with the gateway's transport contract.

``OllamaTransport(...)(config, "chat/completions", payload)`` answers the OpenAI-shaped dict that
``openrouter_agent.Gateway.complete`` already consumes, so the pre-screen classifier, the summariser
and the review all run on the local model through the unchanged pipeline (and the pre-screen proof is
produced exactly as with the hosted model).

This module only carries model calls. It decides nothing about WHICH text may be sent: the synthetic
allow-list and any local-only permission stay in the gateway (design note
local-route-design-agent3-20261203.md, PR "L1"). What it guarantees on its own:

- the upstream is an IP-literal loopback address (127.0.0.0/8 or ::1), never a name a resolver could
  change, with no proxy and no redirect;
- the model is checked once, before the first call: listed by the local server with exactly the frozen
  digest, and not an Ollama "cloud" model (those forward prompts to ollama.com);
- every call runs with ``think: false``, ``num_ctx`` 32768, a fixed seed and the payload's JSON schema;
- an answer whose prompt may have been cut to fit the context is refused, never passed on as a draft.

The cut check and Ollama's prompt cache: ``prompt_eval_count`` counts only the tokens Ollama evaluated for
this call. With ``keep_alive`` the shared system prompt is reused from the cache on every call after the
first, so it is left out of the count. A prompt could then pass a check on the count alone, run past
``num_ctx`` while the answer is generated, and be context-shifted (Ollama drops the start of the context,
the system prompt included, and still reports "stop"). So the check also counts every message before
the last as if none of it had been evaluated: its UTF-8 bytes (a token is at least one byte) plus a fixed
allowance per message for the chat template. On a call with nothing cached, that part is counted twice,
which only refuses sooner. Residual: a cached prefix reaching into the last message (the same document sent
again unchanged) is not counted; the first sending of that document was counted, and was refused if it did
not fit.
"""
import contextlib
import contextvars
import functools
import http.client
import ipaddress
import json
import re
import socket
import threading
from urllib.error import HTTPError, URLError
from urllib.parse import urlsplit
from urllib.request import HTTPHandler, HTTPRedirectHandler, ProxyHandler, Request, build_opener

NUM_CTX = 32768
MAX_PREDICT = 4096
TEMPLATE_TOKENS_PER_MESSAGE = 32
PROVIDER = "ollama-local"
MAX_RESPONSE_BYTES = 4 * 1024 * 1024
DIGEST = re.compile(r"[0-9a-f]{64}")
MODEL = re.compile(r"[A-Za-z0-9][A-Za-z0-9._/-]{0,127}(:[A-Za-z0-9._-]{1,64})?")


class LocalUpstreamError(Exception):
    """The local model did not give a usable answer; nothing it returned may be used as a draft."""


class _NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None  # urllib then raises the 3xx as an HTTPError: a redirect is never followed


def loopback_base(url):
    """``http://<loopback IP literal>:<port>`` or ValueError. Names such as ``localhost`` are refused."""
    if not isinstance(url, str):
        raise ValueError("The local model URL must be text")
    parts = urlsplit(url)
    if parts.scheme != "http" or parts.username or parts.password or parts.query or parts.fragment \
            or parts.path not in ("", "/"):
        raise ValueError("The local model URL must be http://<loopback address>:<port> with nothing else")
    try:
        address = ipaddress.ip_address(parts.hostname or "")
        port = parts.port
    except ValueError:
        raise ValueError("The local model URL must use a loopback IP address and a port") from None
    if not address.is_loopback or port is None:
        raise ValueError("The local model URL must use a loopback IP address and a port")
    host = f"[{address}]" if address.version == 6 else str(address)
    return f"http://{host}:{port}"


def cacheable_bound(messages):
    """An upper bound on the tokens of every message before the last, which Ollama may reuse from its cache
    without counting them in prompt_eval_count: UTF-8 bytes plus a chat-template allowance per message."""
    return sum(len(message["content"].encode("utf-8")) + TEMPLATE_TOKENS_PER_MESSAGE for message in messages[:-1])


STOPPED = "CARLOS closed the request; the local model call was stopped"


class Cancel:
    """One CARLOS request's abort switch (L1 follow-up, pairs with CARLOS's cancel in #6503).

    Ollama keeps generating for a client only while that client's connection is open. When CARLOS gives up on a
    request (its own deadline, or its user cancelled), the gateway fires this switch: every model call the request
    has open is shut, so the model stops and its slot is free for the next request, and any call the request would
    still start is refused. A stopped call raises :class:`LocalUpstreamError`; it never returns a partial answer.
    """

    def __init__(self):
        self._lock = threading.Lock()
        self._fired = False
        self._open = set()

    @property
    def fired(self):
        with self._lock:
            return self._fired

    def fire(self):
        with self._lock:
            self._fired = True
            sockets, self._open = list(self._open), set()
        for raw in sockets:
            with contextlib.suppress(OSError):
                raw.shutdown(socket.SHUT_RDWR)

    def _register(self, raw):
        with self._lock:
            if not self._fired:
                self._open.add(raw)
                return True
        return False

    def _forget(self, raw):
        with self._lock:
            self._open.discard(raw)


# The switch of the CARLOS request this thread works for. The gateway sets it around a request; a worker pool copies
# the context into each task, so section passes are covered too. None (the default) means no switch: calls run as before.
_CANCEL = contextvars.ContextVar("ollama_upstream_cancel", default=None)


@contextlib.contextmanager
def cancel_scope(cancel):
    """Model calls made inside this block (in this context) are stopped when ``cancel`` fires."""
    token = _CANCEL.set(cancel)
    try:
        yield cancel
    finally:
        _CANCEL.reset(token)


class _CancellableConnection(http.client.HTTPConnection):
    """Registers its socket with the current request's switch as soon as it connects."""

    def __init__(self, *args, cancel=None, opened=None, **kwargs):
        super().__init__(*args, **kwargs)
        self._cancel, self._opened = cancel, opened

    def connect(self):
        super().connect()
        if self._cancel is not None:
            if not self._cancel._register(self.sock):
                self.sock.close()
                raise OSError(STOPPED)
            self._opened.append(self.sock)


class _CancellableHTTP(HTTPHandler):
    """urllib's plain-HTTP handler with the connection above; the opener keeps no proxy and no redirect."""

    def __init__(self, cancel, opened):
        super().__init__()
        self._connection = functools.partial(_CancellableConnection, cancel=cancel, opened=opened)

    def http_open(self, req):
        return self.do_open(self._connection, req)


def _call(base, path, body, timeout):
    request = Request(base + path, data=None if body is None else json.dumps(body).encode("utf-8"),
                      headers={"Content-Type": "application/json"})
    cancel, opened = _CANCEL.get(), []
    if cancel is not None and cancel.fired:
        raise LocalUpstreamError(STOPPED)
    try:
        with build_opener(ProxyHandler({}), _NoRedirect(), _CancellableHTTP(cancel, opened)).open(
                request, timeout=timeout) as response:
            raw = response.read(MAX_RESPONSE_BYTES + 1)
    except HTTPError as error:
        error.close()
        if cancel is not None and cancel.fired:
            raise LocalUpstreamError(STOPPED) from None
        raise LocalUpstreamError(f"The local model server answered HTTP {error.code}") from None
    except (URLError, OSError, http.client.HTTPException):
        if cancel is not None and cancel.fired:
            raise LocalUpstreamError(STOPPED) from None
        raise LocalUpstreamError("The local model server is not reachable") from None
    finally:
        for raw_socket in opened:
            cancel._forget(raw_socket)
    if cancel is not None and cancel.fired:
        # Shut while the answer was being read: whatever arrived may be cut short, so none of it is used.
        raise LocalUpstreamError(STOPPED)
    if len(raw) > MAX_RESPONSE_BYTES:
        raise LocalUpstreamError("The local model's answer is too large")
    try:
        value = json.loads(raw)
    except ValueError:
        raise LocalUpstreamError("The local model's answer is not JSON") from None
    if not isinstance(value, dict):
        raise LocalUpstreamError("The local model's answer is not a JSON object")
    return value


def verify_model(base, model, digest, timeout=10):
    """The served model's identity, or LocalUpstreamError when it is not the frozen local model."""
    if model.endswith("cloud"):
        raise LocalUpstreamError("Ollama cloud models are refused: they send prompts off this machine")
    listed = _call(base, "/api/tags", None, timeout).get("models")
    if not isinstance(listed, list):
        raise LocalUpstreamError("The local model server did not list its models")
    entry = next((item for item in listed if isinstance(item, dict) and model in (item.get("name"), item.get("model"))), None)
    if entry is None:
        raise LocalUpstreamError("The configured model is not on the local model server")
    if entry.get("digest") != digest:
        raise LocalUpstreamError("The local model's digest differs from the frozen one")
    shown = _call(base, "/api/show", {"model": model}, timeout)
    if shown.get("remote_host") or shown.get("remote_model"):
        raise LocalUpstreamError("The configured model runs remotely; only a local model is accepted")
    version = _call(base, "/api/version", None, timeout).get("version")
    return {"model": model, "digest": digest, "ollama_version": version if isinstance(version, str) else None}


class OllamaTransport:
    """A gateway transport bound to one verified local model. Construct it once, at gateway start-up."""

    def __init__(self, url, model, digest, seed, verify=True):
        self.base = loopback_base(url)
        if not isinstance(model, str) or not MODEL.fullmatch(model):
            raise ValueError("Invalid local model name")
        if not isinstance(digest, str) or not DIGEST.fullmatch(digest):
            raise ValueError("The local model digest must be 64 lower-case hex characters")
        if type(seed) is not int or not 0 <= seed < 2 ** 31:
            raise ValueError("The seed must be a whole number from 0 to 2^31-1")
        self.model, self.digest, self.seed = model, digest, seed
        self.identity = verify_model(self.base, model, digest) if verify else None

    def live_identity(self, timeout=5):
        """The served model checked again now: an `ollama pull` of the same tag, or a server restarted with another
        model, changes the digest without restarting this gateway. LocalUpstreamError when it is no longer the frozen one."""
        return verify_model(self.base, self.model, self.digest, timeout)

    def request_body(self, payload):
        """The native /api/chat body for one strict-schema chat payload; ValueError for any other shape."""
        if not isinstance(payload, dict) or payload.get("stream") is not False:
            raise ValueError("Only non-streaming completions are supported")
        messages = payload.get("messages")
        if not isinstance(messages, list) or not messages or not all(
                isinstance(message, dict) and set(message) == {"role", "content"}
                and message["role"] in ("system", "user", "assistant") and isinstance(message["content"], str)
                for message in messages):
            raise ValueError("Invalid chat messages")
        response_format = payload.get("response_format")
        if not isinstance(response_format, dict) or response_format.get("type") != "json_schema" \
                or not isinstance(response_format.get("json_schema"), dict) \
                or not isinstance(response_format["json_schema"].get("schema"), dict):
            raise ValueError("Only strict JSON-schema completions are supported")
        max_tokens = payload.get("max_tokens")
        if type(max_tokens) is not int or not 0 < max_tokens:
            raise ValueError("Invalid max_tokens")
        temperature = payload.get("temperature", 0)
        if type(temperature) not in (int, float) or not 0 <= temperature <= 2:
            raise ValueError("Invalid temperature")
        # The hosted-routing fields (provider, reasoning) have no meaning here and are dropped; thinking is
        # always off, and the model is this transport's verified one, never the payload's.
        return {"model": self.model, "messages": messages, "stream": False, "think": False,
                "format": response_format["json_schema"]["schema"], "keep_alive": "30m",
                "options": {"temperature": temperature, "seed": self.seed,
                            "num_predict": min(max_tokens, MAX_PREDICT), "num_ctx": NUM_CTX}}

    def __call__(self, config, endpoint, payload):
        if endpoint != "chat/completions":
            raise ValueError("Unsupported local model operation")
        if config.get("model") != self.model:
            raise ValueError("The gateway's model is not this transport's verified local model")
        body = self.request_body(payload)
        answer = _call(self.base, "/api/chat", body, config["timeout_seconds"])
        if answer.get("model") != self.model or answer.get("done") is not True:
            raise LocalUpstreamError("The local model server answered for another model or did not finish")
        message = answer.get("message")
        if not isinstance(message, dict) or not isinstance(message.get("content"), str):
            raise LocalUpstreamError("The local model's answer has no text")
        prompt_tokens = answer.get("prompt_eval_count")
        if type(prompt_tokens) is not int or prompt_tokens < 0 \
                or prompt_tokens + cacheable_bound(body["messages"]) >= NUM_CTX - body["options"]["num_predict"]:
            raise LocalUpstreamError("The document may not have fit the local model's context; no draft accepted")
        reason = answer.get("done_reason")
        if reason not in ("stop", "length"):
            raise LocalUpstreamError("The local model stopped for an unexpected reason")
        return {"model": config["model"], "provider": PROVIDER,
                "choices": [{"index": 0, "finish_reason": reason,
                             "message": {"role": "assistant", "content": message["content"]}}],
                "usage": {"prompt_tokens": prompt_tokens, "completion_tokens": answer.get("eval_count")}}
