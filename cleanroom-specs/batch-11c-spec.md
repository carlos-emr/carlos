# Clean-Room Functional Specification: Track 2 Batch 11c — eReferral RESTful FHIR R4 API (`POST _search`), Retry/Dead-Letter & Admin UI, Schema Governance, Conformance Validation & Traceability Matrix

- **Program:** CARLOS EMR Clean-Room v2 (Track 2 — OntarioMD / Ontario Health Conformance on `release/2026.08`)
- **Batch ID:** `batch-11c`
- **Target Packages:** `io.github.carlos_emr.carlos.integration.ereferral` (`fhir`, `retry`, `schedule`, `web`), `io.github.carlos_emr.carlos.integration.smart` (`web`), JSP/JS views under `src/main/webapp/WEB-INF/jsp/integration/{smart,ereferral}/` and `src/main/webapp/js/integration/`, plus schema governance and traceability matrix under `docs/security/cleanroom/track2-ereferral/`
- **Authoritative External Standards:**
  - HL7 *FHIR R4 RESTful API* (`GET [base]/[type]`, `GET [base]/[type]/[id]`, mandatory **`POST [base]/[type]/_search`** with `application/x-www-form-urlencoded` so sensitive query parameters like HIN and DOB stay out of URLs/logs)
  - Ontario Health *Ontario eReferral – eConsult HL7 FHIR Implementation Guide* (`ca-on-ereferral-r4-iguide v1.0.0 TU`) + *Ontario eForms SDC IG v1.2.0 STU* + *SMART App Launch v2.0*
  - CARLOS EMR Schema Governance, CDS Export Source Catalogue, Reporting Role Grants, Query-By-Example Denylist, Mutator Action GET-Rejection Contract, and Packaged `.deb` Nginx/ModSecurity Verification
- **License Header Requirement:** Every newly created Track 2 file MUST carry `SPDX-License-Identifier: AGPL-3.0-or-later`. Every pre-existing modified host file MUST preserve its `GPL-3.0-or-later` header verbatim.

---

## 1. Scope & Purpose

This final Track 2 batch delivers:
1. The **SMART-protected FHIR R4 RESTful Read & Search API** (including mandatory `POST [base]/[type]/_search` over `application/x-www-form-urlencoded`).
2. **Bounded Exponential-Backoff Retry, Dead-Letter Queue & Clinical Admin Failure Alerting** for outbound `$process-message` deliveries.
3. **Clinician eReferral/eConsult Workqueue UI & SMART/eReferral Admin Configuration UI** (strictly following `View*`/`Search*`/`Resume*` GET naming and POST-only mutators).
4. **`test`-scoped HAPI FHIR R4 `StructureDefinition` conformance validation** against clean synthetic `FAKE-*` fixtures (ZERO copyrighted Ontario Health/OntarioMD vendor `.tgz` or PDF files committed to git).
5. **All 7 CARLOS Schema & Security Governance Updates**, **OSCAR 19 Historical Consultation & Ocean Toolbar Regression Tests**, and the complete **Track 2 Subsystem 3 Traceability Matrix**.

---

## 2. External Contracts

### 2.1 SMART-Protected FHIR R4 RESTful Read & Search Endpoints (`/fhir/r4/*`)
Exposed behind Batch 11a's Tier 1 `fhirSmartProtocol` bearer validation + SMART v2/v1 scope enforcement + patient-chart RBAC (`#3903`):
- **Supported Resource Types:** `Patient`, `ServiceRequest`, `Task`, `Appointment`, `Communication`, `Questionnaire`, `QuestionnaireResponse`, `DocumentReference`, `HealthcareService`, `Practitioner`, `PractitionerRole`, `Organization`, `Location`.
- **Mandatory Interactions:**
  - `GET /fhir/r4/{ResourceType}/{id}` (returns resource or 404/403 `OperationOutcome`; enforces launch `patient` scope isolation so a patient-scoped token for patient A NEVER reads patient B!).
  - `GET /fhir/r4/{ResourceType}?...` AND mandatory **`POST /fhir/r4/{ResourceType}/_search`** (`Content-Type: application/x-www-form-urlencoded`, returning FHIR R4 `Bundle` with `type = searchset`, bounded `_count`, pagination `self`/`next` links, and zero PHI in logs).
  - Supported search parameters: `Patient` (`identifier` with Ontario HIN system `https://fhir.infoway-inforoute.ca/NamingSystem/ca-on-patient-hcn`, `birthdate`, `family`, `given`), `ServiceRequest` (`patient`, `status`, `identifier`, `authored`), `Task` (`focus`, `patient`, `status`, `code`), `Appointment` (`patient`, `date`, `status`), `Communication` (`patient`, `based-on`, `sent`), `QuestionnaireResponse` (`patient`, `questionnaire`, `status`), `DocumentReference` (`patient`, `type`, `date`).
- **Scope Enforcement Matrix:**
  - `patient/ServiceRequest.rs` or `patient/ServiceRequest.read` -> ONLY `ServiceRequest` rows belonging to the token's authorized `patient` (`demographicNo`).
  - `user/ServiceRequest.cruds` -> `ServiceRequest` rows authorized by the clinician's CARLOS `_con r` / `_demographic r` privileges.
  - Revoked referrals (`revoked = true`) return 410 Gone or redacted status-only `OperationOutcome` with ZERO PHI.

### 2.2 Bounded Retry, Dead-Letter Queue & Admin Failure Alerts
- Outbound `$process-message` delivery failures (5xx, network timeout, transient gateway error) enqueue/update `ereferral_message_log` with bounded exponential backoff (`retry_count <= maxRetries`, default 5) processed by an Ontario-only, CDS-maintenance-aware, distributed-lease-safe retry worker (ZERO DB queries outside `billregion=ON` or when `direct_messaging_enabled = 0`).
- Non-retryable 4xx rejections or deliveries exceeding `maxRetries` transition atomically to `dead_lettered = true` and emit a non-PHI clinical admin alert (`ereferral_audit_log` + admin workqueue visibility) with safe manual re-queue action (POST-only, `_admin.ereferral w`).

### 2.3 Clinician Workqueue & Admin UI (`struts-integration.xml`)
Follow CARLOS MVC conventions (`HttpMethodGuardFilter` mutator-prefix rules: GET actions MUST start with `View*`/`Search*`/`Resume*`; ALL mutators MUST be POST-only with CSRF token + RBAC checks):
- **Clinician Routes (`_con r` / `_con w`):**
  - `GET /ereferral/viewWorkqueue` (`ViewEReferralWorkqueue2Action`): displays outbound/inbound eReferrals & eConsults, `Task` status badges, appointments, communications, and revoked tombstones.
  - `GET /ereferral/viewDetail` (`ViewEReferralDetail2Action`): displays full referral details, SDC `QuestionnaireResponse`, communication thread, and link to `PrintEReferralPacket2Action` (`application/pdf` with `// nosemgrep` on binary write).
  - `GET /econsult/resume` (`ResumeEConsultLaunch2Action`): completes OTNhub Contextual Launch after ONE ID step-up (`OneIdReturnDestination.ECONSULT_RESUME`).
  - `POST /ereferral/sendMessage`, `POST /ereferral/revokeRequest`, `POST /ereferral/reconcileCorrection`, `POST /ereferral/convertToReferral` (all POST-only, `_con w`, registered in `MutatorActionGetRejectionContractUnitTest`).
- **Admin Routes (`_admin.ereferral r`/`w`, `_admin.smart r`/`w`):**
  - `GET /admin/ereferral/viewSettings` (`ViewEReferralSettings2Action`), `POST /admin/ereferral/saveSettings` (`SaveEReferralSettings2Action`), `POST /admin/ereferral/requeueMessage` (`RequeueEReferralMessage2Action`).
  - `GET /admin/smart/viewClients` (`ViewSmartClients2Action`), `POST /admin/smart/saveClient` (`SaveSmartClient2Action`), `POST /admin/smart/rotateKey` (`RotateSmartSigningKey2Action`), `POST /admin/smart/revokeGrants` (`RevokeSmartGrants2Action`).
- **i18n Parity:** Add every new UI message key across ALL 5 resource bundles (`oscarResources_{en,es,fr,pl,pt_BR}.properties`) with exact key parity.
- **JSP Security:** Every JSP output uses `<carlos:encode .../>` or `${carlos:forHtmlAttribute(...)}` (NEVER `<e:forXxx>` or raw EL `${...}`), zero inline `<script>` handlers, `cspNonce` / external JS under `src/main/webapp/js/integration/`.

### 2.4 All 7 CARLOS Schema & Governance Contracts
Update all governance registries atomically for every new table introduced in `on/V1.0.59.90__smart_ereferral_econsult_foundation.sql`:
1. `scripts/flyway-merge-order.txt` (register `on/V1.0.59.90__smart_ereferral_econsult_foundation.sql`).
2. `database/mysql/schema-contract/on.json` (add exact table definitions matching `V1.0.59.90`).
3. `database/mysql/schema-contract/o19-pre-copy-transitions.json` (update `on` `to_contract_sha256` to match new `on.json` SHA-256).
4. `src/main/resources/cds-export/source-catalogue.json` (classify every new table as `"OPERATIONAL"`, update `CdsExportSourceCatalogueUnitTest.java` total & ON profile counts — currently `557` total, `on=504`, `bc=505`!).
5. `src/main/resources/cds-export/source-schema/clinical_source_catalogue.json` (refresh contract hashes via `python3 scripts/verify-cds-export-source-catalogue.py --refresh-contract-hashes`).
6. `src/main/resources/db/reporting/carlos_report_grants.sql` (mark every new `fhir_smart_*` and `ereferral_*` table `'restricted'`).
7. `QueryByExampleSqlValidator.java` + `QueryByExampleSqlValidatorUnitTest.java` (add every new table lowercase to `DENIED_TABLES` and `EXPECTED_SECURITY_SENSITIVE_TABLES`).

### 2.5 Conformance Validation & Traceability Matrix
- **`test`-scoped HAPI FHIR R4 Validation:** Add a unit test suite using `FhirValidator` + `SchemaBaseValidator(r4)` + `DefaultProfileValidationSupport(r4)` (or `ValidationSupportChain(ValidationSupportChain.CacheConfiguration.disabled(), ...)` when using `FhirInstanceValidator` with `PrePopulatedValidationSupport`, avoiding `hapi-fhir-caching-caffeine`) from locked `test`-scoped `hapi-fhir-validation` & `hapi-fhir-validation-resources-r4` validating synthetic `FAKE-*` `CapabilityStatement`, `ServiceRequest`, `Task`, `Appointment`, `Communication`, `Questionnaire`, `QuestionnaireResponse`, `MessageHeader`, and all 4 `$process-message` `Bundle` families — ZERO copyrighted Ontario Health vendor artifacts committed!
- **OSCAR 19 Historical Regression:** Verify existing `consultationRequests`, `consultationRequestExt`, `professionalSpecialists`, `erefer_attachment*`, `OceanSetting`, `OceanService`, and `chartspace-ocean.js` continue working without regression.
- **Traceability Matrix:** Deliver `docs/security/cleanroom/track2-ereferral/ereferral-econsult-smart-traceability-matrix.md` mapping every SMART v2.0, OntarioMD Contextual Launch v1.1 / eConsult v2.3, Ontario eReferral IG v1.0.0 TU, and Ontario eForms SDC v1.2.0 requirement to clean-room classes, routes, tests, and verification gates.

---

## 3. Behavioral Requirements

1. **Zero `CleanRoomPendingAction` Residuals:** By the end of Batch 11c, ZERO `CleanRoomPending*` classes or XML references remain anywhere in the repository.
2. **Clean-Room v2 Sealing Discipline:**
   - Write FLAT Rekor/TSA seals directly under `docs/security/cleanroom/track2-ereferral/seals/` (`batch-11a`, `batch-11b`, `batch-11c` preflight & postflight).
   - **CRITICAL:** Never include Phase C excluded host/shared files (`MutatorActionGetRejectionContractUnitTest.java`, `applicationContext.xml`, `spring_jpa.xml`, `struts-*.xml`, `web.xml`, `pom.xml`, `oscarResources_*.properties`, `debian/**`, `scripts/**`, `database/mysql/schema-contract/**`, `src/main/resources/cds-export/**`, `src/main/resources/db/reporting/**`, or `docs/**` outside `docs/security/cleanroom/track2-ereferral/`) inside Role B postflight `subject.sha256` manifests — list strictly the brand-new Track 2 files owned by each batch!
3. **Full Offline Verification:** Before finalizing `T_1(batch-11c)`, pass `mvn -B -ntp -o test-compile`, Checkstyle, `jspc`, `check-jsp-directives.py`, `check-encoder-null-safety.sh`, `Batch11{a,b,c}CharacterizationTest`, all new SMART/eReferral/eConsult unit tests, `CdsExportSourceCatalogueUnitTest`, `QueryByExampleSqlValidatorUnitTest`, `MutatorActionGetRejectionContractUnitTest`, `ClinicalProseWafExclusionRegressionTest`, `scripts/waf-exclusion-routes.test.js`, `scripts/nginx-rate-limit.test.js`, `scripts/chart-script-integrity.test.js`, and all 4 `debian/assets/tests/test_nginx_*.py`.

---

## 4. Security & Privacy

- All RESTful FHIR endpoints reject unauthenticated requests, expired/revoked tokens, insufficient SMART scopes, and cross-patient access attempts with fail-closed 401/403 `OperationOutcome` (zero PHI).
- All admin/clinician POST routes enforce `SecurityInfoManager.hasPrivilege(...)`, POST-only HTTP method restriction, and CSRF validation.
- All encrypted credentials use `#7122` envelope encryption; zero secrets, local paths, personal names, or real PHI anywhere in code, tests, fixtures, or docs.

---

## 5. Acceptance Criteria

1. `GET` & `POST [base]/[type]/_search` endpoints return valid FHIR R4 searchset `Bundle`s with strict SMART v2/v1 scope & patient-chart isolation; revoked referrals never leak PHI.
2. Retry & dead-letter worker handles transient failures with exponential backoff, dead-letters after ceiling, emits non-PHI admin alerts, and executes zero DB queries outside `billregion=ON`.
3. All clinician/admin UI pages compile under `jspc` with 0 encoder/directive violations and 100% 5-locale i18n key parity.
4. All 7 schema/catalogue/grants/QBE governance tests, all nginx/ModSecurity/WAF/SRI tests, `test`-scoped HAPI FHIR R4 structural validation, OSCAR 19 historical consultation regression tests, and `Batch11cCharacterizationTest` pass with 0 failures.
