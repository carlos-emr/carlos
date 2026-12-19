# Track 1 Batch 6b Specification: Inbox Category Data, `DmsInboxManage2Action` Excisions, `oscarMDS` UI & `oscarMDSIndex.js`

- **Status:** Role A Clean-Room `r2.1` (Option B) Specification (Frozen for Role B Implementation)
- **Target Branch:** `release/2026.08`
- **Architecture Standard:** CARLOS MVC + Java 25 (`<release>25</release>`) + Struts 7 + Spring 7 + Hibernate 7 + Tomcat 11 (`docs/architecture/mvc.md`, `docs/architecture/layer-names.md`, `docs/architecture/library-conventions.md`, `docs/JSP-REFACTORING-GUIDE.md`)

---

## Scope & Purpose

This specification defines the complete external contracts, Tier B data-layer ABIs, partial-excision behaviors, ViewModel architecture, DOM and JavaScript interfaces, pagination invariants, security requirements, and acceptance criteria for **Track 1 Batch 6b (`r2.1` All-in-One Option B)**:

1. **Inbox Category & Patient Summary Classes (Tier B Preserved Classes):**
   - `io.github.carlos_emr.carlos.mds.data.CategoryData`
   - `io.github.carlos_emr.carlos.mds.data.PatientInfo`
   *(Consumed externally by untouched `LabDataController`, `ManageInboxhub2Action`, `InboxhubForm.jsp`, and `DmsInboxManage2Action`.)*
2. **Partial Clean-Room Re-Implementation in `DmsInboxManage2Action` & MVC ViewModel Assembly:**
   - Re-implement the two excised blocks in `io.github.carlos_emr.carlos.documentManager.actions.DmsInboxManage2Action` (`prepareForIndexPage` category/patient visibility setup & error mapping; `prepareForContentPage` strict calendar bounds, paged document/lab/HRM loading, and `oldestLab`/`newestLab` tracking).
   - Wire a fresh CARLOS MVC `*ViewModelAssembler` Spring `@Service` and immutable Java 25 `record` `*ViewModel` types into `DmsInboxManage2Action` (for its `dms_index` and `dms_page` results), keeping `DmsInboxManage2ActionUnitTest` passing.
3. **Partial Clean-Room Re-Implementation in `src/main/webapp/share/javascript/oscarMDSIndex.js`:**
   - Re-implement the excised global helper functions and category constants (`re_bold`, `updateGlobalDataAndSideNav`, `addDocToList`, `removeLink`, `replaceQueryString`, `CATEGORY_ALL`..`CATEGORY_TYPE_HL7`, `reloadChangeView`, `inSummaryView`, `refreshView`) consumed by untouched `oscarMDSIndex.js` call sites, `documentManager/showDocument.js`, `showDocument.jsp`, and `Index.jsp`.
4. **Scriptlet-Free Inbox Shell & Content Pages:**
   - `/WEB-INF/jsp/oscarMDS/Index.jsp` (0 raw JSP scriptlets, modern CSS/Bootstrap spinner replacing deleted `images/DMSLoader.gif`)
   - `/WEB-INF/jsp/oscarMDS/Page.jsp` (0 raw JSP scriptlets, direct `/hospitalReportManager/Display` include in Reader Mode, CSS class-based row styling replacing deprecated HTML4 `bgcolor`, localized `inboxhub.list.ackNumber` header, and single `#summaryView` `tablesorter` initialization).

All untouched client assets (`share/css/oscarMDSIndex.css`, `documentManager/showDocument.js`, `hospitalReportManager/hrmActions.js`, `js/documentImageLoader.js`, `js/documentDescriptionTypeahead.js`, `share/javascript/csrfTokenFetch.js`, `/WEB-INF/jsp/documentManager/documentMutationScripts.jspf`) MUST interoperate seamlessly with the rendered DOM and external JS hooks.

---

## External Contracts

### 1. Struts 7 Action Mapping (`struts-document.xml`, package `document`, namespace `/`)

- Action name: `documentManager/inboxManage` → `io.github.carlos_emr.carlos.documentManager.actions.DmsInboxManage2Action` (`method="execute"`).
  - `method=prepareForIndexPage` → result `"dms_index"` → `/WEB-INF/jsp/oscarMDS/Index.jsp` (or `"error"` on invalid date / query failure; `NONE` after logout redirect).
  - `method=prepareForContentPage` → result `"dms_page"` → `/WEB-INF/jsp/oscarMDS/Page.jsp` (or `"error"` on invalid date; `NONE` after logout redirect).
  - `method=getDocumentsInQueues` → result `"document_in_queues"` → `/WEB-INF/jsp/oscarMDS/documentsInQueues.jsp` (unaffected).

### 2. Tier B Preserved Signatures (`CategoryData` & `PatientInfo`)

#### `io.github.carlos_emr.carlos.mds.data.PatientInfo implements Comparable<PatientInfo>`
- **Public Constructor:** `public PatientInfo(int id, String firstName, String lastName)` (coalesce null names safely to `""`).
- **Required External Accessors (Consumed by `InboxhubForm.jsp` & ViewModel assembly):**
  - `public int getId()`
  - `public String getFirstName()`
  - `public String getLastName()`
  - `public int getDocCount()`
  - `public int getLabCount()`
  - `public int getHrmCount()`
- **Ordering & Identity:**
  - `public int compareTo(PatientInfo other)`: lexicographical sort by `lastName`, then `firstName` (null-safe).
  - `equals(Object)` compares by `id` (with consistent `hashCode()`).
  - `toString()` formats `"<lastName>, <firstName>"` when `lastName` is non-empty, else `"<firstName>"`.

#### `io.github.carlos_emr.carlos.mds.data.CategoryData`
- **Public 10-Arg Constructor (Tier B ABI — called by `LabDataController` & `DmsInboxManage2Action`):**
  - `public CategoryData(String patientLastName, String patientFirstName, String patientHealthNumber, boolean patientSearch, boolean providerSearch, String targetProviderNo, String status, String abnormalStatus, String startDate, String endDate)` — resolves `InboxCategoryDao` and `InboxDateSearchTypeResolver` via `SpringUtils.getBean(...)`.
  - *(May also provide a package-private constructor accepting explicit `InboxCategoryDao` and `InboxDateSearchTypeResolver` for unit testing.)*
- **Required External Public Methods (Consumed by `LabDataController`, `ManageInboxhub2Action`, `InboxhubForm.jsp`, `DmsInboxManage2Action`):**
  - `public static InboxPatientFilter visibilityFor(SecurityInfoManager security, LoggedInInfo actor)`
  - `public void setPatientFilter(InboxPatientFilter visibility)`
  - `public void setHrmPatientReadable(IntPredicate readable)`
  - `public void populateCountsAndPatients() throws SQLException`
  - `public int getTotalDocs()` *(includes matched + unmatched documents AND matched + unmatched HRMs; untouched `LabDataController` subtracts `matchedHRMCount` and `unmatchedHRMCount` from `totalDocs`)*
  - `public int getTotalLabs()`
  - `public int getUnmatchedDocs()` *(document-only; excludes HRMs)*
  - `public int getUnmatchedLabs()`
  - `public int getMatchedHRMCount()`
  - `public int getUnmatchedHRMCount()`
  - `public List<PatientInfo> getPatientList()` *(sorted list of visible matched patients)*
- **Supporting Public Accessors & Single-Category Queries (Consumed by inbox ViewModels & count tests):**
  - `public int getTotalNumDocs()`, `public int getAbnormalCount()`, `public int getNormalCount()`, `public Map<Integer, PatientInfo> getPatients()` (or `HashMap<Integer, PatientInfo>`), `public String getDateSearchType()`, `public Long getCategoryHash()`.
  - Single-category query methods delegating to `InboxCategoryDao`: `getLabCountForUnmatched()`, `getAbnormalCount(boolean)`, `getDocumentCountForUnmatched()`, `getLabCountForPatientSearch()`, `getLabCountForDemographic(String)`, `getDocumentCountForPatientSearch()`, `getHRMDocumentCountForPatient()`, `getHRMDocumentCountForUnmatched()`.

### 3. `DmsInboxManage2Action` ViewModel Contract (Null-Safe)

In addition to retaining the existing request attributes expected by downstream callers and tests (`providerNo`, the target search-provider attribute matching `InboxhubQuery.getSearchProviderNo()` / untouched `DmsInboxManage2Action`, `ackStatus`, `abnormalStatus`, `startDate`, `endDate`, `categoryData`, `patientFirstName`, `patientLastName`, `patientHealthNumber`, `pageNum`, `labdocs`, `inboxDocumentsIncomplete`, `inboxPageFiltered`, `oldestLab`, etc.), `DmsInboxManage2Action` MUST populate typed immutable ViewModel records via its ViewModel assembler:

- **Assembler Constructor Wiring:** Do **NOT** place a required `@Autowired` annotation on a multi-argument constructor of the ViewModel assembler — it MUST remain instantiable with a no-arg constructor (resolving optional `OscarLogDao` / `SystemPreferencesDao` gracefully when present, or tolerating their absence in unit-test contexts).
- **Index ViewModel** (on `dms_index` path):
  - `providerNo`, target search-provider number (matching `InboxhubQuery.getSearchProviderNo()`), `demographicNo`, `ackStatus`, `abnormalStatus`, `patientFirstName`, `patientLastName`, `patientHealthNumber`, `startDate`, `endDate`.
  - `selectedCategory` (integer default `1`; forced to `4` when `abnormalStatus` is `"normalOnly"` and `5` when `"abnormalOnly"`; malformed param falls back to `1`).
  - `selectedCategoryPatient`, `selectedCategoryType` *(do NOT carry dead legacy single-letter abnormal-status code mappings)*.
  - `isListViewParam` (nullable `Boolean`: `null` when request parameter `isListView` is absent, otherwise parsed boolean).
  - `inboxDocumentsIncomplete` (boolean).
  - `legacyDocumentUploadEnabled` (`CarlosProperties.getInstance().getBooleanProperty("legacy_document_upload_enabled", "true")`).
  - `britishColumbiaBillingRegion` (`CarlosProperties.getInstance().isBritishColumbiaBillingRegion()`).
  - `baseHref` (scheme + serverName + serverPort + contextPath + `"/"`).
  - `lnameParam`, `fnameParam`, `hnumParam` (nullable raw request params for conditional hidden inputs).
  - Guard lazy/nullable sidebar counts (`normalCount`, `abnormalCount`) safely on `categoryData` so unpopulated or failed lazy values never throw or render `"null"`, and keep `unmatchedDocs` document-only.
- **Page ViewModel** (on `dms_page` path):
  - `isListView` (boolean from `request.getParameter("isListView")`), `pageNum` (0-indexed int), `pageSize` (Integer), `providerNo`, target search-provider number (matching `InboxhubQuery.getSearchProviderNo()`), `ackStatus`, `inboxDocumentsIncomplete` (boolean), `pageFiltered` (boolean from `inboxPageFiltered`).
  - Inbox date-search mode (`String` from `SystemPreferences.LAB_DISPLAY_PREFERENCE_KEYS.inboxDateSearchType`, defaulting to `"serviceObservation"`).
  - `showNoMoreItems` (boolean: `true` when `rows.isEmpty() && !pageFiltered`, or when a known final page has been reached; strictly `false` when `pageFiltered == true` on an empty page so locked-out pages do not truncate pagination).
  - `noMoreItemsFirstPage` (`boolean` = `pageNum == 0`) — 0-indexed first page selects `msgNoReports`, whereas subsequent pages (`pageNum > 0`) select `msgNoMoreReports`.
  - `totalRowCount` (`rows.size()`).
  - Immutable list of per-row ViewModel records, each pre-computing:
    - `segmentId`, `labType`, `acknowledgedStatus` (per-row acknowledgment status — used directly in row rendering rather than global filter `ackStatus`), `patientName`, `sex`, `abnormal` (boolean), `matchedToPatient` (boolean), `label`, `dateDisplay` (`dateTime` + (`isDocument` ? `" / " + lastUpdateDate` : `""`)), `sortDateIso` (normalized ISO timestamp/date key for deterministic sorting), `requestingClient`, `disciplineDisplay` (`isDocument` ? normalized `discipline` [null or case-insensitive `"null"` → `""`] : `disciplineDisplayString`), `rawDiscipline` (for `"REF_I12"` check), `reportStatus`, `ackCount`, `multipleAckCount`, `multipleAckCountUnavailable` (boolean), `rowName` (`"scannedDoc"` if document else `"HL7lab"` — required by `oscarMDSIndex.js`), `rowCssClass` (`AbnormalRes` vs `NormalRes` + `AssignedRes` vs `UnassignedRes` — styled by untouched `oscarMDSIndex.css` with ZERO inline HTML4 `bgcolor`), `unreadMarker` (`"*"` if `!oscarLogDao.hasRead(curUser_no, logType, segmentId)` else `""`), `itemKind` (`DOCUMENT`, `HRM`, `MDS`, `CML`, `HL7_REF_I12`, `HL7_TEXT`, `BC_LAB`), and `duplicateLabIdsCsv` (comma-joined duplicate IDs for HRM).
- **Null-Safety Requirement:** ViewModel assembly MUST remain completely null-safe when `LoggedInInfo.getLoggedInInfoFromSession(request)` is `null` or when optional DAOs (`OscarLogDao`, `SystemPreferencesDao`) are absent in unit-test harnesses, and MUST NOT invoke additional `SecurityInfoManager` privilege checks during ViewModel assembly.

### 4. Partial `share/javascript/oscarMDSIndex.js` External Global Contracts

The excised sections of `oscarMDSIndex.js` MUST provide these exact global symbols (consumed by untouched `oscarMDSIndex.js` functions, `documentManager/showDocument.js`, `showDocument.jsp`, and `Index.jsp`):

- **Category Constants (ONLY these 9 constants; `oscarMDSIndex.js` does NOT declare `CATEGORY_HRM`):**
  - `CATEGORY_ALL = 1`, `CATEGORY_DOCUMENTS = 2`, `CATEGORY_HL7 = 3`, `CATEGORY_NORMAL = 4`, `CATEGORY_ABNORMAL = 5`, `CATEGORY_PATIENT = 6`, `CATEGORY_PATIENT_SUB = 7`, `CATEGORY_TYPE_DOC = 'DOC'`, `CATEGORY_TYPE_HL7 = 'HL7'`.
- **Global Helper Functions:**
  - `re_bold(id)`: applies bold font weight to the DOM element with the given `id` if present.
  - `updateGlobalDataAndSideNav(doclabid, patientId)`: removes whitespace from `doclabid`; if non-empty and `patientDocs` is defined, removes `doclabid` from unassigned `patientDocs['-1']` when present and delegates to `addIdToPatient(doclabid, patientId)`, returning `true`.
  - `addDocToList(provNo, provName, docId)` *(called by untouched `showDocument.js` & `showDocument.jsp`)*: builds a `<div>` using safe DOM APIs (`createElement`, `createTextNode` — zero `innerHTML`) containing `provName`, hidden `<input type="hidden" name="flagproviders" value="<provNo>">`, and a clickable remove anchor calling `removeProv(this)`, appending it to `#providerList<docId>` when present.
  - `removeLink(docType, docId, providerNo, e)` *(called by untouched `showDocument.jsp` & verified by `scripts/document-metadata-installed.test.js`)*: delegates to `window.CarlosDocumentMetadata.unlink(docType, docId, providerNo, e, function () { updateDocLabData(docId); })`.
  - `replaceQueryString(url, param, value)` *(called by untouched `oscarMDSIndex.js` view/page switchers)*: replaces an existing query parameter value (preserving `?`/`&`) or appends `&<param>=<value>` when absent.
  - `reloadChangeView()`: resets the document/lab cursor (`resetCurrentFirstDocLab()`), switches on `selected_category` across `CATEGORY_ALL`..`CATEGORY_PATIENT_SUB` to invoke the matching untouched view loader (`showAllDocLabs`, `showCategory`, `showAb_Normal`, `showThisPatientDocs`, `showSubType` + `showhideSubCat`) and `un_bold(...)` on the corresponding sidebar entry.
  - `inSummaryView()`: returns `true` iff `#summaryView` exists and its computed CSS `display` is not `'none'`.
  - `refreshView()` *(called by untouched `oscarMDSIndex.js` filing/ack callbacks)*: reloads `location.reload()` when `inSummaryView()` is true; otherwise updates `location.search` via `replaceQueryString(...)` carrying `selectedCategory`, `selectedCategoryPatient`, `selectedCategoryType`, and `inPreview` (`"1"`).

### 5. `Index.jsp` DOM, External JS Hooks & Tier A HTTP Query Contract

- **Standalone HTML Root:** `<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">`.
- **Required DOM IDs & Form Controls (NO nested `<form>` elements in `Index.jsp`):**
  - Incomplete warning banner (when `inboxDocumentsIncomplete` is true): `<div data-inbox-incomplete="true" role="alert" class="alert alert-warning">...</div>` containing localized `inbox.documentsIncomplete`.
  - `#inbox_wrapper`, `<form name="reassignForm" method="post" action="ReportReassign" id="lab_form">` containing explicit CSRF hidden input `<input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>`.
  - Hidden inputs inside form: `providerNo`, the target search-provider input matching `oscarMDSIndex.js` (camelCase property of `InboxhubQuery.getSearchProviderNo()`), conditional `lname`/`fname`/`hnum`, `status`, `selectedProviders`, `favorites`, `isListView`.
  - Toolbar controls: `#listSwitcher` (`style="display:none;"`), `#readerSwitcher`, Search button (rendered only when `demographicNo == null`, navigating to `oscarMDS/ViewSearch?providerNo=...`), Load All button, Close (`wrapUp()`).
  - Header action links: Forwarding Rules (`oscarMDS/ForwardingRules?providerNo=...`), HL7 Lab Upload (`lab/CA/ALL/ViewInsideLabUpload`), Upload Doc (`documentManager/ViewHtml5AddDocuments` when `legacy_document_upload_enabled` is true else `documentManager/ViewDocumentUploader`), Pending Docs (`documentManager/inboxManage?method=getDocumentsInQueues`), Incoming Docs (`documentManager/ViewIncomingDocs`), and Create Lab (`oscarMDS/ViewCreateLab`, omitted when `isBritishColumbiaBillingRegion()` is true).
  - Layout & sidebar IDs: `#readerViewTable`, `#categoryList`, `#categoryHash` (hidden input holding `categoryData.categoryHash`), `.documentSummaryList`, `#masterDocumentSummary`, `#totalAll`, `#totalNumDocs`, `#totalDocs`, `#totalDocsNum`, `#totalHL7s`, `#totalHL7Num`, `#totalNormals`, `#totalAbnormals`, `.unmatchedList`, `#patient0all`, `#patientNumDocs0`, `#labdoc0showSublist`, `#patient0docs`, `#pDocNum_0`, `#patient0hl7s`, `#pLabNum_0`, `#patientsdoclabs`, `#patientsdoclabsDetails`, `#patientsdoclabsSummary`, `#patientsdoclabsDetailList`, `#patient<id>all`, `#patientNumDocs<id>`, `#labdoc<id>showSublist`, `#patient<id>docs`, `#pDocNum_<id>`, `#patient<id>hl7s`, `#pLabNum_<id>`, `#docViews`, `#dialog`.
- **Required Scripts Included in `<head>` / Shell:**
  - `share/calendar/calendar.js`, localized calendar lang file, `share/calendar/calendar-setup.js`, `library/jquery/jquery-3.7.1.min.js`, `library/jquery/jquery-compat.js`, `library/jquery/jquery-ui-1.14.2.min.js`, **`share/javascript/csrfTokenFetch.js`** *(MUST be loaded in `<head>` so Reader Mode `showDocument.jsp` calls to `fetchCsrfToken`/`carlosEnsureCsrfParam` always succeed)*, `js/jquery.tablesorter.min.js`, `js/jquery.tablesorter.widgets.js`, `js/demographicProviderAutocomplete.js`, `js/carlosAutocomplete.js`, `js/global.js`, `share/javascript/Oscar.js`, `documentManager/showDocument.js`, `hospitalReportManager/hrmActions.js`, `js/documentDescriptionTypeahead.js`, `js/documentImageLoader.js`, `/WEB-INF/jsp/documentManager/documentMutationScripts.jspf`, `share/javascript/oscarMDSIndex.js`.
- **True External JS Boundary with `oscarMDSIndex.js`, `showDocument.js`, and `hrmActions.js`:**
  - Shared globals: `ctx`, `contextpath` (same context path value), `selected_category`, `selected_category_patient`, `selected_category_type`, `oldestLab` *(declared in `oscarMDSIndex.js` — assign without redeclaring `let`/`const`)*, and `CATEGORY_ALL`, `CATEGORY_DOCUMENTS`, `CATEGORY_HL7`, `CATEGORY_NORMAL`, `CATEGORY_ABNORMAL`, `CATEGORY_PATIENT`, `CATEGORY_PATIENT_SUB`, `CATEGORY_TYPE_DOC`, `CATEGORY_TYPE_HL7` *(declared in `oscarMDSIndex.js` — reference without redeclaring `const`; do NOT assume `CATEGORY_HRM` exists in `oscarMDSIndex.js`)*.
  - Shared functions: `updateCategoryList()`, `refreshCategoryList()`, `window.removeReport(id, labType)`, plus calling `oscarMDSIndex.js`'s `re_bold(...)` / `un_bold(...)`, `popupStart(...)`, `reportWindow(...)`, and `split(...)`.
- **Tier A HTTP Query Contract for `prepareForContentPage`:**
  - Every fetch to `<ctx>/documentManager/inboxManage?method=prepareForContentPage&...` MUST percent-encode all dynamic query parameter values (`URLSearchParams` or `encodeURIComponent`) so user-typed `%`, `&`, `+`, or Unicode characters in `fname`, `lname`, `hnum`, the target search-provider param, `startDate`, `endDate`, and `newestDate` never corrupt URL decoding or inject parameters.
  - Required query parameters: `method=prepareForContentPage`, the target search-provider param (camelCase property of `InboxhubQuery.getSearchProviderNo()`, matching untouched `DmsInboxManage2Action` and `oscarMDSIndex.js`), `providerNo`, `status`, `page`, `pageSize`, `isListView`, `startDate`, `endDate`, `fname`, `lname`, `hnum`, `view` (mapping to `all`, `documents`, `labs`, `normal`, `abnormal`, or `hrms`), `newestDate` (included when `oldestLab` is non-empty), and `demographicNo` (included for patient and patient-sub views). *(Do NOT transmit dead legacy single-letter abnormal-status codes.)*

### 6. `Page.jsp` DOM, Include & TableSorter Contracts

- **Incomplete Banner:** When `inboxDocumentsIncomplete` is true, renders `<div data-inbox-incomplete="true" role="alert" class="alert alert-warning">...</div>`.
- **Zero Deleted Spinner Assets:** Loading indicator `#loader` MUST use a clean CSS / Bootstrap 5 `.spinner-border` spinner (with accessible loading text) — **NEVER** reference deleted `images/DMSLoader.gif` or `images/loader.gif`!
- **List View Header (`isListView && pageNum == 0`):**
  - Renders `#scrollNumber1`, `#topFBtn` (when rows non-empty), `#topFileBtn` (when rows non-empty and `ackStatus` is `'N'` or empty), hidden `#currentNumberOfPages` (`0`), `#listViewDocs`, `<table id="summaryView" class="tablesorter">`, header checkbox `name="checkA"` (`checkAllLabs('lab_form')`), 10 table columns:
    - Column 5 header uses `oscarMDS.index.msgDateCreated` when the inbox date-search mode equals `"receivedCreated"` else `oscarMDS.index.msgDateTest`.
    - Column 9 header uses localized `<fmt:message key="inboxhub.list.ackNumber"/>` (NOT hardcoded `"Ack #"`).
  - `<tbody id="summaryBody">` and CSS-spinner `#loader`.
  - **Single `tablesorter` Initialization:** Initialize `#summaryView` with `jQuery.tablesorter` in **one** place (in `Index.jsp`'s list-view page-0 handler rather than duplicating initialization inside `Page.jsp`).
- **List View Row (`isListView`):**
  - `<tr id="labdoc_<segmentId>" data-lab-type="<labType>" data-segment-id="<segmentId>" name="<scannedDoc|HL7lab>" class="<AbnormalRes|NormalRes> <AssignedRes|UnassignedRes>">` — **ZERO deprecated HTML4 `bgcolor` attributes** (`oscarMDSIndex.css` already styles `tr.NormalRes.UnassignedRes` and `tr.AbnormalRes`).
  - Single `#totalNumberRow` hidden summary count (never duplicated per row); composite checkbox ID `flaggedLab_<segmentId>_<labType>` with `<label for="flaggedLab_<segmentId>_<labType>" aria-label="<fmt:message key='dms.incomingDocs.select'/>">`, `name="flaggedLabs"`, `value="<segmentId>:<labType>"`, `disabled` attribute when `multipleAckCountUnavailable` is true; hidden `labType<segmentId><labType>`, `ackStatus` (`matchedToPatient`), `patientName`.
  - Use per-row `row.acknowledgedStatus` (not the global filter `ackStatus`) when rendering row acknowledgment state.
  - Patient Name link (col 1; below, `<search-provider-param>` is the camelCase query parameter matching `InboxhubQuery.getSearchProviderNo()` / untouched `LabDataController`, and `<earlier-versions-param>` is the camelCase query parameter matching `LabResultData.getDuplicateLabIds()` / untouched `LabDataController`):
    - MDS → `<ctx>/oscarMDS/ViewSegmentDisplay?segmentID=...&providerNo=...&<search-provider-param>=...&status=...` (`parent.reportWindow(this.href); return false;`)
    - CML → `<ctx>/lab/CA/ON/ViewCMLDisplay?segmentID=...&providerNo=...&<search-provider-param>=...&status=...` (`parent.reportWindow(this.href); return false;`)
    - HL7 `REF_I12` → `<ctx>/encounter/ViewRequest?segmentId=...` (`parent.popupConsultation('<jsAttrEncodedSegmentId>'); return false;`)
    - HL7 other → `<ctx>/lab/CA/ALL/ViewLabDisplay?inWindow=true&segmentID=...&providerNo=...&<search-provider-param>=...&status=...&showLatest=false` (`parent.reportWindow(this.href); return false;`)
    - Document → `<ctx>/documentManager/ViewShowDocument?inWindow=true&segmentID=...&demoName=...` opened via `reportWindow(this.href, screen.availHeight, screen.availWidth); return false;`
    - HRM → `<ctx>/hospitalReportManager/Display?id=...&segmentID=...&providerNo=...&<search-provider-param>=...&status=...&demoName=...&<earlier-versions-param>=...&isListView=...&inWindow=true` opened via `reportWindow(this.href); return false;` (using clean default or responsive viewport sizing — no hardcoded legacy popup dimensions)
    - BC / fallback → `<ctx>/lab/CA/BC/ViewLabDisplay?segmentID=...&providerNo=...&<search-provider-param>=...&status=...` (`parent.reportWindow(this.href); return false;`)
  - Ack count cell (col 9): renders `<ackCount>`, appends ` (<multipleAckCount>)` when `multipleAckCount >= 0`, and renders `<span class="text-warning" role="alert" data-carlos-cml-count-warning="unavailable"><fmt:message key="cml.versionChain.unavailable"/></span>` when `multipleAckCountUnavailable` is true.
- **Reader View Includes (`!isListView`) — Per-Item `<c:catch>` Isolation & Direct `/hospitalReportManager/Display` Include:**
  - Wrap EACH item's `<jsp:include>` block inside `<c:catch var="itemRenderError">` so a failure rendering one Document, HRM, or Lab emits a safe inline alert message rather than aborting the entire inbox page with HTTP `500`.
  - Set request-scoped attribute `segmentID` for each item (`<c:set var="segmentID" value="${row.segmentId}" scope="request"/>`) before including its fragment.
  - Document: renders `<form id="frmDocumentDisplay_<id>">` with hidden `segmentID` and HTML-attribute-encoded `demoName`, and `<div id="document_<id>">` containing `<jsp:include page="/documentManager/ViewShowDocument" flush="true">` with 5 `<jsp:param>` entries (`segmentID`, plain `demoName`, `providerNo`, `<search-provider-param>`, `status`).
  - HRM: directly includes `<jsp:include page="/hospitalReportManager/Display" flush="true">` with 8 `<jsp:param>` entries (`inboxInline=true`, `id`, `segmentID`, `providerNo`, `<search-provider-param>`, `status`, plain `demoName`, `<earlier-versions-param>`).
  - Lab: includes `<jsp:include page="/lab/CA/ALL/ViewLabDisplayAjax" flush="true">` with 6 `<jsp:param>` entries (`segmentID`, plain `demoName`, `providerNo`, `<search-provider-param>`, `status`, `showLatest=false`).

---

## Behavioral Requirements

### 1. `CategoryData` & `PatientInfo` Behavioral Invariants
1. **Strict Pre-Query Date Validation & Per-Population Date-Mode Snapshot:**
   - Validate `startDate` and `endDate` via `InboxCategoryDao.parseDateBound(...)` before resolving `InboxDateSearchTypeResolver` or invoking `InboxCategoryDao` (impossible dates such as `2026-02-30` MUST throw `DateTimeParseException` with zero DAO/resolver interactions).
   - Resolve `InboxDateSearchTypeResolver.resolve()` **once per `populateCountsAndPatients()` call** (or once across single-category getter calls outside a population) and reuse that snapshot across all category queries AND subsequent lazy `getAbnormalCount()`/`getNormalCount()` calls so `normal = totalLabs - abnormal` never mixes observation and received date modes.
2. **Matched & Unmatched Accumulation with Visibility Filtering:**
   - `visibilityFor(security, actor)` constructs an `InboxPatientFilter` with lazy batch loaders (`PatientLabRoutingDao.findRoutesByLabNos` and `DocumentDao.findInboxDocuments`).
   - When `patientFilter` is configured, pass `patientFilter::prepareDocuments` on `Operation.DOCUMENT_PATIENT` and `patientFilter::prepareLabs` on `Operation.LAB_PATIENT`.
   - When `Operation.HRM_PATIENT` runs, skip any patient for whom `hrmPatientReadable.test(patientId)` returns `false`, subtracting that patient's HRM count from the returned matched HRM total and omitting the patient from `patients`/`getPatientList()`.
   - Fold matched HRM counts into both `totalDocs` AND each visible `PatientInfo`'s `docCount` while also recording `patient.hrmCount` (matching `InboxhubForm.jsp`'s `patient.docCount - patient.hrmCount` formula and `LabDataController`'s `totalDocs - matchedHRMCount - unmatchedHRMCount` calculation).
   - Skip HRM counts (`HRM_PATIENT`, `HRM_UNMATCHED`) when `"abnormalOnly".equals(abnormalStatus)`.
   - Populate unmatched counts (`DOCUMENT_UNMATCHED`, `LAB_UNMATCHED`, `HRM_UNMATCHED`) only when `!patientSearch`, keeping `unmatchedDocs` strictly document-only while folding `unmatchedHRMCount` and `unmatchedDocs` into `totalDocs` and `unmatchedLabs` into `totalLabs`, with `totalNumDocs = totalDocs + totalLabs`.
   - Preserve null-HIN semantics by passing `patientHealthNumber` unmodified in `InboxCategoryDao.Filter` so blank HIN searches include patients with `NULL` HIN while non-blank HIN searches filter by HIN.
3. **Lazy Abnormal/Normal Counts & Fail-Closed Error State:**
   - `populateCountsAndPatients()` MUST NOT query `Operation.ABNORMAL` eagerly; `getAbnormalCount()` returns `0` before population and lazily queries `Operation.ABNORMAL` once after population (wrapping `SQLException` in `IllegalStateException` without caching `0` so retries succeed); `getNormalCount()` returns `populated ? totalLabs - getAbnormalCount() : 0`.
   - Wrap Spring `DataAccessException`, JPA `PersistenceException`, and `TransactionException` into checked `SQLException`.
   - If `populateCountsAndPatients()` fails, every count/patient/hash getter MUST throw `IllegalStateException` until a later `populateCountsAndPatients()` succeeds cleanly.

### 2. `DmsInboxManage2Action` Excised Blocks Behavioral Invariants
1. **`prepareForIndexPage` Excised Block:**
   - Compute `providerSearch = !"-1".equals(targetProvider)` (from the untouched target search-provider local variable in `prepareForIndexPage`) and coalesce `fname`/`lname`/`hnum` to `""` (`patientSearch` true iff any is non-empty).
   - Construct `CategoryData`, apply BOTH `setPatientFilter(CategoryData.visibilityFor(SecurityInfoManager, LoggedInInfo))` AND `setHrmPatientReadable(HRMReportAccess.inboxPatientFilter(SecurityInfoManager, LoggedInInfo))` **before** `populateCountsAndPatients()` (ensuring fail-closed HRM sidebar filtering when `loggedInInfo == null` with zero unnecessary `SecurityInfoManager` interactions).
   - Publish legacy request attributes (`patientFirstName`, `patientLastName`, `patientHealthNumber`, `providerNo`, the target search-provider attribute matching `InboxhubQuery.getSearchProviderNo()`, `ackStatus`, `abnormalStatus`, `startDate`, `endDate`, `categoryData`) and the immutable Index ViewModel, returning `"dms_index"`.
   - Map `DateTimeParseException` → HTTP `400` + `"error"`, and `SQLException | DataAccessException | IllegalStateException` → HTTP `500` + `"error"` without publishing `categoryData`.
2. **`prepareForContentPage` Excised Block:**
   - Compute `mixLabsAndDocs = "normal".equals(view) || "all".equals(view)`.
   - Parse `startDate` and `endDate` via `InboxCategoryDao.parseDateBound(...)`, converting `startDate` to start-of-day and `endDate` to complete local end-of-day (`end.plusDays(1).atStartOfDay(clinicZone).toInstant().minusMillis(1)`, handling 23h/25h DST days accurately). Return `"error"` immediately on `DateTimeParseException` before querying DAOs.
   - Map `view` to `isAbnormal` (`"abnormal"` → `true`, `"normal"` → `false`, else `null`); default `ackStatus` to `"N"`, null `providerNo` to `""`, null target search-provider variable to `providerNo`; audit cross-provider reads via `LogAction` (`CON_PROVIDER_INBOX`).
   - Load paged documents (`!"labs".equals(view)`) via `InboxResultsDao.readDocumentResults(...)`, retaining only positive-ID documents passing `mayListDocument(...)`, setting `inboxDocumentsIncomplete` (`omittedRows() != 0`), and marking `documentPageOccupied = !items().isEmpty() || omittedRows() != 0`.
   - Load paged labs (`!"documents".equals(view)`) via `CommonLabResultData.populateLabResultsData(...)`.
   - Compute `oldestLab` (minimum non-null `dateObj`) and parse optional `newestDate` (`yyyy-MM-dd HH:mm:ss`) into `newestLab`.
   - Load paged HRMs (`!"labs".equals(view) && !"abnormal".equals(view)`) via `HRMResultsData.populateHRMdocumentsResultsData(...)` passing `(endDate, startDate)` as `(newestDate, oldestDate)` and updating `oldestLab` if still `null`.
   - Assemble and publish the immutable Page ViewModel alongside the existing downstream attributes.

### 3. Inbox UI & Pagination Behavioral Invariants (`Index.jsp` & `Page.jsp`)
1. **Locked-Out Page Truncation Prevention (`Page.jsp`):**
   - When `labdocs` is empty because every row on the page was hidden due to patient lockout or omission (`inboxPageFiltered == true`), `Page.jsp` MUST NOT emit `<input type="hidden" name="NoMoreItems" value="true"/>`. Emit `NoMoreItems` ONLY when `showNoMoreItems` is `true`.
2. **Same-Origin Fragment Script Loader (Deduplication & Sequential Ordering):**
   - When inserting fetched `Page.jsp` fragments into `#docViews`, execute same-origin `<script>` elements in DOM order:
     - Deduplicate external `<script src>` by normalized absolute URL/pathname against scripts already in `document.scripts` so already-loaded libraries (`jquery`, `jquery-ui`, `tablesorter`, `csrfTokenFetch`, `oscarMDSIndex.js`) are never overwritten.
     - For new same-origin external scripts, set `script.async = false` and await `onload`/`onerror` sequentially before executing subsequent inline scripts.
     - Reject any cross-origin `<script src>`.
3. **Abort-Safe Pagination, `#docViews` Scroll Container, `<tr>`-Only Append & `tablesorter` Sync (`Index.jsp`):**
   - On DOM ready: initialize `#dialog` via jQuery UI `.dialog({ autoOpen: false, ... })`; select list view by default when `isListViewParam == null` and no patient is pre-selected (else honor `isListViewParam`); choose clean configurable list-view and reader-view page sizes; toggle `#listSwitcher`/`#readerSwitcher`; trigger the initial content fetch. Do **NOT** unconditionally call `refreshCategoryList()` on initial `document.ready`.
   - Use a per-request `AbortController` and active-request token on every async page fetch, aborting superseded requests and checking the token in `.then`/`.catch`/`.finally` before clearing loading state, hiding `#loader`, or re-enabling view switchers.
   - Make `#docViews` independently scrollable (`overflow-y: auto` with bounded height) with a window-scroll fallback so a tall `#categoryList` never blocks pagination.
   - On List View page 0, insert the fragment into `#docViews` and initialize `#summaryView` once with `tablesorter` (sorting column 5 descending using a clean ISO date/datetime parser that preserves full timestamps and handles dual `obsDate / updateDate` text without truncating same-day times). On subsequent List View pages, parse via `DOMParser`, append **only `<tr>` rows** into `#summaryBody`, trigger `jQuery("#summaryView").trigger("updateRows")`, and check for `input[name='NoMoreItems']`.
   - Clicking a patient category in `#categoryList` MUST clear stale search filter inputs (`fname`, `lname`, `hnum`) before loading that patient's reports.
   - Load All resets to page 1 with a bounded large page size and triggers a clean reload.
4. **Sidebar Category Refresh & `window.removeReport` (`Index.jsp`):**
   - `updateCategoryList(force)` fetches `ctx + "/documentManager/inboxManage"` with `window.location.search.substring(1) + "&ajax=true"`, compares the returned `#categoryHash` value against the current hash (or refreshes unconditionally when `force` is true — without relying on a magic negative sentinel), replaces `#categoryList`, and invokes `re_bold(...)` on the active sidebar entry.
   - `refreshCategoryList()` invokes a forced category refresh.
   - `window.removeReport(id, labType)` removes the matching row (`#labdoc_<id>`, honoring `data-lab-type` when `labType` is supplied so colliding IDs across types are never removed accidentally), then triggers `refreshCategoryList()` and checks if another page should load.
5. **Unread Marker, Discipline Display & Plain Patient Name (`Page.jsp`):**
   - Prefix `"*"` to the patient name link when `OscarLogDao.hasRead(curUser_no, type, segmentID)` returns `false` (`"hrm"` for HRM, `"document"` for non-HRM document, `"lab"` otherwise).
   - Document rows display normalized `result.getDiscipline()` (null or case-insensitive `"null"` → `""`); non-document rows display `result.getDisciplineDisplayString()`.
   - `<jsp:param name="demoName" value="..."/>` passes the plain unescaped patient name so included viewers encode it once for their own output context.
6. **Scriptlet-Free Architecture:** Both `Index.jsp` and `Page.jsp` MUST contain **0 raw JSP scriptlets**.

---

## Security & Privacy

1. **Zero Raw Scriptlets & Strict Context-Aware Encoding:**
   - Every dynamic output in `Index.jsp` and `Page.jsp` MUST use `<carlos:encode>` or `${carlos:for*}`. Never use `<%=`, `<c:out>`, `fn:escapeXml`, or unencoded EL `${...}` for patient or provider data.
   - Report links in `Page.jsp` MUST use real encoded `href` URLs opened via `this.href` (never `href="javascript:..."`).
   - Fragment script execution MUST strictly enforce same-origin checks on `<script src>`.
   - `oscarMDSIndex.js` DOM helpers (`addDocToList`) MUST use `createTextNode` / DOM attributes rather than `innerHTML`.
2. **Authorization & Lockout Integrity:**
   - `DmsInboxManage2Action` enforces `_edoc r` and redirects unauthenticated sessions to `/logoutPage`.
   - `Index.jsp` and `Page.jsp` retain `_lab r` authorization via `<security:oscarSec>` without scriptlet redirects.
   - Locked-out patient records MUST be withheld from BOTH `CategoryData` sidebar counts/patient lists AND `Page.jsp` rows while preserving accurate pagination via `inboxPageFiltered`.
3. **No PHI Leakage in Logs or Errors:**
   - Sanitize debug parameter logging via `LogSafe`; never log patient names, health numbers, or lab contents.
   - Reader Mode `<c:catch>` fallbacks MUST render a generic localized alert without stack traces or PHI.

---

## Acceptance Criteria

1. **Zero Raw Scriptlets, Clean JSPC & Zero Deleted Assets:** Both `oscarMDS/Index.jsp` and `oscarMDS/Page.jsp` compile cleanly under `mvn -o compile -Pjspc`, pass `check-jsp-directives.py`, `check-encoder-null-safety.sh`, and `JspOutputEncodingPolicyUnitTest`, have **0 raw scriptlets**, zero HTML4 `bgcolor` attributes, zero references to deleted `DMSLoader.gif`/`loader.gif`, `<html lang>` on `Index.jsp`, localized `inboxhub.list.ackNumber` column header, single `tablesorter` init, and direct `/hospitalReportManager/Display` inclusion in `Page.jsp`.
2. **Tier B Data Layer, Partial-Excision & Characterization Tests:** `Batch6bCharacterizationTest`, `DmsInboxManage2ActionUnitTest`, and Role B's fresh `CategoryData` / `PatientInfo` unit and H2 integration tests (including fresh `CategoryDataNullHinCountUnitTest` under `ROLE_B_SEALABLE_TESTS`) pass 100%, verifying:
   - `CategoryData` strict date-bound refusal before preference/DAO queries, single per-population date-mode snapshot across counts and lazy `getAbnormalCount()`/`getNormalCount()`, matched/unmatched doc/lab/HRM count arithmetic, `visibilityFor` + `setPatientFilter` + `setHrmPatientReadable` lockout withholding, fail-closed `IllegalStateException` on failed population, checked `SQLException` wrapping of Spring/JPA/transaction failures, null-HIN inclusion/exclusion against real H2 MySQL mode, and `PatientInfo` sorting/equality/formatting.
   - `DmsInboxManage2Action` `prepareForIndexPage` (400 invalid date, 500 query failure without publishing `categoryData`, fail-closed HRM filter when `LoggedInInfo == null`) and `prepareForContentPage` (DST-safe local end-of-day bounds, `inboxDocumentsIncomplete`, `inboxPageFiltered`, paged doc/lab/HRM aggregation, `oldestLab`, null-safe ViewModel assembly without extra `SecurityInfoManager` calls or required `@Autowired` multi-arg assembler ctor).
   - `oscarMDSIndex.js` excised helpers (`re_bold`, `updateGlobalDataAndSideNav`, `addDocToList`, `removeLink`, `replaceQueryString`, 9 `CATEGORY_*` constants without `CATEGORY_HRM`, `reloadChangeView`, `inSummaryView`, `refreshView`).
   - Rendered `Index.jsp` and `Page.jsp` black-box HTML contracts (`csrfTokenFetch.js` in `<head>`, `documentMutationScripts.jspf`, `#dialog`, `#docViews`, `#categoryList`, CSS spinner `#loader`, `tr[data-lab-type][data-segment-id]`, `<c:catch>` isolation in Reader Mode, direct `/hospitalReportManager/Display` include, percent-encoded `prepareForContentPage` query with `view=hrms`).
3. **Browser & Node Contract Gates:** All Batch 6b Playwright and Node contract tests (`inbox-acknowledge-per-provider`, `inbox-file-forward`, `inbox-rapid-review-advance`, `inbox-failure-states`, `inbox-preview-acknowledge`, `inbox-preview-boundary-resync`, `xss-poison-documents-inbox`, `typed-percent-keeps-session`, `legacy-lab-display`, `inbox-pdf-preview.test.js`, `inbox-row-identity.test.js`, `inbox-bulk-action-failure.test.js`, `document-metadata-save.test.js`, `jsp-inline-scripts.test.js`) pass cleanly after Phase C wiring.
