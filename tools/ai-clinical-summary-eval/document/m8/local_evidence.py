#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""May ONE held-back local run stand for three? Only on evidence from the run's own path (agent 3's M8-local S1 and S2).

A freeze written with `--local-runs-allowed 1` promises that the local model on the clinic AI machine answers the same way
every time. The promise is tested here, on two DEVELOPMENT runs of that very freeze made with
`holdout_runner.py --split development --code local --run 1` and `--run 2`. Those runs go through the whole pipeline: the
pre-screen classifier calls, the fenced and sectioned messages, review and repair, and L1's transport with its keep_alive
and num_predict. That is the path the held-back run takes. One direct chat per note (`determinism_check.py`) is only an
early hint and is not accepted as evidence.

The two runs are evidence only if all of these hold:
  * each record is a development record of THIS freeze, code `local`, the frozen local identity and `local_run_config`,
    served by `ollama-local`; run 1 and run 2, once each;
  * both runs answered the same notes, in the freeze's order: at least three different development notes (all of them if
    fewer are frozen), and every one of them accepted;
  * for every note, the accepted output's sha256 AND each model call's answer sha256, in order, are the same in both runs;
  * every record was made on the frozen AI machine (its asset tag) with the model in ONE placement (Ollama's `/api/ps`
    size and size_vram): a CPU fallback or another GPU split is another placement.

The held-back run is then refused before it starts unless this evidence holds, and voided if its model's placement is not
the evidence's. The gate (`tolerance.py --local L1 --local-determinism D1 D2`) checks all of it again, and also that the
held-back records show the same machine and placement.
"""
import common

MIN_NOTES = 3


def machine(records, freeze, name):
    """The one (asset tag, placement) of a run's records, or ValueError: every record on the frozen machine, one placement."""
    frozen = (freeze.get("ai_machine") or {}).get("asset_tag")
    seen = {common.canonical((r.get("machine") or {}).get("placement")) for r in records}
    assets = {(r.get("machine") or {}).get("asset_tag") for r in records}
    if assets != {frozen}:
        raise ValueError(f"{name}: not every record was made on the frozen AI machine ({frozen})")
    if len(seen) != 1:
        raise ValueError(f"{name}: the model's placement changed during the run (a CPU fallback or another GPU split)")
    placement = (records[0].get("machine") or {}).get("placement")
    if not (isinstance(placement, dict) and set(placement) == {"size", "size_vram"}
            and all(type(placement[k]) is int and placement[k] >= 0 for k in placement)):
        raise ValueError(f"{name}: the records do not show where the model ran (size and size_vram)")
    return frozen, placement


def _call_answers(record):
    answers = [call.get("answer_sha256") for call in record.get("calls") or []]
    if not answers or not all(common._HEX64.fullmatch(str(a)) for a in answers):
        raise ValueError("a record does not hash each model call's answer")
    return answers


def verify_development_runs(runs, freeze, freeze_sha):
    """The evidence summary, or ValueError. `runs` is [run 1's records, run 2's records], development, code local."""
    if len(runs) != 2:
        raise ValueError("the evidence is two development local runs (run 1 and run 2)")
    order = [e["document_sha256"] for e in freeze["documents"]["development"]]
    placements = []
    for number, records in enumerate(runs, start=1):
        name = f"development local run {number}"
        if not records:
            raise ValueError(f"{name}: no records")
        problems = [p for p in common.run_problems(records, freeze, freeze_sha, "development", "local", number)
                    # a development run may stop after a few notes (--limit): only those notes are compared
                    if not p.startswith(f"{len(records)} records for") and p != "the documents are not the freeze's, in the freeze's order"]
        shas = [r.get("document_sha256") for r in records]
        if shas != [s for s in order if s in set(shas)] or not set(shas) <= set(order):
            problems.append("the documents are not the freeze's development notes, in the freeze's order")
        if problems:
            raise ValueError(f"{name}: " + "; ".join(problems[:6]))
        placements.append(machine(records, freeze, name))
    first, second = runs
    if [r["document_sha256"] for r in first] != [r["document_sha256"] for r in second]:
        raise ValueError("the two development runs did not answer the same notes")
    needed = min(MIN_NOTES, len(order))
    if len({r["document_sha256"] for r in first}) < needed:
        raise ValueError(f"the two development runs compare fewer than {needed} different notes")
    if placements[0] != placements[1]:
        raise ValueError("the two development runs did not run the model in the same placement")
    notes = []
    for one, two in zip(first, second):
        if not (one.get("accepted") and two.get("accepted")):
            raise ValueError("a note was not accepted in both development runs: one run cannot stand for three")
        if one.get("answer_sha256") != two.get("answer_sha256") or _call_answers(one) != _call_answers(two):
            raise ValueError("the two development runs answered a note differently: the held-back run is made three times "
                             "(a new freeze with --local-runs-allowed 3)")
        notes.append({"document_sha256": one["document_sha256"], "answer_sha256": one["answer_sha256"],
                      "calls": len(one["calls"])})
    asset, placement = placements[0]
    return {"notes": notes, "asset_tag": asset, "placement": placement,
            "statement": "two development runs of this freeze through the whole local pipeline were identical"}


def held_back_matches(records, evidence, freeze):
    """Problems of the held-back local run against the evidence: the same machine and the same model placement."""
    try:
        asset, placement = machine(records, freeze, "the held-back local run")
    except ValueError as error:
        return [str(error)]
    if (asset, placement) != (evidence["asset_tag"], evidence["placement"]):
        return ["the held-back local run did not run the model where the development evidence did"]
    return []
