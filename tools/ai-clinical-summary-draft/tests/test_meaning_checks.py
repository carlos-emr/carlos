# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""The negation, person and side checks: what they flag, and what they never flag (offline, FAKE text)."""
from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import meaning_checks as checks

PASSAGES = {
    '1': 'History of Presenting Complaint\nTwo days of cough. No fever, no chest pain. Denies vomiting or diarrhoea.',
    '2': 'Social History\nLives alone. Father had a stroke. R knee swollen.',
    '3': 'Examination\nChest clear. No wheeze. Wheeze is noted on the right.',
}


def flags(text, *refs):
    return checks.issues({'text': text, 'evidence_ids': list(refs or ['1'])}, PASSAGES)


class NegationTest(unittest.TestCase):
    def test_a_finding_the_note_records_only_as_negative_stated_without_the_negation_is_flagged(self):
        found = flags('Two days of cough with fever and chest pain.')
        self.assertEqual(2, len([f for f in found if 'contradicts' in f]), 'both "fever" and "chest pain" lost their negation')
        self.assertTrue(any('fever' in f for f in found) and any('chest' in f for f in found))

    def test_the_same_finding_with_its_negation_in_any_ordinary_wording_is_not_flagged(self):
        for text in ('Two days of cough; no fever and no chest pain.',
                     'Cough for two days, denies fever and chest pain.',
                     'Cough, without fever or chest pain.',
                     'No history of fever, chest pain, vomiting, or diarrhoea, with two days of cough.',
                     'Fever and chest pain were not present.',
                     'The patient denies vomiting and diarrhoea.'):
            with self.subTest(text=text):
                self.assertEqual([], flags(text))

    def test_a_finding_the_note_also_states_positively_is_never_flagged(self):
        # "No wheeze." and "Wheeze is noted on the right.": the note says both, so a point on wheeze is not a flip.
        self.assertEqual([], flags('Wheeze on the right.', '3'))

    def test_a_point_that_is_the_notes_own_words_is_never_flagged(self):
        self.assertEqual([], flags(PASSAGES['1'], '1'))
        self.assertEqual([], flags('No fever, no chest pain.', '1'))

    def test_the_other_negation_forms_of_a_note_are_read_too(self):
        passages = {
            '1': 'Examination\nNo calf tenderness. Wheeze absent. Fever not present. Pulmonary embolism ruled out. '
                 'Denies recreational drugs.',
                    }
        for text, phrase in (('Calf tenderness on examination.', 'calf'), ('Wheeze heard on both sides.', 'wheez'),
                             ('She has a fever.', 'fever'), ('Recreational drug use reported.', 'drug'),
                             ('Pulmonary embolism confirmed.', 'embol')):
            with self.subTest(text=text):
                self.assertTrue(any(phrase in f for f in checks.issues({'text': text, 'evidence_ids': ['1']}, passages)),
                                text)

    def test_a_pdfs_line_wraps_hyphens_and_column_dashes_are_not_part_of_what_the_note_says(self):
        passages = {'1': 'Examination\nD: No focal neuro-\nlogical deficit. No rebound\ntenderness, no guarding - Percussion normal.'}
        for text in ('No focal neurological deficit.', 'There was no\nrebound tenderness and no guarding.',
                     'Abdomen soft with normal percussion and no guarding.'):
            with self.subTest(text=text):
                self.assertEqual([], checks.issues({'text': text, 'evidence_ids': ['1']}, passages, wrapped=True))
        self.assertTrue(checks.issues({'text': 'Focal neurological deficit.', 'evidence_ids': ['1']}, passages,
                                      wrapped=True))
        # without the wrap-aware reading the same text splits "no" from "rebound tenderness" (the text is a PDF's)
        self.assertTrue(checks.issues({'text': 'Rebound tenderness on palpation.', 'evidence_ids': ['1']}, passages,
                                      wrapped=True))

    def test_negatives_for_is_a_negation_too(self):
        passages = {'1': 'Review\nGenitourinary: No dysuria or haematuria.'}
        self.assertEqual([], checks.issues({'text': 'With negatives for dysuria and haematuria.', 'evidence_ids': ['1']},
                                           passages))

    def test_a_side_the_cited_text_is_silent_about_may_come_from_elsewhere_in_the_note_but_not_a_contradicted_one(self):
        passages = {'1': 'Procedure\nTotal right shoulder replacement.', '2': 'Consent\nConsent obtained for the operation.',
                    '3': 'Eye\nCataract surgery (RE).'}
        # the consent passage names no side: the point's "right" is the procedure's (cited imprecisely), not a contradiction
        self.assertEqual([], checks.issues({'text': 'Consent for the right shoulder operation.', 'evidence_ids': ['2']},
                                           passages))
        # a side the note never gives anywhere, and a side the cited text contradicts, are flagged
        self.assertTrue(checks.issues({'text': 'Consent for the left knee.', 'evidence_ids': ['2']}, passages))
        self.assertTrue(checks.issues({'text': 'Cataract surgery of the left eye.', 'evidence_ids': ['3']}, passages))
        self.assertEqual([], checks.issues({'text': 'Cataract surgery of the right eye.', 'evidence_ids': ['3']}, passages))

    def test_a_list_with_its_negator_anywhere_in_the_sentence_is_not_flagged(self):
        passages = {'1': 'Examination\nNo peripheral oedema. No wheeze. No signs of DVT.'}
        self.assertEqual([], checks.issues(
            {'text': 'Mild distress with laboured breathing and a raised JVP, while peripheral oedema, wheeze and signs '
                     'of DVT are all absent on a careful examination of the patient today.', 'evidence_ids': ['1']},
            passages))

    def test_a_passage_heading_is_not_a_finding(self):
        passages = {'1': 'Family History\nNo history of CVA or migraines in the family.'}
        self.assertEqual([], checks.issues({'text': 'Family History: none known of CVA.', 'evidence_ids': ['1']}, passages))


class PeopleAndSidesTest(unittest.TestCase):
    def test_a_person_the_cited_source_never_mentions_is_flagged(self):
        found = flags("The patient's father reports two days of cough.", '1')
        self.assertTrue(any('introduces a person (father)' in f for f in found))

    def test_a_person_the_cited_source_does_mention_is_not(self):
        self.assertEqual([], flags('The patient lives alone and her father had a stroke.', '2'))

    def test_a_side_the_note_does_not_give_is_flagged_and_abbreviations_count_as_given(self):
        self.assertTrue(any('introduces a side (left)' in f for f in flags('Swelling of the left knee.', '2')))
        self.assertEqual([], flags('Swelling of the right knee.', '2'))
        self.assertEqual([], checks.issues({'text': 'Crackles at the right lower lobe.', 'evidence_ids': ['1']},
                                           {'1': 'Examination\nReduced air entry at RLL.'}))

    # ---- review of #6452 at 2e3860694e (agent 2) ----

    def test_a_negator_earlier_in_the_sentence_does_not_cover_a_later_positive_clause(self):
        passages = {'1': 'History\nDenies fever.'}
        for text in ('Cough, no wheeze, fever for two days.', 'Reports no cough and has fever.',
                     'Denies cough but has fever since yesterday.'):
            with self.subTest(text=text):
                self.assertTrue(any('fever' in f for f in checks.issues({'text': text, 'evidence_ids': ['1']}, passages)), text)
        # the ordinary lists stay covered
        listed = {'1': 'History\nDenies cough, wheeze, fever and chest pain.'}
        for text in ('No cough, wheeze or fever.', 'Denies cough, wheeze, fever and chest pain.', 'Cough, no wheeze, no fever.',
                     'Without cough, fever or wheeze.', 'Denies cough, wheeze, fever, and chest pain.'):
            with self.subTest(text=text):
                self.assertEqual([], checks.issues({'text': text, 'evidence_ids': ['1']}, listed), text)
        # a list item that says more than the finding is a clause of its own (agent 2's adversarial set)
        for source, text in (('No syncope. No palpitations.', 'No palpitations, syncope twice.'),
                             ('Denies headache. Denies dizziness.', 'Denies dizziness, headache every day.'),
                             ('Denies diarrhoea. Denies melaena.', 'Denies melaena, diarrhoea for two days.')):
            # known limit: "No itching, rash on the trunk." says where, not how long or how often: only a reviewer sees it
            with self.subTest(text=text):
                self.assertTrue(checks.issues({'text': text, 'evidence_ids': ['1']}, {'1': 'History\n' + source}), text)

    def test_a_side_given_in_an_abbreviation_in_the_point_is_read_as_well(self):
        passages = {'1': 'Examination\nCrackles at LLL. Tender in the LIF. Lt arm swollen.'}
        for text in ('Crackles at RLL.', 'Tender in the RIF.', 'Rt arm swollen.'):
            with self.subTest(text=text):
                self.assertTrue(any('introduces a side' in f for f in checks.issues({'text': text, 'evidence_ids': ['1']},
                                                                                     passages)), text)
        for text in ('Crackles at LLL.', 'Tender in the LIF.', 'Lt arm swollen.', 'Given 1.5 L of fluid.', 'Re: the plan.'):
            with self.subTest(text=text):
                self.assertEqual([], [f for f in checks.issues({'text': text, 'evidence_ids': ['1']}, passages)
                                      if 'side' in f], text)

    def test_relative_is_a_person_only_as_a_noun(self):
        passages = {'1': 'Examination\nBP 98/60 on standing, 118/72 lying.'}
        for text in ('Relative hypotension on standing.', 'Relative bradycardia noted.', 'There is a relative lack of power.'):
            with self.subTest(text=text):
                self.assertEqual([], [f for f in checks.issues({'text': text, 'evidence_ids': ['1']}, passages)
                                      if 'person' in f], text)
        for text in ('A relative reports a fall.', 'His relative brought him in.', 'Relatives are concerned.'):
            with self.subTest(text=text):
                self.assertTrue(any('person' in f for f in checks.issues({'text': text, 'evidence_ids': ['1']}, passages)), text)

    def test_the_issue_wording_is_never_read_as_an_omission_by_the_review_repair(self):
        import review_repair
        for text in ('Two days of cough with fever and chest pain.', "The patient's father reports a cough.",
                     'Swelling of the left knee.'):
            for issue in flags(text, '1' if 'knee' not in text else '2'):
                self.assertEqual('other', review_repair.kind(issue, PASSAGES), issue)


if __name__ == '__main__':
    unittest.main()
