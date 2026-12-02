# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""M6: a long document the host cannot split into sections is refused, never returned whole as its summary."""
from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import document_distill as distill
import openrouter_agent as agent

# What a PDF extractor makes of a letter: a letterhead and footer, and headings that run into sentences.
PDF_LETTER = (
    "\nPage 1:\nFictional Valley Hospital - Clinical Record\n"
    "Fictional Valley Health Network  |  Tel 613-555-0100  |  Fax 613-555-0101\n"
    "CONFIDENTIAL: this report is for the named patient's care team.\nPage 1 of 1\n"
    "Clinician Leading Ward Round Dr. Osian Pritchard (SpR) Observations HR: 82 BP: 128/78 RR: 16 Temp: 36.8 "
    "SpO2: 97% on air Presenting Complaint Chest pain On Examination Comfortable, NAD. No subcutane- ous "
    "crepitus. Chest clear, no accessory muscle use. CVS: HS I+II, no murmurs. Abd soft, non-tender. "
    "Issues 1. Spontaneous Pneumomediastinum -Stable condition -CXR: No complications -Continued improvement "
    "Today Plan 1. Discharge planning initiated. 2. No new meds or changes made. 3. Arrange routine OP follow-up "
    "On Review No pain, no OB. " * 3)
SHORT_STRUCTURED = ('Observations\nHR 112\nBP 96/60\n\nPlan\nStart drug A 1 mg daily if needed.')


class HollowGuardTest(unittest.TestCase):
    def setUp(self):
        self.config = dict(agent.DEFAULTS, prescreen=False, api_key='test-key-never-a-real-secret')

    def no_call(self, _payload):
        self.fail('The guard must refuse before any model call')

    def test_a_long_pdf_text_letter_is_refused_not_returned_whole(self):
        self.assertGreaterEqual(len(PDF_LETTER), 1000)
        with self.assertRaisesRegex(ValueError, 'could not be summarised'):
            distill.run(self.config, PDF_LETTER, self.no_call, protect=True)

    def test_the_refusal_names_no_text_from_the_document(self):
        try:
            distill.run(self.config, PDF_LETTER, self.no_call, protect=True)
        except ValueError as error:
            self.assertEqual(distill.NO_STRUCTURE_REFUSAL, str(error))
            self.assertNotIn('Pritchard', str(error))

    def test_a_short_note_of_protected_sections_alone_is_still_answered_without_a_model_call(self):
        output = distill.run(self.config, SHORT_STRUCTURED, self.no_call, protect=True)
        self.assertEqual(['Observations\nHR 112\nBP 96/60', 'Plan\nStart drug A 1 mg daily if needed.'],
                         [p['text'] for p in output['points']])

    def test_a_long_note_with_recognised_sections_is_not_judged_hollow(self):
        source = 'History\nConfused for three days.\n\n' + 'Impression\nPossible infection.\n\n' * 1 + (
            'Observations\nHR 112\nBP 96/60\n\n' * 1) + 'Plan\nStart drug A 1 mg daily if needed.'
        context = distill.source_context(source)
        self.assertFalse(distill.hollow_document(source + ' ' * 1200, context))

    # ---- review of #6454 (agent 4): a note whose few long sections carry their own headings is a complete note ----

    TWO_LONG_SECTIONS = (
        "Plan\n" + "\n".join(
            f"{i}. Continue {drug} as prescribed, review the dose at the next visit and arrange blood tests in four weeks "
            f"to check the result." for i, drug in enumerate(
                ["metformin 500 mg twice daily", "ramipril 5 mg daily", "atorvastatin 20 mg at night",
                 "salbutamol inhaler as needed", "omeprazole 20 mg daily"], 1))
        + "\n\nMedications\n" + "\n".join(
            f"- {drug} taken regularly according to the instructions on the box, no missed doses reported by the patient or family."
            for drug in ["Metformin 500 mg", "Ramipril 5 mg", "Atorvastatin 20 mg", "Salbutamol inhaler", "Omeprazole 20 mg"]))

    def test_a_long_note_of_a_few_long_headed_sections_is_answered_not_refused(self):
        self.assertGreaterEqual(len(self.TWO_LONG_SECTIONS), 1000)
        context = distill.source_context(self.TWO_LONG_SECTIONS)
        self.assertGreaterEqual(sum(len(t) for t in context['passages'].values()) / len(context['passages']), 500)
        self.assertFalse(distill.hollow_document(self.TWO_LONG_SECTIONS, context))
        output = distill.run(self.config, self.TWO_LONG_SECTIONS, self.no_call, protect=True)
        self.assertEqual(['Plan', 'Medications'], [p['text'].split('\n', 1)[0] for p in output['points']])

    def test_the_heading_condition_does_not_rescue_text_the_host_could_not_split(self):
        # A PDF's wrapped chunks with no heading of the host's lists in them: long runs of sentences are not sections. (Text with a
        # recognisable heading is cut at it once the structure recovery of #6457 is in; this one has none, so it stays one chunk.)
        chunk = ("The patient was seen on the ward and the plan for the next days was discussed at length with the family, "
                 "including the investigations that are needed once she has been stabilised and the people who will visit. " * 3)
        source = "\nPage 1:\nFictional Valley Health Network (FAKE)\n" + chunk + "\n\n" + chunk
        context = distill.source_context(source)
        self.assertTrue(distill.hollow_document(source, context))

    FILL = ("The patient reports three days of cough and fever with chills at night and denies chest pain or shortness of breath "
            "at rest. There has been no recent travel and no sick contacts at home. ")

    def test_a_long_note_with_any_heading_the_host_recognises_is_answered(self):
        # Review of agent 2 on b450a32ef2: the guard's own heading list was shorter than the host's recogniser.
        for first, second in [("Initial Observations", "ED Diagnosis"), ("Drug Allergies", "Transfer"),
                              ("Investigation", "Medication"), ("Reason for Admission", "Course in Hospital"),
                              ("Labs", "Imaging"), ("Past Surgical History", "Plan"), ("PLAN:", "MEDICATIONS:"),
                              ("Hospital Course", "Discharge Plan")]:
            with self.subTest(first=first, second=second):
                source = f"{first}\n{self.FILL * 4}\n\n{second}\n{self.FILL * 4}"
                self.assertGreaterEqual(len(source), 1000)
                self.assertFalse(distill.hollow_document(source, distill.source_context(source)))

    def test_the_host_recogniser_is_the_one_source_of_the_heading_names(self):
        import document_hybrid
        for name in ["Presenting complaint", "History of presenting complaint", "Systems review", "Review of systems",
                     "Past medical history", "Family history", "Social history", "On examination", "Examination",
                     "Current medications", "Medication", "Drug allergy", "Allergies", "Investigations", "Test results",
                     "Initial observations", "Vital signs", "ED diagnosis", "Impression", "Procedure", "Referral",
                     "Disposition", "Transfer", "Plan", "Next steps", "Plan:", "Assessment and Plan", "Labs", "Imaging"]:
            self.assertTrue(document_hybrid.section_heading(name), name)
        for line in ["Plan 1. Review in clinic.", "Page 2:", "Next Steps: - Decision to perform", "Smith, John"]:
            self.assertFalse(document_hybrid.section_heading(line), line)

    def test_only_a_listed_heading_alone_on_the_first_line_counts_as_one(self):
        self.assertTrue(distill.opens_with_heading("Plan\n1. Review."))
        self.assertTrue(distill.opens_with_heading("Past Medical History:\nAsthma."))
        self.assertFalse(distill.opens_with_heading("Page 2:\nPlan 1. Review."))
        self.assertFalse(distill.opens_with_heading("Plan 1. Review in clinic."))
        self.assertFalse(distill.opens_with_heading("Family History Nil relevant\nSystems Review Cardiovascular: none"))
        self.assertFalse(distill.opens_with_heading("Plan"))   # a heading with nothing after it

    def test_the_guard_is_by_structure_only_below_the_length_floor(self):
        context = distill.source_context(PDF_LETTER[:600])
        self.assertFalse(distill.hollow_document(PDF_LETTER[:600], context))


if __name__ == '__main__':
    unittest.main()
