# CARLOS EMR Account Access Revocation and Session Liveness

This document describes how CARLOS EMR immediately revokes active browser sessions, SOAP bearer tokens, and OAuth 1.0a grants on credential and account lifecycle events, and how every request path re-verifies account liveness.

## What Gets Revoked

`AccountAccessRevocationService` (`io.github.carlos_emr.carlos.security.AccountAccessRevocationService`) coordinates revocation across all three authenticated surfaces:

1. **Browser sessions** — `UserSessionManager#invalidateUserSessions(Integer, HttpSession)` invalidates every registered `HttpSession` for the affected login (`security_no`), optionally preserving the acting user's current session (`keep`) while the response renders.
2. **SOAP bearer tokens** — `SoapTokenService#revokeAllForAccountChange(Integer)` deletes every `soap1:<securityId>:` token row from `SecurityToken`.
3. **OAuth 1.0a grants** — `ServiceAccessTokenDao#deleteByProviderNo(String)` and `ServiceRequestTokenDao#deleteByProviderNo(String)` remove all active access tokens and pending request tokens bound to the login's `provider_no`.
4. **Liveness cache** — `AccountLivenessResolver#evict(Integer, String)` immediately clears cached liveness entries for the affected `security_no` and `provider_no`.
5. **Audit trail** — Each revocation writes one synchronous `AccountAccess.revoke` row to `OscarLog` carrying the lifecycle `Reason` and counts of revoked sessions, SOAP tokens, and OAuth tokens (never credentials or raw session IDs).

Administrators can also revoke an individual OAuth `ServiceAccessToken` directly via `POST /admin/api/clientManageRevokeToken` with `id=<tokenDbId>` (requiring full `_admin w`; delegated `_admin.userAdmin w` is refused, as for every OAuth client mutation). Deleting an OAuth `ServiceClient` cascades deletion of its `ServiceAccessToken` and `ServiceRequestToken` records; any historically orphaned request token whose client row is missing is removed and refused on lookup in `OscarOAuthDataProvider`.

## Trigger Call Sites

Every credential or account lifecycle transition in CARLOS invokes `AccountAccessRevocationService`:

| Event | Call Site | Revocation Scope |
|---|---|---|
| Admin login edit (password, PIN, username, provider binding, MFA toggle, forced reset turned on or off, or a login that is expired before or after the save) | `LoginRecordController#update` → `SecurityRecordUpdateService#updateAndRevoke` | `revokeAfterAdminEdit(actor, securityNo, providerNoBefore, providerNoAfter)`: grant deletion in the edit's transaction, `Reason.ADMIN_EDIT`. No session is kept, so an administrator who edits their own login is signed out |
| Admin login deletion | `LoginRecordController#delete` | `deleteLoginAndRevoke(actor, securityNo, currentSession)`: row delete and grant deletion in one transaction, `Reason.LOGIN_DELETED` |
| Admin MFA secret reset | `MfaController` | `resetMfaAndRevoke(actor, verifiedLogin, keep)`: secret reset and grant deletion in one transaction, `Reason.MFA_RESET`; `keep` is `null` when the administrator resets their own login |
| Own password or PIN change | `provider/providerupdatepassword.jsp` | `updateOwnCredentials(actor, verifiedLogin, passwordHash, pin, request)`: the change and grant deletion in one transaction, `Reason.PASSWORD_CHANGED`. The current session is kept and its identifier rotated; every other session of the login ends. A current session that was opened with ONE ID keeps its ONE ID grant, which moves to the new account generation; every other ONE ID grant of the login is revoked, also one made with **Connect ONE ID** in the current session |
| Provider deactivation or reactivation (`status` changes to or from `"0"`) | `ProviderRecordController#update` → `ProviderRecordPersister#update` | `revokeIfDeactivated(..., statusBefore, statusAfter, session)` → revokes every login of the provider (`Reason.PROVIDER_DEACTIVATED` or `Reason.PROVIDER_REACTIVATED`) |
| Forced password reset completion | `Login2Action#persistNewPassword` | `resetPasswordAndRevoke(securityNo, version, passwordHash)`: a conditional save and grant deletion in one transaction, `Reason.PASSWORD_CHANGED`; no session is kept |

**Contributor rule:** Any new endpoint or service that changes a login's password, PIN, MFA enrollment, provider binding, expiration, or active status **must** invoke `AccountAccessRevocationService`.

`revokeLogin`, `revokeProvider` and `rotateAfterOwnPasswordChange` are still public, but no
production flow calls them. A new flow should use the method for its event in the table above.

### One transaction for the change and its grants

A credential change and the deletion of the login's persisted grants (SOAP tokens, OAuth access
and request tokens) commit or roll back together; browser sessions, pending MFA challenges and
the liveness cache are expired only after that commit. This matters most for deletion: OAuth
grants belong to the provider number, so if the login row were deleted first and grant cleanup
then failed, a retry would find no row and the grants would outlive the login. With one
transaction a failure leaves the row, its secret and its grants in place, and the administrator
can retry. `AccountAccessRevocationTransactionIntegrationTest` pins this on real transactions.

A provider status change is the exception: `ProviderRecordPersister#update` runs the revocation
inside its own transaction, so sessions and the liveness cache are expired once before the
commit, while other requests still read the old status and can cache it for 30 seconds.
`revokeProvider` therefore registers a second pass that runs after the commit. A deactivation
repeats the epoch marks, MFA challenge eviction and session invalidation, then evicts liveness;
a reactivation only evicts liveness, so a stale "inactive" answer does not lock the provider out.

`resetMfaAndRevoke` takes the row lock and refuses (returns `false`, answered as HTTP 409) when
the login changed since the page read it: a different credential version or stored MFA secret.
First-time enrollment goes through `SecurityManager#enrollMfaSecretIfUnregistered`, which refuses
when another pending setup enrolled first, so a second window cannot replace a working
authenticator.

### Session rotation and note locks

The signed-in user's own credential change rotates their session identifier after commit.
Clinical note locks are owned by session identifier, so `NoteLockSessionHandoff` moves them to
the new identifier. When that move fails (a transient database error), the old identifier is kept
on the session and the move is retried before the next note save or autosave decides whether its
lock is lost; while it is still pending the save answers an unmarked 409, which the editor
retries, rather than `X-Carlos-Note-Lock-Lost`, which stops autosave.

### OAuth consent login for a provider with several facilities

When
a consent-page (`/ws/oauth/authorize`) login belongs to a provider with more than one facility,
`Login2Action` does not bind the OAuth request token: it holds the token on the session
(`OAuthAuthorizationSessionState#holdTokenForFacilitySelection`) and sends the page to
`/select_facility`. The consent page shows the facility choices itself and posts the chosen one
with `ajaxResponse=true`; `SelectFacility2Action` then binds the held token to the provider and
answers JSON, and consent resumes. Until a facility is chosen, `LoginFilter`'s pending-facility
gate answers a consent approval with a redirect to `/select_facility` (`/ws/` is exempt only from
the sign-in requirement, not from that gate), so `AuthorizeResource` never runs and the consent
nonce is not spent. `AuthorizeResource` refuses the same state itself with
`409 facility_selection_required` as a second line, should the filter's mapping or exemptions
change.

## Per-Request Liveness Verification and Cache Bounds

`AccountLivenessResolver` (`io.github.carlos_emr.carlos.security.AccountLivenessResolver`) maintains two 30-second bounded Caffeine caches (`maximumSize = 10_000`, `expireAfterWrite = 30s`):

- **`isLoginLive(Integer securityNo)`** — verifies that the `Security` row exists, is not expired (`b_ExpireSet == 1` with null or past `date_ExpireDate`), has no mandatory forced password reset pending (while `mandatory_password_reset` is enabled, the default), and references an existing `Provider` whose `status` is not `"0"`.
- **`isProviderLive(String providerNo)`** — verifies that the `Provider` exists with `status != "0"` and has at least one live `Security` row: unexpired, with no mandatory forced password reset pending.

Request-time enforcement:

- **Browser sessions (`LoginFilter`)** — checks `isLoginLive(securityNo)` on every authenticated request using the session's `UserSecurityCode` attribute. A session signed in by a `SecurityTokenManager` token carries no security code; it is checked with `isProviderLive` on the session's provider instead. Any other session without a valid `Integer` security code, and any session of a dead login, is invalidated and redirected/rejected. On a transient database exception, `LoginFilter` answers **HTTP 503** and **keeps the session intact** so a brief database outage does not force a clinic-wide logout or discard unsaved clinical notes. The sign-out routes (`/logout`, `/logoutPage`, `/index`, `/loginfailed`) are still served during such an outage, so a clinician on a shared workstation can always sign out. `OneIdGrantEnforcementFilter`, which checks the ONE ID grant of every request in a session signed in with Direct ONE ID, follows the same rule: when the grant, the ONE ID settings or the maintenance state cannot be read, it answers **HTTP 503** and keeps the session and its cookies.
- **OAuth 1.0a REST (`OAuthInterceptor` & `AuthorizeResource`)** — `OAuthInterceptor` checks `isProviderLive(providerNo)` on every `/ws/services` request and returns `401 unknown_provider` for dead accounts (`500` on unexpected DB faults), so a REST call is refused while every login of its provider is expired or awaiting a forced reset. `AuthorizeResource#approve` re-verifies an active `Provider` (any `status` but `"0"`, the same rule as sign-in) and an existing, unexpired, non-forced-reset `Security` record of that provider before binding any request token.
- **SOAP (`WsUtils`)** — verifies `isLoginLive(security.getId())` in addition to provider status, expiry, forced reset, second-factor, and lockout policies; lookup failures propagate explicitly.

Out-of-band database modifications (direct SQL updates or `carlos-ctl`) take effect on already-issued sessions and tokens within at most **30 seconds** as cache entries expire.

## Authorization lookups

HTTP requests reuse role assignments, role definitions, object privileges and provider
summaries only within the request. A subsequent request reads the database again.
CDS fresh authorization checks bypass these caches even within a request.

Background authorization lookups have zero shared lifetime by default. Only a clinic
running one application JVM against its database may enable reuse for up to 30 seconds
with the JVM option `-Dcarlos.cache.singleNodeAuthorization=true`. Invalidation is local
to that JVM. Remove the option and restart before adding another node or starting an
overlapping deployment. This setting does not provide session replication.

## Single-Node Session Registry & Persistence

`UserSessionManagerImpl` tracks active `HttpSession` references in an in-process `ConcurrentHashMap`. CARLOS is deployed as a single JVM per clinic with Tomcat session persistence disabled (`<Manager pathname=""/>` in `context.xml`). Multi-node deployments would require a shared session store. `OscarSessionListener#sessionDestroyed` isolates each cleanup step so database errors releasing note locks cannot prevent in-process registry removal, and `UserSessionManagerImpl#purgeInvalidSessions` probes `HttpSession#getCreationTime()` (per the Jakarta Servlet specification) rather than `getId()`.

## SOAP Authentication Policy

- **Forced password reset:** While `mandatory_password_reset` is enabled (the default), accounts with `forcePasswordReset = true` are refused over SOAP (`WsUtils`) until the password is changed interactively. Browser sessions and REST refuse them too, through the liveness rules above.
- **MFA and PIN second-factor accounts:** Accounts whose web login requires MFA (`mfa.enabled=true` and `usingMfa=true`) or a legacy PIN (`b_RemoteLockSet` / `b_LocalLockSet`) are refused over SOAP by default because SOAP carries only a single credential. Operators migrating a legacy integration may temporarily set `soap.auth.allow.second.factor.accounts=true` in `carlos.properties`, but should prefer a dedicated non-MFA, non-PIN integration account with least-privilege roles.
- **Expired or revoked `ct1.` tokens:** Token-shaped SOAP credentials (`ct1.<43 base64url chars>`) never trigger BCrypt verification and never increment the shared web/SOAP password lockout counter (`LoginList`), so an integration retrying an expired or revoked token cannot lock clinicians out of browser login.
- **Shared lockout scope.** Bad passwords on SOAP-eligible accounts count against the browser lockout per IP by default, or per case-folded username and address with `login_lock=true`. Unknown numeric security IDs share one invalid-name bucket. The separate [SOAP password and refusal limits](soap-token-lifecycle.md) protect bearer polling and keep policy refusals for MFA and reset-pending accounts out of the web lockout count.
- **Atomic lockout accounting:** Both web (`Login2Action`) and SOAP (`WsUtils`) reserve an in-flight attempt slot atomically under the `LoginList` monitor (`LoginCheckLogin#isBlockAndReserve`) before running BCrypt and release or commit the slot in a `finally` block, preventing parallel login bursts from exceeding `login_max_failed_times` (including `login_max_failed_times=1`). No more attempts are checked at once than the failures still allowed. A sign-in that arrives while that many are in flight, and no committed failure has locked the key, waits (up to 10 seconds) for one to settle instead of being refused, so staff signing in together from one NAT address are admitted in turn; if the wait runs out the user is asked to try again (`login.errorSignInBusy`, logged as busy for SOAP) and nothing is counted. `login_max_failed_times` of zero or less means the first failure locks, as it did before attempts were reserved. The two ONE ID pages that ask for the local password, PIN or authenticator code (the page after a Direct ONE ID sign-in and the one that starts linking) reserve in the same way, and check one answer at a time for each login (`OneIdLocalProofReservation`), because the failures of that login are also counted across addresses.
- **Conditional password-hash migration:** Transparent upgrades of legacy or lower-cost password hashes run only after provider active-status and caller-eligibility checks succeed, using a conditional targeted `UPDATE` (`WHERE id = :id AND password = :oldHash`) rather than a full-entity `merge()`.
