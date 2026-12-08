# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""Clinic shorthand for follow-up ("f/u", "F/U", "fu", "review in", "see again") is a follow-up in both the overview's add-back
and the document route's protected-passage pattern; FAKE text only."""
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import document_fidelity as fidelity  # noqa: E402
import overview_addback as addback  # noqa: E402

FORMS = ("Cardiology f/u in 6 wks.", "Cardiology F/U in 6 wks.", "Cardiology fu in 6 wks.", "Cardiology FU in 6 wks.",
         "Cardiology follow up in 6 weeks.", "Cardiology follow-up in 6 weeks.", "Review in clinic in 6 weeks.",
         "Will see again in 6 weeks.", "Patient to be seen again in 6 weeks.")
NOT_FOLLOW_UP = ("Hepatitis fungus noted.", "Function fully intact.", "Seen by cardiology.", "Review of systems negative.",
                 "Fuel gauge normal.", "He is fully fit.")


class OverviewAddback(unittest.TestCase):
    def test_every_form_of_follow_up_is_found(self):
        for text in FORMS:
            with self.subTest(text):
                self.assertTrue(addback.FOLLOW.search(text))

    def test_words_that_only_contain_the_letters_are_not(self):
        for text in NOT_FOLLOW_UP:
            with self.subTest(text):
                self.assertFalse(addback.FOLLOW.search(text))

    def test_an_arranged_follow_up_in_shorthand_comes_back_as_the_notes_own_sentence(self):
        source = {"id": "note-1", "date": "2026-09-10", "text": "HF review. Symptoms stable. Continue bisoprolol 5 mg OD. Cardiology f/u in 6 wks."}
        added, counts = addback.add({"claims": [{"id": "c1", "text": "Heart failure review with stable symptoms.",
                                                 "source_ids": ["note-1"]}], "sections": [
            {"id": "plan_follow_up", "title": "Plan and follow-up", "claim_ids": []}], "coverage": []}, [source])
        self.assertEqual(1, counts["follow-up"])
        self.assertTrue(any("f/u in 6 wks" in claim["text"] for claim in added["claims"]))


class DocumentFidelity(unittest.TestCase):
    def test_every_form_is_a_follow_up_passage_the_host_protects(self):
        for text in FORMS:
            with self.subTest(text):
                self.assertTrue(fidelity.FOLLOW_UP.search(text))

    def test_words_that_only_contain_the_letters_are_not(self):
        for text in NOT_FOLLOW_UP:
            with self.subTest(text):
                self.assertFalse(fidelity.FOLLOW_UP.search(text))


if __name__ == "__main__":
    unittest.main()
