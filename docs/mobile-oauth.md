# CARLOS EMR mobile access pilot

Before replacing a WAR or migrating a database, follow the [CDS upgrade checks](cds-import-operator-guide.md#completion-reports-and-recovery). Complete or reconcile every unfinished import on the original build first. A WAR change can invalidate the import ruleset fingerprint and prevent resumption even when mobile is disabled. Direct WAR deployments need this check before shutdown.

The [OpenAPI document](carlos-mobile.openapi.yaml) describes the read-only API. The installation starts with all three switches off. The client is the public client `carlos-mobileapp`. This change covers the WAR, clinic administration and a synthetic HTTPS receiver. There are no app binaries, device keys, domain association files, photography or clinical write permissions in this release.

## Prepare one clinic

1. Back up the clinic and its configuration. Apply the common and provincial migrations, run Flyway validation and compare the appropriate [schema contract](../database/mysql/schema-contract). Ensure the document directory is persistent, writable and private to the clinic. Keep the installation's existing encryption key available across restarts.
2. Verify the public HTTPS origin, context and exact callback with the operator of the approved client. Configure the reverse proxy with its trusted external scheme, host and port. The issuer controls discovery, proof URLs, redirects and audience. Never derive an issuer from incoming forwarding headers. Do not log query strings, request bodies, authorization headers, proofs, cookies or callback traffic. The callback must consume the code without loading third-party resources.
3. Apply the following **synthetic example** in the CARLOS properties override. A packaged installation uses `/etc/carlos-emr/carlos.properties`. Replace the example hosts and zone, leave clinical reads off and restart CARLOS. Never use a local receiver in production.

```properties
mobile.enabled=true
mobile.issuer=https://clinic.example/carlos
mobile.redirect=https://mobile.example/return
mobile.zone=America/Toronto
mobile.issuance=true
mobile.clinical=false
mobile.chartNumber=false
```

4. Verify external discovery at `https://clinic.example/.well-known/oauth-authorization-server/carlos`. The packaged nginx configuration maps that exact URL to `/carlos/.well-known/oauth-authorization-server` on the CARLOS upstream. For a root deployment use an issuer without a trailing slash and serve `/.well-known/oauth-authorization-server` directly. For another context, substitute that path in both locations. Confirm exact endpoint URLs, `no-store` and the expected issuer before enrolling anyone.
5. Use a staff account with full administration rights to open `/admin/mobile` under the CARLOS context. Check the registration and issuance indicators even when no devices are listed. A mismatch blocks enrolment and leaves withdrawal available. A disabled client can be re-enabled by enrolling a verified device once issuance resumes. Compare the SHA-256 JWK thumbprint through an independently verified channel. Require MFA globally and complete MFA registration for the clinician. Consent requires a staff session established by a successful challenge for that exact login. After a password reset, start a new authorization. Enter the numeric Security login ID, provider number and the facility ID for an existing active membership. Confirm the exact login and key with the clinician. Enrolment enables the configured client and permits one assignment per key, lasting 90 days. The first successful proof-bound exchange activates the assignment. The page lists assignments and expiry, including expired assignments awaiting cleanup. Choose a grant by its issue time, scopes and the first 12 characters of its audit digest. Enrolment and device withdrawal share an assignment digest. Re-enrolment creates a new one. Every change requires a staff session, write permission and CSRFGuard.
6. Require a successful approval, profile read and logout in a synthetic clinic before clinical testing. Check local booking and status rules as described below. Validate those rules against a representative authorized visit in a staging copy with synthetic data before activating a production clinic. A login-time default facility, a site label and matching numeric IDs cannot establish an entitlement.

## Clinical eligibility

Release 2026.08 retired the website facility picker. After staff MFA, mobile consent displays the clinic assigned to the device. Each authorization and read checks that exact provider and facility against the existing `provider_facility` membership and enabled `Facility` row. If the mapping is missing or disabled, access is denied. The mobile flow never creates a membership or assigns a default clinic. CARLOS Sites and Clinical Programs have separate identifiers.

Release 2026.08 assigns patient program index 0 by default and retires legacy program filtering. That index carries no facility information. The mobile check uses the appointment’s own positive program ID and its recorded facility, independently of the legacy UI settings. An eligible appointment with no reliable mapping fails the read with HTTP 503.

Only clinics that reliably record a program on every eligible booking path can opt in. Check single, recurring, imported, rescheduled and externally booked appointments separately against the site's authoritative records. Verify that the appointment program resolves through `ProgramDao.getProgram` to the intended facility. Keep clinical reads suspended for sites with uncertain provenance. Do not fill gaps with scheduling locations or a default facility.

The installed test uses the existing SOAP `ScheduleService.addAppointment` integration with an explicit `AppointmentTransfer.programId`. The standard day view and REST new-appointment converter can record zero. Sites using those paths must leave clinical access off until they can reliably record the actual program. Test all enabled integrations with a synthetic clinic first. The mobile API has no booking operation.

Fresh CDS imports store the sender’s status separately and initially leave the local status empty. Review each imported visit against the source, confirm its program and use the clinic scheduling workflow to assign the correct local status before enabling reads. An empty or unknown local code on an eligible visit returns `status_mapping_unavailable`. Never infer a local code from the sender’s free text.

A synthetic clinic with matching local status definitions can add these settings and restart.

```properties
mobile.facilityMapping=program
mobile.statuses=t:booked,T:booked,h:booked,H:arrived,P:in_progress,B:completed,E:exclude,a:exclude,b:exclude,c:exclude,d:exclude,e:exclude,f:exclude
mobile.clinical=true
```

Map each local first-character code explicitly. In the Java properties override, escape non-ASCII prefixes. For example, `mobile.statuses=\u00E9:arrived` maps é to the arrived label. Comma and colon delimit the mapping and cannot themselves serve as status keys. Reconcile those codes in the clinic before activation. The exact catalogue row determines activity when available. A variant without its own row inherits the base code’s activity. Both use the mapped prefix for the translated label. The four response codes are `booked`, `arrived`, `in_progress` and `completed`. Use `exclude` to omit other known ineligible codes. Cancelled, deleted and missed prefixes C, D and N are always excluded. Inactive codes may describe historical visits but never appear in the active legend. Labels are fixed English and French translations. Unknown eligible codes and unresolved programs fail the request with 503. Only turn on `mobile.chartNumber` if the clinic authorizes the chart number as the secondary identifier. Insurance numbers are never used.

| Existing layer | Reason for the additional method |
| --- | --- |
| ScheduleManager | The legacy list is capped at 100. The catalogue method reuses the complete active or historical status list. |
| AppointmentPatientAccess | The strict variant propagates policy failures so an unavailable check cannot become a successful empty result. |
| AppointmentManager and OscarAppointmentDao | The old patient history pages before imposing provider and facility constraints. The new query binds the current provider and clinic and retains unresolved programs for explicit error handling. The query scans bounded batches using the date, start time and appointment ID as the keyset. |
| DemographicManager | The existing bulk formatter always inserts a comma. The patient label method formats only the available name components and reports both missing to the caller. The mobile schedule rejects a missing required label before paging. |
| MobileClinicalService | Projects the existing day, appointment, bulk name and demographic header reads into allowlisted fields. It checks chart access and current links before releasing any references. |

Existing interface implementations retain their existing signatures. Default methods throw explicitly when the new operation is unsupported. A mobile scope grants no CARLOS role. The four scopes are `profile.read`, `schedule.read`, `patient.basic.read` and `appointment.history.read`. Names and cards require both schedule and basic access. History also needs its own scope. The API exposes no provider directory. OAuth 1.0a, SOAP and website credentials remain separate.

The day query excludes missing charts and charts marked `DE` even for a schedule without names. This happens before keyset paging. The schedule window spans seven clinic dates on either side of today. History covers the preceding 12 months through today. Starts include the offset. Durations include the last stored minute for native bookings. An imported visit carries its recorded CDS end-time convention (`nativeEnd` inclusive vs. exclusive end) until the scheduler archives a change to its clock times. Status-only edits preserve the convention. A historical entry can show its valid start and status when its duration was never stated. A day view still requires a valid duration. The server accounts for elapsed time across clock changes, uses the first occurrence of an ambiguous time and rejects nonexistent wall times. Cards and history require a current link to the original patient and visit.

Schedule and history pages contain up to 25 authorized visits. The last page includes `"nextCursor": null`. Each read scans the requested window in SQL keyset batches of 100, up to 50 batches. The scan advances from the last database row even when chart restrictions hide the entire batch. If the server cannot establish the complete result within the scan budget, it returns 503.

Each opaque cursor binds the grant, query, clinic day window, last returned visit and a fingerprint of the ordered, authorized results. On continuation the server recomputes that fingerprint in a fresh read transaction. If a visit moves across the boundary or the authorized results otherwise change, the server returns `409 snapshot_changed`. Discard all pages and restart the query.

## Protocol and operations

Send form POSTs with an explicit Content-Length of at most 4,096 bytes. Use PKCE S256, an unpredictable state (RFC 6749 `VSCHAR`, including spaces), `response_mode=query` (or omitted), and the enrolled ES256 key. Proofs bind the exact externally configured URL without query or fragment and the HTTP method. Include the access-token hash on every protected request. Generate a unique proof ID for every call and synchronize clocks. The server accepts proofs up to 60 seconds old with up to five seconds of forward skew. It records one-way replay keys for 90 seconds. The audience is the issuer followed by `/mobile/v1`. The pending request expires in five minutes, the single-use code in 60 seconds, the opaque access token after at most 15 minutes, and the DPoP-bound rotating single-use refresh token after 2 hours idle or a 12-hour absolute shift ceiling. The server remembers only the refresh token replaced by the latest rotation. Presenting that token again with the enrolled key revokes the whole grant. An older or unknown refresh token is refused without revoking anything. If a refresh response is lost, the app holds only the replaced token, so its next refresh ends the grant and the clinician approves again. A failed password, an MFA challenge that runs out of retries, a password reset, a denial or the five-minute timeout ends the pending request; start again from the app. An incorrect one-time code within the retry limit keeps it. All initial approvals are explicit. There is no client secret, OIDC, dynamic registration or generic revocation endpoint.

| Operator action | Result after applying configuration and restarting where needed |
| --- | --- |
| Turn off `mobile.issuance` | Suspends new enrolments, approval, exchange, and refresh. Existing access tokens still expire normally. |
| Turn off `mobile.clinical` | Suspends clinical reads. Profile, logout and administrative withdrawal remain available. CDS import maintenance and pending clinical initialization also gate clinical access. |
| Revoke grant | Withdraws that grant and its refresh family. A lost logout response can be followed by 401. The browser remains signed in. |
| Revoke device | Removes that assignment and its pending requests, codes and grants. Reassignment needs fresh verification. A stale listing cannot remove a replacement assignment. |
| Revoke client | Atomically bumps `mobile_client.epoch`, immediately invalidating all existing assignments, and drains device rows in bounded batches. Re-enrol only after resolving the incident or updating a changed registration. |
| Turn off `mobile.enabled` | Stops mobile access and issuance. Startup bumps `mobile_client.epoch` and starts removing assignments. Maintenance continues bounded cleanup while disabled. Verify that the client has no assignments and that `lifecycle_state` has moved from `INVALIDATING` to `DISABLED`. Apply the change on every serving instance and wait for audit delivery before any rollback. |

Use `true` or `false` for the enable, issuance, clinical and chart number switches. Letter case and surrounding whitespace are ignored. An absent switch defaults to off. A malformed switch makes mobile unavailable. Correct the setting and restart. A malformed enable value preserves enrolments while account withdrawals still apply. Read-only administrators (`_admin` read without write) can inspect status and assignments on `/admin/mobile` without seeing enrolment or withdrawal forms.

`mobile.clientId` (default `carlos-mobileapp`) names the client that administration, maintenance and startup act on. Choose it before the first enrolment. To change it, revoke the client in administration first, apply the new value, restart and enrol again. Devices enrolled under the old value are otherwise left out of administration and cleanup. `mobile.referenceKeyId` (default `k1`) is a label written into references and cursors. It does not select or rotate a key: every reference is sealed and opened with the installation's existing encryption key.

If discovery returns `registration_mismatch`, compare the configured issuer, callback, audience and scopes with the enabled client. Restore the correct configuration or explicitly withdraw the client in administration before enrolling again. A planned issuance pause returns `temporarily_unavailable` to a verified callback with the request state and issuer.

Client lifecycle state (`ACTIVE`, `INVALIDATING`, `DISABLED`), `epoch`, and `config_sha256` live in `mobile_client` rather than ephemeral Tomcat `work` directories, so routine Tomcat upgrades and container restarts preserve active clinician assignments while interrupted disables finish draining automatically on startup. Per-device row locking and `client_epoch` validation prevent normal clinician requests and per-account withdrawals from serializing behind a global client lock.

Protected reads recheck the grant, active device and client epoch after the independent read audit, immediately before releasing the result. A withdrawal committed by this final check withholds the response. Data already released cannot be recalled.

Review `OscarLog` for mobile approval, denial, exchange, refresh, read and withdrawal outcomes. The dedicated mobile maintenance scheduler drains `mobile_revocation` every 30 seconds (including while disabled) using `FOR UPDATE SKIP LOCKED` in bounded multi-batch passes. Each pass attempts an event at most once and continues past failures. The `OscarLog` insertion and outbox deletion share a transaction. Five failed deliveries quarantine that event. Monitor pending and quarantined depth without exposing references.

```sql
SELECT COUNT(*) AS pending, SUM(quarantined) AS quarantined, MIN(occurred_at) AS oldest_epoch FROM mobile_revocation;
SELECT COUNT(*) AS assignments FROM mobile_device;
SELECT COUNT(*) AS authorizations FROM mobile_authorization;
```

Administrative withdrawals retain the initiating login and the original event time through delivery. Successful schedule reads record the validated clinic date without the cursor or raw query. Successful card and history reads identify the chart in the patient audit report. No patient number is returned in the API or written to diagnostic messages.

While enabled, bounded cleanup checks expired proofs, requests, grants (respecting `COALESCE(refresh_expires_at, expires_at)`), stale-epoch devices, and expired empty devices every 30 seconds using `FOR UPDATE SKIP LOCKED`. Delivery, cleanup and startup invalidation each have a five-second transaction timeout. Expiry checks also run on requests. Treat a growing or quarantined queue, cleanup error, database error, missing key or activation warning as an operator incident. Use the correlation ID and numeric database error in the application logs. Shared storage or audit errors (including JPA `PersistenceException` and unsupported schedule fallbacks) record an audit row and suppress clinical features in discovery for every user for 30 seconds, each time they recur. A CDS import ledger whose recorded end-time convention is missing or contradictory is reported the same way; only a damaged ledger causes this. A single unresolved appointment affects only that read. A failed required audit must withhold the response.

If mobile storage prevents an account change, the transaction rolls back so the account change stays uncommitted. Drain traffic and disable the feature, then retry the account operation through CARLOS. Keep mobile off while storage is repaired. Restart CARLOS with mobile still off to complete any interrupted withdrawal. Verify zero assignments and grants and a drained audit queue before enabling again. Confirm the old token fails. Preserve the additive schema and Flyway history. A binary downgrade needs an independent compatibility check of the older package, configuration, Flyway validation, report grants and export catalogue. Do not remove migration records or drop the tables to force a rollback.

See the [synthetic test procedure and evidence](testing/mobile-7217/README.md) and the [dependency tree diff](testing/mobile-7217/dependency-tree.diff).
