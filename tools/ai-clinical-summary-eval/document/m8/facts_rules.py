#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""Rules 2 and 3 of the decision rule: the REQUIRED FACTS. Offline, no model, counts only.

  Rule 2  no required fact the baseline found is lost, in any candidate run.
  Rule 3  required facts found not lower than the baseline's on the held-back notes.

The facts are the key-facts file (`answers_to_facts.py`: `{label: [{id, critical, statement, pattern_groups, ...}]}`, written
from the clinician's Keep / Fix / Drop answers and added facts). A fact is FOUND in a run when its `pattern_groups` match the text
of the run's output points with the M5 measures' own matcher (`evaluation._matches`: every group needs one of its patterns, a
case-insensitive search; the patterns are escaped, so a number such as 12.5 is literal, and a number matches only as a whole
number, so 5 is not found in 105 or 2026-01-05). A refused document finds nothing. A found
fact is a CANDIDATE until a person has confirmed it on the clinician's sheet (`confirmed_facts`): this tool counts candidates, the
sheet is the check on them, and rule 1 stays the sheet's.

READING of rule 2 (written here so it is not decided after the run). A candidate run LOSES a fact the baseline found in ALL THREE
of its runs of that document when it does not find it. A fact the baseline found in only one or two of its runs is also LOST when
the candidate finds it in NONE of its three runs (a candidate that never finds what the baseline sometimes finds is not run-to-run
noise: agent 2's review of #6450, decided 2 Dec 2026). A fact the baseline found in only some runs that a candidate run misses,
while another candidate run finds it, is REPORTED, not failed: that is inside the baseline's own spread, which the decision rule
says is no difference. The literal reading (missed in any candidate run by a fact found in ANY baseline run) is reported beside
it as information, never as the gate. All of this is written in the freeze's decision-rule text.
Rule 3 compares the mean number of facts found per run (and, separately, of the critical ones): the candidate passes when its mean
is not below the baseline's, or is below it by no more than the baseline's own spread (largest minus smallest run).

It REFUSES (ValueError) when facts are still pending, when a fact has no patterns (it could never be found), when a document of the
split has no entry in the file, or when the file is not the one its summary describes, unless `allow_pending` is true: then
the rules still compute, a failure is still a failure, and anything else is PENDING, never PASS. A report names a document by its
POSITION ("document 4") and a fact by its id ("f12"): never a label, a statement or an answer.
"""
import importlib.util
import json
import re
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import common  # noqa: E402

RULE_2 = "2 no required fact the baseline found is lost"
RULE_3 = "3 required facts found not lower"


def _m5_matches():
    """The M5 measures' matcher, loaded by path (it lives one folder above the document tools)."""
    path = common.DOCUMENT.parent / "evaluation.py"
    spec = importlib.util.spec_from_file_location("m5_evaluation", path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module._matches


def load_facts(path, freeze, split, allow_pending=False):
    """``(facts, info)``: the facts file (checked against its summary and the freeze's documents) and what is still open."""
    path = Path(path)
    body = path.read_text(encoding="utf-8")
    facts = json.loads(body)
    sidecar = path.with_suffix(".summary.json")
    if not sidecar.is_file():
        raise ValueError("the facts file has no summary beside it (answers_to_facts.py writes both)")
    summary = json.loads(sidecar.read_text(encoding="utf-8"))
    if summary.get("facts_sha256") != common.sha(body):
        raise ValueError("the facts file is not the one its summary describes")
    labels = [entry["label"] for entry in freeze["documents"][split]]
    if not isinstance(facts, dict) or set(facts) - set(labels):
        raise ValueError("the facts file names a document that is not in the freeze's split")
    missing = [label for label in labels if label not in facts]
    pending = int((summary.get("totals") or {}).get("pending", 0))
    no_patterns = 0
    for label, entries in facts.items():
        ids = [e.get("id") for e in entries]
        if len(ids) != len(set(ids)) or not all(isinstance(i, str) and i for i in ids):
            raise ValueError("a document's facts have missing or duplicate ids")
        for entry in entries:
            groups = entry.get("pattern_groups")
            if not isinstance(groups, list) or not all(isinstance(g, list) and g and all(isinstance(p, str) and p for p in g) for g in groups):
                raise ValueError("a fact's pattern_groups are not a list of non-empty lists of strings")
            no_patterns += not groups
    info = {"pending_facts": pending, "facts_without_patterns": no_patterns, "documents_without_facts": len(missing),
            "facts": sum(len(e) for e in facts.values())}
    open_items = pending or no_patterns or missing
    if open_items and not allow_pending:
        raise ValueError(f"the key facts are not complete ({pending} pending, {no_patterns} without patterns, {len(missing)} "
                         f"documents without facts): finish the facts page or pass allow_pending")
    return facts, info


#: A number pattern, as `answers_to_facts.NUMBER` writes one (digits, an optional decimal part).
_NUMBER = re.compile(r"\d+(?:\.\d+)?")


def _pattern(p):
    """A number is matched as a whole number: "5" is not found in "105", "1.5", "5.25" or the date "2026-01-05", and is found
    in "5 mg", "5mg" and "5." at a sentence end (agent 3's review of #6450, F1). Words stay a plain, escaped substring."""
    escaped = re.escape(p)
    if not _NUMBER.fullmatch(p):
        return escaped
    return r"(?<!\d)(?<!\d\.)" + escaped + r"(?!\d)(?!\.\d)"


def fact_found(matches, text, fact):
    groups = [[_pattern(p) for p in group] for group in fact["pattern_groups"]]
    return bool(groups) and bool(matches(text, groups))


def found_in_run(records, facts, matches):
    """{label: set of fact ids found}: a refused document finds nothing."""
    found = {}
    for record in records:
        ids = set()
        if record.get("accepted"):
            text = "\n".join(str(p.get("text", "")) for p in (record.get("output") or {}).get("points") or [])
            ids = {fact["id"] for fact in facts.get(record["label"], []) if fact_found(matches, text, fact)}
        found[record["label"]] = ids
    return found


def _spread(values):
    return max(values) - min(values) if values else 0


def rules(baseline_runs, candidate_runs, facts, info, split="holdout"):
    """The two rule entries (the shape `tolerance.compare` puts in its report). Runs are the three lists of records per side."""
    matches = _m5_matches()
    order = [record["label"] for record in baseline_runs[0]]
    base = [found_in_run(run, facts, matches) for run in baseline_runs]
    cand = [found_in_run(run, facts, matches) for run in candidate_runs]
    lost, any_run_loss, spread_only = [], [], 0
    for position, label in enumerate(order, start=1):
        for fact in facts.get(label, []):
            by_base = [fact["id"] in base[r].get(label, ()) for r in range(len(base))]
            missed = [number for number, run in enumerate(cand, start=1) if fact["id"] not in run.get(label, ())]
            critical = bool(fact.get("critical"))
            if not any(by_base) or not missed:
                continue
            if all(by_base):
                lost.extend({"document": f"document {position}", "fact": fact["id"], "candidate_run": n, "critical": critical}
                            for n in missed)
            elif len(missed) == len(cand):
                # found by the baseline in some of its runs, and in NONE of the candidate's: not run-to-run noise
                lost.append({"document": f"document {position}", "fact": fact["id"], "candidate_run": "all three",
                             "critical": critical, "why": "the baseline found it in some runs; the candidate in none"})
            else:
                spread_only += len(missed)
            any_run_loss.extend({"document": f"document {position}", "fact": fact["id"], "candidate_run": n,
                                 "critical": critical} for n in missed)
    open_items = bool(info["pending_facts"] or info["facts_without_patterns"] or info["documents_without_facts"])
    if lost:
        status2 = "FAIL" if split == "holdout" else "REASON-NEEDED"
    else:
        status2 = "PENDING" if open_items else "PASS"
    rule2 = {"rule": RULE_2, "status": status2, "reading": "lost: found by the baseline in all three of its runs and missed in a candidate run, or found by the "
                        "baseline in any run and found by the candidate in none",
             "lost": lost,
             "missed_in_candidate_runs_but_found_by_baseline_in_only_some_runs (reported, not failed)": spread_only,
             "information_only_any_baseline_run_reading": {"gate": False, "lost": any_run_loss}}
    if open_items:
        rule2["reason"] = (f"key facts incomplete: {info['pending_facts']} pending, {info['facts_without_patterns']} without "
                           f"patterns, {info['documents_without_facts']} documents without facts")

    def counts(runs, critical):
        return [sum(1 for label, ids in run.items() for fact in facts.get(label, [])
                    if fact["id"] in ids and (not critical or fact.get("critical"))) for run in runs]
    rows, failed = {}, False
    for name, critical in (("all", False), ("critical", True)):
        b, c = counts(base, critical), counts(cand, critical)
        mean_b, mean_c = sum(b) / len(b), sum(c) / len(c)
        ok = mean_c >= mean_b or (mean_b - mean_c) <= _spread(b)
        failed = failed or not ok
        rows[name] = {"baseline_runs": b, "candidate_runs": c, "baseline_mean": round(mean_b, 3), "candidate_mean": round(mean_c, 3),
                      "baseline_spread": _spread(b), "not_lower_or_inside_baseline_spread": ok}
    if failed:
        status3 = "FAIL" if split == "holdout" else "REASON-NEEDED"
    else:
        status3 = "PENDING" if open_items else "PASS"
    rule3 = {"rule": RULE_3, "status": status3, "found": rows,
             "total_facts": info["facts"], "found_means": "candidates by pattern; confirmed on the sheet"}
    if open_items:
        rule3["reason"] = rule2["reason"]
    return [rule2, rule3]
