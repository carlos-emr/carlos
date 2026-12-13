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
5. Use a staff account with full administration rights to open `/admin/mobile` under the CARLOS context. Check the registration and issuance indicators even when no devices are listed. A mismatch blocks enrolment and leaves withdrawal available. A disabled client can be re-enabled by enrolling a verified device once issuance resumes. Compare the SHA-256 JWK thumbprint through an independently verified channel. Require MFA globally and complete MFA registration for the clinician. Consent requires a staff session established by a successful challenge for that exact login. After a password reset, start a new authorization. Enter the numeric Security login ID, provider number and an existing active facility membership. Confirm the exact login and key with the clinician. Enrolment enables the configured client and permits one assignment per key, lasting 90 days. The first successful proof-bound exchange activates the assignment. The page lists assignments and expiry, including expired assignments awaiting cleanup. Choose a grant by its issue time, scopes and the first 12 characters of its audit digest. Enrolment and device withdrawal share an assignment digest. Re-enrolment creates a new one. Every change requires a staff session, write permission and CSRFGuard.
6. Require a successful approval, profile read and logout in a synthetic clinic before clinical testing. Check local booking and status rules as described below. Validate those rules against a representative authorized visit in a staging copy with synthetic data before activating a production clinic. A login-time default facility, a site label and matching numeric IDs cannot establish an entitlement.

## Clinical eligibility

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
| AppointmentManager and OscarAppointmentDao | The old patient history pages before imposing provider and facility constraints. The new query binds the current provider and clinic and retains unresolved programs for explicit error handling. Offsets are internal to an ordered bounded scan. |
| DemographicManager | The existing bulk formatter always inserts a comma. The patient label method formats only the available name components and reports both missing to the caller. The mobile schedule rejects a missing required label before paging. |
| MobileClinicalService | Projects the existing day, appointment, bulk name and demographic header reads into allowlisted fields. It checks chart access and current links before releasing any references. |

Existing interface implementations retain their existing signatures. Default methods throw explicitly when the new operation is unsupported. A mobile scope grants no CARLOS role. The four scopes are `profile.read`, `schedule.read`, `patient.basic.read` and `appointment.history.read`. Names and cards require both schedule and basic access. History also needs its own scope. The API exposes no provider directory. OAuth 1.0a, SOAP and website credentials remain separate.

The day query excludes missing charts and charts marked `DE` even for a schedule without names. This happens before the row limit and snapshot. The schedule window spans seven clinic dates on either side of today. History covers the preceding 12 months through today. Starts include the offset. Durations include the last stored minute for native bookings. An imported visit uses an exclusive end until the scheduler archives a change to its clock times. Status-only edits preserve the convention. A historical entry can show its valid start and status when its duration was never stated. A day view still requires a valid duration. The server accounts for elapsed time across clock changes, uses the first occurrence of an ambiguous time and rejects nonexistent wall times. Pages contain up to 25 authorized visits. A history batch contains up to 100 source visits. The scan ceiling is 5,000 rows. Oversized results fail instead of truncating. Opaque cursors bind the grant, query and snapshot. On 409 discard all pages and restart the query. Cards and history require a current link to the original patient and visit.

## Protocol and operations

Send form POSTs with an explicit Content-Length of at most 4,096 bytes. Use PKCE S256, an unpredictable state and the enrolled ES256 key. Proofs bind the exact externally configured URL without query or fragment and the HTTP method. Include the access-token hash on every protected request. Generate a unique proof ID for every call and synchronize clocks. The server accepts proofs up to 60 seconds old with up to five seconds of forward skew. It records one-way replay keys for 90 seconds. The audience is the issuer followed by `/mobile/v1`. The pending request expires in five minutes, the single-use code in 60 seconds and the opaque grant after at most 15 minutes. All approvals are explicit. There is no client secret, refresh, OIDC, dynamic registration or generic revocation endpoint.

| Operator action | Result after applying configuration and restarting where needed |
| --- | --- |
| Turn off `mobile.issuance` | Suspends new enrolments, approval and exchange. Existing grants still expire normally. |
| Turn off `mobile.clinical` | Suspends clinical reads. Profile, logout and administrative withdrawal remain available. CDS import maintenance and pending clinical initialization also gate clinical access. |
| Revoke grant | Withdraws that grant. A lost logout response can be followed by 401. The browser remains signed in. |
| Revoke device | Removes that assignment and its pending requests, codes and grants. Reassignment needs fresh verification. A stale listing cannot remove a replacement assignment. |
| Revoke client | Removes all its assignments. Re-enrol only after resolving the incident or updating a changed registration. |
| Turn off `mobile.enabled` | Stops mobile access and issuance. Apply the change on every serving instance. Wait for committed invalidation and audit delivery before any rollback. |

Use `true` or `false` for the enable, issuance and clinical switches. Letter case and surrounding whitespace are ignored. An absent enable switch defaults to off. A malformed switch makes mobile unavailable. Correct the setting and restart. A malformed enable value preserves enrolments while account withdrawals still apply.

If discovery returns `registration_mismatch`, compare the configured issuer, callback, audience and scopes with the enabled client. Restore the correct configuration or explicitly withdraw the client in administration before enrolling again. A planned issuance pause returns `temporarily_unavailable` to a verified callback with the request state and issuer.

Use a single active deployment for the pilot. Drain traffic before switching configuration. Keep the activation marker under `BASE_DOCUMENT_DIR` and its second copy under the Tomcat base’s `work` directory on independent writable storage. Ordinary restarts keep assignments and replay protection. Disable clears each copy independently and attempts database invalidation even if either file update fails. Removing either copy forces fresh enrolment at startup. Every disabled startup retries invalidation, even when the marker is already gone. A missing or inactive marker also forces invalidation before the next activation. Investigate any startup error and verify that no assignments survive before restoring access. Never copy active markers between deployments. If all three storage locations are unavailable during disable, remove both markers before restoring service.

Protected reads recheck the grant, active device and client after the independent read audit, immediately before releasing the result. A withdrawal committed by this final check withholds the response. Data already released cannot be recalled.

Review `OscarLog` for mobile approval, denial, exchange, read and withdrawal outcomes. The audit consumer retries every 30 seconds, including while disabled. Its event ID identifies the delivery. Deletion of a pending item and the corresponding audit insertion share a transaction. Monitor queue depth and oldest time without exposing references.

```sql
SELECT COUNT(*) AS pending, MIN(occurred_at) AS oldest_epoch FROM mobile_revocation;
SELECT COUNT(*) AS assignments FROM mobile_device;
SELECT COUNT(*) AS authorizations FROM mobile_authorization;
```

Administrative withdrawals retain the initiating login and the original event time through delivery. Successful schedule reads record the validated clinic date without the cursor or raw query. Successful card and history reads identify the chart in the patient audit report. No patient number is returned in the API or written to diagnostic messages.

While enabled, bounded cleanup checks expired proofs, requests, grants and assignments every 30 seconds. It drains up to 5,000 expired authorizations before deleting up to 500 empty expired devices. A busy client is retried on the next pass. Delivery, cleanup and startup invalidation each have a five-second transaction timeout. A registration locked during startup leaves mobile suspended until the next successful reconciliation. Expiry checks also run on requests. Treat a growing queue, cleanup error, database error, missing key or activation warning as an operator incident. Use the correlation ID and numeric database error in the application logs. For mapping errors check the status catalogue and program relationships locally. Shared storage or audit errors briefly suppress clinical features in discovery. A single unresolved appointment affects only that read. A failed required audit must withhold the response.

If mobile storage prevents an account change, keep the change uncommitted. Drain traffic and disable the feature, check the activation marker and retry the account operation through CARLOS. Keep mobile off while storage is repaired. Restart CARLOS with mobile still off to complete any interrupted withdrawal. Verify zero assignments and grants and a drained audit queue before enabling again. Confirm the old token fails. Preserve the additive schema and Flyway history. A binary downgrade needs an independent compatibility check of the older package, configuration, Flyway validation, report grants and export catalogue. Do not remove migration records or drop the tables to force a rollback.

See the [synthetic test procedure and evidence](testing/mobile-7217/README.md) and the [dependency tree diff](testing/mobile-7217/dependency-tree.diff).
