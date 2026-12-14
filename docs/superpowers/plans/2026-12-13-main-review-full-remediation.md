# Remediation plan for the CARLOS main branch review

[Tracking issue #7239](https://github.com/carlos-emr/carlos/issues/7239) covers the review of [`main` at `f392bd759`](https://github.com/carlos-emr/carlos/commit/f392bd7593e3558166b15f17a173e482b5b52830) on 2026-12-13. The IDs track reported findings. Verify each one on its target branch before changing code.

| Severity | Groups | Distinct items |
| --- | ---: | ---: |
| Critical (`C1`–`C4`) | 4 | 4 |
| High (`H1`–`H28`) | 28 | 41 |
| Medium (`M1`–`M26`) | 26 | 26 |
| Low (`L1`–`L12`) | 12 | 12 |
| **Total** | **70** | **83** |

`H26` has five parts and `H28` has ten. The other 26 High groups have one item each. Count `H12` once across REST and web and `M23` once across clinical and PMmodule work. Keep a separate result for each part.

## Implementation status

Updated 14 December 2026. The target is `release/2026.08` at [`e795043c7f4`](https://github.com/carlos-emr/carlos/commit/e795043c7f4f1e92bed874e109aec5aca8c405b5) after [#7238](https://github.com/carlos-emr/carlos/pull/7238). [#7271](https://github.com/carlos-emr/carlos/pull/7271) at [`a2e4928fe8c`](https://github.com/carlos-emr/carlos/commit/a2e4928fe8c9396e19bc9f7351e9770555f8a063) carries 21 of the source PRs below, together with [#7221](https://github.com/carlos-emr/carlos/pull/7221) and related release fixes. Follow the arrow to the active PR. The remaining independent PR is [#7244](https://github.com/carlos-emr/carlos/pull/7244). The table links the source revisions checked locally. Test runs overlap. Keep unresolved findings open through target-branch verification and required CI.

| Workstream | Findings | Source PR and active review | Source revision | Local checks |
| --- | --- | --- | --- | --- |
| 1 · Consent and scopes | C1, H11 | [#7242](https://github.com/carlos-emr/carlos/pull/7242) → [#7271](https://github.com/carlos-emr/carlos/pull/7271) | [`46a397a6948`](https://github.com/carlos-emr/carlos/commit/46a397a69484bb8e217a35d2bf52e185cd50cd9b) | 988 Java tests and 25 CDS checks |
| 2 · Clinical decisions | C2, H28.3–5 | [#7243](https://github.com/carlos-emr/carlos/pull/7243) → [#7271](https://github.com/carlos-emr/carlos/pull/7271) | [`f9ef532d29c`](https://github.com/carlos-emr/carlos/commit/f9ef532d29c85de878d72c572f71e277c275904d) | 610 Java tests and five MariaDB cases |
| 3 · Chart and print visibility | C3, C4, H8, H9, M5 | [#7244](https://github.com/carlos-emr/carlos/pull/7244) | [`08c65e9ed0b`](https://github.com/carlos-emr/carlos/commit/08c65e9ed0baf09a9d04cc8d7056b1d213965c28) | 2,157 Java tests, 94 additional encounter tests and JSP compilation |
| 4 · Inbox and encounters | H1–7 | [#7248](https://github.com/carlos-emr/carlos/pull/7248) → [#7271](https://github.com/carlos-emr/carlos/pull/7271) | [`a0b2e37e594`](https://github.com/carlos-emr/carlos/commit/a0b2e37e594ad0bbeb9d28b91cdd54ab0121e637) | 717 Java tests |
| 5.1 · Patient APIs | H10, H12 | [#7250](https://github.com/carlos-emr/carlos/pull/7250) → [#7271](https://github.com/carlos-emr/carlos/pull/7271) | [`f31ec425abc`](https://github.com/carlos-emr/carlos/commit/f31ec425abcab13bfadb3e3e8f23a2abd81ffa95) | 724 Java tests and 25 CDS checks |
| 5.2 · Patient web workflows | H12 | [#7251](https://github.com/carlos-emr/carlos/pull/7251) → [#7271](https://github.com/carlos-emr/carlos/pull/7271) | [`f14f37f6f9e`](https://github.com/carlos-emr/carlos/commit/f14f37f6f9e7d32b9602feb5a471a03844e04abb) | 1,333 Java tests and JSP compilation |
| 5.3 · Scheduling and billing | H13–15, H18 | [#7252](https://github.com/carlos-emr/carlos/pull/7252) → [#7271](https://github.com/carlos-emr/carlos/pull/7271) | [`63a5e58f559`](https://github.com/carlos-emr/carlos/commit/63a5e58f559329b03fdab53fed12b104c65a58ed) | 589 Java tests, JSP compilation and BDD naming checks |
| 5.4 · Email and prescriptions | H19–20 | [#7253](https://github.com/carlos-emr/carlos/pull/7253) → [#7271](https://github.com/carlos-emr/carlos/pull/7271) | [`61d268a540a`](https://github.com/carlos-emr/carlos/commit/61d268a540a1a8548a62c8a9bce0ab48450918bf) | 3,194 Java tests, 25 CDS checks and JSP compilation |
| 6.1 · MFA | H21 | [#7255](https://github.com/carlos-emr/carlos/pull/7255) → [#7271](https://github.com/carlos-emr/carlos/pull/7271) | [`bd4df48f5f3`](https://github.com/carlos-emr/carlos/commit/bd4df48f5f39981b7fe854a8d0c816aa633a6c89) | 569 Java tests, 15 Flyway checks and fresh ON/BC installations and upgrades |
| 6.2 · PINs | H22 | [#7256](https://github.com/carlos-emr/carlos/pull/7256) → [#7271](https://github.com/carlos-emr/carlos/pull/7271) | [`427d896a350`](https://github.com/carlos-emr/carlos/commit/427d896a350349e4f9a2938be5f0e053f8c369d9) | 496 Java tests and JSP compilation |
| 6.3 · Proxy headers | H23 | [#7254](https://github.com/carlos-emr/carlos/pull/7254) → [#7271](https://github.com/carlos-emr/carlos/pull/7271) | [`97b668d8cff`](https://github.com/carlos-emr/carlos/commit/97b668d8cff3a2954aabd7ece935096b47877bb1) | 81 Java tests, then the repeated-header regression |
| 6.4 · Booking configuration | H24 | [#7257](https://github.com/carlos-emr/carlos/pull/7257) → [#7271](https://github.com/carlos-emr/carlos/pull/7271) | [`258dd8e5bfc`](https://github.com/carlos-emr/carlos/commit/258dd8e5bfcd92c505c04c988089f2884ef712c6) | 300 tests, including configuration readback and locking |
| 6.4 and 10 · Concurrent confirmations and M18 | H24, M18 | [#7258](https://github.com/carlos-emr/carlos/pull/7258) → [#7271](https://github.com/carlos-emr/carlos/pull/7271) | [`5f227ccd29f`](https://github.com/carlos-emr/carlos/commit/5f227ccd29f82ab150f73cf0bf013ed0f0aa8210) | 94 tests, a MariaDB race check, seven lifecycle checks, then 92 tests for M18 and JSP compilation |
| 6.5 · Signature captures | H25 | [#7259](https://github.com/carlos-emr/carlos/pull/7259) → [#7271](https://github.com/carlos-emr/carlos/pull/7271) | [`582e598a5e5`](https://github.com/carlos-emr/carlos/commit/582e598a5e57bb1894fc6b1d14f1c72ff33fac80) | 2,218 Java tests passed, 3 optional browser tests skipped, 31 Node tests and JSP compilation |
| 7 · Clinical display and tooltips | H26.1–5, M6, L3–5 | [#7260](https://github.com/carlos-emr/carlos/pull/7260) → [#7271](https://github.com/carlos-emr/carlos/pull/7271) | [`830465bf39c`](https://github.com/carlos-emr/carlos/commit/830465bf39c4dfc7f9ef5fac566cc866b704ec54) | 499 Java tests, three Node tests, Chromium and JSP compilation |
| 8 · Request methods and attribution | H27, M1–4 | [#7261](https://github.com/carlos-emr/carlos/pull/7261) → [#7271](https://github.com/carlos-emr/carlos/pull/7271) | [`132fc8b86d3`](https://github.com/carlos-emr/carlos/commit/132fc8b86d39f8e8cf47fd5fa8324752f94604fa) | 906 Java tests, JSP compilation, 12 MariaDB cases and 9,319 Node cases |
| 9 · Transport, imports and documents | H28.1–2, H28.6–8, M7, M9–11, L1–2 | [#7265](https://github.com/carlos-emr/carlos/pull/7265) → [#7271](https://github.com/carlos-emr/carlos/pull/7271) | [`dd8cf9abf0a`](https://github.com/carlos-emr/carlos/commit/dd8cf9abf0ac4341572504108282c1c1e26ccc5d) | 968 Java tests and JSP compilation |
| 10 · Contact display, status and phone review | M16–17, M19 | [#7268](https://github.com/carlos-emr/carlos/pull/7268) → [#7271](https://github.com/carlos-emr/carlos/pull/7271) | [`d2b58382180`](https://github.com/carlos-emr/carlos/commit/d2b583821800119e8a80f24b3ea38398be77a63a) | 415 Java tests including seven MariaDB cases and 25 CDS checks |
| 11 · Billing, reporting and clinical workflows | M20–23, L6, L9–10, L12 | [#7272](https://github.com/carlos-emr/carlos/pull/7272) → [#7271](https://github.com/carlos-emr/carlos/pull/7271) | [`76148e832ad`](https://github.com/carlos-emr/carlos/commit/76148e832adfc5afbf9be0608ac69e83e688b6df) | 734 Java tests, JSP compilation and 25 CDS checks. Both BC lab access tests also passed with #7271. All 82 invoice tests passed on H2 and Ontario MariaDB at `76148e832ad`. |
| 12 · Integrations and shared utilities | M12–15, M24, L7–8, L11 | [#7270](https://github.com/carlos-emr/carlos/pull/7270) → [#7271](https://github.com/carlos-emr/carlos/pull/7271) | [`d193f6fb560`](https://github.com/carlos-emr/carlos/commit/d193f6fb560319b1dade0f98b642987c68b27015) | 217 Java tests, JSP compilation and directive audit |
| 13 · Clinical program retirement | H16–17, M8, M23 | [#7266](https://github.com/carlos-emr/carlos/pull/7266) → [#7271](https://github.com/carlos-emr/carlos/pull/7271) | [`4e29b90f2af`](https://github.com/carlos-emr/carlos/commit/4e29b90f2af0847572079883b0c412587360d3ec) | 361 Java tests and JSP compilation |
| 14 · Debian and OSCAR 19 migration | H28.9, M25 | [#7267](https://github.com/carlos-emr/carlos/pull/7267) → [#7271](https://github.com/carlos-emr/carlos/pull/7271) | [`9da5cf872f1`](https://github.com/carlos-emr/carlos/commit/9da5cf872f18fe78af33242aa4efb2ac6875d901) | 9,329 Node cases, 127 OSCAR 19 checks and generator verification |

### Integration checks

- **Consolidated checks.** [6ed26e51af0](https://github.com/carlos-emr/carlos/commit/6ed26e51af0) includes the corrections from the first combined runs. The 501-row inbox fixture returned 503 before the fix and 501 afterward for both labs and documents. The broader run passed 3,205 Java tests. The annual-review and consent follow-up passed 318 tests. The optional antenatal case passed separately on MariaDB. The complete Node run passed 9,323 cases. Coverage evidence passed the source freshness check. Full coverage thresholds remain a separate gate.
- **Review follow-up.** [db8d8a49d4c](https://github.com/carlos-emr/carlos/commit/db8d8a49d4c) passed 217 targeted tests plus JSP compilation and directive checks. These cover SOAP observation time, lab routing and inbox paging, group update lock order and stale forms, partial booking conflicts and registry refusals. After [831a0cd6fa4](https://github.com/carlos-emr/carlos/commit/831a0cd6fa4), all 687 release-tooling tests and 44 coverage tests passed. The combined crosswalk passed 25 tests and the export catalogue verified all 519 table decisions. The authorized issue-save test now uses the configured post-retirement role on all seven branches. Its 22-test regression run passed.
- **Combined branch.** [2bed7a1de9b](https://github.com/carlos-emr/carlos/commit/2bed7a1de9b) includes the newer billing test fixture and the integration of #7266, #7267, #7268, #7270 and #7272. Before consolidation, the joint Java run with #7244 recorded 3,269 passes and seven skipped MariaDB phone tests. All seven passed on MariaDB. The 13 BC lab DAO tests passed on the BC schema and all 82 Ontario billing tests passed separately on H2 and MariaDB. Keep the H2-specific print fixtures on H2.
- **Combined retest.** After the billing and packaging updates the full Node 22 run passed all 9,335 cases and the Java run passed 3,450 cases, with the same seven MariaDB-only cases skipped. The OSCAR 19 generator reproduced the manifests using the pinned CLI test copy. All 330 OSCAR cases passed with fresh provincial references. These runs preceded the final consolidation follow-ups for booking, billing, accounts, eChart and DHIR.
- **Consolidation follow-up.** [c8234c135e5](https://github.com/carlos-emr/carlos/commit/c8234c135e5) passed 665 Java tests, including all nine export catalogue tests. Maven packaged both physical contracts and the catalogue byte for byte. The 15 Flyway tests, 34 package lifecycle tests, 687 release-tooling tests, 44 coverage-tool tests and test naming check across 632 files passed. The verification plan validated 40 workstreams and 109 checks. The broader release ownership inventory remains incomplete. Coverage metadata was current, with existing floors retained. Full coverage evaluation and hosted CI remain separate gates.
- **Migration order.** Reserve `V1.0.59.81` for [#7219](https://github.com/carlos-emr/carlos/pull/7219) and use `V1.0.59.82` for MFA and `V1.0.59.83` for booking on #7271. Fresh ON and BC schemas and upgrades from `.80` passed on MariaDB 11.8.8, including a separate run through `.81` then `.82` for both provinces. The standalone contracts passed file verification, 15 ordering tests and 34 package lifecycle checks. Integrate #7219 first or renumber its unpublished migration above the merged head before deployment. Regenerate the combined contracts, OSCAR 19 transitions and migration inventory at integration. Never reorder published migrations.
- **Booking prerequisite.** The first Ontario run reproduced [#6912](https://github.com/carlos-emr/carlos/issues/6912) when the provider lock tried to read a missing table. Fresh ON and BC schemas now match the legacy table definition, including `INT(10)` for the identifier. Upgrades through `.81`, `.82` and `.83` preserved the stored XML and UUID in both provinces. The export catalogue verifies 520 distinct tables, including 467 in Ontario and 500 in BC. Provider rules remain operational data. The reporting account has no access to the table.
- **Database regression checks.** [a2e4928fe8c](https://github.com/carlos-emr/carlos/commit/a2e4928fe8c) uses distinct names and short names for each provider site. The H2 account suite passed all 27 tests. On MariaDB, four account errors in each province went to zero. The complete selected runs passed 123 tests in Ontario and 40 in BC with no skips. Both include active booking rule readback, schedule locking, flow sheet scope and account queries. Ontario also includes the billing correction tests.
- **Billing indexes.** Both ON indexes were unique on their intended single columns after installation and upgrade. Reapplying the published `V1.0.12` twice preserved the synthetic data, including null filenames. The release checksum matched. No historical migration changed.
- **Rollout.** Apply the account migration before enabling new login nodes. Preserve legacy PIN compatibility until conversion completes. Follow the [clinical planner upgrade guide](https://github.com/carlos-emr/carlos/blob/6ed26e51af0/docs/clinical-planner-upgrade.md), [booking cutover](https://github.com/carlos-emr/carlos/blob/codex/consolidate-2026-08-7221-7265/docs/booking-offer-deployment.md) and [MCEDT account guide](https://github.com/carlos-emr/carlos/blob/b8d31f9ebaf/docs/mcedt-account-deployment.md). Keep in-progress signatures on their issuing node.
- **Maintainer work.** The [five workflow changes](7239-workflows.patch) for H28.10 and M26 apply cleanly to `e795043c7f4f`. The patched copies passed actionlint and 35 DCO tests. The GitHub CLI digest matched the release record. The downloaded PMD 7.13.0 archive and patch pin matched the [independent Homebrew checksum](https://github.com/Homebrew/homebrew-core/blob/b35687f1efe53412633ea24c15e1cb8d1c52f6b0/Formula/p/pmd.rb). GnuPG verified the detached signature on that ZIP with the [archived release key](https://github.com/oxsecurity/megalinter/blob/19bc0cec26f0b538f88e287c683462fd8f682a05/.automation/native-keys/pmd.asc). The primary key and signing subkey matched [PMD’s published fingerprints](https://github.com/pmd/pmd/blob/b8f8b7a0f54106468fa50d4e4378495710a2b649/docs/pages/pmd/userdocs/signed_releases.md). A maintainer still needs to apply the patch and run the workflows on both fork and same-repository PRs before closing these items.
- **Hosted checks.** At the 14 December 2026 revision review, [#7271](https://github.com/carlos-emr/carlos/pull/7271/checks) and [#7244](https://github.com/carlos-emr/carlos/pull/7244/checks) had no unresolved review threads. GitHub had not finished the latest checks. Verify each current revision before closing the tracking issue.
- **Checklist ownership.** Use the records linked from [#7239](https://github.com/carlos-emr/carlos/issues/7239) for [H21](https://github.com/carlos-emr/carlos/issues/7117), [H25](https://github.com/carlos-emr/carlos/issues/6874), [M16](https://github.com/carlos-emr/carlos/issues/6919), [M20](https://github.com/carlos-emr/carlos/issues/6937), [M22](https://github.com/carlos-emr/carlos/issues/6913) and [M24 storage](https://github.com/carlos-emr/carlos/issues/4498). The retired H16, H17, M8 and PMmodule M23 paths were verified in #7238. Test retained program preferences in #7266 and clinical M23 in #7272.

## Delivery order and dependencies

The 14 workstreams keep the `PR 1`–`PR 14` labels from #7239. Each label identifies a scope of work and may span several pull requests. Numbers prefixed with `#` refer to GitHub records.

1. **Choose the branch.** Follow the [release process](../../release-process.md#supported-release-fix-cycle). Start supported fixes on the oldest affected maintenance line, currently `release/2026.08` for this review. Confirm impact there and forward-merge accepted fixes into newer supported lines and `develop`. Normal development targets `develop`. Reserve `main` for release promotion. File and line references below refer to the review baseline.
2. **Start with P0.** Prioritize consent, clinical decisions and chart visibility. Verify the HRM matching path independently so it does not delay the logging correction. Schedule High items in workstreams 13 and 14 alongside the P1 work in 4–9. Schedule remaining Medium and Low changes as P2 unless required by an earlier fix.
3. **Coordinate overlapping changes before coding and again before merge.** Compare the target with the related PR. Record which items it covers and test the remaining work on the integrated revision.

| Related work | Workstreams | Decision |
| --- | --- | --- |
| [#7211](https://github.com/carlos-emr/carlos/issues/7211) and [#7238](https://github.com/carlos-emr/carlos/pull/7238) | 1, 3, 13 | #7211 covers the `caisi` preference. #7238 retired the legacy facility selector and PMmodule. Test the replacement clinic fallback and retained program preference in #7242, #7244 and #7266. |
| [#7221](https://github.com/carlos-emr/carlos/pull/7221) | 5, 6, 10 | Coordinate `H14`, `H24` and `M18` on booking rules and provider locking. Reuse the scheduling implementation that lands. Track recurring appointment permissions, booking configuration and quick-booking independently. |
| [#7219](https://github.com/carlos-emr/carlos/pull/7219) and #7238 | 1, 6, 13 | Recheck login flows and allocate any new Flyway version against the integrated branch. #7238 now uses migrations through `V1.0.59.80`. Verify ordering with #7219 before merging. |

## Verification and reporting

- Follow the [security policy](../../../SECURITY.md#reporting-a-vulnerability). Keep sensitive evidence, reproductions and embargoed patches in private advisories. Use only synthetic data for tests. Limit public updates to IDs, status and non-sensitive results.
- For each item, record the target branch and commit, normal workflow, expected and observed result, test command, and implementation or removal commit. Keep it open until the fix passes on the target or the affected behaviour is demonstrably gone. An open PR or a passing baseline test alone cannot close an item.
- Use Java 25 and the JUnit Jupiter version pinned by [`pom.xml`](../../../pom.xml). Run `mvn test-compile` and the affected tests, for example `mvn test -Dtest=PreventionManagerUnitTest`. Add a regression that demonstrates the original problem and passes with the correction. Include an allowed workflow and a refusal or failure case with no unintended changes.
- For JSP changes run `scripts/lint/check-encoder-null-safety.sh`, compile the pages with `mvn package -Pjspc -DskipTests=true` and exercise the affected browser workflow. For migrations run `python3 scripts/schema-contract.py --verify-files` and test fresh installation and upgrade on the affected database profiles. Record skipped checks explicitly.
- Keep copyright headers, use Conventional Commits and include DCO sign-off. Supply workflow changes for maintainer application and verify the resulting runs before closing those tasks.

## Shared implementation rules

- Keep PHI out of logs, errors and audit descriptions. Use fixed messages, `LogSafe.sanitize()` and `LogSafe.exceptionTrace()` as appropriate.
- Encode for the output context using `<carlos:encode>`, CARLOS tag functions or `SafeEncode`. Keep file operations within configured directories with `PathValidationUtils` and bound archive imports with `ImportZipInputStream`.
- Enforce both patient-record restrictions and the relevant module privilege with `PatientRecordAccess.require()` or `PatientApiAccess.require()`. Use the authenticated clinician and the patient associated with the loaded record.
- Preserve published Flyway migrations and historical SQL under `database/mysql/updates/`. See `L12` for the existing Ontario migration.

## Workstream Overview

| Priority | Workstream | Findings Covered | Target Subsystem |
| --- | --- | --- | --- |
| **P0** | **PR 1** | `C1`, `H11` | OAuth consent and clinical read scopes |
| **P0** | **PR 2** | `C2`, `H28.3`, `H28.4`, `H28.5` | Decision planners, antenatal BMI, prevention settings and HRM routing review |
| **P0** | **PR 3** | `C3`, `C4`, `H8`, `H9`, `M5` | Chart, note and print visibility |
| **P1** | **PR 4** | `H1`, `H2`, `H3`, `H4`, `H5`, `H6`, `H7` | Inbox, documents, eConsult and encounter access |
| **P1** | **PR 5** | `H10`, `H12`, `H13`, `H14`, `H15`, `H18`, `H19`, `H20` | Patient and record permissions by workflow |
| **P1** | **PR 6** | `H21`, `H22`, `H23`, `H24`, `H25` | MFA, PINs, proxy configuration, booking and signatures |
| **P1** | **PR 7** | `H26`, `M6`, `L3`, `L4`, `L5` | Output encoding, tooltips and error pages |
| **P1** | **PR 8** | `H27`, `M1`, `M2`, `M3`, `M4` | HTTP methods, author attribution and note locks |
| **P1** | **PR 9** | `H28.1`, `H28.2`, `H28.6`, `H28.7`, `H28.8`, `M7`, `M9`, `M10`, `M11`, `L1`, `L2` | Transport, imports, caching, files and backups |
| **P2** | **PR 10** | `M16`, `M17`, `M18`, `M19` | Demographics, phone review and quick-booking |
| **P2** | **PR 11** | `M20`, `M21`, `M22`, `M23` (clinical), `L6`, `L9`, `L10`, `L12` | Billing, reporting and clinical workflows |
| **P2** | **PR 12** | `M12`, `M13`, `M14`, `M15`, `M24`, `L7`, `L8`, `L11` | Integrations, core utilities, HL7 A04 and MCEDT |
| **P1/P2** | **PR 13** | `H16`, `H17`, `M8`, `M23` (PMmodule) | Retained programs and retirement checks |
| **P1/P2** | **PR 14** | `H28.9`, `H28.10`, `M25`, `M26` | Debian packaging, O19 migration and maintainer CI changes |

---

## P0 · Critical and clinical safety work

### PR 1 · OAuth consent and read scopes (`C1`, `H11`)

- **Task 1.1 (`C1`) — Bind the provider only on explicit approval**
  - **Files** — `src/main/java/io/github/carlos_emr/carlos/login/Login2Action.java` (L1462–1465, L1494, L1507–1527), `src/main/java/io/github/carlos_emr/carlos/login/gate/SelectFacility2Action.java` (L165–168, L181–187), `src/main/java/io/github/carlos_emr/carlos/webserv/oauth/AuthorizeResource.java` (L133–186).
  - **Change** — Keep login and facility selection responsible for continuing the consent flow. Remove the provider write and merge from `Login2Action.bindOauthTokenForAuthenticatedSession()` and `SelectFacility2Action.bindRequestToken()`. Leave the atomic write in `OscarOAuthDataProvider.finalizeAuthorization()` via `setVerifierIfUnset()`. In `AuthorizeResource.showConsent()` return HTTP 409 (`request_token_already_authorized`) for an already verified request before rendering `3rdpartyLogin.jsp`.
  - **Existing tests** — Update `Login2ActionForcedPasswordResetUnitTest.shouldPersistOauthTokenProvider_whenProgramsAreDisabled`, `SelectFacility2ActionUnitTest.shouldBindHeldOauthToken_whenFacilityIsChosen` and [the facility Playwright check](../../../scripts/oauth-consent-facility-playwright-checks.js). They currently expect a provider write before consent. If #7238 removes the facility flow, retire only those assertions and exercise the remaining login flow.
  - **Acceptance** — In each supported login flow the request stays unbound through sign-in and any facility choice. Declining consent leaves it unbound. Approval binds the consenting provider exactly once. After another provider signs in, both login and consent views refuse an approved request with 409. Verify the original provider and verifier stay unchanged as required by [#7080](https://github.com/carlos-emr/carlos/issues/7080). Preserve the facility audit and successful consent completion where available.

- **Task 1.2 (`H11`) — Enforce OAuth scopes and `LEGACY_RESTRICTED` boundary on `GET /ws/services/demographics/{id}?includes[]=`**
  - **Files** — `src/main/java/io/github/carlos_emr/carlos/webserv/oauth/util/OAuthInterceptor.java` (L519–555), `src/main/java/io/github/carlos_emr/carlos/webserv/rest/DemographicService.java` (L313–340, L476–511).
  - **Change** — In `OAuthInterceptor.enforceScope()`, reject clinical `includes[]` values (`allergies`, `measurements`, `notes`, `medications`) with HTTP `403` (`restricted_endpoint`) in `LEGACY_RESTRICTED` mode. In `SCOPED` mode, enforce `allergy.read`, `measurement.read`, `note.read` and `rx.read` for the corresponding categories before populating clinical data in `DemographicService`.
  - **Acceptance** — In `OAuthInterceptorScopeEnforcementUnitTest` and `DemographicServiceUnitTest` cover a base demographic read, each of the four clinical categories and a mixed request. Restricted legacy reads may return the base fields. A scoped read succeeds with all required grants and returns 403 with no partial clinical result when one is absent. Keep the existing patient and module checks.

---

### PR 2 · Clinical Safety & Decision Planners (`C2`, `H28.3`, `H28.4`, `H28.5`)

- **Task 2.1 (`C2`) — Admin-gate annual review XML editors and encode SAX/planner HTML output**
  - **Files** — `src/main/java/io/github/carlos_emr/carlos/decision/gate/ViewDecision2Action.java` (L79–103), `src/main/webapp/WEB-INF/classes/struts-clinical.xml` (L69–92), `src/main/webapp/WEB-INF/jsp/decision/annualreview/checklistedit.jsp` (L70–82), `riskedit.jsp` (L68–80), `annualreviewplannerprint.jsp` (L195, L206), `src/main/java/io/github/carlos_emr/carlos/decision/DesAnnualReviewPlannerChecklistHandler.java` (L242–350), `DesAntenatalPlannerChecklistHandler_99_12.java` (L232–340).
  - **Change** — Extract annual review XML editing into dedicated POST-only Struts2 actions mirroring `SaveAntenatalRiskConfig2Action`. Require `_admin w` / `_admin.misc w`, validate XML against a strict element/attribute allowlist with XXE disabled, and save atomically in a dedicated configuration directory outside the web application, `DOCUMENT_DIR` and upload storage. Follow [#7063](https://github.com/carlos-emr/carlos/issues/7063) and use `ANNUAL_REVIEW_CONFIG_DIR` for custom layouts. Encode every attribute/character output in both SAX handlers via `SafeEncode.forHtmlContent` / `forHtmlAttribute` / `forJavaScriptAttribute` (allowlisting `<font>` attributes and safe `http:`/`https:`/relative `<a>` URLs). Encode `patientName`, `sex`, and `age` in `annualreviewplannerprint.jsp:195` and enforce `PatientRecordAccess.require()` in `ViewDecision2Action` when `demographic_no` is present.
  - **Acceptance** — Exercise a valid shared configuration update, a refused update and invalid XML in a disposable configuration directory. A failed save leaves the previous file intact. Exercise Debian, devcontainer and manually configured Tomcat layouts. An upload with the same name must have no effect. Verify the patient planner still saves and prints correctly. Extend `ViewDecision2ActionTest` and the [annual review browser check](../../../scripts/antenatal-annual-review-planner-playwright-checks.js) without changing a clinic’s live files.

- **Task 2.2 (`H28.3`) — Use one antenatal BMI calculation and one risk band per valid measurement**
  - **Inputs** — [The interactive planner](../../../src/main/webapp/WEB-INF/jsp/decision/antenatal/antenatalplanner.jsp#L107-L116) initializes `finalEDB`, `wt` and `ht` to null after retirement of `formONAR`. [Print](../../../src/main/webapp/WEB-INF/jsp/decision/antenatal/antenatalplannerprint.jsp#L72-L88) reads `formAR` through `AntenatalReportDao.findPlanner(formId, patientId)`. Confirm the form and patient mapping and the stored units before sharing this lookup. Preserve the missing-data state when a patient has no applicable record. Do not revive the retired form or infer measurements.
  - **Files** — `src/main/webapp/WEB-INF/jsp/decision/antenatal/antenatalplanner.jsp` (L107–109, L163–199), `antenatalplannerprint.jsp` (L72–88, L131–177) and `AntenatalReportDao.java`.
  - **Change** — Share one helper for both views. Validate the original decimal inputs, units and supported ranges. Compute `kg / (m × m)`. Match the [bundled checklist](../../../src/main/webapp/decision/antenatal/desantenatalplannerchecklist_99_12.xml#L110-L112) with mutually exclusive bands. Select `97` below 20, `98` from 20 through 25 inclusive, and `99` above 25. Compare unrounded decimal values, for example weight against `20 × height²` and `25 × height²`. Round only for display.
  - **Acceptance** — At 1.70 m, 48, 62 and 85 kg give 16.6, 21.5 and 29.4 to one decimal and select `97`, `98` and `99` respectively. Assert exactly one flag at BMI 19.5, 20, 25 and 25.5 (`97`, `98`, `98`, `99`). Test 57.80 kg at 1.70 m as an exact boundary. Missing, zero, invalid or non-finite inputs produce no calculated flag. Test the patient lookup and compare screen and print with the same synthetic form. The annual review browser check omits antenatal screens, so add dedicated coverage.

- **Task 2.3 (`H28.4`) — Fix prevention stop-sign multi-row persistence, cache invalidation & crashes**
  - **Files** — `src/main/java/io/github/carlos_emr/carlos/managers/PreventionManagerImpl.java` (L359–379, L443–511), `src/main/webapp/WEB-INF/jsp/prevention/PreventionManager.jsp` (L130–211).
  - **Change** — Read all `hide_prevention_stop_signs` rows through the manager. Preserve the `master` and `false` settings. Validate null and empty selections before replacing rows. Route JSP updates through transactional `PreventionManager.setDisabledPreventions()`. Refresh or invalidate `listMatches` only after commit, preserving the existing snapshot and read lock.
  - **Acceptance** — Extend `PreventionManagerUnitTest` and exercise the database write. Round-trip a selection longer than 255 characters, then clear it. Verify the settings page and day sheet agree after commit and a failed update preserves both the saved rows and cached view. Test concurrent reads separately from the type list in `M23`.

- **Task 2.4 (`H28.5`) — Correct HRM parser logging and verify the matching workflow**
  - **Files** — `src/main/java/io/github/carlos_emr/carlos/hospitalReportManager/HRMReportParser.java` (L241–246, L269–303), `src/main/java/io/github/carlos_emr/carlos/commn/dao/DemographicDaoImpl.java` (L1244–1256).
  - **Parser** — Replace the raw JAXB message in the [parse error log](../../../src/main/java/io/github/carlos_emr/carlos/hospitalReportManager/HRMReportParser.java#L241-L246) with a fixed message and `LogSafe.exceptionTrace(e)`. This correction can proceed independently.
  - **Matching needs confirmation** — The baseline review found no production call to the private `routeReportToDemographic(HRMReport, HRMDocument)` overload. Trace the supported import workflow on the target and record the caller, configuration and outcome with synthetic data. Keep the routing severity provisional. If the path is retired, document the evidence and handle cleanup separately. Leave shared DAO behaviour unchanged without an active use case and a caller review.
  - **If active** — Use a dedicated exact lookup for valid health numbers. Retain the configured demographic matching criteria, including date of birth. Only one qualifying patient permits assignment. Leave missing, invalid, unmatched and ambiguous records for manual review.
  - **Acceptance** — Use `HRMReportParserFixtureUnitTest` to check valid and malformed fixtures with no raw payload in logs. For an active path, verify zero, one and multiple matches in both matching modes, plus a birth-date mismatch. Confirm manual assignment still works. Record parser and routing outcomes independently.

---

### PR 3 · Chart/Note Program-Domain, CAISI Role & Print Isolation (`C3`, `C4`, `H8`, `H9`, `M5`)

- **Task 3.1 (`C3`) — Harden `ConsultationClinicalData2Action` & `PrescriptionManagerImpl.getLongTermDrugs`**
  - **Files** — `src/main/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/ConsultationClinicalData2Action.java` (L77–307), `src/main/java/io/github/carlos_emr/carlos/managers/PrescriptionManagerImpl.java` (L318–328).
  - **Change** — Validate canonical positive `demographicNo` in `execute()`, enforce `PatientRecordAccess.require(..., "_con", "r")`, require per-method patient-scoped `_rx r` / `_allergy r` / `_eChart r` + `_casemgmt.notes r` + program-domain + `CaseManagementView2Action.canReadIssueCode()` + `getActiveNotes()` + unconditional `filterNotes()`. Harden `PrescriptionManagerImpl.getLongTermDrugs()` to require patient-scoped `_rx r` + `isAllowedAccessToPatientRecord()`.
  - **Acceptance** — Compare consultation data with the same clinician’s chart for medications, allergies, active notes and issues. Verify the permitted sections remain usable and restricted sections return no clinical content.

- **Task 3.2 (`C4`) — Remove `programId == null / "0"` bypasses of `filterNotes()` across CaseMgmt**
  - **Files** — `src/main/java/io/github/carlos_emr/carlos/casemgmt/web/CaseManagementView2Action.java` (L1082, L1116–1120, L1177–1266, L1372–1396), `CaseManagementEntry2Action.java` (L907–921, L2510–2514, L3691–3700, L3792–3802).
  - **Change** — Use `ChartProgramContext.resolveForPatient` for an authorized patient loaded from a record, `resolve` for a chart request and `resolveForPrint` for printing. Always apply `caseManagementMgr.filterNotes(...)` and the patient’s program-domain checks, including `listNotes()`. Preserve the manager’s behaviour when programs are disabled.
  - **Acceptance** — Cover view, list, search, editor references, save, note history and issue history with programs enabled and disabled. Check missing, zero and active program contexts, and two chart windows. Extend `ChartProgramContextUnitTest`, `CaseManagementViewFilterUnitTest` and `CaseManagementNoteRoleFilterUnitTest`.

- **Task 3.3 (`H8`) — Enforce program-domain, module/CPP privileges & filters on all chart printing**
  - **Files** — `src/main/java/io/github/carlos_emr/carlos/casemgmt/web/EChartPrint2Action.java` (L123–257), `OscarChartPrinter.java` (L876–948), `CaseManagementEntry2Action.java` (L4304–4318), `RecordUxService.java` (L617–630), `CaseManagementPrint.java` (L368–498), `MeasurementPrint.java` (L82–155).
  - **Change** — Enforce program-domain access on `/OscarChartPrint`, `CaseManagementEntry?method=print`, and REST `/{id}/print`. Null-check `demographic` before headers in `EChartPrint2Action`. Gate every printed section on patient-scoped read rights (`_allergy`, `_rx`, `_prevention`, `_tickler`, `_dxresearch`, `_measurement`, `canReadIssueCode`). Allowlist `extPrint*` beans. Filter `currentIssues` with `filterIssues()`, call `filterNotes()` unconditionally, and exclude locked/archived/`Hide Cpp` notes on `printRx`-only `OMeds`.
  - **Acceptance** — Compare each print entry point against the permitted chart sections, including a medications-only print and an absent patient. Extend `CaseManagementPrintVisibilityIntegrationTest` and [the chart print workflow](../../../scripts/echart-print-playwright-checks.js).

- **Task 3.4 (`H9`, `M5`) — Program-domain gates on note writes/locks, ChartSpace CPP blocks, note copy & `DefaultNoteService`**
  - **Files** — `CaseManagementEntry2Action.java` (L253–332), `ChartSpaceBlockAction.java` (L164–217), `CppNoteBlockLoader.java` (L97–125), `EctIncomingEncounter2Action.java` (L448–458), `DefaultNoteService.java` (L136–340).
  - **Change** — Add program-domain checks in `requireNoteWriteAccess()`, `ChartSpaceBlockAction` (for `CppNoteBlockLoader`), and `EctIncomingEncounter2Action` (removing the `program_domain.show_echart` exemption for note copies). Call `filterNotes()` unconditionally in `CppNoteBlockLoader` and `EctIncomingEncounter2Action`. In `DefaultNoteService.findNotes()`, filter `group_note` by `reporter_caisi_role` + facility rules and gate `eform`/`invoice` entries on patient-scoped `_eform r` / `_billing r`.
  - **Acceptance** — Compare the timeline, CPP blocks, copied notes and editor against the same patient and role. A refused edit leaves the original note and its history unchanged. Repeat for whichever group-note and clinic settings remain after #7238.

---

## P1 · High-Impact Security Workstreams

### PR 4 · Inbox, Document, eConsult & Signed-Note Escalation Fixes (`H1`–`H7`)

- **Task 4.1 (`H1`) — Enforce DOC & non-HL7 lab authorization in inbox mutations**
  - **Files** — `CommonLabResultData.java` (L566–570, L1000–1023, L1108–1166), `ReportReassign2Action.java`, `SendMostResponProv2Action.java`, `ReportMacro2Action.java`, `ReportStatusUpdate2Action.java` (L178–238).
  - **Change** — In `routeSelection()`, add an explicit `DOC` branch acquiring the document lock and enforcing `requireStoredDocumentWriteAccess` + `requireQueueAccess` + `expectedPatient` check. In `updateReportChainInTransaction()`, `ReportStatusUpdate2Action.addComment()`, and `fileLabsChecked()`, enforce `requireStoredDocumentWriteAccess` for `DOC` and `LabPatientAccess` + patient-scoped `_lab w` for all non-DOC/non-HRM lab types (including `HL7`, `CML`, `MDS`, `BCP`, `Spire`, `ALPHA`, `TRUENORTH`).
  - **Acceptance** — Use `CommonLabResultDataFilingUnitTest` and transaction tests to cover filing, routing, comments and status changes for documents and lab formats. A failed authorization or stale assignment leaves all affected rows unchanged.

- **Task 4.2 (`H2`) — Prevent arbitrary `DOCUMENT_DIR` overwrite & enforce patient/OAuth scope in `importEconsult`**
  - **Files** — `ConsultationWebService.java` (L626–641), `ConsultationManagerImpl.java` (L416–436), `OtnEconsultConverter.java` (L43–80), `DocumentManagerImpl.java` (L599–639).
  - **Change** — Enforce `PatientApiAccess.require` (`_con w` + `_newCasemgmt.documents w`) and OAuth `document.write` scope. Generate collision-free filenames via `createUniqueDocumentFile()` (never overwriting files belonging to another demographic) and validate non-null binary content before opening output streams.
  - **Acceptance** — Import two consultations with identical attachment names and verify distinct contents and patient associations. Empty input, a refused import or failed persistence must leave no new file or partial document.

- **Task 4.3 (`H3`, `H4`) — Fix queue RBAC caller check (`searchProviderNo`) & `CombinePDF2Action` IDOR**
  - **Files** — `DmsInboxManage2Action.java` (L865–965), `InboxManagerImpl.java` (L129–188), `CombinePDF2Action.java` (L88–113).
  - **Change** — Evaluate `_queue.<qid>` against authenticated `loggedInInfo` (never `searchProviderNo`) and filter locked patients in `DmsInboxManage2Action` and `InboxManagerImpl`. In `CombinePDF2Action`, enforce `requireStoredDocumentReadAccess()` per `docNo`, return 400/404 for invalid/missing docs, and remove the `Cache-Control: cache, must-revalidate` / `Pragma: public` overrides.
  - **Acceptance** — Verify queue contents for the authenticated user and check that combining valid documents preserves ordering. A missing or excluded document must produce no partial PDF. Extend `DmsInboxManage2ActionUnitTest` and `CombinePDF2ActionUnitTest`.

- **Task 4.4 (`H5`, `H6`, `H7`) — Close signed-note vertical escalations & legacy encounter `_appointment r` exposure**
  - **Files** — `DbTicklerAdd2Action.java` (L270–305), `HealthTrackerUpdate2Action.java` (L151–183), `HealthTrackerSubmissionService.java` (L122–164), `ViewProviderEncounterPrint2Action.java` (L21–32), `ViewProviderEncounterSingle2Action.java` (L21–32).
  - **Change** — Require patient-scoped `_eChart w` + `_casemgmt.notes w` (+ `!note-read-only`) before persisting signed `CaseManagementNote` in `DbTicklerAdd2Action` (`writeToEncounter=true`) and `HealthTrackerSubmissionService`. In both legacy encounter gate actions, load `Encounter` and enforce patient-scoped `_eChart r` + `isAllowedAccessToPatientRecord(enc.getDemographicNo())`.
  - **Acceptance** — Test tickler and Health Tracker updates with and without encounter writes. Verify a permitted note is saved once, a restricted note is never created, and both encounter views agree on read access.

---

### PR 5 · Patient and record permissions (`H10`, `H12`, `H13`, `H14`, `H15`, `H18`, `H19`, `H20`)

Submit 5.1 and 5.2 separately. Split 5.2 by the four feature groups below. Review 5.3 separately for flowsheets, scheduling, waiting lists and billing. Separate the email and prescription changes in 5.4. Link the results for both halves of `H12` before closing it.

- **Task 5.1 (`H10`, `H12` REST) — Enforce `PatientApiAccess.require()` across REST clinical endpoints**
  - **Files** — `RecordUxService.java` (L365–437 — `getFullSummmary` + 8 aliases), `RxWebService.java` (L412–918 — plus require `"w"` and reload DTO in `recordPrescriptionPrint`), `AllergyManagerImpl.java` (L70–87), `PreventionManagerImpl.java` (L265–276, L514–540), `LabManagerImpl.java` (L101–205), `FormsService.java` (L129–330), `DemographicService.java` (L251–263, L859–870 — plus `"d"` on `DELETE /{id}`), `InboxService.java` (L75–149), `ConsultationWebService.java` (L203–220, L437–453, L602–614) & `ConsultationManagerImpl.java` (L186–223 — enforce `_con r` before `getConsultationCount` and exclude locked patients).
  - **Change** — Apply `PatientApiAccess.requireChart()` and the permission for the requested summary to the shared summary method and all eight aliases. Use the record’s actual patient for each read, count, print, write and delete.
  - **Acceptance** — Extend `RecordUxServiceUnitTest` and `DemographicServiceUnitTest`. Verify all eight aliases match the shared summary policy, lists and counts agree, and each write requires the correct operation. Include a permitted patient and a restricted patient.

- **Task 5.2 (`H12` Web) — Enforce `PatientRecordAccess.require()` across Web actions & gates**
  - **Files**
    - **Demographics** — `DemographicExtService2Action.java`, `DemographicUpdate2Action.java`, `ViewDemographicAudit2Action.java`, `ViewDisplayHealthCareTeam2Action.java`, `ViewManageHealthCareTeam2Action.java`, `ViewDisplayFirstNationsModule2Action.java`, `ViewManageFirstNationsModule2Action.java`, `SaveDemographicAccessory2Action.java` (+ set `da.setDemographicNo(...)` in `providersavedemographicaccessory.jsp:73`).
    - **eForms & Forms** — `ViewEFormShowData2Action.java`, `ViewEFormAddData2Action.java`, `AddEForm2Action.java`, `EformDataManagerImpl.java` (L106–118), `ViewForm2Action.java`, `Frm2Action.java`.
    - **Labs, Preventions & Receipts** — `ViewCumulativeLabValues2Action.java`, `ViewDisplayLabValue2Action.java`, `ViewLabBcReport2Action.java`, `AddPrevention2Action.java`, `PrintAppointmentReceipt2Action.java` (require `_appointment r` + `PatientRecordAccess`, drop per-request `System.setProperty`, encode `defaultPrinterName` for PDF JS).
    - **Ticklers, InboxHub, HRM, DxResearch & CDS** — `AddTickler2Action.java` (migrate to 2-arg `addTickler`), `ViewTicklerEdit2Action.java`, `EditTickler2Action.java` & `TicklerAttachmentService.java`, `LabDataController.java` & `CategoryData.java` (extend lockout/module/queue filters to `DOCUMENT_PATIENT` & `LAB_PATIENT`), `HRMModifyDocument2Action.java` (in `assignDemographic` check `HRMReportAccess.mayReadPatient` on target `patientId`), `dxResearchUpdate2Action.java` (load/verify `research.getDemographicNo()` before `PartialDate` mutation), `ViewDxResearch2Action.java`, `DSGuideline2Action.java`.
  - **Acceptance** — For each feature group, cover a successful view and save, an unavailable chart and an inconsistent patient association. Verify refused operations cause no document, attachment, clinical or billing changes.

- **Task 5.3 (`H13`, `H14`, `H15`, `H18`) — Object-level authz for flowsheets, appointments, waiting lists & ON billing**
  - **Files** — `FlowSheetCustom2Action.java` & `FlowSheetCustomizationService.java` (authorize `archiveMod` against loaded entity's actual scope/`providerNo`/`demographicNo` + lockout), `RecurringAppointmentService.java` & `appointmentgrouprecords.jsp` (`_appointment d` on `Group Delete` + `AppointmentPatientAccess`), `ViewEditAppointmentWrite2Action.java`, `AppointmentStatusTransitionService.java`, `appointmentaddrecordcard.jsp` (migrate writes to `ScheduleManager`, fix `"ned_time"` -> `"end_time"`), `WLWaitingListNameUtil.java` (verify `groupNo`), `WLAdd2WaitingList2Action.java` & `WLRemoveFromWaitingList2Action.java` (patient lockout + `isSelectable()`), `BillingCorrectionService.java` (share site/team/multisite authorization from `BillingOnCorrectionViewModelAssembler` on locked `BillingONCHeader1`, require `correctionVersion`).
  - **Acceptance** — Exercise each owner and site boundary, group deletion, recurring bookings, waiting-list eligibility and stale invoice versions. Use `RecurringAppointmentServiceIntegrationTest` and `AppointmentStatusTransitionServiceUnitTest`. Reconcile `H14` with #7221 before altering the booking transaction.

- **Task 5.4 (`H19`, `H20`) — Email recipient/fdid/password enforcement & Rx autocomplete scoping**
  - **Files** — `EmailSend2Action.java` (L183–206, L527–565), `EformDataManagerImpl.java` (L303–313), `EmailManager.java` (L491–562), `RxWriteScript2Action.java` (L850–893, L3015–3053), `DrugDaoImpl.java` (L631–639, L792–800), `prescript/util/RxUtil.java` (L4332–4379).
  - **Change** — Stage `fdid`/`deleteEFormAfterEmail` server-side with patient-ownership verification. Validate `receiverEmailAddress` against `emailComposeManager.getRecipients`. Require minimum non-blank password length server-side when encrypted. Scope Rx instruction autocomplete to curated templates (`CtlSpecialInstructions`) or the authorized patient/provider with escaped `LIKE` wildcards, `DISTINCT`, and `LIMIT`.
  - **Acceptance** — Verify the intended recipient, document ownership, encryption policy and deletion only after a successful send. For prescriptions, verify suggestions are authorized, distinct and bounded. Cover an empty result and ordinary punctuation.

---

### PR 6 · AuthN/MFA, PIN Hashing, Proxy IPs, SOAP `BookingWs` & Wet Signatures (`H21`–`H25`)

Submit 6.1–6.5 as separate changes. Keep migrations with their consumers and document upgrade, compatibility and rollback for persisted data. Coordinate 6.1 with the login changes in workstream 1 and 6.4 with workstreams 5 and 10.

- **Task 6.1 (`H21`) — Account-level MFA lockout, challenge caps & TOTP replay protection**
  - **Files** — `Login2Action.java` (L972–992, L1107–1125), `PendingMfaChallengeCache.java` (L57–62), Flyway migration adding `last_used_totp_step` (if not present).
  - **Change** — Apply account-level backoff and a limit on pending challenges. Record the last accepted time step atomically, including a defined initial state for existing accounts. Check migration order against the intended release and the work in #7219 and #7238.
  - **Acceptance** — Exercise first use after upgrade, simultaneous submissions, expiration and recovery after backoff. Only one submission can succeed in a time step. Verify separate accounts remain independent.

- **Task 6.2 (`H22`) — Salted BCrypt PIN hashing & fixed self-service PIN updates**
  - **Files** — `src/main/resources/carlos.properties` (L787, L1526), `Misc.java` (L791–804), `LoginCheckLoginBean.java` (L505–515), `providerupdatepassword.jsp` (L81–132).
  - **Change** — Migrate PIN verification/storage to `SecurityManager.encodePassword()` / `matchesPassword()` with transparent migration on successful login. Unify `providerupdatepassword.jsp` through a service method, guard `checkPasswordAgainstPrevious` with `if (passwordUpdateRequired)`, and rate-limit failed self-service checks.
  - **Acceptance** — Verify successful legacy migration, subsequent sign-in, a PIN-only update, unchanged password history, and rollback on a failed update. Confirm existing and new records are readable through the planned rollout.

- **Task 6.3 (`H23`) — Fix multi-header `X-Forwarded-For` & IPv6 proxy matching**
  - **Files** — `src/main/java/io/github/carlos_emr/carlos/app/XforwardHeaderFilter.java` (L134–153, L216–227).
  - **Change** — Collect all `super.getHeaders("X-Forwarded-For")` joined with `","` and canonicalize `trustedProxyIps` / `remoteAddr` via `InetAddress.ofLiteral()`.
  - **Acceptance** — Extend `XforwardHeaderFilterUnitTest` for IPv4 and IPv6, repeated headers, malformed input and direct connections. Confirm the expected client address in each supported deployment mode.

- **Task 6.4 (`H24`) — Fail-closed `SearchConfig` encryption & atomic `BookingWs` double-booking check**
  - **Files** — `SearchConfig.java` (L77, L416, L623–655), `BookingWs.java` (L170–211), `ScheduleManagerImpl.java` (L507–575), `AppointmentSearchManagerImpl.java` (L87), `AppointmentSearchDaoImpl.java` and `V1.0.59.83__appointment_search.sql`.
  - **Change** — Validate booking configuration, key availability and compatibility with existing records before accepting bookings. Keep the configuration cache thread-safe. Compare #7221 with the target first. Reuse its provider lock and availability logic if integrated. Otherwise validate the chosen provider, schedule and full time interval under a common lock through insertion. Apply the same status rules to search and confirmation. Preserve existing encrypted configuration across restart and key changes. Preserve intentional staff overlaps and report a failed transaction without a partial booking.
  - **Storage** — Include the [#6912](https://github.com/carlos-emr/carlos/issues/6912) booking prerequisite. Keep the existing provider rules and the 2018 column definitions. Classify the XML as operational data outside patient exports and restrict it in the reporting grants and Query by Example. Verify the ON and BC contracts and the OSCAR 19 transition hashes.
  - **Acceptance** — Run `AppointmentSearchManagerImplUnitTest` and `ScheduleManagerUnitTest` and `BookingConfirmationIntegrationTest`. Run `AppointmentSearchBookingIntegrationTest` on both Flyway schemas and check that pre-existing rules survive migration. Two competing confirmations for the same slot yield one booking. Cover cancellations, no-shows, custom statuses, overnight visits and clock changes. Verify configuration readback after restart and refusal of unusable configuration.

- **Task 6.5 (`H25`) — Session-bound CSPRNG wet signatures, immediate temp cleanup & DB encryption**
  - **Files** — `DigitalSignatureUtils.java` (L47–98), `SaveSignatureUpload2Action.java` (L101–271), `ImageRenderingServlet.java` (L249–306), `DigitalSignatureManagerImpl.java` (L215–257).
  - **Change** — Generate 128-bit `SecureRandom` `signatureRequestId` bound to creator `HttpSession` + `providerNo`. Store temp files under owner-only `0700`/`0600` temp dir. Enforce session ownership in preview & upload. Clean up temporary files in `finally` after processing. Enforce patient + module-matching write rights (`_con`/`_rx`/`_eform`). Encrypt bytes via `EncryptionUtils.encrypt` in `storeDigitalSignatureFromTempFileToDB()`.
  - **Acceptance** — Verify preview, authorized save, readback and cleanup after completion, expiry or failure. Ensure previously stored signatures remain readable during the transition and cancelled operations leave no new record.

---

### PR 7 · High, Medium & Low XSS / Output Encoding & Error Pages (`H26`, `M6`, `L3`, `L4`, `L5`)

- **Task 7.1 (`H26.1`) — Neutralize `boxover.js` `fadespeed` `setTimeout` eval & global `title` `innerHTML`**
  - **Files** — `src/main/webapp/share/javascript/boxover.js` (L53–76, L149–150, L210–218, L322), `SafeEncode.java` (L200–202).
  - **Change** — Replace string `setTimeout` calls with function callbacks, parse `fadespeed` via `parseFloat` bounded to `(0, 1]`, restrict `boxover.js` to an opt-in `data-boxover` attribute with `textContent`/sanitized rendering, and escape `[`/`]` in `SafeEncode.forTooltipText()`.
  - **Acceptance** — Exercise enabled tooltips and ordinary title text in the browser. Verify brackets and punctuation display literally, timing stays bounded and native titles remain usable.

- **Task 7.2 (`H26.2`, `H26.3`, `H26.4`, `H26.5`) — Close High reflected & stored XSS vectors**
  - **Files** — `EctDisplayAction.java` (L470–473), `LeftNavBarDisplay.jsp` (L126, L204, L316–321, L381–382, L473–486), `signatureControl.jsp` (L76–88), `AddEForm2Action.java` (L339–407), `EctDisplayEconsult2Action.java` (L81–148), `episodeList.jsp` (L128–133), `Episode2Action.java` (L163–170), `EctSelectMeasurementGroup2Action.java` (L71–138), `MeasurementGroupDSadd.jsp` (L58–85), `MeasurementGroupDSremove.jsp` (L58–105).
  - **Change** — Hex-validate `hC` (`^[0-9a-fA-F]{3}([0-9a-fA-F]{3})?$`) and switch `trackWindowString` to `SafeEncode.forJavaScriptAttribute()`. Construct `<img>`/`<iframe>` via DOM APIs + same-origin URL validation in `signatureControl.jsp` & `AddEForm2Action`. Encode `EctDisplayEconsult2Action` titles (+ `_con r` guard + `EctDisplayStoredTitleEncodingUnitTest`). Encode `episodeList.jsp` `code`/`codingSystem`/`status`. Enforce `_admin`/`_admin.measurements` + valid group name in `EctSelectMeasurementGroup2Action` and encode `MeasurementGroupDS*.jsp`.
  - **Acceptance** — Extend `EctDisplayStoredTitleEncodingUnitTest`. Verify consult titles, navigation colours, signature previews, episode fields and group names render correctly for authorized users, including punctuation and missing values.

- **Task 7.3 (`M6`, `L3`, `L4`, `L5`) — Encode remaining JSPs, allowlist quick-link URLs & retire/harden `500.jsp`**
  - **Files** — `printappointment.jsp` (L48–72 + null-coalesce), `appointmentprovideradminmonth.jsp` (L611–753), `UserPreferences.jsp` (L170), `TemplateFlowSheetPage.jspf` (L1027, L1038 + empty-array guard), `currentCodeList.jsp` (L84), `addappointment.jsp` (L1312) & `editappointment.jsp` (L1136) (`L3`), `ProviderPreferencesUIBean.java` (L344–356) & `appointmentFormsLinks.jspf` (L86–113) (`L4`), `struts-prescription.xml` (L49–52), `500.jsp` & `log_error.jspf` (`L5`).
  - **Acceptance** — Compile the affected pages. Exercise scheduling, preferences, templates and quick links with null fields, punctuation and a permitted link. Verify rejected links remain inactive and error pages preserve the intended status without diagnostic content.

---

### PR 8 · CSRF, HTTP Method Guards & Request Integrity (`H27`, `M1`, `M2`, `M3`, `M4`)

- **Task 8.1 (`H27`) — Keep mailbox navigation readable and require POST for changes**
  - **Files** — `EctAddShortMeasurement2Action.java` (L67–158), `MsgDisplayMessages2Action.java` (L217–251), `HttpMethodGuardFilter.java`.
  - **Change** — Require POST for bulk measurement writes, enforce patient-specific measurement permission and keep comments out of logs. Preserve GET for [mailbox tabs, sorting and pagination](../../../src/main/webapp/WEB-INF/jsp/messenger/DisplayMessages.jsp#L394-L455). Require POST and the existing CSRF protection for `btnDelete`, `btnRead` and `btnUnread`. In `HttpMethodGuardFilter` distinguish these mutations from page reads, or route the mutations to a dedicated POST action. Avoid a blanket POST rule for `DisplayMessages`.
  - **Acceptance** — Extend `MsgDisplayMessages2ActionTest` and [mailbox navigation tests](../../../scripts/messenger-mailbox-navigation.test.js). GET opens each mailbox and retains filters, order and page. Non-POST mutations return 405 without changes. Authorized POST performs each operation once. A refused measurement write leaves the record unchanged.

- **Task 8.2 (`M1`, `M2`, `M3`, `M4`) — Harden eReferral archival, schedule template settings, author attribution & note locks**
  - **Files** — `ConsultationWebService.java` (L643–664 — POST/GET split + fixed 500 error), `ScheduleTemplateCodeSetting2Action.java` (L81–88) + `scheduletemplatecodesetting.jsp` (L50–80, L204–207) + `picker.js` (L31–35 — non-localized keys, strict POST, color regex, DOM `textContent`), `TicklerWebService.java` (L407–416) + `TicklerManagerImpl.java` (L521–536 — authenticated author, no comment text in `LogAction`), `MsgDisplayDemographicMessages2Action.java` (L165–198 — DB-resolved sender name), `NotesService.java` (L1929–2046 — `_eChart`/`_casemgmt.notes` auth, session `providerNo`, bounded Caffeine cache).
  - **Acceptance** — Verify a read leaves referrals unarchived and a permitted archive succeeds once. Exercise template changes in two locales, confirm stored sender attribution, and check edit lock ownership and expiry across two clinicians.

---

### PR 9 · Transport, File/ZIP/Cache/HL7 Security & Backup Hygiene (`H28.1`, `H28.2`, `H28.6`, `H28.7`, `H28.8`, `M7`, `M9`, `M10`, `M11`, `L1`, `L2`)

- **Task 9.1 (`H28.1`, `H28.2`) — SMTP TLS hostname check & `dhir/submit` Struts stack restoration**
  - **Files** — `SMTPEmailSender.java` (L246–264 — add `mail.smtp.ssl.checkserveridentity=true`, `TLSv1.2 TLSv1.3`, and 30s timeouts), `struts-integration.xml` (L130–136 — remove standalone `<interceptor-ref name="httpMethod">` so `carlosDefaultStack` applies), `SubmitImmunization2Action.java` (`@HttpPost`), `dhirSubmission.jsp` (L111–521 — move outbound HTTP to action/service with try-with-resources, HTTPS validation, null guards, real client keystore if mTLS required).
  - **Acceptance** — Use local test doubles for email and DHIR. Verify valid configuration succeeds, transport failure and timeouts produce safe errors, connections close and a refused submission makes no outbound call.

- **Task 9.2 (`H28.6`, `H28.7`, `H28.8`) — HL7 PHS/STAR fail-closed & PHI logs, zip bomb limits & `QueueCache` thread safety**
  - **Files** — `integration/hl7/handlers/upload/PhsStarHandler.java` (L64–88 — fail closed when `DOCUMENT_DIR` empty via `resolveConfiguredDirectory`), `BasePhsStarHandler.java` (L231–246 — remove PHI debug logs), `handlers/PhsStarHandler.java` (L121–123 — remove MRN from `HL7Exception`), `zip.java` (L139–174 — enforce entry-count/byte limits via `ImportZipInputStream` and skip `entry.isDirectory()`), `QueueCache.java` (L121–206) & `RuleBaseFactory.java` (L172 — replace hand-rolled rotating `HashMap[]` + `Timer` with Caffeine or properly synchronized buckets + `close()`).
  - **Acceptance** — Check an ordinary import, missing storage and archive limits with synthetic fixtures. A rejected file leaves no partial data or clinical log content. Extend `QueueCacheUnitTest` for concurrent refresh, eviction and shutdown.

- **Task 9.3 (`M7`, `M9`, `M10`, `M11`, `L1`, `L2`) — Schedule privacy & document/eForm/fax/backup hygiene**
  - **Files** — `appointmentprovideradminmonth.jsp` (L602–713 — team/site/restriction check on single-provider `else` branch), `AddEForm2Action.java` (L548–555, L685–696 — delete temp PDFs in `finally`), `FrmPDFServlet.java` (L223–248), `FrmCustomedPDFServlet.java` (L487), `PrintLabs2Action.java` (L108), `FrmXmlUpload2Action.java` (L112 — `Cache-Control: no-store` + `createSecureTempFile`), `DelImage2Action.java` (L83–105 — `validatePathComponent` + `isRegularFile` + `EFormImagePublicationLock`), `AddEditDocument2Action.java` (L284–294 — `requireQueueAccess`), `DocumentUpload2Action.java` (L98–100 — dispatch upload-preference methods), `BackupDownload.java` (L51–88 — `backup_path` only + `LogAction` audit), `ManageFaxes2Action.java` (L330–346 — `23:59:59.999`).
  - **Acceptance** — Exercise a permitted and a restricted schedule, document queue changes, upload preferences, backup audit and fax day boundaries. Check temporary file cleanup on success and failure and verify PDF responses use the configured cache policy.

---

## P2 · Clinical workflows, billing and integrations

### PR 10 · Demographics, Phone Review & Quick-Booking Scheduling Correctness (`M16`, `M17`, `M18`, `M19`)

- **`M16`** (`Contact2Action.java:1270–1358`) — Move `specialty` & `providerFormattedName` inside loop + add DAO null guards.
- **`M17`** (`DemographicService.java:560–578`) — Allocate a separate `ArrayList` for `rosterStatusList` so `patientStatusList` is preserved.
- **`M18`** — Correct the Master Record quick-booking calculation in `edit-view.jsp:874–946`. Align with #7221 and `H14`/`H24`. Reject missing or invalid timecodes. Check the entire requested duration, including partial intervals and the final slot. Calculate the end time from the duration with hour rollover. Reuse the booking rules for uppercase `C`, `CS`, `CV`, `D` and `N` and preserve custom status behaviour.
- **`M19`** (`PhoneReviewDao.java:90–105`) — Join `information_schema.TABLES` with `TABLE_TYPE = 'BASE TABLE'`.

**Acceptance**

- In `Contact2ActionUnitTest` and `DemographicServiceUnitTest` verify consecutive contacts do not inherit fields and different patient and roster statuses survive serialization.
- Compare quick-booking with confirmation for a partial interval, a visit crossing the hour, a full final slot, insufficient remaining time and an empty schedule. Check a cancelled appointment and a lowercase custom status.
- In `PhoneReviewDaoMariaDbIntegrationTest` verify a base table is included and a view with the same candidate columns is excluded.

### PR 11 · Billing, Reporting & Clinical Workflow Correctness (`M20`, `M21`, `M22`, `M23` clinical, `L6`, `L9`, `L10`, `L12`)

- **`M20`** (`BillingReProcessBill2Action.java:353–386`) — Preserve BC private fee schedule override + parse with `BigDecimal`.
- **`M21`** (`BillingCorrectionService.java:405–493`, `UpdateBillingOnCorrection2Action.java`, `AddThirdPartyPayment2Action.java`) — Null-safe `submit`, non-empty `paymentTypes`, post-commit `correctionModel` re-assembly.
- **`M22` / `L10`** (`EFormReportToolManagerImpl.java`, `EFormReportToolDaoImpl.java`) — Restore `@Transactional`, check `"w"` in `populateReportTable`, null-guard `remove()`, reset `eft_latest = 0` in `markLatest()`.
- **`M23` (clinical)** — Check the minimum in `Flowsheet2Action:414` and enable the intended template in `MeasurementTemplateFlowSheetConfig:399`. In `PreventionManagerImpl` publish an immutable prevention type snapshot and respect the `getPreventionTypeList()` return contract. Keep this separate from the stop-sign cache in `H28.4`. Use `containsKey` in `RxSessionBean:507` and persist the update in `lab/CA/BC/report.jsp:82–91`.
- **`L6` and `L9`** — Verify the callers of `DashboardManagerImpl.toggleIndicatorActive` before removal or correction. Narrow exception handling in `RxManagerImpl:107–113`.
- **`L12`** — The [`V1.0.12__portable_billing_filename_unique_indexes.sql`](../../../database/mysql/migration/on/V1.0.12__portable_billing_filename_unique_indexes.sql) declares both unique filename indexes from the frozen `update-2026-05-03` script. Verify the resulting indexes on fresh and upgraded databases. Leave the historical scripts and published migration unchanged.

**Acceptance**

- Exercise BC private fee overrides and exact decimals in `BillingReProcessBill2ActionUnitTest`. For Ontario cover an empty payment list, a stale correction, commit and rollback. Confirm the view reflects committed data only. If display fails after commit, offer a read-only reload and retain the saved payment claim.
- In `EFormReportToolManagerUnitTest` and a database test, verify report refresh is atomic and only the current revision is marked latest. Exercise missing records, simultaneous type-list reads, flowsheet limits, Rx lookups, dashboard state and BC lab persistence.
- For `L12` confirm both indexes have the expected single unique column, existing rows survive upgrade and the migration checksum matches the [release inventory](../../../scripts/flyway-released-migrations.txt).

### PR 12 · Integrations, Core Utilities, HL7 A04 & MCEDT (`M12`, `M13`, `M14`, `M15`, `M24`, `L7`, `L8`, `L11`)

- **`M12`** (`OntarioMD.java:67–91`, `OntarioMDRedirect.jsp:67–68`) — XML-safe SOAP construction, HTTP timeouts, null guard.
- **`M13`** (`OscarJobUtils.java:60–85, 185–186`) — `DbConnectionFilter.releaseAllThreadDbResources()` wrapper + `Class.forName(..., false, ...)` + `isAssignableFrom`.
- **`M14`** (`HL7A04Data.java:196–247, 381–388`) — Swap PV1-7 family/given names, `HH` format, unique filename/MSH-10 with `CREATE_NEW` UTF-8, `LogSafe.exceptionTrace`.
- **`M15`** (`JDBCUtil.java:104–116`) — Remove double `Encode.forXml` inside `doc.createTextNode(...)` + validate XML NCNames.
- **`M24` / `L11`** (`User2Action.java`, `DelegateFactory.java`, `integration/mcedt/mailbox/Info2Action.java`, `updateUpload.jsp`, `autoDownload.jsp`) — Call `refreshDelegates()` on password change, `ConcurrentHashMap`, remove `System.gc()`, encrypt password at rest, reset pagination when the service, resource type or status changes or has no prior value, populate `updateUpload.jsp:88`, use `"0".equals(resourceID)`.
- **`L7` / `L8`** — Retire or harden unused `Doc2PDF` HTTP fetch helpers (`L7`). Use constant-time `MessageDigest.isEqual` + `UTF_8` in `Deprecated_SHA_PasswordEncoder` (`L8`).

**Acceptance**

- Use `JDBCUtilUnitTest` and an OntarioMD stub to round-trip XML text once and cover empty input and timeout. Confirm scheduled jobs release database resources after success and failure.
- Extend `HL7A04DataSaveUnitTest` to check field order, a time after noon, UTF-8 characters and two records emitted in the same second with distinct identifiers and files.
- Check MCEDT paging with unchanged filters and with a new billing number, resource type or status. Verify independent results in two tabs. Confirm a configuration change refreshes delegates. Verify supported document conversion and legacy password comparison fixtures remain compatible.

## Mixed priority · Retirement and packaging

Schedule the High items below with P1. Track the remaining items with P2 and verify each independently.

### PR 13 · PMmodule and CAISI retirement checks (`H16`, `H17`, `M8`, `M23` PMmodule)

[#7211](https://github.com/carlos-emr/carlos/issues/7211) is limited to the effective `caisi` preference. Keep its reload, override, fresh install and upgrade checks separate. [#7238](https://github.com/carlos-emr/carlos/pull/7238) landed. [The retirement record](https://github.com/carlos-emr/carlos/blob/codex/7239-programs/docs/clinical-program-retirement-checks.md) covers the six removed classes and the retained choice. Verify the remaining supported flows on the integrated release.

- **`H16`** — If `StaffManager2Action.java:130–180,330–405` remains, require administrative write permission, `UserAdminTargetValidator` and facility scoping for staff and role changes.
- **`H17`** — If `ClientManager2Action.java:127–174,379–488` remains, require POST and verify the actual referral, patient and program against the signed-in clinician. Test the default `program=off` configuration as well as supported program-enabled configurations.
- **`M8`** — Check `ProgramManager2Action`, `ProgramManagerView2Action` and both provider preferences separately. The reviewed PR removes the `CURRENT_PROGRAM_ID` update in `providercontrol.jsp` but retains [`case_program_id` in `providerupdatepreference.jsp`](https://github.com/carlos-emr/carlos/blob/72b849fd30a190f1221a652dc0ab041cc658a5d3/src/main/webapp/WEB-INF/jsp/provider/providerupdatepreference.jsp#L114-L116). Validate a retained choice against the provider’s active programs or document removal of the preference and its consumers.
- **`M23` (PMmodule)** — Verify removal of `ClientRestrictionManagerImpl` and `WaitlistDaoImpl` independently. If retained, check `asOfDate <= endDate` and positional query parameters. The clinical portion stays in workstream 11.

**Acceptance**

- For each removed component show the integrated commit, absence of the old mapping or registration, and the result for any replacement. Test permitted and refused edits for retained components, date boundaries for restrictions and parameterized waitlist lookups.
- Confirm login, provider role selection, saved preferences, chart visibility and printing still work after installation and upgrade. Re-run the applicable checks from workstreams 1 and 3. Keep each residual item open until tested.

### PR 14 · Debian Packaging, O19 Migration Manifest & Maintainer CI Supply-Chain Patch (`H28.9`, `H28.10`, `M25`, `M26`)

- **`H28.9`** — In `debian/carlos-emr.postinst:2816–2823` distinguish an explicitly requested first installation from an upgrade. Use `debian/carlos-emr.config:17–30` and `debian/assets/bin/carlos-emr-cert:209–258` to respect the effective TLS mode. Preserve manually managed certificates through upgrade and renewal.
- **`M25`** — In `scripts/migration/o19/overrides_props.py:150–153,384–396` classify `PGP_BIN`, `PGP_CMD` and `PGP_ENV` as `deploy-owned`. Carry `consultation_indivica_attachment_enabled`, `health_tracker`, `eform_generator_indivica_print_enabled`, `eform_generator_indivica_fax_enabled` and `eform_generator_indivica_signature_enabled`. Regenerate `o19map_props.json` and `o19_preflight.json`. In `debian/carlos-emr.postrm:95,218–229` read `O19_DBNAME` before removing `carlos-emr.env`.
- **`H28.10` & `M26` (Maintainer-Applied `.github/workflows/` Patch)**
  - `.github/workflows/pmd.yml` (L88–110) — Verify pinned SHA-256 of `pmd-dist-7.13.0-bin.zip`, drop broad prefix `restore-keys`, restore read-only on PRs.
  - `.github/workflows/deb-packages.yml` (L112–118) — Verify pinned SHA-256 of `gh` `.deb` release asset (or keyring) instead of unverified external apt keyring.
  - `.github/workflows/dependency-submission.yml` (L57–83) — Add `persist-credentials: false` and job-scoped `contents: write`.
  - `.github/workflows/semgrep.yml` (L171, L178) — Add fork-PR guard to both `upload-sarif` steps.
  - `.github/workflows/dco-check.yml` (L467, L523) — Restrict both `jq` comment matches to `.user.login == "github-actions[bot]"`.

**Acceptance**

- Test fresh install, upgrade and renewal with manual, self-signed and ACME configurations in disposable environments. Compare the effective mode and manual certificate contents before and after. Test purge reporting with default and custom database names.
- Run the O19 generator and integrity tests with the [pinned CLI](../../../debian/carlos-ctl.pin). Verify all eight property decisions, regenerated JSON and a repeat generation with no drift.
- Track the five workflow patches separately from Debian delivery. Record the maintainer commit and relevant CI outcomes for each change, including fork and same-repository PRs. Keep unapplied patches open.
