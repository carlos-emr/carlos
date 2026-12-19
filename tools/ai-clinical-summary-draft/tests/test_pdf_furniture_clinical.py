# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""Page furniture is never a clinical line (review of #6457): FAKE PDF-extractor text, scripted model, no network."""
from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import document_distill as distill  # noqa: E402
import openrouter_agent as agent  # noqa: E402
import pdf_structure as ps  # noqa: E402


def doc(*pages):
    return ''.join(f"\nPage {n}:\n{body}" for n, body in enumerate(pages, 1))


CASES = [
    ("an allergy banner on two pages",
     doc("Allergies: Penicillin - anaphylaxis\nHistory\nTwo days of cough and fever.\n\nPlan\nStart doxycycline 100 mg daily.",
         "Allergies: Penicillin - anaphylaxis\nExamination\nChest clear. Temperature 38.1.\n\nImpression\nChest infection."),
     "Allergies: Penicillin - anaphylaxis"),
    ("a clinical sentence on two pages",
     doc("History\nTwo days of cough.\n\nContinue current medications.\n\nExamination\nChest clear.",
         "Plan\nReview in two weeks.\n\nContinue current medications.\n\nImpression\nChest infection."),
     "Continue current medications."),
    ("a phone instruction near the end of a page",
     doc("History\nTwo days of cough.\n\nPlan\nPhone 416-555-0100 if the cough has not settled in a week.", "Impression\nChest infection."),
     "Phone 416-555-0100 if the cough has not settled in a week."),
    ("a fax instruction as the first line of a page",
     doc("Fax 613-555-0199 the ECG to cardiology today.\nHistory\nChest pain on exertion.\n\nPlan\nExercise ECG.", "Impression\nPossible angina."),
     "Fax 613-555-0199 the ECG to cardiology today."),
    ("the same lab comment on two pages",
     doc("Results\nPotassium 4.1 mmol/L within the normal range\n\nHistory\nCough.",
         "Results\nPotassium 4.1 mmol/L within the normal range\n\nImpression\nChest infection."),
     "Potassium 4.1 mmol/L within the normal range"),
    ("a clinical tail after confidentiality wording",
     doc("History\nTwo days of cough.\n\nConfidential report: Resuscitation status DNAR.\n\nPlan\nReview tomorrow.", "Impression\nChest infection."),
     "Resuscitation status DNAR"),
    ("a medicine's wording",
     doc("History\nEczema of the hands.\n\nPlan\nBetamethasone cream 0.1 % intended only for external use on the hands, twice daily.", "Impression\nEczema."),
     "intended only for external use"),
]


class ClinicalLinesAreNotFurniture(unittest.TestCase):
    def test_no_clinical_line_is_dropped_as_page_furniture(self):
        for label, source, needle in CASES:
            furniture = ps.boilerplate_lines(source)
            self.assertFalse([line for line in furniture if needle in line], label)

    def test_a_repeated_protected_line_does_not_refuse_the_document(self):
        config = dict(agent.DEFAULTS, prescreen=False, api_key="test-key-never-a-real-secret")
        source = CASES[0][1]
        replies = lambda payload: ({"issues": []} if "issues" in payload["response_format"]["json_schema"]["schema"]["properties"]
                                   else {"points": []})
        result = distill.run(config, source, replies, [], protect=True)
        self.assertTrue(any("Penicillin - anaphylaxis" in point["text"] for point in result["points"]))

    def test_the_letterhead_a_page_repeats_at_its_edge_is_still_furniture(self):
        source = doc("Fictionville Family Clinic\nTel 613-555-0100  Fax 613-555-0101\nHistory\nTwo days of cough.",
                     "Fictionville Family Clinic\nTel 613-555-0100  Fax 613-555-0101\nImpression\nChest infection.\n\nThis fax is intended only for the addressee.")
        furniture = ps.boilerplate_lines(source)
        self.assertIn("Fictionville Family Clinic", furniture)
        self.assertIn("Tel 613-555-0100  Fax 613-555-0101", furniture)
        self.assertIn("This fax is intended only for the addressee.", furniture)

    def test_a_status_banner_repeated_on_every_page_is_never_dropped(self):
        # Re-review of #6457: a banner at the same edge of two pages is not furniture, and a lost DNAR line is the worst loss.
        banners = ["Resuscitation status: DNAR", "Isolation: contact precautions MRSA positive", "Falls risk: HIGH, bed alarm on",
                   "Non weight bearing left leg", "Nil by mouth until reviewed by surgeons", "Interpreter required: Punjabi",
                   "Allergy alert: latex", "Do not resuscitate", "Hearing impaired - speak clearly", "Anticoagulated: warfarin",
                   "Confidential: do not disclose diagnosis to family", "Patient requests no printed copies sent home",
                   "Phone interpreter required: Punjabi", "Fax results to cardiology Friday"]
        for banner in banners:
            for place in ("top", "bottom"):
                page = lambda body: (f"{banner}\n{body}" if place == "top" else f"{body}\n{banner}")
                source = doc(page("History\nTwo days of cough.\n\nPlan\nReview in a week."),
                             page("Examination\nChest clear.\n\nImpression\nChest infection."))
                self.assertNotIn(banner, ps.boilerplate_lines(source), f"{banner} ({place})")

    def test_a_banner_that_also_carries_a_furniture_token_is_still_a_banner(self):
        # Second re-review of #6457: a token of furniture shape inside a banner does not make the line furniture.
        banners = [
            "Resuscitation status: DNAR - see form, MRN 4455", "DNAR in place (DOB on wristband checked)",
            "Interpreter required: Punjabi - line 416-555-0199", "Interpreter booked: Phone 416-555-0100",
            "Isolation: contact precautions - Infection Control Department aware",
            "Nil by mouth until reviewed by the surgical team at Fictional General Hospital",
            "Falls risk: HIGH, bed alarm on, call the ward desk on ext 4412",
            "Confidential: do not disclose information to family",
            "Confidential - patient has asked that no information is given to the husband",
            "Do not discuss results with the patient's employer: confidential to the care team",
            "Patient name alert: two patients with the same surname on this ward",
            "Date of birth differs between systems, verify identity before any procedure",
            "Health card expired - ask the patient for the new card",
            "Risk of harm to staff: lone working not permitted, see Psychiatry Department",
            "Needs two person assist; contact Physiotherapy Services if unsure",
            "Printed copy given to patient - do not give a second copy", "Page the on-call doctor 3 for any change"]
        for banner in banners:
            for place in ("top", "bottom"):
                page = lambda body: (f"{banner}\n{body}" if place == "top" else f"{body}\n{banner}")
                source = doc(*(page(f"History\nTwo days of cough.\n\nPlan\nStart doxycycline, page {n}.") for n in range(3)))
                self.assertNotIn(banner, ps.boilerplate_lines(source), f"{banner} ({place})")

    def test_furniture_made_of_several_furniture_parts_is_still_furniture(self):
        lines = ["Fictional Valley Health Network  |  Tel 613-555-0100  |  Fax 613-555-0101",
                 "Fictionville Regional Cancer Centre  -  confidential patient information", "Maplewood Test Family Health Team",
                 "Fictional Valley Hospital - Clinical Record", "FAKE-Haddad, Omar   DOB 1967-05-18   Accession 0000-FAKE   CT abdomen",
                 "214 Harbour Street, Suite 300, Fictionville ON  K0X 0A0", "Fax from: FGH ED   Page 1 of 2   Printed 2026-02-14 03:32",
                 "Confidential: for the addressee only."]
        for line in lines:
            source = doc(f"{line}\nTel 613-555-0100  Fax 613-555-0101\nHistory\nTwo days of cough.",
                         f"{line}\nTel 613-555-0100  Fax 613-555-0101\nImpression\nChest infection.")
            self.assertIn(line, ps.boilerplate_lines(source), line)

    def test_a_status_banner_survives_the_whole_run_next_to_furniture(self):
        source = doc("Fictionville Family Clinic\nTel 613-555-0100  Fax 613-555-0101\nResuscitation status: DNAR\nHistory\nTwo days of cough.",
                     "Fictionville Family Clinic\nTel 613-555-0100  Fax 613-555-0101\nResuscitation status: DNAR\nImpression\nChest infection.")
        furniture = ps.boilerplate_lines(source)
        self.assertIn("Fictionville Family Clinic", furniture)
        self.assertNotIn("Resuscitation status: DNAR", furniture)

    def test_a_bare_organisation_name_is_furniture_only_beside_another_furniture_line(self):
        # "Isolation Precautions Team" has an organisation's shape and is a status banner: alone, it stays text.
        banners = ["Isolation Precautions Team", "Nil By Mouth Service", "Do Not Resuscitate Order Dept"]
        for banner in banners:
            alone = doc(f"{banner}\nHistory\nTwo days of cough.", f"{banner}\nImpression\nChest infection.")
            self.assertNotIn(banner, ps.boilerplate_lines(alone), banner)
        beside = doc("Fictionville Family Clinic\n214 Harbour Street, Suite 300\nHistory\nCough.",
                     "Fictionville Family Clinic\n214 Harbour Street, Suite 300\nImpression\nChest infection.")
        self.assertIn("Fictionville Family Clinic", ps.boilerplate_lines(beside))

    def test_a_banner_with_a_furniture_shaped_start_and_a_free_tail_is_still_a_banner(self):
        # Third re-review of #6457: identity, printed, fax and confidential lines whose tail carries a status.
        banners = [
            "Confidential: this patient has a DNAR order in place", "Confidential: this patient is under police protection",
            "CONFIDENTIAL: this patient is a staff member", "Confidential: for the care team - patient is HIV positive",
            "Smith, John  MRN 4455  DOB 1950-01-01  DNAR in place", "FAKE-Doe, Jane DOB 1950-01-01 MRN 77 ALLERGY: penicillin anaphylaxis",
            "Smith, John - DOB 1950-01-01 - Falls risk HIGH", "Printed 2 Dec 2026 - patient is DNAR",
            "Fax to the Infection Control Department 613-555-0100", "Page 2 - patient is on contact isolation",
            "See 12 Oak Street ward for isolation", "Page footer: Patient is DNAR"]
        for banner in banners:
            for place in ("top", "bottom"):
                page = lambda body: (f"{banner}\n{body}" if place == "top" else f"{body}\n{banner}")
                source = doc(*(page("History\nTwo days of cough.\n\nPlan\nStart doxycycline.") for _ in range(3)))
                self.assertNotIn(banner, ps.boilerplate_lines(source), f"{banner} ({place})")

    def test_a_phone_line_is_only_labels_and_numbers(self):
        for line in ("Tel 613-555-0100  Fax 613-555-0101", "Fax from: Fictionville Imaging", "Phone: 613-555-0100 | Fax: 613-555-0101"):
            self.assertTrue(ps.is_phone_line(line), line)
        for line in ("Phone 416-555-0100 if the cough has not settled", "Fax 613-555-0199 the ECG to cardiology today."):
            self.assertFalse(ps.is_phone_line(line), line)


if __name__ == "__main__":
    unittest.main()
