<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# Ontario billing: what is done and what is left

The earlier work through `52d1dba0c2e` is on the branch. The following checks were made after `46794c1a99` on 31 December 2026.

## Forms and claim extraction

The forms patch has been integrated with changes. Both OHIP extraction entry points now join a transaction. With the old service, failure on the second read left the first claim billed in both paths. The tests check that both stay open on failure and that a restricted extraction leaves a second provider's claims alone even with the same OHIP number. The caller still owns the transaction for the provider's files.

The form rules cover location pairs, style declarations, service codes and orders, favourites, claim reports, old bill numbers and statements. The nine-digit limit and leading zeros survive binding of `billing_no`. The calendar retains its specific 400 reasons. The diagnosis and premium grids submit repeated fields. The two changes to the field inventory were reviewed. The route table and role requirements are unchanged.

- 603 affected and common Java cases, 19 on Ontario MariaDB 11.8.8 with Flyway, and 165 Node cases passed. No skips.
- Chromium exercised diagnosis submission, premium add and delete, invalid form ID, missing style name and invalid declarations. These used embedded Tomcat, FAKE fixtures, mocked persistence and a FAKE CSRF response. Packaged and Struts comparisons remain open.
- The undo patch ran only in a scratch copy. Reintroducing DEF-148, 149, 159, 160 and 163 through 171 produced 23 test failures. The missing upload privilege also stopped route registration. Restoring only the obsolete add address (DEF-153) separately failed the route table check on that address. All 369 cases passed on the intact branch. These overlap the 603 above.
- The four later repairs in the next section still need their own negative controls. The larger browser run, release qualification and independent review remain open.

**Converted:** every class of the module (`billings/ca/on`, Ontario parts of `billing`): each operation has its own address, declared right and service; the servlet that uploads the remittance advice is a controller. Differences for users: `docs/spring-mvc-migration.md` (Dnew-on-billing-1 to 15) and `docs/superpowers/handoff/2026-12-29-spring-mvc-migration/differences/on-billing.md` (on-billing-1 to 26).

## Earlier repairs through 52d1dba0c2e

1. "Unbill" in the billing history always takes the claim, and only one of the patient of the page (`ClaimUnbillService.unbill`, `BillingCorrectionRecordService.unbillClaimOfPatient`).
2. The bill that "=B" replaces is always a claim (`ReplacedBillRemovalService`); the older table is searched by appointment only.
3. "-B" opens the appointment again also when its older bills were all deleted before.
4. Simulation, rejected claims and corrections are shown without an inactive provider. A payment for a service that was taken off the bill is refused.
5. In a later commit (`d7a135121a2`, 31 December 2026), labels and headings of ten pages: batch billing, code searches, third-party payments, places, forms and the correction page. A screen reader can name every field; `FieldNames` lets a page test ask for the fields that have no name. Page tests: 18 classes with 184 tests (2 red, repaired), then 8 classes with 93, none red. Not run: the browser checks `billing-on-admin-config` and `billing-on-invoice-third-party`.

## The release has this fault

#7950: with `isNewONbilling` off, "Unbill" and "=B" can delete a bill of another patient and leave the right one. The SQL in it was not run on MariaDB, and the fault was not reproduced in a browser.

## Open, the most important first

1. **Browser checks:** 139 checks need Ontario billing pages (names begin with `billing-on-`, `gap-billing-`, `authz-`). The packaged comparison is still needed. Start with `billing-on-correction-delete`, `billing-on-hospital-shortcut`, `gap-billing-bill-form-validations`. Failed before this work too: `billing-on-7154-claims` (A5, A18), `billing-on-7154-setup` (D8).
2. **List of unfinished writes** — `InrBillPersister.persist` needs `@Transactional`. These store in several steps on purpose and need an entry with a reason in `ControllerWritesUnitTest.IN_STEPS`: `BillingDiskCreationService.createNewGrpDiskName`/`createNewSoloDiskName`, `BillingOnDiskService.generateNewDisk`/`regenerateDisk`, `MohReportImportService.importStored`.
3. Two corrections of earlier commit messages: `f130fa9f6ab` ("nobody set") is true for `BillingDeleteWithBillNo` only; `27168a5f29b` means the creation of a claim file, not the report at the end of the year.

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
- `isNewONbilling=false` is **retired** on `claude/fervent-wozniak-c3t9dk` (`478d334fd` merge; `OntarioBillingModeStartupValidator` refuses explicit `false` on Ontario deployments, `ExtractBean` and `InrBillPersister` and `ViewInrGenINRbilling` and `VisitReportData` deleted, `GenerateRaSummaryViewModelAssembler` moved to `BillingONCHeader1Dao.findWithItems(...)`). `POST /billing/CA/ON/ViewGenRASummary` and `ViewGenRASummaryDetail` remain linked only to each other (`onGenRA.jsp` links to `ViewOnGenRASummary`) and may be retired separately.

## Traps

- The numbers of `billing` and `billing_on_cheader1` are independent. Never pass a number from one to the other.
- The text of OHIP files, claim numbers and disk names must stay the same to the byte; tests compare whole files.
- `BillingDeleteNoAppt` now needs `demographic_no`; a script that posts directly must send it, otherwise 400.
- Page and firewall lists (`page-routes.tsv`, `page-data.tsv`, scriptlet baseline) are written by their tests, never merged by hand.

## Tests

On the final commit: main and test code compile; 11 classes (the changed ones of the last commit) with 210 tests, 0 failed. Before that, at `fee9d651630`: 343 classes, 7,367 tests, 8 failed for three causes, repaired and repeated. Not run: browser, the firewall engine, SpotBugs, Semgrep, CodeQL, the whole suite, MariaDB (lock order was tested on H2 only), and the Node tests after the last commit.
