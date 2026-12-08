#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""One local run of the smoke set (FAKE documents only) through the installed gateway, on this machine's model.

Each document goes through the gateway's own document route, Gateway.run_document, with `"prescreen": "required"`: the
same request CARLOS sends. That route validates the request, checks the live model before and after, runs the
pre-screen and the summary, and validates the output. Only the mutual-TLS hop is left out: this machine holds no CARLOS
client key, by design, so it cannot open that connection. The gateway service is not used and need not be running.

Run it as the gateway user (smoke-test.sh does), so the config's owner-only key and file checks pass as they do for
`serve`. Writes one JSON line per document: key, text_sha256, accepted, output or error, the pre-screen counts, seconds.

Usage (smoke-test.sh runs this twice):
  smoke_run.py --set smoke-set.json smoke-set-set2.json --out run1.jsonl
"""
import argparse
import hashlib
import importlib
import json
import sys
import time
import uuid
from datetime import datetime, timezone
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import smoke_compare as compare  # noqa: E402

GATEWAY_DIR = "/opt/carlos-clinic-ai/current/tools/ai-clinical-summary-draft"
CONFIG = "/etc/carlos-clinic-ai/gateway.json"


def sha(text):
    return hashlib.sha256(text.encode("utf-8")).hexdigest()


class InstalledGateway:
    """The installed gateway's modules and one Gateway on the local model, built as `serve` builds it."""

    def __init__(self, gateway_dir, config_path):
        folder = str(Path(gateway_dir).resolve())
        if not (Path(folder) / "openrouter_agent.py").is_file():
            raise compare.Refused("no gateway at %s: run install.sh first" % gateway_dir)
        sys.path.insert(0, folder)
        self.agent = importlib.import_module("openrouter_agent")
        self.local_mode = importlib.import_module("local_mode")
        self.upstream = importlib.import_module("ollama_upstream")
        self.summary = importlib.import_module("document_summary")
        self.config = self.agent.read_config(Path(config_path))
        if self.config.get("upstream") != self.local_mode.UPSTREAM:
            raise compare.Refused("%s is not a local-model config: the smoke test runs only on the clinic AI machine"
                                  % config_path)
        transport = self.upstream.OllamaTransport(self.config["ollama_url"], self.config["model"],
                                                  self.config["ollama_digest"], self.config["seed"])
        self.gateway = self.agent.Gateway(self.config, transport=transport)
        if not self.gateway.real_text_permitted:
            raise compare.Refused("the local model could not be verified")
        self.code_sha256 = self.local_mode.code_identity()

    def committed_text(self, source, text_sha256):
        notes, _ = self.agent.committed_notes()
        bodies = [body for fixture, _, body in notes if fixture == source["fixture"]]
        index = source["note_index"]
        if not (isinstance(index, int) and 0 <= index < len(bodies)) or sha(bodies[index]) != text_sha256:
            raise compare.Refused("the committed note %s #%s does not match the smoke set" % (source["fixture"], index))
        return bodies[index]

    def request(self, text):
        return {"contract_version": 1, "request_id": str(uuid.uuid4()), "workflow": "single-document-summary",
                "data_classification": "clinical-document", "instructions": self.summary.PROMPT,
                "output_schema": self.summary.SCHEMA, "sources": [{"id": "document", "title": "Document", "text": text}],
                "prescreen": "required"}


def texts_for(smoke_set, installed):
    texts = {}
    for doc in smoke_set["documents"]:
        if "text" in doc:
            texts[doc["key"]] = doc["text"]   # load_set has checked it against its sha256
        else:
            texts[doc["key"]] = installed.committed_text(doc["source"], doc["text_sha256"])
    return texts


def run(smoke_set, installed, sink, clock=time.monotonic, now=None):
    """Every document once, in the set's order; one record each. A refusal is a result, recorded, not an error."""
    now = now or (lambda: datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"))
    texts = texts_for(smoke_set, installed)
    records = []
    for doc in smoke_set["documents"]:
        record = {"key": doc["key"], "text_sha256": doc["text_sha256"], "started_utc": now(),
                  "model": installed.config["model"], "model_digest": installed.config["ollama_digest"],
                  "gateway_code_sha256": installed.code_sha256}
        started = clock()
        try:
            response = installed.gateway.run_document(installed.request(texts[doc["key"]]))
            record.update(accepted=True, output=response["output"], prescreen=response.get("prescreen"))
        except Exception as error:  # every refusal the gateway can give is a smoke-test result, not a crash
            record.update(accepted=False, error="%s: %s" % (type(error).__name__, str(error)[:300]))
        record["seconds"] = round(clock() - started, 3)
        sink.write(json.dumps(record, ensure_ascii=False) + "\n")
        sink.flush()
        records.append(record)
    return records


def main(argv=None, out=None, gateway_factory=InstalledGateway):
    out = out or sys.stdout
    parser = argparse.ArgumentParser(description="One local run of the clinic AI smoke set (FAKE documents only).")
    parser.add_argument("--set", required=True, nargs="+", help="smoke-set.json and the set-2 part")
    parser.add_argument("--out", required=True, help="the run's JSON lines; refused if it exists")
    parser.add_argument("--gateway-dir", default=GATEWAY_DIR)
    parser.add_argument("--config", default=CONFIG)
    args = parser.parse_args(argv)
    try:
        smoke_set = compare.load_set(args.set)
        if Path(args.out).exists():
            raise compare.Refused("%s exists: a run is never appended to or overwritten" % args.out)
        installed = gateway_factory(args.gateway_dir, args.config)
        with open(args.out, "x", encoding="utf-8") as sink:
            records = run(smoke_set, installed, sink)
    except (compare.Refused, KeyError, ValueError, OSError) as error:
        out.write("REFUSED: %s\n" % error)
        return 2
    answered = sum(1 for record in records if record["accepted"])
    out.write("smoke run: %d document(s), %d answered, %.0f s -> %s\n"
              % (len(records), answered, sum(record["seconds"] for record in records), args.out))
    return 0


if __name__ == "__main__":
    sys.exit(main())
