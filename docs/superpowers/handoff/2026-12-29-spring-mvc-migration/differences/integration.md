# integration: sign-in and sign-out, ONE ID, MCEDT, HRM, OLIS, SMART, eReferral, DHDR

Form of `differences.md`. "Before" is the Struts version unless something else is said.

The number tells when an entry was written, not where it stands. The entries of MCEDT (1 to 7, 9 to 11, 15, 47 to 49) describe code that is here. Those of the hospital reports, SMART, ONE ID, eReferral, DHDR, OLIS and the sign-in
(14, 16 to 46) stand here from the merge of their code on; 8, 12 and 13 describe the hospital reports as well and were written before it.

## MCEDT mailbox (Administration > Billing > MCEDT Mailbox)

- integration-1 Which list the Sent and Download tabs work on (`/mcedt/sentList`, `/mcedt/sentDelete`, `/mcedt/reSubmit`, `/mcedt/downloadList`).
  - What was wrong: opening the Sent tab asked with the billing number that was last chosen on the Download tab. Delete and Submit sent what the selects of the filter said at that moment, not the list on the screen, so with a changed
    but not yet applied filter they went to the account of another billing number. After a submission the list came back without its filter. On the Download tab the page number of one billing number was kept for the next one.
  - What is right now: each tab keeps its own list with its filter. Each row's form sends the filter of the list on the screen, and the same list comes back. Another billing number, status or type starts at page 1.
  - Tests: `SentFilesControllerUnitTest`, `DownloadControllerUnitTest`, `MailboxPagesIntegrationTest`.
- integration-2 What the user is told about files that were sent (`/mcedt/uploadAndSubmitToMcedt`).
  - What was wrong: when one of several files failed, the page told only the failure and not which files the Ministry already had. A missing or blank ONEDT_SENT was noticed only after the first file had been sent; that file stayed in the
    outbox. Names and types of unequal number were answered with nothing.
  - What is right now: a message for each file that was sent, then the reason for the end. ONEDT_SENT is checked before anything is sent. A file that was sent but cannot be moved is named with "Do not send it again", and the run ends.
    Unequal names and types: nothing is sent, "Every file needs a type".
  - Also different: each file is read when its turn comes (before: all of them first). A file that has gone from the outbox by then ends the run, and those before it are sent and named.
  - Tests: `UploadControllerUnitTest`.
- integration-3 Delete Selected (`/mcedt/uploadDelete`; findings 218 and 219, #4579, #4580).
  - What was wrong: a file that could not be deleted was answered as if it were gone. Every message stood in the page three times, because the page drew all three tabs.
  - What is right now: all names are checked before the first file is deleted, a file that stays is named, and the page draws the open tab only.
  - Tests: `UploadControllerUnitTest`, `MailboxPagesIntegrationTest`.
- integration-4 Automatic upload (`/mcedt/autoUpload`, `/mcedt/autoUploadToMcedt`, `/mcedt/autoUploadSubmitToMcedt`).
  - What was wrong: sent files left the outbox only when the user pressed "Done"; whoever closed the window sent them again the next time. A reload of the page repeated its step. After a failure the page hid the results. The sentence that
    the outbox may be incomplete was gone after the first step.
  - What is right now: the session holds the run (`AutomaticUpload`), a file moves to ONEDT_SENT as soon as the Ministry has confirmed its submission, a step that was done is not done again, the table stays after a failure, and so does the
    sentence. `method=cancelUpload` ("Return", "Done") is a plain link to the menu.
  - Tests: `AutomaticUploadControllerUnitTest`, `MailboxPagesIntegrationTest`.
- integration-5 Automatic download (`/mcedt/kaiautodl`, `/mcedt/kaiautodlDownload`).
  - What was wrong: the page dropped the list after the last file, so nobody saw what became of each file. Two windows, or a reload, could fetch a file twice. A step after the end of the session failed (500).
  - What is right now: the list stays above the numbers of saved and remaining files (#7799), one step runs at a time, and a run whose session has ended says so.
  - Tests: `AutomaticDownloadControllerUnitTest`, `MailboxPagesIntegrationTest`.
- integration-6 Password for MCEDT (`/mcedt/kaichpass`, `/mcedt/kaichpassChangePassword`; findings 220 and 221, #4581, #4582).
  - What was wrong: the server stored a blank password and one whose confirmation differed. The page showed the user name "null" without a configured one. Enter in the form pressed "Cancel".
  - What is right now: the server refuses both and keeps the old password. A missing password has the text of the login record pages, one that is not confirmed the text of the page where a user changes a password. The check in the
    browser shows the same two texts. Enter changes the password.
  - Tests: `PasswordControllerUnitTest`, `MailboxPagesIntegrationTest`.
- integration-7 Upload form of the older interface (`/mcedt/uploads?method=addNew`, `/mcedt/addUpload`).
  - What was wrong: the older interface had a form of its own for the same work. It asked for a type and a description that nothing used, because the file goes to the outbox of the mailbox.
  - What is right now (answer 2): "Add File" opens the upload form of the mailbox. The file lies in the outbox and stands on the Upload tab, which "Cancel" shows as well. Nothing new talks to the Ministry.
  - Tests: `McedtOlderUploadJspIntegrationTest`, `UploadControllerUnitTest`.
- integration-47 Sent files of an earlier year (`/mcedt/uploadAndSubmitToMcedt`, `/mcedt/autoUploadSubmitToMcedt`; DEF-237).
  - What was wrong: claim files get the same names every year. A file sent by hand stayed in the outbox when ONEDT_SENT had one with its name, and the page said not to send it again. The automatic upload deleted the older file.
  - What is right now: both keep the older file under a name with its date (`HA123456.001` becomes `HA123456-2025-06-15.001`), and the new one takes its place.
  - Tests: `UploadControllerUnitTest`, `AutomaticUploadControllerUnitTest`.
- integration-56 List of the resource types on the Sent and Download tabs. Before: it was asked for with every list. Now: only after a list has come. When the Ministry refuses the first list, "Resource Type" offers "All" until the next one.
  Tests: `SentFilesControllerUnitTest`, `DownloadControllerUnitTest`.
- integration-48 HTTP methods and rights of the MCEDT addresses, both interfaces.
  - Before: nearly every address took GET and POST, and an operation that sends, stores or deletes asked for the right to write itself, after the request had been read.
  - What is right now: a page is opened with GET, an operation is sent with POST; only `/mcedt/mcedt` takes both, because operations end there. The address of such an operation needs the right to write, before the request is read.
    Only `/mcedt/addUploadFile` and `/mcedt/updateAddRequest` take a file. `/mcedt/openAutoUpload` never had an operation and no longer looks for one (before: 400).
  - Tests: `MailboxOperationUnitTest`, `UploadControllerUnitTest`, `PageRouteTableUnitTest`.

## Pages of one province

- integration-8 Pages of another province (`@OnlyInProvince`; the HRM administration and `/hospitalReportManager/ViewFetchReports`, `/hospitalReportManager/FetchReports` so far).
  - Before: the controller looked at the province after the right, so a user without the right got 403 for a page that this installation does not have.
  - What is right now: a page of another province answers 404 for every HTTP method before the right is asked.
  - Tests: `PageHandlerMappingUnitTest`.

## Older MCEDT interface

- integration-9 List after a failure (`/mcedt/mcedtSubmit`, `/mcedt/mcedtDownload`). Before: a submission or a download that failed showed an empty list, and a file without content broke the archive. Now: the list with the reason; the archive is
  complete before the first byte goes out. When the connection to the Ministry cannot be made, the page says so (before: the page for unexpected errors). The first list asks for page 1 (before: for no page, which the page showed as 1).
  Tests: `ResourceControllerUnitTest`.
- integration-10 Files of an update (`/mcedt/update`). Before: the page showed the files of the last visit, whatever files were chosen, and refused numbers larger than an int. Now: other numbers are loaded anew, and every whole number is taken.
  Tests: `UpdateControllerUnitTest`.
- integration-11 "Remove selected" with nothing ticked (`/mcedt/uploadsRemoveSelected`). Before: 500. Now: the page. Tests: `UploadControllerUnitTest`.

## MCEDT, both interfaces

- integration-15 Text of a failure on the MCEDT pages. Before: the text of any exception stood on the page, also the names of hosts and the texts of a broken connection. Now: an answer of the Ministry and the texts of CARLOS stand
  there as before. For everything else the page says "An unexpected error occurred" with a reference number, and the log has the failure under the same number, without its text. Tests: `McedtMessageCreatorUnitTest`, `DelegateFactoryUnitTest`.
- integration-49 Other texts of the mailbox. A download that failed says "Unable to download selected resources" (before: "Unable to load resource list"). A file that the Ministry refuses when it is submitted again on the Sent tab is
  shown with its number and name and the code of the answer (before: the text of the answer alone). A file type that the Ministry's list does not have is shown by its code (before: an empty cell). A name that "Add" refuses stands
  after "Unable to add selected resources to outbox:" (before: the reason alone). Tests: `DownloadControllerUnitTest`, `SentFilesControllerUnitTest`, `UploadControllerUnitTest`.

## HRM administration

- integration-12 Category that is gone (`/admin/SaveHrmCategory`). Before: it silently came back as a new category. Now: "Selected HRM category was not found". Tests: `HrmCategoryServiceUnitTest`, `HrmCategoryControllerUnitTest`.
- integration-13 Requests made by hand. An unreadable number, a missing `alertId` or `mappingId`, and `retrySkipped` at the old address `/admin/TriggerHrmPoll` are answered with 400, and so is an outcome in the address of the settings or the
  categories that CARLOS does not know (before: a sentence on the page, the usual value, or nothing). When a part of the settings cannot be created, a change is the page for unexpected errors with an incident number (before: 503, or a sentence);
  the settings page itself says, as before, that its tables cannot be read. The way back to a page after a change is a 302 (before: 303), as everywhere. Tests: `HrmConfigControllerUnitTest`, `HrmCategoryControllerUnitTest`.
- integration-50 Mapping of report types to a category (`/admin/SaveHrmSubClassMapping`). Before: the table has no unique key, so two administrators who saved the same mapping at the same moment stored it twice; which of the two counted was
  the older one, whatever was saved later. Now: such changes follow each other, and the second one replaces the first. Test: `HrmCategoryDaoLockIntegrationTest`.
- integration-55 New category (`/admin/SaveHrmCategory`). Before: a double click stored it twice. Now: a page stores its form once, and the second click ends on the page of the first. If CARLOS cannot tell whether the first click has
  stored it, the second one gets the page that asks to look first (409). Tests: `HrmCategoryControllerUnitTest`, `HrmCategoryServiceUnitTest`, `HrmPagesIntegrationTest`.

## Changes of a hospital report

- integration-14 `/hospitalReportManager/Modify` with `method=`, now one address for each change (`/hospitalReportManager/ModifySignOff` and eleven more). Before: an operation that nobody knows got a JSON refusal with 400, and upper or lower case did not matter. Now: an unknown address is 404 in every case. The answers carry the headers of every other JSON answer; `X-Content-Type-Options` comes from the web server alone. The refusal of a description that is too long is in the language of CARLOS's pages (before: that of the browser). Tests: `HrmReportModifyControllerUnitTest`, `HrmReportMutationServiceUnitTest`.
- integration-18 "Mark as Independent Report" (`/hospitalReportManager/ModifyMakeIndependent`; before `method=makeIndependent`). Before: the later versions of the report were read before their rows were locked, and written back whole. What a
  colleague had stored in one of them in the meantime, for example a description or a category, was lost without a word. Now: each version is read after its row is locked. Test: `HrmIndependentReportIntegrationTest`.
- integration-27 Opening a hospital report (`/hospitalReportManager/Display`). Before: "viewed" was stored by writing the whole row of the provider back, so a sign-off that the provider stored in another window at the same moment was lost.
  Now: only the mark itself is written. Test: `HrmDataLayerIntegrationTest.shouldMarkOnlyTheRowsOfTheProvider_withoutTouchingTheirSignOff`.
- integration-19 The list of the hospital reports of a patient (`/hospitalReportManager/ViewDocList`). Before: when CARLOS could not reach one of its own parts, the page said that the patient has no reports. Now: the error page
  with its incident number. Test: `HrmReportControllerUnitTest.shouldNotShowAnEmptyList_whenTheReportsCannotBeRead`.
- integration-20 Print of hospital reports (`/hospitalReportManager/PrintHRMReport`). Before: the audit log said "print" also when the reports could then not be put together into one PDF, and the error page had no incident number. Now: the
  audit row is written when the PDF is complete, still before its first byte is sent, and the error page has its number. Tests: `HrmReportPrintServiceUnitTest`, `HrmReportControllerUnitTest`.

## List of hospital reports and the category of a report (`/hospitalReportManager/hrm`)

- integration-16 Audit of a category. Before: saving the category of a report wrote two rows into the audit log, one of them without the chart and without the former category. Now: one row with both. Test: `HrmInboxListAndCategoryControllerUnitTest`.
- integration-17 Refused requests. Before: `method=getConfidentialityStatement` and `saveConfidentialityStatement`, retired in 2026.08.0-alpha14, got 410; a missing right to save got 403 with an empty JSON object. Now: the address takes no `method`
  at all and answers 400, and a missing right is the page with status 403, as everywhere. An unreadable page, length or order is the page for a wrong request or one text for all of them (before: a JSON text for each field). Tests: `HrmInboxListAndCategoryControllerUnitTest`, `scripts/hrm-retired-statement-playwright-checks.js`.

## Administration of SMART applications (`/admin/smart/viewClients`)

- integration-21 Refusals. Before: switching an application that is gone on or off was the page for unexpected errors (500), and a request that did not say "on" or "off" switched it off and ended its access. Now: 404 and 400. A refusal of the
  SMART administration has an incident number in the log, and its status as before. Tests: `SmartAdminControllerUnitTest`.
- integration-22 Signing keys. Before: the page offers the signature type RS384, and choosing it was answered with 400; "The signing key was withdrawn" was also the answer for a key that does not exist. Now: RS384 makes a key, and an unknown
  key is 404. A key that was withdrawn before still gets the confirmation, so a double click does no harm. A key is withdrawn at `/admin/smart/withdrawKey` alone: `/admin/smart/rotateKey` with `actionMode=deactivate`, which no page sent, is 400.
  Tests: `SmartAdminControllerUnitTest`, `SmartAdminServiceIntegrationTest`.
- integration-23 Settings (`/admin/smart/saveConfig`). Before: nothing on the page said that they were saved. Now: "Your change was saved." After every change of the SMART administration the way back to the page is a 302 (before: 303), as
  everywhere. Test: `SmartAdminControllerUnitTest`.

## Administration of ONE ID (`/admin/oneId/settings`, `/admin/oneId/recovery`, `/admin/oneId/uao`)

- integration-24 Organisations of a clinician (UAO). Before: the assignment was read before its transaction began and written back whole. What a colleague had stored in between, for example another name, was lost without a word. Now: the row
  is read and locked in the transaction that changes it. The parameter `active`, which no page sends, is gone: saving puts the assignment in force, and "Deactivate" ends it. Tests: `OneIdUaoAssignmentServiceUnitTest`, `OneIdAdminUaoIntegrationTest`.
- integration-25 Requests made by hand. Outside Ontario the pages are 404 for everybody (before: 403 without the right). A link to a page that names an `operation` is 400 (before: 405); a link with other values of a form shows the page and
  changes nothing (before: 405). A number that cannot be read is 400 (before: a sentence on the page). An unknown operation is 404; before, the settings page took it for "save the draft" and the UAO page for "save". Tests:
  `OneIdAdminSettingsControllerUnitTest`, `OneIdAdminRecoveryControllerUnitTest`, `OneIdAdminUaoControllerUnitTest`.
- integration-26 Settings without a stored draft. Before: a draft text of spaces was the page for unexpected errors. Now: the default draft, as with no text. Test: `OneIdAdminSettingsControllerUnitTest`.

## Sign-in, account and link with ONE ID

- integration-28 Cancel on the page that confirms a link. Before: Confirm and Cancel were one address with `decision`. Now: Cancel posts to `/oneId/linkCancel`, Confirm to `/oneId/linkConfirm`; a request that still sends `decision` is 400.
  Tests: `OneIdLinkControllerUnitTest`, `OneIdSupervisedLinkJspIntegrationTest`.
- integration-29 Choosing an organisation for a connection that waits for it. Before: the choice and its audit record were one transaction and putting the connection into use another, so a fault in between left a connection that had an
  organisation and was not in use. Now: both or neither. Where the connection ended in between, the answer is the status page with "UAO_NOT_AUTHORIZED" (before: "CONCURRENT_GRANT_TRANSITION"). Tests: `OneIdAuditTransactionIntegrationTest`,
  `OneIdUaoSelectControllerUnitTest`.
- integration-30 Requests made by hand. Outside Ontario the two log pages of the administration, the account page, connect, disconnect, unlink and the addresses of the link are 404 for everybody (before: 403 without the right). A link to the
  choice of an organisation or to the local proof that carries values of the form shows the page and changes nothing (before: 405). Tests: `OneIdAccountControllerUnitTest`, `OneIdAdminAuditLogUnitTest`, `OneIdUaoSelectControllerUnitTest`,
  `OneIdDirectChallengeControllerUnitTest`.
- integration-51 HEAD at the two addresses to which a sign-in with ONE ID comes back (`/oneId/callback`, `/oneId/callbackContinue`). Before: it was answered as a GET and used up the state or the ticket, so that the sign-in itself failed
  afterwards. Now: 405, and nothing is used up. GET and POST are as before. Test: `OneIdPublicEndpointsControllerUnitTest`.

## eReferral and eConsult

- integration-31 Decision about a correction that waits beside the referral. Before: "use the correction" and "keep the values" were `/ereferral/reconcileCorrection` with `decision`. Now: they post to `/ereferral/decideOnCorrection`; the old
  address only ends the review of a correction that has replaced the values already, and answers 400 with `decision`. The decision and its audit entry are stored together (before: the entry in a transaction of its own, afterwards). Tests:
  `EReferralWorkflowActionUnitTest`, `EReferralMessageExchangeIntegrationTest`.
- integration-32 Refusals in the access log. Before: only the pages, the PDF and a message wrote an entry when the chart of the patient is closed to the user. Now: revoking, converting and the decision about a correction do so as well. Who
  may do what is as before. Tests: `EReferralAccessAuditUnitTest`, `EReferralDirectMessagingAndRevocationUnitTest`.
- integration-33 Outside Ontario. Before: 403 without the right, with an entry in the access log, else 404. Now: 404 for everybody and no entry. Tests: `EReferralSettingsUnitTest`, `EReferralAuditLogUnitTest`, `EReferralWorkflowActionUnitTest`.
- integration-34 Settings (`/admin/ereferral/viewSettings`). Before: a number of retries that cannot be read became 5. Now: 400, and nothing is saved. Before: the two audit entries were written after the settings were stored. Now: with
  them, so settings are never stored without their entry. Test: `EReferralSettingsUnitTest`.
- integration-52 Requests made by hand, and the way back. An empty `after` in the audit log is the first page (before: 400). `/ereferral/reconcileCorrection` does not read `correctionReceived` and `contentApplied` any more (before: 400 without
  `decision`); they belong to the decision. The way back to a page after a change is a 302 (before: 303), as everywhere. Tests: `EReferralAuditLogUnitTest`, `EReferralWorkflowActionUnitTest`.

## DHDR (medication history of the province)

- integration-35 Outside Ontario. Before: 403 without the right, else 404. Now: 404 for everybody, on every DHDR address, before the right is asked. Tests: `DhdrWebActionsUnitTest`, `DhdrConsentActionsUnitTest`, `DhdrAuditActionsUnitTest`,
  `DhdrSettingsActionsUnitTest`, `DhdrRxLinksActionUnitTest`.
- integration-36 Printout that cannot be made (`/dhdr/print`). Before: an empty answer 503. Now: the page for unexpected errors with an incident number, and the log has the failure under the same number. Test: `DhdrWebActionsUnitTest`.
- integration-37 Saving the settings (`/admin/dhdr/settings/save`). Before: the way back to the page was a 303. Now: 302, as everywhere. Test: `DhdrSettingsActionsUnitTest`.

## OLIS (laboratory results of the province)

- integration-38 Outside Ontario. Before: 403 without the right, else 404. Now: 404 for everybody, on every OLIS address, before the right is asked. Test: `OlisWebActionsUnitTest`.
- integration-39 Settings and polling target (`/admin/olis/settings/save`). Before: the settings were stored, then the target in a second step; a failure in between left the new settings with the old target. A poll that moved the start of
  the target while the page was saved was set back. Now: both are stored or neither, and the target is locked and read again before it changes. Test: `OlisSettingsTransactionIntegrationTest`.
- integration-40 Printing (`/olis/pdf`). Before: a report could also be sent in the request (`payload` with `format`), and printed as if it came from OLIS; a stored laboratory report (`labNo`) could be asked for with POST. Now: a stored
  report by a link, a result of the search by its handle; anything else is 404. No page used the others (DEF-240). Test: `OlisWebActionsUnitTest`.
- integration-41 Requests made by hand. A number that no page lets a user type is 400 when it cannot be read (before: as if it were missing). Marks such as `enabled` count only as `true`, which is what the page sends (before: also "on" and "1"). A code list is taken only
  from the field `nomenclatureFile` (before: any file, or the text `nomenclatureContent`, which no page sends). `returnTo` is gone from the search page; nothing read it (DEF-241). Test: `OlisWebActionsUnitTest`.
- integration-42 Changes of the administration. Before: the way back to the page was a 303. Now: 302, as everywhere. Tests: `OlisWebActionsUnitTest`, `OlisPollingSettingsIntegrationTest`.
- integration-53 The two reports of the administration (`/admin/olis/consentReport`, `/admin/olis/transactionLog`). Before: a mistyped patient number, for example a health number, was dropped without a word, and the page listed the entries of
  all patients. The page offers up to 500 rows, and 200 came at most. Now: the page says at the field that CARLOS's own patient number is needed and no health card number, keeps what was typed and lists nothing; 500 rows are 500. A number that is short
  enough to be a patient number is taken as one. The audit log of eReferral (`/admin/ereferral/viewAuditLog`) has the same sentence. Tests: `OlisWebActionsUnitTest`, `OlisConsentReportJspIntegrationTest`,
  `OlisTransactionLogJspIntegrationTest`.
- integration-54 Automatic polling. Before: a poll read the row of its target and wrote it back whole. If an administrator switched the target off or changed it in that moment, the poll undid it. Now: the poll reads the row with a lock, and the
  change of the administrator comes before or after it. Test: `OlisPollingIntegrationTest`.

## Sign-in and sign-out

- integration-43 Signing out (`/logout`). Before: a value `method=failure` or `method=sessionTimeout` chose another way out, which no page sent; an audit entry or a ONE ID session that failed to end was passed over in silence. Now: one way out, and
  the log names the failure without personal data. The sign-out itself goes on as before. Test: `LogoutControllerUnitTest`.
- integration-44 Reset of a user's second factor (Administration > Security record). Before: `/securityRecord/mfa` with `method=resetMfa`. Now: `/securityRecord/mfaReset`. A missing or unreadable `securityId` is 400. Test: `MfaControllerUnitTest`.
- integration-45 Agreement of the sign-in page (`/admin/uploadEntryText`). Before: a link that carried values of the form was answered with 405. Now: it shows the page and changes nothing. If the validity cannot be committed, the former text comes
  back as well. Test: `UploadLoginTextControllerUnitTest`.
- integration-46 The clinic's pictures of the sign-in page (`/loginResource/clinicLogo.png`). Before: the name in the address was decoded twice, so that `+` stood for a space. Now: once; the pages use two fixed names without one. Address, status,
  type and headers stay. Tests: `LoginResourceControllerUnitTest`, `WebXmlServletMappingUnitTest`.

## Found, not changed

Read in the source, not run, unless an entry says so.

- MCEDT, older interface (Administration > Billing > MCEDT): nothing can fill its own upload list (session attribute `mcedtUploads`), so its operations "remove selected" and "send" have nothing to work on. Retire the older interface?
- MCEDT: the texts of the mailbox pages are only English, as before.

## Nothing reaches it

- `/mcedt/openAutoUpload`: shows the automatic upload of the session.
- `categoryId` of `/admin/SaveHrmCategory`: no page sends it; the service can change an existing category.

## Addresses that go

For good (rule 13). #7034 with its comments, the comments of #2250 and the list of #5700 were searched: none names one of these. The rows of SMART were not looked up there: their addresses exist since 21 December 2026.

| Address | What it did | Why it goes | Where its work is done |
|---|---|---|---|
| `/mcedt/download` without `method` | started the automatic download and showed the wrong page | nobody asks for it | `/mcedt/kaiautodl` |
| `/mcedt/addUpload` without `method` | dropped the file of the older interface | integration-7 | `/mcedt/addUploadFile` |
| `/admin/smart/revokeGrants` without `scope` | answered 400 | each choice has an address of its own | `/admin/smart/revokeGrantsAll` and three more |
| `/admin/smart/rotateKey` with `actionMode=deactivate` | ended a signing key, and left the server without one when it was in use | no page sends it | `/admin/smart/withdrawKey`, which makes a new key then |
| `/admin/smart/saveClient` with `actionMode=toggle` or `enabled` | switched an application on or off | no page sends it | `/admin/smart/setClientEnabled` |
| `/hospitalReportManager/Modify` | changed a report (`method=`) | integration-14 | twelve addresses `/hospitalReportManager/Modify...` |
| `/ereferral/downloadPdf` | a PDF of the referral with fewer parts than the packet | no page links to it | `/ereferral/printPacket` |
| `/securityRecord/mfa` | reset the second factor of a user (`method=resetMfa`) | integration-44 | `/securityRecord/mfaReset` |
| `/closenreload` | a page that closed its window | no page, script or document names it, and GET was refused | nowhere |
