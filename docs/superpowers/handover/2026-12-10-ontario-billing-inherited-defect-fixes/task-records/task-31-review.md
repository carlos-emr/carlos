### Spec Compliance
- ✅ Spec compliant. Getter `isAllBillTypesSelected()` = `billTypes.containsAll(DEFAULT_BILL_TYPES)` (BillingOnStatusViewModel.java:246); JSP `#ALL` uses `${statusModel.allBillTypesSelected ? 'checked' : ''}` (billingONStatus.jsp:285); `checkAll` uses `boxes` with `var i` (jsp:201-206), `isChecked` toggle kept. `handleStateChange`, `changeStatus`, per-type boxes untouched (diff shows no hunk). All four named Java tests and the three named node cases are present, plus extras.
- ⚠️ Cannot verify from diff: the report's green runs (not re-run per instructions); the manual one-row dev-page check is deferred by controller ruling.

### Strengths
- First-load behaviour is preserved: the assembler defaults billTypes to DEFAULT_BILL_TYPES when no `billType` param is posted (BillingOnStatusViewModelAssembler.java:116-118), so a fresh page still shows ALL checked; only a partial search now shows it unchecked.
- Empty and null lists give false (builder coalesces null to empty, ViewModel.java:174), tested at UnitTest `shouldReportNotAllSelected_whenNoTypesOrNullTypes`.
- JSP tests render the real page and assert the `checked` attribute both ways; node test runs the real extracted `checkAll` incl. toggle-back.
- The implicit global `i` is gone; the only call site (jsp:664) passes `document.invoiceForm.invoiceAction`, which is an element for one row and undefined for none, matching the fix.

### Issues
#### Critical (Must Fix)
None.
#### Important (Should Fix)
None.
#### Minor (Nice to Have)
- scripts/billing-on-status-page.test.js (last test): the `#ALL` binding check is a regex on JSP source and duplicates the rendered JSP integration test; harmless, but it pins the exact expression text and would break on a cosmetic refactor.
- No browser-level check that clicking "Action" ticks a lone row; deferred to browser-check tasks by controller ruling (Task 28/43-49 should include it).
- checkAll's single-element detection relies on `length === undefined`; a lone `<select>`/form-like node would misbehave, but `invoiceAction` is always a checkbox, so no practical risk.

### Assessment
**Task quality:** Approved
**Reasoning:** Small, targeted change that matches the brief exactly, keeps first-load and Keep behaviour, and has real rendered-JSP, unit and node tests covering the success, empty and single-box paths.
