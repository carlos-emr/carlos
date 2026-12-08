#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""M6: the FAKE PDF corpus. The 42 frozen development documents (committed NHS synthetic notes), each
rendered as the PDF a clinic would send, in a layout chosen by a fixed rule. Nothing but layout changes:
the words are the note's own. No model, no network.

    python3 make_corpus.py --out DIR

writes DIR/FAKE-<label>.pdf and DIR/corpus-plan.json (label, layout, source sha256, pdf sha256, bytes).
Run it twice: the output is byte-identical (no clock, no random source except a fixed seed).

Layouts (the rule is the document's position in the freeze, so it never depends on its content):
  letter           one column wrapped like a printer, a letterhead and a fax footer on every page
  columns          two columns written row by row across, words hyphenated at line ends (what a text
                   extractor reads as interleaved lines)
  columns-control  the same two columns, but written column by column (what a word processor writes)
  scan             an image only: no text layer at all (needs Pillow; skipped when it is missing). The
                   route must refuse it cleanly rather than summarise nothing.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import pdf_layouts as layouts  # noqa: E402

ROTATION = ("letter", "columns", "columns-control", "letter")
SCAN_EVERY = 21  # documents 20 and 41 of the 42 are scans


def layout_for(index: int) -> str:
    if index % SCAN_EVERY == SCAN_EVERY - 1:
        return "scan"
    return ROTATION[index % len(ROTATION)]


def document(body: str) -> dict:
    return {"pages": [{"text": body}], "synthetic": True}


def committed_bodies(freeze: dict) -> list[tuple[dict, str]]:
    """The frozen development documents with their committed text, checked against the freeze's hashes."""
    sys.path.insert(0, str(HERE.parents[2] / "ai-clinical-summary-draft"))
    import openrouter_agent as agent  # noqa: E402

    notes, _labels = agent.committed_notes()
    out = []
    for entry in freeze["sha256"]["development_documents"]:
        body = [b for fixture, _date, b in notes if fixture == entry["fixture"]][entry["note_index"]]
        digest = hashlib.sha256(body.encode("utf-8")).hexdigest()
        if digest != entry["document_sha256"]:
            sys.exit(f"{entry['fixture']}#{entry['note_index']}: the note no longer matches the freeze")
        out.append((entry, body))
    return out


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--out", required=True, type=Path)
    args = parser.parse_args()
    freeze = json.loads((HERE.parent / "FIXTURE-FREEZE.json").read_text(encoding="utf-8"))
    args.out.mkdir(parents=True, exist_ok=True)
    plan = []
    for index, (entry, body) in enumerate(committed_bodies(freeze)):
        name = f"{entry['fixture']}-{entry['label']}" if not entry["label"].startswith("NHSSYN") else entry["label"]
        # Two documents of one patient can share a label; the note index keeps the file name unique.
        name = f"{entry['fixture']}-n{entry['note_index']}" if name in {p["name"] for p in plan} else name
        layout = layout_for(index)
        path = args.out / f"FAKE-{name}.pdf"
        doc = document(body)
        if layout == "scan":
            if not layouts.lay_scan(doc, path):
                print(f"SKIPPED {name}: Pillow is not installed, so no scan was made")
                continue
        elif layout == "letter":
            layouts.lay_letter(doc, path)
        elif layout == "columns":
            layouts.lay_two_columns(doc, path)
        else:
            layouts.lay_two_columns(doc, path, control=True)
        plan.append({
            "name": name,
            "label": entry["label"],
            "fixture": entry["fixture"],
            "note_index": entry["note_index"],
            "layout": layout,
            "source_sha256": entry["document_sha256"],
            "pdf_sha256": hashlib.sha256(path.read_bytes()).hexdigest(),
            "pdf_bytes": path.stat().st_size,
        })
    (args.out / "corpus-plan.json").write_text(json.dumps(plan, indent=1) + "\n", encoding="utf-8")
    counts: dict[str, int] = {}
    for item in plan:
        counts[item["layout"]] = counts.get(item["layout"], 0) + 1
    print(json.dumps({"documents": len(plan), "layouts": counts}))


if __name__ == "__main__":
    main()
