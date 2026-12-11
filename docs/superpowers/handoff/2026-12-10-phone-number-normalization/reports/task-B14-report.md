# B14 page-level phone rules

Base `fa51b23d1b3`, worktree `/workspace/work/phone-b14`, branch `local/phone-normalization-b14`.

## Implementation

- Removed both demographic formatter definitions, the add form's pre-submit calls, the six blur bindings and the edit body's stray argument-free call. The edit onload still reaches the roster check. The pre-existing lab-supplied home phone reader and registration bindings remain in place.
- Removed both provider override validation scripts and submit-button handlers and the obsolete fixed-character error from the phone JSP. Both override inputs remain successful, enabled named controls when explicitly cleared. The two provider actions already delegate to the shared Java form validator in this base. The provider add and program edit input limits already meet the B13 contract.
- Appointment Add and Edit use the shared reader's number outcome and shown value. The old detector recognized a delimited phone after address/HIN detection. A compact nine- or ten-digit health number keeps its original HIN search mode even if its digits also make a valid phone. DOB and card-swipe decisions retain their original order. International input deferred by the lightweight browser parser retains the prior search fallback, per the specified number-outcome decision.
- Pharmacy Add and Edit use the same pre-post path. A changed flagged field stops the save before any confirmation. The page asks for an empty fax with the localized required-fax message after the reader has had a chance to clear a typed placeholder. The existing edit confirmation, sanitizer, form serialization and jQuery AJAX error hook remain. The hook handles B12's HTTP 400 JSON errors keyed by pharmacy control name, sets the matching associated alert's textContent, and focuses the first refusal without navigating or replacing form data. Unknown/malformed failures use the existing generic path. The professional editor retains its work-phone presence rule. Neither rule was added server-side.
- Widened twelve clinical record inputs on four forms to 40. Reworded the five bundles' format hints as examples or neutral instructions. The consultation and cover-page placeholders reuse the encoded, localized example. Kept the existing translation keys.
- The policy test scans all regular files below the deployed web root for the retired B14 names and patterns. It also checks the two provider actions, twelve record controls, optional provider overrides and the professional work-phone requirement. B15 owns the consultation checkPhone, resend and fax-delivery checks. No workflow or production Java source was changed.

## Test-driven evidence

- Before production edits, compiled the new policy test plus a two-method driver with the JDK 25 `javac -proc:none` and B13's Surefire classpath rebuilt for this worktree. `java -cp @target/b14-focus/classpath io.github.carlos_emr.carlos.phone.Check` failed both checks. The page rule check named all ten offending JSPs. A clinical control had a limit of 15 instead of 40. Log `target/b14-policy-direct-red.log`. The Maven baseline job queued before these edits was cancelled after the direct baseline evidence was recorded.
- The new appointment case failed on both original pages. Against the original pharmacy JSP, the Add path showed the old format list and the Edit path displayed the confirmation before the required-fax check. The original page bytes for the latter were read using `git show HEAD:src/main/webapp/WEB-INF/jsp/rx/ManagePharmacy2.jsp`. The page-script harness evaluates the JSP context-path expression as the servlet would. Logs `target/b14-node-red.log` (appointments) and `target/b14-pharmacy-baseline.log` (pharmacy; corrected harness).
- Node 22.24 focused checks: `node --test scripts/carlos-phone-input.test.js scripts/dob-search-keyword.test.js scripts/rx-write-failure-notification.test.js scripts/demographic-registration-dates.test.js scripts/demographic-postal-validation.test.js`, 75 tests, zero failures or skips. Log `target/b14-node-green.log`.
- The qualified release runner used Node 22.24.0 and its pinned carlos-ctl checkout. All 8,828 cases across 614 files passed with zero failures, skipped cases, cancellations or TODOs. The release generator regenerated the case inventory directly from this report. Evidence in `target/b14-node-ci-results.json` and `target/b14-node-inventory.log`.
- The B13 strict observer ran the shipped phone-input browser fixture with the onboarding environment. Chromium 149.0.7827.55, 35 assertions, clean shutdown and exit zero. Proof `target/b14-phone-browser/`.
- Additional Chromium checks extracted and ran the production JSP handlers and controls with the real shared script, jQuery and form serialization. They verified five scenarios across pharmacy Add/Edit, both Rx overrides and professional contact. A test-only request interceptor returned the B12-shaped 400; the typed fax remained, the returned text appeared safely and the first faulty control received focus. This browser exercise used fixture responses. The controller verifies the deployed B12 writer and current app session at integration. Script and output `target/b14-browser-pages.cjs` and `target/b14-browser-pages.log`.
- The CDS crosswalk check using `/workspace/work/phone-ci-python/bin/python scripts/cds-spec-crosswalk.py --check` verified 407 fields. `git diff --check` passed.

## Files

- `src/main/webapp/WEB-INF/jsp/appointment/{addappointment,editappointment}.jsp`
- `src/main/webapp/WEB-INF/jsp/demographic/{add,add-form-personal,edit,edit-form-personal,demographiceditdemographic.js}.jsp`
- `src/main/webapp/WEB-INF/jsp/provider/{providerPhone,providerFax}.jsp`, `src/main/webapp/WEB-INF/jsp/rx/ManagePharmacy2.jsp`
- `src/main/webapp/WEB-INF/jsp/form/{formbchppg1,formMentalHealthForm1,formDischargeSummary,formbcinr}.jsp`
- `src/main/webapp/WEB-INF/jsp/encounter/oscarConsultationRequest/ConsultationFormRequest.jsp`, `src/main/webapp/WEB-INF/jsp/fax/CoverPage.jsp` (hints)
- `src/main/resources/oscarResources_{en,es,fr,pl,pt_BR}.properties`
- `src/test/java/io/github/carlos_emr/carlos/phone/PhoneFormControlsPolicyUnitTest.java`
- `docs/testing/release-2026.08-node-cases.json` (generated)
- `scripts/{demographic-postal-validation,demographic-registration-dates,dob-search-keyword,rx-write-failure-notification}.test.js`

## Integration

B12 confirmed the Ajax response uses HTTP 400 with `success: false` and `errors` carrying messages under `pharmacyPhone1`, `pharmacyPhone2` and/or `pharmacyFax`. The controller integrates the changes in plan order. B15 also edits the consultation and cover pages and adds its own policy assertions. B30 owns release path bindings and coverage floors.

## Final verification and self-review

The final JDK 25/Maven command used the onboarding activation, then:

```sh
/workspace/work/phone-heavy mvn -o -B -ntp -Dtest.forkCount=1 \
  -Dmaven.compiler.useIncrementalCompilation=false -Dmaven.test.failure.ignore=false \
  '-Dtest=PhoneFormControlsPolicyUnitTest,PhoneFormValidatorUnitTest,PhoneField*UnitTest,ProEditPhoneNum2ActionUnitTest,ProEditFaxNum2ActionUnitTest,ClinicalFormJasperRenderingUnitTest' \
  -Pjspc process-sources resources:resources compiler:testCompile jacoco:prepare-agent surefire:test \
  io.leonard.maven.plugins:jspc-maven-plugin:5.0.0:compile@jspc \
  io.leonard.maven.plugins:jspc-maven-plugin:5.0.0:compile@jspc-dispatched-fragments
```

The process-sources Checkstyle audit completed, 74 tests passed across six suites, and fresh Jasper generated 1,002 JSPs and eight dispatched fragments with zero errors. Maven reported BUILD SUCCESS. See `target/b14-green.log` and the Surefire XML. The final direct policy driver also ran all five methods against the worktree and passed, log `target/b14-policy-direct-green.log`.

I reviewed all 27 staged paths and the actual browser save and search entry points. The generated release inventory reflects four modified test files and two additional pharmacy case identities. The unchanged provider and program markup meets the existing registry guard, and the provider Java actions use the shared server checks. The root's end-to-end B12 verification and the later B15 fax-delivery work are distinct from these browser-page changes.

Commit `0e878a0a23a34183dc31b84e6fbd78e7c264563e`, `fix: remove each page's own phone formatter, validator and limit`. The worktree is clean and the commit has the required trailers.

## Authenticated pharmacy editor verification

The controller ran the real Save button in the pharmacy modal with only carlosPhoneInput.js blocked, on authenticated Chromium 149 and the stock development database on MariaDB 11.8.8. On the B12 server at 75f78dd115c, the actual button submitted with its normal confirmation and CSRF and received HTTP 400, but there was no visible localized field error. A private combined test build with that server and B13/B14 at 0e878a0a23a returned the same HTTP 400, focused the refused field and showed the localized label, chosen reason and Notes destination beside it. Both the typed phone and address remained. The database row and archive count were unchanged. Correcting through the same button returned HTTP 200, persisted the address, and retained the two native contact strings and SQL NULL alternate phone. Cleanup restored the stock count of 3,000 charts. This combined-build check supplements the formal review on the integrated branch.
