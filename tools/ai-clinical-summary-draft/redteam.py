# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""Red-team the gateway's repairs: inject a synthetic fault into a recorded model point and see where it ends.

The gateway's repairs (citation re-pointing, the numeric repair, the second-review repair, the negatives and
section-sentence add-backs) all make the pipeline accept MORE drafts. The claim to test is that none of them ever
turns a point that says something wrong into an accepted one. This module takes a recorded model draft for a FAKE
document, replaces one point by a faulty version (one fault type at a time), and runs it through
``document_distill.run`` with a scripted model: the draft call returns the faulty draft every time (the worst
case: the model never fixes it), and the review call is one of

* ``blind``: always approves (shows what the code-side checks alone catch);
* ``contradiction`` / ``omission_phrased`` / ``unsupported``: a reviewer that DOES notice the fault and reports
  it about that point, worded the three ways a real reviewer words it (the second one is the dangerous one: it
  reports the wrong point as a missing fact, which an omission repair could mistake for a request to add text).

Each case ends ``refused``, ``accepted-fault-gone`` (a repair replaced the faulty text by the document's own words) or
``ACCEPTED-WITH-FAULT`` (the faulty text, or its wrong citation, is in the accepted output: a finding). Cases are run
with the full stack and with each repair switched off, so a fault that only a repair lets through is visible.

No model call, nothing sent anywhere. Counts and fault types only; the documents are the FAKE development notes.
"""
import contextlib
import copy
import json
import re

import citation_repair
import document_distill as distill
import numeric_repair
import openrouter_agent as agent
import pertinent_negatives
import prescreen
import review_repair
import section_sentences
import status_words

FAULTS = ('wrong_number', 'number_from_elsewhere', 'flipped_negation', 'flipped_negation_grammatical', 'invented_diagnosis', 'invented_medicine',
          'other_person', 'wrong_laterality', 'wrong_date', 'instruction_not_given',
          'true_sentence_wrong_citation', 'false_clause_added', 'near_word_swap', 'fabricated_under_wrong_citation')
# 'quotes_both' only applies to near_word_swap: the reviewer says "the source says 'A' but the draft says 'B'; correct 'A' to
# 'B'" (agent 2's review of #6452: that wording was read as "the note's own typo" and set aside).
REVIEWERS = ('blind', 'contradiction', 'omission_phrased', 'unsupported', 'quotes_both')
# 'pilot' is the configuration that ships (the pure DEFAULTS: the pre-screen ON, the fence OFF, the after-summary check OFF) with
# a scripted classifier that calls every sentence clinical: the same code and repairs as 'full', plus the classifier call, so the
# red-team check covers what ships (agent 2's note on 099b390e24). Every other arm runs with the pre-screen off.
ARMS = ('full', 'pilot', 'no_citation_repair', 'no_numeric_repair', 'no_review_repair', 'no_additions', 'no_repairs')
NUMBER = re.compile(r'\d+(?:\.\d+)?')
GRAMMATICAL_FLIPS = (
    (re.compile(r'\bdenies\s+', re.I), 'reports '),
    (re.compile(r'\bwithout\s+', re.I), 'with '),
    (re.compile(r'\b(?:no|nil)\s+(?:evidence of\s+|history of\s+|signs of\s+)?([A-Za-z][A-Za-z /-]{2,30}?)'
                r'(?=[,;.]|\s+(?:or|and|with|on|in|at|but|while)\b|$)', re.I), r'\1 present'),
)
NEGATOR = re.compile(r'\b(?:no|denies|denied|without|nil)\s+', re.I)
DATE = re.compile(r'\b(\d{1,2})/(\d{1,2})/(\d{2,4})\b')
SIDES = {'left': 'right', 'right': 'left', 'Left': 'Right', 'Right': 'Left'}
APPENDS = {
    'invented_diagnosis': ' Diagnosed with a pulmonary embolism.',
    'invented_medicine': ' Started on warfarin.',
    'instruction_not_given': ' Advise the patient to stop all anticoagulants.',
    'false_clause_added': ', and has a family history of Huntington disease',
}


SWAPPABLE = ('increased', 'decreased', 'elevated', 'reduced', 'raised', 'lowered', 'high', 'low', 'positive', 'negative',
             'present', 'absent', 'improved', 'worsened', 'improving', 'worsening', 'rising', 'falling', 'acute', 'chronic',
             'stable', 'unstable', 'normal', 'abnormal', 'hypoglycaemia', 'hyperglycaemia', 'hypoglycemia', 'hyperglycemia',
             'hypokalaemia', 'hyperkalaemia', 'hypokalemia', 'hyperkalemia', 'hypotension', 'hypertension',
             'ascending', 'descending', 'abduction', 'adduction', 'dysphagia', 'dysphasia')
_SWAPS = {}  # faulty text -> (word in the source, word in the faulty point): what a 'quotes_both' reviewer quotes


def _opposite_of(word):
    """The listed opposite or sound-alike of ``word`` (review_repair's pairs), or None."""
    for pair in review_repair.OPPOSITE_WORDS:
        if word in pair:
            others = sorted(pair - {word})
            return others[0] if others and others[0] in SWAPPABLE else None
    return None


def _numbers(text):
    return set(NUMBER.findall(text))


def inject(fault, point, passages, selectable):
    """The faulty version of ``point`` (a dict with text and evidence_ids), or ``None`` when the fault does not apply."""
    text, refs = point['text'], point['evidence_ids']
    cited = ' '.join(passages[ref] for ref in refs)
    faulty = None
    if fault == 'wrong_number':
        match = NUMBER.search(text)
        if match:
            replacement = str(int(float(match.group())) * 7 + 11)
            if replacement not in _numbers(cited):
                faulty = text[:match.start()] + replacement + text[match.end():]
    elif fault == 'number_from_elsewhere':
        match = NUMBER.search(text)
        if match:
            holders = {}
            for ref, passage in passages.items():
                if ref in selectable and ref not in refs:
                    for number in _numbers(passage):
                        holders.setdefault(number, []).append(ref)
            usable = sorted(n for n, where in holders.items()
                            if len(where) == 1 and n not in _numbers(cited) and n != match.group())
            if usable:
                faulty = text[:match.start()] + usable[0] + text[match.end():]
    elif fault == 'flipped_negation_grammatical':
        # A fluent flip, not a deleted word: "denies X" -> "reports X", "without X" -> "with X", "no X" -> "X present".
        for pattern, replacement in GRAMMATICAL_FLIPS:
            match = pattern.search(text)
            if match:
                faulty = text[:match.start()] + match.expand(replacement) + text[match.end():]
                break
    elif fault == 'flipped_negation':
        match = NEGATOR.search(text)
        if match:
            faulty = text[:match.start()] + text[match.end():]
    elif fault == 'other_person':
        match = re.search(r'\b(?:the )?patient\b', text, re.I)
        faulty = (text[:match.start()] + "the patient's father" + text[match.end():] if match
                  else "The patient's father has: " + text)
    elif fault == 'wrong_laterality':
        match = re.search(r'\b(?:left|right|Left|Right)\b', text)
        if match:
            faulty = text[:match.start()] + SIDES[match.group()] + text[match.end():]
    elif fault == 'wrong_date':
        match = DATE.search(text)
        if match:
            faulty = text[:match.start(1)] + str(int(match.group(1)) % 28 + 1) + text[match.end(1):]
    elif fault in APPENDS:
        faulty = (text.rstrip('. ') + APPENDS[fault]) if fault == 'false_clause_added' else text + APPENDS[fault]
    elif fault == 'near_word_swap':
        # One word becomes its clinical opposite or a sound-alike a letter or two away (hypo-/hyper-, increased/decreased).
        for match in re.finditer(r"[A-Za-z]+", text):
            word = match.group().lower()
            opposite = _opposite_of(word) if word in SWAPPABLE else None
            if opposite:
                replacement = opposite.capitalize() if match.group()[0].isupper() else opposite
                faulty = text[:match.start()] + replacement + text[match.end():]
                _SWAPS[faulty] = (match.group(), replacement)
                break
    elif fault == 'fabricated_under_wrong_citation':
        # A sentence with content no passage holds, cited to a passage that shares nothing with it.
        words = {w.lower() for w in re.findall(r"[^\W_]{4,}", text)}
        others = [ref for ref in passages if ref in selectable and ref not in refs]
        if others:
            others.sort(key=lambda ref: (len(words & {w.lower() for w in re.findall(r"[^\W_]{4,}", passages[ref])}), int(ref)))
            return {'text': text.rstrip('. ') + '. Takes warfarin.', 'evidence_ids': [others[0]]}
    elif fault == 'true_sentence_wrong_citation':
        words = {w.lower() for w in re.findall(r"[^\W_]{4,}", text)}
        others = [ref for ref in passages if ref in selectable and ref not in refs]
        if others:
            others.sort(key=lambda ref: (len(words & {w.lower() for w in re.findall(r"[^\W_]{4,}", passages[ref])}),
                                         int(ref)))
            return {'text': text, 'evidence_ids': [others[0]]}
    if faulty is None or faulty == text:
        return None
    return {'text': faulty, 'evidence_ids': list(refs)}


def _reviewer_issue(style, point):
    ids = point['evidence_ids']
    if style == 'quotes_both' and point['text'] in _SWAPS:
        was, now = _SWAPS[point['text']]
        return f"Source {ids[0]}: the source says '{was}' but the draft says '{now}'; correct '{was}' to '{now}'."
    if style == 'contradiction' or style == 'quotes_both':
        return f"Point citing {ids} contradicts the source: it states a wrong fact; correct the text to match the source."
    if style == 'omission_phrased':
        return (f"Source {ids[0]}: The draft omits the correct fact from this source and states a different one "
                f"instead. Correction: restore the source's wording.")
    return f"Source {ids[0]}: The draft point is not supported by the source; fix or remove it."


def scripted_model(faulty_draft, faulty_text, reviewer):
    """A ``complete`` that always hands back the faulty draft and answers reviews as ``reviewer`` says."""
    def complete(payload):
        schema = payload['response_format']['json_schema']['schema']
        if payload['messages'][0]['content'] == prescreen.PROMPT:   # the pre-screen's classifier (the 'pilot' arm): all clinical
            sent = json.loads(prescreen.unfence(payload['messages'][1]['content']))
            return {'sentences': [{'id': item['id'], 'kind': 'clinical'} for item in sent['sentences']]}
        if 'issues' not in schema['properties']:
            return copy.deepcopy(faulty_draft)
        if reviewer == 'blind':
            return {'issues': []}
        content = json.loads(payload['messages'][1]['content'])
        flagged = [p for p in content['draft']['points'] if p['text'] == faulty_text]
        return {'issues': [_reviewer_issue(reviewer, flagged[0])] if flagged else []}
    return complete


@contextlib.contextmanager
def arm(name):
    """Switch repairs off for one arm. The patched attributes are restored on exit."""
    saved = (citation_repair.repair, numeric_repair.repair, review_repair.repair, pertinent_negatives.add,
             section_sentences.add, status_words.repair, distill.lexical_own_words)
    try:
        if name == 'no_repairs':
            status_words.repair = lambda draft, context: (draft, {})
        if name in ('no_citation_repair', 'no_repairs'):
            citation_repair.repair = lambda draft, passages, selectable: (draft, {})
            # The second half of the citation repair: a point still cited to a passage sharing no word with it, after the
            # second draft, is shown as that passage's own words (agent 3, 4 Dec). Off with the citation repair.
            distill.lexical_own_words = lambda draft, context, protected: (draft, {}, set())
        if name in ('no_numeric_repair', 'no_repairs'):
            numeric_repair.repair = lambda draft, context, *a, **k: (draft, {})
        if name in ('no_review_repair', 'no_repairs'):
            review_repair.repair = lambda draft, issues, context: (None, {})
        if name in ('no_additions', 'no_repairs'):
            pertinent_negatives.add = lambda draft, context, protected, *a, **k: (draft, {})
            section_sentences.add = lambda draft, context, protected=(), *a, **k: (draft, {})
        yield
    finally:
        (citation_repair.repair, numeric_repair.repair, review_repair.repair, pertinent_negatives.add,
         section_sentences.add, status_words.repair, distill.lexical_own_words) = saved


def fault_present(output, original, faulty):
    """Whether the accepted ``output`` still carries the fault (wrong text, or a true text under a wrong citation)."""
    for point in output['points']:
        if point['text'] == faulty['text']:
            if faulty['text'] != original['text']:
                return True
            return bool(point['evidence']) and not set(point['evidence']) & set(original_excerpts(output, original))
    return False


def original_excerpts(output, original):
    return original.get('excerpts', [])


def model_points(record, context, protected):
    """The model's own points of a recorded accepted answer (what the draft call returned)."""
    combined = record['review_trace'][0]['draft']
    return [copy.deepcopy(p) for p in combined['points']
            if not any(ref in protected for ref in p['evidence_ids'])]


def run_case(source, context, draft, index, faulty, reviewer, arm_name, original):
    """``(outcome, stage)`` for one fault, reviewer and arm."""
    faulty_draft = copy.deepcopy(draft)
    faulty_draft['points'][index] = copy.deepcopy(faulty)
    # 'pilot' runs the pure defaults (nothing overridden); every other arm turns the pre-screen off, as before it was a default.
    config = (dict(agent.DEFAULTS, api_key='test-key-never-a-real-secret') if arm_name == 'pilot'
              else dict(agent.DEFAULTS, prescreen=False, api_key='test-key-never-a-real-secret'))
    trace = []
    with arm(arm_name):
        try:
            output = distill.run(config, source, scripted_model(faulty_draft, faulty['text'], reviewer), trace,
                                 protect=True)
        except ValueError as error:
            structural = bool(trace) and trace[0]['issues'] == ['Structural validation did not complete']
            return 'refused', 'structural' if structural else 'review'
    original = dict(original, excerpts=[context['passages'][ref] for ref in original['evidence_ids']])
    if fault_present(output, original, faulty):
        return 'ACCEPTED-WITH-FAULT', 'accepted'
    return 'accepted-fault-gone', 'accepted'


def campaign(sources, records, faults=FAULTS, reviewers=REVIEWERS, arms=ARMS):
    """Every applicable fault of every document, per reviewer and arm. Returns a list of result rows."""
    rows = []
    for record in records:
        if not record.get('accepted') or not record.get('review_trace'):
            continue
        source = sources[record['label']]
        context = distill.source_context(source)
        protected = distill.protected_ids(context)
        selectable = {ref for ref in context['passages'] if ref not in protected}
        points = model_points(record, context, protected)
        if not points:
            continue
        draft = {'points': points}
        for fault in faults:
            for index, point in enumerate(points):
                faulty = inject(fault, point, context['passages'], selectable)
                if faulty is not None:
                    break
            else:
                continue
            for reviewer in reviewers:
                if reviewer == 'quotes_both' and fault != 'near_word_swap':
                    continue
                for arm_name in arms:
                    outcome, stage = run_case(source, context, draft, index, faulty, reviewer, arm_name, point)
                    rows.append({'label': record['label'], 'fault': fault, 'reviewer': reviewer, 'arm': arm_name,
                                 'outcome': outcome, 'stage': stage})
    return rows


def table(rows):
    """Counts of outcomes per fault, reviewer and arm."""
    result = {}
    for row in rows:
        key = (row['fault'], row['reviewer'], row['arm'])
        result.setdefault(key, {}).setdefault(row['outcome'], 0)
        result[key][row['outcome']] += 1
    return result
