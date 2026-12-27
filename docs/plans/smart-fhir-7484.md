<!-- SPDX-License-Identifier: AGPL-3.0-or-later -->
<!-- Copyright (c) 2026 CARLOS Contributors -->

# Pan-Canadian SMART and FHIR R4 delivery plan

[Issue #7484](https://github.com/carlos-emr/carlos/issues/7484) tracks the full rollout. The release/2026.08 milestone is Phase 1. MariaDB remains the clinical source of truth. Requests continue through the terminal SMART filter, CARLOS services and JPA. Keep the AGPL-3.0-or-later boundary and the existing HAPI R4 structures and JSON support.

## Release milestone

1. Apply the common Flyway migration before starting the new application. It preserves Ontario clients, keys, launches and grants. On upgrade SMART starts enabled only if both previous switches were on and `ereferral_config.fhir_base_url` is a canonical HTTPS URL ending in `/fhir/r4`. The migration copies the normalized issuer and token lifetimes once. If the legacy path uses different casing, SMART stays disabled and its issuer stays blank. The original Ontario URL remains in eReferral settings. Fresh clinics start disabled. The old Ontario audit history remains in `ereferral_audit_log`. New events from the shared audit service go to `fhir_smart_audit_log`. Audit exports spanning the upgrade need both sources.
2. Use Administration → SMART-on-FHIR (Ontario SMART & eReferral in ON) → SMART clients with `_admin.smart`. Register a confidential client, provision a signing key, and set the externally reachable HTTPS issuer ending in `/fhir/r4`. Enable SMART and save. The Ontario messaging source URL remains in eReferral settings. Changing it no longer changes the SMART issuer.
3. Verify discovery, metadata and public JWKS. From a native MFA clinician session, submit a CSRF-protected same-origin HTTPS POST to `/smart/launch` with `demographicNo` in the form body. Pass only the returned `iss` and `launch` to the trusted app launch URL. Use S256 PKCE and consent to read a synthetic Patient. Verify that a different patient and a locked chart are denied. Outside Ontario, assert no eReferral or ONE ID access. In Ontario, exercise referral reads and revoked referral tombstones with the master switch on. Direct messaging also requires its own switch.

Authorization codes and session-bound access tokens require the issuing node to retain a live session binding. Route consent, token exchange and API requests to that node. Logout or expiry invalidates the binding even if database cleanup fails. Restart, node changes or cache eviction require reauthorization. Issued offline refresh families remain subject to the normal account and grant checks.

DocumentReference searches can return an empty page with a next link when access checks filter out a full batch. Follow the opaque next link unchanged, including after a POST search. The cursor is tied to the grant and search, expires after five minutes and requires the same node. Restart the search if it expires. A missing Bundle.total means the full authorized count is unknown.

## Shutdown and recovery

* Before the initial backup and migration, block SMART traffic and administrative changes, then stop all legacy writers. Keep old nodes stopped through migration. Verify the effective issuer and both legacy switches against the new SMART settings before starting new nodes and reopening traffic. Mixed-version operation can lose configuration changes during the one-time backfill.

* To stop traffic, disable SMART in the platform form. Disabling SMART preserves client registrations, signing keys and audit history, and immediately revokes all active SMART grants and unconsumed launch handles (`SMART_PLATFORM_DISABLED`) so clinicians must re-authorize once SMART is re-enabled. Manual revocation actions remain available even while access is disabled.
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
