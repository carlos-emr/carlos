# Clean-Room Specification — Track 1 Batch 2: Lab Routing, Inbox Document Results DAO, Lab Label Action & `DefaultGenericHandler` Safety Fix

- **Track / Batch:** Track 1, Batch 2 (Clean-Room v2 — `r2`)
- **Target Branch Baseline:** CARLOS EMR `release/2026.08` (Java 25, Struts 7, Spring 7, Hibernate 7, Tomcat 11, MariaDB/H2)
- **Architectural Standards:** `docs/architecture/mvc.md`, `docs/architecture/layer-names.md`, `docs/architecture/library-conventions.md`, `docs/architecture/dao-findall-ordering.md`, `docs/architecture/raw-jdbc-retirement.md`

---

## Scope & Purpose

Batch 2 replaces the core laboratory routing entities, DAOs, report-routing result carrier, and lab-label mutation endpoint with clean-room, `GPL-2.0-or-later`, CARLOS MVC + Java 25 implementations, plus one minimal clinical-safety fix on `DefaultGenericHandler`:

1. **HL7 Message Matching Projection Entity (`Hl7TextMessageInfo`):** Minimal Tier B JPA entity mapped by native HL7 matching queries.
2. **Provider Lab Routing Entity (`ProviderLabRoutingModel`), DAO Interface (`ProviderLabRoutingDao`), and Fresh Tier C `@Repository` Implementation:** Manages provider-to-lab/document inbox routing, concurrency coordination locking via `providerLabRoutingLock`, pessimistic row locking, atomic `NEW` status transitions, and `LEFT JOIN` MDS result lookups.
3. **Inbox Results DAO Interface (`InboxResultsDao`) and Fresh Tier C `@Repository("inboxResultsDao")` Implementation:** Queries inbox documents (unmatched, single-patient, patient-search, or clinic/provider-wide, respecting `inboxDateSearchType`, deleted-document filtering, and acknowledgement timestamps) via a unified `LEFT JOIN` query without silent omission.
4. **Report Routing Result Carrier (`RouteReportResults`):** Tier B carrier holding the routed HL7 segment ID populated during lab upload.
5. **HL7 Lab Label Mutation Endpoint (`lab/CA/ALL/createLabLabel`):** Fresh Tier C Struts 7 action + `@Service` collaborator enforcing `_lab` write privilege, POST-only HTTP `405`, positive `lab_no` validation, `LabPatientAccess` patient-lock authorization, blank-label short-circuiting, and AJAX `500`/empty-`200` vs non-AJAX `"complete"` semantics without logging PHI.
6. **Historical `OLIS_HL7` Null-Safety Fix (`DefaultGenericHandler.getMsgType()`):** Non-target minimal safety fix returning `""` instead of `null` so all unguarded `handler.getMsgType().equals(...)` callers across lab PDF rendering and lab display JSPs never throw `NullPointerException` on OSCAR 19-imported `OLIS_HL7` rows.

All Tier C replacement classes MUST use fresh, descriptive CARLOS MVC class names following `docs/architecture/layer-names.md` and carry standard CARLOS `GPL-2.0-or-later` headers. All new JUnit 5 test methods MUST follow `should<Action>_<preposition><Condition>` BDD naming.

---

## External Contracts

### 1. `Hl7TextMessageInfo` (Tier B — Minimal Active FQN, Entity Mapping & Public Fields)

- **Package & Class:** `public class io.github.carlos_emr.carlos.commn.model.Hl7TextMessageInfo extends AbstractModel<Integer> implements Serializable`
- **Database Table & Projection Columns (Tier A — table `hl7TextMessageInfo`, columns listed strictly alphabetically):**
  - Mapped as a JPA entity bound to table `hl7TextMessageInfo` and used as the native SQL result entity class by `Hl7TextInfoDaoImpl.getMatchingLabs(String)`.
  - `id` — primary key identifier (`INT`, generated identity, exposed via `getId()`)
  - `labDate_A` — observation date string for the first matched lab
  - `labDate_B` — observation date string for the second matched lab
  - `lab_no_A` — integer lab number for the first matched lab
  - `lab_no_B` — integer lab number for the second matched lab
  - `message` — raw HL7 message payload string
- **Exact Preserved Tier B Public Surface (strictly alphabetical — all 11 unused getters/setters are pruned):**
  - `public Integer getId()` (paired with private JPA `@Id` field `id`)
  - `public String labDate_A;`
  - `public String labDate_B;`
  - `public int lab_no_A;`
  - `public int lab_no_B;`
  - `public String message;`
  *(Non-target parsers `BioTestHandler` and `GDMLHandler` directly read these 5 `public` fields; zero non-target callers invoke any getters/setters other than `getId()`.)*

---

### 2. `ProviderLabRoutingModel` (Tier B — Preserved FQN & Alphabetical DDL Schema Contract)

- **Package & Class:** `public class io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel extends AbstractModel<Integer> implements Serializable`
- **Database Table & Columns (Tier A — table `providerLabRouting`, columns listed strictly alphabetically):**
  - `comment` — `TEXT DEFAULT ''` (clinical acknowledgement comment; getter returns `""` when `null` and preserves literal whitespace when non-null; setter stores literal text without trimming or case-folding)
  - `id` — `INT(10) NOT NULL AUTO_INCREMENT PRIMARY KEY` (entity primary identifier exposed via `getId()`)
  - `lab_no` — `INT(10) NOT NULL DEFAULT 0` (Java property `labNo` of type `Integer`)
  - `lab_type` — `CHAR(3) DEFAULT 'MDS'` (Java property `labType` of type `String`; normalized via `StringUtils.trimToNull`)
  - MRP demographic linkage column (default JPA column name matching the JavaBean property of `getMrpDemographicNo()` / `setMrpDemographicNo(Integer)`) — `INT NULL` (non-null marks access created solely by automatic MRP linking, `null` retains independent assignments)
  - `provider_no` — `VARCHAR(6) NOT NULL DEFAULT ''` (Java property `providerNo` of type `String`; normalized via `StringUtils.trimToEmpty`)
  - `status` — `CHAR(1) DEFAULT ''` (Java property `status` of type `String`; normalized via `StringUtils.trimToNull`)
  - `timestamp` — `TIMESTAMP` (Java property `timestamp` of type `java.util.Date`)
- **Preserved Constructors (zero-caller copy constructor is pruned):**
  - `public ProviderLabRoutingModel()`
  - `public ProviderLabRoutingModel(String providerNo, Integer labNo, String status, String comment, Date timestamp, String labType)` — MUST apply the exact same normalization rules as the setters (`trimToEmpty` on `providerNo`, `trimToNull` on `status` and `labType`, literal preservation on `comment`) for full constructor/setter parity.
- **Preserved Public Accessors (strictly alphabetical — 15 active methods):**
  - `getComment()`, `getId()`, `getLabNo()`, `getLabType()`, `getMrpDemographicNo()`, `getProviderNo()`, `getStatus()`, `getTimestamp()`
  - `setComment(String)`, `setLabNo(Integer)`, `setLabType(String)`, `setMrpDemographicNo(Integer)`, `setProviderNo(String)`, `setStatus(String)`, `setTimestamp(Date)`

---

### 3. `ProviderLabRoutingDao` (Tier B Interface) & Fresh Tier C `@Repository` Implementation

- **Package & Interface:** `public interface io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao extends AbstractDao<ProviderLabRoutingModel>`
- **Constants & Enums (declared ONLY on `ProviderLabRoutingDao`, never duplicated on the implementation class):**
  - `int PROVIDER_LINKING_RULES_LOCK = Integer.MIN_VALUE;` (exact constant value required by `ProviderLinkingRulesService`, `UserPropertyDAOImpl`, `PreventionManagerUnitTest`, and `scripts/document-fixture-allocation.test.js`)
  - `String UNCLAIMED_PROVIDER = "0";`
  - `enum LAB_TYPE { DOC, HL7 }`
  - `enum STATUS { A, D, F, N, X }` (all 5 active status codes; declaration order is not a contract)
- **Exact Active Interface Methods (17 methods, sorted strictly alphabetically; the 5 zero-caller dead methods are pruned):**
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
- **Fresh Tier C Implementation:** Implement `ProviderLabRoutingDao` extending `AbstractDaoImpl<ProviderLabRoutingModel>` in a freshly named non-`final` `@Repository @Transactional` class under `io.github.carlos_emr.carlos.commn.dao` (e.g., `JpaProviderLabRoutingDao`) with a public no-arg constructor calling `super(ProviderLabRoutingModel.class)`.
- **Coordination Lock Table (Tier A — columns listed alphabetically):**
  - Table `providerLabRoutingLock`: `lab_no` (`INT NOT NULL PRIMARY KEY`), `lastUpdateDate` (`TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP`), `lastUpdateUser` (`VARCHAR(100) NOT NULL DEFAULT 'system'`).

---

### 4. `InboxResultsDao` (Tier B Interface) & Fresh Tier C `@Repository("inboxResultsDao")` Implementation

- **Package & Interface:** `public interface io.github.carlos_emr.carlos.commn.dao.InboxResultsDao`
- **Spring Bean ID (Tier A):** The fresh Tier C implementation (e.g., `JpaInboxResultsDao`) MUST be registered under Spring bean ID **`inboxResultsDao`** (referenced by name in `LabDataController` via `SpringUtils.getBean("inboxResultsDao")`, and by type in `DmsInboxManage2Action` and `InboxManagerImpl`; wired in `applicationContext.xml` and `test-context-full.xml` in Phase C). Annotate with `@Repository("inboxResultsDao")` and inject `@PersistenceContext(unitName = "entityManagerFactory")`.
- **Exact Active Interface Methods (2 methods ONLY; all 5 zero-caller dead methods are pruned):**
  1. `List<LabResultData> populateDocumentResultsData(String providerNo, String demographicNo, String patientFirstName, String patientLastName, String patientHealthNumber, String status, boolean isPaged, Integer page, Integer pageSize, boolean mixLabsAndDocs, Boolean isAbnormal, Date startDate, Date endDate, Date acknowledgedSince);`
  2. `default InboxDocumentResults readDocumentResults(String providerNo, String demographicNo, String firstName, String lastName, String healthNumber, String status, boolean paged, Integer page, Integer pageSize, boolean mixed, Boolean abnormal, Date start, Date end, Date acknowledgedSince)` — default delegates to the 14-arg `populateDocumentResultsData(...)` with `omittedRows = 0`; the fresh implementation MUST override `readDocumentResults(...)` to return actual `InboxDocumentResults(items, omittedRows)` and implement `populateDocumentResultsData(...)` by calling `readDocumentResults(...).requireComplete()`.
- **Database Tables Queried (Tier A — listed alphabetically with columns listed alphabetically):**
  - `ctl_document`: `document_no`, `module`, `module_id`
  - `demographic`: `demographic_no`, `first_name`, `hin`, `last_name`, `sex`
  - `document`: `abnormal`, `contentdatetime`, `docdesc`, `doctype`, `document_no`, `observationdate`, `status`, `updatedatetime`
  - `providerLabRouting`: `id`, `lab_no`, `lab_type`, `provider_no`, `status`, `timestamp`

---

### 5. `RouteReportResults` (Tier B — Preserved FQN & Public Field)

- **Package & Class:** `public class io.github.carlos_emr.carlos.lab.ca.all.upload.RouteReportResults`
- **Public Field:** `public int segmentId;` (read and written directly by `MessageUploader` and HL7 upload handlers).
- **Public No-Arg Constructor:** default public constructor.

---

### 6. HL7 Lab Label Mutation Action (`lab/CA/ALL/createLabLabel`)

- **External Struts Mapping (Tier A, `struts-lab.xml`):**
  - Action name: `lab/CA/ALL/createLabLabel` (implemented by a fresh Tier C Struts 7 Pattern-2 prototype action, e.g., `UpdateLabLabel2Action`, delegating to a focused `@Service` such as `LabLabelService` under `io.github.carlos_emr.carlos.lab.*`).
  - Result `"complete"`: `/WEB-INF/jsp/lab/CA/ALL/labDisplay.jsp`.
- **Request Parameters:**
  - `lab_no`: required positive 32-bit signed integer string validated via `LabPatientAccess.positiveIdentity`.
  - `label`: clinician-supplied label string persisted on `hl7TextInfo` via `Hl7TextInfoDao.createUpdateLabelByLabNumber(label, labNo)`.
  - `accessionNum`: optional parameter retained for form compatibility.
  - `ajaxcall`: optional AJAX indicator parameter (combined with `RequestNegotiation.isAjax(request)` to detect AJAX calls reliably even when CSRFGuard appends `X-Requested-With` values).
- **Fresh Tier C Decomposition:** Follow CARLOS MVC Pattern 2 (`@Component @Scope(SCOPE_PROTOTYPE)` non-`final` action with constructor injection of `SecurityInfoManager`, `PatientLabRoutingDao`, and `LabLabelService`; `transient` fields).

---

### 7. `DefaultGenericHandler.getMsgType()` Safety Fix (Non-Target Minimal Edit)

- **File:** `src/main/java/io/github/carlos_emr/carlos/lab/ca/all/parsers/DefaultGenericHandler.java`
- **Contract Change:** `public String getMsgType()` MUST return `""` (non-null empty string) instead of `null`.
- **Constraint:** Do NOT modify `src/main/webapp/WEB-INF/jsp/lab/CA/ALL/labDisplay.jsp` in Batch 2 so `LabDisplayJspRegressionTest` remains completely unaffected.

---

## Behavioral Requirements

### 1. `ProviderLabRoutingDao` Implementation Behavior

#### 1a. Concurrency & Atomic Status Transition Methods (all `@Transactional(propagation = Propagation.MANDATORY)`)
- **`lockRoutingReport(int labNo)`** (`@NativeSql({"providerLabRoutingLock"})`):
  - Performs a parameterized, MariaDB/H2-MySQL-mode-compatible upsert into `providerLabRoutingLock` keyed on `lab_no` (inserting `lab_no` or performing a no-op primary-key update on duplicate key) so the database acquires an InnoDB primary-key row lock held for the duration of the caller's outer transaction, serializing concurrent routing creation, acknowledgement, and cleanup across providers (including `"0"`) and lab types sharing `labNo`.
  - Requires an active transaction (`Propagation.MANDATORY`); fails if invoked outside a transaction.
- **`findRoutingForUpdate(int labNo, String labType, String providerNo)`:**
  - Queries matching `ProviderLabRoutingModel` records by `labNo`, `labType`, and `providerNo` using parameterized query binding and `LockModeType.PESSIMISTIC_WRITE`.
  - Refreshes each returned entity with `entityManager.refresh(row, LockModeType.PESSIMISTIC_WRITE)` so any instance already cached in the persistence context reflects committed state from a preceding transaction.
- **`transitionNewRoutingRows(int labNo, String labType, String providerNo, char status)`:**
  - If `status == 'N'`, immediately returns `0` without running a query.
  - Otherwise performs a parameterized bulk update changing rows matching `labNo`, `labType`, `providerNo`, and current status `'N'` to `String.valueOf(status)`, returning the exact count of rows transitioned out of `'N'`.

#### 1b. Active Finder Methods (all parameterized; zero dead methods)
- **`findAllLabRoutingByIdandType(Integer labNo, String labType)`:** Returns all `ProviderLabRoutingModel` rows matching `labNo` and `labType` across all statuses.
- **`findByLabNo(int labNo)`:** Returns a single `ProviderLabRoutingModel` matching `labNo`, or `null` if none exists (`getSingleResultOrNull`).
- **`findByLabNoAndLabType(int labNo, String labType)`:** Returns a single `ProviderLabRoutingModel` matching `labNo` and `labType`, or `null` if none exists (`getSingleResultOrNull`).
- **`findByLabNoAndLabTypeAndProviderNo(int labNo, String labType, String providerNo)`:** Returns all `ProviderLabRoutingModel` rows matching `labNo`, `labType`, and `providerNo`.
- **`findByLabNoIncludingPotentialDuplicates(int labNo)`:** Returns all `ProviderLabRoutingModel` rows matching `labNo`.
- **`findByProviderNo(String providerNo, String status)`:** Returns all `ProviderLabRoutingModel` rows matching `providerNo` and `status`.
- **`findByStatusANDLabNoType(Integer labNo, String labType, String status)`:** Returns all `ProviderLabRoutingModel` rows matching `labNo`, `labType`, and `status`.
- **`findLastRoutingIdGroupedByProviderAndCreatedByDocCreator(String docCreator)`:** Returns the maximum routing `id` per provider across `ProviderLabRoutingModel` rows linked to `Document` rows (`documentNo == labNo`) created by `docCreator`, excluding rows where `providerNo` is `null`, `"0"`, or `"-1"`.
- **`findProviderAndLabRoutingById(Integer id)`:** Returns `[Provider, ProviderLabRoutingModel]` pairs joining `Provider` (`providerNo`) to `ProviderLabRoutingModel` (`providerNo`) for routing primary key `id`.
- **`findProviderAndLabRoutingByIdAndLabType(Integer id, String labType)`:** Returns `[Provider, ProviderLabRoutingModel]` pairs joining `Provider` (`providerNo`) to `ProviderLabRoutingModel` (`providerNo`) for routing `labNo == id` and `labType`.
- **`getProviderLabRoutings(Integer labNo, String labType)`:** Returns `[Provider, ProviderLabRoutingModel]` pairs joining `Provider` (`id`/`providerNo`) to `ProviderLabRoutingModel` (`providerNo`) for `labNo` and `labType`.

#### 1c. Legacy MDS Native Queries (`@NativeSql` on routing + MDS segment tables)
All three MDS finders MUST anchor on the routing table (`lab_type = 'MDS'`) and join `mdsMSH`, `mdsPID`, `mdsPV1`, `mdsZFR`, `mdsOBR`, and `mdsZRG` via **`LEFT JOIN`** on `segmentID = lab_no` so MDS labs missing optional segment rows are NEVER silently dropped.
- **`findMdsResultResultDataByManyThings(status, providerNo, patientLastName, patientFirstName, patientHealthNumber)`:**
  - Anchors on `providerLabRouting` (`lab_type = 'MDS'`) with `LEFT JOIN` to all six MDS segment tables.
  - Selects 12 columns in contract order: routing `lab_no`, `mdsMSH.messageConID` (accession number), routing `status`, `mdsPID.patientName`, `mdsPID.healthNumber`, `mdsPID.sex`, `MAX(mdsOBR.abnormalFlag)`, `mdsMSH.dateTime`, `mdsOBR.quantityTiming`, `mdsPV1.refDoctor`, `MIN(mdsZFR.reportFormStatus)`, and `mdsZRG.reportGroupDesc`.
  - **Grouping & Status Integrity:** Select and group by the routing table's **`lab_no`** (NEVER `mdsMSH.segmentID`, which is `NULL` when `mdsMSH` is missing) together with the routing row's non-aggregated status/identity — **NEVER wrap routing `status` in `MAX(...)`**, which would corrupt per-routing status across multiple provider assignments.
  - **Blank `mdsPID` Predicate Omission:** Filter routing `status` with parameterized `LIKE` (`%status%`) and `provider_no` with parameterized `LIKE` (`"%"` when empty/blank, otherwise `providerNo`). Apply parameterized `LIKE` predicates on `mdsPID.patientName` ONLY when `patientLastName` or `patientFirstName` is non-blank, and on `mdsPID.healthNumber` ONLY when `patientHealthNumber` is non-blank — omitting blank `mdsPID` predicates ensures `LEFT JOIN` is never collapsed into an `INNER JOIN` when `mdsPID` is absent.
- **`findMdsResultResultDataByDemographicNoAndLabNo(Integer demographicNo, Integer labNo)`:**
  - Anchors on `patientLabRouting` (`lab_type = 'MDS'`, `demographic_no = :demographicNo`, `lab_no = :labNo`) with `LEFT JOIN` to all six MDS segment tables (and optional routing status column matching the 12-column projection).
  - Selects and groups by the routing table's **`lab_no`** (never `mdsMSH.segmentID`) and avoids `MAX(status)` corruption.
- **`findMdsResultResultDataByDemoId(String demographicNo)`:**
  - **Strict Positive-Integer Validation:** Trim `demographicNo` and validate it strictly as a positive 32-bit decimal integer; if `null`, blank, non-numeric, or `<= 0`, return an empty list immediately (NEVER bind a raw `String` to integer column `demographic_no`).
  - Anchors on `patientLabRouting` (`lab_type = 'MDS'`, `demographic_no = :parsedDemoNo`) with `LEFT JOIN` to all six MDS segment tables, returning the 11-column projection (omitting routing status: routing `lab_no`, accession number, `patientName`, `healthNumber`, `sex`, `MAX(abnormalFlag)`, `dateTime`, `quantityTiming`, `refDoctor`, `MIN(reportFormStatus)`, `reportGroupDesc`), selecting and grouping by the routing table's **`lab_no`**.

---

### 2. `InboxResultsDao` Implementation Behavior (`readDocumentResults` & 14-arg `populateDocumentResultsData`)

- **Delegation & Completeness Contract:**
  - `populateDocumentResultsData(...)` (the single 14-arg method) delegates directly to `readDocumentResults(...).requireComplete()` (throwing `IllegalStateException("Some inbox items could not be listed")` whenever `omittedRows > 0`).
- **Parameter Normalization & Strict `demographicNo` Parsing:**
  - Null `providerNo`, `patientFirstName`, `patientLastName`, `patientHealthNumber`, and `status` coalesce to `""`.
  - `searchProvider = !"-1".equals(providerNo)` (`"-1"` searches across all providers).
  - `patientSearch = !patientFirstName.isEmpty() || !patientLastName.isEmpty() || !patientHealthNumber.isEmpty()`.
  - Normalize `demographicNo` via `StringUtils.trimToNull(demographicNo)`:
    - If `null`: not filtered to a single patient.
    - If `"0"`: unmatched-documents mode (`ctl_document.module_id = -1`).
    - Otherwise (single-patient mode): parse strictly as a positive 32-bit decimal integer (`> 0`); **NEVER fall back to binding a raw `String` to integer column `ctl_document.module_id`** (which coerces `"abc"` to `0` on MariaDB and fails with `DataConversionError` on H2!). If parsing fails or yields `<= 0`, immediately return an empty `InboxDocumentResults(List.of(), 0)` without querying the database.
- **Unified Single `LEFT JOIN` Query (Drop `else if (mixed)` and Legacy `UNION` Branches):**
  - Anchor every inbox document query on `providerLabRouting` (`lab_type = 'DOC'`) with:
    - `LEFT JOIN document` on `document.document_no = providerLabRouting.lab_no`
    - **`LEFT JOIN ctl_document` with BOTH join predicates inside the `ON` clause**: `ctl_document.document_no = providerLabRouting.lab_no AND ctl_document.module = 'demographic'` (placing `module = 'demographic'` in the `ON` clause prevents non-demographic `ctl_document` rows from contaminating patient linkage while still preserving unlinked documents!)
    - `LEFT JOIN demographic` on `demographic.demographic_no = ctl_document.module_id`
  - Do NOT branch on `else if (mixed)` or emit legacy `UNION` queries; the single unified `LEFT JOIN` query handles all 4 filter modes cleanly:
    1. **Unmatched (`"0".equals(normalizedDemographicNo)`):** filters `ctl_document.module_id = -1`.
    2. **Single patient (parsed positive integer `demographicNo`):** filters `ctl_document.module_id = :demographicNo` and matched `demographic` row.
    3. **Patient search (`patientSearch == true`):** filters matched `demographic` rows using `COALESCE(first_name, '') LIKE :firstName AND COALESCE(last_name, '') LIKE :lastName AND COALESCE(hin, '') LIKE :hin` (with `%<value>%` parameters) so uninsured, newborn, out-of-province, or imported patients with `NULL` HIN or name are NEVER silently dropped when another search box is blank.
    4. **All documents for provider / clinic:** includes both patient-linked and unmatched (`module_id = -1`) documents without dropping either group.
  - Group by document identifier, order deterministically by `<selectedDateColumn> DESC, document_no DESC`, and apply safe non-negative integer paging (`LIMIT offset, pageSize`) when `isPaged == true`.
- **Date Mode Preference (`inboxDateSearchType`):**
  - Read `SystemPreferences.LAB_DISPLAY_PREFERENCE_KEYS.inboxDateSearchType` via `SystemPreferencesDao`.
  - Default `"serviceObservation"`. If preference value equals `"receivedCreated"`, `byReceivedDate = true` and the active date column is `contentdatetime`; otherwise `byReceivedDate = false` and the active date column is `observationdate`.
  - Use the SAME selected date column consistently across `SELECT`, `WHERE` (`>= :startDate` and inclusive `<= :endDate`, bound as `java.sql.Timestamp`), and `ORDER BY`.
- **Deleted Document Exclusion (Pre-`LIMIT` & Omission-Free):**
  - Every query MUST filter `(document.status IS NULL OR document.status <> 'D')` BEFORE applying `LIMIT` so a page of deleted documents never comes back prematurely empty and halts inbox pagination.
  - A routing row whose `document` row is absent (`document.status IS NULL`) still reaches the post-query hydration loop where `documentDao.find(documentNo) == null` increments `omittedRows`.
  - If a document was soft-deleted concurrently between the native query and `documentDao.find(...)` (`document.getStatus() == 'D'`), skip it WITHOUT incrementing `omittedRows`.
- **Abnormal Filter:**
  - `isAbnormal == null`: no abnormal predicate.
  - `Boolean.TRUE`: `document.abnormal = TRUE`.
  - `Boolean.FALSE`: `(document.abnormal = FALSE OR document.abnormal IS NULL)`.
- **Status & Acknowledgement Timestamp Filter:**
  - When `status` is empty: require **`providerLabRouting.status IS NOT NULL AND providerLabRouting.status <> 'X'`** so removed/excluded `'X'` routing rows never leak into active inbox results.
  - When `status` is non-empty: require exact equality `providerLabRouting.status = :status`.
  - When `acknowledgedSince != null`: require `providerLabRouting.timestamp >= :acknowledgedSince` (bound as `java.sql.Timestamp`), strictly on the routing row and NEVER on document dates.
- **Row-to-`LabResultData` Mapping & `java.sql.Date`-Safe Formatting:**
  - Parse `documentNo` strictly as a positive decimal integer (`[1-9][0-9]{0,9}`); if invalid or `documentDao.find(documentNo)` returns `null`, increment `omittedRows` and continue.
  - If `document.getStatus() == 'D'`, continue without incrementing `omittedRows`.
  - Populate `LabResultData(LabResultData.DOCUMENT)`:
    - `labType = LabResultData.DOCUMENT`, `segmentID = String.valueOf(documentNo)`.
    - `acknowledgedStatus`: when `normalizedDemographicNo == null && !"0".equals(providerNo)` use the routing row's `status`; otherwise `"U"`.
    - `isMatchedToPatient = (lastName != null)`: when `true`, set `patientName = lastName + ", " + firstName`, `healthNumber = hin`, `sex = sex`, and `setLabPatientId(moduleId)`; when `false`, set `patientName = "Not, Assigned"`, `healthNumber = ""`, and `sex = ""`.
    - `accessionNumber = ""`, `requestingClient = ""`, `priority = "----"`, `reportStatus = "F"`, `finalRes = true`, `cancelledReport = false`, `finalResultsCount = 0`.
    - `resultStatus = document.isAbnormal() ? "A" : "N"`, `abn = document.isAbnormal()`.
    - **`java.sql.Date`-Safe Document Date Formatting (CRITICAL Hibernate 7 requirement):**
      - Hibernate 7 hydrates SQL `DATE` columns (such as `observationdate`) as `java.sql.Date`, whose `toInstant()` throws `UnsupportedOperationException`! NEVER call `date.toInstant()` directly on a `java.util.Date` field!
      - Convert `java.sql.Date` safely via `((java.sql.Date) date).toLocalDate()` (for `yyyy-MM-dd` formatting) or `Instant.ofEpochMilli(date.getTime())` (for timestamp formatting).
      - Fallback chain from the loaded `Document` entity:
        1. `selectedDate = byReceivedDate ? document.getContentdatetime() : document.getObservationdate()`.
        2. If `selectedDate != null`: format with `yyyy-MM-dd HH:mm:ss` when `byReceivedDate`, or `yyyy-MM-dd` otherwise; call `lbData.setDateObj(selectedDate)`.
        3. Else if `document.getUpdatedatetime() != null`: format with `yyyy-MM-dd`; call `lbData.setDateObj(document.getUpdatedatetime())`.
        4. Else if `document.getContentdatetime() != null`: format with `yyyy-MM-dd HH:mm:ss`; call `lbData.setDateObj(document.getContentdatetime())`.
    - **Discipline, Description & `yyyy-MM-dd` `lastUpdateDate`:**
      - `discipline = StringUtils.defaultIfBlank(document.getDoctype(), null)` (from loaded `Document` entity, never from `providerLabRouting.lab_type`).
      - `description = StringUtils.defaultIfBlank(descriptionColumnValue, null)` (from `document.docdesc`, null-safe).
      - `lastUpdateDate`: formatted strictly as `yyyy-MM-dd` using `java.sql.Date`-safe formatting from the loaded `Document` entity's `updatedatetime` (or `null`/empty when `updatedatetime` is `null`).
- **Database Error Propagation:**
  - Catch `jakarta.persistence.PersistenceException` and `org.springframework.dao.DataAccessException` and rethrow `new IllegalStateException("Could not read inbox documents", e)` (NEVER silently return an empty list on database failure).

---

### 3. HL7 Lab Label Action (`lab/CA/ALL/createLabLabel`)

- **Strict Execution & Authorization Order (MUST run in this exact sequence before any DAO write):**
  1. **Privilege Check:** Verify `_lab` `"w"` privilege via `SecurityInfoManager#hasPrivilege(loggedInInfo, "_lab", "w", null)`. If `false`, throw `SecurityException("missing required sec object (_lab)")`.
  2. **POST-Only Method Guard:** Verify `"POST".equalsIgnoreCase(request.getMethod())`. For any non-POST request (`GET`, `HEAD`, etc.), set response header `Allow: POST`, send HTTP `405 Method Not Allowed`, and return `ActionSupport.NONE` BEFORE parsing `lab_no`, calling `LabPatientAccess.requireLab`, or invoking any DAO.
  3. **Positive `lab_no` Validation:** Parse `lab_no` via `LabPatientAccess.positiveIdentity(labNo)`. If `null` (missing, zero, negative, non-numeric, or `> Integer.MAX_VALUE`), set HTTP status `400 Bad Request` and return `ActionSupport.NONE` without querying any DAO.
  4. **Patient-Lock Ownership Check:** Enforce `LabPatientAccess.requireLab` using the injected `SecurityInfoManager` and `PatientLabRoutingDao` for `(loggedInInfo, labNo, "HL7")` (ignores caller-forged `demographicNo`/`providerNo` query parameters and checks actual `PatientLabRouting` owners). If restricted, let `SecurityException` propagate without any DAO write or view forward.
  5. **AJAX Detection:** Determine AJAX mode via `(effectiveAjax != null && !"null".equalsIgnoreCase(effectiveAjax.trim())) || RequestNegotiation.isAjax(request)` so both explicit `ajaxcall` requests and `X-Requested-With` (including CSRFGuard comma-appended values) are detected accurately.
  6. **Blank-Label Short-Circuit BEFORE DAO:** If `label == null || label.trim().isEmpty()`, do **NOT** invoke `LabLabelService` / `Hl7TextInfoDao`:
     - On AJAX requests: set HTTP `400 Bad Request` and return `ActionSupport.NONE`.
     - On non-AJAX form posts: set request attribute `"error"` to a fixed, non-empty, non-PHI validation message and return `"complete"`.
  7. **Label Persistence & Error Handling (NEVER Emit JSON):**
     - Delegate to `LabLabelService` → `Hl7TextInfoDao.createUpdateLabelByLabNumber(label, labNo)`.
     - **Zero PHI Logging:** NEVER log the clinician-entered `label` text at any log level.
     - If `LabLabelService` / DAO throws a `RuntimeException`: log the failure safely without PHI; on AJAX requests set **HTTP `500 Internal Server Error`** and return `ActionSupport.NONE` (so callers checking `response.ok` detect persistence failure); on non-AJAX form posts set request attribute `"error"` to a fixed, non-empty, non-PHI failure message and return `"complete"`.
     - On success: on AJAX requests return empty **HTTP `200 OK`** with `ActionSupport.NONE` (**NEVER emit JSON** — avoids dormant DOM-XSS in legacy client script); on non-AJAX form posts return `"complete"`.

---

### 4. `DefaultGenericHandler.getMsgType()`
- Change `DefaultGenericHandler.getMsgType()` to return `""` instead of `null`. Subclasses overriding `getMsgType()` continue returning their specific message type strings (`"MEDITECH"`, `"HHSEMR"`, `"CML"`, `"Spire"`, `"ExcellerisON"`, etc.).

---

## Security & Privacy

1. **Strict Privilege, HTTP Method & Patient-Lock Enforcement (`lab/CA/ALL/createLabLabel`):**
   - `_lab` `"w"` privilege check runs FIRST, followed immediately by POST-only HTTP `405` (`Allow: POST`, `NONE`), then positive `lab_no` validation (`400`), then `LabPatientAccess.requireLab(..., labNo, "HL7")` BEFORE any label validation or DAO write.
   - Blank labels short-circuit before hitting the DAO; AJAX persistence failures return HTTP `500` rather than falsely succeeding with HTTP `200`; AJAX responses never emit JSON.
2. **Zero PHI in Application Logs:**
   - Never log clinician-entered lab label text in the `lab/CA/ALL/createLabLabel` action or service.
   - Never log patient names, health numbers, or document descriptions in `InboxResultsDao` or `ProviderLabRoutingDao`.
3. **Parameterized Queries & Strict Type Binding Only:**
   - Every JPQL and native SQL query in `ProviderLabRoutingDao` and `InboxResultsDao` MUST use bound parameters (never concatenating user inputs).
   - Never bind raw strings to integer columns (`ctl_document.module_id`, `patientLabRouting.demographic_no`); strictly parse positive 32-bit integers and short-circuit invalid inputs to empty results.
   - Validate `page` and `pageSize` as non-negative integers before applying paging.
4. **Transaction & Concurrency Safety:**
   - `lockRoutingReport`, `findRoutingForUpdate`, and `transitionNewRoutingRows` MUST enforce `Propagation.MANDATORY` so callers cannot accidentally invoke coordination locking or pessimistic row reads outside an active transaction.
5. **Failure Visibility (No Silent Data Loss):**
   - `InboxResultsDao` MUST rethrow persistence errors as `IllegalStateException`, exclude `'X'` rows on empty status, use `LEFT JOIN ctl_document ... AND module = 'demographic'`, handle `java.sql.Date` without `toInstant()` crashes, and expose unresolvable rows via `InboxDocumentResults.omittedRows`.
   - `ProviderLabRoutingDao` MDS queries MUST use `LEFT JOIN`, select/group by routing `lab_no`, omit blank `mdsPID` `LIKE` filters, and avoid `MAX(status)` corruption.

---

## Acceptance Criteria

1. **Unit, Integration & Characterization Coverage (ALL new JUnit 5 tests MUST use `should<Action>_<preposition><Condition>` BDD naming):**
   - `Batch2CharacterizationTest` passes 100% against the clean-room implementation.
   - Fresh JUnit 5 BDD unit and integration tests (strictly matching `^should[A-Z][A-Za-z0-9]*_[a-z][A-Za-z0-9]*$`) verify:
     - `Hl7TextMessageInfo`: `@Entity` / `@Table(name = "hl7TextMessageInfo")`, `getId()`, the 5 alphabetical `public` fields (`labDate_A`, `labDate_B`, `lab_no_A`, `lab_no_B`, `message`), and native query mapping via `Hl7TextInfoDaoImpl.getMatchingLabs`.
     - `ProviderLabRoutingModel`: no-arg and 6-arg constructors (including 6-arg normalization parity), `trimToEmpty`/`trimToNull` setters, and literal comment preservation (`getComment()` returns `""` on `null`, preserves leading/trailing whitespace when non-null).
     - Fresh `ProviderLabRoutingDao` implementation (H2 + MariaDB):
       - **DDL Transaction Isolation Requirement:** Any `CREATE TABLE IF NOT EXISTS providerLabRoutingLock ...` DDL in integration tests MUST execute inside a dedicated `TransactionTemplate` with **`TransactionDefinition.PROPAGATION_REQUIRES_NEW`** outside the test's `@Transactional` method so MariaDB implicit DDL commits do not break test transaction rollback.
       - Covers all **17** active methods: `lockRoutingReport` (`Propagation.MANDATORY`), `findRoutingForUpdate` (pessimistic write lock + refresh), `transitionNewRoutingRows` (atomic `'N'`-only transition returning exact count, `0` for `'N'`), all remaining finders, and MDS `LEFT JOIN` finders (including missing `mdsMSH`/`mdsPID` rows, omitted blank `mdsPID` `LIKE` filters, positive-integer `demographicNo` validation, and non-corrupted routing status), plus `PROVIDER_LINKING_RULES_LOCK == Integer.MIN_VALUE`, `UNCLAIMED_PROVIDER == "0"`, and `LAB_TYPE`/`STATUS` enums on `ProviderLabRoutingDao`.
     - Fresh `InboxResultsDao` implementation (Spring bean ID `"inboxResultsDao"`, H2 + MariaDB):
       - **Persistence-Context Hydration Requirement:** Integration tests MUST call **`entityManager.clear()`** after `flush()` before querying so Hibernate 7 hydrates `java.sql.Date` from the database rather than returning L1-cached `java.util.Date` (proving `java.sql.Date`-safe formatting!).
       - **Missing-Document Omission Fixture Requirement:** The missing-document omission test MUST persist a `ctl_document` row linked to `("demographic", -1, <missingDocNo>)` alongside the routing row so the unified `LEFT JOIN ctl_document ... AND module = 'demographic'` query exercises genuine unmatched linkage while surfacing missing `document` rows as `omittedRows++` and causing `requireComplete()` to throw `IllegalStateException`.
       - Covers unmatched (`"0"`), single-patient positive-integer parsing (and invalid/blank/non-numeric `demographicNo` returning empty results without DB coercion), `COALESCE` NULL-HIN/NULL-name search inclusion, non-demographic `ctl_document` module isolation, empty-status `'X'` exclusion, pre-`LIMIT` deleted-document filtering without incrementing `omittedRows`, `inboxDateSearchType` (`"receivedCreated"` vs `"serviceObservation"`), `acknowledgedSince` filtering on routing `timestamp`, `java.sql.Timestamp` binding, `java.sql.Date`-safe document date fallback chain (`selectedDate` → `updatedatetime` → `contentdatetime`), `yyyy-MM-dd` `lastUpdateDate`, null-safe `discipline`/`description`, and `PersistenceException` → `IllegalStateException` propagation.
     - Fresh `lab/CA/ALL/createLabLabel` action & service: `_lab` `"w"` denial before method/parsing/DAO, non-POST (`GET`/`HEAD`) → HTTP `405` + `Allow: POST` + `NONE` before `requireLab`/DAO, invalid `lab_no` → HTTP `400` + `NONE`, locked patient owner → `SecurityException` before DAO write, blank-label short-circuit BEFORE DAO (separate tests for blank label vs non-blank DAO failure; `400` AJAX / `"complete"` + `error` non-AJAX), AJAX detection via both `ajaxcall` and `RequestNegotiation.isAjax(request)`, DAO failure returning HTTP `500` on AJAX and `"complete"` + `error` on non-AJAX, authorized write returning empty HTTP `200` `NONE` (AJAX, never JSON) vs `"complete"` (non-AJAX), and zero PHI label logging.
     - `RouteReportResults` public `segmentId` field read/write.
     - `DefaultGenericHandler.getMsgType()` returns `""` (never `null`), preventing NPE on `.equals(...)`.
2. **Build & Policy Gates:**
   - `mvn -o test-compile` and `mvn -o compile -Pjspc` succeed with 0 errors.
   - `LabDisplayJspRegressionTest` passes without regression.
   - Checkstyle, SpotBugs, and `check_gpl2_only_compliance.py` report 0 violations on all Batch 2 files.
3. **End-to-End Browser Verification (Post-Batch / Phase C):**
   - Inbox & Lab Playwright suites (`inbox-acknowledge-per-provider`, `inbox-date-mode-counts`, `inbox-document-dates`, `inbox-document-forwarding-scope`, `inbox-failure-states`, `inbox-file-forward`, `inbox-lab-versions`, `inbox-preview-acknowledge`, `inbox-preview-boundary-resync`, `inbox-rapid-review-advance`, `inboxhub-filters`, `inboxhub-health-number-ack-today`, `native-cast-inbox-lab-dates`, `lab-acknowledge`, `lab-file-for-others`, `lab-forward-picker`, `lab-forwarding-rules`, `lab-merged-patient-routing`, `lab-version-ingestion`, `gap-records-lab-patient-link`) pass cleanly.
