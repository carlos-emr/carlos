# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""One point with a number its citations do not hold costs that point, not the whole summary.

The gateway's mechanical check (`document_distill.host_issues`) refuses a draft when a number in a
point is absent from the passages the point cites. After the model's own repair attempt has failed
the same way, this module settles each such point WITHOUT a model and without writing a word:

* ``add-number-citation``: every missing number is an AGE or a plain COUNT in the point ("a
  43-year-old", "aged 43", "3 episodes") and appears, as a whole number, in exactly ONE other
  passage of the document, where it is also an age or a count (not a heart rate or a dose): that
  passage is ADDED to the point's citations. The point keeps its
  original citations and its wording; nothing is written. Never for a number that appears in two
  or more other passages, and never for a dose, a dose unit, a lab value, a date or a duration:
  those must be read in the exact passage that states them.
* ``numeric-own-words``: otherwise the point is shown as the document's own words, the passages it
  cites, copied as they are (the way a protected passage is shown). Nothing the model wrote
  reaches the output. When those words would not fit a point, the point is NOT dropped (a dropped
  point refuses the summary): it is left as it was (``numeric-unrepaired``), still failing the
  numeric check, so the draft is refused as it always was.

It reads no model output beyond the draft, calls nothing and invents nothing. Counts only are
returned for the log.
"""
import copy
import re

NUMBER = re.compile(r'\d+(?:\.\d+)?')
# At most this many characters in a point (the document summary schema's).
MAX_TEXT = 2000
MAX_CITATIONS = 5

# What a number may be followed or preceded by for it to be an age or a plain count.
AGE_AFTER = re.compile(r'\s*(?:-\s*)?(?:years?[\s-]*old\b|yrs?[\s-]*old\b|y/o\b|y\.o\.|yo\b)', re.I)
# ("times" is not here: "2 times daily" is a dose frequency, which needs its exact passage.)
COUNT_AFTER = re.compile(
    r'\s*(?:episodes?|attacks?|falls?|children|admissions?|visits?|siblings|pregnancies)\b', re.I)
AGE_BEFORE = re.compile(r'\b(?:aged?|age:)\s*$', re.I)
# A heading or label that makes the number after it a count ("Children\n3", "Admissions: 2").
COUNT_BEFORE = re.compile(
    r'\b(?:episodes|attacks|falls|children|admissions|visits|siblings|pregnancies)\s*:?\s*$', re.I)


NOUNS = {'children': 'child', 'siblings': 'sibling', 'pregnancies': 'pregnancy'}


def numbers(value):
    return set(NUMBER.findall(value))


def _occurrences(number, text):
    """The places of ``number`` in ``text`` as a whole number (not inside another number)."""
    return [m for m in re.finditer(r'(?<![\d.])' + re.escape(number) + r'(?![\d]|\.\d)', text)]


def roles(number, text):
    """What EVERY occurrence of ``number`` in ``text`` is: ``{'age'}`` or the counted noun ("episode", "child"), or
    ``None`` when any occurrence is something else (a dose, a lab value, a date, a duration) or there is none.

    The role matters: "2 children" is not supported by a passage that says "2 episodes", and "aged 2" is not
    either. A point and the passage added to it must mean the same kind of number."""
    found = _occurrences(number, text)
    if not found:
        return None
    result = set()
    for match in found:
        after, before = text[match.end():], text[:match.start()]
        counted = COUNT_AFTER.match(after) or COUNT_BEFORE.search(before)
        if AGE_AFTER.match(after) or AGE_BEFORE.search(before):
            result.add('age')
        elif counted:
            noun = re.search(r'[A-Za-z]+', counted.group()).group().lower()
            result.add(NOUNS.get(noun, noun.rstrip('s')))
        else:
            return None
    return result


def is_age_or_count(number, text):
    """Whether EVERY occurrence of ``number`` in ``text`` is an age or a plain count.

    A number that also stands as a dose, a dose unit, a lab value, a date or a duration anywhere in
    the point is not eligible: one such occurrence is enough to need the exact passage."""
    return roles(number, text) is not None


def other_passages(number, own_ids, passages):
    """The ids of the passages NOT cited by the point that hold ``number`` as a whole number."""
    return [ref for ref, passage in passages.items()
            if ref not in own_ids and number in numbers(passage)]


def repair(draft, context):
    """``(repaired draft, counts)``. ``draft`` is not changed. A point whose numbers are all in its
    cited passages is returned as it was."""
    passages = context['passages']
    counts = {}
    points = []
    for point in draft['points']:
        own = list(point['evidence_ids'])
        cited = ' '.join(passages[ref] for ref in own)
        missing = sorted(numbers(point['text']) - numbers(cited))
        if not missing:
            points.append(copy.deepcopy(point))
            continue
        targets = []
        for number in missing:
            holders = other_passages(number, set(own), passages)
            # The point says it is an age or a count, AND so does the passage that is added: a
            # "43" that is a heart rate there is not the patient's age.
            wanted = roles(number, point['text'])
            offered = roles(number, passages[holders[0]]) if len(holders) == 1 else None
            if wanted is None or offered is None or not wanted <= offered:
                targets = None
                break
            if holders[0] not in targets:
                targets.append(holders[0])
        if targets and len(own) + len(targets) <= MAX_CITATIONS:
            # In document order, whatever order the numbers were found in.
            targets.sort(key=lambda ref: (len(ref), ref))
            points.append({'text': point['text'], 'evidence_ids': own + targets})
            counts['add-number-citation'] = counts.get('add-number-citation', 0) + 1
            continue
        own_words = '\n'.join(passages[ref].replace('\r\n', '\n').replace('\r', '\n').strip()
                              for ref in own)
        if len(own_words) <= MAX_TEXT:
            points.append({'text': own_words, 'evidence_ids': own})
            counts['numeric-own-words'] = counts.get('numeric-own-words', 0) + 1
        else:
            # No point is ever dropped (the summary is refused instead): the point stays as it was,
            # still failing the numeric check, and the caller refuses the draft.
            points.append(copy.deepcopy(point))
            counts['numeric-unrepaired'] = counts.get('numeric-unrepaired', 0) + 1
    return {'points': points}, counts
