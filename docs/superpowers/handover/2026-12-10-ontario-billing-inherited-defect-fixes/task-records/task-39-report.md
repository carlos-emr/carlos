# Task 39 report: D6, Manage Billing Service Code edits the chosen fee row

Status: DONE_WITH_CONCERNS (minor; see Concerns)
Commit: 9cabdd3a7f fix(billing): service code edit saves the chosen fee row and keeps its style (#7154 D6)
Base: 790efd3005 (Task 35's `parseGstFlag` change in `updateCodeByName` and its tests are untouched)

## What was implemented

`ServiceCodePersister` (found by method name; the brief's line numbers were stale):
- `findSubmittedBillingService`: a posted id returns the row only when it exists and its
  `serviceCode` equals the submitted code; otherwise `null`. Without an id, a row is returned
  only when `findByServiceCode` has exactly one row; with zero or several rows the result is `null`.
  `null` keeps the existing refusal ("<code> is not updated. Action failed! Try edit it again.",
  alert `error`, action `edit<code>`). No new message.
- `handleAddSubmit`: the same-date check now runs before the `BillingPercLimit` persist (just
  before `dao.persist(bs)`), the list is typed `List<BillingService>` (raw type and
  `@SuppressWarnings` removed), and the refusal returns
  `Map.of(getMyStandardDate(existing.getBillingserviceDate()), existing.getId().toString())`
  for `existing = scadList.get(0)`.
- `populatePropFromRequest`: when `servicecodeStyle` is non-null and does not start with "-1",
  sets `displaystyle` to the part before the first ",".

`AddEditServiceCodeViewModelAssembler`:
- `handleSingleEdit`: the row check also requires `serviceCode.equals(bs.getServiceCode())`; on a
  match every `findByServiceCode(serviceCode)` row goes into `codes` (same loop as `handleSearch`)
  and `prop` is filled from the chosen row (so the JSP marks the chosen date `selected`).
- `applyMutationResult`: `state.cssStyles = loadCssStyles();`.

`addEditServiceCode.jsp`: `fn:length(addEditModel.codes) > 0`, so a single row also posts its
`billingservice_no`. JSP comment only; no new output, no `lang="en"`.

Action GET behaviour (Keep, F9): `AddEditServiceCode2Action` untouched.

## Round trip after a same-date refusal (controller request)

Path: `handleAddSubmit` refusal `codes() = {"2026-01-01":"42"}`, `prop.billingservice_date =
"2026-01-01"`, action `editA003A` -> `assemble(..., mutationResult)` -> `applyMutationResult`
copies `codes`/`prop`/`action` into the view model -> JSP now renders the selector for one row,
with option value 42 and `selected` because `prop['billingservice_date'] == key` -> the next
Save posts `billingservice_no=42`, `action=editA003A` -> `findSubmittedBillingService` finds row
42, its code matches, so exactly that row is merged.

Covered by:
- `ServiceCodePersisterUnitTest.shouldNotPersistPercLimit_whenSameDateEntryExists` and
  `shouldReturnDuplicateDateResultAndNotPersistService_whenAddEditAddFindsSameDate` (persister
  output `codes()`).
- `AddEditServiceCodeViewModelAssemblerUnitTest.shouldSaveSameDateRow_whenSavingAfterSameDateAddRefusal`
  (NEW, extra): real `ServiceCodePersister` plus assembler on shared mocked DAOs. The refusal
  page has codes exactly `{2026-01-01=42}`, `prop.billingservice_date` equals that key (the
  JSP's `selected` test), `displaystyle` "3"; the id the page posts (`codes[prop date]`) is fed
  into the next Save, which succeeds, merges exactly once and only row 42 (the newest row 43 keeps
  its description), and persists nothing.
- `AddEditServiceCodeViewModelAssemblerUnitTest.shouldPostRowIdWheneverOneRowExists_forPageContract`
  (JSP contract: the one-row selector renders, so its id is posted).

## Refusal visibility (controller request)

Edit refusals (wrong-code id, missing id, several rows with no id) all return alert `error`,
message `<code> is not updated. Action failed! Try edit it again.`; `applyMutationResult`
copies the message into the view model, which the JSP renders in the alert div
(`${addEditModel.message}`, pre-encoded via `SafeEncode.forHtml`). Covered by:
- `ServiceCodePersisterUnitTest.shouldRefuseEdit_whenRowIdBelongsToAnotherCode`,
  `shouldRefuseEdit_whenRowIdDoesNotExist`, `shouldRefuseEdit_whenNoRowIdAndCodeHasSeveralRows`
  (each asserts "is not updated", no merge, no perc-limit interaction).
- `AddEditServiceCodeViewModelAssemblerUnitTest.shouldShowNotUpdatedError_whenPersisterRefusesEdit`
  (NEW, extra): runs each of the three refusals through the real persister and the assembler and
  asserts the page model has alert `error`, the exact "A001A is not updated. Action failed! Try
  edit it again." message, action `editA001A`, the posted style kept (`displaystyle` "3"), and
  no merge. No silent no-op path exists. The malformed-id path still throws
  `BillingValidationException` (Keep test `shouldRejectMalformedBillingServiceNo_whenEditingExistingCode`).

## Tests

New/changed in `ServiceCodePersisterUnitTest` (brief): `shouldRefuseEdit_whenRowIdBelongsToAnotherCode`,
`shouldRefuseEdit_whenRowIdDoesNotExist` (style "-1,None", asserts no `displaystyle`; also covers the
"-1" branch), `shouldRefuseEdit_whenNoRowIdAndCodeHasSeveralRows`, `shouldEditOnlyRow_whenNoRowIdAndCodeHasOneRow`,
`shouldNotPersistPercLimit_whenSameDateEntryExists` (also asserts no `BillingService` persist), updated
`shouldReturnDuplicateDateResultAndNotPersistService_whenAddEditAddFindsSameDate` (id 7, date 2026-05-01,
`codes()` `{"2026-05-01":"7"}`).

New in `AddEditServiceCodeViewModelAssemblerUnitTest` (brief): `shouldListAllRowsAndSelectChosen_whenEditingSingleOlderRow`,
`shouldRenderNoRow_whenChosenRowBelongsToAnotherCode`, `shouldReloadCssStyles_whenRenderingMutationResult`,
`shouldPostRowIdWheneverOneRowExists_forPageContract`. Extra: `shouldSaveSameDateRow_whenSavingAfterSameDateAddRefusal`,
`shouldShowNotUpdatedError_whenPersisterRefusesEdit`.

Coverage of changed lines: every new branch outcome is executed: id path (match, other code, null row),
no-id path (one row, several rows), style (null, "-1...", "3,..."), same-date refusal and the moved
perc-limit persist (both existing add tests), assembler code match/mismatch, CSS reload.

Browser check: none added. This task's visible changes (one-row selector, style kept after a
message) could be added to the plan's Tasks 43-49 scripts; `scripts/billing-service-code-admin-playwright-checks.js`
and `scripts/billing-on-gst-css-benefit-playwright-checks.js` already drive this page and do not rely on
the old no-id first-row fallback (search of a multi-row code now posts the selected newest row's id, the same row
the fallback picked).

### RED

Command:
`mvn -B -ntp -q test -Dtest='ServiceCodePersisterUnitTest,AddEditServiceCodeViewModelAssemblerUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`

Exit 1. Failures exactly in the brief's predicted set (another-code, several-rows, same-date x2,
single-row listing, other-code render, CSS, page contract) plus the two extra round-trip/refusal tests.
`shouldRefuseEdit_whenRowIdDoesNotExist` and `shouldEditOnlyRow_whenNoRowIdAndCodeHasOneRow` passed
before the fix, as the brief predicts (they pin behaviour that must not regress).

```
expected: "error"
 but was: "success"
expected: {"2026-05-01"="7"}
 but was: {}
expected: "error"
 but was: "success"
org.mockito.exceptions.verification.NeverWantedButInvoked: 
billingPercLimitDao.persist(
expected: "error"
 but was: "success"
Expecting empty but was: {"2025-01-01"="1"}
Expected size: 1 but was: 0 in:
Expecting actual:
Actual and expected should have same size but actual size is:
while expected size is:
Actual and expected should have same size but actual size is:
while expected size is:
[ERROR]   AddEditServiceCodeViewModelAssemblerUnitTest.shouldListAllRowsAndSelectChosen_whenEditingSingleOlderRow:163 
Actual and expected should have same size but actual size is:
while expected size is:
[ERROR]   AddEditServiceCodeViewModelAssemblerUnitTest.shouldPostRowIdWheneverOneRowExists_forPageContract:205 
Expecting actual:
[ERROR]   AddEditServiceCodeViewModelAssemblerUnitTest.shouldReloadCssStyles_whenRenderingMutationResult:197 
Expected size: 1 but was: 0 in:
[ERROR]   AddEditServiceCodeViewModelAssemblerUnitTest.shouldRenderNoRow_whenChosenRowBelongsToAnotherCode:179 
Expecting empty but was: {"2025-01-01"="1"}
[ERROR]   AddEditServiceCodeViewModelAssemblerUnitTest.shouldSaveSameDateRow_whenSavingAfterSameDateAddRefusal:233 
Actual and expected should have same size but actual size is:
while expected size is:
[ERROR]   AddEditServiceCodeViewModelAssemblerUnitTest.shouldShowNotUpdatedError_whenPersisterRefusesEdit:273 [row id 17] 
expected: "error"
 but was: "success"
[ERROR]   ServiceCodePersisterUnitTest.shouldNotPersistPercLimit_whenSameDateEntryExists:404 
billingPercLimitDao.persist(
[ERROR]   ServiceCodePersisterUnitTest.shouldRefuseEdit_whenNoRowIdAndCodeHasSeveralRows:374 
expected: "error"
 but was: "success"
[ERROR]   ServiceCodePersisterUnitTest.shouldRefuseEdit_whenRowIdBelongsToAnotherCode:345 
expected: "error"
 but was: "success"
[ERROR]   ServiceCodePersisterUnitTest.shouldReturnDuplicateDateResultAndNotPersistService_whenAddEditAddFindsSameDate:316 
expected: {"2026-05-01"="7"}
 but was: {}
[ERROR] Tests run: 35, Failures: 10, Errors: 0, Skipped: 0
```

Detail for the perc-limit test:
```
[ERROR] io.github.carlos_emr.carlos.billings.ca.on.service.ServiceCodePersisterUnitTest.shouldNotPersistPercLimit_whenSameDateEntryExists -- Time elapsed: 0.015 s <<< FAILURE!
org.mockito.exceptions.verification.NeverWantedButInvoked: 

billingPercLimitDao.persist(
    <any io.github.carlos_emr.carlos.billing.CA.ON.model.BillingPercLimit>
```

### GREEN

Same command, exit 0. Surefire reports:
```
Tests run: 26, Failures: 0, Errors: 0, Skipped: 0 -- in io.github.carlos_emr.carlos.billings.ca.on.service.ServiceCodePersisterUnitTest
Tests run: 9, Failures: 0, Errors: 0, Skipped: 0 -- in io.github.carlos_emr.carlos.billings.ca.on.assembler.AddEditServiceCodeViewModelAssemblerUnitTest
```
Every new test listed passed (surefire XML testcase entries, e.g. `shouldShowNotUpdatedError_whenPersisterRefusesEdit`,
`shouldSaveSameDateRow_whenSavingAfterSameDateAddRefusal`, `shouldNotPersistPercLimit_whenSameDateEntryExists`,
`shouldRefuseEdit_whenRowIdBelongsToAnotherCode`, ... with no failure elements).

### Step 4 (brief's full command) plus the GET contract test

Command:
`mvn -B -ntp -q test -Dtest='ServiceCodePersisterUnitTest,AddEditServiceCodeViewModelAssemblerUnitTest,AddEditServiceCode2ActionUnitTest,PrivateBillingCodeCreationIntegrationTest,MutatorActionGetRejectionContractUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`

Exit 0:
```
Tests run: 26, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.106 s -- in io.github.carlos_emr.carlos.billings.ca.on.service.ServiceCodePersisterUnitTest
Tests run: 9, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.024 s -- in io.github.carlos_emr.carlos.billings.ca.on.assembler.AddEditServiceCodeViewModelAssemblerUnitTest
Tests run: 6, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 0.276 s -- in io.github.carlos_emr.carlos.billings.ca.on.web.AddEditServiceCode2ActionUnitTest
Tests run: 8, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 23.31 s -- in io.github.carlos_emr.carlos.commn.dao.PrivateBillingCodeCreationIntegrationTest
Tests run: 301, Failures: 0, Errors: 0, Skipped: 0, Time elapsed: 10.46 s -- in io.github.carlos_emr.carlos.app.contract.MutatorActionGetRejectionContractUnitTest
```
All Keep tests named in Step 4 exist under those names and pass unchanged:
`shouldUpdateServiceCodeAndPercLimit_whenAddEditSaveEditsExistingCode`,
`shouldRejectMalformedBillingServiceNo_whenEditingExistingCode`,
`shouldPersistServiceCodeAndPercLimit_whenAddEditSaveAddsNewCode`. Task 35's gst tests pass.
`AddEditServiceCode2ActionUnitTest` (GET Keep) and `MutatorActionGetRejectionContractUnitTest` pass; the
action is unchanged so no registration change was needed.

### Lints
- `bash scripts/lint/check-encoder-null-safety.sh`: `Total violating files : 0`, `Result: PASS`.
- `bash scripts/lint/check-bdd-test-naming.sh`: `BDD test naming check passed. Scanned 620 files.`
- JSP has no `lang="en"`.

## Files changed
- src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/ServiceCodePersister.java
- src/main/java/io/github/carlos_emr/carlos/billings/ca/on/assembler/AddEditServiceCodeViewModelAssembler.java
- src/main/webapp/WEB-INF/jsp/billing/CA/ON/addEditServiceCode.jsp
- src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/ServiceCodePersisterUnitTest.java
- src/test/java/io/github/carlos_emr/carlos/billings/ca/on/assembler/AddEditServiceCodeViewModelAssemblerUnitTest.java

## Self-review
- Matches the brief's Step 3 one for one; no signature change; no new message text; no i18n key.
- Security: `hasPrivilege` and GET handling untouched; no SQL change; no new logging; refusal text is the
  existing constant plus `SafeEncode.forHtml(serviceCode)`; the style id put in `prop` is rendered only by
  `<c:if test="${prop['displaystyle'] == __cs.id}">` (comparison, not output).
- `request.serviceCode()` is non-null at `findSubmittedBillingService` (handleEditSubmit refuses null first);
  `serviceCode` is non-null at the assembler check (early return).

## Concerns
- After an edit refusal (wrong-code id, missing id, several rows with no id) the result carries no `codes`,
  so the page has no selector; a further Save on a code with several rows is refused again with the same
  visible message until the user searches. This is the brief's design ("Null keeps the existing refusal");
  visible, not silent, but the user has to press Search.
- The moved `scadList != null` guard keeps its pre-existing null branch, which no test drives (the DAO
  returns `getResultList()`, never null). The line itself is covered; flagging in case Task 51's floor wants
  branch outcomes on moved lines.
- No Playwright check added in this task (see Tests).

## Fix round 1 (review Important #1 and #2)

Commit: 8553337247 fix(billing): keep typed perc limits and show a refused entry choice (#7154 D6)
(new commit, same trailer block, not amended, not pushed; JSP not touched)

### Important #1: typed percentage/min/max survive a same-date refusal and are stored on the next Save
- `ServiceCodePersister.handleAddSubmit` same-date refusal: `prop` already carried `percentage`
  (from the unsaved row, which holds the posted percentage); it now also carries the posted `min`
  and `max` (`setIfPresent`), so the page renders them again. Still nothing is persisted on refusal.
- `ServiceCodePersister.upsertPercLimit`: looks up the limit for the code and the posted issue date;
  merges it if found, otherwise persists a new limit for that date. Before, when the code had limits
  for other dates only, nothing was stored while the result said "is updated".
- Limit model: `billing_perc_limit` is keyed by (service code, effective date). The add path writes one
  per fee row's issue date and the page reads limits back by the row's date
  (`findByServiceCodeAndEffectiveDate`), so "store limits for that date" means the row's posted issue
  date. Not ambiguous; the only judgement call is create-vs-drop when that date has none, and creating
  keeps the typed input. The old "code has no limits at all" case behaves exactly as before (persist).

### Important #2: a refused Edit Entry choice is visible
- `AddEditServiceCodeViewModelAssembler.handleSingleEdit`: a missing row, another code's row, or a
  malformed id now sets alert `error` and the new constant message
  `"The chosen entry no longer matches service code " + SafeEncode.forHtml(code) + ". Please search the service code again."`
  (no existing constant fit; same style and encoding as the page's other code-naming messages; no row
  id echoed). `codes` stays empty, action stays `search`, action2 empty; `prop.service_code` keeps the
  typed code so the user can press Search directly. The malformed-id case also got the message because
  it was the same silent fall-through (its existing `LogSafe` warn log is unchanged).

### Tests
- Extended `AddEditServiceCodeViewModelAssemblerUnitTest.shouldSaveSameDateRow_whenSavingAfterSameDateAddRefusal`:
  add with percentage "0.50", min "10.00", max "90.00", the code having a limit only for 2026-06-01.
  Asserts the refusal page renders percentage/min/max, no limit persisted at refusal; the next Save is
  built from the rendered prop, merges only row 42 (percentage "0.50") and persists exactly one limit
  (A003A, 10.00/90.00, effective 2026-01-01), no limit merge.
- New `ServiceCodePersisterUnitTest.shouldKeepTypedLimits_whenSameDateEntryExists` and
  `shouldPersistPercLimitForRowDate_whenCodeHasLimitsForOtherDatesOnly`.
- `shouldRenderNoRow_whenChosenRowBelongsToAnotherCode` now also asserts alert `error`, the exact
  message and the kept code. New `shouldShowEntryMismatchError_whenChosenRowNoLongerExists` (id 77,
  message does not contain "77", codes empty, action "search", no row lookup),
  `shouldShowEntryMismatchError_whenChosenRowIdIsMalformed`, and
  `shouldEncodeTypedCode_whenChosenRowBelongsToAnotherCode` (typed `<b>X` appears as `&lt;b&gt;X`).
- Keep tests unchanged and passing, including `shouldUpdateServiceCodeAndPercLimit_whenAddEditSaveEditsExistingCode`
  (merge path) and `shouldPersistServiceCodeAndPercLimit_whenAddEditSaveAddsNewCode`.

### RED
Command: `mvn -B -ntp -q test -Dtest='ServiceCodePersisterUnitTest,AddEditServiceCodeViewModelAssemblerUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` (exit 1)
```
[ERROR]   AddEditServiceCodeViewModelAssemblerUnitTest.shouldEncodeTypedCode_whenChosenRowBelongsToAnotherCode:237 
Expecting actual:
[ERROR]   AddEditServiceCodeViewModelAssemblerUnitTest.shouldRenderNoRow_whenChosenRowBelongsToAnotherCode:184 
expected: "error"
 but was: "info"
[ERROR]   AddEditServiceCodeViewModelAssemblerUnitTest.shouldSaveSameDateRow_whenSavingAfterSameDateAddRefusal:301 
expected: "10.00"
 but was: null
[ERROR]   AddEditServiceCodeViewModelAssemblerUnitTest.shouldShowEntryMismatchError_whenChosenRowIdIsMalformed:220 
expected: "error"
 but was: "info"
[ERROR]   AddEditServiceCodeViewModelAssemblerUnitTest.shouldShowEntryMismatchError_whenChosenRowNoLongerExists:203 
expected: "error"
 but was: "info"
[ERROR]   ServiceCodePersisterUnitTest.shouldKeepTypedLimits_whenSameDateEntryExists:429 
expected: "10.00"
 but was: null
[ERROR]   ServiceCodePersisterUnitTest.shouldPersistPercLimitForRowDate_whenCodeHasLimitsForOtherDatesOnly:408 
Wanted but not invoked:
[ERROR] Tests run: 40, Failures: 7, Errors: 0, Skipped: 0
```
Each failure is the predicted one: refusal prop has no min (persister and round-trip tests), no limit
persisted for the row's date, and the entry-choice paths render alert "info" with the generic prompt
(the encoding test fails on the same missing message).

### GREEN, Step 4 command plus MutatorActionGetRejectionContractUnitTest
Command: `mvn -B -ntp -q test -Dtest='ServiceCodePersisterUnitTest,AddEditServiceCodeViewModelAssemblerUnitTest,AddEditServiceCode2ActionUnitTest,PrivateBillingCodeCreationIntegrationTest,MutatorActionGetRejectionContractUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` (exit 0)
```
Tests run: 28, Failures: 0, Errors: 0, Skipped: 0 -- in io.github.carlos_emr.carlos.billings.ca.on.service.ServiceCodePersisterUnitTest
Tests run: 12, Failures: 0, Errors: 0, Skipped: 0 -- in io.github.carlos_emr.carlos.billings.ca.on.assembler.AddEditServiceCodeViewModelAssemblerUnitTest
Tests run: 6, Failures: 0, Errors: 0, Skipped: 0 -- in io.github.carlos_emr.carlos.billings.ca.on.web.AddEditServiceCode2ActionUnitTest
Tests run: 8, Failures: 0, Errors: 0, Skipped: 0 -- in io.github.carlos_emr.carlos.commn.dao.PrivateBillingCodeCreationIntegrationTest
Tests run: 301, Failures: 0, Errors: 0, Skipped: 0 -- in io.github.carlos_emr.carlos.app.contract.MutatorActionGetRejectionContractUnitTest
```
Lints: `check-bdd-test-naming.sh` passed (620 files); `check-encoder-null-safety.sh` Result: PASS (run
although the JSP was not touched).

### Notes
- Minors left alone as instructed.
- Observation, pre-existing and not changed: for a percentage code the stored fee is ".00", which the
  page renders in the Fee box (search and refusal pages alike), and the page's `checkAllFields` then
  refuses a Save with both a fee and a percentage until the user clears the Fee box. Visible, not silent;
  worth a follow-up.
