# documents: documents and inbox, forms, fax, e-mail, eForms, laboratory

Form of `differences.md`. The entries `documents-1`, `documents-2`, … come with the code; below are the three lists that came out of the reading for the plan (`plans/documents.md`).
Everything is read in the source and not run, unless an entry says so. Line numbers: part 1 (branch `base`), 29 December 2026. Classes are named without `Controller`; pages lie below `src/main/webapp/WEB-INF/jsp`.

## Changed, for the register

- documents-1 Forwarding rules of the laboratory. The form of "Administration > Forwarding rules" sends to three addresses `/oscarMDS/ForwardingRulesUpdate`, `/oscarMDS/ForwardingRulesRemoveProvider` and `/oscarMDS/ForwardingRulesClear`.
  A change is made completely or not at all. A recipient named twice is stored once, removing the last one ends the rule, several equal rules without a recipient become one. A status other than F counts as "new", and `AUTO_FILE_LABS` also
  understands `true` and `on`. The copy of the page at `/admin/ForwardingRules` is gone. Recordings: the addresses in the form.
- documents-2 Upload of laboratory files. Each file has its own result, and the reason of a refusal stands beside it. The address answers GET with 405; before, it showed a page without a result. Recordings: the page after an upload.
- documents-3 Forwarding and signing of a report. The answer for the inbox has the headers of every other JSON answer. A refused post of a page shows the page for 403, 400 or 500. The address of the next page carries only what that
  page reads. `/lab/CA/ALL/Forward` is gone: no page sent to it. An acknowledgement of a report that was taken from its patient is logged without a patient, no longer with the number 0. Recordings: the redirect after forwarding.
- documents-4 PathNet reports. A signature and an assignment lock the routing of the report, so neither overwrites the other: an assignment that somebody else changed meanwhile answers 409 and changes nothing. A typed note that looks like
  an attack is no longer refused by the firewall. `/lab/CA/BC/ViewIndex`, `/lab/CA/BC/ViewReport` and `/lab/ViewLinkReq` answer GET only; their buttons have addresses of their own. Recordings: the addresses in the forms, POST on the three (405).
- documents-5 A number or a status of a report that is missing or cannot be read answers 400 instead of the failure page: `/oscarMDS/UpdateStatus`, `/oscarMDS/AddReportComment`, `/oscarMDS/ForwardingRulesUpdate`, `/lab/ViewLinkReq`,
  `/lab/CA/BC/ViewReport`, `/lab/CA/ALL/PrintPDF`. The label of a report answers 204, and 400 if it is blank. Recordings: the status of these requests.
- documents-6 Typed laboratory report. A date that cannot be read, or that does not exist, shows the form again with everything that was typed and the reason; before, the failure page came and all input was lost, and 30 February was
  stored as 2 March (DEF-083). The form is sent to `/oscarMDS/SaveManualLab`; `/oscarMDS/SubmitLab` is gone. `/oscarMDS/ViewCreateLab` and `/oscarMDS/ViewCreateLabTest` answer GET only, a number of a test that is no number 400.
  Test: `LabEntryControllerUnitTest`, `LabEntryControllerTestRowUnitTest`, `ManualLabEntryServiceUnitTest`. Recordings: the address in the form, POST on the two pages (405).
- documents-7 Print of a report. If the file cannot be made, the report is shown again and says so. Before, the browser stored the failure page as a PDF or RTF file with the name of the patient (DEF-082). Test: `LabPatientReadSecurityUnitTest`.
  Recordings: none.
- documents-8 The button "File" of the list of a patient's reports (`/lab/ViewDemographicLab` without a patient) files the ticked reports and documents, and says so when it is refused. Before, every try ended with 400 (DEF-084).
  Test: `scripts/lab-list-file.test.js`. Recordings: the script of the page.
- documents-9 E-mail. Each operation has its own address: `/email/SendEmail`, `/email/CancelEmail`, `/admin/ManageEmailsSearch`, `/admin/ManageEmailsResend`, `/admin/ManageEmailsResolve`. `/email/emailSendAction` is gone, and
  `/admin/ManageEmails` with `method` answers 400. `/email/emailComposeAction` answers GET only. Which of the two kinds of e-mail is sent no longer comes from the browser: the server kept it when the page was opened.
  An e-mail that cannot be opened again (not found, may still be sending) is answered with a page that says so and can be closed, no longer with JSON in the window. A status or a patient of the search that cannot be read answers 400,
  before it was an empty list. The page after "Cancel" and the page of an expired draft are pages of their own.
  Test: `EmailComposeControllerUnitTest`, `ManageEmailsControllerUnitTest`. Recordings: the addresses in the forms, the answer of a refused "Copy", POST on `/email/emailComposeAction` (405).
- documents-10 Chart note of a sent e-mail. The note and its link to the e-mail are stored together or not at all; before, a failure between them left a note that did not lead to its e-mail, and the page said that there was no note.
  Test: `EmailNoteTransactionIntegrationTest`. Recordings: none.
- documents-11 Configure Fax, saving. All accounts of a form are stored, or none; before, the ones in front of a failure stayed stored and only they were polled again at once. The page sends one account, so users see no difference.
  An account number of the page (`faxAccountId`) that cannot be read or belongs to no usable account is a 400. Tests: `FaxAccountPersisterIntegrationTest`, `ConfigureFaxJspIntegrationTest`. Recordings: none.
- documents-12 Configure Fax, "Restart Scheduler". When the server answers that the restart failed, the page says so (DEF-093); before, it waited three seconds and showed the old state. Test: `configure-fax-scheduler.test.js`. Recordings: none.
- documents-13 Configure Fax, addresses. Five instead of `/admin/ManageFax`; the state of the scheduler and the list of the received faxes are asked with GET. The page has only script files and declares it. The firewall leaves the
  password alone at the two addresses that get it. Recordings: the addresses in the page, the header `Content-Security-Policy`.
- documents-14 Manage Faxes, addresses. Eight instead of `/admin/ManageFaxes` with `method`; the local cancellation has its own (`ManageFaxesCancelLocally`), so that no value of a field decides whether the provider is asked. The table and the page only
  draw and have no program text in them; `faxStatusResults.jspf` is `faxStatusResults.jsp`, so the build compiles it. Verifying a delivery sends `outcome=DELIVERED` or `NOT_DELIVERED`; anything else is a 400, as before. Recordings: every request to `/admin/ManageFaxes`.
- documents-15 Manage Faxes, "cancel" and "resolve". Only the status and the words of the provider are written, on the row as it is then, under a lock. Before, the whole row as it was read before the provider was asked was written back, over anything
  the scheduler had stored meanwhile. Test: `FaxJobPersisterIntegrationTest`. Recordings: none.
- documents-16 Fax of an eForm or a document, addresses. Seven instead of `/fax/faxAction` with `method`: `/fax/PrepareFax`, `/fax/QueueFax`, `/fax/CancelFax` and `/fax/CancelStagedEFormFax` answer POST only, `/fax/PreviewFax`, `/fax/PreviewFaxPage` and
  `/fax/FaxPageCount` GET only. A preview is always a file that the session has prepared; the parameter `jobId` for a queued fax is gone, Manage Faxes has its own addresses. Recordings: the addresses in the cover page and in the page about missing content.
- documents-17 The same, what the user is told. Without an active account, when a document cannot be copied and when a fax is not queued, a page says so (503, 500, 400), and the page for 403 names the reason, for example that the eForm has another patient
  now; before, the reason was only in the answer of the server and never on a page. A missing or unknown kind of fax is a 400, before a 500 (DEF-094). `/documentManager/FaxDocument` with a number that cannot be read is a 400,
  before a page. Test: `FaxControllerMethodGateUnitTest`, `FaxControllerQueueUnitTest`. Recordings: the answers to these requests.
- documents-18 `/documentManager/MultiPageDocDisplay` with a `segmentID` that is no number of a document shows the page for a bad request; before, the same 400 came without a page.
- documents-19 Reading a stored document. Each view has its own address below `/documentManager/ManageDocument…`; `ManageDocument?method=display` stays for other programs. They answer GET only, `/documentManager/PatientName` also POST.
  A missing or unreadable number answers 400, a page that the document does not have 404 (both 500 before), and a document whose file is gone 500 instead of an empty page (DEF-086). In the preview of incoming documents a name with
  parts of a path answers 403. The name of a patient that the inbox adds to its list is shown as text. Test: `DocumentDisplayControllerUnitTest`, `DocumentInformationControllerUnitTest`, `IncomingDocumentPreviewControllerUnitTest`,
  `StoredDocumentAccessUnitTest`. Recordings: the addresses in lists of documents, notes, ticklers and the inbox; POST on these addresses (405).
- documents-20 Incoming documents. Turning, deleting and extracting pages have five addresses `/documentManager/IncomingDocs…` instead of the parameter `pdfAction` of `ViewIncomingDocs`; they answer POST only (405). The queue, the
  view and the entry mode are stored only when the user chooses one of them; before, every opened document stored them again, and a GET stored the usual entry mode. After a filing the page keeps the view of the window. A filing without the script answers with a redirect to the page, so that a reload does not file again. A file that cannot be moved into the store gives the page with the incident number, and stays in the queue. If a change
  fails, the message begins with the name of the file and not with its path on the server. Blanks in the name of a provider no longer stop the fast mode (DEF-075). Test: `IncomingDocumentsControllerUnitTest`,
  `IncomingDocumentsViewModelAssemblerUnitTest`, `IncomingDocumentPreferencesServiceIntegrationTest`, `IncomingDocsJspIntegrationTest`. Recordings: the form of the page, the script of its buttons, the table `property`.
- documents-21 Attachments. The window to choose attachments has three addresses (`/chooseConsultationAttachments`, `/chooseEFormAttachments`, `/chooseTicklerAttachments`) and the preview of one record six (`/previewStoredDocument`,
  `/previewEForm`, `/previewEncounterForm`, `/previewHrmReport`, `/previewLabReport`, `/previewPreparedPdf`) instead of `/previewDocs` with `method`. The three windows and the prepared PDF answer GET only (405). A missing or
  unreadable number is refused with 400 before a record is read. The log names the record of a preview that failed. Test: `AttachmentWindowUnitTest`, `AttachDocumentJspIntegrationTest`, `scripts/document-preview-retry.test.js`.
  Recordings: the addresses in the window, in consultations, eForms, ticklers and e-mails.
- documents-22 Uploading documents. The two choices of the page have addresses of their own (`/documentManager/SaveUploadDestination`, `/documentManager/SaveUploadIncomingFolder`, POST) instead of `documentUpload` with `method`;
  an unknown choice is refused with 400 and not stored. The page says when a choice was not stored (DEF-099). A document that is stored but cannot be put into the inbox or the queue is now reported in the answer: before, a
  failure in the inbox went only into the log. The inbox and the queue are written together or not at all, and the document stays in both cases. A file that breaks off while it is written leaves nothing behind. Test:
  `DocumentUploadCleanRoomUnitTest`, `DocumentUploadPreferencesServiceUnitTest`, `UploadedDocumentPersisterIntegrationTest`, `scripts/document-uploader.test.js`. Recordings: the two addresses, table `property`.
- documents-23 Inbox Hub. The form, the list, the groups of patients and the preview have an address each (`/web/inboxhub/Inboxhub`, `InboxhubList`, `InboxhubPatients`, `InboxhubView`) instead of `Inboxhub` with `method`; the
  link `Inboxhub?method=displayInboxForm`, which other pages and bookmarks use, is still answered. The fields have plain names (`status` instead of `query.status`). A missing page number means the first page and is no
  longer logged as an error; an unreadable number is refused with 400. Rights and lists are the same. Test: `InboxhubControllerUnitTest`, `InboxResultsLoaderUnitTest`, `HrmInboxVersionsIntegrationTest`,
  `scripts/inbox*.test.js`. Recordings: the three addresses and the names of the fields.

## Found, not changed

### Old page names that public eForms open

Counted by a program in 967 different public eForms. "Named": the name stands somewhere in the form, often only in a script that is copied from form to form. "Called": the form opens it, from a button or while it loads.
All of them are answered with 404, before and after the change to Spring MVC: no such page lies outside `WEB-INF` (`web.xml:868-871` gives `*.jsp` to the JSP servlet), and `LegacyPageRedirectFilter:50-57` knows three other pages.

| old name | named | called | address in CARLOS | do the parameters fit |
|---|---|---|---|---|
| `../dms/documentReport.jsp` | 237 | 175 | `/documentManager/ViewDocumentReport` | yes: `function`, `functionid`, `view`; what some forms send besides (`doctype`, `curUser`, `mode`, `parentAjaxId`) does no harm |
| `../documentManager/documentReport.jsp` | 28 | 26 | the same (both names together 237 and 179) | yes: `function`, `functionid` |
| `../lab/CumulativeLabValues.jsp` | 221 | 172 | `/lab/ViewCumulativeLabValues` | yes: `demographic_no` |
| `../lab/DemographicLab.jsp` | 235 | 132 | `/lab/ViewDemographicLab` | yes: `demographicNo` |
| `../lab/CumulativeLabValues3.jsp` | 236 | 39 | `/lab/ViewCumulativeLabValues3` | yes: `demographic_no` |
| `../form/forwardshortcutname.jsp` | 9 | 7 | `/form/forwardshortcutname` | yes: `formname`, `demographic_no`; five forms also send `formID`, CARLOS reads `formId`, so it has no effect. The forms asked for: BC-AR 2007, Growth, Rourke 2009 (the last only with its package) |
| `/oscarRx/choosePatient.do` | 238 | 108 | `/rx/choosePatient` (module rx) | not compared |

- Nearly always named, hardly ever called (named/called): `showAllergy.do` 234/1, `ticklerAdd.jsp` 234/3, `billing.do` 235/2, `SendDemoMessage.do` 234/1, `setupDxResearch.do` 234/2, `SetupDisplayHistory.do` 236/6,
  `TemplateFlowSheet.jsp` 234/1. They belong to other modules.
- Proposal: the six pages as entries of `LegacyPageRedirectFilter` (closed list, GET and HEAD only), each with a test, and a line in `docs/eform-oscar19-compatibility.md`. A small change of its own.
- `efmformfax_form.jsp` does not exist in CARLOS under any address. The `faxControl.js` that five public eForms bring with them loads it, so their fax part never appears: covid-19-physician-referral-form-richmond-hospital,
  pacific-geriatricians-referral-eform, caregiver-checklist, courtyard-gardens-richmond-b-c-standing-order-form, holy-family-outpatient-rehabilitation-referral. Proposal: say so in the same document; the fax button of the
  floating toolbar does the work.

### Things that do not work as meant

- `lab/DemographicLab.jsp:149-163,253`, button "File" (only when the page is opened without a patient, :103): it posts plain boxes to `/oscarMDS/FileLabs`, which reads `flaggedLabs` as JSON with a list `files` (`FileLabs:68-79`).
  Always 400 with JSON in the window, nothing is filed. Reported: W2B-D01-04 in #6926. Proposal: take the button away; the inbox files.
- `ForwardingRules:126-188` changes several rules one after the other without a transaction: a failure in the middle leaves half of them changed. Proposal: one method in a service.
- A clinic that already has a forwarding rule without a receiver (MED1-D09-05 in #6926; new ones will no longer come into being) keeps failing: `ProviderInboxRoutingDaoImpl:166` stops with "Missing forwarding recipient" and nothing
  is routed to that provider. Proposal: a small migration that puts "0" there, or a reader that skips such a rule.
- `/form/SetupForm?formName=VTForm` writes on a GET (recorded): the first opening of the Vascular Tracker creates missing reference data (13 rows in `measurementType`, 11 in `validations`; no patient data).
  The same shared code runs behind `encounter/displayMeasurements`, `encounter/oscarMeasurements/ViewTemplateFlowSheetPrint`, `…/adminFlowsheet/ViewEditFlowsheet` and `admin/ManageFlowsheets`. To decide once, with chart and admin:
  create the rows at the start of the application or by a migration.
- `documentManager/showDocument.jsp:756-758`: "Send to MRP" is hidden and no script ever shows it; in `MultiPageDocDisplay.jsp:337` it is visible. Proposal: show it or take it away. #7034 has an open box
  for it: "340 inbox 'Send to MRP' (hidden)".
- Stricter than needed: `CombinePDF:81` asks for `_edoc` write although it only reads (each document is checked in :155-159); the question whether a report belongs to a patient (`DmsInboxManage:174,901`) needs `_edoc` read besides
  `_lab` read. Proposal: `_edoc` read, and `_lab` read alone.

### Firewall

- Rule 1119 (`REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf:1772`, `ViewIncomingDocs`, field `documentDescription`) has no sender: the field stands in the form `forms_` (`incomingDocs.jsp:1145,1227`), which posts to `ManageDocument`,
  and that address has its own rule. The notes in `lab/CA/BC/report.jsp:333` have no rule at all, so a typed text that looks like an attack is refused. Proposal: take 1119 away and add one for the notes, with `scripts/waf`.

### Texts that exist only in English

`AddEForm:591-607`, `AnnotateDocument:112,125`, `share/javascript/TabletSignature.js:301,314`, `lab/CA/ALL/labDisplay.jsp:1335,1838`, `lab/CA/ALL/labDisplayAjax.jsp:415,521`, `share/javascript/oscarMDSIndex.js:931-945`,
`form/formselect.jsp:126,128`, `fieldnotereport.jsp:163`, `fieldnotereportdetail.jsp` (labels in :161-162, 188, 217-250, 270-281, 346, 382-415), `lab/LinkReq.jsp:230,241`, `documentManager/MultiPageDocDisplay.jsp:337-339`,
`admin/emailStatusResults.jspf:39-51`, `admin/faxStatusResults.jspf:63`, `js/manageFaxes.js:251-252,260`, and the messages of `ManageFaxes`, `ImageUpload`, `HtmlUpload`. `AddEditDocument:184` takes the language of the server, not of the
user. Proposal: keys in the five language files, together with the other pages of this kind.

### The list of changes of `main`

- `docs/testing/release-2026.08-main-changes.json`, entry `fax-cancel-message`, says `missing`. The page does show the reason that the server gives (`js/manageFaxes.js:238`); only the test of `main` is not here
  (`scripts/fax-resend.test.js`, "cancel failure alerts the server message when present …"). I write a test when `/admin/ManageFaxesCancel` gets its address. The file itself is not
  touched by this work; its entry is for the maintainers.

## Nothing reaches it

Stays as it is, with its right; for #7034. Searched: source, pages, scripts, seeds of the database, documents, ten other repositories of the project, 967 public eForms.

- `/form/AddRHWorkFlow`: only its class and `FormViewRoutes:51`.
- `/eform/efmpatientformlistsingle`: only the page itself and `RemEForm:88`, which goes back to it.
- Seven old form pages that have no row in the list of forms we ship: `formInternetAccess`, `formSatisfactionScale`, `formSelfAssessment`, `formCounseling`, `formInvoice`, `formcounsellorassessment`, `formreceptionassessment`.
  A clinic may have rows of its own that name them.
- The older inbox (`/oscarMDS/ViewSearch`, "Search All Inboxes", with its index and content page): the menu opens the newer one. Links to it stand only on its own pages (`oscarMDS/Index.jsp:125`) and on `lab/DemographicLab.jsp:240`,
  a button that shows only without a patient. #7034 has an open box for it: "retire, or link it from the Inbox Hub".
- `share/javascript/forms/form-choice-history.js`: no page loads it; only its own test, two lists of tests and `debian/copyright` name it.
- Kept on purpose although no page of CARLOS leads there, because installed eForms use them (`tables/frozen.tsv`): `/eform/attachEform` and `/eform/displayAttachedFiles` (there with `.jsp`), `/eform/efmPrintPDF` and
  `/eform/efmOpenEformByName` (also with `.do`).

## Addresses that go

404 afterwards; the first one keeps a single value. The other 18 are neither frozen nor named by an outside system: no caller in the ten other repositories or in the public eForms. Whether a clinic has a bookmark to one of them
cannot be seen from here; most of them answered nothing sensible without their parameter.

| address | what it did without its parameter | why it goes | where the work is done now |
|---|---|---|---|
| `/documentManager/ManageDocument` | update with `documentId`, otherwise "Invalid request" | each operation has its own address | 15 addresses; it stays for GET with `method=display` alone (named by a REST answer) |
| `/documentManager/inboxManage` | empty page | each operation has its own address | seven `/documentManager/InboxManage…` |
| `/documentManager/addEditDocument` | edit page with "upload error" | each operation has its own address | `UploadInboxDocument`, `addDocument`, `updateDocument` |
| `/documentManager/addEditHtml` | always 403 | each operation has its own address | `addHtmlDocument`, `updateHtmlDocument` (`addLink` stays) |
| `/documentManager/SplitDocument` | always 400 | each operation has its own address | `SplitDocumentPages`, `RotateDocument`, `RemoveFirstDocumentPage` |
| `/previewDocs` | the choice for a consultation | each operation has its own address | three `/choose…Attachments`, six `/preview…` |
| `/fax/faxAction` | POST cancels a fax, GET 405 | each operation has its own address | seven `/fax/…` |
| `/admin/ManageFaxes` | the same code: cancels | each operation has its own address | eight `/admin/ManageFaxes…` |
| `/admin/ManageFax` | empty page | each operation has its own address | `ConfigureFax`, `TestFaxConnection`, `RestartFaxScheduler`, `FaxSchedulerStatus`, `PendingIncomingFaxes` |
| `/admin/ForwardingRules` | copy of the page `/admin/labForwardingRules` | copy; the menu leads to the other one | that page and three `/admin/ForwardingRules…` |
| `/form/formname` | stores the form, then shows an error | each button has its own address | `SaveForm`, `SaveFormAndClose`, `SaveFormAndPrint` |
| `/form/BCAR2020` | page 1 | the same page as `/form/formBCAR2020pg1` | `BCAR2020Save`, `BCAR2020SaveAndExit`, `BCAR2020Print` |
| `/form/select` | the panel `/form/setupSelect` again | each operation has its own address | `ShowForms`, `HideForms`, `MoveFormsUp`, `MoveFormsDown` |
| `/oscarMDS/SubmitLab` | empty page of `/oscarMDS/ViewCreateLab` | page of another address without its data | `SaveManualLab` |
| `/email/emailSendAction` | sends the e-mail | each operation has its own address | `SendEmail`, `CancelEmail` |
| `/eform/manageEForm` | exports | each operation has its own address | `exportEForm`, `importEForm` |
| `/lab/CA/ALL/Forward` | the same as `/oscarMDS/ReportReassign` | alias; named only by a form that nobody sends (`labDisplay.jsp:1624-1641`, goes with it) | the other four names |
| `/documentManager/ViewAddDocument` | part of a page, without its frame | part of a page (`addDocument.jsp`) | `documentReport.jsp:492` includes it; `/documentManager/ViewDocumentReport?mode=add` opens it |
| `/eform/eFormAttachmentForm` | always 501, stores nothing | function that is gone | nothing; the class `UploadEFormAttachment` goes with it |

`/eform/eFormAttachmentForm` is the only one that #7034 names (record 6998908402). Its two conditions:

- "Keep it documented as an intentional rejection stub, not a working uploader": it had no field for a file, answered every call with 501 and stored nothing; no working upload is lost. This entry is the record of it.
- "Removing this route is different from deleting functioning attachment services, document models or upload validation helpers": they all stay. Only the class with its one address goes, with its lines in `page-routes.tsv` and
  `page-data.tsv`. A direct call gets 404 like any unknown address. The search for callers was repeated with the installed names in `tables/frozen.tsv` and the public eForms: none.
