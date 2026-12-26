# Pan-Canadian SMART and FHIR R4 delivery plan

[Issue #7484](https://github.com/carlos-emr/carlos/issues/7484) tracks the full rollout. The release/2026.08 milestone is Phase 1. MariaDB remains the clinical source of truth. Requests continue through the terminal SMART filter, CARLOS services and JPA. Keep the AGPL-3.0-or-later boundary and the existing HAPI R4 structures and JSON support.

## Release milestone

1. Apply the common Flyway migration before starting the new application. It preserves Ontario clients, keys, launches and grants. On upgrade SMART starts enabled only if both previous switches were on. The migration copies the issuer and token lifetimes once. Fresh clinics start disabled. The old Ontario audit history remains in `ereferral_audit_log`. New events from the shared audit service go to `fhir_smart_audit_log`. Audit exports spanning the upgrade need both sources.
2. Use Administration → SMART-on-FHIR (Ontario SMART & eReferral in ON) → SMART clients with `_admin.smart`. Register a confidential client, provision a signing key, and set the externally reachable HTTPS issuer ending in `/fhir/r4`. Enable SMART and save. The Ontario messaging source URL remains in eReferral settings. Changing it no longer changes the SMART issuer.
3. Verify discovery, metadata and public JWKS. From a native MFA clinician session, submit a CSRF-protected same-origin HTTPS POST to `/smart/launch` with `demographicNo` in the form body. Pass only the returned `iss` and `launch` to the trusted app launch URL. Use S256 PKCE and consent to read a synthetic Patient. Verify that a different patient and a locked chart are denied. Outside Ontario, assert no eReferral or ONE ID access. In Ontario, exercise referral reads and revoked referral tombstones with the master switch on. Direct messaging also requires its own switch.
4. Disable SMART in its own administration form to stop protocol access. Disabling does not erase registrations, audit records or grants. Revoke affected grants before re-enabling if needed. Keep the migration in place. Before reverting application binaries, check the legacy Ontario settings because older binaries read those switches.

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
