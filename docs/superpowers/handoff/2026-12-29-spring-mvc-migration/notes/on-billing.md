# Ontario billing: operations of the module (`on-billing`)

Plan: `on-billing.md` among the plans. Table of all operations: `on-billing-operations.tsv` (the remark says in which patch an operation is).

## State

Three patches, one on top of the other, on the final base:

| Patch | What it does | State |
|---|---|---|
| `on-billing-1-codes-favourites-addresses.patch` | Service codes (`ServiceCodeController`), private codes (`PrivateServiceCodeController`), favourites (`BillingFavouriteController`, `BillingFavouriteService`): one address for each operation. The search window of the third-party addresses joins `ThirdPartyAddressController`. The invoice list has the headers of every other page. Firewall rules 1099 and 1181 | in the branch |
| `on-billing-2-payments-window.patch` | Payments window of third-party invoices (`BillingOnPaymentsController`): list, view, save, delete. The alias `ViewBillingON3rdPayments` is gone | code finished, two generated tables missing |
| `on-billing-3-batch-billing-draft.patch` | Batch billing (`BatchBillingController`): list, generate, remove, add | draft: main code compiles, **tests do not** |

Patch 1 is applied. Its own tests and the list tests of `app/mvc` pass (46 classes, 1292 tests; the 8 of `BillingOnSiteVisibilityIntegrationTest` need MariaDB and were skipped).
Patch 2 compiles on the final base (main code and tests). **No test of patches 2 and 3 has run there.** What ran before the merge, on an older base:
- Patch 1: 35 classes, then the three that had failed once more after a repair: all own tests of the service codes, private codes, favourites and the address search passed.
  Failed then: 2 tests of the right in `ViewBillingOnStatusControllerUnitTest` and 2 in `MissingBillingActionPrivilegeUnitTest` (`ViewBenefitScheduleUploadController`). The final base has both classes in a new form that asks
  the declared right, so they should pass; not verified. `MovedOperationsUnitTest` failed with 3 tests in the same process that was just writing the route table; it has not run again.
  Not run since a line in their base class changed: `ThirdPartyAddressControllerPhoneUnitTest`, `BcThirdPartyAddressEditControllerPhoneUnitTest`.
- Patch 2: 618 passed, 11 failed. One was a wrong stub in `BillingOnThirdPartyPaymentDetailsViewModelAssemblerUnitTest` (`shouldLeaveOutAShare_whoseServiceIsGone`): repaired, **not run again**. Ten were rows of
  `SiblingViewBillingOnActionPrivilegeUnitTest` and `MissingBillingActionPrivilegeUnitTest` for classes that the patch does not touch; the final base has them in the new form as well.
- Script tests (`node --test`) passed: `authenticated-probe`, `billing-on-payment-date`, `waf-exclusion-routes`, `jsp-inline-scripts`, `billing-on-private-code-gst-toggle`.

**Never run on any of it:** the changed browser checks, `scripts/waf/check-clinical-policy.py` against the real firewall engine, checkstyle, the static analysers, a comparison of recorded answers.

New addresses, all below `/billing/CA/ON/`: `AddEditServiceCode{Search,Entry,Save,Add}`, `BillingONPrivateCode{Search,Save,Add,Delete}`, `BillingONFavourite{Search,Save,Add,Delete}`,
`billingON3rdPayments{Save,View,Delete}`. The pages that were there keep their addresses and answer GET without a parameter only.

**Order with the joined controllers** (`group-1-simulation.patch`, `group-2-ontario-billing.patch`, made on the same base). First these patches 1 and 2, then the two of `group` with `git apply --3way`. Tried: `group-1` goes on
without a conflict; `group-2` needs three things by hand:
1. `ViewBillingOnStatusController` and its unit test: `group-2` deletes them, patch 1 changed them, so the whole patch is refused. Apply it with `--exclude='*ViewBillingOnStatusController.java'
   --exclude='*ViewBillingOnStatusControllerUnitTest.java'` and delete both files. `InvoiceStatusController.show` already has the change.
2. `BillingOnPaymentsController`: keep the version of patch 2 as it is. The method that `group-2` renames there is not used any more.
3. `MissingBillingActionPrivilegeUnitTest`: both take rows and imports away; the result is without the rows of either side.
Then write the generated tables again. The other order gives the same three, with patch 1 as the one that is refused.

## Not finished

1. **Payments window** (patch 2). The code, pages, tests, script tests and browser checks are written. Missing: `page-routes.tsv` and `page-data.tsv` still have the old rows (`BillingOnPaymentsController#execute`,
   `ViewBillingON3rdPayments`), so `PageRouteTableUnitTest` and `PageDataUnitTest` fail until they are written again:
   `mvn test -Dtest='PageRouteTableUnitTest,PageDataUnitTest' -Dcarlos.updateRouteSnapshot=true`. They report a failure in the run that writes the tables; run them once more without the switch.
   A test of the old class is gone on purpose: `shouldStillListPayments_whenAuditThrowsAfterDeletion`. The user is an argument of the handler now, so the case (no user at the audit) cannot happen.
2. **Batch billing** (patch 3). Main code compiles with it; its test classes still have the old names and signatures, so `test-compile` fails. In it: `BatchBillController` becomes `BatchBillingController` with four handlers (`BatchBill`, `BatchBillGenerate`,
   `BatchBillRemove`, `BatchBillAdd`), `BatchBillingForm`, `BatchBillingRow` (one row type for both services), `BatchBillingEntryPersister` for `add`, both services (one `BatchRefusedException` with `Reason`, row numbers from 1),
   assembler, view model, `batchBilling.jsp`, `batcherror.jsp`. Still missing:
   - the text `billing.batchbilling.badRow` out of the five message files (nothing uses it any more);
   - tests: `BatchBillingControllerUnitTest` (new content), `BatchBillingViewModelAssemblerUnitTest`, `BatchBillingViewModelUnitTest`, `BatchBillingSubmissionServiceUnitTest`,
     `BatchBillingSubmissionTransactionIntegrationTest`, `BatchBillingRemovalServiceUnitTest`; new ones for `BatchBillingRow`, `BatchBillingEntryPersister` and the page;
   - the two rows for `BatchBillController` in `MutatorActionGetRejectionContractUnitTest`; `web/package-info.java:55` names the old class; row `BatchBillingEntryPersister` in the class table of `docs/billing-ontario-module.md`;
   - rows in `moved-operations.tsv`;
   - browser checks: the two buttons are `input[type="submit"]` now: `billing-on-batch-clipboard` (:198-199 as well), `billing-on-batch-percentage-limit` (:179, 203, 303), `billing-on-issue-7141` (:524, 555, 562),
     `billing-on-7154-claims` (:479, 498, 499, and `BatchBill?method=add` at :1333 becomes `BatchBillAdd`). `scripts/billing-on-batch-select-all.test.js` cuts the script of the page between
     `        var selected = false;` and `        function jumpMenu(`: that function is called `showProvider` in the draft.
3. **Comparison rules** for the recorded answers: the rules for the service codes, the private codes, the favourites and the search of the bill-to addresses name the changed lines. They are taken from the diff of the pages and have not
   met a recording yet: what they leave unexplained is either a line to add or a mistake. `OnAddEdit3rdAddr` still has the rule "anything in the body may differ". Missing: rules for the payments window (field names, `$` in the
   amounts, 405 for a POST of the list, 404 for the alias).

## Next steps

1. Apply patches 1 and 2, then those of `group` (see above). Write the route tables. Run the tests of the classes above, the list tests of `app/mvc` (`MovedOperationsUnitTest` too), checkstyle and the text checks.
2. Run the browser checks that the patches change, and `scripts/waf/check-clinical-policy.py`.
3. Finish batch billing from patch 3.
4. Go on in the order of the plan: save and review, hospital bill, correction, files, the rest. **Look first which one-page classes have been joined into controllers in the meantime** (plan, section 2): the operations go into those.
5. `BillingOnSaveController` calls `BillingDeleteWithBillNoController.deleteBillingByBillNo` inside the transaction of the new bill. Write the test for the common rollback first, then move the method into a service that both use.

Traps that cost time:
- `AbstractDao` has `find(Object)` and `find(int)`. A stub in a test must use the same one as the code: with an `Integer` argument the code calls `find(Object)`, with an `int` the other. The wrong stub returns null without a word.
- The page for a `BillingValidationException` (`OntarioBillingFailures`) answers with status 200. For an unreadable value throw `ResponseStatusException(HttpStatus.BAD_REQUEST)`.
- Amounts stay `String` in the form records: number fields are read in the language of the user, and the pages send a dot.
- A form with buttons for several addresses sends all its fields to each of them, so every such address needs the same firewall exclusions.
- A button named `submit` hides `form.submit()` of the page's script.
- `scripts/lib/authenticated-probe.js` stops at every redirect. It has an option `redirectTo` now; the deletion of a payment needs it.

## Found, not changed

- `/billing/CA/ON/billingON3rdPaymentsDelete` and `BatchBill?method=add`: no page offers them.
- `BatchBillController.add`: looks whether the entry exists and then writes, without a lock: two requests at once make two entries.
- `batchBilling.jsp`: texts fixed in English (`Print`, `Nothing to report`, `N/A`).
- All other defects of the module, with file and line: plan, section 6.
