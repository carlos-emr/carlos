# Clean-Room Delta Specification — Track 1 Batch 2 (`r2.2`): `Hl7TextInfoDaoImpl` Excised Methods

- **Track / Batch:** Track 1, Batch `2` (`r2.2` Surgical Delta — PR 1)
- **Target Branch Baseline:** CARLOS EMR `release/2026.08` (Java 25, Spring 7, Hibernate 7, MariaDB/H2)
- **License for All Clean-Room Outputs:** `GPL-2.0-or-later`
- **Delta Scope:** Re-implements ONLY the three newly excised methods on `io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDaoImpl`. All other Batch 2 `r2.1` classes (`Hl7TextMessageInfo`, `Hl7TextMessageInfo2`, `ProviderLabRoutingModel`, `ProviderLabRoutingDao`, `JpaProviderLabRoutingDao`, `InboxResultsDao`, `InboxDocumentResultsDao`, `RouteReportResults`, `LabLabelService`, `UpdateLabLabel2Action`, `DefaultGenericHandler`) and all other methods of `Hl7TextInfoDaoImpl` (including `findLabAndDocsViaMagic`, `getAllLabsByLabNumberResultStatus`, and `updateResultStatusByLabId`) remain untouched.

---

## Scope & Purpose

This delta specification defines the exact external contracts, behavioral requirements, security invariants, and acceptance criteria for the three pending methods excised from `src/main/java/io/github/carlos_emr/carlos/commn/dao/Hl7TextInfoDaoImpl.java`:

1. `getMatchingLabs(String hl7msg)`
2. `getMatchingLabsByAccessionNo(String accession)`
3. `createUpdateLabelByLabNumber(String label, int labNumber)`

---

## External Contracts

### 1. Class & Interface Surface (Tier B Preserved Methods)

- **File:** `src/main/java/io/github/carlos_emr/carlos/commn/dao/Hl7TextInfoDaoImpl.java` (implements `Hl7TextInfoDao`)
- **Method Signatures:**
  1. `public List<Hl7TextMessageInfo> getMatchingLabs(String hl7msg)`
  2. `public List<Hl7TextMessageInfo2> getMatchingLabsByAccessionNo(String accession)`
  3. `public void createUpdateLabelByLabNumber(String label, int labNumber)` *(use camelCase parameter name `labNumber`)*

### 2. Database Tables & Projection Entities (Tier A Schema — Alphabetical)

- **Tables queried:**
  - `hl7TextInfo`: `accessionNum`, `lab_no`, `label`, `obr_date`
  - `hl7TextMessage`: `lab_id`, `message`, `type`
- **Projection entity `Hl7TextMessageInfo` (mapped by `getMatchingLabs`, columns listed strictly alphabetically):**
  - `id` — matched lab number (`int`, `@Id`)
  - `labDate_A` — observation date string of the matched lab
  - `labDate_B` — observation date string of the anchor lab
  - `lab_no_A` — integer lab number of the matched lab
  - `lab_no_B` — integer lab number of the anchor lab
  - `message` — Base64-encoded HL7 payload of the matched lab
- **Projection entity `Hl7TextMessageInfo2` (mapped by `getMatchingLabsByAccessionNo`, columns listed strictly alphabetically):**
  - `id` — matched lab number (`int`, `@Id`)
  - `labDate_A` — observation date string of the matched lab
  - `lab_no_A` — integer lab number of the matched lab
  - `message` — Base64-encoded HL7 payload of the matched lab

---

## Behavioral Requirements

### 1. `getMatchingLabs(String hl7msg)`

- If `hl7msg` is `null`, return an empty list (`List.of()` or `Collections.emptyList()`) without querying the database.
- Encode `hl7msg` to UTF-8 Base64 via `Base64.getEncoder().encodeToString(hl7msg.getBytes(StandardCharsets.UTF_8))`.
- Execute a parameterized native SQL query (`entityManager.createNativeQuery(sql, Hl7TextMessageInfo.class)`) using **fresh, descriptive SQL table aliases** (for example: `matched`, `anchor`, `matched_msg`, `anchor_msg` — do NOT use cryptic single-letter aliases) and **strictly alphabetical projection column order** (`id`, `labDate_A`, `labDate_B`, `lab_no_A`, `lab_no_B`, `message`):
  - Join `hl7TextInfo` (`matched`) to `hl7TextMessage` (`matched_msg`) on `matched.lab_no = matched_msg.lab_id`.
  - Join `hl7TextInfo` (`anchor`) to `hl7TextMessage` (`anchor_msg`) on `anchor.lab_no = anchor_msg.lab_id`.
  - Match rows where `anchor_msg.message = :encodedMessage`, `matched.accessionNum = anchor.accessionNum`, `matched.accessionNum IS NOT NULL`, and `matched.accessionNum <> ''`.
  - Exclude Ontario Excelleris reports from accession merging via `COALESCE(matched_msg.type, '') <> 'ExcellerisON'` AND `COALESCE(anchor_msg.type, '') <> 'ExcellerisON'` (so rows whose `type` is `NULL` or any non-Excelleris feed type remain included).
  - Project:
    - `matched.lab_no AS id`
    - `matched.obr_date AS labDate_A`
    - `anchor.obr_date AS labDate_B`
    - `matched.lab_no AS lab_no_A`
    - `anchor.lab_no AS lab_no_B`
    - `matched_msg.message AS message`
  - Order ascending by `matched.obr_date, matched.lab_no`.

### 2. `getMatchingLabsByAccessionNo(String accession)`

- If `accession == null`, return `null` immediately without querying the database (preserving existing caller expectations).
- Execute a parameterized native SQL query (`entityManager.createNativeQuery(sql, Hl7TextMessageInfo2.class)`) using clean ANSI `INNER JOIN` with descriptive aliases (`info` for `hl7TextInfo`, `msg` for `hl7TextMessage`, joined on `info.lab_no = msg.lab_id`) and **strictly alphabetical projection column order** (`id`, `labDate_A`, `lab_no_A`, `message`):
  - Filter by `info.accessionNum = :accession` and `COALESCE(msg.type, '') <> 'ExcellerisON'` (keeping `NULL` and non-Excelleris feed types).
  - Do NOT join any redundant or unused table aliases.
  - Project:
    - `info.lab_no AS id`
    - `info.obr_date AS labDate_A`
    - `info.lab_no AS lab_no_A`
    - `msg.message AS message`
  - Order ascending by `info.obr_date, info.lab_no`.

### 3. `createUpdateLabelByLabNumber(String label, int labNumber)`

- Execute a parameterized JPA bulk update query via `entityManager.createQuery(...)` setting `Hl7TextInfo.label` to named parameter `:label` for all rows where `Hl7TextInfo.labNumber` equals named parameter `:labNumber`, calling `executeUpdate()`.

---

## Security & Privacy

1. **Parameterized Binding Only:** All three methods MUST bind parameters exclusively via named JPA query parameters (`:encodedMessage`, `:accession`, `:label`, `:labNumber`) — zero string concatenation of caller inputs into SQL or JPQL.
2. **Zero PHI Logging:** Never log raw HL7 message content, accession numbers, or clinician-entered lab label strings at any log level.
3. **Clean Annotations & Comments:** Preserve `@NativeSql` annotations as appropriate and omit stale or unrelated lint suppression comments.

---

## Acceptance Criteria

1. `Hl7TextInfoDaoImpl.java` compiles cleanly under Java 25 (`mvn -B -ntp -o test-compile`) with zero Checkstyle/SpotBugs violations.
2. All existing Batch 2 suites pass offline: `Batch2CharacterizationTest`, `Hl7TextInfoDaoIntegrationTest`, `Hl7TextInfoDaoImplOneRowPerLabUnitTest`, and `PATHHL7HandlerIntegrationTest`.
3. Fresh or extended JUnit 5 BDD unit/integration tests verify:
   - `getMatchingLabs(null)` returns an empty list; valid HL7 message matches same-accession siblings excluding `ExcellerisON` while keeping `NULL` feed types, ordered by `obr_date, lab_no`.
   - `getMatchingLabsByAccessionNo(null)` returns `null`; non-null accession matches `Hl7TextMessageInfo2` rows excluding `ExcellerisON` while keeping `NULL` feed types, ordered by `obr_date, lab_no`.
   - `createUpdateLabelByLabNumber(label, labNumber)` updates the target `Hl7TextInfo` label via named-parameter JPQL without modifying unrelated labs.
