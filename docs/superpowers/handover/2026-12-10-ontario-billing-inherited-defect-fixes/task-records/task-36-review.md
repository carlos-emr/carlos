# Task 36 review (D4, Manage Billing Form bill-type load and add rules)

### Spec Compliance
- ✅ Spec compliant. Every item in the brief has its hunk:
  - Constants and messages: ManageBillingFormAdd2Action.java:55-72 (the diff's new-file hunk).
  - Refusal order: required fields, type id, descriptions, bill type, duplicate (execute, around :139-163). Each refusal uses redirectWithError and returns NONE before the service is touched.
  - JSP fmt:message var and JS var (manageBillingform.jsp:44-46) and the new manageType body (:95-113). It builds the query with URLSearchParams, checks `response.ok`, shows the message as `textContent`, and keeps `showManageType(true)`.
  - Five bundles carry the key after `btnManage.msgRequiredField`, with non-ASCII as \uXXXX escapes (the global rule overrides the brief's literal text; the decoded text matches the brief).
  - New unit test class, with the six brief tests plus the extras.
- Keep items hold: the add form still posts to DbManageBillingformAdd (manageBillingform_add.jspf:35), and the duplicate-id message is unchanged. Existing forms are not re-validated, because the new checks run only in the add action.
- Extras are in the authorized context: the contract-test registration (MutatorActionGetRejectionContractUnitTest.java, both lists) and the node test.
- Commit trailers match the controller ruling (three-line block, no -s).
- Checks I ran:
  - The client already caps typeid at maxlength=3 (manageBillingform_add.jspf:48-49), so the 1-3 rule agrees with the page.
  - The bill type options (jspf:80-92) equal ALLOWED_BILL_TYPES.
  - Description limits match the schema (servicetype_name varchar(150), service_group_name varchar(30), baseline_schema.sql:2239-2242).
  - The error message is HTML-encoded on output (jspf:105).
- ⚠️ Cannot verify from the diff: the test runs (the report's evidence is summarised, with counts, and I did not re-run). The browser check is deferred by agreement.

### Strengths
- Refusals are visible (redirect with a message) and happen before any service call, which each test asserts with `verifyNoInteractions`.
- No refusal message echoes the type id, so no PHI-correlating identifier is exposed.
- The existing duplicate message echoes the type id, which is now limited to 1-3 alphanumerics.
- The failure path shows a translated message as text (not innerHTML), so the server's error page is never injected.
- The node test runs the production `manageType` source with a synthetic DOM and transport. It covers `&`, `#`, `+` and `%`, a non-OK response, and the OK path.
- The GET test is registered in the contract test. The boundary values 150/30 and 151/31 are tested.

### Issues
#### Critical (Must Fix)
None.
#### Important (Should Fix)
None.
#### Minor (Nice to Have)
1. ManageBillingFormAdd2Action.java (`fits`, around :205): `\p{Cntrl}` covers only ASCII control characters. U+2028, U+2029 and U+0085 (line separators) pass, although the message says "without line breaks". Use `[\p{Cntrl}\u0085  ]`, or `Character.isISOControl` plus those characters.
2. ManageBillingFormAdd2Action.java (description branch): one message covers four fields, so the user is not told which field is wrong. It is accepted by the brief, but naming the field would be friendlier.
3. manageBillingform.jsp:108-110: the `.catch` drops the HTTP status or network error with no console trace, which makes support diagnosis harder. The user does see the message, so this is not a silent failure.
4. ManageBillingFormAdd2ActionUnitTest page-contract test: `shouldEncodeBillTypeRequestAndReportFailure_forPageContract` is a string grep on the JSP. It is mandated by the brief, and the node test covers the real behaviour.
5. The node test locates the function by `indexOf('function manageType(')` and `'function postToPopup('`. Reordering the page's functions breaks it with only an assertion message. Acceptable, but fragile.
6. Description tests cover only `\t` as a control character. Adding a newline case (`\n`) would pin the "line breaks" wording.

### Assessment
**Task quality:** Approved
**Reasoning:** The change matches the brief, refusals are visible and happen before any side effect, and the encoding, i18n and registration rules are met. Only minor polish items remain.
