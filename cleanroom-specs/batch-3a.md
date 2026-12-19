# Clean-Room Specification — Track 1 Batch 3a: HRM Data Layer (JPA Entities & DAOs)

- **Document Type:** IEEE 830 Behavioral & Interface Specification (Clean-Room v2.1, Role A)
- **Target Branch:** `release/2026.08` (Java 25 `<release>25</release>`, Spring 7, Hibernate 7, Jakarta Persistence 3.1, MariaDB & H2)
- **License for All Clean-Room Outputs:** `GPL-2.0-or-later` (CARLOS standard header)
- **Normative References:**
  - Authoritative clinic MariaDB DDL (`database/mysql/migration/common/V1__baseline_schema.sql`, `V1.0.39__track_automatic_mrp_routing.sql`, `V1.0.59.27__preserve_oscar19_text_capacity.sql`, `V1.0.59.44__index_cds_hrm_patient_scope.sql`)
  - CDS Export source-schema contracts (`src/main/resources/cds-export/source-schema/HRM*.json`)
  - CARLOS Architecture Standards (`docs/architecture/mvc.md`, `docs/architecture/layer-names.md`, `docs/architecture/library-conventions.md`, `docs/architecture/dao-findall-ordering.md`, `docs/architecture/raw-jdbc-retirement.md`)
  - Spec-Authorized Behavioral Fix: `#6928` (`W2B-D10-07` deterministic inbox paging order & canonical `ANY_PROVIDER` deduplication)

---

## Scope & Purpose

Batch 3a replaces the Hospital Report Manager (HRM) persistence layer — seven Jakarta Persistence entities and seven Spring `@Repository` persistence components — while maintaining 100% physical schema compatibility with existing Ontario clinic MariaDB tables (including migrated clinic databases and CDS Export read contracts) and full binary/source compatibility for all untouched external callers.

### Component Partition

1. **Tier B Preserved Public Entities (6 — preserve package, class name, SQL table compatibility, and verified `LIVE_EXT` + `INFRA` public API; author all internals cleanly from scratch):**
   - `io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory`
   - `io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument`
   - `io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentComment`
   - `io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentSubClass`
   - `io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic`
   - `io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider`
2. **Tier B Preserved Public DAOs (5 — preserve package, class name, `@Repository` stereotype, non-`final` class declaration, `AbstractDaoImpl<T>` inheritance, and verified `LIVE_EXT` + `INFRA` public API):**
   - `io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao`
   - `io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentCommentDao`
   - `io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao`
   - `io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao`
   - `io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao`
3. **Fresh CARLOS MVC Replacements for Zero-External-Caller Internal Components (3 — MUST use completely fresh domain nouns in Java-style acronym casing per `layer-names.md`; NEVER reuse any legacy Tier C class name or case-only variant):**
   - **Facility Subclass Rule Entity** (e.g., `HrmFacilitySubClassRule` in `io.github.carlos_emr.carlos.hospitalReportManager.model`): JPA `@Entity` explicitly mapped via `@Table` to SQL table `HRMSubClass`, using fresh domain naming and DDL-derived mappings.
   - **Report Subclass Assignment Repository** (e.g., `HrmReportSubClassAssignmentRepository` in `io.github.carlos_emr.carlos.hospitalReportManager.dao`): non-`final` `@Repository` extending `AbstractDaoImpl<HRMDocumentSubClass>` managing rows in table `HRMDocumentSubClass`.
   - **Facility Subclass Rule Repository** (e.g., `HrmFacilitySubClassRuleRepository` in `io.github.carlos_emr.carlos.hospitalReportManager.dao`): non-`final` `@Repository` extending `AbstractDaoImpl<HrmFacilitySubClassRule>` managing rows in SQL table `HRMSubClass`.

Batch 3a introduces **zero** database schema changes or Flyway migrations; all seven entities map verbatim to the existing production MariaDB tables. Because Batches 3b and 7 are also rewritten cleanly within Track 1, Role B designs any internal cross-batch accessors or query methods freely beyond the minimal Tier B external ABI below.

---

## External Contracts

### 1. Tier A MariaDB Physical Table & Column Schemas

All seven entities MUST extend `io.github.carlos_emr.carlos.commn.model.AbstractModel<Integer>`, map an auto-increment `Integer` primary key `id` (`GenerationType.IDENTITY`), and bind exact physical column names, lengths, and SQL types defined in the authoritative DDL migrations (`V1__baseline_schema.sql`, `V1.0.39__track_automatic_mrp_routing.sql`, `V1.0.59.27__preserve_oscar19_text_capacity.sql`, `V1.0.59.44__index_cds_hrm_patient_scope.sql`) and `src/main/resources/cds-export/source-schema/HRM*.json` — compatible with both MariaDB (`InnoDB`, `utf8mb4_general_ci`) and H2 in-memory tests.

1. **Table `HRMCategory`** (`V1__baseline_schema.sql` lines 539–545):
   - Auto-increment `INT(11)` primary key `id`, non-null `VARCHAR(255)` category name, nullable `VARCHAR(255)` subclass mnemonic, nullable `VARCHAR(50)` facility identifier.
2. **Table `HRMDocument`** (`V1__baseline_schema.sql` lines 550–577, `HRMDocument.json`):
   - Auto-increment `INT(11)` primary key `id`, timestamps (`DATETIME`) for report reception and clinical observation/report date, `VARCHAR(50)` report type, three `VARCHAR(64)` report hash columns (full hash, hash excluding demographic section, hash excluding transaction section), `VARCHAR(10)` single-char status (`P`, `D`, `S`, `C`), `VARCHAR(255)` stored report file location, `VARCHAR(255)` unmatched provider list, `INT(11)` duplicate reception counter, `INT(11)` parent report reference (`NULL` or `<= 0` for root reports), `VARCHAR(120)` source facility, `INT(11)` category foreign key (`hrmCategoryId`), `VARCHAR(255)` description (default `""` on new instances; enforces MariaDB `utf8mb4` 255 Unicode code-point limit), cached patient metadata (`formattedName` `VARCHAR(100)`, `dob` `VARCHAR(10)`, `gender` `VARCHAR(1)`, `hcn` `VARCHAR(20)`), cached delivery metadata (`recipientId` `VARCHAR(15)`, `recipientName` `VARCHAR(255)`, local recipient provider number `VARCHAR(25)`), report class/subclass (`className` `VARCHAR(255)`, `subClassName` `VARCHAR(255)`), and facility report number (`VARCHAR(100)`).
   - Non-persisted `@Transient` `displayName` (`String`).
   - Eagerly fetched child associations joined via foreign key `hrmDocumentId` on the respective child tables: accompanying subclass set (exposed by `getAccompanyingSubClasses()`), linked demographic collection, and provider routing collection — all initialized empty on new instances.
3. **Table `HRMDocumentComment`** (`V1__baseline_schema.sql` lines 582–590, `V1.0.59.27`, `HRMDocumentComment.json`):
   - Auto-increment `INT(11)` PK `id`, `VARCHAR(20)` commenting provider, `INT(11)` owning `hrmDocumentId`, `MEDIUMTEXT` `comment`, `DATETIME` `commentTime`, `TINYINT(1)` `deleted` (`Boolean`, initialized to `Boolean.FALSE` on new instances).
4. **Table `HRMDocumentSubClass`** (`V1__baseline_schema.sql` lines 595–605, `HRMDocumentSubClass.json`):
   - Auto-increment `INT(11)` PK `id`, `INT(11)` owning `hrmDocumentId`, `VARCHAR(50)` subclass code, `VARCHAR(50)` subclass mnemonic, `VARCHAR(255)` subclass description, `DATE` observation date, non-null `TINYINT(4)` `isActive` (`boolean`; `true` marks clinician-selected active subclass), `VARCHAR(50)` facility identifier.
5. **Table `HRMDocumentToDemographic`** (`V1__baseline_schema.sql` lines 610–618, `V1.0.59.44`, `HRMDocumentToDemographic.json`):
   - Auto-increment `INT(11)` PK `id`, `demographicNo` (`VARCHAR(20)` in SQL, mapped as `Integer`), `hrmDocumentId` (`VARCHAR(20)` in SQL, mapped as `Integer`), `DATETIME` `timeAssigned`.
   - **Generated column rule:** `V1.0.59.44` adds `cds_patient_key DECIMAL(20,0) VIRTUAL INVISIBLE`; MUST NOT be mapped as a writable JPA attribute.
6. **Table `HRMDocumentToProvider`** (`V1__baseline_schema.sql` lines 623–634, `V1.0.39`, `HRMDocumentToProvider.json`):
   - Auto-increment `INT(11)` PK `id`, `VARCHAR(20)` `providerNo` (or `"-1"` unclaimed sentinel), `hrmDocumentId` (`VARCHAR(20)` in SQL, mapped as `Integer`), `INT(11)` `signedOff` (`0` = unsigned, `1` = signed off; initialized to `0`), `DATETIME` sign-off timestamp, `INT(11)` `viewed` (`0` = unviewed, `1` = viewed; initialized to `0`), `INT(11)` automatic-MRP patient column added by `V1.0.39` (non-null iff row was created solely by automatic MRP linking rules for that patient; initialized to `null`). Legacy `filed` column in table DDL remains unmapped.
7. **SQL Table `HRMSubClass`** (`V1__baseline_schema.sql` lines 648–657; mapped by Role B's fresh CARLOS MVC entity via JPA `@Table` to SQL table `HRMSubClass`):
   - Auto-increment `INT(11)` PK `id`, `VARCHAR(255)` `className`, `VARCHAR(255)` `subClassName`, `VARCHAR(255)` subclass mnemonic, `VARCHAR(255)` subclass description, non-null `VARCHAR(50)` facility identifier (`"*"` or blank treated as wildcard during rule lookup), `INT(11)` optional `hrmCategoryId` association to `HRMCategory`.

### 2. Tier B Preserved Public Java API Contracts (Verified `LIVE_EXT` + `INFRA` Only, Alphabetical)

All zero-external-caller legacy members (unused comparators, unused/cross-batch entity accessors, unused 0-arg DAO listing methods, and unused nested factory helpers) are excluded from the Tier B external ABI. Role B may design clean internal methods as needed for Batches 3b and 7.

#### 2.1 `HRMCategory`
- `public HRMCategory()`
- `public String getCategoryName()`
- `@Override public Integer getId()`
- `public String getSubClassNameMnemonic()`

#### 2.2 `HRMDocument`
- `public static final Comparator<HRMDocument> REPORT_DATE_COMPARATOR` *(ascending by `reportDate`, null-safe)*
- `public HRMDocument()`
- `public Set<HRMDocumentSubClass> getAccompanyingSubClasses()`
- `public String getClassName()`
- `public String getDescription()`
- `public String getDisplayName()`
- `public String getDob()`
- `public String getFormattedName()`
- `public String getGender()`
- `public String getHcn()`
- `public Integer getHrmCategoryId()`
- `@Override public Integer getId()`
- `public String getRecipientName()`
- `public String getRecipientProviderNo()`
- `public Date getReportDate()`
- `public String getReportFile()`
- `public String getSourceFacility()`
- `public String getSourceFacilityReportNo()`
- `public String getSubClassName()`
- `public Date getTimeReceived()`
- `public void setDescription(String description)`
- `public void setHrmCategoryId(Integer hrmCategoryId)`
- `public void setReportDate(Date reportDate)`
- `public void setReportFile(String reportFile)`
- `public void setSourceFacility(String sourceFacility)`
- `public void setTimeReceived(Date timeReceived)`

#### 2.3 `HRMDocumentComment`
- `public HRMDocumentComment()`
- `public String getComment()`
- `@Override public Integer getId()`

#### 2.4 `HRMDocumentSubClass`
- `public HRMDocumentSubClass()`
- `@Override public Integer getId()`
- `public String getSubClass()`
- `public Date getSubClassDateTime()`
- `public String getSubClassDescription()`
- `public String getSubClassMnemonic()`
- `public boolean isActive()`

#### 2.5 `HRMDocumentToDemographic`
- `public HRMDocumentToDemographic()`
- `public Integer getDemographicNo()`
- `public Integer getHrmDocumentId()`
- `@Override public Integer getId()`
- `public void setDemographicNo(Integer demographicNo)`
- `public void setHrmDocumentId(Integer hrmDocumentId)`

#### 2.6 `HRMDocumentToProvider`
- `public HRMDocumentToProvider()` *(initializes `signedOff = 0`, `viewed = 0`, automatic-MRP patient ID = `null`)*
- `public Integer getHrmDocumentId()`
- `@Override public Integer getId()`
- `public Integer getMrpDemographicNo()`
- `public String getProviderNo()`
- `public Integer getSignedOff()`
- `public Date getSignedOffTimestamp()`
- `public void setHrmDocumentId(Integer hrmDocumentId)`
- `public void setMrpDemographicNo(Integer demographicNo)`
- `public void setProviderNo(String providerNo)`
- `public void setSignedOff(Integer signedOff)`
- `public void setSignedOffTimestamp(Date timestamp)`

#### 2.7 `HRMCategoryDao` (`@Repository`, non-`final`, `extends AbstractDaoImpl<HRMCategory>`)
- `public HRMCategoryDao()`
- `public List<HRMCategory> search(String q)`

#### 2.8 `HRMDocumentCommentDao` (`@Repository`, non-`final`, `extends AbstractDaoImpl<HRMDocumentComment>`)
- `public HRMDocumentCommentDao()`
- `public List<HRMDocumentComment> getCommentsForDocument(Integer documentId)`

#### 2.9 `HRMDocumentDao` (`@Repository`, non-`final`, `extends AbstractDaoImpl<HRMDocument>`)
- `public HRMDocumentDao()`
- `public List<HRMDocument> findAll(int offset, int limit)`
- `public List<Integer> findByHash(String hash)`
- `public List<HRMDocument> findById(int id)`
- `public HRMDocument findForUpdate(int id)`
- `public List<HRMDocument> query(String providerNo, boolean providerUnmatched, boolean noSignOff, boolean demographicUnmatched, int start, int length, String orderColumn, String orderDirection)`
- `public long queryForCount(String providerNo, boolean providerUnmatched, boolean noSignOff, boolean demographicUnmatched, int start, int length, String orderColumn, String orderDirection)`
- `public String reportFileForRepair(int id)`
- `public void requireRepairAdmission()`

#### 2.10 `HRMDocumentToDemographicDao` (`@Repository`, non-`final`, `extends AbstractDaoImpl<HRMDocumentToDemographic>`)
- `public HRMDocumentToDemographicDao()`
- `public int deleteByHrmDocumentId(Integer hrmDocumentId)`
- `public List<HRMDocumentToDemographic> findByDemographicNo(String demographicNo)`
- `public List<HRMDocumentToDemographic> findByHrmDocumentId(Integer hrmDocumentId)`
- `@Deprecated public List<HRMDocumentToDemographic> findByHrmDocumentId(String hrmDocumentId)`
- `public List<HRMDocumentToDemographic> findHRMDocumentsAttachedToEForm(String fdid)`
- `public List<Integer> findHrmIdsForDemographic(Integer demographicNo, Collection<Integer> hrmDocumentIds)`

#### 2.11 `HRMDocumentToProviderDao` (`@Repository`, non-`final`, `extends AbstractDaoImpl<HRMDocumentToProvider>`)
- Nested `PatientSearch` parameter type (`public static final class PatientSearch` or clean immutable value type for `findForInbox`; external callers only pass `null` or the `PatientSearch` type, and Role B designs any factory/constructors for internal Batch 3b use cleanly).
- `public HRMDocumentToProviderDao()`
- `public int deleteAutomaticRouting(Integer routingId)`
- `public int deleteByHrmDocumentIdAndProviderNo(Integer hrmDocumentId, String providerNo)`
- `public List<HRMDocumentToProvider> findByHrmDocumentId(Integer hrmDocumentId)`
- `public HRMDocumentToProvider findByHrmDocumentIdAndProviderNo(Integer hrmDocumentId, String providerNo)`
- `public List<HRMDocumentToProvider> findByHrmDocumentIdAndProviderNoList(Integer hrmDocumentId, String providerNo)`
- `public List<HRMDocumentToProvider> findForInbox(String providerNo, List<Integer> demographicNumbers, PatientSearch patient, Date newestDate, Date oldestDate, Integer viewed, Integer signedOff, boolean isPaged, Integer page, Integer pageSize, Date signedOffSince)`
- `public List<HRMDocumentToProvider> findSignedByHrmDocumentId(Integer hrmDocumentId)`

---

## Behavioral Requirements

### BR-3A-01: Type-Safe Persistence, Dependency Injection & Entity Invariants

1. **Type-Safe Queries:** All entity `SELECT` queries MUST use JPA `TypedQuery<T>` with bound named or positional parameters (zero raw string concatenation).
2. **Spring Dependency Injection:** `HRMDocumentToProviderDao` MUST accept `SystemPreferencesDao` via Spring injection (with clean fallback to `SpringUtils.getBean(SystemPreferencesDao.class)` when not injected) so both Spring-managed contexts and isolated unit tests operate cleanly.
3. **`HRMDocument` Description Capacity (`VARCHAR(255)` UTF-8 Code Points):**
   - Newly constructed `HRMDocument` instances default `description` to `""` (never `null`).
   - Description-length validation supporting MariaDB `utf8mb4 VARCHAR(255)` MUST evaluate **Unicode code points** (`codePointCount(0, length) <= 255`), NOT UTF-16 `String.length()`, so 255 supplementary-plane Unicode characters (510 UTF-16 code units) are accepted while 256 Unicode code points are rejected, and `null` is treated as valid/fitting.
4. **`HRMDocument.REPORT_DATE_COMPARATOR`:** Compares `HRMDocument` instances in ascending order of `getReportDate()`, handling null dates safely.
5. **`HRMDocumentToProvider` Defaults:** Newly constructed rows initialize `signedOff = 0`, `viewed = 0`, and automatic-MRP demographic ID = `null`. All persistence paths that create or revoke provider routing rows MUST persist `signedOff = 0` (never `null`).

### BR-3A-02: `HRMCategoryDao` Behavior

- `search(String q)` performs a parameterized prefix match (`q + "%"` using `LIKE`) against both category name and subclass mnemonic, returning matches ordered deterministically by primary key ascending.
- Additional internal query methods needed by Batches 3b/7 (listing all categories ordered deterministically by `id ASC`, looking up a category by ID or by optional facility + subclass mnemonic without throwing `NoResultException` on empty results) are designed cleanly by Role B.

### BR-3A-03: `HRMDocumentCommentDao` Behavior

- `getCommentsForDocument(Integer documentId)` returns non-deleted comments for `documentId` ordered newest-first (`commentTime` descending, tie-broken deterministically by `id` descending).
- Soft-delete support needed by Batch 7 loads the comment by ID and marks it deleted (`deleted = true`) if present, acting as a safe no-op if absent.

### BR-3A-04: `HRMDocumentDao` Repair Probes, Row Locking, Relationships & Allowlisted Inbox Query

1. **Live Database Repair Probes (Cache-Bypassing & Bounded Timeout):**
   - `reportFileForRepair(int id)` reads the current `reportFile` value directly from the `HRMDocument` table for `id`, bypassing persistence/query caches and applying a short bounded query timeout, returning `null` when no row exists.
   - `requireRepairAdmission()` executes a lightweight cache-bypassing, short-timeout database probe reading at most one row from `HRMDocument` to verify database/transaction admission even when the table is empty.
2. **Pessimistic Row Locking:**
   - `findForUpdate(int id)` acquires a `LockModeType.PESSIMISTIC_WRITE` row lock on `HRMDocument` via `entityManager.find(HRMDocument.class, id, LockModeType.PESSIMISTIC_WRITE)`.
3. **Deterministic Listing, Hash & Version-Relationship Queries:**
   - `findAll(int offset, int limit)` returns paged rows ordered deterministically by `id` ascending.
   - `findById(int id)` returns a 0- or 1-element list for `id`.
   - `findByHash(String hash)` returns distinct document IDs matching the full `reportHash`.
   - Internal parent/child version relationship queries (needed by Batch 7) and non-demographic hash grouping (needed by Batch 3b) treat null or non-positive `parentReport` as root documents, return non-null collections with no `null` elements, and order deterministically by `id` ascending.
4. **DataTables Inbox Query & Strict Sort Allowlist:**
   - `query(...)` and `queryForCount(...)` apply identical filtering criteria and MUST NOT duplicate documents when a report has multiple provider routing rows.
   - Restrict results to root reports (both null and non-positive `parentReport` values, supporting migrated database rows with `0`).
   - When `demographicUnmatched` is `true`, restrict to documents having no linked demographic row.
   - Provider filtering:
     - When `providerUnmatched` is `true`: match provider routing rows assigned to unclaimed sentinel `"-1"` (do not apply `noSignOff`).
     - When `providerUnmatched` is `false`: filter by `providerNo` when non-null, and when `noSignOff` is `true`, require strict `signedOff = 0`.
   - **Strict Sort Allowlist (Alphabetical Set of Permitted Keys):** `orderColumn` MUST match one of the five permitted sort keys `{ dob, formattedName, reportDate, sourceFacility, timeReceived }` mapped via an immutable allowlist to the corresponding entity property; `orderDirection` MUST be case-insensitively `ASC` or `DESC`. Any non-null disallowed column or direction MUST log a sanitized warning (`LogSafe.sanitize`) and omit dynamic sorting safely — NEVER interpolating untrusted input into a query.
   - `query(...)` applies offset `start` and limit `length` with a deterministic primary-key tie-breaker when sorted; `queryForCount(...)` returns the exact `long` count of distinct matching documents.

### BR-3A-05: `HRMDocumentToDemographicDao` Bulk Delete & Ownership Queries

1. **Hibernate 7 Safe Bulk Delete:**
   - `deleteByHrmDocumentId(Integer hrmDocumentId)` MUST execute a bulk delete against `HRMDocumentToDemographic` for `hrmDocumentId` and return the affected row count — NEVER loading and calling `entityManager.remove(...)`, because callers holding a pessimistic lock via `HRMDocumentDao.findForUpdate` have eagerly loaded collections on `HRMDocument` where managed removal triggers Hibernate 7 `TransientPropertyValueException` on flush.
2. **Demographic & Document Lookups:**
   - `findByDemographicNo(String demographicNo)` parses the integer patient ID, joins `HRMDocument`, filters by patient, and orders by report date descending with deterministic `id` descending tie-breaker.
   - `findByHrmDocumentId(Integer hrmDocumentId)` returns links for `hrmDocumentId` ordered by `id` ascending.
   - `@Deprecated findByHrmDocumentId(String hrmDocumentId)` (required by untouched `v2018/HRM2Action`) parses numeric strings to `Integer` before querying (returning an empty list for null, blank, or non-integer strings) so Hibernate 7 never encounters a `String`-to-`Integer` parameter mismatch.
3. **eForm Attachment Lookup:**
   - `findHRMDocumentsAttachedToEForm(String fdid)` returns an empty list without querying whenever `fdid` is null, blank, or does not parse as a valid integer; otherwise returns links whose document is attached to that `fdid` in `EFormDocs` with `docType = 'H'` and `deleted IS NULL`.
4. **Anti-IDOR Ownership Check:**
   - `findHrmIdsForDemographic(Integer demographicNo, Collection<Integer> hrmDocumentIds)` MUST fail closed, returning an empty list immediately without executing a database query whenever either argument is null or the candidate ID collection is empty; otherwise returns distinct document IDs linked to that patient within the candidate set.

### BR-3A-06: `HRMDocumentToProviderDao` Inbox Paging, Strict `signedOff = 0`, Bulk Deletes & `#6928` (`W2B-D10-07`) Fix

1. **Inbox Query (`findForInbox`):**
   - Joins `HRMDocument` on document ID and matches `providerNo` via `LIKE` (supporting exact provider ID, `"-1"` unclaimed, or `"%"` any provider).
   - Demographic filter: singleton `[0]` matches documents with no demographic link; any other non-empty list restricts to documents linked to one of the given patient IDs.
   - Optional `PatientSearch` filter: when non-null and carrying non-blank criteria (first name, last name, and/or HIN), restricts to documents linked to a `Demographic` matching case-insensitive substring on `firstName` OR `alias`, case-insensitive substring on `lastName`, and substring on `hin`.
   - Date search column resolved via `SystemPreferencesDao.findPreferenceByName(SystemPreferences.LAB_DISPLAY_PREFERENCE_KEYS.inboxDateSearchType)`: `"receivedCreated"` filters `timeReceived`; default (`"serviceObservation"` or absent/blank) filters `reportDate`. Inclusive bounds: `newestDate` (`<=`) and `oldestDate` (`>=`).
   - `viewed != 2` filters exact `viewed`; `signedOff != 2` filters strict `signedOff = :signedOff` (keeping strict `signedOff = 0` parity with `InboxCategoryDao` and `HrmProviderRoutingService`; do NOT widen to `IS NULL`); non-null `signedOffSince` filters sign-off timestamp `>= signedOffSince`.
2. **Spec-Authorized Behavioral Fix (`#6928` `W2B-D10-07`) — Deterministic Ordering & `ANY_PROVIDER` Deduplication:**
   - `findForInbox` MUST apply a deterministic ordering before pagination (`page * pageSize`, `pageSize`): active date column descending, followed by document ID descending and routing row ID descending.
   - When `providerNo` is `"%"` (any-provider search), `findForInbox` MUST return at most one canonical matching routing row per document (e.g., selecting the maximum matching routing ID per document under the active `viewed`/`signedOff`/`signedOffSince` criteria) so paged any-provider inbox queries NEVER emit duplicate documents across pages or suffer empty-slice page truncation.
3. **Hibernate 7 Safe Bulk Deletes:**
   - `deleteByHrmDocumentIdAndProviderNo(Integer hrmDocumentId, String providerNo)` executes a bulk delete by document ID and provider number and returns the deleted row count.
   - `deleteAutomaticRouting(Integer routingId)` executes a bulk delete targeting `routingId` ONLY when the automatic-MRP patient column (`getMrpDemographicNo()`) is non-null, returning the deleted row count — NEVER deleting manual/independent provider assignments where that column is `null`.
   - Any internal single-row routing deletion helper used by Batch 7 while `HRMDocument` is locked MUST likewise execute a bulk delete rather than `entityManager.remove(...)`.
4. **Routing Lookups:**
   - `findByHrmDocumentId(hrmDocumentId)` returns all routing rows for `hrmDocumentId`.
   - `findByHrmDocumentIdAndProviderNo(hrmDocumentId, providerNo)` orders deterministically by `id` ascending and returns `null` when empty or the last matching row when non-empty.
   - `findByHrmDocumentIdAndProviderNoList(hrmDocumentId, providerNo)` returns all matching rows.
   - `findSignedByHrmDocumentId(hrmDocumentId)` returns routing rows for `hrmDocumentId` with `signedOff = 1`.

### BR-3A-07: Fresh CARLOS MVC Report-Subclass & Facility-Rule Repositories

1. **Report Subclass Assignment Repository (`HRMDocumentSubClass`):**
   - Query all rows for a document ID ordered by `id` ascending.
   - Query active (`isActive() == true`) rows for a document ID ordered by `id` ascending.
   - Bulk deactivate all rows for a document ID, returning `true` iff at least one row was updated.
2. **Facility Subclass Rule Repository (fresh entity mapped to SQL table `HRMSubClass`):**
   - List all rules ordered by `id` ascending.
   - Exact lookup matching class name, subclass name, facility identifier, and optional mnemonic (applied only when non-null), ordered deterministically by `id` ascending (at most 1 result, or `null` if absent).
   - Applicable lookup trying exact facility match first and falling back to a facility-agnostic wildcard/blank/any-facility match on class name, subclass name, and optional mnemonic, ordered deterministically by `id` ascending (at most 1 result, or `null` if absent).

---

## Security & Privacy

1. **Zero Query Injection:** Every query parameter MUST be bound via JPA/native parameters. Dynamic sorting in `HRMDocumentDao` MUST map strictly through an immutable allowlist and `ASC`/`DESC` check; untrusted strings MUST NEVER be concatenated into queries.
2. **Zero PHI in Logs:** Warning and error logs MUST sanitize untrusted keys via `LogSafe.sanitize(...)` and NEVER log patient names, health card numbers, dates of birth, or comment text.
3. **Ownership & Routing Integrity:**
   - `HRMDocumentToDemographicDao.findHrmIdsForDemographic` MUST fail closed to an empty list on null/empty inputs without executing an unconstrained query.
   - `HRMDocumentToProviderDao.deleteAutomaticRouting` MUST enforce the non-null automatic-MRP column predicate in SQL so automatic reconciliation cannot delete independent provider assignments.
4. **Concurrency & Persistence Context Integrity:**
   - `HRMDocumentDao.findForUpdate` acquires `PESSIMISTIC_WRITE` so concurrent mutations serialize per report.
   - Bulk delete operations avoid Hibernate 7 `TransientPropertyValueException` against `HRMDocument`'s eagerly fetched collections.
   - Repair probes bypass persistence caches and enforce a bounded short query timeout.

---

## Acceptance Criteria

1. All 6 Tier B entities, 5 Tier B DAOs, and 3 fresh CARLOS MVC components compile cleanly on Java 25 (`<release>25</release>`) with CARLOS `GPL-2.0-or-later` headers, `TypedQuery<T>`, non-`final` `@Repository` classes, zero Checkstyle/SpotBugs/PMD violations, and zero legacy Tier C class names.
2. Every verified `LIVE_EXT` + `INFRA` Tier B public signature in `External Contracts` (including `HRMDocument.REPORT_DATE_COMPARATOR`, `@Deprecated HRMDocumentToDemographicDao.findByHrmDocumentId(String)`, and `HRMDocumentToProviderDao.findForInbox` with opaque `PatientSearch`) matches verbatim so every untouched caller compiles unchanged.
3. All 3 fresh internal components use fresh domain nouns in Java-style acronym casing (`Hrm*`) without reusing legacy Tier C names.
4. `Batch3aCharacterizationTest` and fresh Role B JUnit 5 BDD tests (H2 + MariaDB) verify:
   - `VARCHAR(255)` UTF-8 code-point description capacity (255 ASCII chars, 255 4-byte supplementary code points, 256 code points rejected, `null` allowed).
   - `HRMDocumentDao.query()` and `queryForCount()` allowlist acceptance/rejection (SQLi payloads safely ignored), non-duplicating counts/rows across multiple provider routes, and root-report filtering (`null` and `<= 0`).
   - `HRMDocumentDao.findForUpdate()`, cache-bypassing repair probes (`reportFileForRepair`, `requireRepairAdmission`), and deterministic `findAll(offset, limit)` ordering.
   - Bulk deletes succeeding inside a transaction holding `HRMDocumentDao.findForUpdate()` without `TransientPropertyValueException`.
   - `HRMDocumentToProviderDao.deleteAutomaticRouting()` deleting ONLY rows with non-null `getMrpDemographicNo()` while preserving rows with `null`, and strict `signedOff = 0` filtering with `signedOff = 0` / `viewed = 0` defaults.
   - `HRMDocumentToProviderDao.findForInbox()` deterministic paging order, `@Autowired SystemPreferencesDao` resolution, and zero duplicate documents / empty-slice truncation under `ANY_PROVIDER` (`"%"`).
   - Fresh SQL table `HRMSubClass` entity and both fresh subclass repositories (exact facility match, wildcard/fallback match, active filtering, bulk deactivation).
5. Entity mappings validate cleanly against the production MariaDB schema (including unmapped virtual invisible `cds_patient_key` on `HRMDocumentToDemographic` and `MEDIUMTEXT` `comment` on `HRMDocumentComment`), and `AbstractDaoFindAllOrderingIntegrationTest` passes on H2 and MariaDB.
