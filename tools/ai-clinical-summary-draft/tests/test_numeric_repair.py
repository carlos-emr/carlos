# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""A point whose number its citations do not hold costs that point, not the summary (offline, no model)."""
import copy
import json
from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import document_distill as distill
import numeric_repair
import openrouter_agent as agent

# FAKE note: the age is in its own passage, the rest of the point is in the social history.
SOURCE = ('Age\n43\n\nSocial history\nLives alone and walks daily.\n\n'
          'Plan\nReview in 2 weeks with CRP 56 repeat and 2 weeks of rest.')


def context(source=SOURCE):
    return distill.source_context(source)


class RepairTest(unittest.TestCase):
    def setUp(self):
        self.context = context()
        self.passages = self.context['passages']
        self.by_text = {text: ref for ref, text in self.passages.items()}

    def ref(self, start):
        return next(ref for text, ref in self.by_text.items() if text.startswith(start))

    def point(self, text, *refs):
        return {'text': text, 'evidence_ids': list(refs)}

    def test_a_number_in_exactly_one_other_passage_with_the_point_supported_there_is_re_pointed(self):
        age = self.ref('Age')
        social = self.ref('Social')
        draft = {'points': [self.point('Lives alone and walks daily.', social),
                            self.point('Age 43', social)]}
        # The point's words are not in the age passage ("Age"): not re-pointable, shown as the document's words.
        repaired, counts = numeric_repair.repair(draft, self.context)
        self.assertEqual({'numeric-own-words': 1}, counts)
        self.assertEqual(self.passages[social].strip(), repaired['points'][1]['text'])
        self.assertEqual([social], repaired['points'][1]['evidence_ids'])
        self.assertEqual(draft['points'][0], repaired['points'][0])
        self.assertNotEqual(age, repaired['points'][1]['evidence_ids'][0])
        # A point whose own words ARE in the other passage is re-pointed, text untouched.
        passages = {'1': 'Triage\nSeen today by the nurse.',
                    '2': 'Presenting complaint\nShortness of breath for 12 days.'}
        point = {'text': 'Shortness of breath for 12 days.', 'evidence_ids': ['1']}
        repaired, counts = numeric_repair.repair(
            {'points': [point]}, {'passages': passages, 'mandatory_ids': []})
        self.assertEqual({'renumber-citation': 1}, counts)
        self.assertEqual(point['text'], repaired['points'][0]['text'])
        self.assertEqual(['2'], repaired['points'][0]['evidence_ids'])

    def test_a_number_in_two_or_more_other_passages_is_never_re_pointed(self):
        passages = {'1': 'Lives alone.', '2': 'Seen for 2 weeks of pain.', '3': 'Plan for 2 weeks of rest.'}
        repaired, counts = numeric_repair.repair(
            {'points': [{'text': 'pain for 2 weeks', 'evidence_ids': ['1']}]},
            {'passages': passages, 'mandatory_ids': []})
        self.assertEqual({'numeric-own-words': 1}, counts)
        self.assertEqual(['1'], repaired['points'][0]['evidence_ids'])
        self.assertEqual('Lives alone.', repaired['points'][0]['text'])

    def test_a_number_in_no_passage_never_reaches_the_output(self):
        passages = {'1': 'Possible infection.', '2': 'Start drug A 1 mg daily.'}
        repaired, counts = numeric_repair.repair(
            {'points': [{'text': 'Possible infection for 99 days.', 'evidence_ids': ['1']}]},
            {'passages': passages, 'mandatory_ids': []})
        self.assertEqual({'numeric-own-words': 1}, counts)
        self.assertNotIn('99', json.dumps(repaired))

    def test_numbers_that_sit_in_different_other_passages_are_not_re_pointed(self):
        passages = {'1': 'Lives alone and walks.', '2': 'Aged 43.', '3': 'CRP 56.'}
        repaired, counts = numeric_repair.repair(
            {'points': [{'text': 'Lives alone and walks, 43, CRP 56', 'evidence_ids': ['1']}]},
            {'passages': passages, 'mandatory_ids': []})
        self.assertEqual({'numeric-own-words': 1}, counts)

    def test_a_whole_number_is_not_a_digit_inside_another_number(self):
        passages = {'1': 'Seen today.', '2': 'Dose 150 mg daily.'}
        self.assertIsNone(numeric_repair.single_other_passage({'15'}, {'1'}, passages))

    def test_a_required_passage_stays_cited_when_a_point_is_re_pointed(self):
        passages = {'1': 'Review of the old note.', '2': 'Review 7 days.'}
        repaired, counts = numeric_repair.repair(
            {'points': [{'text': 'Review 7 days', 'evidence_ids': ['1']}]},
            {'passages': passages, 'mandatory_ids': ['1']})
        self.assertEqual({'renumber-citation': 1}, counts)
        self.assertEqual(['2', '1'], repaired['points'][0]['evidence_ids'])

    def test_own_words_that_do_not_fit_a_point_leave_it_out_and_say_so(self):
        passages = {'1': 'x' * 1500, '2': 'y' * 1500}
        repaired, counts = numeric_repair.repair(
            {'points': [{'text': 'x 5', 'evidence_ids': ['1', '2']}]},
            {'passages': passages, 'mandatory_ids': []})
        self.assertEqual({'numeric-left-out': 1}, counts)
        self.assertEqual([], repaired['points'])

    def test_a_point_that_is_fine_and_the_input_are_left_as_they_were(self):
        draft = {'points': [{'text': 'Review in 2 weeks', 'evidence_ids': ['1']}]}
        before = copy.deepcopy(draft)
        repaired, counts = numeric_repair.repair(draft, {'passages': {'1': 'Review in 2 weeks.'},
                                                         'mandatory_ids': []})
        self.assertEqual({}, counts)
        self.assertEqual(before, draft)
        self.assertEqual(before, repaired)


class RunTest(unittest.TestCase):
    def setUp(self):
        self.source = 'Impression\nPossible infection.\n\nPlan\nStart drug A 1 mg daily if needed.'
        self.config = dict(agent.DEFAULTS, api_key='test-key-never-a-real-secret', provider='parasail')
        self.good = {'points': [
            {'text': 'Possible infection.', 'evidence_ids': ['1']},
            {'text': 'Plan: start drug A 1 mg daily if needed.', 'evidence_ids': ['2']}]}
        self.wrong = copy.deepcopy(self.good)
        self.wrong['points'][0] = {'text': 'Possible infection for 99 days.', 'evidence_ids': ['1']}
        self.calls = []

    def complete_with(self, replies):
        replies = iter(replies)

        def complete(payload):
            self.calls.append(copy.deepcopy(payload))
            return copy.deepcopy(next(replies))
        return complete

    def test_the_model_repairs_first_and_the_mechanical_repair_comes_only_after_it_failed(self):
        trace = []
        result = distill.run(self.config, self.source, self.complete_with(
            [self.wrong, {'issues': []}, self.good, {'issues': []}]), trace)
        self.assertEqual(4, len(self.calls))
        self.assertEqual('Possible infection.', result['points'][0]['text'])
        self.assertNotIn('repairs', trace[0])
        self.assertEqual({}, trace[1].get('repairs', {}))

    def test_a_number_still_unsupported_after_the_models_repair_costs_the_point_not_the_summary(self):
        trace = []
        result = distill.run(self.config, self.source, self.complete_with(
            [self.wrong, {'issues': []}, self.wrong, {'issues': []}]), trace)
        self.assertEqual(4, len(self.calls))
        self.assertEqual(2, len(result['points']))
        self.assertNotIn('99', json.dumps(result))
        self.assertEqual('Impression\nPossible infection.', result['points'][0]['text'])
        self.assertEqual({'numeric-own-words': 1}, trace[1]['repairs'])
        self.assertFalse(trace[1]['issues'])
        # The review sees the repaired draft, never the one with the invented number.
        review = json.loads(self.calls[3]['messages'][1]['content'])
        self.assertNotIn('99', json.dumps(review['draft']))
        self.assertEqual([], review['host_issues'])

    def test_the_repair_never_overrides_the_reviews_own_issues(self):
        with self.assertRaisesRegex(ValueError, 'review did not pass'):
            distill.run(self.config, self.source, self.complete_with(
                [self.wrong, {'issues': []}, self.wrong, {'issues': ['Missing relevant source fact.']}]))

    def test_other_mechanical_issues_still_refuse(self):
        no_citation = copy.deepcopy(self.wrong)
        no_citation['points'] = no_citation['points'][:1]  # passage 2 (required) is not cited
        with self.assertRaisesRegex(ValueError, 'review did not pass'):
            distill.run(self.config, self.source, self.complete_with(
                [no_citation, {'issues': []}, no_citation, {'issues': []}]))


if __name__ == '__main__':
    unittest.main()
