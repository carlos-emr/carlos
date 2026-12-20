# Clean-Room Functional Specification: Track 2 Batch 9a — OntarioMD HRM SFTP Transport, Encrypted Key Vault, AES Decryption & Atomic Ingestion Pipeline

- **Program:** CARLOS EMR Clean-Room v2 (Track 2 — OntarioMD Conformance on `release/2026.08`)
- **Batch ID:** `batch-9a`
- **Target Package:** `io.github.carlos_emr.carlos.integration.hrm` (with sub-packages `model`, `dao`, `crypto`, `sftp`, `ingest`, `service`, `schedule`)
- **Authoritative External Standards:**
  - OntarioMD *EMR Specification — Health Report Manager (HRM) [ON] v4.3 Final* (`PCON-2024-02`)
  - OntarioMD HRM XML Schema Definition v1.1.2 (`src/main/resources/xsd/hrm/1.1.2/ontariomd_hrm.xsd` and `ontariomd_hrm_dt.xsd`)
  - Ontario Personal Health Information Protection Act (PHIPA) audit and confidentiality requirements
- **License Header Requirement:** Every newly created Track 2 Java, SQL, XML, JSP, JS, CSS, and Markdown file MUST carry `SPDX-License-Identifier: AGPL-3.0-or-later` with the standard CARLOS EMR Project GNU Affero General Public License v3 or later header. Any existing file modified for wiring or governance MUST preserve its existing copyright and license header verbatim.

---

## 1. Scope & Purpose

This specification defines a greenfield, clean-room implementation of OntarioMD Health Report Manager (HRM) automated and manual report retrieval, cryptographic decryption, XML schema validation, atomic persistence, deduplication, and structured PHIPA operational auditing for CARLOS EMR.

Track 1 has already established the clean-room HRM persistence entities (`HRMDocument`, `HRMDocumentSubClass`, `HRMDocumentToDemographic`, `HRMDocumentToProvider`, `HRMDocumentComment`, `HRMCategory`, `HrmFacilitySubClassRule`), DAOs (`HRMDocumentDao`, `HRMCategoryDao`, `HRMDocumentToDemographicDao`, `HRMDocumentToProviderDao`, `HrmFacilitySubClassRuleRepository`, `HrmReportSubClassAssignmentRepository`), XML reader/parser (`HrmXmlReader`, `HRMReportParser`, `HRMReport`), and clinical routing/display services (`HrmRoutingService`, `HrmProviderRoutingService`, `HrmReportMutationService`, `HrmVersionService`). Batch 9a composes directly with those existing Track 1 components to supply the end-to-end SFTP transport, encrypted key vault, AES decryption, atomic ingestion, concurrency control, outage alerting, and database schema foundation.

### Out of Scope for Batch 9a
- Replacing HTTP report-listing, file-download, or CDS export reader endpoints (covered in Batch 9b).
- Clinical inbox UI, eNotification badges, unmatched workqueue UI, and HRM Admin JSPs (covered in Batch 9b).
- Full synthetic conformance fixture harness and OSCAR 19 historical regression suite (covered in Batch 9c).

---

## 2. External Contracts

### 2.1 OntarioMD HRM SFTP Wire Protocol
1. **Transport Library:** Use `com.github.mwiede:jsch` (already declared in `pom.xml` at version `2.28.9`). Do not add legacy `com.jcraft:jsch` or shell out to `sftp`/`ssh`.
2. **Authentication & Host Verification:**
   - Authenticate via SSH public-key authentication using an operator-configured private key (and optional passphrase) loaded in memory from the encrypted key vault.
   - **Mandatory Host-Key Pinning:** Enforce strict SSH host-key verification (`StrictHostKeyChecking=yes`) against an operator-configured `known_hosts` entry or pinned SSH host-key fingerprint stored in the HRM configuration table. Connections MUST fail closed when the host key is missing or mismatched; disabling host-key verification is strictly forbidden.
3. **Remote Directory & File Enumeration:**
   - Connect to the configured SFTP host, port (default `22`), and username.
   - Change into the configured remote inbox directory (default `"Test"` when blank, supporting relative directory entry such as `./<remoteDir>` or absolute path normalized safely without traversal).
   - List regular files only, ignoring `.`, `..`, subdirectories, and symbolic links.
   - Enforce bounded connect timeout, channel timeout, per-file size limit (maximum **25 MiB** encrypted payload by default, configurable within `[1 MiB, 50 MiB]`), and per-poll file count cap to protect memory and thread pools.
4. **Post-Commit Remote Acknowledgement (`rm`):**
   - Remote files MUST NEVER be removed before local decryption, XSD validation, durable file write to `DOCUMENT_DIR`, and database transaction commit have ALL succeeded.
   - Only after the local database transaction commits for a file may the poller issue SFTP `rm` (or optional configured remote archive move if enabled).
   - If remote `rm` fails after a local commit, log a PHI-free warning with the poll run ID and remote filename hash, mark the poll item as `COMMITTED_ACK_FAILED`, and rely on idempotent deduplication on the next poll so no clinical report is lost or duplicated.

### 2.2 OntarioMD HRM Symmetric Decryption Wire Format
1. **Algorithm:** OntarioMD HRM encrypts each downloaded report file using **AES-128 in ECB mode with PKCS#5/PKCS#7 padding** (`AES/ECB/PKCS5Padding`), with no initialization vector (IV) and no outer envelope header.
2. **Key Encoding:** The 128-bit symmetric key is supplied by OntarioMD as a **32-character hexadecimal string** (case-insensitive, decoding to exactly 16 bytes).
3. **Fail-Closed Validation:**
   - Reject missing, blank, non-hexadecimal, or non-32-character decryption keys before attempting decryption.
   - Reject empty ciphertext or ciphertext whose byte length is not a positive multiple of the 16-byte AES block size.
   - Decrypted output MUST be valid UTF-8 XML within the 25 MiB post-decryption size limit.
   - Never log raw ciphertext, plaintext XML, decrypted key bytes, or hex key strings.
4. **Protocol Conformance Note:** `AES/ECB/PKCS5Padding` is mandated exclusively by the external OntarioMD HRM SFTP wire specification for decrypting inbound provincial files. All CARLOS-internal secret storage at rest MUST use authenticated encryption via `EncryptionUtils` (never ECB).

### 2.3 OntarioMD HRM 1.1.2 XML Schema Validation
1. Validate every decrypted XML document against the bundled OntarioMD HRM 1.1.2 schemas (`src/main/resources/xsd/hrm/1.1.2/ontariomd_hrm.xsd` and `ontariomd_hrm_dt.xsd`) using a hardened JAXP `SchemaFactory` / `Validator` with:
   - External DTDs, external general/parameter entities, and `XInclude` disabled (`ACCESS_EXTERNAL_DTD = ""`, `ACCESS_EXTERNAL_SCHEMA = ""`, `disallow-doctype-decl = true`).
   - Explicit JDK 25 JAXP/SAX entity-expansion and total-entity-size limits sized safely for legitimate multi-megabyte Base64 binary HRM reports (such as PDF/TIFF attachments) while preventing XML bomb / billion-laughs exhaustion.
2. Unmarshal via Track 1's existing `HRMReportParser.unmarshal(...)` / `HrmXmlReader` into `HRMReport`.
3. If decryption or XSD validation fails, quarantine the failure metadata (never writing unvalidated XML into `DOCUMENT_DIR`), record a structured failure entry in the poll audit log, leave the remote file untouched or quarantined per policy so clinical data is never silently discarded, and increment consecutive failure tracking for outage alerting.

### 2.4 OSCAR 19-Compatible Storage, Deduplication & Routing Contract
1. **Durable File Storage (`DOCUMENT_DIR`):**
   - Store the validated plaintext XML file inside the configured `DOCUMENT_DIR` using `PathValidationUtils.validatePath(...)` with a collision-safe, traversal-proof filename ending in `.xml`, written atomically via temp file + atomic move (falling back to replace-existing move if cross-filesystem).
   - Store **only the basename** (no directory traversal or absolute path) in `HRMDocument.reportFile`, maintaining 100% compatibility with OSCAR 19 historical records and `HRMReportParser.parseReport(...)`.
2. **OSCAR 19 Deduplication Digests (MD5 Hex, 32-char lowercase):**
   Compute and populate the three existing `HRMDocument` digest properties (matching existing `HRMDocumentDao` lookup queries):
   - Full-document digest (`setReportHash`): MD5 digest of the full decrypted XML document bytes.
   - Transaction-free digest (`setReportLessTransactionInfoHash`): MD5 digest of the XML content excluding `<TransactionInformation>` (so the same clinical report delivered to multiple clinic recipients shares this digest).
   - Demographic-free digest (`setReportLessDemographicInfoHash`): MD5 digest of the XML content excluding `<Demographics>` (so an identical report text/attachment re-sent with updated patient demographics links cleanly to its parent).
3. **Deduplication & Re-Delivery Semantics:**
   - **Exact duplicate (full-document digest match via `HRMDocumentDao.findByHash`):** Do not create a duplicate `HRMDocument` row or duplicate file in `DOCUMENT_DIR`; increment the duplicate-received counter (`getNumDuplicatesReceived`/`setNumDuplicatesReceived`) on the existing `HRMDocument` row atomically, record `DUPLICATE_EXACT` in the poll item audit, and acknowledge (delete) the remote file after commit.
   - **Same clinical report for another recipient (transaction-free digest match via `HRMDocumentDao.findByTransactionFreeHash` with distinct recipient):** Route the existing `HRMDocument` to the newly addressed provider via `HrmRoutingService.deliverToProviders(...)` (avoiding duplicate `HRMDocumentToProvider` rows), record `ROUTED_EXISTING`, and acknowledge the remote file after commit.
   - **Same report with changed demographics (demographic-free digest match via `HRMDocumentDao.findByNonDemographicHash` where the transaction-free digest differs):** Persist the new `HRMDocument` with `parentReport` linked to the root report ID (`HRMDocumentDao.findRootReportsByNonDemographicHash(...)`), persist subclasses, match demographic, route to providers, and acknowledge after commit.
   - **New report (or amended/cancelled version sharing facility + facility report number via `HRMDocumentDao.findByFacilityReportKey`):** Persist `HRMDocument` populating source facility, facility report number (`setSourceFacilityReportNo`), report type, report status, report date, time received, patient summary fields (`formattedName`, `dob`, `gender`, `hcn`), recipient metadata (`recipientId`, `recipientName`, `setRecipientProviderNo`), class/subclass names, category (`hrmCategoryId` resolved via `HrmFacilitySubClassRuleRepository` / `HRMCategoryDao` with wildcard fallback), and `parentReport` when amending/cancelling an existing root report. Persist accompanying `HRMDocumentSubClass` rows via `HrmRoutingService.persistSubClasses(...)`, link matched demographic via `HrmRoutingService.matchDemographic(...)` (respecting `omd_hrm_demo_matching_criteria`), and route to provider(s) via `HrmRoutingService.deliverToProviders(...)` (storing unmatched recipient info in `unmatchedProviders` when no provider matches).

### 2.5 Database Schema (`on/V1.0.59.88__hrm_sftp_transport_and_audit.sql`) & Governance
1. Create a new Ontario-only, idempotent Flyway migration **`database/mysql/migration/on/V1.0.59.88__hrm_sftp_transport_and_audit.sql`** using plain DDL (`CREATE TABLE IF NOT EXISTS`, guarded `INSERT ... SELECT` without prepared/dynamic SQL) with `lastUpdateUser` and UTC `lastUpdateDate` audit columns on every table:
   - **`hrm_sftp_config`** (singleton row `id = 1`, `enabled = 0` by default): `enabled`, `sftp_host`, `sftp_port` (default `22`), `sftp_username`, `remote_directory` (default `'Test'`), `poll_interval_minutes` (default `30`), `max_file_size_bytes` (default `26214400`), `known_hosts_entry` (TEXT), `host_key_fingerprint` (VARCHAR(128)), `encrypted_ssh_private_key` (MEDIUMTEXT, encrypted at rest via `EncryptionUtils`), `encrypted_ssh_passphrase` (TEXT, nullable, encrypted via `EncryptionUtils`), `encrypted_aes_decryption_key` (TEXT, encrypted via `EncryptionUtils`), `delete_remote_after_commit` (TINYINT(1) default `1`), `outage_alert_threshold` (INT default `3`), `consecutive_failure_count` (INT default `0`), `last_success_at` (DATETIME), `last_failure_at` (DATETIME), `last_failure_category` (VARCHAR(64)), `demo_matching_mode` (VARCHAR(16) default `'FOUR_WAY'`), `lastUpdateUser`, `lastUpdateDate`.
   - **`hrm_poll_lock`** (singleton row `lock_name = 'HRM_SFTP_POLL'`): cluster-safe distributed lease lock with `owner_node` (VARCHAR(128)), `acquired_at` (DATETIME), `expires_at` (DATETIME), `lastUpdateUser`, `lastUpdateDate`.
   - **`hrm_poll_run`** (operational audit of each scheduled or manual poll): `id` (BIGINT AUTO_INCREMENT PK), `trigger_type` (VARCHAR(16): `SCHEDULED` | `MANUAL`), `triggered_by_provider` (VARCHAR(16)), `started_at` (DATETIME), `completed_at` (DATETIME), `status` (VARCHAR(24): `RUNNING` | `SUCCESS` | `PARTIAL` | `FAILED` | `SKIPPED_LOCKED` | `DISABLED`), `files_discovered` (INT), `files_ingested` (INT), `files_duplicate` (INT), `files_failed` (INT), `error_category` (VARCHAR(64)), `error_summary` (VARCHAR(255) — strictly PHI-free), `lastUpdateUser`, `lastUpdateDate`.
   - **`hrm_poll_item`** (per-file audit linked to `hrm_poll_run.id`): `id` (BIGINT AUTO_INCREMENT PK), `poll_run_id` (BIGINT FK), `remote_filename_sha256` (CHAR(64) — never raw filename if it could contain identifiers), `payload_sha256` (CHAR(64)), `outcome` (VARCHAR(32): `INGESTED` | `DUPLICATE_EXACT` | `ROUTED_EXISTING` | `COMMITTED_ACK_FAILED` | `DECRYPT_FAILED` | `SCHEMA_INVALID` | `STORAGE_FAILED` | `PERSIST_FAILED`), `hrm_document_id` (INT nullable), `remote_deleted` (TINYINT(1) default `0`), `error_code` (VARCHAR(64)), `processed_at` (DATETIME), `lastUpdateUser`, `lastUpdateDate`.
   - **`hrm_alert_event`** (outage & ingestion failure alerts visible to `_hrm.administrator` / `_admin.hrm`): `id` (BIGINT AUTO_INCREMENT PK), `alert_type` (VARCHAR(32): `SFTP_OUTAGE` | `HOST_KEY_MISMATCH` | `DECRYPT_FAILURE` | `SCHEMA_FAILURE` | `ACK_FAILURE`), `severity` (VARCHAR(16): `WARNING` | `CRITICAL`), `poll_run_id` (BIGINT nullable), `message` (VARCHAR(255) — strictly PHI-free), `acknowledged_by` (VARCHAR(16) nullable), `acknowledged_at` (DATETIME nullable), `created_at` (DATETIME), `lastUpdateUser`, `lastUpdateDate`.
2. Update all required CARLOS schema governance artifacts in the same batch:
   - `scripts/flyway-merge-order.txt` (append `on/V1.0.59.88__hrm_sftp_transport_and_audit.sql`)
   - `database/mysql/schema-contract/on.json` (add the 5 new tables)
   - `database/mysql/schema-contract/o19-pre-copy-transitions.json` (update `on` `to_contract_sha256` using the canonical sorted-JSON `o19_package_lifecycle.contract_digest` algorithm — verify with the schema contract test!)
   - `src/main/resources/cds-export/source-catalogue.json` (classify all 5 new tables as `"OPERATIONAL"` with clear descriptions; update `CdsExportSourceCatalogueUnitTest` if it asserts the operational table list)
   - `src/main/resources/cds-export/source-schema/clinical_source_catalogue.json` (refresh contract hashes via `scripts/verify-cds-export-source-catalogue.py --refresh-contract-hashes`)
   - `src/main/resources/db/reporting/carlos_report_grants.sql` (mark `hrm_sftp_config`, `hrm_poll_lock`, `hrm_poll_run`, `hrm_poll_item`, `hrm_alert_event` as `'restricted'`)
   - `QueryByExampleSqlValidator` + `QueryByExampleSqlValidatorUnitTest` (deny `hrm_sftp_config` and all secret-bearing/operational HRM transport tables from ad-hoc Query-By-Example SQL)
   - Verify `debian/assets/o19-manifest/o19map_schema.json` remains consistent (`test_manifest_integrity.py` / `generate_manifests.py --check`).

### 2.6 Ontario Feature Flag & Lazy Spring Wiring
1. **Default OFF:** HRM SFTP polling MUST be disabled by default (`hrm_sftp_config.enabled = 0`) and MUST ONLY activate when BOTH `billregion=ON` (Ontario deployment) AND `hrm_sftp_config.enabled = 1`.
2. **Non-Ontario Safety:** On BC or generic deployments (where `on/V1.0.59.88` is not applied and `encryption.util.secret.key` may not be configured), HRM SFTP beans MUST be lazily resolved or cleanly guarded so startup, context initialization, and scheduled ticks NEVER query `hrm_sftp_*` tables or fail startup.
3. Wire JPA entity package `io.github.carlos_emr.carlos.integration.hrm.model` in `spring_jpa.xml` and Spring bean definitions in `applicationContextHrmSftp.xml` (imported from `applicationContext.xml` with `lazy-init="true"`, mirroring `applicationContextOneId.xml`).

---

## 3. Behavioral Requirements

1. **Key Vault Service (`HrmCredentialVaultService`):**
   - Encrypts SSH private key PEM, optional passphrase, and 32-char hex AES-128 key using `EncryptionUtils.encrypt(String)` before persisting to `hrm_sftp_config`.
   - Never returns plaintext private keys, passphrases, or AES keys to callers outside the transport/decryption layer; UI status DTOs expose ONLY boolean `configured` flags and non-secret fingerprints (e.g., SSH key SHA-256 fingerprint, AES key last-4 checksum or SHA-256 prefix).
   - Validates key formats on save (valid SSH private key parseable by JSch, valid 32-char hex AES-128 key, non-empty host-key pin/known_hosts when enabling).
   - Rejects enabling SFTP polling if host, username, host-key pin, SSH key, or AES key is missing.
2. **AES Decryption Service (`HrmPayloadDecryptor`):**
   - Decodes 32-char hex key to 16 bytes (zeroing intermediate byte buffers in a `finally` block where feasible).
   - Decrypts using `Cipher.getInstance("AES/ECB/PKCS5Padding")`, enforcing size caps and UTF-8 validity.
   - Throws a typed, PHI-free `HrmDecryptionException` on invalid key, invalid block length, or padding failure.
3. **SFTP Client Abstraction (`HrmSftpClient` + `JschHrmSftpClient`):**
   - Defines a clean interface (`connect`, `listFiles`, `downloadFile`, `deleteFile`, `close`) so unit and integration tests can supply in-memory or local mock SFTP implementations without external network calls.
   - `JschHrmSftpClient` enforces `StrictHostKeyChecking=yes`, loads pinned host keys into JSch's `HostKeyRepository` from `known_hosts_entry` / `host_key_fingerprint`, authenticates with in-memory key bytes (`jsch.addIdentity("hrm-vault", keyBytes, null, passphraseBytes)` — never writing decrypted private keys to disk!), sets connect/socket timeouts, and validates every remote filename against path-traversal characters (`/`, `\`, `..`, control chars).
4. **Atomic Ingestion Pipeline (`HrmIngestionPipelineService`):**
   - For each remote file:
     1. Download encrypted bytes into bounded in-memory buffer or temp staging file under validated temp directory (aborting if exceeding `maxFileSizeBytes`).
     2. Decrypt via `HrmPayloadDecryptor`.
     3. Validate decrypted XML against `ontariomd_hrm.xsd` / `ontariomd_hrm_dt.xsd` via `HrmSchemaValidator`.
     4. Unmarshal via `HRMReportParser.unmarshal(...)` into `HRMReport`.
     5. Compute the three MD5 digests (full-document, transaction-free, and demographic-free).
     6. Execute transactional DB persistence + durable `DOCUMENT_DIR` write (if DB commit fails, roll back and clean up the newly written staging/destination file; never leave orphaned files or uncommitted rows).
     7. Execute remote `deleteFile` ONLY inside an after-commit step (or immediately after the `TransactionTemplate` commit returns) when `delete_remote_after_commit = true`.
   - Zero partial-batch abort on single bad file: if file 2 of 5 fails decryption or XSD validation, record failure for file 2, leave file 2 on remote server, and continue processing files 3–5, setting run status to `PARTIAL`.
5. **Cluster-Safe Scheduler & Outage Alerting (`HrmSftpPollingOrchestrator`):**
   - Acquires a time-bounded lease in `hrm_poll_lock` before starting a poll; if another node holds an unexpired lease, records `SKIPPED_LOCKED` (or skips cleanly without double-polling).
   - Tracks `consecutive_failure_count` on `hrm_sftp_config`. When `consecutive_failure_count >= outage_alert_threshold` (default 3) OR immediately on `HOST_KEY_MISMATCH`, inserts a PHI-free row in `hrm_alert_event`. Resets `consecutive_failure_count = 0` on the next successful poll.
   - Exposes a manual trigger method (`triggerManualPoll(LoggedInInfo)`) enforcing `_hrm.administrator` or `_admin.hrm` write privilege and logging a structured `LogAction` audit entry.

---

## 4. Security & Privacy

1. **Zero Plaintext Secrets:** SSH private keys, passphrases, and AES decryption keys MUST NEVER be stored in plaintext in database columns, `carlos.properties`, environment dumps, temp files on disk, or logs.
2. **Mandatory Host-Key Pinning:** SFTP connections MUST fail closed on unknown or changed server host keys (`HOST_KEY_MISMATCH` alert raised immediately).
3. **XXE & Resource Exhaustion Protection:** XML schema validation and parsing MUST disable external DTDs/entities and enforce bounded file sizes (25 MiB default) and JDK 25 entity limits.
4. **Path Traversal Protection:** Remote filenames MUST be sanitized/validated before any staging or `DOCUMENT_DIR` path construction, and all filesystem paths MUST pass `PathValidationUtils`.
5. **Zero PHI in Logs, Errors & Audit Tables:** Application logs, exception messages, `hrm_poll_run.error_summary`, `hrm_poll_item`, and `hrm_alert_event` MUST NEVER contain patient names, health card numbers, DOBs, clinical report text, or raw decrypted XML.
6. **RBAC:** Manual polling and configuration mutations require `_hrm.administrator` or `_admin.hrm` (`"w"` privilege) via `SecurityInfoManager.hasPrivilege(...)`.

---

## 5. Acceptance Criteria

1. `HrmPayloadDecryptor` decrypts valid AES-128-ECB/PKCS5Padding ciphertexts using 32-char hex keys and fails closed on wrong key length, non-hex key, truncated ciphertext, wrong padding, or oversized payload.
2. `HrmSchemaValidator` accepts valid OntarioMD HRM 1.1.2 XML (including 9-character `DeliverToUserID` for 8-digit CNO numbers and multi-megabyte Base64 binary reports under JDK 25 limits) and rejects malformed XML, schema violations, and XXE/DOCTYPE payloads.
3. `HrmIngestionPipelineService` verifies strict ordering: remote `deleteFile` is NEVER called when decryption, XSD validation, `DOCUMENT_DIR` write, or DB commit throws; remote `deleteFile` IS called strictly after DB commit succeeds.
4. Deduplication tests prove exact duplicates increment the duplicate-received counter (`getNumDuplicatesReceived`) without adding rows, cross-recipient deliveries route the existing `HRMDocument`, and changed-demographic deliveries link `parentReport`.
5. `HrmCredentialVaultService` stores only `EncryptionUtils`-encrypted blobs in `hrm_sftp_config` and never exposes plaintext keys in status views or logs.
6. `HrmSftpPollingOrchestrator` enforces Ontario-region + enabled guards, distributed lease locking, consecutive-failure outage alerting, and immediate `HOST_KEY_MISMATCH` alerting.
7. Flyway migration `on/V1.0.59.88__hrm_sftp_transport_and_audit.sql` and all 7 schema-governance files pass every contract, catalogue, grants, and Query-By-Example validator test.
8. All `Batch9aCharacterizationTest` tests and new Role B unit/integration tests pass offline (`mvn -B -ntp -o test`), Checkstyle/SpotBugs/PMD/encoder/SecurityException linters pass, and every new file carries the `AGPL-3.0-or-later` SPDX header.
