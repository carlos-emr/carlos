# Track 1 Batch 7 Specification: HRM Actions, ViewModels & Report JSPs

- **Status:** Role A Clean-Room v2 Specification (Frozen for Role B Implementation)
- **Target Branch:** `release/2026.08`
- **Architecture Standard:** CARLOS MVC + Java 25 (`<release>25</release>`) + Struts 7 + Spring 7 + Hibernate 7 + Tomcat 11 (`docs/architecture/mvc.md`, `docs/architecture/layer-names.md`, `docs/architecture/library-conventions.md`, `docs/JSP-REFACTORING-GUIDE.md`)

---

## Scope & Purpose

This specification defines the complete external contracts, observable behaviors, Spec-Authorized Behavioral Fixes, security invariants, DOM/JavaScript interfaces, and acceptance criteria for **Track 1 Batch 7**:

1. **Encounter Navbar HRM Module (`EctDisplayHRM2Action` — Tier B preserved class):** Clean-room implementation behind its existing Struts action `encounter/displayHRM` and public static helper `earlierVersionsParameter(Object)`.
2. **HRM Report Viewer Endpoint (`hospitalReportManager/Display`):** Fresh CARLOS MVC `*2Action`, immutable request/ViewModel Java 25 `record`s (containing ONLY active parameters — omitting all 5 dead legacy criteria fields), and `@Service` assembler replacing the legacy display action and criteria object. *(Note: `oscarMDS/Page.jsp` already routes inline inbox HRM previews directly to `/hospitalReportManager/Display` from Batch 6b, so Batch 7 does NOT modify `Page.jsp`.)*
3. **HRM Report Mutation Endpoint (`hospitalReportManager/Modify`):** Fresh CARLOS MVC POST-only JSON `*2Action` and supporting `@Service` collaborator(s) implementing all 11 inline report-viewer mutations under `ISOLATION_READ_COMMITTED` + `findForUpdate` lock-scoped authorization, bulk JPQL provider removal, and Spec-Authorized Behavioral Fixes (`#6928` `W2B-D10-06` and `MED1-D10-07`).
4. **Per-Patient HRM Document List (`ViewHRMDocList2Action` + scriptlet-free `displayHRMDocList.jsp`):** Extending the existing non-target gate `ViewHRMDocList2Action` in Phase B to assemble an immutable ViewModel so `/WEB-INF/jsp/hospitalReportManager/displayHRMDocList.jsp` renders with zero raw scriptlets.
5. **Scriptlet-Free HRM Report Viewer (`/WEB-INF/jsp/hospitalReportManager/displayHRMReport.jsp`):** 100% scriptlet-free viewer preserving all multi-card DOM IDs and contracts expected by untouched `hospitalReportManager/hrmActions.js`, `js/carlosAutocomplete.js`, `js/demographicProviderAutocomplete.js`, `share/javascript/Oscar.js`, same-origin `<iframe>` PDF display, HRM-namespaced popups (never clobbering `showDocument.js` globals), version history links, and null-safe date/subclass rendering (`#6928` `BUG-D10-05` & `#2842`).
6. **Batch 3a Fresh Subclass Repository Integration:** All Batch 7 components MUST exclusively inject and use Batch 3a's fresh report-subclass and facility-rule repositories (backing existing MariaDB tables `HRMDocumentSubClass` and SQL table `HRMSubClass`).

All new Java classes MUST use fresh CARLOS MVC names (`*2Action`, `*Service`, `*ViewModelAssembler`, `*ViewModel`, `*Request`, etc.) per `docs/architecture/layer-names.md`. Both new Struts 7 `*2Action` classes (`hospitalReportManager/Display` and `hospitalReportManager/Modify`) MUST provide an `@Autowired` multi-argument DI constructor (so Spring 7.0.11 + Struts 7.5.1 unambiguously uses constructor DI) **AND** a public no-argument fallback constructor (resolving Spring-managed collaborators lazily via `SpringUtils.getBean(...)` for standalone/harness instantiation).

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
- Public constructors & methods:
  - `public EctDisplayHRM2Action()`
  - `public EctDisplayHRM2Action(SecurityInfoManager securityInfoManager, OscarLogDao oscarLogDao)`
  - `public boolean getInfo(EctSessionBean bean, HttpServletRequest request, NavBarDisplayDAO Dao)`
  - `public String getCmd()` (returns `"HRM"`)
  - `public static String earlierVersionsParameter(Object earlierVersions)`: when `earlierVersions` is a `String` matching `\d++(?:,\d++)*+` (possessive quantifiers preventing ReDoS backtracking), returns `"&duplicateLabIds=" + ids`; otherwise returns `""`.

### 3. `/hospitalReportManager/Display` Active Parameters & Standalone vs `INCLUDE` Contract

- **Active request parameters accepted ONLY:** `id`, `segmentID` / `segmentId`, `demographicNo`, `duplicateLabIds`, `inboxInline`, `inWindow`. *(Do NOT carry dead unused criteria fields for provider/search/status/demoName/listView on the request record or ViewModel.)*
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
  - `message` (non-empty `String`: fixed status/error string, or localized `dms.error.descriptionTooLong` when description exceeds 255 code points)
  - `clearedCount` (int, included on `signOff` responses)
  - `mrpRouted` (boolean, included on `assignDemographic` responses; `true` ONLY when committed & routed)
  - `providers` (JSON array of `{id, name, signedOff, signedOffTimestamp}`, included on successful `assignDemographic` and `removeDemographic` responses, strictly excluding unclaimed `"-1"` rows)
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

### 5. `displayHRMDocList.jsp` & `displayHRMReport.jsp` DOM Contracts

- **`displayHRMDocList.jsp` (scriptlet-free, rendered via `ViewHRMDocList2Action`):**
  - Standalone HTML root declares `<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">`.
  - Renders `#tblHRM` (`DataTables` initialized with `"order": []` and localized i18n JSON), 7 columns (`reportType`, `description`, `reportStatus`, `Report Date`, `timeReceived`, `Category`, `Class/Subclass/Accompanying Subclass`), report links opening `/hospitalReportManager/Display?id=<id>&demographicNo=<demographicNo>&duplicateLabIds=<duplicateLabIds>` in a `700x900` popup window (keeping `/hospitalReportManager/Display?id=<id>&` in the link's `onclick`), and a 7-cell empty row with `eform.showmyform.msgNoData` when no reports exist.
- **`displayHRMReport.jsp` (scriptlet-free, multi-card safe for inline `oscarMDS/Page.jsp` inclusion & untouched `hospitalReportManager/hrmActions.js`):**
  - **Standalone Mode (`not inboxInline`):** Declares `<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">` and loads **`share/javascript/Oscar.js`** (providing `popup2`), **`js/demographicProviderAutocomplete.js`** (providing `resultFormatter3`), and **`js/carlosAutocomplete.js`** (providing `initProviderAutocomplete`) in addition to jQuery, jQuery UI, and `hospitalReportManager/hrmActions.js`.
  - **Root card:** `<div id="hrmdoc_<id>" data-inbox-inline="<true|false>" data-inbox-window="<true|false>">`
  - **Global `contextpath` & HRM-Namespaced Popup Helpers (NO Global Clobbering!):**
    - Sets `contextpath` to the JS-encoded servlet context path.
    - MUST NEVER define or overwrite `window.popupPatient`, `window.popupPatientTickler`, or `window.popupPage` (which would clobber `documentManager/showDocument.js` in Reader Mode and open the wrong patient on numeric Document/HRM ID collisions!).
    - Uses HRM-namespaced popup helper(s) uniformly across standalone and inline modes (calling `popup2(...)`).
  - **Top Action Bar `#buttonBox` (Live `#demofind<id>hrm` Lookup & Exact 5 Tier A Routes):**
    - Renders `#msgBtn_<id>`, `#mainTickler_<id>`, `#mainEchart_<id>`, `#mainMaster_<id>`, `#mainApptHistory_<id>`.
    - All five buttons MUST be `disabled` when no patient is linked.
    - On click (keeping every `onclick` attribute on a single unbroken line), the HRM-namespaced helper MUST read the **live** linked demographic ID from `#demofind<id>hrm` first: if `#demofind<id>hrm` exists in the DOM and its trimmed value is blank, `"-1"`, or `"null"` (e.g., after an in-place unlink — issue `#7000`), return `false` and open NOTHING (do NOT fall back to the stale server-rendered patient ID!). Fall back to the rendered patient ID ONLY when `#demofind<id>hrm` is absent from the DOM.
    - Exact 5 target routes opened via `popup2(...)`:
      1. `#msgBtn_<id>` → `<ctx>/messenger/SendDemoMessage?demographic_no=<demoNo>`
      2. `#mainTickler_<id>` → `<ctx>/tickler/ForwardDemographicTickler?docType=HRM&docId=<id>&demographic_no=<demoNo>`
      3. `#mainEchart_<id>` → `<ctx>/encounter/IncomingEncounter?updateParent=false&reason=<URI-encoded oscarMDS.segmentDisplay.labResults>&curDate=<yyyy-MM-dd>&appointmentNo=&appointmentDate=&startTime=&status=&demographicNo=<demoNo>`
      4. `#mainMaster_<id>` → `<ctx>/demographic/DemographicEdit?demographic_no=<demoNo>`
      5. `#mainApptHistory_<id>` → `<ctx>/demographic/DemographicApptHistory?orderby=appttime&dboperation=appt_history&limit1=0&limit2=25&demographic_no=<demoNo>`
  - **Report Content `#hrmReportContent`:**
    - `#hrmHeader`, `#hrmNotice` (including a visible "not the most current version" warning banner when viewing a child/non-latest version of a report), `#similarNotice<id>` + `#similarstatus<id>` (when related visible reports > 1: renders the current report's own ID as **non-clickable `[id]`** and sibling reports as links to `/hospitalReportManager/Display?id=<relId>`), binary preview (image `<img>` for `.gif`/`.jpg`/`.jpeg`/`.png`, **same-origin `<iframe>` with `&disposition=inline` for PDF — never `<object>`/`<embed>`**, download link using stored `document.getReportHash()`), or HTML-encoded text content with `\n` rendered as `<br />`.
  - **Info Sidebar `#infoBox`:**
    - Report Date, Demographic Info, Report Class, Subclass / Accompanying Subclass (`#subclassstatus<id>`), Source Author(s).
    - **Linked Demographic:** `#demostatus<id>`, hidden `#demofind<id>hrm`, **`#activeOnly<id>hrm` with `onclick="setupHrmDemoAutoCompletion('<jsAttrId>')"`** (re-binding autocomplete when toggled so inactive patients become searchable), `#autocompletedemo<id>hrm`.
    - **Assigned Providers:** `#provstatus<id>`, `#assignedProviders<id>`, unmatched providers, `#providerList<id>hrm`, `#provfind<id>hrm`, **`#autocompleteprov<id>hrm` initialized via `initProviderAutocomplete("#autocompleteprov" + id + "hrm", contextpath, ...)`** invoking `addProvToHrm(id, providerNo)` on selection (plain-text dropdown rendering via `/provider/SearchProvider`), `#autocomplete_choicesprov<id>hrm`.
    - **Categorization:** `#chooseCategory_<id>`, **`#selectedCategory_<id>` with `onchange="updateCategory('<jsAttrId>')"`**, `#showCategory_<id>`, `#hrmCategory_<id>`, and **`#categorystatus<id>` OUTSIDE both `#chooseCategory_<id>` and `#showCategory_<id>`**.
    - **Print & Sign-Off:** Print form (`/hospitalReportManager/PrintHRMReport`: button calling `printHrm('<id>')` when `inboxInline=true`, submit button otherwise), `#save<id>hrm`, `#signoff<id>` (`"Revoke Sign-Off"` vs `"Sign-Off"`), `#signoffstatus<id>`.
  - **Boxes:**
    - `#duplicateAndSimilarBox`.
    - **`#descriptionBox`:** `<label for="descriptionField_<id>_hrm">`, `<input type="text" id="descriptionField_<id>_hrm" size="100" data-max-code-points="255" data-too-long-message="<localized dms.error.descriptionTooLong>" value="..."/>` with **NO `maxlength` attribute**, and `#descriptionstatus<id>`.
    - **`#commentBox`:** displays **`Displaying <N> comment(s)`** header (e.g., `Displaying 0 comments`, `Displaying 1 comment`, `Displaying 2 comments`), `#commentField_<id>_hrm`, `#commentstatus<id>`, and `.documentComment` list where each comment's delete link renders the visible label **`(Delete this comment)`** invoking `deleteComment(commentId, reportId)`.
    - `#metadataBox`.
    - **`#duplicatesMessage`:** version history table carrying `demographicNo` param when linked; every version link opens via **`window.open(this.href, null); return false;`** (no dependency on global `popupPage`); renders `<div role="alert"><fmt:message key="hrm.version.unavailable"/></div>` when `versionHistory.incomplete()` is true.

---

## Behavioral Requirements

### 1. `EctDisplayHRM2Action` (eChart HRM Navbar)
1. If the user lacks `_hrm` read privilege, return `true` immediately without populating navbar items.
2. Resolve the navbar section heading via message key **`encounter.Index.msgHRMDocuments`** (present in all 5 `oscarResources_*.properties` bundles).
3. Query `HRMUtil.listHRMDocuments(loggedInInfo, "report_date", false, bean.demographicNo, true)`.
4. For each report:
   - Append `&demographicNo=<bean.demographicNo>` when `bean.demographicNo` matches `\d+`.
   - Append `earlierVersionsParameter(hrmDocument.get("duplicateLabIds"))` (`&duplicateLabIds=...`) so historical HRM versions are never stranded when opened from the eChart (`#6928` `W3B-D10-02`).
   - Truncate display name (`MAX_LEN_TITLE`/`CROP_LEN_TITLE`/`ELLIPSES`) and autocomplete key (`MAX_LEN_KEY`/`CROP_LEN_KEY`/`ELLIPSES`).
   - Set `item.setLinkTitle(...)` to the **unencoded** raw display name (preventing double HTML encoding), while HTML-encoding `item.setTitle(...)` via `SafeEncode.forHtmlContent(...)` before wrapping with unread `*` markers when `!oscarLogDao.hasRead(providerNo, "hrm", hrmDocumentId)`.
   - Parse `report_date` (`yyyy-MM-dd`) defensively; on null or `ParseException`, display `"Error"` as the formatted date and set `date = null`.
   - Build popup URL targeting `/hospitalReportManager/Display?id=<id>&segmentID=<id>` plus optional demographic and earlier-version query parameters, using **`hashCode() & 0x7fffffff`** (avoiding `Math.abs(hashCode())` SpotBugs `RV_ABSOLUTE_VALUE_OF_HASHCODE`) if a non-negative popup hash is constructed.
   - When calling `addAutoCompleteItem(...)`, pass the popup invocation **WITHOUT trailing `; return false;`** (so `eval`-based autocomplete invocation succeeds cleanly).
5. Sort items ascending by date (`NavBarDisplayDAO.DATESORT_ASC`) and return `true`.

### 2. `ViewHRMDocList2Action` & `displayHRMDocList.jsp`
1. Enforce `_hrm` read (`SecurityException("missing required sec object (_hrm r)")`) and, when `demographic_no` parses to a positive integer via `HRMReportAccess.number(...)`, enforce `HRMReportAccess.mayReadPatient(...)` (throwing `HRMReportAccess.denied()` on refusal).
2. Read optional `orderBy` (default `"report_date"`) and `orderAsc` (default `"false"`), call `HRMUtil.listHRMDocuments(loggedInInfo, orderBy, asc, demographicNo, true)` (null-safe when `demographic_no` is absent/non-positive or DAO returns empty), and publish an immutable ViewModel request attribute so `displayHRMDocList.jsp` contains zero scriptlets.
3. Preserve all existing `ViewHRMDocList2ActionUnitTest` expectations and update it in Phase B for ViewModel assembly.

### 3. `/hospitalReportManager/Display` & `displayHRMReport.jsp`
1. **Privilege Check First & Unforgeable Include Gating:** Enforce `_hrm` read privilege BEFORE parsing request parameters. Use `request.getAttribute(RequestDispatcher.INCLUDE_REQUEST_URI) != null` exclusively for standalone-vs-include security/error behavior; use `"true".equals(request.getParameter("inboxInline"))` strictly for UI layout (`data-inbox-inline` and Print button mode) and `"true".equals(request.getParameter("inWindow"))` for `data-inbox-window`.
2. **Audit & Post-Parse Viewed Tracking:** Mark the current provider's `HRMDocumentToProvider` row `viewed = 1` **ONLY AFTER** `parseReport(...)` succeeds (`hrmReport != null`), never before parsing; write `LogAction.addLog(user, LogConst.READ, LogConst.CON_HRM, String.valueOf(reportId), remoteAddr[, demographicNo])`.
3. **Patient Link Selection, Category Fallback & Child Warning:**
   - Select the active patient link via `HRMReportPatientLink.choose(demographicLinkList, request.getParameter("demographicNo"))`.
   - Resolve category in exact precedence order:
     (a) `document.getHrmCategoryId()` if non-null;
     (b) active `HRMDocumentSubClass` lookup via `hrmCategoryDao.findBySubClassNameMnemonic(sendingFacilityId, subClass + ':' + mnemonic)`, falling back to Batch 3a's fresh SQL table `HRMSubClass` rule repository (supporting wildcard/null facility);
     (c) seeded `"DEFAULT"` category fallback (`hrmCategoryDao.findBySubClassNameMnemonic("DEFAULT")` / null-facility match).
   - Detect when the displayed report is an older/child version (e.g., `parentReport != null && parentReport > 0` or newer sibling exists) and expose a flag so `displayHRMReport.jsp` renders a visible "not most current version" notice.
4. **Access-Filtered Related/Child Lists, Version History & Versioned Binary Extensions:**
   - Filter related and child `HRMDocument` lists through **`HRMReportAccess.listFilter(...)`** before exposing them in the ViewModel so locked-out patients' related report IDs are never disclosed; mark the current report's own entry non-clickable (`[id]`).
   - Delegate version history strictly to `HrmVersionService.history(loggedInInfo, document, hrmReport, request.getParameter("duplicateLabIds"), request.getLocale())`.
   - Parse versioned `<FileExtensionAndVersion>` tokens cleanly using `Locale.ROOT` (SpotBugs `IMPROPER_UNICODE` safe): extract the base extension/type so values like `".pdf"`, `"pdf"`, `"PDF 1.4"`, `"PDF/A"`, `".jpg"`, `"JPEG"` resolve accurately to inline `<iframe>` PDF preview vs `<img>` image preview vs download-only attachment. Always use stored `document.getReportHash()` on `/hospitalReportManager/HRMDownloadFile`.
5. **Spec-Authorized Null-Safety Fixes (`#6928` `BUG-D10-05` & `#2842`):** Handle null `reportDate` on similar/child documents, null `subClassDateTime`, missing `ObservationDateTime` entries in accompanying subclass lists, and null report class/subclass/author/text/description values without throwing `NullPointerException` or `IndexOutOfBoundsException`.

### 4. `/hospitalReportManager/Modify` Operations (`ISOLATION_READ_COMMITTED` + Lock-Scoped Authz Across ALL 11 Mutations)
1. **Verb, Privilege & Lock-Scoped Authorization (Eliminating CWE-367 TOCTOU):**
   - Reject non-POST with HTTP `405` + `Allow: POST` before privilege or DAO calls.
   - Require `_hrm` write privilege (`SecurityException("missing required sec object (_hrm)")`).
   - Configure the mutation service's `TransactionTemplate` with explicit **`TransactionDefinition.ISOLATION_READ_COMMITTED`** (MariaDB 11.8 `innodb_snapshot_isolation=ON` safety).
   - Execute **ALL 11 mutations** inside that `ISOLATION_READ_COMMITTED` transaction after acquiring `HRMDocument locked = hrmDocumentDao.findForUpdate(reportId)`:
     - If `locked == null`: return HTTP `400` JSON (`success: false`) without mutating.
     - Verify `HRMReportAccess.mayReadReport(...)` **inside the lock** (for `removeProvider` and `deleteComment`, resolve `providerMappingId` / `commentId` to its owning `hrmDocumentId`, acquire `findForUpdate(hrmDocumentId)`, re-verify target-row ownership, and verify `HRMReportAccess.mayReadReport` under lock). Refusal returns HTTP `403` JSON (`success: false`); unexpected lookup error returns HTTP `500` JSON (`success: false`).
2. **`signOff` Strict Contract:**
   - Require strictly one `reportId` parameter and strictly one `signedOff` parameter whose trimmed integer value is `0` or `1` (else HTTP `400` JSON, zero routing service calls).
   - Inside `ISOLATION_READ_COMMITTED` + `findForUpdate(reportId)` (400 if missing, 403 if locked out), delegate to `HrmProviderRoutingService.setSignedOff(reportId, providerNo, signedOff, new Date())`, returning `{success, message, clearedCount}` (`clearedCount: 0` on error).
3. **`assignProvider` Existence & Provider Validation:**
   - Verify parseable `reportId` and non-blank `providerNo`; verify the target provider exists via injected **`ProviderDao`** (HTTP `400` if missing).
   - Inside `ISOLATION_READ_COMMITTED` + `findForUpdate(reportId)` (400 if doc missing, 403 if locked out), delegate to `HrmProviderRoutingService.assignProvider(reportId, providerNo)`.
4. **`removeProvider` Bulk JPQL Delete & Unclaimed Placeholder Invariant (Spec-Authorized Fix `#6928` `W2B-D10-06`):**
   - Look up the routing row by `providerMappingId`; resolve its owning `hrmDocumentId`, lock `findForUpdate(hrmDocumentId)` inside `ISOLATION_READ_COMMITTED`, verify `HRMReportAccess.mayReadReport` inside lock, and delete the target routing row using **bulk JPQL `DELETE`** (NEVER `entityManager.remove(...)` or `dao.remove(id)` while `HRMDocument.matchedProviders` eager collection is managed in Hibernate 7!).
   - Re-query remaining rows for `hrmDocumentId` via DAO (do NOT read the stale in-memory `locked.getMatchedProviders()` collection): if **zero** routing rows remain, insert an unclaimed placeholder `HRMDocumentToProvider` row (`providerNo = HrmProviderRoutingService.UNCLAIMED_PROVIDER_NO` [`"-1"`], `signedOff = 0`, `viewed = 0`) so the report never disappears from every inbox.
5. **`assignDemographic` & `removeDemographic` Atomicity:**
   - Both run inside `ISOLATION_READ_COMMITTED` + `findForUpdate(reportId)` with lock-scoped `HRMReportAccess.mayReadReport`.
   - `assignDemographic` validates `patientId > 0`, enforces `HRMReportAccess.mayReadPatient` (HTTP `403` on denial), verifies `demographicDao.getDemographicById(patientId) != null` (HTTP `400`), deletes existing links via bulk `hrmDocumentToDemographicDao.deleteByHrmDocumentId(reportId)` with **NO swallowed exception**, merges the new `HRMDocumentToDemographic`, calls `mrpRoutingService.routeMatchedHrmToMrp(reportId, patientId, actorProviderNo)`, and reads the committed `providers` array (excluding `"-1"`) inside the same transaction. Returns `{success, message, mrpRouted, providers}`.
   - `removeDemographic` calls bulk `deleteByHrmDocumentId(reportId)`, calls `mrpRoutingService.routeMatchedHrmToMrp(reportId, null, actorProviderNo)`, and captures the updated `providers` array (excluding `"-1"`) inside the same transaction. Returns `{success, message, providers}`.
6. **`makeActiveSubClass` Ownership Verification:**
   - Inside `ISOLATION_READ_COMMITTED` + `findForUpdate(reportId)` + lock-scoped authz, loads the subclass row by `subClassId` and verifies it exists AND belongs to `reportId` **BEFORE** deactivating all subclasses for `reportId`; after bulk deactivation, refreshes the target row, sets `active = true`, and merges.
7. **`makeIndependent` Group Promotion (Safe Against `0` & Self-Parent):**
   - Inside `ISOLATION_READ_COMMITTED` + `findForUpdate(reportId)` + lock-scoped authz:
     - If child (`parentReport != null && parentReport > 0 && !parentReport.equals(reportId)`), sets `parentReport = null`.
     - If root (`parentReport == null || parentReport <= 0` or self-parented `parentReport.equals(reportId)`): clear self-parent if set; if child reports exist (`getAllChildrenOf(reportId)`), promote the earliest child (`parentReport = null`) and repoint all remaining children to that promoted child's ID.
8. **`setDescription` 255 Code-Point Limit:**
   - Validates `HRMDocument.descriptionFits(description)` (Unicode code points, not UTF-16 length) before DB mutation; on refusal returns `{"success":false,"message":"<localized dms.error.descriptionTooLong>"}`. Inside `ISOLATION_READ_COMMITTED` + `findForUpdate(reportId)` + lock-scoped authz, updates `locked.setDescription(...)` and merges (returning `success: false` if document missing).
9. **`addComment` Blank Rejection (Spec-Authorized Fix `#6928` `MED1-D10-07`):**
   - Rejects `null` or blank (`comment.isBlank()`) comment text with HTTP `400` and `{"success":false,"message":"<non-empty fixed message>"}` without writing to the database. Inside `ISOLATION_READ_COMMITTED` + `findForUpdate(reportId)` + lock-scoped authz, stores non-blank text raw (never pre-HTML-escaped).
10. **`deleteComment` Lock-Scoped Soft Delete:**
    - Resolves `commentId` to its owning `hrmDocumentId`, acquires `findForUpdate(hrmDocumentId)` inside `ISOLATION_READ_COMMITTED`, verifies `HRMReportAccess.mayReadReport` inside lock, and soft-deletes the comment (`deleted = true`).
11. **`updateCategory` Category Validation & Lock-Scoped Update:**
    - Inject **`HRMCategoryDao`** into the mutation service/action. Inside `ISOLATION_READ_COMMITTED` + `findForUpdate(reportId)` + lock-scoped authz, verify `categoryId` parses cleanly AND exists in `HRMCategoryDao` before updating `locked.setHrmCategoryId(...)` and merging; return `success: false` on unparseable ID, missing document, missing category, or persistence failure (never swallowing errors).
12. **Unknown `method`:** Returns HTTP `400` with `{"success":false,"message":"<non-empty fixed message>"}`.

---

## Security & Privacy

1. **Unforgeable Server-Side Include Gate:** `/hospitalReportManager/Display` MUST check `_hrm r` first and check `RequestDispatcher.INCLUDE_REQUEST_URI != null` — NEVER client parameters — when deciding between HTTP 403/404 refusal vs inline refusal rendering.
2. **Per-Patient Lockout Enforcement Everywhere:** `HRMReportAccess` is enforced on `ViewHRMDocList2Action`, `/hospitalReportManager/Display` (including `HRMReportAccess.listFilter` on related/child lists), and inside the `findForUpdate` transaction across ALL 11 `/hospitalReportManager/Modify` operations (including resolving `providerMappingId` and `commentId` to `hrmDocumentId`, and checking target patient readability on `assignDemographic`).
3. **CSRF & Verb Safety:** `/hospitalReportManager/Modify` rejects all non-POST verbs with HTTP `405` before authorization or DAO execution, and returns `application/json` directly (`NONE`) so HTML-decorating filters never inject scripts into JSON replies.
4. **CSP, XSS & Global-Scope Isolation:**
   - Both `displayHRMDocList.jsp` and `displayHRMReport.jsp` MUST have **0 raw JSP scriptlets**, declare `<html lang>` in standalone mode, and encode every dynamic value with `<carlos:encode>` / `${carlos:for*}`.
   - `displayHRMReport.jsp` MUST NEVER overwrite global `window.popupPatient`, `window.popupPatientTickler`, or `window.popupPage`.
   - Binary PDFs render strictly via same-origin `<iframe>` (`object-src 'none'` compliant).
   - `EctDisplayHRM2Action` HTML-encodes `item.setTitle(...)` before inserting into eChart navbar HTML (`#7107`) while keeping `item.setLinkTitle(...)` raw/unencoded.
5. **PHI-Safe Errors & Audit:**
   - Never expose exception messages, stack traces, or report contents in JSON responses or error logs; record `LogAction` READ audit (`CON_HRM`) on every authorized display.

---

## Acceptance Criteria

1. **Clean Compilation & Zero Scriptlets:** Compiles cleanly on Java 25 (`mvn -o test-compile` and `mvn -o compile -Pjspc`), passes Checkstyle, SpotBugs (`IMPROPER_UNICODE` and `RV_ABSOLUTE_VALUE_OF_HASHCODE` clean), PMD, `check-jsp-directives.py`, `check-encoder-null-safety.sh`, and `JspOutputEncodingPolicyUnitTest`, with **0 raw scriptlets** in `displayHRMDocList.jsp` and `displayHRMReport.jsp`.
2. **Black-Box Characterization & Spec-Authorized Fix Verification:** `Batch7CharacterizationTest` and updated `ViewHRMDocList2ActionUnitTest` pass 100%, verifying:
   - `EctDisplayHRM2Action` `_hrm r` gate, `encounter.Index.msgHRMDocuments` heading key, `&duplicateLabIds=...` formatting/ReDoS safety, HTML-encoded `title` vs raw `linkTitle`, unread `*` marker, no `; return false;` in autocomplete items, `& 0x7fffffff` hash, and null/bad date handling.
   - `ViewHRMDocList2Action` `_hrm r` gate, patient lockout refusal, and ViewModel population.
   - `/hospitalReportManager/Display` `_hrm r` before parsing, standalone 403/404 vs `INCLUDE_REQUEST_URI` inline refusal / empty `NONE`, `inboxInline` non-spoofability for authz, `viewed = 1` ONLY after `parseReport` succeeds, seeded `DEFAULT` category fallback, child-report warning, `HRMReportAccess.listFilter` on related/child lists + non-clickable self `[id]`, versioned `<FileExtensionAndVersion>` (`"PDF 1.4"`, `"PDF/A"`), and `LogAction` READ audit.
   - `/hospitalReportManager/Modify` POST-only 405, `_hrm w` check, `ISOLATION_READ_COMMITTED` + `findForUpdate` + lock-scoped authz across ALL 11 mutations, 400 on unknown method, `signOff` strict single-ID (rejecting multiple `reportId`s) & `{0,1}` validation + `clearedCount`, `assignProvider` doc & `ProviderDao` existence checks, `removeProvider` bulk JPQL delete + `"-1"` placeholder preservation (`W2B-D10-06`) verified with a **real JPA/H2 integration test** alongside eager `matchedProviders`, `assignDemographic`/`removeDemographic` JSON + MRP routing + no swallowed delete catch, `makeActiveSubClass` ownership check before deactivation, `makeIndependent` parent/child promotion safe against `0`/self-parent, `setDescription` 255 code-point cap, `addComment` blank rejection (`MED1-D10-07`), and `updateCategory` `HRMCategoryDao` + missing-doc refusal.
3. **Browser & Node Contract Gates:** All Batch 7 black-box Playwright and unit tests (`hrm-report-actions.test.js`, `hrm-viewer-relinked-patient`, `hrm-tickler`, `hrm-report-print-download`, `hrm-version-history`, `hrm-window`, `detached-delete-hrm`, `gap-records-hrm-report-actions`, `inbox-hrm-file-forward`) plus Role B's rendered-JSP `#7000` relink/unlink tests pass cleanly after Phase C wiring.
