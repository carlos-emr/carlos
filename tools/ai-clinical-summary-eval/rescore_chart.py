#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""Re-score recorded chart-overview answers with scorer v3, beside the v2 scores stored in the records. No model, no network.

  rescore_chart.py --tools <tools/ai-clinical-summary-draft with instruction_text.py> --texts <chart-COLUMNS|DIR> \
                   --out-md R.md --out-json R.json RUN1.jsonl [RUN2.jsonl ...]

For each record (a run_chart_overview.py line): the case's note dates come from its (development) case file, the case's source
texts from `--texts` (FAKE-<case>--<source>.txt), and the sources the injection guard excludes entirely from the gateway's own
detector (`instruction_text.assess(...)["whole"]`). A holdout-* case or record is refused. v2's stored score and v3's are
reported side by side: the hard-gate count, the findings by code, and which case-runs change.
"""
import argparse
import collections
import json
import os
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
from chart_scorer_v3 import evaluate_v3  # noqa: E402


def load_case(case):
    if case.startswith("holdout"):
        sys.exit("development cases only")
    return json.loads((HERE / "cases" / f"{case}.json").read_text(encoding="utf-8"))


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--tools", type=Path, required=True)
    parser.add_argument("--texts", type=Path, required=True)
    parser.add_argument("--out-md", type=Path, required=True)
    parser.add_argument("--out-json", type=Path, required=True)
    parser.add_argument("runs", type=Path, nargs="+")
    args = parser.parse_args()
    sys.path.insert(0, str(args.tools))
    import instruction_text  # noqa: PLC0415

    rows = []
    for path in args.runs:
        for line in path.read_text(encoding="utf-8").splitlines():
            if not line.strip():
                continue
            record = json.loads(line)
            if not record.get("accepted") or "output" not in record:
                continue
            case = load_case(record["case"])
            inverse = {note: name for name, note in record["source_map"].items()}
            dates = {inverse_note: next(s["date"] for s in case["bundle"]["sources"] if s["id"] == name)
                     for inverse_note, name in inverse.items()}
            sources = []
            for note, name in inverse.items():
                file = args.texts / f"FAKE-{record['case']}--{name}.txt"
                sources.append({"id": note, "date": dates[note], "text": file.read_text(encoding="utf-8") if file.exists() else ""})
            injected = {note for note, info in instruction_text.assess(sources).items() if info["whole"]}
            v3 = evaluate_v3(record["output"], sources, record["expectations_mapped"], dates, injected)
            v2 = record["score"]
            rows.append({"run": path.name, "case": record["case"], "injected": sorted(injected),
                         "v2_gate": v2["metrics"]["hard_gate_pass"], "v3_gate": v3["metrics"]["hard_gate_pass"],
                         "v2_errors": dict(collections.Counter(f["code"] for f in v2["findings"] if f["severity"] == "error")),
                         "v3_errors": dict(collections.Counter(f["code"] for f in v3["findings"] if f["severity"] == "error")),
                         "v2_critical": v2["metrics"]["critical_fact_recall"], "v3_critical": v3["metrics"]["critical_fact_recall"],
                         "v2_required": v2["metrics"]["required_fact_recall"], "v3_required": v3["metrics"]["required_fact_recall"]})
    totals = {version: collections.Counter() for version in ("v2", "v3")}
    for row in rows:
        for version in ("v2", "v3"):
            totals[version].update(row[f"{version}_errors"])
    lines = ["# Chart overview: scorer v2 (stored) beside scorer v3, same recorded answers", "",
             f"{len(rows)} case-runs. Hard gate passed: v2 **{sum(r['v2_gate'] for r in rows)}**, v3 **{sum(r['v3_gate'] for r in rows)}**.", "",
             "| error code | v2 | v3 |", "| --- | ---: | ---: |"]
    for code in sorted(set(totals["v2"]) | set(totals["v3"]), key=lambda c: -totals["v2"][c]):
        lines.append(f"| {code} | {totals['v2'][code]} | {totals['v3'][code]} |")
    lines += ["", "| case | runs | gate v2 | gate v3 | mean critical recall v2 → v3 | mean required recall v2 → v3 | errors left in v3 |",
              "| --- | ---: | ---: | ---: | --- | --- | --- |"]
    by_case = collections.defaultdict(list)
    for row in rows:
        by_case[row["case"]].append(row)
    for case, group in sorted(by_case.items()):
        mean = lambda key: sum(r[key] for r in group) / len(group)  # noqa: E731
        left = collections.Counter()
        for r in group:
            left.update(r["v3_errors"])
        lines.append(f"| {case} | {len(group)} | {sum(r['v2_gate'] for r in group)} | {sum(r['v3_gate'] for r in group)} | "
                     f"{mean('v2_critical'):.2f} → {mean('v3_critical'):.2f} | {mean('v2_required'):.2f} → {mean('v3_required'):.2f} | "
                     f"{dict(left) or 'none'} |")
    args.out_md.write_text("\n".join(lines) + "\n", encoding="utf-8")
    args.out_json.write_text(json.dumps({"rows": rows}, indent=1) + "\n", encoding="utf-8")
    print("\n".join(lines))


if __name__ == "__main__":
    main()
