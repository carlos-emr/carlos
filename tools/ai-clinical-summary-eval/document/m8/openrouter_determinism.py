#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""Can the hosted runs be made repeatable? The same development notes twice, as it is today, with a seed, and pinned.

The hosted 35B-A3B gave different answers on identical runs at temperature 0 (freeze design 3a), which is why every
number is a 3-run mean. This asks whether a request detail makes two identical runs identical:

  a  as the gateway sends it today (provider only + no fallbacks, temperature 0, no seed)
  b  a fixed `seed`
  c  the seed plus routing pinned: `provider.order`, `only`, no fallbacks, and the quantization the endpoint advertises
     (`provider.quantizations`)

It sends the SAME committed FAKE development notes through the gateway's own OpenRouter path (`document_distill.run`, the
review step and all), twice per variant, each time with a fresh gateway and no cache. For every request it keeps only a
hash of the model's reply and which provider and model answered; for every run, a hash of the final answer. The report is
counts and yes/no: no note, no answer, no key. The key is read by `openrouter_agent` from its private config and never
printed, written or put in a header here; every run is logged to the required `--runs-log` (real runs:
/root/supervisor/carlos-ai-runs.log; checked before anything is sent) and the run stops when
the cost passes `--max-cost`. The first request of a variant may fall on a cold endpoint: a difference there is reported with
the others, not hidden.
Usage: openrouter_determinism.py --positions 1,7,14 --variants a,b,c --runs 2 --max-cost 0.3 --out report.json
"""
import argparse
import json
import sys
import time
import uuid
from datetime import datetime, timezone
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import common  # noqa: E402
import freeze_v2  # noqa: E402

DRAFT = common.REPO / freeze_v2.DRAFT_RELATIVE
V1 = common.DOCUMENT / "FIXTURE-FREEZE.json"
SEED = 20261201


def provider_block(config, variant, quantization):
    """The `provider` preferences of a request for a variant. a: exactly what the gateway sends today."""
    block = {"only": [config["provider"]], "allow_fallbacks": False, "require_parameters": True,
             "data_collection": "deny", "zdr": True}
    if variant == "c":
        block["order"] = [config["provider"]]
        if quantization:
            block["quantizations"] = [quantization]
    return block


def vary(payload, config, variant, seed, quantization):
    """The payload for a variant (a copy): b and c add the seed, c pins the routing too."""
    changed = json.loads(json.dumps(payload))
    if variant in ("b", "c"):
        changed["seed"] = seed
    if variant == "c":
        changed["provider"] = dict(changed.get("provider") or {}, **provider_block(config, "c", quantization))
    return changed


def one_run(tools, config, body, variant, seed, quantization, summarize=None):
    """One pipeline run of a note. Returns {accepted, answer_sha256, calls: [{reply_sha256, provider, model, cost}]}."""
    sys.path.insert(0, str(tools))
    import document_distill as distill  # noqa: PLC0415
    import document_summary as document  # noqa: PLC0415
    import openrouter_agent as agent  # noqa: PLC0415
    notes, _ = agent.committed_notes()
    request = {"contract_version": 1, "request_id": str(uuid.uuid4()), "workflow": "single-document-summary",
               "data_classification": "clinical-document", "instructions": document.PROMPT,
               "output_schema": document.SCHEMA, "sources": [{"id": "document", "title": "Document", "text": body}]}
    document.validate_request(request, notes, config["request_bytes"])
    calls = []

    def transport(cfg, endpoint, payload):
        response = agent.api_request(cfg, endpoint, vary(payload, config, variant, seed, quantization))
        message = ((response.get("choices") or [{}])[0].get("message") or {})
        calls.append({"reply_sha256": common.sha(message.get("content") or ""), "provider": response.get("provider"),
                      "model": response.get("model"), "cost": (response.get("usage") or {}).get("cost") or 0})
        return response

    gateway = agent.Gateway(config, transport=transport)
    gateway.deadline = time.monotonic() + 540
    try:
        output = distill.run(config, body, gateway.complete, [], protect=True)
        document.validate_output(output, body)
        return {"accepted": True, "answer_sha256": common.sha(common.canonical(output)), "calls": calls}
    except (ValueError, OSError, agent.UpstreamError) as error:
        return {"accepted": False, "error": type(error).__name__, "answer_sha256": None, "calls": calls}


def summarize(results):
    """{variant: {documents: [{position, identical_answer, identical_replies, accepted_both, requests}], ...}}"""
    report = {}
    for variant, documents in results.items():
        rows = []
        for position, runs in documents.items():
            first, second = runs[0], runs[1]
            both = first["accepted"] and second["accepted"]
            replies = [[c["reply_sha256"] for c in r["calls"]] for r in (first, second)]
            same_position = [a == b for a, b in zip(*replies)]
            rows.append({"document": f"development document {position}", "accepted_both": both,
                         "identical_answer": both and first["answer_sha256"] == second["answer_sha256"],
                         "identical_replies": replies[0] == replies[1],
                         # The first reply is the draft: the same request in both runs, so the cleanest comparison.
                         "first_reply_identical": bool(same_position) and same_position[0],
                         "replies_identical_by_position": f"{sum(same_position)} of {max(len(replies[0]), len(replies[1]))}",
                         "errors": [r.get("error") for r in (first, second)],
                         "requests": [len(first["calls"]), len(second["calls"])],
                         "providers": sorted({c["provider"] for r in runs for c in r["calls"] if c["provider"]}),
                         "models": sorted({c["model"] for r in runs for c in r["calls"] if c["model"]})})
        report[variant] = {"documents": rows,
                           "all_answers_identical": all(r["identical_answer"] for r in rows),
                           "all_replies_identical": all(r["identical_replies"] for r in rows),
                           "answers_identical": sum(r["identical_answer"] for r in rows), "of": len(rows)}
    return report


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--positions", default="1,7,14", help="1-based positions in the development list")
    parser.add_argument("--variants", default="a,b,c")
    parser.add_argument("--runs", type=int, default=2, choices=(2,))
    parser.add_argument("--seed", type=int, default=SEED)
    parser.add_argument("--quantization", default="fp8")
    parser.add_argument("--max-cost", type=float, default=0.30)
    parser.add_argument("--tools", type=Path, default=DRAFT)
    parser.add_argument("--out", type=Path, required=True)
    # Required, no default, checked before anything is read or sent (supervisor, 4 Dec; agent 1's SHOULD): no m8 tool reaches
    # the real run log unless it is named.
    parser.add_argument("--runs-log", type=Path, required=True, metavar="FILE",
                        help=f"the run log the cost lines are appended to (real runs: {common.RUNS_LOG})")
    args = parser.parse_args(argv)
    args.runs_log = common.runs_log_ready(args.runs_log)
    freeze = json.loads(V1.read_text(encoding="utf-8"))
    development = freeze["sha256"]["development_documents"]
    positions = [int(p) for p in args.positions.split(",")]
    sys.path.insert(0, str(args.tools))
    import openrouter_agent as agent  # noqa: PLC0415
    base = agent.read_config(agent.runtime_directory() / "openrouter/config.json")
    settings = freeze["model"]["settings"]
    config = dict(base, model=freeze["model"]["id"], provider=freeze["model"]["provider"],
                  cache_seconds=0, timeout_seconds=settings["timeout_seconds"], temperature=settings["temperature"],
                  max_tokens=settings["max_tokens"])
    identity = f"openrouter:{config['model']}:{config['provider']}:temp0:reasoning0:predict{config['max_tokens']}"
    notes, _ = agent.committed_notes()
    results, cost, stopped = {}, 0.0, False
    for variant in args.variants.split(","):
        results[variant] = {}
        started, answered = time.monotonic(), 0
        for position in positions:
            entry = development[position - 1]
            body = [b for f, _, b in notes if f == entry["fixture"]][entry["note_index"]]
            if common.sha(body) != entry["document_sha256"]:
                sys.exit(f"development document {position}: no longer matches the freeze")
            results[variant][position] = []
            for _ in range(args.runs):
                if cost > args.max_cost:
                    stopped = True
                    break
                result = one_run(args.tools, config, body, variant, args.seed, args.quantization)
                results[variant][position].append(result)
                cost += sum(c["cost"] for c in result["calls"])
                answered += bool(result["accepted"])
            if stopped:
                break
        line = (f"{datetime.now(timezone.utc).strftime('%Y-%m-%dT%H:%M:%SZ')} agent1 openrouter-determinism-{variant} "
                f"{identity} split=development documents={len(positions)}x{args.runs} answered={answered} "
                f"cost_usd={cost:.5f} seconds={time.monotonic() - started:.0f}\n")
        with args.runs_log.open("a", encoding="utf-8") as handle:
            handle.write(line)
        if stopped:
            break
    complete = {v: {p: r for p, r in docs.items() if len(r) == 2} for v, docs in results.items()}
    report = {"identity": identity, "seed": args.seed, "quantization": args.quantization, "cost_usd": round(cost, 5),
              "stopped_on_cost": stopped, "variants": summarize(complete),
              "statement": "counts and hashes only; development notes; clinical validity: not established"}
    args.out.write_text(json.dumps(report, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    print(json.dumps({"cost_usd": report["cost_usd"], "stopped_on_cost": stopped,
                      **{v: (d["answers_identical"], d["of"]) for v, d in report["variants"].items()}}))
    return 0


if __name__ == "__main__":
    sys.exit(main())
