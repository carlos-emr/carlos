<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# Ontario billing: what is done and what is left

Final commit: `52d1dba0c2e` (on top of `fee9d651630`, which is joined already). Patches: `billing-on-forms.patch` and `billing-on-undo-fourteen-repairs.patch`; both apply to `52d1dba0c2e`.

**Converted:** every class of the module (`billings/ca/on`, Ontario parts of `billing`): each operation has its own address, declared right and service; the servlet that uploads the remittance advice is a controller. Differences for users: `docs/spring-mvc-migration.md` (Dnew-on-billing-1 to 15) and `docs/superpowers/handoff/2026-12-29-spring-mvc-migration/differences/on-billing.md` (on-billing-1 to 26).

## The last commit (compiled and tested, see the last section; not in a browser)

1. "Unbill" in the billing history always takes the claim, and only one of the patient of the page (`ClaimUnbillService.unbill`, `BillingCorrectionRecordService.unbillClaimOfPatient`).
2. The bill that "=B" replaces is always a claim (`ReplacedBillRemovalService`); the older table is searched by appointment only.
3. "-B" opens the appointment again also when its older bills were all deleted before.
4. Simulation, rejected claims and corrections are shown without an inactive provider. A payment for a service that was taken off the bill is refused.
5. In a later commit (`d7a135121a2`, 31 December 2026), labels and headings of ten pages: batch billing, code searches, third-party payments, places, forms and the correction page. A screen reader can name every field; `FieldNames` lets a page test ask for the fields that have no name. Page tests: 18 classes with 184 tests (2 red, repaired), then 8 classes with 93, none red. Not run: the browser checks `billing-on-admin-config` and `billing-on-invoice-third-party`.

## The release has this fault

#7950: with `isNewONbilling` off, "Unbill" and "=B" can delete a bill of another patient and leave the right one. The SQL in it was not run on MariaDB, and the fault was not reproduced in a browser.

## Open, the most important first

1. **Browser checks:** 139 checks need Ontario billing pages (names begin with `billing-on-`, `gap-billing-`, `authz-`). None has run on this line. First: `billing-on-correction-delete`, `billing-on-hospital-shortcut`, `gap-billing-bill-form-validations`. Failed before this work too: `billing-on-7154-claims` (A5, A18), `billing-on-7154-setup` (D8).
2. **Repairs whose tests were never seen failing.** The four of the last commit, and fourteen older ones: DEF-148 (delete an INR record with an old code), 149 (success text although nothing was written), 153 (six old addresses `/billing/DbManageBillingform…` are gone), 159 (right before the numbers of the schedule upload), 160 (title of the diagnosis change), 163 (refused batch called "Batch Saved"), 164 (batch entry locked), 165 (replaced bill read committed), 166 (payments window), 167 (MOH files unpacked by GET), 168 (invoice list not cached), 169 (percentage fee stored as `.00`), 170 (service code saved by GET), 171 (review mark and region of a bill from an appointment). To do it: apply `billing-on-undo-fourteen-repairs.patch` in a scratch copy and run the tests of the changed classes. A test that stays green proves nothing and has to be corrected.
3. **Validation on the forms:** `billing-on-forms.patch` (62 files, never compiled) moves the checks of 13 forms onto their form classes, with eight texts in five languages, and puts `OhipClaimExtractService` into one transaction with `OhipClaimExtractTransactionIntegrationTest`. It needs the common validation part (`docs/web-pages.md`, "validation") in the branch first.
4. **List of unfinished writes:** `InrBillPersister.persist` needs `@Transactional`. These store in several steps on purpose and need an entry with a reason in `ControllerWritesUnitTest.IN_STEPS`: `BillingDiskCreationService.createNewGrpDiskName`/`createNewSoloDiskName`, `BillingOnDiskService.generateNewDisk`/`regenerateDisk`, `MohReportImportService.importStored`.
5. `docs/web-pages.md` and `rules.md` link to `BillingFormServiceCodeInput` below `billing/web`; the class is in `billings/ca/on/web`.
6. Two corrections of earlier commit messages: `f130fa9f6ab` ("nobody set") is true for `BillingDeleteWithBillNo` only; `27168a5f29b` means the creation of a claim file, not the report at the end of the year.

## Faults that are known and not repaired

- `GenerateRaSummaryViewModelAssembler:187,264` looks a claim number up in the older table in every mode. Its two pages are linked only by each other.
- Hospital and batch bills write no audit entry; the ordinary bill does (`BillingEntryController:208`).
- The file of a claim batch stays on the disk when the transaction of its provider is rolled back (`OhipReportGenerationService:221-227`, on purpose); the next run writes it again.
- `BillingCorrectionRecordService.updateBillingClaimHeader(header, request)` has no caller. `billings/OHIP/ExtractBean` has none outside its test.
- `BillingONPaymentDaoImpl:186` formats amounts in the language of the server (`NumberFormat.getCurrencyInstance()`).
- The hidden field `billStatus_old` in `billingEditWithApptNo.jsp`, `billingON.jsp` and `billingONReview.jsp` is no longer read.

## Decisions of the owner

- DEF-173 / #7019: what does the summary of a remittance advice show when it has no bills any more? Proposal: zero.
- DEF-174 and DEF-175: two questions about rights: [access-findings.md](access-findings.md).
- An INR row without a provider makes a bill with the provider "null", as on the release. Shall it be refused?
- `.github/spotbugs/spotbugs-exclude.xml` has three entries for classes that are gone (closed folder; nothing fails).
- Is `isNewONbilling=false` still wanted at all?

## Traps

- The numbers of `billing` and `billing_on_cheader1` are independent. Never pass a number from one to the other.
- The text of OHIP files, claim numbers and disk names must stay the same to the byte; tests compare whole files.
- `BillingDeleteNoAppt` now needs `demographic_no`; a script that posts directly must send it, otherwise 400.
- Page and firewall lists (`page-routes.tsv`, `page-data.tsv`, scriptlet baseline) are written by their tests, never merged by hand.

## Tests

On the final commit: main and test code compile; 11 classes (the changed ones of the last commit) with 210 tests, 0 failed. Before that, at `fee9d651630`: 343 classes, 7,367 tests, 8 failed for three causes, repaired and repeated. Not run: browser, the firewall engine, SpotBugs, Semgrep, CodeQL, the whole suite, MariaDB (lock order was tested on H2 only), and the Node tests after the last commit.
