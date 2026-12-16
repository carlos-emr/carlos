#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later.
"""Offline: recompute everything FIXTURE-FREEZE.json froze and fail if any of it changed.

A changed document, prompt, schema, scorer or runner is a NEW candidate with a new version file, never an edit of
v1. Needs no network, no model and no credential.
"""
import json
import sys
import unittest
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))

import build_freeze as bf  # noqa: E402

FREEZE = json.loads((HERE / "FIXTURE-FREEZE.json").read_text(encoding="utf-8"))


def drift(digests, frozen_key, recorded_key):
    """The names whose digest matches neither their v1 hash (under FREEZE["sha256"]) nor their own recorded later hash.

    v1's hashes stay the record of source_commit. FREEZE[recorded_key]["sha256"] names what changed after the freeze
    and the hash that change left; a name may match either, a name it does not list only v1. frozen_key is the group
    of files under FREEZE["sha256"], or None for the prompts, whose v1 hashes sit directly under it.
    """
    frozen = FREEZE["sha256"] if frozen_key is None else FREEZE["sha256"][frozen_key]
    recorded = FREEZE[recorded_key]["sha256"]
    return sorted(name for name, digest in digests.items()
                  if digest != frozen.get(name) and digest != recorded.get(name))


RECORDS = (("java_carried", "java"), ("draft_tools_changed", "draft_tools"), ("prompts_changed", None))


class FrozenFixtures(unittest.TestCase):
    def test_documents_are_unchanged(self):
        notes, _ = bf.agent.committed_notes()
        for key in ("development_documents", "holdout_documents"):
            for entry in FREEZE["sha256"][key]:
                body = [b for f, _, b in notes if f == entry["fixture"]][entry["note_index"]]
                self.assertEqual(bf.sha(body), entry["document_sha256"], entry["label"])

    def test_holdout_is_disjoint_and_follows_its_rule(self):
        development = {e["fixture"] + str(e["note_index"]) for e in FREEZE["sha256"]["development_documents"]}
        holdout = FREEZE["sha256"]["holdout_documents"]
        self.assertFalse(development & {e["fixture"] + str(e["note_index"]) for e in holdout})
        self.assertFalse({e["fixture"] for e in holdout} & {e["fixture"] for e in FREEZE["sha256"]["development_documents"]})
        self.assertEqual(bf.sha(FREEZE["policy"]["holdout_rule"]), FREEZE["policy"]["holdout_rule_sha256"])
        notes, _ = bf.agent.committed_notes()
        for entry in holdout:
            lengths = [len(b) for f, _, b in notes if f == entry["fixture"]]
            self.assertEqual(entry["characters"], max(lengths), entry["label"])
            self.assertEqual(entry["note_index"], lengths.index(max(lengths)), entry["label"])

    def test_prompts_schema_and_files_are_unchanged(self):
        h = FREEZE["sha256"]
        self.assertEqual(bf.sha(bf.document.PROMPT), h["prompt_document_summary"])
        self.assertEqual(bf.sha(bf.distill.CONTEXT_PROMPT), h["prompt_context"])
        self.assertEqual(drift({"prompt_review": bf.sha(bf.distill.REVIEW_PROMPT)}, None, "prompts_changed"), [])
        self.assertEqual(bf.sha(json.dumps(bf.document.SCHEMA, sort_keys=True)), h["schema_document_summary"])
        self.assertEqual(bf.file_sha(bf.RESOURCES / "document-summary-prompt.txt"), h["resource_prompt_file"])
        self.assertEqual(bf.file_sha(bf.RESOURCES / "document-summary-schema.json"), h["resource_schema_file"])
        self.assertEqual(drift({name: bf.file_sha(bf.JAVA / name) for name in h["java"]}, "java", "java_carried"), [])
        self.assertEqual(drift({name: bf.file_sha(bf.DRAFT / name) for name in h["draft_tools"]},
                               "draft_tools", "draft_tools_changed"), [])
        for name, digest in h["runner"].items():
            self.assertEqual(bf.file_sha(HERE / name), digest, name)
        for name, digest in h["scorer"].items():
            self.assertEqual(bf.file_sha(HERE / "scorer" / name), digest, name)

    def test_records_only_restate_frozen_names_with_new_hashes(self):
        for recorded_key, frozen_key in RECORDS:
            record = FREEZE[recorded_key]
            frozen = FREEZE["sha256"] if frozen_key is None else FREEZE["sha256"][frozen_key]
            self.assertTrue(record["commits"], recorded_key)
            self.assertTrue(set(record["sha256"]) <= set(frozen), recorded_key)
            for name, digest in record["sha256"].items():
                self.assertNotEqual(digest, frozen[name], name)

    def test_a_hash_that_is_neither_frozen_nor_recorded_is_drift(self):
        for recorded_key, frozen_key in RECORDS:
            frozen = FREEZE["sha256"] if frozen_key is None else FREEZE["sha256"][frozen_key]
            recorded = FREEZE[recorded_key]["sha256"]
            name = sorted(recorded)[0]
            self.assertEqual(drift({name: frozen[name]}, frozen_key, recorded_key), [])
            self.assertEqual(drift({name: recorded[name]}, frozen_key, recorded_key), [])
            self.assertEqual(drift({name: "0" * 64}, frozen_key, recorded_key), [name])
            # A recorded hash belongs to its own name: it is drift for any other.
            other = next((n for n in sorted(recorded) if n != name), None)
            if other:
                self.assertEqual(drift({other: recorded[name]}, frozen_key, recorded_key), [other])

    def test_chart_cases_are_unchanged(self):
        for name, entry in FREEZE["sha256"]["chart_cases"].items():
            self.assertEqual(bf.file_sha(bf.CHART_CASES_DIR / f"{name}.json"), entry["case_sha256"], name)
            self.assertEqual(entry["split"], "holdout" if name.startswith("holdout-") else "development")

    def test_the_freeze_holds_no_credential(self):
        self.assertNotIn("sk-or", (HERE / "FIXTURE-FREEZE.json").read_text(encoding="utf-8"))
        self.assertTrue(FREEZE["synthetic_only"])


if __name__ == "__main__":
    unittest.main()
