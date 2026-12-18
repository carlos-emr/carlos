# Clean-Room Specification — Track 1 Batch 5: Consultation PDF Generation, Image PDF & Consultation Fax/Print

## Scope & Purpose

This specification defines the observable external contracts, behavioral requirements, security invariants, and acceptance criteria for **Track 1 Batch 5** of CARLOS EMR (`release/2026.08`): consultation request PDF rendering, image-to-PDF conversion, consultation fax queuing, and consultation print packet assembly.

Batch 5 comprises four components:

1. **`io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ImagePDFCreator`** — **Tier B** OpenPDF utility (`extends PdfPageEventHelper`) converting standard image files (JPEG, PNG, GIF, BMP) and multi-page TIFF files into Letter-sized PDF documents confined to `DOCUMENT_DIR`.
2. **`io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationPDFCreator`** — **Tier B** OpenPDF facade (`extends PdfPageEventHelper`) generating formatted clinical consultation referral letters from either an HTTP request / fax form or a request-free `ConsultationLetterDto`. Internal layout, data resolution, and image/signature helpers MUST be decomposed into clean CARLOS MVC collaborators while keeping the required public API intact.
3. **Consultation Fax Struts Action** — **Tier C** (must be implemented under a fresh, role-named CARLOS MVC Struts 7 `*2Action` + `@Service` collaborator), mapped in `struts-encounter.xml` to Tier A `<action name="encounter/oscarConsultationRequest/ConsultationFormFax">`. Renders, validates, promotes, and transactionally queues outbound consultation fax jobs for the primary specialist and copy-to recipients.
4. **Consultation Print Struts Action** — **Tier C** (must be implemented under a fresh, role-named CARLOS MVC Struts 7 `*2Action` + `@Service` collaborator), mapped in `struts-encounter.xml` to Tier A `<action name="encounter/oscarConsultationRequest/printPdf2">`. Assembles and streams a combined inline PDF packet containing the consultation letter, localized non-included notice pages, and all patient-owned attachments (eForms, documents, renderable HL7 labs, HRM reports, and encounter forms).

---

## External Contracts

### Tier A Struts Action Routes (`struts-encounter.xml`)

| Action Name | HTTP Method | Required Privileges | Configured Results |
|---|---|---|---|
| `encounter/oscarConsultationRequest/ConsultationFormFax` | `POST` only (except `method="cancel"` no-op navigation) | `_con` READ (for cancel); `_con` READ + `_fax` READ + `_fax` WRITE + patient record access + patient-scoped `_con` WRITE (for fax) | `preview` (`/WEB-INF/jsp/fax/CoverPage.jsp`), `faxUncertain` (`/WEB-INF/jsp/encounter/oscarConsultationRequest/FaxSubmissionUncertain.jsp`), `success` (`ConfirmConsultationRequest.jsp`), `error` (`/encounter/ViewRequest?error=true`), `attachform` (`/form/forwardshortcutname`), `cancel` (`/encounter/ViewRequest`), `NONE` (on HTTP 405) |
| `encounter/oscarConsultationRequest/printPdf2` | `GET` / `POST` (forwarded from `RequestConsultation` or invoked directly) | `_con` READ + patient record access + patient-scoped `_con` READ | `NONE` (direct `application/pdf` stream), `error` (`/encounter/ViewRequest?error=true`), `attachform` (`/form/forwardshortcutname`) |

### Tier B Preserved Java API Contracts

1. **`io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ImagePDFCreator`** (`public class ... extends org.openpdf.text.pdf.PdfPageEventHelper`):
   - `public ImagePDFCreator(HttpServletRequest request, OutputStream os)` — reads `imagePath` and `imageTitle` from `request.getAttribute(...)`.
   - `public ImagePDFCreator(String imagePath, String imageTitle, OutputStream os)`
   - `public void printPdf() throws IOException, DocumentException`
2. **`io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationPDFCreator`** (`public class ... extends org.openpdf.text.pdf.PdfPageEventHelper`):
   - `public static final class SignatureRenderingException extends IllegalStateException` with `public SignatureRenderingException(String message, Throwable cause)`
   - `public enum Omission { SIGNATURE, LOGO }`
   - `public ConsultationPDFCreator(HttpServletRequest request, OutputStream os)`
   - `public ConsultationPDFCreator(EctConsultationFaxForm ectConsultationFaxForm, OutputStream os)`
   - `public ConsultationPDFCreator(ConsultationLetterDto letter, OutputStream os)`
   - `public void printPdf(LoggedInInfo loggedInInfo) throws DocumentException`
   - `public Set<Omission> printLetter() throws DocumentException`
   - `public Set<Omission> omissions()`

### Request Parameter & Attribute Contracts

- **Consultation Fax Struts Parameters (`@StrutsParameter` setters):** `method`, `recipient`, `from`, `recipientFaxNumber`, `sendersPhone`, `sendersFax`, `senderFaxNumber`, `comments`, `requestId`, `transType`, `demographicNo`, `faxRecipients` (`String[]` of JSON object body fragments), `coverpage` (`boolean`). Also reads raw request parameters `reqId` (conflict check), `consultResponsePage`, `note`, plus native copy-to parameters via `FaxCoverForm.nativeCopies(request)`.
- **Consultation Fax Request Attributes Set:** `reqId`, `demographicId`, `errorMessage`, `phoneFaxError`, `transactionType` (`"CONSULTATION"`), `demographicNo`, `transType`, `accounts`, `printError` (`Boolean.TRUE`), `faxSuccessful` (`true`).
- **Consultation Print Request Attributes Read/Set:** Reads `reqId` (attribute or parameter); sets `printError` (`Boolean.TRUE`) on pre-commit failure, and transient internal attributes `imagePath`, `imageTitle`, `segmentID` when invoking `ImagePDFCreator` / `LabPDFCreator`.
- **Consultation PDF Request Attributes Read/Set:** Reads `reqId` (**attribute wins over parameter**), `ConsultationSignatureService.SIGNATURE_IMAGE_OVERRIDE_ATTRIBUTE` (`byte[]`), `ConsultationSignatureService.SUPPRESS_SIGNATURE_ATTRIBUTE` (`Boolean`), and `ConsultationPreviewOverlay` preview fields; sets `errorMessage` on `SignatureRenderingException`.

---

## Behavioral Requirements

### 1. `ImagePDFCreator`

1. **Path Security Validation:**
   - Reject null or empty `imagePath` by throwing `DocumentException`.
   - Read `DOCUMENT_DIR` from `CarlosProperties.getInstance().getProperty("DOCUMENT_DIR")`. Reject null or empty `DOCUMENT_DIR` with `DocumentException`.
   - Validate `new File(imagePath)` against `new File(documentDir)` using `PathValidationUtils.validateExistingPath(...)`. Catch `SecurityException`, log an error without leaking raw paths, and throw `DocumentException("Invalid image path")`.
2. **PDF Generation:**
   - Create a `PageSize.LETTER` OpenPDF `Document` with creator `"CARLOS EMR"` and write to `os`.
   - Detect TIFF strictly by lowercase (`Locale.ROOT`) filename extension `.tif` or `.tiff`:
     - Read via `ImageIO.createImageInputStream(imageFile)` and `ImageIO.getImageReaders(iis)` (TwelveMonkeys TIFF plugin). Throw `DocumentException` if the stream is null, no `ImageReader` is found, or `reader.getNumImages(true) <= 0`.
     - For each page `c` in `0 .. numImages - 1`: read `BufferedImage`; if null, log warning and skip. Convert via `Image.getInstance(bufferedImage, null)`, scale to fit `500 × 700` pt whenever `scaledWidth > 500 || scaledHeight > 700`, position at `(20, 20)`, start a new page, add title paragraph `imageTitle + " - page " + (c + 1)` via `PdfFonts.paragraph(..., PdfFonts.getFont(FontFactory.HELVETICA, 12))` (CJK/Unicode safe), and add image to `writer.getDirectContent()`. Always dispose the `ImageReader` in `finally`.
   - For all other formats (JPEG, PNG, GIF, BMP):
     - Load via `Image.getInstance(imageFile.getAbsolutePath())` (wrapping any exception in `DocumentException`).
     - Scale to fit `500 × 700` pt if larger, position at `(20, 20)`, and draw onto `writer.getDirectContent()`.
   - Always close `document` (if open) and `writer` in nested `finally` blocks.

### 2. `ConsultationPDFCreator`

1. **Fonts & Unicode / CJK Fidelity:**
   - Initialize base font via `PdfFonts.createFont(BaseFont.HELVETICA, BaseFont.CP1252, BaseFont.NOT_EMBEDDED)` with 10pt regular body font, 12pt regular heading, and 12pt bold heading.
   - Render **all** clinical, demographic, header, and footer text using `PdfFonts.phrase(...)` and `PdfFonts.addText(...)` so CJK, accented, and non-Latin characters render via bundled fallback fonts without dropping glyphs.
2. **Request-Path Resolution & Anti-IDOR Invariant:**
   - **"Attribute wins" precedence:** Read `Object authorizedRequestId = request.getAttribute("reqId")`. Pass `(String) authorizedRequestId` to `EctConsultationFormRequestUtil.estRequestFromId(...)` whenever non-null; fall back to `request.getParameter("reqId")` ONLY when the attribute is null.
   - **Preview overlay:** When `ConsultationPreviewOverlay.requested(request)` is true, apply `ConsultationPreviewOverlay.apply(reqFrm, request, ConsultationPreviewOverlay.appointmentInstructionLabelResolver(loggedInInfo))`.
   - Resolve `ResourceBundle` `"oscarResources"` using `request.getLocale()` (or `letter.locale()` on the DTO path) and lookup keys under prefix `"encounter.oscarConsultationRequest.consultationFormPrint."`.
3. **Signature Precedence & Fail-Closed Contract:**
   - Evaluate signature rendering with strict precedence:
     1. **`SUPPRESS_SIGNATURE_ATTRIBUTE == Boolean.TRUE` wins over everything:** Do NOT render any signature (even if override bytes or a stored signature ID are present).
     2. **Non-empty `SIGNATURE_IMAGE_OVERRIDE_ATTRIBUTE` (`byte[]`):** Render the supplied override bytes directly without consulting `DigitalSignatureManager`.
     3. **Non-blank stored `reqFrm.signatureImg` ID:** Parse as `int` (non-numeric → throw `SignatureRenderingException`). Load `DigitalSignatureManager.getDigitalSignatureMetadata(parsedId)` and verify ALL of: `metadata != null`, `metadata.getModuleType() == ModuleType.CONSULTATION`, `metadata.getDemographicId() != null`, and `metadata.getDemographicId() == Integer.parseInt(reqFrm.demoNo)`. Load full `DigitalSignatureManager.getDigitalSignature(parsedId)` and verify non-null, non-empty `signatureImage` bytes. Any validation, ownership, or runtime error throws `SignatureRenderingException`.
   - **Image scaling:** Scale signature image to `Math.min(40f, Math.min(200f * 100f / plainWidth, 60f * 100f / plainHeight))` percent (handling `<= 0` source dimension safely as `40f`) and render right-aligned under the localized `msgSignature` label.
   - **Failure behavior:**
     - On the **request path (`printPdf`)**: If signature resolution or image decoding fails, catch `SignatureRenderingException`, set `request.setAttribute("errorMessage", "The consultation request could not be printed because its stored signature could not be verified or rendered.")` (when `request != null`), and throw `new DocumentException(e)`.
     - On the **request-free DTO path (`printLetter`)**: Require DTO construction (throw `IllegalStateException` if constructed from an `HttpServletRequest`). Missing or unreadable signature bytes record `Omission.SIGNATURE`; unreadable supplied `logo` bytes record `Omission.LOGO` (an uninstalled/absent configured logo file with no supplied bytes is NOT an omission). Return an unmodifiable `Set<Omission>` (also accessible via `omissions()`).
4. **Layout, Letterhead & Clinical Data Rules (BC/ON & Multisite):**
   - **Letterhead name resolution:** If `letterheadName` starts with `"prog_"`, resolve program name via `ProgramDao.getProgramName(Integer.parseInt(substring(5)))`. Else if not `"-1"` and not equal to `clinic.getClinicName()`, resolve provider via `new RxProviderData().getProvider(letterheadName)` (stripping `"Dr. "` from first name unless `"Dr".equals(letterheadTitle)`); fall back to `clinic.getClinicName()`. Use letterhead address/phone/fax when non-blank, otherwise clinic address (`city, province. postal`) and clinic phone/fax.
   - **Logo:** Requested on request path when `CarlosProperties` `"faxLogoInConsultation"` is non-null; resolved via `ClinicLogoUtility.resolveConsultationLogo(reqFrm.siteName)`, read fully (`readAllBytes()`) and scaled to fit `PageSize.LETTER.getWidth() * 0.5f × 50f`.
   - **Date line & Reply header:** Date line prints `msgDate` + (`pwb` if `"1".equals(patientWillBook)` else `referralDate`). Reply header priority: `"1".equals(patientWillBook)` (`msgPleaseReplyPatient`) → `CONSULTATION_APPOINTMENT_INSTRUCTIONS_LOOKUP` (`appointmentInstructionsLabel`) → `IsPropertiesOn.isMultisitesEnable()` (`"Please reply"`) → `msgPleaseReplyPart1 + clinicName + msgPleaseReplyPart2`.
   - **Specialist & Fax Copy-To:** Consultant name, urgency (`"1"`→`msgUrgent`, `"2"`→`msgNUrgent`, `"3"`→`msgReturn`, null/other→blank — never NPE), service name, phone, fax, address (`<br>`/`<br/>`→`\n`, `&nbsp;`→` `). When constructed with `EctConsultationFaxForm`, append `"Fax Copy(s) to:"` rows formatting each `FaxRecipient` via `FaxDestination.storedContact(rawFax)`.
   - **Patient block:** Name, address, phone, cell, work, email, DOB + `" (y/m/d)"`, sex, health card `(<type>) <num> <version>`, chart number. When `!"1".equals(patientWillBook)`, include appointment date and formatted 12-hour time (`3`, `5`, `PM` → `"3:05 PM"`; blank hour → `""`; out-of-range values printed verbatim without hiding).
   - **Clinical details:** Reason for consultation; conditional sections for `clinicalInformation` (`len > 1`), `concurrentProblems` (`len > 0`, configurable `significantConcurrentProblemsTitle` fallback `msgSigProb`), `currentMedications` (`len > 1`, configurable `currentMedicationsTitle` fallback `msgCurrMed`), and `allergies` (`len > 1`).
   - **Footer:** Referring practitioner (`printPDF_referring_prac="yes"`) and Family Doctor / MRP (`mrp_model="yes"`), each appending ` (<ohipNo>)` when non-empty. Missing/removed provider rows MUST NOT NPE (treat OHIP number as `""`).

### 3. Consultation Fax Action (`encounter/oscarConsultationRequest/ConsultationFormFax`)

1. **Strict Gate Ordering:**
   - **Step 1 (`_con` READ):** Verify `securityInfoManager.hasPrivilege(loggedInInfo, "_con", "r", null)`; throw `SecurityException` if denied.
   - **Step 2 (`cancel` short-circuit):** If `"cancel".equals(method)`, immediately return `"cancel"` (no `_fax` privilege check, no POST check, no side effects).
   - **Step 3 (`_fax` READ & WRITE):** Verify BOTH `_fax` WRITE and `_fax` READ; throw `SecurityException` if either is absent.
   - **Step 4 (POST-only gate):** If `!"POST".equals(request.getMethod())`, set `Allow: POST`, send HTTP `405` (`"Method not allowed"`), and return `NONE`.
   - **Step 5 (Feature flag):** Verify `CarlosProperties.getInstance().isConsultationFaxEnabled()`; throw `SecurityException("consultation fax is disabled")` if disabled.
   - **Step 6 (Patient & Consultation Ownership):** Parse `demographicNo` (trimmed int) and enforce `securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographicNoValue)` and `_con` WRITE for `String.valueOf(demographicNoValue)`. Parse `requestId` (int), load `ConsultationRequestDao.find(reqIdValue)`, and verify non-null with `consultation.getDemographicId() == demographicNoValue`.
   - **Step 7 (Anti-Alias Conflict Check):** If raw `request.getParameter("reqId")` is present and not equal to verified `reqId`, throw `SecurityException("conflicting consultation request")`.
2. **Sender & Copy-To Recipient Validation (Before Any File Creation):**
   - Populate `FaxAccount sender` from form fields (`senderFaxNumber`, `from`, `sendersPhone`) and `ClinicDAO.getClinic()` (`clinicName`, `clinicAddress`).
   - Set request attributes `reqId` and `demographicId` to the verified IDs.
   - Fetch `FaxRouting.supportedAccounts(faxConfigDao.findAll(null, null))`.
   - Combine `FaxCoverForm.nativeCopies(request)` with JSON fragments parsed from `faxRecipients[]` (each entry wrapped as `"{" + entry + "}"` and parsed into `ObjectNode` → `new FaxRecipient(jsonObject)`). **Strict all-or-nothing parsing:** if ANY copy-to entry fails to parse, abort the entire batch (0 jobs queued), set `errorMessage`, and return `"error"`.
   - Match active `FaxConfig` via `faxConfig.isActive() && FaxDestination.sameAccount(faxConfig.getFaxNumber(), senderFaxNumber)`. If none matches, set `errorMessage` and return `"error"`.
   - Validate and deduplicate primary recipient + all copies in insertion order (`LinkedHashMap<String, FaxRecipient>`) using `FaxDestination.readTyped(rawFax)` and `FaxDestination.forQueue(number, matchedConfig.getProviderType())` (`MIDDLEWARE` / `SRFAX`).
     - On `FaxNumberRefusedException`: set `request.setAttribute("phoneFaxError", refused.getMessage())` and return the correction workflow (`preview`).
     - On `FaxProviderException`: return the correction workflow with `FaxCoverForm.providerRefusal(request)` (`preview`).
     - **Correction workflow:** When `"consultRequest".equals(transType)`, invoke `EctConsultationFormRequest2Action.describeFaxCoverAttachments(...)`; set request attributes `transactionType = "CONSULTATION"`, `demographicNo`, `transType`, `accounts` (filtered to active accounts), and delegate to `FaxCoverForm.correction(request, message, recipient, recipientFaxNumber, senderFaxNumber, copies)`.
3. **PDF Rendering, Promotion & Job Batch Assembly:**
   - Render combined consultation PDF via `documentAttachmentManager.renderConsultationFormWithAttachments(request, response)` (catching `PDFGenerationException` / `RuntimeException` → set `errorMessage`, return `"error"`).
   - Promote temp file into clinic document store via `nioFileManager.promoteApplicationTempFile(faxPdf)` (catching `FilePromotionException` → set `errorMessage`, return `"error"`), always deleting residual application-temp `renderedSource` in `finally` after validating containment via `PathValidationUtils.validateApplicationTempPath`.
   - For each deduplicated destination, build a `FaxJob` (`Direction.OUT`, `STATUS.WAITING`, `fax_line = matchedConfig.getFaxNumber()`, `user = matchedConfig.getFaxUser()`, `oscarUser = providerNo`, `demographicNo = demographicNoValue`). If `coverpage == true`, prepend cover page via `faxManager.addCoverPage(loggedInInfo, note, faxRecipient, sender, faxPdf)` (using `note` param falling back to `comments` when empty), adding the generated cover-page PDF to `attemptFiles`.
   - Verify `EDocUtil.getPDFPageCount(pdfToFax.toString()) > 0` (if `<= 0` or missing filename, abort batch with `IOException`).
   - On any preparation failure (`DocumentException`, `IOException`, `RuntimeException`), delete all `attemptFiles` (each validated against `nioFileManager.getOscarDocument(file)` via `PathValidationUtils.validateExistingPath`), set `printError = Boolean.TRUE`, and return `"error"`.
4. **Transactional Commit, Uncertain Outcome Safety & Post-Commit Audit (CRITICAL):**
   - Call `faxManager.persistAndLogConsultationFaxJobs(loggedInInfo, builtFaxJobs, reqIdValue)`.
   - **Uncertain Commit Invariant:** If `persistAndLogConsultationFaxJobs` throws `RuntimeException`:
     - **MUST NOT delete ANY file in `attemptFiles`** (a lost commit acknowledgement may have left `WAITING` jobs referencing those files!).
     - Set HTTP status `503` (`HttpServletResponse.SC_SERVICE_UNAVAILABLE`) and return `"faxUncertain"`.
   - On commit success:
     - Clean up ONLY unreferenced files in `attemptFiles` (keeping every filename referenced by `builtFaxJobs`, validating every deletion target against `nioFileManager.getOscarDocument` + `PathValidationUtils.validateExistingPath`).
     - Invoke `LogAction.addLog(provider_no, LogConst.SENT, LogConst.CON_FAX, "CONSULT " + reqId)` inside a `try/catch (RuntimeException)` so a secondary legacy audit failure logs a warning and **NEVER flips a committed fax into an error**.
     - Set `request.setAttribute("faxSuccessful", true)` and return `SUCCESS`.

### 4. Consultation Print Action (`encounter/oscarConsultationRequest/printPdf2`)

1. **Authorization & Stored Patient Ownership:**
   - Enforce `_con` READ (`SecurityException` if denied).
   - Resolve `reqId` from `request.getAttribute("reqId")`, overridden if `request.getParameter("reqId") != null`. Parse trimmed `reqId` as `int` and load `ConsultationRequestDao.find(requestId)` to obtain `ownerDemographicNo`. If missing, malformed, or unknown → set `printError = Boolean.TRUE` and return `"error"`.
   - Enforce `securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, ownerDemographicNo)` AND `securityInfoManager.hasPrivilege(loggedInInfo, "_con", "r", String.valueOf(ownerDemographicNo))`; deny with `SecurityException`.
2. **Ownership Filtering & Non-Included Notice Pages:**
   - Filter attached documents via `attachmentOwnershipService.retainOwned(DocumentType.DOC, ownerDemographicNo, EDocUtil.listDocs(..., ATTACHED), EDoc::getDocId)`.
   - Fetch `listedLabs` via `CommonLabResultData.populateLabResultsData(..., ATTACHED)`; retain only owned renderable HL7 labs via `attachmentOwnershipService.retainOwned(DocumentType.LAB, ownerDemographicNo, AttachmentOwnershipService.renderableLabsOnly(listedLabs), LabResultData::getSegmentID)`.
   - Filter attached eForms via `attachmentOwnershipService.retainOwned(DocumentType.EFORM, ownerDemographicNo, consultationManager.getAttachedEForms(reqId), ...)`.
   - When items are omitted by ownership filtering, log ONLY the omitted count and document type (never IDs or PHI).
   - Resolve `readerLocale = LocaleUtils.resolveBundleLocale(request)` and describe non-included labs (`ConsultationLabsNotIncluded.describe(AttachmentOwnershipService.labsNotRenderable(listedLabs), readerLocale)`) and non-included attachments (`ConsultationAttachmentsNotIncluded.describe(consultationManager, loggedInInfo, reqIdInt, forms, attachedHRMDocuments, readerLocale)`).
3. **Packet Assembly Order:**
   1. Consultation letter rendered via `ConsultationPDFCreator(request, buffer).printPdf(loggedInInfo)`.
   2. `ConsultationLabsNotIncluded.noticePage(...)` (if non-empty).
   3. `ConsultationAttachmentsNotIncluded.noticePage(...)` (if non-empty).
   4. Attached owned eForms via `faxManager.renderFaxDocument(loggedInInfo, TransactionType.EFORM, id, demographicId)` (confining returned temp path via `PathValidationUtils.validateApplicationTempPath`; wrapping `PDFGenerationException` with eForm name; registering opened `InputStream` for `finally` cleanup).
   5. Attached owned printable documents (`EDoc.isPrintable()`):
      - **Lazy `DOCUMENT_DIR` resolution:** Read `DOCUMENT_DIR` only when the first printable stored document is encountered. If null or blank, throw `IOException` before any response headers/bytes are written.
      - Image docs (`isImage()`): render via `ImagePDFCreator`.
      - PDF docs (`isPDF()`): validate stored filename as single path component via `PathValidationUtils.validatePathComponent` and confine canonical file inside `DOCUMENT_DIR` via `PathValidationUtils.validateExistingPath` (wrapping failures in a message-safe `IOException` without leaking stored filenames).
   6. Attached owned renderable HL7 labs via `LabPDFCreator` + `addEmbeddedDocuments` using an application-owned temp file from `NioFileManager.saveTempFile` confined via `PathValidationUtils.validateApplicationTempPath`, cleaning up temp file and temp dir in `finally`.
   7. Attached HRM reports via `HRMPDFCreator(output, (Integer) report.get("id"), loggedInInfo).printPdf()`.
   8. Attached encounter forms via `FormShortcutRouteResolver.resolve(...)` + `FormTransportContainer` + `faxManager.renderFaxDocument(loggedInInfo, TransactionType.FORM, container)` (validating temp path via `PathValidationUtils.validateApplicationTempPath`; wrapping failures in `PDFGenerationException` naming the form; registering opened `InputStream` for `finally` cleanup).
4. **Fail-Closed Concatenation & Response Streaming:**
   - Concatenate all parts into an in-memory buffer via `int skipped = ConcatPDF.concat(parts, buffer)`.
   - **Fail-closed invariant:** If `skipped > 0`, throw `IOException` BEFORE setting response headers or writing any bytes!
   - Verify `!response.isCommitted()`, then set `Content-Type: application/pdf` and `Content-Disposition: inline; filename="combinedPDF-<yyyy-mm-dd.hh.mm.ss>.pdf"`, write buffer to `response.getOutputStream()`, and return `NONE`.
5. **Stream Cleanup & Post-Commit Safety:**
   - Close EVERY opened `InputStream` in `finally`; catch and warn-log close `IOException`s so cleanup failures NEVER convert a successful print into `"error"`.
   - On `DocumentException`, `IOException`, or `PDFGenerationException`: if `response.isCommitted()`, return `NONE` (never forward `"error"` JSP into binary output); otherwise set `printError = Boolean.TRUE` and return `"error"`.

---

## Security & Privacy

- **Anti-IDOR Enforcement:** `ConsultationPDFCreator` gives `request.getAttribute("reqId")` strict precedence over `request.getParameter("reqId")`; consultation fax rejects conflicting `reqId` aliases and verifies `consultation.demographicId == demographicNo`; consultation print resolves `ownerDemographicNo` strictly from `ConsultationRequestDao` and filters all attachments through `AttachmentOwnershipService.retainOwned`.
- **Signature Integrity & Ownership:** Consultation signatures require `ModuleType.CONSULTATION` and exact patient match; tampered or unreadable stored signatures fail closed (`SignatureRenderingException` → `DocumentException` + `errorMessage`).
- **Path Traversal Confinement:** `ImagePDFCreator` and consultation print confine all document paths inside `DOCUMENT_DIR` via `PathValidationUtils.validatePathComponent` / `validateExistingPath`; all rendered temp files and cleanup targets are confined via `PathValidationUtils.validateApplicationTempPath` or `nioFileManager.getOscarDocument`.
- **No PHI in Logs:** Never log patient names, fax numbers, filenames, or exception chains carrying stored file paths; log only exception class names, omitted counts, and non-PHI status messages.
- **No Silent Data Loss on Uncertain Fax Commit:** Never delete prepared fax PDFs on `RuntimeException` from `persistAndLogConsultationFaxJobs`; return HTTP `503` + `"faxUncertain"` so operators can verify transmission status without risking dangling `WAITING` jobs or duplicate sends.

---

## Acceptance Criteria

1. All four components are cleanly implemented under `GPL-2.0-or-later` using Java 25 and CARLOS MVC conventions, with fresh CARLOS MVC class names for the two Tier C Struts actions wired in `struts-encounter.xml`.
2. `ImagePDFCreator` confines paths to `DOCUMENT_DIR`, handles standard images and multi-page TIFFs with `PdfFonts` Unicode titles, scales oversized images to `500 × 700` pt, and closes PDF resources reliably.
3. `ConsultationPDFCreator` enforces attribute-over-parameter `reqId`, `ConsultationPreviewOverlay`, signature precedence (`suppress` > `override` > stored), `SignatureRenderingException` fail-closed error reporting, request-free `printLetter()` `Set<Omission>` reporting, CJK `PdfFonts` rendering, and null-safe provider/urgency handling.
4. The consultation fax action enforces exact privilege/method ordering (`_con` read → `cancel` → `_fax` read+write → `POST`-only 405 → feature flag → patient/consult ownership → `reqId` conflict), strict all-or-nothing copy-to JSON parsing, `FaxNumberRefusedException`/`FaxProviderException` correction workflow, `numPages > 0`, HTTP `503` + `"faxUncertain"` without file deletion on commit uncertainty, and post-commit `LogAction` failure isolation.
5. The consultation print action enforces `_con` read + patient ownership, `AttachmentOwnershipService.retainOwned` + `renderableLabsOnly`, localized notice pages, lazy `DOCUMENT_DIR`, `ConcatPDF.concat` `skipped > 0` fail-closed before headers/bytes, and complete `InputStream` closure in `finally`.
6. `Batch5CharacterizationTest` and fresh Role B JUnit 5 BDD suites pass offline (`mvn -o test`), and in Phase C all consultation Playwright gates pass cleanly.
