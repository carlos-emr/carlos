# B18 — Find a record by its phone digits

Base `2c8cd7b360d`. Implementation branch `local/phone-normalization-b18`.

## Behavior

The patient list and merge picker search home, work and cell, including unreadable text. The autocomplete DAO searches preserve the status and provider-domain predicates. An explicit phone-mode search reaches the phone DAO even when eight digits could also look like a date. REST count and page use the same native search predicate. The lab picker retains its prefix search, as do personal/professional contacts and third-party billing addresses. The specialist directory uses the referral lookup's actual phone-contains DAO method. The pharmacy and consultation filters apply their existing text and service filters alongside the digit comparison.

Home/work patient equality and both SecProvider lookup methods compare the complete base number. The controller confirmed that a base-only term may match a number with an extension, while a term carrying an extension requires that extension's exact digits. A longer unrelated number never becomes equal just because it begins with the requested base. The database and typed term share the parser's trailing-extension label grammar. HQL uses an explicit string return type for the database's vendor function. All search values are bound. Numeric queries have no wildcard-only fallback, and the underlying B8 converter is untouched.

The patient DAO's REST count diagnostic redacts each bound value. The provider property lookup omits search values from its log. New test assertions use counts, booleans or anonymous row positions. The demographic DAO regression fixtures use a reserved fictional phone independently of their per-test HIN suffix, so a random substring cannot accidentally satisfy the digit comparison.

## Verification

All Maven commands run offline with JDK 25 and the workspace Maven distribution and settings from `source /workspace/.onboarding/activate.sh`. All reports and build products use this worktree's target. The full cold baseline included `process-sources` Checkstyle. Later Maven invocations use the controller's `/workspace/work/phone-heavy` concurrency wrapper.

Initial RED command:

```sh
mvn -o -B -ntp -Dtest.forkCount=1 -Dmaven.test.failure.ignore=false -Dtest=PhoneSearchIntegrationTest test
```

Baseline H2 ran 12 cases with 10 assertion failures, 2 fixture errors and zero skips. Both fixture errors used the specialist entity attribute as a native column name. The native fixture was corrected to write the physical column and rerun. The API unit test also failed to compile on the base due to the missing search utility.

Browser RED: `node --test scripts/{pharmacy-list-filters,consultation-specialist-phone-filter}.test.js` ran 28 tests, 26 passed and 2 failed. They reproduced the trunk-prefixed pharmacy search and mixed-format specialist filtering. The same command passed all 28 after the JSP changes. The broader command passed all 54, with zero skipped:

```sh
node --test scripts/{pharmacy-list-filters,consultation-specialist-phone-filter,consultation-referral-controls,consultation-launch-referral,rx-fax-pharmacy-phone}.test.js
```

A read-only JDBC probe against MariaDB and H2 checked five base and extension SQL comparisons on each dialect. Both passed all five. The committed integration suite runs against the real application DAO beans on H2.

## Carry-forwards

B19 owns display of projected or native values still outside mapped getters. The inventory's `digits` handling describes B18 searches. Per the established B30 handoff ruling, final branch-wide measured coverage floors and release path bindings remain with B30. No workflow, conversion state, schema or external tracker was changed in this lane.

## Corrected RED and first implementation run

```sh
/workspace/work/phone-heavy mvn -o -B -ntp -Dtest.forkCount=1 -Dmaven.test.failure.ignore=false \
  '-Dtest.jvmArgs=-XX:ActiveProcessorCount=2 -Xmx1000m' -Dmaven.compiler.useIncrementalCompilation=false \
  '-Dtest=PhoneSearchIntegrationTest,SearchDemographicAutoComplete2ActionTest$SearchRoutingTests' \
  compiler:testCompile jacoco:prepare-agent surefire:test
```

The corrected RED H2 matrix failed all 12 invocations by assertion, with zero errors or skips. The nested action selector above did not select an additional test. An isolated JUnit Launcher check selected the actual `SearchTypeRouting#shouldUsePhoneSearch_whenExplicitPhoneTermHasEightDigits` method with the baseline production action bytecode. It executed one test, which failed with Mockito's `WantedButNotInvoked` for the requested phone DAO route.

The first 21-suite implementation run completed 303 tests, three failures, zero errors and zero skips. Two failures identified a merged-patient fixture that set an in-memory computed property. The final fixture creates the actual `DemographicMerged` relationship in both modes and tests ordinary and merged searches separately. The third failure was the raw-reader inventory detecting the newly explicit SecProvider implementation. Its concrete DAO entry is now in the scanned section and the interface remains on the by-hand list. On self-review the extension check was simplified to compare this row's complete digits against its own base plus the bound extension, keeping the leading-one alternative confined to the base comparison.

## Changed paths

- Search utility and shared extension grammar in `phone/PhoneSearch.java` and `phone/PhoneNumberParser.java`.
- Patient, specialist, contact and billing DAOs in `commn/dao/{DemographicDaoImpl,ProfessionalSpecialistDaoImpl,ContactDaoImpl,ProfessionalContactDaoImpl,Billing3rdPartyAddressDaoImpl}.java`. Security-provider lookup in `daos/security/SecProviderDaoImpl.java`.
- Autocomplete in `commn/web/SearchDemographicAutoComplete2Action.java`. The two live filters are in `rx/SelectPharmacy2.jsp` and `encounter/oscarConsultationRequest/ConsultationFormRequest.jsp`.
- `PhoneSearchUnitTest`, `PhoneSearchIntegrationTest`, `DemographicDaoIntegrationTest`, `SearchDemographicAutoComplete2ActionTest`, `scripts/pharmacy-list-filters.test.js` and `scripts/consultation-specialist-phone-filter.test.js`.
- B18 search entries in `src/test/resources/policy/phone-raw-readers.txt`.

## Canadian service numbers

The first complete regression run passed 305 Java tests, including 14 H2 DAO matrix invocations. The controller then confirmed that CARLOS's supported Canadian 310 service numbers also require local and leading-one spellings. Only a complete service base, seven digits starting 310 or its eight-digit leading-one spelling, qualifies for this additional equivalence. The search utility examines the base separately from any explicitly supplied extension. Prefix and substring comparisons retain their existing anchors so a longer NANP number with area code 310 can still match a genuine prefix. Exact phone lookups exclude that longer number and require an exact extension when one is supplied.

The pharmacy and specialist JSPs now both load `src/main/webapp/share/javascript/phone-search.js`. Their page tests execute the actual filter code with that module and check combined name/address/service criteria and phone and fax searches.

The specific service-number RED commands were `javac @target/b18-stage/service-red-javac.args && java @target/b18-stage/service-red.args` and `node --test scripts/{pharmacy-list-filters,consultation-specialist-phone-filter}.test.js`. The JUnit launcher found one test and recorded its assertion failure. Node reported 27 passed and 2 failed. After the fix the five browser suites above passed 55 tests, with zero failures, cancellations or skips. The live H2 checks exercise patient substring/equality and professional-contact prefix search with canonical, local and full-length area-code records in both conversion states.

## Final verification command

```sh
source /workspace/.onboarding/activate.sh
export MAVEN_OPTS="$MAVEN_OPTS -XX:ActiveProcessorCount=2 -Xmx1500m"
read -r b18_suites < target/b18-stage/regressions
/workspace/work/phone-heavy mvn -o -B -ntp -Dtest.forkCount=1 -Dmaven.test.failure.ignore=false \
  '-Dtest.jvmArgs=-XX:ActiveProcessorCount=2 -Xmx1200m' -Dmaven.compiler.useIncrementalCompilation=false \
  "-Dtest=$b18_suites" test
```

Suite selectors in `target/b18-stage/regressions`:
PhoneSearchUnitTest,PhoneSearchIntegrationTest,DemographicDaoIntegrationTest,DemographicDaoModernTest,DemographicDaoImplAfterCommitUnitTest,DemographicDaoImplFluReportUnitTest,DemographicClientSearchPageIntegrationTest,DemographicMergedDaoIntegrationTest,ServerTablePagingIntegrationTest,ProfessionalSpecialistDaoIntegrationTest,ContactDaoIntegrationTest,Billing3rdPartyAddressDaoIntegrationTest,SecProviderDaoIntegrationTest,SecProviderDaoCacheIntegrationTest,SearchDemographicAutoComplete2ActionTest,SearchDemographicPatientLockUnitTest,ViewSearchRefDocAjax2ActionUnitTest,PhoneRawReaderPolicyUnitTest,PhoneNumberParserUnitTest,StoredPhoneNumberConverterUnitTest,StoredPhoneExtensionConverterUnitTest

## Final results and evidence for B30

Commit `6492538358553b2f6417c041c5fc8d6877f4977f` — `fix: search phone numbers by their digits`. The worktree was clean after the commit. Final Maven/Surefire results: **308 tests in 21 suites, zero failures, errors or skipped tests**. The mixed physical-storage matrix executed 16 cases on H2. The browser suites passed all 55 with zero skips. Checkstyle reported a completed audit. The crosswalk check passed for 407 fields and the staged diff passed whitespace checks. The final Maven log contained zero occurrences of the tested phone fixture spellings. The runner's ordinary suite diagnostics are retained locally.

- Maven output: `/workspace/work/b18-service-green.log`.
- Browser output: `/workspace/work/b18-service-browser-green.log`.
- RED outputs: `/workspace/work/b18-red-corrected.log`, `/workspace/work/b18-action-red.log`, `/workspace/work/b18-service-unit-red.log`, `/workspace/work/b18-service-browser-red.log`.
- SQL dialect probe counts: `/workspace/work/b18-driver.log`. The full DAO and browser suites exercise H2 and Node respectively. The MariaDB check executes the SQL expressions against that dialect, independently of the DAO suite.
- Surefire reports: `/workspace/work/phone-b18/target/surefire-reports/TEST-*.xml`. The manifest `/workspace/work/phone-b18/target/b18-evidence/surefire.tsv` lists each of the 21 absolute XML paths and counts. The new suites are `TEST-io.github.carlos_emr.carlos.commn.dao.PhoneSearchIntegrationTest.xml` and `TEST-io.github.carlos_emr.carlos.phone.PhoneSearchUnitTest.xml`.
- Final run's JaCoCo data: `/workspace/work/phone-b18/target/jacoco.exec`. Changed-source XML: `/workspace/work/phone-b18/target/b18-evidence/jacoco.xml`, including the nine Java sources with their inner classes. The report generator checks class-ID matches. To regenerate, run `source /workspace/.onboarding/activate.sh`, `java @target/b18-stage/coverage.args`, and `python target/b18-stage/collect-evidence.py` from this worktree.
- Counts below are aggregate source-file totals for this task's targeted run. Combined branch floors and CI path bindings remain B30's responsibility. B14 owns the add/edit appointment JSPs' number classification.

| Source file | Covered lines / total | Covered branches / total |
| --- | ---: | ---: |
| `Billing3rdPartyAddressDaoImpl.java` | 35/49 | 23/30 |
| `ContactDaoImpl.java` | 88/103 | 23/40 |
| `DemographicDaoImpl.java` | 810/1586 | 455/1019 |
| `PhoneNumberParser.java` | 427/680 | 488/890 |
| `PhoneSearch.java` | 48/48 | 51/56 |
| `ProfessionalContactDaoImpl.java` | 85/114 | 23/52 |
| `ProfessionalSpecialistDaoImpl.java` | 59/102 | 30/54 |
| `SearchDemographicAutoComplete2Action.java` | 129/152 | 88/120 |
| `SecProviderDaoImpl.java` | 78/110 | 12/16 |
