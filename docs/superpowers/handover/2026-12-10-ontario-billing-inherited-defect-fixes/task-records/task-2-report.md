# Task 2 report (A20)
Implemented: filedInAnotherBatch, reportClaimLeftOut (+LEFT_OUT_* constants; no-items text unchanged), loop skip with visible report, finalization refusal in updateHeader1BilledBatchId, docs bullet rewritten.
Tests added (OhipClaimFileServiceUnitTest): the 4 from the brief plus shouldRegenerateClaim_whenHeaderIdIsNull and shouldFinalizeBilledClaim_whenItsHeaderIdIsZeroOrAlreadyThisBatch (null/0/same-batch branches).
RED: mvn -B -ntp -q test -Dtest=OhipClaimFileServiceUnitTest ... -> 56 run, 2 failures: shouldLeaveOutClaimFiledInLaterBatch (12345679 written) and shouldRefuseFinalization_whenBilledClaimBelongsToAnotherBatch (no refusal); other new tests passed as predicted.
GREEN: same plus OhipClaimFileBonusRegenerationIntegrationTest, BillingOnDiskServiceUnitTest, BillingOnDiskServiceGroupDiskUnitTest -> exit 0, 0 failures, 0 skipped (OhipClaimFileServiceUnitTest 56, bonus integration 2). BDD naming lint passes.
Files: OhipClaimFileService.java, OhipClaimFileServiceUnitTest.java, docs/billing-ontario-module.md.
Self-review: createSiteBillingFileStr untouched; filter off when propBillingNo null (bid "0" tests). No browser check needed (report text only).
Concerns: none.
