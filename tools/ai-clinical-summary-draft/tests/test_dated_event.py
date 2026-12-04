# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""host_checks.dated_event_findings: the note's date borrowed for an earlier, undated event; FAKE text only."""
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import host_checks as checks  # noqa: E402

WARD = ("Respiratory ward round (2026-01-09)\nPresenting complaint: chest pain. Spontaneous pneumomediastinum remains "
        "stable and continues to improve. CXR shows no complications. Today the patient has no pain or shortness of breath.")


def findings(claim_text, source_text=WARD):
    output = {"claims": [{"id": "c1", "text": claim_text, "source_ids": ["note-1"]}]}
    return checks.dated_event_findings(output, [{"id": "note-1", "date": "2026-01-09", "text": source_text}])


class DatedEvent(unittest.TestCase):
    def test_the_note_date_in_front_of_an_undated_presentation_is_flagged(self):
        found = findings("On 2026-01-09, the patient presented with chest pain and a diagnosis of spontaneous pneumomediastinum.")
        self.assertEqual(1, len(found))
        self.assertEqual(("2026-01-09", "presented"), (found[0]["date"], found[0]["verb"]))

    def test_other_dates_and_verbs_are_flagged_the_same_way(self):
        self.assertEqual(1, len(findings("On January 9, the patient was admitted with chest pain.")))
        self.assertEqual(1, len(findings("On 9 January 2026, the patient was diagnosed with spontaneous pneumomediastinum.")))

    def test_a_claim_the_source_dates_or_says_today_about_is_not_flagged(self):
        # the cited sentence itself carries a relative time word
        self.assertEqual([], findings("On 2026-01-09, the patient presented with no pain or shortness of breath."))
        # the cited sentence carries its own date
        source = "Presenting complaint: chest pain since 2026-01-07."
        self.assertEqual([], findings("On 2026-01-07, the patient presented with chest pain.", source))

    def test_a_claim_that_only_resolves_a_relative_date_is_not_touched(self):
        for text in ("On 2026-01-09, the patient reported no pain or shortness of breath.",
                     "On 2026-01-09, levothyroxine was increased from 75 to 100 micrograms daily.",
                     "On 2026-01-09, a chest X-ray showed no complications."):
            self.assertEqual([], findings(text), text)

    def test_a_claim_without_a_leading_date_is_not_touched(self):
        self.assertEqual([], findings("The patient presented with chest pain."))
        self.assertEqual([], findings("Chest pain was the presenting complaint on 2026-01-09."))

    def test_a_word_and_a_number_that_are_not_a_month_and_day_are_not_a_date(self):
        # Agent 3's F2: under re.I, "[A-Z][a-z]+ \d" took these for dates and told the model to drop "day 3".
        for text in ("On day 3, the patient developed chest pain.", "On Ward 7, the patient presented with chest pain.",
                     "On aspirin 75, the patient presented with chest pain.", "On 3 doses, the patient developed chest pain.",
                     "On Decadron 4, the patient developed chest pain.", "On Januvia 50, the patient presented with chest pain.",
                     "On Septra 2, the patient developed chest pain.", "On Marvelon 1, the patient developed chest pain."):
            self.assertEqual([], findings(text), text)
        # month names still count, abbreviated too, in either order
        for text in ("On Jan 9, the patient presented with chest pain.", "On 9 Jan, the patient presented with chest pain.",
                     "On Sept. 9, 2025, the patient presented with chest pain.", "On 9 September, the patient presented with chest pain.",
                     "On March 3, the patient was admitted with chest pain.", "On Dec. 1, the patient presented with chest pain."):
            self.assertEqual(1, len(findings(text)), text)

    def test_a_claim_with_no_matching_source_words_is_left_to_the_other_checks(self):
        self.assertEqual([], findings("On 2026-01-09, the patient presented with an ankle sprain."))


class Reason(unittest.TestCase):
    def test_the_overview_route_gives_the_model_a_plain_reason(self):
        import openrouter_agent as agent  # noqa: PLC0415
        gateway = agent.Gateway(dict(agent.DEFAULTS, api_key="test-key-never-a-real-secret"), transport=lambda *a: None)
        output = {"claims": [{"id": "c1", "text": "On 2026-01-09, the patient presented with chest pain.",
                              "source_ids": ["note-1"]}], "sections": [], "coverage": []}
        reasons = gateway.flagged([{"id": "note-1", "date": "2026-01-09", "text": WARD}], output)
        self.assertIn("c1", reasons)
        self.assertTrue(any("describe without a date" in reason for reason in reasons["c1"]))


if __name__ == "__main__":
    unittest.main()
