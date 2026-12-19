# Track 1 Batch 6a Specification: Document Upload, Stored-Document Page Mutations, Split Viewer & Sorter Assets

- **Status:** Role A Clean-Room `r2.1` (Option B) Specification (Frozen for Role B Implementation)
- **Target Branch:** `release/2026.08`
- **Architecture Standard:** CARLOS MVC + Java 25 (`<release>25</release>`) + Struts 7 + Spring 7 + Hibernate 7 + Tomcat 11 (`docs/architecture/mvc.md`, `docs/architecture/layer-names.md`, `docs/architecture/library-conventions.md`, `docs/JSP-REFACTORING-GUIDE.md`)

---

## Scope & Purpose

This specification defines the complete external interoperability contracts, observable behaviors, concurrency and persistence invariants, security controls, and acceptance criteria for **Track 1 Batch 6a (`r2.1` All-in-One Option B)**:

1. **Document Upload & Upload Preference Endpoint (`documentManager/documentUpload`):** Fresh CARLOS MVC `*2Action` and Spring `@Service` collaborator(s) handling multipart document intake and per-user upload preference persistence.
2. **Document Uploader Page & MVC ViewModel (`documentManager/ViewDocumentUploader` → `/WEB-INF/jsp/documentManager/documentUploader.jsp`):** Dedicated fresh CARLOS MVC `*2Action` (keeping shared `ViewDocumentWrite2Action` untouched for its other document-manager routes) with an immutable Java 25 `record` ViewModel so `documentUploader.jsp` renders with **zero raw JSP scriptlets**, OWASP encoding, Bootstrap 5 layout, accessible icon buttons, and sequential XHR multipart upload compatible with `/WEB-INF/jsp/documentManager/uploadRejected.jsp` and `scripts/document-upload-playwright-checks.js`.
3. **Stored-Document Page Split & In-Place Mutation Endpoint (`documentManager/SplitDocument`):** Fresh CARLOS MVC `*2Action` and dedicated disk-backed PDF preparation and transactional persistence Spring `@Service`(s).
4. **Split Viewer ViewModel, Scriptlet-Free Split Pages & Clean-Room Sorter Assets:**
   - Extend `io.github.carlos_emr.carlos.mds.gate.ViewSplit2Action` (`oscarMDS/ViewSplit`) with an immutable Java 25 `record` ViewModel so `/WEB-INF/jsp/oscarMDS/Split.jsp` and `/WEB-INF/jsp/oscarMDS/Splitclose.jsp` render with **zero raw JSP scriptlets**.
   - Clean-room re-implementation of `src/main/webapp/share/javascript/sorter.js` and `src/main/webapp/share/css/sorter.css`, eliminating all dependencies on deleted legacy assets (`share/javascript/jquery/jquery.rotate.1-1.js` and `images/icons/*.png`) while maintaining full interoperability with `js/documentImageLoader.js`, `/WEB-INF/jsp/documentManager/documentMutationScripts.jspf`, `scripts/stored-document-mutations-playwright-checks.js`, and `scripts/lib/legacy-document-image-check.js`.

All new Java types in this batch MUST use fresh, descriptive CARLOS MVC role names (`*2Action`, `*Service`, `*Persister`, `*ViewModel`, `*Command`, etc.) following `docs/architecture/layer-names.md`. Every new Struts 7 `*2Action` class MUST provide an `@Autowired` multi-argument constructor for unambiguous Spring 7 / Struts 7 constructor DI **AND** a public no-argument fallback constructor resolving Spring-managed collaborators lazily via `SpringUtils.getBean(...)`. Legacy `*Helper`, `*Utils`, `*Obj`, `*Bean`, or `*Handler` suffixes are forbidden on new internal classes.

---

## External Contracts

### 1. Struts 7 Action Mappings (`struts-document.xml`, package `document`, namespace `/`)

| Action Name (Tier A) | HTTP Method | Results | Response Type |
|---|---|---|---|
| `documentManager/ViewDocumentUploader` | `GET`/`HEAD` (view route) | `success` → `/WEB-INF/jsp/documentManager/documentUploader.jsp` | `text/html` |
| `documentManager/documentUpload` | `POST` only | `input` → `/WEB-INF/jsp/documentManager/uploadRejected.jsp`; action writes directly and returns `NONE`/`null` on all handled paths | `application/json` (UTF-8), 1-element JSON array; empty body on preference saves |
| `documentManager/SplitDocument` | `POST` only | `success` → `/WEB-INF/jsp/oscarMDS/Splitclose.jsp`; action writes directly and returns `NONE` on all API paths | `application/json;charset=UTF-8` with `Cache-Control: no-store` |
| `oscarMDS/ViewSplit` | `GET`/`HEAD` (not method-restricted) | `success` → `/WEB-INF/jsp/oscarMDS/Split.jsp` | `text/html` with `Cache-Control: no-store` |

### 2. Document Upload Endpoint (`documentManager/documentUpload`)

#### Operations (`method` query/form parameter)
- **HTTP Verb & Privilege Ordering:** Non-POST requests MUST be rejected with HTTP `405` + `Allow: POST` (`NONE`) before privilege checks or DAO calls. On POST requests, `_edoc` write privilege (`SecurityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)`) MUST be verified BEFORE dispatching `method` (throwing `SecurityException("missing required sec object (_edoc)")` on denial).
- **`setUploadDestination`**: Persists the authenticated user's preferred upload destination (`UserProperty.UPLOAD_DOCUMENT_DESTINATION`).
  - Parameters: `destination` (must be exactly `UserProperty.PENDINGDOCS` [`"pendingDocs"`] or `UserProperty.INCOMINGDOCS` [`"incomingDocs"`]). Any client-supplied `user_no` parameter MUST be ignored.
  - Responses: HTTP `200` with empty body on success; HTTP `400` (`NONE`) on invalid/missing `destination`; HTTP `405` (`Allow: POST`) on non-POST; `SecurityException` when unauthorized.
- **`setUploadIncomingDocumentFolder`**: Persists the authenticated user's preferred incoming folder (`UserProperty.UPLOAD_INCOMING_DOCUMENT_FOLDER`).
  - Parameters: `destFolder` (must be in the exact allowlist `{"Fax", "Mail", "File", "Refile"}`). Any client-supplied `user_no` parameter MUST be ignored.
  - Responses: HTTP `200` with empty body on success; HTTP `400` (`NONE`) on invalid/missing `destFolder`; HTTP `405` (`Allow: POST`) on non-POST; `SecurityException` when unauthorized.
- **`executeUpload`** (or missing/blank `method`): Processes a multipart document upload via Struts 7 `org.apache.struts2.action.UploadedFilesAware`.
  - Multipart parts: `filedata` (primary uploaded file, capturing content `File`, original filename, and content type) and `docFile` (secondary legacy part name, validated identically).
  - Active request/action parameters ONLY (do NOT declare dead unused `@StrutsParameter` fields): `method`, `destination` (`"incomingDocs"` vs standard pending upload), `queue` (queue ID string), `destFolder` (incoming folder name), `provider` (provider number to route standard uploads to, e.g. `"0"` for unassigned), and `source` (optional upload source metadata bound via `@StrutsParameter`).
  - Response JSON schema (`Content-Type: application/json`, UTF-8, **always a 1-element JSON array**, matching `uploadRejected.jsp`):
    - Success (HTTP `200`): `[{"name": "<string>", "size": <long>}]`
    - Authorization / `SecurityException` failure during upload storage (e.g. queue access denied): HTTP `403` with `[{"error": "<non-empty fixed message>"}]`
    - Validation / I/O failure (HTTP `200` for uploader client compatibility): `[{"error": "<non-empty localized or fixed message>"}]`
- **Any other non-blank `method` value (on authorized POST)**: HTTP `400 Bad Request` (`NONE`).

### 3. Document Uploader ViewModel & `documentUploader.jsp` Contract

- **View Action (`documentManager/ViewDocumentUploader`):**
  - Enforces `_edoc` write privilege (`SecurityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "w", null)`, throwing `SecurityException("missing required sec object (_edoc w)")` when `loggedInInfo == null` or denied).
  - Assembles an immutable Java 25 `record` ViewModel request attribute containing:
    - Active providers (`ProviderDao.getActiveProviders()`), with default selected provider `CommonLabResultData.NOT_ASSIGNED_PROVIDER_NO` (`"0"`).
    - Available queues (`QueueDao.getHashMapOfQueues()`), with default selected queue ID parsed from session attribute `"preferredQueue"` (trimmed integer if valid, else `1`).
    - Saved user upload destination from `UserPropertyDAO.getProp(userNo, UserProperty.UPLOAD_DOCUMENT_DESTINATION)` (defaults to `UserProperty.PENDINGDOCS`, switching to `UserProperty.INCOMINGDOCS` when saved as such).
    - Saved user incoming folder from `UserPropertyDAO.getProp(userNo, UserProperty.UPLOAD_INCOMING_DOCUMENT_FOLDER)` (defaults to `"Mail"`).
- **`documentUploader.jsp` DOM, i18n & Client Wire Contract:**
  - **Zero raw JSP scriptlets** (`<%`, `<%=`, `<%!`). Uses JSTL (`jakarta.tags.core`, `jakarta.tags.fmt`), `<carlos:encode>` / `${carlos:for*}`, and `<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">`.
  - Uses Bootstrap 5 (`library/bootstrap/5.3.8/css/bootstrap.min.css`), `share/css/global.css`, `share/css/OscarStandardLayout.css`, and bundled icon fonts (`css/fontawesome-all.min.css`) or inline `<svg>` icons (zero legacy PNG icons, zero deleted GIF loaders).
  - Renders `<form id="fileupload" action="<ctx>/documentManager/documentUpload?method=executeUpload" method="POST" enctype="multipart/form-data">` with hidden inputs `#destination` (`name="destination"`), `#destFolder` (`name="destFolder"`), `#provider` (`name="provider"`), and `#queue` (`name="queue"`).
  - Renders interactive controls and localized `oscarResources` labels:
    - Page title / header: `inboxmanager.document.title`, `dms.addDocument.msgManageUploadDocument`, `dms.documentUpload.onlyPdf`.
    - `#destinationDrop` (`name="destinationDrop"`, label `dms.documentUploader.destination`): options `"pendingDocs"` (`inboxmanager.document.pendingDocs`) and `"incomingDocs"` (`inboxmanager.document.incomingDocs`). Changing destination syncs `#destination`, toggles `#providerDropDiv` vs `#destFolderDiv`, and POSTs `method=setUploadDestination&destination=...` to `<ctx>/documentManager/documentUpload`.
    - `#providerDrop` (`name="providerDrop"` inside `#providerDropDiv`, label `dms.documentUploader.sendToProvider`): `"0"` (`dms.documentUploader.none`) plus active providers (HTML-encoded). Changing syncs `#provider`.
    - `#queueDrop` (`name="queueDrop"`, label `dms.incomingDocs.queue`): queues (HTML-encoded). Changing syncs `#queue`.
    - `#destFolderDrop` (`name="destFolderDrop"` inside `#destFolderDiv`, label `dms.documentUploader.folder`): `"Fax"` (`dms.incomingDocs.fax`), `"Mail"` (`dms.incomingDocs.mail`), `"File"` (`dms.incomingDocs.file`), `"Refile"` (`dms.incomingDocs.refile`). Changing syncs `#destFolder` and POSTs `method=setUploadIncomingDocumentFolder&destFolder=...` to `<ctx>/documentManager/documentUpload`.
    - File input `<input type="file" id="fileInput" name="filedata" multiple accept=".pdf,application/pdf"/>`, Upload button `#btnUpload` (`dms.zadddocument.btnUpload` — required selector in `scripts/document-upload-playwright-checks.js`), Reset button `#btnReset` (`global.reset`), Add trigger (`global.btnAdd`), drag-and-drop area `#drop-area`, pending file table body `#fileList`, progress bar `#globalProgress`, error alert list `#msg`, and success alert list `#msgU`.
    - Per-file remove buttons show a visible icon (FontAwesome / inline SVG) and carry accessible `title` and `aria-label` from `REMOVE`.
  - **Upload XHR Contract:** Uploads queued PDF files sequentially using `XMLHttpRequest` (allowing CSRFGuard auto-injection of CSRF headers) with `FormData` keys `filedata`, `destination`, `destFolder`, `provider`, `queue`. Parses the 1-element JSON array response (handling both normal responses and `uploadRejected.jsp` error arrays), renders all messages and filenames via `textContent` (never `innerHTML`), surfaces non-2xx or malformed responses with `eform.errors.upload.failed`, rejects non-`.pdf` files client-side with `dms.documentUpload.onlyPdf`, and disables `#btnUpload` during active transfers.

### 4. Stored-Document Page Mutation Endpoint (`documentManager/SplitDocument`)

#### Operations (`method` form parameter)
- **`split`**: Creates a new PDF document from an ordered list of selected pages and visual rotation deltas without modifying the source PDF bytes.
- **`rotate90`**: Rotates all pages of the existing PDF document by +90 degrees clockwise in place.
- **`rotate180`**: Rotates all pages of the existing PDF document by +180 degrees in place.
- **`removeFirstPage`**: Removes page 1 from the existing PDF document in place (requires at least 2 pages).
- **Missing or unrecognized `method`**: HTTP `400` with `{"success":false,"accepted":false,"retryable":false,"error":"<non-empty fixed message>"}`.

#### Request Parameters
- `document`: Positive 32-bit integer document ID validated with `IncomingDocumentCapacityResponse.positiveId(...)`.
- `sourceRevision`: Exactly one request parameter value (`getParameterValues("sourceRevision").length == 1`) matching `StoredDocumentRevision.valid(...)` (64 lowercase hexadecimal characters representing the SHA-256 of the source PDF observed by the viewer).
- `queueID`: Optional target queue ID for `split`; defaults to `"1"` when absent or empty.
- `page` (required for `split`, repeatable): One or more comma-separated `<pageNo>,<rotationDegrees>` pairs where `pageNo` is a positive 32-bit integer (`>= 1`, no leading zeros/whitespace) and `rotationDegrees` is a signed 32-bit integer multiple of `90` (`rotationDegrees % 90 == 0`). Reject missing, malformed, overflow, out-of-range, or non-multiple-of-90 selections with HTTP `400`.

#### Exact HTTP Status & JSON Response Schema (`Cache-Control: no-store`, `Content-Type: application/json;charset=UTF-8`)

| Condition | HTTP Status | Extra Headers | Required JSON Payload Schema |
|---|---:|---|---|
| `split` committed & staged temp cleaned | `200` | — | `{"success":true,"accepted":true,"sourceRevision":"<sourceSha256>","newDocNum":<int>}` |
| `rotate90`/`rotate180`/`removeFirstPage` committed & staged temp cleaned | `200` | — | `{"success":true,"accepted":true,"sourceRevision":"<newSha256>","pageCount":<int>,"document":<int>}` |
| Non-POST HTTP verb | `405` | `Allow: POST` | `{"success":false,"accepted":false,"retryable":false,"error":"<non-empty fixed message>"}` |
| Unrecognized `method` | `400` | — | `{"success":false,"accepted":false,"retryable":false,"error":"<non-empty fixed message>"}` |
| Invalid `document`, invalid `page` selection, <1 page, <2 pages on `removeFirstPage`, page out of range | `400` | — | `{"success":false,"accepted":<postMutationFlag>,"retryable":false,"error":"<non-empty fixed message>"}` |
| Missing `_edoc` write, queue denied, patient lockout, `ALLOW_UPDATE_DOCUMENT_CONTENT` false on assigned doc, canonical file identity changed | `403` | — | `{"success":false,"accepted":<postMutationFlag>,"retryable":false,"error":"<non-empty fixed message>"}` |
| Document row missing or deleted (`status == 'D'`) or source file absent | `404` | — | `{"success":false,"accepted":<postMutationFlag>,"retryable":false,"error":"<non-empty fixed message>"}` |
| Missing/multi/invalid `sourceRevision` or SHA-256 mismatch BEFORE on-disk publication completes | `409` | — | `{"success":false,"accepted":false,"retryable":false,"sourceChanged":true,"error":"<non-empty fixed message>"}` |
| Capacity/concurrency busy refusal BEFORE on-disk publication completes | `503` | `Retry-After: 1` | `{"success":false,"accepted":false,"retryable":true,"error":"<non-empty fixed message>"}` |
| Unrecoverable `IOException`/`RuntimeException` BEFORE on-disk publication completes | `422` | — | `{"success":false,"accepted":false,"retryable":false,"error":"<non-empty fixed message>"}` |
| Any conflict, busy, I/O, or runtime failure AFTER on-disk publication has succeeded (including uncertain DB commit) | `500` | *(no `Retry-After`)* | `{"success":false,"accepted":true,"retryable":false,"error":"<non-empty fixed message>"}` |

### 5. `ViewSplit2Action` ViewModel, `Split.jsp`, `Splitclose.jsp`, `sorter.js` & `sorter.css` Contracts

- **`ViewSplit2Action` (`oscarMDS/ViewSplit`):**
  - Enforces `_lab` read (`"r"`), sets `Cache-Control: no-store`, parses positive integer `document` (returning HTTP `400` + `NONE` if malformed or `<= 0`), enforces `IncomingDocumentCapacityResponse.requireStoredDocumentReadAccess(SecurityInfoManager, LoggedInInfo, documentNo)` (setting HTTP `403` and rethrowing `SecurityException` on refusal).
  - Loads the `Document` entity via `DocumentDao.find(documentNo)` (preserving existing test mocks on `find(int)` — NOT `getDocument(String)`).
  - Treats `document == null || document.getStatus() == 'D'` as unavailable (`pageCount = 0`, `splitSourceRevision = ""`).
  - When `document != null && document.getStatus() != 'D' && document.getDocfilename() != null`, computes `splitSourceRevision` via `StoredDocumentRevision.forDocumentFile(docfilename)`; catches `IOException | SecurityException` gracefully, logs a generic warning, and yields `""`.
  - Exposes an immutable ViewModel request attribute carrying `documentId` (`String`), `pageCount` (`int`, `0` when unavailable or `numberofpages <= 0`), `splitSourceRevision` (`String`, `""` if unavailable), `queueID` (`String`, `""` if null), and `demoName` (`String`, `""` if null).
- **`Split.jsp` External DOM & Asset Contract (Required by `sorter.js`, `sorter.css`, `js/documentImageLoader.js`, `stored-document-mutations-playwright-checks.js`, and `legacy-document-image-check.js`):**
  - **Zero raw JSP scriptlets** (`<%`, `<%=`, `<%!`). Uses JSTL (`jakarta.tags.core`, `jakarta.tags.fmt`), `<carlos:encode>` / `${carlos:for*}`, `<csrf:tokenname/>` / `<csrf:tokenvalue/>`, and `<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">`.
  - Uses a clean, descriptive/localized page `<title>` and section headings (do NOT copy legacy titles or numbered placeholder headings).
  - Includes stylesheets `jquery-ui.theme-1.14.2.min.css` and `share/css/sorter.css`, and scripts `jquery-3.7.1.min.js`, `jquery-compat.js`, `jquery-ui-1.14.2.min.js`, `/WEB-INF/jsp/documentManager/documentMutationScripts.jspf`, `share/javascript/sorter.js`, and `js/documentImageLoader.js`.
  - **MUST NOT include deleted `share/javascript/jquery/jquery.rotate.1-1.js` and MUST NOT reference any `images/icons/*.png` legacy icon filenames.** All toolbar icons MUST use inline `<svg aria-hidden="true">` or bundled icon classes (FontAwesome / Bootstrap Icons) with clean, clear action labels (freshly phrased or localized).
  - Defines global `ctx` set to the JavaScript-encoded servlet context path before `sorter.js` loads.
  - Renders hidden CSRF token input `<input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>` and hidden inputs `#document_no`, `#splitSourceRevision`, `#queueID`, and `#demoName` with HTML-attribute-encoded values.
  - **Required Structural Nesting:**
    - `#mastercontainer` contains `#buildercontainer` and `#pickercontainer`.
    - `#buildercontainer` contains the target-pages heading, `#builderContainerWindow` (holding `<ul id="builder">`), and **`#pickertoolscontainer` nested inside `#buildercontainer`** (`#mastercontainer > #buildercontainer > #pickertoolscontainer`).
    - `#pickertoolscontainer` contains `<ul id="pickertools">` with toolbar items `#tool_add`, `#tool_remove`, `#tool_rotate`, `#tool_savecontinue`, and `#tool_done`.
    - `#pickercontainer` contains the source-pages heading and `#pickercontainerWindow` holding `<ul id="picker">`, with one `<li>` per page `1..pageCount` containing `<img class="page" alt="..." data-document-image-src="<ctx>/documentManager/ManageDocument?method=viewDocPage&doc_no=<urlEncodedDocId>&curPage=<i>"/>`.
  - When `splitSourceRevision` is empty, renders `<p role="alert"><fmt:message key="documentMutation.sourceUnavailable"/></p>`.
- **`Splitclose.jsp`:** Scriptlet-free close-and-reload page declaring `<html lang="${carlos:forHtmlAttribute(pageContext.request.locale.language)}">` that reloads `opener.location` when `opener` is non-null and calls `self.close()`.
- **`share/javascript/sorter.js` External Behavioral & Test Contract:**
  - Exposes global `window.popup(height, width, url, name)` (Playwright tests stub `window.popup = () => {}` during split submission), `splitSaveController` (Playwright asserts `splitSaveController.isLocked()`), and `selected` (Playwright checks `selected.length === 1 && selected[0].querySelector('span.num').textContent === '1'`).
  - Appends status element `#split-save-status` (`role="status"`, `aria-live="polite"`) and cancel button `#split-save-cancel` (`type="button"`, `hidden`) inside `#pickertoolscontainer`.
  - Wraps each `#picker img.page` in a selectable `<div rotate="0">` containing `<span class="num">1..N</span>` and a `.jog-control` overlay containing three inline-SVG or icon-font controls (move earlier in `#builder`, move later in `#builder`, rotate +90° clockwise) — **ZERO `images/icons/*.png` references**.
  - **Plugin-Free Preview Rotation & Zoom (Zero `jquery.rotate.1-1.js`):**
    - MUST NOT depend on deleted `jquery.rotate.1-1.js`.
    - On rotation (`#tool_rotate` or per-page rotate control), performs native browser 90°-clockwise rotation using the standard HTML5 Canvas 2D API (`createElement('canvas')`, `getContext('2d')`, `translate`/`rotate`/`drawImage`) at full decoded bitmap resolution (swapping `canvas.width` and `canvas.height` on 90°/270° turns), sets `canvas.angle` to the cumulative angle (`90`, `180`, `270`, `0`), updates the wrapper's `rotate` attribute (`(r + 90) % 360`), transfers decoded blob ownership via `window.CarlosDocumentImages.retain(previous, rotated)` so `data-document-image-blob` stays pinned and is never revoked prematurely, and keeps the rotated preview responsively contained inside its `<li>` without overlapping neighboring pages (verified by untouched `scripts/lib/legacy-document-image-check.js`).
    - On double-click of a page wrapper, opens a modal jQuery UI `.dialog(...)` zoom preview preserving rotated `<canvas>` pixels at full bitmap resolution and retaining blob ownership via `window.CarlosDocumentImages.retain(...)`, destroying and removing the cloned dialog element on close.
  - **Page Selection, Reordering & Split Submission:**
    - Single click selects a page (highlighting `.selected`); Shift-click adds to multi-selection. `#tool_add` moves selected page `<li>` items to `#builder`; `#tool_remove` moves selected `#builder` page `<li>` items back to `#picker`; jog prev/next buttons reorder a `#builder` page item relative to its siblings.
    - Integrates with `window.CarlosDocumentMutation.create(...)` and `window.CarlosDocumentMutationMessages` on `#tool_savecontinue`:
      - Ignores clicks while locked or when `#builder` has no pages.
      - Pins CSRF token (`input[name="CSRF-TOKEN"]`) and `#splitSourceRevision` (64 lowercase hex chars) at submission start; `beforeSend` verifies both still match the pinned values.
      - Posts `application/x-www-form-urlencoded` to `ctx + '/documentManager/SplitDocument'` with `credentials: 'same-origin'`, `redirect: 'error'`, header `CSRF-TOKEN`, and form params `page=<num>,<rotate>` (in `#builder` order), `method=split`, `document`, `queueID` (default `'1'`), `CSRF-TOKEN`, `sourceRevision`.
      - Accepts success only when `data.newDocNum` is a positive 32-bit safe integer (`1..2147483647`).
      - While locked (`state !== 'idle'`), sets `aria-disabled="true"` on `#pickertools li:not(#tool_done)`, blocks all selection/add/remove/rotate/reorder/save mutations, sets `aria-busy="true"` on `#builder` while `pending`/`waiting`, shows `#split-save-cancel` only while `waiting`, switches `#split-save-status` to `role="alert"` on rejection or uncertain outcomes, preserves `#builder` pages on `409`/rejection/`503` waiting/`500` uncertain, and on confirmed success clears `#builder`, clears selection, and opens `ctx + '/documentManager/ViewShowDocument?segmentID=' + documentId + '&demoName=' + encodeURIComponent($('#demoName').val()) + '&inWindow=true'` via `window.popup(...)`.
      - Connects `pagehide`/`pageshow` to `splitSaveController.hide()`/`show()` and registers a `beforeunload` confirmation guard while locked.
    - `#tool_done` asks for clean confirmation before closing the window (`window.close()`).
- **`share/css/sorter.css` External Contract:**
  - Styles the two-column flex split layout (`#mastercontainer`, `#buildercontainer`, `#builderContainerWindow`, `#pickercontainer`, `#pickercontainerWindow`), bottom fixed toolbar (`#mastercontainer #buildercontainer #pickertoolscontainer` and `ul#pickertools li`), disabled toolbar state (`#pickertools li[aria-disabled="true"]`), `#split-save-status`, responsive `img` and `canvas` containment inside `#picker` and `#builder` list items (`max-width: 100%; height: auto` with zero sibling overlap), page number overlay (`span.num`), hover/selected borders, inline-SVG `.jog-control` buttons, and `.ui-dialog` preview images/canvases using clean modern CSS (no obsolete browser vendor hacks).

---

## Behavioral Requirements

### 1. Document Upload Behavioral Invariants
1. **HTTP Verb Gate & Post-Verb Privilege Gate:**
   - Non-POST requests to `documentManager/documentUpload` MUST return HTTP `405` + `Allow: POST` (`NONE`) before checking privileges or invoking collaborators.
   - On POST requests, `_edoc` write privilege MUST be enforced before dispatching any `method` (including unknown methods).
2. **Multipart Binding Resilience & Guaranteed `try/finally` Temp Cleanup:**
   - `withUploadedFiles(List<UploadedFile>)` MUST validate each uploaded temp file via `PathValidationUtils.validateUploadContent(...)`. On `SecurityException`, catch the exception, log a generic warning without filenames or paths, and leave the file field `null` so the action returns a clean JSON error array rather than HTTP `500`.
   - Wrap the entire `execute()` dispatch in `try/finally` so every validated temporary upload file is removed via `File validated = PathValidationUtils.validateUpload(tempFile)` followed by `NioFileManager.deleteTempFile(validated.getAbsolutePath())` (passing the full path matching `NioFileManagerImpl.deleteTempFile`) on every exit path.
3. **Incoming Docs (`destination=incomingDocs`) Workflow:**
   - Isolate the basename using JDK `java.nio.file` / string handling (NEVER `FilenameUtils`), reject null/blank/`/`/`\`/`..`, replace whitespace with `_`, remove characters outside `[\p{L}\p{M}\p{N}._-]`, and validate via `PathValidationUtils.validatePathComponent(...)`.
   - Reject non-`.pdf` filenames (`Locale.ROOT` case-insensitive) with localized `dms.documentUpload.onlyPdf`.
   - Reject zero-byte files with localized `dms.addDocument.errorZeroSize` inside the 1-element JSON array.
   - Authorize target queue via `IncomingDocumentCapacityResponse.requireQueueAccess(...)`; return HTTP `403` JSON error array on `SecurityException`.
   - Resolve target directory via **`IncomingDocUtil.getAndCreateIncomingDocumentFilePath(queueId, destFolder)`** (preserving unmounted-directory safety) and validate the child path via `PathValidationUtils.validateGeneratedChildPath(...)`.
   - Write exclusively using `StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE` in `try-with-resources`; report `FileAlreadyExistsException` with the clean filename + localized `dms.documentUpload.alreadyExists`.
   - Store `preferredQueue` in the HTTP session as a **`String`** (trimmed positive integer string) only when `queue` parses as a valid positive integer; skip with a warning otherwise.
4. **Standard Upload Workflow (`destination != "incomingDocs"`):**
   - Validate original filename via `PathValidationUtils.validateFileName(...)` (returning `dms.error.invalidFilename` on `FileValidationException`).
   - **Pre-Write Queue Validation & Authorization:** Before writing any bytes to `DOCUMENT_DIR`:
     - If `queue` is `null`, blank, `"-1"`, or non-numeric: proceed without queue linking and clear `preferredQueue` from session after save.
     - If `queue` is numeric (other than `"-1"`): require a positive 32-bit integer (`> 0`, rejecting `0`, other negatives, and overflow before writing bytes) AND enforce `IncomingDocumentCapacityResponse.requireQueueAccess(...)` before writing bytes (returning HTTP `403` on denial).
   - Construct the document metadata record (`EDoc`) with authenticated provider as creator and responsible provider, bound `source`, status `'A'`, `yyyy-MM-dd` observation date, module `"demographic"`, moduleId `"-1"`, `docPublic = "0"`, and active program ID from `ProgramManager2.getCurrentProgramInDomain(...)` when present.
   - Reject zero-byte files with `dms.addDocument.errorZeroSize` in the 1-element JSON array.
   - **Collision-Safe Exclusive Write & Orphan Cleanup:** Validate the target path under `DOCUMENT_DIR` via `PathValidationUtils.validatePath(...)` before opening streams, write exclusively with `StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE`, and if `EDocUtil.addDocumentSQL(...)` fails or throws, delete the newly written file so no orphaned clinical file remains on disk.
   - **PHI-Safe Duplicate & I/O Handling:** On `FileAlreadyExistsException`, log ONLY a constant warning message (no filename, no path, no exception object) and return `dms.addDocument.errorDuplicate` in the JSON error array. For `.pdf` files (`Locale.ROOT`), set content type `"application/pdf"` and count pages via `EDocUtil.getPDFPageCount(...)`. On other I/O or DB failures, log via `LogSafe.exceptionTrace(e)` and return `dms.addDocument.errorNoWrite`.
   - **Post-Save Error Isolation:** Once the file write and `EDocUtil.addDocumentSQL` succeed (`docNo != null`), execute audit logging (`LogAction.addLog` with `LogConst.ADD`, `LogConst.CON_DOCUMENT`), optional provider inbox routing (`ProviderInboxRoutingDao.addToProviderInbox(providerId, docNo, "DOC")` when `provider` is non-null), and optional active queue linking (`QueueDocumentLinkDao.addActiveQueueDocumentLink(qid, did)` + session `preferredQueue` `String` update) inside an isolated `try/catch (Exception)`. Any post-save error logs an `ERROR` referencing `docNo` and STILL returns HTTP `200` `[{"name": ..., "size": ...}]` so users do not retry and create duplicate clinical documents.
5. **Upload Preferences (`setUploadDestination`, `setUploadIncomingDocumentFolder`):**
   - Derive the owning provider strictly from `LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo()`, ignoring any `user_no` parameter.
   - Only call `UserPropertyDAO.saveProp(...)` when the property is absent or its value changed.

### 2. Stored-Document Page Mutation Behavioral Invariants
1. **Triple Authorization & Lock-Scoped Verification:**
   - Enforce `_edoc` write, `IncomingDocumentCapacityResponse.requireRefileSourceAccess`, target-queue `IncomingDocumentCapacityResponse.requireQueueAccess` on `split`, `ALLOW_UPDATE_DOCUMENT_CONTENT` check for assigned documents, and per-patient `isAllowedAccessToPatientRecord` + `_edoc` write for every positive demographic linked via `CtlDocumentDao` or `PatientLabRoutingDao`:
     - before acquiring the document mutation lease / beginning PDF work;
     - after acquiring `IncomingDocumentMutationLock.Lease`; and
     - inside the isolated `REQUIRES_NEW` / `READ_COMMITTED` persistence transaction immediately after locking the document row via `documentDao.findForPageMutation(documentId)`.
2. **Assigned Document Opt-In Guard (`ALLOW_UPDATE_DOCUMENT_CONTENT`):** Read `CarlosProperties.getInstance().getBooleanProperty("ALLOW_UPDATE_DOCUMENT_CONTENT", "true")`. When absent or not `"true"`, refuse any document linked to a positive patient ID (`> 0`) in either `ctl_document` or `patientLabRouting` with HTTP `403`.
3. **Canonical File Identity & Optimistic Revision Guard:**
   - Coordinate preparation, cache invalidation, and persistence under `IncomingDocumentMutationLock.acquire(source, directory)`.
   - Verify the document row is non-null and not deleted (`status != 'D'`), verify the resolved canonical file matches `lease.source()` both under the lease and inside the locked transaction, and verify `StoredDocumentRevision.requireMatch(sourcePath, clientRevision)` both before PDF preparation and inside the transaction prior to on-disk publication.
4. **Bounded Disk-Backed PDF Preparation (PDFBox 3.x):**
   - Execute PDF preparation under bounded concurrency and configurable timeout/resource admission limits so excessive concurrent work fails fast with HTTP `503` + `Retry-After: 1` (`retryable: true`) prior to publication, and any timed-out worker cleans up its own staging files without ever publishing bytes or mutating DB rows.
   - Stage outputs inside a private owner-only (`0700`) temporary directory within `DOCUMENT_DIR` using owner-only (`0600`) staged files and PDFBox disk-backed stream caching (`IOUtils.createTempFileOnlyStreamCache()`), tolerating non-POSIX filesystems (`UnsupportedOperationException`) gracefully.
   - Call `setAllSecurityToBeRemoved(true)` on loaded PDFBox `PDDocument` instances so owner-password-protected clinical PDFs split and rotate cleanly without failing on save.
   - For `split`: preserve inherited page resources (`copy.setResources(original.getResources())`), support repeated page selections as independent copies, and apply each selection's rotation as a **visual delta** (`Math.floorMod(original.getRotation() + delta, 360)`).
   - For `rotate90`/`rotate180`/`removeFirstPage`: mutate the loaded `PDDocument` in place to preserve catalog/metadata/forms, normalize rotated page angles via `Math.floorMod(page.getRotation() + delta, 360)`, and require at least 2 pages for `removeFirstPage`.
5. **Pre-Publication Cache Invalidation:** For in-place mutations (`rotate90`, `rotate180`, `removeFirstPage`), invalidate every cached page image (`1..pageCount`) via `ManageDocument2Action.deleteCacheVersionChecked(document, page)` under the source lease **prior** to altering stored PDF bytes; if cache invalidation fails, refuse the mutation cleanly with zero disk modifications.
6. **Atomic Transactional Publication, Rollback & Uncertain-Commit Guarantees (`PROPAGATION_REQUIRES_NEW` + `ISOLATION_READ_COMMITTED`):**
   - Inside the `REQUIRES_NEW` / `READ_COMMITTED` transaction:
     - Lock the source row (`documentDao.findForPageMutation(documentId)`), re-verify non-deleted status, canonical file identity, authorization, and `StoredDocumentRevision.requireMatch(...)`, and ensure transaction synchronization is active before touching disk.
     - Publish atomically onto `DOCUMENT_DIR` (preserving POSIX owner/group/permissions on replacement where supported and refusing before replacement if POSIX metadata cannot be preserved; using atomic filesystem move/link without partial writes).
     - Record the post-publication state transition **strictly after** on-disk publication completes so pre-publication I/O errors return HTTP `422` (`accepted: false`) rather than false-positive HTTP `500` (`accepted: true`).
     - Update database state:
       - In-place replacement: update page count (`documentDao.updatePageCount(...)`), refresh `updatedatetime`, and merge via `documentDao.merge(...)`.
       - `split`: persist the new `EDoc` with its published filename, blank split-specific metadata (description/type/source blank rather than duplicating stale annotations), `docPublic = "0"`, `contentType = "application/pdf"`, source `programId`, and `Boolean.TRUE.equals(source.isRestrictToProgram())`; copy `ProviderInboxRouting` entries plus acting provider (`addToProviderInboxStrict`); link target active queue (`QueueDocumentLinkDao.addActiveQueueDocumentLink`); copy `ProviderLabRouting` linkage (`ProviderLabRouting.routeMagic`); copy deduplicated `PatientLabRouting` (`labType = "DOC"`); copy primary `CtlDocument` link (preserving `(module, moduleId, status)` via `CtlDocumentDao.merge(...)`) and all `"demographic"` `CtlDocument` links.
     - On confirmed pre-commit rollback (`STATUS_ROLLED_BACK` prior to commit phase): compensate on-disk publication (atomically restoring the prior file on replacement or deleting the newly published split file) and clear post-publication state.
     - On uncertain commit (`STATUS_UNKNOWN`, post-commit failure, or failed rollback restoration): preserve staging recovery artifacts, write an exclusive recovery marker inside the staging directory, log an `ERROR`, and respond HTTP `500` with `{"success":false,"accepted":true,"retryable":false,"error":"<non-empty fixed message>"}`.
     - On confirmed commit (`STATUS_COMMITTED`): clean up temporary staging files **before** emitting HTTP `200` so cleanup errors are not masked; if `response.isCommitted()` on a write error, propagate `IOException`.

---

## Security & Privacy

1. **Path Traversal & Upload Boundary Hardening:**
   - All uploaded temp files MUST pass `PathValidationUtils.validateUploadContent` (during binding) and `PathValidationUtils.validateUpload` (before reading/deleting).
   - All filenames MUST pass `PathValidationUtils.validateFileName` (standard uploads) or `PathValidationUtils.validatePathComponent` + `PathValidationUtils.validateGeneratedChildPath` (incoming docs), and all directories MUST pass `PathValidationUtils.validatePath` / `IncomingDocUtil.getAndCreateIncomingDocumentFilePath` / `PathValidationUtils.validateConfiguredDirectory` (SpotBugs `PATH_TRAVERSAL_IN` clean).
   - Never use `org.apache.commons.io.FilenameUtils`.
   - Do NOT annotate `File` upload setters with `@StrutsParameter` when bound via `UploadedFilesAware`; ensure the upload action validates uploads through `PathValidationUtils` so upload binding security checks pass.
2. **PHI Protection in Logs & Responses:**
   - NEVER log client-supplied filenames, full filesystem paths, or `FileAlreadyExistsException` messages.
   - Sanitize any logged error metadata via `LogSafe.sanitize(...)` / `LogSafe.exceptionTrace(...)`.
   - Return fixed or localized `oscarResources` messages in JSON error payloads — never raw exception details or paths.
3. **Authorization & CSRF:**
   - Mutating endpoints (`documentManager/documentUpload`, `documentManager/SplitDocument`) are strictly `POST`-only (`405` + `Allow: POST` on other verbs).
   - Upload preferences always use the authenticated session provider, never client-supplied `user_no`.
   - Stored-document mutations enforce triple authorization across `ctl_document`, `patientLabRouting`, queue privileges, and `ALLOW_UPDATE_DOCUMENT_CONTENT`.
   - `sorter.js` pins both the form field and `CSRF-TOKEN` header on `SplitDocument` POSTs and refuses stale-token retries.
4. **XSS, CSP & Response Caching:**
   - `documentUploader.jsp`, `Split.jsp`, and `Splitclose.jsp` contain **0 raw scriptlets**, declare `<html lang>`, and encode every dynamic value via `<carlos:encode>` / `${carlos:for*}`.
   - `documentUploader.jsp` and `sorter.js` build dynamic UI nodes strictly with safe DOM APIs (`createElement`, `createElementNS`, `textContent`) — zero `innerHTML` with user/server strings.
   - `ViewSplit2Action` and `documentManager/SplitDocument` emit `Cache-Control: no-store`.
   - Private PDF staging directories use owner-only (`0700`) permissions and staged files use owner-only (`0600`) permissions where supported.

---

## Acceptance Criteria

1. **Clean Compilation, Static Analysis & Zero Deleted Assets:**
   - Compiles cleanly on Java 25 (`mvn -o test-compile` and `mvn -o compile -Pjspc`), passes Checkstyle, SpotBugs (`PATH_TRAVERSAL_IN` clean), PMD, `check-jsp-directives.py`, `check-encoder-null-safety.sh`, and `check-security-exception-message-convention.sh`, with **0 raw scriptlets** in `documentUploader.jsp`, `Split.jsp`, and `Splitclose.jsp`.
   - Zero references anywhere in `documentUploader.jsp`, `Split.jsp`, `Splitclose.jsp`, `sorter.js`, or `sorter.css` to deleted `jquery.rotate.1-1.js`, `images/icons/*.png`, or `DMSLoader.gif`/`loader.gif`.
2. **Black-Box Characterization Parity:** `Batch6aCharacterizationTest` passes 100%, verifying `documentManager/ViewDocumentUploader`, `documentManager/documentUpload`, `documentManager/SplitDocument`, and `oscarMDS/ViewSplit` contracts without referencing any banned Tier C identifiers.
3. **Fresh JUnit 5 BDD Test Coverage:** Role B delivers comprehensive unit and persistence integration tests covering:
   - `documentManager/ViewDocumentUploader` `_edoc w` enforcement, active providers, queue list, session `preferredQueue` fallback, saved `UserProperty` destination/folder defaults, and rendered 0-scriptlet `documentUploader.jsp` DOM/i18n/form-field contracts.
   - Upload POST-only 405, POST `_edoc w` before dispatch, unknown method 400, preference allowlists (`pendingDocs`/`incomingDocs`, `Fax`/`Mail`/`File`/`Refile`), ignored `user_no`, `UploadedFilesAware` `SecurityException` handling, zero-byte JSON error arrays, `IncomingDocUtil.getAndCreateIncomingDocumentFilePath` usage, numeric queue validation + `requireQueueAccess` before byte writes (403 on denial; blank/`"-1"`/non-numeric skips queue linking), exclusive `CREATE_NEW` collision + PHI-safe logging, orphan file cleanup on `addDocumentSQL` failure, post-save error isolation, `try/finally` temp cleanup with full absolute path, and `preferredQueue` stored as `String`.
   - Split/rotate/removeFirstPage POST-only 405, unknown method 400, `REQUIRES_NEW`/`ISOLATION_READ_COMMITTED` lock-scoped authz + revision verification + atomic disk publication + post-publication state transition + rollback compensation + uncertain-commit `500`/`accepted:true` + staging cleanup before `200`, `ALLOW_UPDATE_DOCUMENT_CONTENT=false` refusal, canonical identity drift refusal, `StoredDocumentRevision` 409 pre-publication vs 500 post-publication, busy 503 + `Retry-After: 1`, 404 on missing/deleted doc, owner-encrypted PDF handling (`setAllSecurityToBeRemoved(true)`), `Math.floorMod(delta, 360)` visual rotation delta, non-POSIX safe permissions, and pre-publication cache invalidation.
   - `ViewSplit2Action` ViewModel population using `DocumentDao.find(int)` and treating `document == null || document.getStatus() == 'D'` as unavailable, plus rendered `Split.jsp` nesting (`#mastercontainer > #buildercontainer > #pickertoolscontainer`) and zero legacy icon/plugin references.
4. **Browser & E2E Compatibility:** All Batch 6a Playwright suites (`document-upload`, `document-format-matrix`, `document-pagination` [including `scripts/lib/legacy-document-image-check.js`], `document-queue-identity`, `document-refile-combine`, `double-submit-document`, `stored-document-mutations`, `encoder-null-document-review`, `get-reject-inbox-queue`) pass cleanly after Phase C wiring.
