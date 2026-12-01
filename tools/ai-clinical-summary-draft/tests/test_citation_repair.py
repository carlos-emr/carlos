# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""A point that cites the wrong passage is re-pointed, never reworded, and only when one passage clearly holds it."""
import copy
from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import citation_repair
import document_distill as distill
import openrouter_agent as agent

# FAKE passages.
PASSAGES = {
    '1': 'Presenting complaint\nLeft knee pain after a fall.',
    '2': 'Social history\nRetired teacher. Lives with spouse. Non-smoker.',
    '3': 'On examination\nSwelling over the left knee, tenderness along the joint line, restricted flexion.',
    '4': 'Plan\nX-ray of the knee and review in clinic.',
}
SELECTABLE = {'1', '2', '3', '4'}


def draft(text, *refs):
    return {'points': [{'text': text, 'evidence_ids': list(refs)}]}


class RepairTest(unittest.TestCase):
    def test_a_point_citing_the_wrong_passage_is_pointed_at_the_one_that_holds_its_words(self):
        original = draft('Examination shows swelling, joint line tenderness and restricted flexion.', '2')
        repaired, counts = citation_repair.repair(original, PASSAGES, SELECTABLE)
        self.assertEqual({'citation-repointed': 1}, counts)
        self.assertEqual(['3'], repaired['points'][0]['evidence_ids'])
        self.assertEqual(original['points'][0]['text'], repaired['points'][0]['text'], 'the wording is never touched')
        self.assertEqual(['2'], original['points'][0]['evidence_ids'], 'the draft passed in is not changed')

    def test_a_point_that_already_shares_a_word_with_its_citation_is_left_alone(self):
        original = draft('Swelling of the knee.', '3')
        self.assertEqual((original, {}), citation_repair.repair(original, PASSAGES, SELECTABLE))

    def test_no_passage_holding_enough_of_the_words_means_no_guess(self):
        repaired, counts = citation_repair.repair(draft('Prescribed amoxicillin for the chest infection.', '2'),
                                                  PASSAGES, SELECTABLE)
        self.assertEqual({'citation-no-passage': 1}, counts)
        self.assertEqual(['2'], repaired['points'][0]['evidence_ids'])

    def test_two_passages_that_are_close_is_ambiguous_and_is_not_guessed_at(self):
        passages = dict(PASSAGES, **{'5': 'Review\nSwelling over the left knee, tenderness along the joint line.'})
        repaired, counts = citation_repair.repair(
            draft('Swelling and tenderness along the joint line.', '2'), passages, SELECTABLE | {'5'})
        self.assertEqual({'citation-ambiguous': 1}, counts)
        self.assertEqual(['2'], repaired['points'][0]['evidence_ids'])

    def test_a_host_copied_passage_is_never_a_target(self):
        repaired, counts = citation_repair.repair(
            draft('Examination shows swelling, joint line tenderness and restricted flexion.', '2'),
            PASSAGES, {'1', '2', '4'})
        self.assertEqual({'citation-no-passage': 1}, counts)
        self.assertEqual(['2'], repaired['points'][0]['evidence_ids'])

    def test_a_point_citing_several_passages_is_not_understood(self):
        repaired, counts = citation_repair.repair(draft('Swelling and flexion restricted.', '2', '4'),
                                                  PASSAGES, SELECTABLE)
        self.assertEqual({'citation-several-cited': 1}, counts)
        self.assertEqual(['2', '4'], repaired['points'][0]['evidence_ids'])


class RunTest(unittest.TestCase):
    def setUp(self):
        self.config = dict(agent.DEFAULTS, api_key='test-key-never-a-real-secret')
        self.source = ('Presenting complaint\nLeft knee pain after a fall.\n\nSocial history\nRetired teacher. '
                       'Lives with spouse. Non-smoker.\n\nOn examination\nSwelling over the left knee, tenderness '
                       'along the joint line, restricted flexion.\n\nImpression\nPossible sprain.')

    def test_a_wrong_citation_no_longer_refuses_the_document_and_the_review_still_runs(self):
        wrong = {'points': [{'text': 'Left knee pain after a fall.', 'evidence_ids': ['1']},
                            {'text': 'Examination shows swelling, joint line tenderness and restricted flexion.',
                             'evidence_ids': ['2']},
                            {'text': 'Possible sprain.', 'evidence_ids': ['4']}]}
        calls = []
        replies = iter([wrong, {'issues': []}])
        def complete(payload):
            calls.append(payload)
            return next(replies)
        trace = []
        output = distill.run(self.config, self.source, complete, trace)
        self.assertEqual({'citation-repointed': 1}, trace[0]['citations'])
        self.assertEqual(2, len(calls), 'one draft and one review: the review is not skipped')
        examination = [p for p in output['points'] if p['text'].startswith('Examination shows')][0]
        self.assertEqual(1, len(examination['evidence']))
        self.assertIn('Swelling over the left knee', examination['evidence'][0])

    def test_a_wrong_citation_no_passage_can_fix_still_refuses_as_before(self):
        wrong = {'points': [{'text': 'Prescribed amoxicillin.', 'evidence_ids': ['2']}]}
        with self.assertRaisesRegex(ValueError, 'lexical support'):
            distill.run(self.config, self.source, lambda _: wrong)


if __name__ == '__main__':
    unittest.main()
