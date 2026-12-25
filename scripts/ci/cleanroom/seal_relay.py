#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Clean-Room v2 offline signing + unprivileged Rekor/TSA host timestamping relay (F2/F8).

Top-level imports are 100% Python stdlib so this script can be mounted standalone inside a
network-isolated Role B clean VM (`keygen`, `build-manifest`, `offline-sign`) while host-side
`relay-submit` lazily invokes `verify_provenance` to cryptographically validate returned proofs
before publishing.
"""
from __future__ import annotations

import argparse
import base64
import hashlib
import http.client
import json
import os
from pathlib import Path, PurePosixPath
import re
import ssl
import subprocess
import sys
import tempfile
import urllib.parse

SCRIPT_DIR = Path(__file__).resolve().parent
TRUST_ROOTS_DIR = SCRIPT_DIR / "trust-roots"
SAFE_TOKEN_RE = re.compile(r"^[A-Za-z0-9][A-Za-z0-9._-]{0,127}$")
ALLOWED_RELAY_HOSTS: frozenset[str] = frozenset({
    "rekor.sigstore.dev",
    "timestamp.digicert.com",
})

# Fallback Phase C exclusions enforced even when mounted standalone without inventory.py
# Kept in exact parity with cleanroom.inventory.PHASE_C_EXCLUDED_EXACT (tested in test_cleanroom_v2.py).
_STANDALONE_PHASE_C_EXACT: frozenset[str] = frozenset({
    ".github/spotbugs/spotbugs-exclude.xml",
    ".semgrep/README.md",
    "pom.xml",
    "scripts/apcache-negative-fault-proof.test.js",
    "scripts/app-findings-log.test.js",
    "scripts/billing-on-clinic-nbr-playwright-checks.js",
    "scripts/check-report-fonts.sh",
    "scripts/ci/cds-paths.txt",
    "scripts/ci/check_gpl2_only_compliance.py",
    "scripts/ci/cleanroom/gpl2_only_allowlist.json",
    "scripts/ci/test_ci_browser_fixtures.py",
    "scripts/ci/test_h2_report_evidence.py",
    "scripts/ci/test_mariadb_report_evidence.py",
    "scripts/ci/test_package_lifecycle.py",
    "scripts/ci/test_release_adapters.py",
    "scripts/ci/test_release_plan_5700.py",
    "scripts/ci/test_release_publication.py",
    "scripts/ci/verify-mariadb-dao-reports.py",
    "scripts/clinical-calculators.test.js",
    "scripts/deb-server-log-audit.sh",
    "scripts/deb-server-log-audit.test.js",
    "scripts/document-metadata-save.test.js",
    "scripts/document-upload-playwright-checks.js",
    "scripts/eform-bootstrap-scope.test.js",
    "scripts/eform-saved-signature-image.test.js",
    "scripts/fax-config-state.test.js",
    "scripts/fixtures/server-log-signatures-2026.08.txt",
    "scripts/forms-timed-autosave.test.js",
    "scripts/hrm-report-actions.test.js",
    "scripts/hrm-viewer-linked-patient.test.js",
    "scripts/inbox-acknowledge-in-place.test.js",
    "scripts/jsp-inline-scripts.test.js",
    "scripts/lab-forwarding-rules-playwright-checks.js",
    "scripts/lib/apcache-negative-fault-proof.js",
    "scripts/lib/hrm-report-list.js",
    "scripts/lib/server-log-baseline.tsv",
    "scripts/lint/annotate-improper-unicode.py",
    "scripts/playwright-suite-manifest.test.js",
    "scripts/tablet-signature-browser-check.js",
    "scripts/typed-text-request-encoding.test.js",
    "scripts/waf-clinical-text-corpus.test.js",
    "src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/OhipClaimFileService.java",
    "src/main/java/io/github/carlos_emr/carlos/documentManager/IncomingDocUtil.java",
    "src/main/java/io/github/carlos_emr/carlos/inboxhub/inboxdata/LabDataController.java",
    "src/main/java/io/github/carlos_emr/carlos/integration/mcedt/mailbox/Download2Action.java",
    "src/main/java/io/github/carlos_emr/carlos/lab/service/MrpRoutingService.java",
    "src/main/java/io/github/carlos_emr/carlos/mds/data/MDSResultsData.java",
    "src/main/resources/applicationContext.xml",
    "src/main/webapp/WEB-INF/jsp/documentManager/documentMutationScripts.jspf",
    "src/main/webapp/WEB-INF/jsp/oscarMDS/SegmentDisplay.jsp",
    "src/main/webapp/WEB-INF/web.xml",
    "src/test/java/io/github/carlos_emr/carlos/admin/web/ClinicNbrManage2ActionUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/app/contract/MutatorActionGetRejectionContractUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/app/security/UploadActionBindingSecurityUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/billings/ca/on/web/MissingBillingActionPrivilegeUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/billings/ca/on/web/UntestedBillingActionPrivilegeUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/commn/dao/DocumentResultsDaoIntegrationTest.java",
    "src/test/java/io/github/carlos_emr/carlos/commn/web/SpringXmlClassReferenceUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/demographic/cdsexport/service/CdsExportHospitalReportReadMariaDbIntegrationTest.java",
    "src/test/java/io/github/carlos_emr/carlos/eform/ApCacheLookupParameterResolverUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/eform/EFormJspMigrationRegressionTest.java",
    "src/test/java/io/github/carlos_emr/carlos/eform/util/EFormRuntimeNormalizationCacheUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/encounter/oscarMeasurements/DiabetesFlowsheetNeurologicalExamUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/encounter/oscarMeasurements/ShippedFlowsheetRuleTextGoldenUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/encounter/pageUtil/EctDisplayStoredTitleEncodingUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/hospitalReportManager/HRMReportAccessUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/hospitalReportManager/HRMReportPatientLinkUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/lab/ca/all/InboxAcknowledgeNotificationRegressionTest.java",
    "src/test/java/io/github/carlos_emr/carlos/lab/gate/LabPatientReadSecurityUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/managers/ConsultationManagerUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/struts/Consolidated3043ConstructorInjectionUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/struts/Consolidated3043FieldShimRegressionUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/utility/ClinicLogoSiteResolutionUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/utility/SonarPathTraversalExclusionPolicyUnitTest.java",
    "src/test/java/io/github/carlos_emr/carlos/web/AboutAndLicenceNoticeRegressionTest.java",
    "src/test/java/io/github/carlos_emr/carlos/web/ConsultationFormRequestCppAutoImportRegressionTest.java",
    "src/test/java/io/github/carlos_emr/carlos/web/InboxPageValuesRegressionTest.java",
    "src/test/java/io/github/carlos_emr/carlos/web/InlineScriptJspRegressionTest.java",
    "src/test/java/io/github/carlos_emr/carlos/web/JspJavaScriptEncodingRegressionTest.java",
    "src/test/java/io/github/carlos_emr/carlos/web/JspLineBreakRegressionTest.java",
    "src/test/java/io/github/carlos_emr/carlos/web/XssSinkEncodingJspRegressionTest.java",
    "src/test/resources/policy/jsp-raw-scriptlet-baseline.txt",
    "src/test/resources/test-context-full.xml",
})
_STANDALONE_PHASE_C_PREFIXES: tuple[str, ...] = (
    "src/main/webapp/WEB-INF/classes/struts-",
    "scripts/coverage/floors/",
    "scripts/coverage/evidence/",
    "codeql/customizations/",
    "docs/",
)


def _is_phase_c_excluded_path(rel: str) -> bool:
    try:
        if str(SCRIPT_DIR.parent) not in sys.path:
            sys.path.insert(0, str(SCRIPT_DIR.parent))
        from cleanroom.inventory import is_phase_c_excluded
        return is_phase_c_excluded(rel)
    except ImportError:
        if rel.startswith("docs/security/cleanroom/"):
            return False
        if rel in _STANDALONE_PHASE_C_EXACT:
            return True
        return any(rel.startswith(p) for p in _STANDALONE_PHASE_C_PREFIXES)


def _validate_safe_token(value: str, label: str) -> str:
    if not SAFE_TOKEN_RE.fullmatch(value) or ".." in value:
        raise ValueError(f"Invalid {label}: {value!r}")
    return value


def run_openssl(args: list[str], input_bytes: bytes | None = None) -> bytes:
    proc = subprocess.run(["openssl", *args], input=input_bytes, capture_output=True)
    if proc.returncode != 0:
        raise RuntimeError(f"openssl {' '.join(args)} failed: {proc.stderr.decode('utf-8', 'replace').strip()}")
    return proc.stdout


def cmd_keygen(out_dir: Path, prefix: str) -> dict:
    _validate_safe_token(prefix, "prefix")
    out_dir.mkdir(parents=True, exist_ok=True)
    priv_path = out_dir / f"{prefix}-privkey.pem"
    pub_path = out_dir / f"{prefix}-pubkey.pem"
    if priv_path.exists() or pub_path.exists():
        raise FileExistsError(f"Refusing to overwrite existing keypair for prefix '{prefix}' in {out_dir}")

    # Generate private key in memory and write atomically with 0600 permissions (no CWE-276 umask race)
    priv_pem = run_openssl(["ecparam", "-name", "prime256v1", "-genkey", "-noout"])
    fd = os.open(str(priv_path), os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
    try:
        os.write(fd, priv_pem)
    finally:
        os.close(fd)

    pub_pem = run_openssl(["pkey", "-pubout"], input_bytes=priv_pem)
    pub_path.write_bytes(pub_pem)
    pub_sha = hashlib.sha256(pub_pem).hexdigest()
    return {
        "privateKey": str(priv_path),
        "publicKey": str(pub_path),
        "publicKeySha256": pub_sha,
    }


def _normalize_manifest_rel_path(repo_root: Path, raw_rel: str) -> tuple[str, Path]:
    if not raw_rel or "\n" in raw_rel or "\r" in raw_rel or "\x00" in raw_rel:
        raise ValueError(f"Invalid manifest path: {raw_rel!r}")
    if raw_rel != raw_rel.strip():
        raise ValueError(f"Manifest path must not have leading or trailing whitespace: {raw_rel!r}")
    if raw_rel.startswith("/") or "\\" in raw_rel:
        raise ValueError(f"Manifest path must be relative POSIX path: {raw_rel!r}")
    posix = PurePosixPath(raw_rel)
    if ".." in posix.parts or posix.as_posix() != raw_rel:
        raise ValueError(f"Non-canonical or traversing manifest path: {raw_rel!r}")
    full = repo_root / raw_rel
    if full.is_symlink():
        raise ValueError(f"Symlink not permitted in subject manifest: {raw_rel}")
    resolved = full.resolve()
    if not resolved.is_relative_to(repo_root.resolve()):
        raise ValueError(f"Manifest path escapes repo_root: {raw_rel}")
    if not full.is_file():
        raise FileNotFoundError(f"Subject file missing: {raw_rel}")
    return raw_rel, full


def build_subject_manifest(
    repo_root: Path,
    paths: list[str],
    metadata: dict[str, str],
    *,
    phase: str | None = None,
) -> bytes:
    if not paths:
        raise ValueError("Subject manifest requires at least one file path")
    for k, v in metadata.items():
        if any(ch in k or ch in v for ch in ("\n", "\r", "\x00")):
            raise ValueError(f"Control characters forbidden in manifest metadata: {k!r}")

    entries: list[str] = []
    for raw_rel in sorted(set(paths)):
        rel, p = _normalize_manifest_rel_path(repo_root, raw_rel)
        if phase == "postflight" and _is_phase_c_excluded_path(rel):
            raise ValueError(f"Phase C excluded path forbidden in Role B postflight seal: {rel}")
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
    _validate_safe_token(stem, "stem")
    out_dir.mkdir(parents=True, exist_ok=True)
    # Snapshot immutable bytes once to eliminate concurrent TOCTOU
    subject_bytes = subject_path.read_bytes()
    pubkey_bytes = pubkey_path.read_bytes()
    subject_sha = hashlib.sha256(subject_bytes).hexdigest()
    pubkey_sha = hashlib.sha256(pubkey_bytes).hexdigest()

    out_subject = out_dir / f"{stem}-subject.sha256"
    if out_subject.resolve() != subject_path.resolve():
        out_subject.write_bytes(subject_bytes)

    sig_bytes = run_openssl(["dgst", "-sha256", "-sign", str(privkey_path)], input_bytes=subject_bytes)
    sig_path = out_dir / f"{stem}.sig"
    sig_path.write_bytes(sig_bytes)

    tsq_bytes = run_openssl(["ts", "-query", "-sha256", "-cert"], input_bytes=subject_bytes)
    tsq_path = out_dir / f"{stem}.tsq"
    tsq_path.write_bytes(tsq_bytes)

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
                "content": base64.b64encode(sig_bytes).decode("ascii"),
                "publicKey": {
                    "content": base64.b64encode(pubkey_bytes).decode("ascii"),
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
        "pubkeySha256": pubkey_sha,
    }


def _pinned_post(url: str, body: bytes, headers: dict[str, str], *, require_https: bool) -> tuple[int, bytes]:
    """Perform a single pinned HTTP/HTTPS POST with redirects disabled and strict host allowlist."""
    parsed = urllib.parse.urlsplit(url)
    host = (parsed.hostname or "").lower()
    if host not in ALLOWED_RELAY_HOSTS:
        raise ValueError(f"Refusing relay POST to non-allowlisted host: {host!r}")
    if require_https and parsed.scheme != "https":
        raise ValueError(f"HTTPS required for relay endpoint: {url}")
    if parsed.scheme not in ("https", "http"):
        raise ValueError(f"Unsupported relay URL scheme: {parsed.scheme!r}")
    path = parsed.path or "/"
    if parsed.query:
        path = f"{path}?{parsed.query}"

    if parsed.scheme == "https":
        conn: http.client.HTTPConnection = http.client.HTTPSConnection(
            host, parsed.port or 443, timeout=30, context=ssl.create_default_context()
        )
    else:
        conn = http.client.HTTPConnection(host, parsed.port or 80, timeout=30)
    try:
        conn.request("POST", path, body=body, headers=headers)
        resp = conn.getresponse()
        data = resp.read()
        if 300 <= resp.status < 400:
            raise RuntimeError(f"Relay endpoint {host} returned unexpected redirect HTTP {resp.status}")
        return resp.status, data
    finally:
        conn.close()


def cmd_relay_submit(
    rekor_req_path: Path,
    tsq_path: Path,
    out_dir: Path,
    stem: str,
    trust_roots_dir: Path = TRUST_ROOTS_DIR,
) -> dict:
    _validate_safe_token(stem, "stem")
    if str(SCRIPT_DIR.parent) not in sys.path:
        sys.path.insert(0, str(SCRIPT_DIR.parent))
    from cleanroom.verify_provenance import load_trust_roots, verify_rekor_entry, verify_tsr

    roots, rekor_pub, tsa_ca, _ = load_trust_roots(trust_roots_dir)
    rekor_url = roots["rekor"]["apiBase"].rstrip("/") + "/api/v1/log/entries"
    tsa_url = roots["tsa"]["url"]
    max_skew = int(roots["tsa"].get("maxClockSkewSeconds", 300))

    rekor_req_bytes = rekor_req_path.read_bytes()
    rekor_req_obj = json.loads(rekor_req_bytes.decode("utf-8"))
    expected_subject_sha = rekor_req_obj["spec"]["data"]["hash"]["value"]

    out_dir.mkdir(parents=True, exist_ok=True)
    sigstore_path = out_dir / f"{stem}.sigstore.json"
    tsr_path = out_dir / f"{stem}.tsr"

    # 1. Idempotent Rekor submission: reuse existing sigstore.json if it verifies offline against request
    rekor_obj: dict | None = None
    if sigstore_path.is_file():
        try:
            _idx, t_rekor, _body = verify_rekor_entry(
                sigstore_path,
                expected_subject_sha,
                rekor_pub,
                roots["rekor"]["logId"],
                roots["rekor"]["checkpointOriginPrefix"],
            )
            rekor_obj = json.loads(sigstore_path.read_text(encoding="utf-8"))
        except (OSError, ValueError, KeyError, json.JSONDecodeError):
            rekor_obj = None

    if rekor_obj is None:
        status, rekor_resp_bytes = _pinned_post(
            rekor_url,
            rekor_req_bytes,
            {"Content-Type": "application/json", "Accept": "application/json"},
            require_https=True,
        )
        if status == 409:
            raise RuntimeError(f"Rekor returned HTTP 409 Conflict (entry already exists for {stem})")
        if status < 200 or status >= 300:
            raise RuntimeError(f"Rekor submission failed with HTTP {status}")
        rekor_obj = json.loads(rekor_resp_bytes.decode("utf-8"))
        with tempfile.NamedTemporaryFile(mode="w", encoding="utf-8", dir=str(out_dir), delete=False) as tfh:
            tfh.write(json.dumps(rekor_obj, indent=2, sort_keys=True) + "\n")
            tmp_sig = Path(tfh.name)
        try:
            _idx, t_rekor, _body = verify_rekor_entry(
                tmp_sig,
                expected_subject_sha,
                rekor_pub,
                roots["rekor"]["logId"],
                roots["rekor"]["checkpointOriginPrefix"],
            )
            os.replace(tmp_sig, sigstore_path)
        except Exception:
            tmp_sig.unlink(missing_ok=True)
            raise

    # 2. Submit RFC 3161 .tsq to DigiCert TSA and verify offline with -queryfile + -x509_strict BEFORE writing
    tsq_bytes = tsq_path.read_bytes()
    status, tsr_bytes = _pinned_post(
        tsa_url,
        tsq_bytes,
        {"Content-Type": "application/timestamp-query"},
        require_https=False,
    )
    if status < 200 or status >= 300:
        raise RuntimeError(f"TSA submission failed with HTTP {status}")

    with tempfile.NamedTemporaryFile(mode="wb", dir=str(out_dir), delete=False) as tfh:
        tfh.write(tsr_bytes)
        tmp_tsr = Path(tfh.name)
    try:
        t_tsa = verify_tsr(tmp_tsr, None, tsa_ca, queryfile=tsq_path, expected_sha256=expected_subject_sha)
        if abs(t_rekor - t_tsa) > max_skew:
            raise ValueError(f"Rekor/TSA clock skew {abs(t_rekor - t_tsa)}s > {max_skew}s for {stem}")
        os.replace(tmp_tsr, tsr_path)
    except Exception:
        tmp_tsr.unlink(missing_ok=True)
        raise

    _uuid, entry = next(iter(rekor_obj.items()))
    return {
        "sigstore": str(sigstore_path),
        "tsr": str(tsr_path),
        "rekorLogIndex": entry.get("logIndex"),
        "rekorIntegratedTime": entry.get("integratedTime"),
        "tsaGenTime": t_tsa,
    }


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="command", required=True)

    p_bm = sub.add_parser("build-manifest", help="Build deterministic sorted SHA-256 subject manifest")
    p_bm.add_argument("--repo-root", type=Path, required=True)
    p_bm.add_argument("--out", type=Path, required=True)
    p_bm.add_argument("--phase", choices=("preflight", "postflight"), default=None)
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
        data = build_subject_manifest(args.repo_root, paths, metadata, phase=args.phase)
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
