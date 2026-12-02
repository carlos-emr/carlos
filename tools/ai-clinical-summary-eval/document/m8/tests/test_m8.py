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


class Tolerance(unittest.TestCase):
    def report(self, base, cand, split="development", review=None):
        return tolerance.compare(base, cand, split, review)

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
        self.assertEqual(self.rule(self.report(base, base, review={"wrong": 1}), "1")["status"], "FAIL")
        self.assertEqual(self.rule(self.report(base, base, review={"pending": 2}), "1")["status"], "PENDING")
        self.assertEqual(self.rule(self.report(base, base, review={}), "1")["status"], "PASS")

    def test_it_needs_three_runs_each_over_the_same_documents(self):
        with self.assertRaises(ValueError):
            self.report([run()] * 2, [run()] * 3)
        other = [record("FAKE-other")]
        with self.assertRaises(ValueError):
            self.report([run()] * 3, [other, other, other])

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
        self.v1 = self.root / "v1.json"
        self.v1.write_text(json.dumps({"sha256": {"development_documents": [entry("d1")],
                                                  "holdout_documents": [entry("h1")]},
                                       "policy": {"holdout_rule_sha256": "r"}}), encoding="utf-8")
        self.heads = {"5656": "a" * 40, "6442": "b" * 40}
        self.identity = "openrouter:fake/model:fakeprovider:temp0"
        self.text = lambda entry: self.texts[entry["fixture"]]

    def tearDown(self):
        self.temp.cleanup()

    def git(self, *args):
        subprocess.run(["git", *args], cwd=self.root, check=True, capture_output=True)

    def build(self):
        return freeze_v2.build(self.tools, self.heads, self.identity, self.v1, self.text)

    def check(self, freeze, heads=None, identity=None, v1=None):
        return freeze_v2.check(freeze, self.tools, self.heads if heads is None else heads, identity or self.identity,
                               v1 or self.v1, self.text)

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
        self.assertEqual(self.check(freeze, heads={"5656": "a" * 40, "6442": "c" * 40}), ["#6442 moved"])
        self.assertIn("the model identity differs from the freeze", self.check(freeze, identity="openrouter:other"))
        self.assertIn("the pull request heads could not be verified", freeze_v2.check(
            freeze, self.tools, None, self.identity, self.v1, self.text))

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

    def tearDown(self):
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
        base = dict(split="development", code="candidate", out=self.dir / "x.jsonl", holdout_confirmed=False,
                    live_heads=False, heads_file=None, candidate_tools=Path("."), model_identity="id")
        return SimpleNamespace(**{**base, **over})

    def test_the_held_back_split_needs_confirmation_and_never_overwrites(self):
        text = json.dumps({"candidate": {"pr_heads": {}}})
        with self.assertRaises(SystemExit):
            holdout_runner.preflight(self.args(split="holdout"), text, lambda *a: [])
        confirmed = self.args(split="holdout", holdout_confirmed=True)
        holdout_runner.preflight(confirmed, text, lambda *a: [])
        confirmed.out.write_text("", encoding="utf-8")
        with self.assertRaises(SystemExit):
            holdout_runner.preflight(confirmed, text, lambda *a: [])

    def test_a_moved_freeze_stops_a_candidate_or_held_back_run_before_anything_is_sent(self):
        text = json.dumps({"candidate": {"pr_heads": {}}})
        with self.assertRaises(SystemExit):
            holdout_runner.preflight(self.args(), text, lambda *a: ["#6442 moved"])
        with self.assertRaises(SystemExit):
            holdout_runner.preflight(self.args(code="baseline", split="holdout", holdout_confirmed=True), text,
                                     lambda *a: ["#6442 moved"])
        holdout_runner.preflight(self.args(code="baseline"), text, lambda *a: ["#6442 moved"])  # development baseline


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
        records += [record(label, points=[point("Patient has a cough.", ["Patient has a cough."])]) for label in LABELS[3:5]]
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


if __name__ == "__main__":
    unittest.main()
