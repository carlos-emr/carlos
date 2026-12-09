#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""Compare a candidate's three runs with the baseline's three runs, by the tolerance written before the run.

Rule text: freeze design section 3 and 3a (`carlos-summary-eval-freeze-design-20261201.md`), applied as follows.
Only counts leave this tool: a report names a document by its POSITION in the baseline's first run file ("document 4"),
never by its label, and quotes no answer, so it can be run on the held-back notes without reading them.

  Rule 4  whole-summary refusals: the candidate's WORST run may not exceed the baseline's WORST run; the means are
          compared and a difference inside the baseline's own run-to-run spread is "no difference". Points shown as the
          document's own words, and points left out (when the records say which), may not rise by more than 2 points
          of the points written, mean against mean.
  Rule 5  flags (NUMBER_NOT_IN_QUOTE, NEGATION_MISMATCH, ACTOR_SHIFT, ADVICE_OR_JUDGEMENT, from scorer v2: v1's
          screen, except that a host-added point whose every sentence is a verbatim piece of its quote is judged
          against that exact span; `--scorer 1` gives v1): per kind, a count in ANY candidate run above the baseline's
          WORST run is a new flag. On the held-back notes that fails; on development notes it needs a written reason
          (REASON-NEEDED). Each row also shows the counts on model points and on host-added points, and whether the
          excess is inside the baseline's own spread.
  Rule 6  median latency: the candidate's mean of run medians at most 30 % above the baseline's, and a difference
          inside the baseline's spread is no difference; no document that the baseline answered in ALL its runs may
          be refused in ALL THREE candidate runs (one or two refusals are reported, not failed).
  Rules 1, 2, 3 (reviewed wrong or unsupported statements, required facts) need the clinician's sheet and the confirmed
  facts: PENDING here unless `--review-summary` (from review_sheet.py check) supplies rule 1.

Nothing here is a clinical judgement. The report always ends with "clinical validity: not established".
The six files must be THE three runs of their side under THIS freeze (`--freeze`): see `common.run_set_problems` (code, split,
run numbers 1, 2 and 3 once each, freeze hash, identity, configuration, the freeze's documents in its order, the served model).
A review summary is used only if it is complete and bound to these run files and this freeze (`review_sheet.validate_summary`).
  Rules 2 and 3 (required facts): `--facts FILE` (see facts_rules.py: the key facts and how a fact is found, the reading of rule 2
  that is used and why) computes them; without it they stay PENDING. They count facts found by pattern, which are candidates until a
  person has confirmed them on the sheet; rule 1 stays the sheet's.
  The local gate (plan D2, a freeze whose policy.gate is "local"): `--local L1 [L2 L3] --gate local` scores the local run(s)
  from the clinic AI machine as the candidate against the three baseline runs. With runs_allowed 1 the one run stands for all
  three only with `--local-determinism D1 D2`: development local runs 1 and 2 of this freeze, identical through the whole
  pipeline, on the frozen machine and the held-back run's model placement (local_evidence.py). The hosted candidate's runs
  are scored beside it and marked NOT gating. A review summary must then be bound to the local run files
  (`review_sheet.py ... --side local`).
Usage: tolerance.py --freeze FREEZE.json --baseline B1 B2 B3 --candidate C1 C2 C3 --split development|holdout [--out report.json]
       [--local L1 [L2 L3] --gate local [--local-determinism D1 D2]] [--review-summary SUMMARY.json]
       [--facts FACTS.json [--allow-pending-facts]]
"""
import argparse
import importlib.util
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import common  # noqa: E402
import facts_rules  # noqa: E402
import local_evidence  # noqa: E402
import review_sheet  # noqa: E402

RUNS_REQUIRED = 3
OWN_WORDS_RISE_LIMIT = 0.02  # 2 points of the points written
LATENCY_LIMIT = 1.30
NOT_CLINICAL = "clinical validity: not established"
# Rule 6 (decided 2 Dec 2026, before any held-back note): a document the baseline answered in all three runs fails the
# candidate when it is refused in this many of the three candidate runs. "Any run" false-alarmed on 53.6 % of 1,680
# splits of nine SAME-CODE runs into three against three, "two of three" on 19.0 %, "all three" on 1.2 %; see
# carlos-m8-rehearsal-20261202.md, "rule changes for Ben". One or two refusals are reported, not failed.
CANDIDATE_REFUSAL_RUNS = 3


SCORER_VERSION = 2


def _load_screen(version=SCORER_VERSION):
    """The scorer's `screen`: v2 (compare_v2.py: a host-added verbatim point is judged against its own span, decided before
    any held-back note was run) or, for comparison, the frozen v1 (compare.py)."""
    spec = importlib.util.spec_from_file_location(f"scorer_compare_{version}", common.SCORER /
                                                  ("compare_v2.py" if version == 2 else "compare.py"))
    module = importlib.util.module_from_spec(spec)
    sys.modules.setdefault(f"scorer_compare_{version}", module)
    spec.loader.exec_module(module)
    return module.screen


def own_words(point):
    """A point that is the document's own words: its text is its evidence, copied (whitespace aside)."""
    text = " ".join(str(point.get("text", "")).split())
    quote = " ".join(" ".join(point.get("evidence") or []).split())
    return bool(text) and text == quote


HOST_ADDED_KINDS = ("added_negative", "added_sentence", "added_passage")


def run_metrics(records, screen):
    answered = [r for r in records if r.get("accepted")]
    points = [p for r in answered for p in ((r.get("output") or {}).get("points") or [])]
    flags = {kind: 0 for kind in common.FLAG_KINDS}
    host_added_flags = {kind: 0 for kind in common.FLAG_KINDS}  # the same flags, only on host-added points (for display)
    for record in answered:
        entry = common.final_entry(record)
        record_points = (record.get("output") or {}).get("points") or []
        for index, point in enumerate(record_points):
            point_kind = entry["kinds"][index] if entry is not None and index < len(entry["kinds"]) else None
            found = screen({"text": point.get("text", ""), "quote": " ".join(point.get("evidence") or []),
                            "located": True, "kind": point_kind}, "en", [])
            for flag in found:
                kind = flag.split(":", 1)[0]
                if kind in flags:
                    flags[kind] += 1
                    if point_kind in HOST_ADDED_KINDS:
                        host_added_flags[kind] += 1
    # `kinds` and `left_out` come from the accepted review-trace entry (document_distill.run). Without them in EVERY
    # answered record of the run, the run has no marked kinds and the structural reading is used for both sides.
    entries = [common.final_entry(r) for r in answered]
    marked = bool(answered) and all(e is not None for e in entries)
    left_out = sum(len(e.get("left_out") or []) for e in entries) if marked and all("left_out" in e for e in entries) \
        else None
    kind_own = sum(list(e["kinds"]).count("own_words") for e in entries) if marked else None
    return {
        "documents": len(records), "answered": len(answered), "refused": len(records) - len(answered),
        "median_seconds": common.median([float(r.get("seconds") or 0) for r in records]),
        "points": len(points), "own_words_structural": sum(own_words(p) for p in points),
        "own_words_marked": kind_own, "left_out": left_out,
        "flags": flags, "flags_on_host_added_points": host_added_flags,
        "answered_labels": sorted(r["label"] for r in answered),
    }


def spread(values):
    return (max(values) - min(values)) if values else 0


def difference(candidate, baseline, band):
    """'higher', 'lower' or 'no difference': a gap inside the baseline's own spread is no difference."""
    gap = candidate - baseline
    if abs(gap) <= band:
        return "no difference"
    return "higher" if gap > 0 else "lower"


def shape_problems(baseline_runs, candidate_runs):
    """What is wrong with the six runs as a SET, whatever the freeze: every one of them covers the SAME documents, in the
    SAME order, each once. (Checking only run 1 of each side let a run 2 that answered document 1 twice and never
    document 6, or six unrelated documents, be compared.)"""
    problems = []
    order = [r.get("label") for r in baseline_runs[0]]
    if len(set(order)) != len(order):
        problems.append("a document appears twice in a run")
    for side, runs in (("baseline", baseline_runs), ("candidate", candidate_runs)):
        for number, records in enumerate(runs, start=1):
            labels = [r.get("label") for r in records]
            if labels != order:
                problems.append(f"{side} run {number} does not cover the same documents in the same order (or misses one)")
    return problems


def local_run_problems(local_runs, freeze, freeze_sha, split):
    """The local run(s) as THE local runs the freeze allows: `runs_allowed` files, numbered 1..runs_allowed once each, each
    the local run of this freeze and split (local identity, `local_run_config`, provider `ollama-local`, the documents)."""
    allowed = (freeze.get("local_confirmation") or {}).get("runs_allowed")
    if allowed not in (1, 3):
        return ["the freeze records no local model (local_confirmation.runs_allowed)"]
    if len(local_runs) != allowed:
        return [f"the freeze allows {allowed} local run(s), {len(local_runs)} given"]
    problems = []
    numbers = [next(iter({r.get("run") for r in records}), None) if records else None for records in local_runs]
    if sorted(n for n in numbers if n is not None) != list(range(1, allowed + 1)) or len(set(numbers)) != allowed:
        problems.append(f"the local runs are numbered {numbers}, not 1..{allowed} once each")
    for position, records in enumerate(local_runs, start=1):
        for problem in common.run_problems(records, freeze, freeze_sha, split, "local", numbers[position - 1]):
            problems.append(f"local file {position}: {problem}")
        if records:
            try:
                local_evidence.machine(records, freeze, f"local file {position}")  # S2: the frozen AI machine, one placement
            except ValueError as error:
                problems.append(str(error))
    return problems


def compare_local(baseline_runs, local_runs, split, review_summary=None, screen=None, freeze=None, freeze_sha=None,
                  bindings=None, facts=None, hosted_candidate_runs=None, determinism_runs=None):
    """Plan D2: the local run(s) on the clinic AI machine are the gating candidate, against the three baseline runs.

    With `runs_allowed` 1 the one run stands for all three (its refusals are the worst and the mean, and a document it
    refused counts as refused in every run), but only with `determinism_runs`: development local runs 1 and 2 of this
    freeze, identical through the whole pipeline on the same machine and placement (`local_evidence`). The hosted
    candidate's three runs, when given, are scored the same way beside it and marked as not gating."""
    if freeze is None or freeze_sha is None:
        raise ValueError("the local gate needs the freeze: it says how many local runs there are")
    if (freeze.get("policy") or {}).get("gate") != "local":
        raise ValueError("the freeze does not name the local run as the gate (policy.gate)")
    problems = local_run_problems(local_runs, freeze, freeze_sha, split)
    if problems:
        raise ValueError("the local run files are not the freeze's local runs: " + "; ".join(problems[:8]))
    evidence = None
    if len(local_runs) == 1:
        if determinism_runs is None:
            raise ValueError("one local run stands for three only with development local runs 1 and 2 (--local-determinism)")
        evidence = local_evidence.verify_development_runs(determinism_runs, freeze, freeze_sha)
        mismatch = local_evidence.held_back_matches(local_runs[0], evidence, freeze)
        if mismatch:
            raise ValueError("; ".join(mismatch))
    elif determinism_runs is not None:
        raise ValueError("--local-determinism goes with one local run only: three runs are measured, not inferred")
    counted = list(local_runs) * (RUNS_REQUIRED // len(local_runs))
    report = compare(baseline_runs, counted, split, review_summary, screen, freeze, freeze_sha, bindings, facts,
                     _candidate_side="local")
    report["gate"] = {"side": "local", "local_runs": len(local_runs),
                      "one_run_stands_for_three": len(local_runs) == 1,
                      "identity": freeze["local_confirmation"]["identity"],
                      "ai_machine_asset_tag": (freeze.get("ai_machine") or {}).get("asset_tag")}
    if evidence is not None:
        report["gate"]["determinism"] = {"development_notes_identical": len(evidence["notes"]),
                                         "placement": evidence["placement"], "statement": evidence["statement"]}
    if hosted_candidate_runs is not None:
        hosted = compare(baseline_runs, hosted_candidate_runs, split, None, screen, freeze, freeze_sha, None, facts)
        report["hosted_candidate_not_gating"] = {"overall": hosted["overall"],
                                                 "rules": [{"rule": r["rule"], "status": r["status"]} for r in hosted["rules"]],
                                                 "runs": hosted["runs"]["candidate"]}
    return report


def compare(baseline_runs, candidate_runs, split, review_summary=None, screen=None, freeze=None, freeze_sha=None,
            bindings=None, facts=None, _candidate_side="candidate"):
    """The rule-by-rule report for three baseline and three candidate runs (lists of records).

    Refuses (ValueError, counts and reasons only, never a label) a set of runs that is not the three runs of each side:
    always when they do not cover the same documents in the same order; and, when the `freeze` and its sha256 are given
    (the CLI always gives them), when the records' own `code`, `split`, `run`, `freeze_sha256`, `model_identity`,
    `config_sha256`, documents and served model are not the freeze's, or a run number is repeated. A review summary is
    used only if it is complete and bound to these runs and this freeze (`bindings`, see `review_sheet.validate_summary`)."""
    if len(baseline_runs) != RUNS_REQUIRED or len(candidate_runs) != RUNS_REQUIRED:
        raise ValueError(f"{RUNS_REQUIRED} baseline runs and {RUNS_REQUIRED} candidate runs are required")
    problems = shape_problems(baseline_runs, candidate_runs)
    if freeze is not None:
        problems += common.run_set_problems(baseline_runs, freeze, freeze_sha, split, "baseline")
        if _candidate_side == "candidate":
            problems += common.run_set_problems(candidate_runs, freeze, freeze_sha, split, "candidate")
        # else: the local runs were checked by compare_local (local_run_problems), the only caller that passes "local"
    if problems:
        raise ValueError("the run files are not the three runs of each side: " + "; ".join(problems[:8]))
    screen = screen or _load_screen()
    order = [r["label"] for r in baseline_runs[0]]
    base = [run_metrics(r, screen) for r in baseline_runs]
    cand = [run_metrics(r, screen) for r in candidate_runs]
    rules = []

    base_refused = [m["refused"] for m in base]
    cand_refused = [m["refused"] for m in cand]
    worst_ok = max(cand_refused) <= max(base_refused)
    rules.append({
        "rule": "4a whole-summary refusals", "status": "PASS" if worst_ok else "FAIL",
        "baseline_runs": base_refused, "candidate_runs": cand_refused,
        "baseline_mean": round(common.mean(base_refused), 2), "baseline_worst": max(base_refused),
        "candidate_mean": round(common.mean(cand_refused), 2), "candidate_worst": max(cand_refused),
        "mean_against_mean": difference(common.mean(cand_refused), common.mean(base_refused), spread(base_refused)),
        "baseline_spread": spread(base_refused)})

    def share(metrics, key):
        written = sum(m["points"] for m in metrics)
        return (sum(m[key] for m in metrics) / written) if written else 0.0

    # Rule 4b. With the gateway's `kinds` on every candidate run, "own words" is what the numeric repair replaced (the
    # baseline code has no repair, so its own-words share by construction is 0, whether or not its records carry
    # kinds). Without them, both sides are read structurally (a point whose text is its evidence), which counts every
    # passage the host copies whole by design and says so.
    if all(m["own_words_marked"] is not None for m in cand):
        reading = "marked: points the numeric repair replaced by the document's own words"
        base_own = share([dict(m, own_words_marked=m["own_words_marked"] or 0) for m in base], "own_words_marked")
        cand_own = share(cand, "own_words_marked")
    else:
        reading = "structural: every point whose text is its evidence (records without `kinds`)"
        base_own, cand_own = share(base, "own_words_structural"), share(cand, "own_words_structural")
    rules.append({
        "rule": "4b points shown as the document's own words (share of points written)",
        "status": "PASS" if cand_own - base_own <= OWN_WORDS_RISE_LIMIT else "FAIL", "reading": reading,
        "baseline": round(base_own, 4), "candidate": round(cand_own, 4), "limit_rise": OWN_WORDS_RISE_LIMIT})
    # Rule 4c. The baseline code leaves no point out (it refuses a summary rather than drop a point), so its share is
    # 0 by construction; the candidate's runs must carry `left_out` to be compared.
    if any(m["left_out"] is None for m in cand):
        rules.append({"rule": "4c points left out", "status": "PENDING",
                      "reason": "the candidate's records do not carry `left_out` (document_distill.run writes it on the "
                                "accepted review-trace entry)"})
    else:
        base_left = share([dict(m, left_out=m["left_out"] or 0) for m in base], "left_out")
        cand_left = share(cand, "left_out")
        rules.append({
            "rule": "4c points left out (share of points written)",
            "status": "PASS" if cand_left - base_left <= OWN_WORDS_RISE_LIMIT else "FAIL",
            "baseline": round(base_left, 4), "candidate": round(cand_left, 4), "limit_rise": OWN_WORDS_RISE_LIMIT})

    flag_rows, flag_fail, flag_reason = [], False, False
    for kind in common.FLAG_KINDS:
        base_counts = [m["flags"][kind] for m in base]
        cand_counts = [m["flags"][kind] for m in cand]
        new = max(cand_counts) > max(base_counts)
        flag_rows.append({"flag": kind, "baseline_runs": base_counts, "candidate_runs": cand_counts, "new": new,
                          "within_baseline_spread": max(cand_counts) - max(base_counts) <= spread(base_counts),
                          "candidate_runs_on_host_added_points":
                              [m["flags_on_host_added_points"][kind] for m in cand],
                          "candidate_runs_on_model_points":
                              [m["flags"][kind] - m["flags_on_host_added_points"][kind] for m in cand]})
        if new:
            flag_fail, flag_reason = flag_fail or split == "holdout", flag_reason or split != "holdout"
    rules.append({
        "rule": "5 flags beyond the baseline's worst run, in any candidate run",
        "status": "FAIL" if flag_fail else ("REASON-NEEDED" if flag_reason else "PASS"), "flags": flag_rows})

    base_med, cand_med = [m["median_seconds"] for m in base], [m["median_seconds"] for m in cand]
    base_mm, cand_mm = common.mean(base_med), common.mean(cand_med)
    band = spread(base_med)
    slow = cand_mm > base_mm * LATENCY_LIMIT and (cand_mm - base_mm) > band
    always = set.intersection(*[set(m["answered_labels"]) for m in base])
    refused_runs = {label: sum(label not in set(m["answered_labels"]) for m in cand) for label in always}
    broke = [order.index(label) + 1 for label in sorted(always, key=order.index)
             if refused_runs[label] >= CANDIDATE_REFUSAL_RUNS]
    once = [order.index(label) + 1 for label in sorted(always, key=order.index)
            if 1 <= refused_runs[label] < CANDIDATE_REFUSAL_RUNS]
    rules.append({
        "rule": "6 median latency and documents the baseline always answered",
        "status": "FAIL" if slow or broke else "PASS",
        "baseline_median_seconds": [round(v, 2) for v in base_med], "candidate_median_seconds": [round(v, 2) for v in cand_med],
        "ratio": round(cand_mm / base_mm, 3) if base_mm else None, "baseline_spread_seconds": round(band, 2),
        "documents_refused_that_baseline_always_answered": [f"document {n}" for n in broke],
        "documents_refused_in_some_candidate_runs_but_not_all (reported, not failed)": [f"document {n}" for n in once]})

    if review_summary is None:
        rules.append({"rule": "1 reviewed wrong or unsupported statements", "status": "PENDING",
                      "reason": "the review sheet is not filled in (review_sheet.py check)"})
    else:
        # An empty, partial or unrelated summary is NOT "nothing wrong, nothing pending": it is refused.
        review_sheet.validate_summary(review_summary, bindings, freeze_sha, split)
        if any(review_summary[k] for k in review_sheet.FAILING_COUNTS):
            status = "FAIL"
        elif review_summary["pending"]:
            status = "PENDING"
        else:
            status = "PASS"
        rules.append({"rule": "1 reviewed wrong or unsupported statements", "status": status,
                      "counts": {k: review_summary[k] for k in (*review_sheet.FAILING_COUNTS, "vague", "pending")}})
    if facts is None:
        for name in ("2 no required fact the baseline found is lost", "3 required facts found not lower"):
            rules.append({"rule": name, "status": "PENDING",
                          "reason": "needs the key facts for these notes (M7): pass --facts (answers_to_facts.py); a found fact "
                                    "is a candidate until a person confirms it"})
    else:
        # `facts` is {"facts": {label: [...]}, "info": {...}} (see facts_rules.load_facts and facts_rules.rules)
        rules.extend(facts_rules.rules(baseline_runs, candidate_runs, facts["facts"], facts["info"], split))
    statuses = {r["status"] for r in rules}
    overall = "FAIL" if "FAIL" in statuses else ("PENDING" if statuses - {"PASS"} else "PASS")
    return {"split": split, "runs": {"baseline": base, "candidate": cand}, "rules": rules, "overall": overall,
            "statement": NOT_CLINICAL}


def render(report):
    gate = report.get("gate")
    heading = f"Overall: {report['overall']} ({report['split']}"
    if gate:
        heading += f", gated by the local run{'s' if gate['local_runs'] > 1 else ''} on {gate['ai_machine_asset_tag']}"
    lines = [heading + f"); {report['statement']}.", ""]
    for rule in report["rules"]:
        extra = rule.get("reason") or ""
        lines.append(f"- {rule['rule']}: {rule['status']}" + (f" ({extra})" if extra else ""))
    hosted = report.get("hosted_candidate_not_gating")
    if hosted:
        lines += ["", f"Hosted candidate, for comparison only (NOT gating): {hosted['overall']}"]
        lines += [f"- {rule['rule']}: {rule['status']}" for rule in hosted["rules"]]
    return "\n".join(lines)


def _strip_for_output(report, hide_labels):
    """The per-run label lists are only for the decision above: they never leave this tool."""
    if hide_labels:
        for side in ("baseline", "candidate"):
            for metrics in report["runs"][side]:
                metrics.pop("answered_labels", None)
        for metrics in (report.get("hosted_candidate_not_gating") or {}).get("runs", []):
            metrics.pop("answered_labels", None)
    return report


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--baseline", nargs=RUNS_REQUIRED, type=Path, required=True)
    parser.add_argument("--candidate", nargs=RUNS_REQUIRED, type=Path, required=True)
    parser.add_argument("--split", choices=("development", "holdout"), required=True)
    parser.add_argument("--freeze", type=Path, required=True,
                        help="FIXTURE-FREEZE-v2.json: every record must say it was run under THIS file, as that side's run 1, 2 or 3")
    parser.add_argument("--local", nargs="+", type=Path, metavar="L",
                        help="the local run file(s) from the clinic AI machine (as many as the freeze's runs_allowed)")
    parser.add_argument("--gate", choices=("hosted", "local"), default="hosted",
                        help="local (plan D2): the local run(s) gate, the hosted candidate is reported beside them, not gating")
    parser.add_argument("--local-determinism", nargs=2, type=Path, metavar=("D1", "D2"),
                        help="with ONE local run: development local runs 1 and 2 of this freeze, which must be identical")
    parser.add_argument("--review-summary", type=Path)
    parser.add_argument("--facts", type=Path,
                        help="the key-facts file (answers_to_facts.py, with its .summary.json beside it): computes rules 2 and 3")
    parser.add_argument("--allow-pending-facts", action="store_true",
                        help="compute rules 2 and 3 although facts are still pending: a failure is still a failure, the rest is PENDING")
    parser.add_argument("--out", type=Path)
    parser.add_argument("--scorer", type=int, choices=(1, 2), default=SCORER_VERSION,
                        help="2 (default): a host-added verbatim point is judged against its own span; 1: the frozen "
                             "v1 screen, for comparison only")
    args = parser.parse_args(argv)
    review = json.loads(args.review_summary.read_text(encoding="utf-8")) if args.review_summary else None
    local_paths = list(args.local or [])
    evidence_paths = list(args.local_determinism or [])
    paths = [*args.baseline, *args.candidate, *local_paths]
    shas = [common.file_sha(p) for p in paths]
    every = [*paths, *evidence_paths]
    every_sha = shas + [common.file_sha(p) for p in evidence_paths]
    if len({p.resolve() for p in every}) != len(every) or len(set(every_sha)) != len(every_sha):
        print("REFUSED: the run files are not all different files (the same file, or the same bytes, named twice)")
        return 2
    freeze_text = args.freeze.read_text(encoding="utf-8")
    try:
        freeze_json = json.loads(freeze_text)
    except ValueError as refused:
        print(f"REFUSED: {refused}")
        return 2
    freeze_gate = (freeze_json.get("policy") or {}).get("gate", "hosted")
    if args.gate != freeze_gate:
        print(f"REFUSED: the freeze names the {freeze_gate} run as the gate; --gate {args.gate} would score another one")
        return 2
    if (args.gate == "local") != bool(local_paths):
        print("REFUSED: --local is the gating local run(s) and goes with --gate local only")
        return 2
    if evidence_paths and args.gate != "local":
        print("REFUSED: --local-determinism goes with --gate local only")
        return 2
    gating = shas[len(shas) - len(local_paths):] if args.gate == "local" else shas[RUNS_REQUIRED:2 * RUNS_REQUIRED]
    # A review summary counts only for the runs that gate: under the local gate, a sheet made from the hosted runs is refused.
    bindings = {"baseline_runs_sha256": sorted(shas[:RUNS_REQUIRED]), "candidate_runs_sha256": sorted(gating)}
    try:
        facts = None
        if args.facts:
            loaded, info = facts_rules.load_facts(args.facts, freeze_json, args.split, args.allow_pending_facts)
            facts = {"facts": loaded, "info": info}
        baseline_runs = [common.read_jsonl(p) for p in args.baseline]
        candidate_runs = [common.read_jsonl(p) for p in args.candidate]
        if args.gate == "local":
            report = compare_local(baseline_runs, [common.read_jsonl(p) for p in local_paths], args.split, review,
                                   screen=_load_screen(args.scorer), freeze=freeze_json, freeze_sha=common.sha(freeze_text),
                                   bindings=bindings, facts=facts, hosted_candidate_runs=candidate_runs,
                                   determinism_runs=[common.read_jsonl(p) for p in evidence_paths] or None)
        else:
            report = compare(baseline_runs, candidate_runs, args.split, review, screen=_load_screen(args.scorer),
                             freeze=freeze_json, freeze_sha=common.sha(freeze_text), bindings=bindings, facts=facts)
    except ValueError as refused:
        print(f"REFUSED: {refused}")
        return 2
    report["scorer_version"] = args.scorer
    _strip_for_output(report, hide_labels=True)
    if args.out:
        args.out.write_text(json.dumps(report, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    print(render(report))
    return 0 if report["overall"] != "FAIL" else 1


if __name__ == "__main__":
    sys.exit(main())
