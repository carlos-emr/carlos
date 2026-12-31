# SOAP RBAC Hardening — privilege map and upgrade checklist

CARLOS EMR's JAX-WS endpoints authenticate callers through WS-Security
(`AuthenticationInWSS4JInterceptor`), which establishes *who* is calling. Until this change most
individual service methods did not then check *what* that caller may reach: an authenticated
account could call any method on any service. This document records the privilege each endpoint now
requires, and the operator steps needed before deploying it.

Related issues: #2814 and #6521.

## How the check works

`AbstractWs.requirePrivilege(...)` wraps `SecurityInfoManager.hasPrivilege(...)` and throws
`SecurityException("missing required sec object (<object>)")` on denial. Call it before any manager
or DAO invocation, so a denial can never be preceded by a PHI-bearing load.

Three behaviours are worth knowing:

- **Privilege tiers.** A grant of `x` satisfies any requested privilege; `w` satisfies `r`/`u`/`w`;
  `u` satisfies `r`/`u`. Most seeded grants are `x`, so a role granted an object at all usually
  passes an `r` check.
- **Patient scope.** A named patient requires both the operation privilege (including
  any `<object>$<demographicNo>` override) and access to the patient's chart. When the
  patient is known from the request, SOAP checks both before the clinical load. When it
  is known from a stored record, SOAP checks both before constructing the response.
- **Bulk reads.** Search and sync omit rows the caller cannot read. The read-only
  check and chart-access result are reused within each batch for rows from the same
  patient. Allergy, document, measurement, prescription, and prevention sync scan
  date-and-ID ordered batches through hidden records and include the remaining readable
  records at the last returned timestamp. A timestamp group that exceeds the maximum
  page size faults so clients can detect the incomplete sync. Schedule sync applies patient scope alongside
  the existing consent filter and uses the existing timestamp-and-ID cursor for keyset clients.
  Program/provider/date reads preserve the optional patient parameter and the corresponding
  CDS projection checks. They apply patient permissions to rows returned without a named patient.

Denied calls are recorded in the audit log as `ws.accessDenied` with the object, privilege and
patient scope — identifiers only, never clinical content.

## Privilege map

| Service | Methods | Requires |
|---|---|---|
| `DemographicWs` | `getDemographic`, `getDemographic2` | `_demographic r`, scoped to the requested patient |
| `DemographicWs` | `getDemographics` | `_demographic r` at entry and for each requested patient |
| `DemographicWs` | `searchDemographicByName`, `searchDemographicsByAttributes` | `_demographic r`; results additionally filtered per patient |
| `DemographicWs` | `getActiveDemographicsAfter`, `getActiveDemographicsAfter2` | `_demographic r`; results additionally filtered per patient |
| `DemographicWs` | `getAdmittedDemographicIdsByProgramProvider` | `_demographic r`, with results filtered by patient scope |
| `DemographicWs` | `getConsentedDemographicIdsAfter` | `_demographic r`, with results filtered by patient scope; returns only patients whose consent is given, never one who refused |
| `DocumentWs` | `getDocument` | `_edoc r`, then the shared stored-document content policy |
| `DocumentWs` | `getDocumentsByDemographicIdAfter`, `getDocumentsByProgramProviderDemographicDate` | `_edoc r` at entry and for the requested patient, plus the stored-document list policy |
| `DocumentWs` | `getDocumentsUpdateAfterDate` | `_edoc r`, with results filtered by the stored-document list policy |
| `PrescriptionWs` | `getPrescription` | `_rx r` at entry, then `_rx r` scoped to the prescription's patient |
| `PrescriptionWs` | `getPrescriptionUpdatedAfterDate` | `_rx r`; results additionally filtered per patient |
| `PrescriptionWs` | remaining reads | `_rx r`, scoped to the requested patient |
| `MeasurementWs` | `getMeasurement` | `_measurement r`, then `_measurement r` scoped to the measurement's patient |
| `MeasurementWs` | `getMeasurementsCreatedAfterDate` | `_measurement r`; results additionally filtered per patient |
| `MeasurementWs` | demographic-scoped reads | `_measurement r`, scoped to the requested patient |
| `MeasurementWs` | `getMeasurementMaps` | `_measurement r` (reference data, no patient scope) |
| `MeasurementWs` | `addMeasurement` | `_measurement w`, scoped to the measurement's patient |
| `AllergyWs` | Patient and record reads, updated-after feed | `_allergy r`, with patient scope and filtered feed results |
| `PreventionWs` | Patient and record reads, updated-after feed | `_prevention r`, with patient scope and filtered feed results |
| `ScheduleWs` | Reference and provider reads | `_appointment r`, with patient filtering on appointment results |
| `ScheduleWs` | Patient and record reads, current and archive feeds | `_appointment r`, with patient scope or filtered feed results, including unassigned slots |
| `ScheduleWs` | `addAppointment`, `updateAppointment` | `_appointment w`, with patient scope on assigned appointments and the existing update validation |
| `BookingWs` | `getAppointmentTypesByProvider` | `_appointment r` |
| `BookingWs` | `getExternalAppointmentTypes`, `findAppointment` | `_appointment r` at entry and for the requested patient |
| `BookingWs` | `bookAppointment` | `_appointment w` at entry and for the requested patient |
| `LabUploadWs` | All upload methods | `_lab w` |
| `LabUploadWs` | `uploadPDF`, `uploadDocumentReference` | Also `_edoc w` |
| `ProgramWs` | `getAllPrograms` | `_pmm.programList r`, with the caller’s program domain applied unless the caller holds `_admin r` |
| `ProgramWs` | `getAllProgramProviders` | `_pmm.staffList r`, with the caller’s program domain applied unless the caller holds `_admin r` |
| `ProviderWs` | `getProviders`, `getProviders2` | A signed-in account, without a further right. With `_admin r` each provider is the whole record; without it each provider is the short form with the billing identifiers (owner decision, 31 December 2026; see [provider billing identifiers](provider-billing-api-policy.md#the-soap-provider-list)). All provider transfers omit comments, which can contain SLP credentials. |
| `ProviderWs` | `getLoggedInProviderTransfer` | `_pref r` |
| `ProviderWs` | `getProviderProperties` | `_pref r` for self-reads; `_admin r` for cross-provider reads |
| `FacilityWs` | `getAllFacilities` | `_admin r` |

### Security objects deliberately not used

`_appointment.UpdatedAfterDate` looks like an appointment-sync gate and is not one. In
`ScheduleManagerImpl.getAppointmentUpdatedAfterDate` its *absence* means "filter these results by
patient consent" and its *presence* means "you may see them unfiltered" — a consent-bypass marker,
not an access gate. It is also granted to no role in either province's migration set, so requiring
it would deny every caller including admin. `getAppointmentArchivesUpdatedAfterDate` therefore uses
`_appointment r`, matching its non-archive sibling.

`_pmm_management` is referenced by several PMmodule actions but likewise appears in no migration
as a grant, so `ProgramWs` uses `_pmm.programList` / `_pmm.staffList` instead — the objects the
PMmodule UI uses for the same two screens, both granted to `admin` and `doctor` in Ontario and BC.

`SecurityObjectSeedContractUnitTest` pins this class of mistake: it fails the build when code gates
on a security object that no migration grants to any role.

## Endpoint configuration

`soap.endpoints.disabled` accepts comma-separated service names and `*` disables all SOAP
endpoints. Service names are case insensitive. For example, `soap.endpoints.disabled=LabUploadService,BookingService`
rejects requests to those endpoints, including WSDL requests. Restart the application after editing
its properties. Existing endpoints are enabled by default.

The service names are `AllergyService`, `BookingService`, `DemographicService`, `DocumentService`,
`FacilityService`, `LabUploadService`, `LoginService`, `MeasurementService`, `PrescriptionService`,
`PreventionService`, `ProgramService`, `ProviderService`, `ScheduleService`, and `SystemInfoService`.

SOAP credential authentication requires an existing active provider. Changes to MFA, forced-reset
and shared lockout behavior are pending an integration compatibility decision.

For appointment edits, SOAP clients can echo the existing `updateDateTime` field from the
appointment they read. The server rejects the edit if the stored appointment has changed.
Requests that omit the timestamp retain the legacy last-writer-wins behavior.

## Upgrade checklist

These endpoints were previously reachable by any authenticated SOAP caller. Accounts that relied on
that will now fault. Before deploying:

1. **Lab intake (`_lab w`).** Both province migration sets grant `_lab` to the `doctor` role only.
   Dedicated lab-uploader service accounts on minimal custom roles will start faulting, and from
   the EMR side lab intake simply stops — the failure surfaces only on the sender. Inventory the
   accounts used by lab feeds and grant `_lab w` to their roles. PDF and document-reference
   uploaders also need `_edoc w`.
2. **Facility directory (`_admin r`).** `_admin` is granted to the `admin` role only. Integrator /
   inter-EMR sync accounts provisioned with a provider-type role will fault on
   `getAllFacilities`. Grant them the object, or move those integrations to an admin-role account.
3. **Cross-provider property reads (`_admin r`).** `ProviderWs.getProviderProperties` for a
   provider other than the caller now needs `_admin r`; self-reads need only `_pref r`.
4. **Program reads.** `_pmm.programList` and `_pmm.staffList` are granted to `admin` and `doctor`
   out of the box, so no action is expected for stock installs with custom roles derived from
   those.

After deploying, watch the audit log for `ws.accessDenied` entries — each one is an integration
that needs a grant, and the entry names the object and privilege it was refused.

## Deferred

Policy for these was not clear enough to fix in this pass, and they remain unguarded:

- `FacilityWs.getDefaultFacility()` and the deprecated `getDefaultFacilities()` alias — whether
  default-facility reads should be admin-only or tied to authenticated facility membership.
