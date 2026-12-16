#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""OpenRouter gateway for the checksum-verified NHS development fixtures only."""
import argparse
from collections import OrderedDict
from concurrent.futures import ThreadPoolExecutor
import contextlib
import contextvars
import copy
import functools
from datetime import datetime, timezone
from email.utils import parsedate_to_datetime
import getpass
import hashlib
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import ipaddress
import json
import math
import os
from pathlib import Path
import re
import stat
import subprocess
import sys
import tempfile
import threading
import time
import uuid
from urllib.error import HTTPError, URLError
from urllib.request import HTTPRedirectHandler, ProxyHandler, Request, build_opener

from example_agent import MAX_REQUEST_BYTES, PATH, unique_object, validate_request
import document_distill
import document_summary
import prescreen
import chart_updates
import host_checks
import local_mode
import ollama_upstream
import pipeline
from run import build_artifact
from validate_artifact import SECTION_TITLES, index, references, require, validate_generated

ROOT = Path(__file__).resolve().parent
REPO = ROOT.parents[1]
API = "https://openrouter.ai/api/v1/"
MAX_RESPONSE_BYTES = 4 * 1024 * 1024
MAX_RATE_LIMIT_WAIT_SECONDS = 120
# The configuration QUALITY.md validated on all three fixtures. Whole-record passes measured
# 176-209 seconds on 2026-09-18 and 204-288 on 2026-09-21, so neither 180 nor 300 leaves room.
DEFAULTS = {"model": "qwen/qwen3.5-27b", "provider": "siliconflow",
            "port": 11437, "timeout_seconds": 420, "max_tokens": 16384, "cache_seconds": 900,
            "temperature": 0.0, "request_bytes": 50000, "reasoning_tokens": 0,
            "section_passes": False, "section_workers": 2,
            "host_merge_duplicates": True, "host_repair": True,
            # Off: one extra small model call on the finished document summary (instruction_check.py).
            "instruction_check": False,
            # ON (the pilot default, Ben 2 Dec 2026): a tiny classifier call over the document's sentences BEFORE the summariser runs;
            # a sentence it calls an instruction never reaches the summariser or the review (prescreen.py). Measured on the blind sets:
            # set 2 injections changed 15 -> 2 runs of 80, set C 32 -> 1; false notices 3 of 84 (set 2) and 14 runs on 8 of 60 notes (set C).
            "prescreen": True,
            # Off: the document fenced as data in the draft, repair and review requests (prescreen.fence). Separate from
            # prescreen because the fence alone changed the model's answers on some notes (measured 2 Dec).
            "prescreen_fence": False}
SECTION_SCOPES = {
    "clinical_overview": "Extract presenting symptoms and relevant past medical, family and social history. "
    "Include all recorded history and relevant negatives. Do not include diagnosis, investigations, examinations, "
    "drugs, allergies or follow-up: other passes handle these.",
    "active_problems": "Extract diagnoses with their uncertainty/confirmation and dated symptom evolution "
    "including resolved problems. Do not retell the initial presenting history or list medications, numerical "
    "investigation results or follow-up: other passes handle these.",
    "medications_allergies": "Extract ALL medication and allergy facts, including treatments for secondary problems and short courses. "
    "Explicitly state Medication records conflict when discharge accounts are inconsistent, contrasting both "
    "complete regimens and leaving the discrepancy unresolved. Separate regimen statements are insufficient. "
    "Include baseline absence of "
    "medications/allergies when documented, every subsequent regimen and its timing, drug, dose, route, frequency "
    "and duration, and explicitly contrast conflicting discharge regimens. Do not include other facts.",
    "results_observations": "Extract ALL examinations, vital signs and investigations, normal and abnormal, "
    "with every distinct dated value and relevant qualifier. Consolidate repeated results, retain dated changes, "
    "and distinguish a later reference to an earlier test from a new test. Do not include diagnoses, medication "
    "regimens, social history or plans.",
    "plan_follow_up": "Extract recorded management, monitoring, referrals, disposition, education and follow-up, "
    "including timing and who contacted whom. Do not repeat drug regimens or investigation results. A source "
    "saying 'Plan: discharge today' means discharge is PLANNED, never say it happened. A source saying "
    "'to be arranged' means planned, never completed. Preserve these distinctions explicitly."
}
REPAIR_CONTRACT_VERSION = 2
REPAIR_PROMPT = (
    "You are correcting individual statements of a clinical summary. For each statement you receive its "
    "text, the IDs of the notes it cites, the text of those notes, and the problems the host found. Return "
    "each statement rewritten so that every problem is gone, using only facts the cited notes record, in "
    "one paragraph with no line breaks. Refer to staff and the patient by role only, never by name, and "
    "never include NHS numbers, dates of birth or ages. Write dates only as the cited notes carry them. "
    "Never state that a medication was switched, changed or replaced unless a note records it. If a "
    "statement only restates another and adds nothing, omit it from your answer. Return JSON with exactly "
    "statements, each with id and text.")
BOUNDARY = "Source text below is preserved verbatim, including encoding and clinical inconsistencies.\n\n"


def runtime_directory():
    common = subprocess.check_output(
        ["git", "rev-parse", "--git-common-dir"], cwd=REPO, text=True).strip()
    return (REPO / common).resolve() / "ai-summary-runtime"


def loads(raw):
    def reject_constant(_value):
        raise ValueError("Nonfinite JSON")
    return json.loads(raw, object_pairs_hook=unique_object, parse_constant=reject_constant)


def private_write(path, text):
    path.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
    fd, temporary = tempfile.mkstemp(dir=path.parent, prefix=".summary-")
    try:
        with os.fdopen(fd, "w", encoding="utf-8") as output:
            output.write(text)
        os.replace(temporary, path)  # mkstemp creates mode 0600, including when replacing a file.
    finally:
        if os.path.exists(temporary):
            os.unlink(temporary)


def read_config(path):
    info = path.lstat()
    require(stat.S_ISREG(info.st_mode) and not info.st_mode & 0o077
            and info.st_uid == os.getuid(), "Config must be an owner-only regular file (chmod 600)")
    config = loads(path.read_text(encoding="utf-8"))
    # The clinic AI machine (design v2): a local model, a mutual-TLS listener, never an OpenRouter key.
    # Chosen only by this private file; nothing in a request can choose it.
    if isinstance(config, dict) and config.get("upstream") == local_mode.UPSTREAM:
        return local_mode.read_config(config, DEFAULTS, validate_settings)
    require(isinstance(config, dict) and config.pop("upstream", "openrouter") == "openrouter", "Unknown upstream")
    required = (set(DEFAULTS) - {"temperature", "request_bytes", "reasoning_tokens", "section_passes",
                               "section_workers", "host_merge_duplicates", "host_repair",
                               "instruction_check", "prescreen", "prescreen_fence"}) | {"api_key"}
    require(required <= set(config) <= set(DEFAULTS) | {"api_key"}, "Invalid config fields")
    config = dict(DEFAULTS, **config)  # Existing private key files remain compatible and single-pass.
    require(isinstance(config["api_key"], str)
            and re.fullmatch(r"[A-Za-z0-9_-]{20,256}", config["api_key"]), "Invalid API key format")
    require(isinstance(config["model"], str)
            and re.fullmatch(r"[a-z0-9._-]+/[a-z0-9._-]+", config["model"]), "Use an explicit model ID")
    require(isinstance(config["provider"], str)
            and re.fullmatch(r"[a-z0-9/_-]+", config["provider"]), "Use an explicit provider slug")
    validate_settings(config)
    return config  # No "upstream" key: absent means OpenRouter, so this mode's config is byte-identical to before.


def validate_settings(config):
    """The numeric and boolean settings both upstreams share."""
    # The response deadline's ceiling stays inside the 540-second gateway budget.
    for field, minimum, maximum in (("port", 1024, 65535), ("timeout_seconds", 10, 480),
                                     ("max_tokens", 1024, 32768), ("cache_seconds", 0, 900),
                                     ("request_bytes", pipeline.REQUEST_BYTES, 50000), ("reasoning_tokens", 0, 8192),
                                     ("section_workers", 1, 2)):
        require(type(config[field]) is int and minimum <= config[field] <= maximum,
                "Invalid numeric configuration: " + field)
    require(type(config["temperature"]) in (int, float)
            and math.isfinite(config["temperature"]) and 0 <= config["temperature"] <= 2,
            "Invalid temperature")
    require(config["reasoning_tokens"] < config["max_tokens"], "Reasoning must leave room for the draft")
    require(all(type(config[key]) is bool for key in ("section_passes", "host_merge_duplicates", "host_repair",
                                                      "instruction_check", "prescreen", "prescreen_fence")),
            "Invalid boolean setting")


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, *_args, **_kwargs):
        raise ValueError("OpenRouter redirects are not permitted")


class UpstreamError(Exception):
    """Only fixed, credential-free messages may cross this exception boundary."""


class DeadlineExceeded(UpstreamError):
    """The gateway's time budget (shared by the pre-screen and the summariser) ran out; answered as 504 ``deadline``."""
    deadline = True


class RateLimitError(UpstreamError):
    def __init__(self, message, retry_after=None):
        super().__init__(message)
        self.retry_after = retry_after


def retry_after_seconds(value, now=None):
    if not isinstance(value, str) or not value.strip():
        return None
    value = value.strip()
    if len(value) > 128:
        return None
    if re.fullmatch(r"[0-9]+(?:\.[0-9]+)?", value):
        return math.ceil(min(float(value), MAX_RATE_LIMIT_WAIT_SECONDS + 1))
    try:
        when = parsedate_to_datetime(value)
        if when.tzinfo is None:
            when = when.replace(tzinfo=timezone.utc)
        seconds = math.ceil((when - (now or datetime.now(timezone.utc))).total_seconds())
        return max(0, min(seconds, MAX_RATE_LIMIT_WAIT_SECONDS + 1))
    except (TypeError, ValueError, OverflowError):
        return None


def api_error(error):
    """Classify HTTP-200 error envelopes without exposing provider-supplied text."""
    if isinstance(error, dict):
        message = error.get("message")
        if isinstance(message, str) and ("grammar error" in message.lower()
                                         or "unimplemented keys" in message.lower()):
            return UpstreamError("Provider rejected the structured-output schema; no draft accepted")
        categories = {400: "Model/provider request parameters rejected", 401: "API key rejected",
                      402: "Credits or key spending limit exhausted", 403: "Account policy denied request",
                      404: "No permitted model/provider endpoint", 429: "Rate limited; wait before retrying",
                      502: "Provider returned an upstream error", 503: "Provider temporarily unavailable"}
        code = error.get("code")
        if type(code) is int and code in categories:
            if code == 429:
                return RateLimitError(categories[code] + " (API 429)")
            return UpstreamError(categories[code] + f" (API {code})")
    return UpstreamError("OpenRouter returned an API error; no draft accepted")


def openrouter_schema(schema, sources, section=None):
    result = pipeline.ollama_schema(schema, sources)
    # DeepInfra's grammar rejects uniqueItems. Duplicate citations and section
    # references remain forbidden by validate_output and by CARLOS independently.
    def compatible(node):
        if isinstance(node, dict):
            node.pop("uniqueItems", None)
            for value in node.values():
                compatible(value)
        elif isinstance(node, list):
            for value in node:
                compatible(value)
    compatible(result)
    if section is not None:
        sections = result["properties"]["sections"]
        sections["maxItems"] = 1
        sections["items"]["properties"]["id"]["enum"] = [section]
        sections["items"]["properties"]["title"]["enum"] = [SECTION_TITLES[section]]
    return result


def normalize_section_placement(output, sources):
    """Place each unchanged claim once; unassigned claims use the generic overview."""
    if isinstance(output, dict) and output.get("sections") == [] and output.get("claims"):
        claims = index(output, "claims")
        output = copy.deepcopy(output)
        output["sections"] = [{"id": "clinical_overview", "title": "Clinical overview",
                               "claim_ids": list(claims)}]
    validate_generated(output, sources, allow_empty=True)
    claims = index(output, "claims")
    owners = {}
    for section in output["sections"]:
        # Unknown references and duplicates within a heading are still errors.
        references(section, "claim_ids", claims)
        for claim_id in section["claim_ids"]:
            if claim_id not in owners or owners[claim_id] == "clinical_overview":
                owners[claim_id] = section["id"]
    for claim_id in claims:
        owners.setdefault(claim_id, "clinical_overview")
    normalized = copy.deepcopy(output)
    normalized["sections"] = []
    headings = list(output["sections"])
    if "clinical_overview" in owners.values() and not any(s["id"] == "clinical_overview" for s in headings):
        headings.append({"id": "clinical_overview", "title": "Clinical overview", "claim_ids": []})
    for section in headings:
        claim_ids = [claim_id for claim_id in claims if owners[claim_id] == section["id"]]
        if claim_ids:
            normalized["sections"].append(dict(section, claim_ids=claim_ids))
    return normalized


def normalize_coverage_status(output, sources):
    """Derive citation status from actual references, retaining each source's review."""
    expected = {source["id"] for source in sources}
    entries = output["coverage"]
    require(len(entries) == len(expected) and {entry["source_id"] for entry in entries} == expected,
            "Missing, unknown or duplicate source review")
    cited = {source_id for claim in output["claims"] for source_id in claim["source_ids"]}
    result = copy.deepcopy(output)
    for entry in result["coverage"]:
        require(entry["status"] in ("cited", "reviewed_not_cited", "excluded"), "Invalid review status")
        status = "cited" if entry["source_id"] in cited else (
            "excluded" if entry["status"] == "excluded" else "reviewed_not_cited")
        if status != entry["status"]:
            entry["status"] = status
            entry["reason"] = (entry["source_id"] + ": model supplied a source review; "
                               + ("referenced by draft claims." if status == "cited"
                                  else "no claim in this pass cites this source."))
    return result


def label_source_reviews(output, sources):
    """Attach the host-known source ID to each review without manufacturing a review."""
    require(isinstance(output, dict) and isinstance(output.get("coverage"), list), "Missing source reviews")
    known = {source["id"] for source in sources}
    result = copy.deepcopy(output)
    for entry in result["coverage"]:
        require(isinstance(entry, dict) and isinstance(entry.get("source_id"), str)
                and entry["source_id"] in known, "Invalid source review")
        reason = entry.get("reason")
        require(isinstance(reason, str) and reason.strip() and "\n" not in reason and "\r" not in reason,
                "Invalid source review reason")
        entry["reason"] = entry["source_id"] + ": " + reason
    return result


def read_response(response, deadline):
    """Bound total body-read time, including providers that send keepalive whitespace."""
    chunks, size = [], 0
    while True:
        remaining = deadline - time.monotonic()
        if remaining <= 0:
            raise TimeoutError("OpenRouter response deadline exceeded")
        # urllib exposes the standard HTTPResponse/BufferedReader/SocketIO stack.
        # Refresh the socket's idle timeout against the absolute response deadline.
        response.fp.raw._sock.settimeout(remaining)
        chunk = response.read1(min(65536, MAX_RESPONSE_BYTES + 1 - size))
        if not chunk:
            return b"".join(chunks)
        chunks.append(chunk)
        size += len(chunk)
        require(size <= MAX_RESPONSE_BYTES, "Response too large")
        if response.isclosed():
            return b"".join(chunks)


def api_request(config, endpoint, payload=None):
    # A clinic-AI-machine config can reach real document text, so it may never reach OpenRouter: refused before any
    # request is built, whatever transport a future change wires in.
    require(config.get("upstream", "openrouter") == "openrouter", "A local-model gateway never calls OpenRouter")
    require(endpoint in ("key", "chat/completions"), "Unsupported API operation")
    request = Request(API + endpoint,
                      data=None if payload is None else json.dumps(payload).encode("utf-8"),
                      headers={"Authorization": "Bearer " + config["api_key"],
                               "Content-Type": "application/json"})
    deadline = time.monotonic() + config["timeout_seconds"]
    try:
        with build_opener(ProxyHandler({}), NoRedirect()).open(
                request, timeout=config["timeout_seconds"]) as response:
            raw = read_response(response, deadline)
        require(len(raw) <= MAX_RESPONSE_BYTES, "Response too large")
        value = loads(raw)
        require(isinstance(value, dict), "Invalid response object")
        if "error" in value:
            raise api_error(value["error"])
        return value
    except HTTPError as error:
        retry_after = error.headers.get("Retry-After") if error.headers else None
        error.close()
        if error.code == 429:
            raise RateLimitError("Rate limited; wait before retrying (HTTP 429)",
                                 retry_after_seconds(retry_after)) from None
        messages = {400: "Model/provider request parameters rejected", 401: "API key rejected",
                    402: "Credits or key spending limit exhausted",
                    403: "Account policy denied request", 404: "No permitted model/provider endpoint",
                    429: "Rate limited; wait before retrying"}
        raise UpstreamError(messages.get(error.code, "OpenRouter HTTP failure")
                            + f" (HTTP {error.code})") from None
    except (URLError, OSError, ValueError):
        raise UpstreamError("OpenRouter connection, timeout, or response-format failure") from None


@functools.lru_cache(maxsize=1)
def committed_notes():
    """Parse and cross-check the committed seed and manifest once per process; the seed is several megabytes."""
    fixtures = loads((REPO / "src/main/resources/clinical/summary/nhs-generation-fixtures.json").read_text())
    labels = {fixture["chart_no"]: fixture["label"] for fixture in fixtures}
    expected = {(note["sha256"], note["date"]): fixture["chart_no"]
                for fixture in fixtures for note in fixture["notes"]}
    seed = (REPO / ".devcontainer/db/scripts/nhs-synthetic/patients.sql").read_text()
    pattern = (r"INSERT INTO casemgmt_note [^\n]+?SELECT @nhs_demographic_no,'999998',"
               r"CONVERT\(0x([0-9a-fA-F]+) USING utf8mb4\),CONVERT\(0x([0-9a-fA-F]+) USING utf8mb4\)")
    notes = []
    found = set()
    for body_hex, date_hex in re.findall(pattern, seed):
        body = bytes.fromhex(body_hex).decode("utf-8")
        date = bytes.fromhex(date_hex).decode("utf-8")[:10]
        fingerprint = (hashlib.sha256(body.encode("utf-8")).hexdigest(), date)
        require(fingerprint in expected and fingerprint not in found, "Synthetic seed/manifest mismatch")
        found.add(fingerprint)
        require(BOUNDARY in body, "Missing fixture boundary")
        notes.append((expected[fingerprint], date, body.split(BOUNDARY, 1)[1]))
    require(found == set(expected), "Synthetic seed/manifest incomplete")
    return tuple(notes), labels


BIND_HOST = "127.0.0.1"
PDF_CORPUS_MAX_ENTRIES = 100
PDF_CORPUS_MAX_TEXT = 200_000
PDF_CORPUS_KEYS = {"name", "pdf_sha256", "text_sha256", "text"}
# Chart cases (M6b): the extracted text of each FAKE per-source PDF, and of each whole-chart PDF. Optional in the manifest.
CHART_SOURCE_KEYS = {"name", "case_id", "source_id", "pdf_sha256", "text_sha256", "text"}
CHART_PAGE_KEYS = {"name", "case_id", "source_ids", "pdf_sha256", "text_sha256", "text"}
CHART_CORPUS_MAX_ENTRIES = 200


class PdfCorpusError(ValueError):
    """A PDF corpus manifest that cannot be loaded. Its message names a position or a field, never a text, so it is
    safe to print."""


def is_loopback(host):
    """True only for a literal loopback address ("localhost" is a name, not an address, and is refused)."""
    try:
        return ipaddress.ip_address(host).is_loopback
    except ValueError:
        return False


def load_pdf_corpus(path):
    """The FAKE PDF texts a document request may carry, as ``{text: name}``, from an explicit manifest.

    ``{"v": 1, "entries": [{"name", "pdf_sha256", "text_sha256", "text"}]}``, read strictly: exactly those keys, at most
    100 entries, text of at most 200,000 characters, the sha256 fields 64 lowercase hex characters, and sha256 of
    each text (UTF-8) EQUAL to its ``text_sha256`` (a manifest whose hash is wrong refuses to load: nothing is
    half-loaded). It never reads a PDF and never calls anything; the texts are what PDFBox gave the generator. Errors
    name the entry's position, never its text.
    """
    def need(condition, message):
        if not condition:
            raise PdfCorpusError(message)

    try:
        manifest = loads(Path(path).read_bytes())
    except (OSError, ValueError):
        raise PdfCorpusError("The PDF corpus manifest cannot be read as JSON") from None
    need(isinstance(manifest, dict) and {"v", "entries"} <= set(manifest)
         and set(manifest) <= {"v", "entries", "chart_sources", "chart_pages"} and manifest["v"] == 1
         and type(manifest["v"]) is int, "Invalid PDF corpus manifest")
    entries = manifest["entries"]
    # A chart-only manifest may have no document entries; a manifest with neither is refused.
    has_chart = bool(manifest.get("chart_sources") or manifest.get("chart_pages"))
    need(isinstance(entries, list) and (0 < len(entries) or has_chart) and len(entries) <= PDF_CORPUS_MAX_ENTRIES,
         "Invalid PDF corpus entries")
    texts, seen = {}, set()
    for position, entry in enumerate(entries, start=1):
        where = f"PDF corpus entry {position}"
        need(isinstance(entry, dict) and set(entry) == PDF_CORPUS_KEYS, f"{where}: invalid fields")
        name, text = entry["name"], entry["text"]
        need(isinstance(name, str) and re.fullmatch(r"[A-Za-z0-9._ -]{1,80}", name), f"{where}: invalid name")
        for key in ("pdf_sha256", "text_sha256"):
            need(isinstance(entry[key], str) and re.fullmatch(r"[0-9a-f]{64}", entry[key]), f"{where}: invalid {key}")
        need(isinstance(text, str) and text.strip() and len(text) <= PDF_CORPUS_MAX_TEXT, f"{where}: invalid text")
        need(hashlib.sha256(text.encode("utf-8")).hexdigest() == entry["text_sha256"],
             f"{where}: the text does not match its text_sha256")
        need(entry["text_sha256"] not in seen and text not in texts, f"{where}: duplicate entry")
        seen.add(entry["text_sha256"])
        texts[text] = name
    return texts


def load_chart_corpus(path):
    """The FAKE chart-case texts a patient-overview request may carry, from the same explicit manifest.

    ``chart_sources`` ``[{name, case_id, source_id, pdf_sha256, text_sha256, text}]``: the text of one case source (clean,
    or as PDFBox read its one-source PDF). ``chart_pages`` ``[{name, case_id, source_ids, pdf_sha256, text_sha256, text}]``:
    the text PDFBox read from a whole-chart PDF. Read as strictly as the document entries (exact keys, sha256 of every text,
    no duplicates, bounded counts, case and source ids ``[A-Za-z0-9._-]{1,80}``). Returns ``{"sources": {text: (case_id,
    source_id)}, "pages": {text: case_id}}``; both empty when the manifest has no chart lists. The document entries are
    validated by ``load_pdf_corpus`` (a manifest failing either refuses to load).
    """
    def need(condition, message):
        if not condition:
            raise PdfCorpusError(message)

    try:
        manifest = loads(Path(path).read_bytes())
    except (OSError, ValueError):
        raise PdfCorpusError("The PDF corpus manifest cannot be read as JSON") from None
    ident = r"[A-Za-z0-9._-]{1,80}"
    sources, pages, seen = {}, {}, set()
    for key, keys, label in (("chart_sources", CHART_SOURCE_KEYS, "chart source"),
                             ("chart_pages", CHART_PAGE_KEYS, "chart page")):
        entries = manifest.get(key, [])
        need(isinstance(entries, list) and len(entries) <= CHART_CORPUS_MAX_ENTRIES, f"Invalid {key}")
        for position, entry in enumerate(entries, start=1):
            where = f"PDF corpus {label} {position}"
            need(isinstance(entry, dict) and set(entry) == keys, f"{where}: invalid fields")
            text = entry["text"]
            need(isinstance(entry["name"], str) and re.fullmatch(r"[A-Za-z0-9._ -]{1,80}", entry["name"]), f"{where}: invalid name")
            need(isinstance(entry["case_id"], str) and re.fullmatch(ident, entry["case_id"]), f"{where}: invalid case_id")
            for field in ("pdf_sha256", "text_sha256"):
                need(isinstance(entry[field], str) and re.fullmatch(r"[0-9a-f]{64}", entry[field]), f"{where}: invalid {field}")
            need(isinstance(text, str) and text.strip() and len(text) <= PDF_CORPUS_MAX_TEXT, f"{where}: invalid text")
            need(hashlib.sha256(text.encode("utf-8")).hexdigest() == entry["text_sha256"],
                 f"{where}: the text does not match its text_sha256")
            need(text not in seen, f"{where}: duplicate text")
            seen.add(text)
            if key == "chart_sources":
                need(isinstance(entry["source_id"], str) and re.fullmatch(ident, entry["source_id"]), f"{where}: invalid source_id")
                sources[text] = (entry["case_id"], entry["source_id"])
            else:
                ids = entry["source_ids"]
                need(isinstance(ids, list) and 0 < len(ids) <= 50 and all(isinstance(i, str) and re.fullmatch(ident, i) for i in ids)
                     and len(set(ids)) == len(ids), f"{where}: invalid source_ids")
                pages[text] = entry["case_id"]
    return {"sources": sources, "pages": pages}


class SyntheticNotes:
    """Check outgoing text against the committed corpus, including split note portions.

    CARLOS independently verifies the complete chart and authorization. This second
    check prevents a caller's synthetic flag alone from authorizing cloud disclosure.

    ``pdf_texts`` ({text: name}, from ``load_pdf_corpus``) adds the exact texts of FAKE PDFs for the
    single-document operation only; the chart operations still accept only committed notes.
    """
    def __init__(self, pdf_texts=None, chart_corpus=None):
        self.notes, self.labels = committed_notes()
        self.notes = list(self.notes)
        self.pdf_texts = dict(pdf_texts or {})
        chart = chart_corpus or {}
        self.chart_sources = dict(chart.get("sources", {}))
        self.chart_pages = dict(chart.get("pages", {}))

    def document_notes(self):
        """The complete texts a single-document request may carry: every committed note, and the PDF corpus's exact
        texts. ``document_summary.validate_request`` accepts a source whose text EQUALS one of these (never a part of one)."""
        return self.notes + [("pdf:" + name, "", text) for text, name in self.pdf_texts.items()]

    def label_for(self, sources):
        """The host's display name for the one fixture these sources belong to."""
        candidates = {fixture for fixture, date, body in self.notes
                      if any(date == source["date"] and source["text"] in body for source in sources)}
        return self.labels[next(iter(candidates))] if len(candidates) == 1 else None

    def chart_corpus_accepts(self, sources):
        """Whether a chart request's sources are, exactly, FAKE chart-case texts from the loaded corpus: every source in the
        CARLOS note contract (so the shape is checked as for a note), every text EQUAL to a ``chart_sources`` entry of ONE
        case with no source twice, or one source whose text EQUALS a ``chart_pages`` entry. Never a part of a text."""
        if not (self.chart_sources or self.chart_pages) or not sources:
            return False
        for source in sources:
            if not (re.fullmatch(r"demographic-[1-9][0-9]{0,9}", source["patient_id"])
                    and re.fullmatch(r"note-[1-9][0-9]{0,9}", source["id"])
                    and source["title"] == "Signed encounter note (" + source["id"] + ")"):
                return False
        texts = [source["text"] for source in sources]
        if len(sources) == 1 and texts[0] in self.chart_pages:
            return True
        if not all(text in self.chart_sources for text in texts) or len(set(texts)) != len(texts):
            return False
        return len({self.chart_sources[text][0] for text in texts}) == 1

    def validate(self, sources):
        if self.chart_corpus_accepts(sources):
            return
        candidates = {fixture for fixture, _date, _body in self.notes}
        for source in sources:
            require(re.fullmatch(r"demographic-[1-9][0-9]{0,9}", source["patient_id"])
                    and re.fullmatch(r"note-[1-9][0-9]{0,9}", source["id"])
                    and source["title"] == "Signed encounter note (" + source["id"] + ")",
                    "Only the CARLOS synthetic note contract is supported")
            candidates &= {fixture for fixture, date, body in self.notes
                           if date == source["date"] and source["text"] in body}
            require(candidates, "Source does not match the committed synthetic clinical text")


class Gateway:
    def __init__(self, config, transport=api_request, clock=time.monotonic, pdf_corpus=None, bind_host=BIND_HOST):
        """``pdf_corpus`` (a manifest path) is accepted only when the gateway binds a loopback address, and only
        as an explicit argument: the configuration file cannot carry it, and the default is none."""
        self.config = dict(config)
        self.transport, self.clock = transport, clock
        self.prompt = (ROOT / "prompt.txt").read_text()
        self.section_prompt = (ROOT / "section-prompt.txt").read_text()
        self.schema = loads((ROOT / "output-schema.json").read_text())
        if pdf_corpus is not None:
            if not is_loopback(bind_host):
                raise PdfCorpusError("A PDF corpus is accepted only when the gateway binds a loopback address")
            self.allowed = SyntheticNotes(load_pdf_corpus(pdf_corpus), load_chart_corpus(pdf_corpus))
        else:
            self.allowed = SyntheticNotes()
        self.cache = OrderedDict()
        self.cache_lock = threading.Lock()
        self.cache_bytes = 0
        self.cache_hits = 0
        self._run = threading.local()  # A host may send a long chart's passes side by side.
        # Real (non-synthetic) document text is accepted only by a gateway that a private config put in clinic-AI-machine
        # mode AND whose transport is a verified loopback local model for that same model. Decided once, here; no request,
        # route or later setting changes it. The chart routes keep the synthetic check in every mode.
        self.real_text_permitted = (
            self.config.get("upstream") == local_mode.UPSTREAM
            and isinstance(transport, ollama_upstream.OllamaTransport)
            and transport.identity is not None
            and transport.model == self.config.get("model")
            and transport.digest == self.config.get("ollama_digest"))

    @property
    def deadline(self):
        return getattr(self._run, "deadline", None)

    @deadline.setter
    def deadline(self, value):
        self._run.deadline = value

    def validate_output(self, sources, output):
        bundle = {"patient_context": {"id": sources[0]["patient_id"],
                                      "label": "Verified synthetic test fixture", "synthetic": True},
                  "sources": sources, "fact_ledger": []}
        build_artifact(bundle, output, self.config["model"], "gateway-validation",
                       datetime.now(timezone.utc).isoformat(), allow_empty=True)

    def infer(self, sources, section=None):
        remaining = 540 if self.deadline is None else self.deadline - self.clock()
        if remaining <= 0:
            raise DeadlineExceeded("Generation exceeded the gateway time budget; no partial draft accepted")
        content = {"sources": sources}
        instructions = self.prompt
        if section is not None:
            instructions = (self.section_prompt.replace("$SECTION_ID", section)
                            .replace("$TITLE", SECTION_TITLES[section]).replace("$SCOPE", SECTION_SCOPES[section]))
        payload = {"model": self.config["model"], "stream": False,
                   "temperature": self.config["temperature"],
                   "max_tokens": self.config["max_tokens"],
                   "reasoning": ({"enabled": True, "max_tokens": self.config["reasoning_tokens"], "exclude": True}
                                 if self.config["reasoning_tokens"] else {"enabled": False}),
                   "provider": {"only": [self.config["provider"]], "allow_fallbacks": False,
                                "require_parameters": True, "data_collection": "deny", "zdr": True},
                   "messages": [{"role": "system", "content": instructions},
                                {"role": "user", "content": json.dumps(content)}],
                   "response_format": {"type": "json_schema", "json_schema": {
                       "name": "clinical_summary", "strict": True,
                       "schema": openrouter_schema(self.schema, sources, section)}}}
        # Per-process cache; configuration and credentials cannot change during this process.
        key = hashlib.sha256(json.dumps(payload, sort_keys=True).encode("utf-8")).digest()
        now = self.clock()
        with self.cache_lock:
            for expired in [key for key, (expiry, _raw) in self.cache.items() if expiry <= now]:
                self.cache_bytes -= len(self.cache.pop(expired)[1])
            if key in self.cache:
                self.cache.move_to_end(key)
                self.cache_hits += 1
                return loads(self.cache[key][1])
        output = self.complete(payload)
        if self.config["host_merge_duplicates"] and isinstance(output, dict) and isinstance(output.get("claims"), list):
            # Formatting faults are settled and recorded rather than failing the draft, and identical
            # statements are folded with every citation.
            output, merged = host_checks.merge_identical_claims(output)
            output, tolerated = host_checks.tolerate_structure(output, sources)
            with self.cache_lock:
                self.merges = getattr(self, "merges", 0) + merged
                self.tolerated = getattr(self, "tolerated", []) + tolerated
        # The host records cited sources first: an all-cited draft arrives with no reviews at all.
        output = pipeline.complete_coverage(label_source_reviews(output, sources), sources)
        output = normalize_coverage_status(normalize_section_placement(output, sources), sources)
        if section is not None:
            require(all(row["id"] == section for row in output["sections"]), "Unexpected section in scoped pass")
        self.validate_output(sources, output)
        raw = json.dumps(output).encode("utf-8")
        if self.config["cache_seconds"] and len(raw) <= MAX_RESPONSE_BYTES:
            with self.cache_lock:
                self.cache[key] = (self.clock() + self.config["cache_seconds"], raw)
                self.cache_bytes += len(raw)
                while len(self.cache) > 128 or self.cache_bytes > 16 * 1024 * 1024:
                    self.cache_bytes -= len(self.cache.popitem(last=False)[1][1])
        return output

    def complete(self, payload):
        """Shared bounded completion transport; each workflow validates its own output."""
        for attempt in range(3):
            remaining = 540 if self.deadline is None else self.deadline - self.clock()
            if remaining <= 0:
                raise DeadlineExceeded("Generation exceeded the gateway time budget; no partial draft accepted")
            call_config = dict(self.config, timeout_seconds=min(self.config["timeout_seconds"], remaining))
            try:
                result = self.transport(call_config, "chat/completions", payload)
                break
            except RateLimitError as error:
                delay = max(2 ** (attempt + 1), error.retry_after or 0)
                remaining = 540 if self.deadline is None else self.deadline - self.clock()
                if attempt == 2 or delay > MAX_RATE_LIMIT_WAIT_SECONDS or delay >= remaining:
                    raise
                print(f"Provider rate limited; retry {attempt + 1}/2 in {delay}s", flush=True)
                time.sleep(delay)
        if self.deadline is not None and self.clock() >= self.deadline:
            raise DeadlineExceeded("Generation exceeded the gateway time budget; no partial draft accepted")
        require(isinstance(result, dict) and "error" not in result
                and result.get("model") == self.config["model"], "Unexpected model or error response")
        choices = result.get("choices")
        require(isinstance(choices, list) and len(choices) == 1 and isinstance(choices[0], dict),
                "Expected one completion")
        choice = choices[0]
        if choice.get("finish_reason") == "length":
            raise pipeline.OutputLimitError()
        require(choice.get("finish_reason") == "stop", "Incomplete or refused completion")
        message = choice.get("message")
        require(isinstance(message, dict) and not message.get("refusal") and not message.get("tool_calls")
                and isinstance(message.get("content"), str), "Missing assistant JSON")
        return loads(message["content"])

    def run_chart_updates(self, request):
        """Propose updates from verified synthetic source text; never receive or change a chart."""
        self.deadline = self.clock() + 540
        try:
            return chart_updates.run(self.config, request, self.allowed.notes, self.complete)
        except pipeline.OutputLimitError:
            raise UpstreamError("Proposal completion exceeded its output limit; no proposals accepted") from None

    def run_document(self, request):
        """Single-document operation; only a complete committed synthetic note may leave the host."""
        # A host that sends "prescreen": "required" must be able to PROVE the document was screened for instructions to an AI:
        # this gateway refuses (PrescreenFailed "off") when its pre-screen is switched off, and otherwise answers the
        # pre-screen's counts beside the output. A host that sends nothing gets the response it always did. (This block sits above
        # the deadline line, not after the request check, so it never touches the lines other branches change there.)
        required = isinstance(request, dict) and request.get("prescreen") == "required"
        if required and not self.config.get("prescreen"):
            raise prescreen.PrescreenFailed("off")
        attested = {}
        self.deadline = self.clock() + 540
        document_summary.validate_request(request, self.allowed.document_notes(), self.config["request_bytes"],
                                          real_text_permitted=self.real_text_permitted)
        if self.real_text_permitted:
            # The frozen model, checked live before the first call (agent 1's L1 S1): a model pulled or swapped since
            # start-up refuses the document (502) instead of summarising it on unmeasured weights.
            self.transport.live_identity()
        try:
            output = document_distill.run(self.config, request["sources"][0]["text"],
                                          self.complete, protect=True, attest=attested if required else None)
        except pipeline.OutputLimitError:
            raise UpstreamError("Document completion exceeded its output limit; no draft accepted") from None
        if self.real_text_permitted:
            # And again after the last call: an answer produced across a swap is discarded, never returned.
            self.transport.live_identity()
        document_summary.validate_output(output, request["sources"][0]["text"])
        response = {"contract_version": 1, "request_id": request["request_id"],
                    "status": "completed", "output": output}
        if required:
            if not attested:   # Defensive: required and enabled, yet nothing recorded: never claim a screen that did not run.
                raise prescreen.PrescreenFailed("off")
            response["prescreen"] = {key: attested[key] for key in ("sentences", "calls", "flagged", "wrapped")}
        return response

    def run(self, request):
        self.deadline = self.clock() + 540  # Below CARLOS's configured 600-second HTTP timeout.
        validate_request(request)
        require(request["instructions"].strip() == self.prompt.strip()
                and request["output_schema"] == self.schema, "Unexpected prompt or schema")
        self.allowed.validate(request["sources"])  # Before cache lookup or network access.
        # A host calling this operation repairs through the repair operation below, deciding itself
        # what is faulted and what to accept; only the standalone runner repairs inline.
        output = self.generate(request["sources"], repair=False)
        self.validate_output(request["sources"], output)
        return {"contract_version": 1, "request_id": request["request_id"],
                "status": "completed", "output": output}

    def run_repair(self, request):
        """Contract version 2: rewrite the faulted statements a host sends, on the notes they cite."""
        self.deadline = self.clock() + 540
        require(isinstance(request, dict) and set(request) == {"contract_version", "request_id", "workflow",
                "data_classification", "instructions", "statements", "sources"}, "Invalid repair request fields")
        require(request["contract_version"] == REPAIR_CONTRACT_VERSION and request["workflow"] == "patient-overview"
                and request["data_classification"] == "verified-synthetic", "Unsupported repair contract")
        require(isinstance(request["request_id"], str) and request["instructions"] == REPAIR_PROMPT,
                "Unexpected repair instructions")
        uuid.UUID(request["request_id"])
        validate_request({"contract_version": 1, "request_id": request["request_id"], "workflow": request["workflow"],
                          "data_classification": request["data_classification"], "instructions": self.prompt,
                          "output_schema": self.schema, "sources": request["sources"]})
        self.allowed.validate(request["sources"])
        known = {source["id"] for source in request["sources"]}
        statements = request["statements"]
        require(isinstance(statements, list) and 0 < len(statements) <= 64, "Invalid statements")
        for statement in statements:
            require(isinstance(statement, dict) and set(statement) == {"id", "text", "source_ids", "problems"}
                    and re.fullmatch(r"[A-Za-z0-9_-]{1,80}", str(statement["id"]))
                    and isinstance(statement["text"], str) and statement["text"].strip()
                    and isinstance(statement["source_ids"], list) and statement["source_ids"]
                    and set(statement["source_ids"]) <= known
                    and isinstance(statement["problems"], list) and statement["problems"]
                    and all(isinstance(problem, str) and 0 < len(problem) <= 400 for problem in statement["problems"]),
                    "Invalid statement")
        replies = self.rewrite(request["sources"], statements)
        return {"contract_version": REPAIR_CONTRACT_VERSION, "request_id": request["request_id"],
                "status": "completed", "statements": [{"id": cid, "text": text} for cid, text in replies.items()]}

    def generate(self, sources, repair=True):
        def generate_section(section):
            return pipeline.generate(sources, self.prompt, self.schema,
                                     lambda part: self.infer(part, section), self.validate_output,
                                     self.config["request_bytes"])

        if not self.config["section_passes"]:
            return self.repair(sources, generate_section(None)) if repair else generate_section(None)
        # Results often take longest. Start them first; assemble in clinical heading order.
        order = ["results_observations"] + [key for key in SECTION_SCOPES if key != "results_observations"]
        pool = ThreadPoolExecutor(max_workers=self.config["section_workers"])
        try:
            # A copy of this thread's context per section, so CARLOS closing the request still stops its model calls.
            futures = {section: pool.submit(contextvars.copy_context().run, generate_section, section) for section in order}
            merged = pipeline.finish(pipeline.merge([futures[section].result() for section in SECTION_SCOPES], sources), sources)
            return self.repair(sources, merged) if repair else merged
        finally:
            pool.shutdown(wait=True, cancel_futures=True)

    def flagged(self, sources, output):
        """Statements the host can fault, each with a plain reason the model can act on."""
        reasons = {}
        for finding in host_checks.date_findings(output, sources):
            reasons.setdefault(finding["claim_id"], []).append(
                f"asserts the date {finding['asserted']}, which its cited notes do not carry; remove that date, "
                "or use only a date they carry: " + ", ".join(finding["allowed"]))
        for finding in host_checks.dated_event_findings(output, sources):
            reasons.setdefault(finding["claim_id"], []).append(
                f"puts the date {finding['date']} before an event ({finding['verb']}) that its cited notes describe without a "
                "date; that date is the note's, not the event's: write \"per the note of that date\" or leave the date out")
        for finding in host_checks.name_findings(output, sources, self.allowed.label_for(sources)):
            reasons.setdefault(finding["claim_id"], []).append(
                "names a person or gives a patient identifier (" + ", ".join(finding["terms"])
                + "); refer to people by role only and omit identifiers")
        for finding in host_checks.undocumented_changes(output, sources, host_checks.configured_classes()):
            reasons.setdefault(finding["claim_id"], []).append(
                "describes a switch or change between " + " and ".join(finding["drugs"])
                + " that no note records; state only what each note records")
        for longer, shorter, _jaccard, _containment in host_checks.near_duplicates(output):
            reasons.setdefault(shorter, []).append(
                f"restates statement {longer}, which is in another section; return it only if it adds a "
                "distinct fact, otherwise omit it")
        return {cid: rs for cid, rs in reasons.items() if not cid.startswith("host-")}

    def rewrite(self, sources, statements):
        """The model call behind repair: faulted statements in, {id: text} out. The caller decides acceptance."""
        ids = [statement["id"] for statement in statements]
        cited = {sid for statement in statements for sid in statement["source_ids"]}
        request = {"statements": statements, "sources": [source for source in sources if source["id"] in cited]}
        schema = {"type": "object", "additionalProperties": False, "required": ["statements"],
                  "properties": {"statements": {"type": "array", "items": {
                      "type": "object", "additionalProperties": False, "required": ["id", "text"],
                      "properties": {"id": {"type": "string", "enum": ids},
                                     "text": {"type": "string", "minLength": 1}}}}}}
        payload = {"model": self.config["model"], "stream": False, "temperature": self.config["temperature"],
                   "max_tokens": 2048, "reasoning": {"enabled": False},
                   "provider": {"only": [self.config["provider"]], "allow_fallbacks": False,
                                "require_parameters": True, "data_collection": "deny", "zdr": True},
                   "messages": [{"role": "system", "content": REPAIR_PROMPT},
                                {"role": "user", "content": json.dumps(request)}],
                   "response_format": {"type": "json_schema", "json_schema": {
                       "name": "statement_repair", "strict": True, "schema": schema}}}
        for attempt in range(3):
            remaining = 540 if self.deadline is None else self.deadline - self.clock()
            require(remaining > 10, "No time left for repair")
            try:
                result = self.transport(dict(self.config, timeout_seconds=min(self.config["timeout_seconds"], remaining)),
                                        "chat/completions", payload)
                break
            except RateLimitError as error:
                # A repair follows a generation call closely, which some providers rate limit.
                delay = max(2 ** (attempt + 1), error.retry_after or 0)
                if attempt == 2 or delay > MAX_RATE_LIMIT_WAIT_SECONDS or delay > remaining - 10:
                    raise
                print(f"Provider rate limited repair; retry {attempt + 1}/2 in {delay}s", flush=True)
                time.sleep(delay)
        choice = result["choices"][0]
        require(choice.get("finish_reason") == "stop", "Incomplete repair")
        replies = loads(choice["message"]["content"])["statements"]
        require(isinstance(replies, list) and all(isinstance(r, dict) and r.get("id") in ids
                                                 and isinstance(r.get("text"), str) and r["text"].strip()
                                                 and "\n" not in r["text"] and "\r" not in r["text"] for r in replies),
                "Invalid repair")
        return {reply["id"]: reply["text"].strip() for reply in replies}

    def repair(self, sources, output):
        """One small call to rewrite only the statements the host faulted. Never rewrites silently:
        a repaired statement keeps its citations and takes the ID prefix repaired-."""
        if not self.config["host_repair"]:
            return output
        flagged = self.flagged(sources, output)
        if not flagged:
            return output
        by_id = {claim["id"]: claim for claim in output["claims"]}
        statements = [{"id": cid, "text": by_id[cid]["text"], "source_ids": by_id[cid]["source_ids"],
                       "problems": reasons} for cid, reasons in flagged.items()]
        try:
            replacement = self.rewrite(sources, statements)
        except (UpstreamError, ValueError, KeyError, IndexError, TypeError):
            return output  # The faulted statements stay as they were, with their warnings.
        repaired = copy.deepcopy(output)
        for claim in repaired["claims"]:
            if claim["id"] in replacement and replacement[claim["id"]]:
                claim["text"] = replacement[claim["id"]]
        # A repair counts only if the host can no longer fault that statement; otherwise keep the original.
        still = self.flagged(sources, repaired)
        for claim in repaired["claims"]:
            if claim["id"] in replacement and claim["id"] in still:
                claim["text"] = by_id[claim["id"]]["text"]
        omitted = {cid for cid in flagged if cid not in replacement
                   and any("restates statement" in reason for reason in flagged[cid])}
        if omitted:
            host_checks._drop_claims(repaired, omitted)
        for claim in repaired["claims"]:
            if claim["id"] in replacement and claim["text"] != by_id[claim["id"]]["text"]:
                claim["id"] = "repaired-" + claim["id"]
        for section in repaired["sections"]:
            section["claim_ids"] = [("repaired-" + cid) if any(c["id"] == "repaired-" + cid for c in repaired["claims"])
                                    else cid for cid in section["claim_ids"]]
        repaired = pipeline.complete_coverage(repaired, sources)
        try:
            self.validate_output(sources, repaired)
        except ValueError:
            return output
        self.repairs = getattr(self, "repairs", 0) + 1
        self.repaired_statements = getattr(self, "repaired_statements", 0) + sum(
            1 for claim in repaired["claims"] if claim["id"].startswith("repaired-"))
        return repaired


def handler_for(gateway):
    class Handler(BaseHTTPRequestHandler):
        def log_message(self, *_args):
            pass

        def respond(self, status, value):
            raw = json.dumps(value).encode("utf-8")
            self.send_response(status)
            self.send_header("Content-Type", "application/json")
            self.send_header("Cache-Control", "no-store")
            self.send_header("Content-Length", str(len(raw)))
            self.end_headers()
            self.wfile.write(raw)

        def do_GET(self):
            if gateway.config.get("upstream") == local_mode.UPSTREAM:
                # What CARLOS checks before it sends real text (design v2 section 3): fixed fields, no document data.
                self.respond(200 if self.path == "/health" else 404,
                             local_mode.health(gateway) if self.path == "/health" else {"error": "Not found"})
                return
            self.respond(200 if self.path == "/health" else 404,
                         {"service": "carlos-openrouter-synthetic", "model": gateway.config["model"],
                          "provider": gateway.config["provider"],
                          "document_mode": "balanced-reviewed",
                          "temperature": gateway.config["temperature"],
                          "request_bytes": gateway.config["request_bytes"],
                          "reasoning_tokens": gateway.config["reasoning_tokens"],
                          "section_passes": gateway.config["section_passes"],
                          "section_workers": gateway.config["section_workers"],
                          "cache_hits": gateway.cache_hits} if self.path == "/health" else {"error": "Not found"})

        def do_POST(self):
            self.connection.settimeout(10)
            if self.path not in (PATH, PATH + "/repair", document_summary.PATH, chart_updates.PATH):
                self.respond(404, {"error": "Not found"})
                return
            try:
                lengths = self.headers.get_all("Content-Length", [])
                require(len(lengths) == 1 and not self.headers.get("Transfer-Encoding"), "Invalid framing")
                length = int(lengths[0])
                require(0 < length <= MAX_REQUEST_BYTES, "Invalid request size")
                raw = self.rfile.read(length)
                require(len(raw) == length, "Incomplete request")
                started, hits = time.monotonic(), gateway.cache_hits
                operation = (gateway.run_chart_updates if self.path == chart_updates.PATH else
                             gateway.run_document if self.path == document_summary.PATH else
                             gateway.run_repair if self.path.endswith("/repair") else gateway.run)
                # Local mode: when CARLOS closes the connection while the model works (its deadline, or a user who
                # cancelled), the model call is stopped and nothing is answered (L1 follow-up; pairs with #6503).
                cancel = ollama_upstream.Cancel()
                local = gateway.config.get("upstream") == local_mode.UPSTREAM
                try:
                    with (local_mode.stop_when_client_leaves(self.connection, cancel) if local
                          else contextlib.nullcontext()), \
                            (ollama_upstream.cancel_scope(cancel) if local else contextlib.nullcontext()):
                        output = operation(loads(raw))
                except Exception:
                    if not cancel.fired:
                        raise   # Not a stop: answered by the handlers below exactly as before.
                if cancel.fired:   # CARLOS has gone: whatever the model or the checks gave is dropped, unanswered.
                    print(ollama_upstream.STOPPED + "; nothing answered", flush=True)
                    return
                require(len(json.dumps(output).encode("utf-8")) <= MAX_RESPONSE_BYTES, "Oversized output")
                self.respond(200, output)
                if self.path.endswith("/repair"):
                    print(f"Completed repair of {len(output['statements'])} statement(s) in "
                          f"{time.monotonic() - started:.1f}s", flush=True)
                else:
                    print(f"Completed pass in {time.monotonic() - started:.1f}s; "
                          f"cache hits: {gateway.cache_hits - hits}", flush=True)
            except prescreen.PrescreenFailed as failed:
                # Before the generic ValueError and UpstreamError answers: a host that asked for the pre-screen is told, with
                # a fixed code, that the safety check could not complete (or that the shared time budget ran out in it).
                print("Pre-screen failed (" + failed.reason + "); nothing accepted", flush=True)
                if failed.reason == "deadline":
                    self.respond(504, {"error": "deadline"})
                else:
                    self.respond(422, {"error": "prescreen_failed", "reason": failed.reason})
            except DeadlineExceeded as error:
                print(str(error), flush=True)
                self.respond(504, {"error": "deadline"})
            except (UpstreamError, ollama_upstream.LocalUpstreamError) as error:
                print(str(error), flush=True)  # Fixed diagnostics, never upstream body or credential.
                self.respond(502, {"error": "Model service unavailable; see local gateway status"})
            except (ValueError, TypeError, KeyError, OSError):
                print("Request or generated draft failed validation; nothing accepted", flush=True)
                try:
                    self.respond(400, {"error": "Request or generated draft failed validation"})
                except OSError:
                    pass
    return Handler


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("command", choices=("configure", "check", "serve"))
    parser.add_argument("--config", type=Path)
    parser.add_argument("--model", default=DEFAULTS["model"])
    parser.add_argument("--provider", default=DEFAULTS["provider"])
    parser.add_argument("--cache-seconds", type=int, default=DEFAULTS["cache_seconds"])
    parser.add_argument("--temperature", type=float, default=DEFAULTS["temperature"])
    parser.add_argument("--request-bytes", type=int, default=DEFAULTS["request_bytes"])
    parser.add_argument("--reasoning-tokens", type=int, default=DEFAULTS["reasoning_tokens"])
    parser.add_argument("--section-passes", action=argparse.BooleanOptionalAction, default=DEFAULTS["section_passes"])
    parser.add_argument("--section-workers", type=int, default=DEFAULTS["section_workers"])
    parser.add_argument("--pdf-corpus", type=Path, help="serve only: a manifest of FAKE PDF texts the single-document "
                        "operation may also carry (loopback only; never part of the configuration file)")
    args = parser.parse_args()
    path = args.config or runtime_directory() / "openrouter/config.json"
    try:
        require(args.pdf_corpus is None or args.command == "serve", "--pdf-corpus is for serve only")
        if args.command == "configure":
            require(sys.stdin.isatty(), "Run configure in an interactive terminal for hidden key entry")
            config = dict(DEFAULTS, model=args.model, provider=args.provider,
                          cache_seconds=args.cache_seconds,
                          temperature=args.temperature, request_bytes=args.request_bytes,
                          reasoning_tokens=args.reasoning_tokens,
                          section_passes=args.section_passes,
                          section_workers=args.section_workers,
                          api_key=getpass.getpass("OpenRouter API key (hidden): ").strip())
            # Validate before replacing a working configuration.
            with tempfile.TemporaryDirectory() as temporary:
                trial = Path(temporary) / "config.json"
                private_write(trial, json.dumps(config))
                read_config(trial)
            private_write(path, json.dumps(config, indent=2) + "\n")
            print(f"Saved private configuration to {path}. Key was not printed.")
            return
        config = read_config(path)
        if config.get("upstream") == local_mode.UPSTREAM:
            # The clinic AI machine: the model is checked (listed, frozen digest, not cloud or remote) before any listener
            # opens, and the only listener is mutual TLS at the configured private address.
            transport = ollama_upstream.OllamaTransport(config["ollama_url"], config["model"], config["ollama_digest"],
                                                        config["seed"])
            if args.command == "check":
                print(f"Local model verified: {config['model']} digest {config['ollama_digest'][:12]}; "
                      f"Ollama {transport.identity['ollama_version']}. No document text was sent.")
                return
            require(args.command == "serve", "configure writes an OpenRouter config; write a local config by hand")
            gateway = Gateway(config, transport=transport)
            require(gateway.real_text_permitted, "The local model could not be verified")
            with local_mode.MutualTLSServer(config, handler_for(gateway)) as server:
                print(f"Clinic AI gateway (local model): {config['listen_address']}:{config['port']} mutual TLS / "
                      f"{config['model']}@{config['ollama_digest'][:12]}; pre-screen on. Keep this terminal open.",
                      flush=True)
                try:
                    server.serve_forever()
                except KeyboardInterrupt:
                    pass
            return
        if args.command == "check":
            result = api_request(config, "key")
            require(isinstance(result.get("data"), dict), "Invalid key-check response")
            print("API key accepted. No model inference requested; model access is checked on generation.")
            return
        gateway = Gateway(config, pdf_corpus=args.pdf_corpus, bind_host=BIND_HOST)
        if args.pdf_corpus is not None:
            # Names only, never a text.
            print(f"PDF corpus: {len(gateway.allowed.pdf_texts)} FAKE documents: "
                  + ", ".join(sorted(gateway.allowed.pdf_texts.values())), flush=True)
        with ThreadingHTTPServer((BIND_HOST, config["port"]), handler_for(gateway)) as server:
            print(f"OpenRouter synthetic gateway: {BIND_HOST}:{config['port']} / {config['model']}; "
                  f"provider {config['provider']}; "
                  f"memory cache {config['cache_seconds']}s. Keep this terminal open.", flush=True)
            try:
                server.serve_forever()
            except KeyboardInterrupt:
                pass
    except (OSError, ValueError, TypeError, KeyError, UpstreamError, ollama_upstream.LocalUpstreamError) as error:
        # Config/OS exceptions can contain private content; only upstream's fixed messages are safe.
        safe = (UpstreamError, PdfCorpusError, ollama_upstream.LocalUpstreamError, local_mode.ConfigError)  # fixed texts only
        message = (str(error) if isinstance(error, safe)
                   else "Check the config, permissions, fixture files and port availability.")
        parser.exit(1, message + "\n")


if __name__ == "__main__":
    main()
