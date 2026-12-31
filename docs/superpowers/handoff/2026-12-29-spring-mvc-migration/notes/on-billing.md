# Ontario billing: operations of the module (`on-billing`)

Plan: `on-billing.md` among the plans. Table of all operations: `on-billing-operations.tsv` (the remark says in which patch an operation is).

## State

Every operation of the table has its address, and every controller of the module is in the finished form: no lookups of collaborators, no state, declared rights, arguments and answers, no write through a DAO.

| What | Where |
|---|---|
| Service codes, private codes, favourites | `ServiceCodeController`, `PrivateServiceCodeController`, `BillingFavouriteController` |
| Payments window, payment types | `BillingOnPaymentsController`, `PaymentTypeController` |
| Batch billing | `BatchBillingController` |
| Form, review and saves of a bill; hospital bill | `BillingEntryController`, `HospitalBillController`. `ReviewedBillService` has the transaction of the saves, `ReplacedBillRemovalService` the deletion of the replaced bill |
| Correction, older correction, taking back a bill | `BillingCorrectionController`, `BillingCorrectionReviewController`, `ClaimUnbillController` |
| Files of the Ministry | `OnMohFilesController`, `BillingDocumentErrorReportUploadController` (`MohReportImportService`), `OnMohLReportController`, `RaUploadController` (`RaUploadImportService`), `OhipFileDownloadController` |
| Settings | `ServiceCodeFormController`, `BillingLocationController`, `BillingCodeStyleController`, `ScheduleOfBenefitsUploadController`, `GstController` |
| Search windows, reports, INR | `BillingOnCodeSearchController`, `ReferralDoctorSearchController`, `BillingReportController` (with the simulation), `OhipClaimFileController`, `InrBillingController` and the others below `billings/ca/on/web` |

`BillingPatientNameLoader` reads the name of the patient of a bill; `BillingPatientContext` is its static face for the status page of British Columbia and goes when that page is rewritten.

## Not finished

1. **Browser checks**: see the report of the module for the names. The firewall policy (`scripts/waf/check-clinical-policy.py`) has not met the real engine.
2. **Comparison rules** for the recorded answers (`tables/later/on-billing.tsv`): they are taken from the diff of the pages and have not met a recording yet: what they leave unexplained is either a line to add or a mistake.
   `OnAddEdit3rdAddr` still has the rule "anything in the body may differ".
3. **Declared rules on the forms**: `NewServiceCodeForm`, `NewBillingLocationsForm` and `BillingCodeStyleForm` check themselves; they get annotations when `docs/web-pages.md` has them.
4. **The pages**: Java and dead scripts in the JSPs (plan, section 6) wait for the rewrite of the pages.

Traps that cost time:
- `AbstractDao` has `find(Object)` and `find(int)`. A stub in a test must use the same one as the code: with an `Integer` argument the code calls `find(Object)`, with an `int` the other. The wrong stub returns null without a word.
- The page for a `BillingValidationException` (`OntarioBillingFailures`) answers with status 200. For an unreadable value throw `ResponseStatusException(HttpStatus.BAD_REQUEST)`.
- Amounts stay `String` in the form records: number fields are read in the language of the user, and the pages send a dot.
- A form with buttons for several addresses sends all its fields to each of them, so every such address needs the same firewall exclusions.
- A button named `submit` hides `form.submit()` of the page's script.
- `scripts/lib/authenticated-probe.js` stops at every redirect. It has an option `redirectTo` now; the deletion of a payment needs it.

## Found, not changed

- `/billing/CA/ON/billingON3rdPaymentsDelete`, `BatchBillAdd`, `DbAddFluBilling` and `BillingDeleteWithBillNo`: no page offers them.
- `batchBilling.jsp`: texts fixed in English (`Print`, `Nothing to report`, `N/A`).
- Defects of the module that are not repaired: plan, section 6, and the register of the differences for those that are.
