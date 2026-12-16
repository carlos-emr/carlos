#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""One command to test the current document-summary model, and to compare another model with it.

  run_eval.py current --baseline-tools B --out-dir DIR --runs-log FILE [--yes-send]
  run_eval.py compare --candidate NAME --baseline-tools B --out-dir DIR --runs-log FILE [--yes-send]

B is tools/ai-clinical-summary-draft of a checkout of the v1 source commit (see FIXTURE-FREEZE.json), never of this
branch: the baseline must be the code v1 froze.

Both use the FROZEN DEVELOPMENT notes (committed FAKE documents, never the held-back ones) and the frozen BASELINE
pipeline, three runs per model, so the only thing that differs in a comparison is the model. Models come from
`models.json` (one `current`, any number of candidates). Each run is made by holdout_runner.py, so every rule it
enforces still holds: the freeze check, the document hashes, the stop after three failures in a row, the cost line in
the shared runs log, and a record file whose name is derived from what the run is.

What this wrapper adds is only the order of the steps, one results folder and one page:
  * It checks the registry and each model's freeze file first and PRINTS THE PLAN. Nothing is sent to a model unless
    `--yes-send` is given (a run costs money; whoever starts one watches the daily spending cap).
  * It never writes a freeze. A model's FIXTURE-FREEZE-v2 file is a deliberate act (freeze_v2.py write); when it is
    missing the wrapper prints that exact command and stops.
  * It never touches the held-back split. There is no flag for it; that path stays the ledgered, one-start-only
    holdout_runner.py route.
  * `current` writes `report.md` and `report.json`: per run, answered and refused notes, median seconds and the four
    screen flags, then means. `compare` runs both models and applies tolerance.compare's rules 4a, 5 and 6 to the
    two sets of runs (the first model's runs as the baseline side, the candidate's as the candidate side); the rules
    that need a clinician's sheet or confirmed facts stay PENDING. Each side's runs were checked against ITS OWN
    freeze (common.run_set_problems); tolerance.compare gets no freeze because the two models have two.
  * Every report ends with "clinical validity: not established". A comparison here is a development-set signal for
    choosing what to test next, never a verdict.

Comparing a candidate PIPELINE (different gateway code on one model) is the M8 route: freeze_v2.py, holdout_runner.py
and tolerance.py with a freeze that names the candidate's code; see README.md.
"""
import argparse
import json
import subprocess
import sys
from datetime import datetime, timezone
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import common  # noqa: E402
import freeze_v2  # noqa: E402
import holdout_runner  # noqa: E402
import tolerance  # noqa: E402

REGISTRY = HERE / "models.json"
V1_FREEZE = common.DOCUMENT / "FIXTURE-FREEZE.json"
FREEZE_DIR = common.DOCUMENT  # where each model's FIXTURE-FREEZE-v2 file lives (tests point it at a temporary folder)
RUN_NUMBERS = (1, 2, 3)
SPLIT = "development"
CODE = "baseline"
CLOSING_LINE = tolerance.NOT_CLINICAL


class Refused(Exception):
    """A precondition failed; the message says which and, where there is one, what to run."""


def load_registry(path=REGISTRY):
    """{name: entry} of the registry; exactly one `current`. Anything unusual is refused, never guessed."""
    data = json.loads(Path(path).read_text(encoding="utf-8"))
    if data.get("version") != 1 or not isinstance(data.get("models"), dict) or not data["models"]:
        raise Refused(f"{path}: not a version 1 registry with models")
    problems = []
    for name, entry in data["models"].items():
        if entry.get("role") not in ("current", "candidate"):
            problems.append(f"{name}: role must be current or candidate")
        if "/" not in str(entry.get("model") or ""):
            problems.append(f"{name}: model must be a provider-style id such as vendor/model")
        if ":" in str(entry.get("model") or "") or ":" in str(entry.get("provider") or "") or not entry.get("provider"):
            problems.append(f"{name}: model and provider must be non-empty and hold no colon")
        freeze = str(entry.get("freeze") or "")
        if not freeze.endswith(".json") or "/" in freeze or freeze.startswith("."):
            problems.append(f"{name}: freeze must be a plain .json file name")
    if sum(1 for e in data["models"].values() if e.get("role") == "current") != 1:
        problems.append("exactly one model must have the role current")
    if problems:
        raise Refused("registry refused: " + "; ".join(problems))
    return data["models"]


def model_identity(entry, settings):
    """The identity string the freeze, the runner and every record use (the same formula as build_freeze.py)."""
    return (f"openrouter:{entry['model']}:{entry['provider']}:temp{settings['temperature']}:reasoning"
            f"{settings['reasoning_tokens']}:predict{settings['max_tokens']}:{settings['mode']}")


def v1_settings():
    """The model settings the v1 freeze froze; a missing or damaged file or key is a refusal, not a traceback."""
    try:
        settings = json.loads(V1_FREEZE.read_text(encoding="utf-8"))["model"]["settings"]
        for name in ("temperature", "reasoning_tokens", "max_tokens", "mode"):
            settings[name]
    except (OSError, ValueError, KeyError, TypeError) as damaged:
        raise Refused(f"{V1_FREEZE.name} does not hold the model settings the identity is built from ({damaged!r})") from damaged
    return settings


def refuse_repo_path(out_dir):
    """Run output holds model answers; it lives outside the repository, never in a checkout that could commit it."""
    resolved = Path(out_dir).resolve()
    repo = common.REPO.resolve()
    if resolved == repo or repo in resolved.parents:
        raise Refused(f"--out-dir {out_dir} is inside the repository; use a folder outside it")
    # Another checkout or worktree of the repository could commit the answers just the same: any folder at or under a
    # git checkout (a `.git` directory or, for a worktree, a `.git` file) is refused.
    for folder in (resolved, *resolved.parents):
        if (folder / ".git").exists():
            raise Refused(f"--out-dir {out_dir} is inside a git checkout ({folder}); use a folder outside every checkout")


def prepare(name, entry, settings, out_dir, baseline_tools, runs_log):
    """The plan for ONE model: its freeze, identity, folder and the three runner commands. Refuses a missing freeze with the
    command that writes it. Every runner command names `runs_log`: holdout_runner.py has no default run log (a default
    once let a test run write into the real one), so the wrapper passes the one it was given."""
    identity = model_identity(entry, settings)
    freeze_path = FREEZE_DIR / entry["freeze"]
    if not freeze_path.exists():
        raise Refused(
            f"{name}: {freeze_path.name} does not exist. It names this model's identity and is written once, on purpose:\n"
            f"  python3 {HERE / 'freeze_v2.py'} write --candidate-tools {common.REPO / freeze_v2.DRAFT_RELATIVE} "
            f"--baseline-tools {baseline_tools} --pr NUMBER=<the full 40-character head of the branch you are running from> "
            f"--model-identity '{identity}' --out {freeze_path}")
    freeze_text = freeze_path.read_text(encoding="utf-8")
    freeze = json.loads(freeze_text)
    if freeze.get("model_identity") != identity:
        raise Refused(f"{name}: {freeze_path.name} names {freeze.get('model_identity')!r}, the registry says {identity!r}")
    folder = Path(out_dir) / name
    runs = []
    for number in RUN_NUMBERS:
        recorded = holdout_runner.derived_out(folder, common.sha(freeze_text), SPLIT, CODE, number)
        argv = [sys.executable, str(HERE / "holdout_runner.py"), "--freeze", str(freeze_path), "--split", SPLIT,
                "--code", CODE, "--run", str(number), "--out-dir", str(folder), "--model-identity", identity,
                "--baseline-tools", str(baseline_tools), "--runs-log", str(runs_log)]
        runs.append({"number": number, "recorded": recorded, "argv": argv})
    return {"name": name, "identity": identity, "freeze": freeze, "freeze_sha256": common.sha(freeze_text),
            "freeze_path": freeze_path, "folder": folder, "runs": runs}


def is_complete(path, freeze):
    if not path.exists():
        return False
    return len(common.read_jsonl(path)) == len(freeze["documents"][SPLIT])


def execute(plan, runner, say=print):
    """Run each missing run in order; a run whose record file is already complete is not asked again. Returns the run
    problems (empty when the three runs are present and are the freeze's)."""
    plan["folder"].mkdir(parents=True, exist_ok=True)
    for run in plan["runs"]:
        if is_complete(run["recorded"], plan["freeze"]):
            say(f"{plan['name']} run {run['number']}: already recorded, not sent again")
            continue
        say(f"{plan['name']} run {run['number']}: sending the {SPLIT} notes")
        code = runner(run["argv"])
        if code != 0:
            raise Refused(f"{plan['name']} run {run['number']} did not finish (runner exit {code}); nothing was retried")
    runs = [common.read_jsonl(run["recorded"]) for run in plan["runs"]]
    return runs, common.run_set_problems(runs, plan["freeze"], plan["freeze_sha256"], SPLIT, CODE)


def side_summary(runs, screen):
    metrics = [tolerance.run_metrics(records, screen) for records in runs]
    for item in metrics:
        item.pop("answered_labels", None)
    return metrics


def render_runs(title, plan, metrics):
    lines = [f"## {title}", "", f"Model: `{plan['identity']}`  ", f"Freeze: `{plan['freeze_path'].name}` "
             f"(sha256 {plan['freeze_sha256'][:16]}...)", "",
             "| run | answered | refused | median seconds | " + " | ".join(common.FLAG_KINDS) + " |",
             "|---|---|---|---|" + "---|" * len(common.FLAG_KINDS)]
    for number, item in zip(RUN_NUMBERS, metrics):
        flags = " | ".join(str(item["flags"][kind]) for kind in common.FLAG_KINDS)
        lines.append(f"| {number} | {item['answered']}/{item['documents']} | {item['refused']} | "
                     f"{item['median_seconds']:.1f} | {flags} |")
    refused = [m["refused"] for m in metrics]
    lines += ["", f"Refusals per run: mean {common.mean(refused):.2f}, worst {max(refused)}. "
              f"Mean of run medians: {common.mean([m['median_seconds'] for m in metrics]):.1f} s.", ""]
    return lines


def header(kind):
    return [f"# Document-summary evaluation: {kind}", "",
            f"Generated {datetime.now(timezone.utc).strftime('%Y-%m-%d %H:%M UTC')}. Frozen DEVELOPMENT notes only "
            "(committed FAKE documents), the frozen baseline pipeline, three runs per model.", ""]


def report_current(plan, runs):
    metrics = side_summary(runs, tolerance._load_screen())
    lines = header("current model") + render_runs("Current model", plan, metrics) + [CLOSING_LINE]
    return "\n".join(lines) + "\n", {"kind": "current", "model_identity": plan["identity"],
                                     "freeze_sha256": plan["freeze_sha256"], "split": SPLIT, "runs": metrics,
                                     "closing": CLOSING_LINE}


def report_compare(base_plan, base_runs, cand_plan, cand_runs):
    report = tolerance.compare(base_runs, cand_runs, SPLIT)
    report["scorer_version"] = tolerance.SCORER_VERSION
    for side in ("baseline", "candidate"):
        for item in report["runs"][side]:
            item.pop("answered_labels", None)
    lines = header("current model against a candidate model")
    lines += render_runs(f"Current ({base_plan['name']}): the baseline side", base_plan, report["runs"]["baseline"])
    lines += render_runs(f"Candidate ({cand_plan['name']}): the candidate side", cand_plan, report["runs"]["candidate"])
    lines += ["## Rules (tolerance.py, development split)", "", tolerance.render(report), "",
              "Rules that need a clinician's sheet or confirmed facts are PENDING; this page is a signal for choosing what "
              "to test next, not a verdict.", "", CLOSING_LINE]
    return "\n".join(lines) + "\n", {"kind": "compare", "current": base_plan["identity"], "candidate": cand_plan["identity"],
                                     "split": SPLIT, "report": report, "closing": CLOSING_LINE}


def write_results(folder, text, data):
    folder.mkdir(parents=True, exist_ok=True)
    (folder / "report.md").write_text(text, encoding="utf-8")
    (folder / "report.json").write_text(json.dumps(data, indent=2, sort_keys=True) + "\n", encoding="utf-8")


def print_plan(plans, send):
    for plan in plans:
        print(f"{plan['name']}: {plan['identity']}")
        for run in plan["runs"]:
            state = "recorded" if is_complete(run["recorded"], plan["freeze"]) else "to run"
            print(f"  run {run['number']}: {state} -> {run['recorded']}")
    print("plan only: add --yes-send to send the frozen development notes to the model(s)" if not send else "sending")


def main(argv=None, runner=None, registry=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = parser.add_subparsers(dest="command", required=True)
    for name in ("current", "compare"):
        step = sub.add_parser(name)
        step.add_argument("--out-dir", type=Path, required=True, help="a folder OUTSIDE the repository for the records and the report")
        step.add_argument("--registry", type=Path, default=registry or REGISTRY)
        step.add_argument("--baseline-tools", type=Path, required=True,
                          help="the baseline's gateway folder: tools/ai-clinical-summary-draft of a checkout of the v1 source "
                               "commit (FIXTURE-FREEZE.json, source_commit). Required, with no default: this branch's own "
                               "draft tools are NOT the baseline, because the PDF corpus change edited openrouter_agent.py")
        step.add_argument("--runs-log", type=Path, required=True, metavar="FILE",
                          help="the run log each runner appends its cost line to; required, with no default, and checked "
                               "for append before anything is sent (common.runs_log_ready)")
        step.add_argument("--yes-send", action="store_true", help="really send the notes; without it only the plan is printed")
    sub.choices["compare"].add_argument("--candidate", required=True, help="a candidate model name from models.json")
    args = parser.parse_args(argv)
    runner = runner or (lambda command: subprocess.run(command, check=False).returncode)
    try:
        refuse_repo_path(args.out_dir)
        models = load_registry(args.registry)
        settings = v1_settings()
        current_name = next(n for n, e in models.items() if e["role"] == "current")
        names = [current_name]
        if args.command == "compare":
            if args.candidate not in models or models[args.candidate]["role"] != "candidate":
                raise Refused(f"--candidate {args.candidate!r} is not a candidate in the registry "
                              f"({', '.join(n for n, e in models.items() if e['role'] == 'candidate') or 'none'})")
            names.append(args.candidate)
        plans = [prepare(n, models[n], settings, args.out_dir, args.baseline_tools, args.runs_log) for n in names]
        print_plan(plans, args.yes_send)
        if not args.yes_send:
            return 0  # a plan only: the run log is not opened (opening it for append would create it)
        common.runs_log_ready(args.runs_log)  # before the first send, as each runner checks it again before its own
        results = [execute(plan, runner) for plan in plans]
        for plan, (_, problems) in zip(plans, results):
            if problems:
                raise Refused(f"{plan['name']}: the records are not the three runs of the freeze: " + "; ".join(problems[:6]))
        if args.command == "current":
            text, data = report_current(plans[0], results[0][0])
            where = Path(args.out_dir) / "current-report"
        else:
            text, data = report_compare(plans[0], results[0][0], plans[1], results[1][0])
            where = Path(args.out_dir) / f"compare-{args.candidate}-report"
        write_results(where, text, data)
        print(text)
        print(f"written: {where / 'report.md'} and report.json")
        return 1 if data.get("report", {}).get("overall") == "FAIL" else 0
    except Refused as refused:
        print(f"REFUSED: {refused}")
        return 2
    except ValueError as refused:
        print(f"REFUSED: {refused}")
        return 2


if __name__ == "__main__":
    sys.exit(main())
