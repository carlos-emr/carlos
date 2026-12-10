# Task 12 report: Correction save version check (A18)

Status: DONE_WITH_CONCERNS (minor concerns, see the end)
Commit: `0c10e20380 fix(billing): refuse a stale Ontario bill correction (#7154 A18)` (HEAD before: 99b4b7b188)

## What was implemented

- **`BillingOnCorrectionVersion`** (new, `billings/ca/on/service`). A final static utility with a private constructor.
  `of(BillingONCHeader1 billWithItems, BillingONExt billTo, BillingONExt dueDate, BillingONExt useBillTo)` returns
  64 lowercase hex characters: SHA-256 over length-prefixed fields, copying BC's `rowState`/`appendField` (Date as
  millis, null as `-;`). The fields, in order:
  - header: status, payProgram, payee, refNum, visitType, faciltyNum, manReview, `getBillingDate()`;
    `getAdmissionDate()` (a `ParseException` writes `unparseable`); providerNo, providerOhipNo, providerRmaNo, comment,
    clinic, province, location, total as `stripTrailingZeros().toPlainString()`;
  - every item, deleted ones included, sorted by id (nulls first): id, serviceCode, serviceCount, fee, dx,
    serviceDate, status;
  - billTo, dueDate and useBillTo: value and status each, or `-;` when absent.
  - Not `paid`. No payment rows or payment ext rows are read at all.
  - The sort is inside `of`, so the composer and the service get the same hash whatever order the collection holds.
- **Composer.** `BillingOnCorrectionRenderComposer.correctionVersion(BillingONCHeader1)` (package-private) returns ""
  for null, else `of(bCh1, bExtDao.getBillTo, getDueDate, getUseBillTo)`. `compose` sets `b.correctionVersion(...)`.
  The bill is the assembler's `findWithItems` instance.
- **View model.** `correctionVersion` field beside `dueDateString`, `getCorrectionVersion()`, and
  `Builder.correctionVersion(String)`. Null becomes "".
- **JSP.** One hidden input right after `xml_billing_no` in the `UpdateBillingONCorrection` form:
  `<input type="hidden" name="correctionVersion" value="${carlos:forHtmlAttribute(correctionModel.correctionVersion)}"/>`.
  The A16 script edits were not touched.
- **Check.** In `BillingCorrectionService.updateInvoice`, right after the not-found check. It runs under the
  `findForUpdate` lock, before `oldStatus`, before `readLineCorrection` (Task 11) and before any write. A non-blank
  posted `correctionVersion` that differs from the recomputed one throws
  `new BillingCorrectionRefusedException(Reason.STALE, null)`. The action already maps that to 409
  `correctionRefused` (Task 10). A null or blank version skips the check. The digest is never logged. The method's
  Javadoc now lists the stale refusal.
- **Docs.** `docs/form-submission-guard.md` has a new "Ontario bill correction" paragraph after the BC correction
  paragraph. It covers:
  - the version computed at render and again under the lock;
  - 409 STALE on `billingCorrectionRefused.jsp`, with nothing read from the rows or written;
  - a second click of Save is stale;
  - `paid`, payment rows and payment ext rows are excluded;
  - a post with no version is unchecked;
  - `BillingCorrectionSubmit` is not covered.

## Tests

The brief's tests, all present:
- `BillingOnCorrectionVersionUnitTest` (new): the six brief tests.
- `BillingCorrectionServiceIntegrationTest`:
  - helper `currentVersion()` (flush and clear, then `findWithItems` and the three ext DAO reads);
  - `shouldRefuseTheCorrection_whenTheBillChangedAfterThePageWasRendered`;
  - `shouldSaveTheCorrection_whenTheVersionMatches`;
  - `shouldSaveTheCorrection_whenNoVersionIsPosted`;
  - Review Focus `shouldRefuseTheSecondPost_whenTheSameCorrectionFormIsPostedTwice`: STALE, comment still "first",
    `createBillingONCHeader1Entry` exactly once, one active A007A 30.00 line, no payment rows.
- `BillingOnCorrectionRenderComposerUnitTest`: `shouldComputeTheCorrectionVersion_fromTheBillAndItsExtensions` and
  `shouldLeaveTheCorrectionVersionEmpty_whenNoBillIsLoaded` (`verifyNoInteractions(bExtDao)`).
- `UpdateBillingOnCorrection2ActionUnitTest`: Review Focus `shouldAnswer409WithTheStaleRefusal_whenTheSameFormIsPostedTwice`
  (submitClose, then `correctionRefused`, 409, key `billing.billingCorrection.refused.stale`, argument null).

Additional tests (dispatch items and the "Additional tests" rule):
- `BillingCorrectionServiceIntegrationTest`:
  - `shouldRefuseAsStaleNotAsAMismatchedRow_whenAStaleFormsRowsAreAlsoOutOfDate`: another window reprices the line,
    so Task 11's row pairing would also refuse. The result is STALE (`BillingCorrectionRefusedException`, 409), not
    the generic `BillingValidationException`. The fee stays 35.00 and nothing is audited.
  - `shouldSaveTheCorrection_whenAPaymentWasAddedAfterThePageWasRendered`: a real `addThirdPartyPayment` after
    rendering writes paid, a payment row and the `payment`/`payDate` ext rows. The version is unchanged, and the
    correction with the old version saves (paid stays 10.00).
  - `shouldSaveTheCorrection_whenTheVersionIsBlank`: the blank-version branch.
- `BillingOnCorrectionVersionUnitTest`:
  - `shouldKeepTheVersion_whenTheTotalIsStoredAtAnotherScale` (80 vs 80.00);
  - `shouldChangeTheVersion_whenTheTotalChanges`;
  - `shouldChangeTheVersion_whenTheCommentChanges`;
  - `shouldChangeTheVersion_whenTheBillToOrDueDateChanges`;
  - `shouldKeepTheFieldsApart_whenTwoExtensionValuesSwapTheirText` (length prefix);
  - `shouldReturnAHexDigest_whenTheBillHasNullTotalAndNullItemFields` (legacy NULLs, null item id);
  - `shouldFailLoudly_whenSha256IsUnavailable` (`mockStatic(MessageDigest)`, so the catch line is executed).
- `BillingOnCorrectionRenderComposerUnitTest`:
  - `shouldRenderTheCorrectionVersion_whenABillIsComposed` (through `compose`);
  - the existing `shouldRenderFirstPartyDefaults_whenBCh1IsNull` now also asserts an empty version.
- `BillingOnCorrectionViewModelUnitTest`: `shouldRoundTripTheCorrectionVersion_whenTheBuilderSetsIt`. The existing
  null-coalesce test now covers `correctionVersion(null)` too.
- `scripts/ontario-billing-correction-regressions.test.js`: a new node case checks that the hidden encoded
  `correctionVersion` input sits inside the `UpdateBillingONCorrection` POST form.
  - This changes that script's SHA in `docs/testing/release-2026.08-node-cases.json`, which Task 50 regenerates.
  - No Playwright check was added. A browser stale-save check (open the page, change the bill, Save, see the 409 page)
    fits the plan's Tasks 43-49 correction script.

### TDD evidence

**RED 1 (compile, as the brief predicts).** All `src/main` changes were removed (`git checkout` of the three Java
files and the JSP, and the new class moved out), with the new tests in place. Command:
`mvn -B -ntp -q test -Dtest='BillingOnCorrectionVersionUnitTest,BillingCorrectionServiceIntegrationTest,BillingOnCorrectionRenderComposerUnitTest,UpdateBillingOnCorrection2ActionUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`
gave exit 1, test compilation failure:
```
BillingOnCorrectionRenderComposerUnitTest.java:[24,58] cannot find symbol  symbol: class BillingOnCorrectionVersion
BillingOnCorrectionRenderComposerUnitTest.java:[142,22] cannot find symbol  symbol: method getCorrectionVersion()
BillingOnCorrectionRenderComposerUnitTest.java:[199,34] cannot find symbol  symbol: method correctionVersion(...BillingONCHeader1)
BillingCorrectionServiceIntegrationTest.java:[1228,16] cannot find symbol  symbol: variable BillingOnCorrectionVersion
BillingOnCorrectionVersionUnitTest.java:[53,25] cannot find symbol  symbol: variable BillingOnCorrectionVersion
```
This was expected: the class, the composer method and the view-model getter did not exist yet.

**RED 2 (behaviour).** Everything was in place except the service check block. Command:
`mvn ... -Dtest='BillingCorrectionServiceIntegrationTest'` gave 45 tests, 3 failures, 0 skipped:
- `shouldRefuseTheCorrection_whenTheBillChangedAfterThePageWasRendered`: "Expecting code to raise a throwable."
  The stale save was written.
- `shouldRefuseTheSecondPost_whenTheSameCorrectionFormIsPostedTwice`: "Expecting code to raise a throwable."
  The second click was saved.
- `shouldRefuseAsStaleNotAsAMismatchedRow_whenAStaleFormsRowsAreAlsoOutOfDate`: the actual exception was
  `BillingValidationException: Bill change rejected: service row 1 no longer matches this bill ...` from
  `renderedLine`/`readLineCorrection`. Without the check, Task 11's generic refusal fires first.

The check block was then restored.

**GREEN.** The Step 4 command plus related tests:
`mvn -B -ntp -q test -Dtest='BillingOnCorrectionVersionUnitTest,BillingCorrectionServiceIntegrationTest,BillingOnCorrectionRenderComposerUnitTest,UpdateBillingOnCorrection2ActionUnitTest,BillingOnCorrectionViewModelAssemblerUnitTest,BillingCorrectionSettlementUnitTest,BillingCorrectionServiceRefusalUnitTest,JspOutputEncodingPolicyUnitTest,BillingOnCorrectionViewModelUnitTest,BillingStatusCorrectionPageUnitTest,BillingCorrection2ActionUnitTest,AddThirdPartyPayment2ActionUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`
gave exit 0. Surefire reports, all with 0 errors, 0 failures, 0 skipped:

| Class | Tests |
|---|---|
| BillingOnCorrectionVersionUnitTest | 13 |
| BillingCorrectionServiceIntegrationTest (H2) | 45 |
| BillingOnCorrectionRenderComposerUnitTest | 7 (includes `shouldRenderFirstPartyDefaults_whenBCh1IsNull`) |
| UpdateBillingOnCorrection2ActionUnitTest | 9 |
| BillingOnCorrectionViewModelAssemblerUnitTest | 10 |
| BillingCorrectionSettlementUnitTest | 20 |
| BillingCorrectionServiceRefusalUnitTest | 20 |
| JspOutputEncodingPolicyUnitTest | 6 |
| BillingOnCorrectionViewModelUnitTest | 11 |
| BillingStatusCorrectionPageUnitTest | 5 |
| BillingCorrection2ActionUnitTest | 4 |
| AddThirdPartyPayment2ActionUnitTest | 8 |

Other checks:
- `node --test scripts/ontario-billing-correction-regressions.test.js scripts/jsp-inline-scripts.test.js`: all pass.
- `bash scripts/lint/check-bdd-test-naming.sh`: passed (606 files).
- SpotBugs, restricted to the changed classes
  (`mvn -Pspotbugs com.github.spotbugs:spotbugs-maven-plugin:spotbugs -Dspotbugs.onlyAnalyze=...`): no finding in
  `BillingOnCorrectionVersion` or on the new lines. The only hits are the existing constructor-injection
  `EI_EXPOSE_REP2` and an existing `UCF_USELESS_CONTROL_FLOW` in `composePaidAndPayer`, which this task does not touch.

## Files changed

- `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingOnCorrectionVersion.java` (new)
- `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingCorrectionService.java`
- `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/assembler/BillingOnCorrectionRenderComposer.java`
- `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/viewmodel/BillingOnCorrectionViewModel.java`
- `src/main/webapp/WEB-INF/jsp/billing/CA/ON/billingONCorrection.jsp`
- `docs/form-submission-guard.md`
- `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingOnCorrectionVersionUnitTest.java` (new)
- `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingCorrectionServiceIntegrationTest.java`
- `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/assembler/BillingOnCorrectionRenderComposerUnitTest.java`
- `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/viewmodel/BillingOnCorrectionViewModelUnitTest.java`
- `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/web/UpdateBillingOnCorrection2ActionUnitTest.java`
- `scripts/ontario-billing-correction-regressions.test.js`

## Self-review

- **Completeness against the brief.** Every listed file, interface and test is present. The check sits right after
  the not-found check, so STALE wins over Task 11's out-of-date-row refusal, and a test pins that. The hash order is
  deterministic (sorted inside `of`), and a test pins it. Payment-changed state (paid, payment rows, payment ext rows)
  is outside the hash, pinned by a unit test (paid) and an H2 test (a real payment).
- **Rendered forms after a save.** The `closeReload`/`adminReload` results forward to the correction JSP with a model
  assembled before the save. That model's bill comes from the `billing_no` parameter, which the correction POST form
  does not send (only the GET lookup form does). So those pages render with no bill and an empty version. No pre-save
  version is ever re-rendered as if current.
- **Rules.** Output uses `${carlos:forHtmlAttribute}`. No logging of the digest. No new log lines. The refusal
  carries no argument, so no PHI. No security-check changes. No GET/POST behaviour change, so no contract-test
  registration is needed. The CARLOS header is on new files, with `@since 2026-12-10` and no `@author`.
- **Test output.** The only logged exceptions in the run come from existing tests: the `amtPaid` non-numeric test,
  and the assembler test's demographic/RA lookups.

## Concerns

1. **Status is in the hash, as the brief specifies.** The Payments window can also change the header status
   ("Save & settle", `BillingPaymentSaveService.updateStatusOnly`/`newStatus`). A payment that also settles the bill
   in the Payments window therefore makes an open correction form stale. A plain payment does not. I think this is
   right, because the old form would post the old status back over the settle, but it is a reading of the Keep line
   worth confirming.
2. **The node case changes the script's pinned SHA** in `docs/testing/release-2026.08-node-cases.json`. Task 50
   regenerates it.
3. **Coverage floors.** The new and changed sources need floor records (Task 51). Every new executable line is
   executed by the tests above, including the `NoSuchAlgorithmException` catch.
