# Task 5 report (A4)
Implemented: providerNoFromSelection (multisite bare number accepted, pipe-first refused via beforePipe); percentage rows stored with unit "1" on both save paths (new-billing and legacy); CalcResult.warningHtml and assemble appends it to warningMsg.
RED (stashed src/main): Multisite test "malformed xml_provider [999998]"; calc tests: unit expected "1" but was "3", lines unit/price mismatch, no warning.
GREEN: mvn test of the 8 classes in brief Step 4: all pass (one expected ERROR log line from an existing test). check-bdd-test-naming passes.
Files: BillingClaimSubmissionService, BillingShortcutPg2Service, BillingClaimSubmissionServiceUnitTest (hospitalBillingRequest static), two new test classes.
Not run: scripts/billing-on-hospital-shortcut-playwright-checks.js (needs running Tomcat/DB; none in this environment).
