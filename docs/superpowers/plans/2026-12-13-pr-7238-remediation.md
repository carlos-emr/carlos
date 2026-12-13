# Agent Handoff & Remediation Plan — CARLOS PR #7238 (`72b849fd3`)

- **Repository:** `carlos-emr/carlos`
- **Pull Request:** [#7238](https://github.com/carlos-emr/carlos/pull/7238) (*Retire CAISI, PMmodule & Facility; port Clinical Programs, Waitlist & Clinic Messages*)
- **Head Branch:** `feat/retire-caisi-port-clinical-programs` (reviewed at `72b849fd30a190f1221a652dc0ab041cc658a5d3`)
- **Base Branch:** `release/2026.08` (`c991fbe6fa45d4d9b1aca478ba0a9fd273e59514`)
- **Related Issues:** `#7211`, `#5383`, `#6939`
- **Review Status:** Completed 4 review passes (initial audit + Passes 1–3 + adversarial plan review). This plan incorporates all adversarial corrections and verified CI failure root causes.

---

## Live CI Snapshot on `72b849fd3` (Before Starting)

| Job | Status | Exact Root Cause (Verified) |
|---|---|---|
| `ci-validation` | **FAIL** | 3 failures: (1) `test_ci_browser_fixtures.py` (`facility-disable-browser-checks` `sourceSha256` & `requiredCases` stale in `docs/testing/release-2026.08-ci-browser-fixtures.json`), (2) `test_jsp_directive_prefixes.py:90-101` (`LEGACY_HTML_TAGS = {}` broke hardcoded `PMmodule/Admin/ProgramEdit/queue.jsp` test), (3) `test_run_cds_native_tier.py` (deleted `CdsReportFormJspRegressionTest` still in `scripts/ci/cds-coordinated-test-classes.json:430`) |
| `Evidence adapters and reviewed matrix` | **FAIL** | Same 3 failures in `scripts/ci` Python unit tests |
| `native-contracts` & `CDS transfer / {export,import,shared}` | **FAIL** | Deleted `CdsReportFormJspRegressionTest` still in `scripts/ci/cds-coordinated-test-classes.json:430` (`ValueError: Reviewed CDS test is missing or ambiguous`) |
| `Debian Python regressions` | **FAIL** | 2 failures in `scripts/migration/o19/tests/test_generator.py`: `o19map_schema.json` `PHONE_CONVERSION` (stale after removing `Facility`/`Program` from `PhoneFields.java`) and `PRIMITIVE_COLUMNS` (stale after deleting `Facility.java`) |
| `MariaDB DAO integration tests` | **FAIL** | 5 errors / 3,491 tests: `LookupDaoIntegrationTest.shouldCountOnlyLiteralOrganization_whenCodeContainsSqlMetacharacters[1..5]` — `Table '...program_queue' doesn't exist` (deleting `ProgramQueue.hbm.xml` removed DDL while `LookupDaoImpl.getCountOfActiveClient()` still queries `program_queue`) |
| `H2 unit and integration tests` | **FAIL** | **57,144 run: 120 Failures, 63 Errors across 35 distinct test classes** (job `151215785367`) — full class-by-class breakdown in Phase 5.1 below |
| `Ubuntu 26.04 installed smoke (on/bc)`, `Build and analyze` | **IN PROGRESS** | Check outcomes before pushing final commit |
| `build`, `jspc`, `flyway-baseline (on/bc)`, `PMD`, `SpotBugs`, `Semgrep`, `nginx / ModSecurity / CRS regressions` | **PASS** | Keep green (do not touch ModSecurity exclusions without live CRS verification) |

---

## Sequencing Rules (Read Before Editing)

```mermaid
flowchart LR
    P1["Phase 1: SQL, Locks & TX"] --> P2["Phase 2: Security, PHI & Multisite"]
    P2 --> P3["Phase 3: CDS & Messenger"]
    P3 --> P4["Phase 4: Nginx & Test DDL"]
    P4 --> P5["Phase 5: Unit & Playwright Tests"]
    P5 --> P6["Phase 6: Regenerate Contracts, Manifests & Floors"]
```

1. **Always run Phase 6 last.** Phase 1.1 modifies `V1.0.59.79` (which changes `migration_sha256` → `on.json`/`bc.json` SHA-256 → `o19-pre-copy-transitions.json` & `source-catalogue.json` `physicalContractSha256`), and Phases 1–4 modify Java files (which change `sourceBlob` in coverage floors and `reviewedImplementationSha256` in `docs/cds-spec-review.json`).
2. **First step on checkout:** Check completed logs of `H2 unit and integration tests` (`gh api --allow-escape-sequences repos/carlos-emr/carlos/actions/jobs/151215785367/logs`) and `Ubuntu 26.04 installed smoke` (`49156680617`) so any additional failures are folded into Phase 5 in the same pass.

---

## Phase 1 — Database Migration, Concurrency & Transaction Integrity

### 1.1 Fix duplicate-row overwrite bug in `V1.0.59.79`
- **File:** `database/mysql/migration/common/V1.0.59.79__migrate_facility_flags_to_system_preferences.sql` (lines 25–78)
- **Bug:** All four `INSERT INTO SystemPreferences ... SELECT ..., MAX/MIN(...) FROM Facility f WHERE ... AND NOT EXISTS (SELECT 1 FROM SystemPreferences WHERE name = ...)` statements use ungrouped aggregates without `HAVING COUNT(*) > 0`. When a row already exists in `SystemPreferences`, MariaDB still emits 1 row with `NULL` → `COALESCE` default + `NOW()`. Because `SystemPreferences` has no `UNIQUE` key on `name` and `SystemPreferencesDaoImpl.findPreferenceByName()` orders by `ORDER BY sp.updateDate DESC, sp.id DESC`, any pre-existing setting (or re-running `V1.0.59.79` via `.devcontainer/db/scripts/populate_db.sh`) is silently overwritten by a duplicate row.
- **Exact Fix:** Append `HAVING COUNT(*) > 0` to all four `INSERT ... SELECT` statements (or wrap the `Facility` aggregate in a derived table and place `WHERE NOT EXISTS (...)` on the outer query). Verify compatibility with MariaDB `ONLY_FULL_GROUP_BY` and H2.

### 1.2 Fix Hibernate L1-cache stale read AND lock-before-auth in `ProgramReferralManagerImpl.transitionReferral()`
- **Files:**
  - `src/main/java/io/github/carlos_emr/carlos/commn/dao/ClinicalProgramReferralDao.java` & `ClinicalProgramReferralDaoImpl.java`
  - `src/main/java/io/github/carlos_emr/carlos/programs/service/ProgramReferralManagerImpl.java` (lines 350–380)
- **Bug:** `transitionReferral()` currently calls `referralDao.find(referralId)` (hydrating `ClinicalProgramReferral` into Hibernate's L1 cache with pre-lock `status`), then `programDao.findForUpdate(...)`, then `referralDao.findForUpdate(referralId)` (`entityManager.find(..., PESSIMISTIC_WRITE)`). Because the entity is already managed, Hibernate upgrades the lock **without refreshing cached fields**, leaving `status` stale under concurrent transitions. Also, pessimistic locks are acquired before RBAC/site/patient authorization.
- **Adversarial Guardrail:** Do **not** call `programDao.find(programId)` before `programDao.findForUpdate(programId)` — that would introduce the exact same L1-cache stale-read bug on `ClinicalProgram` (e.g., concurrent `deactivateProgram()`).
- **Exact Fix:**
  1. Add a scalar projection query in `ClinicalProgramReferralDao` (e.g., `findAuthProjection(Integer referralId)` using JPQL `SELECT r.programId, r.demographicNo, p.siteId, p.confidential FROM ClinicalProgramReferral r, ClinicalProgram p WHERE r.id = :id AND p.id = r.programId`) so **neither** entity enters Hibernate's L1 cache.
  2. Authorize program site scope, confidential staff membership, and patient access (canonical head + stored demographicNo) against the scalar projection **before** acquiring any `FOR UPDATE` locks.
  3. Acquire locks in strict parent-before-child order: `programDao.findForUpdate(programId)` (when `"enroll"`, else `programDao.find(programId)`), then `referralDao.findForUpdate(referralId)` (fresh current read because neither entity was in L1 cache; as defense-in-depth, `findForUpdate` may also `entityManager.refresh` if `entityManager.contains(entity)`).
  4. Re-verify `canAccessProgramQueue` and `canAccessPatient` against the locked entities before mutating state.

### 1.3 Fix premature `PROPAGATION_REQUIRES_NEW` Tickler commit/completion
- **Files:**
  - `src/main/java/io/github/carlos_emr/carlos/commn/dao/ClinicalProgramReferralDao.java` & `ClinicalProgramReferralDaoImpl.java`
  - `src/main/java/io/github/carlos_emr/carlos/programs/service/ProgramReferralManagerImpl.java` (lines 315–338, 470–484, 951–1012)
- **Bug:** `maybeCreateReferralTickler()` and `maybeCompleteReferralTickler()` execute in `PROPAGATION_REQUIRES_NEW` *before* outer commit while holding Connection #1 + InnoDB `FOR UPDATE` locks. Outer rollback leaves orphaned Ticklers or permanently completes (`STATUS.C`) an active referral's Tickler; under DBCP saturation, holding Connection #1 while waiting for Connection #2 deadlocks the pool.
- **Adversarial Guardrails:**
  - `TransactionSynchronization.afterCommit()` runs with **no active transaction**, and any uncaught `RuntimeException` thrown from `afterCommit()` still propagates out of `commit()` after the referral already committed!
  - `@Transactional` integration tests that roll back will never run `afterCommit()`, so add explicit unit/non-rollback test coverage.
- **Exact Fix:**
  1. Add a helper `runAfterCommitBestEffort(Runnable work)` that registers a `TransactionSynchronization` when `TransactionSynchronizationManager.isSynchronizationActive()` is `true` (otherwise runs inline when no transaction synchronization is active, preserving existing unit tests).
  2. Inside `afterCommit()`, wrap the entire body in `try { runInIsolatedTransaction(...); } catch (RuntimeException ex) { logger.warn(...); }` so post-commit failures are strictly non-fatal and run in a fresh short-lived `PROPAGATION_REQUIRES_NEW` transaction after Connection #1 is released.
  3. For `referPatient()`, perform the `_tickler:w` check up front, capture immutable values (`referralId`, `canonicalDemographicNo`, `programName`, `assignedProviderNo`, `priority`, `creatorProviderNo`), and in `afterCommit()` create the Tickler and link it via a conditional update query (`UPDATE ClinicalProgramReferral r SET r.ticklerId = :tid WHERE r.id = :id AND r.ticklerId IS NULL`).
  4. For `transitionReferral()`, perform `_tickler:u` check up front and run `ticklerManager.updateStatusIfCurrent(..., STATUS.A, STATUS.C)` in `afterCommit()`.

### 1.4 Guard `ClinicalProgramManagerImpl.addStaff()` against concurrent unique-key collisions
- **File:** `src/main/java/io/github/carlos_emr/carlos/programs/service/ClinicalProgramManagerImpl.java` (lines 238–277)
- **Exact Fix:** Lock the parent program via `programDao.findForUpdate(programId)` before checking/persisting `ClinicalProgramStaff`, and wrap `staffDao.persist(member)` in `try { ... } catch (DataIntegrityViolationException | PersistenceException ex)` throwing `IllegalStateException("Provider is already assigned to this clinical program.", ex)`.

---

## Phase 2 — Security, Authorization, Privacy/PHI & Multisite Hardening

### 2.1 Eliminate confidential membership & staff-roster oracles in `referPatient()` & `ProgramReferral2Action`
- **Files:**
  - `src/main/java/io/github/carlos_emr/carlos/programs/service/ProgramReferralManagerImpl.java` (lines 212–325)
  - `src/main/java/io/github/carlos_emr/carlos/programs/web/ProgramReferral2Action.java` (lines 90–115)
- **Bug:** `referPatient()` runs `findActiveByProgramAndDemographics` (unique error `CONFIDENTIAL_REFERRAL_ERROR`) and `staffDao.isActiveStaff(programId, assignedProviderNo)` **before** validating `priority`, `reason` length, and `notes` length, creating zero-side-effect, unaudited membership and staff-roster oracles. Furthermore, `ProgramReferral2Action.refer()` inspects `created.getStatus()` (`ENROLLED` vs `WAITLISTED`), which would leak existing status if a duplicate returned the existing entity.
- **Exact Fix:**
  1. Move all pure input validation (`priority`, `reason` length ≤ 255, `notes` length ≤ 4000, `assignedProviderNo` length ≤ 6) **before** any DB query on `existing`, capacity, or staff.
  2. For `confidentialNonStaff`:
     - Reject or ignore explicit `assignedProviderNo` before checking `staffDao.isActiveStaff(...)` (route to program's `defaultLeadProviderNo` if active confidential staff, else `null`).
     - Suppress over-capacity prompts/errors (enqueue to waitlist if `waitlistEnabled`, else enroll without leaking headcount).
     - When `existing != null` (or on `uk_cpr_one_active` collision), do **not** throw `CONFIDENTIAL_REFERRAL_ERROR` and do **not** mutate `existing`; instead write an audit entry `LogAction.addLogSynchronous(loggedInInfo, "ClinicalProgramReferral.duplicateSuppressed", "programId=" + programId + ",demographicNo=" + canonicalDemographicNo)` and return a **synthetic** (non-persisted) `ClinicalProgramReferral` whose `status` depends solely on `program.isWaitlistEnabled() ? STATUS_WAITLISTED : STATUS_ENROLLED` (never on `existing.getStatus()`).
  3. In `ProgramReferral2Action.refer()`, when the selected program is confidential and the caller is not active staff (or unconditionally for confidential programs), display a neutral confirmation message: `"Referral request submitted for review."`

### 2.2 Enforce multisite provider scoping & provider existence validation
- **Files:**
  - `src/main/java/io/github/carlos_emr/carlos/programs/service/ProgramAccessService.java` (add `getSelectableProviders(LoggedInInfo)` & `isProviderInSiteScope(...)`; note: remove the now-unused `ProviderSiteDao` constructor parameter if safe or keep signature compatible with tests)
  - `src/main/java/io/github/carlos_emr/carlos/programs/service/ClinicalProgramManagerImpl.java` (inject `ProviderDao` via constructor or `@Autowired(required = false) setProviderDao(...)` — note `ProgramReferralManagerImpl` already has `ProviderDao`!)
  - `src/main/java/io/github/carlos_emr/carlos/programs/service/ProgramReferralManagerImpl.java`
  - `src/main/java/io/github/carlos_emr/carlos/programs/web/{ProgramAdmin2Action,ProgramReferral2Action,ProgramWaitlist2Action}.java`
- **Adversarial Guardrail (`"All Clinics"` programs):** Do **not** reject referrals when `usedDefaultLead == true` on an `"All Clinics"` (`siteId == null`) program whose `defaultLeadProviderNo` belongs to another site!
- **Exact Fix:**
  1. Add `ProgramAccessService.getSelectableProviders(LoggedInInfo)` returning `providerDao.getActiveProviders()` filtered by `getSiteCoProviderNos(callerProviderNo)` when `isSiteRestricted(loggedInInfo)` is `true`. Use it in `ProgramAdmin2Action:270`, `ProgramReferral2Action:142`, and `ProgramWaitlist2Action:96`.
  2. Validate provider existence + active status (`provider != null && "1".equals(provider.getStatus())`) in `saveProgram()` (`defaultLeadProviderNo`), `addStaff()` (`providerNo`), and `referPatient()` (explicit `assignedProviderNo`).
  3. Enforce site scope on providers:
     - In `saveProgram()` / `addStaff()`: if `isSiteRestricted(loggedInInfo)` is `true`, provider must be in `getSiteCoProviderNos(caller)`; if `effectiveSiteId != null` (site-scoped program in multisite mode), provider must belong to `effectiveSiteId` (via `siteDao.getActiveSitesByProviderNo(providerNo)`).
     - In `referPatient()`: enforce caller site co-provider scope on **explicitly submitted** `assignedProviderNo` when `isSiteRestricted(loggedInInfo)`; when `usedDefaultLead == true`, if the default lead is inactive or outside a site-scoped program's site, fall back to `null` instead of blocking the referral.

### 2.3 Fix cross-site name/status enumeration (`inactiveSelectedSite` & pre-scope `siteDao.getById`)
- **Files:**
  - `src/main/java/io/github/carlos_emr/carlos/managers/ClinicMessageManagerImpl.java` (lines 150–185)
  - `src/main/java/io/github/carlos_emr/carlos/programs/service/ClinicalProgramManagerImpl.java` (lines 145–175)
  - `src/main/java/io/github/carlos_emr/carlos/www/ClinicMessage2Action.java` (lines 149–167, 224–241)
  - `src/main/java/io/github/carlos_emr/carlos/programs/web/ProgramAdmin2Action.java` (lines 182–186, 251–268)
- **Exact Fix:**
  1. In both `saveMessage()` and `saveProgram()`, execute the `isSiteRestricted` / `verifyAdminSiteScope` check on `effectiveSiteId` **before** calling `siteDao.getById(effectiveSiteId)`.
  2. In `ClinicMessage2Action.populateFormContext()` and `ProgramAdmin2Action.populateEditViewAttributes()`, only populate `inactiveSelectedSite` when `!isSiteRestricted` or when `selectedSiteId` comes from a verified, already site-authorized persisted entity (pass a `boolean allowInactiveSiteLookup` flag—`true` on `edit()`, `false` on failed `save()` when `isSiteRestricted` is `true`).

### 2.4 Close patient-scoped privilege, merged-chart, confidential-display, and action-layer RBAC gaps
- **Files:**
  - `src/main/java/io/github/carlos_emr/carlos/programs/service/ProgramAccessService.java`
  - `src/main/java/io/github/carlos_emr/carlos/programs/service/ProgramReferralManagerImpl.java`
  - `src/main/java/io/github/carlos_emr/carlos/programs/service/{ClinicalProgramManager,ClinicalProgramManagerImpl}.java`
  - `src/main/java/io/github/carlos_emr/carlos/programs/web/{ProgramAdmin2Action,ProgramReferral2Action,ProgramWaitlist2Action}.java`
  - `src/main/webapp/WEB-INF/jsp/programs/programReferralForm.jsp`
- **Exact Fixes:**
  1. **Action-layer `SecurityInfoManager` + `requirePost()` ordering (fixes all 24 `MutatorActionGetRejectionContractUnitTest` runs):**
     - Inject `private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);` in `ProgramAdmin2Action`, `ProgramReferral2Action`, and `ProgramWaitlist2Action`.
     - Check privileges via `securityInfoManager.hasPrivilege(...)` directly in the action **before** `requirePost()` (`_admin` checked first before `_admin.programs` in `ProgramAdmin2Action` so `assertDeclaredPrivilegeWasCheckedIfAuthWasReached` passes), and do **not** call `clinicalProgramManager` or `referralManager` before rejecting non-POST mutators with HTTP 405. Keep manager-layer privilege checks as defense-in-depth.
  2. **Patient-scoped `_program$<demoNo>` & `_demographic:r` enforcement:**
     - `SecurityInfoManager.PrivilegeSnapshot` already supports `hasPrivilege(String objectName, String privilege, String demographicNo)`.
     - In `ProgramAccessService.createPatientAccessContext(loggedInInfo, demographicNos, requiredProgramRight)`, preload `_demographic`, `_program`, `_eChart$<id>`, `_demographic$<id>`, and `_program$<id>` into `readOnlySnapshot`.
     - In `PatientAccessContext.canAccess(...)` and `ProgramAccessService.canAccessPatient(...)`, require `isAllowedAccessToPatientRecord(demoNo)` AND `hasPrivilege("_program", requiredRight, demoStr)` AND `hasPrivilege("_demographic", "r", demoStr)`. Update unit test mocks in `ClinicalProgramsAndWaitlistUnitTest` accordingly.
  3. **Merged-chart canonical-head enforcement on reads/transitions:**
     - In `transitionReferral()`, `getWaitlistRows()`, `countPendingWaitlistForProvider()`, `buildReport()`, and `getPatientProgramSummaries()`, resolve canonical heads for referral `demographicNo` values (batch-resolving via `DemographicMergeResolver` to avoid N+1), verify patient access on **both** stored `demographicNo` and canonical head when different, and display the canonical head's name in `WaitlistRowDto`.
  4. **`getPatientProgramSummaries()` site scoping & masked ID stripping:**
     - Skip non-confidential referrals where `!accessService.isProgramWithinClinicalSiteScope(loggedInInfo, prog)`.
     - Pass `masked ? null : ref.getId()` and `masked ? null : prog.getId()` when constructing `PatientProgramSummary`.
  5. **Confidential count & capacity DOM hiding + secure `getEnrolledCounts`:**
     - `ProgramAdmin2Action.list()`: display `"Restricted"` for confidential programs whenever `!staffProgramIds.contains(p.getId())` (even if `count >= 5`).
     - `ProgramReferral2Action.populateFormViewAttributes()` & `programReferralForm.jsp`: omit `data-at-capacity` (`false`/blank) and `data-capacity` (blank) for confidential programs when caller is not active staff.
     - Update `ClinicalProgramManager.getEnrolledCounts(LoggedInInfo, Collection<Integer>)` to require `_program:r` or admin `r` and exclude confidential programs where caller is not active staff.
  6. **Four small logic fixes:**
     - `ProgramReferralManagerImpl.getWaitlistRows()` (lines 549–555): For confidential programs, set `reassignmentNeeded = assignedNo != null && !programStaff.contains(assignedNo)` even if `programStaff` is empty; for non-confidential programs, batch-load inactive staff rows (or all staff rows for `targetProgramIds`) so removing the last active staff member still flags `reassignmentNeeded = true`.
     - `ClinicMessageManagerImpl.getActiveMessagesForSchedule()` (line 103): Require `site.getStatus() == 1` when matching `selectedSiteName`.
     - `CaseManagementEntry2Action.java` (`readNoteTimes`, lines 2421–2433): Reject `values[0] > 999` and check `hours == 0 && minutes == 0` instead of `hours + minutes <= 0`.
     - `GroupNoteSelect2Action.java` (lines 101–107): Reject non-zero `num_anonymous` with HTTP 400 (since `GroupNoteAction` no longer creates anonymous clients, only `"0"` or omitted is valid).

---

## Phase 3 — CDS Export/Import & Messenger Upgrade Compatibility

### 3.1 Register `clinical_program_referral` in `CdsExportDataSummaryRegistry`
- **Files:**
  - `src/main/java/io/github/carlos_emr/carlos/demographic/cdsexport/service/CdsExportDataSummaryRegistry.java` (around line 485, next to `"client_referral"`)
  - `src/test/java/io/github/carlos_emr/carlos/demographic/cdsexport/service/CdsExportDataSummaryRegistryUnitTest.java` (line 63: `hasSize(120)` → `121`)
- **Exact Fix:**
  ```java
  root(
          rules,
          "clinical_program_referral",
          Kind.PROGRAM_REFERRAL,
          false,
          new Event("referred_at", null),
          Map.of());
  ```
- **Policy Note to Document/Confirm:** Because `CdsExportDataSummaryReadDao` exports every row of a `DOCUMENT` table for the patient, this includes confidential program referrals (`reason`, `notes`, `outcome_notes`) in full-chart CDS transfer exports. Confirm/document this as intentional for authorized full-chart transfer (or confirm if confidential program rows must be excluded in a follow-up).

### 3.2 Restore `Facility` validation in `CdsImportAccessService`
- **File:** `src/main/java/io/github/carlos_emr/carlos/demographic/cdsimport/service/CdsImportAccessService.java` (lines 71, 81, 111–116, 128, 142, 159, 166–173)
- **Exact Fix:**
  1. Remove the unused `Integer facilityId` parameter from `providerContext(String providerNo, Security account)` and remove the discarded `ClinicFacilityFallback.getDefaultFacilityId()` calls in `@Transactional(readOnly = true)` methods `requireView`, `requireOperatorSession`, and `requireClinicalRead`.
  2. In `context()`, validate `actor.facilityId()` / `command.facilityId()`: reject `<= 0` and verify existence in `Facility` (via `ClinicFacilityFallback.isKnownLocalFacilityId(...)` or a lightweight read query) so nonexistent/negative facility IDs fail fast instead of persisting dangling IDs.
  3. **Do NOT weaken `CdsCourseService.java` (`STUDENT_PROGRAM_FACILITY_CONFLICT`)** unless an actual CI test fails on it.

### 3.3 Tighten `MessengerGroupManager.getMemberData()` without N+1 queries
- **Files:**
  - `src/main/java/io/github/carlos_emr/carlos/utility/ClinicFacilityFallback.java`
  - `src/main/java/io/github/carlos_emr/carlos/managers/MessengerGroupManager.java` (lines 225–231)
- **Exact Fix:** Add a cached `public static boolean isKnownLocalFacilityId(int facilityId)` helper in `ClinicFacilityFallback` backed by a single `SELECT id FROM Facility` lookup (refreshed if empty/reset in tests), and update `MessengerGroupManager.getMemberData()` to `if (facilityId == 0 || ClinicFacilityFallback.isKnownLocalFacilityId(facilityId))` so remote Integrator contacts return `null` with zero N+1 DB queries.

---

## Phase 4 — Packaging, Nginx & Test Schema DDL (Minimal, High-Confidence Scope)

### 4.1 Remove retired `Facility|` from nginx SOAP data-zone regex
- **File:** `debian/assets/nginx/carlos-emr.conf:475`
- **Exact Fix:** Remove `Facility|` from the SOAP `location ~*` regex so it matches the 11 active endpoints in `spring_ws.xml`.

### 4.2 Add `program_queue` DDL to `test-lookup-tables.sql` *(fixes all 5 MariaDB DAO CI failures)*
- **File:** `src/test/resources/test-lookup-tables.sql`
- **Exact Fix:** Append `CREATE TABLE IF NOT EXISTS program_queue (...)` aligned column-for-column with `V1__baseline_schema.sql:10363-10376`:
  ```sql
  -- Legacy program_queue table retained for native SQL compatibility (LookupDaoImpl.getCountOfActiveClient,
  -- CdsExportNoteAccessDao) after removing ProgramQueue HBM mapping. Aligned with V1__baseline_schema.sql.
  CREATE TABLE IF NOT EXISTS program_queue (
      queue_id BIGINT AUTO_INCREMENT PRIMARY KEY,
      client_id BIGINT NOT NULL DEFAULT 0,
      referral_date DATETIME DEFAULT NULL,
      provider_no BIGINT NOT NULL DEFAULT 0,
      notes VARCHAR(255) DEFAULT NULL,
      program_id BIGINT NOT NULL DEFAULT 0,
      status VARCHAR(30) DEFAULT NULL,
      referral_id BIGINT DEFAULT NULL,
      temporary_admission_flag TINYINT(1) DEFAULT NULL,
      present_problems VARCHAR(255) DEFAULT NULL,
      intake_id INT DEFAULT NULL
  );
  ```

### 4.3 Intentionally Deferred to Follow-Up PRs (Do NOT Expand Scope Here)
- **New ModSecurity clinical-prose WAF exclusions** for `/programs/ProgramReferral`, `/programs/ProgramWaitlist`, `/programs/ProgramAdmin`, `/ClinicMessage`, and `/issueAdmin`: `nginx / ModSecurity / CRS regressions` is currently **GREEN**, and adding 5 new rules requires validating against live nginx + CRS (`scripts/waf/check-clinical-policy.py`). Track as a dedicated follow-up PR.
- **Deleting unused `WEB-INF/caisi-tag.tld` and 5 orphaned tag classes** (`IsModuleLoadTag`, `OscarTag`, `OscarDemographicLinkTag`, `CaseManagementLinkTag`, `programExclusiveViewTag`): zero JSPs reference `caisi-tag.tld`; deleting 6 extra files adds unnecessary coverage-floor / `release-2026.08-verification.json` churn. Track as a small follow-up cleanup PR.

---

## Phase 5 — Fix Broken Tests, Update Playwright Checks & Restore Coverage

### 5.1 Fix broken JUnit & Python unit tests
1. `src/test/java/io/github/carlos_emr/carlos/web/JspRequestContextPathRegressionTest.java:65,88-90`:
   - Remove deleted `"admin/facility/EditFacility.jsp"`, `"admin/facility/ListFacilities.jsp"`, and `"casemgmt/attachClient.jsp"` (replace with active JSPs such as `"programs/programAdminList.jsp"`, `"admin/messages/clinicMessageList.jsp"`).
2. `src/test/java/io/github/carlos_emr/carlos/phone/PhoneEntityBeanShapeUnitTest.java:245-296,366-369`:
   - Remove deleted `Facility` and `Program` entries from `SHAPES`, the dead `instanceof Program` branch, and the unused `Program` import.
3. `src/test/java/io/github/carlos_emr/carlos/config/CarlosPropertiesRuntimeDefaultsTest.java:65-69,98-102`:
   - Remove deleted `"caisi"`, `"useProgramLocation"`, and `"NOT_FOR_CAISI"` from `SMOKE_TEST_DEFAULT_KEYS` and assertions.
4. `src/test/java/io/github/carlos_emr/CarlosPropertiesModernChartPersistenceUnitTest.java:42-49`:
   - Update `shouldLogAnEnableRequestAndKeepProgramsOff()` so `FILTER_ON_FACILITY=true` asserts `isFacilityFilteringEnabled()` is `false` and accounts for the retired-property warning (or remove `FILTER_ON_FACILITY=true` from that test and cover it in `CarlosPropertiesRetiredLegacyKeysUnitTest`).
5. `scripts/ci/test_jsp_directive_prefixes.py:90-101` *(fixes `ci-validation` & `Evidence adapters`)*:
   - Patch `checker.LEGACY_HTML_TAGS` with `unittest.mock.patch.dict(checker.LEGACY_HTML_TAGS, {'legacy/example.jsp': ('hidden',)}, clear=True)` inside `test_legacy_exceptions_do_not_hide_new_uses` so the exemption logic remains tested while production `LEGACY_HTML_TAGS = {}`.
6. **Complete inventory of all 35 failing/errored classes from `H2 unit and integration tests` (job `151215785367`: 120 Failures, 63 Errors out of 57,144 tests):**
   - **Encounter transportation time removed (77 failures):** `CaseManagementCompactSaveTransactionIntegrationTest` (32), `CaseManagementDurationStrutsBindingIntegrationTest` (23), `CaseManagementObservationDateUnitTest` (22) — update expectations for removed `hourOfEncTransportationTime`/`minuteOfEncTransportationTime`.
   - **`CdsImportAccessService` removed `entityManager` field (26 errors):** `CdsProgramAuthorizationUnitTest` (26 — `prepare:68` injects `entityManager` via reflection; resolved by Phase 3.2 or updating `prepare`).
   - **Missing `SpringUtils` mock registrations after `Facility` → `SystemPreferencesDao` / `ClinicFacilityFallback` migration (18 errors):** `DefaultNoteServiceTimelineUnitTest` (13), `DefaultNoteServiceFormDatesUnitTest` (1), `CaseManagementNoteHistoryAccessUnitTest` (2), `CaseManagementNoteHistoryAuditUnitTest` (1), `CaseManagementViewPatientIsolationUnitTest` (1) — register the newly-looked-up bean mock (or check null-safety/mocking in `CarlosUnitTestBase` / those test setups).
   - **Action-layer RBAC vs `verifyNoInteractions` (12 failures):** `MutatorActionGetRejectionContractUnitTest` (12 — resolved by Phase 2.4 #1).
   - **Retired CAISI/Facility merge & relationship tests (14 failures):** `DemographicMergeRecord2ActionMergeUnitTest` (9 — `shouldKeepTheCaisiFailureOutcome`, `shouldKeepTheCaisiResultPath`, `shouldMergeOnce`), `DemographicMergeRecord2ActionUnitTest` (1 — `shouldKeepDomainRestriction_withoutOutsideDomainPrivilege`), `AddDemographicRelationship2ActionUnitTest` (4 — `shouldAcknowledgeTheExistingPair...`).
   - **`AddEForm2ActionTemplateWriteUnitTest` (4 errors):** `ActionContext.getContext()` NPE at lines 403/425/453/470 — verify interaction with merged `AddEForm2Action` changes.
   - **Chart / eChart / Group Note / Admin JSP & Struts tests (15 failures):** `EchartCalculatorsJspIntegrationTest` (3 — `renderChart:259`), `CaseManagementGroupNoteHistoryIntegrationTest` (3 — `history:76`), `AdministrationNavigationRegressionTest` (2 — `shouldGateScheduleAdministrationLink:284`), `ChartIssueIdentityJspIntegrationTest` (2 — lines 170, 199), `JspRequestContextPathRegressionTest` (2 — deleted Facility JSPs), `CaseManagementIssueWriteAuthorizationUnitTest` (1 — line 204), `ChartSessionCarrierSourceUnitTest` (1 — line 184), `JstlTableEmptyStateJspRegressionTest` (1 — line 79).
   - **CDS Export / Import & WSDL / JAXB / Struts count / Properties / Phone / Lookup tests (17 failures):** `LookupDaoIntegrationTest` (5 — resolved by Phase 4.2 `program_queue` DDL), `CdsExportDataSummaryRegistryUnitTest` (1 — resolved by Phase 3.1), `CdsExportFreshAuthorizationIntegrationTest` (1 — line 148 `CDS_EXPORT_AUTHORIZATION_DENIED`), `CdsExportWebActionsUnitTest` (1 — line 212), `CarlosPropertiesModernChartPersistenceUnitTest` (1), `CarlosPropertiesRuntimeDefaultsTest` (1), `EncounterPrintPatientIsolationUnitTest` (1), `JaxbGeneratedSchemaUnitTest` (1 — line 45), `PhoneEntityBeanShapeUnitTest` (1), `ProgramManagerFacilityFilteringUnitTest` (1 — line 38, retired `FILTER_ON_FACILITY`), `ProviderLoginCreationServiceUnitTest` (1 — retired `caisi=on` branch), `PublishedWsdlContractUnitTest` (1 — line 88, removed `FacilityService.wsdl`), `StrutsClinicalConfigTest` (1 — line 121, clinical view-gate baseline `< 120` after retiring CAISI/PMmodule mappings).

### 5.2 Restore dropped security coverage & add tests for Phases 1–3
- Restore the active #6649 tests dropped with `AdminEntityBindingAndFacilityScopeUnitTest.java` into `ClinicMessageAndIssueAdminUnitTest.java` (or a new `AdminDtoBindingUnitTest.java`):
  - `ClinicManage2Action` GET→405 (`Allow: POST`), `clinic.id` mismatch→409, allowlisted field updates (including status `'I'`).
  - DTO return types (`ClinicFormDto`, `IssueAdminFormDto`, `ClinicMessageFormDto`, `ClinicalProgramFormDto`, `ProgramReferralFormDto`).
  - Non-allowlisted `Issue` field preservation (`type`, `priority`, `sortOrderId`).
- Add unit/integration tests covering Phases 1–3:
  - `V1.0.59.79` idempotency test in `ClinicFacilityFallbackAndPreferencesIntegrationTest` (pre-existing `SystemPreferences` rows must not be duplicated or overridden).
  - `ClinicalProgram*DaoImpl` integration test (`uk_cpr_one_active`, `findAuthProjection`, `findForUpdate`).
  - `ClinicalProgramsAndWaitlistUnitTest`: confidential oracle ordering (invalid `priority`/`reason` before DB lookups; neutral duplicate absorption + audit), multisite provider filtering + `"All Clinics"` default-lead allowance, cross-site `inactiveSelectedSite` suppression, merged-chart canonical-head lockout checks across all read/transition methods, patient-scoped `_program$<demoNo>` & `_demographic:r`, `afterCommit` Tickler isolation (no Tickler created/completed on rollback), and `reassignmentNeeded` when last staff is removed.
  - `MessengerGroupManager` local vs remote `facilityId` test.
- Hygiene: Add `FILTER_ON_FACILITY=true` + `@Isolated` to `CarlosPropertiesRetiredLegacyKeysUnitTest`; delete orphaned `MessageBannerAuthorizationUnitTestBase.java`; clean stale `{@link ProgramManager2Action}` in `RoleAuthorizationHardeningUnitTest.java:62`.

### 5.3 Fix active Playwright scripts & prune retired scripts
- `scripts/delegated-admin-boundaries-playwright-checks.js:161-179`: Replace deleted Facility/OrganizationMessage file checks with `ClinicMessage2Action` (`ClinicMessageFormDto`) and `ProgramAdmin2Action`/`ProgramReferral2Action`.
- `scripts/el-jstl-pages-playwright-checks.js:189-221`: Retarget `/FacilityManager` smoke step to `/ClinicMessage` or `/programs/ProgramAdmin`.
- `scripts/server-table-installed-playwright-checks.js:27`: Retarget from deleted `/PMmodule/ClientSearch2` to an active `ServerTablePage` route (or retire alongside `ClientSearch2`).
- Prune retired facility/CAISI/MIS/PMmodule entries (`facility-selection`, `login-facility-chooser`, `oauth-consent-facility`, `admin-facility-*`, `admin-caisi-reports-menu`, `admin-cds-mis-reports`, `pmm-*`) from `package.json` and `scripts/playwright-suite.json`.

---

## Phase 6 — Regenerate Contracts, Manifests, Inventories & Coverage Floors (Run Last)

### 6.1 Schema contract & CDS physical-contract SHA-256 chain *(triggered by Phase 1.1 edit to `V1.0.59.79`)*
Because Phase 1.1 changes only DML (no DDL), `on.json` / `bc.json` table/column/index/FK sections are unchanged; only the hash chain updates:
1. Recompute `migration_sha256` for `"on"` and `"bc"` using `scripts/schema-contract.py`'s `migration_digest(province)` (or re-export via `scripts/schema-contract.py` against a disposable MariaDB container) and update `database/mysql/schema-contract/{on,bc}.json`.
2. Update `to_contract_sha256` in `database/mysql/schema-contract/o19-pre-copy-transitions.json` to match the canonical SHA-256 of updated `on.json`/`bc.json`.
3. Update `profiles.on.physicalContractSha256` and `profiles.bc.physicalContractSha256` in `src/main/resources/cds-export/source-catalogue.json`.
4. Run `python3 scripts/generate-cds-export-source-schema.py` and `python3 scripts/verify-cds-export-source-catalogue.py`.

### 6.2 O19 shipped manifest *(fixes both `Debian Python regressions` failures)*
- **With an OSCAR 19 checkout:**
  ```bash
  python3 scripts/migration/o19/generate_manifests.py --oscar-src /path/to/oscar
  ```
- **Without an OSCAR 19 checkout (pure Python from CARLOS repo):** Recompute and write only the two drifted sections in `debian/assets/o19-manifest/o19map_schema.json` using `generate_manifests.py`:
  - `PHONE_CONVERSION = gen.phone_conversion_section()`
  - `PRIMITIVE_COLUMNS = gen.primitive_columns(copy_tables, carlos, {"primitive_columns": gen.scan_primitive_columns(gen.JAVA_ROOT)})`
- Verify with: `python3 -m unittest scripts.migration.o19.tests.test_generator` (confirm `test_shipped_phone_conversion_follows_the_compiled_field_registry` and `test_the_shipped_manifest_matches_a_fresh_scan` pass).

### 6.3 CDS coordinated test inventory & spec crosswalk *(fixes `native-contracts`, `CDS transfer /*`, `ci-validation`, `Evidence adapters`)*
1. Remove `"io.github.carlos_emr.carlos.report.CdsReportFormJspRegressionTest"` from `scripts/ci/cds-coordinated-test-classes.json` (line 430).
2. Update `reviewedImplementationSha256` in `docs/cds-spec-review.json` for any reviewed CDS file modified in Phase 3 (check `CdsImportAccessService.java`, `CdsExportDataSummaryRegistry.java`).
3. Run `python3 scripts/cds-spec-crosswalk.py` to refresh `docs/cds-spec-crosswalk.json`.

### 6.4 CI browser fixtures & Node test case inventories *(fixes `ci-validation` & `script-regressions.yml`)*
1. Update the `facility-disable-browser-checks` entry in `docs/testing/release-2026.08-ci-browser-fixtures.json` (lines 194–208):
   - Update `sourceSha256` to match current `scripts/facility-disable-browser-checks.js`.
   - Replace the 4 old `requiredCases` strings with the 4 new test names (`"retired ListFacilities.jsp is removed"`, `"every parsed program row retains its own POST form"`, `"Deactivate submits only the selected active program"`, `"Activate submits only the selected inactive program"`).
   - Update `minimumAssertions` to match the new assertion count.
2. Regenerate `docs/testing/release-2026.08-node-cases.json`:
   ```bash
   node scripts/run-node-release-tests.js --output target/node-ci-results.json
   python3 scripts/ci/generate-node-case-inventory.py --report target/node-ci-results.json --output docs/testing/release-2026.08-node-cases.json --replace
   ```

### 6.5 JAXB wire-compatibility baseline
- Remove the 32 deleted class entries (4 `PMmodule.web.reports.custom.*`, `FacilityTransfer`, 27 `carlos.wl.*`) from `src/test/resources/xml/jaxb-moxy-baseline.json`.

### 6.6 Coverage floors & release verification plan
1. Delete the 22 obsolete floor shards under `scripts/coverage/floors/src/main/java/io/github/carlos_emr/carlos/` for classes removed by PR #7238.
2. Refresh coverage floor shards/evidence for added and modified Java files using `scripts/coverage/manage-coverage-floors.py --import-from ...` and verify with `python3 scripts/coverage/check-coverage-floors.py --freshness-only`.
3. Prune deleted source/test/profile bindings (`packaged-profile-caisi-admin`, retired CAISI/Facility classes) from `docs/testing/release-2026.08-verification.json` and verify `python3 scripts/ci/verify-release-evidence.py validate-plan`.

---

## Final Verification Checklist Before Pushing

```bash
# 1. Build, Checkstyle, Enforcer, JSPC
mvn validate test-compile
mvn -Pjspc compile
python3 scripts/check-jsp-directives.py

# 2. Targeted JUnit 5 suites (all touched + previously failing tests)
mvn test -Dtest=MutatorActionGetRejectionContractUnitTest,PhoneEntityBeanShapeUnitTest,PhoneFieldsContractUnitTest,CarlosPropertiesRuntimeDefaultsTest,CarlosPropertiesModernChartPersistenceUnitTest,CarlosPropertiesRetiredLegacyKeysUnitTest,JspRequestContextPathRegressionTest,CdsExportDataSummaryRegistryUnitTest,CdsExportSourceCatalogueUnitTest,LookupDaoIntegrationTest,ClinicalProgramsAndWaitlistUnitTest,ClinicMessageAndIssueAdminUnitTest,ClinicManage2ActionPhoneUnitTest,ClinicFacilityFallbackAndPreferencesIntegrationTest,AdminAndProgramsJspCsrfTokenRegressionUnitTest

# 3. Python CI helpers, CDS catalogue, Debian/O19 manifests, coverage freshness
python3 -m unittest discover -s scripts/ci -p 'test_*.py' -v
python3 scripts/verify-cds-export-source-catalogue.py
python3 -m unittest discover -s debian/assets/tests
python3 -m unittest scripts.migration.o19.tests.test_generator
python3 scripts/coverage/check-coverage-floors.py --freshness-only
python3 scripts/ci/verify-release-evidence.py validate-plan

# 4. Node release tests + inventory diff
node scripts/run-node-release-tests.js --output target/node-ci-results.json
```

Commit with DCO sign-off (`git commit -s`), push to `feat/retire-caisi-port-clinical-programs`, and verify all PR #7238 CI checks turn green (plus resolve/reply to the open review threads on PR #7238).
