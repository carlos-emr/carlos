# Clean-Room Functional Specification: Track 2 Batch 10a — OntarioMD OLIS Dual-Transport Gateway (FHIR R4 + HL7 v2.5.1 SOAP/WS-Security), Consent/PCOI/CMS Integration, Encrypted Vault, Nomenclature Loader & Schema Foundation

- **Program:** CARLOS EMR Clean-Room v2 (Track 2 — OntarioMD / Ontario Health Conformance on `release/2026.08`)
- **Batch ID:** `batch-10a`
- **Target Packages:** `io.github.carlos_emr.carlos.integration.olis` (sub-packages `model`, `dao`, `config`, `crypto`, `fhir`, `hl7`, `soap`, `consent`, `nomenclature`, `service`, `schedule`) and shared PCOI helper seam (`io.github.carlos_emr.carlos.integration.pcoi` or non-breaking shared contract with `integration.dhdr`)
- **Authoritative External Standards:**
  - OntarioMD *EMR Specification — Ontario Laboratories Information System (OLIS) [ON] v4.4 Final* (`PCON-2024-02`, published 2026-08-31)
  - Ontario Health *OLIS HL7 FHIR Implementation Guide — Provider Query* (`v2.0.2 Final` / portal `v2.0.1 Final`, FHIR R4.0.1, DHIEX `O. Reg. 329/04` s.28, `_profile=http://ehealthontario.ca/StructureDefinition/ca-on-lab-profile-DiagnosticReport`)
  - Ontario Health *OLIS Interface Specification* (`Version R01.32`, HL7 v2.5.1, SOAP 1.1 + WS-Security X.509 + mTLS)
  - Ontario Health *Ontario Lab Data and Your EMR* Provider Guide (consent directives, `320`/`920` blocks, temporary clinician override & sensitive-record marking)
  - Ontario Personal Health Information Protection Act (PHIPA) structured clinical access auditing and PHI-free application logging
- **License Header Requirement:** Every newly created Track 2 Java, SQL, XML, JSP, JS, CSS, and Markdown file MUST carry `SPDX-License-Identifier: AGPL-3.0-or-later` with the standard CARLOS EMR Project GNU Affero General Public License v3 or later header. Any pre-existing file modified for wiring or governance MUST preserve its existing copyright and license header (`GPL-3.0-or-later` on `release/2026.08`) verbatim.

---

## 1. Scope & Purpose

This specification defines a greenfield, clean-room implementation of Ontario Laboratories Information System (OLIS) connectivity, transport security, consent-block orchestration, scheduled clinic/provider polling, live nomenclature loading, structured PHIPA auditing, and database schema governance for CARLOS EMR.

Track 2 prerequisites already present on `release/2026.08` provide:
- `OneAccessGatewayClient` / `OneAccessGatewayRequest` / `OneAccessGatewayResponse` / `OneAccessGatewayConfig` (`io.github.carlos_emr.carlos.integration.oneid.gateway.*`)
- `OneIdReturnDestination.OLIS_RESUME` (`/olis/resume`) and `OneIdLaunchContextResolver`
- `ContextManagementService` (`io.github.carlos_emr.carlos.integration.cms.service.*`)
- PCOI viewlet/consent framing and parsing services (`DhdrFramePolicyResolver`, `PcoiViewletLaunchResolver`, `PcoiViewletMessageParser`, `DhdrConsentCodes` under `integration.dhdr`)
- Maven dependencies already locked in `pom.xml`: Apache CXF `4.1.9` (`cxf-rt-frontend-jaxws`, `cxf-rt-transports-http`, `cxf-rt-ws-security`, `wss4j-ws-security-dom`, `xmlsec`, `jakarta.xml.soap-api`), HAPI FHIR R4 `8.12.1` (`hapi-fhir-structures-r4`, test-scoped `hapi-fhir-validation` + `hapi-fhir-validation-resources-r4`), HAPI HL7 v2.5.1 `2.6.0` (`hapi-structures-v251`), and `FhirJsonCompatibility.encode(FhirContext, IBaseResource)`.

Batch 10a delivers the dual-transport `OlisQueryGateway`, HL7 v2.5.1 `R01.32` SOAP 1.1 / WS-Security (X.509) / mTLS client, FHIR R4 `DiagnosticReport` gateway client, PCOI/CMS consent-override coordinator, encrypted credential vault, distributed-lease polling orchestrator, Ontario Health nomenclature loader, and Ontario-only Flyway migration + governance artifacts.

### Out of Scope for Batch 10a
- Parsing FHIR R4 Bundles and HL7 v2.5.1 responses into `OlisNormalizedReport` / `OLIS_HL7` inbox records and registering `OLIS_HL7` in `message_config.xml` (covered in Batch 10b).
- Patient OLIS Search UI, Polling Admin UI, `OlisLabPdfComposer`, ModSecurity exclusions, and full Stage 4 conformance suite (covered in Batch 10c).

---

## 2. External Contracts

### 2.1 Dual-Transport `OlisQueryGateway`
Expose a unified gateway facade (`OlisQueryGateway`) routing requests across two distinct provincial transports:

#### Transport A — OLIS FHIR R4 Patient Query (`v2.0.2` / `2.0.1`) via `OneAccessGatewayClient`
1. **Gateway Integration:** Dispatch clinician-initiated patient queries exclusively through `OneAccessGatewayClient.execute(HttpServletRequest, OneAccessGatewayRequest)` using:
   - `serviceCode = "OLIS"`
   - `httpMethod = "GET"`
   - `endpointPath = "/DiagnosticReport"` (or configured base path relative to the subscribed ONE Access Gateway product endpoint)
   - `acceptHeader = "application/fhir+json; fhirVersion=4.0"`
   - `requiredClinicalPrivilege("_lab", "r")`
   - `demographicNo` set to the chart demographic ID
   - `retainErrorBody(true)` (to inspect FHIR `OperationOutcome` diagnostics without logging raw PHI)
   - `maxResponseBytesOverride(OneAccessGatewayConfig.HARD_MAX_RESPONSE_BYTES)` (4 MiB hard cap)
   - OAuth2 scope contract: `user/Observation.read` (validated in gateway/token readiness checks).
2. **Query Parameters & Validation (Fail-Closed):**
   - `_profile`: always pinned to `http://ehealthontario.ca/StructureDefinition/ca-on-lab-profile-DiagnosticReport`.
   - **Mandatory parameters:**
     - `patient.identifier`: `<system>|<value>` where Ontario HIN uses system `https://fhir.infoway-inforoute.ca/NamingSystem/ca-on-patient-hcn` and a 10-digit Ontario Health Number (or validated local assigning-authority MRN system URI + non-empty value).
     - `patient.birthdate`: ISO-8601 `YYYY-MM-DD`.
     - Start date using **either** `issued=ge<ISO-date-or-datetime>` **or** `specimen.collected=ge<ISO-date-or-datetime>` (never mixing the two in start/end pairs).
   - **Optional parameters:**
     - End date (`le<ISO-date-or-datetime>`) using the **exact same** parameter (`issued` or `specimen.collected`) as start date; when omitted, defaults to current instant. Reject end date earlier than start date.
     - `patient.gender` (`male` | `female` | `other` | `unknown`).
     - `identifier` (DiagnosticReport Identifier / Placer Group Number).
     - Test Result / Observation codes (`code` or configured OLIS FHIR result-code parameter): **hard cap of at most 200 codes per query** (fail closed with `IllegalArgumentException` / `OlisValidationException` if exceeded).
     - Test Request codes (`based-on:ServiceRequest.code` or configured OLIS FHIR request-code parameter): **hard cap of at most 100 codes per query** (fail closed if exceeded).
     - Observation/Report status (`registered`, `preliminary`, `final`, `amended`, `corrected`, `cancelled`).
     - Abnormal interpretation filter (`AB` for abnormal including critical, `CR` for critically abnormal only).
     - `_count` (positive integer page size, bounded).
3. **Pagination & 4 MiB Response-Size Windowing:**
   - Follow `Bundle.link` entries with `relation = "next"` using same-origin validation against the gateway origin, bounded by a configurable max-pages cap (default `20`) and cumulative record cap.
   - If the gateway returns `REASON_RESPONSE_TOO_LARGE` (4 MiB hard ceiling) for a multi-day date span, automatically bisect/window the `[startDate, endDate]` interval into smaller bounded sub-windows (capped recursion depth, e.g. down to 1-day minimum window) and merge/deduplicate returned `DiagnosticReport` entries cleanly while preserving any `OperationOutcome` warnings.
4. **FHIR Consent Block Detection (`320` / `920`) & Shared PCOI / CMS Orchestration:**
   - Detect FHIR `OperationOutcome` warnings containing OLIS consent warning codes **`320`** (Test Request Level Block) and **`920`** (Patient Level Block), as well as `ServiceRequest` test-request-level block extension boolean `true`.
   - Surface the canonical Ontario Health clinician notice text for `320` (*"Warning: Some or all of the requested laboratory information was not returned due to a patient consent directive. If appropriate, the query may be resubmitted with an override."*) and `920` (*"Warning: At the time the query was submitted to OLIS, a patient-level block consent directive was in effect."*).
   - Integrate with existing `ContextManagementService` (`integration/cms`) for CMS `establishUserContext` / `ensureHubTopic` / `patientOpen` / `consentTargetChange` / `patientClose` and extract/share a non-breaking PCOI seam (`PcoiFramePolicyResolver`, `PcoiConsentCodes`, `PcoiViewletSettings`) so both `integration.dhdr` (preserving 100% of existing DHDR unit/integration tests unchanged!) and `integration.olis` reuse the exact same CSP `frame-src` allowlist, viewlet launch resolver, and postMessage parser.

#### Transport B — OLIS HL7 v2.5.1 (`R01.32`) over SOAP 1.1 + WS-Security (X.509) + mTLS via Apache CXF 4.1.9
1. **Forbidden Stacks:** NEVER use `org.apache.axis2.*`, `com.sun.xml.*`, or raw `java.net.http.HttpClient`. Implement SOAP 1.1 + WS-Security + mTLS strictly with **Apache CXF `4.1.9`** (`cxf-rt-frontend-jaxws`, `cxf-rt-transports-http`, `cxf-rt-ws-security`, `wss4j-ws-security-dom`, `jakarta.xml.soap`, `TLSClientParameters`).
2. **SOAP 1.1 & WS-Security Wire Contract:**
   - Document/literal SOAP 1.1 request to the configured OLIS HIAL HTTPS endpoint (`soapAction = "http://www.ssha.ca/2005/HIAL/OLIS/OLISRequest"`, namespace `http://www.ssha.ca/2005/HIAL`) carrying `HIALRequest` metadata (`ClientTransactionID`, `SubmitterID`, `SubmitterFullName`, `SubmitterRole`, `SubmitterOrganization`) and the HL7 v2.5.1 ER7 query payload.
   - Sign outbound SOAP messages with WS-Security X.509 (`Signature` + `Timestamp`) using WSS4J / CXF `WSS4JOutInterceptor` with keys loaded strictly in memory from the encrypted OLIS credential vault; enforce TLS 1.2+ with mutual TLS client certificate authentication and pinned CA truststore (`disableCNCheck = false`).
   - Validate endpoint URL fail-closed: require `https://` scheme (reject `http://`, `file://`, loopback/private/link-local addresses unless explicitly running inside an injected mock transport test double).
   - Parse inbound `HIALResponse` / SOAP Fault using hardened JAXP (`disallow-doctype-decl=true`, external general/parameter entities disabled, XInclude disabled, bounded response payload cap default 10 MiB / hard cap 25 MiB).
3. **HL7 v2.5.1 `R01.32` Query Profile Builder (`OlisHl7QueryBuilder`):**
   Build standards-compliant HL7 v2.5.1 ER7 `QBP^Q11` / `QBP^Zxx` messages using `ca.uhn.hapi:hapi-structures-v251:2.6.0` for all 8 OLIS query profiles:
   - **`Z01`** — Patient Lab Results Query (HIN/MRN, DOB, sex, date range, optional request/result code filters, optional inline consent override).
   - **`Z02`** — Patient Lab Results by Placer Group Number (`ORC-4` / report ID + patient identity, optional inline consent override).
   - **`Z04`** — Practitioner Scheduled/Manual Polling Query (requesting/ordering practitioner license & license type e.g. `MDL`/`NPL`, last poll timestamp / continuation pointer `DSC`).
   - **`Z05`** — Destination Laboratory Query (laboratory license + time window).
   - **`Z06`** — Facility / Clinic Scheduled Polling Query (facility HIC / license identifier + last poll timestamp / continuation pointer `DSC`).
   - **`Z07`** — Specimen / Test Request Query (specimen/collection center + time window).
   - **`Z08`** — Special / Public Health Query.
   - **`Z50`** — Patient Identity / Demographics Lookup Query.
   - Enforce HL7 escaping of field/component/repetition/escape/subcomponent delimiters (`|`, `^`, `~`, `\`, `&`) on every dynamic input so HL7 segment injection is impossible.
   - Support **HL7-native inline consent override** on `Z01`/`Z02` queries (`QPD` consent-override assertion + overriding practitioner license + consent block indicator), recording every override in `olis_consent_override_log`.

### 2.2 Encrypted Credential Vault (`OlisCredentialVaultService`, `#7122`)
1. Enforce `_admin.olis` (`w` for saves, `r` for status reads) via `SecurityInfoManager.hasPrivilege(...)`.
2. Encrypt mTLS client keystore (Base64 PKCS#12/JKS), mTLS keystore password, WS-Security signing key/keystore password, and optional custom client secret at rest using `EncryptionUtils` (authenticated encryption). Never persist plaintext secrets, never return secret values in status DTOs (expose boolean `configured` flags and certificate subject/expiry metadata only), and never log key bytes or passphrases.
3. Validate configuration fail-closed before enabling (`enabled = true`):
   - If FHIR R4 mode is enabled, require valid `serviceCode` (`OLIS`), valid FHIR endpoint path, and active ONE ID profile availability check.
   - If HL7 SOAP mode is enabled, require valid `https://` endpoint URL, valid in-memory loadable mTLS keystore & WS-Security signing certificate, and valid truststore PEM/JKS.

### 2.3 Distributed-Lease Scheduled Polling Orchestrator (`OlisPollingOrchestrator`)
1. Guarded by `OlisFeatureAvailability` (`billregion=ON`, zero DB queries outside Ontario).
2. Uses `olis_poll_lock` (`lock_name = 'OLIS_HL7_POLL'`) with atomic `tryAcquireLease`, **per-provider/per-facility `renewLease`** (halting remaining targets cleanly as `PARTIAL` if lease ownership is lost mid-batch!), and `releaseLease` in `finally`.
3. Iterates enabled provider (`Z04`) and clinic/facility (`Z06`) rows in `olis_provider_poll_state`, follows HL7 `DSC` continuation pointers bounded by a max-pages cap, advances `last_poll_timestamp` strictly **after** transaction commit of ingested results, records each run in `olis_poll_run`, increments `consecutive_failure_count` on failure, and emits `olis_alert_event` (`POLL_OUTAGE`, `AUTH_FAILURE`, `TLS_OR_SIGNATURE_ERROR`) when `consecutive_failure_count >= outage_alert_threshold` (resetting count to `0` on recovery).

### 2.4 Live Ontario Health Nomenclature Loader (`OlisNomenclatureLoaderService`)
1. **Zero Copyrighted Vendor Files Committed to Git:** Do NOT commit Ontario Health's full OLIS nomenclature tables into git. Provide `OlisNomenclatureLoaderService` to import operator-uploaded Ontario Health Test Request (`TR*`) and Test Result (`LOINC`) TSV/CSV nomenclature files at runtime.
2. Enforce `_admin.olis w`, strict maximum upload size (10 MiB), UTF-8 decoding, line/column bounds validation, spreadsheet formula-injection neutralization on display exports, SHA-256 content digest + version metadata recording, and idempotent batch upsert into `olis_request_nomenclature` and `olis_result_nomenclature`.
3. Provide fast lookup methods (`findRequestNameByCode`, `findResultNameByCode`, `searchRequestCodes`, `searchResultCodes`, `isValidRequestCode`, `isValidResultCode`) used by query validation and Batch 10b display normalization.

### 2.5 Database Schema (`on/V1.0.59.89__olis_integration_and_audit.sql`) & Full Governance Updates
Create a new Ontario-only, idempotent Flyway migration **`database/mysql/migration/on/V1.0.59.89__olis_integration_and_audit.sql`** using plain DDL (`CREATE TABLE IF NOT EXISTS`, guarded `INSERT ... SELECT` for `_olis` and `_admin.olis` privileges without dynamic SQL so `o19map_schema.json` seed counts stay unchanged) with `lastUpdateUser` and UTC `lastUpdateDate` on every table:
1. **`olis_config`** (singleton `id = 1`, `enabled = 0` by default): `enabled`, `fhir_enabled`, `hl7_soap_enabled`, `fhir_service_code` (default `'OLIS'`), `fhir_endpoint_path` (default `'/DiagnosticReport'`), `soap_endpoint_url`, `sending_application`, `sending_facility`, `hic_id`, `hic_name`, `poll_interval_minutes` (default `30`), `connect_timeout_seconds` (default `10`), `read_timeout_seconds` (default `45`), `max_response_bytes` (default `4194304`), `outage_alert_threshold` (default `3`), `consecutive_failure_count` (default `0`), `encrypted_mtls_keystore`, `encrypted_mtls_password`, `encrypted_wss_keystore`, `encrypted_wss_password`, `truststore_pem`, `pcoi_toolbar_key`, `fhir_issuer_toolbar_key`, `last_success_at`, `last_failure_at`, `last_failure_category`, `lastUpdateUser`, `lastUpdateDate`.
2. **`olis_provider_poll_state`**: `id` (BIGINT PK), `scope_type` (`PROVIDER_Z04` | `FACILITY_Z06`), `provider_no`, `license_type` (`MDL` | `NPL` | `FAC`), `license_number`, `enabled`, `last_poll_timestamp`, `continuation_pointer`, `last_run_status`, `last_error_category`, `lastUpdateUser`, `lastUpdateDate`.
3. **`olis_poll_lock`**: `lock_name` (VARCHAR(64) PK), `owner_node`, `acquired_at`, `expires_at`, `lastUpdateUser`, `lastUpdateDate`.
4. **`olis_poll_run`**: `id` (BIGINT PK), `trigger_type` (`SCHEDULED` | `MANUAL`), `triggered_by_provider`, `started_at`, `completed_at`, `status` (`RUNNING` | `SUCCESS` | `PARTIAL` | `FAILED` | `SKIPPED_LOCKED` | `DISABLED`), `targets_polled`, `reports_received`, `reports_ingested`, `reports_duplicate`, `targets_failed`, `error_category`, `error_summary` (strictly PHI-free), `lastUpdateUser`, `lastUpdateDate`.
5. **`olis_transaction_log`**: `id` (BIGINT PK), `created_at`, `provider_no`, `demographic_no` (nullable for clinic polls), `transport` (`FHIR_R4` | `HL7_SOAP`), `query_profile` (`FHIR_DIAGNOSTIC_REPORT` | `Z01`..`Z50`), `outcome` (`SUCCESS` | `BLOCKED_320` | `BLOCKED_920` | `UNAUTHORIZED` | `CLIENT_ERROR` | `SERVER_ERROR` | `TIMEOUT` | `TRANSPORT_ERROR`), `http_status`, `x_request_id`, `x_correlation_id`, `x_gtwy_tx_id`, `x_lob_tx_id`, `consent_block_code`, `consent_override_used` (TINYINT(1)), `result_count`, `duration_ms`, `error_category`, `diagnostic_code` (strictly PHI-free), `lastUpdateUser`, `lastUpdateDate`.
6. **`olis_consent_override_log`**: `id` (BIGINT PK), `created_at`, `provider_no`, `demographic_no`, `transport` (`FHIR_R4` | `HL7_SOAP`), `block_type` (`TEST_REQUEST_320` | `PATIENT_920` | `HL7_BLOCKED`), `decision` (`CONTINUE` | `REFUSE` | `CANCEL`), `consent_basis` (`PATIENT_EXPRESS` | `SDM_EXPRESS` | `EMERGENCY`), `reason_text` (VARCHAR(500) — validated clinician justification), `pcoi_outcome_code`, `cms_hub_topic_hash`, `transaction_log_id`, `lastUpdateUser`, `lastUpdateDate`.
7. **`olis_alert_event`**: `id` (BIGINT PK), `created_at`, `alert_type` (`POLL_OUTAGE` | `AUTH_FAILURE` | `TLS_OR_SIGNATURE_ERROR` | `NOMENCLATURE_STALE`), `severity` (`WARNING` | `CRITICAL`), `message` (PHI-free), `acknowledged`, `acknowledged_by`, `acknowledged_at`, `lastUpdateUser`, `lastUpdateDate`.
8. **`olis_request_nomenclature`**: `code` (VARCHAR(32) PK), `name` (VARCHAR(255)), `category` (VARCHAR(128)), `sort_key` (VARCHAR(64)), `active` (TINYINT(1)), `nomenclature_version` (VARCHAR(64)), `lastUpdateUser`, `lastUpdateDate`.
9. **`olis_result_nomenclature`**: `code` (VARCHAR(32) PK), `name` (VARCHAR(255)), `category` (VARCHAR(128)), `units` (VARCHAR(64)), `active` (TINYINT(1)), `nomenclature_version` (VARCHAR(64)), `lastUpdateUser`, `lastUpdateDate`.

**Mandatory Governance Updates in Batch 10a:**
- Append `on/V1.0.59.89__olis_integration_and_audit.sql` to `scripts/flyway-merge-order.txt`.
- Refresh `database/mysql/schema-contract/on.json` and `database/mysql/schema-contract/o19-pre-copy-transitions.json` (`python3 scripts/schema-contract.py --verify-files` MUST pass).
- Register all 9 `olis_*` tables in `src/main/resources/cds-export/source-catalogue.json` (`"OPERATIONAL"` for the 7 operational/audit tables; `"OPERATIONAL"` or `"REFERENCE"` for the 2 nomenclature tables), refresh `src/main/resources/cds-export/source-schema/clinical_source_catalogue.json` (`python3 scripts/verify-cds-export-source-catalogue.py` MUST pass), and update `CdsExportSourceCatalogueUnitTest.java` expected counts (`548 → 557` total, ON `505 → 514`, BC `495`).
- Restrict all 9 `olis_*` tables in `src/main/resources/db/reporting/carlos_report_grants.sql` (`'restricted'`).
- Add all 9 `olis_*` tables to `QueryByExampleSqlValidator.java` `RESTRICTED_TABLES` and update `QueryByExampleSqlValidatorUnitTest.java`.
- Register `io.github.carlos_emr.carlos.integration.olis.model` in `src/main/resources/spring_jpa.xml`.
- Wire `src/main/resources/applicationContextOlis.xml` (`default-lazy-init="true"`, with zero-DB `OlisPollingBootstrap` SmartLifecycle outside `billregion=ON`) and import it in `src/main/resources/applicationContext.xml`.

---

## 3. Behavioral Requirements

1. **Ontario-Only Default-Off Activation:** Outside `billregion=ON` (e.g., `BC`), `OlisFeatureAvailability.isAvailable()` returns `false`, zero `olis_*` SQL queries execute at startup or runtime, and scheduled polling is a zero-DB no-op.
2. **Strict Parameter Caps & Fail-Closed Query Validation:** Reject >200 result codes, >100 request codes, missing HIN/MRN or DOB, invalid date ordering, mixed `issued` vs `specimen.collected` start/end keys, or missing `_lab r` privilege BEFORE dispatching any outbound HTTP or SOAP request.
3. **4 MiB Window Bisection:** When a FHIR R4 query hits `REASON_RESPONSE_TOO_LARGE` over a multi-day span, recursively split the date window cleanly up to a bounded depth and aggregate distinct reports.
4. **Atomic Lease Renewal:** During multi-target `Z04`/`Z06` polling, renew the distributed lease before each target; if `renewLease` returns `false`, halt remaining targets immediately and finalize the run as `PARTIAL`.
5. **Non-Breaking Shared PCOI Seam:** Extracting or reusing PCOI framing/launch/message parsing MUST NOT break any existing `integration.dhdr.*` unit or integration tests.

---

## 4. Security & Privacy

1. **Zero PHI in Application Logs & Operational Tables:** Never log patient names, Ontario HINs, DOBs, raw query strings, raw FHIR Bundles, or raw HL7 ER7 messages at any log level. `olis_transaction_log` and `olis_poll_run` store only correlation IDs, status/outcome codes, counts, and fixed non-PHI error categories.
2. **Structured PHIPA Clinical Access & Consent Override Audits:** Every FHIR R4 and HL7 v2.5.1 query writes an `olis_transaction_log` record in `REQUIRES_NEW` so audit rows survive transaction rollbacks; every consent override writes an `olis_consent_override_log` record with actor, demographic, consent basis, and outcome.
3. **Zero Plaintext Credentials (`#7122`):** All keystores and passwords encrypted at rest via `EncryptionUtils`; secret comparisons use constant-time `MessageDigest.isEqual`.
4. **XXE, SSRF & HL7 Injection Defense:** Every XML/SOAP parser sets `disallow-doctype-decl=true`, disables external general/parameter entities and XInclude; every outbound SOAP endpoint validates HTTPS and blocks forbidden schemes; every HL7 query escapes delimiter characters.
5. **Static Analysis Cleanliness:** Code MUST compile with zero Checkstyle violations, zero SpotBugs / Find Security Bugs warnings, and zero Semgrep SAST alerts.

---

## 5. Acceptance Criteria

1. `OlisQueryGateway` executes FHIR R4 `DiagnosticReport` queries through `OneAccessGatewayClient` (`serviceCode="OLIS"`, `_profile`, mandatory params, ≤200/≤100 caps, pagination, 4 MiB date-window bisection, `320`/`920` consent block detection + CMS/PCOI integration) and HL7 v2.5.1 `R01.32` (`Z01`/`Z02`/`Z04`/`Z05`/`Z06`/`Z07`/`Z08`/`Z50`, inline consent override) over Apache CXF 4.1.9 SOAP 1.1 + WS-Security (X.509) + mTLS with zero Axis2 and zero raw JDK `HttpClient`.
2. `OlisCredentialVaultService`, `OlisPollingOrchestrator` (distributed lease + per-target renewal + outage alerts), and `OlisNomenclatureLoaderService` (runtime TSV/CSV import, zero copyrighted data in git) are implemented and unit-tested.
3. `database/mysql/migration/on/V1.0.59.89__olis_integration_and_audit.sql` and all 7 governance artifacts (`flyway-merge-order.txt`, `schema-contract/on.json`, `o19-pre-copy-transitions.json`, `source-catalogue.json`, `clinical_source_catalogue.json`, `CdsExportSourceCatalogueUnitTest.java`, `carlos_report_grants.sql`, `QueryByExampleSqlValidator*`) pass every verification script and unit test.
4. All `Batch10aCharacterizationTest` tests, existing `Dhdr*` / `OneId*` / `Cms*` tests, and new Batch 10a BDD JUnit 5 tests pass offline (`mvn -B -ntp -o test`).
5. Every newly created file carries `SPDX-License-Identifier: AGPL-3.0-or-later`, and every modified pre-existing file preserves its existing header verbatim.
