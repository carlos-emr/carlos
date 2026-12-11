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

## Provider preferences

Commit 3cb4c2d6235, fix: check phone and fax values on the provider preference forms. The Rx phone/fax forms, Save All, individual card editor and general preferences now check posted raw controls before unrelated writes. Card legacy keys remain read-only. A per-provider per-line setting suppresses fallback after an explicit clear and is removed on a later nonempty edit. Printed cards still use the clinic line when no override applies. The contact row of lowest id is used in the preference map and individual reads. The generic general preferences writer checks the physical contact property even when its lookup used an alternate spelling. Phone originals use actual values and physical keys in the writer's transaction.

- RED: `mvn <common options> -Dtest=ProviderPropertyActionFullFormUnitTest,ProviderProperty2ActionAppointmentCardUnitTest,UserPreference2ActionPasswordPolicyUnitTest,ProEditFaxNum2ActionUnitTest,ProEditPhoneNum2ActionUnitTest compiler:testCompile surefire:test`. Refusals, fallback omission, empty fax and extension syntax failed before implementation. Log /workspace/work/b12-properties-red.log.
- GREEN: `mvn <common options> -Dtest=ProviderPropertyAction*Test,ProviderProperty2Action*Test,UserPreference2Action*Test,ProEditFaxNum2ActionUnitTest,ProEditPhoneNum2ActionUnitTest,UserPropertyDAOIntegrationTest,AppointmentCardContactUnitTest,MutatorActionGetRejectionContractUnitTest compiler:compile compiler:testCompile surefire:test`. 478 tests, zero failures, errors or skips. /workspace/work/b12-properties-final.log.
- The first Jasper pass rejected local variable type inference in a scriptlet. Replaced the declarations with explicit types and ran both JSP compilations from fresh output: 1,002 JSPs and eight fragments, zero errors, /workspace/work/b12-properties-jspc-final.log. Crosswalk verified 407 fields, staged whitespace check passed.
- The controller's authenticated browser verified the submitted provider record fields on browser Back. The patient forms need a direct correction: Chromium refetched the original patient form with its fields reset when using Back. The refusal made no database writes. A patient refusal redisplay fix is in progress.

### Preference imports

Controller lifecycle verification found two unused imports omitted by direct Maven compiler goals. Commit 3d74723d848 removed both. `mvn -o -B -ntp -Dmaven.compiler.useIncrementalCompilation=false process-sources` passed including Checkstyle (/workspace/work/b12-properties-lifecycle.log). Subsequent areas include the Maven lifecycle in final validation. Provider-preference initial RED ran 45 tests, seven failures, zero errors or skips.

### Patient refusal redisplay, 35ee98ac159

The controller verified both patient forms lost independently typed fields on Chromium Back despite refusing the write safely. The patient writers now chain to the authorized add/edit renderer. The request-scoped JSP restores editable posted controls and displays escaped localized messages beside invalid fields. The original add claim/binding and edit version survive correction. Readonly, disabled, credential, file, identity, CSRF and security context controls retain the authorized renderer's values. No browser storage or PHI in the URL is used.

- RED: controller's genuine Chromium/MariaDB authenticated add and edit reproductions at cc7c003c200; targeted writer route test failed before the fix (/workspace/work/b12-patient-postback-red.log).
- GREEN: `mvn <common options> -Dtest=DemographicPhonePostbackUnitTest,DemographicAddRecord2ActionSubmissionUnitTest,DemographicUpdate2ActionStaleFormUnitTest,DemographicEdit2ActionTest,DemographicAdd2ActionTest,MutatorActionGetRejectionContractUnitTest test` ran 384 with zero failures, errors or skips; included lifecycle Checkstyle (/workspace/work/b12-postback-final.log).
- Additional explicit readonly/credential/file/hidden identity and CSRF regression: `/workspace/work/phone-heavy mvn <common options> -Dtest=DemographicPhonePostbackUnitTest compiler:testCompile surefire:test` failed 1/3 at readonly before the guard; same wrapped command with `compiler:compile compiler:testCompile surefire:test` passed 3/3 after the guard (/workspace/work/b12-postback-readonly-{red,green}.log). The wrapper supplies the onboarding Maven settings/cache, or they can be given explicitly.
- Fresh Jasper compiled 1,003 JSPs plus eight dispatched fragments (/workspace/work/b12-postback-jspc.log). Crosswalk check passed 407 fields and staged whitespace check passed. Controller real-browser retry verification pending.

## Remaining areas

Contacts and specialists, pharmacy, clinic/site/facility/program/institution, referral doctor/third-party addresses; machine no-op tests, final writer inventory and regression checks.
