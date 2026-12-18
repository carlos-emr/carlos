# Track 1 Batch 7 Specification: HRM Actions, Criteria/ViewModels & Report JSPs

- **Status:** Role A Clean-Room v2 Specification (Frozen for Role B Implementation)
- **Target Branch:** `release/2026.08`
- **Architecture Standard:** CARLOS MVC + Java 25 (`<release>25</release>`) + Struts 7 + Spring 7 + Hibernate 7 + Tomcat 11 (`docs/architecture/mvc.md`, `docs/architecture/layer-names.md`, `docs/architecture/library-conventions.md`, `docs/JSP-REFACTORING-GUIDE.md`)

---

## Scope & Purpose

This specification defines the complete external contracts, observable behaviors, Spec-Authorized Behavioral Fixes, security invariants, DOM/JavaScript interfaces, and acceptance criteria for **Track 1 Batch 7**:

1. **Encounter Navbar HRM Module (`EctDisplayHRM2Action` — Tier B preserved class):** Clean-room implementation behind its existing Struts action `encounter/displayHRM` and public static helper `earlierVersionsParameter(Object)`.
2. **HRM Report Viewer Endpoint (`hospitalReportManager/Display`):** Fresh CARLOS MVC `*2Action`, immutable request-criteria/ViewModel Java 25 `record`s, and `@Service` assembler replacing the legacy display action and criteria object, AND updating `oscarMDS/Page.jsp` in Phase B to route inline inbox HRM previews through `<jsp:include page="/hospitalReportManager/Display" flush="true">` instead of including the JSP directly.
3. **HRM Report Mutation Endpoint (`hospitalReportManager/Modify`):** Fresh CARLOS MVC POST-only JSON `*2Action` and supporting `@Service` collaborator(s) implementing all 11 inline report-viewer mutations, patient-lockout enforcement, transactional locking, and Spec-Authorized Behavioral Fixes (`#6928` `W2B-D10-06` and `MED1-D10-07`).
4. **Per-Patient HRM Document List (`ViewHRMDocList2Action` + scriptlet-free `displayHRMDocList.jsp`):** Extending the existing non-target gate `ViewHRMDocList2Action` in Phase B to assemble an immutable ViewModel so `/WEB-INF/jsp/hospitalReportManager/displayHRMDocList.jsp` renders with zero raw scriptlets.
5. **Scriptlet-Free HRM Report Viewer (`/WEB-INF/jsp/hospitalReportManager/displayHRMReport.jsp`):** 100% scriptlet-free viewer preserving all multi-card DOM IDs and contracts expected by `hospitalReportManager/hrmActions.js`, same-origin `<iframe>` PDF display, version history links, and null-safe date/subclass rendering (`#6928` `BUG-D10-05` & `#2842`).
6. **Batch 3a Staged Subclass Repository Migration:** All Batch 7 components MUST exclusively inject and use the Batch 3a clean-room subclass entity and repositories (backing existing MariaDB tables `HRMDocumentSubClass` and SQL table `HRMSubClass`) so Phase C can remove the staged Batch 3a legacy classes cleanly.

All new Tier C Java classes MUST use fresh CARLOS MVC names (`*2Action`, `*Service`, `*ViewModelAssembler`, `*ViewModel`, `*Request`, etc.) and Struts 7 DI Pattern 1 or Pattern 2 (`docs/architecture/layer-names.md`).

---

## External Contracts

### 1. Struts 7 Action Mappings (`struts-document.xml` & `struts-encounter.xml`)

| Config File | Action Name (Tier A) | HTTP Method | Results | Response Type |
|---|---|---|---|---|
| `struts-encounter.xml` | `encounter/displayHRM` → `EctDisplayHRM2Action` (Tier B) | `GET` (eChart navbar dispatch) | Inherited from `EctDisplayAction` | Populates `NavBarDisplayDAO` |
| `struts-document.xml` | `hospitalReportManager/ViewDocList` → `ViewHRMDocList2Action` | `GET`/`HEAD` | `success` → `/WEB-INF/jsp/hospitalReportManager/displayHRMDocList.jsp` | `text/html` |
| `struts-document.xml` | `hospitalReportManager/Display` → fresh Tier C `*2Action` | `GET`/`HEAD` & server-side `INCLUDE` | `display` → `/WEB-INF/jsp/hospitalReportManager/displayHRMReport.jsp`; `NONE` on 404 or unauthorized/missing `INCLUDE` | `text/html` (full page or inline fragment) |
| `struts-document.xml` | `hospitalReportManager/Modify` → fresh Tier C `*2Action` | `POST` only | No JSP results; always writes JSON directly and returns `NONE` | `application/json;charset=UTF-8` |

### 2. Tier B Preserved Public Signature (`EctDisplayHRM2Action`)

- Package & class: `io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayHRM2Action extends EctDisplayAction`
- Public methods:
  - `public EctDisplayHRM2Action()` (or Spring DI constructor matching `EctDisplayAction` requirements)
  - `public EctDisplayHRM2Action(SecurityInfoManager securityInfoManager, OscarLogDao oscarLogDao)`
  - `public boolean getInfo(EctSessionBean bean, HttpServletRequest request, NavBarDisplayDAO Dao)`
  - `public String getCmd()` (returns `"HRM"`)
  - `public static String earlierVersionsParameter(Object earlierVersions)`: when `earlierVersions` is a `String` matching `\d++(?:,\d++)*+` (possessive quantifiers preventing ReDoS backtracking), returns `"&duplicateLabIds=" + ids`; otherwise returns `""`.

### 3. `/hospitalReportManager/Display` Parameters & Standalone vs `INCLUDE` Contract

- **Request parameters accepted:** `id`, `segmentID` / `segmentId`, `providerNo`, `searchProviderNo`, `status`, `demoName`, `demographicNo`, `duplicateLabIds`, `isListView`, `inboxInline`, `inWindow`.
- **Standalone vs Server-Side `INCLUDE` Behavioral Matrix:**
  - The action MUST determine include mode strictly via `request.getAttribute(jakarta.servlet.RequestDispatcher.INCLUDE_REQUEST_URI) != null` — **NEVER** from the client-controllable `inboxInline` parameter!

| Condition | Standalone Request (`INCLUDE_REQUEST_URI == null`) | Server-Side `INCLUDE` (`INCLUDE_REQUEST_URI != null`) |
|---|---|---|
| Missing `_hrm` read privilege (`_hrm`, `"r"`) | Throw `SecurityException("missing required sec object (_hrm)")` (HTTP 403) | Return `ActionSupport.NONE` (empty output; do not fail host inbox page) |
| Patient lockout (`!HRMReportAccess.mayReadReport(...)`) | Throw `HRMReportAccess.denied()` (`SecurityException`, HTTP 403) | Render `<div class="hrm-report-refused" role="alert"><fmt:message key="demographic.demographiceditdemographic.accessDenied"/></div>` and STOP before reading report row or file |
| Missing/malformed `id` or `HRMDocument` row not found (`document == null`) | `response.sendError(404)` and return `ActionSupport.NONE` | Return `ActionSupport.NONE` (empty output) |
| Report row found, XML file unparseable (`hrmReport == null`) | Forward to `display` rendering `<h1>HRM report not found! Please check the file location.</h1>` | Forward to `display` rendering the not-found heading |
| Authorized & parsed | Record `LogAction` READ audit (`CON_HRM`), mark provider link viewed, assemble ViewModel, return `"display"` | Same, with `inboxInline` UI layout flags propagated from request parameter |

- **Inline Inbox Integration (`oscarMDS/Page.jsp`):**
  - Update `oscarMDS/Page.jsp` in Phase B to replace its direct JSP include with `<jsp:include page="/hospitalReportManager/Display" flush="true">` preserving all 8 `<jsp:param>` entries: `inboxInline="true"`, `id`, `segmentID`, `providerNo`, `searchProviderNo`, `status`, `demoName`, and `duplicateLabIds`.

### 4. `/hospitalReportManager/Modify` JSON API Contract

- **HTTP Method:** `POST` only (case-insensitive check). Non-POST sends HTTP `405 Method Not Allowed` (with `Allow: POST`) and returns `NONE` before privilege checks or DAO calls.
- **Content-Type:** Always `application/json;charset=UTF-8`, `CharacterEncoding: UTF-8`, returning `ActionSupport.NONE`.
- **Standard JSON Response Keys:**
  - `success` (boolean)
  - `message` (String: `"Success"`, `"Error encountered"`, `"Unsupported HRM modify method"`, or localized `dms.error.descriptionTooLong`)
  - `clearedCount` (int, included on `signOff` responses)
  - `mrpRouted` (boolean, included on `assignDemographic` responses; `true` ONLY when committed & routed)
  - `providers` (JSON array of `{id, name, signedOff, signedOffTimestamp}`, included on successful `assignDemographic` and `removeDemographic` responses, strictly excluding unclaimed `"-1"` rows)
- **Dispatch (`method` parameter, case-insensitive):**
  - `makeIndependent` (`reportId`)
  - `signOff` (single `reportId`, single `signedOff` in `{"0", "1"}`)
  - `assignProvider` (`reportId`, `providerNo`)
  - `removeDemographic` (`reportId`)
  - `assignDemographic` (`reportId`, `demographicNo`)
  - `makeActiveSubClass` (`reportId`, `subClassId`)
  - `removeProvider` (`providerMappingId`)
  - `addComment` (`reportId`, `comment`)
  - `deleteComment` (`commentId`)
  - `setDescription` (`reportId`, `description`)
  - `updateCategory` (`reportId`, `categoryId`)
  - Missing or unrecognized `method`: HTTP `400` + `{"success":false,"message":"Unsupported HRM modify method"}`.

### 5. `displayHRMDocList.jsp` & `displayHRMReport.jsp` DOM Contracts

- **`displayHRMDocList.jsp` (scriptlet-free, rendered via `ViewHRMDocList2Action`):**
  - Preserves `#scrollNumber1`, `#tblHRM` (`DataTables` initialized with `"order": []` and localized i18n JSON), 7 columns (`reportType`, `description`, `reportStatus`, `Report Date`, `timeReceived`, `Category`, `Class/Subclass/Accompanying Subclass`), report links opening `/hospitalReportManager/Display?id=<id>&demographicNo=<demographicNo>&duplicateLabIds=<duplicateLabIds>` in a `700x900` popup window, and a 7-cell empty row with `eform.showmyform.msgNoData` when no reports exist.
- **`displayHRMReport.jsp` (scriptlet-free, multi-card safe for inline `oscarMDS/Page.jsp` inclusion & untouched `hospitalReportManager/hrmActions.js`):**
  - Root card: `<div id="hrmdoc_<id>" data-inbox-inline="<true|false>" data-inbox-window="<true|false>">`
  - Global `contextpath` (JS-encoded context path) and patient popup helpers `hrmLinkedDemographic(docId, renderedDemographicNo)`, `popupPatient(...)`, `popupPatientTickler(...)`, `popupPage(...)`, `openReport(id)` (reading live `#demofind<id>hrm` first so relinked patients open correctly).
  - Top action bar `#buttonBox`: `#msgBtn_<id>`, `#mainTickler_<id>`, `#mainEchart_<id>`, `#mainMaster_<id>`, `#mainApptHistory_<id>` (disabled when unlinked; every `onClick` URL kept on a single unbroken line).
  - Report content `#hrmReportContent`: `#hrmHeader`, `#hrmNotice`, `#similarNotice<id>` + `#similarstatus<id>` (when `allDocumentsWithRelationship.size() > 1`), binary preview (image `<img>` for `.gif/.jpg/.jpeg/.png`, **same-origin `<iframe>` with `&disposition=inline` for `.pdf` — never `<object>`/`<embed>`**, download link using stored `document.getReportHash()`), or HTML-encoded text content with `\n` rendered as `<br />`.
  - Info sidebar `#infoBox`: Report Date, Demographic Info, Report Class, Subclass / Accompanying Subclass (`#subclassstatus<id>`), Source Author(s), Linked Demographic (`#demostatus<id>`, hidden `#demofind<id>hrm`, `#activeOnly<id>hrm`, `#autocompletedemo<id>hrm`), Assigned Providers (`#provstatus<id>`, `#assignedProviders<id>`, unmatched providers, `#providerList<id>hrm`, `#provfind<id>hrm`, `#autocompleteprov<id>hrm`, `#autocomplete_choicesprov<id>hrm`), Categorization (`#chooseCategory_<id>`, `#selectedCategory_<id>`, `#showCategory_<id>`, `#hrmCategory_<id>`, and **`#categorystatus<id>` OUTSIDE both `#chooseCategory_<id>` and `#showCategory_<id>`**), Print form (`/hospitalReportManager/PrintHRMReport`: button calling `printHrm('<id>')` when `inboxInline=true`, submit button otherwise), `#save<id>hrm`, `#signoff<id>` (`"Revoke Sign-Off"` vs `"Sign-Off"`), `#signoffstatus<id>`.
  - Boxes: `#duplicateAndSimilarBox`, `#descriptionBox` (`<label for="descriptionField_<id>_hrm">`, `<input type="text" id="descriptionField_<id>_hrm" size="100" data-max-code-points="255" data-too-long-message="..." value="..."/>` with **NO `maxlength` attribute**, `#descriptionstatus<id>`), `#commentBox` (`#commentField_<id>_hrm`, `#commentstatus<id>`, `.documentComment` list), `#metadataBox`, `#duplicatesMessage` (version history table carrying `demographicNo` param when linked), and `<div role="alert"><fmt:message key="hrm.version.unavailable"/></div>` when `versionHistory.incomplete()` is true.

---

## Behavioral Requirements

### 1. `EctDisplayHRM2Action` (eChart HRM Navbar)
1. If the user lacks `_hrm` read privilege, return `true` immediately without populating navbar items.
2. Query `HRMUtil.listHRMDocuments(loggedInInfo, "report_date", false, bean.demographicNo, true)`.
3. For each report:
   - Append `&demographicNo=<bean.demographicNo>` when `bean.demographicNo` matches `\d+`.
   - Append `earlierVersionsParameter(hrmDocument.get("duplicateLabIds"))` (`&duplicateLabIds=...`) so historical HRM versions are never stranded when opened from the eChart (`#6928` `W3B-D10-02`).
   - Truncate display name (`MAX_LEN_TITLE`/`CROP_LEN_TITLE`/`ELLIPSES`) and autocomplete key (`MAX_LEN_KEY`/`CROP_LEN_KEY`/`ELLIPSES`).
   - HTML-encode the display name via `SafeEncode.forHtmlContent(...)` before wrapping with unread `*` markers when `!oscarLogDao.hasRead(providerNo, "hrm", hrmDocumentId)`.
   - Parse `report_date` (`yyyy-MM-dd`) defensively; on null or `ParseException`, set `serviceDateStr = "Error"` and `date = null`.
   - Open popup at `700 x 900` targeting `/hospitalReportManager/Display?id=<id>&segmentID=<id><chartPatientParameter><versionsParameter>`.
4. Sort items ascending by date (`NavBarDisplayDAO.DATESORT_ASC`) and return `true`.

### 2. `ViewHRMDocList2Action` & `displayHRMDocList.jsp`
1. Enforce `_hrm` read (`SecurityException("missing required sec object (_hrm r)")`) and, when `demographic_no` parses to a positive integer via `HRMReportAccess.number(...)`, enforce `HRMReportAccess.mayReadPatient(...)` (throwing `HRMReportAccess.denied()` on refusal).
2. Read optional `orderBy` (default `"report_date"`) and `orderAsc` (default `"false"`), call `HRMUtil.listHRMDocuments(loggedInInfo, orderBy, asc, demographicNo, true)` (null-safe when `demographic_no` is absent/non-positive or DAO returns empty), and publish an immutable ViewModel request attribute so `displayHRMDocList.jsp` contains zero scriptlets.
3. Preserve all existing `ViewHRMDocList2ActionUnitTest` expectations and update it in Phase B for ViewModel assembly.

### 3. `/hospitalReportManager/Display` & `displayHRMReport.jsp`
1. **Unforgeable Include Gating:** Use `request.getAttribute(RequestDispatcher.INCLUDE_REQUEST_URI) != null` exclusively for standalone-vs-include security/error behavior; use `"true".equals(request.getParameter("inboxInline"))` strictly for UI layout (`data-inbox-inline` and Print button mode) and `"true".equals(request.getParameter("inWindow"))` for `data-inbox-window`.
2. **Audit & Viewed Tracking:** Mark the current provider's `HRMDocumentToProvider` row `viewed = 1` when present; write `LogAction.addLog(user, LogConst.READ, LogConst.CON_HRM, String.valueOf(reportId), remoteAddr[, demographicNo])`.
3. **Patient Link Selection & Category Resolution:** Select the active patient link via `HRMReportPatientLink.choose(demographicLinkList, request.getParameter("demographicNo"))`. Resolve category in exact precedence order: (a) `document.getHrmCategoryId()` if non-null; (b) active `HRMDocumentSubClass` lookup via `hrmCategoryDao.findBySubClassNameMnemonic(sendingFacilityId, subClass + ':' + mnemonic)`, falling back to the Batch 3a clean-room subclass mapping repository over SQL table `HRMSubClass`; (c) `"DEFAULT"` category.
4. **Version History & Binary Preview:** Delegate version history strictly to `HrmVersionService.history(loggedInInfo, document, hrmReport, request.getParameter("duplicateLabIds"), request.getLocale())`. For binary reports, always use stored `document.getReportHash()` on `/hospitalReportManager/HRMDownloadFile` and render `.pdf` attachments in a same-origin `<iframe>` with `&disposition=inline`.
5. **Spec-Authorized Null-Safety Fixes (`#6928` `BUG-D10-05` & `#2842`):** Handle null `reportDate` on similar/child documents, null `subClassDateTime`, missing `ObservationDateTime` entries in accompanying subclass lists, and null report class/subclass/author/text/description values without throwing `NullPointerException` or `IndexOutOfBoundsException`.

### 4. `/hospitalReportManager/Modify` Operations
1. **Authorization & Lockout Before Dispatch:**
   - Reject non-POST with HTTP `405` before privilege or DAO calls.
   - Require `_hrm` write privilege (`SecurityException("missing required sec object (_hrm)")`).
   - Before dispatching any handler, resolve ALL referenced `reportId`s — including resolving `providerMappingId` (for `removeProvider`) and `commentId` (for `deleteComment`) to their owning `hrmDocumentId` — and verify `HRMReportAccess.mayReadReport(...)` for each. Refusal returns HTTP `403` JSON `{"success":false,"message":"Error encountered"}`; lookup exception returns HTTP `500` JSON `{"success":false,"message":"Error encountered"}`.
2. **`signOff` Strict Contract:**
   - Require strictly one `reportId` and strictly one `signedOff` parameter whose trimmed integer value is `0` or `1` (else HTTP `400` JSON).
   - Verify `hrmDocumentDao.find(reportId.intValue()) != null` before mutating (missing → HTTP `400`; lookup error → HTTP `500` with `clearedCount: 0`).
   - Lock report via `hrmDocumentDao.findForUpdate(reportId)` inside a transaction and call `HrmProviderRoutingService.setSignedOff(reportId, providerNo, signedOff, new Date())`, returning `{success, message, clearedCount}`.
3. **`assignProvider` Existence & Deduplication:**
   - Verify parseable `reportId` and `hrmDocumentDao.find(hrmDocumentId.intValue()) != null` before writing (missing/malformed → HTTP `400`; lookup error → HTTP `500`).
   - Lock report via `findForUpdate` and delegate to `HrmProviderRoutingService.assignProvider(hrmDocumentId, providerNo)`.
4. **`removeProvider` Unclaimed Placeholder Invariant (Spec-Authorized Fix `#6928` `W2B-D10-06`):**
   - Look up the routing row by `providerMappingId`; if found, lock its owning `HRMDocument` via `findForUpdate(hrmDocumentId)` inside a transaction, delete the routing row, and check remaining rows for `hrmDocumentId`.
   - If deleting the row leaves **zero** routing rows for the report, insert an unclaimed placeholder `HRMDocumentToProvider` row (`providerNo = HrmProviderRoutingService.UNCLAIMED_PROVIDER_NO` [`"-1"`], `signedOff = 0`) so the report never disappears from every inbox.
5. **`assignDemographic` & `removeDemographic` Atomicity:**
   - Both run inside `TransactionTemplate` locking the report via `findForUpdate`.
   - `assignDemographic` validates `patientId > 0`, enforces `HRMReportAccess.mayReadPatient` (HTTP `403` on denial), verifies `demographicDao.getDemographicById(patientId) != null` (HTTP `400`), deletes existing links via bulk `hrmDocumentToDemographicDao.deleteByHrmDocumentId(docId)` with **NO swallowed exception**, merges the new `HRMDocumentToDemographic`, calls `mrpRoutingService.routeMatchedHrmToMrp(docId, patientId, actorProviderNo)`, and reads the committed `providers` array (excluding `"-1"`) inside the same transaction. Returns `{success, message, mrpRouted, providers}`.
   - `removeDemographic` calls bulk `deleteByHrmDocumentId(docId)`, calls `mrpRoutingService.routeMatchedHrmToMrp(docId, null, actorProviderNo)`, and captures the updated `providers` array (excluding `"-1"`) inside the same transaction. Returns `{success, message, providers}`.
6. **`makeActiveSubClass` Ownership Verification:**
   - Inside `findForUpdate(documentId)` transaction, loads `target` by `subClassId` and verifies `target != null && Integer.valueOf(documentId).equals(target.getHrmDocumentId())` **BEFORE** deactivating all subclasses for `documentId`; after bulk deactivation, calls `refresh(target)`, sets `active = true`, and merges.
7. **`makeIndependent` Group Promotion:**
   - Inside `findForUpdate(reportId)` transaction: if child (`parentReport != null && !parentReport.equals(reportId)`), sets `parentReport = null`; if parent with children, promotes earliest child (`children.get(0)`) to `parentReport = null` and repoints all other children to `newParentDoc.getId()`.
8. **`setDescription` 255 Code-Point Limit:**
   - Validates `HRMDocument.descriptionFits(descriptionString)` (Unicode code points, not UTF-16 length) before DB lookup; on refusal returns `{"success":false,"message":"<dms.error.descriptionTooLong>"}`. Returns `success: false` if document is not found.
9. **`addComment` Blank Rejection (Spec-Authorized Fix `#6928` `MED1-D10-07`):**
   - Rejects `null` or blank (`comment.isBlank()`) comment text with HTTP `400` and `{"success":false,"message":"Error encountered"}` without writing to the database. Stores non-blank text raw (never pre-HTML-escaped).
10. **`updateCategory` Null Safety:**
    - Returns `success: false` whenever `categoryId`/`reportId` is unparseable, `document == null`, or persistence fails (never swallowing errors to return `"Success"`).
11. **Unknown `method`:** Returns HTTP `400` with `{"success":false,"message":"Unsupported HRM modify method"}`.

---

## Security & Privacy

1. **Unforgeable Server-Side Include Gate:** `/hospitalReportManager/Display` MUST check `RequestDispatcher.INCLUDE_REQUEST_URI != null` — NEVER client parameters — when deciding between HTTP 403/404 refusal vs inline refusal rendering.
2. **Per-Patient Lockout Enforcement Everywhere:** `HRMReportAccess` is enforced on `ViewHRMDocList2Action`, `/hospitalReportManager/Display`, and `/hospitalReportManager/Modify` (including resolving `providerMappingId` and `commentId` to `hrmDocumentId` before modifying, and checking target patient readability on `assignDemographic`).
3. **CSRF & Verb Safety:** `/hospitalReportManager/Modify` rejects all non-POST verbs with HTTP `405` before authorization or DAO execution, and returns `application/json` directly (`NONE`) so HTML-decorating filters never inject scripts into JSON replies.
4. **CSP & XSS Safety:**
   - Both `displayHRMDocList.jsp` and `displayHRMReport.jsp` MUST have **0 raw JSP scriptlets** and encode every dynamic value with `<carlos:encode>` / `${carlos:for*}`.
   - Binary PDFs render strictly via same-origin `<iframe>` (`object-src 'none'` compliant).
   - `EctDisplayHRM2Action` HTML-encodes report names before inserting into eChart navbar HTML (`#7107`).
5. **PHI-Safe Errors & Audit:**
   - Never expose exception messages, stack traces, or report contents in JSON responses or error logs; record `LogAction` READ audit (`CON_HRM`) on every authorized display.

---

## Acceptance Criteria

1. **Clean Compilation & Zero Scriptlets:** Compiles cleanly on Java 25 (`mvn -o test-compile` and `mvn -o compile -Pjspc`), passes Checkstyle, SpotBugs, PMD, `check-jsp-directives.py`, `check-encoder-null-safety.sh`, and `JspOutputEncodingPolicyUnitTest`, with **0 raw scriptlets** in `displayHRMDocList.jsp` and `displayHRMReport.jsp`.
2. **Black-Box Characterization & Spec-Authorized Fix Verification:** `Batch7CharacterizationTest` and updated `ViewHRMDocList2ActionUnitTest` pass 100%, verifying:
   - `EctDisplayHRM2Action` `_hrm r` gate, `&duplicateLabIds=...` formatting/ReDoS safety, HTML title encoding, unread `*` marker, and null/bad date handling.
   - `ViewHRMDocList2Action` `_hrm r` gate, patient lockout refusal, and ViewModel population.
   - `/hospitalReportManager/Display` standalone 403/404 vs `INCLUDE_REQUEST_URI` inline refusal / empty `NONE`, `inboxInline` non-spoofability for authz, and `LogAction` READ audit.
   - `/hospitalReportManager/Modify` POST-only 405, `_hrm w` check, `mayReadNamedReports` lockout on `reportId`/`providerMappingId`/`commentId`, 400 on unknown method, `signOff` strict single-ID & `{0,1}` validation + `clearedCount`, `assignProvider` existence check, `removeProvider` `"-1"` placeholder preservation (`W2B-D10-06`), `assignDemographic`/`removeDemographic` JSON + MRP routing + no swallowed delete catch, `makeActiveSubClass` ownership check before deactivation, `makeIndependent` parent/child promotion, `setDescription` 255 code-point cap, `addComment` blank rejection (`MED1-D10-07`), and `updateCategory` missing-doc refusal.
3. **Browser & Node Contract Gates:** All Batch 7 Playwright and Node tests (`hrm-report-actions.test.js`, `hrm-viewer-linked-patient.test.js`, `hrm-viewer-relinked-patient`, `hrm-tickler`, `hrm-report-print-download`, `hrm-version-history`, `hrm-window`, `detached-delete-hrm`, `gap-records-hrm-report-actions`, `inbox-hrm-file-forward`) pass cleanly after Phase C wiring.
