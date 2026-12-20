# Clean-Room Functional Specification: Track 2 Batch 9c — OntarioMD HRM v4.3 Conformance Harness, Mock SFTP Integration, OSCAR 19 Historical Regression & Traceability Matrix

- **Program:** CARLOS EMR Clean-Room v2 (Track 2 — OntarioMD Conformance on `release/2026.08`)
- **Batch ID:** `batch-9c`
- **Target Packages & Docs:** `io.github.carlos_emr.carlos.integration.hrm` (test suites), `src/test/resources/hrm/conformance/` (100% synthetic `FAKE-*` fixtures), `docs/security/cleanroom/track2-hrm/hrm-v4.3-traceability-matrix.md`
- **Authoritative External Standards:**
  - OntarioMD *EMR Specification — Health Report Manager (HRM) [ON] v4.3 Final* (`PCON-2024-02`, Stages 4 & 5 validation scenarios)
  - OntarioMD HRM XML Schema Definition v1.1.2 (`ontariomd_hrm.xsd`, `ontariomd_hrm_dt.xsd`)
  - OntarioMD CDS-S 5.2 Export Validation (`CdsExportHospitalReportMessage` / `ReadHRMFile`)
- **License Header Requirement:** Every newly created Track 2 Java, XML, and Markdown file MUST carry `SPDX-License-Identifier: AGPL-3.0-or-later` with the standard CARLOS EMR Project GNU Affero General Public License v3 or later header.

---

## 1. Scope & Purpose

Batch 9c delivers end-to-end automated conformance verification for CARLOS EMR's clean-room OntarioMD HRM v4.3 implementation (Batches 9a + 9b) and proves zero regression for OSCAR 19 historical migrated HRM records and OntarioMD CDS-XSD export.

All test fixtures MUST be 100% synthetic, freshly authored with `FAKE-*` identifiers (zero real patient names, zero real OHIP/HIN numbers, zero real hospital or clinician PII, zero copied vendor sample files).

---

## 2. External Contracts

### 2.1 Synthetic OntarioMD HRM 1.1.2 Conformance Fixture Suite
Create a self-contained directory of synthetic XML fixtures under `src/test/resources/hrm/conformance/` (each validating cleanly against `src/main/resources/xsd/hrm/1.1.2/ontariomd_hrm.xsd` except explicit negative-test fixtures):
1. **Plain Text Clinical Report (`fake-hrm-text-mr.xml`):** Medical Records Report (`Format=Text`, `Media=Embedded`), complete demographics, single OBR, Final (`F`) status.
2. **Binary PDF Attachment (`fake-hrm-binary-pdf.xml`):** Diagnostic Imaging Report with valid minimal Base64-encoded PDF (`%PDF-1.4...`), verifying AES encrypt→decrypt→XSD validate→store→download (`inline` allowed + `nosniff`).
3. **Binary RTF Attachment (`fake-hrm-binary-rtf.xml`):** Medical Records Report with Base64-encoded RTF (`{\rtf1 ...}`), verifying download forces `attachment` disposition.
4. **Binary TIFF Attachment (`fake-hrm-binary-tiff.xml`):** Diagnostic Imaging Report with valid minimal Base64-encoded TIFF header, verifying `image/tiff` content type and `inline` allowlist.
5. **Binary HTML Attachment (`fake-hrm-binary-html.xml`):** Report with `.html` binary attachment verifying download strictly forces `Content-Disposition: attachment` and `X-Content-Type-Options: nosniff` even when `?disposition=inline` is requested.
6. **eNotification Report (`fake-hrm-enotification-adt.xml`):** Hospital ADT / CHRIS eNotification (ED Visit / Discharge), verifying `HrmENotificationClassifier` detection, category mapping, and UI/JSON indicators.
7. **8-Digit CNO Practitioner Report (`fake-hrm-cno-8digit.xml`):** `DeliverToUserID` carrying an 8-digit CNO registration number (and a 9-character prefixed variant), verifying XSD 1.1.2 compliance and practitioner routing.
8. **Amended (`C`) & Cancelled (`X`) Version Chain (`fake-hrm-version-initial.xml`, `fake-hrm-version-amended.xml`, `fake-hrm-version-cancelled.xml`):** Same `SendingFacility` + `SendingFacilityReportNumber`, verifying parent/version linking, status rendering, and ordering.
9. **Exact Duplicate & Cross-Recipient Re-Delivery (`fake-hrm-duplicate-exact.xml`, `fake-hrm-cross-recipient.xml`):** Verifying the duplicate-received counter (`getNumDuplicatesReceived`) increments without duplicate `HRMDocument` rows and cross-recipient routing adds no duplicate provider routes.
10. **Optional-Nodes & Partial-Date Report (`fake-hrm-optional-nodes.xml`):** Omitting optional address/phone/sub-class/middle-name nodes and using partial dates (`YearMonth`/`YearOnly`), verifying null-safe parsing, display, and `ReadHRMFile` CDS export.
11. **Multi-OBR Report (`fake-hrm-multi-obr.xml`):** Single `ReportsReceived` containing 3+ `OBRContent` entries, verifying `ReadHRMFile.getReportOBRContent(0, 0..2)` and subclass persistence.
12. **Negative Security & Resilience Fixtures:** Malformed XML, schema-invalid XML (e.g., `DeliverToUserID` length 10), XXE `<!DOCTYPE>` payload, and truncated/corrupted AES ciphertext.

### 2.2 End-to-End Mock SFTP & Outage Recovery Test Harness
1. Implement an offline in-process test harness (`HrmEndToEndPipelineIntegrationTest` / `HrmConformanceHarnessUnitTest`) that exercises the full pipeline using synthetic AES-128-ECB encrypted payloads served by an in-memory/mock `HrmSftpClient`:
   - Full ingest cycle across all 11 positive fixtures (encrypt with random 128-bit test hex key → pull → decrypt → XSD validate → store in temp `DOCUMENT_DIR` → persist → verify remote `deleteFile` invoked strictly post-commit).
   - Simulated SFTP outage across `outage_alert_threshold` consecutive runs → verify `SFTP_OUTAGE` alert creation → subsequent recovery poll succeeds, ingests backlog cleanly, and resets `consecutive_failure_count` to `0`.
   - Simulated host-key mismatch → verify immediate fail-closed abort and `HOST_KEY_MISMATCH` alert creation with zero files downloaded or deleted.
   - Partial-batch resilience: 1 corrupt ciphertext + 1 XXE XML + 2 valid encrypted reports in one poll → valid reports commit and are acknowledged on remote SFTP, invalid files fail safely without deleting remote files, run status = `PARTIAL`, zero PHI in logs/audit tables.

### 2.3 OSCAR 19 Historical Data & CDS-XSD Export Regression Suite
1. **OSCAR 19 Migrated `DOCUMENT_DIR` & `HRMDocument*` Compatibility Suite (`HrmOscar19HistoricalCompatibilityUnitTest`):**
   - Construct synthetic OSCAR 19-shaped `HRMDocument` rows (basename-only `reportFile`, legacy full-document / transaction-free / demographic-free MD5 digests, legacy `HRMCategory` subclass mnemonic mapping via `setSubClassNameMnemonic`, `HRMDocumentToDemographic`, `HRMDocumentToProvider`, `HRMDocumentComment`, `HRMDocumentSubClass` with nullable `isActive`), plus duplicate-hash legacy rows.
   - Verify 100% compatibility across:
     - Report listing (`/hospitalReportManager/hrm`)
     - Binary attachment download (`/hospitalReportManager/HRMDownloadFile` with duplicate-hash rows)
     - Report display & version chaining (`HRMReportParser`, `HrmVersionService`)
     - Manual patient re-link (single-chart attachment invariant)
     - CDS export via `ReadHRMFile` (text + spooled binary media + multi-OBR + cleanup) and `CdsExportHospitalReportMessage` compatibility.

### 2.4 OntarioMD HRM v4.3 Conformance Traceability Matrix
Author **`docs/security/cleanroom/track2-hrm/hrm-v4.3-traceability-matrix.md`** mapping OntarioMD *EMR HRM [ON] v4.3 Final* requirement categories (`HRM01`–`HRM12` functional domains: SFTP/encryption transport, XSD 1.1.2 validation, demographic 4-way/2-way matching & re-link, practitioner matching incl. 8-digit CNO, duplicate/amended/cancelled version management, binary attachments PDF/RTF/TIFF, eNotifications ADT→CHRIS→HRM, unmatched workqueue, category/subclass preference management, outage/error alerting, PHIPA audit & PHI-free logging, and CDS-XSD export / OSCAR 19 historical compatibility) to:
- Implementing clean-room class(es) / endpoint(s)
- Automated test class(es) & method(s) verifying the requirement
- Verification status (`AUTOMATED_UNIT`, `AUTOMATED_INTEGRATION`, `STAGE_4_5_EXTERNAL_CERTIFICATION_GATE` where OntarioMD external lab credentials or 4-week Reference Site stabilization are required).

---

## 3. Behavioral Requirements

1. Every synthetic fixture MUST run completely offline (`mvn -B -ntp -o test`) with zero network dependencies and deterministic assertions (no wall-clock flakiness or hardcoded absolute paths).
2. All temp directories (`DOCUMENT_DIR`, spool directories) MUST use JUnit 5 `@TempDir` and leave zero files behind after tests finish.
3. Log-capture assertions MUST verify that neither patient names, health card numbers (`FAKE-*` test tokens), nor raw decrypted XML ever appear in log output during success or failure paths.

---

## 4. Security & Privacy

1. **FAKE Data Only:** All fixtures, test patients, HINs, provider IDs, and facility names MUST use clearly synthetic `FAKE-*` identifiers (e.g., `FAKE-PATIENT`, `9999999999` synthetic test HIN, `FAKE-HOSP-01`). Zero real PHI or real Ontario clinician identifiers.
2. **No Hardcoded Real Keys:** All AES and SSH test keys used in fixtures MUST be ephemeral test-only keys generated in test setup or explicitly marked `TEST-ONLY-EPHEMERAL`, never real OntarioMD credentials.
3. **Log Hygiene Verification:** Include an explicit log-redaction test asserting zero leakage of synthetic patient name, synthetic HIN, AES key hex string, and SSH private key material across `INFO`, `WARN`, and `ERROR` logs.

---

## 5. Acceptance Criteria

1. All 12 synthetic OntarioMD HRM 1.1.2 fixture scenarios exist under `src/test/resources/hrm/conformance/` and pass automated validation and pipeline tests offline.
2. Mock SFTP end-to-end tests verify atomic post-commit remote deletion, partial-batch resilience, consecutive-failure outage alerting & recovery, and immediate host-key mismatch fail-closed handling.
3. OSCAR 19 historical compatibility tests verify migrated `DOCUMENT_DIR` basename resolution, duplicate-hash downloads, nullable `isActive` subclasses, single-chart re-link, and `ReadHRMFile` CDS export with multi-OBR and Base64 spooling.
4. `docs/security/cleanroom/track2-hrm/hrm-v4.3-traceability-matrix.md` exists, covers all HRM v4.3 domains with exact class and test references, and distinguishes automated checks from external OntarioMD Stage 4/5 certification gates.
5. All `Batch9cCharacterizationTest` tests and Role B conformance suites pass offline (`mvn -B -ntp -o test`), Checkstyle/SpotBugs/PMD/BDD-naming linters pass, and every new file carries the `AGPL-3.0-or-later` SPDX header.
