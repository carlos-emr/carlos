# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""The first draft's structural failures: a point citing a passage that shares no word with it gets the model's one repair
attempt, and an empty draft is refused with its own reason; FAKE text only, no model."""
import copy
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import document_distill as distill  # noqa: E402
import openrouter_agent as agent  # noqa: E402

SOURCE = ('History\nChest pain for two days.\n\nSocial\nLives alone on a quiet street.\n\n'
          'Plan\nReview in clinic.')


class StructuralRetry(unittest.TestCase):
    def setUp(self):
        self.config = dict(agent.DEFAULTS, prescreen=False, api_key='test-key-never-a-real-secret')
        self.context = distill.source_context(SOURCE)
        self.protected = distill.protected_ids(self.context)
        self.free = [ref for ref in self.context['passages'] if ref not in self.protected]
        self.calls = []

    def run_with(self, replies):
        replies = iter(replies)
        trace = []

        def complete(payload):
            self.calls.append(copy.deepcopy(payload))
            return copy.deepcopy(next(replies))

        output = distill.run(self.config, SOURCE, complete, trace, protect=True)
        return output, trace

    def refs(self):
        history = next(ref for ref in self.free if 'Chest' in self.context['passages'][ref])
        social = next(ref for ref in self.free if 'Lives' in self.context['passages'][ref])
        return history, social

    def test_the_passages_the_tests_rely_on_are_free_not_protected(self):
        self.assertEqual(2, len(self.free), self.context['passages'])

    def test_a_point_that_cites_a_passage_sharing_no_word_is_asked_about_before_the_document_is_refused(self):
        history, social = self.refs()
        # no passage of the document holds these words, so the host's citation repair cannot re-point it
        wrong = {'points': [{'text': 'Lumbar puncture showed raised cells.', 'evidence_ids': [social]}]}
        right = {'points': [{'text': 'Lives alone on a quiet street.', 'evidence_ids': [social]}]}
        output, trace = self.run_with([wrong, right, {'issues': []}])
        self.assertTrue(any('Lives alone' in point['text'] for point in output['points']))
        self.assertIn(distill.LEXICAL_ISSUE, trace[0]['issues'][0])
        self.assertEqual(1, len(trace[0]['issues']))
        retry = self.calls[1]
        self.assertIn(distill.LEXICAL_ISSUE, retry['messages'][1]['content'])  # the model is shown the issue

    def test_a_second_draft_that_still_cites_the_wrong_passage_shows_that_passage_as_its_own_words(self):
        history, social = self.refs()
        wrong = {'points': [{'text': 'Lumbar puncture showed raised cells.', 'evidence_ids': [social]}]}
        # Until 4 Dec this refused the document ("lexical support"); the point is now the passage's own words (agent 3).
        output, trace = self.run_with([wrong, wrong, {'issues': []}])
        texts = [p['text'] for p in output['points']]
        self.assertFalse(any('Lumbar' in t for t in texts + [output['overview']]))
        self.assertIn(self.context['passages'][social].strip(), texts)
        self.assertEqual({'lexical-own-words': 1}, trace[1]['lexical'])

    def test_a_draft_with_every_point_supported_makes_no_extra_model_call(self):
        history, _ = self.refs()
        good = {'points': [{'text': 'Chest pain for two days.', 'evidence_ids': [history]}]}
        self.run_with([good, {'issues': []}])
        self.assertEqual(2, len(self.calls))  # the draft and the review, nothing else

    def test_lexical_issues_names_only_the_unsupported_points_and_never_quotes_the_document(self):
        history, social = self.refs()
        draft = {'points': [{'text': 'Chest pain for two days.', 'evidence_ids': [history]},
                            {'text': 'Lumbar puncture showed raised cells.', 'evidence_ids': [social]}]}
        found = distill.lexical_issues(draft, self.context)
        self.assertEqual(1, len(found))
        self.assertIn(str([social]), found[0])
        self.assertNotIn('quiet street', found[0])

    def test_an_empty_draft_on_a_document_with_nothing_the_host_copies_is_refused_with_its_own_reason(self):
        source = 'History\nChest pain for two days.\n\nSocial\nLives alone on a quiet street.'
        context = distill.source_context(source)
        if distill.protected_ids(context):
            self.skipTest('this source has passages the host copies')
        with self.assertRaisesRegex(ValueError, 'returned no points'):
            distill.run(self.config, source, lambda payload: {'points': []}, [], protect=True)


if __name__ == '__main__':
    unittest.main()
