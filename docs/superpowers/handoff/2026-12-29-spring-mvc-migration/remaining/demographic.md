<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# Demographics and reports: state of the move to Spring MVC

Final head: `a74970163bd` (it contains 02f27766ad9). The waiting lists were converted afterwards.

## Converted
- Registry of diagnoses, quick lists, dashboards, contact windows; patient sets, relations, merging; CDS import and export, retained CDS values; clinical programs.
- Reports: configured reports, provider roles, report templates and their groups, patient list by appointment, eligibility file (OBEC), clinical reports, day sheet, chronic disease (CDM) reports, demographic report, Query by Example, patient letters.
- Registration and master record: `PatientRegistrationService` and `MasterRecordService` write in one transaction each, the waiting list included.
- Labels, envelopes, the windows of the master record (audit, enrolments, appointments, First Nations, care team), the search windows.
- Each change has an address of its own and is stored in a transaction of a service. Changed behaviour: `docs/superpowers/handoff/2026-12-29-spring-mvc-migration/differences/demographic.md`, 1 to 45 (28 is a gap).
- A further reader read the later commits on 31 December, up to `a785a569a49`, with `ReportFormFieldsController`: no finding.

## Tests
- Run of 54 classes at 39ba62768b8 (1518 tests) and of 28 classes at 6935259fc0c with MariaDB (603 tests): 10 red cases in 7 classes, all faults of the tests. After the repair these 7 classes and the lists of routes and controllers are green (9 classes, 88 tests, with MariaDB). The rest was not run again on the final head, which compiles.
- That the repairs of faults fail without their fix was not shown in a run of its own.
- Not run on MariaDB with two sessions: registry of diagnoses, programs, groups of report templates, setting patients inactive from a dashboard.

## Open, most important first
1. **Browser checks** (none with a running server was run on this line): `patient-set-cohort`, `demographic-relations`, `demographic-merge`, `demographic-cds-*`, `dx-registry-*`, `dashboard-*`, `report-*`, `clinical-reports`, `cdm-measurement-report`, `patient-letter*`, `authz-read-*`, `facility-disable`. `dashboard-tickler-picker-browser-check.js` and `facility-disable-browser-checks.js` pass; they need no server.
2. **Waiting lists**: done (refactor(waitinglist) of 31 December 2026; register entry `demographic-39`). Not run: two sessions on MariaDB that change one list, the browser checks `waiting-list`, `waiting-list-row-edit`, `waiting-list-manager-remove`, `waiting-list-row-links`, `appointment-waiting-list-prompt`, `demographic-rest-update-atomicity`, and `scripts/waf/check-clinical-policy.py` with the real engine (rule 1099). The new classes have no coverage floor yet. The pages still hold scripts and styles ([pages.md](pages.md)).
3. **Registration and master record**: done (31 December 2026; register entries `demographic-42` to `-45`). `DemographicEditController` still hands its DAOs to the JSPs, so its constructor has 23 parameters. Not run: two sessions on MariaDB that save one patient, and the browser checks `double-submit-*`, `concurrency-demographic-*`, `demographic-stale-edit-recovery`, `demographic-edit-update`, `demographic-postal-validation`.
4. **Classes in the old form**: `dxresearch` search and quick list loading; `PreventionPrint`, `PreventionReport`; `ViewReport`, `ViewReportEChartHistory`, `DbReportAgeSex`, `PrintAppointmentReceipt`, `PrintLabDaySheet`, `RptFluBilling`; `ViewShareCalendarPopup`. Last of all `addappointment.jsp` and `editappointment.jsp`. Add, Update, Cancel, No Show, Cut and Delete of an appointment are done (register entries `demographic-46` to `-49`); not run: `appointment-*`, `concurrency-appointment-edit`, `mutation-replay` in the browser, two sessions on MariaDB, and rule 1126 with the real engine.
5. **Faults not repaired yet**
   - `dxResearch.jsp:392`: `${providerNo}` without quotes; changing a start date fails for numbers with letters.
   - `contact-editor.js:13-28`: a person can be stored as a contact without a name.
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
