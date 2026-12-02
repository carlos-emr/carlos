# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""review_typos: a reviewer issue whose only content is a typo in the NOTE is set aside; every real issue still blocks.
FAKE text only, no model."""
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import document_distill as distill  # noqa: E402
import openrouter_agent as agent  # noqa: E402
import review_typos as typos  # noqa: E402

PASSAGES = {
    "19": "Plan\nStar IV cefuroxime 1.5 g as pre-po antibiotics. Prepare for laparoscopic appendectomy later today.",
    "2": "Mild ajaemia (Hb 1.2 g/dL). Omeprazole 20 mg daaily.",
    "15": "On evidence of obstruction or perforation. Right lower quadrant tender. Fever 38.9 C.",
}


def aside(issue):
    return typos.non_blocking(issue, PASSAGES)


class SetAside(unittest.TestCase):
    def test_a_request_to_correct_a_typo_of_the_note_is_set_aside(self):
        for issue in ("Point citing ['19'] contains a typo 'Star' instead of 'Start'. Correction: Change 'Star' to 'Start'.",
                      "Source 19: Plan item 2 contains typo 'pre-po' instead of 'pre-op'. Correction: Change 'pre-po' to 'pre-op'.",
                      "Source 19: Plan item 2 states 'Star IV cefuroxime... as pre-po antibiotics'. The draft must correct "
                      "'Star' to 'Start' and 'pre-po' to 'pre-op' to accurately reflect the intended medical instruction.",
                      "Source 2: 'ajaemia' is a typo for 'anaemia'. The draft retains the typo. Correction: Change "
                      "'daaily' to 'daily'."):
            self.assertEqual("typo-pairs", aside(issue), issue)

    def test_an_issue_that_says_itself_that_nothing_needs_changing_is_set_aside(self):
        self.assertEqual("self-cleared", aside("Source 2: 'daaily' is a typo for 'daily'; draft correctly states 'daily'. "
                                                "No correction needed."))
        self.assertEqual("self-cleared", aside("Source 2: This is a typo in the source. Since the source is protected, it is "
                                                "not a generated error. Do not flag, this is not an issue to report."))


class StillBlocks(unittest.TestCase):
    def test_a_correction_that_changes_a_number_a_name_or_a_meaning_blocks(self):
        for issue in (
            "Source 2: 'Hb 1.2 g/dL' should be 'Hb 12 g/dL'. Correction: Change '1.2' to '12'.",          # digits
            "Source 15: Change 'On evidence' to 'No evidence' in the draft point citing source 15.",       # flips a negation
            "Source 15: Change 'Right' to 'Left' in the draft.",                                            # opposite, too far
            "Source 19: The draft must correct 'Star' to 'Stop' in the plan.",                              # a different word
            "Source 19: Change 'Star' to 'Start'. However, the draft also omits the timing 'later today'.",  # a real omission
            "Source 19: Plan item 2 states 'Star IV cefuroxime'. The draft incorrectly gives the dose of 1.5 g. "
            "Correction: Change 'Star' to 'Start'.",                                                         # real fault + typo
        ):
            self.assertIsNone(aside(issue), issue)

    def test_a_typo_the_named_passage_does_not_hold_is_the_models_own_error_and_blocks(self):
        self.assertIsNone(aside("Source 19: The draft contains the typo 'Statr' instead of 'Start'. Correction: Change "
                                "'Statr' to 'Start'."))

    def test_an_issue_naming_no_passage_blocks(self):
        self.assertIsNone(aside("The draft contains a typo 'Star' instead of 'Start'. Correction: Change 'Star' to 'Start'."))

    def test_hypo_for_hyper_and_pre_for_post_are_never_typos_of_each_other(self):
        passages = {"3": "Hypotension noted. Pre-operative bloods taken."}
        self.assertIsNone(typos.non_blocking("Source 3: Change 'Hypotension' to 'Hypertension'.", passages))
        self.assertIsNone(typos.non_blocking("Source 3: Change 'Pre-operative' to 'Post-operative'.", passages))

    def test_an_issue_that_only_mentions_no_correction_inside_a_complaint_blocks(self):
        self.assertIsNone(aside("Source 2: The draft omits the allergy. No correction needed to the spelling."))
        self.assertIsNone(aside("Source 2: Draft incorrectly states the dose. Correction: Change 'daaily' to 'twice daily'. "
                                "No correction needed elsewhere."))


class InTheRun(unittest.TestCase):
    SOURCE = "History\nChest pain for two days. Mild ajaemia noted.\n\nPlan\nReview in clinic."

    def run_with(self, replies):
        config = dict(agent.DEFAULTS, api_key="test-key-never-a-real-secret")
        replies, trace = iter(replies), []
        output = distill.run(config, self.SOURCE, lambda payload: next(replies), trace, protect=True)
        return output, trace

    DRAFT = {"points": [{"text": "Chest pain for two days with mild anaemia.", "evidence_ids": ["1"]}]}

    def test_a_review_whose_only_issue_is_a_source_typo_approves_the_first_draft(self):
        review = {"issues": ["Source 1: 'Mild ajaemia' is a typo for 'anaemia'. The draft correctly states 'anaemia'. "
                             "No correction needed."]}
        output, trace = self.run_with([self.DRAFT, review])
        self.assertEqual(1, trace[-1]["typo_issues_set_aside"])
        self.assertEqual([], trace[-1]["issues"])
        self.assertTrue(any("anaemia" in point["text"] for point in output["points"]))

    def test_a_real_issue_beside_a_typo_issue_still_gets_the_repair_attempt(self):
        review = {"issues": ["Source 1: 'Mild ajaemia' is a typo for 'anaemia'. No correction needed.",
                             "Source 1: The draft omits the duration of the pain."]}
        replies = [self.DRAFT, review, self.DRAFT, {"issues": []}]
        output, trace = self.run_with(replies)
        self.assertEqual(2, len(trace))
        self.assertEqual(["Source 1: The draft omits the duration of the pain."], trace[0]["issues"])


if __name__ == "__main__":
    unittest.main()
