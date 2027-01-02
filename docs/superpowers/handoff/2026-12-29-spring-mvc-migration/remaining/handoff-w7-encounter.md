# Handoff: W7 Encounter Migration (`claude/fervent-wozniak-c3t9dk-w7-encounter`)

- **Base commit:** `c592998cfd4f553d80ff43d4853d66a7d8634b71` (`origin/claude/fervent-wozniak-c3t9dk`)
- **Worker branch:** `claude/fervent-wozniak-c3t9dk-w7-encounter`
- **Pages completed:** **92 / 92** `encounter/*` pages (75 `.jsp`, 11 `.jspf`, 6 static `.html`/`.htm`); **0 held**
- **Scope:** Strictly `encounter/*` (plus `DSGuidelineController`, `FlowsheetCreateController`, `FlowSheetCustomController`, encounter tests, and encounter-affected script checks). No edits to `CONTINUE.md`, `applicationContext.xml`, `test-context-full.xml`, `ControllerWritesUnitTest.java`, `pom.xml`, `carlosPage.js`, `casemgmt/*`, `form/*`, `rx/*`, `fax/CoverPage.jsp`, `scripts/lint/encode-js-event-attr-allowlist.txt`, protected paths, or CDS-reviewed files (`MeasurementInfo.java`, `ChartMedications.java`, `EctDisplayRxController.java`).

## Pre-revert snapshot deltas (verified green before reverting)

All 8 shared snapshot/allowlist files were reverted to `HEAD` (`c592998cf`) before committing so the integrator can regenerate them once after merging:

- `src/test/resources/policy/unfinished-pages.tsv`: `430 -> 338` (`-92` removed, `0` added, `0` `encounter/*` remaining)
- `src/test/resources/policy/jsp-raw-scriptlet-baseline.txt`: `293 -> 240` (`-53` removed, `0` added, `0` `encounter/*` remaining)
- `src/test/resources/mvc/page-routes.tsv`: `1869 -> 1869` (zero routes added or removed; 21 lines adjusted for moved rights and explicit controller redirects listed below)
- `src/test/resources/mvc/page-data.tsv`: `417 -> 419` (`MeasurementMapController` added `searchstring:String`; added `MeasurementSettingsController` and `EncounterWindowController`)
- `src/test/resources/mvc/classes-that-fetch-beans.txt`: `148 -> 148` (unchanged)
- `src/test/resources/mvc/moved-operations.tsv`: `779 -> 779` (unchanged)
- `src/test/resources/mvc/unfinished-writes.txt`: `6 -> 6` (unchanged)
- `scripts/lint/encode-js-event-attr-allowlist.txt`: untouched (line 8 is ready to delete on merge; see below)

## Integrator actions required on merge

1. **Regenerate the 8 shared snapshot/allowlist files** listed above after merging W7-encounter.
2. **Delete `guidelineDetail.jsp` from `scripts/lint/encode-js-event-attr-allowlist.txt`:**
   - Line 8 (`src/main/webapp/WEB-INF/jsp/encounter/decisionSupport/guidelineDetail.jsp`) is the last `encounter/*` entry in that file (line 9 is `src/main/webapp/WEB-INF/jsp/rx/FavoriteGroups.jsp`).
   - The inline `onclick` Class E encoding site was replaced with `<button type="button" data-on-click="encounter.guideline-list" data-url="${pageContext.request.contextPath}${carlos:forHtmlAttribute(page.guidelineListUrl)}">`, backed by `LocalAddress.of("/encounter/decisionSupport/guidelineList")` in `CarlosGuidelineDetailViewModelAssembler` and same-origin `http:`/`https:` validation in `js/encounter/carlosGuidelineDetail.js`.
3. **Wire `LeftNavBarDisplay.jsp` scripts into the live encounter shell** (outside this branch's file ownership):
   - `WEB-INF/jsp/encounter/LeftNavBarDisplay.jsp` links `/js/carlosPage.js` and `/js/encounter/carlosLeftNavBarDisplay.js` with `defer="defer"` (matching `oscarMDS/Page.jsp`).
   - In `src/main/webapp/share/javascript/prototype-compat.js`, `carlosExtractAndExecScripts` strips `<script src="...">` tags without loading them when injected via `$(div).update(request.responseText)`.
   - After merging W6 + W7-encounter:
     - Load `/js/carlosPage.js` and `/js/encounter/carlosLeftNavBarDisplay.js` in `WEB-INF/jsp/casemgmt/newEncounterLayout.jsp`.
     - Invoke `carlosPage.begin(element)` after `element.update(...)` in `src/main/webapp/js/newCaseManagementView.js` (`requestNavbarColumn` / `loadDiv`, around line 2107) and `src/main/webapp/encounter/js/encounter.js`.

## Route & access delta summary (verified against base JSPs)

- `EncounterWindowController`:
  - `/encounter/ViewEcharthistoryprint` (GET): added `redirect:/securityError?type=_eChart`
  - `/encounter/ViewEncounterPrint` (GET): added `redirect:/securityError?type=_eChart`
  - `/encounter/ViewFormlist` (GET): added `redirect:/securityError?type=_form`
- `ImmunizationScheduleController`:
  - `/encounter/immunization/loadSchedule` (GET): added `redirect:/encounter/immunization/loadConfig`
  - `/encounter/immunization/showAllSets` (GET): added `redirect:/encounter/immunization/loadConfig`
- `ConsultationDirectoryController`:
  - 9 write/config routes (`ViewAddDepartment`, `ViewAddInstitution`, `ViewAddService`, `ViewAddSpecialist`, `ViewDeleteServices`, `ViewEditDepartments`, `ViewEditInstitutions`, `ViewEditSpecialists`, `ViewEnableRequestResponse`): `right:_eChart:r` -> `right:_admin,_admin.consult:w` (matches original JSP `<security:oscarSec>` guards).
  - 2 read routes (`ViewShowAllInstitutions`, `ViewShowAllServices`): `right:_eChart:r` -> `right:_admin,_admin.consult:r` (matches original JSP `<security:oscarSec>` guards).
- `MeasurementGroupController#chooseForDecisionSupport`:
  - `/encounter/oscarMeasurements/SelectMeasurementGroupDecisionSupport` (POST): `right:_admin,_admin.measurements:w` -> `right:_admin.measurements:w` (stricter; matches original `MeasurementGroupDSadd.jsp`, `MeasurementGroupDSremove.jsp`, `MeasurementGroupDScomplete.jsp`, and sibling `addDecisionSupport`/`removeDecisionSupport` handlers). Confirm product intent only if a role with `_admin:w` without `_admin.measurements:w` should manage DS links.
- `FlowsheetWindowController`:
  - `/encounter/oscarMeasurements/ViewAddMeasurementData` (GET): added `redirect:/logoutPage`
  - `/encounter/oscarMeasurements/ViewTemplateFlowSheetPrint` (GET,POST): added `redirect:/logoutPage`
  - `/encounter/oscarMeasurements/adminFlowsheet/ViewEditFlowsheet` (GET): added `redirect:/securityError`
  - `/encounter/oscarMeasurements/adminFlowsheet/ViewUpdateFlowsheet` (GET): added `redirect:/logoutPage redirect:/securityError`

No new per-patient locks were added; existing role-based access is preserved. Zero bare `HttpSession` controller parameters were introduced.

## Component inventory by sub-module

- **Calculators & Decision Support (10 pages):** 4 calculator JSPs, 4 static calculator redirect `.html`/`.htm` files, `decisionSupport/guidelineDetail.jsp`, `decisionSupport/guidelineList.jsp`.
  - Java: `DSGuidelineController` (updated), `CarlosGuidelineDetailViewModel{,Assembler}`, `CarlosGuidelineListViewModel{,Assembler}`.
  - JS: `carlosCalculatorRedirect.js`, `carlosCoronaryRisk.js`, `carlosGeneralCalculators.js`, `carlosGuidelineDetail.js`, `carlosOsteoporoticFracture.js`, `carlosSimpleCalculator.js`.
- **Print, Error, FormList & Includes (11 pages):** `echarthistoryprint.jsp` (CSS 2.1 PDF-safe), `encounterPrint.jsp`, `error.jsp`, `formlist.jsp`, and all 7 `includes/*.jspf` fragments.
  - Java: `EncounterWindowController` (updated), `CarlosEchartHistoryPrintViewModel{,Assembler}`, `CarlosEncounterErrorViewModel{,Assembler}`, `CarlosEncounterPrintViewModel{,Assembler}`, `CarlosFormListViewModel{,Assembler}`.
  - JS/CSS: `carlosEchartHistoryPrint.js`, `carlosEncounterError.js`, `carlosEncounterIncludes.js`, `carlosEncounterNoConflict.js`, `carlosEncounterPrint.js`, `carlosFormList.js`; `encounterPrint.css`, `formlist.css`.
- **Left Navigation Bar (1 page):** `LeftNavBarDisplay.jsp` (covers all 22 `EctDisplay*Controller` subclasses without editing any subclass; jsoup-sanitized title nodes).
  - Java: `EctDisplayController` (updated), `CarlosLeftNavBarViewModel{,Assembler}`.
  - JS: `carlosLeftNavBarDisplay.js`.
- **Immunization (9 pages):** 7 JSPs + 2 static HTML popups (`encounter/immunization/{close,error}.html`).
  - Java: `ImmunizationScheduleController`, `ImmunizationWindowController`, `ImmunizationSetController` (updated); `CarlosImmunizationSchedule{,Config,Edit}ViewModel`, `ImmunizationScheduleViewModelAssembler`, `CarlosImmunizationSet{Config,Display,List}ViewModel`, `ImmunizationSetViewModelAssembler`.
  - JS/CSS: `carlosImmunizationPopupClose.js`, `carlosImmunizationSchedule.js`, `carlosImmunizationSet.js`; `immunization.css`.
- **Consultation Config (13 pages):** all 13 `oscarConsultationRequest/config/*.jsp`.
  - Java: `ConsultationDirectoryController`, `ConsultationInstitutionController`, `ConsultationServiceController`, `ConsultationSpecialistController` (updated; `ConsultationSpecialistController` uses explicit literal refusal outcomes); `CarlosConsultationConfigViewModel{,Assembler}`.
  - JS/CSS: `carlosAddSpecialist.js`, `carlosConsultationConfig.js`; `carlosConsultationConfig.css`.
- **Consultation Form, List & Confirm (6 pages):** `ConsultationFormRequest.jsp`, `unavailableAttachmentRows.jspf`, `ViewConsultationRequests.jsp`, `DisplayDemographicConsultationRequests.jsp`, `ConfirmConsultationRequest.jsp`, `FaxSubmissionUncertain.jsp`.
  - Java: `ConsultationController`, `ConsultationWindowController`, `ConsultationRequestController`, `ConsultationFaxSubmitController` (updated); `CarlosConsultationFormRequestViewModel{,Assembler}`, `CarlosConsultationHealthCareTeamLinker` (`@Service @Transactional`), `CarlosConfirmConsultationViewModel{,Assembler}`, `CarlosConsultationListViewModel{,Assembler}`, `CarlosDemographicConsultationsViewModel{,Assembler}`.
  - JS/CSS: `carlosConfirmConsultation.js`, `carlosConsultationFormAttachments.js`, `carlosConsultationFormRequest.js`, `carlosConsultationFormSpecialists.js`, `carlosConsultationList.js`, `carlosDemographicConsultations.js`; `carlosConfirmConsultation.css`, `carlosConsultationFormRequest.css`, `carlosConsultationList.css`, `carlosDemographicConsultations.css`.
- **Measurements & Maps (26 pages):** measurement groups (8), stylesheets (2), types (3), entry/history/close (5), customization/maps/export (8; `exportMeasurement.jsp` uses pure JSTL XML with `carlos:forXmlAttribute(...)` and `trimDirectiveWhitespaces="true"`).
  - Java: `MeasurementGroupController`, `MeasurementStyleSheetController`, `MeasurementTypeController` (unchanged controller class), `MeasurementEntryController`, `MeasurementHistoryController`, `MeasurementMapController`, `MeasurementSettingsController` (updated); `CarlosMeasurement{Customization,Entry,Export,Group,History}ViewModel{,Assembler}`, `CarlosMeasurementMap{Add,AddForLoinc,Overview,Remap,Remove}ViewModel`, `CarlosMeasurementMapViewModelAssembler`.
  - JS/CSS: `measurements/carlosMeasurement{Close,Customization,Entry,Groups,History,Maps,Types}.js`; `measurementGroupSelect.css`, `measurementHistoryPrint.css`, `measurements.css`.
- **Flowsheets, Health Tracker & Print (16 pages):** `HealthTracker.jsp` + `HealthTrackerPage.jspf`, `TemplateFlowSheet.jsp` + `TemplateFlowSheetPage.jspf`, `TemplateFlowSheetPrint.jsp`, `AddMeasurementData.jsp`, `healthTrackerReturn.jspf`, and 9 `adminFlowsheet/*.jsp` pages.
  - Note: `MeasurementTemplateFlowSheetConfig.getInstance().getFlowSheet(...)` lookups stay directly in `FlowsheetWindowController`, `FlowSheetCustomController`, `FlowsheetCreateController`, and `HealthTrackerUpdateController` so `ControllerWritesUnitTest` passes without modifying `WriteBoundaries.java` or `ControllerWritesUnitTest.java`.
  - **DEF-260 (`TemplateFlowSheetPrint.jsp`):** `FlowsheetWindowController#print` validates `demographic_no` (400), redirects to `/logoutPage` on missing session `user`/`userrole`, and enforces `_eChart:r` + `_flowsheet:r` before loading flowsheet/prevention/measurement data (fail-fast `CarlosHealthTrackerReturn.fromRequest(request)` retained before DB reads).
  - **DEF-216 (`healthTrackerReturn.jspf`):** Converted to a zero-violation stub; validation and query propagation live in `CarlosHealthTrackerReturn` and are wired across `EditFlowsheet`, `UpdateFlowsheet`, `TemplateFlowSheetPrint`, `FlowsheetWindowController`, `FlowSheetCustomController`, and `FlowsheetCreateController`.
  - Java: `FlowsheetCreateController`, `FlowSheetCustomController`, `FlowsheetEditorController`, `FlowsheetWindowController`, `HealthTrackerUpdateController` (updated); `CarlosAddMeasurementDataViewModel{,Assembler}`, `CarlosEditFlowsheetViewModel{,Assembler}`, `CarlosFlowsheetEditor{,Add,AddTarget,AddWarning,Item,Manager}ViewModel`, `CarlosFlowsheetEditorViewModelAssembler`, `CarlosHealthTrackerReturn`, `CarlosHealthTrackerViewModel{,Assembler}`, `CarlosNewFlowsheetViewModel{,Assembler}`, `CarlosTemplateFlowsheet{,Print}ViewModel{,Assembler}`, `CarlosUpdateFlowsheetViewModel{,Assembler}`.
  - JS/CSS: `flowsheet/carlos{AddMeasurementData,EditFlowsheet,FlowsheetAdd,FlowsheetAddTarget,FlowsheetAddWarning,FlowsheetEditor,FlowsheetItemEditor,FlowsheetManager,HealthTracker,NewFlowsheet,TemplateFlowsheet,TemplateFlowsheetPrint,UpdateFlowsheet}.js`; `flowsheet/carlos{AddMeasurementData,EditFlowsheet,TemplateFlowsheetPrint,UpdateFlowsheet}.css`, `healthTracker.css`, `templateFlowsheet.css`.

## Pinned static script SRI SHA-384 hashes

Verified byte-for-byte with `openssl dgst -sha384 -binary ... | openssl base64 -A`:

- `src/main/webapp/js/encounter/carlosCalculatorRedirect.js`:
  `sha384-ZEIDEwd3sS12al78pjCENuC8Jco/bLcrABn3021/NmHO7oVkk6DZEBxjf1fpjdCZ`
  (pinned in `CoronaryArteryDiseaseRiskPrediction.html`, `GeneralCalculators.htm`, `OsteoporoticFracture.htm`, `SimpleCalculator.htm`)
- `src/main/webapp/js/encounter/carlosImmunizationPopupClose.js`:
  `sha384-kSX8GNTsN5dGuTAv1jrBHBtOyTlaCmcwi3389vDYw7/3w/aqw76hg+EREL48M/Ph`
  (pinned in `encounter/immunization/close.html`, `encounter/immunization/error.html`)
- `node scripts/chart-script-integrity.js`: passed (exit 0).

## Minimal shared-test & script updates

- `src/test/java/io/github/carlos_emr/carlos/encounter/display/EchartDisplayJspContractUnitTest.java`: minimal 4-line update on lines 206–209 (`shouldRenderFolders_onlyWhenPanelIsFiled` asserts JSTL/EL `<c:when>`, `<c:forEach>`, `aria-expanded="false"`, `<carlos:encode value="${folder.name()}"/>`).
- `EchartCalculatorsJspIntegrationTest.java`: untouched.
- New unit test files (`AGPL-3.0-or-later`): `CarlosConsultationFormRequestViewModelAssemblerUnitTest.java`, `CarlosLeftNavBarViewModelAssemblerUnitTest.java`.
- `scripts/jsp-inline-scripts.test.js`: removed `encounter-head.jspf` from `UNMODELLED`.
- `scripts/ci/test_jsp_directive_prefixes.py`: updated `EncounterIncludeFragmentDirectiveTest` to assert `carlos`/`fmt` (`c` where used) and no `oscar`/`security` taglibs on the 7 retired fragments.
- Updated encounter/regression Java tests and `scripts/*.{js,test.js}` to assert contracts against the migrated view models, assemblers, and external JS files.

## Independent read-only diff review & fixes applied

Two independent read-only reviewers (Parity & Tests; Security & Compliance) audited the full diff against `c592998cf`:

- **Critical security findings:** 0.
- **Important findings fixed:**
  1. `carlosAddMeasurementData.js` and `carlosMeasurementEntry.js`: scoped `CSRF-TOKEN` lookup to the form (`#measurementForm` / `#theForm`) and aborted with an error before calling `fetch()` when missing/empty (`scripts/add-measurement-readonly-form.test.js` stub form updated to supply `CSRF-TOKEN` via `querySelector`).
  2. `carlosConsultationFormRequest.js`: `getConsultFormPrintPreview` now calls `fetch()` with fail-closed `window.CarlosCsrf.token()` so server JSON `errorMessage` on HTTP 4xx/5xx responses is read and displayed instead of dropped.
  3. `scripts/xss-output-encoding-playwright-checks.js`: restored real delegated click testing by extracting and registering the `carlosPage.on('click', ...)` block from `carlosFlowsheetManager.js` and invoking a real `.click()` on the rendered clinic edit link (asserting `'42'`).
- **Safe minor findings fixed:**
  - Added same-origin + `http:`/`https:` checks before navigation in `carlosImmunizationSchedule.js`, `carlosImmunizationSet.js`, `carlosConfirmConsultation.js`, and `carlosMeasurementMaps.js`.
  - Added empty `data-url` guard in `carlosTemplateFlowsheetPrint.js` (`openRowPopup`).
  - Removed unused write-only `isSignatureSaved` field from `CarlosConsultationFormRequestViewModel.Settings` and its assembler argument.
  - Folded `scope` into `LocalAddress.with("scope", scope)` in `CarlosUpdateFlowsheetViewModelAssembler` and removed unused `SafeEncode` import.
  - Added `SPDX-License-Identifier: GPL-3.0-or-later` to 12 new main files (`CarlosConsultationConfigViewModel{,Assembler}.java`, 7 `CarlosFlowsheetEditor*.java` files, `carlosConsultationConfig.css`, `carlosAddSpecialist.js`, `carlosConsultationConfig.js`).
- **Notable real production bugs fixed during migration test triage:**
  - `CarlosHealthTrackerViewModelAssembler.java:421`: fixed inverted guard `(!entryType.unavailable() || !hidden)` -> `(!entryType.unavailable() || hidden)` so lookup outages keep visible rows and never expose hidden rows.
  - `CarlosConsultationConfigViewModelAssembler.java:206`: fixed boxed `Integer` overload binding `departmentDao.find(specialist.department().intValue())`.
  - `CarlosConsultationFormRequestViewModelAssembler.java`: fixed 3 inverted `getBooleanProperty(..., "false")` defaults to `"true"`, moved `loadActiveTeams()` outside `if (editSnapshot == null)`, and null-guarded `getFollowUpDate()`/`getAppointmentDate()`.
- **Pre-existing non-blocking quirks noted (unchanged from base):** `encounterPrintStyles.css` lines 78/162/170 invalid/unitless CSS 2.1 declarations; `hctEnabled` vs `hctFlagExact` flag check and `demographic.getFamilyDoctor()` passed as `mrp` in `CarlosConsultationFormRequestViewModelAssembler`; group-local `j` in `controlTitle` in `CarlosLeftNavBarViewModelAssembler`; `DateRange` limit reset only on measurements in `CarlosTemplateFlowsheetPrintViewModelAssembler`.

## Verification commands run (all passed)

1. `mvn -o compile -DskipTests` (7,366 main source files, Checkstyle 0 errors): **BUILD SUCCESS**
2. `mvn -o -Pjspc io.leonard.maven.plugins:jspc-maven-plugin:5.0.0:compile@jspc io.leonard.maven.plugins:jspc-maven-plugin:5.0.0:compile@jspc-dispatched-fragments` (947 JSPs + 6 dispatched fragments, 0 errors): **BUILD SUCCESS**
3. `mvn -o resources:testResources compiler:testCompile`: **BUILD SUCCESS**
4. 17 MVC/policy suites via `mvn -o surefire:test` (without write flags): **373 tests, 0 failures, 0 errors, 0 skipped** (`PageSourcePolicyUnitTest`, `JspOutputEncodingPolicyUnitTest`, `PageRouteTableUnitTest`, `PageDataUnitTest`, `PageControllerConstructionUnitTest`, `PageControllerWiringUnitTest`, `PageControllerUsersUnitTest`, `DeclaredRightsUnitTest`, `MovedOperationsUnitTest`, `ControllerWritesUnitTest`, `ReturnedOutcomesUnitTest`, `BeanLookupsUnitTest`, `ControllerStateUnitTest`, `TransactionDemandsUnitTest`, `MutatorActionGetRejectionContractUnitTest`, `HttpMethodGuardFilterUnitTest`, `JspMessageListEncodingPolicyUnitTest`)
5. 34 affected encounter, previously failing, and regression Java test classes via `mvn -o surefire:test`: **627 tests, 0 failures, 0 errors, 0 skipped** (`FormListJspRegressionUnitTest`, `EncounterPrintPatientIsolationUnitTest`, `MeasurementsJspEncodingRegressionTest`, `LeftNavBarDisplayJspIntegrationTest`, `AddSpecialistJspIntegrationTest`, `ConsultationFormServiceSelectionJspRegressionTest`, `ConsultationFormRequestJspIntegrationTest`, `ErrorListPagesJspIntegrationTest`, `FormSubmissionGuardWiringRegressionTest`, `FlowsheetPagesJspIntegrationTest`, `FlowSheetEditorJspRegressionTest`, `JspPageEncodingRegressionTest`, `ProcessMeasurementsSubmissionJspRegressionTest`, `ProcessMeasurementsSubmissionJspIntegrationTest`, `MeasurementEntryRequestIsolationUnitTest`, `MeasurementHistoryControllerUnitTest`, `MeasurementRequestIsolationIntegrationTest`, `CarlosConsultationFormRequestViewModelAssemblerUnitTest`, `CarlosLeftNavBarViewModelAssemblerUnitTest`, `ConsultationSpecialistControllerUnitTest`, `EchartDisplayJspContractUnitTest`, `EchartCalculatorsJspIntegrationTest`, `EctDisplayStoredTitleEncodingUnitTest`, `RenameSideEffectsRegressionTest`, `LegacyGetMutationIntegrationTest`, `ChartPagesUnitTest`, `ConsultationControllerUnitTest`, `DSGuidelineControllerUnitTest`, `UpdateFlowsheetJspIntegrationTest`, `SignatureStampJspRegressionTest`, `AsthmaActionPlanDropdownRegressionTest`, `ConsultationFormRequestCppAutoImportRegressionTest`, `ConsultAttachmentJspRegressionTest`, `TemplateFlowSheetPrintJspIntegrationTest`)
6. `node --check` on all 55 changed/new `.js` files: **55 / 55 passed**
7. `node --test` on all 13 modified non-Playwright `scripts/*.test.js` files: **167 / 167 passed** (3 Playwright-based scripts skipped: `chartspace-ocean.test.js`, `flowsheet-custom-print.test.js`, `flowsheet-rule-value.test.js` — `playwright` package not installed in this environment)
8. `xss-output-encoding-playwright-checks.js` `flowsheetClickSrc` slice verification: **OK (`edited=["42"]`, `prevented=true`)**
9. `node scripts/chart-script-integrity.js`: **PASS (exit 0)**
10. `bash scripts/lint/check-encoder-null-safety.sh`: **PASS (0 violating files across Classes A–F)**
11. `/usr/bin/python3 scripts/check-jsp-directives.py --classpath-file target/jsp-classpath.txt`: **0 findings**
12. `/usr/bin/python3 -m unittest scripts/ci/test_jsp_directive_prefixes.py`: **11 / 11 OK**
13. `/usr/bin/python3 scripts/cds-spec-crosswalk.py --check`: **PASS (407 fields, 0 errors)**
14. `/usr/bin/python3 scripts/legal/relicense_gpl3_headers.py --check`: **PASS (exit 0)**
15. SHA-384 SRI checks on all 6 static HTML/HTM files: **6 / 6 OK**
