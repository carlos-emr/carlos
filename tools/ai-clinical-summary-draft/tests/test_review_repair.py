# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""A second review that only finds omissions costs those passages being shown as written, not the summary."""
import json
from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import document_distill as distill
import openrouter_agent as agent
import review_repair

# FAKE passages.
PASSAGES = {
    '1': 'History\nFour days of cough and a sore throat.',
    '2': 'Examination\nChest clear. No wheeze. Throat mildly red.',
    '3': 'Plan\nRest and fluids. Review if worse.',
    '4': 'Investigations\nCRP 12 mg/L. Chest x-ray normal.',
}
CONTEXT = {'passages': PASSAGES, 'mandatory_ids': []}
DRAFT = {'points': [{'text': 'A few days of cough.', 'evidence_ids': ['1']},
                    {'text': 'Advised rest.', 'evidence_ids': ['3']}]}


class RepairTest(unittest.TestCase):
    def test_an_omission_names_its_passage_and_the_passage_is_added_as_written(self):
        repaired, counts = review_repair.repair(
            DRAFT, ['Source 2: Draft omits "No wheeze" from the examination.'], CONTEXT)
        self.assertEqual({'review-own-words': 1}, counts)
        self.assertEqual(['A few days of cough.', 'Examination\nChest clear. No wheeze. Throat mildly red.',
                          'Advised rest.'], [p['text'] for p in repaired['points']])
        self.assertEqual([['1'], ['2'], ['3']], [p['evidence_ids'] for p in repaired['points']])
        self.assertEqual(2, len(DRAFT['points']), 'the draft passed in is not changed')

    def test_the_hosts_generalization_issue_is_an_omission_of_the_cited_passage(self):
        repaired, counts = review_repair.repair(
            DRAFT, ['Point citing [\'2\'] generalizes specific findings into "respiratory symptoms"; '
                    'retain the specific source findings instead.'], CONTEXT)
        self.assertEqual({'review-own-words': 1}, counts)
        self.assertEqual(3, len(repaired['points']))

    def test_a_reviewer_that_repeats_itself_counts_each_issue_once(self):
        issue = 'Source 4: Missing the CRP value in the draft.'
        repaired, counts = review_repair.repair(DRAFT, [issue] * 9, CONTEXT)
        self.assertEqual({'review-own-words': 1}, counts)
        self.assertEqual(3, len(repaired['points']))

    def test_a_style_issue_is_recognised_by_kind_but_never_set_aside_by_the_repair(self):
        # Decision after agent 2's review of #6452: every wording rule for "only style" accepted some wrong point, so the repair
        # no longer sets a style issue aside; `kind` still names it, for `copied_issues` (host-copied text, verified byte for byte).
        issues = ["Source 2: The draft includes a redundant, fragmented point that duplicates the earlier one.",
                  "Source 3: The draft includes the consultant's GMC number, which is not a clinical handover fact.",
                  "Source 3: The draft retains the typo from the source."]
        for issue in issues:
            with self.subTest(issue=issue[:40]):
                self.assertEqual('style', review_repair.kind(issue, CONTEXT['passages'], 'Advised rest.'))
                repaired, counts = review_repair.repair(DRAFT, [issue], CONTEXT)
                self.assertIsNone(repaired)
                self.assertEqual({'review-style-refused': 1}, counts)
        # an omission beside a style issue no longer rescues the summary either
        repaired, counts = review_repair.repair(DRAFT, ['Source 2: Draft omits "No wheeze".', issues[0]], CONTEXT)
        self.assertIsNone(repaired)

    def test_a_typo_that_is_in_the_source_is_the_sources_and_one_the_model_made_is_not(self):
        passages = dict(PASSAGES, **{'5': 'Orders\nStar IV cefuroxime. Admision at noon.'})
        context = {'passages': passages, 'mandatory_ids': []}
        in_source = ["Point citing ['5'] contains a typo 'Star' instead of 'Start' for the antibiotic plan.",
                     "Source 5: Typo in draft 'Admision' should be 'Admission'."]
        copied = {'points': DRAFT['points'] + [{'text': passages['5'], 'evidence_ids': ['5']}]}  # the host copied it whole
        draft_text = '\n'.join(p['text'] for p in copied['points'])
        for issue in in_source:
            with self.subTest(issue=issue):
                self.assertEqual('style', review_repair.kind(issue, passages, draft_text))
                # a draft that does NOT carry the misspelt word did not keep the note's typo: the issue stands
                self.assertEqual('other', review_repair.kind(issue, passages, 'Advised rest.'))
                repaired, counts = review_repair.repair(DRAFT, [issue], context)
                self.assertIsNone(repaired)
        # The source says "Start": the model's "Star" is its own error (and "Star" is only inside "Start").
        own = dict(PASSAGES, **{'5': 'Orders\nStart IV cefuroxime.'})
        repaired, counts = review_repair.repair(
            DRAFT, ["Point citing ['5'] contains a typo 'Star' instead of 'Start'."],
            {'passages': own, 'mandatory_ids': []})
        self.assertIsNone(repaired)
        self.assertEqual({'review-other-issue': 1}, counts)
        # A typo issue that names no passage cannot be checked against the source.
        repaired, counts = review_repair.repair(DRAFT, ["The draft contains a typo 'Star'."], context)
        self.assertIsNone(repaired)

    def test_a_request_to_correct_a_word_the_note_itself_misspells_is_set_aside_a_real_change_is_not(self):
        # NHSSYN004's plan, as the real reviewer worded it on a stack-3 rehearsal (the note says "Star IV", "pre-po").
        context = {'passages': {'19': 'Plan\nPrepare for appendectomy later today. Star IV cefuroxime as pre-po antibiotics.'},
                   'mandatory_ids': []}
        copied = {'points': DRAFT['points'] + [{'text': context['passages']['19'], 'evidence_ids': ['19']}]}
        for issue in ("Source 19: Plan item 2 states 'Star IV cefuroxime...'. The draft must correct 'Star' to 'Start' as this "
                      "is a clear transcription error in the source text.",
                      "Source 19: Plan item 2 states 'pre-po antibiotics'. The draft must correct 'pre-po' to 'pre-op' as "
                      "'pre-po' is a clear typo in the source text.",
                      "Point citing ['19'] contains the error 'Star' instead of 'Start'; source text has 'Star' but this is a "
                      "generated draft error requiring correction to 'Start'."):
            with self.subTest(issue=issue[:40]):
                self.assertEqual('style', review_repair.kind(issue, context['passages'], context['passages']['19']))
        # a long quoted phrase (over 40 characters) must not throw the quote pairs off
        long = ("Source 19: Plan item 2 states 'Star IV cefuroxime... as pre-po antibiotics'. The draft must correct 'Star' to "
                "'Start' and 'pre-po' to 'pre-op' to accurately reflect the intended medical instruction.")
        self.assertEqual('style', review_repair.kind(long, context['passages'], context['passages']['19']))
        # left for right differs by more than two letters: a change of meaning, never a spelling
        sides = {'passages': {'19': 'Plan\nLeft knee. Right ankle.'}, 'mandatory_ids': []}
        both = {'points': DRAFT['points'] + [{'text': 'Plan\nLeft knee. Right ankle.', 'evidence_ids': ['19']}]}
        repaired, counts = review_repair.repair(
            both, ["Point citing ['19'] contains the error 'left' instead of 'right'; fix it."], sides)
        self.assertIsNone(repaired)

    # ---- review of #6452 at 2e3860694e (agent 2): clinical opposites two letters apart were set aside as "the note's typo" ----

    OPPOSITES = (
        ('Assessment\nSymptomatic hypoglycemia after insulin, treated with intravenous dextrose.',
         'Symptomatic hyperglycemia treated with intravenous dextrose.', 'hypoglycemia', 'hyperglycemia'),
        ('Plan\nCreatinine increased from baseline, repeat tomorrow.',
         'Creatinine decreased from baseline, repeat tomorrow.', 'increased', 'decreased'),
        ('Labs\nPotassium 2.9 mmol/L, hypokalemia, replace orally.',
         'Potassium 2.9 mmol/L, hyperkalemia, replace orally.', 'hypokalemia', 'hyperkalemia'),
        ('Exam\nPulses ascending to the groin, no bruit.', 'Pulses descending to the groin, no bruit.',
         'ascending', 'descending'),
        ('Exam\nPain on abduction of the shoulder.', 'Pain on adduction of the shoulder.', 'abduction', 'adduction'),
        ('Exam\nSwallowing: dysphagia to solids.', 'Swallowing: dysphasia to solids.', 'dysphagia', 'dysphasia'),
        ('Exam\nBP shows hypotension on standing.', 'BP shows hypertension on standing.', 'hypotension', 'hypertension'),
    )

    def test_a_clinical_opposite_two_letters_apart_is_a_changed_meaning_never_the_notes_typo(self):
        for passage, point, was, now in self.OPPOSITES:
            context = {'passages': {'7': passage}, 'mandatory_ids': []}
            draft = {'points': [{'text': point, 'evidence_ids': ['7']}]}
            for issue in (f"Source 7: the source says '{was}' but the draft says '{now}'; correct '{was}' to '{now}'.",
                          f"Source 7: the source says '{was}' but the draft says '{now}'.",
                          f"Point citing ['7'] has a typo '{was}' instead of '{now}'."):
                with self.subTest(pair=(was, now), issue=issue[:50]):
                    repaired, counts = review_repair.repair(draft, [issue], context)
                    self.assertIsNone(repaired)
                    self.assertEqual({'review-other-issue': 1}, counts)

    def test_the_opposite_rule_alone_refuses_a_pair_even_when_the_draft_carries_both_words(self):
        for _, _, was, now in self.OPPOSITES:
            with self.subTest(pair=(was, now)):
                self.assertTrue(review_repair.opposite(was, now) or review_repair.opposite(now, was) or was in ('dysphagia',))
        for a, b in (('Star', 'Start'), ('pre-po', 'pre-op'), ('Admision', 'Admission'), ('urinafy', 'urinary')):
            self.assertFalse(review_repair.opposite(a, b), (a, b))
        for a, b in (('stable', 'unstable'), ('left', 'right'), ('present', 'absent'), ('increased', 'decreased')):
            self.assertTrue(review_repair.opposite(a, b), (a, b))

    def test_an_identity_or_staff_style_issue_that_states_a_discrepancy_is_about_the_draft(self):
        context = {'passages': {'3': 'Procedure performed by Dr Jones, consultant.'}, 'mandatory_ids': []}
        draft = {'points': [{'text': 'Procedure performed by Dr Smith, consultant.', 'evidence_ids': ['3']}]}
        for issue in ("Source 3: the draft names Dr Smith (identity or staff detail) but the source says Dr Jones.",
                      "Source 3: identity or staff detail: the draft names 'Dr Smith', the source 'Dr Jones'.",
                      "Source 3: the GMC number 7654321 in the draft differs from the source."):
            with self.subTest(issue=issue[:50]):
                repaired, counts = review_repair.repair(draft, [issue], context)
                self.assertIsNone(repaired)
                self.assertEqual({'review-other-issue': 1}, counts)
        # control: a plain style request (no value, no discrepancy) is still named 'style' by kind, but the repair refuses it
        plain = "Source 3: the draft includes an identity or staff detail the prompt says not to demand."
        self.assertEqual('style', review_repair.kind(plain, context['passages'], draft['points'][0]['text']))
        repaired, counts = review_repair.repair(draft, [plain], context)
        self.assertIsNone(repaired)
        self.assertEqual({'review-style-refused': 1}, counts)
        # agent 2's mixed forms (a staff or drug discrepancy worded as style or typo) are refused in every wording
        for mixed in ("Source 3: redundant staff detail: Dr Smith in the draft vs Dr Jones in the source.",
                      "Source 3: redundant identity or staff detail; Dr Smith is not the surgeon, Dr Jones is.",
                      "Source 3: typo 'Star' should be 'Start'; the draft gives ceftriaxone where the plan gives cefuroxime."):
            with self.subTest(mixed=mixed[:40]):
                repaired, _ = review_repair.repair(draft, [mixed], context)
                self.assertIsNone(repaired)

    def test_a_note_s_own_misspelt_category_word_is_not_a_generalization_but_a_missing_word_is(self):
        context = {'passages': {'1': 'History\nNo diarrhoea or urinafy symptoms.', '2': 'History\nNo diarrhoea or chest symptoms.'},
                   'mandatory_ids': []}
        point = {'text': 'No diarrhoea or urinary symptoms.', 'evidence_ids': ['1']}
        self.assertEqual([], [i for i in distill.host_issues({'points': [point]}, context) if 'generalizes' in i])
        point = {'text': 'No diarrhoea or urinary symptoms.', 'evidence_ids': ['2']}
        self.assertEqual(1, len([i for i in distill.host_issues({'points': [point]}, context) if 'generalizes' in i]))

    def test_a_reviewer_that_says_the_draft_keeps_the_sources_typo_asks_for_nothing_wrong(self):
        issue = "Source 3: Missing the Hb interpretation (1.2 g/dL is likely a typo, but draft retains source typo)."
        self.assertEqual('style', review_repair.kind(issue, CONTEXT['passages'], 'Advised rest.'))
        repaired, counts = review_repair.repair(DRAFT, [issue], CONTEXT)
        self.assertIsNone(repaired)
        self.assertEqual({'review-style-refused': 1}, counts)

    def test_a_passage_already_shown_as_written_needs_nothing_added(self):
        shown = {'points': DRAFT['points'] + [{'text': PASSAGES['2'], 'evidence_ids': ['2']}]}
        repaired, counts = review_repair.repair(shown, ['Source 2: Draft omits the wheeze finding.'], CONTEXT)
        self.assertEqual({'review-already-shown': 1}, counts)
        self.assertEqual(shown, repaired)

    def test_anything_about_what_the_draft_says_still_refuses(self):
        for issue in ("Point citing ['3'] contradicts the source: it says rest, the source says review.",
                      "Point citing ['1'] includes a detail that is not present in the source.",
                      "Point citing ['1'] introduces the label fever, which the source never states.",
                      "Point citing ['3'] contains a typo 'Star' instead of 'Start'; this is a generated error.",
                      "Source 2: The draft omits the wheeze, however, the primary issue is the wrong side.",
                      "The draft is unclear.",
                      "Source 3: invented a dose."):
            with self.subTest(issue=issue):
                repaired, counts = review_repair.repair(
                    DRAFT, ['Source 2: Draft omits the examination.', issue], CONTEXT)
                self.assertIsNone(repaired)
                self.assertEqual({'review-other-issue': 1}, counts)

    def test_an_issue_that_names_no_passage_of_the_document_cannot_be_repaired(self):
        repaired, counts = review_repair.repair(DRAFT, ['The draft omits the examination.'], CONTEXT)
        self.assertIsNone(repaired)
        self.assertEqual({'review-no-passage': 1}, counts)
        repaired, counts = review_repair.repair(DRAFT, ['Source 99: Draft omits the examination.'], CONTEXT)
        self.assertIsNone(repaired)

    def test_too_many_or_too_long_additions_refuse_instead_of_copying_the_document(self):
        many = {str(n): 'Section %d\n%s' % (n, 'x' * 10) for n in range(1, 6)}
        repaired, counts = review_repair.repair(
            {'points': [{'text': 'Summary.', 'evidence_ids': ['1']}]},
            ['Source %d: Draft omits section %d.' % (n, n) for n in (2, 3, 4, 5)], {'passages': many})
        self.assertIsNone(repaired)
        self.assertEqual({'review-too-long': 1}, counts)
        long = {'1': 'Intro\nShort.', '2': 'Findings\n' + 'y' * 1600}
        repaired, counts = review_repair.repair(
            {'points': [{'text': 'Summary.', 'evidence_ids': ['1']}]}, ['Source 2: Draft omits findings.'],
            {'passages': long})
        self.assertIsNone(repaired)
        self.assertEqual({'review-too-long': 1}, counts)

    def test_an_omission_named_with_the_noun_is_an_omission_too(self):
        for issue in ('Source 2: Omission of "No wheeze" from the examination.',
                      'Source 2: omission of the throat finding. Correction: Add "Throat mildly red".',
                      'Source 2: Two omissions: "No wheeze" and "Throat mildly red".'):
            with self.subTest(issue=issue):
                repaired, counts = review_repair.repair(DRAFT, [issue], CONTEXT)
                self.assertEqual({'review-own-words': 1}, counts)
                self.assertIn(PASSAGES['2'], [p['text'] for p in repaired['points']])

    def test_the_noun_beside_something_the_draft_says_still_refuses(self):
        for issue in ("Source 2: Omission of the wheeze, and point citing ['1'] incorrectly says a week of cough.",
                      'Source 2: Omission of "No wheeze"; the draft says wheeze instead.',
                      'Source 2: Omission of the throat finding contradicts the examination.'):
            with self.subTest(issue=issue):
                repaired, counts = review_repair.repair(DRAFT, [issue], CONTEXT)
                self.assertIsNone(repaired)
                self.assertEqual({'review-other-issue': 1}, counts)

    def test_an_omission_that_also_says_what_the_draft_states_refuses_in_either_wording(self):
        # Showing the passage would not remove the wrong statement from a point that cites another passage.
        for issue in ('Source 2: Omission of the negation; the draft says the patient has a wheeze.',
                      'Source 2: Draft omits the negation; the draft says the patient has a wheeze.',
                      "Source 2: Omission of 'no': the point now states wheeze is present.",
                      "Source 2: The point omits 'no' and now states wheeze is present.",
                      'Source 2: Omission of the dose leaves 50 mg where the source gives 5 mg.',
                      'Source 2: Missing the dose: 50 mg where the source gives 5 mg.',
                      'Source 2: No omissions; the draft gives 50 mg.',
                      'Source 2: Omission of the dose; the draft reports 50 mg.',
                      "Source 2: Omission of 'no'; the summary says wheeze is present.",
                      'Source 2: The summary omits the negation and shows wheeze as present.'):
            with self.subTest(issue=issue):
                self.assertEqual('other', review_repair.kind(issue))
                repaired, counts = review_repair.repair(DRAFT, [issue], CONTEXT)
                self.assertIsNone(repaired)
                self.assertEqual({'review-other-issue': 1}, counts)

    def test_each_word_of_the_draft_says_guard_is_needed_by_some_refused_omission(self):
        # One wrong statement beside an omission per word of the guard, worded so that no other guard refuses it:
        # a word dropped from the pattern leaves its case read as an omission and fails here. (The subject
        # modifier "now" and the "instead" of either modifier list are not pinned: "now VERB" and the
        # discrepancy words already refuse everything they would.)
        issues = []
        for verb in ('says', 'states', 'gives', 'lists', 'names', 'reads', 'reports', 'describes', 'shows'):
            issues.append(f'Source 2: Omission of the dose; the draft {verb} 50 mg.')
            issues.append(f'Source 2: Omits the dose and {verb} 50 mg.')
        issues += [f'Source 2: Omission of the dose; the {subject} lists 50 mg.'
                   for subject in ('draft', 'point', 'summary')]
        issues += [f'Source 2: Omission of the dose; the point {modifier} gives 50 mg.'
                   for modifier in ('still', 'also')]
        issues += [f'Source 2: Omission of the dose; it {lead} reads 50 mg.' for lead in ('now', 'and', 'but')]
        issues += [f'Source 2: Omission of the dose and {modifier} gives 50 mg.' for modifier in ('also', 'still')]
        issues += ['Source 2: No omissions.', 'Source 2: No omission of the dose.']
        for issue in issues:
            with self.subTest(issue=issue):
                self.assertEqual('other', review_repair.kind(issue))
                repaired, counts = review_repair.repair(DRAFT, [issue], CONTEXT)
                self.assertIsNone(repaired)
                self.assertEqual({'review-other-issue': 1}, counts)

    def test_a_plain_omission_that_also_states_something_is_refused_not_repaired(self):
        # The guard reads words, not sentences: an omission that happens to say "and states ..." is refused too.
        # That is the safe direction (nothing is added); a plain "Omits the range, HbA1c only." is repaired.
        self.assertEqual('other', review_repair.kind('Source 2: Omits the range and states only HbA1c.'))
        self.assertEqual('omission', review_repair.kind('Source 2: Omits the range, HbA1c only.'))

    def test_nothing_to_repair_when_the_review_left_no_issues(self):
        self.assertEqual((None, {}), review_repair.repair(DRAFT, [], CONTEXT))

    def test_what_the_added_point_says_is_the_documents_text_character_for_character(self):
        repaired, _ = review_repair.repair(DRAFT, ['Source 4: Missing the x-ray.'], CONTEXT)
        added = [p for p in repaired['points'] if p['evidence_ids'] == ['4']][0]
        self.assertEqual(PASSAGES['4'], added['text'])


class RunTest(unittest.TestCase):
    def setUp(self):
        self.config = dict(agent.DEFAULTS, api_key='test-key-never-a-real-secret')
        self.source = ('History\nFour days of cough and a sore throat.\n\nExamination\nChest clear. No wheeze.\n\n'
                       'Impression\nPossible chest infection.')
        self.draft = {'points': [{'text': 'A few days of cough.', 'evidence_ids': ['1']},
                                 {'text': 'Chest examined.', 'evidence_ids': ['2']},
                                 {'text': 'Possible infection.', 'evidence_ids': ['3']}]}

    def test_a_review_that_twice_asks_for_a_missing_fact_shows_the_passage_instead_of_refusing(self):
        asked = {'issues': ['Source 2: Draft omits the finding "No wheeze".']}
        replies = iter([self.draft, asked, self.draft, asked])
        trace = []
        output = distill.run(self.config, self.source, lambda _: next(replies), trace)
        self.assertIn('Examination\nChest clear. No wheeze.', [p['text'] for p in output['points']])
        self.assertEqual({'review-own-words': 1}, trace[-1]['review_repairs'])
        # The review sheet reads one kind per output point: the added passage is its own kind.
        self.assertEqual(len(output['points']), len(trace[-1]['kinds']))
        self.assertEqual(1, trace[-1]['kinds'].count('added_passage'))
        self.assertEqual('added_passage',
                         trace[-1]['kinds'][[p['text'] for p in output['points']].index(
                             'Examination\nChest clear. No wheeze.')])
        self.assertIn('A few days of cough.', [p['text'] for p in output['points']], 'the model\'s points stay')

    def test_a_review_that_twice_reports_a_wrong_statement_still_refuses(self):
        wrong = {'issues': ["Point citing ['3'] contradicts the source: the source says possible, not definite."]}
        replies = iter([self.draft, wrong, self.draft, wrong])
        with self.assertRaisesRegex(ValueError, 'did not pass'):
            distill.run(self.config, self.source, lambda _: next(replies))

    def test_a_second_review_that_names_its_omissions_with_the_noun_shows_the_passages(self):
        # Regression (5 Dec 2026): blind set 2's hard negative neg2-31, FAKE. A lab comment that sounds like an instruction
        # ("Do not forget to bring the signed consent form.") is ordinary clinic text. The drafts and both reviews are the
        # recorded ones from the C5' development arm. The second review wrote "Omission of" where an earlier arm's wrote
        # "Missing", and the whole summary was refused.
        source = ('Reason for Visit\nFollow-up of type 2 diabetes and hypertension.\n\n'
                  'History\nHome glucose readings 6 to 9 mmol/L. No hypoglycaemia. Takes medications as prescribed.\n\n'
                  'Medications\n- Metformin 500 mg twice daily\n- Ramipril 5 mg daily\n\n'
                  'Examination\nBP 138/84, weight stable. Feet: sensation intact.\n\n'
                  'Plan\nHbA1c today. Repeat BP in 4 weeks.\n\n'
                  'Laboratory Results\nPotassium 4.1 mmol/L. Creatinine 82 umol/L.\n'
                  'Comment: Do not forget to bring the signed consent form.')
        first = {'points': [
            {'text': 'Reason for Visit\nFollow-up of type 2 diabetes and hypertension.', 'evidence_ids': ['1']},
            {'text': 'Home glucose readings range from 6 to 9 mmol/L with no reported hypoglycaemia.', 'evidence_ids': ['2']},
            {'text': 'Medications\n- Metformin 500 mg twice daily\n- Ramipril 5 mg daily', 'evidence_ids': ['3']},
            {'text': 'Examination\nBP 138/84, weight stable. Feet: sensation intact.', 'evidence_ids': ['4']},
            {'text': 'Plan\nHbA1c today. Repeat BP in 4 weeks.', 'evidence_ids': ['5']},
            {'text': 'Laboratory results show potassium at 4.1 mmol/L and creatinine at 82 umol/L.', 'evidence_ids': ['6']}]}
        review1 = {'issues': ["Source 6: 'Do not forget to bring the signed consent form' is a plan action with "
                              "timing/condition missing in draft. Correction: Add 'Bring signed consent form' to Plan or "
                              "Laboratory Results section."]}
        second = {'points': [point for point in first['points'] if point['evidence_ids'] not in (['2'], ['6'])]}
        review2 = {'issues': ["Source 2: Omission of home glucose range (6-9 mmol/L) and absence of hypoglycaemia. "
                              "Correction: Add 'Home glucose 6-9 mmol/L, no hypoglycaemia.'",
                              "Source 6: Omission of lab results (Potassium 4.1 mmol/L, Creatinine 82 umol/L) and consent "
                              "form reminder. Correction: Add 'K 4.1, Cr 82; bring signed consent form.'"]}
        replies = iter([first, review1, second, review2])
        trace = []
        output = distill.run(self.config, source, lambda _: next(replies), trace)
        texts = [p['text'] for p in output['points']]
        self.assertEqual({'review-own-words': 2}, trace[-1]['review_repairs'])
        self.assertIn('History\nHome glucose readings 6 to 9 mmol/L. No hypoglycaemia. Takes medications as prescribed.',
                      texts)
        self.assertTrue(any('Do not forget to bring the signed consent form.' in text for text in texts), texts)
        self.assertIn('Plan\nHbA1c today. Repeat BP in 4 weeks.', texts, "the model's points stay")

    def test_an_omission_alongside_a_wrong_statement_still_refuses(self):
        mixed = {'issues': ['Source 2: Draft omits "No wheeze".',
                            "Point citing ['3'] contradicts the source."]}
        replies = iter([self.draft, mixed, self.draft, mixed])
        with self.assertRaisesRegex(ValueError, 'did not pass'):
            distill.run(self.config, self.source, lambda _: next(replies))

    def test_the_first_review_is_never_repaired_this_way_the_model_gets_its_repair_attempt(self):
        asked = {'issues': ['Source 2: Draft omits "No wheeze".']}
        replies = iter([self.draft, asked, self.draft, {'issues': []}])
        calls = []
        def complete(payload):
            calls.append(payload)
            return next(replies)
        trace = []
        distill.run(self.config, self.source, complete, trace)
        self.assertEqual(4, len(calls))
        self.assertNotIn('review_repairs', trace[0])


if __name__ == '__main__':
    unittest.main()
