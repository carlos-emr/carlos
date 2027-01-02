# Branch `chart`: chart notes, case management, encounter, measurements, flowsheets, consultations, ChartSpace

Read the plan of the module (`chart.md` among the plans) and its table `chart-operations.tsv` with this file. Package names are short here: `pageUtil` = `encounter.oscarMeasurements.pageUtil`, `config` = `encounter.oscarConsultationRequest.config.pageUtil`.

## State
The work is in two patches for the state of the final push. Apply the first, then the second (`git apply --index`); both were checked in this order. With both, main and tests compile without an error. The institutions and departments are a draft only.

In the pushed state already: the issue search saves the issue that was ticked, `/ArchiveView` is gone, the firewall repair for the reason of a visit.

**`chart-1-readings.patch`: written to the end, tests not all green.**
- `InvalidPatientException` (400) thrown by `EncounterPatientContext`.
- `MeasurementHistoryController` (`SetupDisplayHistory`, `SetupHistoryIndex`, `DeleteData`), `MeasurementEntryController` (`SetupMeasurements`, `/encounter/Measurements`), `FollowupMeasurementController` (`/oscarMeasurement/AddShortMeasurement`), `MeasurementMapController`
  (`RemoveMeasurementMap`, `AddMeasurementMap`, `NewMeasurementMap`, `RemapMeasurementMap`). Gone: `/encounter/Measurements2`, `/encounter/oscarMeasurements/DeleteData2`. `page-routes.tsv`, `page-data.tsv` and the count of raw JSP output are written for this patch.
- Tests before the last merge: 33 classes, 964 passed, 34 failed in two classes, whose causes are repaired.
- Tests on the state of the final push: the run of 35 classes was cut off by its time limit, so there is no total and some classes at the end have not run. Four failures were reported until then:
  - `ProcessMeasurementsSubmissionJspIntegrationTest`, both methods (`shouldStayOpenAndSayWhy_whenNothingWasEntered`, `shouldCloseItself_whenNothingWasRefused`): the render server answers 404 for the POST to `/encounter/Measurements`. **Open, cause not known.** They passed before the merge; the page and the row of the address are there.
  - `MutatorActionGetRejectionContractUnitTest`, the two methods for the routes of the filter: `pageControllersByRoute()` could not take an address with one handler for GET and one for POST. Repaired in this patch, compiled, **not run since**.
- The full list of pre-push checks has not run. Checkstyle was clean before the merge.

**`chart-2-graphs-flowsheets-directory.patch`: not finished. It compiles; no Java test of it has ever run**, neither before nor after the merge, and Checkstyle has not run on it:
| Part | What | New tests |
|---|---|---|
| Graphs | `MeasurementGraphController` with `MeasurementChartLoader`, `ResultNumber`: `/encounter/GraphMeasurements`, `GraphMeasurementsMedications`, `GraphMeasurementsLabResults` | `MeasurementGraphControllerUnitTest`, `MeasurementChartLoaderUnitTest`, `ResultNumberUnitTest` |
| Measurement window | `MeasurementDataController`: `/encounter/MeasurementDataByType`, `MeasurementDataSave` | `MeasurementDataControllerUnitTest`; the Node test of the window passed before the merge |
| Flowsheet editor | `FlowsheetController`, `FlowsheetItemController`, `FlowsheetRuleController`, `FlowsheetDefinitionService`: 22 addresses `/admin/Flowsheet…` | `FlowsheetControllerUnitTest`, `FlowsheetItemControllerUnitTest`, `FlowsheetRuleControllerUnitTest` |
| Lookup lists | `ConsultationLookupController`: `/encounter/ConsultationLookupServices`, `…Specialists`, `…AllSpecialists` | `ConsultationLookupControllerUnitTest` |
| Specialists | `ConsultationSpecialistController`: `/encounter/EditSpecialists` (GET), `AddSpecialist`, `UpdateSpecialist`, `DeleteSpecialists` | `ConsultationSpecialistControllerUnitTest`, `AddSpecialistJspIntegrationTest`; the Node test of the forms passed before the merge |

Behaviour that is different on purpose (for the release notes and for a comparison with the old version):
- Everywhere: another HTTP method answers 405; a missing or unreadable number 400 and an unknown entry 404, where the error page (500), an empty page or "success" came before.
- Readings: `DeleteData` answers as `DeleteData2` did (redirect to the history, or the closing page); a blank `historyPage` is the first page; `/encounter/Measurements` shows the page that closes itself; `AddShortMeasurement` without type, value or patients 400; `method=addMeasurements` is gone.
- Mappings: `outcome` is not read from the address; replacing a mapping without one of its four fields answers 400 (it removed the mapping and reported success); a GET with the fields of a write only shows the page.
- Graphs: `method=inclRef|rxincl|lab|labRef` answers 400. Window of measurements: the requests without `action`, `getLatestValues`, `saveValues` and `getDataByType` are gone; the refusal of a date has only `errors`; an empty appointment writes no error into the log.
- Flowsheets: failures answer 400 or 404 instead of JSON; `getTemplateNames` is gone; `list` needs `scope`; fields that no page reads are gone; `dxCodeTriggers` is the array `triggers`; `measurementType`/`preventionType` are `type`; `graphable` says no as well. Repaired: removing an item that is there twice left an empty entry;
  removing a target skipped the next one; Remove and Edit of a prevention did nothing; recommendations without a condition, a missing validation and a patient who is gone each broke a list. Removing what is already gone answers success.
- Specialists: one unreadable number in a deletion stops all of it (it was skipped); a refused "add" keeps institution and department.

## Not finished
- **All five parts of the second patch:** run their tests; write `page-routes.tsv`, `page-data.tsv` and the raw-output counts again (run `PageRouteTableUnitTest PageDataUnitTest JspOutputEncodingPolicyUnitTest` with `-Dcarlos.updateRouteSnapshot=true -Dcarlos.jspRawOutput.writeBaseline=true`); write the rows of `moved-operations.tsv` from the table;
  run the list of tests in "Next steps" 1.
- Graphs: look at two comments that say "ChartMeds" (`eform/util/BrowserChartRenderer.java:33`, `BrowserChartRendererUnitTest.java:131`) and `docs/architecture/legacy-query-helper-migration.md:22` (the queries are in the loader now).
- Measurement window: `MeasurementDataControllerUnitTest` expects English texts ("The date of WT is invalid"); if the fixture gives keys, call the handler with `PageRequests.messages()`. Only tests still call `MeasurementDao.getMeasurements(Integer, String[])`, `getDatesForMeasurements`, `getMeasurementsPriorToDate`, `findMeasurementByTypeAndDate`: remove or list them.
- Flowsheets: the test `shouldEnableMissingExternalTemplate_whenTheAdminEnablesIt` (last in `FlowsheetControllerTest`, which the second patch deletes) needs a place in a test of `MeasurementTemplateFlowSheetConfig`. Three assumptions of the code are unproven: XmlBeans takes an immutable map in `setSaveImplicitNamespaces` (else a `HashMap`),
  `PreventionDisplayConfig.getInstance()` loads in a unit test, a missing `int flowsheetId` in a record form is a 400. `FlowSheetEditorJspRegressionTest` has to stay green (it looks for texts of the editor's script).
- Lookup lists: comments that name `getServices` and `getAllSpecialists` (`scripts/consultation-launch-referral.test.js:35`, `scripts/clinical-freetext-playwright-checks.js:404`), row 244 of `docs/spring-mvc-migration.md`.
- Specialists: `ConsultationSpecialistControllerUnitTest` assumes that `actionErrors` holds English texts and is null without an error. `docs/testing/release-2026.08-node-cases.json` (from line 2976) lists the Node tests by name and line: `consult-config-native-callers.test.js` got `UpdateSpecialist` and `DeleteSpecialists`, so its entries have to be made again,
  or the CI job compares unequal. `docs/testing/release-2026.08-verification.json:25328,27875` still names `EctConAddSpecialistController` and its old test.
- **Institutions and departments: draft only** (`drafts/chart/institutions`: controller, form, persister, two test classes; all compiled). Missing: `git rm` of `EctConShowAllInstitutions`, `EctConDisplayInstitution`, `EctConAddInstitution`, `EctConEditInstitutions`, `EctConAddDepartment`, `EctConEditDepartments` (controllers, forms, tests, coverage floors);
  the pages, as `AddSpecialist.jsp` shows (`AddInstitution.jsp`, `AddDepartment.jsp`: `operation` by `empty id`, address by `empty id`, values from `institution.…`, no `whichType` and `transType`; `EditInstitutions.jsp`, `EditDepartments.jsp`: form to `Delete…`, button without name; `DisplayInstitution.jsp`: `id` is an `Integer`, so `${id}` in the hidden field);
  `HttpMethodGuardFilter` with its test, `MutatorActionGetRejectionContractUnitTest`, `EctConConfigurationGuardsUnitTest`, `EctConConfigurationWritesControllerUnitTest` (the four classes of the services stay in them), `PhoneWriterInventoryUnitTest:71`, `FixedButtonValuesJspIntegrationTest`, rules 1102, 1103, 1099, and the scripts
  `consult-config-native-callers.test.js`, `consultation-directory-crud-…`, `get-reject-consult-directory-…` with its outdated note in `playwright-suite.json`. The pages call the boxes of departments `specialists`; the field name stays.

## Next steps
1. For every part: `PageRouteTableUnitTest PageDataUnitTest PageControllerWiringUnitTest PageControllerConstructionUnitTest MovedOperationsUnitTest ReturnedOutcomesUnitTest ControllerStateUnitTest DeclaredRightsUnitTest PageRoutesUnitTest MutatorActionGetRejectionContractUnitTest HttpMethodGuardFilterUnitTest JspOutputEncodingPolicyUnitTest
   JspMessageListEncodingPolicyUnitTest PhoneWriterInventoryUnitTest ClinicalProseWafExclusionRegressionTest`, the new tests, the Node tests of the changed scripts (`node <file>`), `python3 scripts/waf/check-clinical-policy.py`.
2. Repair the two JSP tests of the first patch, commit it; then the five parts of the second patch, a commit for each part once its tests are green.
3. Institutions and departments from the draft.
4. **`/CaseManagementEntryDiscardDraft`, POST only, as a small commit of its own; then everything that stores a note in ONE commit** with its firewall rules (plan, decision 2 and section 8).
5. `EctConsultationFormRequest` (eight addresses), `ConsultationFaxSubmit` (in `jsp/fax/CoverPage.jsp` only the two `CONSULTATION` lines `sendAddress` and `cancelAddress`, and the two rows of `shouldSendAndCancel_atTheAddressesOfTheKind` in `FaxCoverPageJspIntegrationTest`; its buttons still post `name="method"` with `queue`/`cancel`, so do not refuse that
   field before the fax controller is divided), `ConsultationClinicalData`, `OceanEReferralAttachment`, `EConsult`.
6. ChartSpace (`ChartSpaceBlock`, `ChartSpaceLayout`, `ChartSpaceWidgetOptions`, `ViewChartSpace`), `DSGuideline` (keeps `method=list|detail` for REST answers).
7. `ClientImage`, `ExtPrintRegistry`, `EctInsertTemplate`, `EctIncomingEncounter`, `EctSaveEncounter`.
8. `MeasurementGroupController`, `ImmunizationScheduleController`, `ImmunizationSetController` (plan, decision 12).
9. `CaseManagementView`, then `CaseManagementEntry` (reads first, saves in the one commit of step 4 if that has not been done), the division into the classes of plan section 2 last, one commit for each group.
Traps: `@ModelAttribute` records take the field names of the page; a list of numbers that is not sent is `null`, and an empty value is a `null` in the list. A save that replaces a stored list has to refuse a missing field with 400, and its page has to send one empty value as well (`docs/web-pages.md`, "A handler names its fields");
this is to do for `/encounter/UpdateInstitutionDepartment` and `/encounter/UpdateServiceSpecialists`. `ListUtils.emptyIfNull` is only for ticked rows that are added, hidden or deleted: without a tick there is nothing to do. `PhoneColumnForm.refuse` sets 400 and the page still has to be returned by the handler (`common/phoneFormError`); pages of the consultation directory are also shown without a model by `ViewClinicalController`;
`AbstractDaoImpl` has two methods `find`, stub the one that is called; `RecordUxService:230` and `DecisionSupportSummary:87` keep their old text.

## Found, not changed
- `AddMeasurementData.jsp` reads the request attribute `EctMeasurementsForm`, which nothing sets.
- `report/GenerateLetters.jsp`: `completedProcedure()`, the only caller of `/oscarMeasurement/AddShortMeasurement`, is called by nothing (#7034 item 437).
- `library/chartjs/carlos-chart-draw.js` still understands `highLow`, `rangeAxisPaint` and ranges that do not widen the axis; nothing produces them any more. `MedicationTimeline.load(int, String[])` is called by tests only.
- Consultation directory: a reload of the page after "add" sends the form again and can add a second specialist, institution or department (the add form of a service has a submission guard, these three have none).
- `EctConAddInstitutionController:133` empties the stored country on every update, because the page has no field for it (the draft keeps it). `EditDepartments.jsp`: the delete button carries the label of the specialists. Deleting a department writes no log line (`EctConEditDepartmentsController`), deleting an institution or a specialist does.
- The classic editor draws the box of a stored tick empty. `/casemgmt/ViewIssueSearch` by GET without an open chart answers 500.
- `FlowsheetEditor.jsp`: the sorting arrows only show a message, and the guideline is "todo" (P3-153 of #7521, waits for #7034 item 399).
