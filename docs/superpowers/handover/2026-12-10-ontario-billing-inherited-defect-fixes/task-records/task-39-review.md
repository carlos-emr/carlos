# Task 39 review: D6, service code edit targets the chosen fee row

Reviewed: 790efd3005..9cabdd3a7f (one commit, 9cabdd3a7f), HEAD verified `9cabdd3a7f802066bf359854a147d903d88e5d8e`.
Method: read the review package diff once, then for named risks read `ServiceCodePersister.java:270-520`, `AddEditServiceCodeViewModelAssembler.java:60-241`, `addEditServiceCode.jsp:60-160,185-271`, `BillingServiceDaoImpl.findByServiceCode` (:141-148, ordering), the commit message and the test-class tags. No tests re-run; no files changed.

### Spec Compliance
- ✅ Spec compliant. Every Step 3 item has its hunk:
  - `findSubmittedBillingService`: a posted id returns the row only when it exists and the code matches (`ServiceCodePersister.java:370`). Without an id it returns a row only when the code has exactly one (`:373`). The refusal text is unchanged (`:330`).
  - `handleAddSubmit`: the same-date check runs before the perc-limit persist (`:405-417`, persist after). The list is typed and the raw `@SuppressWarnings` is gone. The refusal returns `{issueDate: existingId}` (`:415-416`).
  - `populatePropFromRequest`: `displaystyle` is set to the part before the first "," unless the value is null or starts with "-1" (`:489-494`).
  - Assembler: `handleSingleEdit` adds the code-match check (`AddEditServiceCodeViewModelAssembler.java:184-185`), lists every row (`:186-190`) and fills `prop` from the chosen row. `applyMutationResult` reloads styles (`:131`).
  - JSP: the selector now renders when `fn:length(addEditModel.codes) > 0` (`addEditServiceCode.jsp:208`).
- ✅ Every brief-named test exists under its exact name, with the brief's assertions. The duplicate-date test was updated with id 7 and date 2026-05-01 (`ServiceCodePersisterUnitTest.java:300-318`). Keep F9 holds: `AddEditServiceCode2Action` is not in the diff.
- ✅ The commit matches the controller's ruling: one commit, the five brief files, subject `#7154 D6`, the exact three-line trailer block and no `-s`. No model name appears outside the trailer.
- ✅ The controller's two extra requests were done: the round-trip test `shouldSaveSameDateRow_whenSavingAfterSameDateAddRefusal` (`AddEditServiceCodeViewModelAssemblerUnitTest.java:215`) and the refusal-visibility test `shouldShowNotUpdatedError_whenPersisterRefusesEdit` (`:258`). Both have gaps, listed under Important.
- ⚠️ Cannot verify from the diff:
  - The RED/GREEN output and the Step 4 run are the implementer's claims. The RED output lists the expected failure set and the GREEN counts (26 + 9 + 6 + 8 + 301) are plausible.
  - The controller should confirm in Task 51 that the moved `scadList != null` false branch (`ServiceCodePersister.java:406`, never null from the DAO) does not need a branch-outcome floor.

### Strengths
- The id check closes both halves of D6: a stale or crafted id is refused, and the "first row" guess is gone.
- No refusal writes anything. The refusal tests use `verifyNoInteractions(percLimitDao)` and `never().merge`.
- `handleSingleEdit` now lists every row and selects the chosen one through `prop.billingservice_date`, so the posted id is the chosen row's id. `findByServiceCode` orders by `billingserviceDate desc` (`BillingServiceDaoImpl.java:142`), which the order assertion relies on.
- The round-trip test uses the real persister with the real assembler, and checks that the newest row (43) is untouched and that `merge` is called once, on row 42 only. That is behaviour, not a mock echo.
- The comments explain why (the old fallback, the style loss) without narrating the code. No new message text, no i18n key, no SQL or privilege change. No new logging.

### Issues

#### Critical (Must Fix)
None.

#### Important (Should Fix)
1. **The same-date round trip silently drops the min/max the user typed.** `ServiceCodePersister.java:412`, with `upsertPercLimit` `:437-457`.
   - The same-date refusal builds its `prop` with `populatePropFromBillingService(prop, bs, serviceCode)`, which never sets `min` or `max`. The JSP fills the min/max inputs from `prop['min']`/`prop['max']` (`addEditServiceCode.jsp:246-247`), so on the refusal page they render blank.
   - Before this fix the refused add had already persisted the perc-limit row. That was the defect, but the user's values were stored. Now nothing stores them, and the page loses them with no message.
   - The next Save posts blank min/max, `hasPercWithLimits` is false, and the user is told "A003A is updated." The limits they entered are gone.
   - Re-typing them does not always help either. When the code has perc limits but none for this date, `upsertPercLimit` finds no row (`:453`) and saves nothing, again under "is updated". That branch is pre-existing, but this task's change now routes refused-add limits through it.
   - The controller's round-trip test passes `percentage ""`, `min ""` and `max ""` (`AddEditServiceCodeViewModelAssemblerUnitTest.java:228-230`), so it does not reach this path.
   - Fix: in the same-date refusal, also `setIfPresent(prop, "min", request.min())` and `setIfPresent(prop, "max", request.max())`. Extend the round-trip test with a percentage and min/max: assert they reach the page and the next Save stores them for the same-date row's date, or that a refusal is shown when it cannot. Then decide whether `upsertPercLimit`'s "limits exist but none for this date" case should persist a row or refuse visibly.
2. **A refused row choice in `handleSingleEdit` is not shown as a refusal.** `AddEditServiceCodeViewModelAssembler.java:184-203`, with State defaults `:233-237`.
   - When the chosen row belongs to another code, the method falls through. The page shows the initial info prompt ("Type in a service code and search first…"), with an empty code box and no selector. Nothing says the chosen entry was refused or why.
   - This is reachable without crafting a request: search A001A, change the code box to another code, then change "Edit Entry". `fetchBillService` (`addEditServiceCode.jsp:154-158`) posts `single<id>` with the typed code.
   - The user's rule is "refusals visible to the user", and the controller asked that every refusal be visible. The implementer's claim "No silent no-op path exists" covers only the persister's refusals.
   - `shouldRenderNoRow_whenChosenRowBelongsToAnotherCode` (`AddEditServiceCodeViewModelAssemblerUnitTest.java:170`) asserts the empty render but not a message. The brief asked for "render no row" without saying silently, so this is partly plan-shaped.
   - Fix: on a code mismatch (and on the pre-existing missing-row case), set `alert` to "error" or "warning" and set a hard-coded English constant naming the code, for example "The chosen entry is not a <code> entry. Search the service code again." Encode the code with `SafeEncode.forHtml`; the page is all hard-coded English, so no bundle key is needed. Assert the alert and message in the test.

#### Minor (Nice to Have)
1. **Ruling on the implementer's concern: acceptable, not a defect.** `ServiceCodePersister.java:326-331`.
   - After an edit refusal the result has no `codes`, so a code with several rows is refused again on every Save until the user presses Search. The refusal is visible each time, and nothing is written.
   - Rendering a selector on the refusal page would be worse. When the posted row was deleted, or belonged to another code, its date matches no option, so the browser would preselect the newest row and the next Save would overwrite it. That is D6 again, silently.
   - The remaining weakness is the wording. "Try edit it again" invites a retry that cannot succeed without a Search. The brief forbids new message text, so record this as a follow-up (for example "…Search the service code and choose the entry again").
2. **A narrow race can still save over the wrong row.** `ServiceCodePersister.java:373`.
   - A code has two rows and the chosen row is deleted concurrently. The refusal is shown; the user presses Save again with no id. The code now has one row, so the posted values (including the deleted row's issue date) are saved over the other row.
   - This is rare and brief-mandated (the one-row no-id fallback). Recording it for the whole-branch review.
3. **The edit refusal still drops other posted fields.** `ServiceCodePersister.java:482-495`.
   - `populatePropFromRequest` gains `displaystyle` but still omits `termination_date`, `min` and `max`. After an edit refusal the termination date falls back to `terminationDateOrDefault` and the limits are blank, so a retried Save on a one-row code resets a set termination date.
   - This is pre-existing and the same class as the style loss D6 fixes. Fix it alongside Important #1 (`setIfPresent` for the three fields), or file a follow-up.
4. **Missing negative test: no id and a code with zero rows is refused.** `ServiceCodePersisterUnitTest.java:368` area.
   - The `size() == 1` rule refuses an empty list as well as a list of several rows, but only the several-rows case is tested.
5. **Dead null guard.** `ServiceCodePersister.java:406`.
   - `scadList != null` is dead (`getResultList` never returns null), and its false outcome is not driven. Either drop the guard now that the list is typed, or confirm Task 51's floor does not count it. The implementer flagged this.
6. **The page contract test depends on the working directory.** `AddEditServiceCodeViewModelAssemblerUnitTest.java:137` (`JSP` path) and `:202`.
   - It reads the JSP through the relative path `src/main/...` and checks substrings. This works under Surefire's basedir and is brief-mandated. No browser check was added; the report says it is deferred to Tasks 43-49. The controller should make sure one of those scripts covers the one-row selector and style retention after a message.

Checks that came back clean:
- `request.serviceCode()` is non-null at `:370` (guarded at `:314`).
- `serviceCode` is non-null at the assembler `:185` (early return at `:171`).
- `existing.getId()` is a DB-loaded id at `:416`.
- `displaystyle` is only compared in the JSP, never output (`addEditServiceCode.jsp:229`).
- The class tags `unit` and `billing` are present on both test classes (`:66-67`, `:63-64`).
- The new test names have exactly one underscore.
- A lower-case code posted directly is now refused by the exact `equals` at `:370`. The page's own JavaScript requires upper case (`addEditServiceCode.jsp:83-86`), so this is acceptable and visible.

### Assessment
**Spec compliance:** ✅ Spec compliant.
**Task quality:** Needs fixes.
**Reasoning:** The core D6 fix is correct and well tested. Two gaps break the user's rules: the same-date round trip the controller asked about silently loses the user's min/max, and a refused row choice in the single-edit render shows only the generic start prompt instead of a visible refusal.
