#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""Write FIXTURE-FREEZE.json (v1) for the CARLOS document summary evaluation.

Run ONCE, before any model output on these documents is seen. It records, from files only (no network,
no model, no credential): which synthetic documents are development and which are holdout, the rule that
chose the holdout, and the sha256 of every document, case, prompt, schema, scorer and runner, plus the
model identity the first run will use. `test_freeze.py` recomputes all of it; a later change to anything
frozen is a NEW candidate and a new version file, never an edit of this one.
"""
import argparse
import hashlib
import json
import subprocess
import sys
from datetime import datetime, timezone
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[2]
DRAFT = REPO / "tools/ai-clinical-summary-draft"
sys.path.insert(0, str(DRAFT))

import document_distill as distill  # noqa: E402
import document_summary as document  # noqa: E402
import openrouter_agent as agent  # noqa: E402
from compare_document_models import CASES  # noqa: E402

VERSION = 1
# The model and settings the first run uses: the prototype's own paid-comparison configuration
# (compare_document_parasail.py), the bundled gateway's mode "balanced-reviewed".
MODEL = "qwen/qwen3.5-35b-a3b"
PROVIDER = "parasail"
SETTINGS = {"temperature": 0, "max_tokens": 4096, "timeout_seconds": 90, "cache_seconds": 0,
            "reasoning_tokens": 0, "mode": "balanced-reviewed", "repeats": 1,
            "zdr": True, "provider_fallbacks": False, "data_collection": "deny"}

# Written before any selection was made or any output seen.
HOLDOUT_RULE = (
    "Holdout = one note per patient, the LONGEST complete committed note (ties: the lowest note index), of every "
    "patient NHSSYN034 to NHSSYN050 that is not named on its own in any committed .md, .py, .java, .txt, .js or "
    ".cjs file (a range such as 'NHSSYN034-050' or 'NHSSYN001 to NHSSYN050' does not name a patient). "
    "Patients NHSSYN036, 038, 040, 043, 047 and 049 are named in DOCUMENT_READTIME.md and are development. "
    "No document of the holdout is read, tuned on or relabelled after its output is seen; a failure on it is "
    "reported and the candidate is rejected, or the holdout is retired and a new one frozen as holdout-v2.")
HOLDOUT_PATIENTS = [34, 35, 37, 39, 41, 42, 44, 45, 46, 48, 50]
DEVELOPMENT_PATIENT_RANGE = (4, 33)

CHART_CASES_DIR = REPO / "tools/ai-clinical-summary-eval/cases"
RESOURCES = REPO / "src/main/resources/clinical/summary"
JAVA = REPO / "src/main/java/io/github/carlos_emr/carlos/clinical/summary"
MYCARLOS_PDFS = Path("/root/mycarlos-wt/agent3-realpdf/scripts/summary-evaluation/real-pdf")


def sha(data):
    return hashlib.sha256(data if isinstance(data, bytes) else data.encode("utf-8")).hexdigest()


def file_sha(path):
    return sha(Path(path).read_bytes())


def longest(notes, fixture):
    bodies = [b for f, _, b in notes if f == fixture]
    index = sorted(range(len(bodies)), key=lambda i: -len(bodies[i]))[0]
    return index, bodies[index]


def document_entry(notes, fixture, index, label, family):
    body = [b for f, _, b in notes if f == fixture][index]
    return {"label": label, "fixture": fixture, "note_index": index, "characters": len(body),
            "document_sha256": sha(body), "family": family}


def git(*args, cwd=REPO):
    return subprocess.check_output(["git", *args], cwd=cwd, text=True).strip()


def build():
    notes, _labels = agent.committed_notes()
    development = [document_entry(notes, f, i, label, f"{f}-{label}") for f, i, label in CASES]
    first, last = DEVELOPMENT_PATIENT_RANGE
    for n in range(first, last + 1):
        fixture = f"NHSSYN{n:03d}"
        index, _ = longest(notes, fixture)
        development.append(document_entry(notes, fixture, index, fixture, fixture))
    holdout = []
    for n in HOLDOUT_PATIENTS:
        fixture = f"NHSSYN{n:03d}"
        index, _ = longest(notes, fixture)
        holdout.append(document_entry(notes, fixture, index, fixture, fixture))
    for n in (36, 38, 40, 43, 47, 49):  # development by the rule: named in committed prose
        fixture = f"NHSSYN{n:03d}"
        index, _ = longest(notes, fixture)
        development.append(document_entry(notes, fixture, index, fixture, fixture))
    cases = {}
    for path in sorted(CHART_CASES_DIR.glob("*.json")):
        split = "holdout" if path.stem.startswith("holdout-") else "development"
        cases[path.stem] = {"split": split, "case_sha256": file_sha(path), "run_in_this_baseline": False}
    pdfs = {}
    for name in ("make_fake_pdfs.py", "build_pdf_documents.py", "expected_facts_sheet.py",
                 "results/manifest.json", "results/manifest-control.json"):
        path = MYCARLOS_PDFS / name
        if path.exists():
            pdfs[name] = file_sha(path)
    scorer = {}
    for name in ("compare.py", "scorer_adapter.py"):
        path = HERE / "scorer" / name
        if path.exists():
            scorer[name] = file_sha(path)
    identity = (f"openrouter:{MODEL}:{PROVIDER}:temp{SETTINGS['temperature']}:reasoning{SETTINGS['reasoning_tokens']}"
                f":predict{SETTINGS['max_tokens']}:{SETTINGS['mode']}")
    return {
        "version": VERSION,
        "frozen_utc": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "outputs_seen": False,
        "synthetic_only": True,
        "baseline": "the #5656 prototype as it is today, without #6442-#6445",
        "source_branch": "feat/summary-ai-integration-20261104",
        "source_commit": git("rev-parse", "HEAD"),
        "model_identity": identity,
        "model": {"id": MODEL, "provider": PROVIDER, "settings": SETTINGS},
        "counts": {"development_documents": len(development), "holdout_documents": len(holdout),
                   "chart_cases": len(cases), "pdf_files_hashed": len(pdfs)},
        "policy": {
            "holdout_rule": HOLDOUT_RULE, "holdout_rule_sha256": sha(HOLDOUT_RULE),
            "development_may_be_tuned_on": True, "holdout_outputs_read_before_a_candidate_is_frozen": False,
            "a_changed_hash_is_a_new_candidate": True,
            "limits": [
                "The bundled gateway accepts only text equal to a complete committed NHS note, so the real-PDF set "
                "and the chart cases are frozen and hashed here but are NOT run in this baseline.",
                "All of NHSSYN034-050 were run by earlier prototype modes (quality/2026-09-22, 2026-09-23); the "
                "holdout is the patients never named on their own in committed prose, not documents never run.",
                "Hosted provider and quantization can change answers: the provider is part of the identity.",
                "Facts found by pattern are candidates until a person confirms them; clinical validity: not established."]},
        "sha256": {
            "development_documents": development, "holdout_documents": holdout,
            "chart_cases": cases, "real_pdf_set_mycarlos_worktree": pdfs,
            "prompt_document_summary": sha(document.PROMPT),
            "prompt_context": sha(distill.CONTEXT_PROMPT), "prompt_review": sha(distill.REVIEW_PROMPT),
            "schema_document_summary": sha(json.dumps(document.SCHEMA, sort_keys=True)),
            "resource_prompt_file": file_sha(RESOURCES / "document-summary-prompt.txt"),
            "resource_schema_file": file_sha(RESOURCES / "document-summary-schema.json"),
            "java": {p.name: file_sha(p) for p in sorted(JAVA.glob("DocumentSummary*.java"))},
            "draft_tools": {name: file_sha(DRAFT / name) for name in (
                "document_summary.py", "document_distill.py", "document_fidelity.py", "openrouter_agent.py",
                "compare_document_parasail.py", "compare_document_models.py")},
            "runner": {name: file_sha(HERE / name) for name in ("run_baseline.py", "build_freeze.py")
                       if (HERE / name).exists()},
            "scorer": scorer}}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--out", type=Path, default=HERE / "FIXTURE-FREEZE.json")
    args = parser.parse_args()
    if args.out.exists():
        sys.exit(f"{args.out} exists: a frozen file is never rewritten; write a new version file")
    freeze = build()
    args.out.write_text(json.dumps(freeze, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    print(json.dumps(freeze["counts"]))


if __name__ == "__main__":
    main()
