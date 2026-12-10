# Task 37 review (D7, Manage Billing Form premium list), commit b738519663

### Spec Compliance
- ✅ Spec compliant. Every brief item has its hunk: DAO ORDER BY (CtlBillingServicePremiumDaoImpl.java:70), assembler rewrite (ManageBillingFormViewModelAssembler.java:166-203: putIfAbsent map, TreeSet of distinct active codes, chunks of three, "" past the end, "" description without a fee row, cap and `rCount - 3` loop and null guards removed), package-private method (:174), jspf cells 2 and 3 wrapped in `c:if` with the `<td>`s kept (manageBillingform_premium.jspf:68-75), the four brief tests plus extras.
- Keep: ManageBillingFormPremiumDelete2Action not in the diff; rows stay three wide.
- ⚠️ Cannot verify from diff: the reported GREEN run and the MariaDB pass of the new DAO test (Task 52 Step 5). The report shows RED and GREEN output; I did not re-run.

### Strengths
- Delete-without-fee-row is proven by a real H2 test (CtlBillingServicePremiumDaoIntegrationTest.java:~128-150), not only argued.
- The DAO test asserts the full order (code, then newest date), so it fails on the old unordered query.
- The grep for other `search_ctlpremium` callers was done; the assembler is the only one.
- The jspf still uses `carlos:encode` everywhere; no new unencoded output, and no empty `service` checkbox is posted.

### Issues
#### Critical (Must Fix)
None.

#### Important (Should Fix)
1. ManageBillingFormViewModelAssembler.java:182-186: the new `if (p.getServiceCode() != null)` false outcome is never exercised (the unit tests only use non-null codes). The global constraints require every new branch outcome to be covered, and an uncovered branch blocks Task 51 floors. Add a unit test where `findByStatus("A")` returns a premium with a null code next to a normal one and assert the null one is skipped (no NPE, no row). Alternatively drop the guard if the column is NOT NULL, but then say so.

#### Minor (Nice to Have)
1. ManageBillingFormViewModelAssembler.java:178,182,184: inline fully-qualified `io.github...PremiumRow`, `java.util.Set`, `java.util.TreeSet`; import them. Style only (the PremiumRow qualification was inherited).
2. ManageBillingFormViewModelAssemblerUnitTest.java (shouldSkipEmptyPremiumCells_forPageContract): a string-contains check on the jspf proves only that the text exists, not that an empty cell renders without a checkbox. Brief-mandated; a Playwright or JSP-render check in Tasks 43-49 would close it. The report notes none was added; say which script, if any, will carry it.
3. CtlBillingServicePremiumDaoImpl.java:70: "newest" is by `billingserviceDate` only, so a future-dated fee row would win over the currently effective one. This matches the brief; note it for the whole-branch review. No tie-break exists for equal dates, and the description picked is then unspecified.
4. CtlBillingServicePremiumDaoIntegrationTest.java: `shouldRemovePremium_whenItHasNoFeeRow` re-implements the action's remove sequence in the test, so it proves the DAO calls rather than the action/service path. The report's cited BillingFormConfigurationServiceUnitTest covers the service; acceptable.
5. Report line "no H2 skips" and the persistence unit name `entityManagerFactory` (CtlBillingServicePremiumDaoIntegrationTest.java:~62) match what BillingServiceDaoIntegrationTest uses per the report; not re-verified.

### Assessment
**Task quality:** Needs fixes (one Important: untested null-code branch, which blocks the coverage rule).
**Reasoning:** The behaviour is correct and the tests prove the three defects fixed. The only gap is the uncovered null-skip branch against the coverage constraint.
