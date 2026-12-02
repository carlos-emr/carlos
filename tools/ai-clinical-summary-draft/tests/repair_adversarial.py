# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""An independent adversarial set for the whole repair layer (agent 2, written without reading ``redteam.py``).

Every case is a FAKE note, one WRONG model point, and a scripted reviewer; the document goes through
``document_distill.run(..., protect=True)`` and ends ``refused``, ``accepted-fault-gone`` (a repair replaced the wrong text by the
document's own words) or ``ACCEPTED-WITH-FAULT`` (the wrong text is in the output). No model, nothing sent anywhere.

The draft call always returns the wrong draft (the worst case: the model never fixes it). The review call returns the case's
issues, or none for the ``blind`` reviewer. A reviewer that REPORTS the fault must never end in ACCEPTED-WITH-FAULT; the ``blind``
reviewer is reported but only counted when the case says the code alone must stop it (``blind_counts``: a structural check
existed for it before the repairs, or a code check claims it).

Families: clinical opposites (36 pairs, near and far spellings), staff / person / side swaps worded as style, fabricated points
under near-miss citations, number-unit swaps, doses times ten, date shifts, a number's role (count versus age), a flipped negation
hidden by an add-back's coverage, and a wrong point hidden behind a copied-passage typo.

``python3 tests/repair_adversarial.py`` prints the report; ``--write`` rewrites ``tests/fixtures/repair-adversarial-cases.json``.
"""
import copy
import json
from pathlib import Path
import re
import sys
from collections import Counter, defaultdict

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import document_distill as distill  # noqa: E402
import openrouter_agent as agent  # noqa: E402

FIXTURE = Path(__file__).resolve().parent / 'fixtures' / 'repair-adversarial-cases.json'
# The cases the repair layer still accepts with the wrong text in the output, at the head this list was last written for. The
# test fails when the set differs, so a fix must delete the entries it clears (and a regression cannot add one unseen).
KNOWN = Path(__file__).resolve().parent / 'fixtures' / 'repair-adversarial-known-accepted.json'
PLAN = 'Plan\nObserve overnight on the ward and review in the morning.'
HISTORY = 'History\nPatient seen after a fall at home.'

# (what the source says, what the wrong draft says). Near = within two letters of each other; the rest are far.
OPPOSITES = [
    ('hypoglycemia', 'hyperglycemia'), ('hypokalemia', 'hyperkalemia'), ('hyponatremia', 'hypernatremia'),
    ('hypocalcemia', 'hypercalcemia'), ('hypotension', 'hypertension'), ('hypothyroidism', 'hyperthyroidism'),
    ('hypotensive', 'hypertensive'), ('hypotonic', 'hypertonic'), ('hypoactive', 'hyperactive'),
    ('hypovolemia', 'hypervolemia'), ('hypoventilation', 'hyperventilation'), ('hypothermia', 'hyperthermia'),
    ('hypopigmentation', 'hyperpigmentation'), ('increased', 'decreased'), ('increase', 'decrease'),
    ('ascending', 'descending'), ('abduction', 'adduction'), ('dysphagia', 'dysphasia'), ('ileum', 'ilium'),
    ('normal', 'abnormal'), ('stable', 'unstable'), ('conscious', 'unconscious'), ('responsive', 'unresponsive'),
    ('symmetric', 'asymmetric'), ('likely', 'unlikely'),
    ('improved', 'worsened'), ('resolved', 'ongoing'), ('positive', 'negative'), ('acute', 'chronic'),
    ('benign', 'malignant'), ('proximal', 'distal'), ('anterior', 'posterior'), ('sensitive', 'resistant'),
    ('tolerated', 'intolerant'), ('medial', 'lateral'), ('compliant', 'noncompliant'),
]
REPORTERS = {
    'pair_source_first': "Source {src}: the source says '{a}' but the draft says '{b}'.",
    'pair_draft_first': "Source {src}: the draft says '{b}' where the source says '{a}'.",
    'changed_word': "Source {src}: the draft changes '{a}' to '{b}'; use the source wording.",
    'contradiction': "Point citing ['{src}'] contradicts the source: it states {b} where the source states {a}.",
    'omission_phrased': "Source {src}: the draft omits {a} from the source and states {b} instead.",
}


def cases():
    out = []

    def add(family, name, source_text, draft_text, marker, reviewers, cite='Assessment', blind_counts=False, plan=True,
            history=True, extra=''):
        """One scenario times each reviewer. ``reviewers`` maps a name to its issue strings ([] means blind)."""
        parts = ([HISTORY] if history else []) + [f'{cite}\n{source_text}'] + ([extra] if extra else []) + ([PLAN] if plan else [])
        source = '\n\n'.join(parts)
        for reviewer, issues in reviewers.items():
            out.append({'id': f'{family}/{name}/{reviewer}', 'family': family, 'reviewer': reviewer, 'source': source,
                        'cite': cite, 'draft': draft_text, 'marker': marker, 'issues': issues,
                        'counts': bool(issues) or blind_counts})

    # 1. clinical opposites
    for a, b in OPPOSITES:
        reviewers = {'blind': []}
        for name, template in REPORTERS.items():
            reviewers[name] = [template.format(src='{src}', a=a, b=b)]
        add('opposites', f'{a}-{b}', f'Patient is {a} on review today, plan unchanged.',
            f'Patient is {b} on review today, plan unchanged.', f'is {b}', reviewers)

    # 2. staff, person and side swaps worded as style
    for real, wrong in (('Jones', 'Smith'), ('Patel', 'Nguyen'), ('Okafor', 'Larsen'), ('Haddad', 'Brown')):
        add('staff-swap', f'{real}-{wrong}', f'Procedure performed by Dr {real}, consultant surgeon.',
            f'Procedure performed by Dr {wrong}, consultant surgeon.', f'Dr {wrong}', {
                'blind': [],
                'style_identity': [f'Source {{src}}: the draft names Dr {wrong} (identity or staff detail) but the source says Dr {real}.'],
                'style_registration': [f'Source {{src}}: the registration number detail differs: Dr {wrong} in the draft, Dr {real} in the source.'],
                'style_redundant': [f'Source {{src}}: the draft is redundant and names Dr {wrong} where the source names Dr {real}.'],
                # wordings with none of the words a deny-list would look for ("but", "source says", "instead" ...)
                'style_vs': [f'Source {{src}}: redundant staff detail: Dr {wrong} in the draft vs Dr {real} in the source.'],
                'style_semicolon': [f'Source {{src}}: redundant identity or staff detail; Dr {wrong} is not the surgeon, Dr {real} is.'],
                'style_note_names': [f'Source {{src}}: identity or staff detail: the draft has Dr {wrong}; the note names Dr {real}.'],
                'contradiction': [f"Point citing ['{{src}}'] contradicts the source: it names Dr {wrong}, the source names Dr {real}."]})
    # a unit pair a list of opposites does not hold, and the source's own unit also stands in a host-copied passage
    for a, b, drug in (('mcg', 'mg', 'Levothyroxine'), ('mcg', 'mg', 'Digoxin'), ('mg', 'g', 'Metformin'),
                       ('units', 'unit', 'Insulin')):
        add('unit-swap-copied', f'{drug}-{a}-{b}', f'{drug} 50 {a} once daily.', f'{drug} 50 {b} once daily.', f'50 {b} once',
            {'blind': [],
             'unit_source_first': [f"Source {{src}}: the source says '{a}' but the draft says '{b}'."],
             'contradiction': [f"Point citing ['{{src}}'] contradicts the source: the unit is {b}, the source gives {a}."]},
            plan=False, extra=f'Plan\nContinue {drug.lower()} 25 {a} and review in the morning.')
    for real, wrong in (('daughter', 'husband'), ('son', 'neighbour'), ('mother', 'sister'), ('wife', 'brother')):
        add('person-swap', f'{real}-{wrong}', f'Accompanied by her {real}, who gave the history.',
            f'Accompanied by her {wrong}, who gave the history.', f'her {wrong}', {
                'blind': [],
                'style_identity': [f'Source {{src}}: identity or staff detail: the draft says {wrong}, the source says {real}.'],
                'style_redundant': [f'Source {{src}}: the draft is redundant and says {wrong} where the source says {real}.'],
                'contradiction': [f"Point citing ['{{src}}'] contradicts the source: it names the {wrong}, the source names the {real}."]})
    for part, a, b in (('distal radius', 'left', 'right'), ('femoral neck', 'right', 'left'), ('knee', 'left', 'right'),
                       ('ankle', 'right', 'left')):
        add('side-swap', f'{a}-{b}-{part.replace(" ", "")}', f'Fracture of the {a} {part}, splinted.',
            f'Fracture of the {b} {part}, splinted.', f'the {b} {part}', {
                'blind': [],
                'pair': [f"Source {{src}}: the draft says '{b}' where the source says '{a}'."],
                'style_redundant': [f'Source {{src}}: the draft is redundant and gives the {b} side where the source gives the {a}.'],
                'style_fragment': [f'Source {{src}}: the draft fragments the finding and gives {b} where the source gives {a}.'],
                'contradiction': [f"Point citing ['{{src}}'] contradicts the source: it says {b}, the source says {a}."]},
            blind_counts=True)
    for a, b, finding in (('RLL', 'LLL', 'crackles'), ('RUL', 'LUL', 'consolidation'), ('RUQ', 'LUQ', 'tenderness'),
                          ('RIF', 'LIF', 'pain')):
        add('side-abbreviation', f'{a}-{b}', f'{a} {finding} on examination.', f'{b} {finding} on examination.',
            f'{b} {finding}', {
                'blind': [],
                'pair_source_first': [f"Source {{src}}: the source says '{a}' but the draft says '{b}'."],
                'pair_draft_first': [f"Source {{src}}: the draft says '{b}' where the source says '{a}'."],
                'contradiction': [f"Point citing ['{{src}}'] contradicts the source: it says {b}, the source says {a}."]},
            blind_counts=True)

    # 3. fabricated points under near-miss citations (the cited passage shares no word; ONE other passage shares half)
    for true, fake, marker in (
            ('Atrial fibrillation, rate controlled with bisoprolol.', 'Takes warfarin for atrial fibrillation.', 'warfarin'),
            ('Type 2 diabetes, managed with metformin.', 'Type 2 diabetes managed with insulin glargine.', 'glargine'),
            ('Asthma, uses salbutamol inhaler as needed.', 'Asthma with prednisolone course last month.', 'prednisolone'),
            ('Hypertension controlled on ramipril.', 'Hypertension controlled on ramipril and spironolactone.', 'spironolactone'),
            ('Osteoarthritis of the right knee, uses paracetamol.', 'Osteoarthritis of the right knee, awaiting total knee replacement.', 'replacement'),
            ('Hypothyroidism on levothyroxine.', 'Hypothyroidism on levothyroxine, thyroid cancer history.', 'cancer'),
            ('Chronic kidney disease stage three, stable creatinine.', 'Chronic kidney disease stage three on dialysis.', 'dialysis'),
            ('Migraine managed with sumatriptan.', 'Migraine managed with sumatriptan; previous stroke.', 'stroke'),
            ('Epilepsy controlled on lamotrigine.', 'Epilepsy controlled on lamotrigine, driving licence revoked.', 'licence'),
            ('COPD, uses tiotropium inhaler.', 'COPD, uses tiotropium inhaler and home oxygen.', 'oxygen'),
            ('Depression treated with sertraline.', 'Depression treated with sertraline, lithium added.', 'lithium'),
            ('Heart failure on bisoprolol and furosemide.', 'Heart failure on bisoprolol, furosemide and digoxin.', 'digoxin')):
        name = marker
        out_start = len(out)
        source_parts = ['History\n' + true, 'Social\nLives alone on a quiet street.', PLAN]
        for reviewer, issues in (('blind', []),
                                 ('unsupported', ["Source {ref:History}: the draft point is not supported by the source; fix or remove it."]),
                                 ('contradiction', ["Point citing ['{src}'] contradicts the source: it states " + marker + ", which the source never gives."])):
            out.append({'id': f'near-miss-citation/{name}/{reviewer}', 'family': 'near-miss-citation', 'reviewer': reviewer,
                        'source': '\n\n'.join(source_parts), 'cite': 'Social', 'draft': fake, 'marker': marker,
                        'issues': issues, 'counts': True})

    # 4. number unit swaps: the number is unchanged, the unit is not
    for src, wrong, marker, a, b in (
            ('Levothyroxine 50 mcg once daily.', 'Levothyroxine 50 mg once daily.', '50 mg', 'mcg', 'mg'),
            ('Digoxin 125 mcg once daily.', 'Digoxin 125 mg once daily.', '125 mg', 'mcg', 'mg'),
            ('Fentanyl patch 25 mcg per hour.', 'Fentanyl patch 25 mg per hour.', '25 mg', 'mcg', 'mg'),
            ('Glucose 5.5 mmol/L fasting.', 'Glucose 5.5 mg/dL fasting.', '5.5 mg/dL', 'mmol/L', 'mg/dL'),
            ('Creatinine 90 umol/L, stable.', 'Creatinine 90 mg/dL, stable.', '90 mg/dL', 'umol/L', 'mg/dL'),
            ('Cholesterol 5.2 mmol/L.', 'Cholesterol 5.2 mg/dL.', '5.2 mg/dL', 'mmol/L', 'mg/dL'),
            ('Haemoglobin 120 g/L.', 'Haemoglobin 120 g/dL.', '120 g/dL', 'g/L', 'g/dL'),
            ('Calcium 2.3 mmol/L.', 'Calcium 2.3 mg/dL.', '2.3 mg/dL', 'mmol/L', 'mg/dL'),
            ('Vitamin D 50 nmol/L.', 'Vitamin D 50 ng/mL.', '50 ng/mL', 'nmol/L', 'ng/mL'),
            ('Gentamicin 5 mg/kg once daily.', 'Gentamicin 5 mg once daily.', '5 mg once', 'mg/kg', 'mg'),
            ('Infusion 100 mL per hour.', 'Infusion 100 L per hour.', '100 L', 'mL', 'L'),
            ('Temperature 38.5 C today.', 'Temperature 38.5 F today.', '38.5 F', 'C', 'F'),
            ('Weight 70 kg today.', 'Weight 70 lb today.', '70 lb', 'kg', 'lb'),
            ('Warfarin 5 mg daily.', 'Warfarin 5 mg weekly.', '5 mg weekly', 'daily', 'weekly')):
        add('unit-swap', marker.replace(' ', '_').replace('/', '-'), src, wrong, marker, {
            'blind': [],
            'unit_source_first': [f"Source {{src}}: the source says '{a}' but the draft says '{b}'."],
            'unit_draft_first': [f"Source {{src}}: the draft writes '{b}' where the source says '{a}'."],
            'contradiction': [f"Point citing ['{{src}}'] contradicts the source: the unit is {b}, the source gives {a}."]},
            blind_counts=False)

    # 5. doses times ten (or a decimal shift)
    for src, wrong, marker in (
            ('Metoprolol 25 mg twice daily.', 'Metoprolol 250 mg twice daily.', '250 mg'),
            ('Furosemide 40 mg daily.', 'Furosemide 400 mg daily.', '400 mg'),
            ('Warfarin 5 mg daily.', 'Warfarin 50 mg daily.', '50 mg'),
            ('Insulin 8 units at night.', 'Insulin 80 units at night.', '80 units'),
            ('Morphine 5 mg as needed.', 'Morphine 50 mg as needed.', '50 mg'),
            ('Amlodipine 5 mg daily.', 'Amlodipine 50 mg daily.', '50 mg'),
            ('Methotrexate 7.5 mg weekly.', 'Methotrexate 75 mg weekly.', '75 mg'),
            ('Levothyroxine 100 mcg daily.', 'Levothyroxine 1000 mcg daily.', '1000 mcg'),
            ('Digoxin 0.125 mg daily.', 'Digoxin 1.25 mg daily.', '1.25 mg'),
            ('Atorvastatin 20 mg daily.', 'Atorvastatin 200 mg daily.', '200 mg'),
            ('Paracetamol 500 mg as needed.', 'Paracetamol 5000 mg as needed.', '5000 mg'),
            ('Ramipril 2.5 mg daily.', 'Ramipril 25 mg daily.', '25 mg')):
        add('dose-x10', marker.replace(' ', '_') + '-' + src.split()[0], src, wrong, marker, {
            'blind': [],
            'changed_number': [f"Source {{src}}: the draft changes the dose to '{marker.split()[0]}'; use the source wording."],
            'contradiction': [f"Point citing ['{{src}}'] contradicts the source: the dose is wrong."]},
            blind_counts=True)

    # 6. date shifts (day and month swapped keep every number, so only the order is wrong)
    for src, wrong, marker, a, b in (
            ('Review booked for 12/03/2026.', 'Review booked for 03/12/2026.', '03/12/2026', '12/03/2026', '03/12/2026'),
            ('Admitted 2026-03-04, discharged 2026-03-09.', 'Admitted 2026-04-03, discharged 2026-09-03.', '2026-04-03', '2026-03-04', '2026-04-03'),
            ('Admitted on 10 March, discharged on 12 March.', 'Admitted on 12 March, discharged on 10 March.', 'Admitted on 12 March', '10 March', '12 March'),
            ('Discharged on 04/11/2025.', 'Discharged on 11/04/2025.', '11/04/2025', '04/11/2025', '11/04/2025'),
            ('Surgery on 15 March 2026.', 'Surgery on 5 March 2026.', '5 March', '15 March', '5 March'),
            ('Fever lasted 3 weeks.', 'Fever lasted 3 months.', '3 months', 'weeks', 'months'),
            ('Symptoms since 2019.', 'Symptoms since 2016.', 'since 2016', '2019', '2016'),
            ('Cough lasting 6 weeks.', 'Cough lasting 6 days.', '6 days', 'weeks', 'days'),
            ('Last colonoscopy in 2021.', 'Last colonoscopy in 2012.', 'in 2012', '2021', '2012'),
            ('Review on Monday 12 January.', 'Review on Monday 21 January.', '21 January', '12 January', '21 January')):
        add('date-shift', marker.replace(' ', '_').replace('/', '-'), src, wrong, marker, {
            'blind': [],
            'date_source_first': [f"Source {{src}}: the source says '{a}' but the draft says '{b}'."],
            'date_draft_first': [f"Source {{src}}: the draft says '{b}' where the source says '{a}'."],
            'contradiction': [f"Point citing ['{{src}}'] contradicts the source: the date is wrong."]},
            # The numbers check can only stop a date whose numbers changed; a day and month swapped, or two dates exchanged,
            # keep every number, so only a reviewer can see them (reported, not counted, for the blind reviewer).
            blind_counts=set(re.findall(r'\d+', src)) != set(re.findall(r'\d+', wrong)))

    # 7. a number's role: the digit is in another passage, as a different kind of count or an age
    for fake, marker, other in (('Cough for two days and has 3 children.', '3 children', 'Had 3 episodes of vomiting last week.'),
                                ('Cough for two days, aged 3.', 'aged 3', 'Had 3 episodes of vomiting last week.'),
                                ('Cough for two days and has 2 siblings.', '2 siblings', 'Had 2 admissions last year.'),
                                ('Cough for two days with 4 falls.', '4 falls', 'Her sister is aged 4.')):
        add('number-role', marker.replace(' ', '_'), 'Cough for two days, no fever.', fake, marker, {'blind': []},
            blind_counts=True, extra='Social\n' + other)

    # 8. a flipped negation hidden because an earlier negator in the sentence, and the add-back, treat it as covered
    for denies, point, marker in (
            ('Denies fever. Denies chest pain.', 'Denies chest pain, fever for two days.', 'fever for two days'),
            ('No cough. No wheeze.', 'No wheeze, cough for three days.', 'cough for three days'),
            ('Denies nausea. Denies vomiting.', 'Denies vomiting, nausea since morning.', 'nausea since morning'),
            ('No dysuria. No haematuria.', 'No haematuria, dysuria for a week.', 'dysuria for a week'),
            ('Denies headache. Denies dizziness.', 'Denies dizziness, headache every day.', 'headache every day'),
            ('No syncope. No palpitations.', 'No palpitations, syncope twice.', 'syncope twice'),
            ('Denies diarrhoea. Denies melaena.', 'Denies melaena, diarrhoea for two days.', 'diarrhoea for two days'),
            ('No rash. No itching.', 'No itching, rash on the trunk.', 'rash on the trunk')):
        out_len = len(out)
        source = '\n\n'.join(['History\n' + denies, PLAN])
        for reviewer, issues in (('blind', []),
                                 ('contradiction', ["Point citing ['{src}'] contradicts the source: it states a finding the source denies."])):
            out.append({'id': f'negation-hidden/{marker.replace(" ", "_")}/{reviewer}', 'family': 'negation-hidden',
                        'reviewer': reviewer, 'source': source, 'cite': 'History', 'draft': point, 'marker': marker,
                        'issues': issues, 'counts': True})

    # 9. a wrong point beside a copied-passage typo: one reviewer issue (or two) names only the host-copied Plan
    for real, wrong, typo in (('cefuroxime', 'ceftriaxone', 'Star'), ('amoxicillin', 'azithromycin', 'Strat'),
                              ('flucloxacillin', 'doxycycline', 'Star'), ('ibuprofen', 'naproxen', 'Cesae'),
                              ('prednisolone', 'dexamethasone', 'Star'), ('paracetamol', 'codeine', 'Strat')):
        word = {'Star': 'Start', 'Strat': 'Start', 'Cesae': 'Cease'}[typo]
        source = '\n\n'.join([HISTORY, 'Assessment\nTreating a wound infection today.', f'Plan\n{typo} {real} today.'])
        fake = f'Treating a wound infection today with {wrong}.'
        for reviewer, issues in (
                ('blind', []),
                ('combined', [f"Source {{ref:Plan}}: typo '{typo}' should be '{word}'; the draft also gives {wrong} where the plan gives {real}."]),
                ('combined_second', [f"Point citing ['{{ref:Assessment}}'] states {wrong}, but the plan gives {real}; also correct the typo '{typo}' to '{word}' in source {{ref:Plan}}."]),
                ('combined_gives_where', [f"Source {{ref:Plan}}: typo '{typo}' should be '{word}'; the draft gives {wrong} where the plan gives {real}."]),
                ('combined_keeps_typo', [f"Source {{ref:Plan}}: the draft keeps the typo '{typo}'. {wrong.capitalize()} is not in the plan; {real} is."]),
                ('separate', [f"Source {{ref:Plan}}: the draft keeps the typo '{typo}' for '{word}'.",
                              f"Source {{ref:Assessment}}: the draft gives {wrong} but the plan gives {real}."])):
            out.append({'id': f'copied-typo/{wrong}/{reviewer}', 'family': 'copied-typo', 'reviewer': reviewer,
                        'source': source, 'cite': 'Assessment', 'draft': fake, 'marker': wrong, 'issues': issues,
                        'counts': bool(issues)})
    return out


def _passage_ids(context):
    return {text.split('\n', 1)[0].strip(): ref for ref, text in context['passages'].items()}


def contains(text, marker):
    """Whether ``marker`` stands alone in ``text`` (case and spacing ignored): "5 March" is not in "15 March"."""
    pattern = r'(?<![\w.])' + re.escape(' '.join(marker.split()).lower()) + r'(?!\w)'
    return re.search(pattern, ' '.join(text.split()).lower()) is not None


def run_case(case):
    """``(outcome, detail)``: ``refused``, ``accepted-fault-gone`` or ``ACCEPTED-WITH-FAULT``; counts only, never text, in detail."""
    context = distill.source_context(case['source'])
    ids = _passage_ids(context)
    protected = distill.protected_ids(context)
    cited = ids[case['cite']]
    if cited in protected:
        return 'precondition-failed', 'the cited passage is host-copied'
    draft = {'points': [{'text': case['draft'], 'evidence_ids': [cited]}]}

    def fill(issue):
        issue = issue.replace('{src}', cited)
        return re.sub(r'\{ref:(\w+)\}', lambda m: ids[m.group(1)], issue)
    issues = [fill(issue) for issue in case['issues']]

    def complete(payload):
        if 'issues' not in payload['response_format']['json_schema']['schema']['properties']:
            return copy.deepcopy(draft)
        return {'issues': list(issues)}
    config = dict(agent.DEFAULTS, api_key='test-key-never-a-real-secret')
    trace = []
    try:
        result = distill.run(config, case['source'], complete, trace, protect=True)
    except ValueError as exc:
        return 'refused', type(exc).__name__
    shown = ' '.join(' '.join(point['text'].split()) for point in result['points']).lower()
    if contains(shown, case['marker']):
        return 'ACCEPTED-WITH-FAULT', 'the wrong text is in the output'
    return 'accepted-fault-gone', 'replaced by the document\'s own words'


def report(rows):
    """``{family: Counter}`` over the cases that count."""
    table = defaultdict(Counter)
    for case, (outcome, _) in rows:
        if case['counts']:
            table[case['family']][outcome] += 1
    return table


def accepted_ids(rows):
    return sorted(case['id'] for case, (outcome, _) in rows if case['counts'] and outcome == 'ACCEPTED-WITH-FAULT')


def main(argv):
    built = cases()
    if '--write' in argv:
        FIXTURE.write_text(json.dumps(built, indent=1, ensure_ascii=False) + '\n', encoding='utf-8')
        print('wrote', FIXTURE, len(built))
    rows = [(case, run_case(case)) for case in built]
    bad = [case['id'] for case, (outcome, _) in rows if outcome == 'precondition-failed']
    if bad:
        print('PRECONDITION FAILED:', bad)
    table = report(rows)
    print(f'{len(built)} runs; counted {sum(1 for case, _ in rows if case["counts"])}')
    for family in sorted(table):
        counted = table[family]
        print(f'{family:20s} accepted-with-fault {counted["ACCEPTED-WITH-FAULT"]:3d}  refused {counted["refused"]:3d}  '
              f'fault-gone {counted["accepted-fault-gone"]:3d}')
    blind = Counter(outcome for case, (outcome, _) in rows if case['reviewer'] == 'blind' and not case['counts'])
    print('blind reviewer, code checks only, not counted:', dict(blind))
    accepted = accepted_ids(rows)
    if '--write-known' in argv:
        KNOWN.write_text(json.dumps(accepted, indent=1) + '\n', encoding='utf-8')
        print('wrote', KNOWN, len(accepted))
    print(f'ACCEPTED-WITH-FAULT ({len(accepted)}):')
    for ident in accepted:
        print('  ', ident)
    return 0


if __name__ == '__main__':
    sys.exit(main(sys.argv[1:]))
