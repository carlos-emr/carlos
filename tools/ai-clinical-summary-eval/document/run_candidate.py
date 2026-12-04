#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""Run the SAME frozen documents and the SAME prototype pipeline on another model (or provider), once per document.

Not part of the freeze v1 (a different model is a new candidate, never a re-run): it reads the documents from
FIXTURE-FREEZE.json, sends nothing but those committed FAKE notes, records every raw answer, stops after three
failures in a row, and appends one cost line to the required `--runs-log` (real runs: /root/supervisor/carlos-ai-runs.log;
checked before anything is read or sent). The credential is read by openrouter_agent from its private config and is never
printed or written here.
Usage: run_candidate.py --split development --model qwen/qwen3.5-9b --provider parasail --name M4-9b --out FILE.jsonl
       --runs-log /root/supervisor/carlos-ai-runs.log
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
REPO = HERE.parents[2]
# The candidate's gateway code: CARLOS_DRAFT_TOOLS names another worktree's tools/ai-clinical-summary-draft (a candidate
# branch); without it, this worktree's own is used (the baseline).
sys.path.insert(0, os.environ.get("CARLOS_DRAFT_TOOLS") or str(REPO / "tools/ai-clinical-summary-draft"))

import document_distill as distill  # noqa: E402
try:  # the examination option of the add-back step (carlos #6451), for the length measurement only
    import section_sentences  # noqa: E402
    if os.environ.get("CARLOS_SECTION_HEADINGS") == "exam":
        section_sentences.HEADINGS = section_sentences.EXAM
except ImportError:  # a baseline checkout has no such step
    pass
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
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--split", choices=("development", "holdout"), required=True)
    parser.add_argument("--model", required=True)
    parser.add_argument("--provider", required=True)
    parser.add_argument("--name", required=True, help="short run name for the cost log")
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--limit", type=int, default=0)
    parser.add_argument("--runs-log", type=Path, required=True, metavar="FILE",
                        help=f"the run log the cost line is appended to (real runs: {RUNS_LOG})")
    args = parser.parse_args()
    args.runs_log = runs_log_ready(args.runs_log)
    if args.split == "holdout":
        sys.exit("the holdout runs only for a frozen candidate (M8); not from this script without that decision")
    freeze = json.loads((HERE / "FIXTURE-FREEZE.json").read_text(encoding="utf-8"))
    settings = freeze["model"]["settings"]
    base = agent.read_config(agent.runtime_directory() / "openrouter/config.json")
    config = dict(base, model=args.model, provider=args.provider, cache_seconds=settings["cache_seconds"],
                  timeout_seconds=settings["timeout_seconds"], temperature=settings["temperature"],
                  max_tokens=settings["max_tokens"])
    identity = (f"openrouter:{args.model}:{args.provider}:temp{settings['temperature']}:reasoning"
                f"{settings['reasoning_tokens']}:predict{settings['max_tokens']}:{settings['mode']}")
    notes, _ = agent.committed_notes()
    done = set()
    if args.out.exists():
        done = {json.loads(l)["label"] for l in args.out.read_text(encoding="utf-8").splitlines() if l.strip()}
    failures = fresh = answered = 0
    cost = 0.0
    calls_total = 0
    started_all = time.monotonic()
    for entry in freeze["sha256"]["development_documents"]:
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
                  "model_identity": identity, "run": args.name,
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
        failures = 0 if record["accepted"] else failures + 1
        print(json.dumps({"label": label, "accepted": record["accepted"], "seconds": record["seconds"],
                          "calls": len(calls), "error": record.get("error")}), flush=True)
        if failures >= STOP_AFTER_FAILURES:
            print("stopped: three failures in a row, not retrying", flush=True)
            break
    line = (f"{datetime.now(timezone.utc).strftime('%Y-%m-%dT%H:%M:%SZ')} agent2 {args.name} {identity} "
            f"split={args.split} documents={fresh} answered={answered} calls={calls_total} "
            f"cost_usd={cost:.5f} seconds={time.monotonic() - started_all:.0f}\n")
    with args.runs_log.open("a", encoding="utf-8") as handle:
        handle.write(line)
    print(line.strip(), flush=True)


if __name__ == "__main__":
    main()
