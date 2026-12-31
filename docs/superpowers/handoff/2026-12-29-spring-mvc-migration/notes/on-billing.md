# Ontario billing: operations of the module (`on-billing`)

Plan: `on-billing.md` among the plans. Table of all operations: `on-billing-operations.tsv` (the remark says in which patch an operation is).

## State

Three patches, one on top of the other, on the final base; all three are in the branch:

| Patch | What it does | State |
|---|---|---|
| `on-billing-1-codes-favourites-addresses.patch` | Service codes (`ServiceCodeController`), private codes (`PrivateServiceCodeController`), favourites (`BillingFavouriteController`, `BillingFavouriteService`): one address for each operation. The search window of the third-party addresses joins `ThirdPartyAddressController`. The invoice list has the headers of every other page. Firewall rules 1099 and 1181 | in the branch |
| `on-billing-2-payments-window.patch` | Payments window of third-party invoices (`BillingOnPaymentsController`): list, view, save, delete. The alias `ViewBillingON3rdPayments` is gone | in the branch |
| `on-billing-3-batch-billing-draft.patch` | Batch billing (`BatchBillingController`): list, generate, remove, add. One row type for both services (`BatchBillingRow`), one `BatchRefusedException` with a `Reason`, row numbers from 1 | in the branch, with its tests |

Patch 1 is applied. Its own tests and the list tests of `app/mvc` pass (46 classes, 1292 tests; the 8 of `BillingOnSiteVisibilityIntegrationTest` need MariaDB and were skipped).
Patch 2 is applied. Its own tests, the list tests and the script tests that it names pass. A stored fee is rounded to cents half up before the balance is worked out, as before the patch
(`shouldRoundTheFeeBeforeTheBalance_forAFeeWithATenthOfACent`).
A test of the old class is gone on purpose: `shouldStillListPayments_whenAuditThrowsAfterDeletion`. The user is an argument of the handler now, so the case (no user at the audit) cannot happen.

**Never run on any of it:** the changed browser checks, `scripts/waf/check-clinical-policy.py` against the real firewall engine, checkstyle, the static analysers, a comparison of recorded answers.

New addresses, all below `/billing/CA/ON/`: `AddEditServiceCode{Search,Entry,Save,Add}`, `BillingONPrivateCode{Search,Save,Add,Delete}`, `BillingONFavourite{Search,Save,Add,Delete}`,
`billingON3rdPayments{Save,View,Delete}`, `BatchBill{Generate,Remove,Add}`. The pages that were there keep their addresses and answer GET without a parameter only.

The joined controllers (`group-1-simulation.patch`, `group-2-ontario-billing.patch`) are in the branch as well, on top of patches 1 and 2; see `group.md`.

## Not finished

1. **Payments window and batch billing**: nothing but the browser checks and a comparison with recorded answers.
2. **Comparison rules** for the recorded answers: the rules for the service codes, the private codes, the favourites and the search of the bill-to addresses name the changed lines. They are taken from the diff of the pages and have not
   met a recording yet: what they leave unexplained is either a line to add or a mistake. The same is true of the rules for the payments window and batch billing. `OnAddEdit3rdAddr` still has the rule "anything in the body may differ".

## Next steps

1. Run the browser checks that the patches change, and `scripts/waf/check-clinical-policy.py`.
2. Go on in the order of the plan: save and review, hospital bill, correction, files, the rest. **Look first which one-page classes have been joined into controllers in the meantime** (plan, section 2): the operations go into those.
3. Save and review are done: `BillingEntryController` has the four saves, `ReviewedBillService` their transaction and `ReplacedBillRemovalService` the deletion of the replaced bill
   (`BillingOnSaveTransactionIntegrationTest` shows the common rollback).
   The hospital bill has a controller of its own, `HospitalBillController`: it shares nothing with the other bills but the right.
   The correction of a bill has a save for each of its two buttons (`BillingCorrectionController`); the older correction is `BillingCorrectionReviewController`.
4. The files of the Ministry are done: `OnMohFilesController` (list, download, archive, unzip), `BillingDocumentErrorReportUploadController` (upload, open) and `OnMohLReportController`. `OnMohFileTransferService` does all the writing.

Traps that cost time:
- `AbstractDao` has `find(Object)` and `find(int)`. A stub in a test must use the same one as the code: with an `Integer` argument the code calls `find(Object)`, with an `int` the other. The wrong stub returns null without a word.
- The page for a `BillingValidationException` (`OntarioBillingFailures`) answers with status 200. For an unreadable value throw `ResponseStatusException(HttpStatus.BAD_REQUEST)`.
- Amounts stay `String` in the form records: number fields are read in the language of the user, and the pages send a dot.
- A form with buttons for several addresses sends all its fields to each of them, so every such address needs the same firewall exclusions.
- A button named `submit` hides `form.submit()` of the page's script.
- `scripts/lib/authenticated-probe.js` stops at every redirect. It has an option `redirectTo` now; the deletion of a payment needs it.

## Found, not changed

- `/billing/CA/ON/billingON3rdPaymentsDelete` and `BatchBillAdd`: no page offers them.
- `BatchBillingEntryPersister.save`: looks whether the entry exists and then writes, without a lock: two requests at once make two entries.
- `batchBilling.jsp`: texts fixed in English (`Print`, `Nothing to report`, `N/A`).
- All other defects of the module, with file and line: plan, section 6.
