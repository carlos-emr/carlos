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

## HRM administration (written, no test has run yet)

- integration-12 Category that is gone (`/admin/SaveHrmCategory`). Before: it silently came back as a new category. Now: "Selected HRM category was not found". Tests: `HrmCategoryServiceUnitTest`, `HrmCategoryControllerUnitTest`.
- integration-13 Requests made by hand. An unreadable number, a missing `alertId` or `mappingId`, and `retrySkipped` at the old address `/admin/TriggerHrmPoll` are answered with 400. A part of the settings that cannot be created is the page
  for unexpected errors with an incident number (before: 503, or a sentence on the page).

## Found, not changed

Read in the source, not run, unless an entry says so.

- MCEDT, older interface (Administration > Billing > MCEDT): nothing can fill its own upload list (session attribute `mcedtUploads`), so its operations "remove selected" and "send" have nothing to work on. Retire the older interface?
- MCEDT: the texts of the mailbox pages are only English, as before.

## Nothing reaches it

- `/mcedt/openAutoUpload`: shows the automatic upload of the session.
- `categoryId` of `/admin/SaveHrmCategory`: no page sends it; the service can change an existing category.

## Addresses that go

For good (rule 13). #7034 with its comments, the comments of #2250 and the list of #5700 were searched: none names one of these.

| Address | What it did | Why it goes | Where its work is done |
|---|---|---|---|
| `/mcedt/download` without `method` | started the automatic download and showed the wrong page | nobody asks for it | `/mcedt/kaiautodl` |
| `/mcedt/addUpload` without `method` | dropped the file of the older interface | integration-7 | `/mcedt/addUploadFile` |
