# Task 16 report: bill creator is always the session provider (F7)

Status: DONE_WITH_CONCERNS (the concerns are minor; see the end)

HEAD before: 0d079239c6
Commits:
- 6d319d5f11 fix(billing): record the session provider as bill creator (#7154 F7)
- 69cc71ff6e fix(billing): take develop's group report call shape for the F7 port (#7154 F7)

## What was implemented

Six write paths now take the creator from `LoggedInInfo.getLoggedInProviderNo()` and never from a request parameter:

| Path | Before | After |
|---|---|---|
| `ViewInrBillingGeneration2Action.execute` | `String creator = request.getParameter("curUser");` | `String creator = loggedInInfo.getLoggedInProviderNo();` (3e7603b37c hunk, verbatim) |
| `ViewOnInrBillingGeneration2Action.execute` | same | same (3e7603b37c hunk, verbatim) |
| `OhipReportGenerationService.generateReport` / `generateReportLocked` | `curUser` request param | `loggedInInfo` parameter; `creator` read before `int batchOrdinal = 1;` |
| `FluBillingAdd2Action.execute` | `b.setCreator(request.getParameter("doccreator"))` | `b.setCreator(loggedInInfo.getLoggedInProviderNo())` (loggedInInfo is null-checked above) |
| `InrBillingCreate2Action.execute` | `Command(..., request.getParameter("doccreator"), ...)` | `Command(..., loggedInInfo.getLoggedInProviderNo(), ...)` |
| `BatchBill2Action.add` | `creatorParam` + trim (2 lines) | `String creatorProviderNo = LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo();`, in place, after the privilege check |

- **Where the INR creator ended up (dispatch note).** After Task 13, each INR action still reads the creator in its own `execute()`, just before `batches.generate(...)`, and passes it into the bill-writing lambda. The change is the one-line develop hunk in each action, at that line. `InrBatchBillingService` is untouched.
- **New signature:** `public java.util.List<FailedProvider> generateReport(LoggedInInfo loggedInInfo, HttpServletRequest request, Mode mode)`. Callers: `ViewGenReport2Action` uses fa24c35117's one-line hunk. `ViewGenGroupReport2Action` uses develop's end-state text (see the forward-merge notes).
- **Hidden inputs kept.** The hidden `curUser` / `doccreator` / `creator` inputs in the JSPs are untouched. `doBatchBill`'s session `user` is left alone, as the brief says.
- **No other reads left.** No `getParameter("curUser"|"doccreator"|"creator")` remains under `billings/ca/on` or `billing/CA`.

## Forward-merge notes (develop)
- **`OhipReportGenerationService.java`, its DI unit test and `ReportActionDependencyInjectionUnitTest`.** On this branch these three files were unchanged since 998bbf0d52, so I applied `git diff 998bbf0d52 origin/develop -- <file>` to each. They are now byte-identical to origin/develop (`git diff origin/develop HEAD -- <file>` is empty). `ViewGenReport2Action` is identical to develop too.
- **Two develop quirks came across with the DI test.** It has a duplicate (legal) `import ...LoggedInInfo;`. One call (the "skips in-use filenames" test, ~:407) passes `new LoggedInInfo()` instead of the `loggedInInfo` mock. The brief said all 15 calls take `loggedInInfo`. I kept develop's text so the forward merge has no conflict there. The test does not assert the creator, so nothing is lost.
- **`ViewGenGroupReport2Action`.** fa24c35117's one-line hunk conflicted with develop, which later rewrote the same statement: `var skipped`, fully qualified `java.util.List`/`Stream`, and the two now-unused imports removed. I had committed the one-line hunk first (6d319d5f11), and `git merge-tree HEAD origin/develop` showed a conflict there. The second commit, 69cc71ff6e, takes develop's text for that file instead. It is behaviour-neutral and the file is now identical to develop.
  - I made this a second commit, not a rewrite, because amending is not allowed. Squash at merge time if one commit per task matters.
- **INR unit tests.** `ViewInrBillingGeneration2ActionUnitTest` and `ViewOnInrBillingGeneration2ActionUnitTest` still conflict in `setUp` on a trial merge into develop. That conflict was already there at HEAD~2 (0d079239c6) and comes from Task 13's `transactions` / `FormSubmissionGuard` lines. My `getLoggedInProviderNo` stub sits exactly where develop has it, so the remaining conflict is only Task 13's lines against nothing; keep both sides.
- The INR action files merge cleanly.

## Tests

Changed or added (all `@Tag("unit")` + `@Tag("billing")`, BDD names):
- **INR action tests (#3080 port):** `setUp` stubs `getLoggedInProviderNo()` → "999998". `shouldPersistBillingAndDetail_perInrBillingParam` and `shouldPersistClaim_perInrBillingParam` now post `curUser=spoofed` and expect creator "999998".
- **OHIP DI test (#3933 port):**
  - A `LoggedInInfo` mock returns "999998", and all 15 calls take it (one uses `new LoggedInInfo()`, as noted above).
  - `shouldRequestFreshExtractInstance_perProviderInBatch` posts `curUser=spoofed` and captures both `BillActivity` rows (`times(2)`). Their creators are `containsOnly("999998")`.
- **`ReportActionDependencyInjectionUnitTest`:** the :237 and :252-253 calls take `loggedInInfo`.
- **`FluBillingAdd2ActionUnitTest`:**
  - `shouldRecordTheSessionProviderAsCreator_whenDoccreatorIsPosted` (per the brief).
  - Extra: `shouldRecordTheSessionProviderAsCreator_whenDoccreatorIsAbsent`. The defect was that a post without the field stored null.
- **`InrBillingCreate2ActionUnitTest`:**
  - `shouldRecordTheSessionProviderAsCreator_whenDoccreatorIsPosted` (per the brief).
  - Extra: `shouldRecordTheSessionProviderAsCreator_whenDoccreatorIsAbsent`.
- **`BatchBill2ActionUnitTest`:**
  - `shouldRecordTheSessionProviderAsCreator_whenAddIgnoresThePostedCreator` (per the brief: new row, `persist`, returns `saved`).
  - Extra: `shouldRecordTheSessionProviderAsCreator_whenAddUpdatesAnExistingRow`. The existing row is `merge`d (never `persist`ed), and its creator "111111" becomes "999998" despite `creator=spoofed`.
- **No browser check.** The change does not show on any page; the hidden inputs are unchanged.

### RED
Command (the brief's Step 2):
`mvn -B -ntp -q test -Dtest='ViewInrBillingGeneration2ActionUnitTest,ViewOnInrBillingGeneration2ActionUnitTest,OhipReportGenerationServiceDependencyInjectionUnitTest,ReportActionDependencyInjectionUnitTest,FluBillingAdd2ActionUnitTest,InrBillingCreate2ActionUnitTest,BatchBill2ActionUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`

1. **First run, all test changes and no main changes.** It failed test compilation, as the brief predicted:
   ```
   OhipReportGenerationServiceDependencyInjectionUnitTest.java:[136,41] method generateReport in class ...OhipReportGenerationService cannot be applied to given types;
     required: HttpServletRequest,...Mode
     found:    LoggedInInfo,MockHttpServletRequest,...Mode
   ... (15 call sites, plus ReportActionDependencyInjectionUnitTest :237, :252, :253)
   ```
   There was also one cascading `cannot find symbol isEmpty()` at :348, an inference failure in the `submit` lambda around the unresolved call.
2. **Second run, after only the `generateReport` signature port and its two callers.** The compile error hid the behavioural failures, and this run exposes them: the OHIP and report tests passed, and exactly the 8 creator assertions failed:
   ```
   ViewInrBillingGeneration2ActionUnitTest.shouldPersistBillingAndDetail_perInrBillingParam   expected "999998" but was "spoofed"
   ViewOnInrBillingGeneration2ActionUnitTest.shouldPersistClaim_perInrBillingParam            expected "999998" but was "spoofed"
   FluBillingAdd2ActionUnitTest.shouldRecordTheSessionProviderAsCreator_whenDoccreatorIsPosted expected "999998" but was "spoofed"
   FluBillingAdd2ActionUnitTest.shouldRecordTheSessionProviderAsCreator_whenDoccreatorIsAbsent expected "999998" but was null
   InrBillingCreate2ActionUnitTest.shouldRecordTheSessionProviderAsCreator_whenDoccreatorIsPosted expected "999998" but was "spoofed"
   InrBillingCreate2ActionUnitTest.shouldRecordTheSessionProviderAsCreator_whenDoccreatorIsAbsent expected "999998" but was null
   BatchBill2ActionUnitTest.shouldRecordTheSessionProviderAsCreator_whenAddIgnoresThePostedCreator expected "999998" but was "spoofed"
   BatchBill2ActionUnitTest.shouldRecordTheSessionProviderAsCreator_whenAddUpdatesAnExistingRow   expected "999998" but was "spoofed"
   ```
   These are the defects: a spoofed value is stored, and an absent field stores null.

### GREEN (Step 4 command, the Step 2 classes plus the Keep tests)
`mvn -B -ntp -q test -Dtest='ViewInrBillingGeneration2ActionUnitTest,ViewOnInrBillingGeneration2ActionUnitTest,OhipReportGenerationServiceDependencyInjectionUnitTest,ReportActionDependencyInjectionUnitTest,FluBillingAdd2ActionUnitTest,InrBillingCreate2ActionUnitTest,BatchBill2ActionUnitTest,BatchBillingSubmissionTransactionIntegrationTest,BillingInrCreationServiceUnitTest,MutatorActionGetRejectionContractUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`

Exit 0, run after both commits' changes. From the surefire reports:
- ViewInrBillingGeneration2ActionUnitTest 22/0 fail
- ViewOnInrBillingGeneration2ActionUnitTest 22/0
- OhipReportGenerationServiceDependencyInjectionUnitTest 17/0
- ReportActionDependencyInjectionUnitTest 17/0
- FluBillingAdd2ActionUnitTest 6/0
- InrBillingCreate2ActionUnitTest 8/0
- BatchBill2ActionUnitTest 19/0 (includes Task 15 and #7166 tests)
- BatchBillingSubmissionTransactionIntegrationTest 3/0
- MutatorActionGetRejectionContractUnitTest 294/0
- 0 skipped anywhere.

`bash scripts/lint/check-bdd-test-naming.sh`: "BDD test naming check passed. Scanned 611 files."

## Files changed
src/main/java/io/github/carlos_emr/carlos/billings/ca/on/:
- service/OhipReportGenerationService.java
- web/ViewInrBillingGeneration2Action.java, web/ViewOnInrBillingGeneration2Action.java
- web/ViewGenReport2Action.java, web/ViewGenGroupReport2Action.java
- web/FluBillingAdd2Action.java, web/InrBillingCreate2Action.java, web/BatchBill2Action.java

src/test/java/io/github/carlos_emr/carlos/billings/ca/on/:
- service/OhipReportGenerationServiceDependencyInjectionUnitTest.java
- web/ReportActionDependencyInjectionUnitTest.java
- web/ViewInrBillingGeneration2ActionUnitTest.java, web/ViewOnInrBillingGeneration2ActionUnitTest.java
- web/FluBillingAdd2ActionUnitTest.java, web/InrBillingCreate2ActionUnitTest.java, web/BatchBill2ActionUnitTest.java

## Self-review
- Every path in the brief is changed; the privilege checks, POST gates and hidden inputs are unchanged.
- Coverage: every changed executable line runs in a test.
  - INR lines: the persist tests.
  - OHIP service: `shouldRequestFreshExtractInstance_perProviderInBatch` and others.
  - Callers: the `ReportActionDependencyInjectionUnitTest` solo and group tests.
  - Flu, INR create and batch add (both branches): the new tests.
- No PHI and no new logging. No new catch blocks, SQL, JSP or i18n.
- The `BatchBill2Action.add` creator no longer defaults to `""` when absent. It is now the session provider, never null, because the privilege check above requires a session.

## Concerns
1. **Missing Keep test.** `BillingInrCreationServiceUnitTest`, listed as a Keep test, exists neither on this branch nor on origin/develop. Surefire ran nothing for it (`failIfNoSpecifiedTests=false`). `BillingInrCreationService` itself is unchanged, and the action test captures the `Command` passed to it.
2. **Two commits for this task** (69cc71ff6e is the forward-merge alignment of `ViewGenGroupReport2Action`). The controller may want them squashed at merge.
3. **One deviation from the brief's wording, kept for a clean forward merge:** one DI-test call uses develop's `new LoggedInInfo()` instead of the `loggedInInfo` mock.
4. **INR unit test conflict on forward merge into develop.** It predates this task (Task 13's `setUp` lines) and is trivially resolved by keeping both sides.
