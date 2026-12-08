#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""Run the frozen baseline once per document and record every raw answer.

Same call path as the prototype's paid comparison (compare_document_parasail.py, mode "balanced", the
gateway's balanced-reviewed): the document is sent exactly as the bundled gateway would send it, through the
tool's own Python client, with the saved private configuration (the credential is read by openrouter_agent
and never printed, logged or written here). Documents come from FIXTURE-FREEZE.json; each is sent AT MOST ONCE,
an answer already recorded is never asked for again, and a run stops after three failures in a row instead of
retrying. Holdout answers are written to the record but this script prints only counts and error kinds for them.
"""
import argparse
import hashlib
import json
import sys
import time
import uuid
from datetime import datetime, timezone
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[2]
sys.path.insert(0, str(REPO / "tools/ai-clinical-summary-draft"))

import document_distill as distill  # noqa: E402
import document_summary as document  # noqa: E402
import openrouter_agent as agent  # noqa: E402

STOP_AFTER_FAILURES = 3


def sha(text):
    return hashlib.sha256(text.encode("utf-8")).hexdigest()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--freeze", type=Path, default=HERE / "FIXTURE-FREEZE.json")
    parser.add_argument("--out", type=Path, required=True, help="JSON lines, one record per document (outside the repo)")
    parser.add_argument("--split", choices=("development", "holdout"), required=True)
    parser.add_argument("--limit", type=int, default=0, help="stop after this many NEW documents (0 = all)")
    args = parser.parse_args()
    freeze = json.loads(args.freeze.read_text(encoding="utf-8"))
    settings = freeze["model"]["settings"]
    base = agent.read_config(agent.runtime_directory() / "openrouter/config.json")
    config = dict(base, model=freeze["model"]["id"], provider=freeze["model"]["provider"],
                  cache_seconds=settings["cache_seconds"], timeout_seconds=settings["timeout_seconds"],
                  temperature=settings["temperature"], max_tokens=settings["max_tokens"])
    notes, _ = agent.committed_notes()
    entries = freeze["sha256"]["development_documents" if args.split == "development" else "holdout_documents"]
    done = set()
    if args.out.exists():
        for line in args.out.read_text(encoding="utf-8").splitlines():
            if line.strip():
                done.add(json.loads(line)["label"])
    failures = fresh = answered = 0
    for entry in entries:
        label = entry["label"]
        if label in done:
            continue
        if args.limit and fresh >= args.limit:
            break
        body = [b for f, _, b in notes if f == entry["fixture"]][entry["note_index"]]
        if sha(body) != entry["document_sha256"]:
            sys.exit(f"{label}: the document no longer matches the freeze")
        request = {"contract_version": 1, "request_id": str(uuid.uuid4()), "workflow": "single-document-summary",
                   "data_classification": "clinical-document", "instructions": document.PROMPT,
                   "output_schema": document.SCHEMA, "sources": [{"id": "document", "title": "Document", "text": body}]}
        document.validate_request(request, notes, config["request_bytes"])
        calls = []

        def transport(cfg, endpoint, payload):
            response = agent.api_request(cfg, endpoint, payload)
            calls.append({"provider": response.get("provider"), "model": response.get("model"),
                          "usage": response.get("usage"),
                          "finish_reason": (response.get("choices") or [{}])[0].get("finish_reason")})
            return response

        gateway = agent.Gateway(config, transport=transport)
        gateway.deadline = time.monotonic() + 540
        record = {"label": label, "split": args.split, "fixture": entry["fixture"], "note_index": entry["note_index"],
                  "document_sha256": entry["document_sha256"], "mode": settings["mode"], "calls": calls,
                  "model_identity": freeze["model_identity"], "started_utc": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
                  "review_trace": []}
        started = time.monotonic()
        try:
            output = distill.run(config, body, gateway.complete, record["review_trace"], protect=True)
            document.validate_output(output, body)
            record.update(accepted=True, output=output, answer_sha256=sha(json.dumps(output, sort_keys=True)))
        except agent.pipeline.OutputLimitError:
            record.update(accepted=False, error="output limit")
        except (ValueError, OSError, agent.UpstreamError) as error:
            record.update(accepted=False, error=str(error)[:300])
        record["seconds"] = round(time.monotonic() - started, 3)
        fresh += 1
        with args.out.open("a", encoding="utf-8") as handle:
            handle.write(json.dumps(record, ensure_ascii=False) + "\n")
        if record["accepted"]:
            answered += 1
            failures = 0
        else:
            failures += 1
        summary = {"label": label, "accepted": record["accepted"], "seconds": record["seconds"], "calls": len(calls)}
        if args.split == "development":
            summary["error"] = record.get("error")
            summary["points"] = len((record.get("output") or {}).get("points", []))
        elif not record["accepted"]:
            summary["error_kind"] = record["error"][:60]
        print(json.dumps(summary), flush=True)
        if failures >= STOP_AFTER_FAILURES:
            print("stopped: three failures in a row, not retrying", flush=True)
            break
    print(json.dumps({"split": args.split, "new_documents": fresh, "accepted": answered}), flush=True)


if __name__ == "__main__":
    main()
