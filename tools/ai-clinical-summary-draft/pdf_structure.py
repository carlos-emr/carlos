# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""Where a note's sections begin, in text a PDF extractor produced.

The summary pipeline finds a note's sections by blank lines and headings on their own lines. A PDF's extracted text
has neither: the extractor writes "Page 1:", the letterhead, and then one stream of wrapped lines in which each
heading runs into the sentence after it ("Presenting Complaint Severe left hip pain ...", "Plan 1. Start ..."). With
no boundary the whole page was one block, every line of it counted as one protected section, and the "summary" was
the page itself (M6, agent 3).

This module only DECIDES WHERE TO CUT. It returns offsets into the unchanged text; the passages the pipeline builds are
exact substrings of it, nothing is rewritten, no word is touched, and the host's evidence check still finds every
source span. It acts only on text that carries the extractor's own ``Page N:`` marker lines, so text from anywhere else
is split exactly as before.

Cuts, all at the start of a line (or after a sentence end for a multi-word heading in the middle of a line):
* before every ``Page N:`` marker (a page is a boundary);
* around the letterhead and footer: the lines from the page marker to the ``Page n of m`` line form their own block, and
  any other short line that repeats on two or more pages is cut out as its own block, so the model is never offered
  the hospital's address as a finding;
* before a known section heading that starts a line and runs into text ("Medications - Paracetamol"), or stands
  alone ("Observations").
"""
import re

PAGE_MARKER = re.compile(r"^Page \d+:[ \t]*$", re.M)
PAGE_OF = re.compile(r"^Page \d+ of \d+[ \t]*$", re.M)
# The headings the notes use (the 42 development notes and the NHS synthetic set), printed capitalised.
HEADINGS = (
    "History of Presenting Complaint", "Presenting Complaint", "Past Medical History", "Family History", "Social History",
    "Review of Systems", "Systems Review", "On Examination", "Examination", "Observations", "Investigations",
    "Test Results", "Impression", "Diagnosis", "Procedure", "Medications", "Current Medications", "Allergies",
    "Plan", "Referral", "Findings", "Issues", "On Review", "Today", "ABCDE Assessment", "Details of discussion",
    "Patient involvement", "Additional information", "Anaesthetic Review", "Final Review", "Post-Operative Care",
    "Complications", "Clinician Leading Ward Round", "Clerking Doctor", "Pre-clerking Doctor", "Seen By",
)
_HEAD = "|".join(re.escape(h) for h in sorted(HEADINGS, key=len, reverse=True))
# A heading starts a line: alone, with a colon, or glued to the text after it (a capital, a digit, a dash or a bullet).
LINE_HEADING = re.compile(r"^[ \t]*(?:[-*•][ \t]+)?(?:%s)(?=[ \t]*:|[ \t]*$|[ \t]+[A-Z0-9\-•*(\[])" % _HEAD, re.M)
# In the middle of a line only a heading of two or more words counts, after a sentence end.
MID_HEADING = re.compile(r"(?<=[.;:][ ])(?:%s)(?=[ \t]*:|[ \t]+[A-Z0-9\-•*(\[])" % "|".join(
    re.escape(h) for h in sorted((h for h in HEADINGS if " " in h), key=len, reverse=True)))
MAX_REPEATED_LINE = 160


def is_pdf_text(source):
    """Whether the text is a PDF extractor's output (it carries its own ``Page N:`` marker lines)."""
    return bool(PAGE_MARKER.search(source))


def _line_starts(source):
    starts = [0]
    for match in re.finditer(r"\n", source):
        starts.append(match.end())
    return starts


def cuts(source):
    """Sorted offsets (never 0, never the end) where a new block begins; empty for text that is not a PDF's."""
    if not is_pdf_text(source):
        return []
    found = set()
    for match in PAGE_MARKER.finditer(source):
        found.add(match.start())
    # The letterhead block ends with its "Page n of m" line; the footer's own repeats are cut out below.
    for match in PAGE_OF.finditer(source):
        found.add(match.start())
        found.add(match.end() + 1 if source[match.end():match.end() + 1] == "\n" else match.end())
    # A short line that repeats on two or more pages is the letterhead or the footer, never a finding.
    lines = [(m.start(), m.end(), m.group(0).strip()) for m in re.finditer(r"^.*$", source, re.M)]
    pages = max(len(PAGE_MARKER.findall(source)), 1)
    if pages >= 2:
        count = {}
        for _, _, text in lines:
            if 8 <= len(text) <= MAX_REPEATED_LINE:
                count[text] = count.get(text, 0) + 1
        for start, end, text in lines:
            if count.get(text, 0) >= 2:
                found.add(start)
                found.add(end + 1 if source[end:end + 1] == "\n" else end)
    for match in LINE_HEADING.finditer(source):
        found.add(match.start())
    for match in MID_HEADING.finditer(source):
        found.add(match.start())
    return sorted(offset for offset in found if 0 < offset < len(source))


def boilerplate_lines(source):
    """The stripped lines that are letterhead, footer or page furniture, never clinical content: the page markers, the
    ``Page n of m`` lines, the lines between a page marker and its ``Page n of m`` line (the letterhead block), and any
    short line that repeats on two or more pages. Empty for text that is not a PDF's."""
    if not is_pdf_text(source):
        return set()
    lines = source.split("\n")
    found = set()
    in_head = False
    for index, line in enumerate(lines):
        text = line.strip()
        if PAGE_MARKER.fullmatch(text):
            # the block runs to the next "Page n of m" line, when one follows within a dozen lines
            ahead = lines[index + 1:index + 13]
            in_head = any(PAGE_OF.fullmatch(l.strip()) for l in ahead)
            found.add(text)
            continue
        if PAGE_OF.fullmatch(text):
            found.add(text)
            in_head = False
            continue
        if in_head and text:
            found.add(text)
    if len(PAGE_MARKER.findall(source)) >= 2:
        count = {}
        for line in lines:
            text = line.strip()
            if 8 <= len(text) <= MAX_REPEATED_LINE:
                count[text] = count.get(text, 0) + 1
        found.update(text for text, n in count.items() if n >= 2)
    return found


def is_boilerplate(passage, lines):
    """Whether every non-blank line of the passage is letterhead, footer or page furniture."""
    body = [line.strip() for line in passage.split("\n") if line.strip()]
    return bool(body) and all(line in lines for line in body)


def pieces(source):
    """The text cut at ``cuts``: pieces whose concatenation is exactly ``source`` (one piece for a non-PDF text)."""
    offsets = cuts(source)
    if not offsets:
        return [source]
    bounds = [0, *offsets, len(source)]
    return [source[a:b] for a, b in zip(bounds, bounds[1:]) if a < b]
