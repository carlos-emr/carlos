# Task 13 review: INR batch double-submit and already-billed guard (#7154 A8)

Package reviewed: `0c10e20380..9e0f9ed4fa` (one commit, 23 files). Read the full diff. Out-of-diff checks, one per named risk, are listed under "Checks run".

### Spec Compliance
- ✅ Spec compliant. Every file the brief lists has a hunk:
  - `FormSubmissionGuard.java:932-937`: `INR_BATCH` after `FLOWSHEET_CREATE`, documented "no binding".
  - DAO interface and implementation: `findForUpdate` is native `SELECT * ... FOR UPDATE` and returns null for a null id or a missing row.
  - The validator (new).
  - The assembler: `assemble` issues the token. `assembleAfterRefusal` falls back to `"all"` when `provider_no` is blank.
  - The view model: fields, constructor, getters, builder.
  - Both actions: the constructors match the brief exactly.
  - `struts-billing.xml`: `submissionRefused` and `refused` on both actions.
  - `reportINR.jsp`: the banner under `<h3>` and the token beside `curUser`.
  - Five bundles, placed after `admin.admin.btnINRBatchBilling`.
  - The docs paragraph.
  - Every brief-named test.
- ✅ Action flow matches the brief:
  - ABSENT is refused as STALE.
  - ALREADY_SAVED returns the legacy `closeWindow(response)` or the ON action's `SUCCESS`.
  - The `default` branch calls `refuse(verdict)`.
  - One `TransactionTemplate` runs `claim.storageStarted()` first, then the service-date refusal, then locks in ascending order (`TreeSet`), then runs the validator.
  - `MessageFormat` gets `(billed.size(), ids.size())`.
  - A refusal answers 409 with `no-store`, sets `assembleAfterRefusal`, and returns `"refused"`. Otherwise `claim.saved("billed")` runs.
  - The `creator` line is untouched, as Task 16 requires.
- ✅ Two deviations from the brief, both harmless:
  - The ids are read before `attempt(...)` instead of after (`ViewInrBillingGeneration2Action.java:139`, `ViewOnInrBillingGeneration2Action.java:134`). The reason is sound: nothing can throw between claiming the token and closing it.
  - The legacy action parses `clinic_no` once, after validation and before the loop.
- ✅ Extra controller requirements:
  - **GET/HEAD refused before any side effect.** The method check comes before `selectedInrBillingNos`, `attempt`, the DAO and the transaction. Pinned by:
    - `shouldLeaveTheTokenUnclaimed_whenTheRequestIsNotAPost`, in both test classes: no DAO, assembler or transaction interaction, and the token still reads `PROCEED`.
    - `MutatorActionGetRejectionContractUnitTest`: both actions are added to `unconditionalMutators()` with `_billing`/`w` and to `IN_SCOPE_EXPLICIT_CLASSES`, and are built through the reflective constructor branch (diff 1265-1281). Every collaborator except the privilege gate there is a tracked auto-mock.
  - **All-or-nothing.**
    - A refusal sets rollback-only before any write.
    - A failure on any row propagates out of `TransactionTemplate` and rolls back the whole batch.
    - Proved with a mock (`shouldBillNothing_whenOneOfSeveralRowsWasBilledOnTheServiceDate`, `shouldRollBackTheWholeBatchAndFreeTheToken_whenALaterRowFails`, in both classes).
    - Proved with real H2 commits (`ViewInrBillingGeneration2ActionIntegrationTest`: `shouldWriteNothing_whenOneRowWasAlreadyBilledOnTheServiceDate` and `shouldRollBackTheRowsAlreadyBilled_whenALaterRowFails`).
- ✅ Keep lines:
  - A row last billed on an earlier date is billed again: `shouldBillTheRowAgain_whenItWasLastBilledOnAnEarlierDate` in both classes, plus H2 `shouldBillEachRowOnce_whenTheSameRenderingIsPostedTwice` with row `second`.
  - `search_inrbilling_dt_billno` still filters only `D`: `BillingInrDaoIntegrationTest.shouldReturnAcceptedRowsAndSkipDeletedOnes_whenSearchingForBilling`.
- ✅ Commit:
  - The subject carries `#7154 A8`.
  - The message ends with exactly the three-line trailer block, with no `-s`.
  - No model name appears outside the trailer.
- ⚠️ Cannot verify from the diff:
  - (a) `BillingInrDaoIntegrationTest.shouldReturnAcceptedRowsAndSkipDeletedOnes_whenSearchingForBilling` persists a `Demographic` with only first name, last name, date of birth, provider and sex set. Its precedent, `CaseManagementPrintVisibilityIntegrationTest`, is not a `*Dao*` test, so this shape has never run on the generated-schema MariaDB. The controller should make sure Task 52 Step 5 runs this class on MariaDB with zero skips. The H2 action test sets `hin`/`ver` to `""` as well; the DAO test does not.
  - (b) The reported green run (486 tests, 0 skipped) and the BDD lint are taken from the report. Neither was re-run, per the instructions.
  - (c) Coverage floors for the changed sources are Task 51's job.

### Strengths
- The guard follows CARLOS's own pattern, and the lock-then-check sequence is in the right order:
  - Ascending lock order keeps two runs from deadlocking.
  - Under InnoDB, `FOR UPDATE` reads the latest committed row, so a second window that waited on the lock sees status `A` and the same date, and is refused.
  - Freeing the token on rollback lets a corrected retry of the same rendering go through.
- **Real transaction behaviour tested.** The H2 integration test (`@Transactional(NOT_SUPPORTED)`, real `PlatformTransactionManager`, cleanup of its own rows) proves the DAOs join the one transaction, which a mock cannot show. For the ON path, `BillingOnClaimPersister` is class-level `@Transactional` with the default REQUIRED (`BillingOnClaimPersister.java:80`), so it joins too.
- **Refusal paths are visible and tested:**
  - Exact message text.
  - 409 and `no-store`.
  - No close script on a refusal (legacy).
  - `verifyNoInteractions` on every DAO, persister and assembler for stale tokens.
  - The `default` verdict branch, through `shouldRefuseAsUnconfirmed_whenTheFirstSubmissionRecordedNoOutcome`.
  - An unreadable service date.
  - The close-script `IOException`, with `LogCapture`.
- **i18n is careful.**
  - The fr `alreadyBilledRows` doubles its apostrophe (`n''a`) because it goes through `MessageFormat`.
  - `serviceDateMissing`, read with `getString`, keeps a single `'`.
  - The other bundles have no apostrophes in the formatted key.
  - Non-ASCII is written as `\uXXXX`.
  - The arguments are passed as `String`, so no locale number grouping.
- **Security rules met.**
  - Output uses `<carlos:encode>` and `carlos:forHtmlAttribute` (`reportINR.jsp`, diff 1162 and 1184).
  - The native SQL is parameterized (`BillingInrDaoImpl`, diff 122-124).
  - The privilege checks are unchanged.
  - The refusal text carries counts only, no patient data.
  - There is no new logging.
- **Validator** (`InrBillingServiceDateValidator.java:303-321`):
  - It is a minimal pure function.
  - It is null-safe.
  - It reads the day from epoch millis, so it avoids `java.sql.Date.toInstant()` throwing.
  - Its tests cover both day edges and input order.

### Issues

#### Critical (Must Fix)
None.

#### Important (Should Fix)
1. **The same lock-and-check logic block is written out in both actions** (partly plan-mandated: the brief lays out the identical flow once per action and names no shared component).
   - **Where.** These sections are the same apart from the ALREADY_SAVED branch and the per-row persist call:
     - The verdict switch: `ViewInrBillingGeneration2Action.java:142-158` and `ViewOnInrBillingGeneration2Action.java:137-153`.
     - Inside the transaction (bundle lookup, service-date parse and refusal, `findForUpdate` loop, validator, `MessageFormat` refusal): `ViewInrBillingGeneration2Action.java:174-195` and `ViewOnInrBillingGeneration2Action.java:166-187`.
     - The refusal response (409, `no-store`, `assembleAfterRefusal`, `"refused"`): legacy `:208-212` and ON `:199-203`.
     - `selectedInrBillingNos`: legacy `:232-243` and ON `:211-222`.
   - **Why it matters.** This is the A8 safety rule itself: what counts as already billed, the lock order, and the refusal text. A later change to one copy (Task 16 already touches both actions) can make the two INR paths disagree about when a batch is refused. The implementer flags this as Concern 1.
   - **Fix.** Move the shared part into one place, for example a package-private, domain-noun static class in `billings.ca.on.web`, or a small `*Service`:
     - `selectedIds(HttpServletRequest)`.
     - `String refusalOrNull(BillingInrDao, List<Integer> ids, String appointmentDate, Locale)`, covering the date parse, the ordered lock and the validator message.
     - Optionally the 409 refusal response.
   - Each action then keeps only its verdict-specific replay result and its per-row persist. The existing tests in both classes should pass unchanged.

#### Minor (Nice to Have)
1. **The refusal message names no rows.**
   - `billing.inr.alreadyBilledRows` (en bundle, diff 963) gives counts only. The re-rendered page does not mark the offending rows.
   - The global "Visible refusals" rule asks for refused rows to be named by row number.
   - This is mitigated because the page shows a Last Bill Date column, so the user can find the rows. The text itself is brief-mandated.
   - A later improvement could highlight rows whose Last Bill Date equals the posted service date.
2. **A selected row that is missing or deleted is dropped silently, and the "{1} selected" count still includes it.**
   - Where: `ViewOnInrBillingGeneration2Action.java:174-179` and the legacy equivalent at `:182-187`, with the count at `:186`.
   - `ViewOnInrBillingGeneration2ActionUnitTest.java:598` (`shouldSkipAMissingRow_whenItCannotBeLocked`) pins the silent skip.
   - This is pre-existing behaviour (the old `search_inrbilling_dt_billno` loop skipped such rows too), and the brief says "nulls dropped". It is noted only against the "left-out row is named" rule.
3. **The H2 rollback test is triggered by an incidental crash.** `ViewInrBillingGeneration2ActionIntegrationTest.java:268` drives the failure through a `NullPointerException` from a null `billingAmount`. If someone later adds amount validation, the exception type changes and the test breaks for an unrelated reason. A deliberate trigger would be more robust, for example a row whose `demographic_no` is null, which `persistOneBilling` refuses with `BillingValidationException`. If that is not reachable after `findForUpdate`, assert only that some `RuntimeException` is thrown.
4. **The refusal page loses the provider filter.**
   - `assembleAfterRefusal` (`BillingInrReportViewModelAssembler`, diff 194-201) shows "all" providers because the form posts `provider` (a jump-menu URL), not `provider_no`.
   - This is brief-mandated and documented. It is noted only because a user filtering by one provider will see a longer list after a refusal.

### Checks run
- **Does the ON path join the batch transaction?** Checked `BillingOnClaimPersister.java:80`: class-level `@Transactional`, default propagation (REQUIRED), so it joins. `persistOneClaim` updates the INR row through `billingInrDao.find`/`merge`, which runs in the same transaction.
- **Can Spring wire a `PlatformTransactionManager` into an action constructor?** There is precedent: `DemographicMergeRecord2Action` takes one, and the contract test builds it at diff 1283-1287.
- **Is `request.getLocale()` the usual bundle locale?** Yes; `ManageDocument2Action.java:1504` and `:1940` use the same pattern.
- **Where does the form post?** `reportINR.jsp` has no `target`; it posts in the same window (`:169`, plain submit). So the 409 `refused` render replaces the page in place, and its relative jump-menu URLs (`/billing/CA/ON/ViewInrReportINR...`, absolute paths) still resolve.
- **Do `ConversionUtils.fromDateString` and the validator agree on the day?** Both use the system zone (`ConversionUtils.java:94-96`), so the validator's comparison is consistent with how `persistOneBilling`/`persistOneClaim` store `createDateTime`.
- **Is the working tree clean?** `git status` is clean at `9e0f9ed4fa`.

### Assessment
**Task quality:** Needs fixes

**Reasoning:** The behaviour is correct and well tested. That includes the all-or-nothing batch with real H2 commits, GET/HEAD refusal before the claim, and contract-test registration. The one Important finding is the verbatim duplication of the A8 lock-and-check block across the two actions. Extracting it is a small, test-preserving refactor, and once it is done the task can be approved.
