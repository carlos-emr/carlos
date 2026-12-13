# Main Branch Code Review Remediation Plan — Medium (M1–M26) & Low (L1–L12) Findings

> **Baseline commit:** `f392bd759` (`main`, 2026-12-13)
> **Scope:** 26 confirmed Medium findings (`M1`–`M26`) and 12 confirmed Low / defense-in-depth findings (`L1`–`L12`) validated from the multi-agent codebase review of `main`.

**Goal:** Resolve all 38 validated Medium and Low defects cleanly across eight independently reviewable pull requests (plus one maintainer-applied CI workflow patch), preserving backward compatibility for clinic workflows, adding targeted JUnit 5 / shell / Playwright regression coverage for every fix, and avoiding duplicated work on retiring CAISI/PMmodule paths (#7211, #7238).

**Architecture:** Fixes are grouped by subsystem and risk boundary so security/CSRF/encoding changes can be reviewed independently of clinical correctness, integration, and packaging updates. Every patient-facing or mutating fix follows CARLOS's established primitives: `SafeEncode` / `<carlos:encode>` for context-aware output encoding, `PathValidationUtils` (including `createSecureTempFile` and `validatePathComponent`) for file operations, `SecurityInfoManager` for authorization, `LogSafe` for log hygiene, and `HttpMethodGuardFilter` + explicit `POST` checks for state-changing actions.

**Tech Stack:** Java 25, Spring 7.0.11, Struts 7.5.1, Hibernate 7.2.7, Jakarta Servlet/JSP, Maven 3, JUnit 5, Mockito, AssertJ, Python 3 (O19 migration manifests), POSIX shell (Debian packaging), GitHub Actions.

---

## Global Constraints

1. **No PHI in logs, errors, or audit descriptions:** Never log clinical notes, comments, MRNs, HINs, or raw exception messages that may echo request or record data; use fixed client-facing error texts and `LogSafe.sanitize()` / `LogSafe.exceptionTrace()`.
2. **CARLOS null-safe encoding wrappers only:** Use `<carlos:encode value="..." context="..."/>`, `${carlos:forHtmlAttribute(...)}`, or `SafeEncode.forXxx(...)` — never `<e:forXxx>` or raw `Encode.forXxx(...)`.
3. **CAISI / PMmodule coordination (#7211, #7238):** PR 7 items (`M8`, `M23` `ClientRestrictionManagerImpl` & `WaitlistDaoImpl`) overlap active retirement work in #7211 and #7238. If #7238 lands first, verify those classes/JSPs are removed and close PR 7 as superseded rather than reintroducing them.
4. **Frozen SQL update scripts (`L12`):** `database/mysql/updates/` is frozen and unpackaged. Do not edit historical files there; verify Flyway `V1.0.12__portable_billing_filename_unique_indexes.sql` covers the portable idempotent index creation and document `L12` as superseded.
5. **`.github/**` workflow ownership (`M26`):** Workflow changes under `.github/workflows/` belong to repository maintainers. Provide the exact minimal patches in PR 8 / tracking issue for maintainer application.
6. **Commit & verification discipline:** Every PR uses Conventional Commits, preserves existing copyright headers, and passes targeted JUnit 5 tests (`mvn test -Dtest=...`), `scripts/lint/check-encoder-null-safety.sh` where JSPs change, and `mvn test-compile`.

---

## Workstream Overview

| Workstream | Findings Covered | Target Subsystem | Can Start Immediately? |
| --- | --- | --- | --- |
| **PR 1** | `M1`, `M2`, `M3`, `M4` | CSRF, HTTP method guards & request identity integrity | Yes |
| **PR 2** | `M6`, `L3`, `L4`, `L5` | JSP/JS output encoding & error-page hardening | Yes |
| **PR 3** | `M5`, `M7`, `M9`, `M10`, `M11`, `L1`, `L2` | Clinical note/schedule privacy, document/eForm/fax/backup file hygiene | Yes |
| **PR 4** | `M16`, `M17`, `M18`, `M19` | Demographics, phone review schema reader & quick-booking scheduling math | Yes |
| **PR 5** | `M20`, `M21`, `M22`, `M23` (clinical/Rx/flowsheet/lab), `L6`, `L9`, `L10`, `L12` | Billing, reporting, flowsheets, Rx & prevention correctness | Yes |
| **PR 6** | `M12`, `M13`, `M14`, `M15`, `M24`, `L7`, `L8`, `L11` | Integrations, core utilities, HL7 A04 & MCEDT | Yes |
| **PR 7** | `M8`, `M23` (`ClientRestrictionManagerImpl`, `WaitlistDaoImpl`) | CAISI / PMmodule containment (coordinate with #7211 / #7238) | Wait/coordinate with #7238 |
| **PR 8** | `M25`, `M26` | O19 migration manifest, Debian `postrm`, & maintainer CI patch | Yes (CI patch via maintainer) |

---

## PR 1 · CSRF, Method Guards & Request Integrity (`M1`, `M2`, `M3`, `M4`)

### Task 1.1 (`M1`): Separate read vs. archive semantics and sanitize 500 errors in `ConsultationWebService.getEReferAttachments`
- **Files:**
  - Modify: `src/main/java/io/github/carlos_emr/carlos/webserv/rest/ConsultationWebService.java` (L643–664)
  - Modify: `src/main/java/io/github/carlos_emr/carlos/managers/ConsultationManagerImpl.java` (L455–533)
  - Check/update callers of `/consults/getEReferAttachments` under `src/main/webapp/` and `src/test/`.
- **Changes:**
  1. Convert the archiving retrieval endpoint to `@POST` (or split into a side-effect-free `@GET` plus an explicit `@POST` archive acknowledgement endpoint) so `RestCsrfRequestFilter` protects the state mutation.
  2. Replace `"An error occurred while generating the attachment data: " + e.getMessage()` (L660) with a fixed generic error message, logging the failure server-side with `LogSafe.exceptionTrace(e)`.
- **Verification:** Add a unit test verifying non-POST/CSRF-less requests cannot archive `EReferAttachment` rows and HTTP 500 responses never echo `e.getMessage()`.

### Task 1.2 (`M2`): Non-localized action dispatch, POST enforcement & DOM-safe `picker.js` in Schedule Template Code Settings
- **Files:**
  - Modify: `src/main/java/io/github/carlos_emr/carlos/schedule/web/ScheduleTemplateCodeSetting2Action.java` (L73–91)
  - Modify: `src/main/webapp/WEB-INF/jsp/schedule/scheduletemplatecodesetting.jsp` (L50–80, L182, L197, L204–207, L220)
  - Modify: `src/main/webapp/share/javascript/picker.js` (L31–35, L169)
- **Changes:**
  1. Replace localized `dboperation` button values (`Save`/`Delete` vs `Enregistrer`/`Supprimer`, etc.) with fixed non-localized action constants (`save`, `delete`, `edit`) via hidden/button `value` attributes, keeping localized display text on button labels only.
  2. In `ScheduleTemplateCodeSetting2Action`, require `POST` for every `dboperation` other than read-only `edit` (or move DB mutations directly into the action).
  3. Validate `color` server-side against `^#[0-9a-fA-F]{6}$`, encode `code`, `duration`, `color`, and `bookinglimit` attributes in `scheduletemplatecodesetting.jsp` via `<carlos:encode context="htmlAttribute"/>` / `SafeEncode.forHtmlAttribute()`, and replace `this.o_samp.innerHTML = ...` in `picker.js:34` with safe DOM node construction using `textContent`.
- **Verification:** JUnit 5 test covering `fr`/`es`/`pt_BR`/`pl` locales confirming `GET` mutations are rejected with `405`, plus `scripts/lint/check-encoder-null-safety.sh`.

### Task 1.3 (`M3`): Enforce authenticated author/sender identity in Tickler REST comments & Messenger demographic session setup
- **Files:**
  - Modify: `src/main/java/io/github/carlos_emr/carlos/webserv/rest/TicklerWebService.java` (L407–416)
  - Modify: `src/main/java/io/github/carlos_emr/carlos/managers/TicklerManagerImpl.java` (L521–536)
  - Modify: `src/main/java/io/github/carlos_emr/carlos/messenger/pageUtil/MsgDisplayDemographicMessages2Action.java` (L165–198)
- **Changes:**
  1. In `TicklerWebService.updateTickler()`, pass `getLoggedInInfo().getLoggedInProviderNo()` to `ticklerManager.addComment(...)`, ignoring client-supplied `c.get("providerNo")`.
  2. In `TicklerManagerImpl.addComment()`, default/enforce `provider` from `loggedInInfo.getLoggedInProviderNo()` and remove the raw clinical `message` string from `LogAction.addLogSynchronous` (L534), logging only the tickler ID.
  3. In `MsgDisplayDemographicMessages2Action`, ignore `request.getParameter("userName")` and resolve the authenticated provider's display name from `ProviderManager2` (matching `MsgDisplayMessages2Action:205`).
- **Verification:** Unit tests confirming forged `providerNo` in `/tickler/update` JSON is ignored, audit log contains no comment body, and `?userName=...` on fresh sessions cannot spoof `msgSessionBean.userName`.

### Task 1.4 (`M4`): Require clinical privilege, authenticated provider identity & bounded cache on `NotesService` editing locks
- **Files:**
  - Modify: `src/main/java/io/github/carlos_emr/carlos/webserv/rest/NotesService.java` (L1929–2046)
- **Changes:**
  1. Enforce `_eChart` / `_casemgmt.notes` write (for set/remove) and read (for check) privileges via `SecurityInfoManager` on `setEditingNoteFlag`, `checkEditNoteNew`, and `removeEditingNoteFlag`.
  2. Derive the acting provider strictly from `getLoggedInInfo().getLoggedInProviderNo()` instead of `@QueryParam("userId")`.
  3. Validate `noteUUID` format (length/character bounds) and replace the unbounded `ConcurrentHashMap` with a bounded Caffeine cache (`maximumSize` + `expireAfterWrite(6, MINUTES)`).
- **Verification:** Unit tests verifying unauthorized roles receive 403, another clinician's lock cannot be removed by supplying their `userId`, and cache entries expire cleanly.

---

## PR 2 · Output Encoding & XSS Hardening (`M6`, `L3`, `L4`, `L5`)

### Task 2.1 (`M6`, `L3`): Context-encode remaining unencoded outputs across five clinical/schedule JSPs
- **Files:**
  - Modify: `src/main/webapp/WEB-INF/jsp/appointment/printappointment.jsp` (L48–57, L65–72)
  - Modify: `src/main/webapp/WEB-INF/jsp/provider/appointmentprovideradminmonth.jsp` (L611–613, L626–629, L638–640, L729, L736, L751–753)
  - Modify: `src/main/webapp/WEB-INF/jsp/provider/UserPreferences.jsp` (L170)
  - Modify: `src/main/webapp/WEB-INF/jsp/encounter/oscarMeasurements/TemplateFlowSheetPage.jspf` (L1027, L1038)
  - Modify: `src/main/webapp/WEB-INF/jsp/oscarResearch/oscarDxResearch/currentCodeList.jsp` (L84)
  - Modify: `src/main/webapp/WEB-INF/jsp/appointment/addappointment.jsp` (L1312) and `editappointment.jsp` (L1136) (`L3`)
- **Changes:**
  1. `printappointment.jsp`: Null-coalesce `prop.getValue()` with `StringUtils.noNull(...)` (eliminating NPE on null property values) and wrap `defaultPrinterNameAppointmentReceipt` in `<carlos:encode value="..." context="html"/>`.
  2. `appointmentprovideradminmonth.jsp`: Encode `mygroup_no`, provider name/no, `strHolidayName`, and `date.getHour()` with `SafeEncode.forHtmlContent()` / `SafeEncode.forHtmlAttribute()` as appropriate.
  3. `UserPreferences.jsp:170`: Encode `loggedInInfo.getLoggedInProvider().getFormattedName()` with `<carlos:encode context="html"/>`.
  4. `TemplateFlowSheetPage.jspf:1027,1038`: Guard `arr.length > 0` and encode `arr[0].getGenericName()` and `pres.getBrandName()` with `SafeEncode.forHtmlContent()`.
  5. `currentCodeList.jsp:84`: Encode `desc` with `<carlos:encode context="html"/>`.
  6. `addappointment.jsp:1312` & `editappointment.jsp:1136` (`L3`): Encode `${carlos:forHtmlAttribute(reason.id)}` and `${carlos:forHtmlAttribute(reason.value)}`.

### Task 2.2 (`L4`): Enforce URL scheme allowlist on provider quick links
- **Files:**
  - Modify: `src/main/java/io/github/carlos_emr/carlos/web/admin/ProviderPreferencesUIBean.java` (L344–356)
  - Modify: `src/main/webapp/WEB-INF/jsp/provider/appointmentFormsLinks.jspf` (L86–113)
- **Changes:**
  1. Validate quick-link URLs on save in `ProviderPreferencesUIBean.addQuickLink()` and on render in `appointmentFormsLinks.jspf` to allow only `http://`, `https://`, or safe relative paths (`/`), rejecting `javascript:` / `data:` / `vbscript:` schemes.

### Task 2.3 (`L5`): Retire or harden `500.jsp` / `log_error.jspf`
- **Files:**
  - Modify: `src/main/webapp/WEB-INF/classes/struts-prescription.xml` (L49–52)
  - Modify: `src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxSearchDrug2Action.java` (L201, L221)
  - Modify or remove: `src/main/webapp/WEB-INF/jsp/error/500.jsp` and `log_error.jspf`
- **Changes:**
  1. Replace the `error -> 500.jsp` result in `struts-prescription.xml` with `errorpage.jsp` (or JSON error response matching `writeSearchError()`).
  2. Set `response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR)` if `500.jsp` is retained, remove raw HTML printing of `errorUri` and stack trace frames from `log_error.jspf`, and sanitize `errorUri` with `LogSafe.sanitize()` before logging.
- **Verification (PR 2):** Run `scripts/lint/check-encoder-null-safety.sh`, update `src/test/resources/policy/jsp-raw-scriptlet-baseline.txt` if counts decrease, and add unit tests for quick-link URL validation and `RxSearchDrug2Action` error status.

---

## PR 3 · Clinical Notes, Schedule Privacy & File/Backup Hygiene (`M5`, `M7`, `M9`, `M10`, `M11`, `L1`, `L2`)

### Task 3.1 (`M5`): Filter group notes by reporter role and gate `eform`/`invoice` entries in `DefaultNoteService.findNotes()`
- **Files:**
  - Modify: `src/main/java/io/github/carlos_emr/carlos/casemgmt/service/impl/DefaultNoteService.java` (L136–212, L299–340)
- **Changes:**
  1. Filter loaded `groupNotes` against the viewer's active CAISI roles matching `note.getReporter_caisi_role()` (aligning with `CaseManagementView2Action.canExpandGroupNote`) and facility rules, and null-guard `findNote(...)`.
  2. Gate `eform` and Ontario `invoice` timeline queries on patient-scoped `_eform r` and `_billing r` via `SecurityInfoManager`.

### Task 3.2 (`M7`): Enforce team, multi-site & group-restriction checks on single-provider monthly schedule queries
- **Files:**
  - Modify: `src/main/webapp/WEB-INF/jsp/provider/appointmentprovideradminmonth.jsp` (L602–615, L686–713)
- **Changes:**
  1. Filter the `_team_schedule_only` provider dropdown (L607) to `providerDao.getProvidersInTeam(...)` plus `curUser_no`.
  2. In the single-provider `else` branch (L706–713), verify `providerview` is permitted under `isTeamOnly`, `siteProviderNos` (when multi-site/site privacy applies), and `viewerRestrictions`, defaulting to `curUser_no` or HTTP 403 if disallowed.

### Task 3.3 (`M9`, `L1`): Eliminate eForm temp PDF leaks, restore `Cache-Control: no-store`, and use `0600` temp files
- **Files:**
  - Modify: `src/main/java/io/github/carlos_emr/carlos/eform/actions/AddEForm2Action.java` (L548–555, L685–696)
  - Modify: `src/main/java/io/github/carlos_emr/carlos/form/pdfservlet/FrmPDFServlet.java` (L223, L230, L236, L248)
  - Modify: `src/main/java/io/github/carlos_emr/carlos/form/pdfservlet/FrmCustomedPDFServlet.java` (L487)
  - Modify: `src/main/java/io/github/carlos_emr/carlos/lab/ca/all/pageUtil/PrintLabs2Action.java` (L108)
  - Modify: `src/main/java/io/github/carlos_emr/carlos/form/pageUtil/FrmXmlUpload2Action.java` (L112)
- **Changes:**
  1. In `AddEForm2Action`, wrap both `renderEFormPacketWithCompleteness()` and `renderEFormWithAttachments()` in `try { ... } finally { Files.deleteIfExists(path); }`.
  2. Replace `res.setHeader("Cache-Control", "max-age=0")` in `FrmPDFServlet` and `FrmCustomedPDFServlet` with `no-store, no-cache, must-revalidate` + `Pragma: no-cache`.
  3. Replace `File.createTempFile(...)` in `FrmPDFServlet`, `PrintLabs2Action`, and `FrmXmlUpload2Action` with `PathValidationUtils.createSecureTempFile(...)`.

### Task 3.4 (`M10`): Harden `DelImage2Action`, add queue authorization to `AddEditDocument2Action`, and restore `DocumentUpload2Action` preference dispatch
- **Files:**
  - Modify: `src/main/java/io/github/carlos_emr/carlos/eform/actions/DelImage2Action.java` (L83–105)
  - Modify: `src/main/java/io/github/carlos_emr/carlos/documentManager/actions/AddEditDocument2Action.java` (L284–294)
  - Modify: `src/main/java/io/github/carlos_emr/carlos/documentManager/actions/DocumentUpload2Action.java` (L98–100, L622, L694–712)
- **Changes:**
  1. `DelImage2Action`: Validate `imgname` with `PathValidationUtils.validatePathComponent(imgname, "filename")`, require `Files.isRegularFile(imagePath, LinkOption.NOFOLLOW_LINKS)`, and acquire `EFormImagePublicationLock` around deletion.
  2. `AddEditDocument2Action.html5MultiUpload`: Validate `queue` via `IncomingDocumentCapacityResponse.requireQueueAccess(...)` and confirm queue existence before linking or saving `preferredQueue` in session.
  3. `DocumentUpload2Action`: Dispatch `setUploadDestination` and `setUploadIncomingDocumentFolder` (POST-only, `_edoc w`) from `execute()`, and remove legacy `@StrutsParameter` annotations from upload file/metadata setters.

### Task 3.5 (`M11`, `L2`): Harden `BackupDownload` directory resolution & audit trail; fix `ManageFaxes2Action` end-of-day window
- **Files:**
  - Modify: `src/main/java/io/github/carlos_emr/carlos/util/BackupDownload.java` (L51, L82–88)
  - Modify: `src/main/java/io/github/carlos_emr/carlos/fax/admin/ManageFaxes2Action.java` (L330–346)
- **Changes:**
  1. `BackupDownload`: Resolve directory exclusively from `CarlosProperties.getInstance().getProperty("backup_path")` (fail closed with 500/404 if unconfigured — never read `session.getAttribute("backupfilepath")` or default to `/home/mysql/`), and write a `LogAction.addLogSynchronous` audit record before streaming.
  2. `ManageFaxes2Action`: Replace `Calendar.HOUR` / `Calendar.MILLISECOND = 59` with `Calendar.HOUR_OF_DAY = 23`, `Calendar.MINUTE = 59`, `Calendar.SECOND = 59`, `Calendar.MILLISECOND = 999`.
- **Verification (PR 3):** Unit tests for `DefaultNoteService`, `AddEForm2Action` temp cleanup, `DelImage2Action` rejecting `x/` and directories, `AddEditDocument2Action` queue denial, `DocumentUpload2Action` method dispatch, `BackupDownload` audit + ignored session attr, and `ManageFaxes2Action` `23:59:59.999` boundary.

---

## PR 4 · Demographics, Phone Review & Quick-Booking Scheduling Correctness (`M16`, `M17`, `M18`, `M19`)

### Task 4.1 (`M16`): Eliminate loop state leakage and NPEs in `Contact2Action.fillContactNames()`
- **Files:**
  - Modify: `src/main/java/io/github/carlos_emr/carlos/commn/web/Contact2Action.java` (L1270–1358)
- **Changes:**
  1. Move `ContactSpecialty specialty = null;` and `String providerFormattedName = "";` inside `for (DemographicContact c : contacts)`.
  2. Add null guards before dereferencing lookups from `demographicDao`, `contactDao`, and `professionalSpecialistDao`.

### Task 4.2 (`M17`): Stop overwriting `patientStatusList` in `DemographicService.getBasicDemographicData()`
- **Files:**
  - Modify: `src/main/java/io/github/carlos_emr/carlos/webserv/rest/DemographicService.java` (L560–578)
- **Changes:**
  1. Allocate a distinct `List<StatusValueTo1> rosterStatusValues = new ArrayList<>()` instead of calling `statusValueTo1s.clear()` on the list already stored in `result.setPatientStatusList(...)`.

### Task 4.3 (`M18`): Fix quick-booking availability math in Master Record (`edit-view.jsp`)
- **Files:**
  - Modify: `src/main/webapp/WEB-INF/jsp/demographic/edit-view.jsp` (L874–946)
- **Changes:**
  1. Skip days where `timecode.isEmpty()` before dividing `1440 / timecode.length()`.
  2. Exclude `"D"`, `"CS"`, and `"CV"` alongside `"N"` and `"C"` when querying blocking appointments.
  3. Fix contiguity bounds check to `if ((i + n) >= schedArr.length || schedArr[i + n] != 1) { enoughRoom = false; break; }`.
  4. Compute `int endTotalMins = i * timecodeInterval + timecodeInterval - 1;`, deriving `endHour = endTotalMins / 60` and `endMin = endTotalMins % 60` so minutes never exceed `59`.

### Task 4.4 (`M19`): Filter `TABLE_TYPE = 'BASE TABLE'` in `PhoneReviewDao.Reader`
- **Files:**
  - Modify: `src/main/java/io/github/carlos_emr/carlos/phone/review/PhoneReviewDao.java` (L90–105)
- **Changes:**
  1. Join `information_schema.COLUMNS` with `information_schema.TABLES` on `TABLE_SCHEMA` and `TABLE_NAME` with `t.TABLE_TYPE = 'BASE TABLE'` (matching `PhoneStorageCheck` and `ConversionSchema`).
- **Verification (PR 4):** Unit tests for multi-contact `fillContactNames`, `getBasicDemographicData` distinct status lists, quick-booking hour-carry/boundary/empty-timecode helper, and `PhoneReviewDao.Reader` with a case-colliding SQL view.

---

## PR 5 · Billing, Reporting & Clinical Workflow Correctness (`M20`, `M21`, `M22`, `M23` clinical, `L6`, `L9`, `L10`, `L12`)

### Task 5.1 (`M20`): Preserve BC private fee schedule price in `BillingReProcessBill2Action`
- **Files:**
  - Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/bc/pageUtil/BillingReProcessBill2Action.java` (L353–386)
- **Changes:**
  1. Track whether the private fee schedule override at L356 was applied; when applied, do not overwrite `billingServicePrice` with `request.getParameter("billingAmount")`.
  2. Parse monetary amounts directly via `new BigDecimal(codePrice.trim()).setScale(2, RoundingMode.HALF_UP)` instead of `Double.parseDouble`.

### Task 5.2 (`M21`): Fix Ontario billing correction null `submit` rollback, empty `paymentTypes`, and stale `correctionModel`
- **Files:**
  - Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/service/BillingCorrectionService.java` (L405–411, L488–493)
  - Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/web/UpdateBillingOnCorrection2Action.java` (L106–110)
  - Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/on/web/AddThirdPartyPayment2Action.java` (L133–142)
- **Changes:**
  1. Replace `request.getParameter("submit").equals(...)` with `"Save&Correct Another".equals(request.getParameter("submit"))`, and guard `!paymentTypes.isEmpty()` before `paymentTypes.get(0)`.
  2. Re-assemble `correctionModel` *after* the DB transaction commits on results forwarding back to `billingONCorrection.jsp` so rendered totals and `correctionVersion` reflect committed state.

### Task 5.3 (`M22`, `L10`): Transactional atomicity, `eft_latest` reset, null guard & write check in `EFormReportTool`
- **Files:**
  - Modify: `src/main/java/io/github/carlos_emr/carlos/managers/EFormReportToolManagerImpl.java` (L60, L122–208)
  - Modify: `src/main/java/io/github/carlos_emr/carlos/commn/dao/EFormReportToolDaoImpl.java` (L88–111)
- **Changes:**
  1. Restore `@Transactional` on `EFormReportToolManagerImpl`, change `populateReportTable` privilege check from `"r"` to `"w"` (`L10`), and guard `if (eft != null)` in `remove()`.
  2. In `EFormReportToolDaoImpl.markLatest()`, execute `UPDATE <table> SET eft_latest = 0` before setting `eft_latest = 1` per demographic, and guard `!idList.isEmpty()`.

### Task 5.4 (`M23` clinical, `L6`, `L9`, `L12`): Flowsheet, Prevention, Rx, BC Lab & Dashboard cleanups
- **Files:**
  - Modify: `src/main/java/io/github/carlos_emr/carlos/flowsheet/Flowsheet2Action.java` (L414) — change `v.getMaxValue() != null` to `v.getMinValue() != null`.
  - Modify: `src/main/java/io/github/carlos_emr/carlos/encounter/oscarMeasurements/MeasurementTemplateFlowSheetConfig.java` (L399) — change `fs.setEnabled(false)` to `fs.setEnabled(true)`.
  - Modify: `src/main/java/io/github/carlos_emr/carlos/managers/PreventionManagerImpl.java` (L78, L155–165) — publish `preventionTypeList` via immutable `AtomicReference<List<String>>` and return a defensive `new ArrayList<>(snapshot)`.
  - Modify: `src/main/java/io/github/carlos_emr/carlos/prescript/pageUtil/RxSessionBean.java` (L507) — replace `workingAllergyWarnings.contains(atccode)` with `workingAllergyWarnings.containsKey(atccode)`.
  - Modify: `src/main/java/io/github/carlos_emr/carlos/managers/RxManagerImpl.java` (L107–113) (`L9`) — narrow `try/catch` to `Enum.valueOf(...)` catching only `IllegalArgumentException | NullPointerException` so `AccessDeniedException` propagates intact.
  - Modify: `src/main/webapp/WEB-INF/jsp/lab/CA/BC/report.jsp` (L82–91) — persist `messageDao.merge(h)` in the `cmd_save` branch.
  - Modify: `src/main/java/io/github/carlos_emr/carlos/managers/DashboardManagerImpl.java` (L186) (`L6`) — fix `READ` -> `WRITE` (and throw `SecurityException`) or remove unused `toggleIndicatorActive` / `toggleStatus` after verifying zero external callers.
  - Verify only (`L12`): Confirm Flyway `V1.0.12__portable_billing_filename_unique_indexes.sql` covers `billing_on_diskname` and `billing_on_filename` unique indexes; leave frozen `database/mysql/updates/update-2026-05-03-billing-disk-filename-unique.sql` untouched.
- **Verification (PR 5):** Targeted JUnit 5 unit tests for every defect above (`BillingReProcessBill2Action`, `BillingCorrectionService`, `EFormReportToolManagerImpl`, `Flowsheet2Action`, `MeasurementTemplateFlowSheetConfig`, `PreventionManagerImpl`, `RxSessionBean`, `RxManagerImpl`, `DashboardManagerImpl`).

---

## PR 6 · Integrations, Core Utilities, HL7 A04 & MCEDT (`M12`, `M13`, `M14`, `M15`, `M24`, `L7`, `L8`, `L11`)

### Task 6.1 (`M12`): XML-safe SOAP construction, HTTP timeouts & null safety in `OntarioMD`
- **Files:**
  - Modify: `src/main/java/io/github/carlos_emr/carlos/utility/OntarioMD.java` (L67–91)
  - Modify: `src/main/webapp/WEB-INF/jsp/common/OntarioMDRedirect.jsp` (L67–68)
- **Changes:**
  1. Build the SOAP envelope with DOM (`XmlUtils.newDocument` + `createTextNode`) or `SafeEncode.forXmlContent(...)`.
  2. Configure explicit connect and response timeouts via `RequestConfig`.
  3. Return a non-null empty map on error (or handle `loginCreds == null` gracefully in `OntarioMDRedirect.jsp`).

### Task 6.2 (`M13`): ThreadLocal DB cleanup & safe class inspection in `OscarJobUtils`
- **Files:**
  - Modify: `src/main/java/io/github/carlos_emr/carlos/commn/jobs/OscarJobUtils.java` (L60–85, L185–186)
- **Changes:**
  1. Wrap the scheduled `OscarRunnable` in `try { oscarRunnableInstance.run(); } finally { DbConnectionFilter.releaseAllThreadDbResources(); }`.
  2. Load candidate job classes with `Class.forName(className, false, OscarJobUtils.class.getClassLoader())` and check `OscarRunnable.class.isAssignableFrom(clazz) && !clazz.isInterface() && !Modifier.isAbstract(clazz.getModifiers())` before initialization.

### Task 6.3 (`M14`): Fix HL7 ADT A04 attending doctor name, timestamp format & atomic file creation
- **Files:**
  - Modify: `src/main/java/io/github/carlos_emr/carlos/commn/hl7/v2/HL7A04Data.java` (L196–204, L239–247, L381–388)
- **Changes:**
  1. Swap PV1-7 assignments: `getFamilyName()` <- `familyDoctorLastName`, `getGivenName()` <- `familyDoctorFirstName`.
  2. Replace `kk` with `HH` (00–23), add a unique suffix (UUID/atomic counter) to `MSH-10` and `fileName`, write with `StandardOpenOption.CREATE_NEW` + `StandardCharsets.UTF_8`, and log failures via `LogSafe.exceptionTrace(e)`.

### Task 6.4 (`M15`): Remove double XML encoding in `JDBCUtil.toDocument()`
- **Files:**
  - Modify: `src/main/java/io/github/carlos_emr/carlos/util/JDBCUtil.java` (L104–116)
- **Changes:**
  1. Pass `Objects.toString(Misc.getString(rs, i), "")` directly into `doc.createTextNode(...)` on L113 (removing `Encode.forXml`), and route any non-NCName `columnName` to `<Column name="...">` instead of calling `doc.createElement(Encode.forXml(columnName))`.

### Task 6.5 (`M24`, `L11`): MCEDT password rotation, delegate cache concurrency, pagination & JSP fixes
- **Files:**
  - Modify: `src/main/java/io/github/carlos_emr/carlos/integration/mcedt/mailbox/User2Action.java` (L72–88)
  - Modify: `src/main/java/io/github/carlos_emr/carlos/integration/mcedt/DelegateFactory.java` (L58–105)
  - Modify: `src/main/java/io/github/carlos_emr/carlos/integration/mcedt/mailbox/Info2Action.java` (L201–217)
  - Modify: `src/main/webapp/WEB-INF/jsp/mcedt/updateUpload.jsp` (L86–89)
  - Modify: `src/main/webapp/WEB-INF/jsp/mcedt/mailbox/autoDownload.jsp` (L195) (`L11`)
- **Changes:**
  1. Call `DelegateFactory.refreshDelegates()` from `User2Action.changePassword()` after persisting the password; encrypt `MCEDT_ACCOUNT_PASSWORD` at rest (or migrate via existing secret storage) with transparent read compatibility for legacy rows.
  2. Replace `DelegateFactory.edtDelegates` `HashMap` with `ConcurrentHashMap`, use `computeIfAbsent`, and remove `System.gc()`.
  3. Fix `Info2Action.changeDisplay()` to `if (prvStatus == null || !prvStatus.equalsIgnoreCase(currStatus))` so changing status resets to page 1 while paging within the same status advances normally.
  4. Populate `value="${carlos:forHtmlAttribute(resourceId)}"` on `updateUpload.jsp:88` and replace `resourceID == "0"` with `"0".equals(resourceID)` on `autoDownload.jsp:195`.

### Task 6.6 (`L7`, `L8`): Retire/harden unused `Doc2PDF` HTTP fetch helpers & constant-time legacy SHA-1 check
- **Files:**
  - Modify: `src/main/java/io/github/carlos_emr/carlos/util/Doc2PDF.java` (L193–218, L344–472) (`L7`)
  - Modify: `src/main/java/io/github/carlos_emr/carlos/utility/password/Deprecated_SHA_PasswordEncoder.java` (L76–106) (`L8`)
- **Changes:**
  1. `Doc2PDF`: Remove dead `parseJSP2PDF`/`openValidatedInternalFetch`/`GetInputFromURI` (plus their obsolete test if unreferenced) — or if retained, wrap `BufferedInputStream` in try-with-resources, set `conn.setInstanceFollowRedirects(false)`, and reject `;` path parameters before normalization.
  2. `Deprecated_SHA_PasswordEncoder`: Compare digests via `MessageDigest.isEqual(...)` with explicit `StandardCharsets.UTF_8` bytes.
- **Verification (PR 6):** Unit tests for `OntarioMD`, `OscarJobUtils`, `HL7A04Data`, `JDBCUtil` round-trip with `&`/`<`/`>`/`'` on ordinary columns, `DelegateFactory`/`Info2Action`, `Doc2PDF`, and `Deprecated_SHA_PasswordEncoder`.

---

## PR 7 · CAISI / PMmodule Containment (`M8`, `M23` PMmodule items — Coordinate with #7211 / #7238)

> **Coordination Gate:** Check #7211 (`Force caisi=off`) and #7238 (`Retire CAISI, PMmodule & Facility`) before implementing. If #7238 merges first and removes these files, verify removal and close PR 7 as superseded.

### Task 7.1 (`M8`): Facility/domain scoping & session program validation
- **Files:**
  - Modify: `src/main/java/io/github/carlos_emr/carlos/PMmodule/web/admin/ProgramManager2Action.java` (L415–423, L518–663, L1453–1465)
  - Modify: `src/main/java/io/github/carlos_emr/carlos/PMmodule/web/admin/ProgramManagerView2Action.java` (L120–308)
  - Modify: `src/main/webapp/WEB-INF/jsp/provider/providercontrol.jsp` (L56–63)
  - Modify: `src/main/webapp/WEB-INF/jsp/provider/providerupdatepreference.jsp` (L114–117)
- **Changes:**
  1. Scope non-admin `ProgramManager2Action.list()` (even when `searchStatus` is non-empty), `ProgramManager2Action` mutations, and `ProgramManagerView2Action` to the caller's facility and `programDomain`.
  2. Validate `case_program_id` in `providerupdatepreference.jsp` (and `CURRENT_PROGRAM_ID` in `providercontrol.jsp`, moved after authz checks) against the provider's active `programDomain` in the current facility.

### Task 7.2 (`M23` PMmodule): Fix service-restriction expiry tautology & waitlist positional SQL binding
- **Files:**
  - Modify: `src/main/java/io/github/carlos_emr/carlos/PMmodule/service/ClientRestrictionManagerImpl.java` (L56, L69, L82, L95, L108)
  - Modify: `src/main/java/io/github/carlos_emr/carlos/PMmodule/dao/WaitlistDaoImpl.java` (L128–158)
- **Changes:**
  1. Replace `pcr.getEndDate().getTime() <= pcr.getEndDate().getTime()` with `asOfDate.getTime() <= pcr.getEndDate().getTime()` (with null checks).
  2. Build dynamic positional placeholders (`"?" + paramIndex`) matching the bound indices in `WaitlistDaoImpl`.

---

## PR 8 · O19 Migration Manifest, Debian `postrm` & Maintainer CI Follow-Up (`M25`, `M26`)

### Task 8.1 (`M25`): Fix O19 property classification & Debian `postrm` `CARLOS_DB_NAME` ordering
- **Files:**
  - Modify: `scripts/migration/o19/overrides_props.py` (L150–153, L384–396)
  - Regenerate: `debian/assets/o19-manifest/o19map_props.json` and `debian/assets/o19-manifest/o19_preflight.json`
  - Modify: `debian/carlos-emr.postrm` (L95, L218–229)
- **Changes:**
  1. Classify `PGP_BIN`, `PGP_CMD`, and `PGP_ENV` as `{"d": "deploy-owned"}` in `overrides_props.py` (keeping `PGP_KEY` as `carry-secret`), and add explicit `{"d": "carry"}` entries for the 5 live CARLOS properties (`consultation_indivica_attachment_enabled`, `health_tracker`, `eform_generator_indivica_print_enabled`, `eform_generator_indivica_fax_enabled`, `eform_generator_indivica_signature_enabled`). Regenerate the manifest JSONs and run the O19 manifest test suite.
  2. In `debian/carlos-emr.postrm`, extract `O19_DBNAME` from `${CONF_DIR}/carlos-emr.env` **before** line 95 (`rm -f "${CONF_DIR}/carlos-emr.env"`), and add a shell test covering custom `CARLOS_DB_NAME` during `purge`.

### Task 8.2 (`M26` — Maintainer-Applied `.github/workflows/` Patch): CI Token, Fork SARIF & DCO Comment Hardening
- **Files (maintainer-owned):**
  - `.github/workflows/dependency-submission.yml` (L57–83): Add `persist-credentials: false` to `actions/checkout` and move `contents: write` to job scope (top-level `contents: read`).
  - `.github/workflows/semgrep.yml` (L171, L178): Add `&& (github.event_name != 'pull_request' || github.event.pull_request.head.repo.fork == false)` to both `upload-sarif` steps (matching `pmd.yml:142` and `spotbugs.yml:163`).
  - `.github/workflows/dco-check.yml` (L467, L523): Restrict both `jq` comment queries to `select(.user.login == "github-actions[bot]" and ((.body // "") | contains("<!-- dco-check-failed -->")))`.

---

## Acceptance Checklist

- [ ] PR 1 merged (`M1`, `M2`, `M3`, `M4`) with JUnit 5 tests green
- [ ] PR 2 merged (`M6`, `L3`, `L4`, `L5`) with encoder lint & baseline green
- [ ] PR 3 merged (`M5`, `M7`, `M9`, `M10`, `M11`, `L1`, `L2`) with unit/integration tests green
- [ ] PR 4 merged (`M16`, `M17`, `M18`, `M19`) with unit tests green
- [ ] PR 5 merged (`M20`, `M21`, `M22`, `M23` clinical, `L6`, `L9`, `L10`, `L12` verified) with unit tests green
- [ ] PR 6 merged (`M12`, `M13`, `M14`, `M15`, `M24`, `L7`, `L8`, `L11`) with unit tests green
- [ ] PR 7 merged or closed as superseded by #7238 (`M8`, `M23` PMmodule)
- [ ] PR 8 merged (`M25`) and maintainer workflow patch applied (`M26`)
