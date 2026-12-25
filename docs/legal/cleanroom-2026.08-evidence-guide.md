<!-- SPDX-License-Identifier: CC-BY-4.0 -->
<!-- Copyright (c) 2026 CARLOS Contributors -->

# CARLOS EMR `release/2026.08` Clean-Room Evidence & Audit Guide

This guide provides an auditor-facing index of all cryptographic clean-room provenance packages, archive references, originality audits, and offline verification procedures on `release/2026.08`.

## 1. Provenance Package Inventory

Eight immutable provenance packages are committed under `docs/security/cleanroom/` (protected against post-merge modification by `verify_pr_base_immutability` in `.github/workflows/cleanroom-pr-verify.yml` and licensed `AGPL-3.0-or-later` via `docs/REUSE.toml`):

| Package Directory | Track / Scope | Introducing PR | Sealed Stems (`T_0 < T_1`) | Role B Public Key(s) & Status | Originality Audit / Traceability |
|---|---|---:|---:|---|---|
| `docs/security/cleanroom/oneid-6440/` | Ontario ONE ID & ONE Access Provider Gateway (Plan `#6440`; backported to `release/2026.08` via `release-2026.08/oneid-6440-backport.json`) | `#6580`–`#6585`, `#7421` | 6 slices (`a`–`f`) | `cleanroom-run-pubkey{,-r2,-r3}.pem` (ephemeral keys wiped after Slice F) | Committed `sessions/slice-{a..f}-*` transcripts & tool ledgers; `cleanroom-manifest.json` |
| `docs/security/cleanroom/track1-pr1/` | Track 1 PR 1 — Ontario Billing/MOH, Clinic NBR, Lab Routing & Inbox (`r2.1`–`r2.3`) | `#7420` | 4 (`batch-1-r21`, `batch-2-r21`, `batch-2-r22`, `pr1-r23`) | `track1-roleb-{r21,r22,r23}-pubkey.pem` (all **retired**) | [`track1-originality-audit-report.json`](../security/cleanroom/release-2026.08/track1-originality-audit-report.json) & [`track1-originality-audit-review.md`](../security/cleanroom/release-2026.08/track1-originality-audit-review.md) |
| `docs/security/cleanroom/track1-pr2/` | Track 1 PR 2 — eForm Browser PDF Pipeline, APCache, `signatureControl`, Consultation PDF/Fax/Print | `#7420` | 6 (`batch-4a/4b/5-r21`, `batch-4b/5-r22`, `pr2-r23`) | `track1-roleb-{r21,r22,r23}-pubkey.pem` (all **retired**) | Same Track 1 report & review |
| `docs/security/cleanroom/track1-pr3/` | Track 1 PR 3 — HRM Data/Parsers/Viewer/Mutations, Document Upload/Split, `oscarMDS` Inbox MVC | `#7420` | 9 (`batch-3a/3b/6a/6b/7-r21`, `batch-6a/6b/7-r22`, `pr3-r23`) | `track1-roleb-{r21,r22,r23}-pubkey.pem` (all **retired**) | Same Track 1 report & review |
| `docs/security/cleanroom/track1-pr4/` | Track 1 PR 4 — BC Private Billing, CaseMgmt/Notes, Ocean eReferral, Alpha/CDL, Fax/Logo, Rourke, Diabetes Flowsheet | `#7420` | 5 (`batch-8b1/8b2-r21`, `batch-8b1/8b2-r22`, `pr4-r23`) | `track1-roleb-{r21,r22,r23}-pubkey.pem` (all **retired**) | Same Track 1 report & review |
| `docs/security/cleanroom/track2-hrm/` | Track 2 Subsystem 1 — OntarioMD HRM v4.3 SFTP, Conformance & Admin UI | `#7433` | 4 (`batch-9a`–`batch-9d`) | `track2-hrm-roleb-pubkey.pem` (**retired** `2026-12-20T23:08:15Z`) | [`hrm-v4.3-traceability-matrix.md`](../security/cleanroom/track2-hrm/hrm-v4.3-traceability-matrix.md); Role C audit in `#7433` |
| `docs/security/cleanroom/track2-olis/` | Track 2 Subsystem 2 — OntarioMD OLIS v4.4 Dual-Transport, Parser, UI & Conformance | `#7450` | 3 (`batch-10a`–`batch-10c`) | `track2-olis-roleb-pubkey.pem` (**retired** `2026-12-21T05:10:00Z`) | [`olis-v4.4-traceability-matrix.md`](../security/cleanroom/track2-olis/olis-v4.4-traceability-matrix.md); Role C audit in `#7450` |
| `docs/security/cleanroom/track2-ereferral/` | Track 2 Subsystem 3 — SMART-on-FHIR v2.0, Contextual Launch & Ontario eReferral–eConsult | `#7458` | 3 (`batch-11a`–`batch-11c`) | `track2-ereferral-roleb-pubkey.pem` (**retired** `2026-12-21T18:25:00Z`) | [`ereferral-econsult-smart-traceability-matrix.md`](../security/cleanroom/track2-ereferral/ereferral-econsult-smart-traceability-matrix.md); Role C audit in `#7458` |

### Enrolled Role B Key Lifecycle (`scripts/ci/cleanroom/trust-roots/rekor-trusted-roots.json`)

All six Clean-Room v2 Role B ECDSA P-256 public keys were enrolled pre-`T_0` and retired post-`T_1` in strictly monotonic `active → retired` transitions (no key was ever reactivated or had its `retiredAt` timestamp modified):

| Key File | Enrolled At (UTC) | Retired At (UTC) | Scope |
|---|---|---|---|
| `track1-roleb-r21-pubkey.pem` | `2026-12-19T02:49:45Z` | `2026-12-19T06:40:51Z` | `track1-pr1..pr4` (12 `*-r21` stems) |
| `track1-roleb-r22-pubkey.pem` | `2026-12-19T18:36:12Z` | `2026-12-19T20:20:48Z` | `track1-pr1..pr4` (8 `*-r22` stems) |
| `track1-roleb-r23-pubkey.pem` | `2026-12-19T23:59:20Z` | `2026-12-20T01:18:29Z` | `track1-pr1..pr4` (4 `pr*-r23` stems) |
| `track2-hrm-roleb-pubkey.pem` | `2026-12-20T19:35:40Z` | `2026-12-20T23:08:15Z` | `track2-hrm` (`batch-9a..9d`) |
| `track2-olis-roleb-pubkey.pem` | `2026-12-21T01:02:52Z` | `2026-12-21T05:10:00Z` | `track2-olis` (`batch-10a..10c`) |
| `track2-ereferral-roleb-pubkey.pem` | `2026-12-21T06:05:20Z` | `2026-12-21T18:25:00Z` | `track2-ereferral` (`batch-11a..11c`) |

---

## 2. Clean-Room Isolation Models & Session Transcript Disclosure

Two successive clean-room protocols were used on `release/2026.08`. External auditors should note the deliberate difference in evidence artifacts between v1 (`oneid-6440`) and v2 (Track 1 & Track 2):

1. **Clean-Room v1 (`oneid-6440` — December 5, 2026):**
   - **Isolation boundary:** Shallow `--depth 1 --single-branch` checkout + Linux `unshare --user --map-root-user --net` network namespace isolation + `PATH`-prepended `git`/`gh` guard wrappers + machine-captured workspace file monitor.
   - **Committed session artifacts:** `docs/security/cleanroom/oneid-6440/sessions/slice-{a..f}-{transcript.jsonl.gz,transcript.sha256,tool-ledger.jsonl,workspace-isolation.txt}` produced by `scripts/ci/export-cleanroom-session.py` and anchored in Rekor + DigiCert RFC 3161 TSA seals.

2. **Clean-Room v2 (Track 1 `#7420` & Track 2 `#7433`, `#7450`, `#7458` — December 18–21, 2026):**
   - **Isolation boundary:** Physical excision of all prohibited `GPL-2.0-only` source files and methods into **single-commit orphan `CLEAN_BASE_SHA` git repositories** (`rev-list --count HEAD = 1`, zero parent commits, zero `GPL-2.0-only` blobs in working tree or git object database, verified `totalDetected = 0` by `check_gpl2_only_compliance.py` and `tierCGrepViolations = 0` by `prepare_cleanroom_tree.py`) paired with pre-`T_0` enrolled ephemeral ECDSA P-256 keys, dual third-party chronological anchoring (Sigstore Rekor Merkle proofs + RFC 3161 TSA timestamps), black-box characterization test linting (`lint_char_tests.py`), and post-run Role C originality audits (`audit_originality.py`).
   - **Session transcripts disclosure:** Although `scripts/ci/cleanroom/export_session.py` was built as an optional defense-in-depth transcript exporter (`stageBArtifacts` / `sessionArtifacts` fields in `cleanroom-manifest.json`), Track 1 and Track 2 packages **do not** commit Role B session transcripts. Their isolation proof rests on the physically excised single-commit orphan `CLEAN_BASE_SHA` trees, cryptographic `T_0 < T_1` Rekor/TSA seals, and Role C originality audits.

---

## 3. Archive Preservation & `verify_provenance.py` Skip Counters (`P3-119`)

When `verify_provenance.py --historical-at-introducing-commit` runs on `release/2026.08` alone, it reports `ok=True, errors=0` across all 7 Clean-Room v2 packages while transparently printing non-zero counts for `unverifiedPreflightSpecs` (33 total) and `missingPreflightCharTests` (8 unique files across 10 preflight entries at introducing commits: `Batch8b1`, `Batch9a`, `Batch10a–c`, `Batch11a–c`):

- **Why specs are counted as `unverifiedPreflightSpecs`:** The 33 `cleanroom-specs/*.md` Role A specifications were staged into the isolated orphan `CLEAN_BASE_SHA` workspaces and hashed in the preflight seals (`T_0`), rather than committed onto `release/2026.08`.
- **Why 8 characterization tests appeared in `missingPreflightCharTests` at introducing commits — and current status on `release/2026.08`:** Those black-box characterization tests were staged and sealed at `T_0` on the orphan `cleanBaseSha` branches, and omitted from the PR commits that merged into `release/2026.08`.
  - **Restored verbatim on `release/2026.08` (6 files, exact preflight SHA-256 match):** `Batch10aCharacterizationTest`, `Batch10bCharacterizationTest`, `Batch10cCharacterizationTest`, `Batch11aCharacterizationTest`, `Batch11bCharacterizationTest`, and `Batch11cCharacterizationTest` under `src/test/java/io/github/carlos_emr/carlos/cleanroom/track2/` compile cleanly under OpenJDK 25, pass 16/16 JUnit 5 tests, pass `check-bdd-test-naming.sh`, `check-encoder-null-safety.sh`, `check-security-exception-message-convention.sh`, and `lint_char_tests.py` unmodified, and match their `T_0` preflight SHA-256 digests byte-for-byte. (Historical verification at introducing commits still reports `missingPreflightCharTests=3` on `track2-olis` and `track2-ereferral` because those commits are immutable.)
  - **Kept archive-only (2 files, SHA-256 verified on archive tags):** `Batch8b1CharacterizationTest` (post-cleanroom hardening of `CaseManagementEntry2Action.determineNoteRole` causes its pre-cleanroom mock at line 322 to fail without altering sealed bytes) and `Batch9aCharacterizationTest` (expects `RuntimeException` at line 128 whereas `QueryByExampleValidationException` is a checked `Exception`). Both remain byte-for-byte intact and SHA-256 verified on their respective `cleanroom-archive/2026.08/*-clean-base` tags.
- **Permanent archive preservation:** All 6 orphan `cleanBaseSha` commits and all 6 Role B output chains (containing all **33/33** preflight specs, **32/32** preflight characterization test entries, and **34/34** `batchCommit` SHAs) are catalogued with verified SHA-256 digests in [`docs/security/cleanroom/release-2026.08/cleanroom-archive-refs.json`](../security/cleanroom/release-2026.08/cleanroom-archive-refs.json) and pinned by the 12 `cleanroom-archive/2026.08/*` annotated tags so routine branch pruning can never garbage-collect them.

---

## 4. Retrospective Tooling Audit Addendum (`#7521` / `#7528`)

During the pre-release audit of `release/2026.08` ([#7521](https://github.com/carlos-emr/carlos/issues/7521)), 13 defensive hardening faults in `scripts/ci/cleanroom/` were fixed in [PR #7528](https://github.com/carlos-emr/carlos/pull/7528), followed by `P1-61` (SPDX expression parsing, multi-line `re.S` WELL EMR matching, expanded shipped file extensions in `scripts/ci/check_gpl2_only_compliance.py`), `P3-117` (`tier_b_abi.py` stub header fix), and `P3-114` (Track 1 originality audit report). Retrospective re-verification with all hardened checks confirmed:

- **Trust-root immutability (`P2-64`):** Full git history of `rekor-trusted-roots.json` contains zero illegal status transitions, zero `schemaVersion` mutations, and zero `retiredAt` edits.
- **Historical package verification (`P2-68`, `P2-70`, `P3-118`, `P3-119`):** All 7 Clean-Room v2 packages pass `verify_provenance.py --historical-at-introducing-commit` with `ok=True, errors=0` and all 34/34 `batchCommit`s resolve and match sealed blobs.
- **Black-box characterization test linter (`P3-116`):** All committed and archived characterization tests pass the expanded `lint_char_tests.py` with `0` errors.
- **Track 1 originality audit (`P2-69`, `P3-113`, `P3-114`, `P3-115`):** Re-running the fixed `audit_originality.py` across all 186 sealed `src/main/` Track 1 files confirmed `0` `NOT_COMPARED` streams and `0` taint findings (every `REJECT` and `HUMAN_REVIEW` stream is adjudicated in [`track1-originality-audit-review.md`](../security/cleanroom/release-2026.08/track1-originality-audit-review.md)).
- **Hardened GPL-2.0-only gate (`P1-61`):** `check_gpl2_only_compliance.py --zero-allowlist` reports `totalDetected=0, allowlistCount=0, ok=true` across `release/2026.08`.

---

## 5. Offline Audit Runbook

All verification runs offline using Python 3 standard library, `git`, and `openssl`:

```bash
# 1. Run Clean-Room v2 & GPL-2.0-only compliance unit tests
python3 -I -m unittest discover -s scripts/ci/cleanroom/tests -p 'test_*.py' -v

# 2. Run zero-allowlist GPL-2.0-only compliance gate
python3 -I scripts/ci/check_gpl2_only_compliance.py --repo . --zero-allowlist --json

# 3. Verify all 7 Clean-Room v2 provenance packages historically at their introducing commits
#    (requires full git history, i.e. a non-shallow clone)
for pkg in track1-pr1 track1-pr2 track1-pr3 track1-pr4 track2-hrm track2-olis track2-ereferral; do
  python3 -I scripts/ci/cleanroom/verify_provenance.py \
    --package-dir "docs/security/cleanroom/$pkg" \
    --repo . \
    --historical-at-introducing-commit --json
done

# 4. Lint all clean-room black-box characterization tests
python3 -I scripts/ci/cleanroom/lint_char_tests.py src/test/java/io/github/carlos_emr/carlos/cleanroom --json

# 5. Verify all 33 archived preflight specs and 32 char test entries against cleanroom-archive/2026.08/* tags
git fetch origin 'refs/tags/cleanroom-archive/2026.08/*:refs/tags/cleanroom-archive/2026.08/*'
python3 -I - <<'PY'
import hashlib
import json
import subprocess

with open("docs/security/cleanroom/release-2026.08/cleanroom-archive-refs.json", encoding="utf-8") as fh:
    manifest = json.load(fh)

for group in ("verifiedPreflightSpecs", "verifiedPreflightCharTests"):
    for item in manifest[group]:
        spec = f"{item['cleanBaseSha']}:{item['path']}"
        blob = subprocess.check_output(["git", "show", spec])
        assert hashlib.sha256(blob).hexdigest() == item["sha256"], item

print(
    f"Verified {len(manifest['verifiedPreflightSpecs'])} specs and "
    f"{len(manifest['verifiedPreflightCharTests'])} char test entries: OK"
)
PY
```
