# Clean-Room Specification — Track 1 Batch 3b: HRM Parsers & Services

- **Document Type:** IEEE 830 Behavioral & Interface Specification (Clean-Room v2.1, Role A)
- **Target Branch:** `release/2026.08` (Java 25 `<release>25</release>`, Spring 7, Hibernate 7, Jakarta XML Binding 4)
- **License for All Clean-Room Outputs:** `GPL-2.0-or-later` (CARLOS standard header)
- **Normative References:**
  - OntarioMD HRM XML Schema Definition v1.1.2 (bundled at `src/main/resources/xsd/hrm/1.1.2/ontariomd_hrm.xsd`, importing `ontariomd_hrm_dt.xsd`) — OntarioMD EMR HRM [ON] v4.3 Final (`OmdCds`)
  - JDK 25 JAXP XML processing limits (`#6494`): support >100,000 predefined XML entity references (`&amp;`, `&lt;`, `&gt;`, `&quot;`, `&apos;`), >200 attributes/element, and >100 element depth while unconditionally forbidding `DOCTYPE` and XXE
  - CARLOS Architecture Standards (`docs/architecture/mvc.md`, `docs/architecture/layer-names.md`, `docs/architecture/library-conventions.md`)
  - Spec-Authorized Behavioral Fixes: `#6928` (`BUG-D10-05`, `W3B-D10-07`, `W2B-D10-07`, 8-digit CNO `DeliverToUserID`) and `#7307` P1 (`LabResultData.cancelledReport = true` for cancelled `"C"` reports)
  - Depends on Batch 3a (HRM Data Layer)

---

## Scope & Purpose

Batch 3b replaces the four Hospital Report Manager (HRM) domain parser, listing, routing, and inbox-result facades while preserving ONLY their verified `LIVE_EXT` external Tier B ABI contracts and decomposing all internal logic into fresh, focused CARLOS MVC `@Service` / domain-noun collaborators and Java 25 records.

### Target Tier B Facades (4)

1. `io.github.carlos_emr.carlos.hospitalReportManager.HRMReport`
2. `io.github.carlos_emr.carlos.hospitalReportManager.HRMReportParser`
3. `io.github.carlos_emr.carlos.hospitalReportManager.HRMUtil`
4. `io.github.carlos_emr.carlos.lab.ca.on.HRMResultsData`

### Architectural Decomposition & Wiring Guidelines

Per `docs/architecture/layer-names.md` and `docs/architecture/library-conventions.md`, keep each Tier B class a thin facade delegating to cleanly named internal collaborators (Java-style acronym casing `Hrm*`, never `*Helper`/`*Utils`/`*Obj`/`*Bean`/`*Handler`) designed independently by Role B covering:
- **XML Unmarshalling & Bounded File Loading:** cached `JAXBContext` & OntarioMD 1.1.2 `Schema`, XXE-hardened + JDK 25 limit-configured `SAXSource`, bounded file reading with UTF-8 → `ISO-8859-1` fallback, and `PathValidationUtils` `DOCUMENT_DIR` containment (including relocated/basename storage recovery while strictly denying traversal and symlink escapes).
- **Parsed Report Extraction:** null-safe extraction from OntarioMD `OmdCds` (demographics, optional health card, optional `<Formatted>`/`<Structured>` address, partial-date `DatatypeConstants.FIELD_UNDEFINED` protection, reports/attachments, accompanying observations).
- **Patient & Provider Routing:** `ISOLATION_READ_COMMITTED` transactional provider delivery, 8-digit CNO / 6-digit CPSO practitioner lookup, `queens_resident_tagging` with validated `DemographicCust` providers, stale `"-1"` placeholder cleanup, `IncomingLabRules` `"HRM"` forwarding, automatic-MRP flag clearing, non-empty-DOB demographic matching, and subclass persistence via Batch 3a's fresh subclass repository.
- **Chart Listing & PDF Delegation:** privilege & patient-lockout enforcement (`HRMReportAccess`), version grouping (`HrmVersionService`), transitive version-recency ordering, active-subclass priority, delimiter-less subclass handling, deleted-category null safety, and PDF rendering via `HRMPDFCreator`.
- **Inbox Result Assembly:** provider/status normalization, `HRMReportAccess.listFilter(..., false)` pre-filtering before demographic loading or XML parsing, document deduplication, complete `LabResultData` mapping (`accessionNumber = null`, `discipline = "HRM"`, `finalRes`, `cancelledReport`), cross-patient `ReportGroup.forLinks` isolation, and transitive version-recency ordering.

**Lazy Wiring Invariant:** Because external callers invoke `HRMUtil` and `HRMReportParser` via static facade methods and `HRMResultsData` via its no-arg constructor, these facades MUST resolve Spring-managed platform DAOs/managers and Batch 3a repositories lazily via `SpringUtils.getBean(...)` per call and construct their internal collaborators directly (zero `SpringUtils.getBean(...)` calls in `<clinit>`). Resolve subclass/rule repositories lazily only when processing Diagnostic Imaging or Cardio Respiratory reports.

---

## External Contracts

Only the verified external Tier B signatures required by untouched callers are listed below; all zero-external-caller legacy constants, constructors, and methods are excluded from the Tier B external ABI. Role B designs any internal parsed-report constructors/accessors needed between Batch 3b and Batch 7 cleanly.

### 1. `io.github.carlos_emr.carlos.hospitalReportManager.HRMReport` (18 Verified `LIVE_EXT` Getters, Alphabetical)

- `public byte[] getBinaryContent()`
- `public String getDateOfBirthAsString()`
- `public String getDeliverToUserId()`
- `public String getFileExtension()`
- `public String getFirstReportClass()`
- `public String getFirstReportTextContent()`
- `public String getGender()`
- `public String getHCN()`
- `public String getHCNVersion()`
- `public String getLegalFirstName()`
- `public String getLegalLastName()`
- `public String getLegalName()`
- `public String getMessageUniqueId()`
- `public String getResultStatus()`
- `public String getSendingAuthor()`
- `public String getSendingFacilityId()`
- `public String getSendingFacilityReportNo()`
- `public boolean isBinary()`

### 2. `io.github.carlos_emr.carlos.hospitalReportManager.HRMReportParser` (4 Verified `LIVE_EXT` Static Methods)

- Private constructor (non-instantiable static facade).
- `public static String getAppropriateDateStringFromReport(HRMReport report)`
- `public static HRMReport parseReport(LoggedInInfo loggedInInfo, String hrmReportFileLocation)`
- `public static void requireMessageModel() throws IOException`
- `public static OmdCds unmarshal(InputStream input) throws IOException, SAXException, ParserConfigurationException, JAXBException`

### 3. `io.github.carlos_emr.carlos.hospitalReportManager.HRMUtil` (3 Verified `LIVE_EXT` Static Methods, Zero Constants)

- Private constructor (non-instantiable static facade).
- **Zero static constants.**
- **Class-Loading Invariant:** ZERO `SpringUtils.getBean(...)` calls in static initialization (`<clinit>`).
- `public static HRMDocument getHRMDocumentById(LoggedInInfo loggedInInfo, Integer hrmId)`
- `public static ArrayList<HashMap<String, ? extends Object>> listHRMDocuments(LoggedInInfo loggedInInfo, String sortBy, boolean sortAsc, String demographicNo, boolean filterDuplicates)`
- `public static Path renderHRM(LoggedInInfo loggedInInfo, Integer hrmId) throws PDFGenerationException`
- **Map Entry Contract for Untouched Callers** (`HrmBlockLoader.java`, `DocumentPreview2Action.java`, `TicklerAttachmentService.java`, `ConsultationManagerImpl.java`, `EformDataManagerImpl.java`, `attachEform.jsp`):
  - Each map returned by `listHRMDocuments` carries `"id"` (`Integer`), `"time_received"` (`String`, `""` when null), `"report_type"` (`String`), `"report_status"` (`String`), `"report_date"` (`String`, `""` when null), `"category"` (`String`, `""` when null/unmapped), `"description"` (`String`), `"class_subclass"` (`String`), `"name"` (`String`).
  - When `filterDuplicates == true`, each map also carries `"versions"` (`List<HrmVersionService.Version>`) and the earlier-version IDs entry read by untouched `HrmBlockLoader.java` (passed into `EctDisplayHRM2Action.earlierVersionsParameter(...)`), holding comma-joined older version IDs strictly excluding the winning report's own ID (or `""` when none).

### 4. `io.github.carlos_emr.carlos.lab.ca.on.HRMResultsData` (5 Verified `LIVE_EXT` Members)

- `public HRMResultsData()`
- `public Collection<LabResultData> populateHRMdocumentsResultsData(LoggedInInfo loggedInInfo, String providerNo, String status, Date newestDate, Date oldestDate, boolean isPaged, Integer page, Integer pageSize)`
- `public Collection<LabResultData> populateHRMdocumentsResultsData(LoggedInInfo loggedInInfo, String providerNo, String firstName, String lastName, String hin, String demographicNumber, String status, Date newestDate, Date oldestDate, boolean isPaged, Integer page, Integer pageSize)`
- `public Collection<LabResultData> populateHRMdocumentsResultsData(LoggedInInfo loggedInInfo, String providerNo, String firstName, String lastName, String hin, String demographicNumber, String status, Date newestDate, Date oldestDate, boolean isPaged, Integer page, Integer pageSize, Date signedOffSince)`
- `public static LabResultData populateHrmResultWithDemographicFromReport(LoggedInInfo loggedInInfo, LabResultData resultData)`

---

## Behavioral Requirements

### BR-3B-01: OntarioMD HRM XML Extraction (`HRMReport`) & `#6928` (`BUG-D10-05`) Null-Safety Fixes

1. **Null-Safe Optional `<HealthCard>`:**
   - Per OntarioMD XSD v1.1.2, `<HealthCard>` and its `<Version>` child are optional (`minOccurs="0"`). When `<HealthCard>` is absent, `getHCN()` and `getHCNVersion()` MUST return `""` without throwing `NullPointerException`.
2. **Null-Safe Optional `<Address>` & `<PhoneNumber>` (Internal Parsed Data for Batch 7):**
   - Per `ontariomd_hrm_dt.xsd`, `<Address>` is optional and uses an `xs:choice` between `<Formatted>` and `<Structured>` (with optional nested postal/city elements). Any internal parsed-address accessors used by Batch 7 MUST tolerate absent `<Address>`, `<Formatted>` addresses, and `<Structured>` addresses lacking `<PostalZipCode>` without throwing NPE.
   - Any internal phone accessor MUST tolerate absent phone lists and extract both unstructured text `<PhoneNumber>` content and structured `<AreaCode>`/`<Number>`/`<Extension>` elements cleanly.
3. **Null-Safe `<ReportsReceived>`, Binary Content & `<OBRContent>`:**
   - Guard against null or empty `<ReportsReceived>`, null `<Content>`, and empty `<OBRContent>` lists everywhere.
   - `isBinary()` reflects whether the report media is binary; `getBinaryContent()` returns the binary payload safely (or `null` when absent).
   - `getFirstReportTextContent()` returns `java.util.Base64.getEncoder().encodeToString(binary)` (using JDK standard `java.util.Base64`) when `isBinary()` and binary content is non-null, otherwise returns text content (or `null`).
   - Internal accompanying-subclass extraction used by routing/display captures each `<OBRContent>`'s subclass, mnemonic, description, and optional observation date/time cleanly without NPE.
4. **8-Digit CNO Practitioner ID Support (`#6928`) & Clean Name Formatting:**
   - Per OntarioMD XSD v1.1.2, `DeliverToUserID` has `maxLength = 9` (1-character regulatory prefix such as `C`/`D`/`N` followed by up to 8 digits, e.g., 8-digit CNO `N12345678` or 6-digit CPSO `D123456`). `getDeliverToUserId()` MUST return the complete value without truncation.
   - `getLegalName()` (and any internal recipient display name formatter) MUST format names comma-safely: `"<last>, <first>"` when both parts are non-blank, the single non-blank part without stray commas when only one part is present, and `""` when both are absent/blank.
5. **Partial DOB (`DatatypeConstants.FIELD_UNDEFINED`) & Null Enum Safety:**
   - Inspect `year`, `month`, and `day` against `DatatypeConstants.FIELD_UNDEFINED` when reading `<DateOfBirth>` (`DateFullOrPartial`).
   - `getDateOfBirthAsString()` formats `"%d-%02d-%02d"` when all three components are defined, and returns `""` safely when absent or partial (never surfacing `Integer.MIN_VALUE` or throwing).
   - `getGender()`, `getFirstReportClass()`, `getResultStatus()`, `getSendingAuthor()`, `getSendingFacilityId()`, `getSendingFacilityReportNo()`, `getFileExtension()`, and `getMessageUniqueId()` guard null XML/enum nodes safely without throwing NPE.

### BR-3B-02: Secure OntarioMD 1.1.2 XSD Unmarshalling & `#6494` JDK 25 Entity/Structure Limits

1. **Schema Validation & Caching:**
   - `HRMReportParser.unmarshal(InputStream)` validates every XML payload against bundled `/xsd/hrm/1.1.2/ontariomd_hrm.xsd` with allowlisted classpath import `ontariomd_hrm_dt.xsd` via `XmlUtils.createSecureSchemaFactory(XMLConstants.W3C_XML_SCHEMA_NS_URI)` and `XmlUtils.createClasspathSchemaResolver(...)`.
   - Lazily build and cache thread-safe `JAXBContext` (for `OmdCds.class`) and compiled `Schema`; do not cache initialization failures so subsequent calls retry. Create a fresh `Unmarshaller` per call.
   - `unmarshal(InputStream)` MUST NOT close the caller's `InputStream`.
   - `requireMessageModel()` initializes both `JAXBContext` and `Schema`, wrapping `JAXBException | SAXException` in a checked `IOException`.
2. **XXE Hardening + `#6494` JDK 25 Limits:**
   - Configure `SAXParserFactory` / `XMLReader` explicitly with `XMLConstants.FEATURE_SECURE_PROCESSING = true`, `http://apache.org/xml/features/disallow-doctype-decl = true`, `http://xml.org/sax/features/external-general-entities = false`, `http://xml.org/sax/features/external-parameter-entities = false`, `http://apache.org/xml/features/nonvalidating/load-external-dtd = false`, `XIncludeAware = false`, and `namespaceAware = true` — unconditionally rejecting all `DOCTYPE` and XXE payloads.
   - With `DOCTYPE` disabled, configure JDK 25 JAXP processing limits on the `XMLReader` (`entityExpansionLimit`, `totalEntitySizeLimit`, `maxGeneralEntitySizeLimit`, `elementAttributeLimit`, `maxElementDepth`) so schema-valid clinical reports containing **>100,000 predefined XML entity references (`&amp;`, `&lt;`, `&gt;`, `&quot;`, `&apos;`)**, >200 attributes on an element, or >100 nested elements unmarshal cleanly on JDK 25.

### BR-3B-03: `DOCUMENT_DIR` Containment, Relocated Storage Recovery, Bounded Read & `ISO-8859-1` Fallback

- `HRMReportParser.parseReport(LoggedInInfo, String hrmReportFileLocation)` returns `null` when the file location is null or blank.
- Resolves configured `DOCUMENT_DIR` via `PathValidationUtils.resolveConfiguredDirectory(...)`.
- **Containment & Relocated Path Recovery:**
  - Unconditionally reject any path containing traversal segments (`..`) or resolving through a symlink escaping `DOCUMENT_DIR` (`SecurityException` / `FileValidationException`).
  - Validate direct existing files inside `DOCUMENT_DIR` and relative basenames inside `DOCUMENT_DIR` via `PathValidationUtils.validateExistingPath(...)`.
  - When a stored path is an absolute or leading-slash path from a relocated server containing NO `..` traversal segments and the raw path does not exist inside `DOCUMENT_DIR`, fall back to validating ONLY its sanitized final filename component inside `DOCUMENT_DIR` via `PathValidationUtils.validatePathComponent(...)` and `PathValidationUtils.validateExistingPath(...)`.
- **Bounded File Read & Encoding Fallback:**
  - Enforce an upper byte-size cap (preventing OOM on oversized/corrupt files; reject oversized files cleanly).
  - Decode bytes strictly as UTF-8 (`CodingErrorAction.REPORT`); if UTF-8 decoding fails on legacy Latin-1 clinical characters (`CharacterCodingException`), fall back cleanly to `StandardCharsets.ISO_8859_1` before unmarshalling through `unmarshal(InputStream)`.
- Catch `IOException`, `SAXException`, `ParserConfigurationException`, `JAXBException`, and `SecurityException`, log safely without raw PHI or filesystem path disclosure (`LogSafe.exceptionTrace`), and return `null` so one unreadable, missing, or escaping file never aborts batch list rendering.

### BR-3B-04: Appropriate Report Date, Subclass Persistence & Transactional Provider/Patient Routing

1. **Appropriate Report Date (`HRMReportParser.getAppropriateDateStringFromReport`):**
   - For `"Diagnostic Imaging Report"` or `"Cardio Respiratory Report"` (case-insensitive): prefer the first accompanying observation that carries a resolved observation date/time; otherwise fall back to the report's primary event timestamp.
   - Format the resolved timestamp cleanly as a readable date/time display string in the observation/event calendar's time zone (returning `""` when absent or `report == null`).
2. **Internal Subclass Persistence (for Batch 3b/7 Ingestion):**
   - No-op when report is null. For `"Diagnostic Imaging Report"` or `"Cardio Respiratory Report"`, persist one `HRMDocumentSubClass` per accompanying observation via Batch 3a's fresh report-subclass repository, marking ONLY the first entry active (`isActive() == true`) and populating document ID, facility identifier (`getSendingFacilityId()`), subclass code, mnemonic, description, and optional observation date.
3. **Transactional Provider Delivery (Internal Routing Service):**
   - Returns `false` when report is null.
   - Executes inside a Spring `TransactionTemplate` configured with **`TransactionDefinition.ISOLATION_READ_COMMITTED`** (MariaDB 11.8 snapshot-isolation safety), acquiring a pessimistic lock via `HRMDocumentDao.findForUpdate(reportId)` (throwing `IllegalArgumentException("HRM report does not exist")` if absent).
   - **Practitioner ID Guard:** Only strip the 1-character regulatory prefix (`substring(1)`) and query `ProviderDao.getProviderByPractitionerNo(...)` when `report.getDeliverToUserId()` is non-null with length `>= 2` (preserving full 8-digit CNO numbers such as `"N12345678"` → `"12345678"` without NPE or index errors).
   - **Resident Tagging (`queens_resident_tagging`):** When enabled and `report.getHCN()` is non-blank, look up `DemographicDao.searchDemographicByHIN(hcn)` once; add the patient's MRP provider plus non-blank `midwife`, `nurse`, and `resident` provider numbers from `DemographicCustDao.findAllByDemographicNumber(...)` ONLY after verifying each candidate provider exists in `ProviderDao`.
   - **Consistent Persistence, Stale `"-1"` Cleanup & Forwarding:**
     - When one or more real providers match, delete any stale unclaimed `"-1"` placeholder routing row for the document via `HRMDocumentToProviderDao.deleteByHrmDocumentIdAndProviderNo(reportId, "-1")`.
     - For each target provider: insert a new `HRMDocumentToProvider` (`signedOff = 0`, `viewed = 0`, `setMrpDemographicNo(null)`) via `persist` if absent, or clear `setMrpDemographicNo(null)` and `merge` if an existing automatic-MRP row is present (converting automatic routing to direct delivery).
     - Apply active `IncomingLabRulesDao.findCurrentByProviderNo(providerNo)` rules containing `"HRM"` in `getForwardTypeStrings()`: insert via `persist` if absent, or clear `setMrpDemographicNo(null)` and `merge` if present.
   - Return `true` iff at least one recipient provider was matched.
4. **Demographic Matching Guard (Non-Empty DOB):**
   - Honor `omd_hrm_demo_matching_criteria`: skip matching whenever `report.getHCN()` is null/blank OR `report.getDateOfBirthAsString()` is null/blank (preventing blank-DOB cross-matches). Match 4-way (`HIN` + case-insensitive gender + DOB + legal last name) when enabled, else 2-way (`HIN` + case-insensitive DOB).

### BR-3B-05: `HRMUtil` Access Enforcement, Lazy Beans & `#6928` (`BUG-D10-05`, `W3B-D10-07`) Fixes

1. **Zero-`<clinit>` Lazy Bean Resolution:** Resolve `HRMDocumentDao`, `HRMDocumentToDemographicDao`, Batch 3a's fresh subclass & facility-rule repositories, `HRMCategoryDao`, `NioFileManager`, and `SecurityInfoManager` lazily per method call (and resolve subclass/rule repositories only inside the Diagnostic Imaging / Cardio Respiratory path).
2. **Region, Privilege & Patient-Lockout Enforcement (`listHRMDocuments`):**
   - Return an empty `ArrayList` when `!CarlosProperties.getInstance().isOntarioBillingRegion()`.
   - Require `_hrm` READ via `SecurityInfoManager.hasPrivilege(loggedInInfo, "_hrm", SecurityInfoManager.READ, null)`; audit unauthorized attempts via `LogAction.addLog` and return an empty `ArrayList` on denial.
   - Parse `patient = HRMReportAccess.number(demographicNo)`; when `patient != null && patient > 0 && !HRMReportAccess.mayReadPatient(...)`, audit `LogConst.NORIGHT` / `LogConst.CON_HRM` and return an empty `ArrayList`.
   - Pre-filter every candidate document via `HRMReportAccess.listFilter(SecurityInfoManager, loggedInInfo, true)` and verify patient membership via `HrmVersionService` BEFORE parsing its XML file.
   - When `filterDuplicates == true`, group versions via `HrmVersionService.ReportGroup`, select the newest version via the **strictly transitive version-recency comparator** (BR-3B-06 §5), populate `"versions"` via `HrmVersionService.format(...)`, and populate the earlier-version IDs entry read by `HrmBlockLoader.java` strictly excluding the winning report's own ID.
3. **Deleted `HRMCategory` Null Safety (`#6928` `BUG-D10-05`):**
   - When `HRMDocument.getHrmCategoryId()` is non-null, look up `HRMCategory` via `HRMCategoryDao.find(...)`; if absent or its category name is null, use `""` instead of throwing NPE.
4. **Active Subclass Priority & Delimiter-Less Subclass Preservation (`#6928` `W3B-D10-07`):**
   - In BOTH `listHRMDocuments` and `getHRMDocumentById`:
     - For `"Diagnostic Imaging Report"` or `"Cardio Respiratory Report"` (case-insensitive): inspect stored `HRMDocumentSubClass` rows and prefer the row with `isActive() == true` (tie-breaking deterministically by lowest `id`), falling back to the lowest-`id` row only when none is active; resolve its facility rule description via Batch 3a's fresh SQL table `HRMSubClass` repository, falling back to the report's first accompanying observation subclass when absent.
     - For all other report classes (e.g., `"Medical Records Report"`, `"Consultant Report"`, `"Other Letter"`, `"Diagnostic Test Report"`): if the report's first report subclass is non-blank and contains `^`, split on `\^` and use part `[1]` when non-blank (else trimmed part `[0]`); if it does NOT contain `^` (delimiter-less), use the trimmed value directly rather than dropping it to `""`.
5. **Display Name & Sorting:**
   - Display name precedence: non-empty description → non-empty display subclass → report type. When `"C".equalsIgnoreCase(reportStatus)`, prepend `"(Cancelled) "`.
   - Sort returned entries safely (null-safe) by `"report_date"` (default used by all untouched callers) and support `"time_received"`, `"report_type"`, and `"category"` cleanly; reverse when `!sortAsc`.
6. **`getHRMDocumentById` & `renderHRM`:**
   - Both require `_hrm` READ (`SecurityException("missing required sec object (_hrm)")`) and `HRMReportAccess.requireReport(...)`.
   - `getHRMDocumentById` returns `null` when the document does not exist or XML parsing returns `null`; otherwise computes and sets `displayName` using the active-subclass and delimiter-less rules above.
   - `renderHRM` renders PDF bytes via `HRMPDFCreator`, saves a temp file via `NioFileManager.saveTempFile(...)`, and wraps `IOException | PDFGenerationException` in a `PDFGenerationException` carrying a non-PHI diagnostic message referencing the report's display name (falling back to `"Unavailable report"` when unavailable).

### BR-3B-06: `HRMResultsData` Inbox Results, `accessionNumber = null`, Complete Field Mapping & `#7307` P1 / `#6928` (`W2B-D10-07`) Fixes

1. **Provider & Status Normalization:**
   - `providerNo == null || providerNo.isEmpty()` → `"%"` (any provider); `"0"` → `"-1"` (unassigned).
   - `status`: `null` or `"N"` → `viewed = 2, signedOff = 0`; `"A"` or `"F"` → `viewed = 2, signedOff = 1`; `""` → `viewed = 2, signedOff = 2`.
   - When `demographicNumber == null` and non-blank patient search criteria (`firstName`, `lastName`, `hin`) are provided, verify `DemographicManager.checkPrivilege(loggedInInfo, SecurityInfoManager.READ)` before querying.
2. **Pre-Load Access Filtering, Deduplication & Viewed Timing:**
   - Obtain `HRMReportAccess.listFilter(SecurityInfoManager, loggedInInfo, false)` ONCE before iterating provider routes.
   - Deduplicate routing rows by `hrmDocumentId` BEFORE loading links or parsing XML so multiple provider routes never emit duplicate inbox rows or self-versions.
   - Evaluate the `listFilter` predicate BEFORE calling `DemographicManager.getDemographic(...)` or parsing XML so locked-out patients are silently omitted without throwing or failing the inbox.
   - Tolerate `demographic.getHin() == null` cleanly without throwing NPE (`gap-records-hrm-inbox-null-hin`).
   - Any path marking a provider routing row viewed (`viewed = 1`) MUST do so ONLY AFTER XML parsing returns a non-null `HRMReport`.
3. **Complete `LabResultData` Mapping & CRITICAL `accessionNumber = null` Invariant:**
   - **`row.accessionNumber` MUST remain `null`.** Never populate `accessionNumber` with `report.getSendingFacilityReportNo()`, because downstream inbox deduplicators collapse non-HL7 items by `(labType, accessionNumber)` without patient or facility scope and would silently drop distinct patients' reports.
   - Populate all required `LabResultData` fields accurately:
     - `labType = LabResultData.HRM`, `discipline = "HRM"`, `segmentID = String.valueOf(doc.getId())`
     - `dateTime` and `dateObj` from `doc.getTimeReceived()`
     - `reportStatus` and `resultStatus` from normalized HRM status (`"S"`, `"P"`, `"C"`, `"D"`)
     - **`finalRes = "S".equalsIgnoreCase(status)`** (`true` ONLY for final/signed `"S"`; strictly `false` for `"P"`, `"C"`, `"D"`, or blank)
     - **`cancelledReport = "C".equalsIgnoreCase(status)`** (`#7307` P1 — ensuring cancelled HRM reports never render as Final in `/inbox/mine` or Inbox Hub)
     - `acknowledgedStatus` (`"A"` when signed off, `"N"` otherwise), `patientName`, `sex`, `healthNumber` (null-safe; remains `null` when linked patient has null HIN), `requestingClient`, `priority`, `description`, `label`
     - Earlier-version IDs populated via `LabResultData.getDuplicateLabIds()` strictly excluding the row's own ID (never self-referencing).
4. **`ANY_PROVIDER` Paging Integrity (`#6928` `W2B-D10-07`):**
   - Combine Batch 3a's deterministic `ORDER BY` and canonical single-row-per-document `ANY_PROVIDER` query in `HRMDocumentToProviderDao.findForInbox` with document-ID deduplication so paged any-provider queries emit zero cross-page duplicates and zero truncated empty slices while matching documents exist.
5. **Cross-Patient Isolation & Strictly Transitive Version-Recency Ordering:**
   - Group versions strictly via `HrmVersionService.ReportGroup.forLinks(hrmReport, links, docId)` (isolating unfiled reports and different patients into distinct groups).
   - Select the winning newest report within each version group using a **strictly transitive** `Comparator` (TimSort-safe, never throwing `IllegalArgumentException: Comparison method violates its general contract`):
     1. Parse the 6th caret-delimited field (index 5) of `getMessageUniqueId()` when present and numeric (`OptionalLong`), ordering present timestamps deterministically vs absent timestamps and higher numeric timestamp first when both are present.
     2. Non-cancelled beats cancelled (`!"C".equalsIgnoreCase(status)` beats `"C".equalsIgnoreCase(status)`).
     3. Higher document ID wins (null-safe).
   - `populateHrmResultWithDemographicFromReport(loggedInInfo, resultData)` loads and parses the report for `Integer.parseInt(resultData.segmentID)` and updates `resultData.patientName` to `report.getLegalName()` when non-blank.

---

## Security & Privacy

1. **XXE & DTD Hardening:** `HRMReportParser.unmarshal` unconditionally disables `DOCTYPE`, external general/parameter entities, external DTDs, and XInclude, and allowlists only bundled classpath XSD import `ontariomd_hrm_dt.xsd`. Raising JDK 25 structural/entity limits (`#6494`) applies ONLY to predefined XML entities and document depth/attribute counts while `disallow-doctype-decl = true` stays enforced.
2. **Path Traversal, Symlink & Size-Bound Defense:** File parsing validates `DOCUMENT_DIR` containment via `PathValidationUtils.validateExistingPath` on every code path (including relocated filename recovery), enforces an upper XML byte-size cap, and rejects `..` traversal and escaping symlinks by catching `SecurityException`, logging safely without paths or PHI, and returning `null`.
3. **Patient-Level Access Control:**
   - `HRMUtil.listHRMDocuments`, `getHRMDocumentById`, and `renderHRM` enforce `_hrm` READ and `HRMReportAccess` patient-lockout checks (plus `HrmVersionService` patient membership) BEFORE reading report XML files.
   - `HRMResultsData.populateHRMdocumentsResultsData` enforces `HRMReportAccess.listFilter(..., false)` BEFORE loading patient demographics or parsing XML.
4. **No PHI in Logs:** Never log patient names, health card numbers, dates of birth, report text, or raw filesystem paths; use `LogSafe.exceptionTrace(...)` for sanitized exception logging.

---

## Acceptance Criteria

1. All 4 Tier B facades and their cleanly decomposed CARLOS MVC collaborators compile cleanly on Java 25 with CARLOS `GPL-2.0-or-later` headers, zero Checkstyle/SpotBugs/PMD warnings, zero legacy Tier C references, and strictly minimal Tier B ABI matching ONLY the 18 `HRMReport`, 4 `HRMReportParser`, 3 `HRMUtil`, and 5 `HRMResultsData` verified `LIVE_EXT` signatures (zero dead constants or dead/cross-batch methods on Tier B stubs).
2. `HRMUtil` performs zero `SpringUtils.getBean(...)` calls during `<clinit>`.
3. `Batch3bCharacterizationTest` and fresh Role B JUnit 5 BDD suites pass 100%, verifying:
   - OntarioMD 1.1.2 XSD validation of text and binary HRM XML and strict rejection of `DOCTYPE`/XXE payloads.
   - `#6494`: Unmarshalling a schema-valid HRM XML containing **>100,000 `&amp;` predefined entity references** in `<cdsd:TextContent>` succeeds cleanly on JDK 25 while `DOCTYPE` is rejected.
   - `#6928` `BUG-D10-05`: null-safe omitted `<HealthCard>`, omitted `<Address>`, `<Formatted>` vs `<Structured>` without `<PostalZipCode>`, empty `<ReportsReceived>`, empty `<OBRContent>`, partial DOB (`FIELD_UNDEFINED`), structured `<PhoneNumber>`, comma-safe names, and deleted `HRMCategory` in `HRMUtil.listHRMDocuments`.
   - `#6928` `W3B-D10-07`: `HRMUtil` prefers `isActive() == true` subclass over lowest-ID fallback and preserves delimiter-less Medical Records subclasses.
   - `#6928` 8-digit CNO: `HRMReport.getDeliverToUserId()` preserves 9-character IDs (`N12345678`), and internal provider routing strips only the 1-character prefix when length `>= 2`, executes under `ISOLATION_READ_COMMITTED`, validates `DemographicCust` providers, clears stale `"-1"` placeholders, persists new rows consistently, and skips blank DOBs during patient matching.
   - `#7307` P1 & inbox invariants: `HRMResultsData.populateHRMdocumentsResultsData` sets `cancelledReport = true` for `"C"`, `finalRes = "S".equalsIgnoreCase(status)`, `discipline = "HRM"`, **`accessionNumber = null`**, non-self-referencing earlier-version IDs (`LabResultData.getDuplicateLabIds()`), strictly transitive version-recency ordering, null-HIN safety, and `HRMReportAccess.listFilter(..., false)` pre-filtering.
   - `DOCUMENT_DIR` containment handling relative basenames and relocated paths, UTF-8 → `ISO-8859-1` fallback, byte-size bounds, and safe `null` return on traversal (`../`) or symlink escape.
4. `JaxbUnmarshalCompatibilityUnitTest`, `CdsExportHospitalReport*UnitTest`, `ConsultationManagerUnitTest`, and HRM Playwright checks (`provider-linking-rules`, `inbox-hrm-file-forward`, `gap-records-hrm-inbox-null-hin`, `hrm-version-history`) pass cleanly.
