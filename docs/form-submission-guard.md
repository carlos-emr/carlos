# Duplicate Submissions and Stale Edits

Issue #4225 found create forms that saved twice and an edit form that silently overwrote a newer
record. This page describes the two mechanisms that fix them and how to use them for another form.

## One save per rendered create form: `FormSubmissionGuard`

`io.github.carlos_emr.carlos.utility.FormSubmissionGuard` gives each rendering of a create form a
one-time token. It is held in the HTTP session and bound to a `Scope` (the form) and an optional
binding value, such as the patient a bill is for.

A classic form POST repeats itself in four ways: a double click, a double Enter, a second click
while a slow response is still out, and a reload of a result page rendered straight from the POST.
Each of these used to create a second appointment, Ontario bill, patient or consultation service.
With the guard, the first request to present a token claims it. A repeat of the same rendering
gets one of these outcomes:

| Verdict | Meaning | What the handler does |
|---|---|---|
| `PROCEED` | The token was free and is now claimed | Saves, then closes the claim |
| `ALREADY_SAVED` | The first submission saved `result()` | Writes nothing; renders the first save's own result page from `result()` |
| `UNCONFIRMED` | The first submission may have saved but recorded no result | Writes nothing; HTTP 409 asking the user to check the record |
| `IN_PROGRESS` | The first submission is still saving after a 20 s wait | Writes nothing; HTTP 409 |
| `STALE` | Not a token this session issued for this scope and binding, or it was evicted | Writes nothing; HTTP 409 |
| `ABSENT` | No token was posted | Keeps the endpoint's previous behaviour, except where every page that posts there issues a token (`Add3rdPartyPayment`, the BC correction and BC Save Bill refuse it as `STALE`) |

The browser keeps whichever response arrived last, often the repeat's. That is why
`ALREADY_SAVED` answers with the same page the first save would have shown: the popup closes, the
day sheet refreshes, and the receipt or invoice prints. Repeats that cannot reproduce that page
use `FormSubmissionGuard.refuse()`. It sets HTTP 409 and `Cache-Control: no-store` and selects a
`global.formSubmission.*` message for `/WEB-INF/jsp/common/formSubmissionRefused.jsp`. Each
guarded handler then answers with that page, `common/formSubmissionRefused`.

A later, intentional create renders the form again and gets a new token. Each confirmation page
that also offers the form issues a new token, as Add Service does, so adding another record still
works. The guard identifies repeated submissions of one rendering. It does not deduplicate records
by content.

The four add forms of the consultation directory (`/encounter/AddService`, `/encounter/AddSpecialist`,
`/encounter/AddInstitution`, `/encounter/AddDepartment`) have a scope each. `ConsultationDirectorySubmission` claims the
token before the entries are checked, so a form that is refused can be sent again. A repeat of a stored form shows the
confirmation again, with the name of the stored entry. An update carries no token: sending it again stores the same values.

The Add pregnancy form uses `PREGNANCY_CREATE`, bound to its authorized patient. Both the first
successful POST and a saved replay redirect to that patient's pregnancy history. The patient-row
lock also prevents two different forms from creating concurrent current episodes. The token is
still needed after completion: replaying an old create must not start another episode. Opening
Add again issues a fresh token for an intentional later pregnancy.

Add Clinic Message uses `CLINIC_MESSAGE_ADD` and Add Issue uses `ISSUE_ADD`, both without a binding.
`ClinicMessageController.edit` and `IssueAdminController.edit` issue the token for a new record, and
a refused form is shown again with a new one. What they record is a SHA-256 of the posted fields: a
repeat with the same fields goes to the list as the first save did, one with other fields (the user
went back and changed the text) is refused as `UNCONFIRMED`. Forms of stored records carry no token.

Manage Lookup Lists uses `LOOKUP_ITEM_ADD` for "Add", without a binding. The script of the page sends an entry and takes the
changed list and the token for the next entry out of the answer; while a change is on its way it sends no other one. A
repeat with the same list and text gets the page as the first one did, another text with a used token is refused as
`UNCONFIRMED`.

Key Pair Creation uses `LAB_KEY_CREATE`, without a binding. The answer to a new pair is the key file, and the name of a pair
cannot be used again, so a second click used to replace the file with the message that the pair exists. A repeat with the same
fields gets the file of the stored pair once more (`LabKeyPairService.storedClientKeys`), or the confirmation if the pair is
that of CARLOS itself. The browser keeps the page after a download, so the page switches its button off and offers
"Create another key pair", which opens the form with a new token. A refused form can be sent again.

The Messenger compose page uses `MESSENGER_SEND` for every way a message is written: new,
reply, reply all, forward, and a refused send shown again. `CreateMessage.jsp` issues the token
itself, so each rendering has its own. `MsgCreateMessageController` claims it before it validates
anything or takes the compose window's attachments, and stores the message and its delivery rows
in the one observed transaction. What it records for a repeat is the message id, who the message
was sent to, and a SHA-256 of what was submitted (recipients, subject, body, linked patient).
A repeat with the same digest is answered with the "message sent" page of the first send,
including the warnings that send raised after delivery (the patient link or the saved
attachments' cleanup failed, or Send and Archive could not archive the message replied to); the
repeat retries none of those steps. A
submission of the same rendering with a different digest is not a repeat: the user went back to
the page that had sent, changed the message and sent again. Answering it with the first send's
confirmation would report a message as sent that never was, so the compose page is shown again
with HTTP 409, what was submitted and `messenger.CreateMessage.msgChangedAfterSend`; that
rendering has a new token, and sending from it delivers the changed message once.

The form of a new consultation request uses `CONSULTATION_CREATE`, bound to the patient, for its three
save buttons (`/encounter/RequestConsultationCreate`, `…CreateAndPrintPreview`, `…CreateAndFax`). The spinner that covers the page stops a second mouse
click, but not a second Enter, and the print preview and the fax cover page are rendered straight
from the POST, so a reload sends the form again. `ConsultationFormRequest.jsp` issues a token at
each rendering of a new request, a refused one shown again included.
`ConsultationRequestController` claims it after the privilege checks and before it validates
anything, because the first save has used up a drawn signature and the signature check would ask a
repeat to sign again. What it records (`ConsultationCreateSubmission`) is the request's id, a
SHA-256 of the posted fields, and whether the save warned that the signature was left out. A
repeat with the same digest ends as the first save did, for the stored request: the confirmation
page with the same warning, the print preview, or the fax cover page. A submission with another
digest comes from a user who went back and changed the referral that is already saved. It is
refused as `UNCONFIRMED` (HTTP 409), whose text sends the user to the record. Updates carry
`consultationVersion` instead of a token.

Leaving a chart with its note uses `CHART_NOTE_EXIT`, bound to the patient: Sign & Save, Verify &
Sign and Bill in the chart (`ChartNotes.jsp`), and Save and Exit in the classic note editor
(`casemgmt/CaseManagementEntry.jsp`). All of them post `method=saveAndExit` to
`CaseManagementEntry`. The first save lets go of the note's lock and, when no other window needs
it, of the editor in the session, so a second click used to read that the note was not saved.
`CaseManagementEntryController.saveAndExit` claims the token before it saves and records
`ChartNoteSubmission`: the note's id, the editor on the page (`encounterDraftEditor`) and a
SHA-256 of the posted fields. The session keeps no text of the note.

- A repeat with the same digest stores nothing and closes the window, or opens billing for the
  stored note. The digest leaves out what does not change the note: the tokens, the number of the
  autosaved draft, whether the editor may be released, and Bill. Bill clicked right after Sign &
  Save therefore opens billing.
- A repeat with other text or another choice (Verify after Sign, another date or issue) is not in
  the stored note. It is refused as `UNCONFIRMED` (HTTP 409) on `closeWithError.jsp`, which shows
  the text of that click for copying. `IN_PROGRESS` and `UNCONFIRMED` show the same page, and it
  does not say that the note was not saved.
- Another editor of the same page, and a token the session does not know, save as they did before
  the guard: the note's lock and revision checks still apply, and a clinician's text is never
  refused because the session has forgotten a token.

Save in the chart (`method=save`) keeps the chart open and takes no token.

The Group Appointment page (`appointment/appointmentgrouprecords`) uses `APPOINTMENT_GROUP` for
its four group actions: Add Group Appointment, Group Update, Group Cancel and Group Delete. Group
Update needs it most: its first click removes the appointments it names and books them again, so
a second click of the same page met changed versions and was answered with the 409 appointment
conflict page, telling a user whose change had saved that nothing was saved. Each action has its own
address, and `AppointmentGroupController` holds the claim:

- It claims the posted token before anything is validated or written. A request without one is
  carried out each time.
- `AppointmentGroupService` reports `storageStarted()` before each booking of Add Group Appointment,
  which commits each on its own, or before the transaction of the other three actions commits. The
  controller calls `saved()` with the name of the action once the writes are durable, and closes the
  claim however the action ended.
- A repeat of the same action is answered with `appointmentGroupResult.jsp`, the page the first save
  ended on: the success message, a refresh of the day sheet and the popup closing. Another action of a saved rendering (Group Cancel after Group Update) is refused as
  `STALE`; the update's page would report a cancellation that never happened.
- A press that wrote nothing (nothing ticked, a rolled-back group edit, or the page's own refusal
  of a stale form) leaves the token free. A rendering that has not saved therefore still reaches
  the stale-form check, and a form another user's change overtook is answered with the 409
  appointment conflict page as before.
- The page echoes every posted field into its form. It skips a posted `carlosFormSubmission` (the
  Add Appointment form's) and renders its own.

The repeat-booking pages are not guarded this way; they keep the stored-row comparison described
under "Stale Edit Appointment forms" below.

Add a Provider Record (`admin/ProviderAddARecord`) uses `PROVIDER_ADD`, with no binding. With
automatic provider numbers (`AUTO_GENERATE_PROVIDER_NO`) a second click was given a number of its
own and added the provider twice. `ProviderRecordController` holds the claim:

- It claims the token after the privilege, method, site and phone checks. The phone error page
  posts the whole form again and carries the token with it.
- `ProviderRecordPersister` stores the provider, the sites and the billing centre in one
  transaction. It reports `storageStarted()` there before anything is written, and the controller
  calls `saved()` after the commit. A save that was rolled back, and a provider number that is
  already in use, leave the token free. After a commit whose outcome nobody knows, a repeat is
  refused as `UNCONFIRMED` instead of being told that all is well.
- A repeat with the same entries, compared by a SHA-256 of the posted fields, is answered with
  `providerSaved` (`providerAddRecordSaved.jsp`), the page of the first save. Other entries in a
  form that has saved come from a user who went back to add the next provider; they are refused as
  `STALE`, whose text says that nothing was saved.

The Ontario invoice's payments window (`billing/CA/ON/billingON3rdPayments`) uses
`BILLING_ON_PAYMENT`, bound to the invoice number. Before it, a second click of Save, a resend
after a lost response, or Save followed by Save & settle on the same page recorded the payment
again and added it to the invoice's paid total again. The window is drawn with the token, and
`billingON3rdPaymentsSave` claims it. The window posts by AJAX and reads a
JSON answer, so the verdicts are answered in that shape: `ALREADY_SAVED` writes nothing and
answers `{"ret":0}` like the first save, and `IN_PROGRESS`, `UNCONFIRMED` and `STALE` answer
`{"ret":1}` with the `global.formSubmission.*` text (`FormSubmissionGuard.messageKey`) instead of
the 409 page. Both the payment save and the status-only Save & settle run in a `TransactionTemplate`
that calls `claim.storageStarted()` first, so a rejected amount or a rolled-back save leaves the
token free for the corrected retry. The window reloads after every answer, which issues a new
token for the next payment.

`billing/CA/ON/Add3rdPartyPayment` records one payment or refund against an invoice and has no
page that posts to it yet. It uses `BILLING_ON_THIRD_PARTY_PAYMENT`, bound to `billing_no`, and is
the first guarded endpoint to refuse `ABSENT` (as `STALE`, HTTP 409): with no rendering to tie a
post to, a retried request could not be told from a new payment. A page that posts there must
issue the token. A repeat of a recorded rendering ends on the correction page without writing.

The BC billing correction (`billing/CA/BC/BillingCorrectionSubmit`, issue #7114) uses
`BILLING_BC_CORRECTION`, bound to the correction's `BcCorrectionStaging` key. The validation step
stages each correction under its own key instead of the login-wide session, so a second window's
correction can no longer replace the first's before it is submitted. The review gate issues the
token, and the review page posts it with the key. Like `Add3rdPartyPayment`, the submit refuses
`ABSENT` as `STALE`: every review page carries a token. A repeat of a submitted review ends on the
success page without writing. Because a correction is an edit, the submit also checks the stored
invoice: the entry page records a digest of the invoice header and its detail rows
(`BillingCorrectionSubmitService.rowState`, covering every field of each detail row, so an edit
made to a row in place counts too), and the submit locks the invoice row and refuses the
correction if the digest has changed. `update_date` holds only a day, so it cannot show this.

The Ontario bill correction (`billing/CA/ON/UpdateBillingONCorrection` and
`UpdateBillingONCorrectionCorrectAnother`, #7154 A18) checks the
stored bill the same way, without a submission token. The correction page posts
`correctionVersion`, a digest computed by `BillingOnCorrectionVersion` when the page renders:
the header fields the save writes, every line of the bill (deleted lines included, in id order)
and its bill-to, due-date and use-bill-to rows. `BillingCorrectionService.updateInvoice` computes
it again under the bill's row lock, right after it finds the bill, and when the two differ it
refuses the save with HTTP 409 on `billingCorrectionRefused.jsp` (reason `STALE`) before anything
is read from the posted rows or written. A second click of Save is answered the same way, because
the first save changed the bill. `paid` is left out of the digest, as are payment rows and the
payment extension rows, so a payment recorded in the Payments window while the page is open is
not a conflict. A post with no `correctionVersion` (a page opened before the check existed) is
saved unchecked. The legacy `BillingCorrectionSubmit` route is not covered.

The Ontario hospital bill (`billing/CA/ON/BillingShortcutPg2Save` and `BillingShortcutPg2SaveAndBack`) uses
`BILLING_ON_HOSPITAL_SAVE`, bound to the patient. The confirmation (`billingShortcutPg2.jsp`) issues the token each time it
is shown. `BillingShortcutPg2Service.save` writes the claims of all service dates in one transaction and calls
`claim.storageStarted()` first. A repeat writes nothing and ends as the first post did. `ABSENT` is saved, as for the bill
review.

A new category of hospital reports (`admin/SaveHrmCategory`) uses `HRM_CATEGORY_ADD`, with no binding.
The table has no unique key, so a double click stored the category twice. A repeat ends on the page of
the first save. A post without a token keeps the previous behaviour.

INR Batch Billing (`billing/CA/ON/ViewInrGenINRbilling` and `billing/CA/ON/ViewInrOnGenINRbilling`,
#7154 A8) uses `INR_BATCH`, with no binding. `BillingInrReportViewModelAssembler` issues the token
for every rendering of `reportINR.jsp`, including the one shown after a refusal. Both addresses
refuse `ABSENT` as `STALE` (HTTP 409), since every rendering carries a token. A repeat of a billed
rendering bills nothing and ends as the first post did: `ViewInrGenINRbilling` closes the window,
`ViewInrOnGenINRbilling` goes back to the report. `InrBatchBillingService` bills all rows in one
transaction, which calls `claim.storageStarted()` first. Inside it the selected rows are locked
(`BillingInrDao.findForUpdate`) in ascending id order, so two runs over the same rows queue rather
than deadlock. Each successful run records the INR source row and service date in the same
transaction as the bills. Both addresses check these records and the
row's recorded Last Bill Date. If any row was already billed for the requested date, the
whole batch is refused: nothing is written, the response is HTTP 409,
and the page is shown again with a banner (`billing.inr.alreadyBilledRows`) that counts the rows.
A post without a readable service date is refused the same way (`billing.inr.serviceDateMissing`).
A confirmed rollback frees the submission token. A source can be billed on a different,
previously unbilled day, including an earlier service day. Billing another day preserves
the recorded days. For pre-existing rows, only the Last Bill Date of an already-billed row
can be carried forward from the legacy data.

BC Save Bill (`billing/CA/BC/SaveBilling`, issue #7115) uses `BILLING_BC_SAVE`, bound to the
bill's `BcBillStaging` key. The review page (`billingCreated.jsp`) issues the token. A repeat of a
saved review ends where the first save ended, without writing: the saved page, the bill form for
"Another Bill", or a receipt for the invoices the first save stored. `ABSENT` is refused with
HTTP 409, as for the correction, because every review page issues a token. Two reviews of one
bill (two windows, or the review reloaded) hold different tokens, so the bill itself is taken for
each save: `BcBillStaging.beginSave` lets one request at a time save it, and `endSave` releases it
in a `finally`. Every store of the bill gives it a new revision, which the review page posts as
`billRevision`. A save while another save of the bill runs is refused as in progress. A review
older than the bill's last change is refused as stale (HTTP 409); that covers another review of it
already saved with "Another Bill", and a review left open while Continue was pressed again.

If Continue stores a newer draft while "Another Bill" is committing, the save keeps the newer
draft. The original request and any repeat of its token return HTTP 409 with confirmation that
the bill was saved and should not be submitted again. A final save always removes the bill
from `BcBillStaging`, even when another window has edited it. Pressing Back and
saving the bill form again is refused as an expired bill (HTTP 400) and bills nothing. The
appointment status, every line's invoice header and claim line, their archive rows and the notes
are written in one `TransactionTemplate` that calls `claim.storageStarted()` first.
`BillingmasterDAO.save(Billing)` and `save(Billingmaster)` are `MANDATORY`, so they join that
transaction instead of committing alone. A failure on a later line rolls back the earlier lines
and leaves the token free, so the corrected review can be submitted again without billing a
line twice.

### When a token is freed for a retry

The claim frees the token only when the attempt provably wrote nothing:

- The save calls `claim.storageStarted()` first inside a `TransactionTemplate` around the write
  that creates the record. A rollback (`STATUS_ROLLED_BACK`) frees the token. Any other or unknown
  outcome keeps it spent, including a commit whose acknowledgement was lost. Add Appointment
  commits the appointment and its MC number together. The Ontario bill save marks a "nothing
  saved" result rollback-only. Add Demographic wraps only the patient row, because its later
  writes run in their own transactions. Add Service wraps its single insert.
- After the commit, the handler calls `claim.saved(id)` so a repeat can render the first result. If
  a later step fails, the token stays spent and a repeat shows the first result instead of
  creating a second record. A repeat's page shows what was saved (the service name, the patient's
  name), never the repeat's own fields: those were not saved.

Claim the token before validation. Once the first save has stored a patient, the HIN check would
otherwise refuse the repeat as a duplicate of the patient it just created.

### Adding the guard to another create form

1. Add a `Scope` constant.
2. Render the token into the form as `FormSubmissionGuard.PARAMETER`. In a scriptlet page, encode
   the token for the HTML attribute: `<carlos:encode ... context="htmlAttribute"/>` or
   `SafeEncode.forHtmlAttribute(...)`. A page with a view model can get it as a model attribute
   instead (see `BillingEntryController`). A page that echoes every request parameter back
   (the Ontario bill review) must skip `carlosFormSubmission`.
3. In the `@PostMapping` handler, call `attempt()` first, after any right it checks itself. Handle
   the verdicts as in the table above, wrap the save in `try (Claim claim = attempt.claim())`, and
   answer the refusals with the page `common/formSubmissionRefused`.

`PreventionSubmissionGuard` (#4410) and `EFormSubmissionGuard` predate this class. They keep
form-specific state (the DHIR review, opener-session effects) and stay separate.

`EFormSubmissionGuard` frees a token by the same rule. When a submission fails after its storage
transaction started, `AddEFormController` keeps the token spent and answers HTTP 409 with its own
text, never the replay refusal `eform.submitUnavailable` (#4424). After a confirmed commit,
`eform.submitSavedStepIncomplete` says the eForm was saved and names the step that did not
complete: Add to Documents, the chart notes and other entries the template writes, the fax,
download or email preparation, or "a follow-on step" for work with no name of its own. When the
commit's outcome is unknown, `eform.submitOutcomeUnknown` says the save could not be confirmed.
The log records the step and `LogSafe.exceptionTrace`, never the exception's message.

### Browser checks that replay requests

`lib/mutation-families.js` and `get-reject-consult-config` replay a POST that the page already
sent once (the CSRF, authorization and WAF matrices). The replayed token is already spent, so the
families drop it (`carlosFormSubmission: null`) and replay the unguarded request. A check that
must prove the guard itself renders a new form instead. `double-submit-*` checks the rapid
activations and the reload, and `double-submit-intentional-adds` checks that a later add still
works. `appointment-group-copy-cut` presses Add Group Appointment and Group Update a second time
while the first response is held back, and expects the popup to close with one booking per
provider.

## Stale Master Record edits: `DemographicEditVersion`

The Master Record edit form posts every field, and `DemographicUpdateController` used to write all of
them back. A form opened before another user's save put that user's changes back (a cleared phone
number). For a patient whose extension rows did not exist yet, it also inserted them a second time
and failed on `uk_demo_ext` with HTTP 500.

- `DemographicEditController` renders `demographicVersion` into the form. This is a SHA-256 over the
  patient row, the `demographicExt` rows the form writes (`editedExtensionKeys()`) and the
  `demographiccust` row. A hash is used rather than `lastUpdateDate` because that column is stored
  to the second.
- `MasterRecordService.save()` runs every write in one transaction, the one to a waiting list
  included, after `DemographicDao.findForUpdate()` locks the patient row. A posted version that no
  longer matches, or that is no version at all, is refused before anything is written: HTTP 409 with
  `/WEB-INF/jsp/demographic/demographicUpdateConflict.jsp`. That page lists each field where the
  refused entry differs from the current value and links to the current record. It also offers
  to save the same entries again deliberately, after a confirmation, bound to the current version.
- Extension rows are matched to the patient's existing rows by key, never by an id the form
  posted. An unversioned save therefore cannot hit `uk_demo_ext` or touch another patient's row.
- A post with no version (an older page or a hand-built request) is saved without the check.
  Replay tooling drops `demographicVersion` for that reason.

`concurrency-demographic-edit` and `concurrency-demographic-ext-insert` pin the refusal, and
`demographic-stale-edit-recovery` pins the conflict page and both recovery paths.

## Stale Edit Appointment forms: `AppointmentEditConflict`

The classic Edit Appointment popup also posts every field. A popup opened before another user's
change wrote its stale fields back: a cancellation saved from a second popup, or a status letter
clicked on the day sheet, was silently undone.

- `editappointment.jsp` renders `appointmentVersion`, the appointment's
  `Appointment.getEditVersion()` (its `updatedatetime`, which `@PreUpdate` advances by at least one
  second on every write). A redisplay of posted fields (the patient search round trip, a
  text-length retry) keeps the version those fields came from. This is the token the REST edit
  already uses; there is no second scheme.
- `AppointmentUpdateRecordController` (Update Appt, Update & Receipt, Cancel Appt, No Show) writes
  through `ScheduleManager.updateAppointment(loggedInInfo, id, version, edit)`: `findForUpdate`
  locks the row, the version is compared, and the archive row and the update commit together.
  Delete and Cut use `ScheduleManager.removeAppointment(loggedInInfo, id, version)` the same way;
  Cut copies the form into the session for Paste only after the removal, so a refused cut leaves
  nothing to paste.
- The group page (`appointmentgrouprecords.jsp`) echoes the edit form's fields and lists each
  matching appointment with its own `appointment_version<N>`. Group Update, Group Cancel and Group
  Delete run in one transaction of `AppointmentGroupService`, which first locks and compares the
  form's appointment and every ticked row. The repeat page's `RecurringAppointmentService.apply()`
  compares the version with the anchor row it already locks.
- A stale form whose fields the appointment already holds is not a conflict: it is the second
  click on a form whose first submission was saved (the browser shows the later response). The
  action writes nothing and answers with the normal result page. The Group Appointment page cannot
  compare that way, because Group Update replaces the rows it names; it recognises the second
  click by its `FormSubmissionGuard` token instead (see above).
- Any other mismatch is refused before anything is written: HTTP 409 and
  `/WEB-INF/jsp/appointment/appointmentEditConflict.jsp` (result `editConflict`), which says that
  nothing was saved, refreshes the day sheet behind the popup and offers to reopen the appointment
  as it is now. The repeat page shows the same text in its own alert. An appointment that no longer
  exists is still answered 404.
- Copy writes nothing to the appointment, so it is not checked. A post with no version (an older
  page, a hand-built request, a replay) is saved without the check, as the REST edit does for
  clients that send no `editVersion`. Replay tooling drops `appointmentVersion` for that reason.

`concurrency-appointment-edit` pins the refusal: session A's stale Update Appt is answered 409,
stores none of its fields and leaves session B's cancellation in place.

## Stale task (tickler) edits and list actions

Two tickler screens can write over another user's change in the same way.

**Edit Tickler popup.** The popup posts the status, priority, assignee and service date it showed,
and each one that differs from the stored row is written. A popup opened before another user
completed the task would put it back to Active when it only means to raise the priority.

- `ticklerEdit.jsp` renders `ticklerVersion` (`TicklerEditVersion.of`): a SHA-256 over the fields
  the form writes, the row's `update_date` and the number of comments. `update_date` alone is not
  enough because it is stored to the second.
- `TicklerEditService.edit()` calls `TicklerManager.getTicklerForUpdate()` first in its
  transaction. `TicklerDao.findForUpdate()` locks the row and reads it again under the lock, so
  the comparison and every write (attachments, comment, fields, history) see the same tickler.
- A mismatch writes nothing: HTTP 409 and the page `ticklerEditStaleRefused.jsp`
  (sentinel `#tickler-edit-stale`). The popup shows
  `tickler.ticklerEdit.stale.error` in its error banner and in one alert, and leaves the Update
  button disabled: the form can only be reopened.
- A post with no version is saved without the comparison. Replay tooling drops `ticklerVersion`.

**Task lists.** A list loaded before another user deleted a task still shows it as Active, and its
Complete must not bring the task back.

- Each checkbox carries `data-rendered-status`. `ticklerStaleSelection.jspf` (included in the
  bulk form of `ticklerMain.jsp` and `ticklerDemoMain.jsp`) wraps the form's `submit()` and posts
  the ticked rows as `ticklerRendered` (`<tickler_no>:<status>` pairs in one field, so a long list
  does not multiply request parameters).
- `TicklerStatusController` hands the ticked tasks to `TicklerStatusService`, which calls
  `TicklerManager.updateStatusIfCurrent(..., renderedStatus, status)` for each. Under the row lock it
  returns `APPLIED`, `UNCHANGED` (the task already has the requested status) or `STALE` (the
  status is no longer the one the list showed). Without a rendered status the change is applied, except that a Deleted task is never changed to Completed.
- Stale tasks are left as they are; the other ticked tasks are still applied. The controller
  remembers the refused task numbers in the session (`TicklerRenderedStatus`) and the list it
  redirects to names each one once, with patient, message and current status
  (`#ticklerStaleSelection`). A refused task is not counted in `failCount`.

`TicklerManager.updateStatus`, `completeTickler` and `deleteTickler` (REST) are unchanged, except
that a legacy tickler stored without a patient (`demographic_no` 0 or NULL) can again be
completed or deleted: `getTicklerDemographicNoForUpdate` applies the patient-specific rule only
when the tickler has a patient. New patientless ticklers are still refused.

`concurrency-tickler-edit` and `concurrency-tickler-list-status` pin both refusals.


## Stale Security Records edits: `SecurityEditVersion`

Administration, Search/Edit/Delete Security Records, Update Record posts every control the edit
page shows (user name, provider, expiry flag and date, both PIN-lock flags, password, PIN, Force
password reset, Enable MFA), and the save, then a scriptlet in `securityupdate.jsp`, copied all of
them onto the `security` row. An administrator whose page was opened before another
administrator's save put that save back without a warning: a forced password reset, an expiry,
a lock flag or the MFA switch was silently undone (ledger finding 355).

- `securityupdatesecurity.jsp` renders `securityVersion` (`SecurityEditVersion.of`): a SHA-256
  over the values the form shows and writes and the row's `lastUpdateDate`, `passwordUpdateDate`
  and `pinUpdateDate`. The password hash, the PIN, the MFA secret and the ONE ID values never enter
  it, and none of them is logged. Because the credential change times are in it, a password or PIN
  changed elsewhere after the page was opened (the user's own change, a forced reset at sign-in,
  a hash upgrade at sign-in) also makes the page stale, as does Reset MFA, whose save stamps
  `lastUpdateDate`.
- `LoginRecordController` validates the user name and password as before (a refused value writes
  nothing and shows its message) and then calls `SecurityRecordUpdateService.update()`. In one
  transaction it locks the row (`SecurityDao.findForUpdate()`, a locking read that is refreshed),
  compares the version and writes. The write is the one the scriptlet made: the password is hashed
  only when it is not the unchanged marker, the PIN goes through `SecurityUpdatePinHandler`, the
  lock flags change only when the form says they were editable, `lastUpdateDate` is stamped, and
  no archive row is written. The action writes the same `LogAction` row after a save;
  `securityupdate.jsp` now only reports the outcome.
- A mismatch writes nothing, the new password and PIN included: HTTP 409, `Cache-Control:
  no-store`, and the result page's `#securityEditConflict` block
  (`admin.securityupdate.editConflict.*`), which says that nothing was saved and links to the edit
  page of the record as it is now (`#securityEditConflictReopen`).
- A stale form whose every value the login already holds, and which changes neither credential,
  is not a conflict: it is most often the second click of a form whose first click saved. It
  writes nothing (and no audit row) and shows the normal success message. A stale form that posts
  a new password or PIN is always refused, even on a second click: telling whether the stored
  hash already is that password would mean testing it against the hash, which the save must never
  offer. The first click's password stands, and the administrator can reopen the record to check.
- A post with no version (an older page or a hand-built request) is saved as before, under the
  same lock but without the check.

`concurrency-security-record` pins the refusal: session A's stale Update Record is answered 409,
stores none of its fields and leaves session B's Force password reset in place; reopened, the
record shows that reset and session A's change saves.
