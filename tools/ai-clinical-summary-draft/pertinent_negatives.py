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

NEGATION = re.compile(
    r"\b(?:no|nil|none|denies|denied|denying|without|negative\s+for|nkda|nka|absent|never)\b|\bnot\s+(?:in|a|an|"
    r"having|reported|seen|noted|present|any)\b|\bunremarkable\b", re.I)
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
MAX_EVIDENCE = 5
MAX_TEXT = 2000
# Sentences end at a full stop or semicolon followed by space, or at a line end.
SPLIT = re.compile(r"(?<=[.;])\s+|\n+")


def words(value):
    return {w.lower() for w in WORD.findall(value)} - STOP


# In text a PDF extractor wrote, a line break is only where the page wrapped: a sentence ends at its full stop, and a
# line starting a bullet starts a new one.
# (a full stop after a title or an abbreviation - "Dr." "Mrs." "St." "approx." - does not end a sentence)
SPLIT_WRAPPED = re.compile(
    r"(?<=[.;])(?<!\bDr\.)(?<!\bMr\.)(?<!\bMs\.)(?<!\bMrs\.)(?<!\bSt\.)(?<!\bapprox\.)(?<!\bvs\.)\s+|\n(?=[ \t]*[-*•][ \t])")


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
    for piece in split.split(body):
        piece = piece.strip(' \t-•*\n') if wrapped else piece.strip(' \t-•*')
        if piece:
            found.append(piece)
    return found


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
        if ref in protected:
            continue
        if scope == 'history' and not HISTORY_HEADING.search(passage.split('\n', 1)[0]):
            continue
        lost = [s for s in negatives(passage, wrapped) if not covered(s, carriers)]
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
    for ref, found in lost.items():
        for text in exact_groups(found, context['passages'][ref]):
            points.append({'text': text, 'evidence_ids': [ref]})
            added += 1
    points.sort(key=lambda p: min(int(r) for r in p['evidence_ids']))
    return {'points': points}, {'pertinent-negative-added': added,
                                'pertinent-negative-sentences': sum(len(v) for v in lost.values())}
