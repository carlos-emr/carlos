# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""Reviewer issues whose only content is a typo in the SOURCE are not a reason to refuse a summary.

The notes carry real typos ("Star IV cefuroxime", "pre-po antibiotics", "ajaemia", "urinafy symptoms"). The reviewer model
sometimes reports a draft for keeping one, or asks the draft to "correct" it, or lists it and then says itself that nothing
needs changing; two documents were refused on exactly that. A summary must not silently rewrite the note, so such an issue
cannot be the reason to refuse. This is a HOST rule (the review prompt line that tried the same thing lowered the catch of
flipped negations, so the prompt is left alone), and it is narrow: it names two shapes, and anything else is left blocking.

  self-cleared   the issue itself says nothing needs changing ("No correction needed.", "not an issue") and contains no
                 word of complaint (omits, missing, incorrect, contradicts, unsupported, "Correction:" ...).
  typo-pairs     every change it asks for is "X to Y" between two words one edit apart (a letter more, fewer or different, or
                 two neighbouring letters swapped), X is in a
                 passage the issue names, neither contains a digit, the pair is not a clinical opposite (left/right,
                 hypo/hyper, pre/post ...) or a flipped negation ("On evidence" for "No evidence": the source typo that matters), and the rest of the issue has no word of complaint and no number.

A number, a name, a different word, an omission and every real fault are untouched: a request to change a value to another
value, an issue that adds "however, the draft also omits ...", an issue naming a passage the word is not in. Returns the
shape's name, or None (the issue still blocks). No model, nothing logged but the shape.
"""
import re

import review_repair

NO_CHANGE = re.compile(r"\bno (?:correction|change|fix|action|rewrite|rewording)s? (?:is |are )?(?:needed|required|necessary)\b|"
                       r"\bnothing (?:needs|to) (?:be )?(?:changed|corrected|fixed)\b|\bis not an issue\b|\bnot an issue to\b|"
                       r"\bnot a generated error\b", re.I)
# Words of complaint. "must correct" / "should be" are the typo request itself, so they are not here.
COMPLAINT = re.compile(r"\b(?:omit\w*|missing|lacks?|fails?(?: to)?|does not (?:include|state|mention|report)|incorrect(?:ly)?|"
                       r"wrong(?:ly)?|contradict\w*|unsupported|invent\w*|fabricat\w*|adds?|added|introduc\w*|not in the source|"
                       r"absent|implausible|inconsistent|conflict\w*|misleading|instead states|however|but the)\b", re.I)
QUOTE = r"['‘“\"]([^'’”\"\n]{2,40})['’”\"]"
PAIRS = [re.compile(p, re.I) for p in (
    rf"\b(?:correct|change|replace|fix|amend|rewrite)\s+(?:this\s+|the\s+(?:typo|error|word|spelling)\s+)?{QUOTE}\s+(?:to|with|into|as)\s+{QUOTE}",
    rf"{QUOTE}\s+(?:is|as)\s+a\s+(?:typo|misspelling)\s+(?:of|for)\s+{QUOTE}",
    rf"\btypo\s+{QUOTE}\s+(?:which\s+)?(?:should|must)\s+be\s+{QUOTE}",
    rf"\bcontains\s+the\s+error\s+{QUOTE}\s+instead\s+of\s+{QUOTE}",
)]
# Pairs of words that differ by a letter or two and mean the opposite: never a typo of each other.
OPPOSITES = (("hypo", "hyper"), ("pre", "post"), ("ante", "post"), ("inter", "intra"), ("left", "right"), ("supra", "infra"),
             ("brady", "tachy"), ("dys", "eu"), ("inc", "dec"), ("up", "down"), ("in", "out"))


def one_edit(a, b):
    """Whether b is a with ONE letter inserted, deleted, replaced, or two neighbouring letters swapped (a typo and its fix).
    Two edits are not enough: "Star" and "Stop" are two apart, and one of them is a medicine instruction."""
    a, b = a.lower(), b.lower()
    if a == b or abs(len(a) - len(b)) > 1:
        return False
    if len(a) == len(b):
        diff = [i for i in range(len(a)) if a[i] != b[i]]
        return len(diff) == 1 or (len(diff) == 2 and diff[1] == diff[0] + 1 and a[diff[0]] == b[diff[1]]
                                  and a[diff[1]] == b[diff[0]])
    short, long_ = (a, b) if len(a) < len(b) else (b, a)
    return any(long_[:i] + long_[i + 1:] == short for i in range(len(long_)))


def _opposite(a, b):
    a, b = a.lower(), b.lower()
    for one, other in OPPOSITES:
        for x, y in ((a, b), (b, a)):
            if one in x.replace("-", "") and other in y.replace("-", "") and one not in y and other not in x:
                return True
    return False


NEGATORS = frozenset(("no", "not", "nil", "none", "without", "denies", "denied", "never", "absent", "negative"))


def _negation_differs(a, b):
    """"On evidence" for "No evidence": the correction would flip a negation, so it is a change of meaning, never a typo."""
    one = bool(NEGATORS & set(re.findall(r"[a-z]+", a.lower())))
    other = bool(NEGATORS & set(re.findall(r"[a-z]+", b.lower())))
    return one != other


def _pairs(issue):
    found = []
    for pattern in PAIRS:
        found.extend((a, b) for a, b in pattern.findall(issue))
    return found


def _strip(issue, pairs):
    """The issue without the quoted words of its pairs and without bracketed ids."""
    rest = re.sub(r"\[[^\]]*\]", " ", issue)
    for a, b in pairs:
        rest = rest.replace(a, " ").replace(b, " ")
    return rest


def non_blocking(issue, passages):
    """``'self-cleared'``, ``'typo-pairs'`` or ``None`` (see the module text)."""
    if NO_CHANGE.search(issue) and not COMPLAINT.search(NO_CHANGE.sub(" ", re.sub(r"\bcorrectly\b", " ", issue))) \
            and "Correction:" not in issue:
        return "self-cleared"
    pairs = _pairs(issue)
    if not pairs:
        return None
    named = "\n".join(passages[ref] for ref in review_repair.issue_ids(issue) if ref in passages)
    if not named:
        return None
    for a, b in pairs:
        if (len(a) < 3 or len(b) < 3 or a.lower() == b.lower() or re.search(r"\d", a + b) or not one_edit(a, b)
                or _opposite(a, b) or _negation_differs(a, b) or not review_repair._in_passage(a, named)):
            return None
    rest = _strip(issue, pairs)
    if COMPLAINT.search(rest) or re.search(r"\d", re.sub(r"\bSource \d+\b|\bitem \d+\b|\bPoint citing\b", " ", rest, flags=re.I)):
        return None
    return "typo-pairs"
