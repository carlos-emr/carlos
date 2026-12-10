# Task 30 review (C5): Payments Received report and removed payment types

Reviewed: commit 52415d69ec (444a4d7308..52415d69ec), 17 files, against task-30-brief.md, global-constraints.md and the implementer report. Line numbers are at HEAD 52415d69ec.

### Spec Compliance
- ✅ Spec compliant. Every file the brief lists has its hunk: the report assembler, `BillingONExtDao`/`Impl`, the invoice assembler, the view model, `RemovePaymentType2Action`, `billingON3rdInv.jsp`, all five bundles (each placed after `...3rdpartyinvoice.dueDate`, with the brief's wording and `\uXXXX` escapes), and the five test files.
- ✅ C5 item 1, earlier payment shown as paid in the window: item payments are now limited to the window's payment ids (`BillingOnPaymentViewModelAssembler.java:496-503`). `shouldCountOnlyWindowItemPayments_whenItemWasAlsoPaidEarlier` pins it (40.00, not 70.00).
- ✅ C5 item 2, Outstanding ignoring out-of-window payments and discounts: outstanding is `fullLedger.balance(totalBilled)` (`:601`), the Task 24 rule, following decision C5-1 (bill-wide). Pinned by `shouldCountEarlierPayments_inOutstanding` (0.00, not bold) and `shouldSubtractDiscounts_fromOutstanding` (35.00).
- ✅ `fullLedgers` reads every invoice with a window payment in one call (`:640-660`). The `hasNoTotals` filter is gone, the Javadoc is updated, `paymentsInWindow` has lost its null branch, and the loop does `continue` on a missing ledger (`:518-522`). The rewritten `shouldReadFullLedger_whenEveryPaymentInWindowHasTotals` captures `[123]`.
- ✅ C5 item 3, removed type breaks the invoice page: `getPayMethodDesc` returns null after a `LogSafe` warn on a non-numeric or unknown value (`BillingONExtDaoImpl.java:110-121`). The invoice assembler sets `paymentMethodRemoved(true)` with label "" (`BillingOnThirdPartyInvoiceViewModelAssembler.java:190-196`), and the JSP shows the new key (`billingON3rdInv.jsp:251-258`). `getPayMethodDesc` has only this one caller in `src/main/` (grep), so the null return reaches nothing else.
- ✅ C5 item 3, a recorded type can still be removed: `existsByKeyAndValue` uses the exact parameterized JPQL the brief gives, with no status filter (`BillingONExtDaoImpl.java:124-131`). The action refuses with `ret` 1 and the brief's reason (`RemovePaymentType2Action.java:107-112`), and both `return null` lines became `return NONE` (`:93`, `:122`).
- ✅ The refusal reaches the user: `manageBillingPaymentType.jsp:127-128` alerts `"Failed to delete the payment type, reason:" + data.reason` whenever `ret` is not 0 (checked).
- ✅ Spring wiring: the action is mapped by class only (`struts-billing.xml:570`), and the Spring object factory supplies the new `BillingONExtDao` constructor argument. No other test constructs the action (grep of `src/test`).
- ✅ Commit: one commit, Conventional subject with `#7154 C5`, and exactly the required three-line trailer block. No `-s` was used.
- ⚠️ Cannot verify from the diff:
  - That the four new `BillingONExtDaoIntegrationTest` cases pass on MariaDB. The report says they ran on H2 only; this is Task 52 Step 5. `e.value` in JPQL matches the existing DAO queries.
  - The report's 398-test GREEN run and the RED evidence. These are claims I did not re-run.
  - Coverage floors (Task 51); see the Important finding below.

### Strengths
- The window/ledger split is exact. Window entries for rows that carry totals are unchanged (`BillingPaymentLedger.of` builds them from the row totals, `BillingPaymentLedger.java:138-142`), so moving every invoice onto the full-ledger path does not alter paid or refunded figures. The window order is kept (`paymentsInWindow` iterates the window rows).
- The full-ledger query receives a subset of the IN list the window query already takes, so it adds no new size risk (`BillingONPaymentDaoImpl.java:90-104`, `:268`).
- The refusal is checked before `remove` and short-circuits behind the existing count, so the existing "used in some payment" message keeps priority (`RemovePaymentType2Action.java:106-119`). The GET/HEAD Keep test now also asserts that the ext DAO is never touched (`RemovePaymentType2ActionUnitTest`, `verifyNoInteractions(..., mockExtDao)`).
- The JSP keeps `<carlos:encode>` on the label branch, and the removed branch has no user data to encode. No `lang="en"` is present (grep).
- No PHI is logged: the warn logs only the sanitized payMethod value.

### Issues

#### Critical (Must Fix)
None.

#### Important (Should Fix)
1. `BillingOnPaymentViewModelAssembler.java:519-522`: the new `if (fullLedger == null) continue;` branch is not executed by any test.
   - Every test that feeds third-party invoices (`BillingOnPaymentViewModelAssemblerUnitTest` :282, :354, :406 helper, :459) gives each invoice at least one window payment. The other tests leave `get3rdPartyInvoiceByDate` returning an empty list. grep finds no other test of this assembler that feeds invoices.
   - This branch is now the only path for the brief's Keep line "the zero-activity skip still applies" when an invoice has no payment in the window. It also breaks the binding coverage rule ("every changed executable line … and every new branch outcome"), so it will block Task 51's floor.
   - Fix: add a test with two invoices where only one has a window payment. Assert one row, `thirdPartyItemCount` 1, and that the full-ledger query was called with only the paid invoice's id. A second case could cover the existing zero-activity skip: a window payment with all-zero totals, so the row is skipped.

#### Minor (Nice to Have)
1. `BillingONExtDaoImpl.java:114-116`: the `catch (NumberFormatException e)` body holds only a comment. A message is logged two lines later, but the catch itself is empty, which is the shape the "no new catch may swallow an exception" rule and SpotBugs' `DE_MIGHT_IGNORE` target. Logging inside the catch, or checking digits before calling `parseInt`, removes the doubt.
2. `RemovePaymentType2Action.java:42-46`: the class Javadoc still says the delete is refused only "when the type is still referenced by an existing payment row". It should also mention a bill's `payMethod` ext row.
3. `BillingOnPartialResultBannersJspIntegrationTest.java:174-186`: only the removed branch is rendered. No JSP test renders the `<c:otherwise>` branch with a real label to show "(FAKE Cheque)" appears and the notice does not. A paired test would pin both sides of the new `<c:choose>`.
4. `BillingONExtDaoIntegrationTest.java:681-687`: "of any status" is only exercised with status '0'. `BillingCorrectionService.java:645` writes payMethod with status '1', which the refusal must also see. Adding a status-'1' row assertion would pin the contract the brief names.
5. `BillingONExtDaoIntegrationTest.java:684`: this test uses `hibernateTemplate.flush()` for a JPA DAO (`BillingONExtDaoImpl extends AbstractDaoImpl`), where the constraints call for `entityManager.flush()`. It follows the file's existing convention (29 uses), and the JPQL auto-flush makes the assertion valid either way.
6. The "outstanding column stays hidden for HCP/RMB/WCB and deleted bills" Keep line has no test in `BillingOnPaymentViewModelAssemblerUnitTest` (grep finds no HCP/WCB/RMB/DELETED). The gate at `:590-596` is unchanged code, but a pin would protect it now that the shown value comes from the ledger.

### Assessment
**Task quality:** Needs fixes
**Reasoning:** The implementation meets every requirement of the brief and is correct. But the new skip branch for an invoice with no window payment is untested, which leaves a brief Keep line unpinned and breaks the binding coverage rule. One added unit test resolves it.
