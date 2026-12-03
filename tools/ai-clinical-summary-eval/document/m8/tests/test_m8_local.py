#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""Offline tests of the M8 local route (plan D2: the local run on the clinic AI machine gates the pilot).

FAKE everything: a FAKE gateway and a FAKE `ollama_upstream` written into a temporary tools directory, synthetic labels,
no model, no network, no held-back note, no credential.
"""
import io
import json
import sys
import tempfile
import unittest
from contextlib import redirect_stdout
from pathlib import Path
from types import SimpleNamespace

M8 = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(M8))
sys.path.insert(0, str(Path(__file__).resolve().parent))

import common  # noqa: E402
import determinism_check  # noqa: E402
import freeze_v2  # noqa: E402
import holdout_runner  # noqa: E402
import test_m8  # noqa: E402
import tolerance  # noqa: E402

DIGEST = "d" * 64
OTHER_DIGEST = "e" * 64
SEED = 1234
LOCAL_ID = f"ollama:qwen3.5:35b@{DIGEST}:temp0:seed{SEED}:ctx32768:predict4096:think0:balanced-reviewed"
SPKI = "5" * 64
LABELS = [f"FAKE-local-note-{n}" for n in range(1, 4)]
TOOL_MODULES = ("document_distill", "document_summary", "openrouter_agent", "ollama_upstream")

FAKE_TOOLS = {
    "openrouter_agent.py": '''
class UpstreamError(Exception):
    pass


class pipeline:
    class OutputLimitError(Exception):
        pass


def committed_notes():
    return [], None


class Gateway:
    def __init__(self, config, transport):
        self.config, self.transport, self.deadline = dict(config), transport, None

    def complete(self, payload):
        return self.transport(self.config, "chat/completions", payload)
''',
    "document_summary.py": '''
PROMPT = "FAKE prompt"
SCHEMA = {}


def validate_request(request, notes, request_bytes):
    if "NOT-COMMITTED" in request["sources"][0]["text"]:
        raise ValueError("Source does not match the committed synthetic clinical text")


def validate_output(output, body):
    pass
''',
    "document_distill.py": '''
def run(config, body, complete, trace, protect=True):
    # the shape the real gateway sends (and L1's transport insists on): strict JSON schema, an output cap, temperature
    answer = complete({"stream": False, "messages": [{"role": "user", "content": body}], "max_tokens": 4096,
                       "temperature": 0, "response_format": {"type": "json_schema",
                                                             "json_schema": {"name": "summary", "schema": {"type": "object"}}}})
    trace.append({"kinds": ["model"], "left_out": []})
    return {"overview": "FAKE", "points": [{"text": answer["choices"][0]["message"]["content"], "evidence": [body]}]}
''',
    # The same surface as L1's ollama_upstream: OllamaTransport(url, model, digest, seed) verifying at construction,
    # live_identity(), and calls answered with provider "ollama-local". STATE is what the FAKE local server serves.
    "ollama_upstream.py": '''
PROVIDER = "ollama-local"
STATE = {"digest": None, "version": "0.12.6", "calls": 0, "swap_after_call": False, "fail": False}


class LocalUpstreamError(Exception):
    pass


class OllamaTransport:
    def __init__(self, url, model, digest, seed, verify=True):
        if not url.startswith("http://127."):
            raise ValueError("The local model URL must use a loopback IP address and a port")
        self.model, self.digest, self.seed = model, digest, seed
        self.identity = self.live_identity() if verify else None

    def live_identity(self, timeout=5):
        served = STATE["digest"] or self.digest
        if served != self.digest:
            raise LocalUpstreamError("The local model's digest differs from the frozen one")
        return {"model": self.model, "digest": served, "ollama_version": STATE["version"]}

    def __call__(self, config, endpoint, payload):
        STATE["calls"] += 1
        if STATE["swap_after_call"]:
            STATE["digest"] = "0" * 64
        if STATE["fail"]:
            raise LocalUpstreamError("The document may not have fit the local model's context; no draft accepted")
        return {"model": config["model"], "provider": PROVIDER,
                "choices": [{"index": 0, "finish_reason": "stop", "message": {"role": "assistant", "content": "A FAKE finding."}}],
                "usage": {"prompt_tokens": 10, "completion_tokens": 5}}
''',
}


def local_measurement(**over):
    base = {"identity": LOCAL_ID, "digest": DIGEST, "seed": SEED, "runs_allowed": 1, "ollama_version": "0.12.6",
            "spki": SPKI, "asset": "CLINIC-AI-0001"}
    return {**base, **over}


def local_freeze(runs_allowed=1):
    """A freeze carrying a candidate run configuration and the local sections, built the way `write` builds them."""
    run_config = common.config_snapshot({"model": "fake/model", "provider": "fakeprovider", "request_bytes": 50000,
                                         "prescreen": True, "temperature": 0, "max_tokens": 4096,
                                         "timeout_seconds": 90, "cache_seconds": 0})
    entries = [{"label": label, "fixture": label, "note_index": 0, "document_sha256": common.sha(f"FAKE body {label}")}
               for label in LABELS]
    freeze = {"documents": {"development": entries, "holdout": entries}, "model_identity": test_m8.IDENTITY,
              "run_config": run_config, "candidate": {"pr_heads": {}}}
    freeze.update(freeze_v2.local_sections(local_measurement(runs_allowed=runs_allowed), run_config))
    return freeze


class LocalIdentity(unittest.TestCase):
    def test_the_plans_identity_is_read_with_a_colon_in_the_tag(self):
        self.assertEqual({"model": "qwen3.5:35b", "digest": DIGEST, "seed": SEED, "mode": "balanced-reviewed"},
                         common.local_parts(LOCAL_ID))

    def test_an_identity_that_describes_another_run_is_refused(self):
        for wrong in (LOCAL_ID.replace("ctx32768", "ctx8192"), LOCAL_ID.replace("think0", "think1"),
                      LOCAL_ID.replace("predict4096", "predict8192"), LOCAL_ID.replace("temp0", "temp1"),
                      LOCAL_ID.replace(f"seed{SEED}", "seedX"), LOCAL_ID.replace(DIGEST, "d" * 12),
                      LOCAL_ID.replace("qwen3.5:35b", "qwen3.5:35b-cloud"), LOCAL_ID.replace("@", ":"),
                      LOCAL_ID.replace(":balanced-reviewed", ""), test_m8.IDENTITY):
            with self.subTest(wrong=wrong), self.assertRaises(ValueError):
                common.local_parts(wrong)

    def test_the_local_configuration_is_the_candidates_with_the_upstream_swapped(self):
        freeze = local_freeze()
        config = common.local_config(freeze)
        self.assertEqual(("qwen3.5:35b", "ollama-local", "ollama", DIGEST, SEED),
                         (config["model"], config["provider"], config["upstream"], config["ollama_digest"], config["seed"]))
        self.assertEqual((50000, True), (config["request_bytes"], config["prescreen"]))  # the frozen pipeline settings
        self.assertNotIn("ollama_url", config)  # configuration, not measurement
        self.assertEqual(freeze["local_run_config"]["sha256"], common.config_snapshot(config)["sha256"])
        self.assertEqual("local_run_config", common.config_key("local"))
        self.assertEqual(LOCAL_ID, common.identity_for(freeze, "local"))
        self.assertEqual(test_m8.IDENTITY, common.identity_for(freeze, "candidate"))


class LocalServedModel(unittest.TestCase):
    def local_record(self, **call):
        return {"accepted": True, "calls": [{"model": "qwen3.5:35b", "provider": "ollama-local", **call}]}

    def test_the_local_provider_is_accepted_only_for_the_local_identity(self):
        self.assertEqual([], common.served_problems(self.local_record(), LOCAL_ID))
        # a local record can never pass as a hosted run ...
        self.assertTrue(common.served_problems(self.local_record(model="fake/model"), test_m8.IDENTITY))
        # ... and a hosted record never passes as the local run
        self.assertEqual(["a call was not served by the local model (call 1)"],
                         common.served_problems(self.local_record(provider="parasail"), LOCAL_ID))

    def test_another_local_model_or_a_record_without_calls_is_refused(self):
        self.assertEqual(["a call was served by another model than the freeze's (call 1)"],
                         common.served_problems(self.local_record(model="qwen3.5:35b-q8"), LOCAL_ID))
        self.assertTrue(common.served_problems({"accepted": True, "calls": []}, LOCAL_ID))

    def test_a_local_runs_records_are_checked_against_the_local_identity_and_configuration(self):
        freeze = local_freeze()
        records = [{**test_m8.record(label), "document_sha256": entry["document_sha256"], "code": "local",
                    "split": "holdout", "run": 1, "freeze_sha256": "f" * 64, "model_identity": LOCAL_ID,
                    "config_sha256": freeze["local_run_config"]["sha256"],
                    "calls": [{"model": "qwen3.5:35b", "provider": "ollama-local"}]}
                   for label, entry in zip(LABELS, freeze["documents"]["holdout"])]
        self.assertEqual([], common.run_problems(records, freeze, "f" * 64, "holdout", "local", 1))
        hosted = [dict(r, model_identity=test_m8.IDENTITY) for r in records]
        self.assertIn(f"the records do not all carry model_identity {LOCAL_ID}",
                      common.run_problems(hosted, freeze, "f" * 64, "holdout", "local", 1))
        moved = [dict(r, config_sha256=freeze["run_config"]["sha256"]) for r in records]
        self.assertIn("the records were not run with the freeze's configuration",
                      common.run_problems(moved, freeze, "f" * 64, "holdout", "local", 1))


SCHEMA = {"type": "object", "properties": {"overview": {"type": "string"}}}


def determinism_report(development_sha, **over):
    """What `determinism_check.py --local-identity` writes when the frozen model repeated itself (FAKE hashes)."""
    report = {"identity": LOCAL_ID, "model": "qwen3.5:35b", "digest": DIGEST, "ollama_version": "0.12.6",
              "options": {"temperature": 0, "seed": SEED, "num_predict": 4096, "num_ctx": 32768}, "think": False,
              "format": "document-summary-schema", "schema_sha256": common.sha(common.canonical(SCHEMA)),
              "url_is_local": True, "deterministic": True,
              "documents": [{"document": "development document 1", "identical": True, "answer_sha256": ["a" * 64] * 2,
                             "document_sha256": development_sha}]}
    report.update(over)
    return report


class LocalFreeze(unittest.TestCase):
    """`write` with what was measured on the AI machine, and the AI machine's `check --code local`."""
    tearDown = test_m8.Freeze.tearDown
    git = test_m8.Freeze.git

    def setUp(self):
        test_m8.Freeze.setUp(self)
        schema = self.root / freeze_v2.SCHEMA_RELATIVE
        schema.write_text(json.dumps(SCHEMA, indent=2), encoding="utf-8")
        self.git("add", "-A")
        self.git("-c", "user.name=T", "-c", "user.email=t@example.test", "commit", "-q", "-m", "schema")
        self.development_sha = common.sha(self.texts["d1"])

    def build(self, local=None, **over):
        if local is not None and local.get("runs_allowed") == 1 and "determinism" not in local:
            local = dict(local, determinism=determinism_report(self.development_sha))
        return test_m8.Freeze.build(self, local=local, **over)

    def check(self, freeze, identity=LOCAL_ID, code="local"):
        return freeze_v2.check(freeze, self.tools, self.heads, identity, self.v1, self.text, config_reader=self.reader,
                               code=code)

    def test_the_local_sections_are_written_and_the_ai_machine_check_is_clean(self):
        freeze = self.build(local=local_measurement(runs_allowed=3))
        self.assertEqual({"identity": LOCAL_ID, "model_tag": "qwen3.5:35b", "digest": DIGEST, "ollama_version": "0.12.6",
                          "num_ctx": 32768, "think": False, "seed": SEED, "num_predict": 4096, "runs_allowed": 3},
                         freeze["local_confirmation"])
        self.assertEqual({"server_key_spki_sha256": SPKI, "asset_tag": "CLINIC-AI-0001"}, freeze["ai_machine"])
        self.assertEqual(("local", 3), (freeze["policy"]["gate"], freeze["policy"]["local_runs"]))
        self.assertNotIn("SECRET", json.dumps(freeze))
        self.assertEqual([], self.check(freeze))
        self.assertEqual([], self.check(freeze, self.identity, "candidate"))  # the hosted check of the same freeze too

    def test_the_ai_machine_check_does_not_read_the_hosted_private_config(self):
        freeze = self.build(local=local_measurement())
        unreadable = lambda *a: (_ for _ in ()).throw(OSError("no OpenRouter config on the AI machine"))  # noqa: E731
        self.assertEqual([], freeze_v2.check(freeze, self.tools, self.heads, LOCAL_ID, self.v1, self.text,
                                             config_reader=unreadable, code="local"))

    def test_another_identity_a_freeze_without_a_local_model_and_edited_sections_are_refused(self):
        freeze = self.build(local=local_measurement())
        other = LOCAL_ID.replace(DIGEST, OTHER_DIGEST)
        self.assertIn("the model identity differs from the freeze", self.check(freeze, other))
        self.assertIn("the model identity differs from the freeze", self.check(freeze, self.identity))
        self.assertIn("the freeze records no local model", self.check(self.build()))
        edited = json.loads(json.dumps(freeze))
        edited["local_run_config"]["sha256"] = "0" * 64
        self.assertIn("the freeze's local_run_config does not agree with its local model", self.check(edited))
        edited = json.loads(json.dumps(freeze))
        edited["ai_machine"]["server_key_spki_sha256"] = "not hex"
        self.assertTrue(any("not valid" in p for p in self.check(edited)))
        edited = json.loads(json.dumps(freeze))
        edited["local_confirmation"]["digest"] = OTHER_DIGEST
        self.assertTrue(any("not valid" in p for p in self.check(edited)))
        # the hosted check sees an edited local section too: the freeze is one file
        self.assertTrue(self.check(edited, self.identity, "candidate"))

    def test_an_ill_specified_or_partial_local_model_is_not_frozen(self):
        for wrong in (dict(digest=OTHER_DIGEST), dict(seed=SEED + 1), dict(runs_allowed=2), dict(spki="5" * 63),
                      dict(asset="tag with spaces"), dict(ollama_version=""), dict(identity=test_m8.IDENTITY),
                      dict(spki=None), dict(asset=None)):
            with self.subTest(wrong=wrong), self.assertRaises(ValueError):
                self.build(local=local_measurement(**wrong))
        self.assertNotIn("local_confirmation", self.build(local=dict.fromkeys(freeze_v2.LOCAL_FIELDS)))

    # ---- agent 1's S1: one local run stands for three only on recorded, verified evidence ----

    def test_one_local_run_needs_a_determinism_report_and_the_freeze_records_it(self):
        with self.assertRaisesRegex(ValueError, "needs the local determinism report"):
            self.build(local=local_measurement(determinism=None))
        freeze = self.build(local=local_measurement())
        recorded = freeze["local_confirmation"]["determinism"]
        self.assertEqual([{"document_sha256": self.development_sha, "answer_sha256": "a" * 64}], recorded["notes"])
        self.assertEqual({"temperature": 0, "seed": SEED, "num_predict": 4096, "num_ctx": 32768}, recorded["options"])
        self.assertEqual([], self.check(freeze))
        self.assertNotIn("determinism", self.build(local=local_measurement(runs_allowed=3))["local_confirmation"])

    def test_a_report_that_is_not_of_the_frozen_local_run_or_not_identical_is_refused(self):
        dev = self.development_sha
        two = [{"document": "development document 1", "identical": False, "answer_sha256": ["a" * 64, "b" * 64],
                "document_sha256": dev}]
        for over, reason in (
                (dict(documents=two), "differ, so the local run is made three times"),
                (dict(deterministic=False), "does not say deterministic"),
                (dict(options={"temperature": 0, "seed": 20261201, "num_predict": 4096, "num_ctx": 16384}), "options"),
                (dict(digest=OTHER_DIGEST), "digest"),
                (dict(ollama_version="0.13.0"), "Ollama version"),
                (dict(think=True), "thinking off"),
                (dict(schema_sha256="0" * 64), "document schema"),
                (dict(url_is_local=False), "loopback"),
                (dict(identity=LOCAL_ID.replace("balanced-reviewed", "other")), "identity"),
                (dict(documents=[]), "compares no note"),
                (dict(documents=[dict(two[0], identical=True, answer_sha256=["a" * 64] * 2,
                                      document_sha256=common.sha(self.texts["h1"]))]), "not a development note")):
            with self.subTest(reason=reason), self.assertRaisesRegex(ValueError, reason):
                self.build(local=local_measurement(determinism=determinism_report(dev, **over)))

    def test_the_report_must_compare_at_least_three_different_development_notes(self):
        confirmation = self.build(local=local_measurement())["local_confirmation"]
        schema_sha = common.sha(common.canonical(SCHEMA))
        development = {common.sha(f"FAKE dev {n}") for n in range(5)}
        note = lambda n: {"document": f"development document {n}", "identical": True, "answer_sha256": ["a" * 64] * 2,
                          "document_sha256": common.sha(f"FAKE dev {n}")}
        for notes, ok in (([note(0)], False), ([note(0), note(1)], False), ([note(0)] * 3, False),
                          ([note(0), note(1), note(2)], True)):
            report = determinism_report("unused", documents=notes)
            with self.subTest(notes=len(notes), distinct=len({n["document_sha256"] for n in notes})):
                if ok:
                    self.assertEqual(3, len(freeze_v2.determinism_summary(report, confirmation, development, schema_sha)["notes"]))
                else:
                    with self.assertRaisesRegex(ValueError, "fewer than 3 different development notes"):
                        freeze_v2.determinism_summary(report, confirmation, development, schema_sha)
        # A frozen set smaller than three needs all of its notes.
        two = {common.sha("FAKE dev 0"), common.sha("FAKE dev 1")}
        self.assertEqual(2, len(freeze_v2.determinism_summary(determinism_report("unused", documents=[note(0), note(1)]),
                                                              confirmation, two, schema_sha)["notes"]))

    def test_the_recorded_evidence_is_checked_again_on_every_check(self):
        freeze = self.build(local=local_measurement())
        for edit, reason in ((lambda c: c.pop("determinism"), "without recorded determinism evidence"),
                             (lambda c: c["determinism"].update(notes=[]), "without recorded determinism evidence"),
                             (lambda c: c["determinism"]["options"].update(num_ctx=16384), "not under the local run's options"),
                             (lambda c: c["determinism"]["notes"][0].update(document_sha256="0" * 64), "not a frozen development")):
            edited = json.loads(json.dumps(freeze))
            edit(edited["local_confirmation"])
            with self.subTest(reason=reason):
                self.assertTrue(any(reason in p for p in self.check(edited)), self.check(edited))

    def test_the_determinism_checks_local_report_is_what_write_accepts(self):
        answers = iter(["FAKE same answer"] * 2)
        sent = []

        def fetch(url, payload=None, timeout=0):
            if url.endswith("/api/tags"):
                return {"models": [{"name": "qwen3.5:35b", "digest": DIGEST}]}
            if url.endswith("/api/version"):
                return {"version": "0.12.6"}
            sent.append(payload)
            return {"message": {"content": next(answers)}}
        v1 = json.loads(self.v1.read_text(encoding="utf-8"))
        report = determinism_check.check(v1, "http://127.0.0.1:11434", "qwen3.5:35b", 1, self.text, "FAKE prompt",
                                         fetch=fetch, local_identity=LOCAL_ID, schema=SCHEMA)
        self.assertEqual(({"temperature": 0, "seed": SEED, "num_predict": 4096, "num_ctx": 32768}, SCHEMA, False),
                         (sent[0]["options"], sent[0]["format"], sent[0]["think"]))
        self.assertTrue(report["deterministic"])
        freeze = self.build(local=local_measurement(determinism=json.loads(json.dumps(report))))
        self.assertEqual(1, len(freeze["local_confirmation"]["determinism"]["notes"]))
        with self.assertRaisesRegex(ValueError, "tag"):
            determinism_check.check(v1, "http://127.0.0.1:11434", "qwen3.5:9b", 1, self.text, "p", fetch=fetch,
                                    local_identity=LOCAL_ID, schema=SCHEMA)

    def test_the_chain_heads_plus_l1_and_l2_fit(self):
        self.heads = {str(6400 + n): f"{n:040x}" for n in range(18)}
        freeze = self.build(local=local_measurement())
        self.assertEqual(18, len(freeze["candidate"]["pr_heads"]))


class LocalRunner(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.dir = Path(self.temp.name)
        self.tools = self.dir / "candidate" / "ai-clinical-summary-draft"
        self.tools.mkdir(parents=True)
        for name, text in FAKE_TOOLS.items():
            (self.tools / name).write_text(text, encoding="utf-8")
        self.saved_path = list(sys.path)
        self.saved_modules = {n: sys.modules.pop(n) for n in TOOL_MODULES if n in sys.modules}
        self.addCleanup(self.restore)
        import ledger  # noqa: PLC0415
        self.saved_ledger_dir = ledger.LEDGER_DIR
        ledger.LEDGER_DIR = self.dir / "ledgers"
        self.addCleanup(setattr, ledger, "LEDGER_DIR", self.saved_ledger_dir)
        self.freeze = local_freeze()
        self.freeze["_sha256"] = "f" * 64
        self.state = holdout_runner.load_local_transport(self.tools).STATE
        self.lines = []

    def restore(self):
        for name in TOOL_MODULES:
            sys.modules.pop(name, None)
        sys.modules.update(self.saved_modules)
        sys.path[:] = self.saved_path

    def model(self, url="http://127.0.0.1:11434"):
        return holdout_runner.LocalModel(self.tools, self.freeze, url)

    def go(self, model, log=None):
        return holdout_runner.run(self.freeze, "development", "local", 1, self.dir / "local.jsonl",
                                  lambda body: holdout_runner.summarize_with_local(self.tools, self.freeze, body, model),
                                  lambda entry: f"FAKE body {entry['label']}", LOCAL_ID, 0, log, self.lines.append,
                                  log_extra=" host=CLINIC-AI-0001 ollama=0.12.6 digest=dddddddddddd")

    def test_a_local_run_goes_through_the_candidates_transport_and_its_records_are_the_local_run(self):
        log = self.dir / "runs.log"
        summary = self.go(self.model(), log)
        self.assertEqual((3, 3, False, 0.0), (summary["documents"], summary["answered"], summary["incomplete"],
                                              summary["cost_usd"]))
        records = common.read_jsonl(self.dir / "local.jsonl")
        self.assertEqual({self.freeze["local_run_config"]["sha256"]}, {r["config_sha256"] for r in records})
        self.assertEqual({"local"}, {r["code"] for r in records})
        for record in records:
            self.assertEqual([], common.served_problems(record, LOCAL_ID))
        self.assertEqual(3, self.state["calls"])
        printed = "\n".join(self.lines)
        self.assertNotIn("FAKE-local-note", printed)
        self.assertNotIn("FAKE finding", printed)
        line = log.read_text(encoding="utf-8")
        self.assertIn("m8-local-run1", line)
        self.assertIn("cost_usd=0.00000", line)
        self.assertIn("host=CLINIC-AI-0001 ollama=0.12.6 digest=dddddddddddd", line)

    def test_a_model_that_is_not_the_frozen_one_at_the_start_sends_nothing(self):
        self.state["digest"] = OTHER_DIGEST
        with self.assertRaisesRegex(SystemExit, "not the frozen one.*nothing was sent"):
            self.model()
        self.state["digest"] = None
        self.state["version"] = "0.13.0"
        with self.assertRaisesRegex(SystemExit, "digest or Ollama version is not the freeze's at the start"):
            self.model()
        self.state["version"] = "0.12.6"
        with self.assertRaisesRegex(SystemExit, "nothing was sent"):
            self.model("http://localhost:11434")  # a name, not a loopback IP literal (the transport's own refusal)
        self.assertEqual(0, self.state["calls"])

    def test_a_model_swapped_during_the_run_voids_it_and_is_never_counted_as_a_refusal(self):
        model = self.model()
        self.state["swap_after_call"] = True
        with self.assertRaisesRegex(SystemExit, "after a document: the run is void"):
            self.go(model)
        self.assertFalse((self.dir / "local.jsonl").exists())  # no record of a document the swapped model answered

    def test_a_cut_prompt_is_a_refusal_and_three_in_a_row_stop_the_run(self):
        self.state["fail"] = True
        summary = self.go(self.model())
        self.assertEqual((3, 0, True), (summary["documents"], summary["answered"], summary["incomplete"]))
        self.assertTrue(all("context" in r["error"] for r in common.read_jsonl(self.dir / "local.jsonl")))

    def test_a_configuration_that_is_not_the_frozen_one_sends_nothing(self):
        model = self.model()
        self.freeze["local_run_config"] = {"sha256": "0" * 64}
        with self.assertRaisesRegex(SystemExit, "local run configuration differs"):
            self.go(model)
        self.assertEqual(0, self.state["calls"])

    def test_the_transport_must_come_from_the_candidates_own_directory(self):
        (self.tools / "ollama_upstream.py").unlink()
        sys.modules.pop("ollama_upstream", None)
        with self.assertRaises((SystemExit, ImportError)):
            holdout_runner.load_local_transport(self.tools)

    # ---- preflight ----

    def args(self, **over):
        base = dict(split="development", code="local", run=1, out_dir=self.dir, freeze=self.dir / "freeze.json",
                    expect_freeze_sha256="e" * 64, holdout_confirmed=False, live_heads=False, heads_file=None,
                    candidate_tools=self.tools, baseline_tools=Path("."), model_identity=LOCAL_ID, limit=0,
                    ollama_url="http://127.0.0.1:11434")
        return SimpleNamespace(**{**base, **over})

    def preflight(self, args, freeze=None, check=None):
        seen = []

        def recording_check(*a, **k):
            seen.append(k.get("code", "candidate"))
            return check(*a, **k) if check else []
        text = json.dumps(self.freeze if freeze is None else freeze)
        holdout_runner.preflight(args, text, recording_check, pin=lambda *a: [], baseline_check=lambda *a: [],
                                 baseline_config=lambda *a: [])
        return seen

    def test_preflight_runs_the_ai_machines_check_on_every_split(self):
        self.assertEqual(["local"], self.preflight(self.args()))
        self.assertEqual(["local"], self.preflight(self.args(split="holdout", holdout_confirmed=True)))
        with self.assertRaisesRegex(SystemExit, "MOVED"):
            self.preflight(self.args(), check=lambda *a, **k: ["#6442 moved"])

    def test_preflight_refuses_what_the_freeze_does_not_allow(self):
        hosted_only = {k: v for k, v in self.freeze.items() if k not in ("local_confirmation", "local_run_config", "ai_machine")}
        with self.assertRaisesRegex(SystemExit, "records no local model"):
            self.preflight(self.args(), hosted_only)
        with self.assertRaisesRegex(SystemExit, "needs --ollama-url"):
            self.preflight(self.args(ollama_url=None))
        with self.assertRaisesRegex(SystemExit, "allows 1 local run"):
            self.preflight(self.args(run=2))
        three = local_freeze(runs_allowed=3)
        self.preflight(self.args(run=3), three)  # allowed when the development runs were not identical
        with self.assertRaisesRegex(SystemExit, "for --code local only"):
            self.preflight(self.args(code="candidate"))

    def test_the_held_back_local_run_is_a_run_of_its_own_in_the_ledger(self):
        import ledger  # noqa: PLC0415
        args = self.args(split="holdout", holdout_confirmed=True)
        self.preflight(args)
        self.assertTrue(args.out.name.endswith("-holdout-local-run1.jsonl"))
        sha = common.sha(json.dumps(self.freeze))
        ledger.start(ledger.path_for_sha(sha), {"freeze_sha256": sha, "split": "holdout", "code": "local", "run": 1},
                     args.out.name)
        with self.assertRaisesRegex(SystemExit, "ledger already holds"):
            self.preflight(self.args(split="holdout", holdout_confirmed=True))
        # the hosted candidate's run 1 is another run
        self.preflight(self.args(split="holdout", holdout_confirmed=True, code="candidate", ollama_url=None,
                                 model_identity=test_m8.IDENTITY))

    def test_the_cli_offers_local_and_refuses_it_without_a_local_freeze(self):
        freeze_path = self.dir / "freeze.json"
        freeze_path.write_text(json.dumps({"candidate": {"pr_heads": {}}}), encoding="utf-8")
        with self.assertRaisesRegex(SystemExit, "records no local model"):
            holdout_runner.main(["--freeze", str(freeze_path), "--split", "development", "--code", "local", "--run", "1",
                                 "--out-dir", str(self.dir), "--model-identity", LOCAL_ID,
                                 "--ollama-url", "http://127.0.0.1:11434"])


class LocalGate(unittest.TestCase):
    """tolerance.py --local L1 [L2 L3] --gate local: the local run(s) gate; the hosted candidate is reported, not gating."""

    def freeze(self, runs_allowed=1, gate="local"):
        freeze = test_m8.frozen()
        freeze.update(freeze_v2.local_sections(local_measurement(runs_allowed=runs_allowed),
                                               {"fields": {"model": "fake/model", "request_bytes": 50000}}))
        freeze["policy"] = {"gate": gate}
        return freeze

    def local_run(self, freeze, number=1, refused=(), sha=test_m8.FREEZE_SHA, **over):
        base = dict(code="local", split="development", run=number, freeze_sha256=sha, model_identity=LOCAL_ID,
                    config_sha256=freeze["local_run_config"]["sha256"],
                    calls=[{"model": "qwen3.5:35b", "provider": "ollama-local"}])
        base.update(over)
        return test_m8.run(refused=refused, **base)

    def report(self, freeze, local_runs, hosted=None):
        return tolerance.compare_local(test_m8.three("baseline"), local_runs, "development", freeze=freeze,
                                       freeze_sha=test_m8.FREEZE_SHA,
                                       hosted_candidate_runs=test_m8.three("candidate") if hosted is None else hosted)

    def rule(self, report, prefix):
        return next(r for r in report["rules"] if r["rule"].startswith(prefix))

    def test_one_local_run_gates_and_stands_for_three(self):
        freeze = self.freeze()
        report = self.report(freeze, [self.local_run(freeze)])
        for prefix in ("4a", "4b", "5", "6"):
            self.assertEqual("PASS", self.rule(report, prefix)["status"], prefix)
        self.assertEqual("PENDING", report["overall"])  # rules 1-3 need the sheet and the facts
        self.assertEqual({"side": "local", "local_runs": 1, "one_run_stands_for_three": True, "identity": LOCAL_ID,
                          "ai_machine_asset_tag": "CLINIC-AI-0001"}, report["gate"])
        self.assertEqual(3, len(self.rule(report, "4a")["candidate_runs"]))
        self.assertIn("hosted_candidate_not_gating", report)
        self.assertIn("NOT gating", tolerance.render(report))
        self.assertIn("gated by the local run on CLINIC-AI-0001", tolerance.render(report))

    def test_a_document_the_one_local_run_refused_counts_as_refused_in_every_run(self):
        freeze = self.freeze()
        report = self.report(freeze, [self.local_run(freeze, refused=[LOCAL_DOC])])
        self.assertEqual("FAIL", self.rule(report, "6")["status"])
        self.assertEqual(["document 1"], self.rule(report, "6")["documents_refused_that_baseline_always_answered"])
        self.assertEqual("FAIL", report["overall"])
        self.assertEqual("PENDING", report["hosted_candidate_not_gating"]["overall"])  # the hosted runs answered it

    def test_the_hosted_candidate_never_decides(self):
        freeze = self.freeze()
        failing_hosted = [test_m8.provenance("candidate", n, refused=test_m8.LABELS[:4]) for n in (1, 2, 3)]
        report = self.report(freeze, [self.local_run(freeze)], failing_hosted)
        self.assertEqual("FAIL", report["hosted_candidate_not_gating"]["overall"])
        self.assertEqual("PENDING", report["overall"])

    def test_three_local_runs_when_the_freeze_allows_three(self):
        freeze = self.freeze(runs_allowed=3)
        report = self.report(freeze, [self.local_run(freeze, n) for n in (2, 1, 3)])
        self.assertEqual((3, False), (report["gate"]["local_runs"], report["gate"]["one_run_stands_for_three"]))

    def test_local_runs_that_are_not_the_freezes_local_runs_are_refused(self):
        freeze = self.freeze()
        for runs, reason in (([self.local_run(freeze), self.local_run(freeze, 2)], "allows 1 local run"),
                             ([self.local_run(freeze, model_identity=test_m8.IDENTITY)], "model_identity"),
                             ([self.local_run(freeze, calls=[{"model": "fake/model", "provider": "FakeProvider"}])],
                              "not served by the local model"),
                             ([self.local_run(freeze, config_sha256=test_m8.CONFIG_SHAS["candidate"])], "configuration"),
                             ([self.local_run(freeze, 2)], "numbered")):
            with self.subTest(reason=reason), self.assertRaisesRegex(ValueError, reason):
                self.report(freeze, runs)
        three = self.freeze(runs_allowed=3)
        with self.assertRaisesRegex(ValueError, "numbered"):
            self.report(three, [self.local_run(three, n) for n in (1, 1, 2)])
        hosted_gate = self.freeze(gate="hosted")
        with self.assertRaisesRegex(ValueError, "policy.gate"):
            self.report(hosted_gate, [self.local_run(hosted_gate)])

    def test_the_cli_scores_the_local_gate_only_when_the_freeze_names_it(self):
        with tempfile.TemporaryDirectory() as temp:
            folder = Path(temp)
            freeze = self.freeze()
            freeze_path = folder / "freeze.json"
            freeze_path.write_text(json.dumps(freeze), encoding="utf-8")
            sha = common.file_sha(freeze_path)

            def write(name, records):
                path = folder / name
                path.write_text("".join(json.dumps(r) + "\n" for r in records), encoding="utf-8")
                return str(path)
            base = [write(f"b{n}.jsonl", test_m8.provenance("baseline", n, freeze_sha256=sha)) for n in (1, 2, 3)]
            cand = [write(f"c{n}.jsonl", test_m8.provenance("candidate", n, freeze_sha256=sha)) for n in (1, 2, 3)]
            local = [write("l1.jsonl", self.local_run(freeze, sha=sha))]
            common_args = ["--freeze", str(freeze_path), "--split", "development", "--baseline", *base, "--candidate", *cand]
            out = io.StringIO()
            with redirect_stdout(out):
                self.assertEqual(0, tolerance.main([*common_args, "--local", *local, "--gate", "local",
                                                    "--out", str(folder / "report.json")]))
                self.assertEqual(2, tolerance.main(common_args))                       # the freeze names the local gate
                self.assertEqual(2, tolerance.main([*common_args, "--local", *local]))  # --local without --gate local
            printed = out.getvalue()
            self.assertIn("NOT gating", printed)
            self.assertIn("the freeze names the local run as the gate", printed)
            written = json.loads((folder / "report.json").read_text(encoding="utf-8"))
            self.assertNotIn("FAKE-note", json.dumps(written))  # no label leaves the tool, the hosted comparison's included


LOCAL_DOC = test_m8.LABELS[0]


if __name__ == "__main__":
    unittest.main()
