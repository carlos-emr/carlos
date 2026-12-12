# B10 implementation report

Base `db6325d2a82`, on `claude/phone-normalization-2026.08`.

## Implementation

- The three key/value entity mappings use JPA field access for the key/name and value. Each constructor and either setter order delegates to the entity's private assignment method. A new classification has no previous contact value. Changing an established key reclassifies the field it holds at that moment. No transient copy or lifecycle normalization is involved. Only registered number keys display through PhoneColumn and expose a number through the non-bean `valueAsNumber()` method. Extension keys, settings, free text and clinic-specific keys keep their separate meanings.
- PhoneFields supplies the registered kind to the shared key/value methods on PhoneColumn. Property retains its name trimming and historical blank-to-SQL-NULL writer behavior, including a placeholder used to clear a number. Its explicit nonblank, non-contact values are now kept as given under the B10 brief. UserProperty and DemographicExt keep their existing ability to write an explicit empty string. Unchanged native empty and whitespace-only number rows preserve their original bytes.
- Clinic shows and assigns each phone and fax list entry at the same position. Empty entries, leading and trailing separators, legacy whitespace and NULL survive according to what was posted.
- SxmlMisc splices the first literal tag pair and escapes new text. The current-comments overload on the provider edit JSP preserves unknown and omitted XML, duplicate tags, existing encoded content and layout. A cleared number keeps its tag pair. An explicitly cleared ordinary field retains the previous omission behavior. The original creation API remains available to the other JSPs.
- The mapping policy checks all four registry storage types, including the shared property mappings and each provider comments mapping. The mapping allowance is empty and the guard rejects additions.

## Compatibility and follow-up

- Both public demographic contact endpoints return an empty string when home and work are SQL NULL and no cell row exists. They also return an empty string for a cell row whose value is the empty string. The test calls both service methods with a real demographic contact, converter and demographic models, with manager lookups supplying the rows. The full endpoint at DemographicService lines 423–425 and basic endpoint at lines 590–592 look up the chart ID rather than the related demographic's ID when falling back to `demo_cell`. The test exercises absence and emptiness independently of which ID is used. B20/B21 should verify the correct patient's preferred number when chart and related patient differ.
- B12 must compare the three contact keys (`demo_cell`, `hPhoneExt`, `wPhoneExt`) against persisted extensions under the chart lock. DemographicUpdate2Action lines 218–228 construct a replacement row even for omitted or empty contact inputs. Lines 292–302 reuse an ID when present and call `saveEntity` for every constructed row. This can insert a new empty/NULL extra or rewrite an unchanged legacy value. Skip missing or unchanged fields and absent-row-plus-empty cases, apply genuine changes against the existing row, and archive the complete original/stored fields as required. The current archive constructor copies `getValue()`. B10 introduces no row creation path. B12 also owns validation before writes on the provider page.
- The existing handoff defers coverage floors and release path bindings to B30. The implementation did not change a CDS review-pinned path.

## Verification commands

Commands ran from the CARLOS checkout with `source /workspace/.onboarding/activate.sh` (JDK 25 and the workspace Maven cache).

RED before implementing the interfaces:

```sh
mvn -o -B -ntp test -Dtest='DemographicExtPhoneUnitTest,PropertyPhoneUnitTest,ClinicDelimitedPhoneUnitTest,SxmlMiscPhoneUnitTest,DemographicServiceUnitTest,PhoneEntityMappingIntegrationTest#shouldWriteNothing_whenAKeyValueRowIsLoadedAndCommitted'
```

Maven test compilation failed because `valueAsNumber()`, the splice API and the existing-comments overload did not exist. No tests ran. The diagnostic log is `/workspace/work/b10-red.log`.

Initial focused green command:

```sh
mvn -o -B -ntp -Dmaven.test.failure.ignore=false -Dtest.forkCount=1 test -Dtest='DemographicExtPhoneUnitTest,PropertyPhoneUnitTest,ClinicDelimitedPhoneUnitTest,SxmlMiscPhoneUnitTest,PhoneMappingPolicyUnitTest,DemographicServiceUnitTest,PhoneEntityMappingIntegrationTest'
```

533 run, 0 failures, 0 errors, 0 skipped. The subsequent expanded run covers the Property writer refinement.

```sh
/workspace/work/phone-ci-python/bin/python scripts/cds-spec-crosswalk.py --check
git diff --check
```

The crosswalk passed with 407 fields, 45 choices, 130 arms and 150 compositors. No regeneration was needed.

Final B10 and regression run:

```sh
mvn -o -B -ntp -Dmaven.test.failure.ignore=false -Dtest.forkCount=1 -Dtest='DemographicExtPhoneUnitTest,PropertyPhoneUnitTest,ClinicDelimitedPhoneUnitTest,SxmlMiscPhoneUnitTest,PhoneMappingPolicyUnitTest,PhoneEntityMappingIntegrationTest,PhoneEntityBeanShapeUnitTest,PhoneFieldsContractUnitTest,PhoneColumnUnitTest,PhoneRawReaderPolicyUnitTest,SxmlMiscLogInjectionUnitTest,AntenatalPlannerCheckedFieldsIntegrationTest,AntenatalPlannerCheckedFieldsUnitTest,BillingCorrectionReviewPreparationServiceUnitTest,DemographicExtDaoIntegrationTest,DemographicExtService2ActionUnitTest,PropertyDaoIntegrationTest,UserPropertyDAOIntegrationTest,UserPropertyScheduleNavigationModeUnitTest,ClinicDaoIntegrationTest,AppointmentCardContactUnitTest,DemographicServiceUnitTest,DemographicServiceEndpointTest,DemographicUpdate2ActionTest,DemographicUpdate2ActionStaleFormUnitTest,DemographicEditVersionUnitTest' test
```

797 tests ran, 0 failures, 0 errors, 0 skipped. The 479 Hibernate tests include all six new class/state combinations, each over legacy text, native whitespace and the empty string. The REST suite calls both public contact paths. The four new focused unit suites passed 4 DemographicExt, 9 Property/UserProperty, 2 clinic list and 6 SxmlMisc cases. Full output is in `/workspace/work/b10-regressions.log`.

## Separate B5 CI inventory correction

At the controller's request, commit `c35df752206` adds the qualified CdsPhoneUnitTest name to the maintained coordinated test list. This is an independently staged one-line inventory change. The controller reproduced the failing discovery check before the change.

```sh
(cd scripts/ci && /workspace/work/phone-ci-python/bin/python -m unittest -v test_run_cds_native_tier.CoordinatedInventoryTest)
mvn -o -B -ntp -Dmaven.test.failure.ignore=false -Dtest.forkCount=1 -Dtest.reportsDirectory=/workspace/work/b10-cds-phone-tests -Dtest=CdsPhoneUnitTest surefire:test
```

All 5 inventory cases and all 12 adapter tests passed, with zero skips. No workflow changed.

B10's isolated code-review base after the controller's separate inventory ledger commit is `40677627129`. A pre-existing cell row whose stored value is SQL NULL would supply null to the REST fallback directly. B12 should avoid creating such a row for a missing input.

## Files and self-review

Reviewed the functional diffs for DemographicExt, Property, UserProperty, Clinic, PhoneColumn, PhoneFields, SxmlMisc and providerupdate.jsp. Tests are the four new focused suites plus the additions to PhoneEntityMappingIntegrationTest, PhoneMappingPolicyUnitTest and DemographicServiceUnitTest. The empty mapping allowance file has updated field/key/tag format documentation. Review covered Hibernate access, reclassification, clearing conventions, escaping and first-pair handling, unchanged data, and the existing REST endpoint fallback.

## Fresh JSP build and final commit

```sh
test ! -e target/jspc && test ! -e target/jspc-fragments && mvn -B -ntp package -Pjspc -DskipTests=true
```

BUILD SUCCESS in 5:24. Tomcat's Jasper generated 1,001 JSPs and all 8 dispatched fragments with 0 errors. Confirmed the generated providerupdate_jsp.class in the fresh directory. The regular packaging Javadoc phase emitted 47 warnings. The package-only test-skip setting follows the plan's separate JSP validation command. The full B10 selector ran separately with assertions enabled and zero skips. The full project-wide unit/integration collection was not run.

The cold compiler artifact required network resolution. A separate Maven dependency:get prefetch could not resolve the Central hostname, including on an approved retry. The normal Maven resolver through the configured proxy succeeded with a temporary POM containing the exact Tomcat Jasper dependency:

```sh
mvn -f /workspace/work/b10-jasper-pom.xml -U -B -ntp org.apache.maven.plugins:maven-dependency-plugin:3.11.0:resolve
```

Final crosswalk verification and `git diff --cached --check` both passed. B10 commit `5a3eaee2439535112c7ca0ab9a7179497dee34cf` contains 16 production, test and policy files. The tracked working tree was clean after commit.

## Fix round 1

The review started from `5a3eaee2439`. A direct `setValue(null)` on an existing non-NULL demographic cell or separate extension now clears it to the empty string. An unchanged native SQL NULL remains NULL when loaded and passed back. Non-contact values and the general PhoneColumn setter protocol retain their own handling. An unnamed Property now holds what the caller supplied, including whitespace, until the first name classifies it and applies that writer's blank-to-NULL convention.

The Struts POST action previously assigned the nullable request parameter directly to the row and merged it, or inserted an extra when no row existed. It now skips the write and audit for an omitted or equivalent contact value. No row plus a value that reads as empty returns an empty id in the existing JSON shape. An existing row returns its id, including for a no-op. An explicit empty posted over a populated contact clears it. The existing consent JavaScript supplies an actual value and checks for a positive id on a save. Write audit records retain the actor and row association. Recognized phone writes record the registered field name, other keys and values use a fixed field description, and exact `yes` and `no` under the established informedConsent key retain their consent audit data.

RED on the pre-fix implementation; production classes had already been built at the reviewed B10 commit:

```sh
mvn -o -B -ntp -Dmaven.test.failure.ignore=false -Dtest.forkCount=1 '-Dtest=DemographicExtPhoneUnitTest#shouldClearToEmpty_whenANullReplacesAnExistingContactValue,PropertyPhoneUnitTest#shouldKeepEachPropertyWritersClearingConvention_forNewAndPopulatedValues,PhoneEntityMappingIntegrationTest#shouldPreserveNativeNullAndClearToEmpty_forExistingContactExtras,DemographicExtService2ActionUnitTest#shouldKeepExistingContactExtra_whenItsValueIsOmitted+shouldLeaveAbsentContactExtraAbsent_whenNothingIsEntered+shouldClearAnExistingContactExtra_whenAnEmptyValueIsSupplied' compiler:testCompile surefire:test
```

8 run, 5 failures, 3 errors, 0 skipped. The missing optional value cleared a populated contact, the AJAX path attempted to persist missing empty extras and failed on their absent id in the mock DAO, and the explicit clear logged a raw value. Unclassified Property whitespace was lost; native SQL reads found NULL after a clear in both storage states. The log is `/workspace/work/b10-fix1-red.log`.

The GREEN run uses the same complete 26-class B10 regression command recorded above. Its revised integration coverage checks each of the three demographic contact keys in both passive and active storage states. It reads native bytes after a clear and after posting back a native NULL, counts Hibernate updates, and verifies the stored value for a newly classified Property. The action tests exercise omitted and equivalent contact inputs, empty and missing rows, clear, real response shape, and the audit detail for phone, free text and consent writes.

GREEN result at fix commit `43c33cb615a5204740da10d92299086e6f3a6d57`: **814 tests run, 0 failures, 0 errors, 0 skipped** (4:09). The 483 Hibernate mapping cases and 18 endpoint-action cases passed. The final code was checked against the stored/null and audit contracts, `/workspace/work/phone-ci-python/bin/python scripts/cds-spec-crosswalk.py --check` passed, and `git diff --cached --check` passed before commit. Log: `/workspace/work/b10-fix1-green.log`. The fix commit contains only the three amended production classes and four test classes. The controller's intervening documentation-only checkpoint is `339897be6d6`. Working tree clean after commit. The prior fresh JSP verification stands; the fix changed Java internals and tests without changing any JSP or JSP-facing method signature.

## Fix round 2

Starting code was `43c33cb615a`. The demographic extra DAO resolves the requested key against the database column, whose comparison can match a different spelling. The AJAX action now classifies an existing row by its persisted key and a new row by its requested key. The registry lookup and audit allowlist use that same spelling. The regression tests supply the mixed-case DAO result to the normal POST action. They check the original id, preserved contact value, zero writes and zero audit events for omission, and the audit detail for actual phone writes and both directions of a consent-key spelling difference.

```sh
source /workspace/.onboarding/activate.sh
mvn -o -B -ntp -Dmaven.compiler.useIncrementalCompilation=false -Dmaven.test.failure.ignore=false -Dtest.forkCount=1 -Dtest=DemographicExtService2ActionUnitTest compiler:testCompile surefire:test
mvn -o -B -ntp -Dmaven.compiler.useIncrementalCompilation=false -Dmaven.test.failure.ignore=false -Dtest.forkCount=1 -Dtest='DemographicExtService2ActionUnitTest,DemographicExtDaoIntegrationTest,DemographicExtPhoneUnitTest' test
/workspace/work/phone-ci-python/bin/python scripts/cds-spec-crosswalk.py --check
git diff --check
```

RED: 22 tests, 1 assertion failure, 3 Mockito verification errors, 0 skipped before the code change. The uppercase cell request cleared the populated contact on omission. For writes, the action used the request spelling when deciding what to audit. Log: `/workspace/work/b10-fix2-red.log`.

The crosswalk check passed (407 fields, 45 choices, 130 arms, 150 compositors). Self-review confirmed that authorization still precedes lookup, the DAO still receives the posted key, exact key matching is retained for new rows, and every existing-row decision uses the spelling from the matched entity.

GREEN: **41 passed, 0 failed, 0 errors, 0 skipped**, including 22 AJAX action tests, 14 DAO integration tests and 5 entity tests. Log: `/workspace/work/b10-fix2-green.log`.
Commit `b984ad73756db4ebdc105b0a99d653028a966e27`, after controller documentation checkpoint `bd4f6d32623`, contains exactly the action and its unit test. The staged diff check passed; the worktree was clean after commit.
