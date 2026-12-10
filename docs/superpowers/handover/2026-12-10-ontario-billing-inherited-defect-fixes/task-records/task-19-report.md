# Task 19 report — MOH report upload stores without overwriting (B7)

**Status:** DONE_WITH_CONCERNS (concerns are minor, see end)
**Commit:** 35e568bb74 fix(billing): MOH report upload stores without overwriting and checks before writing (#7154 B7)
**Base:** c436a7cb70

## What was implemented
- New `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/MohFileStore.java` (public final static noun class, private ctor, CARLOS header, `@since 2026-12-10`):
  `MAX_STORED_NAME_LENGTH = 30`, private `MAX_NUMBERED_NAMES = 999`, one `ReentrantLock STORE_LOCK`,
  `enum InboxCopy { COPIED, NAME_TAKEN, FAILED }`, `storeWithoutOverwriting(Path, String, File)`,
  `copyToInbox(Path, String, File)` (lock held only for the store; NAME_TAKEN logged at warn, FAILED at error, names via `LogSafe`, never contents),
  `numberedName(String, int)`, private `storeUnderName`. Code moved verbatim from the servlet; every target (requested name, numbered name, inbox name) goes through `PathValidationUtils.validatePath(name, directory)` on the final File inside `storeUnderName`, and the returned stored name is re-validated as before.
- `DocumentUploadServlet`: `MAX_STORED_NAME_LENGTH = MohFileStore.MAX_STORED_NAME_LENGTH`; package-private `storeWithoutOverwriting` / `numberedName` delegate; private `copyToInbox(Path, String, String)` keeps the blank-inbox check then returns `MohFileStore.copyToInbox(spool, storedName, new File(inboxFolder))`. Lock, `InboxCopy`, `storeUnderName`, `MAX_NUMBERED_NAMES` deleted. Its own `validatePath` on the submitted name and its `storeNamedFile` validation are unchanged. `DocumentUploadServletUnitTest` unchanged and green.
- `BillingDocumentErrorReportUpload2Action`, upload branch:
  1. prefix of `FilenameUtils.getName(file1FileName)` must be in `"EFBXRL"` (case-sensitive like `getData`), else `addActionError(getText("errors.incorrectFileFormat"))`, ERROR, nothing written (warn log with `LogSafe` name).
  2. `saveFileDetailed` checks DOCUMENT_DIR then ONEDT_INBOX (moved up) before any write.
  3. `requestedName = PathValidationUtils.validatePath(fileName, placeDir).getName()` (SecurityException -> FILE_ACCESS message, as before).
  4. `MohFileStore.storeWithoutOverwriting(file.toPath(), requestedName, placeDir)`.
  5. `MohFileStore.copyToInbox(file.toPath(), storedName, inboxDirFile)`; FAILED -> `FILE_ACCESS_ERROR_MESSAGE`.
  `SaveReportFileResult` gained `storedName` and `inboxCopy`. In `execute`: NAME_TAKEN + `L` name -> action error "This outside use report was not opened: the MOH inbox already holds a different file named <stored>. Nothing was overwritten.", ERROR; NAME_TAKEN otherwise -> request attribute `reportInboxNameTaken` = stored name; then `getData(..., storedName, "DOCUMENT_DIR", ...)` and outside/success by `storedName`. `FileOutputStream` loop and `FileUtils.copyFile` removed; FileNotFound/IOException catches merged into one `IOException | SecurityException` catch (FILE_ACCESS message). `saveFile` kept, routed through the new `saveFileDetailed`. `setFile1` / `withUploadedFiles` still call `PathValidationUtils.validateUpload` (untouched). The filename (inbox/archive) branch and the POST gate are untouched.
- `billingEAreport.jsp`: row after the ReportName row, inside the same table: `<c:if test="${not empty reportInboxNameTaken}">` "This report was not copied to the MOH inbox: the inbox already holds a different file named <carlos:encode value="${reportInboxNameTaken}"/>." Hard-coded English like the page; the attribute added to the comment's parameter list.
- `docs/billing-ontario-module.md`: the brief's sentence after Task 18's RA text (re-wrapped to the paragraph width, words verbatim); package-map entry for `MohFileStore.java`.

## Tests
New `MohFileStoreUnitTest` (12, `@Tag("unit") @Tag("billing")`, `@TempDir`): the 6 brief cases plus: same bytes in inbox -> COPIED; directory under the inbox name -> NAME_TAKEN (covers `isRegularFile` false); NAME_TAKEN warning names the file and not its contents (`LogCapture`); FAILED logs the name (`LogCapture`, in the not-a-directory case); `PathValidationUtils` refusing the stored name (blocked `.jsp` extension) -> FAILED, inbox empty; source already in directory reused; all 999 names taken -> IOException "No free name".
`BillingDocumentErrorReportUpload2ActionUnitTest` (+16): the 7 brief cases plus: L upload stored as `L1234.001-2` -> "outside" with request `filename` = stored name and inbox copy under it; lower-case prefix refused, nothing written; name with no file part (`reports/` via `withUploadedFiles`) refused; inbox folder missing / not a directory -> config error, nothing written; DOCUMENT_DIR unset / not a directory -> config error, inbox empty; PathValidationUtils refusing the name (`X1234.jsp` via `withUploadedFiles`) -> file access error, nothing written; stored report that cannot be parsed -> format error (file stays stored); `saveFile` false when the upload temp file is gone, true when stored and copied.
`BillingOnPartialResultBannersJspIntegrationTest`: `billingEAreport.jsp` added to the server list; `shouldEncodeTheStoredName_whenTheInboxAlreadyHeldADifferentReport`, `shouldLeaveTheInboxWarningOut_whenTheReportReachedTheInbox`.
Browser check: none added here; the existing `scripts/gap-billing-moh-return-files-playwright-checks.js` re-upload (:125) is the Keep line. A browser case for the numbered name / inbox warning could go into the plan's Tasks 43-49 scripts.

## TDD evidence
RED 1 (MohFileStore absent): `mvn -B -ntp -q test -Dtest='MohFileStoreUnitTest,BillingDocumentErrorReportUpload2ActionUnitTest,BillingOnPartialResultBannersJspIntegrationTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`
-> compilation failure: `cannot find symbol` / `package MohFileStore does not exist` in MohFileStoreUnitTest and the action test. Expected.
RED 2 (MohFileStore written, action/JSP not yet changed), same command -> `Tests run: 57, Failures: 10`:
- shouldStoreUnderNumberedName_whenDocumentDirHoldsADifferentFileWithTheUploadedName: X1234.001 content changed (overwritten by the upload)
- shouldRefuseOutsideUseReport_...: expected "error" but was "outside"
- shouldWarnAndStillShowReport_...: reportInboxNameTaken expected "X1234.001" but was null
- shouldWriteNothing_whenTheUploadedNameHasAnUnsupportedPrefix / ...PrefixIsLowerCase: "to be an empty directory but it contained" (Q/x file written)
- shouldWriteNothing_whenTheInboxIsNotConfigured / ...InboxIsNotADirectory: documents directory not empty (written before the inbox check)
- shouldShowFileAccessError_whenTheInboxCopyFails: expected "error" but was "success"
- shouldOpenTheStoredOutsideUseReport_...: expected "L1234.001-2" but was "L1234.001"
- JSP shouldEncodeTheStoredName_...: warning text absent
All as the brief predicted. (shouldReuseTheName and the warning-absent JSP case passed on old code, as expected: overwrite with identical bytes / no row.)
GREEN (final, after commit): `mvn -B -ntp -q test -Dtest='MohFileStoreUnitTest,BillingDocumentErrorReportUpload2ActionUnitTest,BillingOnPartialResultBannersJspIntegrationTest,DocumentUploadServletUnitTest,MutatorActionGetRejectionContractUnitTest' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1` -> exit 0;
MohFileStoreUnitTest 12/0/0/0, BillingDocumentErrorReportUpload2ActionUnitTest 33/0/0/0, BillingOnPartialResultBannersJspIntegrationTest 17/0/0/0, DocumentUploadServletUnitTest 23/0/0/0, MutatorActionGetRejectionContractUnitTest 294/0/0/0 (tests/failures/errors/skipped). Includes the named Keep tests (shouldRejectUploadBranch_whenRequestIsGet, shouldAllowReadOnlyOutsideReport_whenFilenameRequestIsGet, shouldShowImportError_whenClaimsErrorReportImportFails, shouldNotApplyObecOutputSpec_whenRReportParseVerdictIsFalse, DocumentUploadServletUnitTest cases).
Also run: `JspOutputEncodingPolicyUnitTest, JspPageEncodingRegressionTest, SonarPathTraversalExclusionPolicyUnitTest, BillingOntarioReviewFindingsArchitectureTest` -> exit 0. `bash scripts/lint/check-bdd-test-naming.sh` -> passed (614 files). `bash scripts/lint/check-encoder-null-safety.sh` -> PASS.
Coverage (JaCoCo exec from the run above, analysed with jacoco core 0.8.16): MohFileStore has no missed line or branch; every changed line of the action and the servlet is executed and no changed line has a missed branch (remaining partial lines in those files are unchanged code).

## Files changed
- src/main/java/io/github/carlos_emr/carlos/billings/ca/on/MohFileStore.java (new)
- src/main/java/io/github/carlos_emr/DocumentUploadServlet.java
- src/main/java/io/github/carlos_emr/carlos/billings/ca/on/web/BillingDocumentErrorReportUpload2Action.java
- src/main/webapp/WEB-INF/jsp/billing/CA/ON/billingEAreport.jsp
- docs/billing-ontario-module.md
- src/test/java/io/github/carlos_emr/carlos/billings/ca/on/MohFileStoreUnitTest.java (new)
- src/test/java/io/github/carlos_emr/carlos/billings/ca/on/web/BillingDocumentErrorReportUpload2ActionUnitTest.java
- src/test/java/io/github/carlos_emr/carlos/billings/ca/on/web/BillingOnPartialResultBannersJspIntegrationTest.java

## Self-review
- Brief steps all done; no extra notice for a numbered name (B7-1). Filename branch, POST gate, privilege check untouched.
- Logs: LogSafe-sanitised file names only; no file contents or patient data. Refusal texts name the file only.
- Encoding: JSP uses `<carlos:encode>`; the L action error is rendered encoded by billingOBECEA.jsp (`<carlos:encode value="${error}"/>`).
- No new `catch` swallows silently: the merged IOException|SecurityException catch logs and returns the visible file-access message.

## Concerns
- The unsupported-prefix and missing-folder refusals use the brief's exact messages ("The File format is incorrect!..." / "MOH report directory is not configured."), which do not name the uploaded file, unlike the global "name the refused file" rule. Kept verbatim per the brief.
- SpotBugs and Sonar were not run. MohFileStore carries the same write code the servlet had (no S2083 pom exclusion existed for the servlet); Sonar may now report the action-to-MohFileStore flow on MohFileStore. The action itself already has a per-file S2083 exclusion.
- Coverage floor records for the three changed sources are Task 51's job (MohFileStore is new and needs a record).
