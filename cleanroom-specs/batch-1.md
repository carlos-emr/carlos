# Clean-Room Specification — Track 1 Batch 1: Core Leaf Types, Clinic NBR Management & Ontario MOH Billing File / Legacy Report Workflows

- **Track / Batch:** Track 1, Batch 1 (Clean-Room v2 — `r2`)
- **Target Branch Baseline:** CARLOS EMR `release/2026.08` (Java 25, Struts 7, Spring 7, Hibernate 7, Tomcat 11, MariaDB/H2)
- **Architectural Standards:** `docs/architecture/mvc.md`, `docs/architecture/layer-names.md`, `docs/architecture/library-conventions.md`, `docs/architecture/dao-findall-ordering.md`, `docs/architecture/raw-jdbc-retirement.md`, `docs/JSP-REFACTORING-GUIDE.md`
- **External Provincial References:** `docs/billing/external/techspec_mcedt_ebs.md`, `docs/billing/external/mcedt_landing.md`, `docs/billing/moh-tech-spec-health-care-systems-manual.md`

---

## Scope & Purpose

Batch 1 replaces four cohesive, leaf-level areas of CARLOS EMR with clean-room, `GPL-2.0-or-later`, CARLOS MVC + Java 25 implementations:

1. **Demographic Extension Key Enumeration (`DemographicExtKey`):** Minimal Tier B public enum defining the active canonical key names stored in the `demographicExt` table.
2. **eReferral Pending Attachment Data DAO (`EReferAttachmentDataDaoImpl`):** Tier B Spring `@Repository` implementation of `EReferAttachmentDataDao` operating on `erefer_attachment_data` and `erefer_attachment` with parent-first pessimistic locking and Hibernate 7-safe bulk deletion.
3. **Clinic NBR Reference Code Data Layer & Administration Screen (`ClinicNbr`, `ClinicNbrDao`, fresh Tier C DAO implementation, modernized `ViewClinicNbrManage2Action`, immutable view model DTOs, and scriptlet-free `WEB-INF/jsp/admin/clinicNbrManage.jsp`):** Tier B entity/DAO interface + fresh Tier C DAO implementation + Pattern-2 Spring prototype DI view gate + scriptlet-free administration UI for managing clinic RMA NBR codes in `clinic_nbr`.
4. **Ontario MOH / MCEDT Return-File Management & "L"-Report Rendering (fresh Tier C EDT folder enum, fresh Tier C Struts 7 actions, `@Service` file-transfer service and view-model assemblers, Java 25 `record` view models, externalized CSP-safe scripts, and scriptlet-free `WEB-INF/jsp/billing/CA/ON/billingLreport.jsp` & `WEB-INF/jsp/billing/CA/ON/viewMOHFiles.jsp`):** Manages browsing, downloading, unzipping, archiving, and XSLT rendering of Ontario Ministry of Health (MOH) Electronic Data Transfer (EDT) files stored under `ONEDT_*` directories.

Every newly authored source file MUST carry the standard CARLOS `GPL-2.0-or-later` copyright header, follow `docs/architecture/layer-names.md` naming conventions (Java-style acronym casing such as `On`, `Moh`, `Edt`, `Nbr`; no `*Utils`/`*Helper`/`*Bean`/`*Handler`/`*Prep` suffixes on new classes), and use Java 25 idioms (`record`, `java.nio.file.Files`, `java.time`, pattern-matching `switch`, `List.copyOf`). All Tier C replacement classes MUST use fresh, descriptive CARLOS MVC class names. All new JUnit 5 test methods MUST follow `should<Action>_<preposition><Condition>` BDD naming.

---

## External Contracts

### 1. `DemographicExtKey` (Tier B — Minimal Active Public API)

- **Package & Type:** `public enum io.github.carlos_emr.carlos.commn.model.enumerator.DemographicExtKey`
- **Active Enum Constants (strictly alphabetical — only the 3 active constants with external callers):**

| Enum Constant | Database Key (`getKey()`) | External Usage |
|---|---|---|
| `MIDWIFE` | `"midwife"` | `DemographicManagerImpl` & `DemographicExtDao` |
| `NURSE` | `"nurse"` | `DemographicManagerImpl` & `DemographicExtDao` |
| `RESIDENT` | `"resident"` | `DemographicManagerImpl` & `DemographicExtDao` |

- **Preserved Public Method:**
  - `public String getKey()` — returns the exact database `key_val` string stored in `demographicExt`.
- **Pruned Dead Surface:** Do NOT recreate any unused enum constants, unused inner parameter types, XML flag helpers, or static key-map builders.

---

### 2. `EReferAttachmentDataDaoImpl` (Tier B — Preserved Concrete `@Repository` Bean)

- **Package & Class:** `public class io.github.carlos_emr.carlos.commn.dao.EReferAttachmentDataDaoImpl extends AbstractDaoImpl<EReferAttachmentData> implements EReferAttachmentDataDao`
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
- **Required Interface Methods (`EReferAttachmentDataDao`, alphabetical):**
  1. `public EReferAttachmentData getRecentByDocumentId(Integer docId, String type, Integer demographicNo, Date expiry)`
  2. `public void removeFromPendingQueue(EReferAttachmentData data)`
  3. `public int removeRecentByDocumentId(int docId, String type, int demographicNo, Date expiry)`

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
- **Internal Mutation / Construction Semantics:** Batch 1's own DAO implementation and tests may construct and mutate `ClinicNbr` instances using clean internal/package-private or bean mutators that normalize `nbrValue` and `nbrString` by trimming leading/trailing whitespace and coalescing blank strings to `null`, while defaulting a newly created entity's status to `"A"`.

#### 3b. `ClinicNbrDao` Interface (Tier B) & Fresh Tier C `@Repository` Implementation
- **Package & Interface:** `public interface io.github.carlos_emr.carlos.commn.dao.ClinicNbrDao extends AbstractDao<ClinicNbr>`
- **Exact Preserved Method Signatures (alphabetical — required by non-target callers including `BillingOnDisplayViewModelAssembler` and `ClinicNbrManage2Action`):**
  - `int addEntry(String nbrValue, String nbrString);`
  - `ArrayList<ClinicNbr> findAll();` — exact return type `ArrayList<ClinicNbr>` is part of the Tier B ABI.
  - `Integer removeEntry(Integer id);`
- **Fresh Tier C Implementation:** Implement `ClinicNbrDao` extending `AbstractDaoImpl<ClinicNbr>` in a freshly named non-`final` `@Repository` class under `io.github.carlos_emr.carlos.commn.dao` (for example `JpaClinicNbrDao`) with a public no-arg constructor calling `super(ClinicNbr.class)`.

#### 3c. Clinic NBR Administration View Gate & Scriptlet-Free JSP
- **External Struts Routes (Tier A, `struts-admin.xml`):**
  - `GET /admin/ViewClinicNbrManage` → `io.github.carlos_emr.carlos.admin.gate.ViewClinicNbrManage2Action` → result `"success"` → `/WEB-INF/jsp/admin/clinicNbrManage.jsp`.
  - `POST /admin/clinicNbrManage` → existing non-target `ClinicNbrManage2Action` (JSON mutation endpoint; unchanged).
- **View Gate Modernization (`ViewClinicNbrManage2Action`):**
  - Refactor `ViewClinicNbrManage2Action` to a **non-`final`** CARLOS MVC Pattern-2 Spring prototype bean (`@Component` + `@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)`) using constructor dependency injection (injecting `SecurityInfoManager` and `ClinicNbrDao`, keeping injected fields `transient` per Struts action guidelines).
  - Check `_admin` `"r"` privilege BEFORE any DAO read, throwing `SecurityException("missing required sec object (_admin)")`.
  - Load active clinic NBR records via `ClinicNbrDao#findAll()` and server start time via `CarlosProperties.getInstance().getStartTime()`.
  - Project entities into **immutable Java 25 `record` DTOs** (for example `ClinicNbrOptionDto(Integer id, String nbrValue, String nbrString)`) inside an immutable `ClinicNbrManageViewModel` (snapshotting the list with `List.copyOf(...)` — NEVER exposing mutable `ClinicNbr` JPA entities in the view model!), stored under a request attribute for `clinicNbrManage.jsp`.
- **DOM, Form & AJAX Contracts (`WEB-INF/jsp/admin/clinicNbrManage.jsp`, 0 raw scriptlets):**
  - Root `<html>` element MUST declare an HTML-attribute-encoded `lang` attribute derived from the request locale language (`pageContext.request.locale.language`).
  - Defense-in-depth `<security:oscarSec>` tag MUST redirect unauthorized viewers via `<c:redirect url="/securityError?type=_admin"/>` (context-relative URL; do NOT manually prepend `${pageContext.request.contextPath}` inside `<c:redirect>`).
  - Page title uses `<fmt:message key="admin.clinicNbrManage.titlePrefix"/>` followed by HTML-encoded `startTime`.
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
    - A `<select>` with `id="xml_p_nbr"` and `name="xml_p_nbr"` whose `<option>` elements carry each DTO's `id` as `value` and HTML-encoded `"<nbrValue> | <nbrString>"` text via `<carlos:encode>` (preventing stored XSS).
    - A submit control (`input[type="submit"]`, `name="subbutton"`) labelled with `admin.clinicNbrManage.removeSelected` inside the same `<form>` ancestor as `#xml_p_nbr`.
  - **Add form:** POST `<form>` containing:
    - Text input with `id="nbr_value"` and `name="nbr_value"`.
    - Text input with `id="nbr_string"` and `name="nbr_string"`.
    - A submit control (`input[type="submit"]`, `name="subbutton"`) labelled with `admin.clinicNbrManage.addNewCode` inside the same `<form>` ancestor as `#nbr_value` and `#nbr_string`.
  - **Externalized CSP-Safe JavaScript (`src/main/webapp/js/clinic-nbr-manage.js`):**
    - Zero inline `<script>` body and zero inline event attributes (`onclick`/`onsubmit`). Pass endpoint URL / context path via `data-*` attributes on the form/container.
    - On Remove form submit: prevent default, disable all `input[type="submit"]`, POST `method=remove` and `nbr=<selected #xml_p_nbr value>` (preserving CSRF token handling), parse JSON `{method, success, nbr, error}`. When `success === true`, remove the matching `#xml_p_nbr` option (`value === String(json.nbr)`). When `success === false`, display `json.error` via `alert`. Re-enable submit controls on completion or failure.
    - On Add form submit: prevent default, disable all `input[type="submit"]`, POST `method=add`, `nbr=<#nbr_value value>`, and `nbrDesc=<#nbr_string value>`, parse JSON `{method, success, id, nbr, nbrDesc, error}`. When `success === true`, create a new `<option>` element with `.value = String(json.id)` and `.textContent = json.nbr + " | " + json.nbrDesc` (DOM text node only — never HTML interpolation!), append it to `#xml_p_nbr`, clear `#nbr_value` and `#nbr_string`, and select `String(json.id)` in `#xml_p_nbr`. When `success === false`, display `json.error` via `alert`. Re-enable submit controls on completion or failure.
    - On an unknown `json.method`, display a clear administrator-contact alert naming `json.method`.

---

### 4. Ontario MOH / MCEDT Return-File Management & "L"-Report Rendering

#### 4a. Ontario EDT Folder Configuration Contract
- Four closed Ontario MOH EDT folder identifiers (case-insensitive on input, e.g., fresh enum `OnEdtFolder`):
  - `INBOX` → `CarlosProperties` key `ONEDT_INBOX` (direct file access/download permitted: **yes**)
  - `OUTBOX` → `CarlosProperties` key `ONEDT_OUTBOX` (direct file access/download permitted: **no**)
  - `SENT` → `CarlosProperties` key `ONEDT_SENT` (direct file access/download permitted: **no**)
  - `ARCHIVE` → `CarlosProperties` key `ONEDT_ARCHIVE` (direct file access/download permitted: **yes**)
- Resolve directory paths dynamically from `CarlosProperties.getInstance().getProperty("ONEDT_" + folder.name())` on demand rather than caching startup values in enum fields.

#### 4b. Ontario MOH "L"-Report Endpoint (`billing/CA/ON/billingLreport`)
- **External Struts Mapping (Tier A, `struts-billing.xml`):**
  - Action name: `billing/CA/ON/billingLreport` (implemented by a fresh Tier C Struts 7 action, e.g., `ViewOnMohReport2Action`, backed by a fresh assembler such as `OnMohReportViewModelAssembler`).
  - Result `"success"`: `/WEB-INF/jsp/billing/CA/ON/billingLreport.jsp`.
  - Also invoked via Struts `<result name="outside" type="chain">billing/CA/ON/billingLreport</result>` from `oscarBilling/DocumentErrorReportUpload`, which sets request attribute `"filename"` (taking precedence over query/form parameter `"filename"`).
- **Inputs:**
  - Request attribute `"filename"` (preferred when non-null) or request parameter `"filename"` (default `""`).
  - Optional request parameter `"folder"` (absent or blank defaults to `INBOX`; non-blank values MUST resolve case-insensitively to an accessible folder — `INBOX` or `ARCHIVE` only; `OUTBOX`, `SENT`, or any unrecognized non-blank folder MUST be rejected with HTTP `400`).
- **Outputs:**
  - Request attribute `"lreportModel"` holding an immutable Java 25 `record` view model (e.g., `OnMohReportViewModel`) exposing JSP-EL-compatible properties `filename`, `xslName`, and `fileContents` (all non-null, coalescing null to `""`).
  - **PHI-Redacting `toString()`:** `OnMohReportViewModel` MUST override `toString()` so it emits only safe metadata (`filename`, `xslName`, and redacted content length — NEVER raw `fileContents` XML PHI).
  - Optional request attribute `"readError"` set to a fixed, generic, non-PHI operator error message when a validated regular-file candidate cannot be read due to an I/O, symlink/non-regular-file, or security error.
  - On invalid filename (failing the shared pure-Java validator) OR invalid/disallowed non-blank `folder` (`OUTBOX`, `SENT`, or unrecognized): return HTTP `400 Bad Request` with a fixed, generic, non-PHI error message and Struts result `ActionSupport.NONE` without populating `"lreportModel"` or `"readError"`.
- **JSP & Script Contracts (`WEB-INF/jsp/billing/CA/ON/billingLreport.jsp`, 0 raw scriptlets):**
  - Root `<html>` element MUST declare an HTML-attribute-encoded `lang` attribute from the request locale language.
  - Document `<title>` MUST be `MOH Report`.
  - Restore stylesheet links for `billing.css` and `extractedFromPages.css` under the application context path.
  - Link `${pageContext.request.contextPath}/js/billing-moh-report.js` (`defer`) and an external CSP-safe print-button script under `src/main/webapp/js/` (e.g., `billing-on-moh-report-print.js`; zero inline `onClick` handlers).
  - **Required Tier A DOM Elements & Selectors (consumed by `billing-moh-report.js`, `scripts/billing-moh-report.test.js`, and Playwright):**
    - When server-side `readError` is non-empty, render an alert element (`role="alert"`) displaying the HTML-encoded `readError` message AND **suppress rendering the JS `#MOHreportError` element** so only one error banner is displayed.
    - When `readError` is empty, render a hidden alert container with ID `MOHreportError` and `role="alert"` holding a clear operator-facing XML/XSLT display failure message (revealed by `billing-moh-report.js` if XSLT transformation fails on malformed XML).
    - Render an empty report mount container with ID `MOHreport`.
    - Render an accessible hidden label associated with `MOHreportSource` and a hidden `<textarea>` with ID `MOHreportSource`, a `data-stylesheet` attribute resolving to `<encoded contextPath>/billing/CA/ON/<encoded lreportModel.xslName>.xsl`, and its body containing `<carlos:encode value="${lreportModel.fileContents}"/>`.
    - Render a print button labelled with `<fmt:message key="global.btnPrint"/>` inside a `.noprint` header container, bound via external JS `addEventListener`.

#### 4c. Ontario MOH Return-Files Listing, Download, Unzip & Archive Endpoint (`billing/CA/ON/moveMOHFiles`)
- **External Struts Mapping (Tier A, `struts-billing.xml`):**
  - Action name: `billing/CA/ON/moveMOHFiles` (implemented by a fresh Tier C Struts 7 action, e.g., `OnMohFiles2Action`, backed by fresh `@Service` collaborators such as `OnMohFileTransferService` and `OnMohFilesViewModelAssembler`).
  - Result `"success"`: `/WEB-INF/jsp/billing/CA/ON/viewMOHFiles.jsp`.
- **Locale Resolution:**
  - The action MUST resolve the bundle locale by delegating directly to `LocaleUtils.resolveBundleLocale(request)` (avoiding `request.getLocale()` / raw `Accept-Language` header handling and clearing FindSecBugs `SERVLET_HEADER`).
- **Supported HTTP Operations & Parameters:**
  1. **GET (no mutation intent, no `download`):** Lists files in the selected `folder` (`inbox` default; `outbox`, `sent`, `archive`). If `folder` is non-blank and unknown, records localized error `billing.moveMohFiles.error.invalidFolder` and renders `INBOX` as a safe fallback view model. Never sets session attribute `"backupfilepath"`.
  2. **GET with `download=<filename>` (and no mutation intent):** Streams the requested regular file from `folder` (`INBOX` or `ARCHIVE` only) as an attachment and returns `ActionSupport.NONE`.
  3. **GET (or any non-POST) with mutation intent (`mohFile` containing at least one non-blank value, OR non-blank `unzipfile`):** MUST refuse with HTTP `405 Method Not Allowed`, header `Allow: POST`, a fixed non-PHI error message, and return `ActionSupport.NONE` without mutating any file.
  4. **POST with `folder` and `mohFile` (one or more values) and/or `unzipfile`:** Validates folder and selection, archives selected `mohFile` entries into `ONEDT_ARCHIVE`, optionally extracts `unzipfile` via `zip.unzipXML`, records localized plain-text info/error messages in session via `WebUtils.addInfoMessage` / `WebUtils.addErrorMessage`, reassembles the view model (atomically popping flash messages into immutable lists on the view model), and returns `ActionSupport.SUCCESS` (`"success"`).
- **Required i18n Keys (`oscarResources`):**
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
  - `"mohModel"`: immutable Java 25 `record` view model (e.g., `OnMohFilesViewModel`) exposing:
    - `selectedFolder` (uppercase enum name), `inbox`, `archive`, `outbox`, `sent`, `providesAccessToFiles`
    - `files`: immutable `List<OnMohFileEntryDto>` (copied via `List.copyOf(...)`), each entry exposing `displayName`, `urlEncodedName`, `date`, `unzipMessage`
    - `errorMessages` and `infoMessages`: immutable `List<String>` snapshots atomically popped from session via `WebUtils.popMessages(...)` during view-model assembly
    - `projectHome` and `unzipMessage`
  - `"__roleName"`: `"<userrole>,<user>"` from session (or `","` if session or either attribute is absent).
- **JSP & External JS Contracts (`WEB-INF/jsp/billing/CA/ON/viewMOHFiles.jsp`, 0 raw scriptlets):**
  - Root `<html>` element MUST declare an HTML-attribute-encoded `lang` attribute from the request locale language.
  - Includes `/WEB-INF/jspf/csrf-token.jspf`.
  - Defense-in-depth `<security:oscarSec roleName="${__roleName}" objectName="_admin,_admin.backup,_admin.billing" rights="r" reverse="true"><c:redirect url="/securityError?type=_admin.billing"/></security:oscarSec>` (context-relative `/securityError?type=_admin.billing`; never `/logoutPage` and never double-prefixed with contextPath).
  - Render `mohModel.errorMessages` and `mohModel.infoMessages` via `<c:forEach>` + `<carlos:encode>` (NO `sessionScope` lookups and NO `<c:remove>` in the JSP — flash messages are popped atomically into the immutable view model before forwarding).
  - Render `mohModel.unzipMessage` (HTML-encoded) when non-empty, as well as any per-file `unzipMessage` alongside its filename.
  - **Preserved Tier A DOM Elements & Selectors (used by `scripts/billing-on-moh-files-playwright-checks.js`):**
    - Hidden view-dispatch POST form (`id="form"`, action `${pageContext.request.contextPath}/billing/CA/ON/moveMOHFiles`) containing hidden inputs `id="filename"` (`name="filename"`) and `id="reportFolder"` (`name="folder"`).
    - When `mohModel.inbox`: archive POST form (action `${pageContext.request.contextPath}/billing/CA/ON/moveMOHFiles`) containing an archive submit button (`input[type="submit"][value="Archive"]`), a select-all header checkbox, and per-row checkboxes (`input[type="checkbox"][name="mohFile"]`) whose `value` attribute is the HTML-attribute-encoded raw **`file.displayName`** (NOT `urlEncodedName`!).
    - Folder selector `select[name="folder"]` with options `inbox`, `outbox`, `sent`, `archive` (repeated below the table when `fn:length(mohModel.files) > 20`).
    - For `INBOX` and `ARCHIVE`: clickable view link carrying `data-filename` (HTML-attribute-encoded `file.urlEncodedName`) displaying HTML-encoded `file.displayName` + `file.unzipMessage`, plus a Download link pointing to `${pageContext.request.contextPath}/billing/CA/ON/moveMOHFiles?folder=<uriComponent>&download=<uriComponent>`.
    - For `OUTBOX` and `SENT`: plain HTML-encoded `file.displayName` cell (no Download column, no Archive checkboxes).
  - **Externalized CSP-Safe JS (`src/main/webapp/js/billing-on-moh-files.js`):**
    - Zero inline `<script>` block and zero inline `onclick`/`onchange`/`onsubmit` attributes; attach all handlers via `addEventListener`.
    - File view click: preserve the raw `data-filename` attribute value (`rawEncoded`) and compute the URL-decoded filename (`decoded`, converting `+` to `%20` before `decodeURIComponent`).
      - If `decoded` ends with `.zip` (case-insensitive): show an unzip-first alert and navigate to `${contextPath}/billing/CA/ON/moveMOHFiles`.
      - Else if the uppercase first character of `decoded` is `"P"` or `"S"`: set `#filename` value to **`rawEncoded`** and submit `#form` to `${contextPath}/servlet/io.github.carlos_emr.DocumentUploadServlet` (which URL-decodes its `filename` parameter).
      - Else if the uppercase first character of `decoded` is `"L"`: set `#filename` value to **`decoded`** and submit `#form` to `${contextPath}/billing/CA/ON/billingLreport`.
      - Else (including `"B"`, `"E"`, `"R"`, etc.): set `#filename` value to **`decoded`** and submit `#form` to `/${projectHome}/oscarBilling/DocumentErrorReportUpload`.
      - In every form submission branch, set `#reportFolder` to the current `select[name="folder"]` value and copy the active `CSRF-TOKEN` into `#form`.
    - Folder select change: validate against allowlist `["inbox", "outbox", "sent", "archive"]` and navigate to `${contextPath}/billing/CA/ON/moveMOHFiles?folder=<encodeURIComponent(folder)>`.
    - Select-all checkbox: synchronize checked state across all `input[name="mohFile"]` checkboxes.
    - Archive form submit: verify at least one `input[name="mohFile"]` checkbox is checked; if none, alert the operator and prevent submission; otherwise attach `CSRF-TOKEN` and submit.

---

## Behavioral Requirements

### 1. `DemographicExtKey`
- Contains exactly the 3 active constants in alphabetical order: `MIDWIFE("midwife")`, `NURSE("nurse")`, and `RESIDENT("resident")`.
- `getKey()` returns the exact database key string for each constant.

### 2. `EReferAttachmentDataDaoImpl`
- **`getRecentByDocumentId(Integer docId, String type, Integer demographicNo, Date expiry)`:**
  - Queries pending attachment-data records matching the given document/lab ID, attachment type, and parent queue record where the parent queue belongs to `demographicNo`, is not archived (`archived = false`), and has a creation timestamp strictly greater than `expiry`.
  - Uses parameterized queries only.
  - Returns `null` when no matching row exists.
  - When one or more rows match, selects the first row, eagerly initializes its parent queue's lazy attachment collection via `Hibernate.initialize(...)`, and returns the row.
  - Strictly enforces patient isolation: a pending row queued for a different `demographicNo` with the same `docId` and `type` MUST NEVER be returned.
- **`removeFromPendingQueue(EReferAttachmentData data)`:**
  - Extracts the parent queue ID, document/lab ID, and attachment type from `data`.
  - Acquires a parent-first pessimistic write lock on the parent queue record via `entityManager.find(EReferAttachment.class, queueId, LockModeType.PESSIMISTIC_WRITE)` — **NEVER** call `entityManager.lock(detachedParent, ...)` because callers such as `OceanEReferralAttachmentUtil` pass detached entities across transaction boundaries.
  - Calls `entityManager.flush()`, then immediately detaches (`entityManager.detach(...)`) `data`, `data.geteReferAttachment()`, the locked parent returned by `find`, and any already-initialized matching child attachments on the locked parent BEFORE running bulk deletes so Hibernate 7 never attempts an invalid composite-key foreign-key-nulling update or re-persists removed children via `CascadeType.PERSIST`.
  - Deletes the specific pending attachment-data row matching the queue ID, document/lab ID, and attachment type via a parameterized bulk delete.
  - Conditionally deletes the parent queue record for that queue ID via a parameterized bulk delete ONLY when no attachment-data rows remain for that queue ID (preserving the parent queue when other attachments remain).
- **`removeRecentByDocumentId(int docId, String type, int demographicNo, Date expiry)`:**
  - Validates inputs up front: if `docId <= 0`, `demographicNo <= 0`, `type` is `null` or blank, or `expiry` is `null`, throws `IllegalArgumentException` with a fixed non-PHI message.
  - Locks all matching parent queue records (matching `demographicNo`, not archived, creation timestamp strictly after `expiry`) using `LockModeType.PESSIMISTIC_WRITE` ordered ascending by parent queue `id` (deadlock-free deterministic lock order).
  - If no matching parent queue records exist, returns `0` immediately without executing a delete.
  - Detaches the locked parent records (and any already-initialized matching child attachments) before running a parameterized bulk delete of attachment-data rows matching `docId`, `type`, and the locked parent queue IDs.
  - Returns the exact integer count of deleted attachment-data rows.
  - **MUST NOT delete empty parent queue records** (preserving caller semantics for services such as `UnavailableHrmAttachmentService`).
  - Never touches rows belonging to another patient, archived rows, or rows with creation timestamp on or before `expiry`.

### 3. Clinic NBR DAO & Management Screen
- **`findAll()`:** Queries `ClinicNbr` records whose status is not `'D'`, ordered deterministically by `nbrValue` ascending with `id` ascending as tie-breaker (per `dao-findall-ordering.md`), returning an `ArrayList<ClinicNbr>`.
- **`removeEntry(Integer id)`:** Looks up `ClinicNbr` by `id`; if found, updates its status to `"D"`, merges, and returns `id`. If not found or on persistence failure, returns `0`.
- **`addEntry(String nbrValue, String nbrString)`:** Constructs a new `ClinicNbr` with trimmed/null-coalesced `nbrValue` and `nbrString` and active default status `"A"`, persists it, and returns its generated `id`. On failure, returns `0`.
- **JSP XSS & Architecture Parity:** `ViewClinicNbrManage2Action` populates immutable DTOs (never mutable entities); `clinicNbrManage.jsp` encodes `nbrValue` and `nbrString` with `<carlos:encode>` and external JS populates new `<option>` nodes via `.textContent`.

### 4. Shared Pure-Java Ontario MOH Filename Validator & "L"-Report Rendering (`billing/CA/ON/billingLreport`)
- **Shared Pure-Java MOH Filename Validator (NO `FilenameUtils.getName`):**
  - Implement one shared pure-Java validator reused across `ViewOnMohReport2Action` / `OnMohReportViewModelAssembler` and `OnMohFileTransferService` (download, archive, unzip).
  - Reject any candidate that contains null bytes (`\0`), forward slash (`/`), backslash (`\`), parent-directory traversal (`..`), starts with a leading dot (`.`), or ends with `.sh` (case-insensitive using `Locale.ROOT`), in addition to enforcing `PathValidationUtils.validatePathComponent` / `PathValidationUtils.validatePath` containment inside the configured EDT root.
- **XSL Stylesheet Selection:** Default `"ES"`. If `filename.length() >= 4` and characters at index 2..4 equal `"OU"`, select `"OU"`.
- **Folder & Filename Validation in `ViewOnMohReport2Action` / `OnMohReportViewModelAssembler`:**
  - Resolve optional `folder`: when null or blank, default to `INBOX`; when non-blank and either unrecognized or not directly accessible (`OUTBOX` or `SENT`), return HTTP `400 Bad Request` and `ActionSupport.NONE` without setting view-model or error attributes.
  - When `filename` is non-empty and fails the shared pure-Java MOH filename validator (including dot-prefixed hidden files and case-insensitive `.sh` files), return HTTP `400 Bad Request` and `ActionSupport.NONE`.
- **Explicit Unconfigured-Root & File Reading:**
  - When `filename` is non-empty, resolve the configured `ONEDT_<FOLDER>` root explicitly; if the property is null or blank, handle the unconfigured root explicitly (logging without PHI and leaving `fileContents` empty rather than dereferencing null or reading an unvalidated path).
  - Validate target path containment inside the configured folder via `PathValidationUtils`.
  - Check `Files.exists(path, LinkOption.NOFOLLOW_LINKS)`: if absent, leave `fileContents` as `""` without setting `readError`.
  - If present but NOT a regular file under `LinkOption.NOFOLLOW_LINKS` (e.g., a symlink or subdirectory), treat as unreadable: log at `ERROR` with `LogSafe.sanitize`, leave `fileContents` as `""`, and set request attribute `"readError"` to a fixed non-PHI error message.
  - If an existing regular file under `LinkOption.NOFOLLOW_LINKS`, read its contents as UTF-8 (`Files.readString(path, StandardCharsets.UTF_8)`), falling back to `StandardCharsets.ISO_8859_1` if UTF-8 decoding throws `CharacterCodingException` / `MalformedInputException`.
  - On `IOException` or `SecurityException`, log at `ERROR` (sanitizing filename via `LogSafe.sanitize`, never logging file contents), leave `fileContents` as `""`, and set request attribute `"readError"` to a fixed non-PHI error message.

### 5. Ontario MOH Return-Files Management (`billing/CA/ON/moveMOHFiles`)
- **Mutation Intent Detection:**
  - Filter `request.getParameterValues("mohFile")` to non-null, non-blank entries.
  - `hasMohFileMutationIntent` is `true` iff at least one non-blank `mohFile` value is present.
  - `hasUnzipIntent` is `true` iff `unzipfile` is non-null and non-blank.
  - `hasMutationIntent = hasMohFileMutationIntent || hasUnzipIntent`.
  - If `hasMutationIntent` and HTTP method is not `POST` (case-insensitive): set `Allow: POST`, send HTTP `405 Method Not Allowed`, and return `ActionSupport.NONE`.
- **Download Flow (`GET` with non-null `download` parameter and no mutation intent):**
  - Reject with HTTP `400 Bad Request` (`ActionSupport.NONE`) if `folder` is null/unrecognized, `!folder.providesAccessToFiles()` (`OUTBOX` or `SENT`), `download` is blank, or `download` fails the shared pure-Java MOH filename validator (null bytes, `/`, `\`, `..`, leading `.`, case-insensitive `.sh`).
  - Explicit unconfigured-root handling: reject with HTTP `503 Service Unavailable` (`ActionSupport.NONE`) if the folder's configured `ONEDT_*` property is null or blank.
  - Validate `download` via `PathValidationUtils.validatePathComponent(name, "MOH report")`, resolve root via `PathValidationUtils.resolveConfiguredDirectory(folderPath, "MOH folder")`, and validate child via `PathValidationUtils.validateGeneratedChildPath(component, root)`. Catch `SecurityException` → HTTP `400`.
  - Verify `Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)`; if false, return HTTP `404 Not Found` (`ActionSupport.NONE`).
  - **Open the `InputStream` BEFORE logging the audit record:** open `Files.newInputStream(target, LinkOption.NOFOLLOW_LINKS)` first inside try-with-resources (mapping `NoSuchFileException` to HTTP `404`), THEN record the synchronous audit log `LogAction.addLogSynchronous(loggedInInfo, "MOH file download", folder.name())`, set response headers:
    - `Cache-Control: no-store`
    - `X-Content-Type-Options: nosniff`
    - `Content-Disposition: ContentDispositionHeader.attachment(component, "report")`
    - `Content-Type: application/octet-stream`
    and stream via `InputStream.transferTo(response.getOutputStream())`.
- **POST Validation & Archival Flow:**
  - Triggered whenever `hasMutationIntent || "POST".equalsIgnoreCase(method)`.
  - Validate `folder`: if null/blank → add `billing.moveMohFiles.error.folderRequired`; else if unrecognized → add `billing.moveMohFiles.error.invalidFolder` (NEVER silently fall back to `INBOX` on an unknown folder during mutation!).
  - Validate selection: if no non-blank `mohFile` AND blank/null `unzipfile` → add `billing.moveMohFiles.error.fileRequired`.
  - If valid and `hasMohFileMutationIntent`:
    - Resolve `folderPath` explicitly; if null/blank → add `billing.moveMohFiles.error.invalidFolder`.
    - Resolve `ONEDT_ARCHIVE` explicitly via `PathValidationUtils.resolveConfiguredDirectory` (creating the archive directory if needed); if unconfigured/blank → add `billing.moveMohFiles.error.archiveFailed` (or invalid folder error) without attempting an unvalidated move.
    - For each raw `fileName` in selected `mohFile` entries (**do NOT call `URLDecoder.decode`** — checkboxes submit raw `file.displayName`!):
      1. Validate `fileName` with the shared pure-Java MOH filename validator and `PathValidationUtils.validatePath(fileName, folderDir)`; on failure → add `billing.moveMohFiles.error.fileMissing`.
      2. Defense-in-depth containment check: verify the resolved file resides inside one of the configured EDT folders via `PathValidationUtils.validateExistingPath(file, edtFolderDir)`; catch ONLY `SecurityException` (allow programming errors such as `NullPointerException` to propagate!). If not contained → add `billing.moveMohFiles.error.invalidFileLocation`.
      3. Verify the candidate is an existing regular file under `LinkOption.NOFOLLOW_LINKS`; if not → add `billing.moveMohFiles.error.fileMissing`.
      4. Move the file into `ONEDT_ARCHIVE` **without `StandardCopyOption.REPLACE_EXISTING`** (never silently overwrite an existing archived file; treat `FileAlreadyExistsException`, `IOException`, or `SecurityException` as archive failure). On success → add `billing.moveMohFiles.info.archived` with the filename; on failure → add `billing.moveMohFiles.error.archiveFailed` with the filename.
  - If valid and `hasUnzipIntent`: allow unzip step during view-model assembly (`allowUnzip = true`).
  - Store all accumulated plain-text messages in `request.getSession()` via `WebUtils.addErrorMessage` / `WebUtils.addInfoMessage` (no raw HTML markup).
  - **Localized `MessageFormat` Apostrophe Handling:** When formatting localized patterns from `LocaleUtils.getMessage(locale, key)` with `MessageFormat`, escape single unescaped apostrophes (`'` → `''`) while preserving already-doubled `''` so French patterns substitute `{0}` accurately.
- **View Model Assembly, Atomic Flash Pop, Atomic Directory Snapshot & Optional Unzip:**
  - If `resolvedFolder == null`, render `INBOX` as the display fallback (and if `folderParam` was non-blank on GET, record `billing.moveMohFiles.error.invalidFolder` in session).
  - Explicit unconfigured-root handling: if the folder's `ONEDT_*` property is missing/blank, log an error and return an empty file list view model with `projectHome` and atomically popped flash messages.
  - If `allowUnzip` and `unzipfile` is non-empty:
    - Validate `unzipfile` with the shared pure-Java MOH filename validator AND verify it has a `.zip` extension (case-insensitive `Locale.ROOT`) AND resolves inside `folderPath` via `PathValidationUtils.validatePath` to an existing regular file (`LinkOption.NOFOLLOW_LINKS`).
    - Call `zip.unzipXML(folderPath, safeZipFile.getName())`. If `true`, add `billing.moveMohFiles.info.unzipped` to session; if `false`, set an operator-facing `unzipMessage`. On `SecurityException` or invalid `.zip` validation, log warning and set a blocked `unzipMessage`. On other `Exception`, log with `LogSafe.exceptionTrace(e)` and set a failure `unzipMessage`.
  - **Atomic Directory Listing Snapshot Before Sort (`OnMohFilesViewModelAssembler`):**
    - Enumerate entries in `folderPath` (if directory exists), calling `Files.readAttributes(entry, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS)` ONCE per entry to check `attrs.isRegularFile()` and capture `attrs.lastModifiedTime()` in a value snapshot BEFORE sorting.
    - Exclude subdirectories, symlinks, dot-files (`name.startsWith(".")`), and case-insensitive `.sh` files (`name.toLowerCase(Locale.ROOT).endsWith(".sh")`).
    - Sort captured snapshots newest-first by captured `lastModifiedTime` descending (with deterministic filename tie-breaker so the comparator is strictly transitive even under concurrent filesystem updates).
    - Format each file's captured modification timestamp as `yyyy-MM-dd` (`DateTimeFormatter` with `ZoneId.systemDefault()`) and compute `urlEncodedName = URLEncoder.encode(name, StandardCharsets.UTF_8)`.
  - **Atomic Flash Message Pop:** At the end of view-model assembly (after any GET invalid-folder or unzip messages have been recorded), atomically pop `WebUtils.ERROR_MESSAGE_SESSION_KEY` and `WebUtils.INFO_MESSAGE_SESSION_KEY` via `WebUtils.popMessages(...)` into immutable `errorMessages` and `infoMessages` lists on `OnMohFilesViewModel`.

---

## Security & Privacy

1. **Authorization Privileges (Checked BEFORE any parameter parsing, filesystem access, or DAO call):**
   - `ViewClinicNbrManage2Action`: `_admin` `"r"` via `SecurityInfoManager`; throw `SecurityException("missing required sec object (_admin)")`.
   - `billing/CA/ON/billingLreport` action: `_admin.billing` `"w"` via `SecurityInfoManager`; throw `SecurityException("missing required sec object (_admin.billing)")`.
   - `billing/CA/ON/moveMOHFiles` action: `_admin.billing` `"w"` via `SecurityInfoManager`; throw `SecurityException("missing required sec object (_admin.billing)")`.
2. **HTTP Method Enforcement & DI Hygiene:**
   - Any non-POST request carrying non-blank `mohFile` or non-blank `unzipfile` to `billing/CA/ON/moveMOHFiles` MUST be rejected with HTTP `405` + `Allow: POST`.
   - Struts action DI MUST follow CARLOS MVC Pattern 2 (`@Component` + `@Scope(SCOPE_PROTOTYPE)` non-`final` class with constructor injection, `transient` collaborators, `docs/architecture/mvc.md`), ensuring compatibility with Struts 7.5.1 `SpringObjectFactory` and `MutatorActionGetRejectionContractUnitTest`.
3. **Path Traversal, Dot-File, `.sh` & Symlink Defense:**
   - All filesystem reads, downloads, unzips, and moves MUST enforce the shared pure-Java MOH filename validator (no `FilenameUtils.getName`; blocking `\0`, `/`, `\`, `..`, leading `.`, and case-insensitive `.sh`) AND `PathValidationUtils` containment checks.
   - All existence/regular-file checks, attribute snapshots, and stream opens MUST use `LinkOption.NOFOLLOW_LINKS`.
   - Archive moves MUST NOT use `StandardCopyOption.REPLACE_EXISTING`.
   - Downloads MUST open the file stream BEFORE recording the synchronous download audit log.
   - Any class performing a file sink MUST also call `PathValidationUtils` in the same file (for Sonar S2083 policy compliance).
4. **No PHI / Sensitive Content in Logs, `toString()`, or Errors:**
   - `OnMohReportViewModel` MUST override `toString()` to redact raw MOH XML `fileContents`.
   - Never log MOH report file contents, patient names, or raw unsanitized filenames (`LogSafe.sanitize` / `LogSafe.exceptionTrace`).
   - Return fixed, generic, non-PHI error messages on validation, read, and security failures.
5. **XSS, Locale & CSP Hardening:**
   - Zero raw JSP scriptlets (`<% ... %>`, `<%= ... %>`) in `clinicNbrManage.jsp`, `billingLreport.jsp`, and `viewMOHFiles.jsp`.
   - Encode all dynamic HTML content/attributes/URIs with `<carlos:encode>` or `${carlos:for*}`; declare `<html lang>` on all three standalone JSPs.
   - Zero inline `<script>` logic and zero inline event attributes (`onclick`, `onchange`, `onsubmit`); serve behavior from same-origin external JS files under `src/main/webapp/js/`.
   - Resolve request locale via `LocaleUtils.resolveBundleLocale(request)` (eliminating FindSecBugs `SERVLET_HEADER`).
6. **Patient Isolation & Concurrency Safety (`EReferAttachmentDataDaoImpl`):**
   - `getRecentByDocumentId` and `removeRecentByDocumentId` MUST filter strictly by `demographicNo`, `archived = false`, and `created > expiry`.
   - `removeFromPendingQueue` and `removeRecentByDocumentId` MUST acquire parent-first `PESSIMISTIC_WRITE` locks via `entityManager.find(...)` / ascending-`id` query and detach managed references before bulk deletes.

---

## Acceptance Criteria

1. **Unit, Integration & Characterization Coverage (ALL new JUnit 5 tests MUST use `should<Action>_<preposition><Condition>` BDD naming):**
   - `Batch1CharacterizationTest` passes 100% against the clean-room implementation.
   - Fresh JUnit 5 BDD unit and integration tests (strictly matching `^should[A-Z][A-Za-z0-9]*_[a-z][A-Za-z0-9]*$`, including all 15 CI-gated tests under `billings/ca/`) cover:
     - `DemographicExtKey`: the 3 active constants (`MIDWIFE`, `NURSE`, `RESIDENT`) and their exact `getKey()` strings.
     - `EReferAttachmentDataDaoImpl` on both H2 and MariaDB: `getRecentByDocumentId` patient/expiry/archive isolation and eager attachment initialization; `removeFromPendingQueue` parent-first `PESSIMISTIC_WRITE` lock + detach (including detached caller inputs!) preserving non-empty parents and deleting empty parents; `removeRecentByDocumentId` input validation, ascending-`id` locking, returning `0` when empty, boundary isolation, and NOT deleting empty parent rows.
     - `ClinicNbr` trimming/defaults, fresh `ClinicNbrDao` implementation (`findAll` excluding `'D'` ordered by `nbrValue, id`, `addEntry`, `removeEntry`, missing-ID `0`), and Pattern-2 DI `ViewClinicNbrManage2Action` immutable DTO view-model population + `_admin r` check.
     - Fresh Ontario MOH "L"-report action & assembler: `_admin.billing w` denial, request attribute vs parameter `filename` precedence, `"OU"` vs `"ES"` XSL selection, `OnMohReportViewModel.toString()` PHI redaction, HTTP `400` `NONE` for invalid/disallowed non-blank folders (`OUTBOX`/`SENT`/unknown) and invalid filenames (traversal, null bytes, dot-prefixed `.hidden.xml`, case-insensitive `.sh`), explicit unconfigured-root handling, UTF-8 + `ISO-8859-1` fallback reading, and `SUCCESS` + `readError` banner triggered by a genuine unreadable/non-regular target (e.g., symlink or subdirectory named `L1ES9999.XML`).
     - Fresh Ontario MOH return-files action, assembler & transfer service: `_admin.billing w` denial, `LocaleUtils.resolveBundleLocale(request)` delegation, GET listing with atomic `Files.readAttributes` snapshot + `NOFOLLOW_LINKS` + dot-file/case-insensitive `.sh` exclusion + atomic `WebUtils.popMessages` into immutable `OnMohFilesViewModel`, GET `download` across all 4 EDT folders (200 + `no-store` + `nosniff` + `Content-Disposition` + stream opened BEFORE `LogAction.addLogSynchronous` for `INBOX`/`ARCHIVE`; 400 for `OUTBOX`/`SENT`/dotfiles/case-insensitive `.sh`/traversal; 404 missing/symlink; 503 unconfigured), GET with `mohFile`/`unzipfile` → HTTP `405` + `Allow: POST`, POST validation (blank folder, unknown folder, missing files), POST archive move with raw `displayName` (no `URLDecoder.decode`), no `REPLACE_EXISTING` collision safety, `MessageFormat` apostrophe escaping, POST unzip `.zip`-extension validation + success/failure/traversal, and propagation of non-`SecurityException` errors.
2. **JSP & Static Policy Gates:**
   - `mvn -o test-compile` and `mvn -o compile -Pjspc` succeed with 0 errors.
   - `clinicNbrManage.jsp`, `billingLreport.jsp`, and `viewMOHFiles.jsp` contain **0 raw scriptlets**, **0 inline JS handlers**, and valid `<html lang>`.
   - `scripts/billing-moh-report.test.js` passes.
   - Checkstyle, SpotBugs (including zero FindSecBugs `SERVLET_HEADER`), `BillingTestNamingArchitectureTest` / `bdd-test-naming.yml`, and `check_gpl2_only_compliance.py` report 0 violations on all new/modified Batch 1 files.
3. **End-to-End Browser Verification (Post-Batch / Phase C):**
   - Playwright suites `admin-clinic-nbr-codes`, `billing-on-clinic-nbr`, `billing-on-moh-files`, `billing-on-reports-inr-eoy`, and `gap-billing-moh-return-files` pass cleanly.
