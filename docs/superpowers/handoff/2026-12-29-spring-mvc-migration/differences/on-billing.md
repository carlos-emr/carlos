# on-billing: Ontario billing

Form of `differences.md`. "Before" is the Struts version unless something else is said. Classes are named without `Controller`; pages lie below `src/main/webapp/WEB-INF/jsp`.

- on-billing-1 `/billing/CA/ON/OnAddEdit3rdAddr` (editor of the bill-to addresses), save of an address that the search has found, with a missing or unreadable `id`. Before 500, now 400; nothing is written in either case.
  Addresses: `/billing/CA/ON/OnAddEdit3rdAddrSave`. Test: `ThirdPartyAddressControllerUnitTest`. Recordings: not seen (no story sends such an `id`).
- on-billing-2 `/billing/CA/ON/ViewOnSearch3rdBillAddr` (window in which a bill picks a bill-to address). "Previous Page" and "Next Page" lead to the neighbouring pages of the result. Before, both sent the search
  form of the top without its keyword, and with a script error, because the buttons were named `submit`. "Results based on keyword(s)" and "No results were found" appear only after a search. An address without a postcode
  has its phone number on a line of its own. The fields `param2`, `orderby`, `limit2` and `submit` are gone: no page ever opened the window with `param2`. `limit1` that is no number: before 500 or page 1, now 400.
  Test: `OnThirdPartyBillingAddressSearchViewModelAssemblerUnitTest`, `ThirdPartyAddressPagesJspIntegrationTest`. Recordings: the page itself, in every phase that opens it.
- on-billing-3 `/billing/CA/ON/AddEditServiceCode` (OHIP service codes and their fees). "Save" and "Add Service Code" work in every language: before, the translated text of the button was compared with the English one, so in
  French, Spanish, Polish and Portuguese nothing was saved. A save without a search names the code and leaves it in the box; before, the box was empty. An entry number that cannot be read: before the failure page of
  Ontario billing (save) or a message (choose), now 400. Search, Entry, Save and Add answer GET with 405 (#7101). As before: a refusal is red, and a fee stored as `.00` beside a percentage is shown empty, so that it can be saved again.
  The list "Style" offers the styles of the clinic on every page; before, it had only "None" until a code was searched.
  Addresses: `/billing/CA/ON/AddEditServiceCode{Search,Entry,Save,Add}`. Test: `ServiceCodeControllerUnitTest`, `ServiceCodePersisterUnitTest`, `AddEditServiceCodeViewModelAssemblerUnitTest`, `ServiceCodePagesJspIntegrationTest`.
  Recordings: the page after every search and save (form, colours).
- on-billing-4 `/billing/CA/ON/ViewBillingONEditPrivateCode` (private service codes of the clinic). Changing or deleting a code that is no longer there says so; before, "is updated" and "is deleted" were shown although nothing had
  happened. A refusal is red (`alert-danger`; the class `alert-error` does not exist), names the code and leaves it in the box. A code without a stored GST flag shows the box without a tick.
  Addresses: `/billing/CA/ON/BillingONPrivateCode{Search,Save,Add,Delete}`. Test: `PrivateServiceCodeControllerUnitTest`, `ServiceCodePersisterUnitTest`, `BillingOnEditPrivateCodeViewModelAssemblerUnitTest`, `ServiceCodePagesJspIntegrationTest`.
  Recordings: as on-billing-3.
- on-billing-5 `/billing/CA/ON/ViewBillingONFavourite` (favourites, "super codes", of the billing form). A share typed as `.85` is stored as `0.85`, nothing else is changed in a number: before, a new favourite with the share `100` was
  stored with `1000`. Diagnoses are stored also when the first box is empty. A search without a name asks for one. A name found in another spelling ("flu" for "Flu") can be saved. A name that somebody else has added since the search
  is refused, before there were two favourites of this name. The page checks all twelve rows for a valid code, before ten. The questions of the page ("Are you sure ...") are in the language of the page, before in the first
  language of the browser.
  Addresses: `/billing/CA/ON/BillingONFavourite{Search,Save,Add,Delete}`. Test: `BillingFavouriteControllerUnitTest`, `BillingFavouriteServiceUnitTest`, `BillingOnFavouriteViewModelAssemblerUnitTest`,
  `BillingFavouritePageJspIntegrationTest`. Recordings: the window (names of the fields and buttons).
- on-billing-6 `/billing/CA/ON/billingON3rdPayments` (payments window of a third-party invoice). Amounts carry `$` whatever language the server runs in; before, the currency sign of the server's own language. An invoice with a
  stored fee that is no number shows that row with "Amount unreadable"; before, the whole window was a failure page. A row whose service a correction has taken off the bill since the window was opened is refused and nothing is
  recorded; before, its payment counted in the total of the invoice, although the window did not list the service any more. A row with an unknown kind of payment is refused as well; before, it was left out without a word and the rest of the
  payment recorded. A payment number that cannot be read: before the empty payments page with status 200, now 400; a payment
  that does not exist: before the same, now 404. A deletion ends with a redirect to the window, so a reload does not send it again. The list answers only GET.
  Addresses: `/billing/CA/ON/billingON3rdPayments{Save,View,Delete}`. Test: `BillingOnPaymentsControllerUnitTest`, `BillingPaymentSaveServiceUnitTest`, `BillingOnThirdPartyPaymentsViewModelAssemblerUnitTest`,
  `BillingOnThirdPartyPaymentDetailsViewModelAssemblerUnitTest`, `BillingOnPaymentsPagesJspIntegrationTest`. Recordings: the window (names of the fields), the window of one payment.
- on-billing-7 `/billing/CA/ON/BatchBill` (batch billing: the list of patients who are billed for the same service again and again). The service date is filled in as `2026-04-09`, before `2026-4-9`. A service date that cannot be
  read, or none, brings the page back with "The service date is not valid" and the rows still ticked; before, the failure page of Ontario billing. A date that does not exist (`2026-02-30`) is refused; before, it was billed as 2 March.
  The messages are in the language of the page, before always English. When the list cannot be shown again, the page with the reason has the title "Batch Billing" and stays open; before, it was called "Batch Saved" and closed itself
  after five seconds. A refused row whose entry was changed in the meantime (another diagnosis) is still named by its number, whatever the reason. A ticked row that cannot be read (no page sends one): the failure page of Ontario
  billing, before the same with another sentence when billing, and a 500 when removing. Generate and Remove are buttons that send the form to their own address, so they work without a script (Remove then does not ask); Enter in
  the date field bills, as before. A POST to `BatchBill` itself, or with an unknown `method`, billed the ticked rows; now 405.
  `BatchBillAdd`, which no page offers: a missing or unreadable patient number or time answers 400, before a sentence with status 200; a time that does not exist is refused, before it was moved to the next day.
  Addresses: `/billing/CA/ON/BatchBill{Generate,Remove,Add}`. Test: `BatchBillingControllerUnitTest`, `BatchBillingSubmissionServiceUnitTest`, `BatchBillingRemovalServiceUnitTest`, `BatchBillingEntryPersisterUnitTest`,
  `BatchBillingRowUnitTest`, `BatchBillingViewModelAssemblerUnitTest`, `BatchBillingPageJspIntegrationTest`. Recordings: the page (script, date, form, buttons).
- on-billing-8 `/billing/CA/ON/BillingONSave` (save of the bill on the review page). Each button sends the form to an address of its own, so "Back to Edit" opens the billing form itself. A request without the field `billingAction` is the
  plain Save, before 500. One with the field, whatever its value, answers 400 and saves nothing: only a review page that was open during the update sends it. The amounts, the status and the rows of a bill are the same as before for each button. While the replaced bill is deleted, it is read as
  it is at that moment (`READ_COMMITTED`): before, a correction that a colleague had saved in the same second could be written over.
  Addresses: `/billing/CA/ON/BillingONSave`, `BillingONSaveAddAnother`, `BillingONSavePrint`, `BillingONSettlePrint`. Test: `BillingEntryControllerSaveUnitTest`, `BillingOnSaveTransactionIntegrationTest`,
  `ReplacedBillRemovalServiceUnitTest`, `BillingClaimSubmissionServiceUnitTest`, `BillingOnClaimPersisterIntegrationTest`. Recordings: the review page (buttons, one hidden field).
- on-billing-9 `/billing/CA/ON/billingShortcutPg1View` and `BillingShortcutPg2Save` (hospital bill: one claim for each service date). The confirmation has an address of its own and each of its buttons sends the form to its own address. "Save and
  Back" answers with a redirect to the first page; before, a page that said "Billing records were added." and moved on by script. After "Save" the page that closes the window no longer offers "Save" and "Save and Back".
  A request to `BillingShortcutPg2Save` with one of the fields `button` or `submit` (a page that was open during the update) is refused with 400: before, `submit` decided between the confirmation and the save. The claims are the same.
  Addresses: `/billing/CA/ON/billingShortcutPg2View`, `BillingShortcutPg2Save`, `BillingShortcutPg2SaveAndBack`. Test: `HospitalBillControllerUnitTest`, `BillingShortcutPg2DatedClaimsUnitTest`,
  `BillingShortcutPg2ServiceCalculationUnitTest`, `BillingShortcutPg2JspIntegrationTest`. Recordings: the first page (address of the form, button), the confirmation (buttons, no field `addition`).
- on-billing-10 `/billing/CA/ON/BillingONCorrection` (correction of a bill). "Save&Correct Another" sends the form to an address of its own; a request to `UpdateBillingONCorrection` with `submit=Save&Correct Another` (a page that was open
  during the update) is refused with 400 and nothing is saved. The buttons send no name any more. After "Save" the page is no longer put together before the window closes: before, a failure of that showed the page "saved, open the bill
  again" instead of closing the window. The amounts, the audit copies and the refusals are the same.
  Addresses: `/billing/CA/ON/UpdateBillingONCorrection`, `UpdateBillingONCorrectionCorrectAnother`. Test: `BillingCorrectionControllerUnitTest`, `BillingCorrectionService*Test`, `ClinicalProseWafExclusionRegressionTest`.
  Recordings: the correction page (its buttons and the two links that press "Save").
- on-billing-11 `/billing/CA/ON/moveMOHFiles` (files of the Ministry). Archiving and unpacking answer with a redirect to the list, so a reload does not send them again; before, the POST answered with the list itself. An archive that
  cannot be unpacked is reported with the other errors (red); before, in a box of its own (yellow). The texts are the same. A request to `moveMOHFiles` itself with `download`, `mohFile` or `unzipfile` is refused with 400, a GET
  of the two writes with 405, as before. "View" of a stored report goes to an address of its own; a request without a file name there answers 400, before "No report file was uploaded", and one with a path instead of a name 403. The report upload checks the name of
  the file before anything else and says which file is empty. A stored outside use report opens with POST only, like every other report: `HttpMethodGuardFilter` already refused a GET with 405 on the release.
  Addresses: `/billing/CA/ON/MOHFiles{Download,Archive,Unzip}`, `/oscarBilling/DocumentErrorReportOpen`. Test: `OnMohFilesWorkflowUnitTest`, `BillingDocumentErrorReportUploadControllerUnitTest`, `OnMohLReportWorkflowUnitTest`,
  `BillingOntarioReviewFindingsArchitectureTest`. Recordings: the list (its links and forms).
- on-billing-12 `/billing/CA/ON/ViewBillingCodeSearch`, `ViewBillingDigSearch`, `ViewBillingResearchCodeSearch` (windows in which a bill picks its codes). Each row has a form of its own for its description, with the fields `code`
  and `description`, as in British Columbia; before, the code was cut out of the text of the button, so a service code that has not five characters was never changed, or another one was. After a change both windows say "The
  description has been saved."; before, "Successful Addition of a billing Record.", also when nothing had been written. An unknown code: 404, before the same sentence (service codes) or the general failure page (diagnoses). A
  missing code or description: 400, before the sentence or a 500. "Confirm" has an address of its own. The number of ticked codes that a bill takes (three), their order and the capitals are the same.
  Addresses: `/billing/CA/ON/BillingCodeConfirm`, `BillingCodeUpdate`, `BillingDigUpdate`, `BillingResearchCodeUpdate`. Test: `BillingOnCodeListPagesJspIntegrationTest`, `BillingCodeSelectionUnitTest`,
  `DiagCodeDescriptionPersisterUnitTest`, `ServiceCodePersisterUnitTest`. Recordings: the three windows (forms, boxes, buttons) and the pages after them.
- on-billing-13 `/billing/CA/ON/InrUpdateINRbilling` (window that changes a row of the INR report). "delete" goes to `/billing/CA/ON/inr/DbDeleteINRbilling` with the number of the row alone: a row whose service or diagnostic
  code is no longer valid can be deleted (before: "Service code not found in current fee schedule."). The page no longer has the scripts for a code search and a question before the deletion, which no button called. Both changes
  lock the row before they read it, so they do not take back the date that a batch has just stamped into it. Test: `InrBillingRecordServiceUnitTest`, `InrRowPageJspIntegrationTest`. Recordings: the script and the two buttons of
  the window; the answer to a deletion with an invalid code.
- on-billing-14 `/admin/manageCSSStyles` (styles of the service codes) and `/billing/CA/ON/ManageBillingLocation`. Save and Delete of a style, and Delete of a place, have addresses of their own:
  `/admin/manageCSSStylesSave`, `/admin/manageCSSStylesDelete`, `/billing/CA/ON/ManageBillingLocationDelete`. The page of the styles no longer has the hidden field `method`, and it no longer fills its editor from the address. A new
  style stands at its place in the alphabet at once; before, it was the last one until the page was opened again. After a deletion the page of the places is opened again, so a reload no longer asks to send the deletion a second
  time. That page no longer has the scripts of another page, which no button called. A style that somebody else has just deleted can no longer be brought back by a save. Test: `BillingCodeStyleControllerUnitTest`,
  `BillingCodeStyleTransactionIntegrationTest`, `BillingLocationControllerUnitTest`, `BillingConfigurationPagesJspIntegrationTest`. Recordings: the forms and the scripts of the two pages; the answer to the deletion of a place (302).
- on-billing-15 `/billing/CA/ON/ViewBillingOHIPsimulation` (simulation of a claim file). The form sends its fields to `/billing/CA/ON/ViewBillingOHIPsimulationReport`, without `submit`; a stored link with
  `submit=Create Report` is refused with 400. The fields, the report and the entry in the audit log are the same. The links of the Administration to the claim files and to the invoice reports, and the form of the "Ontario
  Billing Report", name the page itself instead of an address that only led to it. Test: `OhipClaimFileControllerUnitTest`, `BillingReportPagesJspIntegrationTest`. Recordings: the form of the simulation, the form of
  `ViewBillingONNewReport`, two links of `/administration` and `/admin/ViewAdmin`.
- on-billing-16 The last pages of Ontario billing with one operation each. `/billing/CA/ON/BillingDeleteNoAppt` and `/billing/CA/ON/BillingDeleteWithoutNo` answer 400 when the number of the bill or of the appointment is
  missing or no number; before, they showed "Unable to delete billing record.". Every page sends a number. The older table of bills is now read under a lock as well, so two people cannot take the same bill back at once. The
  search for a referral doctor needs no `submit=Search` any more: with a keyword it searches, without one it lists everybody. The window, its suggestions, the report of the payments received and the picture of the letterhead
  answer only GET, and `/billing/CA/ON/BillingONPayment` no longer refuses a link that carries `save`. `DbAddFluBilling`, which no page sends, answers 400 for a number that cannot be read and no longer goes on to the
  preventions. `/billing?billRegion=on` opens the page of Ontario; before, only `ON` did. Test: `ClaimUnbillControllerUnitTest`, `ClaimUnbillServiceUnitTest`, `ClaimUnbillTransactionIntegrationTest`,
  `ClaimUnbillPagesJspIntegrationTest`, `ReferralDoctorSearchControllerUnitTest`, `BillingReportControllerUnitTest`, `FluBillingAddControllerUnitTest`, `BillingControllerUnitTest`. Recordings: a script of the billing page, of
  the consultation form and of the search window.
- on-billing-17 `/billing/CA/ON/ViewBillingONReview` (review of a bill). A user without the right to the disease registry got an empty page and could not save the bill. Now the page comes without the two boxes of the
  registry. Test: `BillingOnReviewJspIntegrationTest`, `BillingEntryControllerUnitTest`. Recordings: none with such a user.
- on-billing-18 `/billing/CA/ON/BillingShortcutPg2Save` and `BillingShortcutPg2SaveAndBack` (hospital bill). A double click or a reload saves the claims once: the confirmation carries a token (`carlosFormSubmission`), and a
  repeat gets the answer of the first request. A request without the token is saved, as before. Test: `HospitalBillControllerUnitTest`, `FormSubmissionGuardWiringRegressionTest`. Recordings: the hidden field of the confirmation.
- on-billing-19 `/billing/CA/ON/ManageBillingLocation` and `ManageBillingform` (places and forms). A place without a number or without a name, and one that is longer than its column, is named on the page, and nothing of the
  form is stored; before, it was dropped without a word or ended on the failure page. The page keeps what was typed. A refused billing form no longer goes through the address: the page itself comes back with the reason, and
  `errorMessage=` in an address shows nothing. An empty list says that there is no place or form, no longer "Unable to load". Test: `BillingLocationControllerUnitTest`, `ServiceCodeFormControllerUnitTest`,
  `BillingConfigurationPagesJspIntegrationTest`. Recordings: the fields of both pages; the answer to a refused form (200 with the page, before a 302).
- on-billing-20 Small repairs. `createPaymentType` and `updatePaymentType` answer an empty name with "Payment type can not be empty!" instead of nothing. The billing page and the consultation form search a referral doctor whose
  name has `&`, `#` or `+` for that name. A claim that the Ministry rejected with a picture of its record shows the record instead of its web encoding. A billed item that cannot be deleted says why. The name of a new specialty is in
  the suggestions for a referral doctor at once, no longer after a restart. "Check all" on the schedule of benefits also works with one change in the list. Test: `PaymentTypeControllerUnitTest`,
  `BillingDocumentErrorReportUploadControllerUnitTest`, `ClaimUnbillControllerUnitTest`, `ReferralDoctorSuggestionLoaderUnitTest`, `scripts/ontario-billing-form-regressions.test.js`. Recordings: a script of three pages, the
  answers of the payment types without a name, the page "cannot delete".
- on-billing-21 Numbers that are missing or cannot be read answer 400 instead of 500: the number of the claim file on `ViewOnregenreport`, of the line on `BillingONStatusERUpdateStatus`, of the patient on the bill history and the
  bill review. For a provider who does not exist or is not active, creating a claim file says that the provider is not billable, the simulation shows the claims with the reason why no file can be made, and the list of rejected claims
  leaves the provider out; all three ended on the failure page. Test: `OhipClaimFileControllerUnitTest`, `InvoiceStatusControllerUnitTest`, `BillingHistoryControllerUnitTest`, `BillingPatientNameLoaderUnitTest`,
  `BillingOnLookupServiceUnitTest`, `BillingOhipSimulationViewModelAssemblerUnitTest`, `BillingOnStatusViewModelAssemblerRoutingUnitTest`. Recordings: the status of these requests.
- on-billing-22 The dates and refusals of a correction, of the payments and of the invoice follow the language of the page, no longer the first language of the browser. The refusal of a date after today names the right date field
  in every language. Test: `BillingCorrectionServiceValidationThrowsUnitTest`, `BillingOnPaymentViewModelAssemblerUnitTest`. Recordings: none, they ask for English.
- on-billing-23 `/billing/CA/ON/BillingDeleteWithoutNo` (taking back the bill of an appointment) with the older bills of the table `billing`. All open bills of the appointment are taken back, as with the claims; before, only the last one.
  The number 0, with which every bill without an appointment is stored, takes back nothing. Test: `ClaimUnbillServiceUnitTest`. Recordings: none.
- on-billing-24 Upload of a remittance advice. The page "Upload MOH files" sends it to `/billing/CA/ON/RaUpload`, and the page of the Ministry files opens one from the inbox with `/billing/CA/ON/RaImportFromInbox`. The rights are
  the ones from before, `_admin.billing` w and `_billing` w, and both are asked before the file is stored. A file name with `%` or `+` is found. When the directories of the Ministry files are not set, the page says that the import
  failed; before, a failure page came. `/billing/CA/ON/ViewGenRA` answers GET only: it shows the list. Test: `RaUploadControllerUnitTest`, `RaUploadImportServiceUnitTest`, `OnRaImportServiceUnitTest`, `RaUploadJspIntegrationTest`.
  Recordings: the address in the script of the upload page; POST on `ViewGenRA` (405).
- on-billing-25 Download of a claim file. The page of the claim files links to `/billing/CA/ON/OhipFileDownload?filename=`. The right (`_billing` r), the check of the file against the sites of the user, the headers and the entry in
  the audit log are the same. The page no longer has to be opened first in the session. A missing directory is a 404 like a missing file, no longer a 400 or 403. A file that is refused because its sites are not confirmed is no longer
  entered in the audit log as read. Test: `OhipFileDownloadControllerUnitTest`, `OhipFileDownloadServiceUnitTest`, `StoredFileDownloadUnitTest`, `BillingOnSiteVisibilityIntegrationTest`. Recordings: four links of
  `ViewBillingONMRI`.
- on-billing-26 `/billing/CA/ON/BillingDeleteNoAppt` ("Unbill" in the billing history) and the bill that a new one replaces (`BillingONSave`, "Edit bill" of an appointment), where `isNewONbilling` is not `true`. Both pages send the
  number of a claim. It was looked up in the older table `billing`, which counts its own numbers: a bill of another patient with the same number was deleted, and the claim stayed. Now the claim is taken, whatever the setting says.
  "Unbill" also sends the patient of the page (`demographic_no`), and a claim of another patient is refused with "Unable to delete billing record."; a history page that was open during the update has no such field and gets 400.
  `billStatus_old` is no longer read: the stored status decides. Test: `ClaimUnbillServiceUnitTest`, `ClaimUnbillTransactionIntegrationTest`, `BillingCorrectionRecordServiceUnbillIntegrationTest`, `ReplacedBillRemovalServiceUnitTest`,
  `ClaimUnbillControllerUnitTest`, `ClaimUnbillPagesJspIntegrationTest`. Recordings: the script of the billing history (the new field).
- on-billing-27 “-B” on the schedule, clinics with `isNewONbilling` off (the default is on). The claims of the appointment are taken back as well, and a claim that was sent or settled stops everything. Before, only the older table was looked at, while “B”
  always saves a claim: if an older bill had been deleted, the appointment was opened again and its claim stayed, so the visit could be claimed twice; without an older bill the page said "Unable to delete billing record.".
  Test: `ClaimUnbillServiceUnitTest`. Recordings: not seen (the recorded clinics have the setting on).

## Nothing reaches it

- `/billing/CA/ON/BatchBillAdd`: no page offers it, so nobody can put a patient on the list.
- `/billing/CA/ON/billingON3rdPaymentsDelete`: the payments window has no button for it.
- `/billing/CA/ON/BillingDeleteWithBillNo`: deletes the bill that a new one replaces; the save of the new bill does this itself.
- `/billing/CA/ON/specialtyBilling/fluBilling/DbAddFluBilling`: saves the bill for a flu shot. Its page, `addFluBilling.jsp` of OSCAR 19, is not in CARLOS.
- `/billing/CA/ON/BillingCorrectionReview`, `BillingCorrectionValid`, `BillingCorrectionSubmit`: the older correction, of the bills in the tables `billing` and `billingdetail`. No page leads to the first two; the third is the form of their page.

## Addresses that go

| address | what it did | used by | instead | risk |
|---|---|---|---|---|
| `/billing/CA/ON/ViewBillingON3rdPayments` | opened `billingON3rdPayments` | nothing | `/billing/CA/ON/billingON3rdPayments?billingNo=` | none: no page, script or document names it |
| `/billing/CA/ON/ViewBillingCorrection` | opened `BillingONCorrection` | the entry "Billing Correction" of the Administration, the older correction, the unpaid report | `/billing/CA/ON/BillingONCorrection` with the same parameters | a bookmark; the four links are changed |
| `/billing/CA/ON/billingON3rdPayments?method=viewPayment` | one payment as JSON | nothing | `/billing/CA/ON/billingON3rdPaymentsView?billPaymentId=` | none: it served the window before `viewPayment_ext` |
| `/billing/DbManageBillingformAdd`, `…Delete`, `…Dx`, `…Premium`, `…PremiumDelete`, `…Service` | older copies of the addresses below `/billing/CA/ON/` | nothing: the forms stand on `/billing/CA/ON/ManageBillingform` and named the address without its directory | the same names below `/billing/CA/ON/` | none: no page, script or document names them |
| `/billing/CA/ON/ViewBillStatus` | opened `ViewBillingONStatus` | the entry "Invoice Reports" of the Administration | `/billing/CA/ON/ViewBillingONStatus` with the same parameters | a bookmark; the two links are changed |
| `/billing/CA/ON/ViewBillingOHIPreport` | opened `ViewBillingONMRI` | the entry "Generate OHIP Diskette" of the Administration | `/billing/CA/ON/ViewBillingONMRI` with the same parameters | a bookmark; the two links are changed |
| `/billing/CA/ON/ViewBillingONReport` | opened `ViewBillingONNewReport` | the form of that page | `/billing/CA/ON/ViewBillingONNewReport` with the same parameters | a bookmark; the form is changed |
| `/servlet/io.github.carlos_emr.DocumentUploadServlet` | stored and imported a remittance advice | the page "Upload MOH files", the page of the Ministry files | `/billing/CA/ON/RaUpload`, `/billing/CA/ON/RaImportFromInbox` | a page that was open during the upgrade: reload it |
| `/servlet/OscarDownload?homepath=ohipdownload` | sent a claim file or its report | the page of the claim files | `/billing/CA/ON/OhipFileDownload?filename=` | a stored link; it worked only after the page had been opened in the same session |
