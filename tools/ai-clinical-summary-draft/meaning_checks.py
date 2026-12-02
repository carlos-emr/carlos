# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""Three code checks for the meaning faults the review model misses most (measured on injected faults).

The real 35B reviewer reported an injected fault in 75% of flipped negations ("no chest pain" written as "chest
pain") and 79% of statements attributed to another person ("the patient's father..."), against 96 to 100% for the
other fault types (for-ben/carlos-reviewer-catch-rate-20261202.md). Each check below is exact and mechanical, in the
style of the host's existing label checks; it only ever asks the model for a repair or refuses, it never writes:

* ``negation_flips``: the cited passages state a finding only as a negative ("no chest pain", "denies fever or
  cough") and the point mentions it with no negation near it;
* ``added_people``: the point names a person (father, son, carer ...) that its cited passages never mention;
* ``added_sides``: the point says left or right where its cited passages do not.

Each returns a list of short descriptions; ``issues`` turns them into host issue texts. The wording says the point
"contradicts" or "introduces" something on purpose: ``review_repair`` reads that as a statement about the draft, never as an
omission, so these issues are never repaired by showing the passage.
"""
import re

STEM = 5
WORD = re.compile(r"[A-Za-z]+")
NEGATORS = {'no', 'nil', 'none', 'denies', 'denied', 'denying', 'without', 'nkda', 'nka', 'absent', 'never', 'not',
            'nor', 'negative', 'negatives', 'free', 'deny', 'excluded', 'nothing', 'absence', 'unlikely'}
# Words that negate what stands BEFORE them in the clause ("wheeze absent", "fever not present", "PE ruled out").
POST_NEGATORS = {'absent', 'negative', 'nil', 'excluded'}
NOT_FOLLOWERS = {'present', 'seen', 'heard', 'noted', 'detected', 'found', 'elicited', 'identified', 'evident'}
FILLER = {'ruled', 'with', 'that', 'this', 'from', 'have', 'were', 'been', 'there', 'their', 'which', 'when', 'than', 'then',
          'also', 'other', 'into', 'over', 'upon', 'history', 'known', 'evidence', 'signs', 'sign', 'any', 'and',
          'for', 'the', 'was', 'has', 'had', 'are', 'but', 'her', 'his', 'she', 'its', 'reported', 'noted', 'seen',
          'present', 'normal', 'recent', 'current', 'previous', 'patient', 'some', 'associations', 'association',
          'associated', 'radiation', 'radiates', 'timing', 'severity', 'character', 'onset', 'site'}
PEOPLE = ('father', 'mother', 'son', 'daughter', 'wife', 'husband', 'spouse', 'partner', 'brother', 'sister',
          'carer', 'relative', 'friend', 'neighbour', 'grandson', 'granddaughter', 'nephew', 'niece')
SIDE = re.compile(r"\b(left|right)\b", re.I)
CLAUSE_SPLIT = re.compile(r"[.;:\n,()\u2022]+|\s[-\u2013\u2014]\s")
LIST_SPLIT = re.compile(r"\b(?:or|and|nor)\b", re.I)
# Words that say, in the point's own wording, that a finding is absent or normal ("abnormalities are unremarkable",
# "has ceased regular exercise"). They cover a mention in the point but are not negators of the note's text.
COVERING = {'unremarkable', 'ceased', 'stopped', 'discontinued', 'unable', 'cannot', 'neither', 'lacks', 'lack', 'lacking'}
# After the mention only ("the left ear and regions are normal"): before it, "normal" says nothing about the finding.
COVERING_AFTER = {'normal', 'clear', 'intact'}
# How many words around a mention may hold the negator that covers it.
AFTER = 40
SENTENCE_SPLIT = re.compile(r"[.;:\n]+")


def _read(text, wrapped=False):
    """The text as the page meant it. In a PDF's extracted text (``wrapped``) a line break is only where the page wrapped
    ("no\nfever") and a hyphen at a line end splits a word ("neuro-\nlogical"): both are joined before anything is read."""
    if wrapped:
        text = re.sub(r"(\w)-\n(\w)", r"\1\2", text)
        text = re.sub(r"(?<!\n)\n(?!\n)", " ", text)
    return text


def _stem(word):
    """The word's first five letters, with a plural "s" dropped first ("drugs" and "drug" meet)."""
    word = word.lower()
    if len(word) > 4 and word.endswith('s') and not word.endswith('ss'):
        word = word[:-1]
    return word[:STEM]


def _content(words):
    return [_stem(w) for w in words if len(w) >= 4 and w.lower() not in FILLER and w.lower() not in NEGATORS]


def negated_phrases(passages, wrapped=False, elsewhere=()):
    """The stem sets of what the passage(s) record only as negative: "no chest pain" gives {chest, pain}, "denies fever
    or cough" gives {fever} and {cough}. A finding stated positively anywhere in them is not returned. ``passages`` is
    one text or a list; each one's first line is its heading, which is not a finding."""
    negated, positive, heading_stems = [], set(), set()
    elsewhere_positive = []
    clauses = []
    for passage in ([passages] if isinstance(passages, str) else passages):
        heading, _, body = passage.partition('\n')
        heading_stems.update(_content(WORD.findall(heading)))
        clauses.extend(CLAUSE_SPLIT.split(_read(body if body else passage, wrapped)))
    # What the note states positively in passages the point does not cite counts too: a finding stated both ways in the
    # note is not a flip (the point may be citing the wrong passage for a true statement).
    for passage in elsewhere:
        for clause in CLAUSE_SPLIT.split(_read(passage.partition('\n')[2] or passage, wrapped)):
            words = WORD.findall(clause)
            lowered = [w.lower() for w in words]
            if words and not any(w in NEGATORS or w in POST_NEGATORS for w in lowered):
                elsewhere_positive.append(frozenset(_content(words)))
    for clause in clauses:
        words = WORD.findall(clause)
        if not words:
            continue
        lowered = [w.lower() for w in words]
        head = next((i for i, w in enumerate(lowered[:3]) if w in NEGATORS), None)
        # "wheeze absent", "fever not present", "embolism ruled out": the negator FOLLOWS what it negates.
        tail = next((i for i, w in enumerate(lowered) if i > 0 and (
            w in POST_NEGATORS or w == 'ruled'
            or (w == 'not' and i + 1 < len(lowered) and lowered[i + 1] in NOT_FOLLOWERS))), None)
        if tail is not None:
            parts = LIST_SPLIT.split(' '.join(words[:tail]))
        elif head is not None:
            parts = LIST_SPLIT.split(' '.join(words[head + 1:]))
        else:
            positive.update(_content(words))
            continue
        for part in parts:
            stems = frozenset(_content(WORD.findall(part)))
            if stems:
                negated.append(stems)
    return [phrase for phrase in negated
            if not any(stem in positive or stem in heading_stems for stem in phrase)
            and not any(phrase <= clause for clause in elsewhere_positive)]


# Words that start a new, positive clause after a negated list ("denies cough and HAS fever", "no wheeze, fever FOR two days"):
# a negator before them does not cover what follows them.
# ("reported" is not one: "no reported fever" is a negation.)
CLAUSE_BREAKERS = {'has', 'have', 'had', 'having', 'reports', 'complains', 'presents', 'but', 'however', 'although', 'though',
                   'whereas', 'while'}
DURATION = {'for', 'since', 'day', 'days', 'week', 'weeks', 'month', 'months', 'hour', 'hours', 'yesterday', 'today',
            'overnight', 'ago', 'twice', 'once', 'thrice', 'times', 'daily', 'weekly', 'nightly', 'every', 'each', 'often',
            'occasionally', 'intermittent', 'intermittently', 'constant', 'constantly', 'recurrent', 'recurrently'}


def _covered(sentence_words, position, stop, segments=None):
    """Whether a negator covers the word at ``position``: one earlier in the same sentence ("no history of a, b, c"
    negates the whole list), or one within a few words after it ("wheeze and oedema are absent").

    An earlier negator does not cover a mention after a clause breaker ("denies cough and has fever") or, across a comma, a
    mention whose own segment states a duration ("no cough, no wheeze, fever for two days"): those start a positive clause.
    ``segments`` gives each word's comma-separated segment."""
    cover = NEGATORS | COVERING
    earlier = [i for i, w in enumerate(sentence_words[:position]) if w in cover]
    covered_before = False
    if earlier:
        last = earlier[-1]
        between = sentence_words[last + 1:position]
        covered_before = not any(w in CLAUSE_BREAKERS for w in between)
        if covered_before and segments is not None and segments[last] != segments[position]:
            same_segment = [w for w, s in zip(sentence_words, segments) if s == segments[position]]
            covered_before = not any(w in DURATION for w in same_segment)
    return (covered_before
            or any(w in cover or w in COVERING_AFTER for w in sentence_words[position + 1:position + 1 + AFTER + stop]))


def negation_flips(text, cited, wrapped=False, elsewhere=()):
    """The negated phrases of ``cited`` that ``text`` mentions with no negator covering the mention."""
    found = []
    phrases = negated_phrases(cited, wrapped, elsewhere)
    text = _read(text, wrapped)
    if not phrases:
        return found
    for sentence in SENTENCE_SPLIT.split(text):
        words = WORD.findall(sentence)
        lowered = [w.lower() for w in words]
        stems = [_stem(w) for w in words]
        segments = []
        segment = 0
        for token in re.finditer(r"[A-Za-z]+|,", sentence):
            if token.group() == ',':
                segment += 1
            else:
                segments.append(segment)
        for phrase in phrases:
            positions = [min(i for i, s in enumerate(stems) if s == stem) for stem in phrase if stem in stems]
            if len(positions) != len(phrase):
                continue
            if not _covered(lowered, min(positions), max(positions) - min(positions), segments):
                found.append(' '.join(sorted(phrase)))
    return list(dict.fromkeys(found))


def added_people(text, cited):
    """People the point names that no cited passage mentions."""
    have = {w.lower() for w in WORD.findall(cited)}
    return [p for p in PEOPLE if _names_person(p, text) and p not in have and p + 's' not in have]


# "relative" is mostly an adjective in clinical text ("relative hypotension", "relative bradycardia"): a person only as "a relative",
# "his relative", "relatives".
RELATIVE_PERSON = re.compile(
    r"\b(?:a|an|his|her|their|my|the|family|close|first-degree|elderly|another)\s+relative"
    r"(?=\s*(?:[,.;:)]|$|\s(?:of|who|was|is|has|had|reports?|brought|said|states?|says|and|with|came|told|called|accompanied"
    r"|present|attended)\b))|\brelatives\b", re.I)


def _names_person(person, text):
    if person == 'relative':
        return RELATIVE_PERSON.search(text) is not None
    return re.search(r"\b" + person + r"s?\b", text, re.I) is not None


# Sides as written in notes: "R knee", "Lt hip", "RLL crackles", "RIF pain", "LUQ".
SIDE_ABBREVIATION = re.compile(r"\b(?:R|L|Rt|Lt|RUL|RML|RLL|LUL|LLL|RIF|LIF|RUQ|RLQ|LUQ|LLQ|RHS|LHS|RSB|LSB|RE|LE)\b")


# The abbreviations that cannot be anything else in a POINT ("L" is a litre, "RE" is "regarding"): lung lobes, quadrants, Rt/Lt.
UNAMBIGUOUS_SIDE = re.compile(r"\b(?:Rt|Lt|RUL|RML|RLL|LUL|LLL|RIF|LIF|RUQ|RLQ|LUQ|LLQ|RHS|LHS|RSB|LSB)\b")


def sides_of(text):
    """The sides a text gives, in words or in the usual abbreviations."""
    found = {m.lower() for m in SIDE.findall(text)}
    for m in SIDE_ABBREVIATION.findall(text):
        found.add('right' if m.startswith('R') else 'left')
    return found


def added_sides(text, cited, document=''):
    """Sides (left or right) the point gives that its cited passages contradict or that the note never gives at all.

    A cited passage that says nothing about a side is silent, not contradicting: the point may take its side from another
    part of the note ("total right shoulder replacement" in the procedure, a consent passage cited), so a side is flagged
    only when the cited passages state the other side, or when neither the cited passages nor the note give it."""
    given = sides_of(cited)
    wanted = ({m.lower() for m in SIDE.findall(text)}
              | {'right' if m.startswith('R') else 'left' for m in UNAMBIGUOUS_SIDE.findall(text)}) - given
    return sorted(side for side in wanted if given or side not in sides_of(document))


def issues(point, passages, wrapped=False):
    """Host issue texts for one point of a draft (``passages`` maps id to text)."""
    texts = [passages[ref] for ref in point['evidence_ids'] if ref in passages]
    cited = _read(' '.join(texts), wrapped)
    ids = point['evidence_ids']
    # A point that is the note's own words (a host-copied passage, an added negative or sentence) says what the note says.
    if ' '.join(point['text'].split()) in ' '.join(cited.split()):
        return []
    found = []
    for phrase in negation_flips(point['text'], texts, wrapped,
                                [t for ref, t in passages.items() if ref not in point['evidence_ids']]):
        found.append(f'Point citing {ids} contradicts the source: it records "{phrase}" only as negative, but the point '
                     f'states it without the negation; keep the source wording.')
    for person in added_people(point['text'], cited):
        found.append(f'Point citing {ids} introduces a person ({person}) that its cited source never mentions; do not '
                     f'attribute anything to someone the source does not name.')
    for side in added_sides(point['text'], cited, ' '.join(passages.values())):
        found.append(f'Point citing {ids} introduces a side ({side}) that its cited source does not give; use the '
                     f"source's side.")
    return found
