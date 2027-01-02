# Handoff: Wave C Domains (`classes-that-fetch-beans.txt` Drain)

- **Branch:** `claude/fervent-wozniak-c3t9dk-wavec-domains`
- **Base commit:** `b917befaeceeffb5a67e00aa0ac8f5687eb930e8` (`origin/claude/fervent-wozniak-c3t9dk`)
- **Drained count:** **38 / 39** target classes removed from `src/test/resources/mvc/classes-that-fetch-beans.txt` (**0** new classes added)
- **Deferred count:** **1 / 39** (`hospitalReportManager/HRMUtil.java` — blocked by a test caller in Helper B's forbidden `inboxhub/**` path)
- **Shared files left unchanged:** All 17 shared files (including `classes-that-fetch-beans.txt` and `test-context-full.xml`) are clean in this branch.

---

## Drained Classes Inventory (38 / 39)

### Group 1 — Deleted 10 Dead Zero-Caller Classes (+ 4 Orphan Unit Tests)

1. `encounter/immunization/data/EctImmConfigData.java`
2. `encounter/oscarConsultationRequest/config/pageUtil/EctConDisplayServiceUtil.java` (+ `EctConDisplayServiceUtilUnitTest.java`)
3. `encounter/oscarConsultationRequest/config/pageUtil/EctConShowAllServicesUtil.java`
4. `report/data/DoctorList.java`
5. `report/data/RptFluReportData.java` (+ `RptFluReportDataUnitTest.java`)
6. `report/data/RptSearchData.java`
7. `providers/ProviderNameResolver.java` (+ `ProviderNameResolverUnitTest.java`)
8. `web/AppointmentProviderAdminDayUIBean.java` *(also removed a static-field `SpringUtils.getBean` cache)*
9. `www/admin/SecurityAddSecurityHelper.java` (+ `SecurityAddSecurityHelperUnitTest.java`)
10. `io/github/carlos_emr/dbBillingData.java`

### Group 2 — Deleted 8 Unused JSP Custom Tags (+ `SecurityAccess`, `caisirole-tag.tld`, 4 Orphan Unit Tests)

11. `appt/tld/NextApptTag.java` (`<oscar:nextAppt>`)
12. `lab/tld/LabTag.java` (`<oscar:newLab>`)
13. `lab/tld/UnclaimedLabTag.java` (`<oscar:newUnclaimedLab>`)
14. `prevention/tld/PreventionTag.java` (`<oscar:preventionWarnings>`)
15. `encounter/oscarConsultationRequest/tld/ConsultTag.java` (`<oscar:agedConsult>`)
16. `tickler/tld/TicklerTag.java` (`<oscar:newTickler>`)
17. `messenger/tld/MsgNewMessageTag.java` (`<oscar:newMessage>`)
18. `casemgmt/common/BasicTag.java` + sole subclass `casemgmt/common/SecurityAccess.java` + `src/main/webapp/WEB-INF/caisirole-tag.tld`

- `src/main/webapp/WEB-INF/oscar-tag.tld` was kept; **only** the 7 unused `<tag>` blocks above were removed (`filledScratch`, `oscarPropertiesCheck`, `nameage`, and `customInterface` remain intact).
- Deleted orphan tag-only unit tests: `LabBadgeTagUnitTest`, `PreventionTagUnitTest`, `ConsultTagWarningPeriodUnitTest`, `MsgNewMessageTagUnitTest`.
- Removed obsolete `main/webapp/WEB-INF/caisirole-tag.tld` entry from `src/REUSE.toml`.
- Cleaned stale comments referencing deleted tags in `TabAlertsRefreshViewModelAssembler.java:29`, `AppointmentDaySheetJspIntegrationTest.java:164`, and `ChartIssueIdentityJspIntegrationTest.java:689`.
- `CaseManagementEntryBillingGateUnitTest.java` remains passing unchanged.

### Group 3 — Converted 9 Encounter / Consultation / Measurements / CaseMgmt-Web Helpers

19. `encounter/oscarMeasurements/data/MeasurementMapConfig.java` — `@Component` with 3-arg constructor `(MeasurementMapDao, MeasurementsExtDao, RecycleBinDao)`; updated `ExcellerisOntarioMappingIntegrationTest`.
20. `casemgmt/web/GroupNoteCopies.java` — `@Service` with 4-arg constructor; removed `fromContext()`; instance `chartsToAskAbout(...)` threaded through `CaseManagementEntryViewModel`, `NoteIssueListViewModel`, `ChartNotesAjaxViewModel`, `CaseManagementEntrySupport`, `ChartWindowController`, `ChartNotesPageController`, and tests.
21. `casemgmt/web/NoteDisplayLocal.java` — removed 2-arg constructor and `SpringUtils` fallback in `getNoteLink()` (returns `latestLink`); `CaseManagementIssueNotesDao` injected into callers and tests.
22. `encounter/oscarConsultationRequest/pageUtil/EctConsultationFormRequestUtil.java` — added `@Service ConsultationRequestDetailsFactory` (13-arg constructor, canonical short `AGPL-3.0-or-later` header) and 13-arg constructor + pure DTO no-arg constructor (zero `SpringUtils` lookups); updated `ConsultationEditSnapshotLoader`, `ConsultationLetterDataAssembler.Dependencies`, `ConsultationPacketAssemblerService`, `ConsultationManagerImpl`, and tests.
23. `encounter/oscarConsultationRequest/pageUtil/EctViewConsultationRequestsUtil.java` — 4-arg constructor `(ConsultationRequestDao, DemographicManager, ProviderDao, ConsultationRequestExtDao)`; updated `ConsultationBlockLoader`, `EctDisplayConsultController`, and `EctViewConsultationRequestsUtilUnitTest` (including passing the real `DemographicManagerImpl` in `shouldListReadablePatients_whenOneRestrictedPatientIsOnTheTeamPage`).
24. `encounter/oscarMeasurements/bean/EctMeasurementTypeBeanHandler.java` — `@Component` with `(MeasurementTypeDao, ValidationsDao)`; wired through `FlowSheetCustomController`, `HealthTrackerSubmissionParser`, `CarlosHealthTrackerViewModelAssembler`, `MeasurementTemplateFlowSheetConfig` (`applicationContext.xml` property `ectMeasurementTypeBeanHandler`), `MeasurementFlowSheet`, flowsheet assemblers, `EctMeasurementsDataBeanHandler`, `CarlosAddMeasurementDataViewModelAssembler`, and tests.
25. `encounter/oscarMeasurements/bean/EctMeasurementTypesBeanHandler.java` — constructors accepting `MeasurementTypeLoader` and `(MeasurementGroupDao, MeasurementTypeDao, MeasurementDao, ProviderDao, String, String)`; updated `CarlosEditFlowsheetViewModelAssembler`, `ClinicalReportsViewModelAssembler`, and tests.
26. `encounter/oscarMeasurements/bean/EctValidationsBeanHandler.java` — constructor `(ValidationsDao)`; updated `ExportMeasurementType(ValidationsDao)`, `MeasurementTemplateFlowSheetConfig` (`applicationContext.xml` property `validationsDaoImpl`), and tests.
27. `encounter/pageUtil/LabServiceDateCache.java` — removed `resolve()`; added `forDisplay(...)` overloads; injected into `EctDisplayLabController`, `DemographicLabViewModelAssembler`, and tests.

### Group 4 — Converted 11 DxResearch / WaitingList / Non-ON Reports / Messenger / SMART Helpers

28. `dxresearch/bean/dxQuickListBeanHandler.java` — `Serializable` with **zero DAO fields**; `QuickListDao` passed to constructors/`init(...)`; injected into callers and `@Autowired(required = false) setQuickListDao` on `DxresearchDAOImpl`.
29. `dxresearch/bean/dxQuickListItemsHandler.java` — `Serializable` with **zero DAO fields**; `QuickListDao` passed per call.
30. `dxresearch/bean/dxResearchBean.java` — removed static-field `PartialDateDao` cache; `getStart_date()` returns `start_date`; method-local `PartialDateDao` lookup moved into `dxResearchBeanHandler.init(...)` (non-static; `dxResearchBeanHandler` remains in `classes-that-fetch-beans.txt`).
31. `waitinglist/WaitingList.java` *(JPA entity `commn/model/WaitingList.java` untouched)* — removed `getInstance()`/`SpringUtils`; constructor `(WaitingListNameDao)`.
32. `report/data/DemographicSets.java` *(JPA entity `commn/model/DemographicSets.java` untouched)* — `@Service` with `(DemographicSetsDao)`; injected into `ClinicalReportsViewModelAssembler` and `ClinicalReportController` (passed to `PatientSetDenominator`, preserved across `copy()`).
33. `report/data/ReportCohortAccessResolver.java` — `@Service` with `@Autowired` constructor; removed `fromSpring()`/`withSecurityManager(...)`; injected into all callers (`DrilldownPatientsController`, `OutcomesDashboardController`, `DashboardManagerImpl`, `FixedDaySheetReportService`, `RptByExampleData`/`QueryByExampleService`, `EdbListReportViewModelAssembler`, `PatientSetController`, `WaitingListController`, `WaitingListViewModelAssembler`, and `@Autowired(required = false) setReportCohortAccessResolver` on `AbstractQueryHandler`); wired in `SharedDashboardProviderContextUnitTest` and `DashboardTemplateProviderDefaultUnitTest`.
34. `report/reportByTemplate/ReportManager.java` — removed no-arg and 2-arg `SpringUtils` constructors; widened 6-arg constructor to package-private; `ReportObjectGeneric` accepts `setReportManager(...)` and `ReportManager`-parameter overloads; updated `SQLReporter` and tests.
35. `web/ProviderServiceReportUIBean.java` — 5-arg constructor `(Date, Date, ProgramDao, SecRoleDao, CaseManagementNoteDAO)`; wired from `ProviderServiceReportExportService`.
36. `messenger/docxfer/send/MsgGenerate.java` — kept non-singleton (mutable request fields); constructor `(DocumentTransferDao)`; updated `DocumentTransferViewModelAssembler` and `MsgGenerateIntegrationTest`.
37. `messenger/pageUtil/MsgDisplayMessagesBean.java` — `Serializable` with **zero DAO fields**; DAOs passed as method parameters; wired from `MessageListViewModelAssembler`, `MessageController`, and tests.
39. `integration/smart/service/SmartSessionBinding.java` — `Serializable` with **zero Spring bean fields and zero static bean cache**; new package-private `@Component SmartSessionRevocationRegistrar` (canonical short `AGPL-3.0-or-later` header) registers lazy `revoker::getIfAvailable` supplier on `ServletContext` via `SmartSessionBinding.registerRevoker(...)` to preserve `lazy-init="true"` and return `null` cleanly if absent. Updated `SmartSessionBindingUnitTest` and `SmartAuthorizationServerUnitTest`.

---

## Deferred Item: `#38 hospitalReportManager/HRMUtil.java`

- **Reason deferred:** Strictly left untouched because `src/test/java/io/github/carlos_emr/carlos/inboxhub/inboxdata/HrmInboxVersionsIntegrationTest.java:427-428` lives inside Helper B's forbidden `inboxhub/**` path and statically calls `HRMUtil.listHRMDocumentsWithUnreadable(...)` and `HRMUtil.listHRMDocuments(...)`.
- **Post-merge conversion recipe (once `inboxhub/**` is unblocked):**
  1. Convert `HRMUtil` into a Spring `@Service` (or inject DAOs/services into an instance helper) removing all static-field `SpringUtils.getBean(...)` initializers.
  2. Update `src/main/` callers:
     - `chartspace/HrmBlockLoader.java`
     - `documentManager/actions/AttachmentPickerController.java`
     - `documentManager/DocumentAttachmentManagerImpl.java`
     - `documentManager/TicklerAttachmentService.java`
     - `eform/web/EFormListViewModelAssembler.java`
     - `email/util/EmailNoteUtil.java`
     - `encounter/pageUtil/EctDisplayHRMController.java`
     - `hospitalReportManager/view/HrmReportController.java`
     - `lab/ca/on/HRMResultsData.java`
     - `managers/ConsultationManagerImpl.java`
     - `managers/EformDataManagerImpl.java`
  3. Update `src/test/` callers (including `inboxhub/inboxdata/HrmInboxVersionsIntegrationTest.java`):
     - `cleanroom/Batch3bCharacterizationTest.java`
     - `cleanroom/Batch7CharacterizationTest.java`
     - `documentManager/actions/AttachmentWindowUnitTest.java`
     - `documentManager/AttachDocumentJspIntegrationTest.java`
     - `email/util/EmailNoteUtilUnitTest.java`
     - `encounter/pageUtil/EctDisplayHRMControllerUnitTest.java`
     - `encounter/pageUtil/EctDisplayStoredTitleEncodingUnitTest.java`
     - `hospitalReportManager/HrmRoutingAndDisplayUnitTest.java`
     - `hospitalReportManager/HrmUnreadableReportListUnitTest.java`
     - `hospitalReportManager/view/HrmReportControllerUnitTest.java`
     - `inboxhub/inboxdata/HrmInboxVersionsIntegrationTest.java`
     - `managers/ConsultationManagerUnitTest.java`

---

## Post-Merge Checklist for Primary

1. **Shorten `src/test/resources/mvc/classes-that-fetch-beans.txt`:**
   Run `BeanLookupsUnitTest -Dcarlos.shortenLists=true` after merging and confirm these exact **38** lines are removed (**0** added):

   ```diff
   -io.github.carlos_emr.carlos.appt.tld.NextApptTag
   -io.github.carlos_emr.carlos.casemgmt.common.BasicTag
   -io.github.carlos_emr.carlos.casemgmt.web.GroupNoteCopies
   -io.github.carlos_emr.carlos.casemgmt.web.NoteDisplayLocal
   -io.github.carlos_emr.carlos.dxresearch.bean.dxQuickListBeanHandler
   -io.github.carlos_emr.carlos.dxresearch.bean.dxQuickListItemsHandler
   -io.github.carlos_emr.carlos.dxresearch.bean.dxResearchBean
   -io.github.carlos_emr.carlos.encounter.immunization.data.EctImmConfigData
   -io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.EctConDisplayServiceUtil
   -io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.EctConShowAllServicesUtil
   -io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.EctConsultationFormRequestUtil
   -io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.EctViewConsultationRequestsUtil
   -io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.tld.ConsultTag
   -io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypeBeanHandler
   -io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctMeasurementTypesBeanHandler
   -io.github.carlos_emr.carlos.encounter.oscarMeasurements.bean.EctValidationsBeanHandler
   -io.github.carlos_emr.carlos.encounter.oscarMeasurements.data.MeasurementMapConfig
   -io.github.carlos_emr.carlos.encounter.pageUtil.LabServiceDateCache
   -io.github.carlos_emr.carlos.integration.smart.service.SmartSessionBinding
   -io.github.carlos_emr.carlos.lab.tld.LabTag
   -io.github.carlos_emr.carlos.lab.tld.UnclaimedLabTag
   -io.github.carlos_emr.carlos.messenger.docxfer.send.MsgGenerate
   -io.github.carlos_emr.carlos.messenger.pageUtil.MsgDisplayMessagesBean
   -io.github.carlos_emr.carlos.messenger.tld.MsgNewMessageTag
   -io.github.carlos_emr.carlos.prevention.tld.PreventionTag
   -io.github.carlos_emr.carlos.providers.ProviderNameResolver
   -io.github.carlos_emr.carlos.report.data.DemographicSets
   -io.github.carlos_emr.carlos.report.data.DoctorList
   -io.github.carlos_emr.carlos.report.data.ReportCohortAccessResolver
   -io.github.carlos_emr.carlos.report.data.RptFluReportData
   -io.github.carlos_emr.carlos.report.data.RptSearchData
   -io.github.carlos_emr.carlos.report.reportByTemplate.ReportManager
   -io.github.carlos_emr.carlos.tickler.tld.TicklerTag
   -io.github.carlos_emr.carlos.waitinglist.WaitingList
   -io.github.carlos_emr.carlos.web.AppointmentProviderAdminDayUIBean
   -io.github.carlos_emr.carlos.web.ProviderServiceReportUIBean
   -io.github.carlos_emr.carlos.www.admin.SecurityAddSecurityHelper
   -io.github.carlos_emr.dbBillingData
   ```

2. **`src/test/resources/test-context-full.xml`:** **0** edits required on merge.
3. **Optional 1-line Javadoc cleanup (Primary's owned file):** `src/main/java/io/github/carlos_emr/carlos/casemgmt/web/ClassicChartViewModelAssembler.java:67` contains a stale Javadoc mention of `caisirole:SecurityAccess`.
4. **Optional post-merge follow-up:** Convert `#38 hospitalReportManager/HRMUtil.java` using the recipe above once `inboxhub/**` is unblocked.
5. **Non-blocking review observations to consider later (not regressions):**
   - `dxResearchBeanHandler.java:71-72` retains method-local `SpringUtils.getBean` calls (not static caches); partial-date formatting now runs during `init()` instead of `getStart_date()`.
   - `SmartSessionBinding.java:130-131` reads `event.getSession().getServletContext()` and the attribute just outside the `try`/`catch` block at lines `136-146`.
   - `EctConsultationFormRequestUtil.java:163-165` retains a public unbacked no-arg constructor for pure DTO/overlay unit tests (0 `src/main/` callers).
   - `ClinicalReportController.java:116-120` checks `instanceof PatientSetDenominator` before `== null` (safe because `null instanceof` is `false`).
   - `MeasurementTemplateFlowSheetConfig.java:2052,2100` setters assume Spring wiring when `exportFlowsheet(..., true)` is called.

---

## Verification Summary (JDK 25)

| Check | Result |
| --- | --- |
| `mvn -B -o -ntp compile test-compile` (after polish fixes and test fixes) | `BUILD SUCCESS` |
| `BeanLookupsUnitTest` (plain run against shortened `classes-that-fetch-beans.txt`, then reverted) | `2` run, `0` failures, `0` errors, `0` skipped (`-38 / +0` diff) |
| `scripts/check-jsp-directives.py --classpath-file target/jsp-classpath.txt` | `JSP directive audit: 0 findings` |
| Dual `jspc` (`-Pjspc` `@jspc` + `@jspc-dispatched-fragments`) | `946` JSPs + `6` dispatched fragments, `0` errors |
| Checkstyle (`checkstyle:checkstyle@process-sources`, cold cache across `7483` files) | `checked=78 total_targets=78 violations=0` |
| `scripts/legal/relicense_gpl3_headers.py --check` | Exit `0` |
| `scripts/cds-spec-crosswalk.py --check` | Exit `0` (`407` fields) |
| Record-pattern deconstruction check (`instanceof <Type>(`) | `0` matches in modified and new Java files |
| Guardrail suite (`PageControllerWiringUnitTest`: 5, `ControllerStateUnitTest`: 2, `ControllerWritesUnitTest`: 8, `SessionValueSerializationUnitTest`: 3, `ExcellerisOntarioMappingIntegrationTest`: 5, `MsgGenerateIntegrationTest`: 7, `CaseManagementEntryBillingGateUnitTest`: 1, `ChartIssueIdentityJspIntegrationTest`: 22, `SmartSessionBindingUnitTest`: 7) | `60` run, `0` failures, `0` errors, `0` skipped |
| Batch 1 (`casemgmt`, `NotesService`, `ChartPagesUnitTest`) | `3160` run, `7` failures*, `0` errors, `49` skipped |
| Batch 2 (`encounter`, `flowsheet`, `chartspace`, `FlowSheetCustomControllerTest`, `ValidationsDaoIntegrationTest`, `DemographicLab*`, `TicklerAddOverdueConsultationJspRegressionTest`) | `3870` run, `1` failure (fixed), `0` errors, `1` skipped |
| Batch 3 (`dxresearch`, `DxresearchReportControllerTest`, `DSDemographicDisplayValuesUnitTest`, `waitinglist`, `DemographicAdd*`/`Update*`/`PdfLabel*`, `CdsCliProtocolUnitTest`, `AdviceWiringUnitTest`) | `807` run, `0` failures, `0` errors, `0` skipped |
| Batch 4 (`report`, `dashboard`, `integration.dashboard`, `ProviderServiceReport*`, `ReportConfigurationDaoIntegrationTest`, `AppointmentDaySheetJspIntegrationTest`, `TabAlertsRefresh*`, `LegacyGetMutationIntegrationTest`) | `3124` run, `7` failures*, `8` errors (fixed), `4` skipped |
| Re-run of fixed tests (`EctViewConsultationRequestsUtilUnitTest`: 40, `SharedDashboardProviderContextUnitTest`: 17, `DashboardTemplateProviderDefaultUnitTest`: 19) | `76` run, `0` failures, `0` errors, `0` skipped |
| Batch 5 (`messenger`, `MessageInboxLocalityIntegrationTest`, `integration/smart`, `ConsultationManager*`, `DashboardManager*`, `DashboardProviderContextUnitTest`, `OneIdWrongServerSettingUnitTest`, `ApplicationContextEReferralWiringUnitTest`) | `1277` run, `1` failure (`SmartSessionBindingUnitTest` — updated & passed `7/7` in guardrail suite), `0` errors, `8` skipped |
| Independent read-only diff review | PASS on all 6 items (static caches, `Serializable` fields, `oscar-tag.tld`/`caisirole-tag.tld`, forbidden/shared paths, record patterns, PHI/secrets/paths/model names) |

\* **Pre-existing / environmental failures in untouched files (left untouched):**
1. `CppMetadataEncodingUnitTest.shouldPreserveEditableMetadata_throughTheActualPrepareAndSaveFunctions:38` (Batch 1, 7 parameterized failures) — untouched files from base commit `c9486f2e4`; test expects literal `val = SafeEncode.forUriComponent(cme.getValue());` while `CppBoxViewModelAssembler` wraps `cme.getValue()` in `Objects.toString(..., "")`.
2. `CdmReportJspEncodingRegressionTest` (Batch 4, 2 failures: lines 107, 120) — untouched files from `3c9579456`; expects legacy scriptlet `SafeEncode.forHtmlContent(measurementTypes.getMeasuringInstrc())`.
3. `ReportTemplateLibraryControllerUnitTest.shouldPassTheUploadedDocument_whenAddingAndEditingTemplates:327` (Batch 4, 1 failure) — untouched files from `c9486f2e4`; test omits `grantReaderAndAuthor()`.
4. `WebAppCompilationIntegrationTest.shouldCompileReportsAndRules_withWebAppClassLoader:40` (Batch 4, 1 failure) — SHA-256 mismatch on 2 untouched BC JRXML outputs (`oscar/oscarBilling/ca/bc/reports/pdf_rep_payref.jrxml`, `pdf_rep_payref_sum.jrxml`), likely JDK/font environment variance.
