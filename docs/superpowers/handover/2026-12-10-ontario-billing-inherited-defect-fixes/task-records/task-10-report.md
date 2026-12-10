# Task 10 report: settle the corrected total and show correction refusals (#7154 A1)

Status: DONE_WITH_CONCERNS (minor; see Concerns)
Commit: `022a348292 fix(billing): settle the corrected total and show correction refusals (#7154 A1)` (on top of ecef5c76a8)

## What was implemented

- **`BillingCorrectionRefusedException`** (new, `billings/ca/on/service`): extends `BillingValidationException`;
  nested `enum Reason { STALE, ITEM_FEE_UNAVAILABLE, PAID_EXCEEDS_TOTAL }`, each carrying its bundle key
  (`billing.billingCorrection.refused.stale` / `.itemFeeUnavailable` / `.paidExceedsTotal`);
  constructor `(Reason reason, String argument)`; accessors `reason()`, `argument()`, `messageKey()`;
  message `"Bill correction refused: " + reason.name()`.
- **`BillingCorrectionService`**:
  - Deleted the `else if (statusChangedToSettled && !nowMohPayProgram)` block from `updateBillingONCHeader1`
    and its `statusChangedToSettled` local. The F2 refund branch (third-party -> Ministry) is unchanged.
  - `updateInvoice`: Ministry `if` became `if / else if (bCh1.isSettled() && !SETTLED.equals(oldStatus))
    settleThirdPartyBalance(...)`, after the recompute and `merge`; comment rewritten.
  - New `settleThirdPartyBalance(bCh1, locale, providerNo)`: `outstanding = total - paymentLedger(bCh1).netPaid()`;
    > 0 -> `createPaymentAndMergeHeader(... PAYMENT, outstanding, "", providerNo)`; 0 -> nothing; < 0 -> refusal.
  - `recordMinistrySettlement` now throws the same refusal instead of the "payments exceed the invoice total" BVE.
  - The refusal is built by one private helper `paidExceedsTotal(bill)` that logs a single `warn` naming only
    `LogSafe.sanitize(String.valueOf(bill.getId()))` and returns
    `new BillingCorrectionRefusedException(PAID_EXCEEDS_TOTAL, null)` (shared by both settle paths, so the
    Ministry refusal also logs that one warn line).
  - `updateInvoice` Javadoc lists the new refusal.
- **`UpdateBillingOnCorrection2Action.execute`**: `try { return service.updateInvoice(...) } catch
  (BillingCorrectionRefusedException)`: status 409, `Cache-Control: no-store`, request attributes
  `correctionRefusalKey`, `correctionRefusalArgument`, `correctionBillingNo` (`Integer.valueOf(xml_billing_no)`),
  returns `"correctionRefused"`. Other BVEs propagate to the `billing-on` global mapping. Class Javadoc updated.
  Security check and GET/HEAD 405 unchanged.
- **`struts-billing.xml`**: `<result name="correctionRefused">/WEB-INF/jsp/billing/CA/ON/billingCorrectionRefused.jsp</result>` after `adminReload`.
- **`billingCorrectionRefused.jsp`** (new): CARLOS header + comment block (`@since 2026-12-10`),
  `contentType="text/html;charset=UTF-8" pageEncoding="UTF-8"`, `fmt:setBundle basename="oscarResources"`,
  `<html lang="${pageContext.request.locale.language}">`, Bootstrap 5.3.8, `<h1>` title, the
  `#billing-correction-refused` alert, `history.back()` button, Reopen link with
  `carlos:forHtmlAttribute(contextPath)` + `carlos:forUriComponent(correctionBillingNo)` +
  `<c:if test="${not empty param.adminSubmit}">&amp;admin</c:if>`. No other request data printed.
  **One deviation from the brief's markup:** the argument is passed as
  `<fmt:param><carlos:encode value="${correctionRefusalArgument}"/></fmt:param>` instead of
  `<fmt:param value="${carlos:forHtmlContent(correctionRefusalArgument)}"/>`. Same output (null-safe HTML
  content encoding before MessageFormat), but `scripts/lint/check-encoder-null-safety.sh` (CI) flags
  `forHtmlContent` inside any `value="..."` as Class C "forHtmlContent in attribute context" and failed the
  brief's form. The body form passes the lint. Comment in the JSP explains it.
- **i18n**: the six `billing.billingCorrection.refused.*` keys (title, stale, itemFeeUnavailable,
  paidExceedsTotal, back, reopen) added right after the first `billing.billingCorrection.title` line in all
  five bundles (es and pl contain that title key twice; inserted after the first occurrence, :4647 / :4213 as
  the brief says). en verbatim; es/fr/pl/pt_BR real translations, non-ASCII as `\uXXXX` (lowercase hex in
  es/fr/pl, uppercase in pt_BR to match neighbours), apostrophes as `’`, fr ` ` before `:`.
- **Docs**: the "Settling collects the corrected total" bullet added after the unit-fee bullet in
  `docs/billing-ontario-module.md`.

## Tests

Brief-named tests (all added):
- `BillingCorrectionServiceIntegrationTest`: `shouldSettleTheCorrectedTotal_whenAUnitChangeRaisesAThirdPartyBill`,
  `shouldCollectOnlyTheRemainder_whenAPartlyPaidThirdPartyBillIsCorrectedAndSettled` (+ private `postUnitCorrection`).
- `BillingCorrectionSettlementUnitTest`: `shouldSettleAfterRepricing_whenAThirdPartyBillHasItems`,
  `shouldRefuseSettlement_whenTheCorrectedTotalIsBelowWhatWasPaid` (also asserts one WARN via `LogCapture`
  naming bill 42), `shouldRefuseWithPaidExceedsTotal_whenAMinistrySettleFindsAnOverpaidBill`.
- `UpdateBillingOnCorrection2ActionUnitTest`: `shouldShowTheRefusalWith409_whenTheServiceRefusesTheCorrection`,
  `shouldLeaveOtherValidationFailuresToTheGlobalMapping_whenTheServiceRejectsTheCorrection`.
- New `BillingCorrectionRefusedJspIntegrationTest` (tags integration, billing; `JspRenderServer` + `@TempDir static Path`):
  `shouldEncodeTheRefusalArgument_whenItContainsMarkup`, `shouldLinkBackToTheAdminBill_whenAdminSubmitWasPosted`.

Additional tests (per the "Additional tests" rule):
- `BillingCorrectionSettlementUnitTest.shouldNotCollectAnything_whenTheCorrectedTotalEqualsWhatWasPaid` (zero branch;
  today it over-collected 40.00) and `shouldNotSettleAgain_whenAThirdPartyBillWasAlreadySettled` (S -> S repricing
  collects nothing; guard).
- `BillingCorrectionSettlementTransactionIntegrationTest.shouldRollBackTheWholeCorrection_whenTheCorrectedTotalIsBelowWhatWasPaid`:
  real H2 commit/rollback through the transactional proxy: an 80.00 payment committed, then a correction to
  60.00 + settle is refused (`PAID_EXCEEDS_TOTAL`) and status O, total 100.00, item fee 100.00, paid 80.00,
  one payment row and the `payment` ext row 80.00 are all unchanged. (`deleteInvoice` now also deletes
  `BillingONItem` rows; the test removes the payment type it created.)
- `UpdateBillingOnCorrection2ActionUnitTest.shouldLeaveTheArgumentEmpty_whenTheRefusalNamesNoServiceCode`.
- `BillingCorrectionRefusedJspIntegrationTest.shouldLinkBackToTheBill_whenNoAdminSubmitWasPosted` (no `&admin`,
  stale message) and `shouldShowTheRefusalInFrench_whenTheBrowserAsksForFrench` (`lang="fr"`, `’`
  survives MessageFormat, `{0}` substituted).
- No browser (Playwright) check added: the page is reached only after a refused save; it is fully rendered by
  the JSP integration test. A browser check can go into the plan's correction-page script in Tasks 43-49.

## TDD evidence

RED 1 (brief's prediction), command:
`mvn -B -ntp -q test -Dtest='BillingCorrectionServiceIntegrationTest,BillingCorrectionSettlementUnitTest,UpdateBillingOnCorrection2ActionUnitTest,BillingCorrectionRefusedJspIntegrationTest,BillingCorrectionSettlementTransactionIntegrationTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`
-> test compilation failed: `package io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionRefusedException does not exist`,
`cannot find symbol: class BillingCorrectionRefusedException` (expected: class not yet written).

RED 2 (behaviour; exception class added, nothing else), same command -> `Tests run: 54, Failures: 7, Errors: 3`:
- `shouldSettleTheCorrectedTotal_whenAUnitChangeRaisesAThirdPartyBill`: `expected: 150.00 but was: 100.00` (the A1 defect).
- `shouldCollectOnlyTheRemainder_...`: `Expecting actual: [30.00, 70.00] to contain exactly in any order: [30.00, 120.00]`.
- `shouldSettleAfterRepricing_whenAThirdPartyBillHasItems`: createPayment argument(s) different (150.00 wanted).
- `shouldRefuseSettlement_whenTheCorrectedTotalIsBelowWhatWasPaid` and the transaction rollback test:
  `Expecting code to raise a throwable` (old code collected 20.00 against the old 100.00 total instead of refusing).
- `shouldNotCollectAnything_whenTheCorrectedTotalEqualsWhatWasPaid`: `NeverWantedButInvoked createPayment` (collected 40.00).
- `shouldRefuseWithPaidExceedsTotal_whenAMinistrySettleFindsAnOverpaidBill`: was `BillingValidationException: Bill could not be settled: payments exceed the invoice total`.
- Two action tests: the refusal propagated out of `execute`; JSP test: `No such file ... billingCorrectionRefused.jsp`.

GREEN, command (Step 4 list plus related suites):
`mvn -B -ntp -q test -Dtest='BillingCorrectionServiceIntegrationTest,BillingCorrectionSettlementUnitTest,UpdateBillingOnCorrection2ActionUnitTest,BillingCorrectionRefusedJspIntegrationTest,BillingCorrectionSettlementTransactionIntegrationTest,BillingCorrectionServiceValidationThrowsUnitTest,OscarResourcesBundleParseTest,JspOutputEncodingPolicyUnitTest,BillingCorrectionRecordServiceUnitTest,BillingCorrectionServiceLineTotalUnitTest,BillingOnClaimLoaderSettleDateIntegrationTest,AddThirdPartyPayment2ActionUnitTest,StrutsGlobalConfigUnitTest,BillingOntarioReviewFindingsArchitectureTest,MutatorActionGetRejectionContractUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`
-> exit 0; 0 failures, 0 errors, 0 skipped in every class:
BillingCorrectionServiceIntegrationTest 24, BillingCorrectionSettlementUnitTest 18, UpdateBillingOnCorrection2ActionUnitTest 8,
BillingCorrectionRefusedJspIntegrationTest 4, BillingCorrectionSettlementTransactionIntegrationTest 3,
BillingCorrectionServiceValidationThrowsUnitTest 12, OscarResourcesBundleParseTest 11, JspOutputEncodingPolicyUnitTest 6,
BillingCorrectionRecordServiceUnitTest 36, BillingCorrectionServiceLineTotalUnitTest 10, BillingOnClaimLoaderSettleDateIntegrationTest 1,
AddThirdPartyPayment2ActionUnitTest 8, StrutsGlobalConfigUnitTest 10, BillingOntarioReviewFindingsArchitectureTest 7,
MutatorActionGetRejectionContractUnitTest 291. (Action + settlement unit classes re-run after the final Javadoc-only edits: green.)

All ten brief Keep tests ran and passed (verified by name in the surefire XML), including
`shouldRejectSettlement_whenPaidAmountExceedsTotal` (refusal is still a `BillingValidationException`),
`shouldKeepThirdPartySettlement_whenInvoiceIsPatientBilled` (50.00), `shouldCountOscar19CorrectionPagePayment_...` (30.00),
`shouldCarryForwardEveryOscar19Refund_...` and `shouldRecordOnePayment_whenSettlementRequestsOverlap`.
The H2 integration tests did not skip.

Lints: `scripts/lint/check-bdd-test-naming.sh` PASS; `scripts/lint/check-encoder-null-safety.sh` PASS (after the
fmt:param change above); `scripts/lint/check-struts-dtd.sh` PASS; `scripts/check-i18n-properties.sh` PASS
(missing=0/orphaned=0 for every locale). `scripts/check-jsp-taglibs.sh` reports one file, `rx/SelectReason.jsp`,
which is pre-existing and untouched. New JSP has no `lang="en"`.

## Files changed

- `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingCorrectionRefusedException.java` (new)
- `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingCorrectionService.java`
- `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/web/UpdateBillingOnCorrection2Action.java`
- `src/main/webapp/WEB-INF/classes/struts-billing.xml`
- `src/main/webapp/WEB-INF/jsp/billing/CA/ON/billingCorrectionRefused.jsp` (new)
- `src/main/resources/oscarResources_{en,es,fr,pl,pt_BR}.properties`
- `docs/billing-ontario-module.md`
- Tests: `BillingCorrectionServiceIntegrationTest`, `BillingCorrectionSettlementUnitTest`,
  `BillingCorrectionSettlementTransactionIntegrationTest`, `UpdateBillingOnCorrection2ActionUnitTest`,
  `BillingCorrectionRefusedJspIntegrationTest` (new)

## Self-review

- Brief completeness: all Interfaces names/signatures match (exception, Reason, accessors, keys, the three request
  attributes, `correctionRefused`). Ministry settle still runs after the recompute; refund branch untouched; one
  payment per settle under the existing `findForUpdate` lock (overlap Keep test green).
- Security: `hasPrivilege` and POST-only checks unchanged; no new GET behaviour, so no contract-test registration
  needed. JSP output uses CARLOS encoders only; the argument is a service code or null; the log line carries only
  the LogSafe-sanitized bill id; refusal text names no patient.
- `STALE` and `ITEM_FEE_UNAVAILABLE` are defined but not yet thrown (Tasks 11/12 use them, per the dispatch).
- Coverage: every new executable line is exercised (settle >0 / =0 / <0, Ministry refusal, action catch,
  exception ctor/accessors, enum `messageKey`).

## Concerns

1. JSP fmt:param written as body content (see above) rather than the brief's `value="${carlos:forHtmlContent(...)}"`,
   to pass the CI encoder lint. Behaviour identical.
2. Pre-existing: a third-party bill with a NULL `total` and no items still NPEs in the settle (as the old header-flow
   code did); the Ministry path refuses that as "missing invoice balance". Not changed (out of the brief); flag if a
   matching guard is wanted.
3. The `paidExceedsTotal` warn is shared, so the Ministry refusal now also logs one warn line (bill id only); the
   brief named the warn only for the third-party path.

---

## Fix report (review Minors 1-3)

Commit: `49a770dcaf fix(billing): refuse a third-party settle with no balance and pin the refusal mapping (#7154 A1)`

1. **NULL balance on the third-party settle.** The new private static `requireInvoiceBalance(bill)` in
   `BillingCorrectionService` holds the Ministry path's check unchanged: it throws
   `BillingValidationException("Bill could not be settled: missing invoice balance; refresh and retry.")`.
   `recordMinistrySettlement` and `settleThirdPartyBalance` both call it first, so the same data now gets the
   same exception type and message, and the same `billingValidationError.jsp` page. It is thrown inside
   `updateInvoice`'s `@Transactional` method like every other refusal, so the correction rolls back.
   Test: `BillingCorrectionSettlementUnitTest.shouldRefuseThirdPartySettlement_whenBalanceIsMissing`, parameterized
   `total`/`paid`. It checks the exact type and message, and that `createPayment`/`persist` are never called.
   RED, with the service change stashed:
   - `[1]` total: `NullPointerException: Cannot invoke "BigDecimal.subtract" because ... getTotal() is null`.
   - `[2]` paid: `NullPointerException: ... getPaid() is null`. These are separate paths. With the DAO mocked, the
     NPE surfaced in `createPaymentAndMergeHeader`; in production it would surface in `createPayment`'s
     `amtPaid.add`.
2. **Refusal mapping pinned.** New `StrutsGlobalConfigUnitTest.shouldMapTheCorrectionRefusal_toTheRefusalPage`
   uses the class's hardened `parseXml`/`resolveProjectPath`. It parses `struts-billing.xml` and finds exactly one
   `billing/CA/ON/UpdateBillingONCorrection` action. It asserts the result entry
   `correctionRefused -> /WEB-INF/jsp/billing/CA/ON/billingCorrectionRefused.jsp` and that the file exists under
   `src/main/webapp`.
3. **Log assertion tightened.** `shouldRefuseSettlement_whenTheCorrectedTotalIsBelowWhatWasPaid` now asserts the
   full message `Bill correction refused: payments on bill 42 exceed its corrected total; nothing saved`. It also
   asserts the message does not contain `80.00`, `60.00`, `100.00` or `20.00`.

GREEN command:
`mvn -B -ntp -q test -Dtest='BillingCorrectionSettlementUnitTest,BillingCorrectionSettlementTransactionIntegrationTest,BillingCorrectionServiceIntegrationTest,UpdateBillingOnCorrection2ActionUnitTest,StrutsGlobalConfigUnitTest,BillingCorrectionServiceValidationThrowsUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`
-> exit 0. Results, with 0 failures, 0 errors and 0 skipped in each class:

| Test class | Tests |
| --- | --- |
| BillingCorrectionSettlementUnitTest | 20 |
| BillingCorrectionSettlementTransactionIntegrationTest | 3 |
| BillingCorrectionServiceIntegrationTest | 24 |
| UpdateBillingOnCorrection2ActionUnitTest | 8 |
| StrutsGlobalConfigUnitTest | 11 |
| BillingCorrectionServiceValidationThrowsUnitTest | 12 |

`scripts/lint/check-bdd-test-naming.sh` passes. Concern 2 of the original report (the NULL-total NPE) is resolved.
