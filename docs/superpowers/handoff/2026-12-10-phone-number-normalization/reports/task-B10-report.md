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
