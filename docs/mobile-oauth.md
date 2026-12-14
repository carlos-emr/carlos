# CARLOS EMR mobile authorization

Before replacing a WAR or migrating a database, follow the [CDS upgrade checks](cds-import-operator-guide.md#completion-reports-and-recovery). Complete or reconcile every unfinished import on the original build first. A WAR change can invalidate the import ruleset fingerprint and prevent resumption even when mobile is disabled. Direct WAR deployments need this check before shutdown.

The [OpenAPI document](carlos-mobile.openapi.yaml) describes the API. The installation starts with both switches off. The client is the public client `carlos-mobileapp`. This change covers the OAuth 2.0 authorization server, device enrolment in clinic administration, and two token-protected calls: the signed-in provider's profile and logout. It reads no schedule, patient or appointment data and writes no clinical record. There are no app binaries, device keys or domain association files in this release.

## Prepare one clinic

1. Back up the clinic and its configuration. Apply the common and provincial migrations, run Flyway validation and compare the appropriate [schema contract](../database/mysql/schema-contract). Keep the installation's existing encryption key available across restarts.
2. Verify the public HTTPS origin, context and exact callback with the operator of the approved client. Configure the reverse proxy with its trusted external scheme, host and port. The issuer controls discovery, proof URLs, redirects and audience. Never derive an issuer from incoming forwarding headers. Do not log query strings, request bodies, authorization headers, proofs, cookies or callback traffic. The callback must consume the code without loading third-party resources.
3. Apply the following **synthetic example** in the CARLOS properties override. A packaged installation uses `/etc/carlos-emr/carlos.properties`. Replace the example hosts and restart CARLOS. Never use a local receiver in production.

```properties
mobile.enabled=true
mobile.issuer=https://clinic.example/carlos
mobile.redirect=https://mobile.example/return
mobile.issuance=true
```

4. Verify external discovery at `https://clinic.example/.well-known/oauth-authorization-server/carlos`. The packaged nginx configuration maps that exact URL to `/carlos/.well-known/oauth-authorization-server` on the CARLOS upstream. For a root deployment use an issuer without a trailing slash and serve `/.well-known/oauth-authorization-server` directly. For another context, substitute that path in both locations. Confirm exact endpoint URLs, `no-store` and the expected issuer before enrolling anyone.
5. Use a staff account with full administration rights to open `/admin/mobile` under the CARLOS context. Check the registration and issuance indicators even when no devices are listed. A mismatch blocks enrolment and leaves withdrawal available. A disabled client can be re-enabled by enrolling a verified device once issuance resumes. Compare the SHA-256 JWK thumbprint through an independently verified channel. Require MFA globally and complete MFA registration for the clinician. Consent requires a staff session established by a successful challenge for that exact login. After a password reset, start a new authorization. Enter the numeric Security login ID, provider number and the facility ID for an existing active membership. Confirm the exact login and key with the clinician. Enrolment enables the configured client and permits one assignment per key, lasting 90 days. The first successful proof-bound exchange activates the assignment. The page lists assignments and expiry, including expired assignments awaiting cleanup. Choose a grant by its issue time, scopes and the first 12 characters of its audit digest. Enrolment and device withdrawal share an assignment digest. Re-enrolment creates a new one. Every change requires a staff session, write permission and CSRFGuard.
6. Require a successful approval, profile read and logout in a synthetic clinic before enrolling a production device. A login-time default facility, a site label and matching numeric IDs cannot establish an entitlement.

## Facility assignment and scope

Release 2026.08 retired the website facility picker. After staff MFA, mobile consent displays the clinic assigned to the device. Each authorization and each protected call checks that exact provider and facility against the existing `provider_facility` membership and enabled `Facility` row. If the mapping is missing or disabled, access is denied. The mobile flow never creates a membership or assigns a default clinic. CARLOS Sites and Clinical Programs have separate identifiers.

A mobile scope grants no CARLOS role. The only scope is `profile.read`. It releases the provider's display name, the name of the assigned facility and the grant's expiry through `/mobile/v1/me`. The API exposes no provider directory and no patient data. OAuth 1.0a, SOAP and website credentials remain separate.

## Protocol and operations

Send form POSTs with an explicit Content-Length of at most 4,096 bytes. Use PKCE S256, an unpredictable state (RFC 6749 `VSCHAR`, including spaces), `response_mode=query` (or omitted), and the enrolled ES256 key. Proofs bind the exact externally configured URL without query or fragment and the HTTP method. Include the access-token hash on every protected request. Generate a unique proof ID for every call and synchronize clocks. The server accepts proofs up to 60 seconds old with up to five seconds of forward skew. It records one-way replay keys for 90 seconds. The audience is the issuer followed by `/mobile/v1`. The pending request expires in five minutes, the single-use code in 60 seconds, the opaque access token after at most 15 minutes, and the DPoP-bound rotating single-use refresh token after 2 hours idle or a 12-hour absolute shift ceiling. The server remembers only the refresh token replaced by the latest rotation. Presenting that token again with the enrolled key revokes the whole grant. An older or unknown refresh token is refused without revoking anything. If a refresh response is lost, the app holds only the replaced token, so its next refresh ends the grant and the clinician approves again. A failed password, an MFA challenge that runs out of retries, a password reset, a denial or the five-minute timeout ends the pending request; start again from the app. An incorrect one-time code within the retry limit keeps it. All initial approvals are explicit. There is no client secret, OIDC, dynamic registration or generic revocation endpoint.

| Operator action | Result after applying configuration and restarting where needed |
| --- | --- |
| Turn off `mobile.issuance` | Suspends new enrolments, approval, exchange, and refresh. Existing access tokens still expire normally. Profile, logout and administrative withdrawal remain available. |
| Revoke grant | Withdraws that grant and its refresh family. A lost logout response can be followed by 401. The browser remains signed in. |
| Revoke device | Removes that assignment and its pending requests, codes and grants. Reassignment needs fresh verification. A stale listing cannot remove a replacement assignment. |
| Revoke client | Atomically bumps `mobile_client.epoch`, immediately invalidating all existing assignments, and drains device rows in bounded batches. Re-enrol only after resolving the incident or updating a changed registration. |
| Turn off `mobile.enabled` | Stops mobile access and issuance. Startup bumps `mobile_client.epoch` and starts removing assignments. Maintenance continues bounded cleanup while disabled. Verify that the client has no assignments and that `lifecycle_state` has moved from `INVALIDATING` to `DISABLED`. Apply the change on every serving instance and wait for audit delivery before any rollback. |

Use `true` or `false` for the enable and issuance switches. Letter case and surrounding whitespace are ignored. An absent switch defaults to off. A malformed switch makes mobile unavailable. Correct the setting and restart. A malformed enable value preserves enrolments while account withdrawals still apply. Read-only administrators (`_admin` read without write) can inspect status and assignments on `/admin/mobile` without seeing enrolment or withdrawal forms.

`mobile.clientId` (default `carlos-mobileapp`) names the client that administration, maintenance and startup act on. Choose it before the first enrolment. To change it, revoke the client in administration first, apply the new value, restart and enrol again. Devices enrolled under the old value are otherwise left out of administration and cleanup.

If discovery returns `registration_mismatch`, compare the configured issuer, callback, audience and scopes with the enabled client. Restore the correct configuration or explicitly withdraw the client in administration before enrolling again. A planned issuance pause returns `temporarily_unavailable` to a verified callback with the request state and issuer. CDS import maintenance pauses new authorizations the same way; profile and logout stay available.

Client lifecycle state (`ACTIVE`, `INVALIDATING`, `DISABLED`), `epoch`, and `config_sha256` live in `mobile_client` rather than ephemeral Tomcat `work` directories, so routine Tomcat upgrades and container restarts preserve active clinician assignments while interrupted disables finish draining automatically on startup. Per-device row locking and `client_epoch` validation prevent normal clinician requests and per-account withdrawals from serializing behind a global client lock.

A profile read rechecks the grant, active device and client epoch after the independent read audit, immediately before releasing the result. A withdrawal committed by this final check withholds the response. Data already released cannot be recalled.

Review `OscarLog` for mobile approval, denial, exchange, refresh, profile read and withdrawal outcomes. The dedicated mobile maintenance scheduler drains `mobile_revocation` every 30 seconds (including while disabled) using `FOR UPDATE SKIP LOCKED` in bounded multi-batch passes. Each pass attempts an event at most once and continues past failures. The `OscarLog` insertion and outbox deletion share a transaction. Five failed deliveries quarantine that event. Monitor pending and quarantined depth without exposing references.

```sql
SELECT COUNT(*) AS pending, SUM(quarantined) AS quarantined, MIN(occurred_at) AS oldest_epoch FROM mobile_revocation;
SELECT COUNT(*) AS assignments FROM mobile_device;
SELECT COUNT(*) AS authorizations FROM mobile_authorization;
```

Administrative withdrawals retain the initiating login and the original event time through delivery. A profile read is recorded as `Mobile.profile` with the login and facility identifiers and a one-way digest of the grant. No patient number is returned in the API or written to diagnostic messages.

While enabled, bounded cleanup checks expired proofs, requests, grants (respecting `COALESCE(refresh_expires_at, expires_at)`), stale-epoch devices, and expired empty devices every 30 seconds using `FOR UPDATE SKIP LOCKED`. Delivery, cleanup and startup invalidation each have a five-second transaction timeout. Expiry checks also run on requests. Treat a growing or quarantined queue, cleanup error, database error, missing key or activation warning as an operator incident. Use the correlation ID and numeric database error in the application logs. A failed required audit withholds the response with `audit_unavailable`.

If mobile storage prevents an account change, the transaction rolls back so the account change stays uncommitted. Drain traffic and disable the feature, then retry the account operation through CARLOS. Keep mobile off while storage is repaired. Restart CARLOS with mobile still off to complete any interrupted withdrawal. Verify zero assignments and grants and a drained audit queue before enabling again. Confirm the old token fails. Preserve the additive schema and Flyway history. A binary downgrade needs an independent compatibility check of the older package, configuration, Flyway validation, report grants and export catalogue. Do not remove migration records or drop the tables to force a rollback.
