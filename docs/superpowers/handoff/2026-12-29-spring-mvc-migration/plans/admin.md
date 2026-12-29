# Module `admin`: administration, preferences, appointments, schedule, planners, old schedule, scratch pad

Every operation that a request parameter chose gets its own address, HTTP method and declared right. `admin-operations.tsv` holds one row per operation: old address and parameter, the new address,
methods, right, firewall, callers. New address = old address + operation, in the same directory. This plan says how the work is divided, what is decided and where the traps are. Short paths: `jsp/…` = below
`src/main/webapp/WEB-INF/jsp/`. Line numbers are from the middle of December and may have moved a little.

**State:** the preference windows, `/provider/CppPreferences` and `/provider/UserPreference` are in `admin.patch` (its notes say what is still to be tested). Appointments, schedule, planners, the old
schedule router and the scratch pad are in the patch of `admin-2`. Everything else below is open.

## 1. Decisions
In the remarks of the table "answer 1" is decision 1 and "answer 2" is decision 2. The three rules for all modules that the remarks name: rule 1, an address without a default operation disappears (404); rule 2, the plain
save takes the old address when its name already says "save"; rule 5, a copy or alias of an address in use goes, a function of its own without a button stays and is listed.

1. The windows that repeat a setting of the combined page `/provider/ViewProviderPreference` go (done). No redirect from the old addresses: 404.
2. `/provider/UserPreference` goes (done). `/Provider/showPersonal` goes (open).
3. `/provider/providercontrol` is used from outside and in about 30 places with `displaymode=day|month`: both stay values of this address, the controller names one of the two pages itself, and `providercontrol.jsp` goes. An
   unknown `displaymode` keeps its answer of today. The old schedule stays beside `schedule/workspace`; the two are never merged.
4. The antenatal planner stays, although no page links to it. Its checklist editor always ends in 500: repaired while its save moves into a handler, a test that shows the 500 first.
5. Where a page has several operations, the plain save is the `action` of the form and the others get `formaction`, so Enter saves.
6. Addresses with a GET and a POST handler: a GET with form values only shows the form. The changed checks must show that it changed nothing in the database, not only that it answers 200.
7. `/appointment/appointmentrepeatbooking` goes into `/appointment/appointmenteditrepeatbooking`.
8. These old addresses have no operation of their own left and disappear: `/DocumentDescriptionTemplate`, `/admin/clinicNbrManage`, `/lookupListManagerAction`, `/admin/api/clientManage`, `/provider/providerSignatureStamp`,
   `/provider/ViewProviderPreferenceQuickLinks`. An address is removed only by such a decision, never because no caller was found.
9. `/schedule/DateSave` becomes the plain save, `Submit=Delete` gets `/schedule/DateDelete`.
10. Branches that nobody sends go with their tests: `issueAdmin` delete, cancel and list, lookup list `order`, signature stamp `check`, `HolidaySetting` Edit, and the values of `displaymode` whose pages have addresses of their own
    or do not exist. Service methods without a caller stay and are listed: `IssueAdminManager.removeIssueAdmin`, `LookupListManager.updateLookupListItemDisplayOrder`.
11. Rights stay exactly as they are. Repairs of up to about 20 lines in code that changes anyway are made with a test and written down; the rest is listed.
12. `addappointment.jsp` and `editappointment.jsp` come last, because the demographic and the shared pages change them too.

## 2. Classes
A controller is a feature. The operations go to the controller of their feature; one-page classes of the same feature join it.

| Controller (package) | Takes in |
|---|---|
| `ProviderPreferencesController` (`provider.web`) | quick links: `saveQuickLinks`, work of `providerPreferenceQuickLinksAction.jsp` |
| `ProviderSignatureController` (`provider.web`) | `ProEditSignature`, `ProviderSignatureStamp`; reading and writing the image goes into a service |
| `ScheduleGroupController` (`provider.web`) | `AdminNewGroup`, `GroupNoAcl` |
| `ClinicNumberController`, `LabKeyController` (`admin.web`) | `ClinicNbrManage`; `ViewKeygenCreateKey` |
| `RoleController` (`admin.web`) | `ProviderAddRole`, `ProviderPrivilege` |
| `ProviderRoleController` (`admin.web`) | stays alone; `OneIdProviderChangeInterceptor` knows it by class |
| `ApiClientController` (`admin.web`) | `ClientManage`, `ViewApiClients` |
| `LogReportController` (`admin.web`) | `ViewOscarLogging` as `showServerLog` |
| `LookupListController` | `LookupListManager` and the three lookup list pages |
| `ManageFlowsheetsController` | `ManageFlowsheetsUpload` |
| `DocumentDescriptionTemplateController` | `DisplayDocumentDescriptionTemplate` as `show` |
| one class each | billing settings, chart display settings, lab display settings, help link (`HelpLinkController`, now `ResourceBaseUrl`), `UnLock`, `FixRolesOnNotes`, `DemographicMergeRecord`, `UpdateDemographicProvider`, `ProviderTemplate`, `ClinicMessage`, `IssueAdmin` |

`ViewUpdateDrugrefController` belongs to the prescription module.

What the open classes of the administration need:
- **UnLock:** GET shows, `POST /admin/UnLockAccount` unlocks; any of `_admin`, `_admin.userAdmin`, `_admin.unlockAccount`; with `login_lock=true` the account has to be in the own sites.
- **ProviderTemplate:** `_newCasemgmt.templates` w for everything; `/admin/ProviderTemplate` GET, `…Edit` GET and POST, `…Save`, `…Delete` POST. Save writes over a template of the same name; the audit rows (`encounterTemplate`, name) stay. The texts of
  the results are fixed English and the errors are caught and logged only: use the page messages and let the exception go.
- **ClinicMessage:** any of `_admin`, `_admin.systemMessage`; nested names `clinicMessage.*` become flat, the page with them. **IssueAdmin:** any of `_admin`, `_admin.issueEditor`; `list()` also answers errors; `caisiRoles` is set at seven exits.
- **ProviderRole:** the operation is the presence of `submit`, `buttonUpdate` or `buttonSetPrimaryRole`, more than one is 400; the writes are Java code in `providerRole.jsp`. **ProviderAddRole:** writes in `providerAddRole.jsp:82-143`,
  `action` = `add` + name or `edit` + old name.
- **ClientManage, ClinicNbrManage:** JSON; they use the two-argument method of `CarlosMethodSecurity`, which goes with them.
- **ManageFlowsheets:** a failure is only logged (:110-112). **DocumentDescriptionTemplate:** six operations, JSON; the right depends on the owner and stays in `DocumentDescriptionTemplateAccess`.
- **ProviderSignatureStamp:** JSON `{"success","error","imageUrl"}` with `nosniff`; PNG, JPEG or GIF up to 2 MB, the stamp up to 512 KB and 1000×400 pixels; file `consult_sig_<number>.png` in the eForm image directory.
- **Quick links:** `ProviderPreferencesUIBean.allowedQuickLink`, `quickLinkFits`, `addQuickLink`, `removeQuickLink`; a refusal is 400 through `RefusalNotice`; addresses `/provider/ProviderPreferenceQuickLinkAdd` and `…Remove`.
- `BaseProviderViewGateController` can go when the quick links have left it.
- `providerupdate.jsp`, `providerupdatepreference.jsp`, `provideraddarecord.jsp`, `adminsavemygroup.jsp` and `securityupdate.jsp` still check the HTTP method although their handlers take POST only: the check goes when the page is touched.

**Appointments.** No operation class is divided; what moves is work out of pages.
- `ViewAppointmentSelfPost`: the presence of `groupappt` means "write"; then the page itself writes inside the claim of its form token. Group page: add (`appointmentgrouprecords.jsp:94-201`), update, cancel, delete (:203-385,
  one transaction) → a new `AppointmentGroupService` with four methods. Repeat page: `RecurringAppointmentService.apply(user, map, programId)` reads `groupappt` from the map → an argument that names the operation, and a form
  record.
- `AppointmentUpdateRecord`: plain update, `CancelRecord`, `NoShowRecord`; one private method, the version check (409) and `alreadyStored` :233 are the same for all three. `AppointmentAddRecord`: one operation.
- `AppointmentStatus` (`dispatch`): list, edit, save, reset, switch on/off. `AppointmentType` (`oper`): list, edit, save, delete; per-request list `activeSites` becomes a local value; the number is called `id` or `no`.
- `ViewAppointment`: the search page and its results (`appointmentsearchResults`).

**Schedule** (all `_admin.schedule` w, `DateSave` `_appointment` w; all also check the site of the provider). `EditTemplate` (writes in the page :71-107), `HolidaySetting` (:84-125), `TemplateApplying` (delete :193-260),
`CreateDate` (apply :114-195): the scriptlets move into `ScheduleTemplateService` and a new service for holidays and periods, unchanged. `TemplateCodeSetting` and `DateSave` work in the controller already. The session object
`ScheduleCalendarCache` stays.

**Old schedule router** `ViewProviderControl`: decided, see section 1. The refusal page of its own and the redirect to the new schedule stay; the request attributes `providerAddStatusHttpStatus`/`providerAddStatusRedirectTarget` go.

**Administration.** The operations of the old classes (the table above says which controller takes them in); one small handler per operation, one private method per shared answer:
- `IssueAdmin` (show list, edit, save), `ClinicMessage` (list, edit, save, expire, delete), `LookupListManager`, `ClinicNbrManage`, `ClientManage` (JSON, five), `ManageFlowsheets` (switch on, off), `AdminNewGroup`,
  `UpdateDemographicProvider` (four roles over one service; the numbered fields `oldcust5` … become `oldcust`, `newcust`), `DocumentDescriptionTemplate` (six, JSON; right per owner stays in `DocumentDescriptionTemplateAccess`),
  `LogReport`.
- Writes that are Java code in the page and move into a service, unchanged, one commit each: `ProviderRole` (add, delete, update, primary role), `ProviderAddRole`, `GroupNoAcl` (`groupnoacl.jsp:66-88`), `ResourceBaseUrl`
  (:99-136), `ViewKeygenCreateKey` (`createKey.jsp:52-120`), `BillingSettings` (:87-138), `FixRolesOnNotes`. `ProviderPrivilege` and `UnLock` have their service or their few lines in the class already.
- `EchartDisplaySettings`, `LabDisplaySettings`: showing and saving build the same model → one private method. `ProviderTemplate`: the word is compared without case and spaces; the page's words go.

**Planners.** `ViewDecision`: six addresses with one check. The saves are in the pages (`annualreviewplanner.jsp:113-137`, `antenatalplanner.jsp:87-106`, `obarchecklistedit_99_12.jsp:78-102`) → handlers over the existing classes
in `decision`. `AnnualReviewEditor` is the base class of the two savers (`SaveAnnualReviewChecklist`, `SaveAnnualReviewRisk`): one class with four handlers.

**Scratch pad.** `Scratch` (296): the page reads its data itself → model; save stays `POST /Scratch`; show version, list versions, delete version get addresses. 401 as JSON without a session stays.

## 3. Addresses and parameters made from parts
- **Scripts:** `js/providerSignatureStamp.js:3,142,162-192` (method in the body), `js/providerPreferences.js:64-69` (one hidden form with a field NAMED `action`, `providerpreference.jsp:1659`): addresses from data attributes.
  Both scripts have integrity hashes in `providerpreference.jsp:1715,1747` → `scripts/chart-script-integrity.js`. `js/clinic-nbr-manage.js:91,119,154` (one `data-endpoint`, the method in the body).
- **Old schedule:** `postViaForm` (`schedulePage.js.jsp:795`), `updateApptStatus` (:846), `postViaFormPopup` (`appointmentprovideradminmonth.jsp:396-412`) cut an address into form fields; callers
  `appointmentprovideradminday.jsp:531,1394,2091`, month :412, :433, `receptionistfindprovider.jsp:131-141` → the two existing addresses. Router links built from parts (`schedulePage.js.jsp:278-283`, day :574, :3003,
  `ScheduleWeekLink:157`, `ScheduleViewRoute:62`) stay.
- **Appointments:** the buttons of both forms have a `formaction` already and write `displaymode` as well (`addappointment.jsp:352,969,1288,1516,1522`, `editappointment.jsp:469,482,1116,1472-1487,1504,1507`). Only the patient
  search reads it (it gets an address of its own in the demographic module), and `addappointment.jsp:334` in the browser → `event.submitter`; then the hidden fields `displaymode`, `dboperation` (:1189, :1467,
  `editappointment.jsp:912,1425`) and `buttoncancel` (:913) go. `editappointment.jsp:463-485` (cancel, no show), :414, :1504, :1507 and `addappointment.jsp:502` set the address by script. Group and repeat pages write `groupappt`
  per button → `formaction`; they copy all parameters except a list (`appointmentgrouprecords.jsp:572`, `appointmenteditrepeatbooking.jsp:348`): the list keeps the old names. `appointmentstatussetting.jsp:136-140` builds a link
  in Java.
- **Schedule settings:** `dboperation` written by script: `scheduleedittemplate.jsp:143,197,296,305`, `scheduleholidaysetting.jsp:174-190`, `scheduletemplatecodesetting.jsp:224,227`, `scheduletemplateapplying.jsp:341-375`,
  `scheduledatepopup.jsp:220,225` (`Submit`). `scheduletemplatesetting.jsp:108,132` and `scheduletemplateapplying.jsp:334,411,416` build GET addresses. `schedulecreatedate.jsp:234-237` is called from other windows (`opener`).
- **Administration:** `billingSettings.jsp:287`, `labDisplaySettings.jsp:83,117`, `providertemplate.jsp:121-157` (a hidden field and a button with the same name), `manageFlowsheets.jsp:94-98`, `lookUpLists/index.jsp:80-84`,
  `api/clients.jsp:86-185`, `groupnoacl.jsp:103-111`, `providerRole.jsp:490` (`elements.submit[0]`), `displayDocumentDescriptionTemplate.jsp:125-277`, `incomingDocs.jsp:934-935`, `scratch/index.jsp:260,275-277`,
  `scratch/version.jsp:210-215`, `createKey.jsp:176` (`action=''`).
- **Lists of windows:** `Oscar.js:46-56` and `js/schedule-workspace/workspace-sync.js:53` recognise pages that must open as a window by the end of the address (`addappointment`, `editappointment`, `appointmentsearch`, `Scratch`,
  `ViewProviderPreference`). None of the new addresses is opened through them (`ScratchShowVersion` uses `window.open`, `appointmentsearchResults` stays in its window), so nothing has to be added.
- **Browser checks that recognise a request by the end of its address or its body:** document-description-templates :41,215,265; provider-preferences :92,105; admin-issue-editor-save :36; scratchpad-workflow :14-16;
  admin-api-keygen :31-36,347,368; oauth-token-lifecycle :161; login-oauth-session :328-366 (own small server); appointment-group-copy-cut :52; appointment-lifecycle :698; schedule-template-crud :145,245,284,294;
  provider-signature-contact :119,183,206; my-groups :235,253; admin-audit-log :167; `scripts/lib/mutation-families.js:97,141,171`.

## 4. What programs cannot convert
- **Entities, nested names:** `ClinicMessageController` (`clinicMessage.*`), `IssueAdminController` (`IssueAdminFormDto`). Both get flat names, their pages change with them.
- **Beans that stay beans:** `AppointmentStatusForm`, `AppointmentTypeForm` (the controller changes them); `ProEditSignatureController`: the getter turns null into `""`, but the save reads the field itself (:103, :105, :112), so
  null and `""` differ there.
- **Upload classes (2):** `ProviderSignatureStampController` (:438), `ManageFlowsheetsUploadController` (own refusal by message and redirect; its tests stay).
- **Base classes:** `BaseProviderViewGateController` (29 subclasses; hooks for the right, POST, own check, own refusal page) and `BaseProviderEncounterGateController` (2) → plain handlers, the refusal page becomes a small
  helper; `ViewAppointmentWriteController` (hook `afterPrivilegeGranted`, one subclass); `AnnualReviewEditorController` (section 2).
- **Controllers used by others:** `SessionHeartbeatController` (`answerIdle`, `PATH`) by `LoginFilter:339,562`, `UserActivityFilter:118,185` → class of its own; `ViewProviderControlController.mayOpenWorkspace` by
  `providerpreference.jsp:269-271` → `ScheduleViewRoute`; `ScheduleTemplateCodeSettingController.validColour`/`normalizedColour` by its page (:149-152); constants asked by pages: `ProviderPrivilege.MESSAGE_ATTRIBUTE`,
  `SecurityUpdate`, `AdminNewGroup.MEMBERS_DELETED_ATTRIBUTE`, `ProEditSignature.REFUSED_SIGNATURE`, `ViewClinicNbrManage` → model values. `OneIdProviderChangeInterceptor` recognises `ProviderUpdateController` and
  `ProviderRoleController` by class (:140, test :76,141-147): it must know the new handlers.
- **Undeclared answers** (`ReturnedOutcomesUnitTest:79-98`): `groupSaved` and `submissionRefused` of three pages of `ViewAppointmentSelfPost`, `eject` of `ProEditSignature`,
  `success` of `ViewStoreApptInSession` (never returned: the declarations go).
- **Rights that depend on the request**, stay in the handler with `@RequiresSignIn("…")`: `DisplayDocumentDescriptionTemplate`, `DocumentDescriptionTemplate`, `ProviderSignatureImage`, `ProviderSignatureStamp`,
  `ViewScheduleWorkspace` (site), `ScheduleDateFinal` and `ScheduleDisplayTemplate` (`_admin.schedule` w or `_appointment` r), `ViewProviderControl` (own refusal page), `ViewTabAlertsRefresh` (second right per tab). Two rights
  together: `ViewLabForwardingRules`, planner editors.
- **Request values in fields:** `LookupListManager`, `AppointmentStatus`, `AppointmentType`, `DocumentDescriptionTemplate`, `ProEditSignature`,
  `DisplayPersonalInfoAppointment`, `ProviderRxInteractionWarningLevel`.
- **Names that contain a value stay a map of the request:** `object$…`, `privilege$…`, `priority$…` (`providerPrivilege.jsp`), `one<i>`, `provider_no<i>` … (group page), `timecode<i>`, `sdate_<m>_<d>`, `cpp.*`,
  `data`+`provider_no<n>` (my groups).
- **Pages that are rendered inside a claim** (`FormSubmissionGuard`): `ProviderAddSubmission`, `AppointmentGroupSubmission`; the claim moves to the service call.
- **Writes in pages that have no parameter to choose** (stay where they are unless the class changes anyway): `provideraddarecord`, `providerupdate`, `securityaddsecurity`, `adminsavemygroup`, `providersavemygroup`,
  `providersavedemographicaccessory`, `providerupdatepassword`, `provideraddstatus`, `appointmentaddrecordcard`, `appointmentaddrecordprint`, `updateMatchingProfessionalSpecialist`.
- **Tests that name classes or read their source:** `MutatorActionGetRejectionContractUnitTest` (about 40 lines between :287 and :1876), `Consolidated3043FieldShimRegressionUnitTest:64-83,186`,
  `FormSubmissionGuardWiringRegressionTest:58,93-139`, `AppointmentJspRoutingTest:65-123,204`, `ScheduleControllersTest:125-284,519,819-851`, `HttpMethodGuardFilterUnitTest:334,670-737,1449-1547,1646-1650`,
  `scripts/mutator-get-rejection-live.test.js:45,47`, `scripts/coverage/floors/**`.

## 5. Addresses that nothing reaches
- **Functions of their own, stay, listed for #7034:**
  - Default document queue (`viewDefaultDocumentQueue`, `saveDefaultDocumentQueue`): not on the combined page; nothing reads the stored value except the service that writes it (`ProviderDocumentQueueService:92-97`).
  - Antenatal planner: `/decision/antenatal/antenatalplanner`, `antenatalplannerprint`, `obarriskedit_99_12`, `obarchecklistedit_99_12`, `SaveAntenatalRiskConfig`; every link is commented out (`formbcarpg1.jsp:2189`,
    `formbcarpg2.jsp:1005,2416`, `formbcar2007pg1.jsp:2561` and others).
  - Cards: `/appointment/appointmentaddrecordcard`, `/appointment/appointmentaddrecordprint`. `/provider/SaveDemographicAccessory`, `/provider/ViewProviderEncounterSingle` and `…Print`.
  - `/admin/ViewLookupListsIndex`, `…LookupList`, `…ManageLookupLists`; `/calendar/oscarCalendarPopup` (since #7238); `/provider/ViewChangePassword`, `ViewMainMenu` (its page is only included),
    `ViewPreferenceAction` with `ViewProviderDefaultDxCode`, `ViewFormALPHAprint` with `…print1` (the pairs only name each other).
  - `/provider/ViewAppointmentAdminDay`, `…Month`: the two sheets without the router; only tests and check scripts name them.
- **The old administration page** `/admin/ViewAdmin` opens only by Alt+A in the month sheet (`appointmentprovideradminmonth.jsp:1025`). `/admin/ViewAdminBackupDownload` and `/admin/ViewOscarLogging` are linked only from there.

## 6. Defects

**To repair with the class** (test first, one line in the list of repairs each):
- `scheduletemplatecodesetting.jsp:206-218`: for a new code four radio buttons are `checked`; the browser takes the last one, "on call urgent". Right: "No".
- `scheduleholidaysetting.jsp:287-298`: Enter in the name field posts an empty operation, nothing is saved and nothing is said. Solved by the `formaction` rule of section 1.
- `appointmentgrouprecords.jsp:390,397`: "Successful Addition" and "addition has failed" also after update, cancel and delete. Right: the texts `appointmentupdatearecord.msgUpdate…` and `appointmentdeletearecord.msgDelete…`,
  which exist in all five languages.
- `obarchecklistedit_99_12.jsp:76` reads the property `file_separator` that nobody sets: always 500; :96 glues the file name to `DOCUMENT_DIR` without a separator. Right: `AntenatalConfigLocation`.
- `annualreviewplanner.jsp:140`, `antenatalplanner.jsp:109,117`: 500 without `demographic_no` → 400. `annualreviewplanner.jsp:233` (lower Print button): the two values are part of an address and need `uriComponent`, as at :201.
- `appointmentprovideradminmonth.jsp:396-412`: the popup form posts every parameter twice and ignores the address it was given.
- `ManageFlowsheetsController:110-112`: a failure is only logged, the page says nothing.
- 500 for bad input: `SecurityUpdateController:162` (`b_ExpireSet`), `oscarCalendarPopup.jsp` (year, month, type), `appointmentsearch.jsp` (`numberOfResults`), `fixRolesOnNotes.jsp` (unknown role; also a stray `</h4>`),
  `adminbackupdownload.jsp` (`new File(backuppath)` stands before the check for null; `backup_path` not configured).
- The blank 200 for an unknown value of a parameter ends with the parameters.

**Found, not changed:**
- Rights: `_admin.securityLogReport` has no effect: both menu entries stand inside a block that needs `_admin` (`leftNav.jspf:827`, `admin.jsp:776`), and `LogReportController:113` asks for `_admin` or `_admin.reporting`. The
  schedule date popup opens with `_admin.schedule` w or `_appointment` w, its save needs `_appointment` w. `unLock.jsp` shows its button also to users whose request it then refuses.
- `hide_old_echart_link_in_appointment` is read by both schedules (`ScheduleWorkspaceSettingsLoader:47,124`, `appointmentprovideradminday.jsp:282`), but no page can change it, only the REST settings.
- `providerAddRole.jsp:84-95`: renaming a role changes only `secRole`; `secUserRole` and `secObjPrivilege` hold the old name, so the new name has no rights and the old one can no longer be chosen. Not proved.
- Without a transaction: `groupnoacl.jsp:66-88` (deletes all, then adds), billing settings, deleting a schedule period (`scheduletemplateapplying.jsp:219-255`).
- `scheduletemplateapplying.jsp:701`: the message about overlapping periods can never appear. `provideraddstatus.jsp` redirects to `/logout.htm` (one of about 30 pages).
- 405 without `Allow` in ten classes: solved by `@PostMapping`. `AppointmentStatusController` logs every call as a warning: goes down to debug when the class changes.
- Only English: `UnLockController`, `LogReportController`, `ProviderTemplateController`, `ProviderSignatureStampController` (refusals also answer 200), LotNr and `SecurityDelete` controllers, `RecurringAppointmentService`,
  `AnnualReviewEditor`, and texts in `appointmentstatussetting.jsp`, `appointmentsearch.jsp`, `providertemplate.jsp`, `groupnoacl.jsp`, `createKey.jsp`, `oscarLogging.jsp`, `admindisplaymygroup.jsp`.
- Three browser checks still look for the pages from before #7238 (read, not run): `admin-issue-editor`, `admin-issue-editor-save`, `admin-message-expiry-calendar`. The first two are rewritten with `IssueAdmin`, the third goes
  to the date field of today.

**Clean-up in classes that are touched:** `openTypePopup()` (`addappointment.jsp:565-574`, `editappointment.jsp:685-694`), `submit(form)` in `providerPrivilege.jsp`,
`checkInput()`/`go()` in `scheduleedittemplate.jsp`, `dboperation=lotnr_search_prevention` (`lotnraddrecord.jsp:85`, `lotnrsearchresults.jsp:122`; nobody reads it).

## 7. Draft of the settings pages (`drafts/admin/src`)
Written: `BillingSettingsController` with `BillingSettingsService`, `EchartDisplaySettingsController` with `EchartClinicSettingsPersister`, `LabDisplaySettingsController` with `LabPdfPreviewSettingsService`, `HelpLinkController` with
`HelpLinkService`, the four pages (`helpLink.jsp` replaces `resourcebaseurl.jsp`), `ClinicSettingsJspIntegrationTest`. Addresses: `/admin/BillingSettings`, `/admin/BillingSettingsSave` (British Columbia only: `@OnlyInProvince`),
`/admin/EchartDisplaySettings`, `…Save`, `/admin/LabDisplaySettings`, `…Save`, `/admin/ResourceBaseUrl`, `/admin/ResourceBaseUrlWebsiteSave`, `/admin/ResourceBaseUrlDetailsSave`.
- Decided: the two branches for a tab that stayed open across an upgrade (chart settings without layout, without the marker `calculatorSwitches`) go; an unknown calculator is 400 instead of being ignored. After saving the details of the help
  link the web site box shows the default of `carlos.properties`, not the deleted address.
- Missing tests: `LabPdfPreviewSettingsServiceUnitTest` (new constructor; three attempts after a write conflict, none after a lock timeout; the retry cases move here from `LabDisplaySettingsControllerUnitTest`), `HelpLinkServiceUnitTest`,
  `BillingSettingsServiceUnitTest`, `EchartClinicSettingsPersisterUnitTest` (new signature; Ocean, then layout, then calculators), `EchartCalculatorsJspIntegrationTest:61,213-250` through the controller. The old tests of the three controllers are replaced
  case by case.
- Other places: `ClinicalProseWafExclusionRegressionTest:255`, `JspJavaScriptEncodingRegressionTest:262-277`, `LabDisplayJspRegressionTest:60-75`, `Consolidated3043FieldShimRegressionUnitTest:64,80`, `AdministrationNavigationRegressionTest:177`,
  `scripts/ocean-display-settings-…`, `chart-script-integrity.js:17`, `lab-embedded-pdf-…:394,411`, `admin-sites-clinic-numbers-…:98-118,160-164`, `xss-issue-3056-encoding.test.js` (case #2773), `toastui-telemetry.test.js:33`,
  `check-clinical-policy.py:1163`, `docs/I18N-STANDARDS.md`, the coverage floors of the renamed classes.

## 8. Firewall rules that must name the new addresses
Proven with the real engine: with these lines each operation is treated at its new address as at the old one. 900 = `REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf`, 901 = `REQUEST-901-FORM-PROSE-EXCLUSIONS-BEFORE-CRS.conf`. Rules 1087, 1169,
1338 and 1328 are done. The buttons "cancel" and "no show" of an appointment and "delete" of the recall window send the whole form, so their addresses stand in the rules too. `ClinicalProseWafExclusionRegressionTest`
(`shouldChainOnTemplateOperation_forProviderTemplateRules`, `assertOperationKeyedRule`) and the table `special` of `scripts/waf/check-clinical-policy.py` change with rules 1142 and 1183.

**1080** (900:649; signatureData)
```
SecRule REQUEST_URI "@rx ^/carlos/provider/providerSignatureStampSaveDrawn(?:[;?]|$)" \
```

**1126** (900:1922; location, notes, reason, resources)
```
SecRule REQUEST_URI "@rx ^/carlos/appointment/(?:UpdateRecord|CancelRecord|NoShowRecord)(?:[;?]|$)" \
```

**1130** (900:2042; location, notes, reason, resources)
```
SecRule REQUEST_URI "@rx ^/carlos/appointment/(?:appointmentgrouprecords|appointmentgrouprecordsAdd|appointmentgrouprecordsUpdate|appointmentgrouprecordsCancel|appointmentgrouprecordsDelete)(?:[;?]|$)" \
```

**1142** (900:2308; value); the conditions on `dboperation` go, the address says it now
```
SecRule REQUEST_URI "@rx ^/carlos/admin/(?:ProviderTemplateSave|ProviderTemplateDelete)(?:[;?]|$)" \
    "id:1142,phase:1,pass,nolog,chain"
    SecRule REQUEST_METHOD "@streq POST" \
        (the ctl actions stay)
```

**1183** (900:2329; name); the conditions on `dboperation` go, the address says it now
```
SecRule REQUEST_URI "@rx ^/carlos/admin/(?:ProviderTemplateEdit|ProviderTemplateSave|ProviderTemplateDelete)(?:[;?]|$)" \
    "id:1183,phase:1,pass,nolog,chain"
    SecRule REQUEST_METHOD "@streq POST" \
        (the ctl actions stay)
```

**1156** (900:2595; location, notes, reason, resources): the whole rule goes with its comment, its address is gone.

**1157** (900:2625; location, notes, reason, resources)
```
SecRule REQUEST_URI "@rx ^/carlos/appointment/(?:appointmenteditrepeatbooking|appointmenteditrepeatbookingAdd|appointmenteditrepeatbookingUpdate|appointmenteditrepeatbookingCancel|appointmenteditrepeatbookingDelete)(?:[;?]|$)" \
```

**1171** (900:2895; notes, reason)
```
SecRule REQUEST_URI "@rx ^/carlos/appointment/appointmentTypeSave(?:[;?]|$)" \
```

**1172** (900:2913; invoice_custom_clinic_info)
```
SecRule REQUEST_URI "@rx ^/carlos/admin/BillingSettingsSave(?:[;?]|$)" \
```

**1174** (900:2938; description)
```
SecRule REQUEST_URI "@rx ^/carlos/(?:DocumentDescriptionTemplateAdd|DocumentDescriptionTemplateUpdate)(?:[;?]|$)" \
```

**1177** (900:2975; holiday_name)
```
SecRule REQUEST_URI "@rx ^/carlos/schedule/HolidaySettingSave(?:[;?]|$)" \
```

**1179** (900:2999; description)
```
SecRule REQUEST_URI "@rx ^/carlos/schedule/(?:TemplateCodeSettingSave|TemplateCodeSettingDelete)(?:[;?]|$)" \
```

**1180** (900:3011; summary)
```
SecRule REQUEST_URI "@rx ^/carlos/schedule/(?:EditTemplate|EditTemplateSave|EditTemplateDelete)(?:[;?]|$)" \
```

**1099** (900:1278, one flat list for all POST routes with prose; only names, no groups inside):
add
```
appointment/CancelRecord|appointment/NoShowRecord|appointment/appointmentgrouprecordsAdd|appointment/appointmentgrouprecordsUpdate|appointment/appointmentgrouprecordsCancel|appointment/appointmentgrouprecordsDelete|admin/ProviderTemplateEdit|admin/ProviderTemplateSave|admin/ProviderTemplateDelete|appointment/appointmenteditrepeatbookingAdd|appointment/appointmenteditrepeatbookingUpdate|appointment/appointmenteditrepeatbookingCancel|appointment/appointmenteditrepeatbookingDelete|appointment/appointmentTypeSave|admin/BillingSettingsSave|DocumentDescriptionTemplateAdd|DocumentDescriptionTemplateUpdate|schedule/HolidaySettingSave|schedule/TemplateCodeSettingSave|schedule/TemplateCodeSettingDelete|schedule/EditTemplateSave|schedule/EditTemplateDelete
```
take out
```
admin/ProviderTemplate|appointment/appointmentrepeatbooking|appointment/appointmentTypeAction|admin/BillingSettings|DocumentDescriptionTemplate|schedule/HolidaySetting|schedule/TemplateCodeSetting
```

### Tests that still name the old addresses

- `ClinicalProseWafExclusionRegressionTest.java`: 208, 234, 255-256, 259, 262, 264, 271
- `check-clinical-policy.py`: 806, 1146, 1163-1164, 1166, 1169, 1171, 1187, 1350, 1583-1584

In `scripts/waf/check-clinical-policy.py`, `special` in `body_smuggling_targets` (names a field for a route of 1099): `admin/ProviderTemplate` goes (1142 and 1183 name the fields now).
`ClinicalProseWafExclusionRegressionTest`, line 412, holds the address, the phase and the conditions of 1087: phase 1, no condition on `method` any more.
