<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# Decisions on single operations

What was decided for one module or one address, beside the general rules in [rules.md](rules.md). The plan of each module (`plans/`) has the same
decisions with their details and the lines of the code; where the two differ, the plan is newer. The tables `tables/<module>-operations.tsv` have
the result for every operation.

## For all modules

- **Addresses that nothing reaches** (#7034): a copy or an alias of an address that is used goes. A function of its own that only has no button
  stays, with its right and its method declared, and is listed. A branch that no page, script, eForm or outside system sends goes together with the
  tests that only test it; a service method that then has no caller stays and is listed.
- **Each address that goes for good is a decision of its own.** The description of the pull request names it: address, what it did, why it goes, where its work
  is done now. If #7034 or a review record linked there names the address, its "Removal constraints" are answered. If a constraint speaks
  against it, the address stays.
- **Pairs `name` and `name2`** with the same handler: the plain name stays, also where only the second one is called today.
- **What the release line has written down stays valid**: the retired prescription editor (kept for compatibility tests), the five `/rx/` addresses of
  #5340, `/encounter/SaveEncounter2` until #5599 is done (the release notes promise 410).
- **Two modules, one piece of code:** the module that owns it moves it first.
- **Texts of the REST interface** are a contract with the outside and stay as they are.
- **Names with old class names in the audit log** stay.

## Sign-in, ONE ID, MCEDT, HRM, OLIS, SMART, eReferral, DHDR (`integration`)

- The form of the older MCEDT interface (`mcedt/addUpload.jsp`) posts to the address of the mailbox interface that really stores the file. The older interface is
  neither restored nor removed; whether to remove it is a question for the maintainers.
- Texts of the Ministry are shown as they come. Every other failure is one general sentence with the incident number; the details go into
  the log, without data of a patient.
- `EReferralPdfDownload` goes; `printPacket` does the same.
- OLIS: the free text of the print page goes.
- ONE ID: only branches in controllers that can never run go. The services stay.
- Pages of one province carry `@OnlyInProvince` on their class (it is in the base). The list of controllers: `drafts/group/integration-groups.md`.
- The seven SMART administration classes may become one controller.

## Ontario billing (`on-billing`)

- The six older copies `/billing/DbManageBillingform…` and the five aliases go. Everything else without a caller stays and is listed.
- A POST address whose page is missing stays; the missing page is a finding.
- The INR buttons for a user without the right, texts that are only English, the cache of the specialties in `ViewSearchRefDocAjax`, and `add` of the batch bill and
  `RemovePaymentType` without a lock are listed, not repaired.
- The hospital bill seems to have no guard against a double click. Prove it with a test first; if it is true, it gets the guard, because it writes claims
  twice.
- Texts of a refusal use the `Locale` argument.

## Administration, preferences, appointments, schedule (`admin`)

- The 18 old preference pages are copies of the combined page `/provider/ViewProviderPreference` and go; 15 operations with a window of their own stay. Condition: one test for
  each setting shows that the combined page shows the stored value, stores it under the same name and can clear it. No redirect from the old addresses.
  A stored value that is not in its list any more stays visible and selected.
- `/provider/UserPreference` goes. Condition: nothing reads the `pref.…` values, REST and migrations included.
- `displaymode=day` and `=month` stay values of `/provider/providercontrol`; `providercontrol.jsp` goes. An unknown `displaymode` keeps its answer of today.
- Pages with GET and POST: the check has to show that a GET with form values changed nothing in the database, not only that it answers 200.
- Without a stored date for old chart entries the page shows "12 months", as the chart does.
- `/provider/ViewProviderColourErr`, `/provider/ViewProviderFaxErr`, `/Provider/showPersonal` go; `providerColourErr.jsp` stays.
- `addappointment.jsp` and `editappointment.jsp` come last, after the modules `demographic` and `bc-commn`. The new schedule is never merged with the old
  one.
- Controllers: `provider.web`: `ProviderPreferencesController`, `PreferenceWindowsController`, `LabPreferencesController`, `ProviderSignatureController`, `CppPreferencesController`,
  `DocumentDescriptionTemplateController`, `ProviderScheduleController` (the old schedule router); `admin.web`: `RoleController`, `ProviderRoleController`, `ScheduleGroupController`,
  `ClinicNumberController`, `ApiClientController`, `LookupListController`; `schedule.web`: `ScheduleTemplateController`, `SchedulePeriodController`, `ScheduleDateController`,
  `ScheduleHolidayController`; `appointment`: `AppointmentController`, `AppointmentGroupController`, `RepeatBookingController`, `AppointmentSearchController`; `decision`:
  `AnnualReviewController`, `AntenatalPlannerController`.

## Patients, exports, programs, reports, dashboards (`demographic`)

- A value of the parameter that only names the default is ignored, as before. The old address refuses only the values that chose another operation
  (`params = "method!=saveTickler"`); where every value chose one, `!method`.
- `/form/cdsUpload` keeps its address for the pieces of a file, with `operation=chunk` in the query, because two firewalls ask for exactly this. Begin, finish and abandon get
  addresses of their own. Any other `operation` there: first the contract number (409 "refresh required"), then 400. A test holds the form of the address.
- Both contract numbers of the CDS import are raised in the same commit as the addresses, and are checked before anything else on the two status addresses
  and on `/form/cdsUpload`.
- `status` of `dxResearchUpdate` is data. The waiting list of the programs gets six addresses, the search in the code systems three.
- The upload that throws the list away is repaired first.

## Prescriptions, messages, ticklers, preventions (`rx`)

- The retired editor stays with page, script, service and tests, only below `/rx/`. The old way of saving inside `RxWriteScriptController` goes, after a table that shows for each
  test of the old way which test of today's cards proves the same.
- Only `/rx/writeScript` stays; `/rx/WriteScript`, `/carlosrx/WriteScript` and `/carlosrx/writeScript` go. New names begin with a small letter like it:
  `/rx/writeScriptNewDrug`, `/rx/writeScriptSaveAllDrugs`, `/rx/writeScriptParseInstructions`, and the same below `/carlosrx`.
- Every firewall rule for `/rx/` names `/carlosrx/` as well.
- `addAllergy`, `addReaction`, `searchAllergy`, `deleteAllergy`, `addFavorite`, `updateFavorite`, `deleteFavorite` are the names that stay.
- Messenger: `/messenger/AddMember`, `/RemoveMember`, `/RemoveGroupMember`, `/DeleteGroup`, `/CreateGroup`, `/RenameGroup`. Vaccines: `/prevention/FindVaccines` and
  `/prevention/FindVaccineLots`.
- `ViewPreview2`: one address, GET for the page, POST for the question.
- `/prevention/AddPrevention` for a patient with a stored consent for the immunization registry saves and then answers 500: to be repaired here, with a test
  that uses the date class of the database.

## BC billing, contacts, pregnancy, episodes, clinic, sites (`bc-commn`)

- The kinds `billob` and `flu` and two aliases go, each with one line of reason. The four addresses of #6097 and #7207 stay, as second addresses of the handler that
  does the work.
- The 16 pregnancy operations that nothing dispatches to (#4694) move unchanged into `PregnancyFormService`, with their comment. They are neither revived nor
  dropped.
- Clinics find descriptions of codes that were erased by the old page with the query in `notes/bc-commn.md`. No migration.
- `/demographicSupport` becomes `/demographic/CountryAndProvinceCodes`, `/demographic/PhoneAndAddressHistory`, `/demographic/CheckForDuplicates`; `/PageMonitoringService` becomes `/PageMonitoringUpdate` and
  `/PageMonitoringCancel`.
- The controllers that publish themselves to the page (`ReceivePayment`, `ViewReceivePayment`, `BillingView`, `ViewBillingPreferences`) get view models.
- For the address and city of a site read #5067 first: if the stored value was meant, it stays.
- When a field name such as `episode.id` becomes flat, the links in `EctDisplayEpisodeController` and `EctDisplayPregnancyController` change in the same commit; the chart has links with
  the same names.
- Controllers: `drafts/group/bc-commn-groups.md`.

## Chart, encounter, measurements, consultations (`chart`)

- Everything that stores a note changes in ONE commit. `chain` and `ajax` stay values. The saving addresses refuse the old field before anything is stored,
  and the two old addresses refuse every `method`. One test for each form of the pages shows that no field `method` is left, one that the script's list of addresses and
  the handlers agree.
- `issueNoteSaveJson` goes with its tests. `/ArchiveView` is gone.
- `/encounter/SaveEncounter2` stays with one POST handler; `btnPressed` stays a value. Its removal is #5599.
- A change of a list of issues applies only to the rows that the user may change, matched by `renderedIssueIdentity`, never by position.
- `/encounter/oscarMeasurements/DeleteData` and `/encounter/Measurements` stay, their second names with a 2 are gone.
- Large classes are divided last, one commit for each group, code unchanged.

## Documents, forms, fax, e-mail, eForms, laboratory (`documents`)

- Four addresses that installed eForms use are frozen (`tables/frozen.tsv`). The old address keeps answering `method=display` by GET; any other value is 404.
- The three autosave scripts, their branch and tests go last, in a commit of their own, so that it can be taken back alone. If a clean-room check demands the
  files, only the branch goes.
- The three choices of the page for incoming documents: changed on the page they are stored; given in an address they count for this page alone, also behind the waiting pages,
  a page action and a filing. Prove it for each.
- Old page names that public eForms open and CARLOS never answered are not added in this work. The table stands in `differences/documents.md`; the owner decides.
- `CoverPage.jsp` of the fax is shared with the module `chart`.
- Clean-room records below `docs/security/cleanroom` are never changed; only lists that name living files follow a new name.

## Joining classes: who takes what

- `drafts/group/controller-table.tsv` is the agreed table, `drafts/group/controller-sentences.txt` has one sentence for each new controller. `tools/std/GROUPING.md` says what to
  watch. The table names old class, handler, new controller, new handler and address.
- Where the target exists already as a class with operations (`RxPharmacyController`, `InsideLabUploadController`, `FrmSelectController`, …), the one-page class goes into it with the module.
- Base classes that stay until their last subclass is converted: `ViewDocumentReadController` (documents), `AbstractPreventionGateController` (preventions),
  `BaseProviderViewGateController` (provider).
- Classes with an `@ExceptionHandler` or a page of their own for failures stay alone, because such a method answers for the whole class.
