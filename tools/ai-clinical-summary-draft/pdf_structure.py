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
    "Past History", "Birth History", "Developmental History", "Presenting Concern", "Goals of Care",
)
HEADINGS = tuple(dict.fromkeys(HEADINGS + COMMON_HEADINGS))
SMALL_WORDS = {"of", "and", "for", "to", "the", "in", "on", "with", "or", "a"}
# Headings that are also ordinary words a sentence starts with: they cut only after a line that ends a sentence (or a short line).
AMBIGUOUS_HEADINGS = {"plan", "today", "summary", "issues", "findings", "objective", "subjective", "assessment", "details of discussion"}
# The shapes headings have whatever their words: a short Title-Case label and a colon before text, or a short
# Title-Case line of its own after the end of a paragraph.
LABEL_COLON = re.compile(r"^[ \t]*(?:[-*•][ \t]+)?([A-Z][A-Za-z/&'\-]*(?:[ ][A-Za-z/&'\-]+){0,4}):[ \t]+(?=\S)", re.M)
OWN_LINE_MAX = 45
# "1. Reason for review", "2) Medication changes": a number, then one to five words, no digit or
# closing punctuation after it.
NUMBERED_HEADING = re.compile(r"\d{1,2}[.)][ \t]+[A-Z][A-Za-z/&'\-]*(?:[ ][A-Za-z/&'\-]+){0,4}")


def _titleish(label):
    words = label.split()
    return 1 <= len(words) <= 5 and all(
        w[0].isupper() or w.lower() in SMALL_WORDS for w in words) and not label.rstrip().endswith((".", ",", ";"))


def configure(headings):
    """(Re)build the heading patterns from a heading list (the measurement compares lists; production uses HEADINGS)."""
    global LINE_HEADING, MID_HEADING
    # each heading is printed in Title Case or in sentence case ("Past history")
    headings = list(dict.fromkeys(list(headings) + [h[0] + h[1:].lower() for h in headings
                                                    if " " in h and not h.isupper() and h[1:].lower() != h[1:]]))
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
# A confidentiality notice in its usual wording (not any line that happens to say "confidential").
NOTICE = re.compile(r"\bif received in error\b|\bintended only for\b|\bcontains confidential\b|\bdestroy (?:it|this)\b|"
                    r"\bconfidential\b[^.\n]*\b(?:fax|report|transmission)\b|\b(?:fax|report|transmission)\b[^.\n]*\bconfidential\b", re.I)
FURNITURE = re.compile(r"\b(?:Tel|Telephone|Phone|Fax)\b[ .:]*(?:\+?\d[\d\-() ]{6,})|\bFax from:", re.I)
# A letterhead's phone line is ONLY labels and numbers ("Tel 613-555-0100  Fax 613-555-0101", "Fax from: ..."): a sentence that
# happens to contain a phone number ("Phone 416-555-0100 if the cough has not settled", "Fax 613-555-0199 the ECG to cardiology")
# is the clinician's instruction, never furniture.
PHONE_PAIR = re.compile(r"\b(?:Tel|Telephone|Phone|Fax|Mobile|Cell|Office)\b[ .:]*\+?\d[\d\-() .]{6,}", re.I)
# Words a clinic's own lines carry and a letterhead, footer or fax cover never does: such a line is never furniture, however it
# sits and however often it repeats ("Allergies: Penicillin - anaphylaxis", "Continue current medications.").
CLINICAL_LINE = re.compile(
    r"\b(?:allerg\w*|anaphyla\w*|medicat\w*|prescri\w*|doses?|dosage|\d+(?:\.\d+)?\s?(?:mg|mcg|g|ml|mmol|units?|iu|%)|"
    r"cream|ointment|tablets?|capsules?|inhaler|injection|drops|spray|patch|twice daily|once daily|daily|prn|"
    r"continue\w*|discontinu\w*|stop\w*|start\w*|restart\w*|commenc\w*|review|follow[- ]?up|refer\w*|plan|diagnos\w*|"
    r"impression|examination|observations?|results?|investigat\w*|symptoms?|complaint|history|advis\w*|admit\w*|"
    r"discharge\w*|appointment|procedure|surgery|referral|monitor\w*|ecg|x-?ray|blood|pressure|temperature|pain|cough|fever)\b",
    re.I)


# What a line that is page furniture LOOKS like: the organisation's name or address, a phone, fax, email or web address, a
# confidentiality, printed-on or page-footer line, or the running patient identity line. A line repeated at the same edge of two
# pages is dropped only when it has one of these shapes: a patient STATUS banner ("Resuscitation status: DNAR", "Isolation:
# contact precautions", "Falls risk: HIGH", "Nil by mouth", "Interpreter required: Punjabi") repeats the same way and is the
# opposite of furniture, so any other repeated line stays text (and the first occurrence of it is never lost).
#
# The WHOLE line must have the shape, never one token inside it: a status banner that happens to carry a phone number, an MRN,
# a DOB, a department or a hospital name ("Resuscitation status: DNAR - see form, MRN 4455", "Interpreter booked: Phone
# 416-555-0100", "... at Fictional General Hospital", "Confidential: do not disclose information to family") is still a banner.
ORG_WORDS = frozenset((
    "clinic", "hospital", "centre", "center", "network", "trust", "associates", "practice", "institute", "laboratory",
    "laboratories", "imaging", "pharmacy", "department", "dept", "foundation", "services", "service", "group", "surgery",
    "partners", "authority", "university", "college", "team"))
RECORD_ENDING = re.compile(r"(?:clinical|medical|health|patient) records?$", re.I)
# Words that may sit inside an organisation's name between its capitalised words.
ORG_JOINERS = frozenset(("of", "and", "the", "for", "at", "&", "-", "–", "|", "·"))
# Every shape below is a CLOSED grammar: a tail that may carry anything ("Printed 2 Dec 2026 - patient is DNAR", "Smith, John
# MRN 4455 DOB 1950-01-01 DNAR in place", "Confidential: this patient has a DNAR order") is not furniture. A bare organisation
# name is the one shape a status banner can imitate ("Isolation Precautions Team"), so it counts only beside a phone, address,
# footer or identity line of the same edge block (see `boilerplate_lines`).
_NAME_TOKEN = r"[A-Z][\w'.&/-]*:?,?"
_NUMBER_TOKEN = r"\d[\d\-().:/]*"
PRINTED_LINE = re.compile(
    rf"(?:[Pp]rinted|PRINTED)(?:\s+(?:on|by|at))?(?:\s+(?:{_NUMBER_TOKEN}|{_NAME_TOKEN}|am|pm|AM|PM|on|at|by)){{1,12}}\.?")
FAX_COVER_LINE = re.compile(
    rf"(?:fax|FAX|Fax)\s+(?:from|to|From|To|transmission|Transmission|TRANSMISSION|cover(?: sheet)?|Cover(?: [Ss]heet)?)\b:?"
    rf"(?:\s+(?:{_NAME_TOKEN}|{_NUMBER_TOKEN}|\([a-z ]{{1,30}}\)|of|and|to|from|date|page|pages|:|[|,]))*")
PAGE_LINE = re.compile(r"page \d+(?:\s+of\s+\d+)?\W*|pages?:?\s*\d+|prepared for the (?:ordering|referring|requesting|treating) "
                       r"(?:provider|physician|clinician|doctor)\b(?:;\s*images on request)?\.?|(?:FAKE[\w ]*,\s*)?page footer\.?", re.I)
_LABEL = r"(?:DOB|MRN|HCN|OHIP|PHN|NHS(?: number| no\.?)?|health card|accession|[A-Z]{2,6} file|file|patient id|sex|gender|age|date of birth)"
IDENTITY_LINE = re.compile(
    rf"(?:FAKE-)?[A-Z][\w'-]+,\s+[A-Z][\w'-]+(?:\s+[A-Z][\w'-]+)?(?:(?:\s+|\s*[|-]\s*|\s*,\s*)(?i:{_LABEL})\W{{0,3}}[\w/.-]+)+"
    r"(?:\s+(?i:report|consultation|letter|summary|discharge|clinic|note|notes|referral|results?|imaging|ct|mri|us|ultrasound|"
    r"x-?ray|ecg|ekg|holter|echo|echocardiogram|abdomen|pelvis|chest|head|neck|spine|brain|and|of|the|pathology|lab|labs|"
    r"radiology|operative|progress|consult|visit|encounter|medication|medications|list|record|records|history))*")
ADDRESS_LINE = re.compile(
    r"\d{1,5}\s+(?:[A-Z][\w'.-]*\s+){1,3}(?i:street|st\.?|road|rd\.?|avenue|ave\.?|drive|boulevard|blvd|lane|way)\.?"
    r"(?:,?\s*(?i:suite|unit|apt|floor|room)\s*\w{1,6}|,\s*[A-Z][\w .]{0,30}|\s+[A-Z]{2}|\s+[A-Z]\d[A-Z]\s?\d[A-Z]\d)*")
CONFIDENTIAL_NOTICE = re.compile(
    r"confidential(?:ity notice)?:?\s*-?\s*(?:for (?:the )?(?:named patient'?s? care team|care team|ordering provider|addressee(?: only)?|"
    r"named recipient(?: only)?|treating team|intended recipient(?: only)?)|(?:patient|health|medical) information|fax)\.?", re.I)
WEB_OR_EMAIL_LINE = re.compile(r"(?:https?://|www\.)\S+|\S+@\S+\.\S+")


SEGMENT_SPLIT = re.compile(r"\s+[|\-–·]\s+|\s{2,}")


def is_org_name(line):
    """A capitalised organisation name: up to ten capitalised words (and joiners such as "of", "and", "-") that end in an
    organisation word ("Fictionville Family Clinic", "Fictional Valley Hospital - Clinical Record")."""
    tokens = re.findall(r"[^\s,]+", line.strip())
    if not 1 < len(tokens) <= 10 or not all(t[:1].isupper() or t.lower() in ORG_JOINERS for t in tokens):
        return False
    return tokens[-1].strip(".").lower() in ORG_WORDS or bool(RECORD_ENDING.search(" ".join(tokens)))


def is_furniture_shape(text, org=False):
    """Whether the WHOLE line is shaped like page furniture: a phone/fax line, an address, a fax cover, printed-on or
    page-footer line, a running identity line (``Surname, Given`` and labelled ids, dates), a short list of confidentiality
    notices, a web or email address, or a letterhead line made only of such parts (and organisation names) set apart by ``|``,
    `` - `` or a double space ("Fictional Valley Health Network  |  Tel 613-555-0100  |  Fax 613-555-0101"). A bare
    organisation name counts only with ``org=True`` (the caller found it beside another furniture line). Anything else is not,
    however many tokens of those shapes it carries."""
    line = text.strip()
    if _single_furniture_shape(line):
        return True
    if org and is_org_name(line):
        return True
    parts = [p.strip() for p in SEGMENT_SPLIT.split(line) if p.strip()]
    if len(parts) < 2:
        return False
    plain = [_single_furniture_shape(p) or bool(CONFIDENTIAL_NOTICE.fullmatch(p)) or bool(CONFIDENTIAL_PHRASE.fullmatch(p)) for p in parts]
    return all(p or is_org_name(part) for p, part in zip(plain, parts)) and any(plain)


CONFIDENTIAL_PHRASE = re.compile(r"confidential(?: (?:patient|health))? information\.?", re.I)


def _single_furniture_shape(line):
    if not line:
        return False
    return bool(is_phone_line(line) or WEB_OR_EMAIL_LINE.fullmatch(line) or PRINTED_LINE.fullmatch(line)
                or FAX_COVER_LINE.fullmatch(line) or PAGE_LINE.fullmatch(line) or IDENTITY_LINE.fullmatch(line)
                or ADDRESS_LINE.fullmatch(line) or CONFIDENTIAL_NOTICE.fullmatch(line))


def is_phone_line(text):
    """Whether the line is nothing but phone, fax and similar labels with numbers (and the separators between them)."""
    if re.match(r"\s*Fax from:", text, re.I):
        return True
    if not PHONE_PAIR.search(text):
        return False
    rest = PHONE_PAIR.sub(" ", text)
    rest = re.sub(r"\S+@\S+|(?:https?://|www\.)\S+", " ", rest)
    return not re.sub(r"[\s|·•,;/:\-]+", "", rest)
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
    all_lines = source.split("\n")
    widest_line = max((len(line) for line in all_lines), default=0)
    for match in LINE_HEADING.finditer(source):
        # Words that are also ordinary sentence starts ("Plan A was to ...", "Today the patient ...", "Summary of ...") only open a
        # section after a line that ends a sentence, or a short line: a wrapped sentence must not be cut before them.
        word = match.group(0).strip(" \t-*•").split(":")[0].strip()
        if word.lower() in AMBIGUOUS_HEADINGS:
            index = source.count("\n", 0, match.start())
            previous = all_lines[index - 1].strip() if index else ""
            if previous and len(previous) >= 0.8 * widest_line and previous[-1] not in ".?!)];:" \
                    and not PAGE_OF.fullmatch(previous) and not PAGE_MARKER.fullmatch(previous):
                continue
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
            # A label that begins a line by the luck of the wrap follows a line that stops mid-sentence at the full
            # width; a heading follows a line that ends a sentence, or the short last line of the paragraph before it.
            index = source.count("\n", 0, match.start())
            previous = lines[index - 1].strip() if index else ""
            if not previous or len(previous) < 0.8 * widest or previous[-1] in ".?!)]" or PAGE_OF.fullmatch(previous) \
                    or PAGE_MARKER.fullmatch(previous):
                found.add(match.start())
        # A short line of its own with text after it is a heading when it has a heading's shape: ALL CAPS, or ending
        # in a colon (any wording), wherever it sits; or Title Case / a short sentence-case phrase with no digits and no
        # closing punctuation, after a line that ends a paragraph (a full stop, or a short last line, or a page line).
        # A cut only splits a passage; a heading left uncut only merges two: the weak shapes need the stronger context.
        for index in range(1, len(lines) - 1):
            line = lines[index].strip()
            if not line or len(line) > OWN_LINE_MAX or len(lines[index + 1].strip()) == 0:
                continue
            label = line.rstrip(":").strip()
            words = label.split()
            letters = [c for c in label if c.isalpha()]
            strong = (len(letters) >= 4 and label.upper() == label and 1 <= len(words) <= 6
                      and not any(c.isdigit() for c in label)) \
                or (line.endswith(":") and 1 <= len(words) <= 6 and label[:1].isupper())
            previous = lines[index - 1].strip()
            ends_paragraph = bool(previous) and (previous[-1] in ".:?!)]" or len(previous) < 0.8 * widest
                                                 or bool(PAGE_OF.fullmatch(previous)) or bool(PAGE_MARKER.fullmatch(previous)))
            weak = (_titleish(label) or (label[:1].isupper() and 2 <= len(words) <= 4 and not any(c.isdigit() for c in label)
                                         and not label.endswith((".", ",", ";", "-")))) and ends_paragraph
            if strong or weak:
                found.add(starts[index])
        # Numbered headings ("1. Reason for review"), which only count as a run of three or more of the same shape:
        # one numbered line alone is a list item of a plan, and a plan must stay one passage.
        numbered = [i for i in range(1, len(lines) - 1) if NUMBERED_HEADING.fullmatch(lines[i].strip())
                    and lines[i + 1].strip()]
        if len(numbered) >= 3:
            found.update(starts[i] for i in numbered)
    return sorted(offset for offset in found if 0 < offset < len(source))


NOTICE_SEGMENT_SPLIT = re.compile(r"(?<=[.:;!?])\s+")
# The words the rest of a confidentiality notice is made of ("this report is for the named patient's care team", "please
# notify the sender"). A clause with none of them ("Resuscitation status DNAR.") is not part of the notice.
NOTICE_WORDING = re.compile(
    r"\b(?:recipients?|addressee|care team|treating team|sender|notify|destroy|delete|intended|in error|privileged|"
    r"disclos\w*|prohibited|copying|distribut\w*|disseminat\w*|unauthori[sz]ed|confidential\w*)\b", re.I)


def is_notice_line(text):
    """Whether the whole line is a confidentiality notice. The line must carry the notice wording (``NOTICE``) AND every
    sentence or clause of it must be notice wording: "Confidential report: Resuscitation status DNAR." names the notice
    but its tail is clinical, so the line stays text and the DNAR reaches the summary."""
    if not NOTICE.search(text):
        return False
    return all(NOTICE.search(part) or NOTICE_WORDING.search(part) for part in NOTICE_SEGMENT_SPLIT.split(text.strip()) if part)


def boilerplate_lines(source):
    """The stripped lines the model is never offered because they are page furniture. THE RULE IS TO DROP LESS: a line is
    furniture only if it is (1) a page marker or a ``Page n of m`` line, (2) a phone or fax line (a number after Tel,
    Phone or Fax, or "Fax from:") in the first five lines or the last four lines of its page, (3) a confidentiality
    notice in its usual wording ("if received in error", "intended only for", "contains confidential"), or (4) a line
    that appears on two or more DIFFERENT pages. Anything else stays text, whatever it looks like and wherever it sits:
    a clinic's name on a one-page note stays a (harmless) passage, and a clinical line above a fax number is kept.
    Missing a furniture line only adds a passage; dropping a clinical line loses content. Empty for text that is not
    a PDF's."""
    if not is_pdf_text(source):
        return set()
    lines = source.split("\n")
    found = set()
    pages, page = [], []
    for line in lines:
        if PAGE_MARKER.fullmatch(line.strip()) and page:
            pages.append(page)
            page = []
        page.append(line)
    pages.append(page)
    top_seen, bottom_seen = {}, {}
    for page in pages:
        body = [(i, l.strip()) for i, l in enumerate(page) if l.strip()]
        # The page marker is the first body line of every page but the first; it is not counted in the edge.
        content = [(i, t) for i, t in body if not PAGE_MARKER.fullmatch(t) and not PAGE_OF.fullmatch(t)]
        edge = {i for i, _ in body[:6]} | {i for i, _ in body[-4:]}
        for i, text in body:
            if PAGE_MARKER.fullmatch(text) or PAGE_OF.fullmatch(text):
                found.add(text)
            elif CLINICAL_LINE.search(text):
                continue  # a clinical line is never furniture, whatever its shape (rules 2 to 4 below)
            elif i in edge and len(text) <= MAX_REPEATED_LINE and is_phone_line(text):
                found.add(text)
            elif len(text) <= MAX_REPEATED_LINE and is_notice_line(text):
                found.add(text)
        # Rule 4: the same line in the SAME edge position (top or bottom of the page) on two or more pages is the letterhead or
        # the running footer. The same line in the middle of two pages is the text's own repetition ("Continue current medications.").
        texts = [t for _, t in content]
        for seen, window in ((top_seen, range(0, min(6, len(texts)))), (bottom_seen, range(max(len(texts) - 4, 0), len(texts)))):
            for position in window:
                text = texts[position]
                # An organisation's name alone could be a status banner in Title Case ("Isolation Precautions Team"): it is
                # furniture only beside a phone, address, footer or identity line (within two lines, same edge).
                beside = any(0 <= j < len(texts) and j != position and is_furniture_shape(texts[j])
                             for j in range(position - 2, position + 3))
                count, anchored = seen.get(text, (0, False))
                seen[text] = (count + 1 if position == min(p for p in window if texts[p] == text) else count, anchored or beside)
    if len(pages) >= 2:
        for seen in (top_seen, bottom_seen):
            found.update(text for text, (n, anchored) in seen.items()
                         if n >= 2 and 8 <= len(text) <= MAX_REPEATED_LINE and not CLINICAL_LINE.search(text)
                         and is_furniture_shape(text, org=anchored))
    return found


def begins_with_heading(passage):
    """Whether a passage's first line has a heading's shape (a listed heading, a label and a colon, ALL CAPS, a numbered
    heading, or a short line ending in a colon). The page-break continuation rule never joins such a passage to the one
    before it: a new section on the next page is a new section."""
    first = passage.strip().split("\n", 1)[0].strip()
    if not first:
        return False
    return bool(LINE_HEADING.match(first) or MID_HEADING.match(first) or LABEL_COLON.match(first)
                or NUMBERED_HEADING.fullmatch(first)
                or (len(first) <= OWN_LINE_MAX and (first.endswith(":") or (first.upper() == first and len(first) >= 4))))


SENTENCE_END = re.compile(r"[.!?;)\]]\s*$")


def is_page_break_continuation(previous, passage):
    """Whether ``passage`` (the first text after a page break's furniture) continues ``previous`` (the last text before
    it): ``previous`` stops without a sentence end (or at a colon, the start of a list) and ``passage`` is not a new
    section. Used to keep one retention group across the break; the text itself is never rewritten."""
    before, after = previous.rstrip(), passage.lstrip()
    if not before or not after or begins_with_heading(after):
        return False
    return not SENTENCE_END.search(before) or before.endswith(":") or after[:1].islower()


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
