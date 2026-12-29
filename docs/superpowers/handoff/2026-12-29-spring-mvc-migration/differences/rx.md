# rx: prescriptions, favourites, allergies, pharmacies, drug database

Form of `differences.md`. "Before" is the Struts version unless something else is said. Classes are named without `Controller`; pages lie below `src/main/webapp/WEB-INF/jsp`.
"Both directories" means that the same is true below `/rx/` and `/carlosrx/`.

- rx-1 Pharmacies (`RxPharmacy`), both directories. Each operation has its own address, `managePharmacy` is the list and nothing else.
  - `pharmacyDetails` for a pharmacy that does not exist: before an empty 200, now 404. Missing or unreadable number: before an empty 200, a 0 as the number of patients, or 500, now 400.
  - `addPharmacy` answers the stored pharmacy, as `savePharmacy` does; before `{"success":true}`. `unlinkPharmacy` answers the number of the link as a number, not as a text. The pages read neither.
  - A change that fails: the 500 page with an incident number; before 500 with the JSON `INCOMPLETE_PHARMACY_UPDATE`. The user reads the same message, because the page shows its own text for any failure.
  - Deleting a pharmacy and taking it off the lists of the patients happens together or not at all; before, a failure in between left links to a deleted pharmacy.
  - The firewall lets the notes of a pharmacy through in both directories (rule 1115); before only below `/rx/`.
  Tests: `RxPharmacyControllerUnitTest`, `RxPharmacyServiceUnitTest`, `PharmacyInfoDaoIntegrationTest`. Recordings: the stories `rx`, `carlosrx` and `more` send the old forms, which are refused.
- rx-2 Drug database (`DrugRefUpdate`): `/rx/startDrugrefUpdate`, `/rx/drugrefUpdateStatus`, `drugrefVersion` in both directories. State and version are asked with GET, the start takes POST only.
  Without the right: the 403 page, before the 500 page. The question for the last update alone (no `method`) is gone, no page asked it.
  Tests: `DrugRefUpdateControllerUnitTest`, `DrugRefUpdateServiceUnitTest`, `scripts/drugref-ui-state.test.js`. Recordings: none, the stories leave DrugRef out.

## Found, not changed

Nothing for the public list yet.

## Nothing reaches it

- `PharmacyInfoDao.searchPharmacyByNameAddressCity`, `searchPharmacyByCity`, `getPharmacyByRecordID` and the two writes with single values: the pages filter the list in the browser. The five methods of the former
  `RxPharmacyData` that called them are gone.
- `RxDrugRef.getLastUpdateTime`.

## Addresses that go

| address | what it did | used by | instead | risk |
|---|---|---|---|---|
| `/rx/managePharmacy2`, `/carlosrx/managePharmacy2` | second name of `managePharmacy` | no page | `managePharmacy` and the addresses of its operations | none known |
| `/rx/updateDrugrefDB`, `/carlosrx/updateDrugrefDB` | all questions about the drug database | the administration page and every prescribing page | `startDrugrefUpdate`, `drugrefUpdateStatus`, `drugrefVersion` | a page left open during the update shows no version until it is loaded again |
