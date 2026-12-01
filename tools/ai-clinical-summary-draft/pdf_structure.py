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
# The headings clinics commonly use beyond the NHS notes' own (consult notes and letters, SOAP notes, discharge summaries,
# imaging and emergency reports), the way they are usually printed.
COMMON_HEADINGS = (
    "Reason for Referral", "Reason for Visit", "Reason for Consultation", "Chief Complaint", "History of Present Illness",
    "HPI", "PMH", "PSH", "Past Surgical History", "Past Psychiatric History", "Social Hx", "Family Hx", "Physical Exam",
    "Physical Examination", "Mental Status Examination", "Risk Assessment", "Subjective", "Objective", "Assessment",
    "Assessment and Plan", "Follow-up", "Follow-up Appointments", "Follow Up", "Hospital Course", "Discharge Diagnosis",
    "Discharge Medications", "Discharge Date", "Admission Date", "Pending Results", "Labs", "Imaging", "Clinical History",
    "Technique", "Comparison", "Exam", "ED Course", "Triage", "Disposition", "Gestational Age", "Recommendations",
    "Summary", "Conclusion", "Medication List", "Diagnoses", "Reason for Admission", "ROS",
)
HEADINGS = tuple(dict.fromkeys(HEADINGS + COMMON_HEADINGS))
SMALL_WORDS = {"of", "and", "for", "to", "the", "in", "on", "with", "or", "a"}
# The shapes headings have whatever their words: a short Title-Case label and a colon before text, or a short
# Title-Case line of its own after the end of a paragraph.
LABEL_COLON = re.compile(r"^[ \t]*(?:[-*•][ \t]+)?([A-Z][A-Za-z/&'\-]*(?:[ ][A-Za-z/&'\-]+){0,4}):[ \t]+(?=\S)", re.M)
OWN_LINE_MAX = 45


def _titleish(label):
    words = label.split()
    return 1 <= len(words) <= 5 and all(
        w[0].isupper() or w.lower() in SMALL_WORDS for w in words) and not label.rstrip().endswith((".", ",", ";"))


def configure(headings):
    """(Re)build the heading patterns from a heading list (the measurement compares lists; production uses HEADINGS)."""
    global LINE_HEADING, MID_HEADING
    names = "|".join(re.escape(h) for h in sorted(headings, key=len, reverse=True))
    # A heading starts a line: alone, with a colon, or glued to the text after it (a capital, a digit, a dash, a bullet).
    LINE_HEADING = re.compile(r"^[ \t]*(?:[-*\u2022][ \t]+)?(?:%s)(?=[ \t]*:|[ \t]*$|[ \t]+[A-Z0-9\-\u2022*(\[])" % names, re.M)
    # In the middle of a line only a heading of two or more words counts, after a sentence end.
    MID_HEADING = re.compile(r"(?<=[.;:][ ])(?:%s)(?=[ \t]*:|[ \t]+[A-Z0-9\-\u2022*(\[])" % "|".join(
        re.escape(h) for h in sorted((h for h in headings if " " in h), key=len, reverse=True)))


configure(HEADINGS)
MAX_REPEATED_LINE = 160
# What a letterhead or fax-cover line looks like: "Tel 613-555-0100", "Fax 613-555-0101", "Fax from: ...", a
# confidentiality notice. (A sentence that merely says "fax the results" has no number after it.)
CONFIDENTIAL = re.compile(r"\bconfidential\b|\bif received in error\b|\bdestroy (?:it|this)\b", re.I)
FURNITURE = re.compile(r"\b(?:Tel|Telephone|Phone|Fax)\b[ .:]*(?:\+?\d[\d\-() ]{6,})|\bFax from:", re.I)
SHAPES = True   # the format-based heading rules (a label and a colon; a short Title-Case line of its own)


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
    if SHAPES:
        starts = _line_starts(source)
        lines = source.split("\n")
        widest = max((len(line) for line in lines), default=0)
        for match in LABEL_COLON.finditer(source):
            label = match.group(1)
            if not _titleish(label) or len(label) < 3:
                continue
            # A label that begins a line by the luck of the wrap ("... Onset: Gradual. Radiates: ...") follows a line
            # that runs the full width; a heading follows the short last line of the paragraph before it.
            index = source.count("\n", 0, match.start())
            previous = lines[index - 1].strip() if index else ""
            if not previous or len(previous) < 0.8 * widest or PAGE_OF.fullmatch(previous) \
                    or PAGE_MARKER.fullmatch(previous):
                found.add(match.start())
        # A short Title-Case line of its own, after a line that ends a paragraph (or a page line), with text after it.
        for index in range(1, len(lines) - 1):
            line = lines[index].strip()
            if not line or len(line) > OWN_LINE_MAX or not _titleish(line.rstrip(":")) or len(lines[index + 1].strip()) == 0:
                continue
            previous = lines[index - 1].strip()
            if previous and (previous[-1] in ".:?!)]" or PAGE_OF.fullmatch(previous) or PAGE_MARKER.fullmatch(previous)):
                found.add(starts[index])
    return sorted(offset for offset in found if 0 < offset < len(source))


def boilerplate_lines(source):
    """The stripped lines that are letterhead, footer or page furniture, never clinical content: the page markers, the
    ``Page n of m`` lines, the letterhead block at the top of a page (the lines from the page marker to the last line
    in its first five that LOOKS like a letterhead line: a phone or fax number or "Fax from:"), the confidentiality
    lines wherever they are, and any short line that repeats on two or more pages.
    A line is never furniture because of where it sits: the Impression on a page's second half is clinical.
    Empty for text that is not a PDF's."""
    if not is_pdf_text(source):
        return set()
    lines = source.split("\n")
    found = set()
    for index, line in enumerate(lines):
        text = line.strip()
        if PAGE_MARKER.fullmatch(text):
            found.add(text)
            ahead = lines[index + 1:index + 6]
            last = max((i for i, l in enumerate(ahead) if FURNITURE.search(l)), default=None)
            if last is not None:
                found.update(l.strip() for l in ahead[:last + 1] if l.strip())
        elif PAGE_OF.fullmatch(text):
            found.add(text)
        elif len(text) <= MAX_REPEATED_LINE and CONFIDENTIAL.search(text):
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
