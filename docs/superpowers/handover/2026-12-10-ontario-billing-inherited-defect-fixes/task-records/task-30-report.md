# Task 30 report (C5)

Status: DONE

## Implemented
- Report assembler: item paid/refund columns use only item payments whose payment is in the window; the full ledger is read (one query) for every invoice with a window payment; window entries and outstanding both come from that ledger; outstanding is `fullLedger.balance(totalBilled)` (bill-wide, includes discounts/credits/refunds).
- `getPayMethodDesc` returns null (with a LogSafe warn) for a missing type or non-numeric value; new `existsByKeyAndValue`.
- Invoice view model/assembler: `paymentMethodRemoved`; JSP shows "(Payment type no longer available)" via new key in 5 bundles.
- `RemovePaymentType2Action` takes `BillingONExtDao`, refuses removal (ret 1, "This payment type is recorded on some bills!") when a payMethod ext row names the type; returns `NONE` instead of null.
- Visible refusal check: `manageBillingPaymentType.jsp` already alerts "Failed to delete the payment type, reason:" + `data.reason` on ret != 0. No change needed.
- Contract test: `MutatorActionGetRejectionContractUnitTest` needed no wiring change (300 pass).

## Tests (all new per brief)
GREEN (full Step 2 command + BillingPaymentLedgerUnitTest + MutatorActionGetRejectionContractUnitTest): 398 run, 0 failures, 0 skipped, BUILD SUCCESS. Includes BillingONExt Dao Integration (32, four new DAO tests), RemovePaymentType2Action (8), invoice assembler (4), JSP banners (19), report assembler (17).
RED: (1) with src/main stashed, test compile failed: missing `paymentMethodRemoved`, `isPaymentMethodRemoved`, `existsByKeyAndValue`, 4-arg constructor. (2) with only the report assembler reverted to HEAD, 4 failures: item amtPaid expected 40.00 was 70.00; outstanding expected 0.00 was 60.00; expected 35.00 was 40.00; `shouldReadFullLedger...` failed (never queried the full ledger). The DAO/action/JSP/invoice-assembler RED is the compile failure; their null/refusal behaviour had no pre-existing code path.
Lints: check-encoder-null-safety PASS; check-bdd-test-naming PASS.

## Notes / concerns
- A window row absent from the full ledger read (deleted between queries) falls back to a single-row ledger, as before.
- DAO integration tests ran on H2 only; MariaDB run is Task 52 Step 5. The JPQL is portable.
- Not run: coverage floors (Task 51).

## Fix round 1
- Added `shouldSkipInvoiceWithNoWindowPayment_whenAnotherInvoiceHasOne` (two invoices, one window payment: one row, item count 1, full-ledger query called once with [123]). RED: with the `fullLedger == null` skip replaced by a row-emitting branch it failed ("Expected size: 1 but was: 2"); GREEN with the real code.
- Added parameterized `shouldHideOutstanding_whenBillIsHcpRmbWcbOrDeleted` (HCP, RMB, WCB, deleted): no existing test pinned it. Passes (the behaviour was unchanged).
- `getPayMethodDesc`: the NumberFormatException branch now logs its own LogSafe-sanitized warn and returns null; no silent path. RemovePaymentType2Action class Javadoc now mentions the payMethod ext guard.
- Tests: Step 2 command + BillingPaymentLedgerUnitTest: 103 run, 0 failures, 0 skips. BDD naming lint passes.
