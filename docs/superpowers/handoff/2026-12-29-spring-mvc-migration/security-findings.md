<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# Findings about access and security, 29 December 2026

From the work on the move to Spring MVC. "Repaired" means in this branch or in the named patch; `release/2026.08` still has the defect unless the entry says otherwise. The parts "documents" and "golden" have not been read a second time.

## The weightiest ones

| What | Where | State |
|---|---|---|
| "Withdraw all ONE ID grants" of the SMART administration always fails (500), so grants stay valid. Work-around: withdraw with the choice "all" | `scope=oneId` | open, also in release/2026.08 |
| Script from the issue catalogue runs on the issue search page | chart | repaired in patch chart-1; also in release/2026.08 and develop |
| Messages of another patient's chart can be listed through the delete request with `boxType=3` | messenger | open |
| Queries and patient sets are saved with read right on `_report` only | reports | open |
| `ViewDemographicCohort` writes on GET and does not ask for the right for the patient | reports | open |
| `/appointment/appointmentaddrecordprint`: no audit row, and the author comes from the request | appointment | open |
| `/provider/SaveMyGroup` does not check the site | preferences | open |
| A MCEDT file is stored for users with read right only | MCEDT | repaired in patch integration-1; also in release/2026.08 |
| Drafts of chart notes are deleted by GET | classic chart | open |
| Two writes that only the guessing filter stops: `/provider/CppPreferences?method=save`, `/CaseManagementEntry?method=cancel` | preferences, chart | needs POST-only addresses BEFORE that filter is removed |
| Restrictions of access to groups are saved without a transaction | administration | open |


---

# Area: admin

# admin: findings on access

For the owner, not for the repository (rule 14 of `modules/ANSWERS.md`). Read in the source, not run. The module's plan and notes do not name them.

1. **`filters-s1` (`/provider/CppPreferences?method=save`, see `register/filters-security.md`) is closed in `admin.patch`.** `/provider/CppPreferences` has `@GetMapping` only and ignores `method=save`; saving is
   `POST /provider/CppPreferencesSave`. Its tests have run and pass, except for one about a French label. No case
   covers a GET with `method=save`, and the list test `MovedOperationsUnitTest` fails because the address ignores the old parameter instead of refusing it (repair in the notes: `params = "!method"`, then such a GET is 400). Before
   `HttpMethodGuardFilter` goes: make that repair, add the case, and check that no row of `property` changes. It is open in the base as long as the patch is not in.
2. **Appointment cards.** `/appointment/appointmentaddrecordcard` asks for the right for the patient (`AppointmentPatientAccess.require`) and stores the appointment through `ScheduleManager`; release/2026.08 does the same.
   `/appointment/appointmentaddrecordprint` needs `_appointment` w and stores an appointment as well, but it writes no audit row and takes the author from the request (`appointmentaddrecordprint.jsp:111`), so a record can carry the
   number of another provider. No link leads to it. Proposal: take the author from the session and write the audit row, or remove the address, which is a decision of the owner. It asks for `_demographic` r for
   the patient, through `DemographicManager`, but not for `_appointment` for this patient, as in release/2026.08; both stay. The form for a new appointment (`addappointment.jsp`) asks for the role's right only.
3. **Access restrictions of a group** (`groupnoacl.jsp:66-88`, `/admin/GroupNoAcl`): saving removes all restrictions of the group and then stores the chosen ones one by one, without a transaction. If the second part fails, the group has no
   restriction any more, and nobody is told: every provider sees its schedule. Proposal: one `@Transactional` method when the page's code moves into a service (the plan names the move, not the reason).
4. **`/provider/UserPreference` is gone in `admin.patch`.** It was a second place to change the password: it stored the new password before the rest of the form and accepted every name that began with `pref.`. The one
   place now is `/provider/ViewProviderUpdatePassword`. It is still in the base as long as the patch is not in.

---

# Area: bc-2

# bc-2 (billing of British Columbia, invoices, referral doctors): findings on access

For the owner, not for the repository (rule 14 of `modules/ANSWERS.md`). Read in the source, not run, unless an entry says so. No right is changed.

1. `/billing/CA/BC/billingView` (`BillingViewController`): asks `_billing`, not whether the user may open the patient of the bill. (Taken over from `bc-commn-security.md`, number 2.)
2. The list of MSP's fees (`teleplan/ManageBillingCodes.jsp:39`) asks for write access to `_admin.billing` or `_admin`; the two handlers around it (`ManageTeleplanFetchBillingCodes`, `ManageTeleplanCommitBillingCodes`) admit write access to `_billing` or
   `_admin.billing`, as before. So a user with `_billing` only does not see the list, but a request of his that stores prices is accepted. Which of the two is meant is a decision for the owner; no right was changed.

---

# Area: bc-commn

# bc-commn: findings on access

For the owner, not for the repository (rule 14 of `modules/ANSWERS.md`). Read in the source, not run. No right is changed.

1. `/demographicSupport`, operation "address and phone history" (`getAddressAndPhoneHistoryAsJson`): asks the general `_demographic` right only, not whether the user may open this patient.
2. `/demographic/Contact`, operations `viewContact` and `editContact` without an association: only the general `_demographic` right (r to view, w to edit). The directory of contacts belongs to no patient, so this may be meant.
3. Nine of the 16 pregnancy operations that nothing dispatches to (#4694) ask no right. They cannot be reached; they must not be dispatched before that is added.
4. `jsp/encounter/oscarConsultationRequest/ConsultationFormRequest.jsp:411-417`: the consultation page adds the chosen specialist to the patient's care team while it opens, so a GET request writes.
5. The page of the referral doctors (`jsp/admin/billingreferralAdmin.jsp`) asks `_admin`, its address `/admin/ManageBillingReferral` asks `_billing`.
6. `/billing/CA/BC/ViewGenTA` accepts `_admin`, the page it leads to only `_admin.billing`.

State on 29 December 2026: none of these is changed. The drafts of the new contact addresses ask exactly the rights of today (number 2 stays as it is), the patient's own right is asked for every operation of a patient's contacts and team.

---

# Area: chart

# chart: findings on access

For the owner, not for the repository (rule 14 of `modules/ANSWERS.md`). Read in the source, not run.

1. `casemgmt/IssueSearch.jsp` wrote code, name and role of a found issue as they stood in the issue catalogue, HTML included. Who may edit the catalogue (Administration, issue editor) could bring a script into the pages of
   others. Repaired with chart-1: the page encodes them; test `ChartIssueIdentityJspIntegrationTest.shouldShowTheResultsAsText_onTheSearchPage`. The same is so on `release/2026.08` and `develop`.
2. The issue search offers an issue that the patient already has when the user may not see it (it belongs to another facility, `CaseManagementManagerImpl.issuesFacilityFiltering`). Adding it does nothing and says nothing
   (`addIssues`, "issue already added"). A sentence would tell the user what he may not see. No change proposed; to decide with the split.
3. `CaseManagementEntry?method=cancel` uses a patient number that nobody has checked (review 5086852829, point 2; the same in the Struts version). `restoreFromSession` checks `demographicNo` and `demographic_no` only. `DemographicNo` fills
   the same field, and then the program of the chart is unknown as well. Without `encounterDraftId` the drafts are deleted by that field (`CaseManagementEntryController.cancel`, branch `draftId == null`):
   - `DemographicNo=abc`: the text is read as patient 0. Nothing is deleted, and the window closes as after a real cancel.
   - `DemographicNo=1`: the user's own drafts of patient 1 in program 0 go. A clinic without programs keeps a draft whose id is not named (`usesClinicDraft`), but not here, because the program is null instead of 0. It works by GET too.
   To repair in the code phase, with what section 6 of `modules/chart-plan.md` says about `cancel`: the patient comes from `EncounterPatientContext.requireDemographicNo` (otherwise 400), POST only, and the branch without an id goes.

Added at the handover (read in the source, not run; none of this stands in the plan or the notes that go to the next worker):

4. `CaseManagementEntry?method=cancel` without `encounterDraftId` (point 3) works by GET as well; only the method filter stops it today. It is closed when `/CaseManagementEntryDiscardDraft` takes only POST, checks the patient and refuses the old value for every HTTP method. `HttpMethodGuardFilter` must not be
   removed before that (see `filters-security.md`).
5. `CaseManagementEntry?method=edit&note_edit=new` removes all drafts of the signed-in user for this patient in the program, by GET too (Entry:785-787, `CaseManagementManagerImpl:1214,1244`): a foreign link can delete text that was typed. To repair: only by POST.
6. Written without encoding: the name of a measurement group (`EditMeasurementGroup.jsp:144`, `ProcessEditMeasurementGroupAction.jsp:84`), the role of a contact in a link (`EctDisplayContactsController:190`, ChartSpace `HealthCareTeamBlockLoader:140`), `noteBody` copied into a redirect
   (`encounter/Index2.jsp:173-174`, `ChartNotesAjax.jsp:913-916,929-931`; nobody sends it).
7. Notes locked with a password in OSCAR 19 are shown like any other note: the lock was not carried over (`docs/o19-import-deb.md:564`, `CaseManagementViewController:1566`). A decision for the maintainers.
8. Rights that are asked unevenly, unchanged: MeasurementGroupDecisionSupport and its two pages ask only `_admin.measurements`, the page before them also `_admin`; ImmunizationSetDisplay:70 `_prevention:w`; InitConfigDeleteImmuSet:78 `_demographic:w`; SetupAddMeasurementType:70 and SetupAddMeasuringInstruction:71
   only `_admin.measurements:w`, SetupAddMeasurementStyleSheet:67-68 `r`; IncomingConsultation:75 `_con:w`, ViewConsultationRequests:108 `_con:r`.
9. ViewConsultationRequests:135 writes the raw dates of the request into the log.

---

# Area: demographic

# demographic: findings on access

For the owner, not for the repository (rule 14 of `modules/ANSWERS.md`). Read in the source, not run.

1. **Saving queries and patient sets needs only `_report` read.** `RptDemographicReportController` saves a query and creates a patient set for a user with `_report:r`; deleting a query
   (`RptDemographQueryFavouriteDeleteController`), creating a set (`RptCreateDemographicSetController`) and changing one (`DemographicSetEligibilityController`) ask `_report:w`. Proposal: write everywhere.
2. **Groups of report templates**: `RBTAddGroupController`, `RBTDeleteGroupController`, `RBTAddToGroupController`, `RBTRemoveFromGroupController` declare `_report:r`. For adding, `RBTGroupManager` asks for `_admin:w` and
   throws a RuntimeException (500 page for a user with `_report` alone). Nobody gets more than he may, but the declaration says something else than what is needed. Ordered: declare what is really needed on the
   writing handlers; look whether deleting, removing and the reading handlers have the same gap or no second check at all.
3. **Pages of the patient sets do not check the patient**: `/demographic/ViewDemographicCohort` (shows the sets of any patient number and adds the patient to a set) and `/demographic/ViewAddDemoToPatientSet` ask only for
   `_demographic:w`, not for the right to this patient. The first one also writes for a plain link (GET); its row in the table makes that a POST. Proposal: `_demographic:w` for the patient at both.
4. **Shared-metric drill-down of the dashboards**: the list of patients behind an indicator asks for `_dxresearch:w` as a second right at `/web/dashboard/display/DrilldownDisplay`; the drill-down of a shared metric set
   (now `/web/dashboard/display/DrilldownDisplayBySharedMetricSet`) shows the same list with `_dashboardManager:w` alone. Proposal: ask for `_dxresearch:w` there too, or say why not.
5. **Label pages write "read" before anybody checked the patient**: `ViewPrintDemoLabel`, `ViewPrintDemoChartLabel`, `ViewPrintDemoAddressLabel`, `ViewPrintClientLabLabel` write the audit row "read" for the patient
   number of the request; the PDF behind them checks the right to the patient. A refused user leaves a row that says he read. Proposal: write the row where the PDF is made, after the check.
6. **Refusal of an out-of-date patient form can be avoided**: `DemographicUpdateController` accepts a request with `demographicVersion=1` without comparing it with the stored record (registered before as a defect).
   Proposal: refuse a version that is not the one of the record, whatever its form.
7. **Not looked at yet**: whether the pages for the appointment history, the linked message, the PDF label and the appointment receipt (`ApptHistory`, `LinkMsg`, `PdfLabel`, `PrintAppointmentReceipt`) check the right to
   the patient and not only the general one.

---

# Area: documents

# documents: findings on access

For the owner, not for the repository (rule 14 of `modules/ANSWERS.md`). Found while I looked for the operations of my 130 classes. No audit of rights was made: a program listed the 30 classes that take the number of a
patient, report or form and show no check of the patient, and I followed those by hand. All of it is read, not run: before a repair a test has to show it. Line numbers: `97dc6cdc6a` (branch `base`), 29 December 2026.

"Locked" means: for this user or role the patient has a row `_demographic$N` or `_eChart$N` without rights. Most pages ask for both with `PatientRecordAccess.require`; a plain right such as `_lab:r` knows neither.
None of the seven comes from the migration: the Struts classes of `release/2026.08` do the same. Points 2 to 7 are the same on `main`.

**State at the handover (29 December, evening): none of the seven points is repaired.** Point 1 was to be repaired with the split of `DmsInboxManageController`, which has not begun. New class names: point 2
`lab.pageUtil.RequisitionLinkController` (right unchanged); points 3 and 4 `email.admin.ManageEmailsController` (`/admin/ManageEmailsSearch`) and `email.action.EmailComposeController` (`/admin/ManageEmailsResend`), rights unchanged, in
the unfinished commit of the branch; point 5 `ViewLabBcSearchReportsController`, to become `PathNetReportController.search`.

## 1. Older inbox: laboratory reports are listed without asking for the patient (urgent: `main` has the repair, the release line does not)

- **Where:** `/documentManager/inboxManage?method=prepareForContentPage`, `DmsInboxManageController:577-605` (after the split `/documentManager/InboxManageContent`). The menu opens the newer
  inbox; the older one is linked only by its own pages and by `lab/DemographicLab.jsp:240` (a button that shows only without a patient). So a user needs the address or an old bookmark, but no more than that.
- **What happens:** `_edoc:r` is enough. The page asks neither for `_lab:r` nor for the patient and shows name, sex, result flag, discipline and dates of the laboratory reports (`oscarMDS/Page.jsp:174-186`),
  also of locked patients. `searchProviderNo` opens the inbox of any provider; that is intended and goes into the log (:525-530), but here nothing takes the locked patients out.
  Everything beside it asks: documents (:569), hospital reports, the counts on the index page, the preview of the same class (:275), the newer inbox (`LabDataController`) and the REST inbox.
- **It is a lost repair.** Commit c413227920 of 15 December is on `main` and `develop`, with the test `DmsInboxManage2ActionUnitTest.shouldKeepPagingWithoutShowingLabs_whenModuleOrLinkedChartIsDenied`. The merge d504f16a7e of
  22 December kept the file of the release line, and its message names the commit only for "unsigned/unmatched HRM inbox paging & sorting". So git believes that the release line has it.
- **The check of the project does not see it.** `docs/testing/release-2026.08-main-changes.json`, entry `hospital-reports-in-inbox`, says "filters classic labs" and `restored`. None of its four tests opens this page (one checks that
  a locked report is not counted). `scripts/ci/check_main_changes.py` stops a promotion only for entries that are `missing`: today for four others, none of them this one. **A promotion of the release line
  takes the repair away from `main`, without a conflict** (the head of that script describes just this case). The ticked box in #6873 (comment 7830378101) is right as it is meant: "develop, main".
- **Proposal:** after `labPageOccupied = !labs.isEmpty()` the same call as at :275, `LabPatientAccess.visibleResults(...)`, and a test like the one of `main`: about five lines. Written anew, not copied (`docs/release-process.md`).
  #7034 has an open box for the older inbox: "retire, or link it from the Inbox Hub"; if it is retired, this point goes with it.
- **Decided (coordinator, 29 December):** repaired under rule 3 with the split of this class, in a commit of its own, with a test that is seen failing first. The commit message and the entry in `documents.md` say only what the page
  does now: "the older inbox lists laboratory reports only of patients the user may open". `docs/testing/release-2026.08-main-changes.json` is left alone. The owner knows of this point and decides about the release line.
- For the clean room: I have read the change of c413227920 in this class and its test.

## 2. Linking a requisition: any report to any requisition, and a list of all patients

- **Where:** `/lab/ViewLinkReq`, `ViewLinkReqController`, `jsp/lab/LinkReq.jsp`. Right: `_lab:w`, nothing about the patient.
- **Writing (:181-222):** stores, changes and deletes (`linkReqId=-1`) the link between any report (`table`, `rptid`) and any requisition. Nobody asks whether the user may open the patient, or whether both belong to one patient.
- **Reading:** without `demographicNo` the page lists the requisitions of ALL patients with names and dates: in Ontario every row of `formLabReq07` and `formLabReq10` (:102-128, `FormsDao:62-73`), everywhere the eForms of the
  group `lab_req_eform_group` (:130-178; the setting is empty by default). With `demographicNo` those of this patient, unchecked. `labDisplay.jsp:735` opens it without the number when the report has no patient yet.
- **Known:** #7103 names only the list.
- **Proposal:** for writing `LabPatientAccess.requireLab` for the report, as in `PrintLabsController:93`, and a requisition of the same patient. For the list the patient is checked; without a number only for a report that has
  no patient, and only patients the user may open. Stays as it is in my work, as you decided.

## 3. List of sent e-mails: all patients

- **Where:** `/admin/ManageEmails?method=fetchEmails` (after the split `/admin/ManageEmailsSearch`), `ManageEmailsController:194-223`, `EmailManager:380-393,689-704`. Right: `_email:r`; doctor and admin have `_email:x` in the
  data we ship.
- **What happens:** subject, name and address of the recipient for every e-mail of every patient (`admin/emailStatusResults.jspf:39-48`), also of locked ones.
- **Known:** not in #7103 or #6873.
- **Proposal:** leave out rows of patients the user may not open. `getReadableDemographicIds` alone is not enough, it does not know `_eChart$N`.

## 4. Opening a sent e-mail again: reading is enough for its content and its password

- **Where:** `/admin/ManageEmails?method=resendEmail` (after the split `/admin/ManageEmailsResend`), `ManageEmailsController:314-400`, `EmailComposeManager:134-141`. Right: `_email:r`; sending needs `_email:w`.
- **What happens:** subject, text, the encrypted message and the stored password of the attached files are shown for any sent e-mail (:368-377). The patient is asked only through `_demographic:r`
  (`DemographicManagerImpl.getDemographic`), so the lock `_eChart$N` does not count.
- **Known:** #7103 names the password.
- **Proposal:** `_email:w` and `PatientRecordAccess.require` for the patient of the e-mail. A change of a right, so not in my work (rule 4).

## 5. Search page of the PathNet reports (BC): names of locked patients

- **Where:** `/lab/CA/BC/ViewSearchReports`, `jsp/lab/CA/BC/searchreports.jsp:170-190`, `Hl7LinkDao:126-160`. Right: `_lab:r`. Rows exist only where PathNet reports are read in (`PATHNET_LABS`).
- **What happens:** the list shows the patient name, provider, status and date of all reports, also of locked patients. The report itself (`ViewLabBcReportController`) and the page for linking (`index.jsp:147-155`) do ask.
- **Known:** not in the issues. **Proposal:** skip a row as `index.jsp` does.

## 6. Lists of a patient's eForms: the lock of the chart does not count

- **Where:** `/eform/efmpatientformlist`, `/eform/efmpatientformlistdeleted`, `/eform/efmpatientformlistsingle`. Right: `_eform:r`.
- **What happens:** the first two ask only `_demographic:r` for the patient (`efmpatientformlist.jsp:75`, `efmpatientformlistdeleted.jsp:64`): with the lock `_eChart$N` name, subject and date of all forms still show. The third
  takes the number of a form and asks nothing (`efmpatientformlistsingle.jsp:172`); no link leads to it. Opening, deleting and restoring a form do ask.
- **Known:** not in the issues; the same kind as finding 158 in `docs/ui-tests/app-findings-log.md` (history of a note). **Proposal:** `PatientRecordAccess.require` in `ViewEFormPageController` for these three addresses.

## 7. Downloading an eForm as PDF asks for less than opening it

- **Where:** `/eform/downloadEFormPdf`, `DownloadEFormPdfController:126`, then `EformDataManagerImpl:197` and `EFormBrowserPdfService:1102`. Right: `_eform:r` for the patient, asked three times, and nothing else.
- **What happens:** opening a stored form also asks for both locks and for the role of the form, `_eform.<role>` (`ViewEFormShowDataController:69-72`); the lists leave out forms of a role the user does not have. The download asks for
  neither: a POST with the numbers of form and patient gives the PDF. The servlet that draws the page has the whole check (`EFormBrowserRenderPageServlet:172-207`), but the headless browser
  comes with a token and passes it by (:111-127).
- **Beside it:** the preview (`DocumentPreviewController:310-324`) asks for the locks, not for the role. `/eform/attachDoc` (writing, `_eform:u`, `EFormAttachDocsController:85,157-168`) asks for neither. Storing the PDF as a document
  (`SaveEFormAsEDoc`) needs an approval that only saving the form gives, and saving asks (`AddEFormController:213`). What is attached to the form comes into the PDF too: laboratory and hospital reports are asked for again
  (`LabManagerImpl.renderLab`, `HRMUtil.renderHRM`), documents only with the general right `_newCasemgmt.documents`.
- **Known:** not in the issues. **Proposal:** ask in one place, `EformDataManagerImpl.createEformPdfWithCompleteness` and `attachToEForm`; the whole check exists already as a private method (`EFormInstanceService:945-973`).

## 8. Smaller points that were planned as repairs of the split and are still open

- `FrmFormController:347` writes the typed clinical value into the debug log (the line goes when saving moves into a service).
- `form/formselect.jsp:75-77,107-109`: names of forms are written into the page without an encoder.
- `IncomingDocUtil:1354,1375,1387,1398`: the message of a failed page action contains the path on the server, shown by `incomingDocs.jsp:235-236,1000-1002`; :1416 does it right.
- `EmailManager.parseDate` logs an unreadable date as it was sent (`"UNPARSEABLE DATE " + date`), without `LogSafe`.

## Already in the issues, not repeated here

- `/documentManager/ViewDocumentBrowser` lists the documents of any patient (its sister `ViewDocumentReport` asks). With `function=provider` both list the private documents of any provider. Two open boxes in #6873
  (the second also in its comment 7563314137).
- Export of eForms from the library under `_eform:r` (#7103).
- Out of date: the open entry of #7103 on `prepareForContentPage` ("data is loaded before the page's `_lab` tag"): the page has no such tag any more, see point 1. And comment 7535415560 in
  #6873 (9 December), which still calls forwarding, signing off and the macros open: all of them go through `CommonLabResultData.requireReportWrite:1265` now, which asks for the right, the patient and both locks. The box there is ticked rightly.

## Looked at, no finding

- Laboratory: `ViewCumulativeLabValues`, `…3`, `ViewDisplayLabValue`, `ViewDemographicLab`, `ViewLabBcReport`, `ViewLabBcIndex`, printing and labels, `UnlinkDemographic`, `PatientMatch`, `ViewPatientSearch`
  (the choice of a patient shows all patients, like the normal search); filing, forwarding, signing off, commenting and macros (`FileLabs`, `FileLabsOnBehalf`, `ReportReassign`, `ReportStatusUpdate`, `ReportMacro`).
- Documents: queues (`DmsInboxManageController:1064-1082`), index page and counts, `CombinePDF` (each document), REST inbox, newer inbox.
- Forms and eForms: `ViewForm`, `FormForwardNamed`, the two Rh classes, `ViewEFormAddData`, `ViewEFormShowData`, `OpenEFormByName` (hands on to a page that asks), `RemEForm`, `UnRemEForm`, `RtlPreventions`, `ApConfigLookup`,
  `SaveEFormAsEDoc`, `ViewTabletSignature`, `SaveSignatureUpload`.
- Fax: the queue shows the names of all patients, but to `_admin.fax` only.

---

# Area: filters

# filters: findings that must not be public (rule 14)

What a GET or HEAD would write without `HttpMethodGuardFilter`. Measured on commit 679976e518, checked again on base 8c181b7b29. The whole comparison: `filters-security-table.tsv` beside this file (column "without the filter"); not for the public repository, because it shows what runs for GET today.

- filters-s1 `/provider/CppPreferences?method=save` (which parts of the summary a provider sees in the chart). `CppPreferencesController.execute`:57 goes to `save()` without looking at the HTTP method; `:75` stores the
  preferences of the signed-in provider from the values of the request, and `OscarLog` gets a row. A link on another web site could reset the display of a user who follows it (no patient data). Named in #7101.
  Closed by: `/provider/CppPreferencesSave` with `@PostMapping`, `/provider/CppPreferences` with `@GetMapping` (`modules/admin-operations.tsv`). Open in the code until module admin has done this row.
- filters-s2 `/CaseManagementEntry?method=cancel` (leaves the note editor). `CaseManagementEntryController.cancel`:3258 deletes the unsaved draft of the signed-in provider for one patient. It happens only if the request has no
  parameter `encounterDraftId` and the session knows no draft of this editor; with a draft, `requireNoteWriteAccess` refuses GET itself. Clinic mode keeps the draft.
  Closed by: `/CaseManagementEntryDiscardDraft` with `@PostMapping` (`modules/chart-operations.tsv`). Open in the code until module chart has done this row.

State on 29 Dec, 18:45: both are still open in the base (4f4156618a). The filter still protects them there; branch `filter-out`, which removes it, is not merged.
`HttpMethodGuardFilter` may go only when both rows are done. No test on `filter-out` notices it if one is forgotten: `WriteAddressUnitTest` asks only addresses that no handler takes GET for, and the test that would find it
(`ReadOnlyGetUnitTest`) is a draft. So look at both by hand before the merge: GET with the old parameter must give 400 or 405 and write nothing.
- filters-s3 (not a matter of the filter, which never refused it; noted so that it is not forgotten) `/demographic/ViewDemographicCohort?setName=…` adds the patients of the request to a patient set on GET: `demographicCohort.jsp`:124-131, seen
  in the recordings (`golden/get-writes.tsv`). Planned: `/demographic/DemographicCohortAddPatient` with `@PostMapping` (`modules/demographic-operations.tsv`). Open in the base.

---

# Area: golden

# What the recordings showed that is of the security kind

Taken out of the list of defects that goes with the comparison tools. Version with Struts: d4e6f6c454; new version: 2d758bd153. Nothing here was searched for, it was noticed.

| Where | What | New version |
| --- | --- | --- |
| `admin/smart/revokeGrants scope=oneId` (button on `admin/smart/viewClients` that withdraws the grants made through ONE ID) | always 500, nothing is withdrawn: `SmartAdminService.revokeOneIdGrants` calls the revocation without a transaction ("No existing transaction found for transaction marked with propagation 'mandatory'") | still so in the recording; repaired with the module of the integrations |
| `OPTIONS`, `PUT`, `DELETE`, `PATCH` on addresses without a check of the method | the operation runs, past the filter that refuses writing by GET; `notification/create` writes one row for each of the four | repaired (D32, D50) |
| reading requests (GET) that change rows: 11 addresses | GET is not checked for a token. Example: `GET demographic/ViewDemographicCohort?setName=...`: a link and a form of the page add the patient to a set. The 11 addresses stand below the table | same |
| `POST demographic/DemographicUpdate` with `demographicVersion=1` | the check for a newer version of the record lets a value pass that is no version, so a newer record can be overwritten | same |
| `POST eform/imageUpload` with an HTML file | "Success! Your image was uploaded.": the kind of the file is not checked | same |
| `provider/providercontrol displaymode=savedemographicaccessory` without a valid patient number | Tomcat's own page with the complete stack trace | 500 with the page of CARLOS (D65) |
| `admin/ManageFaxes`, `fax/faxAction` | declare only the sign-in and check `_fax` / `_admin.fax` in the handler. An unreadable number is answered with 400 before the right is asked. Nothing runs and nothing is shown | goes away when their operations get addresses of their own and declare their rights |

Checked and right: in the comparison of 2d758bd153 no user without a right gets more than before (Ontario: receptionist, user without rights, nobody signed in; British Columbia: also users with one right missing or one right only).
Not done for 2d758bd153: users with one right missing or one right only in Ontario (selection `rights on`, 10,070 requests).

## The 11 addresses whose GET changes rows

| Address | Table | When |
| --- | --- | --- |
| `demographic/ViewDemographicCohort?demographic_no=1&setName=...` | `demographicSets` (insert) | always; the receptionist too |
| `CaseManagementEntry` (`method=edit`, `ajax=1`) | `casemgmt_note_lock` (insert, update) | opening a note takes its lock |
| `messenger/ViewMessage` | `messagelisttbl` (update) | the message counts as read |
| `documentManager/ViewIncomingDocs` | `property` (insert) | first call of a user |
| `oscarResearch/dxresearch/setupDxResearch`, `oscarResearch/oscarDxResearch/setupDxResearch` with `quickList` | `quickListUser` (update) | remembers the last list |
| `admin/ManageFlowsheets`, `encounter/displayMeasurements`, `encounter/oscarMeasurements/ViewTemplateFlowSheetPrint`, `encounter/oscarMeasurements/adminFlowsheet/ViewEditFlowsheet`, `form/SetupForm` | `measurementType`, `validations` (insert) | the first page after the start of the server that needs the flowsheets fills in missing types |

Only the first one stores what the sender chose. The others follow from opening a page.

---

# Area: group-2

# Register: findings about security, joined controllers of provider, admin, demographic, encounter, lab and mds

Not changed; for the owner to decide.

- `/provider/SaveMyGroup` (POST, right `_admin` w; the page `provider/providersavemygroup.jsp` stores it, parameters `mygroup_no`, `data1`, `data2` …, `provider_no<row>`): adds providers to a group without asking
  whether an administrator who is limited to single sites shares a site with them. The same operation in the administration, `/admin/AdminSaveMyGroup`, asks it for every chosen row
  (`UserAdminTargetValidator.sharesActiveSiteWith`), and so does the deletion of members (`MyGroupMembershipService`). Read in the code only, not tried on a server.
  Proposal: the same check in `ScheduleGroupController#saveNewGroup`, with a test like `ScheduleGroupControllerUnitTest.SavedForSites`.

---

# Area: integration

# integration (sign-in, ONE ID, MCEDT, HRM, OLIS, SMART, eReferral, DHDR): findings on access

For the owner, not for the repository (rule 14 of `modules/ANSWERS.md`). Read in the source, not run, unless an entry says so.

1. **`/admin/smart/revokeGrants` with `scope=oneId`: the withdrawal does nothing. Not repaired.** The button that withdraws all grants made through ONE ID always answers 500, in the old and in the new version (seen in the comparison
   of the two). `SmartAdminService.revokeOneIdGrants` calls `revokeAllOneIdBacked` outside the transaction that it demands (`MANDATORY`: "No existing transaction found"). `scope=all` goes another way and works; until the repair that is
   the way to withdraw them. Repair: a transaction around the service method (count, withdrawal and audit row together), first an integration test with the real transaction on H2 that fails, a register entry with before and now, a line for
   the comparison. Then look at every other caller of a method with `Propagation.MANDATORY` for the same gap: not done yet.
2. MCEDT, automatic upload and download (`/mcedt/autoUpload`, `/mcedt/kaiautodl`): the start asks for `_admin.billing` read only, and the start of the upload copies claim files into the outbox. Each step that sends or fetches a file asks
   for write. Left as it was, on decision.
3. MCEDT, update of a file in the older interface: storing the file, sending it and discarding it ask for `_admin.billing` write at the address, before a file is stored. In a commit that no test has run yet (`wip`).
   Before it, a user with read only had the file stored on the server's disk although the operation was refused, and got the page (200) when the file was empty. Release 2026.08 has this.
4. MCEDT pages show the text of any exception, also host names and texts of the connection. The repair is a draft (`mcedt-final/McedtMessageCreator.java`): texts of the Ministry stay, everything else becomes one sentence with the incident number.
5. `/olis/pdf` prints a free text `payload` as an OLIS report. No page sends it; the branch goes with the OLIS part (decided, not done).
6. `/oneId/callback` and `/oneId/callbackContinue` refuse HEAD themselves, because a HEAD would use up the state that is good for one time. `@GetMapping` answers HEAD too: the check and its test have to stay when the classes are divided.

---

# Area: on-billing

# on-billing: findings that must not be public (rule 14)

- on-billing-s1 `/billing/CA/ON/ViewBillingONStatus` (list of invoices with patient names). Repaired. Before, the handler set `Cache-Control` four times, and only `max-stale=0` was left of it: it also replaced the
  `no-store` of `ResponseDefaultsFilter`, so a browser was allowed to keep the list. Now the page has the headers of every other page. Test: `ViewBillingOnStatusControllerUnitTest`. Recordings: header lines of this address and of its alias `ViewBillStatus`.
  In patch 1 of `on-billing`.
- on-billing-s2 `/billing/CA/ON/benefitScheduleUpload` (upload of the schedule of benefits). Repaired with the declared right. Before, the handler read the numbers of the form before it asked for its right (`_admin.billing w`): with
  an unreadable number a user without the right got the empty upload page with 200 (recorded). Nothing was stored. Now the answer is 403. `ScheduleOfBenefitsUploadController`.
- on-billing-s3 `/billing/DbManageBillingform{Add,Delete,Dx,Premium,PremiumDelete,Service}` (package `billing.web`). Repaired: the six are removed. They were older copies of the addresses below `/billing/CA/ON/`, without their checks of
  the values and without their transaction. Nothing called them.
- on-billing-s4 `/billing/CA/ON/ManageBillingform` (page of the billing forms). Repaired (on-billing-19): the page takes no text from the address. Before, it showed any text
  that stood in `errorMessage=` (encoded, so no script ran): a link could put words into the page.
- on-billing-s5 `/billing/CA/ON/{createPaymentType,updatePaymentType}`. Open, finding only (rights stay as they are). They ask `_billing w`; the form that sends them, `EditBillingPaymentType`, asks `_admin.billing w`.
- on-billing-s6 `/billing/CA/ON/AddEditServiceCode`, #7101. Repaired in patch 1 of `on-billing`: saving is a POST by declaration, a GET with the old parameters is refused.
- on-billing-s7 Upload of a remittance advice (`DocumentUploadServlet`). Repaired: the second right, `_billing` w, is asked before the file is stored, no longer before the import. No role may more or less than before.
  Test: `RaUploadControllerUnitTest`.

Not looked for: whether other pages of the module check a single patient; the calculation of claims, the claim file and the remittance import were not read for it.

---

# Area: page-servlet

# Page servlet and pages in general: findings on access and on what a log can hold

For the owner, not for the repository. Read in the source; what was tried says so.

1. **Order of the answers for input that cannot be used** (review 5086852770). A handler can have a page of its own for a refused file or an
   unreadable number. Repaired: such a page comes only where a declared right was asked before it (`FormInterceptor.mayShowPage`,
   `RefusedInputPageUnitTest`), and `CdsImportDiagnosticController`, `SubmitCdsImportController`, `CreateSmartLaunchController`, `ObecController`
   and the document upload ask their own checks first.
   Left: with a `BindingResult` a handler decides itself, and these ask `problems.hasErrors()` before a check of their own:
   `CdsExportControlController`, `CdsExportStatusController`, `CdsImportControlController`, `CdsImportStatusController`, `CdsUploadController`,
   `ProgramWaitlistController` (status 400 instead of 403), `EctConsultationFormRequestController` (goes on to `/encounter/ViewRequest`, which checks
   `_con` itself). Nothing of a patient comes out in any of them. Put their own checks first when they are converted.
   In the standard form an `@ExceptionHandler` for `UploadRefusedException` runs after the declared right, but before the checks inside the handler.
   With `@RequiresSignIn` it has to make those checks itself before it returns a page. `/eform/manageEForm` (import of an archive) needs an address of
   its own with a declared right for that reason.
2. **Pages that go on after they have sent the user away.** Tomcat discards what a page writes after `sendRedirect`, so nobody sees anything, but the
   rest of the page still runs with its queries. Repaired: `addEditTemplate.jsp`, `formXmlUpload.jsp`, `obec.jsp`, `AddMeasurementStyleSheet.jsp`.
   Left, because their controllers check a right before the page:
   - a redirect inside `<security:oscarSec>` without a `return`: `admin/billingreferralAdmin.jsp`, `appointment/appointmentstatusedit.jsp`,
     `appointment/appointmentstatussetting.jsp`, `carlosrx/SearchDrug.jsp` and `rx/SearchDrug3.jsp` (lock of one patient, `_rx$…`),
     `casemgmt/noteBrowser.jsp` (twice, one of them the lock `_eChart$…`), `encounter/Index2.jsp` (lock of one patient),
     `encounter/oscarMeasurements/TemplateFlowSheetPrint.jsp`, `oscarReport/reportByTemplate/listTemplates.jsp`, `reportConfiguration.jsp`,
     `resultReport.jsp`, `viewTemplate.jsp`, `provider/appointmentprovideradminday.jsp`. The locks for one patient first: the page of a locked chart is
     still put together.
   - `if (session.getAttribute("user") == null) response.sendRedirect(…)` without a `return`: 98 more places. `LoginFilter` answers first, so only a
     session that ends during the request gets there.
   A guard fits into `SecurityTagRedirectGatePolicyUnitTest` ("a block that sends the user away ends the page").
3. **Text of an exception in the log.** When an `@ExceptionHandler` fails itself, Spring logs "Failure in @ExceptionHandler" at level WARN with the
   exception, and its text can hold what was typed. CARLOS leaves such texts out everywhere else. No handler of this kind can fail that way today. One
   line in the Log4j configuration (logger `org.springframework.web.servlet.mvc.method.annotation.ExceptionHandlerExceptionResolver`, level error) ends it.

---

# Area: rx

# rx: findings on access (prescriptions, favourites, allergies, pharmacies, DrugRef)

For the owner, not for the repository. Read in the source of branch `rx` (5838225553), not run. Messages, ticklers and preventions: `rx-2-security.md`. The plan and the notes do not name these points. All rights are as they were in the release line.

1. **`/rx/ViewTopLinks`, `/carlosrx/ViewTopLinks`** (`prescript/gate/ViewTopLinksController`, :60 of the old class) ask for the right `_newCasemgmt.doctorName` and for none on prescriptions. The page shows the head of the prescribing
   window with the name of the patient. No page of CARLOS opens the address; it stays because of #5340. Proposal: ask `_rx` r and the right for the patient as well.
2. **A saved drug can be changed without the check for a change in between**: `ViewAddRxCommentController` and `ViewUpdateFormController` compare the version only when the request brings `originalVersion`. The pages of CARLOS always send
   it; a request without it overwrites what another provider has just saved. Proposal: a request without the version is refused with 400.
3. **Rights that do not fit together** (too strong or too weak, a decision of the owner): the list of the pharmacies needs `_rx` w, so a user who may only read prescriptions cannot look at it; the form for the reaction to an allergen
   needs `_rx` w, but saving the allergy needs `_allergy` w.
4. **No audit row** when the preferred pharmacy of a patient is chosen or its order is changed (`RxPharmacyService.setPreferredPharmacy`); the other changes of a pharmacy write one.
5. The general answer of `/rx/WriteScript` and `/carlosrx/WriteScript` to an unknown value of `parameterValue` (an empty page) comes before any right is asked (`RxWriteScriptController:264`). It shows nothing and changes nothing; it goes with the split.

---

# Area: rx-2

# rx-2, security-type points: messages, ticklers, preventions, vaccine catalogue, review of telephone numbers

Not for anything public. Everything here was read in the code, nothing was tried on a running system. Classes without package.

- rx-2-s1 `/messenger/HandleMessages` with `delete` and `boxType=3&demographic_no=<patient>` (`MsgHandleMessagesController#execute`, page `messenger/DisplayMessages.jsp`): after archiving one of his own messages the user gets the list page, and with these two
  parameters the page draws the messages of that patient. `/messenger/DisplayMessages` asks for the chart of the patient in this case (`MsgAttachmentAccess.canReadChart`, 404), this way does not. No page sends the parameters together with the button; a hand-made POST can.
  Cure: every handler that answers with `DisplayMessages.jsp` prepares the list in one private method that asks first (design of `MessageListController`, in the notes). Test: `DeleteMessage` with `boxType=3` and a chart the user may not read answers 404 and archives nothing.
  The same page is shown by `/messenger/ReDisplayMessages` (`MsgReDisplayMessagesController`), which does not ask for the chart either: same cure, same test.
- rx-2-s2 New code must read `boxType` and `demographic_no` of the message lists in the way the JSP reads them (`request.getParameter`, the first of several values). A form record joins doubled values ("3, 3"): the check would see another box than the page and be passed over.
- rx-2-s3 Uneven rights, kept as they are (they stay until the owner decides): archiving one opened message needs `_msg` read on the address (and `_msg` update in `MessagingManagerImpl.setMessageStatus`), archiving several needs `_msg` write.
- rx-2-s4 Attachments of a message (`MsgViewAttachmentController` and the two handlers that list and show PDFs): the check of the message is there; the comment of the class describes an older state. When the handlers are joined: correct the comment, add a test that a stranger gets 404 on both lists.
- rx-2-s5 `prevention/PreventionManager.jsp` and `PreventionListManager.jsp` write inside the page and ask only `_prevention` read themselves; the controllers in front of them ask write for every request, so there is no gap today. When the writing moves into handlers, each of the three needs `_prevention` write of its own, and the two pages are GET.

---

# Area: words

# Found while going through the texts (branch words)

- The nginx rate limit for the sign-in names the exact address `/login`. That is enough today: the page servlet matches
  the address exactly, `/login/`, `/LOGIN` and `/login//` have no page (checked with a small program against Spring's
  `PathPattern`), so none of them reaches the sign-in. Nothing in the repository tests this. If somebody turns on a
  tolerant match for the slash at the end, the limit can be walked around without a test failing. Proposal: one test with
  `PageServletFixture` that `/login/` gives 404. No hole now.

---

# Area: handover

# Passages about access that were taken out of the public handover folder

Only what no other `*-security.md` holds. The folder has neutral texts in these places (replacements in `S/handover/collect/replace.py`).

| File | Line | Text |
|---|---|---|
| `tables/documents-operations.tsv` | 51, `/fax/faxAction method=cancelStagedEFormFax` | "revokes the approval and deletes the staged PDF, then opens the eForm. Checks no right to the patient, only the token of the session" |
| `tables/bc-commn-operations.tsv` | 121, `/notification/create` | "archives the older notes of this kind and writes a new one; … It has no method check of its own (only HttpMethodGuardFilter stops a GET); nothing calls the address". It needs `@PostMapping` before the filter goes |
| `tables/rx-operations.tsv` | 2, `/rx/WriteScript` | "Unknown values of parameterValue get an empty page today without any right check (:264-266)" (nothing is shown or changed) |
| `tables/rx-operations.tsv` | 73, `/rx/stash action=edit` | "puts the cursor of the retired editor on one card … Works by GET today" |

---

# Plan chart, section 6

## 6. Defects
For each one: a test that shows it, the repair, a register entry. Class names here without `Ect…` and `Controller`. Of the register, D13 (uploads), D21 (limit of the immunization grid) and D26 are open for me; D83 and D84 are done in the review branch.

**500 today; right is 400 (unreadable or missing), 403 (no right), 404 (unknown) or 409** (recorded, except `*` = only read)
- Entry: editor without a patient (:649 parses before :671 answers `CM/noDemo.jsp`) → 400 with that page; `addNewIssue` :3267, `issueSearch` :3349, `makeIssue` :3374-3375 without the session form or an issue → 400 (`issueAdd`: done with chart-1, 409 with the search page); `issueDelete` :3770 of an issue that
  a stored note uses (foreign key 1451) → 409 before anything is stored.
- View: `search` :1556-1565 with only the patient; notes page without `offset` (`CM/ChartNotesAjax.jsp:210`) → 400. Chart page of the new layout for a user without `_demographic` (`CM/newEncounterHeader.jsp:100` throws inside the page) → 403 before the page.
  `CaseManagementManagerImpl:393,442` throw a plain RuntimeException for the same user (issue notes of ConsultationClinicalData) → SecurityException.
- IncomingEncounter :263,275,289,300 → 400; `/encounter/chartspace` with the patient twice → 400; guideline `detail`: :141 unreadable, :144,152 unknown, and :136-138 answers a missing one with 200 and a bare English text.
- Consultation directory: EditDepartments :97,100, EditInstitutions :109-118, EditSpecialists :115-124, DeleteServices :87, DisplayInstitution :84, DisplayService :89, AddSpecialist :131*, 276-277*, AddDepartment :89*, AddInstitution :91*; a text that is too long (1406)
  in AddService :121-128 → message.
- Flowsheet with an unknown flowsheet or item: getFlowsheet :1274-1279, addMeasurement :485-488, addPrevention :504-506, getFlowsheetItem :1244-1248 with findItem :1361-1368, getWarnings :759-761*, getTargets :997-999*. getMeasurementTypes :558-560: one missing
  validation row breaks the list; so does, in `list` :1442-1449* and getFlowsheet :1279*, an author, provider or patient that is gone (`FlowSheetCustomController:836` stores no author) → empty.
- EditMeasurementStyle :113, DeleteMeasurementTypes :99; ImmunizationSetDisplay :74 with its page :132-137 (no or unknown set → 404); CreateImmunizationSetConfig :142,165* (gap in the numbers; text too long). Solved by the split: NewMeasurementMap without values,
  RemoveMeasurementMap with all four values, MeasurementData without an action, RequestConsultation without `submission` (says "created", saves nothing), eRefer and ConsultationLookup with an unknown value.

**A refusal or failure without a word**
- **The chart opens without its notes on a packaged server** when the reason of the visit is a text the firewall misreads (a pasted link with a numeric address; from reading: prove it with the real engine first). The three GET hops are exempt (1140, 1143, 1144), but at
  every opening the window sends `reason` again by POST (`js/encounterLayout.js:83-91,340`, script:750; a new note needs it, Entry:4420) → a rule like 1144 for POST on `/CaseManagementEntry`, with a case in `check-clinical-policy.py`.
- EditInstitutions :94-101 and EditSpecialists :97-107 only log an unreadable ticked number and answer as if deleted, EditDepartments :90* stops in the middle → read all numbers before the first deletion, 400.
- ConsultationClinicalData :313-323 (missing or unknown issueType: empty 200 → 400, D26); its IOException is logged as "Authentication error" (:242,299,361,389).
- Flowsheet: the private addMeasurement :342-407 and addPrevention :409-460 only log an unreadable flowsheet; removeItem :673-736, removeWarning :793-859, removeTarget :861-934 answer `success:true` for an unknown one. `FlowsheetEditor.jsp:117-119` tests `!== undefined`
  while the answer carries `null` (:1325-1326), so Remove and Edit of a prevention do nothing.

**A wrong result**
- **`/OscarChartPrint` breaks off** for a user who may read ticklers of this patient but not in general (recorded): `EChartPrintController:214` asks for the patient, `TicklerManagerImpl.getTicklers` (:218-222, from `OscarChartPrinter:833`) in general, after the first
  bytes (:180-183). Right: finish the PDF before the headers, leave the section out when the manager would refuse. About 10 lines, no right changes.
- **Contacts in the chart** with `DEMOGRAPHIC_PATIENT_HEALTH_CARE_TEAM=false`: DisplayContacts:198 asks for `TYPE_CONTACT` a second time, meant is `TYPE_PROVIDER`, and `url` (:110) lives longer than one row: a provider in the list opens the contact that stands before
  him. `role` (:190) goes into the link without encoding (ChartSpace: `HealthCareTeamBlockLoader:140`).
- The status of issues (question 7).
- **A link deletes typed text** in the classic chart: `edit` with `note_edit=new` removes all drafts of the user for this patient in the program, by GET too (Entry:785-787, `CaseManagementManagerImpl:1214,1244`): the links "New Note"
  (`CM/CaseManagementView.jsp:383,618,646`) and the button "Show Resolved Issues" (`CM/CaseManagementEntry.jsp:505`) → only by POST, as "a link only looks" (`docs/chart-note-locks.md:51`); the button opens the note again that is open, as its counterpart :500 does. The
  new layout posts and does not change.
- `cancel` :3237-3241 deletes drafts by GET and without the write check when no `encounterDraftId` comes; both senders always send it → that branch goes.
- RemoveMeasurementMap :142-161: a remap that lacks identifier, name, type or loinc_code removes the mapping and reports success → remove(id) and remap(all four required).
- DisplayInstitution :84-91 and DisplayService :89-96 delete the old links first; an unreadable number then answers 500 and the links are lost → read all first, one transaction.
- Flowsheet: removeItem :706 (two matches leave a `null` behind), removeTarget :886-901 (ascending loops skip the next one), :1329 shows "graphable" as true also for "no" (:1247 is right), :1297 joins diagnoses with `<br/>`, shown as text.
- MeasurementData :395-400: an empty `appointmentNo` is normal (`formBCAR2020pg1.jsp:76`, `demographicMeasurementModal.jsp:263`) but writes an ERROR with a stack trace → no log line; another unreadable text → 400.
- `noteBody` (`Index2.jsp:173-174`, `CM/ChartNotesAjax.jsp:913-916,929-931`): copied unencoded into a redirect, dropped there, sent by nobody → goes. Comments out of date: `LegacyMeasurementHistory.java:47-52,133`, `eform-runtime-compat.js:501-504`, View:1686-1688.

**Analysers** (rule 15: cleared before this phase, `register/sonar.md`). Look afterwards that DisplayContacts:198 and FlowsheetController:1279 (both above) were repaired, not only silenced; the three objects in the session go with the model.

**For `register/chart-security.md`, not `chart.md`** (rule 14): the group name printed without encoding (`OM/EditMeasurementGroup.jsp:144`, `OM/ProcessEditMeasurementGroupAction.jsp:84`; changes with the model anyway), `role` in the link of a contact, what `cancel` and
`note_edit=new` could delete by GET, `noteBody`; rights asked unevenly, unchanged (rule 4): MeasurementGroupDecisionSupport and its two pages only `_admin.measurements`, the page before them also `_admin`; ImmunizationSetDisplay:70 `_prevention:w`,
InitConfigDeleteImmuSet:78 `_demographic:w`; SetupAddMeasurementType:70 and SetupAddMeasuringInstruction:71 only `_admin.measurements:w`, SetupAddMeasurementStyleSheet:67-68 `r`; IncomingConsultation:75 `_con:w`, ViewConsultationRequests:108 `_con:r`.

### Found, not changed
- Older flowsheet editor: the arrows only `alert("sort …")` (`FlowsheetEditor.jsp:98-100`), guideline "todo" (`FlowsheetController:365`): P3-153 of #7521, waits for #7034 item 399.
- 483 collected eForms have 2133 links `../oscarEncounter/oscarMeasurements/SetupDisplayHistory.do?type=X`. The `.do` address itself is served by nobody (404), and the link names no patient. Proposal, own issue: serve the `.do` form and let `eform-runtime-compat.js` add
  the patient (the synchronous reads are answered already: `LegacyMeasurementHistory.embed`, `eform-runtime-compat.js:519`).
- Notes locked with a password (question 3). Boxes `role` (`CM/CaseManagementEntry.jsp:468`, `CM/noteIssueList.jsp:339,422`) are stored nowhere and always empty; Enter in the classic one presses "Delete" (:474). The chosen view is forgotten because nobody sets
  `caseManagementViewForm` (`CM/CaseManagementView.jsp:350-362`, `prescriptions.jsp:116,120`, `current_issues.jsp:147,153`). Entry:3174: the redirect to the bill contains `&amp;status=t` literally (test it first).
- Small: `DecisionSupportSummary.java:87` address ends with `&parentAjaxId='); return false;`; ViewConsultationRequests:135 logs the raw dates with a stack trace and shows the list without them; EChartPrint:97 mutable static array; GETs that write and stay (lock of a
  new note, first use of displayMeasurements); static `getBean` in `CaseManagementViewAction`, `GroupNoteAction`.
- #5599 can remove `EctSaveEncounterController`, the seven fragments, `encounter.js`, `TimeOut.jsp`, `concurrencyError.jsp`, `setEncounterAttributes`, `EChartRevisionPersister`, `AbandonOldChart`, their texts, tests and checks.


---

# Plan rx, section 6

## 6. Defects

**Broken since the renaming of the classes, can be repaired at once**: `scripts/gap-provider-messenger-write-to-encounter-playwright-checks.js:49,73` looks for the audit text
`MsgWriteToEncounterController`; the class writes on purpose `MsgWriteToEncounter2Action` (`MsgWriteToEncounterController:188`). The check fails at :116 and its clean-up leaves rows. Right: the old
text in both lines. I found no other check with this mistake.

**To be repaired in the code phase**, each with a test and a register entry (read, not run: the test comes first)
- **D87**, 500 after a saved prevention: `prevention/review.jsp:284` calls `isHistorical`, and `toInstant()` (:1068-1069) is refused by `java.sql.Date`. The wrong class is the time of the MESSAGE, not
  the date of the prevention: `AbstractFhirMessageBuilder:137` makes it with the `java.sql.Date` of its import (:31). So the page fails for everybody who reaches it
  (`AddPreventionController:455-490`), also for a missing date, which it asks about only at :294. `DhirReviewJspBrowserIntegrationTest:94,102` uses `java.util.Date` and sees nothing. Right:
  `java.util.Date` in the builder; the page asks for the missing date first and reads both dates by `getTime()` in a method of a class; tests with `java.util.Date`, `java.sql.Date`,
  `java.sql.Timestamp`, no date, and the message of the real builder.
- D17, allergy search on its own page finds nothing: `RxSearchAllergyController:244-252` with four boxes without a value in `rx/ChooseAllergy2.jsp:229-232`, `carlosrx/ChooseAllergy2.jsp:234-237`.
- **CARLOS Rx has no firewall exclusions** (section 3): a provider who opted in (`carlosrx.enabled`, off by default) can get a 403 for ordinary clinical text.
- `AddPreventionController:199` compares the button with the English text "Save & Submit", which is translated in es, fr, pl and pt_BR: there it would only save. Solved by the address.
- `MsgMessengerAdminController:303-336`: a request to take somebody out of ONE group that lost its field `group` takes him out of ALL groups; without `member` it deletes the group. Right: 400.
- `DbTicklerMainController:135`, `DbTicklerDemoMainController:133`: a request without a known `submit_form` reactivates every ticked task, also completed and deleted ones. Ends with the addresses,
  like the blank 200 for an unknown value (D26; `RxWriteScriptController:264`, before any right is asked, `RxShowAllergyController:211`) and the 500 of `/addFavorite2` without `parameterValue`.
- `RxReasonController`: a POST without a known `method` files a reason: 405 afterwards. `AddTicklerController` writes on GET (no page uses it) → POST.
- `MsgViewMessageByPositionController:166-176`: `orderBy=status`, `linked` or an unknown value sorts by a column that this query does not have, an empty one fails in `charAt(0)`: 500 (the only caller,
  `casemgmt/navigation.jsp:165`, sends `!date`) → sort by date. What the analysers report there (java:S2077, the only one for this module) is wrong: the text comes from the fixed list of
  `MsgDisplayMessagesBean.getOrderBy:463` → `NOSONAR` with this reason.
- `RxManagePharmacyController.getPharmacyInfo:431`: blank 200 for an unknown or missing pharmacy → 404. `ViewPharmacy.jsp` (rx :72, carlosrx :78) then needs a failure handler: its text "Unable to
  retrieve pharmacy information" (rx :88, carlosrx :94) stands in the success branch.
- 500 for an unreadable number → 400: `RxManagePharmacyController.getTotalDemographicsPreferedToPharmacy` (`RxPharmacyData:282`), `ProfessionalSpecialistController:116`. `RxDeleteRxController:530`
  writes "Discontinued comment: null" into the chart when no comment was given.
- `RxRxPageSizeInfoController:93-99`: each opening of the prescribing page puts the paper size into the session here and gets the whole print window back, which nobody reads → 204.
- Unused, goes: the patient's name and four values of `ForwardDemographicTicklerController:107-130`, a field and `p()` in `RxChoosePatientController`, five collaborators
  (`AddPreventionController:96-100`), `ProfessionalSpecialistController.execute:73-95` (no address).
- `rx-fax-pharmacy-phone:253` holds back `managePharmacy2?method=getPharmacyInfo`, which no page asks for, so its race never happens. Right: `pharmacyDetails`, if the page still asks.

**Found, not changed** (go into the register with a proposal)
- **Remove the retired editor**: page (2,218 lines), script (645), `LegacySigPreviewService` (822), `RxWriteScriptForm`, its two addresses, and `reconcileRetiredSave` when no old form can be open any
  more. Read or named by `rx-legacy-editor-form.test.js`, `RxLegacyUnitParityUnitTest`, `RxAddFavoriteJspRegressionTest:50`, `RxDrugInfoLinkJspRegressionTest:67`,
  `RxDoseTextJspRegressionUnitTest:56,57,102`, `RxPatientLinkJspRegressionUnitTest:75,411,426`, `StagedSigStateMachineUnitTest`, `renal-dosing-refresh.test.js:94`,
  `xss-issue-3056-encoding.test.js:195`, `rx-drug-info.test.js:9`, `rx-limited-use-code-persistence.test.js:17`, `jsp-raw-scriptlet-baseline.txt:649`, `debian/copyright:511,520,531,549,594`,
  `NOTICE.md:89`, `docs/sig-parser.md:498,499,591,597`, `docs/rx/prescribing-quantity-calculation.md:70,80`.
- Rights asked unevenly (**by rule 14 into `register/rx-security.md`, not into `rx.md`**): the list of pharmacies needs `_rx:w` (:118); the form for a reaction `_rx:w` (`RxAddReactionController:80`),
  saving it `_allergy:w`; archiving one message `_msg:r`, several `_msg:w`; the tickler list of one patient `_tickler:w`; `ViewTopLinks` asks for no right on prescriptions (section 4).
- No firewall exclusion in either directory: `propertyValue` of `writeScriptUpdateProperty`, `text` of `writeScriptNewDrug`, `term` of `writeScriptSuggestInstructions` (finding 346 of the log).
- A card takes a course of up to nine digits and stores no end date beyond the year 9999 (`RxPrescriptionData.calcEndDate:2052`, `RxWriteScriptController:1877`); only the old form refused it.
- `ViewAddRxCommentController` and `ViewUpdateFormController` save without the check for a change in between when the caller sends no original version; our pages always send it.
- `messenger/config/MessengerAdmin.jsp:41` (comment) promises renaming of groups, no control offers it. The discontinue dialog sends `drugSpecial`, which nobody reads.
- JSPs that write to the database behind a handler that is POST only: `completeMedRec.jsp`, `setDefaultAddr.jsp`, `updateHiddenResources.jsp` (both directories). The guard for faxes in the browser
  checks does not know `/carlosrx/createcustomedpdf` (`web.xml:830`); no check faxes from there today.

**Pages of others that I change** (my addresses): `administration/leftNav.jspf:600` (`method=view`), `:698` (`method=fetch`), `admin/updateDrugref.jsp:108-115`,
`form/formRhImmuneGlobulin.jsp:612-622,672` (deletes an injection → `/prevention/DeletePrevention`). **Pages of mine that others change** (compared with their tables, no line twice): `admin` the
profile view in both prescribing pages, `chart` the notes in both tickler lists, `rx-timeline-graphs.jspf:19` and `prevention/index.jsp:819`, `demographic` both `prescribe.jsp`, `msgSearchDemo.jsp`,
`ticklerAdd.jsp:759,770`, `documents` both tickler lists, `ticklerAttachmentsDialog.jspf:74` and the form of both `Preview2.jsp` (rx :430, carlosrx :463).


---

# Plan admin, section 6

## 6. Defects

**To repair in the code phase** (rule 3; test and register entry each):
- `PPC:1191,1227,1231` stores the workload preference as `dateProperty`, billing reads `workload_management`; `:859,890` stores `rxDefaultQuantityProperty`, prescribing reads `rx_default_quantity`; `:2302,2336` stores
  `patientNameLength`, both schedules read `patient_name_length`. The three choices have no effect. Gone with question 1; otherwise use the constants of `UserProperty`.
- `providerpreference.jsp:176`: without a stored stale date the page shows "All", but the chart uses one year (`ChartNotesAjax.jsp:249`). The first save of any other preference stores `A`, and from then on every chart opens with
  all notes in full. Right: show 12 months. The same page, :1064 and :1072: text fields where a list is needed (question 1).
- `scheduletemplatecodesetting.jsp:206-218`: for a new code four radio buttons are `checked`; the browser takes the last one, "on call urgent". Right: "No".
- `scheduleholidaysetting.jsp:287-298`: Enter in the name field posts an empty operation, nothing is saved and nothing is said. Solved by question 6.
- `appointmentgrouprecords.jsp:390,397`: "Successful Addition" and "addition has failed" also after update, cancel and delete. Right: the texts `appointmentupdatearecord.msgUpdate…` and `appointmentdeletearecord.msgDelete…`,
  which exist in all five languages.
- `obarchecklistedit_99_12.jsp:76` reads the property `file_separator` that nobody sets: always 500; :96 glues the file name to `DOCUMENT_DIR` without a separator. Right: `AntenatalConfigLocation` (question 5).
- `annualreviewplanner.jsp:140`, `antenatalplanner.jsp:109,117`: 500 without `demographic_no` → 400. `annualreviewplanner.jsp:233` (lower Print button) encodes only for JavaScript inside an attribute, :201 is right.
- `appointmentprovideradminmonth.jsp:396-412`: the popup form posts every parameter twice and ignores the address it was given.
- `ManageFlowsheetsController:110-112`: a failure is only logged, the page says nothing. `setEncounterWindowSize.jsp:88` reads `encounterWindowMaximize`, the controller sets `maximize`; `setShowPatientDOB.jsp:89` and
  `setCppSingleLine.jsp:90` print the page size of the prescription list; `setQuickChartSize.jsp:89` shows the heading instead of "saved" (the four pages go with question 1).
- 500 for bad input: `SecurityUpdateController:162` (`b_ExpireSet`), `oscarCalendarPopup.jsp` (year, month, type), `appointmentsearch.jsp` (`numberOfResults`), `fixRolesOnNotes.jsp` (unknown role; also a stray `</h4>`),
  `adminbackupdownload.jsp` (`new File(backuppath)` stands before the check for null; `backup_path` not configured).
- Registered: D35, D65, D11/D81, D2/D61 are done, their tests stay. D26 (blank 200 for an unknown value) ends with the parameters. #7101: `CppPreferencesSave`.

**Found, not changed** (goes into `register/admin.md` with a proposal each):
- Rights: `_admin.securityLogReport` has no effect: both menu entries stand inside a block that needs `_admin` (`leftNav.jspf:827`, `admin.jsp:776`), and `LogReportController:113` asks for `_admin` or `_admin.reporting`. The
  schedule date popup opens with `_admin.schedule` w or `_appointment` w, its save needs `_appointment` w. `unLock.jsp` shows its button to users who may only read.
- `hide_old_echart_link_in_appointment` is read by both schedules (`ScheduleWorkspaceSettingsLoader:47,124`, `appointmentprovideradminday.jsp:282`), but no page can change it, only the REST settings.
- `providerAddRole.jsp:84-95`: renaming a role changes only `secRole`; `secUserRole` and `secObjPrivilege` hold the old name, so the new name has no rights and the old one can no longer be chosen. Not proved.
- Without a transaction: `groupnoacl.jsp:66-88` (deletes all, then adds), billing settings, deleting a schedule period (`scheduletemplateapplying.jsp:219-255`). `UserPreferenceController`: password stored before the rest
  (question 2).
- `scheduletemplateapplying.jsp:701`: the message about overlapping periods can never appear. `provideraddstatus.jsp` redirects to `/logout.htm` (one of about 30 pages).
- 405 without `Allow` in ten classes: solved by `@PostMapping`. `AppointmentStatusController` logs every call as a warning: goes down to debug when the class changes.
- Only English: `UnLockController`, `LogReportController`, `ProviderTemplateController`, `ProviderSignatureStampController` (refusals also answer 200), LotNr and `SecurityDelete` controllers, `RecurringAppointmentService`,
  `AnnualReviewEditor`, and texts in `appointmentstatussetting.jsp`, `appointmentsearch.jsp`, `providertemplate.jsp`, `groupnoacl.jsp`, `createKey.jsp`, `oscarLogging.jsp`, `admindisplaymygroup.jsp`, `setNoteStaleDate.jsp`.
- Three browser checks still look for the pages from before #7238 (read, not run): `admin-issue-editor`, `admin-issue-editor-save`, `admin-message-expiry-calendar`. The first two are rewritten with `IssueAdmin`, the third goes
  to the date field of today.

**Clean-up in classes I touch:** `PPC.updateOrCreateProviderProperties` :392 (only a test calls it), `openTypePopup()` (`addappointment.jsp:565-574`, `editappointment.jsp:685-694`), `submit(form)` in `providerPrivilege.jsp`,
`checkInput()`/`go()` in `scheduleedittemplate.jsp`, `dboperation=lotnr_search_prevention` (`lotnraddrecord.jsp:85`, `lotnrsearchresults.jsp:122`; nobody reads it), hidden fields `dateProperty.name`, `.providerNo` of the stale
date page.


