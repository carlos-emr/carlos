<!--
  Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.

  This software is published under the GNU Affero General Public License.
  This program is free software; you can redistribute it and/or
  modify it under the terms of the GNU Affero General Public License
  as published by the Free Software Foundation; version 3
  of the License, or (at your option) any later version.

  This program is distributed in the hope that it will be useful,
  but WITHOUT ANY WARRANTY; without even the implied warranty of
  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
  GNU Affero General Public License for more details.

  You should have received a copy of the GNU Affero General Public License
  along with this program; if not, see <https://www.gnu.org/licenses/>.

  SPDX-License-Identifier: AGPL-3.0-or-later

  CARLOS EMR Project
  https://github.com/carlos-emr/carlos
-->

# OntarioMD HRM v4.3 Clean-Room Conformance Traceability Matrix

- **Program:** CARLOS EMR Clean-Room v2 — Track 2 Subsystem 1 (OntarioMD HRM v4.3)
- **Authoritative External Standards:**
  - OntarioMD *EMR Specification — Health Report Manager (HRM) [ON] v4.3 Final* (`PCON-2024-02`)
  - OntarioMD HRM XML Schema Definition v1.1.2 (`ontariomd_hrm.xsd`, `ontariomd_hrm_dt.xsd`)
  - OntarioMD HRM eNotifications Pipeline Specification (Hospital ADT → Ontario Health CHRIS → HRM → Clinician EMR)
  - OntarioMD HRM Preference Management Specification (2025/2026 facility/report-type preference updates)
  - OntarioMD CDS-S 5.2 Export Specification (`CdsExportHospitalReportMessage` / `ReadHRMFile`)
- **Delivery Batches:** `batch-9a` (Transport, Crypto, Schema, Pipeline, Flyway & Governance), `batch-9b` (Clinical Conformance, Action Replacements, `ReadHRMFile`, Admin UI), `batch-9c` (Synthetic Conformance Harness, OSCAR 19 Regression & Traceability)

---

## Verification Status Legend

| Status | Meaning |
| --- | --- |
| `AUTOMATED_UNIT` | Verified offline on every build via deterministic JUnit 5 unit tests and synthetic `FAKE-*` fixtures. |
| `AUTOMATED_INTEGRATION` | Verified via end-to-end offline pipeline / embedded servlet / H2 or MariaDB integration suites. |
| `STAGE_4_5_EXTERNAL_CERTIFICATION_GATE` | Requires live OntarioMD conformance lab SFTP credentials, OntarioMD test harnesses, or 4-week Reference Site stabilization outside offline CI. |

---

## OntarioMD HRM v4.3 Functional Domain Traceability (`HRM01`–`HRM12`)

| Domain ID | OntarioMD HRM v4.3 Requirement | Clean-Room Implementation Classes / Endpoints | Automated Verification Suites & Key Test Methods | Verification Status |
| --- | --- | --- | --- | --- |
| **HRM01** | **SFTP Transport, Strict Host-Key Pinning & AES-128-ECB Decryption:** SSH key-based SFTP client with strict `known_hosts` host-key pinning (fail-closed on mismatch), encrypted credential vault (`EncryptionUtils` AES-GCM), and OntarioMD `AES/ECB/PKCS5Padding` 32-char hex decryption strictly prior to disk write. | `HrmSftpClient`, `JschHrmSftpClient`, `JschHrmSftpClientFactory`, `HrmSftpConnectionSpec`, `HrmRemoteFilenameValidator`, `HrmPayloadDecryptor`, `HrmCredentialVaultService`, `applicationContextHrmSftp.xml`, `V1.0.59.88__hrm_sftp_transport_and_audit.sql` | `Batch9aCharacterizationTest`, `HrmPayloadDecryptorUnitTest`, `HrmCredentialVaultServiceUnitTest`, `HrmDigestAndSftpSecurityUnitTest`, `HrmConformanceHarnessUnitTest.shouldIngestAllFifteenPositiveFixturesEndToEnd_withDeduplicationVersionsENotifCnoAndPostCommitDelete` | `AUTOMATED_UNIT`, `AUTOMATED_INTEGRATION`, `STAGE_4_5_EXTERNAL_CERTIFICATION_GATE` (live OntarioMD SFTP lab key exchange) |
| **HRM02** | **OntarioMD HRM 1.1.2 XSD Validation & XML Hardening:** Validate decrypted payloads against bundled `ontariomd_hrm.xsd` / `ontariomd_hrm_dt.xsd` with DOCTYPE/XXE disabled, JDK 25 entity limits, 25 MiB cap, and strict UTF-8 / ISO-8859-1 normalization. | `HrmSchemaValidator`, `HrmXmlReader`, `HRMReportParser`, `HrmDocumentStorageHelper` | `HrmSchemaValidatorUnitTest`, `HrmXmlReaderAndReportUnitTest`, `Batch9cCharacterizationTest.shouldProvideSyntheticPositiveConformanceFixtures_validatingAgainstHrmXsd112`, `HrmConformanceHarnessUnitTest.shouldHandlePartialBatchResilience_andLeakZeroPhiOrSecretsInLogsAndAuditRows` | `AUTOMATED_UNIT` |
| **HRM03** | **Demographic Matching (4-Way vs 2-Way) & Single-Chart Re-Link Integrity:** Configurable `FOUR_WAY` (HIN + DOB + Gender + Last Name) vs `TWO_WAY` (HIN + DOB) via `hrm_sftp_config.demo_matching_mode` with fallback to `omd_hrm_demo_matching_criteria`; ambiguity guard (never misattach across duplicate matches); atomic single-chart manual re-link (never dual-attached). | `HrmRoutingService.matchDemographic(HRMReport, String)`, `HrmReportMutationService.assignDemographic`, `HrmReportModify2Action` | `ReadHrmFileAndClinicalConformanceUnitTest.shouldSupportCnoOlisAndDemographicModes_whenRoutingHrmReports`, `ReadHrmFileAndClinicalConformanceUnitTest.shouldEnforceSingleChartManualRelinkInvariant_byDeletingPreviousLinkBeforeInsertingNewOne`, `HrmOscar19HistoricalCompatibilityUnitTest.shouldListDownloadVersionChainAndRelink_forHistoricalOscar19Rows`, `HrmBatch7ModifyCleanRoomUnitTest` | `AUTOMATED_UNIT`, `AUTOMATED_INTEGRATION` |
| **HRM04** | **Practitioner Matching & 8-Digit CNO Support:** Support 9-character `DeliverToUserID` (6-digit CPSO/OHIP, 8-digit CNO, 9-char prefixed `D`/`N`/`C`/`M`/`P`), `OMD_match_using_OLIS_identifier_type` disambiguation via `Provider.practitionerNoType`, `IncomingLabRules` `HRM` forwarding, and safe fallback to `unmatchedProviders` on ambiguity. | `HrmRoutingService.deliverToProviders`, `HrmProviderRoutingService`, `HRMReport.getDeliverToUserId` | `HrmRoutingAndDisplayUnitTest`, `ReadHrmFileAndClinicalConformanceUnitTest.shouldSupportCnoOlisAndDemographicModes_whenRoutingHrmReports`, `HrmConformanceHarnessUnitTest.shouldIngestAllFifteenPositiveFixturesEndToEnd_withDeduplicationVersionsENotifCnoAndPostCommitDelete` | `AUTOMATED_UNIT` |
| **HRM05** | **Duplicate Detection & Version Chain Management (Preliminary / Amended / Cancelled):** Exact full-document MD5 deduplication (`numDuplicatesReceived`), cross-recipient transaction-free MD5 routing (`ROUTED_EXISTING`), changed-demographic & facility/report-number parent linking, `HrmVersionService` / `HrmVersionOrdering`, and clinical status banners (`P`, `C`, `X`/`D`, `F`/`S`). | `HrmDigestCalculator`, `HrmIngestionPipelineService`, `HrmVersionService`, `HrmVersionOrdering`, `HrmReportStatusBanner`, `HrmReportDisplay2Action`, `displayHRMReport.jsp` | `HrmIngestionPipelineServiceUnitTest`, `HrmVersionServiceUnitTest`, `ReadHrmFileAndClinicalConformanceUnitTest.shouldClassifyResultStatusBanners_forCancelledAmendedPreliminaryAndFinal`, `HrmConformanceHarnessUnitTest.shouldIngestAllFifteenPositiveFixturesEndToEnd_withDeduplicationVersionsENotifCnoAndPostCommitDelete` | `AUTOMATED_UNIT` |
| **HRM06** | **Binary Clinical Attachments (PDF, TIFF, RTF, HTML) & Safe Streaming:** Deterministic lookup by `hrmDocumentId` or `hash` (resolving historic duplicate-hash rows without HTTP 500), `X-Content-Type-Options: nosniff`, RFC 6266/5987 `ContentDispositionHeader.buildStrict`, and strict inline allowlist (`application/pdf`, `image/tiff`, `image/jpeg`, `image/gif`, `image/png`; forcing `text/html`, `text/enriched`, `application/octet-stream` to `attachment`). | `HrmBinaryDownload2Action` (`/hospitalReportManager/HRMDownloadFile`), `HrmReportDisplayViewModelAssembler.classifyBinaryPreview`, `displayHRMReport.jsp` | `Batch9bCharacterizationTest.HrmDownloadContract`, `HrmBinaryDownload2ActionUnitTest`, `HrmConformanceHarnessUnitTest`, `HrmOscar19HistoricalCompatibilityUnitTest` | `AUTOMATED_UNIT` |
| **HRM07** | **Ontario Health eNotifications (ADT → CHRIS → HRM → EMR):** Structured detection and classification of Hospital ADT eNotifications (Admission, Discharge, ED Visit, Transfer, Cancelled ADT) without misclassifying standard Discharge Summaries; badges and metadata in DataTables JSON and report viewers. | `HrmENotificationClassifier`, `HrmInboxListAndCategory2Action` (`/hospitalReportManager/hrm`), `HrmReportDisplay2Action`, `ViewHRMDocList2Action`, `displayHRMReport.jsp`, `displayHRMDocList.jsp` | `ReadHrmFileAndClinicalConformanceUnitTest.shouldClassifyOntarioHealthENotifications_withoutMisclassifyingRoutineReports`, `HrmInboxListAndCategory2ActionUnitTest.shouldOmitLockedPatientRowsAndNotLeakCountsAndEmitENotificationMetadata_onDataTablesList`, `HrmConformanceHarnessUnitTest` | `AUTOMATED_UNIT`, `STAGE_4_5_EXTERNAL_CERTIFICATION_GATE` (Ontario Health CHRIS end-to-end reference feed) |
| **HRM08** | **Unmatched Patient & Provider Workqueue & Inbox API:** `/hospitalReportManager/hrm` DataTables listing supporting `demographicUnmatched`, `providerUnmatched`, `noSignOff`, `reportClass`, and `eNotificationOnly`; strict numeric paging/order validation; non-admin provider scoping; retired confidentiality statement HTTP `405`/`410` contracts. | `HrmInboxListAndCategory2Action` (`/hospitalReportManager/hrm`), `HRMDocumentDao.query`, `HRMDocumentDao.queryForCount` | `Batch9bCharacterizationTest.HrmListAndCategoryContract`, `HrmInboxListAndCategory2ActionUnitTest` | `AUTOMATED_UNIT` |
| **HRM09** | **Category & Facility/Report-Type Subclass Preference Administration UI:** Ontario-gated and RBAC-gated (`_hrm.administrator` / `_admin.hrm`) Struts 7 admin actions and scriptlet-free OWASP-encoded JSPs for SFTP config, key-vault status (write-only secrets), manual poll trigger, alert acknowledgement, categories, and facility/wildcard `HRMSubClass` mappings. | `ViewHrmConfig2Action`, `SaveHrmConfig2Action`, `TriggerHrmPoll2Action`, `AcknowledgeHrmAlert2Action`, `ViewHrmCategories2Action`, `SaveHrmCategory2Action`, `SaveHrmSubClassMapping2Action`, `DeleteHrmSubClassMapping2Action`, `adminHrmConfig.jsp`, `adminHrmCategories.jsp`, `leftNav.jspf`, `HttpMethodGuardFilter` | `Batch9bCharacterizationTest.HrmAdminRoutesContract`, `HrmAdminWebActionsUnitTest`, `HttpMethodGuardFilterUnitTest`, `jspc:compile` (0 errors), `check-jsp-directives.py` (0 findings), `check-encoder-null-safety.sh` (PASS), `check-i18n-properties.sh` (5 locales 100%) | `AUTOMATED_UNIT`, `AUTOMATED_INTEGRATION` |
| **HRM10** | **Cluster-Safe Distributed Polling, Outage Alerting & Partial-Batch Recovery:** Distributed `hrm_poll_lock` lease acquisition with TTL expiration recovery, isolated per-file transactions with strict post-commit remote `rm`, consecutive-failure `SFTP_OUTAGE` alerting and recovery reset, immediate `HOST_KEY_MISMATCH` alerting, and `PARTIAL` run status isolation. | `HrmSftpPollingOrchestrator`, `HrmSftpPollingScheduler`, `HrmPollLockDao`, `HrmPollRunDao`, `HrmPollItemDao`, `HrmAlertEventDao`, `HrmFeatureAvailability` | `HrmSftpPollingOrchestratorUnitTest`, `HrmIngestionPipelineServiceUnitTest`, `HrmConformanceHarnessUnitTest.shouldRaiseOutageAlertAfterThresholdFailures_andResetCounterOnRecoveryPoll`, `HrmConformanceHarnessUnitTest.shouldFailClosedImmediatelyOnHostKeyMismatch_withoutListingOrDeletingFiles`, `HrmConformanceHarnessUnitTest.shouldHandlePartialBatchResilience_andLeakZeroPhiOrSecretsInLogsAndAuditRows` | `AUTOMATED_UNIT`, `AUTOMATED_INTEGRATION`, `STAGE_4_5_EXTERNAL_CERTIFICATION_GATE` (4-week Reference Site production stabilization) |
| **HRM11** | **PHIPA Privacy, RBAC, Patient Lockout & Zero-PHI Log/Audit Hygiene:** Mandatory `_hrm` / `_hrm.administrator` RBAC, `HRMReportAccess` patient-lockout enforcement before disk reads and with non-leaking DataTables counts, `QueryByExampleSqlValidator` / `carlos_report_grants.sql` blocking of `hrm_sftp_config` / `hrm_poll_*` / `hrm_alert_event`, and zero PHI/secrets in logs or operational audit tables. | `HRMReportAccess`, `HrmInboxListAndCategory2Action`, `HrmBinaryDownload2Action`, `HrmAdminSupport`, `QueryByExampleSqlValidator`, `carlos_report_grants.sql`, `LogAction` | `HrmInboxListAndCategory2ActionUnitTest`, `HrmBinaryDownload2ActionUnitTest`, `HrmAdminWebActionsUnitTest`, `QueryByExampleSqlValidatorUnitTest`, `QueryByExampleReportingClassificationUnitTest`, `HrmConformanceHarnessUnitTest.shouldHandlePartialBatchResilience_andLeakZeroPhiOrSecretsInLogsAndAuditRows` | `AUTOMATED_UNIT` |
| **HRM12** | **OntarioMD CDS-S 5.2 Export (`ReadHRMFile`) & OSCAR 19 Historical Compatibility:** Exact ABI compatibility for `DemographicExportAction42Action`, fixed OBR bounds check (`o` vs `obr.size()`), null-safe partial dates, streaming Base64 `<Media>` spooling & cleanup, `CdsExportHospitalReportMessage` fixture parsing, relocated `DOCUMENT_DIR` basename recovery, and legacy OSCAR 19 schema/MD5/duplicate-hash parity. | `ReadHRMFile`, `CdsExportHospitalReportMessage`, `HRMReportParser`, `HrmXmlReader`, `HrmDigestCalculator`, `cds-export/source-catalogue.json`, `database/mysql/schema-contract/on.json`, `o19-pre-copy-transitions.json` | `Batch9bCharacterizationTest.ReadHrmFileContract`, `ReadHrmFileAndClinicalConformanceUnitTest`, `HrmOscar19HistoricalCompatibilityUnitTest`, `CdsExportHrmConformanceFixturesUnitTest`, `CdsExportSourceCatalogueUnitTest`, `HrmEntitySchemaContractUnitTest` | `AUTOMATED_UNIT`, `AUTOMATED_INTEGRATION`, `STAGE_4_5_EXTERNAL_CERTIFICATION_GATE` (OntarioMD CDS-S 5.2 external validator sign-off) |

---

## Synthetic Conformance Fixture Inventory (`src/test/resources/hrm/conformance/`)

All fixtures below are 100% synthetic, freshly authored with `FAKE-*` markers, zero real PHI, and zero real OntarioMD credentials:

| Fixture | Type | Scenario Verified |
| --- | --- | --- |
| `fake-hrm-text-mr.xml` | Positive (XSD 1.1.2 valid) | Medical Records Report (`Text`), full demographics, single OBR, `ResultStatus=S`. |
| `fake-hrm-binary-pdf.xml` | Positive (XSD 1.1.2 valid) | Diagnostic Imaging binary `.pdf` attachment (`inline` allowed + `nosniff`, Base64 spooling). |
| `fake-hrm-binary-rtf.xml` | Positive (XSD 1.1.2 valid) | Medical Records binary `.rtf` attachment (`attachment` forced + `nosniff`). |
| `fake-hrm-binary-tiff.xml` | Positive (XSD 1.1.2 valid) | Diagnostic Imaging binary `.tiff` attachment (`image/tiff`, `inline` allowed + `nosniff`). |
| `fake-hrm-binary-html.xml` | Positive (XSD 1.1.2 valid) | Binary `.html` attachment strictly forced to `attachment` even when `?disposition=inline`. |
| `fake-hrm-enotification-adt.xml` | Positive (XSD 1.1.2 valid) | Hospital ADT → CHRIS → HRM ED Visit eNotification (`SendingFacility=CHRS`). |
| `fake-hrm-cno-8digit.xml` | Positive (XSD 1.1.2 valid) | Unprefixed 8-digit CNO nurse practitioner `DeliverToUserID`. |
| `fake-hrm-cno-9char-prefixed.xml` | Positive (XSD 1.1.2 valid) | 9-character prefixed CNO `DeliverToUserID` (`N87654321`). |
| `fake-hrm-version-initial.xml` | Positive (XSD 1.1.2 valid) | Initial Preliminary (`P`) report anchoring version chain. |
| `fake-hrm-version-amended.xml` | Positive (XSD 1.1.2 valid) | Corrected/Amended (`C`) child version sharing facility report key. |
| `fake-hrm-version-cancelled.xml` | Positive (XSD 1.1.2 valid) | Cancelled/Deleted (`D`) child version sharing facility report key. |
| `fake-hrm-duplicate-exact.xml` | Positive (XSD 1.1.2 valid) | Exact full-MD5 duplicate incrementing `numDuplicatesReceived`. |
| `fake-hrm-cross-recipient.xml` | Positive (XSD 1.1.2 valid) | Cross-recipient transaction-free MD5 re-delivery (`ROUTED_EXISTING`). |
| `fake-hrm-optional-nodes.xml` | Positive (XSD 1.1.2 valid) | Omitted optional demographics/author/subclass + partial `YearOnly`/`YearMonth` dates. |
| `fake-hrm-multi-obr.xml` | Positive (XSD 1.1.2 valid) | 3 `OBRContent` entries verifying `ReadHRMFile` OBR indexing (`0..2`) and subclass persistence. |
| `fake-hrm-malformed.xml` | Negative | Unclosed XML tag rejection (`SCHEMA_INVALID`, `ReadHRMFile.isUnreadable() == true`). |
| `fake-hrm-invalid-schema.xml` | Negative | 10-character `DeliverToUserID` violating XSD 1.1.2 `maxLength=9`. |
| `fake-hrm-xxe.xml` | Negative | External entity `<!DOCTYPE>` attack blocked fail-closed across all parsers. |
| `fake-hrm-corrupt-ciphertext.enc` | Negative | Truncated/corrupted non-block-aligned AES ciphertext (`DECRYPT_FAILED`). |

---

## External OntarioMD Stage 4 & Stage 5 Certification Gates (Out of Offline CI Scope)

The following activities cannot execute inside an offline clean-room sandbox and remain explicit external certification gates for OntarioMD validation:

1. **Stage 4 OntarioMD Conformance Lab Validation:** Live SFTP key exchange against OntarioMD's Conformance Test Server using OntarioMD-issued clinic SSH credentials, host-key fingerprint pinning, and OntarioMD's external test-script execution for HRM v4.3 and eNotifications.
2. **Stage 5 Reference Site Stabilization (4-Week Live Pilot):** Live production monitoring of `hrm_poll_run`, `hrm_poll_item`, and `hrm_alert_event` telemetry across a participating Ontario clinic receiving real hospital ADT/CHRIS eNotifications and hospital reports.
3. **OntarioMD CDS-S 5.2 External Export Validator Sign-Off:** Submission of exported CDS-S 5.2 clinic test archive containing HRM text and carried binary reports to OntarioMD's external CDS validation suite.
