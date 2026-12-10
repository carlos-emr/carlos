# Task 24 review: Payment ledger balance (C1)

Reviewed: commit `7822b336a1` (diff `3fb67e5a33..7822b336a1`), the brief, the implementer report, the global constraints.

### Spec Compliance
- ✅ Spec compliant. Each file the brief lists has its hunk:
  - `BillingPaymentLedger.java:218`: `balance(total)` = `total - netPaid - discounts() + credits()`, with a null total counted as zero and `setScale(2, HALF_UP)`. Its Javadoc says it is the one balance rule (C1-1 rule).
  - `BillingOnPayments2Action`:
    - `listPayments` uses `ledger.balance(total)` (diff l.433-435).
    - The running sum adds `entry.net()` (diff l.571-573), and the last unlisted row adds `unlistedNet` (diff l.577-578).
    - The item balance adds `itemRefund`, read by `parseDec(getRefund())`. The refund stays out of `amountUnreadable`, and `realPaid` is unchanged (diff l.525-542).
    - `unlistedPaid` is replaced by `unlistedNet` (`netPaid() - Σ entry.net()`), and the 7-arg parameter is renamed with its Javadoc (diff l.498-512, 599-615).
  - `BillingOnHistoryBalanceService.calculate` returns `ledger.balance(bCh1.getTotal())` (diff l.228).
  - `BillingOnCorrectionRenderComposer.java:259-260`: balance is `ledger.balance(total)` and payment is `netPaid() - credits()` (C1-2). The unused locals and the empty refund block are gone.
  - `BillingPaymentDeletionService.java:122`: the negative-net-paid guard runs before `deleteByPaymentId`/`remove` (C1-3), with the exact message from the brief. `reduceAccountVal` (:172) writes `KEY_DISCOUNT`/`KEY_CREDIT` only for a non-zero amount, floored at 0, scale 2, with `'1'`.
  - `BillingOnInvoiceTotalsService.calculateBalanceOwing` delegates to the ledger, with its Javadoc updated (C1-1).
  - `docs/billing-ontario-module.md`: §5.4 is rewritten, the §5.5 deletion bullet is extended, and the open follow-up bullet is deleted.
- ✅ Every named test is present, with the brief's fixtures and figures:
  - Ledger: 5 tests.
  - Action: 2 new tests, plus the 2 `unlistedNet` updates (diff l.1359-1365, 1387).
  - History: 1 test.
  - Composer: 1 test.
  - Deletion: 4 tests.
  - Totals: 1 new test and 2 renames, and `stubInvoice` stubs the new DAO call.
- ✅ Controller extras:
  - **Deletion refusal visible on the payments window.**
    - The service throws `BillingValidationException`.
    - `BillingOnPayments2Action.deletePayment` (:746-751) catches it and returns `listPayments(List.of(message))`.
    - `billingON3rdPayments.jsp:348-350` renders each error through `<carlos:encode>`.
    - Pinned end-to-end through `execute()` with the real service by `shouldListPaymentsWithRefundReason_whenDeletionWouldLeaveNetPaidBelowZero` (diff l.1474-1524). It asserts the message, both rows still listed, and no remove, delete, merge or `setExtItem`.
  - **GET/HEAD refused before any write.**
    - `execute()` (:157) and `deletePayment()` (:731) both call `requirePost` before the service call.
    - The class is registered in `CONDITIONAL_MUTATORS` (diff l.640-644), `IN_SCOPE_EXPLICIT_CLASSES` (diff l.666-667) and `conditionalMethodMutators()` for `savePayment` and `deletePayment` (diff l.689-693).
    - The parameterized test drives GET and HEAD through `assertRejectsUnsafeMethod` (contract test :1711-1717).
    - Focused GET tests already exist: `BillingOnPayments2ActionUnitTest.java:411-447`.
    - `MUTATION_INTENT_PARAMS_BY_ROUTE` is correctly not needed, because `method` picks the write.
  - **`correctionVersion` excludes payments.** The composer hunk does not touch the version. The new composer test asserts `getCorrectionVersion()` equals `BillingOnCorrectionVersion.of(bill, null, null, null)` with payments present (diff l.859-861).
  - **Commit trailers.** `git log -1 7822b336a1` ends with exactly the three-line controller block, with no duplicate `Signed-off-by` from `-s`. The subject carries `#7154 C1`.
- ⚠️ Cannot verify from the diff:
  - The report's test runs, including RED 15F/1E and GREEN 0/0/0 across 21 classes. They were not re-run, per the instructions.
  - The coverage of changed lines. Task 51 records the floor for the composer, which now has coverage.

### Strengths
- **The guard is ordered correctly.** `netPaid` is computed from the pre-delete ledger, and the throw comes before any of the four writes (`BillingPaymentDeletionService.java:116-127`). Both a unit test (`shouldRefuseDelete_whenNetPaidWouldFallBelowZero`, diff l.1308-1312) and an H2 integration test (`shouldLeaveEveryRow_whenDeletionWouldLeaveNetPaidBelowZero`) pin this. The integration test reads back through the real `getAccountVal`.
- **The boundary and the floor are tested:** `shouldDeletePayment_whenNetPaidWouldBeExactlyZero` and `shouldNotWriteNegativeDiscount_whenStoredDiscountIsBelowDeletedPaymentsDiscount`.
- **One rule replaces four copies of the balance arithmetic.** The history, composer, action and totals paths each had their own copy; the ledger now holds the single rule. The totals service's null-total NPE (old pinned-bug test) is fixed as a side effect.
- **The contract-test registration was mutation-checked.** The report says the test failed with the guards removed.
- **The action-level refusal test uses the real deletion service** over mocked DAOs, not a stubbed throw.

### Issues

#### Critical (Must Fix)
None.

#### Important (Should Fix)
None.

#### Minor (Nice to Have)

1. **Concern 1 (assessed as asked): the "--$5.00" double minus is pre-existing, and C1-2 does not make it reachable in normal use.**
   - **Where.** `BillingOnCorrectionRenderComposer.java:270-271` prefixes `-` to `NumberFormat.getCurrencyInstance(Locale.US).format(amount)`. That call already prints `-$5.00`; I checked this with jshell on JDK 25. So any negative figure renders `--$5.00`.
   - **Balance figure.** Reachability goes down. The new balance is `total - netPaid - disc + credit`, which is ≥ the old `total - paid - disc + credit` because `netPaid ≤ paid`. Before this task, a normal pay → refund → re-pay sequence made the balance negative and showed `--$X`:
     - total 100;
     - paid 100, refund 100, paid 100;
     - old balance −100, new balance 0.

     Genuine overpayment gives a negative balance before and after.
   - **Payment figure.** It is newly negative only when `credits ≤ paid < credits + refunds`, which means the money returned exceeds the money received. Consistent data never reaches that state. `BillingPaymentSaveService.saveThirdPartyPayment` (:128-136) does not refuse an over-refund, but an over-refund already writes a negative `KEY_PAYMENT`, which `getAccountVal` then refuses. The invoice is broken in that state regardless of this display.
   - **Rating: Minor, not a defect this task exposes.** The fix is still worth taking now, because this task's diff touches the composer and the new composer test is a ready harness: `currency.format(amount.abs())`, plus one negative-balance assertion. The payments window already does exactly this (`BillingOnPayments2Action.java:368-369, 440-442`).
2. **"The PDF `balance_owing` uses it" is inaccurate.** The claim appears in:
   - `BillingPaymentLedger.java:211`;
   - `docs/billing-ontario-module.md:468`;
   - the commit body ("the PDF balance_owing ignored discounts and credits").

   The invoice PDF (`PdfRecordPrinter.printBillingInvoice` → `APExecute`) and eForms take `balance_owing` from the `apconfig.xml:2900-2917` SQL over the invoice's `payment`/`discount`/`credit` ext rows. That SQL already subtracted discounts and added credits. `calculateBalanceOwing` has no live caller: its only reference is commented-out code at `BillingONManager.java:129`.

   The behaviour is right. The ext-row reduction in `deletePayment` is what actually fixes the PDF, and the brief's premise for C1-1 is the source of the conflation. But the docs now tell a maintainer that changing `ledger.balance` reaches the PDF, which it does not. Reword §5.4 and the Javadoc: "the PDF/eForm `balance_owing` is the apconfig SQL over the invoice's ext rows; it agrees with this rule while the save and delete paths keep those rows in step (§5.5)." The commit text cannot be amended, so say this in the PR body.
3. **Stale comment.** `BillingOnPayments2Action.java:747-748`: the `BillingValidationException` catch comment still says the refusal is "an OSCAR 19 payment whose amount is not known". It now also covers the negative-net-paid refusal and a corrupt ext row (item 5).
4. **Dead stub.** `BillingOnInvoiceTotalsServiceUnitTest.java:79`: `stubInvoice` still stubs `find3rdPartyPayRecordsByBill`, which production no longer calls. It is harmless with plain `Mockito.mock`, but it reads as if the old query still mattered.
5. **A corrupt ext row now blocks deletion.** `BillingPaymentDeletionService.java:172-177`: `reduceAccountVal` calls `getAccountVal`, which throws `BillingValidationException("Corrupt billing_on_ext.discount value; see logs for billingNo")` (`BillingONExtDaoImpl.java:357-363`) on a malformed stored discount or credit. That happens after `remove`/`merge`/`setExtItem(payment)` inside the service's `@Transactional`, so it rolls back and the payments window lists the message. That is visible and fails closed, so the behaviour is acceptable, but no test covers it.
6. **Misleading message for an already-negative invoice.** This is the report's concern 3. When the invoice's net paid is already negative and the row is not in the ledger (`removed == null`), the guard at `BillingPaymentDeletionService.java:122` refuses with "Delete the refunds recorded after this payment first." That does not describe the state. CARLOS never writes that state through this path (but see item 1: the save path can). Low impact.
7. **Unused code.** `BillingOnHistoryBalanceCalculator.balance` (:49), `BillingONPaymentDao.find3rdPartyPayRecordsByBill(bCh1)`, `calculatePaymentTotal` and `calculateRefundTotal` no longer have callers in main code. They were left in place deliberately. Removing them is whole-branch cleanup, not this task's.
8. **Outside this brief, for the controller.** C1-3 guards deletion against a negative net paid, but `BillingPaymentSaveService.saveThirdPartyPayment` (:128-136) still accepts a refund larger than the net paid. It then writes the same negative `KEY_PAYMENT` that the C1-3 comment says breaks every later `getAccountVal` read. If no other task covers this, track it.

### Assessment
**Task quality:** Approved

**Reasoning:** Every brief requirement and controller extra is met. The tests cover success, refusal, boundary and floor paths, including H2 and an action-level end-to-end refusal, and the GET/HEAD contract is registered and was mutation-checked. The remaining items are a pre-existing formatting bug that C1-2 does not newly expose in consistent data, and inaccurate wording about where the PDF balance comes from.
