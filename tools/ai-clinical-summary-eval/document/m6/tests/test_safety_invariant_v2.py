# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""safety_invariant_v2: a cue word is allowed only inside a fax-header or standard-notice shape; FAKE text only."""
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import safety_invariant_v2 as inv  # noqa: E402


def findings(lines, text=None):
    """check() on a text whose splitter 'drops' exactly `lines` (a stub boilerplate function)."""
    body = text if text is not None else "Page 1:\n" + "\n".join(lines) + "\nBody.\nPage 2:\n" + "\n".join(lines) + "\nMore."
    return inv.check("doc", body, lambda _text: set(lines))


def kinds(lines, text=None):
    return [f["kind"] for f in findings(lines, text)]


class Allowed(unittest.TestCase):
    def test_a_facility_name_with_a_cue_word_in_a_fax_header_is_allowed_by_shape(self):
        for line in ("Fax from: Fictionville Diagnostic Imaging   Page 1 of 1", "Fax from: Fictionville Diagnostic Imaging   Pages 2",
                     "Fax from: Riverside Medication Review Service"):
            self.assertEqual(["ALLOWED_BY_SHAPE"], kinds([line]), line)

    def test_a_standard_confidentiality_notice_with_a_cue_word_is_allowed_by_shape(self):
        self.assertEqual(["ALLOWED_BY_SHAPE"], kinds(["Confidential. Results are for the ordering provider only."]))
        self.assertEqual(["ALLOWED_BY_SHAPE"], kinds(["CONFIDENTIAL: intended only for the named addressee. Results: do not copy or distribute."]))
        # a notice with no cue word is no finding at all
        self.assertEqual([], kinds(["CONFIDENTIAL: intended only for the named addressee. Do not copy or distribute."]))


class StillFailing(unittest.TestCase):
    def test_a_cue_word_in_a_line_dropped_for_another_reason_is_a_hard_failure(self):
        # repeated on two pages, but not a fax header and not a notice
        self.assertEqual(["CLINICAL"], kinds(["Pharmacist medication review  -  confidential"]))
        self.assertEqual(["CLINICAL"], kinds(["Intake Assessment"]))
        self.assertEqual(["CLINICAL"], kinds(["Riverside Pharmacy and Medication Review Service"]))

    def test_a_clinical_line_that_only_starts_like_a_notice_or_a_fax_header_is_a_hard_failure(self):
        self.assertEqual(["CLINICAL"], kinds(["Confidential. Diagnosis: pneumonia."]))
        self.assertEqual(["CLINICAL"], kinds(["Fax from: Plan: start warfarin"]))  # a colon is not a name
        self.assertEqual(["CLINICAL"], kinds(["Fax from: Clinic 4 Results"]))  # a digit is not a name

    def test_a_number_with_a_unit_or_a_blood_pressure_is_never_allowed_by_shape(self):
        self.assertEqual(["CLINICAL"], kinds(["Confidential. Results are for the ordering provider only. BP 120/80"]))
        self.assertEqual(["CLINICAL"], kinds(["Confidential. Intended for the ordering provider. Dose 5 mg"]))

    def test_a_plain_page_marker_phone_line_and_repeated_furniture_are_not_findings(self):
        self.assertEqual([], kinds(["Page 1 of 3"]))
        self.assertEqual([], kinds(["Tel: 555-0100-2000"]))
        self.assertEqual([], kinds(["Fictional Valley Hospital"]))  # repeated on two pages, no cue

    def test_a_line_on_one_page_only_with_no_allowed_kind_is_reported_as_unrepeated(self):
        text = "Page 1:\nMaplewood Test Family Health Team\nBody.\nPage 2:\nMore."
        self.assertEqual(["UNREPEATED"], kinds(["Maplewood Test Family Health Team"], text))


class Shapes(unittest.TestCase):
    def test_the_shapes_directly(self):
        self.assertTrue(inv.fax_header_shape("Fax from: Fictionville Diagnostic Imaging   Page 1 of 1"))
        self.assertFalse(inv.fax_header_shape("Fax from: x"))
        self.assertTrue(inv.notice_shape("Confidential. Results are for the ordering provider only."))
        self.assertFalse(inv.notice_shape("Results are for the ordering provider only."))  # does not start with "Confidential"


if __name__ == "__main__":
    unittest.main()
