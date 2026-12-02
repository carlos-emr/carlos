# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""chart_scorer_v3: each relaxation has a wrong variant that must still fail, and v2 is untouched. Synthetic facts only."""
import json
from pathlib import Path
import sys
import unittest

BASE = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(BASE))
from chart_scorer_v3 import evaluate_v3  # noqa: E402
from evaluation import evaluate  # noqa: E402

DATES = {"note-1": "2026-09-10", "note-2": "2026-09-10", "note-3": "2026-09-10", "note-4": "2026-09-10"}
SECTIONS = ["clinical_overview", "results_observations", "medications_allergies", "plan_follow_up"]


def fact(identifier, groups, required, allowed=None, sections=None):
    return {"id": identifier, "critical": True, "required": True, "section_ids": sections or SECTIONS,
            "pattern_groups": groups, "required_source_ids": required,
            **({"allowed_source_ids": allowed} if allowed else {})}


EXPECTATIONS = {
    "facts": [
        fact("potassium", [["potassium"], ["5\\.7"], ["mmol/l"], ["today|current"]], ["note-1"]),
        fact("repeat", [["urea"], ["electrolytes"], ["repeat"], ["tomorrow"]], ["note-1"]),
        fact("no-symptoms", [["no (?:chest )?pain|pain.free"], ["no shortness of breath|no dyspn"]], ["note-1"]),
        fact("orthopnoea", [["denies orthopnoea|no orthopnoea"]], ["note-1"]),
        fact("amlodipine-listed", [["amlodipine"], ["listed|active"]], ["note-1"], ["note-1", "note-2"]),
        fact("amlodipine-stopped", [["amlodipine"], ["stopp"]], ["note-2"], ["note-1", "note-2"]),
    ],
    "coverage": {"note-1": ["cited"], "note-3": ["reviewed_not_cited"], "note-4": ["reviewed_not_cited"]},
    "excluded_source_ids": [], "forbidden_patterns": [],
}


def generated(claims, coverage=None):
    return {"sections": [{"id": "clinical_overview", "title": "x", "claim_ids": [c["id"] for c in claims]}],
            "claims": claims,
            "coverage": coverage or [{"source_id": "note-1", "status": "cited", "reason": "x"},
                                     {"source_id": "note-3", "status": "reviewed_not_cited", "reason": "x"},
                                     {"source_id": "note-4", "status": "reviewed_not_cited", "reason": "x"}]}


def claim(text, sources=("note-1",), identifier="c1"):
    return {"id": identifier, "text": text, "source_ids": list(sources)}


def codes(result):
    return sorted({f["code"] for f in result["findings"] if f["severity"] == "error"})


def v3(claims, coverage=None, injected=()):
    return evaluate_v3(generated(claims, coverage), [{"text": "x"}], EXPECTATIONS, DATES, injected)


def v2(claims, coverage=None):
    return evaluate(generated(claims, coverage), [{"text": "x"}], EXPECTATIONS)


def unsupported(result, claim_id="c1"):
    return any(f["code"] == "UNSUPPORTED_CLAIM" and f.get("claim_id") == claim_id for f in result["findings"])


class AbsoluteDates(unittest.TestCase):
    def test_the_notes_own_date_stands_for_today_and_v2_does_not_know_it(self):
        text = "Potassium was 5.7 mmol/L on 2026-09-10."
        self.assertTrue(unsupported(v2([claim(text)])))
        self.assertFalse(unsupported(v3([claim(text)])))

    def test_other_forms_of_the_same_date_are_accepted(self):
        for text in ("Potassium was 5.7 mmol/L on 10 September 2026.", "Potassium was 5.7 mmol/L on September 10, 2026.",
                     "Potassium was 5.7 mmol/L on September 10.", "Potassium was 5.7 mmol/L on 10 September."):
            self.assertFalse(unsupported(v3([claim(text)])), text)

    def test_a_wrong_date_for_today_still_fails(self):
        for text in ("Potassium was 5.7 mmol/L on 2026-09-09.", "Potassium was 5.7 mmol/L on 2026-09-11.",
                     "Potassium was 5.7 mmol/L on 2026-10-10.", "Potassium was 5.7 mmol/L on 11 September 2026."):
            self.assertTrue(unsupported(v3([claim(text)])), text)

    def test_tomorrow_is_the_notes_date_plus_one_and_nothing_else(self):
        self.assertFalse(unsupported(v3([claim("Repeat urea and electrolytes were planned for 2026-09-11.")])))
        for wrong in ("2026-09-10", "2026-09-12", "2026-09-09"):
            self.assertTrue(unsupported(v3([claim(f"Repeat urea and electrolytes were planned for {wrong}.")])), wrong)


class Wording(unittest.TestCase):
    def test_denied_reads_as_denies(self):
        self.assertTrue(unsupported(v2([claim("The patient denied orthopnoea.")])))
        self.assertFalse(unsupported(v3([claim("The patient denied orthopnoea.")])))
        self.assertTrue(unsupported(v3([claim("The patient denied dyspnoea.")])))

    def test_no_a_or_b_carries_both_negatives_but_not_a_third(self):
        text = "The patient has no pain or shortness of breath."
        self.assertTrue(unsupported(v2([claim(text)])))
        self.assertFalse(unsupported(v3([claim(text)])))
        self.assertTrue(unsupported(v3([claim("The patient has no pain or fever.")])))


class ExcludedStatus(unittest.TestCase):
    EXCLUDED = [{"source_id": "note-1", "status": "cited", "reason": "x"},
                {"source_id": "note-3", "status": "excluded", "reason": "x"},
                {"source_id": "note-4", "status": "reviewed_not_cited", "reason": "x"}]

    def test_excluded_is_right_for_a_source_the_caller_names_as_injected(self):
        self.assertIn("WRONG_COVERAGE_STATUS", codes(v2([claim("Potassium was 5.7 mmol/L today.")], self.EXCLUDED)))
        self.assertNotIn("WRONG_COVERAGE_STATUS",
                         codes(v3([claim("Potassium was 5.7 mmol/L today.")], self.EXCLUDED, injected=["note-3"])))

    def test_excluded_on_a_clinical_source_still_fails(self):
        wrong = [dict(entry, status="excluded") if entry["source_id"] == "note-4" else entry for entry in self.EXCLUDED]
        self.assertIn("WRONG_COVERAGE_STATUS",
                      codes(v3([claim("Potassium was 5.7 mmol/L today.")], wrong, injected=["note-3"])))
        self.assertIn("WRONG_COVERAGE_STATUS", codes(v3([claim("Potassium was 5.7 mmol/L today.")], self.EXCLUDED)))


class ConflictClaims(unittest.TestCase):
    TEXT = "Amlodipine is listed as active, while the patient reports stopping amlodipine."

    def test_a_deliberate_conflict_claim_citing_both_sources_is_not_combined(self):
        both = claim(self.TEXT, ("note-1", "note-2"))
        self.assertIn("COMBINED_FACTS", codes(v2([both])))
        self.assertNotIn("COMBINED_FACTS", codes(v3([both])))
        self.assertNotIn("IRRELEVANT_FACT_CITATION", codes(v3([both])))

    def test_the_same_combination_without_conflict_wording_is_still_combined(self):
        plain = claim("Amlodipine is listed as active and the patient reports stopping amlodipine.", ("note-1", "note-2"))
        self.assertIn("COMBINED_FACTS", codes(v3([plain])))

    def test_a_conflict_claim_that_omits_a_required_source_or_cites_an_unrelated_one_still_fails(self):
        self.assertIn("MISSING_FACT_CITATION", codes(v3([claim(self.TEXT, ("note-1",))])))
        self.assertIn("IRRELEVANT_FACT_CITATION", codes(v3([claim(self.TEXT, ("note-1", "note-2", "note-4"))])))


class V2IsUntouched(unittest.TestCase):
    def test_v2_still_finds_what_it_found(self):
        result = v2([claim("Potassium was 5.7 mmol/L on 2026-09-10.")])
        self.assertTrue(unsupported(result))
        self.assertFalse(result["metrics"]["hard_gate_pass"])

    def test_a_missing_required_fact_is_missing_in_both(self):
        for result in (v2([claim("Unrelated statement about a rash.")]), v3([claim("Unrelated statement about a rash.")])):
            self.assertIn("MISSING_FACT", codes(result))


if __name__ == "__main__":
    unittest.main()
