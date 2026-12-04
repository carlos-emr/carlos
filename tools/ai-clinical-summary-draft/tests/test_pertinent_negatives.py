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


def added_texts(source_passages, point='Patient seen today.', scope='history'):
    """The texts the step adds to a one-point draft for passages given as {ref: text} (ref '1' is the point's)."""
    context = {'passages': source_passages}
    after, _ = neg.add(draft((point, ['1'])), context, scope=scope)
    return [p['text'] for p in after['points'] if p['text'] != point]


class AbbreviationsDoNotEndASentence(unittest.TestCase):
    """Review of #6448 by agent 4, finding 1: a negative cut at "R." or "Dr." loses its side or its subject."""

    def test_a_side_letter_is_part_of_the_sentence(self):
        self.assertEqual(neg.sentences("Symptom Review\nDenies pain in R. leg. No swelling of L. knee."),
                         ['Denies pain in R. leg.', 'No swelling of L. knee.'])
        self.assertEqual(neg.sentences("Symptom Review\nNo swelling of the L. knee or R. ankle today."),
                         ['No swelling of the L. knee or R. ankle today.'])

    def test_a_title_is_part_of_the_sentence(self):
        self.assertEqual(neg.sentences("Symptom Review\nPer Dr. Singh the patient denies chest pain."),
                         ['Per Dr. Singh the patient denies chest pain.'])
        self.assertEqual(neg.sentences("Symptom Review\nSeen by Mrs. Lee and Mr. Kay. Denies fever."),
                         ['Seen by Mrs. Lee and Mr. Kay.', 'Denies fever.'])

    def test_no_before_a_number_is_an_abbreviation_not_a_negation(self):
        passage = "Symptom Review\nPhone no. 613-555-0100 on file. Bed no 4."
        self.assertEqual(neg.sentences(passage), ['Phone no. 613-555-0100 on file.', 'Bed no 4.'])
        self.assertEqual(neg.negatives(passage), [])
        self.assertEqual(added_texts({'1': 'Patient\nFAKE', '2': passage}), [])

    def test_a_real_sentence_end_after_one_of_these_words_still_ends_the_sentence(self):
        self.assertEqual(neg.sentences("Symptom Review\nPain in the knee, worse on the L. No swelling."),
                         ['Pain in the knee, worse on the L.', 'No swelling.'])
        self.assertEqual(neg.sentences("Symptom Review\nHe denies pain. Per Dr. Singh no fever."),
                         ['He denies pain.', 'Per Dr. Singh no fever.'])

    def test_a_line_break_still_ends_a_sentence_after_an_abbreviation(self):
        self.assertEqual(neg.sentences("Symptom Review\nNo swelling of L.\nknee examined later."),
                         ['No swelling of L.', 'knee examined later.'])

    def test_every_added_text_is_still_an_exact_piece_of_its_passage(self):
        passage = "Symptom Review\nDenies pain in R. leg. No swelling of L. knee."
        for text in added_texts({'1': 'Patient\nFAKE', '2': passage}):
            self.assertIn(text, passage)


class AnotherPersonsNegativeIsNotThePatients(unittest.TestCase):
    """Finding 2: "His wife denies any chest pain" must not come back as a bare point of the patient's summary."""

    def test_a_sentence_naming_a_relative_or_partner_is_not_added(self):
        for passage in ("Symptom Review\nHis wife denies any chest pain. Mother has no allergies.",
                        "Social History\nLives with partner who has no health problems.",
                        "Symptom Review\nHis son denies any fever.", "Symptom Review\nNo fever in the household children."):
            with self.subTest(passage=passage):
                self.assertEqual(added_texts({'1': 'Patient\nFAKE', '2': passage}), [])

    def test_the_patients_own_negative_next_to_such_a_sentence_still_comes_back(self):
        passage = "Symptom Review\nHis wife denies any chest pain. No fever or chills."
        self.assertEqual(added_texts({'1': 'Patient\nFAKE', '2': passage}), ['No fever or chills.'])

    def test_family_history_wording_is_the_patients_own_record(self):
        passage = "Symptom Review\nNo family history of colon cancer."
        self.assertEqual(added_texts({'1': 'Patient\nFAKE', '2': passage}), ['No family history of colon cancer.'])

    def test_the_other_person_test_is_one_shared_function(self):
        self.assertTrue(neg.names_another_person('Her daughter has no allergies.'))
        self.assertTrue(neg.names_another_person('The patient\'s mother denies pain.'))
        self.assertFalse(neg.names_another_person('No fever or chills.'))


class ADuplicateNeverDropsTheOtherAddedPoints(unittest.TestCase):
    """Finding 3: two equal added points made the host's validation refuse ALL of them."""

    PASSAGES = {'1': 'Patient\nFAKE',
                '2': 'Symptom Review\nNo fever or chills. Lives alone. Denies rash.',
                '3': 'Social History\nNo fever or chills. Lives alone.'}

    def test_the_first_of_two_equal_negatives_is_kept_and_the_unrelated_one_still_comes_back(self):
        texts = added_texts(self.PASSAGES)
        self.assertEqual(texts, ['No fever or chills.', 'Denies rash.'])
        # before the fix both copies were added, the host refused the duplicate, and none of the negatives came back
        self.assertEqual(len(texts), len(set(texts)))

    def test_a_repeat_with_other_letter_case_or_spacing_is_a_duplicate_too(self):
        passages = {'1': 'Patient\nFAKE', '2': 'Symptom Review\nNo fever or chills.', '3': 'Social History\nno  fever or chills!'}
        self.assertEqual(added_texts(passages, scope='all'), ['No fever or chills.'])

    def test_a_negative_equal_to_a_point_already_in_the_draft_is_not_added(self):
        context = {'passages': {'1': 'Patient\nFAKE', '2': 'Symptom Review\nNo fever or chills.'}}
        after, counts = neg.add(draft(('No fever or chills.', ['2'])), context)
        self.assertEqual([p['text'] for p in after['points']], ['No fever or chills.'])
        self.assertEqual(counts.get('pertinent-negative-added', 0), 0)

    def test_the_added_points_pass_the_hosts_duplicate_rule(self):
        context = {'passages': self.PASSAGES}
        after, _ = neg.add(draft(('Patient seen today.', ['1'])), context, scope='all')
        keys = [neg.point_key(p['text']) for p in after['points']]
        self.assertEqual(len(keys), len(set(keys)))


class AbbreviationsInAPdfsText(unittest.TestCase):
    """The same abbreviation rules in wrapped (PDF) mode, where a line break is only the page's wrap (stack 6 review)."""

    def sentences(self, passage):
        return neg.sentences(passage, wrapped=True)

    def test_a_side_letter_title_or_no_dot_does_not_end_a_sentence_in_a_pdfs_text(self):
        self.assertEqual(self.sentences("Symptom Review\nDenies pain in R. leg. No swelling of L. knee."),
                         ['Symptom Review\nDenies pain in R. leg.', 'No swelling of L. knee.'])
        self.assertEqual(self.sentences("Symptom Review\nPhone no. 613-555-0100 on file. Bed no 4."),
                         ['Symptom Review\nPhone no. 613-555-0100 on file.', 'Bed no 4.'])
        self.assertEqual(self.sentences("Symptom Review\nNo allergies (e.g. penicillin) known. Lives alone."),
                         ['Symptom Review\nNo allergies (e.g. penicillin) known.', 'Lives alone.'])
        self.assertEqual(self.sentences("Symptom Review\nPer Dr. Singh the patient denies chest pain."),
                         ['Symptom Review\nPer Dr. Singh the patient denies chest pain.'])

    def test_an_abbreviation_at_the_end_of_a_wrapped_line_still_joins_the_next_line(self):
        self.assertEqual(self.sentences("Symptom Review\nDenies pain in the R.\nleg and no swelling."),
                         ['Symptom Review\nDenies pain in the R.\nleg and no swelling.'])

    def test_a_bullet_after_an_abbreviation_still_starts_a_new_sentence(self):
        self.assertEqual(self.sentences("Social History\n- No swelling of L.\n- knee examined later."),
                         ['Social History', 'No swelling of L.', 'knee examined later.'])

    def test_a_number_abbreviation_is_not_a_negative_in_a_pdfs_text(self):
        self.assertEqual(neg.negatives("Symptom Review\nPhone no. 613-555-0100 on file. Bed no 4.", wrapped=True), [])

    def test_the_added_texts_keep_their_limb_and_are_exact_pieces_through_add(self):
        passage = "Symptom Review\nDenies pain in R. leg. No swelling of L. knee."
        context = {'passages': {'1': 'Patient\nFAKE', '2': passage}, 'pdf': True}
        after, _ = neg.add(draft(('Patient seen today.', ['1'])), context)
        added = [p['text'] for p in after['points'] if p['text'] != 'Patient seen today.']
        self.assertTrue(all(text in passage for text in added))
        self.assertFalse([t for t in added if t.endswith(' R.') or t.endswith(' L.')])
        # neighbouring negatives are joined into one exact piece of the passage; both keep their limb
        self.assertTrue(any('No swelling of L. knee.' in t and 'Denies pain in R. leg.' in t for t in added))

    def test_the_plain_mode_is_unchanged_by_the_wrapped_option(self):
        passage = "Symptom Review\nNo fever, no abdo\npain and no blood in vomit."
        self.assertEqual(neg.sentences(passage), ['No fever, no abdo', 'pain and no blood in vomit.'])
        self.assertEqual(neg.sentences(passage, wrapped=True), ['Symptom Review\nNo fever, no abdo\npain and no blood in vomit.'])


class ThroughTheDocumentRun(unittest.TestCase):
    """The three review rows through ``document_distill.run`` (the real path, with a scripted model)."""

    def run_source(self, source):
        import document_distill as distill
        import openrouter_agent as agent

        def complete(payload):
            if 'issues' in payload['response_format']['json_schema']['schema']['properties']:
                return {'issues': []}
            return {'points': [{'text': 'Seen today with a cough.', 'evidence_ids': ['1']}]}
        config = dict(agent.DEFAULTS, prescreen=False, api_key='test-key-never-a-real-secret')
        return [p['text'] for p in distill.run(config, source, complete, [], protect=True)['points']]

    SOURCE = ("Presenting Complaint\nSeen today with a cough.\n\nSymptom Review\n{review}\n\nSocial History\n{social}\n")

    def test_one_duplicate_negative_and_one_unrelated_one_both_survive_the_run(self):
        texts = self.run_source(self.SOURCE.format(review='No fever or chills. Denies rash.', social='No fever or chills. Lives alone.'))
        self.assertEqual(texts.count('No fever or chills.'), 1)
        self.assertTrue(any('Denies rash' in t for t in texts))

    def test_an_abbreviation_keeps_its_limb_through_the_run(self):
        texts = self.run_source(self.SOURCE.format(review='Denies pain in R. leg. No swelling of L. knee.', social='Lives alone.'))
        self.assertTrue(any('R. leg' in t for t in texts) and any('L. knee' in t for t in texts))
        self.assertFalse(any(t.endswith('in R.') or t.endswith('of L.') for t in texts))

    def test_a_relatives_negative_is_not_a_point_through_the_run(self):
        texts = self.run_source(self.SOURCE.format(review='His wife denies any chest pain. Mother has no allergies.', social='Lives alone.'))
        self.assertFalse(any('wife' in t or 'Mother' in t for t in texts))


class SignatureBlocks(unittest.TestCase):
    """A negative in an email signature block is the sender's line, never added back (agent 3, 4 Dec)."""

    def test_the_delimiter_line_must_open_the_passage(self):
        self.assertTrue(neg.signature_block('--\nFAKE Doctor'))
        self.assertTrue(neg.signature_block('-- \r\nFAKE Doctor'))
        self.assertTrue(neg.signature_block('  --\t\nFAKE Doctor'))
        self.assertFalse(neg.signature_block('Plan\n--\nFAKE Doctor'))
        self.assertFalse(neg.signature_block('---\nFAKE Doctor'))
        self.assertFalse(neg.signature_block('--> see plan\nFAKE Doctor'))
        self.assertFalse(neg.signature_block('--'))  # a delimiter with nothing after it on its own line is not one

    def test_a_negative_in_a_signature_block_is_not_added_but_the_same_one_elsewhere_is(self):
        before = draft(('A 13-year-old girl with a 24 hour history of vomiting.', ['2']))
        signed = {'passages': dict(CONTEXT['passages'], **{'5': '--\nFAKE Clinic\nNo abnormalities found.'})}
        after, _ = neg.add(before, signed, scope='all')
        self.assertFalse(any(p['evidence_ids'] == ['5'] for p in after['points']))
        plain = {'passages': dict(CONTEXT['passages'], **{'5': 'Outcome\nNo abnormalities found.'})}
        after, _ = neg.add(before, plain, scope='all')
        self.assertIn('No abnormalities found.', [p['text'] for p in after['points'] if p['evidence_ids'] == ['5']])


if __name__ == '__main__':
    unittest.main()
