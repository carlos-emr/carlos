<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# Chart (notes, encounter, measurements, flowsheets, consultations, form pages): state of the move to Spring MVC

Final head: `a16a365fda2` (built on `858c09c435c`), joined. "Dnew-chart-n" and "DEF-n" are entries of `docs/superpowers/handoff/2026-12-29-spring-mvc-migration/` (`differences.md`); the plan for the rest is `plans/chart.md`, the old and new addresses are `tables/chart-operations.tsv` there.

## Converted
- Measurements (readings, history, graphs, groups, types, style sheets, mappings), flowsheet editor, consultation requests, lists and directory, fax cover page, Ocean, eConsult, ChartSpace, guidelines, patient photo, immunization schedule, group notes, note browser, boxes and lists of the chart page (`CaseManagementView`), chart print.
- Form pages: form engine, Select Forms, Rh immune globulin, archive import, forms with a list of measurements; export of dashboard rows.
- Four readers reviewed the line up to `776076a6ace`: approved, but for one Important finding (flowsheet items of one name), repaired in `902e4a49b4b`. **Not reviewed**: everything after it, and all portions of the merge `cf45d9e9e5e` (consultation list and packet, types, style sheets, form engine, form pages, dashboard).

## Tests
- Up to `776076a6ace`: 286 classes, 6692 tests, 35 red; the 35 were faults of tests and lists. The repeat of 13 classes with 169 tests had one red, repaired since. The repairs `d4daae51ca7`, `d19076d89a8`, `504978c2411`: 286 of 286 green.
- **Everything after `504978c2411` was only COMPILED.** Run first:
  - `FlowsheetItemControllerUnitTest`, `FlowsheetRuleControllerUnitTest`, `FlowsheetControllerUnitTest`, `FlowsheetItemPagesJspIntegrationTest`, `FlowsheetDefinitionServiceIntegrationTest`, `FlowSheetEditorJspRegressionTest`; these were never seen red without the repair either.
  - `NativeForm*Test`, `NativeHistory*Test`, `MeasurementType*Test`, `MeasurementStyleSheet*Test`, the consultation tests in `encounter/oscarConsultationRequest`, `form/**`, `dashboard/**`, `workflow/**`, `HttpMethodGuardFilterUnitTest`, `NestedForwardIntegrationTest`, `UploadAction*Test`, `MutatorActionGetRejectionContractUnitTest`, `SonarPathTraversalExclusionPolicyUnitTest`.
  - Doubtful: `NativeFormRoutesUnitTest` expects 405 for the methods "post" and "PoSt".
- **Generated lists are out of date**: write them again and read the difference: `PageRouteTableUnitTest`, `PageDataUnitTest`, `JspOutputEncodingPolicyUnitTest`, `MovedOperationsUnitTest`. Expected: the addresses of the form pages, `viewMeasurementMap.jsp` with no raw output, no `name` for the departments page.
- The rollback test for deleting several readings (`MeasurementHistoryPersisterIntegrationTest`) was not seen red without the transaction.
- Nothing was run on MariaDB with two sessions. Needed for `ImmunizationSchedulePersister` (its test is in the patch; start the server with `innodb_snapshot_isolation=ON`), `ConsultationRequestPersister`, `ConsultationDirectoryPersister.assign`, `FlowsheetDefinitionService`, `ClientHistoryPersister`, `GroupNotePersister`, `MeasurementTypePersister`, `RhImmuneGlobulinPersister`, `EncounterFormMenuPersister`.

## Open, most important first
1. **`CaseManagementEntryController` (5,582 lines) is still in the old form.** Everything that stores a chart note has to change in ONE commit: addresses, pages, `newCaseManagementView.js`, `chartNotes.js`, ChartSpace editor, firewall rules 1010, 1099, 1144 and 1071, browser checks. The form save and its autosave are one operation. Classes, addresses and rule texts are in `plans/chart.md` sections 1, 2 and 8. Traps:
   - The answer to "Save" is a forward to `/CaseManagementView` that keeps the fields of the POST. A forgotten hidden field `method` would answer 400 after the note is stored, so the saving addresses refuse it before they store.
   - The script takes a note for saved only when the answer comes from the address that it asked.
   - The locks stay as `docs/chart-note-locks.md` says; `autoRefresh=true` stays in the renewal, otherwise an open chart never times out.
   - History, print and the tickler's read can go first, each in a commit of its own.
2. **Faults to repair in that commit**
   - Both note saves read the issues of the patient without a lock: two editors at once can overwrite each other. A locking read in both, and a test with two transactions.
   - `replaceDeletedIssue`: the same diagnosis twice in the list; take only entries without an id. `issueChange` reads the row again, so an issue that was assigned again goes back to resolved. `setChecked_oldCme` ticks by code instead of catalogue id.
   - DEF-298 an item of the summary is stored although the lock was handed on (use `saveWithOwnedNoteLock`); DEF-294 a replaced diagnosis keeps type and text of the old one; DEF-295 an unknown diagnosis number is a 500; DEF-113, 114, 120, 137.
   - DEF-296 `CaseManagementViewController#addToDx` never closes the file of the coding system.
   - 37 SonarCloud rows marked "fault" in this class and in the chart script; those first.
3. **The last commit of the chart, a16a365fda2, needs its review and its Java tests** (it compiles; `chartspace-ocean.test.js` and `echart-print-queue.test.js` pass, 42 of 42). It holds: Audit entries for readings from the form window, health tracker and follow-up, and one transaction for the readings of a form; group name with `&` in the "+" menu; consultation directory: 409 for a second Add with other values, 400 when the field `specialists` is missing (today an empty list is stored), the form keeps the clinic for the next specialist, too long texts are refused; right asked before the immunization schedule is stored; whole addresses in the Ocean scripts; classic chart offers "show resolved issues" again; printing by dates. Register entries for these (Dnew-chart-9, 31 and new ones from 49 on) and a sentence in `docs/form-submission-guard.md` are still to be written.
4. **Classes in the old form**: `FrmBCAR2020`, `FrmController`, `FormForwardNamed`, `FrmForm`, `BpmhFormRetrieve` (forms); `AssignTickler`, `BulkPatientDashboard`, `DashboardManager`, `DisplayDashboard`, `DisplayDrilldown`, `DisplayIndicator` (dashboard); all `*Controller`.
5. `ViewMeasurementGroupDSadd` and `ViewMeasurementGroupDSremove` always end in a 500; nothing links to them, let them go. `data-erefer-endpoint` names `/encounter/eRefer`, which is 404 now (Dnew-chart-13).
6. Not started: checks declared on the form classes, one model for each page, writes in handlers (`FlowsheetController`), `ScatterPlotChartServlet` and the patient photo of the content servlet, helper classes that fetch their own services (`MeasurementTemplateFlowSheetConfig`, `EctFindMeasurementTypeUtil`, which writes missing types while a GET shows a form, `EctFormData`, `EctViewConsultationRequestsUtil`, `OscarChartPrinter`, others).
7. `scripts/lib/server-log-baseline.tsv` line 31 (Rh form) was changed without a browser run. Coverage floors of the deleted classes, and old class names in `.github/spotbugs/spotbugs-exclude.xml` (lines 699 and 1010), are for the owner.

## Browser checks (none was run on this line)
`echart*`, `chartspace*`, `chart-*`, `cpp-note-extension-archive`, `note-browser-documents`, `group-note*`, `print-program-visibility`, `gap-clinical-*`, `encounter-templates`, `patient-photo-upload`, `decision-support-guidelines`, `immunization-schedule-config`, `measurement-*`, `flowsheet-*`, `manage-flowsheets-access`, `health-tracker`, `consultation-*`, `specialist-add-cpso`, `double-submit-admin-adds`, `get-reject-*`, `select-forms-panel`, `form-*`, `rh-*`, `gap-encounter-form-data-import`, `billing-bc-wcb-links`, `export-content-dashboard-csv`, `dashboard-display`, `retired-view-aliases`, `phi-in-error-pages`.

## Decisions of the owner
DEF-029 (upper limit of the immunization grid), DEF-138 (sorting arrows of the flowsheet editor), DEF-139 (old history links in eForms), DEF-140 (notes locked with a password in OSCAR 19), DEF-141 (abnormal values: patients or readings), DEF-143 (is the classic chart still offered?).

## Issues to file against release/2026.08 (same fault there)
Group names of measurements with special characters; sorting the notes by program or role; student consent box; doubled Minimize picture; date of the consultation list that cannot be read is ignored; deleting an instruction empties groups; a new instruction works only after a restart; Select Forms hides a second form; the flowsheet editor removes measurement and prevention of one name; reload of the page after adding a directory entry adds it again; too long directory texts are cut without a word; missing list of specialists empties the service; "show resolved issues" missing in the classic chart.
