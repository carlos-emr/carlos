<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# Administration, preferences and schedule: state of the move to Spring MVC

"Dnew-admin-n" are rows of `docs/spring-mvc-migration.md`; the full list of changed behaviour is `docs/superpowers/handoff/2026-12-29-spring-mvc-migration/differences/admin.md` (admin-1 to 38).

## Converted
- Administration: roles, privileges, unlock, login records, clinic messages, issue codes, lookup lists, REST clients, lab key pairs and the key manager, clinic numbers, backups, clinic logo, flowsheets, text templates, reports of the log, reassigning patients, merging patients (page), jobs, queues, provider linking rules, usage report.
- Providers: adding and changing a provider record (one transaction), signature, stamp, signature pad, preference windows, laboratory and chart preferences, scratch pad, antenatal and annual planner lists.
- Schedule: week setting, holidays, template codes, day templates, one date, groups of providers, group page and repeats of an appointment, appointment types.
- Reviewed by four readers up to `71f16ea2121`; "administration" and "provider preferences" are approved. **Not reviewed**: every commit after it (preference services, group page, alternating weeks, Enter key) and the merged pages of provider record, key manager and administration (merge `585efdeea8a`).

## Tests
- Run of 29 classes, 613 tests, on the state before the repairs of the schedule: 30 red. 29 were the new tests that show the faults; the other one (`AppointmentGroupServiceUnitTest.shouldStoreTheMcNumber_ofEachBooking`) depended on the order of the classes and is repaired.
- **The final head was only COMPILED.** Run first: `AppointmentGroupSlotLoaderIntegrationTest`, `AppointmentGroupSlotLoaderUnitTest`, `AppointmentGroupServiceUnitTest`, `AppointmentRepeatAndGroupJspIntegrationTest`, `AppointmentWithoutNameJspIntegrationTest`, `OscarAppointmentDaoQueryIntegrationTest`, `WallClockTimeIntegrationTest`, `RscheduleBeanUnitTest`, `Schedule*Test`, `AppointmentMonthSheetJspIntegrationTest`, `ProviderRecordPersisterIntegrationTest`, `SignaturePagesJspIntegrationTest`.
- The merge joined generated lists as text. Write them again and read the difference: `PageRouteTableUnitTest`, `PageDataUnitTest` (the day template page has the new value `nameProblem`), `JspOutputEncodingPolicyUnitTest`, `MovedOperationsUnitTest`.
- `node --test scripts/enter-key-forms.test.js`: 10 of 10 pass. For the two appointment pages it was red without the repair.
- Nothing was run on MariaDB with two sessions (group page, repeats, roles, quick links, preferences, issue codes, REST clients).

## Open, most important first
1. **Browser checks** (none was run on this line): `schedule-*`, `appointment-group-copy-cut`, `appointment-lifecycle`, `concurrency-appointment-edit`, `my-groups`, `admin-*`, `assign-role`, `delegated-admin-*`, `provider-record-admin`, `provider-preferences`, `provider-signature-contact`, `provider-linking-rules`, `document-queue-identity`, `add-login-account`, `billing-bc-wcb-links`, `login`, `logout-broadcast`, `application-health`, `csrf-runtime-form-month-view-group`.
2. **Preference page** (`providerpreference.jsp`, `providerupdatepreference.jsp`): the JSP still stores everything itself in three separate writes. It needs a service with one transaction; `ProviderPropertyAction` and `ProviderPreferencesUIBean` go with it.
3. **Classes in the old form**: `ViewProviderPreference`, `ViewProviderUpdatePreference`, `ViewPreference`, `ViewProviderDefaultDxCode`, `ProviderRxInteractionWarningLevel`, `ProviderSignatureImage`, `ProviderView`, `ViewAppointmentAdminDay`, `ViewAppointmentAdminMonth`, `ViewErClerk`, `ViewMainMenu`, `ViewReceptionistFindProvider`, `ViewSchedulePageJs`, `ViewStoreApptInSession`, `ViewTabAlertsRefresh`, `ViewProviderEncounterPrint`, `ViewProviderEncounterSingle`, `ViewFormALPHAprint`, `ViewFormALPHAprint1`, `AdminNewGroup`, `demographic/pageUtil/DemographicMergeRecord`, `ScheduleWorkspace*` (all `*Controller`). Last, with their pages: `AppointmentAddRecord`, `AppointmentUpdateRecord`.
4. **Operations without an address of their own**: `/appointment/UpdateRecord` with `buttoncancel` (Cancel, No Show) and `/admin/AdminNewGroup` with `submit`.
5. The eleven small classes in `schedule/web` belong into four (template, date, period, holiday).
6. Not started: checks declared on the form classes, one model for each page, SonarCloud pass over the rewritten files, helper classes `SecurityAddSecurityHelper` and `ProviderBillCenter`.

## Issues to file
Filed for the release: #7951 (group page) and #7954 (alternating weeks). Both faults were shown red by a test.

## Decisions of the owner
- Cancelled and missed appointments are listed on the group page, as before. One line in `OscarAppointmentDaoImpl.findOverlapping` leaves them out.
- Default document queue: it is stored, but nothing reads it (DEF-032). `quickChartSize` is written under another name than it is read (`ProviderManager2.java:395,705`). The right `_admin.securityLogReport` opens no page (DEF-300).
- The secret of a new REST client is never shown on a page (finding 135).

## Traps
- Weeks A and B follow the first week of the schedule now. Stored days stay as they are; a period that began before 2023 and is saved again gets the weeks as they were at its start.
- Enter does nothing in the forms for groups, repeats, template codes, day templates and text templates, on purpose. In the windows for holidays and one date it still saves.
- `ViewConfigureEmail`, `ViewConfigureFax`, `ViewManageFaxes` and `ViewLabForwardingRules` belong to the documents part.
- The firewall probe for `GET` with a preference address (`scripts/waf/check-clinical-policy.py:1455`) stays although the address is gone.
- When the billing line is joined, `DownloadMissingFileUnitTest` has nothing left to test and goes; with the last class below `/servlet/` its entry in `HttpMethodGuardFilter` goes too.
