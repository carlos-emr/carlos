# Clean-Room Specification — Track 1 Batch 1: Core Leaf Types, Clinic NBR Management & Ontario MOH Billing File / Legacy Report Workflows

- **Track / Batch:** Track 1, Batch 1 (Clean-Room v2.1 — `r2.1` All-in-One Option B)
- **Target Branch Baseline:** CARLOS EMR `release/2026.08` (Java 25, Struts 7, Spring 7, Hibernate 7, Tomcat 11, MariaDB/H2)
- **Architectural Standards:** `docs/architecture/mvc.md`, `docs/architecture/layer-names.md`, `docs/architecture/library-conventions.md`, `docs/architecture/dao-findall-ordering.md`, `docs/architecture/raw-jdbc-retirement.md`, `docs/JSP-REFACTORING-GUIDE.md`
- **External Provincial References:** `docs/billing/external/techspec_mcedt_ebs.md`, `docs/billing/external/mcedt_landing.md`, `docs/billing/moh-tech-spec-health-care-systems-manual.md`

---

## Scope & Purpose

Batch 1 delivers clean-room, `GPL-2.0-or-later`, CARLOS MVC + Java 25 implementations for four leaf-level areas of CARLOS EMR:

1. **Demographic Extension Key Enumeration (`DemographicExtKey`):** Minimal Tier B public enum defining the active canonical key names stored in the `demographicExt` table.
2. **eReferral Pending Attachment Data Access Layer (`EReferAttachmentDataDao` & `EReferAttachmentDataDaoImpl`):** Tier B DAO interface and concrete Spring `@Repository` implementation operating on `erefer_attachment_data` and `erefer_attachment` with strict patient isolation, parent-first pessimistic locking, and Hibernate 7-safe bulk deletion.
3. **Clinic NBR Reference Code Data Layer & Administration Screen (`ClinicNbr`, `ClinicNbrDao`, fresh Tier C DAO implementation, modernized `ViewClinicNbrManage2Action`, immutable view model DTOs, scriptlet-free `WEB-INF/jsp/admin/clinicNbrManage.jsp`, and external CSP-safe JavaScript):** Manages active and retired clinic RMA NBR reference codes in `clinic_nbr`.
4. **Ontario MOH / MCEDT Return-File Management, "L"-Report Rendering & Ontario MOH XSLT Stylesheets (`src/main/webapp/billing/CA/ON/ES.xsl` & `src/main/webapp/billing/CA/ON/OU.xsl`, fresh Tier C EDT folder enum, fresh Tier C Struts 7 actions, `@Service` collaborators, immutable Java 25 `record` view models, external CSP-safe scripts, and scriptlet-free `WEB-INF/jsp/billing/CA/ON/billingLreport.jsp` & `WEB-INF/jsp/billing/CA/ON/viewMOHFiles.jsp`):** Browses, downloads, unzips, archives, and renders Ontario Ministry of Health (MOH) Electronic Data Transfer (EDT) files stored under `ONEDT_*` directories.

Every newly authored source file MUST carry the standard CARLOS `GPL-2.0-or-later` copyright header, follow `docs/architecture/layer-names.md` naming conventions (Java-style acronym casing such as `On`, `Moh`, `Edt`, `Nbr`; no `*Utils`/`*Helper`/`*Bean`/`*Handler`/`*Prep` suffixes on new classes), and use Java 25 idioms (`record`, `java.nio.file.Files`, `java.time`, pattern-matching `switch`, `List.copyOf`). All Tier C replacement classes MUST use fresh, descriptive CARLOS MVC class names. All new JUnit 5 test methods MUST follow `should<Action>_<preposition><Condition>` BDD naming.

---

## External Contracts

### 1. `DemographicExtKey` (Tier B — Minimal Active Public API)

- **Package & Type:** `public enum io.github.carlos_emr.carlos.commn.model.enumerator.DemographicExtKey`
- **Active Enum Constants (strictly alphabetical — only the 3 active constants with external callers):**

| Enum Constant | Database Key (`getKey()`) | Untouched External Consumers |
|---|---|---|
| `MIDWIFE` | `"midwife"` | `DemographicManagerImpl`, `DemographicExtDao` |
| `NURSE` | `"nurse"` | `DemographicManagerImpl`, `DemographicExtDao` |
| `RESIDENT` | `"resident"` | `DemographicManagerImpl`, `DemographicExtDao` |

- **Preserved Public Method:**
  - `public String getKey()` — returns the exact database `key_val` string stored in `demographicExt`.
- **Pruned Dead Surface:** Do NOT recreate unused enum constants, unused inner parameter types, XML flag helpers, or static key-map builders.

---

### 2. `EReferAttachmentDataDao` & `EReferAttachmentDataDaoImpl` (Tier B Interface & Concrete `@Repository` Bean)

- **Interface Package & Type:** `public interface io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDataDao extends AbstractDao<EReferAttachmentData>`
- **Required Interface Methods (strictly alphabetical):**
  1. `EReferAttachmentData getRecentByDocumentId(Integer docId, String type, Integer demographicNo, Date expiry);`
  2. `void removeFromPendingQueue(EReferAttachmentData data);`
  3. `int removeRecentByDocumentId(int docId, String type, int demographicNo, Date expiry);`
- **Concrete Implementation Package & Type:** `public class io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDataDaoImpl extends AbstractDaoImpl<EReferAttachmentData> implements EReferAttachmentDataDao`
- **Spring Proxy Constraint:** MUST remain a non-`final` `@Repository` class with a public no-arg constructor calling `super(EReferAttachmentData.class)`. External callers (such as `OceanEReferralAttachmentUtil`) resolve this bean by its concrete class (`SpringUtils.getBean(EReferAttachmentDataDaoImpl.class)`), requiring CGLIB proxying to succeed.
- **Database Schema (Tier A — columns listed alphabetically per table):**
  - Table `erefer_attachment` (mapped by `EReferAttachment`):
    - `archived` (`TINYINT(1) DEFAULT 0`)
    - `created` (`DATETIME`)
    - `demographic_no` (`INT`)
    - `id` (`INT AUTO_INCREMENT PRIMARY KEY`)
  - Table `erefer_attachment_data` (mapped by `EReferAttachmentData` with composite key `EReferAttachmentDataCompositeKey`):
    - `erefer_attachment_id` (`INT`, part of composite PK, FK to `erefer_attachment.id`)
    - `lab_id` (`INT`, part of composite PK)
    - `lab_type` (`VARCHAR(20)`, part of composite PK)

---

### 3. Clinic NBR Data Layer & Administration Page

#### 3a. `ClinicNbr` Entity (Tier B — Preserved FQN & Alphabetical DDL Schema Contract)
- **Package & Class:** `public class io.github.carlos_emr.carlos.commn.model.ClinicNbr extends AbstractModel<Integer> implements Serializable`
- **Database Table & Columns (Tier A — table `clinic_nbr`, columns listed strictly alphabetically):**
  - `nbr_id` — `INT(11) NOT NULL AUTO_INCREMENT PRIMARY KEY` (entity primary identifier exposed via `getId()`)
  - `nbr_status` — `VARCHAR(1) DEFAULT NULL` (active record status defaults to `"A"`; soft-deleted records use `"D"`)
  - `nbr_string` — `TEXT DEFAULT NULL` (human-readable clinic description exposed via `getNbrString()`)
  - `nbr_value` — `VARCHAR(11) NOT NULL` (clinic RMA NBR code value exposed via `getNbrValue()`)
- **Tier B External Public ABI (strictly alphabetical — only these 3 active external getters are required by non-target callers):**
  - `public Integer getId()`
  - `public String getNbrString()`
  - `public String getNbrValue()`
- **Internal Mutation / Construction Semantics:** Batch 1's own DAO implementation and tests may construct and mutate `ClinicNbr` instances using clean internal or bean mutators that normalize `nbrValue` and `nbrString` by trimming leading/trailing whitespace and coalescing blank strings to `null`, while defaulting a newly created entity's status to `"A"`.

#### 3b. `ClinicNbrDao` Interface (Tier B) & Fresh Tier C `@Repository` Implementation
- **Package & Interface:** `public interface io.github.carlos_emr.carlos.commn.dao.ClinicNbrDao extends AbstractDao<ClinicNbr>`
- **Exact Preserved Method Signatures (alphabetical — required by non-target callers including `BillingOnDisplayViewModelAssembler` and `ClinicNbrManage2Action`):**
  - `int addEntry(String nbrValue, String nbrString);`
  - `ArrayList<ClinicNbr> findAll();` — exact return type `ArrayList<ClinicNbr>` is part of the Tier B ABI.
  - `Integer removeEntry(Integer id);`
- **Fresh Tier C Implementation:** Implement `ClinicNbrDao` extending `AbstractDaoImpl<ClinicNbr>` in a freshly named non-`final` `@Repository` class under `io.github.carlos_emr.carlos.commn.dao` with a public no-arg constructor calling `super(ClinicNbr.class)`.

#### 3c. Clinic NBR Administration View Gate & Scriptlet-Free JSP
- **External Struts Routes (Tier A, `struts-admin.xml`):**
  - `GET /admin/ViewClinicNbrManage` → `io.github.carlos_emr.carlos.admin.gate.ViewClinicNbrManage2Action` → result `"success"` → `/WEB-INF/jsp/admin/clinicNbrManage.jsp`.
  - `POST /admin/clinicNbrManage` → untouched non-target `ClinicNbrManage2Action` (JSON mutation endpoint; unchanged).
- **View Gate Modernization (`ViewClinicNbrManage2Action`):**
  - Implement as a non-`final` CARLOS MVC Pattern-2 Spring prototype bean (`@Component` + `@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)`) using constructor dependency injection (injecting `SecurityInfoManager` and `ClinicNbrDao`, keeping injected fields `transient` per Struts action guidelines, with a no-arg fallback constructor delegating via `SpringUtils` if needed for Struts instantiation).
  - Verify `_admin` `"r"` privilege BEFORE any DAO read, throwing `SecurityException` on denial.
  - Load active clinic NBR records via `ClinicNbrDao#findAll()` and server start time via `CarlosProperties.getInstance().getStartTime()`.
  - Project entities into immutable Java 25 `record` DTOs inside an immutable view model (snapshotting lists via `List.copyOf(...)` — never exposing mutable `ClinicNbr` JPA entities in the view model), stored as a request attribute for `clinicNbrManage.jsp`.
- **Verified External DOM, i18n & Wire Contracts (`WEB-INF/jsp/admin/clinicNbrManage.jsp`, 0 raw scriptlets — consumed by `scripts/admin-clinic-nbr-codes-playwright-checks.js` and `ClinicNbrManage2Action`):**
  - Root `<html>` element MUST declare an HTML-attribute-encoded `lang` attribute derived from the request locale language.
  - Include `/WEB-INF/jspf/csrf-token.jspf`.
  - Defense-in-depth authorization tag MUST redirect unauthorized viewers lacking `_admin` read privilege to context-relative `/securityError?type=_admin` (never manually prepending `${pageContext.request.contextPath}` inside `<c:redirect>`).
  - Resource bundle: `oscarResources`. Required i18n keys:
    - `admin.clinicNbrManage.titlePrefix`
    - `admin.clinicNbrManage.removeCode`
    - `admin.clinicNbrManage.currentCodes`
    - `admin.clinicNbrManage.removeSelected`
    - `admin.clinicNbrManage.addCode`
    - `admin.clinicNbrManage.value`
    - `admin.clinicNbrManage.description`
    - `admin.clinicNbrManage.addNewCode`
  - **Remove form:** POST `<form>` containing:
    - `<select id="xml_p_nbr" name="xml_p_nbr">` whose `<option>` elements carry each DTO's `id` as `value` and HTML-encoded `"<nbrValue> | <nbrString>"` text via `<carlos:encode>` (preventing stored XSS).
    - A submit control (`input[type="submit"]`) labelled with `admin.clinicNbrManage.removeSelected` inside the same `<form>` ancestor as `#xml_p_nbr`.
  - **Add form:** POST `<form>` containing:
    - Text input with `id="nbr_value"` and `name="nbr_value"`.
    - Text input with `id="nbr_string"` and `name="nbr_string"`.
    - A submit control (`input[type="submit"]`) labelled with `admin.clinicNbrManage.addNewCode` inside the same `<form>` ancestor as `#nbr_value` and `#nbr_string`.
  - **Externalized CSP-Safe JavaScript (`src/main/webapp/js/clinic-nbr-manage.js`):**
    - Zero inline `<script>` body and zero inline event attributes (`onclick`/`onsubmit`). Pass endpoint URL / context path via `data-*` attributes on the form/container.
    - Await `window.csrfTokenReady` (when present) before submitting mutations and supply the CSRF token in the POST request.
    - On Remove form submit: prevent default, disable submit controls during flight, POST `method=remove` and `nbr=<selected #xml_p_nbr value>` to `${contextPath}/admin/clinicNbrManage`, and parse the JSON response `{method, success, nbr, error}` produced by `ClinicNbrManage2Action`. When `success === true`, remove the matching `#xml_p_nbr` option (`value === String(json.nbr)`). When `success === false` or on transport/unexpected error, surface a clear non-PHI error message (`json.error` when present) and re-enable submit controls.
    - On Add form submit: prevent default, disable submit controls during flight, POST `method=add`, `nbr=<#nbr_value value>`, and `nbrDesc=<#nbr_string value>` to `${contextPath}/admin/clinicNbrManage`, and parse the JSON response `{method, success, id, nbr, nbrDesc, error}`. When `success === true`, construct a new `<option>` via DOM APIs (`.value = String(json.id)` and `.textContent = json.nbr + " | " + json.nbrDesc` — never HTML interpolation), append it to `#xml_p_nbr`, clear `#nbr_value` and `#nbr_string`, and select `String(json.id)`. When `success === false` or on transport/unexpected error, surface a clear error message and re-enable submit controls.
  - Layout, styling, headings, and non-hook markup outside the required DOM hooks and i18n keys are left to clean semantic HTML5 / Bootstrap design.

---

### 4. Ontario MOH / MCEDT Return-File Management, "L"-Report Rendering & XSLT Stylesheets

#### 4a. Ontario EDT Folder Configuration Contract
- Four closed Ontario MOH EDT folder identifiers (case-insensitive on input, implemented as a fresh Tier C enum):
  - `INBOX` → `CarlosProperties` key `ONEDT_INBOX` (direct file access/download permitted: **yes**)
  - `OUTBOX` → `CarlosProperties` key `ONEDT_OUTBOX` (direct file access/download permitted: **no**)
  - `SENT` → `CarlosProperties` key `ONEDT_SENT` (direct file access/download permitted: **no**)
  - `ARCHIVE` → `CarlosProperties` key `ONEDT_ARCHIVE` (direct file access/download permitted: **yes**)
- Resolve directory paths dynamically from `CarlosProperties.getInstance()` on demand rather than caching startup values in enum fields.

#### 4b. Ontario MOH "L"-Report Endpoint (`billing/CA/ON/billingLreport`)
- **External Struts Mapping (Tier A, `struts-billing.xml`):**
  - Action name: `billing/CA/ON/billingLreport` (implemented by a fresh Tier C Struts 7 Pattern-2 prototype action + `@Service` view-model assembler).
  - Result `"success"`: `/WEB-INF/jsp/billing/CA/ON/billingLreport.jsp`.
  - Also invoked via Struts `<result name="outside" type="chain">billing/CA/ON/billingLreport</result>` from untouched `oscarBilling/DocumentErrorReportUpload`, which sets request attribute `"filename"` (taking precedence over query/form parameter `"filename"`).
- **Inputs:**
  - Request attribute `"filename"` (preferred when non-null) or request parameter `"filename"` (default `""`).
  - Optional request parameter `"folder"` (absent or blank defaults to `INBOX`; non-blank values MUST resolve case-insensitively to a directly accessible folder — `INBOX` or `ARCHIVE` only; `OUTBOX`, `SENT`, or any unrecognized non-blank folder MUST be rejected with HTTP `400`).
- **Outputs:**
  - A request attribute holding an immutable Java 25 `record` view model exposing JSP-EL-compatible non-null properties for the filename, selected XSL stylesheet base name, and report XML text (coalescing null to `""`).
  - **PHI-Redacting `toString()`:** The view model MUST override `toString()` to emit only safe metadata (filename, stylesheet name, and content length — NEVER raw XML PHI content).
  - An optional error request attribute set to a fixed, generic, non-PHI operator error message when a validated file candidate cannot be read due to an I/O, symlink/non-regular-file, or security error.
  - On invalid filename OR invalid/disallowed non-blank `folder`: return HTTP `400 Bad Request` with a fixed, generic, non-PHI error message and Struts result `ActionSupport.NONE` without populating the view model or error attribute.
- **Verified External DOM & Script Contracts (`WEB-INF/jsp/billing/CA/ON/billingLreport.jsp`, 0 raw scriptlets — consumed by untouched `src/main/webapp/js/billing-moh-report.js`, `scripts/billing-moh-report.test.js`, and `scripts/billing-on-reports-inr-eoy-playwright-checks.js`):**
  - Root `<html>` element MUST declare an HTML-attribute-encoded `lang` attribute from the request locale language and a clean localized or descriptive CARLOS `<title>`.
  - Link `billing.css` and `extractedFromPages.css` under the application context path.
  - Provide a print stylesheet rule hiding `.noprint` elements when printing (`@media print { .noprint { display: none !important; } }`) because neither `billing.css` nor `extractedFromPages.css` defines `.noprint`.
  - Render a print button labelled with `<fmt:message key="global.btnPrint"/>` inside a `.noprint` container, wired via an external CSP-safe script under `src/main/webapp/js/` (`addEventListener`; zero inline `onclick`).
  - **Server Read-Error vs Client XSLT Rendering (Preventing `billing-moh-report.js` Null Dereference):**
    - Because untouched `billing-moh-report.js` unconditionally accesses `document.getElementById('MOHreport')`, `document.getElementById('MOHreportError')`, and `document.getElementById('MOHreportSource')` on `DOMContentLoaded` and sets `error.hidden = false` on parse failure:
      - When a server-side file-read error is **present**: render an alert container (`role="alert"`) displaying the HTML-encoded error message, and **omit both `#MOHreportSource` and `<script src=".../billing-moh-report.js">`** so only a single error banner is displayed and no uncaught JavaScript `TypeError` occurs.
      - When no server-side file-read error is present:
        - Link `${pageContext.request.contextPath}/js/billing-moh-report.js` (`defer`).
        - Render a hidden alert container with ID `MOHreportError`, `role="alert"`, and `hidden` attribute holding a clear operator-facing XML/XSLT display failure message (revealed by `billing-moh-report.js` when XML parsing or XSLT transformation fails).
        - Render an empty report mount container with ID `MOHreport`.
        - Render an accessible hidden `<label for="MOHreportSource">` and a hidden `<textarea id="MOHreportSource" hidden>` carrying `data-stylesheet` pointing to `<encoded contextPath>/billing/CA/ON/<encoded xslName>.xsl` and body `<carlos:encode>` of the report XML content.

#### 4c. Ontario MOH XSLT Stylesheets (`src/main/webapp/billing/CA/ON/ES.xsl` & `src/main/webapp/billing/CA/ON/OU.xsl`)
- **External Runtime Consumer:** Untouched `src/main/webapp/js/billing-moh-report.js` fetches `${contextPath}/billing/CA/ON/ES.xsl` or `OU.xsl` with `{ credentials: 'same-origin' }`, parses it as `application/xml`, loads it into `XSLTProcessor`, transforms the `<REPORT>` XML document into a DOM fragment via `transformToFragment(xml, document)`, requires `fragment.hasChildNodes() === true`, and mounts the result into `#MOHreport`. Verified end-to-end by `scripts/billing-on-reports-inr-eoy-playwright-checks.js` (which tests both `ES` and `OU` reports with minimal `<REPORT><REPORT-DTL>` payloads and checks `#MOHreport` displays the report name and report ID).
- **Shared XSLT & Security Requirements:**
  - Valid XSLT 1.0 (`<xsl:stylesheet version="1.0" xmlns:xsl="http://www.w3.org/1999/XSL/Transform">`) UTF-8 XML matching `/` and emitting a clean, semantic HTML5 report structure.
  - Extract XML values exclusively via `<xsl:value-of>` (NEVER `disable-output-escaping="yes"` and NEVER emitting `<script>` or inline event handlers) so untrusted XML values cannot inject HTML/JS into `#MOHreport`.
  - Render cleanly even when optional XML sections (`GROUP`, `PROVIDER`, `MEMBER-DTL`, `TOTAL-DTL`, `PATIENT`, `SERVICE-DTL1`) are absent.
  - Author fresh, clean semantic HTML5 markup and accessible table headings/sections (avoiding deprecated HTML4 presentational table attributes and inline font styles).
- **Ontario MOH Enrolment Summary XML Input Schema (`ES.xsl`):**
  - Report header (`REPORT/REPORT-DTL/`): `REPORT-NAME`, `REPORT-ID`, `REPORT-DATE`, `REPORT-AS-OF-DATE`.
  - Group metadata (`REPORT/GROUP/GROUP-DTL/`): `GROUP-TYPE`, `GROUP-ID`, `GROUP-NAME`.
  - Physician metadata (`REPORT/GROUP/PROVIDER/PROVIDER-DTL/`): `PROVIDER-NUMBER`, `PROVIDER-LAST-NAME`, `PROVIDER-FIRST-NAME`, `PROVIDER-MIDDLE-NAME`.
  - Repeating member breakdown rows (`REPORT/GROUP/PROVIDER/MEMBER-DTL`): `MEMBER-TYPE`, `MEMBER-TYPE-TOTAL`.
  - Total summary (`REPORT/GROUP/PROVIDER/TOTAL-DTL/`): `MEMBER-TOTAL`.
- **Ontario MOH Outside-Use / Service Detail XML Input Schema (`OU.xsl`):**
  - Report header (`REPORT/REPORT-DTL/`): `REPORT-NAME`, `REPORT-ID`, `REPORT-DATE`, `REPORT-PERIOD-START`, `REPORT-PERIOD-END`.
  - Group metadata (`REPORT/GROUP/GROUP-DTL/`): `GROUP-TYPE`, `GROUP-ID`, `GROUP-NAME`.
  - Physician metadata (`REPORT/GROUP/PROVIDER/PROVIDER-DTL/`): `PROVIDER-NUMBER`, `PROVIDER-LAST-NAME`, `PROVIDER-FIRST-NAME`, `PROVIDER-MIDDLE-NAME`.
  - Repeating patient service detail rows iterating `REPORT/GROUP/PROVIDER/PATIENT` and child `SERVICE-DTL1`:
    - Patient fields (`../PATIENT-DTL/`): `PATIENT-LAST-NAME`, `PATIENT-FIRST-NAME`, `PATIENT-HEALTH-NUMBER`, `PATIENT-BIRTHDATE`, `PATIENT-SEX`.
    - Service fields (`./`): `SERVICE-DATE`, `SERVICE-CODE`, `SERVICE-DESCRIPTION`, `SERVICE-AMT` (currency amount).

#### 4d. Ontario MOH Return-Files Listing, Download, Unzip & Archive Endpoint (`billing/CA/ON/moveMOHFiles`)
- **External Struts Mapping (Tier A, `struts-billing.xml`):**
  - Action name: `billing/CA/ON/moveMOHFiles` (implemented by a fresh Tier C Struts 7 Pattern-2 prototype action backed by fresh `@Service` collaborators for file transfer and view-model assembly).
  - Result `"success"`: `/WEB-INF/jsp/billing/CA/ON/viewMOHFiles.jsp`.
- **Locale Resolution:**
  - Resolve the message-bundle locale by delegating directly to `LocaleUtils.resolveBundleLocale(request)` (avoiding direct `request.getLocale()` / raw `Accept-Language` header handling and clearing FindSecBugs `SERVLET_HEADER`).
- **Supported HTTP Operations & Parameters:**
  1. **GET (no mutation intent, no `download`):** Lists regular files in the selected `folder` (`inbox` default; `outbox`, `sent`, `archive`). If `folder` is non-blank and unknown, records localized error `billing.moveMohFiles.error.invalidFolder` and renders `INBOX` as a safe display fallback. Never sets session attribute `"backupfilepath"`.
  2. **GET with `download=<filename>` (and no mutation intent):** Streams the requested regular file from `folder` (`INBOX` or `ARCHIVE` only) as an attachment and returns `ActionSupport.NONE`.
  3. **Non-POST with mutation intent (any non-blank `mohFile` value OR non-blank `unzipfile`):** MUST refuse with HTTP `405 Method Not Allowed`, header `Allow: POST`, a fixed generic non-PHI error message, and return `ActionSupport.NONE` without mutating any file.
  4. **POST with `folder` and `mohFile` (one or more values) and/or `unzipfile`:** Validates folder and selection, archives selected `mohFile` entries into `ONEDT_ARCHIVE`, optionally extracts `unzipfile` via `zip.unzipXML`, records localized plain-text info/error messages in session via `WebUtils.addInfoMessage` / `WebUtils.addErrorMessage`, assembles the view model (atomically popping flash messages into immutable lists), and returns `ActionSupport.SUCCESS`.
- **Required `oscarResources` i18n Keys:**
  - `admin.admin.viewMOHFiles`
  - `billing.moveMohFiles.error.folderRequired`
  - `billing.moveMohFiles.error.fileRequired`
  - `billing.moveMohFiles.error.invalidFolder`
  - `billing.moveMohFiles.error.fileMissing`
  - `billing.moveMohFiles.error.invalidFileLocation`
  - `billing.moveMohFiles.info.archived`
  - `billing.moveMohFiles.info.unzipped`
  - `billing.moveMohFiles.error.archiveFailed`
- **Request Attributes Set Before Returning `"success"`:**
  - A request attribute holding an immutable Java 25 `record` view model exposing:
    - Selected folder metadata (selected folder identifier, folder state flags for inbox/archive/outbox/sent, and whether direct file access is permitted).
    - An immutable `List` (via `List.copyOf(...)`) of file entry DTOs exposing raw display filename, UTF-8 URL-encoded filename, and formatted modification date.
    - Immutable error and info message lists (`List<String>`) atomically popped from session via `WebUtils.popMessages(...)` during view-model assembly.
    - Page-level unzip status message (non-null, `""` when no unzip notice is present).
  - A role-name request attribute (`"<userrole>,<user>"` derived from session attributes, or `","` when absent) for defense-in-depth JSP authorization.
- **Verified External DOM & Script Contracts (`WEB-INF/jsp/billing/CA/ON/viewMOHFiles.jsp`, 0 raw scriptlets — consumed by `scripts/billing-on-moh-files-playwright-checks.js`):**
  - Root `<html>` element MUST declare an HTML-attribute-encoded `lang` attribute from the request locale language.
  - Include `/WEB-INF/jspf/csrf-token.jspf`.
  - Defense-in-depth authorization tag checking `_admin`, `_admin.backup`, and `_admin.billing` read privileges against the session-derived role attribute, redirecting unauthorized viewers to context-relative `/securityError?type=_admin.billing` (never `/logoutPage` and never double-prefixed with context path).
  - Render error messages, info messages, and any non-empty unzip status message from the immutable view model via `<carlos:encode>` (no `sessionScope` lookups and no `<c:remove>` in the JSP).
  - Hidden view-dispatch POST `<form>` (pointing to `${pageContext.request.contextPath}/billing/CA/ON/moveMOHFiles`) containing hidden inputs `id="filename"` (`name="filename"`) and `id="reportFolder"` (`name="folder"`).
  - When viewing `INBOX`: archive POST `<form>` (pointing to `${pageContext.request.contextPath}/billing/CA/ON/moveMOHFiles`) containing an archive submit button (`input[type="submit"][value="Archive"]`), a select-all checkbox, and per-row checkboxes (`input[type="checkbox"][name="mohFile"]`) whose `value` attribute is the HTML-attribute-encoded raw filename (NOT the URL-encoded filename).
  - Folder selector `select[name="folder"]` with options `inbox`, `outbox`, `sent`, `archive` (clean single toolbar; no arbitrary file-count duplicate-toolbar threshold).
  - For `INBOX` and `ARCHIVE`: clickable view link carrying `data-filename` (HTML-attribute-encoded URL-encoded filename) displaying the HTML-encoded raw filename, plus a Download link pointing to `${pageContext.request.contextPath}/billing/CA/ON/moveMOHFiles?folder=<uriComponent>&download=<uriComponent>`.
  - For `OUTBOX` and `SENT`: plain HTML-encoded filename display (no Download link and no Archive checkboxes).
  - **Externalized CSP-Safe JavaScript (`src/main/webapp/js/billing-on-moh-files.js`):**
    - Zero inline `<script>` body and zero inline `onclick`/`onchange`/`onsubmit` attributes; attach all listeners via `addEventListener`.
    - Before submitting POST forms (view-dispatch or archive), await `window.csrfTokenReady` (if defined) so early clicks never race asynchronous CSRF token population, and ensure the active `CSRF-TOKEN` input is populated in the submitted form.
    - File view click: read raw `data-filename` and URL-decode it (mapping `+` to space before `decodeURIComponent`):
      - If the decoded filename ends with `.zip` (case-insensitive): inform the operator that archive files must be unzipped before viewing and do not submit an invalid report form.
      - Else if the uppercase first character is `"P"` or `"S"`: set `#filename` to the raw URL-encoded `data-filename` value and POST the view-dispatch form to `${contextPath}/servlet/io.github.carlos_emr.DocumentUploadServlet` (which URL-decodes its `filename` parameter).
      - Else if the uppercase first character is `"L"`: set `#filename` to the decoded filename and POST the view-dispatch form to `${contextPath}/billing/CA/ON/billingLreport`.
      - Else (including `"B"`, `"E"`, `"R"`, etc.): set `#filename` to the decoded filename and POST the view-dispatch form to `${contextPath}/oscarBilling/DocumentErrorReportUpload`.
      - In every POST view-dispatch branch, populate `#reportFolder` with the currently selected `select[name="folder"]` value.
    - Folder select change: validate against allowlist `["inbox", "outbox", "sent", "archive"]` and navigate to `${contextPath}/billing/CA/ON/moveMOHFiles?folder=<encodeURIComponent(folder)>`.
    - Select-all checkbox: synchronize checked state across all `input[name="mohFile"]` checkboxes.
    - Archive form submit: verify at least one `input[name="mohFile"]` checkbox is checked; if none, notify the operator and prevent submission.
  - Table markup, CSS styling, and non-hook button/heading/alert prose are left to clean semantic HTML5 / CARLOS UI conventions.

---

## Behavioral Requirements

### 1. `DemographicExtKey`
- Defines strictly the 3 active constants in alphabetical order: `MIDWIFE("midwife")`, `NURSE("nurse")`, and `RESIDENT("resident")`.
- `getKey()` returns the exact database key string for each constant.

### 2. `EReferAttachmentDataDao` & `EReferAttachmentDataDaoImpl`
- **`getRecentByDocumentId(Integer docId, String type, Integer demographicNo, Date expiry)`:**
  - Queries pending attachment-data rows matching `docId`, `type`, and a parent queue record belonging to `demographicNo` where `archived = false` and `created > expiry`, using parameterized queries only.
  - Returns `null` when no matching row exists.
  - When one or more rows match, returns the first matching row after eagerly initializing its parent queue's lazy attachment collection via `Hibernate.initialize(...)`.
  - Enforces strict patient isolation: a row queued for another `demographicNo` with the same `docId` and `type` MUST NEVER be returned.
- **`removeFromPendingQueue(EReferAttachmentData data)`:**
  - Resolves the parent queue ID, document/lab ID, and attachment type from `data`.
  - Acquires a parent-first pessimistic write lock on the parent queue row via `entityManager.find(EReferAttachment.class, queueId, LockModeType.PESSIMISTIC_WRITE)` — NEVER calling `entityManager.lock(...)` on a caller-supplied entity because callers pass detached instances across transaction boundaries.
  - Flushes pending persistence-context state and detaches `data`, the parent attachment reference, the locked parent instance, and any already-initialized matching child attachments BEFORE running bulk deletes so Hibernate 7 does not attempt invalid composite-key foreign-key nulling updates or re-persist deleted children via `CascadeType.PERSIST`.
  - Deletes the targeted `erefer_attachment_data` row via a parameterized bulk delete.
  - Conditionally deletes the parent `erefer_attachment` row via a parameterized bulk delete ONLY when zero child attachment-data rows remain for that queue ID (preserving the parent when sibling attachments remain).
- **`removeRecentByDocumentId(int docId, String type, int demographicNo, Date expiry)`:**
  - Rejects invalid scope inputs with `IllegalArgumentException` (fixed non-PHI message) whenever any of the following hold: `docId <= 0`, `demographicNo <= 0`, `type` is `null` or blank, or `expiry` is `null`.
  - Locks all matching unarchived parent queue rows (`demographicNo`, `archived = false`, `created > expiry`) using `LockModeType.PESSIMISTIC_WRITE` ordered ascending by parent queue `id` (deadlock-free lock order).
  - If no parent rows match, returns `0` without running a delete.
  - Detaches the locked parent rows (and any initialized matching children) before executing a parameterized bulk delete of attachment-data rows matching `docId`, `type`, and the locked parent queue IDs, returning the exact count of deleted rows.
  - **MUST NOT delete empty parent queue rows** (preserving caller semantics for `UnavailableHrmAttachmentService`).
  - Never modifies rows belonging to other patients, archived rows, or rows created at or before `expiry`.

### 3. Clinic NBR DAO & Management Screen
- **`findAll()`:** Returns an `ArrayList<ClinicNbr>` of all rows whose status is not `'D'` (including `NULL` status rows), ordered deterministically by `nbrValue` ascending with `id` ascending tie-breaker (per `dao-findall-ordering.md`).
- **`removeEntry(Integer id)`:** Looks up `ClinicNbr` by `id`; if found, updates its status to `"D"`, merges, and returns `id`. If absent or on persistence failure, returns `0`.
- **`addEntry(String nbrValue, String nbrString)`:** Persists a new `ClinicNbr` with trimmed/blank-to-null `nbrValue` and `nbrString` and active status `"A"`, returning its generated `id`, or `0` on failure.
- **`ViewClinicNbrManage2Action` & `clinicNbrManage.jsp`:** Action checks `_admin` `"r"`, populates immutable DTO records (never mutable entities); JSP encodes `nbrValue` and `nbrString` with `<carlos:encode>` and external JS populates new `<option>` nodes via `.textContent`.

### 4. Shared Pure-Java Ontario MOH Filename Validator & "L"-Report Rendering (`billing/CA/ON/billingLreport`)
- **Shared Pure-Java MOH Filename Validator (NO `FilenameUtils.getName`):**
  - Implement one shared pure-Java validator reused across "L"-report viewing, file download, archiving, and unzipping.
  - Reject null/blank names, null bytes (`\0`), path separators (`/` or `\`), parent-directory traversal (`..`), and leading-dot hidden filenames (starting with `.`), in addition to enforcing `PathValidationUtils.validatePathComponent` / `PathValidationUtils.validatePath` containment inside the configured EDT directory.
- **XSL Stylesheet Selection:** Select `"OU"` when `filename.length() >= 4` and characters at indices `2..4` equal `"OU"`; otherwise select `"ES"`.
- **Folder & Filename Validation:**
  - When `folder` is absent or blank, default to `INBOX`. When non-blank and either unrecognized or not directly accessible (`OUTBOX` or `SENT`), return HTTP `400 Bad Request` and `ActionSupport.NONE` without populating view-model or error attributes.
  - When `filename` is non-empty and fails the shared filename validator, return HTTP `400 Bad Request` and `ActionSupport.NONE`.
- **Unconfigured-Root Handling & File Reading:**
  - When `filename` is non-empty, resolve the configured `ONEDT_<FOLDER>` root explicitly; if null or blank, log safely without PHI and leave report contents empty rather than reading an unvalidated path.
  - Validate containment inside the configured root via `PathValidationUtils`.
  - Check `Files.exists(path, LinkOption.NOFOLLOW_LINKS)`: if absent, leave report contents empty without recording a file-read error.
  - If present but not a regular file under `LinkOption.NOFOLLOW_LINKS` (e.g., symlink or directory), treat as unreadable: log at `ERROR` with `LogSafe.sanitize`, leave report contents empty, and populate the error attribute with a fixed generic non-PHI error message.
  - If a regular file under `LinkOption.NOFOLLOW_LINKS`, read as UTF-8 (`StandardCharsets.UTF_8`), falling back to `StandardCharsets.ISO_8859_1` if UTF-8 decoding throws `CharacterCodingException` / `MalformedInputException`.
  - On `IOException` or `SecurityException`, log safely without PHI or file content, leave report contents empty, and populate the error attribute with a fixed generic non-PHI message.

### 5. Ontario MOH Return-Files Management (`billing/CA/ON/moveMOHFiles`)
- **Mutation Intent & HTTP Method Guard:**
  - Filter `request.getParameterValues("mohFile")` to non-null, non-blank entries.
  - Mutation intent exists whenever at least one non-blank `mohFile` entry is supplied OR `unzipfile` is non-null and non-blank.
  - Any non-POST request carrying mutation intent MUST return HTTP `405 Method Not Allowed` with header `Allow: POST` and `ActionSupport.NONE` without touching the filesystem.
- **Download Flow (`GET` with non-null `download` parameter and no mutation intent):**
  - Return HTTP `400 Bad Request` (`ActionSupport.NONE`) if `folder` is unrecognized, not directly accessible (`OUTBOX` or `SENT`), or `download` is blank or fails the shared pure-Java validator.
  - Return HTTP `503 Service Unavailable` (`ActionSupport.NONE`) if the folder's configured `ONEDT_*` property is missing or blank.
  - Validate the filename component and directory containment via `PathValidationUtils` (mapping `SecurityException` to HTTP `400`).
  - Verify `Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)`; if false, return HTTP `404 Not Found` (`ActionSupport.NONE`).
  - **Open-Before-Audit Ordering:** Open `Files.newInputStream(target, LinkOption.NOFOLLOW_LINKS)` first inside try-with-resources (mapping `NoSuchFileException` to HTTP `404`), THEN record a synchronous audit log entry via `LogAction.addLogSynchronous(loggedInInfo, ...)` naming only safe folder metadata (never PHI), set response headers (`Cache-Control: no-store`, `X-Content-Type-Options: nosniff`, `Content-Type: application/octet-stream`, attachment `Content-Disposition` built safely via `ContentDispositionHeader`), and stream bytes to `response.getOutputStream()`.
- **POST Validation, Archiving & Unzipping:**
  - Validate `folder`: blank → localized `billing.moveMohFiles.error.folderRequired`; unrecognized → localized `billing.moveMohFiles.error.invalidFolder` (never silently defaulting to `INBOX` on mutation).
  - Validate selection: if neither a non-blank `mohFile` nor a non-blank `unzipfile` is present → localized `billing.moveMohFiles.error.fileRequired`.
  - When archiving selected `mohFile` entries:
    - Verify the source folder and `ONEDT_ARCHIVE` directories are configured and resolved via `PathValidationUtils` (creating the archive directory if absent; reporting localized error if unconfigured).
    - Treat each submitted `mohFile` value as a raw filename (**do NOT call `URLDecoder.decode`**).
    - Validate each filename with the shared validator and `PathValidationUtils.validatePath(fileName, sourceFolderDir)`, verify it is an existing regular file under `LinkOption.NOFOLLOW_LINKS`, and move it into `ONEDT_ARCHIVE` **without `StandardCopyOption.REPLACE_EXISTING`** (treating collisions `FileAlreadyExistsException`, I/O errors, or `SecurityException` as archive failure rather than silently overwriting existing archived files). Record localized `billing.moveMohFiles.info.archived`, `billing.moveMohFiles.error.fileMissing`, `billing.moveMohFiles.error.invalidFileLocation`, or `billing.moveMohFiles.error.archiveFailed` messages accordingly (allowing unexpected programming errors such as `NullPointerException` to propagate rather than swallowing `Exception`).
  - When formatting localized patterns from `LocaleUtils.getMessage(locale, key)` with `MessageFormat`, safely double single unescaped apostrophes while preserving already-doubled `''` so French patterns format `{0}` accurately.
  - Record all accumulated plain-text messages in session via `WebUtils.addErrorMessage` / `WebUtils.addInfoMessage` (never raw HTML markup).
- **View-Model Assembly, Optional Unzip, Atomic Directory Snapshot & Atomic Flash Pop:**
  - On unrecognized `folder` during GET, record `billing.moveMohFiles.error.invalidFolder` and fall back to listing `INBOX`.
  - On unconfigured `ONEDT_*` root, log safely without PHI and return an empty file list with atomically popped flash messages.
  - When authorized POST unzip is requested (`unzipfile` non-blank and folder valid): validate `unzipfile` with the shared validator, require a case-insensitive `.zip` extension (`Locale.ROOT`), verify containment and regular-file status under `LinkOption.NOFOLLOW_LINKS`, and invoke `zip.unzipXML(...)`. Record `billing.moveMohFiles.info.unzipped` on success or populate a generic non-PHI `unzipMessage` on failure/security refusal (logging via `LogSafe`).
  - Enumerate directory entries atomically: call `Files.readAttributes(entry, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS)` ONCE per entry to retain only regular non-symlink, non-dot-prefixed files and capture `lastModifiedTime` in a value snapshot BEFORE sorting. Sort newest-first by captured `lastModifiedTime` descending with a deterministic filename tie-breaker. Format timestamps as `yyyy-MM-dd` (`DateTimeFormatter` + `ZoneId.systemDefault()`) and compute UTF-8 URL-encoded filenames for view links.
  - At the end of view-model assembly, atomically pop session error and info flash lists via `WebUtils.popMessages(...)` into immutable lists on the view model.

---

## Security & Privacy

1. **Authorization Privileges (Checked BEFORE any parameter parsing, filesystem access, or DAO call):**
   - `ViewClinicNbrManage2Action`: `_admin` `"r"` via `SecurityInfoManager`; throw `SecurityException` on denial.
   - `billing/CA/ON/billingLreport` action: `_admin.billing` `"w"` via `SecurityInfoManager`; throw `SecurityException` on denial.
   - `billing/CA/ON/moveMOHFiles` action: `_admin.billing` `"w"` via `SecurityInfoManager`; throw `SecurityException` on denial.
2. **HTTP Method Enforcement & DI Hygiene:**
   - Any non-POST request carrying non-blank `mohFile` or `unzipfile` to `billing/CA/ON/moveMOHFiles` MUST fail with HTTP `405` + `Allow: POST`.
   - All Struts actions use CARLOS MVC Pattern-2 prototype DI (`@Component @Scope(SCOPE_PROTOTYPE)`, non-`final`, constructor injection with `transient` fields).
3. **Path Traversal, Dot-File & Symlink Defense:**
   - All filesystem reads, downloads, unzips, and moves MUST enforce the shared pure-Java filename validator (no `FilenameUtils.getName`; blocking `\0`, `/`, `\`, `..`, and leading `.`) AND `PathValidationUtils` containment checks.
   - Every existence/regular-file check, attribute read, and stream open MUST use `LinkOption.NOFOLLOW_LINKS`.
   - Archive moves MUST NOT use `StandardCopyOption.REPLACE_EXISTING`.
   - Downloads MUST open the file stream BEFORE recording the synchronous audit log.
   - Any class performing a file sink MUST also invoke `PathValidationUtils` in the same file (Sonar S2083 policy).
4. **No PHI / Sensitive Content in Logs, `toString()`, or Errors:**
   - The "L"-report view model MUST override `toString()` to redact raw MOH XML `fileContents`.
   - Never log MOH XML contents, patient identifiers, or unsanitized filenames (`LogSafe.sanitize` / `LogSafe.exceptionTrace`).
   - Return fixed, generic, non-PHI error responses on validation, I/O, and security failures.
5. **XSS, XSLT, Locale & CSP Hardening:**
   - Zero raw JSP scriptlets (`<% ... %>`, `<%= ... %>`) in `clinicNbrManage.jsp`, `billingLreport.jsp`, and `viewMOHFiles.jsp`.
   - Encode all dynamic outputs with `<carlos:encode>` or `${carlos:for*}`; declare `<html lang>` on all three JSPs.
   - Zero inline `<script>` bodies and zero inline event attributes (`onclick`, `onchange`, `onsubmit`); serve behavior from same-origin external scripts under `src/main/webapp/js/`.
   - `ES.xsl` and `OU.xsl` MUST NOT use `disable-output-escaping="yes"` or emit active script content.
   - Resolve request locale via `LocaleUtils.resolveBundleLocale(request)` (eliminating FindSecBugs `SERVLET_HEADER`).
6. **Patient Isolation & Concurrency Safety (`EReferAttachmentDataDaoImpl`):**
   - `getRecentByDocumentId` and `removeRecentByDocumentId` strictly isolate by `demographicNo`, `archived = false`, and `created > expiry`.
   - `removeFromPendingQueue` and `removeRecentByDocumentId` acquire parent-first `PESSIMISTIC_WRITE` locks and detach managed entities before bulk deletes.

---

## Acceptance Criteria

1. **Unit, Integration & Characterization Coverage (ALL new JUnit 5 tests MUST use `should<Action>_<preposition><Condition>` BDD naming):**
   - `Batch1CharacterizationTest` passes 100% against the clean-room implementation.
   - Fresh JUnit 5 BDD unit and integration tests cover:
     - `DemographicExtKey`: the 3 active constants (`MIDWIFE`, `NURSE`, `RESIDENT`) and exact `getKey()` strings.
     - `EReferAttachmentDataDao` & `EReferAttachmentDataDaoImpl` (H2 and MariaDB): `getRecentByDocumentId` patient/expiry/archive isolation and eager attachment initialization; `removeFromPendingQueue` parent-first `PESSIMISTIC_WRITE` lock + detach (including detached caller inputs) preserving non-empty parents and deleting empty parents; `removeRecentByDocumentId` input validation, ascending-`id` locking, returning `0` when empty, boundary isolation, and NOT deleting empty parent rows.
     - `ClinicNbr` trimming/defaults, fresh `ClinicNbrDao` implementation (`findAll` excluding `'D'` ordered by `nbrValue, id`, `addEntry`, `removeEntry`, missing-ID `0`), and Pattern-2 DI `ViewClinicNbrManage2Action` immutable DTO view model + `_admin r` check.
     - Fresh Ontario MOH "L"-report action & assembler: `_admin.billing w` denial, request attribute vs parameter `filename` precedence, `"OU"` vs `"ES"` XSL selection, view model `toString()` PHI redaction, HTTP `400` `NONE` for disallowed/unknown non-blank folders (`OUTBOX`/`SENT`/unknown) and invalid filenames (traversal, null bytes, leading `.`), unconfigured-root handling, UTF-8 + `ISO-8859-1` fallback reading, and `SUCCESS` + single server error banner (omitting `#MOHreportSource` and `billing-moh-report.js`) on an unreadable/non-regular target.
     - Fresh `ES.xsl` & `OU.xsl` XSLT 1.0 tests verifying valid XML/XSLT transformation on both full Ontario MOH `<REPORT>` XML payloads (all header, group, provider, member/total or patient/service elements) and minimal `<REPORT><REPORT-DTL>` payloads, with proper XML escaping and zero legacy HTML4 attributes.
     - Fresh Ontario MOH return-files action, assembler & transfer service: `_admin.billing w` denial, `LocaleUtils.resolveBundleLocale(request)` delegation, GET listing with atomic `Files.readAttributes` snapshot + `NOFOLLOW_LINKS` + dot-file exclusion + atomic `WebUtils.popMessages`, GET `download` across all 4 EDT folders (`200` + security headers + stream opened BEFORE `LogAction.addLogSynchronous` for `INBOX`/`ARCHIVE`; `400` for `OUTBOX`/`SENT`/dotfiles/traversal; `404` missing/symlink; `503` unconfigured), non-POST with `mohFile`/`unzipfile` → HTTP `405` + `Allow: POST`, POST validation (blank/unknown folder, empty selection), POST archive move with raw `displayName` (no `URLDecoder.decode`), no `REPLACE_EXISTING` collision safety, French `MessageFormat` apostrophe escaping, POST unzip `.zip` validation + success/failure/traversal, and propagation of non-`SecurityException` errors.
2. **JSP, JS & Static Policy Gates:**
   - `mvn -o test-compile` and `mvn -o compile -Pjspc` succeed with 0 errors.
   - `clinicNbrManage.jsp`, `billingLreport.jsp`, and `viewMOHFiles.jsp` contain **0 raw scriptlets**, **0 inline JS handlers**, and valid `<html lang>`.
   - `scripts/billing-moh-report.test.js` passes.
   - Checkstyle, SpotBugs (0 FindSecBugs `SERVLET_HEADER`), BDD naming checks, and `check_gpl2_only_compliance.py` report 0 violations on all Batch 1 files.
3. **End-to-End Browser Verification (Post-Batch / Phase C):**
   - Playwright suites `admin-clinic-nbr-codes`, `billing-on-moh-files`, `billing-on-reports-inr-eoy` (including `ES.xsl` and `OU.xsl` rendering and malformed XML error display), and `gap-billing-moh-return-files` pass cleanly.
