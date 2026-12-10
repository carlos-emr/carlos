# Task 25 report (F1, F2)

Implemented: `BillingONCHeader1.acceptsThirdPartyPayments()`; `BillingPaymentSaveService` requireThirdPartyBill/requireSettlement in saveThirdPartyPayment and updateStatusOnly; deletion refusal first in `BillingPaymentDeletionService.deletePayment` (after header fetch, before unconfirmed refusal and Task 24 guard); action catches BillingValidationException on the status-only path and returns the rejection JSON (logs only the exception message).

Tests added: 15 in BillingPaymentSaveServiceUnitTest (brief's list plus status-only billed/non-settle/open-settle/no-op and blank-status settle), 3 in BillingPaymentDeletionServiceUnitTest, 3 in BillingOnPayments2ActionUnitTest (status-only JSON refusal; delete refusal listed with "Error" reason for HCP and for deleted bill, real deletion service, nothing written). Helpers set payProgram PAT (also Task 24's action test header).

RED: `mvn ... -Dtest='BillingPaymentSaveServiceUnitTest,BillingPaymentDeletionServiceUnitTest,BillingOnPayments2ActionUnitTest'` -> Tests run 90, Failures 14, Errors 1. Save-service refusal tests, deletion refusal tests and the two action delete tests failed (nothing refused); shouldWriteRejectionJson_whenStatusOnlySettleRefused errored with BillingValidationException escaping savePayment. Expected.
GREEN: same classes plus BillingCorrectionSettlementUnitTest, BillingPaymentDeletionServiceIntegrationTest, MutatorActionGetRejectionContractUnitTest, BillingONCHeader1* -> all pass. bdd naming lint passes.

Concerns: none. Browser check not added (covered by Tasks 43-49 scripts if wanted).
