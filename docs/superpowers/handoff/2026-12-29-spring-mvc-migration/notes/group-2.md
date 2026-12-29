# Notes: one controller per feature (provider, admin, demographic, encounter, lab, mds)

One-page controller classes that belong together become one `@Controller`, written by hand. The table of the groups (`groups.tsv`) names for each old
class the new controller, the new handler and the address. The model is `admin/web/LoginRecordController` with `LoginRecordControllerUnitTest`.

## State

**One patch, `group-2.patch`: finished and tested.** It applies to the final base and replaces 15 classes:

| New controller | Lines | Handlers |
|---|---|---|
| `admin.web.VaccineLotController` | 141 | showSearch, search, showAddForm, add, showDeleteForm, delete |
| `provider.web.ScheduleGroupController` | 101 | showAllGroups, saveGroup, showGroups, showNewGroup, saveNewGroup, deleteMembers |
| `provider.web.PasswordChangeController` | 104 | show, update, showRenewalSteps |

- **Tests** on the final base with this patch: 28 classes, 1028 passed, 0 failed, 0 skipped. They are the three new ones (`<Controller>UnitTest`), the
  changed ones, the lists of addresses and controllers, and the other tests that name one of these pages or addresses. The run gives only the total,
  not a number for each class. The complete suite has not been run.
- **Never run**: the three controllers on a server. Eleven browser scripts name their addresses and have not been run with this patch, first of all
  `my-groups`, `get-reject-provider-groups`, `lot-number-search`, `admin-lot-number-delete`, `password-change-preferences`, `password-spaces` and
  `delegated-admin-boundaries` (each `scripts/…-playwright-checks.js`). None of them reads the header `Location` or depends on `%20`.
- **Checks**: clean are Checkstyle (the three classes), no Struts, page addresses, null-safe encoding, test names, texts of refusals, text keys, hashes of the
  CDS crosswalk, workflow paths and the plan of the release verification. Not finished: the two licence scans (`relicense_gpl3_headers.py --check`,
  `check_gpl2_only_compliance.py`). Not run: the check of the JSP directives and the Python tests of the scripts.
- **Table of the addresses**, written by `PageRouteTableUnitTest`: 1315 addresses, the same methods and rights, 15 with another class or handler. Two rows
  name one more answer: `/provider/DeleteMyGroupMembers` and `/provider/ViewProviderUpdatePassword` now show their redirect. The old classes sent the same
  redirects with `sendRedirect`, which the table could not see.
- **One deliberate difference**: when `/provider/ViewProviderUpdatePassword` refuses a password or PIN, the address of the redirect has `+` for a space in
  `errormsg`; before, `%20`. The form reads the parameter with `getParameter`, so the user sees the same
  text. A recording of the old answers differs in the header `Location` here, and that is right.

## Not finished

1. **`admin.web.ProviderRecordController`** (showSearch, search, showAddForm, add, showEditForm, update): the class is a complete draft that compiles, in
   the folder of the drafts. It is not in the patch, because the six old classes would answer the same addresses and their tests have to move first.
2. **24 controllers are not begun.** (C, CW: the notice of the new file, CARLOS alone or McMaster and CARLOS. "+ x": a handler that comes with its module.)

| Package | Controllers |
|---|---|
| `admin.web` | AdministrationController (C), LabKeyController (C, + createKey), JobController (C), ProviderLinkingRulesController (C), ClinicNumberController (C, + change) |
| `provider.web` | ProviderPreferencesController (CW, + saveQuickLinks), ProviderSignatureController (CW, + saveSignature), ProviderScheduleController (C, + show = `/provider/providercontrol`), ProviderEncounterController (C), AntenatalFormPrintController (C) |
| `demographic.pageUtil` | PatientLabelController (CW, 12 classes), DemographicHistoryController, HealthCardSwipeController, HealthCareTeamController, FirstNationsController (C) |
| `encounter.…` | MeasurementTypeController, MeasurementStyleSheetController, ConsultationServiceController, ConsultationController (all CW) |
| `lab.pageUtil`, `mds.pageUtil` | LabDisplayController, LabValuesController, LabEntryController (C, + submit), EmbeddedLabDocumentController (CW and two more notices of its sources), InboxReportController (C) |

Written completely with their modules, so not in this list: ConsultationInstitution, MeasurementGroup, ImmunizationSchedule, ImmunizationSet (encounter);
PathNetReport, InsideLabUpload, RequisitionLink, LabLabel, ReportForward, ForwardingRules, EmailCompose, ManageEmails, ConfigureFax, ManageFaxes, FrmSelect,
DocumentBrowser (documents); ScheduleTemplate, ScheduleDate, SchedulePeriod and the decision controllers (admin).

## Next steps

1. **ProviderRecordController.** Put the draft into the tree and delete the six old classes and their floors under `scripts/coverage/floors`. Then:
   - `ProviderAddSubmission`: its Javadoc link names the old class; the constant `SAVED_RESULT` is no longer used.
   - `ProviderAddARecordControllerUnitTest` and `ProviderUpdateControllerUnitTest` become `ProviderRecordControllerAddUnitTest` and `…UpdateUnitTest`;
     `PhoneWriterInventoryUnitTest` names both. `ProviderRecordPhoneFormTestSupport` calls `PageSupport action()`: let it call `add` and `update`
     directly. A form is stored when the answer is `admin/provideraddarecord` or `admin/providerupdate`, refused with `common/phoneFormError`.
   - New `ProviderRecordControllerUnitTest`: rights, which providers and sites an administrator of single sites may use (a site that is no number is 400),
     the trimmed and the blank `keyword`, the notice for ONE ID, and the two page-text tests of `ProviderRecordWriteGateUnitTest`, which then goes. It has to
     register a mock of `ProviderDao`, because `ProviderRecordPhoneForm.check` asks `SpringUtils` for it.
   - `AdminPrivilegeBoundaryAndMultisiteUnitTest`: its tests of adding, updating and showing a provider go; the part about resetting MFA stays.
   - `ProviderAddARecordJspIntegrationTest` and `ProviderUpdateJspIntegrationTest`: `JspRenderServer.controller` knows only the pages of `@Outcome`, so
     every page of a finished controller has to be listed in `.jsp(…)` (`providerAddRecordSaved`, `providerupdate`, `phoneFormError`).
   - `OneIdProviderChangeInterceptorUnitTest`: `@ChangesProvider` now stands on the handler `update`; the handler without it is `search`.
   - `AdminProviderSearchRoutingRegressionTest`: `route.page()` instead of `page("success")`.
   - Comments in `providersearchrecordshtm.jsp`, `providersearchresults.jsp`; `docs/form-submission-guard.md`;
     `docs/testing/release-2026.08-verification.json` (two entries become one, and the test names of four pages).
   - One difference to write down: a site that is no number still gets 400, but the text "Invalid site identifier" is not on the error page any more. It
     was visible only with `DISPLAY_ERROR=true`.
2. **The 24 others**, by area: provider and admin, demographic, encounter, lab and mds. One commit per area. The right can stand on the class for LabKey (`_admin`
   write), Job (`_admin` read), ProviderEncounter and AntenatalFormPrint (`_appointment` read), LabDisplay, LabValues, EmbeddedLabDocument and InboxReport
   (`_lab` read), HealthCareTeam and FirstNations (sign-in, with a reason of their own each); everywhere else it differs between the handlers.

Traps that do not stand in the table:

- The table calls the last handler of the password `showOldForm`; it is `showRenewalSteps` here, after what the page shows.
- A `List<String>` or `String[]` argument divides a single value at its commas. Where a value may have one, use `request.getParameterValues`.
- `MeasurementStyleSheetController#delete` and `ConsultationController#printPacket` have a page of their own for failures. An `@ExceptionHandler` would
  answer for the whole class: decide by handler, or leave these two in a class of their own.
- After every portion let `PageRouteTableUnitTest` and `PageDataUnitTest` write their tables (`-Dcarlos.updateRouteSnapshot=true`). `page-data.tsv` gets a new row for each
  controller with fields of a form; it is easy to forget. The run that writes still compares with
  the old table, so both tests fail in it if something changed; the next run has to be green.
- `ProviderLinkingRulesController` exists already as an old class with the same name; `providerLinkingRules.jsp` names it. Keep its note about the origin.
- `SaveProviderLinkingRulesController` and `ProviderRxInteractionWarningLevelController` stand in `MutatorActionGetRejectionContractUnitTest` (import, list of the
  mutators, list of the classes in scope). A finished controller needs only the entry `Class#handler` in the first list.
- `BaseProviderViewGateController` and `BaseProviderEncounterGateController` go with their last subclass.
- `FormSubmissionGuard.refuse(…)` still returns the old result name: call it, then return `common/formSubmissionRefused`.

## Found, not changed

- `PasswordChangeController.java:99`, `/provider/ViewChangePassword`: no page, script or menu leads to `provider/changePassword.jsp`.
- `VaccineLotController.java:84` (`add`): only a missing type or lot number is refused. An empty one is stored; the script of the form is the only check.
- `VaccineLotController.java`, `add` and `delete`: the messages about a lot are in English only.
