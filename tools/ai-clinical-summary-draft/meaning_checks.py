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
            'nor', 'negative', 'free', 'deny', 'excluded', 'nothing', 'absence', 'unlikely'}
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
CLAUSE_SPLIT = re.compile(r"[.;:\n,()]+")
LIST_SPLIT = re.compile(r"\b(?:or|and|nor)\b", re.I)
# How many words around a mention may hold the negator that covers it.
AFTER = 40
SENTENCE_SPLIT = re.compile(r"[.;:\n]+")


def _stem(word):
    """The word's first five letters, with a plural "s" dropped first ("drugs" and "drug" meet)."""
    word = word.lower()
    if len(word) > 4 and word.endswith('s') and not word.endswith('ss'):
        word = word[:-1]
    return word[:STEM]


def _content(words):
    return [_stem(w) for w in words if len(w) >= 4 and w.lower() not in FILLER and w.lower() not in NEGATORS]


def negated_phrases(passage):
    """The stem sets of what the passage records only as negative: "no chest pain" gives {chest, pain}, "denies fever
    or cough" gives {fever} and {cough}. A finding the passage also states positively is not returned."""
    negated, positive = [], set()
    heading, _, body = passage.partition('\n')
    heading_stems = set(_content(WORD.findall(heading)))
    passage = body if body else passage
    for clause in CLAUSE_SPLIT.split(passage):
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
    return [phrase for phrase in negated if not any(stem in positive or stem in heading_stems for stem in phrase)]


def _covered(sentence_words, position, stop):
    """Whether a negator covers the word at ``position``: one earlier in the same sentence ("no history of a, b, c"
    negates the whole list), or one within a few words after it ("wheeze and oedema are absent")."""
    return (any(w in NEGATORS for w in sentence_words[:position])
            or any(w in NEGATORS for w in sentence_words[position + 1:position + 1 + AFTER + stop]))


def negation_flips(text, cited):
    """The negated phrases of ``cited`` that ``text`` mentions with no negator covering the mention."""
    found = []
    phrases = negated_phrases(cited)
    if not phrases:
        return found
    for sentence in SENTENCE_SPLIT.split(text):
        words = WORD.findall(sentence)
        lowered = [w.lower() for w in words]
        stems = [_stem(w) for w in words]
        for phrase in phrases:
            positions = [min(i for i, s in enumerate(stems) if s == stem) for stem in phrase if stem in stems]
            # Most of the phrase's words must be there ("no assistance needed" meets "assistance"); a single
            # leftover word of a longer phrase is not a mention.
            if len(positions) * 2 < len(phrase) + (1 if len(phrase) > 2 else 0) or not positions:
                continue
            if not _covered(lowered, min(positions), max(positions) - min(positions)):
                found.append(' '.join(sorted(phrase)))
    return list(dict.fromkeys(found))


def added_people(text, cited):
    """People the point names that no cited passage mentions."""
    have = {w.lower() for w in WORD.findall(cited)}
    return [p for p in PEOPLE if re.search(r"\b" + p + r"s?\b", text, re.I) and p not in have and p + 's' not in have]


# Sides as written in notes: "R knee", "Lt hip", "RLL crackles", "RIF pain", "LUQ".
SIDE_ABBREVIATION = re.compile(r"\b(?:R|L|Rt|Lt|RUL|RML|RLL|LUL|LLL|RIF|LIF|RUQ|RLQ|LUQ|LLQ|RHS|LHS|RSB|LSB)\b")


def sides_of(text):
    """The sides a text gives, in words or in the usual abbreviations."""
    found = {m.lower() for m in SIDE.findall(text)}
    for m in SIDE_ABBREVIATION.findall(text):
        found.add('right' if m.startswith('R') else 'left')
    return found


def added_sides(text, cited):
    """Sides (left or right) the point gives that no cited passage does, in words or abbreviations."""
    return sorted({m.lower() for m in SIDE.findall(text)} - sides_of(cited))


def issues(point, passages):
    """Host issue texts for one point of a draft (``passages`` maps id to text)."""
    cited = ' '.join(passages[ref] for ref in point['evidence_ids'] if ref in passages)
    ids = point['evidence_ids']
    # A point that is the note's own words (a host-copied passage, an added negative or sentence) says what the note says.
    if ' '.join(point['text'].split()) in ' '.join(cited.split()):
        return []
    found = []
    for phrase in negation_flips(point['text'], cited):
        found.append(f'Point citing {ids} contradicts the source: it records "{phrase}" only as negative, but the point '
                     f'states it without the negation; keep the source wording.')
    for person in added_people(point['text'], cited):
        found.append(f'Point citing {ids} introduces a person ({person}) that its cited source never mentions; do not '
                     f'attribute anything to someone the source does not name.')
    for side in added_sides(point['text'], cited):
        found.append(f'Point citing {ids} introduces a side ({side}) that its cited source does not give; use the '
                     f"source's side.")
    return found
