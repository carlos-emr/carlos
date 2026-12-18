# Clean-Room Specification — Track 1 Batch 1: Core Leaf Types, Clinic NBR Management & Ontario MOH Billing File / Legacy Report Workflows

- **Track / Batch:** Track 1, Batch 1 (Clean-Room v2)
- **Target Branch Baseline:** CARLOS EMR `release/2026.08` (Java 25, Struts 7, Spring 7, Hibernate 7, Tomcat 11, MariaDB/H2)
- **Architectural Standards:** `docs/architecture/mvc.md`, `docs/architecture/layer-names.md`, `docs/architecture/library-conventions.md`, `docs/architecture/dao-findall-ordering.md`, `docs/architecture/raw-jdbc-retirement.md`, `docs/JSP-REFACTORING-GUIDE.md`
- **External Provincial References:** `docs/billing/external/techspec_mcedt_ebs.md`, `docs/billing/external/mcedt_landing.md`, `docs/billing/moh-tech-spec-health-care-systems-manual.md`

---

## Scope & Purpose

Batch 1 replaces four cohesive, leaf-level areas of CARLOS EMR with clean-room, `GPL-2.0-or-later`, CARLOS MVC + Java 25 implementations:

1. **Demographic Extension Key Enumeration (`DemographicExtKey`):** Tier B public enum defining canonical key names stored in the `demographicExt` table.
2. **eReferral Pending Attachment Data DAO (`EReferAttachmentDataDaoImpl`):** Tier B Spring `@Repository` implementation of `EReferAttachmentDataDao` operating on `erefer_attachment_data` and `erefer_attachment`.
3. **Clinic NBR Reference Code Data Layer & Administration Screen (`ClinicNbr`, `ClinicNbrDao`, fresh Tier C DAO implementation, updated `ViewClinicNbrManage2Action`, and scriptlet-free `WEB-INF/jsp/admin/clinicNbrManage.jsp`):** Tier B entity/DAO interface + fresh Tier C DAO implementation + scriptlet-free administration UI for managing clinic RMA NBR codes in `clinic_nbr`.
4. **Ontario MOH / MCEDT Return-File Management & "L"-Report Rendering (fresh Tier C EDT folder resolver, fresh Tier C Struts 7 actions, `@Service` view-model assemblers/services, Java 25 `record` view models, and scriptlet-free `WEB-INF/jsp/billing/CA/ON/billingLreport.jsp` & `WEB-INF/jsp/billing/CA/ON/viewMOHFiles.jsp`):** Manages browsing, downloading, unzipping, archiving, and XSLT rendering of Ontario Ministry of Health (MOH) Electronic Data Transfer (EDT) files stored under `ONEDT_*` directories.

Every newly authored source file MUST carry the standard CARLOS `GPL-2.0-or-later` copyright header, follow `docs/architecture/layer-names.md` naming conventions (Java-style acronym casing such as `On`, `Moh`, `Edt`, `Nbr`; no `*Utils`/`*Helper`/`*Bean`/`*Handler`/`*Prep` suffixes on new classes), and use Java 25 idioms (`record`, `java.nio.file.Files`, `java.time`, pattern-matching `switch`, `List.copyOf`). All Tier C replacement classes MUST use fresh, descriptive CARLOS MVC class names.

---

## External Contracts

### 1. `DemographicExtKey` (Tier B — Preserved FQN & Minimal Public API)

- **Package & Type:** `public enum io.github.carlos_emr.carlos.commn.model.enumerator.DemographicExtKey`
- **Preserved Public Methods:**
  - `public String getKey()` — returns the exact database `key_val` string stored in `demographicExt`.
  - `public boolean hasXml()` — returns `true` only for `NOTES`, `false` for all other constants.
  - `public static Map<String, DemographicExtKey> demographicExtKeyMap()` — returns a `Map<String, DemographicExtKey>` keyed by `getKey()`. Note that two constants (`REFERRAL_SOURCE` and `REFERRAL_SOURCE_CUSTOM`) share the DB key `"referral_source"`; the map MUST handle duplicate keys deterministically without throwing (last-wins in declaration order, mapping `"referral_source"` to `REFERRAL_SOURCE_CUSTOM`).
- **Removed Legacy Internals:** Do NOT recreate any unused inner parameter enum; keep only the fields and accessors required by the public contract above.
- **Exhaustive Enum Constants Table (all 64 constants, exact names & DB keys):**

| # | Enum Constant | DB Key (`getKey()`) | `hasXml()` | Notes / Default / Request Context |
|---:|---|---|:---:|---|
| 1 | `ABORIGINAL` | `"aboriginal"` | `false` | |
| 2 | `ALERT_ALLERGY` | `"alertForAllergy"` | `false` | Request param: `"allergyalert"` |
| 3 | `ALERT_BOOKING` | `"bookingAlert"` | `false` | |
| 4 | `AREA` | `"AREA"` | `false` | |
| 5 | `CONSENT_GIVEN` | `"given_consent"` | `false` | |
| 6 | `CONSULT_INCLUDE_EMAIL` | `"includeEmailOnConsults"` | `false` | Default value: `"false"` |
| 7 | `CONSENT_INFORMED` | `"informedConsent"` | `false` | |
| 8 | `CONSENT_PRIVACY` | `"privacyConsent"` | `false` | |
| 9 | `CONSENT_PATIENT_EMAIL` | `"patientEmailConsent"` | `false` | |
| 10 | `CONSENT_PATIENT_MERGE` | `"patientMergeConsent"` | `false` | |
| 11 | `CYTOLOGY_NUMBER` | `"cytolNum"` | `false` | |
| 12 | `DEMOGRAPHIC_MISC_ID` | `"demographicMiscId"` | `false` | |
| 13 | `DOCTOR_ROSTER` | `"familyDoctorId"` | `false` | Request param: `"r_doctor_id"` |
| 14 | `DOCTOR_FAMILY` | `"familyPhysicianId"` | `false` | Request param: `"f_doctor_id"` |
| 15 | `EMPLOYMENT_STATUS` | `"EmploymentStatus"` | `false` | |
| 16 | `ENABLE_MAILING` | `"enableMailing"` | `false` | |
| 17 | `ENROLLMENT_PROVIDER` | `"enrollmentProvider"` | `false` | |
| 18 | `ETHNICITY` | `"ethnicity"` | `false` | |
| 19 | `FIRST_NATION_COMMUNITY` | `"fNationCom"` | `false` | |
| 20 | `FIRST_NATION_FAMILY_NUMBER` | `"fNationFamilyNumber"` | `false` | |
| 21 | `FIRST_NATION_FAMILY_POSITION` | `"fNationFamilyPosition"` | `false` | |
| 22 | `FORMER_NAME` | `"former_name"` | `false` | |
| 23 | `INSURANCE_COMPANY` | `"insurance_company"` | `false` | |
| 24 | `INSURANCE_NUMBER` | `"insurance_number"` | `false` | |
| 25 | `MAILING_ADDRESS` | `"address_mailing"` | `false` | |
| 26 | `MAILING_CITY` | `"city_mailing"` | `false` | |
| 27 | `MAILING_POSTAL` | `"postal_mailing"` | `false` | |
| 28 | `MAILING_PROVINCE` | `"province_mailing"` | `false` | |
| 29 | `MIDWIFE` | `"midwife"` | `false` | Used by `DemographicManagerImpl` & `DemographicExtDao` |
| 30 | `NOT_MRP` | `"notMrp"` | `false` | |
| 31 | `NOTES` | `"notes"` | `true` | XML wrapper tag: `"unotes"` |
| 32 | `NURSE` | `"nurse"` | `false` | Used by `DemographicManagerImpl` & `DemographicExtDao` |
| 33 | `PAPER_CHART_ARCHIVED` | `"paper_chart_archived"` | `false` | |
| 34 | `PAPER_CHART_ARCHIVED_DATE` | `"paper_chart_archived_date"` | `false` | |
| 35 | `PAPER_CHART_ARCHIVED_PROGRAM` | `"paper_chart_archived_program"` | `false` | |
| 36 | `PATIENT_PORTAL_LAST_REQUEST_DATE_TIME` | `"patient_portal_last_request_date_time"` | `false` | |
| 37 | `PATIENT_PORTAL_REGISTERED_DATE_TIME` | `"patient_portal_registered_date_time"` | `false` | |
| 38 | `PATIENT_PORTAL_REGISTRATION_REQUEST_ID` | `"patient_portal_registration_id"` | `false` | |
| 39 | `PATIENT_PORTAL_REQUESTER_NAME` | `"patient_portal_requester_name"` | `false` | |
| 40 | `PATIENT_PORTAL_TERMINATION_DATE_TIME` | `"patient_portal_termination_date_time"` | `false` | |
| 41 | `PATIENT_PORTAL_TERMINATOR_NAME` | `"patient_portal_terminator_name"` | `false` | |
| 42 | `PATIENT_PORTAL_TERMINATION_REASON` | `"patient_portal_termination_reason"` | `false` | |
| 43 | `PATIENT_TYPE` | `"patientType"` | `false` | |
| 44 | `PHONE_CELL` | `"demo_cell"` | `false` | |
| 45 | `PHONE_COMMENT` | `"phoneComment"` | `false` | |
| 46 | `PHONE_EXT_HOME` | `"hPhoneExt"` | `false` | |
| 47 | `PHONE_EXT_WORK` | `"wPhoneExt"` | `false` | |
| 48 | `PHONE_PREFERENCE` | `"phone_preference"` | `false` | |
| 49 | `PHU` | `"PHU"` | `false` | |
| 50 | `PRESCRIBE_IT_OPT_OUT` | `"opt_out_prescribeit"` | `false` | |
| 51 | `PRIMARY_EMR` | `"primaryEMR"` | `false` | |
| 52 | `PRIMARY_CARE_PHYSICIAN_EXISTS` | `"HasPrimaryCarePhysician"` | `false` | |
| 53 | `REFERRAL_DATE` | `"referralDate"` | `false` | Request param: `"referral-date"` |
| 54 | `REFERRAL_SOURCE` | `"referral_source"` | `false` | Request param: `"referralSource"` |
| 55 | `REFERRAL_SOURCE_CUSTOM` | `"referral_source"` | `false` | Request param: `"referralSourceCustom"` |
| 56 | `REMINDER_ALLOW_REMINDERS` | `"allow_appointment_reminders"` | `false` | |
| 57 | `REMINDER_CELL` | `"reminder_cell"` | `false` | Default value: `"true"` |
| 58 | `REMINDER_EMAIL` | `"reminder_email"` | `false` | Default value: `"true"` |
| 59 | `REMINDER_PHONE` | `"reminder_phone"` | `false` | Default value: `"true"` |
| 60 | `REMINDER_PREFERENCE_ID` | `"reminder_preference"` | `false` | |
| 61 | `RESIDENT` | `"resident"` | `false` | Used by `DemographicManagerImpl` & `DemographicExtDao` |
| 62 | `RX_INTERACTION_WARNING_LEVEL` | `"rxInteractionWarningLevel"` | `false` | |
| 63 | `STATUS_NUMBER` | `"statusNum"` | `false` | |
| 64 | `US_SIGNED` | `"usSigned"` | `false` | |

---

### 2. `EReferAttachmentDataDaoImpl` (Tier B — Preserved Concrete `@Repository` Bean)

- **Package & Class:** `public class io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDataDaoImpl extends AbstractDaoImpl<EReferAttachmentData> implements EReferAttachmentDataDao`
- **Spring Proxy Constraint:** MUST remain a non-`final` `@Repository` class with a public no-arg constructor calling `super(EReferAttachmentData.class)`. External callers (such as `OceanEReferralAttachmentUtil`) resolve this bean by its concrete class (`SpringUtils.getBean(EReferAttachmentDataDaoImpl.class)`), requiring CGLIB proxying to succeed.
- **Database Schema (Tier A):**
  - Table `erefer_attachment`: `id` (`INT AUTO_INCREMENT PK`), `demographic_no` (`INT`), `created` (`DATETIME`), `archived` (`TINYINT(1) DEFAULT 0`). Mapped by `EReferAttachment`.
  - Table `erefer_attachment_data`: composite PK `(erefer_attachment_id INT, lab_id INT, lab_type VARCHAR(20))`. Mapped by `EReferAttachmentData` (`@IdClass(EReferAttachmentDataCompositeKey.class)`).
- **Required Interface Methods (`EReferAttachmentDataDao`):**
  1. `public EReferAttachmentData getRecentByDocumentId(Integer docId, String type, Integer demographicNo, Date expiry)`
  2. `public void removeFromPendingQueue(EReferAttachmentData data)`
  3. `public int removeRecentByDocumentId(int docId, String type, int demographicNo, Date expiry)`

---

### 3. Clinic NBR Data Layer & Administration Page

#### 3a. `ClinicNbr` Entity (Tier B — Preserved FQN & JPA Mapping)
- **Package & Class:** `public class io.github.carlos_emr.carlos.commn.model.ClinicNbr extends AbstractModel<Integer> implements Serializable`
- **Database Table & Columns (Tier A):**
  - `@Entity`, `@Table(name = "clinic_nbr")`
  - `id`: `@Id`, `@GeneratedValue(strategy = GenerationType.IDENTITY)`, `@Column(name = "nbr_id")` (`INT(11) NOT NULL AUTO_INCREMENT PK`)
  - `nbrValue`: `@Column(name = "nbr_value")` (`VARCHAR(11) NOT NULL`)
  - `nbrString`: `@Column(name = "nbr_string")` (`TEXT DEFAULT NULL`)
  - `nbrStatus`: `@Column(name = "nbr_status")` (`VARCHAR(1) DEFAULT NULL`), Java field default `"A"`
- **Public Accessors:**
  - `public Integer getId()`
  - `public String getNbrValue()`
  - `public void setNbrValue(String nbrValue)` — normalizes with `StringUtils.trimToNull(nbrValue)`
  - `public String getNbrString()`
  - `public void setNbrString(String nbrString)` — normalizes with `StringUtils.trimToNull(nbrString)`
  - `public String getNbrStatus()`
  - `public void setNbrStatus(String nbrStatus)`

#### 3b. `ClinicNbrDao` Interface (Tier B) & Fresh Tier C `@Repository` Implementation
- **Package & Interface:** `public interface io.github.carlos_emr.carlos.commn.dao.ClinicNbrDao extends AbstractDao<ClinicNbr>`
- **Exact Preserved Method Signatures (required by non-target callers including `BillingOnDisplayViewModelAssembler` and `ClinicNbrManage2Action`):**
  - `ArrayList<ClinicNbr> findAll();` — note exact return type `ArrayList<ClinicNbr>`.
  - `Integer removeEntry(Integer id);`
  - `int addEntry(String nbrValue, String nbrString);`
- **Fresh Tier C Implementation:** Implement `ClinicNbrDao` extending `AbstractDaoImpl<ClinicNbr>` in a freshly named `@Repository` class (e.g., `JpaClinicNbrDao` or `ClinicNbrRepositoryDao` under `io.github.carlos_emr.carlos.commn.dao`). Must be non-`final` with a no-arg constructor calling `super(ClinicNbr.class)`.

#### 3c. Clinic NBR Administration View Gate & Scriptlet-Free JSP
- **External Struts Routes (Tier A, `struts-admin.xml`):**
  - `GET /admin/ViewClinicNbrManage` → `io.github.carlos_emr.carlos.admin.gate.ViewClinicNbrManage2Action` → result `"success"` → `/WEB-INF/jsp/admin/clinicNbrManage.jsp`.
  - `POST /admin/clinicNbrManage` → existing non-target `ClinicNbrManage2Action` (JSON mutation endpoint; unchanged).
- **View Gate Update (`ViewClinicNbrManage2Action`):**
  - Update `ViewClinicNbrManage2Action` (preserving its public no-arg constructor for `struts-admin.xml` compatibility and its `_admin` `r` privilege check before any DAO read) to load the active `ClinicNbr` list via `ClinicNbrDao#findAll()` and server start time via `CarlosProperties.getInstance().getStartTime()`, exposing an immutable Java 25 view model (e.g., request attribute `clinicNbrModel` containing `nbrList`, `startTime`, and optionally `__roleName`) so `clinicNbrManage.jsp` has **0 raw scriptlets**.
- **DOM, Form & AJAX Contracts (`WEB-INF/jsp/admin/clinicNbrManage.jsp`):**
  - Page title uses `<fmt:message key="admin.clinicNbrManage.titlePrefix"/>` followed by encoded `startTime`.
  - Resource bundle: `oscarResources`. Required i18n keys:
    - `admin.clinicNbrManage.titlePrefix`
    - `admin.clinicNbrManage.removeCode`
    - `admin.clinicNbrManage.currentCodes`
    - `admin.clinicNbrManage.removeSelected`
    - `admin.clinicNbrManage.addCode`
    - `admin.clinicNbrManage.value`
    - `admin.clinicNbrManage.description`
    - `admin.clinicNbrManage.addNewCode`
  - **Remove form:** `<form method="post" action="" ...>` containing:
    - `<select id="xml_p_nbr" name="xml_p_nbr">` where each `<option value="${nbr.id}">` renders `<carlos:encode value="${nbr.nbrValue} | ${nbr.nbrString}"/>` (fixing the legacy unencoded XSS output).
    - `<input type="submit" name="subbutton" value="<fmt:message key='admin.clinicNbrManage.removeSelected'/>" ...>` inside the same `<form>` as `#xml_p_nbr`.
  - **Add form:** `<form method="post" action="" ...>` containing:
    - `<input id="nbr_value" type="text" name="nbr_value"/>`
    - `<input id="nbr_string" type="text" name="nbr_string"/>`
    - `<input type="submit" name="subbutton" value="<fmt:message key='admin.clinicNbrManage.addNewCode'/>" ...>` inside the same `<form>` as `#nbr_value` and `#nbr_string`.
  - **Externalized CSP-Safe JavaScript:** Move client-side AJAX logic into a same-origin external JS file under `src/main/webapp/js/` (no inline `<script>` body and no `onclick="..."` HTML attributes). Pass context path / endpoint URL via `data-*` attribute on the form/container.
    - On Remove form submit: prevent default, disable all `input[type="submit"]`, POST `method=remove`, `nbr=<selected #xml_p_nbr value>` (preserving CSRF token handling via existing page/jQuery or `CSRF-TOKEN`), expect JSON `{method, success, nbr, error}`. On `success === true`, remove `#xml_p_nbr option` whose `value === String(json.nbr)`. On `success === false`, `alert(json.error)`. Re-enable submit buttons on completion/error.
    - On Add form submit: prevent default, disable all `input[type="submit"]`, POST `method=add`, `nbr=<#nbr_value value>`, `nbrDesc=<#nbr_string value>`, expect JSON `{method, success, id, nbr, nbrDesc, error}`. On `success === true`, append a new `<option>` whose `.value = String(json.id)` and `.textContent = json.nbr + " | " + json.nbrDesc` (DOM text node — never HTML interpolation!), clear `#nbr_value` and `#nbr_string`, and set `#xml_p_nbr.value = String(json.id)`. On `success === false`, `alert(json.error)`. Re-enable submit buttons on completion/error.
    - On unknown `json.method`: `alert("Error unknown method " + json.method + " please contact an administrator")`.

---

### 4. Ontario MOH / MCEDT Return-File Management & "L"-Report Rendering

#### 4a. Ontario EDT Folder Configuration Contract
- Four closed Ontario MOH EDT folder identifiers (case-insensitive on input):
  - `INBOX` → `CarlosProperties` key `ONEDT_INBOX` (provides direct file access/download: **yes**)
  - `OUTBOX` → `CarlosProperties` key `ONEDT_OUTBOX` (provides direct file access/download: **no**)
  - `SENT` → `CarlosProperties` key `ONEDT_SENT` (provides direct file access/download: **no**)
  - `ARCHIVE` → `CarlosProperties` key `ONEDT_ARCHIVE` (provides direct file access/download: **yes**)
- Resolve properties dynamically from `CarlosProperties.getInstance().getProperty("ONEDT_" + folder.name())` rather than caching stale startup values in enum fields (enabling clean testing and live property overrides).

#### 4b. Ontario MOH "L"-Report Endpoint (`billing/CA/ON/billingLreport`)
- **External Struts Mapping (Tier A, `struts-billing.xml`):**
  - Action name: `billing/CA/ON/billingLreport`
  - Result `"success"`: `/WEB-INF/jsp/billing/CA/ON/billingLreport.jsp`
  - Also invoked via Struts `<result name="outside" type="chain">billing/CA/ON/billingLreport</result>` from `oscarBilling/DocumentErrorReportUpload`, which sets request attribute `"filename"` (taking precedence over query/form parameter `"filename"`).
- **Inputs:**
  - Request attribute `"filename"` (preferred if non-null) or request parameter `"filename"` (default `""`).
  - Optional request parameter `"folder"` (resolved case-insensitively across `INBOX`, `OUTBOX`, `SENT`, `ARCHIVE`; defaults to `INBOX` when absent or unrecognized).
- **Outputs:**
  - Request attribute `"lreportModel"` holding an immutable view model with getters/accessors compatible with JSP EL: `filename`, `xslName`, `fileContents` (all non-null, null coalesced to `""`).
  - Optional request attribute `"readError"` set to `"Could not read selected MOH response file."` when an I/O or security error occurs while reading an existing/selected file.
  - On invalid filename (path separators, traversal, or filename differing from its bare filename component): HTTP `400 Bad Request` with error message `"Invalid report filename."` and Struts result `ActionSupport.NONE` (do NOT populate `"lreportModel"` or `"readError"`).
- **JSP Contract (`WEB-INF/jsp/billing/CA/ON/billingLreport.jsp`, 0 raw scriptlets):**
  - Links `${pageContext.request.contextPath}/js/billing-moh-report.js` (`defer`).
  - DOM elements required by `billing-moh-report.js` and `scripts/billing-moh-report.test.js`:
    - `<div id="MOHreportError" role="alert" hidden>Could not display the selected MOH report. Check that the file is a valid MOH XML report and try again.</div>`
    - `<div id="MOHreport"></div>`
    - `<label for="MOHreportSource" hidden>MOH report source</label>`
    - `<textarea id="MOHreportSource" hidden data-stylesheet="${carlos:forHtmlAttribute(pageContext.request.contextPath)}/billing/CA/ON/${carlos:forHtmlAttribute(lreportModel.xslName)}.xsl"><carlos:encode value="${lreportModel.fileContents}"/></textarea>`
  - Print button with `<fmt:message key="global.btnPrint"/>` bound via CSP-safe listener (no `onClick` inline attribute) inside `.noprint` header.

#### 4c. Ontario MOH Return-Files Listing, Download, Unzip & Archive Endpoint (`billing/CA/ON/moveMOHFiles`)
- **External Struts Mapping (Tier A, `struts-billing.xml`):**
  - Action name: `billing/CA/ON/moveMOHFiles`
  - Result `"success"`: `/WEB-INF/jsp/billing/CA/ON/viewMOHFiles.jsp`
- **Supported HTTP Operations & Parameters:**
  1. **GET (no mutation intent, no `download`):** Lists files in the selected `folder` (`inbox` default; `outbox`, `sent`, `archive`). If `folder` is non-blank and unknown, adds localized error `billing.moveMohFiles.error.invalidFolder` to session via `WebUtils.addErrorMessage` and renders `INBOX` as a safe fallback view model. Never sets session attribute `"backupfilepath"`.
  2. **GET with `download=<filename>` (and no mutation intent):** Streams the requested file from `folder` (`INBOX` or `ARCHIVE` only) as an attachment and returns `ActionSupport.NONE`.
  3. **GET (or any non-POST) with mutation intent (`mohFile` containing at least one non-blank value, OR non-blank `unzipfile`):** MUST refuse with HTTP `405 Method Not Allowed`, header `Allow: POST`, error message `"POST required for MOH file mutation"`, and return `ActionSupport.NONE` without mutating any file.
  4. **POST with `folder` and `mohFile` (one or more values) and/or `unzipfile`:** Validates folder and selection, archives selected `mohFile` entries into `ONEDT_ARCHIVE`, optionally extracts `unzipfile` via `zip.unzipXML`, records localized plain-text info/error messages in session via `WebUtils.addInfoMessage` / `WebUtils.addErrorMessage`, reassembles the view model, and returns `ActionSupport.SUCCESS` (`"success"` — lowercase!).
- **Required i18n Keys (`oscarResources`):**
  - `admin.admin.viewMOHFiles`
  - `billing.moveMohFiles.error.folderRequired` (`"A folder must be selected."`)
  - `billing.moveMohFiles.error.fileRequired` (`"Please select file(s) to archive."`)
  - `billing.moveMohFiles.error.invalidFolder` (`"Invalid folder selection."`)
  - `billing.moveMohFiles.error.fileMissing` (`"Unable to find file {0}."`)
  - `billing.moveMohFiles.error.invalidFileLocation` (`"File is not in a valid location: {0}."`)
  - `billing.moveMohFiles.info.archived` (`"Archived file {0} successfully."`)
  - `billing.moveMohFiles.info.unzipped` (`"Extracted file {0} successfully."`)
  - `billing.moveMohFiles.error.archiveFailed` (`"Unable to archive {0}."`)
- **Request Attributes Set Before Returning `"success"`:**
  - `"mohModel"`: immutable view model exposing `selectedFolder` (uppercase enum name), `inbox`, `archive`, `outbox`, `sent`, `providesAccessToFiles`, `files` (list of entries with `displayName`, `urlEncodedName`, `date`, `unzipMessage`), `projectHome`, and `unzipMessage`.
  - `"__roleName"`: `"<userrole>,<user>"` from session (or `","` if session or either attribute is absent).
- **JSP & External JS Contracts (`WEB-INF/jsp/billing/CA/ON/viewMOHFiles.jsp`, 0 raw scriptlets):**
  - Includes `/WEB-INF/jspf/csrf-token.jspf`.
  - Defense-in-depth `<security:oscarSec roleName="${__roleName}" objectName="_admin,_admin.backup,_admin.billing" rights="r" reverse="true"><c:redirect url="${pageContext.request.contextPath}/logoutPage"/></security:oscarSec>`.
  - Renders and clears session error/info messages stored under `WebUtils.ERROR_MESSAGE_SESSION_KEY` and `WebUtils.INFO_MESSAGE_SESSION_KEY` using pure JSTL (`<c:if>`, `<c:forEach>`, `<carlos:encode>`, `<c:remove scope="session"/>`) — zero `<%= ... %>` scriptlets and zero premature popping inside the action's `execute()` method!
  - Preserved DOM elements (used by `scripts/billing-on-moh-files-playwright-checks.js`):
    - Hidden view-dispatch form `<form id="form" method="POST" action="${pageContext.request.contextPath}/billing/CA/ON/moveMOHFiles">` containing `<input type="hidden" id="filename" name="filename" value="">` and `<input type="hidden" id="reportFolder" name="folder" value="">`.
    - When `mohModel.inbox`: archive `<form method="POST" action="${pageContext.request.contextPath}/billing/CA/ON/moveMOHFiles">` containing `<input type="submit" value="Archive" class="btn btn-secondary">`, checkboxes `<input type="checkbox" name="mohFile" value="<encoded urlEncodedName>" title="select to archive"/>`, and a select-all header checkbox.
    - Folder selector `<select name="folder">` with options `inbox`, `outbox`, `sent`, `archive` (repeated below table when `fn:length(mohModel.files) > 20`).
    - For `INBOX` and `ARCHIVE`: clickable view link with `data-filename="<encoded urlEncodedName>"` displaying encoded `displayName` + `unzipMessage`, plus Download link `${pageContext.request.contextPath}/billing/CA/ON/moveMOHFiles?folder=<uriComponent>&download=<uriComponent>`.
    - For `OUTBOX` and `SENT`: plain encoded `displayName` cell (no Download column, no Archive checkboxes).
  - **Externalized CSP-Safe JS (`src/main/webapp/js/`):** No inline `<script>` block and no `onclick`/`onchange`/`onsubmit` HTML attributes. Attach listeners via `addEventListener`:
    - File view click: URL-decode `data-filename` (`+` → `%20`); if ends with `.zip` (case-insensitive), `alert("Please unzip " + decodedFilename + " before processing.")` and redirect to `${contextPath}/billing/CA/ON/moveMOHFiles`; else if first character uppercase is `"P"` or `"S"`, submit `#form` to `${contextPath}/servlet/io.github.carlos_emr.DocumentUploadServlet`; else if `"L"`, submit `#form` to `${contextPath}/billing/CA/ON/billingLreport`; else submit `#form` to `/${projectHome}/oscarBilling/DocumentErrorReportUpload`. Populate `#filename` (encoded `data-filename`), `#reportFolder` (current `select[name="folder"]` value), and copy `CSRF-TOKEN` into `#form`.
    - Folder select change: allowlist `["inbox", "outbox", "sent", "archive"]`; navigate to `${contextPath}/billing/CA/ON/moveMOHFiles?folder=` + `encodeURIComponent(folder)`.
    - Select-all checkbox: sync all `input[name="mohFile"]` checkboxes.
    - Archive form submit: require at least one checked `input[name="mohFile"]`; if none, `alert("Please select a file first.")` and prevent default; otherwise attach `CSRF-TOKEN` and submit.

---

## Behavioral Requirements

### 1. `DemographicExtKey`
- All 64 enum constants listed in the External Contracts table MUST exist with exact spelling and exact `getKey()` strings.
- `hasXml()` MUST return `true` for `NOTES` and `false` for all other 63 constants.
- `demographicExtKeyMap()` MUST return a map containing all 63 distinct keys, mapping every non-colliding key to its enum constant and `"referral_source"` to `REFERRAL_SOURCE_CUSTOM`.

### 2. `EReferAttachmentDataDaoImpl`
- **`getRecentByDocumentId(Integer docId, String type, Integer demographicNo, Date expiry)`:**
  - Executes parameterized JPQL querying `EReferAttachmentData d` where `d.labId = :docId`, `d.labType = :type`, `d.eReferAttachment.created > :expiry`, `d.eReferAttachment.archived = FALSE`, and `d.eReferAttachment.demographicNo = :demographicNo`.
  - If no rows match, returns `null`.
  - If one or more rows match, selects the first row, initializes its parent's lazy collection via `Hibernate.initialize(result.geteReferAttachment().getAttachments())`, and returns it.
  - Strictly enforces patient isolation: a pending row queued for a different `demographicNo` with the same `docId` and `type` MUST NEVER be returned.
- **`removeFromPendingQueue(EReferAttachmentData data)`:**
  - Extracts `queueId = data.geteReferAttachment().getId()`, `documentId = data.getLabId()`, `type = data.getLabType()`.
  - Calls `entityManager.flush()`, then detaches both `data` and `data.geteReferAttachment()` BEFORE executing bulk deletes so Hibernate 7 does not attempt an invalid composite-key foreign-key-nulling update or re-persist via `CascadeType.PERSIST`.
  - Executes parameterized bulk JPQL `DELETE FROM EReferAttachmentData d WHERE d.eReferAttachment.id = :queue AND d.labId = :document AND d.labType = :type`.
  - Executes parameterized conditional bulk JPQL `DELETE FROM EReferAttachment q WHERE q.id = :queue AND NOT EXISTS (SELECT d.labId FROM EReferAttachmentData d WHERE d.eReferAttachment.id = :queue)` so the parent queue row is deleted ONLY when it has no remaining attachments.
- **`removeRecentByDocumentId(int docId, String type, int demographicNo, Date expiry)`:**
  - Validates inputs up front: if `docId <= 0 || demographicNo <= 0 || type == null || type.isBlank() || expiry == null`, throws `IllegalArgumentException("Invalid pending attachment scope")`.
  - Executes parameterized bulk JPQL deleting all `EReferAttachmentData` rows matching `labId = :doc`, `labType = :type`, and `eReferAttachment.id IN (SELECT e.id FROM EReferAttachment e WHERE e.demographicNo = :patient AND e.archived = FALSE AND e.created > :expiry)`.
  - Returns the integer count of deleted rows. Never touches rows belonging to another patient, archived rows, or rows with `created <= expiry`.

### 3. Clinic NBR DAO & Management Screen
- **`findAll()`:** Queries `ClinicNbr` where `nbrStatus != 'D'`, ordered by `nbrValue ASC, id ASC` (deterministic tie-breaker per `dao-findall-ordering.md`), returning an `ArrayList<ClinicNbr>`.
- **`removeEntry(Integer id)`:** Finds `ClinicNbr` by `id`; if found, sets `nbrStatus = "D"`, merges, and returns `id`. If not found or on persistence failure, returns `0`.
- **`addEntry(String nbrValue, String nbrString)`:** Creates a new `ClinicNbr`, sets `nbrValue` and `nbrString` (which trim to null), persists (with default `nbrStatus = "A"`), and returns its generated `id`. On failure, returns `0`.
- **`ClinicNbr` setters:** `setNbrValue` and `setNbrString` trim whitespace and convert empty/blank strings to `null`; default `nbrStatus` on a newly constructed entity is `"A"`.
- **JSP XSS Fix:** `clinicNbrManage.jsp` MUST HTML-encode both `nbrValue` and `nbrString` in `<option>` text via `<carlos:encode>` and construct dynamically added `<option>` elements via DOM text properties (`.textContent`), never HTML string concatenation.

### 4. Ontario MOH "L"-Report Rendering (`billing/CA/ON/billingLreport`)
- **XSL Stylesheet Selection:** Default `"ES"`. If `filename.length() >= 4` and `filename.substring(2, 4)` equals `"OU"`, select `"OU"`.
- **Filename Validation:** Reject any filename where extracting the bare filename component does not equal the original input, or containing path separators (`/` or `\`) or `..`. Return HTTP `400` (`"Invalid report filename."`) and `ActionSupport.NONE`.
- **File Reading:** When `filename` is non-empty and the resolved `ONEDT_<FOLDER>` directory property is non-empty:
  - Validate the target path inside the configured folder using `PathValidationUtils.validatePath(filename, folderDir)`.
  - If the validated path is an existing regular file, read its contents as UTF-8 (`Files.readString(path, StandardCharsets.UTF_8)`).
  - If missing, leave `fileContents` as `""` without error.
  - On `IOException` or `SecurityException`, log at `ERROR` (sanitizing filename via `LogSafe.sanitize`, never logging file contents), leave `fileContents` as `""`, and set request attribute `"readError"` to `"Could not read selected MOH response file."`.

### 5. Ontario MOH Return-Files Management (`billing/CA/ON/moveMOHFiles`)
- **Mutation Intent Detection:**
  - Filter `request.getParameterValues("mohFile")` to non-null, non-blank entries.
  - `hasMohFileMutationIntent` is `true` iff at least one non-blank `mohFile` value is present.
  - `hasUnzipIntent` is `true` iff `unzipfile` is non-null and non-blank.
  - `hasMutationIntent = hasMohFileMutationIntent || hasUnzipIntent`.
  - If `hasMutationIntent` and HTTP method is not `POST` (case-insensitive): set `Allow: POST`, send HTTP `405` (`"POST required for MOH file mutation"`), and return `ActionSupport.NONE`.
- **Download Flow (`GET` with non-null `download` parameter and no mutation intent):**
  - Reject with HTTP `400` (`ActionSupport.NONE`) if `folder` is null/unrecognized, `!folder.providesAccessToFiles()` (i.e., `OUTBOX` or `SENT`), `download` is blank, starts with `"."`, or ends with `".sh"`.
  - Reject with HTTP `503 Service Unavailable` (`ActionSupport.NONE`) if the folder's configured directory property is null or blank.
  - Validate `download` via `PathValidationUtils.validatePathComponent(name, "MOH report")`, resolve root via `PathValidationUtils.resolveConfiguredDirectory(folderPath, "MOH folder")`, and validate child via `PathValidationUtils.validateGeneratedChildPath(component, root)`. Catch `SecurityException` → HTTP `400`.
  - Verify `Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)`; if false, return HTTP `404 Not Found` (`ActionSupport.NONE`).
  - Record synchronous audit log BEFORE streaming: `LogAction.addLogSynchronous(loggedInInfo, "MOH file download", folder.name())`.
  - Stream via `Files.newInputStream(target, LinkOption.NOFOLLOW_LINKS)` using `InputStream.transferTo(response.getOutputStream())` with response headers:
    - `Cache-Control: no-store`
    - `X-Content-Type-Options: nosniff`
    - `Content-Disposition: ContentDispositionHeader.attachment(component, "report")`
    - `Content-Type: application/octet-stream`
- **POST Validation & Archival Flow:**
  - Triggered whenever `hasMutationIntent || "POST".equalsIgnoreCase(method)`.
  - Validate `folder`: if null/blank → add `billing.moveMohFiles.error.folderRequired`; else if unrecognized → add `billing.moveMohFiles.error.invalidFolder` (NEVER silently fall back to `INBOX` on an unknown folder during mutation!).
  - Validate selection: if no non-blank `mohFile` AND blank/null `unzipfile` → add `billing.moveMohFiles.error.fileRequired`.
  - If valid and `hasMohFileMutationIntent`:
    - Resolve `folderPath`; if null/empty → add `billing.moveMohFiles.error.invalidFolder`.
    - For each `fileName` in selected files:
      1. URL-decode with UTF-8 (`URLDecoder.decode(fileName, StandardCharsets.UTF_8)`). Reject (return null → add `billing.moveMohFiles.error.fileMissing`) if decoded value contains `"/"`, `"\\"`, or `".."`, or fails `PathValidationUtils.validatePath(bareName, folderDir)` (catch `IllegalArgumentException` from malformed `%` escapes as well as `SecurityException`).
      2. Defense-in-depth containment check: verify file resides inside one of the configured EDT folders via `PathValidationUtils.validateExistingPath(file, edtFolderDir)`; catch ONLY `SecurityException` (allow programming errors such as `NullPointerException` to propagate!). If not contained → add `billing.moveMohFiles.error.invalidFileLocation`.
      3. If file does not exist → add `billing.moveMohFiles.error.fileMissing`.
      4. Otherwise move file into `ONEDT_ARCHIVE` (resolved via `PathValidationUtils.resolveConfiguredDirectory`, creating archive directory if needed). On success → add `billing.moveMohFiles.info.archived` with `file.getName()`; on `IOException`/`SecurityException` → add `billing.moveMohFiles.error.archiveFailed` with `file.getName()`.
  - If valid and `hasUnzipIntent`: allow unzip step during view-model assembly (`allowUnzip = true`).
  - Store all accumulated plain-text messages in `request.getSession()` via `WebUtils.addErrorMessage` / `WebUtils.addInfoMessage` (no raw `<br/>` markup!).
  - **Localized `MessageFormat` Apostrophe Handling:** When formatting localized patterns from `LocaleUtils.getMessage(locale, key)` with `MessageFormat`, escape single unescaped apostrophes (`'` → `''`) while preserving already-doubled `''` so French patterns like `"Impossible d'archiver {0}."` substitute `{0}` accurately.
- **View Model Assembly & Optional Unzip:**
  - If `resolvedFolder == null`, render `INBOX` as the display fallback (and if `folderParam` was non-blank on GET, record `billing.moveMohFiles.error.invalidFolder` in session).
  - If the folder's `ONEDT_*` property is missing/empty, log an error and return an empty file list view model with `projectHome`.
  - If `allowUnzip` and `unzipfile` is non-empty: validate bare filename via `PathValidationUtils.validatePath` inside `folderPath`, call `zip.unzipXML(folderPath, safeZipFile.getName())`. If `true`, add `billing.moveMohFiles.info.unzipped` to session; if `false`, set `unzipMessage = "(Cannot unzip)"`. On `SecurityException`, log warning and set `unzipMessage = "(Blocked: invalid file path)"`. On other `Exception`, log with `LogSafe.exceptionTrace(e)` and set `unzipMessage = "(Cannot unzip — see server logs)"`.
  - List files in `folderPath` (if directory exists), excluding subdirectories, dot-files (`name.startsWith(".")`), and `.sh` files (`name.endsWith(".sh")`).
  - Sort files newest-first by `lastModified` descending (matching `FileSortByDate`).
  - Format each file's `lastModified` as `yyyy-MM-dd` (`DateTimeFormatter` with `ZoneId.systemDefault()`) and compute `urlEncodedName = URLEncoder.encode(name, StandardCharsets.UTF_8)`.

---

## Security & Privacy

1. **Authorization Privileges (Checked BEFORE any parameter parsing, filesystem access, or DAO call):**
   - `ViewClinicNbrManage2Action`: `_admin` `"r"` via `SecurityInfoManager`; throw `SecurityException("missing required sec object (_admin)")`.
   - `billing/CA/ON/billingLreport` action: `_admin.billing` `"w"` via `SecurityInfoManager`; throw `SecurityException("missing required sec object (_admin.billing)")`.
   - `billing/CA/ON/moveMOHFiles` action: `_admin.billing` `"w"` via `SecurityInfoManager`; throw `SecurityException("missing required sec object (_admin.billing)")`.
2. **HTTP Method Enforcement:**
   - Any non-POST request carrying `mohFile` (non-blank) or `unzipfile` (non-blank) to `billing/CA/ON/moveMOHFiles` MUST be rejected with HTTP `405` + `Allow: POST`.
   - Struts action DI MUST follow CARLOS MVC Pattern 1 or Pattern 2 (`docs/architecture/mvc.md` — single constructor with constructor injection or prototype Spring bean, `transient` collaborators, zero mixed no-arg + injected constructors if using Pattern 2; ensure compatibility with Struts instantiation and `MutatorActionGetRejectionContractUnitTest`).
3. **Path Traversal & Symlink Defense:**
   - All filesystem reads, downloads, unzips, and moves MUST validate filenames and configured roots with `PathValidationUtils` (`validatePath`, `validatePathComponent`, `resolveConfiguredDirectory`, `validateGeneratedChildPath`, `validateExistingPath`).
   - Downloads MUST use `LinkOption.NOFOLLOW_LINKS` for both existence/regular-file check and stream open.
   - Any class performing a file sink MUST also call `PathValidationUtils` in the same file (to satisfy `SonarPathTraversalExclusionPolicyUnitTest` if S2083 exclusion is mapped in Phase C).
4. **No PHI / Sensitive Content in Logs or Errors:**
   - Never log MOH report file contents, patient names, or raw unsanitized filenames (`LogSafe.sanitize` / `LogSafe.exceptionTrace`).
   - Return fixed, generic operator error messages on read/security failures.
5. **XSS & CSP Hardening:**
   - Zero raw JSP scriptlets (`<% ... %>`, `<%= ... %>`) in `clinicNbrManage.jsp`, `billingLreport.jsp`, and `viewMOHFiles.jsp`.
   - Encode all dynamic HTML content/attributes/URIs with `<carlos:encode>` or `${carlos:for*}`.
   - Zero inline `<script>` logic and zero inline event attributes (`onclick`, `onchange`, `onsubmit`); serve behavior from same-origin external JS files under `src/main/webapp/js/`.
6. **Patient Isolation (`EReferAttachmentDataDaoImpl`):**
   - `getRecentByDocumentId` and `removeRecentByDocumentId` MUST filter strictly by `demographicNo`, `archived = FALSE`, and `created > expiry`.

---

## Acceptance Criteria

1. **Unit & Characterization Coverage:**
   - `Batch1CharacterizationTest` passes 100% against the clean-room implementation.
   - Fresh JUnit 5 BDD unit and integration tests cover:
     - All 64 `DemographicExtKey` constants, `getKey()`, `hasXml()`, and `demographicExtKeyMap()` collision handling.
     - `EReferAttachmentDataDaoImpl` on both H2 and MariaDB: `getRecentByDocumentId` patient/expiry/archive isolation and eager attachment initialization; `removeFromPendingQueue` Hibernate 7 composite-key bulk delete preserving non-empty parents and removing empty parents; `removeRecentByDocumentId` input validation and boundary isolation.
     - `ClinicNbr` trimming/defaults, fresh `ClinicNbrDao` implementation (`findAll` excluding `'D'` ordered by `nbrValue`, `addEntry`, `removeEntry`, missing-ID `0`), and `ViewClinicNbrManage2Action` view-model population + `_admin r` check.
     - Fresh Ontario MOH "L"-report action: `_admin.billing w` denial, request attribute vs parameter `filename` precedence, `"OU"` vs `"ES"` XSL selection, `folder` resolution (including `archive`), path-traversal HTTP `400` rejection, and read-error banner handling.
     - Fresh Ontario MOH return-files action: `_admin.billing w` denial, GET listing, GET `download` across all 4 EDT folders (200 + `no-store` + `nosniff` + `Content-Disposition` + `LogAction.addLogSynchronous` for `INBOX`/`ARCHIVE`; 400 for `OUTBOX`/`SENT`/dotfiles/`.sh`/traversal; 404 missing/symlink; 503 unconfigured), GET with `mohFile`/`unzipfile` → HTTP `405` + `Allow: POST`, POST validation (blank folder, unknown folder, missing files), POST archive move + session messages + `MessageFormat` apostrophe escaping, POST unzip success/failure/traversal, and propagation of non-`SecurityException` errors.
2. **JSP & Static Policy Gates:**
   - `mvn -o test-compile` and `mvn -o compile -Pjspc` succeed with 0 errors.
   - `clinicNbrManage.jsp`, `billingLreport.jsp`, and `viewMOHFiles.jsp` contain **0 raw scriptlets** and **0 inline JS handlers**.
   - `scripts/billing-moh-report.test.js` passes.
   - Checkstyle, SpotBugs, and `check_gpl2_only_compliance.py` report 0 violations on all new/modified Batch 1 files.
3. **End-to-End Browser Verification (Post-Batch / Phase C):**
   - Playwright suites `admin-clinic-nbr-codes`, `billing-on-clinic-nbr`, `billing-on-moh-files`, `billing-on-reports-inr-eoy`, and `gap-billing-moh-return-files` pass cleanly.
