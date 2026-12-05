<!--
  SPDX-License-Identifier: GPL-2.0-or-later
  Copyright (C) 2026 CARLOS Contributors
-->

# CARLOS EMR Clean-Room Implementation & Cryptographic Provenance Process

> **Status:** Authoritative project process document (supersedes the retired single-role `/cleanroom-spec` command and `docs/specs/` template).  
> **Applies to:** Any CARLOS EMR feature, module, adapter, or reimplementation requiring independently verifiable `GPL-2.0-or-later` clean-room provenance.  
> **Reference Implementation:** Ontario ONE ID & Shared ONE Access Provider Gateway (`docs/security/cleanroom/oneid-6440/`).

---

## 1. Purpose, Licensing & Applicability

CARLOS EMR is licensed under **GNU General Public License v2.0 or later (`GPL-2.0-or-later`)**. When CARLOS EMR implements capabilities that also exist in incompatible or third-party ecosystems—such as provincial healthcare connectors, proprietary vendor specifications, third-party forks, or legacy components whose expression must not be copied—this document defines the **mandatory, repeatable clean-room process** used to produce original `GPL-2.0-or-later` works with independently verifiable cryptographic provenance.

### When to Use This Process

Use this full clean-room protocol when:
- Implementing a feature or provincial healthcare integration where external forks, incompatible-license implementations, or legacy code exist and independent origination must be auditable after the fact.
- Reimplementing an externally visible contract cleanly from primary normative specifications or a scrubbed black-box functional specification.
- Delivering multi-PR stacked work that will be attested on protected branches via GitHub SLSA Build Provenance.

Standard CARLOS EMR engineering (without clean-room sealing) remains appropriate for ordinary bug fixes, refactorings of existing CARLOS code, and greenfield features with no contamination risk.

### Core Guarantees

This process combines **organizational separation ("Chinese Wall")**, **technical egress & history isolation**, **public third-party chronological anchoring (`T_0 < T_1`)**, and **offline-verifiable CI attestation**:

1. **Zero Contamination Ingress:** Implementers cannot access external forks, web search, GitHub issue/PR/code APIs, full-history local checkouts, or denylisted in-tree files during coding.
2. **Chronological Proof (`T_0(x) < T_1(x)`):** Every delivery slice is anchored *before* coding (`T_0`) and *after* staging (`T_1`) in two independent, free, public third-party trust services—**Sigstore Rekor** (append-only RFC 6962 Merkle transparency log) and a public **RFC 3161 Time-Stamp Authority (TSA)**—proving work occurred strictly inside the isolated window without backdating.
3. **Machine-Captured Execution Evidence:** Every file mutation, command invocation, and git event is captured automatically by the harness or sandbox—never hand-authored—and verified against the exact staged git tree.
4. **Offline Reproducibility & SLSA Attestation:** Any third party can verify the entire provenance chain offline using only Python 3 standard library, `git`, `openssl`, and `ssh-keygen`, and protected-branch CI emits a GitHub SLSA Build Provenance attestation over the verification report.

---

## 2. Two-Role ("Chinese Wall") Architecture

Clean-room development strictly separates **specification authoring (Role A)** from **implementation (Role B)**. No person or agent session crosses the wall in reverse, and zero copyrightable expression crosses from any restricted source into Role B.

```
┌─────────────────────────────────────────────────────────────────────────┐
│ ROLE A: Specification Authoring (completed & frozen BEFORE Role B)      │
│  • Synthesizes primary public specs (RFCs, provincial PDFs, FHIR/HL7)   │
│    OR produces a scrubbed IEEE 830 black-box behavioral spec            │
│  • Freezes docs/plans/<initiative>-plan.md on develop at BASE_SHA       │
└───────────────────────────────────┬─────────────────────────────────────┘
                                    │  SHA-256 pinned specs ONLY
                                    ▼  (Chinese Wall — zero prior chat/history)
┌─────────────────────────────────────────────────────────────────────────┐
│ ROLE B: Clean-Room Implementation (fresh session, shallow clone)        │
│  • Shallow single-branch clone (--depth 1) + read-only staged specs     │
│  • Per slice (a..n): Phase 1 T_0 Seal → Phase 2 Egress-Isolated Build   │
│                      → Phase 3 T_1 Seal + SSH/DCO Signed Commit         │
│  • Shred ephemeral keys → Offline Verify (errorCount=0) → Push & PRs    │
└───────────────────────────────────┬─────────────────────────────────────┘
                                    │  PR merge to develop / main / release/**
                                    ▼
┌─────────────────────────────────────────────────────────────────────────┐
│ PROTECTED-BRANCH CI: Offline Verification + SLSA Build Provenance       │
│  • Re-verifies every slice offline (stdlib Python + openssl + git)      │
│  • Emits GitHub SLSA attestation over the clean-room audit report       │
└─────────────────────────────────────────────────────────────────────────┘
```

### 2.1 Role A — Specification Authoring

Role A produces the **sole normative specification set** consumed by Role B. There are two valid Role A modes:

#### Mode 1: Primary Normative Specification Synthesis (Preferred)
Whenever authoritative public specifications exist (e.g., provincial healthcare connectivity PDFs, IETF RFCs, OIDC/OAuth specifications, HL7/FHIR profiles, government billing manuals):
1. Collect the primary public documents and record their exact canonical URLs and `SHA-256` digests.
2. Author a self-contained implementation plan at `docs/plans/<initiative>-plan.md` defining:
   - Exact external wire protocols, schemas, security/privacy invariants, and CARLOS EMR integration boundaries.
   - Explicit denylists of any in-tree legacy files, historical artifacts, or external references that Role B must never read.
   - Phased delivery slices (`Slice A` .. `Slice N`) with concrete acceptance criteria and verification tiers.
3. Merge the frozen plan onto `develop` **before** Role B starts; its commit SHA becomes `BASE_SHA`.

#### Mode 2: Black-Box Functional Specification (Legacy / Existing Interface Compatibility)
When observable behavior of an existing component must be specified without transferring copyrightable expression:
- Describe **observable external behavior only** (inputs, outputs, wire protocol strings, guard conditions, persistent side effects, error outcomes, verification criteria) following IEEE 830 / ISO 29148 structure.
- **Exact wire contracts** (HTTP parameter names, JSON fields, shared routing discriminators, media types) are functional requirements and MUST be stated verbatim.
- **Internal implementation details** (class/method/variable names, DAO/manager/bean names, JPA/ORM verbs like `persist`/`merge`/`flush`, internal status char encodings, control-flow structures, helper decompositions) MUST NOT appear.
- **Deterministic anti-mirroring ordering:** Order every independent list, table, glossary, capability list, and operation subsection **alphabetically** (using numbered sequences *only* for causally dependent steps) so the specification never mirrors the structural sequence/organization of any prior implementation.
- **Mandatory 5-pass disk re-read audit** before freezing the spec on `develop`:
  1. *Correctness* — every observable behavior, guard, default, side effect, and error path is captured and paired with verification criteria.
  2. *Clean-Room Compliance* — zero leaked source identifiers, framework/ORM internals, or structural mirroring.
  3. *Over-Specification* — describes *what* is observable, never internal architecture or ID-generation mechanics.
  4. *Ordering Compliance* — all independent lists/tables verified strictly A→Z.
  5. *Final Leakage Scan* — fresh-eyes review ensuring every term stands independently without reading any prior source.

### 2.2 Role B — Clean-Room Implementation Rules (Non-Negotiable)

Every Role B session MUST satisfy all of the following:
1. **Fresh Context:** Zero prior conversation history, summaries, or memory from Role A or restricted sources attached.
2. **Isolated Shallow Workspace:** Clone a fresh shallow single-branch working copy into a dedicated directory (e.g., `/home/<user>/cleanroom/carlos`):
   ```bash
   git clone --depth 1 --no-local --branch develop --single-branch \
     https://github.com/carlos-emr/carlos.git /home/<user>/cleanroom/carlos
   ```
   Never read, `stat`, search, `cd` into, or inspect any pre-mounted full-history checkout outside the isolated cleanroom workspace.
3. **Zero External Research or GitHub Contagion:**
   - Never invoke web search, live web browsing, or platform GitHub read/search tools during implementation.
   - Never run `gh issue`, `gh search`, `gh run`, `gh workflow`, `gh api`, or `gh pr view|diff|list|checks|checkout|status|comment|review|edit|merge|close`.
   - Never unshallow history (`git fetch --unshallow`, `--deepen`) or run `git blame`, `git log -p/-S/-G/--follow`, or `git show`/`git diff` against pre-`BASE_SHA` commits.
   - Never combine `git` and `gh` in the same shell command.
4. **Read-Only Staged Specs & Immutable Companion Inputs:**
   - Copy frozen Role A specs and download pinned public spec PDFs during Phase 1 bootstrap, assert exact `SHA-256` digests, and lock them read-only (`chmod -R a-w`).
   - Any companion build/packaging inputs (e.g., `carlos-ctl`, `drugref2026`) are checked out at pinned SHAs in a separate staging directory and consumed **only** by automated build/test/packaging subprocesses via environment variables—never browsed or copied as coding references.
5. **Original `GPL-2.0-or-later` Authorship:**
   - Every new source, migration, script, test, and documentation file carries the standard CARLOS EMR `GPL-2.0-or-later` copyright header (`docs/copyright-header-carlos.md`).
   - Existing headers on modified files are preserved untouched; zero incompatible license markers are introduced in new files.

---

## 3. One-Time Run Bootstrap (Before Slice A `T_0`)

Complete all bootstrap steps **before** starting Slice A so Phase 2 can run 100% offline.

### 3.1 Ephemeral Key Generation & Trust-Root Pinning

Store private keys **outside** the repository under a `chmod 700` directory (e.g., `/home/<user>/cleanroom/keys`). Private keys are NEVER committed and MUST be shredded at run completion.

1. **Ephemeral ECDSA P-256 Seal Keypair** (for unattended Sigstore Rekor `hashedrekord` v0.0.1 entries):
   ```bash
   mkdir -p /home/<user>/cleanroom/keys && chmod 700 /home/<user>/cleanroom/keys
   TRUST_DIR="docs/security/cleanroom/<initiative>/seals/trust-roots"
   mkdir -p "$TRUST_DIR"
   openssl genpkey -algorithm EC -pkeyopt ec_paramgen_curve:P-256 \
     -out /home/<user>/cleanroom/keys/rekor-ecdsa.key
   openssl pkey -in /home/<user>/cleanroom/keys/rekor-ecdsa.key -pubout \
     -out "${TRUST_DIR}/cleanroom-run-pubkey.pem"
   ```
2. **Ephemeral Ed25519 SSH Commit-Signing Keypair:**
   ```bash
   ssh-keygen -t ed25519 -N "" -C "cleanroom-<initiative>@carlos-emr" \
     -f /home/<user>/cleanroom/keys/commit_ed25519
   # Register signer email + public key in allowed-commit-signers
   echo "<committer-email> namespaces=\"git\" $(cat /home/<user>/cleanroom/keys/commit_ed25519.pub)" \
     > "${TRUST_DIR}/allowed-commit-signers"
   git config --local gpg.format ssh
   git config --local user.signingkey /home/<user>/cleanroom/keys/commit_ed25519
   git config --local gpg.ssh.allowedSignersFile "$(pwd)/${TRUST_DIR}/allowed-commit-signers"
   ```
3. **Pin Public Third-Party Verification Roots:**
   - **Sigstore Rekor Public Key:** Download from `https://rekor.sigstore.dev/api/v1/log/publicKey` into `${TRUST_DIR}/rekor-pubkey.pem`.
   - **RFC 3161 TSA Root CA Bundle:** Combine `/etc/ssl/certs/DigiCert_Trusted_Root_G4.pem` and `/etc/ssl/certs/DigiCert_Assured_ID_Root_CA.pem` (plus `https://freetsa.org/files/cacert.pem` as fallback) into `${TRUST_DIR}/tsa-root-ca.pem`.

### 3.2 Warm All Offline Caches

Before any code edits, verify `git status --porcelain` is empty and pre-warm all dependencies needed during egress-isolated Phase 2:
- Java / Maven: `mvn -B -ntp dependency:go-offline test-compile`
- Node / Playwright (if UI tests apply): `npm ci` and browser binaries
- Containers (if integration/DB tests apply): `docker pull mariadb:11.8.8` (or pinned project DB image)
- Clean any untracked build artifacts before Slice A `T_0` so `git status --porcelain` is empty.

### 3.3 Install Phase-Locked `PATH` Guard Wrappers & Sandbox Runner

Prepend a dedicated wrapper directory (`/home/<user>/cleanroom/bin`) ahead of system `PATH`:

| Tool / Helper | Responsibility |
|---|---|
| `bin/gh` | Positive-allowlist wrapper: exits `99` unconditionally whenever `PHASE2_LOCK` exists; across all phases permits ONLY `gh auth status`, Phase 1 pinned companion verification (if needed), and post-verified `gh pr create`. Logs every decision to `wrapper.jsonl`. |
| `bin/git` | Phase-locked history guard: blocks access to any full-history checkout outside `/home/<user>/cleanroom`, blocks `blame` and `--unshallow`/`--deepen` always, blocks `push`/`fetch`/`pull`/`remote`/`clone`/`ls-remote` while `PHASE2_LOCK` exists, blocks pre-`BASE_SHA` `log`/`show`/`diff`, and blocks `git push` until `PHASE3_PUBLISH_UNLOCK`. Forwards `GIT_TRACE2_EVENT` to slice trace log. |
| `bin/phase2-exec` | Refuses to run unless `PHASE2_LOCK` exists; executes every Phase 2 command inside `unshare --user --map-root-user --net bash -c 'ip link set lo up && exec ...'` with `mvn -o` and appends structured JSONL records to `slice-<x>-sandbox-exec.jsonl`. |
| `bin/file-watch-daemon.py` | Continuous background file-mutation monitor recording every create/modify/delete event inside the cleanroom repo to `slice-<x>-file-events.jsonl` (ignoring `.git/`, `target/`, `node_modules/`). |
| `bin/rekor-tsa-seal.py` | Signs a subject digest with `rekor-ecdsa.key`, submits a `hashedrekord` v0.0.1 entry to Rekor, queries DigiCert RFC 3161 TSA (FreeTSA fallback), and immediately verifies both proofs offline before exiting `0`. |

---

## 4. Per-Slice Execution Loop (`Slice A` → `Slice N`)

Divide large initiatives into cohesive, reviewable stacked branches (`feat/<initiative>-slice-a`, `feat/<initiative>-slice-b`, ..., `feat/<initiative>-slice-n`), where each slice builds cleanly and passes its verification tiers independently.

### Phase 1: Pre-Coding Preparation & `T_0(x)` Seal

1. Ensure `PHASE2_LOCK` is absent and `git status --porcelain` is empty on the previous slice's commit (`BASE_SHA` for Slice A).
2. Create branch `feat/<initiative>-slice-<x>` and record `slice_base_sha = $(git rev-parse HEAD)` and start epoch timestamp.
3. On **Slice A only**, initialize `docs/security/cleanroom/<initiative>/cleanroom-manifest.json` recording:
   - `baseSha`, `repository`, `targetBranch`, `planIssue`, `slices`
   - `specifications` (each spec's canonical URL/repoPath and `SHA-256`)
   - `companionInputs` (pinned commit/tree/artifact `SHA-256`s, if any)
   - `authorizedSealSigners` (`runPubkeyPath`, `runPubkeySha256`, `commitSignersPath`, `rekorPubkeyPath`, `tsaRootCaPath`)
   - `captureMode` (`LOCAL_HARNESS_TRANSCRIPT` if uncompacted `transcript_full.jsonl` is directly readable on disk; otherwise `REMOTE_VM_SANDBOX_CAPTURE`)
   - `isolationMode` and `prohibitedSourcesDenylist`
4. Run an egress-isolation probe inside `unshare --user --map-root-user --net` verifying an external TCP connect to `1.1.1.1:443` fails with `ENETUNREACH` while `127.0.0.1` loopback is up, and write `sessions/slice-<x>-workspace-isolation.txt`.
5. Compute canonical `seals/slice-<x>-preflight-subject.sha256` binding `cleanroom-manifest.json`, `slice_base_sha`, and `sessions/slice-<x>-workspace-isolation.txt`.
6. Anchor `T_0(x)` in **both** Sigstore Rekor (`seals/slice-<x>-preflight.sigstore.json`) and RFC 3161 TSA (`seals/slice-<x>-preflight.tsr`), verifying both offline against `seals/trust-roots/`.
7. Arm `PHASE2_LOCK` and launch `file-watch-daemon.py` for slice `x`. **Confirm `watch_started` appears in `slice-<x>-file-events.jsonl` before editing any repository file.**

### Phase 2: Egress-Isolated Coding & Multi-Tier Verification

Execute all shell, Maven (`mvn -o`), Node, database migration, and container verification commands through `phase2-exec <x>` (`unshare --net` + Docker `--network=none` or `--internal`).

Implement only the scoped deliverables of slice `x`, verifying all applicable CARLOS EMR quality and security bars before exiting Phase 2:
- **Security & Compliance:** OWASP encoding (`${e:forHtml(...)}` / `<carlos:encode>` / `Encode.*`), parameterized JPA/SQL queries only, `SecurityInfoManager.hasPrivilege()` as the first operation in every Struts `*2Action`, `PathValidationUtils` for all user-influenced paths, zero PHI or secrets in logs/audit strings, zero `GPL-2.0-only` license headers in new files.
- **Static & Structural Gates:**
  - `mvn -B -ntp -o checkstyle:check` (`0` violations)
  - `bash scripts/validate_struts_actions.sh` (all configured Struts actions & Spring beans valid)
  - `bash scripts/check-i18n-properties.sh` (`100%` key coverage across all 5 locales `en`, `es`, `fr`, `pl`, `pt_BR`, strictly ASCII `\uXXXX`-escaped, zero `password=`/`secret=` suffix keys that trigger secret scanners)
- **Layered Test Tiers:**
  - Modern JUnit 5 unit tests extending `CarlosUnitTestBase` with BDD naming (`should<Action>_<preposition><Condition>`).
  - Protocol/transport conformance tests against independent local loopback test servers (e.g., loopback mTLS HTTPS, loopback OIDC broker—zero production bypass constructors exposed `public`).
  - Database/Flyway schema, grant, and query-by-example boundary tests where migrations are added.
  - Canary log-redaction tests exercising real execution paths under Log4j2 capture to prove zero secrets/PHI enter logs or audit rows.
  - Playwright manifest/syntax checks (`node --check`, `node --test scripts/playwright-suite-manifest.test.js`) when browser checks are added.
  - Verifier unit tests (`python3 -m unittest discover -s scripts/ci -p 'test_*cleanroom*.py'`).

### Phase 3: Non-Circular `T_1(x) > T_0(x)` Seal & Signed Commit

1. Wait briefly (`~1.5s`) and stop `file-watch-daemon.py` cleanly via `SIGTERM` so final mutation events flush to disk.
2. Stage **only** non-provenance changes and assert no unstaged or untracked non-provenance files remain:
   ```bash
   git add -A -- ":!docs/security/cleanroom/<initiative>"
   git diff --quiet -- ":!docs/security/cleanroom/<initiative>"
   ```
3. Run `scripts/ci/export-cleanroom-session.py` to generate deterministic, secret-scrubbed:
   - `sessions/slice-<x>-tool-ledger.jsonl`
   - `sessions/slice-<x>-transcript.jsonl.gz`
   - `sessions/slice-<x>-transcript.sha256`
   *(The exporter fails closed if any staged non-provenance file change is absent from captured file-mutation events.)*
4. Compute the **non-circular postflight subject** `seals/slice-<x>-subject.sha256` from:
   - `cleanroom-manifest.json`
   - `sessions/slice-<x>-*`
   - `git diff-tree -r --name-status --no-renames -z <slice_base_sha> "$(git write-tree)"` across all paths outside `docs/security/cleanroom/<initiative>/` (each file's exact git blob `SHA-256` / deletion status).
   *(Because provenance files are excluded from the tree diff hashed into `slice-<x>-subject.sha256`, the commit can embed the resulting seals without circular hashing.)*
5. Disarm `PHASE2_LOCK`, anchor `T_1(x)` in Sigstore Rekor (`seals/slice-<x>-postflight.sigstore.json`) and RFC 3161 TSA (`seals/slice-<x>-postflight.tsr`), and verify offline that `T_1(x) > T_0(x)`.
6. Stage `docs/security/cleanroom/<initiative>/`, commit with both SSH signature and DCO trailer (`git commit -S -s -m "..."`), verify `git verify-commit HEAD`, and run the offline provenance verifier across `BASE_SHA..HEAD` asserting `errorCount == 0`.

### End-of-Run Key Destruction & Publishing

Once the final slice (`Slice N`) passes all verification tiers and offline provenance verification:
1. **Permanently destroy ephemeral private keys:**
   ```bash
   shred -u /home/<user>/cleanroom/keys/rekor-ecdsa.key \
            /home/<user>/cleanroom/keys/commit_ed25519
   ```
2. **Post-wipe offline re-verification:** Re-run the offline provenance verifier across `BASE_SHA..HEAD` on the final branch and confirm `errorCount == 0` using only committed trust roots.
3. **Unlock & publish:** Touch `PHASE3_PUBLISH_UNLOCK`, push branches cleanly (using explicit compare-and-swap `--force-with-lease=<branch>:<remote-sha>` on updates, one branch at a time if GitHub reports transient `commit_refs_rules` contention), and open stacked PRs in separate commands (never combining `git` and `gh`).

---

## 5. Post-Publish Review Remediation, CI Fixes & Additive Key Rotation (`r2`, `r3`, …)

In real stacked-PR delivery, early slices may already be merged into `develop` (and ephemeral v1 private keys already shredded) when code review findings or CI failures require updates to remaining open slices.

**Never** amend merged commits, and **never** overwrite or delete prior trust-root public keys. Instead, execute an **additive remediation run** (`r2`, `r3`, …):

1. **Preserve Merged Slices Immutably:**
   - Do not rewrite any merged slice (e.g., `feat/<initiative>-slice-a`).
   - Carry any post-merge review follow-ups targeting a merged slice into the first open slice (`Slice B`).
   - When `Slice A` is merged into `develop` via merge commit, retarget `Slice B`'s PR base from `feat/<initiative>-slice-a` to `develop`—because `Slice A`'s commit is already an ancestor of `develop`, no rebase onto the merge commit is required unless textual conflicts arise.
2. **Generate Fresh Ephemeral Run Keys (`r2`, `r3`, …) & Register Additively:**
   - Generate new ECDSA P-256 and Ed25519 private keys in `/home/<user>/cleanroom/keys/`.
   - Add new files alongside (never replacing) the v1 trust roots in `docs/security/cleanroom/<initiative>/seals/trust-roots/`:
     - `cleanroom-run-pubkey-r2.pem`
     - `allowed-commit-signers-r2`
     - `cleanroom-run-key-r2.json`:
       ```json
       {
         "schemaVersion": 1,
         "runId": "r2",
         "baseSha": "<BASE_SHA>",
         "runPubkeyFile": "cleanroom-run-pubkey-r2.pem",
         "runPubkeySha256": "<sha256>",
         "allowedCommitSignersFile": "allowed-commit-signers-r2",
         "appliesToSlices": ["b", "c", "d", "e", "f"],
         "supersedesPriorShreddedRunKey": true,
         "reason": "Post-review / CI remediation run after prior ephemeral keys were shredded"
       }
       ```
3. **Re-Seal Each Modified & Restacked Slice:**
   - Starting from the earliest slice requiring a change, re-run the full 3-phase `T_0`/`T_1` Rekor + TSA sealing loop and SSH+DCO signed commit up through the top of the stack (`b → c → d → e → f`).
   - Shred the `r2` private keys after the final slice verifies cleanly (`errorCount == 0` across all slices `a..f`, where `a` verifies against v1 roots and `b..f` verify against `r2` roots).
   - Push updated branches with explicit `--force-with-lease=<branch>:<expected-remote-sha>`.

> **Why this matters for CI:** Protected-branch attestation (`.github/workflows/oneid-cleanroom-attestation.yml`) validates every commit between `BASE_SHA` and `HEAD`. Pushing an unsigned or unsealed quick-fix commit onto a clean-room PR branch will cause post-merge provenance verification to fail.

---

## 6. Offline Verification & Protected-Branch CI Attestation

### 6.1 Offline Verifier Contract

The provenance verifier (`scripts/ci/verify-oneid-cleanroom-provenance.py` for Plan 6440) uses **strictly Python 3 standard library + `git` + `openssl` + `ssh-keygen`**—zero pip installs and zero network calls—making it deterministic and safe to run anywhere. It enforces:

| Check Category | Enforced Invariants |
|---|---|
| **Manifest & Specs** | Valid `cleanroom-manifest.json` schema, pinned `baseSha`, exact `SHA-256` match for every in-repo specification, valid trust-root files. |
| **Cryptographic Seals** | For both `preflight` (`T_0`) and `postflight` (`T_1`) on every completed slice: ECDSA signature by an authorized run pubkey, Sigstore Rekor RFC 6962 Merkle inclusion proof, Rekor signed checkpoint root, Rekor Signed Entry Timestamp (SET), and `openssl ts -verify` RFC 3161 TSA verification against `tsa-root-ca.pem`. |
| **Chronology & Chaining** | Strict ordering `T_0(x) < T_1(x)` on both Rekor integrated time and TSA timestamp; monotonic slice chaining `slice_base_sha(next) == commit_sha(prev)` from `BASE_SHA` to `HEAD`. |
| **Non-Circular Tree Binding** | Recomputed `preflight-subject.sha256` and `postflight-subject.sha256` match committed subjects and actual `git diff-tree` blob hashes for all non-provenance files. |
| **Session & Hygiene Audit** | Every non-provenance file added, modified, or deleted in a slice appears in `slice-<x>-tool-ledger.jsonl`; zero prohibited tools, prohibited commands, denylisted repo paths, unauthorized URL hosts, or leaked credential patterns; valid `.jsonl.gz` digest match. |
| **Commit & License Integrity** | Every commit in `BASE_SHA..HEAD` passes `git verify-commit` against `allowed-commit-signers*`, includes a `Signed-off-by:` DCO trailer, and all new source/migration/script files carry CARLOS `GPL-2.0-or-later` headers with zero `GPL-2.0-only` markers. |

### 6.2 Protected-Branch SLSA Attestation Workflow

CI provenance attestation (modeled on `.github/workflows/oneid-cleanroom-attestation.yml`) MUST follow these security rules:
- **Trigger exclusively on `push` to protected branches** (`develop`, `main`, `release/**`) and protected-ref `workflow_dispatch`—**NEVER on `pull_request`**—so unreviewed PR code never controls the verifier script while holding `attestations: write` / `id-token: write`.
- Fetch `BASE_SHA` shallowly (`git fetch --no-tags --depth=1 origin "$BASE_SHA"` plus bounded intermediate range) without unshallowing prior history.
- Run the offline verifier to generate `target/<initiative>-cleanroom-ci-audit-report.json`.
- Emit a GitHub-hosted SLSA Build Provenance attestation (`actions/attest-build-provenance`) over the audit report and upload it as a retained workflow artifact.

---

## 7. Adapting This Process to a New CARLOS EMR Area

Use this checklist when starting a new clean-room initiative `<initiative>` (e.g., `teleplan-modernization-7100` or `eprescribe-rx-7200`):

1. **Choose Initiative Identifier & Directory Layout:**
   - Plan document: `docs/plans/<initiative>-plan.md`
   - Provenance root: `docs/security/cleanroom/<initiative>/`
     ```
     docs/security/cleanroom/<initiative>/
       README.md
       cleanroom-manifest.json
       seals/
         trust-roots/
           allowed-commit-signers
           cleanroom-run-pubkey.pem
           rekor-pubkey.pem
           tsa-root-ca.pem
         slice-<a..n>-preflight-subject.sha256
         slice-<a..n>-preflight.sigstore.json
         slice-<a..n>-preflight.tsr
         slice-<a..n>-subject.sha256
         slice-<a..n>-postflight.sigstore.json
         slice-<a..n>-postflight.tsr
       sessions/
         slice-<a..n>-workspace-isolation.txt
         slice-<a..n>-tool-ledger.jsonl
         slice-<a..n>-transcript.jsonl.gz
         slice-<a..n>-transcript.sha256
     ```
2. **Freeze Role A Inputs on `develop`:**
   - Author and review `docs/plans/<initiative>-plan.md` (Mode 1 primary specs or Mode 2 black-box 5-pass-audited spec).
   - Explicitly list `SLICE_ORDER`, `DENYLISTED_REPO_PATHS`, `ALLOWED_URL_HOSTS`, and any prohibited issue/PR references.
   - Merge to `develop` and record `BASE_SHA`.
3. **Configure Verifier & CI Workflow (in Slice A):**
   - Parameterize or clone `scripts/ci/verify-oneid-cleanroom-provenance.py` and `scripts/ci/test_verify_oneid_cleanroom_provenance.py` for `docs/security/cleanroom/<initiative>/` (updating `PROVENANCE_DIR`, `SLICE_ORDER`, `DENYLISTED_REPO_PATHS`, `PROHIBITED_CMD_PATTERNS`, and `ALLOWED_URL_HOSTS`).
   - Reuse `scripts/ci/export-cleanroom-session.py` (passing the initiative's provenance path/slices).
   - Add a protected-branch-only workflow `.github/workflows/<initiative>-cleanroom-attestation.yml` mirroring `.github/workflows/oneid-cleanroom-attestation.yml`.
4. **Execute Role B Bootstrap & Stacked Slices:**
   - Start a brand-new Role B session with zero prior context, shallow single-branch clone, staged read-only specs, warmed caches, ephemeral keys, and active `PATH` wrappers.
   - Drive every slice `a..n` through Phases 1 → 2 → 3, shred ephemeral keys, re-verify offline post-wipe, and open stacked PRs.
5. **Handle Post-Publish Reviews & CI Fixes via Additive Rotation:**
   - Follow §5 (`r2`/`r3` additive trust roots) for any post-publish updates so merged slices stay immutable and post-merge SLSA attestation passes cleanly.

---

## 8. Operational Pitfalls & Hard-Won Lessons

These failure modes were encountered and solved during Plan 6440; follow these safeguards on every clean-room run:

1. **Confirm File-Watcher Readiness Before Editing:** Never edit or patch a repository file during Phase 2 until `file-watch-daemon.py` has written its `watch_started` record to `slice-<x>-file-events.jsonl`. Even one missed file write causes `export-cleanroom-session.py` to fail closed.
2. **Check Out the Target Slice Before Verifying It:** The offline verifier reads seal and trust-root files from the checked-out working tree. When verifying an intermediate slice `feat/<initiative>-slice-c` locally, check out `feat/<initiative>-slice-c` first (or verify the top slice `feat/<initiative>-slice-n`, which validates every completed slice `a..n` in one pass).
3. **Use Explicit CAS `--force-with-lease` on Shallow Single-Branch Clones:** A `--single-branch` clone does not populate remote tracking refs (`refs/remotes/origin/feat/...`), so bare `git push --force-with-lease` fails with stale-info errors. Inspect remote SHAs with `git ls-remote origin 'refs/heads/feat/<initiative>-slice-*'` and pass `--force-with-lease=<branch>:<remote-sha>` explicitly. If GitHub returns a transient `fatal error in commit_refs_rules` during multi-branch pushes, push one branch at a time.
4. **Pin HTTP Client Wire/Header Loggers & Scope Canary Tests:** In `src/main/resources/log4j2.xml`, pin `org.apache.hc.client5.http.wire` and `org.apache.hc.client5.http.headers` at `level="warn"` so enabling `DEBUG` never dumps `Authorization` headers, secrets, or clinical payloads. In canary unit tests, scope `DEBUG` log capture to `io.github.carlos_emr.carlos` (since `src/test/resources/log4j2.xml` shadows the production config) and assert the production `log4j2.xml` pins explicitly.
5. **Derive Test Certificate Clocks from `X509Certificate.getNotBefore()`:** When generating short-lived test certificates with `keytool`, never validate them against a hardcoded UTC timestamp (which breaks once wall-clock UTC passes that hour on the build date). Read `cert.getNotBefore().toInstant().plusSeconds(3600)` into the fixed test `Clock`.
6. **Keep i18n Keys Secret-Scanner Clean & 5-Locale Synced:** Avoid `.properties` keys ending in `.password` or `.secret` (even for UI labels—prefer `.passphraseLabel`, `.credentialLabel`, etc.) so repository secret scanners (e.g., GitGuardian) do not flag i18n bundles. Validate every slice touching UI strings with `bash scripts/check-i18n-properties.sh` (all 5 locales, 100% coverage, ASCII `\uXXXX`-escaped).
7. **Keep Playwright Manifest Environment Declarations in Sync:** Any `process.env.*` reference added to a Playwright check script must either be part of the common harness contract (e.g., `TEST_PASSWORD`) or declared in `scripts/playwright-suite.json`; always run `node --test scripts/playwright-suite-manifest.test.js`.
8. **Avoid Unintended `git` + `gh` Chaining:** Keep `git` operations and `gh` operations in separate shell invocations so wrapper audit logs remain unambiguous and easy to inspect.

---

## 9. Reference Implementation & Tooling

All reusable scripts, tests, and live provenance artifacts from the Ontario ONE ID & ONE Access Provider Gateway clean-room run are maintained in-tree:

- **Plan 6440 Provenance Package:** [docs/security/cleanroom/oneid-6440/README.md](cleanroom/oneid-6440/README.md) and [cleanroom-manifest.json](cleanroom/oneid-6440/cleanroom-manifest.json)
- **Offline Provenance Verifier:** [scripts/ci/verify-oneid-cleanroom-provenance.py](../../scripts/ci/verify-oneid-cleanroom-provenance.py)
- **Verifier Regression Tests:** [scripts/ci/test_verify_oneid_cleanroom_provenance.py](../../scripts/ci/test_verify_oneid_cleanroom_provenance.py)
- **Deterministic Session Exporter:** [scripts/ci/export-cleanroom-session.py](../../scripts/ci/export-cleanroom-session.py)
- **Protected-Branch SLSA Attestation Workflow:** [.github/workflows/oneid-cleanroom-attestation.yml](../../.github/workflows/oneid-cleanroom-attestation.yml)
- **Copyright Header Standard:** [docs/copyright-header-carlos.md](../copyright-header-carlos.md)
