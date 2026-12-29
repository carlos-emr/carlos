# Module `demographic`: plan

Patients, exports, programs, reports, diagnosis registry, dashboards. The table `demographic-operations.tsv` has one row for every operation: old address, parameter that chose it, new address, HTTP method,
right, firewall rule, callers, remark. The remark of a finished row begins with `[done]`. This page says how the operations are put together and what the table cannot say. What is finished on the branch, and in
what state, is in the notes of the branch.

Java paths start at the package root. `jsp/` = `src/main/webapp/WEB-INF/jsp/`; `js/` and `web/` lie below `src/main/webapp/`. Line numbers were read on 29 December 2026 and move.

## 1. Rules that hold for every operation

1. An old address whose every value chose an operation disappears: 404. An old address with an operation of its own stays and refuses the values that chose another operation with 400
   (`params = "!method"`; where several harmless values were sent, `params = "method!=saveTickler"`). Values that only name the default are ignored as before.
2. Writes are `@PostMapping`, reads that only a link opens are `@GetMapping`, the rest `@GetOrPostMapping`. Each handler declares one right, exactly the one that its branch checked. Rights do not change with the split.
3. Our own pages, scripts, checks and documents send the new address; nothing keeps the old form. Built addresses and hidden fields are found by hand (section 4). REST answers keep their text letter for letter.
4. One controller per feature, up to about 15 handlers or 600 lines; the one-page classes of the same feature join it, in one commit per feature. Names in the words of the domain, no digits. A handler reads like a
   recipe; rules, queries and files belong to a service.
5. A wrong result, a refusal without a word, a 500 for bad input or patient data in the wrong place is repaired when it lies in code that changes anyway and needs about 20 lines: test first, seen failing, a commit of its
   own, an entry in the list of differences. The rest is listed only.
6. A branch that nobody sends goes with its tests; the service method behind it stays. A function without a button stays and is listed. Every address that goes for good stands in a table: what it did, why it goes, where
   its work is done now (issue #7034 collects them).
7. A check that writes an audit row or refuses in its own form (JSON) stays in the handler, which then declares `@RequiresSignIn("asks for _x itself and records the refusal")`. Such a check comes before the look at
   `problems.hasErrors()`.
8. Firewall rules name the new address exactly, never by a wildcard; addresses that are gone leave them (section 8). `scripts/waf/check-clinical-policy.py` and the two `…WafExclusionRegressionTest` classes change with them.
9. After a class: `moved-operations.tsv` (rows of the table), `page-routes.tsv` and `page-data.tsv` (written by `mvn test -Dtest='PageRouteTableUnitTest,PageDataUnitTest' -Dcarlos.updateRouteSnapshot=true`, the difference
   must show the changed classes alone), the coverage floor file of a class that goes or is renamed, `HttpMethodGuardFilter` and `MutatorActionGetRejectionContractUnitTest` (a class whose handlers all declare their methods
   leaves both), Sonar exclusions in `pom.xml`, integrity values of changed scripts (`node scripts/chart-script-integrity.js --write`, `node scripts/sync-master-record-integrity.js --write`).
10. Tests: `PageServletFixture` for address, right and refused input, a direct call of the handler or the service for the logic, `JspRenderServer` for what a page shows. No test that only repeats a declaration.

## 2. Decisions for this module

- **CDS files.** There is no address of its own for the pieces: `/form/cdsUpload` takes the pieces and nothing else, because two firewalls (rules 10131-10133 here, one in carlos-podman) let `application/octet-stream` through
  only there and only with `operation=chunk` in the query. Our page goes on sending that word; a comment at the handler and in `cds-import.js` says why, and a test holds the exact form of the address. Any other
  `operation` there: first the contract number (409 "refresh required"), then 400. No change in carlos-podman.
- **Contract numbers** go up together with the addresses: import 2 to 3 (`CdsWebService:47`, `cds-import.js:5`), export 1 to 2 (`CdsExportWebService:49`, `cds-export.js:4`, `demographicCdsExport.jsp:101,107`). They are checked
  before anything else on the two status addresses and on `/form/cdsUpload`, so an old copy of the page in a browser learns it with its first request. The number inside a downloaded export report
  (`CdsExportLedgerService:331`) is another one and stays. 19 checks and tests name the numbers.
- **`demoReport=true`** of the report export (`DemographicCsvReport`, `RptDownloadCSVServlet:165,258,273-580`) goes. First prove on the ordinary CSV what its steps in `scripts/report-typed-queries-playwright-checks.js`
  (:240,266,283,293,299) prove: stored condition instead of a posted one, guarded formulas, 400, failure.
- **Four static pages go**: `src/main/webapp/demographic/zdemographictitlesearch.htm`, `zadddemographicswipe.htm`, `zdemographicaddarecord.htm`, `src/main/webapp/provider/zprovidertitlesearch.htm`. Only
  `docs/unused-files-report.md:59` names one.
- `status` of `dxResearchUpdate` (C resolve, D delete, empty = new date) stays data. The six transitions of the waiting list of programs are six addresses.
- **These addresses disappear**: `/admin/MergeRecords`, `/demographic/ViewDemographicEditDemographicJs`, `/dxCodeSearchJSON` (done), `/form/cdsExportControl`, `/form/cdsImportControl`,
  `/oscarReport/oscarMeasurements/SelectCDMReport`, `/oscarReport/reportByTemplate/addEditTemplatesAction`, `…/generateOutFilesAction`, `…/uploadTemplates`, `/oscarResearch/dxresearch/dxResearchUpdate` (done),
  `/oscarResearch/oscarDxResearch/dxResearchUpdateQuickList` (done), `/report/DemographicReport`, `/report/ViewClinicalExport`, `/web/dashboard/display/BulkPatientAction` (done).
- `/provider/providercontrol` with its `displaymode` belongs to the module `admin`.
- `ObecController` and `ViewShareCalendarPopupController` last: the calendar class is also used by the JSP `share/CalendarPopup.jsp`.
- A reviewed CDS class (hash list of the crosswalk) is read against the crosswalk after the change; a sentence in its `reviewNotes` says what changed, then the hash is written.

## 3. Controllers by feature

Addresses stand in the table. "joins" = one-page classes without an operation that move into the controller afterwards, from the form they have then. "Lines" = size of the class today.

| Controller (package) | made of | remarks |
|---|---|---|
| `DashboardController`, `DashboardManagerController`, `DrilldownPatientsController` (`dashboard.display`, `dashboard.admin`) | done | joins `ViewSharedOutcomesDashboardController`, `ExportResultsController`; repairs in section 7 |
| `DxResearchController`, `DxQuickListController`, `DxAssociationsController`, `DxCodeSearchController` (`dxresearch.pageUtil`) | first three done | joins: the two code lists of `ViewDxResearchController` into the first; `ViewDxResearchCustomization`, `ViewDxResearchNewQuickList`, `LoadQuickList`, `LoadQuickListItems` into the second; `DxResearchCodeSearchController` and `DxCodeSearchJsonController` become the fourth. `LoadQuickListItems` answers 500 without a name: 400, and its session values become model values |
| `ContactSearchController` (`demographic.pageUtil`) | done | |
| `PatientSetController` (`demographic`/`report`, one place) | `DemographicSetEligibility` 77, `ViewDemographicCohort` 40, the write in `addDemoToPatientSet.jsp` | joins `DemographicSetEdit`, `RptCreateDemographicSet`, `ViewAddDemoToPatientSet`; the bean `report.data.DemographicSets` is made with `new` in seven classes and six pages |
| script of the clinic for the patient record | `ViewDemographicEditDemographicJs` 52 | the page `demographiceditdemographic.js.jsp` goes; `/demographic/DemographicExtensionScript`: sign-in, then `_demographic` read OR write in the handler; `web.xml:429` names the new address |
| `DemographicRelationshipController` (`demographic.pageUtil`) | `AddDemographicRelationship` 174 | joins the class that deletes a relationship; service `DemographicRelationshipService` exists |
| `DemographicMergeController` (`demographic.pageUtil`) | `DemographicMergeRecord` 221 | merge and unmerge; `admin/web` has a class of the same old name |
| `DemographicAddController`, `DemographicSearchController` (`demographic.pageUtil`) | exist | the first takes `/demographic/ViewDemographicAddARecordHtm` as a second address; the second takes `ViewSearch` (`show`), `ViewZdemographicFullTitleSearch` (`showSearchBar`), `ViewDemographicSearch2ReportResults` (`searchForReport`) |
| `DemographicAddRecordController` 529 | one operation | saves a blank patient (registered); what is written after the commit (:434,476-481) belongs into one service method |
| `RourkeExportController` 4,064, `DemographicExportController` 4,951 | three handlers; two by HTTP method | the export itself becomes a class made for each run (`ObjectProvider`), its code unchanged, in a commit of its own, because it keeps its state in fields; the form becomes a class with the defaults of the page |
| `CdsUploadController` (`demographic.cdsimport.web`) | `CdsUpload` 125, uploads part of `CdsImportStatus` 137 | begin, append (`/form/cdsUpload`), finish, abandon, list, status, listChunks; the body is raw, nothing may bind the form before it is read |
| `CdsImportRunController` (`demographic.cdsimport.web`) | `CdsImportControl` 114, rest of `CdsImportStatus` | status, listPatients, listDiagnostics, cancel, resume, review; joins submit, page, report, diagnostic, legacy log if the size allows |
| `CdsExportRunController` (`demographic.cdsexport.web`) | `CdsExportControl` 82, `CdsExportStatus` 108 | status, history, cancel, resume; joins the other export pages. One shared method answers JSON, checks right and contract number first, and names the accepted parameters of the operation |
| `ProgramAdmin` 357, `ProgramReferral` 192, `ProgramReport` 126, `ProgramWaitlist` 115 (`programs.web`) | stay four | activate and deactivate over one method; the report shares the two dates with their swap; the six transitions are six handlers over `transitionReferral` |
| `ClinicalReportController` (`report`) | `RunClinicalReport` 310, `RemoveClinicalReportFromHistory` 86, clinical export of `ViewReport` | the export stands in `ClinicalExport.jsp:50-131` today |
| `ReportFormController`, `ReportFormFieldsController` (`report`) | `ReportFormRecord` 125; `ReportFormConfig` 154, `DemoConfig` 148, `Caption` 108, `Order` 115 | show, add, delete, restore; 12 handlers over the same start. Three of the pages compare the translated label of the button today |
| `ReportProvidersController` (`report`) | `ReportProviderRoles` 71, `DbManageProvider` 137 | field names contain the provider number: make them plain names; right is `ReportProviderRoleService.canManage`; `DbManageProvider` deletes and inserts without a transaction |
| `ViewReportController` 308 (33 addresses) | operations move out | `ViewReportResult`: its work stands in the servlet `reportDownload` (`web.xml:710`), which goes. What is left is looked at once more: a page belongs to its feature |
| `ReportDaySheetController` | `ViewReportDaySheet` 40 | the write stands in `jsp/report/reportdaysheet.jsp:137-160` |
| `CdmReportController` | `RptSelectCDMReport` 110 | three living values, `medicationsPrescribed` is dead |
| `PatientLetterTemplatesController`, `PatientLettersController` (`report`) | `ManagePatientLetters` 279, `DownloadPatientLetters` 168; `GeneratePatientLetters` 121 | joins `ViewManageLetters`, delete, preview; `GenerateEnvelopes`. The upload has its own answers 400, 500, 503 with the page |
| `RptByExamplesFavorite` 204, `RptDemographicReport` 221 | one controller each | favourites: edit, delete, save (joins the list of all favourites). Report: run, save, load, patient set; the check of the criteria (:93-101) belongs to run, save and patient set; the words `run=<query>` of the audit row stay; a first column that is not the patient number is refused with 400 for a patient set (:172) |
| `ReportTemplateLibraryController` and a class for the export of a result (`report.reportByTemplate`) | `ManageTemplates` 159, `UploadTemplates` 147; `GenerateOutFiles` 253 | joins `GenerateReport`, `ExportTemplate`, the six classes of the template groups. The handlers of the groups declare the right that `RBTGroupManager` asks for (adding: `_admin` write), so that a refused user gets the 403 page instead of the 500 page; test with a user who has `_report` only |
| `WaitingListController`, `WaitingListNameController` (`waitinglist.pageUtil`) | `WLSetupDisplayWaitingList` 413; `WLEditWaitingListName` 202 | the row is chosen by selector fields; answers with the list page and 400, 403 or 409. Names: show, create, rename, remove; `wlNewName` falls back to `wlChangedName` |
| `CalendarPopupController` (`share`) | `ViewShareCalendarPopup` 190 | dead branch; late |

## 4. Addresses and parameters made from parts

Rows of finished pages are left out.

| where | what it does | what to do |
|---|---|---|
| `reportConfiguration.jsp:99`, `manageProvider.jsp:99`, `dxResearchCustomization.jsp:88,91,94`, `jsp/admin/demographicmergerecord.jsp:155,229`, `demographicappthistory.jsp:499,508`, `RptByExample.jsp:154,158` | relative form actions and links | with the context path |
| `cds-import.js:555,579-582,618-657,1036-1037,1058`, `cds-export.js:267-284,432,440` | `'/form/' + route`, operation in the fields | one address per operation |
| `scripts/sync-master-record-integrity.js:46` | address with `asset=` | new address |
| `SelectCDMReport.jsp:119,128,137`, `ReportDemographicReport.jsp:243,371,372,375,380`, `EditWaitingListName.jsp:147,158,181`, `resultReport.jsp:195-196`, `ClinicalReports.jsp:762-764`, `reportFilter.jsp:182,184`, `demographicSetEdit.jsp:172-178` | several buttons, told apart by name and value or `onclick` | `formaction` (checks find the waiting-list buttons by their `onclick`) |
| `RptByExamplesAllFavorites.jsp:107-125`, `DisplayWaitingList.jsp:425-448` | script fills hidden fields; action with `#anchor_n` | script sets the new address |

- Addresses built in script that stay as they are: envelopes (`GenerateLetters.jsp:359`, `edit.jsp:92`, `edit-form-personal.jsp:171`, `edit-form-clinical.jsp:172`, `edit-view.jsp:173`), `reportindex.jsp:178`,
  `DisplayWaitingList.jsp:464-484`, `DisplayPatientWaitingList.jsp:65-84`, `js/demographic/waiting-list-submit.js:4`, `waiting-list-confirm.js:7`, calendar (`appointmentprovideradminday.jsp:1192`,
  `appointmentprovideradminmonth.jsp:1031`, `js/schedule-workspace/workspace-toolbar.js:193`).
- `displaymode`/`dboperation` sent but read by nobody, go: `PMmodule/common/OscarDemographicLinkTag.java:73`, `demographicUpdateConflict.jsp:86`, `demographicupdatearecord.jsp:109-110`
  (`scripts/lib/chart-reload-witness.js:149-151` expects exactly these), `add-form-clinical.jsp:669-670`, `add-form-personal.jsp:168-169`, `edit.jsp:630,632`, `edit-form-clinical.jsp:1271-1272`,
  `demographicappthistory.jsp:499,508`, `demographicsearchresults.jsp:147-148`, `zdemographicfulltitlesearch.jsp:151,154`, `demographicsearch2apptresults.jsp:284,287`.
- **Checks that stay green when they are forgotten**, because they count or hold requests by the old address: `report-query-by-example-playwright-checks.js:227`,
  `waiting-list-row-actions-playwright-checks.js:101`,
  `demographic-merge-clinical-history-playwright-checks.js:114,123` (lets a merge through only for its own patients), `lib/cds-metadata-transport.js:169,177` (takes the kind of list from `section`: needs a map from
  address to kind). They change with the pages, and the test must have seen a request to the new address. All others wait for the request and fail loudly.

## 5. What needs a hand

- **Uploads:** `UploadTemplatesController:161` (templateFile), `ManagePatientLettersController:93` (reportFile; own answers 400, 500, 503 with the page).
  `CdsUploadController`: raw body, nothing may bind the form before the body is read.
- **Pages that write or send a file:** `demographicCohort.jsp:126-135`, `addDemoToPatientSet.jsp:60-68`, `reportdaysheet.jsp:137-160`, `ClinicalExport.jsp:50-131`, `reportExport.jsp`, `reportResult.jsp:39-45`.
- **Nested or made names:** `programForm.*`, `referralForm.*`, `value(…)` of the three CDM reports, `waitingListBean[n].…`, `name<providerNo>`, `type<providerNo>`, `demoNo<i>`, `report_measurement*`,
  `numerator<n>_<key>`, `filter_<n>`, `value_<n>`.
- **Controllers used by others:** `ObecController.DOWNLOAD_CATEGORY/PREFIX` (`util/OscarDownload.java:242-243`); `GenerateEnvelopesController.NO_PATIENTS_SELECTED_ATTRIBUTE` (`GeneratePatientLettersController:78`);
  `DemographicExportController.CMS4` (`demographicExport.jsp:55,567`); three static methods and a record of `ViewShareCalendarPopupController` (`jsp/share/CalendarPopup.jsp:44-57,108`). Static helpers used by tests:
  DemographicExport, GenerateEnvelopes, RptByExample.isEnabled, RunClinicalReport, WLSetupDisplayWaitingList, RptInitializePatientsMetGuideline. A controller never calls another one: what they share is a class of its own.
- **Same class name twice:** `DemographicMergeRecordController` (`demographic/pageUtil`, `admin/web`), `ViewSearchController` (also `mds/gate`). Base classes with hooks: none (all extend `PageSupport`).
  Constructors not public: RptByExample, ExportTemplate, GenerateOutFiles, GenerateReport, UploadTemplates.
- **State of one request in fields, more than plain setters:** DemographicExport (:387-396, form :4656-4946), RourkeExport (:4072-4214), RptViewAllQueryByExamples (:85-97, "today": would stay the day of the start),
  RptDemographicReport (:72, reads the form when it is made), DemographicAddRecord (:110), WLEditWaitingListName (:55), RptFluBilling (:85), ProgramAdmin (:79), ProgramReferral (:68).
  Defaults that move into the form class: SubmitCdsImport (:54 `matchProviderNames=true`), CdsImportStatus (:51-55), CdsExportStatus (:46), CdsExportControl (:46), CdsImportControl (:60).
- **Two rights at once** (one declared, the other in the handler): CDS import and export, eRourkeExport (`_demographic:r`, `_admin:r`), DemographicExport (`_demographic:r`, `_demographicExport:r`), day sheet (`_report:r`,
  `_appointment:w`), ExportResults (`_tickler:w`, `_demographic:r`). `DemographicExtensionScript`: `_demographic` r OR w: sign-in and check.
- **Only for the patient** (`@RequiresSignIn("checks _demographic for the patient")`): ViewDemographicAudit, Display/ManageHealthCareTeam, Display/ManageFirstNationsModule, LabelPrintSetting, EnrollmentHistory,
  DemographicEdit, DemographicUpdate, the four label PDFs (`DemographicLabelAccess`), ReportEChartHistory.
- **Undeclared answers:** `addToStudy`, `medicationsPrescribed` (`ReturnedOutcomesUnitTest:59,85`, `RptDemographicReportControllerUnitTest:399`): both rows are dead.
- **Values kept in the session:** waiting list (`WLSetupDisplayWaitingListController:389-405`, six), `LoadQuickList` and `LoadQuickListItems`, CDM contexts, history of the clinical reports (session mutex), results of report by template.
  `setupDxResearch` writes `quickListUser.lastUsed` on GET (bookkeeping, stays, with a comment).
- **No operation, but not the simple form:** `DemographicAdd`, `DemographicEdit` (forward targets of POSTs, give DAOs and managers to the page; Edit writes its own row for a refused patient, `auditRefusedOpen` :172,240),
  `DemographicUpdate` (951 lines, POST, `sendRedirect` and null :535-536). `ViewAddDemoToPatientSet`: its page writes, the write becomes a `@PostMapping` handler. `RptDemographQueryFavouriteDelete`: `@PostMapping`.
  `ViewDxResearch` (four addresses, branches on the end of the path :92), three `RptInitialize…CDMReport` (`MappedFormValues`, `CdmReportContexts`), `ViewClearSession` (beacon POST from `resultReport.jsp:72`),
  `ViewReportController.ontarioOnly` (404 for Catchment, VisitControl), `templateEditor` :284 and `templateLibrary` :292 (also for authors). Groups of report templates: POST, then a forward to `rbtGroup`, `tempInGroup`,
  which need GET and POST.

## 6. Duplicate addresses, addresses nothing reaches

- **`setupDxResearch` below `dxresearch` and `oscarDxResearch`:** both are used and frozen: one handler with two addresses. `dxresearch/`: `EctDisplayDxController:82`, `RecordUxService:210` (REST),
  `jsp/casemgmt/navigation.jsp:365`; `oscarDxResearch/`: `HealthTrackerPage.jspf:476` and installed eForms (`.do`).
  All other registry addresses exist only below `oscarDxResearch`; the alias `dxresearch/dxResearchUpdate` is gone. OSCAR knew only `oscarDxResearch/`; the other family came with the change to Struts 2.
- **Frozen:** both `setupDxResearch`, `/form/cdsUpload`, `/web/dashboard/display/DashboardDisplay` (`?method=getDashboard&dashboardId=`), `/demographic/cdsSourceFields`.
- **Nothing reaches it, stays, for #7034** (searched in pages, scripts and Java): `/demographic/ViewAddDemoToPatientSet` (only `addToPatientSet` in `js/demographic/record-encounter.js:13-20`, which nobody calls),
  `/demographic/ViewDemographicCohort` (only itself), `/report/DemographicSetEdit` and `/report/SetEligibility` (only `demographicSetEdit.jsp:155,171`), `/report/CreateDemographicSet`, `/RunClinicalReport` with
  RemoveClinicalReport, ViewClinicalExport, ViewReportExport (only `ClinicalReports.jsp:370,378,392`), the CDM reports (no menu leads to `SetupSelectCDMReport`; `scripts/playwright-suite.json:6662` says so),
  `/report/printLabDaySheetAction`, `/demographic/ViewAddNewDemographicSwipe`, `ViewDisplayFirstNationsModule`, `ViewManageFirstNationsModule`, `/form/importLogDownload` (only `CdsImportMaintenanceFilter:73` and one
  check), `exportTemplateAction` (only says that the service is discontinued).
- **Pages without the handler that fills them** (candidates for "an alias goes", one by one): `/oscarReport/ViewEditCodeDesc`, `ViewOscarReportDxReg`, `/oscarReport/oscarMeasurements/ViewCDMReport`,
  `ViewSelectCDMReport`, three `ViewInitialize…CDMReport`, `/oscarReport/reportByTemplate/ViewListTemplates`, `ViewResultReport`, `ViewTemplateGroups`.
  `docs/ui-tests/release-2026.08-workflow-coverage-expansion.md:157,248-262` lists such candidates.
- **Dead branches:** calendar `&formdatebox=` (last sender `billingSim.jsp`, deleted with #7207 on 2026-12-12), `reportFilter.jsp:57-71` (`undelete`, label "Delete", a link that is never printed), the rows marked `dead`.

## 7. Defects

**To repair with the class they belong to**, each with a test that is seen failing first and an entry in the list of differences. All read, not run.
- Dashboards: the button "Dashboard Manager" (`dashboardDisplayController.js:53-58`) posts only `dashboardId` and gets 400, so it never opens the page: a link (`DashboardDisplay.jsp:120`, `a.dashboardManagerBtn`) to
  `/web/dashboard/admin/DashboardManager?dashboardId=…`, its click handler goes. `error/failure.jsp` is an empty page: a metric set or indicator that does not exist is a 404, a missing, unknown or "%" provider in the
  shared drill-down a 400 (then `ProviderDao` leaves the constructor of `DashboardController`). `DashboardManagerImpl.getDrilldownData` (:544-551) and `getIndicatorTemplateXML` end in a NullPointerException for an unknown
  indicator (`getTemplate()` before the null check): 404. Excluding patients for an unknown indicator (`getDrilldownIdentifier` null): 404.
- `demographicSetEdit.jsp:176-178` with `DemographicSetEligibilityController:77`: the label of the button is translated (es Borrar, fr Supprimer, pl Usuń, pt_BR Deletar): patients are marked not eligible instead of removed.
- `reportResult.jsp:39` compares with the English "Report in CSV": in es, fr, pl, pt_BR the CSV button shows the page. Both are gone with their own addresses.
- `ReportDemographicReport.jsp:157-168,225,243`: "Load Query" is refused while no field is ticked: this button without the check.
- `demographicCohort.jsp`: null pointer for a missing patient (:132), title "JSP Page" (:66). `addDemoToPatientSet.jsp:66` stores a set without a name (registered); the same without a name in
  `RptDemographicReportController:181`. `demographicSetEdit.jsp:180,293-294`: a field nobody reads and a form name that does not exist: go.
- `reportFormCaption.jsp:138`: a caption of one character counts as none, "Add" then inserts a second row. `reportFormConfig.jsp:153,186`, `reportFormDemoConfig.jsp:129,162` call `onSelField()`, which exists nowhere: goes.
- `rourkeExport.jsp:87ff`: what `RourkeExportController:250-267` collects for the form is never shown (fields without a value; already so in the Struts version).
- `DemographicAddRecordController` saves a blank patient (registered).
- Waiting list names: `DisplayWaitingList.jsp:335` sends `waitingListId`, read by nobody, and `WLId` (`EditWaitingListName.jsp:139,174`) is never set, so the list is not preselected.
- `WLSetupDisplayPatientWaitingListController:70-71`: a missing right is a `RuntimeException` (recorded as 500): 403.
- 500 for bad input: `jsp/share/CalendarPopup.jsp:60-62`, `oscarReportCalendarPopup.jsp:41-42` (year, month), `RBTAddToGroupController:85`, `RBTRemoveFromGroupController:82`: 400.
- `RptByExamplesFavoriteController:104,195`: an empty `newQuery` (no page sends one) with an id takes the name away from the favourite instead of opening the editor: gone with the address of the editor.
- Leftovers in files I change: `RptSetupSelectCDMReportController:78-80` (message "hello"), `addEditTemplate.jsp:148-169` (old copy of the form in a comment), `programAdminForm.jsp:141,150,159` (markers nobody reads), `_csrf`
  fields (`ManageDemographicQueryFavourites.jsp:78`, `ReportDemographicReport.jsp:226`), `demographic/pageUtil/DemographicMergeRecordController:81,144`, `WLSetupDisplayWaitingListController:157` (`remove` only logged),
  `authz-read-routes.js:22-29` (comment about SetEligibility is out of date), `demographic-cds-lifecycle-playwright-checks.js:348` (names `/cdsImportInspect`, which does not exist), comments with "Struts" or "2Action".

**Found, not changed** (for the list of findings in the pull request)
- `DbManageProviderController:116-150` deletes the rows of a list and inserts them again without a transaction; `DemographicAddRecordController:434,476-481` writes the rest of a new patient after the commit: one service method each.
- An empty name of a waiting list changes nothing and says nothing (`WLEditWaitingListName`): needs a text in five languages.
- Code systems without a search are offered (`oscarReportDxReg.jsp:197-200`, `billingBC.jsp:2266-2270`; packaged default `dxResearch_coding_sys = icd9,ichppccode`): offer only the searchable ones. `/dxCodeValidateJSON` gets
  the system in small letters; `SnomedCore` (`AbstractCodeSystemDao:50`) ends in 500.
- `scheduleflipview.jsp:99-101`: the branch `originalpage=waitingList` is never true (finding 278 in `docs/ui-tests/app-findings-log.md:625`; the rest of that finding is out of date: `reportindex.jsp:401` opens the waiting
  list). `ExportTemplateController` only shows "service discontinued".

## 8. Firewall rules of this module

Worked out with the real engine for all new addresses (96 operations, no difference). 900 = `debian/assets/modsecurity/REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf`. The rules 1099 and 1106 for the dashboards and 1154 for choosing a
patient are done. Still to change with their classes:

- 1401 (900:1176): `SecRule REQUEST_URI "@rx ^/carlos/oscarReport/(?:RptByExamplesFavorite|RptByExamplesFavoriteEdit|RptByExamplesFavoriteDelete)(?:[;?]|$)" \` (without the last name if the script of the page empties
  `newQuery` and `query` before it sends the deletion).
- 1402 (900:1184): `SecRule REQUEST_URI "@rx ^/carlos/oscarReport/reportByTemplate/(?:addTemplate|updateTemplate)(?:[;?]|$)" \` with `"id:1402,phase:1,pass,nolog,chain"`, then `SecRule REQUEST_METHOD "@streq POST" \` with the
  actions; the condition on `ARGS:action` goes; never the address that deletes.
- 1133 (900:2136): `SecRule REQUEST_URI "@rx ^/carlos/demographic/AddRelationSave(?:[;?]|$)" \`
- 1099 (900:1282, one flat list): add `demographic/AddRelationSave|waitinglist/WaitingListEntryUpdate`, take out `demographic/AddRelation|waitinglist/SetupDisplayWaitingList`.
- Tests that name the old addresses: `ClinicalProseWafExclusionRegressionTest:77` (waiting list), `:193` (row 1133), `ReportAuthoringWafExclusionRegressionTest:76`, `scripts/waf/check-clinical-policy.py:812,1086,1567`
  (in `body_smuggling_targets`, table `special`, `waitinglist/SetupDisplayWaitingList` becomes `waitinglist/WaitingListEntryUpdate`), `scripts/waf-exclusion-routes.test.js`. `RESPONSE-999…conf:48` names an address in a text.
- Other lists: `HttpMethodGuardFilter` loses the entries for `submit` and the clinical report with their parameters. `CdsImportMaintenanceFilter:66-76` names every new `/form/cds…` address. `web.xml:429` names
  `DemographicExtensionScript`. Unchanged: `debian/assets/nginx/carlos-emr.conf:804`, `MsgPdfAttachmentResolver:156`, `CrossOriginOpenerPolicyFilter:63`.

## 9. What nobody has looked at

- The export methods of `DemographicExport` and the `build…` methods of `RourkeExport` line by line; the second half of `RptDownloadCSVServlet`; pages of other modules only at the call.
- Installed eForms and outside systems only through the list of frozen addresses; carlos-podman only its rule for `cdsUpload`.
