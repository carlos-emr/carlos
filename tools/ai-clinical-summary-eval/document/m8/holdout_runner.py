#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""One run of the frozen candidate (or of the baseline code) over the frozen notes; raw answers recorded.

M8 runs the held-back notes THREE times for the candidate (one candidate run: nothing changes between them) and, after
the freeze, two more times for the baseline code. This script is one run of the three. It

  * refuses to start unless FIXTURE-FREEZE-v2.json says nothing moved (freeze_v2.check), the heads included;
  * refuses the held-back split unless `--holdout-confirmed` is given AND no record file of that name exists yet;
  * checks every document against its frozen hash before sending it, and sends nothing but those committed FAKE notes;
  * writes one JSON line per document (the same shape as run_candidate.py's: the raw answer, the calls, the seconds),
    so a run's file feeds tolerance.py and review_sheet.py;
  * prints ONLY counts for the held-back split (the position of a document, answered or refused, seconds): never a
    label, a document or an answer;
  * stops after three failures in a row and reports the run as incomplete: it is never retried on a better prompt;
  * appends one cost line to /root/supervisor/carlos-ai-runs.log (the $5/day cap is the supervisor's to watch).

`--code candidate` uses the candidate's gateway named by `--candidate-tools` (CARLOS_DRAFT_TOOLS); `--code baseline` uses
the baseline's, `--baseline-tools`. Build and test on DEVELOPMENT data only; the held-back split runs once the freeze is
written and the supervisor has the decision. The credential is read by openrouter_agent from its private config and is
never printed or written here.
Usage: holdout_runner.py --freeze FILE --split development --code candidate --run 1 --out FILE.jsonl
       --model-identity ID --candidate-tools PATH [--live-heads | --heads-file F] [--limit N]
"""
import argparse
import json
import os
import sys
import time
import uuid
from datetime import datetime, timezone
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import common  # noqa: E402
import freeze_v2  # noqa: E402


def load_gateway(tools):
    """The gateway modules of `tools` and no others: (document_distill, document_summary, openrouter_agent).

    The freeze check and the document reader import `openrouter_agent` from the eval checkout's own gateway BEFORE the
    summarizer runs, and Python keeps a module it has imported: a plain `sys.path.insert` then leaves the candidate run on
    the baseline's code. (The first M8 rehearsal found it: its "candidate" records carried none of the candidate's trace.)
    So every module that came from a gateway directory (any checkout's `ai-clinical-summary-draft`) other than `tools` is
    forgotten first, and the modules are refused unless they really come from `tools`. Calling it again for the same
    `tools` keeps the modules already loaded (it runs once per document)."""
    import importlib  # noqa: PLC0415
    wanted = Path(tools).resolve()
    gateway_directory = freeze_v2.DRAFT_RELATIVE.rsplit("/", 1)[-1]
    for name, module in list(sys.modules.items()):
        where = getattr(module, "__file__", None)
        if where and Path(where).resolve().parent.name == gateway_directory \
                and Path(where).resolve().parent != wanted:
            del sys.modules[name]
    sys.path[:] = [p for p in sys.path if Path(p or ".").resolve().name != gateway_directory or Path(p).resolve() == wanted]
    if str(wanted) not in sys.path:
        sys.path.insert(0, str(wanted))
    modules = tuple(importlib.import_module(name) for name in ("document_distill", "document_summary", "openrouter_agent"))
    for module in modules:
        if Path(module.__file__).resolve().parent != wanted:
            raise SystemExit(f"the gateway module {module.__name__} did not come from {wanted}: the run is void")
    return modules


def summarize_with_openrouter(tools, freeze, body, model_identity):
    """The real summarizer: the gateway of `tools`, the freeze's own model settings. Imported only when it is used."""
    distill, document, agent = load_gateway(tools)
    _, model, provider = model_identity.split(":")[:3]
    settings = freeze.get("model_settings") or {"temperature": 0, "max_tokens": 4096, "timeout_seconds": 90,
                                                "cache_seconds": 0}
    config = dict(agent.read_config(agent.runtime_directory() / "openrouter/config.json"), model=model,
                  provider=provider, cache_seconds=settings["cache_seconds"],
                  timeout_seconds=settings["timeout_seconds"], temperature=settings["temperature"],
                  max_tokens=settings["max_tokens"])
    notes, _ = agent.committed_notes()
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
    trace = []
    try:
        output = distill.run(config, body, gateway.complete, trace, protect=True)
        document.validate_output(output, body)
        return {"accepted": True, "output": output, "calls": calls, "review_trace": trace}
    except agent.pipeline.OutputLimitError:
        return {"accepted": False, "error": "output limit", "calls": calls, "review_trace": trace}
    except (ValueError, OSError, agent.UpstreamError) as error:
        return {"accepted": False, "error": str(error)[:300], "calls": calls, "review_trace": trace}


def run(freeze, split, code, number, out, summarize, document_text, model_identity, limit=0, log=None, say=print):
    """One run. `summarize(body) -> {accepted, output|error, calls, review_trace}`; returns the counts."""
    entries = freeze["documents"][split]
    done = set()
    if out.exists():
        done = {json.loads(line)["label"] for line in out.read_text(encoding="utf-8").splitlines() if line.strip()}
    failures = fresh = answered = calls_total = 0
    cost = 0.0
    started_all = time.monotonic()
    for position, entry in enumerate(entries, start=1):
        label = entry["label"]
        if label in done:
            continue
        if limit and fresh >= limit:
            break
        body = document_text(entry)
        if common.sha(body) != entry["document_sha256"]:
            raise SystemExit(f"document {position}: no longer matches the freeze; nothing was sent")
        started = time.monotonic()
        record = {"label": label, "split": split, "fixture": entry["fixture"], "note_index": entry["note_index"],
                  "document_sha256": entry["document_sha256"], "model_identity": model_identity, "code": code,
                  "run": number, "freeze_sha256": freeze["_sha256"],
                  "started_utc": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")}
        record.update(summarize(body))
        record["seconds"] = round(time.monotonic() - started, 3)
        if record.get("accepted"):
            record["answer_sha256"] = common.sha(common.canonical(record["output"]))
        fresh += 1
        calls_total += len(record.get("calls") or [])
        cost += sum((c.get("usage") or {}).get("cost", 0) or 0 for c in record.get("calls") or [])
        with out.open("a", encoding="utf-8") as handle:
            handle.write(json.dumps(record, ensure_ascii=False) + "\n")
        answered += bool(record.get("accepted"))
        failures = 0 if record.get("accepted") else failures + 1
        # Counts only: the position, never the label or any text of an answer or an error.
        say(json.dumps({"document": position, "accepted": bool(record.get("accepted")),
                        "seconds": record["seconds"], "calls": len(record.get("calls") or [])}))
        if failures >= common.STOP_AFTER_FAILURES:
            say("stopped: three failures in a row, not retried; this run is incomplete")
            break
    summary = {"split": split, "code": code, "run": number, "documents": fresh, "answered": answered,
               "calls": calls_total, "cost_usd": round(cost, 5), "seconds": round(time.monotonic() - started_all),
               "incomplete": failures >= common.STOP_AFTER_FAILURES}
    if log is not None:
        line = (f"{datetime.now(timezone.utc).strftime('%Y-%m-%dT%H:%M:%SZ')} agent1 m8-{code}-run{number} "
                f"{model_identity} split={split} documents={fresh} answered={answered} calls={calls_total} "
                f"cost_usd={cost:.5f} seconds={summary['seconds']}\n")
        with log.open("a", encoding="utf-8") as handle:
            handle.write(line)
    return summary


def preflight(args, freeze_text, check=freeze_v2.check, heads_reader=freeze_v2.read_live_heads):
    """Everything that must be true before a single note is sent. Returns the parsed freeze, or exits."""
    freeze = json.loads(freeze_text)
    freeze["_sha256"] = common.sha(freeze_text)
    if args.split == "holdout":
        if not args.holdout_confirmed:
            sys.exit("the held-back notes need --holdout-confirmed, after the freeze and the supervisor's decision")
        if args.out.exists():
            sys.exit(f"{args.out.name} exists: a held-back run is never resumed or overwritten")
    heads = None
    if args.live_heads:
        heads = heads_reader(freeze["candidate"]["pr_heads"])
    elif args.heads_file:
        heads = json.loads(args.heads_file.read_text(encoding="utf-8"))
    if args.code == "candidate" or args.split == "holdout":
        problems = check(freeze, args.candidate_tools, heads, args.model_identity)
        if problems:
            for problem in problems:
                print(problem)
            sys.exit("MOVED: the freeze no longer matches; nothing was sent")
    return freeze


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--freeze", type=Path, default=freeze_v2.DEFAULT_OUT)
    parser.add_argument("--split", choices=("development", "holdout"), required=True)
    parser.add_argument("--code", choices=("candidate", "baseline"), required=True)
    parser.add_argument("--run", type=int, choices=(1, 2, 3), required=True)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--model-identity", required=True)
    parser.add_argument("--candidate-tools", type=Path,
                        default=Path(os.environ.get("CARLOS_DRAFT_TOOLS") or common.REPO / freeze_v2.DRAFT_RELATIVE))
    parser.add_argument("--baseline-tools", type=Path, default=common.REPO / freeze_v2.DRAFT_RELATIVE)
    parser.add_argument("--live-heads", action="store_true")
    parser.add_argument("--heads-file", type=Path)
    parser.add_argument("--holdout-confirmed", action="store_true")
    parser.add_argument("--limit", type=int, default=0)
    args = parser.parse_args(argv)
    freeze = preflight(args, args.freeze.read_text(encoding="utf-8"))
    tools = args.candidate_tools if args.code == "candidate" else args.baseline_tools
    summary = run(freeze, args.split, args.code, args.run, args.out,
                  lambda body: summarize_with_openrouter(tools, freeze, body, args.model_identity),
                  freeze_v2.default_document_text, args.model_identity, args.limit, common.RUNS_LOG)
    print(json.dumps(summary))
    return 1 if summary["incomplete"] else 0


if __name__ == "__main__":
    sys.exit(main())
