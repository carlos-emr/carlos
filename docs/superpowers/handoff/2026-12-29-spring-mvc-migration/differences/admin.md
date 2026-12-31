# admin: administration, preferences of a provider, schedule, appointments, planners

Form of `differences.md`. "Before" is the Struts version unless something else is said. Classes are named without `Controller`; pages lie below `src/main/webapp/WEB-INF/jsp`. The number in brackets is the row in
`docs/spring-mvc-migration.md`. Scratch pad, appointment statuses, appointment types and the calendar pop-up: `admin-2.md`.

**True for all entries.** An operation that a parameter chose has an address of its own (`src/test/resources/mvc/moved-operations.tsv`). The old address shows the page, refuses the old parameter with 400 and, unless the page itself is also reached by POST, a POST with 405, so a page that was open during
the update cannot look saved. After a successful write many of the pages come by a redirect, so a reload does not write again (Dnew-admin-1): quick links, clinic messages, issues, access to a schedule, roles and names of roles, flowsheets, change of the provider of patients, repair of roles on notes, appointment types, planners and their lists, members of a schedule group, deleting a period of the week setting. The others answer the write with the page itself, as before; a reload sends the same values again. A number that is missing or cannot be read is a 400; before, mostly the error
page with 500 (Dnew-admin-33). A write that fails leads to the error page with an incident number, unless the page had a word of its own for it before: text templates of the chart, scratch pad, default document queue, signature image, appointment types, flowsheets, repeats of an appointment and REST clients still say that nothing was saved. A missing right is the 403 page. The rights of the addresses are those of before.
**The recordings have not been compared yet.** The lines in `tables/later/admin.tsv` are written from the source.

## Preferences of a provider

- admin-1 Main preference page (`/provider/ViewProviderPreference`) [Dnew-admin-2, 3]. A stored value that is not in its list has an entry of its own; before, the first entry was selected, and saving anything else lost the value (health card province,
  consultation team, billing forms, favourite eForm group). Consultation team and workload form are lists. The states of the United States can be chosen as health card issuers. A cleared default quantity stays cleared. Without a stored age, or with one that has no value, the page
  shows twelve months for old notes, the value the chart uses. The address for prescriptions is stored without blanks at its ends; the window that had it before kept them. Test: `ProviderPreferenceSettingsJspIntegrationTest`, `ProviderPreferenceDxCodeJspIntegrationTest`.
- admin-2 The windows for one preference each (`PreferenceWindows`, `LabPreferences`) [Dnew-admin-4 to 7]. Printers: the boxes for printing without asking are stored; before, the setting could not be switched on. Document queue: the list opens with the
  stored queue; before with "None", so Submit without a choice removed it. A queue that cannot be stored: the form comes back with "has NOT been saved" and the typed name, before the sentence alone. Recall settings: a refused form keeps what was typed; Delete works when the chosen colleague has left; an empty form
  says "not saved". Each window is itself the answer to its "Save" and says "saved"; a reload stores the same values again, as before. The lists of colleagues have active providers only. Drug list: the label is "Inactive", before "Expired". `/EditPrinter` and `/setProviderColour` with values by GET only show the page; HEAD of `/EditPrinter` is 200.
  Filing window without the right: the 403 page, before a redirect. The settings of one window are stored together: when one of them cannot be stored, all stay as they were; before, those stored first remained. Test: `ProviderSettingsPersisterIntegrationTest`, `PreferenceWindowsControllerUnitTest`, `PreferenceWindowsJspIntegrationTest`, `LabPreferencesControllerUnitTest`, `LabPreferencesJspIntegrationTest`, `SelectableProviderLoaderUnitTest`.
- admin-3 Chart summary (`/provider/CppPreferences`, save `/provider/CppPreferencesSave`). The labels are in the language of the browser. The audit row has the login number as well. All settings are stored together, or none. Test: `CppPreferencesControllerUnitTest`, `CppPreferencesJspIntegrationTest`.
- admin-4 Own signature (`ProviderSignature`) [Dnew-admin-8]. When the picture cannot be deleted the page says "Delete failed" and the preference stays; before it said "deleted", and the picture stayed in use. Preference and file change together. A picture without a
  preference is deleted too. A damaged picture: "Invalid image file". A picture that cannot be converted to PNG: "Upload failed", and the old one stays. A missing right is the 403 page, before JSON. `/provider/ViewEditSignature` answers GET only. Test: `ProviderSignatureControllerUnitTest`, `ProviderSignatureStampServiceUnitTest`,
  `ProviderTextSignatureServiceUnitTest`, `ProviderSignatureJspIntegrationTest`.
- admin-5 Quick links of the appointment screen (`/provider/ProviderPreferenceQuickLink{Add,Remove}`) [Dnew-admin-9]. A link stored without a name can be removed. No name or address: 400. Test: `AppointmentQuickLinkServiceUnitTest`, `ProviderPreferencesControllerUnitTest`.
- admin-6 Descriptions of documents (`DocumentDescriptionTemplate`). The page answers GET only. A write answers 204; the JSON has `id`, `docType`, `descriptionShortcut` and `description` only. An entry that does not exist, and the id `-1`: 404.
  A missing right: the 403 page. Test: `DocumentDescriptionTemplateControllerUnitTest`, `DocumentDescriptionTemplateControllerIntegrationTest`, `DocumentDescriptionTemplateJspIntegrationTest`.

## Schedule and appointments

- admin-7 Template codes [Dnew-admin-10]. A new code starts with "No" for the booking limit. Before, four of the buttons were checked and the browser took the last one. Delete works in every language. Enter does nothing, as before (`scripts/enter-key-forms.test.js`). An unreadable step of time: 400.
  Test: `ScheduleTemplateCodeSettingControllerUnitTest`, `ScheduleTemplateCodeSettingJspIntegrationTest`.
- admin-8 Day templates [Dnew-admin-11, 12, 39]. "Edit" with nothing chosen shows the empty form, before the error page. A template without a name is refused with a message; before, it was stored without one, or as "P:". A template is replaced in one transaction. The list of steps shows the step of the opened template. Letters outside ASCII stay in the code.
  Enter does nothing, as before. Test: `ScheduleEditTemplateControllerUnitTest`, `ScheduleDayTemplateServiceUnitTest`, `ScheduleEditTemplateJspIntegrationTest`.
- admin-9 Holidays. The calendar reads the stored holidays each time, before a copy in the session, which did not show what a colleague had entered. An unreadable date or a blank name: 400. Enter saves. Test: `ScheduleHolidaySettingControllerUnitTest`, `ScheduleHolidaySettingJspIntegrationTest`.
- admin-10 Week setting, its calendar and one date of a schedule [Dnew-admin-16, 40]. The two weeks of an alternating schedule are counted from the week in which it starts; before, by the number of the week in the year, so that they changed places at the New Year after a week 53 (2022/23, 2028/29, 2033/34). Days that are stored already stay as they are; a period that began before 2023 and is saved again gets its weeks as they were at its start. Enter in the window of one date saves. Deleting a period and storing one are one transaction each. Dates that do not exist, a missing date or provider, and an end before the start: 400, nothing is stored; before 500 or another date.
  `/schedule/CreateDate` by GET shows a month of the open calendar and never writes, by POST always applies the setting. Names in the calendar are encoded. `DatePopup`, `DisplayTemplate`, `DateFinal`, `FlipView`, `TemplateSetting` and
  `TemplateApplying` answer GET only. Test: `ScheduleCreateDateControllerUnitTest`, `ScheduleTemplateApplyingControllerUnitTest`, `ScheduleDateSaveControllerUnitTest`, `ScheduleDatePopupControllerUnitTest`, `ScheduleCalendarJspIntegrationTest`, `RscheduleBeanUnitTest`,
  `ScheduleDateOverrideServiceIntegrationTest`.
- admin-11 Booking for a group and in repeats [Dnew-admin-13 to 15, 38]. The window says what was done; before it said after an update, a cancellation and a deletion too that an appointment was added, and in Portuguese that a deletion had failed.
  "Cancel" and "Delete" with a ticked provider who has no appointment at that time change those of the others; before, "Cancel" was a 500, and nothing was changed if the first ticked provider had none. An appointment without a reason
  code, or in a session without a program, is stored without one; before 500. The list shows each appointment that takes a minute of the time; before, one that began later in it was missing, and the provider looked free. A cancelled one is listed as before.
  Enter in a field sends nothing; before, neither did the page of a group, and on the page for repeats the request was refused. Who may write but not change appointments and opens the repeats of
  a stored appointment gets the 403 page. An unreadable date or time: 400. Times are shown without seconds. Test: `AppointmentGroupServiceUnitTest`, `AppointmentGroupControllerUnitTest`, `RepeatBookingControllerUnitTest`,
  `RecurringAppointmentServiceIntegrationTest`, `AppointmentRepeatAndGroupJspIntegrationTest`, `AppointmentGroupSlotLoaderIntegrationTest`, `scripts/enter-key-forms.test.js`.
- admin-12 Card and receipt of an appointment [Dnew-admin-34]. GET only. An appointment that is not stored: 404 on the card, before 500. A patient number that is no number: 400 on the form of an appointment and when booking with a card. The logo has the address
  `GET /appointment/ClinicLogo`; the old address in the servlet for pictures still answers. Test: `AppointmentCardControllerUnitTest`, `AppointmentCardLogoJspIntegrationTest`, `ViewEditAppointmentWriteControllerUnitTest`.
- admin-13 Search for a free time. The result has the address `/appointment/appointmentsearchResults`. A value that no list of the window offers: 400, before 500. Test: `AppointmentSearchControllerUnitTest`, `AppointmentSearchJspIntegrationTest`.
- admin-14 Month sheet, choice of a group [Dnew-admin-17, 41]. Without a year or a month the sheet shows the current month, before 500. A group name with `&` or `%` is chosen and stored; before, the choice was lost without a word. Test: `scripts/schedule-month-group-choice.test.js`, `AppointmentMonthSheetJspIntegrationTest`.
- admin-15 The address of the schedule, `/provider/providercontrol` [Dnew-admin-18, 35]. `ProviderSchedule` names the sheet itself. A user who may read appointments but not the sheet of the day is led to the refusal page, before a blank page. Whoever gets the right to the schedule while signed in is led there as well, because the sheet asks the roles that the session got at login; before, the user was logged out at once. The page now says so and offers "Log Out". A sheet that fails
  leads to the error page. `displaymode=addstatus` and `updatepreference`: 400; the other old modes, which nothing used: 404. The status of an appointment is stored by `POST /provider/AddStatus`; a refusal has the general error page as its
  body, the status is the same. Test: `ProviderScheduleControllerUnitTest`, `AppointmentDaySheetJspIntegrationTest`.
- admin-16 Access Control of a schedule (`/admin/GroupNoAcl`) [Dnew-admin-19]. The restrictions of a schedule are replaced in one transaction. Before, all were removed and the new ones stored one by one; when one failed, the schedule was open to everyone.
  "Save" belongs to the schedule whose boxes are shown and appears only after one is chosen. Test: `GroupAccessRestrictionServiceIntegrationTest`, `GroupAccessControllerUnitTest`, `GroupAccessJspIntegrationTest`.

## Planners

- admin-17 Pregnancy planner and annual review planner [Dnew-admin-20 to 22]. "Save" leads back to the planner, "Save and Exit" closes the window. A missing patient number: 400, before 500. The editor of the checklist of the pregnancy planner opens
  and saves; before it was always a 500. A change of it is in the audit log. Behind the firewall of the package the four lists can be saved (rule 1343); before every save was refused. A list that is not stored in UTF-8 opens without "Save" and says why;
  before, one save lost its accents, or the editor was the error page. Test: `PlannerControllersUnitTest`, `PlannerPagesJspIntegrationTest`, `AntenatalChecklistConfigServiceUnitTest`; firewall: `scripts/waf/check-clinical-policy.py` (`planner-list-*`).

## Administration

- admin-18 Unlock Account [Dnew-admin-23]. The button is offered only to who may unlock. The results are in the language of the user. Test: `UnLockControllerUnitTest`, `UnLockControllerLockListIntegrationTest`, `UnLockJspIntegrationTest`.
- admin-19 Text templates of the chart. "Edit" without a template to choose shows the empty form. Enter in the name does nothing; before, the page came again without the text. The field `pattern`, which nothing checked, is gone. A template that could not be saved or deleted: the page says so, now in the language of the user, and keeps the typed name and text, before the text was lost. Test: `ProviderTemplateControllerUnitTest`, `ProviderTemplateJspIntegrationTest`.
- admin-20 Clinic messages and issues [Dnew-admin-24, 25]. A form sent twice stores one record; a form that was changed after it had been saved is refused with 409. After Save the list comes. The messages exist in all five languages. The values `delete`, `cancel` and
  `list` of `/issueAdmin?method=` had no caller and are gone. Test: `ClinicMessageControllerUnitTest`, `ClinicMessageJspIntegrationTest`, `IssueAdminControllerUnitTest`, `IssueAdminJspIntegrationTest`.
- admin-21 Clinic numbers and REST clients. The pages answer GET only. `nbr` is a number. An unknown client, also number 0 or a negative one: "Client not found", before "Invalid client identifier." for the last two. Test: `ClinicNumberControllerUnitTest`, `ApiClientControllerUnitTest`, `RestClientAndClinicNumberJspIntegrationTest`.
- admin-22 Lookup lists [Dnew-admin-26]. Every administrator sees the lists; before, the page was empty for one whose role also has an entry for `_admin.*`. Changing the order had no caller and is gone. A missing list name: 400. Test: `LookupListControllerUnitTest`,
  `LookupListManagerUnitTest`, `LookupListJspIntegrationTest`.
- admin-23 Roles of the providers (`/admin/ProviderRole`) [Dnew-admin-27, 28]. After a change the list comes back with its filter and at its place, as before. The primary role does not go to a role that was just deleted. "Add" pressed twice stores the role once; before two rows, of
  which one stayed with its rights when the role was deleted. A row that no longer exists: "is NOT updated" or "is NOT deleted", before 400. A row of another provider: 403, before 400. Test: `ProviderRoleControllerUnitTest`, `ProviderRoleUpdateServiceUnitTest`,
  `ProviderRolePrimaryRoleJspIntegrationTest`.
- admin-24 Names and rights of the roles. A new or changed name and its audit row are stored together. Each stored right is reported on a line of its own, in the language of the user. The English text for a name that cannot be saved has no tag any more, so "NOT" is no longer red. Test: `RoleControllerUnitTest`, `ProviderPrivilegeServiceUnitTest`, `RoleJspIntegrationTest`.
- admin-25 Manage Flowsheets [Dnew-admin-30]. When a flowsheet could not be switched on or off the list says so; before it came back as after a success. A refused upload shows the list with the reason, in the language of the user. Only the field `flowsheet_file` is
  read. Test: `ManageFlowsheetsControllerUnitTest`, `ManagedFlowsheetLoaderUnitTest`, `ManageFlowsheetsJspIntegrationTest`.
- admin-26 Settings of the clinic: laboratory display, chart display, billing, help link. A form for the chart without its layout, or an unknown calculator: 400, nothing is stored. After "Save" of the help details the box for the web site shows the value of
  `carlos.properties` again. Test: `ClinicSettingsControllersUnitTest`, `ClinicSettingsJspIntegrationTest`, `EchartCalculatorsJspIntegrationTest`.
- admin-27 Key Pair Creation. A key is created only by `POST /admin/KeygenCreateKey`. "Other" without a type is refused. The key file is the same. Test: `LabKeyControllerUnitTest`, `LabKeyPairServiceUnitTest`, `LabKeyJspIntegrationTest`.
- admin-28 Fix Roles in Notes. The repair is a POST. An unknown role: 400 with the text of the page, before 500. Test: `FixRolesOnNotesControllerUnitTest`, `FixRolesOnNotesJspIntegrationTest`.
- admin-29 Security log and server log (`LogReport`). When the providers cannot be read the form is the error page, before a form with an empty list. A message in the server log can no longer cut the page off. `/admin/ViewOscarLogging` answers GET only.
  Test: `LogReportControllerUnitTest`, `LogReportLoaderUnitTest`, `ServerLogLoaderUnitTest`, `LogReportJspIntegrationTest`.
- admin-30 Update Patient Provider [Dnew-admin-36]. Four addresses, for the most responsible provider, nurse, midwife and resident. The fields are `oldcust` and `newcust` in all four. Test: `UpdateDemographicProviderControllerUnitTest`,
  `DemographicProviderReassignmentServiceUnitTest`, `DemographicProviderReassignmentTransactionIntegrationTest`, `UpdateDemographicProviderJspIntegrationTest`.
- admin-31 Merge Patient Records, the search. The merged records are asked for with `mergedOnly=true`; `dboperation` has no effect. Empty `limit1` or `limit2`: the usual first page. Test: `DemographicMergeRecordControllerUnitTest`, `DemographicMergeRecordJspIntegrationTest`.
- admin-32 Database/Document Download [Dnew-admin-31, 32]. The page says why there are no files: no property `backup_path`, no such directory, or an empty one; before, the error page. A backup whose name has a blank or an accent can be downloaded; before 404. Only regular files
  are listed. `/servlet/BackupDownload` keeps its address: the right is asked before the name is looked at, a `backup_path` that is a file is a 404 (before 403), and without `backup_path` every name is a 503. Test: `BackupDownloadControllerUnitTest`,
  `BackupDownloadJspIntegrationTest`.
- admin-33 Roles of the providers and names of the roles [Dnew-admin-28, 42]. "Add" for a role that the provider holds, and "Update" into one of them, change nothing, and the page says so; before, "Add" was answered with "is added", and "Update" stored the role twice, so that it stayed
  when one row was deleted. The line with the result comes from the session. It is shown once, and an address with `done`, `role`, `provider` or `role_name` shows none. Test: `ProviderRoleControllerUnitTest`, `ProviderRoleUpdateServiceUnitTest`, `ProviderRolePrimaryRoleJspIntegrationTest`,
  `RoleControllerUnitTest`, `RoleJspIntegrationTest`.
- admin-34 An entry of a lookup list and a key pair of a lab program are stored once when the form is sent twice [Dnew-admin-43, 44]. The second request gets the answer of the first one, for a key pair the same file; other values with a used token: 409. After a download the button is off, and
  "Create another key pair" opens an empty form. Test: `LookupListControllerUnitTest`, `LabKeyControllerUnitTest`, `LabKeyPairServiceUnitTest`, `LabKeyPairServiceIntegrationTest`.
- admin-35 Codes of issues and names of REST clients [Dnew-admin-45]. Two administrators who save at the same moment wait for each other. Before, both could pass the check and store the same code or name. The lock is that of the roles (`lockRoleAdministration`) and comes before anything is read.
  Test: `IssueAdminControllerUnitTest`, `OAuthClientRegistrationServiceUnitTest`.
- admin-36 New rows in the audit log [Dnew-admin-46]: a new REST client (`OAuthClient.add`), a new key pair (`LabKeyPair.add`, never with a key), who may not open a schedule, before and after (`schedule access`), Fix Roles in Notes with the number of notes (`roles of chart notes`). The row and the
  change are stored together or not at all. The row of a downloaded backup names the file. Test: the service tests of admin-34 and admin-35, `GroupAccessRestrictionServiceIntegrationTest`, `FixRolesOnNotesControllerUnitTest`, `BackupDownloadControllerUnitTest`.
- admin-37 Pages that only read [Dnew-admin-47]. GET only, a POST is a 405: `/admin/ViewAdmin`, `ViewJobs`, `ViewJobTypes`, `ViewUsageReport`, `ViewEformReportTool`, `ViewAddQueue`, `ViewKeygenKeyManager`, `ViewProviderAddARecordHtm`, `ViewProviderSearchRecordsHtm`, `ViewProviderUpdateProvider`
  and `/PrinterList`. No page sent a POST there. The table `src/test/resources/mvc/page-routes.tsv` holds the methods.
- admin-38 Record of a provider and key manager [Dnew-admin-47]. A number of a site or a specialist that cannot be read is a 400, a lab program that does not exist a 404. In a clinic with several sites an update without `sites` is a 400; it would take all sites away. A post without `billcenter`
  leaves the billing centre as it is. A site without a range of numbers refuses the new record with a message; before, the error page. Test: `ProviderRecordUpdateUnitTest`, `ProviderRecordAddUnitTest`, `LabKeyControllerUnitTest`.

## Found, not changed

Read in the source, not run, unless an entry says so.

- The page for REST clients never shows the secret of a new client (finding 135, a question for the owner).
- The group page stores nothing when the first ticked provider has no appointment at that time.
- `search_otherappt` is asked with the start time twice.
- The page of the server log as a window of its own has a script error.
- Two administrators who save the restrictions of one schedule in the same moment can leave the restrictions of both; the table has no unique key.
- "Update Patient Provider" reads the patients and writes whole rows, so a change of such a patient in the same second can be lost.
- The month sheet without a date is a 500. The backup page also lists files whose extension the download refuses.
- Texts in English only: booking in repeats, the warning on the page of the roles, the scripts for document descriptions, the refusals of a signature picture, the pages for key pairs and the server log.

## Nothing reaches it

- `/appointment/appointmentaddrecordprint`, `/admin/ViewLookupLists*`, `/provider/SaveDemographicAccessory`, `/PrinterList`. No page of CARLOS leads to them. They stay as they are; whether something outside names them is not known.
- The entry for the backups is commented out in the menu (`leftNav.jspf`).

## Addresses that go

Who called them on the Struts version, from a search of the pages, scripts, configuration, tests and `docs/` of CARLOS and of the repositories for forms, form packages, `carlos-ctl` and the portal. No page outside the row itself, no eForm and no form package names one of them, so none keeps an answer.

| address | named by |
|---|---|
| `/EditAddress`, `/EditFaxNum`, `/EditPhoneNum` | only the form on its own page; `/EditAddress` also by the check `xss-issue-3056` |
| `/provider/UserPreference` | only its own page, a firewall rule, the check `xss-encoding` and a sentence in `docs/Password_System.md` |
| `/Provider/showPersonal` | `scripts/lib/authz-read-routes.js` |
| `/provider/ViewProviderColourErr`, `/provider/ViewProviderFaxErr` | nothing |
| `/provider/providerSignatureStamp?method=check` | a plan in `docs/fax-showdocument-implementation-plan.md`; no page or script calls it |
| operations of `/setProviderStaleDate` that have no window of their own | only their own windows `provider/set*.jsp`, to which no page led |


| address | what it did | why it goes | where its work is done now |
|---|---|---|---|
| `/provider/UserPreference` | a second preference page | nothing read what it stored | `/provider/ViewProviderPreference` |
| `/setProviderStaleDate`, `/setTicklerPreferences` | the windows for one setting, chosen by `method` | each window that is used has its address | `moved-operations.tsv`; the settings of the main page: `/provider/ViewProviderPreference` |
| `/EditAddress`, `/EditFaxNum`, `/EditPhoneNum`, `/provider/ViewProviderFaxErr`, `/provider/ViewProviderColourErr` | windows for one setting and their error pages | no page led to them | `/provider/ViewProviderPreference` |
| `/Provider/showPersonal` | personal data of the provider | no page led to it | `/provider/ViewProviderPreference` |
| `/provider/ViewProviderPreferenceQuickLinks` | added or removed a quick link | two operations | `/provider/ProviderPreferenceQuickLinkAdd`, `...Remove` |
| `/provider/providerSignatureStamp` | upload, drawing and deletion of the signature picture | three operations | `...Upload`, `...SaveDrawn`, `...Delete` |
| `/DocumentDescriptionTemplate` | six operations | each has its address | `moved-operations.tsv` |
| `/lookupListManagerAction` | five operations | each has its address; `order` had no caller | `/lookupListManager{All,Single,AddItem,RemoveItem}` |
| `/admin/clinicNbrManage`, `/admin/api/clientManage` | operations of the clinic numbers and REST clients | each has its address | `...Add`, `...Remove`; `...List`, `...ListTokens`, `...Add`, `...Delete`, `...RevokeToken` |
- admin-39 Saving the Preferences page [Dnew-admin-48]. All of it is stored in one transaction or nothing: the preference row, the settings, the contact numbers and the layout of the chart. The provider's row is locked first, so a save in a second window waits. A failure that is no
  mistake in the form gives the error page with its incident number; before, a text on the page of the save, with the earlier parts stored. A post that lacks the fields for the tickler window, the program default and "keep billing" leaves them as they are; before, it reset them. Test:
  `ProviderPreferenceSaveUnitTest`, `ProviderPreferenceSettingsJspIntegrationTest`, `scripts/preferences-saved.test.js`.
- admin-40 Reading the schedule, the Preferences page or the Ontario billing form stores no preference row [Dnew-admin-49]. A provider who has saved nothing sees the defaults (8 to 18 o'clock, 15 minutes). The first save adds the row. Test: `ProviderPreferencesControllerUnitTest`,
  `ProviderPreferenceSaveUnitTest`.
- admin-41 `/provider/ViewPreferenceAction` (default diagnostic code) refuses a code of more than four characters with 400 and says why; before, the error page of the database. An `eformId` that is not a number is a 400 for the whole form; before, it was left out. No page sends one.
  Test: `ProviderPreferencesControllerUnitTest`.
- admin-42 Administration, Search/Edit/Delete Groups: Delete posts to `/admin/AdminNewGroupDeleteMembers` [Dnew-admin-33]. `/admin/AdminNewGroup` only shows the form of a new group: with `submit` it answers 400, and 405 to a POST. The right is the same. Test: `ScheduleGroupControllerUnitTest`, `AdminGroupActionsTest`.
- admin-43 The sheets of day and month, the page of the ER clerk, the menu, the script and the tab numbers of the schedule, the two pages of one encounter, the two ALPHA pages, the window of the default diagnostic code and the picture of a signature answer only GET; before, also POST. No page posts there. The search for a provider keeps both, because the schedule posts it. Test: `SchedulePagesControllerUnitTest`, `EncounterPrintControllerUnitTest`.
- admin-44 `/saveWorkView` (Save View in the list of ticklers) stores all settings or none, and locks the provider first; before, each row was a write of its own, and two windows could add the same row twice. The level of the warnings about interactions is stored under the same lock. Test: `ProviderViewPersisterIntegrationTest`, `ProviderPreferenceSaveUnitTest`.
- admin-45 The log about a picture of a signature that could not be sent has the kind of the fault and its place, not its text. Test: `ProviderSignatureImageControllerUnitTest`.
- admin-46 The schedule workspace answers as before, with one exception: `/schedule/workspace/status` reads `appointmentNo` like every number of a form, so also with leading zeros; before, 400. The page sends none. Test: `ScheduleWorkspaceStatusControllerUnitTest`.
