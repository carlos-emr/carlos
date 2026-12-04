#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""M6: the gateway's strict --pdf-corpus manifest from the extractor's record.

The Java manual test (DocumentSummaryPdfCorpusExtractManualTest) writes the extractor's whole record: the
extractor and PDFBox version and, per PDF, `complete` and `reason` beside the text and both hashes. The gateway
loads only {"v":1,"entries":[{name, pdf_sha256, text_sha256, text}]} and refuses any other key, so this drops the
rest, re-checks every text hash, and writes the gateway's file. The extractor's record stays the evidence.

    python3 gateway_manifest.py --extracted manifest.json --out gateway-manifest.json
"""
import argparse
import hashlib
import json
import sys
from pathlib import Path


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--extracted", type=Path, required=True)
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args()
    record = json.loads(args.extracted.read_text(encoding="utf-8"))
    entries = []
    for entry in record["entries"]:
        if hashlib.sha256(entry["text"].encode("utf-8")).hexdigest() != entry["text_sha256"]:
            sys.exit(f"{entry['name']}: text hash differs from the extractor's record")
        if not entry["text"].strip():
            continue  # an image-only scan has no text: nothing to allow, and nothing may be summarised
        entries.append({key: entry[key] for key in ("name", "pdf_sha256", "text_sha256", "text")})
    args.out.write_text(json.dumps({"v": 1, "entries": entries}, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
    print(json.dumps({"entries": len(entries), "dropped_empty": len(record["entries"]) - len(entries)}))


if __name__ == "__main__":
    main()
