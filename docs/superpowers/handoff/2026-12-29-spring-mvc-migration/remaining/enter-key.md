<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# What the Enter key does before and after the move to one address per operation

Read-only comparison of the source on both sides. Nothing was changed, built or started, and **no browser was run**: the
browser behaviour below is taken from the current source of Chromium and Firefox, not from a test.

Commits: pushed 9b8a4759cb..e2acf909cbe; from 858c09c435c: chart 504978c2411, rx 6b78ab1600d, admin 71f16ea2121,
BC 7f75c4971d3, demographics/reports 39ba62768b8, integration 8d30cf08a3b.
Paths are below `src/main/webapp/WEB-INF/jsp/`. Line numbers are those of the new page (head of its line).

**Status (1 January 2027):** All 9 Section A pages already carry Enter-key guards on HEAD (`onkeydown` blocking non-button `INPUT` Enter, or `onsubmit="return false;"` on `ticklerMain.jsp`). `rx/CopyFavorites2.jsp` and `carlosrx/CopyFavorites2.jsp` use a bare hidden submit button (`<button type="submit" hidden aria-hidden="true" tabindex="-1"></button>`) verified in headless Chrome so Enter triggers the default reload action instead of `saveFavoriteSharing`. Section B and full cross-browser checks remain open (note: avoid adding inline `onclick` handlers that trip `PageSourcePolicyUnitTest`).

## Two corrections to the brief

1. **Chrome and Edge do react to Enter on a checkbox or radio button.** If the form has a submit button, they press the
   first one that is enabled (`HTMLFormElement::SubmitImplicitly`). Only a form *without* a submit button stays quiet.
   So every page whose `type="button"` buttons became submit buttons now reacts to Enter on a box in **all** browsers.
   After a box is ticked with the mouse the focus stays on it, so the next Enter counts.
   They do the same in a list box (`multiple` or `size` > 1), and on macOS also in a drop-down. Firefox does neither.
2. **The group booking page has no text field.** The danger there is Enter on a checkbox (all browsers).

## The repair that fits nearly all rows

Make this the first element of the form (called **R** below):

    <button type="submit" hidden onclick="return false"></button>

Enter then presses a button that does nothing, from text fields, boxes and lists, in Chrome, Edge and Firefox. The visible
buttons work as before. A *disabled* first button is not enough: from a checkbox or a list Chrome skips it and presses the
next one. R was derived from the browser source and has not been tried; test it once in each browser.

## A. Dangerous: Enter now does something that is hard to take back

| # | Page:line, line | Before | After | Browsers | How serious | Smallest repair |
|---|---|---|---|---|---|---|
| 1 | `mcedt/mailbox/upload.jsp:48,76`, pushed (also in integration) | The boxes stood outside the form and the buttons were `type=button`: nothing | Enter on a ticked file presses "submit" (enabled by the tick): POST `/mcedt/uploadAndSubmitToMcedt`, `UploadController.send` uploads **and submits** all ticked files. No question | all | **High.** Claim files go to the Ministry; the files leave the outbox | R in the form at line 48 |
| 2 | `appointment/appointmenteditrepeatbooking.jsp:145,223`, admin | Form with `groupappt=''`. End date field (all) and radio buttons (Firefox): "Choose a recurring appointment action.", nothing stored. Chrome on a radio button: nothing | Presses "create": `/appointment/appointmenteditrepeatbookingAdd`, `RepeatBookingController.add` books the series with the values shown. Default: every day for one month. No question | all | **High.** Example: choose "Week", press Enter | R in the form at line 145 |
| 3 | `appointment/appointmentgrouprecords.jsp:134,236,249`, admin (known) | No submit button, no text field: nothing | Enter on a box. Stored appointment: "Group Update" first, `AppointmentGroupService.update` removes the group's appointments and books the ticked ones again. New appointment: "Add Group Appointment" books for all ticked providers. No question | all | **High** | R in the form at line 134 |
| 4 | `billing/CA/ON/batchBilling.jsp:90,199`, pushed | No submit button, one text field. Date field (all) and boxes (Firefox) **already** billed the ticked rows: `BatchBill2Action` without `method` but with `bill` runs `doBatchBill()`. Chrome/Edge on a box: nothing | "Generate" is the first submit button: `BatchBillGenerate` bills all ticked rows. No question | new: Chrome, Edge on a box; old in the other cases | **High**, partly an old fault | R in the form at line 90 (also ends the old fault) |
| 5 | `tickler/ticklerMain.jsp:1042`, rx (known) | `DbTicklerMain` without `submit_form` sets status Active: no change in the active list; in the completed list it made ticked ticklers active again | `CompleteTicklers` completes all ticked ticklers. The page's own check "changed by someone else" is skipped too, because it hangs on `form.submit()`. Deleted ticklers are refused by the server | Firefox only (no submit button, one search field). The search field itself is safe: DataTables stops Enter there | **High** in Firefox: tasks vanish from the list | R in the form at line 1042 |
| 6 | `schedule/scheduletemplatecodesetting.jsp:99,159`, admin | Five text fields, no submit button: nothing | Presses Save. The focus starts in "Code". Type the letter of an existing code, press Enter: `TemplateCodeSettingSave` **replaces its description, length and colour with the empty fields** and resets its limit | all | **Medium.** Lost clinic setting; easy to do, since "type a code, Enter" looks like a search | R; or refuse a save of a code that exists but was not opened |
| 7 | `schedule/scheduleedittemplate.jsp:100,155`, admin | Many text fields, no submit button: nothing | Presses Save. The focus starts in "Name". Type the name of an existing template, press Enter: `ScheduleDayTemplateService.save` **replaces it with an empty day**. Enter in any time box stores the half-finished template | all | **Medium.** Same trap as 6 | as 6 |
| 8 | `admin/providertemplate.jsp:133,145`, admin | One text field, `dboperation=''`: page came again, the text was lost | Presses Save. Type the name of an existing template, press Enter: `ProviderTemplateSave` replaces its text with the empty box. With a finished text Enter now does the useful thing | text field: all; there are no boxes | **Medium** | refuse an empty text on save, or R |
| 9 | `mcedt/mailbox/sent.jsp:81,122,157`, pushed (also in integration) | First button was "Load Page": the list was loaded again | Enter on a ticked file opens "Please confirm ... delete". A second Enter means OK: `/mcedt/sentDelete` deletes the files at the Ministry | all | **Medium.** A question stands before it, but Enter twice is enough | R in the form at line 81 |

The comments "Enter presses the first button, and that has to be Save" in 6, 7 and 8 show that this was chosen on purpose
(so that it is not Delete). It overlooks that Enter did nothing useful, and nothing harmful, in 6 and 7 before.

## B. Minor: Enter now stores the settings or codes on the screen (before: nothing)

Same button the user would press anyway, and it can be corrected on the same page. Repair, if wanted: R.

| Page:line, line | Enter now | Browsers |
|---|---|---|
| `admin/groupnoacl.jsp:50,113`, admin | on a box: `/admin/GroupNoAclSave` replaces who may see the group's schedule (once a group is chosen) | all |
| `admin/groupPreferences.jsp:125,127`, BC | on a box: `/admin/GroupPreferenceSave` (once a form is chosen) | all |
| `admin/billingSettings.jsp:52,117`, admin | on a box or radio button: `/admin/BillingSettingsSave` | all |
| `admin/labDisplaySettings.jsp:48,78`, admin | on the box: saves. The size field, and the box in Firefox, saved before too | new only in Chrome, Edge |
| `schedule/scheduledatepopup.jsp:105,217`, admin | on "available yes/no": `/schedule/DateSave` | all |
| `oscarResearch/oscarDxResearch/dxResearchEditQuickList.jsp:119,146`, demo | in a code field: adds the typed codes to the quick list; unknown codes are reported | all |
| `encounter/oscarMeasurements/EditMeasurementGroup.jsp:69,116`, chart | in either list box: "add". Also from the list of types to **remove**: the wrong button | Chrome, Edge |
| `encounter/oscarMeasurements/AddMeasurementGroup.jsp:64,107`, chart | in the list box: creates the group with the marked types | Chrome, Edge |
| `encounter/oscarMeasurements/EditMeasurementGroupStyle.jsp:57,98`, chart | in the drop-down: stores the style | Chrome on macOS |
| `mcedt/mailbox/download.jsp:54,96`, pushed | on a ticked file: downloads it into the inbox (before: list loaded again, ticks lost) | all |

One page swaps one write for another: `oscarReport/demographicSetEdit.jsp:91,92` (demo). Enter on a ticked patient pressed
"Delete" (removed the patient from the set; in English only, the handler compared the label). Now it marks the patient
"ineligible". Neither asks. Not worse than before. Repair: R.

## C. Better than before (no repair)

- `mcedt/mailbox/changepass.jsp:85`: Enter pressed Cancel; now it changes the password after both entries match.
- `oscarReport/ReportDemographicReport.jsp:228,359`: Enter pressed "Load Query" and lost the entries; now "Run Query".
- `schedule/scheduleholidaysetting.jsp:92,166`: Enter lost the name; now it saves the ticked days. (New in Chrome: also on a box.)
- `billing/CA/ON/billingCodeSearch.jsp`, `billing/CA/BC/billingCodeNewSearch.jsp`, `billingDigNewSearch.jsp`,
  `billingDigSearch.jsp`: Enter in any row pressed the update button of the *first* row; now each row has its own form.
- `provider/setDocDefaultQueue.jsp:74`: the field for a new queue has its own form and button.

I found **no** page where Enter used to search or save and now does nothing.

## D. Checked without a finding

**Traced on both sides (page, buttons, handler or script):**
`tickler/ticklerDemoMain.jsp` (address is now `CompletePatientTicklers`, but the form has neither a text field nor a submit
button, so Enter stays without effect), `mcedt/index.jsp`, `mcedt/uploads.jsp` (Upload to MCEDT first on both sides),
`encounter/immunization/Schedule.jsp` (saved before too), `appointment/addappointment.jsp`.

**Compared in the page only (same first button with the same meaning, or no field to press Enter in):**
- pushed: `appointment/editappointment`, `mcedt/update`, `updateUpload`, `mailbox/index`, `addUpload`, `autoDownload`,
  `autoUpload`; `billing/CA/ON/` addEditServiceCode, billingShortcutPg1 and Pg2, billingOHIPsimulation, billingON3rdPayments,
  billingONReview, billingONUpload, billingCorrectionSubmit, billingDigSearch, billingEditWithApptNo, billingONCorrection,
  billingONEditPrivateCode, billingONNewReport, billingONfavourite, billingResearchCodeSearch, manageBillingLocation,
  manageBillingform_*, onAddEdit3rdAddr, onSearch3rdBillAddr, viewMOHFiles, updateINRbilling;
  `billing/CA/BC/billingReferCodeSearch`; manageCSSStyles, CaseManagementEntry, IssueSearch, AddAlternateContact,
  demographicsearch2apptresults, zdemographicfulltitlesearch, CoverPage, msgSearchDemo, dxResearch, documentsInQueues,
  formPositionHazard, ticklerAdd
- chart: ChartNotes and its script (the Enter handlers kept their meaning), CaseManagementView with its tabs, uploadimage,
  AddMeasurementData, DisplayHistory, SelectMeasurementGroup, MeasurementGroupDSadd and DSremove, removeMeasurementMap,
  AdministrateImmunizationSets, ConsultationFormRequest, Add/Edit Department(s), Institution(s), Specialist(s)
- rx: phoneReview, AddReaction2, ChooseAllergy2, SelectReason, ShowAllergies2, allergyRecords, updateForm, DisplayMessages,
  ViewMessage, generatePreviewPDF, AddPreventionData, PreventionListManager, PreventionManager, ticklerEdit, ticklerSuggestedText
- admin: clinicNbrManage, demographicmergerecord, echartDisplaySettings, fixRolesOnNotes, helpLink, issueAdminForm, createKey,
  clinicMessage*, oscarLogging, logReport, manageFlowsheets, providerAddRole, providerPrivilege, providerRole, unLock,
  updatedemographicprovider, appointmentTypeList, appointmentsearch, appointmentstatus*, annual and antenatal planners,
  ob*edit, cpp_preferences, editSignature, providerPrinter, providerpreference, setLabMacroPrefs, setLabRecallPrefs,
  setTicklerPreferences, schedulecreatedate, scheduletemplateapplying, scheduletemplatesetting
- BC: billingreferralAdmin, clinicAdmin, sitesAdmin, sitesAdminDetail, billingAddPrivateCode, billingEditCode,
  billingSVCTrayAssoc, billingTA, onAddEdit3rdAddr, settleBG, TeleplanSubmission, ManageBillingCodes, ManageTeleplan,
  ManageContacts, addEditContact, addEditProfessionalContact, Edit/New/UpdateFlowsheet, TemplateFlowSheetPage, episodeForm,
  editCodeDesc, oscarReportDxReg, pregnancy form
- demo: demographicCohort, demographicImport, contactSearch, procontactSearch, professionalSpecialistSearch, addEditTemplate,
  resultReport, SelectCDMReport, RptByExamplesAllFavorites, RptViewAllQueryByExamples, reportFilter, reportForm*, reportdaysheet,
  reportonbilledvisitprovider, ClinicalReports, ManageLetters, program*, DashboardManager, DashboardDisplay, DrilldownDisplay,
  AssignTickler, dxResearchSelectAssociations
- integration: ONE ID recovery, settings, uao, linkConfirm; adminHrmConfig; eReferral detail; SMART adminClients; MCEDT as pushed

## E. Not checked

- **No browser run.** Safari was not looked at.
- For the pages "compared in the page only" the handlers were not read one by one.
- About 610 changed pages (427 pushed, 41 chart, 16 rx, 37 admin, 53 BC, 21 demo, 16 integration) have the same forms, buttons
  and addresses on both sides. They were compared by a script only. Whether such an unchanged address now does something else
  by default was not examined.
- The script reads the markup. It can miss fields and buttons that scriptlets, includes or JavaScript write into the page.
  Changed key handlers were searched in all seven lines; only `newCaseManagementView.js` and `efmmanageformgroups.jsp` had any.
- `helpLink`, `ontarioMdAccount` and `rxProfileView` had no `<form` in the old page of the same name, so only the new page was
  looked at.
- eForms that clinics install, and commits after the heads named above.
