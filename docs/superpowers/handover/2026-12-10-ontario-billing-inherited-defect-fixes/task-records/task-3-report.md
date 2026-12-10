# Task 3 report (A5)
Implemented refreshPatientAndCheckSendable / isOtherProvince / two LEFT_OUT constants in OhipClaimFileService; updateDemoData converts to RMB only for HCP; both loops leave the claim out (reportClaimLeftOut + print/clear errorPartMsg + continue) before patientCount++. BillingOnDiskService warning suffix updated. Docs 5.5 bullet added.
Tests added: 6 in OhipClaimFileServiceUnitTest (WCB out-of-province, WCB ON, HCP->RMB BC, US-AK, null/empty province parameterized, site file) and 1 in BillingOnDiskServiceGroupDiskUnitTest.
GREEN: mvn test of OhipClaimFileServiceUnitTest (63), OhipClaimFileBonusRegenerationIntegrationTest (2), BillingOnDiskServiceGroupDiskUnitTest (40), BillingOnDiskServiceUnitTest (26): 0 failures. check-bdd-test-naming passed.
RED: not run separately (tests were written after the implementation in this session); the brief's predicted failures were not observed first-hand. One test-side fix: HER length assertion counts the leading \n and trailing \r (81).
Note: the null/blank WCB-with-blank-province case stays WCB (treated as Ontario), per isOtherProvince.

## Fix round 1
Added 3 tests to OhipClaimFileServiceUnitTest: real-run preview row for a left-out WCB claim (covers the !simulation outcome), site-file RMB "not a two-letter province code" row (US-AK), and PAT claim with a BC card keeps PAT (not converted to RMB). No production change.
Command: mvn -B -ntp -q test -Dtest='OhipClaimFileServiceUnitTest,BillingOnDiskServiceGroupDiskUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1
Result: rc=0; OhipClaimFileServiceUnitTest 66 tests, GroupDisk 40 tests, 0 failures. BDD naming lint passed.
