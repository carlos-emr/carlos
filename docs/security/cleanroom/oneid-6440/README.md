<!--
  SPDX-License-Identifier: GPL-2.0-or-later
  Copyright (C) 2026 CARLOS Contributors
-->

# CARLOS EMR Clean-Room Provenance Package — Ontario ONE ID & ONE Access Provider Gateway (Plan 6440)

## 1. Licensing Declaration

All artifacts in this directory (`README.md`, `cleanroom-manifest.json`, `cleanroom-audit-report.json`, `sessions/*.txt`, `sessions/*.jsonl`, `sessions/*.jsonl.gz`, `sessions/*.sha256`, and `seals/*`) are original works of the CARLOS EMR Project licensed under **GNU General Public License v2.0 or later (`GPL-2.0-or-later`)**, matching the repository `LICENSE` and `docs/copyright-header-carlos.md`. No `GPL-2.0-only` source material was read, consulted, or incorporated in the production of any slice.

## 2. Two-Role ("Chinese Wall") & Two-Phase Execution Charter

This implementation was executed under strict Role A / Role B separation and a three-phase per-slice clean-room protocol across six stacked branches (`feat/oneid-slice-a` through `feat/oneid-slice-f`):

- **Role A (Specification Authoring)**: Completed prior to this run and frozen in `docs/plans/oneid-identity-foundation-6440-plan.md` at `BASE_SHA` on `develop`, paired with two primary public Ontario Health PDF specifications verified by `SHA-256` in `cleanroom-manifest.json`.
- **Role B (Clean-Room Implementation)**: Executed in a fresh session with zero prior conversation history attached, inside an isolated shallow single-branch working copy (`git clone --depth 1 --no-local --branch develop --single-branch`) at `/home/antigravity/cleanroom/carlos`. Pre-mounted full-history checkouts outside `/home/antigravity/cleanroom` were never read, searched, or inspected. Automated build/test/packaging subprocesses consume only immutable, detached-`HEAD`, pre-verified companion inputs (`CARLOS_CTL_SRC`, `CARLOS_CTL_DEB`, `DRUGREF_SRC`, `DRUGREF_WAR`) pinned to `debian/carlos-ctl.pin` and `debian/drugref.pin`.

### Per-Slice Protocol (`a` -> `f`)

1. **Phase 1 — Pre-Coding Preparation & `T_0(x)` Seal**:
   - Verify clean repository state (`git status --porcelain` empty on `slice_base_sha`), shallow clone invariants, clean companion worktrees, active `PATH`-prepended `gh`/`git` guard wrappers, and verified `unshare --user --map-root-user --net` external egress refusal (`ENETUNREACH`) with `127.0.0.1` loopback UP.
   - Write `sessions/slice-<x>-workspace-isolation.txt` and compute canonical `seals/slice-<x>-preflight-subject.sha256`.
   - Anchor `T_0(x)` in two independent public third-party trust services:
     1. **Linux Foundation / OpenSSF Sigstore Rekor** (`hashedrekord` v0.0.1 signed by the run's pinned ECDSA P-256 key `seals/trust-roots/cleanroom-run-pubkey.pem`), verified offline for RFC 6962 Merkle inclusion, signed checkpoint note, and Signed Entry Timestamp against `seals/trust-roots/rekor-pubkey.pem`.
     2. **Public RFC 3161 Time-Stamp Authority** (`http://timestamp.digicert.com`, fallback `https://freetsa.org/tsr`), verified offline via `openssl ts -verify` against `seals/trust-roots/tsa-root-ca.pem`.
2. **Phase 2 — Session-Wide Egress-Isolated Coding & Verification**:
   - Enable `PHASE2_LOCK` (causing `gh` wrapper to exit `99` unconditionally on 100% of calls and `git` wrapper to exit `99` on `push`/`fetch`/`pull`/`remote` and pre-`BASE_SHA` history access).
   - Start continuous machine-captured workspace file-mutation monitoring plus `GIT_TRACE2_EVENT` and sandbox wrapper logging.
   - Execute all shell, Maven (`mvn -o`), Node, Flyway, and container verification steps under `unshare --user --map-root-user --net` (and Docker `--network=none` / `--internal` networks) with zero external network egress, zero web/code search calls, and zero GitHub issue/PR/API reads.
3. **Phase 3 — Staged-Tree `T_1(x) > T_0(x)` Seal & Signed Commit**:
   - Stage all non-provenance slice edits (`git add -A`), assert zero unstaged/untracked non-provenance files, stop the slice capture monitor, and run `scripts/ci/export-cleanroom-session.py` to generate deterministic `sessions/slice-<x>-tool-ledger.jsonl`, `sessions/slice-<x>-transcript.jsonl.gz`, and `sessions/slice-<x>-transcript.sha256`.
   - Compute non-circular `seals/slice-<x>-subject.sha256` from `cleanroom-manifest.json`, `sessions/slice-<x>-*`, and `git diff-tree -r --name-status --no-renames -z <slice_base_sha> "$(git write-tree)"` across all paths outside `docs/security/cleanroom/oneid-6440/**`.
   - Anchor `T_1(x) > T_0(x)` in **Sigstore Rekor** and **RFC 3161 TSA**, stage `docs/security/cleanroom/oneid-6440/`, commit with SSH signature and DCO sign-off (`git commit -S -s`), verify `git verify-commit HEAD`, and pass `scripts/ci/verify-oneid-cleanroom-provenance.py --base-sha "$BASE_SHA"` offline.
   - After Slice F passes all 6 tiers, wipe the ephemeral Rekor and commit-signing private keys so neither key can ever sign again, re-verify all 6 slices offline, and only then unlock publishing (`git push` and `gh pr create`).

## 3. Layered Trust Boundary & Oracle-Boundary Model

- **Ingress Prevention**: Shallow `--depth 1` blob absence, Phase 2 network namespace isolation (`ENETUNREACH`), zero web-search/browse/GitHub-read tool invocations, and strict `PATH` wrappers prevent prohibited taint sources from entering the clean-room context.
- **Third-Party Chronological Anchoring (`T_0(x) < T_1(x)`)**: Free, public Sigstore Rekor append-only Merkle logs and X.509 RFC 3161 TSA timestamps prove chronological ordering and anti-backdating without cryptocurrency wallets or gas fees.
- **Post-Merge Build Provenance**: `.github/workflows/oneid-cleanroom-attestation.yml` runs exclusively on protected branches (`push` to `develop`, `main`, `release/**`), re-verifies the full provenance package offline using standard-library Python + `openssl`, and emits a GitHub-hosted SLSA Build Provenance attestation over `target/oneid-cleanroom-ci-audit-report.json`.
- **Operator Conduct Controls**: Ephemeral SSH commit signatures (`allowed-commit-signers`, private key wiped after Slice F), DCO `Signed-off-by:` trailers, independent human review by a reviewer unexposed to prohibited `GPL-2.0-only` SSO code, and optional out-of-band post-seal lexical originality checks complement technical sandbox controls without ever introducing `GPL-2.0-only` material into the clean room.

## 4. Offline Verification & Reproduction

Using only Python 3 standard library, `git`, `ssh-keygen`, and `openssl` (zero network access required):

```bash
BASE_SHA="$(python3 -c 'import json; print(json.load(open("docs/security/cleanroom/oneid-6440/cleanroom-manifest.json"))["baseSha"])')"
python3 scripts/ci/verify-oneid-cleanroom-provenance.py \
  --base-sha "$BASE_SHA" \
  --output target/oneid-cleanroom-ci-audit-report.json
```

Run the verifier's own regression unit tests:

```bash
python3 -m unittest discover -s scripts/ci -p 'test_*oneid*.py' -v
```

## 5. Artifact Index

| Path | Role |
|---|---|
| `cleanroom-manifest.json` | Immutable baseline manifest sealed at `T_0(a)` (`BASE_SHA`, spec `SHA-256`s, pinned companion SHAs, signer trust bindings, denylist) |
| `seals/trust-roots/` | Pinned offline verification roots (`cleanroom-run-pubkey.pem`, `rekor-pubkey.pem`, `tsa-root-ca.pem`, `allowed-commit-signers`) |
| `sessions/slice-<a..f>-workspace-isolation.txt` | Per-slice Phase 1 workspace, shallow-clone, companion, wrapper, and `unshare --net` isolation attestation |
| `sessions/slice-<a..f>-tool-ledger.jsonl` | Per-slice deterministic machine-captured tool/command/file-event ledger generated by `scripts/ci/export-cleanroom-session.py` |
| `sessions/slice-<a..f>-transcript.jsonl.gz` + `.sha256` | Per-slice scrubbed, compressed raw machine-captured execution stream and its `SHA-256` digest |
| `seals/slice-<a..f>-preflight-subject.sha256` + `preflight.{sigstore.json,tsr}` | Pre-coding `T_0(x)` canonical subject digest and public Rekor + RFC 3161 TSA proofs |
| `seals/slice-<a..f>-subject.sha256` + `postflight.{sigstore.json,tsr}` | Non-circular post-coding `T_1(x)` staged-tree subject digest and public Rekor + RFC 3161 TSA proofs |
| `cleanroom-audit-report.json` | Offline verification summary report produced by `scripts/ci/verify-oneid-cleanroom-provenance.py` |
