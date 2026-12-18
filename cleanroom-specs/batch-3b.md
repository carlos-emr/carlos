# Clean-Room Specification — Track 1 Batch 3b: HRM Parsers & Services

- **Document Type:** IEEE 830 Behavioral & Interface Specification (Clean-Room v2, Role A)
- **Target Branch:** `release/2026.08` (Java 25 `<release>25</release>`, Spring 7, Hibernate 7, Jakarta XML Binding 4)
- **License for All Clean-Room Outputs:** `GPL-2.0-or-later` (CARLOS standard header)
- **Normative References:**
  - OntarioMD HRM XML Schema Definition v1.1.2 (bundled at `src/main/resources/xsd/hrm/1.1.2/ontariomd_hrm.xsd`, SHA-256 `308ce49b9d256b9c5c6aa7dc0180817ae1ca2b772222600753b2aa050407b84c`, importing `ontariomd_hrm_dt.xsd`, SHA-256 `67eff70e8d6d78c5433240d60140b95b09c23717194fcc1b2ab4097935771568`) — OntarioMD EMR HRM [ON] v4.3 Final
  - JDK 25 JAXP XML processing limits (`#6494`): support >100,000 predefined XML entity references (`&amp;`, `&lt;`, `&gt;`, `&quot;`, `&apos;`), >200 attributes/element, and >100 element depth while strictly forbidding `DOCTYPE` and XXE
  - CARLOS Architecture Standards (`docs/architecture/mvc.md`, `docs/architecture/layer-names.md`, `docs/architecture/library-conventions.md`)
  - Spec-Authorized Behavioral Fixes: `#6928` (`BUG-D10-05`, `W3B-D10-07`, `W2B-D10-07`, 8-digit CNO `DeliverToUserID`) and `#7307` P1 (`LabResultData.cancelledReport = true` for cancelled `"C"` reports)
  - Depends on Batch 3a (HRM Data Layer)

---

## Scope & Purpose

Batch 3b replaces the four Hospital Report Manager (HRM) domain parser, listing, routing, and inbox-result components while preserving all active Tier B external facade contracts and decomposing all internal logic into fresh, focused CARLOS MVC `@Service` / domain-noun classes and Java 25 `record`s.

### Target Tier B Facades (4)

1. `io.github.carlos_emr.carlos.hospitalReportManager.HRMReport`
2. `io.github.carlos_emr.carlos.hospitalReportManager.HRMReportParser`
3. `io.github.carlos_emr.carlos.hospitalReportManager.HRMUtil`
4. `io.github.carlos_emr.carlos.lab.ca.on.HRMResultsData`

### Mandatory CARLOS MVC + Java 25 Decomposition

Per `docs/architecture/layer-names.md` and `docs/architecture/library-conventions.md`, each Tier B class MUST remain a thin, cleanly structured facade delegating internal workflows to focused, testable collaborators using Java-style acronym casing (`Hrm*`, never `*Helper`/`*Utils`/`*Obj`/`*Bean`/`*Handler`):
- **XML Unmarshalling & Bounded File Loading** (e.g., `HrmXmlMessageParser`): owns cached `JAXBContext`, OntarioMD 1.1.2 `Schema`, XXE-hardened & `#6494` JDK 25 limit-configured `SAXSource`, bounded file reading with `ISO-8859-1` fallback, and `DOCUMENT_DIR`-contained file resolution (supporting OSCAR 19 migrated basename and relocated path recovery while denying path traversal and symlink escapes).
- **Report Field Extraction & Date Formatting** (e.g., `HrmReportDateFormatter`, `HrmObservationSummary` record): null-safe extraction over `OmdCds`, `Demographics`, `ReportsReceived`, and `TransactionInformation`, including partial-date `DatatypeConstants.FIELD_UNDEFINED` protection, structured phone extraction, and comma-safe recipient name formatting.
- **Patient & Provider Routing** (e.g., `HrmReportRoutingService`): `ISOLATION_READ_COMMITTED` transactional `findForUpdate` provider delivery, 8-digit CNO / CPSO practitioner lookup, `queens_resident_tagging` with validated `DemographicCust` providers, stale `"-1"` placeholder cleanup on real assignment, `IncomingLabRules` `"HRM"` forwarding, clearing `mrpDemographicNo`, non-empty-DOB 4-way/2-way demographic matching, and subclass persistence via Batch 3a's fresh subclass repository.
- **Chart Listing & Display-Name Resolution** (e.g., `HrmDisplayNameResolver`, `HrmPatientReportListingService`): privilege & per-patient access checks, strict `HrmVersionService.patientIds` membership enforcement, version grouping (`HrmVersionService.ReportGroup`), transitive version-recency ordering, active-subclass preference, delimiter-less subclass handling, deleted-category null safety, and PDF rendering delegation.
- **Inbox Result Assembly** (e.g., `HrmInboxResultsService`): provider/status normalization, `HRMReportAccess.listFilter(..., false)` pre-filtering before demographic loading, complete `LabResultData` mapping (leaving `accessionNumber = null`, setting `discipline = "HRM"`, `dateTime = timeReceived`, `finalRes = "S".equalsIgnoreCase(status)`, `cancelledReport = "C".equalsIgnoreCase(status)`), deduplication by document ID before parsing, non-self-referencing `duplicateLabIds`, cross-patient `ReportGroup.forLinks` isolation, and transitive version-recency ordering.
- **Facade-to-Collaborator Wiring for Testability:** Because callers invoke `HRMUtil` and `HRMReportParser` via static facade methods and `HRMResultsData` via its public no-arg constructor, these Tier B facades MUST resolve Spring-managed Tier B DAOs/Managers (`HRMDocumentDao`, `HRMDocumentToDemographicDao`, `HRMDocumentToProviderDao`, `HRMCategoryDao`, `ProviderDao`, `IncomingLabRulesDao`, `DemographicDao`, `DemographicCustDao`, `DemographicManager`, `SecurityInfoManager`, `NioFileManager`, `PlatformTransactionManager`) and Batch 3a's fresh subclass/rule repositories lazily via `SpringUtils.getBean(...)` and construct/delegate to their internal decomposed collaborators directly (rather than looking up internal `@Service` facades via `SpringUtils.getBean(...)`). Furthermore, `HRMUtil` MUST resolve subclass/rule repositories lazily only when needed (e.g., inside the Diagnostic Imaging / Cardio Respiratory branch), never on Medical Records reports.

---

## External Contracts

### 1. `io.github.carlos_emr.carlos.hospitalReportManager.HRMReport`

Active caller-required public API (listed alphabetically; zero-caller legacy accessors and package-private date helpers are intentionally omitted):
- **Constructors:**
  - `public HRMReport(OmdCds hrmReport)`
  - `public HRMReport(OmdCds root, String hrmReportFileLocation, String fileData)`
- **Public Methods (Alphabetical):**
  - `public List<List<Object>> getAccompanyingSubclassList()`
  - `public String getAddressCity()`
  - `public String getAddressLine1()`
  - `public String getAddressLine2()`
  - `public byte[] getBinaryContent()`
  - `public String getCountrySubDivisionCode()`
  - `public List<Integer> getDateOfBirth()`
  - `public String getDateOfBirthAsString()`
  - `public String getDeliverToUserId()`
  - `public String getDeliverToUserIdFirstName()`
  - `public String getDeliverToUserIdLastName()`
  - `public String getDeliveryToUserIdFormattedName()`
  - `public OmdCds getDocumentRoot()`
  - `public String getEnrollmentStatus()`
  - `public String getFileData()`
  - `public String getFileExtension()`
  - `public String getFileLocation()`
  - `public String getFirstAccompanyingSubClass()`
  - `public String getFirstAccompanyingSubClassDateTime()`
  - `public String getFirstReportClass()`
  - `public Calendar getFirstReportEventTime()`
  - `public String getFirstReportSubClass()`
  - `public String getFirstReportTextContent()`
  - `public String getGender()`
  - `public String getHCN()`
  - `public Calendar getHCNExpiryDate()`
  - `public String getHCNProvinceCode()`
  - `public String getHCNVersion()`
  - `public Integer getHrmDocumentId()`
  - `public Integer getHrmParentDocumentId()`
  - `public String getLegalFirstName()`
  - `public String getLegalLastName()`
  - `public String getLegalName()`
  - `public String getMediaType()`
  - `public String getMessageUniqueId()`
  - `public String getPersonStatus()`
  - `public String getPhoneNumber()`
  - `public String getPostalCode()`
  - `public String getResultStatus()`
  - `public String getSendingAuthor()`
  - `public String getSendingFacilityId()`
  - `public String getSendingFacilityReportNo()`
  - `public String getUniqueVendorIdSequence()`
  - `public String getZipCode()`
  - `public boolean isBinary()`
  - `public void setFileLocation(String fileLocation)`
  - `public void setHrmDocumentId(Integer hrmDocumentId)`
  - `public void setHrmParentDocumentId(Integer hrmParentDocumentId)`

### 2. `io.github.carlos_emr.carlos.hospitalReportManager.HRMReportParser`

- **Private Constructor** (non-instantiable static facade).
- **Active Public Static Methods (Alphabetical):**
  - `public static String getAppropriateDateStringFromReport(HRMReport report)`
  - `public static HRMReport parseReport(LoggedInInfo loggedInInfo, Integer hrmDocumentId)`
  - `public static HRMReport parseReport(LoggedInInfo loggedInInfo, String hrmReportFileLocation)`
  - `public static HRMReport parseReport(LoggedInInfo loggedInInfo, String hrmReportFileLocation, List<Throwable> errors)`
  - `public static void requireMessageModel() throws IOException`
  - `public static OmdCds unmarshal(InputStream input) throws IOException, SAXException, ParserConfigurationException, JAXBException`
*(Zero-external-caller legacy static routing helpers and legacy Date-returning observation helper are intentionally omitted from `HRMReportParser`; provider, demographic, and subclass routing live on the dedicated internal `HrmReportRoutingService` collaborator.)*

### 3. `io.github.carlos_emr.carlos.hospitalReportManager.HRMUtil`

- **Private Constructor** (non-instantiable static facade).
- **Constants:**
  - `public static final String DATE = "time_received";`
  - `public static final String TYPE = " report_type";` *(preserve exact leading space for external callers)*
- **Active Public Static Methods (Alphabetical):**
  - `public static HRMDocument getHRMDocumentById(LoggedInInfo loggedInInfo, Integer hrmId)`
  - `public static ArrayList<HashMap<String, ? extends Object>> listHRMDocuments(LoggedInInfo loggedInInfo, String sortBy, boolean sortAsc, String demographicNo, boolean filterDuplicates)`
  - `public static Path renderHRM(LoggedInInfo loggedInInfo, Integer hrmId) throws PDFGenerationException`
*(Zero-external-caller legacy subclass-mapping listing method is intentionally omitted.)*
- **Class-Loading Invariant (CRITICAL):**
  - `HRMUtil` MUST perform **ZERO `SpringUtils.getBean(...)` calls during static initialization (`<clinit>`)**. Every DAO, service, `NioFileManager`, and `SecurityInfoManager` MUST be resolved lazily per method call so unit tests loading `HRMUtil.class` (such as `Mockito.mockStatic(HRMUtil.class)`) succeed without a Spring context.
- **Map Key Contracts:**
  - `listHRMDocuments` returns maps containing keys: `"id"` (`Integer`), `"time_received"` (`String`, `""` if null), `"report_type"` (`String`), `"report_status"` (`String`), `"report_date"` (`String`, `""` if null), `"category"` (`String`, `""` if null/unmapped), `"description"` (`String`), `"class_subclass"` (`String`), `"name"` (`String`), and when `filterDuplicates == true`: `"duplicateLabIds"` (comma-joined older version IDs strictly excluding the winning report's own ID, `""` if none) and `"versions"` (`List<HrmVersionService.Version>`).

### 4. `io.github.carlos_emr.carlos.lab.ca.on.HRMResultsData`

- **Constructor:**
  - `public HRMResultsData()`
- **Active Public Instance Methods:**
  - `public Collection<LabResultData> populateHRMdocumentsResultsData(LoggedInInfo loggedInInfo, String providerNo, String status, Date newestDate, Date oldestDate, boolean isPaged, Integer page, Integer pageSize)`
  - `public Collection<LabResultData> populateHRMdocumentsResultsData(LoggedInInfo loggedInInfo, String providerNo, String firstName, String lastName, String hin, String demographicNumber, String status, Date newestDate, Date oldestDate, boolean isPaged, Integer page, Integer pageSize)`
  - `public Collection<LabResultData> populateHRMdocumentsResultsData(LoggedInInfo loggedInInfo, String providerNo, String firstName, String lastName, String hin, String demographicNumber, String status, Date newestDate, Date oldestDate, boolean isPaged, Integer page, Integer pageSize, Date signedOffSince)`
- **Active Public Static Method:**
  - `public static LabResultData populateHrmResultWithDemographicFromReport(LoggedInInfo loggedInInfo, LabResultData resultData)`
*(Zero-external-caller legacy message-date and recency helpers are intentionally omitted from the public `HRMResultsData` facade; transitive version-recency ordering lives in a shared internal comparator used by both `HrmInboxResultsService` and `HrmPatientReportListingService`.)*

---

## Behavioral Requirements

### BR-3B-01: `HRMReport` Extraction, Partial-Date Safety & `#6928` (`BUG-D10-05`) Spec-Authorized Fixes
1. **Null-Safe Optional `<HealthCard>` (`#6928` `BUG-D10-05`):**
   - Per OntarioMD XSD v1.1.2, `<HealthCard>` is optional (`minOccurs="0"`), and `<Version>` and `<Expirydate>` inside `healthCard` are optional (`minOccurs="0"`).
   - When `demographics.getHealthCard()` is `null`: `getHCN()`, `getHCNVersion()`, and `getHCNProvinceCode()` MUST return `""`, and `getHCNExpiryDate()` MUST return `null` (never throw `NullPointerException`).
   - When present: return the corresponding field or `""` (or `null` for absent `expirydate`; `expirydate.toGregorianCalendar()` when present).
2. **Null-Safe Optional `<Address>` & `<Formatted>` vs `<Structured>` Choice (`#6928` `BUG-D10-05`):**
   - Per `ontariomd_hrm_dt.xsd`, `<Address>` is `minOccurs="0"` and is an `xs:choice` of `<Formatted>` or `<Structured>`; within `<Structured>`, `(City, CountrySubdivisionCode, PostalZipCode)` is optional (`minOccurs="0"`).
   - When `demographics.getAddress()` is `null` or empty: all six address accessors (`getAddressLine1`, `getAddressLine2`, `getAddressCity`, `getCountrySubDivisionCode`, `getPostalCode`, `getZipCode`) return `""`.
   - When the first `<Address>` uses `<Formatted>` (`getStructured() == null`): `getAddressLine1()` returns the `<Formatted>` text (or `""` if null); the other five address accessors return `""`.
   - When the first `<Address>` uses `<Structured>`: return each structured field (or `""` when null) and guard `getPostalZipCode() != null` before reading `getPostalCode()` / `getZipCode()`.
3. **Null-Safe `ReportsReceived` & `OBRContent` Extraction (`#6928` `BUG-D10-05`):**
   - `getAccompanyingSubclassList()` returns an empty list whenever `reportsReceived` is null/empty or its `OBRContent` list is null/empty.
   - Each entry in `getAccompanyingSubclassList()` contains `[accompanyingSubClass, accompanyingMnemonic, accompanyingDescription]` (3 elements, capturing `<AccompanyingDescription>` accurately); when `observationDateTime` is present and resolves to a calendar date/time, append two additional elements: the `Date` instance and its display string formatted using `"EEE MMM dd HH:mm:ss z yyyy"` in the observation calendar's time zone.
   - `getFirstAccompanyingSubClassDateTime()` and `getFirstAccompanyingSubClass()` MUST guard against empty `OBRContent` and absent `ObservationDateTime` (returning `""` and `null` respectively).
   - `getBinaryContent()` MUST guard non-empty `reportsReceived` and non-null `Content`.
   - `getFirstReportTextContent()` returns `java.util.Base64.getEncoder().encodeToString(binary)` (using JDK 25 `java.util.Base64`, not Commons Codec) when `isBinary()` and `binary != null`, else `TextContent` (or `null`).
4. **8-Digit CNO Practitioner ID Support (`#6928`) & Comma-Safe Recipient Formatting:**
   - Per OntarioMD XSD v1.1.2, `DeliverToUserID` has `maxLength = 9` (1-character regulatory prefix such as `C`/`D`/`N` + up to 8 digits, e.g., 8-digit CNO `N12345678` or 6-digit CPSO `D123456`). `getDeliverToUserId()` MUST return the complete value without truncation.
   - `getDeliveryToUserIdFormattedName()` MUST format the recipient name comma-safely: `"<last>, <first>"` only when BOTH last and first names are non-blank; return the non-blank part alone without leading or trailing commas when only one is present; return `""` when both are absent or blank.
5. **Partial DOB `DatatypeConstants.FIELD_UNDEFINED` Safety & Structured `<PhoneNumber>`:**
   - When resolving `<DateOfBirth>` (`DateFullOrPartial` supporting `dateTime`, `fullDate`, `yearMonth`, or `yearOnly`), check `year != DatatypeConstants.FIELD_UNDEFINED`, `month != DatatypeConstants.FIELD_UNDEFINED`, and `day != DatatypeConstants.FIELD_UNDEFINED`.
   - `getDateOfBirth()` returns `[year, month, day]` only when all three components are defined (or omits undefined sentinel values cleanly so `Integer.MIN_VALUE` is never surfaced as a date component).
   - `getDateOfBirthAsString()` formats `"%d-%02d-%02d"` when year, month, and day are all defined; when DOB is absent or partial (undefined month or day), return `""` safely instead of throwing or formatting `DatatypeConstants.FIELD_UNDEFINED`.
   - `getPhoneNumber()` MUST guard empty phone lists and extract the phone number cleanly from BOTH unstructured text `<PhoneNumber>` content and structured `<PhoneNumber>` child elements (`<AreaCode>`, `<Number>`, `<Extension>` — joining non-blank parts cleanly), returning `""` when absent.
   - `getGender()`, `getPersonStatus()`, `getFirstReportClass()`, `getMediaType()` guard null enum values safely, returning `""` when absent.

### BR-3B-02: `HrmXmlMessageParser` Secure XSD 1.1.2 Unmarshalling, Size Bounds & `#6494` JDK 25 XML Limits
1. **OntarioMD HRM 1.1.2 Schema Validation:**
   - `unmarshal(InputStream)` validates every XML payload against bundled `/xsd/hrm/1.1.2/ontariomd_hrm.xsd` with allowlisted classpath import `ontariomd_hrm_dt.xsd` via `XmlUtils.createSecureSchemaFactory(XMLConstants.W3C_XML_SCHEMA_NS_URI)` and `XmlUtils.createClasspathSchemaResolver(...)`.
   - `JAXBContext` (for `OmdCds.class`) and compiled `Schema` are lazily built once and cached in thread-safe references; a build failure is not cached so subsequent calls retry. A fresh `Unmarshaller` is created per invocation.
   - `unmarshal(InputStream)` MUST NOT close the caller's `InputStream`.
   - `requireMessageModel()` initializes both `JAXBContext` and `Schema`, wrapping `JAXBException | SAXException` in `IOException("HRM message model unavailable", e)`.
2. **XXE Prevention (SpotBugs `XXE_SAXPARSER`/`XXE_XMLREADER` Clean) + `#6494` JDK 25 Entity/Structure Limits:**
   - Configure `SAXParserFactory` / `XMLReader` explicitly with `XMLConstants.FEATURE_SECURE_PROCESSING = true`, `http://apache.org/xml/features/disallow-doctype-decl = true`, `http://xml.org/sax/features/external-general-entities = false`, `http://xml.org/sax/features/external-parameter-entities = false`, `http://apache.org/xml/features/nonvalidating/load-external-dtd = false`, `XIncludeAware = false`, and `namespaceAware = true` — strictly refusing all `DOCTYPE` and XXE payloads.
   - Because `DOCTYPE` is disallowed (eliminating DTD-defined entity expansion bombs), configure JDK 25 JAXP structural/entity limits on the `XMLReader` (`http://www.oracle.com/xml/jaxp/properties/entityExpansionLimit`, `totalEntitySizeLimit`, `maxGeneralEntitySizeLimit`, `elementAttributeLimit`, `maxElementDepth`) so schema-valid clinical reports containing **>100,000 predefined XML entity references (`&amp;`, `&lt;`, `&gt;`, `&quot;`, `&apos;`)**, >200 attributes on an element, or >100 nested elements unmarshal cleanly under JDK 25 without throwing `JAXP00010003` / `JAXP00010001` / `JAXP00010004`.

### BR-3B-03: `HrmXmlMessageParser` `DOCUMENT_DIR` Containment, Relocated OSCAR 19 Paths, `ISO-8859-1` Fallback & Size Caps
- `parseReport(LoggedInInfo, Integer hrmDocumentId)` loads `HRMDocument` via `HRMDocumentDao.find(hrmDocumentId)` and delegates to `parseReport(loggedInInfo, doc.getReportFile())`, returning `null` if the document is not found.
- `parseReport(LoggedInInfo, String hrmReportFileLocation, List<Throwable> errors)`:
  - Returns `null` immediately when `hrmReportFileLocation == null` or blank.
  - Resolves the configured `DOCUMENT_DIR` directory via `PathValidationUtils.resolveConfiguredDirectory(...)`.
  - **Containment & Relocated / Leading-Slash OSCAR 19 Fallback (Sonar `S2083` Hardened):**
    - Reject any input containing path traversal segments (`..`) or resolving through a symlink that escapes `DOCUMENT_DIR` by throwing `SecurityException` (caught and recorded in `errors`, returning `null`).
    - First attempt containment validation when `hrmReportFileLocation` resolves to an existing file directly inside `DOCUMENT_DIR` via `PathValidationUtils.validateExistingPath(candidate, documentDir)`.
    - If `hrmReportFileLocation` is a relative basename (e.g., `"o19-basename.xml"`), resolve it inside `DOCUMENT_DIR` and validate with `PathValidationUtils.validateExistingPath(...)`.
    - If `hrmReportFileLocation` is an absolute or leading-slash legacy OSCAR 19 path from a relocated server (e.g., `/old/server/OscarDocument/document/report.xml` or `/report.xml`) containing NO `..` traversal segments and the raw path does not exist inside `DOCUMENT_DIR`, fall back to validating ONLY its sanitized final filename component inside `DOCUMENT_DIR` via `PathValidationUtils.validatePathComponent(...)` and `PathValidationUtils.validateExistingPath(candidate, documentDir)` — preserving strict traversal and symlink escape denial!
  - **Bounded Read & `ISO-8859-1` Fallback:**
    - Enforce a maximum file size bound (preventing OOM on oversized/corrupt files; e.g., reject files exceeding a configured safe upper limit such as 50 MiB with `IOException`).
    - Decode file bytes as `StandardCharsets.UTF_8` using a strict decoder (`CodingErrorAction.REPORT`); if UTF-8 decoding fails on legacy OSCAR 19 XML containing Latin-1 clinical characters (`CharacterCodingException` / `MalformedInputException`), fall back cleanly to `StandardCharsets.ISO_8859_1`, and unmarshal via `unmarshal(InputStream)` (feeding the decoded UTF-8 bytes or original stream as appropriate for the XML declaration).
  - Catches `FileNotFoundException`, `SAXException`, `ParserConfigurationException`, `JAXBException`, `IOException`, AND `SecurityException` (including `FileValidationException`), appends the exception to `errors` when `errors != null`, logs safely without raw PHI or filesystem path disclosure, and returns `null` so a single missing, corrupt, or escaping path NEVER aborts batch list rendering.

### BR-3B-04: Appropriate Report Date, Subclass Persistence & Transactional Provider/Patient Routing (`HrmReportRoutingService`)
1. **Appropriate Report Date (`HRMReportParser.getAppropriateDateStringFromReport`):**
   - For `"Diagnostic Imaging Report"` or `"Cardio Respiratory Report"` (case-insensitive): inspect the report's accompanying subclass observations; when at least one observation carries a resolved observation date and formatted timestamp string, return that formatted observation timestamp string.
   - Otherwise (including Medical Records reports or imaging reports whose observations have no timestamp): fall back to `report.getFirstReportEventTime()`, returning formatted `"EEE MMM dd HH:mm:ss z yyyy"` in the calendar's timezone (or `""` if null).
2. **Internal Subclass Routing (`HrmReportRoutingService`):**
   - No-op when `report == null`.
   - For `"Diagnostic Imaging Report"` or `"Cardio Respiratory Report"`, iterates `report.getAccompanyingSubclassList()` and persists one `HRMDocumentSubClass` per entry via Batch 3a's fresh report-subclass repository, setting `active = true` ONLY on the first entry, `hrmDocumentId = reportId`, `sendingFacilityId = report.getSendingFacilityId()`, `subClass`, `subClassMnemonic`, `subClassDescription`, and `subClassDateTime` (when present).
3. **Transactional Provider Delivery (`HrmReportRoutingService`):**
   - Returns `false` when `report == null`.
   - Executes inside a Spring `TransactionTemplate` configured with explicit **`TransactionDefinition.ISOLATION_READ_COMMITTED`** (MariaDB 11.8 `innodb_snapshot_isolation=ON` safety): acquires pessimistic lock via `HRMDocumentDao.findForUpdate(reportId)`, throwing `IllegalArgumentException("HRM report does not exist")` if absent.
   - **Null / Length ≥ 2 Practitioner ID Guard:** reads `String practitionerNo = report.getDeliverToUserId()`. Only queries `ProviderDao.getProviderByPractitionerNo(practitionerNo.substring(1))` when `practitionerNo != null && practitionerNo.length() >= 2` (never throws `NullPointerException` or `StringIndexOutOfBoundsException`, and preserves full 8-digit CNO numbers after the 1-character prefix, e.g., `"N12345678"` → `"12345678"`).
   - **Queen's Resident Tagging (`queens_resident_tagging`) & `DemographicCust` Validation:** when property is active and `report.getHCN()` is non-blank, looks up `DemographicDao.searchDemographicByHIN(hcn)` once; if found, adds `demographic.getProvider()` (when non-null and not already matching direct recipient) plus non-blank `midwife`, `nurse`, and `resident` provider numbers from `DemographicCustDao.findAllByDemographicNumber(demographicNo)` ONLY after verifying each candidate provider number exists in `ProviderDao` (preventing dangling invalid provider numbers).
   - **Direct Delivery, Stale `"-1"` Cleanup & `mrpDemographicNo` Promotion:**
     - When one or more real target providers are matched, delete any stale unclaimed `"-1"` placeholder routing row for `reportId` via bulk `HRMDocumentToProviderDao.deleteByHrmDocumentIdAndProviderNo(reportId, "-1")`.
     - For each target provider:
       - If no `HRMDocumentToProvider` exists for `(reportId, providerNo)`, creates one with `signedOff = 0`, `viewed = 0`, `mrpDemographicNo = null`, and saves via `merge`.
       - If existing rows exist and any has `mrpDemographicNo != null`, clears `mrpDemographicNo = null` and saves via `merge` (converting automatic MRP routing into permanent direct delivery).
       - Applies active `IncomingLabRulesDao.findCurrentByProviderNo(providerNo)` rules containing `"HRM"` in `getForwardTypeStrings()`: for each `frwdProviderNo`, inserts a new `HRMDocumentToProvider` (`signedOff = 0`, `viewed = 0`, `mrpDemographicNo = null`) via `persist` if absent, or clears `mrpDemographicNo = null` via `merge` if present.
   - Returns `true` iff at least one recipient provider was matched.
4. **Demographic Matching Guard (Non-Empty DOB):**
   - Internal demographic matching honors `omd_hrm_demo_matching_criteria`:
     - Skips lookup whenever `report.getHCN()` is null or blank, OR whenever `report.getDateOfBirthAsString()` is null or blank (preventing partial/missing DOBs from cross-matching patients with blank DOBs).
     - When active (4-way): matches `HIN` + case-insensitive `gender` + `dateOfBirthAsString` + `legalLastName`.
     - When inactive (2-way): matches `HIN` + case-insensitive `dateOfBirthAsString`.

### BR-3B-05: `HRMUtil` Access Enforcement, Lazy DAOs & `#6928` (`BUG-D10-05`, `W3B-D10-07`) Spec-Authorized Fixes
1. **Lazy Per-Method Bean Resolution:**
   - Zero `SpringUtils.getBean(...)` calls in `<clinit>`. All Spring beans (`HRMDocumentDao`, `HRMDocumentToDemographicDao`, fresh Batch 3a subclass & facility-rule repositories, `HRMCategoryDao`, `NioFileManager`, `SecurityInfoManager`) MUST be obtained lazily inside methods.
2. **Region, Privilege & Per-Patient Lockout Enforcement (`listHRMDocuments`):**
   - If `!CarlosProperties.getInstance().isOntarioBillingRegion()`, return an empty `ArrayList`.
   - If `!securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", SecurityInfoManager.READ, null)`, log `"UNAUTHORIZED"` via `LogAction.addLog` and return an empty `ArrayList`.
   - Parse `patient = HRMReportAccess.number(demographicNo)`; if `patient != null && patient > 0 && !HRMReportAccess.mayReadPatient(securityInfoManager, loggedInInfo, patient)`, audit `LogConst.NORIGHT` / `LogConst.CON_HRM` and return an empty `ArrayList`.
   - Filter every candidate document using `HRMReportAccess.listFilter(securityInfoManager, loggedInInfo, true)` and enforce strict `HrmVersionService.patientIds(matches).contains(patient)` membership before parsing its XML file.
   - Load each `HRMDocument` via `HRMDocumentDao.find(id)` (or `findById(id)` if needed).
   - When `filterDuplicates == true`, group versions by `HrmVersionService.ReportGroup`, select the newest version using the **transitive version-recency comparator** (BR-3B-06 §5), ensure `"duplicateLabIds"` excludes the winning report's own ID, and populate `"duplicateLabIds"` and `"versions"` via `HrmVersionService.format(...)`.
3. **Spec-Authorized Fix (`#6928` `BUG-D10-05`) — Deleted `HRMCategory` Null Safety:**
   - When `hrmDocument.getHrmCategoryId() != null`, look up `HRMCategory category = hrmCategoryDao.find(hrmDocument.getHrmCategoryId())`. If `category == null` or `category.getCategoryName() == null`, set category display name to `""` instead of throwing `NullPointerException`.
4. **Spec-Authorized Fix (`#6928` `W3B-D10-07`) — Active Subclass Priority & Delimiter-Less Medical Records Subclass:**
   - In BOTH `listHRMDocuments` and `getHRMDocumentById`:
     - For `"Diagnostic Imaging Report"` or `"Cardio Respiratory Report"` (case-insensitive):
       - Inspect stored `HRMDocumentSubClass` rows; select the row with `isActive() == true` first (tie-breaking deterministically by lowest `id`), falling back to the lowest-`id` row only if no row is marked active.
       - Look up the facility subclass description via Batch 3a's fresh SQL table `HRMSubClass` rule repository. If blank/absent and the report carries accompanying observations, fall back to `hrmReport.getFirstAccompanyingSubClass()`.
     - For all other report classes (e.g., `"Medical Records Report"`, `"Consultant Report"`, `"Other Letter"`, `"Diagnostic Test Report"`):
       - If `hrmReport.getFirstReportSubClass()` is non-null and non-blank:
         - If it contains `^`, split on `\^` and use part `[1]` when non-blank (else trimmed part `[0]`).
         - If it does NOT contain `^` (delimiter-less), use the trimmed `firstReportSubClass` string directly as the display subclass (never silently dropping it to `""`).
5. **Display Name & Sorting:**
   - Display name precedence: non-empty `description` → non-empty display subclass → `reportType`. If `"C".equalsIgnoreCase(reportStatus)`, prepend `"(Cancelled) "`.
   - `sortBy` supports `"report_name"` (by `"report_type"`), `"report_date"` (primary `"report_date"`, secondary `"time_received"`), `"time_received"` (primary `"time_received"`, secondary `"report_date"`), `"category"` (by `"category"`), all null-safe; reverse when `!sortAsc`.
6. **`getHRMDocumentById` & `renderHRM`:**
   - Both require `_hrm` `"r"` privilege (throwing `SecurityException("missing required sec object (_hrm)")`) and `HRMReportAccess.requireReport(...)`.
   - `getHRMDocumentById` returns `null` if `hrmDocument == null` or `HRMReportParser.parseReport(...) == null`; otherwise computes `displayName` using the active-subclass & delimiter-less rules above and sets it on the returned `HRMDocument`.
   - `renderHRM` renders PDF bytes via `HRMPDFCreator`, saves a temp file via `NioFileManager.saveTempFile(...)`, and wraps `IOException | PDFGenerationException` in `PDFGenerationException("Error Details: HRM [" + displayName + "] could not be converted into a PDF", e)` (falling back to `"Unavailable report"` if `hrmDocument == null`).

### BR-3B-06: `HRMResultsData` Inbox Results, `accessionNumber = null`, Complete Field Mapping & `#7307` P1 / `#6928` (`W2B-D10-07`) Fixes
1. **Provider & Status Normalization:**
   - `providerNo == null || providerNo.isEmpty()` → `"%"` (`ANY_PROVIDER`); `"0"` → `"-1"` (unassigned).
   - `status`: `null` or `"N"` → `viewed = 2, signedOff = 0`; `"A"` or `"F"` → `viewed = 2, signedOff = 1`; `""` → `viewed = 2, signedOff = 2`.
   - When `demographicNumber == null`, builds `PatientSearch.from(firstName, lastName, hin)`; if non-null, calls `demographicManager.checkPrivilege(loggedInInfo, SecurityInfoManager.READ)`.
2. **Pre-Load Access Filtering & Document Deduplication:**
   - Pre-loads `Predicate<Collection<HRMDocumentToDemographic>> listable = HRMReportAccess.listFilter(securityInfoManager, loggedInInfo, false)` ONCE before iterating provider routes.
   - Deduplicates routing rows by `hrmDocumentId` BEFORE loading links/reports so multiple provider routes for one document never emit duplicate rows or self-versions.
   - Evaluates `listable.test(links)` BEFORE calling `demographicManager.getDemographic(...)` or parsing XML, so locked-out patients are silently omitted without throwing or failing the inbox page.
   - Tolerates `demographic.getHin() == null` cleanly (never throws NPE on null HIN; satisfies `gap-records-hrm-inbox-null-hin`).
   - Any workflow marking a provider routing row `viewed = 1` MUST do so **ONLY AFTER** `parseReport(...)` returns a non-null `HRMReport` (never before XML parsing succeeds).
3. **Complete `LabResultData` Mapping & CRITICAL `accessionNumber = null` Invariant:**
   - **`row.accessionNumber` MUST remain `null`!** Do NOT populate `row.accessionNumber` with `report.getSendingFacilityReportNo()`. Downstream inbox deduplicators (`DmsInboxManage2Action.preserveSelectedReports`, `InboxManagerImpl`, `LabsDocsSummary`) collapse non-HL7 rows by `(labType, accessionNumber)` without patient or facility keys, so populating `accessionNumber` would silently drop distinct patients' or cross-facility HRM reports sharing sequential facility numbers.
   - Populate all remaining `LabResultData` fields accurately:
     - `labType = LabResultData.HRM`
     - `discipline = "HRM"`
     - `segmentID = String.valueOf(doc.getId())`
     - `dateTime`: formatted `doc.getTimeReceived()` timestamp (and `dateObj` set appropriately for sorting)
     - `reportStatus` and `resultStatus`: normalized HRM status (e.g., `"S"`, `"P"`, `"C"`, `"D"`)
     - **`finalRes = "S".equalsIgnoreCase(status)`** (`true` ONLY for signed/final `"S"`; strictly `false` for `"P"`, `"C"`, `"D"`, or blank)
     - **`cancelledReport = "C".equalsIgnoreCase(status)`** (`#7307` P1 — so cancelled HRM reports NEVER display as `Final` in `/inbox/mine` or Inbox Hub!)
     - `acknowledgedStatus`: derived from provider routing `signedOff` (`"A"` when signed off, `"N"` otherwise)
     - `patientName`, `sex`, `healthNumber` (null-safe; remains `null` when linked demographic has null HIN), `requestingClient` / `priority` / `description` / `label`
     - `duplicateLabIds`: comma-joined older version IDs strictly excluding the row's own `segmentID` (never self-referencing).
4. **Spec-Authorized Behavioral Fix (`#6928` `W2B-D10-07`) — `ANY_PROVIDER` Paging Integrity:**
   - Relies on Batch 3a's deterministic `ORDER BY` and canonical one-row-per-document `ANY_PROVIDER` query in `HRMDocumentToProviderDao.findForInbox`, plus document-ID deduplication in `HrmInboxResultsService`, so paged `ANY_PROVIDER` queries produce zero cross-page duplicates and do not return truncated empty slices while matching documents remain.
5. **Cross-Patient Isolation & Transitive Version-Recency Ordering:**
   - Groups versions strictly via `HrmVersionService.ReportGroup.forLinks(hrmReport, links, id)` (isolating unfiled reports and different patients into separate groups).
   - Selects the newest report within each version group using a **strictly transitive** comparison order (safe for `List.sort` / `TimSort` without `IllegalArgumentException: Comparison method violates its general contract!`):
     1. Parse the 6th caret-delimited field (index 5) of `messageUniqueId` (when non-null and having > 5 caret-separated parts) as a `Long` timestamp (`OptionalLong`); compare parsed numeric timestamps consistently (e.g., present timestamp vs absent timestamp ordered deterministically, or higher numeric timestamp wins when both present).
     2. Non-cancelled over cancelled (`!"C".equalsIgnoreCase(status)` beats `"C".equalsIgnoreCase(status)`).
     3. Higher `hrmDocumentId` wins (null-safe).
   - `populateHrmResultWithDemographicFromReport(loggedInInfo, resultData)` parses the report by `Integer.parseInt(resultData.segmentID)` and updates `resultData.patientName` to `report.getLegalName()` when non-null and non-blank after removing commas.

---

## Security & Privacy

1. **XXE & DTD Hardening:** `HRMReportParser.unmarshal` / `HrmXmlMessageParser` MUST always disable `DOCTYPE`, external general/parameter entities, external DTDs, and XInclude (satisfying SpotBugs `XXE_SAXPARSER`/`XXE_XMLREADER`), and allowlist only bundled classpath XSD import `ontariomd_hrm_dt.xsd`. Raising JDK 25 structural/entity limits (`#6494`) applies ONLY to predefined XML character entities and document structure while `disallow-doctype-decl = true` remains unconditionally enforced.
2. **Path Traversal, Symlink & Resource Bounds Defense:** `HrmXmlMessageParser` MUST validate `DOCUMENT_DIR` containment via `PathValidationUtils.validateExistingPath` on every code path (including relocated OSCAR 19 filename fallback), enforce a maximum XML byte-size cap to prevent OOM, and reject `..` traversal and escaping symlinks; any `SecurityException` (`FileValidationException`) MUST be caught, logged safely without leaking paths or PHI, recorded in `errors` if provided, and return `null`.
3. **Patient-Level Access Control:**
   - `HRMUtil.listHRMDocuments`, `getHRMDocumentById`, and `renderHRM` MUST enforce `_hrm` read privilege AND `HRMReportAccess` patient-level lockout checks (plus strict `HrmVersionService.patientIds` membership) BEFORE reading report files or exposing report metadata.
   - `HRMResultsData.populateHRMdocumentsResultsData` MUST enforce `HRMReportAccess.listFilter(..., false)` BEFORE calling `demographicManager.getDemographic(...)` or `HRMReportParser.parseReport(...)`.
4. **No PHI in Logs:** Never log patient names, health card numbers, DOBs, report narrative text, or raw filesystem paths; use `LogSafe.exceptionTrace(e)` for exception logging.

---

## Acceptance Criteria

1. **Compilation & Modularity:**
   - All 4 Tier B facades and their decomposed fresh CARLOS MVC `@Service` / domain-noun collaborators compile cleanly on Java 25 with CARLOS `GPL-2.0-or-later` headers, zero Checkstyle/SpotBugs/PMD/Sonar warnings, and zero references to legacy Tier C class names.
   - `HRMUtil` performs zero `SpringUtils.getBean(...)` calls during `<clinit>`.
2. **Characterization & Spec-Authorized Fix Verification:**
   - `Batch3bCharacterizationTest` passes 100%, including:
     - OntarioMD 1.1.2 XSD validation of valid text/binary HRM XML and strict rejection of `DOCTYPE`/XXE XML.
     - `#6494`: Unmarshalling a schema-valid HRM XML containing **>100,000 `&amp;` predefined entity references** in `<cdsd:TextContent>` succeeds cleanly on JDK 25 while `DOCTYPE` is rejected.
     - `#6928` `BUG-D10-05`: `HRMReport` handles omitted `<HealthCard>`, omitted `<Address>`, `<Address><Formatted>`, `<Structured>` without `<PostalZipCode>`, empty `<ReportsReceived>`, empty `<OBRContent>`, partial DOB (`FIELD_UNDEFINED`), structured `<PhoneNumber>`, comma-safe recipient name, and deleted `HRMCategory` in `HRMUtil.listHRMDocuments` without throwing NPE or `IndexOutOfBoundsException`.
     - `#6928` `W3B-D10-07`: `HRMUtil` prefers the clinician-selected `isActive == true` subclass over the lowest-ID fallback and preserves delimiter-less Medical Records subclasses.
     - `#6928` 8-digit CNO: `HRMReport.getDeliverToUserId()` preserves 9-char IDs (`N12345678`), and `HrmReportRoutingService` strips only the 1-char prefix (`12345678`) while guarding null / length < 2, using `ISOLATION_READ_COMMITTED`, validating `DemographicCust` providers, deleting stale `"-1"` placeholders, and skipping empty DOBs.
     - `#7307` P1 & Inbox safety: `HRMResultsData.populateHRMdocumentsResultsData()` sets `cancelledReport = true` when status is `"C"`, `finalRes = "S".equalsIgnoreCase(status)`, `discipline = "HRM"`, **`accessionNumber = null`**, non-self-referencing `duplicateLabIds`, transitive version ordering, null-HIN safety, and `HRMReportAccess.listFilter(..., false)` pre-filtering.
     - `HrmXmlMessageParser` handles OSCAR 19 basename-only and relocated/leading-slash `reportFile` inside `DOCUMENT_DIR`, falls back to `ISO-8859-1` on non-UTF-8 files, enforces size bounds, and rejects path traversal (`../`) and symlink escapes by returning `null` and recording `SecurityException` in `errors`.
3. **End-to-End & Regression Gates:**
   - `JaxbUnmarshalCompatibilityUnitTest`, `CdsExportHospitalReport*UnitTest`, `ConsultationManagerUnitTest`, and Playwright gates (`provider-linking-rules`, `inbox-hrm-file-forward`, `gap-records-hrm-inbox-null-hin`, `hrm-version-history`) pass.
