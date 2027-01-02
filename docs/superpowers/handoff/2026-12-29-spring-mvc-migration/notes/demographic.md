# Notes: patients, exports, programs, reports, diagnosis registry, dashboards

The operations are in `demographic-operations.tsv`, what is left is in the plan `demographic.md`. Controllers that are finished or begun here: `DashboardController`, `DashboardManagerController`,
`DrilldownPatientsController`, `DxResearchController`, `DxQuickListController`, `DxAssociationsController`, `ContactSearchController`, `DemographicSearchController`, `DxCodeSearchJsonController`.

## State

**In the base already, tested:** the diagnosis code searches (`/dxCodeSearchICD9JSON`, `…ICD10JSON`, `…MSPJSON`, `/dxCodeValidateJSON`), `/oscarResearch/oscarDxResearch/dxResearchAddFromQuickCodeList`, `dxResearchUpdate` at one
address, `/demographic/DemographicSearchChoosePatient`.

**In the patch `demographic.patch`** (one patch on the pushed state, 133 files; ten portions that build on each other, listed in the order in which they were made):

| Portion | What it does |
|---|---|
| Associations of the registry | `DxAssociationsController`: `show` (old address, GET), `list`, `export` (GET), `upload`, `rebuildRegistryEntries`, `clear` (POST, right `u`); adding one association goes, no page sent it |
| Form without its empty fields | `DxResearchForm.codes()` and the quick code list: a field that is not sent counts as empty (was 500); a ticked diagnosis without a code is 400; `CodedDiagnosis` reads "icd9,250" |
| Upload keeps the list | `DxAssociationImportService` (one transaction): the stored list goes only when the file brings associations; without a file or without "Replace"/"Append" the page says why nothing was stored (texts in five languages) |
| Rules of the registry | `DxRegistryService` (`add`, `change`: entry, precision of the start date and audit row in one transaction); `DxSetupResearchController` is gone, `DxResearchController.show` serves both `setupDxResearch` addresses; numbers in the forms are `Integer` |
| Export without a code table | `DemographicExportController.describeDiagnosis`: a code table that is not installed (SnomedCore is licensed and often missing) does not end the export any more |
| Forms of a patient | `DemographicFormInput` (middle names, three-box date); no controller calls another one |
| Dashboards | three controllers for six; rules 1099 and 1106 name `AssignTicklerSave` |
| Quick lists | `DxQuickListController`: `dxResearchAddQuickListItems`, `dxResearchRemoveQuickListItems`; two submit buttons instead of a hidden field and a script |
| Code taken literally | the typed code of a quick list is looked up exactly; `findByCodingSystem` (a `LIKE`) is gone from the code system DAOs |
| Contact searches | `ContactSearchController` for the three windows; `ContactDirectoryService.searchContacts(name)`, `.searchProContacts(name)` |

It is best committed as one refactoring commit and separate commits for the repairs (second, third, fifth and ninth portion, and the search in other languages of the last one) where that is still possible.

**Checked on the pushed state with the patch:** all sources and tests compile (0 errors). **No Java test has run on this merged state.** Script tests `dashboard-selected-actions`, `dashboard-provider-context`, `dashboard-tickler-pickers`,
`modsec-tomcat11-2026-08-regressions`, `main-menu-csp`, `waf-exclusion-routes`: 104 passed. Checkstyle, the encoder lint and the integrity values of the scripts are clean. The firewall with the real engine: 21 changed operations,
no difference. The lists of addresses and form values were put together by a small program from the pushed lists and the rows of this patch, not written by their tests on the merged state.

**Java tests before the merge** (17 classes, one run): 273 passed, 5 failed.
- Passed completely: `DxRegistryServiceUnitTest`, `DxResearchControllerTest`, `DxResearchPatientUnitTest`, `DxAssociationsControllerUnitTest`, `DxAssociationsUploadJspIntegrationTest`, `DxQuickListControllerUnitTest`,
  `DemographicFormInputUnitTest`, `DemographicUpdateControllerTest`, `DemographicAddRecordControllerTest`, `DrilldownPatientsControllerUnitTest`, `DashboardManagerControllerUnitTest`,
  `DemographicExportControllerEpisodeCodeUnitTest`, `ContactSearchJspIntegrationTest`.
- `PageRouteTableUnitTest`, `PageDataUnitTest` (one each): expected, they wrote their lists in this run.
- `MovedOperationsUnitTest` (two): it reads the list of addresses, most likely still the old one that was being rewritten in the same run. Not confirmed: it did not run again.
- `DxResearchJspIntegrationTest.shouldNameTheCodeOnThePatientsPage_whenItDoesNotExist`: the test did not give the page the bean `DemographicCustDao`. It does now; not run again.

**Never done:** none of the tests under "Not finished", point 1, ran at all; no page of the patch was opened in a real browser; no browser check ran; the full test suite did not run over the patch.

## Not finished

1. **Java tests on the merged state.** First the 17 classes above, then those that never ran: `DxRegistryStartDateIntegrationTest`, `ClinicalRoutesTest`, `DxResearchEditQuickListJspIntegrationTest`,
   `DxResearchSiblingAuthorizationUnitTest`, `DxresearchReportControllerTest`, `AbstractCodeSystemDaoIntegrationTest`, `Icd9DaoIntegrationTest`, `DemographicExportControllerCodeSystemAllowlistTest`,
   `DemographicExportControllerPatientOutcomeUnitTest`, `DemographicUpdateControllerStaleFormUnitTest`, `DemographicAddRecordControllerSubmissionUnitTest`, `DashboardManagerJspIntegrationTest`,
   `DashboardManagerMetricSetUnitTest`, `DashboardTemplateProviderDefaultUnitTest`, `DashboardProviderContextUnitTest`, `SharedDashboardProviderContextUnitTest`, `DashboardQuerySecurityUnitTest`,
   `IndicatorTemplateHandlerUnitTest`, `ExportResultsControllerUnitTest`, `HealthCareTeamPagesJspIntegrationTest`, `ClinicalProseWafExclusionRegressionTest`, `SecurityTagRedirectGatePolicyUnitTest`,
   `SonarPathTraversalExclusionPolicyUnitTest`, and the tests that compare lists (wiring, construction, returned outcomes, controller state, declared rights, page routes, refused GET, method filter, JSP output, users of
   controllers).
2. **Browser checks** that belong to the changed pages: `dx-registry-*`, `dashboard-*`, `shared-outcomes-launch`, `contact-external-professional`, `popup-opener-master-record`, `demographic-gates`; and the script test
   `health-care-team-editor.test.js`, which needs a browser and lost one assertion.
3. **Seen failing first**: the tests of the export repair were written together with it; run `DemographicExportControllerEpisodeCodeUnitTest` once against the old controller.
4. **Register of the changed answers**: nothing of this module is entered yet. To enter:
   - *Upload of associations*: without a choice it counted as "Replace" and emptied the list; "Replace" with a file without a usable line emptied it as well; a failure part way left half a list. Now nothing is stored, with a reason.
   - *Registry*: missing `xml_research` fields 500, now accepted, a code that is missing 400; an unreadable patient or provider number at `setupDxResearch` 400 (was an error page with 200); an unknown quick list 404; the
     heading with the list name after a failed add is gone; redirects no longer carry an empty `quickList=` or `providerNo=`.
   - *Quick lists*: `%` as a code found any code and was stored; Enter in a code field adds; an empty name is 400.
   - *Export of a patient*: 500 where the code table of a stored diagnosis is missing; now the episode's own description, or the code alone for a registry entry. The own description also stands where the coding system is unknown
     (was: none), because the schema requires `StandardCodeDescription`.
   - *Dashboards*: unreadable indicator number or list of patients 400 (was left out, or an empty 200); changes answer 204; the shared drill-down without `_dashboardManager` write 403 (was 500); the ordinary drill-down without
     `_dxresearch` write 403 (was the page `securityError.jsp` with 200); a dashboard that does not exist 404.
   - *Contact searches*: `contactSearch.jsp` searched only for a button called "Search", so in es, fr, pl and pt_BR a person was never found; the paging buttons are gone, the list was never cut; "no results" stands only after a
     search.
   The comparison with the recordings needs a line for each of these where a recording exists.

## Next steps

1. The four points above.
2. **Dashboards, repairs** (plan, section 7, first point): tests first. They are a commit of their own after the split.
3. **Patient sets, relationships, merging, script of the clinic** (plan, section 3): small classes, all rows accepted. The search for a patient set (`demographicSetEdit.jsp`) has two buttons whose translated labels were
   compared; `formaction` ends that. `DemographicSets.setDemographicIneligible` and `.setDemographicDelete` store row by row; one method each with the whole list, in one transaction, belongs into a service.
   `findSetNamesByDemographicNo` asks for `archive = '1'`, that is for the sets a patient was REMOVED from, while the cohort page shows them as his current sets (found below).
4. **CDS**: raise both contract numbers in the same commit as the addresses.
5. The rest of the table of controllers in the plan, portions of about five classes, one test run per portion.
6. Join the one-page classes ("joins" in the plan), one commit per feature. Pages of `demographic.pageUtil` that are not named in the plan (labels, history, health card, care team, First Nations, notes, usage report) belong to
   the general joining of one-page classes, not to this module.

Traps:
- `@RequestParam List<String>` is `null` when nothing is sent, and `defaultValue` does not help there: `required = false` and a null check.
- A handler that returns nothing (`void`) needs the response as an argument; a handler that shows nothing sets 204.
- A page test of a plain controller names its page with `.jsp("/WEB-INF/jsp/….jsp")`; an indicator template in a test needs `<metricLabel>` before `<definition>`.
- A method that returns `AbstractCodeSystemModel<?>` is mocked with `doReturn(…).when(dao).method(…)`.
- A missing table arrives as Hibernate's `SQLGrammarException`, not wrapped.
- When an address or a class goes, search all test packages, not only those of the module: `security`, `app`, `billing` and `appointment` tests name them.

## Found, not changed

- `commn/dao/DemographicSetsDaoImpl.java`, `findSetNamesByDemographicNo`: selected `archive = '1'` (removed members) where the page and the caller want the current ones: repaired (demographic-7).
- `managers/CodingSystemManager` (`getCodeDescription`): a missing SNOMED table ends in 500 for `/dxCodeValidateJSON`, `DxresearchReportController:478` and the prescription pages `rxRecordDetails.jspf`, `SideLinksEditFavorites2.jsp`,
  `ListDrugs.jsp`, `SelectReason.jsp`, `RxWriteScriptController:2210`, `RxStashSaveService:727`.
- `dxResearch.jsp`: `${providerNo}` stands without quotation marks in the call of `update_date(…)`; no visible effect.
- `quickListUser` rows ("last used") are written each time a quick list is opened and read by nothing.
- `ContactDaoImpl.search`, `ProfessionalContactDaoImpl.search`: a search text of only "," ends in 500 (`split` gives an empty array).
- `dashboard/handler/ExcludeDemographicHandler`, `getDrilldownIdentifier`: runs the whole query of the indicator only to learn its name.
- `dashboard`: an unknown `dashboardProviderNo` lets a change be stored and then answers 500 when the report is sent.
- `demographicsearch2apptresults.jsp`: the search form writes `limit1`, `limit2`, `orderby` twice. `demographicsearch2reportresults.jsp:265` still leaves out `dboperation` and `displaymode`, which nobody sends.
- `docs/JSP-REFACTORING-GUIDE.md` (:714, :974-983, :1257, :1272) still shows `displaymode` as an example.
- `integration/dashboard/OutcomesDashboardController:256` and `OutcomesDashboardUtils:244` read the name of a metric in the same way as `IndicatorTemplateHandler`; one of them is enough.
