# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Unit tests for Clean-Room v2 tooling (Batch 0, r2.1 Option B)."""
from __future__ import annotations

import gzip
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from unittest import mock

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
        self.assertEqual(len(inventory.TRACK1_TARGETS), 102)
        self.assertEqual(len(set(inventory.TRACK1_TARGETS)), 102)
        self.assertEqual(len(inventory.TRACK1_PARTIAL_TARGETS), 14)
        self.assertEqual(len(set(inventory.TRACK1_PARTIAL_TARGETS)), 14)
        self.assertEqual(len(inventory.TIER_B_CLASSES), 46)
        self.assertEqual(len(inventory.TIER_C_CLASSES), 27)
        self.assertEqual(set(inventory.TIER_B_CLASSES) & set(inventory.TIER_C_CLASSES), set())
        self.assertEqual(set(tier_b_abi.TIER_B_MINIMAL_STUBS.keys()), set(inventory.TIER_B_CLASSES))
        self.assertEqual(
            inventory.TRACK1_BATCH_ORDER,
            ("1", "2", "4a", "4b", "5", "3a", "3b", "6a", "6b", "7", "8b1", "8b2"),
        )
        self.assertEqual(len(inventory.BATCH8_PHC_GPL2_FILES), 5)
        self.assertEqual(len(inventory.BATCH8_DELETE_FILES), 1)
        self.assertEqual(len(inventory.BATCH8_METADATA_TEMPLATE_FILES), 5)
        self.assertEqual(len(inventory.BATCH8_UI_NOTICE_FILES), 5)
        self.assertEqual(len(inventory.ALL_ALLOWLISTED_PATHS), 91)
        allowlist_path = SCRIPTS_CI / "cleanroom" / "gpl2_only_allowlist.json"
        self.assertTrue(
            compliance.load_allowlist(allowlist_path).issubset(set(inventory.ALL_ALLOWLISTED_PATHS))
        )
        self.assertEqual(len(inventory.QUARANTINED_JAVA_TESTS), 24)
        self.assertEqual(len(inventory.QUARANTINED_NODE_TESTS), 16)
        self.assertEqual(len(inventory.QUARANTINED_PYTHON_TESTS), 7)

    def test_phase_c_exclusion_carves_out_cleanroom_provenance_and_roleb_edits(self):
        self.assertTrue(inventory.is_phase_c_excluded("docs/billing-ontario-module.md"))
        self.assertFalse(inventory.is_phase_c_excluded("docs/security/cleanroom/track1-pr1/sessions/batch-1-r2-vm-ledger.jsonl"))
        self.assertTrue(inventory.is_phase_c_excluded("src/test/resources/test-context-full.xml"))
        self.assertTrue(inventory.is_phase_c_excluded("src/main/webapp/WEB-INF/classes/struts-billing.xml"))
        # Role B sealed edits MUST remain outside PHASE_C_EXCLUDED
        self.assertFalse(inventory.is_phase_c_excluded("src/main/java/io/github/carlos_emr/carlos/eform/gate/EFormViewRoutes.java"))
        self.assertFalse(inventory.is_phase_c_excluded("src/main/java/io/github/carlos_emr/carlos/library/eforms/gate/ViewSignatureControl2Action.java"))
        self.assertFalse(inventory.is_phase_c_excluded("src/main/java/io/github/carlos_emr/carlos/eform/actions/DisplayImage2Action.java"))
        self.assertFalse(inventory.is_phase_c_excluded("src/main/java/io/github/carlos_emr/carlos/eform/util/EFormAssetContentType.java"))
        self.assertFalse(inventory.is_phase_c_excluded("src/main/webapp/hospitalReportManager/hrmActions.js"))
        self.assertFalse(inventory.is_phase_c_excluded("src/test/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/ConsultationPdfUnicodeUnitTest.java"))
        self.assertFalse(inventory.is_phase_c_excluded("src/test/java/io/github/carlos_emr/carlos/mds/data/CategoryDataNullHinCountUnitTest.java"))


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
        # Metadata variants (GPLv2 / GPL v2 / missing <licenses> in pom.xml, README.md, CONTRIBUTING.md)
        self.assertEqual(
            compliance.classify_file("pom.xml", b"<project><licenses><license><name>GPLv2</name></license></licenses></project>"),
            "pom-license-gpl-2.0-only",
        )
        self.assertEqual(
            compliance.classify_file("pom.xml", b"<project><artifactId>carlos</artifactId></project>"),
            "pom-missing-licenses-block",
        )
        self.assertIsNotNone(compliance.classify_file("CONTRIBUTING.md", b"Licensed under GPLv2.\n"))
        self.assertIsNotNone(compliance.classify_file("README.md", b"Released under GPL v2.\n"))
        # Explicit Tier C derivative tracked directly
        self.assertEqual(
            compliance.classify_file(
                "src/main/java/io/github/carlos_emr/carlos/documentManager/actions/SplitDocumentPdfWork.java",
                b"/* SPDX-License-Identifier: GPL-2.0-or-later */\n",
            ),
            "explicit-gpl2-derivative",
        )
        # Spanish properties header accepted as GPL-2.0-or-later
        self.assertIsNone(compliance.classify_file(
            "src/main/resources/oscarResources_es.properties",
            b"# Licencia Publica General GNU, versi\\u00f3n 2 de la Licencia, o cualquier versi\\u00f3n posterior.\nkey=val\n",
        ))

    def test_six_hardened_guardrails_zero_fp(self):
        # 1. gpl.htm preamble unwrap (catches GPL-2.0-only preamble, ignores verbatim FSF text below <h2>)
        self.assertEqual(
            compliance.classify_file(
                "src/main/webapp/gpl.htm",
                b"<html><body><p>GNU General Public License version 2 as published.</p><h2>GNU GENERAL PUBLIC LICENSE</h2>Version 2</body></html>",
            ),
            "gpl-htm-preamble-gpl-2.0-only",
        )
        self.assertIsNone(
            compliance.classify_file(
                "src/main/webapp/gpl.htm",
                b"<html><body><p>GNU General Public License version 2 or (at your option) any later version.</p><h2>GNU GENERAL PUBLIC LICENSE</h2>Version 2</body></html>",
            )
        )
        # 2. Multilingual .properties runtime UI notices (EN, ES, FR prefix-order, PT_BR)
        for sample in (
            b"loginApplication.leftRmk2=GNU General Public License version 2 as published.\n",
            b"loginApplication.leftRmk2=GNU General Public License versi\\u00f3n 2.\n",
            b"loginApplication.leftRmk2=version 2 de la Licence publique g\\u00e9n\\u00e9rale GNU.\n",
            b"loginApplication.leftRmk2=GNU General Public License vers\\u00e3o 2.\n",
        ):
            res = compliance.classify_file("src/main/resources/oscarResources_test.properties", sample)
            self.assertIsNotNone(res, sample)
            self.assertTrue(res.startswith("properties-ui-gpl-2.0-only:"), res)
        for clean_sample in (
            b"loginApplication.leftRmk2=GNU General Public License version 2 or (at your option) any later version.\n",
            b"loginApplication.leftRmk2=version 2 de la Licence publique g\\u00e9n\\u00e9rale GNU ou toute version ult\\u00e9rieure.\n",
            b"loginApplication.leftRmk2=GNU General Public License vers\\u00e3o 2 ou qualquer vers\\u00e3o posterior.\n",
        ):
            self.assertIsNone(
                compliance.classify_file("src/main/resources/oscarResources_test.properties", clean_sample),
                clean_sample,
            )
        # 3. Unbounded scan past 64 KiB catches late-file hard markers and copied fingerprints
        pad = b"/* padding */\n" * 6000
        self.assertEqual(
            compliance.classify_file("src/main/java/LateMarker.java", pad + b"// indivica.ca/gplv2\n"),
            "indivica-gplv2",
        )
        self.assertEqual(
            compliance.classify_file("src/main/java/LateFingerprint.java", pad + b"// This role definitely has access\n"),
            "copied-indivica-note-perms",
        )
        # 4. Copied-method regression fingerprints
        self.assertEqual(
            compliance.classify_file("src/main/java/A.java", b"/* Add's the table 'add' to the table 'main' */\n"),
            "copied-indivica-pdf-table",
        )
        self.assertEqual(
            compliance.classify_file("src/main/java/B.java", b"byte[] faxLogImage = null;\n"),
            "copied-indivica-clinic-logo",
        )
        self.assertEqual(
            compliance.classify_file("src/main/java/C.java", b'log.error("Error getting OBX-11 observation status" + e);\n'),
            "copied-indivica-medvue-cdl",
        )
        self.assertEqual(
            compliance.classify_file("src/main/java/D.java", b'if (getOBXAbnormalFlag(i,\n j).equals("L")) {}\n'),
            "copied-indivica-icl-alpha",
        )
        self.assertEqual(
            compliance.classify_file("src/main/java/E.java", b"else if (patientSearch) { // N\n"),
            "copied-indivica-inbox-sql",
        )
        # 5. Unlicensed explicit Indivica / WELL vendor copyright (allowed only with GPLv2+ / MIT grant)
        self.assertEqual(
            compliance.classify_file("src/main/webapp/x.js", b"/* Copyright 2011 (c) Indivica */\n"),
            "unlicensed-vendor-copyright",
        )
        self.assertIsNone(
            compliance.classify_file(
                "src/main/webapp/x.js",
                b"/* Copyright 2011 (c) Indivica. Licensed under GNU General Public License v2 or later. */\n",
            )
        )
        # 6. .tld / .tag / .jspx extensions scanned
        self.assertEqual(
            compliance.classify_file("src/main/webapp/WEB-INF/sample.tld", b"<!-- SPDX-License-Identifier: GPL-2.0-only -->\n"),
            "spdx-gpl-2.0-only",
        )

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

            # Clean local tool calls + grep_search URL Query + Step-0 rm -rf teardown + sealLedgerEvents + secret scrub
            good_t = root / "good.jsonl"
            target_file = clean / "src/Clean.java"
            good_t.write_text(
                json.dumps({"parts": [{"functionCall": {"name": "default_api:run_command", "args": {"CommandLine": f"rm -rf {dirty} && test ! -e {dirty}", "Cwd": "/tmp"}}}]}) + "\n"
                + json.dumps({"parts": [{"functionCall": {"name": "default_api:grep_search", "args": {"SearchPath": str(clean), "Query": "/billing/CA/ON/billingLreport"}}}]}) + "\n"
                + json.dumps({
                    "parts": [{"functionCall": {"name": "default_api:write_to_file", "args": {"TargetFile": str(target_file)}}}],
                    "note": "leaked tail: -----BEGIN EC PRIVATE KEY-----\nMHcCAQEEI",
                }) + "\n",
                encoding="utf-8",
            )
            ledger = root / "ledger.jsonl"
            ledger.write_text(
                json.dumps({"event": "close_write", "path": str(target_file)}) + "\n"
                + json.dumps({"event": "postflight_seal", "batch": "1", "rekorLogIndex": 12345}) + "\n",
                encoding="utf-8",
            )
            res_good = export_session.audit_and_export(good_t, out_gz, clean_root=clean, dirty_roots=[dirty], vm_ledger_path=ledger)
            self.assertTrue(res_good["ok"], res_good["violations"])
            self.assertEqual(res_good["sealLedgerEvents"], 1)
            self.assertEqual(out_gz.read_bytes()[4:8], b"\x00\x00\x00\x00")
            decompressed = gzip.decompress(out_gz.read_bytes()).decode("utf-8").splitlines()
            parsed = json.loads(decompressed[-1])
            self.assertIn("<REDACTED_PRIVATE_KEY>", parsed["note"])
            self.assertNotIn("MHcCAQEEI", parsed["note"])

            # Reading from dirty root via cat MUST still fail closed
            read_dirty = root / "read_dirty.jsonl"
            read_dirty.write_text(
                json.dumps({"parts": [{"functionCall": {"name": "default_api:run_command", "args": {"CommandLine": f"cat {dirty}/secret.java", "Cwd": "/tmp"}}}]}) + "\n",
                encoding="utf-8",
            )
            res_dirty = export_session.audit_and_export(read_dirty, out_gz, clean_root=clean, dirty_roots=[dirty])
            self.assertFalse(res_dirty["ok"])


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

    def test_oneid_subject_parser_and_rekor_three_tuple_unpack(self):
        # [N1] 3-line oneid-6440 postflight and preflight headers (tree A/M/D + provenance lines)
        post_text = (
            "oneid-6440-postflight-v1\n"
            "slice=a\n"
            "slice_base_sha=0123456789abcdef0123456789abcdef01234567\n"
            "tree A aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa src/A.java\n"
            "tree D 0000000000000000000000000000000000000000000000000000000000000000 src/Old.java\n"
            "provenance bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb docs/spec.md\n"
        )
        tree_entries, prov_entries = verify_provenance._parse_oneid_subject(post_text, "slice-a-subject.sha256")
        self.assertEqual(
            tree_entries,
            [
                ("A", "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", "src/A.java"),
                ("D", "0000000000000000000000000000000000000000000000000000000000000000", "src/Old.java"),
            ],
        )
        self.assertEqual(
            prov_entries,
            [("bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb", "docs/spec.md")],
        )

        pre_text = (
            "oneid-6440-preflight-v1\n"
            "cccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccc  spec.md\n"
        )
        pre_tree, pre_prov = verify_provenance._parse_oneid_subject(pre_text, "slice-a-preflight-subject.sha256")
        self.assertEqual(
            pre_tree,
            [("M", "cccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccc", "spec.md")],
        )
        self.assertEqual(pre_prov, [])

        # Verify seal_relay.cmd_relay_submit unpacks 3-tuple from verify_rekor_entry cleanly
        with tempfile.TemporaryDirectory() as td:
            d = Path(td)
            rekor_req = d / "batch-1-preflight.rekor-req.json"
            tsq = d / "batch-1-preflight.tsq"
            rekor_req.write_text(
                json.dumps({"spec": {"data": {"hash": {"algorithm": "sha256", "value": "a" * 64}}}}),
                encoding="utf-8",
            )
            tsq.write_bytes(b"tsq")
            fake_rekor_resp = json.dumps({"uuid1": {"logIndex": 42, "integratedTime": 1700000000, "body": ""}}).encode()
            with (
                mock.patch.object(seal_relay, "_pinned_post", side_effect=[(201, fake_rekor_resp), (200, b"FAKE_TSR")]),
                mock.patch.object(verify_provenance, "verify_rekor_entry", return_value=(42, 1700000000, {"spec": {}})),
                mock.patch.object(verify_provenance, "verify_tsr", return_value=1700000001),
            ):
                res = seal_relay.cmd_relay_submit(
                    rekor_req, tsq, d, "batch-1-preflight", SCRIPTS_CI / "cleanroom" / "trust-roots"
                )
                self.assertEqual(res["rekorLogIndex"], 42)
                self.assertEqual(res["tsaGenTime"], 1700000001)

    def test_pr_base_immutability_protects_trust_roots(self):
        # [N2] Tampering with rekor-pubkey.pem, tsa-root-ca.pem, or existing enrolled keys fails closed
        with tempfile.TemporaryDirectory() as td:
            repo = Path(td)
            subprocess.run(["git", "-C", str(repo), "init", "-q"], check=True)
            subprocess.run(["git", "-C", str(repo), "config", "user.name", "Test"], check=True)
            subprocess.run(["git", "-C", str(repo), "config", "user.email", "t@example.org"], check=True)
            tr = repo / "scripts/ci/cleanroom/trust-roots"
            tr.mkdir(parents=True)
            (tr / "rekor-pubkey.pem").write_text("KEY_ORIG\n", encoding="utf-8")
            (tr / "tsa-root-ca.pem").write_text("CA_ORIG\n", encoding="utf-8")
            r1_pol = {"sha256": "1" * 64, "enrolledAt": "2026-12-18T00:00:00Z", "allowedStems": ["batch-1"], "allowedPackageDirs": ["track1-pr1"]}
            r2_pol = {"sha256": "2" * 64, "enrolledAt": "2026-12-19T00:00:00Z", "allowedStems": ["batch-2"], "allowedPackageDirs": ["track1-pr1"]}
            (tr / "rekor-trusted-roots.json").write_text(
                json.dumps({"schemaVersion": 1, "oneid6440RunPubkeys": {"k1": "abc"}, "enrolledRunKeys": {"r1": r1_pol}}) + "\n",
                encoding="utf-8",
            )
            subprocess.run(["git", "-C", str(repo), "add", "-A"], check=True)
            subprocess.run(["git", "-C", str(repo), "commit", "-q", "-m", "base"], check=True)
            base_sha = subprocess.check_output(["git", "-C", str(repo), "rev-parse", "HEAD"], text=True).strip()

            # Appending a NEW enrolledRunKey is allowed
            (tr / "rekor-trusted-roots.json").write_text(
                json.dumps({"schemaVersion": 1, "oneid6440RunPubkeys": {"k1": "abc"}, "enrolledRunKeys": {"r1": r1_pol, "r2": r2_pol}}) + "\n",
                encoding="utf-8",
            )
            subprocess.run(["git", "-C", str(repo), "add", "-A"], check=True)
            subprocess.run(["git", "-C", str(repo), "commit", "-q", "-m", "enroll r2"], check=True)
            self.assertEqual(verify_provenance.verify_pr_base_immutability(repo, base_sha, "HEAD"), [])

            # Mutating an existing enrolledRunKey sha256 fails closed
            r1_evil = dict(r1_pol, sha256="e" * 64)
            (tr / "rekor-trusted-roots.json").write_text(
                json.dumps({"schemaVersion": 1, "oneid6440RunPubkeys": {"k1": "abc"}, "enrolledRunKeys": {"r1": r1_evil}}) + "\n",
                encoding="utf-8",
            )
            subprocess.run(["git", "-C", str(repo), "add", "-A"], check=True)
            subprocess.run(["git", "-C", str(repo), "commit", "-q", "-m", "mutate r1"], check=True)
            errs = verify_provenance.verify_pr_base_immutability(repo, base_sha, "HEAD")
            self.assertTrue(any("r1" in e and "sha256" in e for e in errs), errs)

            # Mutating rekor-pubkey.pem fails closed
            (tr / "rekor-pubkey.pem").write_text("KEY_EVIL\n", encoding="utf-8")
            subprocess.run(["git", "-C", str(repo), "add", "-A"], check=True)
            subprocess.run(["git", "-C", str(repo), "commit", "-q", "-m", "mutate pubkey"], check=True)
            errs2 = verify_provenance.verify_pr_base_immutability(repo, base_sha, "HEAD")
            self.assertTrue(any("rekor-pubkey.pem" in e for e in errs2), errs2)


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

        # Delrina AFC stripped dead/cross-batch members and InboxResultsDao default body
        self.assertNotIn("new InboxDocumentResults", tier_b_abi.TIER_B_MINIMAL_STUBS["InboxResultsDao"])
        self.assertNotIn("HRM_DATE_COMPARATOR", tier_b_abi.TIER_B_MINIMAL_STUBS["HRMDocument"])
        self.assertNotIn("HRM_TYPE_COMPARATOR", tier_b_abi.TIER_B_MINIMAL_STUBS["HRMDocument"])
        self.assertNotIn("DESCRIPTION_MAX_LENGTH", tier_b_abi.TIER_B_MINIMAL_STUBS["HRMDocument"])
        self.assertNotIn("public static final String TYPE", tier_b_abi.TIER_B_MINIMAL_STUBS["HRMUtil"])
        self.assertNotIn("public static final String DATE", tier_b_abi.TIER_B_MINIMAL_STUBS["HRMUtil"])
        self.assertNotIn("PatientSearch from(", tier_b_abi.TIER_B_MINIMAL_STUBS["HRMDocumentToProviderDao"])
        self.assertNotIn("SecurityInfoManager", tier_b_abi.TIER_B_MINIMAL_STUBS["EctDisplayHRM2Action"])
        plr_stub = tier_b_abi.TIER_B_MINIMAL_STUBS["ProviderLabRoutingDao"]
        self.assertIn("enum STATUS {\n        N\n    }", plr_stub)


class Wave3aCleanroomHardeningTest(unittest.TestCase):
    def test_p2_70_standalone_and_fallback_phase_c_exact_parity(self):
        self.assertEqual(seal_relay._STANDALONE_PHASE_C_EXACT, inventory.PHASE_C_EXCLUDED_EXACT)
        self.assertEqual(verify_provenance._FALLBACK_PHASE_C_EXACT, inventory.PHASE_C_EXCLUDED_EXACT)
        self.assertEqual(seal_relay._STANDALONE_PHASE_C_PREFIXES, inventory.PHASE_C_EXCLUDED_PREFIXES)
        self.assertEqual(verify_provenance._FALLBACK_PHASE_C_PREFIXES, inventory.PHASE_C_EXCLUDED_PREFIXES)

    def test_p2_64_trust_roots_schema_version_status_transitions_and_retired_at(self):
        with tempfile.TemporaryDirectory() as td:
            repo = Path(td)
            subprocess.run(["git", "-C", str(repo), "init", "-q"], check=True)
            subprocess.run(["git", "-C", str(repo), "config", "user.name", "Test"], check=True)
            subprocess.run(["git", "-C", str(repo), "config", "user.email", "t@example.org"], check=True)
            tr = repo / "scripts/ci/cleanroom/trust-roots"
            tr.mkdir(parents=True)
            r1 = {
                "sha256": "1" * 64,
                "status": "active",
                "enrolledAt": "2026-12-18T00:00:00Z",
                "allowedStems": ["batch-1"],
                "allowedPackageDirs": ["track1-pr1"],
            }
            r2 = {
                "sha256": "2" * 64,
                "status": "retired",
                "enrolledAt": "2026-12-18T00:00:00Z",
                "retiredAt": "2026-12-19T00:00:00Z",
                "allowedStems": ["batch-2"],
                "allowedPackageDirs": ["track1-pr1"],
            }
            roots_file = tr / "rekor-trusted-roots.json"

            def _commit_roots(payload: dict, msg: str) -> str:
                roots_file.write_text(json.dumps(payload) + "\n", encoding="utf-8")
                subprocess.run(["git", "-C", str(repo), "add", "-A"], check=True)
                subprocess.run(["git", "-C", str(repo), "commit", "-q", "-m", msg], check=True)
                return subprocess.check_output(["git", "-C", str(repo), "rev-parse", "HEAD"], text=True).strip()

            base = _commit_roots({"schemaVersion": 1, "enrolledRunKeys": {"r1": r1, "r2": r2}}, "base")

            # Legal transitions: active -> retired (with retiredAt), retired -> revoked
            ok_head = _commit_roots({
                "schemaVersion": 1,
                "enrolledRunKeys": {
                    "r1": dict(r1, status="retired", retiredAt="2026-12-20T00:00:00Z"),
                    "r2": dict(r2, status="revoked"),
                },
            }, "legal lifecycle transitions")
            self.assertEqual(verify_provenance.verify_pr_base_immutability(repo, base, ok_head), [])

            # Mutating schemaVersion fails closed
            bad_schema = _commit_roots({"schemaVersion": 2, "enrolledRunKeys": {"r1": r1, "r2": r2}}, "schema bump")
            errs_schema = verify_provenance.verify_pr_base_immutability(repo, base, bad_schema)
            self.assertTrue(any("schemaVersion" in e for e in errs_schema), errs_schema)

            # Un-retiring a retired key (retired -> active) fails closed
            bad_unretire = _commit_roots({
                "schemaVersion": 1,
                "enrolledRunKeys": {"r1": r1, "r2": dict(r2, status="active")},
            }, "illegal unretire")
            errs_unretire = verify_provenance.verify_pr_base_immutability(repo, base, bad_unretire)
            self.assertTrue(any("illegal status transition" in e for e in errs_unretire), errs_unretire)

            # Retiring without retiredAt fails closed
            bad_no_ret = _commit_roots({
                "schemaVersion": 1,
                "enrolledRunKeys": {"r1": dict(r1, status="retired"), "r2": r2},
            }, "retire without timestamp")
            errs_no_ret = verify_provenance.verify_pr_base_immutability(repo, base, bad_no_ret)
            self.assertTrue(any("missing retiredAt" in e for e in errs_no_ret), errs_no_ret)

            # Changing an existing retiredAt fails closed
            bad_ret_mut = _commit_roots({
                "schemaVersion": 1,
                "enrolledRunKeys": {"r1": r1, "r2": dict(r2, retiredAt="2026-12-25T00:00:00Z")},
            }, "mutate retiredAt")
            errs_ret_mut = verify_provenance.verify_pr_base_immutability(repo, base, bad_ret_mut)
            self.assertTrue(any("retiredAt" in e and "mutated" in e for e in errs_ret_mut), errs_ret_mut)

    def test_p2_66_export_session_closes_teardown_traversal_unknown_arg_and_ledger_bypasses(self):
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            clean = root / "clean"
            dirty = root / "dirty"
            clean.mkdir()
            dirty.mkdir()
            out_gz = root / "out.jsonl.gz"
            empty_ledger = root / "ledger.jsonl"
            empty_ledger.write_text("", encoding="utf-8")

            cases = [
                (
                    "teardown command substitution",
                    {"parts": [{"functionCall": {"name": "default_api:run_command", "args": {"CommandLine": f"rm -rf {dirty} $(cat {dirty}/Secret.java)", "Cwd": "/tmp"}}}]},
                    empty_ledger,
                ),
                (
                    "teardown redirection",
                    {"parts": [{"functionCall": {"name": "default_api:run_command", "args": {"CommandLine": f"rm -rf {dirty} > /tmp/out", "Cwd": "/tmp"}}}]},
                    empty_ledger,
                ),
                (
                    "relative shell command to dirty root",
                    {"parts": [{"functionCall": {"name": "default_api:run_command", "args": {"CommandLine": "cat ../dirty/Secret.java", "Cwd": str(clean)}}}]},
                    empty_ledger,
                ),
                (
                    "clean_root prefix traversal in grep pattern",
                    {"parts": [{"functionCall": {"name": "default_api:grep_search", "args": {"SearchPath": str(clean), "Pattern": f"{clean}/../dirty/Secret.java"}}}]},
                    None,
                ),
                (
                    "unknown dict arg referencing dirty root",
                    {"parts": [{"functionCall": {"name": "default_api:find_by_name", "args": {"SearchDirectory": str(clean), "targetDir": str(dirty)}}}]},
                    None,
                ),
                (
                    "shell command without vm_ledger fails closed",
                    {"parts": [{"functionCall": {"name": "default_api:run_command", "args": {"CommandLine": "echo ok", "Cwd": str(clean)}}}]},
                    None,
                ),
            ]
            for label, record, ledger in cases:
                t_file = root / f"case_{label.replace(' ', '_')}.jsonl"
                t_file.write_text(json.dumps(record) + "\n", encoding="utf-8")
                res = export_session.audit_and_export(
                    t_file, out_gz, clean_root=clean, dirty_roots=[dirty], vm_ledger_path=ledger
                )
                self.assertFalse(res["ok"], f"{label} unexpectedly passed: {res}")

    def test_p2_68_and_p3_119_package_key_consistency_preflight_retired_and_batch_commit_stats(self):
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            repo = root / "repo"
            subprocess.run(["git", "-C", str(root), "init", "-q", str(repo)], check=True)
            subprocess.run(["git", "-C", str(repo), "config", "user.name", "Test"], check=True)
            subprocess.run(["git", "-C", str(repo), "config", "user.email", "t@example.org"], check=True)

            target = repo / "src/Clean.java"
            target.parent.mkdir(parents=True)
            target.write_text("class Clean {}\n", encoding="utf-8")
            subprocess.run(["git", "-C", str(repo), "add", "-A"], check=True)
            subprocess.run(["git", "-C", str(repo), "commit", "-q", "-m", "base"], check=True)
            base_sha = subprocess.check_output(["git", "-C", str(repo), "rev-parse", "HEAD"], text=True).strip()

            tr = root / "trust-roots"
            (tr / "enrolled-keys").mkdir(parents=True)
            real_tr = SCRIPTS_CI / "cleanroom" / "trust-roots"
            real_roots = json.loads((real_tr / "rekor-trusted-roots.json").read_text(encoding="utf-8"))
            (tr / real_roots["rekor"]["pubkeyFile"]).write_bytes(
                (real_tr / real_roots["rekor"]["pubkeyFile"]).read_bytes()
            )
            (tr / real_roots["tsa"]["rootCaFile"]).write_bytes(
                (real_tr / real_roots["tsa"]["rootCaFile"]).read_bytes()
            )
            k1_bytes = b"KEY1"
            k2_bytes = b"KEY2"
            (tr / "enrolled-keys/k1.pem").write_bytes(k1_bytes)
            (tr / "enrolled-keys/k2.pem").write_bytes(k2_bytes)
            import hashlib
            k1_sha = hashlib.sha256(k1_bytes).hexdigest()
            k2_sha = hashlib.sha256(k2_bytes).hexdigest()
            roots_json = {
                "schemaVersion": 1,
                "rekor": real_roots["rekor"],
                "tsa": real_roots["tsa"],
                "enrolledKeysDir": "enrolled-keys",
                "enrolledRunKeys": {
                    "k1.pem": {
                        "sha256": k1_sha,
                        "status": "retired",
                        "enrolledAt": 1000,
                        "retiredAt": 1500,
                    },
                    "k2.pem": {
                        "sha256": k2_sha,
                        "status": "active",
                        "enrolledAt": 1000,
                    },
                },
            }
            (tr / "rekor-trusted-roots.json").write_text(json.dumps(roots_json), encoding="utf-8")

            pkg = repo / "docs/security/cleanroom/test-pkg"
            seals = pkg / "seals"
            seals.mkdir(parents=True)
            target_sha = hashlib.sha256(target.read_bytes()).hexdigest()
            spec_sha = "b" * 64
            char_sha = "c" * 64
            (seals / "batch-1-preflight-subject.sha256").write_text(
                f"{spec_sha}  cleanroom-specs/batch-1.md\n"
                f"{char_sha}  src/test/java/io/github/carlos_emr/carlos/cleanroom/MissingCharTest.java\n",
                encoding="utf-8",
            )
            (seals / "batch-1-postflight-subject.sha256").write_text(
                f"# batchCommit=deadbeef\n{target_sha}  src/Clean.java\n",
                encoding="utf-8",
            )
            for fname in (
                "batch-1-preflight.sigstore.json", "batch-1-preflight.tsr",
                "batch-1-postflight.sigstore.json", "batch-1-postflight.tsr",
            ):
                (seals / fname).write_text("{}", encoding="utf-8")
            (pkg / "cleanroom-manifest.json").write_text(
                json.dumps({"seals": [{"stem": "batch-1"}]}), encoding="utf-8"
            )
            subprocess.run(["git", "-C", str(repo), "add", "-A"], check=True)
            subprocess.run(["git", "-C", str(repo), "commit", "-q", "-m", "add pkg"], check=True)

            # 1) Key mismatch (k1 preflight, k2 postflight) + preflight exceeding retiredAt + malformed batchCommit
            stats: dict[str, int] = {}
            with (
                mock.patch.object(verify_provenance, "verify_rekor_bundle", side_effect=[(1, 1600, "k1.pem"), (2, 1700, "k2.pem")]),
                mock.patch.object(verify_provenance, "verify_tsr", side_effect=[1600, 1700]),
            ):
                errs = verify_provenance.verify_package_dir(pkg, tr, repo_root=repo, stats=stats)
            self.assertTrue(any("does not match postflight key" in e for e in errs), errs)
            self.assertTrue(any("preflight timestamp exceeds retiredAt" in e for e in errs), errs)
            self.assertTrue(any("malformed batchCommit" in e for e in errs), errs)
            self.assertEqual(stats["unverifiedPreflightSpecs"], 1)
            self.assertEqual(stats["missingPreflightCharTests"], 1)
            self.assertEqual(stats["malformedBatchCommits"], 1)

            # 2) Valid 40-hex but unresolvable batchCommit: fails on new PR package, passes historically with stats
            (seals / "batch-1-postflight-subject.sha256").write_text(
                f"# batchCommit={'f' * 40}\n{target_sha}  src/Clean.java\n",
                encoding="utf-8",
            )
            subprocess.run(["git", "-C", str(repo), "add", "-A"], check=True)
            subprocess.run(["git", "-C", str(repo), "commit", "-q", "-m", "unresolvable commit"], check=True)

            stats_new: dict[str, int] = {}
            with (
                mock.patch.object(verify_provenance, "verify_rekor_bundle", side_effect=[(1, 1200, "k2.pem"), (2, 1300, "k2.pem")]),
                mock.patch.object(verify_provenance, "verify_tsr", side_effect=[1200, 1300]),
            ):
                errs_new = verify_provenance.verify_package_dir(
                    pkg, tr, repo_root=repo, pr_base_sha=base_sha, head_ref="HEAD", stats=stats_new
                )
            self.assertTrue(any("not resolvable in repository" in e for e in errs_new), errs_new)
            self.assertEqual(stats_new["unresolvableBatchCommits"], 1)

            stats_hist: dict[str, int] = {}
            with (
                mock.patch.object(verify_provenance, "verify_rekor_bundle", side_effect=[(1, 1200, "k2.pem"), (2, 1300, "k2.pem")]),
                mock.patch.object(verify_provenance, "verify_tsr", side_effect=[1200, 1300]),
            ):
                errs_hist = verify_provenance.verify_package_dir(
                    pkg, tr, repo_root=repo, historical_at_introducing_commit=True, stats=stats_hist
                )
            self.assertEqual(errs_hist, [], errs_hist)
            self.assertEqual(stats_hist["unresolvableBatchCommits"], 1)
            self.assertEqual(stats_hist["unverifiedPreflightSpecs"], 1)
            self.assertEqual(stats_hist["missingPreflightCharTests"], 1)

    def test_p2_69_p3_113_p3_115_originality_jsp_sql_html_and_not_compared(self):
        # P2-69: JSP comment apostrophe does not swallow closing %> or following HTML
        jsp = "<% // don't break here\nint x = 1; %><div>copied</div>"
        chunks, html = audit_originality._scan_jsp_blocks(jsp)
        self.assertEqual(len(chunks), 1)
        self.assertIn("int x = 1;", chunks[0])
        self.assertEqual(html, "<div>copied</div>")

        # P2-69: JSP escaped %\> stays inside scriptlet
        chunks_esc, html_esc = audit_originality._scan_jsp_blocks('<% String s = "%\\>"; %><span>ok</span>')
        self.assertEqual(chunks_esc, [' String s = "%>"; '])
        self.assertEqual(html_esc, "<span>ok</span>")

        # P2-69: SQL -- comment stripped only in SQL; Java/JS -- operator preserved
        sql_raw, _ = audit_originality.lex_tokens("-- comment select from\nSELECT '-- keep' FROM tbl", "sql")
        self.assertEqual(sql_raw, ["SELECT", "'-- keep'", "FROM", "tbl"])
        java_raw, _ = audit_originality.lex_tokens("for (int i = 10; i--; ) {}", "java")
        self.assertIn("--", java_raw)

        # P3-113: HTML prose apostrophes never swallow tags between them
        html_sample = '<p>Patient\'s chart</p><table class="copied"><tr><td>A</td></tr></table><p>Doctor\'s note</p>'
        h_raw, h_norm = audit_originality.lex_tokens(html_sample, "html")
        self.assertIn("<table", h_raw)
        self.assertIn("class", h_raw)
        self.assertIn('"copied"', h_raw)
        self.assertIn("<tr", h_norm)
        self.assertIn("$STR", h_norm)

        # P3-115: Channel without reference streams returns NOT_COMPARED and ok=False; unsupported extensions reported
        with tempfile.TemporaryDirectory() as td:
            d = Path(td)
            css_file = d / "styles.css"
            css_file.write_text("\n".join(f".cls{i} {{ color: red; margin: {i}px; }}" for i in range(15)), encoding="utf-8")
            java_ref = d / "Ref.java"
            java_ref.write_text("class Ref { int a = 1; }\n", encoding="utf-8")
            txt_file = d / "notes.txt"
            txt_file.write_text("ignored text\n", encoding="utf-8")
            rep = audit_originality.audit_originality([css_file, txt_file], [java_ref])
            self.assertFalse(rep["ok"])
            self.assertEqual(rep["notCompared"], 1)
            self.assertEqual(rep["results"][0]["verdict"], "NOT_COMPARED")
            self.assertEqual(rep["skippedNewFiles"], [str(txt_file)])

    def test_p3_61_and_p3_63_prepare_cleanroom_tree_guards_and_deterministic_sha(self):
        with tempfile.TemporaryDirectory() as td:
            root = Path(td)
            src_repo = root / "src_repo"
            src_repo.mkdir()
            subprocess.run(["git", "-C", str(src_repo), "init", "-q"], check=True)
            subprocess.run(["git", "-C", str(src_repo), "config", "user.name", "Test"], check=True)
            subprocess.run(["git", "-C", str(src_repo), "config", "user.email", "t@example.org"], check=True)
            (src_repo / "src/test/java").mkdir(parents=True)
            (src_repo / "README.md").write_text("hello\n", encoding="utf-8")
            subprocess.run(["git", "-C", str(src_repo), "add", "-A"], check=True)
            subprocess.run(
                ["git", "-C", str(src_repo), "commit", "-q", "-m", "init"],
                check=True,
                env={
                    **subprocess.os.environ,
                    "GIT_AUTHOR_DATE": "1700000000 +0000",
                    "GIT_COMMITTER_DATE": "1700000000 +0000",
                },
            )

            out_dir = root / "out"
            out_dir.mkdir()
            sentinel = out_dir / "keep.txt"
            sentinel.write_text("keep", encoding="utf-8")

            # P3-63 (#180): missing --specs-dir / file-as-dir raises BEFORE wiping out_dir
            with self.assertRaises(FileNotFoundError):
                prepare_cleanroom_tree.prepare_track1_clean_base(
                    src_repo, out_dir, specs_dir=root / "nonexistent", validate_inventory=False
                )
            self.assertTrue(sentinel.is_file())

            not_a_dir = root / "file.md"
            not_a_dir.write_text("x", encoding="utf-8")
            with self.assertRaises(NotADirectoryError):
                prepare_cleanroom_tree.prepare_track1_clean_base(
                    src_repo, out_dir, char_tests_dir=not_a_dir, validate_inventory=False
                )
            self.assertTrue(sentinel.is_file())

            # P3-61: --manifest-out inside source_repo or via symlink fails closed
            with self.assertRaises(ValueError):
                prepare_cleanroom_tree.prepare_track1_clean_base(
                    src_repo, out_dir, manifest_out=src_repo / "README.md", validate_inventory=False
                )
            sym_manifest = root / "manifest-link.json"
            sym_manifest.symlink_to(root / "real-manifest.json")
            with self.assertRaises(ValueError):
                prepare_cleanroom_tree.prepare_track1_clean_base(
                    src_repo, out_dir, manifest_out=sym_manifest, validate_inventory=False
                )

            # P3-63 (#179): two runs produce byte-identical cleanBaseSha even under caller GIT_AUTHOR_* env overrides
            out1 = root / "out1"
            out2 = root / "out2"
            with (
                mock.patch.object(prepare_cleanroom_tree, "TRACK1_TARGETS", ()),
                mock.patch.object(prepare_cleanroom_tree, "apply_partial_excisions", return_value=[]),
                mock.patch.object(prepare_cleanroom_tree, "NEUTRAL_PLACEHOLDERS", {}),
                mock.patch.object(prepare_cleanroom_tree, "COMMENT_REDACTION_FILES", ()),
                mock.patch.object(prepare_cleanroom_tree, "run_tier_c_grep_gate", return_value=[]),
                mock.patch.object(prepare_cleanroom_tree.compliance, "scan_directory", return_value=[]),
                mock.patch.dict(
                    subprocess.os.environ,
                    {"GIT_AUTHOR_NAME": "Spoofed", "GIT_AUTHOR_DATE": "1800000000 +0000"},
                ),
            ):
                m1 = prepare_cleanroom_tree.prepare_track1_clean_base(src_repo, out1, validate_inventory=False)
                m2 = prepare_cleanroom_tree.prepare_track1_clean_base(src_repo, out2, validate_inventory=False)
            self.assertEqual(m1["cleanBaseSha"], m2["cleanBaseSha"])
            ts = subprocess.check_output(
                ["git", "-C", str(out1), "show", "-s", "--format=%at:%ct:%an", "HEAD"], text=True
            ).strip()
            self.assertEqual(ts, "1700000000:1700000000:CARLOS Clean-Room Builder")

    def test_p3_116_lint_char_tests_expanded_source_scraping_and_reflection(self):
        with tempfile.TemporaryDirectory() as td:
            bad = Path(td) / "BadExpandedCharTest.java"
            bad.write_text(
                "class BadExpandedCharTest {\n"
                '  Path a = Paths.get("src", "main", "java", "Foo.java");\n'
                '  Path b = baseDir.resolve("src/main/webapp/a.jsp");\n'
                '  File c = new File("src/main/java/Bar.java");\n'
                "  void f(java.lang.reflect.Field fld) {\n"
                "    fld.trySetAccessible();\n"
                '    ReflectionUtils.findField(Object.class, "x");\n'
                '    FieldUtils.readDeclaredField(this, "x", true);\n'
                "  }\n"
                "}\n",
                encoding="utf-8",
            )
            errs = lint_char_tests.lint_test_file(bad)
            for label in (
                "multiline-paths-get-main-source",
                "resolve-main-source",
                "new-file-main-source",
                "private-reflection-try-set-accessible",
                "private-reflection-spring-utils",
                "private-reflection-field-utils",
            ):
                self.assertTrue(any(label in e for e in errs), f"missing {label} in {errs}")

            good = Path(td) / "GoodResolveCharTest.java"
            good.write_text(
                'class GoodResolveCharTest { Path fixture = tempDir.resolve("sample-hrm.xml"); }\n',
                encoding="utf-8",
            )
            self.assertEqual(lint_char_tests.lint_test_file(good), [])

    def test_p3_118_manifest_path_whitespace_rejected_on_seal_and_preserved_on_parse(self):
        with tempfile.TemporaryDirectory() as td:
            repo = Path(td)
            (repo / "src").mkdir()
            (repo / "src/A.java ").write_text("class A {}\n", encoding="utf-8")
            with self.assertRaises(ValueError):
                seal_relay.build_subject_manifest(repo, ["src/A.java "], {}, phase="postflight")
            with self.assertRaises(ValueError):
                seal_relay.build_subject_manifest(repo, [" src/A.java"], {}, phase="postflight")

        sha = "a" * 64
        _, mapping = verify_provenance.parse_subject_headers_and_entries(f"{sha}  src/A.java \n")
        self.assertIn("src/A.java ", mapping)
        self.assertNotIn("src/A.java", mapping)

        tree_entries, prov_entries = verify_provenance._parse_oneid_subject(
            f"tree A {sha} src/A.java \nprovenance {sha} docs/spec.md \n",
            "oneid-test",
        )
        self.assertEqual(tree_entries, [("A", sha, "src/A.java ")])
        self.assertEqual(prov_entries, [(sha, "docs/spec.md ")])

    def test_p1_61_spdx_expression_parser_and_shipped_file_types(self):
        # Standalone GPL-2.0 / GPL-2.0-only and AND-joined compound expressions fail closed
        for bad_expr in (
            "GPL-2.0",
            "GPL-2.0-only",
            "GPL-2.0-only WITH Classpath-exception-2.0",
            "MIT AND GPL-2.0-only",
            "(Apache-2.0 AND GPL-2.0)",
            "(MIT OR BSD-3-Clause) AND GPL-2.0-only",
            "GPL-2.0 OR GPL-2.0-only",
        ):
            self.assertTrue(
                compliance.spdx_expression_requires_gpl2_only(bad_expr),
                f"expected fail-closed for SPDX '{bad_expr}'",
            )
            self.assertEqual(
                compliance.classify_file(
                    "src/main/java/Test.java",
                    f"// SPDX-License-Identifier: {bad_expr}\nclass Test {{}}\n".encode("utf-8"),
                ),
                "spdx-gpl-2.0-only",
                bad_expr,
            )

        # Permissive disjunctive OR or GPL-2.0-or-later / GPL-2.0+ / LGPL-2.0-only pass
        for ok_expr in (
            "GPL-2.0-or-later",
            "GPL-2.0+",
            "MIT AND GPL-2.0-or-later",
            "MIT OR GPL-2.0-only",
            "GPL-2.0-only OR Apache-2.0",
            "AGPL-3.0-or-later",
            "LGPL-2.0-only",
        ):
            self.assertFalse(
                compliance.spdx_expression_requires_gpl2_only(ok_expr),
                f"unexpected failure for SPDX '{ok_expr}'",
            )
            self.assertIsNone(
                compliance.classify_file(
                    "src/main/java/Clean.java",
                    f"// SPDX-License-Identifier: {ok_expr}\nclass Clean {{}}\n".encode("utf-8"),
                ),
                ok_expr,
            )

        # Shipped file types previously skipped are now scanned
        for rel_path, content in (
            ("src/main/resources/rules/sample.drl", b"// SPDX-License-Identifier: GPL-2.0\nrule \"r\"\n"),
            ("src/main/resources/reports/sample.jrxml", b"<!-- SPDX-License-Identifier: MIT AND GPL-2.0-only -->\n<jasperReport/>\n"),
            ("src/main/resources/xsd/sample.xsd", b"<!-- SPDX-License-Identifier: GPL-2.0-only -->\n<schema/>\n"),
            ("src/main/resources/wsdl/sample.wsdl", b"<!-- Licensed under GPLv2 only -->\n<definitions/>\n"),
            ("src/REUSE.toml", b'SPDX-License-Identifier = "GPL-2.0-only"\n'),
            ("debian/assets/systemd/sample.service", b"# SPDX-License-Identifier: GPL-2.0\n[Unit]\n"),
            ("debian/carlos-emr.postinst", b"#!/bin/sh\n# SPDX-License-Identifier: GPL-2.0-only\n"),
            (".devcontainer/custom/Dockerfile", b"# SPDX-License-Identifier: GPL-2.0\nFROM ubuntu:24.04\n"),
            ("debian/rules", b"#!/usr/bin/make -f\n# SPDX-License-Identifier: GPL-2.0-only\n"),
        ):
            self.assertIsNotNone(
                compliance.classify_file(rel_path, content),
                f"expected violation on shipped file type {rel_path}",
            )

    def test_p1_61_well_emr_multiline_dual_header_and_below_line_80(self):
        multiline_well = (
            b"/*\n"
            b" * Copyright (c) 2024 WELL EMR Group Inc.\n"
            b" * This software is published under the terms of the GNU\n"
            b" * General Public License, Version 2.\n"
            b" */\n"
            b"class WellMulti {}\n"
        )
        self.assertEqual(
            compliance.classify_file("src/main/java/WellMulti.java", multiline_well),
            "well-emr-gplv2",
        )

        # Combined with a separate GPL-2.0-or-later notice MUST still fail closed
        dual_well = (
            b"/* SPDX-License-Identifier: GPL-2.0-or-later */\n"
            + multiline_well
        )
        self.assertEqual(
            compliance.classify_file("src/main/java/WellDual.java", dual_well),
            "well-emr-gplv2",
        )

        # Appearing below line 80 MUST still fail closed
        late_well = (b"// filler line\n" * 100) + multiline_well
        self.assertEqual(
            compliance.classify_file("src/main/java/WellLate.java", late_well),
            "well-emr-gplv2",
        )

    def test_p3_117_tier_b_stub_header_license_consistency(self):
        self.assertNotIn("Affero", tier_b_abi.STUB_HEADER)
        self.assertIn("GNU General Public License", tier_b_abi.STUB_HEADER)
        self.assertIn("either version 2", tier_b_abi.STUB_HEADER)
        self.assertIn("SPDX-License-Identifier: GPL-2.0-or-later", tier_b_abi.STUB_HEADER)


if __name__ == "__main__":
    unittest.main()
