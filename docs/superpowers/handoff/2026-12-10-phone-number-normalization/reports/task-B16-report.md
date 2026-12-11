# B16 — Fax dialling, account matching and directory verification

Base `f3eeef19539`, isolated branch `local/phone-normalization-b16`. The inputs and outputs of the offline checks below are counts. No real fax was delivered.

## Implementation

- The fax sender hands a `PhoneNumber` to both real transports. Ten- and eleven-digit NANP queue forms are restored to the number object. The old three-argument provider entry point remains as a delegating compatibility adapter. SRFax stores international destinations compactly and adds the international access prefix on the wire, once. A domestic destination has ten dial digits at the object/middleware boundary and eleven at the SRFax boundary. A converted number's extension never enters either provider payload. For stored unreadable text, the shared digits accessor implements the original strip. Explicitly formatted non-stored international SRFax input retains the old provider bounds/signalling.
- The typed entry remains strict. The established seven-digit raw middleware input with a leading plus has a narrowly scoped exception when the typed fax reader cannot read it. An actual short international number object retains its own dial digits. A paired control also checks the corresponding SRFax rejection. The numeric SRFax account ID, credentials and authentication rules are outside this change.
- The fax account's own number is read on the form route and stored as ten North American dial digits. International, extension, annotated and incomplete input is refused. Existing enabled/disabled, compatible-provider, fallback and unavailable-explicit-choice behavior is covered.
- The eight account-selection sites are the initial consultation selection, both of that form's letterhead changes (clinic and provider/program), cover-page choice, Rx view, Rx servlet, fax manager/active-config DAO, and the consultation fax action. The JavaScript consumes the server-selected option. The provider, clinic, program and stored consultation letterheads are covered. The actual configured number is stamped on the job. Fax importer scoping and the specialist's fax-log matching use base number equality too; short malformed inbound account lines remain unable to scope another account's history.
- The provider directory reads the matched providers' fax property rows in one ordered JPQL stream, including all rows for a provider before counting it toward the limit. It omits providers with conflicting, cleared or digitless faxes. It compares equivalent rows using `sameNumberAs`, ignores extensions for matching, and returns the readable representative. The native pre-conversion insert and the converted-row test both exercise Hibernate and the actual DAO. The `PhoneNumber` handling row for this source is the only B16 raw-reader inventory change. Source blob `397838eb4d23726fc97d110b9453efcba9d96b7f`.
- Immediate PDF covers and consultation lists retain the displayed extension. The manager carries the chosen recipient through immediate cover generation for the primary and each distinct copy. The durable fax record and a later reload carry only the queue destination. The requesting form's existing warning remains active.

## Test-first and existing expectations

The initial JDK 25 direct JUnit run against the B15 production classes ran 282 tests. Of these, 258 passed and 24 failed. Equivalent senders were rejected or fell back, the manager's previously untested directory returned raw stored text, the log missed the eleven-digit destination, and the canonical extension entered the original provider checks. Command `bash /tmp/b16-direct.sh` with `FaxSenderAccountUnitTest FaxCoverPageJspIntegrationTest FaxDestinationUnitTest FaxConfigDaoIntegrationTest ProviderDaoIntegrationTest ConfigureFax2ActionUnitTest EctConsultationFormRequestUtilUnitTest` (use fully qualified class names). Log `/tmp/b16-red.log`. The initial directory and preferred-sender run also failed, with 7/8 failures at baseline (`/tmp/b16-short-red.log`). The full directory comparator uses the conversion's `takeOut` route including number-plus-notes; calling just the parser's first reading in the first exploratory version overcounted refusals.

The focused action/JPA/native/request suites passed 364/364, including the prescription servlet, the consultation fax action, account configuration, provider property rows and captured SRFax HTTP form parameters (`/tmp/b16-actions-final.log`). The final focused compact-format run passed 67/67 (`/tmp/b16-compact-final.log`). Real Tomcat 11/Jasper rendered the complete fax cover JSP and the production consultation/Rx account-control blocks with collections supplied by the fixture. Six variants checked configured selection, encoded clinic/provider/program data, and both scripts. Together with the actual PDF text assertion, 20/20 passed (`/tmp/b16-rendered-verified.log`). The isolated test server requires the program letterhead flag, as the real page does. The test accounts for the JavaScript encoder's escaping of literal keys. A loopback-only middleware exchange verified the XML wire destination excludes an extension and uses the typed destination; the existing response-abort/failure tests still passed, 29/29 (`/tmp/b16-middleware.log`). The unmodified historical provider tests continue through the delegating three-argument adapter.

Existing expectation/fixture changes are limited to the following.

- The Rx source-level regression now expects its actual pharmacy-number object accessor instead of the readable string getter. Its underlying assertion is the same selected-provider gate.
- One previously untested assertion in `FrmCustomedPDFServletUnitTest` expected the clinic's official fax in unformatted digits. The inherited contact getter already returned its readable form on B15. The updated assertion still verifies the official clinic fax, separately from the outbound line. The required dialled value is checked at the wire/queue boundaries.
- `FaxSenderTest` stubs the new four-argument transport call and the provider factory test double implements it; their original outcomes are unchanged. The manager's transaction fixture uses a reserved synthetic NANP account and now repeats its existing deduplication assertion for seven equivalent account spellings. Distinct extensions on one base still produce only one job.
- The raw JSP output baseline was regenerated through the owning policy test with `-Dcarlos.jspRawOutput.writeBaseline=true`. It recorded one fewer raw expression on the consultation page, and two fewer in the inherited demographic-field-length fragment. There were no increases. The latter source was not touched by B16 and the coordinator approved including its generator-observed correction. Logs `/tmp/b16-baseline-generate.log` and `/tmp/b16-raw-baseline-green.log`.

## BC directory counts

`FaxDialDigitsDirectoryUnitTest` reads both immutable BC migrations using the B0 baseline inputs, in the three documented contact tables. It follows quoted SQL rows across lines, looks up fax and country/address columns by their declared names, runs the actual conversion reader with the record's country, and compares actual queue and transport normalization to the pre-change length, country-code and digit-strip rules. It asserts exact counts, never the underlying values. All ordinary SRFax destinations have identical wire digits. Acceptance in this table means the old queue/transport checks passed. It does not establish delivery or provider-side account enablement.

| Input or outcome | Count | SRFax comparison | Middleware comparison |
|---|---:|---|---|
| Nonempty fax cells | 16,162 | 16,144 previously accepted | 16,145 previously accepted |
| Ordinary converted numbers | 16,132 | All identical | 236 no longer include an optional domestic country prefix; other accepted numbers identical |
| Converted numbers with an extension | 2 | Both now exclude extension digits | Both now meet the length limit |
| Numbers repaired using the record's country | 4 | Three wire destinations change, one now passes validation | Three former inputs no longer fit the legacy 7–11 digit limit |
| Numbers kept after moving accompanying text | 6 | One wire destination changes, one newly passes validation | One changes, two newly pass validation |
| Placeholders | 9 | No former accepted destination | No former accepted destination |
| Other inputs emptied | 9 | Two previously passed length checks | Six previously passed length checks |

These measured exceptions supplement the design's parity shorthand. A canonical domestic number cannot retain whether an original string happened to include a leading country digit. Converted notes/country-repaired inputs use their reviewed base. `/tmp/b16-dir-final.log` contains the count-only comparator output. The committed test asserts the same map and the absence of any other differences.

## eformbox offline checks

`/tmp/b16-presets.py` scanned HTML, HTM and JS on disk and inside sibling ZIPs, testing B0's direct assignments, jQuery, static option lists and recipient fields. It also collected indirect Location_Fx assignments and programmatically prepended options. The restricted temporary inputs are not committed or reproduced here. `/tmp/B16Presets.java` passed the actual typed reader's accepted results through both queue providers and SRFax wire normalization. Reproduction: run the extractor, then run `java -cp "/tmp/b16-classes:<project-test-classpath>" /tmp/B16Presets.java /tmp/b16-preset-core` and the corresponding `-indirect` and `-input` invocations. Counts are in `/tmp/b16-presets-counts.log` and `/tmp/b16-final-presets-{core,indirect,input}.log`.

- B0 direct corpus reproduced exactly: 923 occurrences, 264 distinct values, 458 occurrences in distinct file content. 909 occurrences give a complete number with identical SRFax output. Ten empty values and two copies of the truncated preset read empty. Both copies of the overlong preset are refused. The required typed send refuses all 14 without a whole number. In the middleware protocol 418 full-number occurrences lose the optional domestic prefix.
- All 20 occurrences of the ten indirect presets passed both protocols, without a prefix difference.
- Including 522 extra programmatically prepended select options, the expanded count was 1,465 occurrences, 354 distinct values. The 1,451 whole numbers preserved SRFax output; middleware removed the domestic prefix from 922. There was no other wire difference. Normal CI also tests the shapes using synthetic named fixtures and requires neither a sibling clone nor a network connection.

## Other verification

- Java 25 with the onboarding environment. The heavy-build wrapper selected the configured Maven settings and offline repository. Direct JUnit compilation uses the saved Maven test classpath for this worktree.
- Node 22.24.0 `--test scripts/consultation-referral-controls.test.js scripts/fax-control-phone.test.js scripts/fax-resend.test.js scripts/eform-toolbar-phone.test.js`: 25/25, zero skips (`/tmp/b16-node.log`). The 407-field CDS crosswalk verified (`/tmp/b16-crosswalk.log`), and `git diff --check` passed.
- Offline `-Pjspc` Maven Jasper executions `compile@jspc` and `compile@jspc-dispatched-fragments` completed with zero errors for 1,002 pages and eight dispatched fragments, BUILD SUCCESS in 2m48s (`/tmp/b16-jasper.log`).

## Follow-through from self-review

- Immediate eForm/document covers previously reconstructed their recipients from the job's compact queue value. A new real transaction regression failed for all seven sender styles before the correction, 3/10 passing (`/tmp/b16-cover-red-runtime.log`). The actual primary and each surviving copy now keep a transient request recipient. A duplicate with a different extension keeps the first selected recipient. The persisted and copied job omit that transient value and reconstruct presentation from their own destination. The test checks both prepared jobs and a real database reload. The focused manager/directory/provider suite passed 109/109 (`/tmp/b16-cover-green.log`). The generated PDF's extracted text also contained the displayed extension.
- The coordinator clarified the global unchanged-value rule for an existing protocol account. An authorized edit of unrelated settings preserves the exact existing ten ASCII digits when the posted value and the stored account binding are unchanged, even if a valid protocol-shaped legacy line fails the stricter interactive NANP grammar. The stored row is taken from the preloaded account list by ID after the admin-fax write check. Rebinding to a different account ID, provider, access ID or middleware endpoint/identity uses the strict typed reader. The exception never accepts a new nonconforming number. The endpoint regression failed on the unchanged row before implementation (105/106 passing, `/tmp/b16-config-red.log`). The final four paths (same row, other row, new row and rebound credentials) passed in the 107/107 configure suite (`/tmp/b16-config-green.log`).
- Explicitly enumerating tests inside the fax package or tagged fax found EFormMissingContentJspIntegrationTest and BoundedResponseReaderUnitTest beyond the broad class-name matcher. Those, the refreshed JSP output policy, JavaScript-encoding regression and Rx fax gate passed 43/43 (`/tmp/b16-other-fax-tests.log`).

- The rendered consultation copy-recipient table is checked through the production fax-form PDF constructor and extracted PDF text in addition to the immediate cover. Baseline output omitted the displayed extension (3/4 passed). With B16, all 4/4 including both pinned letter fingerprints passed. PDF extraction whitespace is normalized around a natural wrap inside the narrow number cell. Commands and logs: `bash /tmp/b16-consultation-copy.sh`, `/tmp/b16-consultation-copy-{red,green}.log`.

## Changed paths

```text
src/main/java/io/github/carlos_emr/carlos/PMmodule/dao/ProviderDaoImpl.java
src/main/java/io/github/carlos_emr/carlos/commn/dao/FaxConfigDaoImpl.java
src/main/java/io/github/carlos_emr/carlos/commn/model/FaxJob.java
src/main/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/ConsultationPDFCreator.java
src/main/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/EctConsultationFaxForm.java
src/main/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/EctConsultationFormFax2Action.java
src/main/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/EctConsultationFormRequestUtil.java
src/main/java/io/github/carlos_emr/carlos/fax/admin/ConfigureFax2Action.java
src/main/java/io/github/carlos_emr/carlos/fax/core/FaxImporter.java
src/main/java/io/github/carlos_emr/carlos/fax/core/FaxRecipient.java
src/main/java/io/github/carlos_emr/carlos/fax/core/FaxSender.java
src/main/java/io/github/carlos_emr/carlos/fax/provider/FaxDestination.java
src/main/java/io/github/carlos_emr/carlos/fax/provider/FaxProviderClient.java
src/main/java/io/github/carlos_emr/carlos/fax/provider/MiddlewareFaxProviderClient.java
src/main/java/io/github/carlos_emr/carlos/fax/provider/SRFaxProviderClient.java
src/main/java/io/github/carlos_emr/carlos/fax/util/PdfCoverPageCreator.java
src/main/java/io/github/carlos_emr/carlos/form/pdfservlet/FrmCustomedPDFServlet.java
src/main/java/io/github/carlos_emr/carlos/managers/FaxManagerImpl.java
src/main/webapp/WEB-INF/jsp/encounter/oscarConsultationRequest/ConsultationFormRequest.jsp
src/main/webapp/WEB-INF/jsp/fax/CoverPage.jsp
src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp
src/test/java/io/github/carlos_emr/carlos/PMmodule/dao/ProviderDaoIntegrationTest.java
src/test/java/io/github/carlos_emr/carlos/commn/dao/FaxConfigDaoIntegrationTest.java
src/test/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/ConsultationPDFCreatorRequestPathUnitTest.java
src/test/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/EctConsultationFormFax2ActionUnitTest.java
src/test/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/EctConsultationFormRequestUtilUnitTest.java
src/test/java/io/github/carlos_emr/carlos/fax/FaxCoverPageJspIntegrationTest.java
src/test/java/io/github/carlos_emr/carlos/fax/FaxSenderAccountJspIntegrationTest.java
src/test/java/io/github/carlos_emr/carlos/fax/FaxSenderAccountUnitTest.java
src/test/java/io/github/carlos_emr/carlos/fax/admin/ConfigureFax2ActionUnitTest.java
src/test/java/io/github/carlos_emr/carlos/fax/core/FaxImporterDedupUnitTest.java
src/test/java/io/github/carlos_emr/carlos/fax/core/FaxSenderTest.java
src/test/java/io/github/carlos_emr/carlos/fax/provider/FaxDestinationUnitTest.java
src/test/java/io/github/carlos_emr/carlos/fax/provider/FaxDialDigitsDirectoryUnitTest.java
src/test/java/io/github/carlos_emr/carlos/fax/provider/FaxProviderClientFactoryTest.java
src/test/java/io/github/carlos_emr/carlos/fax/provider/FaxResponseAbortIntegrationTest.java
src/test/java/io/github/carlos_emr/carlos/fax/provider/SRFaxProviderClientRequestConstructionUnitTest.java
src/test/java/io/github/carlos_emr/carlos/fax/util/PdfCoverPageCreatorUnitTest.java
src/test/java/io/github/carlos_emr/carlos/form/pdfservlet/FrmCustomedPDFServletUnitTest.java
src/test/java/io/github/carlos_emr/carlos/managers/FaxManagerImplTransactionIntegrationTest.java
src/test/java/io/github/carlos_emr/carlos/prescript/RxFaxPipelineRegressionUnitTest.java
src/test/resources/policy/jsp-raw-scriptlet-baseline.txt
src/test/resources/policy/phone-raw-readers.txt
```

The final authorized account-preservation change landed after the broad Maven production compile had started. Before Surefire, `/tmp/b16-recompile-account.sh` refreshed that one source with Java 25 (`--release 25 -parameters -g -proc:none`) against the same Maven classpath before exercising the endpoint. The log `/tmp/b16-account-compile.log` records the compiled method.

## Final Maven verification and coverage

The offline Java 25 Maven run passed **1,162 tests, zero failures, errors or skips**, in 17m07s. The four cases for the unchanged saved account appear separately in the Surefire XML. Log: `/tmp/b16-fax-java.log`. Command after sourcing `/workspace/.onboarding/activate.sh`:

```sh
/workspace/work/phone-heavy mvn -o -B -ntp -Dtest.forkCount=1 -Dmaven.compiler.useIncrementalCompilation=false -Dmaven.test.failure.ignore=false '-Dtest=*Fax*Test,FrmCustomedPDFServletUnitTest,ProviderDaoIntegrationTest,EctConsultationFormRequestUtilUnitTest,PdfCoverPageCreatorUnitTest,PhoneRawReaderPolicyUnitTest,PhoneFormControlsPolicyUnitTest' resources:resources compiler:compile resources:testResources compiler:testCompile jacoco:prepare-agent surefire:test
```

JaCoCo 0.8.16 counters (covered/total) for every modified production Java source, including nested classes. `bash /tmp/b16-coverage.sh` analyzes the final worktree’s Maven bytecode against `target/jacoco.exec` plus the separately instrumented four-test consultation PDF request-path suite at `/tmp/b16-consultation-pdf.exec`. Full paths are retained for the release coverage check. The JSPs are verified by rendered tests and Jasper compilation.

```text
src/main/java/io/github/carlos_emr/carlos/PMmodule/dao/ProviderDaoImpl.java INSTRUCTION=1170/1693 BRANCH=116/196 LINE=245/347 COMPLEXITY=95/167 METHOD=54/69 CLASS=1/2
src/main/java/io/github/carlos_emr/carlos/commn/dao/FaxConfigDaoImpl.java INSTRUCTION=30/30 BRANCH=0/0 LINE=8/8 COMPLEXITY=3/3 METHOD=3/3 CLASS=1/1
src/main/java/io/github/carlos_emr/carlos/commn/model/FaxJob.java INSTRUCTION=320/328 BRANCH=5/8 LINE=88/92 COMPLEXITY=45/49 METHOD=44/45 CLASS=3/3
src/main/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/ConsultationPDFCreator.java INSTRUCTION=2425/2863 BRANCH=122/214 LINE=418/504 COMPLEXITY=70/150 METHOD=40/43 CLASS=2/3
src/main/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/EctConsultationFaxForm.java INSTRUCTION=69/224 BRANCH=4/12 LINE=16/67 COMPLEXITY=7/38 METHOD=6/32 CLASS=1/1
src/main/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/EctConsultationFormFax2Action.java INSTRUCTION=858/997 BRANCH=63/86 LINE=230/270 COMPLEXITY=51/80 METHOD=29/37 CLASS=1/1
src/main/java/io/github/carlos_emr/carlos/encounter/oscarConsultationRequest/pageUtil/EctConsultationFormRequestUtil.java INSTRUCTION=706/1445 BRANCH=62/152 LINE=173/414 COMPLEXITY=31/199 METHOD=15/123 CLASS=1/1
src/main/java/io/github/carlos_emr/carlos/fax/admin/ConfigureFax2Action.java INSTRUCTION=1576/1794 BRANCH=215/294 LINE=344/390 COMPLEXITY=101/176 METHOD=28/29 CLASS=3/3
src/main/java/io/github/carlos_emr/carlos/fax/core/FaxImporter.java INSTRUCTION=1465/1948 BRANCH=131/190 LINE=377/514 COMPLEXITY=83/130 METHOD=33/35 CLASS=3/3
src/main/java/io/github/carlos_emr/carlos/fax/core/FaxRecipient.java INSTRUCTION=147/147 BRANCH=7/8 LINE=40/40 COMPLEXITY=20/21 METHOD=17/17 CLASS=1/1
src/main/java/io/github/carlos_emr/carlos/fax/core/FaxSender.java INSTRUCTION=284/328 BRANCH=25/26 LINE=73/85 COMPLEXITY=16/17 METHOD=4/4 CLASS=1/1
src/main/java/io/github/carlos_emr/carlos/fax/provider/FaxDestination.java INSTRUCTION=238/241 BRANCH=52/62 LINE=47/47 COMPLEXITY=30/40 METHOD=9/9 CLASS=1/1
src/main/java/io/github/carlos_emr/carlos/fax/provider/FaxProviderClient.java INSTRUCTION=32/41 BRANCH=2/2 LINE=7/9 COMPLEXITY=3/5 METHOD=2/4 CLASS=1/1
src/main/java/io/github/carlos_emr/carlos/fax/provider/MiddlewareFaxProviderClient.java INSTRUCTION=532/885 BRANCH=35/66 LINE=132/212 COMPLEXITY=26/48 METHOD=12/15 CLASS=1/2
src/main/java/io/github/carlos_emr/carlos/fax/provider/SRFaxProviderClient.java INSTRUCTION=1255/1474 BRANCH=136/186 LINE=262/307 COMPLEXITY=85/125 METHOD=29/32 CLASS=1/1
src/main/java/io/github/carlos_emr/carlos/fax/util/PdfCoverPageCreator.java INSTRUCTION=736/808 BRANCH=18/26 LINE=157/170 COMPLEXITY=16/24 METHOD=11/11 CLASS=1/1
src/main/java/io/github/carlos_emr/carlos/form/pdfservlet/FrmCustomedPDFServlet.java INSTRUCTION=3475/3871 BRANCH=361/494 LINE=740/812 COMPLEXITY=171/301 METHOD=50/54 CLASS=4/4
src/main/java/io/github/carlos_emr/carlos/managers/FaxManagerImpl.java INSTRUCTION=1545/2374 BRANCH=182/292 LINE=372/555 COMPLEXITY=90/198 METHOD=26/50 CLASS=2/2

```

Local task commit `5215982d5aca7cc3c835cffb8895d854189ec24c`. The tracked worktree is clean. No push or handoff edit was made.
