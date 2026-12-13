# Main Branch Code Review Remediation Plan — Full Validated Findings (`C1`–`C4`, `H1`–`H28`, `M1`–`M26`, `L1`–`L12`)

> **Baseline commit:** `f392bd759` (`main`, 2026-12-13)
> **Scope:** Complete remediation plan for all adversarially validated findings from the 12-agent review of `main`: **4 Critical (`C1`–`C4`)**, **28 High groups (`H1`–`H28`, 40 items)**, **26 Medium (`M1`–`M26`)**, and **12 Low / defense-in-depth (`L1`–`L12`)**.
> **Tracking Issue:** https://github.com/carlos-emr/carlos/issues/7239

**Goal:** Remediate every validated Critical, High, Medium, and Low defect on `main` across **14 priority-ordered, independently reviewable pull requests** (plus maintainer-applied `.github/workflows/` patches), with targeted JUnit 5, shell, and Playwright verification for every fix.

**Architecture:** Fixes are ordered strictly by risk tier (`P0` Critical/Clinical Safety → `P1` High Security/Auth/XSS/Transport/Infra → `P2` Medium & Low Correctness/Hardening) and grouped by subsystem so security boundaries can be reviewed independently of clinical correctness and packaging changes. Every fix reuses CARLOS's canonical primitives: `PatientRecordAccess` / `PatientApiAccess` (`isAllowedAccessToPatientRecord`), `SafeEncode` / `<carlos:encode>`, `PathValidationUtils`, `LogSafe`, `HttpMethodGuardFilter`, and `ImportZipInputStream`.

**Tech Stack:** Java 25, Spring 7.0.11, Spring Security 7.1.3, Struts 7.5.1, Hibernate 7.2.7, Apache CXF, Jakarta Servlet/JSP, Caffeine 3.3.1, Maven 3, JUnit 5, Mockito, AssertJ, Python 3 (O19 manifests), POSIX shell (Debian packaging), GitHub Actions.

---

## Global Constraints

1. **No PHI in logs, errors, or audit descriptions:** Never log clinical notes, comments, MRNs, HINs, patient names, or raw exception messages that may echo PHI; use fixed client-facing refusal strings and `LogSafe.sanitize()` / `LogSafe.exceptionTrace()`.
2. **CARLOS null-safe encoding wrappers only:** Use `<carlos:encode value="..." context="..."/>`, `${carlos:forHtmlAttribute(...)}`, or `SafeEncode.forXxx(...)` — never `<e:forXxx>` or raw `Encode.forXxx(...)`.
3. **Patient-record lockout boundary:** `SecurityInfoManager.hasPrivilege(info, "<module>", right, demoNo)` checks `<module>$<demoNo>` only and does **not** evaluate `_demographic$<demoNo>` or `_eChart$<demoNo>`. All patient-bound reads/writes must enforce `PatientRecordAccess.require()` / `PatientApiAccess.require()` (which check both module privilege and `isAllowedAccessToPatientRecord()`).
4. **CAISI / PMmodule coordination (#7211, #7238):** PR 13 overlaps retirement PR #7238. Note that **`H17` (`ClientManager2Action`) has no `isProgramsEnabled()` gate** (reachable even under default `program=off`) and **`H16` (`StaffManager2Action`) allows facility self-escalation** — if #7238 will not merge immediately, patch `H16`/`H17` promptly; otherwise verify full removal when #7238 lands.
5. **Frozen SQL update scripts (`L12`):** Do not modify historical files under `database/mysql/updates/`; confirm Flyway `V1.0.12__portable_billing_filename_unique_indexes.sql` supersedes `L12`.
6. **`.github/**` workflow ownership (`H28.10`, `M26`):** Workflow edits belong to repository maintainers; supply exact patches for maintainer application.
7. **Verification discipline:** Every PR uses Conventional Commits with DCO sign-off (`Signed-off-by`), preserves copyright headers, passes targeted JUnit 5 tests (`mvn test -Dtest=...`), runs `scripts/lint/check-encoder-null-safety.sh` for JSP edits, and passes `mvn test-compile`.

---

## Workstream Overview (Priority Order)

| Priority | Workstream | Findings Covered | Target Subsystem |
| --- | --- | --- | --- |
| **P0** | **PR 1** | `C1`, `H11` | OAuth 1.0a token-binding consent bypass & `demographics/{id}?includes[]=` scope bypass |
| **P0** | **PR 2** | `C2`, `H28.3`, `H28.4`, `H28.5` | Annual review/antenatal XML overwrite + XSS, antenatal BMI formula, prevention stop-signs & HRM auto-routing |
| **P0** | **PR 3** | `C3`, `C4`, `H8`, `H9`, `M5` | Chart/note program-domain, CAISI role, facility isolation & chart printing |
| **P1** | **PR 4** | `H1`, `H2`, `H3`, `H4`, `H5`, `H6`, `H7` | Inbox/DOC/queue RBAC, `importEconsult` overwrite, `CombinePDF`, signed-note escalation & legacy encounter views |
| **P1** | **PR 5** | `H10`, `H12`, `H13`, `H14`, `H15`, `H18`, `H19`, `H20` | Systemic patient-record lockout (`isAllowedAccessToPatientRecord`) & object-level authz sweep |
| **P1** | **PR 6** | `H21`, `H22`, `H23`, `H24`, `H25` | MFA lockout/TOTP replay, PIN hashing, `XforwardHeaderFilter`, SOAP `BookingWs` & wet-signature isolation |
| **P1** | **PR 7** | `H26`, `M6`, `L3`, `L4`, `L5` | High/Medium/Low XSS (`boxover.js`, `LeftNavBarDisplay`, `signatureControl`, `EctDisplayEconsult`, `episodeList`, etc.) & `500.jsp` |
| **P1** | **PR 8** | `H27`, `M1`, `M2`, `M3`, `M4` | GET-CSRF mutations (`AddShortMeasurement`, `DisplayMessages`, `getEReferAttachments`, `ScheduleTemplateCodeSetting`) & author/lock spoofing |
| **P1** | **PR 9** | `H28.1`, `H28.2`, `H28.6`, `H28.7`, `H28.8`, `M7`, `M9`, `M10`, `M11`, `L1`, `L2` | SMTP TLS hostname check, `dhir/submit` Struts stack, HL7 fail-open/PHI logs, zip bomb, `QueueCache`, file/backup hygiene |
| **P2** | **PR 10** | `M16`, `M17`, `M18`, `M19` | Demographics, `PhoneReviewDao` `BASE TABLE` filter & Master Record quick-booking math |
| **P2** | **PR 11** | `M20`, `M21`, `M22`, `M23` (clinical), `L6`, `L9`, `L10`, `L12` | Billing, reporting, flowsheets, Rx, prevention & BC lab correctness |
| **P2** | **PR 12** | `M12`, `M13`, `M14`, `M15`, `M24`, `L7`, `L8`, `L11` | `OntarioMD`, `OscarJobUtils`, `HL7A04Data`, `JDBCUtil`, MCEDT, `Doc2PDF` & legacy SHA comparator |
| **P1/P2** | **PR 13** | `H16`, `H17`, `M8`, `M23` (PMmodule) | PMmodule / CAISI escalation & containment (coordinate with #7211 / #7238) |
| **P1/P2** | **PR 14** | `H28.9`, `H28.10`, `M25`, `M26` | Debian `postinst` manual TLS protection, `postrm`, O19 manifest & maintainer CI supply-chain patches |

---

## P0 · Critical & Clinical-Safety Workstreams

### PR 1 · OAuth 1.0a Token-Binding & Scope Enforcement (`C1`, `H11`)

- **Task 1.1 (`C1`) — Stop overwriting `srt.providerNo` at login/facility selection and reject already-verified request tokens:**
  - **Files:** `src/main/java/io/github/carlos_emr/carlos/login/Login2Action.java` (L1462–1465, L1494, L1507–1527), `src/main/java/io/github/carlos_emr/carlos/login/gate/SelectFacility2Action.java` (L165–168, L181–187), `src/main/java/io/github/carlos_emr/carlos/webserv/oauth/AuthorizeResource.java` (L133–186).
  - **Fix:** Remove `srt.setProviderNo(providerNo); serviceRequestTokenDao.merge(srt);` from both `Login2Action.bindOauthTokenForAuthenticatedSession()` and `SelectFacility2Action.bindRequestToken()` (provider binding already runs atomically in `OscarOAuthDataProvider.finalizeAuthorization()` via `setVerifierIfUnset()` only upon explicit user approval with a valid session nonce). In `AuthorizeResource.showConsent()`, reject any request token where `rt.getVerifier() != null && !rt.getVerifier().isBlank()` with HTTP `409` (`request_token_already_authorized`) before rendering `3rdpartyLogin.jsp`.
  - **Tests:** Add regression tests proving (a) a pre-authorized token cannot be rebound by logging in as a second user (single-facility or multi-facility), (b) `GET /ws/oauth/authorize?oauth_token=<verified>` returns 409, and (c) normal OAuth 1.0a consent still binds the consenting provider upon clicking Authorize.

- **Task 1.2 (`H11`) — Enforce OAuth scopes and `LEGACY_RESTRICTED` boundary on `GET /ws/services/demographics/{id}?includes[]=`:**
  - **Files:** `src/main/java/io/github/carlos_emr/carlos/webserv/oauth/util/OAuthInterceptor.java` (L519–555), `src/main/java/io/github/carlos_emr/carlos/webserv/rest/DemographicService.java` (L313–340, L476–511).
  - **Fix:** In `OAuthInterceptor.enforceScope()`, reject clinical `includes[]` values (`allergies`, `measurements`, `notes`, `medications`) with HTTP `403` (`restricted_endpoint`) in `LEGACY_RESTRICTED` mode; in `SCOPED` mode, propagate granted scopes (or enforce per-category scopes: `allergy.read`, `measurement.read`, `note.read`, `rx.read`) before populating included clinical domains in `DemographicService`.
  - **Tests:** Verify `LEGACY_RESTRICTED` blocks clinical `includes[]` while allowing base demographic reads, and `SCOPED` with only `demographic.read` returns `403 insufficient_scope` when requesting clinical `includes[]`.

---

### PR 2 · Clinical Safety & Decision Planners (`C2`, `H28.3`, `H28.4`, `H28.5`)

- **Task 2.1 (`C2`) — Admin-gate annual review XML editors and encode SAX/planner HTML output:**
  - **Files:** `src/main/java/io/github/carlos_emr/carlos/decision/gate/ViewDecision2Action.java` (L79–103), `src/main/webapp/WEB-INF/classes/struts-clinical.xml` (L69–92), `src/main/webapp/WEB-INF/jsp/decision/annualreview/checklistedit.jsp` (L70–82), `riskedit.jsp` (L68–80), `annualreviewplannerprint.jsp` (L195, L206), `src/main/java/io/github/carlos_emr/carlos/decision/DesAnnualReviewPlannerChecklistHandler.java` (L242–350), `DesAntenatalPlannerChecklistHandler_99_12.java` (L232–340).
  - **Fix:** Extract annual review XML editing into dedicated POST-only Struts2 actions mirroring `SaveAntenatalRiskConfig2Action`: require `_admin w` / `_admin.misc w`, validate XML against a strict element/attribute allowlist with XXE disabled, and write atomically into `DOCUMENT_DIR`. Encode every attribute/character output in both SAX handlers via `SafeEncode.forHtmlContent` / `forHtmlAttribute` / `forJavaScriptAttribute` (allowlisting `<font>` attributes and safe `http:`/`https:`/relative `<a>` URLs). Encode `patientName`, `sex`, and `age` in `annualreviewplannerprint.jsp:195` and enforce `PatientRecordAccess.require()` in `ViewDecision2Action` when `demographic_no` is present.

- **Task 2.2 (`H28.3`) — Fix antenatal BMI formula (`wt / (ht * ht)`):**
  - **Files:** `src/main/webapp/WEB-INF/jsp/decision/antenatal/antenatalplanner.jsp` (L183–188), `antenatalplannerprint.jsp` (L135–169).
  - **Fix:** Replace `Float.parseFloat(wt) / Float.parseFloat(ht) * Float.parseFloat(ht)` with a unit-tested Java helper computing `wt / (ht * ht)` and parsing via `Float.parseFloat` with `NaN`/`Infinite` guards (eliminating the buggy manual `.` character loop).
  - **Tests:** Verify underweight (`48 kg / 1.70 m` -> BMI `16.6` -> risk `97`), normal (`62 kg / 1.70 m` -> BMI `21.5` -> `98`), and high (`85 kg / 1.70 m` -> BMI `29.4` -> `99`).

- **Task 2.3 (`H28.4`) — Fix prevention stop-sign multi-row persistence, cache invalidation & crashes:**
  - **Files:** `src/main/java/io/github/carlos_emr/carlos/managers/PreventionManagerImpl.java` (L359–379, L443–511), `src/main/webapp/WEB-INF/jsp/prevention/PreventionManager.jsp` (L130–211).
  - **Fix:** Concatenate all `hide_prevention_stop_signs` rows in `getDisabledPreventionList()` (and JSP), handle null/empty lists in `getDisabledPreventions()` and `setDisabledPreventions()` without deleting rows before crashing, annotate `setDisabledPreventions()` `@Transactional`, refresh/clear `listMatches` after commit, and route JSP saves through `PreventionManager.setDisabledPreventions()`.

- **Task 2.4 (`H28.5`) — Harden HRM automatic patient matching & fix JAXB log format string:**
  - **Files:** `src/main/java/io/github/carlos_emr/carlos/hospitalReportManager/HRMReportParser.java` (L241–246, L269–303), `src/main/java/io/github/carlos_emr/carlos/commn/dao/DemographicDaoImpl.java` (L1244–1256).
  - **Fix:** Refuse auto-routing when `report.getHCN()` is null/blank or non-alphanumeric; query by exact equality (`=`) rather than SQL `LIKE`; collect all candidates and auto-route **only** when `matches.size() == 1` (leaving ambiguous matches unfiled for manual assignment); log a fixed string + `LogSafe.exceptionTrace(e)` at L245 without concatenating `msg`.

---

### PR 3 · Chart/Note Program-Domain, CAISI Role & Print Isolation (`C3`, `C4`, `H8`, `H9`, `M5`)

- **Task 3.1 (`C3`) — Harden `ConsultationClinicalData2Action` & `PrescriptionManagerImpl.getLongTermDrugs`:**
  - **Files:** `src/main/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/ConsultationClinicalData2Action.java` (L77–307), `src/main/java/io/github/carlos_emr/carlos/managers/PrescriptionManagerImpl.java` (L318–328).
  - **Fix:** Validate canonical positive `demographicNo` in `execute()`, enforce `PatientRecordAccess.require(..., "_con", "r")`, require per-method patient-scoped `_rx r` / `_allergy r` / `_eChart r` + `_casemgmt.notes r` + program-domain + `CaseManagementView2Action.canReadIssueCode()` + `getActiveNotes()` + unconditional `filterNotes()`. Harden `PrescriptionManagerImpl.getLongTermDrugs()` to require patient-scoped `_rx r` + `isAllowedAccessToPatientRecord()`.

- **Task 3.2 (`C4`) — Remove `programId == null / "0"` bypasses of `filterNotes()` across CaseMgmt:**
  - **Files:** `src/main/java/io/github/carlos_emr/carlos/casemgmt/web/CaseManagementView2Action.java` (L1082, L1116–1120, L1177–1266, L1372–1396), `CaseManagementEntry2Action.java` (L907–921, L2510–2514, L3691–3700, L3792–3802).
  - **Fix:** Resolve program via `ChartProgramContext.resolveForPrint(request, loggedInInfo)`, invoke `caseManagementMgr.filterNotes(...)` unconditionally without `if (programId != null && !"0".equals(programId))` guards, and enforce `isClientInProgramDomain`/`isClientReferredInProgramDomain` in `listNotes()`.

- **Task 3.3 (`H8`) — Enforce program-domain, module/CPP privileges & filters on all chart printing:**
  - **Files:** `src/main/java/io/github/carlos_emr/carlos/casemgmt/web/EChartPrint2Action.java` (L123–257), `OscarChartPrinter.java` (L876–948), `CaseManagementEntry2Action.java` (L4304–4318), `RecordUxService.java` (L617–630), `CaseManagementPrint.java` (L368–498), `MeasurementPrint.java` (L82–155).
  - **Fix:** Enforce program-domain access on `/OscarChartPrint`, `CaseManagementEntry?method=print`, and REST `/{id}/print`; null-check `demographic` before headers in `EChartPrint2Action`; gate every printed section on patient-scoped read rights (`_allergy`, `_rx`, `_prevention`, `_tickler`, `_dxresearch`, `_measurement`, `canReadIssueCode`); allowlist `extPrint*` beans; filter `currentIssues` with `filterIssues()`, call `filterNotes()` unconditionally, and exclude locked/archived/`Hide Cpp` notes on `printRx`-only `OMeds`.

- **Task 3.4 (`H9`, `M5`) — Program-domain gates on note writes/locks, ChartSpace CPP blocks, note copy & `DefaultNoteService`:**
  - **Files:** `CaseManagementEntry2Action.java` (L253–332), `ChartSpaceBlockAction.java` (L164–217), `CppNoteBlockLoader.java` (L97–125), `EctIncomingEncounter2Action.java` (L448–458), `DefaultNoteService.java` (L136–340).
  - **Fix:** Add program-domain checks in `requireNoteWriteAccess()`, `ChartSpaceBlockAction` (for `CppNoteBlockLoader`), and `EctIncomingEncounter2Action` (removing the `program_domain.show_echart` exemption for note copies); call `filterNotes()` unconditionally in `CppNoteBlockLoader` and `EctIncomingEncounter2Action`; in `DefaultNoteService.findNotes()`, filter `group_note` by `reporter_caisi_role` + facility rules and gate `eform`/`invoice` entries on patient-scoped `_eform r` / `_billing r`.

---

## P1 · High-Impact Security Workstreams

### PR 4 · Inbox, Document, eConsult & Signed-Note Escalation Fixes (`H1`–`H7`)

- **Task 4.1 (`H1`) — Enforce DOC & non-HL7 lab authorization in inbox mutations:**
  - **Files:** `CommonLabResultData.java` (L566–570, L1000–1023, L1108–1166), `ReportReassign2Action.java`, `SendMostResponProv2Action.java`, `ReportMacro2Action.java`, `ReportStatusUpdate2Action.java` (L178–238).
  - **Fix:** In `routeSelection()`, add an explicit `DOC` branch acquiring the document lock and enforcing `requireStoredDocumentWriteAccess` + `requireQueueAccess` + `expectedPatient` check. In `updateReportChainInTransaction()`, `ReportStatusUpdate2Action.addComment()`, and `fileLabsChecked()`, enforce `requireStoredDocumentWriteAccess` for `DOC` and `LabPatientAccess` + patient-scoped `_lab w` for all non-DOC/non-HRM lab types (including `HL7`, `CML`, `MDS`, `BCP`, `Spire`, `ALPHA`, `TRUENORTH`).

- **Task 4.2 (`H2`) — Prevent arbitrary `DOCUMENT_DIR` overwrite & enforce patient/OAuth scope in `importEconsult`:**
  - **Files:** `ConsultationWebService.java` (L626–641), `ConsultationManagerImpl.java` (L416–436), `OtnEconsultConverter.java` (L43–80), `DocumentManagerImpl.java` (L599–639).
  - **Fix:** Enforce `PatientApiAccess.require` (`_con w` + `_newCasemgmt.documents w`) and OAuth `document.write` scope; generate collision-free filenames via `createUniqueDocumentFile()` (never overwriting files belonging to another demographic) and validate non-null binary content before opening output streams.

- **Task 4.3 (`H3`, `H4`) — Fix queue RBAC caller check (`searchProviderNo`) & `CombinePDF2Action` IDOR:**
  - **Files:** `DmsInboxManage2Action.java` (L865–965), `InboxManagerImpl.java` (L129–188), `CombinePDF2Action.java` (L88–113).
  - **Fix:** Evaluate `_queue.<qid>` against authenticated `loggedInInfo` (never `searchProviderNo`) and filter locked patients in `DmsInboxManage2Action` and `InboxManagerImpl`. In `CombinePDF2Action`, enforce `requireStoredDocumentReadAccess()` per `docNo`, return 400/404 for invalid/missing docs, and remove the `Cache-Control: cache, must-revalidate` / `Pragma: public` overrides.

- **Task 4.4 (`H5`, `H6`, `H7`) — Close signed-note vertical escalations & legacy encounter `_appointment r` exposure:**
  - **Files:** `DbTicklerAdd2Action.java` (L270–305), `HealthTrackerUpdate2Action.java` (L151–183), `HealthTrackerSubmissionService.java` (L122–164), `ViewProviderEncounterPrint2Action.java` (L21–32), `ViewProviderEncounterSingle2Action.java` (L21–32).
  - **Fix:** Require patient-scoped `_eChart w` + `_casemgmt.notes w` (+ `!note-read-only`) before persisting signed `CaseManagementNote` in `DbTicklerAdd2Action` (`writeToEncounter=true`) and `HealthTrackerSubmissionService`. In both legacy encounter gate actions, load `Encounter` and enforce patient-scoped `_eChart r` + `isAllowedAccessToPatientRecord(enc.getDemographicNo())`.

---

### PR 5 · Systemic Patient-Record Lockout & Object-Level AuthZ Sweep (`H10`, `H12`, `H13`, `H14`, `H15`, `H18`, `H19`, `H20`)

- **Task 5.1 (`H10`, `H12` REST) — Enforce `PatientApiAccess.require()` across REST clinical endpoints:**
  - **Files:** `RecordUxService.java` (L365–437 — `getFullSummmary` + 8 aliases), `RxWebService.java` (L412–918 — plus require `"w"` and reload DTO in `recordPrescriptionPrint`), `AllergyManagerImpl.java` (L70–87), `PreventionManagerImpl.java` (L265–276, L514–540), `LabManagerImpl.java` (L101–205), `FormsService.java` (L129–330), `DemographicService.java` (L251–263, L859–870 — plus `"d"` on `DELETE /{id}`), `InboxService.java` (L75–149), `ConsultationWebService.java` (L203–220, L437–453, L602–614) & `ConsultationManagerImpl.java` (L186–223 — enforce `_con r` before `getConsultationCount` and exclude locked patients).

- **Task 5.2 (`H12` Web) — Enforce `PatientRecordAccess.require()` across Web actions & gates:**
  - **Files:**
    - Demographics: `DemographicExtService2Action.java`, `DemographicUpdate2Action.java`, `ViewDemographicAudit2Action.java`, `ViewDisplayHealthCareTeam2Action.java`, `ViewManageHealthCareTeam2Action.java`, `ViewDisplayFirstNationsModule2Action.java`, `ViewManageFirstNationsModule2Action.java`, `SaveDemographicAccessory2Action.java` (+ set `da.setDemographicNo(...)` in `providersavedemographicaccessory.jsp:73`).
    - eForms & Forms: `ViewEFormShowData2Action.java`, `ViewEFormAddData2Action.java`, `AddEForm2Action.java`, `EformDataManagerImpl.java` (L106–118), `ViewForm2Action.java`, `Frm2Action.java`.
    - Labs, Preventions & Receipts: `ViewCumulativeLabValues2Action.java`, `ViewDisplayLabValue2Action.java`, `ViewLabBcReport2Action.java`, `AddPrevention2Action.java`, `PrintAppointmentReceipt2Action.java` (require `_appointment r` + `PatientRecordAccess`, drop per-request `System.setProperty`, encode `defaultPrinterName` for PDF JS).
    - Ticklers, InboxHub, HRM, DxResearch & CDS: `AddTickler2Action.java` (migrate to 2-arg `addTickler`), `ViewTicklerEdit2Action.java`, `EditTickler2Action.java` & `TicklerAttachmentService.java`, `LabDataController.java` & `CategoryData.java` (extend lockout/module/queue filters to `DOCUMENT_PATIENT` & `LAB_PATIENT`), `HRMModifyDocument2Action.java` (`assignDemographic`: check `HRMReportAccess.mayReadPatient` on target `patientId`), `dxResearchUpdate2Action.java` (load/verify `research.getDemographicNo()` before `PartialDate` mutation), `ViewDxResearch2Action.java`, `DSGuideline2Action.java`.

- **Task 5.3 (`H13`, `H14`, `H15`, `H18`) — Object-level authz for flowsheets, appointments, waiting lists & ON billing:**
  - **Files:** `FlowSheetCustom2Action.java` & `FlowSheetCustomizationService.java` (authorize `archiveMod` against loaded entity's actual scope/`providerNo`/`demographicNo` + lockout), `RecurringAppointmentService.java` & `appointmentgrouprecords.jsp` (`_appointment d` on `Group Delete` + `AppointmentPatientAccess`), `ViewEditAppointmentWrite2Action.java`, `AppointmentStatusTransitionService.java`, `appointmentaddrecordcard.jsp` (migrate writes to `ScheduleManager`, fix `"ned_time"` -> `"end_time"`), `WLWaitingListNameUtil.java` (verify `groupNo`), `WLAdd2WaitingList2Action.java` & `WLRemoveFromWaitingList2Action.java` (patient lockout + `isSelectable()`), `BillingCorrectionService.java` (share site/team/multisite authorization from `BillingOnCorrectionViewModelAssembler` on locked `BillingONCHeader1`, require `correctionVersion`).

- **Task 5.4 (`H19`, `H20`) — Email recipient/fdid/password enforcement & Rx autocomplete scoping:**
  - **Files:** `EmailSend2Action.java` (L183–206, L527–565), `EformDataManagerImpl.java` (L303–313), `EmailManager.java` (L491–562), `RxWriteScript2Action.java` (L850–893, L3015–3053), `DrugDaoImpl.java` (L631–639, L792–800), `RxUtil.java` (L4332–4379).
  - **Fix:** Stage `fdid`/`deleteEFormAfterEmail` server-side with patient-ownership verification; validate `receiverEmailAddress` against `emailComposeManager.getRecipients`; require minimum non-blank password length server-side when encrypted. Scope Rx instruction autocomplete to curated templates (`CtlSpecialInstructions`) or the authorized patient/provider with escaped `LIKE` wildcards, `DISTINCT`, and `LIMIT`.

---

### PR 6 · AuthN/MFA, PIN Hashing, Proxy IPs, SOAP `BookingWs` & Wet Signatures (`H21`–`H25`)

- **Task 6.1 (`H21`) — Account-level MFA lockout, challenge caps & TOTP replay protection:**
  - **Files:** `Login2Action.java` (L972–992, L1107–1125), `PendingMfaChallengeCache.java` (L57–62), Flyway migration adding `last_used_totp_step` (if not present).
  - **Fix:** Track cumulative MFA failures per `security_no` feeding into account lockout/backoff; cap concurrent pending challenges per `security_no`; persist `last_used_totp_step` with an atomic conditional update (`WHERE last_used_totp_step < :matchedStep`).

- **Task 6.2 (`H22`) — Salted BCrypt PIN hashing & fixed self-service PIN updates:**
  - **Files:** `carlos.properties` (L787, L1526), `Misc.java` (L791–804), `LoginCheckLoginBean.java` (L505–515), `providerupdatepassword.jsp` (L81–132).
  - **Fix:** Migrate PIN verification/storage to `SecurityManager.encodePassword()` / `matchesPassword()` with transparent migration on successful login; unify `providerupdatepassword.jsp` through a service method, guard `checkPasswordAgainstPrevious` with `if (passwordUpdateRequired)`, and rate-limit failed self-service checks.

- **Task 6.3 (`H23`) — Fix multi-header `X-Forwarded-For` & IPv6 proxy matching:**
  - **Files:** `src/main/java/io/github/carlos_emr/carlos/app/XforwardHeaderFilter.java` (L134–153, L216–227).
  - **Fix:** Collect all `super.getHeaders("X-Forwarded-For")` joined with `","` and canonicalize `trustedProxyIps` / `remoteAddr` via `InetAddress.ofLiteral()`.

- **Task 6.4 (`H24`) — Fail-closed `SearchConfig` encryption & atomic `BookingWs` double-booking check:**
  - **Files:** `SearchConfig.java` (L77, L416, L623–655), `BookingWs.java` (L170–211), `ScheduleManagerImpl.java` (L507–575), `AppointmentSearchManagerImpl.java` (L87).
  - **Fix:** Initialize AES-256-GCM/HMAC key automatically and throw `IllegalStateException` if `secretKey == null`; validate `timeslot.getProviderNo()` against `allowedProviders` and schedule; pass `timeslot.getProviderNo()` (not service account) to `removeIfDoubleBooked()`; check `tempAppointment.getStatus()` against `C/CS/CV/D/N`; perform conflict check + insert under a provider+date lock without swallowing exceptions; replace `searchConfigCache` with `ConcurrentHashMap`.

- **Task 6.5 (`H25`) — Session-bound CSPRNG wet signatures, immediate temp cleanup & DB encryption:**
  - **Files:** `DigitalSignatureUtils.java` (L47–98), `SaveSignatureUpload2Action.java` (L101–271), `ImageRenderingServlet.java` (L249–306), `DigitalSignatureManagerImpl.java` (L215–257).
  - **Fix:** Generate 128-bit `SecureRandom` `signatureRequestId` bound to creator `HttpSession` + `providerNo`; store temp files under owner-only `0700`/`0600` temp dir; enforce session ownership in preview & upload; delete temp file in `finally` on success; enforce patient + module-matching write rights (`_con`/`_rx`/`_eform`); encrypt bytes via `EncryptionUtils.encrypt` in `storeDigitalSignatureFromTempFileToDB()`.

---

### PR 7 · High, Medium & Low XSS / Output Encoding & Error Pages (`H26`, `M6`, `L3`, `L4`, `L5`)

- **Task 7.1 (`H26.1`) — Neutralize `boxover.js` `fadespeed` `setTimeout` eval & global `title` `innerHTML`:**
  - **Files:** `src/main/webapp/share/javascript/boxover.js` (L53–76, L149–150, L210–218, L322), `SafeEncode.java` (L200–202).
  - **Fix:** Replace string `setTimeout` calls with function callbacks, parse `fadespeed` via `parseFloat` bounded to `(0, 1]`, restrict `boxover.js` to an opt-in `data-boxover` attribute with `textContent`/sanitized rendering, and escape `[`/`]` in `SafeEncode.forTooltipText()`.

- **Task 7.2 (`H26.2`, `H26.3`, `H26.4`, `H26.5`) — Close High reflected & stored XSS vectors:**
  - **Files:** `EctDisplayAction.java` (L470–473), `LeftNavBarDisplay.jsp` (L126, L204, L316–321, L381–382, L473–486), `signatureControl.jsp` (L76–88), `AddEForm2Action.java` (L339–407), `EctDisplayEconsult2Action.java` (L81–148), `episodeList.jsp` (L128–133), `Episode2Action.java` (L163–170), `EctSelectMeasurementGroup2Action.java` (L71–138), `MeasurementGroupDSadd.jsp` (L58–85), `MeasurementGroupDSremove.jsp` (L58–105).
  - **Fix:** Hex-validate `hC` (`^[0-9a-fA-F]{3}([0-9a-fA-F]{3})?$`) and switch `trackWindowString` to `SafeEncode.forJavaScriptAttribute()`; construct `<img>`/`<iframe>` via DOM APIs + same-origin URL validation in `signatureControl.jsp` & `AddEForm2Action`; encode `EctDisplayEconsult2Action` titles (+ `_con r` guard + `EctDisplayStoredTitleEncodingUnitTest`); encode `episodeList.jsp` `code`/`codingSystem`/`status`; enforce `_admin`/`_admin.measurements` + valid group name in `EctSelectMeasurementGroup2Action` and encode `MeasurementGroupDS*.jsp`.

- **Task 7.3 (`M6`, `L3`, `L4`, `L5`) — Encode remaining JSPs, allowlist quick-link URLs & retire/harden `500.jsp`:**
  - **Files:** `printappointment.jsp` (L48–72 + null-coalesce), `appointmentprovideradminmonth.jsp` (L611–753), `UserPreferences.jsp` (L170), `TemplateFlowSheetPage.jspf` (L1027, L1038 + empty-array guard), `currentCodeList.jsp` (L84), `addappointment.jsp` (L1312) & `editappointment.jsp` (L1136) (`L3`), `ProviderPreferencesUIBean.java` (L344–356) & `appointmentFormsLinks.jspf` (L86–113) (`L4`), `struts-prescription.xml` (L49–52), `500.jsp` & `log_error.jspf` (`L5`).

---

### PR 8 · CSRF, HTTP Method Guards & Request Integrity (`H27`, `M1`, `M2`, `M3`, `M4`)

- **Task 8.1 (`H27`) — Block GET-CSRF on bulk measurements & bulk messenger actions:**
  - **Files:** `EctAddShortMeasurement2Action.java` (L67–158), `MsgDisplayMessages2Action.java` (L217–251), `HttpMethodGuardFilter.java`.
  - **Fix:** Require `POST` (405 on non-POST) in both actions and register in `HttpMethodGuardFilter`; enforce per-patient `_measurement w` + `isAllowedAccessToPatientRecord` and strip raw `comment` from debug logs in `EctAddShortMeasurement2Action`.

- **Task 8.2 (`M1`, `M2`, `M3`, `M4`) — Harden eReferral archival, schedule template settings, author attribution & note locks:**
  - **Files:** `ConsultationWebService.java` (L643–664 — POST/GET split + fixed 500 error), `ScheduleTemplateCodeSetting2Action.java` (L81–88) + `scheduletemplatecodesetting.jsp` (L50–80, L204–207) + `picker.js` (L31–35 — non-localized keys, strict POST, color regex, DOM `textContent`), `TicklerWebService.java` (L407–416) + `TicklerManagerImpl.java` (L521–536 — authenticated author, no comment text in `LogAction`), `MsgDisplayDemographicMessages2Action.java` (L165–198 — DB-resolved sender name), `NotesService.java` (L1929–2046 — `_eChart`/`_casemgmt.notes` auth, session `providerNo`, bounded Caffeine cache).

---

### PR 9 · Transport, File/ZIP/Cache/HL7 Security & Backup Hygiene (`H28.1`, `H28.2`, `H28.6`, `H28.7`, `H28.8`, `M7`, `M9`, `M10`, `M11`, `L1`, `L2`)

- **Task 9.1 (`H28.1`, `H28.2`) — SMTP TLS hostname check & `dhir/submit` Struts stack restoration:**
  - **Files:** `SMTPEmailSender.java` (L246–264 — add `mail.smtp.ssl.checkserveridentity=true`, `TLSv1.2 TLSv1.3`, and 30s timeouts), `struts-integration.xml` (L130–136 — remove standalone `<interceptor-ref name="httpMethod">` so `carlosDefaultStack` applies), `SubmitImmunization2Action.java` (`@PostOnly`), `dhirSubmission.jsp` (L111–521 — move outbound HTTP to action/service with try-with-resources, HTTPS validation, null guards, real client keystore if mTLS required).

- **Task 9.2 (`H28.6`, `H28.7`, `H28.8`) — HL7 PHS/STAR fail-closed & PHI logs, zip bomb limits & `QueueCache` thread safety:**
  - **Files:** `integration/hl7/handlers/upload/PhsStarHandler.java` (L64–88 — fail closed when `DOCUMENT_DIR` empty via `resolveConfiguredDirectory`), `BasePhsStarHandler.java` (L231–246 — remove PHI debug logs), `handlers/PhsStarHandler.java` (L121–123 — remove MRN from `HL7Exception`), `zip.java` (L139–174 — enforce entry-count/byte limits via `ImportZipInputStream` and skip `entry.isDirectory()`), `QueueCache.java` (L121–206) & `RuleBaseFactory.java` (L172 — replace hand-rolled rotating `HashMap[]` + `Timer` with Caffeine or properly synchronized buckets + `close()`).

- **Task 9.3 (`M7`, `M9`, `M10`, `M11`, `L1`, `L2`) — Schedule privacy & document/eForm/fax/backup hygiene:**
  - **Files:** `appointmentprovideradminmonth.jsp` (L602–713 — team/site/restriction check on single-provider `else` branch), `AddEForm2Action.java` (L548–555, L685–696 — delete temp PDFs in `finally`), `FrmPDFServlet.java` (L223–248), `FrmCustomedPDFServlet.java` (L487), `PrintLabs2Action.java` (L108), `FrmXmlUpload2Action.java` (L112 — `Cache-Control: no-store` + `createSecureTempFile`), `DelImage2Action.java` (L83–105 — `validatePathComponent` + `isRegularFile` + `EFormImagePublicationLock`), `AddEditDocument2Action.java` (L284–294 — `requireQueueAccess`), `DocumentUpload2Action.java` (L98–100 — dispatch upload-preference methods), `BackupDownload.java` (L51–88 — `backup_path` only + `LogAction` audit), `ManageFaxes2Action.java` (L330–346 — `23:59:59.999`).

---

## P2 · Correctness, Integrations, PMmodule Containment & Packaging/CI

### PR 10 · Demographics, Phone Review & Quick-Booking Scheduling Correctness (`M16`, `M17`, `M18`, `M19`)
- **`M16`** (`Contact2Action.java:1270–1358`): Move `specialty` & `providerFormattedName` inside loop + add DAO null guards.
- **`M17`** (`DemographicService.java:560–578`): Allocate a separate `ArrayList` for `rosterStatusList` so `patientStatusList` is preserved.
- **`M18`** (`edit-view.jsp:874–946`): Guard empty `timecode`, exclude `D`/`CS`/`CV`, fix contiguity bounds check, and carry end minutes into hours.
- **`M19`** (`PhoneReviewDao.java:90–105`): Join `information_schema.TABLES` with `TABLE_TYPE = 'BASE TABLE'`.

### PR 11 · Billing, Reporting & Clinical Workflow Correctness (`M20`, `M21`, `M22`, `M23` clinical, `L6`, `L9`, `L10`, `L12`)
- **`M20`** (`BillingReProcessBill2Action.java:353–386`): Preserve BC private fee schedule override + parse with `BigDecimal`.
- **`M21`** (`BillingCorrectionService.java:405–493`, `UpdateBillingOnCorrection2Action.java`, `AddThirdPartyPayment2Action.java`): Null-safe `submit`, non-empty `paymentTypes`, post-commit `correctionModel` re-assembly.
- **`M22` / `L10`** (`EFormReportToolManagerImpl.java`, `EFormReportToolDaoImpl.java`): Restore `@Transactional`, check `"w"` in `populateReportTable`, null-guard `remove()`, reset `eft_latest = 0` in `markLatest()`.
- **`M23` (clinical) / `L6` / `L9` / `L12`**: `Flowsheet2Action:414` (`v.getMinValue() != null`), `MeasurementTemplateFlowSheetConfig:399` (`setEnabled(true)`), `PreventionManagerImpl` immutable `AtomicReference<List<String>>`, `RxSessionBean:507` (`containsKey`), `RxManagerImpl:107–113` narrow catch (`L9`), `lab/CA/BC/report.jsp:82–91` (`messageDao.merge(h)`), fix/remove dead `DashboardManagerImpl.toggleIndicatorActive` (`L6`), verify Flyway `V1.0.12` supersedes frozen `update-2026-05-03` SQL (`L12`).

### PR 12 · Integrations, Core Utilities, HL7 A04 & MCEDT (`M12`, `M13`, `M14`, `M15`, `M24`, `L7`, `L8`, `L11`)
- **`M12`** (`OntarioMD.java:67–91`, `OntarioMDRedirect.jsp:67–68`): XML-safe SOAP construction, HTTP timeouts, null guard.
- **`M13`** (`OscarJobUtils.java:60–85, 185–186`): `DbConnectionFilter.releaseAllThreadDbResources()` wrapper + `Class.forName(..., false, ...)` + `isAssignableFrom`.
- **`M14`** (`HL7A04Data.java:196–247, 381–388`): Swap PV1-7 family/given names, `HH` format, unique filename/MSH-10 with `CREATE_NEW` UTF-8, `LogSafe.exceptionTrace`.
- **`M15`** (`JDBCUtil.java:104–116`): Remove double `Encode.forXml` inside `doc.createTextNode(...)` + validate XML NCNames.
- **`M24` / `L11`** (`User2Action.java`, `DelegateFactory.java`, `Info2Action.java`, `updateUpload.jsp`, `autoDownload.jsp`): Call `refreshDelegates()` on password change, `ConcurrentHashMap`, remove `System.gc()`, encrypt password at rest, fix `Info2Action` null/inverted pagination, populate `updateUpload.jsp:88`, use `"0".equals(resourceID)`.
- **`L7` / `L8`**: Retire/harden unused `Doc2PDF` HTTP fetch helpers (`L7`); constant-time `MessageDigest.isEqual` + `UTF_8` in `Deprecated_SHA_PasswordEncoder` (`L8`).

### PR 13 · PMmodule / CAISI Escalation & Containment (`H16`, `H17`, `M8`, `M23` PMmodule — Coordinate with #7211 / #7238)
- **`H16`** (`StaffManager2Action.java:130–180, 330–405`): Require `_admin w` + `UserAdminTargetValidator` and facility/domain scoping on `add_to_facility` / `assign_role` / `remove_entry`.
- **`H17`** (`ClientManager2Action.java:127–174, 379–488`): Reachable under default `program=off` — require `POST` on mutations, authorize `override_restriction()` on `referral.clientId`/`programId` (not `serviceRestriction.*`), overwrite `providerNo`/`facilityId` from `loggedInInfo`, enforce service-restriction rights and patient lockouts.
- **`M8`** (`ProgramManager2Action`, `ProgramManagerView2Action`, `providercontrol.jsp`, `providerupdatepreference.jsp`) & **`M23` (PMmodule)** (`ClientRestrictionManagerImpl` `asOfDate <= endDate`, `WaitlistDaoImpl` positional SQL params): Fix if retained, or close as superseded upon `#7238` merge.

### PR 14 · Debian Packaging, O19 Migration Manifest & Maintainer CI Supply-Chain Patch (`H28.9`, `H28.10`, `M25`, `M26`)
- **`H28.9`** (`debian/carlos-emr.postinst:2816–2823`, `debian/carlos-emr.config:17–30`, `debian/assets/bin/carlos-emr-cert:209–258`): Remove unconditional `carlos-emr-cert acme` on upgrades, refuse overwriting `manual` mode in `cmd_acme()` unless `--force`, and sync `/etc/carlos-emr/tls/mode` in `carlos-emr.config`.
- **`M25`** (`scripts/migration/o19/overrides_props.py:150–153, 384–396`, `debian/carlos-emr.postrm:95, 218–229`): Classify `PGP_BIN`/`PGP_CMD`/`PGP_ENV` as `deploy-owned`, mark 5 live CARLOS flags as `carry`, regenerate `o19map_props.json` & `o19_preflight.json`; extract `O19_DBNAME` before `rm -f carlos-emr.env` in `postrm`.
- **`H28.10` & `M26` (Maintainer-Applied `.github/workflows/` Patch)**:
  - `.github/workflows/pmd.yml` (L88–110): Verify pinned SHA-256 of `pmd-dist-7.13.0-bin.zip`, drop broad prefix `restore-keys`, restore read-only on PRs.
  - `.github/workflows/deb-packages.yml` (L112–118): Verify pinned SHA-256 of `gh` `.deb` release asset (or keyring) instead of unverified external apt keyring.
  - `.github/workflows/dependency-submission.yml` (L57–83): Add `persist-credentials: false` and job-scoped `contents: write`.
  - `.github/workflows/semgrep.yml` (L171, L178): Add fork-PR guard to both `upload-sarif` steps.
  - `.github/workflows/dco-check.yml` (L467, L523): Restrict both `jq` comment matches to `.user.login == "github-actions[bot]"`.
