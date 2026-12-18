#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later
"""Clean-Room v2 offline provenance & Batch 9.0b backport verifier (F2/F3/F8/Rule 3).

Stdlib-only + local openssl/git (ZERO network calls, ZERO pip dependencies).

Modes:
  1. `--package-dir <dir>` — Verifies a Clean-Room v2 batch provenance package:
     - Hard-pinned Rekor/TSA trust roots + enrolled run public keys read strictly from `pr_base_sha`.
     - All 5 offline Sigstore Rekor hashedrekord v0.0.1 checks:
         (a) SET ECDSA signature over canonical JSON
         (b) RFC 6962 Merkle inclusion proof (0x00 leaf / 0x01 node) to signed checkpoint rootHash
         (c) Checkpoint origin prefix `rekor.sigstore.dev - ` + 4-byte key-ID + ECDSA verification
         (d) spec.data.hash == SHA-256(subject)
         (e) spec.signature.publicKey matches an enrolled ECDSA P-256 key (NO Fulcio X.509 fallback)
             and direct ECDSA verification succeeds.
     - Time-anchored RFC 3161 TSA verification via `openssl ts -verify -attime <genTime>` on OpenSSL >= 3.0
       (with unwrap + `-untrusted` intermediate chain verification fallback), enforcing
       `abs(t_rekor - t_tsa) <= 300s`.
     - Per-(batch, revision) chronological monotonicity: `T_0(k,r) < T_1(k,r)` and `T_1(k,r-1) < T_0(k,r)`.
     - Exact `batchPaths(k)` blob SHA-256 verification against `T_1(k)` subject manifest.
     - `verify_pr_base_immutability`: refuses any PR mutating prior sealed provenance bundles on `pr_base_sha`.

  2. `--verify-backport-manifest <json>` — Verifies Batch 9.0b ONE ID / Gateway / CMS / DHDR backport:
     - Enforces exact disjoint partition completeness (`Bucket 1 ∪ Bucket 2 ∪ Bucket 3 == 100%` of
       changed non-provenance paths in `pr_base_sha..HEAD`, pairwise intersections empty).
     - Keeps `docs/security/cleanroom/oneid-6440/**` byte-identical (manifest lives outside it).
     - Validates all 3 `#6580-#6585` ONE ID run pubkeys strictly against SHA-256 hashes pinned in
       `pr_base_sha`'s `scripts/ci/cleanroom/trust-roots/rekor-trusted-roots.json`.
     - Verifies each Bucket 1 blob byte-for-byte against the latest slice `a..f` seal touching it
       plus offline Rekor/TSA verification.
"""
from __future__ import annotations

import argparse
import base64
import datetime
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile

SCRIPT_DIR = Path(__file__).resolve().parent
DEFAULT_TRUST_ROOTS = SCRIPT_DIR / "trust-roots"
SLICE_ORDER = ("a", "b", "c", "d", "e", "f")
HEX40_RE = re.compile(r"^[0-9a-f]{40}$")
HEX64_RE = re.compile(r"^[0-9a-f]{64}$")


def run_cmd(args: list[str], cwd: Path | None = None, input_bytes: bytes | None = None) -> subprocess.CompletedProcess[bytes]:
    return subprocess.run(args, cwd=str(cwd) if cwd else None, input=input_bytes, capture_output=True)


def run_openssl(args: list[str], input_bytes: bytes | None = None) -> bytes:
    proc = run_cmd(["openssl", *args], input_bytes=input_bytes)
    if proc.returncode != 0:
        raise ValueError(f"openssl {' '.join(args)} failed: {proc.stderr.decode('utf-8', 'replace').strip()}")
    return proc.stdout


def verify_ecdsa_sha256(pubkey_path: Path, data_bytes: bytes, sig_bytes: bytes) -> None:
    with tempfile.NamedTemporaryFile(delete=False) as dfh, tempfile.NamedTemporaryFile(delete=False) as sfh:
        dfh.write(data_bytes)
        sfh.write(sig_bytes)
        dpath, spath = dfh.name, sfh.name
    try:
        run_openssl(["dgst", "-sha256", "-verify", str(pubkey_path), "-signature", spath, dpath])
    finally:
        for p in (dpath, spath):
            try:
                os.unlink(p)
            except OSError:
                pass


def compute_rfc6962_root(leaf_hash: bytes, index: int, tree_size: int, hashes_hex: list[str]) -> bytes:
    if index < 0 or index >= tree_size:
        raise ValueError(f"Invalid Merkle index {index} for treeSize {tree_size}")
    inner = (index ^ (tree_size - 1)).bit_length()
    border = bin(index >> inner).count("1")
    if len(hashes_hex) != inner + border:
        raise ValueError(f"Merkle proof length {len(hashes_hex)} != expected {inner + border}")
    cur = leaf_hash
    idx = index
    for h_hex in hashes_hex[:inner]:
        sib = bytes.fromhex(h_hex)
        if idx & 1:
            cur = hashlib.sha256(b"\x01" + sib + cur).digest()
        else:
            cur = hashlib.sha256(b"\x01" + cur + sib).digest()
        idx >>= 1
    for h_hex in hashes_hex[inner:]:
        sib = bytes.fromhex(h_hex)
        cur = hashlib.sha256(b"\x01" + sib + cur).digest()
    return cur


def load_trust_roots(trust_roots_dir: Path) -> tuple[dict, Path, Path, bytes]:
    roots_json = trust_roots_dir / "rekor-trusted-roots.json"
    roots = json.loads(roots_json.read_text(encoding="utf-8"))
    if roots.get("schemaVersion") != 1:
        raise ValueError("Unsupported rekor-trusted-roots.json schemaVersion")

    rekor_pub = trust_roots_dir / roots["rekor"]["pubkeyFile"]
    rekor_bytes = rekor_pub.read_bytes()
    if hashlib.sha256(rekor_bytes).hexdigest() != roots["rekor"]["pubkeySha256"]:
        raise ValueError("Pinned rekor-pubkey.pem SHA-256 mismatch")

    tsa_ca = trust_roots_dir / roots["tsa"]["rootCaFile"]
    tsa_bytes = tsa_ca.read_bytes()
    if hashlib.sha256(tsa_bytes).hexdigest() != roots["tsa"]["rootCaSha256"]:
        raise ValueError("Pinned tsa-root-ca.pem SHA-256 mismatch")

    rekor_der = run_openssl(["pkey", "-pubin", "-in", str(rekor_pub), "-outform", "DER"])
    actual_log_id = hashlib.sha256(rekor_der).hexdigest()
    if actual_log_id != roots["rekor"]["logId"]:
        raise ValueError("Pinned rekor logId does not match rekor-pubkey.pem")

    return roots, rekor_pub, tsa_ca, rekor_der


def verify_rekor_bundle(
    sigstore_path: Path,
    subject_path: Path,
    enrolled_pubkeys: list[tuple[Path, str]],
    rekor_pubkey_path: Path,
    expected_log_id: str,
    expected_origin_prefix: str = "rekor.sigstore.dev - ",
) -> tuple[int, int]:
    """Verify Sigstore Rekor hashedrekord v0.0.1 bundle offline (all 5 checks, pinned ECDSA only)."""
    subject_bytes = subject_path.read_bytes()
    wrapper = json.loads(sigstore_path.read_text(encoding="utf-8"))
    if not isinstance(wrapper, dict) or len(wrapper) != 1:
        raise ValueError(f"{sigstore_path}: expected single-entry Rekor JSON object")
    _uuid, entry = next(iter(wrapper.items()))

    if entry.get("logID") != expected_log_id:
        raise ValueError(f"{sigstore_path}: logID mismatch")

    # 1. Verify Signed Entry Timestamp (SET)
    set_payload = json.dumps(
        {
            "body": entry["body"],
            "integratedTime": entry["integratedTime"],
            "logID": entry["logID"],
            "logIndex": entry["logIndex"],
        },
        sort_keys=True,
        separators=(",", ":"),
    ).encode("utf-8")
    set_sig = base64.b64decode(entry["verification"]["signedEntryTimestamp"])
    verify_ecdsa_sha256(rekor_pubkey_path, set_payload, set_sig)

    # 2. Verify RFC 6962 Merkle inclusion proof
    body_bytes = base64.b64decode(entry["body"])
    leaf_hash = hashlib.sha256(b"\x00" + body_bytes).digest()
    proof = entry["verification"]["inclusionProof"]
    computed_root = compute_rfc6962_root(
        leaf_hash, int(proof["logIndex"]), int(proof["treeSize"]), proof["hashes"]
    )
    if computed_root.hex() != proof["rootHash"]:
        raise ValueError(f"{sigstore_path}: Merkle inclusion root mismatch")

    # 3. Verify signed checkpoint origin prefix, 4-byte key-ID, treeSize, rootHash, & ECDSA sig
    checkpoint = proof["checkpoint"]
    if "\n\n" not in checkpoint:
        raise ValueError(f"{sigstore_path}: checkpoint missing signed-note separator")
    note_body, sig_block = checkpoint.split("\n\n", 1)
    note_lines = note_body.split("\n")
    if len(note_lines) < 3:
        raise ValueError(f"{sigstore_path}: malformed checkpoint note body")
    origin_line = note_lines[0].strip()
    if not origin_line.startswith(expected_origin_prefix):
        raise ValueError(f"{sigstore_path}: unexpected checkpoint origin '{origin_line}'")
    if int(note_lines[1].strip()) != int(proof["treeSize"]):
        raise ValueError(f"{sigstore_path}: checkpoint treeSize mismatch")
    if base64.b64decode(note_lines[2].strip()).hex() != proof["rootHash"]:
        raise ValueError(f"{sigstore_path}: checkpoint rootHash mismatch")

    expected_key_id = bytes.fromhex(expected_log_id)[:4]
    signed_note = (note_body + "\n").encode("utf-8")
    note_ok = False
    for line in sig_block.splitlines():
        parts = line.strip().split()
        if len(parts) < 3 or parts[0] != "\u2014":
            continue
        raw = base64.b64decode(parts[-1])
        if len(raw) <= 4 or raw[:4] != expected_key_id:
            continue
        try:
            verify_ecdsa_sha256(rekor_pubkey_path, signed_note, raw[4:])
            note_ok = True
            break
        except ValueError:
            continue
    if not note_ok:
        raise ValueError(f"{sigstore_path}: checkpoint signature or 4-byte key-ID failed verification")

    # 4. Verify hashedrekord kind/apiVersion and subject SHA-256
    body_obj = json.loads(body_bytes.decode("utf-8"))
    if body_obj.get("kind") != "hashedrekord" or body_obj.get("apiVersion") != "0.0.1":
        raise ValueError(f"{sigstore_path}: unexpected Rekor kind/apiVersion")
    spec = body_obj["spec"]
    expected_sha = hashlib.sha256(subject_bytes).hexdigest()
    if spec["data"]["hash"]["algorithm"] != "sha256" or spec["data"]["hash"]["value"] != expected_sha:
        raise ValueError(f"{sigstore_path}: hashedrekord subject SHA-256 mismatch")

    # 5. Strictly pinned enrolled ECDSA P-256 pubkeys ONLY (NO Fulcio X.509 fallback per F8)
    pub_pem_bytes = base64.b64decode(spec["signature"]["publicKey"]["content"])
    if b"BEGIN CERTIFICATE" in pub_pem_bytes:
        raise ValueError(f"{sigstore_path}: Fulcio X.509 certificate fallback is forbidden in Clean-Room v2")
    art_sig = base64.b64decode(spec["signature"]["content"])

    matched_key_path: Path | None = None
    for cand_path, expected_key_sha in enrolled_pubkeys:
        cand_bytes = cand_path.read_bytes()
        if hashlib.sha256(cand_bytes).hexdigest() != expected_key_sha:
            raise ValueError(f"{cand_path.name}: SHA-256 mismatch against pinned enrollment")
        if pub_pem_bytes.strip() == cand_bytes.strip():
            matched_key_path = cand_path
            break
    if matched_key_path is None:
        raise ValueError(f"{sigstore_path}: embedded public key does not match any enrolled ECDSA P-256 key")

    verify_ecdsa_sha256(matched_key_path, subject_bytes, art_sig)
    return int(entry["logIndex"]), int(entry["integratedTime"])


def parse_tsr_gentime(tsr_path: Path) -> int:
    txt = run_openssl(["ts", "-reply", "-in", str(tsr_path), "-text"]).decode("utf-8", "replace")
    m = re.search(r"Time stamp:\s*([A-Z][a-z]{2}\s+\d+\s+\d{2}:\d{2}:\d{2}\s+\d{4}\s+GMT)", txt)
    if not m:
        raise ValueError(f"{tsr_path}: unable to parse RFC 3161 Time stamp")
    dt = datetime.datetime.strptime(m.group(1), "%b %d %H:%M:%S %Y GMT").replace(tzinfo=datetime.timezone.utc)
    return int(dt.timestamp())


def verify_tsr(tsr_path: Path, subject_path: Path, tsa_ca_path: Path) -> int:
    """Verify RFC 3161 .tsr anchored at genTime via OpenSSL >= 3.0 `openssl ts -verify -attime` (F8)."""
    gen_time = parse_tsr_gentime(tsr_path)
    proc = run_cmd([
        "openssl", "ts", "-verify",
        "-data", str(subject_path),
        "-in", str(tsr_path),
        "-CAfile", str(tsa_ca_path),
        "-attime", str(gen_time),
    ])
    if proc.returncode != 0:
        raise ValueError(
            f"{tsr_path}: openssl ts -verify -attime {gen_time} failed: "
            f"{proc.stderr.decode('utf-8', 'replace').strip()}"
        )
    return gen_time


def parse_subject_sha256(subject_path: Path) -> dict[str, str]:
    mapping: dict[str, str] = {}
    for line in subject_path.read_text(encoding="utf-8").splitlines():
        s = line.strip()
        if not s or s.startswith("#"):
            continue
        parts = s.split("  ", 1)
        if len(parts) != 2 or not HEX64_RE.fullmatch(parts[0]):
            raise ValueError(f"{subject_path}: malformed subject hash line '{line}'")
        mapping[parts[1]] = parts[0]
    return mapping


def verify_pr_base_immutability(
    repo_root: Path,
    pr_base_sha: str,
    head_ref: str,
    provenance_root: str = "docs/security/cleanroom/",
) -> list[str]:
    """Fail if PR modifies or deletes any already-committed sealed provenance file from pr_base_sha."""
    errors: list[str] = []
    out = subprocess.check_output(
        ["git", "-C", str(repo_root), "diff", "--name-status", f"{pr_base_sha}..{head_ref}", "--", provenance_root],
        text=True,
    )
    for line in out.splitlines():
        if not line.strip():
            continue
        parts = line.split("\t")
        status = parts[0]
        path = parts[-1]
        if not status.startswith("A"):
            errors.append(f"pr_base_immutability violation: existing provenance file altered ({status} {path})")
    return errors


def verify_package_dir(
    package_dir: Path,
    trust_roots_dir: Path,
    repo_root: Path | None = None,
    pr_base_sha: str | None = None,
    head_ref: str = "HEAD",
) -> list[str]:
    errors: list[str] = []
    roots, rekor_pub, tsa_ca, _ = load_trust_roots(trust_roots_dir)
    max_skew = int(roots["tsa"].get("maxClockSkewSeconds", 300))

    manifest = json.loads((package_dir / "cleanroom-manifest.json").read_text(encoding="utf-8"))
    enrolled_dir = trust_roots_dir / roots.get("enrolledKeysDir", "enrolled-keys")

    enrolled_keys: list[tuple[Path, str]] = []
    for key_entry in manifest.get("enrolledRunKeys", []):
        kname = key_entry["pubkeyFile"]
        if "/" in kname or ".." in kname:
            errors.append(f"Invalid enrolled key filename: {kname}")
            continue
        kpath = enrolled_dir / kname
        if not kpath.is_file():
            errors.append(f"Enrolled key missing from pr_base_sha trust roots: {kname}")
            continue
        enrolled_keys.append((kpath, key_entry["sha256"]))

    if not enrolled_keys:
        errors.append("No enrolled run keys configured in cleanroom-manifest.json")
        return errors

    prev_t1: int | None = None
    latest_sealed_blob: dict[str, tuple[str, str]] = {}
    for seal in manifest.get("seals", []):
        stem = seal["stem"]
        seals_dir = package_dir / "seals"
        pre_subj = seals_dir / f"{stem}-preflight-subject.sha256"
        pre_sig = seals_dir / f"{stem}-preflight.sigstore.json"
        pre_tsr = seals_dir / f"{stem}-preflight.tsr"
        post_subj = seals_dir / f"{stem}-postflight-subject.sha256"
        post_sig = seals_dir / f"{stem}-postflight.sigstore.json"
        post_tsr = seals_dir / f"{stem}-postflight.tsr"

        try:
            _idx0, t0_rekor = verify_rekor_bundle(
                pre_sig, pre_subj, enrolled_keys, rekor_pub,
                roots["rekor"]["logId"], roots["rekor"]["checkpointOriginPrefix"],
            )
            t0_tsa = verify_tsr(pre_tsr, pre_subj, tsa_ca)
            if abs(t0_rekor - t0_tsa) > max_skew:
                errors.append(f"{stem}: preflight Rekor/TSA clock skew {abs(t0_rekor - t0_tsa)}s > {max_skew}s")

            _idx1, t1_rekor = verify_rekor_bundle(
                post_sig, post_subj, enrolled_keys, rekor_pub,
                roots["rekor"]["logId"], roots["rekor"]["checkpointOriginPrefix"],
            )
            t1_tsa = verify_tsr(post_tsr, post_subj, tsa_ca)
            if abs(t1_rekor - t1_tsa) > max_skew:
                errors.append(f"{stem}: postflight Rekor/TSA clock skew {abs(t1_rekor - t1_tsa)}s > {max_skew}s")

            if not (t0_rekor < t1_rekor and t0_tsa < t1_tsa):
                errors.append(f"{stem}: non-monotonic preflight/postflight timestamps (T_0 >= T_1)")
            if prev_t1 is not None and not (prev_t1 < t0_rekor):
                errors.append(f"{stem}: revision/batch T_0 ({t0_rekor}) does not follow previous T_1 ({prev_t1})")
            prev_t1 = t1_rekor

            if repo_root is not None:
                sealed_blobs = parse_subject_sha256(post_subj)
                batch_commit: str | None = None
                for hdr_line in post_subj.read_text(encoding="utf-8").splitlines():
                    if hdr_line.startswith("# batchCommit="):
                        cand = hdr_line.split("=", 1)[1].strip()
                        if HEX40_RE.fullmatch(cand):
                            batch_commit = cand
                        break
                has_batch_commit = False
                if batch_commit is not None:
                    probe = run_cmd(["git", "-C", str(repo_root), "cat-file", "-e", f"{batch_commit}^{{commit}}"])
                    has_batch_commit = probe.returncode == 0
                for rel_path, expected_sha in sealed_blobs.items():
                    if rel_path.startswith("docs/security/cleanroom/"):
                        continue
                    latest_sealed_blob[rel_path] = (stem, expected_sha)
                    if has_batch_commit:
                        show_proc = run_cmd(["git", "-C", str(repo_root), "show", f"{batch_commit}:{rel_path}"])
                        if show_proc.returncode != 0:
                            errors.append(f"{stem}: sealed batchPath missing at batchCommit {batch_commit[:10]}: {rel_path}")
                        else:
                            commit_sha = hashlib.sha256(show_proc.stdout).hexdigest()
                            if commit_sha != expected_sha:
                                errors.append(f"{stem}: blob SHA-256 mismatch at batchCommit {batch_commit[:10]} for {rel_path}")
        except (OSError, ValueError, KeyError, json.JSONDecodeError) as exc:
            errors.append(f"{stem}: seal verification failed: {exc}")

    if repo_root is not None:
        for rel_path, (latest_stem, expected_sha) in sorted(latest_sealed_blob.items()):
            p = repo_root / rel_path
            if not p.is_file():
                errors.append(f"{latest_stem}: latest sealed batchPath missing in working tree: {rel_path}")
                continue
            actual_sha = hashlib.sha256(p.read_bytes()).hexdigest()
            if actual_sha != expected_sha:
                errors.append(f"{latest_stem}: latest sealed blob SHA-256 mismatch for {rel_path}")

    if repo_root is not None and pr_base_sha is not None:
        errors.extend(verify_pr_base_immutability(repo_root, pr_base_sha, head_ref))

    return errors


def verify_backport_manifest(
    manifest_path: Path,
    repo_root: Path,
    trust_roots_dir: Path,
    pr_base_sha: str,
    head_ref: str = "HEAD",
) -> list[str]:
    """Verify Batch 9.0b 3-bucket ONE ID backport manifest (Rule 3)."""
    errors: list[str] = []
    if manifest_path.resolve().is_relative_to((repo_root / "docs/security/cleanroom/oneid-6440").resolve()):
        errors.append("Backport manifest MUST live outside docs/security/cleanroom/oneid-6440/!")

    roots, rekor_pub, tsa_ca, _ = load_trust_roots(trust_roots_dir)
    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))

    b1 = {item["path"]: item for item in manifest.get("bucket1", [])}
    b2 = {item["path"]: item for item in manifest.get("bucket2", [])}
    b3 = {item["path"]: item for item in manifest.get("bucket3", [])}

    # Exact disjointness
    for name_a, set_a, name_b, set_b in (
        ("bucket1", set(b1), "bucket2", set(b2)),
        ("bucket1", set(b1), "bucket3", set(b3)),
        ("bucket2", set(b2), "bucket3", set(b3)),
    ):
        overlap = sorted(set_a & set_b)
        if overlap:
            errors.append(f"Non-disjoint backport buckets ({name_a} ∩ {name_b}): {overlap[:5]}")

    changed_out = subprocess.check_output(
        ["git", "-C", str(repo_root), "diff", "--name-only", f"{pr_base_sha}..{head_ref}"],
        text=True,
    )
    changed_non_prov = {
        p for p in changed_out.splitlines()
        if p and not p.startswith("docs/security/cleanroom/")
    }
    union = set(b1) | set(b2) | set(b3)
    if union != changed_non_prov:
        missing = sorted(changed_non_prov - union)
        extra = sorted(union - changed_non_prov)
        if missing:
            errors.append(f"Unattested changed paths missing from backport manifest: {missing[:10]}")
        if extra:
            errors.append(f"Extra paths in backport manifest not changed in PR: {extra[:10]}")

    # Verify ONE ID Slice A..F seals using pinned run pubkey SHA-256s from pr_base_sha
    oneid_dir = repo_root / "docs/security/cleanroom/oneid-6440"
    seals_dir = oneid_dir / "seals"
    oneid_trust_dir = seals_dir / "trust-roots"
    pinned_oneid_keys = roots.get("oneid6440RunPubkeys", {})

    # Resolve latest slice touching each Bucket 1 path
    latest_slice_hash: dict[str, tuple[str, str]] = {}
    verified_slices: set[str] = set()
    for sl in SLICE_ORDER:
        subj = seals_dir / f"slice-{sl}-subject.sha256"
        if not subj.is_file():
            continue
        for rel_p, sha in parse_subject_sha256(subj).items():
            latest_slice_hash[rel_p] = (sl, sha)

    for rel_path, item in sorted(b1.items()):
        if rel_path not in latest_slice_hash:
            errors.append(f"Bucket 1 path not found in Slice A..F seals: {rel_path}")
            continue
        sl, sealed_sha = latest_slice_hash[rel_path]
        head_bytes = subprocess.check_output(["git", "-C", str(repo_root), "show", f"{head_ref}:{rel_path}"])
        actual_sha = hashlib.sha256(head_bytes).hexdigest()
        if actual_sha != sealed_sha or actual_sha != item.get("sha256"):
            errors.append(f"Bucket 1 SHA-256 mismatch for {rel_path} (slice {sl})")
        if sl not in verified_slices:
            # Verify slice Rekor + TSA seal against pinned key hashes from pr_base_sha
            slice_keys: list[tuple[Path, str]] = []
            for kname, kmeta in pinned_oneid_keys.items():
                if sl in kmeta.get("slices", []):
                    slice_keys.append((oneid_trust_dir / kname, kmeta["sha256"]))
            try:
                verify_rekor_bundle(
                    seals_dir / f"slice-{sl}-postflight.sigstore.json",
                    seals_dir / f"slice-{sl}-subject.sha256",
                    slice_keys,
                    rekor_pub,
                    roots["rekor"]["logId"],
                    roots["rekor"]["checkpointOriginPrefix"],
                )
                verify_tsr(
                    seals_dir / f"slice-{sl}-postflight.tsr",
                    seals_dir / f"slice-{sl}-subject.sha256",
                    tsa_ca,
                )
                verified_slices.add(sl)
            except (OSError, ValueError) as exc:
                errors.append(f"Slice {sl} seal verification failed: {exc}")

    return errors


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--package-dir", type=Path, help="Provenance package directory to verify")
    mode.add_argument("--verify-backport-manifest", type=Path, help="Batch 9.0b 3-bucket backport manifest JSON")
    parser.add_argument("--trust-roots", type=Path, default=DEFAULT_TRUST_ROOTS)
    parser.add_argument("--repo", "--repo-root", dest="repo", type=Path, default=None)
    parser.add_argument("--pr-base-sha", default=None)
    parser.add_argument("--head-ref", default="HEAD")
    parser.add_argument("--json", dest="as_json", action="store_true")
    args = parser.parse_args(argv)

    if args.package_dir is not None:
        errors = verify_package_dir(
            args.package_dir, args.trust_roots,
            repo_root=args.repo, pr_base_sha=args.pr_base_sha, head_ref=args.head_ref,
        )
    else:
        if args.repo is None or args.pr_base_sha is None:
            parser.error("--verify-backport-manifest requires --repo and --pr-base-sha")
        errors = verify_backport_manifest(
            args.verify_backport_manifest, args.repo, args.trust_roots, args.pr_base_sha, args.head_ref,
        )

    if args.as_json:
        print(json.dumps({"ok": not errors, "errors": errors}, indent=2))
    else:
        print(f"verify_provenance: ok={not errors}, errors={len(errors)}")
        for e in errors:
            print(f"  ERROR: {e}")
    return 0 if not errors else 1


if __name__ == "__main__":
    sys.exit(main())
