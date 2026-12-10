# Task 29 review (C3): billing status report totals

Commit reviewed: 444a4d7308 (base 0478fa79b2), one commit, 12 files.

### Spec Compliance
- ✅ Spec compliant. Every file the brief lists has its hunk (5 main Java files, `test-context-full.xml`, 6 test files), and no file outside the list changed.
  - `findByMagic2` (BillingONCHeader1DaoImpl.java:591-640): the `BillingONPayment bp` and `RaDetail rd` joins are gone. One payment `EXISTS` is added when either payment date is set (:595-597), with the bounds inside it through `ParamAppender.addParam` (:647-660). The RA `EXISTS` is correlated on `rd.billingNo = ch1.id AND rd.serviceCode = bi.serviceCode` and adds `AND rd.claimNo = :claimNo` unless the value is "%" (:598-607). The order is `ch1.billingDate, ch1.billingTime, ch1.id, bi.id` (:636).
  - `findByMagic` (:539-563): the base is `SELECT h FROM BillingONCHeader1 h` with the payment EXISTS always present (:546), and the order is `h.billingDate, h.billingTime, h.id` (:559). Keep: the visit-location filter `h.faciltyNum = :facilityNum` is unchanged (:552-554).
  - `startOfNextDay` (:663-671) holds the old Calendar logic unchanged, and both methods reach it through `addPaymentExists`.
  - DAO: `getNetAmountPaidByItemId` replaces `getAmountPaidByItemId` (BillingOnItemPaymentDao.java:40-46, with the "net of refunds" Javadoc). The implementation (BillingOnItemPaymentDaoImpl.java:72-91) uses the brief's two-sum query, counts a null sum as zero, catches `NoResultException` as 0.00 and returns paid - refund at scale 2.
  - Loader: both calls are renamed (BillingOnClaimLoader.java:259, :463). Assembler: `patientCount++` now comes after the RA-code `continue` (BillingOnStatusViewModelAssembler.java:481-489), and nothing else in the loop moved.
  - Tests: all named tests are present with the brief's setups and expected counts (BillingONCHeader1DaoIntegrationTest.java:211-255; BillingOnItemPaymentDaoIntegrationTest.java:70-81; BillingOnItemPaymentDaoImplUnitTest.java:53-74; BillingOnClaimLoaderUnitTest renames; BillingOnStatusViewModelAssemblerUnreadableCountUnitTest `shouldCountOnlyRowsMatchingRaCode_whenRaCodeFilterApplied`). The new test is in `SHARED_BILLING_TESTS`, and the entity is registered in `test-context-full.xml`.
  - Callers: `grep getAmountPaidByItemId` over `src/` finds none left. The only hits are the plan and stale generated Javadoc under `docs/static/javadoc/ca/openosp/...`, which is a legacy tree and not maintained.
  - Commit: the subject carries `#7154 C3`, there is no `-s` line, and the three-line trailer block matches the controller ruling.
- ⚠️ Cannot verify from diff:
  - The GREEN run (98 tests, 0 failures) is the implementer's claim. I did not re-run it.
  - The new DAO integration tests on MariaDB are deferred to Task 52. The fixtures use no associations and FAKE values (RaDetail HIN "0000000000"), so I see no MariaDB-specific risk.
  - Coverage floors for the 5 changed sources are deferred to Task 51.

### Strengths
- The fix removes the multiplication at its source: EXISTS subqueries, not DISTINCT or Java-side dedup. Unpaid items stay listed with no payment filter (the EXISTS is only added when a date is set, :595), and "%" still means any claim number while the RA service-code correlation is kept (:599-603).
- Adding `ch1.id, bi.id` to the order makes the loader's non-PAT `prevId` paid-dedup (BillingOnClaimLoader.java:466-472) reliable. Before, two claims with the same billing date and time could interleave and stamp `ch1.paid` twice.
- Checks I ran on call sites:
  - `findByMagic` and `findByMagic2` have one caller each (BillingOnClaimLoader.java:292, :444), and neither relied on the duplicate rows.
  - Nothing downstream subtracts refunds a second time: `grep -i refund` over the assembler, the loader and the status JSPs found only the unrelated billing-history method at :611/:641.
- `ParamAppender.and(clause, name, value)` skips only a null value (ParamAppender.java:57-62). A non-null claimNo, including "", therefore keeps the RA EXISTS, as the old join did.
- `refund` is stored as a positive amount (`calculateItemRefundTotal`, BillingOnItemPaymentDao.java:65-73), so paid - refund matches the existing ledger convention.
- `shouldReturnEachItemOnce_whenSeveralPaymentsAndRaRowsMatch` covers every row count the brief names. It clears the persistence context (:219), so it tests the query and not the first-level cache.

### Issues
#### Critical (Must Fix)
None.

#### Important (Should Fix)
None.

#### Minor (Nice to Have)
1. **No test pins the scale-2 zero.** BillingOnItemPaymentDaoImplUnitTest.java:53, :60 and BillingOnItemPaymentDaoIntegrationTest.java:80 compare with `isEqualByComparingTo(new BigDecimal("0.00"))`, which accepts `0` as well as `0.00`.
   - Why it matters: the scale is user-visible, because the loader shows `amountPaid.toString()` (BillingOnClaimLoader.java:259-260, :463-464). A regression that returned `BigDecimal.ZERO` unscaled would show "0" on the status page and no test would fail.
   - Fix: use `isEqualTo(new BigDecimal("0.00"))` in the zero-path tests, as `shouldSubtractRefund_whenBothSumsPresent` (:67) already does.
2. **The RA service-code correlation is not tested.** No test pins `rd.serviceCode = bi.serviceCode` inside the RA EXISTS (BillingONCHeader1DaoImpl.java:599-600). The new test's only item and all its RA rows share the code A007A (BillingONCHeader1DaoIntegrationTest.java:213-218), so dropping the correlation would not fail any test.
   - Fix: add a second item (for example K030A) with no RA row, and assert that claimNo "%" returns only the A007A item.
   - This is preserved behaviour, so it is a coverage gap, not a defect.
3. **Fully qualified `RoundingMode`.** BillingOnItemPaymentDaoImpl.java:90 writes `java.math.RoundingMode.HALF_UP` in full, while `java.math.BigDecimal` is imported (:26). Import `RoundingMode` for consistency.
4. **The report's RED evidence is incomplete.** By the report's own account, RED lines were not captured for `shouldReturnEachHeaderOnce_whenBillHasSeveralPayments`, `shouldSubtractRefunds_whenSummingItemPayments` and `shouldReturnZero_whenSumsAreNull` (the output was cut at 30 lines).
   - From the diff, each would fail on the old code:
     - the old `findByMagic` join returns the header twice, against `containsExactly` at :248;
     - the old gross sum gives 60.00;
     - the old `(BigDecimal) getSingleResult()` would throw a ClassCastException on `Object[]`.
   - So this is an evidence gap, not a test-quality defect.

### Assessment
**Task quality:** Approved
**Reasoning:** The EXISTS rewrite, the net-of-refunds DAO and the moved patient count do exactly what the brief asks, keep all three Keep behaviours, and are covered by real H2 integration tests and focused unit tests. The remaining items are test-precision and evidence gaps only.
