<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# Demographics and reports: state of the move to Spring MVC

Joined as `b61468f6f89`; the five classes of `schedule/workspace` came from the schedule line instead (`1ad459a1737`). Final head: `746a14da418` (31 December 2026; five commits after the waiting lists were split off: `040b3a44df0`, `61d612824ee`, `2709a43fa42`, `bc12f8a71f1`, `746a14da418`). The numbers change if the commits are joined another way; search by subject then.

## Converted
- Registry of diagnoses, quick lists, dashboards, contact windows; patient sets, relations, merging; CDS import and export, retained CDS values; clinical programs.
- Reports: configured reports, provider roles, report templates and their groups, patient list by appointment, eligibility file (OBEC), clinical reports, day sheet, chronic disease (CDM) reports, demographic report, Query by Example, patient letters.
- Registration and master record: `PatientRegistrationService` and `MasterRecordService` write in one transaction each, the waiting list included.
- Labels, envelopes, the windows of the master record (audit, enrolments, appointments, First Nations, care team), the search windows.
- Appointments: `AppointmentRecordService` writes Add, Update, Cancel, No Show, Cut and Delete.
- Reports by address: `report/gate/{ReportPageController,OntarioReportController,AgeSexReportController,ChartHistoryController}`, `report/pageUtil/{PrintLabDaySheetController,PrintAppointmentReceiptController}` with `AgeSexReportService` and `AppointmentReceiptLoader`.
- Code search and quick lists of the registry (`DxCodeSearchController`, `DxQuickListController`), prevention report and print, the five classes of `schedule/workspace`, the shared calendar window (`ShareCalendarPopupController`).
- One class of this module is left in the old form (`PageSupport`, `execute`, `SUCCESS`): `dxresearch/gate/ViewDxResearchController`. See "Open", 4.
- Each change has an address of its own and is stored in a transaction of a service. Changed behaviour: `docs/superpowers/handoff/2026-12-29-spring-mvc-migration/differences/demographic.md`, 1 to 56 (28 is a gap).
- A further reader read the later commits on 31 December, up to `a785a569a49`, with `ReportFormFieldsController`: no finding.

## Tests
- Run of 54 classes at 39ba62768b8 (1518 tests) and of 28 classes at 6935259fc0c with MariaDB (603 tests): 10 red cases in 7 classes, all faults of the tests. After the repair these 7 classes and the lists of routes and controllers are green (9 classes, 88 tests, with MariaDB). The rest was not run again on the final head, which compiles.
- That the repairs of faults fail without their fix was not shown in a run of its own.
- Not run on MariaDB with two sessions: registry of diagnoses, programs, groups of report templates, setting patients inactive from a dashboard.

- 31 December 2026, last portion (reports, registry, prevention, schedule): 87 classes, 1551 tests, 6 red (three lists to write again, one missing `@Qualifier`, one missing day of the prevention report, one outdated test). After the repair 64 classes, 1043 tests, 0 failed: the lists and the repaired classes. The other classes of the first run were not run again; nothing they test was changed.
- To repeat it: `mvn test -Dtest='PageRouteTableUnitTest,PageDataUnitTest,PageControllerWiringUnitTest,PageControllerContractUnitTest,ControllerWritesUnitTest,PageSourcePolicyUnitTest,MutatorActionGetRejectionContractUnitTest,BeanLookupsUnitTest'` for the lists, and `mvn test -Dtest='ScheduleWorkspace*,ViewScheduleWorkspace*,OntarioOnly*,AgeSexReport*,ChartHistory*,ShareCalendarPopup*,ReportActionSecurity*,Prevention*,PrintFixedDaySheet*,LabAndReceipt*,Dx*'` for the classes.
- No work in progress was left: every portion is committed whole.

## Open, most important first
1. **Browser checks** (none with a running server was run on this line): `patient-set-cohort`, `demographic-relations`, `demographic-merge`, `demographic-cds-*`, `dx-registry-*`, `dashboard-*`, `report-*`, `clinical-reports`, `cdm-measurement-report`, `patient-letter*`, `authz-read-*`, `facility-disable`. `dashboard-tickler-picker-browser-check.js` and `facility-disable-browser-checks.js` pass; they need no server.
2. **Waiting lists**: done (refactor(waitinglist) of 31 December 2026; register entry `demographic-39`). Not run: two sessions on MariaDB that change one list, the browser checks `waiting-list`, `waiting-list-row-edit`, `waiting-list-manager-remove`, `waiting-list-row-links`, `appointment-waiting-list-prompt`, `demographic-rest-update-atomicity`, and `scripts/waf/check-clinical-policy.py` with the real engine (rule 1099). The new classes have no coverage floor yet. The pages still hold scripts and styles ([pages.md](pages.md)).
3. **Registration and master record**: done (31 December 2026; register entries `demographic-42` to `-45`). `DemographicEditController` still hands its DAOs to the JSPs, so its constructor has 23 parameters. Not run: two sessions on MariaDB that save one patient, and the browser checks `double-submit-*`, `concurrency-demographic-*`, `demographic-stale-edit-recovery`, `demographic-edit-update`, `demographic-postal-validation`.
4. **Appointments, reports, registry, prevention, schedule**: the classes are done (31 December 2026; register entries `demographic-46` to `-56`). Left: the pages `addappointment.jsp` and `editappointment.jsp`, which still hold Java and scripts.
   Not run: `appointment-*`, `concurrency-appointment-edit`, `mutation-replay`, `schedule-workspace-*`, `dx-registry-*` and the prevention checks in the browser; two sessions on MariaDB that change one appointment; rule 1126 with the real engine (`scripts/waf/check-clinical-policy.py`).
   `ViewDxResearchController` still extends `PageSupport`: give it the form of `DxQuickListController` and keep its addresses, methods and right as `src/test/resources/mvc/page-routes.tsv` lists them. Behaviour to keep: a `demographicNo` that is sent is checked with `PatientRecordAccess.require(…, "_dxresearch", "r")`; `ViewCurrentCodeList` and `ViewQuickCodeList` without a `demographicNo` answer an empty body with 200. Test: `DxResearchPatientUnitTest`.
   The new classes have no coverage floor. SonarCloud was not looked at for the classes of reports, registry, prevention and schedule.
   `.github/spotbugs/spotbugs-exclude.xml`, the entry for `PrintLabDaySheetController` (line 442), is not needed any more: the class no longer uses `FilenameUtils`. `.github` belongs to the owner.
5. **Faults not repaired yet** (none was started; write the failing test first). Line numbers are of 31 December 2026 and move.
   - `dxResearch.jsp:392`: `update_date(…, ${providerNo})` in an `onclick` has no quotes, so changing a start date fails for provider numbers with letters. Repair: `'${carlos:forJavaScriptAttribute(providerNo)}'`; look at how `update_date` uses the value.
   - `contact-editor.js:13-28`: a person can be stored as a contact without a name.
   - `addappointment.jsp:772`, `appointmentgrouprecords.jsp:161,337`, `appointmentaddrecordprint.jsp:128`, `appointmentaddrecordcard.jsp:127,158`: 500 in a session without a schedule. They call `Integer.parseInt` on the session value `programId_oscarView`, which only the schedule pages set. All five need one reader that gives the "no program" value for a missing one; look up what the schedule sets when no program is chosen before you choose it.
   - `CodingSystemManager:41-56`, `oscarReportDxReg.jsp:199-205`, `billingBC.jsp:2266-2270`: offer SnomedCore where its table is missing (500).
   - `oscarReport/oscarReportCalendarPopup.jsp:41-48`: 500 for an unreadable year or month (`Integer.parseInt` of a request parameter). Read them in the controller and answer 400, as `ShareCalendarPopupController` does.
   - `error/failure.jsp` shows nothing, but `ManageDocumentController`, `EditTicklerController`, `EditTicklerTextSuggestController` and `ViewPublicPageController` name it. `demographicsearch2apptresults.jsp:284,287,425` sends three fields twice.
   - `printEnvelope.jsp`: NullPointerException when the stored printer preference has no value.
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

## Decisions already made
- Addresses that only links and GET forms open answer GET and HEAD only. `/report/ViewReportonbilledphcp`, `/prevention/printPrevention` and `dxResearchLoadQuickListItems` keep POST because pages post to them.
- Rights were only moved, never widened, and no new check for a single patient was added; the existing ones (chart history, receipt, prevention print) are unchanged.
- The prevention report answers 404 for a set of patients that does not exist. Before, it ran for the whole clinic.
- The registry windows hand their values to the page, not to the session, because two windows replaced each other's list.
- `DemographicEditController` keeps many constructor parameters (Sonar S107) until its JSPs stop using DAOs.

## Traps
- `DxDao` has two beans (`dxDaoImpl` and `DxDao`): name one with `@Qualifier("dxDaoImpl")`, or the start fails. `PageControllerWiringUnitTest` finds this.
- After a moved or renamed address or class, write the lists again and read the difference: `PageRouteTableUnitTest -Dcarlos.updateRouteSnapshot=true`; `BeanLookupsUnitTest` and `ControllerWritesUnitTest` with `-Dcarlos.shortenLists=true`; `PageSourcePolicyUnitTest -Dcarlos.pages.writeList=true`.
- In the tests, `PageRequests.call(controller, "handler", request, response)` binds parameters and form as the servlet does; `PageServletFixture` sends a request through the whole page servlet, rights included.
- `@RequestParam(defaultValue = "") List<X>` gives a list with one empty value: use `required = false`. A plain `String` parameter takes only the first of several values.
- Rewrite route and field tables with their tests; read every row that disappears.
- The test context has two data sources: name an injected field `dataSource`.
- `docs/testing/release-2026.08-verification.json` and `…-ci-browser-fixtures.json` name tests and script checksums: a renamed test breaks them.
- `CLAUDE.md` still names `ManageLetters`; it is `PatientLetterTemplateService` now.
