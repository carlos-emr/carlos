### Spec Compliance
- ✅ Spec compliant. JSP :135/:141 drop the padding space (diff hunk, updateINRbilling.jsp); action trims null-safely (InrBillingRecordUpdate2Action.java:174-177), errorCode lines untouched; persistOneBilling uses billing.getId() with the required exception (ViewInrBillingGeneration2Action.java ~:213). All brief tests present.
- Check run: grep shows no remaining caller of search_billing_no_by_appt in src/main outside DAO. requirePost at InrBillingRecordUpdate2Action.java:104 after privilege check :100, so GET/HEAD are refused before any mutation; registered in both lists of MutatorActionGetRejectionContractUnitTest (controller ask satisfied).
- ⚠️ RED for "attach to 501" and the two updated View tests was not clean (report admits a helper ClassCast); controller already confirmed independently for the 501 test per dispatch.
### Strengths
- Fix uses the identity key, removing the wrong-bill race; works within Task 13 transaction; rollback and no-detail-persist asserted.
- persistAssignsBillId shared by stubBillableRow so every batch test now runs on the persisted id.
- Contract-test registration done.
### Issues
#### Critical
None.
#### Important
None.
#### Minor
- ViewInrBillingGeneration2ActionUnitTest.java: import of ReflectionTestUtils sits between mockito and springframework.mock imports (out of alphabetical order); cosmetic.
- UpdateInrBillingJspRegressionTest is a source-text assertion, per brief; acceptable but brittle to attribute reformatting.
- Null-id exception path depends on IDENTITY assignment; persist on a non-flushed generator could differ, but brief mandates it and Billing.id is IDENTITY.
### Assessment
**Task quality:** Approved
**Reasoning:** Minimal, correct changes matching the brief; refusal and null paths tested; Keep items intact and the mutator is registered.
