# Clean-Room Specification — Track 1 Batch 3a: HRM Data Layer (JPA Entities & DAOs)

- **Document Type:** IEEE 830 Behavioral & Interface Specification (Clean-Room v2, Role A)
- **Target Branch:** `release/2026.08` (Java 25 `<release>25</release>`, Spring 7, Hibernate 7, Jakarta Persistence 3.1, MariaDB & H2)
- **License for All Clean-Room Outputs:** `GPL-2.0-or-later` (CARLOS standard header)
- **Normative References:**
  - Existing clinic MariaDB schema (`database/mysql/migration/common/V1__baseline_schema.sql`, `V1.0.39__track_automatic_mrp_routing.sql`, `V1.0.59.27__preserve_oscar19_text_capacity.sql`, `V1.0.59.44__index_cds_hrm_patient_scope.sql`)
  - CDS Export source-schema contracts (`src/main/resources/cds-export/source-schema/HRM*.json`)
  - CARLOS Architecture Standards (`docs/architecture/mvc.md`, `docs/architecture/layer-names.md`, `docs/architecture/library-conventions.md`, `docs/architecture/dao-findall-ordering.md`, `docs/architecture/raw-jdbc-retirement.md`)
  - Spec-Authorized Behavioral Fix: `#6928` (`W2B-D10-07` deterministic inbox paging order & canonical `ANY_PROVIDER` deduplication)

---

## Scope & Purpose

Batch 3a replaces the Hospital Report Manager (HRM) persistence layer — seven Jakarta Persistence entities and seven Spring `@Repository` persistence components — while maintaining 100% schema compatibility with existing Ontario clinic MariaDB tables (including OSCAR 19 migrated databases and CDS Export read contracts) and full binary/source compatibility for all non-target callers.

### Component Partition

1. **Tier B Preserved Public Entities (6 — keep package, class name, SQL table compatibility, and caller-invoked public API; author all internals cleanly from scratch):**
   - `io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory`
   - `io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument`
   - `io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentComment`
   - `io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentSubClass`
   - `io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic`
   - `io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider`

2. **Tier B Preserved Public DAOs (5 — keep package, class name, `@Repository` stereotype, non-`final` class declaration, `AbstractDaoImpl<T>` inheritance, and active caller-invoked public API):**
   - `io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao`
   - `io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentCommentDao`
   - `io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao`
   - `io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao`
   - `io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao`

3. **Fresh CARLOS MVC Replacements for Zero-External-Caller Internal Components (3 — MUST use completely fresh domain nouns in Java-style acronym casing per `layer-names.md`; NEVER reuse any legacy class name or case-only variant):**
   - **Facility Subclass Rule Entity** (e.g., `HrmFacilitySubClassRule` in `io.github.carlos_emr.carlos.hospitalReportManager.model`): JPA entity explicitly mapped to existing SQL table `HRMSubClass`, using fresh domain naming and DDL-derived fields.
   - **Report Subclass Assignment Repository** (e.g., `HrmReportSubClassAssignmentRepository` in `io.github.carlos_emr.carlos.hospitalReportManager.dao`): non-`final` `@Repository` extending `AbstractDaoImpl<HRMDocumentSubClass>` for managing rows in table `HRMDocumentSubClass`.
   - **Facility Subclass Rule Repository** (e.g., `HrmFacilitySubClassRuleRepository` in `io.github.carlos_emr.carlos.hospitalReportManager.dao`): non-`final` `@Repository` extending `AbstractDaoImpl<HrmFacilitySubClassRule>` for querying and persisting rows in SQL table `HRMSubClass`.

### Phase C Staged Migration Context

- Batch 3a introduces the three fresh CARLOS MVC components cleanly so Batch 3b (HRM parsers/services) and Batch 7 (HRM actions/JSPs) depend strictly on the fresh components.
- Batch 3a does NOT introduce any database schema changes or Flyway migrations; all seven entities map to the existing production MariaDB tables verbatim.

---

## External Contracts

### 1. Tier A MariaDB Table & Column Schemas (Strictly Alphabetical DDL Reference)

All entities MUST extend `io.github.carlos_emr.carlos.commn.model.AbstractModel<Integer>`, expose an auto-increment `Integer` primary key `id`, and map exact column names and types compatible with both MariaDB (`InnoDB`, `utf8mb4_general_ci`) and H2 in-memory tests. Column listings below are ordered strictly alphabetically from `V1__baseline_schema.sql`, subsequent Flyway migrations, and `src/main/resources/cds-export/source-schema/HRM*.json`.

#### 1.1 Table `HRMCategory` (`HRMCategory`)
| Column | SQL Type | Nullability | Domain Property Type | Notes |
|---|---|---|---|---|
| `categoryName` | `VARCHAR(255)` | `NOT NULL` | `String` | Human-readable category name |
| `id` | `INT(11)` PK `AUTO_INCREMENT` | `NOT NULL` | `Integer` | Identity primary key |
| `sendingFacilityId` | `VARCHAR(50)` | `NULL` | `String` | Optional sending facility code |
| `subClassNameMnemonic` | `VARCHAR(255)` | `NULL` | `String` | Optional subclass mnemonic |

#### 1.2 Table `HRMDocument` (`HRMDocument`)
| Column | SQL Type | Nullability | Domain Property Type | Notes |
|---|---|---|---|---|
| `className` | `VARCHAR(255)` | `NULL` | `String` | Cached report class |
| `description` | `VARCHAR(255)` | `NULL` | `String` | Initialized to `""` on new instances; max 255 Unicode code points |
| `dob` | `VARCHAR(10)` | `NULL` | `String` | Cached patient DOB (`YYYY-MM-DD`) |
| `formattedName` | `VARCHAR(100)` | `NULL` | `String` | Cached patient formatted name |
| `gender` | `VARCHAR(1)` | `NULL` | `String` | Cached patient gender code |
| `hcn` | `VARCHAR(20)` | `NULL` | `String` | Cached patient health card number |
| `hrmCategoryId` | `INT(11)` | `NULL` | `Integer` | Optional FK to `HRMCategory.id` |
| `id` | `INT(11)` PK `AUTO_INCREMENT` | `NOT NULL` | `Integer` | Identity primary key |
| `numDuplicatesReceived` | `INT(11)` | `NULL` | `Integer` | Duplicate reception counter |
| `parentReport` | `INT(11)` | `NULL` | `Integer` | Parent `HRMDocument.id` for child/version reports (`NULL` or `<= 0` on root) |
| `recipientId` | `VARCHAR(15)` | `NULL` | `String` | Cached delivery user ID |
| `recipientName` | `VARCHAR(255)` | `NULL` | `String` | Cached delivery provider name |
| `recipientProviderNo` | `VARCHAR(25)` | `NULL` | `String` | Matched local provider number |
| `reportDate` | `DATETIME` | `NULL` | `Date` | Clinical observation/event date |
| `reportFile` | `VARCHAR(255)` | `NULL` | `String` | Stored filename or path within `DOCUMENT_DIR` |
| `reportHash` | `VARCHAR(64)` | `NULL` | `String` | Full report hash (used by viewer/download) |
| `reportLessDemographicInfoHash` | `VARCHAR(64)` | `NULL` | `String` | Hash excluding demographic info |
| `reportLessTransactionInfoHash` | `VARCHAR(64)` | `NULL` | `String` | Hash excluding transaction info |
| `reportStatus` | `VARCHAR(10)` | `NULL` | `String` | Single-char HRM status (`P`, `D`, `S`, `C`) |
| `reportType` | `VARCHAR(50)` | `NULL` | `String` | Report class/type label |
| `sourceFacility` | `VARCHAR(120)` | `NULL` | `String` | Sending facility identifier/name |
| `sourceFacilityReportNo` | `VARCHAR(100)` | `NULL` | `String` | Facility report identifier |
| `subClassName` | `VARCHAR(255)` | `NULL` | `String` | Cached report subclass |
| `timeReceived` | `DATETIME` | `NULL` | `Date` | Reception timestamp |
| `unmatchedProviders` | `VARCHAR(255)` | `NULL` | `String` | Unmatched recipient metadata |

Non-column properties and entity associations on `HRMDocument`:
- Computed/non-persisted `displayName` (`String`, never persisted to SQL).
- Eagerly fetched child associations joined by foreign-key column `hrmDocumentId` on each child table:
  - `matchedDemographics` (`List<HRMDocumentToDemographic>`, initialized empty on new instances).
  - `matchedProviders` (`Set<HRMDocumentToProvider>`, initialized empty on new instances).
  - `accompanyingSubClasses` (`Set<HRMDocumentSubClass>`, initialized empty on new instances).

#### 1.3 Table `HRMDocumentComment` (`HRMDocumentComment`)
| Column | SQL Type | Nullability | Domain Property Type | Notes |
|---|---|---|---|---|
| `comment` | `MEDIUMTEXT` | `NULL` | `String` | Upgraded from `TEXT` by `V1.0.59.27` |
| `commentTime` | `DATETIME` | `NULL` | `Date` | Comment creation timestamp |
| `deleted` | `TINYINT(1)` | `NULL` | `Boolean` | Initialized to `Boolean.FALSE` on new instances |
| `hrmDocumentId` | `INT(11)` | `NULL` | `Integer` | Owning `HRMDocument.id` |
| `id` | `INT(11)` PK `AUTO_INCREMENT` | `NOT NULL` | `Integer` | Identity primary key |
| `providerNo` | `VARCHAR(20)` | `NULL` | `String` | Commenting provider |

#### 1.4 Table `HRMDocumentSubClass` (`HRMDocumentSubClass`)
| Column | SQL Type | Nullability | Domain Property Type | Notes |
|---|---|---|---|---|
| `hrmDocumentId` | `INT(11)` | `NULL` | `Integer` | Owning `HRMDocument.id` |
| `id` | `INT(11)` PK `AUTO_INCREMENT` | `NOT NULL` | `Integer` | Identity primary key |
| `isActive` | `TINYINT(4)` | `NOT NULL` | `boolean` | Primitive `boolean`; `true` marks clinician-selected active subclass |
| `sendingFacilityId` | `VARCHAR(50)` | `NULL` | `String` | Facility identifier |
| `subClass` | `VARCHAR(50)` | `NULL` | `String` | Accompanying subclass code |
| `subClassDateTime` | `DATE` | `NULL` | `Date` | Observation date |
| `subClassDescription` | `VARCHAR(255)` | `NULL` | `String` | Accompanying description |
| `subClassMnemonic` | `VARCHAR(50)` | `NULL` | `String` | Accompanying mnemonic |

#### 1.5 Table `HRMDocumentToDemographic` (`HRMDocumentToDemographic`)
| Column | SQL Type | Nullability | Domain Property Type | Notes |
|---|---|---|---|---|
| `cds_patient_key` | `DECIMAL(20,0) VIRTUAL INVISIBLE` | `NULL` | *(unmapped)* | MariaDB generated column (`V1.0.59.44`); MUST NOT be mapped as a writable JPA attribute |
| `demographicNo` | `VARCHAR(20)` (legacy SQL) | `NULL` | `Integer` | Mapped as `Integer`; indexed by `idx_demographicNo_hd` |
| `hrmDocumentId` | `VARCHAR(20)` (legacy SQL) | `NULL` | `Integer` | Mapped as `Integer`; indexed by `idx_hrmDocumentId_hd` |
| `id` | `INT(11)` PK `AUTO_INCREMENT` | `NOT NULL` | `Integer` | Identity primary key |
| `timeAssigned` | `DATETIME` | `NULL` | `Date` | Link timestamp |

#### 1.6 Table `HRMDocumentToProvider` (`HRMDocumentToProvider`)
| Column | SQL Type | Nullability | Domain Property Type | Notes |
|---|---|---|---|---|
| `filed` | `TINYINT(1)` | `NULL` | *(unmapped)* | Legacy column preserved in table DDL |
| `hrmDocumentId` | `VARCHAR(20)` (legacy SQL) | `NULL` | `Integer` | Mapped as `Integer`; indexed by `idx_hrmDocumentId_hp` |
| `id` | `INT(11)` PK `AUTO_INCREMENT` | `NOT NULL` | `Integer` | Identity primary key |
| `mrpDemographicNo` | `INT(11)` | `NULL` | `Integer` | Added by `V1.0.39`; non-null iff row was created solely by automatic MRP linking rule for that patient |
| `providerNo` | `VARCHAR(20)` | `NULL` | `String` | Provider number or `"-1"` (unclaimed system sentinel) |
| `signedOff` | `INT(11)` | `NULL` | `Integer` | Initialized to `0` (`0` = unsigned, `1` = signed off) |
| `signedOffTimestamp` | `DATETIME` | `NULL` | `Date` | Timestamp of sign-off |
| `viewed` | `INT(11)` | `NULL` | `Integer` | Initialized to `0` (`0` = unviewed, `1` = viewed) |

#### 1.7 SQL Table `HRMSubClass` (Fresh CARLOS MVC Entity mapped via JPA `@Table` to table `HRMSubClass`)
| Column | SQL Type | Nullability | Domain Property Type | Notes |
|---|---|---|---|---|
| `className` | `VARCHAR(255)` | `NULL` | `String` | Report class name |
| `hrmCategoryId` | `INT(11)` | `NULL` | `HRMCategory` association (or FK) | Optional association to `HRMCategory` via `hrmCategoryId` |
| `id` | `INT(11)` PK `AUTO_INCREMENT` | `NOT NULL` | `Integer` | Identity primary key |
| `sendingFacilityId` | `VARCHAR(50)` | `NOT NULL` | `String` | Facility identifier (`"*"` or blank/null treated as wildcard when resolving) |
| `subClassDescription` | `VARCHAR(255)` | `NULL` | `String` | Display description |
| `subClassMnemonic` | `VARCHAR(255)` | `NULL` | `String` | Optional subclass mnemonic |
| `subClassName` | `VARCHAR(255)` | `NULL` | `String` | Subclass name |

---

### 2. Tier B Public Java API Contracts (Active Caller-Required Signatures, Alphabetical)

#### 2.1 `HRMCategory`
- Public no-arg constructor `HRMCategory()`.
- `@Override public Integer getId()`
- Public getters/setters for `categoryName`, `sendingFacilityId`, `subClassNameMnemonic`.

#### 2.2 `HRMDocument`
- Public no-arg constructor `HRMDocument()`.
- `public static final int DESCRIPTION_MAX_LENGTH = 255;`
- Public static comparators:
  - `public static final Comparator<HRMDocument> HRM_DATE_COMPARATOR` (ascending by `timeReceived`)
  - `public static final Comparator<HRMDocument> HRM_TYPE_COMPARATOR` (ascending by `reportType`)
  - `public static final Comparator<HRMDocument> REPORT_DATE_COMPARATOR` (ascending by `reportDate`)
- `public static boolean descriptionFits(String description)`
- `@Override public Integer getId()` and public getters/setters for every persistent column, `displayName`, `matchedDemographics`, `matchedProviders`, and `accompanyingSubClasses`.

#### 2.3 `HRMDocumentComment`
- Public no-arg constructor `HRMDocumentComment()`.
- `@Override public Integer getId()`
- Public getters/setters for `comment`, `commentTime`, `deleted` (`isDeleted()`/`setDeleted(Boolean)`), `hrmDocumentId`, `providerNo`.

#### 2.4 `HRMDocumentSubClass`
- Public no-arg constructor `HRMDocumentSubClass()`.
- `@Override public Integer getId()`
- Public getters/setters for `active` (`isActive()`/`setActive(boolean)`), `hrmDocumentId`, `sendingFacilityId`, `subClass`, `subClassDateTime`, `subClassDescription`, `subClassMnemonic`.

#### 2.5 `HRMDocumentToDemographic`
- Public no-arg constructor `HRMDocumentToDemographic()`.
- `@Override public Integer getId()`
- Public getters/setters for `demographicNo`, `hrmDocumentId`, `timeAssigned`.

#### 2.6 `HRMDocumentToProvider`
- Public no-arg constructor `HRMDocumentToProvider()` initializing `signedOff = 0` and `viewed = 0`.
- `@Override public Integer getId()`
- Public getters/setters for `hrmDocumentId`, `mrpDemographicNo`, `providerNo`, `signedOff`, `signedOffTimestamp`, `viewed`.

#### 2.7 `HRMCategoryDao` (`@Repository`, non-`final`, `extends AbstractDaoImpl<HRMCategory>`)
- `public HRMCategoryDao()`
- `public List<HRMCategory> findAll()`
- `public List<HRMCategory> findById(int id)`
- `public HRMCategory findBySubClassNameMnemonic(String sendingFacilityId, String subClassNameMnemonic)`
- `public HRMCategory findBySubClassNameMnemonic(String subClassNameMnemonic)`
- `public List<HRMCategory> search(String q)`

#### 2.8 `HRMDocumentCommentDao` (`@Repository`, non-`final`, `extends AbstractDaoImpl<HRMDocumentComment>`)
- `public HRMDocumentCommentDao()`
- `public void deleteComment(Integer commentId)`
- `public List<HRMDocumentComment> getCommentsForDocument(Integer documentId)`

#### 2.9 `HRMDocumentDao` (`@Repository`, non-`final`, `extends AbstractDaoImpl<HRMDocument>`)
- `public HRMDocumentDao()`
- `public List<HRMDocument> findAll()`
- `public List<HRMDocument> findAll(int offset, int limit)`
- `public List<HRMDocument> findAllDocumentsWithRelationship(Integer docId)`
- `public List<Integer> findAllWithSameNoDemographicInfoHash(String hash)`
- `public List<Integer> findByHash(String hash)`
- `public List<HRMDocument> findById(int id)`
- `public HRMDocument findForUpdate(int id)`
- `public List<HRMDocument> getAllChildrenOf(Integer docId)`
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
*(Zero-caller legacy consultation attachment helper is intentionally omitted.)*

#### 2.11 `HRMDocumentToProviderDao` (`@Repository`, non-`final`, `extends AbstractDaoImpl<HRMDocumentToProvider>`)
- `public record PatientSearch(String firstName, String lastName, String hin)` with `public static PatientSearch from(String firstName, String lastName, String hin)`
- `public HRMDocumentToProviderDao()`
- `public int deleteAutomaticRouting(Integer routingId)`
- `public int deleteByHrmDocumentIdAndProviderNo(Integer hrmDocumentId, String providerNo)`
- `public int deleteById(Integer routingId)` *(optional/recommended bulk JPQL helper for Hibernate 7 safe single-row removal)*
- `public List<HRMDocumentToProvider> findByHrmDocumentId(Integer hrmDocumentId)`
- `public HRMDocumentToProvider findByHrmDocumentIdAndProviderNo(Integer hrmDocumentId, String providerNo)`
- `public List<HRMDocumentToProvider> findByHrmDocumentIdAndProviderNoList(Integer hrmDocumentId, String providerNo)`
- `public List<HRMDocumentToProvider> findForInbox(String providerNo, List<Integer> demographicNumbers, PatientSearch patient, Date newestDate, Date oldestDate, Integer viewed, Integer signedOff, boolean isPaged, Integer page, Integer pageSize, Date signedOffSince)`
- `public List<HRMDocumentToProvider> findSignedByHrmDocumentId(Integer hrmDocumentId)`
*(Zero-caller legacy methods — paged-by-provider, limit-filter overloads, no-system-user filter, and provider unsigned count — are intentionally omitted.)*

---

## Behavioral Requirements

### BR-3A-01: Typed Queries, Dependency Injection & Entity Defaults
1. **Type-Safe JPA Queries:** All JPQL `SELECT` queries across Batch 3a DAOs MUST use JPA `TypedQuery<T>` (`entityManager.createQuery(jpql, ResultClass.class)`) rather than raw untyped `Query` casts.
2. **Spring Dependency Injection:** `HRMDocumentToProviderDao` MUST accept `SystemPreferencesDao` via `@Autowired` (e.g., optional `@Autowired(required = false)` field/setter injection or constructor injection with no-arg fallback resolving `SpringUtils.getBean(SystemPreferencesDao.class)` only when not injected), so both Spring-managed contexts and isolated unit tests work cleanly.
3. **`HRMDocument.descriptionFits` Unicode Code-Point Limit:**
   - `HRMDocument.DESCRIPTION_MAX_LENGTH` MUST equal `255`.
   - `HRMDocument.descriptionFits(null)` MUST return `true`.
   - `HRMDocument.descriptionFits(s)` MUST evaluate `s.codePointCount(0, s.length()) <= 255` (NOT `s.length() <= 255`), so 255 supplementary-plane Unicode characters (510 UTF-16 `char` units) return `true`, while 256 Unicode code points return `false`, matching MariaDB `utf8mb4 VARCHAR(255)` character semantics.
   - Default `description` on a newly constructed `HRMDocument` MUST be `""` (empty string, not `null`).
4. **`HRMDocumentToProvider` Defaults:**
   - Newly constructed `HRMDocumentToProvider` instances MUST initialize `signedOff = 0` and `viewed = 0`, and `mrpDemographicNo = null`. Every code path that creates or revokes a provider routing row MUST persist `signedOff = 0` (never `null`).

### BR-3A-02: `HRMDocument` Comparators
- `HRM_DATE_COMPARATOR` compares `timeReceived` ascending; `REPORT_DATE_COMPARATOR` compares `reportDate` ascending; `HRM_TYPE_COMPARATOR` compares `reportType` ascending.
- Non-null values MUST preserve standard ascending `Comparable.compareTo` ordering (null-safe comparison is recommended).

### BR-3A-03: `HRMCategoryDao` Queries
- `findById(int id)` returns matching rows (0 or 1 element list).
- `findAll()` returns all rows deterministically ordered by `id ASC`.
- `findBySubClassNameMnemonic(String sendingFacilityId, String subClassNameMnemonic)` filters by both mnemonic and sending facility and returns a single matching `HRMCategory` or `null` when absent.
- `findBySubClassNameMnemonic(String subClassNameMnemonic)` filters by mnemonic and returns a single matching `HRMCategory` or `null` when absent (handling empty results safely without throwing `NoResultException`).
- `search(String q)` matches prefix `q + "%"` against `categoryName` OR `subClassNameMnemonic` using bound parameters (`LIKE`), ordered deterministically by `id ASC`.

### BR-3A-04: `HRMDocumentCommentDao` Soft Delete & Ordering
- `getCommentsForDocument(Integer documentId)` returns non-deleted comments (`hrmDocumentId = :docId AND deleted = false`) ordered by `commentTime DESC, id DESC`.
- `deleteComment(Integer commentId)` loads the comment via `find(commentId)`; if present, sets `deleted = true` and `merge`s it; if absent, performs no write and throws no exception.

### BR-3A-05: `HRMDocumentDao` Repair Admission, Locking, Relationships & Allowlisted Querying
1. **Repair Native Queries (Bypass Cache):**
   - `reportFileForRepair(int id)` executes a parameterized native SQL lookup of `reportFile` for `id` with `org.hibernate.cacheable = false` and `jakarta.persistence.query.timeout = 3000`, returning `null` if no row exists or the column value otherwise.
   - `requireRepairAdmission()` executes a native SQL probe reading at most 1 row from `HRMDocument` with `org.hibernate.cacheable = false` and `jakarta.persistence.query.timeout = 3000` to establish transaction admission even when `HRMDocument` is empty.
2. **Pessimistic Row Locking:**
   - `findForUpdate(int id)` acquires a `LockModeType.PESSIMISTIC_WRITE` lock on `HRMDocument` via `entityManager.find(HRMDocument.class, id, LockModeType.PESSIMISTIC_WRITE)`.
3. **Deterministic Listing & Hash Lookups:**
   - `findAll()` and `findAll(int offset, int limit)` MUST order by `id ASC`.
   - `findByHash(String hash)` returns distinct `id` values matching `reportHash = :hash`.
   - `findAllWithSameNoDemographicInfoHash(String hash)` MUST always return a non-null `List<Integer>` containing no `null` elements: it first queries distinct non-null parent IDs (or checks if all matching rows have `null` `parentReport`, in which case it falls back to distinct `id` values for the same `reportLessDemographicInfoHash`), returning an empty list when no rows match.
4. **Parent-Child Version Relationships:**
   - `findAllDocumentsWithRelationship(Integer docId)` loads `docId`; returns an empty list if not found.
     - If `parentReport != null && parentReport > 0 && !parentReport.equals(docId)` (child document): returns the parent row followed by all sibling/child rows referencing that `parentReport`, ordered by `id ASC`.
     - Otherwise (root document, including `parentReport == null` or `parentReport <= 0`): returns the root row and all child rows whose `parentReport = docId`, ordered by `id ASC`.
   - `getAllChildrenOf(Integer docId)` returns rows where `parentReport = docId AND id != docId`, ordered by `id ASC`.
5. **DataTables Inbox Query & Strict `ORDER BY` Allowlist:**
   - `query(...)` and `queryForCount(...)` MUST NOT duplicate documents when a report has multiple provider routing rows: filter provider predicates via an `EXISTS` subquery against `HRMDocumentToProvider` (or `SELECT DISTINCT` with matching `COUNT(DISTINCT x.id)` in `queryForCount`).
   - Restrict to root reports (`x.parentReport IS NULL OR x.parentReport <= 0`, supporting legacy OSCAR 19 rows with `parentReport = 0`).
   - When `demographicUnmatched` is `true`, restrict to reports with no rows in `HRMDocumentToDemographic` (e.g., `NOT EXISTS` or empty collection).
   - Provider filtering inside the provider predicate:
     - When `providerUnmatched` is `true`: match `providerNo = '-1'` (bound parameter; `noSignOff` is NOT applied).
     - When `providerUnmatched` is `false`: if `providerNo != null`, match `providerNo = :providerNo`; if `noSignOff` is `true`, match strict `signedOff = 0`.
   - `orderColumn` MUST be validated against an immutable static allowlist mapping the 5 permitted sort keys (`formattedName`, `dob`, `reportDate`, `timeReceived`, `sourceFacility`) to their corresponding `HRMDocument` properties.
   - `orderDirection` MUST be case-insensitively `"ASC"` or `"DESC"`.
   - If `orderColumn` is non-null and not in the allowlist, OR `orderDirection` is non-null and neither `"ASC"` nor `"DESC"`, log a sanitized warning (`LogSafe.sanitize`) and omit the `ORDER BY` clause completely (never interpolate untrusted strings into JPQL).
   - `query(...)` applies `setFirstResult(start)` and `setMaxResults(length)`, appending a deterministic tie-breaker (`x.id ASC`) when ordering; `queryForCount(...)` applies identical `WHERE` predicates and returns the exact `long` count of distinct matching documents.

### BR-3A-06: `HRMDocumentToDemographicDao` Bulk Delete & Attachment/Ownership Queries
1. **Bulk JPQL Delete (Hibernate 7 Safety):**
   - `deleteByHrmDocumentId(Integer hrmDocumentId)` MUST execute a bulk JPQL `DELETE` against `HRMDocumentToDemographic` filtered by `hrmDocumentId` and return `executeUpdate()`. It MUST NOT load and pass entities to `entityManager.remove(...)`, because callers holding `HRMDocumentDao.findForUpdate` have eagerly loaded `HRMDocument.matchedDemographics`, where `remove()` leaves stale references in the persistence context and triggers Hibernate 7 `TransientPropertyValueException` on flush.
2. **Demographic & Document Lookups:**
   - `findByDemographicNo(String demographicNo)` parses `Integer.parseInt(demographicNo)`, joins `HRMDocument` on `hrmDocumentId = id`, filters by `demographicNo`, and orders by `reportDate DESC, id DESC`.
   - `findByHrmDocumentId(Integer hrmDocumentId)` returns all links for `hrmDocumentId` ordered by `id ASC`.
   - `@Deprecated findByHrmDocumentId(String hrmDocumentId)` preserves the legacy `String` parameter overload (used by `v2018/HRM2Action`). When `hrmDocumentId` is numeric, parse cleanly to `Integer` before binding against `Integer hrmDocumentId` (returning an empty list if null/blank/non-numeric) so Hibernate 7 never fails with a `String`-to-`Integer` parameter type mismatch.
3. **eForm Attachment Query:**
   - `findHRMDocumentsAttachedToEForm(String fdid)` returns an empty list without querying for `null`, empty string, case-insensitive `"null"`, or non-integer values; otherwise returns `HRMDocumentToDemographic` rows whose `hrmDocumentId` appears in `EFormDocs` with `fdid = :fdid AND docType = 'H' AND deleted IS NULL`.
4. **Patient Ownership Check:**
   - `findHrmIdsForDemographic(Integer demographicNo, Collection<Integer> hrmDocumentIds)` MUST return an empty non-null list immediately without querying if `demographicNo == null`, `hrmDocumentIds == null`, or `hrmDocumentIds.isEmpty()`. Otherwise returns distinct `hrmDocumentId` values linked to `demographicNo` within `hrmDocumentIds`.

### BR-3A-07: `HRMDocumentToProviderDao` Inbox Paging, Strict `signedOff = 0`, Bulk Deletes & `#6928` (`W2B-D10-07`) Spec-Authorized Fix
1. **`PatientSearch` Record:**
   - `PatientSearch.from(firstName, lastName, hin)` strips leading/trailing whitespace on each argument to `null`; returns `null` when all three normalized values are `null`, otherwise returns `new PatientSearch(given, surname, healthNumber)`.
2. **`findForInbox` Filtering:**
   - Joins `HRMDocument` on `hrmDocumentId = id`.
   - Matches `providerNo LIKE :providerNo` (supports exact provider, `"-1"` unclaimed, or `"%"` any provider).
   - Demographic filter:
     - Singleton `[0]`: filters unmatched reports (documents with no row in `HRMDocumentToDemographic`).
     - Non-empty list other than `[0]`: restricts to documents linked to any demographic in `demographicNumbers`.
   - When `patient != null`: restricts via an `EXISTS` subquery joining `HRMDocumentToDemographic` and `Demographic` with case-insensitive substring `LIKE` on `firstName` OR `alias`, case-insensitive substring `LIKE` on `lastName`, and substring `LIKE` on `hin` (`"%" + value + "%"`).
   - Date search type resolved via injected `SystemPreferencesDao.findPreferenceByName(SystemPreferences.LAB_DISPLAY_PREFERENCE_KEYS.inboxDateSearchType)`: `"receivedCreated"` filters `timeReceived`; default (`"serviceObservation"` or absent/empty) filters `reportDate`. Bounds `newestDate` (`<=`) and `oldestDate` (`>=`) are inclusive.
   - `viewed != 2` filters `viewed = :viewed`.
   - `signedOff != 2` filters strictly `signedOff = :signedOff` (keeping strict `signedOff = 0` parity with `InboxCategoryDao` and `HrmProviderRoutingService`; do NOT widen to `signedOff IS NULL`).
   - `signedOffSince != null` filters `signedOffTimestamp >= :signedOffSince`.
3. **Spec-Authorized Behavioral Fix (`#6928` `W2B-D10-07`) — Deterministic `ORDER BY` & `ANY_PROVIDER` Deduplication on `findForInbox`:**
   - `findForInbox` MUST append a deterministic `ORDER BY` clause before applying pagination (`setFirstResult(page * pageSize)` / `setMaxResults(pageSize)`): order by the active date column (`timeReceived DESC` for `"receivedCreated"`, else `reportDate DESC`), followed by deterministic tie-breakers on document ID descending and routing row ID descending.
   - When `providerNo` is `"%"` (any-provider inbox search), `findForInbox` MUST return at most one canonical routing row per `hrmDocumentId` matching the active filter predicates (e.g., constraining the routing row ID to the maximum matching routing row ID per `hrmDocumentId` under the same `viewed`/`signedOff`/`signedOffSince` predicates), so paginated `ANY_PROVIDER` queries NEVER return duplicate documents across pages or suffer empty-slice page truncation.
4. **Bulk JPQL Deletes (Hibernate 7 Safety):**
   - `deleteByHrmDocumentIdAndProviderNo(Integer hrmDocumentId, String providerNo)` MUST execute a bulk JPQL `DELETE` filtered by `hrmDocumentId` and `providerNo`, returning the deleted row count.
   - `deleteAutomaticRouting(Integer routingId)` MUST execute a bulk JPQL `DELETE` filtered by `id = :id AND mrpDemographicNo IS NOT NULL`, returning the deleted row count. Manual/independent rows (`mrpDemographicNo IS NULL`) MUST NEVER be deleted by this method.
   - Single-row deletion by ID (used when a clinician removes a provider assignment while `HRMDocument` is locked in the same persistence context) MUST also use bulk JPQL `DELETE` (not `entityManager.remove(...)`) so Hibernate 7 never fails on the managed eager `matchedProviders` collection.
5. **Active Provider Routing Lookups:**
   - `findByHrmDocumentId(hrmDocumentId)` returns all routing rows for `hrmDocumentId`.
   - `findByHrmDocumentIdAndProviderNo(hrmDocumentId, providerNo)` orders deterministically by `id ASC` and returns `null` when empty or the last element when non-empty.
   - `findByHrmDocumentIdAndProviderNoList(hrmDocumentId, providerNo)` returns all matching rows.
   - `findSignedByHrmDocumentId(hrmDocumentId)` filters `hrmDocumentId` with `signedOff = 1`.

### BR-3A-08: Fresh CARLOS MVC Report-Subclass & Facility-Rule Repositories
1. **Report Subclass Assignment Repository (for `HRMDocumentSubClass`):**
   - Query all subclass rows for `hrmDocumentId` ordered by `id ASC`.
   - Query active (`isActive = true`) subclass rows for `hrmDocumentId` ordered by `id ASC`.
   - Bulk deactivate all subclass rows for `hrmDocumentId` via JPQL `UPDATE`, returning `true` iff `executeUpdate() > 0`.
2. **Facility Subclass Rule Repository (for fresh entity mapped to SQL table `HRMSubClass`):**
   - List all rules ordered by `id ASC`.
   - Exact lookup by `(className, subClassName, sendingFacilityId)` plus optional `subClassMnemonic` (included in predicate only when `subClassMnemonic != null`), ordered by `id ASC`, `setMaxResults(1)`, returning match or `null`.
   - Applicable lookup: attempts exact lookup with `sendingFacilityId` first; if absent, falls back to facility-agnostic lookup (matching wildcard `"*"` or blank/null facility, or any facility for `(className, subClassName)` plus optional `subClassMnemonic`), ordered by `id ASC`, `setMaxResults(1)`, returning match or `null`.

---

## Security & Privacy

1. **Zero SQL/JPQL Injection:** Every query parameter MUST be bound via JPQL/native named or positional parameters. Dynamic `ORDER BY` in `HRMDocumentDao` MUST resolve strictly through an immutable static allowlist map and strict `ASC`/`DESC` normalization; untrusted inputs MUST NEVER be concatenated into query strings.
2. **Zero PHI in Logs:** Warning/error logs (e.g., invalid `orderColumn`/`orderDirection`, invalid numeric `fdid`) MUST sanitize values via `LogSafe.sanitize(...)` or omit raw patient identifiers (`hcn`, `formattedName`, `dob`, `comment`).
3. **Ownership & Access Integrity:**
   - `HRMDocumentToDemographicDao.findHrmIdsForDemographic` is an anti-IDOR ownership gate used before attaching HRM reports to consultations/referrals; empty or null inputs MUST fail closed to an empty list without executing an unconstrained query.
   - `HRMDocumentToProviderDao.deleteAutomaticRouting` MUST enforce `mrpDemographicNo IS NOT NULL` in SQL so automatic reconciliation cannot delete independent provider assignments.
4. **Persistence Context & Concurrency Integrity:**
   - `HRMDocumentDao.findForUpdate` acquires `PESSIMISTIC_WRITE` so concurrent link/unlink/routing mutations serialize per report.
   - Bulk DML methods (`deleteByHrmDocumentId`, `deleteByHrmDocumentIdAndProviderNo`, `deleteAutomaticRouting`, and single-routing-row delete) MUST use JPQL `DELETE` to avoid Hibernate 7 `TransientPropertyValueException` against `HRMDocument`'s eager collections.
   - `reportFileForRepair` and `requireRepairAdmission` MUST disable Hibernate caching (`org.hibernate.cacheable = false`) and enforce a 3000 ms query timeout.

---

## Acceptance Criteria

1. **Compilation & Clean Architecture:**
   - All 6 Tier B entities, 5 Tier B DAOs, and 3 fresh CARLOS MVC components compile cleanly under Java 25 (`<release>25</release>`) with zero Checkstyle/SpotBugs/PMD violations, CARLOS `GPL-2.0-or-later` headers, `TypedQuery<T>`, and non-`final` `@Repository` classes.
   - All active Tier B public signatures listed in `## External Contracts` match verbatim so every non-target caller compiles unchanged.
   - All 3 fresh internal components use completely fresh domain nouns in Java-style acronym casing (`Hrm*`) and do not reuse any legacy Tier C class name or case-only variant.
2. **Characterization & Unit Test Verification:**
   - `Batch3aCharacterizationTest` passes 100% (both Tier A/B parity tests and `#6928` `W2B-D10-07` Spec-Authorized Fix assertions).
   - Fresh Role B JUnit 5 BDD unit & integration tests (H2 + MariaDB) verify:
     - `HRMDocument.descriptionFits()` at 255 ASCII chars, 255 4-byte emoji (510 UTF-16 chars), 256 code points, and `null`.
     - `HRMDocumentDao.query()` and `queryForCount()` allowlist acceptance/rejection (SQLi payload ignored safely), `EXISTS`/`DISTINCT` deduplication across multiple provider routes, and `parentReport IS NULL OR parentReport <= 0` root filtering.
     - `HRMDocumentDao.findForUpdate()`, `reportFileForRepair()`, `requireRepairAdmission()`, `findAllDocumentsWithRelationship()`, and non-null `List<Integer>` from `findAllWithSameNoDemographicInfoHash()`.
     - Bulk JPQL `DELETE` methods succeeding cleanly inside a transaction holding `HRMDocumentDao.findForUpdate()` without `TransientPropertyValueException`.
     - `HRMDocumentToProviderDao.deleteAutomaticRouting()` deleting only rows with non-null `mrpDemographicNo` while preserving rows with `mrpDemographicNo == null`, and strict `signedOff = 0` filtering with `signedOff = 0`/`viewed = 0` defaults.
     - `HRMDocumentToProviderDao.findForInbox()` deterministic `ORDER BY` across pages, `@Autowired SystemPreferencesDao` resolution, and zero duplicate documents / zero premature empty slices under `ANY_PROVIDER` (`"%"`).
     - Fresh SQL table `HRMSubClass` entity and both fresh subclass repositories (exact facility match, facility-agnostic fallback, active subclass filtering, bulk deactivation).
3. **MariaDB & CDS Compatibility:**
   - Entity mappings validate cleanly against the production MariaDB schema (including unmapped `cds_patient_key` virtual invisible column on `HRMDocumentToDemographic` and `MEDIUMTEXT` `comment` on `HRMDocumentComment`) and `AbstractDaoFindAllOrderingIntegrationTest` passes on both H2 and MariaDB.
