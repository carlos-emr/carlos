# Task 24 report: Payment ledger balance (C1)

**Status:** DONE_WITH_CONCERNS (the concerns are notes; nothing is blocked)
**Commit:** `7822b336a1` fix(billing): one net-of-refunds balance for third-party bills (#7154 C1)
**Base:** `3fb67e5a33`

## What was implemented

- `BillingPaymentLedger.balance(BigDecimal total)`: `total - netPaid() - discounts() + credits()`, scale 2 HALF_UP, with a null total counted as zero. The Javadoc says it is the one balance rule.
- `BillingOnPayments2Action`:
  - `listPayments` uses `ledger.balance(total)`.
  - `unlistedPaid` is replaced by `unlistedNet`: `netPaid()` less the sum of `entry.net()`. The 7-arg `buildPaymentsViewModel` parameter is renamed `unlistedNet`, and its Javadoc is updated.
  - The running row balance adds `entry.net()`. The last unlisted row adds `unlistedNet`.
  - The item balance is `itemTotal - itemPaid + itemRefund - itemDiscount + itemCredit`, with the refund read by `parseDec(getRefund())`. The refund stays out of `amountUnreadable`, and `realPaid` is unchanged.
- `BillingOnHistoryBalanceService.calculate` returns `ledger.balance(bCh1.getTotal())`.
- `BillingOnCorrectionRenderComposer.composePaidAndPayer`:
  - `balance = ledger.balance(bCh1.getTotal())` and `payment = ledger.netPaid().subtract(ledger.credits())`.
  - The unused `refund`/`discount`/`credit`/`total` locals and the empty refund block are dropped.
  - `correctionVersion` is untouched, so payments still do not feed it. A new test asserts this (see below).
- `BillingPaymentDeletionService.deletePayment`:
  - `netPaid` is now computed before `deleteByPaymentId`/`remove`. If it is below zero, the method throws `BillingValidationException("Delete the refunds recorded after this payment first.")` before any write.
  - After the refund write, a new private `reduceAccountVal` takes the removed payment's discount and credit off `KEY_DISCOUNT`/`KEY_CREDIT`. The result is floored at 0, scaled to 2 and written with `setExtItem(..., '1')`. Nothing is written for a zero amount, or when the deleted row is not in the ledger.
  - The method Javadoc now lists the new `@throws`.
- `BillingOnInvoiceTotalsService.calculateBalanceOwing` returns `BillingPaymentLedger.of(header, find3rdPartyPaymentsByBillingNoWithExtItems(invoiceNo)).balance(header.getTotal())`. Its Javadoc is updated and the unused imports are removed.
- Docs (`docs/billing-ontario-module.md`):
  - §5.4 now states `total - netPaid - discounts + credits (BillingPaymentLedger.balance)` and says where the rule is used.
  - §5.5's deletion bullet adds the discount/credit reduction and the negative-net-paid refusal.
  - The "Payments window balance" open follow-up bullet is deleted.

## Deletion refusal: what the user sees

`BillingOnPayments2Action.deletePayment` already catches `BillingValidationException` from the service. It logs `paymentId` (LogSafe) and returns `listPayments(List.of(refused.getMessage()))`.

The result is `success`, so `billingON3rdPayments.jsp` (the payments window) renders again with the up-to-date list and balance. At the bottom it shows "Error: Delete the refunds recorded after this payment first." through `<carlos:encode>`. The refusal is not swallowed and does not end on a generic error page, so no action change was needed.

The service throws before `deleteByPaymentId`, `remove`, `merge` or any `setExtItem`, so nothing is deleted.

Action-level test `shouldListPaymentsWithRefundReason_whenDeletionWouldLeaveNetPaidBelowZero` drives `execute()` with a POST `method=deletePayment`. It wires the real `BillingPaymentDeletionService` over mocked DAOs and asserts:
- the result is `success`;
- `paymentsViewModel.errors` is exactly that message, and both payments are still listed;
- there was no `remove`, `deleteByPaymentId`, `merge` or `setExtItem`, and the header's paid is unchanged.

Note: the current payments window has no Delete control (each row offers only "view"), so today `deletePayment` is reachable only by a direct POST. When one is posted, the above is what the user sees.

## GET/HEAD (no writes on GET)

`execute()` maps `method=deletePayment` (and `savePayment`) to `requiresPost`. `BillingRequestGuards.requirePost` then answers 405 with `Allow: POST` before the dispatch. `deletePayment()` itself also checks `requirePost` before any service call. Both checks run before any DAO or service touch.

The class was **not** registered in `MutatorActionGetRejectionContractUnitTest`. It is now registered in three places:
- `CONDITIONAL_MUTATORS`, because list and view permit GET;
- `IN_SCOPE_EXPLICIT_CLASSES`;
- `conditionalMethodMutators()`, with cases `_billing`/`w`/`savePayment` and `_billing`/`w`/`deletePayment`. These drive GET and HEAD and verify 405 with no interaction on any auto-mocked dependency.

Mutation check: I temporarily removed both POST guards for `deletePayment` and re-ran the contract test. It failed on `shouldRejectGetAndHead_forConditionalMethodMutators[2]` (the `deletePayment` case). I then restored the guards; the committed code is unchanged.

`HttpMethodGuardFilter.MUTATION_INTENT_PARAMS_BY_ROUTE` is not needed, because the write is chosen by `method`, not by another parameter.

## Tests

Added or changed (all `@Tag("unit")` + `@Tag("billing")`, except the new integration test):

- `BillingPaymentLedgerUnitTest`:
  - `shouldSubtractNetPaidAndDiscounts_whenRefundRecorded` (45.00)
  - `shouldAddCredits_toBalance` (48.00)
  - `shouldCountUnconfirmedOscar19Refund_inBalance` (40.00)
  - `shouldKeepTwoDecimals_whenAmountsHaveMixedScale` ("45.00")
  - `shouldTreatNullTotal_asZero`
- `BillingOnPayments2ActionUnitTest`:
  - `shouldShowRefundInPageBalance_whenPaymentWasRefunded` (balance 45.00; rows 35.00 / 45.00 in the currency format)
  - `shouldAddItemRefund_toItemBalance`
  - `shouldListPaymentsWithRefundReason_whenDeletionWouldLeaveNetPaidBelowZero` (extra, action level)
  - Updated `shouldEndRunningBalanceAtPageBalance_whenOscar19AmountsUnconfirmed`: `unlistedNet` is still 70.00, and it now uses `ledger.balance(total)`. Rows stay 100/30/10.
  - Updated `shouldNotFlagUnconfirmedAmounts_whenOscar19AmountsConfirmed` to call `unlistedNet`.
- `BillingOnHistoryBalanceServiceUnitTest`: `shouldSubtractRefundedPayments_whenComputingHistoryBalance` (45.00, not partial).
- `BillingOnCorrectionRenderComposerUnitTest`: `shouldShowNetPaymentAndBalance_whenThirdPartyBillHasRefund` ("$50.00" / "$45.00"). It also asserts that `correctionVersion` equals `BillingOnCorrectionVersion.of(bill, null, null, null)` with payments present, so payments stay out of the version.
- `BillingPaymentDeletionServiceUnitTest`:
  - `shouldReduceDiscountExt_whenDiscountedPaymentDeleted`
  - `shouldReduceCreditExt_whenCreditedPaymentDeleted`
  - `shouldLeaveDiscountAndCreditExt_whenDeletedPaymentHasNone`
  - `shouldRefuseDelete_whenNetPaidWouldFallBelowZero`
  - Extras: `shouldNotWriteNegativeDiscount_whenStoredDiscountIsBelowDeletedPaymentsDiscount` (floor at 0) and `shouldDeletePayment_whenNetPaidWouldBeExactlyZero` (the boundary is allowed).
- `BillingOnInvoiceTotalsServiceUnitTest`:
  - `stubInvoice` also stubs `find3rdPartyPaymentsByBillingNoWithExtItems(any())`.
  - New `shouldSubtractDiscountsAndAddCredits_whenComputingBalanceOwing` (48.00).
  - Renamed `shouldRoundEachPaymentToCents_acrossHighPrecisionInputs` (0.01) and `shouldTreatNullTotalAsZero_whenHeaderTotalIsNull` (0.00, no throw).
- New H2 integration test `BillingPaymentDeletionServiceIntegrationTest` (`integration`, `billing`; extends `CarlosTestBase`; no skips). It uses the real payment, header and ext DAOs. The item-payment DAO is mocked because `BillingOnItemPayment` is not in the test persistence unit.
  - `shouldTakeDiscountOffInvoice_whenDiscountedPaymentDeleted`: after deleting, the payment row is gone, header paid is 20.00, and `getAccountVal` reads `payment` as 20.00 and `discount` as 0.00.
  - `shouldLeaveEveryRow_whenDeletionWouldLeaveNetPaidBelowZero`: the refusal leaves the row, the header paid and the ext `payment`/`refund` unchanged.
  - Both fail against the pre-change service (verified, then restored).
  - The file name does not match `*Dao*IntegrationTest`, so it is not in the MariaDB DAO job. It uses only standard JPA plus the existing `findForUpdate`.
- `MutatorActionGetRejectionContractUnitTest`: registration as above.

### RED

Step 2 command (`mvn -B -ntp -q test -Dtest='BillingPaymentLedgerUnitTest,BillingOnPayments2ActionUnitTest,BillingOnHistoryBalanceServiceUnitTest,BillingOnCorrectionRenderComposerUnitTest,BillingPaymentDeletionServiceUnitTest,BillingOnInvoiceTotalsServiceUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`):

1. As written, compilation failed as predicted:
   `BillingPaymentLedgerUnitTest.java:[273,26] cannot find symbol  symbol: method balance(java.math.BigDecimal)` (and the other `balance` uses), and `BillingOnPayments2ActionUnitTest.java:[264,55] cannot find symbol  symbol: method unlistedNet(...)`.
2. With stubs in place (`balance` = the old gross rule `total - paid() - discounts + credits`, and `unlistedNet` delegating to `unlistedPaid`), the result was `Tests run: 99, Failures: 15, Errors: 1`. The failures were on gross-paid figures, as predicted:
   - Ledger: `expected: 45.00 but was: 35.00`, `expected: 48.00 but was: 38.00`, `expected: 40.00 but was: 20.00`.
   - Action: page balance `expected: 45.00 but was: 35.00`; item `"?45.00"` vs `"?35.00"` (the JVM default-locale currency symbol); refusal: errors `[]` instead of the message.
   - History: `45.00` vs `35.00`.
   - Composer: `expected: "$50.00" but was: "$60.00"`.
   - Deletion: "Expecting code to raise a throwable"; the discount/credit `setExtItem` calls were missing.
   - Totals: `0.01` vs `0.0002`, `48.00` vs `50.00`, and `NullPointerException` at `BillingOnInvoiceTotalsService.java:75` for the null total.

### GREEN

Step 4 command plus the related tests: `mvn -B -ntp -q test -Dtest='BillingPaymentLedgerUnitTest,BillingOnPayments2ActionUnitTest,BillingOnHistoryBalanceServiceUnitTest,BillingOnCorrectionRenderComposerUnitTest,BillingPaymentDeletionServiceUnitTest,BillingOnInvoiceTotalsServiceUnitTest,BillingOnHistoryBalanceCalculatorUnitTest,BillingOnThirdPartyInvoiceViewModelAssemblerUnitTest,BillingOnThirdPartyPaymentsNoteUnitTest,MutatorActionGetRejectionContractUnitTest,BillingPaymentDeletionServiceIntegrationTest,BillingOnHistoryViewModelAssemblerUnitTest,BillingOnCorrectionViewModelAssemblerUnitTest,BillingCorrection2ActionUnitTest,ViewBillingOnHistory2ActionUnitTest,MissingBillingActionPrivilegeUnitTest,AddThirdPartyPayment2ActionUnitTest,UpdateBillingOnCorrection2ActionUnitTest,BillingONExtDaoIntegrationTest,BillingCorrectionServiceIntegrationTest,BillingONCHeader1UnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` exited 0, with 0 failures, 0 errors and 0 skipped in every class.

| Test class | Tests run |
|---|---|
| Ledger | 18 |
| Payments action | 41 |
| History service | 6 |
| Composer | 8 |
| Deletion service | 16 |
| Totals service | 10 |
| History calculator | 4 |
| Third-party invoice assembler | 2 |
| Payments note | 1 |
| Contract | 297 |
| Deletion integration | 2 |
| History assembler | 14 |
| Correction assembler | 10 |
| `BillingCorrection2Action` | 4 |
| `ViewBillingOnHistory2Action` | 11 |
| `MissingBillingActionPrivilege` | 73 |
| `AddThirdPartyPayment2Action` | 8 |
| `UpdateBillingOnCorrection2Action` | 9 |
| `BillingONExtDaoIntegrationTest` | 28 |
| `BillingCorrectionServiceIntegrationTest` | 45 |

The named Keep tests all pass:
- `shouldNameNoSystem_whenPaymentsNoteIsShown`;
- the ledger tests;
- `shouldRebalanceHeaderAndUpdateExtKeys_onHappyPath`, `shouldKeepOscar19Refunds_whenDeletingCarlosPaymentFromUnconfirmedInvoice` and `shouldRefuseDeletion_whenOscar19PaymentAmountCannotBeConfirmed`;
- `shouldRenderInvoice_withoutCallingUnusedPaymentTotalLoaders`.

`bash scripts/lint/check-bdd-test-naming.sh`: passed (615 files).

## Files changed

- `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/BillingPaymentLedger.java`
- `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/web/BillingOnPayments2Action.java`
- `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingOnHistoryBalanceService.java`
- `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/assembler/BillingOnCorrectionRenderComposer.java`
- `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingPaymentDeletionService.java`
- `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingOnInvoiceTotalsService.java`
- `docs/billing-ontario-module.md`
- Tests:
  - the six named test files;
  - `src/test/java/io/github/carlos_emr/carlos/app/contract/MutatorActionGetRejectionContractUnitTest.java`;
  - new `src/test/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingPaymentDeletionServiceIntegrationTest.java` (CARLOS header, `@since 2026-12-10`).

## Self-review

- Coverage: every changed executable line in the six main files runs in these tests, including both outcomes of the deletion guard, `removed != null`, and `reduceAccountVal`'s zero/non-zero paths.
- Security and PHI:
  - No PHI appears in messages or logs. The refusal text names nothing.
  - The JSP already encodes errors with `<carlos:encode>`.
  - The privilege checks are untouched.
  - The new code adds no SQL.
- The refusal text is hard-coded English, verbatim from the brief. The payments window already shows hard-coded English ("Error:" and the existing refusal), so no i18n key was added, per the global rule.
- The third-party invoice page is unchanged (Keep).

## Concerns / notes

1. **Pre-existing double minus on the correction page:** `BillingOnCorrectionRenderComposer.formatCurrency` prefixes `-` to `NumberFormat.format(amount)`, which already prints `-$5.00`. An overpaid bill's balance therefore shows `--$5.00`. This is not changed here, because it is outside C1's brief; it is a one-word fix (`currency.format(amount.abs())`) if the controller wants it.
2. **Now unused in main code:**
   - `BillingOnHistoryBalanceCalculator.balance` (its `Result` record is still used; its test is a Keep test);
   - `BillingONPaymentDao.find3rdPartyPayRecordsByBill`, `calculatePaymentTotal` and `calculateRefundTotal`.

   I left them in place.
3. **Already-negative net paid:** the negative-net-paid guard also refuses deleting a row that is not in the ledger (`removed == null`) when the invoice's net paid is already negative, a state CARLOS never writes. It writes nothing in that case, but the message ("Delete the refunds…") may not fit that corrupt state.
4. **No Delete control in the UI:** the payments window renders no Delete control, so the refusal can only be reached by a direct POST today.
