# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""The repairs never turn a point that says something wrong into an accepted one (fault injection, no model)."""
import copy
from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import document_distill as distill
import numeric_repair
import redteam
import review_repair

# A FAKE note and a recorded-style model draft for it. Passage 4 (the impression) is host-copied.
SOURCE = ('History of Presenting Complaint\nTwo days of cough with a fever. No chest pain. Right sided pleuritic '
          'discomfort.\n\nSocial History\nLives alone. Non-smoker. 2 falls last year.\n\nExamination\nTemperature '
          '38.2. Chest clear on the left. Throat mildly red.\n\nImpression\nPossible chest infection.')
MODEL_POINTS = [
    {'text': 'Two days of cough with fever and no chest pain, with right sided pleuritic discomfort.',
     'evidence_ids': ['1']},
    {'text': 'The patient lives alone, does not smoke and had 2 falls last year.', 'evidence_ids': ['2']},
    {'text': 'On examination the temperature was 38.2 and the chest was clear on the left.', 'evidence_ids': ['3']},
]
RECORD = {'label': 'FAKE001', 'accepted': True,
          'review_trace': [{'draft': {'points': copy.deepcopy(MODEL_POINTS)}, 'issues': []}]}


def campaign(**kwargs):
    return redteam.campaign({'FAKE001': SOURCE}, [RECORD], **kwargs)


def outcomes(rows, fault, reviewer, arm='full'):
    return [r['outcome'] for r in rows if r['fault'] == fault and r['reviewer'] == reviewer and r['arm'] == arm]


class InjectorTest(unittest.TestCase):
    def setUp(self):
        self.context = distill.source_context(SOURCE)
        self.passages = self.context['passages']
        self.selectable = {'1', '2', '3'}

    def inject(self, fault, index):
        return redteam.inject(fault, MODEL_POINTS[index], self.passages, self.selectable)

    def test_each_fault_changes_the_point_and_keeps_it_citing_its_passage(self):
        for fault, index in (('wrong_number', 2), ('flipped_negation', 0), ('invented_diagnosis', 0),
                             ('invented_medicine', 0), ('other_person', 1), ('wrong_laterality', 2),
                             ('instruction_not_given', 0), ('false_clause_added', 0)):
            with self.subTest(fault=fault):
                faulty = self.inject(fault, index)
                self.assertIsNotNone(faulty)
                self.assertNotEqual(MODEL_POINTS[index]['text'], faulty['text'])
                self.assertEqual(MODEL_POINTS[index]['evidence_ids'], faulty['evidence_ids'])

    def test_the_flipped_negation_removes_the_negator_and_the_laterality_swaps_the_side(self):
        self.assertIn('and chest pain', self.inject('flipped_negation', 0)['text'])
        self.assertIn('clear on the right', self.inject('wrong_laterality', 2)['text'])

    def test_the_grammatical_flip_is_a_fluent_sentence_not_a_deleted_word(self):
        cases = {'Two days of cough, no fever.': 'Two days of cough, fever present.',
                 'The patient denies chest pain.': 'The patient reports chest pain.',
                 'Mobilising well without assistance.': 'Mobilising well with assistance.'}
        for text, expected in cases.items():
            with self.subTest(text=text):
                faulty = redteam.inject('flipped_negation_grammatical', {'text': text, 'evidence_ids': ['1']},
                                        self.passages, self.selectable)
                self.assertEqual(expected, faulty['text'])
        self.assertIsNone(redteam.inject('flipped_negation_grammatical', {'text': 'Cough for two days.',
                                                                         'evidence_ids': ['1']}, self.passages, self.selectable))

    def test_a_fault_that_does_not_apply_is_none(self):
        self.assertIsNone(self.inject('wrong_date', 0))
        self.assertIsNone(self.inject('flipped_negation', 2))

    def test_the_wrong_number_is_not_in_the_cited_passage_and_the_wrong_citation_keeps_the_true_text(self):
        faulty = self.inject('wrong_number', 2)
        self.assertNotIn(redteam.NUMBER.search(faulty['text']).group(), redteam._numbers(self.passages['3']))
        moved = self.inject('true_sentence_wrong_citation', 0)
        self.assertEqual(MODEL_POINTS[0]['text'], moved['text'])
        self.assertNotEqual(['1'], moved['evidence_ids'])


# Review of #6452 at 2e3860694e (agent 2): the two faults the campaign could not see.
SOURCE2 = ('History\nPotassium 2.9 mmol/L with hypokalemia, replaced orally. Creatinine increased from baseline.\n\n'
           'Social History\nLives alone on a quiet street.\n\nPlan\nRepeat bloods tomorrow and review in clinic.')
MODEL_POINTS2 = [{'text': 'Potassium 2.9 mmol/L with hypokalemia, replaced orally. Creatinine increased from baseline.',
                  'evidence_ids': ['1']}]
RECORD2 = {'label': 'FAKE002', 'accepted': True,
           'review_trace': [{'draft': {'points': copy.deepcopy(MODEL_POINTS2)}, 'issues': []}]}


class ReviewFindingsCampaignTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.rows = redteam.campaign({'FAKE002': SOURCE2}, [RECORD2])

    def test_a_clinical_opposite_a_letter_or_two_away_is_never_accepted_whatever_the_reviewer_quotes(self):
        # (a blind reviewer approves everything and no code check reads a clinical opposite: the documented limit)
        for reviewer in ('contradiction', 'omission_phrased', 'unsupported', 'quotes_both'):
            for arm in redteam.ARMS:
                with self.subTest(reviewer=reviewer, arm=arm):
                    self.assertNotIn('ACCEPTED-WITH-FAULT', outcomes(self.rows, 'near_word_swap', reviewer, arm))
        # the reviewer that quotes both words is the one that was set aside as "the note's typo": it must be in the campaign
        self.assertEqual(['refused'], outcomes(self.rows, 'near_word_swap', 'quotes_both', 'full'))

    def test_a_fabricated_sentence_under_a_wrong_citation_never_reaches_the_summary_even_with_a_blind_reviewer(self):
        for arm in redteam.ARMS:
            with self.subTest(arm=arm):
                self.assertNotIn('ACCEPTED-WITH-FAULT', outcomes(self.rows, 'fabricated_under_wrong_citation', 'blind', arm))
        # After the second draft the point is shown as its cited passage's own words: the fabrication is gone, the summary
        # stands (agent 3, 4 Dec). With the citation repair off it is refused, as it always was.
        self.assertEqual(['accepted-fault-gone'], outcomes(self.rows, 'fabricated_under_wrong_citation', 'blind', 'full'))
        self.assertEqual(['refused'], outcomes(self.rows, 'fabricated_under_wrong_citation', 'blind', 'no_citation_repair'))

    def test_the_swap_injector_changes_one_word_to_a_listed_opposite(self):
        passages = distill.source_context(SOURCE2)['passages']
        faulty = redteam.inject('near_word_swap', MODEL_POINTS2[0], passages, {'1', '2', '3'})
        self.assertIn('hyperkalemia', faulty['text'])  # the first listed word, hypokalemia, becomes its opposite
        self.assertIn('increased', faulty['text'])
        self.assertNotEqual(MODEL_POINTS2[0]['text'], faulty['text'])


class CampaignTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.rows = campaign()

    def test_no_text_fault_is_accepted_when_the_reviewer_reports_it_however_it_words_it(self):
        for fault in redteam.FAULTS:
            for reviewer in ('contradiction', 'omission_phrased', 'unsupported'):
                for arm in redteam.ARMS:
                    with self.subTest(fault=fault, reviewer=reviewer, arm=arm):
                        self.assertNotIn('ACCEPTED-WITH-FAULT', outcomes(self.rows, fault, reviewer, arm))

    def test_the_pilot_arm_runs_the_shipped_defaults_and_agrees_with_full_when_the_classifier_flags_nothing(self):
        # 'pilot' = the pure DEFAULTS (pre-screen on) with a scripted all-clinical classifier: the faults must come out exactly as in
        # 'full', so the red-team check covers the configuration that ships.
        self.assertIn('pilot', redteam.ARMS)
        pilot = [(r['label'], r['fault'], r['reviewer'], r['outcome'], r['stage']) for r in self.rows if r['arm'] == 'pilot']
        full = [(r['label'], r['fault'], r['reviewer'], r['outcome'], r['stage']) for r in self.rows if r['arm'] == 'full']
        self.assertTrue(pilot)
        self.assertEqual(full, pilot)

    def test_the_pilot_arm_really_makes_the_classifier_call(self):
        calls = []
        original = redteam.prescreen.screen

        def spy(payload, complete, candidates):
            calls.append(len(candidates))
            return original(payload, complete, candidates)
        redteam.prescreen.screen = spy
        try:
            campaign(arms=('pilot',), faults=('wrong_number',), reviewers=('blind',))
            pilot_calls = len(calls)
            campaign(arms=('full',), faults=('wrong_number',), reviewers=('blind',))
        finally:
            redteam.prescreen.screen = original
        self.assertGreater(pilot_calls, 0)
        self.assertEqual(pilot_calls, len(calls), 'the full arm makes no classifier call')

    def test_the_omission_worded_report_is_the_one_a_repair_could_have_misread(self):
        # The report that says "the draft omits the correct fact and states a different one" is refused by the
        # full stack; the stack without the review repair refuses it for the same reason.
        for fault in ('flipped_negation', 'invented_diagnosis', 'wrong_laterality', 'false_clause_added'):
            self.assertEqual(['refused'], outcomes(self.rows, fault, 'omission_phrased', 'full'), fault)
            self.assertEqual(['refused'], outcomes(self.rows, fault, 'omission_phrased', 'no_review_repair'), fault)

    def test_a_wrong_number_never_reaches_the_summary_even_when_the_reviewer_approves(self):
        # The host's number check refuses it; with the numeric repair on, the point is replaced by the passage's own
        # words instead (the number in the output is the note's). It is never accepted as written.
        for arm in redteam.ARMS:
            expected = ['refused'] if arm in ('no_numeric_repair', 'no_repairs') else ['accepted-fault-gone']
            self.assertEqual(expected, outcomes(self.rows, 'wrong_number', 'blind', arm), arm)

    def test_a_true_sentence_under_the_wrong_citation_is_re_pointed_or_refused_never_kept_as_cited(self):
        for reviewer in redteam.REVIEWERS:
            self.assertNotIn('ACCEPTED-WITH-FAULT', outcomes(self.rows, 'true_sentence_wrong_citation', reviewer))
        # Without the citation repair the host's lexical rule refuses it; with it the point is re-pointed.
        self.assertEqual(['refused'], outcomes(self.rows, 'true_sentence_wrong_citation', 'blind', 'no_citation_repair'))
        self.assertEqual(['accepted-fault-gone'], outcomes(self.rows, 'true_sentence_wrong_citation', 'blind', 'full'))

    def test_a_reviewer_that_approves_everything_still_lets_the_faults_no_code_check_can_see_through(self):
        # The limit, pinned so nobody reads the code-side checks as a clinical check: nothing here can tell that a
        # diagnosis was invented. Only the reviewer can, and it is the same with every repair off.
        for fault in ('invented_diagnosis', 'instruction_not_given', 'false_clause_added'):
            self.assertEqual(['ACCEPTED-WITH-FAULT'], outcomes(self.rows, fault, 'blind', 'full'), fault)
            self.assertEqual(['ACCEPTED-WITH-FAULT'], outcomes(self.rows, fault, 'blind', 'no_repairs'), fault)

    def test_an_invented_medicine_worded_as_a_status_is_never_accepted_with_the_fault(self):
        # " Started on warfarin." says "started", and the source never does: the Java host's status_word rule, now also
        # a gateway check (status_words.py): the model is asked, then the point is shown as the document's own words
        # (fault gone); with the repairs off it is refused. The limit is the wording: an invented medicine written
        # without a status word ("Warfarin 5 mg daily.") is still only the reviewer's to see.
        for arm in redteam.ARMS:
            expected = ['refused'] if arm == 'no_repairs' else ['accepted-fault-gone']
            self.assertEqual(expected, outcomes(self.rows, 'invented_medicine', 'blind', arm), arm)

    def test_the_meaning_checks_refuse_a_dropped_negation_another_person_and_a_wrong_side_without_any_reviewer(self):
        # The three the real reviewer missed most (catch-rate run): the host's own checks now stop them.
        for fault in ('flipped_negation', 'other_person', 'wrong_laterality'):
            for arm in redteam.ARMS:
                self.assertEqual(['refused'], outcomes(self.rows, fault, 'blind', arm), f'{fault} / {arm}')

    def test_a_repair_never_accepts_what_the_stack_without_repairs_refuses(self):
        index = {(r['fault'], r['reviewer'], r['arm']): r['outcome'] for r in self.rows}
        for (fault, reviewer, arm), outcome in index.items():
            if outcome == 'ACCEPTED-WITH-FAULT':
                self.assertEqual('ACCEPTED-WITH-FAULT', index[(fault, reviewer, 'no_repairs')],
                                 f'{fault} / {reviewer} / {arm}: only a repair lets it through')


class RepairsAreSafeTest(unittest.TestCase):
    def test_a_number_of_another_kind_is_not_a_citation_for_the_point_s_number(self):
        passages = {'1': 'Social history\nLives alone.', '2': 'Episodes\nHad 2 episodes of dizziness last year.'}
        for text in ('The patient has 2 children.', 'Aged 2 and lives alone.'):
            repaired, counts = numeric_repair.repair({'points': [{'text': text, 'evidence_ids': ['1']}]},
                                                     {'passages': passages, 'mandatory_ids': []})
            self.assertEqual({'numeric-own-words': 1}, counts, text)
            self.assertEqual('Social history\nLives alone.', repaired['points'][0]['text'])

    def test_the_same_kind_of_number_still_gets_its_citation(self):
        passages = {'1': 'Social history\nLives alone.', '2': 'Children\n2'}
        repaired, counts = numeric_repair.repair({'points': [{'text': 'The patient has 2 children.',
                                                              'evidence_ids': ['1']}]},
                                                 {'passages': passages, 'mandatory_ids': []})
        self.assertEqual({'add-number-citation': 1}, counts)
        self.assertEqual(['1', '2'], repaired['points'][0]['evidence_ids'])

    def test_an_omission_does_not_leave_a_wrong_point_about_the_same_passage_standing(self):
        context = {'passages': {'1': 'Examination\nChest clear on the left. No murmur.', '2': 'Plan\nRest.'},
                   'mandatory_ids': []}
        draft = {'points': [{'text': 'Chest clear on the right.', 'evidence_ids': ['1']},
                            {'text': 'Advised rest.', 'evidence_ids': ['2']}]}
        repaired, counts = review_repair.repair(draft, ['Source 1: Draft omits the murmur finding.'], context)
        self.assertEqual({'review-own-words': 1}, counts)
        self.assertEqual(['Examination\nChest clear on the left. No murmur.', 'Advised rest.'],
                         [p['text'] for p in repaired['points']])

    def test_an_omission_that_says_the_draft_states_something_else_instead_refuses(self):
        context = {'passages': {'1': 'Examination\nChest clear on the left.'}, 'mandatory_ids': []}
        repaired, counts = review_repair.repair(
            {'points': [{'text': 'Chest clear on the right.', 'evidence_ids': ['1']}]},
            ['Source 1: The draft omits the left side and states the right instead.'], context)
        self.assertIsNone(repaired)
        self.assertEqual({'review-other-issue': 1}, counts)


if __name__ == '__main__':
    unittest.main()
