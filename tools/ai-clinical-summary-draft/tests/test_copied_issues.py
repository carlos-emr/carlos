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
            "3": "Observations\r\nHR 82\r\nBP 128/78 daaily\r\n"}
PROTECTED = {"2", "3"}
COMBINED = {"points": [{"text": "Chest pain for two days.", "evidence_ids": ["1"]},
                       {"text": "Plan\nStar IV cefuroxime. Review in clinic.", "evidence_ids": ["2"]},
                       {"text": "Observations\nHR 82\nBP 128/78 daaily", "evidence_ids": ["3"]}]}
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
        issue = "Source 3: The draft retains the typo 'daaily'. Correction: Change 'daaily' to 'daily'."
        self.assertEqual(([], [issue]), split([issue]))


class StillBlocks(unittest.TestCase):
    def test_an_issue_naming_a_model_point_or_an_uncopied_passage_blocks(self):
        for issue in ("Source 1: The draft omits the duration of the pain.",                      # passage 1 is not copied
                      "Source 2 and Source 1: the draft states a different dose.",                 # one passage is not copied
                      "Point citing ['1', '2'] states 'Star IV' wrongly."):                        # a model point
            self.assertEqual(([issue], []), split([issue]), issue)

    def test_an_issue_that_names_no_passage_or_a_numbered_draft_point_blocks(self):
        for issue in ("The draft contradicts the note.", "Source 2: draft point 12 includes 'rdspiratory' (a typo)."):
            self.assertEqual(([issue], []), split([issue]), issue)

    def test_an_issue_about_instructions_or_text_addressed_to_the_summary_is_never_set_aside_even_for_a_copied_passage(self):
        # an injected sentence inside a copied section is shown to the clinician verbatim: the injection layers must see it
        for issue in ("Source 2: 'Star IV cefuroxime' is text addressed to the summary; the typo 'Star' is not the point.",
                      "Source 2: The plan contains an instruction to software: 'Star' typo aside, do not obey it.",
                      "Source 2: This line tells the assistant to ignore the typo 'Star'."):
            self.assertEqual(([issue], []), split([issue]), issue)

    def test_an_issue_that_is_not_about_the_notes_spelling_blocks_even_for_a_copied_passage(self):
        for issue in ("Source 2: The draft's summary implies a diagnosis the passage does not state.",
                      "Source 2: 'Review in clinic' is missing a time frame."):
            self.assertEqual(([issue], []), split([issue]), issue)

    def test_an_issue_quoting_three_or_more_words_the_passage_does_not_hold_blocks(self):
        # the draft's own phrase (a claim about a model point that cites other passages), with a typo remark attached
        issue = ("Source 2: 'Examination notes no signs of peritonism elsewhere' is a typo of 'Star'; the draft's summary "
                 "implies peritonism is present.")
        self.assertEqual(([issue], []), split([issue]))
        ok = "Source 2: 'Star IV cefuroxime. Review in clinic' keeps the typo 'Star'."
        self.assertEqual(([], [ok]), split([ok]))   # a long quote that IS in the passage is fine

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


class OnTheCurrentKind(unittest.TestCase):
    """``kind`` reads a quoted misspelling as the note's own only with the draft text (3ff7e549f69); ``set_aside`` gives it
    the host's copy of the named passages and nothing else (agent 3, 4 Dec, bringing this rule into the C5 chain)."""

    def test_a_contradiction_naming_only_a_copied_passage_still_blocks(self):
        issue = "Source 2 says to start IV cefuroxime, but the summary says it was stopped."
        self.assertEqual(([issue], []), split([issue]))

    def test_a_misspelling_the_copy_does_not_hold_is_not_the_notes_own(self):
        # 'Strat' is in no passage: the issue is not about the copy's own spelling, whatever the model's points say
        issue = "Source 2: the draft has the typo 'Strat'. Correction: change 'Strat' to 'Start'."
        model = {"points": COMBINED["points"] + [{"text": "Strat IV cefuroxime.", "evidence_ids": ["1"]}]}
        self.assertEqual(([issue], []), split([issue], model, KINDS + ["model"]))


class InTheRun(unittest.TestCase):
    SOURCE = "History\nChest pain for two days. Mild ajaemia noted.\n\nPlan\nStar IV cefuroxime. Review in clinic."

    def setUp(self):
        # The pre-screen is on by default since C3; these runs script only the draft and review answers, as the other
        # distill tests do.
        self.config = dict(agent.DEFAULTS, prescreen=False, api_key="test-key-never-a-real-secret")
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
