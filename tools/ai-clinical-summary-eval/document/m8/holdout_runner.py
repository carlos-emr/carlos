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
  * appends one cost line to the run log named by the required `--runs-log` (real runs: /root/supervisor/carlos-ai-runs.log,
    the $5/day cap is the supervisor's to watch; tests: a temporary file).

`--code candidate` uses the candidate's gateway named by `--candidate-tools` (CARLOS_DRAFT_TOOLS); `--code baseline` uses
the baseline's, `--baseline-tools`. Build and test on DEVELOPMENT data only; the held-back split runs once the freeze is
written and the supervisor has the decision. The credential is read by openrouter_agent from its private config and is
never printed or written here.
The held-back split is started once per (freeze, code, run): the record file's name is DERIVED from the freeze's sha256, the
split, the code and the run number (`--out-dir`, no `--out`), `--limit` is refused, the freeze file must be the committed one whose
sha256 the supervisor recorded (`--expect-freeze-sha256`), and `<freeze>.ledger.jsonl` gets a `start` line BEFORE the first note is
sent (a second start needs Ben's `reset`, see ledger.py). Every run also refuses a run configuration (the private config file under
the freeze's own model settings) that is not the frozen one, and a baseline that is not the code v1 froze.
`--code local --ollama-url http://127.0.0.1:<port>` (plan D2: the local run gates the pilot) runs the candidate's code on
the clinic AI machine through L1's `ollama_upstream.OllamaTransport`, imported from the candidate's own gateway directory,
so it measures the transport the pilot runs. Its configuration is rebuilt from the freeze (`local_run_config`); it refuses
a freeze without `local_confirmation`, a held-back run number the freeze does not allow (development local runs 1-3 are
always allowed), an `--asset` that is not the frozen AI machine's, and a model whose digest or Ollama version is not the
freeze's (checked at the start, and again before and after every document: a change mid-run voids the run). The model's
CPU/GPU placement (`/api/ps`) is recorded per document and must not change during a run. With runs allowed 1, the
held-back run needs development local runs 1 and 2 of this freeze to be identical first (local_evidence.py), and must run
the model where they did.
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
import local_evidence  # noqa: E402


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


def load_local_transport(tools):
    """L1's `ollama_upstream` from the candidate's own gateway directory (the code the pilot runs), never another copy."""
    import importlib  # noqa: PLC0415
    load_gateway(tools)  # forgets gateway modules of any other checkout and puts `tools` first on the path
    module = importlib.import_module("ollama_upstream")
    if Path(module.__file__).resolve().parent != Path(tools).resolve():
        raise SystemExit(f"ollama_upstream did not come from {Path(tools).resolve()}: the run is void")
    return module


class LocalModel:
    """The frozen local model behind L1's transport, checked at the start and again before and after every document.

    A digest or version that is not the freeze's at the start sends nothing; one that changes during the run voids the run
    (it is never counted as a refusal, and the ledger already holds its start)."""

    def __init__(self, tools, freeze, url, upstream=None, asset=None, expected_placement=None):
        self.upstream = upstream or load_local_transport(tools)
        confirmation = freeze["local_confirmation"]
        parts = common.local_parts(confirmation["identity"])
        self.version = confirmation["ollama_version"]
        # S2: where the model runs is part of what the run measured. The first document fixes the placement (or the
        # development evidence's does, for a held-back run standing for three); a change voids the run.
        self.asset, self.placement = asset, expected_placement
        try:
            # verify=True: listed with exactly the frozen digest, not remote, not a cloud model (L1, before any call)
            self.transport = self.upstream.OllamaTransport(url, parts["model"], parts["digest"], parts["seed"])
        except (ValueError, self.upstream.LocalUpstreamError) as refused:
            raise SystemExit(f"the local model is not the frozen one: {refused}; nothing was sent") from None
        self.confirm("at the start; nothing was sent", self.transport.identity)

    def confirm(self, when, identity=None):
        try:
            identity = identity or self.transport.live_identity()
        except self.upstream.LocalUpstreamError as changed:
            raise SystemExit(f"the local model is no longer the frozen one ({changed}) {when}: the run is void") from None
        if identity.get("digest") != self.transport.digest or identity.get("ollama_version") != self.version:
            raise SystemExit(f"the local model's digest or Ollama version is not the freeze's {when}: the run is void")

    def where(self, when):
        """The loaded model's placement from Ollama's /api/ps (L1's own loopback call): {size, size_vram}. Read after a
        document, when the model is loaded (keep_alive 30m). Missing, or not the run's placement, voids the run."""
        try:
            loaded = self.upstream._call(self.transport.base, "/api/ps", None, 5).get("models")
        except self.upstream.LocalUpstreamError as error:
            raise SystemExit(f"where the local model runs cannot be read {when} ({error}): the run is void") from None
        entry = next((m for m in loaded or [] if isinstance(m, dict) and m.get("digest") == self.transport.digest), None)
        if entry is None or type(entry.get("size")) is not int or type(entry.get("size_vram")) is not int:
            raise SystemExit(f"the frozen model is not loaded {when}: the run is void")
        placement = {"size": entry["size"], "size_vram": entry["size_vram"]}
        if self.placement is None:
            self.placement = placement
        elif placement != self.placement:
            raise SystemExit(f"the local model now runs elsewhere (CPU/GPU placement changed) {when}: the run is void")
        return placement


def local_model_for(args, tools, freeze, document_text=None):
    """The run's LocalModel, after preflight and BEFORE the ledger start. A held-back run standing for three (preflight set
    `args.evidence`) must run the model where the development evidence did: with `document_text`, one development note
    warms the model and its placement is checked now, so a wrong placement spends nothing (`warm_up_where`)."""
    evidence = getattr(args, "evidence", None)
    model = LocalModel(tools, freeze, args.ollama_url, asset=args.asset,
                       expected_placement=evidence["placement"] if evidence else None)
    if evidence and document_text is not None:
        warm_up_where(tools, freeze, model, document_text)
    return model


def warm_up_where(tools, freeze, model, document_text):
    """Before a held-back run that stands for three writes its ledger start (agent 3's COULD on 29fb537b9c): one DEVELOPMENT
    note through the same path loads the model, and its placement is read. Not the evidence's placement: SystemExit with no
    held-back note sent and no start written, so the one allowed run is not spent. The answer is discarded."""
    entry = freeze["documents"]["development"][0]
    body = document_text(entry)
    if common.sha(body) != entry["document_sha256"]:
        raise SystemExit("the warm-up development note no longer matches the freeze; nothing was sent")
    summarize_with_local(tools, freeze, body, model)  # model.where() exits if the placement is not the expected one
    return model.placement


def summarize_with_local(tools, freeze, body, model):
    """The candidate's gateway on the frozen local model: the configuration is rebuilt from the freeze (no private file and
    no credential on the AI machine) and must hash to the freeze's `local_run_config`."""
    distill, document, agent = load_gateway(tools)
    config = common.local_config(freeze)
    snapshot = common.config_snapshot(config)
    if snapshot["sha256"] != (freeze.get("local_run_config") or {}).get("sha256"):
        raise SystemExit("the local run configuration differs from the freeze's: nothing was sent")
    notes, _ = agent.committed_notes()
    request = {"contract_version": 1, "request_id": str(uuid.uuid4()), "workflow": "single-document-summary",
               "data_classification": "clinical-document", "instructions": document.PROMPT,
               "output_schema": document.SCHEMA, "sources": [{"id": "document", "title": "Document", "text": body}]}
    # validate_request WITHOUT real_text_permitted, deliberately (agent 3's C4): M8 sends only the committed synthetic notes,
    # which this call enforces, so the real-text permission the pilot's gateway grants is never needed or exercised here.
    document.validate_request(request, notes, config["request_bytes"])
    calls = []

    def transport(cfg, endpoint, payload):
        response = model.transport(cfg, endpoint, payload)
        choice = (response.get("choices") or [{}])[0]
        calls.append({"provider": response.get("provider"), "model": response.get("model"),
                      "usage": response.get("usage"), "finish_reason": choice.get("finish_reason"),
                      # each call's answer, hashed: two development runs are compared call by call (local_evidence)
                      "answer_sha256": common.sha((choice.get("message") or {}).get("content") or "")})
        return response

    gateway = agent.Gateway(config, transport=transport)
    # The candidate's deadline, unchanged (a slow host is reported, not excused), on the gateway's own clock: it compares the
    # deadline with `self.clock()`, which is time.monotonic unless a test injects another.
    gateway.deadline = getattr(gateway, "clock", time.monotonic)() + 540
    trace = []
    model.confirm("before a document")
    try:
        output = distill.run(config, body, gateway.complete, trace, protect=True)
        document.validate_output(output, body)
        result = {"accepted": True, "output": output}
    except agent.pipeline.OutputLimitError:
        result = {"accepted": False, "error": "output limit"}
    except (ValueError, OSError, agent.UpstreamError, model.upstream.LocalUpstreamError) as error:
        result = {"accepted": False, "error": str(error)[:300]}
    model.confirm("after a document")
    placement = model.where("after a document")
    return {**result, "calls": calls, "review_trace": trace, "config_sha256": snapshot["sha256"],
            "machine": {"asset_tag": model.asset, "placement": placement}}


def run(freeze, split, code, number, out, summarize, document_text, model_identity, limit=0, log=None, say=print,
        log_extra=""):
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
                f"cost_usd={cost:.5f} seconds={summary['seconds']}{log_extra}\n")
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
    if args.code == "local":
        confirmation = freeze.get("local_confirmation")
        if not isinstance(confirmation, dict):
            sys.exit("the freeze records no local model (local_confirmation): nothing was sent")
        if not getattr(args, "ollama_url", None):
            sys.exit("--code local needs --ollama-url http://127.0.0.1:<port> (the AI machine's loopback Ollama)")
        # Development local runs never gate, so up to three are always allowed: runs 1 and 2 are the determinism evidence.
        allowed = confirmation.get("runs_allowed", 0) if args.split == "holdout" else 3
        if args.run > allowed:
            sys.exit(f"the freeze allows {allowed} {args.split} local run(s): run {args.run} is refused")
        args.evidence = None
        if args.split == "holdout" and confirmation.get("runs_allowed") == 1:
            # One held-back run stands for three only if development runs 1 and 2 of THIS freeze were identical (S1).
            paths = [derived_out(args.out_dir, freeze["_sha256"], "development", "local", n) for n in (1, 2)]
            missing = [p.name for p in paths if not p.exists()]
            if missing:
                sys.exit(f"the freeze allows one local run: first run development local runs 1 and 2 ({', '.join(missing)} "
                         "missing); nothing was sent")
            try:
                args.evidence = local_evidence.verify_development_runs([common.read_jsonl(p) for p in paths], freeze,
                                                                       freeze["_sha256"])
            except ValueError as refused:
                sys.exit(f"the development runs do not show the local model repeats itself: {refused}; nothing was sent")
    elif getattr(args, "ollama_url", None) or getattr(args, "asset", None):
        sys.exit("--ollama-url and --asset are for --code local only: the hosted runs never call a local model")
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
    if args.code == "local":
        # Every split: the local run is the candidate's code, on the AI machine, against the frozen local identity.
        problems = check(freeze, args.candidate_tools, heads, args.model_identity, code="local",
                         asset=getattr(args, "asset", None))
        if problems:
            for problem in problems:
                print(problem)
            sys.exit("MOVED: the freeze no longer matches; nothing was sent")
    elif args.code == "candidate" or args.split == "holdout":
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


def runs_log_ready(path):
    """The run log, checked at the START (supervisor, 4 Dec): its folder exists and the file opens for append now, or the run
    is refused (SystemExit) before the freeze is read or any model is called. The line is appended only after the run, so a
    log that cannot be written would otherwise let a run complete and then die unlogged, with no summary printed. Opening
    for append creates an empty file if there is none; nothing is written to it here."""
    path = Path(path)
    if not path.parent.is_dir():
        sys.exit(f"--runs-log: the folder {path.parent} does not exist; nothing was read or sent")
    try:
        with path.open("a", encoding="utf-8"):
            pass
    except OSError as error:
        sys.exit(f"--runs-log: {path} cannot be opened for append ({type(error).__name__}); nothing was read or sent")
    return path


def main(argv=None):
    # allow_abbrev=False: `--out` must not be read as a short form of `--out-dir` (the record file's name is derived, never chosen)
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter, allow_abbrev=False)
    parser.add_argument("--freeze", type=Path, default=freeze_v2.DEFAULT_OUT)
    parser.add_argument("--split", choices=("development", "holdout"), required=True)
    parser.add_argument("--code", choices=("candidate", "baseline", "local"), required=True,
                        help="local: the candidate's code on the clinic AI machine's frozen Ollama model (the gating run)")
    parser.add_argument("--ollama-url", help="--code local only: http://127.0.0.1:<port>, a loopback IP literal")
    parser.add_argument("--asset", metavar="TAG", help="--code local only: this machine's asset tag (the frozen AI machine's)")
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
    # No default (supervisor, 4 Dec): three FAKE local runs of a mutation test landed in the real run log on 3 Dec because
    # main wrote to common.RUNS_LOG whatever ran it. A real run names the log (the supervisor's, for the daily cap); a test
    # names a temporary file. Leaving it out is refused before anything is read or sent.
    parser.add_argument("--runs-log", type=Path, required=True, metavar="FILE",
                        help=f"the run log the cost line is appended to (real runs: {common.RUNS_LOG})")
    args = parser.parse_args(argv)
    args.runs_log = runs_log_ready(args.runs_log)
    freeze = preflight(args, args.freeze.read_text(encoding="utf-8"))
    tools = args.baseline_tools if args.code == "baseline" else args.candidate_tools
    log_extra = ""
    if args.code == "local":
        # The model is verified BEFORE the ledger's start: a wrong digest or version is refused with nothing started or sent.
        local = local_model_for(args, tools, freeze, freeze_v2.default_document_text)
        summarize = lambda body: summarize_with_local(tools, freeze, body, local)  # noqa: E731
        log_extra = (f" host={freeze['ai_machine']['asset_tag']} ollama={local.version}"
                     f" digest={local.transport.digest[:12]}")
    else:
        summarize = lambda body: summarize_with_openrouter(tools, freeze, body, args.model_identity, args.code)  # noqa: E731
    args.out.parent.mkdir(parents=True, exist_ok=True)
    if args.split == "holdout":
        # The start is written BEFORE the first note is sent: a run that dies halfway still counts as started.
        try:
            ledger.start(ledger.path_for_sha(freeze["_sha256"]), {"freeze_sha256": freeze["_sha256"], "split": args.split,
                                                          "code": args.code, "run": args.run}, args.out.name)
        except ValueError as refused:
            sys.exit(str(refused))
    summary = run(freeze, args.split, args.code, args.run, args.out, summarize,
                  freeze_v2.default_document_text, args.model_identity, args.limit, args.runs_log, log_extra=log_extra)
    print(json.dumps(summary))
    return 1 if summary["incomplete"] else 0


if __name__ == "__main__":
    sys.exit(main())
