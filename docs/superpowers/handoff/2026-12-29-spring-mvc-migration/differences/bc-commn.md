# bc-commn: billing of British Columbia, contacts, flowsheets, pregnancy, episodes, clinic, sites

Form of `differences.md`. "Before" is the Struts version unless something else is said.

- bc-commn-1 The lists of diagnoses, service codes and referral doctors beside a BC bill (`/billing/CA/BC/ViewBillingDigSearch`, `ViewBillingDigNewSearch`, `ViewBillingCodeNewSearch`, `ViewBillingReferCodeSearch` and what they post to).
  - What was wrong: "Update" beside a description took the code from the text of the button and kept only its last characters: three for a diagnosis, five for a service code. The description field of that shorter code was not on the page,
    so its text was erased. In the reference data 6,082 of 7,148 diagnosis codes are longer than three characters: for 5,553 of them the last three are another diagnosis, whose description was lost (recorded in `story-bc-crawl`:
    "Update 1008" and "Update 1009" set the description of `diagnosticcode_no` 10659 and 10668 to NULL), for 529 nothing was saved. The service codes of the reference data have five characters; private codes have two to ten, and all
    but those of five characters were cut or not found. The page said "saved" or showed an error text together with it, and did not lead back because its script did not parse.
  - What is right now: the button of a row sends the whole code (`code`) with its `description`. An unknown code is answered with 404, a request in the old form (`update=Update 1008`) with 400. After saving the page leads back to the list.
  - "Confirm" has addresses of its own (`BillingDigNewConfirm`, `BillingCodeNewConfirm`, `BillingReferCodeConfirm`, POST) and sends the ticked codes as `selected`. Before, more than ten ticked codes, or a fourth service code with a stored
    diagnosis, ended in the error page; the first three are taken. Without a tick the page says so and leads back; before, the fields of the bill were emptied.
  - One match, or "Confirm", fills the form and the field that the opening page named. Before, one match always went to the form of a new bill, so the diagnosis search of the adjust page and both searches of the page for service codes
    and their diagnoses filled in nothing, and the search of the correction page replaced the field by `|` when it was opened again with a chosen diagnosis.
  - A request without `search`, `name`, `name1` or `name2`, and a code without a description, gave 500; now what is missing counts as empty.
  - Clinics should know: a description that such an update has erased does not come back by itself. `SELECT diagnostic_code FROM diagnosticcode WHERE description IS NULL` finds them; the list itself can fill them in again.
  - Tests: `BillingCodeSearchIntegrationTest` (the real pages on the reference data; 25 of its cases failed on the old code), `BcBillingCodeServiceUnitTest`.
  - Recordings: `tables/later/bc-commn.tsv`.
- bc-commn-2 The lock of an appointment slot (`/PageMonitoringService`, now `/PageMonitoringUpdate` and `/PageMonitoringCancel`; page `appointment/addappointment.jsp`).
  - What was wrong: a slot without a date or a time gave 500, and the page left its Search button disabled. What is right now: nobody else is shown and nothing is noted.
  - Giving a slot back answers 204 without a body (before: 200 and an empty body). The page sends the slot and the time only.
  - Tests: `AppointmentSlotLockServiceUnitTest`, `PageMonitoringControllerUnitTest`.
  - Recordings: the story `flows.txt` (lines 94-98) sends `page=FAKEpage&pageId=1`, which is no slot: the answer is `[]` or 204 and no row is written. It should send a slot such as `pageId=999998|2026-10-19|10:00|10:15&timeout=30`.
- bc-commn-3 The files of the accounting reports (`/billing/CA/BC/createBillingReportAction`, address and fields unchanged).
  - A PDF of one remittance without a readable `rano`, or "Billed" without `selPayee`, is answered with 400, as the spreadsheet always was (before: 500). A spreadsheet for a chosen provider without a practitioner number is answered with 400 and the
    sentence "Select a provider with a practitioner number.", as the PDF was (before: 500). No link and no choice on the pages leads there, except a provider without that number.
  - A failure shows the error page with an incident number. Its trace in the log names the place in the code (before: only the type of the exception).
  - An installation of another province answers 404.
  - The reports of write-offs, invoices and rejections print the whole name of the account, the payee and the provider. Their boxes had room for one line, and what did not fit was missing, mostly the last name.
  - Tests: `AccountReportControllerUnitTest`, `AccountReportComposerUnitTest`; the content of a real remittance in `BcBillingNativeMariaDbIntegrationTest`.
- bc-commn-4 Quick billing (`/quickBillingBC`, `/saveQuickBillingBC`; new: `/quickBillingBCAddBill`, `/quickBillingBCRemoveBill`).
  - `/quickBillingBC` only shows the page and answers GET. "add" and "remove" have addresses of their own, and every write is followed by a redirect to the page, so a reload repeats nothing. "remove" names the bill, not its row: a second click removes nothing else.
  - Text that is typed over a chosen patient takes the choice back. Before, the bill went to the patient chosen first, whatever name stood in the field.
  - A first bill without physician, place or a day that exists is refused with a sentence, and the typed line stays (before: 500, or a bill that could never be saved). Diagnosis, code and unit are checked by the server as well: 400.
  - Refused lines and a save in which a bill failed are answered with 409 (before: 200) and the page. The bills that failed are named and stay on the list, as before.
  - Stored rows, amounts and MSP claims are the same; a test names every column.
  - Tests: `QuickBillingUnitTest`, `QuickBillingJspIntegrationTest`, `scripts/bc-quick-billing-form-post.test.js`.
- bc-commn-5 The prices on the BC bill form after "Go Back" (`billing/CA/BC/billingBC.jsp`).
  - Where the clinic's own billing form is the private one, the form showed "Private" beside the prices of MSP. It shows the private prices. What is stored was right.
  - Test: `BcBillFormPricesJspIntegrationTest`.
- bc-commn-6 The report to WorkSafeBC (`/billing/CA/BC/viewformwcb`, `/billing/CA/BC/formwcb`; new: `/billing/CA/BC/formwcbSaveAndClose`, `/billing/CA/BC/formwcbSaveAndBill`).
  - `/viewformwcb` answers GET only and needs `_billing` w, which its page asked for already. A user who may only read gets the 403 page (before: a redirect to it).
  - A post that names a saved report, no patient or a duration that is no number is answered with the 400 page (before: 400 with a line of text). Any other failure ends on the page with the incident number (500, as before).
  - The provider of the bill form that "Save and Bill" opens is the one who is signed in, and its day is the one of the server; the page sends neither any more.
  - Stored reports are the same; `FormWcbJspBindingRegressionTest` names every field.
  - Tests: `WcbReportControllerUnitTest`, `FormWcbJspBindingRegressionTest`.
- bc-commn-7 The correction of a claim to WorkSafeBC (`/billing/CA/BC/billingTeleplanCorrectionWCB`; new: `/billing/CA/BC/billingTeleplanCorrectionWCBSave`, `/billing/CA/BC/billingTeleplanCorrectionWCBSettle`).
  - The address of the page answers GET only and stays to the letter: the reports of Teleplan that a clinic has stored link to it. It asks for `_billing` w as well, as its page did. Without that right the answer is the 403 page (before: a redirect to it). A number with a blank before it opens the claim (before: 400).
  - A text that is longer than its column of `wcb` or `billingmaster` is refused with 400: middle initial, report type, employer, telephone, claim number, place, codes, units. Before, the database cut it off, or refused the save with 500.
  - The reasons of a refusal are texts in five languages. The statuses are the same: 400 before anything is read, 409 for another report or a code of another claim.
  - A column without a value is an empty box. Before, the word "null" stood for it in the class of the page, and the page hid that word, so a patient of that name had no name on it.
  - Stored claims, reports, history and amounts are the same.
  - Tests: `WcbCorrectionControllerUnitTest`, `WcbCorrectionPageJspIntegrationTest`.
- bc-commn-8 Adjust Bill and the list Bill Status (`/billing/CA/BC/reprocessBill`; new: `reprocessBillSave`, `reprocessBillResubmit`, `reprocessBillResubmitAndClose`, `reprocessBillSettle`, `reprocessBillRevertToPaidWithExplanation`, `reprocessBillResubmitSelected`, `reprocessBillSettleSelected`).
  - The address of the page answers GET only and stays to the letter: reports of Teleplan that a clinic has stored link to it. With the parameters of a save it only opens the page. Each button has an address of its own.
  - Every save ends with a redirect to the page, so a reload repeats nothing. The buttons are told apart by their address, not by their English text.
  - Enter in a field of a settled claim does nothing. Before, it pressed the hidden button "Reprocess and Resubmit Bill" and sent the claim again.
  - A refusal always says why, in the language of the user: a physician without payee or practitioner number (400), a bill that is gone (404), a number, day or place that cannot be read (400). Before, some of these ended with 500 or a page without a text. An amount with an exponent or `NaN` is no amount.
  - Bill Status: a stored claim with an unreadable amount or debit request stops the save and is named with its invoice (before: 500). As before, one refused claim keeps all of them unsaved.
  - The right is checked before the form is read. Stored claims, invoices, history, notes and amounts are the same.
  - Tests: `AdjustBillControllerUnitTest`, `LineAmountUnitTest`, `AdjustBillJspIntegrationTest`, `BillStatusJspIntegrationTest`, `BcBillingDaoTransactionIntegrationTest`, `BcTeleplanOutgoingSyntheticIntegrationTest`, `scripts/bc-adjust-bill-date.test.js`.

## Found, not changed

Read in the source, not run, unless an entry says so.

- The search of the correction page of BC (`ViewBillingDigSearch`) looks for the digits of a text among the codes: codes with a letter (V01, E800) are found by their description only.
- `billingView.jsp:105-140` (`ScriptAttach`, `OtherScriptAttach`), `adjustBill.jsp:252` (`OtherScriptAttach`) and `billingCreated.jsp:145` hold functions that nothing calls.
- `PageMonitor.remoteAddr` has 20 characters: an IPv6 address does not fit. The package cuts it off (`sql_mode=""`), a database in strict mode answers with an error. Nobody reads the column.

## Nothing reaches it

- `PageMonitorDao.findByPage` and the branch of `updatePage` that calls it: both are for a page other than Add Appointment, and only Add Appointment has such a lock.

## Addresses that go

| address | what it did | why it goes | where its work is done now |
|---|---|---|---|
| `/PageMonitoringService` | noted and gave back the lock of an appointment slot | each operation has its address | `/PageMonitoringUpdate`, `/PageMonitoringCancel` |
| `/billing/CA/BC/ViewBillingReferCodeUpdate` | handed over the ticked referral doctors | it had this one operation and its name said something else | `/billing/CA/BC/BillingReferCodeConfirm` |
