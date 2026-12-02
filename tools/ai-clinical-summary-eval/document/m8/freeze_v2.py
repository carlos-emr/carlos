#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""Write and check FIXTURE-FREEZE-v2.json: the candidate frozen before the held-back notes are run.

v1 (`build_freeze.py`) froze the BASELINE: documents, prompts, scorer, runner and model identity. v2 freezes the
CANDIDATE by NAMING the chain, not containing it: the head of every pull request in it, the sha256 of the gateway
(Python), Java and resource files of the candidate's checkout, the model identity the runs will use, the decision rule
and these M8 tools themselves. It is written BEFORE any held-back output of the candidate exists (`outputs_seen` is
false), by reading files and, for the heads, `gh pr view` (or a file the caller supplies). Nothing here calls a model,
reads an answer or prints a document label.

  freeze_v2.py write --candidate-tools PATH --pr 5656=<40-hex> --pr 6442=... --model-identity ID [--out FILE]
  freeze_v2.py check --freeze FILE --candidate-tools PATH (--live-heads | --heads-file FILE) --model-identity ID

`check` refuses (exit 1, one line per thing that moved) if ANY of these moved since the freeze: a document, a prompt or
resource, a Java or gateway file, a tool, the decision rule, a pull request head, the model identity, or v1 itself; or if
the heads cannot be verified. A moved hash means a new candidate and a new freeze, never an edit of the file.
"""
import argparse
import json
import os
import re
import subprocess
import sys
from datetime import datetime, timezone
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import common  # noqa: E402

VERSION = 2
V1_FILE = common.DOCUMENT / "FIXTURE-FREEZE.json"
DEFAULT_OUT = common.DOCUMENT / "FIXTURE-FREEZE-v2.json"
DRAFT_RELATIVE = "tools/ai-clinical-summary-draft"
JAVA_RELATIVE = "src/main/java/io/github/carlos_emr/carlos/clinical/summary"
RESOURCES_RELATIVE = "src/main/resources/clinical/summary"
DECISION_RULE = (
    "Candidate v1 passes only if: (1) no reviewed wrong or unsupported statement; (2) no required fact the baseline found "
    "is lost, in any run; (3) required facts found not lower than the baseline on the held-back notes; (4) whole-summary "
    "refusals: the candidate's worst run no worse than the baseline's worst run, points shown as the document's own words "
    "and points left out up by no more than 2 points of the points written, mean against mean; (5) no flag kind "
    "(NUMBER_NOT_IN_QUOTE, NEGATION_MISMATCH, ACTOR_SHIFT, ADVICE_OR_JUDGEMENT; scorer v2: a host-added point that is a "
    "verbatim piece of its quote is judged against its own span) in any candidate run above the baseline's "
    "worst run; (6) median latency at most 30 % above the baseline's and no document the baseline answered in all three "
    "runs refused in all three candidate runs (one or two refusals are reported, not failed). "
    "The candidate and the baseline are three runs each; a difference inside the baseline's own "
    "run-to-run spread is no difference. A blank review row is pending, never correct; PENDING is never PASS. "
    "Clinical validity: not established.")
MAX_PR_HEADS = 16  # the composed candidate names 13 pull requests (stack 4); 12 was the first guess


def git(repo, *args):
    return subprocess.check_output(["git", *args], cwd=repo, text=True).strip()


def repo_root(candidate_tools):
    return Path(candidate_tools).resolve().parents[1]


def file_group(root, relative, patterns):
    """{relative path: sha256} of the files directly in `relative` matching `patterns` (not recursive)."""
    folder = Path(root) / relative
    found = {}
    if folder.is_dir():
        for pattern in patterns:
            for path in sorted(folder.glob(pattern)):
                if path.is_file():
                    found[f"{relative}/{path.name}"] = common.file_sha(path)
    return found


def candidate_hashes(root):
    return {
        "gateway": file_group(root, DRAFT_RELATIVE, ("*.py", "*.txt", "*.json")),
        "java": file_group(root, JAVA_RELATIVE, ("*.java",)),
        "resources": file_group(root, RESOURCES_RELATIVE, ("*",)),
    }


def tooling_hashes():
    """The eval side's own code: the runner, the scorer, the freeze tools and these M8 tools."""
    found = {}
    for folder, patterns in ((common.DOCUMENT, ("*.py",)), (common.M8, ("*.py",)), (common.SCORER, ("*.py",))):
        for pattern in patterns:
            for path in sorted(folder.glob(pattern)):
                found[str(path.relative_to(common.DOCUMENT))] = common.file_sha(path)
    return found


def dirty_paths(root):
    """Paths under the frozen groups with uncommitted changes (tracked or not): a freeze is of committed files."""
    status = git(root, "status", "--porcelain", "--", DRAFT_RELATIVE, JAVA_RELATIVE, RESOURCES_RELATIVE)
    return [line[3:] for line in status.splitlines() if line.strip()]


def read_live_heads(numbers, run=subprocess.run):
    """{number: head sha} from `gh pr view`, one call per pull request. Needs `gh` and read access, nothing else."""
    heads = {}
    for number in numbers:
        result = run(["gh", "pr", "view", str(number), "-R", "carlos-emr/carlos", "--json", "headRefOid",
                      "--jq", ".headRefOid"], capture_output=True, text=True, check=False)
        head = (result.stdout or "").strip()
        if result.returncode != 0 or not common.is_full_sha(head):
            raise RuntimeError(f"cannot read the head of #{number}")
        heads[str(number)] = head
    return heads


def default_document_text(entry):
    sys.path.insert(0, str(common.REPO / DRAFT_RELATIVE))
    import openrouter_agent as agent  # noqa: PLC0415 (heavy; only needed when documents are verified)
    notes, _ = agent.committed_notes()
    return [b for f, _, b in notes if f == entry["fixture"]][entry["note_index"]]


def document_problems(entries, document_text, kind):
    problems = []
    for position, entry in enumerate(entries, start=1):
        try:
            current = common.sha(document_text(entry))
        except (IndexError, KeyError, OSError):
            problems.append(f"{kind} document {position}: no longer found")
            continue
        if current != entry["document_sha256"]:
            problems.append(f"{kind} document {position}: changed")
    return problems


def build(candidate_tools, heads, model_identity, v1=V1_FILE, document_text=default_document_text, now=None):
    """The v2 freeze as a dict. Refuses (ValueError) on anything that would make it meaningless."""
    root = repo_root(candidate_tools)
    if not Path(v1).is_file():
        raise ValueError("the v1 freeze file is missing: v2 is written on top of it")
    if not heads or len(heads) > MAX_PR_HEADS or not all(common.is_full_sha(h) for h in heads.values()):
        raise ValueError("every pull request needs its full 40-character head, and at least one")
    if not model_identity or not model_identity.startswith(("openrouter:", "ollama:")):
        raise ValueError("the model identity must be written out (openrouter:... or ollama:...)")
    dirty = dirty_paths(root)
    if dirty:
        raise ValueError(f"uncommitted changes under the frozen files: {dirty[:5]}; commit them first")
    first = json.loads(Path(v1).read_text(encoding="utf-8"))
    documents = first["sha256"]
    problems = (document_problems(documents["development_documents"], document_text, "development")
                + document_problems(documents["holdout_documents"], document_text, "holdout"))
    if problems:
        raise ValueError("v1's documents do not match the files: " + "; ".join(problems[:5]))
    return {
        "version": VERSION,
        "frozen_utc": (now or datetime.now(timezone.utc)).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "outputs_seen": False,
        "synthetic_only": True,
        "parent": {"file": Path(v1).name, "sha256": common.file_sha(v1)},
        "documents": {"development": documents["development_documents"], "holdout": documents["holdout_documents"],
                      "holdout_rule_sha256": first["policy"]["holdout_rule_sha256"]},
        "candidate": {"repo_commit": git(root, "rev-parse", "HEAD"), "pr_heads": dict(sorted(heads.items())),
                      "files": candidate_hashes(root)},
        "model_identity": model_identity,
        "decision_rule": {"text": DECISION_RULE, "sha256": common.sha(DECISION_RULE)},
        "tooling": tooling_hashes(),
        "policy": {
            "a_changed_hash_is_a_new_candidate": True, "the_freeze_is_written_before_any_holdout_output": True,
            "candidate_runs": 3, "baseline_runs": 3, "stop_after_failures_in_a_row": common.STOP_AFTER_FAILURES,
            "limits": ["Hosted provider and quantization can change answers: the model identity is part of the freeze.",
                       "Held-back notes are counted, not read, until a candidate is frozen.",
                       "clinical validity: not established"]}}


def check(freeze, candidate_tools, heads, model_identity, v1=V1_FILE, document_text=default_document_text):
    """The list of things that moved since the freeze (empty: nothing moved). `heads` None means unverified."""
    problems = []
    if freeze.get("version") != VERSION:
        problems.append("not a version 2 freeze file")
    if freeze.get("outputs_seen") is not False:
        problems.append("the freeze does not say that no output had been seen")
    if not Path(v1).is_file() or common.file_sha(v1) != freeze["parent"]["sha256"]:
        problems.append("v1 changed or is missing")
    if common.sha(freeze["decision_rule"]["text"]) != freeze["decision_rule"]["sha256"] or \
            freeze["decision_rule"]["text"] != DECISION_RULE:
        problems.append("the decision rule changed")
    if model_identity != freeze["model_identity"]:
        problems.append("the model identity differs from the freeze")
    if heads is None:
        problems.append("the pull request heads could not be verified")
    else:
        for number, recorded in freeze["candidate"]["pr_heads"].items():
            if heads.get(number) != recorded:
                problems.append(f"#{number} moved")
    root = repo_root(candidate_tools)
    current = candidate_hashes(root)
    for group, recorded in freeze["candidate"]["files"].items():
        for name, digest in recorded.items():
            if name not in current[group]:
                problems.append(f"{name}: missing")
            elif current[group][name] != digest:
                problems.append(f"{name}: changed")
        for name in sorted(set(current[group]) - set(recorded)):
            problems.append(f"{name}: added since the freeze")
    tools = tooling_hashes()
    for name, digest in freeze["tooling"].items():
        if name not in tools:
            problems.append(f"tool {name}: missing")
        elif tools[name] != digest:
            problems.append(f"tool {name}: changed")
    for name in sorted(set(tools) - set(freeze["tooling"])):
        problems.append(f"tool {name}: added since the freeze")
    problems += document_problems(freeze["documents"]["development"], document_text, "development")
    problems += document_problems(freeze["documents"]["holdout"], document_text, "holdout")
    return problems


def _pairs(values):
    heads = {}
    for item in values:
        number, _, head = item.partition("=")
        if not number.isdigit() or not head:
            raise SystemExit(f"--pr wants NUMBER=HEAD, got {item!r}")
        heads[number] = head
    return heads


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = parser.add_subparsers(dest="command", required=True)
    for name in ("write", "check"):
        step = sub.add_parser(name)
        step.add_argument("--candidate-tools", type=Path,
                          default=Path(os.environ.get("CARLOS_DRAFT_TOOLS") or common.REPO / DRAFT_RELATIVE))
        step.add_argument("--model-identity", required=True)
    write = sub.choices["write"]
    write.add_argument("--pr", action="append", default=[], metavar="NUMBER=HEAD")
    write.add_argument("--out", type=Path, default=DEFAULT_OUT)
    verify = sub.choices["check"]
    verify.add_argument("--freeze", type=Path, default=DEFAULT_OUT)
    group = verify.add_mutually_exclusive_group()
    group.add_argument("--live-heads", action="store_true")
    group.add_argument("--heads-file", type=Path)
    args = parser.parse_args(argv)
    if args.command == "write":
        if args.out.exists():
            sys.exit(f"{args.out} exists: a frozen file is never rewritten; write a new version file")
        try:
            freeze = build(args.candidate_tools, _pairs(args.pr), args.model_identity)
        except ValueError as refused:
            sys.exit(f"refused: {refused}")
        args.out.write_text(json.dumps(freeze, indent=2, sort_keys=True) + "\n", encoding="utf-8")
        print(json.dumps({"written": args.out.name, "pr_heads": len(freeze["candidate"]["pr_heads"]),
                          "development": len(freeze["documents"]["development"]),
                          "holdout": len(freeze["documents"]["holdout"])}))
        return 0
    freeze = json.loads(args.freeze.read_text(encoding="utf-8"))
    heads = None
    if args.live_heads:
        heads = read_live_heads(freeze["candidate"]["pr_heads"])
    elif args.heads_file:
        heads = json.loads(args.heads_file.read_text(encoding="utf-8"))
    problems = check(freeze, args.candidate_tools, heads, args.model_identity)
    for problem in problems:
        print(problem)
    print("FROZEN: nothing moved" if not problems else f"MOVED: {len(problems)} thing(s); the run is void")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
