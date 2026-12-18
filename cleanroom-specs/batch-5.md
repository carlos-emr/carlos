# Clean-Room Specification — Track 1 Batch 5: Consultation PDF Generation, Image PDF & Consultation Fax/Print

## Scope & Purpose

This specification defines the observable external contracts, behavioral requirements, security invariants, and acceptance criteria for **Track 1 Batch 5** of CARLOS EMR (`release/2026.08`): consultation request PDF rendering, image-to-PDF conversion, consultation fax queuing, and consultation print packet assembly.

Batch 5 comprises four components:

1. **`io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ImagePDFCreator`** — **Tier B** OpenPDF utility converting standard image files (JPEG, PNG, GIF, BMP) and multi-page TIFF files into Letter-sized PDF documents confined to `DOCUMENT_DIR`.
2. **`io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationPDFCreator`** — **Tier B** OpenPDF facade generating formatted clinical consultation referral letters from either an HTTP request or a request-free `ConsultationLetterDto`. Internal layout, data resolution, and image/signature helpers MUST be decomposed into clean CARLOS MVC collaborators while keeping only the minimal required public API intact.
3. **Consultation Fax Struts Action & Submission Service** — **Tier C** (must be implemented under a fresh, role-named CARLOS MVC Struts 7 `*2Action` + `@Service` collaborator), mapped in `struts-encounter.xml` to Tier A `<action name="encounter/oscarConsultationRequest/ConsultationFormFax">`. Renders, validates, promotes, and transactionally queues outbound consultation fax jobs for the primary specialist and copy-to recipients.
4. **Consultation Print Struts Action & Packet Assembler Service** — **Tier C** (must be implemented under a fresh, role-named CARLOS MVC Struts 7 `*2Action` + `@Service` collaborator), mapped in `struts-encounter.xml` to Tier A `<action name="encounter/oscarConsultationRequest/printPdf2">`. Assembles and streams a combined inline PDF packet containing the consultation letter, localized non-included notice pages, and all patient-owned attachments (eForms, documents, renderable HL7 labs, HRM reports, and encounter forms).

---

## External Contracts

### Tier A Struts Action Routes (`struts-encounter.xml`)

| Action Name | HTTP Method | Required Privileges | Configured Results |
|---|---|---|---|
| `encounter/oscarConsultationRequest/ConsultationFormFax` | `POST` only (except `method="cancel"` no-op navigation) | `_con` READ (for cancel); `_con` READ + `_fax` READ + `_fax` WRITE + patient record access + patient-scoped `_con` WRITE (for fax) | `preview` (`/WEB-INF/jsp/fax/CoverPage.jsp`), `faxUncertain` (`/WEB-INF/jsp/encounter/oscarConsultationRequest/FaxSubmissionUncertain.jsp`), `success` (`ConfirmConsultationRequest.jsp`), `error` (`/encounter/ViewRequest?error=true`), `attachform` (`/form/forwardshortcutname`), `cancel` (`/encounter/ViewRequest`), `NONE` (on HTTP 405) |
| `encounter/oscarConsultationRequest/printPdf2` | `GET` / `POST` (forwarded from `RequestConsultation` or invoked directly) | `_con` READ + patient record access + patient-scoped `_con` READ | `NONE` (direct `application/pdf` stream), `error` (`/encounter/ViewRequest?error=true`), `attachform` (`/form/forwardshortcutname`) |

### Tier B Preserved Java API Contracts (Minimal External ABI)

1. **`io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ImagePDFCreator`** (`public class`, plain Java class extending `Object`):
   - `public ImagePDFCreator(String imagePath, String imageTitle, OutputStream os)`
   - `public void printPdf() throws IOException, DocumentException`
2. **`io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationPDFCreator`** (`public class`, plain Java class extending `Object`):
   - `public enum Omission { SIGNATURE, LOGO }`
   - `public ConsultationPDFCreator(HttpServletRequest request, OutputStream os)`
   - `public ConsultationPDFCreator(ConsultationLetterDto letter, OutputStream os)`
   - `public void printPdf(LoggedInInfo loggedInInfo) throws DocumentException`
   - `public Set<Omission> printLetter() throws DocumentException`

### HTTP Request Parameter & Attribute Contracts

- **Consultation Fax Action Input Contract (`org.apache.struts2.action.NoParameters`):**
  - The fresh Struts 7 `*2Action` implements `org.apache.struts2.action.NoParameters` (zero `@StrutsParameter` setters, zero `ModelDriven` coupling, emitting zero Struts 7.5.1 `ParametersInterceptor` warnings) and reads ONLY these POST form fields directly from `HttpServletRequest` into an immutable Java 25 `record`: `method`, `recipient`, `from`, `recipientFaxNumber`, `sendersPhone`, `senderFaxNumber`, `comments`, `requestId`, `transType`, `demographicNo`, `faxRecipients` (`String[]` of JSON object body fragments), `coverpage` (`boolean`), `reqId` (anti-alias conflict check), `consultResponsePage`, `note`, plus native copy-to recipients via `FaxCoverForm.nativeCopies(request)`.
  - Expose BOTH an `@Autowired` DI constructor AND a **public no-arg constructor** (wiring platform beans via `SpringUtils.getBean(...)` and instantiating Role B's own submission collaborator directly) so `MutatorActionGetRejectionContractUnitTest` and `StrutsActionDispatchTestHarness` instantiate the action via `getConstructor().newInstance()`.
- **Consultation Fax Request Attributes Set:** `reqId`, `demographicId`, `errorMessage`, `phoneFaxError`, `transactionType` (`"CONSULTATION"`), `demographicNo`, `transType`, `accounts`, `printError` (`Boolean.TRUE`), `faxSuccessful` (`true`).
- **Consultation Print Action Contract:**
  - Expose BOTH an `@Autowired` DI constructor AND a **public no-arg constructor** (wiring platform beans via `SpringUtils.getBean(...)` and instantiating Role B's own packet assembler collaborator directly).
  - Reads `reqId` (attribute or non-blank parameter); sets `printError` (`Boolean.TRUE`) on pre-commit failure; sets `reqId` attribute to the verified request ID before invoking `ConsultationPDFCreator`.
  - **Direct Attachment Constructor Invocation (Zero Request-Attribute Tunneling):** MUST invoke `new ImagePDFCreator(path, title, out)` and `new LabPDFCreator(out, lab.getSegmentID(), loggedInInfo.getLoggedInProviderNo())` directly — **NEVER** pass `imagePath`, `imageTitle`, or `segmentID` through `HttpServletRequest` attributes, and **NEVER** invoke `new LabPDFCreator(request, out)` (which reads untrusted client `request.getParameter("segmentID")` and enables cross-patient HL7 exfiltration!).
- **Consultation PDF Request Attributes Read/Set:** Reads `reqId` (**attribute wins over parameter**), `ConsultationSignatureService.SIGNATURE_IMAGE_OVERRIDE_ATTRIBUTE` (`byte[]`), `ConsultationSignatureService.SUPPRESS_SIGNATURE_ATTRIBUTE` (`Boolean`), and `ConsultationPreviewOverlay` preview fields; sets `errorMessage` on signature verification/rendering failure.

---

## Behavioral Requirements

### 1. `ImagePDFCreator`

1. **Path Security Validation:**
   - Reject null or blank `imagePath` by throwing `DocumentException`.
   - Read `DOCUMENT_DIR` from `CarlosProperties.getInstance().getProperty("DOCUMENT_DIR")`. Reject null or blank `DOCUMENT_DIR` with `DocumentException`.
   - Validate the target image file against the configured `DOCUMENT_DIR` using `PathValidationUtils.validateExistingPath(...)`. Catch `SecurityException`, log an error without leaking raw paths, and throw `DocumentException("Invalid image path")`.
2. **Bounded Decoding & PDF Generation:**
   - Enforce strict resource bounds before allocating raster buffers or decoding frames (maximum image file size, maximum pixel width/height, maximum total pixels per frame, and maximum TIFF page/frame count) to prevent image/TIFF decompression-bomb OOM DoS. Reject oversized inputs with a checked `DocumentException`.
   - Create a `PageSize.LETTER` OpenPDF `Document` with creator `"CARLOS EMR"` writing to `os`.
   - Classify TIFF files strictly by ASCII lowercase (`Locale.ROOT`) `.tif` or `.tiff` extension (with narrow `@SuppressFBWarnings("IMPROPER_UNICODE")` if flagged):
     - Open via `ImageIO.createImageInputStream(...)` and discover an `ImageReader` via `ImageIO.getImageReaders(...)` (TwelveMonkeys TIFF plugin), always disposing the reader in `finally`.
     - Throw a checked `DocumentException` when the input stream is null, no reader exists, or the reported frame count is `<= 0` or exceeds the configured frame cap.
     - Iterate sequentially through each readable frame (checking frame dimensions against pixel caps before decoding), skipping null frames with a warning. For each decoded frame: convert to an OpenPDF `Image`, scale proportionally to fit within `500 × 700` pt whenever width exceeds `500` pt or height exceeds `700` pt, position at `(20, 20)`, start a new page, render the 1-based Unicode-safe caption `<imageTitle> - page <N>` via `PdfFonts.paragraph(..., PdfFonts.getFont(FontFactory.HELVETICA, 12))`, and draw the image onto `writer.getDirectContent()`.
   - For all other supported raster formats (JPEG, PNG, GIF, BMP):
     - Validate file size and image dimensions against bounds, load the image (wrapping failures in `DocumentException`), scale to fit `500 × 700` pt when larger, position at `(20, 20)`, open the document, and draw onto `writer.getDirectContent()`.
   - **Zero-Page & Primary-Exception Safety (CRITICAL):** Track whether at least one page was written and whether a primary exception occurred. If zero pages were written (e.g., an all-null or unreadable TIFF), throw a checked `DocumentException` rather than letting `document.close()` throw OpenPDF's unchecked `ExceptionConverter("The document has no pages.")`. When closing `document` and `writer` in `finally`, suppress close-time `ExceptionConverter` errors whenever a primary exception is already propagating (or only open `document` once renderable image content is ready).

### 2. `ConsultationPDFCreator`

1. **Construction Mode Guards:**
   - `printPdf(LoggedInInfo)` is valid ONLY on request-constructed instances; calling `printPdf(LoggedInInfo)` on a `ConsultationLetterDto`-constructed instance MUST fail cleanly with `IllegalStateException` (never NPE or corrupt state).
   - `printLetter()` is valid ONLY on `ConsultationLetterDto`-constructed instances; calling `printLetter()` on a request-constructed instance MUST fail cleanly with `IllegalStateException`.
2. **Fonts & Unicode / CJK Fidelity:**
   - Initialize base font via `PdfFonts.createFont(BaseFont.HELVETICA, BaseFont.CP1252, BaseFont.NOT_EMBEDDED)` with 10pt regular body font, 12pt regular heading font, and 12pt bold heading font.
   - Render **all** clinical, demographic, letterhead, header, and footer text using `PdfFonts.phrase(...)` and `PdfFonts.addText(...)` so CJK, accented, and non-Latin characters render via bundled fallback fonts without dropping glyphs.
3. **Request-Path Resolution & Anti-IDOR Invariant:**
   - **"Attribute wins" precedence:** Read `request.getAttribute("reqId")`; pass it to `EctConsultationFormRequestUtil.estRequestFromId(...)` whenever non-null, falling back to `request.getParameter("reqId")` ONLY when the attribute is null.
   - **Preview overlay:** When `ConsultationPreviewOverlay.requested(request)` is true, apply `ConsultationPreviewOverlay.apply(reqFrm, request, ConsultationPreviewOverlay.appointmentInstructionLabelResolver(loggedInInfo))`.
   - Resolve `ResourceBundle` `"oscarResources"` using the request locale (or `letter.locale()` on the DTO path) and look up keys under prefix `"encounter.oscarConsultationRequest.consultationFormPrint."`.
4. **Signature Precedence & Fail-Closed Contract:**
   - Evaluate signature rendering in strict precedence order:
     1. **`SUPPRESS_SIGNATURE_ATTRIBUTE == Boolean.TRUE` wins over everything:** Do NOT render any signature (even when override bytes or a stored signature ID are present).
     2. **Non-empty `SIGNATURE_IMAGE_OVERRIDE_ATTRIBUTE` (`byte[]`):** Render the supplied override bytes directly without consulting `DigitalSignatureManager`.
     3. **Non-blank stored signature ID:** Parse as `int` (non-numeric fails closed). Load `DigitalSignatureManager.getDigitalSignatureMetadata(parsedId)` and verify ALL of: metadata non-null, `metadata.getModuleType() == ModuleType.CONSULTATION`, `metadata.getDemographicId() != null`, and `metadata.getDemographicId() == Integer.parseInt(demoNo)`. Load full `DigitalSignatureManager.getDigitalSignature(parsedId)` and verify non-null, non-empty `signatureImage` bytes. Any validation, ownership, decoding, or runtime failure fails closed.
   - **Image scaling & alignment:** Set `image.setBorder(0)`, scale signature image to `Math.min(40f, Math.min(200f * 100f / plainWidth, 60f * 100f / plainHeight))` percent (safely treating `<= 0` source dimensions as `40f`), and render **left-aligned inside the right column** underneath the localized `msgSignature` label.
   - **Failure & Open/Close Ordering (CRITICAL):**
     - Assemble the complete consultation layout (including signature verification/decoding and logo loading) **BEFORE calling `document.open()`** (or suppress `document.close()` exceptions whenever a primary exception is active) so OpenPDF's `ExceptionConverter("The document has no pages.")` NEVER masks a signature failure into an unhandled HTTP `500`.
     - On the **request path (`printPdf`)**: When signature resolution, verification, or decoding fails, set `request.setAttribute("errorMessage", "The consultation request could not be printed because its stored signature could not be verified or rendered.")` (when `request != null`) and throw a checked `DocumentException`.
     - On the **request-free DTO path (`printLetter`)**: Missing or unreadable requested signature bytes record `Omission.SIGNATURE`. Return an unmodifiable `Set<Omission>`.
5. **Logo Precedence, Bounds & Absent-Logo Omission Rules:**
   - On the request path, request a logo when `CarlosProperties` property `"faxLogoInConsultation"` is non-null, resolving the file via `ClinicLogoUtility.resolveConsultationLogo(siteName)`.
   - **Precedence & Absent-Logo Rule:** When `logoRequested` is `true`, prefer supplied `logo` bytes (`letter.images().logo()`) over `logoFile`; when reading a `logoFile` (or any image path helper), validate path containment via `PathValidationUtils` against the trusted configured logo/document directory and read with a strict upper byte bound (never unbounded `Files.readAllBytes`). If neither `logo` bytes nor an existing `logoFile` is present (an uninstalled/absent configured logo file), print no logo and do **NOT** record `Omission.LOGO`. Record `Omission.LOGO` ONLY when supplied `logo` bytes or an existing `logoFile` fail validation, reading, size bounds, or image decoding.
   - **Wide Banner Logo Fit:** Set `image.setBorder(0)` and scale logos proportionally to fit inside column 1 (`width <= 266pt` and `height <= 50pt`, fitting within the column cell width so wide banner logos never overflow column 1).
6. **Layout, Pagination, Typography & Clinical Data Parity:**
   - **Pagination (`setSplitLate(false)`):** Set `setSplitLate(false)` on **BOTH** the outer main layout `PdfPTable` AND the nested consultation-detail `PdfPTable` so long clinical histories flow naturally across pages without pushing the entire clinical block onto page 2.
   - **Document Metadata:** Set PDF creator `"CARLOS EMR"` and PDF title appropriately.
   - **Letterhead:** If `letterheadName` starts with `"prog_"`, resolve program name via `ProgramDao.getProgramName(Integer.parseInt(substring(5)))`. Else if not `"-1"` and not equal to `clinic.getClinicName()`, resolve provider via `new RxProviderData().getProvider(letterheadName)` (stripping `"Dr. "` from first name unless `"Dr".equals(letterheadTitle)`); fall back to `clinic.getClinicName()`. Use letterhead address/phone/fax when non-blank, otherwise clinic address (`city, province. postal`) and clinic phone/fax. Render clinic header name, address, and telecom using **12pt regular heading font**.
   - **Date line & Reply header:** Render the date line using **12pt regular heading font** with **5pt padding** (`msgDate` + `pwb` when `"1".equals(patientWillBook)` else `referralDate`). Render reply instructions using **12pt bold heading font** in priority order: `"1".equals(patientWillBook)` (`msgPleaseReplyPatient`) → `CONSULTATION_APPOINTMENT_INSTRUCTIONS_LOOKUP` (`appointmentInstructionsLabel`) → `IsPropertiesOn.isMultisitesEnable()` (`"Please reply"`) → `msgPleaseReplyPart1 + clinicName + msgPleaseReplyPart2`.
   - **Specialist & Optional Fax Copy-To:** Consultant name, urgency (`"1"`→`msgUrgent`, `"2"`→`msgNUrgent`, `"3"`→`msgReturn`, null/other→blank — never NPE), service name, phone, fax, address (`<br>`/`<br/>`→`\n`, `&nbsp;`→` `). When fax copy-to recipients are present on a faxed consultation context, render them in a **two-column** layout under `"Fax Copy(s) to:"`, formatting each recipient via `FaxDestination.storedContact(rawFax)`.
   - **Patient block:** Name, address, phone, cell, work, email, DOB + `" (y/m/d)"`, sex, health card `(<type>) <num> <version>`, chart number (preserving Chart No. row placement). When `!"1".equals(patientWillBook)`, include appointment date and formatted 12-hour time (`3`, `5`, `PM` → `"3:05 PM"`; blank hour → `""`; out-of-range values printed verbatim).
   - **Clinical details:** Render the reason for consultation directly without adding a redundant extra `"Reason for consultation:"` sub-heading; include conditional sections for `clinicalInformation` (`len > 1`), `concurrentProblems` (`len > 0`, configurable `significantConcurrentProblemsTitle` fallback `msgSigProb`), `currentMedications` (`len > 1`, configurable `currentMedicationsTitle` fallback `msgCurrMed`), and `allergies` (`len > 1`).
   - **Footer & Fax Footer Scope:** Render referring practitioner (`printPDF_referring_prac="yes"`) and Family Doctor / MRP (`mrp_model="yes"`), formatting provider name + billing number as `<name> (<ohipNo>)` when non-empty and **trimming leading/trailing whitespace** when either part is empty; missing/removed provider rows MUST NOT NPE. **Omit `msgFaxFooterMessage` on non-fax printouts and DTO/CDS exports** (render the fax footer ONLY on actual fax transmissions).

### 3. Consultation Fax Action & Submission Service (`encounter/oscarConsultationRequest/ConsultationFormFax`)

Include complete **contract-level JavaDoc** on the submission service's public submission method documenting preconditions, transactional commit/uncertain-outcome invariants, and file-cleanup guarantees.

1. **Strict Gate Ordering:**
   - **Step 1 (`_con` READ):** Verify `SecurityInfoManager.hasPrivilege(loggedInInfo, "_con", "r", null)`; throw `SecurityException` if denied.
   - **Step 2 (`cancel` short-circuit):** If `"cancel".equals(method)`, immediately return `"cancel"` (no `_fax` check, no POST check, no side effects).
   - **Step 3 (`_fax` READ & WRITE):** Verify BOTH `_fax` WRITE and `_fax` READ; throw `SecurityException` if either is absent.
   - **Step 4 (POST-only gate):** If `!"POST".equals(request.getMethod())`, set `Allow: POST`, send HTTP `405` (`"Method not allowed"`), and return `NONE`.
   - **Step 5 (Feature flag):** Verify `CarlosProperties.getInstance().isConsultationFaxEnabled()`; throw `SecurityException("consultation fax is disabled")` if disabled.
   - **Step 6 (Patient & Consultation Ownership — Single DAO Lookup):** Parse `demographicNo` (trimmed `int`) and enforce `SecurityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographicNoValue)` and `_con` WRITE for `String.valueOf(demographicNoValue)`. Parse `requestId` (`int`), load `ConsultationRequestDao.find(Integer.valueOf(reqIdValue))` **once** (no redundant double lookup), and verify non-null with `consultation.getDemographicId() == demographicNoValue`.
   - **Step 7 (Anti-Alias Conflict Check):** If raw `request.getParameter("reqId")` is present and not equal to verified `reqId`, throw `SecurityException("conflicting consultation request")`.
2. **Sender, Copy-To Validation & Recipient Cap (Before Any File Creation):**
   - Set request attributes `reqId` and `demographicId` to the verified IDs.
   - Fetch `FaxRouting.supportedAccounts(FaxConfigDao.findAll(null, null))`.
   - Combine `FaxCoverForm.nativeCopies(request)` with JSON fragments parsed from `faxRecipients[]` (each entry wrapped as `"{" + entry + "}"` and parsed into `ObjectNode` → `new FaxRecipient(jsonObject)`). **Strict all-or-nothing parsing:** if ANY copy-to entry fails to parse, abort the entire batch (0 jobs queued), set `errorMessage`, and return `"error"`.
   - Match active `FaxConfig` via `faxConfig.isActive() && FaxDestination.sameAccount(faxConfig.getFaxNumber(), senderFaxNumber)`. If none matches, set `errorMessage` using wording that matches live clinical/Playwright expectations (containing both `"could not be sent"` and `"not configured"`, e.g., `"The consultation fax could not be sent because the selected sender fax account is not configured or active."`) and return `"error"`.
   - Populate the cover-page `FaxAccount` from the **matched active `FaxConfig`** and `ClinicDAO.getClinic()`: set the normalized fax number (`matchedConfig.getFaxNumber()`), `FaxNumberOwner` (sender/clinic display name), `SubText` (clinic address/details), `sender` name (`from`), and `sendersPhone` — never leaving cover-page `FaxAccount` with an unnormalized number or blank `FaxNumberOwner`/`SubText`.
   - Validate and deduplicate primary recipient + all copies in insertion order (`LinkedHashMap<String, FaxRecipient>`) using `FaxDestination.readTyped(rawFax)` and `FaxDestination.forQueue(number, matchedConfig.getProviderType())`.
     - **Recipient Cap:** Enforce a bounded maximum number of recipients per submission (e.g., 50); if exceeded, abort before PDF rendering, set `errorMessage`, and return `"error"`.
     - On `FaxNumberRefusedException`: set `request.setAttribute("phoneFaxError", refused.getMessage())` (retaining the raw message key) AND pass the **localized** message `refused.userMessage(request)` into the correction workflow banner (`preview`).
     - On `FaxProviderException`: enter the correction workflow with `FaxCoverForm.providerRefusal(request)` (`preview`).
     - **Correction workflow:** When `"consultRequest".equals(transType)`, invoke `EctConsultationFormRequest2Action.describeFaxCoverAttachments(...)`; set request attributes `transactionType = "CONSULTATION"`, `demographicNo`, `transType`, `accounts` (filtered to active accounts), and delegate to `FaxCoverForm.correction(request, localizedMessage, recipient, recipientFaxNumber, senderFaxNumber, copies)`.
3. **PDF Rendering, Promotion & Job Batch Assembly:**
   - Render combined consultation PDF via `DocumentAttachmentManager.renderConsultationFormWithAttachments(request, response)`. **NEVER swallow `SecurityException` inside general `RuntimeException` catches** — rethrow `SecurityException` immediately; map `PDFGenerationException` and non-security `RuntimeException` to `errorMessage` + `"error"`.
   - Promote temp file into the clinic document store via `NioFileManager.promoteApplicationTempFile(faxPdf)`. Always validate and clean up residual application-temp `renderedSource` in `finally` via `PathValidationUtils.validateApplicationTempPath`.
   - **Null-check promotion result:** If `promoteApplicationTempFile` returns `null` or a path with `getFileName() == null` (or throws `FilePromotionException`), set `errorMessage`, clean up `renderedSource`, and return `"error"` without calling `addCoverPage` or entering the recipient loop.
   - For each deduplicated destination, build a `FaxJob` (`Direction.OUT`, `STATUS.WAITING`, `fax_line = matchedConfig.getFaxNumber()`, `user = matchedConfig.getFaxUser()`, `oscarUser = providerNo`, `demographicNo = demographicNoValue`). If `coverpage == true`, prepend cover page via `FaxManager.addCoverPage(loggedInInfo, noteOrComments, faxRecipient, senderAccount, promotedPdf)` (falling back to `comments` when `note` is empty), tracking each generated file in the attempt-file list.
   - Verify `EDocUtil.getPDFPageCount(pdfToFax.toString()) > 0` (abort batch with `IOException` if `<= 0` or missing filename).
   - **Canonical Attempt-File Deletion Guard (CRITICAL):** Whenever deleting files in the attempt-file list (either on pre-commit failure or post-commit unreferenced cleanup), validate the original attempt path against canonical `DOCUMENT_DIR` via `PathValidationUtils.validateExistingPath(attemptPath.toFile(), documentDir)` AND verify canonical path equality `attemptPath.toRealPath().equals(resolvedDocPath.toRealPath())` before deleting — preventing filename collisions from deleting unrelated patient documents in `DOCUMENT_DIR`.
   - On any pre-commit preparation failure (`DocumentException`, `IOException`, non-security `RuntimeException`), delete all validated attempt files, set `printError = Boolean.TRUE`, and return `"error"`.
4. **Transactional Commit, Uncertain Outcome Safety & Post-Commit Audit (CRITICAL):**
   - Call `FaxManager.persistAndLogConsultationFaxJobs(loggedInInfo, builtFaxJobs, reqIdValue)`.
   - **Uncertain Commit Invariant:** If `persistAndLogConsultationFaxJobs` throws `RuntimeException` (other than `SecurityException`):
     - **MUST NOT delete ANY file in the attempt-file list** (a lost commit acknowledgement may have left `WAITING` jobs referencing those files).
     - Set HTTP status `503` (`HttpServletResponse.SC_SERVICE_UNAVAILABLE`) and return `"faxUncertain"`.
   - On commit success:
     - Clean up ONLY unreferenced attempt files (retaining every filename referenced by `builtFaxJobs`, applying the canonical `DOCUMENT_DIR` + `toRealPath()` guard).
     - Invoke `LogAction.addLog(provider_no, LogConst.SENT, LogConst.CON_FAX, "CONSULT " + reqId)` inside a `try/catch (RuntimeException)` so a secondary legacy audit failure logs a warning and **NEVER flips a committed fax into an error**.
     - Set `request.setAttribute("faxSuccessful", true)` and return `SUCCESS`.

### 4. Consultation Print Action & Packet Assembler Service (`encounter/oscarConsultationRequest/printPdf2`)

1. **Authorization & Stored Patient Ownership (Single DAO Lookup):**
   - Enforce `_con` READ (`SecurityException` if denied).
   - Resolve `reqId`: read `request.getAttribute("reqId")`, overriding with `request.getParameter("reqId")` ONLY when the request parameter is **non-null and non-blank** (a blank `reqId` parameter MUST be treated as absent so it never shadows a server-set `reqId` attribute).
   - Parse trimmed `reqId` as `int` and load `ConsultationRequestDao.find(Integer.valueOf(requestId))` **once** to obtain `ownerDemographicNo`. If missing, malformed, or unknown → set `printError = Boolean.TRUE` and return `"error"`.
   - Enforce `SecurityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, ownerDemographicNo)` AND `SecurityInfoManager.hasPrivilege(loggedInInfo, "_con", "r", String.valueOf(ownerDemographicNo))`; deny with `SecurityException`.
   - Emit a PHI-safe `LogAction` read audit entry recording the logged-in provider, `ownerDemographicNo`, and verified consultation request ID (never clinical contents or filenames).
2. **Ownership Filtering & Non-Included Notice Pages:**
   - Filter attached documents via `AttachmentOwnershipService.retainOwned(DocumentType.DOC, ownerDemographicNo, EDocUtil.listDocs(..., ATTACHED), EDoc::getDocId)`.
   - Fetch `listedLabs` via `CommonLabResultData.populateLabResultsData(..., ATTACHED)`; retain only owned renderable HL7 labs via `AttachmentOwnershipService.retainOwned(DocumentType.LAB, ownerDemographicNo, AttachmentOwnershipService.renderableLabsOnly(listedLabs), LabResultData::getSegmentID)`.
   - Filter attached eForms via `AttachmentOwnershipService.retainOwned(DocumentType.EFORM, ownerDemographicNo, ConsultationManager.getAttachedEForms(reqId), ...)`.
   - When items are omitted by ownership filtering, log ONLY the omitted count and document type (never IDs or PHI).
   - Resolve `readerLocale = LocaleUtils.resolveBundleLocale(request)` and describe non-included labs (`ConsultationLabsNotIncluded.describe(...)`) and non-included attachments (`ConsultationAttachmentsNotIncluded.describe(...)`).
3. **Fail-Closed Packet Assembly Order (Direct Constructors, Zero Request-Attribute Tunneling):**
   - Every attachment helper MUST **fail closed** (throwing a checked/wrapped assembly exception so `printError = Boolean.TRUE` + `"error"` is returned pre-commit) on any null or malformed clinical attachment (eForm, document, lab, HRM report, encounter form) or unsupported printable `EDoc` type — **NEVER silently skip or drop an attached clinical item**.
   - Propagate `SecurityException` for authorization denials cleanly; wrap unexpected attachment `RuntimeException`s into a controlled assembly failure so they fail closed cleanly before committing HTTP headers.
   - Pin `request.setAttribute("reqId", verifiedReqIdStr)` before invoking `ConsultationPDFCreator`.
   - Assemble parts in exact order:
     1. Consultation letter via `new ConsultationPDFCreator(request, buffer).printPdf(loggedInInfo)`.
     2. `ConsultationLabsNotIncluded.noticePage(...)` (if non-empty).
     3. `ConsultationAttachmentsNotIncluded.noticePage(...)` (if non-empty).
     4. Attached owned eForms via `faxManager.renderFaxDocument(loggedInInfo, TransactionType.EFORM, id, demographicId)` (fail closed on null/malformed eForm entry; validate returned temp path via `PathValidationUtils.validateApplicationTempPath`; wrap `PDFGenerationException` naming the eForm; register opened `InputStream` and temp file for `finally` cleanup).
     5. Attached owned printable documents (`EDoc.isPrintable()`):
        - **Lazy `DOCUMENT_DIR` resolution:** Read `DOCUMENT_DIR` only upon encountering the first printable stored document; verify non-blank AND **`resolvedDocDir.isDirectory()`** (else throw `IOException` before writing headers/bytes).
        - Image docs (`isImage()`): validate stored filename with `PathValidationUtils.validatePathComponent` + `validateExistingPath`, then invoke **`new ImagePDFCreator(validatedFile.getAbsolutePath(), title, out)`** directly (zero request-attribute tunneling!).
        - PDF docs (`isPDF()`): validate stored filename via `PathValidationUtils.validatePathComponent` and confine canonical file inside `DOCUMENT_DIR` via `PathValidationUtils.validateExistingPath` (wrapping failures in a message-safe `IOException` without leaking stored filenames).
        - Any printable `EDoc` that is neither image nor PDF: **fail closed** (never silently drop).
     6. Attached owned renderable HL7 labs (**P0 Anti-Exfiltration Fix**): fail closed on null/blank `lab.getSegmentID()`; invoke **`new LabPDFCreator(out, lab.getSegmentID(), loggedInInfo.getLoggedInProviderNo())`** directly (NEVER `new LabPDFCreator(request, out)` and NEVER `request.setAttribute("segmentID", ...)`!) plus `addEmbeddedDocuments(...)` using an application-owned temp file from `NioFileManager.saveTempFile` confined via `PathValidationUtils.validateApplicationTempPath`.
     7. Attached HRM reports: coerce `report.get("id")` from **any `Number` OR ASCII digits-only `String`** (failing closed on null, non-numeric, or overflowing IDs — never silently skipping!), then invoke `new HRMPDFCreator(output, hrmId, loggedInInfo).printPdf()`.
     8. Attached encounter forms: fail closed on null/malformed form entry; resolve via `FormShortcutRouteResolver.resolve(...)` + `FormTransportContainer` + `faxManager.renderFaxDocument(loggedInInfo, TransactionType.FORM, container)` (validate temp path via `PathValidationUtils.validateApplicationTempPath`; wrap failures in `PDFGenerationException` naming the form; register opened `InputStream` and temp file for `finally` cleanup).
4. **Fail-Closed Concatenation, Safe Temp Cleanup & Response Streaming:**
   - Concatenate all parts into an in-memory buffer via `int skipped = ConcatPDF.concat(parts, buffer)`.
   - **Fail-closed invariant:** If `skipped > 0`, throw `IOException` BEFORE setting response headers or writing any bytes.
   - Check `response.isCommitted()`: if already committed, **log a warning/error** (never silently drop the PDF with zero logging) and return `NONE`. Otherwise set `Content-Type: application/pdf` and `Content-Disposition: inline; filename="combinedPDF-<yyyy-mm-dd.hh.mm.ss>.pdf"`, write buffer to `response.getOutputStream()`, and return `NONE`.
   - **Cleanup in `finally`:** Close EVERY opened `InputStream` (warn-logging close errors so cleanup failures never convert a successful print into `"error"`), delete temporary attachment files validated via `PathValidationUtils.validateApplicationTempPath`, and remove **ONLY per-render unique empty temporary subdirectories** (NEVER deleting shared `tempPDF` or `tempDirectory` roots).
   - On `DocumentException`, `IOException`, or `PDFGenerationException`: if `response.isCommitted()`, log an error and return `NONE` (never forward `"error"` JSP into binary output); otherwise set `printError = Boolean.TRUE` and return `"error"`.

---

## Security & Privacy

- **Anti-IDOR & Cross-Patient Lab Isolation (P0):** `ConsultationPDFCreator` gives `request.getAttribute("reqId")` strict precedence over `request.getParameter("reqId")`; consultation print ALWAYS uses direct `new LabPDFCreator(out, lab.getSegmentID(), providerNo)` and `new ImagePDFCreator(path, title, out)` with zero `HttpServletRequest` attribute tunneling so client query parameters can never substitute another patient's HL7 lab; consultation fax rejects conflicting `reqId` aliases and verifies `consultation.demographicId == demographicNo`.
- **Signature Integrity & Ownership:** Consultation signatures require `ModuleType.CONSULTATION` and exact patient match; tampered or unreadable stored signatures fail closed before `document.open()` (`DocumentException` + `errorMessage`) without OpenPDF `ExceptionConverter` masking.
- **Path Traversal Confinement & Canonical Deletion Guard:** `ImagePDFCreator`, `ConsultationPDFCreator` logo/image helpers, and consultation print confine all document paths inside `DOCUMENT_DIR` via `PathValidationUtils`; consultation fax verifies both `DOCUMENT_DIR` containment and `toRealPath()` equality before deleting attempt files; temp-directory cleanup deletes only unique empty per-render subdirs.
- **Resource & DoS Bounds:** `ImagePDFCreator` enforces pixel, total-pixel, file-size, and TIFF frame caps; `ConsultationPDFCreator` bounds logo/image byte reads; consultation fax enforces a recipient count cap and never swallows `SecurityException`.
- **No PHI in Logs & Complete Read/Send Auditing:** Never log patient names, fax numbers, filenames, or exception chains carrying stored file paths; log only exception class names, omitted counts, and non-PHI status messages; emit PHI-safe `LogAction` audit entries on consultation fax sends and consultation print exports.
- **No Silent Data Loss on Uncertain Fax Commit:** Never delete prepared fax PDFs on `RuntimeException` from `persistAndLogConsultationFaxJobs`; return HTTP `503` + `"faxUncertain"`.

---

## Acceptance Criteria

1. All four components are cleanly implemented under `GPL-2.0-or-later` using Java 25 and CARLOS MVC conventions, with fresh CARLOS MVC class names for the two Tier C Struts actions wired in `struts-encounter.xml`, and with strictly minimal Tier B ABI matching the exact public constructors and methods declared in External Contracts above.
2. `ImagePDFCreator` confines paths to `DOCUMENT_DIR`, enforces pixel/frame/file-size bounds, renders standard images and multi-page TIFFs with Unicode-safe `<imageTitle> - page <N>` captions scaled to `500 × 700` pt, throws checked `DocumentException` on zero pages, and closes PDF resources reliably.
3. `ConsultationPDFCreator` guards DTO vs request modes cleanly, assembles layout before `document.open()` (never masking signature failures), sets `setSplitLate(false)` on both outer and nested tables, validates/bounds logo and image reads via `PathValidationUtils`, fits wide banner logos (`<= 266pt`), handles absent-logo omission & precedence accurately, omits `msgFaxFooterMessage` on non-fax/CDS printouts, preserves clinical typography/layout parity, and renders CJK text via `PdfFonts`.
4. The consultation fax action implements `NoParameters` (reading ONLY the active POST fields directly into an immutable Java 25 record and exposing public no-arg + `@Autowired` DI constructors), enforces exact gate ordering and single `ConsultationRequestDao.find`, uses canonical `DOCUMENT_DIR` + `toRealPath()` deletion guards, null-checks `promoteApplicationTempFile`, displays localized `refused.userMessage(request)`, uses missing-sender wording matching both Playwright suites (`/could not be sent/i`, `/not configured/i`), populates normalized cover-page `FaxAccount`, caps recipients, never swallows `SecurityException`, documents `submit` with contract-level JavaDoc, and preserves HTTP `503` + `"faxUncertain"` without file deletion on commit uncertainty.
5. The consultation print action uses direct `new ImagePDFCreator(path, title, out)` and `new LabPDFCreator(out, lab.getSegmentID(), providerNo)` (zero `HttpServletRequest` tunneling), fails closed on null/malformed/unsupported attachments, coerces HRM `"id"` from `Number` or digits `String`, checks `resolvedDocDir.isDirectory()`, treats blank `reqId` parameter as absent, logs on `response.isCommitted()`, cleans only unique empty per-render temp subdirs, and emits a PHI-safe `LogAction` read audit.
6. Role B `r2` includes a pure black-box PDFBox Unicode test class named **`ConsultationPdfUnicodeUnitTest`** (preserving the class name required by `scripts/check-report-fonts.sh:35`, calling `new ConsultationPDFCreator(letter, out).printLetter()` with zero reflection) and follows strict BDD method naming (`should<Action>_<preposition><Condition>`) across all new JUnit 5 tests.
7. `Batch5CharacterizationTest` and fresh Role B JUnit 5 BDD suites pass offline (`mvn -o test`), Checkstyle/SpotBugs/PMD pass, and in Phase C all consultation Playwright gates pass cleanly.
