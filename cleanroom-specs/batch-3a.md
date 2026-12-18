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

Batch 3a replaces the Hospital Report Manager (HRM) persistence layer — seven Jakarta Persistence (`@Entity`) domain models and seven Spring `@Repository` DAOs — while maintaining 100% schema compatibility with existing Ontario clinic MariaDB tables (including OSCAR 19 migrated databases and CDS Export read contracts) and full binary/source compatibility for all non-target callers.

### Component Partition

1. **Tier B Preserved Public Entities (6 — keep package, class name, JPA mapping, and caller-invoked public API; author all internals cleanly from scratch):**
   - `io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory`
   - `io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument`
   - `io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentComment`
   - `io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentSubClass`
   - `io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic`
   - `io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToProvider`

2. **Tier B Preserved Public DAOs (5 — keep package, class name, `@Repository` stereotype, non-`final` class declaration, `AbstractDaoImpl<T>` inheritance, and caller-invoked public API):**
   - `io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao`
   - `io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentCommentDao`
   - `io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao`
   - `io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao`
   - `io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao`

3. **Fresh CARLOS MVC Replacements for Zero-External-Caller Internal Components (3 — MUST use fresh CARLOS Java-style acronym naming per `layer-names.md`, NEVER legacy naming):**
   - **Facility Subclass Mapping Entity** (e.g., `HrmSubClassMapping` in `io.github.carlos_emr.carlos.hospitalReportManager.model`): `@Entity` explicitly mapped via JPA `@Table` to MariaDB table `HRMSubClass`.
   - **Document-Subclass Assignment DAO** (e.g., `HrmDocumentSubClassRepository` or `HrmDocumentSubClassDao` in `io.github.carlos_emr.carlos.hospitalReportManager.dao`): `@Repository` extending `AbstractDaoImpl<HRMDocumentSubClass>` for managing rows in table `HRMDocumentSubClass`.
   - **Facility Subclass Mapping DAO** (e.g., `HrmSubClassMappingDao` in `io.github.carlos_emr.carlos.hospitalReportManager.dao`): `@Repository` extending `AbstractDaoImpl<HrmSubClassMapping>` for querying and persisting mappings in table `HRMSubClass`.

### Phase C Staged Migration Context

- Batch 3a introduces the three fresh CARLOS MVC components cleanly so Batch 3b (HRM parsers/services) and Batch 7 (HRM actions/JSPs) depend strictly on the fresh components.
- Batch 3a does NOT introduce any database schema changes or Flyway migrations; all seven entities map to the existing production MariaDB tables verbatim.

---

## External Contracts

### 1. Tier A MariaDB Table & Column Schemas

All entities MUST extend `io.github.carlos_emr.carlos.commn.model.AbstractModel<Integer>`, declare `@Id @GeneratedValue(strategy = GenerationType.IDENTITY)` on `Integer id`, and map exact column names and types compatible with both MariaDB (`InnoDB`, `utf8mb4_general_ci`) and H2 in-memory tests.

#### 1.1 Table `HRMCategory` (`HRMCategory`)
| Column | SQL Type | Nullability | Java Field / Type | Notes |
|---|---|---|---|---|
| `id` | `INT(11)` PK `AUTO_INCREMENT` | `NOT NULL` | `Integer id` | `@Id @GeneratedValue(IDENTITY)` |
| `categoryName` | `VARCHAR(255)` | `NOT NULL` | `String categoryName` | Human-readable category name |
| `subClassNameMnemonic` | `VARCHAR(255)` | `NULL` | `String subClassNameMnemonic` | Optional subclass mnemonic |
| `sendingFacilityId` | `VARCHAR(50)` | `NULL` | `String sendingFacilityId` | Optional sending facility code |

#### 1.2 Table `HRMDocument` (`HRMDocument`)
| Column | SQL Type | Nullability | Java Field / Type | Notes |
|---|---|---|---|---|
| `id` | `INT(11)` PK `AUTO_INCREMENT` | `NOT NULL` | `Integer id` | `@Id @GeneratedValue(IDENTITY)` |
| `timeReceived` | `DATETIME` | `NULL` | `Date timeReceived` | Reception timestamp |
| `reportType` | `VARCHAR(50)` | `NULL` | `String reportType` | Report class/type label |
| `reportHash` | `VARCHAR(64)` | `NULL` | `String reportHash` | Full report hash (used by viewer/download) |
| `reportLessTransactionInfoHash` | `VARCHAR(64)` | `NULL` | `String reportLessTransactionInfoHash` | Hash excluding transaction info |
| `reportLessDemographicInfoHash` | `VARCHAR(64)` | `NULL` | `String reportLessDemographicInfoHash` | Hash excluding demographic info |
| `reportStatus` | `VARCHAR(10)` | `NULL` | `String reportStatus` | Single-char HRM status (`P`, `D`, `S`, `C`) |
| `reportFile` | `VARCHAR(255)` | `NULL` | `String reportFile` | Stored filename or path within `DOCUMENT_DIR` |
| `sourceFacility` | `VARCHAR(120)` | `NULL` | `String sourceFacility` | Sending facility identifier/name |
| `unmatchedProviders` | `VARCHAR(255)` | `NULL` | `String unmatchedProviders` | Unmatched recipient metadata |
| `numDuplicatesReceived` | `INT(11)` | `NULL` | `Integer numDuplicatesReceived` | Duplicate reception counter |
| `reportDate` | `DATETIME` | `NULL` | `Date reportDate` | Clinical observation/event date |
| `parentReport` | `INT(11)` | `NULL` | `Integer parentReport` | Parent `HRMDocument.id` for child/version reports (`NULL` on root) |
| `hrmCategoryId` | `INT(11)` | `NULL` | `Integer hrmCategoryId` | Optional FK to `HRMCategory.id` |
| `description` | `VARCHAR(255)` | `NULL` | `String description` | Default initialized to `""`; max 255 Unicode code points |
| `formattedName` | `VARCHAR(100)` | `NULL` | `String formattedName` | Cached patient formatted name |
| `dob` | `VARCHAR(10)` | `NULL` | `String dob` | Cached patient DOB (`YYYY-MM-DD`) |
| `gender` | `VARCHAR(1)` | `NULL` | `String gender` | Cached patient gender code |
| `hcn` | `VARCHAR(20)` | `NULL` | `String hcn` | Cached patient health card number |
| `recipientName` | `VARCHAR(255)` | `NULL` | `String recipientName` | Cached delivery provider name |
| `recipientId` | `VARCHAR(15)` | `NULL` | `String recipientId` | Cached delivery user ID |
| `recipientProviderNo` | `VARCHAR(25)` | `NULL` | `String recipientProviderNo` | Matched local provider number |
| `className` | `VARCHAR(255)` | `NULL` | `String className` | Cached report class |
| `subClassName` | `VARCHAR(255)` | `NULL` | `String subClassName` | Cached report subclass |
| `sourceFacilityReportNo` | `VARCHAR(100)` | `NULL` | `String sourceFacilityReportNo` | Facility report identifier |

Additional JPA / transient mappings on `HRMDocument`:
- `@Transient private String displayName;` (not persisted to SQL).
- `@OneToMany(fetch = FetchType.EAGER) @JoinColumn(name = "hrmDocumentId") private List<HRMDocumentToDemographic> matchedDemographics` (initialized to empty `ArrayList`).
- `@OneToMany(fetch = FetchType.EAGER) @JoinColumn(name = "hrmDocumentId") private Set<HRMDocumentToProvider> matchedProviders` (initialized to empty `HashSet`).
- `@OneToMany(fetch = FetchType.EAGER) @JoinColumn(name = "hrmDocumentId") private Set<HRMDocumentSubClass> accompanyingSubClasses` (initialized to empty `HashSet`).

#### 1.3 Table `HRMDocumentComment` (`HRMDocumentComment`)
| Column | SQL Type | Nullability | Java Field / Type | Notes |
|---|---|---|---|---|
| `id` | `INT(11)` PK `AUTO_INCREMENT` | `NOT NULL` | `Integer id` | `@Id @GeneratedValue(IDENTITY)` |
| `providerNo` | `VARCHAR(20)` | `NULL` | `String providerNo` | Commenting provider |
| `hrmDocumentId` | `INT(11)` | `NULL` | `Integer hrmDocumentId` | Owning `HRMDocument.id` |
| `comment` | `MEDIUMTEXT` | `NULL` | `String comment` | Upgraded from `TEXT` by `V1.0.59.27` |
| `commentTime` | `DATETIME` | `NULL` | `Date commentTime` | Comment creation timestamp |
| `deleted` | `TINYINT(1)` | `NULL` | `Boolean deleted` | Default initialized to `Boolean.FALSE` |

#### 1.4 Table `HRMDocumentSubClass` (`HRMDocumentSubClass`)
| Column | SQL Type | Nullability | Java Field / Type | Notes |
|---|---|---|---|---|
| `id` | `INT(11)` PK `AUTO_INCREMENT` | `NOT NULL` | `Integer id` | `@Id @GeneratedValue(IDENTITY)` |
| `hrmDocumentId` | `INT(11)` | `NULL` | `Integer hrmDocumentId` | Owning `HRMDocument.id` |
| `subClass` | `VARCHAR(50)` | `NULL` | `String subClass` | Accompanying subclass code |
| `subClassMnemonic` | `VARCHAR(50)` | `NULL` | `String subClassMnemonic` | Accompanying mnemonic |
| `subClassDescription` | `VARCHAR(255)` | `NULL` | `String subClassDescription` | Accompanying description |
| `subClassDateTime` | `DATE` | `NULL` | `Date subClassDateTime` | Observation date |
| `isActive` | `TINYINT(4)` | `NOT NULL` | `boolean isActive` | Primitive `boolean`; `true` marks clinician-selected active subclass |
| `sendingFacilityId` | `VARCHAR(50)` | `NULL` | `String sendingFacilityId` | Facility identifier |

#### 1.5 Table `HRMDocumentToDemographic` (`HRMDocumentToDemographic`)
| Column | SQL Type | Nullability | Java Field / Type | Notes |
|---|---|---|---|---|
| `id` | `INT(11)` PK `AUTO_INCREMENT` | `NOT NULL` | `Integer id` | `@Id @GeneratedValue(IDENTITY)` |
| `demographicNo` | `VARCHAR(20)` (legacy SQL) | `NULL` | `Integer demographicNo` | Mapped as `Integer`; indexed by `idx_demographicNo_hd` |
| `hrmDocumentId` | `VARCHAR(20)` (legacy SQL) | `NULL` | `Integer hrmDocumentId` | Mapped as `Integer`; indexed by `idx_hrmDocumentId_hd` |
| `timeAssigned` | `DATETIME` | `NULL` | `Date timeAssigned` | Link timestamp |
| `cds_patient_key` | `DECIMAL(20,0) VIRTUAL INVISIBLE` | `NULL` | *(unmapped)* | MariaDB generated column (`V1.0.59.44`); MUST NOT be mapped as a writable JPA attribute |

#### 1.6 Table `HRMDocumentToProvider` (`HRMDocumentToProvider`)
| Column | SQL Type | Nullability | Java Field / Type | Notes |
|---|---|---|---|---|
| `id` | `INT(11)` PK `AUTO_INCREMENT` | `NOT NULL` | `Integer id` | `@Id @GeneratedValue(IDENTITY)` |
| `providerNo` | `VARCHAR(20)` | `NULL` | `String providerNo` | Provider number or `"-1"` (unclaimed system sentinel) |
| `hrmDocumentId` | `VARCHAR(20)` (legacy SQL) | `NULL` | `Integer hrmDocumentId` | Mapped as `Integer`; indexed by `idx_hrmDocumentId_hp` |
| `signedOff` | `INT(11)` | `NULL` | `Integer signedOff` | Default `0` (`0` = unsigned, `1` = signed off) |
| `signedOffTimestamp` | `DATETIME` | `NULL` | `Date signedOffTimestamp` | Timestamp of sign-off |
| `viewed` | `INT(11)` | `NULL` | `Integer viewed` | Default `0` (`0` = unviewed, `1` = viewed) |
| `filed` | `TINYINT(1)` | `NULL` | *(unmapped)* | Legacy column preserved in table DDL |
| `mrpDemographicNo` | `INT(11)` | `NULL` | `Integer mrpDemographicNo` | Added by `V1.0.39`; non-null iff row was created solely by automatic MRP linking rule for that patient |

#### 1.7 Table `HRMSubClass` (Fresh CARLOS MVC Entity mapped via JPA `@Table` to table `HRMSubClass`)
| Column | SQL Type | Nullability | Java Field / Type | Notes |
|---|---|---|---|---|
| `id` | `INT(11)` PK `AUTO_INCREMENT` | `NOT NULL` | `Integer id` | `@Id @GeneratedValue(IDENTITY)` |
| `className` | `VARCHAR(255)` | `NULL` | `String className` | Report class name |
| `subClassName` | `VARCHAR(255)` | `NULL` | `String subClassName` | Subclass name |
| `subClassMnemonic` | `VARCHAR(255)` | `NULL` | `String subClassMnemonic` | Optional subclass mnemonic |
| `subClassDescription` | `VARCHAR(255)` | `NULL` | `String subClassDescription` | Display description |
| `sendingFacilityId` | `VARCHAR(50)` | `NOT NULL` | `String sendingFacilityId` | Facility identifier |
| `hrmCategoryId` | `INT(11)` | `NULL` | `@ManyToOne @JoinColumn(name = "hrmCategoryId") HRMCategory hrmCategory` | Associated category |

---

### 2. Tier B Public Java API Contracts

#### 2.1 `HRMCategory`
- Public no-arg constructor `HRMCategory()`.
- `@Override public Integer getId()`
- `public String getCategoryName()`, `public void setCategoryName(String)`
- `public String getSubClassNameMnemonic()`, `public void setSubClassNameMnemonic(String)`
- `public String getSendingFacilityId()`, `public void setSendingFacilityId(String)`

#### 2.2 `HRMDocument`
- Public no-arg constructor `HRMDocument()`.
- `public static final int DESCRIPTION_MAX_LENGTH = 255;`
- `public static boolean descriptionFits(String description)`
- Public static comparators:
  - `public static final Comparator<HRMDocument> HRM_DATE_COMPARATOR` (ascending by `timeReceived`)
  - `public static final Comparator<HRMDocument> REPORT_DATE_COMPARATOR` (ascending by `reportDate`)
  - `public static final Comparator<HRMDocument> HRM_TYPE_COMPARATOR` (ascending by `reportType`)
- `@Override public Integer getId()` and public getters/setters for every persistent column, `displayName`, `matchedDemographics`, `matchedProviders`, and `accompanyingSubClasses`.

#### 2.3 `HRMDocumentComment`
- Public no-arg constructor `HRMDocumentComment()`.
- `@Override public Integer getId()`
- `getProviderNo()/setProviderNo(String)`, `getHrmDocumentId()/setHrmDocumentId(Integer)`, `getComment()/setComment(String)`, `getCommentTime()/setCommentTime(Date)`, `isDeleted()/setDeleted(Boolean)`.

#### 2.4 `HRMDocumentSubClass`
- Public no-arg constructor `HRMDocumentSubClass()`.
- `@Override public Integer getId()`
- `getHrmDocumentId()/setHrmDocumentId(Integer)`, `getSubClass()/setSubClass(String)`, `getSubClassMnemonic()/setSubClassMnemonic(String)`, `getSubClassDescription()/setSubClassDescription(String)`, `getSubClassDateTime()/setSubClassDateTime(Date)`, `isActive()/setActive(boolean)`, `getSendingFacilityId()/setSendingFacilityId(String)`.

#### 2.5 `HRMDocumentToDemographic`
- Public no-arg constructor `HRMDocumentToDemographic()`.
- `@Override public Integer getId()`
- `getDemographicNo()/setDemographicNo(Integer)`, `getHrmDocumentId()/setHrmDocumentId(Integer)`, `getTimeAssigned()/setTimeAssigned(Date)`.

#### 2.6 `HRMDocumentToProvider`
- Public no-arg constructor `HRMDocumentToProvider()`.
- `@Override public Integer getId()`
- `getProviderNo()/setProviderNo(String)`, `getHrmDocumentId()/setHrmDocumentId(Integer)`, `getSignedOff()/setSignedOff(Integer)`, `getSignedOffTimestamp()/setSignedOffTimestamp(Date)`, `getViewed()/setViewed(Integer)`, `getMrpDemographicNo()/setMrpDemographicNo(Integer)`.

#### 2.7 `HRMCategoryDao` (`@Repository`, non-`final`, `extends AbstractDaoImpl<HRMCategory>`)
- `public HRMCategoryDao()`
- `public List<HRMCategory> findById(int id)`
- `public List<HRMCategory> findAll()`
- `public HRMCategory findBySubClassNameMnemonic(String sendingFacilityId, String subClassNameMnemonic)`
- `public HRMCategory findBySubClassNameMnemonic(String subClassNameMnemonic)`
- `public List<HRMCategory> search(String q)`

#### 2.8 `HRMDocumentCommentDao` (`@Repository`, non-`final`, `extends AbstractDaoImpl<HRMDocumentComment>`)
- `public HRMDocumentCommentDao()`
- `public List<HRMDocumentComment> getCommentsForDocument(Integer documentId)`
- `public void deleteComment(Integer commentId)`

#### 2.9 `HRMDocumentDao` (`@Repository`, non-`final`, `extends AbstractDaoImpl<HRMDocument>`)
- `public HRMDocumentDao()`
- `public String reportFileForRepair(int id)`
- `public void requireRepairAdmission()`
- `public HRMDocument findForUpdate(int id)`
- `public List<HRMDocument> findById(int id)`
- `public List<HRMDocument> findAll(int offset, int limit)`
- `public List<HRMDocument> findAll()`
- `public List<Integer> findByHash(String hash)`
- `public List<Integer> findAllWithSameNoDemographicInfoHash(String hash)`
- `public List<HRMDocument> findAllDocumentsWithRelationship(Integer docId)`
- `public List<HRMDocument> getAllChildrenOf(Integer docId)`
- `public List<HRMDocument> query(String providerNo, boolean providerUnmatched, boolean noSignOff, boolean demographicUnmatched, int start, int length, String orderColumn, String orderDirection)`
- `public long queryForCount(String providerNo, boolean providerUnmatched, boolean noSignOff, boolean demographicUnmatched, int start, int length, String orderColumn, String orderDirection)`

#### 2.10 `HRMDocumentToDemographicDao` (`@Repository`, non-`final`, `extends AbstractDaoImpl<HRMDocumentToDemographic>`)
- `public HRMDocumentToDemographicDao()`
- `public List<HRMDocumentToDemographic> findByDemographicNo(String demographicNo)`
- `@Deprecated public List<HRMDocumentToDemographic> findByHrmDocumentId(String hrmDocumentId)`
- `public List<HRMDocumentToDemographic> findByHrmDocumentId(Integer hrmDocumentId)`
- `public int deleteByHrmDocumentId(Integer hrmDocumentId)`
- `public List<HRMDocumentToDemographic> findHRMDocumentsAttachedToConsultation(String consultationId)`
- `public List<HRMDocumentToDemographic> findHRMDocumentsAttachedToEForm(String fdid)`
- `public List<Integer> findHrmIdsForDemographic(Integer demographicNo, Collection<Integer> hrmDocumentIds)`

#### 2.11 `HRMDocumentToProviderDao` (`@Repository`, non-`final`, `extends AbstractDaoImpl<HRMDocumentToProvider>`)
- `public record PatientSearch(String firstName, String lastName, String hin)` with `public static PatientSearch from(String firstName, String lastName, String hin)`
- `public HRMDocumentToProviderDao()`
- `public List<HRMDocumentToProvider> findByProviderNo(String providerNo, Integer page, Integer pageSize)`
- `public List<HRMDocumentToProvider> findByProviderNoLimit(String providerNo, List<Integer> demographicNumbers, boolean patientSearch, Date newestDate, Date oldestDate, Integer viewed, Integer signedOff, boolean isPaged, Integer page, Integer pageSize)`
- `public List<HRMDocumentToProvider> findByProviderNoLimit(String providerNo, List<Integer> demographicNumbers, boolean patientSearch, Date newestDate, Date oldestDate, Integer viewed, Integer signedOff, boolean isPaged, Integer page, Integer pageSize, Date signedOffSince)`
- `public List<HRMDocumentToProvider> findForInbox(String providerNo, List<Integer> demographicNumbers, PatientSearch patient, Date newestDate, Date oldestDate, Integer viewed, Integer signedOff, boolean isPaged, Integer page, Integer pageSize, Date signedOffSince)`
- `public List<HRMDocumentToProvider> findByHrmDocumentId(Integer hrmDocumentId)`
- `public List<HRMDocumentToProvider> findByHrmDocumentIdNoSystemUser(Integer hrmDocumentId)`
- `public HRMDocumentToProvider findByHrmDocumentIdAndProviderNo(Integer hrmDocumentId, String providerNo)`
- `public List<HRMDocumentToProvider> findByHrmDocumentIdAndProviderNoList(Integer hrmDocumentId, String providerNo)`
- `public int deleteByHrmDocumentIdAndProviderNo(Integer hrmDocumentId, String providerNo)`
- `public int deleteAutomaticRouting(Integer routingId)`
- `public List<HRMDocumentToProvider> findSignedByHrmDocumentId(Integer hrmDocumentId)`
- `public Integer getCountByProviderNo(String providerNo)`

---

## Behavioral Requirements

### BR-3A-01: `HRMDocument.descriptionFits` Unicode Code-Point Limit
- `HRMDocument.DESCRIPTION_MAX_LENGTH` MUST equal `255`.
- `HRMDocument.descriptionFits(null)` MUST return `true`.
- `HRMDocument.descriptionFits(s)` MUST evaluate `s.codePointCount(0, s.length()) <= 255` (NOT `s.length() <= 255`), so 255 supplementary-plane Unicode characters (e.g., emoji occupying 510 UTF-16 `char` units) return `true`, while 256 Unicode code points return `false`. This aligns with MariaDB `utf8mb4 VARCHAR(255)` character semantics.
- Default `description` on a newly constructed `HRMDocument` MUST be `""` (empty string, not `null`).

### BR-3A-02: `HRMDocument` Comparators
- `HRM_DATE_COMPARATOR` compares `timeReceived` ascending; `REPORT_DATE_COMPARATOR` compares `reportDate` ascending; `HRM_TYPE_COMPARATOR` compares `reportType` ascending.
- Non-null values MUST preserve standard ascending `Comparable.compareTo` ordering.

### BR-3A-03: `HRMCategoryDao` Queries
- `findById(int id)` returns all rows matching `id` (0 or 1 element list).
- `findAll()` returns all rows deterministically ordered by `id ASC`.
- `findBySubClassNameMnemonic(String sendingFacilityId, String subClassNameMnemonic)` filters `subClassNameMnemonic = :mnemonic AND sendingFacilityId = :facility` and returns a single result or `null` when absent.
- `findBySubClassNameMnemonic(String subClassNameMnemonic)` filters `subClassNameMnemonic = :mnemonic` and returns a single result or `null` when absent (catching `NoResultException` or using `getSingleResultOrNull`).
- `search(String q)` matches prefix `q + "%"` against `categoryName` OR `subClassNameMnemonic` using bound parameters (`LIKE`), ordered deterministically by `id ASC`.

### BR-3A-04: `HRMDocumentCommentDao` Soft Delete & Ordering
- `getCommentsForDocument(Integer documentId)` returns non-deleted comments (`hrmDocumentId = :docId AND deleted = false`) ordered by `commentTime DESC, id DESC`.
- `deleteComment(Integer commentId)` loads the comment via `find(commentId)`; if present, marks `deleted = true` and `merge`s it; if absent, performs no write and throws no exception.

### BR-3A-05: `HRMDocumentDao` Repair Admission, Locking, Relationships & Allowlisted Querying
1. **Repair Native Queries (Bypass Cache):**
   - `reportFileForRepair(int id)` executes native SQL `SELECT reportFile FROM HRMDocument WHERE id = :id` with `org.hibernate.cacheable = false` and `jakarta.persistence.query.timeout = 3000`, returning `null` if no row exists or the first column value otherwise.
   - `requireRepairAdmission()` executes native SQL `SELECT id FROM HRMDocument ORDER BY id LIMIT 1` with `org.hibernate.cacheable = false` and `jakarta.persistence.query.timeout = 3000` to pin the transaction admission lock even when `HRMDocument` is empty.
2. **Pessimistic Row Locking:**
   - `findForUpdate(int id)` invokes `entityManager.find(HRMDocument.class, id, LockModeType.PESSIMISTIC_WRITE)`.
3. **Deterministic Listing & Hash Lookups:**
   - `findAll()` and `findAll(int offset, int limit)` MUST order by `id ASC`.
   - `findByHash(String hash)` returns distinct `id` values matching `reportHash = :hash`.
   - `findAllWithSameNoDemographicInfoHash(String hash)` first queries `SELECT DISTINCT x.parentReport` where `reportLessDemographicInfoHash = :hash`; if the result has exactly one element and that element is `null`, falls back to `SELECT DISTINCT x.id` for the same hash.
4. **Parent-Child Version Relationships:**
   - `findAllDocumentsWithRelationship(Integer docId)` loads `docId`; returns an empty list if not found.
     - If `parentReport != null && !parentReport.equals(docId)` (child document): returns the parent row (`id = parentReport`) followed by all sibling/child rows (`parentReport = parentReport`), each ordered by `id ASC`.
     - Otherwise (root document): returns all rows where `parentReport = docId OR id = docId`, ordered by `id ASC`.
   - `getAllChildrenOf(Integer docId)` returns rows where `parentReport = docId AND id != docId`, ordered by `id ASC`.
5. **DataTables Inbox Query & Strict `ORDER BY` Allowlist:**
   - `query(...)` and `queryForCount(...)` join `x.matchedProviders p`, restrict `x.parentReport IS NULL`, apply `AND SIZE(x.matchedDemographics) = 0` when `demographicUnmatched` is `true`, and apply provider filtering:
     - When `providerUnmatched` is `true`: `p.providerNo = '-1'` (bound parameter; `noSignOff` is NOT applied).
     - When `providerUnmatched` is `false`: if `providerNo != null`, filter `p.providerNo = :pNo`; if `noSignOff` is `true`, filter `p.signedOff = 0`.
   - `orderColumn` MUST be validated against the exact allowlist map:
     `{"formattedName" -> "x.formattedName", "dob" -> "x.dob", "reportDate" -> "x.reportDate", "timeReceived" -> "x.timeReceived", "sourceFacility" -> "x.sourceFacility"}`.
   - `orderDirection` MUST be case-insensitively `"ASC"` or `"DESC"`.
   - If `orderColumn` is non-null and not in the allowlist, OR `orderDirection` is non-null and neither `"ASC"` nor `"DESC"`, log a sanitized warning (`LogSafe.sanitize`) and omit the `ORDER BY` clause completely (never interpolate untrusted strings into JPQL).
   - `query(...)` applies `setFirstResult(start)` and `setMaxResults(length)`. When a valid `ORDER BY` is present, appending a deterministic tie-breaker (e.g., `, x.id ASC`) is permitted and recommended; when `queryForCount(...)` executes `SELECT COUNT(x)`, it applies identical `WHERE` predicates and returns the `long` count.

### BR-3A-06: `HRMDocumentToDemographicDao` Bulk Delete & Attachment/Ownership Queries
1. **Bulk JPQL Delete (Hibernate 7 Safety):**
   - `deleteByHrmDocumentId(Integer hrmDocumentId)` MUST execute a bulk JPQL `DELETE FROM HRMDocumentToDemographic x WHERE x.hrmDocumentId = :hrmDocumentId` returning `executeUpdate()`. It MUST NOT load and pass entities to `entityManager.remove(...)`, because callers holding `HRMDocumentDao.findForUpdate` have eagerly loaded `HRMDocument.matchedDemographics`, where `remove()` leaves stale references in the persistence context and triggers Hibernate 7 `TransientPropertyValueException` on flush.
2. **Demographic & Document Lookups:**
   - `findByDemographicNo(String demographicNo)` parses `Integer.parseInt(demographicNo)`, joins `HRMDocument h` on `x.hrmDocumentId = h.id`, filters `x.demographicNo = :demographicNo`, and orders by `h.reportDate DESC, x.id DESC`.
   - `findByHrmDocumentId(Integer hrmDocumentId)` returns all links for `hrmDocumentId` ordered by `x.id ASC`.
   - `@Deprecated findByHrmDocumentId(String hrmDocumentId)` preserves the legacy `String` parameter overload (used by `v2018/HRM2Action`). When `hrmDocumentId` is numeric, parse cleanly to `Integer` before binding against `Integer x.hrmDocumentId` (returning an empty list if null/blank/non-numeric) so Hibernate 7 never fails with a `String`-to-`Integer` parameter type mismatch.
3. **Consultation & eForm Attachment Queries:**
   - `findHRMDocumentsAttachedToConsultation(String consultationId)` returns an empty list for `null`, empty string, case-insensitive `"null"`, or non-integer values; otherwise returns `HRMDocumentToDemographic` rows whose `hrmDocumentId` appears in `ConsultDocs` with `requestId = :id AND docType = 'H' AND deleted IS NULL`.
   - `findHRMDocumentsAttachedToEForm(String fdid)` returns an empty list for `null`, empty string, case-insensitive `"null"`, or non-integer values; otherwise returns `HRMDocumentToDemographic` rows whose `hrmDocumentId` appears in `EFormDocs` with `fdid = :id AND docType = 'H' AND deleted IS NULL`.
4. **Patient Ownership Check:**
   - `findHrmIdsForDemographic(Integer demographicNo, Collection<Integer> hrmDocumentIds)` MUST return an empty non-null list immediately without querying if `demographicNo == null`, `hrmDocumentIds == null`, or `hrmDocumentIds.isEmpty()`. Otherwise returns `SELECT DISTINCT x.hrmDocumentId FROM HRMDocumentToDemographic x WHERE x.demographicNo = :demographicNo AND x.hrmDocumentId IN (:hrmDocumentIds)`.

### BR-3A-07: `HRMDocumentToProviderDao` Inbox Paging, Bulk Deletes & `#6928` (`W2B-D10-07`) Spec-Authorized Fix
1. **`PatientSearch` Record:**
   - `PatientSearch.from(firstName, lastName, hin)` strips leading/trailing whitespace on each argument to `null`; returns `null` when all three normalized values are `null`, otherwise returns `new PatientSearch(given, surname, healthNumber)`.
2. **`findByProviderNoLimit` Guard:**
   - The 10-argument overload delegates to the 11-argument overload with `signedOffSince = null`.
   - When `patientSearch == true` and `(demographicNumbers == null || demographicNumbers.isEmpty())`, returns `Collections.emptyList()` without querying; otherwise delegates to `findForInbox(..., patient = null, ...)`.
3. **`findForInbox` Filtering:**
   - Joins `HRMDocument h ON x.hrmDocumentId = h.id`.
   - Matches `x.providerNo LIKE :providerNo` (supports exact provider, `"-1"` unclaimed, or `"%"` any provider).
   - Demographic filter:
     - Singleton `[0]`: filters unmatched reports (`h.id NOT IN (SELECT d.hrmDocumentId FROM HRMDocumentToDemographic d)`).
     - Non-empty list other than `[0]`: joins `HRMDocumentToDemographic d ON x.hrmDocumentId = d.hrmDocumentId` and filters `d.demographicNo IN (:demographicNumbers)`.
   - `PatientSearch patient != null`: adds `EXISTS (SELECT 1 FROM HRMDocumentToDemographic link JOIN Demographic pt ON pt.demographicNo = link.demographicNo WHERE link.hrmDocumentId = h.id ...)` with case-insensitive substring `LIKE` on `firstName` OR `alias`, case-insensitive substring `LIKE` on `lastName`, and substring `LIKE` on `hin` (`"%" + value + "%"`).
   - Date search type resolved via `SystemPreferencesDao.findPreferenceByName(SystemPreferences.LAB_DISPLAY_PREFERENCE_KEYS.inboxDateSearchType)`: `"receivedCreated"` filters `h.timeReceived`; default (`"serviceObservation"` or absent/empty) filters `h.reportDate`. Bounds `newestDate` (`<= :newest`) and `oldestDate` (`>= :oldest`) are inclusive.
   - `viewed != 2` filters `x.viewed = :viewed`; `signedOff != 2` filters `x.signedOff = :signedOff`; `signedOffSince != null` filters `x.signedOffTimestamp >= :signedOffSince`.
4. **Spec-Authorized Behavioral Fix (`#6928` `W2B-D10-07`) — Deterministic `ORDER BY` & `ANY_PROVIDER` Deduplication on `findForInbox`:**
   - `findForInbox` MUST append a deterministic `ORDER BY` clause before applying pagination (`setFirstResult(page * pageSize)` / `setMaxResults(pageSize)`): order by the active date column (`h.timeReceived DESC` for `"receivedCreated"`, else `h.reportDate DESC`), followed by deterministic tie-breakers `h.id DESC, x.id DESC`.
   - When `providerNo` is `"%"` (any-provider inbox search), `findForInbox` MUST return at most one canonical routing row per `hrmDocumentId` matching the active filter predicates (e.g., constraining `x.id` to the maximum matching routing row ID per `hrmDocumentId` under the same `viewed`/`signedOff`/`signedOffSince` predicates), so paginated `ANY_PROVIDER` queries NEVER return duplicate documents across pages or suffer empty-slice page truncation.
5. **Bulk JPQL Deletes (Hibernate 7 Safety):**
   - `deleteByHrmDocumentIdAndProviderNo(Integer hrmDocumentId, String providerNo)` MUST execute a bulk JPQL `DELETE FROM HRMDocumentToProvider x WHERE x.hrmDocumentId = ?1 AND x.providerNo = ?2` returning deleted count.
   - `deleteAutomaticRouting(Integer routingId)` MUST execute a bulk JPQL `DELETE FROM HRMDocumentToProvider x WHERE x.id = :id AND x.mrpDemographicNo IS NOT NULL` returning deleted count. Manual/independent rows (`mrpDemographicNo IS NULL`) MUST NEVER be deleted by this method.
6. **Provider Routing Lookups & Counts:**
   - `findByProviderNo(providerNo, page, pageSize)` orders deterministically by `x.id ASC` and pages via `setFirstResult(page * pageSize)` / `setMaxResults(pageSize)`.
   - `findByHrmDocumentId(hrmDocumentId)` returns all routing rows for `hrmDocumentId`.
   - `findByHrmDocumentIdNoSystemUser(hrmDocumentId)` excludes `providerNo = '-1'`.
   - `findByHrmDocumentIdAndProviderNo(hrmDocumentId, providerNo)` orders deterministically by `x.id ASC` and returns `null` when empty or the last element (`results.get(results.size() - 1)`) when non-empty.
   - `findByHrmDocumentIdAndProviderNoList(hrmDocumentId, providerNo)` returns all matching rows.
   - `findSignedByHrmDocumentId(hrmDocumentId)` filters `hrmDocumentId = ?1 AND signedOff = 1`.
   - `getCountByProviderNo(providerNo)` returns the `Integer` count of rows where `providerNo = ?1 AND signedOff = 0`.

### BR-3A-08: Fresh CARLOS MVC Document-Subclass & Facility-Mapping Repositories
1. **Document-Subclass Assignment Repository (for `HRMDocumentSubClass`):**
   - Query all subclass rows for `hrmDocumentId` ordered by `x.id ASC`.
   - Query active (`isActive = true`) subclass rows for `hrmDocumentId` ordered by `x.id ASC`.
   - Bulk deactivate all subclass rows for `hrmDocumentId` (`UPDATE HRMDocumentSubClass x SET x.isActive = false WHERE x.hrmDocumentId = :id`), returning `true` iff `executeUpdate() > 0`.
2. **Facility Subclass Mapping Repository (for fresh entity mapped to table `HRMSubClass`):**
   - List all mappings ordered by `x.id ASC`.
   - Exact lookup by `(className, subClassName, sendingFacilityId)` plus optional `subClassMnemonic` (included in `WHERE` only when `subClassMnemonic != null`), ordered by `x.id ASC`, `setMaxResults(1)`, returning match or `null`.
   - Applicable lookup: attempts exact lookup with `sendingFacilityId` first; if `null`, falls back to facility-agnostic lookup by `(className, subClassName)` plus optional `subClassMnemonic` (`setMaxResults(1)`, ordered by `x.id ASC`), returning match or `null`.

---

## Security & Privacy

1. **Zero SQL/JPQL Injection:** Every query parameter MUST be bound via JPQL/native named or positional parameters. Dynamic `ORDER BY` in `HRMDocumentDao` MUST resolve strictly through a static immutable allowlist map (`ORDER_COLUMN_HQL`) and strict `ASC`/`DESC` normalization; untrusted inputs MUST NEVER be concatenated into query strings.
2. **Zero PHI in Logs:** Warning/error logs (e.g., invalid `orderColumn`/`orderDirection`, invalid numeric `consultationId`/`fdid`) MUST sanitize values via `LogSafe.sanitize(...)` or omit raw patient identifiers (`hcn`, `formattedName`, `dob`, `comment`).
3. **Ownership & Access Integrity:**
   - `HRMDocumentToDemographicDao.findHrmIdsForDemographic` is an anti-IDOR ownership gate used before attaching HRM reports to consultations/referrals; empty or null inputs MUST fail closed to an empty list without executing an unconstrained query.
   - `HRMDocumentToProviderDao.deleteAutomaticRouting` MUST enforce `mrpDemographicNo IS NOT NULL` in SQL so automatic reconciliation cannot delete independent provider assignments.
4. **Persistence Context & Concurrency Integrity:**
   - `HRMDocumentDao.findForUpdate` acquires `PESSIMISTIC_WRITE` so concurrent link/unlink/routing mutations serialize per report.
   - All three bulk DML methods (`deleteByHrmDocumentId`, `deleteByHrmDocumentIdAndProviderNo`, `deleteAutomaticRouting`) MUST use JPQL `DELETE` to avoid Hibernate 7 `TransientPropertyValueException` against `HRMDocument`'s eager collections.
   - `reportFileForRepair` and `requireRepairAdmission` MUST disable Hibernate caching (`org.hibernate.cacheable = false`) and enforce a 3000 ms query timeout.

---

## Acceptance Criteria

1. **Compilation & Clean Architecture:**
   - All 6 Tier B entities, 5 Tier B DAOs, and 3 fresh CARLOS MVC components compile cleanly under Java 25 (`<release>25</release>`) with zero Checkstyle/SpotBugs/PMD violations, CARLOS `GPL-2.0-or-later` headers, and non-`final` `@Repository` classes.
   - All Tier B public signatures listed in `## External Contracts` match verbatim so every non-target caller compiles unchanged.
   - All 3 fresh internal components follow `layer-names.md` Java-style acronym casing (`Hrm*`) and do not reuse any legacy Tier C class name.
2. **Characterization & Unit Test Verification:**
   - `Batch3aCharacterizationTest` passes 100% (both Tier A/B parity tests and `#6928` `W2B-D10-07` Spec-Authorized Fix assertions).
   - Fresh Role B JUnit 5 BDD unit & integration tests (H2 + MariaDB) verify:
     - `HRMDocument.descriptionFits()` at 255 ASCII chars, 255 4-byte emoji (510 UTF-16 chars), 256 code points, and `null`.
     - `HRMDocumentDao.query()` and `queryForCount()` allowlist acceptance/rejection (SQLi payload ignored safely) and filter combinations.
     - `HRMDocumentDao.findForUpdate()`, `reportFileForRepair()`, `requireRepairAdmission()`, `findAllDocumentsWithRelationship()`, `findAllWithSameNoDemographicInfoHash()`.
     - Bulk JPQL `DELETE` methods succeeding cleanly inside a transaction holding `HRMDocumentDao.findForUpdate()` without `TransientPropertyValueException`.
     - `HRMDocumentToProviderDao.deleteAutomaticRouting()` deleting only rows with non-null `mrpDemographicNo` while preserving rows with `mrpDemographicNo == null`.
     - `HRMDocumentToProviderDao.findForInbox()` deterministic `ORDER BY` across pages and zero duplicate documents / zero premature empty slices under `ANY_PROVIDER` (`"%"`).
     - Fresh table `HRMSubClass` entity and both fresh subclass DAOs (exact facility match, facility-agnostic fallback, active subclass filtering, bulk deactivation).
3. **MariaDB & CDS Compatibility:**
   - Entity mappings validate cleanly against the production MariaDB schema (including unmapped `cds_patient_key` virtual invisible column on `HRMDocumentToDemographic` and `MEDIUMTEXT` `comment` on `HRMDocumentComment`) and `AbstractDaoFindAllOrderingIntegrationTest` passes on both H2 and MariaDB.
