# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""One point with a number its citations do not hold costs that point, not the whole summary.

The gateway's mechanical check (`document_distill.host_issues`) refuses a draft when a number in a
point is absent from the passages the point cites. After the model's own repair attempt has failed
the same way, this module settles each such point WITHOUT a model and without writing a word:

* ``add-number-citation``: every missing number is an AGE (in years) or a plain COUNT in the point
  ("a 43-year-old", "aged 43", "3 episodes") and appears, as a whole number, in exactly ONE other
  passage of the document, where it has the SAME ROLE (an age is not a count of episodes, and
  "2 children" is not "2 episodes"; "aged 7 months" is not seven years): that passage is ADDED to
  the point's citations. The point keeps its original citations and its wording; nothing is
  written. Never for a number that appears in two or more other passages; never for a dose, a
  dose unit, a lab value, a date or a duration (a date is not a count: "12 March 2024" is not 12
  visits); never for a number about another person (a mother's age, a neighbour's children);
  never to a passage the stack keeps out (page furniture, text addressed to software, or a passage
  the host shows whole); and never when a passage the point ALREADY cites states a different
  number of the same role ("2 children" cited, "3 children" said): that is a contradiction, not a
  missing citation, and the point is shown as the document's own words.
* ``numeric-own-words``: otherwise the point is shown as the document's own words, the passages it
  cites, copied as they are (the way a protected passage is shown). Nothing the model wrote
  reaches the output. When those words would not fit a point, the point is NOT dropped (a dropped
  point refuses the summary): it is left as it was (``numeric-unrepaired``), still failing the
  numeric check, so the draft is refused as it always was.

It reads no model output beyond the draft, calls nothing and invents nothing. Counts only are
returned for the log.

Stated limit: whose age or count it is can only be read from the words around the number. A kin word in
the same sentence (``KIN``) makes the number ineligible; "The patient, a 34-year-old, lives alone" cited to
"His mother is 34 years old" is caught that way, a relative named without such a word is not.
"""
import copy
import re

NUMBER = re.compile(r'\d+(?:\.\d+)?')
# At most this many characters in a point (the document summary schema's).
MAX_TEXT = 2000
MAX_CITATIONS = 5

# What a number may be followed or preceded by for it to be an age (in YEARS) or a plain count.
AGE_AFTER = re.compile(r'\s*(?:-\s*)?(?:years?[\s-]*old\b|yrs?[\s-]*old\b|y/o\b|y\.o\.|yo\b)', re.I)
# ("times" is not here: "2 times daily" is a dose frequency, which needs its exact passage.)
COUNT_AFTER = re.compile(
    r'\s*(?:episodes?|attacks?|falls?|children|admissions?|visits?|siblings|pregnancies)\b', re.I)
AGE_BEFORE = re.compile(r'\b(?:aged?|age:)\s*$', re.I)
# "aged 7 months", "Age: 6 weeks": a unit of time after the number makes it a duration, not an age in years.
SHORT_UNIT_AFTER = re.compile(r'\s*-?\s*(?:months?|mos?|weeks?|wks?|days?|hours?|hrs?|minutes?|mins?)\b', re.I)
# A heading or label that makes the number after it a count ("Children\n3", "Admissions: 2").
COUNT_BEFORE = re.compile(
    r'\b(?:episodes|attacks|falls|children|admissions|visits|siblings|pregnancies)\s*:?\s*$', re.I)
# A number that is part of a date is not a count or an age: "12 March 2024", "2024-03-12", "12/03", "14:30", a year.
MONTH = (r'(?:jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|jun(?:e)?|jul(?:y)?|aug(?:ust)?|sep(?:t(?:ember)?)?|'
         r'oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)')
DATE_AFTER = re.compile(r'\s*(?:[/:]\s*\d|-\s*\d|' + MONTH + r'\b|(?:st|nd|rd|th)\b)', re.I)
DATE_BEFORE = re.compile(r'(?:\b' + MONTH + r'\.?\s*|\d\s*[/:-]\s*)$', re.I)
# Words for another person in the sentence of the number (the patient's own children and siblings are counted
# by the headings above, never by these).
KIN = re.compile(r'\b(?:mother|father|mum|mom|dad|son|sons|daughter|daughters|sister|sisters|brother|brothers|wife|husband|'
                 r'spouse|partner|parents?|uncle|aunt|cousin|niece|nephew|grand\w+|neighbou?rs?|friends?|colleague|'
                 r'employer|roommate|flatmate|carer|carers)\b', re.I)

NOUNS = {'children': 'child', 'siblings': 'sibling', 'pregnancies': 'pregnancy'}


def numbers(value):
    return set(NUMBER.findall(value))


def _occurrences(number, text):
    """The places of ``number`` in ``text`` as a whole number (not inside another number)."""
    return [m for m in re.finditer(r'(?<![\d.])' + re.escape(number) + r'(?![\d]|\.\d)', text)]


def _sentence(text, match):
    """The sentence or line of ``text`` that holds ``match`` (cut at a full stop, a semicolon or a line break)."""
    start = max(text.rfind(c, 0, match.start()) for c in '.;\n') + 1
    ends = [i for i in (text.find(c, match.end()) for c in '.;\n') if i != -1]
    return text[start:min(ends) if ends else len(text)]


def roles(number, text):
    """What EVERY occurrence of ``number`` in ``text`` is: ``{'age'}`` or the counted noun ("episode", "child"), or
    ``None`` when any occurrence is something else (a dose, a lab value, a date, a duration, an age in months or
    weeks, a number about another person) or there is none.

    The role matters: "2 children" is not supported by a passage that says "2 episodes", and "aged 2" is not
    either. A point and the passage added to it must mean the same kind of number."""
    found = _occurrences(number, text)
    if not found:
        return None
    result = set()
    for match in found:
        after, before = text[match.end():], text[:match.start()]
        if len(number) >= 4 or DATE_AFTER.match(after) or DATE_BEFORE.search(before) or KIN.search(_sentence(text, match)):
            return None
        counted = COUNT_AFTER.match(after) or COUNT_BEFORE.search(before)
        if AGE_AFTER.match(after) or (AGE_BEFORE.search(before) and not SHORT_UNIT_AFTER.match(after)):
            result.add('age')
        elif counted:
            noun = re.search(r'[A-Za-z]+', counted.group()).group().lower()
            result.add(NOUNS.get(noun, noun.rstrip('s')))
        else:
            return None
    return result


def is_age_or_count(number, text):
    """Whether EVERY occurrence of ``number`` in ``text`` is an age (in years) or a plain count of the patient."""
    return roles(number, text) is not None


def other_passages(number, own_ids, passages):
    """The ids of the passages NOT cited by the point that hold ``number`` as a whole number."""
    return [ref for ref, passage in passages.items()
            if ref not in own_ids and number in numbers(passage)]


def contradicts(wanted, own, point_numbers, passages):
    """Whether a passage the point ALREADY cites states a number of the same role (``wanted``) that is not one of the
    point's own numbers: the point and its own evidence then disagree, and no other passage can settle that."""
    for ref in own:
        for other in numbers(passages[ref]) - point_numbers:
            found = roles(other, passages[ref])
            if found and found & wanted:
                return True
    return False


def repair(draft, context, excluded=()):
    """``(repaired draft, counts)``. ``draft`` is not changed. A point whose numbers are all in its
    cited passages is returned as it was.

    ``excluded``: passage ids that are never added as evidence, besides the context's ``boilerplate`` and
    ``injected`` ids (the gateway passes the passages it shows whole)."""
    passages = context['passages']
    kept_out = set(excluded) | set(context.get('boilerplate') or ()) | set(context.get('injected') or ())
    counts = {}
    points = []
    for point in draft['points']:
        own = list(point['evidence_ids'])
        cited = ' '.join(passages[ref] for ref in own)
        point_numbers = numbers(point['text'])
        missing = sorted(point_numbers - numbers(cited))
        if not missing:
            points.append(copy.deepcopy(point))
            continue
        targets = []
        for number in missing:
            holders = other_passages(number, set(own), passages)
            # The point says it is an age or a count, AND so does the passage that is added, in the same role: a
            # "43" that is a heart rate there is not the patient's age, "4 children" is not "4 episodes".
            wanted = roles(number, point['text'])
            offered = roles(number, passages[holders[0]]) if len(holders) == 1 else None
            if (wanted is None or offered is None or not wanted <= offered or holders[0] in kept_out
                    or contradicts(wanted, own, point_numbers, passages)):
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
