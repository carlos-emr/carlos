# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""copied_issues: an issue about host-copied, verbatim text is set aside and never reaches the model; any claim about a
model point, an uncopied passage or a copy that is not verbatim still blocks. FAKE text only, no model."""
import copy
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import copied_issues as ci  # noqa: E402
import document_distill as distill  # noqa: E402
import openrouter_agent as agent  # noqa: E402

PASSAGES = {"1": "History\nChest pain for two days.", "2": "Plan\nStar IV cefuroxime. Review in clinic.",
            "3": "Observations\r\nHR 82\r\nBP 128/78\r\n"}
PROTECTED = {"2", "3"}
COMBINED = {"points": [{"text": "Chest pain for two days.", "evidence_ids": ["1"]},
                       {"text": "Plan\nStar IV cefuroxime. Review in clinic.", "evidence_ids": ["2"]},
                       {"text": "Observations\nHR 82\nBP 128/78", "evidence_ids": ["3"]}]}
KINDS = ["model", "protected", "protected"]


def split(issues, combined=COMBINED, kinds=KINDS):
    return ci.set_aside(issues, combined, kinds, PASSAGES, PROTECTED, "protected")


class SetAside(unittest.TestCase):
    def test_a_request_to_correct_the_notes_own_typo_in_a_copied_passage_is_set_aside(self):
        issue = "Source 2: 'Star IV cefuroxime' contains the typo 'Star'. The draft must correct 'Star' to 'Start'."
        kept, aside = split([issue])
        self.assertEqual(([], [issue]), (kept, aside))

    def test_a_point_citing_only_copied_passages_is_covered_in_the_same_way(self):
        issue = "Point citing ['2', '3'] retains the typo 'Star' from the source. Correction: Change 'Star' to 'Start'."
        self.assertEqual(([], [issue]), split([issue]))

    def test_the_copy_is_checked_after_the_hosts_own_normalisation(self):
        # passage 3 has CRLF and a trailing newline; the copy has LF and no trailing whitespace: that IS verbatim for the host
        self.assertEqual(([], ["Source 3: 'HR 82' reading is odd."]), split(["Source 3: 'HR 82' reading is odd."]))


class StillBlocks(unittest.TestCase):
    def test_an_issue_naming_a_model_point_or_an_uncopied_passage_blocks(self):
        for issue in ("Source 1: The draft omits the duration of the pain.",                      # passage 1 is not copied
                      "Source 2 and Source 1: the draft states a different dose.",                 # one passage is not copied
                      "Point citing ['1', '2'] states 'Star IV' wrongly."):                        # a model point
            self.assertEqual(([issue], []), split([issue]), issue)

    def test_an_issue_that_names_no_passage_or_a_numbered_draft_point_blocks(self):
        for issue in ("The draft contradicts the note.", "Source 2: draft point 12 includes 'rdspiratory' (a typo)."):
            self.assertEqual(([issue], []), split([issue]), issue)

    def test_a_copy_that_is_not_verbatim_at_review_time_blocks(self):
        issue = "Source 2: 'Star IV cefuroxime' contains the typo 'Star'."
        altered = copy.deepcopy(COMBINED)
        altered["points"][1]["text"] = "Plan\nStart IV cefuroxime. Review in clinic."          # a fault inside a copied point
        self.assertEqual(([issue], []), split([issue], altered))
        self.assertEqual(([issue], []), split([issue], COMBINED, ["model", "model", "protected"]))  # not tagged as copied
        missing = {"points": [COMBINED["points"][0], COMBINED["points"][2]]}
        self.assertEqual(([issue], []), split([issue], missing, ["model", "protected"]))             # no copy at all

    def test_an_unknown_passage_or_no_protected_set_blocks(self):
        issue = "Source 9: 'x' is a typo."
        self.assertEqual(([issue], []), split([issue]))
        self.assertEqual(([issue := "Source 2: typo."], []), ci.set_aside([issue], COMBINED, KINDS, PASSAGES, set(), "protected"))


class InTheRun(unittest.TestCase):
    SOURCE = "History\nChest pain for two days. Mild ajaemia noted.\n\nPlan\nStar IV cefuroxime. Review in clinic."

    def setUp(self):
        self.config = dict(agent.DEFAULTS, api_key="test-key-never-a-real-secret")
        self.context = distill.source_context(self.SOURCE)
        self.protected = distill.protected_ids(self.context)
        self.calls = []

    def run_with(self, replies):
        replies = iter(replies)

        def complete(payload):
            self.calls.append(copy.deepcopy(payload))
            return next(replies)

        trace = []
        return distill.run(self.config, self.SOURCE, complete, trace, protect=True), trace

    def draft(self):
        free = next(ref for ref in self.context["passages"] if ref not in self.protected)
        return {"points": [{"text": "Chest pain for two days.", "evidence_ids": [free]}]}

    def plan_ref(self):
        return next(ref for ref in self.protected)

    def test_a_review_that_only_asks_to_correct_a_copied_passage_approves_and_never_reaches_the_model(self):
        ref = self.plan_ref()
        review = {"issues": [f"Source {ref}: the plan contains the typo 'Star'. The draft must correct 'Star' to 'Start'."]}
        output, trace = self.run_with([self.draft(), review])
        self.assertEqual(1, trace[-1]["host_copied_issues_set_aside"])
        self.assertEqual([], trace[-1]["issues"])
        self.assertEqual(2, len(self.calls))  # the draft and the review: the model was never asked to fix the note
        self.assertTrue(any("Star IV" in point["text"] for point in output["points"]))  # the note's own words stay

    def test_a_real_issue_beside_it_is_sent_to_the_model_without_the_copied_one(self):
        ref = self.plan_ref()
        free = next(r for r in self.context["passages"] if r not in self.protected)
        review = {"issues": [f"Source {ref}: the plan contains the typo 'Star'. The draft must correct 'Star' to 'Start'.",
                             f"Source {free}: The draft omits the word 'mild' anaemia."]}
        self.run_with([self.draft(), review, self.draft(), {"issues": []}])
        sent = self.calls[2]["messages"][1]["content"]
        self.assertIn("omits the word", sent)
        self.assertNotIn("must correct 'Star'", sent)


if __name__ == "__main__":
    unittest.main()
