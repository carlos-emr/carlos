<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
`patches/rx-owner-spotbugs-exclude.patch` applies to 17f3cfde304.

# rx: prescriptions, allergies, pharmacies, drug reference, messenger, ticklers, preventions, phone review (eForms: `eform.md`)

First part: up to 27bcb984ac7, read by reviewers (no blocking finding is open). Second part, 31 December: ceaaf871130 to 17f3cfde304, eight commits, **read by nobody else yet**: printed prescription, course without an end date, prescribing again, drug search, favourites with their copying, groups and side menus, the text in the encounter, the way back to the list of messages.

## Converted

The prescribing page, prescribing again, drug search, favourites, the printed prescription, the text in the encounter (old and new addresses: `moved-operations.tsv`), allergies, pharmacies, reasons for a drug, drug profile and drug information, the messenger, the tickler lists and forms, preventions and their settings, the review of phone numbers.
Each operation has one address and one declared right, constructor injection, and writes that store several rows are one transaction. Changed behaviour: `differences/rx.md`.

## Tests

- First part: the module ran once as a whole (300 classes, 11,133 tests); the red classes were green after their repair.
- Second part: each portion ran with the classes it changes and the list tests. On the tree of the last commit ran all of `prescript`, `carlosrx` and every class that names a changed one, without the parser tests: 168 classes, 6,227 tests, 1 failed. The classes that this run leaves out were green in the runs of their own portions.
  The one that fails is `MessengerJspRouteMigrationTest.shouldPostItemKeysNotHtml_forGeneratePreviewJsp`: it looks for the old text of a form in `generatePreviewPDF.jsp`. The second part touches neither of the two files. `PageControllerContractUnitTest`, which some lists name, is not in the tree.
- Node: the whole folder ran on a copy with all changes of the second part (10,159 tests). One was red, `scripts/dependency-security.test.js:71` (parse5): the installed `node_modules` of this machine are older than the lock file. Repeat it after `npm ci`.
- Firewall on the real engine: complete set 5,644 of 5,644 at 6b78ab1600d. The rules of the second part (1099, 1112, 1147 and the printed prescription) were checked by their unit tests only. Repeat the complete set after the join (about 45 minutes).

## Open, the most important first

1. eForms: done except the five servlets and the form pages, see `eform.md`.
2. Writes without one transaction, from `src/test/resources/mvc/unfinished-writes.txt`: `RxPharmacyController.store`.
3. After the join: `python3 scripts/ci/release-scope-audit.py --inventory-only --output <file>`.
4. Servlets (QR code, printed and faxed prescription): done (31 December 2026), see `messenger-servlets.md`.
5. Helper classes that fetch their services themselves: `RxPrescriptionData`, `RxPatientData`, `RxProviderData`, `RxCodesData`, `RxUtil`, `MedicationTimeline`, `LimitedUseLookup`, `DrugPriceLookup`, `PreventionData`, `PreventionManager`, `PreventionDisplayConfig`, `PharmacyManager`, the `Msg*` helpers, `EFormUtil`.
6. Never tried on MariaDB with two connections: `RxSavedDrugService`, `DrugReasonService`, `RxAllergyService`, `CarlosRxAllergyWrite`, `TicklerEditService`, `PreventionRecordService`, `PrescriptionReprintService`, `PrescriptionManagerImpl.setPrescriptionSignature`, `RxFavoriteService` (its lock is `FavoriteDao.findForUpdate`), `RxFavoriteCopyService`, `RxEncounterNoteService`.
7. Small: `scripts/lib/authz-read-routes.js:321-322` names `rx/searchAllergy` twice; `HttpMethodGuardFilter.java:389` and its test name `formAction` of the prevention manager, which is gone; the coverage floors name deleted classes; `docs/testing/release-2026.08-node-cases.json` keeps old names of cases in `prevention-h1n1-options.test.js` and
   `tickler-confirmation.test.js`. Four long methods of `RxStashSaveService` stay above the SonarCloud limit; the save of a prescription should not be taken apart in passing.

## Browser checks to run (none ran)

All checks whose names begin with `rx-`, `carlosrx-`, `allergy-`, `messenger-`, `tickler-`, `prevention-`, `drug-`, `drugref-`, `inactive-drug-`, `boundary-rx-` and `double-submit-rx-`, and `get-reject-dispatch-params` and `chart-message-followups`; many were adapted to new addresses and never ran. First `tickler-main-list-lifecycle`: its step "Enter on a ticked task changes nothing" belongs in Firefox, where Enter used to complete every ticked task.

## Decisions of the owner

- `.github/spotbugs/spotbugs-exclude.xml` names `RxDrugInfoController` and four methods of `RxRePrescribeController` that are gone: `rx-owner-spotbugs-exclude.patch`. Line 529 names a method of `RxUtil` that was gone before.
- Rights in the messenger are uneven and stay as they are: marking a message as read asks for `_msg` update, so somebody who may only read gets 403 for the own inbox.
- After #7912: a stored prevention with an unknown status that is saved unchanged becomes "given" (`PreventionRecordService#storedOutcome`).
- `creation_date` of a tickler changes with every edit; that needs a migration.
- The retired full-page prescription editor (`DEF-206`: `WriteScript.jsp`, `RxRetiredEditorController`, `LegacySigPreviewService`, `RxWriteScriptForm`, `RxWriteScriptViewModel*`, `writeScript.js`, `rx-legacy-sig.js`, rule `1107`) is **retired** on `claude/fervent-wozniak-c3t9dk` (`2ad51a862a` merge). `RxWriteScriptController` stays live for `/rx/` and `/carlosrx/`.

## Traps

- `/rx/…` and `/carlosrx/…` are separate addresses and pages. A firewall rule for one always needs the other.
- A form must not have a write address as its default unless it has a submit button (`scripts/form-default-address.test.js`).
- `HttpMethodGuardFilter` infers a write from names that begin with add, save, delete, update or create.
- `PreventionSubmissionGuard.Claim.storageStarted()` is called inside the transaction of the service. `LogAction.addLog` is asynchronous: call it after the service has returned.
