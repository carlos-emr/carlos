<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# Demographics and reports: state of the move to Spring MVC

Final head: `a74970163bd` (it contains 02f27766ad9). The patch `demographic-waiting-lists.patch` applies to it.

## Converted
- Registry of diagnoses, quick lists, dashboards, contact windows; patient sets, relations, merging; CDS import and export, retained CDS values; clinical programs.
- Reports: configured reports, provider roles, report templates and their groups, patient list by appointment, eligibility file (OBEC), clinical reports, day sheet, chronic disease (CDM) reports, demographic report, Query by Example, patient letters.
- Each change has an address of its own and is stored in a transaction of a service. Changed behaviour: `docs/superpowers/handoff/2026-12-29-spring-mvc-migration/differences/demographic.md`, 1 to 38 (28 is a gap).
- Not reviewed yet: `ReportFormFieldsController` (3b5c55ad62a) and everything between 39ba62768b8 and the final head (repairs of programs, patient sets, letters, template upload, CDM reports).

## Tests
- Run of 54 classes at 39ba62768b8 (1518 tests) and of 28 classes at 6935259fc0c with MariaDB (603 tests): 10 red cases in 7 classes, all faults of the tests. After the repair these 7 classes and the lists of routes and controllers are green (9 classes, 88 tests, with MariaDB). The rest was not run again on the final head, which compiles.
- That the repairs of faults fail without their fix was not shown in a run of its own.
- Not run on MariaDB with two sessions: registry of diagnoses, programs, groups of report templates, setting patients inactive from a dashboard.

## Open, most important first
1. **Browser checks** (none with a running server was run on this line): `patient-set-cohort`, `demographic-relations`, `demographic-merge`, `demographic-cds-*`, `dx-registry-*`, `dashboard-*`, `report-*`, `clinical-reports`, `cdm-measurement-report`, `patient-letter*`, `authz-read-*`, `facility-disable`. `dashboard-tickler-picker-browser-check.js` and `facility-disable-browser-checks.js` pass; they need no server.
2. **Waiting lists** (the patch; Java, three pages and tests are written, nothing was compiled). Still to do:
   - Texts in five languages: `oscar.waitinglistname.nameRequired` ("Enter a name.") and `.listRequired` ("Choose a waiting list."). In Polish five of these texts hold HTML entities; in Portuguese `wlNameUsed` is a sentence about something else.
   - Delete with their coverage floors: `waitinglist/util/WLWaitingList{Util,NameUtil}`, the `WL*` classes in `waitinglist/bean` and `waitinglist/pageUtil`, `providers/bean/ProviderNameBeanHandler`, and the old tests in `waitinglist/util` and `waitinglist/pageUtil`. `waitinglist/WaitingList` stays: appointment pages use it. Take the tests of the removed methods out of `WaitingListDaoIntegrationTest` and `WaitingListNameDaoIntegrationTest`.
   - `WaitingListController` and its test need the notices of the classes they come from (GPL-3.0-or-later).
   - Firewall rule 1099: `waitinglist/WaitingListEntryUpdate` in, `waitinglist/SetupDisplayWaitingList` out. `moved-operations.tsv`, route tables, the `waiting-list*` checks in `scripts/`, `MutatorActionGetRejectionContractUnitTest`.
   - Register entry 39: names refused with 400/409 (were 200), an unknown patient 404, a user without a group no longer reads "created" when nothing was stored.
3. **Registration and master record** (`DemographicAddRecordController`, `DemographicUpdateController`): they still write themselves. Move that into a service. The guard against a second submission and the 409 for a stale form are contracts. The master record writes the waiting list after its transaction.
4. **Classes in the old form**: appointment `AppointmentCutRecord`, `AppointmentDeleteRecord`, `AppointmentAddRecord`, `AppointmentUpdateRecord`; label, contact, enrolment, First Nations and care team pages in `demographic/gate` and `demographic/pageUtil`; `dxresearch` search and quick list loading; `PreventionPrint`, `PreventionReport`; `ViewReport`, `ViewReportEChartHistory`, `DbReportAgeSex`, `PrintAppointmentReceipt`, `PrintLabDaySheet`, `RptFluBilling`; `ViewShareCalendarPopup`; five `WL*`. Last of all `addappointment.jsp` and `editappointment.jsp`.
5. **Faults not repaired yet**
   - `dxResearch.jsp:392`: `${providerNo}` without quotes; changing a start date fails for numbers with letters.
   - `contact-editor.js:13-28`: a person can be stored as a contact without a name.
   - `DemographicUpdateController:365`, `DemographicEditVersion.isPresent:256`: a malformed version field is not compared; it should count as stale (a missing one stays allowed).
   - `addappointment.jsp:772`, `appointmentgrouprecords.jsp:161,337`, `appointmentaddrecordprint.jsp:128`, `appointmentaddrecordcard.jsp:127,158`: 500 in a session without a schedule.
   - `CodingSystemManager:41-56`, `oscarReportDxReg.jsp:199-205`, `billingBC.jsp:2266-2270`: offer SnomedCore where its table is missing (500).
   - `encounter/oscarConsultationRequest/CalendarPopup.jsp:40-47`, `oscarReportCalendarPopup.jsp:41-48`: 500 for an unreadable month.
   - `error/failure.jsp` is empty. `demographicsearch2apptresults.jsp:284,287,425` sends three fields twice. `PrintAppointmentReceiptController:173` logs debug output as an error.
   - `reportFormCaption.jsp:138`: check whether a caption of one character is shown.
6. **Common parts** (checks declared on forms, number of a request, one model for a page, controllers that do not write): not used here yet. `DxResearchController` takes the declared form and drops `CodedDiagnosis.checked`. Four CDS writes need a reason in the write test, not a repair: `addDiagnostic`, `auditSubmission`, `CdsImportViewModelAssembler.assemble`, `controlActor`.
7. **Helpers that fetch their services**: `ReportManager` (four pages create it), report template reporters, dashboard bean factories, `AbstractQueryHandler`, `dx*BeanHandler`, `DemographicSets`, `DemographicMerged`.
8. SonarCloud was looked at only for the demographic report, Query by Example, letters and the bulk dashboard page.

## Decisions for the owner
- Query by Example history leaves out its "to" day. A saved query stores no age style, and a double click stores it twice. "Older than" ignores "in the year".
- Saving a new program or adding a template twice makes two.
- `/report/CreateDemographicSet` answers, but nothing sends it (#7034).
- The CDM page has no menu link.

## The release has this fault
#7953: chronic disease (CDM) reports count the wrong readings. Repaired here (8c31f4f6352, b1e1e7da375, 76df2e8a84e).

## Traps
- `@RequestParam(defaultValue = "") List<X>` gives a list with one empty value: use `required = false`. A plain `String` parameter takes only the first of several values.
- Rewrite route and field tables with their tests; read every row that disappears.
- The test context has two data sources: name an injected field `dataSource`.
- `docs/testing/release-2026.08-verification.json` and `…-ci-browser-fixtures.json` name tests and script checksums: a renamed test breaks them.
- `CLAUDE.md` still names `ManageLetters`; it is `PatientLetterTemplateService` now.
