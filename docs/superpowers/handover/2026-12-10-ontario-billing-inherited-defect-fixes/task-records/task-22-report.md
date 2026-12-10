# Task 22 report: Fee schedule same-date corrections and terminations (#7154 D3)

**Status:** DONE_WITH_CONCERNS (one concern, listed at the end; it is not a defect in this change)
**Commit:** `48f941c385` fix(billing): fee schedule import applies same-date corrections and terminations (#7154 D3)
**Base:** a9983f6a80

## What was implemented

### `FeeScheduleImportService`
- `parseLine`: the line now also carries `serviceDate` (from `BillingDates.ohipEffectiveDate(effective, LocalDate.now(clock))`) and `terminationIso` (from `OhipScheduleDates.terminationDate(termination)`). A bad date such as `20261301` lands in the existing catch as a `line` validation error. The catch comment now names the date case.
- `sameDateRow(code, isoDate, current)` returns the row from `findByServiceCodeAndDate` with the greatest `getId()`. Failing that, it returns `current` when `current` starts on `isoDate`, else null. `storedTermination(row)` returns `9999-12-31` when the end date is NULL, otherwise `formatIsoDate`.
- `compareBillingCode` works as the brief specifies: `reference = sameDate ?: existing`.
  - The new-code filters are unchanged.
  - The percentage guard checks both `existing` and the same-date row. The brief named only `reference`; checking both matches the apply-side guard.
  - `oldPrice` is read from `reference` and the old malformed handling is kept.
  - The decision on whether to list a row is in the new `listedForExistingCode`:
    - an end date with an unchanged fee is listed under N, C or F (D3-1);
    - a changed fee is listed under C or F;
    - otherwise the row is listed only for `sameDate == null && F && !C`.
  - The old same-date skip is removed. The description and `newCode` now come from `reference`.
- `persistBillingCode` now returns a `FeeScheduleAppliedChange`, or null when it writes nothing.
  1. The percentage guard runs first, on both the current row and the same-date row.
  2. If a same-date row exists, it gets the new value and end date and is merged. Its description and settings are not touched.
  3. Otherwise, if the current row has the same price (`amountOrZeroLegacyBigDecimal`) and the new end date is earlier, the end date is written onto it and it is merged.
  4. Otherwise a new row is inserted, as before.

  The applied `terminationDate` is the ISO end date, or null when the code is open-ended. `applyAll` and `applySelected` add the change when it is not null (`addApplied`).

### Other files
- **`FeeScheduleAppliedChange`:** now `record (code, value, terminationDate)`, plus a 2-argument constructor. `toViewMap()` adds `terminationDate`.
- **JSP result list:** shows ` terminates on <date>` when `h.terminationDate` is not empty (`<carlos:encode>`).
- **i18n:** `sobUpload.terminatesOn` uses the brief's wording in all five bundles, with \u escapes.
- **Docs:** added a D3 bullet after the "changes fees, not code settings" bullet in `docs/billing-ontario-module.md`.

### GET/HEAD and `applySelected` input validation (dispatch notes)
- **GET/HEAD:**
  - `ScheduleOfBenefitsUpdate2Action.execute()` already refused any method other than POST. It answers 405 with `Allow: POST` and returns NONE, after the privilege check and before it reads any parameter or calls `applySelected`/`applyAll`.
  - `shouldReturn405WithAllowHeader_whenGet` already pinned GET. I added `shouldReturn405_whenHead`.
  - The action was **not** registered in `MutatorActionGetRejectionContractUnitTest`, so I registered it:
    - `unconditionalMutators()` with `_admin.billing`/`w`;
    - `IN_SCOPE_EXPLICIT_CLASSES`;
    - the constructor-injected Ontario-action branch of `instantiateAction` (shared with the INR generate actions).
  - The contract test now drives both GET and HEAD against it, with the import service as a tracked mock: 295/295 pass.
  - No `HttpMethodGuardFilter` change is needed, because the route mutates on every POST.
- **Date validation in `FeeScheduleSelectedChange.fromSubmittedValue`:**
  - It now checks both posted dates with the same parsers the apply step uses: `BillingDates.ohipEffectiveDate`, where blank still means today, and `OhipScheduleDates.terminationDate`.
  - A malformed date throws `IllegalArgumentException`. The action already turned that into "Invalid selected fee schedule change at row N", and nothing is applied.
- **Visible error on the page:**
  - `ScheduleOfBenefitsUpload.jsp` never rendered `validationErrors`, so before this change a refused post showed a blank result, which is a silent skip.
  - The action now also sets `invalidChangeRows` (`List<Integer>`), and the JSP renders it as a red alert with one line per refused row.
  - The new i18n key `oscar.billing.CA.ON.billingON.sobUpload.invalidSelectedChange` ("The selected change in row {0} has a price or date that is not valid, so no changes were applied.") is in all five bundles. The French uses ’, not an ASCII apostrophe, because the message goes through MessageFormat.
  - `validationErrors` is unchanged, so the existing `shouldRejectMalformedSelectedChange_withoutApplyingSelectedRows` passes unchanged.
  - Pinned by `shouldRefuseTheApplyVisibly_whenASelectedDateIsNotAnOhipDate`, with 4 cases:
    - termination `20261301`;
    - termination in ISO form;
    - blank termination;
    - effective date `2025060x`.

## Tests

### Added to `FeeScheduleImportServiceUnitTest` (22 methods; 24 cases counting parameters)
- **All 13 the brief names**, as specified. Two notes:
  - `shouldUpdateTheNewestRow…` returns rows with ids 5, 9 and 7 in that order, so neither the first-row nor the last-row choice can pass by chance.
  - `…PostedTwice` uses `doAnswer` to give the inserted row id 10.
- **Extra tests:**
  - `shouldLeaveOutALaterTermination_whenTheStoredRowAlreadyEndsEarlier`: the `<` rule against the current row.
  - `shouldLeaveOutATermination_whenNoOptionIsChosen`
  - `shouldLeaveOutANewCode_whenOnlyChangedFeesAreShown` and `shouldLeaveOutANewCode_whenTheFileGivesItNoFee`: the rewritten new-code filters.
  - `shouldLeaveOutAPercentagePremium_whenOnlyItsSameDateRowIsAPremium`: preview.
  - `shouldWriteNoRowForAPercentagePremium_whenOnlyItsSameDateRowIsAPremium`: apply.
  - `shouldInsertANewRow_whenTheNewPriceAlsoCarriesATermination`: a new row is inserted, and the current row is left alone.
  - `shouldReturnEveryAppliedRow_whenApplyingAllPreviewedChanges`: the `applyAll` path, including the skipped premium.

### Added to `ScheduleOfBenefitsUpdate2ActionUnitTest`
- `shouldExposeTheTerminationDate_whenAnAppliedChangeEndsACode` (brief)
- `shouldLeaveTheTerminationDateEmpty_whenAnAppliedChangeIsOpenEnded`: covers the 2-argument constructor.
- `shouldRefuseTheApplyVisibly_whenASelectedDateIsNotAnOhipDate` (4 cases)
- `shouldReturn405_whenHead`

### Added to `BillingServiceDaoIntegrationTest.FindByServiceCodeAndDate`
- `shouldFindTheRow_byServiceCodeAndAFutureDate` (brief). It flushes with `entityManager.flush()`, not the brief's `hibernateTemplate.flush()`, because `BillingServiceDao` is a JPA DAO and global-constraints says JPA DAOs flush through the EntityManager.
  - It uses plain JPQL date equality and does not skip on H2, so it should also pass on MariaDB.
  - It passes against the unchanged DAO; it pins the DAO behaviour the import relies on.

## TDD evidence

**RED 1** (compile). Command: `mvn -B -ntp -q test -Dtest='FeeScheduleImportServiceUnitTest,ScheduleOfBenefitsUpdate2ActionUnitTest,BillingServiceDaoIntegrationTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`
```
[ERROR] ScheduleOfBenefitsUpdate2ActionUnitTest.java:[213,25] constructor FeeScheduleAppliedChange in record ... cannot be applied to given types;
[ERROR] FeeScheduleImportServiceUnitTest.java:[617,30] cannot find symbol   (applied change terminationDate())
```
This was expected: the 3-argument `FeeScheduleAppliedChange` did not exist yet.

**RED 2** (behaviour). I added only the DTO's 3-argument constructor and view-map key, then ran the same command:
```
Tests run: 91, Failures: 14, Errors: 4
FAIL shouldNotProposeASecondRow_whenAFutureDatedFileIsUploadedAgain:301      (proposed a 2nd future row)
FAIL shouldProposeTermination_whenTheFileEndsACodeWithTheSameEffectiveDate [1..3]:354  (same-date skip)
FAIL shouldProposeTermination_whenTheCurrentRowHasAnEarlierDate:372         (unchanged fee left out)
FAIL shouldProposeCorrection_whenTheSameEffectiveDateCarriesANewFee:409     (same-date skip)
FAIL shouldReportALineError_whenTheTerminationDateIsNotADate:455            (bad date not parsed in preview)
FAIL shouldUpdateTheStoredRowInPlace_...:473, shouldUpdateTheNewestRow_...:495,
     shouldWriteTerminationOntoCurrentRow_...:514, shouldInsertANewRow_whenTheNewPriceAlsoCarriesATermination:549,
     shouldWriteNoRowForAPercentagePremium_whenOnlyItsSameDateRowIsAPremium:563,
     shouldWriteOneRow_whenTheSameAppliedChangeIsPostedTwice:589,
     shouldReturnEveryAppliedRow_whenApplyingAllPreviewedChanges:614       (apply always persists, never merges)
ERROR shouldRefuseTheApplyVisibly_whenASelectedDateIsNotAnOhipDate x4      (bad date reached applySelected)
```
These are the failures the brief predicts: future-dated, termination and correction rows are skipped or duplicated, and apply always calls `persist`. On top of those, the visible-refusal test fails because malformed dates reached `applySelected`. Logs: `/tmp/claude-0/s/964493108428/scratchpad/t22-red1.log` and `/tmp/claude-0/s/964493108428/scratchpad/t22-red2.log`.

**GREEN.** Command: `mvn -B -ntp -q test -Dtest='FeeScheduleImportServiceUnitTest,ScheduleOfBenefitsUpdate2ActionUnitTest,ScheduleOfBenefitsActionsUnitTest,BillingServiceDaoIntegrationTest,MutatorActionGetRejectionContractUnitTest,JspOutputEncodingPolicyUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1 && bash scripts/check-i18n-properties.sh`. This is the brief's Step 4 command plus the contract test and the JSP encoding policy test. Exit 0:
```
FeeScheduleImportServiceUnitTest          tests=34 errors=0 skipped=0 failures=0
ScheduleOfBenefitsUpdate2ActionUnitTest   tests=13 errors=0 skipped=0 failures=0
ScheduleOfBenefitsActionsUnitTest         tests=12 errors=0 skipped=0 failures=0
BillingServiceDaoIntegrationTest          tests=46 errors=0 skipped=0 failures=0
MutatorActionGetRejectionContractUnitTest tests=295 errors=0 skipped=0 failures=0
JspOutputEncodingPolicyUnitTest           tests=6 errors=0 skipped=0 failures=0
All locale files are in sync and encoding is clean.
```
Every Keep test the brief names ran and passed unchanged:
- `shouldPreviewChangedCode_withStoredDecimalHalfUpRounding`
- `shouldPreviewExistingCode_withMissingStoredServiceDate`
- `shouldPersistSelectedChanges_withNormalizedDates`
- `shouldLeavePercentagePremiumOutOfThePreview_whenTheFileListsItsPlaceholderPrice`
- `shouldWriteNoRowForAPercentagePremium_whenOneIsPostedBackByHand`
- `shouldCarryTheCodeSettingsForward_whenANewPriceIsApplied`
- `shouldApplySelected_whenChangesParamProvidedAndForceUpdateFalse`

### Other checks
- **Coverage:** I ran JaCoCo on the unit tests and checked every changed line of the 4 changed `src/main/java` files. Missed instructions on changed lines: none in `FeeScheduleImportService`, `FeeScheduleAppliedChange`, `FeeScheduleSelectedChange` or `ScheduleOfBenefitsUpdate2Action`.
- **Lints:**
  - `scripts/lint/check-bdd-test-naming.sh`: PASS.
  - `scripts/lint/check-encoder-null-safety.sh`: PASS.
  - `git diff --check`: clean.
- **SpotBugs** (`-Pspotbugs spotbugs:spotbugs -Dspotbugs.onlyAnalyze=<the 4 classes>`, offline): no findings on new code. The findings it does report are older and sit on lines this task did not change: CT_CONSTRUCTOR_THROW on the service constructors and EI_EXPOSE_REP2 on the action constructor.

## Files changed
- `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/FeeScheduleImportService.java`
- `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/dto/FeeScheduleAppliedChange.java`
- `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/dto/FeeScheduleSelectedChange.java`: not in the brief; added for the dispatch's validation rule.
- `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/web/ScheduleOfBenefitsUpdate2Action.java`: not in the brief; sets `invalidChangeRows`.
- `src/main/webapp/WEB-INF/jsp/billing/CA/ON/ScheduleOfBenefitsUpload.jsp`
- `src/main/resources/oscarResources_{en,es,fr,pl,pt_BR}.properties`: `terminatesOn` and `invalidSelectedChange`, after `valueUpdatedTo`.
- `docs/billing-ontario-module.md`
- `src/test/java/.../billings/ca/on/service/FeeScheduleImportServiceUnitTest.java`
- `src/test/java/.../billings/ca/on/web/ScheduleOfBenefitsUpdate2ActionUnitTest.java`
- `src/test/java/.../commn/dao/BillingServiceDaoIntegrationTest.java`
- `src/test/java/.../app/contract/MutatorActionGetRejectionContractUnitTest.java`: registration.

## Self-review
- **Brief coverage:** every step is done, apart from the deliberate deviations below.
  - **Percentage guard:** in preview it checks both `existing` and the same-date row, where the brief named only `reference`. This keeps preview and apply consistent: a premium is never priced, whichever row it is stored on.
  - **Flush call:** the integration test uses `entityManager.flush()` instead of `hibernateTemplate.flush()` (the JPA DAO rule).
  - **Validation and visible refusal:** added for posted dates, as the dispatch asked.
- **Security and privacy:**
  - No new log lines.
  - The refusal text names a row number only, never a patient; fee codes are not PHI.
  - JSP output goes through `<carlos:encode>`. The row number reaches `<fmt:param>` as an Integer the server produces.
  - The privilege check is untouched.
- **Interaction with Task 23:** Task 23 adds `ownFeeCodesNote` after `updateAssistantFees` and `updateAnaesthetistFees`. Those keys sit above `valueUpdatedTo`, so my two new keys do not shift Task 23's anchor; it should find the anchor by key name in any case.

## Concerns
1. **Preview errors are still not shown row by row.** The upload page shows preview validation errors only as the generic "problem uploading this SOB file" banner (`outcome == 'exception'`), and the rows are not listed. This is how the page already behaved, and it now also covers a malformed termination date in the file (the brief's "line" error). The global "Visible refusals" rule asks that each refused row be named by row number. Rendering the `FeeScheduleValidationError` list on the upload page was outside this brief, and I did not do it. The controller may want it as a follow-up, or folded into Task 46's browser check.

---

## Fix round 1 (review finding 1 raised to Important, plus Minor 2, 3 and 4)

**Commit:** `dfe9c9bbff` fix(billing): fee schedule upload names unreadable lines and force update applies nothing with them (#7154 D3)

### What changed
1. **Unreadable file lines are named on the upload page.**
   - `ScheduleOfBenefitsUpload2Action` sets `previewLineErrors`, built by the package-private static `lineErrorViews`. Each entry is `{line, reason}`: the 1-based file line number as a String, and the error message.
   - Errors with no line number (line 0, the unreadable-stream case) are left out of the list. The generic banner already covers them.
   - The JSP renders the list inside the existing `outcome == 'exception'` danger alert. Each line uses the new key `sobUpload.fileLineError` ("Line {0} of the file could not be read: {1}"). The list is followed by `sobUpload.fileLinesNotImported` ("No fees were changed. Correct these lines in the file and upload it again.").
   - The reason goes through `<carlos:encode>` inside `<fmt:param>`.
   - I used a separate attribute rather than iterating `validationErrors`. The apply action reuses `validationErrors` for a `List<String>`, and `${e.lineNumber}` would throw on a String.
2. **Date reasons name the column.** `FeeScheduleImportService.parseLine` now parses each date through a new `fileDate(column, raw, parser)` helper. It restates a failure as `The termination date 20261301 is not a yyyyMMdd date`, or `The effective date 20260400 is not a yyyyMMdd date`. The value is passed through `LogSafe.sanitizeForDisplay`. The field stays `line`.
3. **Force update is all or nothing.** The action now sets `forceUpdate = result.forceUpdate() && result.validationErrors().isEmpty()`.
   - With any line error, the action returns `exception`, sets the `forceUpdate` attribute to false and shows the named lines.
   - It never forwards to `benefitScheduleChange`, so nothing is applied.
4. **Refused selected changes are named by something the user can find (Minor 3).**
   - The result page no longer shows the preview table, so a position among the ticked boxes named nothing the user could find.
   - `ScheduleOfBenefitsUpdate2Action.invalidChangeView` now produces `{code, position}`:
     - `code` is the first `|` field when it matches `[A-Za-z0-9_]{1,12}`. A fee code is not PHI, and the code is still HTML-encoded on output.
     - otherwise `code` is empty, and the change is named by `position` among the selected changes.
   - Both values are Strings, so `fmt:param` never prints "1,186".
   - The request attribute `invalidChangeRows` is replaced by `invalidChanges`.
   - The JSP chooses between `sobUpload.invalidSelectedChange` ("The selected change for {0} has a price or date that is not valid, so no changes were applied.", reworded from the row form) and the new `sobUpload.invalidSelectedRow` ("Selected change {0} could not be read, so no changes were applied.").
   - `validationErrors` is unchanged, so the existing tests still pass.
5. **The HEAD test asserts `Allow: POST` (Minor 4).**
6. **i18n:** the four keys are in all five bundles, after `terminatesOn`, with \uXXXX escapes. The French uses ’ and   and contains no ASCII apostrophe, so MessageFormat is safe.
7. **Docs:** the D3 bullet now says refused selected changes are named by fee code, and unreadable file lines by line number, with nothing applied, Force update included.

### Tests added or changed
- **`FeeScheduleImportServiceUnitTest`:**
  - `shouldReportALineError_whenTheTerminationDateIsNotADate` now also asserts the message.
  - New `shouldReportALineError_whenTheEffectiveDateHasDayZero` (review Minor 2): a good line 1 plus line 2 with effective date `20260400` gives one error on line 2 with "The effective date 20260400 is not a yyyyMMdd date". The service still previews the good line; the action is what refuses the file.
- **`ScheduleOfBenefitsActionsUnitTest`**: the first two tests drive the real `FeeScheduleImportService` over a mocked DAO:
  - `shouldNameTheUnreadableLine_whenTheFileHasABadTerminationDate`: a good line and a bad termination date, without Force update. Expects `exception` and `previewLineErrors == [{line "2", reason "The termination date 20261301 is not a yyyyMMdd date"}]`.
  - `shouldApplyNothing_whenForceUpdateMeetsAnUnreadableLine`: the same file with Force update. Expects `exception` (not `forceUpdate`), the `forceUpdate` attribute false, the same named error, and the DAO's `persist` and `merge` never called.
  - `shouldForwardForceUpdate_whenTheFileHasNoUnreadableLine`: a clean file still forwards.
  - `shouldGiveLineNumbersAsText_whenThePreviewNamesLines`: line 0 is excluded, 1186 becomes "1186", and a null message becomes "".
- **`ScheduleOfBenefitsUpdate2ActionUnitTest`:**
  - The parameterized refusal test now expects `invalidChanges == [{code "A765A", position "2"}]`.
  - New `shouldNameARefusedChangeByPositionAsText_whenItCarriesNoFeeCode`: 1187 posted values, where `not-a-valid-change` and a markup code are refused as `{code "", position "1186"}` and `{code "", position "1187"}` (Strings).
  - The HEAD test now checks `Allow`.

### RED
Command: `mvn -B -ntp -q test -Dtest='FeeScheduleImportServiceUnitTest,ScheduleOfBenefitsUpdate2ActionUnitTest,ScheduleOfBenefitsActionsUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`, run against the previous `src/main` (stashed, then restored).
- **First run** (compile): `cannot find symbol ... method lineErrorViews(...)`.
- **Second run**, with that one test temporarily removed: `Tests run: 64, Failures: 10`, made up of:
  - both service line-error tests (message not naming the column);
  - `shouldApplyNothing_whenForceUpdateMeetsAnUnreadableLine:272`: `expected: "exception" but was: "forceUpdate"`, which is the silent Force-update drop;
  - `shouldNameTheUnreadableLine…` and `shouldForwardForceUpdate…`: `previewLineErrors` was null;
  - the update-action refusal tests: `invalidChanges` was absent.

### GREEN
Command: `mvn -B -ntp -q test -Dtest='FeeScheduleImportServiceUnitTest,ScheduleOfBenefitsUpdate2ActionUnitTest,ScheduleOfBenefitsActionsUnitTest,BillingServiceDaoIntegrationTest,MutatorActionGetRejectionContractUnitTest,JspOutputEncodingPolicyUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1 && bash scripts/check-i18n-properties.sh`. Exit 0:
```
FeeScheduleImportServiceUnitTest          tests=35 errors=0 skipped=0 failures=0
ScheduleOfBenefitsUpdate2ActionUnitTest   tests=14 errors=0 skipped=0 failures=0
ScheduleOfBenefitsActionsUnitTest         tests=16 errors=0 skipped=0 failures=0
BillingServiceDaoIntegrationTest          tests=46 errors=0 skipped=0 failures=0
MutatorActionGetRejectionContractUnitTest tests=295 errors=0 skipped=0 failures=0
JspOutputEncodingPolicyUnitTest           tests=6 errors=0 skipped=0 failures=0
All locale files are in sync and encoding is clean.
```

### Other checks
- **JaCoCo** (from that run): no missed instruction on any line changed since a9983f6a80 in the 5 changed `src/main/java` files. These are the 4 from the task, plus `ScheduleOfBenefitsUpload2Action`.
- **Lints:** BDD naming PASS, encoder null-safety PASS, `git diff --check` clean.

### Notes
- `ScheduleOfBenefitsUpload2Action` is newly changed on the branch, so Task 51 needs a coverage-floor record for it.
- Not addressed: review Minor 5 (the extra DAO query per line). The review noted it only, and it is acceptable for an admin import.
