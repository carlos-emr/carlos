# Task 19 review: MOH report upload stores without overwriting (B7)

Reviewed: 35e568bb74 (base c436a7cb70), via the review package diff. HEAD = 35e568bb74, working tree clean (`git status --short` empty).

### Spec Compliance
- ✅ Spec compliant. Every file in the brief has its hunk (8 files, diff stat lines 7-14).
  - `MohFileStore` (diff 351-568) matches the Interfaces line. It has `public static final int MAX_STORED_NAME_LENGTH = 30` (:418), `public enum InboxCopy {COPIED, NAME_TAKEN, FAILED}` (:436-443), `storeWithoutOverwriting(Path, String, File) throws IOException` (:466), `copyToInbox(Path, String, File)` (:501) and `numberedName(String, int)` (:536). It is a static noun class with a private constructor (:445), the CARLOS header, `@since 2026-12-10`, one `ReentrantLock` (:433) and `MAX_NUMBERED_NAMES = 999` (:421). `copyToInbox` holds the lock only for the store (:504-509) and logs NAME_TAKEN at warn and FAILED at error through `LogSafe` (:513-523).
  - `DocumentUploadServlet` (diff 68-350) keeps `MAX_STORED_NAME_LENGTH` as an alias (:135) and the package-private `storeWithoutOverwriting`/`numberedName` delegates (:288-344). The private `copyToInbox` keeps the blank-inbox check, then delegates (:221-250). The lock, `InboxCopy` and `storeUnderName` are deleted. `DocumentUploadServletUnitTest` is untouched: it is not in the stat.
  - Action upload branch (diff 623-677), in the brief's order:
    1. The case-sensitive `EFBXRL` prefix check on `FilenameUtils.getName` runs before any write (:634-642).
    2. Both folders are checked before any write (:732-783).
    3. `requestedName = validatePath(fileName, placeDir).getName()` (:786-795).
    4. The upload is stored with `storeWithoutOverwriting` (:800).
    5. It is copied with `copyToInbox`, and FAILED maps to `FILE_ACCESS_ERROR_MESSAGE` (:801-805).
  - NAME_TAKEN for an `L` name returns ERROR with the brief's exact text (:660-666). Otherwise NAME_TAKEN sets `reportInboxNameTaken` (:667). `getData` and the outside/success choice both use `storedName` (:669-676). `FileOutputStream` and `FileUtils.copyFile` are gone (:758-765, :797). `SaveReportFileResult` gained `storedName` and `inboxCopy` (:847-856). `saveFile` is kept (:711-713).
  - `billingEAreport.jsp` adds the encoded `c:if` row after the ReportName row (diff 906-910) and the comment parameter (:882-883). The text is hard-coded English, as the brief allows.
  - Docs: the brief's sentence is verbatim (diff 33-36), and the package-map entry is present (:56-57).
  - Tests: all 6 named `MohFileStoreUnitTest` cases, all 7 named action cases and both JSP cases are present with the brief's assertions (diff 979-1103, 1202-1442, 1605-1631). `billingEAreport.jsp` was added to the server list (:1582-1583).
  - Keep lines:
    - The filename (inbox/archive) branch is unchanged (diff 677-686).
    - The POST gate is unchanged (:625-627).
    - A byte-identical re-upload keeps its name (`shouldReuseTheName_...`, :1223-1238; `shouldKeepTheName_...`, :991-1003).
  - Commit: the subject carries `#7154 B7`. The message ends with exactly the three-line controller trailer block, and no extra `-s` sign-off was added (`git log -1 35e568bb74`).
- ⚠️ Cannot verify from diff:
  - The report's GREEN run and the coverage claim (every changed line of the action and servlet executed; MohFileStore with no missed line or branch). The report gives counts but no output excerpt. Task 51 will confirm coverage.
  - SpotBugs and SonarCloud were not run. See the Sonar assessment below.
  - The browser Keep check `scripts/gap-billing-moh-return-files-playwright-checks.js:125` (byte-identical re-upload) was not run. The unit tests cover the same behaviour. The controller should run it in Tasks 43-49 or 52.

### Strengths
- The shared lock is correct, and it is better than two locks would be. Both callers write into the same `DOCUMENT_DIR` and `ONEDT_INBOX`. One static `STORE_LOCK` (MohFileStore:433) means an RA upload and a report upload of the same name cannot compare against each other's half-written file.
- The servlet's behaviour is unchanged:
  - It takes the lock the same way: once around `storeWithoutOverwriting` (:467-479) and once around the inbox store (:504-509).
  - The lock is never nested, so reentrancy cannot arise.
  - The `storeUnderName` and `numberedName` bodies are byte-for-byte the removed servlet code (compare diff 314-325/336-343 with 556-567/537-543).
  - The only side effects are that report uploads now also contend for the lock, and that the inbox-copy log lines now come from MohFileStore's logger instead of the servlet's.
- Checking before writing works end to end, and real-filesystem tests show it: an unsupported, lower-case or empty prefix, a missing or non-directory inbox, and a missing or non-directory DOCUMENT_DIR each leave both folders empty (diff 1293-1404, 1444-1465).
- Every path comes from the same validation, so the prefix check cannot drift from the stored name. `PathValidationUtils.sanitizeFileName` uses the same `FilenameUtils.getName` (PathValidationUtils.java:1144). `numberedName` keeps the leading letter (MohFileStore:536-544). So the checked prefix is always the stored name's first character. I checked this because of the risk that a validated name differs from the checked one.
- The L chain stays consistent: `BillingLegacyReport2Action` reads the `filename` attribute first and opens ONEDT_INBOX by that name (BillingLegacyReport2Action.java:82-84, 105-121). `getData` sets `filename` to the stored name (Action:372). The numbered-name test proves the inbox holds that same name (diff 1276-1291). Refusing L on NAME_TAKEN is therefore needed, not optional.
- The L refusal text includes a user-supplied basename. It is rendered encoded: the `error` result maps to billingOBECEA.jsp (struts-billing.xml:522), which renders action errors with `<carlos:encode … context="html"/>` (billingOBECEA.jsp:62-63).
- Extra tests beyond the brief cover a real gap:
  - the all-999-names-taken refusal (diff 1115-1128);
  - PathValidationUtils refusing the name (:1083-1092, :1406-1425);
  - a directory under the inbox name (:1047-1056);
  - that the log carries the name but not the contents, via `LogCapture` (:1031-1045);
  - a parse failure after storing (:1467-1485);
  - `saveFile` true and false (:1487-1508).

### Sonar path-traversal assessment (MohFileStore)
**Conclusion: no exclusion is needed now, and adding one in this task would be wrong.**

- What the procedure says (docs/static-analysis-workflows.md:482-487, step 2): "Add an entry only for a report SonarCloud actually raised." No report exists for MohFileStore.
- The evidence suggests none will be raised:
  - The identical store code lived in `DocumentUploadServlet` until this commit. Its tainted source is `Part.getSubmittedFileName` → `validatePath` → `Files.copy`.
  - That file is outside the packages that used to be excluded, and it has no pom entry (`grep DocumentUploadServlet pom.xml` finds nothing).
  - docs/static-analysis-workflows.md:504-508 records that SonarCloud reported no S2083 anywhere, and names `DocumentUploadServlet` explicitly ("the scanner already accepts the canonical-path checks in `validatePath`").
  - MohFileStore validates every final target with `validatePath(name, directory)` before `Files.copy` (MohFileStore:557, 562).
- The policy test would accept an entry, but that does not justify adding one:
  - MohFileStore calls `PathValidationUtils.validatePath` and has a `Files.copy` sink, which meets `PATH_VALIDATION_CALL`/`FILE_SINK` in SonarPathTraversalExclusionPolicyUnitTest.java:111-118.
  - The procedure, not the test, forbids pre-emptive entries.
  - MohFileStore sits in `billings`, a package that used to be excluded. Keeping it under the rule is what #5316 intends.
- Residual risk (Minor, follow-up): the first analysis of the target branch after merge could still raise S2083 on MohFileStore:562, and the quality gate fails on an open vulnerability. If that happens, add a single-file entry `s2083MohFileStore` for `**/io/github/carlos_emr/carlos/billings/ca/on/MohFileStore.java`. Put this comment above it: `<!-- upload name (DocumentUploadServlet, BillingDocumentErrorReportUpload2Action) -> validatePath -> Files.copy -->`, and add the id to the list.

### Issues
#### Critical (Must Fix)
None.

#### Important (Should Fix)
None.

#### Minor (Nice to Have)
1. **Stale pom comment** (pom.xml:116). The action's S2083 entry still says `-> validatePath -> FileInputStream / FileOutputStream / copyFile`. The action no longer writes; the writes moved to MohFileStore. Its remaining sinks are `new File(place)` and `FileInputStream` in `getData` (Action:345). The guard test still passes, but the stated source-and-sink is now wrong. Fix: change the comment to `filename parameter and upload name -> validatePath -> FileInputStream (writes go through MohFileStore)`. This touches a file the brief does not list, so it belongs to the controller or Task 52.
2. **Two refusals that do not name the file, both plan-mandated** (diff 640; diff 802-804).
   - The unsupported-prefix refusal uses the brief's "The File format is incorrect! Report cannot be generated.", which names no file. The global "Visible refusals" rule asks for the file name. The upload is a single file, so nothing is ambiguous; the implementer flagged this too.
   - A FAILED inbox copy shows "MOH report file could not be read." The upload was in fact read and stored in DOCUMENT_DIR; only the inbox copy failed. The message is accurate enough to stop the user, but it does not say what failed. The reason is logged.
   - Fix only if the controller wants it: name the file and say "could not be copied to the MOH inbox". That needs a brief change.
3. **Names longer than 30 characters are now truncated** (diff 800 → MohFileStore:537-538). The report upload now inherits the RA width limit, so a report name over 30 characters is stored and read under a truncated name. Before, it kept the full name. This is harmless: MOH names are about 12 characters, the leading letter is kept, and `getData` and the L chain both use the stored name. The truncation is not stated in the docs sentence, and there is no action-level test (MohFileStoreUnitTest:1102 covers truncation at the store level).
4. **Possibly unneeded suppression** (MohFileStore:499-500). `@SuppressFBWarnings(PATH_TRAVERSAL_IN)` sits on `copyToInbox`, which builds no `File`/`Path` from a string (it receives a `File`). The suppression is harmless and has its adjacent comment. If SpotBugs does not flag the method without it, the annotation could go. SpotBugs was not run, so this is unverified.

### Assessment
**Task quality:** Approved

**Reasoning:** The brief is implemented exactly: nothing is written before the prefix and both folders are checked, nothing is overwritten in either folder, and the L chain stays consistent with the stored name. The servlet refactor is a verbatim move under one shared lock, so its behaviour is unchanged. The tests exercise the real filesystem on every refusal path. The remaining points are comment staleness, plan-mandated wording, and a possible Sonar report that needs triage only if it is actually raised.
