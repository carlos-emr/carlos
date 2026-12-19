# Clean-Room Delta Specification — Track 1 Batch 8b1 (`r2.2`): `CaseManagementEntry2Action.issueNoteSaveJson` & `AlphaHandler.getOBXFinalResultCount`

- **Track / Batch:** Track 1, Batch `8b1` (`r2.2` Surgical Delta — PR 4)
- **Target Branch Baseline:** CARLOS EMR `release/2026.08` (Java 25, Spring 7, Struts 7, Hibernate 7)
- **License for All Clean-Room Outputs:** `GPL-2.0-or-later`
- **Delta Scope:** Re-implements ONLY two excised methods:
  1. `CaseManagementEntry2Action.issueNoteSaveJson()` in `src/main/java/io/github/carlos_emr/carlos/casemgmt/web/CaseManagementEntry2Action.java`
  2. `AlphaHandler.getOBXFinalResultCount()` in `src/main/java/io/github/carlos_emr/carlos/lab/ca/all/parsers/AlphaHandler.java`
  All other Batch 8b1 `r2.1` classes (`PdfCoverPageCreator`, `ClinicLogoUtility`, `CaseManagementNoteProgramResolver`, `NotesService`, `CDLHandler`, and all other methods of `CaseManagementEntry2Action` and `AlphaHandler`) remain untouched.

---

## Scope & Purpose

This delta specification defines the complete behavioral contracts, concurrency/authorization invariants, security requirements, and acceptance criteria for:

1. **JSON Clinical Note Save & Revision Endpoint (`CaseManagementEntry2Action.issueNoteSaveJson()`):** Replaces the full excised method body cleanly using existing CARLOS collaborators (`requireNoteWriteAccess`, `hasNoteLock`, `canReadAutosaveNote`, `prepareCaseIssue`, `CaseManagementNoteProgramResolver`, `caseManagementMgr.saveNoteRevision`, `StaleNoteRevisionException`, `OscarAppointmentDao`, `AppointmentArchiveDao`, `ApptStatusData`) so all untouched revision-conflict and write-authorization unit tests pass without regression.
2. **HL7 Alpha Final-Result Counter (`AlphaHandler.getOBXFinalResultCount()`):** Removes the unreachable dead `"C"` order-status branch since `AlphaHandler.getOrderStatus()` returns only `"P"` or `"F"`.

---

## External Contracts

### 1. `CaseManagementEntry2Action.issueNoteSaveJson()`

- **Method Signature:** `public String issueNoteSaveJson() throws Exception` on `io.github.carlos_emr.carlos.casemgmt.web.CaseManagementEntry2Action`.
- **HTTP Request Parameters:**
  - `value`: clinical note text (trimmed to `null` when blank)
  - `appointment_no`: optional encounter appointment integer ID string
  - `noteId`: `"0"` for a new clinical note, or existing numeric note ID string for a revision
  - `issue_code`: optional alphanumeric issue code (takes precedence over `issue_id` when non-empty)
  - `issue_id`: optional issue identifier used when `issue_code` is absent/empty
  - `archived`: optional boolean flag (`"true"` case-insensitive)
  - `sign`: optional boolean flag (`"true"` case-insensitive)
  - `appendSignText`: optional boolean flag (`"true"` case-insensitive, honored when `sign` is true)
  - `signAndExit`: optional boolean flag (`"true"` case-insensitive, honored when `sign` is true)
  - Patient identifier resolved via existing `getDemographicNo(request)`.
- **HTTP Responses & Return Values:**
  - Write authorization failure (`!requireNoteWriteAccess()`): returns `NONE` immediately (allowing `requireNoteWriteAccess()` to throw or set HTTP refusal status per its contract).
  - Lock missing (`!hasNoteLock(demographicNo)`), blank non-archived text, or unchanged non-archived/non-signed existing note: returns `null` with no persistence side effects.
  - Cross-patient note ID or unreadable note: throws `SecurityException`.
  - Optimistic revision conflict (`StaleNoteRevisionException.isConflict(e)`): sets HTTP `409 Conflict` (`HttpServletResponse.SC_CONFLICT`) and returns `null` without signing any appointment.
  - Success: writes JSON object `{"id": <persistedNoteId>}` with `Content-Type: application/json`, `CharacterEncoding: UTF-8`, and returns `null`.
- **Existing Untouched Test Suites That MUST Pass 100%:**
  - `CaseManagementNoteRevisionConflictUnitTest`
  - `CaseManagementNoteWriteAuthorizationUnitTest`

### 2. `AlphaHandler.getOBXFinalResultCount()`

- **Method Signature:** `@Override public int getOBXFinalResultCount()` on `io.github.carlos_emr.carlos.lab.ca.all.parsers.AlphaHandler`.
- **Contract:** Returns the count of final/corrected OBX observations across all OBR groups plus `+100` when `getOrderStatus()` equals `"F"`.

---

## Behavioral Requirements

### 1. `CaseManagementEntry2Action.issueNoteSaveJson()`

1. **Authorization & Lock Preconditions (Strict Order):**
   - Call `if (!requireNoteWriteAccess()) return NONE;` FIRST before reading parameters or touching any collaborator.
   - Resolve `LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request)`, `providerNo = loggedInInfo.getLoggedInProviderNo()`, and `demographicNo = getDemographicNo(request)`.
   - Verify `hasNoteLock(demographicNo)`: if `false`, log a concise non-PHI debug message using `LogSafe.sanitize(demographicNo)` and return `null`.
   - Read and trim `value` (`StringUtils.trimToNull(request.getParameter("value"))`). If `"true"` does NOT match `archived` (case-insensitively, `Locale.ROOT`) AND trimmed note text is `null` or empty, return `null` immediately.
2. **Existing Note Revision vs New Note Creation:**
   - **Existing note (`!"0".equals(noteId)`):**
     - Load existing note via `caseManagementMgr.getNote(noteId)`.
     - Verify `existing != null` AND `Objects.equals(demographicNo, existing.getDemographic_no())`; otherwise throw `new SecurityException("JSON note save references a note outside this patient chart")`.
     - Verify `canReadAutosaveNote(loggedInInfo, demographicNo, (String) request.getAttribute(AUTHORIZED_NOTE_PROGRAM), existing)`; otherwise throw `new SecurityException("Clinical note access denied")`.
     - If not archiving AND not signing AND existing note text equals trimmed note text case-insensitively (`Locale.ROOT`), return `null` without creating a redundant revision.
     - Clone via `CaseManagementNote draft = existing.copyForRevision()`, preserve `draft.setId(existing.getId())`, increment `Integer.parseInt(draft.getRevision()) + 1` as string, and set `draft.setArchived(true)` when archiving.
   - **New note (`"0".equals(noteId)`):**
     - Construct a fresh `CaseManagementNote`, set `demographic_no = demographicNo`, `create_date = now`, `observation_date = now`, and `revision = "1"`.
     - Resolve patient `CaseManagementIssue`: when `issue_code` is non-empty, call `caseManagementMgr.getIssueByIssueCode(demographicNo, issueAlphaCode)`; otherwise call `caseManagementMgr.getIssueById(demographicNo, issueCode)`.
     - If no existing `CaseManagementIssue` is found, look up the master `Issue` via `caseManagementMgr.getIssueByCode(issueAlphaCode)` or `caseManagementMgr.getIssue(issueCode)`, and build an unsaved `CaseManagementIssue` via `prepareCaseIssue(demographicNo, issue, 10016)` with an empty `HashSet<>()` notes collection. **CRITICAL:** Do NOT call `caseManagementMgr.saveCaseIssue(...)` prior to `saveNoteRevision` so that if `saveNoteRevision` conflicts or throws, no orphaned `CaseManagementIssue` row is persisted (`CaseManagementNoteRevisionConflictUnitTest.shouldLeaveNewJsonIssuesUnpersisted_whenRevisionSaveFails`).
     - Attach the singleton issue set to `note.setIssues(...)`.
3. **Appointment Number, Text, Author & Signing Metadata:**
   - If `appointment_no` parses as an integer, call `note.setAppointmentNo(parsed)` (ignoring `NumberFormatException` cleanly).
   - If trimmed note text is non-null, call `note.setNote(strNote)`.
   - Set `note.setProviderNo(providerNo)` and `note.setProvider(loggedInInfo.getLoggedInProvider())`.
   - If `"true".equalsIgnoreCase(sign)`:
     - Set `note.setSigning_provider_no(providerNo)` and `note.setSigned(true)`.
     - If `"true".equalsIgnoreCase(appendSignText)`: format signature text using `ResourceBundle.getBundle("oscarResources", Locale.ENGLISH)` keys `encounter.class.EctSaveEncounterAction.msgSigned` and `encounter.class.EctSaveEncounterAction.msgSigBy`, `CachedDateFormats.format(new Date(), DD_MMM_YYYY_HMM_PATTERN, Locale.ENGLISH)`, and `SpringUtils.getBean(ProviderDao.class).getProviderName(providerNo)` as `"[<msgSigned> <formattedDate> <msgSigBy> <providerName>]"`, appending `"\n" + signature` to `note.getNote()`.
   - Else if `!note.isSigned()` and not archiving:
     - Set `note.setSigned(false)` and `note.setSigning_provider_no("")`.
4. **Program & Role Assignment:**
   - When `CarlosProperties.getInstance().isProgramsEnabled()` is `true`:
     - If `note.getProgram_no()` is non-blank and not `"null"`, attempt to parse as positive `long` and resolve `ProgramProvider` via `SpringUtils.getBean(ProgramProviderDAO.class).getProgramProvider(providerNo, programId)`; if found, set `note.setReporter_caisi_role(String.valueOf(programProvider.getRoleId()))`.
     - Otherwise delegate to `CaseManagementNoteProgramResolver.resolve().assignDefaultOrFirstAccessibleProgram(note, providerNo, demographicNo)`.
   - Set `note.setReporter_program_team("0")`.
5. **Atomic Revision Save & Conflict Handling:**
   - Load `CaseManagementCPP cpp = caseManagementMgr.getCPP(demographicNo)`; if null, instantiate a new `CaseManagementCPP` with `cpp.setDemographic_no(demographicNo)`.
   - Call `note = caseManagementMgr.saveNoteRevision(cpp, note, providerNo, null, null, null).note()`.
   - Catch `RuntimeException e`: if `StaleNoteRevisionException.isConflict(e)`, set `response.setStatus(HttpServletResponse.SC_CONFLICT)` and return `null`; otherwise rethrow `e` unmodified.
6. **Post-Commit Matching Appointment Signing:**
   - Execute ONLY after `saveNoteRevision(...)` succeeds.
   - If `"true".equalsIgnoreCase(sign)` AND `"true".equalsIgnoreCase(signAndExit)`:
     - Inside a non-fatal `try/catch (Exception e)` (logging only `e.getClass().getSimpleName()` without PHI): parse `appointment_no`, load `Appointment` via `SpringUtils.getBean(OscarAppointmentDao.class).find(parsedId)`, verify `appointment != null` AND `Objects.equals(String.valueOf(appointment.getDemographicNo()), demographicNo)`, archive first via `SpringUtils.getBean(AppointmentArchiveDao.class).archiveAppointment(appointment)`, update status using `ApptStatusData` (`setApptStatus(appointment.getStatus())` → `appointment.setStatus(statusData.signStatus())`), and merge via `appointmentDao.merge(appointment)`.
7. **JSON Response Serialization:**
   - Serialize `Map.of("id", note.getId())` (or Jackson `ObjectNode` with `"id"`) via `objectMapper`, set `Content-Type: application/json` and `CharacterEncoding: UTF-8`, write to `response.getWriter()`, and return `null`.

### 2. `AlphaHandler.getOBXFinalResultCount()`

- Iterate over `i` in `0 .. getOBRCount() - 1` and `j` in `0 .. getOBXCount(i) - 1`; increment count whenever `getOBXResultStatus(i, j).toUpperCase(Locale.ROOT)` equals `"F"` or `"C"`.
- If `"F".equals(getOrderStatus())`, add `100` to the count and return it. (Do NOT include an unreachable `"C"` branch because `getOrderStatus()` returns only `"P"` or `"F"`.)

---

## Security & Privacy

1. **Strict Write Auth, Lock & Cross-Patient Checks:** `requireNoteWriteAccess()` runs first; cross-patient note IDs and unreadable notes throw `SecurityException` before cloning or saving; appointment signing verifies `Objects.equals(String.valueOf(appointment.getDemographicNo()), demographicNo)` before archiving or signing.
2. **Zero PHI Logging:** Never log note text, patient identifiers without `LogSafe.sanitize`, or raw exception details containing clinical text.
3. **No Orphaned Writes on Conflict:** New `CaseManagementIssue` entities stay unsaved until `saveNoteRevision` executes; appointments are never archived or signed when `saveNoteRevision` fails or conflicts.

---

## Acceptance Criteria

1. `CaseManagementEntry2Action.java` and `AlphaHandler.java` compile cleanly under Java 25 (`mvn -B -ntp -o test-compile`) with zero Checkstyle/SpotBugs violations.
2. Untouched `CaseManagementNoteRevisionConflictUnitTest`, `CaseManagementNoteWriteAuthorizationUnitTest`, `Batch8b1CharacterizationTest`, `AlphaAndCdlHandlersCleanRoomUnitTest`, `GenericHandlerSegmentNamesInitUnitTest`, and `EmbeddedDocumentHandlersUnitTest` pass 100% offline.
3. Fresh JUnit 5 BDD tests verify `issueNoteSaveJson` (blank/unchanged no-ops, append-sign-text formatting, program role resolution fallback, 409 conflict without appointment signing, matching-patient appointment signing, and JSON `{"id": ...}` response) and `AlphaHandler.getOBXFinalResultCount()` (both `"F"` and `"P"` order statuses).
