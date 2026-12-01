# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""critical_residual.py: the reading aids (kind, status) and the rule that an add-back never chooses by the facts.

Synthetic text only; no model, no network.
"""
import json
import os
import sys
import tempfile
import unittest
from pathlib import Path

HERE = Path(__file__).resolve().parent
DRAFT = os.environ.get("CARLOS_DRAFT_TOOLS") or str(HERE.parents[3] / "ai-clinical-summary-draft")
sys.path.insert(0, DRAFT)
sys.path.insert(0, str(HERE.parent))
import critical_residual as cr  # noqa: E402
import pertinent_negatives as neg  # noqa: E402


def fact(statement, source=None, category="history", critical=True, n=1):
    return {"statement": statement, "source_evidence": source or statement, "category": category,
            "critical": critical, "n": n}


def status(f, *points):
    return cr.status_of(f, list(points), neg.stems, neg.NEGATION)


class Kind(unittest.TestCase):
    def test_kinds_by_priority(self):
        self.assertEqual("allergy", cr.kind_of(fact("Allergic to penicillin.", category="allergy")))
        self.assertEqual("red flag or safety instruction", cr.kind_of(fact("Seek urgent review if the pain worsens.")))
        self.assertEqual("medicine or dose", cr.kind_of(fact("Takes ferrous sulfate 200 mg twice daily.")))
        self.assertEqual("follow-up, plan or referral", cr.kind_of(fact("Referral to the dietitian.", category="plan")))
        self.assertEqual("diagnosis", cr.kind_of(fact("Pneumomediastinum.", category="diagnosis")))
        self.assertEqual("other", cr.kind_of(fact("Heart rate is regular.", category="finding")))


class Status(unittest.TestCase):
    def test_a_fact_no_point_shares_words_with_is_dropped(self):
        self.assertEqual("dropped", status(fact("The patient takes ferrous sulfate 200 mg daily."), "Weather is fine today."))

    def test_the_same_fact_in_other_words_with_extra_numbers_is_near_not_distorted(self):
        f = fact("Ferrous sulfate 200 mg tablets daily.")
        self.assertEqual("near", status(f, "Anaemia with Hb 10.8 managed with ferrous sulfate 200 mg daily."))

    def test_a_negation_one_side_lacks_is_distorted(self):
        f = fact("The patient has no chest pain and no fever today.")
        self.assertEqual("distorted", status(f, "The patient has chest pain and fever today."))

    def test_the_fact_numbers_missing_from_a_point_that_shares_the_words_is_distorted(self):
        f = fact("Ferrous sulfate 200 mg tablets twice daily for the patient.")
        self.assertEqual("distorted", status(f, "Ferrous sulfate 500 mg tablets twice daily for the patient."))

    def test_a_partly_shared_fact_is_compressed(self):
        f = fact("Pain management plan with physiotherapy involvement and gradual mobilisation.")
        self.assertEqual("compressed", status(f, "Pain management plan with physiotherapy is expected."))


class NoFactsInTheChoice(unittest.TestCase):
    """The variants choose from the note and the points only: the facts file is for scoring."""

    def test_the_add_back_is_identical_whatever_the_facts_say(self):
        import section_sentences as ss  # noqa: PLC0415
        context = {"passages": {"1": "Plan\nReview in clinic in 2 weeks. Cease ibuprofen 48 hours before surgery.\nHeart sounds normal."}}
        draft = {"points": [{"text": "A plan exists.", "evidence_ids": ["1"]}]}
        before = ss.add(draft, context, (), headings=None, critical=cr.SPECIFIC)
        # Scoring a different (even contradictory) facts file cannot change what was added: the function never receives it.
        self.assertEqual(before, ss.add(draft, context, (), headings=None, critical=cr.SPECIFIC))
        import inspect  # noqa: PLC0415
        self.assertNotIn("fact", inspect.signature(ss.add).parameters)
        text = " ".join(p["text"] for p in before[0]["points"])
        self.assertIn("Cease ibuprofen", text)
        self.assertNotIn("Heart sounds", text)

    def test_a_holdout_record_is_refused(self):
        with tempfile.TemporaryDirectory() as temp:
            facts = Path(temp) / "facts.jsonl"
            facts.write_text(json.dumps({"label": "x", "ok": True, "facts": []}) + "\n", encoding="utf-8")
            run = Path(temp) / "run.jsonl"
            run.write_text(json.dumps({"split": "holdout", "accepted": True, "label": "x"}) + "\n", encoding="utf-8")
            with self.assertRaises(SystemExit):
                cr.run(facts, {"g": [run]})


if __name__ == "__main__":
    unittest.main()
