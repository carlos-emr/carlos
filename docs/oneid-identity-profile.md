# Ontario ONE ID Identity & ONE Access Provider Gateway Registration Profile

> **Jurisdiction & Default State**: Ontario (`billregion=ON`) only. All three independent runtime switches (`directLoginEnabled`, `stepUpEnabled`, `gatewayEnabled`) ship disabled (`false`) by default, and outside Ontario billing regions all ONE ID user controls remain hidden and endpoints return controlled `404` (`Cache-Control: no-store`) with zero database queries or outbound sockets.

---

## 1. Server-Owned Trust Roots & Origin Trust Boundary

Security-critical trust boundaries are read **exclusively** from server-owned configuration files outside the web root (`carlos.properties`) and can **never** be expanded from browser-editable database configuration:

| Property | Purpose | Default |
|---|---|---|
| `oneid.deployment.id` | Stable byte-exact deployment identifier bound into `{ONEID1}` AAD and `oneid_*` unique keys | `default` |
| `oneid.trust.allowedOrigins` | Comma-separated HTTPS allowlist for ONE ID OIDC endpoints | `PROD` (`https://login.oneidfederation.ehealthontario.ca`) and `PST` (`https://login.pst.oneidfederation.ehealthontario.ca`) only |
| `oneid.gateway.allowedOrigins` | Comma-separated HTTPS allowlist for ONE Access Provider Gateway endpoints | `PROD` (`https://provider.ehealthontario.ca`) and `PST` (`https://provider.pst.ehealthontario.ca`) only |
| `oneid.keystore.dir` | Server-owned directory outside the web root containing private signing, JWE decryption, and mTLS keystores (enforced via `PathValidationUtils`) | unset |
| `oneid.keyring.file` / `oneid.keyring.dir` | Optional external numbered AES-256 keyring properties file for `{ONEID1}` envelopes (when omitted, key `1` is derived via HKDF-SHA256 from `encryption.util.secret.key`) | unset (HKDF fallback) |
| `oneid.public.baseUrl` | Canonical public HTTPS base URL of this CARLOS EMR deployment | unset |
| `oneid.public.dedicatedOriginConfirmed` | Operator attestation confirming CARLOS EMR runs on a dedicated HTTPS origin | `false` (mandatory `true` for `PROD`) |

Non-production Ontario Health environments (`PPE :3443`, `QA :2443`, `DEV :1443`) are blocked by default and require explicit server-file opt-in in `oneid.trust.allowedOrigins` (and `oneid.gateway.allowedOrigins` when issued by Ontario Health onboarding).

### Dedicated Origin Trust Boundary (RFC 6265 §8.5)

Per RFC 6265 §8.5, browser cookies treat the **entire web origin (`scheme://host[:port]`)** as the security trust boundary. Cookie `Path` scoping prevents accidental collisions between trusted sibling context paths, **not** isolation from untrusted web applications hosted on the same origin. Production (`PROD`) ONE ID activation therefore requires dedicating an HTTPS origin to CARLOS EMR and confirming `oneid.public.dedicatedOriginConfirmed=true`.

---

## 2. Official Ontario Health Environment Endpoints

| Environment | OIDC Authorize & Token Endpoints (OIDC Spec §9.7) | Canonical `private_key_jwt` `aud` (OIDC Appendix F) | Provider Gateway Origin (Gateway Spec §8.0) |
|---|---|---|---|
| `PROD` | `https://login.oneidfederation.ehealthontario.ca/oidc/{authorize,access_token}` | `https://login.oneidfederation.ehealthontario.ca/sso/oauth2/realms/root/realms/idaasoidc/access_token` | `https://provider.ehealthontario.ca` |
| `PST` | `https://login.pst.oneidfederation.ehealthontario.ca/oidc/{authorize,access_token}` | `https://login.pst.oneidfederation.ehealthontario.ca/sso/oauth2/realms/root/realms/idaaspstoidc/access_token` | `https://provider.pst.ehealthontario.ca` |
| `PPE` (opt-in) | `https://login.ppe.oneidfederation.ehealthontario.ca:3443/oidc/{authorize,access_token}` | `https://login.ppe.oneidfederation.ehealthontario.ca:3443/sso/oauth2/realms/root/realms/idaasppeoidc/access_token` | Server-file opt-in only |
| `QA` (opt-in) | `https://login.qa.oneidfederation.ehealthontario.ca:2443/oidc/{authorize,access_token}` | `https://login.qa.oneidfederation.ehealthontario.ca:2443/sso/oauth2/realms/root/realms/idaasqaoidc/access_token` | Server-file opt-in only |
| `DEV` (opt-in) | `https://login.dev.oneidfederation.ehealthontario.ca:1443/oidc/{authorize,access_token}` | `https://login.dev.oneidfederation.ehealthontario.ca:1443/sso/oauth2/realms/root/realms/idaasdevoidc/access_token` | Server-file opt-in only |

Default RFC 7009 revocation and §5.4 RP-initiated end-session paths on the broker origin are `/oidc/oauth2/token/revoke` and `/oidc/connect/endSession`.

---

## 3. Simulator-Verified vs. Ontario Health Onboarding `provisionalFields`

A draft profile cannot transition to `VALIDATED` or `ACTIVE` while any required onboarding confirmation remains in `provisionalFields`. Identity and Gateway onboarding fields are gated separately so a clinic can validate and operate ONE ID Identity (`directLoginEnabled` / `stepUpEnabled`) before subscribing to ONE Access Provider Gateway APIs (`gatewayEnabled`).

### 3.1 Simulator-Verified Controls (Verified in Local Clean-Room Conformance Suite)

- PKCE (`S256`), single-use `state`, `nonce`, and ModSecurity-safe hex correlation cookies
- `private_key_jwt` (RS256, RSA ≥ 2048, `kid`, Appendix F `aud`, `exp = iat + 60s`, 32-byte `jti`)
- JWE (`RSA-OAEP`/`RSA-OAEP-256` + `A256GCM`/`A128CBC-HS256`) and JWS signature/claim validation, JWKS caching/rotation, `at_hash`/`c_hash`, and `DC_GR_10` atomic `jti` replay rejection
- `{ONEID1}` AES-256-GCM contextual authenticated encryption, keyring rotation, and startup key-loss census
- `OneAccessGatewayClient` mTLS transport, Gateway Spec v1.0 headers (`X-Gtwy-Client-Id`, `X-Gtwy-Client-Secret`, `X-Request-Id`, `X-Correlation-Id`, `X-GtwyTxId`, `X-LobTxId`), FHIR `OperationOutcome` issue parsing, and query-stripped transaction audit logging

### 3.2 Clinic-Specific Ontario Health Onboarding Confirmations (Identity Activation)

Must be confirmed against the clinic's Ontario Health onboarding packet and cleared from `provisionalFields` before Identity activation:

- `clientId`: Unique per-clinic/per-instance OIDC client identifier (`DC_GR_4`)
- `issuer`: Exact byte-for-byte broker `iss` URI
- `callbackUri` & `postLogoutRedirectUri`: Exact registered redirect URIs matching `oneid.public.baseUrl`
- `revocationAssertionAudience`: Confirmed RFC 7523 `aud` expected by the broker revocation endpoint
- `activeSigningKeyAlias`: Deployed private signing key alias registered via `/oneId/jwks` or static JWK upload
- Optional confirmations when enabled: `activeDecryptionKeyAlias` (when `jweMode=REQUIRED`), `oidcMtlsKeyAlias` (when `oidcMtlsEnabled=true`), `authTimeTrusted` (defaults `false` under OIDC v1.6.0 until broker semantics are confirmed), `permittedAcrValues` / `permittedAmrValues`, and `inboundBackchannelLogoutEnabled` (defaults `false`)

### 3.3 Clinic-Specific Ontario Health Onboarding Confirmations (Provider Gateway Activation)

Must be confirmed and cleared from `provisionalFields` before setting `gatewayEnabled=true`:

- `gatewayBaseOrigin`: Confirmed Provider Gateway HTTPS origin inside `oneid.gateway.allowedOrigins`
- `gatewayClientId` & encrypted `gatewayClientSecret`: Clinic-specific Gateway client credentials (`X-Gtwy-Client-Id` / `X-Gtwy-Client-Secret`)
- `gatewayMtlsKeystorePath` & `gatewayMtlsKeyAlias`: Dedicated mTLS client certificate keystore/alias issued by Ontario Health PKI (distinct from OIDC signing/decryption keystores)
- `approvedGatewayScopes`: Registered LOB scopes (never `offline_access`)
- `gatewaySubscribedProductVersions`: Exact 4-part semantic versions (`<Major>.<minor>.<revision>.<build>`) per subscribed API product (e.g., `DHIR`, `DHDR`, `CMS`)

---

## 4. Three Distinct Timeout Layers

CARLOS EMR enforces three independent timeout layers and never conflates them:

1. **Local CARLOS Session Inactivity (`INACTIVITY_LIMIT_MINS`)**: Governs the local Tomcat `HttpSession` lifetime across all clinical requests and heartbeats (`SessionHeartbeat2Action`). Applies uniformly to password, MFA, and Direct ONE ID sessions.
2. **ONE ID Browser Grant Idle & Absolute Assurance Lifetime (`maxIdleSeconds`, `maxGrantLifetimeSeconds`)**: Stored on `oneid_browser_grant` (`idle_expires_at`, `absolute_expires_at`). Bounds how long a browser-scoped ONE ID assurance grant remains valid across nodes regardless of local session extensions.
3. **Broker / IdP Token Expiry (`broker_expires_at`, `access_token_expires_at`)**: Derived dynamically from validated broker token timestamps (`exp`, `iat`, `expires_in`) per OIDC Spec Appendix E (nominal reference windows: `5m` authorization code, `10m` access token, `60m` ID token) rather than hardcoded fixed durations. Effective grant expiry is strictly `min(idle_expires_at, absolute_expires_at, broker_expires_at)`.

---

## 5. Key Rotation & Compromised Key Withdrawal

- **Routine Rotation**: Promote a new `activeSigningKeyAlias` (or `activeDecryptionKeyAlias`) while retaining up to 4 prior aliases in `previousPublicKeyAliases` (or `previousDecryptionKeyAliases`) for bounded overlap during `/oneId/jwks` propagation.
- **Withdraw Compromised Key**: Immediately purges the compromised signing, decryption, or mTLS alias from both active and overlap slots and increments `profile_generation` atomically, invalidating active grants issued under the compromised profile generation.
