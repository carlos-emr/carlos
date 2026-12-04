# SOAP Clinical Web Service Authorization — Design (AUTH-HIGH-05)

Design for the plan at `docs/superpowers/plans/2026-12-04-soap-clinical-authorization.md`.

## 1. The finding (verbatim)

> **AUTH-HIGH-05 [HIGH] Systemic Missing Privilege & Patient-Access Checks Across Authenticated SOAP Clinical Web Services**
>
> **Minimum Required Privilege:** Any unexpired Security account via `WsUtils.checkAuthenticationAndSetLoggedInInfo()` (LoginWs / WS-Security UsernameToken — enforces zero role/privilege, MFA, `Provider.status` deactivation, lock, or `forcePasswordReset` checks; zero clinical privileges required for most services; global `_edoc r` for DocumentWs; `_demographic r` + caller AppointmentSearch config for BookingWs search/book). All clinical SOAP services in `spring_ws.xml` attach only `authenticationInWSS4JInterceptor` (authentication only).
>
> **Locations:**
> - `LabUploadWs.java` (all 9 upload methods, `parseDocument`, and `importLab`)
> - `MeasurementWs.java` → `MeasurementManagerImpl.java` (0 SecurityInfoManager checks in entire manager)
> - `AllergyWs.java` → `AllergyManagerImpl.java`, L94-L133
> - `PreventionWs.java` → `PreventionManagerImpl.java`, L218-L228
> - `ScheduleWs.java` → `ScheduleManagerImpl.java`, L382-L417, L553-L622
> - `PrescriptionWs.java` → `PrescriptionManagerImpl.java`
> - `DocumentWs.java` → `DocumentManagerImpl.java`, L283-L318
> - `BookingWs.java`, `ProgramWs.java`, `FacilityWs.java` (and `ProviderWs` in AUTH-HIGH-14)
>
> **Root Cause & Impact:**
> - **LabUploadWs:** All 9 upload operations (`uploadCLS`, `uploadCML`, `uploadLifelabs`, `uploadExcelleris`, `uploadIHA`, `uploadGammaDynacare`, `uploadCDL`, `uploadPDF`, `uploadDocumentReference`) omit `_lab w` and `_edoc w`, allowing any SOAP user to inject forged HL7 labs, PDFs, and FHIR DocumentReferences into patient charts and arbitrary provider inboxes (`oscar_provider_no`).
> - **MeasurementWs → MeasurementManagerImpl:** Zero `_measurement r/w` or provider-ownership checks across `addMeasurement` and all 4 read methods (`getMeasurementByDemographicIdAfter` fails closed via `hasPatientConsented` when no provider-specific consent type exists; the other 3 clinical reads and `addMeasurement` have zero guards).
> - **PrescriptionWs, AllergyWs, PreventionWs:** Zero `_rx r`, `_allergy r`, or `_prevention r` checks across all 12 SOAP read/incremental-sync methods (PreventionWs has zero RBAC and zero consent checks across all 4 methods; `getPrescription` + `getDrugsByScriptNo`, `getAllergy`, `*ByProgramProviderDemographicDate`, and `*UpdatedAfterDate` where `filterProviderSpecificConsent` is a no-op when `consentType == null` are likewise unguarded; only AllergyWs/PrescriptionWs `*ByDemographicIdUpdatedAfterDate` fail closed via `hasPatientConsented` when no provider consent type is configured).
> - **ScheduleWs & BookingWs:** Zero `_appointment r/w` checks (`ScheduleWs.updateAppointment` calls the unhardened 2-arg `ScheduleManagerImpl.updateAppointment(LoggedInInfo, Appointment)` at line 260, bypassing the hardened 5-arg overload at line 318; in BookingWs, `findAppointment` and `bookAppointment` do inherit `_demographic r` + patient access via `DemographicManager.getDemographic` and require a caller AppointmentSearch config, so they bypass `_appointment w` rather than zero privileges).
> - **DocumentWs, ProgramWs, FacilityWs:** DocumentWs requires global `_edoc r ""` (not zero privileges) without `IncomingDocumentCapacityResponse.requireStoredDocumentReadAccess(...)` (bypassing per-document patient/CAISI/queue ACLs); ProgramWs omits `_pmm_management r` and domain scoping; FacilityWs omits directory gates.
>
> **Remediation:** Enforce active `Provider.status`, account lock/MFA/password-reset checks in `WsUtils.checkAuthenticationAndSetLoggedInInfo()`, enforce `SecurityInfoManager.hasPrivilege(...)`, `isAllowedAccessToPatientRecord(...)`, and `requireStoredDocumentReadAccess(...)` across all SOAP `*Ws` classes and backing `*ManagerImpl` overloads, and allow disabling unused SOAP endpoints via configuration.

## 2. Verified state of the tree (4 December 2026)

| Branch | Head | Version | SOAP authorization |
|---|---|---|---|
| `origin/main` | `c516ede1` | 2026.08.0-beta10 | None. Line numbers in the finding match this tree. |
| `origin/release/2026.08` | `f493bf71` | 2026.08.0-beta8-SNAPSHOT | None. `webserv/`, `managers/` and `spring_ws.xml` are byte-identical to `main`; `main` is 40 commits ahead (beta9/beta10 preparation not yet back-merged). |
| `origin/develop` | `71f8b8eb` | 2026.09.0-alpha1-SNAPSHOT | Partial, from PR #2981 (`1e8f5c46a2`). |

What `develop` already has, and this design reuses name for name: `AbstractWs.requirePrivilege(...)` /
`hasPrivilege(...)` with a `ws.accessDenied` audit row, `docs/soap-rbac-hardening.md`, and gates on
LabUploadWs (`_lab w`), MeasurementWs, PrescriptionWs, AllergyWs, DocumentWs, BookingWs, ScheduleWs
(global only), ProgramWs, `FacilityWs.getAllFacilities`, ProviderWs (two methods), DemographicWs.

What `develop` still lacks, all named by the finding: any check in PreventionWs or its manager;
`isAllowedAccessToPatientRecord` (chart lockout) anywhere in SOAP; `requireStoredDocumentReadAccess` in
DocumentWs; the hardened appointment update path; patient scoping of schedule reads; `_edoc w` on the
two document uploads; `FacilityWs.getDefaultFacility`; the account-state checks in `WsUtils`; and any
way to switch an endpoint off.

Related tracking: umbrella issue #4223 (open), #3047 (Prevention sweep, open), closed #2814, #2761,
#2471, #5870.

## 3. Decisions

**D1. Where the work lands.** A security fix for a release still in beta belongs on
`release/2026.08` (`docs/release-process.md`: "starts from and targets its `release/YYYY.MM`
branch"); maintainers forward-merge it to `develop`. The working branch
`claude/wonderful-knuth-nago3x` is based on `main`, which becomes an ancestor of `release/2026.08`
once the pending beta10 back-merge lands. To keep the forward merge reviewable, every name `develop`
already uses is kept (D2); where both sides changed the same method, the release-line version is the
superset and wins.

**D2. One deny shape.** A denied call raises
`SecurityException("missing required sec object (<object>)")` from `AbstractWs.requirePrivilege`,
which CXF returns as a SOAP fault. The message never carries a patient id. Each denial writes one
`ws.accessDenied` audit row (object, privilege, demographic number; never clinical text). A feed
never faults because of one row the caller may not read: that row is left out.

**D3. Check order.** (1) global object privilege, as the first statement and outside any `try`;
(2) load; (3) patient scope on the loaded record's own patient. A caller with no privilege therefore
touches no manager, DAO or file.

**D4. Patient scope means two checks.** `hasPrivilege(info, object, privilege, demographicNo)` so a
`<object>$<demographicNo>` override applies, and `isAllowedAccessToPatientRecord(info, demographicNo)`
so a chart lockout applies. Feeds use the read-only forms (`hasPrivilegeReadOnly`), which do not touch
the HTTP session a SOAP caller does not have.

**D5. No wire change.** WSDLs, operation names, parameter and response shapes are untouched; the
release decision "an unmodified API client must not need to change" holds
(`docs/rest-soap-release-hardening-ledger.md`). What does change is an operator matter: an integration
account now needs a role that grants the objects in section 4.

**D6. Security objects.** Only objects that the migrations already grant to a role. `_pmm_management`
(named by the finding) is granted to no role in any migration, so requiring it would deny every
caller, administrators included; ProgramWs uses `_pmm.programList` and `_pmm.staffList` (as `develop`
does) plus program-domain scoping. No new object names and no `database/` change.

**D7. Account state (`WsUtils`).** After the credential verifies, authentication still fails when:
the account has no provider or the provider's status is `"0"` (the web login's rule); forced password
reset is pending (`mandatory_password_reset` on, as the web login reads it, and
`Security.forcePasswordReset` true); or the account is enrolled in MFA while MFA is enabled (SOAP has
no second factor, so password-only access would bypass it). Integrations use a dedicated account
without MFA and with only the roles they need. All refusals look the same to the caller as a wrong
password.

**D8. Lockout.** SOAP uses the web login's `LoginCheckLogin`: a blocked user or address is refused
before the credential is examined, and a failed *password* counts toward the block. A failed
credential shaped like a SOAP token (`SoapTokenService.looksLikeToken`) is not counted: tokens are
256-bit random, so guessing is not the threat, and counting would let one expired token lock an
integration out for `login_max_duration`. Failures from an address in `login_local_ip` are not counted, as on the web.
The PIN "lockset" flags (`BLocallockset`, `BRemotelockset`) are not enforced: the UsernameToken has no
PIN field.

**D9. Endpoint switch.** `soap.endpoints.disabled` in `carlos.properties`: a comma-separated list of
service names (`LabUploadService,BookingService`), or `*`. Default empty, so nothing changes on
upgrade. A disabled service answers 404 before authentication, WSDL included.

**D10. Manager-level checks.** A manager method reached only from SOAP gets the same global check
inside the manager. A manager method shared with web or REST callers is guarded in the `*Ws` class
only, because some callers pass no caller identity
(`ExistingAppointmentFilter` calls `getDayAppointments(null, …)`) and others check the patient
themselves after the fetch (`RxWebService`, `RxRePrescribe2Action`). The unhardened
`ScheduleManager.updateAppointment(LoggedInInfo, Appointment)` has no caller left once `ScheduleWs`
moves and is deleted.

**D11. Feeds must not stall.** A cross-patient feed applies the row filter after the DAO's row limit.
If every row of a page is unreadable, the reply would be empty and a client that pages by "latest
timestamp seen" would never advance. Such feeds keep fetching past wholly blocked pages, at most 20 of
them, then return empty.

## 4. Access rules

`G(object p)`: global privilege, first statement. `P(object p, patient)`: patient scope per D4; a null
or non-positive patient id is denied on single-record calls and returns an empty array on feeds.
`rows`: per-row patient filter. `page`: per-row filter with D11 continuation.

| Service | Operation | Rule |
|---|---|---|
| LabUploadWs | `uploadCLS` `uploadCML` `uploadLifelabs` `uploadExcelleris` `uploadIHA` `uploadGammaDynacare` `uploadCDL` | G(`_lab` w) |
| LabUploadWs | `uploadPDF` `uploadDocumentReference` | G(`_lab` w) and G(`_edoc` w) |
| MeasurementWs | `getMeasurement` | G(`_measurement` r), then P on the measurement's patient |
| MeasurementWs | `getMeasurementsCreatedAfterDate` | G(`_measurement` r), page |
| MeasurementWs | `getMeasurementMaps` | G(`_measurement` r) |
| MeasurementWs | `addMeasurement` | G(`_measurement` w), P(`_measurement` w, transfer's patient) |
| MeasurementWs | `getMeasurementsByProgramProviderDemographicDate` `getMeasurementsByDemographicIdAfter` | G(`_measurement` r), P(`_measurement` r, `demographicId`) |
| AllergyWs | `getAllergy` | G(`_allergy` r), then P |
| AllergyWs | `getAllergiesUpdatedAfterDate` | G(`_allergy` r), page (inclusive cursor) |
| AllergyWs | `getAllergiesByProgramProviderDemographicDate` `getAllergiesByDemographicIdAfter` | G(`_allergy` r), P(`_allergy` r, `demographicId`) |
| PreventionWs | `getPrevention` | G(`_prevention` r), then P |
| PreventionWs | `getPreventionsUpdatedAfterDate` | G(`_prevention` r), page |
| PreventionWs | `getPreventionsByProgramProviderDemographicDate` `getPreventionsByDemographicIdAfter` | G(`_prevention` r), P(`_prevention` r, `demographicId`) |
| PrescriptionWs | `getPrescription` | G(`_rx` r), then P, before `getDrugsByScriptNo` |
| PrescriptionWs | `getPrescriptionUpdatedAfterDate` | G(`_rx` r), page |
| PrescriptionWs | `getPrescriptionsByProgramProviderDemographicDate` `getPrescriptionsByDemographicIdAfter` | G(`_rx` r), P(`_rx` r, `demographicId`) |
| DocumentWs | `getDocument` | G(`_edoc` r), then `requireStoredDocumentReadAccess` before any content is read |
| DocumentWs | `getDocumentsUpdateAfterDate` | G(`_edoc` r), page filtered by `requireStoredDocumentListReadAccess` |
| DocumentWs | `getDocumentsByProgramProviderDemographicDate` `getDocumentsByDemographicIdAfter` | G(`_edoc` r), P(`_edoc` r, `demographicId`), rows filtered by `requireStoredDocumentListReadAccess` |
| ScheduleWs | `getScheduleTemplateCodes` `getAppointmentTypes` `getDayWorkSchedule` `testTimeZone_1492_05_12_18_26_32` | G(`_appointment` r) |
| ScheduleWs | `getAppointment` `getAppointment2` | G(`_appointment` r), then P unless the appointment's patient is 0 (unassigned slot) |
| ScheduleWs | `getAppointmentsForProvider` `…2` `getAppointmentsForDateRangeAndProvider` `…2` | G(`_appointment` r), rows (patient 0 kept) |
| ScheduleWs | `getAppointmentsForPatient` `…2` `getAppointmentsByProgramProviderDemographicDate` `getAppointmentsByDemographicIdAfter` | G(`_appointment` r), P(`_appointment` r, `demographicId`) |
| ScheduleWs | `getAppointmentsUpdatedAfterDate` `getAppointmentArchivesUpdatedAfterDate` | G(`_appointment` r), rows filtered inside `AppointmentUpdatePages` |
| ScheduleWs | `getAllDemographicIdByProgramProvider` | G(`_appointment` r), ids filtered to readable, non-locked patients |
| ScheduleWs | `addAppointment` | G(`_appointment` w), P(`_appointment` w) unless patient 0 |
| ScheduleWs | `updateAppointment` | G(`_appointment` w), through the hardened `ScheduleManager.updateAppointment(info, id, null, ScheduleManager.AppointmentUpdateAction.UPDATE, edit)` |
| BookingWs | `getAppointmentTypesByProvider` | G(`_appointment` r) |
| BookingWs | `getExternalAppointmentTypes` `findAppointment` | G(`_appointment` r), P(`_appointment` r, `demographicNo`) |
| BookingWs | `bookAppointment` | G(`_appointment` w), P(`_appointment` w, the decrypted slot's patient) |
| ProgramWs | `getAllPrograms` | G(`_pmm.programList` r); unless the caller holds `_admin` r, only programs in the caller's program domain |
| ProgramWs | `getAllProgramProviders` | G(`_pmm.staffList` r); same domain limit |
| FacilityWs | `getAllFacilities` `getDefaultFacility` `getDefaultFacilities` | G(`_admin` r) |
| ProviderWs | `getLoggedInProviderTransfer` | G(`_pref` r) |
| ProviderWs | `getProviderProperties` | G(`_pref` r) for the caller's own provider number, otherwise G(`_admin` r) |
| ProviderWs | `getProviders` `getProviders2` | Not changed here: tracked as AUTH-HIGH-14 and listed as such in the contract test |
| DemographicWs | `getDemographic` `getDemographic2` | P(`_demographic` r, `demographicId`) |
| DemographicWs | `searchDemographicByName` `searchDemographicsByAttributes` `getActiveDemographicsAfter` `…2` | G(`_demographic` r), rows |
| DemographicWs | `getDemographics` | G(`_demographic` r), then P(`_demographic` r) for every id, before the load |
| DemographicWs | `getAdmittedDemographicIdsByProgramProvider` | G(`_demographic` r), ids filtered |
| DemographicWs | `getConsentedDemographicIdsAfter` | Unchanged (already checked) |
| SystemInfoWs | all | Unchanged: loopback only |
| LoginWs | `login` `login2` | Unchanged entry point; D7 and D8 apply inside `WsUtils` |

Seeded grants today (Ontario data; the plan re-checks BC): `_lab`, `_edoc`, `_measurement`,
`_allergy`, `_prevention` → `doctor`; `_rx` → `doctor`, `locum`, `psychiatrist`; `_appointment` and
`_pref` → every staff role; `_demographic` → every clinical and front-desk role;
`_pmm.programList`, `_pmm.staffList` → `admin`, `doctor`; `_admin` → `admin`.

## 5. Decisions for the maintainer to confirm

1. **Target branch** (D1): `release/2026.08`, forward-merged to `develop`. The alternative is to finish
   the work on `develop` only and ship 2026.08 without it.
2. **MFA and forced-reset accounts are refused on SOAP** (D7), with no per-account exemption. An
   integration running under a clinician's MFA account stops working until it is given its own
   account.
3. **SOAP failures count toward the shared login lockout** (D8). An integration with a stale password
   can block its own address or user name for `login_max_duration` unless the address is in
   `login_local_ip`.
4. **`_admin r` for all three FacilityWs operations.** If a sync client needs the default facility
   without administrator read, the cleaner answer is a dedicated directory object granted by a new
   forward migration, which is outside this plan.
5. **`oscar_provider_no` routing stays unrestricted for a caller holding `_lab w`.** Routing a result
   to the ordering provider's inbox is what the lab interface is for; the fix is that only an
   authorized uploader can do it.
