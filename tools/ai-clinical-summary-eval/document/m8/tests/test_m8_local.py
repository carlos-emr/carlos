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
from unittest import mock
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
import local_evidence  # noqa: E402
import test_m8  # noqa: E402
import tolerance  # noqa: E402

setUpModule = test_m8.setUpModule  # the real run log is never written by these tests either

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
STATE = {"digest": None, "version": "0.12.6", "calls": 0, "swap_after_call": False, "fail": False,
         "placement": {"size": 24000000000, "size_vram": 24000000000}, "move_after_call": None, "answers": None}


class LocalUpstreamError(Exception):
    pass


def _call(base, path, body, timeout):
    # only /api/ps is read through here by the runner (where the model runs)
    assert path == "/api/ps" and body is None, path
    if STATE["placement"] is None:
        return {"models": []}
    return {"models": [{"name": "qwen3.5:35b", "digest": STATE["digest"] or "d" * 64, **STATE["placement"]}]}


class OllamaTransport:
    def __init__(self, url, model, digest, seed, verify=True):
        if not url.startswith("http://127."):
            raise ValueError("The local model URL must use a loopback IP address and a port")
        self.base = url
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
        if STATE["move_after_call"]:
            STATE["placement"] = STATE["move_after_call"]
        if STATE["fail"]:
            raise LocalUpstreamError("The document may not have fit the local model's context; no draft accepted")
        content = STATE["answers"].pop(0) if STATE["answers"] else "A FAKE finding."
        return {"model": config["model"], "provider": PROVIDER,
                "choices": [{"index": 0, "finish_reason": "stop", "message": {"role": "assistant", "content": content}}],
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
                                         "prescreen": True, "prescreen_fence": False, "temperature": 0, "max_tokens": 4096,
                                         "timeout_seconds": 90, "cache_seconds": 0})
    entries = [{"label": label, "fixture": label, "note_index": 0, "document_sha256": common.sha(f"FAKE body {label}")}
               for label in LABELS]
    freeze = {"documents": {"development": entries, "holdout": entries}, "model_identity": test_m8.IDENTITY,
              "run_config": run_config, "candidate": {"pr_heads": {}}}
    freeze.update(freeze_v2.local_sections(local_measurement(runs_allowed=runs_allowed), run_config))
    return freeze


PLACEMENT = {"size": 24000000000, "size_vram": 24000000000}


def local_records(freeze, number=1, refused=(), sha=test_m8.FREEZE_SHA, split="development", **over):
    """A local run's records as the runner writes them for test_m8's six FAKE notes: the machine, and hashed answers."""
    base = dict(code="local", split=split, run=number, freeze_sha256=sha, model_identity=LOCAL_ID,
                config_sha256=freeze["local_run_config"]["sha256"], answer_sha256="a" * 64,
                calls=[{"model": "qwen3.5:35b", "provider": "ollama-local", "answer_sha256": "c" * 64}],
                machine={"asset_tag": "CLINIC-AI-0001", "placement": dict(PLACEMENT)})
    base.update(over)
    return test_m8.run(refused=refused, **base)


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
ASSET = "CLINIC-AI-0001"


# The clinic gateway's `local_mode.code_identity()` as L1 has it (#6510, fecc4f3977), copied into the FAKE candidate so the
# freeze's own rule is checked against the gateway's function, not against itself. GatewayIdentity's last test compares the
# rule with the real gateway wherever the checkout has one (the local-route candidate C3).
FAKE_LOCAL_MODE = '''
import functools
import hashlib
from pathlib import Path

ROOT = Path(__file__).resolve().parent
RESOURCES = ROOT.parents[1] / "src/main/resources/clinical/summary"


@functools.lru_cache(maxsize=1)
def code_identity():
    files = sorted(path for path in ROOT.iterdir() if path.is_file() and path.suffix in (".py", ".txt", ".json"))
    files += [RESOURCES / name for name in ("document-summary-prompt.txt", "document-summary-schema.json",
                                            "chart-update-prompt.txt", "chart-update-schema.json",
                                            "nhs-generation-fixtures.json")]
    digest = hashlib.sha256()
    for path in files:
        name = (path.name if path.parent == ROOT else "resources/" + path.name).encode("utf-8")
        content = path.read_bytes()
        digest.update(len(name).to_bytes(4, "big") + name + len(content).to_bytes(8, "big") + content)
    return digest.hexdigest()
'''
FAKE_RESOURCES = {"document-summary-schema.json": "{}\n", "chart-update-prompt.txt": "FAKE chart prompt\n",
                  "chart-update-schema.json": "{}\n", "nhs-generation-fixtures.json": "[]\n"}


def add_clinic_gateway(case, local_mode=FAKE_LOCAL_MODE):
    """Commits a FAKE clinic gateway (`local_mode.py`) and the resources its code identity reads into a Freeze case's repo."""
    (case.tools / "local_mode.py").write_text(local_mode, encoding="utf-8")
    resources = case.root / freeze_v2.RESOURCES_RELATIVE
    for name, content in FAKE_RESOURCES.items():
        (resources / name).write_text(content, encoding="utf-8")
    case.git("add", "-A")
    case.git("-c", "user.name=T", "-c", "user.email=t@example.test", "commit", "-q", "-m", "clinic gateway")


# The real gateway's config reader merges its DEFAULTS into every config (openrouter_agent.read_config), so a real candidate's
# run configuration always holds both; the local freeze requires them (the pilot's /health is held to them).
PILOT_PRESCREEN = {"prescreen": True, "prescreen_fence": False}


def local_setup(case):
    test_m8.Freeze.setUp(case)
    case.private.update(PILOT_PRESCREEN)
    add_clinic_gateway(case)


class LocalFreeze(unittest.TestCase):
    """`write` with what was measured on the AI machine, and the AI machine's `check --code local --asset TAG`."""
    tearDown = test_m8.Freeze.tearDown
    git = test_m8.Freeze.git
    head = test_m8.Freeze.head
    build = test_m8.Freeze.build
    setUp = local_setup

    def check(self, freeze, identity=LOCAL_ID, code="local", asset=ASSET):
        return freeze_v2.check(freeze, self.tools, self.heads, identity, self.v1, self.text, config_reader=self.reader,
                               code=code, asset=asset if code == "local" else None)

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
                                             config_reader=unreadable, code="local", asset=ASSET))

    def test_the_ai_machine_check_refuses_another_machine_or_none_named(self):
        freeze = self.build(local=local_measurement(runs_allowed=3))
        self.assertIn("this is not the frozen AI machine (asset tag CLINIC-AI-0002, frozen CLINIC-AI-0001)",
                      self.check(freeze, asset="CLINIC-AI-0002"))
        self.assertIn("--asset is needed with --code local: the AI machine's asset tag, as frozen",
                      self.check(freeze, asset=None))

    def test_one_local_run_is_frozen_as_a_promise_the_development_runs_must_prove(self):
        # write takes no evidence (it cannot exist yet: the development local runs need this freeze); the runner and the
        # gate demand it (LocalEvidence, LocalRunner, LocalGate), and the freeze day default is three runs.
        freeze = self.build(local=local_measurement(runs_allowed=1))
        self.assertEqual((1, 1), (freeze["local_confirmation"]["runs_allowed"], freeze["policy"]["local_runs"]))
        self.assertNotIn("determinism", freeze["local_confirmation"])
        self.assertEqual([], self.check(freeze))

    def test_the_determinism_check_is_an_early_hint_under_the_local_options(self):
        answers = iter(["FAKE same answer"] * 6)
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
        self.assertEqual((True, LOCAL_ID, DIGEST, "0.12.6"),
                         (report["deterministic"], report["identity"], report["digest"], report["ollama_version"]))
        with self.assertRaisesRegex(ValueError, "tag"):
            determinism_check.check(v1, "http://127.0.0.1:11434", "qwen3.5:9b", 1, self.text, "p", fetch=fetch,
                                    local_identity=LOCAL_ID, schema=SCHEMA)
        # agent 3's C2: fewer than three notes under --local-identity is refused before anything is read or sent
        out = io.StringIO()
        with redirect_stdout(out):
            self.assertEqual(2, determinism_check.main(["--model", "qwen3.5:35b", "--local-identity", LOCAL_ID,
                                                        "--documents", "2", "--freeze", "/nonexistent.json"]))
        self.assertIn("at least 3 development notes", out.getvalue())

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

    def test_the_chain_heads_plus_l1_and_l2_fit_with_room_to_spare(self):
        # 20 named on 4 Dec (16 chain heads, L1, L2, #6507, #6453); MAX_PR_HEADS 32 leaves room (supervisor, 4 Dec).
        self.assertEqual(32, freeze_v2.MAX_PR_HEADS)
        self.heads = {str(6400 + n): "" for n in range(32)}  # each follows the test repo's commit at build
        freeze = self.build(local=local_measurement())
        self.assertEqual(32, len(freeze["candidate"]["pr_heads"]))
        self.heads = {str(6400 + n): "" for n in range(33)}
        with self.assertRaisesRegex(ValueError, "full 40-character head"):
            self.build(local=local_measurement())


class GatewayIdentity(unittest.TestCase):
    """The clinic gateway's code identity in the freeze: what L2's clinic.gateway_code_sha256 pins (supervisor, 4 Dec)."""
    tearDown = test_m8.Freeze.tearDown
    git = test_m8.Freeze.git
    head = test_m8.Freeze.head
    build = test_m8.Freeze.build
    check = LocalFreeze.check
    setUp = local_setup

    def test_the_freeze_records_the_gateways_own_identity_and_every_file_it_reads(self):
        freeze = self.build(local=local_measurement())
        recorded = freeze["gateway_identity"]
        self.assertEqual(freeze_v2.gateway_own_identity(self.tools), recorded["code_sha256"])
        self.assertEqual("local_mode.code_identity", recorded["rule"])
        self.assertEqual(["gateway.py", "local_mode.py", "resources/document-summary-prompt.txt",
                          "resources/document-summary-schema.json", "resources/chart-update-prompt.txt",
                          "resources/chart-update-schema.json", "resources/nhs-generation-fixtures.json"],
                         list(recorded["files"]))
        self.assertEqual({"sha256": common.sha("prompt\n"), "bytes": 7},
                         recorded["files"]["resources/document-summary-prompt.txt"])
        self.assertEqual([], self.check(freeze))
        self.assertEqual([], self.check(freeze, self.identity, "candidate"))
        self.assertIn("gateway_identity", self.build())  # a hosted freeze of a tree with the clinic gateway records it too

    def test_a_freeze_whose_rule_is_not_the_gateways_own_is_refused(self):
        # The gateway hashes each content length in 4 bytes, not the 8 the freeze's rule uses: the values differ.
        add_clinic_gateway(self, FAKE_LOCAL_MODE.replace('len(content).to_bytes(8, "big")', 'len(content).to_bytes(4, "big")'))
        with self.assertRaisesRegex(ValueError, "differs from the freeze's rule"):
            self.build(local=local_measurement())

    def test_the_local_route_cannot_be_frozen_without_the_clinic_gateway(self):
        (self.tools / "local_mode.py").unlink()
        self.git("add", "-A")
        self.git("-c", "user.name=T", "-c", "user.email=t@example.test", "commit", "-q", "-m", "no clinic gateway")
        with self.assertRaisesRegex(ValueError, "no local_mode.py"):
            self.build(local=local_measurement())
        hosted = self.build()
        self.assertNotIn("gateway_identity", hosted)
        self.assertIn("the freeze records no gateway code identity", self.check(hosted, code="local"))

    def test_check_names_each_moved_gateway_file_and_a_wrong_health_value(self):
        freeze = self.build(local=local_measurement())
        value = freeze["gateway_identity"]["code_sha256"]
        self.assertEqual([], self.check(freeze) + freeze_v2.check(
            freeze, self.tools, self.heads, LOCAL_ID, self.v1, self.text, config_reader=self.reader, code="local",
            asset=ASSET, health_code_sha256=value))
        self.assertIn("the AI machine's /health code_sha256 is not the frozen gateway's", freeze_v2.check(
            freeze, self.tools, self.heads, LOCAL_ID, self.v1, self.text, config_reader=self.reader, code="local",
            asset=ASSET, health_code_sha256="0" * 64))
        (self.tools / "gateway.py").write_text("print('moved')\n", encoding="utf-8")
        (self.tools / "gateway-config.json").write_text("{}\n", encoding="utf-8")  # a private config left in the folder
        (self.root / freeze_v2.RESOURCES_RELATIVE / "chart-update-schema.json").unlink()
        problems = self.check(freeze)
        self.assertIn("gateway gateway.py: changed", problems)
        self.assertIn("gateway gateway-config.json: added since the freeze (any .py, .txt or .json file in the folder counts)",
                      problems)
        self.assertIn("gateway resources/chart-update-schema.json: missing", problems)

    def test_the_gateway_command_checks_a_copy_without_git_and_prints_the_pilots_value(self):
        freeze = self.build(local=local_measurement())
        value = freeze["gateway_identity"]["code_sha256"]
        frozen_file = self.root / "freeze.json"
        frozen_file.write_text(json.dumps(freeze), encoding="utf-8")
        copy = Path(self.temp.name) / "ai-machine"
        __import__("shutil").copytree(self.tools, copy / "tools/ai-clinical-summary-draft")
        __import__("shutil").copytree(self.root / freeze_v2.RESOURCES_RELATIVE, copy / freeze_v2.RESOURCES_RELATIVE)
        gateway_dir = copy / "tools/ai-clinical-summary-draft"
        self.assertFalse((copy / ".git").exists())
        out = io.StringIO()
        with redirect_stdout(out):
            self.assertEqual(0, freeze_v2.main(["gateway", "--freeze", str(frozen_file), "--gateway-dir", str(gateway_dir),
                                                "--health-code-sha256", value]))
        self.assertEqual(f"GATEWAY FROZEN: clinic.gateway_code_sha256={value}\n", out.getvalue())
        (gateway_dir / "local_mode.py").write_text(FAKE_LOCAL_MODE + "\n# edited on the machine\n", encoding="utf-8")
        out = io.StringIO()
        with redirect_stdout(out):
            self.assertEqual(1, freeze_v2.main(["gateway", "--freeze", str(frozen_file), "--gateway-dir", str(gateway_dir)]))
        self.assertIn("gateway local_mode.py: changed", out.getvalue())
        self.assertIn("this is not the frozen gateway", out.getvalue())

    @unittest.skipUnless((common.REPO / freeze_v2.DRAFT_RELATIVE / "local_mode.py").is_file(),
                         "this checkout has no clinic gateway (L1); it runs on the local-route candidate")
    def test_the_rule_is_the_real_clinic_gateways(self):
        real = common.REPO / freeze_v2.DRAFT_RELATIVE
        self.assertEqual(freeze_v2.gateway_own_identity(real), freeze_v2.gateway_identity(real)["code_sha256"])


class PilotPrescreenSettings(unittest.TestCase):
    """The pilot's pre-screen and its fence, pinned by the freeze and compared with the AI machine's /health (agent 3's point,
    4 Dec: `prescreen_fence` was in neither, so whichever way it is decided it was not held)."""
    tearDown = test_m8.Freeze.tearDown
    git = test_m8.Freeze.git
    head = test_m8.Freeze.head
    build = test_m8.Freeze.build
    check = LocalFreeze.check
    setUp = local_setup

    def health(self, freeze, **over):
        """The /health report of the frozen gateway serving the frozen model (L1's fields), with `over` changed."""
        report = {"service": "carlos-clinic-ai-gateway", "mode": "local", "model": "qwen3.5:35b", "digest": DIGEST,
                  "prescreen": True, "prescreen_fence": False, "real_text_permitted": True,
                  "code_sha256": freeze["gateway_identity"]["code_sha256"]}
        report.update(over)
        return {k: v for k, v in report.items() if v is not ...}

    def check_health(self, freeze, health):
        return freeze_v2.check(freeze, self.tools, self.heads, LOCAL_ID, self.v1, self.text, config_reader=self.reader,
                               code="local", asset=ASSET, health=health)

    def test_the_freeze_pins_the_measured_settings_and_check_holds_health_to_them(self):
        freeze = self.build(local=local_measurement())
        self.assertEqual({"prescreen": True, "prescreen_fence": False}, freeze_v2.pilot_gateway_settings(freeze))
        self.assertEqual([], self.check_health(freeze, self.health(freeze)))
        self.assertEqual(["the AI machine's /health prescreen_fence is True, the freeze measured False"],
                         self.check_health(freeze, self.health(freeze, prescreen_fence=True)))
        self.assertEqual(["the AI machine's /health prescreen is False, the freeze measured True"],
                         self.check_health(freeze, self.health(freeze, prescreen=False)))
        self.assertEqual(["the AI machine's /health does not report prescreen_fence (a gateway older than #6510 with it)"],
                         self.check_health(freeze, self.health(freeze, prescreen_fence=...)))
        self.assertEqual(["the AI machine's /health prescreen_fence is 0, the freeze measured False"],
                         self.check_health(freeze, self.health(freeze, prescreen_fence=0)))  # not a JSON false
        self.assertEqual(["the AI machine's /health code_sha256 is not the frozen gateway's"],
                         self.check_health(freeze, self.health(freeze, code_sha256="0" * 64)))
        self.assertEqual(["the AI machine's /health model or digest is not the frozen local model"],
                         self.check_health(freeze, self.health(freeze, digest=OTHER_DIGEST)))
        self.assertEqual(["the /health report is not a JSON object"], freeze_v2.health_problems(freeze, ["not", "a", "dict"]))

    def test_a_fence_measured_on_is_held_on(self):
        self.private["prescreen_fence"] = True
        freeze = self.build(local=local_measurement())
        self.assertEqual({"prescreen": True, "prescreen_fence": True}, freeze_v2.pilot_gateway_settings(freeze))
        self.assertEqual([], self.check_health(freeze, self.health(freeze, prescreen_fence=True)))
        self.assertEqual(["the AI machine's /health prescreen_fence is False, the freeze measured True"],
                         self.check_health(freeze, self.health(freeze)))

    def test_a_local_freeze_without_both_settings_is_refused(self):
        for wrong in ({"prescreen": False}, {"prescreen_fence": "false"}, {"prescreen_fence": None}):
            with self.subTest(wrong=wrong):
                self.private.update(PILOT_PRESCREEN, **wrong)
                with self.assertRaisesRegex(ValueError, "prescreen_fence set"):
                    self.build(local=local_measurement())
        del self.private["prescreen_fence"]
        with self.assertRaisesRegex(ValueError, "prescreen_fence set"):
            self.build(local=local_measurement())
        self.private.update(prescreen=False, prescreen_fence="unset")
        self.assertNotIn("local_run_config", self.build())  # a hosted freeze is not held to the clinic's /health

    def test_the_gateway_command_compares_a_saved_health_report(self):
        freeze = self.build(local=local_measurement())
        value = freeze["gateway_identity"]["code_sha256"]
        frozen_file, health_file = self.root / "freeze.json", self.root / "health.json"
        frozen_file.write_text(json.dumps(freeze), encoding="utf-8")
        health_file.write_text(json.dumps(self.health(freeze)), encoding="utf-8")
        command = ["gateway", "--freeze", str(frozen_file), "--gateway-dir", str(self.tools), "--health-json", str(health_file)]
        out = io.StringIO()
        with redirect_stdout(out):
            self.assertEqual(0, freeze_v2.main(command))
        self.assertEqual(f"GATEWAY FROZEN: clinic.gateway_code_sha256={value}\n", out.getvalue())
        health_file.write_text(json.dumps(self.health(freeze, prescreen_fence=True)), encoding="utf-8")
        out = io.StringIO()
        with redirect_stdout(out):
            self.assertEqual(1, freeze_v2.main(command))
        self.assertIn("the AI machine's /health prescreen_fence is True, the freeze measured False", out.getvalue())
        self.assertNotIn("GATEWAY FROZEN", out.getvalue())
        health_file.write_text("not json", encoding="utf-8")
        out = io.StringIO()
        with redirect_stdout(out):
            self.assertEqual(1, freeze_v2.main(command))
        self.assertIn("the /health report file is not JSON", out.getvalue())

    def test_check_fails_closed_on_a_missing_or_broken_health_file(self):
        # #6507 review F1: a health file that could not be read was None, and check() then skipped the comparison.
        freeze = self.build(local=local_measurement())
        broken = self.root / "broken.json"
        broken.write_text("not json", encoding="utf-8")
        listed = self.root / "list.json"
        listed.write_text("[]", encoding="utf-8")
        null = self.root / "null.json"
        null.write_text("null", encoding="utf-8")   # parses to None, the value check() reads as "not given"
        cases = {self.root / "missing.json": "the /health report file is missing or cannot be read",
                 broken: "the /health report file is not JSON", listed: "the /health report is not a JSON object",
                 null: "the /health report is not a JSON object"}
        for path, problem in cases.items():
            with self.subTest(file=path.name):
                health = freeze_v2._health(path)
                self.assertIsNotNone(health)
                self.assertEqual([problem], self.check_health(freeze, health))

    def test_the_check_command_passes_an_unreadable_health_file_on_to_the_comparison(self):
        frozen_file = self.root / "freeze.json"
        frozen_file.write_text('{"candidate": {}}', encoding="utf-8")
        (self.root / "broken.json").write_text("{", encoding="utf-8")
        (self.root / "null.json").write_text("null", encoding="utf-8")
        for name in ("missing.json", "broken.json", "null.json"):
            with self.subTest(file=name), mock.patch.object(freeze_v2, "check", return_value=["stop"]) as fake, \
                    redirect_stdout(io.StringIO()):
                self.assertEqual(1, freeze_v2.main(["check", "--freeze", str(frozen_file), "--model-identity", LOCAL_ID,
                                                    "--health-json", str(self.root / name)]))
                health = fake.call_args.kwargs["health"]
                self.assertIsInstance(health, freeze_v2.UnreadableHealth)
                self.assertTrue(freeze_v2.health_problems({}, health))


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

    def model(self, url="http://127.0.0.1:11434", freeze=None, expected_placement=None):
        return holdout_runner.LocalModel(self.tools, freeze or self.freeze, url, asset=ASSET,
                                         expected_placement=expected_placement)

    def go(self, model, log=None, freeze=None, out=None, number=1, limit=0):
        freeze = freeze or self.freeze
        return holdout_runner.run(freeze, "development", "local", number, out or self.dir / "local.jsonl",
                                  lambda body: holdout_runner.summarize_with_local(self.tools, freeze, body, model),
                                  lambda entry: f"FAKE body {entry['label']}", LOCAL_ID, limit, log, self.lines.append,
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
            # S2: the machine and where the model ran; S1: each call's answer hashed, never the answer itself
            self.assertEqual({"asset_tag": ASSET, "placement": {"size": 24000000000, "size_vram": 24000000000}},
                             record["machine"])
            self.assertEqual([common.sha("A FAKE finding.")], [c["answer_sha256"] for c in record["calls"]])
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

    def test_a_placement_change_or_an_unloaded_model_voids_the_run(self):
        model = self.model()
        self.go(model, limit=1)  # the first document fixes the placement
        self.state["move_after_call"] = {"size": 24000000000, "size_vram": 0}  # a CPU fallback
        with self.assertRaisesRegex(SystemExit, "placement changed\\) after a document: the run is void"):
            self.go(model)
        self.assertEqual(1, len(common.read_jsonl(self.dir / "local.jsonl")))  # nothing recorded for the moved document
        self.state["move_after_call"], self.state["placement"] = None, None
        with self.assertRaisesRegex(SystemExit, "not loaded after a document: the run is void"):
            self.go(self.model(), out=self.dir / "other.jsonl")
        # a held-back run standing for three must run where the development evidence did, from its first document
        self.state["placement"] = {"size": 24000000000, "size_vram": 12000000000}
        with self.assertRaisesRegex(SystemExit, "placement changed"):
            self.go(self.model(expected_placement={"size": 24000000000, "size_vram": 24000000000}),
                    out=self.dir / "third.jsonl")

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
                    ollama_url="http://127.0.0.1:11434", asset=ASSET)
        return SimpleNamespace(**{**base, **over})

    def preflight(self, args, freeze=None, check=None):
        seen = []

        def recording_check(*a, **k):
            seen.append((k.get("code", "candidate"), k.get("asset")))
            return check(*a, **k) if check else []
        text = json.dumps(self.freeze if freeze is None else freeze)
        holdout_runner.preflight(args, text, recording_check, pin=lambda *a: [], baseline_check=lambda *a: [],
                                 baseline_config=lambda *a: [])
        return seen

    def development_runs(self, freeze, second_answer=None, limit=0):
        """Development local runs 1 and 2 of `freeze` (as preflight will hash it), written where preflight looks."""
        sha = common.sha(json.dumps(freeze))
        run_freeze = dict(freeze, _sha256=sha)
        for number in (1, 2):
            if number == 2 and second_answer:
                self.state["answers"] = [second_answer]
            self.go(self.model(freeze=run_freeze), freeze=run_freeze, number=number, limit=limit,
                    out=holdout_runner.derived_out(self.dir, sha, "development", "local", number))
        return sha

    def test_preflight_runs_the_ai_machines_check_with_the_asset_on_every_split(self):
        three = local_freeze(runs_allowed=3)
        self.assertEqual([("local", ASSET)], self.preflight(self.args(), three))
        self.assertEqual([("local", ASSET)], self.preflight(self.args(split="holdout", holdout_confirmed=True), three))
        with self.assertRaisesRegex(SystemExit, "MOVED"):
            self.preflight(self.args(), check=lambda *a, **k: ["#6442 moved"])

    def test_preflight_refuses_what_the_freeze_does_not_allow(self):
        hosted_only = {k: v for k, v in self.freeze.items() if k not in ("local_confirmation", "local_run_config", "ai_machine")}
        with self.assertRaisesRegex(SystemExit, "records no local model"):
            self.preflight(self.args(), hosted_only)
        with self.assertRaisesRegex(SystemExit, "needs --ollama-url"):
            self.preflight(self.args(ollama_url=None))
        with self.assertRaisesRegex(SystemExit, "allows 1 holdout local run"):
            self.preflight(self.args(run=2, split="holdout", holdout_confirmed=True))
        # development local runs never gate: runs 2 and 3 are allowed whatever the freeze allows on the held-back split
        self.preflight(self.args(run=2))
        self.preflight(self.args(run=3))
        three = local_freeze(runs_allowed=3)
        self.preflight(self.args(run=3, split="holdout", holdout_confirmed=True), three)
        for over in (dict(code="candidate", asset=None), dict(code="candidate", ollama_url=None)):
            with self.subTest(over=over), self.assertRaisesRegex(SystemExit, "for --code local only"):
                self.preflight(self.args(**over))

    # ---- agent 3's S1: one held-back run stands for three only on two identical development runs of the freeze ----

    def test_one_held_back_run_needs_two_identical_development_runs_first(self):
        holdout = dict(split="holdout", holdout_confirmed=True)
        with self.assertRaisesRegex(SystemExit, "first run development local runs 1 and 2 .* missing\\); nothing was sent"):
            self.preflight(self.args(**holdout))
        self.development_runs(self.freeze)
        args = self.args(**holdout)
        self.preflight(args)
        self.assertEqual((3, {"size": 24000000000, "size_vram": 24000000000}),
                         (len(args.evidence["notes"]), args.evidence["placement"]))

    def test_the_held_back_run_must_run_where_the_evidence_did_from_its_first_document(self):
        self.development_runs(self.freeze)
        args = self.args(split="holdout", holdout_confirmed=True)
        self.preflight(args)
        model = holdout_runner.local_model_for(args, self.tools, self.freeze)
        self.assertEqual((ASSET, args.evidence["placement"]), (model.asset, model.placement))
        self.state["placement"] = {"size": 24000000000, "size_vram": 0}  # the held-back run fell back to the CPU
        with self.assertRaisesRegex(SystemExit, "placement changed"):
            self.go(model, out=self.dir / "held-back.jsonl")
        # without evidence (three runs allowed) the first document fixes the placement
        self.assertIsNone(holdout_runner.local_model_for(self.args(), self.tools, self.freeze).placement)

    def test_the_warm_up_reads_the_placement_before_any_held_back_note(self):
        self.development_runs(self.freeze)
        args = self.args(split="holdout", holdout_confirmed=True)
        self.preflight(args)
        text = lambda entry: f"FAKE body {entry['label']}"  # noqa: E731
        calls = self.state["calls"]
        placement = holdout_runner.warm_up_where(self.tools, self.freeze,
                                                 holdout_runner.local_model_for(args, self.tools, self.freeze), text)
        self.assertEqual((args.evidence["placement"], calls + 1), (placement, self.state["calls"]))
        self.state["placement"] = {"size": 24000000000, "size_vram": 0}
        with self.assertRaisesRegex(SystemExit, "placement changed"):
            holdout_runner.warm_up_where(self.tools, self.freeze,
                                         holdout_runner.local_model_for(args, self.tools, self.freeze), text)
        with self.assertRaisesRegex(SystemExit, "warm-up development note no longer matches"):
            holdout_runner.warm_up_where(self.tools, self.freeze,
                                         holdout_runner.local_model_for(args, self.tools, self.freeze), lambda e: "edited")
        # main's path: local_model_for with the document text warms up before returning (before the ledger start) ...
        with self.assertRaisesRegex(SystemExit, "placement changed"):
            holdout_runner.local_model_for(args, self.tools, self.freeze, text)
        # ... and only for a run standing on the evidence: without it, no note is sent before the run
        calls = self.state["calls"]
        holdout_runner.local_model_for(self.args(), self.tools, self.freeze, text)
        self.assertEqual(calls, self.state["calls"])

    def test_main_checks_the_placement_before_the_ledger_start_of_a_run_standing_for_three(self):
        import ledger  # noqa: PLC0415
        from unittest import mock  # noqa: PLC0415
        self.development_runs(self.freeze)
        evidence_args = self.args(split="holdout", holdout_confirmed=True)
        self.preflight(evidence_args)
        freeze = dict(self.freeze, _sha256=common.sha(json.dumps(self.freeze)))

        def fake_preflight(args, text):
            args.out, args.evidence = self.dir / "held-back.jsonl", evidence_args.evidence
            return freeze
        self.state["placement"] = {"size": 24000000000, "size_vram": 0}  # not where the evidence ran
        (self.dir / "freeze.json").write_text("{}", encoding="utf-8")
        with mock.patch.object(holdout_runner, "preflight", fake_preflight), \
                mock.patch.object(holdout_runner.freeze_v2, "default_document_text",
                                  lambda entry: f"FAKE body {entry['label']}"), \
                self.assertRaisesRegex(SystemExit, "placement changed"):
            holdout_runner.main(["--freeze", str(self.dir / "freeze.json"), "--split", "holdout", "--holdout-confirmed",
                                 "--code", "local", "--run", "1", "--asset", ASSET, "--out-dir", str(self.dir),
                                 "--model-identity", LOCAL_ID, "--candidate-tools", str(self.tools),
                                 "--ollama-url", "http://127.0.0.1:11434", "--runs-log", str(self.dir / "runs.log")])
        self.assertFalse(ledger.path_for_sha(freeze["_sha256"]).exists())  # no start written: the run is not spent
        self.assertFalse((self.dir / "held-back.jsonl").exists())
        self.assertEqual("", (self.dir / "runs.log").read_text(encoding="utf-8"))  # checked at the start, no line written

    def test_a_run_log_that_cannot_be_written_is_refused_before_anything_is_read_or_sent(self):
        # Supervisor, 4 Dec: the line is appended only after the run, so an unwritable log is refused at the start rather
        # than letting a run complete and die unlogged (for example /root/supervisor missing on the clinic AI machine).
        from unittest import mock  # noqa: PLC0415
        read = []
        command = ["--freeze", str(self.dir / "freeze.json"), "--split", "development", "--code", "local", "--run", "1",
                   "--asset", ASSET, "--out-dir", str(self.dir), "--model-identity", LOCAL_ID,
                   "--candidate-tools", str(self.tools), "--ollama-url", "http://127.0.0.1:11434"]
        calls = self.state["calls"]
        for log, refusal in ((self.dir / "no-such-folder" / "runs.log", "does not exist"),
                             (self.dir, "cannot be opened for append")):
            with self.subTest(log=log.name), mock.patch.object(holdout_runner, "preflight",
                                                                lambda args, text: read.append(args)), \
                    self.assertRaisesRegex(SystemExit, f"--runs-log: .*{refusal}.*nothing was read or sent"):
                holdout_runner.main(command + ["--runs-log", str(log)])
        self.assertEqual(([], calls), (read, self.state["calls"]))  # the freeze was not read, the model not called
        self.assertFalse((self.dir / "no-such-folder").exists())
        self.assertEqual([], list(self.dir.glob("*.jsonl")))

    def test_main_logs_only_to_the_runs_log_it_is_given(self):
        # Supervisor, 4 Dec: three FAKE local runs landed in /root/supervisor/carlos-ai-runs.log on 3 Dec, from a mutation
        # run of the test above (a mutant that skipped the placement check let main run and log to the default path).
        from unittest import mock  # noqa: PLC0415
        real = test_m8.REAL_RUNS_LOG
        before = real.stat().st_size if real.exists() else None
        log = self.dir / "runs.log"

        def fake_preflight(args, text):
            args.out, args.evidence = self.dir / "development.jsonl", None
            return self.freeze
        (self.dir / "freeze.json").write_text("{}", encoding="utf-8")
        command = ["--freeze", str(self.dir / "freeze.json"), "--split", "development", "--code", "local", "--run", "1",
                   "--asset", ASSET, "--out-dir", str(self.dir), "--model-identity", LOCAL_ID,
                   "--candidate-tools", str(self.tools), "--ollama-url", "http://127.0.0.1:11434"]
        calls = self.state["calls"]
        with mock.patch.object(holdout_runner, "preflight", fake_preflight), \
                mock.patch.object(holdout_runner.freeze_v2, "default_document_text",
                                  lambda entry: f"FAKE body {entry['label']}"), redirect_stdout(io.StringIO()):
            with mock.patch("sys.stderr", io.StringIO()), self.assertRaises(SystemExit) as refused:
                holdout_runner.main(command)  # no --runs-log: refused before anything is read or sent
            self.assertEqual((2, calls), (refused.exception.code, self.state["calls"]))
            self.assertEqual(0, holdout_runner.main(command + ["--runs-log", str(log)]))
        lines = log.read_text(encoding="utf-8").splitlines()
        self.assertEqual(1, len(lines))
        self.assertIn(" m8-local-run1 ", lines[0])
        self.assertFalse(common.RUNS_LOG.exists())  # nor the module guard's stand-in for the default
        self.assertNotEqual(real, common.RUNS_LOG)
        self.assertEqual(before, real.stat().st_size if real.exists() else None)  # the real run log is untouched

    def test_development_runs_that_differ_refuse_the_one_held_back_run(self):
        self.development_runs(self.freeze, second_answer="Another FAKE finding.")
        with self.assertRaisesRegex(SystemExit, "answered a note differently.*nothing was sent"):
            self.preflight(self.args(split="holdout", holdout_confirmed=True))

    def test_the_held_back_local_run_is_a_run_of_its_own_in_the_ledger(self):
        import ledger  # noqa: PLC0415
        self.freeze = local_freeze(runs_allowed=3)
        args = self.args(split="holdout", holdout_confirmed=True)
        self.preflight(args)
        self.assertTrue(args.out.name.endswith("-holdout-local-run1.jsonl"))
        sha = common.sha(json.dumps(self.freeze))
        ledger.start(ledger.path_for_sha(sha), {"freeze_sha256": sha, "split": "holdout", "code": "local", "run": 1},
                     args.out.name)
        with self.assertRaisesRegex(SystemExit, "ledger already holds"):
            self.preflight(self.args(split="holdout", holdout_confirmed=True))
        # the hosted candidate's run 1 is another run
        self.preflight(self.args(split="holdout", holdout_confirmed=True, code="candidate", ollama_url=None, asset=None,
                                 model_identity=test_m8.IDENTITY))

    def test_the_cli_offers_local_and_refuses_it_without_a_local_freeze(self):
        freeze_path = self.dir / "freeze.json"
        freeze_path.write_text(json.dumps({"candidate": {"pr_heads": {}}}), encoding="utf-8")
        with self.assertRaisesRegex(SystemExit, "records no local model"):
            holdout_runner.main(["--freeze", str(freeze_path), "--split", "development", "--code", "local", "--run", "1",
                                 "--out-dir", str(self.dir), "--model-identity", LOCAL_ID,
                                 "--ollama-url", "http://127.0.0.1:11434", "--runs-log", str(self.dir / "runs.log")])


class LocalGate(unittest.TestCase):
    """tolerance.py --local L1 [L2 L3] --gate local: the local run(s) gate; the hosted candidate is reported, not gating."""

    def freeze(self, runs_allowed=1, gate="local"):
        freeze = test_m8.frozen()
        freeze.update(freeze_v2.local_sections(local_measurement(runs_allowed=runs_allowed),
                                               {"fields": {"model": "fake/model", "request_bytes": 50000}}))
        freeze["policy"] = {"gate": gate}
        return freeze

    def local_run(self, freeze, number=1, refused=(), sha=test_m8.FREEZE_SHA, **over):
        return local_records(freeze, number, refused, sha, **over)

    def report(self, freeze, local_runs, hosted=None, evidence="default"):
        if evidence == "default":
            one = freeze["local_confirmation"]["runs_allowed"] == 1
            evidence = [self.local_run(freeze, 1), self.local_run(freeze, 2)] if one else None
        return tolerance.compare_local(test_m8.three("baseline"), local_runs, "development", freeze=freeze,
                                       freeze_sha=test_m8.FREEZE_SHA,
                                       hosted_candidate_runs=test_m8.three("candidate") if hosted is None else hosted,
                                       determinism_runs=evidence)

    def rule(self, report, prefix):
        return next(r for r in report["rules"] if r["rule"].startswith(prefix))

    def test_one_local_run_gates_and_stands_for_three(self):
        freeze = self.freeze()
        report = self.report(freeze, [self.local_run(freeze)])
        for prefix in ("4a", "4b", "5", "6"):
            self.assertEqual("PASS", self.rule(report, prefix)["status"], prefix)
        self.assertEqual("PENDING", report["overall"])  # rules 1-3 need the sheet and the facts
        self.assertEqual({"side": "local", "local_runs": 1, "one_run_stands_for_three": True, "identity": LOCAL_ID,
                          "ai_machine_asset_tag": "CLINIC-AI-0001",
                          "determinism": {"development_notes_identical": len(test_m8.LABELS), "placement": PLACEMENT,
                                          "statement": "two development runs of this freeze through the whole local "
                                                       "pipeline were identical"}}, report["gate"])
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

    def test_one_local_run_gates_only_with_matching_development_evidence(self):
        freeze = self.freeze()
        with self.assertRaisesRegex(ValueError, "only with development local runs 1 and 2"):
            self.report(freeze, [self.local_run(freeze)], evidence=None)
        moved = {"size": PLACEMENT["size"], "size_vram": 0}
        with self.assertRaisesRegex(ValueError, "did not run the model where the development evidence did"):
            self.report(freeze, [self.local_run(freeze, machine={"asset_tag": ASSET, "placement": moved})])
        with self.assertRaisesRegex(ValueError, "not every record was made on the frozen AI machine"):
            self.report(freeze, [self.local_run(freeze, machine={"asset_tag": "CLINIC-AI-0002", "placement": PLACEMENT})])
        three = self.freeze(runs_allowed=3)
        with self.assertRaisesRegex(ValueError, "goes with one local run only"):
            self.report(three, [self.local_run(three, n) for n in (1, 2, 3)],
                        evidence=[self.local_run(three, 1), self.local_run(three, 2)])
        # S2 also for three runs: every run on the frozen machine, in one placement within the run
        records = self.local_run(three, 3)
        records[1] = dict(records[1], machine={"asset_tag": ASSET, "placement": moved})
        with self.assertRaisesRegex(ValueError, "placement changed during the run"):
            self.report(three, [self.local_run(three, 1), self.local_run(three, 2), records])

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
            base = [write(f"b{n}.jsonl", test_m8.provenance("baseline", n, "holdout", freeze_sha256=sha)) for n in (1, 2, 3)]
            cand = [write(f"c{n}.jsonl", test_m8.provenance("candidate", n, "holdout", freeze_sha256=sha)) for n in (1, 2, 3)]
            local = [write("l1.jsonl", self.local_run(freeze, sha=sha, split="holdout"))]
            evidence = [write(f"d{n}.jsonl", self.local_run(freeze, n, sha=sha)) for n in (1, 2)]
            common_args = ["--freeze", str(freeze_path), "--split", "holdout", "--baseline", *base, "--candidate", *cand]
            out = io.StringIO()
            with redirect_stdout(out):
                self.assertEqual(0, tolerance.main([*common_args, "--local", *local, "--gate", "local",
                                                    "--local-determinism", *evidence, "--out", str(folder / "report.json")]))
                self.assertEqual(2, tolerance.main(common_args))                       # the freeze names the local gate
                self.assertEqual(2, tolerance.main([*common_args, "--local", *local]))  # --local without --gate local
                self.assertEqual(2, tolerance.main([*common_args, "--local", *local, "--gate", "local"]))  # no evidence
                self.assertEqual(2, tolerance.main([*common_args, "--local", *local, "--gate", "local",
                                                    "--local-determinism", evidence[0], evidence[0]]))  # one file twice
            printed = out.getvalue()
            self.assertIn("NOT gating", printed)
            self.assertIn("the freeze names the local run as the gate", printed)
            self.assertIn("only with development local runs 1 and 2", printed)
            self.assertIn("not all different files", printed)
            written = json.loads((folder / "report.json").read_text(encoding="utf-8"))
            self.assertNotIn("FAKE-note", json.dumps(written))  # no label leaves the tool, the hosted comparison's included


class LocalEvidence(unittest.TestCase):
    """local_evidence.verify_development_runs: two development local runs of the freeze, identical through the pipeline."""

    def setUp(self):
        self.freeze = LocalGate.freeze(self)

    def runs(self, **second):
        return [local_records(self.freeze, 1), local_records(self.freeze, 2, **second)]

    def verify(self, runs):
        return local_evidence.verify_development_runs(runs, self.freeze, test_m8.FREEZE_SHA)

    def test_identical_runs_on_the_frozen_machine_are_the_evidence(self):
        evidence = self.verify(self.runs())
        self.assertEqual((len(test_m8.LABELS), ASSET, PLACEMENT),
                         (len(evidence["notes"]), evidence["asset_tag"], evidence["placement"]))
        # a development run may stop after a few notes (--limit), at least three of them
        self.assertEqual(3, len(self.verify([r[:3] for r in self.runs()])["notes"]))

    def test_anything_short_of_identical_on_one_machine_and_placement_is_refused(self):
        other_place = {"size": PLACEMENT["size"], "size_vram": 1}
        first = local_records(self.freeze, 1)
        for runs, reason in (
                (self.runs(answer_sha256="b" * 64), "answered a note differently"),
                (self.runs(calls=[{"model": "qwen3.5:35b", "provider": "ollama-local", "answer_sha256": "d" * 64}]),
                 "answered a note differently"),
                (self.runs(calls=[{"model": "qwen3.5:35b", "provider": "ollama-local"}]), "hash each model call"),
                (self.runs(machine={"asset_tag": ASSET, "placement": other_place}), "not run the model in the same placement"),
                (self.runs(machine={"asset_tag": "CLINIC-AI-0002", "placement": PLACEMENT}), "frozen AI machine"),
                (self.runs(machine={"asset_tag": ASSET}), "do not show where the model ran"),
                (self.runs(refused=[test_m8.LABELS[2]]), "not accepted in both"),
                ([first[:2], local_records(self.freeze, 2)[:2]], "fewer than 3 different notes"),
                ([first, local_records(self.freeze, 2)[:4]], "did not answer the same notes"),
                ([first[1:4], local_records(self.freeze, 2)[1:4][::-1]], "in the freeze's order"),
                ([first, local_records(self.freeze, 1)], "do not all say run 2"),
                ([first, local_records(self.freeze, 2, split="holdout")], "split development"),
                ([first, local_records(self.freeze, 2, sha="e" * 64)], "freeze_sha256"),
                ([first], "two development local runs")):
            with self.subTest(reason=reason), self.assertRaisesRegex(ValueError, reason):
                self.verify(runs)
        mixed = local_records(self.freeze, 2)
        mixed[3] = dict(mixed[3], machine={"asset_tag": ASSET, "placement": other_place})
        with self.assertRaisesRegex(ValueError, "placement changed during the run"):
            self.verify([first, mixed])


LOCAL_DOC = test_m8.LABELS[0]


if __name__ == "__main__":
    unittest.main()
