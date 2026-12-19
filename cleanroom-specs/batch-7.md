# Track 1 Batch 7 Specification: HRM Actions, ViewModels, Report JSPs & `hrmActions.js`

- **Status:** Role A Clean-Room `r2.1` (Option B) Specification (Frozen for Role B Implementation)
- **Target Branch:** `release/2026.08`
- **Architecture Standard:** CARLOS MVC + Java 25 (`<release>25</release>`) + Struts 7 + Spring 7 + Hibernate 7 + Tomcat 11 (`docs/architecture/mvc.md`, `docs/architecture/layer-names.md`, `docs/architecture/library-conventions.md`, `docs/JSP-REFACTORING-GUIDE.md`)

---

## Scope & Purpose

This specification defines the complete external contracts, observable behaviors, Spec-Authorized Behavioral Fixes, security invariants, DOM/JavaScript interfaces, and acceptance criteria for **Track 1 Batch 7 (`r2.1` All-in-One Option B)**:

1. **Encounter Navbar HRM Module (`EctDisplayHRM2Action` — Tier B preserved class):** Clean-room implementation behind its existing Struts action `encounter/displayHRM` and public static helper `earlierVersionsParameter(Object)`.
2. **HRM Report Viewer Endpoint (`hospitalReportManager/Display`):** Fresh CARLOS MVC `*2Action`, immutable request/ViewModel Java 25 `record`s (containing ONLY active parameters — omitting dead unused criteria fields), and `@Service` assembler. *(Note: `oscarMDS/Page.jsp` already routes inline inbox HRM previews directly to `/hospitalReportManager/Display` from Batch 6b, so Batch 7 does NOT modify `Page.jsp`.)*
3. **HRM Report Mutation Endpoint (`hospitalReportManager/Modify`):** Fresh CARLOS MVC POST-only JSON `*2Action` and supporting `@Service` collaborator(s) implementing all 11 inline report-viewer mutations under `ISOLATION_READ_COMMITTED` + `findForUpdate` lock-scoped authorization, bulk JPQL provider removal, and Spec-Authorized Behavioral Fixes (`#6928` `W2B-D10-06` and `MED1-D10-07`).
4. **Per-Patient HRM Document List (`ViewHRMDocList2Action` + scriptlet-free `displayHRMDocList.jsp`):** Extending the existing non-target gate `ViewHRMDocList2Action` in Phase B to assemble an immutable ViewModel so `/WEB-INF/jsp/hospitalReportManager/displayHRMDocList.jsp` renders with zero raw scriptlets and properly escaped URLs.
5. **Scriptlet-Free HRM Report Viewer (`/WEB-INF/jsp/hospitalReportManager/displayHRMReport.jsp`):** 100% scriptlet-free viewer preserving all verified multi-card DOM IDs and Playwright/JS contracts, same-origin `<iframe>` PDF display, HRM-namespaced popups (never clobbering `showDocument.js` globals), version history links, no nested `<form>` when rendered inline, correct `initProviderAutocomplete` 4-arg callback binding, and null-safe date/subclass rendering (`#6928` `BUG-D10-05` & `#2842`).
6. **Clean-Room HRM Client Controller (`src/main/webapp/hospitalReportManager/hrmActions.js` — NEW Option B target):** Clean-room re-implementation of all client-side HRM report viewer actions, JSON response handling, sign-off / revoke inbox notifications (`BroadcastChannel` + direct fallback), UTF-8 code-point description validation with out-of-order attempt guarding, category editing, provider/demographic linking, print navigation, and demographic autocomplete setup.
7. **Batch 3a Fresh Subclass Repository Integration:** All Batch 7 components MUST exclusively inject and use Batch 3a's fresh report-subclass and facility-rule repositories (backing existing MariaDB tables `HRMDocumentSubClass` and SQL table `HRMSubClass`).

All new Java classes MUST use fresh CARLOS MVC names (`*2Action`, `*Service`, `*ViewModelAssembler`, `*ViewModel`, `*Request`, etc.) per `docs/architecture/layer-names.md`. Both new Struts 7 `*2Action` classes (`hospitalReportManager/Display` and `hospitalReportManager/Modify`) MUST provide an `@Autowired` multi-argument DI constructor **AND** a public no-argument fallback constructor (resolving Spring-managed collaborators lazily via `SpringUtils.getBean(...)` for standalone/harness instantiation).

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
- Public constructor & methods (exact active Tier B ABI — do NOT add a dead 2-arg public constructor):
  - `public EctDisplayHRM2Action()`
  - `public boolean getInfo(EctSessionBean bean, HttpServletRequest request, NavBarDisplayDAO dao)`
  - `public String getCmd()` (returns `"HRM"`)
  - `public static String earlierVersionsParameter(Object earlierVersions)`: when `earlierVersions` is a non-empty `String` consisting solely of comma-separated ASCII digit sequences (validated in linear time with zero ReDoS backtracking risk), returns `"&<earlier-versions-param>=" + earlierVersions` (where `<earlier-versions-param>` is the camelCase query parameter matching `LabResultData.getDuplicateLabIds()`, `HRMUtil.listHRMDocuments`, and untouched `LabDataController`); otherwise returns `""`.

### 3. `/hospitalReportManager/Display` Active Parameters & Standalone vs `INCLUDE` Contract

- **Active request parameters accepted:** `id`, `segmentID` / `segmentId`, `demographicNo`, the earlier-versions parameter (matching `LabResultData.getDuplicateLabIds()` / `LabDataController`), `inboxInline`, `inWindow` (plus optional inbox navigation context `providerNo` and `status` forwarded onto version-history links so `scripts/hrm-version-history-playwright-checks.js` preserves inbox context when opening earlier versions).
- **Privilege Check First:** Enforce `_hrm` read privilege (`_hrm`, `"r"`) **BEFORE** parsing request parameters into the display request object.
- **Standalone vs Server-Side `INCLUDE` Behavioral Matrix:**
  - The action MUST determine include mode strictly via `request.getAttribute(jakarta.servlet.RequestDispatcher.INCLUDE_REQUEST_URI) != null` — **NEVER** from the client-controllable `inboxInline` parameter!

| Condition | Standalone Request (`INCLUDE_REQUEST_URI == null`) | Server-Side `INCLUDE` (`INCLUDE_REQUEST_URI != null`) |
|---|---|---|
| Missing `_hrm` read privilege (`_hrm`, `"r"`) | Throw `SecurityException("missing required sec object (_hrm)")` (HTTP 403) | Return `ActionSupport.NONE` (empty output; do not fail host inbox page) |
| Patient lockout (`!HRMReportAccess.mayReadReport(...)`) | Throw `HRMReportAccess.denied()` (`SecurityException`, HTTP 403) | Render `<div class="hrm-report-refused" role="alert"><fmt:message key="demographic.demographiceditdemographic.accessDenied"/></div>` and STOP before reading report row or file |
| Missing/malformed `id` or `HRMDocument` row not found (`document == null`) | `response.sendError(404)` and return `ActionSupport.NONE` | Return `ActionSupport.NONE` (empty output) |
| Report row found, XML file unparseable (`hrmReport == null`) | Do NOT mark `viewed = 1`; forward to `display` rendering not-found alert heading | Do NOT mark `viewed = 1`; forward to `display` rendering not-found alert heading |
| Authorized & parsed (`hrmReport != null`) | Mark provider link `viewed = 1` ONLY after `parseReport` succeeds, record `LogAction` READ audit (`CON_HRM`), assemble ViewModel, return `"display"` | Same, with `inboxInline` / `inWindow` UI layout flags propagated from request parameters |

### 4. `/hospitalReportManager/Modify` JSON API Contract

- **HTTP Method:** `POST` only (case-insensitive check using `Locale.ROOT`). Non-POST sends HTTP `405 Method Not Allowed` (with `Allow: POST`) and returns `NONE` before privilege checks or DAO calls.
- **Content-Type:** Always `application/json;charset=UTF-8`, `CharacterEncoding: UTF-8`, returning `ActionSupport.NONE`.
- **Standard JSON Response Keys:**
  - `success` (boolean)
  - `message` (non-empty `String`: `"Success"` on successful mutations — asserted by untouched HRM Playwright suites `detached-delete-hrm` and `gap-records-hrm-report-actions`; localized `dms.error.descriptionTooLong` when description exceeds 255 code points; non-empty fixed error text on failures)
  - `clearedCount` (int, included on `signOff` responses)
  - `mrpRouted` (boolean, included on `assignDemographic` responses; `true` ONLY when committed & routed)
  - `providers` (JSON array of `{id, name, signedOff, <signed-off-timestamp>}` where `<signed-off-timestamp>` is the camelCase JSON property matching `HRMDocumentToProvider.getSignedOffTimestamp()`, included on successful `assignDemographic` and `removeDemographic` responses, strictly excluding unclaimed `"-1"` rows)
- **Dispatch (`method` parameter, normalized case-insensitively with `Locale.ROOT` for SpotBugs `IMPROPER_UNICODE` safety):**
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
  - Missing or unrecognized `method`: HTTP `400` with `{"success":false,"message":"<non-empty fixed message>"}`.

### 5. `displayHRMDocList.jsp` & `displayHRMReport.jsp` Verified DOM Contracts

- **`displayHRMDocList.jsp` (scriptlet-free, rendered via `ViewHRMDocList2Action`):**
  - Standalone HTML root declares `<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">`.
  - Renders `#tblHRM` (`DataTables` initialized with `"order": []` and localized i18n JSON; let DataTables display its native localized empty-table state when no reports exist — do NOT emit a dummy empty-table placeholder row using an unrelated eForm resource key!).
  - 7 columns (`reportType`, `description`, `reportStatus`, Report Date, `timeReceived`, Category, Class/Subclass/Accompanying Subclass).
  - Each report link opens `/hospitalReportManager/Display?id=<id>&demographicNo=<demographicNo>&<earlier-versions-param>=<csv>` (using the camelCase earlier-versions query parameter matching `LabResultData.getDuplicateLabIds()` / `LabDataController`) in a popup window (clean responsive popup dimensions — no hardcoded legacy popup dimensions), keeping `/hospitalReportManager/Display?id=<id>&` in the link's `onclick` (required by `scripts/lib/hrm-report-list.js`).
  - **Single-Escaped `href` Hygiene:** Construct `<c:set var="reportUrl">` with raw `&` query separators before applying `${carlos:forHtmlAttribute(reportUrl)}` on `<a href>` so non-JS/middle-click URLs never double-escape `&amp;amp;`.
- **`displayHRMReport.jsp` (scriptlet-free, multi-card safe for inline `oscarMDS/Page.jsp` inclusion & `hospitalReportManager/hrmActions.js`):**
  - **Standalone Mode (`not inboxInline`):** Declares `<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">` and loads `share/javascript/Oscar.js` (providing `popup2`), `js/demographicProviderAutocomplete.js` (providing `resultFormatter3`), `js/carlosAutocomplete.js` (providing `initProviderAutocomplete`), jQuery, jQuery UI, and `hospitalReportManager/hrmActions.js`.
  - **Root Card:** `<div id="hrmdoc_<id>" data-inbox-inline="<true|false>" data-inbox-window="<true|false>">`.
  - **Global `contextpath` & HRM-Namespaced Popup Helpers (NO Global Clobbering!):**
    - Sets `contextpath` to the JS-encoded servlet context path.
    - MUST NEVER define or overwrite `window.popupPatient`, `window.popupPatientTickler`, or `window.popupPage` (which would clobber `documentManager/showDocument.js` in Reader Mode on numeric Document/HRM ID collisions).
    - Uses HRM-namespaced popup helper(s) uniformly across standalone and inline modes (calling `popup2(...)`).
  - **Top Action Bar `#buttonBox` (Live `#demofind<id>hrm` Lookup & Exact 5 Tier A Routes):**
    - Renders `#msgBtn_<id>`, `#mainTickler_<id>`, `#mainEchart_<id>`, `#mainMaster_<id>`, `#mainApptHistory_<id>`.
    - All five buttons MUST be `disabled` when no patient is linked.
    - On click (keeping every `onclick` attribute on a single unbroken line), the HRM-namespaced helper reads the **live** linked demographic ID from `#demofind<id>hrm` first: if `#demofind<id>hrm` exists in the DOM and its trimmed value is blank, `"-1"`, or `"null"` (after an in-place unlink — `#7000`), return `false` and open nothing (do NOT fall back to the stale server-rendered patient ID). Fall back to the rendered patient ID ONLY when `#demofind<id>hrm` is absent from the DOM.
    - Exact 5 target routes opened via `popup2(...)`:
      1. `#msgBtn_<id>` → `<ctx>/messenger/SendDemoMessage?demographic_no=<demoNo>`
      2. `#mainTickler_<id>` → `<ctx>/tickler/ForwardDemographicTickler?docType=HRM&docId=<id>&demographic_no=<demoNo>`
      3. `#mainEchart_<id>` → `<ctx>/encounter/IncomingEncounter?updateParent=false&reason=<URI-encoded oscarMDS.segmentDisplay.labResults>&curDate=<yyyy-MM-dd>&appointmentNo=&appointmentDate=&startTime=&status=&demographicNo=<demoNo>`
      4. `#mainMaster_<id>` → `<ctx>/demographic/DemographicEdit?demographic_no=<demoNo>`
      5. `#mainApptHistory_<id>` → `<ctx>/demographic/DemographicApptHistory?orderby=appttime&dboperation=appt_history&limit1=0&limit2=25&demographic_no=<demoNo>`
  - **Report Content `#hrmReportContent`:**
    - `#hrmHeader`, `#hrmNotice` (including a visible "not the most current version" notice when viewing an older/non-latest version), `#similarNotice<id>` + `#similarstatus<id>` (when visible related reports > 1: renders the current report's own entry as non-clickable plain text and sibling reports as links to `/hospitalReportManager/Display?id=<relId>`), binary preview (`<img>` for `.gif`/`.jpg`/`.jpeg`/`.png`, **same-origin `<iframe>` with `&disposition=inline` for PDF — never `<object>`/`<embed>`**, download link `<ctx>/hospitalReportManager/HRMDownloadFile?hash=<storedHash>...`), or HTML-encoded text content preserving line breaks cleanly (HTML5 `<br>` or CSS `white-space: pre-wrap`).
  - **Info Sidebar `#infoBox`:**
    - Report Date, Demographic Info, Report Class, Subclass / Accompanying Subclass (`#subclassstatus<id>`), Source Author(s).
    - **Linked Demographic:** `#demostatus<id>` (rendering linked patient name + `(remove)` anchor when linked, else unlinked notice), hidden `#demofind<id>hrm`, `#activeOnly<id>hrm` with `onclick="setupHrmDemoAutoCompletion('<jsAttrId>')"`, `#autocompletedemo<id>hrm` (hidden while linked, visible when unlinked).
    - **Assigned Providers:** `#provstatus<id>`, `#assignedProviders<id>` (each provider row renders provider name, optional `<abbr title="...">(Signed-Off ...)</abbr>`, and `<a href="#" onclick="removeProvFromHrm('<mappingId>', '<reportId>'); return false;">(remove)</a>` — exact `onclick` selector matched by `scripts/detached-delete-hrm-playwright-checks.js`!), unmatched providers, `#providerList<id>hrm`, `#provfind<id>hrm`, `#autocompleteprov<id>hrm` initialized via untouched `js/carlosAutocomplete.js`'s **`initProviderAutocomplete("#autocompleteprov" + id + "hrm", contextpath, function (providerNo, firstName, lastName, item) { ... addProvToHrm(id, providerNo); })`** *(exact 4-argument callback signature from `carlosAutocomplete.js`, passing string `providerNo` to `addProvToHrm`!)*, `#autocomplete_choicesprov<id>hrm`.
    - **Categorization:** `#chooseCategory_<id>`, `#selectedCategory_<id>` with `onchange="updateCategory('<jsAttrId>')"`, `#showCategory_<id>` containing `(edit)` link (`onclick="editCategory('<jsAttrId>'); return false;"`), `#hrmCategory_<id>`, and `#categorystatus<id>` placed **outside** both `#chooseCategory_<id>` and `#showCategory_<id>`.
    - **Print & Sign-Off (No Illegal Nested `<form>` in Inline Mode):**
      - When **NOT** `inboxInline`: renders `<form method="post" action="<ctx>/hospitalReportManager/PrintHRMReport">` with explicit CSRF hidden input `<input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>`, hidden report ID fields, and `<input type="submit" .../>` (verified by `scripts/hrm-report-print-download-playwright-checks.js`).
      - When `inboxInline` is true: omits `<form>` completely (preventing illegal nested `<form>` inside `oscarMDS/Index.jsp`'s `#lab_form`) and renders `<input type="button" onclick="printHrm('<jsAttrId>')" .../>`.
      - `#save<id>hrm`, `#signoff<id>` (`value="Revoke Sign-Off"` vs `"Sign-Off"`), `#signoffstatus<id>`.
  - **Metadata, Description, Comments & Version History Boxes:**
    - `#duplicateAndSimilarBox`.
    - **`#descriptionBox`:** `<label for="descriptionField_<id>_hrm">`, `<input type="text" id="descriptionField_<id>_hrm" data-max-code-points="255" data-too-long-message="<localized dms.error.descriptionTooLong>" value="..."/>` with responsive CSS width (NO legacy fixed-column HTML `size` attribute and **NO `maxlength` attribute**), `<input type="button" value="Set Description" onclick="setDescription('<jsAttrId>')"/>`, and `#descriptionstatus<id>`.
    - **`#commentBox`:** displays `Displaying <N> comment(s)` header (`Displaying 0 comments`, `Displaying 1 comment`, `Displaying 2 comments`), `#commentField_<id>_hrm`, `<input type="button" value="Add Comment" onclick="addComment('<jsAttrId>')"/>`, `#commentstatus<id>`, and `.documentComment` items where each comment's delete link renders `(Delete this comment)` invoking `deleteComment(commentId, reportId)`.
    - `#metadataBox`.
    - **`#duplicatesMessage`:** version history `<table>` (`tbody tr td:first-child a`) whose links carry `id`, `segmentId`, `providerNo` (if present), `status` (if present), and `demographicNo` (when linked) and open via a clean HRM-namespaced popup handler preserving `window.opener === window` (verified by `scripts/hrm-version-history-playwright-checks.js` — do NOT emit legacy inline `window.open(...)` handlers with a null target); renders `"Unknown date"` for missing dates and `<div role="alert"><fmt:message key="hrm.version.unavailable"/></div>` when `versionHistory.incomplete()` is true.

### 6. `src/main/webapp/hospitalReportManager/hrmActions.js` External Client Contract

All global functions below MUST be defined by the clean-room `hrmActions.js` (re-inclusion safe when multiple inline HRM cards load in one page) and communicate exclusively via `POST contextpath + "/hospitalReportManager/Modify"` using `jQuery.ajax({ type: "POST", ..., dataType: "json" })` (which receives CSRF headers automatically from CSRFGuard and sets `X-Requested-With: XMLHttpRequest`):

| Global Function | Wire Request (`POST /hospitalReportManager/Modify`) | Required DOM & Lifecycle Behavior |
|---|---|---|
| `addComment(reportId)` | `{method: "addComment", reportId, comment}` (value from `#commentField_<id>_hrm`) | Writes `result.message` into `#commentstatus<id>` via `textContent`. |
| `deleteComment(commentId, reportId)` | `{method: "deleteComment", commentId}` | Writes `result.message` into `#commentstatus<id>` via `textContent`. |
| `signOffHrm(reportId)` / `revokeSignOffHrm(reportId)` / `doSignOff(reportId, isSign)` | Form-encoded `method=signOff&signedOff=<1\|0>&reportId=<encodedId>` | On failure: writes `result.message` to `#signoffstatus<id>` (no inbox broadcast, no close). On success: clears `#signoffstatus<id>`; toggles `#signoff<id>` `value` between `"Revoke Sign-Off"` and `"Sign-Off"` and rebinds `.onclick` as a JS function (never inline `javascript:` attribute); notifies inbox via `BroadcastChannel('inboxhub-refresh')` (`{action: 'refresh', segmentID, labType: 'HRM', clearedCount}` preserving `0` vs `undefined`, or `{action: 'hrm-revoked', segmentID, labType: 'HRM'}`) + direct window fallback (`self.opener`, `window.parent`, or `window` for inline legacy inbox) — never double-notifying a broadcast-reached modern Inboxhub, reloading a cached older Inboxhub lacking `refreshInboxhubAfterHrmRevoke` on revoke, and always calling `refreshCategoryList()` (NEVER bare-id `removeReport`) on legacy `oscarMDS` inbox; on sign-off only (never revoke): hides `.document-card.card` when framed (`window.frameElement`), calls `window.close()` when `#hrmdoc_<id>` has `data-inbox-window="true"` (even with COOP-nulled `opener`, while keeping tickler/eChart popups open), hides `#hrmdoc_<id>` when `data-inbox-inline="true"`, and leaves ordinary standalone pages visible. |
| `makeIndependent(reportId)` | `{method: "makeIndependent", reportId}` | On failure: writes `result.message` to `#similarstatus<id>` leaving `#similarNotice<id>` intact. On success: clears both `#similarstatus<id>` and `#similarNotice<id>`. |
| `addDemoToHrm(reportId)` | `{method: "assignDemographic", reportId, demographicNo}` (`#demofind<id>hrm`) | On failure: writes `result.message` to `#demostatus<id>`. On success: rebuilds `#demostatus<id>` via safe DOM nodes (`result.message`, patient name prefix before `'('` from `#autocompletedemo<id>hrm`, clickable `(remove)` link); hides `#autocompletedemo<id>hrm`; enables all 5 patient buttons (`toggleButtonBar(true, reportId)`). If `Array.isArray(result.providers)`, calls `updateHrmProviderAssignments(reportId, result.providers)` without reload; else if `result.mrpRouted === true`, reloads standalone window or appends an MRP routing notice inside `#demostatus<id>` when framed/inline. |
| `removeDemoFromHrm(reportId)` | `{method: "removeDemographic", reportId}` | On failure: preserves existing patient name & `(remove)` link in `#demostatus<id>` and renders `result.message` inside a `.hrm-demo-status` child element. On success: replaces `#demostatus<id>` with `result.message` + `Not currently linked`, clears & displays `#autocompletedemo<id>hrm`, clears `#demofind<id>hrm`, disables all 5 patient buttons (`toggleButtonBar(false, reportId)`), and updates providers if `Array.isArray(result.providers)`. |
| `updateHrmProviderAssignments(reportId, providers)` | *(DOM updater)* | Rebuilds `#assignedProviders<id>` strictly via DOM text nodes (`createTextNode`): shows `No providers currently assigned` when empty; otherwise renders each provider entry (`{id, name, signedOff}` plus the camelCase timestamp property matching `HRMDocumentToProvider.getSignedOffTimestamp()`) with optional `<abbr title="...">(Signed-Off ...)</abbr>` and clickable `(remove)` anchor calling `removeProvFromHrm(provider.id, reportId)`. |
| `toggleButtonBar(show, reportId)` | *(DOM updater)* | Sets `disabled = !show` on `#msgBtn_<id>`, `#mainTickler_<id>`, `#mainEchart_<id>`, `#mainMaster_<id>`, `#mainApptHistory_<id>`. |
| `addProvToHrm(reportId, providerNo)` | `{method: "assignProvider", reportId, providerNo}` | Writes `result.message` to `#provstatus<id>` via `textContent`. |
| `removeProvFromHrm(mappingId, reportId)` | `{method: "removeProvider", providerMappingId: mappingId}` | Writes `result.message` to `#provstatus<id>` via `textContent`. |
| `makeActiveSubClass(reportId, subClassId)` | `{method: "makeActiveSubClass", reportId, subClassId}` | Writes `result.message` to `#subclassstatus<id>` via `textContent`; calls `window.location.reload()` ONLY after `result.success === true`. |
| `printHrm(hrmReportId)` | `GET` navigation | Navigates to `contextpath + "/hospitalReportManager/PrintHRMReport?segmentId=" + encodeURIComponent(hrmReportId) + "&hrmReportId=" + encodeURIComponent(hrmReportId)`. |
| `setDescription(reportId)` | `{method: "setDescription", reportId, description}` | Uses a per-report monotonic attempt counter so stale slow replies never overwrite the status of the current text. Counts Unicode code points (`Array.from(description).length`) against `data-max-code-points` on `#descriptionField_<id>_hrm`; if over limit, displays `data-too-long-message` (or a non-empty fallback) in `#descriptionstatus<id>` WITHOUT posting and preserving typed text. Otherwise posts and updates `#descriptionstatus<id>` only if still the latest attempt. |
| `editCategory(reportId)` / `updateCategory(reportId)` | `{method: "updateCategory", reportId, categoryId}` (`#selectedCategory_<id>`) | `editCategory` reveals `#chooseCategory_<id>` and hides `#showCategory_<id>`. `updateCategory` ignores empty value; on failure shows `result.message` in `#categorystatus<id>` keeping chooser open and label intact; on success clears `#categorystatus<id>`, updates ONLY `#hrmCategory_<id>.textContent` (leaving `<select>` options intact), swaps chooser/label visibility, and NEVER disables patient buttons. |
| `setupHrmDemoAutoCompletion(docId)` | `POST /demographic/SearchDemographic` (`{jqueryJSON: 'true', activeOnly, term}`) | Initializes jQuery UI `.autocomplete` (`minLength: 2`) on `#autocompletedemo<docId>hrm` reading `#activeOnly<docId>hrm` checked state; populates label/value (`#demofind<docId>hrm`) and calls `addDemoToHrm(docId)` on selection. |
| Error / Unparseable `2xx` Handling | *(Shared AJAX `error` callback)* | Never leaves status blank on transport error; when `status === 'parsererror'` on a `2xx` HTTP reply, displays a clear reconciliation warning advising the clinician to refresh the report and inbox before retrying (never claiming safe retry, never broadcasting, never closing). |

---

## Behavioral Requirements

### 1. `EctDisplayHRM2Action` (eChart HRM Navbar)
1. If the user lacks `_hrm` read privilege, return `true` immediately without populating navbar items.
2. Resolve the navbar section heading via message key `encounter.Index.msgHRMDocuments`.
3. Query `HRMUtil.listHRMDocuments(loggedInInfo, "report_date", false, bean.demographicNo, true)`.
4. For each report:
   - Append `&demographicNo=<bean.demographicNo>` when `bean.demographicNo` is a positive ASCII digit string.
   - Append `earlierVersionsParameter(...)` reading the earlier-versions map entry from `HRMUtil.listHRMDocuments` (camelCase key matching `LabResultData.getDuplicateLabIds()`) so historical HRM versions remain accessible from the eChart (`#6928` `W3B-D10-02`).
   - Truncate display name (`MAX_LEN_TITLE`/`CROP_LEN_TITLE`/`ELLIPSES`) and autocomplete key (`MAX_LEN_KEY`/`CROP_LEN_KEY`/`ELLIPSES`).
   - Set `item.setLinkTitle(...)` to the **unencoded** raw display name (preventing double HTML encoding), while HTML-encoding `item.setTitle(...)` via `SafeEncode.forHtmlContent(...)` (`#7107`). Do NOT wrap titles in literal asterisk markers; indicate read/unread cleanly if desired without introducing unencoded HTML.
   - Parse `report_date` (`yyyy-MM-dd`) defensively; on null or parse failure, handle cleanly with `date = null` and a safe fallback display (do NOT emit an unlocalized hardcoded error string as a date).
   - Build popup URL targeting `/hospitalReportManager/Display?id=<id>&segmentID=<id>` plus optional demographic and earlier-version query parameters, using non-negative hash masking (`hashCode() & 0x7fffffff`, SpotBugs `RV_ABSOLUTE_VALUE_OF_HASHCODE` safe) if constructing a window key.
   - When calling `addAutoCompleteItem(...)`, pass the popup invocation **WITHOUT trailing `; return false;`** so autocomplete execution succeeds cleanly.
5. Sort items ascending by date (`NavBarDisplayDAO.DATESORT_ASC`) and return `true`.

### 2. `ViewHRMDocList2Action` & `displayHRMDocList.jsp`
1. Enforce `_hrm` read (`SecurityException("missing required sec object (_hrm r)")`) and, when `demographic_no` parses to a positive integer via `HRMReportAccess.number(...)`, enforce `HRMReportAccess.mayReadPatient(...)` (throwing `HRMReportAccess.denied()` on refusal).
2. Read optional `orderBy` (default `"report_date"`) and `orderAsc` (default `"false"`), call `HRMUtil.listHRMDocuments(loggedInInfo, orderBy, asc, demographicNo, true)` (null-safe when `demographic_no` is absent/non-positive or DAO returns empty), and publish an immutable ViewModel request attribute so `displayHRMDocList.jsp` contains zero scriptlets.
3. Preserve all existing `ViewHRMDocList2ActionUnitTest` expectations and update it in Phase B for ViewModel assembly.

### 3. `/hospitalReportManager/Display` & `displayHRMReport.jsp`
1. **Privilege Check First & Unforgeable Include Gating:** Enforce `_hrm` read privilege BEFORE parsing request parameters. Determine standalone-vs-include security/error behavior strictly from `request.getAttribute(RequestDispatcher.INCLUDE_REQUEST_URI) != null` — NEVER client parameters; use the `inboxInline` and `inWindow` parameters strictly for UI layout flags (`data-inbox-inline`, `data-inbox-window`, and Print button mode).
2. **Audit & Post-Parse Viewed Tracking:** Mark the current provider's `HRMDocumentToProvider` row `viewed = 1` **ONLY AFTER** `parseReport(...)` succeeds (`hrmReport != null`); write `LogAction.addLog(user, LogConst.READ, LogConst.CON_HRM, String.valueOf(reportId), remoteAddr[, demographicNo])`.
3. **Patient Link Selection, Category Resolution & Non-Latest Version Notice:**
   - Select the active patient link via `HRMReportPatientLink.choose(demographicLinkList, request.getParameter("demographicNo"))`.
   - Resolve the display category from `document.getHrmCategoryId()` when explicitly assigned, otherwise resolve from Batch 3a's active report-subclass and facility-rule repositories (`HRMDocumentSubClass` / SQL table `HRMSubClass`) and `HRMCategoryDao` when configured (without mandating legacy magic fallback names or concatenation precedence).
   - Detect when the displayed report is not the most current version (e.g., newer child/sibling version exists) and expose a boolean flag so `displayHRMReport.jsp` displays a clear version warning banner.
4. **Access-Filtered Related/Child Lists, Version History & Versioned Binary Extensions:**
   - Filter related and child `HRMDocument` lists through `HRMReportAccess.listFilter(...)` so locked-out patients' related report IDs are never disclosed; render the current report's own ID non-clickable.
   - Delegate version history strictly to `HrmVersionService.history(loggedInInfo, document, hrmReport, <earlier-versions request parameter>, request.getLocale())`.
   - Parse versioned `<FileExtensionAndVersion>` tokens cleanly using `Locale.ROOT` (SpotBugs `IMPROPER_UNICODE` safe) so values such as `".pdf"`, `"pdf"`, `"PDF 1.4"`, `"PDF/A"`, `".jpg"`, `"JPEG"` map accurately to inline `<iframe>` PDF preview vs `<img>` image preview vs download-only attachment. Always use stored `document.getReportHash()` on `/hospitalReportManager/HRMDownloadFile`.
5. **Spec-Authorized Null-Safety Fixes (`#6928` `BUG-D10-05` & `#2842`):** Handle null `reportDate` on similar/child documents, null `HRMDocumentSubClass.getSubClassDateTime()`, missing `ObservationDateTime` entries in accompanying subclass lists, and null report class/subclass/author/text/description values without throwing `NullPointerException` or `IndexOutOfBoundsException`.

### 4. `/hospitalReportManager/Modify` Operations (`ISOLATION_READ_COMMITTED` + Lock-Scoped Authz Across ALL 11 Mutations)
1. **Verb, Privilege & Lock-Scoped Authorization (Eliminating CWE-367 TOCTOU):**
   - Reject non-POST with HTTP `405` + `Allow: POST` before privilege or DAO calls.
   - Require `_hrm` write privilege (`SecurityException("missing required sec object (_hrm)")`).
   - Execute **ALL 11 mutations** inside a `TransactionTemplate` configured with explicit `TransactionDefinition.ISOLATION_READ_COMMITTED` (MariaDB 11.8 `innodb_snapshot_isolation=ON` safety) after acquiring `HRMDocument locked = HRMDocumentDao.findForUpdate(reportId)`:
     - If `locked == null`: return HTTP `400` JSON (`success: false`) without mutating.
     - Verify `HRMReportAccess.mayReadReport(...)` **inside the lock** (for `removeProvider` and `deleteComment`, resolve `providerMappingId` / `commentId` to its owning `hrmDocumentId`, acquire `findForUpdate(hrmDocumentId)`, re-verify target-row ownership, and verify `HRMReportAccess.mayReadReport` under lock). Refusal returns HTTP `403` JSON (`success: false`); unexpected lookup error returns HTTP `500` JSON (`success: false`).
2. **`signOff` Strict Contract:**
   - Require strictly one `reportId` parameter and strictly one `signedOff` parameter whose trimmed integer value is `0` or `1` (else HTTP `400` JSON, zero routing service calls).
   - Inside `ISOLATION_READ_COMMITTED` + `findForUpdate(reportId)` (400 if missing, 403 if locked out), delegate to `HrmProviderRoutingService.setSignedOff(reportId, providerNo, signedOff, new Date())`, returning `{success, message, clearedCount}` (`clearedCount: 0` on error).
3. **`assignProvider` Existence & Provider Validation:**
   - Verify parseable `reportId` and non-blank `providerNo`; verify the target provider exists via injected `ProviderDao` (HTTP `400` if missing).
   - Inside `ISOLATION_READ_COMMITTED` + `findForUpdate(reportId)` (400 if doc missing, 403 if locked out), delegate to `HrmProviderRoutingService.assignProvider(reportId, providerNo)`.
4. **`removeProvider` Bulk JPQL Delete & Unclaimed Placeholder Invariant (Spec-Authorized Fix `#6928` `W2B-D10-06`):**
   - Resolve `providerMappingId` to its owning `hrmDocumentId`, acquire `findForUpdate(hrmDocumentId)` inside `ISOLATION_READ_COMMITTED`, verify `HRMReportAccess.mayReadReport` inside lock, and delete the target routing row via **bulk JPQL `DELETE`** (NEVER `entityManager.remove(...)` / `dao.remove(id)` while `HRMDocument`'s eager `matchedProviders` collection is managed in Hibernate 7!).
   - Re-query remaining rows for `hrmDocumentId` via DAO: if zero routing rows remain, insert an unclaimed placeholder `HRMDocumentToProvider` row (`providerNo = HrmProviderRoutingService.UNCLAIMED_PROVIDER_NO` [`"-1"`], `signedOff = 0`, `viewed = 0`) so the report never disappears from every inbox.
5. **`assignDemographic` & `removeDemographic` Atomicity:**
   - Both run inside `ISOLATION_READ_COMMITTED` + `findForUpdate(reportId)` with lock-scoped `HRMReportAccess.mayReadReport`.
   - `assignDemographic` validates `patientId > 0`, enforces `HRMReportAccess.mayReadPatient` (HTTP `403` on denial), verifies `DemographicDao.getDemographicById(patientId) != null` (HTTP `400`), deletes existing links via bulk `HRMDocumentToDemographicDao.deleteByHrmDocumentId(reportId)` with **NO swallowed exception**, merges the new `HRMDocumentToDemographic`, calls `MrpRoutingService.routeMatchedHrmToMrp(reportId, patientId, actorProviderNo)`, and reads the committed `providers` array (excluding `"-1"`) inside the same transaction. Returns `{success, message, mrpRouted, providers}`.
   - `removeDemographic` calls bulk `HRMDocumentToDemographicDao.deleteByHrmDocumentId(reportId)`, calls `MrpRoutingService.routeMatchedHrmToMrp(reportId, null, actorProviderNo)`, and captures the updated `providers` array (excluding `"-1"`) inside the same transaction. Returns `{success, message, providers}`.
6. **`makeActiveSubClass` Ownership Verification:**
   - Inside `ISOLATION_READ_COMMITTED` + `findForUpdate(reportId)` + lock-scoped authz, loads the subclass row by `subClassId` and verifies it exists AND belongs to `reportId` **BEFORE** deactivating all subclasses for `reportId`; after bulk deactivation, refreshes the target row, sets `active = true`, and merges.
7. **`makeIndependent` Group Detachment (Safe Against `0` & Self-Parent):**
   - Inside `ISOLATION_READ_COMMITTED` + `findForUpdate(reportId)` + lock-scoped authz:
     - If child (`parentReport != null && parentReport > 0 && !parentReport.equals(reportId)`), clears `parentReport = null`.
     - If root (`parentReport == null || parentReport <= 0` or self-parented `parentReport.equals(reportId)`): clears self-parent if set; if child reports exist (`getAllChildrenOf(reportId)`), detaches the root cleanly by promoting a remaining child to root (`parentReport = null`) and repointing the other children to that new root so remaining siblings stay grouped without dangling parent pointers.
8. **`setDescription` 255 Code-Point Limit:**
   - Validates Unicode code-point length `<= 255` (matching `HRMDocument` column capacity, NOT UTF-16 `.length()`) before DB mutation; on refusal returns `{"success":false,"message":"<localized dms.error.descriptionTooLong>"}`. Inside `ISOLATION_READ_COMMITTED` + `findForUpdate(reportId)` + lock-scoped authz, updates `locked.setDescription(...)` and merges (`success: false` if document missing).
9. **`addComment` Blank Rejection (Spec-Authorized Fix `#6928` `MED1-D10-07`):**
   - Rejects `null` or blank (`comment.isBlank()`) comment text with HTTP `400` and `{"success":false,"message":"<non-empty fixed message>"}` without writing to the database. Inside `ISOLATION_READ_COMMITTED` + `findForUpdate(reportId)` + lock-scoped authz, stores non-blank text raw (never pre-HTML-escaped).
10. **`deleteComment` Lock-Scoped Soft Delete:**
    - Resolves `commentId` to its owning `hrmDocumentId`, acquires `findForUpdate(hrmDocumentId)` inside `ISOLATION_READ_COMMITTED`, verifies `HRMReportAccess.mayReadReport` inside lock, and soft-deletes the comment (`deleted = true`).
11. **`updateCategory` Category Validation & Lock-Scoped Update:**
    - Inject `HRMCategoryDao` into the mutation service/action. Inside `ISOLATION_READ_COMMITTED` + `findForUpdate(reportId)` + lock-scoped authz, verify `categoryId` parses cleanly AND exists in `HRMCategoryDao` before updating `locked.setHrmCategoryId(...)` and merging; return `success: false` on unparseable ID, missing document, missing category, or persistence failure (never swallowing errors).
12. **Unknown `method`:** Returns HTTP `400` with `{"success":false,"message":"<non-empty fixed message>"}`.

---

## Security & Privacy

1. **Unforgeable Server-Side Include Gate:** `/hospitalReportManager/Display` MUST check `_hrm r` first and check `RequestDispatcher.INCLUDE_REQUEST_URI != null` — NEVER client parameters — when deciding between HTTP 403/404 refusal vs inline refusal rendering.
2. **Per-Patient Lockout Enforcement Everywhere:** `HRMReportAccess` is enforced on `ViewHRMDocList2Action`, `/hospitalReportManager/Display` (including `HRMReportAccess.listFilter` on related/child lists), and inside the `findForUpdate` transaction across ALL 11 `/hospitalReportManager/Modify` operations (including resolving `providerMappingId` and `commentId` to `hrmDocumentId`, and checking target patient readability on `assignDemographic`).
3. **CSRF & Verb Safety:** `/hospitalReportManager/Modify` rejects all non-POST verbs with HTTP `405` before authorization or DAO execution, and returns `application/json` directly (`NONE`) so HTML-decorating filters never inject scripts into JSON replies.
4. **CSP, XSS & Global-Scope Isolation:**
   - Both `displayHRMDocList.jsp` and `displayHRMReport.jsp` MUST have **0 raw JSP scriptlets**, declare `<html lang>` in standalone mode, and encode every dynamic value with `<carlos:encode>` / `${carlos:for*}`.
   - `displayHRMReport.jsp` MUST NEVER overwrite global `window.popupPatient`, `window.popupPatientTickler`, or `window.popupPage`, and MUST omit `<form>` in inline mode (`inboxInline == true`) to avoid nested forms.
   - `hrmActions.js` MUST NEVER write server text or response bodies via `innerHTML` or rebuild inline `javascript:` event attributes; all DOM updates MUST use `textContent`, `createTextNode`, `createElement`, and JS function listeners.
   - Binary PDFs render strictly via same-origin `<iframe>` (`object-src 'none'` compliant).
   - `EctDisplayHRM2Action` HTML-encodes `item.setTitle(...)` before inserting into eChart navbar HTML (`#7107`) while keeping `item.setLinkTitle(...)` raw/unencoded.
5. **PHI-Safe Errors & Audit:**
   - Never expose exception messages, stack traces, or report contents in JSON responses or error logs; record `LogAction` READ audit (`CON_HRM`) on every authorized display.

---

## Acceptance Criteria

1. **Clean Compilation & Zero Scriptlets:** Compiles cleanly on Java 25 (`mvn -o test-compile` and `mvn -o compile -Pjspc`), passes Checkstyle, SpotBugs (`IMPROPER_UNICODE` and `RV_ABSOLUTE_VALUE_OF_HASHCODE` clean), PMD, `check-jsp-directives.py`, `check-encoder-null-safety.sh`, and `JspOutputEncodingPolicyUnitTest`, with **0 raw scriptlets** in `displayHRMDocList.jsp` and `displayHRMReport.jsp`, zero `&amp;amp;` double-escaping in `displayHRMDocList.jsp`, and zero inline nested `<form>` in `displayHRMReport.jsp`.
2. **Black-Box Characterization & Spec-Authorized Fix Verification:** `Batch7CharacterizationTest` and updated `ViewHRMDocList2ActionUnitTest` pass 100%, verifying:
   - `EctDisplayHRM2Action` (no-arg constructor only) `_hrm r` gate, `encounter.Index.msgHRMDocuments` heading key, linear-time positive-integer CSV `earlierVersionsParameter` validation, HTML-encoded `title` vs raw `linkTitle`, no `; return false;` in autocomplete items, `& 0x7fffffff` hash, and null/bad date safety.
   - `ViewHRMDocList2Action` `_hrm r` gate, patient lockout refusal, and ViewModel population.
   - `/hospitalReportManager/Display` `_hrm r` before parsing, standalone 403/404 vs `INCLUDE_REQUEST_URI` inline refusal / empty `NONE`, `inboxInline` non-spoofability for authz, `viewed = 1` ONLY after `parseReport` succeeds, category resolution, non-latest version warning, `HRMReportAccess.listFilter` on related/child lists + non-clickable self entry, versioned `<FileExtensionAndVersion>` (`"PDF 1.4"`, `"PDF/A"`), and `LogAction` READ audit.
   - `/hospitalReportManager/Modify` POST-only 405, `_hrm w` check, `ISOLATION_READ_COMMITTED` + `findForUpdate` + lock-scoped authz across ALL 11 mutations, 400 on unknown method, `"Success"` message on successful mutations, `signOff` strict single-ID & `{0,1}` validation + `clearedCount`, `assignProvider` doc & `ProviderDao` existence checks, `removeProvider` bulk JPQL delete + `"-1"` placeholder preservation (`W2B-D10-06`) verified with a **real JPA/H2 integration test** alongside eager `matchedProviders`, `assignDemographic`/`removeDemographic` JSON + MRP routing + no swallowed delete catch, `makeActiveSubClass` ownership check before deactivation, `makeIndependent` safe against `0`/self-parent, `setDescription` 255 code-point cap, `addComment` blank rejection (`MED1-D10-07`), and `updateCategory` `HRMCategoryDao` + missing-doc refusal.
   - Clean-room `hrmActions.js` unit/contract tests covering all 15 exported handlers, `BroadcastChannel` + direct fallback (no double-fetch, legacy `refreshCategoryList`, COOP-safe `data-inbox-window` close, framed `.document-card.card` hide, inline `#hrmdoc_<id>` hide), `parsererror` 2xx reconciliation warning, UTF-8 code-point limit + monotonic attempt counter, failure-preserving `removeDemoFromHrm` and `makeIndependent`, safe `textContent` rendering in `updateHrmProviderAssignments`, and `updateCategory` label-only update without disabling patient buttons.
3. **Browser & Node Contract Gates:** All Batch 7 black-box Playwright and unit tests (`hrm-report-actions.test.js`, `hrm-viewer-relinked-patient`, `hrm-tickler`, `hrm-report-print-download`, `hrm-version-history`, `hrm-window`, `detached-delete-hrm`, `gap-records-hrm-report-actions`, `inbox-hrm-file-forward`) plus Role B's rendered-JSP `#7000` relink/unlink and `initProviderAutocomplete` tests pass cleanly after Phase C wiring.
