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
The held-back split is started once per (freeze, code, run): the record file's name is DERIVED from the freeze's sha256, the
split, the code and the run number (`--out-dir`, no `--out`), `--limit` is refused, the freeze file must be the committed one whose
sha256 the supervisor recorded (`--expect-freeze-sha256`), and `<freeze>.ledger.jsonl` gets a `start` line BEFORE the first note is
sent (a second start needs Ben's `reset`, see ledger.py). Every run also refuses a run configuration (the private config file under
the freeze's own model settings) that is not the frozen one, and a baseline that is not the code v1 froze.
Usage: holdout_runner.py --freeze FILE --split development --code candidate --run 1 --out-dir DIR
       --model-identity ID --candidate-tools PATH [--baseline-tools PATH] [--expect-freeze-sha256 SHA]
       [--live-heads | --heads-file F] [--limit N (development only)]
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
import ledger  # noqa: E402


load_gateway = common.load_gateway  # kept under its old name: the tests and the rehearsal scripts call it here


def summarize_with_openrouter(tools, freeze, body, model_identity, code="candidate"):
    """The real summarizer: the gateway of `tools`, the freeze's own model settings AND its whole run configuration.

    The configuration is rebuilt here from the private config file under the freeze's `model_settings` (never defaulted: a
    freeze without them is refused) and must hash to the freeze's `run_config`: a changed `request_bytes`,
    `instruction_check`, `reasoning_tokens` ... sends nothing. Its hash goes on every record (`config_sha256`)."""
    distill, document, agent = load_gateway(tools)
    config = common.effective_config(agent, model_identity, freeze.get("model_settings"))
    snapshot = common.config_snapshot(config)
    if snapshot["sha256"] != (freeze.get(common.config_key(code)) or {}).get("sha256"):
        raise SystemExit("the run configuration differs from the freeze's: nothing was sent")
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
        return {"accepted": True, "output": output, "calls": calls, "review_trace": trace,
                "config_sha256": snapshot["sha256"]}
    except agent.pipeline.OutputLimitError:
        return {"accepted": False, "error": "output limit", "calls": calls, "review_trace": trace,
                "config_sha256": snapshot["sha256"]}
    except (ValueError, OSError, agent.UpstreamError) as error:
        return {"accepted": False, "error": str(error)[:300], "calls": calls, "review_trace": trace,
                "config_sha256": snapshot["sha256"]}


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


def derived_out(out_dir, freeze_sha256, split, code, number):
    """The record file's name is DERIVED from what the run is (freeze, split, code, run number), never chosen: `run1.jsonl`,
    `run1-again.jsonl` and `run1-third-try.jsonl` cannot be three runs of the same thing."""
    return Path(out_dir) / f"{freeze_sha256[:16]}-{split}-{code}-run{number}.jsonl"


def preflight(args, freeze_text, check=freeze_v2.check, heads_reader=freeze_v2.read_live_heads,
              pin=freeze_v2.pin_problems, baseline_check=freeze_v2.baseline_problems_for,
              baseline_config=freeze_v2.config_moved):
    """Everything that must be true before a single note is sent. Returns the parsed freeze, or exits.

    Sets `args.out` (the derived record file) and, for the held-back split, refuses: no `--confirm`, a `--limit`, a freeze
    file that is not the committed, recorded one, and a run the ledger already holds a start of."""
    freeze = json.loads(freeze_text)
    freeze["_sha256"] = common.sha(freeze_text)
    args.out = derived_out(args.out_dir, freeze["_sha256"], args.split, args.code, args.run)
    if args.split == "holdout":
        if not args.holdout_confirmed:
            sys.exit("the held-back notes need --holdout-confirmed, after the freeze and the supervisor's decision")
        if getattr(args, "limit", 0):
            sys.exit("--limit is refused on the held-back split: a few notes sent again and again would let a better run be kept")
        pinned = pin(args.freeze, getattr(args, "expect_freeze_sha256", None))
        if pinned:
            for problem in pinned:
                print(problem)
            sys.exit("the freeze file is not pinned: nothing was sent")
        key = {"freeze_sha256": freeze["_sha256"], "split": args.split, "code": args.code, "run": args.run}
        refusal = ledger.refusal(ledger.path_for_sha(freeze["_sha256"]), key)
        if refusal:
            sys.exit(refusal)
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
    if args.code == "baseline":
        # The baseline runs on the code v1 froze and with the configuration frozen for it, whatever the split.
        problems = list(baseline_check(freeze, args.baseline_tools)) + list(baseline_config(freeze, "baseline_run_config", args.baseline_tools))
        if problems:
            for problem in problems:
                print(problem)
            sys.exit("the baseline code or configuration is not the frozen one; nothing was sent")
    return freeze


def main(argv=None):
    # allow_abbrev=False: `--out` must not be read as a short form of `--out-dir` (the record file's name is derived, never chosen)
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter, allow_abbrev=False)
    parser.add_argument("--freeze", type=Path, default=freeze_v2.DEFAULT_OUT)
    parser.add_argument("--split", choices=("development", "holdout"), required=True)
    parser.add_argument("--code", choices=("candidate", "baseline"), required=True)
    parser.add_argument("--run", type=int, choices=(1, 2, 3), required=True)
    parser.add_argument("--out-dir", type=Path, required=True,
                        help="where the record file goes; its NAME is derived from the freeze, split, code and run number")
    parser.add_argument("--expect-freeze-sha256",
                        help="the freeze file's sha256 as the supervisor recorded it (`freeze_v2.py sha`); needed on the held-back split")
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
    args.out.parent.mkdir(parents=True, exist_ok=True)
    if args.split == "holdout":
        # The start is written BEFORE the first note is sent: a run that dies halfway still counts as started.
        try:
            ledger.start(ledger.path_for_sha(freeze["_sha256"]), {"freeze_sha256": freeze["_sha256"], "split": args.split,
                                                          "code": args.code, "run": args.run}, args.out.name)
        except ValueError as refused:
            sys.exit(str(refused))
    summary = run(freeze, args.split, args.code, args.run, args.out,
                  lambda body: summarize_with_openrouter(tools, freeze, body, args.model_identity, args.code),
                  freeze_v2.default_document_text, args.model_identity, args.limit, common.RUNS_LOG)
    print(json.dumps(summary))
    return 1 if summary["incomplete"] else 0


if __name__ == "__main__":
    sys.exit(main())
