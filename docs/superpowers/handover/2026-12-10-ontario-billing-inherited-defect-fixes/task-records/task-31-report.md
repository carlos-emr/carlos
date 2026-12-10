# Task 31 report (C8 status page checkboxes)

Implemented: `isAllBillTypesSelected()` (containsAll DEFAULT_BILL_TYPES; empty/null false), JSP `#ALL` checked from it, `checkAll` handles single box / none with `var` index. Task 28 submitForm behaviour untouched.

RED: node (before JSP change) `node --test scripts/billing-on-status-page.test.js`: not ok 4 (single box), 5 (undefined), 7 (ALL binding); pass 4 fail 3.
Java: first run compile error `cannot find symbol isAllBillTypesSelected()`; after adding getter only, `shouldLeaveAllUnchecked_whenSearchCoversSomeBillTypes` failed (ALL always checked); 31 run, 1 failure.
GREEN: node 29 pass 0 fail (incl. billing-report-context, jsp-inline-scripts); mvn BillingOnStatusViewModelUnitTest + BillingOnPartialResultBannersJspIntegrationTest pass (includes Keep tests shouldExposeDefaultBillTypes_matchingLegacyScriptlet, shouldDefaultBillTypesToEmpty_whenNotSet, shouldRenderUsablePatientAndInvoiceLinks_whenTheStatusReportListsABill). encoder lint PASS, BDD naming PASS.
Extra tests: shouldReportNotAllSelected_whenNoTypesOrNullTypes; node tests for 1-box, none, 2-box toggle, and ALL binding.
Manual dev-page check deferred to the browser-check tasks.
