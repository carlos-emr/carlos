# Task 15 report (A10: batch billing names the failing row)

## Implemented
- BatchBillingSubmissionService: RowFailure gains `Kind kind` (PATIENT_NOT_FOUND, REMOVED, NOT_BILLED) with the 3-arg constructor kept; new RowNotBilledException(failure, rowCount, cause); lockSelectedRows now collects REMOVED failures (submission order, before any write) and submitAll returns SubmitResult(0, removed); the billing loop is indexed and wraps createBill..merge in catch RuntimeException -> RowNotBilledException (still a RuntimeException, so the @Transactional proxy rolls back the batch).
- BatchBill2Action: new showRowFailures (kind picks message/label keys); catch RowNotBilledException logs row position of N and LogSafe.exceptionTrace only.
- Four keys (notBilledRow, rowNotBilled, rowsRemoved, rowRemoved) in all five bundles, \u escapes, {0}/{1} intact; fr uses typographic apostrophe ’ like neighbours, so no '' needed.

## Tests
- Service unit: updated failure-propagation test, renamed removed-row test, new shouldNameEveryRemovedRow_inSubmissionOrder, rollback-rule test, plus extras (duplicate removed row names both appearances, PATIENT_NOT_FOUND kind kept, 3-arg default kind).
- H2 transaction integration: two new tests (removed row under real txn; createBill failure -> RowNotBilledException, not UnexpectedRollbackException, merge never called). None skipped.
- Action unit: two new tests; the not-billed test also uses LogCapture to assert the log names row 2 of 3 and contains no fee code, "demographic" or provider number; messages assert no demographic number/fee code.

## TDD
RED: with src/main stashed, `mvn -B -ntp -q test -Dtest=BatchBillingSubmissionServiceUnitTest,BatchBillingSubmissionTransactionIntegrationTest,BatchBill2ActionUnitTest ...` -> COMPILATION ERROR "cannot find symbol" for RowNotBilledException / Kind (expected).
GREEN: same plus BatchBillingRemovalServiceUnitTest, MutatorActionGetRejectionContractUnitTest, OscarResourcesBundleParseTest -> Tests run: 350, Failures 0, Errors 0, Skipped 0, BUILD SUCCESS (service 20, action 17, integration 3, removal 5, bundle 11, contract 294). All named Keep tests are in these classes and pass.
`scripts/lint/check-bdd-test-naming.sh` passed.

## Concerns
- Log of the not-billed path contains stack frames with line numbers only (LogSafe.exceptionTrace), no messages, so no PHI.
- Commit-time failures keep the generic notBilled message, as specified.
