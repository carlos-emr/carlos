# Task 20 report (E2)
Implemented: apply service skips 90-99 and 9A-9M (case-sensitive precompiled pattern) with exact reasons, no HIN, no chart/DAO calls; parser keeps 9A-9M records without the MOH lookup (other non-numeric codes still refuse the file, E1 untouched); docs §7 row (line ~694, found by name) updated.
RED: `mvn -B -ntp -q test -Dtest='BillingObecOutputApplyServiceUnitTest,BillingEdtObecOutputSpecificationParserUnitTest' ...` -> Tests run: 31, Failures: 6 (3x system-information, 2x unauthorized-user in apply service; parser keep-record for "9C"), as predicted. The 9N/9a keep-reason tests passed already (existing behaviour pinned).
GREEN: same command plus BillingDocumentErrorReportUpload2ActionUnitTest -> no failures (including the Keep tests). check-bdd-test-naming.sh passed.
Files: BillingObecOutputApplyService, BillingEdtObecOutputSpecificationParser, docs/billing-ontario-module.md, the two unit tests.
Concerns: none.
