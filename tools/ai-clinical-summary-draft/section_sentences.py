# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""The details a paraphrase compressed come back as the document's own sentences.

A summary keeps the problem and drops the details a reader acts on: a dose, a "must cease ibuprofen 48 hours before
surgery", a referral, "Power 5/5 bilaterally", "GCS 13/15 (E4, V4, M5)". On development notes the model had cited the
passage in 161 of the 165 key facts that every run of the baseline lost. After the draft is approved, this module adds,
for every sentence of a passage the host did not copy whole that no ONE point already carries (every number and 75 %
of its content words), a point that is that sentence word for word, citing its passage. Which sentences are wanted:

* ``critical``: a sentence that matches the pattern of what a clinician acts on (a dose, a plan or follow-up verb, a
  diagnosis or procedure word), in any passage. The default; about 3 % more words.
* ``headings``: every sentence of the passages whose heading matches (the examination sections, say). Off by default;
  about 13 % more words for the examination.

Same rules as ``pertinent_negatives``: no model, nothing the model wrote is touched, nothing is removed, the review
never sees the added lines (it runs after approval), counts only are returned for the log. It decides from the source
note and the model's points only (word overlap, headings, the patterns above), never from any list of facts. The
critical pattern is generic clinical words chosen while reading development notes; whether it generalises is what the
held-back notes (M8) are for.
"""
import re

import pertinent_negatives as negatives

EXAM = re.compile(r"examination|^\W*exam\b|^\W*o/e\b", re.I)
# A sentence a clinician acts on: a dose, a plan or follow-up verb, a diagnosis or procedure word.
CRITICAL = re.compile(
    r"\b(?:\d+(?:\.\d+)?\s?(?:mg|mcg|g|ml|units?|iu|tablets?|puffs?)\b|must|should|needs? to|will be|to be|plan(?:ned)?|"
    r"anticipat\w*|expect\w*|refer\w*|follow[- ]?up|review|cease|stop\w*|start\w*|continue\w*|commence\w*|restart\w*|"
    r"discharge\w*|admit\w*|advis\w*|safety[- ]?net\w*|return if|seek|urgent\w*|allerg\w*|diagnos\w*|impression|"
    r"procedure|surgery|operation|osteoarthritis|oa)\b", re.I)
SHARE = 0.75
# The product setting for whole sections: None adds only the critical sentences (about +3 % words); ``EXAM`` also
# adds the examination sections' uncarried sentences (about +13 % in all). A deployment (or an evaluation run) sets
# it before the first summary; it is never read from a request or a note.
HEADINGS = None
NUMBER = re.compile(r"\d+(?:[.,]\d+)?")


def profile(text):
    """What a block of text offers a sentence: its content words (first five letters) and its numbers."""
    return negatives.stems(text), {n.replace(',', '.') for n in NUMBER.findall(text)}


def carried(sentence, carriers):
    """Whether ONE point (or copied passage) carries every number of the sentence and 75 % of its content words.
    A sentence with neither words nor numbers has nothing to carry."""
    own, numbers = profile(sentence)
    if not own and not numbers:
        return True
    return any(numbers <= has_numbers and (not own or len(own & has) / len(own) >= SHARE)
               for has, has_numbers in carriers)


def add(draft, context, protected=(), headings=None, critical=CRITICAL):
    """``(draft with the uncarried sentences added, counts)``. ``draft`` is not changed. ``headings`` and
    ``critical`` are compiled patterns (or None) choosing the wanted sentences; both None adds nothing."""
    wrapped = bool(context.get('pdf'))   # a PDF's text: sentences run across the page's line wraps
    carriers = [profile(p['text']) for p in draft['points']]
    carriers.extend(profile(context['passages'][ref]) for ref in protected)
    points = [dict(p, evidence_ids=list(p['evidence_ids'])) for p in draft['points']]
    sentences = added = 0
    # The host refuses a summary with two equal points: an equal text (by its own key) is added once, the first.
    seen = {negatives.point_key(p['text']) for p in points}
    for ref, passage in context['passages'].items():
        # A signature block is the sender's sign-off, never mined (``pertinent_negatives.signature_block``).
        if ref in protected or negatives.signature_block(passage):
            continue
        whole = headings is not None and headings.search(passage.split('\n', 1)[0])
        # A sentence naming a relative or another person ("his mother should stop aspirin") is not the patient's plan.
        lost = [s for s in negatives.sentences(passage, wrapped)
                if len(s) <= negatives.MAX_TEXT and (whole or (critical is not None and critical.search(s)))
                and not carried(s, carriers) and not negatives.names_another_person(s)]
        sentences += len(lost)
        # Each added text is an exact piece of the passage (neighbouring sentences keep the separator the note has).
        for text in negatives.unseen(negatives.exact_groups(lost, passage), seen):
            points.append({'text': text, 'evidence_ids': [ref]})
            added += 1
    if not added:
        return {'points': points}, {}
    points.sort(key=lambda p: min(int(ref) for ref in p['evidence_ids']))
    return {'points': points}, {'section-sentences': sentences, 'section-sentence-points': added}
