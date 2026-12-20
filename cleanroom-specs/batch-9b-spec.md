# Clean-Room Functional Specification: Track 2 Batch 9b — OntarioMD HRM v4.3 Clinical Conformance, eNotifications, Clean-Room Action & Export Reader Replacements, and Admin UI

- **Program:** CARLOS EMR Clean-Room v2 (Track 2 — OntarioMD Conformance on `release/2026.08`)
- **Batch ID:** `batch-9b`
- **Target Packages:** `io.github.carlos_emr.carlos.integration.hrm.web`, `io.github.carlos_emr.carlos.integration.hrm.service`, `io.github.carlos_emr.carlos.hospitalReportManager`, `io.github.carlos_emr.carlos.demographic.pageUtil`
- **Authoritative External Standards:**
  - OntarioMD *EMR Specification — Health Report Manager (HRM) [ON] v4.3 Final* (`PCON-2024-02`)
  - OntarioMD HRM eNotifications Pipeline Specification (Hospital ADT → Ontario Health CHRIS → HRM → Clinician EMR)
  - OntarioMD HRM Preference Management Specification (2025/2026 facility/report-type preference updates)
  - CARLOS EMR Security & MVC Standards (`HttpMethodGuardFilter`, `SecurityInfoManager`, OWASP `<carlos:encode>`, CSRFGuard, `ContentDispositionHeader`, `PathValidationUtils`)
- **License Header Requirement:** Every newly created Track 2 Java, JSP, JS, CSS, and Markdown file MUST carry `SPDX-License-Identifier: AGPL-3.0-or-later` with the standard CARLOS EMR Project GNU Affero General Public License v3 or later header. Modified existing files (`struts-document.xml`, `struts-admin.xml`, `leftNav.jspf`, `oscarResources_*.properties`, etc.) MUST preserve their existing copyright and license headers verbatim.

---

## 1. Scope & Purpose

Batch 9b completes OntarioMD HRM v4.3 clinical conformance and cleanly replaces the remaining pre-Track-1 legacy HRM entry points while preserving 100% of Track 1's clean-room HRM foundation (`HRMDocument*` entities/DAOs, `HRMReport`, `HRMReportParser`, `HrmXmlReader`, `HRMUtil`, `HrmRoutingService`, `HrmProviderRoutingService`, `HrmReportMutationService`, `HrmVersionService`, `HrmReportDisplay2Action`, `HrmReportModify2Action`, `ViewHRMDocList2Action`, `displayHRMReport.jsp`, `displayHRMDocList.jsp`, and `hrmActions.js`).

Specifically, Batch 9b delivers:
1. Clean-room Struts 2 replacements for the `/hospitalReportManager/hrm` DataTables/category endpoint and `/hospitalReportManager/HRMDownloadFile` binary-attachment download endpoint, resolving every tracked correctness and security defect.
2. Clean-room implementation of the Tier B export reader `io.github.carlos_emr.carlos.demographic.pageUtil.ReadHRMFile` for CDS export, fixing the OBR index defect and preserving streaming Base64 media spooling.
3. Full OntarioMD HRM v4.3 clinical conformance: 8-digit CNO practitioner matching (`DeliverToUserID` max length 9 + OLIS identifier-type matching), full `eNotifications` recognition/display/routing, 4-way vs 2-way demographic matching with safe manual re-linking (never dual-attaching a report to two charts), cancelled/amended/duplicate version-chain integrity, and unmatched-report workqueue support.
4. HRM Administration & Preference Management UI (SFTP configuration & key-vault status, manual poll trigger & poll history/outage alerts, category & facility subclass mapping administration, and clinician/clinic HRM preference records) strictly following CARLOS MVC, `View*`/`Search*` GET naming, CSRFGuard, RBAC, and OWASP output encoding.

---

## 2. External Contracts

### 2.1 Struts Endpoint `/hospitalReportManager/hrm` (`struts-document.xml`)
Replaces the neutralized placeholder mapped to action `hospitalReportManager/hrm` with a fresh clean-room Struts 2 action (e.g., `HrmInboxListAndCategory2Action` under `io.github.carlos_emr.carlos.integration.hrm.web`).

1. **Retired Confidentiality Statement Operations (Strict HTTP 405 vs 410 Contract):**
   - Provider-specific confidentiality statements are retired (table `HRMProviderConfidentialityStatement` remains untouched/unused in the schema).
   - `GET` or `POST` with `method=getConfidentialityStatement` MUST return **HTTP 410 Gone** (never falling through to report listing).
   - `POST` with `method=saveConfidentialityStatement` MUST return **HTTP 410 Gone**.
   - `GET` with `method=saveConfidentialityStatement` MUST be rejected with **HTTP 405 Method Not Allowed** (with `Allow: POST`), matching `HttpMethodGuardFilter` mutator-method semantics and never falling through to report listing.
2. **Category Search (`method=searchCategory`, HTTP GET):**
   - Requires authenticated session (`401 Unauthorized` if missing) and `_hrm` (`"r"`) privilege (`SecurityException` with standard message if missing).
   - Accepts optional `query` parameter; queries `HRMCategoryDao.search(query)`.
   - Returns `application/json;charset=UTF-8`: `{"results":[{"id":<int>,"mnemonic":"...","name":"..."}]}`.
3. **Category Assignment (`method=saveCategory`, HTTP POST only):**
   - Reject non-POST requests with **HTTP 405 Method Not Allowed** (`Allow: POST`).
   - Requires authenticated session (`401 Unauthorized` if missing).
   - Requires `_hrm` (`"w"`) privilege; if missing or parameters `hrmDocumentId`/`categoryId` are non-integer, do not mutate state and return `{}` (or `403`/`400` if caller lacks write rights — confirm existing DataTables caller expects JSON `{}` when unmutated and `{"value":"<mnemonic>:<name>"}` when mutated; never throw unhandled `NumberFormatException`).
   - MUST enforce `HRMReportAccess.mayReadReport(...)` before modifying `HRMDocument.hrmCategoryId` so a provider locked out of a patient chart cannot mutate that patient's report category.
   - Record a `LogAction` audit entry on category update.
4. **DataTables Report Listing (default action when `method` is absent or empty):**
   - Requires authenticated session (`401 Unauthorized` if missing) and `_hrm` (`"r"`) privilege.
   - **Strict Input Validation (Fixing NPE & NumberFormatException Defects):**
     - `start` and `length` MUST be non-negative integers (`length` capped safely, e.g., `<= 500`); otherwise return `400 Bad Request`.
     - `draw` (optional, default `1`): MUST be a valid integer; non-numeric `draw` returns `400 Bad Request` (never throws `NumberFormatException`).
     - `order[0][column]` (optional): MUST be a valid integer that exists in the submitted `columns[i][data]` map; out-of-range or unmapped index MUST NOT throw `NullPointerException` (either ignore ordering safely or return `400 Bad Request` for non-numeric index).
     - `order[0][dir]` (optional): allowlist strictly `asc` / `desc` (case-insensitive, default `desc`).
   - **Provider Scope & Filter Parameters:**
     - Supports `providerNo`, `providerUnmatched` (`"true"`), `noSignOff` (`"true"`), `demographicUnmatched` (`"true"`), plus optional `reportClass` / `eNotificationOnly` (`"true"`) filter for HRM v4.3 workqueues.
     - Non-admin callers (lacking both `_hrm.administrator` `"r"` and `_admin.hrm` `"r"`) are strictly forced to their own `loggedInInfo.getLoggedInProviderNo()`.
     - `_hrm.administrator` with `providerNo=ALL` queries across all providers (`providerNo = null`).
   - **Locked-Patient Filtering & Accurate Counts:**
     - Filter rows via `HRMReportAccess.listFilter(securityInfoManager, loggedInInfo, true)` so reports filed to patients the caller is locked out of are NEVER returned in `data`.
     - **Count Integrity:** `recordsFiltered` and `recordsTotal` MUST NOT leak the existence or count of locked-patient reports to a locked-out caller when filtering results; adjust or compute accessible totals consistently without exposing locked patient rows.
   - **JSON Row Schema (Preserving Existing Frontend Contract):**
     Each object in `data` contains: `id`, `provider_no`, `demographic_no`, `recipient_name`, `patient_name`, `patient_dob`, `patient_hcn`, `patient_gender`, `report_date` (`yyyy-MM-dd HH:mm`), `sending_facility`, `class_subclass`, `received_date` (`yyyy-MM-dd HH:mm`), `category`, `description`, plus optional additive v4.3 metadata fields `report_status`, `is_enotification` (boolean), and `unmatched_reason` (never breaking existing keys).
   - **Audit:** When returning non-empty rows, log `LogAction.addLogSynchronous(loggedInInfo, LogConst.READ, LogConst.CON_HRM)`.

### 2.2 Struts Endpoint `/hospitalReportManager/HRMDownloadFile` (`struts-document.xml`)
Replaces the neutralized placeholder mapped to action `hospitalReportManager/HRMDownloadFile` with a fresh clean-room Struts 2 action (e.g., `HrmBinaryDownload2Action` under `io.github.carlos_emr.carlos.integration.hrm.web`).

1. **Authentication & Authorization:**
   - Require valid `LoggedInInfo` (`401 Unauthorized` if null) and `_hrm` (`"r"`) privilege (`SecurityException("missing required sec object (_hrm)")`).
   - Enforce `HRMReportAccess.requireReport(...)` BEFORE reading the report row or XML file from disk so locked-out providers are denied identically to chart access.
2. **Document Lookup & Duplicate-Hash Fix:**
   - Accept optional `hrmDocumentId` (integer) and/or `hash` (string) parameters.
   - When `hrmDocumentId` is provided: validate integer syntax (`400 Bad Request` if invalid), resolve that specific `HRMDocument`, and if `hash` is also supplied verify it matches `hd.getReportHash()` (`404 Not Found` on mismatch).
   - When only `hash` is provided (legacy callers): resolve via `HRMDocumentDao.findByHash(hash)`.
     - If missing/blank `hash`: return **HTTP 400 Bad Request** (never unhandled HTTP 500).
     - If zero matches: return **HTTP 404 Not Found** (never unhandled HTTP 500).
     - If multiple rows share the same `hash` (historic OSCAR 19 duplicate imports): deterministically select the canonical accessible `HRMDocument` (lowest ID matching caller access, or if none accessible refuse via `HRMReportAccess.requireReport`) instead of crashing with HTTP 500.
3. **Binary Extraction & Safe Streaming Headers:**
   - Parse via `HRMReportParser.parseReport(loggedInInfo, hd.getReportFile())`. Return `404 Not Found` if missing, non-binary, or empty bytes.
   - Content-Type mapping by lowercased stripped extension: `.pdf` → `application/pdf`, `.tif`/`.tiff` → `image/tiff`, `.rtf` → `text/enriched`, `.jpg`/`.jpeg` → `image/jpeg`, `.gif` → `image/gif`, `.png` → `image/png`, `.htm`/`.html` → `text/html`, default → `application/octet-stream`.
   - Always emit `X-Content-Type-Options: nosniff`.
   - **Strict Inline Disposition Allowlist:** Serve `inline` ONLY when `disposition=inline` is explicitly requested AND resolved content type is in `{"application/pdf", "image/tiff", "image/jpeg", "image/gif", "image/png"}`. Every other type — specifically including `text/html`, `text/enriched`, and `application/octet-stream` — MUST be forced to `attachment`.
   - Build `Content-Disposition` strictly via `ContentDispositionHeader.buildStrict(disposition, rawFileName, "hrm_report" + extension)`.
   - Expose a package/public static helper `dispositionFor(String requested, String contentType)` preserving unit-testability of the disposition policy.

### 2.3 Tier B Export Reader `io.github.carlos_emr.carlos.demographic.pageUtil.ReadHRMFile`
Clean-room replacement of the Tier B ABI stub preserving exact binary compatibility with `DemographicExportAction42Action`:
- Constructors: `public ReadHRMFile(String hrmFile)` and `public ReadHRMFile(String hrmFile, File mediaSpoolDirectory)`.
- Methods: `isUnreadable()`, `getReportMediaFile(int r)`, `discardMediaFiles()`, `getReportsReceivedTotal()`, `getReportAuthorPhysician(int r)`, `getReportStrings(int r)`, `getReportDates(int r)`, `getReportContent(int r)`, `getReportOBRContent(int r, int o)`, `getReportOBRContentTotal(int r)`, `getReportOBRStrings(int r, int o)`, `getReportOBRObservationDateTime(int r, int o)`, `getTransactionMessageUniqueID(int r)`, `getReportsReceived(int r)`.
- **Required Behavioral Fixes & Guarantees:**
  1. **Fix OBR Bounds Bug:** `getReportOBRContent(int r, int o)` MUST check `o < 0 || o >= obr.size()` (NOT `r` against `obr.size()`!) and guard negative `r` across all indexed getters.
  2. **Null-Safe Partial Date Conversion:** If a `DateFullOrPartial` node is present but all four date fields (`dateTime`, `fullDate`, `yearMonth`, `yearOnly`) are null, return `null` cleanly instead of throwing `NullPointerException`.
  3. **Streaming Base64 Media Spooling:** When `mediaSpoolDirectory != null`, decode `<Media>` Base64 payload incrementally via SAX filter directly into a validated spool file inside `mediaSpoolDirectory` (`PathValidationUtils.validatePath(...)`) so large PDF/TIFF attachments are never held completely in heap memory; `discardMediaFiles()` deletes all spooled files cleanly.
  4. **XXE-Hardened Parsing:** Use `XmlUtils` / hardened SAX parser with external entities and DOCTYPE disabled and JDK 25 entity limits applied; mark `unreadable = true` on unreadable/malformed files without leaking PHI in logs.

### 2.4 OntarioMD HRM v4.3 Clinical Conformance Requirements
1. **8-Digit CNO & Multi-Identifier Practitioner Matching:**
   - Support up to 9-character `DeliverToUserID` values (OntarioMD HRM 1.1.2 `maxLength="9"`, covering 6-digit CPSO/OHIP billing numbers, 8-digit CNO nurse practitioner registration numbers, and prefixed practitioner identifiers such as `C`/`D`/`N`).
   - Support `OMD_match_using_OLIS_identifier_type` matching semantics when resolving recipient providers against `Provider.ohipNo` and `Provider.practitionerNo` (with optional `practitionerNoType` disambiguation), falling back to unmatched-provider queueing (`unmatchedProviders`) when ambiguous or unmapped so reports are never misrouted.
2. **Full OntarioMD eNotifications Support (ADT → CHRIS → HRM → EMR):**
   - Recognize Ontario Health eNotification reports delivered over HRM (e.g., `ReportClass = "Medical Records Report"` or hospital ADT event subclasses/descriptions such as admission, discharge, ED visit, transfer, or CHRIS eNotification sending facilities/subclasses).
   - Provide a clean `HrmENotificationClassifier` service extracting structured metadata (event type such as Admission/Discharge/ED Visit, sending hospital, event timestamp, patient link status) for display badges, inbox filtering, and category auto-assignment.
   - Surface eNotification indicators cleanly in `/hospitalReportManager/hrm` JSON responses and `displayHRMReport.jsp` / `displayHRMDocList.jsp` (preserving Track 1's existing `hrmActions.js` DOM contract).
3. **4-Way vs 2-Way Demographic Matching & Safe Manual Re-Linking:**
   - Support configurable matching criteria (`FOUR_WAY`: HIN + DOB + Gender + Last Name; `TWO_WAY`: HIN + DOB — controlled by `hrm_sftp_config.demo_matching_mode` with fallback to `omd_hrm_demo_matching_criteria` property).
   - Enforce single-patient chart attachment invariant: when manually re-linking an HRM report from unmatched (or from an incorrect chart) to a target demographic, atomically replace/update the `HRMDocumentToDemographic` association so a report is NEVER simultaneously attached to two distinct patient charts (`HRM4.3` single-chart integrity).
   - Provide an unmatched-report workqueue view/filter (`demographicUnmatched=true` and `providerUnmatched=true`) for `_hrm.administrator` / `_hrm` staff.
4. **Cancelled, Amended & Duplicate Version Chains:**
   - Preserve and verify OntarioMD HRM `ResultStatus` handling (`F` Final, `C` Corrected/Amended, `X` Cancelled, `P` Preliminary) across ingestion, `HrmVersionService` / `HrmVersionOrdering`, display banners (clearly highlighting Cancelled and Amended reports), and consult/print views.
5. **HRM Preference Management & Administration UI (`struts-admin.xml` / `struts-document.xml`):**
   - All GET page/read routes MUST follow CARLOS `HttpMethodGuardFilter` naming (`View*` / `Search*`), e.g.:
     - `admin/ViewHrmConfig` (`ViewHrmConfig2Action` → `/WEB-INF/jsp/hospitalReportManager/adminHrmConfig.jsp`) — SFTP endpoint, host-key pin, encrypted key status (never echoing raw keys), polling interval, `demo_matching_mode`, manual poll trigger, poll run history, and outage alert acknowledgment.
     - `admin/SaveHrmConfig` (POST-only), `admin/TriggerHrmPoll` (POST-only), `admin/AcknowledgeHrmAlert` (POST-only).
     - `admin/ViewHrmCategories` (`ViewHrmCategories2Action` → `/WEB-INF/jsp/hospitalReportManager/adminHrmCategories.jsp`) and `admin/SaveHrmCategory`, `admin/SaveHrmSubClassMapping`, `admin/DeleteHrmSubClassMapping` (all POST-only).
   - Wire navigation entry in `WEB-INF/jsp/administration/leftNav.jspf` gated strictly by Ontario billing region (`billregion=ON`) AND `_admin.hrm` or `_hrm.administrator` privilege.
   - Add i18n message keys across all 5 `oscarResources_{en,es,fr,pl,pt_BR}.properties` bundles (`check-i18n-properties.sh` must pass).
   - Register every new POST-only mutator action appropriately so `MutatorActionGetRejectionContractUnitTest` passes.

---

## 3. Behavioral Requirements

1. **Zero Regression of Track 1 HRM Views & JS:** Keep `HrmReportDisplay2Action`, `HrmReportModify2Action`, `ViewHRMDocList2Action`, `displayHRMReport.jsp`, `displayHRMDocList.jsp`, and `hrmActions.js` fully functional; any additive eNotification badge or filter enhancement must preserve existing JS/DOM contracts and pass `hrm-actions-cleanroom.test.js` and `JspOutputEncodingPolicyUnitTest`.
2. **CARLOS MVC Discipline:** No database queries or business logic inside JSP scriptlets; all data flows through immutable view models / DTOs populated by Struts 2 actions and rendered with `<carlos:encode>` / `${carlos:forHtmlAttribute(...)}`.
3. **CSRF & Method Safety:** All admin forms and AJAX mutations use `POST` with CSRFGuard token headers/fields and explicit HTTP method checks returning `405 Method Not Allowed` with `Allow: POST` on non-POST requests.
4. **Clean Separation of Retired Confidentiality Statements:** Keep `HRMProviderConfidentialityStatement` table schema intact (OSCAR 19 compatibility) with zero active reads/writes and explicit `410 Gone` / `405 Method Not Allowed` responses on the retired method names.

---

## 4. Security & Privacy

1. **OWASP Context-Aware Encoding:** Every dynamic value in every new or updated JSP MUST use `<carlos:encode .../>` or `${carlos:forXxx(...)}`. Zero raw `<%= ... %>` expressions or unencoded EL.
2. **RBAC on Every Action:** Every Struts 2 action checks `LoggedInInfo` + `SecurityInfoManager.hasPrivilege(...)` before reading or mutating any data (`_hrm` for clinical read/write; `_hrm.administrator` or `_admin.hrm` for admin/config/SFTP/category-mapping).
3. **Patient Lockout Enforcement:** Every listing, category mutation, download, and re-link operation MUST enforce `HRMReportAccess` so locked-out providers cannot read, download, count, or modify locked patients' HRM reports.
4. **No Secret Leakage in Admin UI:** Admin config JSP and view models MUST NEVER prefill or transmit stored SSH private keys, passphrases, or AES decryption keys back to the browser; write-only password/textarea inputs leave existing encrypted secrets untouched when submitted blank.
5. **Strict `Content-Disposition` & `nosniff`:** HTML and unknown binary HRM attachments MUST NEVER render inline in the CARLOS origin.

---

## 5. Acceptance Criteria

1. `/hospitalReportManager/hrm` passes all contract tests: `GET/POST getConfidentialityStatement` → `410`, `POST saveConfidentialityStatement` → `410`, `GET saveConfidentialityStatement` → `405`; valid DataTables pagination/sorting; non-numeric `draw`/`start`/`length`/`order[0][column]` → `400`; unmapped `order[0][column]` handled without NPE; locked-patient rows omitted and counts non-leaking; `saveCategory` rejects GET with `405` and enforces `HRMReportAccess`.
2. `/hospitalReportManager/HRMDownloadFile` resolves `hrmDocumentId` and `hash`, handles duplicate-hash rows without HTTP 500, returns `400`/`404` on invalid/missing lookups, enforces `HRMReportAccess`, enforces `X-Content-Type-Options: nosniff`, and enforces the strict inline content-type allowlist (forcing `text/html` to `attachment`).
3. `ReadHRMFile` passes all `DemographicExportAction42Action` ABI and OBR-indexing tests (including `r=0, o=1` and `r=1, o=0` multi-OBR reports, partial-date nulls, Base64 spooling + cleanup, and XXE rejection).
4. 8-digit CNO practitioner matching (`DeliverToUserID` length 8–9), `eNotifications` classification, 4-way vs 2-way demographic matching, single-chart manual re-linking, and cancelled/amended status handling are all covered by JUnit 5 BDD tests.
5. All new Admin JSPs compile with `jspc`, pass `check-jsp-directives.py`, `check-encoder-null-safety.sh`, `check-i18n-properties.sh`, `validate_struts_actions.sh`, `check-struts-dtd.sh`, and `JspOutputEncodingPolicyUnitTest`.
6. All `Batch9bCharacterizationTest` tests and Role B suites pass offline, and every new file carries the `AGPL-3.0-or-later` SPDX header.
