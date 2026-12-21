# Clean-Room Functional Specification: Track 2 Batch 11a — SMART-on-FHIR v2.0 Authorization Server, OntarioMD Contextual Launch Service & Schema Foundation

- **Program:** CARLOS EMR Clean-Room v2 (Track 2 — OntarioMD / Ontario Health Conformance on `release/2026.08`)
- **Batch ID:** `batch-11a`
- **Target Packages:** `io.github.carlos_emr.carlos.integration.smart` (sub-packages `model`, `dao`, `config`, `crypto`, `protocol`, `service`, `web`) and `io.github.carlos_emr.carlos.integration.launch` (`service`, `dto`, `web`)
- **Authoritative External Standards:**
  - HL7 *SMART App Launch Framework Implementation Guide* (`v2.0.0` / `v2.2.0` STU, FHIR R4.0.1, `permission-v2` CRUDS + `permission-v1` compatibility, PKCE `S256`, `private_key_jwt` & `client_secret_basic`, `.well-known/smart-configuration`, EHR Launch `launch` + `iss`, `aud` validation, OIDC `id_token` with `fhirUser`)
  - Ontario Health *Ontario eReferral – eConsult HL7 FHIR Implementation Guide* (`ca-on-ereferral-r4-iguide v1.0.0 TU`, SMART-on-FHIR POS SMART Server actor)
  - OntarioMD *EMR EHR Connectivity Specification [ON] v2.6*, *OntarioMD Contextual Launch Implementation Guide v1.1*, and *EMR eConsult Specification [ON] v2.3 Final* (OTNhub Contextual Launch over ONE ID + CMS)
  - Ontario Personal Health Information Protection Act (PHIPA) structured clinical access auditing and PHI-free application logging
- **License Header Requirement:** Every newly created Track 2 Java, SQL, XML, JSP, JS, CSS, and Markdown file MUST carry `SPDX-License-Identifier: AGPL-3.0-or-later` with the standard CARLOS EMR Project GNU Affero General Public License v3 or later header. Every pre-existing file modified for wiring or governance MUST preserve its existing copyright and license header (`GPL-3.0-or-later` on `release/2026.08`) verbatim.

---

## 1. Scope & Purpose

This specification defines a greenfield, clean-room **SMART-on-FHIR v2.0 OAuth2/OIDC Authorization Server** and reusable **OntarioMD Contextual Launch Service** for CARLOS EMR on `release/2026.08`, together with the Ontario-only database schema foundation for Track 2 Subsystem 3 (SMART-on-FHIR, eReferral, and eConsult).

Track 2 prerequisites already present on `release/2026.08` provide:
- `#7287` Mobile OAuth2 (`io.github.carlos_emr.carlos.mobile.*`) on `/oauth2/*`, `/.well-known/oauth-authorization-server`, `/mobile/v1/*`, `/admin/mobile` (MUST remain 100% untouched and non-colliding).
- Legacy CXF OAuth 1.0a (`webserv/oauth/*`) on `/ws/oauth/*` (MUST remain 100% untouched).
- ONE ID identity, `OneAccessGatewayClient`, `OneIdGrantEnforcementService`, `OneIdLifecycleInvalidationService`, `OneIdLogoutService`, `OneIdAccountLinkService`, `OneIdProfileConfigService`, `OneIdCleanupScheduler`, `OneIdReturnDestination.ECONSULT_RESUME` (`/econsult/resume`), and `ContextManagementService` (`integration/cms`).
- Locked Maven dependencies in `pom.xml`: HAPI FHIR R4 `8.12.1` (`hapi-fhir-structures-r4`, `test`-scoped `hapi-fhir-validation` + `hapi-fhir-validation-resources-r4`), `com.nimbusds:nimbus-jose-jwt:10.11`, Apache HttpClient 5, Jackson 2, and `FhirJsonCompatibility.encode(FhirContext, IBaseResource)`.

### Out of Scope for Batch 11a
- Ontario eReferral–eConsult FHIR Direct Messaging (`$process-message`), 10 `MessageHeader.eventCoding` events, Ontario eForms SDC v1.2.0 `Questionnaire`/`QuestionnaireResponse`, Revocation PHI-removal, and clean-room supersession of legacy OTN eConsult & Ocean JS files (covered in Batch 11b).
- Full FHIR R4 RESTful search/read (`POST [base]/[type]/_search`), retry/dead-letter/admin UI, `test`-scoped `StructureDefinition` validation, and complete OSCAR 19 historical consultation regression suite (covered in Batch 11c).

---

## 2. External Contracts

### 2.1 Non-Colliding SMART-on-FHIR v2.0 Endpoints
All FHIR SMART protocol endpoints MUST live strictly under `/fhir/r4/*`, and all authenticated staff consent/admin endpoints MUST live under `/smart/consent` and `/admin/smart` (or `/admin/smart/*` in `struts-integration.xml`), NEVER colliding with `#7287` (`/oauth2/*`, `/.well-known/oauth-authorization-server`, `/mobile/v1/*`, `/admin/mobile`) or legacy OAuth 1.0a (`/ws/oauth/*`):

1. **`GET /fhir/r4/.well-known/smart-configuration`** (public, `application/json`, `Cache-Control: no-store`):
   - `issuer`: `<baseUrl>/fhir/r4`
   - `jwks_uri`: `<baseUrl>/fhir/r4/smart/jwks`
   - `authorization_endpoint`: `<baseUrl>/fhir/r4/smart/authorize`
   - `token_endpoint`: `<baseUrl>/fhir/r4/smart/token`
   - `grant_types_supported`: `["authorization_code", "refresh_token"]`
   - `code_challenge_methods_supported`: `["S256"]`
   - `token_endpoint_auth_methods_supported`: `["private_key_jwt", "client_secret_basic"]`
   - `token_endpoint_auth_signing_alg_values_supported`: `["RS384", "ES384"]`
   - `scopes_supported`: includes `openid`, `fhirUser`, `launch`, `offline_access`, `patient/*.rs`, `user/*.cruds`, `patient/*.read`, `user/*.read`, `user/*.write`
   - `capabilities`: includes `launch-ehr`, `client-confidential-asymmetric`, `client-confidential-symmetric`, `context-ehr-patient`, `context-ehr-encounter`, `sso-openid-connect`, `permission-v2`, `permission-v1`, `permission-user`, `permission-patient`, `authorize-post`. **Omit `launch-standalone` unless `SmartBrowser` login-resume is wired across `login/index.jsp`, `mfa_otp_handler.jsp`, `Login2Action`, and `PrimarySessionCompletionService`!** If EHR-launch-only, fail-close unauthenticated `/fhir/r4/smart/authorize` with OAuth2 `login_required` or `access_denied`.
2. **`GET /fhir/r4/metadata`** (public, `application/fhir+json; fhirVersion=4.0`):
   - Valid FHIR R4 `CapabilityStatement` (`kind = instance`, `fhirVersion = 4.0.1`, `status = active`, `format = ["application/fhir+json", "json"]`) carrying `rest[0].security.service` (`SMART-on-FHIR`) and `rest[0].security.extension` (`http://fhir-registry.smarthealthit.org/StructureDefinition/oauth-uris`) with `authorize` and `token` sub-extensions matching `smart-configuration`.
3. **`GET /fhir/r4/smart/jwks`** (public, `application/json`):
   - Publishes CARLOS's active public signing JWK Set (RSA or EC ES384/RS384) used to sign OIDC `id_token` JWTs; private keys NEVER leave the encrypted server vault.
4. **`GET|POST /fhir/r4/smart/authorize`**:
   - Validates registered `client_id`, exact-match `redirect_uri` (HTTPS required, no fragments, no open redirect), `response_type = code`, mandatory `aud` matching `<baseUrl>/fhir/r4` exactly, mandatory PKCE `code_challenge` + `code_challenge_method = S256`, `state`, `scope` (parsed via SMART v2 CRUDS + v1 parser; intersected with client's registered allowlist), and valid non-expired EHR `launch` token (for `launch-ehr`).
   - Enforces fail-closed `CdsImportMaintenanceFilter.blocksClinicalAccess(req)` returning `temporarily_unavailable`.
   - Stages an opaque, CSRF-protected browser consent handle (mirroring `MobileBrowser`, bounded per-session, short TTL) and redirects to `/smart/consent`.
5. **`GET|POST /smart/consent`** (Tier 2 authenticated staff consent endpoint):
   - Requires authenticated clinician session (native CARLOS MFA OR active Direct ONE ID clinician session) with valid patient-chart privilege (`#3903` chart authorization).
   - Validates CSRF token via `CsrfGuard`, enforces `X-Frame-Options: DENY`, `Referrer-Policy: no-referrer`, and exact-origin `Content-Security-Policy` `form-action 'self' https://<callback-authority>`.
   - Issues single-use authorization code (high entropy, stored strictly as SHA-256 hash, short TTL <= 60s) bound to `(clientId, redirectUri, codeChallenge, scope, providerNo, demographicNo, encounterId, serviceRequestId, oneIdBrowserGrantId, authMethod)`.
6. **`POST /fhir/r4/smart/token`** (`application/x-www-form-urlencoded`, `Cache-Control: no-store`, `Pragma: no-cache`):
   - Authenticates confidential clients via **`private_key_jwt`** (RFC 7523, `RS384`/`ES384` verified against client's registered JWKS using `com.nimbusds:nimbus-jose-jwt:10.11`, enforcing `iss == sub == client_id`, `aud == <token_endpoint>`, bounded `exp`, and single-use `jti` replay cache) OR **`client_secret_basic`** (HTTP Basic with `MessageDigest.isEqual` constant-time verification against salted PBKDF2/SHA-256 hash).
   - Verifies PKCE `S256` `code_verifier`, single-use authorization code consumption (atomic compare-and-set; code replay immediately revokes all tokens from that authorization grant), and refresh-token rotation with reuse detection.
   - **Direct ONE ID Grant Binding & `offline_access` Restriction:**
     - **FORBIDS `offline_access` on Direct ONE ID-backed grants** unless independent local credential proof is recorded.
     - Binds Direct ONE ID-backed SMART grants to `oneid_browser_grant.id`, capping access/refresh token lifetime to `min(configuredTtl, oneIdGrant.absoluteExpiresAt, oneIdGrant.brokerExpiresAt)`.
     - Executes `OneIdGrantEnforcementService`'s full Direct ONE ID validation predicate on **BOTH** `POST /fhir/r4/smart/token` AND every bearer `/fhir/r4/**` request (verifying `denyLatch.isGrantHandleDenied`, `denyLatch.isSecurityNoDeniedForGeneration`, `status == ACTIVE`, `directLoginEnabled`, `profileGeneration`, `directModeGeneration`, `idleExpiresAt`/`absoluteExpiresAt`/`brokerExpiresAt`, `linkGeneration`, `accountGeneration`, live non-expired `Security`, active `Provider`, and `_oneid.use r`).
   - Returns RFC 6749 + SMART v2 JSON response: `access_token`, `token_type: "Bearer"`, `expires_in`, `scope`, optional `refresh_token`, signed OIDC `id_token` (when `openid` + `fhirUser` requested, carrying `iss`, `sub`, `aud`, `exp`, `iat`, `fhirUser: "<baseUrl>/fhir/r4/Practitioner/<providerNo>"`), and launch context fields (`patient`, optional `encounter`, optional `serviceRequest`, `need_patient_banner`).

### 2.2 Two-Tier `#7287`-Aligned Filter Architecture & Host Wiring
1. **Tier 1 — `fhirSmartProtocol` (`DelegatingFilterProxy`, terminal `OncePerRequestFilter`):**
   - Registered in `web.xml` directly beside `mobileProtocol` (AFTER `DbConnectionFilter`, BEFORE `RootEntryRedirectFilter`, `OneIdProtocolBoundaryFilter`, `CSRFGuard`, `HttpMethodGuardFilter`, `LoginFilter`, `CdsImportMaintenanceFilter`, `OneIdGrantEnforcementFilter`, `struts2-prepare`).
   - Terminally handles `/fhir/r4/.well-known/smart-configuration`, `/fhir/r4/metadata`, `/fhir/r4/smart/authorize`, `/fhir/r4/smart/token`, `/fhir/r4/smart/jwks`, and bearer `/fhir/r4/*` requests (never calling `chain.doFilter()`).
   - Sets `Cache-Control: no-store`, `Referrer-Policy: no-referrer`, `X-Content-Type-Options: nosniff`, `X-Correlation-ID`; checks `request.isSecure()` (respecting existing `XforwardHeader`); enforces request body size limits before parameter reading; handles CORS + `OPTIONS` preflight for registered origins only; invokes `CdsImportMaintenanceFilter.blocksClinicalAccess(req)` before clinical FHIR reads or token issuance.
2. **Tier 2 — `fhirSmartAuthorize` (`DelegatingFilterProxy`):**
   - Registered in `web.xml` directly beside `mobileStaff` (AFTER `LoggedInUserFilter`, BEFORE `ChartProgramContextFilter` and `struts2-execute`) mapped to `/smart/consent` (and `/admin/smart` if filter-backed, or Struts actions under `/admin/smart/*` in `struts-integration.xml`).
3. **All 7 ONE ID / Account Revocation Touchpoints:**
   - Wire a lazy/Ontario-guarded `SmartGrantRevocationCollaborator` (using `ObjectProvider` to preserve zero-SQL outside ON) into ALL 7 lifecycle paths so SMART authorization codes, access tokens, and refresh tokens are revoked atomically:
     1. `AccountAccessRevocationService` (`deleteLoginGrants`, `doRevokeProvider`)
     2. `OneIdLifecycleInvalidationService` (`onSecurityDeleted`, `onSecurityUpdated`, `onMfaReset`, `onProviderOrRoleChanged`, `disableAndReconcileLinks`, `onAccountGrantsRevoked`)
     3. `OneIdLogoutService` (`handleFullCarlosLogout`, `handleBackchannelLogout` / `revokeMatchingGrants`, AND `disconnect()`)
     4. `OneIdAccountLinkService` (`unlinkAccount`)
     5. `OneIdProfileConfigService` (`activateDraft`, `updateModeSwitches`)
     6. `@Transactional` UAO-deactivation revocation service invoked by `OneIdAdminUao2Action`
     7. `OneIdCleanupScheduler.reconcileDenyLatches()`
4. **Shared Filter, Monitoring, CSP, Nginx & ModSecurity Host Contracts:**
   - `CdsImportMaintenanceFilter`: allowlist `/smart/consent` in `ROUTES` and `/WEB-INF/jsp/smart/denied.jsp` in `allowed()`.
   - `OneIdGrantEnforcementService`: short-circuit to `EnforcementAction.ALLOW` before any `oneid_*` SQL ONLY during CDS maintenance/startup-pending on `/smart/consent` (matching `/oauth2/consent`).
   - `CdsJdbcAdmissionGuard`: register SMART auth tables if touched during maintenance abandon/revocation.
   - `CarlosMonitoringFilter` (`web.xml`): widen `url-exclude-pattern` to `/oneId/.*|/fhir/r4/.*` AND update `OneIdCanaryLogRedactionUnitTest` + `OneIdLogoutLifecycleAndConfigUnitTest` accordingly.
   - `ResponseDefaultsFilter.invariantContentSecurityPolicyFor`: add `GET /smart/consent` alongside `GET /oauth2/consent`.
   - `RateLimitFilter`: return FHIR `OperationOutcome` or OAuth2 JSON 429 on `/fhir/r4/*` while preserving all 3 `#7287` `WAF_RATE_LIMIT_PATHS` entries.
   - **New Nginx drop-in `debian/assets/nginx/conf.d/carlos-emr-smart-http.conf`** (sorting strictly AFTER `carlos-emr-site-http.conf`): move `map $uri $carlos_enforcing_csp` from `carlos-emr-site-http.conf` into `carlos-emr-smart-http.conf` (preserving `len(csp_maps) == 1`, carrying forward `/carlos/oauth2/consent` + `/carlos/smart/consent` + all prior routes), declare split SMART discovery/JWKS vs token rate-limit zones, NEVER redeclare `log_format carlos_query_free`, enforce `16k` body cap on SMART auth endpoints, and update `debian/rules`, `debian/carlos-emr.{preinst,postinst}`, all 4 `debian/assets/tests/test_nginx_*.py`, `scripts/http-policy-csp-playwright-checks.js`, and `scripts/nginx-rate-limit.test.js`.
   - **ModSecurity rules (clean IDs `1311–1329`, `1189+`):** phase-1 `/carlos/fhir/r4/` chaining `&REQUEST_HEADERS:Content-Type "@eq 1"`, `&TX:carlos_ct_malformed "@eq 0"`, and `REQUEST_HEADERS:Content-Type "@rx \A[ \t]*application/fhir\+json(?:[ \t]*;|[ \t]*\z)"` with `t:none,t:lowercase` setting BOTH `ctl:requestBodyProcessor=JSON` AND `setvar:'tx.allowed_request_content_type=...|application/fhir+json|'`; SMART `/authorize` & `/token` targeted exemptions + `ctl:auditLogParts=-ABCEFI`; keep `scripts/waf-exclusion-routes.test.js`, `ClinicalProseWafExclusionRegressionTest`, and `scripts/waf/check-clinical-policy.py` passing.

### 2.3 Reusable OntarioMD Contextual Launch Service (`integration/launch`)
1. Implements **OntarioMD EHR Connectivity v2.6**, **Contextual Launch IG v1.1**, and **EMR eConsult v2.3** (OTNhub Contextual Launch) over ported `integration/oneid` + `integration/cms`:
   - Resolves active ONE ID session + `OneIdLaunchContextResolver` + `ContextManagementService` (`establishUserContext`, `ensureHubTopic`, `patientOpen`) to construct signed/authenticated contextual launch URLs with patient HIN (OID `2.16.840.1.113883.4.59`), practitioner CPSO/CNO/MINC identifier, clinic/UAO context, and opaque `launch` handle.
   - Handles `OneIdReturnDestination.ECONSULT_RESUME` (`/econsult/resume`) for seamless step-up re-authentication when launching OTNhub eConsult without an active ONE ID token.
   - Enforces Ontario-only activation (`billregion=ON` + explicit feature flag OFF by default) and fail-closed HTTPS origin allowlist validation.

### 2.4 Ontario-Only Schema Foundation (`database/mysql/migration/on/V1.0.59.90__smart_ereferral_econsult_foundation.sql`)
Create idempotent (`CREATE TABLE IF NOT EXISTS`) Ontario-only tables covering SMART-on-FHIR v2.0, Contextual Launch, and eReferral/eConsult foundation:
- `fhir_smart_client`: registered confidential SMART clients (`client_id`, display name, `auth_method`, encrypted/hashed `client_secret_hash`, `jwks_uri` or inline `jwks_json`, allowed `redirect_uris_json`, allowed `scopes`, `enabled`, audit columns).
- `fhir_smart_launch_context`: short-lived EHR launch handles (`launch_token_hash`, `provider_no`, `security_no`, `demographic_no`, `encounter_id`, `service_request_id`, `oneid_browser_grant_id`, `auth_method`, `expires_at`, `consumed_at`).
- `fhir_smart_authorization`: issued SMART authorization codes, access token hashes, and rotating refresh token families (`grant_id`, `client_id`, `provider_no`, `security_no`, `demographic_no`, `oneid_browser_grant_id`, `granted_scopes`, `code_hash`, `code_challenge`, `access_token_hash`, `refresh_token_hash`, `refresh_family_id`, `status`, `expires_at`, `revoked_at`, `revocation_reason`).
- `fhir_smart_jti_replay`: single-use `private_key_jwt` `jti` replay cache (`client_id`, `jti_hash`, `expires_at`).
- `fhir_smart_signing_key`: encrypted JWK signing keys (`kid`, algorithm `ES384`/`RS384`, `public_jwk_json`, AES-GCM encrypted private key material, `active`, `created_at`, `retired_at`).
- `ereferral_config`: singleton configuration (`id = 1`, `enabled = 0`, `smart_enabled = 0`, `direct_messaging_enabled = 0`, `contextual_launch_enabled = 0`, `cwm_analytics_enabled = 0`, `fhir_base_url`, `pccg_endpoint_url`, `otnhub_launch_url`, `allowed_partner_origins`, timeouts, retry ceiling).
- `ereferral_credential_vault`: encrypted OAuth2 client credentials / mTLS / signing materials (`#7122` AES-256-GCM envelope encryption, zero plaintext secrets).
- `ereferral_request`: FHIR R4 `ServiceRequest` + lifecycle tracking linked to optional `consultationRequests.requestId` (`fhir_service_request_id`, `consultation_request_id`, `demographic_no`, `provider_no`, `workflow_kind` [`EREFERRAL`/`ECONSULT`], `actor_role`, `status`, `task_status`, `placer_identifier`, `central_intake_routing_id`, `revoked`, `revoked_at`, `payload_json` [erased on revocation!], `lastUpdateDate`).
- `ereferral_message_log`: idempotent inbound/outbound `$process-message` audit & delivery log (`message_header_id`, `event_code`, `direction`, `service_request_ref`, `correlation_id`, `http_status`, `outcome`, `retry_count`, `next_retry_at`, `dead_lettered`, `error_category`, `created_at` — zero PHI!).
- `ereferral_communication`: referral/eConsult `Communication` thread rows (`fhir_communication_id`, `ereferral_request_id`, `direction`, `sender_role`, `sent_at`, `payload_redacted`, `message_text` [erased on revocation!]).
- `ereferral_questionnaire_response`: Ontario eForms SDC v1.2.0 `QuestionnaireResponse` records (`fhir_qr_id`, `ereferral_request_id`, `questionnaire_url`, `status`, `authored_at`, `response_json` [erased on revocation!], `narrative_html` [erased on revocation!]).
- `ereferral_audit_log`: PHIPA structured clinical & SMART access audit (`created_at`, `provider_no`, `demographic_no`, `operation`, `actor_role`, `client_id`, `outcome`, `correlation_id`, `error_category` — zero raw PHI payloads!).
- **CRITICAL MariaDB Strict-Mode Rule:** Every `INSERT INTO secObjectName (objectName, description, orgapplicable)` row (e.g., `_ereferral`, `_admin.ereferral`, `_admin.smart`) MUST have `description` strictly **`<= 60` characters** (matching `secObjectName.description VARCHAR(60)`).
- **CRITICAL `PhoneFieldsContractUnitTest` Rule:** Avoid phone-like substrings (`phone`, `fax`, `number`, `tel`, `cell`, `pager`) in non-phone column names (or register them as `notAPhone` in `PhoneFields.java`) so `PhoneFieldsContractUnitTest` passes.

---

## 3. Behavioral Requirements

1. **Zero-SQL Outside Ontario:** Outside `billregion=ON` (or when `ereferral_config.enabled = 0` / `smart_enabled = 0`), SMART endpoints return 404/503 fail-closed and background/lifecycle hooks execute ZERO database queries against `fhir_smart_*` or `ereferral_*` tables.
2. **SMART v2 Scope Engine:** Parse and enforce both SMART v2 CRUDS scopes (`patient/ServiceRequest.rs`, `user/Patient.r`, `user/DocumentReference.crus`, with optional query parameters) and SMART v1 scopes (`patient/*.read`, `user/ServiceRequest.write`), rejecting malformed scopes, unknown resource types, or requests exceeding client allowlists.
3. **Token Lifecycle & Replay Safety:** Authorization codes are single-use (`<= 60s`); replaying a consumed code revokes the entire grant family. Refresh token rotation invalidates the prior token and revokes the family on reuse. `private_key_jwt` `jti` values are cached until `exp` and rejected on replay.
4. **Locale-Safe Comparisons:** All string case-folding MUST use `Locale.ROOT` (`toLowerCase(Locale.ROOT)` / `toUpperCase(Locale.ROOT)`) — NEVER `.equalsIgnoreCase(...)` or default-locale `.toUpperCase()` / `.toLowerCase()` (avoiding SpotBugs `IMPROPER_UNICODE`).
5. **Spring Wiring:** All new beans live in `src/main/resources/applicationContextEReferral.xml` (`default-lazy-init="true"`) imported by `applicationContext.xml`, and new model packages are added to `spring_jpa.xml`.

---

## 4. Security & Privacy

- **Zero PHI in Application Logs, Error Responses, or URLs:** Never log patient names, HINs, DOBs, bearer tokens, authorization codes, `client_secret`, or raw JWTs. `toString()` on all DTOs/entities omits sensitive fields.
- **Zero Plaintext Secrets (`#7122`):** Client secrets are salted PBKDF2/SHA-256 hashed; signing private keys and partner OAuth credentials are AES-256-GCM encrypted using CARLOS's key-derivation envelope.
- **Constant-Time Verification:** Use `MessageDigest.isEqual` for all secret/hash comparisons.
- **Strict Origin & Redirect Validation:** Reject `http://` (non-HTTPS), wildcards, userinfo, fragments, and loopback/private/link-local hosts in registered client redirect URIs, JWKS URIs, and contextual launch URLs (except inside isolated test doubles).
- **Patient-Chart Authorization (`#3903`):** Every EHR launch creation and SMART consent approval verifies `SecurityInfoManager.hasPrivilege(...)` for the target `demographicNo`.

---

## 5. Acceptance Criteria

1. `GET /fhir/r4/.well-known/smart-configuration`, `GET /fhir/r4/metadata`, and `GET /fhir/r4/smart/jwks` return spec-compliant JSON/FHIR R4 payloads without colliding with `#7287` `/oauth2/*` or legacy `/ws/oauth/*`.
2. End-to-end SMART v2 EHR Launch (`authorize` -> `/smart/consent` -> `token` with `private_key_jwt` + PKCE `S256` -> signed `id_token` + bearer token verification) succeeds for both native CARLOS MFA and Direct ONE ID sessions, rejects `offline_access` on Direct ONE ID sessions, rejects invalid `aud`, rejects replayed `code`/`jti`/`refresh_token`, and revokes active SMART grants across all 7 ONE ID/account revocation paths.
3. OntarioMD Contextual Launch constructs valid OTNhub eConsult launch URLs over ONE ID + CMS and supports `/econsult/resume` step-up recovery.
4. All `secObjectName.description` inserts in `V1.0.59.90` are `<= 60` chars; `Batch11aCharacterizationTest` and all new Batch 11a unit tests pass with 0 Checkstyle violations and 0 SpotBugs `IMPROPER_UNICODE` / security findings.
