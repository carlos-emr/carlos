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
        self.config = dict(agent.DEFAULTS, api_key='test-key-never-a-real-secret')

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

    def test_the_guard_is_by_structure_only_below_the_length_floor(self):
        context = distill.source_context(PDF_LETTER[:600])
        self.assertFalse(distill.hollow_document(PDF_LETTER[:600], context))


if __name__ == '__main__':
    unittest.main()
