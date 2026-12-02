# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""The Java host's `status_word` rule, in the gateway, so the model gets its repair attempt before the host refuses.

A point that says a thing is "scheduled", "booked", "prescribed", "administered", "started" or "arranged" asserts a STATUS
(a plan is not a booking; a medicine on a list is not one given). `DocumentSummaryService.statusWordWithoutSupport`
(Java) refuses the whole summary when such a word is in the statement but no word of the same family is in the point's own
excerpts. Until now the gateway had no such check, so it released answers the host then refused (the Java replay of the
first M8 rehearsal: document 29, "The procedure scheduled is ...", refused in 5 of 6 runs in both arms).

This module is a literal port: the same families (English and French), the same word pattern (letters and digits),
NFKC then lower case, and the same decision (a family is the problem only when NO word of it is in the reference and a
word of it is in the statement). `tests/test_status_words.py` reads the Java source's `STATUS_FAMILIES` and fails on any
drift, and runs a fixture whose expected verdicts were produced by the Java method itself. Wording is the model's to fix;
the issue text below is what the review and the second draft see. No model, nothing about the document is logged.
"""
import re
import unicodedata

# Java: Pattern.compile("[\\p{L}\\p{N}]+"). Python's \w is letters, digits and underscore; the underscore is removed.
WORD = re.compile(r"[^\W_]+")

# Verbatim from DocumentSummaryService.STATUS_FAMILIES. "instruction", "prévu", "given/donné" and "taken/pris" are
# deliberately absent there (see its comment); keep this list identical, the parity test enforces it.
FAMILIES = (
    frozenset(("prescribed", "prescribe", "prescribes", "prescribing", "prescription",
               "prescrit", "prescrite", "prescrits", "prescrites", "prescrire")),
    frozenset(("administered", "administer", "administers", "administering", "administration",
               "administré", "administrée", "administrés", "administrées", "administrer")),
    frozenset(("started", "start", "starts", "starting", "commenced", "initiated",
               "commencé", "commencée", "commencés", "commencées", "commencer", "débuté", "débutée", "instauré", "instaurée")),
    frozenset(("scheduled", "schedule", "schedules", "scheduling",
               "programmé", "programmée", "programmés", "programmées",
               "planifié", "planifiée", "planifiés", "planifiées")),
    frozenset(("booked", "book", "books", "booking",
               "réservé", "réservée", "réservés", "réservées")),
    frozenset(("arranged", "arrange", "arranges", "arranging",
               "organisé", "organisée", "organisés", "organisées", "convenu", "convenue", "convenus", "convenues")),
)


def words(value):
    """The set of words of `value`, as Java's `allWords`: NFKC, lower case, letters and digits."""
    return set(WORD.findall(unicodedata.normalize("NFKC", value or "").lower()))


def unsupported_status_words(statement, reference):
    """Every status word of `statement` whose family has no word in `reference`, sorted (empty when the statement is fine).

    Java returns the first such word of a hash set (an arbitrary one of these); the verdict is the same."""
    stated, supporting = words(statement), words(reference)
    found = []
    for family in FAMILIES:
        if supporting & family:
            continue
        found.extend(stated & family)
    return sorted(found)


MARK = 'states a status'
# At most this many characters in a point (the document summary schema's); the same bound numeric_repair uses.
MAX_TEXT = 2000


def repair(draft, context):
    """``(repaired draft, counts)``: after the model's own repair attempt has failed the same way, a point that still says an
    unsupported status is shown as the document's own words (its cited passages, copied as they are), exactly as the Java
    host's DocumentSummaryRepair does (``status_word``). No model, nothing written. ``draft`` is not changed.

    A point whose own words would not fit stays as it was (``status-unrepaired``) and the draft is refused, as it always
    was: a dropped point would refuse the summary, so none is dropped."""
    passages = context['passages']
    counts, points = {}, []
    for point in draft['points']:
        cited = ' '.join(passages[ref] for ref in point['evidence_ids'])
        if not unsupported_status_words(point['text'], cited):
            points.append({'text': point['text'], 'evidence_ids': list(point['evidence_ids'])})
            continue
        own_words = '\n'.join(passages[ref].replace('\r\n', '\n').replace('\r', '\n').strip()
                              for ref in point['evidence_ids'])
        if len(own_words) <= MAX_TEXT:
            points.append({'text': own_words, 'evidence_ids': list(point['evidence_ids'])})
            counts['status-own-words'] = counts.get('status-own-words', 0) + 1
        else:
            points.append({'text': point['text'], 'evidence_ids': list(point['evidence_ids'])})
            counts['status-unrepaired'] = counts.get('status-unrepaired', 0) + 1
    return {'points': points}, counts


def issue(evidence_ids, statement, reference):
    """The host issue for one point, or None. The first word only, so the text is short and never repeats the document."""
    found = unsupported_status_words(statement, reference)
    if not found:
        return None
    return (f'Point citing {evidence_ids} {MARK} ("{found[0]}") that its cited source does not use; '
            f'use the source\'s own wording for it.')
