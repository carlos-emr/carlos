# Task 34 report (C10)
Implemented VisitReportData.toVisitCounts (both getters use it) and the null-facility clause in count_larrykain_other. Task 29 changes kept. createHeader(int,String,String,Date) existed as the brief assumed.
RED: unit test: compile error "cannot find symbol toVisitCounts" (log /tmp/claude-0/s/964493108428/scratchpad/red.log). Integration: shouldCountClaimWithNullFacility_whenCountingOtherVisits "expected: 1L but was: 0L".
GREEN: mvn test -Dtest='VisitReportDataUnitTest,BillingONCHeader1DaoIntegrationTest': Tests run: 68, Failures 0, Errors 0, Skipped 0, BUILD SUCCESS. Keep tests in that class (shouldReturnCount_ofOtherVisitBillings, findByMagic visit-location test) pass. BDD naming lint passes.

## Fix round 1
Added four getter tests to VisitReportDataUnitTest (now extends CarlosUnitTestBase; isNewONbilling set true/false and restored): creator and provider counts, each with the new-billing DAO and the legacy BillingDao, rows include null and blank visit types.
RED (getters temporarily returned new String[6]): "Tests run: 6, Failures: 4" (all four new tests failed). Source restored.
GREEN: mvn test -Dtest='VisitReportDataUnitTest,BillingONCHeader1DaoIntegrationTest': Tests run: 72, Failures 0, Errors 0, Skipped 0, BUILD SUCCESS. BDD lint passes.
