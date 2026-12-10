# Task 29 report (C3)

Implemented: findByMagic/findByMagic2 use EXISTS subqueries for payments and RA rows (no join multiplication; visit-location filter, unpaid-item listing and "%" claim handling kept; order adds ch1.id, bi.id); new private static helpers addPaymentExists and startOfNextDay (extracted unchanged logic). `getAmountPaidByItemId` replaced by `getNetAmountPaidByItemId` (paid - refund, scale 2, nulls and NoResult = 0.00). `patientCount++` moved after the RA-code filter (Task 28 invoice-list bits untouched). BillingOnItemPayment registered in test-context-full.xml; new integration test added to SHARED_BILLING_TESTS.

Callers of getAmountPaidByItemId (whole tree incl. JSPs): BillingOnClaimLoader (2 main calls), BillingOnClaimLoaderUnitTest (2 stubs + comment), BillingOnItemPaymentDaoImplUnitTest (2). All converted; none left.

## RED
1. Compile: `mvn ... -Dtest=BillingOnItemPaymentDaoImplUnitTest` -> "cannot find symbol getNetAmountPaidByItemId" (loader and DAO tests).
2. With a temporary delegating stub: `BillingOnStatusViewModelAssemblerUnreadableCountUnitTest.shouldCountOnlyRowsMatchingRaCode_whenRaCodeFilterApplied` expected 1 but was 2; `BillingONCHeader1DaoIntegrationTest.shouldReturnEachItemOnce_whenSeveralPaymentsAndRaRowsMatch` failed ("some elements were not expected"); the output was cut at 30 lines by my grep, so the other new DAO tests' RED lines were not captured (they exercise the old join / gross sum).

## GREEN
`mvn -B -ntp test -Dtest='BillingONCHeader1DaoIntegrationTest,BillingOnItemPaymentDaoIntegrationTest,BillingOnItemPaymentDaoImplUnitTest,BillingOnClaimLoaderUnitTest,BillingOnStatusViewModelAssemblerUnreadableCountUnitTest,BillingTestNamingArchitectureTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`
-> Tests run: 98, Failures: 0, Errors: 0, Skipped: 0; BUILD SUCCESS. Keep tests found under their names (loader, assembler, header integration tests) and passed. `check-bdd-test-naming.sh` passed.

Extra tests: shouldSubtractRefund_whenBothSumsPresent (unit). Not run: MariaDB DAO run (Task 52).
Concerns: `startOfNextDay` is private static, not instance. Coverage floors not recorded (Task 51).
