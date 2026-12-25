#!/usr/bin/env python3
# Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later
"""Clean-Room v2 offline provenance & Batch 9.0b backport verifier (F2/F3/F8/Rule 3).

Stdlib-only + local openssl/git (ZERO network calls, ZERO pip dependencies).
"""
from __future__ import annotations

import argparse
import base64
import binascii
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
if str(SCRIPT_DIR.parent) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR.parent))

from cleanroom.git_env import clean_git_env  # noqa: E402

# Kept in exact parity with cleanroom.inventory.PHASE_C_EXCLUDED_EXACT (tested in test_cleanroom_v2.py).
_FALLBACK_PHASE_C_EXACT: frozenset[str] = frozenset({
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
_FALLBACK_PHASE_C_PREFIXES: tuple[str, ...] = (
    "src/main/webapp/WEB-INF/classes/struts-",
    "scripts/coverage/floors/",
    "scripts/coverage/evidence/",
    "codeql/customizations/",
    "docs/",
)

try:
    from cleanroom.inventory import is_phase_c_excluded  # noqa: E402
except ImportError:
    def is_phase_c_excluded(rel_path: str) -> bool:
        if rel_path.startswith("docs/security/cleanroom/"):
            return False
        if rel_path in _FALLBACK_PHASE_C_EXACT:
            return True
        return any(rel_path.startswith(p) for p in _FALLBACK_PHASE_C_PREFIXES)

DEFAULT_TRUST_ROOTS = SCRIPT_DIR / "trust-roots"
SLICE_ORDER = ("a", "b", "c", "d", "e", "f")
HEX40_RE = re.compile(r"^[0-9a-f]{40}$")
HEX64_RE = re.compile(r"^[0-9a-f]{64}$")
SAFE_STEM_RE = re.compile(r"^[A-Za-z0-9][A-Za-z0-9._-]{0,127}$")
SHA256_OID_DER = bytes.fromhex("0609608648016503040201")  # OID 2.16.840.1.101.3.4.2.1


def run_cmd(args: list[str], cwd: Path | None = None, input_bytes: bytes | None = None) -> subprocess.CompletedProcess[bytes]:
    env = clean_git_env() if args and args[0] == "git" else None
    return subprocess.run(args, cwd=str(cwd) if cwd else None, input=input_bytes, capture_output=True, env=env)


def run_openssl(args: list[str], input_bytes: bytes | None = None) -> bytes:
    proc = run_cmd(["openssl", *args], input_bytes=input_bytes)
    if proc.returncode != 0:
        raise ValueError(f"openssl {' '.join(args)} failed: {proc.stderr.decode('utf-8', 'replace').strip()}")
    return proc.stdout


def _b64_strict(value: str, label: str) -> bytes:
    if not isinstance(value, str) or not value:
        raise ValueError(f"Missing or non-string base64 field: {label}")
    try:
        return base64.b64decode(value, validate=True)
    except (binascii.Error, ValueError) as exc:
        raise ValueError(f"Invalid base64 in {label}: {exc}") from None


def _parse_iso_or_unix_ts(val: object, label: str) -> int:
    if type(val) is int:
        return val
    if isinstance(val, str):
        s = val.strip()
        if s.endswith("Z"):
            s = s[:-1] + "+00:00"
        dt = datetime.datetime.fromisoformat(s)
        if dt.tzinfo is None:
            dt = dt.replace(tzinfo=datetime.timezone.utc)
        return int(dt.timestamp())
    raise ValueError(f"Invalid timestamp for {label}: {val!r}")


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
    if type(index) is not int or type(tree_size) is not int:
        raise ValueError("Merkle index and treeSize must be strict integers")
    if index < 0 or index >= tree_size:
        raise ValueError(f"Invalid Merkle index {index} for treeSize {tree_size}")
    if not isinstance(hashes_hex, list):
        raise ValueError("Merkle proof hashes must be a list")
    inner = (index ^ (tree_size - 1)).bit_length()
    border = bin(index >> inner).count("1")
    if len(hashes_hex) != inner + border:
        raise ValueError(f"Merkle proof length {len(hashes_hex)} != expected {inner + border}")
    cur = leaf_hash
    idx = index
    for h_hex in hashes_hex[:inner]:
        if not isinstance(h_hex, str) or not HEX64_RE.fullmatch(h_hex):
            raise ValueError(f"Invalid 32-byte Merkle sibling hash: {h_hex!r}")
        sib = bytes.fromhex(h_hex)
        if idx & 1:
            cur = hashlib.sha256(b"\x01" + sib + cur).digest()
        else:
            cur = hashlib.sha256(b"\x01" + cur + sib).digest()
        idx >>= 1
    for h_hex in hashes_hex[inner:]:
        if not isinstance(h_hex, str) or not HEX64_RE.fullmatch(h_hex):
            raise ValueError(f"Invalid 32-byte Merkle border hash: {h_hex!r}")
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


def verify_rekor_entry(
    sigstore_path: Path,
    expected_subject_sha: str,
    rekor_pubkey_path: Path,
    expected_log_id: str,
    expected_origin_prefix: str = "rekor.sigstore.dev - ",
) -> tuple[int, int, dict]:
    """Verify Rekor SET, RFC 6962 inclusion proof, checkpoint note, and hashedrekord subject SHA-256."""
    wrapper = json.loads(sigstore_path.read_text(encoding="utf-8"))
    if not isinstance(wrapper, dict) or len(wrapper) != 1:
        raise ValueError(f"{sigstore_path}: expected single-entry Rekor JSON object")
    _uuid, entry = next(iter(wrapper.items()))

    if entry.get("logID") != expected_log_id:
        raise ValueError(f"{sigstore_path}: logID mismatch")
    if type(entry.get("logIndex")) is not int or type(entry.get("integratedTime")) is not int:
        raise ValueError(f"{sigstore_path}: logIndex and integratedTime must be strict integers")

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
    set_sig = _b64_strict(entry["verification"]["signedEntryTimestamp"], "signedEntryTimestamp")
    verify_ecdsa_sha256(rekor_pubkey_path, set_payload, set_sig)

    # 2. Verify RFC 6962 Merkle inclusion proof (note: shard-local proof.logIndex vs global entry.logIndex)
    body_bytes = _b64_strict(entry["body"], "body")
    leaf_hash = hashlib.sha256(b"\x00" + body_bytes).digest()
    proof = entry["verification"]["inclusionProof"]
    computed_root = compute_rfc6962_root(
        leaf_hash, proof.get("logIndex"), proof.get("treeSize"), proof.get("hashes")
    )
    if computed_root.hex() != proof.get("rootHash"):
        raise ValueError(f"{sigstore_path}: Merkle inclusion root mismatch")

    # 3. Verify signed checkpoint origin prefix, 4-byte key-ID, treeSize, rootHash, & ECDSA sig
    checkpoint = proof["checkpoint"]
    if not isinstance(checkpoint, str) or "\n\n" not in checkpoint:
        raise ValueError(f"{sigstore_path}: checkpoint missing signed-note separator")
    note_body, sig_block = checkpoint.split("\n\n", 1)
    note_lines = note_body.split("\n")
    if len(note_lines) < 3:
        raise ValueError(f"{sigstore_path}: malformed checkpoint note body")
    origin_line = note_lines[0].strip()
    if not origin_line.startswith(expected_origin_prefix):
        raise ValueError(f"{sigstore_path}: unexpected checkpoint origin '{origin_line}'")
    if not note_lines[1].strip().isdigit() or int(note_lines[1].strip()) != proof["treeSize"]:
        raise ValueError(f"{sigstore_path}: checkpoint treeSize mismatch")
    if _b64_strict(note_lines[2].strip(), "checkpoint rootHash").hex() != proof["rootHash"]:
        raise ValueError(f"{sigstore_path}: checkpoint rootHash mismatch")

    expected_key_id = bytes.fromhex(expected_log_id)[:4]
    signed_note = (note_body + "\n").encode("utf-8")
    note_ok = False
    for line in sig_block.splitlines():
        parts = line.strip().split()
        if len(parts) < 3 or parts[0] != "\u2014":
            continue
        try:
            raw = _b64_strict(parts[-1], "checkpoint signature")
        except ValueError:
            continue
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
    if spec["data"]["hash"]["algorithm"] != "sha256" or spec["data"]["hash"]["value"] != expected_subject_sha:
        raise ValueError(f"{sigstore_path}: hashedrekord subject SHA-256 mismatch")

    return entry["logIndex"], entry["integratedTime"], body_obj


def verify_rekor_bundle(
    sigstore_path: Path,
    subject_path: Path,
    enrolled_pubkeys: list[tuple[Path, str]],
    rekor_pubkey_path: Path,
    expected_log_id: str,
    expected_origin_prefix: str = "rekor.sigstore.dev - ",
) -> tuple[int, int, str]:
    """Verify Sigstore Rekor hashedrekord v0.0.1 bundle offline (all 5 checks, pinned ECDSA only)."""
    subject_bytes = subject_path.read_bytes()
    expected_sha = hashlib.sha256(subject_bytes).hexdigest()
    log_idx, integrated_time, body_obj = verify_rekor_entry(
        sigstore_path, expected_sha, rekor_pubkey_path, expected_log_id, expected_origin_prefix
    )
    spec = body_obj["spec"]

    # 5. Strictly pinned enrolled ECDSA P-256 pubkeys ONLY (NO Fulcio X.509 fallback per F8)
    pub_pem_bytes = _b64_strict(spec["signature"]["publicKey"]["content"], "publicKey")
    if b"BEGIN CERTIFICATE" in pub_pem_bytes:
        raise ValueError(f"{sigstore_path}: Fulcio X.509 certificate fallback is forbidden in Clean-Room v2")
    art_sig = _b64_strict(spec["signature"]["content"], "signature")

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
    return log_idx, integrated_time, matched_key_path.name


def _der_read_tlv(buf: bytes, offset: int) -> tuple[int, bytes, int]:
    if offset >= len(buf):
        raise ValueError("Truncated DER element")
    tag = buf[offset]
    offset += 1
    if offset >= len(buf):
        raise ValueError("Truncated DER length")
    first = buf[offset]
    offset += 1
    if first & 0x80:
        num_octets = first & 0x7F
        if num_octets == 0 or offset + num_octets > len(buf):
            raise ValueError("Indefinite or truncated DER length")
        length = int.from_bytes(buf[offset:offset + num_octets], "big")
        offset += num_octets
    else:
        length = first
    end = offset + length
    if end > len(buf):
        raise ValueError("DER element overflows buffer")
    return tag, buf[offset:end], end


def _parse_tst_info_der(tst_der: bytes) -> tuple[str, int]:
    """Parse RFC 3161 TSTInfo DER: enforce SHA-256 OID, return (imprint_hex, gen_time_unix)."""
    tag, seq, _ = _der_read_tlv(tst_der, 0)
    if tag != 0x30:
        raise ValueError("TSTInfo is not a DER SEQUENCE")
    pos = 0
    # version INTEGER, policy OID, messageImprint SEQUENCE, serialNumber INTEGER, genTime GeneralizedTime
    _t, _ver, pos = _der_read_tlv(seq, pos)
    _t, _pol, pos = _der_read_tlv(seq, pos)
    m_tag, imprint_seq, pos = _der_read_tlv(seq, pos)
    if m_tag != 0x30:
        raise ValueError("TSTInfo.messageImprint is not a SEQUENCE")
    alg_tag, alg_seq, m_pos = _der_read_tlv(imprint_seq, 0)
    if alg_tag != 0x30 or not alg_seq.startswith(SHA256_OID_DER):
        raise ValueError("TSTInfo.messageImprint.hashAlgorithm is NOT SHA-256 (downgrade refused)")
    hash_tag, hash_bytes, _ = _der_read_tlv(imprint_seq, m_pos)
    if hash_tag != 0x04 or len(hash_bytes) != 32:
        raise ValueError("TSTInfo.messageImprint.hashedMessage is not a 32-byte OCTET STRING")
    _t, _serial, pos = _der_read_tlv(seq, pos)
    gt_tag, gt_bytes, _ = _der_read_tlv(seq, pos)
    if gt_tag != 0x18:
        raise ValueError("TSTInfo.genTime is not ASN.1 GeneralizedTime")
    gt_str = gt_bytes.decode("ascii")
    m_gt = re.fullmatch(r"(\d{4})(\d{2})(\d{2})(\d{2})(\d{2})(\d{2})(?:\.\d+)?Z", gt_str)
    if not m_gt:
        raise ValueError(f"Unsupported RFC 3161 GeneralizedTime: {gt_str!r}")
    dt = datetime.datetime(
        int(m_gt.group(1)), int(m_gt.group(2)), int(m_gt.group(3)),
        int(m_gt.group(4)), int(m_gt.group(5)), int(m_gt.group(6)),
        tzinfo=datetime.timezone.utc,
    )
    return hash_bytes.hex(), int(dt.timestamp())


def parse_tsr_tst_info(tsr_path: Path) -> tuple[str, int]:
    """Unwrap TimeStampResp -> TimeStampToken -> DER TSTInfo and enforce PKIStatus + SHA-256."""
    # Check PKIStatus via DER header of TimeStampResp: SEQUENCE { PKIStatusInfo SEQUENCE { status INTEGER }, token }
    raw_tsr = tsr_path.read_bytes()
    r_tag, r_seq, _ = _der_read_tlv(raw_tsr, 0)
    if r_tag != 0x30:
        raise ValueError(f"{tsr_path}: TimeStampResp is not a DER SEQUENCE")
    si_tag, si_seq, _ = _der_read_tlv(r_seq, 0)
    if si_tag != 0x30:
        raise ValueError(f"{tsr_path}: PKIStatusInfo is not a DER SEQUENCE")
    st_tag, st_bytes, _ = _der_read_tlv(si_seq, 0)
    if st_tag != 0x02 or int.from_bytes(st_bytes, "big") not in (0, 1):
        raise ValueError(f"{tsr_path}: RFC 3161 PKIStatus not granted (0 or 1)")

    token_der = run_openssl(["ts", "-reply", "-in", str(tsr_path), "-token_out"])
    tst_der = run_openssl(["cms", "-verify", "-noverify", "-inform", "DER"], input_bytes=token_der)
    return _parse_tst_info_der(tst_der)


def verify_tsr(
    tsr_path: Path,
    subject_path: Path | None,
    tsa_ca_path: Path,
    *,
    queryfile: Path | None = None,
    expected_sha256: str | None = None,
) -> int:
    """Verify RFC 3161 .tsr anchored at genTime via `openssl ts -verify -in <tsr> -x509_strict` + DER TSTInfo."""
    imprint_hex, gen_time = parse_tsr_tst_info(tsr_path)
    if subject_path is not None:
        want = hashlib.sha256(subject_path.read_bytes()).hexdigest()
        if imprint_hex != want:
            raise ValueError(f"{tsr_path}: TSTInfo SHA-256 imprint mismatch")
    elif expected_sha256 is not None and imprint_hex != expected_sha256:
        raise ValueError(f"{tsr_path}: TSTInfo SHA-256 imprint mismatch against expected digest")

    cmd = ["openssl", "ts", "-verify", "-in", str(tsr_path), "-CAfile", str(tsa_ca_path), "-attime", str(gen_time), "-x509_strict"]
    if queryfile is not None:
        cmd.extend(["-queryfile", str(queryfile)])
    elif subject_path is not None:
        cmd.extend(["-data", str(subject_path)])
    else:
        raise ValueError("verify_tsr requires either subject_path or queryfile")

    proc = run_cmd(cmd)
    if proc.returncode != 0:
        raise ValueError(
            f"{tsr_path}: openssl ts -verify -attime {gen_time} -x509_strict failed: "
            f"{proc.stderr.decode('utf-8', 'replace').strip()}"
        )
    return gen_time


def parse_subject_headers_and_entries(subject_text: str, label: str = "subject") -> tuple[dict[str, str], dict[str, str]]:
    headers: dict[str, str] = {}
    mapping: dict[str, str] = {}
    for raw_line in subject_text.split("\n"):
        line = raw_line.rstrip("\r")
        if not line.strip():
            continue
        if line.lstrip().startswith("#"):
            hdr = line.strip()[1:].strip()
            if "=" in hdr:
                k, v = hdr.split("=", 1)
                headers[k.strip()] = v.strip()
            continue
        parts = line.split("  ", 1)
        if len(parts) != 2 or not HEX64_RE.fullmatch(parts[0]) or not parts[1]:
            raise ValueError(f"{label}: malformed subject hash line '{line}'")
        mapping[parts[1]] = parts[0]
    return headers, mapping


def parse_subject_sha256(subject_path: Path) -> dict[str, str]:
    _, mapping = parse_subject_headers_and_entries(subject_path.read_text(encoding="utf-8"), str(subject_path))
    return mapping


def _git_show_bytes(repo_root: Path, ref: str, rel_path: str) -> bytes:
    proc = run_cmd(["git", "-C", str(repo_root), "show", f"{ref}:{rel_path}"])
    if proc.returncode != 0:
        raise FileNotFoundError(f"git object missing: {ref}:{rel_path}")
    return proc.stdout


def _git_parse_z_name_status(raw: bytes) -> list[tuple[str, str]]:
    tokens = [t.decode("utf-8", errors="surrogateescape") for t in raw.split(b"\0") if t]
    pairs: list[tuple[str, str]] = []
    i = 0
    while i + 1 < len(tokens):
        status = tokens[i]
        path = tokens[i + 1]
        pairs.append((status, path))
        i += 2
    return pairs


def verify_pr_base_immutability(
    repo_root: Path,
    pr_base_sha: str,
    head_ref: str,
    provenance_root: str = "docs/security/cleanroom/",
) -> list[str]:
    """Fail if PR alters/deletes/appends into any already-committed sealed provenance package or mutates trust roots."""
    errors: list[str] = []

    # 1. Enumerate all sealed package dirs existing at pr_base_sha
    ls_proc = run_cmd(["git", "-C", str(repo_root), "ls-tree", "-r", "--name-only", pr_base_sha, "--", provenance_root])
    frozen_pkg_dirs: set[str] = set()
    if ls_proc.returncode == 0:
        for rel in ls_proc.stdout.decode("utf-8", errors="replace").splitlines():
            if rel.endswith(("/cleanroom-manifest.json", "/backport-manifest.json")):
                frozen_pkg_dirs.add(str(Path(rel).parent.as_posix()) + "/")
            elif rel.startswith("docs/security/cleanroom/oneid-6440/"):
                frozen_pkg_dirs.add("docs/security/cleanroom/oneid-6440/")

    diff_proc = run_cmd([
        "git", "-C", str(repo_root), "diff", "--name-status", "--no-renames", "-z",
        f"{pr_base_sha}..{head_ref}", "--", provenance_root,
    ])
    if diff_proc.returncode != 0:
        return [f"pr_base_immutability: git diff failed: {diff_proc.stderr.decode('utf-8', 'replace').strip()}"]

    for status, path in _git_parse_z_name_status(diff_proc.stdout):
        if any(path.startswith(pkg_dir) for pkg_dir in frozen_pkg_dirs):
            errors.append(f"pr_base_immutability violation: sealed package mutated ({status} {path})")
        elif not status.startswith("A"):
            errors.append(f"pr_base_immutability violation: existing provenance file altered ({status} {path})")

    # 2. Protect existing enrolled keys and pinned Rekor/TSA root files from in-place mutation/deletion
    tr_proc = run_cmd([
        "git", "-C", str(repo_root), "diff", "--name-status", "--no-renames", "-z",
        f"{pr_base_sha}..{head_ref}", "--", "scripts/ci/cleanroom/trust-roots/",
    ])
    if tr_proc.returncode == 0:
        for status, path in _git_parse_z_name_status(tr_proc.stdout):
            if path in (
                "scripts/ci/cleanroom/trust-roots/rekor-pubkey.pem",
                "scripts/ci/cleanroom/trust-roots/tsa-root-ca.pem",
            ):
                errors.append(f"pr_base_immutability violation: pinned trust root altered ({status} {path})")
            elif path.startswith("scripts/ci/cleanroom/trust-roots/enrolled-keys/") and path.endswith(".pem"):
                if not status.startswith("A"):
                    errors.append(f"pr_base_immutability violation: existing enrolled key mutated ({status} {path})")
            elif path == "scripts/ci/cleanroom/trust-roots/rekor-trusted-roots.json":
                if status.startswith("D"):
                    errors.append(f"pr_base_immutability violation: trust-roots manifest deleted ({path})")
                elif not status.startswith("A"):
                    try:
                        base_roots = json.loads(_git_show_bytes(repo_root, pr_base_sha, path).decode("utf-8"))
                        head_roots = json.loads(_git_show_bytes(repo_root, head_ref, path).decode("utf-8"))
                    except (FileNotFoundError, json.JSONDecodeError, UnicodeDecodeError) as exc:
                        errors.append(f"pr_base_immutability violation: unreadable trust-roots manifest ({exc})")
                        continue
                    for fixed_key in ("schemaVersion", "rekor", "tsa", "oneid6440RunPubkeys", "enrolledKeysDir"):
                        if base_roots.get(fixed_key) != head_roots.get(fixed_key):
                            errors.append(f"pr_base_immutability violation: trust-roots '{fixed_key}' mutated")
                    base_enrolled = base_roots.get("enrolledRunKeys", {})
                    head_enrolled = head_roots.get("enrolledRunKeys", {})
                    allowed_transitions = {
                        ("active", "retired"),
                        ("active", "revoked"),
                        ("retired", "revoked"),
                    }
                    for kname, base_pol in base_enrolled.items():
                        if kname not in head_enrolled:
                            errors.append(f"pr_base_immutability violation: enrolled key '{kname}' removed")
                        else:
                            head_pol = head_enrolled[kname]
                            # Allow ONLY monotonic retirement/revocation status transitions; forbid altering sha256/enrolledAt/scopes/retiredAt
                            for imm_field in ("sha256", "enrolledAt", "allowedStems", "allowedPackageDirs"):
                                if base_pol.get(imm_field) != head_pol.get(imm_field):
                                    errors.append(
                                        f"pr_base_immutability violation: enrolled key '{kname}' field '{imm_field}' mutated"
                                    )
                            base_status = base_pol.get("status", "active")
                            head_status = head_pol.get("status", "active")
                            if head_status not in ("active", "retired", "revoked"):
                                errors.append(
                                    f"pr_base_immutability violation: enrolled key '{kname}' has invalid status '{head_status}'"
                                )
                            elif head_status != base_status and (base_status, head_status) not in allowed_transitions:
                                errors.append(
                                    f"pr_base_immutability violation: enrolled key '{kname}' illegal status transition "
                                    f"'{base_status}' -> '{head_status}'"
                                )
                            if "retiredAt" in base_pol and head_pol.get("retiredAt") != base_pol.get("retiredAt"):
                                errors.append(
                                    f"pr_base_immutability violation: enrolled key '{kname}' field 'retiredAt' mutated"
                                )
                            if head_status == "retired":
                                if "retiredAt" not in head_pol:
                                    errors.append(
                                        f"pr_base_immutability violation: retired enrolled key '{kname}' missing retiredAt"
                                    )
                                else:
                                    try:
                                        _parse_iso_or_unix_ts(head_pol["retiredAt"], f"{kname}.retiredAt")
                                    except ValueError as exc:
                                        errors.append(
                                            f"pr_base_immutability violation: invalid retiredAt for '{kname}' ({exc})"
                                        )

    return errors


def _resolve_introducing_commit(repo_root: Path, manifest_rel: str, head_ref: str) -> str:
    proc = run_cmd([
        "git", "-C", str(repo_root), "log", "--diff-filter=A", "--format=%H", "-n", "1", head_ref, "--", manifest_rel,
    ])
    sha = proc.stdout.decode("utf-8", errors="replace").strip() if proc.returncode == 0 else ""
    return sha or head_ref


def verify_package_dir(
    package_dir: Path,
    trust_roots_dir: Path,
    repo_root: Path | None = None,
    pr_base_sha: str | None = None,
    head_ref: str = "HEAD",
    *,
    historical_at_introducing_commit: bool = False,
    stats: dict[str, int] | None = None,
) -> list[str]:
    errors: list[str] = []
    pkg_stats: dict[str, int] = {
        "unverifiedPreflightSpecs": 0,
        "missingPreflightCharTests": 0,
        "unresolvableBatchCommits": 0,
        "malformedBatchCommits": 0,
    }
    roots, rekor_pub, tsa_ca, _ = load_trust_roots(trust_roots_dir)
    max_skew = int(roots["tsa"].get("maxClockSkewSeconds", 300))

    manifest_path = package_dir / "cleanroom-manifest.json"
    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    enrolled_dir = trust_roots_dir / roots.get("enrolledKeysDir", "enrolled-keys")
    pkg_name = package_dir.name

    # Resolve enrolled run keys authoritatively from pr_base_sha trust-roots (rekor-trusted-roots.json)
    roots_key_registry: dict = roots.get("enrolledRunKeys", {})
    enrolled_keys: list[tuple[Path, str]] = []
    key_policies: dict[str, dict] = {}
    if roots_key_registry:
        for kname, kmeta in roots_key_registry.items():
            if "/" in kname or ".." in kname:
                errors.append(f"Invalid enrolled key filename in trust roots: {kname}")
                continue
            kpath = enrolled_dir / kname
            if not kpath.is_file():
                errors.append(f"Enrolled key missing from trust roots: {kname}")
                continue
            enrolled_keys.append((kpath, kmeta["sha256"]))
            key_policies[kname] = kmeta
    else:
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
            key_policies[kname] = key_entry

    if not enrolled_keys:
        errors.append("No enrolled run keys configured")
        if stats is not None:
            stats.update(pkg_stats)
        return errors

    seals = manifest.get("seals", [])
    if not isinstance(seals, list) or not seals:
        errors.append("cleanroom-manifest.json must contain a non-empty 'seals' list")
        if stats is not None:
            stats.update(pkg_stats)
        return errors

    verify_ref = head_ref
    if repo_root is not None and historical_at_introducing_commit:
        try:
            manifest_rel = manifest_path.resolve().relative_to(repo_root.resolve()).as_posix()
            verify_ref = _resolve_introducing_commit(repo_root, manifest_rel, head_ref)
        except ValueError:
            verify_ref = head_ref

    seen_stems: set[str] = set()
    prev_idx1: int | None = None
    prev_t1_rekor: int | None = None
    prev_t1_tsa: int | None = None
    latest_sealed_blob: dict[str, tuple[str, str]] = {}
    preflight_sealed: dict[str, tuple[str, str]] = {}
    expected_cb_manifest_sha = manifest.get("cleanBaseManifestSha256")
    expected_cb_sha = manifest.get("cleanBaseSha")

    for seal in seals:
        if not isinstance(seal, dict):
            errors.append(f"Malformed seal entry (expected object): {seal!r}")
            continue
        stem = seal.get("stem", "")
        if not isinstance(stem, str) or not SAFE_STEM_RE.fullmatch(stem) or ".." in stem:
            errors.append(f"Invalid seal stem: {stem!r}")
            continue
        if stem in seen_stems:
            errors.append(f"Duplicate seal stem: {stem}")
            continue
        seen_stems.add(stem)

        seals_dir = package_dir / "seals"
        pre_subj = seals_dir / f"{stem}-preflight-subject.sha256"
        pre_sig = seals_dir / f"{stem}-preflight.sigstore.json"
        pre_tsr = seals_dir / f"{stem}-preflight.tsr"
        post_subj = seals_dir / f"{stem}-postflight-subject.sha256"
        post_sig = seals_dir / f"{stem}-postflight.sigstore.json"
        post_tsr = seals_dir / f"{stem}-postflight.tsr"

        try:
            idx0, t0_rekor, key0 = verify_rekor_bundle(
                pre_sig, pre_subj, enrolled_keys, rekor_pub,
                roots["rekor"]["logId"], roots["rekor"]["checkpointOriginPrefix"],
            )
            t0_tsa = verify_tsr(pre_tsr, pre_subj, tsa_ca)
            if abs(t0_rekor - t0_tsa) > max_skew:
                errors.append(f"{stem}: preflight Rekor/TSA clock skew {abs(t0_rekor - t0_tsa)}s > {max_skew}s")

            idx1, t1_rekor, key1 = verify_rekor_bundle(
                post_sig, post_subj, enrolled_keys, rekor_pub,
                roots["rekor"]["logId"], roots["rekor"]["checkpointOriginPrefix"],
            )
            t1_tsa = verify_tsr(post_tsr, post_subj, tsa_ca)
            if abs(t1_rekor - t1_tsa) > max_skew:
                errors.append(f"{stem}: postflight Rekor/TSA clock skew {abs(t1_rekor - t1_tsa)}s > {max_skew}s")

            if key0 != key1:
                errors.append(f"{stem}: preflight key ({key0}) does not match postflight key ({key1})")

            # Enforce authoritative enrolledRunKeys lifecycle policy (active | retired | revoked)
            for kname, t_r, t_t, is_post in ((key0, t0_rekor, t0_tsa, False), (key1, t1_rekor, t1_tsa, True)):
                pol = key_policies.get(kname, {})
                status = pol.get("status", "active")
                if status == "revoked":
                    errors.append(f"{stem}: key {kname} is revoked")
                elif status not in ("active", "retired"):
                    errors.append(f"{stem}: key {kname} has unknown status '{status}'")
                allowed_stems = pol.get("allowedStems")
                if allowed_stems is not None and stem not in allowed_stems:
                    errors.append(f"{stem}: key {kname} not authorized for stem '{stem}'")
                allowed_pkgs = pol.get("allowedPackageDirs")
                if allowed_pkgs is not None and pkg_name not in allowed_pkgs:
                    errors.append(f"{stem}: key {kname} not authorized for package '{pkg_name}'")
                if "enrolledAt" in pol:
                    enr = _parse_iso_or_unix_ts(pol["enrolledAt"], f"{kname}.enrolledAt")
                    if t_r < enr or t_t < enr:
                        errors.append(f"{stem}: seal timestamp precedes key enrollment ({kname})")
                if status == "retired":
                    if "retiredAt" not in pol:
                        errors.append(f"{stem}: retired key {kname} missing retiredAt")
                    else:
                        ret = _parse_iso_or_unix_ts(pol["retiredAt"], f"{kname}.retiredAt")
                        if t_r > ret or t_t > ret:
                            phase_label = "postflight" if is_post else "preflight"
                            errors.append(f"{stem}: {phase_label} timestamp exceeds retiredAt for key {kname}")

            if not (idx0 < idx1 and t0_rekor < t1_rekor and t0_tsa < t1_tsa):
                errors.append(f"{stem}: non-monotonic preflight/postflight Rekor index or timestamps (T_0 >= T_1)")
            if prev_idx1 is not None and not (prev_idx1 < idx0):
                errors.append(f"{stem}: Rekor logIndex ({idx0}) does not follow previous postflight ({prev_idx1})")
            if prev_t1_rekor is not None and not (prev_t1_rekor < t0_rekor):
                errors.append(f"{stem}: T_0 Rekor ({t0_rekor}) does not follow previous T_1 ({prev_t1_rekor})")
            if prev_t1_tsa is not None and not (prev_t1_tsa <= t0_tsa):
                errors.append(f"{stem}: T_0 TSA ({t0_tsa}) precedes previous T_1 TSA ({prev_t1_tsa})")
            prev_idx1, prev_t1_rekor, prev_t1_tsa = idx1, t1_rekor, t1_tsa

            # Parse & validate preflight subject manifest
            pre_headers, pre_entries = parse_subject_headers_and_entries(
                pre_subj.read_text(encoding="utf-8"), str(pre_subj)
            )
            seal_cb_sha = seal.get("cleanBaseSha") or expected_cb_sha
            seal_cb_manifest_sha = seal.get("cleanBaseManifestSha256") or expected_cb_manifest_sha
            if seal_cb_sha and "cleanBaseSha" in pre_headers and pre_headers["cleanBaseSha"] != seal_cb_sha:
                errors.append(f"{stem}: preflight cleanBaseSha header mismatch")
            if seal_cb_manifest_sha:
                pre_cb_sha = pre_entries.get("clean-base-manifest.json") or pre_headers.get("cleanBaseManifestSha256")
                if pre_cb_sha is not None and pre_cb_sha != seal_cb_manifest_sha:
                    errors.append(f"{stem}: preflight cleanBaseManifestSha256 mismatch")

            for rel_path, expected_sha in pre_entries.items():
                if rel_path.startswith("src/test/java/io/github/carlos_emr/carlos/cleanroom/"):
                    preflight_sealed[rel_path] = (stem, expected_sha)
                elif rel_path.startswith("docs/security/cleanroom/") and rel_path.endswith("-postflight-subject.sha256") and repo_root is not None:
                    try:
                        chained_bytes = _git_show_bytes(repo_root, verify_ref, rel_path)
                        if hashlib.sha256(chained_bytes).hexdigest() != expected_sha:
                            errors.append(f"{stem}: preflight chain hash mismatch for {rel_path}")
                    except FileNotFoundError:
                        errors.append(f"{stem}: preflight chain target missing at {verify_ref}: {rel_path}")
                elif rel_path != "clean-base-manifest.json":
                    pkg_stats["unverifiedPreflightSpecs"] += 1

            # Parse & validate postflight subject manifest
            post_headers, sealed_blobs = parse_subject_headers_and_entries(
                post_subj.read_text(encoding="utf-8"), str(post_subj)
            )
            raw_batch_commit = post_headers.get("batchCommit")
            batch_commit: str | None = None
            if raw_batch_commit is not None:
                if HEX40_RE.fullmatch(raw_batch_commit):
                    batch_commit = raw_batch_commit
                else:
                    pkg_stats["malformedBatchCommits"] += 1
                    errors.append(f"{stem}: malformed batchCommit header '{raw_batch_commit}'")
            has_batch_commit = False
            if repo_root is not None and batch_commit is not None:
                has_batch_commit = run_cmd(
                    ["git", "-C", str(repo_root), "cat-file", "-e", f"{batch_commit}^{{commit}}"]
                ).returncode == 0
                if not has_batch_commit:
                    pkg_stats["unresolvableBatchCommits"] += 1
                    if pr_base_sha is not None and not historical_at_introducing_commit:
                        errors.append(
                            f"{stem}: postflight batchCommit {batch_commit} is not resolvable in repository"
                        )

            for rel_path, expected_sha in sealed_blobs.items():
                if is_phase_c_excluded(rel_path):
                    errors.append(f"{stem}: Phase C excluded path sealed inside Role B postflight: {rel_path}")
                    continue
                latest_sealed_blob[rel_path] = (stem, expected_sha)
                if has_batch_commit and repo_root is not None and not rel_path.startswith("docs/security/cleanroom/"):
                    try:
                        c_bytes = _git_show_bytes(repo_root, batch_commit, rel_path)
                        if hashlib.sha256(c_bytes).hexdigest() != expected_sha:
                            errors.append(f"{stem}: blob SHA-256 mismatch at batchCommit {batch_commit[:10]} for {rel_path}")
                    except FileNotFoundError:
                        errors.append(f"{stem}: sealed batchPath missing at batchCommit {batch_commit[:10]}: {rel_path}")
        except (OSError, ValueError, KeyError, json.JSONDecodeError) as exc:
            errors.append(f"{stem}: seal verification failed: {exc}")

    # Verify latest sealed postflight blobs AND head-present preflight char tests strictly via git show (verify_ref)
    if repo_root is not None:
        for rel_path, (latest_stem, expected_sha) in sorted(latest_sealed_blob.items()):
            try:
                actual_bytes = _git_show_bytes(repo_root, verify_ref, rel_path)
            except FileNotFoundError:
                errors.append(f"{latest_stem}: latest sealed batchPath missing at {verify_ref}: {rel_path}")
                continue
            if hashlib.sha256(actual_bytes).hexdigest() != expected_sha:
                errors.append(f"{latest_stem}: latest sealed blob SHA-256 mismatch at {verify_ref} for {rel_path}")

        for rel_path, (pre_stem, expected_sha) in sorted(preflight_sealed.items()):
            try:
                actual_bytes = _git_show_bytes(repo_root, verify_ref, rel_path)
            except FileNotFoundError:
                pkg_stats["missingPreflightCharTests"] += 1
                continue
            if hashlib.sha256(actual_bytes).hexdigest() != expected_sha:
                errors.append(f"{pre_stem}: preflight characterization test SHA-256 mismatch at {verify_ref} for {rel_path}")

    # Verify Stage B pinned artifacts (transcripts / originality audit / host clean-base manifest)
    for field_name in ("stageBArtifacts", "sessionArtifacts"):
        for item in manifest.get(field_name, []):
            rel = item.get("path", "")
            want_sha = item.get("sha256", "")
            if not rel or not HEX64_RE.fullmatch(want_sha):
                errors.append(f"Invalid {field_name} entry: {item!r}")
                continue
            if repo_root is not None:
                try:
                    actual_sha = hashlib.sha256(_git_show_bytes(repo_root, verify_ref, rel)).hexdigest()
                    if actual_sha != want_sha:
                        errors.append(f"{field_name} SHA-256 mismatch at {verify_ref} for {rel}")
                except FileNotFoundError:
                    errors.append(f"{field_name} missing at {verify_ref}: {rel}")

    # Completeness & immutability checks when pr_base_sha is provided
    if repo_root is not None and pr_base_sha is not None:
        errors.extend(verify_pr_base_immutability(repo_root, pr_base_sha, head_ref))
        pkg_rel = package_dir.resolve().relative_to(repo_root.resolve()).as_posix().rstrip("/") + "/"
        diff_proc = run_cmd([
            "git", "-C", str(repo_root), "diff", "--name-only", "--no-renames", "--diff-filter=ACMRT",
            f"{pr_base_sha}..{verify_ref}",
        ])
        if diff_proc.returncode == 0:
            allowed_unsealed = set(latest_sealed_blob) | set(preflight_sealed)
            for rel_path in diff_proc.stdout.decode("utf-8", errors="replace").splitlines():
                if not rel_path:
                    continue
                if rel_path in allowed_unsealed or is_phase_c_excluded(rel_path) or rel_path.startswith(pkg_rel):
                    continue
                errors.append(f"Unsealed non-Phase-C changed path in {pr_base_sha[:10]}..{verify_ref}: {rel_path}")

    if stats is not None:
        stats.update(pkg_stats)
    return errors


_ONEID_HEADER_PREFIXES: tuple[str, ...] = (
    "oneid-6440-postflight-v",
    "oneid-6440-preflight-v",
    "slice=",
    "slice_base_sha=",
)


def _parse_oneid_subject(subject_text: str, label: str) -> tuple[list[tuple[str, str, str]], list[tuple[str, str]]]:
    """Parse both `oneid-6440-postflight-v1` (`tree A/M/D <sha> <path>`, `provenance <sha> <path>`) and standard `<sha>  <path>`."""
    tree_entries: list[tuple[str, str, str]] = []
    prov_entries: list[tuple[str, str]] = []
    for raw_line in subject_text.split("\n"):
        line = raw_line.rstrip("\r")
        s = line.strip()
        if not s or s.startswith("#"):
            continue
        if any(s.startswith(pfx) for pfx in _ONEID_HEADER_PREFIXES):
            continue
        if line.startswith("tree "):
            m = re.fullmatch(r"tree\s+(\S+)\s+(\S+)\s+(.+)", line)
            if not m:
                raise ValueError(f"{label}: malformed tree line '{line}'")
            op, sha, path = m.group(1), m.group(2), m.group(3)
            if op not in ("A", "M", "D"):
                raise ValueError(f"{label}: unknown tree op '{op}'")
            if op != "D" and not HEX64_RE.fullmatch(sha):
                raise ValueError(f"{label}: invalid SHA-256 on tree line '{line}'")
            tree_entries.append((op, sha, path))
        elif line.startswith("provenance "):
            m = re.fullmatch(r"provenance\s+(\S+)\s+(.+)", line)
            if not m or not HEX64_RE.fullmatch(m.group(1)):
                raise ValueError(f"{label}: malformed provenance line '{line}'")
            prov_entries.append((m.group(1), m.group(2)))
        else:
            parts = line.split("  ", 1)
            if len(parts) != 2 or not HEX64_RE.fullmatch(parts[0]) or not parts[1]:
                raise ValueError(f"{label}: malformed hash line '{line}'")
            tree_entries.append(("M", parts[0], parts[1]))
    return tree_entries, prov_entries


def verify_backport_manifest(
    manifest_path: Path,
    repo_root: Path,
    trust_roots_dir: Path,
    pr_base_sha: str,
    head_ref: str = "HEAD",
) -> list[str]:
    """Verify Batch 9.0b 3-bucket ONE ID backport manifest (Rule 3) reading strictly from head_ref."""
    errors: list[str] = []
    if manifest_path.resolve().is_relative_to((repo_root / "docs/security/cleanroom/oneid-6440").resolve()):
        errors.append("Backport manifest MUST live outside docs/security/cleanroom/oneid-6440/!")

    errors.extend(verify_pr_base_immutability(repo_root, pr_base_sha, head_ref))

    roots, rekor_pub, tsa_ca, _ = load_trust_roots(trust_roots_dir)
    max_skew = int(roots["tsa"].get("maxClockSkewSeconds", 300))
    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))

    def _index_bucket(key: str) -> dict[str, dict]:
        out: dict[str, dict] = {}
        items = manifest.get(key, [])
        if not isinstance(items, list):
            errors.append(f"Backport manifest '{key}' must be a list")
            return out
        for item in items:
            if not isinstance(item, dict) or not isinstance(item.get("path"), str) or not item["path"]:
                errors.append(f"Malformed entry in {key}: {item!r}")
                continue
            p = item["path"]
            if p in out:
                errors.append(f"Duplicate path in {key}: {p}")
                continue
            out[p] = item
        return out

    b1 = _index_bucket("bucket1")
    b2 = _index_bucket("bucket2")
    b3 = _index_bucket("bucket3")

    for name_a, set_a, name_b, set_b in (
        ("bucket1", set(b1), "bucket2", set(b2)),
        ("bucket1", set(b1), "bucket3", set(b3)),
        ("bucket2", set(b2), "bucket3", set(b3)),
    ):
        overlap = sorted(set_a & set_b)
        if overlap:
            errors.append(f"Non-disjoint backport buckets ({name_a} ∩ {name_b}): {overlap[:5]}")

    diff_proc = run_cmd([
        "git", "-C", str(repo_root), "diff", "--name-status", "--no-renames", "-z", f"{pr_base_sha}..{head_ref}",
    ])
    if diff_proc.returncode != 0:
        errors.append("Failed to compute git diff for backport manifest")
        return errors
    changed_status_map: dict[str, str] = {}
    for st, p in _git_parse_z_name_status(diff_proc.stdout):
        if p and not p.startswith("docs/security/cleanroom/"):
            changed_status_map[p] = st
    changed_non_prov = set(changed_status_map)
    union = set(b1) | set(b2) | set(b3)
    if union != changed_non_prov:
        missing = sorted(changed_non_prov - union)
        extra = sorted(union - changed_non_prov)
        if missing:
            errors.append(f"Unattested changed paths missing from backport manifest: {missing[:10]}")
        if extra:
            errors.append(f"Extra paths in backport manifest not changed in PR: {extra[:10]}")

    # Unconditionally verify ALL 6 slices (a..f) from head_ref BEFORE computing latest_slice_hash
    oneid_prefix = "docs/security/cleanroom/oneid-6440"
    pinned_oneid_keys = roots.get("oneid6440RunPubkeys", {})
    latest_slice_hash: dict[str, tuple[str, str]] = {}
    prev_slice_idx = -1
    prev_slice_tsa = -1

    with tempfile.TemporaryDirectory() as td:
        td_path = Path(td)
        # Materialize pinned ONE ID pubkeys from head_ref
        key_files: dict[str, Path] = {}
        for kname in pinned_oneid_keys:
            try:
                kb = _git_show_bytes(repo_root, head_ref, f"{oneid_prefix}/seals/trust-roots/{kname}")
                kp = td_path / kname
                kp.write_bytes(kb)
                key_files[kname] = kp
            except FileNotFoundError:
                errors.append(f"Missing ONE ID run pubkey at {head_ref}: {kname}")

        for sl in SLICE_ORDER:
            subj_rel = f"{oneid_prefix}/seals/slice-{sl}-subject.sha256"
            sig_rel = f"{oneid_prefix}/seals/slice-{sl}-postflight.sigstore.json"
            tsr_rel = f"{oneid_prefix}/seals/slice-{sl}-postflight.tsr"
            slice_keys = [
                (key_files[kname], kmeta["sha256"])
                for kname, kmeta in pinned_oneid_keys.items()
                if sl in kmeta.get("slices", []) and kname in key_files
            ]
            try:
                subj_bytes = _git_show_bytes(repo_root, head_ref, subj_rel)
                sig_bytes = _git_show_bytes(repo_root, head_ref, sig_rel)
                tsr_bytes = _git_show_bytes(repo_root, head_ref, tsr_rel)
            except FileNotFoundError as exc:
                errors.append(f"Slice {sl} seal artifact missing at {head_ref}: {exc}")
                continue

            subj_tmp = td_path / f"slice-{sl}-subject.sha256"
            sig_tmp = td_path / f"slice-{sl}-postflight.sigstore.json"
            tsr_tmp = td_path / f"slice-{sl}-postflight.tsr"
            subj_tmp.write_bytes(subj_bytes)
            sig_tmp.write_bytes(sig_bytes)
            tsr_tmp.write_bytes(tsr_bytes)

            try:
                idx1, t_rekor, _k = verify_rekor_bundle(
                    sig_tmp, subj_tmp, slice_keys, rekor_pub,
                    roots["rekor"]["logId"], roots["rekor"]["checkpointOriginPrefix"],
                )
                t_tsa = verify_tsr(tsr_tmp, subj_tmp, tsa_ca)
                if abs(t_rekor - t_tsa) > max_skew:
                    errors.append(f"Slice {sl}: Rekor/TSA clock skew {abs(t_rekor - t_tsa)}s > {max_skew}s")

                # Verify preflight seal if present, enforcing T_0 < T_1, skew, and inter-slice monotonicity
                pre_subj_rel = f"{oneid_prefix}/seals/slice-{sl}-preflight-subject.sha256"
                pre_sig_rel = f"{oneid_prefix}/seals/slice-{sl}-preflight.sigstore.json"
                pre_tsr_rel = f"{oneid_prefix}/seals/slice-{sl}-preflight.tsr"
                if run_cmd(["git", "-C", str(repo_root), "cat-file", "-e", f"{head_ref}:{pre_subj_rel}"]).returncode == 0:
                    ps = td_path / f"slice-{sl}-preflight-subject.sha256"
                    pg = td_path / f"slice-{sl}-preflight.sigstore.json"
                    pt = td_path / f"slice-{sl}-preflight.tsr"
                    ps.write_bytes(_git_show_bytes(repo_root, head_ref, pre_subj_rel))
                    pg.write_bytes(_git_show_bytes(repo_root, head_ref, pre_sig_rel))
                    pt.write_bytes(_git_show_bytes(repo_root, head_ref, pre_tsr_rel))
                    idx0, t0_rekor, _k0 = verify_rekor_bundle(
                        pg, ps, slice_keys, rekor_pub,
                        roots["rekor"]["logId"], roots["rekor"]["checkpointOriginPrefix"],
                    )
                    t0_tsa = verify_tsr(pt, ps, tsa_ca)
                    if abs(t0_rekor - t0_tsa) > max_skew:
                        errors.append(f"Slice {sl}: preflight Rekor/TSA skew {abs(t0_rekor - t0_tsa)}s > {max_skew}s")
                    if not (idx0 < idx1):
                        errors.append(f"Slice {sl}: preflight Rekor index {idx0} >= postflight {idx1}")
                    if t0_rekor > t_rekor or t0_tsa > t_tsa:
                        errors.append(f"Slice {sl}: preflight timestamp exceeds postflight timestamp")
                    if prev_slice_idx >= 0 and idx0 <= prev_slice_idx:
                        errors.append(f"Slice {sl}: non-monotonic preflight Rekor index {idx0} <= previous {prev_slice_idx}")
                    if prev_slice_tsa >= 0 and t0_tsa < prev_slice_tsa:
                        errors.append(f"Slice {sl}: non-monotonic preflight TSA {t0_tsa} < previous {prev_slice_tsa}")
                else:
                    if prev_slice_idx >= 0 and idx1 <= prev_slice_idx:
                        errors.append(f"Slice {sl}: non-monotonic postflight Rekor index {idx1} <= previous {prev_slice_idx}")
                    if prev_slice_tsa >= 0 and t_tsa < prev_slice_tsa:
                        errors.append(f"Slice {sl}: non-monotonic postflight TSA {t_tsa} < previous {prev_slice_tsa}")
                prev_slice_idx = idx1
                prev_slice_tsa = t_tsa

                tree_entries, prov_entries = _parse_oneid_subject(subj_bytes.decode("utf-8"), subj_rel)
                for want_sha, prov_rel in prov_entries:
                    full_prov = prov_rel if prov_rel.startswith(oneid_prefix + "/") else f"{oneid_prefix}/{prov_rel}"
                    pbytes = _git_show_bytes(repo_root, head_ref, full_prov)
                    if hashlib.sha256(pbytes).hexdigest() != want_sha:
                        errors.append(f"Slice {sl}: provenance SHA-256 mismatch for {full_prov}")
                    # Dereference slice-*-transcript.sha256 -> .jsonl.gz
                    if full_prov.endswith("-transcript.sha256"):
                        parts = pbytes.decode("utf-8").strip().split()
                        if len(parts) < 2 or not HEX64_RE.fullmatch(parts[0]):
                            errors.append(f"Slice {sl}: malformed transcript sha256 indirection in {full_prov}")
                        else:
                            gz_rel = str(Path(full_prov).parent.as_posix()) + "/" + parts[1]
                            gz_bytes = _git_show_bytes(repo_root, head_ref, gz_rel)
                            if hashlib.sha256(gz_bytes).hexdigest() != parts[0]:
                                errors.append(f"Slice {sl}: transcript .jsonl.gz SHA-256 mismatch for {gz_rel}")

                for op, sha, rel_p in tree_entries:
                    if op == "D":
                        latest_slice_hash.pop(rel_p, None)
                    else:
                        latest_slice_hash[rel_p] = (sl, sha)
            except (OSError, ValueError, KeyError, json.JSONDecodeError) as exc:
                errors.append(f"Slice {sl} seal verification failed: {exc}")

    # Verify Bucket 1 blobs byte-for-byte against latest verified slice hash
    for rel_path, item in sorted(b1.items()):
        if changed_status_map.get(rel_path, "").startswith("D"):
            if rel_path in latest_slice_hash:
                errors.append(f"Bucket 1 path deleted at {head_ref} but expected present by Slice A..F seals: {rel_path}")
            continue
        if rel_path not in latest_slice_hash:
            errors.append(f"Bucket 1 path not found in verified Slice A..F seals: {rel_path}")
            continue
        sl, sealed_sha = latest_slice_hash[rel_path]
        try:
            head_bytes = _git_show_bytes(repo_root, head_ref, rel_path)
        except FileNotFoundError:
            errors.append(f"Bucket 1 path missing at {head_ref}: {rel_path}")
            continue
        actual_sha = hashlib.sha256(head_bytes).hexdigest()
        if actual_sha != sealed_sha or actual_sha != item.get("sha256"):
            errors.append(f"Bucket 1 SHA-256 mismatch for {rel_path} (slice {sl})")

    # Verify Bucket 2 & Bucket 3 schema, SHA-256 against head_ref (or deletion), and non-empty justification
    for bname, bucket in (("bucket2", b2), ("bucket3", b3)):
        for rel_path, item in sorted(bucket.items()):
            want_sha = item.get("sha256", "")
            reason = item.get("justification") or item.get("reason") or ""
            if not isinstance(reason, str) or not reason.strip():
                errors.append(f"{bname} entry missing justification/reason: {rel_path}")
            is_deleted = changed_status_map.get(rel_path, "").startswith("D")
            if is_deleted:
                if item.get("deleted") is not True and want_sha not in ("", "DELETED", None):
                    errors.append(f"{bname} deleted path must set deleted=true: {rel_path}")
                if run_cmd(["git", "-C", str(repo_root), "cat-file", "-e", f"{head_ref}:{rel_path}"]).returncode == 0:
                    errors.append(f"{bname} deleted path still exists at {head_ref}: {rel_path}")
                continue
            if not HEX64_RE.fullmatch(str(want_sha)):
                errors.append(f"{bname} entry missing valid sha256: {rel_path}")
                continue
            try:
                head_bytes = _git_show_bytes(repo_root, head_ref, rel_path)
                if hashlib.sha256(head_bytes).hexdigest() != want_sha:
                    errors.append(f"{bname} SHA-256 mismatch at {head_ref}: {rel_path}")
            except FileNotFoundError:
                errors.append(f"{bname} path missing at {head_ref}: {rel_path}")

    return errors


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--package-dir", type=Path, help="Provenance package directory to verify")
    mode.add_argument("--verify-backport-manifest", type=Path, help="Batch 9.0b 3-bucket backport manifest JSON")
    parser.add_argument("--trust-roots", type=Path, default=None)
    parser.add_argument("--repo", "--repo-root", dest="repo", type=Path, default=None)
    parser.add_argument("--pr-base-sha", default=None)
    parser.add_argument("--head-ref", default="HEAD")
    parser.add_argument("--historical-at-introducing-commit", action="store_true",
                        help="Verify blobs against the commit that introduced cleanroom-manifest.json")
    parser.add_argument("--json", dest="as_json", action="store_true")
    args = parser.parse_args(argv)

    pkg_stats: dict[str, int] = {}

    def _run(resolved_trust_roots: Path) -> list[str]:
        if args.package_dir is not None:
            return verify_package_dir(
                args.package_dir,
                resolved_trust_roots,
                repo_root=args.repo,
                pr_base_sha=args.pr_base_sha,
                head_ref=args.head_ref,
                historical_at_introducing_commit=args.historical_at_introducing_commit,
                stats=pkg_stats,
            )
        if args.repo is None or args.pr_base_sha is None:
            parser.error("--verify-backport-manifest requires --repo and --pr-base-sha")
        return verify_backport_manifest(
            args.verify_backport_manifest, args.repo, resolved_trust_roots, args.pr_base_sha, args.head_ref,
        )

    if args.trust_roots is not None:
        errors = _run(args.trust_roots)
    elif args.repo is not None and args.pr_base_sha is not None:
        with tempfile.TemporaryDirectory() as td:
            tr_root = Path(td)
            arch = subprocess.Popen(
                ["git", "-C", str(args.repo), "archive", "--format=tar", args.pr_base_sha, "scripts/ci/cleanroom/trust-roots"],
                stdout=subprocess.PIPE,
                stderr=subprocess.PIPE,
                env=clean_git_env(),
            )
            tar_proc = subprocess.run(["tar", "-xf", "-", "-C", str(tr_root)], stdin=arch.stdout, capture_output=True)
            _, arch_err = arch.communicate()
            if arch.returncode != 0 or tar_proc.returncode != 0:
                errors = [f"Failed to load trust roots from pr_base_sha {args.pr_base_sha}: {(arch_err or tar_proc.stderr).decode('utf-8', 'replace').strip()}"]
            else:
                errors = _run(tr_root / "scripts/ci/cleanroom/trust-roots")
    else:
        errors = _run(DEFAULT_TRUST_ROOTS)

    if args.as_json:
        payload: dict[str, object] = {"ok": not errors, "errors": errors}
        if pkg_stats:
            payload["stats"] = pkg_stats
        print(json.dumps(payload, indent=2))
    else:
        stats_suffix = ""
        if pkg_stats:
            stats_suffix = (
                f", unverifiedPreflightSpecs={pkg_stats['unverifiedPreflightSpecs']}"
                f", missingPreflightCharTests={pkg_stats['missingPreflightCharTests']}"
                f", unresolvableBatchCommits={pkg_stats['unresolvableBatchCommits']}"
            )
        print(f"verify_provenance: ok={not errors}, errors={len(errors)}{stats_suffix}")
        for e in errors:
            print(f"  ERROR: {e}")
    return 0 if not errors else 1


if __name__ == "__main__":
    sys.exit(main())
