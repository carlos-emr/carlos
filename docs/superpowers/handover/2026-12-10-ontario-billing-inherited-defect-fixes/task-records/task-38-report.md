# Task 38 report (D5, GST whole-number rate)

Status: DONE. Subject: "fix(billing): GST control saves only whole-number rates from 0 to 100 (#7154 D5)". Not pushed.

## Callers of GstSettingsService.setCurrentPercent
grep over src/main, src/test, JSPs, scripts: the only main caller is GstControl2Action. BC billing (BillingBillingManager) and BillingOnReviewViewModelAssembler only call getCurrentPercent. Tests call it only from the two Gst unit tests. The service-level throw is safe.

## Decisions
- The action already trimmed before the blank check. " 13 " is trimmed and saved as 13 (the number typed); test shouldSaveTypedNumber_whenPercentHasSurroundingWhitespace.
- Pattern is ASCII \d{1,3}; a non-ASCII digit (U+0663) is refused (new BigDecimal would have saved it as 3). Added to the brief's refused list.
- GET still never writes: shouldNotPersistGstPercent_whenRequestIsGet passes; MutatorActionGetRejectionContractUnitTest (301 tests) passes.
- JSP: script block and onclick removed, inputmode="numeric" added. Not listed in scripts/jsp-inline-scripts.test.js or the node inventory, so no inventory edit. Page has bare <html>, no lang="en".
- All Keep tests exist under the named names and pass.

## RED (before implementation)
mvn ... -Dtest='GstControl2ActionUnitTest,GstSettingsServiceUnitTest': Tests run: 29, Failures: 11 =
shouldAddErrorAndNotPersist_whenPercentIsNotWholeNumberFromZeroToHundred [1]-[6] (value persisted), shouldNotRewriteEnteredPercent_forPageContract (JSP still had extractNums), shouldThrow_whenPercentIsNotWholeNumberFromZeroToHundred [1]-[3] and shouldThrow_whenPercentIsNull (no throw). As predicted.

## GREEN
Same command plus GstControlDaoIntegrationTest and MutatorActionGetRejectionContractUnitTest:
GstControl2ActionUnitTest 16/0 failures; GstSettingsServiceUnitTest 13/0; GstControlDaoIntegrationTest 4/0; MutatorActionGetRejectionContractUnitTest 301/0.
check-encoder-null-safety.sh PASS; check-bdd-test-naming.sh PASS.

## Concerns
No browser check added; a Playwright case (5.5 refused, nothing saved) could join the Task 43-49 scripts (billing-on-gst-css-benefit-playwright-checks.js already drives /admin/GstControl).
