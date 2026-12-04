# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""Clinic AI machine mode for the gateway (design v2, local-route-design-v2-agent3-20261203.md).

The gateway runs on the clinic's AI machine beside Ollama. It reaches the model over loopback only
(``ollama_upstream``), and CARLOS reaches it over the clinic LAN with mutual TLS: the gateway proves
its own key, and accepts only the one pinned CARLOS client certificate.

This mode is chosen by the gateway's private config file alone (``"upstream": "ollama"``). In it the
gateway refuses to hold an OpenRouter key, refuses to start without TLS or with the pre-screen off, and
listens only at a private or loopback IP literal. The OpenRouter mode is untouched: it still listens on
127.0.0.1 over plain HTTP and still accepts only committed synthetic text.

What this proves, and what it does not: a pinned key proves which machine answers, not where it is.
"The AI machine stays in the clinic and its key never leaves it" is an operator rule (runbook).
"""
import contextlib
import functools
import hashlib
import ipaddress
import os
from pathlib import Path
import select
import socket
import ssl
import stat
import threading
from http.server import ThreadingHTTPServer

import ollama_upstream

UPSTREAM = "ollama"
PROVIDER = ollama_upstream.PROVIDER
ROOT = Path(__file__).resolve().parent
RESOURCES = ROOT.parents[1] / "src/main/resources/clinical/summary"
PRIVATE_NETWORKS = tuple(ipaddress.ip_network(network) for network in
                         ("10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16", "fc00::/7"))
HANDSHAKE_SECONDS = 10
CLIENT_POLL_SECONDS = 0.5   # how soon a request CARLOS has given up on stops the model
MAX_CONNECTIONS = 8   # CARLOS sends one document at a time; a few more for /health and a second clinician
REQUIRED = frozenset({"upstream", "model", "ollama_url", "ollama_digest", "seed", "listen_address", "port",
                      "tls_certificate", "tls_key", "client_certificate", "client_certificate_sha256"})
# The tunable settings the OpenRouter mode also has; model, provider and port are set above or here.
OPTIONAL = frozenset({"timeout_seconds", "max_tokens", "cache_seconds", "temperature", "request_bytes",
                      "reasoning_tokens", "section_passes", "section_workers", "host_merge_duplicates",
                      "host_repair", "instruction_check", "prescreen", "prescreen_fence"})


class ConfigError(ValueError):
    """A local-mode configuration problem. Messages are fixed texts: no path, key or value is ever included."""


def _require(condition, message):
    if not condition:
        raise ConfigError(message)


def listen_address(value):
    """A private (RFC 1918, ULA) or loopback IP literal. Names, public, link-local, CGNAT and wildcard are refused."""
    try:
        address = ipaddress.ip_address(value) if isinstance(value, str) else None
    except ValueError:
        address = None
    _require(address is not None, "listen_address must be an IP address, not a name")
    _require(address.is_loopback or any(address in network for network in PRIVATE_NETWORKS),
             "listen_address must be a private clinic address (10/8, 172.16/12, 192.168/16, fc00::/7) or loopback")
    return str(address)


def _owner_only_file(path, what):
    _require(isinstance(path, str) and os.path.isabs(path), what + " must be an absolute path")
    info = os.lstat(path)
    _require(stat.S_ISREG(info.st_mode) and info.st_uid == os.getuid() and not info.st_mode & 0o077,
             what + " must be a regular file owned by the gateway user and readable by it alone (chmod 600)")


def _regular_file(path, what):
    _require(isinstance(path, str) and os.path.isabs(path), what + " must be an absolute path")
    _require(stat.S_ISREG(os.lstat(path).st_mode), what + " must be a regular file")


def certificate_sha256(path):
    """SHA-256 (hex) of the DER form of the one PEM certificate in ``path``: what the TLS handshake presents."""
    text = Path(path).read_text(encoding="ascii")
    _require(text.count("-----BEGIN CERTIFICATE-----") == 1, "client_certificate must hold exactly one certificate")
    return hashlib.sha256(ssl.PEM_cert_to_DER_cert(text)).hexdigest()


def read_config(config, defaults, validate_settings):
    """Validate a clinic-AI-machine config. ``validate_settings`` is the gateway's shared settings check."""
    _require("api_key" not in config, "A local-model gateway must not hold an OpenRouter key: remove api_key")
    _require(config.get("upstream") == UPSTREAM, "Unknown upstream")
    fields = set(config)
    _require(REQUIRED <= fields, "Missing local-mode settings: " + ", ".join(sorted(REQUIRED - fields)))
    _require(fields <= REQUIRED | OPTIONAL, "Unknown local-mode settings")
    config = dict(defaults, **config, provider=PROVIDER)
    try:
        ollama_upstream.loopback_base(config["ollama_url"])
    except ValueError:
        raise ConfigError("ollama_url must be http://<loopback IP>:<port>") from None
    _require(isinstance(config["model"], str) and ollama_upstream.MODEL.fullmatch(config["model"])
             and not config["model"].endswith("cloud"), "model must be a local Ollama model name")
    _require(isinstance(config["ollama_digest"], str) and ollama_upstream.DIGEST.fullmatch(config["ollama_digest"]),
             "ollama_digest must be the model's full 64-character digest")
    _require(type(config["seed"]) is int and 0 <= config["seed"] < 2 ** 31, "seed must be a whole number")
    _require(config["prescreen"] is True, "A local-model gateway always runs the pre-screen: prescreen must stay true")
    config["listen_address"] = listen_address(config["listen_address"])
    _owner_only_file(config["tls_key"], "tls_key")
    _regular_file(config["tls_certificate"], "tls_certificate")
    _regular_file(config["client_certificate"], "client_certificate")
    pin = config["client_certificate_sha256"]
    _require(isinstance(pin, str) and ollama_upstream.DIGEST.fullmatch(pin),
             "client_certificate_sha256 must be 64 lower-case hex characters")
    _require(certificate_sha256(config["client_certificate"]) == pin,
             "client_certificate does not match client_certificate_sha256")
    validate_settings(config)
    server_context(config)  # The key must match the certificate before anything starts.
    return config


def server_context(config):
    """TLS 1.3 only; a client certificate is required and must chain to the one configured CARLOS certificate."""
    context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    context.minimum_version = ssl.TLSVersion.TLSv1_3
    context.verify_mode = ssl.CERT_REQUIRED
    # The configured certificate is the trust anchor even when it is a plain end-entity certificate; the pin below is
    # the identity check.
    context.verify_flags |= ssl.VERIFY_X509_PARTIAL_CHAIN
    try:
        context.load_cert_chain(config["tls_certificate"], config["tls_key"])
        context.load_verify_locations(cafile=config["client_certificate"])
    except (ssl.SSLError, OSError):
        raise ConfigError("tls_certificate, tls_key or client_certificate could not be loaded (does the key match?)") from None
    return context


def _shut(raw):
    try:
        raw.shutdown(socket.SHUT_RDWR)
    except OSError:
        pass


class MutualTLSServer(ThreadingHTTPServer):
    """The handshake and the client pin check run in each connection's own thread, before any request byte is read."""

    def __init__(self, config, handler):
        address = listen_address(config["listen_address"])
        self.address_family = socket.AF_INET6 if ":" in address else socket.AF_INET
        self.context = server_context(config)
        self.client_pin = config["client_certificate_sha256"]
        # At most MAX_CONNECTIONS connections are handled at once (agent 1's L1 S2): any host on the LAN can open TCP
        # connections, and ThreadingHTTPServer alone starts a thread for each without limit.
        self.slots = threading.BoundedSemaphore(MAX_CONNECTIONS)
        super().__init__((address, config["port"]), handler)

    def process_request(self, request, client_address):
        if not self.slots.acquire(blocking=False):
            self.shutdown_request(request)   # Over the cap: closed before any thread or byte.
            return
        try:
            super().process_request(request, client_address)
        except BaseException:
            self.slots.release()
            raise

    def process_request_thread(self, request, client_address):
        try:
            super().process_request_thread(request, client_address)
        finally:
            self.slots.release()

    def finish_request(self, request, client_address):
        # The socket timeout bounds each read; the timer bounds the WHOLE handshake, so a client that trickles its
        # ClientHello a byte at a time is cut off at HANDSHAKE_SECONDS rather than holding a slot indefinitely.
        request.settimeout(HANDSHAKE_SECONDS)
        cutoff = threading.Timer(HANDSHAKE_SECONDS, _shut, args=(request,))
        cutoff.daemon = True
        cutoff.start()
        try:
            connection = self.context.wrap_socket(request, server_side=True)
        except (ssl.SSLError, OSError, ValueError):
            request.close()  # No certificate, the wrong CA, TLS 1.2, plain HTTP, or too slow: nothing was read.
            return
        finally:
            cutoff.cancel()
        try:
            presented = connection.getpeercert(binary_form=True) or b""
            if hashlib.sha256(presented).hexdigest() != self.client_pin:
                return  # A valid certificate, but not CARLOS's: closed unread.
            self.RequestHandlerClass(connection, client_address, self)
        finally:
            try:
                connection.close()
            except OSError:
                pass


def client_closed(connection):
    """True when CARLOS has closed or reset ``connection``, the request's TLS socket.

    Called only while the handler thread waits on the model, after the whole request was read, so nothing else uses the
    socket. A TLS socket cannot be peeked, so a readable socket is read without blocking: no bytes (a close, with or
    without TLS close_notify) or a reset means closed; a TLS record that carried no data means still open. A byte CARLOS
    sent after its request would be dropped, which is harmless: the handler speaks HTTP/1.0 and answers one request.
    """
    if connection.pending():
        return False
    readable, _, _ = select.select([connection], [], [], 0)
    if not readable:
        return False
    timeout = connection.gettimeout()
    connection.setblocking(False)
    try:
        return connection.recv(1) == b""
    except (ssl.SSLWantReadError, ssl.SSLWantWriteError):
        return False
    except OSError:   # A reset, or a TLS stream that broke off (ssl.SSLError is an OSError)
        return True
    finally:
        connection.settimeout(timeout)


@contextlib.contextmanager
def stop_when_client_leaves(connection, cancel, interval=CLIENT_POLL_SECONDS):
    """While the block runs, fires ``cancel`` (an ``ollama_upstream.Cancel``) as soon as CARLOS closes ``connection``.

    Ollama generates for a client only while that client is connected, so firing shuts the request's model calls and
    frees the model for the next request (CARLOS's own deadline and cancel are #6503). The watch has ended before the
    block returns, so the handler thread alone writes the answer, and the handler thread (and its connection slot) still
    ends normally."""
    done = threading.Event()

    def watch():
        while not done.wait(interval):
            try:
                gone = client_closed(connection)
            except (ValueError, TypeError):
                return   # The socket is already closed here: nothing left to watch, and nothing to stop.
            if gone:
                cancel.fire()
                return

    watcher = threading.Thread(target=watch, name="carlos-client-watch", daemon=True)
    watcher.start()
    try:
        yield cancel
    finally:
        done.set()
        watcher.join()


@functools.lru_cache(maxsize=1)
def code_identity():
    """SHA-256 over this gateway's own code, prompts and schemas (name and content of each file, sorted).

    The M8 freeze records the same value, so CARLOS's health check and the pilot record can show the AI machine runs
    the frozen gateway. Only files the gateway reads are included; nothing is read from a request. The resources are
    every one the gateway reads: the document route's prompt and schema, and, for the chart routes local mode still
    serves (synthetic text only), the chart-update prompt and schema and the synthetic allow-list corpus."""
    files = sorted(path for path in ROOT.iterdir() if path.is_file() and path.suffix in (".py", ".txt", ".json"))
    files += [RESOURCES / name for name in ("document-summary-prompt.txt", "document-summary-schema.json",
                                            "chart-update-prompt.txt", "chart-update-schema.json",
                                            "nhs-generation-fixtures.json")]
    digest = hashlib.sha256()
    for path in files:
        name = (path.name if path.parent == ROOT else "resources/" + path.name).encode("utf-8")
        content = path.read_bytes()
        digest.update(len(name).to_bytes(4, "big") + name + len(content).to_bytes(8, "big") + content)
    return digest.hexdigest()


def health(gateway):
    """The fixed report CARLOS checks before it sends real text. No document data, no paths, no keys."""
    # The model is checked live at every report (agent 1's L1 S1): the digest is the one the local server serves now, and a
    # model that is gone, swapped or remote reports no digest and real_text_permitted false, so CARLOS sends nothing.
    try:
        live = gateway.transport.live_identity() if gateway.real_text_permitted else None
    except ollama_upstream.LocalUpstreamError:
        live = None
    return {"service": "carlos-clinic-ai-gateway", "mode": "local", "upstream": PROVIDER,
            "model": gateway.config["model"], "digest": live["digest"] if live else None,
            "ollama_version": live.get("ollama_version") if live else None, "num_ctx": ollama_upstream.NUM_CTX,
            "prescreen": gateway.config["prescreen"] is True,
            # The fence changes the model's answers (measured 2 Dec: 4 of 42 development notes refused with it on), so the
            # setting the pilot runs must be the one the freeze measured: reported here, recorded by freeze_v2, checked by CARLOS's
            # freeze-day assertion. It lives in the private config, which code_sha256 does not cover.
            "prescreen_fence": gateway.config["prescreen_fence"] is True,
            "real_text_permitted": bool(gateway.real_text_permitted and live),
            "code_sha256": code_identity()}
