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

Batch 3b replaces the four Hospital Report Manager (HRM) domain parser, listing, routing, and inbox-result components while preserving all Tier B external facade contracts and decomposing all internal logic into fresh, focused CARLOS MVC `@Service` / domain-noun classes and Java 25 `record`s.

### Target Tier B Facades (4)

1. `io.github.carlos_emr.carlos.hospitalReportManager.HRMReport`
2. `io.github.carlos_emr.carlos.hospitalReportManager.HRMReportParser`
3. `io.github.carlos_emr.carlos.hospitalReportManager.HRMUtil`
4. `io.github.carlos_emr.carlos.lab.ca.on.HRMResultsData`

### Mandatory CARLOS MVC + Java 25 Decomposition

Per `docs/architecture/layer-names.md` and `docs/architecture/library-conventions.md`, each Tier B class MUST remain a thin, cleanly structured facade delegating internal workflows to focused, testable collaborators using Java-style acronym casing (`Hrm*`, never `*Helper`/`*Utils`/`*Obj`/`*Bean`/`*Handler`):
- **XML Unmarshalling & Validation** (e.g., `HrmXmlMessageParser` or `HrmReportXmlReader`): owns cached `JAXBContext`, OntarioMD 1.1.2 `Schema`, XXE-hardened & `#6494` JDK 25 limit-configured `SAXSource`, and `DOCUMENT_DIR`-contained file loading.
- **Report Field Extraction & Date Formatting** (e.g., `HrmReportDateFormatter`, `HrmObservationSummary` record): null-safe extraction over `OmdCds`, `Demographics`, `ReportsReceived`, and `TransactionInformation`.
- **Patient & Provider Routing** (e.g., `HrmReportRoutingService`): transactional `findForUpdate` provider delivery, 8-digit CNO / CPSO practitioner lookup, `queens_resident_tagging`, `IncomingLabRules` `"HRM"` forwarding, clearing `mrpDemographicNo`, 4-way/2-way demographic matching, and subclass persistence via Batch 3a's fresh Tier C subclass repository.
- **Chart Listing & Display-Name Resolution** (e.g., `HrmDisplayNameResolver`, `HrmPatientReportListingService`): privilege & per-patient access checks, version grouping (`HrmVersionService.ReportGroup`), active-subclass preference, delimiter-less subclass handling, deleted-category null safety, and PDF rendering delegation.
- **Inbox Result Assembly** (e.g., `HrmInboxResultsService`): provider/status normalization, `HRMReportAccess.listFilter(..., false)` pre-filtering before demographic loading, `cancelledReport` status flagging (`#7307` P1), `seenDocumentIds` deduplication, cross-patient `ReportGroup.forLinks` isolation, and version recency comparison (`isNewer`).
- **Facade-to-Collaborator Wiring for Testability:** Because callers invoke `HRMUtil` and `HRMReportParser` via static facade methods and `HRMResultsData` via its public no-arg constructor, these Tier B facades MUST resolve Spring-managed Tier B DAOs/Managers (`HRMDocumentDao`, `HRMDocumentToDemographicDao`, `HRMDocumentToProviderDao`, `HRMCategoryDao`, `ProviderDao`, `IncomingLabRulesDao`, `DemographicDao`, `DemographicCustDao`, `DemographicManager`, `SecurityInfoManager`, `NioFileManager`, `PlatformTransactionManager`) and Batch 3a's fresh subclass/mapping DAOs lazily via `SpringUtils.getBean(...)` and construct/delegate to their internal decomposed collaborators directly (rather than looking up internal `@Service` facades via `SpringUtils.getBean(...)`). Furthermore, `HRMUtil` MUST resolve subclass/mapping DAOs lazily only when needed (e.g., inside the Diagnostic Imaging / Cardio Respiratory branch or `listMappings()`), never on Medical Records reports.

---

## External Contracts

### 1. `io.github.carlos_emr.carlos.hospitalReportManager.HRMReport`

- **Constructors:**
  - `public HRMReport(OmdCds hrmReport)`
  - `public HRMReport(OmdCds root, String hrmReportFileLocation, String fileData)`
- **Document & File Accessors:**
  - `public OmdCds getDocumentRoot()`
  - `public String getFileData()`
  - `public String getFileLocation()`
  - `public void setFileLocation(String fileLocation)`
  - `public Integer getHrmDocumentId()`
  - `public void setHrmDocumentId(Integer hrmDocumentId)`
  - `public Integer getHrmParentDocumentId()`
  - `public void setHrmParentDocumentId(Integer hrmParentDocumentId)`
- **Demographic Accessors:**
  - `public String getLegalName()` (`"<last>, <first>"`)
  - `public String getLegalLastName()`
  - `public String getLegalFirstName()`
  - `public List<Integer> getDateOfBirth()` (`[year, month, day]`)
  - `public String getDateOfBirthAsString()` (`YYYY-MM-DD`, zero-padded month and day)
  - `public String getHCN()`
  - `public String getHCNVersion()`
  - `public Calendar getHCNExpiryDate()`
  - `public String getHCNProvinceCode()`
  - `public String getGender()`
  - `public String getUniqueVendorIdSequence()`
  - `public String getAddressLine1()`
  - `public String getAddressLine2()`
  - `public String getAddressCity()`
  - `public String getCountrySubDivisionCode()`
  - `public String getPostalCode()`
  - `public String getZipCode()`
  - `public String getPhoneNumber()`
  - `public String getEnrollmentStatus()`
  - `public String getPersonStatus()`
- **Report Content & Observation Accessors:**
  - `public boolean isBinary()`
  - `public String getFileExtension()`
  - `public String getFirstReportTextContent()`
  - `public byte[] getBinaryContent()`
  - `public String getFirstReportClass()`
  - `public String getFirstReportSubClass()`
  - `public Calendar getFirstReportEventTime()`
  - `public String getMediaType()`
  - `public List<String> getFirstReportAuthorPhysician()`
  - `public String getSendingAuthor()`
  - `public String getSendingFacilityId()`
  - `public String getSendingFacilityReportNo()`
  - `public String getResultStatus()`
  - `public List<List<Object>> getAccompanyingSubclassList()`
  - `public String getFirstAccompanyingSubClassDateTime()`
  - `public String getFirstAccompanyingSubClass()`
- **Transaction Information Accessors:**
  - `public String getMessageUniqueId()`
  - `public String getDeliverToUserId()`
  - `public String getDeliverToUserIdFirstName()`
  - `public String getDeliverToUserIdLastName()`
  - `public String getDeliveryToUserIdFormattedName()`
- **Package-Private Helper:**
  - `XMLGregorianCalendar dateFP(DateFullOrPartial dfp)` (selects first non-null of `dateTime`, `fullDate`, `yearMonth`, `yearOnly`, else `null`).

### 2. `io.github.carlos_emr.carlos.hospitalReportManager.HRMReportParser`

- **Private Constructor** (non-instantiable static facade).
- **Public Static Methods:**
  - `public static OmdCds unmarshal(InputStream input) throws IOException, SAXException, ParserConfigurationException, JAXBException`
  - `public static void requireMessageModel() throws IOException`
  - `public static HRMReport parseReport(LoggedInInfo loggedInInfo, Integer hrmDocumentId)`
  - `public static HRMReport parseReport(LoggedInInfo loggedInInfo, String hrmReportFileLocation)`
  - `public static HRMReport parseReport(LoggedInInfo loggedInInfo, String hrmReportFileLocation, List<Throwable> errors)`
  - `public static void routeReportToSubClass(HRMReport report, Integer reportId)`
  - `public static String getAppropriateDateStringFromReport(HRMReport report)`
  - `public static Date getAppropriateDateFromReport(HRMReport report)`
  - `public static boolean routeReportToProvider(HRMReport report, Integer reportId)`
  - `public static void routeReportToProvider(HRMDocument originalDocument, HRMReport newReport)`
  - `public static void routeReportToProvider(Integer reportId, String providerNo)`
  - `public static void routeReportToDemographic(Integer reportId, Integer demographicNo)`

### 3. `io.github.carlos_emr.carlos.hospitalReportManager.HRMUtil`

- **Constants:**
  - `public static final String DATE = "time_received";`
  - `public static final String TYPE = " report_type";` *(preserve exact leading space for external callers)*
- **Constructor:**
  - `public HRMUtil()`
- **Public Static Methods:**
  - `public static ArrayList<HashMap<String, ? extends Object>> listHRMDocuments(LoggedInInfo loggedInInfo, String sortBy, boolean sortAsc, String demographicNo, boolean filterDuplicates)`
  - `public static ArrayList<HashMap<String, ? extends Object>> listMappings()`
  - `public static HRMDocument getHRMDocumentById(LoggedInInfo loggedInInfo, Integer hrmId)`
  - `public static Path renderHRM(LoggedInInfo loggedInInfo, Integer hrmId) throws PDFGenerationException`
- **Class-Loading Invariant (CRITICAL):**
  - `HRMUtil` MUST perform **ZERO `SpringUtils.getBean(...)` calls during static initialization (`<clinit>`)**. Every DAO, service, `NioFileManager`, and `SecurityInfoManager` MUST be resolved lazily per method call so unit tests loading `HRMUtil.class` (such as `Mockito.mockStatic(HRMUtil.class)`) succeed without a Spring context.
- **Map Key Contracts:**
  - `listHRMDocuments` returns maps containing keys: `"id"` (`Integer`), `"time_received"` (`String`, `""` if null), `"report_type"` (`String`), `"report_status"` (`String`), `"report_date"` (`String`, `""` if null), `"category"` (`String`, `""` if null/unmapped), `"description"` (`String`), `"class_subclass"` (`String`), `"name"` (`String`), and when `filterDuplicates == true`: `"duplicateLabIds"` (comma-joined older version IDs, `""` if none) and `"versions"` (`List<HrmVersionService.Version>`).
  - `listMappings` returns maps containing keys: `"id"` (`sendingFacilityId`), `"sub_class"` (`subClassName`), `"class"` (`className`), `"category"` (`HRMCategory`), `"mnemonic"` (`""` if null), `"description"` (`""` if null), `"mappingId"` (`Integer` PK from table `HRMSubClass`).

### 4. `io.github.carlos_emr.carlos.lab.ca.on.HRMResultsData`

- **Constructor:**
  - `public HRMResultsData()`
- **Public Instance Methods:**
  - `public Collection<LabResultData> populateHRMdocumentsResultsData(LoggedInInfo loggedInInfo, String providerNo, String status, Date newestDate, Date oldestDate, boolean isPaged, Integer page, Integer pageSize)`
  - `public Collection<LabResultData> populateHRMdocumentsResultsData(LoggedInInfo loggedInInfo, String providerNo, String firstName, String lastName, String hin, String demographicNumber, String status, Date newestDate, Date oldestDate, boolean isPaged, Integer page, Integer pageSize)`
  - `public Collection<LabResultData> populateHRMdocumentsResultsData(LoggedInInfo loggedInInfo, String providerNo, String firstName, String lastName, String hin, String demographicNumber, String status, Date newestDate, Date oldestDate, boolean isPaged, Integer page, Integer pageSize, Date signedOffSince)`
- **Public Static Methods:**
  - `public static LabResultData populateHrmResultWithDemographicFromReport(LoggedInInfo loggedInInfo, LabResultData resultData)`
  - `public static String getMessageDate(String messageUniqueId)`
  - `public static boolean isNewer(HRMReport currentEntry, HRMReport previousEntry)`

---

## Behavioral Requirements

### BR-3B-01: `HRMReport` Extraction & `#6928` (`BUG-D10-05`) Spec-Authorized Fixes
1. **Null-Safe Optional `<HealthCard>` (`#6928` `BUG-D10-05`):**
   - Per OntarioMD XSD v1.1.2, `<HealthCard>` is optional (`minOccurs="0"`), and `<Version>` and `<Expirydate>` inside `healthCard` are optional (`minOccurs="0"`).
   - When `demographics.getHealthCard()` is `null`:
     - `getHCN()` MUST return `""` (never throw `NullPointerException`).
     - `getHCNVersion()` MUST return `""` (never throw `NullPointerException`).
     - `getHCNProvinceCode()` MUST return `""` (never throw `NullPointerException`).
     - `getHCNExpiryDate()` MUST return `null` (never throw `NullPointerException`).
   - When `demographics.getHealthCard()` is present:
     - `getHCN()` returns `number` (or `""` if null).
     - `getHCNVersion()` returns `version` (or `""` if null).
     - `getHCNProvinceCode()` returns `provinceCode` (or `""` if null).
     - `getHCNExpiryDate()` returns `expirydate == null ? null : expirydate.toGregorianCalendar()`.
2. **Null-Safe Optional `<Address>` & `<Formatted>` vs `<Structured>` Choice (`#6928` `BUG-D10-05`):**
   - Per `ontariomd_hrm_dt.xsd`, `<Address>` is `minOccurs="0"` and is an `xs:choice` of `<Formatted>` or `<Structured>`; within `<Structured>`, `(City, CountrySubdivisionCode, PostalZipCode)` is optional (`minOccurs="0"`).
   - When `demographics.getAddress()` is `null` or empty: all six address accessors (`getAddressLine1`, `getAddressLine2`, `getAddressCity`, `getCountrySubDivisionCode`, `getPostalCode`, `getZipCode`) return `""`.
   - When the first `<Address>` uses `<Formatted>` (`getStructured() == null`):
     - `getAddressLine1()` returns the `<Formatted>` text (or `""` if null) rather than throwing `NullPointerException`.
     - `getAddressLine2()`, `getAddressCity()`, `getCountrySubDivisionCode()`, `getPostalCode()`, and `getZipCode()` return `""`.
   - When the first `<Address>` uses `<Structured>`:
     - `getAddressLine1()`, `getAddressLine2()`, `getAddressCity()`, `getCountrySubDivisionCode()` return the corresponding structured field (or `""` when null).
     - `getPostalCode()` and `getZipCode()` guard `getPostalZipCode() != null` before reading `getPostalCode()`/`getZipCode()`, returning `""` when absent.
3. **Null-Safe `ReportsReceived` & `OBRContent` Guards (`#6928` `BUG-D10-05`):**
   - Fix inverted boolean condition in `getAccompanyingSubclassList()`: require `reportsReceived != null && !reportsReceived.isEmpty()` (NOT `||`) and guard `getOBRContent() != null`.
   - Each entry in `getAccompanyingSubclassList()` contains `[accompanyingSubClass, accompanyingMnemonic, accompanyingDescription]` (3 elements); when `observationDateTime != null`, appends `[Date, formattedDate]` (indices 3 and 4, formatted using `"EEE MMM dd HH:mm:ss z yyyy"` in the observation calendar's time zone).
   - `getFirstAccompanyingSubClassDateTime()` and `getFirstAccompanyingSubClass()` MUST guard `!getOBRContent().isEmpty()` before calling `.get(0)` (returning `""` and `null` respectively when `OBRContent` is empty or lacks `ObservationDateTime`).
   - `getFirstReportAuthorPhysician()` MUST guard `reportsReceived != null && !reportsReceived.isEmpty()` before indexing `.get(0)`. For 7-part caret-delimited `lastName` (`parts.length == 7`), return `[parts[0], parts[1], parts[2], parts[3], parts[6]]`; otherwise append all `^`-split parts of `lastName` followed by all `^`-split parts of `firstName`.
   - `getBinaryContent()` MUST guard `reportsReceived != null && !reportsReceived.isEmpty() && getContent() != null`.
   - `getFirstReportTextContent()` returns `java.util.Base64.getEncoder().encodeToString(binary)` (using JDK 25 `java.util.Base64`, not Commons Codec) when `isBinary()` and `binary != null`, else `TextContent` (or `null`).
4. **8-Digit CNO Practitioner ID Support (`#6928`):**
   - Per OntarioMD XSD v1.1.2, `DeliverToUserID` has `maxLength = 9` (1-character regulatory prefix such as `C`/`D`/`N` + up to 8 digits, e.g., 8-digit CNO `N12345678` or 6-digit CPSO `D123456`). `getDeliverToUserId()` MUST return the complete value without truncation.
5. **Date of Birth & Gender / Phone / PersonStatus Safety:**
   - `getDateOfBirth()` returns `[year, month, day]` from `dateFP(demographics.getDateOfBirth())`; `getDateOfBirthAsString()` formats `"%d-%02d-%02d"`.
   - `getPhoneNumber()` guards `phoneNumber` list and nested `content` list non-empty before accessing index 0, returning `""` if absent.
   - `getGender()`, `getPersonStatus()`, `getFirstReportClass()`, `getMediaType()` guard null enum values safely, returning `""` when absent.

### BR-3B-02: `HRMReportParser` Secure XSD 1.1.2 Unmarshalling & `#6494` JDK 25 XML Limits
1. **OntarioMD HRM 1.1.2 Schema Validation:**
   - `unmarshal(InputStream)` validates every XML payload against bundled `/xsd/hrm/1.1.2/ontariomd_hrm.xsd` with allowlisted classpath import `ontariomd_hrm_dt.xsd` via `XmlUtils.createSecureSchemaFactory(XMLConstants.W3C_XML_SCHEMA_NS_URI)` and `XmlUtils.createClasspathSchemaResolver(...)`.
   - `JAXBContext` (for `OmdCds.class`) and compiled `Schema` are lazily built once and cached in thread-safe references; a build failure is not cached so subsequent calls retry. A fresh `Unmarshaller` is created per invocation.
   - `unmarshal(InputStream)` MUST NOT close the caller's `InputStream`.
   - `requireMessageModel()` initializes both `JAXBContext` and `Schema`, wrapping `JAXBException | SAXException` in `IOException("HRM message model unavailable", e)`.
2. **XXE Prevention + `#6494` JDK 25 Entity/Structure Limit Compatibility:**
   - The SAX parser MUST enforce `http://apache.org/xml/features/disallow-doctype-decl = true`, `external-general-entities = false`, `external-parameter-entities = false`, `load-external-dtd = false`, `XIncludeAware = false`, and `namespaceAware = true` — strictly refusing all `DOCTYPE` and XXE payloads.
   - Because `DOCTYPE` is disallowed (eliminating DTD-defined entity expansion bombs), `unmarshal(InputStream)` MUST configure JDK 25 JAXP structural/entity limits on the `XMLReader` (`http://www.oracle.com/xml/jaxp/properties/entityExpansionLimit`, `totalEntitySizeLimit`, `maxGeneralEntitySizeLimit`, `elementAttributeLimit`, `maxElementDepth`) so schema-valid clinical reports containing **>100,000 predefined XML entity references (`&amp;`, `&lt;`, `&gt;`, `&quot;`, `&apos;`)**, >200 attributes on an element, or >100 nested elements unmarshal cleanly under JDK 25 without throwing `JAXP00010003` / `JAXP00010001` / `JAXP00010004`.

### BR-3B-03: `HRMReportParser` `DOCUMENT_DIR` Containment & OSCAR 19 Basename Compatibility
- `parseReport(LoggedInInfo, Integer hrmDocumentId)` loads `HRMDocument` via `HRMDocumentDao.find(hrmDocumentId)` and delegates to `parseReport(loggedInInfo, doc.getReportFile())`, returning `null` if the document is not found.
- `parseReport(LoggedInInfo, String hrmReportFileLocation, List<Throwable> errors)`:
  - Returns `null` immediately when `hrmReportFileLocation == null`.
  - Resolves configured `DOCUMENT_DIR` via `PathValidationUtils.resolveConfiguredDirectory(place, "DOCUMENT_DIR")`.
  - **OSCAR 19 Basename-Rewritten Compatibility (`withinDocumentDir` check):**
    - First resolves `new File(hrmReportFileLocation)` via `PathValidationUtils.resolveTrustedPath(...)`.
    - ONLY if that path exists AND passes `PathValidationUtils.validateExistingPath(candidate, documentDir)` is it accepted directly (`withinDocumentDir = true`).
    - Otherwise, resolves `new File(documentDir, hrmReportFileLocation)` and enforces containment via `PathValidationUtils.validateExistingPath(candidate, documentDir)`. This supports both absolute paths inside `DOCUMENT_DIR` and OSCAR 19 migrated basename-only `reportFile` values while blocking path traversal (`../`, symlinks escaping `DOCUMENT_DIR`, or arbitrary host paths).
  - Reads UTF-8 text via `Files.readString(path, StandardCharsets.UTF_8)` and unmarshals via `unmarshal(InputStream)`.
  - Catches `FileNotFoundException`, `SAXException`, `ParserConfigurationException`, `JAXBException`, `IOException`, AND `SecurityException` (including `FileValidationException`), appends the exception to `errors` when `errors != null`, logs without raw PHI/path disclosure, and returns `null` so a single missing, corrupt, or escaping path NEVER aborts batch list rendering.

### BR-3B-04: `HRMReportParser` Date Selection, Subclass Routing & Transactional Provider Delivery
1. **Appropriate Report Date (`hasDatedObservation`):**
   - For `"Diagnostic Imaging Report"` or `"Cardio Respiratory Report"` (case-insensitive): check that `report.getAccompanyingSubclassList()` is non-empty AND `observations.get(0).size() > 4` (confirming both `Date` at index 3 and formatted `String` at index 4 are present). If true, return index 4 (`getAppropriateDateStringFromReport`) / index 3 (`getAppropriateDateFromReport`).
   - Otherwise (including Medical Records reports or imaging reports without a dated observation): fall back to `report.getFirstReportEventTime()`, returning formatted `"EEE MMM dd HH:mm:ss z yyyy"` in the calendar's timezone (or `""` if null) / `calendar.getTime()` (or `null` if null).
2. **Subclass Routing (`routeReportToSubClass`):**
   - No-op when `report == null`.
   - For `"Diagnostic Imaging Report"` or `"Cardio Respiratory Report"`, iterates `report.getAccompanyingSubclassList()` and persists one `HRMDocumentSubClass` per entry via Batch 3a's fresh document-subclass repository, setting `active = true` ONLY on the first entry, `hrmDocumentId = reportId`, `sendingFacilityId = report.getSendingFacilityId()`, `subClass` (index 0), `subClassMnemonic` (index 1), `subClassDescription` (index 2), and `subClassDateTime` (`size > 3 ? (Date) entry.get(3) : null`).
3. **Transactional Provider Delivery (`routeReportToProvider(HRMReport, Integer)`):**
   - Returns `false` when `report == null`.
   - Executes inside a Spring `TransactionTemplate` (`PlatformTransactionManager`): acquires pessimistic lock via `HRMDocumentDao.findForUpdate(reportId)`, throwing `IllegalArgumentException("HRM report does not exist")` if absent.
   - **Null / Length ≥ 2 Practitioner ID Guard:** reads `String practitionerNo = report.getDeliverToUserId()`. Only queries `ProviderDao.getProviderByPractitionerNo(practitionerNo.substring(1))` when `practitionerNo != null && practitionerNo.length() >= 2` (never throws `NullPointerException` or `StringIndexOutOfBoundsException`, and preserves full 8-digit CNO numbers after the 1-character prefix, e.g., `"N12345678"` → `"12345678"`).
   - **Queen's Resident Tagging (`queens_resident_tagging`):** when property is active and `report.getHCN()` is non-blank, looks up `DemographicDao.searchDemographicByHIN(hcn)` once; if found, adds `demographic.getProvider()` (when non-null and not already matching direct recipient) plus non-blank `midwife`, `nurse`, and `resident` providers from `DemographicCustDao.findAllByDemographicNumber(demographicNo)`.
   - **Direct Delivery & `mrpDemographicNo` Promotion:** for each target provider:
     - If no `HRMDocumentToProvider` exists for `(reportId, providerNo)`, creates one with `signedOff = 0`, `mrpDemographicNo = null`, and saves via `merge`.
     - If existing rows exist and any has `mrpDemographicNo != null`, clears `mrpDemographicNo = null` and saves via `merge` (converting automatic MRP routing into permanent direct delivery).
     - Applies active `IncomingLabRulesDao.findCurrentByProviderNo(providerNo)` rules containing `"HRM"` in `getForwardTypeStrings()`: for each `frwdProviderNo`, inserts a new `HRMDocumentToProvider` (`signedOff = 0`, `mrpDemographicNo = null`) via `persist` if absent, or clears `mrpDemographicNo = null` via `merge` if present.
   - Returns `true` iff at least one recipient provider was matched.
4. **Overloads & Demographic Routing:**
   - `routeReportToProvider(HRMDocument originalDocument, HRMReport newReport)` delegates to `routeReportToProvider(newReport, originalDocument.getId())`.
   - `routeReportToProvider(Integer reportId, String providerNo)` merges a new `HRMDocumentToProvider` with `hrmDocumentId` and `providerNo`.
   - `routeReportToDemographic(Integer reportId, Integer demographicNo)` merges a new `HRMDocumentToDemographic` with `hrmDocumentId`, `demographicNo`, and current timestamp (`new Date()`).
   - Internal demographic matching helper (when invoked by ingestion/reconciliation services) honors `omd_hrm_demo_matching_criteria`:
     - When active (4-way): matches `HIN` + case-insensitive `gender` + `dateOfBirthAsString` + `legalLastName`.
     - When inactive (2-way): matches `HIN` + case-insensitive `dateOfBirthAsString`.
     - Skips lookup when `report.getHCN()` is null or blank.

### BR-3B-05: `HRMUtil` Access Enforcement, Lazy DAOs & `#6928` (`BUG-D10-05`, `W3B-D10-07`) Spec-Authorized Fixes
1. **Lazy Per-Method Bean Resolution:**
   - Zero `SpringUtils.getBean(...)` calls in `<clinit>`. All Spring beans (`HRMDocumentDao`, `HRMDocumentToDemographicDao`, fresh Batch 3a subclass & mapping DAOs, `HRMCategoryDao`, `NioFileManager`, `SecurityInfoManager`) MUST be obtained lazily inside methods.
2. **Region, Privilege & Per-Patient Lockout Enforcement (`listHRMDocuments`):**
   - If `!CarlosProperties.getInstance().isOntarioBillingRegion()`, return an empty `ArrayList`.
   - If `!securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", SecurityInfoManager.READ, null)`, log `"UNAUTHORIZED"` via `LogAction.addLog` and return an empty `ArrayList`.
   - Parse `patient = HRMReportAccess.number(demographicNo)`; if `patient != null && patient > 0 && !HRMReportAccess.mayReadPatient(securityInfoManager, loggedInInfo, patient)`, audit `LogConst.NORIGHT` / `LogConst.CON_HRM` and return an empty `ArrayList`.
   - Filter every candidate document using `HRMReportAccess.listFilter(securityInfoManager, loggedInInfo, true)` and confirm `HrmVersionService.patientIds(matches).contains(patient)` before parsing its XML file.
   - When `filterDuplicates == true`, group versions by `HrmVersionService.ReportGroup`, select the newest version via `HRMResultsData.isNewer`, and populate `"duplicateLabIds"` and `"versions"` via `HrmVersionService.format(...)`.
3. **Spec-Authorized Fix (`#6928` `BUG-D10-05`) — Deleted `HRMCategory` Null Safety:**
   - When `hrmDocument.getHrmCategoryId() != null`, look up `HRMCategory category = hrmCategoryDao.find(hrmDocument.getHrmCategoryId())`. If `category == null` or `category.getCategoryName() == null`, set `categoryName = ""` instead of throwing `NullPointerException`.
4. **Spec-Authorized Fix (`#6928` `W3B-D10-07`) — Active Subclass Priority & Delimiter-Less Medical Records Subclass:**
   - In BOTH `listHRMDocuments` and `getHRMDocumentById`:
     - For `"Diagnostic Imaging Report"` or `"Cardio Respiratory Report"` (case-insensitive):
       - Inspect stored `HRMDocumentSubClass` rows; select the row with `isActive() == true` first (tie-breaking deterministically by lowest `id`), falling back to the first row by lowest `id` only if no row is marked active.
       - Look up the facility subclass description via Batch 3a's fresh table `HRMSubClass` mapping DAO (`findApplicable...`). If blank/absent and the report carries accompanying observations, fall back to `hrmReport.getFirstAccompanyingSubClass()`.
     - For all other report classes (e.g., `"Medical Records Report"`, `"Consultant Report"`, `"Other Letter"`, `"Diagnostic Test Report"`):
       - If `hrmReport.getFirstReportSubClass()` is non-null and non-blank:
         - If it contains `^`, split on `\^` and use part `[1]` when non-blank (else trimmed part `[0]`).
         - If it does NOT contain `^` (delimiter-less), use the trimmed `firstReportSubClass` string directly as `dispSubClass` (never silently dropping it to `""`).
5. **Display Name & Sorting:**
   - Display name precedence: non-empty `description` → non-empty `dispSubClass` → `reportType`. If `"C".equalsIgnoreCase(reportStatus)`, prepend `"(Cancelled) "`.
   - `sortBy` supports `"report_name"` (by `"report_type"`), `"report_date"` (primary `"report_date"`, secondary `"time_received"`), `"time_received"` (primary `"time_received"`, secondary `"report_date"`), `"category"` (by `"category"`), all null-safe; reverse when `!sortAsc`.
6. **`getHRMDocumentById` & `renderHRM`:**
   - Both require `_hrm` `"r"` privilege (throwing `SecurityException("missing required sec object (_hrm)")`) and `HRMReportAccess.requireReport(...)`.
   - `getHRMDocumentById` returns `null` if `hrmDocument == null` or `HRMReportParser.parseReport(...) == null`; otherwise computes `displayName` using the active-subclass & delimiter-less rules above and sets it on the returned `HRMDocument`.
   - `renderHRM` renders PDF bytes via `HRMPDFCreator`, saves a temp file via `NioFileManager.saveTempFile(...)`, and wraps `IOException | PDFGenerationException` in `PDFGenerationException("Error Details: HRM [" + displayName + "] could not be converted into a PDF", e)` (falling back to `"Unavailable report"` if `hrmDocument == null`).

### BR-3B-06: `HRMResultsData` Inbox Results & `#7307` P1 / `#6928` (`W2B-D10-07`) Spec-Authorized Fixes
1. **Provider & Status Normalization:**
   - `providerNo == null || providerNo.isEmpty()` → `"%"` (`ANY_PROVIDER`); `"0"` → `"-1"` (unassigned).
   - `status`: `null` or `"N"` → `viewed = 2, signedOff = 0`; `"A"` or `"F"` → `viewed = 2, signedOff = 1`; `""` → `viewed = 2, signedOff = 2`.
   - When `demographicNumber == null`, builds `PatientSearch.from(firstName, lastName, hin)`; if non-null, calls `demographicManager.checkPrivilege(loggedInInfo, SecurityInfoManager.READ)`.
2. **Pre-Load Access Filtering & Deduplication:**
   - Pre-loads `Predicate<Collection<HRMDocumentToDemographic>> listable = HRMReportAccess.listFilter(securityInfoManager, loggedInInfo, false)` ONCE before iterating provider routes.
   - Deduplicates by `hrmDocumentId` (`seenDocumentIds`) BEFORE loading links/reports so multiple provider routes for one document never emit duplicate rows or self-versions.
   - Evaluates `listable.test(links)` BEFORE calling `demographicManager.getDemographic(...)` or parsing XML, so locked-out patients are silently omitted without throwing or failing the inbox page.
   - Tolerates `demographic.getHin() == null` cleanly (never throws NPE on null HIN; satisfies `gap-records-hrm-inbox-null-hin`).
3. **Spec-Authorized Behavioral Fix (`#7307` P1) — Cancelled Report Flag:**
   - When `"C".equalsIgnoreCase(hrmReport.getResultStatus())`, MUST set `lbData.cancelledReport = true` (in addition to `lbData.reportStatus = "C"` and `lbData.resultStatus = "C"`), so cancelled HRM reports NEVER display as `Final` in `/inbox/mine` or Inbox Hub!
   - When `resultStatus` is not `"C"` (e.g., `"S"`, `"P"`, `"D"`, or blank), `lbData.cancelledReport` remains `false`.
4. **Spec-Authorized Behavioral Fix (`#6928` `W2B-D10-07`) — `ANY_PROVIDER` Paging Integrity:**
   - Relies on Batch 3a's deterministic `ORDER BY` and canonical one-row-per-document `ANY_PROVIDER` query in `HRMDocumentToProviderDao.findForInbox`, plus `seenDocumentIds` deduplication in `HRMResultsData`, so paged `ANY_PROVIDER` queries produce zero cross-page duplicates and do not return truncated empty slices while matching documents remain.
5. **Cross-Patient Isolation & Version Comparison (`isNewer`):**
   - Groups versions strictly via `HrmVersionService.ReportGroup.forLinks(hrmReport, links, id)` (isolating unfiled reports and different patients into separate groups).
   - `getMessageDate(String messageUniqueId)` splits on `\^` and returns `parts[5]` when `parts.length > 5`, else `null` (null-safe on null `messageUniqueId`).
   - `isNewer(currentEntry, previousEntry)` priority order:
     1. Numeric comparison of `Long.parseLong(getMessageDate(uid))` when both parse cleanly (`>` returns `true`, `<` returns `false`, equal falls through).
     2. Non-cancelled over cancelled (`!"C".equals(currentStatus) && "C".equals(previousStatus)` → `true`; `"C".equals(currentStatus) && !"C".equals(previousStatus)` → `false`).
     3. Higher `hrmDocumentId` (`currentEntry.getHrmDocumentId() > previousEntry.getHrmDocumentId()`).
   - `populateHrmResultWithDemographicFromReport(loggedInInfo, resultData)` parses the report by `Integer.parseInt(resultData.segmentID)` and updates `resultData.patientName` to `report.getLegalName()` when non-null and non-blank after removing commas.

---

## Security & Privacy

1. **XXE & DTD Hardening:** `HRMReportParser.unmarshal` MUST always disable `DOCTYPE`, external general/parameter entities, external DTDs, and XInclude, and allowlist only bundled classpath XSD import `ontariomd_hrm_dt.xsd`. Raising JDK 25 structural/entity limits (`#6494`) applies ONLY to predefined XML character entities and document structure while `disallow-doctype-decl = true` remains unconditionally enforced.
2. **Path Traversal & Arbitrary File Read Defense:** `HRMReportParser.parseReport` MUST validate `DOCUMENT_DIR` containment via `PathValidationUtils.validateExistingPath` on every code path; any `SecurityException` (`FileValidationException`) MUST be caught, logged safely without leaking paths or PHI, recorded in `errors` if provided, and return `null`.
3. **Patient-Level Access Control:**
   - `HRMUtil.listHRMDocuments`, `getHRMDocumentById`, and `renderHRM` MUST enforce `_hrm` read privilege AND `HRMReportAccess` patient-level lockout checks BEFORE reading report files or exposing report metadata.
   - `HRMResultsData.populateHRMdocumentsResultsData` MUST enforce `HRMReportAccess.listFilter(..., false)` BEFORE calling `demographicManager.getDemographic(...)` or `HRMReportParser.parseReport(...)`.
4. **No PHI in Logs:** Never log patient names, health card numbers, DOBs, report narrative text, or raw filesystem paths; use `LogSafe.exceptionTrace(e)` for exception logging.

---

## Acceptance Criteria

1. **Compilation & Modularity:**
   - All 4 Tier B facades and their decomposed fresh CARLOS MVC `@Service` / domain-noun collaborators compile cleanly on Java 25 with CARLOS `GPL-2.0-or-later` headers, zero Checkstyle/SpotBugs/PMD warnings, and zero references to legacy Tier C class names.
   - `HRMUtil` performs zero `SpringUtils.getBean(...)` calls during `<clinit>`.
2. **Characterization & Spec-Authorized Fix Verification:**
   - `Batch3bCharacterizationTest` passes 100%, including:
     - OntarioMD 1.1.2 XSD validation of valid text/binary HRM XML and strict rejection of `DOCTYPE`/XXE XML.
     - `#6494`: Unmarshalling a schema-valid HRM XML containing **>100,000 `&amp;` predefined entity references** in `<cdsd:TextContent>` succeeds cleanly on JDK 25 while `DOCTYPE` is rejected.
     - `#6928` `BUG-D10-05`: `HRMReport` handles omitted `<HealthCard>`, omitted `<Address>`, `<Address><Formatted>`, `<Structured>` without `<PostalZipCode>`, empty `<ReportsReceived>`, empty `<OBRContent>`, and deleted `HRMCategory` in `HRMUtil.listHRMDocuments` without throwing NPE or `IndexOutOfBoundsException`.
     - `#6928` `W3B-D10-07`: `HRMUtil` prefers the clinician-selected `isActive == true` subclass over `subClassList.get(0)` and preserves delimiter-less Medical Records subclasses.
     - `#6928` 8-digit CNO: `HRMReport.getDeliverToUserId()` preserves 9-char IDs (`N12345678`) and `HRMReportParser.routeReportToProvider()` strips only the 1-char prefix (`12345678`) while guarding null / length < 2.
     - `#7307` P1: `HRMResultsData.populateHRMdocumentsResultsData()` sets `lbData.cancelledReport = true` when status is `"C"` and `false` otherwise.
     - `HRMReportParser.parseReport()` handles OSCAR 19 basename-only `reportFile` inside `DOCUMENT_DIR`, rejects path traversal (`../`) by returning `null` and recording `SecurityException` in `errors`, and guards `hasDatedObservation` (`size > 4`).
     - `HRMResultsData.isNewer()` tie-break hierarchy (`messageUniqueId` `parts[5]` numeric → non-`"C"` over `"C"` → `hrmDocumentId`), `seenDocumentIds` deduplication, null-HIN safety, and `HRMReportAccess.listFilter(..., false)` pre-filtering.
3. **End-to-End & Regression Gates:**
   - `JaxbUnmarshalCompatibilityUnitTest`, `CdsExportHospitalReport*UnitTest`, `ConsultationManagerUnitTest`, and Playwright gates (`provider-linking-rules`, `inbox-hrm-file-forward`, `gap-records-hrm-inbox-null-hin`, `hrm-version-history`) pass.
