# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""A negative the summary dropped comes back as the document's own sentence; synthetic FAKE text only."""
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import pertinent_negatives as neg  # noqa: E402

HPC = "History of Presenting Complaint\n24h hx of vomiting. Unable to tolerate oral intake. No fever, no abdo pain, no blood in vomit."
SOCIAL = "Social History\nNot recorded"
EXAM = "On Examination\nAlert, mild dehydration. Abdomen soft, non-tender, no distension. CRT <2s."
ROS = "Systems Review\nGI: no haematemesis, no melaena."
CONTEXT = {'passages': {'1': 'Patient\nFAKE Person', '2': HPC, '3': SOCIAL, '4': EXAM}}
WITH_ROS = {'passages': dict(CONTEXT['passages'], **{'5': ROS})}


def draft(*points):
    return {'points': [{'text': t, 'evidence_ids': list(ids)} for t, ids in points]}


class PertinentNegatives(unittest.TestCase):
    def test_finds_the_sentences_that_state_a_negative_and_nothing_else(self):
        self.assertEqual(neg.negatives(HPC), ['No fever, no abdo pain, no blood in vomit.'])
        self.assertEqual(neg.negatives(EXAM), ['Abdomen soft, non-tender, no distension.'])
        self.assertEqual(neg.negatives(SOCIAL), [])  # "Not recorded" records nothing

    def test_a_dropped_negative_is_added_word_for_word_citing_its_passage(self):
        before = draft(('A 13-year-old girl with a 24 hour history of vomiting.', ['2']))
        after, counts = neg.add(before, CONTEXT)
        self.assertEqual(counts, {'pertinent-negative-added': 1, 'pertinent-negative-sentences': 1})
        self.assertEqual([p['text'] for p in after['points']],
                         ['A 13-year-old girl with a 24 hour history of vomiting.',
                          'No fever, no abdo pain, no blood in vomit.'])
        self.assertEqual(after['points'][1]['evidence_ids'], ['2'])
        # nothing was removed or changed, and the draft given is untouched
        self.assertEqual(len(before['points']), 1)

    def test_a_negative_the_summary_already_says_in_one_point_is_not_added_again(self):
        said = draft(('No fever, no abdo pain and no blood in the vomiting were recorded.', ['2']))
        again, counts = neg.add(said, CONTEXT)
        self.assertEqual(counts, {})
        self.assertEqual(len(again['points']), 1)

    def test_words_spread_over_different_points_do_not_count_as_saying_it(self):
        spread = draft(('Fever is recorded.', ['2']), ('No other finding.', ['4']), ('Abdominal pain was reported.', ['2']))
        _, counts = neg.add(spread, CONTEXT)
        self.assertEqual(counts['pertinent-negative-added'], 1)

    def test_the_default_scope_is_history_and_all_adds_the_examination_too(self):
        said_nothing = draft(('A vomiting child.', ['2']))
        history, h = neg.add(said_nothing, CONTEXT)
        everything, a = neg.add(said_nothing, CONTEXT, scope='all')
        self.assertEqual(h['pertinent-negative-sentences'], 1)
        self.assertEqual(a['pertinent-negative-sentences'], 2)
        self.assertNotIn('Abdomen soft, non-tender, no distension.', [p['text'] for p in history['points']])
        self.assertIn('Abdomen soft, non-tender, no distension.', [p['text'] for p in everything['points']])

    def test_a_protected_passage_is_shown_whole_so_its_negatives_are_said(self):
        said = draft(('A vomiting child.', ['2']))
        _, protected = neg.add(said, WITH_ROS, protected=('5',), scope='all')
        # the review of systems (passage 5) is copied whole: it is not added again; the history and examination are
        self.assertEqual(protected['pertinent-negative-sentences'], 2)
        # left unprotected, the same passage's negative is added too
        _, open_ = neg.add(said, WITH_ROS, scope='all')
        self.assertEqual(open_['pertinent-negative-sentences'], 3)

    def test_points_stay_in_document_order_and_long_runs_are_split_at_five(self):
        many = 'Review of symptoms\n' + ' '.join(f'No complaint of thing{i}.' for i in range(7))
        context = {'passages': {'1': 'Patient\nFAKE', '2': many, '3': EXAM}}
        after, counts = neg.add(draft(('Summary.', ['1'])), context, scope='all')
        self.assertEqual(counts['pertinent-negative-added'], 3)  # 5 + 2 from passage 2, 1 from passage 3
        self.assertEqual([p['evidence_ids'][0] for p in after['points']], ['1', '2', '2', '3'])
        self.assertTrue(all(len(p['text']) <= neg.MAX_TEXT for p in after['points']))


class ExactGroups(unittest.TestCase):
    BULLETS = "Social History\n- Non-smoker and no alcohol consumption.\n- No recreational drug use.\n- Lives with parents."

    def test_neighbouring_sentences_are_joined_with_the_separator_the_note_has_between_them(self):
        found = ['Non-smoker and no alcohol consumption.', 'No recreational drug use.']
        # the bullets are separate lines: a space would make a text that is not in the note
        self.assertEqual(neg.exact_groups(['- Non-smoker and no alcohol consumption.'.lstrip('- ')], self.BULLETS),
                         ['Non-smoker and no alcohol consumption.'])
        groups = neg.exact_groups(found, "Social History\nNon-smoker and no alcohol consumption.\nNo recreational drug use.")
        self.assertEqual(groups, ['Non-smoker and no alcohol consumption.\nNo recreational drug use.'])
        inline = neg.exact_groups(found, "Social History\nNon-smoker and no alcohol consumption. No recreational drug use.")
        self.assertEqual(inline, ['Non-smoker and no alcohol consumption. No recreational drug use.'])

    def test_sentences_that_are_not_neighbours_stay_separate_points_and_every_text_is_in_the_note(self):
        passage = "Social History\nNon-smoker. Lives with parents. No recreational drug use."
        groups = neg.exact_groups(['Non-smoker.', 'No recreational drug use.'], passage)
        self.assertEqual(groups, ['Non-smoker.', 'No recreational drug use.'])
        for text in groups:
            self.assertIn(text, passage)

    def test_bullet_lines_become_one_point_each_when_a_dash_separates_them(self):
        passage = "Social History\n- Non-smoker and no alcohol consumption.\n- No recreational drug use."
        groups = neg.exact_groups(['Non-smoker and no alcohol consumption.', 'No recreational drug use.'], passage)
        self.assertEqual(len(groups), 2)
        for text in groups:
            self.assertIn(text, passage)


if __name__ == '__main__':
    unittest.main()
