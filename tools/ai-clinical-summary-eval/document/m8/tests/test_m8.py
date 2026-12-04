#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""Offline tests of the M8 tooling on SYNTHETIC records only: no model, no network, no held-back note, no credential.

Run: python3 -m unittest discover -s tools/ai-clinical-summary-eval/document/m8/tests -t tools/ai-clinical-summary-eval/document/m8
"""
import csv
import io
import json
import subprocess
import sys
import tempfile
import threading
import unittest
from contextlib import redirect_stdout
from http.server import BaseHTTPRequestHandler, HTTPServer
from pathlib import Path
from types import SimpleNamespace

M8 = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(M8))

import common  # noqa: E402
import determinism_check  # noqa: E402
import freeze_v2  # noqa: E402
import holdout_runner  # noqa: E402
import review_sheet  # noqa: E402
import tolerance  # noqa: E402

REAL_RUNS_LOG = common.RUNS_LOG


def setUpModule():
    """No test may write the real run log (supervisor, 4 Dec: a mutation run of these tests put three FAKE local runs in it
    on 3 Dec). holdout_runner takes the log only from `--runs-log`; any other tool's default is pointed at a temporary file
    for the whole module, so even a mutant that reaches a write cannot touch /root/supervisor."""
    guard = tempfile.TemporaryDirectory()
    unittest.addModuleCleanup(guard.cleanup)
    unittest.addModuleCleanup(setattr, common, "RUNS_LOG", common.RUNS_LOG)
    common.RUNS_LOG = Path(guard.name) / "guard-runs.log"


LABELS = [f"FAKE-note-{n}" for n in range(1, 7)]


def point(text, evidence=None):
    return {"text": text, "evidence": evidence if evidence is not None else [text]}


def record(label, accepted=True, seconds=2.0, points=None, **extra):
    base = {"label": label, "fixture": label, "note_index": 0, "document_sha256": common.sha(label),
            "accepted": accepted, "seconds": seconds}
    if accepted:
        base["output"] = {"overview": "FAKE", "points": points if points is not None else [point("Patient has a cough.")]}
    return {**base, **extra}


def run(refused=(), seconds=2.0, points=None, **extra):
    return [record(label, label not in refused, seconds, points, **extra) for label in LABELS]


FREEZE_SHA = "f" * 64
IDENTITY = "openrouter:fake/model:fakeprovider:temp0"
CONFIG_SHAS = {"candidate": "c" * 64, "baseline": "b" * 64}
RUN_SHAS = {"candidate": ["c1" * 32, "c2" * 32, "c3" * 32], "baseline": ["b1" * 32, "b2" * 32, "b3" * 32]}


def frozen(split="development"):
    """A freeze with the fields the run checks read (the documents are the six synthetic ones)."""
    entries = [{"label": label, "fixture": label, "note_index": 0, "document_sha256": common.sha(label)} for label in LABELS]
    return {"documents": {"development": entries, "holdout": entries}, "model_identity": IDENTITY,
            "run_config": {"sha256": CONFIG_SHAS["candidate"]}, "baseline_run_config": {"sha256": CONFIG_SHAS["baseline"]}}


def provenance(side, number, split="development", **over):
    """One run's records as the runner writes them: code, split, run, freeze hash, identity, configuration, served model.
    `side` is the side the file is SUPPOSED to be (it picks the configuration hash); `over` may say it is something else."""
    base = dict(code=side, split=split, run=number, freeze_sha256=FREEZE_SHA, model_identity=IDENTITY,
                config_sha256=CONFIG_SHAS[side], calls=[{"model": "fake/model", "provider": "FakeProvider"}])
    base.update(over)
    return run(**base)


def three(code, split="development", **over):
    return [provenance(code, n, split, **over) for n in (1, 2, 3)]


def make_summary(**counts):
    """A review summary as `review_sheet.check` writes it: every count, adding up, bound to the runs and the freeze."""
    parts = dict.fromkeys(("wrong", "unsupported", "vague", "pending", "quote_misleading", "should_have_stayed",
                           "wrongly_added", "other_ok"), 0)
    parts.update(correct=10)
    parts.update(counts)
    summary = {"schema": 2, **parts, "rows": sum(parts.values()), "reviewers": 1}
    summary["fails_the_candidate"] = any(parts[k] for k in review_sheet.FAILING_COUNTS)
    summary["binding"] = {"freeze_sha256": FREEZE_SHA, "split": "development", "blinded": False,
                          "candidate_runs_sha256": sorted(RUN_SHAS["candidate"]), "baseline_runs_sha256": [],
                          "sheets_sha256": ["s" * 64]}
    summary["statement"] = "clinical validity: not established"
    return summary


class Tolerance(unittest.TestCase):
    def report(self, base, cand, split="development", review=None):
        bindings = {"candidate_runs_sha256": sorted(RUN_SHAS["candidate"]), "baseline_runs_sha256": sorted(RUN_SHAS["baseline"])}
        return tolerance.compare(base, cand, split, review, freeze_sha=FREEZE_SHA, bindings=bindings)

    def rule(self, report, prefix):
        return next(r for r in report["rules"] if r["rule"].startswith(prefix))

    def test_equal_runs_pass_the_counts_and_stay_pending_without_review_and_facts(self):
        report = self.report([run()] * 3, [run()] * 3)
        for prefix in ("4a", "4b", "5", "6"):
            self.assertEqual(self.rule(report, prefix)["status"], "PASS", prefix)
        self.assertEqual(report["overall"], "PENDING")
        self.assertIn("not established", report["statement"])

    def test_the_worst_candidate_run_may_not_refuse_more_than_the_baselines_worst(self):
        base = [run(), run(refused=[LABELS[0]]), run(refused=LABELS[:2])]
        self.assertEqual(self.rule(self.report(base, [run(refused=LABELS[:2])] * 3), "4a")["status"], "PASS")
        worse = self.report(base, [run(), run(), run(refused=LABELS[:3])])
        self.assertEqual(self.rule(worse, "4a")["status"], "FAIL")
        self.assertEqual(worse["overall"], "FAIL")

    def test_a_gap_inside_the_baselines_own_spread_is_no_difference(self):
        base = [run(refused=LABELS[:1]), run(refused=LABELS[:3]), run(refused=LABELS[:2])]  # 1, 3, 2: spread 2
        rule = self.rule(self.report(base, [run(refused=LABELS[:2])] * 3), "4a")
        self.assertEqual(rule["mean_against_mean"], "no difference")

    def test_own_words_may_not_rise_by_more_than_two_points_of_the_points_written(self):
        base = [run(points=[point("a", ["a"])] * 5 + [point("b", ["other passage"])] * 5)] * 3  # 50 %
        higher = [run(points=[point("a", ["a"])] * 8 + [point("b", ["other passage"])] * 2)] * 3  # 80 %
        self.assertEqual(self.rule(self.report(base, higher), "4b")["status"], "FAIL")
        self.assertEqual(self.rule(self.report(base, base), "4b")["status"], "PASS")

    def test_points_left_out_are_pending_when_the_candidates_records_do_not_say(self):
        self.assertEqual(self.rule(self.report([run()] * 3, [run()] * 3), "4c")["status"], "PENDING")
        marked = [run(review_trace=[{"kinds": ["model"], "left_out": []}])] * 3
        # the baseline code leaves nothing out by construction, so unmarked baseline records are read as 0
        self.assertEqual(self.rule(self.report([run()] * 3, marked), "4c")["status"], "PASS")
        self.assertEqual(self.rule(self.report(marked, [run()] * 3), "4c")["status"], "PENDING")
        dropped = [run(review_trace=[{"kinds": ["model"], "left_out": [{"text": "x"}]}])] * 3
        self.assertEqual(self.rule(self.report([run()] * 3, dropped), "4c")["status"], "FAIL")

    def test_marked_own_words_are_what_the_numeric_repair_replaced_not_every_copied_passage(self):
        copied = [point("a", ["a"])] * 5  # five protected passages, structurally "own words"
        base = [run(points=copied)] * 3
        none_replaced = [run(points=copied, review_trace=[{"kinds": ["protected"] * 5, "left_out": []}])] * 3
        self.assertEqual(self.rule(self.report(base, none_replaced), "4b")["status"], "PASS")
        self.assertIn("marked", self.rule(self.report(base, none_replaced), "4b")["reading"])
        replaced = [run(points=copied, review_trace=[{"kinds": ["own_words"] * 2 + ["protected"] * 3,
                                                     "left_out": []}])] * 3
        self.assertEqual(self.rule(self.report(base, replaced), "4b")["status"], "FAIL")
        self.assertIn("structural", self.rule(self.report(base, base), "4b")["reading"])

    def test_a_new_flag_in_any_candidate_run_fails_on_holdout_and_needs_a_reason_on_development(self):
        flagged = [run(points=[point("No fever.", ["Fever for two days."])])]
        cand = [run(), run(), flagged[0]]  # one run has a negation on one side only
        holdout = self.report([run()] * 3, cand, "holdout")
        self.assertEqual(self.rule(holdout, "5")["status"], "FAIL")
        development = self.report([run()] * 3, cand, "development")
        self.assertEqual(self.rule(development, "5")["status"], "REASON-NEEDED")
        self.assertNotEqual(development["overall"], "PASS")

    def test_a_flag_the_baseline_also_has_in_its_worst_run_is_not_new(self):
        flagged = run(points=[point("No fever.", ["Fever for two days."])])
        self.assertEqual(self.rule(self.report([flagged] * 3, [flagged] * 3, "holdout"), "5")["status"], "PASS")

    def test_latency_over_thirty_percent_and_a_lost_document_fail_rule_6(self):
        base = [run(seconds=2.0)] * 3
        slow = self.rule(self.report(base, [run(seconds=3.0)] * 3), "6")
        self.assertEqual(slow["status"], "FAIL")
        lost = self.rule(self.report(base, [run(refused=[LABELS[3]])] * 3), "6")
        self.assertEqual(lost["status"], "FAIL")
        self.assertEqual(lost["documents_refused_that_baseline_always_answered"], ["document 4"])

    def test_one_or_two_refused_candidate_runs_of_a_document_the_baseline_always_answered_are_reported_not_failed(self):
        base = [run(seconds=2.0)] * 3
        key = "documents_refused_in_some_candidate_runs_but_not_all (reported, not failed)"
        for refusing in ([run(), run(refused=[LABELS[3]]), run()],
                         [run(refused=[LABELS[3]]), run(refused=[LABELS[3]]), run()]):
            partial = self.rule(self.report(base, refusing), "6")
            self.assertEqual(partial["status"], "PASS")
            self.assertEqual(partial["documents_refused_that_baseline_always_answered"], [])
            self.assertEqual(partial[key], ["document 4"])

    def test_scorer_v2_judges_a_host_added_verbatim_sentence_by_its_own_span_and_a_model_point_as_before(self):
        passage = ["No fever. Cough for two days."]
        added = point("Cough for two days.", passage)  # a verbatim piece of its passage; v1 sees a negation on one side only
        model = point("Cough for two days.", passage)
        trace = lambda kind: [{"kinds": [kind], "left_out": []}]  # noqa: E731
        base = [run()] * 3
        v1 = tolerance._load_screen(1)
        v2 = tolerance._load_screen(2)
        as_host = [run(points=[added], review_trace=trace("added_sentence"))] * 3
        as_model = [run(points=[model], review_trace=trace("model"))] * 3
        flags = lambda screen, runs: tolerance.run_metrics(runs[0], screen)["flags"]["NEGATION_MISMATCH"]  # noqa: E731
        self.assertEqual(6, flags(v1, as_host))  # v1: flagged on every one of the six records
        self.assertEqual(0, flags(v2, as_host))  # v2: a verbatim host-added sentence cannot mismatch its own span
        self.assertEqual(6, flags(v2, as_model))  # a model point is screened against its whole quote, as v1 does
        self.assertEqual(6, tolerance.run_metrics(as_host[0], v1)["flags"]["NEGATION_MISMATCH"])
        self.assertEqual(6, tolerance.run_metrics(as_host[0], v1)["flags_on_host_added_points"]["NEGATION_MISMATCH"])
        # a host-added point that is NOT a verbatim piece of its quote is still screened as v1 does
        altered = [run(points=[point("Fever for two days.", passage)], review_trace=trace("added_sentence"))] * 3
        self.assertEqual(6, flags(v2, altered))
        self.assertEqual("PASS", self.rule(self.report(base, as_host, "holdout"), "5")["status"])
        self.assertEqual("FAIL", self.rule(self.report(base, as_model, "holdout"), "5")["status"])

    def test_a_document_the_baseline_did_not_always_answer_is_not_held_against_the_candidate(self):
        base = [run(), run(refused=[LABELS[3]]), run()]
        self.assertEqual(self.rule(self.report(base, [run(refused=[LABELS[3]])] * 3), "6")["status"], "PASS")

    def test_the_review_summary_decides_rule_1(self):
        base = [run()] * 3
        self.assertEqual(self.rule(self.report(base, base, review=make_summary(wrong=1, correct=9)), "1")["status"], "FAIL")
        self.assertEqual(self.rule(self.report(base, base, review=make_summary(pending=2, correct=8)), "1")["status"], "PENDING")
        self.assertEqual(self.rule(self.report(base, base, review=make_summary()), "1")["status"], "PASS")

    def test_a_quote_that_misleads_a_wrongly_added_line_and_a_point_that_should_have_stayed_fail_rule_1_too(self):
        base = [run()] * 3
        for field in ("quote_misleading", "wrongly_added", "should_have_stayed", "unsupported"):
            with self.subTest(field=field):
                review = make_summary(**{field: 1, "correct": 9})
                self.assertEqual(self.rule(self.report(base, base, review=review), "1")["status"], "FAIL", field)

    # ---- review of #6450 (agent 2): rule 1 must be bound to the sheet, the runs and the freeze ----

    def test_an_empty_partial_or_unrelated_review_summary_is_refused_not_read_as_nothing_wrong(self):
        base = [run()] * 3
        for summary in ({}, {"rows": 0}, {"wrong": 0}, {"pending": 0, "wrong": 0, "unsupported": 0}):
            with self.subTest(summary=summary), self.assertRaisesRegex(ValueError, "lacks keys"):
                self.report(base, base, review=summary)
        complete = make_summary()
        for field in ("binding", "schema", "pending", "fails_the_candidate"):
            broken = {k: v for k, v in complete.items() if k != field}
            with self.subTest(missing=field), self.assertRaisesRegex(ValueError, "lacks keys"):
                self.report(base, base, review=broken)
        with self.assertRaisesRegex(ValueError, "no rows"):
            self.report(base, base, review=make_summary(correct=0))
        with self.assertRaisesRegex(ValueError, "add up"):
            self.report(base, base, review=dict(make_summary(), rows=99))
        with self.assertRaisesRegex(ValueError, "follow from"):
            self.report(base, base, review=dict(make_summary(wrong=1, correct=9), fails_the_candidate=False))
        with self.assertRaisesRegex(ValueError, "not a count"):
            self.report(base, base, review=dict(make_summary(), wrong="0"))

    def test_a_review_summary_made_for_other_runs_another_freeze_or_another_split_is_refused(self):
        base = [run()] * 3
        other_runs = make_summary()
        other_runs["binding"]["candidate_runs_sha256"] = ["0" * 64] * 3
        with self.assertRaisesRegex(ValueError, "other candidate run files"):
            self.report(base, base, review=other_runs)
        other_freeze = make_summary()
        other_freeze["binding"]["freeze_sha256"] = "e" * 64
        with self.assertRaisesRegex(ValueError, "another freeze or split"):
            self.report(base, base, review=other_freeze)
        with self.assertRaisesRegex(ValueError, "another freeze or split"):
            self.report(base, base, "holdout", review=make_summary())
        unbound = make_summary()
        unbound["binding"] = {}
        with self.assertRaisesRegex(ValueError, "another freeze or split"):
            self.report(base, base, review=unbound)
        with self.assertRaisesRegex(ValueError, "were not given"):
            tolerance.compare(base, base, "development", make_summary())  # no bindings: it cannot be bound
        blinded = make_summary()
        blinded["binding"].update(blinded=True, baseline_runs_sha256=["0" * 64] * 3)
        with self.assertRaisesRegex(ValueError, "other baseline run files"):
            self.report(base, base, review=blinded)

    def test_it_needs_three_runs_each_over_the_same_documents(self):
        with self.assertRaises(ValueError):
            self.report([run()] * 2, [run()] * 3)
        other = [record("FAKE-other")]
        with self.assertRaises(ValueError):
            self.report([run()] * 3, [other, other, other])

    # ---- review of #6450 (agent 2): the files must be THE three runs of THEIR side ----

    def compare_runs(self, base, cand, split="development"):
        return tolerance.compare(base, cand, split, freeze=frozen(), freeze_sha=FREEZE_SHA)

    def test_three_proper_runs_of_each_side_are_accepted(self):
        report = self.compare_runs(three("baseline"), three("candidate"))
        self.assertEqual("PENDING", report["overall"])

    def test_the_same_run_three_times_is_not_three_runs(self):
        once = provenance("baseline", 1)
        with self.assertRaisesRegex(ValueError, "numbered"):
            self.compare_runs([once] * 3, three("candidate"))
        again = provenance("candidate", 1)
        with self.assertRaisesRegex(ValueError, "numbered"):
            self.compare_runs(three("baseline"), [again] * 3)
        with self.assertRaisesRegex(ValueError, "numbered"):
            self.compare_runs(three("baseline"), [provenance("candidate", n) for n in (1, 1, 2)])

    def test_records_of_another_side_split_freeze_identity_or_configuration_are_refused(self):
        for over, message in ((dict(code="candidate"), "carry code"), (dict(split="holdout"), "carry split"),
                              (dict(freeze_sha256="e" * 64), "carry freeze_sha256"),
                              (dict(model_identity="openrouter:other/model:fakeprovider:temp0"), "carry model_identity"),
                              (dict(config_sha256="0" * 64), "freeze's configuration")):
            with self.subTest(over=over):
                swapped = [provenance("baseline", n, **over) for n in (1, 2, 3)]
                with self.assertRaisesRegex(ValueError, message):
                    self.compare_runs(swapped, three("candidate"))
        with self.assertRaisesRegex(ValueError, "carry code"):
            self.compare_runs(three("baseline"), [provenance("baseline", n) for n in (1, 2, 3)])

    def test_a_run_missing_a_record_a_repeated_document_or_another_order_is_refused(self):
        def damaged(mutate):
            runs = three("candidate")
            mutate(runs[1])
            return runs
        for mutate, message in ((lambda r: r.pop(), "records for"), (lambda r: r.__setitem__(5, dict(r[0])), "appears twice"),
                                (lambda r: r.reverse(), "same documents in the same order"),
                                (lambda r: r.__setitem__(slice(0, 2), [r[1], r[0]]), "same documents in the same order")):
            with self.subTest(message=message), self.assertRaisesRegex(ValueError, message):
                self.compare_runs(three("baseline"), damaged(mutate))
        unrelated = three("candidate")
        unrelated[2] = [dict(r, label="OTHER-" + r["label"], document_sha256=common.sha("other" + r["label"])) for r in unrelated[2]]
        with self.assertRaisesRegex(ValueError, "same documents in the same order"):
            self.compare_runs(three("baseline"), unrelated)

    def test_a_call_served_by_another_model_or_provider_or_one_that_says_nothing_is_refused(self):
        for calls, message in (([{"model": "fake/other", "provider": "FakeProvider"}], "another model"),
                               ([{"model": "fake/model", "provider": "Elsewhere"}], "another provider"),
                               ([{"model": "fake/model"}], "did not say"), ([{"provider": "FakeProvider"}], "did not say"),
                               # review of agent 2: an accepted record that lists no call at all says nothing either
                               ([], "lists no call"), (None, "lists no call")):
            with self.subTest(calls=calls), self.assertRaisesRegex(ValueError, message):
                self.compare_runs(three("baseline"), three("candidate", calls=calls))
        # a dated variant of the frozen model by the same provider is the same model; a longer name is not
        ok = three("candidate", calls=[{"model": "fake/model-20261201", "provider": "fakeprovider"}])
        self.compare_runs(three("baseline"), ok)
        with self.assertRaisesRegex(ValueError, "another model"):
            self.compare_runs(three("baseline"), three("candidate", calls=[{"model": "fake/model-large", "provider": "FakeProvider"}]))

    def test_the_rendered_report_names_no_label(self):
        text = tolerance.render(self.report([run(refused=[LABELS[0]])] * 3, [run()] * 3))
        for label in LABELS:
            self.assertNotIn(label, text)


class Freeze(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.root = Path(self.temp.name)
        for relative, content in (
                ("tools/ai-clinical-summary-draft/gateway.py", "print('one')\n"),
                ("src/main/java/io/github/carlos_emr/carlos/clinical/summary/Thing.java", "class Thing {}\n"),
                ("src/main/resources/clinical/summary/document-summary-prompt.txt", "prompt\n")):
            path = self.root / relative
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(content, encoding="utf-8")
        self.git("init", "-q")
        self.git("add", "-A")
        self.git("-c", "user.name=T", "-c", "user.email=t@example.test", "commit", "-q", "-m", "x")
        self.tools = self.root / "tools/ai-clinical-summary-draft"
        self.texts = {"d1": "FAKE development note", "h1": "FAKE held-back note"}
        entry = lambda key: {"label": key, "fixture": key, "note_index": 0, "document_sha256": common.sha(self.texts[key])}
        # the baseline's gateway checkout (outside the candidate's repo) and the hashes v1 froze for it
        self.baseline = Path(self.temp.name + "-baseline") / "ai-clinical-summary-draft"
        self.baseline.mkdir(parents=True)
        self.addCleanup(lambda: __import__("shutil").rmtree(self.baseline.parent, ignore_errors=True))
        (self.baseline / "document_distill.py").write_text("print('baseline')\n", encoding="utf-8")
        self.v1 = self.root / "v1.json"
        self.v1.write_text(json.dumps({"sha256": {"development_documents": [entry("d1")],
                                                  "holdout_documents": [entry("h1")],
                                                  "draft_tools": {"document_distill.py": common.file_sha(
                                                      self.baseline / "document_distill.py")}},
                                       "policy": {"holdout_rule_sha256": "r"}}), encoding="utf-8")
        # The named heads must be commits the candidate is made of (freeze_v2.composition): by default both follow the test
        # repo's current commit at each build; a test that sets its own heads turns `heads_follow` off.
        self.heads = {"5656": "", "6442": ""}
        self.heads_follow = True
        self.identity = "openrouter:fake/model:fakeprovider:temp0"
        self.text = lambda entry: self.texts[entry["fixture"]]
        # the private config file the runner would read, by side: only these fields are in the effective configuration
        self.private = {"api_key": "SECRET-NEVER-IN-A-FREEZE", "request_bytes": 50000, "instruction_check": False,
                        "reasoning_tokens": 0, "host_repair": True}
        self.reader = lambda tools, identity, settings: {**self.private, "model": "fake/model", "provider": "fakeprovider",
                                                         **settings}

    def tearDown(self):
        self.temp.cleanup()

    def git(self, *args):
        subprocess.run(["git", *args], cwd=self.root, check=True, capture_output=True)

    def head(self):
        return subprocess.run(["git", "rev-parse", "HEAD"], cwd=self.root, check=True, capture_output=True,
                              text=True).stdout.strip()

    def build(self, **over):
        if self.heads_follow:
            self.heads = dict.fromkeys(self.heads, self.head())
        return freeze_v2.build(self.tools, self.heads, self.identity, self.v1, self.text, config_reader=self.reader,
                               baseline_tools=self.baseline, **over)

    def check(self, freeze, heads=None, identity=None, v1=None, baseline=False):
        return freeze_v2.check(freeze, self.tools, self.heads if heads is None else heads, identity or self.identity,
                               v1 or self.v1, self.text, config_reader=self.reader,
                               baseline_tools=self.baseline if baseline else None)

    def test_a_fresh_freeze_checks_clean_and_says_no_output_was_seen(self):
        freeze = self.build()
        self.assertFalse(freeze["outputs_seen"])
        self.assertEqual(freeze["version"], 2)
        self.assertEqual(self.check(freeze), [])
        self.assertIn("not established", freeze["decision_rule"]["text"])

    def test_anything_that_moved_is_named(self):
        freeze = self.build()
        (self.tools / "gateway.py").write_text("print('two')\n", encoding="utf-8")
        (self.tools / "new.py").write_text("x = 1\n", encoding="utf-8")
        (self.root / "src/main/resources/clinical/summary/document-summary-prompt.txt").unlink()
        problems = self.check(freeze)
        self.assertIn("tools/ai-clinical-summary-draft/gateway.py: changed", problems)
        self.assertIn("tools/ai-clinical-summary-draft/new.py: added since the freeze", problems)
        self.assertIn("src/main/resources/clinical/summary/document-summary-prompt.txt: missing", problems)

    def test_a_moved_head_a_changed_identity_and_unverifiable_heads_are_refused(self):
        freeze = self.build()
        self.assertEqual(self.check(freeze, heads={"5656": self.head(), "6442": "c" * 40}), ["#6442 moved"])
        self.assertIn("the model identity differs from the freeze", self.check(freeze, identity="openrouter:other"))
        self.assertIn("the pull request heads could not be verified", freeze_v2.check(
            freeze, self.tools, None, self.identity, self.v1, self.text, config_reader=self.reader))

    def test_a_changed_document_a_changed_v1_and_an_edited_rule_are_refused(self):
        freeze = self.build()
        self.texts["h1"] = "edited"
        self.assertEqual(self.check(freeze), ["holdout document 1: changed"])
        self.texts["h1"] = "FAKE held-back note"
        self.v1.write_text(self.v1.read_text(encoding="utf-8") + " ", encoding="utf-8")
        self.assertIn("v1 changed or is missing", self.check(freeze))
        self.v1.write_text(self.v1.read_text(encoding="utf-8").rstrip(), encoding="utf-8")
        edited = json.loads(json.dumps(freeze))
        edited["decision_rule"]["text"] += " (softened)"
        self.assertIn("the decision rule changed", self.check(edited))
        edited = json.loads(json.dumps(freeze))
        edited["outputs_seen"] = True
        self.assertIn("the freeze does not say that no output had been seen", self.check(edited))

    def test_it_will_not_freeze_what_is_uncommitted_or_ill_specified(self):
        (self.tools / "gateway.py").write_text("print('dirty')\n", encoding="utf-8")
        with self.assertRaisesRegex(ValueError, "uncommitted"):
            self.build()
        self.git("checkout", "--", ".")
        for heads in ({}, {"1": "short"}):
            with self.assertRaises(ValueError):
                freeze_v2.build(self.tools, heads, self.identity, self.v1, self.text)
        with self.assertRaises(ValueError):
            freeze_v2.build(self.tools, self.heads, "", self.v1, self.text)
        self.texts["d1"] = "not what v1 froze"
        with self.assertRaisesRegex(ValueError, "do not match"):
            self.build()

    # ---- review of #6450 (agent 2) ----

    def test_a_java_file_below_the_summary_package_folder_is_frozen_too(self):
        web = self.root / "src/main/java/io/github/carlos_emr/carlos/clinical/summary/web"
        web.mkdir(parents=True)
        entry_point = web / "AiDocumentSummary2Action.java"
        entry_point.write_text("class A {}\n", encoding="utf-8")
        self.git("add", "-A")
        self.git("-c", "user.name=T", "-c", "user.email=t@example.test", "commit", "-q", "-m", "web")
        freeze = self.build()
        self.assertIn("src/main/java/io/github/carlos_emr/carlos/clinical/summary/web/AiDocumentSummary2Action.java",
                      freeze["candidate"]["files"]["java"])
        self.assertEqual([], self.check(freeze))
        entry_point.write_text("class A { /* changed after the freeze */ }\n", encoding="utf-8")
        self.assertIn("src/main/java/io/github/carlos_emr/carlos/clinical/summary/web/AiDocumentSummary2Action.java: changed",
                      self.check(freeze))
        entry_point.write_text("class A {}\n", encoding="utf-8")
        (web / "NewAction.java").write_text("class N {}\n", encoding="utf-8")
        self.assertIn("src/main/java/io/github/carlos_emr/carlos/clinical/summary/web/NewAction.java: added since the freeze",
                      self.check(freeze))

    # ---- the screens the clinician sees (#6450, supervisor's request): JSPs, scripts, styles, host-page lines, strings ----

    def make_screens(self):
        files = {
            "src/main/webapp/WEB-INF/jsp/documentManager/aiDocumentSummary.jsp": "<p>summary screen</p>\n",
            "src/main/webapp/WEB-INF/jsp/clinical/aiSummaryPrototype.jsp": "<p>prototype</p>\n",
            "src/main/webapp/WEB-INF/jsp/documentManager/showDocument.jsp":
                "<p>a big page</p>\n<a href=\"/AiDocumentSummary?x=1\">Summarize</a>\n<p>more</p>\n",
            "src/main/webapp/WEB-INF/jsp/documentManager/otherPage.jsp": "<p>unrelated</p>\n",
            "src/main/webapp/js/ai-document-summary.js": "var a = 1;\n",
            "src/main/webapp/js/other.js": "var b = 1;\n",
            "src/main/webapp/css/ai-document-summary.css": "p {}\n",
            "src/main/resources/oscarResources_en.properties":
                "documentSummary.title=Summary\nclinical.aiSummaryPrototype.a=A\nunrelated.key=1\nchartUpdates.title=Updates\n",
            "src/main/resources/oscarResources_fr.properties": "documentSummary.title=Resume\nunrelated.key=2\n"}
        for relative, content in files.items():
            path = self.root / relative
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(content, encoding="utf-8")
        self.git("add", "-A")
        self.git("-c", "user.name=T", "-c", "user.email=t@example.test", "commit", "-q", "-m", "screens")

    def test_the_screens_are_frozen_by_name_and_an_unrelated_page_script_or_string_is_not(self):
        self.make_screens()
        screens = self.build()["candidate"]["files"]["screens"]
        self.assertEqual(
            {"jsp:src/main/webapp/WEB-INF/jsp/documentManager/aiDocumentSummary.jsp",
             "jsp:src/main/webapp/WEB-INF/jsp/clinical/aiSummaryPrototype.jsp",
             "host:src/main/webapp/WEB-INF/jsp/documentManager/showDocument.jsp",
             "asset:src/main/webapp/js/ai-document-summary.js", "asset:src/main/webapp/css/ai-document-summary.css",
             "properties:oscarResources_en.properties", "properties:oscarResources_fr.properties"}, set(screens))

    def test_a_change_to_a_screen_its_script_its_link_or_its_words_moves_the_freeze_and_an_unrelated_change_does_not(self):
        self.make_screens()
        freeze = self.build()
        self.assertEqual([], self.check(freeze))
        base = "src/main/webapp"
        for relative, content, named in (
                (f"{base}/WEB-INF/jsp/documentManager/aiDocumentSummary.jsp", "<p>changed</p>\n",
                 f"jsp:{base}/WEB-INF/jsp/documentManager/aiDocumentSummary.jsp: changed"),
                (f"{base}/js/ai-document-summary.js", "var a = 2;\n", f"asset:{base}/js/ai-document-summary.js: changed"),
                (f"{base}/css/ai-document-summary.css", "p { color: red }\n", f"asset:{base}/css/ai-document-summary.css: changed"),
                (f"{base}/WEB-INF/jsp/documentManager/showDocument.jsp",
                 "<p>a big page</p>\n<a href=\"/AiDocumentSummary?x=2\">Summarize</a>\n<p>more</p>\n",
                 f"host:{base}/WEB-INF/jsp/documentManager/showDocument.jsp: changed"),
                ("src/main/resources/oscarResources_fr.properties", "documentSummary.title=Resumé\nunrelated.key=2\n",
                 "properties:oscarResources_fr.properties: changed")):
            path = self.root / relative
            original = path.read_text(encoding="utf-8")
            path.write_text(content, encoding="utf-8")
            self.assertIn(named, self.check(freeze), relative)
            path.write_text(original, encoding="utf-8")
        self.assertEqual([], self.check(freeze))
        # unrelated edits: another page, another script, a line of the host page that names no screen, an unrelated string
        for relative, content in (
                (f"{base}/WEB-INF/jsp/documentManager/otherPage.jsp", "<p>edited</p>\n"),
                (f"{base}/js/other.js", "var b = 2;\n"),
                (f"{base}/WEB-INF/jsp/documentManager/showDocument.jsp",
                 "<p>a different big page</p>\n<a href=\"/AiDocumentSummary?x=1\">Summarize</a>\n<p>more and more</p>\n"),
                ("src/main/resources/oscarResources_en.properties",
                 "documentSummary.title=Summary\nclinical.aiSummaryPrototype.a=A\nunrelated.key=99\nchartUpdates.title=Updates\n")):
            (self.root / relative).write_text(content, encoding="utf-8")
        self.assertEqual([], self.check(freeze))

    def test_a_new_screen_file_or_string_is_an_addition_the_check_reports(self):
        self.make_screens()
        freeze = self.build()
        (self.root / "src/main/webapp/js/ai-new-panel.js").write_text("var n;\n", encoding="utf-8")
        (self.root / "src/main/webapp/WEB-INF/jsp/clinical/aiChartUpdate.jsp").write_text("<p>x</p>\n", encoding="utf-8")
        (self.root / "src/main/resources/oscarResources_en.properties").write_text(
            "documentSummary.title=Summary\nclinical.aiSummaryPrototype.a=A\nunrelated.key=1\nchartUpdates.title=Updates\n"
            "documentSummary.extra=New\n", encoding="utf-8")
        problems = self.check(freeze)
        self.assertIn("asset:src/main/webapp/js/ai-new-panel.js: added since the freeze", problems)
        self.assertIn("jsp:src/main/webapp/WEB-INF/jsp/clinical/aiChartUpdate.jsp: added since the freeze", problems)
        self.assertIn("properties:oscarResources_en.properties: changed", problems)

    def test_an_uncommitted_screen_file_blocks_a_freeze_but_an_uncommitted_unrelated_page_does_not(self):
        self.make_screens()
        (self.root / "src/main/webapp/WEB-INF/jsp/documentManager/otherPage.jsp").write_text("<p>edit</p>\n", encoding="utf-8")
        self.build()  # no exception: the unrelated page is not a frozen file
        (self.root / "src/main/webapp/js/ai-document-summary.js").write_text("var a = 99;\n", encoding="utf-8")
        with self.assertRaisesRegex(ValueError, "uncommitted"):
            self.build()

    def test_the_struts_files_that_route_to_a_summary_action_are_frozen_and_only_those(self):
        web = self.root / "src/main/java/io/github/carlos_emr/carlos/clinical/summary/web"
        web.mkdir(parents=True)
        (web / "AiDocumentSummary2Action.java").write_text("class A {}\n", encoding="utf-8")
        classes = self.root / "src/main/webapp/WEB-INF/classes"
        classes.mkdir(parents=True)
        (classes / "struts-document.xml").write_text(
            '<action name="x" class="io.github.carlos_emr.carlos.clinical.summary.web.AiDocumentSummary2Action"/>\n', encoding="utf-8")
        (classes / "struts-billing.xml").write_text('<action name="b" class="io.github.carlos_emr.carlos.billing.Other2Action"/>\n',
                                                    encoding="utf-8")
        self.git("add", "-A")
        self.git("-c", "user.name=T", "-c", "user.email=t@example.test", "commit", "-q", "-m", "routes")
        freeze = self.build()
        self.assertEqual(["src/main/webapp/WEB-INF/classes/struts-document.xml"], list(freeze["candidate"]["files"]["routes"]))
        self.assertEqual([], self.check(freeze))
        (classes / "struts-document.xml").write_text(
            '<action name="x" class="io.github.carlos_emr.carlos.clinical.summary.web.AiDocumentSummary2Action" method="evil"/>\n',
            encoding="utf-8")
        self.assertIn("src/main/webapp/WEB-INF/classes/struts-document.xml: changed", self.check(freeze))
        with self.assertRaisesRegex(ValueError, "uncommitted"):
            self.build()
        (classes / "struts-document.xml").write_text("<nothing/>\n", encoding="utf-8")  # the mapping removed: it was frozen, now missing
        self.assertIn("src/main/webapp/WEB-INF/classes/struts-document.xml: missing", self.check(freeze))
        self.git("checkout", "--", ".")
        (classes / "struts-billing.xml").write_text("<changed/>\n", encoding="utf-8")  # an unrelated route file is not the freeze's
        self.assertEqual([], [p for p in self.check(freeze) if "struts-billing" in p])

    def test_the_freeze_records_the_model_settings_and_the_whole_run_configuration_without_the_credential(self):
        freeze = self.build()
        self.assertEqual({"temperature": 0, "max_tokens": 4096, "timeout_seconds": 90, "cache_seconds": 0},
                         freeze["model_settings"])
        fields = freeze["run_config"]["fields"]
        self.assertEqual((50000, False, 0), (fields["request_bytes"], fields["instruction_check"], fields["reasoning_tokens"]))
        self.assertNotIn("api_key", fields)
        self.assertNotIn("SECRET-NEVER-IN-A-FREEZE", json.dumps(freeze))
        self.assertEqual(common.sha(common.canonical(fields)), freeze["run_config"]["sha256"])
        self.assertEqual([], self.check(freeze))

    def test_a_changed_run_configuration_is_named_and_moves_the_freeze(self):
        freeze = self.build()
        for field, value in (("request_bytes", 9000), ("instruction_check", True), ("reasoning_tokens", 4096),
                             ("host_repair", False)):
            with self.subTest(field=field):
                changed = dict(self.private)
                changed[field] = value
                reader = lambda tools, identity, settings, changed=changed: {**changed, "model": "fake/model",  # noqa: E731
                                                                              "provider": "fakeprovider", **settings}
                problems = freeze_v2.check(freeze, self.tools, self.heads, self.identity, self.v1, self.text, config_reader=reader)
                self.assertEqual([f"the run_config differs from the freeze's: {field}"], problems)
        # the credential is not part of it: a new key does not move the freeze
        rotated = lambda tools, identity, settings: {**self.private, "api_key": "another", "model": "fake/model",  # noqa: E731
                                                     "provider": "fakeprovider", **settings}
        self.assertEqual([], freeze_v2.check(freeze, self.tools, self.heads, self.identity, self.v1, self.text, config_reader=rotated))

    def test_a_freeze_without_settings_or_configuration_is_refused_and_the_settings_are_never_defaulted(self):
        freeze = self.build()
        stripped = {k: v for k, v in freeze.items() if k not in ("model_settings", "run_config")}
        self.assertTrue(any("records no model settings" in p for p in self.check(stripped)))
        with self.assertRaisesRegex(ValueError, "never defaulted"):
            common.effective_config(SimpleNamespace(read_config=lambda p: {}, runtime_directory=lambda: Path(".")), self.identity, {})

    def test_the_baseline_code_must_be_the_code_v1_froze_and_its_configuration_the_frozen_one(self):
        freeze = self.build()
        self.assertEqual([], self.check(freeze, baseline=True))
        (self.baseline / "document_distill.py").write_text("print('a different baseline')\n", encoding="utf-8")
        self.assertEqual(["baseline document_distill.py: not the code v1 froze",
                          "baseline document_distill.py: not the file the freeze recorded"], self.check(freeze, baseline=True))
        self.assertEqual(["baseline document_distill.py: not the code v1 froze"], freeze_v2.baseline_problems(self.baseline, self.v1))
        (self.baseline / "document_distill.py").unlink()
        self.assertEqual(["baseline document_distill.py: missing"], freeze_v2.baseline_problems(self.baseline, self.v1))
        with self.assertRaisesRegex(ValueError, "baseline code is not what v1 froze"):
            self.build()

    def test_every_file_of_the_baseline_gateway_is_in_the_freeze_not_only_the_six_v1_hashed(self):
        # Review of agent 2 on fbd06eb4eb: validate_artifact.py, host_checks.py, pipeline.py ... are imported by the baseline too.
        freeze = self.build()
        self.assertIn("document_distill.py", freeze["baseline_files"])
        for name in ("validate_artifact.py", "host_checks.py", "extra_module.py"):
            with self.subTest(name=name):
                (self.baseline / name).write_text("X = 1\n", encoding="utf-8")
                self.assertEqual([f"baseline {name}: not in the freeze (a file added to the baseline code)"],
                                 self.check(freeze, baseline=True))
                (self.baseline / name).unlink()
        # an edit of a file only the freeze (not v1) knows about is found; so is its removal
        freeze = self.build_with_extra("pipeline.py")
        self.assertEqual([], self.check(freeze, baseline=True))
        (self.baseline / "pipeline.py").write_text("X = 2\n", encoding="utf-8")
        self.assertEqual(["baseline pipeline.py: not the file the freeze recorded"], self.check(freeze, baseline=True))
        (self.baseline / "pipeline.py").unlink()
        self.assertEqual(["baseline pipeline.py: missing (the freeze recorded it)"], self.check(freeze, baseline=True))
        # a freeze that records no baseline files is refused when the baseline is checked
        self.assertEqual(["the freeze records no hashes of the baseline's files (baseline_files)"],
                         freeze_v2.baseline_problems_for({}, self.baseline, self.v1))

    def build_with_extra(self, name):
        (self.baseline / name).write_text("X = 1\n", encoding="utf-8")
        return self.build()

    def test_the_freeze_file_must_be_tracked_unmodified_and_the_recorded_one(self):
        freeze = self.build()
        path = self.root / "FIXTURE-FREEZE-v2.json"
        path.write_text(json.dumps(freeze, indent=2, sort_keys=True) + "\n", encoding="utf-8")
        recorded = common.file_sha(path)
        self.assertIn("not tracked in git", " ".join(freeze_v2.pin_problems(path, recorded, self.root)))
        self.git("add", "-A")
        self.git("-c", "user.name=T", "-c", "user.email=t@example.test", "commit", "-q", "-m", "freeze")
        self.assertEqual([], freeze_v2.pin_problems(path, recorded, self.root))
        self.assertTrue(any("no recorded freeze sha256" in p for p in freeze_v2.pin_problems(path, None, self.root)))
        self.assertTrue(any("not the one whose sha256" in p for p in freeze_v2.pin_problems(path, "0" * 64, self.root)))
        path.write_text(path.read_text(encoding="utf-8") + " ", encoding="utf-8")
        problems = " ".join(freeze_v2.pin_problems(path, recorded, self.root))
        self.assertIn("uncommitted changes", problems)
        self.assertIn("not the one whose sha256", problems)
        # a second freeze file written beforehand does not pass as the recorded one
        other = self.root / "FIXTURE-FREEZE-other.json"
        other.write_text(json.dumps(dict(freeze, frozen_utc="2026-01-01T00:00:00Z")), encoding="utf-8")
        self.assertTrue(freeze_v2.pin_problems(other, recorded, self.root))

    def test_live_heads_come_from_gh_and_a_failure_is_an_error_not_a_guess(self):
        calls = []

        def fake(command, **_):
            calls.append(command)
            return SimpleNamespace(returncode=0, stdout=("d" * 40) + "\n")

        self.assertEqual(freeze_v2.read_live_heads(["5656"], fake), {"5656": "d" * 40})
        self.assertEqual(calls[0][:3], ["gh", "pr", "view"])
        with self.assertRaises(RuntimeError):
            freeze_v2.read_live_heads(["1"], lambda *a, **k: SimpleNamespace(returncode=1, stdout=""))


class GatewayLoading(unittest.TestCase):
    """The candidate run must use the candidate's gateway even when the baseline's was imported first (it was not, once)."""
    NAMES = ("document_distill", "document_summary", "openrouter_agent")

    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.saved_path = list(sys.path)
        self.saved_modules = {n: sys.modules.pop(n) for n in self.NAMES if n in sys.modules}
        self.dirs = {}
        for which in ("baseline", "candidate"):
            folder = Path(self.temp.name) / which / freeze_v2.DRAFT_RELATIVE.rsplit("/", 1)[-1]
            folder.mkdir(parents=True)
            for name in self.NAMES:
                (folder / f"{name}.py").write_text(f"WHICH = {which!r}\n", encoding="utf-8")
            self.dirs[which] = folder
        self.addCleanup(self.restore)

    def restore(self):
        for name in self.NAMES:
            sys.modules.pop(name, None)
        sys.modules.update(self.saved_modules)
        sys.path[:] = self.saved_path

    def test_the_candidate_gateway_replaces_a_baseline_module_imported_earlier(self):
        sys.path.insert(0, str(self.dirs["baseline"]))
        import openrouter_agent  # noqa: PLC0415 (the baseline's, as the freeze check imports it)
        self.assertEqual("baseline", openrouter_agent.WHICH)
        modules = holdout_runner.load_gateway(self.dirs["candidate"])
        self.assertEqual(["candidate"] * 3, [m.WHICH for m in modules])
        self.assertEqual("candidate", sys.modules["openrouter_agent"].WHICH)

    def test_the_baseline_gateway_is_loaded_the_same_way_and_a_second_call_keeps_the_modules(self):
        first = holdout_runner.load_gateway(self.dirs["baseline"])
        again = holdout_runner.load_gateway(self.dirs["baseline"])
        self.assertEqual(["baseline"] * 3, [m.WHICH for m in first])
        self.assertTrue(all(a is b for a, b in zip(first, again)))

    def test_a_module_that_cannot_come_from_the_named_directory_voids_the_run(self):
        (self.dirs["candidate"] / "document_summary.py").unlink()
        with self.assertRaises((SystemExit, ImportError)):
            holdout_runner.load_gateway(self.dirs["candidate"])


class Runner(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.dir = Path(self.temp.name)
        self.texts = {label: f"FAKE body of {label}" for label in LABELS}
        entries = [{"label": label, "fixture": label, "note_index": 0, "document_sha256": common.sha(self.texts[label])}
                   for label in LABELS]
        self.freeze = {"documents": {"development": entries, "holdout": entries}, "_sha256": "f" * 64}
        self.lines = []
        import ledger  # noqa: PLC0415
        self.saved_ledger_dir = ledger.LEDGER_DIR
        ledger.LEDGER_DIR = self.dir / "ledgers"   # the tests never write into the checkout

    def tearDown(self):
        import ledger  # noqa: PLC0415
        ledger.LEDGER_DIR = self.saved_ledger_dir
        self.temp.cleanup()

    def go(self, summarize, split="development", limit=0, log=None):
        return holdout_runner.run(self.freeze, split, "candidate", 1, self.dir / "run.jsonl", summarize,
                                  lambda entry: self.texts[entry["label"]], "openrouter:fake", limit, log,
                                  self.lines.append)

    def answer(self, body):
        return {"accepted": True, "output": {"overview": "FAKE", "points": [point("A FAKE finding.")]},
                "calls": [{"usage": {"cost": 0.01}}], "review_trace": []}

    def test_a_run_writes_raw_records_and_prints_only_counts(self):
        log = self.dir / "runs.log"
        summary = self.go(self.answer, "holdout", log=log)
        self.assertEqual((summary["documents"], summary["answered"], summary["incomplete"]), (6, 6, False))
        rows = common.read_jsonl(self.dir / "run.jsonl")
        self.assertEqual(len(rows), 6)
        self.assertEqual(rows[0]["freeze_sha256"], "f" * 64)
        printed = "\n".join(self.lines)
        for label in LABELS:
            self.assertNotIn(label, printed)
        self.assertNotIn("FAKE finding", printed)
        self.assertIn("cost_usd=0.06000", log.read_text(encoding="utf-8"))

    def test_three_failures_in_a_row_stop_the_run_and_it_is_reported_incomplete(self):
        summary = self.go(lambda body: {"accepted": False, "error": "x", "calls": []})
        self.assertEqual((summary["documents"], summary["incomplete"]), (3, True))

    def test_a_success_between_failures_does_not_stop_it(self):
        sequence = iter([False, False, True, False, False, True])
        summary = self.go(lambda body: {"accepted": next(sequence), "output": {"points": []}, "calls": []})
        self.assertEqual((summary["documents"], summary["incomplete"]), (6, False))

    def test_a_changed_document_sends_nothing(self):
        self.texts[LABELS[0]] = "edited"
        sent = []
        with self.assertRaises(SystemExit):
            self.go(lambda body: sent.append(body) or self.answer(body))
        self.assertEqual(sent, [])

    def test_a_run_resumes_where_it_stopped_and_limit_is_honoured(self):
        self.go(self.answer, limit=2)
        self.assertEqual(len(common.read_jsonl(self.dir / "run.jsonl")), 2)
        summary = self.go(self.answer)
        self.assertEqual(summary["documents"], 4)

    def args(self, **over):
        base = dict(split="development", code="candidate", run=1, out_dir=self.dir, freeze=self.dir / "freeze.json",
                    expect_freeze_sha256="e" * 64, holdout_confirmed=False, live_heads=False, heads_file=None,
                    candidate_tools=Path("."), baseline_tools=Path("."), model_identity="id", limit=0)
        return SimpleNamespace(**{**base, **over})

    def preflight(self, args, text=None, check=lambda *a, **k: [], pin=lambda *a: [], baseline_check=lambda *a: [],
                  baseline_config=lambda *a: []):
        text = text or json.dumps({"candidate": {"pr_heads": {}}})
        return holdout_runner.preflight(args, text, check, pin=pin, baseline_check=baseline_check, baseline_config=baseline_config)

    def test_the_held_back_split_needs_confirmation_and_never_overwrites(self):
        with self.assertRaises(SystemExit):
            self.preflight(self.args(split="holdout"))
        confirmed = self.args(split="holdout", holdout_confirmed=True)
        self.preflight(confirmed)
        confirmed.out.write_text("", encoding="utf-8")
        with self.assertRaises(SystemExit):
            self.preflight(confirmed)

    def test_a_moved_freeze_stops_a_candidate_or_held_back_run_before_anything_is_sent(self):
        moved = lambda *a, **k: ["#6442 moved"]  # noqa: E731
        with self.assertRaises(SystemExit):
            self.preflight(self.args(), check=moved)
        with self.assertRaises(SystemExit):
            self.preflight(self.args(code="baseline", split="holdout", holdout_confirmed=True), check=moved)
        self.preflight(self.args(code="baseline"), check=moved)  # development baseline: the candidate chain is not what it runs

    # ---- review of #6450 (agent 2): one-shot means one start of a run, not one file name ----

    def test_the_record_files_name_is_derived_from_the_freeze_split_code_and_run_never_chosen(self):
        first = self.args(split="holdout", holdout_confirmed=True)
        self.preflight(first)
        second = self.args(split="holdout", holdout_confirmed=True, run=2)
        self.preflight(second)
        third = self.args(split="holdout", holdout_confirmed=True, code="baseline")
        self.preflight(third)
        names = {first.out.name, second.out.name, third.out.name}
        self.assertEqual(3, len(names))
        self.assertTrue(first.out.name.endswith("-holdout-candidate-run1.jsonl"))
        self.assertEqual(self.dir, first.out.parent)
        self.assertEqual(first.out, holdout_runner.derived_out(self.dir, common.sha(json.dumps({"candidate": {"pr_heads": {}}})),
                                                               "holdout", "candidate", 1))
    def test_there_is_no_out_option_and_no_limit_on_the_held_back_split(self):
        with self.assertRaises(SystemExit):
            holdout_runner.main(["--split", "development", "--code", "candidate", "--run", "1", "--model-identity", "x",
                                 "--runs-log", str(self.dir / "runs.log"),
                                 "--out", "run1-again.jsonl"])  # --out is gone: the name is derived
        for limit in (1, 5):
            with self.subTest(limit=limit), self.assertRaisesRegex(SystemExit, "--limit is refused"):
                self.preflight(self.args(split="holdout", holdout_confirmed=True, limit=limit))
        self.preflight(self.args(limit=2))  # development: allowed

    def test_the_freeze_file_must_be_pinned_before_a_held_back_note_is_sent(self):
        unpinned = lambda *a: ["the freeze file is not tracked in git"]  # noqa: E731
        with self.assertRaisesRegex(SystemExit, "not pinned"):
            self.preflight(self.args(split="holdout", holdout_confirmed=True), pin=unpinned)
        self.preflight(self.args(split="holdout", holdout_confirmed=True))  # pinned (the stub finds nothing wrong)

    def test_the_ledger_is_written_before_the_first_call_and_a_second_start_is_refused_until_ben_resets_it(self):
        import ledger  # noqa: PLC0415
        path = self.dir / "freeze.json"
        path.write_text("{}", encoding="utf-8")
        book = ledger.path_for(path)
        self.assertEqual(f"{common.file_sha(path)}.ledger.jsonl", book.name)
        key = {"freeze_sha256": "a" * 64, "split": "holdout", "code": "candidate", "run": 1}
        self.assertIsNone(ledger.refusal(book, key))
        ledger.start(book, key, "name.jsonl")
        self.assertIn("a start of holdout candidate run 1", ledger.refusal(book, key))
        with self.assertRaises(ValueError):
            ledger.start(book, key, "run1-again.jsonl")
        self.assertIsNone(ledger.refusal(book, dict(key, run=2)))           # another run number is another run
        self.assertIsNone(ledger.refusal(book, dict(key, code="baseline")))  # so is the baseline's
        self.assertIsNone(ledger.refusal(book, dict(key, freeze_sha256="b" * 64)))
        with self.assertRaises(ValueError):
            ledger.reset(book, key, "", "")  # a reset names who decided it and why
        ledger.reset(book, key, "Ben", "the provider failed before the first answer")
        self.assertIsNone(ledger.refusal(book, key))
        ledger.start(book, key, "second.jsonl")
        self.assertIsNotNone(ledger.refusal(book, key))
        lines = common.read_jsonl(book)
        self.assertEqual(["start", "reset", "start"], [e["event"] for e in lines])
        self.assertTrue(all("text" not in e and "label" not in e for e in lines))
        # a reset line with no name is not a reset
        with book.open("a", encoding="utf-8") as handle:
            handle.write(json.dumps(dict(key, event="reset")) + "\n")
        self.assertIsNotNone(ledger.refusal(book, key))

    def test_preflight_refuses_a_held_back_run_the_ledger_already_holds(self):
        import ledger  # noqa: PLC0415
        freeze_path = self.dir / "freeze.json"
        freeze_path.write_text("{}", encoding="utf-8")
        text = json.dumps({"candidate": {"pr_heads": {}}})
        ledger.start(ledger.path_for_sha(common.sha(text)), {"freeze_sha256": common.sha(text), "split": "holdout",
                                                             "code": "candidate", "run": 1}, "run1.jsonl")
        with self.assertRaisesRegex(SystemExit, "ledger already holds"):
            self.preflight(self.args(split="holdout", holdout_confirmed=True), text)
        self.preflight(self.args(split="holdout", holdout_confirmed=True, run=2), text)  # run 2 is another run
        # the same freeze content passed from a COPY at another path is the same freeze, so the same ledger
        other = self.dir / "elsewhere" / "freeze-copy.json"
        other.parent.mkdir()
        other.write_text(text, encoding="utf-8")
        copied = self.args(split="holdout", holdout_confirmed=True)
        copied.freeze = other
        with self.assertRaisesRegex(SystemExit, "ledger already holds"):
            self.preflight(copied, text)
        self.assertEqual(ledger.path_for(other), ledger.path_for_sha(common.sha(text)))

    def test_a_baseline_run_needs_the_frozen_baseline_code_and_configuration(self):
        with self.assertRaisesRegex(SystemExit, "baseline code or configuration"):
            self.preflight(self.args(code="baseline"), baseline_check=lambda *a: ["baseline document_distill.py: not the code v1 froze"])
        with self.assertRaisesRegex(SystemExit, "baseline code or configuration"):
            self.preflight(self.args(code="baseline", split="holdout", holdout_confirmed=True),
                           baseline_config=lambda *a: ["the baseline_run_config differs from the freeze's: request_bytes"])
        self.preflight(self.args(code="baseline"))

    def test_the_summarizer_refuses_a_freeze_without_settings_and_a_configuration_that_moved(self):
        agent = SimpleNamespace(read_config=lambda path: {"api_key": "SECRET", "request_bytes": 1},
                                runtime_directory=lambda: Path("."))
        settings = {"temperature": 0, "max_tokens": 4096, "timeout_seconds": 90, "cache_seconds": 0}
        config = common.effective_config(agent, "openrouter:fake/model:fakeprovider:x", settings)
        self.assertEqual(("fake/model", "fakeprovider", 1), (config["model"], config["provider"], config["request_bytes"]))
        snapshot = common.config_snapshot(config)
        self.assertNotIn("api_key", snapshot["fields"])
        with self.assertRaises(ValueError):
            common.model_parts("ollama:model")


class ReviewSheet(unittest.TestCase):
    def freeze(self):
        entries = [{"label": label, "fixture": label, "note_index": 0, "document_sha256": common.sha(label)}
                   for label in LABELS]
        return {"documents": {"development": entries, "holdout": entries},
                "candidate": {"files": {"resources": {"src/x/document-summary-prompt.txt": "p" * 64}}},
                "model_identity": "openrouter:fake", "tooling": {"scorer/compare.py": "s" * 64}}

    def records(self):
        rows = []
        for n, label in enumerate(LABELS):
            points = [point(f"Finding {i} number {i} is documented.", [f"Finding {i} number {i} is documented."])
                      for i in range(5)]
            if n == 1:
                points.append(point("The patient has no fever.", ["Fever for two days."]))  # NEGATION_MISMATCH
            rows.append(record(label, points=points))
        def trace(row, kinds, left_out=()):
            row["review_trace"] = [{"issues": [], "kinds": kinds, "left_out": list(left_out)}]

        for row in rows:
            trace(row, ["model"] * len(row["output"]["points"]))
        trace(rows[2], ["model"] * 5, [{"text": "An allergy line.", "evidence": ["Allergy: penicillin."], "reason": "x"}])
        trace(rows[3], ["own_words"] + ["protected"] * 4)
        trace(rows[4], ["model", "added_negative", "model", "model", "model"])
        trace(rows[5], ["model", "model", "citation_added", "model", "model"])
        return rows

    def test_added_sentences_and_added_passages_are_always_on_the_sheet_with_the_added_verdicts(self):
        records = self.records()
        records[0]["review_trace"] = [{"issues": [], "left_out": [], "kinds": ["added_sentence", "added_passage"]
                                       + ["model"] * (len(records[0]["output"]["points"]) - 2)}]
        rows, _ = self.make(records)
        added = {r["kind"] for r in rows} & {"added_sentence", "added_passage"}
        self.assertEqual({"added_sentence", "added_passage"}, added)
        self.assertEqual({"rightly_added", "wrongly_added"}, review_sheet.ALLOWED["added_sentence"])
        self.assertEqual({"rightly_added", "wrongly_added"}, review_sheet.ALLOWED["added_passage"])
        filled = [dict(r, verdict="wrongly_added" if r["kind"] == "added_passage" else "") for r in rows]
        verdicts = review_sheet.check_sheet(review_sheet.read_sheet(self.sheet(filled)), rows)
        self.assertEqual(1, review_sheet.summarize(rows, [verdicts])["wrongly_added"])

    def test_a_kind_the_sheet_does_not_know_is_refused_not_read_as_a_plain_point(self):
        records = self.records()
        records[0]["review_trace"] = [{"issues": [], "left_out": [], "kinds": ["added_mystery"]
                                       + ["model"] * (len(records[0]["output"]["points"]) - 1)}]
        with self.assertRaisesRegex(ValueError, "added_mystery"):
            self.make(records)

    def make(self, records=None, seed="seed", structural=False, facts=None, meaning=None):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        path = Path(self.temp.name) / "run1.jsonl"
        path.write_text("\n".join(json.dumps(r) for r in (records or self.records())) + "\n", encoding="utf-8")
        return review_sheet.load_rows(self.freeze(), [path], "development", seed, facts, structural, meaning), path

    @staticmethod
    def fake_meaning():
        """A stand-in for the gateway's meaning_checks: 'No chest pain' is the one negated finding."""
        import re  # noqa: PLC0415
        return SimpleNamespace(
            WORD=re.compile(r"[A-Za-z]+"),
            _content=lambda words: [w.lower()[:5] for w in words if len(w) > 3],
            negated_phrases=lambda passage: [frozenset({"chest", "pain"})] if "no chest pain" in passage.lower() else [])

    def test_the_negation_columns_mark_a_point_that_mentions_a_negated_finding_and_those_rows_come_first(self):
        # a point that drops the negator is flagged by the scorer, so it is certainly on the sheet; a document with one
        # plain point always has that point on the sheet (one row per document)
        records = [record(label, points=[point("Chest pain for two days.", ["No chest pain for two days."])])
                   for label in LABELS[:3]]
        records += [record(label, points=[point("Patient has a cough.", ["Patient has a cough."])]) for label in LABELS[3:]]
        rows, _ = self.make(records, meaning=self.fake_meaning())
        yes = [r for r in rows if r["mentions_negated"] == "yes"]
        no = [r for r in rows if r["mentions_negated"] == "no"]
        self.assertTrue(yes and no)
        self.assertEqual(["yes"] * len(yes) + ["no"] * len(no), [r["mentions_negated"] for r in rows])  # yes first
        self.assertEqual({"chest+pain"}, {r["negated_in_source"] for r in yes})
        self.assertEqual({"-"}, {r["negated_in_source"] for r in no})

    def test_without_the_candidates_meaning_checks_the_columns_say_not_available_and_the_order_is_unchanged(self):
        rows, _ = self.make(meaning=None)
        self.assertEqual({"n/a"}, {r["mentions_negated"] for r in rows} | {r["negated_in_source"] for r in rows})

    def test_an_edited_negation_column_is_refused_like_any_locked_column(self):
        records = [record(LABELS[0], points=[point("Chest pain was absent.", ["No chest pain for two days."])])]
        records += [record(label, points=[point("Patient has a cough.", ["Patient has a cough."])]) for label in LABELS[1:]]
        rows, _ = self.make(records, meaning=self.fake_meaning())
        edited = [dict(r) for r in rows]
        edited[0]["mentions_negated"] = "no"
        with self.assertRaisesRegex(ValueError, "mentions_negated"):
            review_sheet.check_sheet(review_sheet.read_sheet(self.sheet(edited)), rows)

    def test_load_meaning_reads_the_candidates_module_by_path_and_is_none_without_it(self):
        with tempfile.TemporaryDirectory() as folder:
            self.assertIsNone(review_sheet.load_meaning(folder))
            self.assertIsNone(review_sheet.load_meaning(""))
            (Path(folder) / "meaning_checks.py").write_text("def negated_phrases(passage):\n    return []\n", encoding="utf-8")
            self.assertEqual([], review_sheet.load_meaning(folder).negated_phrases("x"))

    def test_every_flag_every_special_row_and_one_row_per_document_are_there_and_a_seeded_fifth_of_the_rest(self):
        rows, _ = self.make()
        kinds = {r["kind"] for r in rows}
        self.assertEqual(kinds, {"point", "left_out", "own_words", "added_negative", "citation_added"})
        self.assertTrue(any("a negative on one side only" in r["flags"] for r in rows))
        self.assertEqual({r["document"] for r in rows}, {f"document {n}" for n in range(1, 7)})
        total_points = sum(len(r["output"]["points"]) for r in self.records())
        self.assertLess(len(rows), total_points)  # a fifth, not all of them
        again, _ = self.make()
        self.assertEqual([r["review_id"] for r in rows], [r["review_id"] for r in again])
        other, _ = self.make(seed="another")
        self.assertNotEqual([r["review_id"] for r in rows], [r["review_id"] for r in other])

    def test_rows_name_no_label_and_the_ids_are_bound_to_the_content(self):
        rows, path = self.make()
        self.assertTrue(all(not r["document"].startswith("FAKE") for r in rows))
        records = self.records()
        records[1]["output"]["points"][5]["text"] = "The patient has no fever today."
        changed, _ = self.make(records)
        flagged = [r for r in rows if "negative on one side" in r["flags"]][0]
        self.assertNotIn(flagged["review_id"], {r["review_id"] for r in changed})

    def test_a_row_from_another_prompt_or_model_has_another_id(self):
        rows, path = self.make()
        other = self.freeze()
        other["model_identity"] = "openrouter:other"
        again = review_sheet.load_rows(other, [path], "development", "seed")
        self.assertFalse({r["review_id"] for r in rows} & {r["review_id"] for r in again})

    def test_candidate_facts_are_named_from_the_fact_files_patterns(self):
        facts = {LABELS[0]: [{"id": "f1", "pattern_groups": [["finding"], ["number"]]}, {"id": "f2", "pattern_groups": [["zzz"]]}]}
        rows, _ = self.make(facts=facts)
        first = [r for r in rows if r["document"] == "document 1"][0]
        self.assertEqual(first["candidate_facts"], "f1")

    def test_later_runs_only_add_rows_that_differ(self):
        rows, path = self.make()
        second = Path(self.temp.name) / "run2.jsonl"
        second.write_text(path.read_text(encoding="utf-8"), encoding="utf-8")
        merged = review_sheet.load_rows(self.freeze(), [path, second], "development", "seed")
        self.assertEqual(len(merged), len(rows))
        self.assertTrue(all(r["runs"] == "1,2" for r in merged))

    def sheet(self, rows, edit=None):
        out = io.StringIO()
        writer = csv.DictWriter(out, fieldnames=review_sheet.FIELDS, extrasaction="ignore")
        writer.writeheader()
        writer.writerows(rows)
        path = Path(self.temp.name) / "sheet.csv"
        path.write_text(out.getvalue(), encoding="utf-8")
        return path

    def test_a_filled_sheet_is_checked_and_a_blank_is_pending_not_correct(self):
        rows, _ = self.make()
        filled = [dict(r) for r in rows]
        for r in filled[:3]:
            r["verdict"] = {"point": "correct", "own_words": "quote_ok", "left_out": "rightly_left_out",
                            "added_negative": "rightly_added"}[r["kind"]]
        verdicts = review_sheet.check_sheet(review_sheet.read_sheet(self.sheet(filled)), rows)
        summary = review_sheet.summarize(rows, [verdicts])
        self.assertEqual(summary["pending"], len(rows) - 3)
        self.assertFalse(summary["fails_the_candidate"])

    def test_one_wrong_fails_the_candidate_even_with_rows_pending_and_any_reviewer_counts(self):
        rows, _ = self.make()
        first, second = [dict(r) for r in rows], [dict(r) for r in rows]
        target = next(r for r in rows if r["kind"] == "point")["review_id"]
        for r in second:
            if r["review_id"] == target:
                r["verdict"] = "wrong"
        sheets = [review_sheet.check_sheet(review_sheet.read_sheet(self.sheet(s)), rows) for s in (first, second)]
        summary = review_sheet.summarize(rows, sheets)
        self.assertTrue(summary["fails_the_candidate"])
        self.assertEqual(summary["wrong"], 1)
        self.assertGreater(summary["pending"], 0)

    def test_refusals(self):
        rows, _ = self.make()

        def refuse(mutate, message):
            filled = [dict(r) for r in rows]
            mutate(filled)
            with self.assertRaisesRegex(ValueError, message):
                review_sheet.check_sheet(review_sheet.read_sheet(self.sheet(filled)), rows)

        refuse(lambda f: f[0].update(text="edited"), "edited review row")
        refuse(lambda f: f[0].update(flags="none"), "edited review row")
        refuse(lambda f: f[0].update(review_id="0" * 64), "unknown review row")
        refuse(lambda f: f.append(dict(f[0])), "duplicate review row")
        refuse(lambda f: f[0].update(verdict="fine"), "not allowed")
        point_row = next(r for r in rows if r["kind"] == "point")
        refuse(lambda f: [r.update(verdict="quote_ok") for r in f if r["review_id"] == point_row["review_id"]],
               "not allowed for a point row")
        refuse(lambda f: f[0].update(confirmed_facts="invented"), "confirmed fact")
        duplicate = Path(self.temp.name) / "dup.csv"
        header = review_sheet.FIELDS + ["verdict"]
        duplicate.write_text(",".join(header) + "\n", encoding="utf-8")
        with self.assertRaisesRegex(ValueError, "duplicate"):
            review_sheet.read_sheet(duplicate)

    def test_the_cover_says_the_seed_the_fraction_and_that_validity_is_not_established(self):
        rows, _ = self.make()
        text = review_sheet.cover(rows, "seed", "development", 1)
        self.assertIn("`seed`", text)
        self.assertIn("one in five", text)
        self.assertIn("not established", text)

    # ---- review of #6450 (agent 2) ----

    def test_a_run_file_with_a_record_removed_or_repeated_or_reordered_is_refused_not_given_a_shorter_sheet(self):
        records = self.records()
        for damaged, message in ((records[:-1], "5 records for 6"), (records + [records[0]], "7 records for 6"),
                                 (records[:5] + [records[0]], "freeze's documents, in the freeze's order"),
                                 (list(reversed(records)), "freeze's documents, in the freeze's order")):
            with self.subTest(message=message), self.assertRaisesRegex(ValueError, message):
                self.make(damaged)

    def test_the_three_wrong_or_unsupported_verdicts_of_the_host_added_and_quoted_rows_fail_the_candidate_too(self):
        rows, _ = self.make()
        for kind, verdict in (("own_words", "quote_misleading"), ("added_negative", "wrongly_added"),
                              ("left_out", "should_have_stayed")):
            with self.subTest(kind=kind):
                filled = [dict(r, verdict=verdict if r["kind"] == kind else "") for r in rows]
                verdicts = review_sheet.check_sheet(review_sheet.read_sheet(self.sheet(filled)), rows)
                summary = review_sheet.summarize(rows, [verdicts])
                self.assertTrue(summary["fails_the_candidate"])
                self.assertEqual(1, summary[verdict])
        # a vague point does not fail it
        filled = [dict(r, verdict="vague" if r["kind"] == "point" else "") for r in rows[:3]]
        self.assertFalse(review_sheet.summarize(rows, [review_sheet.check_sheet(review_sheet.read_sheet(self.sheet(filled)), rows)])
                         ["fails_the_candidate"])

    def test_a_summary_check_wrote_passes_the_validation_it_is_bound_to_and_no_other(self):
        rows, _ = self.make()
        filled = [dict(r, verdict={"point": "correct", "own_words": "quote_ok", "left_out": "rightly_left_out",
                                   "added_negative": "rightly_added", "citation_added": "correct"}[r["kind"]]) for r in rows]
        verdicts = review_sheet.check_sheet(review_sheet.read_sheet(self.sheet(filled)), rows)
        binding = {"freeze_sha256": FREEZE_SHA, "split": "development", "candidate_runs_sha256": ["1" * 64, "2" * 64, "3" * 64],
                   "baseline_runs_sha256": [], "sheets_sha256": ["s" * 64]}
        summary = review_sheet.summarize(rows, [verdicts], binding)
        bindings = {"candidate_runs_sha256": binding["candidate_runs_sha256"], "baseline_runs_sha256": []}
        review_sheet.validate_summary(summary, bindings, FREEZE_SHA, "development")  # no exception
        self.assertEqual(0, summary["pending"])
        with self.assertRaisesRegex(ValueError, "other candidate run files"):
            review_sheet.validate_summary(summary, dict(bindings, candidate_runs_sha256=["9" * 64] * 3), FREEZE_SHA, "development")

    # ---- the BLINDED sheet: both sides mixed, the key apart ----

    def blind_records(self, side):
        """The candidate's records (no left_out), or the baseline's: the same findings with no host-added row and no kinds."""
        if side == "candidate":
            records = self.records()
            for row in records:
                for entry in row["review_trace"]:
                    entry["left_out"] = []
            return records
        return [record(label, points=[point(f"Finding {i} number {i} is documented.", [f"Finding {i} number {i} is documented."])
                                      for i in range(5)] + ([point("The patient has no fever.", ["Fever for two days."])]
                                                            if n == 1 else []))
                for n, label in enumerate(LABELS)]

    def blind(self, **over):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        paths = {}
        for side in ("baseline", "candidate"):
            paths[side] = []
            for number in (1, 2, 3):
                path = Path(self.temp.name) / f"{side}{number}.jsonl"
                path.write_text("\n".join(json.dumps(r) for r in over.get(side, self.blind_records(side))) + "\n", encoding="utf-8")
                paths[side].append(path)
        rows, key = review_sheet.blind_rows(self.freeze(), paths["baseline"], paths["candidate"], "development", "seed")
        return rows, key, paths

    def test_the_blinded_sheet_has_no_kind_runs_or_point_columns_and_the_key_says_which_side_wrote_each_row(self):
        rows, key, _ = self.blind()
        self.assertEqual(set(review_sheet.BLIND_FIELDS), set(review_sheet.BLIND_FIELDS) - {"kind", "runs", "point"})
        self.assertTrue(all(set(r) == set(review_sheet.BLIND_FIELDS) for r in rows))
        arms = {tuple(entry["arms"]) for entry in key.values()}
        # rows both sides wrote, rows only the candidate wrote (host-added, own words), and rows only the baseline's own
        # seeded sample reached: each arm is sampled on its own, so a plain point can be on one side's sample only
        self.assertTrue({("baseline", "candidate"), ("candidate",)} <= arms)
        self.assertEqual({r["review_id"] for r in rows}, set(key))
        shared = [rid for rid, entry in key.items() if len(entry["arms"]) == 2]
        self.assertTrue(shared)
        kinds = {kind for entry in key.values() for kind in entry["kinds"]}
        self.assertIn("added_negative", kinds)
        self.assertNotIn("added_negative", json.dumps(rows))

    def test_a_row_both_sides_wrote_is_one_row_and_the_order_does_not_group_the_candidate_only_rows(self):
        rows, key, _ = self.blind()
        places = [(r["document"], r["text"]) for r in rows]
        self.assertEqual(len(places), len(set(places)))  # a row both sides wrote is ONE row
        only = [i for i, r in enumerate(rows) if key[r["review_id"]]["arms"] == ["candidate"]]
        self.assertTrue(only)
        self.assertNotEqual(list(range(min(only), min(only) + len(only))), only if len(only) > 1 else [-1])
        again, _, _ = self.blind()
        self.assertEqual([r["review_id"] for r in rows], [r["review_id"] for r in again])  # deterministic for a seed
        # a row's id is the same whichever side produced it: it carries no side
        ids = {r["review_id"] for r in rows}
        self.assertEqual(len(ids), len(rows))

    def test_a_row_the_candidate_left_out_cannot_be_blinded(self):
        candidate = self.records()  # record 3 holds a left_out entry
        with self.assertRaisesRegex(ValueError, "cannot be blinded"):
            self.blind(candidate=candidate)

    def test_the_blinded_check_reads_one_vocabulary_refuses_edits_and_counts_only_the_candidates_rows(self):
        rows, key, _ = self.blind()
        filled = [dict(r) for r in rows]
        added = next(r for r in rows if "added_negative" in key[r["review_id"]]["kinds"])
        baseline_only = [r for r in rows if key[r["review_id"]]["arms"] == ["baseline"]]
        for r in filled:
            r["verdict"] = "correct"
            if r["review_id"] == added["review_id"]:
                r["verdict"] = "misleading"
        sheet = self.sheet(filled).with_name("blind.csv")
        sheet.write_text(self.blind_csv(filled), encoding="utf-8")
        verdicts = review_sheet.check_blind_sheet(review_sheet.read_sheet(sheet, review_sheet.BLIND_FIELDS), rows)
        binding = {"freeze_sha256": FREEZE_SHA, "split": "development", "candidate_runs_sha256": ["1" * 64, "2" * 64, "3" * 64],
                   "baseline_runs_sha256": ["4" * 64, "5" * 64, "6" * 64], "sheets_sha256": ["s" * 64]}
        summary = review_sheet.summarize_blind(rows, [verdicts], key, binding)
        self.assertEqual(1, summary["wrongly_added"])  # a `misleading` verdict on a host-added row is a wrongly added one
        self.assertTrue(summary["fails_the_candidate"])
        self.assertTrue(summary["binding"]["blinded"])
        self.assertEqual(len(rows) - len(baseline_only), summary["rows"])
        review_sheet.validate_summary(summary, {"candidate_runs_sha256": binding["candidate_runs_sha256"],
                                                "baseline_runs_sha256": binding["baseline_runs_sha256"]}, FREEZE_SHA, "development")
        # what the reviewers said about a row only the baseline wrote is reported apart and does not fail the candidate
        if baseline_only:
            lenient = [dict(r, verdict="wrong" if r["review_id"] == baseline_only[0]["review_id"] else "correct") for r in rows]
            sheet.write_text(self.blind_csv(lenient), encoding="utf-8")
            verdicts = review_sheet.check_blind_sheet(review_sheet.read_sheet(sheet, review_sheet.BLIND_FIELDS), rows)
            summary = review_sheet.summarize_blind(rows, [verdicts], key, binding)
            self.assertFalse(summary["fails_the_candidate"])
            self.assertEqual(1, summary["baseline_only_rows"]["wrong"])
        for mutate, message in ((lambda f: f[0].update(text="edited"), "edited review row"),
                                (lambda f: f[0].update(verdict="quote_ok"), "is not one of"),
                                (lambda f: f.append(dict(f[0])), "duplicate review row"),
                                (lambda f: f[0].update(review_id="0" * 64), "unknown review row")):
            broken = [dict(r) for r in rows]
            mutate(broken)
            sheet.write_text(self.blind_csv(broken), encoding="utf-8")
            with self.subTest(message=message), self.assertRaisesRegex(ValueError, message):
                review_sheet.check_blind_sheet(review_sheet.read_sheet(sheet, review_sheet.BLIND_FIELDS), rows)

    def blind_csv(self, rows):
        out = io.StringIO()
        writer = csv.DictWriter(out, fieldnames=review_sheet.BLIND_FIELDS, extrasaction="ignore")
        writer.writeheader()
        writer.writerows(rows)
        return out.getvalue()

    def test_the_blinded_cover_says_nothing_about_which_summary_is_which(self):
        rows, _, _ = self.blind()
        text = review_sheet.blind_cover(rows, "seed", "development")
        for word in ("candidate", "baseline", "added_negative", "own_words"):
            self.assertNotIn(word, text.replace("the candidate's summary fails it", ""))
        self.assertIn("not told which summary produced which", text)

    def test_the_review_tool_reads_the_run_files_provenance_and_refuses_repeats(self):
        freeze = dict(self.freeze(), run_config={"sha256": CONFIG_SHAS["candidate"]},
                      baseline_run_config={"sha256": CONFIG_SHAS["baseline"]}, model_identity=IDENTITY)
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        runs = [Path(self.temp.name) / f"c{n}.jsonl" for n in (1, 2, 3)]
        for n, path in enumerate(runs, start=1):
            path.write_text("\n".join(json.dumps(r) for r in provenance("candidate", n)) + "\n", encoding="utf-8")
        review_sheet.validated_runs(freeze, FREEZE_SHA, "development", "candidate", runs)  # no exception
        runs[1].write_text(runs[0].read_text(encoding="utf-8"), encoding="utf-8")  # run 2 is a copy of run 1
        with self.assertRaisesRegex(ValueError, "repeats"):
            review_sheet.validated_runs(freeze, FREEZE_SHA, "development", "candidate", runs)
        with self.assertRaisesRegex(ValueError, "carry code"):
            review_sheet.validated_runs(freeze, FREEZE_SHA, "development", "baseline", runs[:1])


class HostedDeterminism(unittest.TestCase):
    config = {"provider": "parasail"}
    payload = {"model": "m", "temperature": 0, "provider": {"only": ["parasail"], "allow_fallbacks": False,
                                                           "require_parameters": True, "zdr": True}}

    def test_variant_a_is_exactly_what_is_sent_today_and_the_original_is_not_changed(self):
        import openrouter_determinism as od
        before = json.dumps(self.payload, sort_keys=True)
        self.assertEqual(od.vary(self.payload, self.config, "a", 7, "fp8"), self.payload)
        od.vary(self.payload, self.config, "c", 7, "fp8")
        self.assertEqual(json.dumps(self.payload, sort_keys=True), before)

    def test_b_adds_only_the_seed_and_c_also_pins_the_order_and_the_quantization(self):
        import openrouter_determinism as od
        b = od.vary(self.payload, self.config, "b", 7, "fp8")
        self.assertEqual(b["seed"], 7)
        self.assertEqual(b["provider"], self.payload["provider"])
        c = od.vary(self.payload, self.config, "c", 7, "fp8")
        self.assertEqual((c["seed"], c["provider"]["order"], c["provider"]["quantizations"]), (7, ["parasail"], ["fp8"]))
        self.assertFalse(c["provider"]["allow_fallbacks"])
        self.assertTrue(c["provider"]["zdr"])
        self.assertNotIn("quantizations", od.vary(self.payload, self.config, "c", 7, None)["provider"])

    def test_the_report_is_yes_or_no_and_counts_with_no_text(self):
        import openrouter_determinism as od

        def result(answer, replies, accepted=True):
            return {"accepted": accepted, "answer_sha256": answer,
                    "calls": [{"reply_sha256": r, "provider": "Parasail", "model": "fake/model", "cost": 0.001}
                              for r in replies]}

        report = od.summarize({"a": {1: [result("x", ["r1", "r2"]), result("y", ["r1", "r3"])]},
                               "b": {1: [result("x", ["r1"]), result("x", ["r1"])],
                                     2: [result(None, [], False), result("x", ["r1"])]}})
        self.assertFalse(report["a"]["all_answers_identical"])
        self.assertEqual((report["b"]["answers_identical"], report["b"]["of"]), (1, 2))
        self.assertFalse(report["b"]["all_answers_identical"])  # a refused run is not an identical answer
        self.assertEqual(report["a"]["documents"][0]["providers"], ["Parasail"])
        self.assertNotIn("key", json.dumps(report).lower().replace("quantization", ""))


class FakeOllama(BaseHTTPRequestHandler):
    seen = []
    bodies = []
    models = {"models": [{"name": "fake:4b", "digest": "abc"}]}
    deterministic = True
    empty = False
    counter = 0

    def log_message(self, *args):
        pass

    def respond(self, body):
        data = json.dumps(body).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def do_GET(self):
        FakeOllama.seen.append(("GET", self.path))
        self.respond(self.models)

    def do_POST(self):
        FakeOllama.seen.append(("POST", self.path))
        FakeOllama.bodies.append(json.loads(self.rfile.read(int(self.headers.get("Content-Length", 0)))))
        FakeOllama.counter += 1
        content = "FAKE answer" if self.deterministic else f"FAKE answer {FakeOllama.counter}"
        if FakeOllama.empty:
            content = ""
        self.respond({"message": {"content": content}})


class Determinism(unittest.TestCase):
    def setUp(self):
        FakeOllama.seen, FakeOllama.counter, FakeOllama.deterministic = [], 0, True
        self.server = HTTPServer(("127.0.0.1", 0), FakeOllama)
        threading.Thread(target=self.server.serve_forever, daemon=True).start()
        self.url = f"http://127.0.0.1:{self.server.server_address[1]}"
        entries = [{"label": f"d{n}", "fixture": f"d{n}", "note_index": 0, "document_sha256": common.sha(f"FAKE {n}")}
                   for n in range(1, 4)]
        self.freeze = {"documents": {"development": entries, "holdout": [{"label": "h"}]}}
        self.text = lambda entry: f"FAKE {entry['label'][1:]}"

    def tearDown(self):
        self.server.shutdown()
        self.server.server_close()

    def test_identical_answers_are_deterministic_and_nothing_but_tags_and_chat_is_called(self):
        report = determinism_check.check(self.freeze, self.url, "fake:4b", 2, self.text, "system")
        self.assertTrue(report["deterministic"])
        self.assertEqual([d["document"] for d in report["documents"]], ["development document 1", "development document 2"])
        self.assertEqual(FakeOllama.counter, 4)
        self.assertEqual({path for _, path in FakeOllama.seen}, {"/api/tags", "/api/chat"})
        self.assertNotIn("FAKE answer", json.dumps(report))

    def test_it_asks_for_no_thinking_and_an_empty_answer_is_not_a_comparison(self):
        FakeOllama.empty = True
        try:
            with self.assertRaisesRegex(ValueError, "answered nothing"):
                determinism_check.check(self.freeze, self.url, "fake:4b", 1, self.text, "system")
        finally:
            FakeOllama.empty = False
        self.assertTrue(all(body.get("think") is False for body in FakeOllama.bodies))

    def test_url_is_local_is_read_from_the_parsed_host_not_from_a_prefix(self):
        for url in ("http://127.0.0.1:11434", "http://localhost:11434/api", "http://[::1]:11434", "https://127.0.0.1"):
            with self.subTest(url=url):
                self.assertTrue(determinism_check.is_local_url(url))
        for url in ("http://127.0.0.1@attacker.example:11434", "http://127.0.0.1.attacker.example", "http://user:pw@127.0.0.1",
                    "http://localhost.attacker.example", "ftp://127.0.0.1", "http://127.0.0.1:99999", "http://0.0.0.0:11434", ""):
            with self.subTest(url=url):
                self.assertFalse(determinism_check.is_local_url(url))

        class Fake:
            def __call__(self, url, payload=None, timeout=0):
                return {"models": [{"name": "m", "digest": "d"}]} if url.endswith("/api/tags") else {"message": {"content": "x"}}
        for url, local in (("http://127.0.0.1@attacker.example:11434", False), ("http://127.0.0.1:11434", True)):
            report = determinism_check.check({"documents": {"development": [{"document_sha256": common.sha("b")}]}}, url, "m", 1,
                                             lambda e: "b", "s", fetch=Fake())
            self.assertIs(local, report["url_is_local"])

    def test_different_answers_are_reported_as_not_deterministic(self):
        FakeOllama.deterministic = False
        report = determinism_check.check(self.freeze, self.url, "fake:4b", 2, self.text, "system")
        self.assertFalse(report["deterministic"])

    def test_a_model_not_on_the_host_is_refused_and_nothing_is_pulled(self):
        with self.assertRaisesRegex(ValueError, "never pulls"):
            determinism_check.check(self.freeze, self.url, "other:70b", 2, self.text, "system")
        self.assertEqual({path for _, path in FakeOllama.seen}, {"/api/tags"})

    def test_a_changed_development_note_is_refused_and_the_script_has_no_pull_path(self):
        with self.assertRaises(ValueError):
            determinism_check.check(self.freeze, self.url, "fake:4b", 1, lambda entry: "edited", "system")
        source = (M8 / "determinism_check.py").read_text(encoding="utf-8")
        for word in ("/api/pull", "/api/create", "/api/delete", "/api/push"):
            self.assertNotIn(word, source.replace("`", "").split('"""')[2])


class CandidateComposition(unittest.TestCase):
    """The candidate must be made of the named pull requests: each named head inside it, and nothing else in it except merges
    of them and explicitly allowed commits (agent 3's point, 4 Dec). Built with real branches and merges in the test repo."""
    setUp = Freeze.setUp
    tearDown = Freeze.tearDown
    git = Freeze.git
    head = Freeze.head

    def commit(self, name, message):
        path = self.root / "src/main/java/io/github/carlos_emr/carlos/clinical/summary" / f"{name}.java"
        path.write_text(f"class {name} {{}}\n", encoding="utf-8")
        self.git("add", "-A")
        self.git("-c", "user.name=T", "-c", "user.email=t@example.test", "commit", "-q", "-m", message)
        return self.head()

    def branch(self, name):
        """A FAKE pull request: one commit on its own branch off the first commit; returns its head."""
        self.git("checkout", "-q", "-b", name, self.base)
        sha = self.commit(name.capitalize(), f"FAKE PR {name}")
        self.git("checkout", "-q", "candidate")
        return sha

    def merge(self, sha, message):
        self.git("-c", "user.name=T", "-c", "user.email=t@example.test", "merge", "-q", "--no-ff", "-m", message, sha)
        return self.head()

    def candidate(self):
        """The candidate branch: the first commit plus the merges of two named pull requests."""
        self.base = self.head()
        self.git("checkout", "-q", "-b", "candidate")
        self.heads_follow = False
        self.heads = {"7001": self.branch("first"), "7002": self.branch("second")}
        self.merges = [self.merge(self.heads["7001"], "Merge #7001"), self.merge(self.heads["7002"], "Merge #7002")]

    def build(self, **over):
        return Freeze.build(self, **over)

    def check(self, freeze, freeze_path=freeze_v2.DEFAULT_OUT):
        return freeze_v2.check(freeze, self.tools, self.heads, self.identity, self.v1, self.text, config_reader=self.reader,
                               freeze_path=freeze_path)

    def commit_freeze(self, freeze, extra=None):
        """Freeze-day step 1.4: write the freeze file into the candidate and commit it (with `extra`, another file too)."""
        path = self.root / "tools/ai-clinical-summary-eval/document/FIXTURE-FREEZE-v2.json"
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(json.dumps(freeze, indent=2, sort_keys=True) + "\n", encoding="utf-8")
        self.git("add", str(path.relative_to(self.root)))
        if extra:
            (self.root / extra).write_text("FAKE extra\n", encoding="utf-8")
            self.git("add", extra)
        self.git("-c", "user.name=T", "-c", "user.email=t@example.test", "commit", "-q", "-m", "freeze")
        return path

    def test_a_committed_freeze_checks_clean_and_its_file_is_pinned(self):
        # agent 3's freeze-day rehearsal (4 Dec): committing the freeze made check refuse the freeze's own commit.
        self.candidate()
        freeze = self.build()
        path = self.commit_freeze(freeze)
        self.assertNotEqual(freeze["candidate"]["repo_commit"], self.head())
        self.assertEqual([], self.check(freeze, path))
        self.assertEqual([], freeze_v2.pin_problems(path, common.file_sha(path), self.root))

    def test_only_the_one_commit_of_the_freeze_file_may_follow_the_frozen_candidate(self):
        self.candidate()
        freeze = self.build()
        frozen = freeze["candidate"]["repo_commit"]
        refused = f"follow the frozen candidate commit {frozen[:12]}: only one commit, changing only the freeze file"
        path = self.commit_freeze(freeze)
        self.commit("AfterFreeze", "a commit after the freeze's own")  # a second commit
        self.assertTrue(any(p.startswith("2 commit(s)") and refused in p for p in self.check(freeze, path)))
        for build_extra in ("other-file", "freeze-and-other", "merge"):
            with self.subTest(build_extra):
                self.git("checkout", "-q", "-B", "candidate", frozen)
                if build_extra == "other-file":
                    self.commit("NotTheFreeze", "one commit, of another file")
                elif build_extra == "freeze-and-other":
                    self.commit_freeze(freeze, extra="tools/ai-clinical-summary-draft/sneaked.py")
                else:  # the freeze committed on a side branch and merged: not a single child of the candidate
                    self.git("checkout", "-q", "-b", f"side-{build_extra}", self.base)
                    self.commit_freeze(freeze)
                    side = self.head()
                    self.git("checkout", "-q", "-B", "candidate", frozen)
                    self.merge(side, "Merge the freeze")
                problems = self.check(freeze, path)
                self.assertTrue(any(refused in p for p in problems), problems)
                # The refusal says what is wrong with a single commit, so it does not read like the allowed case.
                said = {"other-file": "also changes src/main/java/io/github/carlos_emr/carlos/clinical/summary/NotTheFreeze.java",
                        "freeze-and-other": "also changes tools/ai-clinical-summary-draft/sneaked.py",
                        "merge": None}[build_extra]
                if said:
                    self.assertTrue(any(p.startswith("1 commit(s)") and p.endswith(said) for p in problems), problems)
        # A freeze file outside the repository cannot be the commit that follows.
        self.git("checkout", "-q", "-B", "candidate", frozen)
        self.commit_freeze(freeze)
        self.assertTrue(any("which is outside this repository" in p for p in self.check(freeze)))

    def test_a_frozen_candidate_commit_that_is_not_in_the_history_is_refused(self):
        self.candidate()
        freeze = self.build()
        self.assertIn(f"the frozen candidate commit {'a' * 12} is not in the checked-out repository's history",
                      self.check(dict(freeze, candidate=dict(freeze["candidate"], repo_commit="a" * 40))))
        self.assertIn("the freeze records no candidate commit",
                      self.check(dict(freeze, candidate=dict(freeze["candidate"], repo_commit="abc"))))

    def test_a_candidate_of_named_heads_and_their_merges_is_recorded_and_checks_clean(self):
        self.candidate()
        freeze = self.build()
        clean = lambda sha: {"sha": sha, "resolution_files": [], "resolution_lines": 0, "new_lines": 0}  # noqa: E731
        self.assertEqual({"rule": "named heads, merges of them, allowed commits",
                          "merges": [clean(sha) for sha in self.merges[::-1]], "allowed_commits": []},
                         freeze["candidate"]["composition"])
        self.assertEqual([], self.check(freeze))
        self.assertEqual([], freeze_v2.resolution_report(freeze["candidate"]["composition"]))

    def test_an_unnamed_commit_is_refused_unless_allowed_and_then_recorded(self):
        self.candidate()
        patch = self.commit("StackPatch", "a stack-only patch")
        with self.assertRaisesRegex(ValueError, f"commit {patch[:12]} is in no named pull request"):
            self.build()
        freeze = self.build(allowed_commits=[patch])
        self.assertEqual([patch], freeze["candidate"]["composition"]["allowed_commits"])
        self.assertEqual([], self.check(freeze))
        self.commit("Later", "added after the freeze")  # the candidate moved on: check refuses it
        self.assertTrue(any(p.startswith("1 commit(s) follow the frozen candidate commit") for p in self.check(freeze)))

    def test_a_named_head_outside_the_candidate_is_refused(self):
        self.candidate()
        self.git("checkout", "-q", "-b", "elsewhere", self.base)
        outside = self.commit("Outside", "FAKE PR never merged")
        self.git("checkout", "-q", "candidate")
        self.heads["7003"] = outside
        with self.assertRaisesRegex(ValueError, "#7003's head is not in the candidate"):
            self.build()
        self.heads["7003"] = "f" * 40  # not even a commit of this repository
        with self.assertRaisesRegex(ValueError, "#7003's head is not in the candidate"):
            self.build()

    def test_a_merge_of_an_unnamed_branch_or_an_old_head_is_refused(self):
        self.candidate()
        stray = self.branch("stray")
        merged = self.merge(stray, "Merge an unnamed branch")
        with self.assertRaisesRegex(ValueError, f"merge {merged[:12]} brings in commits that no named pull request holds"):
            self.build()

    def test_an_allowed_commit_that_is_not_there_or_not_a_full_sha_is_refused(self):
        self.candidate()
        for allowed, said in ((["e" * 40], "is not in the candidate"), ([self.heads["7001"]], "is not in the candidate"),
                              (["abc123"], "full 40-character sha")):
            with self.subTest(allowed=allowed[0][:8]), self.assertRaisesRegex(ValueError, said):
                self.build(allowed_commits=allowed)

    def test_a_freeze_without_a_composition_is_refused_by_check(self):
        self.candidate()
        freeze = self.build()
        del freeze["candidate"]["composition"]
        self.assertIn("the freeze records no candidate composition", self.check(freeze))

    def conflicting(self, resolve):
        """Two named pull requests that change the same line; the merge of the second is resolved by `resolve(path)`."""
        self.base = self.head()
        self.git("checkout", "-q", "-b", "candidate")
        self.heads_follow = False
        prompt = self.root / "src/main/resources/clinical/summary/document-summary-prompt.txt"
        heads = {}
        for number, text in (("7001", "prompt from 7001\n"), ("7002", "prompt from 7002\n")):
            self.git("checkout", "-q", "-b", f"pr{number}", self.base)
            prompt.write_text(text, encoding="utf-8")
            self.git("-c", "user.name=T", "-c", "user.email=t@example.test", "commit", "-q", "-am", f"FAKE PR {number}")
            heads[number] = self.head()
        self.git("checkout", "-q", "candidate")
        self.heads = heads
        self.merge(heads["7001"], "Merge #7001")
        subprocess.run(["git", "merge", "-q", "--no-ff", heads["7002"]], cwd=self.root, capture_output=True)  # conflicts
        resolve(prompt)
        self.git("add", str(prompt))  # only the resolved file (an untracked fixture file added here would be merge-only code)
        self.git("-c", "user.name=T", "-c", "user.email=t@example.test", "commit", "-q", "--no-edit")
        return self.head()

    def test_a_resolved_merge_is_measured_recorded_and_printed_and_a_merge_that_writes_its_own_code_shows_it(self):
        for resolve, lines, new in ((lambda p: p.write_text("prompt from 7002\n", encoding="utf-8"), 0, 0),
                                    (lambda p: p.write_text("prompt from 7001\nprompt from 7002\n", encoding="utf-8"), 2, 0),
                                    (lambda p: p.write_text("prompt from 7002\nEVIL: a line no PR has\n", encoding="utf-8"),
                                     3, 1)):
            with self.subTest(lines=lines, new=new):
                self.tearDown()
                self.setUp()
                merge = self.conflicting(resolve)
                freeze = self.build()
                record = next(m for m in freeze["candidate"]["composition"]["merges"] if m["sha"] == merge)
                if not lines:  # taking one side whole is not a resolution of the merge's own (--cc shows nothing)
                    self.assertEqual({"sha": merge, "resolution_files": [], "resolution_lines": 0, "new_lines": 0}, record)
                    continue
                path = "src/main/resources/clinical/summary/document-summary-prompt.txt"
                self.assertEqual({"sha": merge, "resolution_files": [path], "resolution_lines": lines, "new_lines": new},
                                 record)
                self.assertEqual([f"merge {merge[:12]}: its own resolution changes {lines} line(s), {new} in no parent, "
                                  f"in 1 file(s): {path}"], freeze_v2.resolution_report(freeze["candidate"]["composition"]))
                self.assertEqual([], self.check(freeze))
                # an edited record (a resolution hidden from the reviewer) no longer matches the candidate
                edited = json.loads(json.dumps(freeze))
                for m in edited["candidate"]["composition"]["merges"]:
                    m.update(resolution_files=[], resolution_lines=0, new_lines=0)
                self.assertIn("the candidate's merges differ from the freeze's: 0 added, 0 gone", self.check(edited))

    def test_write_and_check_print_each_resolved_merge(self):
        merge = self.conflicting(lambda p: p.write_text("prompt from 7002\nEVIL: a line no PR has\n", encoding="utf-8"))
        out = self.root / "frozen.json"
        from unittest import mock  # noqa: PLC0415
        printed = io.StringIO()
        real_build = freeze_v2.build  # main's write, with the fixture's readers (main itself passes the real ones)

        def fixture_build(tools, heads, identity, **kwargs):
            return real_build(self.tools, heads, identity, self.v1, self.text, config_reader=self.reader,
                              baseline_tools=self.baseline, allowed_commits=kwargs["allowed_commits"])
        with mock.patch.object(freeze_v2, "build", fixture_build), redirect_stdout(printed):
            self.assertEqual(0, freeze_v2.main(["write", "--model-identity", self.identity, "--out", str(out),
                                                *[f"--pr={n}={s}" for n, s in self.heads.items()]]))
        line = f"merge {merge[:12]}: its own resolution changes 3 line(s), 1 in no parent, in 1 file(s): "
        self.assertIn(line, printed.getvalue())
        printed = io.StringIO()
        with mock.patch.object(freeze_v2, "check", lambda *a, **k: []), redirect_stdout(printed):
            freeze_v2.main(["check", "--freeze", str(out), "--model-identity", self.identity])
        self.assertIn("frozen " + line, printed.getvalue())

    def test_write_passes_each_allow_commit_through(self):
        from unittest import mock  # noqa: PLC0415
        seen = {}

        def fake_build(*args, **kwargs):
            seen.update(kwargs)
            raise ValueError("stop here")
        with mock.patch.object(freeze_v2, "build", fake_build), self.assertRaisesRegex(SystemExit, "stop here"):
            freeze_v2.main(["write", "--pr", f"7001={'a' * 40}", "--model-identity", self.identity,
                            "--allow-commit", "b" * 40, "--allow-commit", "c" * 40, "--out", str(self.root / "new.json")])
        self.assertEqual(["b" * 40, "c" * 40], seen["allowed_commits"])


class RunsLogIsAlwaysNamed(unittest.TestCase):
    """No tool appends to the supervisor's run log unless it is named by --runs-log, checked before anything is read or sent
    (supervisor, 4 Dec, after a mutation run of these tests wrote three FAKE lines into it; agent 1's SHOULD for the rest)."""
    EVAL = common.DOCUMENT.parent
    TOOLS = (common.DOCUMENT / "run_candidate.py", common.DOCUMENT / "m7" / "draft_facts.py")

    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.dir = Path(self.temp.name)

    def test_no_tool_opens_the_default_log(self):
        # Whitespace-insensitive, so a call split over lines is found too.
        for path in sorted(self.EVAL.rglob("*.py")):
            if "tests" in path.parts:
                continue
            squeezed = "".join(path.read_text(encoding="utf-8").split())
            with self.subTest(tool=path.name):
                self.assertNotIn("RUNS_LOG.open(", squeezed)
                self.assertNotIn("open(RUNS_LOG", squeezed)

    def test_the_determinism_run_logs_only_to_the_named_file_and_refuses_an_unwritable_one_first(self):
        import openrouter_determinism as od  # noqa: PLC0415
        from unittest import mock  # noqa: PLC0415
        body = "FAKE development note"
        frozen = self.dir / "v1.json"
        frozen.write_text(json.dumps({
            "sha256": {"development_documents": [{"fixture": "fx", "note_index": 0, "document_sha256": common.sha(body)}]},
            "model": {"id": "fake/model", "provider": "fakeprovider",
                      "settings": {"timeout_seconds": 90, "temperature": 0, "max_tokens": 4096}}}), encoding="utf-8")
        agent = SimpleNamespace(runtime_directory=lambda: self.dir, read_config=lambda path: {"request_bytes": 50000},
                                committed_notes=lambda: ([("fx", "FAKE title", body)], None))
        run = {"accepted": True, "answer_sha256": "a" * 64, "calls": [{"reply_sha256": "r", "provider": "p", "model": "m",
                                                                          "cost": 0.0}]}
        log, out = self.dir / "runs.log", self.dir / "report.json"
        command = ["--positions", "1", "--variants", "a,b", "--out", str(out)]
        saved_path = list(sys.path)
        self.addCleanup(sys.path.__setitem__, slice(None), saved_path)
        with mock.patch.dict(sys.modules, {"openrouter_agent": agent}), mock.patch.object(od, "V1", frozen), \
                mock.patch.object(od, "one_run", lambda *a: run), redirect_stdout(io.StringIO()):
            with mock.patch("sys.stderr", io.StringIO()), self.assertRaises(SystemExit) as missing:
                od.main(command)
            self.assertEqual(2, missing.exception.code)
            with mock.patch.object(od, "V1", self.dir / "never-read.json"):  # a read would raise FileNotFoundError instead
                for target, refusal in ((self.dir / "no-folder" / "runs.log", "does not exist"),
                                        (self.dir, "cannot be opened for append")):
                    with self.subTest(target=target.name), \
                            self.assertRaisesRegex(SystemExit, f"{refusal}.*; nothing was read or sent"):
                        od.main(command + ["--runs-log", str(target)])
            self.assertEqual(0, od.main(command + ["--runs-log", str(log)]))
        lines = log.read_text(encoding="utf-8").splitlines()
        self.assertEqual(["openrouter-determinism-a", "openrouter-determinism-b"], [line.split()[2] for line in lines])
        self.assertFalse(common.RUNS_LOG.exists())  # nor the module guard's stand-in for the default
        self.assertTrue(out.exists())

    def test_the_other_paid_tools_refuse_to_start_without_a_writable_log(self):
        # Run as the operator runs them; the refusal comes before the freeze, the private config or any note is read.
        # These are PAID tools, so the test is built to send nothing even if a start check were gone (agent 1's review):
        # 1. the private config is found through `git rev-parse --git-common-dir` (openrouter_agent.runtime_directory);
        #    GIT_DIR=/nonexistent makes it fail, and that is CHECKED below before any tool starts, so a change to git or to
        #    the locator stops the test instead of letting it send;
        # 2. the tools run under a wrapper in which every socket connect raises, and the test fails if one was attempted.
        #    (A proxy variable would be no barrier: openrouter_agent builds its opener with ProxyHandler({}) on purpose.)
        # run_candidate also gets the held-back split, which it refuses right after the arguments.
        environment = {"PATH": "/usr/bin:/bin", "GIT_DIR": "/nonexistent"}
        draft = common.REPO / freeze_v2.DRAFT_RELATIVE
        locator = subprocess.run(["git", "rev-parse", "--git-common-dir"], cwd=draft, env=environment, capture_output=True,
                                 text=True, timeout=30)
        if locator.returncode == 0:
            self.fail("the private-config locator still finds a git folder under GIT_DIR=/nonexistent: the paid tools are not "
                      "started")
        blocked = ("import runpy, socket, sys\n"
                   "def refuse(*args, **kwargs):\n"
                   "    raise OSError('NETWORK BLOCKED BY THE TEST')\n"
                   "socket.socket.connect = socket.socket.connect_ex = socket.create_connection = refuse\n"
                   "sys.argv = sys.argv[1:]\n"
                   "runpy.run_path(sys.argv[0], run_name='__main__')\n")
        for tool in self.TOOLS:
            split = "holdout" if tool.name == "run_candidate.py" else "development"
            base = ["--split", split, "--model", "fake/model", "--provider", "fakeprovider", "--name", "FAKE",
                    "--out", str(self.dir / "out")]
            for extra, code, said in (([], 2, "--runs-log"),
                                      (["--runs-log", str(self.dir / "no-folder" / "runs.log")], 1,
                                       "does not exist; nothing was read or sent"),
                                      (["--runs-log", str(self.dir)], 1, "cannot be opened for append")):
                with self.subTest(tool=tool.name, extra=extra):
                    result = subprocess.run([sys.executable, "-I", "-B", "-c", blocked, str(tool), *base, *extra],
                                            capture_output=True, text=True, timeout=120, cwd=self.dir, env=environment)
                    self.assertEqual(code, result.returncode, result.stderr[-300:])
                    self.assertIn(said, result.stderr)
                    self.assertNotIn("NETWORK BLOCKED BY THE TEST", result.stderr)
        self.assertEqual([], [p.name for p in self.dir.iterdir()])  # no output folder, no log file was created


if __name__ == "__main__":
    unittest.main()
