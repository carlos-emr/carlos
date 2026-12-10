# Task 41 report (F4)

Implemented: BillingOnReviewDiagPersister takes (DxresearchDAO, Icd9Dao, UserPropertyDAO); after the existing missing-input checks, requires the code to be offered (isOfferedRegistryCode) and present in icd9 (Icd9Dao.findByCode), else logs "addToPatientDx refused: code not offered for the registry" and throws BillingValidationException (no save).

Offer parse follows billingON.jsp onNext(): clinic-level UserPropertyDAO.getProp(String) (same as BillingOnFormViewModelAssembler), add list split on ",", match list "code:match" pairs split on ":" using parts[1], later pair wins, no-colon entry offers nothing. Deviation: items are trimmed per item (brief's test); the page trims only the whole value, so server is slightly more lenient.

Construction sites: only the unit test (`new BillingOnReviewDiagPersister(`); no XML bean; other tests mock it. Constructor public.

RED: 1st run failed to compile (no 3-arg ctor). After adding ctor only (checkstyle skipped): Tests run 19, Failures 5 - the five shouldRefuseRegistryWrite_* tests (assertRefused: no exception, row saved).
GREEN: BillingOnReviewDiagPersisterUnitTest (19), ViewBillingOnReview2ActionUnitTest (6), BillingOnReviewViewModelAssemblerUnitTest (12): 37 run, 0 failures, BUILD SUCCESS. Keep tests all present by name. check-bdd-test-naming passed.
Extra test beyond brief: shouldRefuseRegistryWrite_whenMatchPostedButNoMatchPropertyConfigured.

Visibility: BillingValidationException -> struts-billing.xml global exception mapping -> billingValidationError.jsp (HTTP page, not a bare 500). persistIfRequested runs before the assembler, so no review page / bill save follows. CONCERN: the JSP shows only PublicExceptionDetails' fixed text ("Billing information could not be validated. Reload the chart ..."), not the specific refusal wording; the refusal is visible but generic (existing design for all BillingValidationExceptions).
Files: BillingOnReviewDiagPersister.java, BillingOnReviewDiagPersisterUnitTest.java. Only these were staged.

## Fix round 1
Important: BillingValidationException gained enum PublicReason (REGISTRY_CODE_NOT_OFFERED, fixed sentence, no code/patient) and publicReason() (named so it does not clash with BillingCorrectionRefusedException.reason()). PublicExceptionDetails.message()/forView() return/keep it; billingValidationError.jsp already prints the message under "Details", so no JSP/bundle change (page text is hard-coded English). Other validation exceptions unchanged (generic text). Persister throws the reason.
Minor 1: split(":", -1); a "401:" entry offers 401 with empty match, saved as itself, as the page does. Also import order fixed; added later-pair-wins test.
Tests added: PublicExceptionDetailsUnitTest (2), persister tests (empty match offered, empty match other code refused, later pair wins, reason asserted), BillingValidationErrorJspIntegrationTest (2, real JSP render).
RED: new tests failed to compile (PublicReason absent) with main changes stashed. GREEN: persister 22, ViewBillingOnReview2Action 6, assembler 12, PublicExceptionDetails 17, BillingValidationException 5, interceptor 9, error-page navigation 6, StrutsBillingConfig 4, Pg2Save 6, JSP render 2: 0 failures. check-bdd-test-naming and check-encoder-null-safety pass. No bundles/JSP touched. No background processes left.
