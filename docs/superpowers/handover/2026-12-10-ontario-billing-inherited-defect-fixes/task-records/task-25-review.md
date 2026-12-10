# Task 25 review (F1, F2), d61da94a4f

### Spec Compliance
- ✅ Spec compliant. Every brief file has its hunk (BillingONCHeader1 :470-474, SaveService requireThirdPartyBill/requireSettlement and both call sites, DeletionService check right after findForUpdate and before the unconfirmed refusal and Task 24 guard, Action catch on the status-only path, three test files). Check order in the save path matches the brief (null check, third-party check, then settlement check inside the changed-status branch / after the early return).
- Beyond the brief: 6 extra save-service tests and 2 action-level delete-refusal tests (real deletion service, nothing written, reason listed). This meets the controller's "every refusal visible" ask: save refusal goes through existing catch (Action :693), delete refusal through the existing listPayments(errors) catch (:752), status-only refusal now via writeRejectionJson.
- Task 24 fixture edit (BillingPaymentDeletionServiceUnitTest paymentWithHeader, action test header `setPayProgram("PAT")`): legitimate and required. `BillingONCHeader1.payProgram` defaults to "HCP" (BillingONCHeader1.java:110), so a bare `new BillingONCHeader1()` fixture is an OHIP bill and the new guard would refuse it. It only changes fixture identity (third-party bill), not any assertion. The brief itself prescribed the same edit for the save-service helpers.
- Legacy-row risk: `acceptsThirdPartyPayments` (:470-474) refuses only exactly HCP, RMB, WCB and status D. Null, blank, and every other value (PAT, NOT, OCF, ODS, CPP, STD, IFH, lowercase, unknown) pass. Verified the known payProgram vocabulary at BillingOnStatusViewModel.java:48 (HCP WCB RMB NOT PAT OCF ODS CPP STD IFH): only the three Ministry ones are refused, as specified. Settlement guard also lets null/blank/O/P through. No valid third-party flow is refused; the one behaviour change is that an imported bill with payProgram literally "HCP" is now treated as Ministry, which is the intent. Case-sensitivity (e.g. "hcp") would pass; consistent with the existing `isOhipBill`.
- ⚠️ Cannot verify from diff: I did not re-run the suite; the report's RED/GREEN counts are unverified claims. No browser check was added (report says covered by Tasks 43-49).

### Strengths
- Refusals happen before any write (setStatusStrict after the checks), so no rollback reliance; the whole-save refusal test proves no persist.
- Payments window UI only ever posts status S (billingON3rdPayment jsp:73/282), so no live UI flow is broken.
- The deletion refusal is placed first, so refund rows on Ministry bills stay undeletable per F2-1, and the "moved back to third party" path is pinned by a passing test.
- Tests are behaviour-level (real service in the action tests), BDD names with one underscore.

### Issues
#### Critical (Must Fix)
None.
#### Important (Should Fix)
None.
#### Minor (Nice to Have)
- BillingOnPayments2Action.java (status-only catch): uses a fully qualified `io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException` inline, though :667/:693 already use the same style, so it is consistent; an import would be tidier.
- BillingPaymentSaveService requireSettlement: the literal "P" is not a named constant (BillingONCHeader1 has OPEN/SETTLED). Cosmetic.
- The two action delete-refusal tests duplicate ~25 lines of setup; a helper would shorten them.
- BillingPaymentDeletionService Javadoc @throws line is over-long.

### Assessment
**Task quality:** Approved
**Reasoning:** Guards are narrow (only HCP/RMB/WCB/deleted, and only billed/bad-debt/non-settle statuses), legacy null/blank/other payProgram rows still pass, every refusal is shown to the user and tested, and the Task 24 fixture edit is necessary because of the "HCP" default.
