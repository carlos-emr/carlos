# Task 13 report: INR batch double-submit and already-billed guard (#7154 A8)

**Status:** DONE
**Commit:** `9e0f9ed4fa` fix(billing): guard INR batch generation against repeats and same-day rebilling (#7154 A8)
**Base:** `0c10e20380`

## What was implemented

- `FormSubmissionGuard.Scope.INR_BATCH` (after `FLOWSHEET_CREATE`), documented as the INR Batch
  Billing generate actions, no binding.
- `BillingInrDao.findForUpdate(Integer)`: native `SELECT * FROM billinginr WHERE billinginr_no = ?1
  FOR UPDATE`, mapped to `BillingInr`. Returns null for a null id or a missing row. Same shape as
  `BillingONCHeader1DaoImpl.findForUpdate`.
- New `billings/ca/on/validator/InrBillingServiceDateValidator`: a final class with a private
  constructor. `alreadyBilled(rows, serviceDate)` returns, in input order, the ids of rows with status
  `"A"`, a non-null `createDateTime`, and the same local day as the service date (using epoch millis
  and the system zone). A null list or a null date returns an empty list.
- `BillingInrReportViewModel`: new `formSubmissionToken` and `refusalMessage` fields (null becomes
  empty), with getters and builder setters of the same names.
- `BillingInrReportViewModelAssembler`:
  - `assemble` now issues an `INR_BATCH` token.
  - New `assembleAfterRefusal(request, loggedInInfo, refusalMessage)` builds the same model with a
    fresh token and the message. `providerView` is `provider_no`, or `all` when that is blank.
  - Both share a private `build(...)`. The old logic is unchanged.
- Both generate actions (constructors as the brief specifies) now run this sequence after the
  unchanged session, privilege and POST checks:
  1. Read the posted `inrbilling<id>` ids: each id once, in ascending order. This happens before
     the claim, so nothing can throw between taking the token and closing it.
  2. Call `FormSubmissionGuard.attempt(..., INR_BATCH, null, DEFAULT_WAIT_MILLIS)`. The verdicts
     are handled like this:
     - `ABSENT`: refused as `STALE`.
     - `ALREADY_SAVED`: the legacy action runs `closeWindow(response)` (the new private helper, also
       used for the normal end); the ON action returns `SUCCESS`.
     - `PROCEED`: continue.
     - Any other verdict: refused with that verdict.
  3. Run one `TransactionTemplate` with `claim.storageStarted()` first. If the id list is empty,
     return. Otherwise:
     - Parse the service date. If it is missing or unreadable, set rollback-only and refuse with
       `billing.inr.serviceDateMissing`.
     - Lock every id with `findForUpdate`, dropping nulls.
     - Run the validator. If any row is already billed, set rollback-only and refuse with
       `MessageFormat(billing.inr.alreadyBilledRows, billed, selected)`.
     - Otherwise run the existing loop body (`search_inrbilling_dt_billno` then persist). The legacy
       action now parses `clinic_no` once, before that loop.
  4. On a refusal: HTTP 409, `Cache-Control: no-store`, `reportInrModel =
     assembleAfterRefusal(...)`, and result `refused`. Otherwise `claim.saved("billed")`.
  - The `creator` line is untouched (that is Task 16).
- `struts-billing.xml`: both actions get `submissionRefused` (pointing to `formSubmissionRefused.jsp`)
  and `refused` (pointing to `reportINR.jsp`).
- `reportINR.jsp`:
  - The banner `#inr-billing-refused` (`<carlos:encode>`) sits under the `<h3>`.
  - The hidden `carlosFormSubmission` input (`carlos:forHtmlAttribute`) sits beside `curUser`.
  - The header comment is updated. There is no `lang="en"` on `<html>`.
- i18n: `billing.inr.alreadyBilledRows` and `billing.inr.serviceDateMissing` are in all five bundles
  after `admin.admin.btnINRBatchBilling`. The bundles are ASCII with `\uXXXX` escapes.
  - es and fr say "RIN", matching their existing INR label.
  - The page's column label stays hard-coded English, so the translations quote "Last Bill Date".
  - The fr `alreadyBilledRows` doubles its apostrophe (`n''a`) because it goes through
    MessageFormat. `serviceDateMissing` is read with `getString` and does not.
- `docs/form-submission-guard.md`: an INR Batch Billing paragraph after Task 12's A18 paragraph. It
  covers the scope with no binding, ABSENT counted as STALE, the ascending lock order, the same-day
  status-A refusal of the whole batch (409 and banner), the service-date refusal, one transaction
  instead of per-row commits, and the earlier-date Keep.
- Standing rule (no writes on GET): both actions were already POST-only. They are now registered in
  `MutatorActionGetRejectionContractUnitTest`:
  - `unconditionalMutators()` with `_billing`/`w`, plus `IN_SCOPE_EXPLICIT_CLASSES`.
  - A constructor-instantiation branch in `instantiateAction`: the privilege mock is the granted
    `securityInfoManager`; every other parameter (DAOs, persister, assembler,
    `PlatformTransactionManager`) is a tracked auto-mock and must see no interaction.
  - A mutation check confirmed the contract test drives them. Adding a `findForUpdate(0)` call before
    the POST check in the ON action made the contract test fail with "No interactions wanted here" at
    that line. The change was then reverted.
  - The route alone picks the write, so no `HttpMethodGuardFilter.MUTATION_INTENT_PARAMS_BY_ROUTE`
    entry is needed.

## Tests

Brief-named tests, all present:
- Both action tests: `newAction()` uses the `@Mock` assembler and a `RecordingTransactionManager`;
  `setUp` posts an `INR_BATCH` token; the legacy clinic-number test also posts
  `xml_appointment_date`.
- ON action:
  - `shouldRefuseTheWholeBatch_whenARowWasBilledOnTheServiceDate`: result `refused`, 409,
    `reportInrModel`, the exact message, no `addOneClaimHeaderRecord`, `rollbacks == 1`.
  - `shouldBillTheRowAgain_whenItWasLastBilledOnAnEarlierDate` (Keep).
  - `shouldReplayTheFirstResult_whenTheSameRenderingIsSubmittedTwice`.
  - `shouldRefuseAsStale_whenNoTokenIsPosted`.
  - `shouldRefuseAsStale_whenTheTokenIsUnknown`.
  - `shouldRefuseTheBatch_whenNoServiceDateIsPosted`.
- Legacy action: the same set, asserting that `mockBillingDao.persist` is never called. Its replay
  test is `shouldCloseTheWindowWithoutBilling_whenTheSameRenderingIsSubmittedTwice`: a fresh response,
  `NONE`, `self.close()`, and `persist` `times(1)`.
- `InrBillingServiceDateValidatorUnitTest`: the four named cases.
- `BillingInrReportViewModelAssemblerUnitTest` (`CarlosUnitTestBase`): the three named cases.
- `BillingInrDaoIntegrationTest`:
  - Adds an `@PersistenceContext(unitName = "entityManagerFactory")` EntityManager.
  - `shouldReturnTheRow_whenLockingItForUpdate`.
  - `shouldReturnNull_whenLockingAMissingOrNullId`.
  - `shouldReturnAcceptedRowsAndSkipDeletedOnes_whenSearchingForBilling` (Keep; persists a
    `Demographic` as `CaseManagementPrintVisibilityIntegrationTest` does).

Additional tests (Additional tests rule and the dispatch's all-or-nothing and no-write-on-GET
requirements):
- Both action unit tests:
  - `shouldBillNothing_whenOneOfSeveralRowsWasBilledOnTheServiceDate`: rows 3 and 7 are posted and 7
    is billed today. The message reads "1 of the 2". There is no claim, persist or merge for row 3
    either, and it rolls back.
  - `shouldLockTheRowsInAscendingOrder_whenSeveralRowsArePosted`: 12 and 3 are posted. `InOrder`
    shows `findForUpdate(3)`, then `(12)`, then the searches in the same order. One transaction
    begins and one commits.
  - `shouldRollBackTheWholeBatchAndFreeTheToken_whenALaterRowFails`: the second row's persist throws.
    There is one rollback and zero commits, the token then reads `PROCEED`, and (legacy) no close
    script is written.
  - `shouldRefuseAsUnconfirmed_whenTheFirstSubmissionRecordedNoOutcome`: covers the `default`
    verdict branch.
  - `shouldLeaveTheTokenUnclaimed_whenTheRequestIsNotAPost`: GET for ON, HEAD for legacy. Returns
    405, there are no DAO, assembler or transaction interactions, and the token still reads `PROCEED`,
    so the method is refused before the claim.
  - The stale tests also `verifyNoInteractions` on every DAO, the persister and the assembler, and
    check that no transaction began.
- ON only:
  - `shouldRefuseTheBatch_whenTheServiceDateCannotBeRead`.
  - `shouldFreeTheToken_whenTheBatchIsRefused`.
  - `shouldSkipAMissingRow_whenItCannotBeLocked`.
- Legacy only: `shouldEndWithoutAResult_whenTheCloseScriptCannotBeWritten`. It covers the moved
  close-script `IOException` catch and asserts the warning with `LogCapture`.
- Validator:
  - Later the same day still counts.
  - A null status is ignored.
  - Several rows return their ids in input order.
  - A null service date returns nothing.
  - An empty or null list returns nothing.
- Assembler:
  - A second rendering gets a different token.
  - A blank `provider_no` after a refusal lists all providers.
  - The refusal page issues a fresh usable token.
  - With no provider and no user, nothing is listed and the user is empty.
- New H2 integration test `ViewInrBillingGeneration2ActionIntegrationTest`. It uses `CarlosTestBase`
  with `@Transactional(NOT_SUPPORTED)`, real DAOs and the real `PlatformTransactionManager`, so commits
  are real. It cleans up its own rows. Tags: `integration`, `billing`. This is what a mock cannot prove:
  that the DAOs join the batch's single transaction.
  - `shouldBillEachRowOnce_whenTheSameRenderingIsPostedTwice`: two committed bills and detail lines,
    and both INR rows A on the service date. One of them was last billed on an earlier date (Keep).
  - `shouldWriteNothing_whenOneRowWasAlreadyBilledOnTheServiceDate`: 409, zero bills, and the other
    row is untouched.
  - `shouldRollBackTheRowsAlreadyBilled_whenALaterRowFails`: a later row with no amount throws after
    the first row's bill was persisted. Zero bills remain and the first INR row is untouched.

Browser check: A8 is already scheduled in Task 45's Playwright script (replay with a token, without a
token, and a same-day regenerate). No browser script was changed here. The existing INR Playwright
flows (`billing-on-reports-inr-eoy`, `gap-billing-inr-calendar-popup`) submit through the real form,
which now carries the token; their GET probe still expects 405.

## TDD evidence

**RED:**
`mvn -B -ntp -q test -Dtest='ViewInrBillingGeneration2ActionUnitTest,ViewOnInrBillingGeneration2ActionUnitTest,InrBillingServiceDateValidatorUnitTest,BillingInrReportViewModelAssemblerUnitTest,BillingInrDaoIntegrationTest,ViewInrBillingGeneration2ActionIntegrationTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`
gave exit 1, `COMPILATION ERROR`. This was expected: the brief predicted test compilation would fail
on these symbols, which did not exist yet:
```
symbol:   variable INR_BATCH
symbol:   variable InrBillingServiceDateValidator
symbol:   method findForUpdate(int) / findForUpdate(java.lang.Integer) / findForUpdate(<nulltype>)
symbol:   method getFormSubmissionToken() / getRefusalMessage()
symbol:   method assembleAfterRefusal(...)
ViewInrBillingGeneration2ActionUnitTest.java:[149,16] constructor ViewInrBillingGeneration2Action ... cannot be applied to given types;
ViewOnInrBillingGeneration2ActionUnitTest.java:[150,16] constructor ViewOnInrBillingGeneration2Action ... cannot be applied to given types;
```
The first green attempt had three test-side failures, all fixed in the tests:
- The helper stubbed `find(Integer)`, which resolves to `AbstractDao.find(Object)`, while production
  calls `find(int)`.
- The H2 test compared a `java.sql.Timestamp` with `isEqualTo` instead of `hasSameTimeAs`.

**GREEN (full Step 4 command, plus the extra and contract tests):**
`mvn -B -ntp -q test -Dtest='ViewInrBillingGeneration2ActionUnitTest,ViewOnInrBillingGeneration2ActionUnitTest,InrBillingServiceDateValidatorUnitTest,BillingInrReportViewModelAssemblerUnitTest,BillingInrDaoIntegrationTest,FormSubmissionGuardUnitTest,BillingReportViewActionsAuthorizedUnitTest,MissingBillingActionPrivilegeUnitTest,OscarResourcesBundleParseTest,JspOutputEncodingPolicyUnitTest,ViewInrBillingGeneration2ActionIntegrationTest,MutatorActionGetRejectionContractUnitTest,BillingOnJspRoutingTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`
gave exit 0:
```
MutatorActionGetRejectionContractUnitTest       293 run, 0 fail, 0 skip
BillingOnJspRoutingTest                           4
BillingInrDaoIntegrationTest                      9  (H2, 0 skipped)
BillingInrReportViewModelAssemblerUnitTest        7
InrBillingServiceDateValidatorUnitTest            9
BillingReportViewActionsAuthorizedUnitTest        5
MissingBillingActionPrivilegeUnitTest            73
ViewInrBillingGeneration2ActionIntegrationTest    3  (H2, 0 skipped)
ViewInrBillingGeneration2ActionUnitTest          20
ViewOnInrBillingGeneration2ActionUnitTest        22
OscarResourcesBundleParseTest                    11
FormSubmissionGuardUnitTest                      24
JspOutputEncodingPolicyUnitTest                   6
TOTAL run=486 fail=0 err=0 skip=0
```
`bash scripts/lint/check-bdd-test-naming.sh`: "BDD test naming check passed. Scanned 609 files."

**Coverage** (JaCoCo, this task's tests): every changed executable line in the changed `src/main/java`
files has no missed instructions. Remaining partial branches:
- The closing brace of the try-with-resources over `Claim` in both actions: javac's synthetic
  `claim != null` check. The claim is never null for `PROCEED`. `AddThirdPartyPayment2Action` has the
  same pattern.
- One operand of the moved, pre-existing `userNo` ternary in the assembler.

## Files changed

- `docs/form-submission-guard.md`
- `src/main/java/io/github/carlos_emr/carlos/utility/FormSubmissionGuard.java`
- `src/main/java/io/github/carlos_emr/carlos/billing/CA/dao/BillingInrDao.java`
- `src/main/java/io/github/carlos_emr/carlos/billing/CA/dao/BillingInrDaoImpl.java`
- `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/validator/InrBillingServiceDateValidator.java` (new)
- `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/assembler/BillingInrReportViewModelAssembler.java`
- `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/viewmodel/BillingInrReportViewModel.java`
- `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/web/ViewInrBillingGeneration2Action.java`
- `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/web/ViewOnInrBillingGeneration2Action.java`
- `src/main/resources/oscarResources_{en,es,fr,pl,pt_BR}.properties`
- `src/main/webapp/WEB-INF/classes/struts-billing.xml`
- `src/main/webapp/WEB-INF/jsp/billing/CA/ON/inr/reportINR.jsp`
- `src/test/java/io/github/carlos_emr/carlos/app/contract/MutatorActionGetRejectionContractUnitTest.java`
- `src/test/java/io/github/carlos_emr/carlos/billing/CA/dao/BillingInrDaoIntegrationTest.java`
- `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/web/ViewInrBillingGeneration2ActionUnitTest.java`
- `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/web/ViewOnInrBillingGeneration2ActionUnitTest.java`
- `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/web/ViewInrBillingGeneration2ActionIntegrationTest.java` (new)
- `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/validator/InrBillingServiceDateValidatorUnitTest.java` (new)
- `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/assembler/BillingInrReportViewModelAssemblerUnitTest.java` (new)

## Self-review

- The brief's interfaces, results, keys, constructors and flow are implemented as specified. The
  `creator` line is untouched. Privilege checks are unchanged. The order is GET/HEAD refusal, then the
  token claim, then the transaction (which includes the row locks and every write).
- All-or-nothing:
  - A refusal sets rollback-only before any write; unit tests verify no persist, claim header or
    merge.
  - A failure on any row rolls back the whole batch; this is proved on H2 with real commits.
  - The rolled-back claim frees the token, so after a refusal the same rendering can be resubmitted
    once rows are deselected, and the refusal page also issues a fresh token.
- Refusal text carries counts only, never a patient name, HIN or id. No new logging. Output uses
  `<carlos:encode>` and `carlos:forHtmlAttribute`. The SQL is parameterized.
- Naming: `InrBillingServiceDateValidator` uses the sanctioned `*Validator` suffix. New files carry the
  CARLOS header, `@since 2026-12-10` and no `@author`.

## Concerns

1. The token-guarded transactional block (about 40 lines) is duplicated in the two actions, as the
   brief lays out per action. A shared component would remove it, but the brief did not ask for one.
2. The new `ViewInrBillingGeneration2ActionIntegrationTest` is not a `*Dao*IntegrationTest`, so the
   MariaDB DAO job does not pick it up. It uses only portable SQL (no `FOR UPDATE` in the test itself;
   the DAO's `FOR UPDATE` is also covered in `BillingInrDaoIntegrationTest`, which Task 52 Step 5 runs on
   MariaDB).
3. Task 51 needs coverage floors for the new or changed sources: the validator, both actions, the
   assembler, the view model, the DAO, `FormSubmissionGuard`, and the new test-backed lines.

---

## Fix round 1 (review: task-13-review.md)

**Commit:** `7a36f4fdc0` refactor(billing): share the INR batch guard between both generate actions (#7154 A8)

### What changed
- **Duplication (Important):** the shared A8 logic moved into
  `billings/ca/on/service/InrBatchBillingService`. Its suffix is the `*Service` fallback from
  `docs/architecture/layer-names.md`: it is a multi-step operation spanning the token, the locks and
  the transaction, and no narrower verb fits.
  - The class holds:
    - reading the posted ids, distinct and ascending, before the claim;
    - the token verdict switch;
    - the `TransactionTemplate` with `storageStarted()`;
    - the service-date refusal, the `findForUpdate` loop, the validator and the `MessageFormat`
      refusal;
    - the 409 / `no-store` / `assembleAfterRefusal` refusal response;
    - `claim.saved("billed")`.
  - Its entry point is `generate(request, response, loggedInInfo, BatchWriter writer,
    Supplier<String> finish)`. It returns `finish` on success or on a repeat,
    `FormSubmissionGuard.REFUSED_RESULT`, or `InrBatchBillingService.REFUSED_RESULT` (`"refused"`).
  - Only two things differ between the two actions:
    - the `BatchWriter` lambda (the bill-writing loop; the legacy action parses `clinic_no` first);
    - how they finish: `closeWindow(response)` for the legacy action, `SUCCESS` for the ON action.
  - The constructors keep the public signatures the brief specifies. Each action builds the service
    from the `BillingInrDao`, assembler and `PlatformTransactionManager` it already receives.
    - It is a plain class, not a Spring bean, so no new injected collaborator was needed.
    - `MutatorActionGetRejectionContractUnitTest`'s reflective constructor branch needed no change.
  - The `Pattern`, `selectedInrBillingNos` and `inrBillingNoFromParam` are gone from both actions.
  - Every existing action test (20 legacy, 22 ON) passes unchanged.
- **H2 rollback test (Minor):**
  - `ViewInrBillingGeneration2ActionIntegrationTest.shouldRollBackTheRowsAlreadyBilled_whenALaterRowFails`
    now builds the action with a `BillingDetailDao` mock that delegates to the real DAO. The first
    detail line is written for real; the second deliberately throws
    `IllegalStateException("synthetic failure on the second row")`. The null-amount NPE is no longer
    used.
  - It asserts:
    - two detail writes were attempted;
    - zero bills and zero detail lines committed;
    - both INR rows untouched;
    - the freed token then bills both rows on a retry: 2 bills, 2 detail lines.
- **New test `InrBatchBillingServiceUnitTest`** (10 tests, `unit` + `billing`, `CarlosUnitTestBase`,
  `RecordingTransactionManager`, a recording writer):
  - ascending, distinct selection with malformed names ignored, the lock order, and one commit;
  - a repeat finishes without writing;
  - stale when the token is absent or unknown;
  - unconfirmed;
  - a same-day row refuses the whole batch (exact message, 409, `no-store`, model, rollback, token
    freed);
  - a missing service date;
  - a writer failure rolls back and frees the token;
  - an empty selection;
  - a row that cannot be locked.

### Tests
Command:
`mvn -B -ntp -q test -Dtest='ViewInrBillingGeneration2ActionUnitTest,ViewOnInrBillingGeneration2ActionUnitTest,InrBillingServiceDateValidatorUnitTest,BillingInrReportViewModelAssemblerUnitTest,BillingInrDaoIntegrationTest,FormSubmissionGuardUnitTest,BillingReportViewActionsAuthorizedUnitTest,MissingBillingActionPrivilegeUnitTest,OscarResourcesBundleParseTest,JspOutputEncodingPolicyUnitTest,MutatorActionGetRejectionContractUnitTest,ViewInrBillingGeneration2ActionIntegrationTest,InrBatchBillingServiceUnitTest,BillingOnJspRoutingTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`

Exit 0:
```
MutatorActionGetRejectionContractUnitTest       293
BillingOnJspRoutingTest                           4
BillingInrDaoIntegrationTest                      9  (H2, 0 skipped)
BillingInrReportViewModelAssemblerUnitTest        7
InrBatchBillingServiceUnitTest                   10
InrBillingServiceDateValidatorUnitTest            9
BillingReportViewActionsAuthorizedUnitTest        5
MissingBillingActionPrivilegeUnitTest            73
ViewInrBillingGeneration2ActionIntegrationTest    3  (H2, 0 skipped)
ViewInrBillingGeneration2ActionUnitTest          20
ViewOnInrBillingGeneration2ActionUnitTest        22
OscarResourcesBundleParseTest                    11
FormSubmissionGuardUnitTest                      24
JspOutputEncodingPolicyUnitTest                   6
TOTAL run=496 fail=0 err=0 skip=0
```
- `bash scripts/lint/check-bdd-test-naming.sh`: passed (610 files).
- JaCoCo: no missed instruction in `InrBatchBillingService` or in any line this round changed in the
  two actions. The only partial branch is the synthetic `claim != null` check on the
  try-with-resources. The actions' remaining misses are pre-existing legacy lines this round did not
  touch (the `sendError` catch, `ParseException` catch, and the `stripDecimalPoint` and
  `parseRequiredInt` branches).

### Note for Task 51
`InrBatchBillingService.java` is a new source and needs its own coverage floor.
