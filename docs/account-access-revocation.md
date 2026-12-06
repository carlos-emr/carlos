# CARLOS EMR Account Access Revocation and Session Liveness

This document describes how CARLOS EMR immediately revokes active browser sessions, SOAP bearer tokens, and OAuth 1.0a grants on credential and account lifecycle events, and how every request path re-verifies account liveness.

## What Gets Revoked

`AccountAccessRevocationService` (`io.github.carlos_emr.carlos.security.AccountAccessRevocationService`) coordinates revocation across all three authenticated surfaces:

1. **Browser sessions** — `UserSessionManager#invalidateUserSessions(Integer, HttpSession)` invalidates every registered `HttpSession` for the affected login (`security_no`), optionally preserving the acting user's current session (`keep`) while the response renders.
2. **SOAP bearer tokens** — `SoapTokenService#revokeAllForAccountChange(Integer)` deletes every `soap1:<securityId>:` token row from `SecurityToken`.
3. **OAuth 1.0a grants** — `ServiceAccessTokenDao#deleteByProviderNo(String)` and `ServiceRequestTokenDao#deleteByProviderNo(String)` remove all active access tokens and pending request tokens bound to the login's `provider_no`.
4. **Liveness cache** — `AccountLivenessResolver#evict(Integer, String)` immediately clears cached liveness entries for the affected `security_no` and `provider_no`.
5. **Audit trail** — Each revocation writes one synchronous `AccountAccess.revoke` row to `OscarLog` carrying the lifecycle `Reason` and counts of revoked sessions, SOAP tokens, and OAuth tokens (never credentials or raw session IDs).

Administrators can also revoke an individual OAuth `ServiceAccessToken` directly via `POST /admin/api/clientManage?method=revokeToken&id=<tokenDbId>` (requiring `_admin w` or `_admin.userAdmin w`). Deleting an OAuth `ServiceClient` cascades deletion of its `ServiceAccessToken` and `ServiceRequestToken` records; any historically orphaned request token whose client row is missing is removed and refused on lookup in `OscarOAuthDataProvider`.

## Trigger Call Sites

Every credential or account lifecycle transition in CARLOS invokes `AccountAccessRevocationService`:

| Event | Call Site | Revocation Scope |
|---|---|---|
| Admin login edit (password, PIN, username, provider binding, MFA toggle, forced reset enabled, or expired state) | `SecurityRecordUpdateService` + `SecurityUpdate2Action` | `revokeLogin(..., providerNoBefore, Reason.ADMIN_EDIT, currentSession)` |
| Admin login deletion | `SecurityDelete2Action` | `revokeLogin(..., providerNo, Reason.LOGIN_DELETED, currentSession)` |
| Admin MFA secret reset | `MfaActions2Action` | `revokeLogin(..., providerNo, Reason.MFA_RESET, currentSession)` |
| Provider deactivation (`status` transitions to `"0"`) | `admin/providerupdate.jsp` | `revokeIfDeactivated(..., statusBefore, statusAfter, session)` → revokes every login of the provider |
| Forced password reset completion | `Login2Action#persistNewPassword` | `revokeLogin(null, securityId, providerNo, Reason.PASSWORD_CHANGED, null)` |

**Contributor rule:** Any new endpoint or service that changes a login's password, PIN, MFA enrollment, provider binding, expiration, or active status **must** invoke `AccountAccessRevocationService`.

## Per-Request Liveness Verification and Cache Bounds

`AccountLivenessResolver` (`io.github.carlos_emr.carlos.security.AccountLivenessResolver`) maintains two 30-second bounded Caffeine caches (`maximumSize = 10_000`, `expireAfterWrite = 30s`):

- **`isLoginLive(Integer securityNo)`** — verifies that the `Security` row exists, is not expired (`b_ExpireSet == 1` with null or past `date_ExpireDate`), and references an existing `Provider` whose `status` is not `"0"`.
- **`isProviderLive(String providerNo)`** — verifies that the `Provider` exists with `status != "0"` and has at least one live `Security` row.

Request-time enforcement:

- **Browser sessions (`LoginFilter`)** — checks `isLoginLive(securityNo)` on every authenticated request using the session's `UserSecurityCode` attribute. Sessions without a valid `Integer` security code or belonging to a dead login are invalidated and redirected/rejected. On a transient database exception, `LoginFilter` answers **HTTP 503** and **keeps the session intact** so a brief database outage does not force a clinic-wide logout or discard unsaved clinical notes.
- **OAuth 1.0a REST (`OAuthInterceptor` & `AuthorizeResource`)** — `OAuthInterceptor` checks `isProviderLive(providerNo)` on every `/ws/services` request and returns `401 unknown_provider` for dead accounts (`500` on unexpected DB faults). `AuthorizeResource#approve` re-verifies active `Provider` (`status == "1"`) and an existing, unexpired, non-forced-reset `Security` record before binding any request token.
- **SOAP (`WsUtils`)** — verifies `isLoginLive(security.getId())` in addition to provider status, expiry, forced reset, second-factor, and lockout policies; lookup failures propagate explicitly.

Out-of-band database modifications (direct SQL updates or `carlos-ctl`) take effect on already-issued sessions and tokens within at most **30 seconds** as cache entries expire.

## Single-Node Session Registry & Persistence

`UserSessionManagerImpl` tracks active `HttpSession` references in an in-process `ConcurrentHashMap`. CARLOS is deployed as a single JVM per clinic with Tomcat session persistence disabled (`<Manager pathname=""/>` in `context.xml`). Multi-node deployments would require a shared session store. `OscarSessionListener#sessionDestroyed` isolates each cleanup step so database errors releasing note locks cannot prevent in-process registry removal, and `UserSessionManagerImpl#purgeInvalidSessions` probes `HttpSession#getCreationTime()` (per the Jakarta Servlet specification) rather than `getId()`.

## SOAP Authentication Policy

- **Forced password reset:** While `mandatory_password_reset` is enabled (the default), accounts with `forcePasswordReset = true` are refused over SOAP (`WsUtils`) until the password is changed interactively.
- **MFA and PIN second-factor accounts:** Accounts whose web login requires MFA (`mfa.enabled=true` and `usingMfa=true`) or a legacy PIN (`b_RemoteLockSet` / `b_LocalLockSet`) are refused over SOAP by default because SOAP carries only a single credential. Operators migrating a legacy integration may temporarily set `soap.auth.allow.second.factor.accounts=true` in `carlos.properties`, but should prefer a dedicated non-MFA, non-PIN integration account with least-privilege roles.
- **Expired or revoked `ct1.` tokens:** Token-shaped SOAP credentials (`ct1.<43 base64url chars>`) never trigger BCrypt verification and never increment the shared web/SOAP password lockout counter (`LoginList`), so an integration retrying an expired or revoked token cannot lock clinicians out of browser login.
- **Shared lockout scope:** With the default `login_lock=false`, failed SOAP passwords count against the per-IP lockout bucket shared with browser login; with `login_lock=true`, failures are scoped per `(case-folded username, IP)`. In WS-Security `UsernameToken` calls that reference a numeric `security_no` not present in the database, `claimedAccount` uses `securityId:<id>` for lockout accounting.
- **Atomic lockout accounting:** Both web (`Login2Action`) and SOAP (`WsUtils`) reserve an in-flight attempt slot atomically under the `LoginList` monitor (`LoginCheckLogin#isBlockAndReserve`) before running BCrypt and release or commit the slot in a `finally` block, preventing parallel login bursts from exceeding `login_max_failed_times` (including `login_max_failed_times=1`).
- **Conditional password-hash migration:** Transparent upgrades of legacy or lower-cost password hashes run only after provider active-status and caller-eligibility checks succeed, using a conditional targeted `UPDATE` (`WHERE id = :id AND password = :oldHash`) rather than a full-entity `merge()`.
