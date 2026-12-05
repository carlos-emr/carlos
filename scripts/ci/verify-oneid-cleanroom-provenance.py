#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-2.0-or-later
# Copyright (C) 2026 CARLOS Contributors
"""Offline clean-room provenance verifier for Ontario ONE ID & ONE Access Gateway (Plan 6440).

Uses strictly Python 3 standard library plus runner openssl/git/ssh-keygen (zero network
calls and zero pip dependencies; safe for fork PRs and protected-branch SLSA attestation).
"""
from __future__ import annotations

import argparse
import base64
import datetime
import gzip
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile
import urllib.parse

PROVENANCE_DIR = "docs/security/cleanroom/oneid-6440"
PROVENANCE_PREFIX = PROVENANCE_DIR + "/"
HEX40_RE = re.compile(r"^[0-9a-f]{40}$")
SLICE_ORDER = ["a", "b", "c", "d", "e", "f"]

PROHIBITED_TOOLS = {
    "google_search",
    "web_search",
    "search_web",
    "browse",
    "read_url_content",
    "create_github_repository",
    "fork_github_repository",
    "detach_github_repository",
}

PROHIBITED_CMD_PATTERNS = [
    re.compile(r"\bgh\s+(?:issue|search|run|workflow|api|repo|browse|gist)\b"),
    re.compile(r"\bgh\s+pr\s+(?:view|diff|list|checks|checkout|status|comment|review|edit|merge|close)\b"),
    re.compile(r"\bgit\s+(?:blame|fetch\s+[^\n]*--unshallow|log\s+[^\n]*(?:-p|--patch|-S|-G|--follow))"),
    re.compile(r"github\.com/[^/\s]+/[^/\s]+/(?:issues|pull|discussions|commit|compare|actions)\b"),
    re.compile(r"(?:^|[\s\"'/(])(?:#6440|#3972|#3983|#6464|#6565)\b"),
]

DENYLISTED_REPO_PATHS = (
    "docs/static/javadoc/",
    "docs/unused-classes-analysis.md",
    "docs/oscar19-to-carlos-migration-plan.md",
    "database/mysql/updates/",
    "EConsult2Action.java",
    "dhirSubmission.jsp",
    "SubmittingPractitioner.java",
)

SECRET_LEAK_PATTERNS = [
    re.compile(r"\bgh[pousr]_[A-Za-z0-9_]{20,}\b"),
    re.compile(r"\bgithub_pat_[A-Za-z0-9_]{20,}\b"),
    re.compile(r"-----BEGIN [A-Z0-9 ]*PRIVATE KEY-----"),
    re.compile(r"(?i)Authorization\s*:\s*Bearer\s+(?!<REDACTED>)[A-Za-z0-9._-]{24,}"),
    re.compile(r"(?i)X-Gtwy-Client-Secret\s*:\s*(?!<REDACTED>)\S{8,}"),
]

ALLOWED_URL_HOSTS = {
    "rekor.sigstore.dev",
    "timestamp.digicert.com",
    "freetsa.org",
    "www.ontariohealth.ca",
    "ontariohealth.ca",
    "github.com",
    "localhost",
    "127.0.0.1",
    "login.oneidfederation.ehealthontario.ca",
    "login.pst.oneidfederation.ehealthontario.ca",
    "login.ppe.oneidfederation.ehealthontario.ca",
    "login.qa.oneidfederation.ehealthontario.ca",
    "login.dev.oneidfederation.ehealthontario.ca",
    "provider.ehealthontario.ca",
    "provider.pst.ehealthontario.ca",
}

COMMENT_CAPABLE_EXTS = {
    ".java", ".py", ".sh", ".sql", ".js", ".ts", ".xml", ".jsp", ".jspf", ".yml", ".yaml", ".conf",
}

# Only check new files under src/, database/, scripts/ for CARLOS GPL-2.0-or-later header.
HEADER_REQUIRED_ROOTS = ("src/", "database/", "scripts/")


def run_cmd(args: list[str], cwd: Path | None = None, input_bytes: bytes | None = None) -> subprocess.CompletedProcess[bytes]:
    return subprocess.run(args, cwd=str(cwd) if cwd else None, input=input_bytes, capture_output=True)


def run_openssl(args: list[str], input_bytes: bytes | None = None) -> bytes:
    proc = run_cmd(["openssl"] + args, input_bytes=input_bytes)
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


def load_authorized_run_keys(
    trust_dir: Path, manifest: dict, errors: list[str]
) -> tuple[list[tuple[Path, str, set[str]]], list[Path]]:
    """Load pinned primary and additive remediation-run trust keys without mutating prior trust roots."""
    primary_pub = trust_dir / "cleanroom-run-pubkey.pem"
    primary_sha = manifest["authorizedSealSigners"]["runPubkeySha256"]
    run_keys: list[tuple[Path, str, set[str]]] = [(primary_pub, primary_sha, set(SLICE_ORDER))]
    signer_files: list[Path] = [trust_dir / "allowed-commit-signers"]

    for desc_path in sorted(trust_dir.glob("cleanroom-run-key-r*.json")):
        try:
            desc = json.loads(desc_path.read_text(encoding="utf-8"))
        except (OSError, json.JSONDecodeError) as exc:
            errors.append(f"Invalid key-rotation descriptor {desc_path.name}: {exc}")
            continue
        if desc.get("baseSha") != manifest.get("baseSha"):
            errors.append(f"{desc_path.name}: baseSha mismatch against cleanroom-manifest.json")
            continue
        pub_name = str(desc.get("runPubkeyFile", ""))
        if not pub_name or "/" in pub_name or ".." in pub_name:
            errors.append(f"{desc_path.name}: invalid runPubkeyFile '{pub_name}'")
            continue
        pub_path = trust_dir / pub_name
        if not pub_path.is_file():
            errors.append(f"{desc_path.name}: missing runPubkeyFile {pub_name}")
            continue
        expected_sha = str(desc.get("runPubkeySha256", ""))
        actual_sha = hashlib.sha256(pub_path.read_bytes()).hexdigest()
        if actual_sha != expected_sha:
            errors.append(f"{desc_path.name}: {pub_name} SHA-256 does not match descriptor")
            continue
        slices = desc.get("appliesToSlices", [])
        if not isinstance(slices, list) or not slices or any(s not in SLICE_ORDER for s in slices):
            errors.append(f"{desc_path.name}: invalid appliesToSlices")
            continue
        run_keys.append((pub_path, expected_sha, set(slices)))

        signers_name = str(desc.get("allowedCommitSignersFile", ""))
        if signers_name:
            if "/" in signers_name or ".." in signers_name:
                errors.append(f"{desc_path.name}: invalid allowedCommitSignersFile '{signers_name}'")
                continue
            sp = trust_dir / signers_name
            if not sp.is_file():
                errors.append(f"{desc_path.name}: missing allowedCommitSignersFile {signers_name}")
                continue
            signer_files.append(sp)

    return run_keys, signer_files


def load_pinned_github_webflow_keys(
    trust_dir: Path, manifest: dict, errors: list[str]
) -> list[Path]:
    """Load pinned GitHub web-flow OpenPGP public keys declared in additive run descriptors."""
    gpg_files: list[Path] = []
    for desc_path in sorted(trust_dir.glob("cleanroom-run-key-r*.json")):
        try:
            desc = json.loads(desc_path.read_text(encoding="utf-8"))
        except (OSError, json.JSONDecodeError):
            continue
        if desc.get("baseSha") != manifest.get("baseSha"):
            continue
        gpg_name = str(desc.get("githubWebFlowGpgPubkeyFile", ""))
        if not gpg_name:
            continue
        if "/" in gpg_name or ".." in gpg_name:
            errors.append(f"{desc_path.name}: invalid githubWebFlowGpgPubkeyFile '{gpg_name}'")
            continue
        gpg_path = trust_dir / gpg_name
        if not gpg_path.is_file():
            errors.append(f"{desc_path.name}: missing githubWebFlowGpgPubkeyFile {gpg_name}")
            continue
        expected_sha = str(desc.get("githubWebFlowGpgPubkeySha256", ""))
        actual_sha = hashlib.sha256(gpg_path.read_bytes()).hexdigest()
        if actual_sha != expected_sha:
            errors.append(f"{desc_path.name}: {gpg_name} SHA-256 does not match descriptor")
            continue
        gpg_files.append(gpg_path)
    return gpg_files


def verify_rekor_bundle(
    sigstore_path: Path,
    subject_path: Path,
    run_pubkey_path: Path,
    rekor_pubkey_path: Path,
    manifest: dict,
    slice_id: str | None = None,
    authorized_run_keys: list[tuple[Path, str, set[str]]] | None = None,
) -> tuple[int, int]:
    """Verify Sigstore Rekor hashedrekord v0.0.1 entry offline; returns (log_index, integrated_time)."""
    subject_bytes = subject_path.read_bytes()
    wrapper = json.loads(sigstore_path.read_text(encoding="utf-8"))
    if not isinstance(wrapper, dict) or len(wrapper) != 1:
        raise ValueError(f"{sigstore_path}: expected single-entry Rekor JSON object")
    _uuid, entry = next(iter(wrapper.items()))

    rekor_der = run_openssl(["pkey", "-pubin", "-in", str(rekor_pubkey_path), "-outform", "DER"])
    expected_log_id = hashlib.sha256(rekor_der).hexdigest()
    if entry.get("logID") != expected_log_id:
        raise ValueError(f"{sigstore_path}: logID mismatch")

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

    body_bytes = base64.b64decode(entry["body"])
    leaf_hash = hashlib.sha256(b"\x00" + body_bytes).digest()
    proof = entry["verification"]["inclusionProof"]
    computed_root = compute_rfc6962_root(
        leaf_hash, int(proof["logIndex"]), int(proof["treeSize"]), proof["hashes"]
    )
    if computed_root.hex() != proof["rootHash"]:
        raise ValueError(f"{sigstore_path}: Merkle inclusion root mismatch")

    checkpoint = proof["checkpoint"]
    if "\n\n" not in checkpoint:
        raise ValueError(f"{sigstore_path}: checkpoint missing signed-note separator")
    note_body, sig_block = checkpoint.split("\n\n", 1)
    note_lines = note_body.split("\n")
    if len(note_lines) < 3:
        raise ValueError(f"{sigstore_path}: malformed checkpoint note body")
    if int(note_lines[1].strip()) != int(proof["treeSize"]):
        raise ValueError(f"{sigstore_path}: checkpoint treeSize mismatch")
    if base64.b64decode(note_lines[2].strip()).hex() != proof["rootHash"]:
        raise ValueError(f"{sigstore_path}: checkpoint rootHash mismatch")
    signed_note = (note_body + "\n").encode("utf-8")
    note_ok = False
    for line in sig_block.splitlines():
        parts = line.strip().split()
        if len(parts) < 3:
            continue
        raw = base64.b64decode(parts[-1])
        if len(raw) <= 4:
            continue
        try:
            verify_ecdsa_sha256(rekor_pubkey_path, signed_note, raw[4:])
            note_ok = True
            break
        except ValueError:
            continue
    if not note_ok:
        raise ValueError(f"{sigstore_path}: checkpoint signature failed verification")

    body_obj = json.loads(body_bytes.decode("utf-8"))
    if body_obj.get("kind") != "hashedrekord" or body_obj.get("apiVersion") != "0.0.1":
        raise ValueError(f"{sigstore_path}: unexpected Rekor kind/apiVersion")
    spec = body_obj["spec"]
    expected_sha = hashlib.sha256(subject_bytes).hexdigest()
    if spec["data"]["hash"]["algorithm"] != "sha256" or spec["data"]["hash"]["value"] != expected_sha:
        raise ValueError(f"{sigstore_path}: hashedrekord subject SHA-256 mismatch")

    pub_pem_bytes = base64.b64decode(spec["signature"]["publicKey"]["content"])
    art_sig = base64.b64decode(spec["signature"]["content"])

    candidates = authorized_run_keys or [
        (run_pubkey_path, manifest["authorizedSealSigners"]["runPubkeySha256"], set(SLICE_ORDER))
    ]
    matched_key_path: Path | None = None
    for cand_path, cand_sha, cand_slices in candidates:
        cand_bytes = cand_path.read_bytes()
        if hashlib.sha256(cand_bytes).hexdigest() != cand_sha:
            raise ValueError(f"{cand_path.name} SHA-256 does not match pinned manifest/descriptor")
        if slice_id is not None and slice_id not in cand_slices:
            continue
        if pub_pem_bytes.strip() == cand_bytes.strip():
            matched_key_path = cand_path
            break

    if matched_key_path is not None:
        verify_ecdsa_sha256(matched_key_path, subject_bytes, art_sig)
    elif b"BEGIN CERTIFICATE" in pub_pem_bytes:
        # Fulcio X.509 keyless certificate binding check
        authorized_oidc = manifest["authorizedSealSigners"].get("authorizedOidcSigners", [])
        if not authorized_oidc:
            raise ValueError(f"{sigstore_path}: X.509 cert signer not authorized in manifest")
        with tempfile.NamedTemporaryFile(delete=False, suffix=".pem") as cfh:
            cfh.write(pub_pem_bytes)
            cert_path = cfh.name
        try:
            cert_txt = run_openssl(["x509", "-in", cert_path, "-noout", "-text"]).decode("utf-8", "replace")
            matched = any(
                (entry_auth.get("san", "") in cert_txt and entry_auth.get("issuer", "") in cert_txt)
                for entry_auth in authorized_oidc
            )
            if not matched:
                raise ValueError(f"{sigstore_path}: Fulcio cert SAN/issuer not in authorizedOidcSigners")
            pub_out = run_openssl(["x509", "-in", cert_path, "-pubkey", "-noout"])
            with tempfile.NamedTemporaryFile(delete=False, suffix=".pem") as pfh:
                pfh.write(pub_out)
                tmp_pub = Path(pfh.name)
            try:
                verify_ecdsa_sha256(tmp_pub, subject_bytes, art_sig)
            finally:
                os.unlink(tmp_pub)
        finally:
            os.unlink(cert_path)
    else:
        raise ValueError(f"{sigstore_path}: embedded public key does not match any authorized pinned run key")

    return int(entry["logIndex"]), int(entry["integratedTime"])


def verify_tsr(tsr_path: Path, subject_path: Path, tsa_ca_path: Path) -> int:
    """Verify RFC 3161 .tsr offline via openssl ts -verify and return Unix genTime."""
    run_openssl([
        "ts", "-verify",
        "-data", str(subject_path),
        "-in", str(tsr_path),
        "-CAfile", str(tsa_ca_path),
    ])
    reply_txt = run_openssl(["ts", "-reply", "-in", str(tsr_path), "-text"]).decode("utf-8", "replace")
    match = re.search(r"Time stamp:\s*([A-Za-z]{3}\s+\d+\s+\d{2}:\d{2}:\d{2}\s+\d{4})\s+GMT", reply_txt)
    if not match:
        raise ValueError(f"{tsr_path}: could not parse RFC 3161 timestamp")
    dt = datetime.datetime.strptime(match.group(1), "%b %d %H:%M:%S %Y").replace(tzinfo=datetime.timezone.utc)
    return int(dt.timestamp())


def git_diff_tree_non_provenance(repo_root: Path, base_ref: str, head_ref: str) -> list[tuple[str, str, str]]:
    """Return sorted [(status, sha256_or_DELETED, path)] outside docs/security/cleanroom/oneid-6440/."""
    proc = run_cmd(
        ["git", "diff-tree", "-r", "--name-status", "--no-renames", "-z", base_ref, head_ref],
        cwd=repo_root,
    )
    if proc.returncode != 0:
        raise ValueError(f"git diff-tree {base_ref} {head_ref} failed: {proc.stderr.decode('utf-8', 'replace')}")
    parts = [p.decode("utf-8") for p in proc.stdout.split(b"\x00") if p]
    records: list[tuple[str, str, str]] = []
    i = 0
    while i + 1 < len(parts):
        status = parts[i]
        rel_path = parts[i + 1]
        i += 2
        if rel_path.startswith(PROVENANCE_PREFIX):
            continue
        if status.startswith("D"):
            digest = "DELETED"
        else:
            blob = run_cmd(["git", "cat-file", "blob", f"{head_ref}:{rel_path}"], cwd=repo_root)
            if blob.returncode != 0:
                raise ValueError(f"git cat-file blob {head_ref}:{rel_path} failed")
            digest = hashlib.sha256(blob.stdout).hexdigest()
        records.append((status, digest, rel_path))
    records.sort(key=lambda r: r[2])
    return records


def build_preflight_subject(repo_root: Path, slice_id: str, slice_base_sha: str) -> str:
    man_rel = f"{PROVENANCE_DIR}/cleanroom-manifest.json"
    iso_rel = f"{PROVENANCE_DIR}/sessions/slice-{slice_id}-workspace-isolation.txt"
    lines = [
        "oneid-6440-preflight-v1",
        f"slice={slice_id}",
        f"slice_base_sha={slice_base_sha}",
        f"{hashlib.sha256((repo_root / man_rel).read_bytes()).hexdigest()}  {man_rel}",
        f"{hashlib.sha256((repo_root / iso_rel).read_bytes()).hexdigest()}  {iso_rel}",
    ]
    return "\n".join(lines) + "\n"


def build_postflight_subject(
    repo_root: Path,
    slice_id: str,
    slice_base_sha: str,
    head_ref: str,
    diff_base_ref: str | None = None,
) -> tuple[str, list[tuple[str, str, str]]]:
    prov_files = [
        f"{PROVENANCE_DIR}/cleanroom-manifest.json",
        f"{PROVENANCE_DIR}/sessions/slice-{slice_id}-tool-ledger.jsonl",
        f"{PROVENANCE_DIR}/sessions/slice-{slice_id}-transcript.sha256",
        f"{PROVENANCE_DIR}/sessions/slice-{slice_id}-workspace-isolation.txt",
    ]
    lines = [
        "oneid-6440-postflight-v1",
        f"slice={slice_id}",
        f"slice_base_sha={slice_base_sha}",
    ]
    for rel in sorted(prov_files):
        digest = hashlib.sha256((repo_root / rel).read_bytes()).hexdigest()
        lines.append(f"provenance {digest}  {rel}")
    tree_records = git_diff_tree_non_provenance(repo_root, diff_base_ref or slice_base_sha, head_ref)
    for status, digest, rel_path in tree_records:
        lines.append(f"tree {status} {digest}  {rel_path}")
    return "\n".join(lines) + "\n", tree_records


def parse_kv_file(path: Path) -> dict[str, str]:
    kv: dict[str, str] = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        if "=" in line:
            k, v = line.split("=", 1)
            kv[k.strip()] = v.strip()
    return kv


def read_pin_file(path: Path) -> dict[str, str]:
    kv: dict[str, str] = {}
    if not path.is_file():
        return kv
    for line in path.read_text(encoding="utf-8").splitlines():
        line = line.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        k, v = line.split("=", 1)
        kv[k.strip()] = v.strip()
    return kv


def check_text_for_violations(text: str, source_label: str, errors: list[str], phase2_locked: bool = False) -> None:
    for pat in SECRET_LEAK_PATTERNS:
        if pat.search(text):
            errors.append(f"{source_label}: potential secret/credential leak matched {pat.pattern}")
    for pat in PROHIBITED_CMD_PATTERNS:
        if pat.search(text):
            errors.append(f"{source_label}: prohibited command/reference matched {pat.pattern}")
    if phase2_locked:
        if re.search(r"\b(?:curl|wget)\s+https?://", text):
            errors.append(f"{source_label}: prohibited live web fetch during Phase 2")


def _is_rfc2606_test_host(host: str) -> bool:
    return host.endswith(".example") or host.endswith(".invalid") or host.endswith(".test") or host in (
        "example.com",
        "example.org",
        "example.net",
    )


def check_url_allowlist(url: str, source_label: str, errors: list[str]) -> None:
    parsed = urllib.parse.urlsplit(url)
    if parsed.query or parsed.fragment:
        errors.append(f"{source_label}: URL contains unstripped query/fragment: {url}")
    host = (parsed.hostname or "").lower()
    if host and host not in ALLOWED_URL_HOSTS and not _is_rfc2606_test_host(host):
        errors.append(f"{source_label}: non-allowlisted URL host '{host}' ({url})")


def verify_headers_and_licenses(
    repo_root: Path,
    base_sha: str,
    head_ref: str,
    errors: list[str],
) -> None:
    proc = run_cmd(
        ["git", "diff-tree", "-r", "--name-status", "--no-renames", "-z", base_sha, head_ref],
        cwd=repo_root,
    )
    if proc.returncode != 0:
        errors.append("Failed to compute diff-tree for license/header verification")
        return
    parts = [p.decode("utf-8") for p in proc.stdout.split(b"\x00") if p]
    i = 0
    while i + 1 < len(parts):
        status = parts[i]
        rel_path = parts[i + 1]
        i += 2
        if status.startswith("D"):
            continue
        if rel_path.startswith(PROVENANCE_PREFIX):
            continue
        blob = run_cmd(["git", "cat-file", "blob", f"{head_ref}:{rel_path}"], cwd=repo_root)
        if blob.returncode != 0:
            continue
        try:
            content = blob.stdout.decode("utf-8")
        except UnicodeDecodeError:
            continue

        if status == "A":
            # Never allow GPL-2.0-only markers in newly added files (excluding the verifier's own regex string)
            if rel_path != "scripts/ci/verify-oneid-cleanroom-provenance.py" and rel_path != "scripts/ci/test_verify_oneid_cleanroom_provenance.py":
                if "GPL-2.0-only" in content:
                    errors.append(f"{rel_path}: newly added file contains prohibited GPL-2.0-only license marker")
            ext = Path(rel_path).suffix.lower()
            if rel_path.startswith(HEADER_REQUIRED_ROOTS) and ext in COMMENT_CAPABLE_EXTS:
                head_chunk = content[:1800]
                has_spdx = "SPDX-License-Identifier: GPL-2.0-or-later" in head_chunk
                has_full_carlos = (
                    "CARLOS Contributors" in head_chunk
                    and "either version 2" in head_chunk
                    and "any later version" in head_chunk
                )
                if not (has_spdx or has_full_carlos):
                    errors.append(f"{rel_path}: missing CARLOS GPL-2.0-or-later copyright header")


def verify_commits(
    repo_root: Path,
    base_sha: str,
    head_ref: str,
    allowed_signers: Path,
    errors: list[str],
    skip_sig_check: bool = False,
    allowed_signers_files: list[Path] | None = None,
    github_webflow_gpg_files: list[Path] | None = None,
) -> list[dict]:
    rev_proc = run_cmd(["git", "rev-list", "--no-merges", "--reverse", f"{base_sha}..{head_ref}"], cwd=repo_root)
    if rev_proc.returncode != 0:
        errors.append(f"Failed to enumerate commits in {base_sha}..{head_ref}")
        return []
    commits = [c.strip() for c in rev_proc.stdout.decode("utf-8").splitlines() if c.strip()]
    signers_list = allowed_signers_files or [allowed_signers]
    tmp_signers_path: Path | None = None
    effective_signers = allowed_signers
    if len(signers_list) > 1:
        combined_lines: list[str] = []
        for sf in signers_list:
            if sf.is_file():
                combined_lines.extend(
                    ln for ln in sf.read_text(encoding="utf-8").splitlines() if ln.strip()
                )
        with tempfile.NamedTemporaryFile(mode="w", encoding="utf-8", delete=False, suffix=".signers") as tfh:
            tfh.write("\n".join(combined_lines) + "\n")
            tmp_signers_path = Path(tfh.name)
        effective_signers = tmp_signers_path

    gnupg_home: Path | None = None
    if github_webflow_gpg_files:
        gnupg_home = Path(tempfile.mkdtemp(prefix="oneid-gnupg-"))
        os.chmod(gnupg_home, 0o700)
        gpg_env = dict(os.environ, GNUPGHOME=str(gnupg_home))
        for gpg_pub in github_webflow_gpg_files:
            subprocess.run(
                ["gpg", "--batch", "--quiet", "--import", str(gpg_pub)],
                env=gpg_env,
                capture_output=True,
                check=False,
            )
    verified_commits: list[dict] = []
    try:
        for sha in commits:
            msg_proc = run_cmd(["git", "cat-file", "commit", sha], cwd=repo_root)
            raw_commit = msg_proc.stdout.decode("utf-8", "replace")
            msg = raw_commit.split("\n\n", 1)[1] if "\n\n" in raw_commit else raw_commit
            has_dco = bool(re.search(r"^Signed-off-by:\s+.+<[^>]+>\s*$", msg, re.MULTILINE))
            if not has_dco:
                errors.append(f"Commit {sha[:12]} missing DCO Signed-off-by trailer")
            sig_ok = True
            if not skip_sig_check:
                ver_proc = run_cmd(
                    [
                        "git",
                        "-c", "gpg.format=ssh",
                        "-c", f"gpg.ssh.allowedSignersFile={effective_signers}",
                        "verify-commit",
                        sha,
                    ],
                    cwd=repo_root,
                )
                if ver_proc.returncode != 0:
                    is_webflow_rebase = (
                        gnupg_home is not None
                        and "\ncommitter GitHub <noreply@github.com> " in raw_commit
                        and "-----BEGIN PGP SIGNATURE-----" in raw_commit
                    )
                    if is_webflow_rebase:
                        gpg_env = dict(os.environ, GNUPGHOME=str(gnupg_home))
                        gpg_proc = subprocess.run(
                            ["git", "-c", "gpg.format=openpgp", "verify-commit", sha],
                            cwd=str(repo_root),
                            env=gpg_env,
                            capture_output=True,
                        )
                        gpg_err = gpg_proc.stderr.decode("utf-8", "replace")
                        if gpg_proc.returncode == 0 and 'Good signature from "GitHub' in gpg_err:
                            sig_ok = True
                        else:
                            sig_ok = False
                            errors.append(
                                f"Commit {sha[:12]} failed GitHub web-flow OpenPGP signature verification: "
                                f"{gpg_err.strip()}"
                            )
                    else:
                        sig_ok = False
                        errors.append(
                            f"Commit {sha[:12]} failed SSH signature verification against allowed-commit-signers: "
                            f"{ver_proc.stderr.decode('utf-8', 'replace').strip()}"
                        )
            verified_commits.append({"sha": sha, "dco": has_dco, "signatureVerified": sig_ok})
    finally:
        if tmp_signers_path is not None and tmp_signers_path.exists():
            os.unlink(tmp_signers_path)
        if gnupg_home is not None and gnupg_home.exists():
            shutil.rmtree(gnupg_home, ignore_errors=True)
    return verified_commits


def verify_pr_base_immutability(
    repo_root: Path, pr_base_sha: str, head_ref: str, errors: list[str]
) -> None:
    """Ensure a candidate PR never mutates or deletes already-sealed prior provenance artifacts."""
    proc = run_cmd(
        ["git", "diff-tree", "-r", "--name-status", "--no-renames", "-z", pr_base_sha, head_ref, "--", PROVENANCE_DIR],
        cwd=repo_root,
    )
    if proc.returncode != 0:
        errors.append(f"Failed to diff provenance directory against pr-base-sha {pr_base_sha}")
        return
    parts = [p.decode("utf-8") for p in proc.stdout.split(b"\x00") if p]
    i = 0
    while i + 1 < len(parts):
        status = parts[i]
        rel_path = parts[i + 1]
        i += 2
        if status != "A":
            # Only cleanroom-audit-report.json and README.md may be updated across slices
            if rel_path not in (f"{PROVENANCE_DIR}/cleanroom-audit-report.json", f"{PROVENANCE_DIR}/README.md"):
                errors.append(f"PR altered or deleted immutable prior provenance artifact: {status} {rel_path}")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repo-root", type=Path, default=Path.cwd())
    parser.add_argument("--base-sha", required=True)
    parser.add_argument("--pr-base-sha", default=None)
    parser.add_argument("--head-ref", default="HEAD")
    parser.add_argument("--trust-roots-dir", type=Path, default=None, help="Override trust-roots path (e.g. extracted from protected PR_BASE_SHA)")
    parser.add_argument("--skip-commit-sig-check", action="store_true", help="Test-only flag for unsigned synthetic git fixtures")
    parser.add_argument("--output", type=Path, default=None)
    args = parser.parse_args()

    repo_root = args.repo_root.resolve()
    errors: list[str] = []

    if not HEX40_RE.match(args.base_sha):
        errors.append(f"Invalid --base-sha format: {args.base_sha}")
    if args.pr_base_sha and not HEX40_RE.match(args.pr_base_sha):
        errors.append(f"Invalid --pr-base-sha format: {args.pr_base_sha}")

    prov_root = repo_root / PROVENANCE_DIR
    manifest_path = prov_root / "cleanroom-manifest.json"
    if not manifest_path.is_file():
        errors.append(f"Missing {manifest_path}")
        report = {"ok": False, "errors": errors}
        if args.output:
            args.output.parent.mkdir(parents=True, exist_ok=True)
            args.output.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
        for err in errors:
            sys.stderr.write(f"ERROR: {err}\n")
        return 1

    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    if manifest.get("baseSha") != args.base_sha:
        errors.append(f"cleanroom-manifest.json baseSha ({manifest.get('baseSha')}) != --base-sha ({args.base_sha})")

    # Verify companion pins match debian/*.pin
    ctl_pin = read_pin_file(repo_root / "debian/carlos-ctl.pin")
    drugref_pin = read_pin_file(repo_root / "debian/drugref.pin")
    comp = manifest.get("companionInputs", {})
    if ctl_pin:
        if comp.get("carlosCtl", {}).get("pinTag") != ctl_pin.get("tag"):
            errors.append("manifest carlosCtl.pinTag does not match debian/carlos-ctl.pin")
        if comp.get("carlosCtl", {}).get("commitSha") != ctl_pin.get("fallback"):
            errors.append("manifest carlosCtl.commitSha does not match debian/carlos-ctl.pin fallback")
    if drugref_pin:
        if comp.get("drugref2026", {}).get("commitSha") != drugref_pin.get("ref"):
            errors.append("manifest drugref2026.commitSha does not match debian/drugref.pin ref")

    # Verify plan document digest matches manifest
    for spec in manifest.get("specifications", []):
        if spec.get("repoPath"):
            spec_file = repo_root / spec["repoPath"]
            if not spec_file.is_file():
                errors.append(f"Missing specification file: {spec['repoPath']}")
            else:
                actual_sha = hashlib.sha256(spec_file.read_bytes()).hexdigest()
                if actual_sha != spec.get("sha256"):
                    errors.append(f"Specification {spec['repoPath']} SHA-256 mismatch")

    trust_dir = args.trust_roots_dir.resolve() if args.trust_roots_dir else (prov_root / "seals/trust-roots")
    run_pubkey = trust_dir / "cleanroom-run-pubkey.pem"
    rekor_pubkey = trust_dir / "rekor-pubkey.pem"
    tsa_ca = trust_dir / "tsa-root-ca.pem"
    allowed_signers = trust_dir / "allowed-commit-signers"
    for req_file in (run_pubkey, rekor_pubkey, tsa_ca, allowed_signers):
        if not req_file.is_file():
            errors.append(f"Missing pinned trust root: {req_file}")
    authorized_run_keys, allowed_signers_files = load_authorized_run_keys(trust_dir, manifest, errors)
    github_webflow_gpg_files = load_pinned_github_webflow_keys(trust_dir, manifest, errors)

    if args.pr_base_sha:
        verify_pr_base_immutability(repo_root, args.pr_base_sha, args.head_ref, errors)

    # Discover completed slices present under seals/
    seals_dir = prov_root / "seals"
    sessions_dir = prov_root / "sessions"
    completed_slices = [
        s for s in SLICE_ORDER
        if (seals_dir / f"slice-{s}-subject.sha256").is_file()
    ]
    if not completed_slices:
        errors.append("No completed slice postflight seals found under seals/")

    # Ensure slices are contiguous starting at 'a'
    expected_prefix = SLICE_ORDER[: len(completed_slices)]
    if completed_slices != expected_prefix:
        errors.append(f"Non-contiguous completed slices: found {completed_slices}, expected {expected_prefix}")

    # Build commit list after BASE_SHA to locate each slice's committed tree
    rev_proc = run_cmd(["git", "rev-list", "--no-merges", "--reverse", f"{args.base_sha}..{args.head_ref}"], cwd=repo_root)
    post_base_commits = (
        [c.strip() for c in rev_proc.stdout.decode("utf-8").splitlines() if c.strip()]
        if rev_proc.returncode == 0
        else []
    )
    # Map each slice to the first commit that introduces its postflight subject seal
    slice_commits: dict[str, str] = {}
    for sha in post_base_commits:
        for s in completed_slices:
            if s in slice_commits:
                continue
            check = run_cmd(
                ["git", "cat-file", "-e", f"{sha}:{PROVENANCE_DIR}/seals/slice-{s}-subject.sha256"],
                cwd=repo_root,
            )
            if check.returncode == 0:
                slice_commits[s] = sha

    prev_t1_rekor: int | None = None
    prev_t1_tsa: int | None = None
    slice_reports: list[dict] = []

    for s in completed_slices:
        iso_path = sessions_dir / f"slice-{s}-workspace-isolation.txt"
        ledger_path = sessions_dir / f"slice-{s}-tool-ledger.jsonl"
        tx_gz_path = sessions_dir / f"slice-{s}-transcript.jsonl.gz"
        tx_sha_path = sessions_dir / f"slice-{s}-transcript.sha256"
        pre_subj = seals_dir / f"slice-{s}-preflight-subject.sha256"
        pre_sig = seals_dir / f"slice-{s}-preflight.sigstore.json"
        pre_tsr = seals_dir / f"slice-{s}-preflight.tsr"
        post_subj = seals_dir / f"slice-{s}-subject.sha256"
        post_sig = seals_dir / f"slice-{s}-postflight.sigstore.json"
        post_tsr = seals_dir / f"slice-{s}-postflight.tsr"

        missing = [str(p.relative_to(repo_root)) for p in (
            iso_path, ledger_path, tx_gz_path, tx_sha_path,
            pre_subj, pre_sig, pre_tsr, post_subj, post_sig, post_tsr,
        ) if not p.is_file()]
        if missing:
            errors.append(f"Slice {s}: missing provenance artifacts: {missing}")
            continue

        # 1. Verify workspace isolation attestation
        iso = parse_kv_file(iso_path)
        slice_base_sha = iso.get("slice_base_sha", "")
        if not HEX40_RE.match(slice_base_sha):
            errors.append(f"Slice {s}: invalid slice_base_sha in workspace-isolation.txt")
        if iso.get("is_shallow_repository") != "true":
            errors.append(f"Slice {s}: workspace-isolation.txt does not confirm is_shallow_repository=true")
        if s == "a" and iso.get("rev_list_count") != "1":
            errors.append(f"Slice a: expected rev_list_count=1, got {iso.get('rev_list_count')}")
        if iso.get("carlos_ctl_src_commit") != comp.get("carlosCtl", {}).get("commitSha"):
            errors.append(f"Slice {s}: carlos_ctl_src_commit mismatch")
        if iso.get("drugref_src_commit") != comp.get("drugref2026", {}).get("commitSha"):
            errors.append(f"Slice {s}: drugref_src_commit mismatch")
        if "0 dirty files" not in iso.get("carlos_ctl_src_status", "") or "0 dirty files" not in iso.get("drugref_src_status", ""):
            errors.append(f"Slice {s}: companion worktrees not clean in workspace-isolation.txt")
        if "EXTERNAL_SOCKET_REFUSED" not in iso_path.read_text(encoding="utf-8"):
            errors.append(f"Slice {s}: workspace-isolation.txt missing verified unshare --net socket refusal")

        # 2. Verify transcript SHA-256 and scrub/prohibited checks
        expected_tx_line = tx_sha_path.read_text(encoding="utf-8").strip()
        actual_tx_sha = hashlib.sha256(tx_gz_path.read_bytes()).hexdigest()
        if not expected_tx_line.startswith(actual_tx_sha + " "):
            errors.append(f"Slice {s}: transcript.sha256 mismatch")

        tx_text = gzip.decompress(tx_gz_path.read_bytes()).decode("utf-8", "replace")
        for tx_lineno, tx_line in enumerate(tx_text.splitlines(), start=1):
            if not tx_line.strip():
                continue
            for pat in SECRET_LEAK_PATTERNS:
                if pat.search(tx_line):
                    errors.append(f"slice-{s}-transcript.jsonl.gz:{tx_lineno}: potential secret/credential leak")
            try:
                tx_obj = json.loads(tx_line)
            except json.JSONDecodeError:
                check_text_for_violations(tx_line, f"slice-{s}-transcript.jsonl.gz:{tx_lineno}", errors)
                continue
            stream = tx_obj.get("stream", "")
            if stream != "vm_task_log":
                check_text_for_violations(tx_line, f"slice-{s}-transcript.jsonl.gz:{tx_lineno}", errors)
            else:
                if re.search(r"github\.com/[^/\s]+/[^/\s]+/(?:issues|pull|discussions|commit|compare|actions)\b", tx_line):
                    errors.append(f"slice-{s}-transcript.jsonl.gz:{tx_lineno}: prohibited GitHub URL in task log")

        # 3. Verify tool ledger entries
        ledger_writes: set[str] = set()
        ledger_deletes: set[str] = set()
        for lineno, line in enumerate(ledger_path.read_text(encoding="utf-8").splitlines(), start=1):
            if not line.strip():
                continue
            try:
                rec = json.loads(line)
            except json.JSONDecodeError:
                errors.append(f"slice-{s}-tool-ledger.jsonl:{lineno}: invalid JSON")
                continue
            tool_name = str(rec.get("tool", ""))
            if tool_name in PROHIBITED_TOOLS:
                errors.append(f"slice-{s}-tool-ledger.jsonl:{lineno}: prohibited tool invoked: {tool_name}")
            cmd_str = str(rec.get("command", ""))
            check_text_for_violations(
                cmd_str,
                f"slice-{s}-tool-ledger.jsonl:{lineno}",
                errors,
                phase2_locked=bool(rec.get("network_isolated") or rec.get("phase2_lock")),
            )
            # Check premature publish or prohibited read attempts
            if rec.get("tool") in ("gh_wrapper", "git_wrapper") and str(rec.get("decision", "")).startswith("BLOCKED_"):
                errors.append(f"slice-{s}-tool-ledger.jsonl:{lineno}: blocked wrapper call recorded: {rec.get('decision')}")
            path_val = str(rec.get("path", ""))
            if path_val:
                for denied in DENYLISTED_REPO_PATHS:
                    if denied in path_val:
                        errors.append(f"slice-{s}-tool-ledger.jsonl:{lineno}: denylisted path accessed: {path_val}")
                if path_val.startswith("/home/antigravity/carlos-emr"):
                    errors.append(f"slice-{s}-tool-ledger.jsonl:{lineno}: accessed full-history checkout: {path_val}")
                action = str(rec.get("action", ""))
                if action in ("created", "modified"):
                    ledger_writes.add(path_val)
                elif action == "deleted":
                    ledger_deletes.add(path_val)
            for u in rec.get("urls", []):
                check_url_allowlist(str(u), f"slice-{s}-tool-ledger.jsonl:{lineno}", errors)

        # 4. Recompute preflight subject and verify T_0(s) Rekor + TSA seals
        expected_pre = build_preflight_subject(repo_root, s, slice_base_sha)
        if pre_subj.read_text(encoding="utf-8") != expected_pre:
            errors.append(f"Slice {s}: preflight-subject.sha256 does not match canonical recomputation")

        t0_log_idx = -1
        t0_rekor_time = -1
        t0_tsa_time = -1
        try:
            t0_log_idx, t0_rekor_time = verify_rekor_bundle(
                pre_sig, pre_subj, run_pubkey, rekor_pubkey, manifest,
                slice_id=s, authorized_run_keys=authorized_run_keys,
            )
        except Exception as exc:
            errors.append(f"Slice {s} T_0 Rekor verification failed: {exc}")
        try:
            t0_tsa_time = verify_tsr(pre_tsr, pre_subj, tsa_ca)
        except Exception as exc:
            errors.append(f"Slice {s} T_0 TSA verification failed: {exc}")

        # 5. Recompute postflight subject against slice commit (or HEAD if un-committed current slice)
        target_ref = slice_commits.get(s, args.head_ref)
        diff_base_ref = slice_base_sha
        if run_cmd(["git", "cat-file", "-e", f"{slice_base_sha}^{{commit}}"], cwd=repo_root).returncode != 0:
            idx = SLICE_ORDER.index(s)
            if idx > 0 and SLICE_ORDER[idx - 1] in slice_commits:
                diff_base_ref = slice_commits[SLICE_ORDER[idx - 1]]
        expected_post, tree_records = build_postflight_subject(
            repo_root, s, slice_base_sha, target_ref, diff_base_ref=diff_base_ref
        )
        if post_subj.read_text(encoding="utf-8") != expected_post:
            errors.append(f"Slice {s}: postflight subject.sha256 does not match committed two-tree diff ({slice_base_sha[:12]}..{target_ref[:12]})")

        # 6. Verify ledger covers 100% of changed non-provenance files for this slice
        for status, _digest, rel_path in tree_records:
            if status.startswith("D"):
                if rel_path not in ledger_deletes:
                    errors.append(f"Slice {s}: deleted path missing from tool-ledger: {rel_path}")
            else:
                if rel_path not in ledger_writes:
                    errors.append(f"Slice {s}: written path missing from tool-ledger: {rel_path}")

        # 7. Verify T_1(s) Rekor + TSA seals and strict T_0(s) < T_1(s) ordering
        t1_log_idx = -1
        t1_rekor_time = -1
        t1_tsa_time = -1
        try:
            t1_log_idx, t1_rekor_time = verify_rekor_bundle(
                post_sig, post_subj, run_pubkey, rekor_pubkey, manifest,
                slice_id=s, authorized_run_keys=authorized_run_keys,
            )
        except Exception as exc:
            errors.append(f"Slice {s} T_1 Rekor verification failed: {exc}")
        try:
            t1_tsa_time = verify_tsr(post_tsr, post_subj, tsa_ca)
        except Exception as exc:
            errors.append(f"Slice {s} T_1 TSA verification failed: {exc}")

        if t0_rekor_time > 0 and t1_rekor_time > 0:
            if not (t0_rekor_time < t1_rekor_time or (t0_rekor_time <= t1_rekor_time and t0_log_idx < t1_log_idx)):
                errors.append(f"Slice {s}: Rekor ordering violated (T0={t0_rekor_time}/idx={t0_log_idx}, T1={t1_rekor_time}/idx={t1_log_idx})")
        if t0_tsa_time > 0 and t1_tsa_time > 0 and not (t0_tsa_time < t1_tsa_time):
            errors.append(f"Slice {s}: RFC 3161 TSA ordering violated (T0={t0_tsa_time} >= T1={t1_tsa_time})")

        if prev_t1_rekor is not None and t0_rekor_time > 0 and prev_t1_rekor > t0_rekor_time:
            errors.append(f"Slice {s}: cross-slice Rekor ordering violated (prev T1={prev_t1_rekor} > T0={t0_rekor_time})")
        if prev_t1_tsa is not None and t0_tsa_time > 0 and prev_t1_tsa > t0_tsa_time:
            errors.append(f"Slice {s}: cross-slice TSA ordering violated (prev T1={prev_t1_tsa} > T0={t0_tsa_time})")

        prev_t1_rekor = t1_rekor_time
        prev_t1_tsa = t1_tsa_time

        slice_reports.append({
            "slice": s,
            "sliceBaseSha": slice_base_sha,
            "commitSha": target_ref,
            "changedFilesCount": len(tree_records),
            "preflightSubjectSha256": hashlib.sha256(pre_subj.read_bytes()).hexdigest(),
            "postflightSubjectSha256": hashlib.sha256(post_subj.read_bytes()).hexdigest(),
            "rekorPreflightLogIndex": t0_log_idx,
            "rekorPreflightIntegratedTime": t0_rekor_time,
            "rekorPostflightLogIndex": t1_log_idx,
            "rekorPostflightIntegratedTime": t1_rekor_time,
            "tsaPreflightTime": t0_tsa_time,
            "tsaPostflightTime": t1_tsa_time,
        })

    # Verify headers/licenses and commit signatures/DCO across BASE_SHA..HEAD
    verify_headers_and_licenses(repo_root, args.base_sha, args.head_ref, errors)
    commits_report = verify_commits(
        repo_root, args.base_sha, args.head_ref, allowed_signers, errors,
        skip_sig_check=args.skip_commit_sig_check,
        allowed_signers_files=allowed_signers_files,
        github_webflow_gpg_files=github_webflow_gpg_files,
    )

    head_sha = run_cmd(["git", "rev-parse", args.head_ref], cwd=repo_root).stdout.decode("utf-8").strip()
    report = {
        "schemaVersion": 1,
        "ok": len(errors) == 0,
        "verifiedAtUtc": datetime.datetime.now(datetime.timezone.utc).isoformat(),
        "baseSha": args.base_sha,
        "prBaseSha": args.pr_base_sha,
        "headSha": head_sha,
        "completedSlices": completed_slices,
        "slices": slice_reports,
        "commits": commits_report,
        "errors": errors,
    }

    if args.output:
        args.output.parent.mkdir(parents=True, exist_ok=True)
        args.output.write_text(json.dumps(report, indent=2, sort_keys=True) + "\n", encoding="utf-8")

    if errors:
        for err in errors:
            sys.stderr.write(f"ERROR: {err}\n")
        return 1

    print(json.dumps({"ok": True, "completedSlices": completed_slices, "headSha": head_sha, "errorCount": 0}, sort_keys=True))
    return 0


if __name__ == "__main__":
    sys.exit(main())
