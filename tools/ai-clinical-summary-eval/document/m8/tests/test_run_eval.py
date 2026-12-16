#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""Offline tests of run_eval.py on SYNTHETIC records only: a fake runner stands in for holdout_runner.py, so no model, no
network, no credential and no held-back note is involved.

Run: python3 -m unittest discover -s tools/ai-clinical-summary-eval/document/m8/tests
"""
import contextlib
import io
import json
import re
import sys
import tempfile
import unittest
from pathlib import Path
from unittest import mock

M8 = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(M8))

import common  # noqa: E402
import holdout_runner  # noqa: E402
import run_eval  # noqa: E402

LABELS = [f"FAKE-note-{n}" for n in range(1, 7)]
CURRENT = {"role": "current", "model": "vendor/current-model", "provider": "provA", "freeze": "FREEZE-current.json"}
CANDIDATE = {"role": "candidate", "model": "vendor/cand-model", "provider": "provB", "freeze": "FREEZE-cand.json"}


def registry_file(folder, models):
    path = Path(folder) / "models.json"
    path.write_text(json.dumps({"version": 1, "models": models}), encoding="utf-8")
    return path


def write_freeze(folder, entry):
    identity = run_eval.model_identity(entry, run_eval.v1_settings())
    entries = [{"label": label, "fixture": label, "note_index": 0, "document_sha256": common.sha(label)} for label in LABELS]
    freeze = {"model_identity": identity, "documents": {"development": entries, "holdout": entries},
              "baseline_run_config": {"sha256": "b" * 64}, "run_config": {"sha256": "c" * 64}}
    path = Path(folder) / entry["freeze"]
    path.write_text(json.dumps(freeze), encoding="utf-8")
    return path


class FakeRunner:
    """Writes the records holdout_runner.py would write, from the command line it is given."""

    def __init__(self, refused=(), seconds=2.0, served_provider=None, fail_on=None):
        self.calls, self.refused, self.seconds, self.served_provider, self.fail_on = [], set(refused), seconds, served_provider, fail_on
        self.by_identity = {}

    def refusing(self, identity, labels):
        self.by_identity[identity] = set(labels)

    def __call__(self, argv):
        self.calls.append(list(argv))
        arg = lambda name: argv[argv.index(name) + 1]  # noqa: E731
        number = int(arg("--run"))
        if self.fail_on == number:
            return 1
        freeze_path = Path(arg("--freeze"))
        text = freeze_path.read_text(encoding="utf-8")
        freeze = json.loads(text)
        identity = arg("--model-identity")
        model, provider = common.model_parts(identity)
        refused = self.by_identity.get(identity, self.refused)
        records = []
        for label in LABELS:
            accepted = label not in refused
            item = {"label": label, "fixture": label, "note_index": 0, "document_sha256": common.sha(label),
                    "accepted": accepted, "seconds": self.seconds, "code": "baseline", "split": "development", "run": number,
                    "freeze_sha256": common.sha(text), "model_identity": freeze["model_identity"],
                    "config_sha256": freeze["baseline_run_config"]["sha256"],
                    "calls": [{"model": model, "provider": self.served_provider or provider}]}
            if accepted:
                item["output"] = {"overview": "FAKE", "points": [{"text": "Patient has a cough.", "evidence": ["Patient has a cough."]}]}
            records.append(item)
        out = holdout_runner.derived_out(arg("--out-dir"), common.sha(text), "development", "baseline", number)
        out.parent.mkdir(parents=True, exist_ok=True)
        out.write_text("".join(json.dumps(r) + "\n" for r in records), encoding="utf-8")
        return 0


class RunEval(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        self.freezes = self.root / "freezes"
        self.freezes.mkdir()
        self.out = self.root / "runs"
        self.runs_log = self.root / "runs.log"  # a temporary log: a test never names the real one
        patcher = mock.patch.object(run_eval, "FREEZE_DIR", self.freezes)
        patcher.start()
        self.addCleanup(patcher.stop)
        self.models = {"current": dict(CURRENT), "cand": dict(CANDIDATE)}
        self.registry = registry_file(self.root, self.models)
        write_freeze(self.freezes, CURRENT)
        write_freeze(self.freezes, CANDIDATE)

    def run_main(self, args, runner):
        buffer = io.StringIO()
        with contextlib.redirect_stdout(buffer):
            code = run_eval.main(args + ["--registry", str(self.registry), "--baseline-tools", str(self.root),
                                         "--runs-log", str(self.runs_log)], runner=runner)
        return code, buffer.getvalue()

    # ---- the registry -------------------------------------------------------------------------------------------------

    def test_the_shipped_registry_has_one_current_model_and_builds_identities(self):
        models = run_eval.load_registry()
        self.assertEqual([n for n, e in models.items() if e["role"] == "current"], ["current"])
        identity = run_eval.model_identity(models["current"], run_eval.v1_settings())
        self.assertEqual(identity, json.loads(run_eval.V1_FREEZE.read_text(encoding="utf-8"))["model_identity"])

    def test_a_registry_with_two_current_models_or_a_bad_id_is_refused(self):
        two = {"a": dict(CURRENT), "b": dict(CURRENT, model="vendor/other")}
        with self.assertRaisesRegex(run_eval.Refused, "exactly one"):
            run_eval.load_registry(registry_file(self.root, two))
        bad = {"a": dict(CURRENT, model="no-slash"), "b": dict(CANDIDATE)}
        with self.assertRaisesRegex(run_eval.Refused, "provider-style id"):
            run_eval.load_registry(registry_file(self.root, bad))
        path_like = {"a": dict(CURRENT, freeze="../x.json")}
        with self.assertRaisesRegex(run_eval.Refused, "plain .json file name"):
            run_eval.load_registry(registry_file(self.root, path_like))

    # ---- preconditions: nothing is sent unless everything is in order and --yes-send is given -------------------------

    def test_without_yes_send_only_the_plan_is_printed_and_nothing_runs(self):
        runner = FakeRunner()
        code, printed = self.run_main(["current", "--out-dir", str(self.out)], runner)
        self.assertEqual(code, 0)
        self.assertEqual(runner.calls, [])
        self.assertIn("plan only", printed)
        self.assertFalse(self.out.exists())

    def test_an_output_folder_inside_the_repository_is_refused(self):
        runner = FakeRunner()
        code, printed = self.run_main(["current", "--out-dir", str(common.REPO / "tools" / "runs-here"), "--yes-send"], runner)
        self.assertEqual(code, 2)
        self.assertIn("inside the repository", printed)
        self.assertEqual(runner.calls, [])

    def test_an_output_folder_inside_any_other_git_checkout_is_refused(self):
        for marker in ("directory", "file"):  # a checkout has a .git directory, a linked worktree a .git file
            checkout = self.root / f"other-checkout-{marker}"
            (checkout / "sub").mkdir(parents=True)
            if marker == "directory":
                (checkout / ".git").mkdir()
            else:
                (checkout / ".git").write_text("gitdir: /elsewhere\n", encoding="utf-8")
            runner = FakeRunner()
            code, printed = self.run_main(["current", "--out-dir", str(checkout / "sub" / "runs"), "--yes-send"], runner)
            self.assertEqual(code, 2, marker)
            self.assertIn("inside a git checkout", printed)
            self.assertEqual(runner.calls, [])

    def test_a_damaged_v1_freeze_is_a_refusal_not_a_traceback(self):
        broken = self.root / "FIXTURE-FREEZE.json"
        broken.write_text(json.dumps({"model": {"settings": {"temperature": 0}}}), encoding="utf-8")
        with mock.patch.object(run_eval, "V1_FREEZE", broken):
            code, printed = self.run_main(["current", "--out-dir", str(self.out)], FakeRunner())
        self.assertEqual(code, 2)
        self.assertIn("does not hold the model settings", printed)

    def test_a_missing_freeze_is_refused_with_the_command_that_writes_it(self):
        (self.freezes / CURRENT["freeze"]).unlink()
        runner = FakeRunner()
        code, printed = self.run_main(["current", "--out-dir", str(self.out), "--yes-send"], runner)
        self.assertEqual(code, 2)
        self.assertIn("freeze_v2.py", printed)
        self.assertIn("--model-identity 'openrouter:vendor/current-model:provA:", printed)
        self.assertIn(f"--baseline-tools {self.root}", printed)
        self.assertIn("--pr NUMBER=<the full 40-character head", printed)
        self.assertEqual(runner.calls, [])

    def test_the_baseline_tools_folder_has_no_default(self):
        with contextlib.redirect_stderr(io.StringIO()), self.assertRaises(SystemExit):
            run_eval.main(["current", "--out-dir", str(self.out), "--registry", str(self.registry),
                           "--runs-log", str(self.runs_log)], runner=FakeRunner())

    # ---- the run log ---------------------------------------------------------------------------------------------------

    def test_the_runs_log_has_no_default(self):
        runner = FakeRunner()
        with contextlib.redirect_stderr(io.StringIO()), self.assertRaises(SystemExit):
            run_eval.main(["current", "--out-dir", str(self.out), "--registry", str(self.registry),
                           "--baseline-tools", str(self.root), "--yes-send"], runner=runner)
        self.assertEqual(runner.calls, [])

    def test_a_runs_log_that_cannot_be_opened_is_refused_before_anything_is_sent(self):
        runner = FakeRunner()
        self.runs_log = self.root / "no-such-folder" / "runs.log"
        with self.assertRaises(SystemExit) as refused:
            self.run_main(["current", "--out-dir", str(self.out), "--yes-send"], runner)
        self.assertIn("--runs-log", str(refused.exception.code))
        self.assertEqual(runner.calls, [])
        self.assertFalse(self.out.exists())

    def test_a_plan_only_does_not_create_the_runs_log(self):
        code, _ = self.run_main(["current", "--out-dir", str(self.out)], FakeRunner())
        self.assertEqual(code, 0)
        self.assertFalse(self.runs_log.exists())

    def test_every_runner_command_names_the_given_runs_log(self):
        runner = FakeRunner()
        code, printed = self.run_main(["compare", "--candidate", "cand", "--out-dir", str(self.out), "--yes-send"], runner)
        self.assertIn(code, (0, 1), printed)
        self.assertEqual(len(runner.calls), 6)
        for call in runner.calls:
            self.assertEqual(call[call.index("--runs-log") + 1], str(self.runs_log))

    def test_every_flag_given_to_the_runner_is_one_holdout_runner_defines(self):
        # The fake runner accepts anything, so this pins the wrapper to the real runner's command line: a flag the
        # runner does not define, or a required one the wrapper leaves out, would only fail on a paid run.
        runner = FakeRunner()
        self.run_main(["current", "--out-dir", str(self.out), "--yes-send"], runner)
        source = (M8 / "holdout_runner.py").read_text(encoding="utf-8")
        defined = set(re.findall(r'add_argument\("(--[a-z-]+)"', source))
        required = set(re.findall(r'add_argument\("(--[a-z-]+)"[^)]*required=True', source))
        self.assertTrue(required, "the runner's required flags were not found")
        for call in runner.calls:
            given = {item for item in call[2:] if item.startswith("--")}
            self.assertLessEqual(given, defined)
            self.assertLessEqual(required, given)

    def test_a_freeze_that_names_another_model_than_the_registry_is_refused(self):
        path = self.freezes / CURRENT["freeze"]
        freeze = json.loads(path.read_text(encoding="utf-8"))
        freeze["model_identity"] = "openrouter:vendor/other:provA:temp0"
        path.write_text(json.dumps(freeze), encoding="utf-8")
        code, printed = self.run_main(["current", "--out-dir", str(self.out), "--yes-send"], FakeRunner())
        self.assertEqual(code, 2)
        self.assertIn("names", printed)

    def test_compare_needs_a_registered_candidate(self):
        runner = FakeRunner()
        for name in ("nope", "current"):
            code, printed = self.run_main(["compare", "--candidate", name, "--out-dir", str(self.out), "--yes-send"], runner)
            self.assertEqual(code, 2, name)
            self.assertIn("is not a candidate", printed)
        self.assertEqual(runner.calls, [])

    # ---- current ----------------------------------------------------------------------------------------------------

    def test_current_runs_the_development_notes_three_times_on_the_baseline_code_and_writes_the_page(self):
        runner = FakeRunner(refused=[LABELS[0]])
        code, printed = self.run_main(["current", "--out-dir", str(self.out), "--yes-send"], runner)
        self.assertEqual(code, 0, printed)
        self.assertEqual(len(runner.calls), 3)
        for call in runner.calls:
            self.assertEqual(call[call.index("--split") + 1], "development")
            self.assertEqual(call[call.index("--code") + 1], "baseline")
            self.assertNotIn("holdout", " ".join(call[2:]))  # the arguments, not the runner script's own file name
            self.assertNotIn("--holdout-confirmed", call)
        page = (self.out / "current-report" / "report.md").read_text(encoding="utf-8")
        self.assertIn("5/6", page)
        self.assertTrue(page.rstrip().endswith("clinical validity: not established"))
        data = json.loads((self.out / "current-report" / "report.json").read_text(encoding="utf-8"))
        self.assertEqual(len(data["runs"]), 3)
        self.assertEqual([r["refused"] for r in data["runs"]], [1, 1, 1])
        self.assertNotIn("answered_labels", data["runs"][0])  # a page never names a document

    def test_a_second_run_does_not_send_complete_records_again(self):
        self.run_main(["current", "--out-dir", str(self.out), "--yes-send"], FakeRunner())
        again = FakeRunner()
        code, printed = self.run_main(["current", "--out-dir", str(self.out), "--yes-send"], again)
        self.assertEqual(code, 0)
        self.assertEqual(again.calls, [])
        self.assertIn("already recorded", printed)

    def test_a_run_that_fails_stops_the_command_and_writes_no_report(self):
        runner = FakeRunner(fail_on=2)
        code, printed = self.run_main(["current", "--out-dir", str(self.out), "--yes-send"], runner)
        self.assertEqual(code, 2)
        self.assertIn("run 2 did not finish", printed)
        self.assertEqual(len(runner.calls), 2)
        self.assertFalse((self.out / "current-report").exists())

    def test_records_served_by_another_provider_than_the_freeze_are_refused(self):
        code, printed = self.run_main(["current", "--out-dir", str(self.out), "--yes-send"], FakeRunner(served_provider="someone-else"))
        self.assertEqual(code, 2)
        self.assertIn("not the three runs of the freeze", printed)
        self.assertFalse((self.out / "current-report").exists())

    # ---- compare ----------------------------------------------------------------------------------------------------

    def test_compare_runs_both_models_and_applies_the_rules(self):
        runner = FakeRunner()
        code, printed = self.run_main(["compare", "--candidate", "cand", "--out-dir", str(self.out), "--yes-send"], runner)
        self.assertEqual(code, 0, printed)
        self.assertEqual(len(runner.calls), 6)
        identities = {call[call.index("--model-identity") + 1] for call in runner.calls}
        self.assertEqual(len(identities), 2)
        page = (self.out / "compare-cand-report" / "report.md").read_text(encoding="utf-8")
        for needle in ("4a whole-summary refusals", "PENDING", "Candidate (cand)", "Current (current)"):
            self.assertIn(needle, page)
        self.assertTrue(page.rstrip().endswith("clinical validity: not established"))

    def test_a_candidate_that_refuses_more_than_the_current_model_fails_the_comparison(self):
        runner = FakeRunner()
        runner.refusing(run_eval.model_identity(CANDIDATE, run_eval.v1_settings()), LABELS[:3])
        code, printed = self.run_main(["compare", "--candidate", "cand", "--out-dir", str(self.out), "--yes-send"], runner)
        self.assertEqual(code, 1)
        data = json.loads((self.out / "compare-cand-report" / "report.json").read_text(encoding="utf-8"))
        rule = next(r for r in data["report"]["rules"] if r["rule"].startswith("4a"))
        self.assertEqual(rule["status"], "FAIL")
        self.assertEqual(data["report"]["overall"], "FAIL")

    def test_the_wrapper_has_no_way_to_name_the_held_back_split(self):
        source = (M8 / "run_eval.py").read_text(encoding="utf-8")
        self.assertNotIn("--holdout-confirmed", source.replace('"--holdout-confirmed" in', ""))
        self.assertNotIn('"holdout"', source.split("def main")[1])


if __name__ == "__main__":
    unittest.main()
