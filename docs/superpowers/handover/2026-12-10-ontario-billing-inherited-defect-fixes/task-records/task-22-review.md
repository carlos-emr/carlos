# Task 22 review: Fee schedule same-date corrections and terminations (#7154 D3)

Commit reviewed: `48f941c385` (diff `a9983f6a80..48f941c385`, 15 files).

### Spec Compliance
- ✅ Spec compliant. Every file the brief lists has its hunk: service, `FeeScheduleAppliedChange`, JSP :239, five bundles, docs bullet, and the three test classes. All 16 tests the brief names are present with the brief's fixtures. The controller's three extra requirements are met:
  - GET/HEAD contract registration: `MutatorActionGetRejectionContractUnitTest` `unconditionalMutators()`, `IN_SCOPE_EXPLICIT_CLASSES` and `instantiateAction`.
  - Posted-date validation: `FeeScheduleSelectedChange.java:72-73`.
  - Trailer block: one `Signed-off-by`, no `-s` duplicate (checked with `git show -s`).
- Deviations, each justified and tested:
  - The preview percentage guard checks both `existing` and `sameDate` (`FeeScheduleImportService.java:181`), where the brief checks `reference`. Tested by `shouldLeaveOutAPercentagePremium_whenOnlyItsSameDateRowIsAPremium`.
  - The DAO test uses `entityManager.flush()`, which is correct for a JPA DAO under global-constraints.
  - The duplicate-id test uses ids 5/9/7 (stronger than the brief's 5/9).
- ⚠️ Cannot verify from diff: no browser check renders the "terminates on" line or the new `invalidChangeRows` alert. The controller should confirm that Task 46 (or the plan's D3 row at plan :2614) covers both.

### Breaking-change check: `parseLine` now parses every line's dates (the named risk)
- **Termination-date forms in a real Ministry master file.** I used the 2026-11 FSM master in the session scratchpad: `/tmp/claude-0/s/964493108428/scratchpad/dl-sob/fsm.txt`. It has 7534 lines, all 75 characters, with CRLF endings that `readLine` strips.
  - Termination column (cols 13-20):
    - `99999999`: 6348 lines
    - `YYYYMM00`: 1154 lines (e.g. `20260400` ×127, `20151000` ×204)
    - ordinary `YYYYMMDD`: 32 lines (e.g. `20120508`, `20130821`)
    - no other form (no blanks, no `00000000`)
  - Effective column: all 7534 lines are ordinary `YYYYMMDD`, so none hits `ohipEffectiveDate`'s `REJECT_ZERO_DAY` (`OhipDateTokens.parse`).
  - The 1186 dated terminations match the brief's count.
  - Each code appears once, and no termination is earlier than its effective date.
- **Each form parses, checked with the real code.**
  - I ran `BillingDates.ohipEffectiveDate` and `OhipScheduleDates.terminationDate` from `target/classes` over all 7534 lines: 0 failures (1186 dated, 6348 open).
  - I ran `FeeScheduleImportService.preview` itself (built 13:28, after the commit) over the whole file, with a stub DAO and N+C+F: `errors=0 changes=6983`.
  - Supporting code: `OhipScheduleDates.terminationDate` maps `99999999` to `9999-12-31` and normalizes day `00` to the 1st (`NORMALIZE_ZERO_DAY_TO_FIRST`). `OhipScheduleDatesUnitTest` pins `20260400` to `2026-04-01`.
- **What one line error does to the rest of the upload.**
  - **Without Force update, the whole preview is blocked.** `ScheduleOfBenefitsUpload2Action.java:120` sets `outcome="exception"` if any validation error exists. The JSP then shows only the generic `sobUpload.errorMessage` banner (`ScheduleOfBenefitsUpload.jsp:172-173`) and hides the whole preview table (`:181`, `outcome == 'success'`). It names no line.
  - **With Force update, only that line is lost, silently.** `:134-135` forwards to the apply action regardless of errors. `applyAll` applies every other line, and `ScheduleOfBenefitsUpdate2Action.java:85` overwrites `validationErrors` with an empty list. The JSP never renders `validationErrors` in any case.
- **Verdict: not a breaking change for real data.**
  - Every termination (and effective) date in the real master parses, so no real file is refused or loses lines.
  - Before this change, a malformed date only failed later, inside `persistBillingCode` (`:303-304`), and then rolled back the whole apply.
  - The new behaviour can only be reached by a malformed file. Its blast radius is reported as a Minor finding below, not Important.
- Limit of this check: it covers one master (2026-11). Older masters I could not inspect. The pre-change apply path already parsed both dates for every applied line with the same parsers, so a form that fails now would already have failed any import that touched it.

### Strengths
- `listedForExistingCode` (`FeeScheduleImportService.java:221-235`) reduces the old five scattered filters to three readable rules. It preserves every Keep test: an unchanged fee under C is left out, and a forced rewrite happens only under F alone.
- `storedTermination` maps NULL to `9999-12-31` (`OPEN_ENDED`), so legacy NULL rows never produce a spurious "termination changed".
- Re-applying is idempotent: `sameDateRow` resolves to the newest id, and the "posted twice" test proves one `persist` across two applies.
- The preview and apply sides use the same same-date and percentage logic (`:243`, `:299-312`), so the preview never proposes something apply would refuse.
- Strong extra tests:
  - the termination later than the stored one;
  - no option chosen;
  - a premium found only on its same-date row (preview and apply);
  - a price change that also carries a termination (inserts and leaves the current row alone);
  - the `applyAll` path;
  - a parameterized test for four malformed posted dates, asserting both `invalidChangeRows` and `verify(never()).applySelected`.
- The new refusal on apply is visible and names its row (JSP :226-234). Output is `<carlos:encode>` and `fmt:message`, with no `<c:out>`. The i18n uses `\u` escapes, and the French apostrophe is safe for MessageFormat.

### Issues
#### Critical (Must Fix)
- None.

#### Important (Should Fix)
- None.

#### Minor (Nice to Have)
1. **A malformed date in the uploaded file blocks the whole preview without naming the line, and under Force update the line is dropped silently.** See `FeeScheduleImportService.java:386-393`, `ScheduleOfBenefitsUpload2Action.java:120,134`, `ScheduleOfBenefitsUpdate2Action.java:85` and `ScheduleOfBenefitsUpload.jsp:172,181`.
   - The mechanism already existed for malformed fees. This task routes a new error class into it: before, a bad termination failed loudly at apply and rolled everything back.
   - It is unreachable with the real 2026-11 master (see above), and the implementer reported it as Concern 1.
   - It still conflicts with "Visible refusals" (name each refused row), and the Force-update drop counts as a silent skip.
   - Fix (follow-up): render `validationErrors` on the upload page by line number, and carry the preview errors through the Force-update forward instead of overwriting them at `ScheduleOfBenefitsUpdate2Action.java:85`. Alternatively, make Force update refuse to apply while preview errors exist.
2. **`shouldReportALineError_whenTheTerminationDateIsNotADate` (`FeeScheduleImportServiceUnitTest.java:485`) asserts only the service-level error.**
   - No test covers a malformed *effective* date in the file. Under `REJECT_ZERO_DAY` that includes `YYYYMM00`, so a future Ministry change to `YYYYMM00` effective dates would block the preview.
   - Consider a case for effective `20260400` that documents this, or decide whether effective dates should also normalize day 00 like terminations.
3. **The row number in the refusal is the position among the posted checked boxes, not the preview table row** (`ScheduleOfBenefitsUpdate2Action.java`, the `i + 1` loop). If the user ticks table rows 3 and 7, the message says rows 1 and 2.
   - This semantics already existed in `validationErrors` and the risk is low (posted dates come from the server's own preview).
   - Separately, `<fmt:param value="${row}"/>` (`ScheduleOfBenefitsUpload.jsp:230`) formats an Integer with grouping, giving "row 1,186" in en when all 1186 terminations are ticked. Passing `${row}` as a String would avoid that.
4. **`shouldReturn405_whenHead` (`ScheduleOfBenefitsUpdate2ActionUnitTest.java:271`) does not assert the `Allow: POST` header.** The GET test does. The contract test covers HEAD otherwise.
5. **Every preview line now runs one more DAO query** (`findByServiceCodeAndDate` in `sameDateRow`, `:243-254`; up to 3× with the B/C options). That is about 7.5k extra queries for a full master. It is acceptable for an admin import; noted only.

### Assessment
**Task quality:** Approved
**Reasoning:** The D3 behaviour, the three controller extras and every brief-named test are implemented correctly with strong refusal-path tests. Every termination and effective date in the real 2026-11 Ministry master parses through the new `parseLine` (0 of 7534 lines fail with the real code), so no real file is newly refused or loses lines. The remaining gaps are pre-existing visibility weaknesses on malformed files, listed as Minor.
