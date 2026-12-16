#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""M6b: FAKE PDFs for the frozen chart cases (multi-document). No model, no network.

    python3 make_chart_corpus.py --out DIR

Reads the development chart cases (tools/ai-clinical-summary-eval/cases/*.json; the three `holdout-*` cases are
never opened) and writes, for each:
  FAKE-<case>--<source>.pdf   one PDF per source document (what a clinic hands over a document at a time)
  FAKE-<case>--chart.pdf      the whole case as ONE multi-page PDF, one source per page, each page headed by the
                              source's title and date (what a clinic's "print the chart" gives)
and DIR/chart-corpus-plan.json (case, source, layout, hashes). The words are the case source's own; only layout changes.
The per-source layout alternates letter / columns in reading order / columns interleaved by source position, so every
case has a clean letter and, where it has 3 or more sources, one of each. Byte-identical on every run.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import pdf_layouts as layouts  # noqa: E402

CASES = HERE.parents[1] / "cases"
LAYOUTS = ("letter", "columns-control", "columns")


def development_cases() -> list[dict]:
    out = []
    for path in sorted(CASES.glob("*.json")):
        if path.name.startswith("holdout-"):
            continue  # held back: never read here
        out.append(json.loads(path.read_text(encoding="utf-8")))
    return out


def one_source(source: dict, layout: str, path: Path) -> None:
    doc = {"pages": [{"text": f"{source['title']}\nDate: {source['date']}\n\n{source['text']}"}], "synthetic": True}
    if layout == "letter":
        layouts.lay_letter(doc, path)
    elif layout == "columns":
        layouts.lay_two_columns(doc, path)
    else:
        layouts.lay_two_columns(doc, path, control=True)


def whole_chart(case: dict, path: Path) -> None:
    pdf = layouts.Pdf()
    sources = case["bundle"]["sources"]
    for number, source in enumerate(sources, 1):
        page = pdf.page()
        layouts.furniture(pdf, page, number, len(sources), "Maplewood Test Family Health Team")
        y = layouts.PAGE_H - 84
        pdf.text(page, layouts.MARGIN, y, 11, f"{source['title']}  ({source['date']})", "F3")
        y -= 22
        paragraphs = re.sub(r"(?<=\S)\n(?=\S)", " ", source["text"])
        for line in layouts.wrap(paragraphs, 84, False):
            pdf.text(page, layouts.MARGIN, y, 10, line)
            y -= 13.5
    pdf.write(path)


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--out", required=True, type=Path)
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    plan = []
    for case in development_cases():
        case_id = case["case_id"]
        for index, source in enumerate(case["bundle"]["sources"]):
            layout = LAYOUTS[index % len(LAYOUTS)]
            name = f"{case_id}--{source['id']}"
            path = args.out / f"FAKE-{name}.pdf"
            one_source(source, layout, path)
            plan.append({"name": name, "kind": "source", "case_id": case_id, "source_id": source["id"], "layout": layout,
                         "source_sha256": hashlib.sha256(source["text"].encode("utf-8")).hexdigest(),
                         "pdf_sha256": hashlib.sha256(path.read_bytes()).hexdigest(), "pdf_bytes": path.stat().st_size})
        name = f"{case_id}--chart"
        path = args.out / f"FAKE-{name}.pdf"
        whole_chart(case, path)
        plan.append({"name": name, "kind": "chart", "case_id": case_id, "source_ids": [s["id"] for s in case["bundle"]["sources"]],
                     "layout": "chart-pages", "pdf_sha256": hashlib.sha256(path.read_bytes()).hexdigest(),
                     "pdf_bytes": path.stat().st_size})
    (args.out / "chart-corpus-plan.json").write_text(json.dumps(plan, indent=1) + "\n", encoding="utf-8")
    print(json.dumps({"cases": len({p["case_id"] for p in plan}), "pdfs": len(plan)}))


if __name__ == "__main__":
    main()
