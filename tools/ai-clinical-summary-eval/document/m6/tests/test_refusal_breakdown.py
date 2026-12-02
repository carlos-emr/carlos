# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""refusal_breakdown: each refused document is named under every check that fired; synthetic records only."""
import json
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import refusal_breakdown as rb  # noqa: E402


def refused(name, issues, error="Document coverage/fidelity review did not pass; no draft accepted", **extra):
    return dict({"name": name, "layout": "letter", "accepted": False, "error": error,
                 "review_trace": [{"draft": {}, "issues": issues}]}, **extra)


class Classify(unittest.TestCase):
    def test_each_host_check_is_named_by_its_wording(self):
        cases = {
            "negation": "Point citing ['3'] contradicts the source: it records \"chest pain\" only as negative, but x.",
            "actor": "Point citing ['3'] introduces a person (father) that its cited source never mentions; do not x.",
            "side": "Point citing ['3'] introduces a side (left) that its cited source does not give; use the source's side.",
            "numeric": "Point citing ['3'] includes a numeric value absent from those source passages; fix the value.",
            "status_word": "Point citing ['3'] states a status (\"scheduled\") that its cited source does not use; use x.",
            "clinical_label": "Point citing ['3'] introduces a clinical label (fever) absent from its cited source; use x.",
            "generalizes": "Point citing ['3'] generalizes specific findings into \"urinary symptoms\"; retain x.",
        }
        for check, issue in cases.items():
            self.assertEqual([check], rb.classify(refused("D", [issue]))[0], check)

    def test_a_reviewer_issue_the_host_cannot_name_is_review_and_both_kinds_are_listed_together(self):
        checks, pairs = rb.classify(refused("D", ["Source 4: Draft omits the triage time.",
                                                  "Point citing ['3'] states a status (\"booked\") that its cited source does not use; use x."]))
        self.assertEqual(["review", "status_word"], checks)
        self.assertEqual(2, len(pairs))

    def test_the_last_entry_with_issues_is_the_one_read(self):
        record = refused("D", ["Source 1: omits a thing."])
        record["review_trace"].append({"draft": {}, "issues": ["Point citing ['1'] introduces a side (left) that its cited source does not give; x."]})
        self.assertEqual(["side"], rb.classify(record)[0])

    def test_a_lexical_error_and_a_record_with_nothing_to_name_are_classified(self):
        self.assertEqual(["lexical"], rb.classify(refused("D", [], error="Point lacks lexical support"))[0])
        self.assertEqual(["other"], rb.classify(refused("D", [], error="boom"))[0])
        self.assertEqual(["guard"], rb.classify(refused("D", [], error=(
            "This document could not be summarised: its sections could not be recognised, so no summary was made.")))[0])


class Run(unittest.TestCase):
    def test_counts_by_check_and_by_document_and_holdout_is_refused(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "run.jsonl"
            rows = [{"name": "A", "layout": "columns", "accepted": True},
                    refused("B", ["Point citing ['3'] contradicts the source: it records \"fever\" only as negative, but x."]),
                    refused("C", ["Source 2: Draft omits the plan."])]
            path.write_text("\n".join(json.dumps(r) for r in rows) + "\n", encoding="utf-8")
            runs, found = rb.run([path])
            self.assertEqual({"documents": 3, "answered": 1}, runs["run.jsonl"])
            self.assertEqual([["negation"], ["review"]], [r["checks"] for r in found])
            text = rb.render(runs, found)
            self.assertIn("| negation | 1 |", text)
            self.assertIn("Refusals with ONLY the reviewer's issues: 1", text)
            held = Path(folder) / "held.jsonl"
            held.write_text(json.dumps({"split": "holdout", "name": "X", "accepted": False}) + "\n", encoding="utf-8")
            with self.assertRaises(SystemExit):
                rb.run([held])


if __name__ == "__main__":
    unittest.main()
