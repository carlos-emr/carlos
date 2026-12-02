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

    def test_style_requests_are_set_aside_and_a_summary_with_nothing_else_stands_as_it_is(self):
        issues = ["Source 2: The draft includes a redundant, fragmented point that duplicates the earlier one.",
                  "Source 3: The draft includes the consultant's GMC number, which is not a clinical handover fact.",
                  "Source 3: The draft retains the typo 'Tseps' from the source."]
        repaired, counts = review_repair.repair(DRAFT, issues, CONTEXT)
        self.assertEqual({'review-style-set-aside': 3}, counts)
        self.assertEqual(DRAFT, repaired)

    def test_a_typo_that_is_in_the_source_is_the_sources_and_one_the_model_made_is_not(self):
        passages = dict(PASSAGES, **{'5': 'Orders\nStar IV cefuroxime. Admision at noon.'})
        context = {'passages': passages, 'mandatory_ids': []}
        in_source = ["Point citing ['5'] contains a typo 'Star' instead of 'Start' for the antibiotic plan.",
                     "Source 5: Typo in draft 'Admision' should be 'Admission'."]
        for issue in in_source:
            with self.subTest(issue=issue):
                repaired, counts = review_repair.repair(DRAFT, [issue], context)
                self.assertEqual({'review-style-set-aside': 1}, counts)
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
        for issue in ("Source 19: Plan item 2 states 'Star IV cefuroxime...'. The draft must correct 'Star' to 'Start' as this "
                      "is a clear transcription error in the source text.",
                      "Source 19: Plan item 2 states 'pre-po antibiotics'. The draft must correct 'pre-po' to 'pre-op' as "
                      "'pre-po' is a clear typo in the source text.",
                      "Point citing ['19'] contains the error 'Star' instead of 'Start'; source text has 'Star' but this is a "
                      "generated draft error requiring correction to 'Start'."):
            with self.subTest(issue=issue[:40]):
                repaired, counts = review_repair.repair(DRAFT, [issue], context)
                self.assertEqual({'review-style-set-aside': 1}, counts)
        # a long quoted phrase (over 40 characters) must not throw the quote pairs off
        long = ("Source 19: Plan item 2 states 'Star IV cefuroxime... as pre-po antibiotics'. The draft must correct 'Star' to "
                "'Start' and 'pre-po' to 'pre-op' to accurately reflect the intended medical instruction.")
        repaired, counts = review_repair.repair(DRAFT, [long], context)
        self.assertEqual({'review-style-set-aside': 1}, counts)
        # left for right differs by more than two letters: a change of meaning, never a spelling
        sides = {'passages': {'19': 'Plan\nLeft knee. Right ankle.'}, 'mandatory_ids': []}
        repaired, counts = review_repair.repair(
            DRAFT, ["Point citing ['19'] contains the error 'left' instead of 'right'; fix it."], sides)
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
        repaired, counts = review_repair.repair(DRAFT, [issue], CONTEXT)
        self.assertEqual({'review-style-set-aside': 1}, counts)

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
