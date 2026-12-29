<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->
<!-- Copyright (c) 2026 CARLOS Contributors -->

# Pan-Canadian SMART and FHIR R4 delivery plan

[Issue #7484](https://github.com/carlos-emr/carlos/issues/7484) tracks the full rollout. The release/2026.08 milestone is Phase 1. MariaDB remains the clinical source of truth. Requests continue through the terminal SMART filter, CARLOS services and JPA. Keep the AGPL-3.0-or-later boundary and the existing HAPI R4 structures and JSON support.

## Ontario upgrade preflight

Before cutover, check existing `private_key_jwt` registrations for remote key URLs with a query string. The new verifier rejects these URLs. This query lists affected remote-only registrations without printing the URLs.

```sql
SELECT client_id, enabled
FROM fhir_smart_client
WHERE auth_method = 'private_key_jwt'
  AND NULLIF(TRIM(jwks_json), '') IS NULL
  AND LOCATE('?', jwks_uri) > 0;
```

For each result, obtain a query-free HTTPS key URL or inline public JWKS from the partner and update the registration in SMART clients. Removing a tenant query by hand could select another tenant's keys. Updating a registration preserves its enabled or disabled state. For each enabled client, verify an authorization code exchange and, where enabled, a refresh before reopening traffic.

If an older response contains malformed JSON or names a patient that cannot be verified against its referral, FHIR returns `entered-in-error` without answers. Download and print return HTTP 409 for a conflicting patient, missing or malformed response, unsafe text, more than 500 items, nesting deeper than 16 levels below a top-level item, or a label or answer longer than 65,536 characters. No partial packet is issued. Have the clinic review the original response and correct or split it through the clinical workflow before generating the packet.

### Review legacy Task cancellations

The previous Ontario handler could mark a ServiceRequest `revoked` when the partner cancelled only its Task. The new handler treats that stored status as terminal and rejects replacement Tasks with HTTP 409. Before cutover, stop traffic and all writers, including retry workers. Keep them stopped through migration and the reviews below. Identify candidates using this read-only query.

```sql
SELECT id, workflow_kind, lastUpdateDate
FROM ereferral_request
WHERE BINARY status = 'revoked' AND BINARY task_status = 'cancelled'
  AND revoked = 0 AND revoked_at IS NULL;
```

The query cannot establish that a referral is open. Have the clinic verify the order, cancellation and subsequent messages with the sender. Leave genuine revocations, closed orders and uncertain cases untouched. For each confirmed open order, record clinical approval and the current ServiceRequest status (`active` or `on-hold`). Never infer it from the cancelled Task.

After migration, an authorized operator can restore one approved row in a dedicated MariaDB session. Set `@confirmed_id` to the internal row ID, `@reviewed_at` to its exact reviewed `lastUpdateDate` including milliseconds, `@confirmed_status` to the approved status and `@actor` to the operator's CARLOS provider number. The Task remains cancelled until a replacement arrives.

```sql
START TRANSACTION;
SET @review_id = UUID();
UPDATE ereferral_request
SET status = @confirmed_status, lastUpdateUser = @actor, lastUpdateDate = UTC_TIMESTAMP(3)
WHERE id = @confirmed_id AND lastUpdateDate = @reviewed_at
  AND BINARY status = 'revoked' AND BINARY task_status = 'cancelled'
  AND revoked = 0 AND revoked_at IS NULL
  AND BINARY @confirmed_status IN ('active', 'on-hold')
  AND CHAR_LENGTH(TRIM(@actor)) BETWEEN 1 AND 16;
SET @changed = ROW_COUNT();
INSERT INTO fhir_smart_audit_log
    (created_at, provider_no, demographic_no, operation, outcome, correlation_id, lastUpdateUser)
SELECT UTC_TIMESTAMP(3), @actor, demographic_no, 'EREFERRAL_TASK_CANCELLATION_RECONCILED',
       'SUCCESS', @review_id, @actor
FROM ereferral_request WHERE id = @confirmed_id AND @changed = 1;
SELECT @changed AS referrals_updated, ROW_COUNT() AS audits_written, @review_id AS correlation_id;
```

Run `COMMIT` only if both counts are one and no error occurred. Record the correlation ID with the approval. Otherwise run `ROLLBACK` and review the case again. Complete the pending correction check separately. Run the in-person referral query below **after** these repairs so it includes restored referrals and their new timestamps. Once traffic resumes, ask the sender to retry any blocked replacement Task.

A rejected Task closes the referral. FHIR shows the Task as `rejected`, the ServiceRequest as `revoked` (terminated before fulfillment) and the Appointment as `cancelled`. Rejection preserves the clinical record. Only the separate revocation workflow erases data and removes the order from searches.

### Check pending corrections

Keep retry workers stopped during cutover. Older Ontario versions could leave a retry queued after a later correction replaced the one it described. Migration `V1.0.59.114` cancels an undelivered `mh-rec-` notification if the same referral has a later processed correction or reconciliation notification in the message log. The migration uses log insertion order and records `RECONCILIATION_SUPERSEDED`. It preserves sent messages. If an earlier attempt was in flight, confirm receipt with the partner before resuming delivery. A pending review also retires any prior reconciliation retry when the clinician confirms the current correction.

Ontario's legacy database can match two referral IDs that differ in letter case. FHIR treats them as distinct. Before cutover, identify pending rows whose saved message lacks a matching ServiceRequest or a source message ID. This query returns only internal row numbers.

```sql
SELECT r.id
FROM ereferral_request AS r
WHERE r.revoked = 0 AND r.status = 'data-correction-pending'
  AND (NULLIF(TRIM(JSON_VALUE(r.payload_json, '$.entry[0].resource.id')), '') IS NULL
       OR NOT EXISTS (
          SELECT 1
          FROM JSON_TABLE(IF(JSON_VALID(r.payload_json), r.payload_json, '{}'),
                          '$.entry[*].resource' COLUMNS (
                              kind VARCHAR(64) PATH '$.resourceType',
                              resource_id VARCHAR(512) PATH '$.id'
                          )) AS item
          WHERE item.kind = 'ServiceRequest'
            AND BINARY item.resource_id = BINARY r.fhir_service_request_id
       ));
```

Leave these referrals pending. Have the clinic verify the patient and order with the sender and obtain a replacement correction using the exact referral ID and a new MessageHeader ID. Never change case or rewrite the stored message to force a match. On the detail page, match the displayed message ID to the sender's correction before marking it reconciled. The button is unavailable when the message cannot be identified.

### Reconcile pending in-person referrals

The previous Ontario handler did not store the Task's `need-to-be-seen` flag. A later Task carrying the original eConsult code without the flag could change a converted referral back to `ECONSULT`. Completing the Task could also mark the referral completed and overwrite a partner hold while the visit was still pending. Before switching versions, have the clinic check candidates of both workflow kinds against the sender's Task history and current appointment records. The migration defaults the new flag to false because the existing rows alone cannot establish whether an in-person visit is still required.

```sql
SELECT id, workflow_kind, status, task_status, lastUpdateDate
FROM ereferral_request
WHERE workflow_kind IN ('ECONSULT', 'EREFERRAL')
  AND ((status = 'completed' AND task_status = 'completed')
       OR status NOT IN ('completed', 'rejected', 'revoked', 'entered-in-error'))
  AND revoked = 0 AND revoked_at IS NULL;
```

Leave unconverted eConsults, genuinely completed visits, revoked referrals and uncertain cases untouched. For each **confirmed pending** conversion, record the clinical approval. If the stored status is `completed`, have the clinic confirm the current ServiceRequest status (`active` or `on-hold`) with the sender. The repair sets the workflow to `EREFERRAL` and marks the visit as required. It preserves every open status, including pending correction review, and leaves the Task status unchanged.

After migration, with traffic and writers still stopped, an authorized operator can run the transaction one row at a time in a dedicated MariaDB session. Set `@confirmed_id` and `@reviewed_at` from the reviewed row and `@actor` to the operator's CARLOS provider number. Before each transaction, set `@confirmed_status` to the clinic-approved `active` or `on-hold` for a stored `completed` conversion, or to `NULL` for an open referral.

```sql
START TRANSACTION;
UPDATE ereferral_request
SET workflow_kind = 'EREFERRAL', needs_in_person_visit = 1,
    status = IF(status = 'completed', @confirmed_status, status),
    lastUpdateUser = @actor, lastUpdateDate = UTC_TIMESTAMP(3)
WHERE id = @confirmed_id AND lastUpdateDate = @reviewed_at
  AND workflow_kind IN ('ECONSULT', 'EREFERRAL') AND needs_in_person_visit = 0
  AND ((status = 'completed' AND task_status = 'completed'
        AND BINARY @confirmed_status IN ('active', 'on-hold'))
       OR status NOT IN ('completed', 'rejected', 'revoked', 'entered-in-error'))
  AND revoked = 0 AND revoked_at IS NULL AND CHAR_LENGTH(TRIM(@actor)) BETWEEN 1 AND 16;
SET @changed = ROW_COUNT();
INSERT INTO fhir_smart_audit_log
    (created_at, provider_no, demographic_no, operation, outcome, correlation_id, lastUpdateUser)
SELECT UTC_TIMESTAMP(3), @actor, demographic_no, 'EREFERRAL_CONVERSION_RECONCILED', 'SUCCESS', UUID(), @actor
FROM ereferral_request WHERE id = @confirmed_id AND @changed = 1;
SELECT @changed AS referrals_updated, ROW_COUNT() AS audits_written;
```

Run `COMMIT` only if both counts are one and no error occurred. Otherwise run `ROLLBACK` and review the case again. After reopening traffic, confirm appointment delivery with the sender. Subsequent Task notifications can omit the extension. An explicit false clears the visit request. A completed Task without an outstanding visit request stays terminal. During correction review, CARLOS keeps the latest nonterminal workflow status separately. Reconciliation restores that status, including any partner hold. A status notice may repeat existing order fields. During review, a nonterminal update carrying new clinical details or a questionnaire returns HTTP 409. Send a replacement data correction or retry the update after reconciliation. If another correction arrives while the detail page is open, the earlier form returns HTTP 409. Reload and review the new correction before submitting again. Legacy pending rows retain a known Task hold and otherwise resume as active. An authoritative ServiceRequest completion closes the referral.

For direct delivery, a reconciliation notification identifies the Patient by the Ontario health number supplied with the correction. CARLOS keeps that verified number on the clinical referral so later status updates cannot change the intended patient. A replacement correction replaces the number, revocation erases it, and every delivery checks it against the current chart. For older records without a saved number, only the original correction can supply it. If the message lacks a verifiable number, the worker holds the notification in the eReferral dead-letter queue. Confirm the referral with the partner and obtain a corrected message before retrying. A new correction cancels older undelivered reconciliation notifications, including those in the dead-letter queue. Check with the partner if an earlier delivery was already in progress. Do not requeue a superseded notification after a terminal status. Local review and its audit record remain committed even when delivery fails.

The clarification message form requires an enabled direct HTTPS partner endpoint. A relative provincial gateway path alone does not enable direct delivery. If the route becomes unavailable after a clinician opens the form, submission returns HTTP 409 without recording the message as sent.

## Release milestone

1. Apply the common Flyway migration before starting the new application. It preserves Ontario clients, keys, launches and grants. On upgrade SMART starts enabled only if both previous switches were on and `ereferral_config.fhir_base_url` is a canonical HTTPS URL ending in `/fhir/r4`. The migration copies the normalized issuer and token lifetimes once. If the legacy path uses different casing, SMART stays disabled and its issuer stays blank. The original Ontario URL remains in eReferral settings. Fresh clinics start disabled. The old Ontario audit history remains in `ereferral_audit_log`. New events from the shared audit service go to `fhir_smart_audit_log`. Audit exports spanning the upgrade need both sources.
2. Use Administration → SMART-on-FHIR (Ontario SMART & eReferral in ON) → SMART clients with `_admin.smart`. Register a confidential client, provision a signing key, and set the externally reachable HTTPS issuer ending in `/fhir/r4`. Enable SMART and save. The Ontario messaging source URL remains in eReferral settings. Changing it no longer changes the SMART issuer. Absolute local Patient references use the SMART issuer. A partner Patient ID, even a numeric one, identifies a patient on that server. Bundle the matching Patient with its full URL and Ontario health number.
3. Verify discovery, metadata and public JWKS. From a native MFA clinician session, submit a CSRF-protected same-origin HTTPS POST to `/smart/launch` with `demographicNo` in the form body. Pass only the returned `iss` and `launch` to the trusted app launch URL. Use S256 PKCE and consent to read a synthetic Patient. Verify that a different patient and a locked chart are denied. Outside Ontario, assert no eReferral or ONE ID access. In Ontario, exercise referral reads and revoked referral tombstones with the master switch on. Direct messaging also requires its own switch.

The migration adds an indexed, invisible virtual column `demographic.fhir_hin` for FHIR identifier searches. Allow time to build its index on the full patient table. The stored HIN stays unchanged. Ontario referral matching verifies the issuer and ten-digit health number against the original record after the indexed lookup. The [Ontario validation manual](https://www.ontario.ca/files/2024-10/moh-health-card-validation-reference-manual-en-2024-10-10.pdf) distinguishes the lifetime health number from the card version. An optional two-letter version cannot resolve duplicate charts.

Authorization codes and session-bound access tokens require the issuing node to retain a live session binding. Route consent, token exchange and API requests to that node. Logout or expiry invalidates the browser binding even if database cleanup fails. Cleanup targets only this session’s launch handles and non-offline grants. Other sessions on this or another node remain active. Restart, node changes or cache eviction require reauthorization. Issued offline refresh families remain subject to the normal account and grant checks.

For ServiceRequest searches, CARLOS stores the placer identifier value without its system. Cross-chart searches accept one exact value and preserve punctuation and case. A system-qualified token without a patient filter or patient-bound grant returns HTTP 400. Within one patient, the existing lookup ignores the qualifier and matches either the placer value or the order’s logical ID.

DocumentReference searches can return an empty page with a next link when access checks filter out a full batch. Follow the opaque next link unchanged, including after a POST search. The cursor is tied to the grant and search, expires after five minutes and requires the same node. Restart the search if it expires. A missing Bundle.total means the full authorized count is unknown.

## Shutdown and recovery

* Before the initial backup and migration, block SMART traffic and administrative changes, then stop all legacy writers. Keep old nodes stopped through migration. Verify the effective issuer and both legacy switches against the new SMART settings before starting new nodes and reopening traffic. Mixed-version operation can lose configuration changes during the one-time backfill.

* To stop traffic, disable SMART in the platform form. Disabling SMART preserves client registrations, signing keys and audit history, and immediately revokes all active SMART grants and unconsumed launch handles (`SMART_PLATFORM_DISABLED`) so clinicians must re-authorize once SMART is re-enabled. Changing the issuer also revokes grants and launches, including legacy grants preserved during a disabled upgrade. Manual revocation actions remain available even while access is disabled.
* Take a verified, consistent backup before migration. Prefer a forward fix on the migrated schema. The previous WAR will reject a future migration at startup. To roll back, quiesce traffic and use the supported recovery procedure to restore a matched database and application version. Reconcile any writes since the backup before restoring service. Keep Flyway validation enabled.
* Keep SMART traffic blocked during recovery and on re-upgrade. Check the active version's issuer and switches before admitting traffic in each direction. Legacy Ontario uses both switches in `ereferral_config`. The new application reads `fhir_smart_config` and only backfills it once. Explicitly carry forward the operator's most recent decision.
* Reconcile revocations, account changes and MFA resets performed during recovery. Older versions skip non-Ontario grant withdrawal. Revoke all affected grants and pending launches in the current version before reopening SMART. If the affected accounts cannot be established, revoke all grants and launches first.

## Follow-up milestones

| Phase | Work | Exit evidence |
| --- | --- | --- |
| 0, remaining standards work | Confirm identifier URIs with provincial partners, pin offline CA Core+ and IPS packages and align partial dates with #7177. | Offline profile fixtures and date precision tests |
| 2 | Register providers and their supported searches. Preserve repeated GET and POST predicates, negotiate JSON, and implement conditional reads and DAO paging. | Metadata parity, invalid search rejection, 304 and 406 tests |
| 3 | Expand patient and provider projections, add allergies, conditions, medications, immunizations and chart-protected binary streaming. | ON and BC profile validation, indexed query plans and cross-patient isolation |
| 4 | Add labs, vitals, encounters and clinic workflows with distinct resource IDs. Decide lab indexing and optional patient summaries with the clinical teams. | Bounded queries and preserved Ontario tombstones |
| 5 | Add backend services, granular scopes and standalone launch. Resolve mobile OAuth interoperability before enabling new grant types. | Inferno and authorization isolation tests |
| 6 | Introduce opt-in writes through transactional services, with validation, privilege checks, concurrency and audit. Coordinate DHIR migration with #3972. | Write conflicts and rollback tests, DSTU3 removal and dependency gates |

Phase 1 does not assert CA Core+ profile conformance. The standalone and backend switches are reserved and remain off.
