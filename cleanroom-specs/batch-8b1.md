# Clean-Room Specification — Batch 8b1 (Hidden Java Derivatives: Fax Cover Letterhead, Clinic Logo Image Embedding, Shared Case-Management Note Program Resolution, and HL7 Alpha / CDL Lab Parsers)

- **Batch ID:** `8b1` (PR #4 — `release/2026.08` Option B Clean-Room Re-engineering)
- **Standard:** IEEE 830 Software Requirements Specification (Canadian *Delrina* / *Cinar* / *CCH* AFC Compliant)
- **Target License:** `GPL-2.0-or-later` (standard CARLOS EMR copyright header on new and rewritten files)

---

## 1. Scope & Purpose

This specification defines the pure behavioral requirements and external interoperability contracts for Batch `8b1`, covering two full clean-room HL7 lab parser implementations and four targeted clean-room restorations inside existing CARLOS EMR Java classes:

1. **Fax Cover Page Letterhead & Section Layout** (`io.github.carlos_emr.carlos.fax.util.PdfCoverPageCreator`, partial): Restore optional letterhead composition (clinic logo paired with clinic address block) when enabled by configuration, and replace the excised nested-table layout helpers with a single minimal OpenPDF section-appending abstraction.
2. **Clinic Logo PDF Image Embedding** (`io.github.carlos_emr.carlos.utility.ClinicLogoUtility`, partial): Restore PDF image loading, aspect-ratio scaling, cell geometry, and fail-open error handling for clinic logo header tables.
3. **Shared Case-Management Note Program Resolution** (`io.github.carlos_emr.carlos.casemgmt.web.CaseManagementEntry2Action` and `io.github.carlos_emr.carlos.webserv.rest.NotesService`, partial): Consolidate duplicated default-program and accessible-program fallback behavior into a single shared clean-room Spring service/helper, eliminating dead role-expansion logic.
4. **HL7 Alpha Lab Result Parser** (`io.github.carlos_emr.carlos.lab.ca.all.parsers.AlphaHandler`, full Tier B): Re-implement HL7 v2.2 and v2.3 `ORU_R01` laboratory message parsing for Alpha Laboratories messages, including embedded document (`ED`) support, `OBX` set-identifier access, and non-PHI-logging hygiene.
5. **HL7 CDL Lab Result Parser** (`io.github.carlos_emr.carlos.lab.ca.all.parsers.CDLHandler`, full Tier B): Re-implement HL7 v2.3 `ORU_R01` laboratory message parsing for CDL messages, including embedded document (`ED`) support, abnormal-flag classification, and removal of dead state and defect-prone logging.

Out of scope: untouched methods in `PdfCoverPageCreator`, `ClinicLogoUtility`, `CaseManagementEntry2Action`, and `NotesService`; `DefaultGenericHandler`; `MessageHandler`; `labDisplay.jsp`; and HL7 routing/persistence pipelines.

---

## 2. External Contracts

### 2.1 `PdfCoverPageCreator` (Partial)

- **Class:** `io.github.carlos_emr.carlos.fax.util.PdfCoverPageCreator`
- **Public API preserved:** Existing constructors and `public byte[] createCoverPage()` returning a valid US Letter OpenPDF document byte array.
- **Configuration trigger:** `CarlosProperties.getInstance().getProperty("faxLogoInCoverPage")`. When this property is non-null, `createCoverPage()` renders a clinic letterhead band at the top of the cover page; when null, the letterhead band is omitted.
- **Collaborators:**
  - `ClinicLogoUtility`'s zero-argument logo-header factory method (returns a 1-column OpenPDF `PdfPTable` containing the scaled clinic logo cell, or an empty table if no logo is configured/readable).
  - Existing clinic-information header builder, `createTitleLine()`, `createInfoLine()`, and `createNoteTable()` methods already present in `PdfCoverPageCreator`.
- **Test contract:** Must satisfy `PdfCoverPageCreatorUnitTest` (non-empty valid US Letter PDF output, formatted recipient fax extension rendering such as `416-555-0100 ext. 22`, and Unicode/CJK embedded-font rendering via `PdfFonts`).

### 2.2 `ClinicLogoUtility` (Partial)

- **Class:** `io.github.carlos_emr.carlos.utility.ClinicLogoUtility`
- **Public API preserved:** Existing zero-argument and `EctConsultationFormRequestUtil`-argument logo-header factory methods on `ClinicLogoUtility` (which delegate to `logoTable(...)` and the private image-embedding helper).
- **Geometry contract (pinned by `ClinicLogoSiteResolutionUnitTest`):**
  - Target header row height constant `HEADER_HEIGHT = 70f` and logo target height `LOGO_HEIGHT = 65f` (with width `PageSize.LETTER.getWidth() * 0.5f`).
  - When a valid image file is supplied, the resulting 1-column `PdfPTable` contains exactly one row (`size() == 1`) holding a single borderless `PdfPCell` with:
    - `Image.scaleToFit(width, height)` applied so a logo constrained by `LOGO_HEIGHT = 65f` yields `scaledHeight == 65f` while preserving aspect ratio.
    - Borderless image (`Image.NO_BORDER`) and borderless cell (`PdfPCell.NO_BORDER`).
    - Cell padding of `-11f` (resulting in `paddingLeft == -11f`).
    - Cell `fixedHeight` set to `HEADER_HEIGHT` (`70f`).
  - When the logo file is absent, unreadable, blank, or contains invalid/corrupt image bytes, the method fails open and leaves `PdfPTable` empty (`size() == 0`) without throwing an uncaught exception.

### 2.3 Shared Case-Management Note Program Resolution (`CaseManagementEntry2Action` & `NotesService`)

- **New shared clean-room service/helper:** Create ONE shared Spring-managed service/helper under `io.github.carlos_emr.carlos.casemgmt.service` (for example, `CaseManagementNoteProgramResolver` or `ProviderAccessibleProgramService`), replacing the duplicated private helper previously split across `CaseManagementEntry2Action` and `NotesService`.
- **Preserved caller contracts:**
  - `CaseManagementEntry2Action`:
    - Must preserve `public static boolean determineNoteRole(CaseManagementNote note, String providerNo, String demographicNo)` (invoked directly by untouched `DbTicklerAdd2Action` as well as internal flows).
    - Must preserve program assignment in `saveNote` when `isProgramsEnabled()` is true and `note.getProgram_no()` is blank/null.
  - `NotesService`:
    - Must preserve `determineNoteRole` behavior when saving/creating encounter notes via the REST API.
- **DAO collaborators (Tier A/B existing interfaces):**
  - `AdmissionDao.getCurrentAdmissions(int demographicNo)` — active admissions for the patient.
  - `ProgramProviderDAO.getProgramProvidersByProvider(String providerNo)` — program assignments for the provider.
  - `ProgramProviderDAO.getProgramProviderByProviderProgramId(String providerNo, Long programId)` (or `getProgramProvider(String providerNo, Long programId)`) — resolves the provider's `roleId` within a specific program.
  - `ProviderDefaultProgramDao.getProgramByProviderNo(String providerNo)` — retrieves configured default program records for the provider.

### 2.4 `AlphaHandler` (Full Tier B)

- **Class:** `public class io.github.carlos_emr.carlos.lab.ca.all.parsers.AlphaHandler extends DefaultGenericHandler`
- **Registration:** Mapped to lab type key `"ALPHA"` in `parsers/message_config.xml`; `getMsgType()` MUST return `"ALPHA"`.
- **Constructor:** Public no-argument constructor.
- **Tier B public method contract:**
  - Implements all `MessageHandler` methods (via `DefaultGenericHandler` inheritance and Alpha-specific overrides).
  - MUST expose `public String getObxSetId(int i, int j)` (invoked directly by untouched `WEB-INF/jsp/lab/CA/ALL/labDisplay.jsp` for Alpha lab display rendering).
- **Superclass initialization contract (pinned by `GenericHandlerSegmentNamesInitUnitTest`):**
  - `init(String hl7Body)` MUST initialize inherited `terser`, set `segmentNames = GenericSegmentNames.of(terser.getFinder().getRoot())` (non-null with non-empty segment list), and populate `obrGroups`.
- **Embedded document contract (pinned by `EmbeddedDocumentHandlersUnitTest`):**
  - MUST override `protected Segment getOBXSegment(int i, int j)` returning the parsed HAPI `OBX` `Segment` for both HL7 v2.2 and HL7 v2.3 messages so `MessageHandler`'s default embedded-document methods (`isOBXEmbeddedDocument`, `getOBXEmbeddedDocumentData`, `getOBXDocumentEncoding`, `getOBXEmbeddedDocumentText`) decode `ED` PDF and `ED` text (`\.br\` line-break conversion to `<br />`) payloads.

### 2.5 `CDLHandler` (Full Tier B)

- **Class:** `public class io.github.carlos_emr.carlos.lab.ca.all.parsers.CDLHandler extends DefaultGenericHandler`
- **Registration:** Mapped to lab type key `"CDL"` in `parsers/message_config.xml`; `getMsgType()` MUST return `"CDL"`.
- **Constructor:** Public no-argument constructor.
- **Superclass & embedded-document contract (pinned by `EmbeddedDocumentHandlersUnitTest` and `MessageHandlerEmbeddedDocumentUnitTest`):**
  - `init(String hl7Body)` parses HL7 v2.3 `ORU_R01` messages using HAPI `PipeParser` with `NoValidation`, initializes `terser` and `segmentNames = GenericSegmentNames.of(terser.getFinder().getRoot())`, and populates parsed structures cleanly.
  - MUST override `protected Segment getOBXSegment(int i, int j)` returning the parsed v2.3 `OBX` `Segment` so `MessageHandler`'s `ED` PDF and text extraction works seamlessly.
  - `getOBXAbnormalFlag(int i, int j)` and `isOBXAbnormal(int i, int j)` MUST align with `MessageHandler.isAbnormalFlag(...)`.

---

## 3. Behavioral Requirements

### 3.1 `PdfCoverPageCreator` — Letterhead Composition & Section Helper

1. **Optional Letterhead Band:**
   - Inside `createCoverPage()`, check whether `CarlosProperties.getInstance().getProperty("faxLogoInCoverPage")` is non-null.
   - When non-null, construct a 2-column `PdfPTable` with equal relative column widths (`{1f, 1f}`), add the 1-column logo table returned by `ClinicLogoUtility`'s zero-argument logo-header factory method to the first column and the clinic-information header table built by `PdfCoverPageCreator`'s existing clinic-info header method to the second column with no cell borders, and append this letterhead table borderlessly to the main cover-page table before the title/info/note sections.
   - When null, skip the letterhead band and proceed directly with the remaining cover-page layout.
2. **Minimal Nested-Table Section Helper:**
   - Replace the excised multi-overload table-insertion helpers with a single clean `private void` helper pair (for example, `appendSection(PdfPTable parent, PdfPTable child, int borderFlags)` and a borderless convenience overload delegating with `PdfPCell.NO_BORDER`).
   - Behavior of `appendSection`: wrap `child` in a `PdfPCell`, set `cell.setBorder(borderFlags)`, and call `parent.addCell(cell)`.
   - Call sites within `PdfCoverPageCreator`:
     - All nested table insertions in `createCoverPage()`, `createTitleLine()`, and `createInfoLine()` MUST be borderless (`PdfPCell.NO_BORDER`), EXCEPT appending the `createInfoLine()` section into the main page table, which MUST apply `PdfPCell.TOP | PdfPCell.BOTTOM` horizontal divider borders.
   - **Prohibited dead artifacts:** Do NOT return an unused `PdfPCell`, do NOT introduce unused padding-array parameters, do NOT branch on boolean border flags that are never set to `true`, and do NOT include no-op getters.

### 3.2 `ClinicLogoUtility` — Image Decoding, Geometry & Fail-Open Handling

1. **Image Reading & Decoding:**
   - Read the validated logo `File` into bytes using `java.nio.file.Files.readAllBytes(logoFile.toPath())` (avoiding raw `FileInputStream` buffer loops).
   - Instantiate an OpenPDF `Image` via `Image.getInstance(bytes)`.
2. **Scaling & Cell Placement:**
   - Scale the image proportionally using `image.scaleToFit(width, height)`.
   - Remove borders from both the image (`image.setBorder(Image.NO_BORDER)`) and the containing `PdfPCell` (`cell.setBorder(PdfPCell.NO_BORDER)`).
   - Add the image into the cell, set cell padding to `-11f` (`cell.setPadding(-11f)`), set `cell.setFixedHeight(HEADER_HEIGHT)`, and add the cell to the target `PdfPTable`.
3. **Fail-Open Exception Handling:**
   - Catch `IOException | BadElementException` in a single unified catch block (no dead `MalformedURLException` branch and no multi-branch redundant catch cascade).
   - On failure, log a concise non-PHI diagnostic warning/error (omitting patient data and sanitizing any path/message) and leave `pdfPTable` untouched (empty) without rethrowing.

### 3.3 Shared Case-Management Note Program Resolution

1. **Accessible Program Intersection:**
   - Given `(String providerNo, String demographicNo)`:
     - Parse `demographicNo` safely as an integer (returning an empty collection if `providerNo` or `demographicNo` is null, blank, or non-numeric).
     - Query `AdmissionDao.getCurrentAdmissions(demographicId)` to obtain the patient's active admitted programs.
     - Query `ProgramProviderDAO.getProgramProvidersByProvider(providerNo)` to obtain the provider's assigned program IDs.
     - Compute the intersection of active patient admissions whose `programId` is assigned to `providerNo`, preserving deterministic iteration order (e.g., `LinkedHashMap<Integer, Program>` or `List<Program>`).
   - **Explicit omission of dead role-expansion logic:** Do NOT compute `"read%notes"` role-access maps, do NOT query `ProgramAccessDAO` or `SecroleDao` for role-name substring slicing, and do NOT construct unused role-list map values; every caller solely requires the accessible program set and the provider's assigned `ProgramProvider` role for the selected program.
2. **Default Program Assignment (`assignDefaultProgram`):**
   - Look up configured default programs via `ProviderDefaultProgramDao.getProgramByProviderNo(providerNo)`.
   - Iterate through the provider's default program entries: if an entry's `programId` is present in the accessible programs intersection, look up the provider's `ProgramProvider` assignment for `(providerNo, programId)`.
   - If a valid `ProgramProvider` assignment exists, assign `note.setProgram_no(String.valueOf(programId))` and `note.setReporter_caisi_role(String.valueOf(programProvider.getRoleId()))`, and return `true`.
   - If no default program is configured or none is accessible to both the patient and provider, return `false` without mutating the note.
3. **Caller Wiring:**
   - `CaseManagementEntry2Action.determineNoteRole(CaseManagementNote note, String providerNo, String demographicNo)`: invoke the shared resolver's default-program assignment. If it returns `true`, return `true`; otherwise return `false` (do NOT fall back to an arbitrary program in `determineNoteRole`).
   - `NotesService.determineNoteRole(...)`: delegate to the exact same shared resolver default-program assignment method; return `false` if no default program matches.
   - `CaseManagementEntry2Action.saveNote(...)` (inside the `isProgramsEnabled()` block when program is unset): first attempt default-program assignment via the shared resolver; if that returns `false` and the accessible programs intersection is non-empty, select the first accessible program, look up its `ProgramProvider` assignment for `(providerNo, programId)` (safely guarding against null/empty results), and set `note.setProgram_no(String.valueOf(programId))` and `note.setReporter_caisi_role(String.valueOf(programProvider.getRoleId()))`.

### 3.4 `AlphaHandler` — HL7 v2.2 & v2.3 Parsing Semantics

1. **Initialization & Version Dispatch (`init(String hl7Body)`):**
   - Normalize line endings so HL7 segments are separated by `\r` before parsing (tolerating `\n` or `\r\n`).
   - Parse using HAPI `PipeParser` with `NoValidation` into a `Message`, and inspect `MSH-12` (version ID) to detect HL7 `"2.2"` vs `"2.3"` (`ca.uhn.hl7v2.model.v22.message.ORU_R01` vs `ca.uhn.hl7v2.model.v23.message.ORU_R01`).
   - Initialize inherited `terser = new Terser(message)`, `segmentNames = GenericSegmentNames.of(terser.getFinder().getRoot())`, and `obrGroups` (ordered list of `ORDER_OBSERVATION` groups) so all `DefaultGenericHandler` patient/PID/PV1/provider helpers function uniformly.
2. **Version & Header Extraction:**
   - `getMsgType()` → `"ALPHA"`.
   - `getVersion()` → parsed HL7 version string (e.g., `"2.2"` or `"2.3"`).
   - `getOBRCount()` → number of `ORDER_OBSERVATION` repetitions (`PATIENT_RESULT.ORDER_OBSERVATION` in v2.2; `RESPONSE.ORDER_OBSERVATION` in v2.3).
   - `getObservationHeader(int i, int j)`:
     - In v2.2: `OBR-4.2` (Universal Service ID text).
     - In v2.3: `OBR-4.4` (Universal Service Identifier alternate identifier).
   - `getHeaders()`: iterate `i` from `0` to `getOBRCount() - 1`; in v2.2 skip any OBR where `OBR-25` component 1 subcomponent 2 equals `"D"` (deleted/superseded marker); collect non-duplicate consecutive `getObservationHeader(i, 0)` values in encounter order.
   - `getAccessionNum()`: first non-empty `OBR-3.1` (Filler Order Number) across all OBR groups, or `""` if none.
   - `getClientRef()`: `PID-3` (Patient Identifier).
3. **Observation (`OBX`) Extraction:**
   - `getOBXCount(int i)`: number of `OBSERVATION` repetitions in `ORDER_OBSERVATION(i)`; if the count is `1` and `OBX-3.2` (observation text) is null, return `0` (comment-only/placeholder observation).
   - `getObxSetId(int i, int j)`: `OBX-1` (Set ID), returning `""` if absent.
   - `getOBXSegment(int i, int j)`: returns the underlying HAPI `Segment` for `ORDER_OBSERVATION(i).OBSERVATION(j).OBX` (null-safe bounds handling).
   - `getOBXIdentifier(int i, int j)`: `OBX-3.1`.
   - `getOBXValueType(int i, int j)`: `OBX-2`.
   - `getOBXResult(int i, int j)`: `OBX-5.1`.
   - `getOBXReferenceRange(int i, int j)`: `OBX-7` component 2 (`Terser.get(obx, 7, 0, 2, 1)`), or `""` if null.
   - `getOBXUnits(int i, int j)`: `OBX-6.1`.
   - `getOBXResultStatus(int i, int j)`: `OBX-11`.
   - `getOBXAbnormalFlag(int i, int j)`: `OBX-8` repetition 0.
   - `isOBXAbnormal(int i, int j)`: delegate to `MessageHandler.isAbnormalFlag(getOBXAbnormalFlag(i, j))` (returning `true` for abnormal flags such as `H`, `L`, `HH`, `LL`, `A`, `AA`, `C`, `>`, `<`, and `false` for `N` or empty).
4. **Observation Naming & HL7 v2.2 `FORM` Suppression Rule:**
   - In v2.3:
     - `getOBXName(int i, int j)` → `OBX-3.2` (text).
     - `getOBXNameLong(int i, int j)` → `OBX-3.3` (coding system / long name component).
   - In v2.2:
     - Value type `"CE"` suppresses `getOBXName` (`""`).
     - A sibling OBX within the same `ORDER_OBSERVATION(i)` is a `FORM` replacement if its `OBX-2` equals `"FT"` and its `OBX-3` component 5 equals `"FORM"`. When a non-`"FT"` OBX has an `OBX-3.1` identifier that contains such a sibling's `OBX-3.1` identifier, `getOBXName(i, j)` MUST return `""` (preventing duplicate display alongside the formatted text block).
     - `getOBXNameLong(int i, int j)` in v2.2 returns `OBX-3.3` when the OBX is either (a) non-`"CE"` and non-`"FT"` without a matching `FORM` sibling, or (b) `"FT"` with `OBX-3` component 5 equal to `"FORM"`; otherwise `""`.
5. **Timestamps, Order Status & Final Counts:**
   - `getRequestDate(int i)` → `OBR(i)-6` formatted via `formatDateTime(...)`.
   - `getTimeStamp(int i, int j)` → `OBR(i)-7` formatted via `formatDateTime(...)`.
   - `getServiceDate()` → first non-null `OBR-7` across all OBR groups, falling back to `MSH-7`, formatted via `formatDateTime(...)`.
   - `getOrderStatus()` → `"P"` if any OBR has `OBR-25` equal to `"P"`, otherwise `"F"`.
   - `getOBXFinalResultCount()` → count of all OBXs whose `getOBXResultStatus(i, j)` equals `"F"` or `"C"` (case-insensitive), plus `100` if `getOrderStatus()` equals `"F"` or plus `150` if `getOrderStatus()` equals `"C"`.
6. **Comments (`NTE` / `OBX-7`):**
   - `getOBXCommentCount(int i, int j)`:
     - In v2.2: number of extra repetitions in `OBX-7` beyond the primary repetition (`Math.max(0, reps - 1)`).
     - In v2.3: count of `NTE` repetitions attached to `ORDER_OBSERVATION(i).OBSERVATION(j)`.
   - `getOBXComment(int i, int j, int k)`:
     - In v2.2: `OBX-7` repetition `k + 1`.
     - In v2.3: `NTE(k)-3` subcomponent 1 and subcomponent 2 joined with a single space and trimmed (omitting null segments safely).
   - `getNteForPID()`: `""` for v2.2; `RESPONSE.PATIENT.NTE(0)-3` repetition 0 for v2.3 (or `""` if absent).
7. **Null Safety:** Every string-returning getter MUST coerce null HL7 values to `""` (via `getString(...)`) and handle out-of-range indices gracefully without throwing `NullPointerException`.

### 3.5 `CDLHandler` — HL7 v2.3 Parsing Semantics

1. **Initialization (`init(String hl7Body)`):**
   - Normalize line endings (`\r\n` / `\n` → `\r`) and parse HL7 v2.3 `ORU_R01` with HAPI `PipeParser` using `NoValidation`.
   - Store the typed `ca.uhn.hl7v2.model.v23.message.ORU_R01` message and initialize inherited `terser` and `segmentNames = GenericSegmentNames.of(terser.getFinder().getRoot())`.
   - Do NOT declare dead/unused segment fields or unused helper methods.
2. **Message, OBR & Header Metadata:**
   - `getMsgType()` → `"CDL"`.
   - `getMsgDate()` → `OBR(0)-7` formatted via `formatDateTime(...)` (or `""` if no OBR).
   - `getMsgPriority()` → `""`.
   - `getOBRCount()` → number of `RESPONSE.ORDER_OBSERVATION` repetitions.
   - `getOBRName(int i)` → `OBR(i)-4.2` (Universal Service ID text).
   - `getOBRIdentifier(int i)` → `null` (preserving legacy contract where callers test null/empty).
   - `getOBRCommentCount(int i)` → `0`; `getOBRComment(int i, int j)` → `""`.
   - `getRequestDate(int i)` → `OBR(i)-6` formatted via `formatDateTime(...)`.
   - `getTimeStamp(int i, int j)` → `OBR(i)-7` formatted via `formatDateTime(...)`.
   - `getObservationHeader(int i, int j)`: extract `OBX-4` (Observation Sub-ID) components 1, 2, and 3, join non-empty components with spaces, and trim.
   - `getHeaders()`: iterate through all OBRs and OBXs in encounter order; for each OBX with a non-empty `getOBXName(i, j)`, collect distinct `getObservationHeader(i, j)` values preserving first-seen order.
3. **Observation (`OBX`) & Comment (`NTE`) Extraction:**
   - `getOBXCount(int i)` → number of `OBSERVATION` repetitions in `ORDER_OBSERVATION(i)`.
   - `getOBXSegment(int i, int j)` → HAPI `OBX` `Segment` for `ORDER_OBSERVATION(i).OBSERVATION(j)`.
   - `getOBXIdentifier(int i, int j)`: read `OBX-3` component 1 subcomponent 1; if subcomponent 2 (`Terser.get(obx, 3, 0, 1, 2)`) is non-null and non-empty, append `"&"` + subcomponent 2.
   - `getOBXValueType(int i, int j)` → `OBX-2`.
   - `getOBXName(int i, int j)` → `OBX-3.2`.
   - `getOBXNameLong(int i, int j)` → `OBX-3.3`.
   - `getOBXResult(int i, int j)` → `OBX-5.1`.
   - `getOBXReferenceRange(int i, int j)` → `OBX-7`.
   - `getOBXUnits(int i, int j)` → `OBX-6.1`.
   - `getOBXAbnormalFlag(int i, int j)` → `OBX-8` repetition 0.
   - `isOBXAbnormal(int i, int j)` → `MessageHandler.isAbnormalFlag(getOBXAbnormalFlag(i, j))`.
   - `getOBXResultStatus(int i, int j)`: read trimmed `OBX-11`; map `"I"` (case-insensitive) to `"Pending"`, `"F"` (case-insensitive) to `"Final"`, otherwise return the trimmed value.
   - `getOBXFinalResultCount()`: count of all OBXs whose `getOBXResultStatus(i, j)` equals `"Final"`.
   - `getOBXCommentCount(int i, int j)`: count of `NTE` repetitions in `ORDER_OBSERVATION(i).OBSERVATION(j)`; if count is `1` and `NTE(0)-3` repetition 0 is null, return `0`.
   - `getOBXComment(int i, int j, int k)`: `NTE(k)-3` repetition 0.
   - `getOrderStatus()`: `OBX-11` of the first observation (`ORDER_OBSERVATION(0).OBSERVATION(0)`), or `""` if no observation exists.
4. **Patient, Visit & Provider Fields:**
   - `getFirstName()` → `PID-5.2`; `getLastName()` → `PID-5.1`; `getPatientName()` → `getFirstName() + " " + getLastName()`.
   - `getDOB()` → `PID-7` formatted via `formatDateTime(...)` (yielding `yyyy-MM-dd` for date-only values).
   - `getAge()` → calculated from `getDOB()` using `UtilDateUtilities.calcAge(UtilDateUtilities.StringToDate(dob, "yyyy-MM-dd"))`, returning `"N/A"` if DOB is missing or unparseable.
   - `getSex()` → `PID-8`.
   - `getHealthNum()` → `PID-19` (Patient SSN/HIN).
   - `getHomePhone()` → all non-empty `PID-13` repetitions joined by `", "`.
   - `getWorkPhone()` → all non-empty `PID-14` repetitions joined by `", "`.
   - `getPatientLocation()` → `MSH-3.1` (Sending Application Namespace ID).
   - `getServiceDate()` → `PV1-44` (Admit Date/Time raw string, coerced to `""` if null).
   - `getClientRef()` → `PV1-7.1` (Attending Doctor ID).
   - `getAccessionNum()` → `PV1-19.1` (Visit Number ID).
   - `getDocName()` → `PV1-7.2 + "," + PV1-7.3` (Attending Doctor `Last,First`, avoiding stray nulls).
   - `getCCDocs()` → `PV1-9.2 + "," + PV1-9.3` (Consulting Doctor `Last,First`, avoiding stray nulls).
   - `getDocNums()` → `ArrayList<String>` containing `PV1-7.1` when non-empty (or single-element list matching existing behavior).
   - `audit()`, `getFillerOrderNumber()`, `getNteForOBX(int i, int j)`, `getNteForPID()` → `""`; `isTestResultBlocked(int i, int j)` → `false`.
   - Do NOT reproduce regex no-ops such as `replaceAll("^", " ")` on extracted text.

---

## 4. Security & Privacy

1. **Zero PHI in Logs:**
   - `AlphaHandler` MUST NOT log patient demographics (names, DOB, sex, health card numbers, phone numbers) or raw HL7 payload bodies at any log level; any diagnostic logging on parse failures MUST emit only structural/exception metadata without PHI.
   - `CDLHandler` MUST pass `Throwable` instances as the second logger argument (`logger.error("...", e)`) rather than concatenating exception messages, and MUST NEVER log patient identifiers, OBX result values, or raw HL7 content.
   - `ClinicLogoUtility` MUST sanitize any diagnostic message and MUST NEVER log clinical document content or patient identifiers.
2. **File Path & Resource Safety:**
   - `ClinicLogoUtility` operates solely on logo `File` paths already validated via `PathValidationUtils` by its caller (`logoTable`); it MUST use `Files.readAllBytes` without unclosed streams and MUST fail open cleanly on malformed image data so corrupted files cannot crash fax/consultation PDF generation.
3. **Authorization & Program Isolation:**
   - The shared case-management note program resolver MUST strictly intersect active patient admissions (`AdmissionDao.getCurrentAdmissions`) with the authenticated provider's assigned programs (`ProgramProviderDAO.getProgramProvidersByProvider`), ensuring a provider can never assign a note to a program to which either the patient is not admitted or the provider does not belong.
   - Existing `SecurityInfoManager.hasPrivilege(...)` checks in `CaseManagementEntry2Action` and `NotesService` MUST remain intact and unweakened.
4. **Defensive HL7 Parsing:**
   - Both `AlphaHandler` and `CDLHandler` MUST parse with bounded null-safe helpers, avoiding uncaught `NullPointerException` or `IndexOutOfBoundsException` on malformed or partial HL7 messages.

---

## 5. Acceptance Criteria

1. **Compilation & Static Hygiene:**
   - All modified and newly created files carry standard CARLOS `GPL-2.0-or-later` headers, comprehensive JavaDoc (with `@param`, `@return`, `@throws`, `@since`, and no `@author` tags), and zero dead fields, dead methods, or unused imports.
2. **Existing Unit Tests Pass Without Weakening:**
   - `PdfCoverPageCreatorUnitTest` passes (including letterhead rendering when `faxLogoInCoverPage` is set and omitted when unset).
   - `ClinicLogoSiteResolutionUnitTest` passes (specifically verifying `scaledHeight == 65f`, `paddingLeft == -11f`, `fixedHeight == 70f`, borderless cell/image, and fail-open empty table on corrupt/missing logo).
   - `GenericHandlerSegmentNamesInitUnitTest` passes for `AlphaHandler` (and `CDLHandler` initializes `segmentNames` cleanly).
   - `EmbeddedDocumentHandlersUnitTest` passes for both `AlphaHandler` and `CDLHandler` (`ED` PDF base64 extraction and `ED` text `\.br\` → `<br />` conversion).
   - `MessageHandlerEmbeddedDocumentUnitTest` passes for `CDLHandler` (abnormal flag classification).
3. **New Clean-Room Unit Tests:**
   - Unit tests for `PdfCoverPageCreator` verifying both `faxLogoInCoverPage` enabled (letterhead present) and disabled (letterhead absent), and verifying `TOP | BOTTOM` borders only on the info-line section.
   - Unit tests for the shared case-management note program resolver verifying: (a) intersection of active patient admissions and provider programs, (b) default program match sets `program_no` and `reporter_caisi_role` and returns `true`, (c) inaccessible default program is rejected, (d) `determineNoteRole` returns `false` with no fallback when no default matches, and (e) `saveNote` fallback selects the first accessible program only when enabled and default resolution fails.
   - Unit tests for `AlphaHandler` covering HL7 v2.2 and v2.3 `ORU_R01` parsing, `getObxSetId(i, j)`, v2.2 `FORM` name suppression and `OBR-25` deleted-header filtering, v2.2/v2.3 comments, final result count offsets (`+100`/`+150`), and zero PHI logging.
   - Unit tests for `CDLHandler` covering HL7 v2.3 `ORU_R01` parsing, status mapping (`I` → `Pending`, `F` → `Final`), `OBX-4` header composition, `OBX-3` subcomponent `&` concatenation, patient/PV1/provider extraction, and NTE comment edge cases.
