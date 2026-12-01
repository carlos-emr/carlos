# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""The details a paraphrase compressed come back as the note's own sentences; synthetic FAKE text only."""
import copy
import inspect
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import section_sentences as sections  # noqa: E402

HPC = "History of Presenting Complaint\n24h hx of vomiting. Unable to tolerate oral intake."
EXAM = "On Examination\nAlert, mild dehydration. Antalgic gait observed. Power 5/5 bilaterally. CRT <2s."
OBS = "Observations\nHR 112\nBP 96/60"
PLAN = ("Details of discussion\nThe patient is taking ferrous sulfate 200mg tablets twice daily. "
        "She must cease ibuprofen 48 hours prior to surgery. Referral to the dietitian. Hair is brown.")
CONTEXT = {'passages': {'1': 'Patient\nFAKE Person', '2': HPC, '3': EXAM, '4': OBS, '5': PLAN}}


def draft(*points):
    return {'points': [{'text': t, 'evidence_ids': list(ids)} for t, ids in points]}


class CriticalSentences(unittest.TestCase):
    def test_a_dose_a_must_and_a_referral_come_back_word_for_word_citing_their_passage(self):
        before = draft(('A woman before surgery.', ['5']))
        after, counts = sections.add(before, CONTEXT)
        added = [p for p in after['points'] if p['text'] != 'A woman before surgery.']
        self.assertEqual([p['text'] for p in added],
                         ['The patient is taking ferrous sulfate 200mg tablets twice daily. '
                          'She must cease ibuprofen 48 hours prior to surgery. Referral to the dietitian.'])
        self.assertEqual(added[0]['evidence_ids'], ['5'])
        self.assertEqual(counts, {'section-sentences': 3, 'section-sentence-points': 1})
        self.assertNotIn('Hair is brown', added[0]['text'])   # not a sentence anyone acts on
        # nothing the model wrote was changed or removed, and the draft given is untouched
        self.assertEqual(len(before['points']), 1)
        self.assertEqual(after['points'][0], before['points'][0])

    def test_a_sentence_one_point_already_carries_is_not_added_again(self):
        said = draft(('The patient is taking ferrous sulfate 200mg tablets twice daily; she must cease ibuprofen 48 '
                      'hours prior to surgery; referral to the dietitian.', ['5']))
        after, counts = sections.add(said, CONTEXT)
        self.assertEqual(counts, {})
        self.assertEqual(after['points'], said['points'])

    def test_a_number_the_point_lacks_is_a_sentence_it_does_not_carry(self):
        wrong_dose = draft(('The patient is taking ferrous sulfate 100mg tablets twice daily; she must cease '
                            'ibuprofen 48 hours prior to surgery; referral to the dietitian.', ['5']))
        _, counts = sections.add(wrong_dose, CONTEXT)
        self.assertEqual(counts['section-sentences'], 1)

    def test_words_spread_over_several_points_do_not_carry_a_sentence(self):
        spread = draft(('She must.', ['5']), ('cease.', ['5']), ('ibuprofen 48 hours prior.', ['5']))
        _, counts = sections.add(spread, CONTEXT)
        self.assertGreater(counts['section-sentences'], 0)

    def test_protected_passages_are_skipped_and_nothing_is_wanted_with_both_selectors_off(self):
        after, counts = sections.add(draft(('x', ['2'])), CONTEXT, protected={'5'})
        self.assertEqual(counts, {})
        self.assertEqual(len(after['points']), 1)
        self.assertEqual(sections.add(draft(('x', ['2'])), CONTEXT, critical=None)[1], {})

    def test_added_points_are_in_document_order_and_each_sentence_is_an_exact_piece_of_its_passage(self):
        after, _ = sections.add(draft(('Vomiting.', ['2']), ('Surgery.', ['5'])), CONTEXT)
        self.assertEqual([p['evidence_ids'] for p in after['points']], [['2'], ['5'], ['5']])
        for point in after['points'][2:]:
            for sentence in point['text'].split('. '):
                self.assertIn(sentence.rstrip('.'), CONTEXT['passages']['5'])


class WholeSections(unittest.TestCase):
    def test_the_examination_comes_back_whole_when_its_heading_is_chosen(self):
        before = draft(('A 13-year-old with vomiting.', ['2']), ('Mild dehydration on examination.', ['3']))
        after, counts = sections.add(before, CONTEXT, headings=sections.EXAM, critical=None)
        added = [p for p in after['points'] if p['text'] not in {q['text'] for q in before['points']}]
        # "Alert, mild dehydration" is only 2 of 3 words in the model's point; "CRT <2s" has no word, its number counts
        self.assertEqual([p['text'] for p in added],
                         ['Alert, mild dehydration. Antalgic gait observed. Power 5/5 bilaterally. CRT <2s.'])
        self.assertEqual(added[0]['evidence_ids'], ['3'])
        self.assertEqual(counts, {'section-sentences': 4, 'section-sentence-points': 1})

    def test_only_the_chosen_headings_are_read(self):
        _, counts = sections.add(draft(('x', ['2'])), CONTEXT, headings=sections.EXAM, critical=None)
        self.assertEqual(counts['section-sentences'], 4)   # not the complaint's, not the plan's


class NoLeakage(unittest.TestCase):
    def test_the_step_decides_from_the_note_and_the_points_only_never_from_a_facts_list(self):
        # The step takes no facts argument and imports nothing that reads a file: its output is the same with or
        # without the evaluation's facts file (it cannot see one), so no recall measure can leak into it.
        before = draft(('A woman before surgery.', ['5']))
        first = sections.add(copy.deepcopy(before), copy.deepcopy(CONTEXT))
        second = sections.add(copy.deepcopy(before), copy.deepcopy(CONTEXT))
        self.assertEqual(first, second)
        source = Path(sections.__file__).read_text(encoding='utf-8')
        code = '\n'.join(line for line in source.splitlines() if not line.lstrip().startswith(('#', '"""')))
        for forbidden in ('open(', 'json', 'jsonl', 'development-facts', 'os.environ', 'Path('):
            self.assertNotIn(forbidden, code)
        self.assertEqual(list(inspect.signature(sections.add).parameters),
                         ['draft', 'context', 'protected', 'headings', 'critical'])


if __name__ == '__main__':
    unittest.main()
