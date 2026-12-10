# Task 26 report (F3 payment deletion audit)

Implemented: `BillingPaymentDeletionService.deletePayment` returns `DeletedPayment(billingNo, demographicNo)` (nested record); `BillingOnPayments2Action.deletePayment` audits after the deletion with `LogAction.addLogSynchronous(loggedInInfo, DELETE, CON_BILLING, billingNo, auditPatientNumber(demo), "paymentId=<n>")`. Refusal/not-found/invalid-id paths return before the audit.

LogAction finding: the `addLogSynchronous(OscarLog)` core swallows persistence failures (logs an error). But the 6-arg overload builds the entry first and `buildEntry` throws `IllegalStateException` when `loggedInInfo` is null (session ended). So the action wraps the audit in `try/catch (RuntimeException)`, logs a warning with the numeric paymentId only (no PHI), and still lists the payments. Pinned by `shouldStillListPayments_whenAuditThrowsAfterDeletion`.

Tests: service `shouldReturnBillAndPatient_whenPaymentDeleted`; action `shouldAuditDeletion_whenPaymentDeleted`, `shouldAuditWithoutPatient_whenBillHasNoPatient`, `shouldNotAudit_whenDeletionRefused`, `shouldNotAudit_whenPaymentNotFound`, `shouldStillListPayments_whenAuditThrowsAfterDeletion`. They use the inherited `logActionMock` from CarlosUnitTestBase (a second mockStatic fails).

RED: `mvn -B -ntp -q test -Dtest='BillingPaymentDeletionServiceUnitTest,BillingOnPayments2ActionUnitTest' ...` with src/main stashed: COMPILATION ERROR, cannot find symbol `DeletedPayment` (BillingPaymentDeletionServiceUnitTest:293,295; BillingOnPayments2ActionUnitTest:933,948,962).
GREEN: same classes plus `BillingOnPayments*UnitTest,MutatorActionGetRejectionContractUnitTest`: Tests run: 366, Failures 0, Errors 0, BUILD SUCCESS (Task 24/25 deletion tests and shouldListPaymentsWithReason_whenDeletionIsRefused included).

Files: BillingPaymentDeletionService.java, BillingOnPayments2Action.java, and the two unit tests.
Concern: none. Audit data is `paymentId=<n>` only, no amounts.
