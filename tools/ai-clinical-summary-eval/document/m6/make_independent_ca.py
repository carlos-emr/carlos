#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""M6b "independent-ca": FAKE Canadian-style PDFs from independent_ca_docs.py. No model, no network.

    python3 make_independent_ca.py --out DIR

Writes DIR/FAKE-<id>.pdf and DIR/independent-ca-plan.json. Each page carries the document's own fax line at the top and
its footer and "Page n of m" at the bottom (the furniture a clinic's fax or print adds); page 1 starts with the
letterhead. Headings are drawn in the style the document names: UPPER CASE own line, "Title case:" own line, bold own line
with a rule under it, or a bold run-in word at the start of its paragraph. Byte-identical on every run.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import independent_ca_docs as docs  # noqa: E402
import pdf_layouts as layouts  # noqa: E402

LEFT, WIDTH_CHARS, TOP, BOTTOM = 54, 92, layouts.PAGE_H - 50, 70
LINE = 19.0  # generous leading, as a clinic's letter has: longer documents run onto a second page and repeat their furniture
CHAR_W = 5.2  # Helvetica 10 pt, approximate: only places the text after a bold run-in word


def lines_of(doc: dict) -> list[tuple[str, str, float]]:
    """(kind, text, extra space before) for every printed line, wrapped."""
    out: list[tuple[str, str, float]] = []
    for number, letter in enumerate(doc["letterhead"]):
        out.append(("letterhead" if number == 0 else "letterhead2", letter, 0 if number else 0))
    out.append(("gap", "", 6))
    for block in doc["blocks"]:
        if block[0] == "pb":
            out.append(("pagebreak", "", 0))
        elif block[0] == "h":
            _, style, heading = block
            out.append((f"h-{style}", heading, 8))
        elif block[0] == "run":
            _, heading, text = block
            wrapped = layouts.wrap(f"{heading}: {text}", WIDTH_CHARS, False)
            out.append(("run-first", wrapped[0], 6))
            for line in wrapped[1:]:
                out.append(("body", line, 0))
        elif block[0] == "pre":
            for line in block[1].split("\n"):
                out.append(("pre", line, 0))
        else:
            wrapped = layouts.wrap(block[1], WIDTH_CHARS, False)
            out.append(("body", wrapped[0], 5))
            for line in wrapped[1:]:
                out.append(("body", line, 0))
    return out


def render(doc: dict, path: Path) -> int:
    pdf = layouts.Pdf()
    printed = lines_of(doc)
    # First lay the lines out on pages, then draw (the page count goes in every footer).
    pages: list[list[tuple[str, str, float, float]]] = [[]]
    # A running header (the patient's name on every page of a multi-page fax) takes a line under the fax line.
    top = TOP - (16 if doc["fax"] else 0) - (16 if doc.get("running") else 0)
    y = top
    for kind, text, before in printed:
        if kind == "pagebreak":
            if pages[-1]:
                pages.append([])
                y = top
            continue
        step = LINE + before + (6 if kind == "letterhead" else 0)
        # "page_lines": a document that runs onto its second page sooner (a longer letter in a larger type, say).
        if y - step < BOTTOM or len(pages[-1]) >= doc.get("page_lines", 10_000):
            pages.append([])
            y = top
        y -= step
        pages[-1].append((kind, text, y, before))
    for number, items in enumerate(pages, 1):
        page = pdf.page()
        if doc["fax"]:
            pdf.text(page, LEFT, layouts.PAGE_H - 36, 7.5, doc["fax"], "F2")
        if doc.get("running"):
            pdf.text(page, LEFT, layouts.PAGE_H - (52 if doc["fax"] else 36), 8, doc["running"], "F3")
        for kind, text, y, _before in items:
            if kind == "letterhead":
                pdf.text(page, LEFT, y, 14, text, "F3")
            elif kind == "letterhead2":
                pdf.text(page, LEFT, y, 9, text)
            elif kind in ("h-upper", "h-title_colon", "h-title", "h-numbered"):
                pdf.text(page, LEFT, y, 10, text, "F3")
            elif kind == "h-bold_underlined":
                pdf.text(page, LEFT, y, 10.5, text, "F3")
                pdf.rule(page, LEFT, y - 2.5, LEFT + len(text) * 6.2)
            elif kind == "run-first":
                heading, _, rest = text.partition(": ")
                pdf.text(page, LEFT, y, 10, heading + ":", "F3")
                pdf.text(page, LEFT + (len(heading) + 1) * 5.9 + 4, y, 10, rest)
            elif kind == "pre":
                pdf.text(page, LEFT, y, 9, text, "F2")
            elif kind == "body":
                pdf.text(page, LEFT, y, 10, text)
        pdf.rule(page, LEFT, 56, layouts.PAGE_W - LEFT)
        pdf.text(page, LEFT, 44, 7.5, doc["footer"])
        pdf.text(page, layouts.PAGE_W - LEFT - 62, 32, 8, f"Page {number} of {len(pages)}")
    pdf.write(path)
    return len(pages)


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--out", required=True, type=Path)
    parser.add_argument("--set", choices=("1", "2"), default="1", help="1: independent_ca_docs (the first blind set), 2: independent_ca2_docs")
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    plan = []
    chosen = docs.DOCS
    if args.set == "2":
        import independent_ca2_docs  # noqa: E402

        chosen = independent_ca2_docs.DOCS
    for doc in chosen:
        path = args.out / f"FAKE-{doc['id']}.pdf"
        pages = render(doc, path)
        styles = sorted({b[1] for b in doc["blocks"] if b[0] == "h"} | ({"run-in"} if any(b[0] == "run" for b in doc["blocks"]) else set()))
        plan.append({"name": doc["id"], "kind": doc["kind"], "pages": pages, "fax_header": bool(doc["fax"]),
                     "heading_styles": styles, "pdf_sha256": hashlib.sha256(path.read_bytes()).hexdigest()})
    (args.out / "independent-ca-plan.json").write_text(json.dumps(plan, indent=1) + "\n", encoding="utf-8")
    print(json.dumps({"documents": len(plan), "pages": sum(p["pages"] for p in plan)}))


if __name__ == "__main__":
    main()
