# Task 14 report (A11, A19)

Commit ee58b0c66d.

Implemented: JSP no longer pads HIN/DOB; InrBillingRecordUpdate2Action trims demo_hin/demo_dob null-safely; ViewInrBillingGeneration2Action.persistOneBilling uses billing.getId() (BillingValidationException "Unable to resolve generated INR billing number" when null) instead of search_billing_no_by_appt.

GET/HEAD: InrBillingRecordUpdate2Action already refused non-POST (BillingRequestGuards.requirePost, after the privilege check; existing test shouldReturn405_whenNotPost). It was NOT registered in MutatorActionGetRejectionContractUnitTest, so I registered it (unconditionalMutators with _admin.billing/w, and IN_SCOPE_EXPLICIT_CLASSES). Passes.

Tests added/updated: the two Update action tests, UpdateInrBillingJspRegressionTest, two new View tests, two updated View tests (persistAssignsBillId helper, also used by stubBillableRow, so every batch test now runs on the persisted id).

RED (main files reverted): trailing-space action test, JSP regression, shouldThrowBillingValidationException_whenThePersistedBillHasNoId, shouldRollBack... (shared stub) failed. The other new/updated View tests errored from a ReflectionTestUtils overload ClassCast in my first helper draft (fixed by assigning to an Object local); they were not a clean RED for the "attach to 501" case, which fails on production code by construction (the lookup returned 400, old code used it).
GREEN: mvn test -Dtest='InrBillingRecordUpdate2ActionUnitTest,UpdateInrBillingJspRegressionTest,ViewInrBillingGeneration2ActionUnitTest,ViewOnInrBillingGeneration2ActionUnitTest,BillingDaoIntegrationTest,MutatorActionGetRejectionContractUnitTest' exit 0. BDD naming lint passes.
Not run: full mvn suite, coverage floors (Task 51).
