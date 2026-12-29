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
# CARLOS EMR Clean-Room v2 Track 2 Subsystem 3 — Traceability Matrix

- **Subsystem:** SMART-on-FHIR v2.0 Authorization Server, OntarioMD Contextual Launch & Ontario eReferral–eConsult
- **Clean Base Commit:** `01d94e4ffd22039420d3772879011042eefddb1a`
- **Role A Manifest SHA-256:** `21fa55ae91ee2ff589cea39d1580064201ef733cf233d0923a69a3b87ca7d6f7`
- **Batches:** `batch-11a`, `batch-11b`, `batch-11c`
- **License:** All newly created Track 2 files carry `SPDX-License-Identifier: AGPL-3.0-or-later`; modified pre-existing host files preserve `GPL-3.0-or-later` verbatim.

---

## 1. SMART-on-FHIR v2.0 Authorization Server (`batch-11a`, `batch-11c`)

| Requirement / Standard | Clean-Room Implementation | Route / Config | Verification Suite |
|---|---|---|---|
| `.well-known/smart-configuration` (EHR Launch, PKCE `S256`, `private_key_jwt`, `client_secret_basic`, `RS384`/`ES384`, `permission-v2` + `permission-v1`, `launch-standalone` omitted) | `SmartDiscoveryDocumentBuilder`, `FhirSmartProtocolFilter` | `GET /fhir/r4/.well-known/smart-configuration` | `SmartAuthorizationServerUnitTest`, `SmartRevocationAndFilterUnitTest` |
| FHIR R4 `CapabilityStatement` (`fhirVersion=4.0.1`, `SMART-on-FHIR`, `oauth-uris`) | `SmartDiscoveryDocumentBuilder`, `FhirSmartProtocolFilter` | `GET /fhir/r4/metadata` | `SmartAuthorizationServerUnitTest`, `FhirR4ConformanceAndO19RegressionUnitTest` |
| Public Signing JWKS (private keys encrypted via `#7122` AES-256-GCM) | `SmartIdTokenIssuer`, `SmartKeyEnvelopeService`, `SmartAdminService` | `GET /fhir/r4/smart/jwks`, `POST /admin/smart/rotateKey` | `SmartAuthorizationServerUnitTest` |
| EHR Launch `authorize` + Tier 2 `/smart/consent` (`CsrfGuard`, exact-origin CSP `form-action`, `X-Frame-Options: DENY`, `#3903` chart auth) | `SmartEhrLaunchService`, `SmartAuthorizationService`, `FhirSmartProtocolFilter`, `FhirSmartAuthorizeFilter`, `SmartBrowser` | `GET\|POST /fhir/r4/smart/authorize`, `GET\|POST /smart/consent` | `SmartAuthorizationServerUnitTest`, `SmartRevocationAndFilterUnitTest`, `ResponseDefaultsFilterUnitTest` |
| Token exchange (`private_key_jwt` `jti` replay cache, `client_secret_basic` constant-time PBKDF2, PKCE `S256`, single-use code replay family revocation, refresh rotation + reuse detection, OIDC `id_token` with `fhirUser`) | `SmartAuthorizationService`, `SmartJwtAssertionVerifier`, `SmartSecretHasher`, `SmartPkceValidator`, `SmartIdTokenIssuer` | `POST /fhir/r4/smart/token` | `SmartAuthorizationServerUnitTest` |
| Direct ONE ID grant binding: forbid `offline_access`, cap lifetime, live validation predicate on token + bearer requests | `SmartAuthorizationService`, `SmartDirectOneIdVerifier`, `OneIdGrantEnforcementService` | `POST /fhir/r4/smart/token`, `/fhir/r4/*` | `SmartAuthorizationServerUnitTest` |
| Atomic revocation across all 7 ONE ID & account lifecycle touchpoints (zero SQL outside ON via `ObjectProvider`) | `SmartGrantRevocationCollaborator` wired into `AccountAccessRevocationService`, `OneIdLifecycleInvalidationService`, `OneIdLogoutService`, `OneIdAccountLinkService`, `OneIdProfileConfigService`, `OneIdAdminUao2Action`, `OneIdCleanupScheduler` | Internal lifecycle hooks, `POST /admin/smart/revokeGrants` | `SmartRevocationAndFilterUnitTest`, `OneIdLogoutLifecycleAndConfigUnitTest` |
| Non-colliding routes vs `#7287` `/oauth2/*` and legacy `/ws/oauth/*` + Nginx/ModSecurity hardening | `web.xml`, `debian/assets/nginx/conf.d/carlos-emr-smart-http.conf`, `debian/assets/nginx/carlos-emr.conf`, `REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf` (rules `1311–1316`) | `/fhir/r4/*`, `/smart/consent` | `test_nginx_*.py`, `waf-exclusion-routes.test.js`, `nginx-rate-limit.test.js`, `ClinicalProseWafExclusionRegressionTest` |

---

## 2. OntarioMD Contextual Launch & Legacy OTN / Ocean Clean-Room Supersession (`batch-11a`, `batch-11b`)

| Requirement / Standard | Clean-Room Implementation | Route / Config | Verification Suite |
|---|---|---|---|
| OntarioMD EHR Connectivity v2.6, Contextual Launch IG v1.1, EMR eConsult v2.3 (ONE ID + CMS + HIN OID `2.16.840.1.113883.4.59` + CPSO/CNO/MINC + fail-closed HTTPS origin allowlist) | `ContextualLaunchService`, `ContextualLaunchRequest`, `ContextualLaunchResult`, `ContextualLaunchTarget` | `GET /econsult`, `GET /econsult/resume` | `ContextualLaunchServiceUnitTest`, `OtnEconsultAndOceanCleanRoomUnitTest` |
| `OneIdReturnDestination.ECONSULT_RESUME` step-up recovery without PHI in session or URLs | `EConsultResume2Action`, `ResumeEConsultLaunch2Action`, `WEB-INF/jsp/launch/econsultResume.jsp` | `GET /econsult/resume` | `ContextualLaunchServiceUnitTest` |
| Clean-room OTN eConsult ABI & SHA-256 deduplication (`<otn-import sha256="..."/>`, zero XXE, JAXB MOXy baseline parity) | `ConsultationRequestExtKey`, `OtnEconsult`, `OtnEconsultConverter`, `EConsult2Action`, `EctDisplayEconsult2Action` | `/consults/importEconsult`, `/econsult`, `/encounter/displayEconsultation` | `OtnEconsultAndOceanCleanRoomUnitTest`, `JaxbImplementationCompatibilityUnitTest`, `RestTransferObjectDateShapeContractUnitTest` |
| Clean-room Ocean vanilla ES6 scripts + refreshed `sha384` SRI hashes | `js/custom/ocean/{global,cme,conreq}.js` | `newEncounterLayout.jsp`, `chartSpace.jsp`, `ConsultationFormRequest.jsp` | `scripts/chart-script-integrity.js`, `scripts/chartspace-layout.test.js`, `FhirR4ConformanceAndO19RegressionUnitTest` |

---

## 3. Ontario eReferral–eConsult Direct Messaging, SDC eForms, Revocation & RESTful API (`batch-11b`, `batch-11c`)

| Requirement / Standard | Clean-Room Implementation | Route / Config | Verification Suite |
|---|---|---|---|
| FHIR R4 Direct Messaging (`$process-message`): all 4 `MessageDefinition` families & all 10+ `MessageHeader.eventCoding` events, idempotent by `MessageHeader.id`, eConsult-to-eReferral `need-to-be-seen` conversion | `EReferralDirectMessagingService`, `EReferralMessageBundleBuilder`, `EReferralEventCode`, `FhirProcessMessageDispatcher` | `POST /fhir/r4/$process-message` | `EReferralDirectMessagingAndRevocationUnitTest`, `Batch11bCharacterizationTest`, `FhirR4ConformanceAndO19RegressionUnitTest` |
| Mandatory Revocation PHI-Removal (`revoke-service-request`): atomic erasure of `payload_json`, `message_text`, `response_json`, `narrative_html`; non-PHI tombstone preserved | `EReferralRevocationService`, `RevokeEReferralRequest2Action` | `POST /fhir/r4/$process-message`, `POST /ereferral/revokeRequest` | `EReferralDirectMessagingAndRevocationUnitTest` (canary erasure assertions) |
| Ontario eForms SDC v1.2.0: `Questionnaire` / `QuestionnaireResponse` validation, Population Engine, Extraction Engine, bilingual EN/FR XSS-safe XHTML narratives | `SdcQuestionnaireService`, `SdcPatientPopulationContext` | Embedded in `$process-message`, REST API & PDF packet | `SdcPdfAndCwmAnalyticsUnitTest` |
| Consolidated Referral + SDC + Attachment PDF Composer (OpenPDF + CJK-safe `PdfFonts`, `// nosemgrep` binary stream) | `EReferralPdfComposer`, `EReferralPdfDownload2Action`, `PrintEReferralPacket2Action` | `GET /ereferral/printPacket`, `GET /ereferral/downloadPdf` | `SdcPdfAndCwmAnalyticsUnitTest` |
| Optional Redacted CWM `eReferral MDS` Contributor (default OFF, zero SQL outside ON, zero direct patient identifiers) | `CwmAnalyticsContributorService`, `CwmAnalyticsEvent` | Controlled by `ereferral_config.cwm_analytics_enabled` | `SdcPdfAndCwmAnalyticsUnitTest` |
| Outbound PCCG & Direct Partner HTTPS Transport + Bounded Exponential-Backoff Retry / Dead-Letter Queue / Non-PHI Admin Alerting | `EReferralOutboundTransport`, `EReferralRetryWorkerService`, `EReferralRetryScheduler`, `RequeueEReferralMessage2Action` | Scheduled sweep (Ontario-only), `POST /admin/ereferral/requeueMessage` | `FhirR4RestAndRetryUnitTest` |
| SMART-Protected FHIR R4 RESTful Read & Search (`GET /{Type}/{id}`, `GET /{Type}`, mandatory `POST /{Type}/_search`, 13 resource types, `patient/*` cross-patient isolation, revoked 410 Gone) | `FhirR4RestService`, `FhirR4RestResourceMapper`, `FhirR4RestEndpointDispatcher` | `/fhir/r4/{ResourceType}/*` | `FhirR4RestAndRetryUnitTest` |
| Clinician Workqueue & Admin UI (GET `View*`/`Resume*`, POST-only mutators, 5-locale i18n parity, OWASP `<carlos:encode>`, external JS) | `ViewEReferralWorkqueue2Action`, `ViewEReferralDetail2Action`, `SendEReferralMessage2Action`, `RevokeEReferralRequest2Action`, `ReconcileEReferralCorrection2Action`, `ConvertEConsultToReferral2Action`, `ViewEReferralSettings2Action`, `SaveEReferralSettings2Action`, `ViewSmartClients2Action`, `SaveSmartClient2Action`, `RotateSmartSigningKey2Action`, `RevokeSmartGrants2Action` | `struts-integration.xml`, `WEB-INF/jsp/integration/{ereferral,smart}/*.jsp`, `js/integration/ereferral-ui.js` | `MutatorActionGetRejectionContractUnitTest`, `jspc`, `check-jsp-directives.py`, `check-encoder-null-safety.sh`, `check-i18n-properties.sh` |

---

## 4. Schema, Privacy & Governance Gates

| Governance Gate | Artifact Updated | Verification |
|---|---|---|
| Ontario Flyway Migration (`description <= 60` chars, zero phone-like non-phone columns) | `database/mysql/migration/on/V1.0.59.90__smart_ereferral_econsult_foundation.sql`, `scripts/flyway-merge-order.txt` | `PhoneFieldsContractUnitTest`, SQL strict-mode validator |
| Schema Contract & O19 Pre-Copy Transition Digest | `database/mysql/schema-contract/on.json`, `database/mysql/schema-contract/o19-pre-copy-transitions.json` | `scripts/schema-contract.py --verify-files` |
| CDS Export Source Catalogue (12 new tables classified `OPERATIONAL`, `total=569`, `on=516`, `bc=505`) | `src/main/resources/cds-export/source-catalogue.json`, `clinical_source_catalogue.json`, `CdsExportSourceCatalogueUnitTest.java` | `scripts/verify-cds-export-source-catalogue.py`, `CdsExportSourceCatalogueUnitTest` |
| Reporting Role Grants & Query-By-Example Denylist | `src/main/resources/db/reporting/carlos_report_grants.sql`, `QueryByExampleSqlValidator.java` + `UnitTest` | `QueryByExampleSqlValidatorUnitTest`, `Batch11cCharacterizationTest` |
| Zero `CleanRoomPending*` Residuals | Removed `CleanRoomPendingAction.java` | `FhirR4ConformanceAndO19RegressionUnitTest`, repo-wide grep |
