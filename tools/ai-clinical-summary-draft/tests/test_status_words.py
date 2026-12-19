# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""status_words.py: a literal port of the Java host's status_word rule; FAKE text only, no model, no network."""
import json
import re
import sys
import unittest
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent))
import document_distill as distill  # noqa: E402
import review_repair  # noqa: E402
import status_words as sw  # noqa: E402

JAVA_SERVICE = HERE.parents[2] / "src/main/java/io/github/carlos_emr/carlos/clinical/summary/DocumentSummaryService.java"
CASES = json.loads((HERE / "status-word-cases.json").read_text(encoding="utf-8"))["cases"]


def java_families():
    """The word families of the Java source, parsed from STATUS_FAMILIES."""
    text = JAVA_SERVICE.read_text(encoding="utf-8")
    block = text[text.index("STATUS_FAMILIES"):]
    block = block[:block.index(");")]
    families = []
    for group in re.findall(r"Set\.of\((.*?)\)", block, re.S):
        families.append(frozenset(re.findall(r'"([^"]+)"', group)))
    return families


class Parity(unittest.TestCase):
    @unittest.skipUnless(JAVA_SERVICE.exists(), "the Java source is not in this checkout")
    def test_the_families_are_the_java_families_word_for_word(self):
        self.assertEqual(java_families(), list(sw.FAMILIES))

    def test_the_verdict_is_the_one_the_java_method_gave_on_every_case(self):
        for case in CASES:
            with self.subTest(case["statement"][:50]):
                self.assertEqual(case["java_flags"],
                                 bool(sw.unsupported_status_words(case["statement"], case["reference"])))

    def test_there_are_cases_on_both_sides_and_in_english_and_french(self):
        self.assertTrue(any(c["java_flags"] for c in CASES) and any(not c["java_flags"] for c in CASES))
        self.assertTrue(any("programmée" in c["statement"] for c in CASES))


class Rule(unittest.TestCase):
    def test_a_status_word_its_citation_never_uses_is_flagged(self):
        self.assertEqual(["scheduled"], sw.unsupported_status_words(
            "The procedure scheduled is a shoulder replacement.", "Procedure: shoulder replacement"))

    def test_a_word_of_the_same_family_in_the_citation_supports_it(self):
        self.assertEqual([], sw.unsupported_status_words("Surgery is scheduled.", "The schedule shows surgery"))
        self.assertEqual([], sw.unsupported_status_words("Prescribed amoxicillin.", "Prescription: amoxicillin"))

    def test_other_families_do_not_support_each_other(self):
        self.assertEqual(["booked"], sw.unsupported_status_words("It was booked.", "It was scheduled."))

    def test_everyday_words_given_and_taken_are_not_status_words(self):
        self.assertEqual([], sw.unsupported_status_words("Given the history, taking into account the plan.", "History"))

    def test_the_words_are_letters_and_digits_with_nfkc_and_lower_case(self):
        self.assertEqual(["scheduled"], sw.unsupported_status_words("ＳＣＨＥＤＵＬＥＤ Monday", "Monday"))
        self.assertEqual([], sw.unsupported_status_words("scheduled2", "Monday"))  # one token, not a family word
        self.assertEqual(["scheduled"], sw.unsupported_status_words("scheduled_for Monday", "Monday"))

    def test_the_issue_names_the_first_word_only_and_never_quotes_the_document(self):
        text = sw.issue(["3"], "It was scheduled and booked.", "Seen in clinic.")
        self.assertIn('"booked"', text)
        self.assertNotIn("clinic", text)
        self.assertIsNone(sw.issue(["3"], "Seen in clinic.", "Seen in clinic."))


class HostIssues(unittest.TestCase):
    CONTEXT = {"passages": {"1": "Procedure: total right shoulder replacement", "2": "Plan\nReview in clinic in 6 weeks."},
               "mandatory_ids": []}

    def draft(self, text, refs=("1",)):
        return {"points": [{"text": text, "evidence_ids": list(refs)}]}

    def test_host_issues_asks_for_the_source_wording_of_an_unsupported_status(self):
        issues = distill.host_issues(self.draft("The procedure scheduled is a total right shoulder replacement."), self.CONTEXT)
        self.assertTrue(any("states a status" in i and "scheduled" in i for i in issues), issues)

    def test_a_point_that_copies_its_passage_has_no_status_issue(self):
        issues = distill.host_issues(self.draft("Procedure: total right shoulder replacement"), self.CONTEXT)
        self.assertFalse(any("states a status" in i for i in issues), issues)

    def test_the_issue_wording_is_never_read_as_an_omission_by_the_review_repair(self):
        issue = sw.issue(["1"], "The procedure scheduled is a shoulder replacement.", "Procedure: shoulder replacement")
        self.assertEqual("other", review_repair.kind(issue, self.CONTEXT["passages"]))
        repaired, counts = review_repair.repair(self.draft("x"), [issue], self.CONTEXT)
        self.assertIsNone(repaired)  # a statement the model made: the summary is refused, not repaired by adding a passage


class Repair(unittest.TestCase):
    CONTEXT = {"passages": {"1": "Chest pain for two days. Seen in clinic.", "2": "Review in clinic in 6 weeks."},
               "mandatory_ids": []}

    def test_a_point_that_still_says_an_unsupported_status_is_shown_as_the_documents_own_words(self):
        draft = {"points": [{"text": "Chest pain, review scheduled.", "evidence_ids": ["1"]},
                            {"text": "Review in clinic.", "evidence_ids": ["2"]}]}
        repaired, counts = sw.repair(draft, self.CONTEXT)
        self.assertEqual({"status-own-words": 1}, counts)
        self.assertEqual("Chest pain for two days. Seen in clinic.", repaired["points"][0]["text"])
        self.assertEqual("Review in clinic.", repaired["points"][1]["text"])  # untouched
        self.assertEqual("Chest pain, review scheduled.", draft["points"][0]["text"])  # the input is not changed

    def test_a_passage_too_long_to_be_a_point_is_left_as_it_was_and_never_dropped(self):
        context = {"passages": {"1": "Visit " + "x" * 2100}, "mandatory_ids": []}
        draft = {"points": [{"text": "Visit scheduled.", "evidence_ids": ["1"]}]}
        repaired, counts = sw.repair(draft, context)
        self.assertEqual({"status-unrepaired": 1}, counts)
        self.assertEqual(draft, repaired)

    def run_traced(self, source, replies):
        import openrouter_agent as agent  # noqa: PLC0415
        config = dict(agent.DEFAULTS, prescreen=False, api_key="test-key-never-a-real-secret")
        replies, trace = iter(replies), []
        output = distill.run(config, source, lambda _: next(replies), trace, protect=True)
        return output, trace[-1]

    SOURCE = "History\nChest pain for two days. Seen in clinic.\n\nPlan\nReview in clinic."
    BAD = {"points": [{"text": "Chest pain, review scheduled.", "evidence_ids": ["1"]}]}
    GOOD = {"points": [{"text": "Chest pain for two days.", "evidence_ids": ["1"]}]}

    def test_the_model_gets_its_repair_attempt_and_a_fixed_second_draft_needs_no_host_repair(self):
        output, entry = self.run_traced(self.SOURCE, [self.BAD, {"issues": []}, self.GOOD, {"issues": []}])
        self.assertNotIn("status_repairs", entry)
        self.assertEqual("Chest pain for two days.", output["points"][0]["text"])

    def test_a_second_draft_that_still_says_it_is_shown_as_the_documents_words_and_marked_own_words(self):
        output, entry = self.run_traced(self.SOURCE, [self.BAD, {"issues": []}, self.BAD, {"issues": []}])
        self.assertEqual({"status-own-words": 1}, entry["status_repairs"])
        self.assertEqual("History\nChest pain for two days. Seen in clinic.", output["points"][0]["text"])
        self.assertEqual(["own_words", "protected"], entry["kinds"])
        for point in output["points"]:  # the host's own rule now finds nothing to refuse
            self.assertEqual([], sw.unsupported_status_words(point["text"], " ".join(point["evidence"])))


if __name__ == "__main__":
    unittest.main()
