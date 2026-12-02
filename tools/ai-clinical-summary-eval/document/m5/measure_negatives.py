#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""M5, no model: how many pertinent negatives do the RECORDED development answers drop, and does adding them back stay valid?

Reads run_baseline/run_candidate records (development only: the holdout is never read), rebuilds each answer in the
gateway's id form, applies pertinent_negatives.add, resolves and validates the result with the prototype's own
validator, and writes the changed answers as records for the Java replay and the scorer. Prints counts and the
document ids, never holdout text.
Usage: measure_negatives.py RECORDS.jsonl OUT.jsonl [history|all]
"""
import copy
import json
import re
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parents[2] / "ai-clinical-summary-draft"))

import document_distill as distill  # noqa: E402
import document_summary as document  # noqa: E402
import openrouter_agent as agent  # noqa: E402
import pertinent_negatives as negatives  # noqa: E402


def main():
    records_path, out_path = Path(sys.argv[1]), Path(sys.argv[2])
    scope = sys.argv[3] if len(sys.argv) > 3 else "history"
    notes, _ = agent.committed_notes()
    totals = dict(docs=0, accepted=0, docs_with_loss=0, sentences_before=0, points_before=0, points_added=0,
                  words_before=0, words_added=0, invalid=0)
    per_doc = []
    out = open(out_path, "w", encoding="utf-8")
    for line in records_path.read_text(encoding="utf-8").splitlines():
        record = json.loads(line)
        totals["docs"] += 1
        if record.get("split") == "holdout":
            sys.exit("development records only")
        if not record["accepted"]:
            out.write(line + "\n")
            continue
        totals["accepted"] += 1
        body = [b for f, _, b in notes if f == record["fixture"]][record["note_index"]]
        context = distill.source_context(body)
        protected = distill.protected_ids(context)
        by_text = {text: ref for ref, text in context["passages"].items()}
        draft = {"points": []}
        for point in record["output"]["points"]:
            ids = [by_text[e] for e in point["evidence"]]
            draft["points"].append({"text": point["text"], "evidence_ids": ids})
        repaired, counts = negatives.add(draft, context, protected, scope)
        added = counts.get("pertinent-negative-added", 0)
        totals["points_before"] += len(draft["points"])
        totals["words_before"] += sum(len(p["text"].split()) for p in draft["points"])
        if added:
            totals["docs_with_loss"] += 1
            totals["sentences_before"] += counts["pertinent-negative-sentences"]
            totals["points_added"] += added
            totals["words_added"] += sum(len(p["text"].split()) for p in repaired["points"]) - sum(
                len(p["text"].split()) for p in draft["points"])
            per_doc.append((record["label"], counts["pertinent-negative-sentences"], added))
        result = document.resolve_references({"overview": repaired["points"][0]["text"], "points": repaired["points"]},
                                             context["passages"])
        try:
            document.validate_output(result, body)
        except Exception as error:  # noqa: BLE001 - counted, never printed with text
            totals["invalid"] += 1
            per_doc.append((record["label"], "INVALID", str(error)[:60]))
        changed = copy.deepcopy(record)
        changed["output"] = result
        changed["run"] = record.get("run", "baseline") + "+negatives"
        out.write(json.dumps(changed, ensure_ascii=False) + "\n")
    out.close()
    print(json.dumps(totals))
    for row in per_doc:
        print(row)


if __name__ == "__main__":
    main()
