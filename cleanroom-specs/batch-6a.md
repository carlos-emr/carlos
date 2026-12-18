# Track 1 Batch 6a Specification: Document Upload, Stored-Document Page Mutations & Split UI

- **Status:** Role A Clean-Room v2 Specification (Frozen for Role B Implementation)
- **Target Branch:** `release/2026.08`
- **Architecture Standard:** CARLOS MVC + Java 25 (`<release>25</release>`) + Struts 7 + Spring 7 + Hibernate 7 + Tomcat 11 (`docs/architecture/mvc.md`, `docs/architecture/layer-names.md`, `docs/architecture/library-conventions.md`, `docs/JSP-REFACTORING-GUIDE.md`)

---

## Scope & Purpose

This specification defines the complete external contracts, observable behaviors, concurrency and persistence invariants, security controls, and acceptance criteria for **Track 1 Batch 6a**:

1. **Document Upload & Upload Preference Endpoint** mapped to external Struts 7 action `documentManager/documentUpload` (replacing the legacy upload action with a fresh CARLOS MVC `*2Action` and supporting Spring `@Service` collaborator(s)).
2. **Stored-Document Page Split & In-Place Mutation Endpoint** mapped to external Struts 7 action `documentManager/SplitDocument` (replacing the legacy split action and PDF staging helper with a fresh CARLOS MVC `*2Action` and dedicated disk-backed PDF preparation/publication service).
3. **PDF Sorter ViewModel & Scriptlet-Free Split Pages** — extending the existing non-target gate [`ViewSplit2Action`](file:///home/antigravity/carlos-emr/carlos/src/main/java/io/github/carlos_emr/carlos/mds/gate/ViewSplit2Action.java) with an immutable Java 25 `record` ViewModel so `/WEB-INF/jsp/oscarMDS/Split.jsp` and `/WEB-INF/jsp/oscarMDS/Splitclose.jsp` render with **zero raw JSP scriptlets** while preserving 100% compatibility with the untouched client assets (`share/javascript/sorter.js`, `share/css/sorter.css`, `js/documentImageLoader.js`, and `WEB-INF/jsp/documentManager/documentMutationScripts.jspf`).

All new Java types in this batch MUST use fresh, descriptive CARLOS MVC role names (`*2Action`, `*Service`, `*Persister`, `*ViewModel`, `*Command`, etc.) following `docs/architecture/layer-names.md` and Struts 7 DI Pattern 1 (`@Component` + `@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)`) or Pattern 2 (single parameterized constructor only, `transient` collaborators, no no-arg constructor). Legacy `*Helper`, `*Utils`, `*Obj`, `*Bean`, or `*Handler` suffixes are forbidden on new internal classes.

---

## External Contracts

### 1. Struts 7 Action Mappings (`struts-document.xml`, package `document`, namespace `/`)

| Action Name (Tier A) | HTTP Method | Results | Response Type |
|---|---|---|---|
| `documentManager/documentUpload` | `POST` only | `input` → `/WEB-INF/jsp/documentManager/uploadRejected.jsp`; action writes directly and returns `NONE`/`null` on all handled paths | `application/json` (UTF-8), 1-element JSON array; `null`/empty body on preference saves |
| `documentManager/SplitDocument` | `POST` only | `success` → `/WEB-INF/jsp/oscarMDS/Splitclose.jsp`; action writes directly and returns `NONE` on all API paths | `application/json;charset=UTF-8` with `Cache-Control: no-store` |
| `oscarMDS/ViewSplit` | `GET`/`HEAD` (not method-restricted) | `success` → `/WEB-INF/jsp/oscarMDS/Split.jsp` | `text/html` with `Cache-Control: no-store` |

### 2. Document Upload Endpoint (`documentManager/documentUpload`)

#### Operations (`method` query/form parameter)
- **`setUploadDestination`**: Persists the authenticated user's preferred upload destination (`UserProperty.UPLOAD_DOCUMENT_DESTINATION`).
  - Parameters: `destination` (must be exactly `UserProperty.PENDINGDOCS` [`"pendingDocs"`] or `UserProperty.INCOMINGDOCS` [`"incomingDocs"`]). Any client-supplied `user_no` parameter MUST be ignored.
  - Responses: HTTP `200` with empty body on success; HTTP `400` (`NONE`) on invalid/missing `destination`; HTTP `405` (`Allow: POST`) on non-POST; `SecurityException("missing required sec object (_edoc)")` when unauthenticated or lacking `_edoc` write privilege.
- **`setUploadIncomingDocumentFolder`**: Persists the authenticated user's preferred incoming folder (`UserProperty.UPLOAD_INCOMING_DOCUMENT_FOLDER`).
  - Parameters: `destFolder` (must be in the exact allowlist `{"Fax", "Mail", "File", "Refile"}`). Any client-supplied `user_no` parameter MUST be ignored.
  - Responses: HTTP `200` with empty body on success; HTTP `400` (`NONE`) on invalid/missing `destFolder`; HTTP `405` (`Allow: POST`) on non-POST; `SecurityException("missing required sec object (_edoc)")` when unauthorized.
- **`executeUpload`** (or missing/blank `method`): Processes a multipart document upload via Struts 7 `org.apache.struts2.action.UploadedFilesAware`.
  - Multipart parts: `filedata` (primary uploaded file, capturing content `File`, `originalName`, and `contentType`) and `docFile` (secondary legacy part name, validated identically).
  - Additional request/action parameters: `destination` (`"incomingDocs"` vs standard pending upload), `queue` (queue ID string), `destFolder` (incoming folder name), `provider` (provider number to route standard uploads to, e.g. `"0"` for unassigned), `source` (optional upload source metadata bound via `@StrutsParameter`), plus optional form fields (`function`, `functionId`, `docType`, `docDesc`, `docCreator`, `responsibleId`, `mode`, `docPublic`, `observationDate`, `reviewerId`, `reviewDateTime`, `reviewDoc`, `html`).
  - Response JSON schema (HTTP `200`, `Content-Type: application/json`, UTF-8, **always a 1-element JSON array**):
    - Success: `[{"name": "<string>", "size": <long>}]`
    - Failure: `[{"error": "<string>"}]`
- **Any other non-blank `method` value**: HTTP `400 Bad Request` (`NONE`).

### 3. Stored-Document Page Mutation Endpoint (`documentManager/SplitDocument`)

#### Operations (`method` form parameter)
- **`split`**: Creates a new PDF document from an ordered list of selected pages and visual rotation deltas without modifying the source PDF bytes.
- **`rotate90`**: Rotates all pages of the existing PDF document by +90 degrees clockwise in place.
- **`rotate180`**: Rotates all pages of the existing PDF document by +180 degrees in place.
- **`removeFirstPage`**: Removes page 1 from the existing PDF document in place (requires at least 2 pages).
- **Missing or unrecognized `method`**: HTTP `400` with `{"success":false,"accepted":false,"retryable":false,"error":"Unknown document operation"}`.

#### Request Parameters
- `document`: Positive 32-bit integer document ID validated with `IncomingDocumentCapacityResponse.positiveId(...)`.
- `sourceRevision`: Exactly one request parameter value (`getParameterValues("sourceRevision").length == 1`) matching `StoredDocumentRevision.valid(...)` (64 lowercase hexadecimal characters, SHA-256 of the source PDF observed by the viewer).
- `queueID`: Optional target queue ID for `split`; defaults to `"1"` when absent or empty.
- `page` (required for `split`, repeatable): One or more strings formatted `<pageNo>,<rotationDegrees>` matching `[1-9][0-9]{0,9},-?[0-9]{1,10}` where `pageNo >= 1` and `rotationDegrees % 90 == 0`.

#### Exact HTTP Status & JSON Response Matrix (`Cache-Control: no-store`, `Content-Type: application/json;charset=UTF-8`)

| Condition | HTTP Status | Extra Headers | Exact JSON Payload Shape |
|---|---:|---|---|
| `split` committed & staged temp cleaned | `200` | — | `{"success":true,"accepted":true,"sourceRevision":"<observedSha256>","newDocNum":<int>}` |
| `rotate90`/`rotate180`/`removeFirstPage` committed & staged temp cleaned | `200` | — | `{"success":true,"accepted":true,"sourceRevision":"<newSha256>","pageCount":<int>,"document":<int>}` |
| Non-POST HTTP verb | `405` | `Allow: POST` | `{"success":false,"accepted":false,"retryable":false,"error":"Document changes require POST"}` |
| Unrecognized `method` | `400` | — | `{"success":false,"accepted":false,"retryable":false,"error":"Unknown document operation"}` |
| Invalid `document`, invalid `page` selection, <1 page, <2 pages on `removeFirstPage`, page out of range | `400` | — | `{"success":false,"accepted":<mutationStarted>,"retryable":false,"error":"Invalid document or page selection"}` |
| Missing `_edoc` write, queue denied, patient lockout, `ALLOW_UPDATE_DOCUMENT_CONTENT` false on assigned doc, canonical file identity changed | `403` | — | `{"success":false,"accepted":<mutationStarted>,"retryable":false,"error":"Document access denied"}` |
| Document row missing or deleted (`status == 'D'`) or source file absent | `404` | — | `{"success":false,"accepted":<mutationStarted>,"retryable":false,"error":"Document is no longer available"}` |
| Missing/multi/invalid `sourceRevision` or SHA-256 mismatch BEFORE mutation starts | `409` | — | `{"success":false,"accepted":false,"retryable":false,"sourceChanged":true,"error":"The document changed. Refresh it before submitting a new selection."}` |
| `BoundedPdfTask.BusyException` BEFORE mutation starts | `503` | `Retry-After: 1` | `{"success":false,"accepted":false,"retryable":true,"error":"Document server is busy; waiting is safe"}` |
| Unrecoverable `IOException`/`RuntimeException` BEFORE mutation starts | `422` | — | `{"success":false,"accepted":false,"retryable":false,"error":"Document could not be changed"}` |
| Any conflict, busy, I/O, or runtime failure AFTER `mutationStarted == true` (including uncertain DB commit) | `500` | *(no `Retry-After`)* | `{"success":false,"accepted":true,"retryable":false,"error":"Document outcome is unconfirmed; do not submit again"}` |

### 4. `ViewSplit2Action` ViewModel & `Split.jsp` / `Splitclose.jsp` DOM Contract

- **`ViewSplit2Action`** (`oscarMDS/ViewSplit`):
  - Enforces `_lab` read (`"r"`), sets `Cache-Control: no-store`, parses positive integer `document` (returning HTTP `400` + `NONE` if malformed or `<= 0`), enforces `IncomingDocumentCapacityResponse.requireStoredDocumentReadAccess(securityInfoManager, loggedInInfo, documentNo)` (setting HTTP `403` and rethrowing `SecurityException` on refusal).
  - Loads the `Document` entity via `DocumentDao.find(documentNo)` (preserving existing test mocks on `find(int)` — NOT `getDocument(String)`).
  - Computes `splitSourceRevision` via `StoredDocumentRevision.forDocumentFile(docfilename)` when `document != null && document.getDocfilename() != null`; catches `IOException | SecurityException` gracefully, logs a generic warning, and yields `""` for `splitSourceRevision`.
  - Exposes an immutable ViewModel request attribute (e.g., `splitViewModel`) carrying:
    - `documentId` (String)
    - `pageCount` (int, `0` when `document == null` or `numberofpages <= 0`)
    - `splitSourceRevision` (String, `""` if unavailable)
    - `queueID` (String, `""` if null)
    - `demoName` (String, `""` if null)
- **`Split.jsp` DOM & JS Globals Contract (Required by untouched `share/javascript/sorter.js` and `share/css/sorter.css`):**
  - Zero raw JSP scriptlets (`<% ... %>` / `<%= ... %>`). Uses JSTL (`jakarta.tags.core`, `jakarta.tags.fmt`), `<carlos:encode>` / `${carlos:for*}`, and `<csrf:tokenname/>` / `<csrf:tokenvalue/>`.
  - Includes stylesheets `jquery-ui.theme-1.14.2.min.css`, `share/css/sorter.css` and scripts `jquery-3.7.1.min.js`, `jquery-compat.js`, `jquery-ui-1.14.2.min.js`, `share/javascript/jquery/jquery.rotate.1-1.js`, `/WEB-INF/jsp/documentManager/documentMutationScripts.jspf`, `share/javascript/sorter.js`, and `js/documentImageLoader.js`.
  - Defines global `ctx` set to the JavaScript-encoded servlet context path before `sorter.js` loads.
  - Renders hidden CSRF token input `<input type="hidden" name="<csrf:tokenname/>" value="<csrf:tokenvalue/>"/>`.
  - Renders `#mastercontainer`, `#buildercontainer` (`<h2>Document 2</h2>`, `#builderContainerWindow`, `<ul id="builder">`), `#pickertoolscontainer` with `<ul id="pickertools">` containing `#tool_add`, `#tool_remove`, `#tool_rotate`, `#tool_savecontinue`, `#tool_done`, and `#pickercontainer` (`<h2>Document 1</h2>`, `#pickercontainerWindow`, `<ul id="picker">`).
  - Renders one `<li>` per page `1..pageCount` with `<img class="page" alt="Document page <i/>" data-document-image-src="<ctx>/documentManager/ManageDocument?method=viewDocPage&doc_no=<urlEncodedDocId>&curPage=<i/>"/>`.
  - Renders hidden inputs `#document_no`, `#splitSourceRevision`, `#queueID`, and `#demoName` with HTML-attribute-encoded values.
  - When `splitSourceRevision` is empty, renders `<p role="alert"><fmt:message key="documentMutation.sourceUnavailable"/></p>`.
- **`Splitclose.jsp`:** Scriptlet-free close-and-reload fragment that reloads `opener.location` (guarding for non-null `opener`) and invokes `self.close()`.

---

## Behavioral Requirements

### 1. Document Upload Behavioral Invariants
1. **HTTP Verb Gate First:** Non-POST requests to `documentManager/documentUpload` MUST be rejected with HTTP `405` + `Allow: POST` before checking privileges or invoking any collaborator.
2. **Multipart Binding Resilience:** `withUploadedFiles(List<UploadedFile>)` MUST validate each uploaded temp file via `PathValidationUtils.validateUploadContent(...)`. On `SecurityException`, it MUST catch the exception, log a generic warning without filenames/paths, and set the corresponding file field to `null` so the upload handler returns the JSON array error instead of an unhandled HTTP 500.
3. **Temp File Cleanup Guarantee:** Every validated temporary upload file MUST be deleted via `PathValidationUtils.validateUpload(...)` followed by `NioFileManager.deleteTempFile(...)` in a `finally` block covering every success and failure path.
4. **Incoming Docs (`destination=incomingDocs`) Workflow:**
   - Filename sanitization MUST NOT rely on `FilenameUtils`; use JDK `java.nio.file` / string parsing to isolate the filename component, reject null/blank/`/`/`\`/`..`, normalize whitespace to `_`, strip characters outside `[\p{L}\p{M}\p{N}._-]`, and validate via `PathValidationUtils.validatePathComponent(safeName, "incoming PDF filename")`.
   - Reject non-`.pdf` filenames (`Locale.ROOT` case-insensitive) with `dms.documentUpload.onlyPdf`.
   - Reject zero-byte files with `dms.addDocument.errorZeroSize` inside the 1-element JSON array (never throwing past JSON serialization).
   - Authorize target queue via `IncomingDocumentCapacityResponse.requireQueueAccess(...)`.
   - Resolve incoming directory via `PathValidationUtils.resolveConfiguredDirectory(...)` and child via `PathValidationUtils.validateGeneratedChildPath(...)`.
   - Write using `StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE` in `try-with-resources`; report `FileAlreadyExistsException` as `sanitizedFileName + " " + dms.documentUpload.alreadyExists`.
   - Store `preferredQueue` in the HTTP session ONLY when `queue` parses as a valid integer (`Integer.parseInt(queueId.trim())`); skip with a warning on non-numeric values.
5. **Standard Upload Workflow (`destination != "incomingDocs"`):**
   - Validate original filename via `PathValidationUtils.validateFileName(...)` (returning `dms.error.invalidFilename` on `FileValidationException`).
   - Build `EDoc` with session `"user"` as creator and responsible provider, bound `source`, status `'A'`, `yyyy-MM-dd` observation date, module `"demographic"`, moduleId `"-1"`, `docPublic = "0"`, and active program ID from `ProgramManager2.getCurrentProgramInDomain(...)` when present.
   - Reject zero-byte files with `dms.addDocument.errorZeroSize` in the 1-element JSON array.
   - **Collision-Safe Exclusive Write (`CREATE_NEW`):** Resolve destination path inside `DOCUMENT_DIR` via `PathValidationUtils.validatePath(fileName, baseDir)` *before* opening the source stream, and copy bytes inside a single `try-with-resources` opening the target with `StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE`. Two same-named uploads within the same second MUST fail closed with `FileAlreadyExistsException` rather than silently overwriting another patient's document bytes.
   - **PHI-Safe Duplicate Error Handling:** When `FileAlreadyExistsException` occurs, log ONLY a constant warning message with NO filename and NO exception object (whose message contains the destination path/filename), and return `dms.addDocument.errorDuplicate` in the JSON error array.
   - For `.pdf` files (checked via `Locale.ROOT`), set content type to `"application/pdf"` and compute page count via `EDocUtil.getPDFPageCount(filePath)`.
   - Persist via `EDocUtil.addDocumentSQL(newDoc)`. Any other I/O or DB exception during file write or SQL insert logs `LogSafe.exceptionTrace(e)` and returns `dms.addDocument.errorNoWrite`.
   - **Post-Save Error Isolation:** Once the file write and `EDocUtil.addDocumentSQL` succeed (`doc_no != null`), audit logging (`LogAction.addLog` with `LogConst.ADD`, `LogConst.CON_DOCUMENT`), optional provider inbox routing (`ProviderInboxRoutingDao.addToProviderInbox(providerId, docNo, "DOC")` when `provider` param is non-null), and optional active queue link (`QueueDocumentLinkDao.addActiveQueueDocumentLink(qid, did)` + `preferredQueue` session update when `queue` param is non-null, not `"-1"`, and matches `\d+`; non-digit removes `preferredQueue`) MUST execute inside an isolated `try/catch (Exception)`. Any failure in these post-save side effects MUST log an `ERROR` referencing `doc_no` for reconciliation and **MUST STILL return the success JSON `[{"name": ..., "size": ...}]`** so clinicians do not retry and create duplicate clinical documents.
6. **Upload Preferences (`setUploadDestination`, `setUploadIncomingDocumentFolder`):**
   - Always derive the owning provider from `LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo()`, ignoring any `user_no` request parameter.
   - Only call `UserPropertyDAO.saveProp(...)` if the property row did not exist or its value changed.

### 2. Stored-Document Page Mutation Behavioral Invariants
1. **Triple Authorization:** Authorization (`_edoc` write, `IncomingDocumentCapacityResponse.requireRefileSourceAccess`, `ALLOW_UPDATE_DOCUMENT_CONTENT` check for assigned documents, and per-patient `isAllowedAccessToPatientRecord` + `_edoc` write for every positive demographic linked via `CtlDocumentDao` or `PatientLabRoutingDao`) MUST run:
   - (a) before acquiring the mutation lease / starting PDF work;
   - (b) after acquiring `IncomingDocumentMutationLock.Lease`; and
   - (c) inside the `PROPAGATION_REQUIRES_NEW` / `ISOLATION_READ_COMMITTED` persistence transaction.
2. **Assigned Document Opt-In Guard (`ALLOW_UPDATE_DOCUMENT_CONTENT`):** Read `CarlosProperties.getInstance().getBooleanProperty("ALLOW_UPDATE_DOCUMENT_CONTENT", "true")`. When absent or not `"true"`, any document linked to a positive patient ID (`> 0`) in either `ctl_document` or `patientLabRouting` MUST be refused with HTTP `403`.
3. **Canonical File Identity & Optimistic Revision Guard:**
   - Acquire `IncomingDocumentMutationLock.acquire(source, directory)` around preparation, cache invalidation, and persistence.
   - Re-load the `Document` under the lease (checking `status != 'D'`) and verify the resolved canonical file matches `lease.source()`. Re-verify canonical file identity inside the transaction using `documentDao.findForPageMutation(sourceNo)`.
   - Verify `StoredDocumentRevision.requireMatch(sourcePath, observedRevision)` BOTH under the lease before PDF preparation AND inside the transaction immediately before publication.
4. **Bounded Disk-Backed PDF Preparation:**
   - Execute PDF work inside `BoundedPdfTask.runWithin(60, "stored-document-pages", ...)` with a closed-on-timeout handoff that cleans up abandoned staging files and never allows a timed-out worker to publish or mutate DB rows.
   - Stage in a private `0700` temp directory inside `DOCUMENT_DIR` with a `0600` output PDF using PDFBox `IOUtils.createTempFileOnlyStreamCache()`.
   - For `split`: preserve inherited page resources (`copy.setResources(original.getResources())`), support repeated page selections as independent copies, and apply each selection's rotation as a **visual delta** (`Math.floorMod(original.getRotation() + selection.rotation(), 360)`).
   - For `rotate90`/`rotate180`/`removeFirstPage`: mutate the loaded `PDDocument` in place to retain document catalog, metadata, and forms; require `originalPageCount >= 2` for `removeFirstPage`.
5. **Cache Invalidation Ordering:** For in-place mutations (`rotate90`, `rotate180`, `removeFirstPage`), invalidate page caches `1..originalPageCount` via `ManageDocument2Action.deleteCacheVersionChecked(document, page)` under the source lease **BEFORE** replacing the PDF bytes. Any cache deletion failure MUST refuse the mutation before changing stored bytes.
6. **Atomic Publication & Rollback / Uncertain-Commit Safety:**
   - Register a `TransactionSynchronization` inside the `REQUIRES_NEW` / `READ_COMMITTED` transaction.
   - For in-place replacement: preserve target POSIX owner, group, and permissions (refuse before replacement if attributes cannot be preserved); create `original.pdf` and `published.pdf` hard links inside the private staging directory; replace via `Files.move(preparedPdf, target, ATOMIC_MOVE, REPLACE_EXISTING)` with zero non-atomic fallback; update page count via `documentDao.updatePageCount(sourceNo, pageCount)`.
   - For split: create `split-<UUID>.pdf` in `DOCUMENT_DIR` via `Files.createLink(target, preparedPdf)`; persist the new `EDoc` with its exact published filename (overwriting the auto-generated filename from `EDoc`'s constructor), `docPublic="0"`, `contentType="application/pdf"`, `source.getProgramId()`, and `Boolean.TRUE.equals(source.isRestrictToProgram())`; copy all `ProviderInboxRoutingDao` routings plus acting provider via `addToProviderInboxStrict`; link active queue via `QueueDocumentLinkDao.addActiveQueueDocumentLink(queue, newNo)`; copy first `ProviderLabRoutingDao` routing via `ProviderLabRouting.routeMagic` when present; copy deduplicated `PatientLabRouting` rows (`labType="DOC"`); copy primary `CtlDocument` link (preserving module/moduleId/status) and all `"demographic"` `CtlDocument` links.
   - On confirmed pre-commit rollback (`STATUS_ROLLED_BACK && !commitStarted`): verify published inode matches (`Files.isSameFile`), atomically move `original.pdf` back (replacement) or delete `target` (split), and clear `mutationStarted`.
   - On uncertain commit (`commitStarted` or `STATUS_UNKNOWN` or rollback failure): set `uncertain = true`, retain the staging directory, write `recovery.txt` (`StandardOpenOption.CREATE_NEW`) with target filename and replacement flag, log an `ERROR`, and respond HTTP `500` with `{"success":false,"accepted":true,"retryable":false,"error":"Document outcome is unconfirmed; do not submit again"}`.
   - On confirmed commit: invoke staging cleanup (`close()`) **BEFORE** writing HTTP `200` so cleanup failures are surfaced rather than masked behind a 200 response. If `response.isCommitted()` on a write failure, propagate `IOException`.

---

## Security & Privacy

1. **Path Traversal & Upload Boundary Hardening:**
   - All uploaded temp files MUST pass `PathValidationUtils.validateUploadContent` (during binding) and `PathValidationUtils.validateUpload` (before reading/deleting).
   - All filenames MUST pass `PathValidationUtils.validateFileName` (standard uploads) or `PathValidationUtils.validatePathComponent` + `PathValidationUtils.validateGeneratedChildPath` (incoming docs), and all destination directories MUST pass `PathValidationUtils.validatePath` / `PathValidationUtils.validateConfiguredDirectory` / `PathValidationUtils.resolveConfiguredDirectory`.
   - Never use `org.apache.commons.io.FilenameUtils`.
   - Do NOT annotate `File` upload setters with `@StrutsParameter` if bound via `UploadedFilesAware`; ensure the upload action class invokes `PathValidationUtils.validateUploadContent`/`validateUpload` AND `PathValidationUtils.validateFileName`/`validateStrictFileName` in its validation path so upload binding security policy checks pass.
2. **PHI Protection in Logs & Responses:**
   - NEVER log client-supplied filenames, full filesystem paths, or `FileAlreadyExistsException` messages (which include the destination filename).
   - Sanitize any logged error metadata via `LogSafe.sanitize(...)` / `LogSafe.exceptionTrace(...)`.
   - Return fixed or localized `oscarResources` messages in JSON error payloads — never raw exception stack traces or filesystem paths.
3. **Authorization & CSRF:**
   - All mutating endpoints (`documentManager/documentUpload`, `documentManager/SplitDocument`) are strictly `POST`-only (`405` + `Allow: POST` on GET/HEAD/PUT/DELETE) so CSRFGuard protection cannot be bypassed via GET links.
   - Preference updates derive provider identity strictly from the authenticated session (`LoggedInInfo`), never from client parameters.
   - Stored-document mutations enforce triple patient/queue/document authorization across both `ctl_document` and `patientLabRouting` links plus `ALLOW_UPDATE_DOCUMENT_CONTENT` opt-in.
4. **XSS & Response Caching:**
   - `Split.jsp` encodes every dynamic attribute, HTML text node, URL parameter, and JavaScript string with `<carlos:encode>` / `${carlos:for*}` and contains zero raw scriptlets.
   - `ViewSplit2Action` and `documentManager/SplitDocument` emit `Cache-Control: no-store` on all responses.
   - Private PDF staging directories use `0700` permissions and staged files use `0600` permissions.

---

## Acceptance Criteria

1. **Clean Compilation & Static Analysis:** Compiles cleanly on Java 25 (`mvn -o test-compile` and `mvn -o compile -Pjspc`), passes Checkstyle, SpotBugs, PMD, `check-jsp-directives.py`, `check-encoder-null-safety.sh`, and `check-security-exception-message-convention.sh`, with **0 raw scriptlets** in `Split.jsp` and `Splitclose.jsp`.
2. **Black-Box Characterization Parity:** `Batch6aCharacterizationTest` passes 100%, verifying `documentManager/documentUpload`, `documentManager/SplitDocument`, and `oscarMDS/ViewSplit` contracts without referencing any banned Tier C identifiers.
3. **Fresh JUnit 5 BDD Test Coverage:** Role B delivers comprehensive unit and persistence integration tests covering:
   - Upload POST-only 405, unknown method 400, preference allowlists (`pendingDocs`/`incomingDocs`, `Fax`/`Mail`/`File`/`Refile`), ignored `user_no`, `UploadedFilesAware` `SecurityException` handling, zero-byte JSON errors on both branches, `CREATE_NEW` duplicate collision + PHI-safe logging, post-save error isolation, temp file cleanup on all branches, and `preferredQueue` integer validation.
   - Split/rotate/removeFirstPage POST-only 405, unknown method 400, triple authorization (pre-work, under lease, inside tx), `ALLOW_UPDATE_DOCUMENT_CONTENT=false` refusal, canonical identity drift refusal, `StoredDocumentRevision` 409 conflict pre-mutation vs 500 post-mutation, `BoundedPdfTask.BusyException` 503 + `Retry-After: 1`, `NoSuchFileException` 404, `REQUIRES_NEW`/`READ_COMMITTED` persistence of `programId`/`restrictToProgram`/inbox/queue/provider/patient/`CtlDocument` links, cache invalidation before byte replacement, confirmed rollback restoration, uncertain commit `recovery.txt` + 500 `accepted:true`, and `prepared.close()` before 200.
   - `ViewSplit2Action` ViewModel population using `DocumentDao.find(int)` and graceful handling of missing document / null `docfilename` / unreadable revision.
4. **Browser & E2E Compatibility:** All Batch 6a Playwright suites (`document-upload`, `document-format-matrix`, `document-pagination`, `document-queue-identity`, `document-refile-combine`, `double-submit-document`, `stored-document-mutations`, `encoder-null-document-review`, `get-reject-inbox-queue`) pass cleanly after Phase C wiring.
