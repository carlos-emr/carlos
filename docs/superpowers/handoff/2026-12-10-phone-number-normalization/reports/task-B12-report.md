# B12 interactive writers

In progress. Base d87b7a5c783, B11 implementation 58fe5032b4e. No area is marked complete until its checks pass.

## Patient forms

The add action binds the home prefill source and actual rendered clinic default to the registration token. The patient, submitted contact extras, preference intent, and physical-key originals are written in the registration claim's transaction. Other registration steps still run after the claim is spent. The edit action compares the locked patient and latest displayed extension rows after the stale-version check and before any write. Both actions use the localized error result with browser Back. History uses actual stored values, with readable canonical numbers and untouched legacy values. An old form with no preference controls preserves existing intent unless the chosen number is cleared or a star selects a number. B20's checkbox rendering should post phonePreferenceControls, alongside homePreferred, workPreferred and cellPreferred.

JDK 25 and offline Maven, activated with `source /workspace/.onboarding/activate.sh`. All commands below ran in the carlos checkout. Common Maven options: `-o -B -ntp -Dtest.forkCount=1 -Dmaven.compiler.useIncrementalCompilation=false -Dmaven.test.failure.ignore=false`.

- RED: `mvn <common options> -Dtest=DemographicAddRecord2ActionSubmissionUnitTest,DemographicUpdate2ActionStaleFormUnitTest compiler:testCompile surefire:test`. 36 tests, five failures, zero errors or skips. Both actions accepted a refused change, the lab/clinic submission binding was ignored, and the edit action wrote unchanged and omitted fields. Log /workspace/work/b12-patient-red.log.
- First integration run: 380 tests with four failures. An expected refusal used a parser-recognized empty placeholder rather than the intended ambiguous bare area code. An unrelated select fixture posted a seven-digit cell while removing its stored row. Corrected both fixtures to model the actual cases.
- GREEN: `mvn <common options> -Dtest=DemographicAddRecord2ActionSubmissionUnitTest,DemographicUpdate2ActionStaleFormUnitTest,DemographicAddRecord2ActionTest,DemographicUpdate2ActionTest,DemographicEditVersionUnitTest,MutatorActionGetRejectionContractUnitTest compiler:compile compiler:testCompile surefire:test`. 396 tests, zero failures, errors or skips. Includes transactional retry, physical extra row identifiers and complete patient history. Log /workspace/work/b12-patient-final.log.
- Fresh Jasper: moved the previous target/jspc and target/jspc-fragments into scratch and ran `mvn -o -B -ntp -Pjspc io.leonard.maven.plugins:jspc-maven-plugin:5.0.0:compile@jspc io.leonard.maven.plugins:jspc-maven-plugin:5.0.0:compile@jspc-dispatched-fragments`. 1,002 JSPs and eight dispatched fragments, zero errors. Log /workspace/work/b12-patient-jspc.log.
- The only CDS-pinned source touched was Demographic.java. Its CDS accessors are unchanged. Recorded that review in the review input and ran the generator and `/workspace/work/phone-ci-python/bin/python scripts/cds-spec-crosswalk.py --check`.
- Final selector added PhoneEntityMappingIntegrationTest and PhoneFormValidatorUnitTest to the GREEN command. 913 tests, zero failures, errors or skips. Log /workspace/work/b12-patient-release.log. Crosswalk verified all 407 fields and staged whitespace check passed. Commit fc01be12193, fix: check phone and fax values on the patient forms.

## Provider records

Commit cc7c003c200, fix: check phone and fax values on the provider forms. Both real Struts gates and the independently guarded JSPs use the request's checked provider form before any write. One provider transaction holds the physical write, pre-edit history and typo fixes. XML fixes share one original with full posted/actual strings and per-tag detail. Omitted XML and unrelated tags survive.

- RED: `mvn <common options> -Dtest=ProviderAddARecord2ActionTest,ProviderUpdate2ActionTest compiler:testCompile surefire:test`. Both actions returned success for a refused fax. Two failures, zero errors or skips. /workspace/work/b12-provider-red.log.
- GREEN: `mvn <common options> -Dtest=ProviderAddARecord2ActionTest,ProviderUpdate2ActionTest,ProviderRecordWriteGateUnitTest,AdminPrivilegeBoundaryAndMultisiteUnitTest,MutatorActionGetRejectionContractUnitTest,SxmlMiscPhoneUnitTest,SxmlMiscLogInjectionUnitTest compiler:compile compiler:testCompile surefire:test`. 342 tests, zero failures, errors or skips. /workspace/work/b12-provider-final.log.
- Same fresh Jasper command as patient forms, generating 1,002 JSPs and eight dispatched fragments, zero errors. /workspace/work/b12-provider-jspc.log. CDS crosswalk verified all 407 fields; staged whitespace check passed.

## Remaining areas

Provider properties, contacts and specialists, pharmacy, clinic/site/facility/program/institution, referral doctor/third-party addresses; machine no-op tests, final writer inventory and regression checks.
