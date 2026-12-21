# Clean-Room Functional Specification: Track 2 Batch 10c — OntarioMD OLIS Search UI, Polling Admin UI, PDF Composer, ModSecurity Exclusions, Stage 4 Conformance Suite & Traceability Matrix

- **Program:** CARLOS EMR Clean-Room v2 (Track 2 — OntarioMD / Ontario Health Conformance on `release/2026.08`)
- **Batch ID:** `batch-10c`
- **Target Packages & Paths:**
  - `io.github.carlos_emr.carlos.integration.olis.web` (Struts 7 `*2Action` classes & view models)
  - `io.github.carlos_emr.carlos.integration.olis.pdf` (`OlisLabPdfComposer`)
  - `src/main/webapp/WEB-INF/jsp/olis/**` & `src/main/webapp/WEB-INF/jsp/admin/olis/**`
  - `src/main/webapp/share/javascript/olis-*.js` & `src/main/webapp/share/css/olis.css`
  - `debian/assets/modsecurity/REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf` + WAF regression suites
  - `src/test/resources/olis/conformance/**` & `docs/security/cleanroom/track2-olis/olis-v4.4-traceability-matrix.md`
- **Authoritative External Standards:**
  - OntarioMD *EMR Specification — Ontario Laboratories Information System (OLIS) [ON] v4.4 Final* (`PCON-2024-02`, Stage 4 validation scenarios)
  - Ontario Health *OLIS HL7 FHIR Implementation Guide — Provider Query* (`v2.0.2 Final` / `v2.0.1 Final`) & *OLIS Interface Specification* (`R01.32`)
  - CARLOS EMR MVC, Struts 7.5.1, OWASP `<carlos:encode>` XSS prevention, ModSecurity CRS, OpenPDF 3.0.5 (`PdfFonts`), and 5-locale i18n parity standards
- **License Header Requirement:** Every newly created Track 2 Java, JSP, JS, CSS, XML, and Markdown file MUST carry `SPDX-License-Identifier: AGPL-3.0-or-later` with the standard CARLOS EMR Project GNU Affero General Public License v3 or later header. Any pre-existing file modified for wiring or governance MUST preserve its existing copyright and license header verbatim.

---

## 1. Scope & Purpose

Batch 10c completes Track 2 Subsystem 2 (OntarioMD OLIS) by delivering:
1. Clinician-facing Patient OLIS Search, Consent Override (PCOI/CMS + HL7 inline), ONE ID Resume (`/olis/resume`), and Chart/Inbox Import UI following CARLOS MVC + Java 25 standards.
2. Administrator-facing OLIS Configuration, Credential Vault, Provider/Clinic Polling Schedule, Live Nomenclature Upload, Transaction Audit Log, and Consent Override Report UI.
3. `OlisLabPdfComposer` using OpenPDF `3.0.5` and `PdfFonts` (full Unicode/CJK rendering) compatible with `#857` consultation attachments.
4. Route-scoped ModSecurity CRS exclusions mirroring DHDR (`1300–1303, 1081–1083, 1187, 1099`) with all 3 WAF regression test suites updated in lockstep.
5. An offline synthetic Stage 4 conformance suite (`FAKE-*` fixtures, mock OLIS FHIR + SOAP/WS-Security gateway, OSCAR 19 historical `OLIS_HL7` regression) and `docs/security/cleanroom/track2-olis/olis-v4.4-traceability-matrix.md`.

---

## 2. External Contracts

### 2.1 Clinician OLIS Search, Consent, Resume & PDF Routes (`struts-integration.xml`)
All OLIS Struts 7 actions live in `struts-integration.xml` (`package="integration"`, `strict-method-invocation="true"`), enforce `SecurityInfoManager.hasPrivilege(...)` BEFORE touching request state, enforce Ontario region + OLIS availability (404 outside Ontario or while disabled for clinician routes), and strictly follow `HttpMethodGuardFilter` naming conventions (`View*` / `Resume*` / `Print*` for GET; POST-only mutators registered in `MutatorActionGetRejectionContractUnitTest`):

| Route | Action Class | Method | Privilege | Purpose |
|---|---|---|---|---|
| `olis/search` | `ViewOlisSearch2Action` | GET | `_lab r` | Renders `/WEB-INF/jsp/olis/search.jsp` with patient context, nomenclature filter selectors, and `PcoiFramePolicyResolver` CSP `frame-src` header |
| `olis/query` | `ExecuteOlisQuery2Action` | POST | `_lab r` | Dispatches FHIR R4 or HL7 v2.5.1 query via `OlisQueryGateway`, returns JSON normalized results + `320`/`920` consent warnings + PCOI viewlet launch descriptor |
| `olis/resume` | `ResumeOlisSearch2Action` | GET | `_lab r` | Handles `OneIdReturnDestination.OLIS_RESUME` (`/olis/resume`) after ONE ID step-up / re-auth, rendering `/WEB-INF/jsp/olis/resume.jsp` |
| `olis/import` | `ImportOlisResult2Action` | POST | `_lab w` | Persists selected OLIS result(s) into patient chart & clinician inbox via `OlisInboxIngestionService` (`hl7TextMessage.type='OLIS_HL7'`, `providerLabRouting.lab_type='HL7'`, `patientLabRouting.lab_type='HL7'`, sensitive flag when overridden) |
| `olis/consentDecision` | `RecordOlisConsentDecision2Action` | POST | `_lab r` | Records clinician consent-override decision (`CONTINUE`/`REFUSE`/`CANCEL`, consent basis, prose reason) in `olis_consent_override_log` |
| `olis/consentContext` | `SubmitOlisConsentContext2Action` | POST | `_lab r` | Establishes CMS hub topic / patient context / consent target for PCOI viewlet |
| `olis/viewletAttempt` | `RecordOlisViewletAttempt2Action` | POST | `_lab r` | Records PCOI viewlet launch attempt |
| `olis/viewletOutcome` | `RecordOlisViewletOutcome2Action` | POST | `_lab r` | Parses PCOI viewlet completion codes (`PcoiViewletMessageParser`) and records final outcome |
| `olis/pdf` | `PrintOlisReport2Action` | GET/POST | `_lab r` | Streams `OlisLabPdfComposer` PDF (`application/pdf`, `X-Content-Type-Options: nosniff`, `Cache-Control: no-store`) |

### 2.2 Administration Routes (`struts-integration.xml`, `/WEB-INF/jsp/admin/olis/**`)
All admin routes enforce `_admin.olis` (`r` or `w`) and Ontario region (returning 404 outside Ontario; answering even while OLIS polling is disabled so admins can configure it):

| Route | Action Class | Method | Privilege | Purpose |
|---|---|---|---|---|
| `admin/olis/settings` | `ViewOlisSettings2Action` | GET | `_admin.olis r` | Renders `/WEB-INF/jsp/admin/olis/settings.jsp` (FHIR & HL7 SOAP endpoints, vault status badges — zero secret values!, provider/clinic poll targets, active alerts, recent poll runs) |
| `admin/olis/settings/save` | `SaveOlisSettings2Action` | POST | `_admin.olis w` | Validates and saves config + encrypted credentials via `OlisCredentialVaultService` and provider poll target state, redirecting via PRG (`303 See Other` with strict relative-path validation) |
| `admin/olis/pollNow` | `TriggerOlisPoll2Action` | POST | `_admin.olis w` | Triggers manual `OlisPollingOrchestrator` run and redirects via PRG |
| `admin/olis/nomenclature/upload` | `UploadOlisNomenclature2Action` | POST | `_admin.olis w` | Accepts operator-uploaded Ontario Health Test Request/Result TSV/CSV nomenclature file (≤ 10 MiB) via `OlisNomenclatureLoaderService` |
| `admin/olis/transactionLog` | `ViewOlisTransactionLog2Action` | GET | `_admin.olis r` | Paginated PHI-free operational transaction audit log (`/WEB-INF/jsp/admin/olis/transactionLog.jsp`) |
| `admin/olis/consentReport` | `ViewOlisConsentReport2Action` | GET/POST | `_admin.olis r` | Paginated PHIPA consent-override report (`/WEB-INF/jsp/admin/olis/consentReport.jsp`, accepts POST so patient last name filter never appears in URL query strings; registered in `NON_MUTATOR_GATES`) |

### 2.3 UI Navigation Hooks & 5-Locale i18n
1. **Administration Sidebar (`src/main/webapp/WEB-INF/jsp/administration/leftNav.jspf`):** Add Ontario-gated (`<oscar:oscarPropertiesCheck property="billregion" value="ON">`) OLIS Admin navigation items (`admin/olis/settings`, `admin/olis/transactionLog`, `admin/olis/consentReport`) using expression-form `<security:oscarSec roleName="${sessionScope.userrole},${sessionScope.user}" ...>` (zero JSP scriptlets!).
2. **Lab Inbox Toolbar (`src/main/webapp/WEB-INF/jsp/oscarMDS/Index.jsp`) & Patient Chart (`EctDisplayLabAction22Action`):** Add Ontario-gated OLIS Search entry points opening `/olis/search` (passing `demographicNo` from chart context).
3. **5-Locale i18n Parity:** Add every new `olis.*` UI key across ALL FIVE `src/main/resources/oscarResources_{en,es,fr,pl,pt_BR}.properties` bundles (`bash scripts/check-i18n-properties.sh` MUST pass with 0 missing/extra keys).

### 2.4 `OlisLabPdfComposer` (OpenPDF 3.0.5 + `PdfFonts` + `#857`)
1. Implement `io.github.carlos_emr.carlos.integration.olis.pdf.OlisLabPdfComposer` using OpenPDF `3.0.5` (`org.openpdf.*`, NEVER `com.lowagie.*`) and `io.github.carlos_emr.carlos.commn.printing.PdfFonts` (`addText`/`phrase`/`paragraph`) so all Unicode, French accented, and CJK characters render cleanly without missing glyphs.
2. Render all OntarioMD OLIS report sections:
   - Header banner (Ontario Laboratories Information System report title, status badge: Final / Preliminary / Amended / Cancelled, sensitive consent-override notice banner when applicable, print timestamp).
   - Patient demographics block (name, HIN/version, DOB, sex, MRN), Ordering/Attending/CC clinicians, Collecting/Performing/Reporting laboratories.
   - Specimen & Test Request sections (`TR*` code + translated name, collection/received times, accession / Placer Group Number).
   - Observation tables with clear visual highlighting for Abnormal (`AB`, `H`, `L`, `A`) and Critically Abnormal (`CR`, `HH`, `LL`, `AA`) results, units, reference ranges, result status, microbiology organism/susceptibility indentation, blocked-result placeholder text (never leaking blocked values), and PID/OBR/OBX `NTE` comments.
3. Verify generated PDFs begin with `%PDF-`, parse cleanly with OpenPDF `PdfReader`, and integrate cleanly with `#857` `LabAttachmentReference` (`HL7:<id>`) consultation attachment workflows.

### 2.5 ModSecurity CRS Exclusions & WAF Regression Parity
Update `debian/assets/modsecurity/REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf` with dedicated non-colliding OLIS rule IDs (e.g. `1304–1307` for phase-3 JSON response diagnostics on `olis/query`, `olis/consentDecision`, `olis/consentContext`, `olis/viewletOutcome`; `1084–1086` for phase-3 HTML admin audit diagnostics on `admin/olis/transactionLog`, `admin/olis/consentReport`; `1188` for phase-1 `ARGS:reason` prose exemption on `olis/consentDecision` keeping XSS rules active; and `|olis/consentDecision` added to rule `1099` request-body smuggling exemption) AND update ALL THREE pinned WAF verification suites in lockstep:
- `src/test/java/io/github/carlos_emr/carlos/app/ClinicalProseWafExclusionRegressionTest.java`
- `scripts/waf-exclusion-routes.test.js`
- `scripts/waf/check-clinical-policy.py`

### 2.6 Stage 4 Conformance Fixture Suite, OSCAR 19 Historical Regression & Traceability Matrix
1. **100% Synthetic `FAKE-*` Conformance Fixtures (`src/test/resources/olis/conformance/`):**
   - FHIR R4 `DiagnosticReport` Bundles: chemistry/hematology final, microbiology parent-child susceptibility, abnormal (`AB`) & critical (`CR`) flags, preliminary → amended → cancelled version chain, test-request consent block (`320` + `ServiceRequest.extension=true`), patient-level consent block (`920`), paginated multi-page bundle (`link[rel=next]`).
   - HL7 v2.5.1 `R01.32` messages: `RSP^K11` with `ZBR`/`ZPD`/`ZPR`/`ZRP`/`ZBX`/`NTE` + `DSC` continuation pointer, `ORU^R01` amended/cancelled updates, consent-blocked `320`/`920` responses.
   - OSCAR 19 historical `OLIS_HL7` fixture (synthesized in OSCAR 19 `OLIS_HL7` wire shape with `FAKE-*` identifiers).
   - Negative security/resilience fixtures: XXE `<!DOCTYPE>` SOAP/FHIR XML payload, >4 MiB oversize response, malformed JSON/HL7, HTTP 401 reauth-required, SOAP Fault.
2. **Offline Mock OLIS FHIR + SOAP/WS-Security Conformance Harness (`OlisConformanceHarnessUnitTest` & `OlisOscar19HistoricalCompatibilityUnitTest`):**
   - Exercises end-to-end FHIR R4 query → `OlisFhirBundleParser` → `OlisFhirToHl7Converter` → `OlisInboxIngestionService` → `Factory.getHandler("OLIS_HL7", ...)` → `LabAttachmentReference.stored("HL7", labNo)` → `OlisLabPdfComposer`.
   - Exercises end-to-end HL7 SOAP `Z04`/`Z06` polling → lease renewal → `DSC` continuation → `OlisHl7v251ResponseParser` → version chaining → outage alert & recovery.
   - Verifies OSCAR 19 historical `OLIS_HL7` records display via `OlisHl7DisplayHandler`, route as `lab_type='HL7'`, attach to consultations (`#857`), and preserve `olis_status` measurement extensions for CDS export.
   - Includes explicit log-capture assertion proving ZERO leakage of synthetic `FAKE-*` patient names, synthetic HINs, keystore passphrases, or raw HL7/FHIR payloads across `INFO`/`WARN`/`ERROR` logs.
3. **Traceability Matrix (`docs/security/cleanroom/track2-olis/olis-v4.4-traceability-matrix.md`):**
   Map OntarioMD *EMR OLIS [ON] v4.4 Final* (`OLIS01`–`OLIS12`), *OLIS FHIR IG v2.0.2*, and *OLIS HL7 R01.32* domains to clean-room classes, routes, automated test methods, and external Ontario Health / OntarioMD Stage 4 conformance gates.

---

## 3. Behavioral Requirements

1. **Zero JSP Scriptlets & Strict Output Encoding:** Every new JSP under `/WEB-INF/jsp/olis/` and `/WEB-INF/jsp/admin/olis/` MUST contain zero Java scriptlets (`<% ... %>`), declare `<%@ taglib uri="carlos" prefix="carlos" %>`, and encode every dynamic output with `<carlos:encode>` or `${carlos:forHtmlAttribute(...)}` / `${carlos:forUriComponent(...)}`.
2. **CSP `frame-src` Headers for PCOI:** `ViewOlisSearch2Action` emits the exact `PcoiFramePolicyResolver` CSP `frame-src` policy so the Ontario Health PCOI viewlet iframe loads only from pinned trust-root origins.
3. **Mutator Contract Registration:** Register every new POST-only OLIS `*2Action` in `MutatorActionGetRejectionContractUnitTest` (and `ViewOlisConsentReport2Action` in `NON_MUTATOR_GATES`).
4. **Offline Determinism:** Every conformance test, WAF test, JSP compilation (`-Pjspc`), and PDF test runs 100% offline with deterministic assertions and `@TempDir` cleanup.

---

## 4. Security & Privacy

1. **Strict RBAC & Method Guards:** Every action enforces `_lab` (`r`/`w`) or `_admin.olis` (`r`/`w`) via `SecurityInfoManager.hasPrivilege(...)`, throwing `SecurityException("missing required sec object (...)")` matching `scripts/lint/check-security-exception-message-convention.sh`.
2. **PRG Redirect Validation:** Every redirect validates relative path (`startsWith("/")`, not `"//"`, no `\r`/`\n`) to prevent open redirects / response splitting.
3. **CSRF & Sensitive POSTs:** All state-changing OLIS actions require POST with CARLOS CSRF protection; patient name/HIN filters on `consentReport` and `query` travel in POST bodies, never URL query strings.
4. **FAKE Data Only:** All fixtures use `FAKE-*` identifiers and ephemeral test-only X.509 certificates generated at test runtime (zero real PHI, zero real provincial certificates).
5. **Static Analysis Cleanliness:** Zero Checkstyle violations, zero SpotBugs/Find Security Bugs warnings, zero Semgrep SAST alerts, zero JSPC errors, zero JSP directive/encoder-null-safety violations.

---

## 5. Acceptance Criteria

1. All clinician (`/olis/*`) and admin (`/admin/olis/*`) Struts 7 routes, JSPs, and JS/CSS assets compile cleanly (`mvn -B -ntp -o compile -Pjspc`), pass `check-jsp-directives.py`, `check-encoder-null-safety.sh`, `JspOutputEncodingPolicyUnitTest`, `MutatorActionGetRejectionContractUnitTest`, and `check-i18n-properties.sh` across all 5 locales.
2. `OlisLabPdfComposer` renders all OntarioMD OLIS report sections (incl. Unicode/CJK via `PdfFonts`, abnormal/critical highlights, sensitive consent-override watermark, microbiology trees) and passes `#857` `LabAttachmentReference` verification.
3. ModSecurity exclusions and all 3 WAF test suites (`ClinicalProseWafExclusionRegressionTest`, `scripts/waf-exclusion-routes.test.js`, `scripts/waf/check-clinical-policy.py`) pass cleanly.
4. All synthetic Stage 4 fixtures, mock FHIR/SOAP conformance tests, OSCAR 19 historical `OLIS_HL7` regression tests, PHI-free log assertions, `Batch10cCharacterizationTest`, and `docs/security/cleanroom/track2-olis/olis-v4.4-traceability-matrix.md` pass offline (`mvn -B -ntp -o test`).
5. Every newly created file carries `SPDX-License-Identifier: AGPL-3.0-or-later`, and every modified pre-existing file preserves its existing header verbatim.
