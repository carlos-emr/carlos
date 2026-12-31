# demographic: patients, exports, programs, reports, diagnosis registry, dashboards

Form of `differences.md`. "Before" is the Struts version unless something else is said. Classes are named without `Controller`; pages lie below `src/main/webapp/WEB-INF/jsp`.

- demographic-1 `/oscarResearch/oscarDxResearch/dxResearchLoadAssociations` (associations of issues with diagnoses of the registry), upload of a list. The stored list stays when "Replace" is chosen and the file brings no usable
  association, and when a row cannot be stored half way: before, the list was emptied first and row by row, so it was gone or half there. Without a file the page says so; before, a failure. The operations have
  addresses of their own; `method` at the old address is refused with 400. "Add an association" (`method=addAssociation`) is gone: no page ever sent it.
  Addresses: `/oscarResearch/oscarDxResearch/dxResearch{List,Export,Upload,Rebuild,Clear}Associations`. Test: `DxAssociationServiceUnitTest`, `DxAssociationsUploadJspIntegrationTest`, `DxAssociationsControllerUnitTest`.
- demographic-2 `/oscarResearch/oscarDxResearch/setupDxResearch`, `/oscarResearch/dxresearch/setupDxResearch`, `/oscarResearch/oscarDxResearch/dxResearch`, `…/dxResearchUpdate` (registry of a patient). A patient or provider number that
  cannot be read is 400 (before, an error page with status 200, or 500), a quick list that does not exist 404. After a code that does not exist the page has no heading with the name of the quick list. The redirects carry
  no empty `quickList=` or `providerNo=`; without a provider the page is for the user. An entry, the precision of its start date and its audit row are stored together or not at all.
  Test: `DxResearchControllerTest`, `DxRegistryServiceUnitTest`, `DxRegistryStartDateIntegrationTest`, `DxResearchJspIntegrationTest`.
- demographic-3 `/oscarResearch/oscarDxResearch/dxResearchUpdateQuickList` (editor of the quick lists) is gone; "Add" and "Remove" have an address each. A typed code is looked up letter for letter: before, `%` or `25_` was
  accepted when any code fitted the pattern, and stored as it was typed. Enter in a field for a code adds, before it did nothing. A name that is empty, longer than 100 characters or has a control character is 400; after a
  code that does not exist the page shows the list, before it came without its lines.
  Addresses: `/oscarResearch/oscarDxResearch/dxResearch{Add,Remove}QuickListItems`. Test: `DxQuickListControllerUnitTest`, `DxResearchQuickListInputUnitTest`, `Icd9DaoIntegrationTest`.
- demographic-4 `/web/dashboard/**` (dashboards, drill-down, their administration). A number of an indicator or a list of patients that cannot be read is 400: before, the patient was left out, or an empty page with 200 came. A
  change of the ticked patients answers 204, before an empty 200. The drill-down without `_dxresearch` write answers 403 with the page of every refusal, before `securityError.jsp` with 200; the drill-down of the shared outcomes
  dashboard without the right to look an indicator up 403, before 500. A dashboard that does not exist is 404. A request to `BulkPatientAction` without a known `method` excluded the patients; the address is gone.
  Addresses: `/web/dashboard/display/{AssignTicklerSave,BulkPatientExclude,BulkPatientAddToDiseaseRegistry,BulkPatientSetInactive,ICD9Description,DrilldownDisplayBySharedMetricSet}`,
  `/web/dashboard/admin/DashboardManager{Save,SetActive}`. Test: `DrilldownPatientsControllerUnitTest`, `DashboardManagerControllerUnitTest`, `DashboardManagerJspIntegrationTest`, `SharedDashboardProviderContextUnitTest`,
  `DashboardTemplateProviderDefaultUnitTest`.
- demographic-5 `/demographic/ViewContactSearch`, `/demographic/ViewProContactSearch`, `/demographic/ViewProfessionalSpecialistSearch` (windows that pick a contact). The window for persons finds them in every language: before, it
  compared the label of its button with the English "Search", so in Spanish, French, Polish and Portuguese nobody was found. "No results" stands only after a search. The buttons "Last Page" and "Next Page" are gone: the list was
  never cut. Test: `ContactSearchJspIntegrationTest`.
- demographic-6 `/web/dashboard/**`, repairs. Before, a missing indicator, a missing entry of the shared outcomes dashboard or a user without the right to look an indicator up ended in the error page with 500, or in
  `error/failure` with 200. Now `DisplayIndicator` without `_dashboardDrilldown` read is 403 (the right was asked before too, and led to 500), `DisplayIndicator`, `DrilldownDisplay`, `ExportResults` and `BulkPatientExclude`
  with an unknown indicator are 404, and `DrilldownDisplayBySharedMetricSet` is 400 without a known provider and 404 for an unknown measure. The button "Dashboard Manager" on a dashboard opens the entry of this dashboard: it
  posted only the number of the dashboard, which the manager refuses with 400. Test: `DashboardDisplayJspIntegrationTest`, `DashboardManagerMetricSetUnitTest`, `DrilldownPatientsControllerUnitTest`,
  `SharedDashboardProviderContextUnitTest`.
- demographic-7 `/report/{CreateDemographicSet,DemographicSetEdit,SetEligibility}`, `/demographic/{ViewDemographicCohort,ViewAddDemoToPatientSet}` (patient sets). "Delete" on the page of a set takes the ticked patients out
  in every language: before, the server compared the label of the button with the English "Delete", so in French, Spanish, Polish and Portuguese the patients were marked as not eligible instead. The box in the heading of the
  table ticks all patients (it looked for a class that no box has). The page with the sets of a patient shows the sets the patient is in; before, it showed the ones the patient had been taken out of. Adding from that page is a
  POST of its own (`/demographic/DemographicCohortAddPatient`), before a GET wrote it; `ViewAddDemoToPatientSet` answers POST only. A patient the user may not read cannot be added from the page of the sets. Whoever may read the
  patients and write reports can mark them as not eligible or take them out: only the membership changes; before, the right to write the patients was needed. All patients of a request are stored in one transaction. A name that is empty or longer than its column, a number that cannot be read and more than 10 000 patients are 400. `CreateDemographicSet`, which no page
  sends, takes the patients as a list `demoNo`, before `size` and `demoNo0`, `demoNo1` …. Test: `PatientSetControllerUnitTest`, `PatientSetPagesJspIntegrationTest`, `DemographicSetsDaoIntegrationTest`.
- demographic-8 `/demographic/{AddRelation,DeleteRelation}`, `/admin/MergeRecords`, `/demographic/ViewDemographicEditDemographicJs` (relations of a patient, merging, script of the clinic). A relation is stored by
  `/demographic/AddRelationSave`, by POST only; `AddRelation` with `linkingDemo` is 400. A number that cannot be read or is no patient (0, negative) is 400 everywhere; before, the page came up without a patient, or with the
  relations of the patient 0. Merging is `/admin/MergePatientRecords`, undoing it `/admin/UnmergePatientRecords`; the old address is gone. The script of the clinic for the patient record is
  `/demographic/DemographicExtensionScript`; the old address, which without a parameter sent an unused script, is gone. Test: `DemographicRelationshipControllerUnitTest`, `DemographicRelationshipDeletionUnitTest`,
  `DemographicMergeRecordControllerMergeUnitTest`, `DemographicWebUnmergeIntegrationTest`, `MasterRecordScriptsUnitTest`.
- demographic-9 `/form/{cdsUpload,cdsImportStatus,cdsImportControl,cdsExportStatus,cdsExportControl}` (import and export of patient records). Each operation of the JSON protocol has its own address: `cdsUploadBegin`,
  `cdsUploadFinish`, `cdsUploadAbandon`, `cdsUploadList`, `cdsUploadStatus`, `cdsUploadListChunks`, `cdsImportListPatients`, `cdsImportListDiagnostics`, `cdsImportCancel`, `cdsImportResume`, `cdsImportReview`,
  `cdsExportHistory`, `cdsExportCancel`, `cdsExportResume`; `cdsUpload` takes only the pieces of a file, with `operation=chunk`, as the firewall asks. The contract with the page is number 3 (import) and 2 (export).
  A page loaded before the update is told to load again: 409 `IMPORT_CLIENT_REFRESH_REQUIRED` or `CDS_EXPORT_CLIENT_REFRESH_REQUIRED` where the address still exists, 404 for the two `Control` addresses, which are gone.
  The page itself reads a 404 of a server that does not know its address in the same way. A failure without a code of its own is written into the log, as types and places in the code.
  Test: `CdsImportWebActionsUnitTest`, `CdsWebContractUnitTest`, `CdsImportActionPrivilegesUnitTest`, `CdsExportWebActionsUnitTest`, `scripts/cds-*.test.js`.
- demographic-10 `/programs/{ProgramAdmin,ProgramReferral,ProgramReport,ProgramWaitlist}` (clinical programs). Each operation has an address of its own: `ProgramAdminEdit`, `ProgramAdminSave`, `ProgramAdminActivate`,
  `ProgramAdminDeactivate`, `ProgramAdminAddStaff`, `ProgramAdminRemoveStaff`, `ProgramReferralSave`, `ProgramReportExportCsv`, `ProgramWaitlist{Enroll,Hold,Resume,Decline,Withdraw,Complete}`. The four old addresses show their
  page for GET; with a parameter `method` they are 400, and a POST is 405. The fields of the two forms have no prefix `programForm.` or `referralForm.` any more. A change without the number of the program is 400, before 403 or
  the form with a message. The report asks for its right at the address, before in the service. Test: `ProgramPagesUnitTest`, `ClinicalProgramsAndWaitlistUnitTest`, `scripts/facility-disable-browser-checks.js`.
- demographic-11 `/report/ViewReportForm{Config,DemoConfig,Caption,Order,Record}` (the pages that set up the configured reports). Each operation has an address of its own: `ReportFormConfigSelectTable`, `ReportFormConfigAddField`,
  `ReportFormConfigDeleteField`, `ReportFormDemoConfigAddField`, `ReportFormDemoConfigDeleteField`, `ReportFormCaptionSave`, `ReportFormOrderMove`, `ReportFormRecordAdd`, `ReportFormRecordDelete`, `ReportFormRecordRestore`. The five
  old addresses show their page for GET; with a parameter `submit` they are 400, and a POST is 405. A page of a report without its number is 400, of a report that does not exist 404 (before: a page without a name, whose buttons
  stored fields for no report). A field is sent by its column and a configured one by its number, so the button "Delete" also takes out a field of the other page (before 400). The caption of a field has one operation: it is replaced if
  there is one, also one of a single character (before a second row was stored), and a caption with the character `|` stays whole. A field that the page does not offer, such as `demographic_no`, is 400. A second press on "Delete" shows
  the page. The parameters `formTableName` and `configTableName`, which nothing read, are gone, and the messages "The report is NOT added/deleted/undeleted", which could never appear. The five pages were rewritten without Java.
  Test: `ReportFormMutatorActionsUnitTest`, `ReportFieldServiceUnitTest`, `ReportFormPagesJspIntegrationTest`, `ReportItemDaoIntegrationTest`.
- demographic-12 `/report/ViewReportonbilledvisitprovider`, `/oscarReport/ViewManageProvider` (the providers of the reports). A change of a role has an address of its own: `/report/ProviderRoleUpdate` with the plain fields
  `providerId` and `role`, and `/report/ProviderRoleAdd` with `type<number of the provider>`. The page is GET; with one of its former buttons `buttonUpdate` or `submit` it is 400, and a POST is 405. A missing field is 400.
  `ViewManageProvider` is GET.
  Test: `ReportProvidersControllerUnitTest`, `ReportProviderRolesJspIntegrationTest`.
- demographic-13 `/oscarReport/reportByTemplate/{addEditTemplatesAction,uploadTemplates,ViewAddEditTemplate,ViewViewTemplate,ViewListTemplates}` (library and editor of the report templates). Adding, changing and deleting a template and the
  upload of a new or a changed one have an address each: `addTemplate`, `updateTemplate`, `deleteTemplate`, `uploadNewTemplate`, `uploadChangedTemplate`. The two former addresses are 404. The pages are GET (a POST is 405). `deleteTemplate`
  and `uploadChangedTemplate` without `templateid` are 400. After an author without the right to read reports has deleted a template, the editor offers a new template (before: a form for the deleted one). A file that the server cannot read
  is the error page with an incident number (before: "Exception: File Not Found"). The firewall rule 1402 names the two addresses that take the text of a template; it no longer looks at a parameter.
  Test: `ReportTemplateLibraryControllerUnitTest`, `ReportByTemplateLayoutJspIntegrationTest`, `ReportAuthoringWafExclusionRegressionTest`.
- demographic-14 `/oscarReport/reportByTemplate/{rbtGroup,actions/*}` (groups of report templates). The six classes are one. Each address keeps its name; the two pages are opened with GET only, because a change shows its page itself instead of a forward. Declared is the right that the change needs, `_admin` read or write; `_report` read is asked as well, as before. A number of a template that is no number answers 400, before 500; so does a deletion that names no group, which did nothing. All templates that were marked are added or none. `ViewTemplateGroups`, which showed the page without its data and which nothing named, is gone: 404. Tests: `ReportTemplateGroupsControllerUnitTest`, `RBTGroupManagerIntegrationTest` (rollback), `RBTGroupManagerUnitTest`, `LegacyGetMutationIntegrationTest`.
- demographic-31 `/web/dashboard/display/AssignTicklerSave`, `…/BulkPatientExclude`, `…/BulkPatientAddToDiseaseRegistry`, `…/BulkPatientSetInactive` (what is done with the ticked patients of a drill-down). The ticklers of one form are
  saved for all patients or for none: before, a patient who was refused left the ticklers of those before. A patient who is left out of an indicator gets an entry in the audit log; before, only the server log named patient and
  indicator. A changed status and a new diagnosis are stored together with their audit entry, one patient after the other. Test: `DrilldownPatientsServiceIntegrationTest`, `DrilldownPatientsControllerUnitTest`,
  `DxRegistryAdditionIntegrationTest`, `ExcludeDemographicHandlerIntegrationTest`.
- demographic-32 `/demographic/ViewContactSearch`, `/demographic/ViewProContactSearch` and the search of the health care team. A search for a comma without a name finds nobody; before, the error page with 500.
  Test: `ContactDaoIntegrationTest`.
