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

Known limit: ``prompt_eval_count`` counts only tokens Ollama evaluated for this call, so a prefix it
reused from its cache is not counted and the cut check can under-count. A host's run therefore measures
the largest development document first (M8 local plan, section 4 step 3).
"""
import ipaddress
import json
import re
from urllib.error import HTTPError, URLError
from urllib.parse import urlsplit
from urllib.request import HTTPRedirectHandler, ProxyHandler, Request, build_opener

NUM_CTX = 32768
MAX_PREDICT = 4096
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


def _call(base, path, body, timeout):
    request = Request(base + path, data=None if body is None else json.dumps(body).encode("utf-8"),
                      headers={"Content-Type": "application/json"})
    try:
        with build_opener(ProxyHandler({}), _NoRedirect()).open(request, timeout=timeout) as response:
            raw = response.read(MAX_RESPONSE_BYTES + 1)
    except HTTPError as error:
        error.close()
        raise LocalUpstreamError(f"The local model server answered HTTP {error.code}") from None
    except (URLError, OSError):
        raise LocalUpstreamError("The local model server is not reachable") from None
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
        if type(prompt_tokens) is not int or prompt_tokens >= NUM_CTX - body["options"]["num_predict"]:
            raise LocalUpstreamError("The document may not have fit the local model's context; no draft accepted")
        reason = answer.get("done_reason")
        if reason not in ("stop", "length"):
            raise LocalUpstreamError("The local model stopped for an unexpected reason")
        return {"model": config["model"], "provider": PROVIDER,
                "choices": [{"index": 0, "finish_reason": reason,
                             "message": {"role": "assistant", "content": message["content"]}}],
                "usage": {"prompt_tokens": prompt_tokens, "completion_tokens": answer.get("eval_count")}}
