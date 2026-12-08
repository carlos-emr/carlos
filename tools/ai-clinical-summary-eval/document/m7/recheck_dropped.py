#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""M7, offline (no model): re-read the facts whose evidence did not match the note and keep those that now do.

Uses the same matching as draft_facts.py (``exact_piece``); a fact is only ever kept with a piece that is in the note.
Usage: recheck_dropped.py FACTS.jsonl
"""
import json
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
sys.path.insert(0, str(HERE.parents[2] / "ai-clinical-summary-draft"))

import draft_facts  # noqa: E402
import openrouter_agent as agent  # noqa: E402


def main():
    path = Path(sys.argv[1])
    notes, _ = agent.committed_notes()
    freeze = json.loads((HERE.parent / "FIXTURE-FREEZE.json").read_text(encoding="utf-8"))
    entries = {e["label"]: e for key in ("development_documents", "holdout_documents") for e in freeze["sha256"][key]}
    out, recovered, still = [], 0, 0
    for line in path.read_text(encoding="utf-8").splitlines():
        record = json.loads(line)
        entry = entries[record["label"]]
        body = [b for f, _, b in notes if f == entry["fixture"]][entry["note_index"]]
        keep = []
        for fact in record.get("dropped", []):
            piece = draft_facts.exact_piece(body, fact["source_evidence"])
            if piece:
                keep.append(dict(fact, source_evidence=piece))
            else:
                still += 1
        recovered += len(keep)
        record["facts"] = sorted(record["facts"] + keep, key=lambda f: f["n"])
        record["dropped"] = [f for f in record.get("dropped", []) if not draft_facts.exact_piece(body, f["source_evidence"])]
        record["dropped_not_verbatim"] = len(record["dropped"])
        out.append(record)
    path.write_text("".join(json.dumps(r, ensure_ascii=False) + "\n" for r in out), encoding="utf-8")
    print(json.dumps({"recovered": recovered, "still_dropped": still}))


if __name__ == "__main__":
    main()
