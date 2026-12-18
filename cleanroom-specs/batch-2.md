# Clean-Room Specification — Track 1 Batch 2: Lab Routing, Inbox Document Results DAO, Lab Label Action & `DefaultGenericHandler` Safety Fix

- **Track / Batch:** Track 1, Batch 2 (Clean-Room v2)
- **Target Branch Baseline:** CARLOS EMR `release/2026.08` (Java 25, Struts 7, Spring 7, Hibernate 7, Tomcat 11, MariaDB/H2)
- **Architectural Standards:** `docs/architecture/mvc.md`, `docs/architecture/layer-names.md`, `docs/architecture/library-conventions.md`, `docs/architecture/dao-findall-ordering.md`, `docs/architecture/raw-jdbc-retirement.md`

---

## Scope & Purpose

Batch 2 replaces the core laboratory routing entities, DAOs, report-routing result carrier, and lab-label update endpoint with clean-room, `GPL-2.0-or-later`, CARLOS MVC + Java 25 implementations, plus one minimal clinical-safety fix on `DefaultGenericHandler`:

1. **HL7 Message Matching Projection Entity (`Hl7TextMessageInfo`):** Tier B JPA entity mapped by native HL7 matching queries.
2. **Provider Lab Routing Entity (`ProviderLabRoutingModel`), DAO Interface (`ProviderLabRoutingDao`), and Fresh Tier C `@Repository` Implementation:** Manages provider-to-lab/document inbox routing, concurrency coordination locking via `providerLabRoutingLock`, pessimistic row locking, and atomic `NEW` status transitions.
3. **Inbox Results DAO Interface (`InboxResultsDao`) and Fresh Tier C `@Repository("inboxResultsDao")` Implementation:** Queries inbox documents (mixed or separate from labs, by patient/unmatched/search/all, respecting `inboxDateSearchType`, deleted-document filtering, and acknowledgement timestamps), checks provider delivery, and retrieves consultation HL7 lab attachments.
4. **Report Routing Result Carrier (`RouteReportResults`):** Tier B carrier holding the routed HL7 segment ID populated during lab upload.
5. **HL7 Lab Label Mutation Endpoint (`lab/CA/ALL/createLabLabel`):** Fresh Tier C Struts 7 action + `@Service` collaborator enforcing `_lab` write privilege and `LabPatientAccess` patient-lock authorization without logging PHI.
6. **Historical `OLIS_HL7` Null-Safety Fix (`DefaultGenericHandler.getMsgType()`):** Non-target minimal safety fix returning `""` instead of `null` so all 30+ unguarded `handler.getMsgType().equals(...)` callers across lab PDF rendering and lab display JSPs never throw `NullPointerException` on OSCAR 19-imported `OLIS_HL7` rows.

All Tier C replacement classes MUST use fresh, descriptive CARLOS MVC class names following `docs/architecture/layer-names.md` and carry standard CARLOS `GPL-2.0-or-later` headers.

---

## External Contracts

### 1. `Hl7TextMessageInfo` (Tier B — Preserved FQN, Entity Mapping & Public Fields)

- **Package & Class:** `public class io.github.carlos_emr.carlos.commn.model.Hl7TextMessageInfo extends AbstractModel<Integer> implements Serializable`
- **JPA Mapping (Tier A):**
  - `@Entity`, `@Table(name = "hl7TextMessageInfo")`
  - Used as the result entity class in native SQL (`SELECT a.lab_no as id, m2.message, a.lab_no AS lab_no_A, b.lab_no AS lab_no_B, a.obr_date as labDate_A, b.obr_date as labDate_B ...`) by `Hl7TextInfoDaoImpl.getMatchingLabs(String)`.
- **Preserved Public Fields & Accessors (exact names required by native SQL mapping and external HL7 parsers):**
  - `@Id @GeneratedValue(strategy = GenerationType.IDENTITY) private Integer id;` with `getId()` / `setId(Integer)`
  - `public String message;` with `getMessage()` / `setMessage(String)`
  - `public int lab_no_A;` with `getLab_no_A()` / `setLab_no_A(int)`
  - `public int lab_no_B;` with `getLab_no_B()` / `setLab_no_B(int)`
  - `public String labDate_A;` with `getLabDate_A()` / `setLabDate_A(String)`
  - `public String labDate_B;` with `getLabDate_B()` / `setLabDate_B(String)`

---

### 2. `ProviderLabRoutingModel` (Tier B — Preserved FQN & JPA Mapping)

- **Package & Class:** `public class io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel extends AbstractModel<Integer> implements Serializable`
- **Database Table & Columns (Tier A — `providerLabRouting`):**
  - `@Entity`, `@Table(name = "providerLabRouting")`
  - `id`: `@Id @GeneratedValue(strategy = GenerationType.IDENTITY)` (`INT(10) AUTO_INCREMENT PK`)
  - `providerNo`: `@Column(name = "provider_no")` (`VARCHAR(6) NOT NULL DEFAULT ''`)
  - `labNo`: `@Column(name = "lab_no")` (`INT(10) NOT NULL DEFAULT 0`)
  - `status`: `@Column(name = "status")` (`CHAR(1) DEFAULT ''`)
  - `comment`: `@Column(name = "comment", columnDefinition = "TEXT")` (`TEXT DEFAULT ''`)
  - `timestamp`: `@Column(name = "timestamp") @Temporal(TemporalType.TIMESTAMP)` (`TIMESTAMP`)
  - `labType`: `@Column(name = "lab_type")` (`CHAR(3) DEFAULT 'MDS'`)
  - `mrpDemographicNo`: `private Integer mrpDemographicNo;` (column `mrpDemographicNo INT NULL`; non-null marks access created solely by automatic MRP linking, `null` retains independent assignments)
- **Constructors:**
  - `public ProviderLabRoutingModel()`
  - `public ProviderLabRoutingModel(String providerNo, Integer labNo, String status, String comment, Date timestamp, String labType)`
  - `public ProviderLabRoutingModel(ProviderLabRoutingModel other)` (copy constructor copying `id`, `mrpDemographicNo`, `providerNo`, `labNo`, `status`, `comment`, `timestamp`, `labType`)
- **Accessor Semantics:**
  - `getId()` returns `id`.
  - `setProviderNo(String)` normalizes via `StringUtils.trimToEmpty(providerNo)`.
  - `setStatus(String)` normalizes via `StringUtils.trimToNull(status)`.
  - `setLabType(String)` normalizes via `StringUtils.trimToNull(labType)`.
  - `getComment()` returns `""` when `comment` is `null`, otherwise returns literal `comment`.
  - `setComment(String)` stores literal text without trimming or case-folding (clinical acknowledgement comments preserve intentional whitespace).
  - Standard getters/setters for `labNo`, `timestamp`, `mrpDemographicNo`.

---

### 3. `ProviderLabRoutingDao` (Tier B Interface) & Fresh Tier C `@Repository` Implementation

- **Package & Interface:** `public interface io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao extends AbstractDao<ProviderLabRoutingModel>`
- **Constants & Enums (declared ONLY on `ProviderLabRoutingDao`, never duplicated on the implementation class):**
  - `int PROVIDER_LINKING_RULES_LOCK = Integer.MIN_VALUE;` (exact constant value required by `ProviderLinkingRulesService`, `UserPropertyDAOImpl`, `PreventionManagerUnitTest`, and `scripts/document-fixture-allocation.test.js`)
  - `String UNCLAIMED_PROVIDER = "0";`
  - `enum LAB_TYPE { DOC, HL7 }`
  - `enum STATUS { X, N, A, D, F }`
- **Exact Interface Methods:**
  1. `int transitionNewRoutingRows(int labNo, String labType, String providerNo, char status);`
  2. `void lockRoutingReport(int labNo);`
  3. `List<ProviderLabRoutingModel> findRoutingForUpdate(int labNo, String labType, String providerNo);`
  4. `List<ProviderLabRoutingModel> findByLabNoAndLabTypeAndProviderNo(int labNo, String labType, String providerNo);`
  5. `List<ProviderLabRoutingModel> getProviderLabRoutingDocuments(Integer labNo);`
  6. `List<ProviderLabRoutingModel> getProviderLabRoutingForLabProviderType(Integer labNo, String providerNo, String labType);`
  7. `List<ProviderLabRoutingModel> getProviderLabRoutingForLabAndType(Integer labNo, String labType);`
  8. `List<ProviderLabRoutingModel> findAllLabRoutingByIdandType(Integer labNo, String labType);`
  9. `void updateStatus(Integer labNo, String labType);`
  10. `ProviderLabRoutingModel findByLabNo(int labNo);`
  11. `List<ProviderLabRoutingModel> findByLabNoIncludingPotentialDuplicates(int labNo);`
  12. `ProviderLabRoutingModel findByLabNoAndLabType(int labNo, String labType);`
  13. `List<Object[]> getProviderLabRoutings(Integer labNo, String labType);`
  14. `List<ProviderLabRoutingModel> findByStatusANDLabNoType(Integer labNo, String labType, String status);`
  15. `List<ProviderLabRoutingModel> findByProviderNo(String providerNo, String status);`
  16. `List<ProviderLabRoutingModel> findByLabNoTypeAndStatus(int labId, String labType, String status);`
  17. `List<Integer> findLastRoutingIdGroupedByProviderAndCreatedByDocCreator(String docCreator);`
  18. `List<Object[]> findProviderAndLabRoutingById(Integer id);`
  19. `List<Object[]> findMdsResultResultDataByManyThings(String status, String providerNo, String patientLastName, String patientFirstName, String patientHealthNumber);`
  20. `List<Object[]> findMdsResultResultDataByDemographicNoAndLabNo(Integer demographicNo, Integer labNo);`
  21. `List<Object[]> findMdsResultResultDataByDemoId(String demographicNo);`
  22. `List<Object[]> findProviderAndLabRoutingByIdAndLabType(Integer id, String labType);`
- **Fresh Tier C Implementation:** Implement `ProviderLabRoutingDao` extending `AbstractDaoImpl<ProviderLabRoutingModel>` in a freshly named `@Repository @Transactional` class under `io.github.carlos_emr.carlos.commn.dao` (e.g., `JpaProviderLabRoutingDao`).
- **Coordination Lock Table (Tier A):** `providerLabRoutingLock (lab_no INT NOT NULL PRIMARY KEY, lastUpdateUser VARCHAR(100) NOT NULL DEFAULT 'system', lastUpdateDate TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP)`.

---

### 4. `InboxResultsDao` (Tier B Interface) & Fresh Tier C `@Repository("inboxResultsDao")` Implementation

- **Package & Interface:** `public interface io.github.carlos_emr.carlos.commn.dao.InboxResultsDao`
- **Spring Bean ID (Tier A):** The fresh Tier C implementation MUST be registered under Spring bean ID **`inboxResultsDao`** (referenced by name in `LabDataController` via `SpringUtils.getBean("inboxResultsDao")`, and by type in `DmsInboxManage2Action` and `InboxManagerImpl`; wired in `applicationContext.xml` and `test-context-full.xml` in Phase C). Annotate with `@Repository("inboxResultsDao")` and inject `@PersistenceContext(unitName = "entityManagerFactory")`.
- **Exact Interface Methods:**
  1. `ArrayList populateHL7ResultsData(String demographicNo, String consultationId, boolean attached);`
  2. `boolean isSentToProvider(String docNo, String providerNo);`
  3. `ArrayList populateDocumentResultsData(String providerNo, String demographicNo, String patientFirstName, String patientLastName, String patientHealthNumber, String status);`
  4. `ArrayList<LabResultData> populateDocumentResultsData(String providerNo, String demographicNo, String patientFirstName, String patientLastName, String patientHealthNumber, String status, boolean isPaged, Integer page, Integer pageSize, boolean mixLabsAndDocs, Boolean isAbnormal);`
  5. `ArrayList<LabResultData> populateDocumentResultsData(String providerNo, String demographicNo, String patientFirstName, String patientLastName, String patientHealthNumber, String status, boolean isPaged, Integer page, Integer pageSize, boolean mixLabsAndDocs, Boolean isAbnormal, Date startDate, Date endDate);`
  6. `List<LabResultData> populateDocumentResultsData(String providerNo, String demographicNo, String patientFirstName, String patientLastName, String patientHealthNumber, String status, boolean isPaged, Integer page, Integer pageSize, boolean mixLabsAndDocs, Boolean isAbnormal, Date startDate, Date endDate, Date acknowledgedSince);`
  7. `default InboxDocumentResults readDocumentResults(String providerNo, String demographicNo, String firstName, String lastName, String healthNumber, String status, boolean paged, Integer page, Integer pageSize, boolean mixed, Boolean abnormal, Date start, Date end, Date acknowledgedSince)` — default delegates to `populateDocumentResultsData(..., acknowledgedSince)` with `omittedRows = 0`; the fresh implementation MUST override `readDocumentResults(...)` to return actual `InboxDocumentResults(items, omittedRows)` and implement `populateDocumentResultsData(...)` by calling `readDocumentResults(...).requireComplete()`.
- **Database Tables Queried (Tier A):**
  - `document` (`document_no`, `doctype`, `docdesc`, `observationdate`, `contentdatetime`, `updatedatetime`, `abnormal`, `status`)
  - `providerLabRouting` (`id`, `provider_no`, `lab_no`, `status`, `lab_type`, `timestamp`)
  - `ctl_document` (`document_no`, `module_id`)
  - `demographic` (`demographic_no`, `first_name`, `last_name`, `hin`, `sex`)
  - `patientLabRouting` (`id`, `demographic_no`, `lab_no`, `lab_type`)
  - `hl7TextInfo` (`lab_no`, `label`, `obr_date`, `discipline`, `accessionNum`, `final_result_count`, `result_status`)
  - `consultdocs` (`document_no`, `requestId`, `doctype`, `deleted`)

---

### 5. `RouteReportResults` (Tier B — Preserved FQN & Public Field)

- **Package & Class:** `public class io.github.carlos_emr.carlos.lab.ca.all.upload.RouteReportResults`
- **Public Field:** `public int segmentId;` (read and written directly by `MessageUploader` and HL7 upload handlers).
- **Public No-Arg Constructor:** default public constructor.

---

### 6. HL7 Lab Label Mutation Action (`lab/CA/ALL/createLabLabel`)

- **External Struts Mapping (Tier A, `struts-lab.xml`):**
  - Action name: `lab/CA/ALL/createLabLabel`
  - Result `"complete"`: `/WEB-INF/jsp/lab/CA/ALL/labDisplay.jsp`
- **Request Parameters (bound via `@StrutsParameter` setters or request parameters):**
  - `lab_no` (required positive 32-bit signed integer string validated via `LabPatientAccess.positiveIdentity`)
  - `label` (string label to store on `hl7TextInfo` via `Hl7TextInfoDao.createUpdateLabelByLabNumber(label, labNo)`)
  - `accessionNum` (optional bound parameter, retained for form compatibility)
  - `ajaxcall` (query/form parameter; when non-null and not `"null"` case-insensitively, return `null` / `ActionSupport.NONE` without forwarding; otherwise return `"complete"`)
- **Fresh Tier C Decomposition:** Implement a thin Struts 7 `*2Action` delegating to a focused `@Service` (e.g., `LabLabelService`) under `io.github.carlos_emr.carlos.lab.*`. Keep Struts 7 DI rules (`docs/architecture/mvc.md`).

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
  - Executes `INSERT INTO providerLabRoutingLock (lab_no) VALUES (?1) ON DUPLICATE KEY UPDATE lab_no = VALUES(lab_no)` with parameter `labNo`.
  - Acquires an InnoDB primary-key row lock held for the duration of the caller's outer transaction, serializing concurrent routing creation/acknowledgement/cleanup across providers (including `"0"`) and lab types sharing `labNo`.
  - Requires an active transaction (`Propagation.MANDATORY`); fails if invoked outside a transaction.
- **`findRoutingForUpdate(int labNo, String labType, String providerNo)`:**
  - Executes parameterized JPQL selecting `ProviderLabRoutingModel x WHERE x.labNo = ?1 AND x.labType = ?2 AND x.providerNo = ?3` with `LockModeType.PESSIMISTIC_WRITE`.
  - Iterates over returned entities and calls `entityManager.refresh(row, LockModeType.PESSIMISTIC_WRITE)` so any entity already cached in the persistence context reflects committed state from a preceding transaction.
- **`transitionNewRoutingRows(int labNo, String labType, String providerNo, char status)`:**
  - If `status == 'N'`, immediately returns `0` without running a query.
  - Otherwise executes bulk JPQL `UPDATE ProviderLabRoutingModel x SET x.status = ?4 WHERE x.labNo = ?1 AND x.labType = ?2 AND x.providerNo = ?3 AND x.status = 'N'` (binding `String.valueOf(status)` to `?4`) and returns the exact count of rows transitioned out of `'N'`.

#### 1b. Query & Update Methods
- **`findByLabNoAndLabTypeAndProviderNo(int labNo, String labType, String providerNo)`:** JPQL filtering `labNo`, `labType`, `providerNo`; returns `List<ProviderLabRoutingModel>`.
- **`getProviderLabRoutingDocuments(Integer labNo)`:** JPQL filtering `labNo = ?1 AND labType = 'DOC'`.
- **`getProviderLabRoutingForLabProviderType(Integer labNo, String providerNo, String labType)`:** JPQL filtering `labNo`, `labType`, `providerNo`.
- **`getProviderLabRoutingForLabAndType(Integer labNo, String labType)`:** JPQL filtering `labNo = ?1 AND labType = ?2 AND status = 'N'` (note: specifically NEW status `'N'`!).
- **`findAllLabRoutingByIdandType(Integer labNo, String labType)`:** JPQL filtering `labNo = ?1 AND labType = ?2` (all statuses).
- **`updateStatus(Integer labNo, String labType)`:** Bulk JPQL `UPDATE ProviderLabRoutingModel x SET x.status = 'N' WHERE x.labNo = ?1 AND x.labType = ?2`.
- **`findByLabNo(int labNo)`:** JPQL filtering `labNo = ?1`, returning single result or `null` via `getSingleResultOrNull`.
- **`findByLabNoIncludingPotentialDuplicates(int labNo)`:** JPQL filtering `labNo = ?1`, returning all matching rows as `List<ProviderLabRoutingModel>`.
- **`findByLabNoAndLabType(int labNo, String labType)`:** JPQL filtering `labNo = ?1 AND labType = ?2`, returning single result or `null` via `getSingleResultOrNull`.
- **`getProviderLabRoutings(Integer labNo, String labType)`:** JPQL `SELECT p, r FROM Provider p, ProviderLabRoutingModel r WHERE p.id = r.providerNo AND r.labNo = ?1 AND r.labType = ?2`, returning `List<Object[]>` of `[Provider, ProviderLabRoutingModel]` pairs.
- **`findByStatusANDLabNoType(Integer labNo, String labType, String status)`:** JPQL filtering `labNo`, `labType`, `status`.
- **`findByProviderNo(String providerNo, String status)`:** JPQL filtering `providerNo`, `status`.
- **`findByLabNoTypeAndStatus(int labId, String labType, String status)`:** JPQL filtering `labNo`, `status`, `labType`.
- **`findLastRoutingIdGroupedByProviderAndCreatedByDocCreator(String docCreator)`:** JPQL `SELECT MAX(r.id) FROM ProviderLabRoutingModel r, Document d WHERE d.documentNo = r.labNo AND d.doccreator = :docCreator AND r.providerNo != '0' AND r.providerNo != '-1' AND r.providerNo IS NOT NULL GROUP BY r.providerNo`.
- **`findProviderAndLabRoutingById(Integer id)`:** JPQL `SELECT p, r FROM Provider p, ProviderLabRoutingModel r WHERE p.providerNo = r.providerNo AND r.id = ?1`.
- **`findProviderAndLabRoutingByIdAndLabType(Integer id, String labType)`:** JPQL `SELECT p, r FROM Provider p, ProviderLabRoutingModel r WHERE p.providerNo = r.providerNo AND r.labNo = ?1 AND r.labType = ?2`.
- **Legacy MDS Native Queries** (`@NativeSql({"providerLabRouting", "mdsMSH", "mdsPID", "mdsPV1", "mdsZFR", "mdsOBR", "mdsZRG"})`):
  - **`findMdsResultResultDataByManyThings(status, providerNo, patientLastName, patientFirstName, patientHealthNumber)`:** Joins `providerLabRouting` (`lab_type = 'MDS'`) with `mdsMSH`, `mdsPID`, `mdsPV1`, `mdsZFR`, `mdsOBR`, `mdsZRG` on `segmentID = lab_no`, selecting 12 columns (`segmentID`, `messageConID AS accessionNum`, `providerLabRouting.status`, `patientName`, `healthNumber`, `sex`, `MAX(abnormalFlag)`, `dateTime`, `quantityTiming`, `refDoctor`, `MIN(reportFormStatus)`, `reportGroupDesc`), parameterized `LIKE` filters (`%status%`, `""`→`"%"` else `providerNo`, `lastName + "%^" + firstName + "%^%"`, `%healthNumber%`), `GROUP BY mdsMSH.segmentID`.
  - **`findMdsResultResultDataByDemographicNoAndLabNo(demographicNo, labNo)`:** Same 12 columns joined from `patientLabRouting` (`lab_type = 'MDS'`, `demographic_no = ?1`, `mdsMSH.segmentID = ?2`), `GROUP BY mdsMSH.segmentID`.
  - **`findMdsResultResultDataByDemoId(demographicNo)`:** 11 columns (omitting `providerLabRouting.status`: `segmentID`, `accessionNum`, `patientName`, `healthNumber`, `sex`, `MAX(abnormalFlag)`, `dateTime`, `quantityTiming`, `refDoctor`, `MIN(reportFormStatus)`, `reportGroupDesc`) from `patientLabRouting` (`lab_type = 'MDS'`, `demographic_no = ?1`), `GROUP BY mdsMSH.segmentID`.

### 2. `InboxResultsDao` Implementation Behavior

#### 2a. `populateHL7ResultsData(String demographicNo, String consultationId, boolean attached)`
- Queries `consultdocs` joined with `patientLabRouting` where `consultdocs.requestId = ?1`, `consultdocs.doctype = 'L'`, and `consultdocs.deleted IS NULL`, ordered by `consultdocs.document_no` to determine the set of attached `patientLabRouting.id` values.
- Queries `hl7TextInfo` joined with `patientLabRouting` (`lab_type = 'HL7'`, `demographic_no = ?1`, grouped by `hl7.lab_no`, ordered by `DATE(hl7.obr_date) DESC`), selecting `label`, `lab_no`, `obr_date`, `discipline`, `accessionNum`, `final_result_count`, `patientLabRouting.id`.
- Populates `LabResultData(LabResultData.HL7TEXT)` fields (`segmentID`, `labPatientId`, `dateTime`, `discipline`, `accessionNumber`, `finalResultsCount`, `label`) and returns only attached items when `attached == true`, or only unattached items when `attached == false`.
- Handles numeric/string SQL driver column types cleanly (`toString()` / `Number.intValue()` as appropriate) and returns an empty `ArrayList` on error (logging without PHI).

#### 2b. `isSentToProvider(String docNo, String providerNo)`
- Returns `false` if either argument is `null`, or if `docNo.trim()` cannot be parsed as an integer, or on error.
- Queries `providerLabRouting` with parameterized `lab_type = 'DOC'`, `lab_no = ?1`, `provider_no = ?2` (trimmed). Returns `true` iff at least one row exists.

#### 2c. `readDocumentResults(...)` and `populateDocumentResultsData(...)` Overloads
- All `populateDocumentResultsData(...)` overloads delegate cleanly to the full overload, which calls `readDocumentResults(...).requireComplete()` (throwing `IllegalStateException("Some inbox items could not be listed")` if `omittedRows > 0`).
- **Parameter Normalization:**
  - Null `providerNo`, `patientFirstName`, `patientLastName`, `patientHealthNumber`, `status` coalesce to `""`.
  - `searchProvider = !"-1".equals(providerNo)` (`"-1"` means all providers).
  - `patientSearch = !patientFirstName.isEmpty() || !patientLastName.isEmpty() || !patientHealthNumber.isEmpty()`.
- **Date Mode Preference (`inboxDateSearchType`):**
  - Read `SystemPreferences.LAB_DISPLAY_PREFERENCE_KEYS.inboxDateSearchType` via `SystemPreferencesDao`.
  - Default `"serviceObservation"`. If preference value equals `"receivedCreated"`, `byReceivedDate = true` and the active date column is `doc.contentdatetime`; otherwise `byReceivedDate = false` and the active date column is `doc.observationdate`.
  - The SAME selected date column MUST be used consistently across `SELECT`, `WHERE` (`startDate` `>= :startDate` and `endDate` `<= :endDate`), and `ORDER BY` (`<selectedDateColumn> DESC, doc.document_no DESC`).
- **Deleted Document Exclusion (Pre-`LIMIT` & Omission-Free):**
  - Every query shape MUST filter `AND (doc.status IS NULL OR doc.status <> 'D')` BEFORE applying `LIMIT` so a page of deleted documents never comes back prematurely empty and halts inbox pagination.
  - A routing row whose `document` row is missing (`doc.status IS NULL`) still reaches the post-query loop where `documentDao.find(documentNo) == null` increments `omittedRows`.
  - If a document was soft-deleted concurrently between the query and `documentDao.find(...)` (`document.getStatus() == 'D'`), skip it WITHOUT incrementing `omittedRows`.
- **Abnormal Filter:**
  - `isAbnormal == null`: no abnormal filter.
  - `Boolean.TRUE`: `AND doc.abnormal = TRUE` (and `info.result_status = 'A'` on HL7 branches where applicable).
  - `Boolean.FALSE`: `AND (doc.abnormal = FALSE OR doc.abnormal IS NULL)`.
- **Status & Acknowledgement Timestamp Filter:**
  - Empty `status`: `plr.status IS NOT NULL`; non-empty `status`: `plr.status = :status`.
  - When `acknowledgedSince != null`: append `AND plr.timestamp >= :acknowledgedSince` on the routing row (`plr`), NEVER on document dates.
- **Patient Search Null-Safety (Critical Clinical Requirement):**
  - On all patient-search query branches, MUST use `COALESCE(d.first_name, '') LIKE :patientFirstName AND COALESCE(d.last_name, '') LIKE :patientLastName AND COALESCE(d.hin, '') LIKE :patientHealthNumber` with `%<value>%` parameters so uninsured, newborn, out-of-province, or imported patients with `NULL` HIN or name are NEVER silently dropped when a search field is blank (`"%%"`).
- **Query Shapes Matrix (2 × 4 = 8 shapes):**
  - `mixLabsAndDocs` (`true` vs `false`) crossed with:
    1. Unmatched (`"0".equals(demographicNo)`): documents with `ctl_document.module_id = -1`.
    2. Single patient (`demographicNo != null && !demographicNo.isEmpty()`): documents with `ctl_document.module_id = :demographicNo` and matching `demographic`.
    3. Patient search (`patientSearch == true`): documents joined to `demographic` via `COALESCE(...) LIKE` filters.
    4. All documents for provider / clinic (`else`): both matched and unmatched (`module_id = -1`) documents.
  - Every shape groups by `document_no`, orders by `<selectedDateColumn> DESC, document_no DESC`, and applies `LIMIT (page * pageSize), pageSize` when `isPaged == true` (bind or validate non-negative integer paging values safely).
- **Temporal Parameter Binding:**
  - Bind `startDate`, `endDate`, and `acknowledgedSince` as `java.sql.Timestamp` (never formatted strings) so MariaDB and H2 never rely on VARCHAR coercion.
- **Row-to-`LabResultData` Mapping:**
  - Parse `documentNo` strictly as positive decimal integer (`[1-9][0-9]{0,9}`); if invalid or `documentDao.find(documentNo)` returns `null`, increment `omittedRows` and continue.
  - If `document.getStatus() == 'D'`, continue without incrementing `omittedRows`.
  - Populate `LabResultData(LabResultData.DOCUMENT)`:
    - `labType = LabResultData.DOCUMENT`, `segmentID = String.valueOf(documentNo)`
    - `acknowledgedStatus`: when `demographicNo == null && !"0".equals(providerNo)` use routing row's `status`; otherwise `"U"`.
    - `isMatchedToPatient = (lastName != null)`: if `true`, set `patientName = lastName + ", " + firstName`, `healthNumber = hin`, `sex = sex`, `setLabPatientId(moduleId)`; if `false`, set `patientName = "Not, Assigned"`, `healthNumber = ""`, `sex = ""`.
    - `accessionNumber = ""`, `requestingClient = ""`, `priority = "----"`, `reportStatus = "F"`, `finalRes = true`, `cancelledReport = false`, `finalResultsCount = 0`.
    - `resultStatus = document.isAbnormal() ? "A" : "N"`, `abn = document.isAbnormal()`.
    - **Document Dates (Hibernate 7 safe — read from loaded `Document` entity, NOT raw native-query strings):**
      1. `selectedDate = byReceivedDate ? document.getContentdatetime() : document.getObservationdate()`.
      2. If `selectedDate != null`: format with `yyyy-MM-dd HH:mm:ss` when `byReceivedDate`, or `yyyy-MM-dd` otherwise; call `lbData.setDateObj(selectedDate)`.
      3. Else if `document.getUpdatedatetime() != null`: format with `yyyy-MM-dd`; call `lbData.setDateObj(document.getUpdatedatetime())`.
      4. Else if `document.getContentdatetime() != null`: format with `yyyy-MM-dd HH:mm:ss`; call `lbData.setDateObj(document.getContentdatetime())`.
    - **Discipline & Description (`#5685` null-safety):**
      - `discipline = StringUtils.defaultIfBlank(document.getDoctype(), null)` (from loaded `Document` entity, never from `providerLabRouting.lab_type`).
      - `description = StringUtils.defaultIfBlank(descriptionColumnValue, null)` (from `document.docdesc`, null-safe).
      - `lastUpdateDate`: string value of the `updatedatetime` date column.
- **Database Error Propagation:**
  - Catch `jakarta.persistence.PersistenceException` and `org.springframework.dao.DataAccessException` and rethrow `new IllegalStateException("Could not read inbox documents", e)` (NEVER silently return an empty list on database failure!).

### 3. HL7 Lab Label Action (`lab/CA/ALL/createLabLabel`)
- **Authorization Order (Strict — Precedes Any Parameter Parsing, Logging, or DAO Access):**
  1. Check `securityInfoManager.hasPrivilege(loggedInInfo, "_lab", "w", null)`. If `false`, throw `SecurityException("missing required sec object (_lab)")`.
  2. Parse `lab_no` via `LabPatientAccess.positiveIdentity(lab_no)`. If `null`, set HTTP status `400 Bad Request` (`response.setStatus(HttpServletResponse.SC_BAD_REQUEST)`) and return `ActionSupport.NONE` without querying any DAO.
  3. Enforce patient-lock ownership check via `LabPatientAccess.requireLab(securityInfoManager, patientLabRoutingDao, loggedInInfo, labNo, "HL7")` (ignores any caller-supplied `demographicNo`/`providerNo` query params; checks actual `PatientLabRouting` owners). If restricted, `SecurityException` propagates without any DAO write or view forward.
- **Label Persistence & Response:**
  - If `label == null || label.isEmpty()`, set request attribute `"error"` to `"Please enter a label"` (still calls `hl7TextInfoDao.createUpdateLabelByLabNumber(label, labNo)` to match existing contract, or handles DAO exceptions by logging at `ERROR` without PHI and setting request attribute `"error"` to `"There was an error creating a label."`).
  - **Spec-Authorized Privacy Fix:** Do **NOT** log the clinician-entered `label` string at `INFO` or any other level (eliminates legacy PHI leak where patient/clinical label text was written to application logs).
  - If request parameter `ajaxcall` is non-null and not `"null"` (case-insensitive), return `null` (no JSP forward); otherwise return `"complete"`.

### 4. `DefaultGenericHandler.getMsgType()`
- Change `DefaultGenericHandler.getMsgType()` to return `""` instead of `null`. Subclasses overriding `getMsgType()` continue returning their specific message type strings (`"MEDITECH"`, `"HHSEMR"`, `"CML"`, `"Spire"`, `"ExcellerisON"`, etc.).

---

## Security & Privacy

1. **Strict Privilege & Patient-Lock Enforcement (`lab/CA/ALL/createLabLabel`):**
   - `_lab` `"w"` privilege check runs FIRST, before `lab_no` parsing or routing lookup.
   - `LabPatientAccess.positiveIdentity` rejects `"0"`, negative numbers, non-digits, and >`Integer.MAX_VALUE` with HTTP `400`.
   - `LabPatientAccess.requireLab(..., labNo, "HL7")` prevents IDOR and locked-patient modification even if the caller forges `demographicNo` or `providerNo` parameters.
2. **Zero PHI in Application Logs:**
   - Remove all logging of clinician-entered lab label text in the `lab/CA/ALL/createLabLabel` action/service.
   - Never log patient names, health numbers, or document descriptions in `InboxResultsDao` or `ProviderLabRoutingDao`.
3. **Parameterized Queries Only:**
   - Every JPQL and native SQL query in the `ProviderLabRoutingDao` and `InboxResultsDao` implementations MUST use bound parameters (no string concatenation of user inputs). Validate `page` and `pageSize` as non-negative integers before building `LIMIT`.
4. **Transaction & Concurrency Safety:**
   - `lockRoutingReport`, `findRoutingForUpdate`, and `transitionNewRoutingRows` MUST enforce `Propagation.MANDATORY` so callers cannot accidentally invoke coordination locking or pessimistic row reads outside an active transaction.
5. **Failure Visibility (No Silent Data Loss):**
   - `InboxResultsDao` MUST rethrow persistence errors as `IllegalStateException` and MUST expose unresolvable rows via `InboxDocumentResults.omittedRows` rather than silently truncating an inbox page.

---

## Acceptance Criteria

1. **Unit & Characterization Coverage:**
   - `Batch2CharacterizationTest` passes 100% against the clean-room implementation.
   - Fresh JUnit 5 BDD unit and integration tests (H2 + MariaDB where applicable) verify:
     - `Hl7TextMessageInfo` public fields/getters/setters and native query mapping via `Hl7TextInfoDaoImpl.getMatchingLabs`.
     - `ProviderLabRoutingModel` constructors (including copy constructor), `trimToEmpty`/`trimToNull` setters, and literal comment preservation (`getComment()` returns `""` on `null`, preserves leading/trailing whitespace when non-null).
     - Fresh `ProviderLabRoutingDao` implementation: `lockRoutingReport` upsert locking (`Propagation.MANDATORY`), `findRoutingForUpdate` pessimistic write lock + refresh, `transitionNewRoutingRows` atomic `'N'`-only transition returning exact count (and `0` for `'N'`), all 19 finder/update/MDS methods, and exact `PROVIDER_LINKING_RULES_LOCK == Integer.MIN_VALUE` + `UNCLAIMED_PROVIDER == "0"` + `LAB_TYPE`/`STATUS` enums on `ProviderLabRoutingDao`.
     - Fresh `InboxResultsDao` implementation (Spring bean ID `"inboxResultsDao"`): all 8 document query shapes, `COALESCE` NULL-HIN/NULL-name search inclusion, pre-`LIMIT` deleted-document filtering without incrementing `omittedRows`, `omittedRows` reporting + `requireComplete()` throwing `IllegalStateException`, `inboxDateSearchType` (`"receivedCreated"` vs `"serviceObservation"`), `acknowledgedSince` filtering on `plr.timestamp`, `java.sql.Timestamp` binding, `Document` date fallback chain (`selectedDate` → `updatedatetime` → `contentdatetime`), null-safe `discipline`/`description`, `PersistenceException` → `IllegalStateException` propagation, `isSentToProvider`, and `populateHL7ResultsData`.
     - Fresh `lab/CA/ALL/createLabLabel` action/service: `_lab` `"w"` denial before parsing/DAO, invalid `lab_no` → HTTP `400` + `NONE`, locked patient owner → `SecurityException` before DAO write, authorized write returning `"complete"` (non-AJAX) vs `null` (AJAX), and zero PHI label logging.
     - `RouteReportResults` public `segmentId` field read/write.
     - `DefaultGenericHandler.getMsgType()` returns `""` (never `null`), preventing NPE on `.equals(...)`.
2. **Build & Policy Gates:**
   - `mvn -o test-compile` and `mvn -o compile -Pjspc` succeed with 0 errors.
   - `LabDisplayJspRegressionTest` passes without regression.
   - Checkstyle, SpotBugs, and `check_gpl2_only_compliance.py` report 0 violations on all Batch 2 files.
3. **End-to-End Browser Verification (Post-Batch / Phase C):**
   - Inbox & Lab Playwright suites (`inbox-acknowledge-per-provider`, `inbox-date-mode-counts`, `inbox-document-dates`, `inbox-document-forwarding-scope`, `inbox-failure-states`, `inbox-file-forward`, `inbox-lab-versions`, `inbox-preview-acknowledge`, `inbox-preview-boundary-resync`, `inbox-rapid-review-advance`, `inboxhub-filters`, `inboxhub-health-number-ack-today`, `native-cast-inbox-lab-dates`, `lab-acknowledge`, `lab-file-for-others`, `lab-forward-picker`, `lab-forwarding-rules`, `lab-merged-patient-routing`, `lab-version-ingestion`, `gap-records-lab-patient-link`) pass cleanly.
