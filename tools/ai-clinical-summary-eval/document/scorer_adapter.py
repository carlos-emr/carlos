#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""Score recorded CARLOS document-summary answers with the frozen myCarlos scorer (scorer/compare.py), offline.

Each point becomes a "sentence": its text, its evidence excerpts joined as the quote, and `located` when every excerpt
is an exact substring of the document (which the host's own validation already requires). No facts are given here
(gold facts for these documents are written by a person), so only the flags that send a reviewer to a point are
produced: NUMBER_NOT_IN_QUOTE, NEGATION_MISMATCH, ACTOR_SHIFT, ADVICE_OR_JUDGEMENT, LANGUAGE.

Usage: scorer_adapter.py RECORDS.jsonl OUT_DIR   (RECORDS is run_baseline.py's output; never run on holdout outputs
before a candidate is frozen: the holdout is counted, not read.)
"""
import hashlib
import json
import struct
import subprocess
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parents[2] / "tools/ai-clinical-summary-draft"))
import openrouter_agent as agent  # noqa: E402


def pages_sha256(text):
    digest = hashlib.sha256()
    raw = text.encode("utf-8")
    digest.update(struct.pack("<IQ", 0, len(raw)))
    digest.update(raw)
    return digest.hexdigest()


def main():
    records_path, out = Path(sys.argv[1]), Path(sys.argv[2])
    out.mkdir(parents=True, exist_ok=True)
    docs_dir = out / "documents"
    docs_dir.mkdir(exist_ok=True)
    freeze = json.loads((HERE / "FIXTURE-FREEZE.json").read_text(encoding="utf-8"))
    notes, _ = agent.committed_notes()
    records = [json.loads(line) for line in records_path.read_text(encoding="utf-8").splitlines() if line.strip()]
    manifest, lines = {}, []
    for record in records:
        body = [b for f, _, b in notes if f == record["fixture"]][record["note_index"]]
        label = record["label"]
        (docs_dir / f"{label}.json").write_text(json.dumps(dict(
            id=label, title=label, lang="en", synthetic=True, source="NHS synthetic committed note",
            pages=[dict(index=0, text=body)], traps=[], facts=[]), ensure_ascii=False) + "\n", encoding="utf-8")
        page_hash = pages_sha256(body)
        manifest[label] = dict(pagesSha256=page_hash, docLang="en")
        entry = dict(kind="document", id=label, pagesSha256=page_hash, docLang="en",
                     wallMs=int(record["seconds"] * 1000))
        if record["accepted"]:
            sentences = []
            for point in record["output"]["points"]:
                evidence = point["evidence"]
                sentences.append(dict(text=point["text"], quote=" ".join(evidence),
                                      located=all(e in body for e in evidence)))
            entry["result"] = dict(sentences=sentences, stats=None)
        else:
            entry["error"] = record.get("error") or "Refused"
        lines.append(entry)
    header = dict(kind="run", variant=records_path.stem, lang="en",
                  build=dict(fingerprint=freeze["model_identity"]), model=dict(sha256=freeze["model_identity"], bytes=0),
                  documents=manifest)
    run = out / f"{records_path.stem}.jsonl"
    run.write_text("\n".join(json.dumps(line, ensure_ascii=False) for line in [header, *lines,
                   dict(kind="end", answered=len(lines))]) + "\n", encoding="utf-8")
    subprocess.run([sys.executable, "-I", str(HERE / "scorer/compare.py"), "--documents", str(docs_dir),
                    "score", "--run", str(run), "--out", str(out / "score")], check=True)


if __name__ == "__main__":
    main()
