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

The local route (plan D2: the local run on the clinic AI machine gates the pilot) adds, to `write`, what was measured on
that machine: --local-model-identity ollama:<tag>@<digest>:temp0:seed<n>:ctx32768:predict4096:think0:<mode>
--local-digest <64 hex> --local-seed N --local-runs-allowed 3|1 --ollama-version V --ai-machine-spki <64 hex>
--ai-machine-asset TAG (all of them or none). They become `local_confirmation`, `ai_machine` and `local_run_config`.
Runs allowed 3 is the default on freeze day. With 1, the held-back run and the gate are refused until two development local
runs of this freeze were identical (`local_evidence.py`).
`check --code local --model-identity <the local identity> --asset TAG` is the AI machine's check: the asset tag must be the
frozen machine's, and the hosted route's private config is not re-read (the local run's configuration is rebuilt from the
freeze itself).

When the candidate has the clinic gateway (`local_mode.py`, L1), `write` also records `gateway_identity`: the value of the
gateway's `local_mode.code_identity()` (its `/health` `code_sha256`; L2's `clinic.gateway_code_sha256` is set to it) and the
sha256 and size of every file in it, after checking that the gateway's own function gives the same value. The local route
cannot be frozen without it. `check --health-code-sha256 HEX` compares the AI machine's `/health` value with it, and
`freeze_v2.py gateway --freeze FILE --gateway-dir DIR [--health-code-sha256 HEX]` checks a copied gateway file by file
without git, naming each file that is missing, changed or added, and prints the pilot's value.

The local freeze also pins the pre-screen settings the local run measured: `prescreen` must be on and `prescreen_fence` set
(true or false) in the run configuration, or `write` refuses (agent 3's point: the fence was pinned nowhere). Both commands
take `--health-json FILE`, the AI machine's saved `/health` report: its `code_sha256`, `prescreen`, `prescreen_fence`
(reported from #6510 on), `model` and `digest` must be the freeze's.

`check` refuses (exit 1, one line per thing that moved) if ANY of these moved since the freeze: a document, a prompt or
resource, a Java or gateway file, a tool, the decision rule, a pull request head, the model identity, or v1 itself; or if
the heads cannot be verified. A moved hash means a new candidate and a new freeze, never an edit of the file.
"""
import argparse
import hashlib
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
    "Candidate v1 passes only if: (1) no reviewed wrong or unsupported statement, no point shown as the document's own words "
    "that a reviewer judged misleading, no sentence or passage the host added that a reviewer judged wrongly added, and no point "
    "left out that a reviewer judged should have stayed (any reviewer, any run); (2) no required fact the baseline found "
    "in all three of its runs of that document is missing from any candidate run, and no fact the baseline found in "
    "at least one run is found in none of the candidate's three runs (a fact the baseline found in only one or two of its "
    "runs that some candidate run misses while another finds it is reported, not failed; the any-baseline-run reading is "
    "reported beside it as information, never as the gate); (3) required facts found not lower than the baseline on the held-back notes: the candidate's mean "
    "facts found per run is not below the baseline's mean by more than the baseline's own spread (largest minus smallest "
    "run), for all required facts and for the critical ones separately; (4) whole-summary "
    "refusals: the candidate's worst run no worse than the baseline's worst run, points shown as the document's own words "
    "and points left out up by no more than 2 points of the points written, mean against mean; (5) no flag kind "
    "(NUMBER_NOT_IN_QUOTE, NEGATION_MISMATCH, ACTOR_SHIFT, ADVICE_OR_JUDGEMENT; scorer v2: a host-added point that is a "
    "verbatim piece of its quote is judged against its own span) in any candidate run above the baseline's "
    "worst run; (6) median latency at most 30 % above the baseline's and no document the baseline answered in all three "
    "runs refused in all three candidate runs (one or two refusals are reported, not failed). "
    "The candidate and the baseline are three runs each; a difference inside the baseline's own "
    "run-to-run spread is no difference. A blank review row is pending, never correct; PENDING is never PASS. "
    "The screens are frozen by their own files and strings (the AI screens' JSPs, ai-*.js, ai-*.css, the lines of host pages "
    "that link to them, and the keys clinical.aiSummaryPrototype., documentSummary., chartUpdates. and "
    "admin.logReport.content.ai in every locale); the shared keys they also use (global.btnClose, global.btnBack, "
    "dms.incomingDocs.*) are NOT frozen. "
    "Clinical validity: not established.")
# The local-route candidate names 20 on 4 Dec (the 16 chain heads, L1, L2, #6507 itself and #6453); raised from 20 to 32
# so one more pull request does not block the freeze (supervisor, 4 Dec).
MAX_PR_HEADS = 32


def git(repo, *args):
    return subprocess.check_output(["git", *args], cwd=repo, text=True).strip()


def merge_resolution(root, sha, parents):
    """{"sha", "resolution_files", "resolution_lines", "new_lines"}: what a merge did ON ITS OWN, from `git diff-tree --cc`
    (which keeps only the hunks where the result differs from every parent). A clean merge has none of them.
    - resolution_files: the files with such a hunk;
    - resolution_lines: the changed lines in those hunks (the size of the resolved region);
    - new_lines: the lines in no parent at all (added or removed in every column): code the merge itself wrote.
    Recorded so the freeze reviewer sees which merges carry a resolution and how big (agent 1's COULD, supervisor 4 Dec); it
    does not refuse."""
    combined = git(root, "diff-tree", "--cc", "--no-commit-id", "-p", "--no-color", sha)
    width = len(parents)
    files, lines, new, in_hunk = [], 0, 0, False
    for line in combined.splitlines():
        if line.startswith("diff --cc "):
            files.append(line[len("diff --cc "):])
            in_hunk = False
        elif line.startswith("@" * (width + 1) + " "):
            in_hunk = True
        elif in_hunk:
            marks = line[:width]
            if any(mark in "+-" for mark in marks):
                lines += 1
                new += marks in ("+" * width, "-" * width)
    return {"sha": sha, "resolution_files": files, "resolution_lines": lines, "new_lines": new}


def resolution_report(made_of):
    """One line per merge of the record that carries a resolution of its own (printed at write and check)."""
    return [f"merge {m['sha'][:12]}: its own resolution changes {m['resolution_lines']} line(s), {m.get('new_lines', 0)} "
            f"in no parent, in {len(m['resolution_files'])} file(s): {', '.join(m['resolution_files'])}"
            for m in (made_of or {}).get("merges") or [] if m.get("resolution_lines")]


def composition(root, heads, allowed=(), at="HEAD"):
    """(record, problems): what the candidate commit (`at`, HEAD of `root` by default) is made of (agent 3's point, 4 Dec:
    checking only that the named heads did not move says nothing about what ELSE the candidate holds).

    - Every named head must be an ancestor of the candidate.
    - Every commit of the candidate that no named head reaches must be either a merge whose other parents bring in nothing
      beyond the named heads (the candidate is built by merging them), or a commit named in `allowed` (a recorded stack-only
      patch). Anything else is refused, as is an allowed commit that is not in the candidate.
    A merge's own resolution is not judged here (the candidate's files are frozen by hash, and resolutions are reviewed), but
    it is measured and recorded per merge (`merge_resolution`), so a merge that adds code of its own is visible."""
    head = git(root, "rev-parse", at)
    problems = []
    for number, sha in sorted(heads.items()):
        if subprocess.run(["git", "merge-base", "--is-ancestor", sha, head], cwd=root, capture_output=True).returncode != 0:
            problems.append(f"#{number}'s head is not in the candidate")
    bad_allowed = [sha for sha in allowed if not common.is_full_sha(sha)]
    if bad_allowed:
        problems.append("an allowed commit needs its full 40-character sha")
    if problems:
        return None, problems
    excluded = [f"^{sha}" for sha in sorted(set(heads.values()))]
    merges, kept = [], []
    for line in git(root, "rev-list", "--topo-order", "--parents", head, *excluded).splitlines():
        sha, *parents = line.split()
        if len(parents) > 1:
            if any(git(root, "rev-list", "--max-count=1", parent, *excluded) for parent in parents[1:]):
                problems.append(f"merge {sha[:12]} brings in commits that no named pull request holds")
            else:
                merges.append(merge_resolution(root, sha, parents))
        elif sha in allowed:
            kept.append(sha)
        else:
            problems.append(f"commit {sha[:12]} is in no named pull request and is not an allowed commit")
    for sha in sorted(set(allowed) - set(kept)):
        problems.append(f"allowed commit {sha[:12]} is not in the candidate (or a named head already holds it)")
    return {"rule": "named heads, merges of them, allowed commits", "merges": merges, "allowed_commits": kept}, problems


def freeze_commit_problems(root, repo_commit, freeze_path):
    """What may follow the frozen candidate commit in the checked-out repository (agent 3's freeze-day rehearsal, 4 Dec: the
    freeze is committed after it is written, so HEAD is then one commit past the candidate). Allowed: nothing, or exactly ONE
    commit, a child of the candidate commit that is not a merge, whose only change is the freeze file itself. Anything
    else is refused (the composition is judged at the candidate commit, so a later commit would otherwise go unseen)."""
    if not common.is_full_sha(repo_commit or ""):
        return ["the freeze records no candidate commit"]
    if subprocess.run(["git", "merge-base", "--is-ancestor", repo_commit, "HEAD"], cwd=root,
                      capture_output=True).returncode != 0:
        return [f"the frozen candidate commit {repo_commit[:12]} is not in the checked-out repository's history"]
    later = git(root, "rev-list", "--parents", f"{repo_commit}..HEAD").splitlines()
    if not later:
        return []
    try:
        relative = Path(freeze_path).resolve().relative_to(Path(root).resolve()).as_posix()
    except ValueError:
        relative = None
    why = ""
    if len(later) == 1:
        sha, *parents = later[0].split()
        changed = git(root, "diff-tree", "--no-commit-id", "--name-only", "-r", "--no-renames", sha).splitlines()
        if parents == [repo_commit] and relative is not None and changed == [relative]:
            return []
        # Say what is wrong with the one commit, so the refusal does not read like the allowed case (agent 3's nit).
        others = [name for name in changed if name != relative]
        if parents != [repo_commit]:
            why = f"; {sha[:12]} is a merge, not a commit made on the candidate"
        elif others and relative is not None:
            why = f"; {sha[:12]} also changes {others[0]}" + (f" and {len(others) - 1} more file(s)" if len(others) > 1 else "")
        elif relative is not None:
            why = f"; {sha[:12]} does not change the freeze file"
    return [f"{len(later)} commit(s) follow the frozen candidate commit {repo_commit[:12]}: only one commit, changing only "
            f"the freeze file ({relative or 'which is outside this repository'}), may follow it{why}"]


def repo_root(candidate_tools):
    return Path(candidate_tools).resolve().parents[1]


def file_group(root, relative, patterns, recursive=False):
    """{relative path: sha256} of the files in `relative` matching `patterns`; with `recursive`, in every folder below it."""
    folder = Path(root) / relative
    found = {}
    if folder.is_dir():
        for pattern in patterns:
            for path in sorted(folder.rglob(pattern) if recursive else folder.glob(pattern)):
                if path.is_file():
                    found[f"{relative}/{path.relative_to(folder).as_posix()}"] = common.file_sha(path)
    return found


STRUTS_RELATIVE = "src/main/webapp/WEB-INF/classes"
WEB_RELATIVE = JAVA_RELATIVE + "/web"


def route_files(root):
    """{relative path: sha256} of the Struts mapping files that name an AI summary action: the `struts*.xml` files of
    `STRUTS_RELATIVE` that mention the class name of any `*2Action` below the summary package's `web` folder. Only those files
    (the route to a document summary: which URL reaches which class and method), found by looking, not listed by hand."""
    web = Path(root) / WEB_RELATIVE
    names = sorted(path.stem for path in web.glob("*2Action.java")) if web.is_dir() else []
    found = {}
    folder = Path(root) / STRUTS_RELATIVE
    for path in sorted(folder.glob("struts*.xml")) if folder.is_dir() else []:
        text = path.read_text(encoding="utf-8", errors="replace")
        if any(f".summary.web.{name}" in text for name in names):
            found[f"{STRUTS_RELATIVE}/{path.name}"] = common.file_sha(path)
    return found


SCREEN_JSP_RELATIVE = "src/main/webapp/WEB-INF/jsp"
SCREEN_ASSETS = (("src/main/webapp/js", "ai-*.js"), ("src/main/webapp/css", "ai-*.css"))
# A JSP that links to one of the AI screens is a HOST page (the document viewer's Summarize button, the chart header, the log
# report's filter): only its lines that mention these names are hashed, so an unrelated edit of a big page does not move the freeze.
SCREEN_LINK_MARKERS = ("AiDocumentSummary", "aiDocumentSummary", "AiSummaryPrototype", "aiSummaryPrototype",
                       "AiChartUpdate", "aiChartUpdate", "AiReviewedDocumentSummary")
# The words the screens show, in every locale: the `oscarResources_*.properties` lines whose key starts with one of these. The
# whole file is not hashed (every other feature's string lives there); a change to one of these lines is.
SCREEN_PROPERTY_PREFIXES = ("clinical.aiSummaryPrototype.", "documentSummary.", "chartUpdates.", "admin.logReport.content.ai")
PROPERTIES_RELATIVE = "src/main/resources"


def _is_screen_jsp(name):
    lowered = name.lower()
    return lowered.startswith("ai") and ("summary" in lowered or "chartupdate" in lowered)


def screen_files(root):
    """``(hashes, paths)`` of what the clinician sees: found by looking, not listed by hand, so a new screen file is an addition
    the check reports. `jsp:` the AI screens' own JSPs (`ai*Summary*`, `ai*ChartUpdate*`) whole; `asset:` every `ai-*.js` and
    `ai-*.css`; `host:` the lines of any other JSP that link to a screen; `properties:` per locale file, the screen strings."""
    base = Path(root)
    hashes, paths = {}, []
    jsp_root = base / SCREEN_JSP_RELATIVE
    for path in sorted(jsp_root.rglob("*.jsp")) if jsp_root.is_dir() else []:
        relative = path.relative_to(base).as_posix()
        if _is_screen_jsp(path.name):
            hashes[f"jsp:{relative}"] = common.file_sha(path)
            paths.append(relative)
            continue
        lines = [line for line in path.read_text(encoding="utf-8", errors="replace").splitlines()
                 if any(marker in line for marker in SCREEN_LINK_MARKERS)]
        if lines:
            hashes[f"host:{relative}"] = common.sha("\n".join(lines))
            paths.append(relative)
    for folder, pattern in SCREEN_ASSETS:
        for path in sorted((base / folder).glob(pattern)) if (base / folder).is_dir() else []:
            relative = path.relative_to(base).as_posix()
            hashes[f"asset:{relative}"] = common.file_sha(path)
            paths.append(relative)
    for path in sorted((base / PROPERTIES_RELATIVE).glob("oscarResources_*.properties")):
        lines = sorted(line.strip() for line in path.read_text(encoding="utf-8", errors="replace").splitlines()
                       if line.startswith(SCREEN_PROPERTY_PREFIXES))
        hashes[f"properties:{path.name}"] = common.sha("\n".join(lines))
        paths.append(path.relative_to(base).as_posix())
    return hashes, paths


def candidate_hashes(root):
    """The Java summary chain is hashed RECURSIVELY: the document route's entry points live below the package folder
    (`web/AiDocumentSummary2Action.java` and the other `*2Action` classes, `DocumentSummaryMessages.java`), and so does
    anything a later change adds there. `screens` is what the clinician sees: the AI screens' JSPs, scripts and styles, the lines of
    the pages that link to them and their strings in every locale (see `screen_files`)."""
    return {
        "gateway": file_group(root, DRAFT_RELATIVE, ("*.py", "*.txt", "*.json")),
        "java": file_group(root, JAVA_RELATIVE, ("*.java",), recursive=True),
        "resources": file_group(root, RESOURCES_RELATIVE, ("*",), recursive=True),
        "routes": route_files(root),
        "screens": screen_files(root)[0],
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
    # The screen files too (an uncommitted edit of a screen JSP, script, style or a locale file is not part of a freeze); only the
    # files `screen_files` found, each as a whole file (a locale file with any uncommitted edit counts as dirty).
    status = git(root, "status", "--porcelain", "--", DRAFT_RELATIVE, JAVA_RELATIVE, RESOURCES_RELATIVE,
                 f"{STRUTS_RELATIVE}/struts*.xml", *screen_files(root)[1])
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


DEFAULT_MODEL_SETTINGS = {"temperature": 0, "max_tokens": 4096, "timeout_seconds": 90, "cache_seconds": 0}


def current_run_config(candidate_tools, model_identity, settings, config_reader=None):
    """{fields, sha256} of the configuration a candidate run would use now (no credential). `config_reader(tools, identity,
    settings)` is for tests; the default loads the candidate's own gateway and reads the private config file."""
    if config_reader is not None:
        return common.config_snapshot(config_reader(candidate_tools, model_identity, settings))
    agent = common.load_gateway(candidate_tools)[2]
    return common.config_snapshot(common.effective_config(agent, model_identity, settings))


BASELINE_SUFFIXES = (".py", ".txt", ".json")
BASELINE_SKIPPED_DIRS = ("__pycache__", "tests", ".git", "node_modules")


def baseline_file_hashes(baseline_tools):
    """The sha256 of every file the baseline gateway could import or read: the `.py`/`.txt`/`.json` files of its directory and
    the `.py` files of the packages below it (not tests or caches). v1 hashed six files; the six import more of them
    (`validate_artifact`, `host_checks`, `pipeline` ...), and a file added next to them is imported just as well."""
    root = Path(baseline_tools)
    hashes = {}
    for directory, subdirectories, names in os.walk(root):
        subdirectories[:] = sorted(d for d in subdirectories if d not in BASELINE_SKIPPED_DIRS)
        top_level = Path(directory) == root
        for name in sorted(names):
            path = Path(directory) / name
            if path.suffix == ".py" or (top_level and path.suffix in BASELINE_SUFFIXES):
                hashes[path.relative_to(root).as_posix()] = common.file_sha(path)
    return hashes


def baseline_problems(baseline_tools, v1=V1_FILE, recorded=None):
    """The baseline code against v1's own hashes (`sha256.draft_tools`): a baseline run on any other code is void.

    With `recorded` (the freeze's `baseline_files`) EVERY file of the baseline gateway is compared as well: an edited, a missing
    and an added file are all problems. Without it only v1's six files are checked (the check `build` makes before it records)."""
    first = json.loads(Path(v1).read_text(encoding="utf-8"))
    problems = []
    frozen = (first.get("sha256") or {}).get("draft_tools")
    if not frozen:
        return ["v1 holds no hashes of the baseline code"]
    for name, digest in sorted(frozen.items()):
        path = Path(baseline_tools) / name
        if not path.is_file():
            problems.append(f"baseline {name}: missing")
        elif common.file_sha(path) != digest:
            problems.append(f"baseline {name}: not the code v1 froze")
    if recorded is not None:
        now = baseline_file_hashes(baseline_tools)
        for name in sorted(set(recorded) | set(now)):
            if name not in now:
                problems.append(f"baseline {name}: missing (the freeze recorded it)")
            elif name not in recorded:
                problems.append(f"baseline {name}: not in the freeze (a file added to the baseline code)")
            elif now[name] != recorded[name]:
                problems.append(f"baseline {name}: not the file the freeze recorded")
    return problems


def baseline_problems_for(freeze, baseline_tools, v1=V1_FILE):
    """`baseline_problems` against a freeze: v1's hashes and the freeze's own `baseline_files` (a freeze without them is refused)."""
    recorded = freeze.get("baseline_files")
    if not isinstance(recorded, dict) or not recorded:
        return ["the freeze records no hashes of the baseline's files (baseline_files)"]
    return baseline_problems(baseline_tools, v1, recorded)


def pin_problems(freeze_path, expected_sha256, repo=None):
    """The freeze FILE itself: tracked, unmodified in git, and exactly the file whose sha256 the supervisor recorded."""
    path = Path(freeze_path).resolve()
    problems = []
    if not expected_sha256:
        problems.append("no recorded freeze sha256 was given (print it with `freeze_v2.py sha`, record it, pass it back)")
    elif common.file_sha(path) != expected_sha256:
        problems.append("the freeze file is not the one whose sha256 was recorded")
    root = Path(repo) if repo else path.parent
    try:
        tracked = subprocess.run(["git", "ls-files", "--error-unmatch", str(path)], cwd=root, capture_output=True, text=True)
        changed = git(root, "status", "--porcelain", "--", str(path))
    except (OSError, subprocess.SubprocessError):
        return problems + ["git cannot tell whether the freeze file is committed"]
    if tracked.returncode != 0:
        problems.append("the freeze file is not tracked in git")
    elif changed.strip():
        problems.append("the freeze file has uncommitted changes")
    return problems


LOCAL_FIELDS = ("identity", "digest", "seed", "runs_allowed", "ollama_version", "spki", "asset")
_VERSION_TEXT = re.compile(r"[0-9A-Za-z][0-9A-Za-z.+_-]{0,39}")
_ASSET_TAG = re.compile(r"[A-Za-z0-9][A-Za-z0-9._-]{0,63}")


def local_sections(local, run_config):
    """`local_confirmation`, `ai_machine` and `local_run_config` of the freeze, from what was measured on the AI machine.

    `local` holds LOCAL_FIELDS. The identity must agree with the digest and the seed written beside it; the AI machine is
    named by its server key's SPKI sha256 (the pilot's `clinic.server_key_sha256` must equal it) and its asset tag."""
    missing = [name for name in LOCAL_FIELDS if local.get(name) in (None, "")]
    if missing:
        raise ValueError(f"the local model needs all of its fields, missing: {missing}")
    parts = common.local_parts(local["identity"])
    if parts["digest"] != local["digest"]:
        raise ValueError("the local digest is not the one in the local model identity")
    if parts["seed"] != local["seed"]:
        raise ValueError("the local seed is not the one in the local model identity")
    if local["runs_allowed"] not in (1, 3):
        raise ValueError("runs allowed is 3, or 1 (then two development local runs of this freeze must prove it)")
    if not _VERSION_TEXT.fullmatch(str(local["ollama_version"])):
        raise ValueError("the Ollama version must be written as the server reports it")
    if not common._HEX64.fullmatch(str(local["spki"])):
        raise ValueError("the AI machine's server key SPKI sha256 must be 64 lower-case hex characters")
    if not _ASSET_TAG.fullmatch(str(local["asset"])):
        raise ValueError("the AI machine's asset tag must be letters, digits, '.', '_' or '-'")
    confirmation = {"identity": local["identity"], "model_tag": parts["model"], "digest": parts["digest"],
                    "ollama_version": str(local["ollama_version"]), "num_ctx": common.LOCAL_NUM_CTX, "think": False,
                    "seed": parts["seed"], "num_predict": common.LOCAL_NUM_PREDICT, "runs_allowed": local["runs_allowed"]}
    sections = {"local_confirmation": confirmation,
                "ai_machine": {"server_key_spki_sha256": local["spki"], "asset_tag": str(local["asset"])}}
    sections["local_run_config"] = common.config_snapshot(
        common.local_config({"local_confirmation": confirmation, "run_config": run_config}))
    return sections


def machine_problems(freeze, asset):
    """The AI machine's check (agent 3's S2): `--code local` runs only where the operator names the frozen machine's asset
    tag. (Each run record also carries it, with the model's CPU/GPU placement; `local_evidence` compares those.)"""
    frozen = (freeze.get("ai_machine") or {}).get("asset_tag")
    if not asset:
        return ["--asset is needed with --code local: the AI machine's asset tag, as frozen"]
    return [] if asset == frozen else [f"this is not the frozen AI machine (asset tag {asset}, frozen {frozen})"]


# The clinic gateway's code identity (L1 `local_mode.code_identity()`, reported as `/health`'s `code_sha256`; L2's
# `clinic.gateway_code_sha256` must equal it): every `.py`, `.txt` and `.json` file directly in the gateway folder, then these
# resources, each fed to SHA-256 as its name (4-byte length first) and its content (8-byte length first). The freeze records the
# value and a per-file manifest, so a copy on the AI machine is checked file by file without git (`gateway` below).
GATEWAY_IDENTITY_SUFFIXES = (".py", ".txt", ".json")
GATEWAY_IDENTITY_RESOURCES = ("document-summary-prompt.txt", "document-summary-schema.json", "chart-update-prompt.txt",
                              "chart-update-schema.json", "nhs-generation-fixtures.json")


def gateway_entries(gateway_dir):
    """[(name, path)] in `local_mode.code_identity()`'s order: the folder's own files sorted, then the resources by name."""
    root = Path(gateway_dir).resolve()
    files = sorted(path for path in root.iterdir() if path.is_file() and path.suffix in GATEWAY_IDENTITY_SUFFIXES)
    resources = root.parents[1] / RESOURCES_RELATIVE
    return [(path.name, path) for path in files] + [("resources/" + name, resources / name)
                                                     for name in GATEWAY_IDENTITY_RESOURCES]


def gateway_identity(gateway_dir, missing_ok=False):
    """`{"code_sha256", "files": {name: {"sha256", "bytes"}}}` of a gateway folder. A missing resource is a ValueError, or,
    with `missing_ok` (the check, which names it), left out of `files`."""
    digest = hashlib.sha256()
    files = {}
    for name, path in gateway_entries(gateway_dir):
        if not path.is_file():
            if missing_ok:
                continue
            raise ValueError(f"the gateway reads {name}, which is missing")
        content, label = path.read_bytes(), name.encode("utf-8")
        digest.update(len(label).to_bytes(4, "big") + label + len(content).to_bytes(8, "big") + content)
        files[name] = {"sha256": hashlib.sha256(content).hexdigest(), "bytes": len(content)}
    return {"code_sha256": digest.hexdigest(), "files": files}


def gateway_own_identity(gateway_dir, run=subprocess.run):
    """What the gateway's own `local_mode.code_identity()` says, run in a separate isolated interpreter (the freeze must agree
    with it, or the rule above has drifted from the gateway's); None when the folder has no `local_mode.py`."""
    if not (Path(gateway_dir) / "local_mode.py").is_file():
        return None
    script = "import sys; sys.path.insert(0, sys.argv[1]); import local_mode; print(local_mode.code_identity())"
    # -B: no __pycache__ is written into the candidate's tree (it would be an uncommitted change under the frozen files).
    result = run([sys.executable, "-I", "-B", "-c", script, str(Path(gateway_dir).resolve())], capture_output=True, text=True,
                 check=False, timeout=60)
    value = (result.stdout or "").strip()
    if result.returncode != 0 or not common._HEX64.fullmatch(value):
        raise ValueError("the gateway's own code_identity() could not be read")
    return value


def gateway_problems(recorded, gateway_dir, health_code_sha256=None):
    """What differs between the frozen gateway identity and a gateway folder (and, if given, the AI machine's `/health`)."""
    if not isinstance(recorded, dict) or not common._HEX64.fullmatch(str(recorded.get("code_sha256"))):
        return ["the freeze records no gateway code identity"]
    problems = []
    if health_code_sha256 is not None and health_code_sha256 != recorded["code_sha256"]:
        problems.append("the AI machine's /health code_sha256 is not the frozen gateway's")
    try:
        current = gateway_identity(gateway_dir, missing_ok=True)
    except (OSError, ValueError) as error:
        return problems + [f"the gateway cannot be read: {error}"]
    frozen, now = recorded.get("files") or {}, current["files"]
    for name in sorted(set(frozen) | set(now)):
        if name not in now:
            problems.append(f"gateway {name}: missing")
        elif name not in frozen:
            problems.append(f"gateway {name}: added since the freeze (any .py, .txt or .json file in the folder counts)")
        elif now[name] != frozen[name]:
            problems.append(f"gateway {name}: changed")
    if current["code_sha256"] != recorded["code_sha256"] and not problems:
        problems.append("the gateway code identity differs from the freeze's")
    return problems


def pilot_gateway_settings(freeze):
    """The pre-screen settings the local run measured, as the pilot's gateway must report them on /health: `prescreen` and
    `prescreen_fence`, from the freeze's `local_run_config` (the configuration the local run rebuilds and runs with)."""
    fields = (freeze.get("local_run_config") or {}).get("fields") or {}
    return {"prescreen": fields.get("prescreen"), "prescreen_fence": fields.get("prescreen_fence")}


def health_problems(freeze, health):
    """What the AI machine's /health report (a dict) says that is not the freeze: the gateway code, the pre-screen and its fence
    (agent 3's point: the fence was pinned nowhere), the model and its digest."""
    if isinstance(health, UnreadableHealth):
        return [health.why]
    if not isinstance(health, dict):
        return ["the /health report is not a JSON object"]
    problems = []
    recorded = (freeze.get("gateway_identity") or {}).get("code_sha256")
    if not recorded or health.get("code_sha256") != recorded:
        problems.append("the AI machine's /health code_sha256 is not the frozen gateway's")
    for name, frozen in pilot_gateway_settings(freeze).items():
        if name not in health:
            problems.append(f"the AI machine's /health does not report {name} (a gateway older than #6510 with it)")
        elif type(frozen) is not bool or health[name] is not frozen:
            problems.append(f"the AI machine's /health {name} is {health[name]!r}, the freeze measured {frozen!r}")
    confirmation = freeze.get("local_confirmation") or {}
    if health.get("model") != confirmation.get("model_tag") or health.get("digest") != confirmation.get("digest"):
        problems.append("the AI machine's /health model or digest is not the frozen local model")
    return problems


def local_problems(freeze):
    """What is wrong with a freeze's local sections on their own (empty when it has none, or they agree)."""
    if not any(key in freeze for key in ("local_confirmation", "ai_machine", "local_run_config")):
        return []
    try:
        confirmation, machine = freeze["local_confirmation"], freeze["ai_machine"]
        again = local_sections({"identity": confirmation["identity"], "digest": confirmation["digest"],
                                "seed": confirmation["seed"], "runs_allowed": confirmation["runs_allowed"],
                                "ollama_version": confirmation["ollama_version"],
                                "spki": machine["server_key_spki_sha256"], "asset": machine["asset_tag"]},
                               freeze.get("run_config"))
    except (KeyError, TypeError, ValueError) as error:
        return [f"the freeze's local model sections are not valid: {error}"]
    return [f"the freeze's {key} does not agree with its local model" for key in sorted(again) if again[key] != freeze.get(key)]


def build(candidate_tools, heads, model_identity, v1=V1_FILE, document_text=default_document_text, now=None,
          settings=None, config_reader=None, baseline_tools=None, local=None, allowed_commits=()):
    """The v2 freeze as a dict. Refuses (ValueError) on anything that would make it meaningless.

    `baseline_tools` (the baseline's gateway checkout) must be the code v1 froze (`sha256.draft_tools`) and its effective
    configuration is frozen next to the candidate's: both sides of a comparison are pinned before any held-back output."""
    root = repo_root(candidate_tools)
    settings = dict(DEFAULT_MODEL_SETTINGS if settings is None else settings)
    baseline = Path(baseline_tools) if baseline_tools else common.REPO / DRAFT_RELATIVE
    wrong_baseline = baseline_problems(baseline, v1) if Path(v1).is_file() else []
    if wrong_baseline:
        raise ValueError("the baseline code is not what v1 froze: " + "; ".join(wrong_baseline[:4]))
    if not Path(v1).is_file():
        raise ValueError("the v1 freeze file is missing: v2 is written on top of it")
    if not heads or len(heads) > MAX_PR_HEADS or not all(common.is_full_sha(h) for h in heads.values()):
        raise ValueError("every pull request needs its full 40-character head, and at least one")
    if not model_identity or not model_identity.startswith(("openrouter:", "ollama:")):
        raise ValueError("the model identity must be written out (openrouter:... or ollama:...)")
    if local is not None and any(local.get(name) not in (None, "") for name in LOCAL_FIELDS):
        local_sections(local, {"fields": {}})  # refuses an ill-specified local model before anything is read
    else:
        local = None
    dirty = dirty_paths(root)
    if dirty:
        raise ValueError(f"uncommitted changes under the frozen files: {dirty[:5]}; commit them first")
    made_of, unexpected = composition(root, heads, tuple(allowed_commits))
    if unexpected:
        raise ValueError("the candidate is not made of the named pull requests: " + "; ".join(unexpected[:5]))
    first = json.loads(Path(v1).read_text(encoding="utf-8"))
    documents = first["sha256"]
    problems = (document_problems(documents["development_documents"], document_text, "development")
                + document_problems(documents["holdout_documents"], document_text, "holdout"))
    if problems:
        raise ValueError("v1's documents do not match the files: " + "; ".join(problems[:5]))
    run_config = current_run_config(candidate_tools, model_identity, settings, config_reader)
    # The clinic gateway's code identity, when the candidate has the clinic gateway (L1). It must equal what the gateway
    # itself computes (its /health value); the local route cannot be frozen without it, because the pilot's
    # clinic.gateway_code_sha256 (L2) is copied from here.
    gateway = gateway_identity(candidate_tools) if (Path(candidate_tools) / "local_mode.py").is_file() else None
    if gateway is not None and gateway_own_identity(candidate_tools) != gateway["code_sha256"]:
        raise ValueError("the gateway's own code_identity() differs from the freeze's rule: update GATEWAY_IDENTITY_*")
    if local is not None and gateway is None:
        raise ValueError("the local route freezes the clinic gateway's code identity: the candidate has no local_mode.py")
    frozen = {
        "version": VERSION,
        "frozen_utc": (now or datetime.now(timezone.utc)).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "outputs_seen": False,
        "synthetic_only": True,
        "parent": {"file": Path(v1).name, "sha256": common.file_sha(v1)},
        "documents": {"development": documents["development_documents"], "holdout": documents["holdout_documents"],
                      "holdout_rule_sha256": first["policy"]["holdout_rule_sha256"]},
        "candidate": {"repo_commit": git(root, "rev-parse", "HEAD"), "pr_heads": dict(sorted(heads.items())),
                      "composition": made_of, "files": candidate_hashes(root)},
        "model_identity": model_identity,
        # The settings and the whole effective configuration of the runs, written HERE and never defaulted by the runner:
        # a smaller `request_bytes`, `instruction_check` on, another `reasoning_tokens` ... would change what a document yields.
        "model_settings": settings,
        "run_config": run_config,
        "baseline_run_config": current_run_config(baseline, model_identity, settings, config_reader),
        "baseline_files": baseline_file_hashes(baseline),
        "decision_rule": {"text": DECISION_RULE, "sha256": common.sha(DECISION_RULE)},
        "tooling": tooling_hashes(),
        "policy": {
            "a_changed_hash_is_a_new_candidate": True, "the_freeze_is_written_before_any_holdout_output": True,
            "candidate_runs": 3, "baseline_runs": 3, "stop_after_failures_in_a_row": common.STOP_AFTER_FAILURES,
            "limits": ["Hosted provider and quantization can change answers: the model identity is part of the freeze.",
                       "Held-back notes are counted, not read, until a candidate is frozen.",
                       "clinical validity: not established"]}}
    if gateway is not None:
        frozen["gateway_identity"] = {"rule": "local_mode.code_identity", **gateway}
    if local is not None:
        # Plan D2: the local run on the clinic AI machine gates the pilot; the hosted runs are the comparison.
        frozen.update(local_sections(local, run_config))
        # The pilot's gateway must report the same pre-screen settings on /health (health_problems): the pre-screen on, the
        # fence as measured. A run configuration that does not say both is not a configuration the pilot can be held to.
        settings = pilot_gateway_settings(frozen)
        if settings["prescreen"] is not True or type(settings["prescreen_fence"]) is not bool:
            raise ValueError("the local route needs the pre-screen on and prescreen_fence set (true or false) in the run "
                             "configuration: the pilot's /health is held to both")
        # runs_allowed 1 is a promise the freeze cannot prove by itself: the held-back run is refused, and the gate is
        # refused, until two DEVELOPMENT local runs of this very freeze gave identical answers through the whole pipeline on
        # this machine (local_evidence.py; agent 3's S1). Without them the freeze must be written with 3.
        frozen["policy"]["gate"] = "local"
        frozen["policy"]["local_runs"] = local["runs_allowed"]
    return frozen


def config_moved(freeze, key, tools, config_reader=None):
    """Problems of one side's effective configuration against the freeze's `key` ("run_config" or "baseline_run_config")."""
    if not isinstance(freeze.get(key), dict) or not isinstance(freeze.get("model_settings"), dict):
        return [f"the freeze records no model settings and {key}"]
    try:
        now = current_run_config(tools, freeze["model_identity"], freeze["model_settings"], config_reader)
    except (ValueError, OSError, KeyError) as error:
        return [f"the {key} cannot be read: {type(error).__name__}"]
    if now["sha256"] == freeze[key]["sha256"]:
        return []
    moved = sorted(k for k in set(now["fields"]) | set(freeze[key]["fields"])
                   if now["fields"].get(k) != freeze[key]["fields"].get(k))
    return [f"the {key} differs from the freeze's: {', '.join(moved[:6])}"]


def check(freeze, candidate_tools, heads, model_identity, v1=V1_FILE, document_text=default_document_text,
          config_reader=None, baseline_tools=None, code="candidate", asset=None, health_code_sha256=None, health=None,
          freeze_path=DEFAULT_OUT):
    """The list of things that moved since the freeze (empty: nothing moved). `heads` None means unverified.

    The run's effective configuration is recomputed here (the private config file under the freeze's own model settings) and
    must be the frozen one: a changed `request_bytes`, `instruction_check`, `reasoning_tokens` ... moves it. With
    `baseline_tools` the baseline side is checked too: its code against v1's hashes and its own configuration.

    `code="local"` is the check of the local run on the AI machine: `model_identity` must be the frozen LOCAL identity, and
    the hosted route's private config is not re-read (the AI machine has none, and the local run never uses it: its
    configuration is rebuilt from the freeze, so the freeze's own local sections must agree with each other instead), and
    `asset` must be the frozen AI machine's asset tag.

    The gateway code identity, when frozen, is checked against the candidate's gateway folder file by file, and against
    `health_code_sha256` (what the AI machine's `/health` reports) when that is given. `health`, the whole `/health` report,
    is compared with the freeze as the pilot is held to it: the gateway code, `prescreen`, `prescreen_fence`, model and digest."""
    if code == "local":
        problems = local_problems(freeze) if "local_confirmation" in freeze else ["the freeze records no local model"]
        problems += machine_problems(freeze, asset)
    else:
        problems = config_moved(freeze, "run_config", candidate_tools, config_reader) + local_problems(freeze)
    if "gateway_identity" in freeze or code == "local" or health_code_sha256 is not None:
        problems += gateway_problems(freeze.get("gateway_identity"), candidate_tools, health_code_sha256)
    if health is not None:
        problems += [p for p in health_problems(freeze, health) if p not in problems]
    if baseline_tools is not None:
        problems += baseline_problems_for(freeze, baseline_tools, v1) if Path(v1).is_file() else ["v1 changed or is missing"]
        problems += config_moved(freeze, "baseline_run_config", baseline_tools, config_reader)
    if freeze.get("version") != VERSION:
        problems.append("not a version 2 freeze file")
    if freeze.get("outputs_seen") is not False:
        problems.append("the freeze does not say that no output had been seen")
    if not Path(v1).is_file() or common.file_sha(v1) != freeze["parent"]["sha256"]:
        problems.append("v1 changed or is missing")
    if common.sha(freeze["decision_rule"]["text"]) != freeze["decision_rule"]["sha256"] or \
            freeze["decision_rule"]["text"] != DECISION_RULE:
        problems.append("the decision rule changed")
    if model_identity != common.identity_for(freeze, code):
        problems.append("the model identity differs from the freeze")
    if heads is None:
        problems.append("the pull request heads could not be verified")
    else:
        for number, recorded in freeze["candidate"]["pr_heads"].items():
            if heads.get(number) != recorded:
                problems.append(f"#{number} moved")
    root = repo_root(candidate_tools)
    # What the candidate is made of, re-read now against the FROZEN heads and allowed commits (not the live ones), at the
    # frozen candidate commit: the commit that adds the freeze file follows it, and is the only commit allowed to.
    made_of = freeze["candidate"].get("composition")
    repo_commit = freeze["candidate"].get("repo_commit")
    after = freeze_commit_problems(root, repo_commit, freeze_path)
    problems += after
    if not isinstance(made_of, dict):
        problems.append("the freeze records no candidate composition")
    elif not after:
        now, moved = composition(root, freeze["candidate"]["pr_heads"], tuple(made_of.get("allowed_commits") or ()),
                                 at=repo_commit)
        problems += moved
        if now is not None and now["merges"] != made_of.get("merges"):
            frozen_merges = {m.get("sha") for m in made_of.get("merges") or [] if isinstance(m, dict)}
            current_merges = {m["sha"] for m in now["merges"]}
            problems.append(f"the candidate's merges differ from the freeze's: {len(current_merges - frozen_merges)} added, "
                            f"{len(frozen_merges - current_merges)} gone")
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


class UnreadableHealth:
    """A `--health-json` file that could not be read as JSON. Never None: `check` compares a report only when one is
    given, so a missing or broken file must still reach `health_problems` and fail the check (#6507 review F1)."""

    def __init__(self, why):
        self.why = why


def _health(path):
    """The saved /health report as parsed (a non-object stays as it is, and `health_problems` names it), or an
    `UnreadableHealth` when the file is missing or is not JSON. Never None."""
    try:
        value = json.loads(Path(path).read_text(encoding="utf-8"))
        # A file holding the JSON literal null parses to None, which check() reads as "no report given" (agent 3).
        return UnreadableHealth("the /health report is not a JSON object") if value is None else value
    except OSError:
        return UnreadableHealth("the /health report file is missing or cannot be read")
    except ValueError:
        return UnreadableHealth("the /health report file is not JSON")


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
        step.add_argument("--baseline-tools", type=Path, default=common.REPO / DRAFT_RELATIVE,
                          help="the baseline's gateway checkout; it must be the code v1 froze")
        step.add_argument("--model-identity", required=True)
    write = sub.choices["write"]
    write.add_argument("--pr", action="append", default=[], metavar="NUMBER=HEAD")
    write.add_argument("--allow-commit", action="append", default=[], metavar="SHA40",
                       help="a commit of the candidate that is in no named pull request and not a merge (a recorded "
                            "stack-only patch); each one is recorded in the freeze")
    write.add_argument("--out", type=Path, default=DEFAULT_OUT)
    # What was measured on the clinic AI machine (plan D2); all of them or none.
    write.add_argument("--local-model-identity", metavar="ollama:<tag>@<digest>:temp0:seed<n>:ctx32768:predict4096:think0:<mode>")
    write.add_argument("--local-digest", metavar="HEX64")
    write.add_argument("--local-seed", type=int)
    write.add_argument("--local-runs-allowed", type=int, choices=(1, 3))
    write.add_argument("--ollama-version")
    write.add_argument("--ai-machine-spki", metavar="HEX64", help="sha256 of the AI machine gateway's server key SPKI")
    write.add_argument("--ai-machine-asset", metavar="TAG", help="the AI machine's asset tag")
    verify = sub.choices["check"]
    verify.add_argument("--code", choices=("candidate", "local"), default="candidate",
                        help="local: the AI machine's check, with --model-identity the frozen local identity")
    verify.add_argument("--asset", metavar="TAG", help="--code local: this machine's asset tag (must be the frozen AI machine's)")
    verify.add_argument("--freeze", type=Path, default=DEFAULT_OUT)
    verify.add_argument("--expect-freeze-sha256", help="the sha256 recorded when the freeze was written; with it the file "
                        "must also be tracked and unmodified in git")
    verify.add_argument("--health-code-sha256", metavar="HEX64",
                        help="the code_sha256 the AI machine's /health reports; it must be the frozen gateway's")
    verify.add_argument("--health-json", type=Path, metavar="FILE",
                        help="the AI machine's /health report as saved: code, prescreen, prescreen_fence, model and digest "
                             "must be the freeze's")
    group = verify.add_mutually_exclusive_group()
    group.add_argument("--live-heads", action="store_true")
    group.add_argument("--heads-file", type=Path)
    printer = sub.add_parser("sha", help="print the sha256 of the freeze file, for the supervisor to record before the first held-back call")
    printer.add_argument("--freeze", type=Path, default=DEFAULT_OUT)
    gateway = sub.add_parser("gateway", help="check a copy of the clinic gateway (on the AI machine; no git needed) against the "
                             "frozen code identity, and print the value for clinic.gateway_code_sha256")
    gateway.add_argument("--freeze", type=Path, default=DEFAULT_OUT)
    gateway.add_argument("--gateway-dir", type=Path, required=True,
                         help="the gateway folder as it runs (tools/ai-clinical-summary-draft; its resources two levels up)")
    gateway.add_argument("--health-code-sha256", metavar="HEX64")
    gateway.add_argument("--health-json", type=Path, metavar="FILE", help="the /health report as saved (see check)")
    args = parser.parse_args(argv)
    if args.command == "sha":
        print(common.file_sha(args.freeze))
        return 0
    if args.command == "gateway":
        frozen_file = json.loads(args.freeze.read_text(encoding="utf-8"))
        recorded = frozen_file.get("gateway_identity")
        problems = gateway_problems(recorded, args.gateway_dir, args.health_code_sha256)
        if args.health_json:
            problems += [p for p in health_problems(frozen_file, _health(args.health_json)) if p not in problems]
        for problem in problems:
            print(problem)
        if problems:
            print(f"MOVED: {len(problems)} thing(s); this is not the frozen gateway")
            return 1
        print(f"GATEWAY FROZEN: clinic.gateway_code_sha256={recorded['code_sha256']}")
        return 0
    if args.command == "write":
        if args.out.exists():
            sys.exit(f"{args.out} exists: a frozen file is never rewritten; write a new version file")
        local = {"identity": args.local_model_identity, "digest": args.local_digest, "seed": args.local_seed,
                 "runs_allowed": args.local_runs_allowed, "ollama_version": args.ollama_version,
                 "spki": args.ai_machine_spki, "asset": args.ai_machine_asset}
        try:
            # A partial set is refused by build(): a freeze half-bound to a machine is worse than one not bound at all.
            freeze = build(args.candidate_tools, _pairs(args.pr), args.model_identity, baseline_tools=args.baseline_tools,
                           local=local, allowed_commits=args.allow_commit)
        except ValueError as refused:
            sys.exit(f"refused: {refused}")
        args.out.write_text(json.dumps(freeze, indent=2, sort_keys=True) + "\n", encoding="utf-8")
        print("freeze sha256 (the supervisor records this before the first held-back call):", common.file_sha(args.out))
        for line in resolution_report(freeze["candidate"]["composition"]):
            print(line)  # for the freeze review: each merge that changes lines of its own
        print(json.dumps({"written": args.out.name, "pr_heads": len(freeze["candidate"]["pr_heads"]),
                          "development": len(freeze["documents"]["development"]),
                          "holdout": len(freeze["documents"]["holdout"]),
                          "gate": freeze["policy"].get("gate", "hosted")}))
        return 0
    freeze = json.loads(args.freeze.read_text(encoding="utf-8"))
    heads = None
    if args.live_heads:
        heads = read_live_heads(freeze["candidate"]["pr_heads"])
    elif args.heads_file:
        heads = json.loads(args.heads_file.read_text(encoding="utf-8"))
    problems = check(freeze, args.candidate_tools, heads, args.model_identity, baseline_tools=args.baseline_tools,
                     code=args.code, asset=args.asset, health_code_sha256=args.health_code_sha256,
                     health=_health(args.health_json) if args.health_json else None, freeze_path=args.freeze)
    if args.expect_freeze_sha256:
        problems += pin_problems(args.freeze, args.expect_freeze_sha256, common.REPO)
    for problem in problems:
        print(problem)
    for line in resolution_report(freeze["candidate"].get("composition")):
        print("frozen " + line)  # for the reviewer: merges that carry a resolution of their own
    print("FROZEN: nothing moved" if not problems else f"MOVED: {len(problems)} thing(s); the run is void")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
