# B15 • Fax numbers entered when sending

The implementation starts at `fa51b23d1b3` on `local/phone-normalization-b15`. The task covers typed fax destinations and copy recipients on the eForm/document queue, consultation cover page, and administrative resend paths. The fax account identifier and the historical queue destination remain separate from typed input. No fax service was contacted.

## Server paths

- `FaxDestination.readTyped(String)` calls the shared reader with `PhoneFieldKind.FAX` and `PhoneRoute.FORM`, and returns the full `PhoneNumber`. The PHI-free `FaxNumberRefusedException` carries the parser's message key and digit count. A notes refusal uses the existing no-notes-box text in the UI. Reading a temporary destination has no dependency on the archive or write services.
- `Fax2Action.validateFaxInputs` reads every destination before the preview claim can be consumed. `FaxJobParams` carries the primary `PhoneNumber` and the validated `FaxRecipient[]`. The manager still supports existing Java clients supplying a string and JSON member array. Its typed branch uses the typed provider overload for the primary and all copies. The authorization checks, all-or-none queue operation, and existing claim and cleanup arrangements remain in place.
- The consultation fax action reads the whole batch before any PDF render, promotion, or write, and passes each `PhoneNumber` to the typed provider boundary. The existing error forward now renders an inline localized message that is readable even without JavaScript. The intermediate consultation cover form carries the original fax text, including separators for extensions. Jackson serializes its name and fax members before the JSP applies HTML-attribute encoding.
- The manager locks the existing job and checks its account and resend eligibility before accepting a replacement. Invalid input leaves the source state untouched. The administrative AJAX endpoint returns the key and its localized message. An unchanged prompt reuses the destination of the locked row. The page retains a refused replacement when prompting for its correction.
- B16 can build on `FaxDestination.forQueue(PhoneNumber,FaxConfig.ProviderType)`, which receives the full object; `FaxRecipient.getTypedNumber()` carries it for validated copies. The typed overload uses dial digits without an extension. Ordinary middleware queue destinations therefore use ten domestic digits. SRFax retains its existing eleven-digit domestic queue value. For SRFax international numbers the provider's compact queue form is preserved, because its fifteen-digit limit excludes the international-access prefix; its existing transmission normalizer expands it exactly once. Historical string destinations continue using the original overload. Provider transport, database comparison, and sender selection changes belong to B16.

## Browser paths

The cover page, consultation picker, both legacy eForm fax functions and the resend prompt now honor the shared reader. Both toolbar entry points call the shared check on the eForm and the toolbar fax field before submission state is set. Directory picks, the CPSO specialist search and toolbar list selections populate marked fields through `setValue`. An extension warning is visible on the send pages and on a resend with an extension. The four transient markers from B13 are retained. The policy test guards against reintroducing the removed validators.

The B0 inventory confirmed that distributed templates do not supply a visible `otherFaxInput`. The library still handles a custom authored field and the normal hidden helper. Programmatic selection and a trusted manual choice continue to follow the existing toolbar source-precedence rules. Each new fixture uses synthetic data only.

## Test-first and targeted evidence

- Before editing production, `node --test scripts/fax-control-phone.test.js scripts/eform-toolbar-phone.test.js` failed all four new tests. The old code copied an invalid choice and proceeded without a phone check. Log `/tmp/b15-red-node.log`.
- The three augmented server suites were compiled against the B13 production classes with JDK 25 and run using JUnit Platform 6.1.3. The baseline executed 168 tests, 147 successful and 21 failed. Failures demonstrated the old string handoff, missing refusal keys, and inclusion of extension digits in a destination. The exact launcher and arguments are in `/tmp/B15Run.java`; classpath `/tmp/b15-classpath`, baseline tests `/tmp/b15-baseline`, log `/tmp/b15-direct-red.log`. The separately queued Maven red invocation was withdrawn while waiting for a build slot after the baseline direct run completed.
- The initial green iteration exposed two previous expectations affected by the change. A middleware consultation formerly kept a typed domestic country prefix; the typed overload receives the shared object's ten dial digits. A malformed resend formerly returned an undifferentiated false; it now carries the parser's reason and the browser receives that reason. Both behaviors have explicit regression coverage. Unrelated queue/claim tests formerly used an invalid area code in otherwise successful paths; these fixtures now use valid synthetic destinations so their original assertions still run.
- Direct JUnit invocation `bash /tmp/b15-direct.sh <selected classes>` passed 244/244 across Fax2ActionQueueUnitTest, EctConsultationFormFax2ActionUnitTest, FaxManagerImplUnitTest, ManageFaxes2ActionUnitTest, PhoneFormControlsPolicyUnitTest, Fax2ActionDocumentClaimUnitTest and Fax2ActionAuthorizationUnitTest. No tests skipped or aborted. See `/tmp/b15-direct-final.log`. The helper compiles changed sources with the saved Maven classpath and JDK 25 before invoking the same JUnit engine.
- A long international destination regression initially failed at the legacy compact-versus-expanded provider length limit, 21/22 passing. The corrected typed adapter passed 22/22, including queue and transmission normalization. Logs `/tmp/b15-red-long.log` and `/tmp/b15-green-long.log`.
- Node 22 `--test scripts/{fax-resend,fax-control-phone,eform-toolbar-phone,carlos-phone-input}.test.js` passed 24/24, zero cancellations, skips or todos, including a corrected retry, typed extensions, international input and reuse of the unchanged job. Log `/tmp/b15-node-focused.log`.
- The real toolbar fixture loads both production scripts. Chromium exercised the actual Fax and Save buttons with an invalid value and an active submission token. It confirmed no POST or fax intent, no submission lock, an enabled Save, and exactly one plain Save after correction without a reload. The existing autocomplete, designer and programmatic-input cases still ran. The strict observer counted 1,398 assertions with Chromium 149.0.7827.55 and a clean disconnect. Log `/tmp/b15-toolbar-browser.log`, proof `target/phone-toolbar-observed/`. No workflow change was needed. The existing CI fixture checksum and assertion floor were updated.
- `/workspace/work/phone-ci-python/bin/python -m unittest discover -s scripts/ci -p test_ci_browser_fixtures.py` passed 8/8, and `/workspace/work/phone-ci-python/bin/python scripts/cds-spec-crosswalk.py --check` verified all 407 fields. Logs `/tmp/b15-ci-browser.log`, `/tmp/b15-crosswalk.log`. `git diff --check` passed.

## Integration and self-review

- Request-level JUnit/embedded Tomcat and real H2 transaction coverage: `bash /tmp/b15-direct.sh io.github.carlos_emr.carlos.fax.FaxCoverPageJspIntegrationTest io.github.carlos_emr.carlos.managers.FaxManagerImplTransactionIntegrationTest` passed 8/8, with zero skips or aborts. The actual rendered HTML's hidden inputs round-trip quoted names and extensions through the attribute boundary. A real temporary PDF and the real manager/database produced exactly two pending jobs from three typed recipients sharing two bases, with distinct extensions. Neither the poller nor a delivery transport was started. Log `/tmp/b15-direct-integration.log`.
- A repeat of the registered toolbar browser run using the final shared-check helper observed the same 1,398 assertions and clean exit. Log `/tmp/b15-toolbar-final.log`, proof `target/phone-toolbar-final/`. The browser command uses the onboarding environment and Node 22: set `CARLOS_FIXTURE_SOURCE=$PWD/scripts/eform-toolbar-browser-check.js`, `CARLOS_FIXTURE_ROOT=$PWD`, `CARLOS_FIXTURE_PROOFS=$PWD/target/phone-toolbar-final`, then run `node --require ./scripts/ci/observe-fixture-browser.cjs scripts/eform-toolbar-browser-check.js`.
- Rechecking the existing B13 real-browser fixture exposed a regression in the new message-text helper when a partial message bundle omitted the label. An existing refusal still needs its ARIA state. The fix falls back to the parser key when a localized label is unavailable, including in a template executing before its asynchronous toolbar arrives. The unchanged B13 Chromium fixture then passed 35/35 observed assertions, exit 0 and clean disconnect. Same observer command, with `scripts/phone-input-browser-check.js` and `target/phone-input-green`. Red log `/tmp/b15-shared-browser.log`; green log `/tmp/b15-shared-browser-green.log`.
- The consultation and eForm packaged Playwright scenario sources were aligned with the new behavior. The consultation checks the field's localized refusal and the name/extension on the cover page. The eForm uses a complete synthetic destination. Those database-backed packaged scenarios belong to the later integrated browser run. B15's observed browser work used isolated fixtures only.

## Release checks

- Node 22.24.0 passed 8,833/8,833 cases across 616 source files with zero failures, cancellations, skips or todos and `sourceChanged=false`. With the onboarding environment active, set `PATH=/tmp/b13-node22/node_modules/.bin:$PATH` and `CARLOS_CTL_SRC=/tmp/b13-ctl`, then run `node scripts/run-node-release-tests.js --output target/b15-final-node.json`. The preceding sweep was stopped when the updated resend fixture changed its input fingerprint. Only the second complete, unmodified-source sweep defined the inventory. `/workspace/work/phone-ci-python/bin/python scripts/ci/generate-node-case-inventory.py --report target/b15-final-node.json --output docs/testing/release-2026.08-node-cases.json --replace` reported 616 files and 8,833 cases. The diff adds the two named B15 suites and updates the existing resend cases, seven net identities over B13. Log `/tmp/b15-node-final.log`.

- From an empty Jasper output, `source /workspace/.onboarding/activate.sh` followed by `/workspace/work/phone-heavy mvn -o -B -ntp -Pjspc -Dtest.forkCount=1 -Dmaven.test.failure.ignore=false io.leonard.maven.plugins:jspc-maven-plugin:5.0.0:compile@jspc io.leonard.maven.plugins:jspc-maven-plugin:5.0.0:compile@jspc-dispatched-fragments` built 1,002 JSPs and eight dispatcher fragments, both with zero compilation errors. Maven reported BUILD SUCCESS in 1 min 16 s. Log `/tmp/b15-jasper.log`.
- With the onboarding environment active, `/workspace/work/phone-heavy mvn -o -B -ntp -Dtest.forkCount=1 -Dmaven.compiler.useIncrementalCompilation=false -Dmaven.test.failure.ignore=false '-Dtest=*Fax*Test,BoundedResponseReaderUnitTest,EFormMissingContentJspIntegrationTest,PdfCoverPageCreatorUnitTest,PhoneFormControlsPolicyUnitTest,PhoneEntryGeneratedUnitTest' resources:resources compiler:compile resources:testResources compiler:testCompile jacoco:prepare-agent surefire:test` recompiled 5,551 production and 3,664 test sources for Java 25. Maven reported BUILD SUCCESS after 10 min 24 s. All 870 tests passed with zero skips, errors or failures. The 52 XML test suites contain 870 individual test cases. Log `/tmp/b15-all-java.log`, reports `target/surefire-reports/`.

## Java coverage evidence for release consolidation

The JaCoCo core analyzer used `target/jacoco.exec` from the 870-test sweep and the compiled classes under `target/classes`. The following counters include nested classes and represent entire source files. Command `/tmp/B15Coverage.java`, source list `/tmp/b15-coverage-sources`, output `/tmp/b15-coverage.log`. The integrated release gate will consolidate coverage and bindings across tasks.

```
EctConsultationFormFax2Action.java INSTRUCTION=879/1018 BRANCH=70/94 LINE=235/275 COMPLEXITY=54/84 METHOD=29/37 CLASS=1/1
Fax2Action.java INSTRUCTION=2471/3079 BRANCH=268/404 LINE=573/724 COMPLEXITY=125/262 METHOD=45/60 CLASS=2/2
FaxDestination.java INSTRUCTION=114/121 BRANCH=24/28 LINE=22/23 COMPLEXITY=14/18 METHOD=4/4 CLASS=1/1
FaxJobParams.java INSTRUCTION=117/141 BRANCH=0/0 LINE=30/38 COMPLEXITY=12/20 METHOD=12/20 CLASS=2/2
FaxManager.java INSTRUCTION=33/63 BRANCH=0/4 LINE=1/8 COMPLEXITY=1/4 METHOD=1/2 CLASS=1/2
FaxManagerImpl.java INSTRUCTION=1545/2376 BRANCH=183/294 LINE=373/556 COMPLEXITY=90/199 METHOD=26/50 CLASS=2/2
FaxNumberRefusedException.java INSTRUCTION=39/39 BRANCH=2/2 LINE=7/7 COMPLEXITY=3/3 METHOD=2/2 CLASS=1/1
FaxRecipient.java INSTRUCTION=134/142 BRANCH=9/10 LINE=35/39 COMPLEXITY=18/21 METHOD=14/16 CLASS=1/1
ManageFaxes2Action.java INSTRUCTION=527/663 BRANCH=54/80 LINE=128/164 COMPLEXITY=25/49 METHOD=8/9 CLASS=1/1
```

## Changed files

```
docs/testing/release-2026.08-ci-browser-fixtures.json
docs/testing/release-2026.08-node-cases.json
docs/testing/release-2026.08-verification.md
scripts/consultation-submit-and-fax-playwright-checks.js
scripts/eform-toolbar-browser-check.js
scripts/eform-toolbar-fax-recipient-playwright-checks.js
scripts/eform-toolbar-phone.test.js
scripts/fax-control-phone.test.js
scripts/fax-resend.test.js
src/main/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/EctConsultationFormFax2Action.java
src/main/java/io/github/carlos_emr/carlos/fax/action/Fax2Action.java
src/main/java/io/github/carlos_emr/carlos/fax/admin/ManageFaxes2Action.java
src/main/java/io/github/carlos_emr/carlos/fax/core/FaxRecipient.java
src/main/java/io/github/carlos_emr/carlos/fax/dto/FaxJobParams.java
src/main/java/io/github/carlos_emr/carlos/fax/provider/FaxDestination.java
src/main/java/io/github/carlos_emr/carlos/fax/provider/FaxNumberRefusedException.java
src/main/java/io/github/carlos_emr/carlos/managers/FaxManager.java
src/main/java/io/github/carlos_emr/carlos/managers/FaxManagerImpl.java
src/main/webapp/WEB-INF/jsp/admin/manageFaxes.jsp
src/main/webapp/WEB-INF/jsp/eform/eformFloatingToolbar/eform_floating_toolbar.jspf
src/main/webapp/WEB-INF/jsp/encounter/oscarConsultationRequest/ConsultationFormRequest.jsp
src/main/webapp/WEB-INF/jsp/encounter/oscarConsultationRequest/config/AddSpecialist.jsp
src/main/webapp/WEB-INF/jsp/fax/CoverPage.jsp
src/main/webapp/eform/eformFloatingToolbar/eform_floating_toolbar.js
src/main/webapp/js/faxRecipientAutocomplete.js
src/main/webapp/library/eforms/faxControl.js
src/main/webapp/share/javascript/carlosPhoneInput.js
src/test/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/EctConsultationFormFax2ActionUnitTest.java
src/test/java/io/github/carlos_emr/carlos/fax/FaxCoverPageJspIntegrationTest.java
src/test/java/io/github/carlos_emr/carlos/fax/action/Fax2ActionAuthorizationUnitTest.java
src/test/java/io/github/carlos_emr/carlos/fax/action/Fax2ActionDocumentClaimUnitTest.java
src/test/java/io/github/carlos_emr/carlos/fax/action/Fax2ActionQueueUnitTest.java
src/test/java/io/github/carlos_emr/carlos/fax/admin/ManageFaxes2ActionUnitTest.java
src/test/java/io/github/carlos_emr/carlos/fax/provider/FaxDestinationUnitTest.java
src/test/java/io/github/carlos_emr/carlos/managers/FaxManagerImplTransactionIntegrationTest.java
src/test/java/io/github/carlos_emr/carlos/managers/FaxManagerImplUnitTest.java
src/test/java/io/github/carlos_emr/carlos/phone/PhoneFormControlsPolicyUnitTest.java
```

## Remaining work

B16 owns transport and stored-destination handling. B14's independent placeholder wording in the consultation and cover forms and its own static policy test method intersect these files and can be merged separately. Independent spec and quality reviews and the integrated release gate are assigned to the coordinator. No B15 implementation or isolated verification issue remains open.

Committed as `f3eeef19539d67ff67df4190025194cfdf658ef0` on `local/phone-normalization-b15`. `git status --short --branch` showed a clean worktree after the commit. The commit has both required trailers. The report is local under `.superpowers/sdd/`.
