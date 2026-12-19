# Clean-Room Specification — Track 1 Batch 5: Consultation PDF Generation, Image PDF & Consultation Fax/Print

- **Document Type:** IEEE 830 Behavioral & Interface Specification (Clean-Room v2.1, Role A)
- **Target Branch:** `release/2026.08` (Java 25, Spring 7, Struts 7, OpenPDF, TwelveMonkeys ImageIO)
- **License for All Clean-Room Outputs:** `GPL-2.0-or-later` (CARLOS standard header)

---

## Scope & Purpose

This specification defines the observable external contracts, behavioral requirements, security invariants, and acceptance criteria for **Track 1 Batch 5** of CARLOS EMR (`release/2026.08`): consultation request PDF rendering, image-to-PDF conversion, consultation fax queuing, and consultation print packet assembly.

Batch 5 comprises four components:

1. **`io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ImagePDFCreator`** — **Tier B** OpenPDF utility converting raster images (JPEG, PNG, GIF, BMP) and multi-page TIFF files into Letter-sized PDF documents confined to `DOCUMENT_DIR`.
2. **`io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationPDFCreator`** — **Tier B** OpenPDF facade generating clinical consultation referral letters from either an HTTP request or a request-free `ConsultationLetterDto`. Role B designs internal layout, typography, data assembly, and image/signature collaborators independently while exposing only the minimal Tier B API below.
3. **Consultation Fax Struts Action & Submission Service** — **Tier C** (implemented under a fresh, role-named CARLOS MVC Struts 7 `*2Action` + `@Service` collaborator), mapped in `struts-encounter.xml` to Tier A `<action name="encounter/oscarConsultationRequest/ConsultationFormFax">`. Renders, validates, promotes, and transactionally queues outbound consultation fax jobs for the primary specialist and copy-to recipients.
4. **Consultation Print Struts Action & Packet Assembler Service** — **Tier C** (implemented under a fresh, role-named CARLOS MVC Struts 7 `*2Action` + `@Service` collaborator), mapped in `struts-encounter.xml` to Tier A `<action name="encounter/oscarConsultationRequest/printPdf2">`. Assembles and streams a combined inline PDF packet containing the consultation letter, localized non-included notice pages, and all patient-owned attachments (eForms, documents, renderable HL7 labs, HRM reports, and encounter forms).

---

## External Contracts

### 1. Tier A Struts Action Routes (`struts-encounter.xml`)

| Action Name | HTTP Method | Required Privileges | Configured Results |
|---|---|---|---|
| `encounter/oscarConsultationRequest/ConsultationFormFax` | `POST` only (except `method="cancel"` no-op navigation) | `_con` READ (for cancel); `_con` READ + `_fax` READ + `_fax` WRITE + patient record access + patient-scoped `_con` WRITE (for fax) | `preview` (`/WEB-INF/jsp/fax/CoverPage.jsp`), `faxUncertain` (`/WEB-INF/jsp/encounter/oscarConsultationRequest/FaxSubmissionUncertain.jsp`), `success` (`ConfirmConsultationRequest.jsp`), `error` (`/encounter/ViewRequest?error=true`), `attachform` (`/form/forwardshortcutname`), `cancel` (`/encounter/ViewRequest`), `NONE` (on HTTP 405) |
| `encounter/oscarConsultationRequest/printPdf2` | `GET` / `POST` (forwarded from `RequestConsultation` or invoked directly) | `_con` READ + patient record access + patient-scoped `_con` READ | `NONE` (direct `application/pdf` stream), `error` (`/encounter/ViewRequest?error=true`), `attachform` (`/form/forwardshortcutname`) |

### 2. Tier B Preserved Java API Contracts (Minimal External ABI)

1. **`io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ImagePDFCreator`** (`public class`, extending `Object`):
   - `public ImagePDFCreator(String imagePath, String imageTitle, OutputStream os)`
   - `public void printPdf() throws IOException, DocumentException`
2. **`io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationPDFCreator`** (`public class`, extending `Object`):
   - `public enum Omission { LOGO, SIGNATURE }`
   - `public ConsultationPDFCreator(ConsultationLetterDto letter, OutputStream os)`
   - `public ConsultationPDFCreator(HttpServletRequest request, OutputStream os)`
   - `public Set<Omission> printLetter() throws DocumentException`
   - `public void printPdf(LoggedInInfo loggedInInfo) throws DocumentException`

### 3. External Caller, Form & Temp-File Interoperability Contracts (`CLEAN_BASE`)

- **Consultation Fax Action Input Contract (`org.apache.struts2.action.NoParameters`):**
  - Implements `org.apache.struts2.action.NoParameters` (zero `@StrutsParameter` setters, zero `ModelDriven` coupling) and reads the POST form fields submitted by untouched `WEB-INF/jsp/fax/CoverPage.jsp` directly from `HttpServletRequest` into an immutable Java 25 record: `method`, `recipient`, `from`, primary recipient fax parameter (matching `CoverPage.jsp` / `FaxJobParams`), `sendersPhone`, sender fax account parameter (matching `CoverPage.jsp` / `FaxJobParams`), `comments`, `requestId`, `transType`, `demographicNo`, `faxRecipients` (`String[]` of JSON object body fragments), `coverpage` (`boolean`), `reqId` (for anti-alias conflict check), `consultResponsePage`, `note`, plus native copy-to rows via `FaxCoverForm.nativeCopies(request)`.
  - Exposes BOTH an `@Autowired` DI constructor AND a **public no-arg constructor** (resolving non-target CARLOS beans via `SpringUtils.getBean(...)` and instantiating Role B's internal submission collaborator directly) so black-box Struts harnesses instantiate it via `getConstructor().newInstance()`.
- **Consultation Fax Request Attributes Set:** `reqId`, `demographicId`, `errorMessage`, `phoneFaxError`, `transactionType` (`"CONSULTATION"`), `demographicNo`, `transType`, `accounts`, `printError` (`Boolean.TRUE`), `faxSuccessful` (`true`).
- **Consultation Print Action Contract:**
  - Exposes BOTH an `@Autowired` DI constructor AND a **public no-arg constructor** (wiring non-target CARLOS beans via `SpringUtils.getBean(...)` and Role B's packet assembler collaborator directly).
  - Reads `reqId` (request attribute or non-blank request parameter); sets `printError` (`Boolean.TRUE`) on pre-commit failure; sets `reqId` attribute to the verified request ID before invoking `ConsultationPDFCreator`.
  - **Direct Attachment Constructor Invocation (Zero Request-Attribute Tunneling):** MUST invoke `new ImagePDFCreator(path, title, out)` and `new LabPDFCreator(out, lab.getSegmentID(), loggedInInfo.getLoggedInProviderNo())` directly — NEVER pass `imagePath`, `imageTitle`, or `segmentID` through `HttpServletRequest` attributes, and NEVER invoke `new LabPDFCreator(request, out)` (which reads untrusted client parameters and risks cross-patient HL7 exfiltration).
- **Consultation PDF Request Attributes Read/Set:** Reads `reqId` (**attribute takes strict precedence over parameter**), `ConsultationSignatureService.SIGNATURE_IMAGE_OVERRIDE_ATTRIBUTE` (`byte[]`), `ConsultationSignatureService.SUPPRESS_SIGNATURE_ATTRIBUTE` (`Boolean`), and `ConsultationPreviewOverlay` preview fields; sets `errorMessage` on signature verification/rendering failure.
- **External Playwright & Downstream Contracts Verified in `CLEAN_BASE`:**
  - **12-hour appointment time (`h:mm a`):** Untouched `scripts/consultation-appointment-time-playwright-checks.js` asserts 12-hour appointment time formatting with zero-padded minutes and AM/PM designator (e.g., `"4:05 PM"` for hour `4`, minute `5`, period `PM`).
  - **Temp preview PDF naming:** Untouched `scripts/lib/consultation-submit-fixture.js` matches temporary combined consultation preview files against `^combinedPDF_([1-9]\d*)_\d+\.pdf$` (`combinedPDF_<reqId>_<seq>.pdf`).
  - **CDS Export omission reporting:** Untouched `CdsExportConsultationLetterComposer` invokes `new ConsultationPDFCreator(letter, out).printLetter()` and checks returned `Set<Omission>` (`Omission.LOGO`, `Omission.SIGNATURE`).
  - **Missing-sender fax error wording:** Consultation fax Playwright checks match error banners containing both `"could not be sent"` and `"not configured"` (case-insensitive).

---

## Behavioral Requirements

### BR-5-01: `ImagePDFCreator`

1. **Path Confinement:**
   - Reject null or blank `imagePath` by throwing checked `DocumentException`.
   - Resolve `DOCUMENT_DIR` from `CarlosProperties.getInstance().getProperty("DOCUMENT_DIR")`; reject null or blank values with `DocumentException`.
   - Validate `imagePath` against `DOCUMENT_DIR` via `PathValidationUtils.validateExistingPath(...)`. Catch `SecurityException`, log an error without leaking raw filesystem paths, and throw a checked `DocumentException` with a safe non-path message.
2. **Bounded Decoding & Multi-Page TIFF / Raster PDF Rendering:**
   - Enforce strict resource bounds before decoding raster buffers or frames (maximum file byte size, maximum frame pixel width/height, maximum total pixels per frame, and maximum TIFF frame count) to defend against image/TIFF decompression-bomb OOM DoS. Reject oversized inputs with a checked `DocumentException`.
   - Create a US Letter (`PageSize.LETTER`) OpenPDF `Document` with creator `"CARLOS EMR"` writing to `os`.
   - Detect TIFF inputs case-insensitively (`Locale.ROOT`) by `.tif` / `.tiff` extension:
     - Read frames via `ImageIO.createImageInputStream(...)` and `ImageIO.getImageReaders(...)` (TwelveMonkeys TIFF plugin), always disposing the reader and closing the stream in `finally`.
     - Throw a checked `DocumentException` when the stream is null, no reader is available, or the frame count is `<= 0` or exceeds the configured frame cap.
     - Iterate sequentially through each readable frame (checking dimensions against pixel caps before decoding), skipping null frames with a warning. For each decoded frame, start a new page, render an optional clean Unicode-safe title/page header via `PdfFonts` when `imageTitle` is present, and scale the image proportionally to fit within the Letter page printable area without clipping or distortion.
   - For standard raster formats (JPEG, PNG, GIF, BMP): validate file size and image dimensions against bounds, decode (wrapping failures in `DocumentException`), scale proportionally to fit within the Letter page printable area, and draw onto the page.
   - **Zero-Page & Primary-Exception Safety:** Track whether at least one page was written. If zero pages were written (e.g., all-null or unreadable TIFF), throw a checked `DocumentException` rather than allowing `document.close()` to throw unchecked OpenPDF `ExceptionConverter`. Open the PDF `Document` only once renderable content is ready (or suppress close-time `ExceptionConverter` when a primary exception is already propagating) so primary checked exceptions are never masked.

### BR-5-02: `ConsultationPDFCreator`

1. **Construction Mode Guards:**
   - `printPdf(LoggedInInfo)` is valid ONLY on request-constructed instances; calling it on a `ConsultationLetterDto`-constructed instance MUST throw `IllegalStateException`.
   - `printLetter()` is valid ONLY on `ConsultationLetterDto`-constructed instances; calling it on a request-constructed instance MUST throw `IllegalStateException`.
2. **Unicode / CJK Font Fidelity:**
   - Render **all** letterhead, header, clinical, demographic, and footer text through `PdfFonts` (`PdfFonts.phrase(...)`, `PdfFonts.addText(...)`, `PdfFonts.paragraph(...)` / `PdfFonts.createFont(...)`) so Latin, accented, and CJK characters render cleanly with bundled fallback fonts without missing glyphs. Role B chooses clean, readable clinical typography, font sizes, margins, and table spacing independently.
3. **Request-Path Resolution, Preview Overlay & Localization:**
   - **"Attribute wins" anti-IDOR precedence:** Read `request.getAttribute("reqId")`; use it whenever non-null, falling back to `request.getParameter("reqId")` ONLY when the attribute is null, and pass it to `EctConsultationFormRequestUtil.estRequestFromId(...)`.
   - Apply `ConsultationPreviewOverlay.apply(...)` with `ConsultationPreviewOverlay.appointmentInstructionLabelResolver(loggedInInfo)` whenever `ConsultationPreviewOverlay.requested(request)` is true.
   - Load `ResourceBundle` `"oscarResources"` for the request locale (or `letter.locale()` on the DTO path) and read localized labels under prefix `"encounter.oscarConsultationRequest.consultationFormPrint."`.
4. **Signature Precedence & Fail-Closed Contract:**
   - Evaluate signature rendering in strict priority order:
     1. **`SUPPRESS_SIGNATURE_ATTRIBUTE == Boolean.TRUE` wins unconditionally:** Render no signature (even if override bytes or a stored signature ID exist).
     2. **Non-empty `SIGNATURE_IMAGE_OVERRIDE_ATTRIBUTE` (`byte[]`):** Render the override bytes directly without querying `DigitalSignatureManager`.
     3. **Non-blank stored signature ID:** Parse as `int` (non-numeric fails closed). Load `DigitalSignatureManager.getDigitalSignatureMetadata(id)` and verify ALL of: metadata non-null, `metadata.getModuleType() == ModuleType.CONSULTATION`, `metadata.getDemographicId() != null`, and `metadata.getDemographicId()` matches the patient's numeric demographic ID. Load full `DigitalSignatureManager.getDigitalSignature(id)` and verify non-null, non-empty image bytes. Any validation, ownership, decoding, or runtime error fails closed.
   - Scale the signature image proportionally within reasonable signature-box bounds without distortion (safely handling degenerate `<= 0` source dimensions) and place it clearly alongside the localized `msgSignature` label.
   - **Pre-Open Failure Safety:** Assemble and verify all letter data, signature bytes, and logo bytes **BEFORE calling `document.open()`** (or suppress close-time `ExceptionConverter` when a primary exception is active) so OpenPDF never masks a signature failure into an unchecked runtime exception.
   - On `printPdf(LoggedInInfo)`: when signature resolution, verification, or decoding fails, set a clear non-PHI `errorMessage` attribute on `request` (when non-null) and throw checked `DocumentException`.
   - On `printLetter()`: record `Omission.SIGNATURE` when requested signature bytes are absent or unreadable, and return an unmodifiable `Set<Omission>`.
5. **Logo Precedence, Bounds & Absent-Logo Omission Rules:**
   - On the request path, treat logo rendering as requested when `CarlosProperties` property `"faxLogoInConsultation"` is non-null, resolving the file via `ClinicLogoUtility.resolveConsultationLogo(siteName)`.
   - When a logo is requested, prefer explicit `letter.images().logo()` bytes over a file path; when reading a logo file, validate path containment via `PathValidationUtils` against the configured logo/document directory and read with an upper byte bound (never unbounded `Files.readAllBytes`).
   - **Absent-Logo Rule:** If neither explicit logo bytes nor an existing logo file is present (uninstalled/absent configured logo), omit the logo and do **NOT** record `Omission.LOGO`. Record `Omission.LOGO` ONLY when supplied logo bytes or an existing logo file fails path validation, size bounds, reading, or image decoding.
   - Scale logos proportionally to fit inside their letterhead column without overflowing column width or distorting aspect ratio.
6. **Clinical Completeness, Pagination & Letter Content:**
   - **Pagination (`setSplitLate(false)`):** Configure `setSplitLate(false)` on both outer and nested clinical-detail `PdfPTable`s so multi-page clinical narratives flow smoothly across page boundaries rather than pushing whole sections to the next page.
   - **Document Metadata:** Set PDF creator `"CARLOS EMR"` and an appropriate non-PHI PDF title.
   - **Letterhead:** Resolve program name via `ProgramDao.getProgramName(...)` when letterhead identifier starts with `"prog_"`; otherwise resolve provider name via `RxProviderData` when the identifier is neither `"-1"` nor equal to `clinic.getClinicName()` (avoiding duplicate `"Dr."` honorific prefixes when combining letterhead title and name), falling back to `clinic.getClinicName()`. Display letterhead address/phone/fax when non-blank, otherwise clinic address (cleanly formatted city, province, postal code) and clinic phone/fax.
   - **Date & Reply Instructions:** Render referral date (or localized patient-will-book indicator when `"1".equals(patientWillBook)`), and reply instructions respecting priority: patient-will-book (`msgPleaseReplyPatient`) → configured `CONSULTATION_APPOINTMENT_INSTRUCTIONS_LOOKUP` label → multisite reply instruction when `IsPropertiesOn.isMultisitesEnable()` → localized clinic reply instruction (`msgPleaseReplyPart1`, clinic name, `msgPleaseReplyPart2`).
   - **Specialist & Fax Copy-To:** Render consultant name, urgency (`"1"` → `msgUrgent`, `"2"` → `msgNUrgent`, `"3"` → `msgReturn`, null/other → blank without NPE), service name, phone, fax, and address (normalizing `<br>`/`<br/>` to line breaks and `&nbsp;` to spaces). When fax copy-to recipients are present on a faxed consultation, list them clearly formatting each destination via `FaxDestination.storedContact(...)`.
   - **Patient Block:** Render name, address, phone, cell, work, email, date of birth (with clear date-format indication), sex, health card (type, number, version), and chart number. When `!"1".equals(patientWillBook)`, include appointment date and **12-hour `h:mm a` appointment time** (e.g., hour `4`, minute `5`, period `PM` → `"4:05 PM"`; blank hour → `""`; out-of-range numeric values preserved cleanly without crashing).
   - **Clinical Details:** Render reason for consultation cleanly without duplicating headings; include conditional clinical sections for `clinicalInformation`, `concurrentProblems` (honoring configurable `significantConcurrentProblemsTitle` fallback `msgSigProb`), `currentMedications` (honoring configurable `currentMedicationsTitle` fallback `msgCurrMed`), and `allergies` whenever each section's text is **non-blank** (uniformly including 1-character entries across all four sections).
   - **Practitioner Footer & Fax-Only Footer:** Render referring practitioner (when `printPDF_referring_prac="yes"`) and Family Doctor / MRP (when `mrp_model="yes"`), formatting name and billing number cleanly (trimming whitespace when either part is absent and tolerating missing/deleted provider records without NPE). Render `msgFaxFooterMessage` **ONLY** on fax transmissions (omitting it on non-fax printouts and DTO/CDS exports).

### BR-5-03: Consultation Fax Action & Submission Service (`encounter/oscarConsultationRequest/ConsultationFormFax`)

Document the submission service's public submission method with contract-level JavaDoc covering preconditions, transactional commit/uncertain-outcome invariants, and file-cleanup guarantees.

1. **Authorization, Method Gate & Ownership Invariants:**
   - Require `_con` READ (`SecurityException` if denied).
   - When `"cancel".equals(method)`, immediately return `"cancel"` without requiring `_fax` privileges, HTTP POST, or performing side effects.
   - For fax submission: require BOTH `_fax` READ and `_fax` WRITE (`SecurityException` if absent); enforce HTTP `POST` only (reject non-POST with header `Allow: POST`, HTTP `405`, and return `NONE`); verify `CarlosProperties.getInstance().isConsultationFaxEnabled()` (`SecurityException("consultation fax is disabled")` if disabled).
   - Parse trimmed `demographicNo` (`int`) and enforce `SecurityInfoManager.isAllowedAccessToPatientRecord(...)` AND patient-scoped `_con` WRITE. Parse `requestId` (`int`), load the consultation via `ConsultationRequestDao.find(...)` **once**, and verify it exists and belongs to the authorized patient.
   - **Anti-Alias Conflict Check:** If request parameter `reqId` is present and differs from the verified `requestId`, throw `SecurityException`.
2. **Sender Matching, Copy-To Validation & Recipient Cap (Pre-Render):**
   - Set request attributes `reqId` and `demographicId` to the verified IDs.
   - Load supported accounts via `FaxRouting.supportedAccounts(FaxConfigDao.findAll(null, null))`.
   - Combine `FaxCoverForm.nativeCopies(request)` with JSON fragments from `faxRecipients[]` (each wrapped as `"{" + entry + "}"` and parsed into `ObjectNode` → `new FaxRecipient(jsonObject)`). **Strict all-or-nothing parsing:** if any copy-to entry fails to parse, abort the entire batch with 0 jobs queued, set `errorMessage`, and return `"error"`.
   - Match an active `FaxConfig` via `faxConfig.isActive() && FaxDestination.sameAccount(faxConfig.getFaxNumber(), submittedSenderFax)`. If none matches, set `errorMessage` containing both `"could not be sent"` and `"not configured"`, and return `"error"`.
   - Populate cover-page `FaxAccount` from the matched active `FaxConfig` and `ClinicDAO.getClinic()` with the normalized fax number (`matchedConfig.getFaxNumber()`), `FaxNumberOwner`, clinic `SubText`, sender name (`from`), and `sendersPhone`.
   - Validate and deduplicate primary recipient + all copies in insertion order (`LinkedHashMap<String, FaxRecipient>`) via `FaxDestination.readTyped(...)` and `FaxDestination.forQueue(number, matchedConfig.getProviderType())`.
     - Enforce a bounded maximum recipient count per submission (e.g., 50); abort before PDF rendering with `errorMessage` + `"error"` if exceeded.
     - On `FaxNumberRefusedException`: set `phoneFaxError` attribute to `refused.getMessage()` and route into the correction workflow (`preview`) with localized `refused.userMessage(request)`.
     - On `FaxProviderException`: route into the correction workflow (`preview`) with `FaxCoverForm.providerRefusal(request)`.
     - **Correction workflow:** When `"consultRequest".equals(transType)`, invoke `EctConsultationFormRequest2Action.describeFaxCoverAttachments(...)`; set `transactionType = "CONSULTATION"`, `demographicNo`, `transType`, active `accounts`, and delegate to `FaxCoverForm.correction(...)`.
3. **PDF Rendering, Promotion & Batch Preparation:**
   - Render combined consultation PDF via `DocumentAttachmentManager.renderConsultationFormWithAttachments(request, response)`. **NEVER swallow `SecurityException`** in broad runtime catch blocks — rethrow `SecurityException` immediately; map `PDFGenerationException` and non-security runtime failures to `errorMessage` + `"error"`.
   - Promote the rendered temp PDF into the clinic document store via `NioFileManager.promoteApplicationTempFile(...)`. Always clean up any residual application-temp file in `finally` after validating it with `PathValidationUtils.validateApplicationTempPath`.
   - Null-check the promoted path and its filename (handling null or `FilePromotionException` by cleaning up the temp file, setting `errorMessage`, and returning `"error"` before entering the recipient loop).
   - For each deduplicated recipient, construct a `FaxJob` (`Direction.OUT`, `STATUS.WAITING`, `fax_line = matchedConfig.getFaxNumber()`, `user = matchedConfig.getFaxUser()`, `oscarUser = loggedInProviderNo`, `demographicNo`). When `coverpage == true`, prepend cover page via `FaxManager.addCoverPage(loggedInInfo, noteOrComments, faxRecipient, senderAccount, promotedPdf)` (falling back to `comments` when `note` is blank per `CoverPage.jsp`), recording every generated file in the attempt-file list.
   - Verify `EDocUtil.getPDFPageCount(file.toString()) > 0` before queuing (aborting with `IOException` if `<= 0` or filename absent).
   - **Canonical Attempt-File Deletion Guard:** Before deleting any file in the attempt-file list (pre-commit failure or post-commit unreferenced cleanup), verify containment in canonical `DOCUMENT_DIR` via `PathValidationUtils.validateExistingPath(...)` AND verify canonical path equality (`toRealPath()`) against the resolved `DOCUMENT_DIR` file so filename collisions can never delete unrelated documents.
   - On any pre-commit preparation failure (`DocumentException`, `IOException`, non-security `RuntimeException`), delete validated attempt files, set `printError = Boolean.TRUE`, and return `"error"`.
4. **Transactional Commit, Uncertain Outcome Safety & Post-Commit Audit:**
   - Persist and log the fax batch transactionally via `FaxManager.persistAndLogConsultationFaxJobs(loggedInInfo, faxJobs, verifiedReqId)`.
   - **Uncertain Commit Invariant:** If `persistAndLogConsultationFaxJobs` throws any non-security `RuntimeException`, **MUST NOT delete ANY attempt file** (a lost commit acknowledgement may have left `WAITING` jobs referencing those files); set HTTP status `503` (`SC_SERVICE_UNAVAILABLE`) and return `"faxUncertain"`.
   - On commit success: delete ONLY unreferenced attempt files (retaining every file referenced by the persisted `FaxJob`s under the canonical deletion guard); emit `LogAction.addLog(providerNo, LogConst.SENT, LogConst.CON_FAX, "CONSULT " + verifiedReqId)` inside a non-fatal `try/catch (RuntimeException)` so a secondary audit exception logs a warning and NEVER turns a committed fax into an error; set `faxSuccessful = true` and return `SUCCESS`.

### BR-5-04: Consultation Print Action & Packet Assembler (`encounter/oscarConsultationRequest/printPdf2`)

1. **Authorization, Single Consultation Lookup & Read Audit:**
   - Require `_con` READ (`SecurityException` if denied).
   - Resolve `reqId`: read `request.getAttribute("reqId")`, overriding with `request.getParameter("reqId")` ONLY when the parameter is **non-null and non-blank** (treating blank parameters as absent so they never shadow a server-set attribute).
   - Parse trimmed `reqId` as `int` and load the consultation via `ConsultationRequestDao.find(...)` **once**. If missing, malformed, or not found, set `printError = Boolean.TRUE` and return `"error"`.
   - Enforce `SecurityInfoManager.isAllowedAccessToPatientRecord(...)` AND patient-scoped `_con` READ for the consultation's owning patient (`SecurityException` on denial).
   - Emit a PHI-safe `LogAction` read audit entry recording the provider, patient ID, and verified consultation request ID.
2. **Ownership Filtering & Non-Included Notice Pages:**
   - Filter attached documents (`DocumentType.DOC`), renderable HL7 labs (`DocumentType.LAB` via `AttachmentOwnershipService.renderableLabsOnly(...)`), and attached eForms (`DocumentType.EFORM`) strictly through `AttachmentOwnershipService.retainOwned(...)` for the consultation's owning patient.
   - When ownership filtering omits items, log ONLY the omitted count and document type (never IDs or PHI).
   - Resolve `LocaleUtils.resolveBundleLocale(request)` and describe non-included labs (`ConsultationLabsNotIncluded.describe(...)`) and non-included attachments (`ConsultationAttachmentsNotIncluded.describe(...)`).
3. **Fail-Closed Packet Assembly Order (Direct Constructors, Zero Request-Attribute Tunneling):**
   - Fail closed (returning `printError = Boolean.TRUE` + `"error"` pre-commit) on any null, malformed, or unsupported clinical attachment — NEVER silently drop an attached clinical item.
   - Propagate `SecurityException` directly; map unexpected attachment runtime errors into controlled pre-commit assembly failures.
   - Set `request.setAttribute("reqId", verifiedReqIdStr)` before invoking `ConsultationPDFCreator`.
   - Assemble packet parts in order:
     1. Consultation letter via `new ConsultationPDFCreator(request, buffer).printPdf(loggedInInfo)`.
     2. `ConsultationLabsNotIncluded.noticePage(...)` (when non-empty).
     3. `ConsultationAttachmentsNotIncluded.noticePage(...)` (when non-empty).
     4. Owned attached eForms via `FaxManager.renderFaxDocument(loggedInInfo, TransactionType.EFORM, id, demographicId)` (validate temp path via `PathValidationUtils.validateApplicationTempPath`; track stream & temp file for cleanup).
     5. Owned printable documents (`EDoc.isPrintable()`):
        - Resolve `DOCUMENT_DIR` lazily upon encountering the first printable stored document; verify non-blank AND `isDirectory()` before reading.
        - Images (`isImage()`): validate filename via `PathValidationUtils.validatePathComponent` + `validateExistingPath`, then invoke **`new ImagePDFCreator(validatedFile.getAbsolutePath(), title, out)`** directly.
        - PDFs (`isPDF()`): validate filename via `PathValidationUtils.validatePathComponent` + `validateExistingPath` (wrapping path failures cleanly without leaking stored filenames).
        - Printable `EDoc` that is neither image nor PDF: fail closed.
     6. Owned renderable HL7 labs: fail closed on null/blank `lab.getSegmentID()`; invoke **`new LabPDFCreator(out, lab.getSegmentID(), loggedInInfo.getLoggedInProviderNo())`** directly (NEVER `new LabPDFCreator(request, out)` and NEVER tunneling `segmentID` through request attributes) plus `addEmbeddedDocuments(...)` with an application-owned temp file confined via `PathValidationUtils.validateApplicationTempPath`.
     7. Attached HRM reports: coerce `report.get("id")` from any `Number` OR ASCII-digits `String` (failing closed on null, non-numeric, or overflowing IDs) and invoke `new HRMPDFCreator(output, hrmId, loggedInInfo).printPdf()`.
     8. Attached encounter forms: fail closed on null/malformed entries; resolve via `FormShortcutRouteResolver.resolve(...)` + `FormTransportContainer` + `FaxManager.renderFaxDocument(loggedInInfo, TransactionType.FORM, container)` (validate temp path via `PathValidationUtils.validateApplicationTempPath`; track stream & temp file for cleanup).
4. **Fail-Closed Concatenation, Safe Cleanup & Response Streaming:**
   - Concatenate parts into an in-memory buffer via `ConcatPDF.concat(parts, buffer)`. If the returned skipped-part count is `> 0`, throw `IOException` BEFORE setting HTTP headers or writing response bytes.
   - If `response.isCommitted()`, log a warning/error (never silently drop without logging) and return `NONE`. Otherwise write `Content-Type: application/pdf` and `Content-Disposition: inline; filename="<safe-pdf-name>.pdf"`, stream the combined bytes, and return `NONE`.
   - In `finally`: close every opened `InputStream` (warn-logging close errors so cleanup never converts a successful print into an error), remove validated temporary attachment files, and remove ONLY unique per-render empty temporary subdirectories (never shared temp roots).
   - On assembly `DocumentException`, `IOException`, or `PDFGenerationException`: if `response.isCommitted()`, log an error and return `NONE`; otherwise set `printError = Boolean.TRUE` and return `"error"`.

---

## Security & Privacy

- **Anti-IDOR & Cross-Patient Lab Isolation:** `ConsultationPDFCreator` gives `request.getAttribute("reqId")` strict precedence over `request.getParameter("reqId")`; consultation print uses direct `new LabPDFCreator(out, segmentId, providerNo)` and `new ImagePDFCreator(path, title, out)` with zero `HttpServletRequest` attribute tunneling; consultation fax rejects conflicting `reqId` aliases and verifies consultation patient ownership.
- **Signature Integrity & Ownership:** Consultation signatures require `ModuleType.CONSULTATION` and exact patient match; tampered or unreadable stored signatures fail closed before `document.open()` (`DocumentException` + `errorMessage`) without OpenPDF `ExceptionConverter` masking.
- **Path Traversal Confinement & Canonical Deletion Guard:** All document, image, and logo file reads validate containment via `PathValidationUtils`; consultation fax verifies both `DOCUMENT_DIR` containment and `toRealPath()` equality before deleting attempt files; temp cleanup removes only unique empty per-render subdirs.
- **Resource & DoS Bounds:** `ImagePDFCreator` enforces file-size, pixel-dimension, total-pixel, and TIFF frame limits; `ConsultationPDFCreator` bounds logo/image byte reads; consultation fax caps recipients per submission and never swallows `SecurityException`.
- **No PHI in Logs & Complete Read/Send Auditing:** Never log patient names, fax numbers, filenames, or exception chains carrying stored file paths; emit PHI-safe `LogAction` audit entries on consultation fax sends and consultation print exports.
- **No Silent Data Loss on Uncertain Fax Commit:** Never delete prepared fax PDFs on `RuntimeException` from `persistAndLogConsultationFaxJobs`; return HTTP `503` + `"faxUncertain"`.

---

## Acceptance Criteria

1. All four components are cleanly implemented under `GPL-2.0-or-later` using Java 25 and CARLOS MVC conventions, with fresh CARLOS MVC class names for the two Tier C Struts actions wired in `struts-encounter.xml`, and strictly minimal Tier B ABI matching `External Contracts` above.
2. `ImagePDFCreator` confines paths to `DOCUMENT_DIR`, enforces decompression-bomb bounds, renders standard raster images and TwelveMonkeys multi-page TIFFs proportionally within Letter pages with Unicode-safe `PdfFonts` support, throws checked `DocumentException` on zero pages, and closes PDF resources reliably.
3. `ConsultationPDFCreator` guards DTO vs request modes with `IllegalStateException`, assembles and validates content before `document.open()`, sets `setSplitLate(false)` on outer and nested tables, validates/bounds logo reads via `PathValidationUtils`, distinguishes absent uninstalled logos from unreadable logos (`Omission.LOGO`), omits fax footers on non-fax/CDS printouts, formats 12-hour `h:mm a` appointment times (`4:05 PM`), renders all non-blank clinical sections uniformly (including 1-char entries), and renders CJK/Unicode text via `PdfFonts`.
4. The consultation fax action implements `NoParameters` with public no-arg + `@Autowired` constructors, enforces privilege/method/flag/ownership/anti-alias gates with single `ConsultationRequestDao.find`, uses canonical `DOCUMENT_DIR` + `toRealPath()` deletion guards, null-checks `promoteApplicationTempFile`, surfaces localized `refused.userMessage(request)`, matches Playwright missing-sender wording (`/could not be sent/i` + `/not configured/i`), populates normalized cover-page `FaxAccount`, caps recipients, never swallows `SecurityException`, documents `submit` with contract-level JavaDoc, and preserves HTTP `503` + `"faxUncertain"` without deleting files on commit uncertainty.
5. The consultation print action invokes `new ImagePDFCreator(...)` and `new LabPDFCreator(out, segmentId, providerNo)` directly (zero `HttpServletRequest` tunneling), fails closed on null/malformed/unsupported attachments, coerces HRM `"id"` from `Number` or digits `String`, verifies `DOCUMENT_DIR.isDirectory()`, treats blank `reqId` parameter as absent, logs on `response.isCommitted()`, cleans only unique empty per-render temp subdirs, and emits a PHI-safe `LogAction` read audit.
6. Role B includes a fresh black-box PDFBox Unicode test class named **`ConsultationPdfUnicodeUnitTest`** (preserving the class name expected by `scripts/check-report-fonts.sh`, exercising `new ConsultationPDFCreator(letter, out).printLetter()` with zero reflection) and follows strict BDD naming (`should<Action>_<preposition><Condition>`) across all new JUnit 5 tests.
7. `Batch5CharacterizationTest` and fresh Role B JUnit 5 BDD suites pass offline (`mvn -o test`), Checkstyle/SpotBugs/PMD pass, and all consultation Playwright checks pass cleanly.
