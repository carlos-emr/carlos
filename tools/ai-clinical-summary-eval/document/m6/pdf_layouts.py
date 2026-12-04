#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
# Copied from carlos-emr/mycarlos scripts/summary-evaluation/real-pdf/make_fake_pdfs.py (#629, same author,
# same project): the layout writers are imported by make_corpus.py; the PLAN and main() below are myCarlos's
# own and are not used here.
"""Makes FAKE PDFs that look like the PDFs a clinic really sends, from the harness's own documents.

The evaluation harness feeds the model clean authored text. A real PDF reaches the app through the
PDF text extractor, which sees only positioned text runs: table cells arrive one per run, a page
header and footer repeat on every page, two columns come out line by line across, words are
hyphenated at line ends, and a scan has no text at all. This script writes those layouts by hand
(standard PDF, base-14 fonts, no libraries but Pillow for the scan), so the real route can be run
on them and compared with the clean text of the same document (same facts, same source_evidence).

    python3 make_fake_pdfs.py --documents <harness documents dir> --out <dir>

Every file is named FAKE-<id>.pdf, as the manual route requires. Every document is synthetic.
Pillow is needed for the scan variant only (the run skips it when Pillow is missing).
"""
from __future__ import annotations

import argparse
import json
import random
import re
import zlib
from pathlib import Path

PAGE_W, PAGE_H = 612, 792  # US Letter, as a Canadian clinic's printer makes it
MARGIN = 54

TRANSLIT = {
    "—": "—",
    "–": "–",
    "×": "x",
    "⁰": "0", "¹": "1", "²": "2", "³": "3", "⁴": "4", "⁵": "5",
    "⁶": "6", "⁷": "7", "⁸": "8", "⁹": "9",
    "≥": ">=", "≤": "<=", "→": "->", "’": "'", "‘": "'",
    "“": '"', "”": '"',
}


def winansi(text: str) -> bytes:
    """Text as the bytes of a base-14 font's WinAnsi encoding (what such a PDF carries)."""
    out = "".join(TRANSLIT.get(ch, ch) for ch in text)
    return out.encode("cp1252", errors="replace")


def escape(raw: bytes) -> bytes:
    return raw.replace(b"\\", b"\\\\").replace(b"(", b"\\(").replace(b")", b"\\)")


class Pdf:
    """The smallest writer that makes a valid multi-page PDF: pages of text runs and images."""

    def __init__(self) -> None:
        self.pages: list[dict] = []

    def page(self) -> dict:
        page = {"ops": [], "images": []}
        self.pages.append(page)
        return page

    @staticmethod
    def text(page: dict, x: float, y: float, size: float, text: str, font: str = "F1") -> None:
        if not text:
            return
        page["ops"].append(
            b"BT /" + font.encode() + b" %.1f Tf %.2f %.2f Td (" % (size, x, y)
            + escape(winansi(text)) + b") Tj ET"
        )

    @staticmethod
    def rule(page: dict, x1: float, y: float, x2: float, width: float = 0.5) -> None:
        page["ops"].append(b"%.2f w %.2f %.2f m %.2f %.2f l S" % (width, x1, y, x2, y))

    def add_image_page(self, page: dict, width: int, height: int, gray: bytes) -> None:
        page["images"].append((width, height, zlib.compress(gray, 9)))
        page["ops"].append(b"q %d 0 0 %d 0 0 cm /Im0 Do Q" % (PAGE_W, PAGE_H))

    def write(self, path: Path) -> None:
        objects: list[bytes] = []

        def add(body: bytes) -> int:
            objects.append(body)
            return len(objects)

        font1 = add(b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>")
        font2 = add(b"<< /Type /Font /Subtype /Type1 /BaseFont /Courier /Encoding /WinAnsiEncoding >>")
        font3 = add(b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>")
        page_ids: list[int] = []
        pages_id_slot = len(objects) + 1 + 3 * len(self.pages)  # patched below
        for page in self.pages:
            content = b"\n".join(page["ops"])
            stream = add(b"<< /Length %d >>\nstream\n" % len(content) + content + b"\nendstream")
            xobject = b""
            if page["images"]:
                width, height, data = page["images"][0]
                image = add(
                    b"<< /Type /XObject /Subtype /Image /Width %d /Height %d /ColorSpace /DeviceGray "
                    b"/BitsPerComponent 8 /Filter /FlateDecode /Length %d >>\nstream\n" % (width, height, len(data))
                    + data + b"\nendstream"
                )
                xobject = b" /XObject << /Im0 %d 0 R >>" % image
            page_ids.append(
                add(
                    b"<< /Type /Page /Parent %d 0 R /MediaBox [0 0 %d %d] /Contents %d 0 R "
                    b"/Resources << /Font << /F1 %d 0 R /F2 %d 0 R /F3 %d 0 R >>%s >> >>"
                    % (pages_id_slot, PAGE_W, PAGE_H, stream, font1, font2, font3, xobject)
                )
            )
        kids = b" ".join(b"%d 0 R" % pid for pid in page_ids)
        pages_id = add(b"<< /Type /Pages /Kids [%s] /Count %d >>" % (kids, len(page_ids)))
        # The page objects named a guessed Pages id; fix it to the real one.
        guess = b"/Parent %d 0 R" % pages_id_slot
        real = b"/Parent %d 0 R" % pages_id
        objects = [body.replace(guess, real) if body.startswith(b"<< /Type /Page ") else body for body in objects]
        catalog = add(b"<< /Type /Catalog /Pages %d 0 R >>" % pages_id)
        info = add(b"<< /Title (FAKE synthetic test document - no real patient) /Producer (FAKE make_fake_pdfs.py) >>")
        out = bytearray(b"%PDF-1.4\n%\xe2\xe3\xcf\xd3\n")
        offsets = []
        for number, body in enumerate(objects, 1):
            offsets.append(len(out))
            out += b"%d 0 obj\n" % number + body + b"\nendobj\n"
        xref = len(out)
        out += b"xref\n0 %d\n0000000000 65535 f \n" % (len(objects) + 1)
        for offset in offsets:
            out += b"%010d 00000 n \n" % offset
        out += b"trailer\n<< /Size %d /Root %d 0 R /Info %d 0 R >>\nstartxref\n%d\n%%%%EOF\n" % (len(objects) + 1, catalog, info, xref)
        path.write_bytes(bytes(out))


def source_lines(document: dict) -> list[str]:
    lines: list[str] = []
    for page in document["pages"]:
        lines.extend(page["text"].split("\n"))
    return lines


# ---- layouts --------------------------------------------------------------------------------


def furniture(pdf: Pdf, page: dict, number: int, total: int, clinic: str) -> None:
    """The letterhead and footer a lab or clinic prints on every page (they repeat in the text)."""
    pdf.text(page, MARGIN, PAGE_H - 40, 11, clinic, "F3")
    pdf.text(page, MARGIN, PAGE_H - 53, 8, "Fictional Valley Health Network  |  Tel 613-555-0100  |  Fax 613-555-0101")
    pdf.rule(page, MARGIN, PAGE_H - 58, PAGE_W - MARGIN)
    pdf.rule(page, MARGIN, 52, PAGE_W - MARGIN)
    pdf.text(page, MARGIN, 40, 7.5, "CONFIDENTIAL: this report is for the named patient's care team. If received in error, call 613-555-0100 and destroy it.")
    pdf.text(page, PAGE_W - MARGIN - 70, 30, 8, "Page %d of %d" % (number, total))


def lay_table(document: dict, path: Path, control: bool = False) -> None:
    """A lab grid: each cell a run of its own at a column x (CONTROL: each row ONE run, as a word
    processor or a report writer that lays out a line writes it), the letterhead and footer on every page."""
    pdf = Pdf()
    lines = source_lines(document)
    per_page = 44
    chunks = [lines[i : i + per_page] for i in range(0, len(lines), per_page)] or [[]]
    for number, chunk in enumerate(chunks, 1):
        page = pdf.page()
        furniture(pdf, page, number, len(chunks), "Fictional Valley Laboratories")
        y = PAGE_H - 84
        for line in chunk:
            cells = re.split(r"\s{2,}", line.strip("\n"))
            if control or len(cells) == 1:
                pdf.text(page, MARGIN, y, 9, line, "F2")
            else:
                x = MARGIN
                for cell in cells:
                    pdf.text(page, x, y, 9, cell, "F2")
                    x += 88 if len(cell) < 14 else 150
                    if x > PAGE_W - 120:
                        x = PAGE_W - 120
            y -= 12.5
    pdf.write(path)


def wrap(text: str, width: int, hyphenate: bool) -> list[str]:
    """Wraps like a word processor; with hyphenate, a long word breaks at a hyphen."""
    out: list[str] = []
    for paragraph in text.split("\n"):
        if not paragraph.strip():
            out.append("")
            continue
        line = ""
        for word in paragraph.split(" "):
            if len(line) + len(word) + (1 if line else 0) <= width:
                line = (line + " " + word) if line else word
                continue
            room = width - len(line) - 1
            if hyphenate and len(word) > 9 and room >= 4:
                out.append(line + " " + word[:room - 1] + "-")
                line = word[room - 1 :]
            else:
                out.append(line)
                line = word
        out.append(line)
    return out


def lay_two_columns(document: dict, path: Path, control: bool = False) -> None:
    """Two columns, hyphenated, written row by row across (left line i, then right line i). CONTROL:
    the left column whole, then the right (what a word processor writes), same text and positions."""
    pdf = Pdf()
    body = "\n".join(source_lines(document))
    # Join soft-wrapped source lines into paragraphs so the columns re-wrap them.
    paragraphs = re.sub(r"(?<=\S)\n(?=\S)", " ", body)
    lines = wrap(paragraphs, 46, True)
    rows_per_page = 52
    cap = rows_per_page * 2
    chunks = [lines[i : i + cap] for i in range(0, len(lines), cap)] or [[]]
    for number, chunk in enumerate(chunks, 1):
        page = pdf.page()
        furniture(pdf, page, number, len(chunks), "Fictional Valley Hospital - Clinical Record")
        left, right = chunk[: len(chunk) // 2 + len(chunk) % 2], chunk[len(chunk) // 2 + len(chunk) % 2 :]
        y = PAGE_H - 84
        if control:
            for i, text in enumerate(left):
                pdf.text(page, MARGIN, y - 11.5 * i, 9, text)
            for i, text in enumerate(right):
                pdf.text(page, PAGE_W / 2 + 6, y - 11.5 * i, 9, text)
        else:
            for i, text in enumerate(left):
                pdf.text(page, MARGIN, y, 9, text)
                if i < len(right):
                    pdf.text(page, PAGE_W / 2 + 6, y, 9, right[i])
                y -= 11.5
    pdf.write(path)


def lay_letter(document: dict, path: Path) -> None:
    """A letter: one column wrapped to the printer's width, a banner and a fax footer on every page."""
    pdf = Pdf()
    paragraphs = re.sub(r"(?<=\S)\n(?=\S)", " ", "\n".join(source_lines(document)))
    lines = wrap(paragraphs, 84, False)
    per_page = 46
    chunks = [lines[i : i + per_page] for i in range(0, len(lines), per_page)] or [[]]
    for number, chunk in enumerate(chunks, 1):
        page = pdf.page()
        furniture(pdf, page, number, len(chunks), "Maplewood Test Family Health Team")
        y = PAGE_H - 84
        for text in chunk:
            pdf.text(page, MARGIN, y, 10, text)
            y -= 13.5
    pdf.write(path)


def lay_scan(document: dict, path: Path) -> bool:
    """An image-only scan: the text drawn into a grey image with noise and a little skew; no text layer."""
    try:
        from PIL import Image, ImageDraw, ImageFont, ImageFilter
    except ImportError:
        return False
    rng = random.Random(7)
    width, height = 1275, 1650  # 150 dpi letter
    image = Image.new("L", (width, height), 246)
    draw = ImageDraw.Draw(image)
    try:
        font = ImageFont.truetype("DejaVuSansMono.ttf", 21)
    except OSError:
        font = ImageFont.load_default(size=21)
    y = 120
    for line in "\n".join(source_lines(document)).split("\n"):
        draw.text((110, y), line, fill=30, font=font)
        y += 30
    image = image.rotate(0.7, resample=Image.BICUBIC, fillcolor=246).filter(ImageFilter.GaussianBlur(0.6))
    pixels = bytearray(image.tobytes())
    for index in range(0, len(pixels), 7):
        pixels[index] = max(0, min(255, pixels[index] + rng.randint(-14, 14)))
    pdf = Pdf()
    pdf.add_image_page(pdf.page(), width, height, bytes(pixels))
    pdf.write(path)
    return True


# id -> (layout, why). One document of each layout the clinics send, each a different harness document.
PLAN = {
    "bakeoff-cumulative-lab": ("table", lay_table),
    "bakeoff-lab-report": ("table", lay_table),
    "bakeoff-long-discharge-summary": ("columns", lay_two_columns),
    "bakeoff-discharge-summary": ("columns", lay_two_columns),
    "bakeoff-referral-letter": ("letter", lay_letter),
    "bakeoff-hospital-header": ("letter", lay_letter),
    "bakeoff-imaging-report": ("scan", None),
}


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--documents", required=True, type=Path)
    parser.add_argument("--out", required=True, type=Path)
    parser.add_argument("--control", action="store_true", help="the same documents with columns written column by column and table rows as one run (file FAKE-<id>-control.pdf)")
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    manifest = {}
    for doc_id, (layout, writer) in PLAN.items():
        document = json.loads((args.documents / f"{doc_id}.json").read_text(encoding="utf-8"))
        assert document.get("synthetic") is True, doc_id
        if args.control and layout not in ("table", "columns"):
            continue  # letters and the scan are written the same way in both sets
        path = args.out / (f"FAKE-{doc_id}-control.pdf" if args.control else f"FAKE-{doc_id}.pdf")
        if layout == "scan":
            ok = lay_scan(document, path)
            if not ok:
                print(f"SKIPPED {doc_id}: Pillow is not installed, so no scan was made")
        else:
            ok = (writer(document, path, control=True) if args.control else writer(document, path)) or True
        if ok:
            manifest[doc_id] = {"layout": layout, "file": path.name, "bytes": path.stat().st_size}
    try:
        import PIL
        manifest["_scan_tooling"] = {"pillow": PIL.__version__, "font": "DejaVuSansMono.ttf (Pillow default font if missing)"}
    except ImportError:
        manifest["_scan_tooling"] = {"pillow": None}
    (args.out / ("manifest-control.json" if args.control else "manifest.json")).write_text(json.dumps(manifest, indent=1), encoding="utf-8")
    print(json.dumps(manifest, indent=1))


if __name__ == "__main__":
    main()
