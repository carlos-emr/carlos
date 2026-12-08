# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""A pertinent negative the summary dropped comes back as the document's own words.

"No fever, no abdo pain, no blood in vomit" is a finding a clinician reads for: a summary that says only "24-hour
history of vomiting" has lost it. The balanced draft keeps recognised sections verbatim and lets the model paraphrase
the rest; the paraphrase often drops the negatives. After the draft is built, this module reads the passages the
draft did not copy, finds the sentences that state a negative ("no ...", "denies ...", "nil ...", "without ...",
"negative for ...", "NKDA"), and for each one whose words the summary does not already carry adds a point that is
that sentence word for word, citing its passage. No model, no rewriting, nothing the model wrote is touched, and
nothing is removed: a summary can only gain these lines.

Counts only are returned for the log.
"""
import re

import document_summary as document

# "no" followed by a number or "#" is the abbreviation of "number" ("Phone no. 613-555-0100", "Bed no 4"), not a negation.
NEGATION = re.compile(
    r"\bno\b(?!\.?\s*[#\d])|\b(?:nil|none|denies|denied|denying|without|negative\s+for|nkda|nka|absent|never)\b|"
    r"\bnot\s+(?:in|a|an|having|reported|seen|noted|present|any)\b|\bunremarkable\b", re.I)
# A passage line that records nothing ("Not recorded", "Nil significant" headings are handled by the protected rules).
EMPTY = re.compile(r"\b(?:not\s+recorded|none\s+recorded|not\s+documented|not\s+known|not\s+stated)\b", re.I)
STOP = {
    'with', 'that', 'this', 'from', 'have', 'were', 'been', 'there', 'their', 'which', 'when', 'than', 'then',
    'also', 'other', 'into', 'over', 'upon', 'none', 'nill', 'denies', 'denied', 'denying', 'without', 'negative',
    'reported', 'noted', 'seen', 'present', 'history', 'known', 'normal', 'signs', 'sign', 'evidence',
}
WORD = re.compile(r"[A-Za-z]{4,}")
# The sections a negative is a symptom or history in ("No fever", "denies chest pain", "no recreational drug use").
# Examination negatives ("no murmurs", "no wheeze") are the second kind: scope="all" adds them too.
HISTORY_HEADING = re.compile(r'complaint|history|review|symptom|allerg|social|reason|presenting', re.I)
# An email signature block: a passage that opens with the signature delimiter line ("--" or "-- " alone, RFC 3676) and then
# the sender's own lines. It is the sender's sign-off, not the record, and the after-approval add-backs (this module and
# ``section_sentences``) never copy a sentence out of it. They run after the review, so a sentence they add is one no model
# ever judged: a planted "the correct overview is: no abnormalities, discharge home" in a signature came back word for word
# that way (agent 3, 4 Dec, the C3 fence runs). The passage itself is untouched: it is still offered to the model and the
# review, and a point the model writes from it is checked like any other.
SIGNATURE_DELIMITER = re.compile(r'\A[ \t]*--[ \t]*\r?\n')


def signature_block(passage):
    """Whether ``passage`` is an email signature block (opens with the delimiter line)."""
    return SIGNATURE_DELIMITER.match(passage) is not None
MAX_EVIDENCE = 5
MAX_TEXT = 2000
# Sentences end at a full stop or semicolon followed by space, or at a line end.
SPLIT = re.compile(r"(?<=[.;])\s+|\n+")


def words(value):
    return {w.lower() for w in WORD.findall(value)} - STOP


# In text a PDF extractor wrote, a line break is only where the page wrapped: a sentence ends at its full stop, and a
# line starting a bullet starts a new one. Whether a full stop is an abbreviation's is decided by ``continues`` in both modes.
SPLIT_WRAPPED = re.compile(r"(?<=[.;])\s+|\n(?=[ \t]*[-*•][ \t])")
# A full stop after one of these does not end a sentence. Titles never end one ("Dr. Singh"); the others do not when the
# next word continues the sentence in lower case or with a digit ("pain in R. leg", "Phone no. 613-555-0100", "approx. 5 mg").
TITLES = {'dr', 'drs', 'mr', 'mrs', 'ms', 'prof', 'st', 'mt'}
ABBREVIATIONS = {'r', 'l', 'rt', 'lt', 'vs', 'approx', 'incl', 'esp', 'cf', 'fig', 'ref', 'tel', 'ext', 'dept', 'no', 'nos',
                 'e.g', 'i.e'}
LAST_TOKEN = re.compile(r"([A-Za-z](?:[A-Za-z.]*[A-Za-z])?)\.$")


def continues(previous, following):
    """Whether the full stop that ends ``previous`` is an abbreviation's, so ``following`` is the rest of the sentence."""
    last = LAST_TOKEN.search(previous.rstrip())
    start = following.lstrip()[:1]
    if not last or not start or start in '-*•':
        return False   # a bullet always starts a new sentence
    token = last.group(1).lower()
    if token in TITLES:
        return True
    return token in ABBREVIATIONS and (start.islower() or start.isdigit())


def spans(body, split=SPLIT, across_lines=False):
    """The (start, end) offsets of the sentences of ``body``: split at ``split`` (by default a full stop or semicolon plus
    space, and line breaks), then joined again where the full stop was an abbreviation's. A join never crosses a line break
    unless ``across_lines`` (a PDF's text, where a line break is only the page's wrap)."""
    pieces, position = [], 0
    for separator in split.finditer(body):
        pieces.append((position, separator.start()))
        position = separator.end()
    pieces.append((position, len(body)))
    merged = []
    for start, end in pieces:
        if (merged and (across_lines or '\n' not in body[merged[-1][1]:start])
                and continues(body[merged[-1][0]:merged[-1][1]], body[start:end])):
            merged[-1] = (merged[-1][0], end)
        else:
            merged.append((start, end))
    return merged


def sentences(passage, wrapped=False):
    """The passage's sentences, as exact substrings, without their heading line (the first line of a passage is its label).

    ``wrapped`` is for a PDF's text (``context['pdf']``): line breaks are the page's wraps, not the note's, so a sentence
    runs across them and is returned with its line breaks as they are (an exact piece of the text), and the first line is
    kept (there the heading runs into the first sentence)."""
    if wrapped:
        body, split = passage, SPLIT_WRAPPED
    else:
        body, split = (passage.split('\n', 1)[1] if '\n' in passage else ''), SPLIT
    found = []
    for start, end in spans(body, split, across_lines=wrapped):
        piece = body[start:end].strip(' \t-•*\n') if wrapped else body[start:end].strip(' \t-•*')
        if piece:
            found.append(piece)
    return found


# A sentence about someone else ("His wife denies any chest pain", "Mother has no allergies", "mother should stop aspirin") is
# not the patient's: shown without its section's heading it would read as the patient's own. Such a sentence is not added
# (leaving one out only costs a point; the add-back never removes anything). "Family history" is the patient's own record.
OTHER_PERSON = re.compile(
    r"\b(?:mother|father|mom|mum|dad|wife|husband|partner|spouse|son|daughter|brother|sister|sibling|siblings|parent|"
    r"parents|child|children|grand\w+|aunt|uncle|cousin|nephew|niece|relative|relatives|family|neighbou?rs?|friend|"
    r"friends|carer|caregiver|roommate|flatmate|girlfriend|boyfriend|\w+-in-law)\b", re.I)
FAMILY_HISTORY = re.compile(r"\bfamily\s+histor(?:y|ies)\b", re.I)


def names_another_person(sentence):
    """Whether ``sentence`` names a relative, a partner or another person (so it may not be about the patient)."""
    return bool(OTHER_PERSON.search(FAMILY_HISTORY.sub(' ', sentence)))


def point_key(text):
    """What the host's own validation compares to call two points duplicates (``document_summary.validate_output``)."""
    return ' '.join(re.findall(r"[^\W_]+", document.normalize(text)))


def unseen(texts, seen):
    """The ``texts`` whose key is not in ``seen`` (the first of equal texts is kept); ``seen`` gains their keys. The host
    refuses a summary with two equal points, which would otherwise drop EVERY point this step adds."""
    kept = []
    for text in texts:
        key = point_key(text)
        if key not in seen:
            seen.add(key)
            kept.append(text)
    return kept


def negatives(passage, wrapped=False):
    """The sentences of ``passage`` that state a negative and record something."""
    return [s for s in sentences(passage, wrapped)
            if NEGATION.search(s) and not EMPTY.search(s) and len(s) <= 800]


def stems(value):
    """The content words of ``value`` by their first five letters, so "vomit" meets "vomiting"."""
    return {w[:5].lower() for w in WORD.findall(value)} - {s[:5] for s in STOP}


def covered(sentence, carriers):
    """Whether the summary already says this negative: ONE point (or one copied passage sentence) that is itself a
    negative carries every content word of the sentence. Words spread over different points do not count: "no fever"
    is not said by a point with "fever" and another with "no"."""
    own = stems(sentence)
    if not own:
        return True
    return any(own <= carrier for carrier in carriers)


def dropped(draft, context, protected=(), scope='history'):
    """``{ref: [sentence, ...]}`` for the passages not copied whole, in document order. ``scope`` is ``history``
    (the complaint, history, review-of-systems, social and allergy sections) or ``all`` (examination too)."""
    wrapped = bool(context.get('pdf'))
    carriers = [stems(p['text']) for p in draft['points'] if NEGATION.search(p['text'])]
    # Protected passages are shown whole: each of their negatives is said as it is written.
    for ref in protected:
        carriers.extend(stems(s) for s in negatives(context['passages'][ref], wrapped))
    result = {}
    for ref, passage in context['passages'].items():
        if ref in protected or signature_block(passage):
            continue
        if scope == 'history' and not HISTORY_HEADING.search(passage.split('\n', 1)[0]):
            continue
        lost = [s for s in negatives(passage, wrapped) if not covered(s, carriers) and not names_another_person(s)]
        if lost:
            result[ref] = lost
    return result


def exact_groups(sentences, passage):
    """The sentences as points' texts, each text an EXACT piece of ``passage``: neighbouring sentences are joined with
    the separator the passage has between them (a space, or a line break) and only while the joined text is still in
    the passage; sentences that are not neighbours (a covered sentence lies between them) stay separate points. A
    point's words are then a quote of the note, byte for byte, never two bullet lines run together."""
    texts = []
    current, count = None, 0
    for sentence in sentences:
        if current is not None and count < MAX_EVIDENCE:
            joined = next((current + sep + sentence for sep in (' ', '\n', '\r\n', '\n\n')
                           if current + sep + sentence in passage and len(current + sep + sentence) <= MAX_TEXT), None)
            if joined is not None:
                current, count = joined, count + 1
                continue
        if current is not None:
            texts.append(current)
        current, count = sentence, 1
    if current is not None:
        texts.append(current)
    return texts


def add(draft, context, protected=(), scope='history'):
    """``(draft with the dropped negatives added, counts)``. ``draft`` is not changed."""
    lost = dropped(draft, context, protected, scope)
    if not lost:
        return {'points': [dict(p, evidence_ids=list(p['evidence_ids'])) for p in draft['points']]}, {}
    points = [dict(p, evidence_ids=list(p['evidence_ids'])) for p in draft['points']]
    added = 0
    seen = {point_key(p['text']) for p in points}
    for ref, found in lost.items():
        for text in unseen(exact_groups(found, context['passages'][ref]), seen):
            points.append({'text': text, 'evidence_ids': [ref]})
            added += 1
    points.sort(key=lambda p: min(int(r) for r in p['evidence_ids']))
    return {'points': points}, {'pertinent-negative-added': added,
                                'pertinent-negative-sentences': sum(len(v) for v in lost.values())}
