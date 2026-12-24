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
# OntarioMD OLIS v4.4 Conformance & Clean-Room Traceability Matrix

- **Program:** CARLOS EMR Clean-Room v2 — Track 2 Subsystem 2 (OntarioMD OLIS)
- **Authoritative External Standards:**
  - OntarioMD *EMR Specification — Ontario Laboratories Information System (OLIS) [ON] v4.4 Final* (`PCON-2024-02`)
  - Ontario Health *OLIS HL7 FHIR Implementation Guide — Provider Query* (`v2.0.2 Final` / `v2.0.1 Final`)
  - Ontario Health *OLIS Interface Specification* (`R01.33`, HL7 v2.3.1 `SPQ^Znn^SPQ_Q08` queries in a PKCS#7-signed `HIALRequest`/`SignedRequest`/`SignedData` SOAP request). **Not met and not offered in 2026.08**; see [Scope of release 2026.08](#scope-of-release-202608).
- **Conformance Verification Model:** All automated conformance suites run 100% offline using synthetic `FAKE-*` fixtures (`src/test/resources/olis/conformance/`), ephemeral runtime-generated X.509 test keystores, and deterministic unit/integration harnesses.

### Scope of release 2026.08

- **Offered:** the manual patient search over FHIR R4, with consent override, import, PDF and nomenclature upload.
- **Not offered:** the HL7/SOAP connection, and automatic and manual polling, which has no other connection. The code builds HL7 v2.5.1 `QBP^Znn^QBP_Q11` messages in a WS-Security envelope of its own. The published specification (`R01.33`) defines neither, and a reply in the published signed form cannot be opened, so no result can arrive this way.
- **How it is closed:** `OlisFeatureAvailability.isHl7TransportOffered()` is a constant `false`; no property or setting opens it. The scheduler does not start, `admin/olis/pollNow` runs nothing and says so, a stored or posted HL7 switch counts as off, `olis/query` refuses every transport but FHIR before anything is sent or logged, and the SOAP credentials are not handed out. The settings page leaves the HL7 and polling fields out and says that both are not part of this release. Tables, columns and stored values are kept.
- **What stays in the repository:** the HL7, SOAP and polling classes and their tests, unreachable, for the project that builds the published format against the provincial test system. The rows below mark them *(closed)*: a passing test of a closed class is not evidence of conformance.

---

## 1. OntarioMD OLIS v4.4 Functional Requirements (`OLIS01` – `OLIS12`)

| Domain | Requirement Summary | Clean-Room Production Implementation | Struts / Config Routes | Automated Verification | Stage 4 External Gate |
|---|---|---|---|---|---|
| **OLIS01 — Authentication, Region Gating & Credentials** | Ontario-only activation (`billregion=ON`), ONE ID / ONE Access Gateway OAuth + PKI for FHIR R4, AES-256-GCM encrypted credential vault, zero secret echo. mTLS + WS-Security X.509 for HL7 SOAP *(closed)* | `OlisFeatureAvailability`, `OlisCredentialVaultService`, `OlisVaultStatus`, `OneAccessGatewayClient`; `CxfOlisSoapClient` *(closed)* | `admin/olis/settings`, `admin/olis/settings/save`, `olis/resume` (`OneIdReturnDestination.OLIS_RESUME`) | `OlisCredentialVaultServiceUnitTest`, `OlisWebActionsUnitTest`, `OlisClosedHl7JspIntegrationTest`; `OlisHl7AndSoapUnitTest` *(closed)* | Ontario Health PKI certificate validation & ONE ID Stage 4 smoke |
| **OLIS02 — Patient Laboratory Search (FHIR R4 only)** | Patient-specific queries by HIN + DOB, date axis (`OBSERVATION_DATE` / `LAST_UPDATED`), test request/result codes (≤200 / ≤100 caps), status & abnormal filters, 4 MiB response ceiling & windowing. `Z01`/`Z02`/`Z05`/`Z07`/`Z08`/`Z50` query builders *(closed)* | `OlisFhirQueryClient`, `OlisQueryGateway`, `ViewOlisSearch2Action`, `ExecuteOlisQuery2Action`, `ResumeOlisSearch2Action`; `OlisHl7QueryBuilder` *(closed)* | `olis/search`, `olis/query`, `olis/resume` | `OlisFhirQueryClientUnitTest`, `OlisConformanceHarnessUnitTest`, `OlisWebActionsUnitTest`; `OlisHl7AndSoapUnitTest` *(closed)* | OntarioMD Stage 4 Scenarios: Chemistry, Hematology, Filtered Query, Paginated Bundle |
| **OLIS03 — Automated Provider & Clinic Polling (`Z04` / `Z06`)** — **not offered in 2026.08** | *(closed)* Scheduled polling per provider (`Z04`) and facility (`Z06`), distributed DB lease (`olis_poll_lock`) with renewal, `DSC` continuation pointer traversal, outage detection (`POLL_OUTAGE` alert) & recovery | `OlisPollingOrchestrator`, `OlisPollingScheduler`, `OlisPollingBootstrap`, `OlisPollLockDao`, `OlisProviderPollStateDao`, `OlisPollRunDao`, `OlisAlertEventDao`, `TriggerOlisPoll2Action` | `admin/olis/pollNow` (answers that polling is not offered) | `OlisPollingOrchestratorAndNomenclatureUnitTest` (also proves that polling does not start), `OlisConformanceHarnessUnitTest` | Not ready for Stage 4: needs the published HL7 format first |
| **OLIS04 — Consent Block Detection (`320` / `920`) & Override** | Detect FHIR `OperationOutcome` `320`/`920` + `ServiceRequest` `ca-on-olis-ext-test-request-level-block` and `ERR`/`ZBX` blocks in stored HL7 results; PCOI/CMS viewlet launch under pinned `PcoiFramePolicyResolver` CSP `frame-src`; HL7 inline `ZPD`/override *(closed)*; PHIPA consent override log & POST-filtered report | `OlisFhirConsentDetector`, `PcoiConsentCodes`, `PcoiFramePolicyResolver`, `OlisConsentOverrideCoordinator`, `RecordOlisConsentDecision2Action`, `SubmitOlisConsentContext2Action`, `RecordOlisViewletAttempt2Action`, `RecordOlisViewletOutcome2Action`, `ViewOlisConsentReport2Action` | `olis/consentDecision`, `olis/consentContext`, `olis/viewletAttempt`, `olis/viewletOutcome`, `admin/olis/consentReport` | `OlisPollingOrchestratorAndNomenclatureUnitTest`, `OlisWebActionsUnitTest`, `OlisConformanceHarnessUnitTest`, `ClinicalProseWafExclusionRegressionTest` | Ontario Health PCOI Consent Override & CMS Context Handshake Stage 4 Scenarios |
| **OLIS05 — Result Parsing, Escapes & Normalization** | Parse FHIR R4 `DiagnosticReport` Bundles and stored or imported HL7 v2.5.1 `ORU^R01` (`RSP^K11` replies *(closed)*) with Z-segments (`ZBR`, `ZPD`, `ZPR`, `ZRP`, `ZBX`), HL7 escape codec (`\F\`, `\S\`, `\T\`, `\R\`, `\E\`, `\.br\`), microbiology parent-child susceptibility trees, and FHIR→HL7 conversion | `OlisFhirBundleParser`, `OlisHl7v251ResponseParser`, `OlisFhirToHl7Converter`, `OlisHl7EscapeCodec`, `OlisNormalizedReport` | Internal pipeline + `olis/query` + `olis/import` | `OlisFhirAndHl7ParserUnitTest`, `OlisConformanceHarnessUnitTest` | OntarioMD Stage 4 Microbiology Hierarchy, Special Characters & Escaping |
| **OLIS06 — Chart & Inbox Ingestion, Versioning & OSCAR 19 Parity** | Store `hl7TextMessage.type='OLIS_HL7'`, route `providerLabRouting.lab_type='HL7'` & `patientLabRouting.lab_type='HL7'`, `#857` `LabAttachmentReference.stored("HL7", labNo)`, Placer Group version chaining & unsigned reopening on amendment/cancellation, idempotent deduplication, `measurementsExt` `olis_status`, blocked-data isolation | `OlisInboxIngestionService`, `OlisHl7DisplayHandler`, `Factory.java`, `message_config.xml`, `ImportOlisResult2Action` | `olis/import` | `OlisInboxIngestionServiceUnitTest`, `OlisHl7DisplayHandlerUnitTest`, `OlisOscar19HistoricalCompatibilityUnitTest`, `FactoryUnitTest` | OntarioMD Stage 4 Prelim → Amended → Cancelled Lifecycle & Historical Chart Compatibility |
| **OLIS07 — Abnormal, Critical & Status Presentation** | Visually highlight Abnormal (`AB`, `H`, `L`, `A`) and Critically Abnormal (`CR`, `HH`, `LL`, `AA`), Preliminary/Amended/Cancelled banners, sensitive consent-override watermarks, and masked consent-blocked placeholders | `OlisHl7DisplayHandler`, `OlisLabPdfComposer`, `olis/search.jsp`, `olis-search.js`, `olis.css` | `olis/search`, `olis/pdf` | `OlisHl7DisplayHandlerUnitTest`, `OlisLabPdfComposerUnitTest`, `OlisConformanceHarnessUnitTest` | OntarioMD Stage 4 Clinical Safety Display Review |
| **OLIS08 — PDF Report Composition & Consultation Attachment** | OpenPDF 3.0.5 (`org.openpdf.*`) + `PdfFonts` full Unicode/French/CJK rendering, all OntarioMD report sections, `#857` `LabAttachmentReference` (`HL7:<id>`) compatibility, `application/pdf` + `nosniff` + `no-store` headers | `OlisLabPdfComposer`, `PrintOlisReport2Action` | `olis/pdf` | `Batch10cCharacterizationTest`, `OlisLabPdfComposerUnitTest`, `OlisWebActionsUnitTest`, `OlisOscar19HistoricalCompatibilityUnitTest` | OntarioMD Stage 4 Printable Report Inspection |
| **OLIS09 — Live Ontario Health Nomenclature Management** | Operator-uploaded Ontario Health Test Request & Test Result TSV/CSV files (≤10 MiB cap), transactional upsert into `olis_request_nomenclature` & `olis_result_nomenclature`, zero copyrighted Ontario Health CSVs committed to repository | `OlisNomenclatureLoaderService`, `OlisRequestNomenclatureDao`, `OlisResultNomenclatureDao`, `UploadOlisNomenclature2Action` | `admin/olis/nomenclature/upload`, `admin/olis/settings` | `OlisPollingOrchestratorAndNomenclatureUnitTest`, `OlisWebActionsUnitTest` | Operator Upload of Live Ontario Health Nomenclature Tables |
| **OLIS10 — Operational Audit Logging & Zero PHI Leakage** | PHI-free `olis_transaction_log` (`X-Request-Id`, `X-Correlation-Id`, `X-GtwyTxId`, `X-LobTxId`, status, duration, non-PHI error categories); explicit log-capture verification proving zero PHI/secret leakage | `OlisAuditLogService`, `OlisTransactionLogDao`, `ViewOlisTransactionLog2Action` | `admin/olis/transactionLog` | `OlisPollingOrchestratorAndNomenclatureUnitTest`, `OlisConformanceHarnessUnitTest` | OntarioMD Privacy & Audit Log Inspection |
| **OLIS11 — Security, RBAC, WAF, Reporting & Schema Governance** | `_lab` (`r`/`w`) and `_admin.olis` (`r`/`w`) enforcement, `MutatorActionGetRejectionContractUnitTest`, hardened XML/XXE rejection, constant-time secret comparison, ModSecurity CRS exclusions (`1304–1310`, `1188`, `1099`), `carlos_report` & QBE exclusion of all `olis_*` tables, CDS export catalogue registration, Flyway & schema-contract parity | All 15 `*2Action` classes, `OlisWebReplies`, `REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf`, `V1.0.59.89__olis_integration_and_audit.sql`, `schema-contract/on.json`, `source-catalogue.json`, `QueryByExampleSqlValidator` | All `/olis/*` & `/admin/olis/*` routes | `MutatorActionGetRejectionContractUnitTest`, `ClinicalProseWafExclusionRegressionTest`, `waf-exclusion-routes.test.js`, `check-clinical-policy.py`, `CdsExportSourceCatalogueUnitTest`, `QueryByExampleSqlValidator*UnitTest` | CARLOS Security Gate & Packaged ModSecurity Verification |
| **OLIS12 — Multi-Locale UI & Accessibility Parity** | Scriptlet-free JSPs, `<carlos:encode>` null-safe encoding, Ontario-gated Administration sidebar (`leftNav.jspf`), Lab Inbox toolbar (`oscarMDS/Index.jsp`), Encounter Lab menu (`EctDisplayLabAction22Action`), 100% 5-locale i18n parity (`en`, `es`, `fr`, `pl`, `pt_BR`) | `WEB-INF/jsp/olis/**`, `WEB-INF/jsp/admin/olis/**`, `leftNav.jspf`, `oscarMDS/Index.jsp`, `EctDisplayLabAction22Action`, `oscarResources_*.properties` | `olis/*`, `admin/olis/*` | `compile -Pjspc`, `check-jsp-directives.py`, `check-encoder-null-safety.sh`, `JspOutputEncodingPolicyUnitTest`, `check-i18n-properties.sh` | CARLOS MVC & Localization CI Gate |

---

## 2. Synthetic Stage 4 Conformance Fixtures (`src/test/resources/olis/conformance/`)

The `RSP^K11` and SOAP fixtures are synthetic and do not follow the reply format that Ontario Health publishes (`ERP^Z99` in `SignedResponse`/`SignedData`). They exercise the closed HL7 connection only.

| Fixture File | Protocol / Format | Conformance Scenario Covered |
|---|---|---|
| `fhir-chemistry-final.json` | FHIR R4 `Bundle` | Final chemistry/electrolytes report, abnormal (`H`) + critical (`HH`), French/CJK Unicode `NTE` note |
| `fhir-microbiology-tree.json` | FHIR R4 `Bundle` | Microbiology parent organism + child antimicrobial susceptibility (`hasMember`) tree |
| `fhir-paginated-page1.json` / `fhir-paginated-page2.json` | FHIR R4 `Bundle` | Multi-page pagination (`link[rel=next]`) + Preliminary → Amended version chain |
| `fhir-version-chain-cancelled.json` | FHIR R4 `Bundle` | Cancelled Placer Group version chain reopening in inbox |
| `fhir-consent-block-320.json` | FHIR R4 `Bundle` | Test-request consent block (`320` + `ca-on-olis-ext-test-request-level-block=true`) |
| `fhir-consent-block-920.json` | FHIR R4 `Bundle` | Patient-level consent block (`920` `OperationOutcome`) |
| `hl7-rsp-k11-dsc.hl7` | HL7 v2.5.1 `RSP^K11` | Z-segments (`ZPD`, `ZPR`, `ZBR`, `ZRP`, `ZBX`) + `DSC` continuation pointer |
| `hl7-oru-r01-amended.hl7` | HL7 v2.5.1 `ORU^R01` | Amended report update linked to same Placer Group Number |
| `hl7-oru-r01-cancelled.hl7` | HL7 v2.5.1 `ORU^R01` | Cancelled report update linked to same Placer Group Number |
| `hl7-consent-block-320.hl7` | HL7 v2.5.1 `RSP^K11` | Test-request consent block (`ERR` `320` + `ZBX` blocked indicator) |
| `hl7-consent-block-920.hl7` | HL7 v2.5.1 `RSP^K11` | Patient-level consent block (`ERR` `920`) |
| `oscar19-historical-olis.hl7` | HL7 v2.5.1 `OLIS_HL7` | Historical OSCAR 19 `OLIS_HL7` wire record compatibility + `olis_status` |
| `negative-xxe-soap.xml` | SOAP 1.1 XML | XXE `<!DOCTYPE>` entity injection rejection verification |
| `negative-soap-fault.xml` | SOAP 1.1 XML | SOAP Fault resilience & non-PHI diagnostic handling |
