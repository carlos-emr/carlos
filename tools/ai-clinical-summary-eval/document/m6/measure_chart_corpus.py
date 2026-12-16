#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""M6b: what PDF text keeps of the frozen chart cases, model-free.

    python3 measure_chart_corpus.py --manifest chart-extracted/manifest.json --plan chart-corpus/chart-corpus-plan.json \
        --out-md R.md --out-json R.json

For each development case source (one PDF per source) and each whole-chart PDF (one source per page), compares the text
PDFBox read with the case source's clean text, and checks the case's own expected facts: a fact holds in a text when
every one of its `pattern_groups` matches somewhere in the text of the sources the fact requires. Three readings:
clean text, the PDF text as read, and the PDF text with each single line wrap read as a space (what the excerpt
helper's wrap reading allows). Page furniture (the letterhead and footer lines) is counted. Counts and ids only.
"""
from __future__ import annotations

import argparse
import json
import re
from collections import defaultdict
from pathlib import Path

HERE = Path(__file__).resolve().parent
CASES = HERE.parents[1] / "cases"
WRAP = re.compile(r"(?<=\S)[ \t]*\r?\n[ \t]*(?=\S)")
HYPHEN = re.compile(r"(?<=[^\W\d_])[-‐][ \t]*\r?\n[ \t]*(?=[^\W\d_A-Z])")
NUMBER = re.compile(r"\d+(?:[./]\d+)?")
FURNITURE = ("Fictional Valley Health Network", "CONFIDENTIAL: this report", "Page ")


def reading(text: str, wrap: bool) -> str:
    return WRAP.sub(" ", HYPHEN.sub("", text)) if wrap else text


def fact_holds(fact: dict, texts: dict[str, str], wrap: bool) -> bool:
    joined = "\n".join(reading(texts.get(s, ""), wrap) for s in fact["required_source_ids"])
    return all(re.search("|".join(group), joined, re.I) for group in fact["pattern_groups"])


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--manifest", type=Path, required=True)
    parser.add_argument("--plan", type=Path, required=True)
    parser.add_argument("--out-md", type=Path, required=True)
    parser.add_argument("--out-json", type=Path, required=True)
    args = parser.parse_args()
    extracted = {e["name"]: e["text"] for e in json.loads(args.manifest.read_text(encoding="utf-8"))["entries"]}
    plan = json.loads(args.plan.read_text(encoding="utf-8"))
    cases = {}
    for path in sorted(CASES.glob("*.json")):
        if path.name.startswith("holdout-"):
            continue
        case = json.loads(path.read_text(encoding="utf-8"))
        cases[case["case_id"]] = case
    rows = []
    totals = defaultdict(lambda: defaultdict(int))  # (kind, layout) -> counters
    for case_id, case in cases.items():
        sources = {s["id"]: s["text"] for s in case["bundle"]["sources"]}
        facts = case["expectations"]["facts"]
        clean_ok = {f["id"]: fact_holds(f, sources, False) for f in facts}
        # Per-source PDFs: each source's text is its own PDF's text (title and date lines precede it).
        per_source = {p["source_id"]: p for p in plan if p["case_id"] == case_id and p["kind"] == "source"}
        pdf_sources = {sid: extracted.get(p["name"], "") for sid, p in per_source.items()}
        chart_text = extracted.get(f"{case_id}--chart", "")
        # In the whole-chart PDF a source is a page: its text is the chart text (a fact needs every source it names, and
        # the pages are one text, so the fact is read over the whole chart text).
        chart_texts = {sid: chart_text for sid in sources}
        for kind, texts, layout_of in (("source PDFs", pdf_sources, lambda sid: per_source[sid]["layout"]),
                                       ("whole-chart PDF", chart_texts, lambda sid: "chart-pages")):
            for fact in facts:
                key = (kind, layout_of(fact["required_source_ids"][0]))
                t = totals[key]
                t["facts"] += 1
                t["clean"] += clean_ok[fact["id"]]
                t["raw"] += fact_holds(fact, texts, False)
                t["wrap"] += fact_holds(fact, texts, True)
            for sid, source in sources.items():
                text = texts.get(sid, "")
                key = (kind, layout_of(sid))
                t = totals[key]
                t["sources"] += 1
                t["numbers"] += len(NUMBER.findall(source))
                body = reading(text, True)
                t["numbers_kept"] += sum(1 for n in NUMBER.findall(source) if n in body)
                # A whole-chart PDF is one text shared by every source of the case: count its furniture once.
                if kind == "source PDFs" or sid == next(iter(sources)):
                    t["furniture_lines"] += sum(1 for line in text.splitlines() if line.startswith(FURNITURE))
        rows.append({"case": case_id, "sources": len(sources), "facts": len(facts), "facts_hold_on_clean": sum(clean_ok.values())})
    lines = ["# Chart cases on PDF text (model-free)", "", f"{len(cases)} development cases; holdout cases never opened. A fact holds when every one of its",
             "pattern groups matches in the text of the sources it requires.", "",
             "| kind | layout | sources | facts | hold on clean | hold on PDF text | hold with wraps read as a space | numbers kept | furniture lines |",
             "|---|---|---:|---:|---:|---:|---:|---:|---:|"]
    out_json = []
    for (kind, layout), t in sorted(totals.items()):
        lines.append(f"| {kind} | {layout} | {t['sources']} | {t['facts']} | {t['clean']} | {t['raw']} | {t['wrap']} | "
                     f"{t['numbers_kept']}/{t['numbers']} | {t['furniture_lines']} |")
        out_json.append({"kind": kind, "layout": layout, **t})
    lines += ["", "## Cases", "", "| case | sources | facts | facts that hold on clean text |", "|---|---:|---:|---:|"]
    lines += [f"| {r['case']} | {r['sources']} | {r['facts']} | {r['facts_hold_on_clean']} |" for r in rows]
    args.out_md.write_text("\n".join(lines) + "\n", encoding="utf-8")
    args.out_json.write_text(json.dumps({"totals": out_json, "cases": rows}, indent=1) + "\n", encoding="utf-8")
    print("\n".join(lines[:14]))


if __name__ == "__main__":
    main()
