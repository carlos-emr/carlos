# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""Where a PDF extractor's text begins its sections; synthetic FAKE text only."""
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import document_distill as distill  # noqa: E402
import document_fidelity as fidelity  # noqa: E402
import document_summary as document  # noqa: E402
import pdf_structure as pdf  # noqa: E402

LETTER = (
    "\nPage 1:\nMaplewood Test Family Health Team\nFictional Valley Health Network  |  Tel 613-555-0100\n"
    "CONFIDENTIAL: this report is for the named patient's care team.\nPage 1 of 1\n"
    "Presenting Complaint Severe left hip pain affecting mobility.\n"
    "History of Presenting Complaint Site: Left hip. Onset: Gradual. Symptoms started ~2\n"
    "yrs ago. Character: Aching, deep pain.\n"
    "Medications - Paracetamol 500mg PRN - Ibuprofen 400mg PRN\n"
    "Allergies None\n"
    "On Examination Alert, NAD. Plan to review the chest if the pain\nrecurs. No signs of effusion.\n"
    "Observations HR 72 BP 118/76 RR 14\n"
    "Plan 1. Start ferrous sulfate 200mg OD x 2 wks pre-op. 2. Stop ibuprofen 1 wk\npre-op.\n"
)
CLEAN = "Presenting Complaint\nSevere hip pain.\n\nPlan\nReview in clinic."


class Cuts(unittest.TestCase):
    def test_only_text_with_the_extractors_page_markers_is_cut(self):
        self.assertFalse(pdf.is_pdf_text(CLEAN))
        self.assertEqual(pdf.cuts(CLEAN), [])
        self.assertEqual(pdf.pieces(CLEAN), [CLEAN])
        self.assertTrue(pdf.is_pdf_text(LETTER))

    def test_the_pieces_are_the_text_exactly_nothing_rewritten_or_dropped(self):
        self.assertEqual(''.join(pdf.pieces(LETTER)), LETTER)
        self.assertGreater(len(pdf.pieces(LETTER)), 6)

    def test_each_heading_glued_to_its_text_starts_a_piece(self):
        starts = [piece.lstrip().split(' ')[0] for piece in pdf.pieces(LETTER)]
        text = [piece for piece in pdf.pieces(LETTER)]
        for heading in ("Presenting Complaint Severe", "History of Presenting Complaint Site", "Medications - Paracetamol",
                        "Allergies None", "On Examination Alert", "Observations HR 72", "Plan 1. Start"):
            self.assertTrue(any(piece.startswith(heading) for piece in text), heading)
        self.assertTrue(starts)

    def test_a_lower_case_word_after_plan_inside_a_sentence_is_not_a_heading(self):
        # "Plan to review the chest ..." begins a wrapped line inside the examination paragraph
        examination = next(p for p in pdf.pieces(LETTER) if p.startswith("On Examination"))
        self.assertIn("Plan to review the chest", examination)

    def test_the_letterhead_and_the_page_n_of_m_line_are_pieces_of_their_own_apart_from_the_note(self):
        pieces = pdf.pieces(LETTER)
        head = next(p for p in pieces if "Maplewood" in p)
        self.assertNotIn("Presenting Complaint", head)
        self.assertNotIn("Page 1 of 1", head)
        self.assertIn("Page 1 of 1\n", pieces)

    def test_a_footer_line_repeated_on_every_page_is_cut_out(self):
        two = ("\nPage 1:\nHead Line Fictional Clinic\nPage 1 of 2\nPresenting Complaint Cough for 3 days with fever.\n"
               "Page 2:\nHead Line Fictional Clinic\nPage 2 of 2\nPlan 1. Review in two weeks.\n")
        pieces = pdf.pieces(two)
        self.assertEqual(''.join(pieces), two)
        self.assertTrue(all(p.strip() != "Presenting Complaint Cough for 3 days with fever.\nPage 2:" for p in pieces))
        self.assertEqual(sum(1 for p in pieces if "Head Line Fictional Clinic" in p and "Presenting" not in p
                             and "Plan" not in p), 2)


HEAD = "\nPage 1:\nRiverside Test Medical Group\nPage 1 of 1\n"


class OtherClinicsHeadings(unittest.TestCase):
    def starts(self, text):
        firsts = [piece.strip().split("\n")[0][:30] for piece in pdf.pieces(text) if piece.strip()]
        return [s for s in firsts if not s.startswith(("Page ", "Riverside"))]

    def test_the_common_consult_headings_are_found_in_each_of_the_three_printed_forms(self):
        own = HEAD + "Reason for Referral\nChest tightness on stairs for two months.\nHPI\nA 61-year-old man with exertional pain.\n" \
              "Assessment and Plan\nStart aspirin and book a stress test.\n"
        colon = HEAD + "Reason for Referral: Chest tightness on stairs for two months.\nHPI: A 61-year-old man with exertional pain.\n" \
                "Assessment and Plan: Start aspirin and book a stress test.\n"
        glued = HEAD + "Reason for Referral Chest tightness on stairs for two months.\nHPI A 61-year-old man with exertional pain.\n" \
                "Assessment and Plan Start aspirin and book a stress test.\n"
        for text in (own, colon, glued):
            first = [s for s in self.starts(text) if s]
            self.assertTrue(first[0].startswith("Reason for Referral"), first)
            self.assertTrue(first[1].startswith("HPI"), first)
            self.assertTrue(first[2].startswith("Assessment and Plan"), first)

    def test_a_heading_not_in_any_list_is_found_by_its_shape_when_it_is_alone_or_has_a_colon(self):
        own = HEAD + "Clinical Synopsis\nA man with chest pain.\nDisposition Notes\nHome with advice.\n"
        colon = HEAD + "Clinical Synopsis: A man with chest pain.\nDisposition Notes: Home with advice.\n"
        for text in (own, colon):
            starts = [s for s in self.starts(text) if s]
            self.assertTrue(starts[0].startswith("Clinical Synopsis"), starts)
            self.assertTrue(starts[1].startswith("Disposition Notes"), starts)

    def test_a_label_that_begins_a_line_by_the_wrap_alone_is_not_a_heading(self):
        wrapped = HEAD + ("Presenting Complaint Severe left hip pain for two years that is worse with weight bearing and "
                          "walking\nSeverity: 8/10 at worst. Radiates to the groin and keeps the patient awake most nights.\n")
        starts = [s for s in self.starts(wrapped) if s]
        self.assertEqual(1, len(starts), starts)


class WrapAwareAddBack(unittest.TestCase):
    PAGE = (HEAD + "Details of discussion Procedure explained, including steps involved, expected duration, and\n"
            "anticipated hospitalisation (5 days). Pre-operative requirements: Cease ibuprofen 48 hours prior to\n"
            "surgery to minimise bleeding risk. The patient was seen by Dr. Smith and Mrs. Jones in the\nclinic today.\n")

    def test_a_sentence_cut_by_the_pages_wrap_is_found_whole_and_is_an_exact_piece_of_the_text(self):
        import pertinent_negatives as negatives
        wrapped = negatives.sentences(self.PAGE, wrapped=True)
        cease = next(s for s in wrapped if "Cease ibuprofen" in s)
        self.assertEqual("Pre-operative requirements: Cease ibuprofen 48 hours prior to\nsurgery to minimise bleeding risk.", cease)
        self.assertIn(cease, self.PAGE)
        # a title's full stop does not end a sentence
        self.assertTrue(any("Dr. Smith and Mrs. Jones" in s for s in wrapped))
        # per line, the same sentence is two fragments, neither with the dose and the instruction together
        per_line = negatives.sentences(self.PAGE)
        self.assertFalse(any("Cease ibuprofen" in s and "bleeding risk" in s for s in per_line))

    def test_the_add_back_uses_the_wrap_aware_sentences_for_a_pdfs_text_only(self):
        import section_sentences as sections
        context = distill.source_context(self.PAGE)
        self.assertTrue(context['pdf'])
        passage = next(r for r, t in context['passages'].items() if t.startswith("Details of discussion"))
        draft = {'points': [{'text': 'A discussion before an operation.', 'evidence_ids': [passage]}]}
        added, _ = sections.add(draft, context, protected=set())
        texts = [p['text'] for p in added['points'][1:]]
        self.assertTrue(any("Cease ibuprofen 48 hours prior to\nsurgery to minimise bleeding risk." in t for t in texts), texts)
        for t in texts:
            self.assertIn(t, self.PAGE)
        # the same words in clean text (no page markers) are split as before
        clean = distill.source_context("Details of discussion\nCease ibuprofen 48 hours prior to\nsurgery to minimise bleeding risk.")
        self.assertFalse(clean['pdf'])


class HeadingShapes(unittest.TestCase):
    FULL = "The patient was admitted with fever and cough and was treated with intravenous antibiotics for three days."

    def firsts(self, text):
        out = [piece.strip().split("\n")[0][:30] for piece in pdf.pieces(HEAD + text) if piece.strip()]
        return [s for s in out if not s.startswith(("Page ", "Riverside"))]

    def test_an_all_caps_line_is_a_heading_even_after_a_line_that_runs_the_full_width(self):
        firsts = self.firsts(self.FULL + "\nCLINICAL FINDINGS\nThe lungs are clear.\n")
        self.assertIn("CLINICAL FINDINGS", firsts)

    def test_a_line_ending_in_a_colon_is_a_heading_whatever_its_case_and_wherever_it_sits(self):
        firsts = self.firsts(self.FULL + "\nReason for referral:\nLeft knee pain for eight months.\nUrgency:\nRoutine.\n")
        self.assertIn("Reason for referral:", firsts)
        self.assertIn("Urgency:", firsts)

    def test_a_short_sentence_case_line_after_the_last_short_line_of_a_paragraph_is_a_heading(self):
        firsts = self.firsts("Lives alone and walks with a stick.\nRisk assessment\nDenies current thoughts of self harm.\n")
        self.assertIn("Risk assessment", firsts)

    def test_a_wrapped_remnant_or_a_data_line_is_not_taken_for_a_heading(self):
        firsts = self.firsts(self.FULL + "\nmobilisation\nTemp 36.8 HR 72\nThe plan was agreed with the family.\n")
        self.assertEqual(1, len(firsts), firsts)


class NumberedAndPageBreak(unittest.TestCase):
    def test_a_run_of_numbered_headings_cuts_and_a_single_numbered_item_does_not(self):
        run = "1. Reason for review\nDizzy.\n2. Current medications\nAmlodipine 10 mg.\n3. Findings\nOrthostatic drop.\n"
        self.assertEqual(3, sum(1 for piece in pdf.pieces(HEAD + run) if piece.strip().startswith(("1.", "2.", "3."))))
        plan = "Plan\n1. Start metoprolol\nreview in clinic\nStop smoking\n"
        self.assertEqual(1, sum(1 for piece in pdf.pieces(HEAD + plan) if "metoprolol" in piece))

    def test_a_sentence_cut_by_a_page_break_stays_one_retention_group(self):
        import document_fidelity as fidelity
        text = ("\nPage 1:\nRiverside Family Health Team\nTel 613-555-0110  Fax 613-555-0111\n"
                "Plan - Commence paracetamol 1 g PRN - Order blood tests:\nPage 1 of 2\n"
                "\nPage 2:\nRiverside Family Health Team\nTel 613-555-0110  Fax 613-555-0111\n"
                "FBC, U&Es, creat, LFTs, CRP - Monitor neuro status\nPage 2 of 2\n")
        context = fidelity.paragraph_context(text)
        joined = [group for group in context["paragraph_groups"] if len(group) > 1]
        self.assertEqual(1, len(joined), context["paragraph_groups"])
        self.assertIn("Order blood tests:", context["passages"][joined[0][0]])
        self.assertIn("FBC, U&Es", context["passages"][joined[0][1]])

    def test_every_passage_and_evidence_excerpt_stays_an_exact_piece_of_the_text_across_a_joined_page_break(self):
        import document_distill as distill
        import document_fidelity as fidelity
        text = ("\nPage 1:\nRiverside Family Health Team\nTel 613-555-0110  Fax 613-555-0111\n"
                "Plan - Commence paracetamol 1 g PRN - Order blood tests:\nPage 1 of 2\n"
                "\nPage 2:\nRiverside Family Health Team\nTel 613-555-0110  Fax 613-555-0111\n"
                "FBC, U&Es, creat, LFTs, CRP - Monitor neuro status\nPage 2 of 2\n")
        context = distill.source_context(text)
        for passage in context["passages"].values():
            self.assertIn(passage, text)
        prepared = fidelity.prepare(text)
        for excerpts in prepared["evidence"].values():
            for excerpt in excerpts:
                self.assertIn(excerpt, text)
        joined = [group for group in context["paragraph_groups"] if len(group) > 1]
        self.assertEqual(1, len(joined), context["paragraph_groups"])

    def test_a_new_section_on_the_next_page_is_not_joined_to_the_page_before(self):
        import document_fidelity as fidelity
        text = ("\nPage 1:\nRiverside Family Health Team\nTel 613-555-0110  Fax 613-555-0111\n"
                "Plan - Commence paracetamol 1 g PRN - Order blood tests\nPage 1 of 2\n"
                "\nPage 2:\nRiverside Family Health Team\nTel 613-555-0110  Fax 613-555-0111\n"
                "IMPRESSION\nStable.\nPage 2 of 2\n")
        context = fidelity.paragraph_context(text)
        self.assertEqual([], [group for group in context["paragraph_groups"] if len(group) > 1], context["paragraph_groups"])


class Furniture(unittest.TestCase):
    FAX = ("\nPage 1:\nFax from: Test Clinic   To: Dr. FAKE-Moreau   Pages: 2\nTest Clinic\nTel 613-555-0141  Fax 613-555-0142\n"
           "Dear Dr. FAKE-Moreau, thank you for referring Mr. FAKE-Doe.\nHe has exertional chest tightness.\n"
           "Confidential: for the named patient's care team. If received in error call 613-555-0141.\nPage 1 of 2\n"
           "\nPage 2:\nFax from: Test Clinic   To: Dr. FAKE-Moreau   Pages: 2\nIMPRESSION\nProbable stable angina.\n"
           "PLAN\n1. Coronary angiography booked for January 28.\nConfidential: for the named patient's care team. If received in error call 613-555-0141.\nPage 2 of 2\n")

    def test_a_pages_clinical_lines_are_never_furniture_because_of_where_a_page_n_of_m_line_sits(self):
        furniture = pdf.boilerplate_lines(self.FAX)
        for line in ("IMPRESSION", "Probable stable angina.", "PLAN", "1. Coronary angiography booked for January 28.",
                     "He has exertional chest tightness."):
            self.assertNotIn(line, furniture)

    def test_the_letterhead_lines_the_page_numbers_and_the_confidentiality_notice_are(self):
        furniture = pdf.boilerplate_lines(self.FAX)
        self.assertIn("Page 1:", furniture)
        self.assertIn("Page 2 of 2", furniture)
        self.assertIn("Tel 613-555-0141  Fax 613-555-0142", furniture)
        self.assertTrue(any(line.startswith("Confidential: for the named") for line in furniture))
        # the clinic's name is on one page only: it stays text (a harmless passage), never dropped on a guess
        self.assertNotIn("Test Clinic", furniture)

    def test_a_line_repeated_on_two_pages_is_furniture_and_one_repeated_inside_a_page_is_not(self):
        # (the letterhead's name counts as furniture beside its phone line; a bare organisation name alone stays text, see
        # test_pdf_furniture_clinical)
        text = ("\nPage 1:\nTest Clinic Imaging Service\nTel 613-555-0141  Fax 613-555-0142\nNo fever. No fever.\nImpression: stable.\nPage 1 of 2\n"
                "\nPage 2:\nTest Clinic Imaging Service\nTel 613-555-0141  Fax 613-555-0142\nPlan: review in 6 weeks.\nPage 2 of 2\n")
        furniture = pdf.boilerplate_lines(text)
        self.assertIn("Test Clinic Imaging Service", furniture)
        self.assertNotIn("No fever. No fever.", furniture)
        self.assertNotIn("Impression: stable.", furniture)

    def test_a_clinical_line_above_a_fax_number_near_the_top_of_a_page_is_kept(self):
        text = ("\nPage 1:\nTest Clinic\nTel 613-555-0141  Fax 613-555-0142\nImpression: stable.\nPage 1 of 2\n"
                "\nPage 2:\nPain persists despite naproxen 500 mg twice daily.\nTel 613-555-0141  Fax 613-555-0142\n"
                "Plan: MRI of the knee.\nPage 2 of 2\n")
        furniture = pdf.boilerplate_lines(text)
        self.assertNotIn("Pain persists despite naproxen 500 mg twice daily.", furniture)
        self.assertNotIn("Plan: MRI of the knee.", furniture)
        self.assertIn("Tel 613-555-0141  Fax 613-555-0142", furniture)

    def test_a_line_that_says_confidential_but_is_not_a_notice_is_kept(self):
        text = "\nPage 1:\nThe patient asked that the visit be kept confidential from her employer.\nPage 1 of 1\n"
        self.assertNotIn("The patient asked that the visit be kept confidential from her employer.", pdf.boilerplate_lines(text))

    def test_a_sentence_that_merely_says_fax_is_not_a_letterhead_line(self):
        text = "\nPage 1:\nFax the results to the surgeon when they are back.\nImpression: stable.\nPage 1 of 1\n"
        self.assertNotIn("Fax the results to the surgeon when they are back.", pdf.boilerplate_lines(text))


class Passages(unittest.TestCase):
    def test_every_passage_is_an_exact_piece_of_the_text_and_the_text_is_covered(self):
        passages = document.source_passages(LETTER)
        # every character is kept (a whitespace-only piece is not a passage, as for any text)
        self.assertEqual(''.join(passages.values()).strip(), LETTER.strip())
        for excerpt in passages.values():
            self.assertIn(excerpt, LETTER)
        self.assertGreater(len(passages), 6)

    def test_clean_text_is_split_exactly_as_before(self):
        self.assertEqual(list(document.source_passages(CLEAN).values()),
                         ["Presenting Complaint\nSevere hip pain.", "Plan\nReview in clinic."])

    def test_the_sections_the_host_copies_whole_are_found_in_glued_form(self):
        context = distill.source_context(LETTER)
        protected = {context['passages'][r].split(' ')[0].strip() for r in distill.protected_ids(context)}
        for heading in ("Medications", "Allergies", "Observations", "Plan"):
            self.assertIn(heading, protected)
        selectable = [context['passages'][r] for r in context['passages'] if r not in distill.protected_ids(context)]
        self.assertTrue(any(p.startswith("Presenting Complaint") for p in selectable))
        self.assertTrue(any(p.startswith("On Examination") for p in selectable))

    def test_a_pdf_page_is_no_longer_one_protected_block(self):
        context = distill.source_context(LETTER)
        self.assertNotEqual(len(context['paragraph_groups']), 1)
        self.assertGreater(len(context['passages']) - len(distill.protected_ids(context)), 2)

    def test_glued_headings_in_clean_text_change_nothing_for_a_lower_case_continuation(self):
        for text in ("Plan to review the patient in clinic next week.", "Allergies were reviewed with the family."):
            self.assertFalse(fidelity.BRIEF_REQUIRED_SECTION.match(text), text)
        for text in ("Plan 1. Start the drug.", "Allergies None", "Medications - Paracetamol"):
            self.assertTrue(fidelity.BRIEF_REQUIRED_SECTION.match(text), text)


if __name__ == '__main__':
    unittest.main()
