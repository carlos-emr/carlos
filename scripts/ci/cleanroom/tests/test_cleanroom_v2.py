# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later
"""Unit tests for Clean-Room v2 tooling (Batch 0)."""
from __future__ import annotations

import gzip
import hashlib
import json
from pathlib import Path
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
    tier_b_abi,
    verify_provenance,
)


class InventoryIntegrityTest(unittest.TestCase):
    def test_locked_scope_counts_and_disjoint_tiers(self):
        self.assertEqual(len(inventory.TRACK1_TARGETS), 65)
        self.assertEqual(len(set(inventory.TRACK1_TARGETS)), 65)
        self.assertEqual(len(inventory.TIER_B_CLASSES), 29)
        self.assertEqual(len(inventory.TIER_C_CLASSES), 22)
        self.assertEqual(set(inventory.TIER_B_CLASSES) & set(inventory.TIER_C_CLASSES), set())
        self.assertEqual(set(tier_b_abi.TIER_B_MINIMAL_STUBS.keys()), set(inventory.TIER_B_CLASSES))
        self.assertEqual(
            inventory.TRACK1_BATCH_ORDER,
            ("1", "2", "4a", "4b", "5", "3a", "3b", "6a", "6b", "7"),
        )
        self.assertEqual(len(inventory.BATCH8_PHC_GPL2_FILES), 6)
        self.assertEqual(len(inventory.BATCH8_METADATA_TEMPLATE_FILES), 5)
        self.assertEqual(len(inventory.ALL_ALLOWLISTED_PATHS), 76)
        self.assertEqual(len(inventory.QUARANTINED_JAVA_TESTS), 22)
        self.assertEqual(len(inventory.QUARANTINED_NODE_TESTS), 15)
        self.assertEqual(len(inventory.QUARANTINED_PYTHON_TESTS), 7)

    def test_phase_c_exclusion_carves_out_cleanroom_provenance_and_roleb_edits(self):
        self.assertTrue(inventory.is_phase_c_excluded("docs/billing-ontario-module.md"))
        self.assertFalse(inventory.is_phase_c_excluded("docs/security/cleanroom/track1-pr1/sessions/batch-1-r2-vm-ledger.jsonl"))
        self.assertTrue(inventory.is_phase_c_excluded("src/test/resources/test-context-full.xml"))
        self.assertTrue(inventory.is_phase_c_excluded("src/main/webapp/WEB-INF/classes/struts-billing.xml"))
        # Role B sealed edits MUST remain outside PHASE_C_EXCLUDED
        self.assertFalse(inventory.is_phase_c_excluded("src/main/java/io/github/carlos_emr/carlos/eform/gate/EFormViewRoutes.java"))
        self.assertFalse(inventory.is_phase_c_excluded("src/main/java/io/github/carlos_emr/carlos/library/eforms/gate/ViewSignatureControl2Action.java"))


class ComplianceGateTest(unittest.TestCase):
    def test_classifies_gpl2_only_dual_headers_and_metadata_variants(self):
        self.assertIsNotNone(compliance.classify_file(
            "src/main/java/Example.java",
            b"/* GNU General Public License Version 2, 1991 (indivica.ca/gplv2) */\nclass Example {}\n",
        ))
        self.assertIsNone(compliance.classify_file(
            "src/main/java/Clean.java",
            b"/* GNU General Public License, version 2 or (at your option) any later version. */\nclass Clean {}\n",
        ))
        # Dual-header contamination MUST fail closed
        self.assertEqual(
            compliance.classify_file(
                "src/main/java/DualContaminated.java",
                b"/* SPDX-License-Identifier: GPL-2.0-or-later\n * indivica.ca/gplv2 */\nclass DualContaminated {}\n",
            ),
            "indivica-gplv2",
        )
        self.assertEqual(
            compliance.classify_file(
                "src/main/java/SpdxApacheContaminated.java",
                b"/* SPDX-License-Identifier: GPL-2.0-only\n * Apache License 2.0 */\nclass SpdxApacheContaminated {}\n",
            ),
            "spdx-gpl-2.0-only",
        )
        # Out-of-scope: no-license, AGPL+, MIT OR GPLv2, CC-BY-SA
        self.assertIsNone(compliance.classify_file("src/main/java/Headerless.java", b"class Headerless {}\n"))
        self.assertIsNone(compliance.classify_file("src/main/webapp/a.jsp", b"<%-- AGPL v2+ --%>\n"))
        self.assertIsNone(compliance.classify_file("src/main/webapp/a.js", b"/* Dual licensed under MIT and GPL v2 */\n"))
        self.assertIsNone(compliance.classify_file("release/opr.sql", b"-- Creative Commons CC-BY-SA 3.0\n"))
        # Metadata variants (GPLv2 / GPL v2 in pom.xml, README.md, CONTRIBUTING.md)
        self.assertEqual(
            compliance.classify_file("pom.xml", b"<project><licenses><license><name>GPLv2</name></license></licenses></project>"),
            "pom-license-gpl-2.0-only",
        )
        self.assertIsNotNone(compliance.classify_file("CONTRIBUTING.md", b"Licensed under GPLv2.\n"))
        self.assertIsNotNone(compliance.classify_file("README.md", b"Released under GPL v2.\n"))
        # Derivative tracked explicitly
        self.assertEqual(
            compliance.classify_file(
                "src/main/java/io/github/carlos_emr/carlos/documentManager/actions/SplitDocument2Action.java",
                b"/* SPDX-License-Identifier: GPL-2.0-or-later */\n",
            ),
            "explicit-gpl2-derivative",
        )
        # Spanish properties header accepted as GPL-2.0-or-later
        self.assertIsNone(compliance.classify_file(
            "src/main/resources/oscarResources_es.properties",
            b"# Licencia Publica General GNU, versi\\u00f3n 2 de la Licencia, o cualquier versi\\u00f3n posterior.\nkey=val\n",
        ))

    def test_expected_count_mismatch_rejected(self):
        with tempfile.TemporaryDirectory() as td:
            al = Path(td) / "allowlist.json"
            al.write_text(json.dumps({"schemaVersion": 1, "expectedCount": 2, "entries": [{"path": "a.java"}]}), encoding="utf-8")
            with self.assertRaises(ValueError):
                compliance.load_allowlist_entries(al)


class SpecAndCharTestLinterTest(unittest.TestCase):
    def test_lint_spec_case_insensitive_tier_c_path_bypass_and_local_paths(self):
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
                "# Bad\n## Scope & Purpose\nUse HrmDocumentSubClassDao and file:///home/user/repo/a.java.\n"
                "Also src/main/java/io/github/carlos_emr/carlos/eform/util/EFormImageViewForPdfGenerationServlet.java\n"
                "## External Contracts\n## Behavioral Requirements\n## Security & Privacy\n## Acceptance Criteria\n",
                encoding="utf-8",
            )
            errs = lint_spec.lint_spec_file(bad)
            self.assertTrue(any("HRMDocumentSubClassDao" in e for e in errs))
            self.assertTrue(any("local-machine-path" in e for e in errs))
            self.assertTrue(any("EFormImageViewForPdfGenerationServlet" in e for e in errs))

    def test_lint_char_tests_rejects_reflection_multiline_scraping_and_case_insensitive_tier_c(self):
        with tempfile.TemporaryDirectory() as td:
            good = Path(td) / "GoodCharTest.java"
            good.write_text(
                'class GoodCharTest { String url = "/EFormSignatureViewForPdfGenerationServlet"; }\n',
                encoding="utf-8",
            )
            self.assertEqual(lint_char_tests.lint_test_file(good), [])

            bad = Path(td) / "BadCharTest.java"
            bad.write_text(
                'class BadCharTest {\n'
                '  Object x = HrmDocumentSubClassDao.class;\n'
                '  Path p = Path.of("src",\n "main", "webapp", "a.jsp");\n'
                '  void f() throws Exception { getClass().getDeclaredField("secret").setAccessible(true); }\n'
                '}\n',
                encoding="utf-8",
            )
            errs = lint_char_tests.lint_test_file(bad)
            self.assertTrue(any("HRMDocumentSubClassDao" in e for e in errs))
            self.assertTrue(any("multiline-path-main-source" in e for e in errs))
            self.assertTrue(any("private-reflection-declared-member" in e for e in errs))
            self.assertTrue(any("private-reflection-set-accessible" in e for e in errs))


class SessionExporterTest(unittest.TestCase):
    def test_positive_allowlist_confinement_bypasses_and_pre_json_secret_scrubbing(self):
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

            # Relative ../../ escape, /tmp/.. escape, find_by_name SearchDirectory, view_code_item File, OpenAI function
            bad_t = root / "bad.jsonl"
            bad_t.write_text(
                json.dumps({"parts": [{"functionCall": {"name": "default_api:view_file", "args": {"AbsolutePath": "/tmp/../etc/passwd"}}}]}) + "\n"
                + json.dumps({"parts": [{"functionCall": {"name": "default_api:view_file", "args": {"AbsolutePath": "../dirty/secret.java"}}}]}) + "\n"
                + json.dumps({"parts": [{"functionCall": {"name": "default_api:find_by_name", "args": {"SearchDirectory": str(dirty)}}}]}) + "\n"
                + json.dumps({"parts": [{"functionCall": {"name": "default_api:view_code_item", "args": {"File": str(dirty / "A.java")}}}]}) + "\n"
                + json.dumps({"type": "function", "function": {"name": "web_search", "arguments": '{"q":"test"}'}}) + "\n",
                encoding="utf-8",
            )
            res_bad = export_session.audit_and_export(bad_t, out_gz, clean_root=clean, dirty_roots=[dirty])
            self.assertFalse(res_bad["ok"])
            self.assertGreaterEqual(len(res_bad["violations"]), 5)

            # Clean local tool calls + matching VM ledger + truncated PEM secret scrubbed cleanly inside JSON
            good_t = root / "good.jsonl"
            target_file = clean / "src/Clean.java"
            good_t.write_text(
                json.dumps({
                    "parts": [{"functionCall": {"name": "default_api:write_to_file", "args": {"TargetFile": str(target_file)}}}],
                    "note": "leaked tail: -----BEGIN EC PRIVATE KEY-----\nMHcCAQEEI",
                }) + "\n",
                encoding="utf-8",
            )
            ledger = root / "ledger.jsonl"
            ledger.write_text(json.dumps({"event": "close_write", "path": str(target_file)}) + "\n", encoding="utf-8")
            res_good = export_session.audit_and_export(good_t, out_gz, clean_root=clean, dirty_roots=[dirty], vm_ledger_path=ledger)
            self.assertTrue(res_good["ok"], res_good["violations"])
            self.assertEqual(out_gz.read_bytes()[4:8], b"\x00\x00\x00\x00")
            decompressed = gzip.decompress(out_gz.read_bytes()).decode("utf-8").strip()
            parsed = json.loads(decompressed)
            self.assertIn("<REDACTED_PRIVATE_KEY>", parsed["note"])
            self.assertNotIn("MHcCAQEEI", parsed["note"])


class SealRelayAndProvenanceTest(unittest.TestCase):
    def test_offline_keygen_permissions_manifest_phase_c_rejection_and_trust_roots(self):
        roots_dir = SCRIPTS_CI / "cleanroom" / "trust-roots"
        roots, rekor_pub, tsa_ca, _ = verify_provenance.load_trust_roots(roots_dir)
        self.assertEqual(roots["schemaVersion"], 1)
        self.assertTrue(rekor_pub.is_file())
        self.assertTrue(tsa_ca.is_file())
        self.assertEqual(len(roots["oneid6440RunPubkeys"]), 3)
        # Only DigiCert Trusted Root G4 should remain in tsa-root-ca.pem
        self.assertEqual(tsa_ca.read_text(encoding="utf-8").count("BEGIN CERTIFICATE"), 1)

        with tempfile.TemporaryDirectory() as td:
            d = Path(td)
            kg = seal_relay.cmd_keygen(d / "keys", "testrun")
            priv = Path(kg["privateKey"])
            self.assertEqual(priv.stat().st_mode & 0o777, 0o600)
            with self.assertRaises(FileExistsError):
                seal_relay.cmd_keygen(d / "keys", "testrun")

            repo = d / "repo"
            (repo / "src/test/resources").mkdir(parents=True)
            (repo / "src/test/resources/test-context-full.xml").write_text("<beans/>", encoding="utf-8")
            with self.assertRaises(ValueError):
                seal_relay.build_subject_manifest(
                    repo, ["src/test/resources/test-context-full.xml"], {}, phase="postflight"
                )

            subj = d / "subj.sha256"
            subj.write_text("deadbeef  src/Clean.java\n", encoding="utf-8")
            signed = seal_relay.cmd_offline_sign(
                subj, priv, Path(kg["publicKey"]), d / "seals", "batch-1-r2-preflight"
            )
            self.assertTrue(Path(signed["signature"]).is_file())
            self.assertTrue(Path(signed["tsq"]).is_file())
            verify_provenance.verify_ecdsa_sha256(
                Path(kg["publicKey"]), subj.read_bytes(), Path(signed["signature"]).read_bytes()
            )


class OriginalityAuditorTest(unittest.TestCase):
    def test_mosaic_detection_independent_ref_attribution_and_zero_stream_fail_closed(self):
        with tempfile.TemporaryDirectory() as td:
            d = Path(td)
            ref_a = d / "RefA.java"
            ref_b = d / "RefB.java"
            chunk_a = "\n".join(
                f"int computeA{i}(int x, int y) {{ if (x == y && x >= {i}) {{ return x + y * {i}; }} return x - y; }}"
                for i in range(6)
            )
            chunk_b = "\n".join(
                f"int computeB{i}(int u, int v) {{ if (u != v || u <= {i}) {{ return u * v + {i}; }} return v - u; }}"
                for i in range(6)
            )
            ref_a.write_text(f"class RefA {{\n{chunk_a}\n}}\n", encoding="utf-8")
            ref_b.write_text(f"class RefB {{\n{chunk_b}\n}}\n", encoding="utf-8")
            mosaic = d / "Mosaic.java"
            mosaic.write_text(f"class Mosaic {{\n{chunk_a}\n{chunk_b}\n}}\n", encoding="utf-8")
            rep = audit_originality.audit_originality([mosaic], [ref_a, ref_b])
            self.assertFalse(rep["ok"])
            self.assertGreaterEqual(rep["results"][0]["mosaicRawContainmentPct"], 90.0)

            # Fail closed on zero streams
            empty_rep = audit_originality.audit_originality([], [ref_a])
            self.assertFalse(empty_rep["ok"])


class TierBStubGeneratorTest(unittest.TestCase):
    def test_declarative_stubs_have_zero_private_methods_or_legacy_bodies(self):
        for name, stub in tier_b_abi.TIER_B_MINIMAL_STUBS.items():
            self.assertIn("SPDX-License-Identifier: GPL-2.0-or-later", stub, name)
            self.assertNotIn("Indivica", stub, name)
            self.assertNotIn("WELL EMR", stub, name)
            self.assertNotIn("SpringUtils", stub, name)
            self.assertNotIn("PdfPageEventHelper", stub, name)
            self.assertNotIn("CustomParameter", stub, name)

        # DemographicExtKey minimal 3-constant check
        demo_stub = tier_b_abi.TIER_B_MINIMAL_STUBS["DemographicExtKey"]
        self.assertIn("MIDWIFE", demo_stub)
        self.assertIn("NURSE", demo_stub)
        self.assertIn("RESIDENT", demo_stub)
        self.assertNotIn("hasXml", demo_stub)
        self.assertNotIn("demographicExtKeyMap", demo_stub)

        # Hl7TextMessageInfo retains 5 public fields, strips 11 dead getters/setters
        hl7_stub = tier_b_abi.TIER_B_MINIMAL_STUBS["Hl7TextMessageInfo"]
        self.assertIn("public String labDate_A;", hl7_stub)
        self.assertNotIn("setLabDate_A", hl7_stub)


if __name__ == "__main__":
    unittest.main()
