# Clean-Room Specification — Track 1 Batch 2: Lab Routing, HL7 Matching & Inbox Query DAOs, Lab Label Action & `DefaultGenericHandler` Safety Fix

- **Track / Batch:** Track 1, Batch 2 (Clean-Room v2.1 — `r2.1` All-in-One Option B)
- **Target Branch Baseline:** CARLOS EMR `release/2026.08` (Java 25, Struts 7, Spring 7, Hibernate 7, Tomcat 11, MariaDB/H2)
- **Architectural Standards:** `docs/architecture/mvc.md`, `docs/architecture/layer-names.md`, `docs/architecture/library-conventions.md`, `docs/architecture/dao-findall-ordering.md`, `docs/architecture/raw-jdbc-retirement.md`

---

## Scope & Purpose

Batch 2 delivers clean-room, `GPL-2.0-or-later`, CARLOS MVC + Java 25 implementations for laboratory routing entities, HL7 matching and inbox DAOs, report-routing result carriers, and the lab-label mutation endpoint, plus one minimal clinical-safety fix on `DefaultGenericHandler`:

1. **HL7 Message Matching Projection Entities (`Hl7TextMessageInfo` & `Hl7TextMessageInfo2`):** Minimal Tier B JPA native-query projection entities mapped by HL7 matching queries.
2. **Partial `Hl7TextInfoDaoImpl` Re-Implementation (`getMatchingLabs`, `getAllLabsByLabNumberResultStatus`, `updateResultStatusByLabId`, and `findLabAndDocsViaMagic`):** Surgical clean-room re-implementation of the four excised methods on `Hl7TextInfoDaoImpl` using clean parameterized JPA/native queries while preserving exact projection shapes and filtering contracts consumed by untouched inbox and parser callers.
3. **Provider Lab Routing Entity (`ProviderLabRoutingModel`), DAO Interface (`ProviderLabRoutingDao`), and Fresh Tier C `@Repository` Implementation:** Manages provider-to-lab/document inbox routing, concurrency coordination locking via `providerLabRoutingLock`, pessimistic row locking, atomic `NEW` status transitions, and `LEFT JOIN` MDS result lookups.
4. **Inbox Results DAO Interface (`InboxResultsDao`) and Fresh Tier C `@Repository("inboxResultsDao")` Implementation:** Queries inbox documents (unmatched, single-patient, patient-search, or clinic/provider-wide, respecting `inboxDateSearchType`, deleted-document exclusion, and acknowledgement timestamps) via a unified `LEFT JOIN` query without silent omission.
5. **Report Routing Result Carrier (`RouteReportResults`):** Tier B carrier holding the routed HL7 segment ID populated during lab upload.
6. **HL7 Lab Label Mutation Endpoint (`lab/CA/ALL/createLabLabel`):** Fresh Tier C Struts 7 Pattern-2 prototype action + `@Service` collaborator enforcing `_lab` write privilege, POST-only HTTP `405`, positive `lab_no` validation, `LabPatientAccess` patient-lock authorization, blank-label short-circuiting, and AJAX `500`/empty-`200` vs non-AJAX `"complete"` semantics without logging PHI.
7. **Historical `OLIS_HL7` Null-Safety Fix (`DefaultGenericHandler.getMsgType()`):** Non-target minimal safety fix returning `""` instead of `null` so unguarded `handler.getMsgType().equals(...)` callers across lab PDF rendering and lab display JSPs never throw `NullPointerException`.

All Tier C replacement classes MUST use fresh, descriptive CARLOS MVC class names following `docs/architecture/layer-names.md` and carry standard CARLOS `GPL-2.0-or-later` headers. All new JUnit 5 test methods MUST follow `should<Action>_<preposition><Condition>` BDD naming.

---

## External Contracts

### 1. `Hl7TextMessageInfo` (Tier B — Native-Query Projection Entity with Public Fields)

- **Package & Class:** `public class io.github.carlos_emr.carlos.commn.model.Hl7TextMessageInfo extends AbstractModel<Integer> implements Serializable`
- **Entity Mapping & Native Projection Columns (Tier A — strictly alphabetical):**
  - Mapped as a JPA `@Entity` bound to `@Table(name = "hl7TextMessageInfo")` and used as the native SQL result entity class by `Hl7TextInfoDaoImpl.getMatchingLabs(String)`.
  - `id` — primary key identifier (`INT`, generated identity, exposed via `getId()`)
  - `labDate_A` — observation date string for the matched lab
  - `labDate_B` — observation date string for the anchor lab
  - `lab_no_A` — integer lab number for the matched lab
  - `lab_no_B` — integer lab number for the anchor lab
  - `message` — Base64-encoded HL7 message payload string
- **Exact Preserved Tier B Public Surface (strictly alphabetical — unused getters/setters pruned):**
  - `public Hl7TextMessageInfo()`
  - `public Integer getId()` (paired with private JPA `@Id` field `id`)
  - `public String labDate_A;`
  - `public String labDate_B;`
  - `public int lab_no_A;`
  - `public int lab_no_B;`
  - `public String message;`
  *(Untouched parsers `BioTestHandler` and `GDMLHandler` directly read these 5 `public` fields.)*

---

### 2. `Hl7TextMessageInfo2` (Tier B — Encapsulated Native-Query Projection Entity)

- **Package & Class:** `public class io.github.carlos_emr.carlos.commn.model.Hl7TextMessageInfo2 extends AbstractModel<Integer> implements Serializable`
- **Entity Mapping & Native Projection Columns (NOT a physical SQL table — strictly alphabetical):**
  - Pure JPA `@Entity` (`@Table(name = "hl7TextMessageInfo2")`) used as the native SQL result projection class by `Hl7TextInfoDaoImpl.getMatchingLabsByAccessionNo(String)` and verified by untouched `PATHHL7HandlerIntegrationTest` (which evaluates AssertJ `.extracting("lab_no_A")`).
  - Projected column names:
    - `id` (`Integer`, `@Id`, `@GeneratedValue(strategy = GenerationType.IDENTITY)`)
    - `labDate_A` (`String`, observation date string)
    - `lab_no_A` (`int`, matched lab number)
    - `message` (`String`, Base64-encoded HL7 message payload)
- **Encapsulation Contract:**
  - Declare ALL four fields as **`private`** (NEVER unencapsulated `public` fields) mapped explicitly to their native-query column projection names (`id`, `labDate_A`, `lab_no_A`, `message`).
  - Provide a public no-arg constructor and standard JavaBean getters and setters:
    - `public Integer getId()` / `public void setId(Integer id)`
    - `public String getLabDate_A()` / `public void setLabDate_A(String labDate)`
    - `public int getLab_no_A()` / `public void setLab_no_A(int labNo)`
    - `public String getMessage()` / `public void setMessage(String message)`
  *(Standard JavaBean `getLab_no_A()` satisfies AssertJ `.extracting("lab_no_A")` cleanly while eliminating legacy unencapsulated field layout.)*

---

### 3. Partial `Hl7TextInfoDaoImpl` (Excised Method Contracts)

- **File:** `src/main/java/io/github/carlos_emr/carlos/commn/dao/Hl7TextInfoDaoImpl.java` (implements `Hl7TextInfoDao`)
- **Scope:** Re-implement ONLY the four excised methods below (all other methods on `Hl7TextInfoDaoImpl` remain untouched):
  1. `public List<Hl7TextMessageInfo> getMatchingLabs(String hl7msg)`
  2. `public List<Hl7TextInfo> getAllLabsByLabNumberResultStatus()`
  3. `public void updateResultStatusByLabId(String resultStatus, int labNumber)`
  4. `public List<Object[]> findLabAndDocsViaMagic(String providerNo, String demographicNo, String patientFirstName, String patientLastName, String patientHealthNumber, String status, boolean isPaged, Integer page, Integer pageSize, boolean mixLabsAndDocs, Boolean isAbnormal, boolean searchProvider, boolean patientSearch, Date startDate, Date endDate, Date acknowledgedSince)` (annotated with `@NativeSql({"hl7TextInfo", "providerLabRouting", "ctl_document", "demographic"})`).
- **Database Tables Queried (Tier A — listed alphabetically with columns alphabetically):**
  - `ctl_document`: `document_no`, `module`, `module_id`
  - `demographic`: `demographic_no`, `first_name`, `hin`, `last_name`
  - `hl7TextInfo`: `accessionNum`, `discipline`, `final_result_count`, `first_name`, `health_no`, `lab_no`, `label`, `last_name`, `obr_date`, `priority`, `report_status`, `requesting_client`, `result_status`, `sex`
  - `hl7TextMessage`: `created`, `lab_id`, `message`, `type`
  - `patientLabRouting`: `demographic_no`, `lab_no`, `lab_type`
  - `providerLabRouting`: `id`, `lab_no`, `lab_type`, `provider_no`, `status`, `timestamp`
- **Exact 15-Column `Object[]` Projection Contract of `findLabAndDocsViaMagic` (consumed by untouched `Hl7textResultsData` and `Hl7TextInfoDaoIntegrationTest`):**

| Index | Source Column / Value |
|---:|---|
| `0` | `hl7TextInfo.label` |
| `1` | `hl7TextInfo.lab_no` (numeric lab ID) |
| `2` | `hl7TextInfo.sex` |
| `3` | `hl7TextInfo.health_no` |
| `4` | `hl7TextInfo.result_status` |
| `5` | Active date: `hl7TextMessage.created` when `inboxDateSearchType == "receivedCreated"`, else `hl7TextInfo.obr_date` |
| `6` | `hl7TextInfo.priority` |
| `7` | `hl7TextInfo.requesting_client` |
| `8` | `hl7TextInfo.discipline` |
| `9` | `hl7TextInfo.last_name` |
| `10` | `hl7TextInfo.first_name` |
| `11` | `hl7TextInfo.report_status` |
| `12` | `hl7TextInfo.accessionNum` |
| `13` | `hl7TextInfo.final_result_count` |
| `14` | `providerLabRouting.status` |

- **External Unit-Test Grouping Contract (`Hl7TextInfoDaoImplOneRowPerLabUnitTest`):**
  - Untouched `Hl7TextInfoDaoImplOneRowPerLabUnitTest` executes `findLabAndDocsViaMagic(...)` across all 16 combinations of `(shape, mixLabsAndDocs, inboxDateSearchType)` and asserts that the generated native SQL aliases `hl7TextInfo` as `info`, groups by lab via `GROUP BY info.lab_no` immediately preceding the outer `ORDER BY` clause, and contains `GROUP BY info.lab_no` exactly once.

---

### 4. `ProviderLabRoutingModel` (Tier B — Preserved FQN & Alphabetical DDL Schema Contract)

- **Package & Class:** `public class io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel extends AbstractModel<Integer> implements Serializable`
- **Database Table & Columns (Tier A — table `providerLabRouting`, columns listed strictly alphabetically):**
  - `comment` — `TEXT DEFAULT ''` (clinical acknowledgement comment; getter returns `""` when `null` and preserves literal whitespace when non-null; setter stores literal text without trimming or case-folding)
  - `id` — `INT(10) NOT NULL AUTO_INCREMENT PRIMARY KEY` (entity primary identifier exposed via `getId()`)
  - `lab_no` — `INT(10) NOT NULL DEFAULT 0` (Java property `labNo` of type `Integer`)
  - `lab_type` — `CHAR(3) DEFAULT 'MDS'` (Java property `labType` of type `String`; normalized by trimming whitespace and coalescing blank to `null`)
  - MRP demographic linkage column (default JPA column name matching the JavaBean property of `getMrpDemographicNo()` / `setMrpDemographicNo(Integer)`) — `INT NULL` (non-null marks access created solely by automatic MRP linking; `null` retains independent assignments)
  - `provider_no` — `VARCHAR(6) NOT NULL DEFAULT ''` (Java property `providerNo` of type `String`; normalized by trimming whitespace and coalescing `null` to `""`)
  - `status` — `CHAR(1) DEFAULT ''` (Java property `status` of type `String`; normalized by trimming whitespace and coalescing blank to `null`)
  - `timestamp` — `TIMESTAMP` (Java property `timestamp` of type `java.util.Date`)
- **Preserved Constructors (zero-caller copy constructor pruned):**
  - `public ProviderLabRoutingModel()`
  - `public ProviderLabRoutingModel(String providerNo, Integer labNo, String status, String comment, Date timestamp, String labType)` — MUST apply identical field normalization rules as the setters for full constructor/setter parity.
- **Preserved Public Accessors (strictly alphabetical — 15 active methods):**
  - `getComment()`, `getId()`, `getLabNo()`, `getLabType()`, `getMrpDemographicNo()`, `getProviderNo()`, `getStatus()`, `getTimestamp()`
  - `setComment(String)`, `setLabNo(Integer)`, `setLabType(String)`, `setMrpDemographicNo(Integer)`, `setProviderNo(String)`, `setStatus(String)`, `setTimestamp(Date)`

---

### 5. `ProviderLabRoutingDao` (Tier B Interface) & Fresh Tier C `@Repository` Implementation

- **Package & Interface:** `public interface io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao extends AbstractDao<ProviderLabRoutingModel>`
- **Constants & Enums (declared ONLY on `ProviderLabRoutingDao`, never duplicated on the implementation class):**
  - `int PROVIDER_LINKING_RULES_LOCK = Integer.MIN_VALUE;` (required by `ProviderLinkingRulesService`, `UserPropertyDAOImpl`, `PreventionManagerUnitTest`, and `scripts/document-fixture-allocation.test.js`)
  - `String UNCLAIMED_PROVIDER = "0";`
  - `enum LAB_TYPE { DOC, HL7 }`
  - `enum STATUS { N }` *(ONLY `N` has verified external callers — `FaxImporter`, `LabPatientUnlinkService`; do NOT include unused status enum constants.)*
- **Exact Active Interface Methods (17 methods, sorted strictly alphabetically; zero-caller dead methods pruned):**
  1. `List<ProviderLabRoutingModel> findAllLabRoutingByIdandType(Integer labNo, String labType);`
  2. `ProviderLabRoutingModel findByLabNo(int labNo);`
  3. `ProviderLabRoutingModel findByLabNoAndLabType(int labNo, String labType);`
  4. `List<ProviderLabRoutingModel> findByLabNoAndLabTypeAndProviderNo(int labNo, String labType, String providerNo);`
  5. `List<ProviderLabRoutingModel> findByLabNoIncludingPotentialDuplicates(int labNo);`
  6. `List<ProviderLabRoutingModel> findByProviderNo(String providerNo, String status);`
  7. `List<ProviderLabRoutingModel> findByStatusANDLabNoType(Integer labNo, String labType, String status);`
  8. `List<Integer> findLastRoutingIdGroupedByProviderAndCreatedByDocCreator(String docCreator);`
  9. `List<Object[]> findMdsResultResultDataByDemoId(String demographicNo);`
  10. `List<Object[]> findMdsResultResultDataByDemographicNoAndLabNo(Integer demographicNo, Integer labNo);`
  11. `List<Object[]> findMdsResultResultDataByManyThings(String status, String providerNo, String patientLastName, String patientFirstName, String patientHealthNumber);`
  12. `List<Object[]> findProviderAndLabRoutingById(Integer id);`
  13. `List<Object[]> findProviderAndLabRoutingByIdAndLabType(Integer id, String labType);`
  14. `List<ProviderLabRoutingModel> findRoutingForUpdate(int labNo, String labType, String providerNo);`
  15. `List<Object[]> getProviderLabRoutings(Integer labNo, String labType);`
  16. `void lockRoutingReport(int labNo);`
  17. `int transitionNewRoutingRows(int labNo, String labType, String providerNo, char status);`
- **Fresh Tier C Implementation:** Implement `ProviderLabRoutingDao` extending `AbstractDaoImpl<ProviderLabRoutingModel>` in a freshly named non-`final` `@Repository @Transactional` class under `io.github.carlos_emr.carlos.commn.dao` with a public no-arg constructor calling `super(ProviderLabRoutingModel.class)`.
- **Coordination Lock Table (Tier A — columns listed alphabetically):**
  - Table `providerLabRoutingLock`: `lab_no` (`INT NOT NULL PRIMARY KEY`), `lastUpdateDate` (`TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP`), `lastUpdateUser` (`VARCHAR(100) NOT NULL DEFAULT 'system'`).

---

### 6. `InboxResultsDao` (Tier B Interface) & Fresh Tier C `@Repository("inboxResultsDao")` Implementation

- **Package & Interface:** `public interface io.github.carlos_emr.carlos.commn.dao.InboxResultsDao`
- **Spring Bean ID (Tier A):** The fresh Tier C implementation MUST be registered under Spring bean ID **`inboxResultsDao`** (referenced by name in `LabDataController` via `SpringUtils.getBean("inboxResultsDao")`, and by type in `DmsInboxManage2Action` and `InboxManagerImpl`; coordinate `@Repository("inboxResultsDao")` cleanly with `applicationContext.xml` / `test-context-full.xml` in Phase C so no conflicting dual bean definitions arise). Inject `@PersistenceContext(unitName = "entityManagerFactory")`.
- **Exact Active Interface Methods (2 abstract methods ONLY — NO executable `default` delegation body on the interface, neutral uniform parameter names, all 5 zero-caller dead methods pruned):**
  1. `List<LabResultData> populateDocumentResultsData(String providerNo, String demographicNo, String patientFirstName, String patientLastName, String patientHealthNumber, String status, boolean isPaged, Integer page, Integer pageSize, boolean mixLabsAndDocs, Boolean isAbnormal, Date startDate, Date endDate, Date acknowledgedSince);`
  2. `InboxDocumentResults readDocumentResults(String providerNo, String demographicNo, String patientFirstName, String patientLastName, String patientHealthNumber, String status, boolean isPaged, Integer page, Integer pageSize, boolean mixLabsAndDocs, Boolean isAbnormal, Date startDate, Date endDate, Date acknowledgedSince);`
  *(The fresh Tier C implementation implements `readDocumentResults(...)` directly and implements `populateDocumentResultsData(...)` by delegating to `readDocumentResults(...).requireComplete()`.)*
- **Database Tables Queried (Tier A — listed alphabetically with columns alphabetically):**
  - `ctl_document`: `document_no`, `module`, `module_id`
  - `demographic`: `demographic_no`, `first_name`, `hin`, `last_name`, `sex`
  - `document`: `abnormal`, `contentdatetime`, `docdesc`, `doctype`, `document_no`, `observationdate`, `status`, `updatedatetime`
  - `providerLabRouting`: `id`, `lab_no`, `lab_type`, `provider_no`, `status`, `timestamp`

---

### 7. `RouteReportResults` (Tier B — Preserved FQN & Public Field)

- **Package & Class:** `public class io.github.carlos_emr.carlos.lab.ca.all.upload.RouteReportResults`
- **Public Field:** `public int segmentId;` (read and written directly by `MessageUploader` and HL7 upload handlers).
- **Public No-Arg Constructor:** default public constructor.

---

### 8. HL7 Lab Label Mutation Action (`lab/CA/ALL/createLabLabel`)

- **External Struts Mapping (Tier A, `struts-lab.xml`):**
  - Action name: `lab/CA/ALL/createLabLabel` (implemented by a fresh Tier C Struts 7 Pattern-2 prototype action delegating to a focused `@Service` under `io.github.carlos_emr.carlos.lab.*`).
  - Result `"complete"`: `/WEB-INF/jsp/lab/CA/ALL/labDisplay.jsp`.
- **Request Parameters:**
  - `lab_no`: required positive 32-bit signed integer string validated via `LabPatientAccess.positiveIdentity`.
  - `label`: clinician-supplied label string persisted on `hl7TextInfo` via `Hl7TextInfoDao.createUpdateLabelByLabNumber(label, labNo)`.
  - `accessionNum`: optional parameter retained for form compatibility.
  - `ajaxcall`: optional AJAX indicator parameter (combined with `RequestNegotiation.isAjax(request)` to detect AJAX calls reliably even when CSRFGuard appends `X-Requested-With` values).
- **Fresh Tier C Decomposition:** Follow CARLOS MVC Pattern 2 (`@Component @Scope(SCOPE_PROTOTYPE)` non-`final` action with constructor injection of `SecurityInfoManager`, `PatientLabRoutingDao`, and the label `@Service`; `transient` fields; no-arg fallback constructor if needed).

---

### 9. `DefaultGenericHandler.getMsgType()` Safety Fix (Non-Target Minimal Edit)

- **File:** `src/main/java/io/github/carlos_emr/carlos/lab/ca/all/parsers/DefaultGenericHandler.java`
- **Contract Change:** `public String getMsgType()` MUST return `""` (non-null empty string) instead of `null`.
- **Constraint:** Do NOT modify `src/main/webapp/WEB-INF/jsp/lab/CA/ALL/labDisplay.jsp` in Batch 2 so `LabDisplayJspRegressionTest` remains completely unaffected.

---

## Behavioral Requirements

### 1. Partial `Hl7TextInfoDaoImpl` Behavior

- **`getMatchingLabs(String hl7msg)`:**
  - Encode `hl7msg` to UTF-8 Base64 using `java.util.Base64` and `StandardCharsets.UTF_8` (handle `null` safely by returning an empty list).
  - Execute a parameterized native query mapped to `Hl7TextMessageInfo.class` matching every stored `hl7TextInfo` / `hl7TextMessage` record whose non-empty `accessionNum` equals the `accessionNum` of any stored `hl7TextInfo` record linked to a `hl7TextMessage` whose `message` matches the Base64-encoded parameter.
  - Exclude records whose `hl7TextMessage.type` equals `'ExcellerisON'` while including records whose `type` is `NULL` or any other feed type (so Ontario Excelleris reports never merge into GDML/BioTest accession chains).
  - Project `id` (matched `lab_no`), `message` (matched Base64 payload), `lab_no_A` (matched `lab_no`), `lab_no_B` (anchor `lab_no`), `labDate_A` (matched `obr_date`), and `labDate_B` (anchor `obr_date`), ordered ascending by matched observation date then matched `lab_no`.
- **`getAllLabsByLabNumberResultStatus()`:**
  - Return all persisted `Hl7TextInfo` entities via a clean typed JPA query.
- **`updateResultStatusByLabId(String resultStatus, int labNumber)`:**
  - Execute a parameterized JPA bulk update setting `resultStatus` for all `Hl7TextInfo` records matching `labNumber`.
- **`findLabAndDocsViaMagic(...)` (16-arg primary method):**
  - **Date Mode Preference (`inboxDateSearchType`):** Read `SystemPreferences.LAB_DISPLAY_PREFERENCE_KEYS.inboxDateSearchType` via `SystemPreferencesDao`. Default to `"serviceObservation"` (`hl7TextInfo.obr_date`). When the stored preference value equals `"receivedCreated"`, join `hl7TextMessage` (`lab_id = lab_no`) and use `hl7TextMessage.created` consistently for projection column 5, date range bounds, and date ordering.
  - **Calendar-Day Date Range Bounds:**
    - Convert `startDate` and `endDate` to clinic-local `LocalDate` safely across both `java.util.Date` and `java.sql.Date` (`Instant.ofEpochMilli(date.getTime()).atZone(ZoneId.systemDefault()).toLocalDate()` — never calling `java.sql.Date.toInstant()`).
    - Bind `startDate` as inclusive lower bound (`>= :startDate` using `YYYY-MM-DD`).
    - Bind `endDate` as **exclusive next-day upper bound** (`< :endDate` using `endLocalDate.plusDays(1)` as `YYYY-MM-DD`) so both date-only strings (`"YYYY-MM-DD"`) and full-day timestamps (`"YYYY-MM-DD 23:59:59"`) on `endDate` are included while the following day (`00:00:00`) is excluded.
  - **Provider, Routing Status & `acknowledgedSince` Filters:**
    - Match only `providerLabRouting` rows with `lab_type = 'HL7'` (regardless of `mixLabsAndDocs`).
    - When `searchProvider` is `true`, restrict routing rows to `provider_no = :providerNo`.
    - When `status` is non-null and non-empty, restrict routing rows to exact `status = :status`; when null or empty, require routing `status IS NOT NULL`.
    - When `acknowledgedSince != null`, require the routing row's own `timestamp >= :acknowledgedSince` (bound as `java.sql.Timestamp`, never applied to lab observation/receipt dates) across **every** query mode.
  - **Abnormal / Normal Filter (Applied Across ALL Query Modes, Including Single-Patient):**
    - `isAbnormal == null`: no abnormal predicate.
    - `Boolean.TRUE`: `hl7TextInfo.result_status = 'A'`.
    - `Boolean.FALSE`: `hl7TextInfo.result_status IS NULL OR hl7TextInfo.result_status <> 'A'`.
  - **Four Patient-Scope Modes (Parameterized Queries Only — Do NOT Copy Legacy 8-Branch SQL Strings):**
    1. **Unmatched (`"0".equals(demographicNo)`):** HL7 labs routed in `providerLabRouting` with no `patientLabRouting` (`lab_type = 'HL7'`) row or whose `patientLabRouting.demographic_no` is `NULL` or `0`.
    2. **Single patient (`demographicNo` non-null, non-empty, and not `"0"`):** HL7 labs routed in `providerLabRouting` and linked to `demographicNo` via `patientLabRouting` (`lab_type = 'HL7'`).
    3. **Patient search (`patientSearch == true` when `demographicNo` is null/empty):** Matches BOTH:
       - patient-linked HL7 labs (joined via `patientLabRouting` + `demographic`, `lab_type = 'HL7'`) whose `first_name`, `last_name`, and `hin` (coalescing SQL `NULL` to `''`) match `%<value>%` so patients missing a health number or name component are included whenever that search field is blank and excluded when a non-blank value is searched; AND
       - unlinked HL7 labs (no `patientLabRouting` row with `lab_type = 'HL7'` and `demographic_no <> 0`) whose `hl7TextInfo` `first_name`, `last_name`, and `health_no` (coalescing SQL `NULL` to `''`) match `%<value>%`.
    4. **Clinic / Provider-wide (no `demographicNo`, `patientSearch == false`):** All HL7 labs matching provider, status, abnormal, date, and `acknowledgedSince` filters.
  - **Deduplication, Ordering & Paging:**
    - Deduplicate multi-provider routing rows to one row per lab using `GROUP BY info.lab_no` (aliasing `hl7TextInfo` as `info`) immediately before the outer `ORDER BY` clause (occurring once in the query, satisfying `Hl7TextInfoDaoImplOneRowPerLabUnitTest`).
    - When `searchProvider == true`, the returned routing status at index 14 reflects that provider's own routing row; when `searchProvider == false`, a lab routed to multiple providers is returned once rather than once per routing row.
    - Order newest-first by active date descending (or routing ID descending for unmatched/mixed clinic-wide views, keeping H2 execution clean on single-patient, patient-search, and labs-only provider shapes tested in `Hl7TextInfoDaoIntegrationTest`).
    - When `isPaged == true`, validate non-negative `page` and `pageSize` integers and apply paging (`offset = page * pageSize`, `limit = pageSize`).
    - Bind every filter value via JPA query parameters; never concatenate user input into SQL.

---

### 2. `ProviderLabRoutingDao` Implementation Behavior

#### 2a. Concurrency & Atomic Status Transition Methods (all `@Transactional(propagation = Propagation.MANDATORY)`)
- **`lockRoutingReport(int labNo)`** (`@NativeSql({"providerLabRoutingLock"})`):
  - Performs a parameterized, MariaDB/H2-MySQL-mode-compatible upsert into `providerLabRoutingLock` keyed on `lab_no` so the database acquires an InnoDB primary-key row lock held for the duration of the caller's outer transaction, serializing concurrent routing creation, acknowledgement, and cleanup across providers (including `"0"`) and lab types sharing `labNo`.
  - Requires an active transaction (`Propagation.MANDATORY`); fails if invoked outside a transaction.
- **`findRoutingForUpdate(int labNo, String labType, String providerNo)`:**
  - Queries matching `ProviderLabRoutingModel` records by `labNo`, `labType`, and `providerNo` using parameterized query binding and `LockModeType.PESSIMISTIC_WRITE`.
  - Refreshes each returned entity with `entityManager.refresh(row, LockModeType.PESSIMISTIC_WRITE)` so any instance already cached in the persistence context reflects committed state from a preceding transaction.
- **`transitionNewRoutingRows(int labNo, String labType, String providerNo, char status)`:**
  - If `status == 'N'`, returns `0` immediately without modifying the database.
  - Otherwise performs a parameterized bulk update changing rows matching `labNo`, `labType`, `providerNo`, and current status `'N'` to `String.valueOf(status)`, returning the exact count of rows transitioned out of `'N'`.

#### 2b. Active Finder Methods (all parameterized; zero dead methods)
- **`findAllLabRoutingByIdandType(Integer labNo, String labType)`:** Returns all `ProviderLabRoutingModel` rows matching `labNo` and `labType` across all statuses.
- **`findByLabNo(int labNo)`:** Returns a single `ProviderLabRoutingModel` matching `labNo`, or `null` if absent.
- **`findByLabNoAndLabType(int labNo, String labType)`:** Returns a single `ProviderLabRoutingModel` matching `labNo` and `labType`, or `null` if absent.
- **`findByLabNoAndLabTypeAndProviderNo(int labNo, String labType, String providerNo)`:** Returns all `ProviderLabRoutingModel` rows matching `labNo`, `labType`, and `providerNo`.
- **`findByLabNoIncludingPotentialDuplicates(int labNo)`:** Returns all `ProviderLabRoutingModel` rows matching `labNo`.
- **`findByProviderNo(String providerNo, String status)`:** Returns all `ProviderLabRoutingModel` rows matching `providerNo` and `status`.
- **`findByStatusANDLabNoType(Integer labNo, String labType, String status)`:** Returns all `ProviderLabRoutingModel` rows matching `labNo`, `labType`, and `status`.
- **`findLastRoutingIdGroupedByProviderAndCreatedByDocCreator(String docCreator)`:** Returns the maximum routing `id` per provider across `ProviderLabRoutingModel` rows linked to `Document` rows (`documentNo == labNo`) created by `docCreator`, excluding rows where `providerNo` is `null`, `"0"`, or `"-1"`.
- **`findProviderAndLabRoutingById(Integer id)`:** Returns `[Provider, ProviderLabRoutingModel]` pairs joining `Provider` (`providerNo`) to `ProviderLabRoutingModel` (`providerNo`) for routing primary key `id`.
- **`findProviderAndLabRoutingByIdAndLabType(Integer id, String labType)`:** Returns `[Provider, ProviderLabRoutingModel]` pairs joining `Provider` (`providerNo`) to `ProviderLabRoutingModel` (`providerNo`) for routing `labNo == id` and `labType`.
- **`getProviderLabRoutings(Integer labNo, String labType)`:** Returns `[Provider, ProviderLabRoutingModel]` pairs joining `Provider` (`providerNo`) to `ProviderLabRoutingModel` (`providerNo`) for `labNo` and `labType`.

#### 2c. Legacy MDS Native Queries (`@NativeSql` on routing + MDS segment tables, consumed by untouched `MDSResultsData`)
All three MDS finders MUST anchor on the routing table (`lab_type = 'MDS'`) and join `mdsMSH`, `mdsPID`, `mdsPV1`, `mdsZFR`, `mdsOBR`, and `mdsZRG` via **`LEFT JOIN`** on `segmentID = lab_no` so MDS labs missing optional segment rows are NEVER silently dropped.
- **`findMdsResultResultDataByManyThings(status, providerNo, patientLastName, patientFirstName, patientHealthNumber)`:**
  - Anchors on `providerLabRouting` (`lab_type = 'MDS'`) with `LEFT JOIN` to all six MDS segment tables.
  - Selects 12 columns in contract order (verified against untouched `MDSResultsData`): routing `lab_no`, `mdsMSH.messageConID` (accession number), routing `status`, `mdsPID.patientName`, `mdsPID.healthNumber`, `mdsPID.sex`, `MAX(mdsZFR.abnormalFlag)`, `mdsMSH.dateTime`, `mdsOBR.quantityTiming`, `mdsPV1.refDoctor`, `MIN(mdsZFR.reportFormStatus)`, and `mdsZRG.reportGroupDesc`.
  - **Grouping & Status Integrity:** Select and group by the routing table's **`lab_no`** (NEVER `mdsMSH.segmentID`, which is `NULL` when `mdsMSH` is absent) together with the routing row's non-aggregated status/identity — **NEVER wrap routing `status` in `MAX(...)`**, which would corrupt per-routing status across multiple provider assignments.
  - **Blank `mdsPID` Predicate Omission:** Filter routing `status` with parameterized `LIKE` (`%status%`) and `provider_no` with parameterized `LIKE` (`"%"` when empty/blank, otherwise `providerNo`). Apply parameterized `LIKE` predicates on `mdsPID.patientName` ONLY when `patientLastName` or `patientFirstName` is non-blank, and on `mdsPID.healthNumber` ONLY when `patientHealthNumber` is non-blank — omitting blank `mdsPID` predicates ensures `LEFT JOIN` is never collapsed into an `INNER JOIN` when `mdsPID` is absent.
- **`findMdsResultResultDataByDemographicNoAndLabNo(Integer demographicNo, Integer labNo)`:**
  - Anchors on `patientLabRouting` (`lab_type = 'MDS'`, `demographic_no = :demographicNo`, `lab_no = :labNo`) with `LEFT JOIN` to `providerLabRouting` (for index-2 routing status) and all six MDS segment tables, returning the same 12-column projection.
  - Selects and groups by the routing table's **`lab_no`** (never `mdsMSH.segmentID`) and avoids `MAX(status)` corruption.
- **`findMdsResultResultDataByDemoId(String demographicNo)`:**
  - **Strict Positive-Integer Validation:** Trim `demographicNo` and validate it strictly as a positive 32-bit decimal integer; if `null`, blank, non-numeric, or `<= 0`, return an empty list immediately (NEVER bind a raw `String` to integer column `demographic_no`).
  - Anchors on `patientLabRouting` (`lab_type = 'MDS'`, `demographic_no = :parsedDemoNo`) with `LEFT JOIN` to all six MDS segment tables, returning the 11-column projection (omitting index-2 routing status: routing `lab_no`, `mdsMSH.messageConID`, `mdsPID.patientName`, `mdsPID.healthNumber`, `mdsPID.sex`, `MAX(mdsZFR.abnormalFlag)`, `mdsMSH.dateTime`, `mdsOBR.quantityTiming`, `mdsPV1.refDoctor`, `MIN(mdsZFR.reportFormStatus)`, `mdsZRG.reportGroupDesc`), selecting and grouping by the routing table's **`lab_no`**.

---

### 3. `InboxResultsDao` Implementation Behavior (`readDocumentResults` & `populateDocumentResultsData`)

- **Delegation & Completeness Contract:**
  - `populateDocumentResultsData(...)` delegates directly to `readDocumentResults(...).requireComplete()` (which throws `IllegalStateException` from untouched `InboxDocumentResults` whenever omitted rows are non-zero).
- **Parameter Normalization & Strict `demographicNo` Parsing:**
  - Null `providerNo`, `patientFirstName`, `patientLastName`, `patientHealthNumber`, and `status` coalesce to `""`.
  - A provider filter applies unless `"-1".equals(providerNo)` (`"-1"` searches across all providers).
  - Patient-search mode applies when any of `patientFirstName`, `patientLastName`, or `patientHealthNumber` is non-empty.
  - Trim `demographicNo` and coalesce blank to `null`:
    - `null`: not restricted to a single patient.
    - `"0"`: unmatched-documents mode (`ctl_document.module_id = -1`).
    - Any other value (single-patient mode): parse strictly as a positive 32-bit decimal integer (`> 0`). **NEVER bind a raw `String` to integer column `ctl_document.module_id`** (which coerces non-numeric text to `0` on MariaDB and fails on H2). If parsing fails or yields `<= 0`, immediately return an empty `InboxDocumentResults(List.of(), 0)` without querying the database.
- **Unified Single `LEFT JOIN` Query Semantics (No Legacy Multi-Branch `UNION` Duplication):**
  - Anchor every inbox document query on `providerLabRouting` (`lab_type = 'DOC'`) with:
    - `LEFT JOIN document` matching `document.document_no = providerLabRouting.lab_no`
    - **`LEFT JOIN ctl_document` with BOTH predicates inside the `ON` clause:** `ctl_document.document_no = providerLabRouting.lab_no AND ctl_document.module = 'demographic'` (keeping `module = 'demographic'` inside the join condition isolates non-demographic `ctl_document` records without dropping unlinked documents)
    - `LEFT JOIN demographic` matching `demographic.demographic_no = ctl_document.module_id`
  - Handle all 4 filter modes through one clean parameterized query (no `mixLabsAndDocs` branching or `UNION` duplication):
    1. **Unmatched (`"0"`):** `ctl_document.module_id = -1`.
    2. **Single patient (parsed positive integer):** `ctl_document.module_id = :demographicNo` with matched `demographic` row.
    3. **Patient search:** matched `demographic` rows where `first_name`, `last_name`, and `hin` (coalescing SQL `NULL` to `''`) match `%<value>%` so patients with `NULL` HIN or name columns are never dropped when a search field is left blank.
    4. **All documents for provider / clinic:** includes both patient-linked and unmatched (`module_id = -1`) documents.
  - Group by document identifier, order deterministically by the active date column descending then `document_no` descending, and apply validated non-negative integer paging (`offset`, `pageSize`) when `isPaged == true`.
- **Date Mode Preference (`inboxDateSearchType`):**
  - Read `SystemPreferences.LAB_DISPLAY_PREFERENCE_KEYS.inboxDateSearchType` via `SystemPreferencesDao`.
  - Default `"serviceObservation"` (`document.observationdate`); when preference equals `"receivedCreated"`, use `document.contentdatetime`.
  - Apply the SAME active date column consistently across selection, date range bounds (`>= :startDate` and inclusive `<= :endDate` bound as `java.sql.Timestamp`), and ordering.
- **Deleted Document Exclusion (Pre-`LIMIT` & Omission-Free):**
  - Filter `(document.status IS NULL OR document.status <> 'D')` BEFORE applying paging `LIMIT` so a page of deleted documents never returns empty prematurely and halts inbox pagination.
  - A routing row whose `document` row is absent (`document.status IS NULL`) still reaches hydration where missing `documentDao.find(documentNo)` increments the omitted-row count on `InboxDocumentResults`.
  - If a document was soft-deleted concurrently (`document.getStatus() == 'D'`), skip it WITHOUT incrementing the omitted-row count.
- **Abnormal Filter:**
  - `isAbnormal == null`: no abnormal filter.
  - `Boolean.TRUE`: `document.abnormal = TRUE`.
  - `Boolean.FALSE`: `(document.abnormal = FALSE OR document.abnormal IS NULL)`.
- **Status & Acknowledgement Timestamp Filter:**
  - When `status` is empty: require **`providerLabRouting.status IS NOT NULL AND providerLabRouting.status <> 'X'`** so removed `'X'` routing rows never leak into active inbox lists.
  - When `status` is non-empty: require exact equality `providerLabRouting.status = :status`.
  - When `acknowledgedSince != null`: require `providerLabRouting.timestamp >= :acknowledgedSince` (bound as `java.sql.Timestamp`), strictly on the routing row and never on document dates.
- **Row-to-`LabResultData` Mapping & `java.sql.Date`-Safe Formatting:**
  - Validate the document number strictly as a positive 32-bit decimal integer; if invalid or `documentDao.find(documentNo)` returns `null`, increment the omitted-row counter and skip the row.
  - If `document.getStatus() == 'D'`, skip without incrementing the omitted-row counter.
  - Populate `LabResultData(LabResultData.DOCUMENT)` matching CARLOS inbox conventions (verified across untouched `DocumentResultsDaoImpl`, `PathnetResultsData`, `SpireResultsData`, and `Hl7textResultsData`):
    - `labType = LabResultData.DOCUMENT`, `segmentID = String.valueOf(documentNo)`.
    - `acknowledgedStatus`: routing row status when not filtered to a single patient and `!"0".equals(providerNo)`; otherwise `"U"`.
    - Matched patient (`demographic.last_name != null`): `isMatchedToPatient = true`, `patientName = lastName + ", " + firstName`, `healthNumber = hin`, `sex = sex`, and `setLabPatientId(moduleId)`. Unmatched: `isMatchedToPatient = false`, `patientName = "Not, Assigned"`, `healthNumber = ""`, `sex = ""`.
    - Defaults: `accessionNumber = ""`, `requestingClient = ""`, `priority = "----"`, `reportStatus = "F"`, `finalRes = true`, `cancelledReport = false`, `finalResultsCount = 0`.
    - Abnormal flags: `resultStatus = document.isAbnormal() ? "A" : "N"`, `abn = document.isAbnormal()`.
    - **`java.sql.Date`-Safe Document Date Formatting (CRITICAL Hibernate 7 Requirement):**
      - Hibernate 7 hydrates SQL `DATE` columns (e.g., `observationdate`) as `java.sql.Date`, whose `toInstant()` throws `UnsupportedOperationException`. NEVER call `toInstant()` directly on a `java.util.Date`! Convert safely via `((java.sql.Date) d).toLocalDate()` for date-only formatting or `Instant.ofEpochMilli(d.getTime())` for timestamps.
      - Display date resolution from the loaded `Document` entity:
        - In `"receivedCreated"` mode: use `contentdatetime` (`yyyy-MM-dd HH:mm:ss`) if non-null, otherwise fall back to `updatedatetime` (`yyyy-MM-dd`).
        - In `"serviceObservation"` mode: use `observationdate` (`yyyy-MM-dd`) if non-null, else `updatedatetime` (`yyyy-MM-dd`), else `contentdatetime` (`yyyy-MM-dd HH:mm:ss`).
        - Set `dateObj` to the chosen date value when present.
    - **Discipline, Description & `yyyy-MM-dd` `lastUpdateDate`:**
      - Populate `discipline` from the loaded `Document` entity's `doctype` (coalescing blank to `null`, never using `providerLabRouting.lab_type`).
      - Populate `description` from `document.docdesc` (coalescing blank to `null`).
      - Format `lastUpdateDate` strictly as `yyyy-MM-dd` using `java.sql.Date`-safe formatting from the loaded `Document` entity's `updatedatetime` (null/empty when `updatedatetime` is `null`).
- **Database Error Propagation:**
  - Catch `jakarta.persistence.PersistenceException` and `org.springframework.dao.DataAccessException` and rethrow an `IllegalStateException` with a generic non-PHI diagnostic message wrapping the cause (NEVER silently returning an empty list on database failure).

---

### 4. HL7 Lab Label Action (`lab/CA/ALL/createLabLabel`)

- **Strict Execution & Authorization Order (MUST run in this exact sequence before any DAO write):**
  1. **Privilege Check:** Verify `_lab` `"w"` privilege via `SecurityInfoManager#hasPrivilege(loggedInInfo, "_lab", "w", null)`. On denial, throw `SecurityException`.
  2. **POST-Only Method Guard:** Verify `"POST".equalsIgnoreCase(request.getMethod())`. For any non-POST request (`GET`, `HEAD`, etc.), set header `Allow: POST`, respond HTTP `405 Method Not Allowed`, and return `ActionSupport.NONE` BEFORE parsing `lab_no`, checking patient access, or invoking any DAO.
  3. **Positive `lab_no` Validation:** Validate `lab_no` via `LabPatientAccess.positiveIdentity(...)`. If invalid (null, zero, negative, non-numeric, or overflow), respond HTTP `400 Bad Request` and return `ActionSupport.NONE` without querying any DAO.
  4. **Patient-Lock Ownership Check:** Enforce `LabPatientAccess.requireLab` with the injected `SecurityInfoManager` and `PatientLabRoutingDao` for `(loggedInInfo, labNo, "HL7")` (ignoring caller-supplied `demographicNo`/`providerNo` parameters). If restricted, let `SecurityException` propagate without any DAO write or view forward.
  5. **AJAX Detection:** Treat the request as AJAX when `RequestNegotiation.isAjax(request)` is `true` OR the `ajaxcall` parameter is present and truthy/non-blank (ignoring blank or `"false"` values).
  6. **Blank-Label Short-Circuit BEFORE DAO:** If `label == null || label.trim().isEmpty()`, do **NOT** invoke the label service / `Hl7TextInfoDao`:
     - On AJAX requests: respond HTTP `400 Bad Request` and return `ActionSupport.NONE`.
     - On non-AJAX form posts: set request attribute `"error"` to a fixed, non-empty, non-PHI validation message and return `"complete"`.
  7. **Label Persistence & Error Handling (NEVER Emit JSON):**
     - Delegate to the `@Service` collaborator → `Hl7TextInfoDao.createUpdateLabelByLabNumber(label, labNo)`.
     - **Zero PHI Logging:** NEVER log the clinician-entered `label` text at any log level.
     - If persistence throws a `RuntimeException`: log safely without PHI; on AJAX requests respond **HTTP `500 Internal Server Error`** and return `ActionSupport.NONE`; on non-AJAX form posts set request attribute `"error"` to a fixed, non-empty, non-PHI failure message and return `"complete"`.
     - On success: on AJAX requests return empty **HTTP `200 OK`** with `ActionSupport.NONE` (**NEVER emit JSON** — prevents dormant DOM-XSS in client callers); on non-AJAX form posts return `"complete"`.

---

### 5. `DefaultGenericHandler.getMsgType()`
- Return `""` instead of `null`. Subclasses overriding `getMsgType()` continue returning their specific feed identifiers.

---

## Security & Privacy

1. **Strict Privilege, HTTP Method & Patient-Lock Enforcement (`lab/CA/ALL/createLabLabel`):**
   - `_lab` `"w"` privilege check runs FIRST, followed by POST-only HTTP `405` (`Allow: POST`, `NONE`), then positive `lab_no` validation (`400`), then `LabPatientAccess.requireLab(..., labNo, "HL7")` BEFORE blank-label validation or DAO mutation.
   - Blank labels short-circuit before hitting the DAO; AJAX persistence failures return HTTP `500`; AJAX responses never emit JSON.
2. **Zero PHI in Application Logs:**
   - Never log clinician-entered lab label text, patient names, health numbers, HL7 payloads, or document descriptions in any Batch 2 DAO, action, or service.
3. **Parameterized Queries & Strict Type Binding Only:**
   - Every JPQL and native SQL query across `Hl7TextInfoDaoImpl`, `ProviderLabRoutingDao`, and `InboxResultsDao` MUST use bound query parameters (never string concatenation of user input).
   - Never bind raw strings to integer columns (`ctl_document.module_id`, `patientLabRouting.demographic_no`); strictly parse positive 32-bit integers and short-circuit invalid inputs to empty results.
   - Validate `page` and `pageSize` as non-negative integers before applying paging.
4. **Transaction & Concurrency Safety:**
   - `lockRoutingReport`, `findRoutingForUpdate`, and `transitionNewRoutingRows` MUST enforce `Propagation.MANDATORY` so callers cannot invoke coordination locking or pessimistic reads outside an active transaction.
5. **Failure Visibility (No Silent Data Loss):**
   - `InboxResultsDao` rethrows persistence errors as `IllegalStateException`, excludes `'X'` rows on empty status, scopes `ctl_document` with `module = 'demographic'` inside the `LEFT JOIN ON` predicate, handles `java.sql.Date` without `toInstant()` crashes, and surfaces missing documents via `InboxDocumentResults`.
   - `ProviderLabRoutingDao` MDS queries use `LEFT JOIN`, project `MAX(mdsZFR.abnormalFlag)`, select/group by routing `lab_no`, omit blank `mdsPID` `LIKE` filters, and avoid `MAX(status)` corruption.

---

## Acceptance Criteria

1. **Unit, Integration & Characterization Coverage (ALL new JUnit 5 tests MUST use `should<Action>_<preposition><Condition>` BDD naming):**
   - `Batch2CharacterizationTest` passes 100% against the clean-room implementation.
   - Untouched `Hl7TextInfoDaoIntegrationTest`, `Hl7TextInfoDaoImplOneRowPerLabUnitTest`, and `PATHHL7HandlerIntegrationTest` pass 100% against the clean-room implementation.
   - Fresh JUnit 5 BDD unit and integration tests verify:
     - `Hl7TextMessageInfo`: `@Entity` / `@Table(name = "hl7TextMessageInfo")`, `getId()`, the 5 alphabetical `public` fields (`labDate_A`, `labDate_B`, `lab_no_A`, `lab_no_B`, `message`), and native query mapping via `Hl7TextInfoDaoImpl.getMatchingLabs`.
     - `Hl7TextMessageInfo2`: `@Entity` / `@Table(name = "hl7TextMessageInfo2")`, strictly `private` fields with standard getters/setters (`getId`/`setId`, `getLabDate_A`/`setLabDate_A`, `getLab_no_A`/`setLab_no_A`, `getMessage`/`setMessage`), native query mapping via `Hl7TextInfoDaoImpl.getMatchingLabsByAccessionNo`, and AssertJ `.extracting("lab_no_A")`.
     - Partial `Hl7TextInfoDaoImpl` methods: `getMatchingLabs` (Base64 UTF-8 match, non-empty accession join, `ExcellerisON` exclusion while keeping `NULL`-type feeds, ordering), `getAllLabsByLabNumberResultStatus`, `updateResultStatusByLabId`, and 16-arg `findLabAndDocsViaMagic` (15-column projection, `serviceObservation` vs `receivedCreated`, inclusive start / exclusive next-day end bounds including `java.sql.Date`, provider/status/abnormal/`acknowledgedSince` filters across all 4 patient-scope modes, `COALESCE` NULL-HIN/name search, `GROUP BY info.lab_no` once before outer `ORDER BY`, and paging).
     - `ProviderLabRoutingModel`: no-arg and 6-arg constructors (normalization parity), whitespace trimming setters, and literal comment preservation.
     - Fresh `ProviderLabRoutingDao` implementation (H2 + MariaDB):
       - **DDL Transaction Isolation Requirement:** Any `CREATE TABLE IF NOT EXISTS providerLabRoutingLock ...` DDL in integration tests MUST run inside a dedicated `TransactionTemplate` with **`TransactionDefinition.PROPAGATION_REQUIRES_NEW`** outside the test's `@Transactional` method so MariaDB implicit DDL commits do not break rollback.
       - Covers all 17 active methods, `PROVIDER_LINKING_RULES_LOCK == Integer.MIN_VALUE`, `UNCLAIMED_PROVIDER == "0"`, `LAB_TYPE.{DOC, HL7}`, `STATUS.N` (without dead status constants), and MDS `LEFT JOIN` finders (including missing `mdsMSH`/`mdsPID`, `MAX(mdsZFR.abnormalFlag)`, omitted blank `mdsPID` filters, positive-integer `demographicNo` validation, and uncorrupted routing status).
     - Fresh `InboxResultsDao` implementation (Spring bean ID `"inboxResultsDao"`, H2 + MariaDB):
       - **Persistence-Context Hydration Requirement:** Integration tests MUST call `entityManager.clear()` after `flush()` before querying so Hibernate 7 hydrates `java.sql.Date` from the database rather than returning L1-cached `java.util.Date`.
       - **Missing-Document Omission Fixture Requirement:** Persist a `ctl_document` row `("demographic", -1, <missingDocNo>)` alongside the routing row so the unified `LEFT JOIN` surfaces missing documents as omitted rows and causes `requireComplete()` to throw `IllegalStateException`.
       - Covers unmatched (`"0"`), single-patient positive-integer parsing (invalid inputs returning empty without DB coercion), `COALESCE` NULL-HIN/name inclusion, non-demographic `ctl_document` isolation, empty-status `'X'` exclusion, pre-`LIMIT` soft-deleted filtering without incrementing omitted count, `inboxDateSearchType`, `acknowledgedSince` on routing `timestamp`, `java.sql.Date`-safe display date and `yyyy-MM-dd` `lastUpdateDate` formatting, null-safe `discipline`/`description`, and `PersistenceException` → `IllegalStateException` propagation.
     - Fresh `lab/CA/ALL/createLabLabel` action & service: `_lab` `"w"` denial, non-POST → HTTP `405` + `Allow: POST` + `NONE`, invalid `lab_no` → HTTP `400` + `NONE`, locked patient owner → `SecurityException`, blank-label short-circuit before DAO (`400` AJAX / `"complete"` + `error` non-AJAX), AJAX detection via `ajaxcall` and `RequestNegotiation.isAjax(request)`, DAO failure returning HTTP `500` on AJAX and `"complete"` + `error` on non-AJAX, authorized write returning empty HTTP `200` `NONE` (never JSON) vs `"complete"`, and zero PHI label logging.
     - `RouteReportResults` public `segmentId` read/write and `DefaultGenericHandler.getMsgType()` returning `""`.
2. **Build & Policy Gates:**
   - `mvn -o test-compile` and `mvn -o compile -Pjspc` succeed with 0 errors.
   - `LabDisplayJspRegressionTest` passes without regression.
   - Checkstyle, SpotBugs, and `check_gpl2_only_compliance.py` report 0 violations on all Batch 2 files.
3. **End-to-End Browser Verification (Post-Batch / Phase C):**
   - Inbox & Lab Playwright suites (`inbox-acknowledge-per-provider`, `inbox-date-mode-counts`, `inbox-document-dates`, `inbox-document-forwarding-scope`, `inbox-failure-states`, `inbox-file-forward`, `inbox-lab-versions`, `inbox-preview-acknowledge`, `inbox-preview-boundary-resync`, `inbox-rapid-review-advance`, `inboxhub-filters`, `inboxhub-health-number-ack-today`, `native-cast-inbox-lab-dates`, `lab-acknowledge`, `lab-file-for-others`, `lab-forward-picker`, `lab-forwarding-rules`, `lab-merged-patient-routing`, `lab-version-ingestion`, `gap-records-lab-patient-link`) pass cleanly.
