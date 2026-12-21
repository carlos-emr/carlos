# Clean-Room Functional Specification: Track 2 Batch 11b — Ontario eReferral–eConsult FHIR Direct Messaging (`$process-message`), SDC eForms, Revocation PHI Erasure & Legacy OTN/Ocean Supersession

- **Program:** CARLOS EMR Clean-Room v2 (Track 2 — OntarioMD / Ontario Health Conformance on `release/2026.08`)
- **Batch ID:** `batch-11b`
- **Target Packages:** `io.github.carlos_emr.carlos.integration.ereferral` (sub-packages `model`, `dao`, `messaging`, `sdc`, `pdf`, `analytics`, `service`, `web`), plus clean-room supersession of the remaining legacy OTN eConsult & Ocean JS files (`ConsultationRequestExtKey`, `OtnEconsult`, `OtnEconsultConverter`, `EConsult2Action`, `EctDisplayEconsult2Action`, and `src/main/webapp/js/custom/ocean/{cme,conreq,global}.js`)
- **Authoritative External Standards:**
  - Ontario Health *Ontario eReferral – eConsult HL7 FHIR Implementation Guide* (`ca-on-ereferral-r4-iguide v1.0.0 TU`, Direct Messaging `$process-message`, all 4 `MessageDefinition` bundle types, all 10 `MessageHeader.eventCoding` events, Central Intake & PCCG routing, Revocation PHI-removal)
  - Ontario Health *Ontario eForms HL7 FHIR Structured Data Capture (SDC) Implementation Guide* (`v1.2.0 STU`, `Questionnaire` / `QuestionnaireResponse`, Population Engine, Extraction Engine, EN/FR translation, safe narrative generation)
  - OntarioMD *EMR eConsult Specification [ON] v2.3 Final* (OTNhub eConsult import, chart display, and FHIR eReferral ↔ eConsult conversion)
  - Ontario Health *eReferral Analytics Repository / Central Waitlist Management (CWM)* optional redacted `eReferral MDS` event contribution
- **License Header Requirement:** Every newly created Track 2 file MUST carry `SPDX-License-Identifier: AGPL-3.0-or-later`. Every pre-existing modified host file MUST preserve its `GPL-3.0-or-later` header verbatim.

---

## 1. Scope & Purpose

This specification defines the clean-room **Ontario eReferral–eConsult FHIR R4 Direct Messaging (`$process-message`) & Lifecycle Engine**, **Ontario eForms SDC v1.2.0** `Questionnaire`/`QuestionnaireResponse` handling, **mandatory Revocation PHI-removal**, **consolidated Referral + Attachment PDF composer**, optional **CWM redacted `eReferral MDS` contributor**, and **clean-room supersession** of the remaining legacy OTN eConsult Java classes and Ocean toolbar JavaScript files (`js/custom/ocean/{cme,conreq,global}.js`) while preserving 100% of existing clean CARLOS Ocean attachment/settings code (`EReferAttachment*`, `OceanEReferralAttachment2Action`, `OceanEReferralAttachmentUtil`, `OceanSetting*`, `OceanService`, `chartspace-ocean.js`) and OSCAR 19 historical consultation data (`consultationRequests`, `consultationRequestExt`, `professionalSpecialists`).

---

## 2. External Contracts

### 2.1 Declared Actor Roles
CARLOS declares and enforces explicit per-message actor roles:
- **POS SMART Server** (FHIR R4 server exposed via Batch 11a SMART v2.0)
- **RMS Source** (initiates referrals/eConsults, sends updates/communications/revocations, receives status `Task`, `Appointment`, `notify-data-correction`, and Central Intake `notify-add-service-record` / `notify-update-service-record` notifications)
- **RMS Target** (receives `add-service-request`, acknowledges with `notify-add-process-request` `Task`, updates `Task`/`Appointment`/`Communication`, handles `revoke-service-request` with verified PHI erasure)
- **Optional Referral Event Contributor** (disabled by default via `ereferral_config.cwm_analytics_enabled`; when enabled, emits strictly redacted `eReferral MDS` analytics events containing ZERO direct patient identifiers — no HIN, name, DOB, address, phone, or clinical free text)

### 2.2 FHIR R4 Direct Messaging (`POST /fhir/r4/$process-message`)
1. **Wire Format:**
   - Accepts and returns `application/fhir+json; fhirVersion=4.0` (parsed and serialized exclusively via HAPI FHIR R4 `8.12.1` + `FhirJsonCompatibility.encode(FhirContext, IBaseResource)`).
   - Authenticated via SMART v2.0 Bearer token (Batch 11a) OR configured mutual-TLS / OAuth2 partner transport; strictly enforces `CdsImportMaintenanceFilter.blocksClinicalAccess(req)` returning 503 `OperationOutcome`.
   - Rejects non-`Bundle` payloads, `Bundle.type != MESSAGE`, missing/non-first `MessageHeader`, oversized payloads (configurable cap, default 10 MiB / hard cap 25 MiB), and unknown/unsupported `MessageHeader.eventCoding.code` with HTTP 400/422 FHIR `OperationOutcome`.
2. **All 4 `MessageDefinition` Bundle Families & All 10 `MessageHeader.eventCoding` Events:**
   Support inbound processing AND outbound generation for every event in `ca-on-ereferral-r4-iguide`:
   - **ServiceRequest Bundle (`MessageDefinition` 1):**
     1. `add-service-request` (RMS Source -> RMS Target): creates/links `ereferral_request` (+ optional `consultationRequests` / `consultationRequestExt` sync), validates `Patient` (Ontario HIN `https://fhir.infoway-inforoute.ca/NamingSystem/ca-on-patient-hcn`), `PractitionerRole`, `Organization`/`Location`, `supportingInfo` (`DocumentReference`, `QuestionnaireResponse`, `Condition`, `AllergyIntolerance`, `MedicationStatement`), returns `notify-add-process-request` `Task` response bundle.
     2. `notify-update-service-request` (RMS Source -> RMS Target): applies authoritative updates from RMS Source to stored `ServiceRequest` and attachments without clobbering RMS Target task history.
     3. `notify-data-correction` (RMS Target -> RMS Source): records target-proposed correction (e.g., HIN version code or demographic fix) for clinician review/reconciliation (does NOT auto-overwrite patient chart without review).
     4. `revoke-service-request` (RMS Source -> RMS Target): executes **mandatory Revocation PHI-removal** (Section 2.3) and returns a `process-request` `Task` with `status = cancelled`.
     5. `notify-add-service-record` (Central Intake / RMS Target -> RMS Source; plus `notify-update-service-record` for routed/chained/split task completion): tracks Central Intake routing, split, or chained target referrals back to the originating `ServiceRequest`.
   - **Task Bundle (`MessageDefinition` 2):**
     6. `notify-add-process-request` (RMS Target -> RMS Source): creates/links tracking `Task` (`code` distinguishes `eReferral` vs `eConsult`) and transitions referral status.
     7. `notify-update-process-request` (RMS Target -> RMS Source): updates `Task.status` (`requested`, `received`, `accepted`, `rejected`, `in-progress`, `on-hold`, `completed`, `cancelled`), `Task.statusReason`, `Task.businessStatus`, and supports **FHIR eReferral ↔ eConsult conversion** (handling the IG `need-to-be-seen` boolean extension when an eConsult specialist recommends conversion to an eReferral).
   - **Appointment Bundle (`MessageDefinition` 3):**
     8. `notify-add-appointment` (RMS Target -> RMS Source): records booked/updated specialist appointment date, location, delivery method, and links to `ereferral_request` (and consultation appointment fields where linked).
   - **Communication Bundle (`MessageDefinition` 4):**
     9. `send-communication-from-requester` (RMS Source -> RMS Target): records bidirectional clarification/messaging with `Communication.sender` (`PractitionerRole`) and optional `payload` attachments.
     10. `send-communication-from-provider` (RMS Target -> RMS Source): records specialist/target messages and alerts the originating clinician.
3. **Idempotency:** Deduplicate inbound messages by `MessageHeader.id` (`ereferral_message_log.message_header_id`); re-deliveries return a safe idempotent acknowledgment without creating duplicate referrals, tasks, communications, or consultation rows.

### 2.3 Mandatory Revocation PHI-Removal (`revoke-service-request`)
When a verified `revoke-service-request` message is received (or a local draft/outbound referral is revoked):
- Atomically erase/null out ALL PHI-bearing fields across `ereferral_request.payload_json`, `ereferral_communication.message_text`, `ereferral_questionnaire_response.response_json`, `ereferral_questionnaire_response.narrative_html`, and any staged revocation-scoped attachment blobs.
- Retain strictly non-PHI tombstone metadata (`fhir_service_request_id`, `status = REVOKED`, `revoked = true`, `revoked_at`, `ereferral_message_log` message ID & correlation ID, `ereferral_audit_log` entry).
- Verify via automated unit/integration tests that zero patient name, HIN, DOB, clinical note, questionnaire answer, or communication text remains anywhere in the persisted entities after revocation!

### 2.4 Ontario eForms SDC v1.2.0 (`Questionnaire` / `QuestionnaireResponse`)
- Parse, validate, populate (from CARLOS patient demographics/problems/medications/allergies via clean DTOs), extract structured observations/notes back into referral summaries, and render deterministic, HTML-escaped EN/FR narratives from `QuestionnaireResponse` items.
- **XSS / Template Injection Hardening:** Narrative generation MUST strictly HTML-escape all respondent values (`SafeEncode.forHtmlContent`) and reject unsafe HTML/script tags (`<script>`, `javascript:`, event handlers) — NEVER execute arbitrary untrusted template code.

### 2.5 Consolidated Referral + Attachment PDF Composer (`OlisLabPdfComposer` / `EForm` Safe Pattern)
- Compose a consolidated referral summary + SDC `QuestionnaireResponse` + linked clinical attachments PDF using **OpenPDF** and CARLOS's CJK-safe **`PdfFonts`** helper.
- Any web download action streaming PDF bytes MUST set `Content-Type: application/pdf`, `X-Content-Type-Options: nosniff`, `Cache-Control: no-store`, and annotate the binary output write with `// nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer` with clear justification.

### 2.6 Partner vs Provincial Transport & Dedicated `$process-message` Nginx / ModSecurity Contract
- Outbound `$process-message` transport uses **Apache HttpClient 5** (`ValidatedHttpEndpoint`, TLS 1.2+, HTTPS-only, fail-closed host/IP validation) supporting BOTH provincial PCCG via `OneAccessGatewayClient` AND direct OAuth2/mTLS partner endpoints (credentials encrypted via `#7122`).
- **Nginx & ModSecurity for `$process-message`:**
  - Add a dedicated nginx location `location ~* "^/carlos(;[^/]*)?/fhir(;[^/]*)?/r4(;[^/]*)?/\$process-message\b"` in `debian/assets/nginx/carlos-emr.conf` placed **BEFORE** any broader `/carlos/fhir/r4` regex location (including `carlos-emr-headers.conf`, `limit_req`/`limit_conn`, `proxy_pass`, `proxy-params.conf`, avoiding `}` inside `modsecurity_rules`, and mirroring the block in `scripts/waf/check-clinical-policy.py` if `SecArgumentsLimit`/`SecPcreMatchLimit`/`SecPcreMatchLimitRecursion` overrides are used).
  - Keep any CRS `921110` exemption strictly `ctl:ruleRemoveTargetById=921110;REQUEST_BODY` on a dedicated `131x`/`132x` rule ID registered in `BODY_SMUGGLING_EXCLUSION_IDS` in `ClinicalProseWafExclusionRegressionTest.java` — NEVER add `$process-message` to form-urlencoded rule `1099`, and NEVER use `attack-xss;ARGS:` below the survey header in `REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf`.

### 2.7 Clean-Room Supersession of Remaining Legacy OTN eConsult & Ocean JS Files
Replace the excised legacy files with brand-new clean-room implementations (preserving exact public ABI, Struts routes, and OSCAR 19 / Ocean toolbar compatibility):
1. **`ConsultationRequestExtKey.java`** (`commn/model/enumerator/`): clean enum preserving `EREFERRAL_DOCTOR("ereferral_doctor")`, `EREFERRAL_REF("ereferral_ref")`, `EREFERRAL_SERVICE("ereferral_service")` (plus any new FHIR eReferral extension keys if additive).
2. **`OtnEconsult.java`** (`webserv/rest/to/model/`) & **`OtnEconsultConverter.java`** (`webserv/rest/conversion/`): clean JAXB `@XmlRootElement` DTO (`Date importDate` preserved for `RestTransferObjectDateShapeContractUnitTest` & `jaxb-moxy-baseline.json`) and clean converter computing SHA-256 deduplication digest (`<otn-import sha256="..."/>`, `doctype = "econsult"`, safe XML encoding, zero XXE).
3. **`EConsult2Action.java`** (`encounter/oscarConsultationRequest/pageUtil/`, mapped to `econsult` in `struts-encounter.xml`): clean-room action enforcing `_con r`, checking contextual launch / ONE ID readiness (redirecting through `OneIdReturnDestination.ECONSULT_RESUME` when ONE ID step-up is needed, or launching configured OTNhub Contextual Launch URL with fail-closed HTTPS validation — zero reliance on retired legacy `"oneid_token"` session attributes!).
4. **`EctDisplayEconsult2Action.java`** (`encounter/pageUtil/`, mapped to `encounter/displayEconsultation` in `struts-encounter.xml`): clean-room encounter sidebar tile enforcing `_con r`, null-safe `SafeEncode` output encoding, listing patient eConsult documents from `ConsultationManager.getEconsultDocuments(...)`.
5. **`src/main/webapp/js/custom/ocean/{cme.js,conreq.js,global.js}`**: clean-room vanilla ES6 scripts implementing the external Ocean toolbar bootstrap (`ocean-host` HTTPS validation, DOM-safe script loading without `innerHTML`/`eval`, `/encounter/eRefer` attachment bridge, consultation request button hookup) while preserving 100% compatibility with `newEncounterLayout.jsp`, `chartSpace.jsp`, `ConsultationFormRequest.jsp`, `OceanEReferralAttachment2Action`, and `chartspace-ocean.js`.
   - **MANDATORY SRI Refresh:** Run `node scripts/chart-script-integrity.js --write` (or update all 3 hardcoded `sha384-...` SRI hashes in `newEncounterLayout.jsp`, `chartSpace.jsp` `data-loader-integrity`, and `chartSpace.jsp` `<script>` tag) so `scripts/chart-script-integrity.test.js` passes 100%!

---

## 3. Behavioral Requirements

1. **Historical Compatibility:** Never alter existing `consultationRequests`, `consultationRequestExt`, `professionalSpecialists`, `erefer_attachment`, `erefer_attachment_data`, or `OceanSetting` table schemas or break `ConsultationWebService` (`/consults/importEconsult`, `/consults/getEReferAttachments`), `OceanService`, or `OceanEReferralAttachmentUtil`.
2. **State Machine Integrity:** Track `ServiceRequest.status` and `Task.status` transitions cleanly; reject invalid event/focus combinations (e.g., `notify-add-appointment` without an `Appointment` resource in `Bundle.entry`) with deterministic FHIR `OperationOutcome`.
3. **Locale & Static-Analysis Hygiene:** Always use `Locale.ROOT` for case conversion; validate all URLs and file paths (`PathValidationUtils`); harden any XML parser (`disallow-doctype-decl=true`); never expose stack traces or PHI in `OperationOutcome.issue.diagnostics`.

---

## 4. Security & Privacy

- **Mandatory PHI Erasure on Revocation:** Verified across all persisted eReferral tables (`ereferral_request`, `ereferral_communication`, `ereferral_questionnaire_response`).
- **Redacted Analytics (`eReferral MDS`):** When CWM analytics emission is enabled, strictly strip/omit patient name, HIN, DOB, address, telecom, and clinical text before serialization; verified by negative canary-leak tests.
- **No Raw PHI in Logs or `OperationOutcome`:** Only correlation IDs, `MessageHeader.id`, event code, and fixed non-PHI diagnostic codes appear in logs and error payloads.
- **XSS & CSRF Protection:** All JSP/JS rendering uses `SafeEncode` / `<carlos:encode>` / DOM text nodes (`textContent`); all mutating actions are POST-only and CSRF-protected.

---

## 5. Acceptance Criteria

1. `POST /fhir/r4/$process-message` processes and generates all 10 `MessageHeader.eventCoding` events across all 4 `MessageDefinition` bundle families idempotently.
2. `revoke-service-request` atomically erases all stored PHI for the revoked referral and returns a `cancelled` `Task` bundle; canary assertions confirm zero PHI remains in DB rows.
3. Ontario eForms SDC v1.2.0 `QuestionnaireResponse` population, extraction, and XSS-safe EN/FR narrative generation pass unit tests; consolidated Referral + Attachment PDF renders cleanly via OpenPDF + `PdfFonts`.
4. All clean-room superseded OTN eConsult (`ConsultationRequestExtKey`, `OtnEconsult`, `OtnEconsultConverter`, `EConsult2Action`, `EctDisplayEconsult2Action`) and Ocean JS (`js/custom/ocean/{cme,conreq,global}.js`) files pass `Batch11bCharacterizationTest`, `scripts/chart-script-integrity.test.js`, `scripts/chartspace-ocean.test.js`, and existing consultation attachment tests.
