# Task 16 review: bill creator is always the session provider (F7)

Range reviewed: 0d079239c6..69cc71ff6e (6d319d5f11, 69cc71ff6e). Read-only; no tests re-run (the report's RED/GREEN evidence is complete enough, apart from the one gap noted under Minor).

### Spec Compliance
- ✅ Spec compliant. Every file the brief names has its hunk:
  - `ViewInrBillingGeneration2Action.java:127` and `ViewOnInrBillingGeneration2Action.java:123`: `String creator = loggedInInfo.getLoggedInProviderNo();`. This is the same one-line hunk as `git show 3e7603b37c`. The value still reaches `billing.setCreator(creator)` (:209) and `header.withCreator(creator)` (:188). `InrBatchBillingService` reads no creator parameter; grep finds only the token, `xml_appointment_date` and `getParameterNames`.
  - `OhipReportGenerationService.java`: Javadoc, signature, `generateReportLocked`, `creator` before `batchOrdinal`, `curUser` removed, `creator` passed to `persistBillActivity`. `git diff origin/develop HEAD -- <file>` is empty, so the file is byte-identical to develop.
  - `ViewGenReport2Action.java:79` is identical to develop. `ViewGenGroupReport2Action.java:97-98` is identical to develop (see the second-commit check below).
  - `FluBillingAdd2Action.java:215`: `loggedInInfo` is null-checked at :104.
  - `InrBillingCreate2Action.java:105` and `BatchBill2Action.java:376` (`add`): the creator is read after `hasPrivilege`. A null `LoggedInInfo` makes `hasPrivilege` return false: `SecurityInfoManagerImpl.resolveIdentity:161` `requireNonNull` is caught at :153 and returns false. So the `SecurityException` is thrown before the dereference and no NPE path exists.
  - The tests the brief names are all present, plus three extra "absent field" / "existing row" tests.
- ✅ **No creator source in the six paths can still come from the request.**
  - `grep -rnE 'getParameter\("(curUser|doccreator|creator)"\)'` over `billings/` and `billing/` finds only a commented-out line in `billings/MSP/DocumentTeleplanReportUploadServlet.java:96`, which is outside scope.
  - `BatchBill2Action.java:421` (the update branch) also sets `creatorProviderNo`.
  - `BillingInrCreationService.java:62` caps `command.creator()`, which now comes from the session.
  - `doBatchBill`'s `curUser` (`BatchBill2Action.java:188`) is the session attribute `user`, left alone as the brief says.
- ✅ **Keep: the hidden `curUser` inputs stay.** The diff touches nothing under `src/main/webapp`. The inputs are still present at `billingOHIPsimulation.jsp:112`, `billingONMRI.jsp:264`, `inr/reportINR.jsp:116` and `batchBilling.jsp:185`.
- ✅ **The second commit (69cc71ff6e) is behaviour-neutral on this branch.** Checked independently:
  - `git diff origin/develop 69cc71ff6e -- ViewGenGroupReport2Action.java` is empty.
  - The only delta from 6d319d5f11 is in `ViewGenGroupReport2Action.java`. Two imports go. `List<FailedProvider> skipped` becomes `var skipped`, which infers the same `java.util.List<FailedProvider>` from `generateReport`'s return type, so reassigning it from `Stream.concat(...).toList()` still type-checks the same. `List`/`Stream` become fully qualified in the `instanceof` and the `concat`.
  - No develop-only dependency. It uses `java.util.List`, `java.util.stream.Stream`, `OhipReportGenerationService.FailedProvider` and the new `generateReport(LoggedInInfo, …)`, and all of them exist on this branch; the GREEN compile confirms it.
  - Unchanged in that file: the result strings (`SUCCESS`/`NONE`), `monthCode`/`providers` validation (:81-95), the privilege check (:70), the POST gate (:74-77) and the `skippedProviders` merge semantics. `ReportActionDependencyInjectionUnitTest.shouldRetainSoloFailures_whenHybridGenerationContinuesThroughItsGroupPass` still pins the merge (17/0 reported).
  - `git merge-tree` against origin/develop: at 6d319d5f11 this file conflicts; at HEAD no touched main file conflicts. The only conflicts left are the two INR unit tests, and those conflicts already exist at 0d079239c6 (Task 13). The report's claim is verified.
- ✅ **Commits.** Subjects carry `#7154 F7`. The first body cites 3e7603b37c (#3080) and fa24c35117 (#3933) in the brief's wording. Both commits end in the exact three-line trailer block. Neither uses `-s` (no second sign-off). No model name appears outside the trailer.
- ⚠️ **Cannot verify from diff:** `BillingInrCreationServiceUnitTest`, a Step 4 Keep test, exists on neither this branch nor develop (report Concern 1), so it ran nothing under `failIfNoSpecifiedTests=false`. The controller should decide whether the plan meant another class, such as a `BillingInrCreationService` DAO/integration test, and run it.

### Strengths
- The hand ports are exact. Three files are byte-identical to develop, and the INR main hunks match 3e7603b37c line for line, so the forward merge resolves cleanly (checked with merge-tree).
- The RED evidence shows both defects separately: the spoofed value was stored, and an absent field stored null (the absent-field tests for flu and INR create).
- The extra `BatchBill2ActionUnitTest.shouldRecordTheSessionProviderAsCreator_whenAddUpdatesAnExistingRow` (diff test lines ~380-393) covers the `merge` branch, which the brief's test missed. It also asserts `never().persist`.
- The OHIP DI test now captures both `BillActivity` rows (`times(2)` plus `containsOnly("999998")`) instead of a single `getValue()`.

### Issues
#### Critical (Must Fix)
- None.

#### Important (Should Fix)
- None.

#### Minor (Nice to Have)
1. **Missing RED step for the OHIP creator assertion.** `OhipReportGenerationServiceDependencyInjectionUnitTest.shouldRequestFreshExtractInstance_perProviderInBatch` (curUser=spoofed, `containsOnly("999998")`) was never observed failing. The first run failed at compilation. The second run already had the full develop port of the service, including the creator line. By inspection it would fail on the old code, because `curUser` was persisted, but the report's RED evidence does not show it. This is an evidence gap, not a code defect.
2. **One DI-test call deviates from the brief.** It passes `new LoggedInInfo()` instead of the `loggedInInfo` mock (`OhipReportGenerationServiceDependencyInjectionUnitTest` ~:407, diff line `generator.generateReport(new io.github.carlos_emr.carlos.utility.LoggedInInfo(), …)`). The file also has a duplicate `import …LoggedInInfo;` (diff test header). Both are develop's text, kept for byte-identity. In that test the creator is null, but the test does not assert it. Keeping develop's text is the right call; it is recorded here only because the brief said "all 15".
3. **Two commits for one task.** The constraints say "One commit per task". Amending is forbidden, so 69cc71ff6e is a follow-up commit. The controller may squash at merge or accept it.
4. **`BatchBill2Action.java:357` and `:376` both call `LoggedInInfo.getLoggedInInfoFromSession(request)`.** Reading it once into a local would be tidier. The brief mandated this exact line, and the behaviour is identical.
5. **Cosmetic double blank line at `ViewGenGroupReport2Action.java:23-24`,** left where the imports were removed. It is develop's text; leave it for identity.

### Assessment
**Task quality:** Approved
**Reasoning:** All six write paths now take the creator from the session `LoggedInInfo`, with no request fallback and no null path after the privilege gates. The develop ports are exact, and the second commit is verified behaviour-neutral and free of develop-only dependencies. The remaining items are evidence and polish gaps.
