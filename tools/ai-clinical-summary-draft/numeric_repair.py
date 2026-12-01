# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""One point with a number its citations do not hold costs that point, not the whole summary.

The gateway's mechanical check (`document_distill.host_issues`) refuses a draft when a number in a
point is absent from the passages the point cites. After the model's own repair attempt has failed
the same way, this module settles each such point WITHOUT a model and without writing a word:

* ``renumber-citation``: every missing number appears, as a whole number, in exactly ONE other
  passage of the document (the same one for all of them), and every content word of the point is
  in that passage: the point is re-pointed to that passage (a passage the point cited that is
  still required stays cited). Never when a number is in two or more other passages.
* ``numeric-own-words``: otherwise the point is shown as the document's own words, the passages it
  cites, copied as they are (the way a protected passage is shown). Nothing the model wrote
  reaches the output. When those words would not fit a point, the point is left out
  (``numeric-left-out``) and the coverage check decides whether that is acceptable.

It reads no model output beyond the draft, calls nothing and invents nothing. Counts only are
returned for the log.
"""
import copy
import re

NUMBER = re.compile(r'\d+(?:\.\d+)?')
WORD = re.compile(r'[^\W\d_]{4,}')
# Words that carry no claim of their own: a point is "supported" by a passage when the rest is there.
FILLER = frozenset((
    'with', 'that', 'this', 'from', 'have', 'were', 'been', 'being', 'then', 'than', 'they', 'them',
    'their', 'there', 'which', 'while', 'when', 'where', 'what', 'will', 'would', 'could', 'should',
    'also', 'into', 'onto', 'over', 'under', 'after', 'before', 'about', 'patient', 'noted',
    'reports', 'reported', 'states', 'stated', 'shows', 'shown', 'plan', 'point', 'note',
))
# At most this many characters in a point (the document summary schema's).
MAX_TEXT = 2000


def numbers(value):
    return set(NUMBER.findall(value))


def _stem(word):
    word = word.lower()
    for suffix in ('ing', 'ed', 'es', 's'):
        if word.endswith(suffix) and len(word) - len(suffix) >= 4:
            return word[:-len(suffix)]
    return word


def supported_by(text, passage):
    """Whether every content word of ``text`` (4+ letters, not filler) is in ``passage``."""
    held = passage.lower()
    words = [word for word in WORD.findall(text) if word.lower() not in FILLER]
    return bool(words) and all(_stem(word) in held for word in words)


def single_other_passage(missing, own_ids, passages):
    """The id of the one passage, not cited by the point, that holds EVERY missing number, when each
    of those numbers is in exactly one other passage and it is the same one; else None."""
    holders = set()
    for number in missing:
        found = {ref for ref, passage in passages.items()
                 if ref not in own_ids and number in numbers(passage)}
        if len(found) != 1:
            return None
        holders |= found
    return holders.pop() if len(holders) == 1 else None


def repair(draft, context):
    """``(repaired draft, counts)``. ``draft`` is not changed. A point whose numbers are all in its
    cited passages is returned as it was."""
    passages = context['passages']
    required = set(context.get('mandatory_ids', ()))
    counts = {}
    points = []
    for point in draft['points']:
        own = list(point['evidence_ids'])
        cited = ' '.join(passages[ref] for ref in own)
        missing = numbers(point['text']) - numbers(cited)
        if not missing:
            points.append(copy.deepcopy(point))
            continue
        target = single_other_passage(missing, set(own), passages)
        if target is not None and supported_by(point['text'], passages[target]):
            kept = [ref for ref in own if ref in required]
            points.append({'text': point['text'], 'evidence_ids': ([target] + kept)[:5]})
            counts['renumber-citation'] = counts.get('renumber-citation', 0) + 1
            continue
        own_words = '\n'.join(passages[ref].replace('\r\n', '\n').replace('\r', '\n').strip()
                              for ref in own)
        if len(own_words) <= MAX_TEXT:
            points.append({'text': own_words, 'evidence_ids': own})
            counts['numeric-own-words'] = counts.get('numeric-own-words', 0) + 1
        else:
            counts['numeric-left-out'] = counts.get('numeric-left-out', 0) + 1
    return {'points': points}, counts
