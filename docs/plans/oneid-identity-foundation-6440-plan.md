# Spec-Only Implementation Plan: Ontario ONE ID Direct Login & Step-Up in CARLOS EMR (Issue #6440)

> [!IMPORTANT]
> **Greenfield Clean-Room & Git-History Isolation Guarantee**:
> - **Pure Standards-Driven Implementation**: Execute this plan in a **fresh, untainted session** (ideally inside a shallow `git clone --depth 1 --branch develop --single-branch` workspace) strictly from [CARLOS issue #6440](https://github.com/carlos-emr/carlos/issues/6440), the authoritative public specifications in Section 1, CARLOS's current `HEAD` working tree, and this specification.
> - **Prohibited Taint Sources (Repo History & External Forks)**: **Do NOT** inspect, fetch, or search any upstream or third-party EMR fork repositories, closed PRs, or pre-baseline `.git` history (`git log -p`, `git log -S`, `git log -G`, `git show <old-sha>`, `git blame`, or `git diff` against commits prior to the branch base SHA), as historical commits contain removed legacy SSO and `GPL-2.0-only` code. For `@since` Javadoc tags on new files, use the implementation date directly rather than running `git log --follow`. Preserve the full session transcript for clean-room provenance verification.
> - **Original Licensing**: All new CARLOS files are original `GPL-2.0-or-later` works using the standard header in [copyright-header-carlos.md](../copyright-header-carlos.md).
> - **Scope Isolation**: Resolves [CARLOS issue #6440](https://github.com/carlos-emr/carlos/issues/6440) — the standalone Ontario-only OpenID Connect (OIDC) identity foundation carved out of [#3983](https://github.com/carlos-emr/carlos/issues/3983) against Ontario Health **ONE ID OpenID Connect Specification v1.6.0**. Both modes (**Direct ONE ID Login** and **Connect ONE ID** post-login step-up) ship **disabled by default** behind independent switches and are hidden outside Ontario billing configurations. Clinical integrations (DHDR, DHIR, eConsult, ONE Access Viewlets, CMS/FHIRcast context synchronization, prescription screens, consent-override reports, and gateway clinical transaction logs) remain out of scope. No component populates legacy HTTP session keys (`oneid_token`, `oneIdEmail`, `delegateOneIdEmail`) or modifies legacy `security.oneIdKey`, `security.oneIdEmail`, or `security.delegateOneIdEmail` bytes.

---

## End-to-End Architecture & State Flows

```mermaid
flowchart TD
    subgraph Launch["1. CSRF-Protected POST Launch"]
        PubIdx["Public /index (Separate Form)"] -->|"POST /oneId/login"| DirLaunch["Direct Login Launch"]
        AuthPref["Signed-In /provider/oneIdAccount"] -->|"POST /oneId/connect or /oneId/linkStart"| AuthLaunch["Step-Up or Link Launch"]
        DirLaunch & AuthLaunch --> Attempt["Persist oneid_auth_attempt + Scoped Lowercase-Hex Correlation Cookie"]
        Attempt -->|"303 See Other (GET)"| OH["Ontario Health /oidc/authorize (PKCE S256 + state + nonce)"]
    end

    subgraph Return["2. Callback & Continuation"]
        OH -->|"GET query (default) or POST form_post"| Cb["Callback Endpoint (/oneId/callback)"]
        Cb -->|"form_post: Stage + 303 GET Continuation (Zero JSESSIONID Touch)"| Cont["Same-Origin Continuation (/oneId/callbackContinue)"]
        Cb -->|"query: Atomic Single-Use Attempt Claim"| Exchange["Token Exchange (private_key_jwt + Pinned HTTPS)"]
        Cont -->|"Recover Lax Cookie + Atomic Claim"| Exchange
        Exchange --> Validate["Strict JSON + Optional JWE + RS256 JWS + Claims + DC_GR_10 jti Replay"]
        Validate --> Quarantine["Quarantine Upstream Tokens Encrypted in oneid_token_cleanup_queue"]
    end

    subgraph Complete["3. Local Policy & Grant Activation"]
        Quarantine -->|"LINK"| Confirm["Link Confirmation (Recent Local Proof + Supervised/Fresh Auth + Outbox Notice)"]
        Quarantine -->|"STEP_UP"| StepUp["Verify Same security_no/provider_no + Issue Scoped Hex Assurance Cookie"]
        Quarantine -->|"DIRECT_LOGIN"| DirectGate["Pending Local Proof (Forced Reset / MFA / PIN / Local Password) + UAO + Facility Gate"]
        StepUp & DirectGate --> ActiveGrant["Atomic Commit: oneid_browser_grant + Strict Audit"]
    end
```

---

## Section 1: Authoritative Primary Public Specifications & Protocol Constants

### 1.1 Primary Public Normative Sources
1. **Ontario Health — ONE ID OpenID Connect Specification v1.6.0** (Approved Jan 16, 2020): [Official Page](https://ontariohealth.ca/digital/standards/connectivity/one-id-open-id-specification.html) | [Direct Official PDF](https://ontariohealth.ca/content/dam/ontariohealth/documents/ds-connectivity-one-id-open-id-connect-specification.pdf)
   - §3.3 (pp. 23–25): Under Authority Of (`UAO`) OID:UPI management & switching.
   - §4.2–4.5 (pp. 43–64): Authorization request/callback, `private_key_jwt` token exchange, token response attributes (`access_token`, `id_token`, conditional `refresh_token`, `token_type`, `expires_in`, Base64-encoded `serviceEntitlements`), and RFC 7009 token revocation (`/oidc/oauth2/token/revoke`).
   - §5.3–5.4 (pp. 68–69): Legacy `/oidc/logout/` and RP-initiated `/oidc/connect/endSession` (`id_token_hint`, `client_id`, `post_logout_redirect_uri`, `state`).
   - §6.1–6.2 (pp. 70–80): Signed JWT access-token and ID-token claims (`iss`, `sub`, `aud`, `azp`, `idp`, `iat`, `exp`, `expires_in`, `nonce`, `at_hash`, `c_hash`, `jti`, `sid`, `uao`, `serviceEntitlements`).
   - §7.1–7.4 (pp. 81–86): Authorization code, client, and JWT error catalogs (`CSV-001`–`CSV-040I`, `UAO-001`–`UAO-020`).
   - §8.1.1.1 (pp. 88–96): Relying Party general responsibilities `DC_GR_1` through `DC_GR_16` (including `DC_GR_2` federated IdP acceptance, `DC_GR_3` UAO enforcement, `DC_GR_10` access-token `jti` replay protection, `DC_GR_11` ID-token validation, `DC_GR_14` single logout semantics, and `DC_GR_16` `'Not Authorized'` entitlement placeholder handling).
   - §9.7 (p. 100), Appendix E (p. 115), Appendix F (p. 116), Appendix G (p. 117): Official environment endpoints, dynamic timestamp-driven expiry guidance, canonical client-assertion `aud` URIs, and endpoint HTTP methods.
2. **Core IETF, OpenID Foundation, NIST & OWASP Standards**:
   - [RFC 6749](https://datatracker.ietf.org/doc/html/rfc6749) (OAuth 2.0), [RFC 7009](https://datatracker.ietf.org/doc/html/rfc7009) (Token Revocation), [RFC 7517](https://datatracker.ietf.org/doc/html/rfc7517) / [RFC 7518](https://datatracker.ietf.org/doc/html/rfc7518) / [RFC 7519](https://datatracker.ietf.org/doc/html/rfc7519) (JWK/JWA/JWT), [RFC 7523](https://datatracker.ietf.org/doc/html/rfc7523) (`private_key_jwt`), [RFC 7636](https://datatracker.ietf.org/doc/html/rfc7636) (PKCE `S256`), [RFC 8725](https://datatracker.ietf.org/doc/html/rfc8725) (JWT BCP), [RFC 9207](https://datatracker.ietf.org/doc/html/rfc9207) (Callback `iss` Parameter), [RFC 9700](https://datatracker.ietf.org/doc/html/rfc9700) (OAuth 2.0 Security BCP), [OpenID Connect Core 1.0](https://openid.net/specs/openid-connect-core-1_0.html), [OIDC RP-Initiated Logout 1.0](https://openid.net/specs/openid-connect-rpinitiated-1_0.html), [OIDC Back-Channel Logout 1.0](https://openid.net/specs/openid-connect-backchannel-1_0.html), NIST SP 800-63B/63C, and OWASP ASVS 5.0.

### 1.2 Official Ontario Health v1.6.0 Environment & Client Assertion Constants (§9.7 & Appendix E–G)

| Environment | Origin Trust Tier | Authorize & Token Paths (§9.7, p. 100) | Canonical `private_key_jwt` `aud` URI (Appendix F, p. 116) |
|---|---|---|---|
| `PROD` | Default allowed | `https://login.oneidfederation.ehealthontario.ca/oidc/{authorize,access_token}` | `https://login.oneidfederation.ehealthontario.ca/sso/oauth2/realms/root/realms/idaasoidc/access_token` |
| `PST` | Default allowed | `https://login.pst.oneidfederation.ehealthontario.ca/oidc/{authorize,access_token}` | `https://login.pst.oneidfederation.ehealthontario.ca/sso/oauth2/realms/root/realms/idaaspstoidc/access_token` |
| `PPE` | Server-file opt-in only | `https://login.ppe.oneidfederation.ehealthontario.ca:3443/oidc/{authorize,access_token}` | `https://login.ppe.oneidfederation.ehealthontario.ca:3443/sso/oauth2/realms/root/realms/idaasppeoidc/access_token` |
| `QA` | Server-file opt-in only | `https://login.qa.oneidfederation.ehealthontario.ca:2443/oidc/{authorize,access_token}` | `https://login.qa.oneidfederation.ehealthontario.ca:2443/sso/oauth2/realms/root/realms/idaasqaoidc/access_token` |
| `DEV` | Server-file opt-in only | `https://login.dev.oneidfederation.ehealthontario.ca:1443/oidc/{authorize,access_token}` | `https://login.dev.oneidfederation.ehealthontario.ca:1443/sso/oauth2/realms/root/realms/idaasdevoidc/access_token` |

- **Dynamic Token Expiry Rule (Appendix E, p. 115)**: Nominal reference windows are `5m` (Authorization Code), `10m` (Access Token), `45m` (Refresh Token), and `60m` (ID Token), but Appendix E mandates deriving timeout bounds dynamically from validated token timestamps (`exp` / `iat` / `expires_in`) rather than hardcoding fixed durations.
- **Allowlisted Error Families (§7.1–7.3, pp. 81–85)**: Map known Ontario error codes (`CSV-001`, `CSV-002`, `CSV-006A`, `CSV-011A`, `CSV-012A`, `CSV-014A`, `CSV-019A`, `UAO-001`–`UAO-020`, `CSV-004C`–`CSV-019C`, `CSV-003I`–`CSV-040I`) and standard OAuth 2.0 error codes (`access_denied`, `invalid_request`, `unauthorized_client`, `unsupported_response_type`, `invalid_scope`, `server_error`, `temporarily_unavailable`) to localized CARLOS messages without ever reflecting untrusted broker error text.

---

## Section 2: Key CARLOS Codebase Findings Addressed by This Plan

1. **Guarded Primary Session Completion ([Login2Action.java](../../src/main/java/io/github/carlos_emr/carlos/login/Login2Action.java))**:
   - Today, `populateAuthenticatedSession` registers the new `HttpSession` in `UserSessionManager` and sets `"user"` *before* loading `ProviderPreference`, CAISI properties, `Provider`, `facilityIds`, `Facility`, and `LoggedInInfo`; a mid-way DAO exception writes the `"log in"` audit entry and rethrows *without* invalidating or unregistering the half-built session.
   - **Resolution**: Extract a shared `PrimarySessionCompletionService` used by both native password/MFA login and Direct ONE ID Login that pre-loads all post-auth records and commits durable grant/audit rows *before* publishing `"user"` or registering in `UserSessionManager`, while always cleaning up failed new sessions on pre-activation exceptions.
2. **First-Visit CSRF vs. Cross-Site `form_post` Session & Struts `7.4.0` Stack Safety**:
   - [index.jsp](../../src/main/webapp/WEB-INF/jsp/login/index.jsp) declares `session="false"` (`/` and `/index` forward directly via `RootEntryRedirectFilter` before CSRFGuard runs), while [struts.xml](../../src/main/webapp/WEB-INF/classes/struts.xml) pins `carlosDefaultStack` and `carlosBasicStack` verbatim via `StrutsGlobalConfigUnitTest` (so `struts.xml` must remain untouched), `i18n` (`request_locale`) can call `getSession(true)`, and Struts `7.4.0` drops action parameters unless setters declare explicit parameter annotations.
   - **Resolution**: Pre-bootstrap a `300s` pre-auth CSRF session at the top of `index.jsp` **before any HTML output is flushed** *only* when Direct ONE ID Login is active on Ontario (and CDS hold is inactive), render a separate `POST /oneId/login` form outside `loginForm`, map `/oneId/*` routes in [struts-integration.xml](../../src/main/webapp/WEB-INF/classes/struts-integration.xml) using `carlosBasicStack` on cross-site/passive endpoints, and wrap `POST /oneId/callback`, `POST /oneId/backchannelLogout`, and `GET /oneId/logoutReturn` in a request wrapper that forbids `getSession(true)`.
3. **Filter-Chain Split Across `LoginFilter`, `CdsImportMaintenanceFilter`, `CdsJdbcAdmissionGuard` & `/ws/*`**:
   - `/ws/` is in `LoginFilter.EXEMPT_URLS` ([LoginFilter.java](../../src/main/java/io/github/carlos_emr/carlos/sec/LoginFilter.java)), [CdsJdbcAdmissionGuard.java](../../src/main/java/io/github/carlos_emr/carlos/demographic/cdsimport/support/CdsJdbcAdmissionGuard.java) blocks non-`AUTH_READ`/`AUTH_WRITE` SQL during CDS maintenance/holds, and [web.xml](../../src/main/webapp/WEB-INF/web.xml) `DbConnectionFilter` forbids holding DB transactions across `chain.doFilter`.
   - **Resolution**: Split request-boundary duties into `OneIdProtocolBoundaryFilter` (*before* `LoginFilter`, zero SQL, stripping legacy token/MFA/SAML/locale params and forbidding session creation on cross-site/passive routes) and `OneIdGrantEnforcementFilter` (*after* [CdsImportMaintenanceFilter.java](../../src/main/java/io/github/carlos_emr/carlos/demographic/cdsimport/web/CdsImportMaintenanceFilter.java), *before* `UserActivityFilter`, Struts, and `/ws/*`, revalidating durable grants in a bounded pre-chain transaction with zero SQL on ordinary password sessions).
4. **Full Repository & CI Contract Coverage**:
   - Satisfies `StrutsGlobalConfigUnitTest`, `ClinicalProseWafExclusionRegressionTest`, `RequestBoundaryFilterOrderIntegrationTest`, `LogoutBroadcastFilterUnitTest`, `MigrationColumnListContractUnitTest`, `DevcontainerSecurityMigrationReapplyRegressionTest`, `flyway-merge-order.txt`, `schema-contract.py`, `verify-cds-export-source-catalogue.py`, `QueryByExampleReportingClassificationUnitTest`, `MutatorActionGetRejectionContractUnitTest`, `ContainerApiPackagingUnitTest`, `check-encoder-null-safety.sh`, `validate_struts_actions.sh`, 5-locale `i18n-validation-workflow.yml`, `bdd-test-naming.yml`, `check-clinical-policy.py`, and `playwright-suite.json`.

---

## Stage 1: Registration Profile, Dependencies & Local Privileges

### 1.1 Dependencies, Lockfile & Attribution
- Add a single maintained JOSE library to [pom.xml](../../pom.xml): `com.nimbusds:nimbus-jose-jwt` (`10.11`, Apache-2.0, zero external runtime transitive dependencies, incorporating fixes for `CVE-2025-53864` and `CVE-2023-52428`).
- Verify Maven Enforcer rules, regenerate [dependencies-lock.json](../../dependencies-lock.json), verify [ContainerApiPackagingUnitTest.java](../../src/test/java/io/github/carlos_emr/carlos/app/ContainerApiPackagingUnitTest.java), and add Apache-2.0 attribution in [NOTICE.md](../../NOTICE.md).

### 1.2 Sanctioned Package & Layer Architecture
Place all new ONE ID components under `io.github.carlos_emr.carlos.integration.oneid` adhering strictly to [layer-names.md](../architecture/layer-names.md):
- Constructor injection, injectable `java.time.Clock` across all time/expiry/replay checks, single-entity `@Repository` DAOs registered in [spring_jpa.xml](../../src/main/resources/spring_jpa.xml) and test `persistence.xml`, zero cross-DAO dependencies, and zero banned suffixes (`*Manager`, `*Helper`, `*Utils`, `*Prep`, `*Bean`, `*Handler`).
- Unannotated per-request Struts2 `*2Action` controllers (never singleton `@Component` beans under `struts.objectFactory=spring`), with explicit scalar request-parameter binding annotations (`depth = 0`) required by Struts `7.4.0`.
- Clean subpackages (`config`, `crypto`, `model`, `dao`, `protocol`, `service`, `session`, `audit`, `web`, `assembler`, `viewmodel`, `command`, `dto`) documented via `package-info.java`.

### 1.3 Server-Pinned Trust Roots & Versioned Onboarding Profile (`docs/oneid-identity-profile.md`)
- **Immutable Server-Owned Trust Roots**:
  - Read deployment ID, allowed Ontario Health federation origins (§1.2), private keystore directory, optional keyring file path, and canonical public base URL exclusively from server-owned configuration files outside the web root — **never** from browser-editable database settings.
  - Default allowed origins permit only `PROD` and `PST`; `PPE`, `QA`, and `DEV` require explicit server-file opt-in.
- **Versioned Registration Profile**:
  - Model deployment ID, environment code, issuer URI, optional discovery URI, JWKS URI, authorization URI, token URI, revocation URI, end-session URI (Spec §5.4 `/oidc/connect/endSession` default; legacy §5.3 optional), exact callback URI, exact post-logout return URI, optional inbound Back-Channel Logout 1.0 switch (`false` default, Spec `DC_GR_14`), end-session `state` toggle, `clientId`, canonical RFC 7523 client-assertion audience (Spec Appendix F — validated independently from wire `tokenUrl`), revocation assertion audience, response mode (`QUERY` default or `FORM_POST`), approved identity scopes (`openid` mandatory; clinical FHIR/CMS/`toolbar`/`azs` scopes rejected in `#6440`), allowed co-audiences, upstream federated IdP policy (`ANY_FEDERATION_IDP` default per Spec `DC_GR_2`), client signing key alias, optional public client JWKS toggle, JWE mode (`NONE` or `REQUIRED` with approved `RSA-OAEP`/`RSA-OAEP-256` and `A256GCM`/`A128CBC-HS256` + decryption key alias), optional dedicated mTLS keystore/alias, authority mode (`LOCAL_AUTHORIZATION` or `FEDERATION_ENTITLEMENT`), UAO selection source (`BROKER` or `RP_PICKER`), `auth_time` trust flag (`false` default under v1.6 until Ontario Health onboarding confirms semantics), max fresh-auth age, permitted `acr`/`amr` values, access-token replay mode (`JWT_JTI` default; `OPAQUE` refused activation until an onboarding replay contract is recorded), bounded grant idle and absolute lifetimes, clock skew (`<= 60s`), `provisionalFields` set, and clinic + Ontario Health Service Desk support contacts.
  - Document in `docs/oneid-identity-profile.md` which fields are fixed by Spec v1.6.0 versus clinic-specific Ontario Health onboarding deliverables that must be confirmed and cleared from `provisionalFields` before profile activation is allowed.

### 1.4 Four Distinct Server-Enforced Privileges & Off-State Contract
Enforce four non-inheriting security objects via `SecurityInfoManager.hasPrivilege`:
1. `_oneid.use`: Clinician self-service linking, step-up ("Connect ONE ID"), direct login eligibility, UAO selection/switching, and self-disconnect/unlink — seeded **only** to clinical roles (`doctor`, `nurse`, `locum`, `psychiatrist`), **never** `admin`.
2. `_admin.oneid.config`: View/edit configuration drafts, upload dedicated keystores, run validation, activate/deactivate profiles, manage local UAO authority rows, and toggle `directLoginEnabled` / `stepUpEnabled` — seeded to `admin`.
3. `_admin.oneid.audit`: Read-only access to redacted ONE ID security audit events, operational metrics, token cleanup queue health, and notification outbox status — seeded to `admin`.
4. `_admin.oneid.recovery`: Supervised enrollment verification, designated emergency account-link revocation on lost Ontario credentials (mandatory reason, actor `security_no`, strict audit, and outbox notice), and exhausted-notification retry — unseeded to generic roles by default while keeping native local password/MFA recovery ([SecurityUpdate2Action.java](../../src/main/java/io/github/carlos_emr/carlos/admin/web/SecurityUpdate2Action.java), [MfaActions2Action.java](../../src/main/java/io/github/carlos_emr/carlos/security/MfaActions2Action.java)) completely independent of ONE ID.
- **Controlled Off/Unconfigured State**: Outside Ontario billing region, or whenever the profile is not `ACTIVE` or the corresponding mode switch is disabled, hide end-user login/step-up UI controls (keeping admin configuration reachable on Ontario to `_admin.oneid.config`) and return controlled `no-store` unavailable responses (`404` outside Ontario; `503` / localized status view on Ontario) across `/oneId/*` with zero database writes and zero outbound network calls.

---

## Stage 2: Database Migration, Byte-Exact Ownership & Authenticated Encryption

### 2.1 Ontario Flyway Migration & Repository Schema Contracts
Create the Ontario-only Flyway migration under `database/mysql/migration/on/` (selecting the next globally free `V1.0.N` version above all merged migrations in [flyway-merge-order.txt](../../scripts/flyway-merge-order.txt)) without altering `security` or `provider` tables (keeping [SecurityEditVersion.java](../../src/main/java/io/github/carlos_emr/carlos/admin/web/SecurityEditVersion.java) and `o19map_schema.json` 100% invariant):

| Table Name | Primary Responsibility & Key Integrity Constraints |
|---|---|
| `oneid_profile_config` | Singleton-per-deployment active + draft profile JSON, encrypted secret references, optimistic version counter, `profile_generation`, and independent `direct_login_enabled` / `step_up_enabled` switches + mode generations |
| `oneid_security_epoch` | Per-`security_no` monotonic `account_generation` and mode generations + verified notification contact / supervised-channel metadata; **no `ON DELETE CASCADE` FK** so deleting a `security` row can never reset generations to `1` |
| `oneid_account_link` | Active 1-to-1 bindings only: byte-exact `VARBINARY(64)` `deployment_id` and `VARBINARY(512)` `issuer_exact` / `subject_exact` (preserving case and trailing ASCII spaces unlike MariaDB `PAD SPACE` collations, plus post-lookup constant-time byte equality), `security_no`, `expected_provider_no`, `link_generation`, unique constraints on `(deployment_id, issuer_exact, subject_exact)` and `(deployment_id, security_no)`, and `ON DELETE CASCADE` to `security` |
| `oneid_account_link_history` | Append-only retained link creation & revocation evidence (no FK to `security`, surviving `SecurityDelete2Action`), enabling repeated unlink/relink cycles without active uniqueness collisions |
| `oneid_auth_attempt` | Short-lived single-use OIDC launch & `form_post` continuation records storing `SHA-256` hashes of correlation/state/continuation/IP values, bound `flow_type`, `intended_security_no`, `intended_provider_no`, `profile_generation`, expected `issuer`/`clientId`, enum return destination, and contextual-encrypted PKCE `code_verifier`, `nonce`, and staged callback/link claims |
| `oneid_browser_grant` | Browser-scoped authorization grants storing `SHA-256` grant & step-up assurance cookie hashes, `flow_mode`, `status`, `security_no`, `expected_provider_no`, `link_generation`, `account_generation`, `profile_generation`, `mode_generation`, optional byte-exact `broker_sid_exact`, bound UAO UPI & friendly name, encrypted verified entitlements, and `broker_iat` / `broker_auth_time` / `idle_expires_at` / `absolute_expires_at` / `broker_expires_at` (never storing raw `JSESSIONID`, passwords, PINs, OTPs, or bearer tokens) |
| `oneid_consumed_token_jti` | Cross-node atomic replay registry with unique constraint on `(issuer_exact, token_use, jti_exact)` enforcing `DC_GR_10` access-token replay prevention and optional inbound `logout_token` replay prevention |
| `oneid_token_cleanup_queue` | Quarantined upstream credentials bound to the issuing profile's pinned revocation/end-session URLs, `clientId`, assertion audience, and signing key alias, holding contextual-encrypted `access_token`, optional unrequested `refresh_token`, and **exact original wire `id_token`** (outer JWE when encrypted, signed JWS otherwise — retained through `grant.absolute_expires_at` for Spec §5.4.2 `id_token_hint` logout), plus one-use `logout_state_sha256` and retry backoff state |
| `oneid_uao_authority` | Local provider UAO assignments (`provider_no`, byte-exact `uao_upi_exact`, friendly name, type, default/active flags) for `LOCAL_AUTHORIZATION` + `RP_PICKER` deployments |
| `oneid_security_audit` | Structured, PHI-free, secret-free ONE ID audit rows indexed by `(event_time, id)`, `(security_no, event_time)`, and `support_ref` |
| `oneid_notification_outbox` | Transactional account-holder security notices with `idempotency_key`, contextual-encrypted recipient/payload, retry counters, and delivery status |

- **Mandatory Schema & Reporting Companions**:
  - Seed the 4 security objects and default role grants idempotently using explicit column lists and `WHERE NOT EXISTS` (`MigrationColumnListContractUnitTest` & `DevcontainerSecurityMigrationReapplyRegressionTest`).
  - Update [flyway-merge-order.txt](../../scripts/flyway-merge-order.txt), migration READMEs, and regenerate [on.json](../../database/mysql/schema-contract/on.json) via `scripts/schema-contract.py` against MariaDB 11.8.8 (`innodb_page_size=32768`).
  - Classify all 11 `oneid_*` tables as `OPERATIONAL` in [source-catalogue.json](../../src/main/resources/cds-export/source-catalogue.json) and refresh contract hashes via `scripts/verify-cds-export-source-catalogue.py --refresh-contract-hashes`.
  - Classify all 11 `oneid_*` tables as `restricted` in [carlos_report_grants.sql](../../src/main/resources/db/reporting/carlos_report_grants.sql) and add them to `SECURITY_SENSITIVE_TABLES` in [QueryByExampleSqlValidator.java](../../src/main/java/io/github/carlos_emr/carlos/report/data/QueryByExampleSqlValidator.java).
  - Provide lazy `OneIdSchemaReadinessVerifier` so BC deployments and `carlos.flyway.onBoot=off` deployments boot normally without querying `oneid_*` tables, failing closed with an operator diagnostic if activation is attempted prior to migration.

### 2.2 Contextual Authenticated Encryption, Keyring & Startup Key-Loss Census
- **Contextual Envelope (`{ONEID1}`)**:
  - Follow [OutboundEmailArchiveEnvelope.java](../../src/main/java/io/github/carlos_emr/carlos/email/archive/OutboundEmailArchiveEnvelope.java): serialize `{ONEID1}` wrapping binary magic bytes, format version, algorithm (`AES-256-GCM`), 4-byte `keyId`, 12-byte CSPRNG nonce, ciphertext, and 16-byte authentication tag.
  - Bind canonical length-prefixed context `(deploymentId, tableName, ownerScopeId, fieldName, purpose)` as **AES-GCM Associated Authenticated Data (AAD)** and verify an inner context header after decryption. Fail closed on blank, unmarked plaintext, legacy `{ENC}` strings, swapped rows/columns/accounts/grants, unknown `keyId`, or invalid GCM tags without altering existing `{ENC}` usages elsewhere in CARLOS.
  - Support numbered 256-bit keys from a `PathValidationUtils`-validated service-owned keyring file outside the web root (retaining prior keys by `keyId` for rotation and backup restore drills) or key `1` derived via HKDF-SHA256 from `encryption.util.secret.key` when no external keyring file is configured.
- **Startup Key-Loss Protection ([EncryptedDataCountLoader.java](../../src/main/java/io/github/carlos_emr/carlos/login/EncryptedDataCountLoader.java))**:
  - Register `ONEID_CREDENTIALS` probes across all `{ONEID1}` columns so missing tables on BC or pre-migration Ontario schemas count cleanly as empty (`42S02`/`42S04`/`42S22`), while permission/IO errors mark the census incomplete and prevent `Startup` from auto-generating a replacement key that would orphan encrypted ONE ID data.
- **Legacy `security.oneIdKey` / `oneIdEmail` / `delegateOneIdEmail` Isolation**:
  - Surface a read-only readiness inventory of pre-existing non-empty legacy `security` values, duplicates, shared `provider_no` accounts, and orphaned `security` rows on the admin readiness screen — **never** auto-trusting or migrating legacy SAML/email strings into `oneid_account_link`, and never touching legacy `security` columns so [SubmittingPractitioner.java](../../src/main/java/io/github/carlos_emr/carlos/integration/fhir/model/SubmittingPractitioner.java) remains completely unaffected.

---

## Stage 3: Guarded Shared Native Primary-Session Completion

### 3.1 Closing Pre-Activation Failure Gaps in [Login2Action.java](../../src/main/java/io/github/carlos_emr/carlos/login/Login2Action.java)
Extract a shared `PrimarySessionCompletionService` invoked by both native password/MFA sign-in and Direct ONE ID Login:
1. **Pre-Load Before Session Publication**: Load all required post-authentication records (`ProviderPreference`, CAISI program properties, active `Provider`, `facilityIds`, and single/default `Facility`) and commit durable ONE ID grant activation + strict audit rows **before** setting `"user"` on `HttpSession` or registering the session in `UserSessionManager`.
2. **Atomic Session Activation**: Rotate `HttpSession` (preserving only pre-existing server-side OAuth 1 request-token authorization nonces), hold `SessionConstants.PENDING_PRIMARY_COMPLETION` across attribute population, publish `"user"`, `ONEID_PRIMARY_GRANT_HANDLE` (for Direct ONE ID sessions), and `LoggedInInfo` (or `PENDING_FACILITY_SELECTION` redirecting to `/select_facility` when multiple facilities apply, where [SelectFacility2Action.java](../../src/main/java/io/github/carlos_emr/carlos/login/gate/SelectFacility2Action.java) promotes the grant from `PENDING_FACILITY` to `ACTIVE` and records completion audit once on `POST`), register in `UserSessionManager`, and clear `PENDING_PRIMARY_COMPLETION`.
3. **Compensating Failure Cleanup**: On any pre-activation failure, preserve CARLOS's native suppressed-audit and `"patientIntake"` contracts ([Login2ActionForcedPasswordResetUnitTest.java](../../src/test/java/io/github/carlos_emr/carlos/login/Login2ActionForcedPasswordResetUnitTest.java)) while **always** invalidating and unregistering the failed new `HttpSession`, marking any staged ONE ID grant `REVOKED`, and scheduling immediate back-channel revocation of quarantined upstream tokens.

---

## Stage 4: Browser Entry Points, Correlation Cookies & Authorization Transactions

### 4.1 Extensionless Route Surface in [struts-integration.xml](../../src/main/webapp/WEB-INF/classes/struts-integration.xml)
Keep [struts.xml](../../src/main/webapp/WEB-INF/classes/struts.xml) **100% untouched** (`StrutsGlobalConfigUnitTest`). Map dedicated extensionless routes in `struts-integration.xml`, enforce `POST` (`405` + `Allow: POST`) on all mutators, and register every new action in [MutatorActionGetRejectionContractUnitTest.java](../../src/test/java/io/github/carlos_emr/carlos/app/contract/MutatorActionGetRejectionContractUnitTest.java) and [HttpMethodGuardFilter.java](../../src/main/java/io/github/carlos_emr/carlos/app/HttpMethodGuardFilter.java):
- **Public / Pre-Auth / Protocol Routes**: `POST /oneId/login` (anonymous CSRF-protected direct launch), `GET|POST /oneId/callback` (`carlosBasicStack` + `%servletContext%/oneId/callback` CSRF exemption for cross-site `form_post` + zero-session wrapper on `POST`), `GET /oneId/callbackContinue` (top-level same-origin `GET` continuation), `GET|POST /oneId/directChallenge` (pending local proof), `GET|POST /oneId/uaoSelect` (read-only `GET` picker, CSRF-protected `POST` binding), `GET /oneId/logoutReturn` (strictly passive `session=false` post-logout status), `POST /oneId/backchannelLogout` (optional OIDC Back-Channel Logout 1.0 when enabled), `GET /oneId/jwks` (public client JWKS only when `publishClientJwks=true`), and `GET /oneId/status` (localized read-only failure/recovery view with zero third-party subresources).
- **Authenticated Clinician & Admin Routes**: `POST /oneId/connect`, `POST /oneId/linkStart`, `GET|POST /oneId/linkConfirm`, `POST /oneId/disconnect`, `POST /oneId/unlink`, `GET|POST /provider/oneIdAccount`, `GET|POST /admin/oneId/settings` (including multipart `uploadRejected.jsp` mapping), `GET /admin/oneId/audit`, `GET|POST /admin/oneId/recovery`, and `GET|POST /admin/oneId/uao`.

### 4.2 Pre-Flush First-Visit CSRF, Hex Correlation Cookies & `form_post` Continuation
1. **Separate Login Form & Pre-Flush CSRF on [index.jsp](../../src/main/webapp/WEB-INF/jsp/login/index.jsp)**:
   - Leave native `loginForm` untouched. When Direct ONE ID Login is disabled, outside Ontario, before startup readiness, or during an active CDS maintenance/chart hold ([CdsJdbcAdmissionGuard.java](../../src/main/java/io/github/carlos_emr/carlos/demographic/cdsimport/support/CdsJdbcAdmissionGuard.java)), `index.jsp` creates **zero** sessions and runs **zero** SQL.
   - Only when Direct ONE ID Login is active on Ontario (and CDS hold is inactive), bootstrap a `300s` pre-auth `HttpSession` and master CSRF token **before any HTML output is written** (so `Set-Cookie: JSESSIONID` is never dropped after buffer flush) and render a separate `POST /oneId/login` form outside `loginForm`.
2. **CSPRNG Launch Material & ModSecurity-Safe Correlation Cookie**:
   - Mint independent 256-bit CSPRNG `state`, `nonce`, PKCE `code_verifier` (`S256` `code_challenge`), and `browserBindingSecret`; persist single-use `oneid_auth_attempt` (`300s` TTL, bounded per IP and per `security_no`) fixing flow type, intended account/provider, `profile_generation`, expected `issuer`/`clientId`, and enum return destination (`303 See Other` with `Cache-Control: no-store` and `Referrer-Policy: no-referrer`).
   - Emit host-only per-attempt correlation cookie `CARLOS_ONEID_CORR_<deployHex16>_<attemptHex8>` formatted **exclusively in lowercase hexadecimal (`[0-9a-f.]`)** (incapable of matching SQLi/XSS word patterns in ModSecurity CRS) with `Path=<contextPath>/oneId`, `Secure`, `HttpOnly`, `Max-Age=300`, `SameSite=Lax` for `QUERY` or `SameSite=None` for `FORM_POST` (supporting concurrent browser tabs without cookie collision).
3. **Callback Verification & Zero-Session `form_post` Recovery**:
   - Enforce exact registered HTTP method, single-occurrence query/body parameters, `<= 16 KiB` size cap, valid UTF-8, absence of duplicate security cookies, and RFC 9207 / Ontario Spec §4.2.3 byte-exact `iss` and `client_id` validation **prior** to token exchange. Map broker `error` responses strictly through the allowlisted Ontario error catalog (§1.2).
   - Under `FORM_POST`, validate `Origin`, `Sec-Fetch-Mode: navigate`, `Sec-Fetch-Dest: document`, and `application/x-www-form-urlencoded`, verify correlation cookie + `state` **without touching `HttpSession`** (`SessionCreationForbiddenRequestWrapper` active so `SameSite=Lax` `JSESSIONID` is never replaced), stage encrypted callback parameters with a one-use hex continuation token, and return `303 See Other` to `GET /oneId/callbackContinue` where the browser sends the original `SameSite=Lax` `JSESSIONID` alongside the correlation cookie.
   - Claim the attempt atomically across cluster nodes via a single conditional `UPDATE` (`rowsUpdated == 1`).

---

## Stage 5: Broker Trust, Outbound Transport & Token Validation

### 5.1 Pinned Outbound HTTPS Transport
Follow [PatientPortalHttpClientExchange.java](../../src/main/java/io/github/carlos_emr/carlos/integration/patientportal/PatientPortalHttpClientExchange.java) and [ValidatedHttpEndpoint.java](../../src/main/java/io/github/carlos_emr/carlos/utility/ValidatedHttpEndpoint.java):
- Verify every outbound URI against server-owned `OneIdDeploymentTrustRoots` (exact `https` scheme, registered host/port/path, no userinfo/query/fragment/traversal), resolve public non-loopback/non-link-local IPs (zero production system-property loopback bypasses; tests inject a test-only resolver + test CA), and pin resolved `InetAddress` entries on the TLS socket connection.
- Enforce TLS 1.2/1.3 with strict hostname verification, optional dedicated mTLS client certificate, disabled redirects, disabled automatic retries, disabled cookie storage, bounded concurrency semaphores (16 concurrent token exchanges; 1 single-flight JWKS refresh), finite connect/read/wall-clock timeouts (`5s`/`10s`/`12s`), `64 KiB` capped UTF-8 body reads, strict duplicate-key-rejecting JSON parsing (max depth `16`), and suppressed wire/header debug logging.

### 5.2 `private_key_jwt` Exchange & Timeout Non-Retry Rule
- Sign a fresh single-use RS256 client assertion (`RSA >= 2048`, `kid` set, `iss = sub = clientId`, `aud = canonicalAssertionAudience` per Spec Appendix F in §1.2, `exp = iat + 60`, 256-bit `jti`) for each token or revocation call.
- **Ambiguous Socket Timeout Rule**: Once request bytes leave for `tokenUrl`, any socket timeout or connection reset transitions the attempt to `EXCHANGE_UNKNOWN`, audits `UNKNOWN_REMOTE_OUTCOME` with a support reference, **never** retries or replays the single-use `code`, and requires a fresh user-initiated launch.
- Require exact HTTP `200`, `application/json`, non-empty `id_token` and `access_token`, case-insensitive `"Bearer"` `token_type`, positive bounded `expires_in`, no `error` attribute, and returned `scope` subset-matched against `approvedScopes`. Derive `broker_expires_at` dynamically from verified token timestamps (`min(idToken.exp, now + expiresIn, now + maxGrantLifetimeSeconds)` per Spec Appendix E).

### 5.3 JWE/JWS Verification, JWKS Caching & Ontario Claim/Replay Rules
1. **Registered JWE Envelope Policy**: Enforce 5-part JWE when `jweMode == REQUIRED` and reject 5-part tokens when `NONE` (preventing JWE downgrade/confusion); allow only registered asymmetric `RSA-OAEP`/`RSA-OAEP-256` and authenticated `A256GCM`/`A128CBC-HS256`, require inner `cty=JWT` signed JWS, and preserve the **exact outer wire `id_token`** in `oneid_token_cleanup_queue` for end-session `id_token_hint`.
2. **Strict JOSE & JWKS Validation**: Reject duplicate JOSE header or payload JSON keys before claim evaluation; require `alg == "RS256"`, forbid `"none"`, `HS*`, embedded key headers (`jwk`, `jku`, `x5u`, `x5c`), and unknown `crit` headers; enforce mutually exclusive token-type checks so an `access_token`, `refresh_token`, or `logout_token` can never pass as an `id_token`. Cache JWKS per `(profileGeneration, issuer, jwksUrl)` (`1h` TTL, single-flight unknown-`kid` refresh with `60s` minimum interval), requiring `RSA >= 2048`, compatible `use`/`key_ops`, and rejecting duplicate `kid` entries.
3. **Ontario Claim & `DC_GR_10` Replay Enforcement**:
   - **ID Token**: Byte-exact `iss == profile.issuer`; byte-exact non-empty `sub` (`<= 512` UTF-8 bytes, never trimmed/case-folded); `aud` contains `profile.clientId` with any extra audiences inside `allowedCoAudiences`; mandatory `azp == profile.clientId`; mandatory non-blank `idp` satisfying `upstreamIdpPolicy` (`DC_GR_2`); valid `iat`/`exp`/`nbf` within bounded lifetime and skew; constant-time `nonce` match; `at_hash` and `c_hash` verification when present; optional byte-exact `sid` capture.
   - **Access Token (`DC_GR_10`)**: Verify RS256 signature, `iss`, `sub` matching ID token `sub`, `azp == profile.clientId`, `iat`/`exp`, and non-empty `jti`, then **atomically insert `(issuer_exact, 'ACCESS', jti_exact)` into `oneid_consumed_token_jti`** (rejecting duplicate `jti` immediately as replay). Quarantine any unrequested `refresh_token` immediately for revocation and keep it unusable.

---

## Stage 6: Account Linking, Direct Login, Step-Up & UAO Selection

### 6.1 First-Time Account Linking
- Starts exclusively from a fully authenticated local CARLOS session (`"user"`, facility confirmed, active `Security` & `Provider`, `_oneid.use` `w`) with **recent local credential re-authentication** (`<= 5 minutes` password + MFA/PIN if enabled).
- **Ambient Shared-Workstation SSO Protection & Verified Contact**:
  - Stage verified `(issuer, sub)` encrypted on `oneid_auth_attempt` (`5m` TTL) without creating a link yet.
  - Because Ontario v1.6 omits `prompt=login`, require **either** trusted fresh `auth_time` (`authTimeTrusted == true` within `maxFreshAuthAgeSeconds` and permitted `acr`/`amr`) **or** supervised enrollment verification by a `_admin.oneid.recovery` operator, plus a verified notification email in `oneid_security_epoch` (or recorded supervised channel reference).
  - Render an explicit CSRF + `FormSubmissionGuard` **Confirm / Cancel** view showing local `user_name`/provider name and redacted subject fingerprint; commit `SecurityDao.findForUpdate` re-verification, `oneid_account_link` insert (clean `409` generic refusal on race), `link_generation` increment, `oneid_account_link_history`, `oneid_security_audit`, `LogAction.addLogStrict`, and `oneid_notification_outbox` **in a single database transaction**.
  - Never auto-match by email, name, `NameID`, or `provider_no`, and never auto-create local accounts; unlinked subjects at Direct Login receive generic enrollment instructions without staging `sub` on `index.jsp`.

### 6.2 Direct ONE ID Login & Native Local Policy Parity
1. Resolve active `oneid_account_link` by exact `(deploymentId, issuerBytes, subjectBytes)` + constant-time byte check; verify `security.providerNo == link.expectedProviderNo`, local IP/account lockout (`LoginCheckLogin` + `OneIdRateLimiter`), account expiry, active `Provider`, active roles, and `_oneid.use` `r`.
2. Rotate to a `300s` pre-auth `HttpSession` (carrying **no** `"user"` attribute) backed by `oneid_browser_grant` (`PENDING_LOCAL_PROOF`) and enforce full native local policy before chart access:
   - Mandatory forced password reset when `forcePasswordReset` applies;
   - Native MFA (including QR enrollment when un-enrolled, `TotpWindow`, `MfaUsedCodeCache` replay guard, and 5-attempt lockout) and native LAN/WAN PIN rules;
   - Local CARLOS password verification on shared/unclassified workstations whenever neither MFA nor required PIN applies (unless registration explicitly attests fresh phishing-resistant `auth_time` + `acr`/`amr`), never resetting failure counters on broker arrival or synthesizing credentials.
3. Resolve UAO/entitlements (`PENDING_LOCAL_PROOF -> PENDING_UAO`) **before** invoking `PrimarySessionCompletionService`, so multi-facility clinicians subsequently enter `/select_facility` cleanly with zero filter-gate conflict.

### 6.3 Connect ONE ID Step-Up (Post-Login Supplement)
- Requires a fully active local session (`"user"`, facility confirmed), `_oneid.use` `r`, and an active `oneid_account_link` bound to **this exact `security_no` and `provider_no`** (rejecting another clinician's ONE ID without disturbing the local session and revoking its returned tokens immediately).
- **Preserves Existing `JSESSIONID`**: Keeps `HttpSession.getId()` unchanged so `CasemgmtNoteLock` encounter locks, `EFormRenderApprovalService` staged fax/PDF approvals, `EmailComposeSubmissionStateService` drafts, and multi-tab CSRF tokens remain unbroken.
- **Dual-Proof Hex Assurance Cookie**: Issues host-only lowercase-hex cookie `CARLOS_ONEID_ASSURANCE_<deployHex16>` (`Path=<contextPath>; Secure; HttpOnly; SameSite=Lax`), storing only `SHA-256` on `oneid_browser_grant` (`STEP_UP_SUPPLEMENT`) and requiring **both** the live `HttpSession` and the matching assurance cookie on every ONE ID-gated operation. Labels the control **"Connect ONE ID"** (never claiming MFA/fresh-reauth assurance unless verified `auth_time`/`acr`/`amr` is present and trusted).

### 6.4 Under Authority Of (UAO) & Entitlement Resolution (`DC_GR_3`, `DC_GR_16`)
- **`LOCAL_AUTHORIZATION` mode**: Ignore Ontario's literal `'Not Authorized'` placeholder (`DC_GR_16`) and enforce `_oneid.use` + local `oneid_uao_authority` rows; under `RP_PICKER`, **deny the grant if 0 active UAOs exist** (never falling through with a null UAO) and require CSRF-protected `POST /oneId/uaoSelect` (`GET` is strictly read-only) re-verifying active eligibility under lock before binding `(selected_uao_upi, selected_uao_name)`.
- **`FEDERATION_ENTITLEMENT` mode**: Decode Base64 `serviceEntitlements` (`{type, id, friendName}` array per Spec §4.3.5) with strict UTF-8/JSON validation, reject `'Not Authorized'` or malformed payloads, restrict broker/picker UAO strictly to verified federation entitlements, and never synthesize entitlements from CARLOS `Facility` names.

---

## Stage 7: Multi-Node Grant Enforcement, Withdrawal & Logout

### 7.1 Split Request-Boundary Filters & Third-Party Credential Guard
Respecting [web.xml](../../src/main/webapp/WEB-INF/web.xml) `DbConnectionFilter` (never holding a DB transaction across `chain.doFilter`) and [RequestBoundaryFilterOrderIntegrationTest.java](../../src/test/java/io/github/carlos_emr/carlos/utility/RequestBoundaryFilterOrderIntegrationTest.java):
1. **`OneIdProtocolBoundaryFilter`** (*after* `HttpMethodGuardFilter`, *before* `LoginFilter`, zero SQL): blocks legacy `token`, `request_token`, `oauth_token`, MFA `code`, `forcedpasswordchange`, `nameId`, and `request_locale` parameters on `/oneId/*` before `SecurityTokenManager` runs, and wraps `POST /oneId/callback`, `POST /oneId/backchannelLogout`, and `GET /oneId/logoutReturn` in `SessionCreationForbiddenRequestWrapper`.
2. **`OneIdGrantEnforcementFilter`** (*after* [CdsImportMaintenanceFilter.java](../../src/main/java/io/github/carlos_emr/carlos/demographic/cdsimport/web/CdsImportMaintenanceFilter.java), *before* `UserActivityFilter`, Struts, and `/ws/*`):
   - Executes **zero SQL** for ordinary local password sessions (`ONEID_PRIMARY_GRANT_HANDLE` absent); local sessions validate step-up grants lazily when invoking a ONE ID operation.
   - For Direct ONE ID primary sessions, validates `oneid_browser_grant` status, idle/absolute expiry, matching `link_generation` / `account_generation` / `profile_generation` / `direct_mode_generation`, active profile & mode switch, active `Security` (`expected_provider_no` intact, non-expired), active `Provider`, and `_oneid.use` `r` **before** any Struts route, `/ws/rs/*`, `/ws/oauth/authorize`, or `SessionHeartbeat2Action` executes. Advances `idle_expires_at` **only** on genuine user activity (never on `autoRefresh` heartbeats or timer-exempt polls). Fails closed on DB outage or CDS hold while keeping `/index`, `/login`, `/logout`, `/logoutPage`, and local admin recovery reachable.
3. **OAuth 1.0a Durable Token Guard ([AuthorizeResource.java](../../src/main/java/io/github/carlos_emr/carlos/webserv/oauth/AuthorizeResource.java))**: Require independent native local credential proof before minting durable OAuth 1.0a tokens from a Direct ONE ID primary session so link revocation cannot be outlived by a third-party access token.

### 7.2 Distinct Disconnect, Unlink, Full Logout & Optional Back-Channel Logout Transitions
1. **Disconnect (`POST /oneId/disconnect`)**: On step-up sessions, marks grant `DISCONNECTED`, deletes the assurance cookie at `Path=<contextPath>`, queues back-channel token revocation, and **keeps the local CARLOS password session alive**; on Direct ONE ID sessions, also invalidates `HttpSession` and clears cookies.
2. **Unlink (`POST /oneId/unlink` & Admin Recovery `POST /admin/oneId/recovery`)**: Deletes `oneid_account_link`, increments `account_generation`, appends `oneid_account_link_history`, revokes **all** grants/attempts for that link across every cluster node on the next request, queues token revocation, and commits strict audit + outbox notice without killing independent local password sessions.
3. **Full CARLOS Logout ([Logout2Action.java](../../src/main/java/io/github/carlos_emr/carlos/login/Logout2Action.java) + [logout.jsp](../../src/main/webapp/WEB-INF/jsp/login/logout.jsp))**:
   - Show honest in-progress status + `<noscript>` submit button on `logout.jsp` before `POST /logout` completes.
   - **Always invalidate local `HttpSession` first** even if MariaDB or Ontario Health is unreachable (recording a local node deny-tombstone + async retry on DB write failure); delete ONE ID and `JSESSIONID` cookies using their **exact issued `Path` (`<contextPath>` and `<contextPath>/oneId`), `Secure`, `HttpOnly`, and `SameSite` attributes** without disturbing apps on other context paths; execute bounded (`3s`) RFC 7009 revocation (`ACKNOWLEDGED` vs `RETRY_SCHEDULED`); redirect to `/oidc/connect/endSession` with original wire `id_token_hint` (guarding total URL size against nginx `16k` header buffers); and render passive `/oneId/logoutReturn` (`session=false`, excluded from `LogoutBroadcastFilter` and CSRF script injection) distinguishing **Local Logout Complete**, **Token Revocation Status**, and **Broker Logout Confirmed vs Unconfirmed (`DC_GR_14`)**.
4. **Optional Inbound Back-Channel Logout 1.0 (`POST /oneId/backchannelLogout`)**: Disabled unless `inboundBackchannelLogoutEnabled=true`; verifies JWE/RS256 `logout_token` (`iss`, `aud`, **`nonce` forbidden**, `events` backchannel-logout URI, atomic `jti` replay insert), revokes matching `broker_sid_exact` / `(issuer_exact, subject_exact)` grants across nodes, and returns `200 OK` (`no-store`).
5. **Lifecycle Invalidation Hooks**: Wire `OneIdLifecycleInvalidationService` into `SecurityDelete2Action`, `SecurityUpdate2Action` (`provider_no` change or expiry), `MfaActions2Action`, provider status inactivation, role/privilege edits, and `OneIdProfileConfigService` trust/mode rotations.

---

## Stage 8: Trust Administration, Redaction, Rate Limiting & 6-Tier Verification

### 8.1 Versioned Draft / Validate / Activate Admin Workflow & UI
- Build admin and clinician JSPs under `/WEB-INF/jsp/admin/oneid/`, `/WEB-INF/jsp/provider/`, and `/WEB-INF/jsp/login/` (linked from [leftNav.jspf](../../src/main/webapp/WEB-INF/jsp/administration/leftNav.jspf) under separate privilege checks and from [providerpreference.jsp](../../src/main/webapp/WEB-INF/jsp/provider/providerpreference.jsp) outside `UPDATEPRE`), using CARLOS's null-safe OWASP encoding (`check-encoder-null-safety.sh` compliant) and complete 5-locale resource keys (`en`, `es`, `fr`, `pl`, `pt_BR`).
- Enforce optimistic `configVersion` locking, masked secret preservation, `PathValidationUtils`-validated `0600` keystore uploads outside the web root (`RSA >= 2048` + X.509 expiry check), `OneIdSchemaReadinessVerifier`, **refusal to mark `VALIDATED` while any field remains in `provisionalFields`**, and single-transaction `activate` + `profile_generation` increment + `LogAction.addLogStrict`.

### 8.2 End-to-End Log, Tomcat, Nginx, ModSecurity & JavaMelody Redaction
- **Application Logs**: Truncate `DEBUG` session ID logging in [UserSessionManagerImpl.java](../../src/main/java/io/github/carlos_emr/carlos/managers/UserSessionManagerImpl.java) to an 8-character sanitized prefix; log only `LogSafe` stack traces + internal reason enums + random `supportRef` on ONE ID errors (never `e.getMessage()`, raw tokens, `id_token_hint`, `code`, `state`, `code_verifier`, `nonce`, cookies, keys, `sub`, `provider_no`, or raw broker bodies); implement safe `toString()` across all ONE ID types.
- **Proxy, Tomcat, WAF & Telemetry** (preserving `AGPL-3.0-only` notices on `debian/assets/{nginx,modsecurity}/*`):
  - Change devcontainer Tomcat [server.xml](../../.devcontainer/development/config/tomcat/conf/server.xml) `AccessLogValve` from `%r` to query-free `%m %U %H`.
  - Add query-redacted `carlos_redacted` access log format, `large_client_header_buffers 4 16k`, and a dedicated `carlos_oneid` rate-limit zone (isolated from `carlos_login` so clinic NAT callback bursts never throttle local password login) in packaged nginx configs.
  - Keep [RESPONSE-999-EXCLUSION-RULES-AFTER-CRS.conf](../../debian/assets/modsecurity/RESPONSE-999-EXCLUSION-RULES-AFTER-CRS.conf) **100% untouched** ([ClinicalProseWafExclusionRegressionTest.java](../../src/test/java/io/github/carlos_emr/carlos/app/ClinicalProseWafExclusionRegressionTest.java)); in [REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf](../../debian/assets/modsecurity/REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf) use rule IDs `1095–1098` (outside clinical `1100–1199`) for path-anchored callback/backchannel parameter exclusions plus `ctl:auditLogParts=-B-F` on ONE ID callback/continuation/logout paths so `4xx`/`5xx` WAF audit entries never write `?code=...&state=...`, `Cookie`, or `Location: ...?id_token_hint=...` to `modsec_audit.log`. Exclude `/oneId/.*` from JavaMelody in `web.xml`.
- **In-App Rate Limiting, Metrics & Cleanup Scheduler**: Enforce always-on Caffeine `OneIdRateLimiter` budgets (per-IP, per-account, per-attempt, unknown-`kid` JWKS refresh, and global), expose secret-free operational counters/gauges on `/admin/oneId/audit`, and run `OneIdCleanupScheduler` (skipping cycles cleanly before startup readiness or during CDS maintenance/holds) to purge expired attempts/`jti`s, retry revocation/outbox queues, and apply audit retention.

### 8.3 Phased Delivery Sequence & 6-Tier Verification Matrix
Deliver in 5 incremental slices with both mode switches disabled by default at every merge (**Slice A**: Dependencies, Flyway/Schema/Reporting contracts, `{ONEID1}` crypto + keyring + startup census, trust profile & off-state contracts; **Slice B**: Pinned HTTPS transport, `private_key_jwt`, JWE/JWS/JWKS/logout validators, `DC_GR_10` `jti` replay, account linking & outbox; **Slice C**: `PrimarySessionCompletionService` in `Login2Action`; **Slice D**: Browser launch/callback/continuation, `index.jsp` CSRF bootstrap, Direct Login challenge, step-up hex assurance cookie & UAO resolution; **Slice E**: Boundary/grant filters, `AuthorizeResource` guard, logout/revocation/lifecycle hooks, admin/clinician UI, 5-locale i18n, nginx/Tomcat/WAF redaction & full qualification).

All Java tests follow CARLOS's single-underscore BDD convention (`should<Action>_<preposition><Condition>()`):
1. **Tier 1 — OIDC & Ontario v1.6 Protocol Conformance**: Local HTTPS Ontario test provider (`HttpsServer` with test CA, zero loopback bypasses); JWKS signature/tamper/cache/`60s` single-flight unknown-`kid` refresh + `< 2048`-bit & duplicate-`kid` rejection; duplicate JSON key rejection; JWE decrypt & downgrade refusal; mutual token-type confusion refusal; Appendix F `aud` vs `tokenUrl`; `azp`/`idp`/`iat`/`at_hash`/`c_hash`; `DC_GR_10` `jti` replay; RFC 9207 `iss`/`client_id` mismatch; socket timeout -> `EXCHANGE_UNKNOWN` non-retry.
2. **Tier 2 — Native Policy Parity & Repository Contracts**: Paired parameterized local-vs-ONE-ID parity suite across active/inactive `Provider`, lockout, LAN/WAN PIN, account expiry, forced password reset, MFA enrollment/window/replay/lockout, UAO + zero/one/multi-facility (`SelectFacility2Action`), AUA, OAuth 1.0a durable-credential guard (`AuthorizeResource`), CDS maintenance/hold `503` vs live local recovery, `SubmittingPractitioner` & `SecurityEditVersion` invariance, `StrutsGlobalConfigUnitTest`, `RequestBoundaryFilterOrderIntegrationTest`, `LogoutBroadcastFilterUnitTest`, and `MutatorActionGetRejectionContractUnitTest`.
3. **Tier 3 — MariaDB 11.8.8 Storage, Encryption & Concurrency**: Fresh, `1.0.2`-adopted, and repeat-migrated ON & BC schemas; `schema-contract.py --check`, CDS source catalogue check, QBE & reporting grants tests; byte-exact `VARBINARY` case & trailing-space distinction; concurrent link races; unlink/relink cycles; `SecurityDelete2Action` history survival; `SecurityUpdate2Action` `provider_no` swap; `{ONEID1}` AAD row-swap rejection; keyring rotation & backup-restore drill; rollback on `LogAction.addLogStrict` failure.
4. **Tier 4 — Real Browser, Multi-Node & Packaged `.deb` (`EXCLUSIVE=1` Playwright)**: First-visit CSRF on `/` & `/index`; `query` & `form_post` continuation without `JSESSIONID` loss; multi-user shared workstation; dual browser jars; shared `provider_no` across two `security` rows; simultaneous tabs; back/reload/bfcache after logout; `4–12 KiB` `id_token_hint` across nginx `16k` buffers; exact-path cookie eviction; step-up preservation of `CasemgmtNoteLock`, staged eForm fax approvals, and email compose state; and 2-node shared-MariaDB immediate revocation across Struts and `/ws/rs/*`.
5. **Tier 5 — Fault Injection & Canary Log Redaction Scan**: Synthetic canary scan (`CANARY_CODE`, `CANARY_ACCESS`, `CANARY_ID_HINT`, `CANARY_SUB`, `CANARY_NONCE`, `CANARY_VERIFIER`, `CANARY_JSESSIONID`) across `2xx`/`3xx`/`4xx`/`5xx` at `INFO` & `DEBUG` over Log4j2, Tomcat access logs, nginx logs, `modsec_audit.log`, `Location` headers, and Playwright artifacts (paired with a positive-control canary detector test), plus TLS/JWKS/DB/mail outage drills.
6. **Tier 6 — Static Analysis & Standards Traceability**: Clean Semgrep, PMD, SpotBugs/FindSecBugs, WAF clinical policy check, encoder null-safety check, Struts validator, 5-locale i18n check, and `docs/security/oneid-security-traceability.md` mapping every control to the standards in §1.1.
