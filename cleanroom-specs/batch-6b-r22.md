# Clean-Room Delta Specification — Track 1 Batch 6b (`r2.2`): `DmsInboxManage2Action`, Inbox ViewModels, `Index.jsp`, `Page.jsp` & `oscarMDSIndex.js`

- **Track / Batch:** Track 1, Batch `6b` (`r2.2` Surgical Delta — PR 3)
- **Target Branch Baseline:** CARLOS EMR `release/2026.08` (Java 25, Struts 7, Spring 7, JSTL / CARLOS OWASP Taglib, jQuery 3.7.1)
- **License for All Clean-Room Outputs:** `GPL-2.0-or-later`
- **Delta Scope:** Re-implements ONLY the full excised bodies of `DmsInboxManage2Action.prepareForIndexPage()` and `prepareForContentPage()`, the immutable ViewModels & assembler (`InboxIndexViewModel`, `InboxPageViewModel`, `InboxViewModelAssembler`), the two scriptlet-free inbox JSPs (`Index.jsp`, `Page.jsp`), the three excised slots in `oscarMDSIndex.js`, and their clean unit/JS tests (`DmsInboxManageViewModelCleanRoomUnitTest.java`, `src/test/javascript/oscar-mds-index-cleanroom.test.js`). Batch 6b `r2.1` `CategoryData`, `PatientInfo`, `InboxPageRowViewModel`, `CategoryDataAndPatientInfoCleanRoomUnitTest`, and `CategoryDataNullHinCountUnitTest` remain untouched.

---

## Scope & Purpose

This delta specification defines the complete behavioral contracts for the hardened full-method excisions on `DmsInboxManage2Action`, the cleaned ViewModels and inbox JSP shell/fragment pages (stripping dead legacy code/constants/IDs and using fresh semantic CARLOS identifiers for all non-contract internal DOM elements), and the minimal six global helpers required by untouched `oscarMDSIndex.js` and `showDocument.js` callers.

---

## External Contracts

### 1. Struts 7 Action (`DmsInboxManage2Action`)

- **File:** `src/main/java/io/github/carlos_emr/carlos/documentManager/actions/DmsInboxManage2Action.java`
- **Excised Methods Re-Implemented:**
  1. `public String prepareForIndexPage()` (full body after `redirectUnauthenticated(session)` guard) → returns `"dms_index"` (`/WEB-INF/jsp/oscarMDS/Index.jsp`), `"error"` on invalid date (`HTTP 400`) or query failure (`HTTP 500`), or `NONE` when unauthenticated.
  2. `public String prepareForContentPage()` (full body after `redirectUnauthenticated(session)` and `LoggedInInfo` lookup up to `Collections.sort(labdocs);`, plus publishing the immutable Page ViewModel before returning `"dms_page"`).
- **Preserved Downstream Request Attributes:**
  - Index path: `patientFirstName`, `patientLastName`, `patientHealthNumber`, `providerNo`, the target search-provider attribute matching `InboxhubQuery.getSearchProviderNo()` / untouched `DmsInboxManage2Action`, `ackStatus`, `abnormalStatus`, `startDate`, `endDate`, `categoryData`, plus `inboxIndexViewModel`.
  - Content path: `labdocs`, `inboxDocumentsIncomplete`, `inboxPageFiltered`, `pageNum`, `oldestLab`, `providerNo`, the target search-provider attribute matching `InboxhubQuery.getSearchProviderNo()`, `ackStatus`, plus `inboxPageViewModel` (keeping all existing attributes set below `Collections.sort(labdocs)` intact).

### 2. Immutable ViewModels & Null-Safe Assembler (`io.github.carlos_emr.carlos.documentManager.inbox`)

- **`InboxViewModelAssembler` (`@Service`):**
  - MUST remain instantiable with a public no-arg constructor (do NOT annotate a multi-arg constructor with required `@Autowired`); resolve optional `OscarLogDao` / `SystemPreferencesDao` lazily/gracefully when present and tolerate their absence in unit-test contexts.
  - MUST be completely null-safe when `LoggedInInfo.getLoggedInInfoFromSession(request)` is `null` and MUST NOT invoke additional `SecurityInfoManager` checks.
- **`InboxIndexViewModel` (immutable Java 25 `record`):**
  - Carries: `providerNo`, target search-provider number (matching `InboxhubQuery.getSearchProviderNo()`), `demographicNo`, `ackStatus`, `abnormalStatus`, `patientFirstName`, `patientLastName`, `patientHealthNumber`, `startDate`, `endDate`, `selectedCategory` (integer `1` default; `4` when `abnormalStatus` is `"normalOnly"`, `5` when `"abnormalOnly"`), `activePatientId` (`String`), `activeCategoryKind` (`String`), `isListViewParam` (`Boolean`, nullable), `inboxDocumentsIncomplete` (`boolean`), `legacyDocumentUploadEnabled` (`boolean`), `britishColumbiaBillingRegion` (`boolean`), `baseHref` (`String`), `lnameParam`/`fnameParam`/`hnumParam` (nullable raw request params), sidebar counts (`totalNumDocs`, `totalDocs`, `totalLabs`, `normalCount`, `abnormalCount`, `unmatchedTotal`, `unmatchedDocs`, `unmatchedLabs`, `unmatchedHrms`), `categoryDigest` (`long`, populated from `categoryData.getCategoryHash()`), and defensive-copied `List<PatientSidebarEntry> patients`.
- **`InboxPageViewModel` (immutable Java 25 `record`):**
  - Carries: `isListView`, `pageNum` (0-indexed), `pageSize`, `providerNo`, target search-provider number (matching `InboxhubQuery.getSearchProviderNo()`), `ackStatus`, `inboxDocumentsIncomplete`, `pageFiltered`, `inboxDateSearchType`, `endOfResults` (`boolean`: `true` when `rows.isEmpty() && !pageFiltered` or a known final page was reached; strictly `false` when `pageFiltered == true` on an empty page), `emptyFirstPage` (`pageNum == 0`), `totalRowCount`, and defensive-copied `List<InboxPageRowViewModel> rows` (reusing untouched `InboxPageRowViewModel`).
  - **Row CSS Class Simplification:** Populate `rowCssClass` with `(abnormal ? "AbnormalRes" : "NormalRes") + (matchedToPatient ? "" : " UnassignedRes")` — omit any redundant assigned-patient CSS class because `oscarMDSIndex.css` styles only `AbnormalRes`, `NormalRes`, and `UnassignedRes`.

### 3. Partial `share/javascript/oscarMDSIndex.js` (Minimal 6 External Globals ONLY)

Re-implement ONLY the six helper functions invoked by untouched `oscarMDSIndex.js`, `showDocument.js`, `showDocument.jsp`, and `Index.jsp`:

1. `re_bold(id)` — sets bold font weight on the element with the given `id` when present.
2. `updateGlobalDataAndSideNav(doclabid, patientId)` — trims whitespace from `doclabid`; if non-empty and `patientDocs` is defined, removes `doclabid` from `patientDocs['-1']` when present and delegates to `addIdToPatient(doclabid, patientId)`, returning `true`.
3. `addDocToList(provNo, provName, docId)` — constructs a `<div>` exclusively via safe DOM APIs (`createElement`, `createTextNode`, zero `innerHTML`) holding `provName`, hidden `<input type="hidden" name="flagproviders" value="<provNo>">`, and a remove anchor invoking `removeProv(this)`, appending to `#providerList<docId>` if present.
4. `removeLink(docType, docId, providerNo, e)` — delegates to `window.CarlosDocumentMetadata.unlink(docType, docId, providerNo, e, function () { updateDocLabData(docId); })`.
5. `replaceQueryString(url, param, value)` — replaces an existing query parameter value (preserving `?`/`&`) or appends `&<param>=<value>` when absent.
6. `refreshView()` — checks `#summaryView` computed `display` directly inline (do NOT define a separate standalone view-check helper function): if `#summaryView` is visible (`display !== 'none'`), calls `location.reload()`; otherwise navigates via `replaceQueryString(...)` preserving `selectedCategory` (from fresh `window.carlosInboxState` or current URL search params) and `inPreview=1`.

**Explicitly Omitted Dead Code:** Do **NOT** declare any unused category numeric/type global constants, do **NOT** declare any unused view-change reload function, and do **NOT** declare unused global category tracking variables.

### 4. `Index.jsp` & `Page.jsp` — Preserved Tier A Contracts & Fresh Semantic Internal IDs

- **Preserved External/Playwright/CSS-Pinned Selectors & Globals (`Index.jsp`):**
  - `<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">`, `<div data-inbox-incomplete="true" role="alert" class="alert alert-warning">` when incomplete, `<form name="reassignForm" method="post" action="ReportReassign" id="lab_form">` with explicit CSRF hidden input (ZERO nested `<form>` elements).
  - Hidden form inputs: `providerNo`, target search-provider input matching `InboxhubQuery.getSearchProviderNo()` / `oscarMDSIndex.js`, conditional `lname`/`fname`/`hnum`, `status`, `selectedProviders`, `favorites`, `isListView`.
  - Required container & sidebar selectors consumed by `oscarMDSIndex.css`, `oscarMDSIndex.js`, and Playwright suites: `#readerViewTable`, `#categoryList`, `.documentSummaryList`, `#masterDocumentSummary`, `#totalNumDocs`, `#totalDocsNum`, `#totalHL7Num`, `.unmatchedList`, `#patient0all`, `#patientNumDocs0`, `#labdoc0showSublist`, `#patient0docs`, `#pDocNum_0`, `#patient0hl7s`, `#pLabNum_0`, `#patientsdoclabs`, `#patientsdoclabsDetails`, `#patientsdoclabsSummary`, `#patientsdoclabsDetailList`, `#patient<id>all`, `#patientNumDocs<id>`, `#labdoc<id>showSublist`, `#patient<id>docs`, `#pDocNum_<id>`, `#patient<id>hl7s`, `#pLabNum_<id>`, `#docViews`, `#dialog`.
  - Required `<head>` scripts: `calendar.js`, localized calendar lang file, `calendar-setup.js`, `jquery-3.7.1.min.js`, `jquery-compat.js`, `jquery-ui-1.14.2.min.js`, **`share/javascript/csrfTokenFetch.js`**, `jquery.tablesorter.min.js`, `jquery.tablesorter.widgets.js`, `demographicProviderAutocomplete.js`, `carlosAutocomplete.js`, `global.js`, `Oscar.js`, `documentManager/showDocument.js`, `hospitalReportManager/hrmActions.js`, `documentDescriptionTypeahead.js`, `documentImageLoader.js`, `/WEB-INF/jsp/documentManager/documentMutationScripts.jspf`, `share/javascript/oscarMDSIndex.js`.
  - Required shared JS globals/functions: `ctx`, `contextpath`, `oldestLab` (assign without redeclaring `let`/`const`), `updateCategoryList(force)`, `refreshCategoryList()`, `window.removeReport(id, labType)`.
  - URL query parameter `selectedCategory` preserved on navigation/refresh.
- **Fresh Semantic CARLOS Internal IDs (`Index.jsp` & `Page.jsp`, replacing all zero-caller legacy IDs):**
  - Outer shell container: `<div id="carlos-inbox-shell">`.
  - View mode toggle buttons: `#carlos-inbox-list-toggle` (initially hidden in list mode) and `#carlos-inbox-reader-toggle`.
  - Category digest hidden input: `<input type="hidden" id="carlos-inbox-category-digest" value="..."/>`.
  - Sidebar filter summary link IDs: `#carlos-cat-all`, `#carlos-cat-docs`, `#carlos-cat-hl7`, `#carlos-cat-normal`, `#carlos-cat-abnormal` (wrapping the untouched count `<span>` IDs `#totalNumDocs`, `#totalDocsNum`, `#totalHL7Num`!).
  - List view `<tbody id="carlos-inbox-summary-body">` inside `<table id="summaryView" class="tablesorter">`.
  - End-of-results marker in `Page.jsp`: `<div hidden data-carlos-inbox-end="true"></div>` rendered **ONLY** when `inboxPageViewModel.endOfResults` is `true` (suppressed when `pageFiltered` is `true` on an empty page; paired with `msgNoReports` on `emptyFirstPage` or `msgNoMoreReports` on subsequent pages).
  - Do **NOT** emit a dead hidden page-counter input inside `Page.jsp`, and in Reader Mode render `<div id="document_<id>">` directly around `<jsp:include page="/documentManager/ViewShowDocument" flush="true">` without a dead wrapping `<form>` element!
- **Preserved `Page.jsp` Tier A Row & Reader Contracts:**
  - `#scrollNumber1`, `#topFBtn`, `#topFileBtn`, `#listViewDocs`, `<table id="summaryView" class="tablesorter">`, header checkbox `name="checkA"` (`checkAllLabs('lab_form')`), localized `<fmt:message key="inboxhub.list.ackNumber"/>` col 9 header, CSS/Bootstrap `.spinner-border` `#loader` (zero GIF assets).
  - `<tr id="labdoc_<segmentId>" data-lab-type="<labType>" data-segment-id="<segmentId>" name="<scannedDoc|HL7lab>" class="<rowCssClass>">` (zero HTML4 `bgcolor`), `#totalNumberRow`, checkbox `id="flaggedLab_<segmentId>_<labType>"` (`name="flaggedLabs"`, `value="<segmentId>:<labType>"`, `disabled` when `multipleAckCountUnavailable`), hidden `labType<segmentId><labType>`, `ackStatus`, `patientName`, `<span class="text-warning" role="alert" data-carlos-cml-count-warning="unavailable">` when `multipleAckCountUnavailable`.
  - Reader Mode per-item `<c:catch var="itemRenderError">` isolation, `<c:set var="segmentID" value="${row.segmentId}" scope="request"/>`, direct `<jsp:include page="/hospitalReportManager/Display" flush="true">` with `inboxInline=true` and plain `demoName` `<jsp:param>`.

---

## Behavioral Requirements

### 1. `DmsInboxManage2Action.prepareForIndexPage()` (Full Body After Auth Guard)

1. Read `providerNo` from `session.getAttribute("user")` (coalesce null to `""`), target search-provider parameter (camelCase parameter matching `InboxhubQuery.getSearchProviderNo()`; `searchProviderAll` overrides when present; else default to `providerNo` when null), `status` (default `"N"` when null; `""` when `"-1"`), and `abnormalStatus` (allowlist `{"all", "abnormalOnly", "normalOnly"}`, defaulting to `"all"`).
2. When the target search-provider differs from `providerNo` and is not `"-1"`, emit a cross-provider `LogAction` READ audit (`CON_PROVIDER_INBOX`) inside a non-fatal try/catch when `loggedInInfo != null`.
3. Validate `startDate` and `endDate` via `InboxCategoryDao.parseDateBound(...)`; on `DateTimeParseException`, set HTTP `400` and return `"error"`.
4. Read `fname`, `lname`, `hnum` (coalesce null to `""`); compute `providerSearch = !"-1".equals(targetProvider)` and `patientSearch = !fname.isEmpty() || !lname.isEmpty() || !hnum.isEmpty()`.
5. Instantiate `CategoryData`, apply BOTH `setPatientFilter(CategoryData.visibilityFor(SecurityInfoManager, loggedInInfo))` AND `setHrmPatientReadable(HRMReportAccess.inboxPatientFilter(SecurityInfoManager, loggedInInfo))` BEFORE calling `populateCountsAndPatients()`. On `SQLException | DataAccessException | IllegalStateException`, log error, set HTTP `500`, and return `"error"` without publishing `categoryData`.
6. Publish the legacy request attributes and `inboxIndexViewModel` via `InboxViewModelAssembler`, returning `"dms_index"`.

### 2. `DmsInboxManage2Action.prepareForContentPage()` (Full Body After Auth Guard)

1. Parse `providerNo` (`session.getAttribute("user")`, null → `""`), target search-provider parameter (default `providerNo`), `ackStatus` (`status` param; null → `"N"`, `"-1"` → `""`), `demographicNo`, `page` (1-based param decremented to 0-based when `> 0`; invalid → `0`), `pageSize` (default `20`), `view` (null/empty → `"all"`), `mixLabsAndDocs = "normal".equals(view) || "all".equals(view)`.
2. Parse `startDate` and `endDate` via `InboxCategoryDao.parseDateBound(...)` (return `"error"` on `DateTimeParseException` before querying DAOs), converting `startDate` to start-of-day and `endDate` to DST-safe local end-of-day (`parsedEnd.plusDays(1).atStartOfDay(clinicZone).toInstant().minusMillis(1)`).
3. Map `view` to `isAbnormal` (`"abnormal"` → `TRUE`, `"normal"` → `FALSE`, else `null`); emit cross-provider `LogAction` audit when the target search-provider differs from `providerNo` and is not `"-1"`.
4. Parse optional `newestDate` (`yyyy-MM-dd HH:mm:ss`) tolerating `ParseException`.
5. Load paged documents (`!"labs".equals(view) && !"hrms".equals(view)`) via `InboxResultsDao.readDocumentResults(...)`, setting `inboxDocumentsIncomplete` (`omittedRows() != 0`), `documentPageOccupied = !items().isEmpty() || incomplete`, and filtering rows through `IncomingDocumentCapacityResponse.positiveId(...)` + `mayListDocument(loggedInInfo, docId)`.
6. Load paged labs (`!"documents".equals(view) && !"hrms".equals(view)`) via `CommonLabResultData.populateLabResultsData(...)`, tracking minimum non-null `dateObj` in `oldestLab`.
7. Load paged HRMs (`!"labs".equals(view) && !"abnormal".equals(view)`) via `HRMResultsData.populateHRMdocumentsResultsData(...)` passing `(endDate, startDate)` as `(newestDate, oldestDate)` and updating `oldestLab` if still null.
8. After the untouched sorting/preservation/attribute section, assemble and set `inboxPageViewModel` via `InboxViewModelAssembler` before returning `"dms_page"`.

### 3. `Index.jsp` & `Page.jsp` Interactive Behavior

- Store internal active filter state inside a single clean namespace object `window.carlosInboxState` (with semantic properties `category`, `patientId`, `categoryKind`, `viewMode`, `page`, `pageSize`) — zero legacy global category variables or constants.
- Use `URLSearchParams` to percent-encode every `prepareForContentPage` query parameter (`method`, the target search-provider param matching `InboxhubQuery.getSearchProviderNo()`, `providerNo`, `status`, `page`, `pageSize`, `isListView`, `startDate`, `endDate`, `fname`, `lname`, `hnum`, `view`, optional `newestDate`, optional `demographicNo`).
- Use per-request `AbortController` + active token guarding pagination and view-switching fetches; make `#docViews` independently scrollable (`overflow-y: auto`) with window-scroll fallback; initialize `tablesorter` once on `#summaryView` on List View page 0 and append only `<tr>` elements into `#carlos-inbox-summary-body` on subsequent pages checking `[data-carlos-inbox-end="true"]`; enforce same-origin `<script>` deduplication and sequential execution on fetched fragments.
- Clicking a patient in `#categoryList` clears stale `fname`/`lname`/`hnum` search inputs; `updateCategoryList(force)` compares `#carlos-inbox-category-digest` values and replaces `#categoryList` + calls `re_bold(...)`; `window.removeReport(id, labType)` removes the matching `#labdoc_<id>` honoring `data-lab-type` and calls `refreshCategoryList()`.

---

## Security & Privacy

1. **Zero Raw Scriptlets & Context-Aware OWASP Encoding:** Both `Index.jsp` and `Page.jsp` contain zero raw scriptlets and encode every dynamic value via `<carlos:encode>` / `${carlos:for*}`.
2. **Same-Origin Fragment Scripts & Safe DOM Helpers:** `Index.jsp` rejects cross-origin `<script src>`; `addDocToList` uses `createElement`/`createTextNode` only (zero `innerHTML`).
3. **Lockout & Pagination Integrity:** Locked-out patients remain excluded from both `CategoryData` and `Page.jsp` without prematurely emitting `data-carlos-inbox-end="true"`.
4. **Zero PHI in Logs:** Sanitize debug logs with `LogSafe`; Reader Mode `<c:catch>` emits only a generic localized alert.

---

## Acceptance Criteria

1. `DmsInboxManage2Action.java`, `InboxIndexViewModel.java`, `InboxPageViewModel.java`, and `InboxViewModelAssembler.java` compile cleanly on Java 25 (`mvn -B -ntp -o test-compile`) with zero Checkstyle/SpotBugs violations.
2. `Index.jsp` and `Page.jsp` compile cleanly under `mvn -B -ntp -o compile -Pjspc`, pass `check-jsp-directives.py`, `check-encoder-null-safety.sh`, and `JspOutputEncodingPolicyUnitTest`, with zero raw scriptlets, zero HTML4 `bgcolor`, zero GIF loader assets, and zero dead legacy DOM IDs/classes.
3. `Batch6bCharacterizationTest`, `DmsInboxManage2ActionUnitTest`, `CategoryDataAndPatientInfoCleanRoomUnitTest`, `CategoryDataNullHinCountUnitTest`, and fresh `DmsInboxManageViewModelCleanRoomUnitTest` + `src/test/javascript/oscar-mds-index-cleanroom.test.js` pass 100% offline.
