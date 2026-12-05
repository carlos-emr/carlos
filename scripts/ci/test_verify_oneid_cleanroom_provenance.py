#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-2.0-or-later
# Copyright (C) 2026 CARLOS Contributors
"""Regression unit tests for scripts/ci/export-cleanroom-session.py and verify-oneid-cleanroom-provenance.py."""
from __future__ import annotations

import base64
import datetime
import gzip
import hashlib
import importlib.util
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

SCRIPT_DIR = Path(__file__).resolve().parent
EXPORTER_PATH = SCRIPT_DIR / "export-cleanroom-session.py"
VERIFIER_PATH = SCRIPT_DIR / "verify-oneid-cleanroom-provenance.py"


def load_module(name: str, path: Path):
    spec = importlib.util.spec_from_file_location(name, str(path))
    assert spec and spec.loader
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod


EXPORTER = load_module("export_cleanroom_session", EXPORTER_PATH)
VERIFIER = load_module("verify_oneid_cleanroom_provenance", VERIFIER_PATH)


def run(args: list[str], cwd: Path | None = None) -> subprocess.CompletedProcess[bytes]:
    proc = subprocess.run(args, cwd=str(cwd) if cwd else None, capture_output=True)
    if proc.returncode != 0:
        raise RuntimeError(
            f"Command failed ({proc.returncode}): {' '.join(args)}\n"
            f"STDOUT: {proc.stdout.decode('utf-8', 'replace')}\n"
            f"STDERR: {proc.stderr.decode('utf-8', 'replace')}"
        )
    return proc


def make_self_signed_tsa_and_rekor_keys(tmp: Path) -> dict[str, Path]:
    """Generate test-only ECDSA P-256 keys for synthetic Rekor and RFC 3161 TSA fixtures."""
    keys: dict[str, Path] = {}
    for label in ("run", "rekor"):
        priv = tmp / f"{label}.key"
        pub = tmp / f"{label}.pub.pem"
        run(["openssl", "genpkey", "-algorithm", "EC", "-pkeyopt", "ec_paramgen_curve:P-256", "-out", str(priv)])
        run(["openssl", "pkey", "-in", str(priv), "-pubout", "-out", str(pub)])
        keys[f"{label}_priv"] = priv
        keys[f"{label}_pub"] = pub
    return keys


def make_synthetic_rekor_entry(
    subject_path: Path,
    run_priv: Path,
    run_pub: Path,
    rekor_priv: Path,
    rekor_pub: Path,
    log_index: int,
    integrated_time: int,
) -> dict:
    subject_bytes = subject_path.read_bytes()
    subject_sha = hashlib.sha256(subject_bytes).hexdigest()
    art_sig = run(["openssl", "dgst", "-sha256", "-sign", str(run_priv), str(subject_path)]).stdout
    body_obj = {
        "apiVersion": "0.0.1",
        "kind": "hashedrekord",
        "spec": {
            "data": {"hash": {"algorithm": "sha256", "value": subject_sha}},
            "signature": {
                "content": base64.b64encode(art_sig).decode("ascii"),
                "publicKey": {"content": base64.b64encode(run_pub.read_bytes()).decode("ascii")},
            },
        },
    }
    body_bytes = json.dumps(body_obj, sort_keys=True, separators=(",", ":")).encode("utf-8")
    body_b64 = base64.b64encode(body_bytes).decode("ascii")
    rekor_der = run(["openssl", "pkey", "-pubin", "-in", str(rekor_pub), "-outform", "DER"]).stdout
    log_id = hashlib.sha256(rekor_der).hexdigest()

    set_payload = json.dumps(
        {
            "body": body_b64,
            "integratedTime": integrated_time,
            "logID": log_id,
            "logIndex": log_index,
        },
        sort_keys=True,
        separators=(",", ":"),
    ).encode("utf-8")
    with tempfile.NamedTemporaryFile(delete=False) as tfh:
        tfh.write(set_payload)
        set_file = tfh.name
    try:
        set_sig = run(["openssl", "dgst", "-sha256", "-sign", str(rekor_priv), set_file]).stdout
    finally:
        os.unlink(set_file)

    # Single-leaf Merkle tree (treeSize=1, logIndex=0, hashes=[])
    leaf_hash = hashlib.sha256(b"\x00" + body_bytes).digest()
    root_hex = leaf_hash.hex()
    note_body = f"rekor.sigstore.dev - test\n1\n{base64.b64encode(leaf_hash).decode('ascii')}"
    with tempfile.NamedTemporaryFile(delete=False) as nfh:
        nfh.write((note_body + "\n").encode("utf-8"))
        note_file = nfh.name
    try:
        note_sig = run(["openssl", "dgst", "-sha256", "-sign", str(rekor_priv), note_file]).stdout
    finally:
        os.unlink(note_file)
    checkpoint_sig_b64 = base64.b64encode(b"\x01\x02\x03\x04" + note_sig).decode("ascii")
    checkpoint = f"{note_body}\n\n\u2014 rekor.sigstore.dev {checkpoint_sig_b64}\n"

    return {
        f"test-uuid-{log_index}": {
            "body": body_b64,
            "integratedTime": integrated_time,
            "logID": log_id,
            "logIndex": log_index,
            "verification": {
                "inclusionProof": {
                    "checkpoint": checkpoint,
                    "hashes": [],
                    "logIndex": 0,
                    "rootHash": root_hex,
                    "treeSize": 1,
                },
                "signedEntryTimestamp": base64.b64encode(set_sig).decode("ascii"),
            },
        }
    }


class TestCleanroomProvenanceVerifier(unittest.TestCase):
    def test_scrub_text_redacts_secrets_and_strips_url_queries(self):
        sample = (
            "Authorization: Bearer supersecretvalue123456789012345678 "
            "X-Gtwy-Client-Secret: mysecretval "
            "https://login.pst.oneidfederation.ehealthontario.ca/oidc/authorize?code=abc&state=xyz#frag"
        )
        scrubbed = EXPORTER.scrub_text(sample)
        self.assertNotIn("supersecretvalue", scrubbed)
        self.assertNotIn("mysecretval", scrubbed)
        self.assertNotIn("code=abc", scrubbed)
        self.assertNotIn("#frag", scrubbed)
        self.assertIn("https://login.pst.oneidfederation.ehealthontario.ca/oidc/authorize", scrubbed)

    def test_rfc6962_merkle_inclusion_two_leaves(self):
        h0 = hashlib.sha256(b"\x00leaf0").digest()
        h1 = hashlib.sha256(b"\x00leaf1").digest()
        root = hashlib.sha256(b"\x01" + h0 + h1).digest()
        self.assertEqual(VERIFIER.compute_rfc6962_root(h0, 0, 2, [h1.hex()]), root)
        self.assertEqual(VERIFIER.compute_rfc6962_root(h1, 1, 2, [h0.hex()]), root)

    def test_rekor_verification_accepts_valid_and_rejects_tampered_subject(self):
        with tempfile.TemporaryDirectory() as td:
            tmp = Path(td)
            keys = make_self_signed_tsa_and_rekor_keys(tmp)
            subj = tmp / "subject.sha256"
            subj.write_text("oneid-6440-preflight-v1\nslice=a\n", encoding="utf-8")
            bundle_path = tmp / "bundle.sigstore.json"
            bundle = make_synthetic_rekor_entry(
                subj, keys["run_priv"], keys["run_pub"], keys["rekor_priv"], keys["rekor_pub"], 100, 1796000000
            )
            bundle_path.write_text(json.dumps(bundle), encoding="utf-8")
            manifest = {
                "authorizedSealSigners": {
                    "runPubkeySha256": hashlib.sha256(keys["run_pub"].read_bytes()).hexdigest(),
                    "authorizedOidcSigners": [],
                }
            }
            idx, ts = VERIFIER.verify_rekor_bundle(bundle_path, subj, keys["run_pub"], keys["rekor_pub"], manifest)
            self.assertEqual(idx, 100)
            self.assertEqual(ts, 1796000000)

            # Tamper subject bytes -> verification must fail closed
            subj.write_text("oneid-6440-preflight-v1\nslice=a\ntampered\n", encoding="utf-8")
            with self.assertRaises(ValueError):
                VERIFIER.verify_rekor_bundle(bundle_path, subj, keys["run_pub"], keys["rekor_pub"], manifest)

    def test_prohibited_command_and_secret_detection(self):
        errs: list[str] = []
        disallowed_cmd = " ".join(["gh", "issue", "view", "6440"])
        VERIFIER.check_text_for_violations(disallowed_cmd, "ledger:1", errs)
        self.assertTrue(any("prohibited command" in e for e in errs))

        errs2: list[str] = []
        VERIFIER.check_text_for_violations("curl https://example.com/x", "ledger:2", errs2, phase2_locked=True)
        self.assertTrue(any("live web fetch" in e for e in errs2))

        errs3: list[str] = []
        fake_key = "-----BEGIN " + "EC PRIVATE KEY-----"
        VERIFIER.check_text_for_violations(fake_key, "tx:1", errs3)
        self.assertTrue(any("secret/credential leak" in e for e in errs3))

    def test_url_allowlist_enforces_hosts_and_strips_queries(self):
        errs: list[str] = []
        VERIFIER.check_url_allowlist("https://rekor.sigstore.dev/api/v1/log/entries", "ok", errs)
        self.assertEqual(errs, [])

        VERIFIER.check_url_allowlist("https://rekor.sigstore.dev/api?foo=bar", "q", errs)
        self.assertEqual(len(errs), 1)

        errs2: list[str] = []
        VERIFIER.check_url_allowlist("https://evil.example.org/fork", "badhost", errs2)
        self.assertEqual(len(errs2), 1)

    def test_header_and_license_gate_rejects_missing_header_and_disallowed_marker(self):
        with tempfile.TemporaryDirectory() as td:
            repo = Path(td)
            run(["git", "init", "-q"], cwd=repo)
            run(["git", "config", "user.name", "Test"], cwd=repo)
            run(["git", "config", "user.email", "test@example.com"], cwd=repo)
            (repo / "README.md").write_text("base\n", encoding="utf-8")
            run(["git", "add", "README.md"], cwd=repo)
            run(["git", "commit", "-q", "-m", "base"], cwd=repo)
            base_sha = run(["git", "rev-parse", "HEAD"], cwd=repo).stdout.decode().strip()

            good_src = repo / "src/main/java/Good.java"
            good_src.parent.mkdir(parents=True, exist_ok=True)
            good_src.write_text("// SPDX-License-Identifier: GPL-2.0-or-later\nclass Good {}\n", encoding="utf-8")

            bad_src = repo / "src/main/java/Bad.java"
            bad_src.write_text("class Bad {}\n", encoding="utf-8")

            tainted_doc = repo / "docs/tainted.md"
            tainted_doc.parent.mkdir(parents=True, exist_ok=True)
            tainted_doc.write_text("License: " + "GPL-2.0" + "-only\n", encoding="utf-8")

            run(["git", "add", "-A"], cwd=repo)
            run(["git", "commit", "-q", "-m", "feat: add files\n\nSigned-off-by: Test <test@example.com>"], cwd=repo)

            errs: list[str] = []
            VERIFIER.verify_headers_and_licenses(repo, base_sha, "HEAD", errs)
            self.assertTrue(any("Bad.java" in e and "missing CARLOS" in e for e in errs), errs)
            self.assertTrue(any("tainted.md" in e for e in errs), errs)
            self.assertFalse(any("Good.java" in e for e in errs), errs)

    def test_exporter_fails_closed_when_staged_file_missing_from_monitor(self):
        with tempfile.TemporaryDirectory() as td:
            repo = Path(td)
            run(["git", "init", "-q"], cwd=repo)
            run(["git", "config", "user.name", "Test"], cwd=repo)
            run(["git", "config", "user.email", "test@example.com"], cwd=repo)
            (repo / "base.txt").write_text("base\n", encoding="utf-8")
            run(["git", "add", "base.txt"], cwd=repo)
            run(["git", "commit", "-q", "-m", "base"], cwd=repo)
            base_sha = run(["git", "rev-parse", "HEAD"], cwd=repo).stdout.decode().strip()

            (repo / "untracked_in_monitor.txt").write_text("new\n", encoding="utf-8")
            run(["git", "add", "untracked_in_monitor.txt"], cwd=repo)

            logs_dir = repo / "_logs"
            logs_dir.mkdir()
            (logs_dir / "slice-a-file-events.jsonl").write_text(
                json.dumps({"ts": "2026-12-05T00:00:00Z", "tool": "workspace_file_monitor", "event": "watch_started"}) + "\n",
                encoding="utf-8",
            )
            out_dir = repo / "_out"
            proc = subprocess.run(
                [
                    sys.executable, str(EXPORTER_PATH),
                    "--repo-root", str(repo),
                    "--slice", "a",
                    "--slice-base-sha", base_sha,
                    "--mode", "REMOTE_VM_SANDBOX_CAPTURE",
                    "--logs-dir", str(logs_dir),
                    "--out-dir", str(out_dir),
                ],
                capture_output=True,
                text=True,
            )
            self.assertNotEqual(proc.returncode, 0)
            self.assertIn("FAIL-CLOSED", proc.stderr)

    def test_additive_run_key_rotation_respects_slice_scope_and_base_sha(self):
        with tempfile.TemporaryDirectory() as td:
            tmp = Path(td)
            keys1 = make_self_signed_tsa_and_rekor_keys(tmp)
            r2_priv = tmp / "r2.key"
            r2_pub = tmp / "cleanroom-run-pubkey-r2.pem"
            run(["openssl", "genpkey", "-algorithm", "EC", "-pkeyopt", "ec_paramgen_curve:P-256", "-out", str(r2_priv)])
            run(["openssl", "pkey", "-in", str(r2_priv), "-pubout", "-out", str(r2_pub)])
            (tmp / "cleanroom-run-pubkey.pem").write_bytes(keys1["run_pub"].read_bytes())
            (tmp / "allowed-commit-signers").write_text("", encoding="utf-8")
            (tmp / "allowed-commit-signers-r2").write_text("", encoding="utf-8")
            base_sha = "a" * 40
            manifest = {
                "baseSha": base_sha,
                "authorizedSealSigners": {
                    "runPubkeySha256": hashlib.sha256(keys1["run_pub"].read_bytes()).hexdigest(),
                    "authorizedOidcSigners": [],
                },
            }
            (tmp / "cleanroom-run-key-r2.json").write_text(
                json.dumps({
                    "baseSha": base_sha,
                    "runPubkeyFile": "cleanroom-run-pubkey-r2.pem",
                    "runPubkeySha256": hashlib.sha256(r2_pub.read_bytes()).hexdigest(),
                    "allowedCommitSignersFile": "allowed-commit-signers-r2",
                    "appliesToSlices": ["b", "c"],
                }),
                encoding="utf-8",
            )
            errs: list[str] = []
            run_keys, signers = VERIFIER.load_authorized_run_keys(tmp, manifest, errs)
            self.assertEqual(errs, [])
            self.assertEqual(len(run_keys), 2)
            self.assertEqual(len(signers), 2)

            subj = tmp / "subject.sha256"
            subj.write_text("oneid-6440-preflight-v1\nslice=b\n", encoding="utf-8")
            bundle_path = tmp / "r2-bundle.sigstore.json"
            bundle = make_synthetic_rekor_entry(
                subj, r2_priv, r2_pub, keys1["rekor_priv"], keys1["rekor_pub"], 200, 1796000100
            )
            bundle_path.write_text(json.dumps(bundle), encoding="utf-8")

            # Authorized for slice 'b'
            idx, ts = VERIFIER.verify_rekor_bundle(
                bundle_path, subj, tmp / "cleanroom-run-pubkey.pem",
                keys1["rekor_pub"], manifest, slice_id="b", authorized_run_keys=run_keys,
            )
            self.assertEqual((idx, ts), (200, 1796000100))

            # Refused for slice 'a' (r2 key only authorized for b..c)
            with self.assertRaises(ValueError):
                VERIFIER.verify_rekor_bundle(
                    bundle_path, subj, tmp / "cleanroom-run-pubkey.pem",
                    keys1["rekor_pub"], manifest, slice_id="a", authorized_run_keys=run_keys,
                )


    def test_pinned_github_webflow_gpg_key_validates_sha256_and_rejects_tamper(self):
        with tempfile.TemporaryDirectory() as td:
            tmp = Path(td)
            gpg_pub = tmp / "github-webflow-pubkey.asc"
            gpg_pub.write_text("-----BEGIN PGP PUBLIC KEY BLOCK-----\nTEST\n-----END PGP PUBLIC KEY BLOCK-----\n", encoding="utf-8")
            good_sha = hashlib.sha256(gpg_pub.read_bytes()).hexdigest()
            base_sha = "b" * 40
            manifest = {"baseSha": base_sha}
            desc = tmp / "cleanroom-run-key-r3.json"
            desc.write_text(
                json.dumps({
                    "baseSha": base_sha,
                    "githubWebFlowGpgPubkeyFile": "github-webflow-pubkey.asc",
                    "githubWebFlowGpgPubkeySha256": good_sha,
                }),
                encoding="utf-8",
            )
            errs: list[str] = []
            loaded = VERIFIER.load_pinned_github_webflow_keys(tmp, manifest, errs)
            self.assertEqual(errs, [])
            self.assertEqual(loaded, [gpg_pub])

            # Tampering with pinned key must fail closed
            gpg_pub.write_text("TAMPERED", encoding="utf-8")
            errs2: list[str] = []
            loaded2 = VERIFIER.load_pinned_github_webflow_keys(tmp, manifest, errs2)
            self.assertEqual(loaded2, [])
            self.assertTrue(any("SHA-256 does not match" in e for e in errs2))


if __name__ == "__main__":
    unittest.main()
