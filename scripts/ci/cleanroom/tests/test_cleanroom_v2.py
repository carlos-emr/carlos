# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later
"""Unit tests for Clean-Room v2 tooling (Batch 0)."""
from __future__ import annotations

import gzip
import hashlib
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

SCRIPTS_CI = Path(__file__).resolve().parents[2]
if str(SCRIPTS_CI) not in sys.path:
    sys.path.insert(0, str(SCRIPTS_CI))

import check_gpl2_only_compliance as compliance  # noqa: E402
from cleanroom import (  # noqa: E402
    audit_originality,
    export_session,
    inventory,
    lint_char_tests,
    lint_spec,
    prepare_cleanroom_tree,
    seal_relay,
    verify_provenance,
)

REPO_ROOT = SCRIPTS_CI.parent.parent


class InventoryIntegrityTest(unittest.TestCase):
    def test_locked_scope_counts_and_disjoint_tiers(self):
        self.assertEqual(len(inventory.TRACK1_TARGETS), 65)
        self.assertEqual(len(set(inventory.TRACK1_TARGETS)), 65)
        self.assertEqual(len(inventory.TIER_B_CLASSES), 29)
        self.assertEqual(len(inventory.TIER_C_CLASSES), 22)
        self.assertEqual(set(inventory.TIER_B_CLASSES) & set(inventory.TIER_C_CLASSES), set())
        self.assertEqual(len(inventory.BATCH8_PHC_GPL2_FILES), 6)
        self.assertEqual(len(inventory.BATCH8_METADATA_TEMPLATE_FILES), 5)
        self.assertEqual(len(inventory.ALL_ALLOWLISTED_PATHS), 76)
        self.assertEqual(len(inventory.QUARANTINED_JAVA_TESTS), 20)
        self.assertEqual(len(inventory.QUARANTINED_NODE_TESTS), 14)
        self.assertEqual(len(inventory.QUARANTINED_PYTHON_TESTS), 7)


class ComplianceGateTest(unittest.TestCase):
    def test_classifies_gpl2_only_vs_gpl2_plus_and_out_of_scope(self):
        self.assertIsNotNone(compliance.classify_file(
            "src/main/java/Example.java",
            b"/* GNU General Public License Version 2, 1991 (indivica.ca/gplv2) */\nclass Example {}\n",
        ))
        self.assertIsNone(compliance.classify_file(
            "src/main/java/Clean.java",
            b"/* GNU General Public License, version 2 or (at your option) any later version. */\nclass Clean {}\n",
        ))
        # Out-of-scope: no-license, AGPL+, MIT OR GPLv2, CC-BY-SA
        self.assertIsNone(compliance.classify_file("src/main/java/Headerless.java", b"class Headerless {}\n"))
        self.assertIsNone(compliance.classify_file("src/main/webapp/a.jsp", b"<%-- AGPL v2+ --%>\n"))
        self.assertIsNone(compliance.classify_file("src/main/webapp/a.js", b"/* Dual licensed under MIT and GPL v2 */\n"))
        self.assertIsNone(compliance.classify_file("release/opr.sql", b"-- Creative Commons CC-BY-SA 3.0\n"))
        # Derivative tracked explicitly
        self.assertEqual(
            compliance.classify_file(
                "src/main/java/io/github/carlos_emr/carlos/documentManager/actions/SplitDocument2Action.java",
                b"/* SPDX-License-Identifier: GPL-2.0-or-later */\n",
            ),
            "explicit-gpl2-derivative",
        )
        # Spanish/French/Polish properties headers accepted as GPL-2.0-or-later
        self.assertIsNone(compliance.classify_file(
            "src/main/resources/oscarResources_es.properties",
            b"# Licencia Publica General GNU, versi\\u00f3n 2 de la Licencia, o cualquier versi\\u00f3n posterior.\nkey=val\n",
        ))


class SpecAndCharTestLinterTest(unittest.TestCase):
    def test_lint_spec_rejects_tier_c_but_allows_tier_a_sql_and_url(self):
        with tempfile.TemporaryDirectory() as td:
            good = Path(td) / "good.md"
            good.write_text(
                "# Batch Spec\n"
                "## Scope & Purpose\nClean spec.\n"
                "## External Contracts\nSQL table `HRMSubClass` and URL `/EFormImageViewForPdfGenerationServlet`.\n"
                "## Behavioral Requirements\nMust validate.\n"
                "## Security & Privacy\nNo PHI in logs.\n"
                "## Acceptance Criteria\nAll black-box tests pass.\n",
                encoding="utf-8",
            )
            self.assertEqual(lint_spec.lint_spec_file(good), [])

            bad = Path(td) / "bad.md"
            bad.write_text(
                "# Bad\n## Scope & Purpose\nRewrite MoveMohFiles2Action.\n"
                "## External Contracts\n## Behavioral Requirements\n## Security & Privacy\n## Acceptance Criteria\n",
                encoding="utf-8",
            )
            errs = lint_spec.lint_spec_file(bad)
            self.assertTrue(any("MoveMohFiles2Action" in e for e in errs))

    def test_lint_char_tests_rejects_tier_c_and_source_scraping(self):
        with tempfile.TemporaryDirectory() as td:
            good = Path(td) / "GoodCharTest.java"
            good.write_text(
                'class GoodCharTest { String url = "/EFormSignatureViewForPdfGenerationServlet"; }\n',
                encoding="utf-8",
            )
            self.assertEqual(lint_char_tests.lint_test_file(good), [])

            bad = Path(td) / "BadCharTest.java"
            bad.write_text(
                'import x.SplitDocument2Action;\n'
                'class BadCharTest { String s = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/a.jsp")); }\n',
                encoding="utf-8",
            )
            errs = lint_char_tests.lint_test_file(bad)
            self.assertTrue(any("SplitDocument2Action" in e for e in errs))
            self.assertTrue(any("source scraping" in e for e in errs))


class SessionExporterTest(unittest.TestCase):
    def test_positive_tool_allowlist_and_fail_closed_zero_calls(self):
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            clean = root / "clean"
            dirty = root / "dirty"
            clean.mkdir()
            dirty.mkdir()
            out_gz = root / "out.jsonl.gz"

            # Zero harness tool calls fails closed
            empty_t = root / "empty.jsonl"
            empty_t.write_text('{"role":"model","parts":[{"text":"hi"}]}\n', encoding="utf-8")
            res = export_session.audit_and_export(empty_t, out_gz, clean_root=clean, dirty_roots=[dirty])
            self.assertFalse(res["ok"])
            self.assertTrue(any("ZERO harness tool calls" in v for v in res["violations"]))

            # Disallowed tools (google_search, invoke_subagent, PascalCase WebFetch, mcp__*) fail closed
            bad_t = root / "bad.jsonl"
            bad_t.write_text(
                json.dumps({"parts": [{"functionCall": {"name": "default_api:google_search", "args": {"queries": ["x"]}}}]}) + "\n"
                + json.dumps({"parts": [{"functionCall": {"name": "WebFetch", "args": {"url": "https://example.com"}}}]}) + "\n"
                + json.dumps({"parts": [{"functionCall": {"name": "default_api:view_file", "args": {"AbsolutePath": str(dirty / "secret.java")}}}]}) + "\n",
                encoding="utf-8",
            )
            res_bad = export_session.audit_and_export(bad_t, out_gz, clean_root=clean, dirty_roots=[dirty])
            self.assertFalse(res_bad["ok"])
            self.assertGreaterEqual(len(res_bad["violations"]), 3)

            # Clean local tool calls + matching VM ledger pass with deterministic mtime=0 gzip
            good_t = root / "good.jsonl"
            target_file = clean / "src/Clean.java"
            good_t.write_text(
                json.dumps({"parts": [{"functionCall": {"name": "default_api:write_to_file", "args": {"TargetFile": str(target_file)}}}]}) + "\n",
                encoding="utf-8",
            )
            ledger = root / "ledger.jsonl"
            ledger.write_text(json.dumps({"op": "write", "path": str(target_file)}) + "\n", encoding="utf-8")
            res_good = export_session.audit_and_export(good_t, out_gz, clean_root=clean, dirty_roots=[dirty], vm_ledger_path=ledger)
            self.assertTrue(res_good["ok"], res_good["violations"])
            # Deterministic mtime=0 check (bytes 4..8 of gzip header are MTIME = 0)
            self.assertEqual(out_gz.read_bytes()[4:8], b"\x00\x00\x00\x00")
            self.assertTrue(gzip.decompress(out_gz.read_bytes()))


class SealRelayAndProvenanceTest(unittest.TestCase):
    def test_offline_keygen_and_sign_and_trust_roots_load(self):
        roots_dir = SCRIPTS_CI / "cleanroom" / "trust-roots"
        roots, rekor_pub, tsa_ca, _ = verify_provenance.load_trust_roots(roots_dir)
        self.assertEqual(roots["schemaVersion"], 1)
        self.assertTrue(rekor_pub.is_file())
        self.assertTrue(tsa_ca.is_file())
        self.assertEqual(len(roots["oneid6440RunPubkeys"]), 3)

        with tempfile.TemporaryDirectory() as td:
            d = Path(td)
            kg = seal_relay.cmd_keygen(d / "keys", "testrun")
            subj = d / "subj.sha256"
            subj.write_text("deadbeef  src/Clean.java\n", encoding="utf-8")
            signed = seal_relay.cmd_offline_sign(
                subj, Path(kg["privateKey"]), Path(kg["publicKey"]), d / "seals", "batch-1-preflight"
            )
            self.assertTrue(Path(signed["signature"]).is_file())
            self.assertTrue(Path(signed["tsq"]).is_file())
            req = json.loads(Path(signed["rekorRequest"]).read_text(encoding="utf-8"))
            self.assertEqual(req["kind"], "hashedrekord")
            self.assertEqual(req["spec"]["data"]["hash"]["value"], hashlib.sha256(subj.read_bytes()).hexdigest())
            verify_provenance.verify_ecdsa_sha256(
                Path(kg["publicKey"]), subj.read_bytes(), Path(signed["signature"]).read_bytes()
            )


class OriginalityAuditorTest(unittest.TestCase):
    def test_cross_file_jsp_script_to_js_detection_and_small_file_floor(self):
        with tempfile.TemporaryDirectory() as td:
            d = Path(td)
            ref_jsp = d / "ref.jsp"
            shared_js = "\n".join(
                f"function step{i}(alpha, beta) {{ const val{i} = alpha + beta + {i}; if (val{i} > 10) {{ return val{i} * 2; }} return val{i}; }}"
                for i in range(10)
            )
            ref_jsp.write_text(f"<html><script>\n{shared_js}\n</script></html>", encoding="utf-8")
            new_js = d / "new.js"
            new_js.write_text(shared_js.replace("alpha", "x").replace("beta", "y"), encoding="utf-8")
            rep = audit_originality.audit_originality([new_js], [ref_jsp])
            self.assertFalse(rep["ok"])
            self.assertEqual(rep["rejected"], 1)

            # Independent clean JS passes
            clean_js = d / "clean.js"
            clean_js.write_text(
                "export class CleanWidget { constructor(el) { this.el = el; } render(items) { this.el.textContent = items.join(','); } }\n",
                encoding="utf-8",
            )
            rep_clean = audit_originality.audit_originality([clean_js], [ref_jsp])
            self.assertTrue(rep_clean["ok"])


class TierBStubGeneratorTest(unittest.TestCase):
    def test_strips_legacy_comments_and_method_bodies(self):
        src = """/* Copyright Indivica 2011 GPL v2 */
package io.github.carlos_emr.carlos.demo;
import java.util.Comparator;
public class SampleDao extends BaseDao<Item> {
    public static final int LOCK = Integer.MIN_VALUE;
    public static final Comparator<Item> CMP = new Comparator<Item>() {
        public int compare(Item a, Item b) { int hiddenCmp = 1; return hiddenCmp; }
    };
    public SampleDao() {
        super(Item.class);
        // secret legacy comment
    }
    public int compute(String a) {
        int secretLegacyVar = 42;
        return secretLegacyVar + a.length();
    }
}
"""
        stub = prepare_cleanroom_tree.generate_body_free_tier_b_stub(src)
        self.assertIn("SPDX-License-Identifier: GPL-2.0-or-later", stub)
        self.assertIn("public static final int LOCK = Integer.MIN_VALUE;", stub)
        self.assertIn("public static final Comparator<Item> CMP = null;", stub)
        self.assertIn("super(Item.class);", stub)
        self.assertNotIn("secretLegacyVar", stub)
        self.assertNotIn("hiddenCmp", stub)
        self.assertNotIn("Indivica", stub)


if __name__ == "__main__":
    unittest.main()
