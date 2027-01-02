# Prescriptions, favourites, allergies, card operations, drug reasons, DrugRef, pharmacies

The addresses below `/rx/`, `/carlosrx/` and `/admin/ViewUpdateDrugref`. Messages, ticklers, preventions, the vaccine catalogue and the review
of telephone numbers have notes of their own (`rx-2.md`). Table of all operations: `rx-operations.tsv`; plan: `rx.md` among the
plans; exact lines for the firewall: `rx.md` among the firewall notes; patches: `rx-1-drugref.patch`, `rx-2-pharmacy-service.patch`, `rx-3-allergies-draft.patch`. Classes are named without
their package `io.github.carlos_emr.carlos`; pages lie below `src/main/webapp/WEB-INF/jsp`.

## State

Three patches on the final base. `rx-1` and `rx-2` are finished; each applies alone. `rx-3` goes on top of both and is not finished.

**`rx-1-drugref.patch`, finished.** One address answered three questions about the drug database, chosen by `method`. Now `prescript.web.DrugRefUpdateController`:
`/admin/ViewUpdateDrugref` (GET, page), `/rx/startDrugrefUpdate` (POST), `/rx/drugrefUpdateStatus` (GET), `/rx|carlosrx/drugrefVersion` (GET). The answer kept for a minute and the DrugRef client live in
`prescript.service.DrugRefUpdateService`. `updateDrugrefDB` (both directories), `ViewUpdateDrugrefController`, `RxUpdateDrugrefController` and `DrugRefUpdateAccess` are gone. The browser check that must never start a
real update of the drug database knows the new address.

**`rx-2-pharmacy-service.patch`, finished.** `prescript.service.RxPharmacyService` with its DAOs in the constructor replaces `RxPharmacyData` in the controller, the prescription PDF and seven pages. It is not called
`PharmacyService` because a bean of that name exists (`webserv.rest.PharmacyService`); the same is true for `AllergyService`. The list of pharmacies comes from the controller instead of the page. Deleting a pharmacy and its
links to patients is one transaction. Five methods nobody called are gone (`searchPharmacy`, `searchPharmacyCity`, `addPharmacy`, `updatePharmacy`, `getPharmacyByRecordID`); the queries of `PharmacyInfoDao` stay.

The addresses of the pharmacies themselves (`prescript.pageUtil.RxPharmacyController`: `managePharmacy` is the list and nothing else, eight operations have addresses of their own) are in the base already.

**Tests of `rx-1` and `rx-2` together**
- On the final base, both patches applied: 1010 passed, 0 failed. That is every test class of the two features, the JSP tests of the pages, `PharmacyInfoDaoIntegrationTest` and the list tests (addresses, form fields,
  declared rights, moved operations, construction and wiring of all controllers, refusal of GET, raw output in pages). Main and test sources compile without an error.
- Before the merge with the final base: 26 classes, 1013 passed, 2 failed; one was the recorded number of raw expressions (corrected, passes), the other a test of the base that is gone now.
- `node --test` for the eight script tests that name pages or addresses of the two patches, `page-routes.test.js` and `waf-exclusion-routes.test.js` among them: 137 passed. All 746 script tests ran before the merge:
  nothing failed that does not also fail in the base.
- Never run: any browser check, the firewall engine, the complete list of checks before a push (`page-routes` passes; the others did not end in time). No test draws `SelectPharmacy2.jsp`: open
  "Preferred pharmacies" of a patient once in both directories.

## Not finished

**`rx-3-allergies-draft.patch`: allergies, the next portion, Java only.** With it alone the pages do not work, and `RxPatientWriteAuthorizationUnitTest` does not compile (it uses five of the old classes): apply it when you start that portion.
- In the patch: `RxAllergyController` (replaces `RxShowAllergy`, `RxDeleteAllergy`, `RxSearchAllergy`, `RxAddReaction`, `RxAddAllergyController`), its forms `RxAllergyForm`, `RxAllergySearchForm`, `RxReactionForm`,
  `AllergyComposer` (makes the entry from the form), the services `RxAllergyService`, `RxAllergyWarningService`, `AllergenSearchService`; `RxPatientData.Patient` loses the seven methods that wrote allergies,
  `RxSessionBean` the value `view`; seven new test classes; the seven old classes and six old test classes are taken away.
- Tested: the seven test classes against the branch before the merge, all green (240 tests together with `JspOutputEncodingPolicyUnitTest`). The old files are unchanged in the final base.
- Missing: the pages, the two dialog scripts, the browser checks, the tests and lists that name the old classes, firewall lines, tables. The steps stand in the plan, section 7.

Everything else of the module is as it was in the base; nothing half converted is in the patches.

## Next steps

1. Apply `rx-1` and `rx-2`, run the checks before a push and the two browser checks `drugref-update` and `rx-fax-pharmacy-phone`, commit each as one commit.
2. Allergies: apply `rx-3`, then follow section 7 of the plan. The old and the new controller declare the same addresses, so everything goes into one commit; with both the application does not start.
3. Retired saving inside `RxWriteScriptController`: write the one missing test, then delete the unreachable code (plan, section 2, table of tests).
4. `setRenderedCards` and `stageNewCard` of `RxWriteScriptController` are called by three other controllers; no controller may call another. They belong into the class that keeps the cards.
5. The other classes feature by feature (plan, "Classes at the end").
6. The other `Rx…Data` classes still fetch their DAOs with `SpringUtils.getBean`. Turn each into a service when a portion touches it, not all at once.

Traps that cost time here:
- After each change of an address run **all** `scripts/*.test.js` (18 minutes): one overlooked use of `method=save` stood in a test that names no pharmacy in its file name.
- `moved-operations.tsv` is sorted as a whole. At a merge conflict take the version of the base and add the rows again.
- A missing or unreadable number in a form record is `null`, not 400. A number that is required is a `@RequestParam int`.
- A field named `ID` cannot be a record component; take it with `@RequestParam(name = "ID")` beside the form.
- A box to tick needs `value="true"`: a flag is true only for `true`, not for `on`.
- An address whose last part begins with add, save, delete, remove, cancel, close … is refused for GET by `HttpMethodGuardFilter`: never name a read that way.
- `docs/cds-spec-review.json` holds checksums of `RxWriteScriptController` and `RxStashSaveService`: each change needs a review note and the new checksum.

## Found, not changed

- The setting `allergies.flat_results` has no effect: `rx/ChooseAllergy2.jsp` and `carlosrx/ChooseAllergy2.jsp` ask a variable `oscarProperties` that nothing defines; only a test sets it.
- `share/javascript/rx-allergy-dialog.js:115`: a failed reactivation in the `/rx/` pages is reported with "could not be inactivated".
- `scripts/gap-provider-messenger-write-to-encounter-playwright-checks.js:49,73` look for the audit text `MsgWriteToEncounterController`; the class writes `MsgWriteToEncounter2Action` on purpose. The check fails and leaves rows behind.
- `RxDrugRef.getLastUpdateTime` has no caller.
- The longer list with file and line stands in the plan, section 6.
