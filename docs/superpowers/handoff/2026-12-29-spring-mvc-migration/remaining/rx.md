<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
Patches `rx-printed-prescription.patch`, `rx-course-without-end-date-tests.patch` and `rx-owner-spotbugs-exclude.patch` apply to 27bcb984ac75a5e4e2dddebeed94044773ea4e60.

# rx: prescriptions, allergies, pharmacies, drug reference, messenger, ticklers, preventions, phone review (and eForms, not begun)

Final head: 27bcb984ac7, on 858c09c435c. Everything up to 6b78ab1600d was read by four reviewers; no blocking finding is open. A further reader read the later commits on 31 December, up to `5d85f15cabb`: no finding that needs a repair.

## Converted

The prescribing page (one address for each operation, `moved-operations.tsv`), allergies, pharmacies, reasons for a drug, drug profile and drug information, the messenger, the tickler lists and forms, preventions and their settings, the review of phone numbers.
Each operation has one address and one declared right, constructor injection, and writes that store several rows are one transaction. Changed behaviour: `differences/rx.md`.

## Tests on the final head

- Compiled, main and tests. Java: the module ran once as a whole (300 classes, 11,133 tests, 517 failed in 29 classes); only the red classes ran again after their repair, all green in the end. That was before the seven new commits. **Not run since:** `RxAllergyServiceUnitTest` (3 new cases: who entered an allergy), `RxAllergyControllerUnitTest`, `CarlosRxAllergyWriteUnitTest`, the tests of `RxPharmacyService`, `RxWriteScriptControllerCardCorrectionUnitTest`
  (new case: the text `null` as reason), `ClinicalProseWafExclusionRegressionTest`, `MovedOperationsUnitTest`, `CdsMedicationRenewalActionUnitTest`. The new cases were never seen to fail without their repair.
- Firewall on the real engine: complete set 5,644 of 5,644 at 6b78ab1600d; the 816 cases of the prescribing addresses again with the new rules 1191-1193. Repeat the complete set after the join (about 45 minutes).
- Node: 1,069 tests of the whole folder ran, then the run was stopped. One was red, `scripts/base-url-credentials.test.js:162`: a child process ended after 10 seconds without an exit code, probably the load of the machine. Repeat it.

## Open, the most important first

1. **A course can be stored without an end date and nobody is told** (`RxWriteScriptController.java:435-444`, `RxSubmittedCardsValidator.java`, `RxStashSaveService.validateStashForDirectPersist`; DEF-191). If a typed quantity, a changed dose or frequency gives a course that ends after the year 9999,
   `Prescription.calcEndDate` leaves the date empty. Only a changed duration, unit or number of repeats is refused. `rx-course-without-end-date-tests.patch` has the tests (never compiled). Plan: `StagedSigNoticeFormatter.localizedPolicyViolations` and `saveBlockerMessage` add one text (new key, five languages) when `isEndBeyondCalendar()`
   and no end date was entered by hand; an unchanged renewal is not exempt from this one check. It needs a quantity of millions, so it is rare.
2. **Apply `rx-printed-prescription.patch`** (74 files; its main code compiled on 6b78ab1600d, its tests did not: one error, repaired since and not compiled again; no Java test has run). It replaces `RxViewScriptController`, `ViewPreview2Controller` and `ViewAddRxCommentController` by `PrintedPrescriptionController` and `SavedPrescriptionController`; a reprint and the stamp of a signature are one transaction each.
   Afterwards: read the changed classes against `docs/cds-spec-review.json`, add a line to its `reviewNotes`, renew their hashes and run `python3 scripts/cds-spec-crosswalk.py`; write the tables anew (`mvn test -Dtest=PageRouteTableUnitTest,PageDataUnitTest -Dcarlos.updateRouteSnapshot=true`; until then case 22 of `carlosrx-module.test.js` fails);
   run `python3 scripts/ci/release-scope-audit.py --inventory-only --output <file>`; remove the entries of `RxRePrescribeController` in `spotbugs-exclude.xml:576-591` for methods that are gone.
3. After Archive, Mark as read, Mark as unread and Unlink the messenger window stands at an address that takes only POST; opening it again gives 405 (`MessageListController.java:82-105, 137-148`). Answer with a redirect to the list.
4. Left with the old form of controller, 38 classes:
   - Prescribing again: `RxRePrescribeController`. `represcribe2` has no caller and can go with its page functions (`represcribeOnLoad`, `represcribe`, `rePrescribe2`). Keep the refusals 409 with the header `X-Carlos-Rx-Review`.
   - Favourites: `RxAddFavorite`, `RxUseFavorite`, `RxUpdateFavorite`, `RxDeleteFavorite`, `RxFavoriteGroups`, `CopyFavorites`, `ViewEditFavorites` and the three `ViewSideLinks…`, whose addresses stay. Drug search: `RxSearchDrug`, `RxChooseDrug`. Chart: `RxWriteToEncounter`.
     If an address changes, firewall rules 1147 (`addFavorite`), 1112 (`updateFavorite2`) and the list of 1099 change with it, in both `/rx/` and `/carlosrx/`.
   - eForms, 24 classes: `EFormAttachDocs`, `EFormLogError`, 16 in `eform/actions`, 3 in `eform/gate`, 2 in `eform/upload`, `ApConfigLookup`. Installed forms are data of the clinic: every address, parameter, script function and window call that a form can name stays, each with a contract test.
     Read first: `docs/eform-oscar19-compatibility.md`, `docs/eform-library-privilege.md`.
5. Writes that controllers still do themselves: `RxAddFavoriteController`, `RxDeleteFavoriteController`, `RxUpdateFavoriteController`, `RxRePrescribeController.recordPrintOrView`, `RxWriteToEncounterController`, `CopyFavoritesController`.
6. Servlets: `ContentRenderingServlet` (QR code; mapping `/contentRenderingServlet/**`) and `PrescriptionPdfServlet` (print and fax, `/form/createcustomedpdf`, `/carlosrx/createcustomedpdf`). The old addresses must keep printing, byte for byte. `HttpMethodGuardFilter` refuses GET on names that begin with `create`.
7. Helper classes that fetch their services themselves: `RxPrescriptionData`, `RxPatientData`, `RxProviderData`, `RxCodesData`, `RxUtil`, `MedicationTimeline`, `LimitedUseLookup`, `DrugPriceLookup`, `PreventionData`, `PreventionManager`, `PreventionDisplayConfig`, `PharmacyManager`, the `Msg*` helpers, `EFormUtil`.
8. Never tried on MariaDB with two connections: `RxSavedDrugService`, `DrugReasonService`, `RxAllergyService`, `CarlosRxAllergyWrite`, `TicklerEditService`, `PreventionRecordService`; from the patch `PrescriptionReprintService` and `PrescriptionManagerImpl.setPrescriptionSignature`.
9. Small: `scripts/lib/authz-read-routes.js:321-322` names `rx/searchAllergy` twice; `HttpMethodGuardFilter.java:389` and its test name `formAction` of the prevention manager, which is gone; the coverage floors name deleted classes; `docs/testing/release-2026.08-node-cases.json` keeps old names of cases in `prevention-h1n1-options.test.js` and
   `tickler-confirmation.test.js`. Four long methods of `RxStashSaveService` stay above the SonarCloud limit; the save of a prescription should not be taken apart in passing.

## Browser checks to run (none ran)

All checks whose names begin with `rx-`, `carlosrx-`, `allergy-`, `messenger-`, `tickler-`, `prevention-`, first `tickler-main-list-lifecycle`: its step "Enter on a ticked task changes nothing" belongs in Firefox, where Enter used to complete every ticked task.

## Decisions of the owner

- `.github/spotbugs/spotbugs-exclude.xml:978` names `RxDrugInfoController`, which is gone: `rx-owner-spotbugs-exclude.patch`. Line 529 names a method of `RxUtil` that was gone before.
- Rights in the messenger are uneven and stay as they are: marking a message as read asks for `_msg` update, so somebody who may only read gets 403 for the own inbox.
- After #7912: a stored prevention with an unknown status that is saved unchanged becomes "given" (`PreventionRecordService#storedOutcome`).
- `creation_date` of a tickler changes with every edit; that needs a migration.

## Traps

- `/rx/…` and `/carlosrx/…` are separate addresses and pages. A firewall rule for one always needs the other.
- A form must not have a write address as its default unless it has a submit button (`scripts/form-default-address.test.js`).
- `HttpMethodGuardFilter` infers a write from names that begin with add, save, delete, update or create.
- `PreventionSubmissionGuard.Claim.storageStarted()` is called inside the transaction of the service. `LogAction.addLog` is asynchronous: call it after the service has returned.
