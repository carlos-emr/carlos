# Task 41 review (F4, commit 49fe377983)

### Spec Compliance
- ❌ Issues found: the brief's refusal text is written but never reaches the user (see Important 1). Every other brief item is present.
- ✅ 3-arg public constructor `(DxresearchDAO, Icd9Dao, UserPropertyDAO)` replaces the 1-arg one: BillingOnReviewDiagPersister.java:63-69.
- ✅ New checks sit after the missing-demographic, missing-code and non-numeric-demographic checks and before the `Dxresearch` is built: :120-126.
- ✅ Offer logic follows the brief and mirrors `onNext()` in billingON.jsp:153-179: add list split on ",", trimmed per item; match list "code:match" pairs, later pair replaces earlier, no-colon entry ignored; null property treated as "". Code: :173-196.
- ✅ Second check is `icd9Dao.findByCode(dxCodeAdd)`, an exact-match parameterized HQL on `icd9` (Icd9DaoImpl.java:52-85). It is not the OHIP `DiagnosticCodeDao`.
- ✅ Log line is exactly "addToPatientDx refused: code not offered for the registry", with no code and no demographic. The exception text has no PHI.
- ✅ All 8 tests and 2 edits named in the brief are present, and the extra `shouldRefuseRegistryWrite_whenMatchPostedButNoMatchPropertyConfigured` is a good addition.
- ✅ Keep: `BillingValidationException` is thrown before any save; the existing exception types and catch blocks are unchanged; the page prompt logic is untouched.
- ⚠️ Cannot verify from diff: the report's pass counts (19/6/12, 37 total) and that nothing else constructs the persister. I did not re-run the suite. The one-arg constructor was in the diff context only; the report says the only construction site is the unit test.

### Strengths
- Refusal happens before `dxresearchDAO.save`. Every refusal test verifies `never().save` and the exact single log line through `assertRefused()` (test :43-50 of the added helpers).
- The @AfterEach log assertion (no "401", no throwable) still runs, so the log line is proven PHI-free.
- Server check is the same offer logic as the page, so an honest page flow is never refused except in the edge cases below.
- The report is candid about the visibility concern and the trim leniency.

### Issues
#### Critical (Must Fix)
None.

#### Important (Should Fix)
1. **Refusal reason is not shown to the user (visible but not actionable).** BillingOnReviewDiagPersister.java:121-125 throws a specific message. The global mapping renders billingValidationError.jsp, which prints only `PublicExceptionDetails.message()` (PublicExceptionDetails.java:17-18, 36), the fixed text "Billing information could not be validated. Reload the chart ...". The page's own bullet list (billingValidationError.jsp:88-95) names a reloaded chart, browser auto-fill and a date format, and never mentions the disease registry or the diagnosis code.
   - A user who chose OK on "Add ... to patient's disease registry?" for a code the clinic lists in `code_to_add_patientDx` but that is absent from `icd9` (ICD-10, an OHIP-only code, a typo in the property) gets a "Bill submission rejected" page that points to chart reload and auto-fill. They can retry indefinitely with the same result.
   - That meets "not silent" (a rejection page appears, nothing is saved, and the ERROR log has the reason) but not "the user can tell what went wrong and what to do". The user rule is binding.
   - The brief's Keep ("existing exception contract stays") does not forbid a distinct public reason. PublicExceptionDetails exists to withhold clinical values, and this message carries none.
   - Fix options, any one of which keeps the contract:
     a. a small `BillingValidationException` subtype or reason enum (as `BillingFileWriteException.reason().publicMessage()` already does) mapped to a fixed public sentence such as "The diagnostic code was not added to the disease registry because it is not an offered ICD-9 code. Go back and answer No to the registry prompt, or ask your administrator to correct the registry code lists. No bill was saved.";
     b. the same fixed sentence added to the JSP bullets.
   - Add a test that the page or `PublicExceptionDetails` shows it. Plan-mandated defect in the sense that the brief fixes the message text but not how it is shown; the controller should rule on the scope.
   - Pre-existing validation exceptions share the same gap, but this task adds a refusal that can fire on a normal, correctly-clicked flow (a code offered by the clinic but not in `icd9`), so it is now user-reachable.

#### Minor (Nice to Have)
1. BillingOnReviewDiagPersister.java:180-186: a match entry like "401:" yields one split part and is ignored, so the server falls back to the add-list check. The page treats `codeMatch === ""` (not null) as offered and posts an empty match. Result: the page prompts, the user says OK, and the server may refuse. Rare misconfiguration, now refused visibly, but it is a page/server drift worth a note or a test.
2. Server trims per item while the page does not; the report records this. A "401 : 4011" entry is accepted by the server but never prompted by the page. Harmless leniency.
3. Missing test for the "later pair wins" rule the brief specifies (e.g. "401:4011,401:4012"). `shouldSaveConfiguredMatch` covers only the no-colon-ignored rule.
4. BillingOnReviewDiagPersister.java:24-26: import order (`HashMap`, `Map`, `Date`) is not alphabetical; the unit test's constructor line (`getDeclaredConstructor(...)`) exceeds the neighbouring line length.
5. No test exercises the refusal through the Struts mapping or the JSP (so Important 1 has no safety net). One mapping or page test would pin it once fixed.

### Assessment
**Task quality:** Needs fixes
**Reasoning:** The check and tests are correct, PHI-free and complete against the brief, but the user cannot see why the registry write was refused, because the global error page shows only generic validation text pointing at unrelated causes. That falls short of the user's visible-refusal rule.
