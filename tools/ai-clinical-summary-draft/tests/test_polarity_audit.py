# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""The narrow polarity audit: the model reads polarity, the code compares (scripted model, FAKE text)."""
import json
from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import document_distill as distill
import openrouter_agent as agent
import polarity_audit
import review_repair

POINTS = [{'text': 'Two days of cough with chest pain.', 'evidence_ids': ['1']},
          {'text': 'No fever.', 'evidence_ids': ['2']},
          {'text': 'Plan: rest.', 'evidence_ids': ['3']}]
PASSAGES = {'1': 'History\nTwo days of cough. No chest pain.', '2': 'Fever\nNo fever.', '3': 'Plan\nRest.'}


def reply(*entries):
    return {'points': [{'index': i, 'findings': [
        {'finding': f, 'point_status': p, 'source_status': s} for f, p, s in findings]} for i, findings in entries]}


class ContentTest(unittest.TestCase):
    def test_only_generated_points_are_sent_with_the_passages_they_cite(self):
        rows = polarity_audit.content(POINTS, PASSAGES, protected={'3'})
        self.assertEqual([0, 1], [r['index'] for r in rows['points']])
        self.assertEqual([PASSAGES['1']], rows['points'][0]['cited_passages'])


class IssuesTest(unittest.TestCase):
    def test_a_point_that_affirms_what_the_source_negates_is_an_issue_and_the_reverse_too(self):
        found = polarity_audit.issues(reply((0, [('chest pain', 'affirmed', 'negated')]),
                                            (1, [('fever', 'negated', 'affirmed')])), POINTS)
        self.assertEqual(2, len(found))
        self.assertIn('contradicts the source', found[0])
        self.assertIn('chest pain', found[0])

    def test_agreement_silence_and_both_ways_are_never_issues(self):
        for source in ('negated', 'not_stated', 'both'):
            self.assertEqual([], polarity_audit.issues(reply((1, [('fever', 'negated', source)])), POINTS), source)
        self.assertEqual([], polarity_audit.issues(reply((0, [('cough', 'affirmed', 'affirmed')])), POINTS))
        self.assertEqual([], polarity_audit.issues(reply((0, [('chest pain', 'affirmed', 'both')])), POINTS))
        self.assertEqual([], polarity_audit.issues(reply((0, [('chest pain', 'affirmed', 'not_stated')])), POINTS))

    def test_an_unreadable_or_out_of_range_reply_gives_no_issue_and_never_raises(self):
        for bad in (None, 'text', {}, {'points': 'x'}, {'points': [{'index': 99, 'findings': []}]},
                    {'points': [{'index': 0}]}, {'points': [{'index': 0, 'findings': [{'finding': 'x'}]}]}):
            self.assertEqual([], polarity_audit.issues(bad, POINTS))

    def test_the_issue_is_never_read_by_the_review_repair_as_an_omission(self):
        issue = polarity_audit.issues(reply((0, [('chest pain', 'affirmed', 'negated')])), POINTS)[0]
        self.assertEqual('other', review_repair.kind(issue, PASSAGES))


class RunTest(unittest.TestCase):
    def setUp(self):
        self.config = dict(agent.DEFAULTS, api_key='test-key-never-a-real-secret')
        self.source = ('History\nTwo days of cough. No chest pain.\n\nExamination\nChest clear.\n\n'
                       'Impression\nPossible chest infection.')
        self.flipped = {'points': [{'text': 'Two days of cough with chest pain.', 'evidence_ids': ['1']},
                                   {'text': 'Chest clear.', 'evidence_ids': ['2']}]}
        self.good = {'points': [{'text': 'Two days of cough and no chest pain.', 'evidence_ids': ['1']},
                                {'text': 'Chest clear.', 'evidence_ids': ['2']}]}
        polarity_audit.ENABLED = True

    def tearDown(self):
        polarity_audit.ENABLED = False

    def run_with(self, drafts, audits):
        calls, drafts, audits = [], iter(drafts), iter(audits)

        def complete(payload):
            schema = payload['response_format']['json_schema']['schema']
            calls.append('polarity' if 'points' in schema['properties'] and 'issues' not in schema['properties']
                         and 'findings' in json.dumps(schema) else 'review' if 'issues' in schema['properties']
                         else 'draft')
            if calls[-1] == 'polarity':
                return next(audits)
            return {'issues': []} if calls[-1] == 'review' else next(drafts)
        return complete, calls

    def test_a_dropped_negation_the_general_review_missed_refuses_when_the_model_does_not_fix_it(self):
        bad = reply((0, [('chest pain', 'affirmed', 'negated')]))
        complete, calls = self.run_with([self.flipped, self.flipped], [bad, bad])
        with self.assertRaisesRegex(ValueError, 'did not pass'):
            distill.run(self.config, self.source, complete, protect=True)
        self.assertEqual(['draft', 'review', 'polarity', 'draft', 'review', 'polarity'], calls)

    def test_the_model_gets_its_repair_attempt_and_a_fixed_point_is_accepted(self):
        bad = reply((0, [('chest pain', 'affirmed', 'negated')]))
        fine = reply((0, [('chest pain', 'negated', 'negated')]))
        complete, calls = self.run_with([self.flipped, self.good], [bad, fine])
        output = distill.run(self.config, self.source, complete, protect=True)
        self.assertIn('no chest pain', output['points'][0]['text'])

    def test_it_is_off_by_default_and_adds_no_call(self):
        polarity_audit.ENABLED = False
        complete, calls = self.run_with([self.good], [])
        distill.run(self.config, self.source, complete, protect=True)
        self.assertEqual(['draft', 'review'], calls)


if __name__ == '__main__':
    unittest.main()
