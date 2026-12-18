# Track 1 Batch 6b Specification: `oscarMDS` Inbox UI & ViewModel Assembly

- **Status:** Role A Clean-Room v2 Specification (Frozen for Role B Implementation)
- **Target Branch:** `release/2026.08`
- **Architecture Standard:** CARLOS MVC + Java 25 (`<release>25</release>`) + Struts 7 + Spring 7 + Hibernate 7 + Tomcat 11 (`docs/architecture/mvc.md`, `docs/architecture/layer-names.md`, `docs/architecture/library-conventions.md`, `docs/JSP-REFACTORING-GUIDE.md`)

---

## Scope & Purpose

This specification defines the complete external contracts, ViewModel architecture, DOM and JavaScript interfaces, pagination invariants, security requirements, and acceptance criteria for **Track 1 Batch 6b**:

1. **Inbox Shell Page (`/WEB-INF/jsp/oscarMDS/Index.jsp`):** 100% scriptlet-free JSP rendering the provider inbox toolbar, category/patient summary sidebar, scrollable content container, and client pagination/filter controller.
2. **Inbox Content Page Fragment (`/WEB-INF/jsp/oscarMDS/Page.jsp`):** 100% scriptlet-free JSP fragment rendered for both tabular list view (`isListView=true`) and inline reader/preview view (`isListView=false`) across Labs (HL7/MDS/CML/BC/REF_I12), Documents, and HRM reports.
3. **MVC ViewModel Assembly in `DmsInboxManage2Action`:** Fresh CARLOS MVC `*ViewModelAssembler` Spring `@Service` and immutable Java 25 `record` `*ViewModel` types wired in Phase B into the existing non-target action `io.github.carlos_emr.carlos.documentManager.actions.DmsInboxManage2Action` (for its `dms_index` and `dms_page` results), keeping `DmsInboxManage2ActionUnitTest` updated and green.

All untouched client scripts (`share/javascript/oscarMDSIndex.js`, `documentManager/showDocument.js`, `hospitalReportManager/hrmActions.js`, `js/documentImageLoader.js`, `js/documentDescriptionTypeahead.js`, `WEB-INF/jsp/documentManager/documentMutationScripts.jspf`) MUST continue working without regression against the rendered DOM and JS globals.

---

## External Contracts

### 1. Struts 7 Action Mapping (`struts-document.xml`, package `document`, namespace `/`)

- Action name: `documentManager/inboxManage` → `io.github.carlos_emr.carlos.documentManager.actions.DmsInboxManage2Action` (`method="execute"`).
  - `method=prepareForIndexPage` → result `"dms_index"` → `/WEB-INF/jsp/oscarMDS/Index.jsp`.
  - `method=prepareForContentPage` → result `"dms_page"` → `/WEB-INF/jsp/oscarMDS/Page.jsp`.
  - `method=getDocumentsInQueues` → result `"document_in_queues"` → `/WEB-INF/jsp/oscarMDS/documentsInQueues.jsp` (out of scope for JSP rewrite, must remain unaffected).

### 2. `DmsInboxManage2Action` ViewModel Contract (Null-Safe)

In addition to retaining the existing request attributes expected by downstream callers and tests (`providerNo`, `searchProviderNo`, `ackStatus`, `abnormalStatus`, `startDate`, `endDate`, `categoryData`, `patientFirstName`, `patientLastName`, `patientHealthNumber`, `pageNum`, `labdocs`, `inboxDocumentsIncomplete`, `inboxPageFiltered`, `oldestLab`, etc.), `DmsInboxManage2Action` MUST populate typed immutable ViewModel records:

1. **Index ViewModel** (on `dms_index` path):
   - `providerNo`, `searchProviderNo`, `demographicNo`, `ackStatus`, `abnormalStatus`, `patientFirstName`, `patientLastName`, `patientHealthNumber`, `startDate`, `endDate`.
   - `selectedCategory` (integer default `1`; forced to `4` when `abnormalStatus` is `"normalOnly"` and `5` when `"abnormalOnly"`; malformed param falls back to `1`).
   - `selectedCategoryPatient`, `selectedCategoryType`, `abnormalStatusCode` (`"L"` for null/`"all"`, `"N"` for `"normalOnly"`, `"A"` for `"abnormalOnly"`).
   - `isListViewParam` (nullable `Boolean`: `null` when request parameter `isListView` is absent, otherwise parsed boolean).
   - `inboxDocumentsIncomplete` (boolean).
   - `legacyDocumentUploadEnabled` (`CarlosProperties.getInstance().getBooleanProperty("legacy_document_upload_enabled", "true")`).
   - `britishColumbiaBillingRegion` (`CarlosProperties.getInstance().isBritishColumbiaBillingRegion()`).
   - `baseHref` (scheme + serverName + serverPort + contextPath + `"/"`).
   - `lnameParam`, `fnameParam`, `hnumParam` (nullable raw request params for conditional hidden inputs).
2. **Page ViewModel** (on `dms_page` path):
   - `isListView` (boolean from `request.getParameter("isListView")`), `pageNum` (int), `pageSize` (Integer), `pageCount` (Integer), `providerNo`, `searchProviderNo`, `ackStatus`, `inboxDocumentsIncomplete` (boolean), `pageFiltered` (boolean from `inboxPageFiltered`).
   - `dateSearchType` (String from `SystemPreferences.LAB_DISPLAY_PREFERENCE_KEYS.inboxDateSearchType`, defaulting to `"serviceObservation"`).
   - `showNoMoreItems` (boolean computed strictly as `(rows.isEmpty() && !pageFiltered) || (pageCount != null && pageCount == pageNum + 1)`).
   - `noMoreItemsFirstPage` (boolean `pageNum == 1` — preserving the exact `msgNoReports` vs `msgNoMoreReports` message selection).
   - `totalRowCount` (`rows.size()`).
   - Immutable list of per-row ViewModel records, each pre-computing:
     - `segmentId`, `labType`, `acknowledgedStatus`, `patientName`, `sex`, `abnormal` (boolean), `matchedToPatient` (boolean), `label`, `dateDisplay` (`dateTime` + (`isDocument` ? `" / " + lastUpdateDate` : `""`)), `requestingClient`, `disciplineDisplay` (`isDocument` ? normalized `discipline` [null or `"null"` → `""`] : `disciplineDisplayString`), `rawDiscipline` (for `"REF_I12"` check), `reportStatus`, `ackCount`, `multipleAckCount`, `multipleAckCountUnavailable` (boolean), `rowBgColor` (`"#FFCC00"` if unmatched, else alternating `"#e0e0ff"` / `"#ccccff"`), `rowName` (`"scannedDoc"` if document else `"HL7lab"`), `rowCssClass`, `unreadMarker` (`"*"` if `!oscarLogDao.hasRead(curUser_no, logType, segmentId)` else `""`), `itemKind` (`DOCUMENT`, `HRM`, `MDS`, `CML`, `HL7_REF_I12`, `HL7_TEXT`, `BC_LAB`), and `duplicateLabIdsCsv` (comma-joined duplicate IDs for HRM).
- **Null-Safety Requirement:** ViewModel assembly MUST remain completely null-safe when `LoggedInInfo.getLoggedInInfoFromSession(request)` is `null` or when optional DAOs (`OscarLogDao`, `SystemPreferencesDao`) are absent in unit-test harnesses, and MUST NOT invoke additional `securityInfoManager` privilege checks during ViewModel assembly.

### 3. `Index.jsp` DOM & JavaScript Global Contracts

- **Required DOM IDs & Form Controls:**
  - Incomplete warning banner (when `inboxDocumentsIncomplete` is true): `<div data-inbox-incomplete="true" role="alert" class="alert alert-warning">...</div>` containing localized `inbox.documentsIncomplete`.
  - `#inbox_wrapper`, `<form name="reassignForm" method="post" action="ReportReassign" id="lab_form">`.
  - Hidden inputs inside form: `providerNo`, `searchProviderNo`, conditional `lname`/`fname`/`hnum`, `status`, `selectedProviders`, `favorites`, `isListView`.
  - Toolbar controls: `#listSwitcher` (`style="display:none;"`), `#readerSwitcher`, Search button (rendered only when `demographicNo == null`, navigating to `oscarMDS/ViewSearch?providerNo=...`), Load All (`showAllInbox()`), Close (`wrapUp()`).
  - Header action links: Forwarding Rules (`oscarMDS/ForwardingRules?providerNo=...`), HL7 Lab Upload (`lab/CA/ALL/ViewInsideLabUpload`), Upload Doc (`documentManager/ViewHtml5AddDocuments` when `legacy_document_upload_enabled` is true else `documentManager/ViewDocumentUploader`), Pending Docs (`documentManager/inboxManage?method=getDocumentsInQueues`), Incoming Docs (`documentManager/ViewIncomingDocs`), and Create Lab (`oscarMDS/ViewCreateLab`, omitted when `isBritishColumbiaBillingRegion()` is true).
  - Layout & sidebar IDs: `#readerViewTable`, `#categoryList`, `#categoryHash` (hidden input holding `categoryData.categoryHash`), `.documentSummaryList`, `#masterDocumentSummary`, `#totalAll`, `#totalNumDocs`, `#totalDocs`, `#totalDocsNum`, `#totalHL7s`, `#totalHL7Num`, `#totalNormals`, `#totalAbnormals`, `.unmatchedList`, `#patient0all`, `#patientNumDocs0`, `#labdoc0showSublist`, `#patient0docs`, `#pDocNum_0`, `#patient0hl7s`, `#pLabNum_0`, `#patientsdoclabs`, `#patientsdoclabsDetails`, `#patientsdoclabsSummary`, `#patientsdoclabsDetailList`, `#patient<id>all`, `#patientNumDocs<id>`, `#labdoc<id>showSublist`, `#patient<id>docs`, `#pDocNum_<id>`, `#patient<id>hl7s`, `#pLabNum_<id>`, `#docViews`, `#dialog`.
- **Required Scripts Included:**
  - `share/calendar/calendar.js`, localized calendar lang file, `share/calendar/calendar-setup.js`, `library/jquery/jquery-3.7.1.min.js`, `library/jquery/jquery-compat.js`, `library/jquery/jquery-ui-1.14.2.min.js`, `js/jquery.tablesorter.min.js`, `js/jquery.tablesorter.widgets.js`, `js/demographicProviderAutocomplete.js`, `js/carlosAutocomplete.js`, `js/global.js`, `share/javascript/Oscar.js`, `documentManager/showDocument.js`, `hospitalReportManager/hrmActions.js`, `js/documentDescriptionTypeahead.js`, `js/documentImageLoader.js`, `/WEB-INF/jsp/documentManager/documentMutationScripts.jspf`, `share/javascript/oscarMDSIndex.js`.
- **Required JavaScript Globals & Functions:**
  - Globals: `ctx`, `contextpath` (same context path value), `page`, `pageSize`, `selected_category`, `selected_category_patient`, `selected_category_type`, `searchProviderNo`, `firstName`, `lastName`, `hin`, `providerNo`, `searchStatus`, `abnormalStatus`, `url` (`ctx + "/documentManager/inboxManage?"`), `startDate`, `endDate`, `abortController`, `canLoad`, `isListView`, `loadingDocs`, `currentBold`, `oldestDate`.
  - Functions: `window.changePage`, `window.removeReport`, `handleScroll`, `fakeScroll`, `showAllInbox`, `updateListView`, `inboxParam(name, value)`, `getQuery()`, `changeView`, `switchView`, `refreshCategoryList`, `updateCategoryList`, `renderCalendar`, `split(id)`.
  - Category constants used by sidebar handlers and `getQuery()`: `CATEGORY_ALL = 1`, `CATEGORY_DOCUMENTS = 2`, `CATEGORY_HL7 = 3`, `CATEGORY_NORMAL = 4`, `CATEGORY_ABNORMAL = 5`, `CATEGORY_PATIENT = 6`, `CATEGORY_PATIENT_SUB = 7`, `CATEGORY_HRM = 8`, `CATEGORY_TYPE_DOC = 'DOC'`, `CATEGORY_TYPE_HL7 = 'HL7'`, `CATEGORY_TYPE_HRM = 'HRM'`.

### 4. `Page.jsp` DOM, Include & TableSorter Contracts

- **Incomplete Banner:** When `inboxDocumentsIncomplete` is true, renders `<div data-inbox-incomplete="true" role="alert" class="alert alert-warning">...</div>`.
- **List View Header (`isListView && pageNum == 0`):**
  - Renders `submitLabel(lblval)` helper, `#scrollNumber1`, `#topFBtn` (when rows non-empty), `#topFileBtn` (when rows non-empty and `ackStatus` is `'N'` or empty), hidden `#currentNumberOfPages` (`0`), `#listViewDocs`, `<table id="summaryView" class="tablesorter">`, header checkbox `name="checkA"` (`checkAllLabs('lab_form')`), 10 table columns (column 5 header uses `oscarMDS.index.msgDateCreated` when `dateSearchType` equals `"receivedCreated"` else `oscarMDS.index.msgDateTest`), `<tbody id="summaryBody">`, `#loader`, and `jQuery.tablesorter` parser `'dateOfTest'` bound to column index `5` with `sortList: [5, 1]`.
- **List View Row (`isListView`):**
  - `<tr id="labdoc_<segmentId>" bgcolor="<rowBgColor>" name="<scannedDoc|HL7lab>" class="<AbnormalRes|NormalRes> <AssignedRes|UnassignedRes>">`.
  - Hidden `#totalNumberRow`, composite checkbox ID `flaggedLab_<segmentId>_<labType>` with `<label for="flaggedLab_<segmentId>_<labType>" aria-label="<fmt:message key='dms.incomingDocs.select'/>">`, `name="flaggedLabs"`, `value="<segmentId>:<labType>"`, `disabled` attribute when `multipleAckCountUnavailable` is true; hidden `labType<segmentId><labType>`, `ackStatus` (`matchedToPatient`), `patientName`.
  - Patient Name link (col 1):
    - MDS → `<ctx>/oscarMDS/ViewSegmentDisplay?segmentID=...&providerNo=...&searchProviderNo=...&status=...` (`parent.reportWindow(this.href); return false;`)
    - CML → `<ctx>/lab/CA/ON/ViewCMLDisplay?segmentID=...&providerNo=...&searchProviderNo=...&status=...` (`parent.reportWindow(this.href); return false;`)
    - HL7 `REF_I12` → `<ctx>/encounter/ViewRequest?segmentId=...` (`parent.popupConsultation('<jsAttrEncodedSegmentId>'); return false;`)
    - HL7 other → `<ctx>/lab/CA/ALL/ViewLabDisplay?inWindow=true&segmentID=...&providerNo=...&searchProviderNo=...&status=...&showLatest=false` (`parent.reportWindow(this.href); return false;`)
    - Document → `<ctx>/documentManager/ViewShowDocument?inWindow=true&segmentID=...&demoName=...` opened via `reportWindow(..., screen.availHeight, screen.availWidth); return false;`
    - HRM → `<ctx>/hospitalReportManager/Display?id=...&segmentID=...&providerNo=...&searchProviderNo=...&status=...&demoName=...&duplicateLabIds=...&isListView=...&inWindow=true` (`reportWindow(this.href,850,1020); return false;`)
    - BC / fallback → `<ctx>/lab/CA/BC/ViewLabDisplay?segmentID=...&providerNo=...&searchProviderNo=...&status=...` (`parent.reportWindow(this.href); return false;`)
  - Ack count cell (col 9): renders `<ackCount>`, appends ` (<multipleAckCount>)` when `multipleAckCount >= 0`, and renders `<span class="text-warning" role="alert" data-carlos-cml-count-warning="unavailable"><fmt:message key="cml.versionChain.unavailable"/></span>` when `multipleAckCountUnavailable` is true.
- **Reader View Includes (`!isListView`):**
  - Sets request-scoped attribute `segmentID` for each item (`<c:set var="segmentID" value="${row.segmentId}" scope="request"/>`) before including its fragment.
  - Document: renders `<!-- segment ID <id>  -->`, `<!-- demographic name <htmlEncodedName>  -->`, `<form id="frmDocumentDisplay_<id>">` with hidden `segmentID` and HTML-attribute-encoded `demoName`, and `<div id="document_<id>">` containing `<jsp:include page="/documentManager/ViewShowDocument" flush="true">` with 5 `<jsp:param>` entries (`segmentID`, plain `demoName`, `providerNo`, `searchProviderNo`, `status`).
  - HRM: includes `<jsp:include page="/WEB-INF/jsp/hospitalReportManager/displayHRMReport.jsp" flush="true">` with 8 `<jsp:param>` entries (`inboxInline=true`, `id`, `segmentID`, `providerNo`, `searchProviderNo`, `status`, plain `demoName`, `duplicateLabIds`). *(Note: Batch 7 switches this include target to `/hospitalReportManager/Display` keeping the exact same 8 `<jsp:param>` entries.)*
  - Lab: includes `<jsp:include page="/lab/CA/ALL/ViewLabDisplayAjax" flush="true">` with 6 `<jsp:param>` entries (`segmentID`, plain `demoName`, `providerNo`, `searchProviderNo`, `status`, `showLatest=false`).

---

## Behavioral Requirements

1. **Locked-Out Page Truncation Prevention (`Page.jsp`):**
   - When `labdocs` is empty because every row on the database page was filtered out due to patient lockout (`inboxPageFiltered == true`), `Page.jsp` MUST NOT emit `<input type="hidden" name="NoMoreItems" value="true"/>`. Omitting `NoMoreItems` allows `Index.jsp`'s `updateListView()` to schedule `fakeScroll()` and fetch the next page offset rather than falsely terminating the inbox.
   - `NoMoreItems` is emitted ONLY when `(total_row_index < 0 && !pageFiltered) || (totalNoPages != null && totalNoPages == pageNum + 1)`.
2. **Typed-Text Query Encoding (`Index.jsp`):**
   - `inboxParam(name, value)` MUST encode every query parameter value with `encodeURIComponent(value == null ? "" : value)` so user-typed `%`, `&`, `+`, or Unicode characters in `fname`, `lname`, `hnum`, `searchProviderNo`, `startDate`, `endDate`, and `newestDate` never break URL parsing or inject extra parameters.
   - `getQuery()` MUST preserve the exact parameter ordering and inclusion rules for all 8 category values (`CATEGORY_ALL`..`CATEGORY_HRM`), appending `abnormalStatus` only for categories `2`, `3`, and `8` when non-empty, and appending `newestDate` when `oldestLab` is truthy.
3. **Positional Category Sidebar Refresh (`Index.jsp`):**
   - `updateCategoryList()` issues `GET` to `ctx + "/documentManager/inboxManage"` with `window.location.search.substr(1) + "&ajax=true"`, checks `jQuery("#categoryHash").length == 0 || jQuery(data)[2].value != jQuery("#categoryHash").val()` (or equivalently preserves the exact element positions so `#categoryHash` matches `jQuery(data)[2]`), replaces `#categoryList` with `jQuery(data).find("#categoryList")`, and invokes `re_bold(currentBold)`.
   - `refreshCategoryList()` resets `#categoryHash` to `"-1"` before calling `updateCategoryList()`.
   - `window.removeReport(reportId)` removes `#labdoc_<reportId>` if present, then calls `refreshCategoryList()` and `fakeScroll()`.
4. **Pagination, Abort & List/Reader Switching (`Index.jsp`):**
   - On DOM ready: defaults `isListView` to `!selected_category_patient || selected_category_patient.length === 0` when `null`, sets `pageSize = 20` for list view or `5` for reader view, toggles `#listSwitcher`/`#readerSwitcher` visibility, sets `currentBold = "totalAll"`, calls `changePage(1)` and `refreshCategoryList()`.
   - `window.changePage(p)` supports `"Next"`, `"Previous"`, or numeric page, aborts any in-flight `AbortController`, and calls `updateListView()`.
   - `updateListView()` clears `#docViews` and sets `canLoad = true` on `page == 1`, disables `#readerSwitcher` and `#listSwitcher` while loading, appends HTML via `insertAdjacentHTML('beforeend', responseText)` into `#docViews` (or `#summaryBody` for list-view pages > 1), inspects parsed HTML via `DOMParser` for `input[name='NoMoreItems']`, swaps `summaryBody` cleanly and triggers `jQuery("#summaryView").trigger("updateRows")` when complete, or triggers `setTimeout(fakeScroll, 500)` when more items may exist.
   - `showAllInbox()` sets `page = 1`, `pageSize = 1000`, and calls `updateListView()`.
5. **`tablesorter` `'dateOfTest'` Parser (`Page.jsp`):**
   - Registered with `id: 'dateOfTest'`, `is: () => false`, `type: 'text'`, `format(s)`: when `s` contains `"/"`, returns the 10-character substring starting at `s.indexOf("/") + 2`; otherwise if `s` contains `" "`, returns `s.substr(0, 10)`; otherwise returns `s`.
   - Attached to `#summaryView` with `sortList: [5, 1]` and column `5` using `sorter: 'dateOfTest'`.
6. **Unread Marker & Discipline Display (`Page.jsp`):**
   - Unread marker `"*"` is prefixed to the patient name link when `OscarLogDao.hasRead(curUser_no, type, segmentID)` returns `false` (`"hrm"` for HRM, `"document"` for non-HRM document, `"lab"` otherwise).
   - Document rows display `result.getDiscipline()` (with `null` and case-insensitive `"null"` normalized to `""`) rather than `getDisciplineDisplayString()`; non-document rows display `result.getDisciplineDisplayString()`.
7. **Plain Patient Name Passed to Included Pages (`Page.jsp`):**
   - `<jsp:param name="demoName" value="..."/>` passes the plain unescaped patient name (NOT JavaScript-escaped) so included viewers encode it once for their own output context without showing literal `\x27` escapes.
8. **Scriptlet-Free & Externalized JS Architecture:**
   - Both `Index.jsp` and `Page.jsp` MUST contain **0 raw JSP scriptlets** (`<% ... %>`, `<%= ... %>`, `<%! ... %>`), using JSTL + EL + `<carlos:encode>` / `${carlos:for*}` exclusively.
   - Where inline JS is moved or structured in `Index.jsp` / `Page.jsp`, preserve every global variable, function name, and `inboxParam`/`getQuery` behavior required by sibling scripts and tests.

---

## Security & Privacy

1. **Zero Raw Scriptlets & Strict Context-Aware Encoding:**
   - Every dynamic output in `Index.jsp` and `Page.jsp` MUST use `<carlos:encode>` or `${carlos:forHtml(...)}` / `${carlos:forHtmlAttribute(...)}` / `${carlos:forUriComponent(...)}` / `${carlos:forJavaScript(...)}` / `${carlos:forJavaScriptAttribute(...)}` / `${carlos:forJavaScriptBlock(...)}`.
   - Never use raw `<%= ... %>`, `<c:out>`, `fn:escapeXml`, or unencoded EL `${...}` for patient names, provider numbers, health numbers, dates, labels, disciplines, requesting clients, statuses, or request parameters.
   - Report links in `Page.jsp` (MDS, CML, HL7, `REF_I12`, HRM, BC) MUST use real encoded `href` URLs and open via `this.href` (never `href="javascript:..."`, which percent-decodes before execution).
2. **Authorization & Lockout Integrity:**
   - `DmsInboxManage2Action` enforces `_edoc r` and redirects unauthenticated sessions to `/logoutPage`.
   - `Index.jsp` and `Page.jsp` retain `_lab r` authorization checks via `<security:oscarSec>` (or server-side enforcement) without relying on scriptlet redirects.
   - Locked-out patient records remain excluded from both `CategoryData` sidebar counts and `Page.jsp` rows while preserving accurate pagination via `!pageFiltered`.
3. **No PHI Leakage in Client Errors or Logs:**
   - Do not log patient names, health numbers, or lab contents in server logs; sanitize any debug parameter logging via `LogSafe`.

---

## Acceptance Criteria

1. **Zero Raw Scriptlets & Clean JSPC:** Both `oscarMDS/Index.jsp` and `oscarMDS/Page.jsp` compile cleanly under `mvn -o compile -Pjspc`, pass `check-jsp-directives.py`, `check-encoder-null-safety.sh`, `JspOutputEncodingPolicyUnitTest`, and have **0 raw scriptlets**.
2. **Black-Box Characterization & Action Unit Tests:** `Batch6bCharacterizationTest` and updated `DmsInboxManage2ActionUnitTest` pass 100%, verifying:
   - Null-safe ViewModel assembly on `prepareForIndexPage` and `prepareForContentPage` when `LoggedInInfo == null` (without extra `securityInfoManager` interactions).
   - Locked-out empty page (`inboxPageFiltered = true`) suppresses `NoMoreItems` (`showNoMoreItems == false`), whereas truly empty or final page sets `showNoMoreItems == true`.
   - `inboxDocumentsIncomplete` propagates to ViewModel.
   - `inboxDateSearchType` (`"receivedCreated"` vs default `"serviceObservation"`), `REF_I12` item kind, document discipline `"null"` normalization, composite `flaggedLab_<id>_<type>` identity, unread `*` marker, and `multipleAckCountUnavailable` flag.
3. **Browser & Node Contract Gates:** All Batch 6b Playwright and Node contract tests (`inbox-acknowledge-per-provider`, `inbox-file-forward`, `inbox-rapid-review-advance`, `inbox-failure-states`, `inbox-preview-acknowledge`, `inbox-preview-boundary-resync`, `xss-poison-documents-inbox`, `legacy-lab-display`, `inbox-pdf-preview.test.js`, `inbox-row-identity.test.js`, `inbox-bulk-action-failure.test.js`, `jsp-inline-scripts.test.js`) pass cleanly after Phase C wiring.
