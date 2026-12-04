#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""M6: the frozen DEVELOPMENT documents, as the text CARLOS's PDF extractor reads from their FAKE corpus PDFs,
through the same prototype pipeline and the gateway's loopback-only --pdf-corpus allow-list.

Same settings as run_candidate.py (the freeze's), one request per document, every raw answer recorded, no retry,
stop after three failures in a row, one cost line to the required `--runs-log` (real runs:
/root/supervisor/carlos-ai-runs.log; checked before anything is read or sent). The text sent is an
entry of the corpus manifest, checksum-verified at load; the gateway refuses any other text before a request.
Development only: this script refuses the holdout.

  run_pdf_candidate.py --manifest MANIFEST --plan corpus-plan.json --model qwen/qwen3.5-35b-a3b --provider parasail \
      --name M6-pdf-run1 --out FILE.jsonl --runs-log /root/supervisor/carlos-ai-runs.log
"""
import argparse
import hashlib
import json
import os
import sys
import time
import uuid
from datetime import datetime, timezone
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
sys.path.insert(0, os.environ.get("CARLOS_DRAFT_TOOLS") or str(REPO / "tools/ai-clinical-summary-draft"))

import document_distill as distill  # noqa: E402
import document_summary as document  # noqa: E402
import openrouter_agent as agent  # noqa: E402

# For the help text only: the log is always named by --runs-log (supervisor, 4 Dec: no tool reaches the real log by default).
RUNS_LOG = Path("/root/supervisor/carlos-ai-runs.log")
STOP_AFTER_FAILURES = 3


def sha(text):
    return hashlib.sha256(text.encode("utf-8")).hexdigest()


def runs_log_ready(path):
    """The run log, checked at the START: its folder exists and it opens for append, or the run is refused before anything
    is read or sent (the line is appended only after the run). The same check as m8's common.runs_log_ready."""
    path = Path(path)
    if not path.parent.is_dir():
        sys.exit(f"--runs-log: the folder {path.parent} does not exist; nothing was read or sent")
    try:
        with path.open("a", encoding="utf-8"):
            pass
    except OSError as error:
        sys.exit(f"--runs-log: {path} cannot be opened for append ({type(error).__name__}); nothing was read or sent")
    return path


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--manifest", type=Path, required=True)
    parser.add_argument("--plan", type=Path, required=True)
    parser.add_argument("--model", required=True)
    parser.add_argument("--provider", required=True)
    parser.add_argument("--name", required=True)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--limit", type=int, default=0)
    parser.add_argument("--layouts", default="", help="comma list of layouts to run (default all)")
    parser.add_argument("--runs-log", type=Path, required=True, metavar="FILE",
                        help=f"the run log the cost line is appended to (real runs: {RUNS_LOG})")
    args = parser.parse_args()
    args.runs_log = runs_log_ready(args.runs_log)
    freeze = json.loads((HERE.parent / "FIXTURE-FREEZE.json").read_text(encoding="utf-8"))
    dev = {(e["fixture"], e["note_index"]): e for e in freeze["sha256"]["development_documents"]}
    plan = {row["name"]: row for row in json.loads(args.plan.read_text(encoding="utf-8"))}
    corpus = json.loads(args.manifest.read_text(encoding="utf-8"))
    settings = freeze["model"]["settings"]
    base = agent.read_config(agent.runtime_directory() / "openrouter/config.json")
    config = dict(base, model=args.model, provider=args.provider, cache_seconds=settings["cache_seconds"],
                  timeout_seconds=settings["timeout_seconds"], temperature=settings["temperature"],
                  max_tokens=settings["max_tokens"])
    identity = (f"openrouter:{args.model}:{args.provider}:temp{settings['temperature']}:reasoning"
                f"{settings['reasoning_tokens']}:predict{settings['max_tokens']}:{settings['mode']}:pdf-corpus")
    wanted = {x for x in args.layouts.split(",") if x}
    done = set()
    if args.out.exists():
        done = {json.loads(l)["name"] for l in args.out.read_text(encoding="utf-8").splitlines() if l.strip()}
    failures = fresh = answered = calls_total = 0
    cost = 0.0
    started_all = time.monotonic()
    for entry in corpus["entries"]:
        row = plan.get(entry["name"])
        if row is None or (row["fixture"], row["note_index"]) not in dev:
            continue  # never a held-back or unknown document
        if wanted and row["layout"] not in wanted:
            continue
        if entry["name"] in done:
            continue
        if args.limit and fresh >= args.limit:
            break
        body = entry["text"]
        if sha(body) != entry["text_sha256"]:
            sys.exit(f"{entry['name']}: the text no longer matches the manifest")
        request = {"contract_version": 1, "request_id": str(uuid.uuid4()), "workflow": "single-document-summary",
                   "data_classification": "clinical-document", "instructions": document.PROMPT,
                   "output_schema": document.SCHEMA, "sources": [{"id": "document", "title": "Document", "text": body}]}
        calls = []

        def transport(cfg, endpoint, payload):
            response = agent.api_request(cfg, endpoint, payload)
            calls.append({"provider": response.get("provider"), "model": response.get("model"),
                          "usage": response.get("usage"),
                          "finish_reason": (response.get("choices") or [{}])[0].get("finish_reason")})
            return response

        gateway = agent.Gateway(config, transport=transport, pdf_corpus=args.manifest)
        document.validate_request(request, gateway.allowed.document_notes(), config["request_bytes"])
        gateway.deadline = time.monotonic() + 540
        record = {"name": entry["name"], "layout": row["layout"], "split": "development", "fixture": row["fixture"],
                  "note_index": row["note_index"], "source_sha256": row["source_sha256"],
                  "pdf_sha256": entry["pdf_sha256"], "text_sha256": entry["text_sha256"], "mode": settings["mode"],
                  "calls": calls, "model_identity": identity, "run": args.name,
                  "started_utc": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"), "review_trace": []}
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
        calls_total += len(calls)
        cost += sum((c.get("usage") or {}).get("cost", 0) or 0 for c in calls)
        with args.out.open("a", encoding="utf-8") as handle:
            handle.write(json.dumps(record, ensure_ascii=False) + "\n")
        answered += bool(record["accepted"])
        # The structural refusal (a document with no recognisable sections) is an outcome, not a failing run.
        refused_by_design = (record.get("error") or "").startswith("This document could not be summarised")
        failures = 0 if record["accepted"] or refused_by_design else failures + 1
        print(json.dumps({"name": entry["name"], "layout": row["layout"], "accepted": record["accepted"],
                          "seconds": record["seconds"], "calls": len(calls), "error": record.get("error")}), flush=True)
        if failures >= STOP_AFTER_FAILURES:
            print("stopped: three failures in a row, not retrying", flush=True)
            break
    line = (f"{datetime.now(timezone.utc).strftime('%Y-%m-%dT%H:%M:%SZ')} agent3 {args.name} {identity} "
            f"split=development documents={fresh} answered={answered} calls={calls_total} "
            f"cost_usd={cost:.5f} seconds={time.monotonic() - started_all:.0f}\n")
    with args.runs_log.open("a", encoding="utf-8") as handle:
        handle.write(line)
    print(line.strip())


if __name__ == "__main__":
    main()
