# Task 36 report (D4, Manage Billing Form bill-type load and add rules)

Commit: 30776c0217 fix(billing): Manage Billing Form encodes bill-type requests and checks new form input (#7154 D4). Not pushed.

## Implemented
- ManageBillingFormAdd2Action: TYPE_ID, CONTROL_CHARACTER, ALLOWED_BILL_TYPES constants; order required fields, type id, descriptions (type 150, groups 30, no control chars), bill type, duplicate check. Each refusal uses the existing redirectWithError and returns NONE, before the service is touched.
- manageBillingform.jsp: msgLoadBillTypeFailed (fmt:message + carlos:forJavaScript); manageType builds the query with URLSearchParams, checks response.ok, shows the message as textContent on failure.
- Five bundles: key billing.manageBillingform.msgLoadBillTypeFailed after ...btnManage.msgRequiredField, non-ASCII as \uXXXX escapes (decoded text equals the brief).
- GET/HEAD: the action already called BillingRequestGuards.requirePost first (405 + Allow) but was NOT registered in MutatorActionGetRejectionContractUnitTest. I registered it in unconditionalMutators() (_admin.billing, w) and IN_SCOPE_EXPLICIT_CLASSES. No change to the action's GET behaviour. Added shouldRefuseGetBeforeAnySideEffect_whenMethodIsGet.
- Redirect encoding: redirectWithError uses URLEncoder UTF-8, so spaces are "+" and ":" is %3A; the brief's encoded strings (Error%3A+Service+Type+ID+must+be+1+to+3+letters+or+digits., Error%3A+Type+Description+must+be+at+most+150+characters, Error%3A+Invalid+bill+type.) match exactly. No difference to report; helper unchanged.

## Tests
New: ManageBillingFormAdd2ActionUnitTest (16 cases: 4 type id, 5 description, 3 bill type, 2 success, GET refusal, page contract) and scripts/manage-billing-form-bill-type-load.test.js (3 node cases; name for Task 50's node inventory).

RED (main changes stashed), Java:
`mvn ... -Dtest=ManageBillingFormAdd2ActionUnitTest` -> Tests run: 16, Failures: 13 (4 type-id, 5 description, 3 bill-type refusals and the page-contract test); the success and GET cases passed, as expected.
RED, node (webapp stashed): `not ok 1 shouldEncodeTheWholeServiceTypeName_...`, `not ok 2 shouldShowTheFailureMessageAsText_...`, `ok 3`; pass 1 fail 2.

GREEN, Java (single command with the Keep tests plus ManageBillingFormBillTypeSave2ActionUnitTest, exit 0): ManageBillingFormAdd2ActionUnitTest 16/0 fail; MutatorActionGetRejectionContractUnitTest 301/0; JspOutputEncodingPolicyUnitTest 6/0; UntestedBillingActionPrivilegeUnitTest 38/0; Consolidated3043FieldShimRegressionUnitTest 5/0. All Keep tests named in Step 4 exist under those names. (ERROR log lines in the output come from the existing BillTypeSave test's deliberate failure cases.)
GREEN, node: pass 3 fail 0.
Lints: check-encoder-null-safety.sh PASS (0 violating files); check-i18n-properties.sh "All locale files are in sync and encoding is clean."; check-bdd-test-naming.sh passed (619 files).

## Not done
Manual browser check deferred to the browser-check tasks, as instructed. Task 50 must add scripts/manage-billing-form-bill-type-load.test.js to the node inventory. Coverage floors are Task 51's.

## Self-review
No PHI in messages (none echoes the type id). No new catch. Old diffs limited to the listed files plus the contract test and node test. No concerns.
