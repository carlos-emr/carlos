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


def java_drift(digests):
    """The summary Java files whose digest is neither the frozen v1 hash nor that file's own carried hash.

    v1's "java" hashes stay the record of source_commit. "java_carried" names the pilot fixes carried into this
    branch after the freeze and the hash each one left; a file may match either, a file it does not name only v1.
    """
    return drift(digests, "java", "java_carried")


def draft_tools_drift(digests):
    """The draft tools whose digest is neither the frozen v1 hash nor that file's own hash in "draft_tools_changed".

    v1's "draft_tools" hashes stay the record of source_commit; "draft_tools_changed" names this branch's later change
    to one of them and the hash it left. As for the Java files, a file it does not name may match only v1.
    """
    return drift(digests, "draft_tools", "draft_tools_changed")


def drift(digests, frozen_key, recorded_key):
    """The names whose digest matches neither FREEZE["sha256"][frozen_key] nor FREEZE[recorded_key]["sha256"]."""
    recorded = FREEZE.get(recorded_key, {}).get("sha256", {})
    return sorted(
        name for name, digest in digests.items()
        if digest != FREEZE["sha256"][frozen_key].get(name) and digest != recorded.get(name)
    )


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
        self.assertEqual(bf.sha(bf.distill.REVIEW_PROMPT), h["prompt_review"])
        self.assertEqual(bf.sha(json.dumps(bf.document.SCHEMA, sort_keys=True)), h["schema_document_summary"])
        self.assertEqual(bf.file_sha(bf.RESOURCES / "document-summary-prompt.txt"), h["resource_prompt_file"])
        self.assertEqual(bf.file_sha(bf.RESOURCES / "document-summary-schema.json"), h["resource_schema_file"])
        self.assertEqual(java_drift({name: bf.file_sha(bf.JAVA / name) for name in h["java"]}), [])
        self.assertEqual(draft_tools_drift({name: bf.file_sha(bf.DRAFT / name) for name in h["draft_tools"]}), [])
        for name, digest in h["runner"].items():
            self.assertEqual(bf.file_sha(HERE / name), digest, name)
        for name, digest in h["scorer"].items():
            self.assertEqual(bf.file_sha(HERE / "scorer" / name), digest, name)

    def test_carried_java_only_restates_frozen_files(self):
        carried = FREEZE["java_carried"]
        self.assertTrue(carried["commits"])
        self.assertTrue(set(carried["sha256"]) <= set(FREEZE["sha256"]["java"]))
        for name, digest in carried["sha256"].items():
            self.assertNotEqual(digest, FREEZE["sha256"]["java"][name], name)

    def test_java_matching_neither_hash_is_drift(self):
        frozen = dict(FREEZE["sha256"]["java"])
        carried = FREEZE["java_carried"]["sha256"]
        self.assertEqual(java_drift(frozen), [])
        self.assertEqual(java_drift({**frozen, **carried}), [])
        name = sorted(carried)[0]
        self.assertEqual(java_drift({**frozen, name: "0" * 64}), [name])
        unnamed = sorted(set(frozen) - set(carried))[0]
        self.assertEqual(java_drift({**frozen, unnamed: "0" * 64}), [unnamed])
        # A carried hash belongs to its own file: it is drift for any other.
        other = sorted(carried)[1]
        self.assertEqual(java_drift({**frozen, other: carried[name]}), [other])

    def test_changed_draft_tools_only_restate_frozen_files(self):
        changed = FREEZE["draft_tools_changed"]
        self.assertTrue(changed["commits"])
        self.assertTrue(set(changed["sha256"]) <= set(FREEZE["sha256"]["draft_tools"]))
        for name, digest in changed["sha256"].items():
            self.assertNotEqual(digest, FREEZE["sha256"]["draft_tools"][name], name)

    def test_draft_tool_matching_neither_hash_is_drift(self):
        frozen = dict(FREEZE["sha256"]["draft_tools"])
        changed = FREEZE["draft_tools_changed"]["sha256"]
        self.assertEqual(draft_tools_drift(frozen), [])
        self.assertEqual(draft_tools_drift({**frozen, **changed}), [])
        name = sorted(changed)[0]
        self.assertEqual(draft_tools_drift({**frozen, name: "0" * 64}), [name])
        unnamed = sorted(set(frozen) - set(changed))[0]
        self.assertEqual(draft_tools_drift({**frozen, unnamed: "0" * 64}), [unnamed])
        # A recorded hash belongs to its own file: it is drift for any other.
        self.assertEqual(draft_tools_drift({**frozen, unnamed: changed[name]}), [unnamed])
        # The two records stay apart: a Java carried hash is drift for a draft tool.
        carried_java = next(iter(FREEZE["java_carried"]["sha256"].values()))
        self.assertEqual(draft_tools_drift({**frozen, name: carried_java}), [name])

    def test_chart_cases_are_unchanged(self):
        for name, entry in FREEZE["sha256"]["chart_cases"].items():
            self.assertEqual(bf.file_sha(bf.CHART_CASES_DIR / f"{name}.json"), entry["case_sha256"], name)
            self.assertEqual(entry["split"], "holdout" if name.startswith("holdout-") else "development")

    def test_the_freeze_holds_no_credential(self):
        self.assertNotIn("sk-or", (HERE / "FIXTURE-FREEZE.json").read_text(encoding="utf-8"))
        self.assertTrue(FREEZE["synthetic_only"])


if __name__ == "__main__":
    unittest.main()
