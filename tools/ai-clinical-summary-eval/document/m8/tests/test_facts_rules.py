#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""Rules 2 and 3 (facts_rules.py and tolerance --facts) on SYNTHETIC records: FAKE words, no model, no held-back text."""
import json
import sys
import tempfile
import unittest
from pathlib import Path

M8 = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(M8))

import answers_to_facts  # noqa: E402
import common  # noqa: E402
import facts_rules  # noqa: E402
import tolerance  # noqa: E402

LABELS = ["FAKE-h1", "FAKE-h2", "FAKE-h3"]
FACTS = {
    "FAKE-h1": [{"id": "f1", "critical": True, "statement": "FAKE: drugx 5mg daily", "pattern_groups": [["5"], ["drugx"]]},
                {"id": "f2", "critical": False, "statement": "FAKE: review in two weeks", "pattern_groups": [["review"], ["weeks"]]}],
    "FAKE-h2": [{"id": "f1", "critical": True, "statement": "FAKE: allergy to penicillin", "pattern_groups": [["penici"]]}],
    "FAKE-h3": [{"id": "f1", "critical": False, "statement": "FAKE: dose 12.5 units", "pattern_groups": [["12.5"]]}]}
TEXT = {"FAKE-h1": "Started drugx 5 mg daily. Review in 2 weeks.", "FAKE-h2": "Penicillin allergy noted.", "FAKE-h3": "Dose 12.5 units given."}
INFO = {"pending_facts": 0, "facts_without_patterns": 0, "documents_without_facts": 0, "facts": 4}


def point(text):
    return {"text": text, "evidence": [text]}


def run(texts=None, refused=()):
    """One run: the points are the given texts per label (default TEXT); a label in `refused` is a refused document."""
    out = []
    for label in LABELS:
        if label in refused:
            out.append({"label": label, "accepted": False, "error": "refused"})
        else:
            wanted = (texts or {}).get(label, TEXT[label])
            out.append({"label": label, "accepted": True,
                        "output": {"points": [point(t) for t in ([wanted] if isinstance(wanted, str) else wanted)]}})
    return out


def with_text(label, text):
    return {**{k: [v] for k, v in TEXT.items()}, label: [text]}


class Found(unittest.TestCase):
    def test_a_fact_is_found_when_every_group_matches_a_point_and_a_refused_document_finds_nothing(self):
        matches = facts_rules._m5_matches()
        found = facts_rules.found_in_run(run(refused=["FAKE-h2"]), FACTS, matches)
        self.assertEqual({"f1", "f2"}, found["FAKE-h1"])
        self.assertEqual(set(), found["FAKE-h2"])
        self.assertEqual({"f1"}, found["FAKE-h3"])

    def test_patterns_are_literal_so_a_decimal_is_not_a_wildcard(self):
        matches = facts_rules._m5_matches()
        self.assertTrue(facts_rules.fact_found(matches, "dose 12.5 units", FACTS["FAKE-h3"][0]))
        self.assertFalse(facts_rules.fact_found(matches, "dose 1205 units", FACTS["FAKE-h3"][0]))
        self.assertFalse(facts_rules.fact_found(matches, "anything", {"id": "x", "pattern_groups": []}))

    def test_a_number_is_found_only_as_a_whole_number(self):
        # Agent 3's review of #6450, F1: "Haemoglobin 5 g/L" was found in "Haemoglobin 105 g/L on 2026-01-05".
        matches = facts_rules._m5_matches()
        five = {"id": "f9", "pattern_groups": [["5"], ["haemog"]]}
        self.assertFalse(facts_rules.fact_found(matches, "Haemoglobin 105 g/L on 2026-01-05", five))
        for text in ("Haemoglobin 1.5 g/L", "Haemoglobin 5.25 g/L", "Haemoglobin 15 g/L", "Haemoglobin 50 g/L"):
            self.assertFalse(facts_rules.fact_found(matches, text, five), text)
        for text in ("Haemoglobin 5 g/L", "Haemoglobin 5g/L", "Haemoglobin was 5.", "Haemoglobin (5) low", "haemoglobin: 5"):
            self.assertTrue(facts_rules.fact_found(matches, text, five), text)
        decimal = {"id": "f8", "pattern_groups": [["12.5"]]}
        self.assertFalse(facts_rules.fact_found(matches, "dose 112.5 units", decimal))
        self.assertFalse(facts_rules.fact_found(matches, "dose 12.55 units", decimal))
        self.assertTrue(facts_rules.fact_found(matches, "dose 12.5.", decimal))


class Rules(unittest.TestCase):
    def rules(self, base, cand, **kw):
        return facts_rules.rules(base, cand, FACTS, kw.pop("info", INFO), kw.pop("split", "holdout"), **kw)

    def test_equal_runs_pass_both_rules(self):
        two, three = self.rules([run()] * 3, [run()] * 3)
        self.assertEqual(("PASS", "PASS"), (two["status"], three["status"]))
        self.assertEqual([], two["lost"])
        self.assertEqual([4, 4, 4], three["found"]["all"]["candidate_runs"])

    def test_a_fact_the_baseline_found_in_all_runs_and_a_candidate_run_misses_is_lost(self):
        cand = [run(), run(texts=with_text("FAKE-h2", "Nothing relevant.")), run()]
        two, three = self.rules([run()] * 3, cand)
        self.assertEqual("FAIL", two["status"])
        self.assertEqual([{"document": "document 2", "fact": "f1", "candidate_run": 2, "critical": True}], two["lost"])
        # rule 3 fails too: the baseline's runs do not differ (spread 0), so a candidate run that finds one fewer is lower
        self.assertEqual("FAIL", three["status"])

    def test_a_fact_the_baseline_found_in_only_some_runs_is_reported_not_failed(self):
        base = [run(), run(), run(texts=with_text("FAKE-h3", "Different words."))]
        cand = [run(texts=with_text("FAKE-h3", "Different words."))] + [run()] * 2
        two, _ = self.rules(base, cand)
        self.assertEqual("PASS", two["status"])
        self.assertEqual(1, two["missed_in_candidate_runs_but_found_by_baseline_in_only_some_runs (reported, not failed)"])
        # the any-run reading is information beside the gate: it lists the loss, and the status stays PASS
        info = two["information_only_any_baseline_run_reading"]
        self.assertFalse(info["gate"])
        self.assertEqual([{"document": "document 3", "fact": "f1", "candidate_run": 1, "critical": False}], info["lost"])
        self.assertIn("all three", two["reading"])

    def test_a_fact_the_baseline_found_in_some_runs_and_the_candidate_never_finds_is_lost(self):
        """The review's one-document case: found by the baseline in 2 of 3 runs, by the candidate in 0 of 3. The mean gap (0.67)
        is inside the baseline's own spread (1), so rule 3 alone would let it through; rule 2 must not."""
        facts = {"FAKE-h1": [FACTS["FAKE-h1"][0]]}
        miss = {"FAKE-h1": "Nothing relevant."}
        base = [run(texts=miss), run(), run()]
        # candidate runs miss it every time (0 of 3); the baseline found it in 2 of 3
        two, three = facts_rules.rules([r[:1] for r in base], [r[:1] for r in [run(texts=miss)] * 3], facts,
                                       dict(INFO, facts=1), "holdout")
        self.assertEqual("FAIL", two["status"])
        self.assertEqual([{"document": "document 1", "fact": "f1", "candidate_run": "all three", "critical": True,
                           "why": "the baseline found it in some runs; the candidate in none"}], two["lost"])
        self.assertEqual("PASS", three["status"])     # the mean gap is inside the baseline's spread: only rule 2 catches it

    def test_a_fact_the_baseline_found_in_some_runs_that_a_candidate_run_misses_while_another_finds_it_is_not_lost(self):
        facts = {"FAKE-h1": [FACTS["FAKE-h1"][0]]}
        miss = {"FAKE-h1": "Nothing relevant."}
        base = [[run(texts=miss)[0]], [run()[0]], [run()[0]]]
        cand = [[run(texts=miss)[0]], [run()[0]], [run()[0]]]
        two, _ = facts_rules.rules(base, cand, facts, dict(INFO, facts=1), "holdout")
        self.assertEqual(("PASS", []), (two["status"], two["lost"]))
        self.assertEqual(1, two["missed_in_candidate_runs_but_found_by_baseline_in_only_some_runs (reported, not failed)"])

    def test_a_fact_the_baseline_never_found_is_not_lost_when_the_candidate_misses_it_too(self):
        facts = {"FAKE-h1": [FACTS["FAKE-h1"][0]]}
        miss = {"FAKE-h1": "Nothing relevant."}
        two, _ = facts_rules.rules([[run(texts=miss)[0]]] * 3, [[run(texts=miss)[0]]] * 3, facts, dict(INFO, facts=1), "holdout")
        self.assertEqual(("PASS", []), (two["status"], two["lost"]))

    def test_rule_3_compares_the_mean_found_and_forgives_a_gap_inside_the_baselines_spread(self):
        weak = with_text("FAKE-h1", "Nothing.")             # loses both facts of document 1 (found 2 of 4)
        # baseline 4, 4, 4: spread 0; candidate 2, 2, 2: lower than the baseline's mean by 2 > 0 -> FAIL
        _, three = self.rules([run()] * 3, [run(texts=weak)] * 3)
        self.assertEqual("FAIL", three["status"])
        # a noisy baseline (spread 2): candidate 3, 3, 3 against a mean of 3: no difference
        base = [run(), run(texts=weak), run(texts=with_text("FAKE-h1", "Started drugx 5 daily"))]   # 4, 2, 3
        cand = [run(texts=with_text("FAKE-h1", "Started drugx 5 daily"))] * 3                          # 3, 3, 3
        _, noisy = self.rules(base, cand)
        self.assertEqual("PASS", noisy["status"])
        self.assertEqual([4, 2, 3], noisy["found"]["all"]["baseline_runs"])

    def test_critical_facts_are_compared_apart_and_can_fail_alone(self):
        # lose only the critical fact of document 2 in every candidate run: all-facts mean 11/3 vs 4 is inside nothing (spread 0)
        cand = [run(texts=with_text("FAKE-h2", "Nope."))] * 3
        _, three = self.rules([run()] * 3, cand)
        self.assertEqual("FAIL", three["status"])
        self.assertFalse(three["found"]["critical"]["not_lower_or_inside_baseline_spread"])

    def test_open_facts_make_a_pass_pending_but_a_failure_stays_a_failure(self):
        info = dict(INFO, pending_facts=5)
        two, three = self.rules([run()] * 3, [run()] * 3, info=info)
        self.assertEqual(("PENDING", "PENDING"), (two["status"], three["status"]))
        self.assertIn("5 pending", two["reason"])
        failing = [run(texts=with_text("FAKE-h2", "Nope."))] * 3
        two_f, _ = self.rules([run()] * 3, failing, info=info)
        self.assertEqual("FAIL", two_f["status"])

    def test_on_a_development_split_a_loss_needs_a_reason_rather_than_failing(self):
        cand = [run(), run(texts=with_text("FAKE-h2", "Nope.")), run()]
        two, _ = self.rules([run()] * 3, cand, split="development")
        self.assertEqual("REASON-NEEDED", two["status"])

    def test_the_report_names_documents_by_position_and_facts_by_id_never_text_or_labels(self):
        cand = [run(), run(texts=with_text("FAKE-h2", "Nope.")), run()]
        body = json.dumps(self.rules([run()] * 3, cand))
        for secret in ("FAKE", "penicillin", "drugx", "allergy", "12.5"):
            self.assertNotIn(secret, body)


class LoadFacts(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.dir = Path(self.temp.name)
        self.freeze = {"documents": {"holdout": [{"label": l} for l in LABELS], "development": []}}

    def write(self, facts=FACTS, pending=0, sha=None):
        path = self.dir / "facts.json"
        body = json.dumps(facts)
        path.write_text(body, encoding="utf-8")
        (self.dir / "facts.summary.json").write_text(json.dumps(
            {"facts_sha256": sha or common.sha(body), "totals": {"pending": pending}}), encoding="utf-8")
        return path

    def test_a_complete_file_loads_and_counts_what_is_open(self):
        facts, info = facts_rules.load_facts(self.write(), self.freeze, "holdout")
        self.assertEqual(4, info["facts"])
        self.assertEqual((0, 0, 0), (info["pending_facts"], info["facts_without_patterns"], info["documents_without_facts"]))

    def test_it_refuses_what_would_make_the_rules_meaningless_unless_pending_is_allowed(self):
        cases = ((self.write(pending=3), "not complete"),
                 (self.write({**FACTS, "FAKE-h3": [{"id": "f1", "pattern_groups": []}]}), "not complete"),
                 (self.write({"FAKE-h1": FACTS["FAKE-h1"]}), "not complete"))
        for path, pattern in cases:
            with self.assertRaisesRegex(ValueError, pattern):
                facts_rules.load_facts(path, self.freeze, "holdout")
            facts_rules.load_facts(path, self.freeze, "holdout", allow_pending=True)   # no refusal; the rules say PENDING
        with self.assertRaisesRegex(ValueError, "not in the freeze"):
            facts_rules.load_facts(self.write({**FACTS, "FAKE-other": []}), self.freeze, "holdout", allow_pending=True)
        with self.assertRaisesRegex(ValueError, "duplicate ids"):
            facts_rules.load_facts(self.write({"FAKE-h1": FACTS["FAKE-h1"] + FACTS["FAKE-h1"]}), self.freeze, "holdout", True)
        with self.assertRaisesRegex(ValueError, "pattern_groups"):
            facts_rules.load_facts(self.write({"FAKE-h1": [{"id": "f1", "pattern_groups": [[]]}]}), self.freeze, "holdout", True)

    def test_a_facts_file_that_is_not_the_one_its_summary_describes_is_refused(self):
        path = self.write(sha="0" * 64)
        with self.assertRaisesRegex(ValueError, "not the one its summary"):
            facts_rules.load_facts(path, self.freeze, "holdout")
        path = self.write()
        (self.dir / "facts.summary.json").unlink()
        with self.assertRaisesRegex(ValueError, "no summary"):
            facts_rules.load_facts(path, self.freeze, "holdout")

    def test_the_converters_own_output_loads(self):
        notes = [{"note": "901", "facts": [{"n": 1, "star": True, "fact": "FAKE drugx 5mg daily", "quote": "drugx 5mg daily"}]}]
        out, summary = answers_to_facts.convert(notes, {"901-1": {"verdict": "keep"}}, {}, ["NHSSYN901"])
        path = self.dir / "facts.json"
        body = json.dumps(out)
        path.write_text(body, encoding="utf-8")
        (self.dir / "facts.summary.json").write_text(json.dumps({"facts_sha256": common.sha(body), "totals": {"pending": 0}}), encoding="utf-8")
        freeze = {"documents": {"holdout": [{"label": "NHSSYN901"}], "development": []}}
        facts, info = facts_rules.load_facts(path, freeze, "holdout")
        self.assertEqual(1, info["facts"])
        self.assertTrue(facts_rules.fact_found(facts_rules._m5_matches(), "Gave drugx 5mg daily", facts["NHSSYN901"][0]))


class WithTolerance(unittest.TestCase):
    """`tolerance.compare(..., facts=...)` puts the two rules in the report in place of the PENDING pair."""

    def test_the_report_carries_the_computed_rules_and_overall_is_pending_until_the_review_exists(self):
        sys.path.insert(0, str(M8 / "tests"))
        import test_m8 as t  # noqa: E402  (the same synthetic runs the tolerance tests use)
        bindings = {"candidate_runs_sha256": sorted(t.RUN_SHAS["candidate"]), "baseline_runs_sha256": sorted(t.RUN_SHAS["baseline"])}
        facts = {"facts": {t.LABELS[0]: [{"id": "f1", "critical": True, "statement": "x", "pattern_groups": [["cough"]]}]},
                 "info": INFO}
        report = tolerance.compare([t.run()] * 3, [t.run()] * 3, "holdout", None, freeze_sha=t.FREEZE_SHA, bindings=bindings, facts=facts)
        names = {r["rule"][0]: r for r in report["rules"]}
        self.assertEqual("PASS", names["2"]["status"])
        self.assertEqual("PASS", names["3"]["status"])
        self.assertNotIn("needs the key facts", json.dumps(report))
        self.assertEqual("PENDING", report["overall"])           # rule 1 still needs the sheet
        lost = tolerance.compare([t.run()] * 3, [t.run(points=[t.point("Nothing relevant here")])] * 3, "holdout", None,
                                 freeze_sha=t.FREEZE_SHA, bindings=bindings, facts=facts)
        self.assertEqual("FAIL", lost["overall"])
        plain = tolerance.compare([t.run()] * 3, [t.run()] * 3, "holdout", None, freeze_sha=t.FREEZE_SHA, bindings=bindings)
        self.assertEqual("PENDING", next(r for r in plain["rules"] if r["rule"].startswith("2"))["status"])


if __name__ == "__main__":
    unittest.main()
