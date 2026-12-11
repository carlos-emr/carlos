# B13 shared browser phone entry

The worktree is `/workspace/work/phone-b13`, on `local/phone-normalization-b13` from `2c8cd7b360d`. The implementation covers the shared browser reader, changed-field handling, all three save paths, and localized accessible feedback. The registry now identifies 66 stored-contact controls across the 44 writable contact fields. Four professional-contact inputs also bind to specialist columns, and the two older appointment-card keys are read-only fallbacks. Four additional transient fax controls bring the total to 70 marked inputs in 24 JSPs and fragments.

The browser defers international number formatting to Java. It preserves positional entries in a clinic list, and shows a note message for a parenthesized first area code and the digit-count message for an unbracketed one. Neither is accepted. No patient number, note or extension is included in this report. The existing B2 cases were consumed without modification. The independent seeded generator creates 5,000 inputs; only the Java test writes their answers.

## Red evidence

- `node --test scripts/carlos-phone-input.test.js` failed because the shared module was missing. Log `/tmp/b13-red-node.log`.
- `source /workspace/.onboarding/activate.sh && node scripts/phone-input-browser-check.js` failed in Chromium at the missing production script. Log `/tmp/b13-red-browser.log`.
- Invoking the two new Java test methods on the baseline classes failed on the missing answer file and on the first empty contact-control registry. The JDK 25 classpath came from the existing Surefire test lane. The runner compiled the two new JUnit classes and called their named methods directly. Log `/tmp/b13-direct-red.log`. A fresh Maven lifecycle run had already started under `mvn -o test -Dtest=PhoneEntryGeneratedUnitTest,PhoneFormControlsPolicyUnitTest -Dtest.forkCount=1 -Dmaven.test.failure.ignore=false`. Its fresh production compilation ran concurrently with editing, so it is not baseline red evidence.
- Chromium failed on the unchanged legacy entry beside an edited clinic-list neighbor, then failed when clicking another Preferred box left the prior one checked. Logs `/tmp/b13-list-red.log` and `/tmp/b13-pref-red.log`. The implemented comparisons preserve unchanged entries, blanks, and trailing separators. Checking a box selects only its own line, and unchecking can leave no preference.

## Green evidence

- `/tmp/b13-node22/node_modules/.bin/node --test scripts/carlos-phone-input.test.js` passed all five tests, with no skips, cancellations, or todos. It checked all 286 B2 browser rows and both properties over the 5,000 Java-answered entries. The environment's original Node 24 does not qualify the release inventory. Used temporary Node 22.24.0 and a private checkout of the exact pinned carlos-ctl source for the release runner.
- The strict observer recorded 35 direct assertions, Chromium 149.0.7827.55, a disconnected browser, and exit code zero. Command: with the onboarding environment active, set `CARLOS_FIXTURE_SOURCE=$PWD/scripts/phone-input-browser-check.js`, `CARLOS_FIXTURE_ROOT=$PWD`, `CARLOS_FIXTURE_PROOFS=$PWD/target/phone-browser-observed`, then run `node --require ./scripts/ci/observe-fixture-browser.cjs scripts/phone-input-browser-check.js`. It verifies the prototype-backed form control collection and the disabled Ext-box agreement rule. An earlier run failed on the disabled-box conflict before the fix, logged in `/tmp/b13-disabled-red.log`.
- `/workspace/work/phone-ci-python/bin/python -m unittest discover -s scripts/ci -p test_ci_browser_fixtures.py` passed 8/8. The workflow change consists of the two lines registering the isolated fixture. The matching contract includes its measured floor, runner SHA, and the resulting workflow SHA. The verification document now totals 22 fixtures and 4,739 minimum assertions.
- An additional test-only differential sweep compared Java and the browser on 4,500 synthetic punctuation/grouping variants. No browser rewrite differed from Java, and no flagged input was accepted by Java.
- `/workspace/work/phone-ci-python/bin/python scripts/cds-spec-crosswalk.py --check` verified all 407 fields. `git diff --check` passed.

## Files and boundaries

The production Java change is confined to `src/main/java/io/github/carlos_emr/carlos/phone/PhoneFields.java`. Browser implementation lives in `share/javascript/carlosPhoneInput.js`, `WEB-INF/jspf/carlos-phone-input.jspf`, and a message-only JSP fragment shared with the eForm toolbar. The add and edit forms, provider and contact preferences, specialist and institution pages, pharmacy, clinic and site, program and facility, BC referral doctor, ON/BC third-party addresses, and send-time fax JSPs carry the markers or load the appropriate script. The Administration shell includes it for dynamically loaded BC panels. The standalone BC page includes it when opened directly. Both eForm renderers add the script through the existing head-JavaScript API. No page-level permission or save guard was removed.

B14/B15 own removal of the old page formatters and AJAX/browser save adapters. B20 supplies the patient's actual Preferred boxes; when a companion has not yet been rendered, B13 preserves a typed star for the server. B30 owns the consolidated coverage floors and production path bindings, as confirmed by the controller. The implementation commit's production diff lists the paths for binding. Live packaged per-page save/reload and script-blocked tests belong to the downstream integrated browser task.

## Release checks

- Node 22.24.0 release run: with the onboarding environment, temporary Node 22 first in PATH, and CARLOS_CTL_SRC pointing at the checked-out pin, ran `node scripts/run-node-release-tests.js --output target/node-ci-results.json`. 8,826/8,826 passed in 614 files, zero failures, cancellations, skips, or todos, no test source changes. The inventory generator `scripts/ci/generate-node-case-inventory.py --report target/node-ci-results.json --output docs/testing/release-2026.08-node-cases.json --replace` recorded one file and five case identities beyond the prior inventory. Log in `/tmp/b13-node-all.log`.
- Fresh worktree Jasper: `/workspace/work/phone-heavy mvn -o -B -ntp -Pjspc -Dtest.forkCount=1 -Dmaven.test.failure.ignore=false io.leonard.maven.plugins:jspc-maven-plugin:5.0.0:compile@jspc io.leonard.maven.plugins:jspc-maven-plugin:5.0.0:compile@jspc-dispatched-fragments`. All 1,002 full JSPs and eight dispatched fragments translated with zero errors. Log in `/tmp/b13-jspc.log`.
- The initial Maven lifecycle run compiled all 5,550 production sources and 3,664 test sources. Both registry/markup tests passed. One generated-answer test failed because the test compiler had read the earlier answer schema while the checked-in Java-written answers had gained preference, fix and refusal metadata. The focused Maven rebuild used the final source, regenerated all 5,000 answers, and verified the output byte-for-byte against its pre-run SHA. Log in `/tmp/b13-maven-regen.log`. The regeneration command was `/workspace/work/phone-heavy mvn -o -B -ntp -Dtest.forkCount=1 -Dmaven.compiler.useIncrementalCompilation=false -Dmaven.test.failure.ignore=false -Dcarlos.phoneEntries.write=true -Dtest=PhoneEntryGeneratedUnitTest compiler:compile compiler:testCompile jacoco:prepare-agent surefire:test`.


## Strict Java regressions and self-review

The final command was `/workspace/work/phone-heavy mvn -o -B -ntp -Dtest.forkCount=1 -Dmaven.test.failure.ignore=false -Dtest=PhoneEntryGeneratedUnitTest,PhoneFormControlsPolicyUnitTest,PhoneFieldsContractUnitTest,PhoneNumberCasesUnitTest,PhoneFormValidatorUnitTest,DemographicAddRecord2ActionSubmissionUnitTest jacoco:prepare-agent surefire:test`. All 67/67 tests passed across six suites with zero skips, failures or errors, including the read-only answer check on the fresh worktree classes. See `/tmp/b13-green-java.log`. The preceding regeneration ran 1/1 with no skips. B30 coverage evidence for the only changed Java source, measured by JaCoCo against these compiled classes, is 2,590/2,592 instructions, 32/33 branches, 251/252 lines, 41/42 complexity, 25/25 methods, and 2/2 classes. See `target/jacoco.exec` and `/tmp/b13-measured-coverage.log`.

The final diff preserves the existing form handlers, permission checks, and original add-form token binding. The checks use each field's form, bypass named-control method masking, and preserve positional legacy list text. Re-generating the Java answers left the exact artifact checksum intact. No tests in the selected checks were skipped. Local commit `fa51b23d1b31627ace98d61820133ddb47c8eb10`, `feat: tidy typed phone numbers in the browser with one shared script`. The commit is confined to the B13 lane.

## Changed paths

- `.github/workflows/script-regressions.yml`
- `docs/testing/release-2026.08-ci-browser-fixtures.json`
- `docs/testing/release-2026.08-node-cases.json`
- `docs/testing/release-2026.08-verification.md`
- `scripts/carlos-phone-input.test.js`
- `scripts/ci/test_ci_browser_fixtures.py`
- `scripts/fixtures/phone/phone-entry-generated.json`
- `scripts/fixtures/phone/phone-input-fixture.html`
- `scripts/generate-phone-entries.js`
- `scripts/phone-input-browser-check.js`
- `src/main/java/io/github/carlos_emr/carlos/phone/PhoneFields.java`
- `src/main/webapp/WEB-INF/jsp/PMmodule/Admin/Facility/EditFacility.jsp`
- `src/main/webapp/WEB-INF/jsp/PMmodule/Admin/ProgramEdit/general.jsp`
- `src/main/webapp/WEB-INF/jsp/admin/clinicAdmin.jsp`
- `src/main/webapp/WEB-INF/jsp/admin/provideraddarecordhtm.jsp`
- `src/main/webapp/WEB-INF/jsp/admin/providerupdateprovider.jsp`
- `src/main/webapp/WEB-INF/jsp/admin/sitesAdminDetail.jsp`
- `src/main/webapp/WEB-INF/jsp/administration/index.jsp`
- `src/main/webapp/WEB-INF/jsp/billing/CA/BC/billingAddReferralDoc.jsp`
- `src/main/webapp/WEB-INF/jsp/billing/CA/BC/onAddEdit3rdAddr.jsp`
- `src/main/webapp/WEB-INF/jsp/billing/CA/ON/onAddEdit3rdAddr.jsp`
- `src/main/webapp/WEB-INF/jsp/demographic/add-form-personal.jsp`
- `src/main/webapp/WEB-INF/jsp/demographic/add.jsp`
- `src/main/webapp/WEB-INF/jsp/demographic/addEditContact.jsp`
- `src/main/webapp/WEB-INF/jsp/demographic/addEditProfessionalContact.jsp`
- `src/main/webapp/WEB-INF/jsp/demographic/edit-form-personal.jsp`
- `src/main/webapp/WEB-INF/jsp/demographic/edit.jsp`
- `src/main/webapp/WEB-INF/jsp/eform/efmformadd_data.jsp`
- `src/main/webapp/WEB-INF/jsp/eform/efmshowform_data.jsp`
- `src/main/webapp/WEB-INF/jsp/eform/eformFloatingToolbar/eform_floating_toolbar.jspf`
- `src/main/webapp/WEB-INF/jsp/encounter/oscarConsultationRequest/ConsultationFormRequest.jsp`
- `src/main/webapp/WEB-INF/jsp/encounter/oscarConsultationRequest/config/AddInstitution.jsp`
- `src/main/webapp/WEB-INF/jsp/encounter/oscarConsultationRequest/config/AddSpecialist.jsp`
- `src/main/webapp/WEB-INF/jsp/fax/CoverPage.jsp`
- `src/main/webapp/WEB-INF/jsp/provider/UserPreferences.jsp`
- `src/main/webapp/WEB-INF/jsp/provider/providerFax.jsp`
- `src/main/webapp/WEB-INF/jsp/provider/providerPhone.jsp`
- `src/main/webapp/WEB-INF/jsp/provider/providerpreference.jsp`
- `src/main/webapp/WEB-INF/jsp/provider/setAppointmentCardPrefs.jsp`
- `src/main/webapp/WEB-INF/jsp/rx/ManagePharmacy2.jsp`
- `src/main/webapp/WEB-INF/jspf/carlos-phone-input.jspf`
- `src/main/webapp/WEB-INF/jspf/carlos-phone-messages.jspf`
- `src/main/webapp/WEB-INF/jspf/demographic-field-length-limits.jspf`
- `src/main/webapp/share/javascript/carlosPhoneInput.js`
- `src/test/java/io/github/carlos_emr/carlos/phone/PhoneEntryGeneratedUnitTest.java`
- `src/test/java/io/github/carlos_emr/carlos/phone/PhoneFieldsContractUnitTest.java`
- `src/test/java/io/github/carlos_emr/carlos/phone/PhoneFormControlsPolicyUnitTest.java`
