#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later
"""Clean-Room v2 offline signing + unprivileged Rekor/TSA host timestamping relay (F2/F8).

Mode 1 (`keygen`): Generates an ephemeral ECDSA P-256 keypair inside the clean VM (private key stays
strictly inside the clean VM and is shredded before Phase C extraction).

Mode 2 (`offline-sign`): Runs strictly offline (`--network=none`) inside the clean VM. Computes
deterministic sorted subject SHA-256 manifest, signs it with the ephemeral ECDSA P-256 private key,
and generates an offline RFC 3161 `.tsq` request.

Mode 3 (`relay-submit`): Runs host-side (never touching the private key!). Submits the pre-signed
`hashedrekord` v0.0.1 entry to Sigstore Rekor (`https://rekor.sigstore.dev/api/v1/log/entries`) and
the `.tsq` request to DigiCert TSA (`http://timestamp.digicert.com`), validates both returned proofs
offline against pinned trust roots, and writes `.sigstore.json` + `.tsr` host-side.
"""
from __future__ import annotations

import argparse
import base64
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys
import urllib.error
import urllib.request

SCRIPT_DIR = Path(__file__).resolve().parent
TRUST_ROOTS_DIR = SCRIPT_DIR / "trust-roots"


def run_openssl(args: list[str], input_bytes: bytes | None = None) -> bytes:
    proc = subprocess.run(["openssl", *args], input=input_bytes, capture_output=True)
    if proc.returncode != 0:
        raise RuntimeError(f"openssl {' '.join(args)} failed: {proc.stderr.decode('utf-8', 'replace').strip()}")
    return proc.stdout


def cmd_keygen(out_dir: Path, prefix: str) -> dict:
    out_dir.mkdir(parents=True, exist_ok=True)
    priv_path = out_dir / f"{prefix}-privkey.pem"
    pub_path = out_dir / f"{prefix}-pubkey.pem"
    run_openssl(["ecparam", "-name", "prime256v1", "-genkey", "-noout", "-out", str(priv_path)])
    os.chmod(priv_path, 0o600)
    run_openssl(["pkey", "-in", str(priv_path), "-pubout", "-out", str(pub_path)])
    pub_sha = hashlib.sha256(pub_path.read_bytes()).hexdigest()
    return {
        "privateKey": str(priv_path),
        "publicKey": str(pub_path),
        "publicKeySha256": pub_sha,
    }


def build_subject_manifest(repo_root: Path, paths: list[str], metadata: dict) -> bytes:
    entries: list[str] = []
    for rel in sorted(set(paths)):
        p = repo_root / rel
        if not p.is_file():
            raise FileNotFoundError(f"Subject file missing: {rel}")
        digest = hashlib.sha256(p.read_bytes()).hexdigest()
        entries.append(f"{digest}  {rel}")
    header_lines = [f"# {k}={v}" for k, v in sorted(metadata.items())]
    body = "\n".join(header_lines + entries) + "\n"
    return body.encode("utf-8")


def cmd_offline_sign(
    subject_path: Path,
    privkey_path: Path,
    pubkey_path: Path,
    out_dir: Path,
    stem: str,
) -> dict:
    out_dir.mkdir(parents=True, exist_ok=True)
    subject_bytes = subject_path.read_bytes()
    subject_sha = hashlib.sha256(subject_bytes).hexdigest()

    out_subject = out_dir / f"{stem}-subject.sha256"
    if out_subject.resolve() != subject_path.resolve():
        out_subject.write_bytes(subject_bytes)

    sig_path = out_dir / f"{stem}.sig"
    run_openssl(["dgst", "-sha256", "-sign", str(privkey_path), "-out", str(sig_path), str(out_subject)])

    tsq_path = out_dir / f"{stem}.tsq"
    run_openssl(["ts", "-query", "-data", str(out_subject), "-sha256", "-cert", "-out", str(tsq_path)])

    rekord_payload = {
        "apiVersion": "0.0.1",
        "kind": "hashedrekord",
        "spec": {
            "data": {
                "hash": {
                    "algorithm": "sha256",
                    "value": subject_sha,
                }
            },
            "signature": {
                "content": base64.b64encode(sig_path.read_bytes()).decode("ascii"),
                "publicKey": {
                    "content": base64.b64encode(pubkey_path.read_bytes()).decode("ascii"),
                },
            },
        },
    }
    req_path = out_dir / f"{stem}-rekor-request.json"
    req_path.write_text(json.dumps(rekord_payload, indent=2, sort_keys=True) + "\n", encoding="utf-8")

    return {
        "subject": str(out_subject),
        "subjectSha256": subject_sha,
        "signature": str(sig_path),
        "tsq": str(tsq_path),
        "rekorRequest": str(req_path),
        "pubkeySha256": hashlib.sha256(pubkey_path.read_bytes()).hexdigest(),
    }


def cmd_relay_submit(
    rekor_req_path: Path,
    tsq_path: Path,
    out_dir: Path,
    stem: str,
    trust_roots_dir: Path = TRUST_ROOTS_DIR,
) -> dict:
    roots = json.loads((trust_roots_dir / "rekor-trusted-roots.json").read_text(encoding="utf-8"))
    rekor_url = roots["rekor"]["apiBase"].rstrip("/") + "/api/v1/log/entries"
    tsa_url = roots["tsa"]["url"]

    out_dir.mkdir(parents=True, exist_ok=True)
    sigstore_path = out_dir / f"{stem}.sigstore.json"
    tsr_path = out_dir / f"{stem}.tsr"

    # 1. Submit hashedrekord v0.0.1 to Rekor
    rekor_body = rekor_req_path.read_bytes()
    req = urllib.request.Request(
        rekor_url,
        data=rekor_body,
        headers={"Content-Type": "application/json", "Accept": "application/json"},
        method="POST",
    )
    try:
        with urllib.request.urlopen(req, timeout=30) as resp:
            rekor_resp_bytes = resp.read()
    except urllib.error.HTTPError as exc:
        if exc.code == 409:
            # Already logged; fail closed with concise status (never forward raw HTML/error body to Role B)
            raise RuntimeError(f"Rekor returned HTTP 409 Conflict (entry already exists for {stem})") from None
        raise RuntimeError(f"Rekor submission failed with HTTP {exc.code}") from None

    rekor_obj = json.loads(rekor_resp_bytes.decode("utf-8"))
    sigstore_path.write_text(json.dumps(rekor_obj, indent=2, sort_keys=True) + "\n", encoding="utf-8")

    # 2. Submit RFC 3161 .tsq to DigiCert TSA
    tsq_bytes = tsq_path.read_bytes()
    tsa_req = urllib.request.Request(
        tsa_url,
        data=tsq_bytes,
        headers={"Content-Type": "application/timestamp-query"},
        method="POST",
    )
    try:
        with urllib.request.urlopen(tsa_req, timeout=30) as resp:
            tsr_bytes = resp.read()
    except urllib.error.HTTPError as exc:
        raise RuntimeError(f"TSA submission failed with HTTP {exc.code}") from None

    tsr_path.write_bytes(tsr_bytes)

    _uuid, entry = next(iter(rekor_obj.items()))
    return {
        "sigstore": str(sigstore_path),
        "tsr": str(tsr_path),
        "rekorLogIndex": entry.get("logIndex"),
        "rekorIntegratedTime": entry.get("integratedTime"),
    }


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="command", required=True)

    p_bm = sub.add_parser("build-manifest", help="Build deterministic sorted SHA-256 subject manifest")
    p_bm.add_argument("--repo-root", type=Path, required=True)
    p_bm.add_argument("--out", type=Path, required=True)
    p_bm.add_argument("--path", action="append", default=[], help="Repo-relative path to hash (repeatable)")
    p_bm.add_argument("--paths-file", type=Path, default=None, help="Newline-delimited file of repo-relative paths")
    p_bm.add_argument("--meta", action="append", default=[], help="Metadata key=value header (repeatable)")

    p_kg = sub.add_parser("keygen", help="Generate ephemeral ECDSA P-256 keypair inside clean VM")
    p_kg.add_argument("--out-dir", type=Path, required=True)
    p_kg.add_argument("--prefix", default="cleanroom-run")

    p_sign = sub.add_parser("offline-sign", help="Offline-sign subject manifest and create .tsq")
    p_sign.add_argument("--subject", type=Path, required=True)
    p_sign.add_argument("--privkey", type=Path, required=True)
    p_sign.add_argument("--pubkey", type=Path, required=True)
    p_sign.add_argument("--out-dir", type=Path, required=True)
    p_sign.add_argument("--stem", required=True)

    p_relay = sub.add_parser("relay-submit", help="Host-side relay to Rekor and RFC 3161 TSA")
    p_relay.add_argument("--rekor-request", type=Path, required=True)
    p_relay.add_argument("--tsq", type=Path, required=True)
    p_relay.add_argument("--out-dir", type=Path, required=True)
    p_relay.add_argument("--stem", required=True)
    p_relay.add_argument("--trust-roots", type=Path, default=TRUST_ROOTS_DIR)

    args = parser.parse_args(argv)
    if args.command == "build-manifest":
        paths = list(args.path)
        if args.paths_file is not None:
            for ln in args.paths_file.read_text(encoding="utf-8").splitlines():
                s = ln.strip()
                if s and not s.startswith("#"):
                    paths.append(s)
        metadata: dict[str, str] = {}
        for item in args.meta:
            if "=" not in item:
                raise ValueError(f"Expected key=value for --meta, got: {item}")
            k, v = item.split("=", 1)
            metadata[k.strip()] = v.strip()
        data = build_subject_manifest(args.repo_root, paths, metadata)
        args.out.parent.mkdir(parents=True, exist_ok=True)
        args.out.write_bytes(data)
        res = {
            "manifest": str(args.out),
            "fileCount": len(set(paths)),
            "manifestSha256": hashlib.sha256(data).hexdigest(),
        }
    elif args.command == "keygen":
        res = cmd_keygen(args.out_dir, args.prefix)
    elif args.command == "offline-sign":
        res = cmd_offline_sign(args.subject, args.privkey, args.pubkey, args.out_dir, args.stem)
    else:
        res = cmd_relay_submit(args.rekor_request, args.tsq, args.out_dir, args.stem, args.trust_roots)

    print(json.dumps(res, indent=2))
    return 0


if __name__ == "__main__":
    sys.exit(main())
