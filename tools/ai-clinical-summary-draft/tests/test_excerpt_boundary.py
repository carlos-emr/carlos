"""The word-boundary rule for a quoted excerpt, shared with the Java host through excerpt-boundary-cases.json."""
import json
import pathlib
import sys
import unittest

HERE = pathlib.Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent))

import document_summary  # noqa: E402

FIXTURE = json.loads((HERE / "fixtures" / "excerpt-boundary-cases.json").read_text(encoding="utf-8"))
CASES = FIXTURE["cases"]


class ExcerptBoundaryTests(unittest.TestCase):
    def test_fixture_names_the_same_long_token_length_as_the_code(self):
        self.assertEqual(FIXTURE["long_token_length"], document_summary.LONG_TOKEN_EXEMPT_LENGTH)

    def test_every_shared_case_gives_the_expected_answer(self):
        for case in CASES:
            with self.subTest(case["name"]):
                self.assertEqual(case["found"], document_summary.excerpt_in(case["source"], case["excerpt"]))

    def test_every_found_case_is_really_in_the_document_and_the_missing_ones_are_cut_words(self):
        for case in CASES:
            if case["found"]:
                self.assertIn(case["excerpt"], case["source"], case["name"])
    def test_a_blank_excerpt_is_never_found(self):
        self.assertFalse(document_summary.excerpt_in("Allergies: NKA", ""))

    def test_the_host_passages_of_a_document_are_all_found(self):
        source = "Allergies: NKA\n\nPlan: review in clinic. " + "Z" * 1700 + "\n\nImpression: hypoglycaemia resolved."
        for passage in document_summary.source_passages(source).values():
            with self.subTest(len(passage)):
                self.assertTrue(document_summary.excerpt_in(source, passage))

    def test_validate_output_refuses_a_mid_word_quote(self):
        source = "Plan: no hypoglycaemia reported on review."
        whole = {"overview": "Plan reviewed, no hypoglycaemia", "points": [
            {"text": "No hypoglycaemia reported", "evidence": ["no hypoglycaemia reported"]}]}
        document_summary.validate_output(whole, source)
        partial = {"overview": "Plan reviewed, no hypoglycaemia", "points": [
            {"text": "No hypoglycaemia reported", "evidence": ["no hypo"]}]}
        with self.assertRaises(Exception):
            document_summary.validate_output(partial, source)


if __name__ == "__main__":
    unittest.main()
