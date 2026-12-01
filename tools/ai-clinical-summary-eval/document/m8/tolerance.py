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
  Rule 5  flags (NUMBER_NOT_IN_QUOTE, NEGATION_MISMATCH, ACTOR_SHIFT, ADVICE_OR_JUDGEMENT, from the frozen scorer's
          screen): per kind, a count in ANY candidate run above the baseline's WORST run is a new flag. On the
          held-back notes that fails; on development notes it needs a written reason (REASON-NEEDED).
  Rule 6  median latency: the candidate's mean of run medians at most 30 % above the baseline's, and a difference
          inside the baseline's spread is no difference; no document that the baseline answered in ALL its runs may
          be refused in ANY candidate run.
  Rules 1, 2, 3 (reviewed wrong or unsupported statements, required facts) need the clinician's sheet and the confirmed
  facts: PENDING here unless `--review-summary` (from review_sheet.py check) supplies rule 1.

Nothing here is a clinical judgement. The report always ends with "clinical validity: not established".
Usage: tolerance.py --baseline B1 B2 B3 --candidate C1 C2 C3 --split development|holdout [--out report.json]
       [--review-summary SUMMARY.json]
"""
import argparse
import importlib.util
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import common  # noqa: E402

RUNS_REQUIRED = 3
OWN_WORDS_RISE_LIMIT = 0.02  # 2 points of the points written
LATENCY_LIMIT = 1.30
NOT_CLINICAL = "clinical validity: not established"


def _load_screen():
    spec = importlib.util.spec_from_file_location("scorer_compare", common.SCORER / "compare.py")
    module = importlib.util.module_from_spec(spec)
    sys.modules.setdefault("scorer_compare", module)
    spec.loader.exec_module(module)
    return module.screen


def own_words(point):
    """A point that is the document's own words: its text is its evidence, copied (whitespace aside)."""
    text = " ".join(str(point.get("text", "")).split())
    quote = " ".join(" ".join(point.get("evidence") or []).split())
    return bool(text) and text == quote


def run_metrics(records, screen):
    answered = [r for r in records if r.get("accepted")]
    points = [p for r in answered for p in ((r.get("output") or {}).get("points") or [])]
    flags = {kind: 0 for kind in common.FLAG_KINDS}
    for point in points:
        found = screen({"text": point.get("text", ""), "quote": " ".join(point.get("evidence") or []),
                        "located": True}, "en", [])
        for flag in found:
            kind = flag.split(":", 1)[0]
            if kind in flags:
                flags[kind] += 1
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
        "flags": flags,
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


def compare(baseline_runs, candidate_runs, split, review_summary=None, screen=None):
    """The rule-by-rule report for three baseline and three candidate runs (lists of records)."""
    if len(baseline_runs) != RUNS_REQUIRED or len(candidate_runs) != RUNS_REQUIRED:
        raise ValueError(f"{RUNS_REQUIRED} baseline runs and {RUNS_REQUIRED} candidate runs are required")
    screen = screen or _load_screen()
    order = [r["label"] for r in baseline_runs[0]]
    base = [run_metrics(r, screen) for r in baseline_runs]
    cand = [run_metrics(r, screen) for r in candidate_runs]
    for runs in (baseline_runs, candidate_runs):
        sizes = {len(r) for r in runs}
        if len(sizes) != 1 or set(r["label"] for r in runs[0]) != set(order):
            raise ValueError("every run must cover the same documents")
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
        flag_rows.append({"flag": kind, "baseline_runs": base_counts, "candidate_runs": cand_counts, "new": new})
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
    broke = [order.index(label) + 1 for label in sorted(always, key=order.index)
             if any(label not in set(m["answered_labels"]) for m in cand)]
    rules.append({
        "rule": "6 median latency and documents the baseline always answered",
        "status": "FAIL" if slow or broke else "PASS",
        "baseline_median_seconds": [round(v, 2) for v in base_med], "candidate_median_seconds": [round(v, 2) for v in cand_med],
        "ratio": round(cand_mm / base_mm, 3) if base_mm else None, "baseline_spread_seconds": round(band, 2),
        "documents_refused_that_baseline_always_answered": [f"document {n}" for n in broke]})

    if review_summary is None:
        rules.append({"rule": "1 reviewed wrong or unsupported statements", "status": "PENDING",
                      "reason": "the review sheet is not filled in (review_sheet.py check)"})
    else:
        if review_summary.get("wrong", 0) or review_summary.get("unsupported", 0):
            status = "FAIL"
        elif review_summary.get("pending", 0):
            status = "PENDING"
        else:
            status = "PASS"
        rules.append({"rule": "1 reviewed wrong or unsupported statements", "status": status,
                      "counts": {k: review_summary.get(k, 0) for k in ("wrong", "unsupported", "vague", "pending")}})
    for name in ("2 no required fact the baseline found is lost", "3 required facts found not lower"):
        rules.append({"rule": name, "status": "PENDING",
                      "reason": "needs the confirmed key facts for these notes (M7); a found fact is a candidate until a "
                                "person confirms it"})
    statuses = {r["status"] for r in rules}
    overall = "FAIL" if "FAIL" in statuses else ("PENDING" if statuses - {"PASS"} else "PASS")
    return {"split": split, "runs": {"baseline": base, "candidate": cand}, "rules": rules, "overall": overall,
            "statement": NOT_CLINICAL}


def render(report):
    lines = [f"Overall: {report['overall']} ({report['split']}); {report['statement']}.", ""]
    for rule in report["rules"]:
        extra = rule.get("reason") or ""
        lines.append(f"- {rule['rule']}: {rule['status']}" + (f" ({extra})" if extra else ""))
    return "\n".join(lines)


def _strip_for_output(report, hide_labels):
    """The per-run label lists are only for the decision above: they never leave this tool."""
    if hide_labels:
        for side in ("baseline", "candidate"):
            for metrics in report["runs"][side]:
                metrics.pop("answered_labels", None)
    return report


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--baseline", nargs=RUNS_REQUIRED, type=Path, required=True)
    parser.add_argument("--candidate", nargs=RUNS_REQUIRED, type=Path, required=True)
    parser.add_argument("--split", choices=("development", "holdout"), required=True)
    parser.add_argument("--review-summary", type=Path)
    parser.add_argument("--out", type=Path)
    args = parser.parse_args(argv)
    review = json.loads(args.review_summary.read_text(encoding="utf-8")) if args.review_summary else None
    report = compare([common.read_jsonl(p) for p in args.baseline], [common.read_jsonl(p) for p in args.candidate],
                     args.split, review)
    _strip_for_output(report, hide_labels=True)
    if args.out:
        args.out.write_text(json.dumps(report, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    print(render(report))
    return 0 if report["overall"] != "FAIL" else 1


if __name__ == "__main__":
    sys.exit(main())
