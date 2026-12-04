# AUTH-HIGH-09/10/11 Authorization and GET-CSRF Remediation Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Close three HIGH audit findings: document deletion and cross-patient metadata read behind `_edoc r` (AUTH-HIGH-09), read-privilege escalation on four admin/billing writes (AUTH-HIGH-10), and seven writes that run on GET plus a cross-provider lab-forwarding IDOR (AUTH-HIGH-11).

**Architecture:** Every fix lands in the action that owns the write: the action refuses GET/HEAD and checks the right privilege itself, before any DAO is touched. `HttpMethodGuardFilter` gets a matching entry as the backstop, and `MutatorActionGetRejectionContractUnitTest` is extended so the build fails if a guard is later removed. No new routes, no schema changes, no new privilege objects.

**Tech Stack:** Java 25, Struts 7.1.1 `*2Action`, JSP, JUnit 5 + Mockito (`MockedStatic`) + AssertJ, Spring `MockHttpServletRequest`.

**Spec:** The three audit findings, summarised with the verified state of the code in [Appendix A](#appendix-a-findings-as-verified-against-the-code). There is no separate spec file.

## Global Constraints

- A refused GET/HEAD returns `NONE` after `response.sendError(405)` with `Allow: POST`, or throws `SecurityException`. Nothing else. No DAO, manager or `LogAction` call may happen first.
- Compare the verb with `"POST".equals(request.getMethod())` (exact case). Do not use `equalsIgnoreCase`: it needs an `IMPROPER_UNICODE` suppression, and the contract test's discovery scan recognises the exact form.
- Privilege failures throw `SecurityException("missing required sec object (<object>)")` in paren form.
- An action that writes straight to the response ends with `return NONE`, never `null`.
- Tests: `@Tag("unit")`, names `should<Action>_<context>` with exactly one underscore, test only methods that exist. Mirror the `MockedStatic` harness in `src/test/java/io/github/carlos_emr/carlos/providers/pageUtil/ProEditPhoneNum2ActionUnitTest.java` unless a task names another file.
- No PHI and no request values in log lines or exception messages.
- Do not touch `.github/` or `database/`. No new `@SuppressFBWarnings`.
- JSP edits use `<carlos:encode>` / `SafeEncode`, never `<e:...>` or `Encode.*`.
- Commits: Conventional Commits (`fix(security): ...`), one per task.
- Run a test class with `mvn test -Dtest=<ClassName>`.

## Review Focus

Inputs the findings imply but do not spell out. Each has a test in the task named.

1. **Delete from the popup with no document number** (`source=popup`, empty `delDocumentNo`): nothing is deleted and the popup still closes; it must not redirect the popup to the document report. Task 1.
2. **Forwarding rules for a `providerNo` that is nearly the caller's own** (trailing space, missing, `0`): treated as another provider and refused without admin write. Fail closed. Task 5.
3. **Teleplan password change where no `BILLING_SUPERUSER` is configured**: refused for every login, including one with `_billing w`. Task 4.
4. **Billing Settings posted with a `dboperation` other than `Save`** (`save`, `Delete`, a localised label): still treated as a save attempt and needs `_admin w`. Task 3.
5. **Rx interaction warning level posted with no `value`, or a value outside `0`-`4`**: answered 400 and the stored preference is left alone. Today a missing value stores null. Task 6.

## File Structure

| File | Change |
|------|--------|
| `src/main/java/.../documentManager/actions/DocumentDelete2Action.java` | per-document write check, `source=popup` result |
| `src/main/webapp/WEB-INF/classes/struts-document.xml` | `ViewMultiPageDocDisplay` class, `closePopup` result |
| `src/main/webapp/WEB-INF/jsp/documentManager/MultiPageDocDisplay.jsp` | remove delete scriptlet, repoint `checkDelete` |
| `src/main/java/.../admin/web/ProviderAddARecord2Action.java`, `ProviderUpdate2Action.java`, `BillingSettings2Action.java` | `r` to `w` |
| `src/main/webapp/WEB-INF/jsp/admin/provideraddarecord.jsp`, `providerupdate.jsp`, `billingSettings.jsp` | `r` to `w` on the write path |
| `src/main/java/.../billings/ca/bc/pageUtil/ManageTeleplan2Action.java` | `changePass` superuser-only, write privilege for write methods |
| `src/main/webapp/WEB-INF/jsp/billing/CA/BC/teleplan/ManageTeleplan.jsp` | hide Change Password from non-superusers |
| `src/main/java/.../lab/pageUtil/ForwardingRules2Action.java` | POST-only writes, ownership check |
| `src/main/java/.../provider/web/ProviderRxInteractionWarningLevel2Action.java` | POST-only, value validation |
| `src/main/java/.../PMmodule/web/admin/StaffManager2Action.java`, `ProgramManager2Action.java` | POST-only write dispatches |
| `src/main/java/.../commn/web/DemographicExtService2Action.java` | POST-only |
| `src/main/java/.../providers/pageUtil/ProEditAddress2Action.java` | GET renders, POST saves |
| `src/main/java/.../messenger/pageUtil/MsgReDisplayMessages2Action.java` | POST-only |
| `src/main/java/.../app/HttpMethodGuardFilter.java` | backstop entries (Tasks 5-10) |
| `src/test/java/.../app/contract/MutatorActionGetRejectionContractUnitTest.java` | registrations (Tasks 5-10) |
| `src/test/java/.../app/HttpMethodGuardFilterUnitTest.java` | filter cases (Tasks 5-10) |

`...` is `io/github/carlos_emr/carlos`. New test files are named in each task.

Tasks 1-2 resolve AUTH-HIGH-09, Tasks 3-4 AUTH-HIGH-10, Tasks 5-10 AUTH-HIGH-11. The three groups are independent and can ship as one PR or three. Within AUTH-HIGH-11, Tasks 5-10 all edit the filter and the contract test, so run them in order.

---

### Task 1: Document delete enforces per-document write access and serves the popup

**Files:**
- Modify: `src/main/java/io/github/carlos_emr/carlos/documentManager/actions/DocumentDelete2Action.java`
- Modify: `src/main/webapp/WEB-INF/classes/struts-document.xml:188-192`
- Test: `src/test/java/io/github/carlos_emr/carlos/documentManager/actions/DocumentDelete2ActionTest.java`

**Interfaces:**
- Produces: `POST /documentManager/DocumentDelete` with `delDocumentNo=<id>&source=popup` returns Struts result `closePopup`, which renders `/WEB-INF/jsp/common/closenreload.jsp` (reloads the opener, closes the window). Task 2 posts to it.
- Produces: `protected void requireDocumentWriteAccess(SecurityInfoManager sim, LoggedInInfo info, String docNo)`, a test seam delegating to `IncomingDocumentCapacityResponse.requireStoredDocumentWriteAccess(sim, info, docNo)`.

- [ ] **Step 1: Write the failing tests.** In `DocumentDelete2ActionTest`, extend `TestDocumentDelete2Action` to record seam calls into one shared ordered list and to throw when told to:

```java
static class TestDocumentDelete2Action extends DocumentDelete2Action {
    final List<String> deleted = new ArrayList<>();
    final List<String> events = new ArrayList<>();
    boolean denyAccess;
    @Override protected void requireDocumentWriteAccess(SecurityInfoManager sim, LoggedInInfo info, String docNo) {
        events.add("access:" + docNo);
        if (denyAccess) throw new SecurityException("Patient document write access denied");
    }
    @Override protected void deleteDocument(String docNo) { events.add("delete:" + docNo); deleted.add(docNo); }
}
```

Add:

```java
@Test void shouldCheckDocumentWriteAccess_beforeDeleting() throws Exception {
    action.setDelDocumentNo("42");
    action.execute();
    assertThat(action.events).containsExactly("access:42", "delete:42");
}

@Test void shouldRefuseDelete_whenDocumentWriteAccessDenied() {
    action.denyAccess = true;
    action.setDelDocumentNo("42");
    assertThatThrownBy(() -> action.execute()).isInstanceOf(SecurityException.class);
    assertThat(deletedDocNos).isEmpty();
    assertThat(mockResponse.getRedirectedUrl()).isNull();
}

@Test void shouldReturnClosePopup_whenSourcePopup() throws Exception {
    action.setDelDocumentNo("42");
    action.setSource("popup");
    assertThat(action.execute()).isEqualTo("closePopup");
    assertThat(deletedDocNos).containsExactly("42");
    assertThat(mockResponse.getRedirectedUrl()).isNull();
}

@Test void shouldReturnClosePopupWithoutDeleting_whenSourcePopupAndDocumentNoEmpty() throws Exception {
    action.setDelDocumentNo("");
    action.setSource("popup");
    assertThat(action.execute()).isEqualTo("closePopup");
    assertThat(action.events).isEmpty();
    assertThat(mockResponse.getRedirectedUrl()).isNull();
}
```

- [ ] **Step 2: Run to verify they fail.** `mvn test -Dtest=DocumentDelete2ActionTest`. Expected: compile failure, `requireDocumentWriteAccess` is not defined.

- [ ] **Step 3: Implement.** In `execute()`, after the numeric check and immediately before `deleteDocument(delDocumentNo)`, call `requireDocumentWriteAccess(sim, loggedInInfo, delDocumentNo)`. After the delete block, `if ("popup".equals(source)) return "closePopup";` ahead of the redirect. Add the seam. Extend the class Javadoc: per-document access, the popup result. In `struts-document.xml`, add to `documentManager/DocumentDelete`:

```xml
<result name="closePopup">/WEB-INF/jsp/common/closenreload.jsp</result>
```

- [ ] **Step 4: Run to verify they pass.** `mvn test -Dtest=DocumentDelete2ActionTest`. Expected: all pass, including the existing ten.

- [ ] **Step 5: Commit.** `fix(security): require per-document write access to delete a document (AUTH-HIGH-09)`

---

### Task 2: Multi-page document display is gated per document and no longer deletes

**Files:**
- Modify: `src/main/webapp/WEB-INF/classes/struts-document.xml:163`
- Modify: `src/main/webapp/WEB-INF/jsp/documentManager/MultiPageDocDisplay.jsp:205-232`
- Create: `src/test/java/io/github/carlos_emr/carlos/documentManager/MultiPageDocDisplayAccessPolicyUnitTest.java`

**Interfaces:**
- Consumes: `POST /documentManager/DocumentDelete` with `delDocumentNo` and `source=popup` (Task 1).

- [ ] **Step 1: Write the failing test.** A source-policy test (read files from the project root, as `JspJavaScriptEncodingRegressionTest` does):

```java
private static final String JSP = "src/main/webapp/WEB-INF/jsp/documentManager/MultiPageDocDisplay.jsp";
private static final String STRUTS = "src/main/webapp/WEB-INF/classes/struts-document.xml";

@Test void shouldMapMultiPageDisplay_toStoredDocumentGate() throws Exception {
    assertThat(Files.readString(Path.of(STRUTS))).contains(
        "<action name=\"documentManager/ViewMultiPageDocDisplay\" "
        + "class=\"io.github.carlos_emr.carlos.documentManager.gate.ViewStoredDocumentRead2Action\">");
}

@Test void shouldNotDeleteDocuments_fromTheDisplayPage() throws Exception {
    String jsp = Files.readString(Path.of(JSP));
    assertThat(jsp).doesNotContain("EDocUtil.deleteDocument");
    assertThat(jsp).doesNotContain("getParameter(\"delDocumentNo\")");
}

@Test void shouldPostDelete_toTheDeleteAction() throws Exception {
    String jsp = Files.readString(Path.of(JSP));
    assertThat(jsp).contains("/documentManager/DocumentDelete'");
    assertThat(jsp).doesNotContain("/documentManager/ViewMultiPageDocDisplay'");
}

@Test void shouldStillReadTheDocumentId_fromTheForwardedRequestAttribute() throws Exception {
    // ManageDocument?method=documentUpdate forwards here with attributes, not parameters.
    assertThat(Files.readString(Path.of(JSP))).contains("request.getAttribute(\"segmentID\")");
}
```

- [ ] **Step 2: Run to verify it fails.** `mvn test -Dtest=MultiPageDocDisplayAccessPolicyUnitTest`. Expected: the first three fail.

- [ ] **Step 3: Implement.**
  - `struts-document.xml:163`: change the class to `io.github.carlos_emr.carlos.documentManager.gate.ViewStoredDocumentRead2Action`. That gate answers 400 without a positive `segmentID` and runs `requireStoredDocumentReadAccess` before the JSP loads anything.
  - JSP: delete the scriptlet at lines 222-232 (the `delDocumentNo` block and the script it emits). In `checkDelete`, set `form.action` to `<%= request.getContextPath() %>/documentManager/DocumentDelete` and append a second hidden input `source` = `popup`. Keep `appendCsrfToken(form)`.

- [ ] **Step 4: Run to verify it passes.** `mvn test -Dtest='MultiPageDocDisplayAccessPolicyUnitTest,JspJavaScriptEncodingRegressionTest'`. Expected: PASS. Then `node --test scripts/document-metadata-save.test.js` (it slices this JSP by marker text). Expected: PASS.

- [ ] **Step 5: Commit.** `fix(security): gate multi-page document display per document and remove its GET delete (AUTH-HIGH-09)`

---

### Task 3: Provider create/update and Billing Settings saves require write

**Files:**
- Modify: `src/main/java/io/github/carlos_emr/carlos/admin/web/ProviderAddARecord2Action.java`, `ProviderUpdate2Action.java`, `BillingSettings2Action.java`
- Modify: `src/main/webapp/WEB-INF/jsp/admin/provideraddarecord.jsp:39`, `providerupdate.jsp:42`, `billingSettings.jsp:83-84,276`
- Create: `src/test/java/io/github/carlos_emr/carlos/admin/web/ProviderRecordWriteGateUnitTest.java`, `BillingSettings2ActionUnitTest.java`

**Decisions:**
- Provider gates: `_admin w` **or** `_admin.userAdmin w`. Message unchanged: `missing required sec object (_admin or _admin.userAdmin)`.
- `BillingSettings2Action`: opening the page stays `_admin r`. A request with a non-empty `dboperation` (any value) also needs `_admin w`; message `missing required sec object (_admin)`.
- `billingSettings.jsp`: the save condition gains `&& SpringUtils.getBean(SecurityInfoManager.class).hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_admin", "w", null)`, and the Save button at line 276 is wrapped in `<security:oscarSec roleName="<%=roleName$%>" objectName="_admin" rights="w">`. Add the page imports for `SecurityInfoManager` and `LoggedInInfo`.

- [ ] **Step 1: Write the failing tests.**

`ProviderRecordWriteGateUnitTest`, parameterized over both gate classes (`@MethodSource` supplying `Supplier<ActionSupport>` for `ProviderAddARecord2Action::new` and `ProviderUpdate2Action::new`, constructed inside the `MockedStatic<SpringUtils>` scope):

```java
// readOnly(): hasPrivilege(info,"_admin","r",null)=true, (info,"_admin.userAdmin","r",null)=true, every "w" false
void shouldThrowSecurityException_whenOnlyReadPrivilegeHeld(...)   // POST -> SecurityException containing "_admin or _admin.userAdmin"
void shouldReturnSuccess_whenAdminWriteHeld(...)                   // POST, "_admin" w -> SUCCESS
void shouldReturnSuccess_whenUserAdminWriteHeld(...)               // POST, "_admin.userAdmin" w only -> SUCCESS
void shouldSend405_whenWriteUserSendsGet(...)                      // GET -> NONE, status 405
```

Plus a JSP pin for each page:

```java
assertThat(Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/admin/provideraddarecord.jsp")))
    .contains("objectName=\"_admin,_admin.userAdmin\" rights=\"w\" reverse=\"<%=true%>\"");
// same assertion for providerupdate.jsp
```

`BillingSettings2ActionUnitTest`:

```java
void shouldReturnSuccess_whenReadOnlyUserOpensThePage()            // GET, no dboperation, r only -> SUCCESS
void shouldThrowSecurityException_whenReadOnlyUserPostsSave()      // POST dboperation=Save, r only -> "(_admin)"
@ValueSource(strings = {"save", "Delete", "Enregistrer"})
void shouldThrowSecurityException_whenReadOnlyUserPostsAnyDbOperation(String op)
void shouldReturnSuccess_whenWriteUserPostsSave()                  // r and w -> SUCCESS
void shouldReturnSuccess_whenReadOnlyUserSendsEmptyDbOperation()   // dboperation="" is the page's own hidden default
void shouldThrowSecurityException_whenReadPrivilegeMissing()
void shouldRequireAdminWrite_inTheJspSaveBlock()                   // billingSettings.jsp contains "\"_admin\", \"w\", null)"
```

- [ ] **Step 2: Run to verify they fail.** `mvn test -Dtest='ProviderRecordWriteGateUnitTest,BillingSettings2ActionUnitTest'`. Expected: the read-only and JSP cases fail.

- [ ] **Step 3: Implement** the decisions above. Update each gate's Javadoc from "read privilege" to "write privilege".

- [ ] **Step 4: Run to verify they pass.** Same command. Expected: PASS.

- [ ] **Step 5: Commit.** `fix(security): require write privilege for provider create/update and billing settings saves (AUTH-HIGH-10)`

---

### Task 4: Teleplan writes need billing write; password change is superuser-only

**Files:**
- Modify: `src/main/java/io/github/carlos_emr/carlos/billings/ca/bc/pageUtil/ManageTeleplan2Action.java:79-104,123-135`
- Modify: `src/main/webapp/WEB-INF/jsp/billing/CA/BC/teleplan/ManageTeleplan.jsp:133-141`
- Test: `src/test/java/io/github/carlos_emr/carlos/billings/ca/bc/pageUtil/ManageTeleplan2ActionUnitTest.java`

**Decisions:**
- `SUPERUSER_METHODS` gains `"changePass"`.
- New `WRITE_METHODS` = every entry of `POST_ONLY_METHODS` except `checkElig`: `setUserName`, `updateBillingCodes`, `updateteleplanICDCodesList`, `updateExplanatoryCodesList`, `commitUpdateBillingCodes`, `getSequenceNumber`, `setSequenceNumber`, `sendFile`, `remit`, `setPass`, `changePass`.
- `checkElig` stays at `_billing r`: it is the patient-eligibility lookup the demographic page posts, and it stores nothing.
- Order in `execute()`: the existing GET 405, then `_billing r`, then for a `WRITE_METHODS` name `_billing w` **or** `_admin.billing w` (else `SecurityException("missing required sec object (_billing)")`), then `requireBillingSuperuser`.
- JSP: move the "Change Teleplan Password" form inside an `<oscar:oscarPropertiesCheck property="BILLING_SUPERUSER" value="<%=superUser%>">` block, as "Set Teleplan Password" already is.

- [ ] **Step 1: Write the failing tests.** In `ManageTeleplan2ActionUnitTest`:
  - Change the `postAs` helper (line 189) to grant `_billing` `w` as well as `r`, so the existing superuser tests keep reaching the superuser check.
  - Add `"changePass"` to the `@ValueSource` of `shouldRefuseSuperuserWrite_whenTheLoginIsNotTheBillingSuperuser`.
  - Add:

```java
@ParameterizedTest
@ValueSource(strings = {"setUserName", "updateBillingCodes", "updateteleplanICDCodesList",
        "updateExplanatoryCodesList", "commitUpdateBillingCodes", "getSequenceNumber",
        "setSequenceNumber", "sendFile", "remit", "setPass", "changePass"})
void shouldRefuseWriteMethod_whenLoginHoldsOnlyBillingRead(String method) {
    // POST; "_billing" r true; "_billing" w false; "_admin.billing" w false; provider IS the superuser
    // -> SecurityException containing "(_billing)"; no TeleplanUserPassDAO / TeleplanSequenceDAO constructed
}

@Test void shouldRunWriteMethod_whenLoginHoldsAdminBillingWriteOnly() throws Exception {
    // POST method=commitUpdateBillingCodes with no "codes"; "_billing" r true, w false; "_admin.billing" w true
    // -> ActionSupport.SUCCESS
}

@Test void shouldRefuseChangePass_whenNoBillingSuperuserIsConfigured() {
    // postAs("999998", null, "changePass") -> SecurityException containing "BILLING_SUPERUSER";
    // no TeleplanUserPassDAO constructed
}
```

  `shouldDispatchEligibilityPost_whenTeleplanResponseFileContainsDeniedDos` already grants only `_billing r`; it must keep passing unchanged, which pins `checkElig` outside the write set.

- [ ] **Step 2: Run to verify they fail.** `mvn test -Dtest=ManageTeleplan2ActionUnitTest`. Expected: the three new tests and the `changePass` case fail.

- [ ] **Step 3: Implement** the decisions above. Update the `SUPERUSER_METHODS` Javadoc to name the Teleplan password change.

- [ ] **Step 4: Run to verify they pass.** `mvn test -Dtest='ManageTeleplan2ActionUnitTest,MutatorActionGetRejectionContractUnitTest'`. Expected: PASS.

- [ ] **Step 5: Commit.** `fix(security): require billing write for Teleplan writes and the superuser for password change (AUTH-HIGH-10)`

---

### Task 5: Lab forwarding rules — POST-only writes and an ownership check

**Files:**
- Modify: `src/main/java/io/github/carlos_emr/carlos/lab/pageUtil/ForwardingRules2Action.java`
- Modify: `src/main/java/io/github/carlos_emr/carlos/app/HttpMethodGuardFilter.java` (`MUTATION_INTENT_PARAMS_BY_ROUTE`)
- Modify: `src/test/java/io/github/carlos_emr/carlos/app/contract/MutatorActionGetRejectionContractUnitTest.java`
- Modify: `src/test/java/io/github/carlos_emr/carlos/app/HttpMethodGuardFilterUnitTest.java` (`RouteWriteParameters`)
- Create: `src/test/java/io/github/carlos_emr/carlos/lab/pageUtil/ForwardingRules2ActionUnitTest.java`

**Decisions:**
- The route is dual-purpose: the inbox opens `/oscarMDS/ForwardingRules?providerNo=<self>` by GET to view. Order in `execute()`:
  1. `_lab w` (existing).
  2. `operation` parameter present (any value) and not POST: `Allow: POST`, `sendError(405)`, `return NONE`.
  3. Ownership, for views and writes alike: unless `providerNo` equals `loggedInInfo.getLoggedInProviderNo()` exactly, require `_admin w` **or** `_admin.misc w`, else `SecurityException("missing required sec object (_admin)")`. `_admin.misc` is included because it is what the admin Lab Forwarding Rules page is gated on. Consequence: a non-admin who opens the legacy inbox with another provider's `providerNo` in the URL and clicks "Forwarding Rules" now gets the security error page instead of that provider's rules.
- Filter: `MUTATION_INTENT_PARAMS_BY_ROUTE` already holds 9 entries and `Map.of` stops at 10. Convert it to `Map.ofEntries(Map.entry(...), ...)`, then add `"/oscarMDS/ForwardingRules"` and `"/admin/ForwardingRules"`, each `Set.of("operation")`.
- Contract test: convert `FILTER_LISTED_ROUTE_PRIVILEGES` to `Map.ofEntries` too and add `ForwardingRules2Action` with `{"_lab", "w"}`; add the class to `CONDITIONAL_MUTATORS` and `IN_SCOPE_EXPLICIT_CLASSES` with a comment naming this test file.

- [ ] **Step 1: Write the failing tests.** `ForwardingRules2ActionUnitTest` (session provider `999998`; `IncomingLabRulesDao` mocked through `SpringUtils`; positive paths use `operation=clear`, which touches only `dao.findByProviderNo` and `dao.merge`):

```java
@ParameterizedTest @CsvSource({"GET,update", "GET,clear", "GET,remove", "HEAD,update", "GET,Ajouter"})
void shouldSend405_whenOperationIsNotPosted(String verb, String operation)
    // providerNo=999998 -> NONE, 405, Allow=POST, verifyNoInteractions(dao)

@Test void shouldRenderPage_whenOwnRulesOpenedByGet()
    // GET providerNo=999998, no operation -> SUCCESS, verifyNoInteractions(dao)

@Test void shouldClearRules_whenProviderPostsForOwnRules()
    // POST clear providerNo=999998, dao.findByProviderNo("999998") returns one rule
    // -> SUCCESS; rule.getArchive() is "1"; verify(dao).merge(rule)

@ParameterizedTest @ValueSource(strings = {"100", "999998 ", "0", ""})
void shouldThrowSecurityException_whenPostTargetsAnotherProviderWithoutAdminWrite(String providerNo)
    // POST update status=F; "_lab" w true; "_admin" w false; "_admin.misc" w false
    // -> SecurityException containing "(_admin)"; verifyNoInteractions(dao)

@Test void shouldThrowSecurityException_whenProviderNoIsMissingWithoutAdminWrite()
@Test void shouldThrowSecurityException_whenViewTargetsAnotherProviderWithoutAdminWrite()   // GET providerNo=100
@Test void shouldClearRules_whenAdminWriteTargetsAnotherProvider()                           // "_admin" w true
@Test void shouldClearRules_whenAdminMiscWriteTargetsAnotherProvider()                       // "_admin.misc" w only
@Test void shouldThrowSecurityException_whenLabWriteMissing()
```

In `HttpMethodGuardFilterUnitTest.RouteWriteParameters`:

```java
@ParameterizedTest @CsvSource({"GET,/oscarMDS/ForwardingRules", "HEAD,/oscarMDS/ForwardingRules", "GET,/admin/ForwardingRules"})
void shouldBlock_forForwardingRulesOperation(String verb, String route)
    // doFilter(verb, route, "operation", "update", "providerNo", "100", "status", "F") -> 405, Allow=POST

@Test void shouldPassThrough_forForwardingRulesView()   // GET /oscarMDS/ForwardingRules providerNo=999998 -> 200, chain called
@Test void shouldPassThrough_forPostedForwardingRulesOperation()
```

- [ ] **Step 2: Run to verify they fail.** `mvn test -Dtest='ForwardingRules2ActionUnitTest,HttpMethodGuardFilterUnitTest'`. Expected: 405 and ownership cases fail.

- [ ] **Step 3: Implement** the decisions above.

- [ ] **Step 4: Run to verify they pass.** `mvn test -Dtest='ForwardingRules2ActionUnitTest,HttpMethodGuardFilterUnitTest,MutatorActionGetRejectionContractUnitTest'`. Expected: PASS, with two new `filterListedWriteParameters` cases for `operation`.

- [ ] **Step 5: Commit.** `fix(security): make lab forwarding-rule writes POST-only and owner-or-admin (AUTH-HIGH-11)`

---

### Task 6: Rx interaction warning level — POST-only, validated

**Files:**
- Modify: `src/main/java/io/github/carlos_emr/carlos/provider/web/ProviderRxInteractionWarningLevel2Action.java`
- Modify: `HttpMethodGuardFilter.java` (`MUTATOR_ACTION_NAMES`), `HttpMethodGuardFilterUnitTest.java`, `MutatorActionGetRejectionContractUnitTest.java`
- Create: `src/test/java/io/github/carlos_emr/carlos/provider/web/ProviderRxInteractionWarningLevel2ActionUnitTest.java`

**Decisions:**
- Order: non-POST gets `Allow: POST`, `sendError(405)`, `NONE`; then `_pref w`; then `value` must match `[0-4]` (the five options `providerpreference.jsp` offers), else `sendError(400)` and `NONE` with nothing stored; then save, write `ok`, `return NONE`.
- Filter: add `"rxinteractionwarninglevel"` to `MUTATOR_ACTION_NAMES`.
- Contract test: add `Arguments.of("...provider.web.ProviderRxInteractionWarningLevel2Action", "_pref", "w")` to `unconditionalMutators()` and the class to `IN_SCOPE_EXPLICIT_CLASSES`.
- The page already posts with `fetch` and a `CSRF-TOKEN` header; no JSP change.

- [ ] **Step 1: Write the failing tests.**

```java
@ParameterizedTest @ValueSource(strings = {"GET", "HEAD", "post"})
void shouldSend405_whenRequestIsNotPost(String verb)      // value=4 -> NONE, 405, Allow=POST, verifyNoInteractions(propertyDao)

@Test void shouldSaveLevel_whenPostedValueIsValid()
    // POST value=4 -> NONE; captured UserProperty: name "rxInteractionWarningLevel", providerNo "999998", value "4"; body contains "ok"

@ParameterizedTest @NullSource @ValueSource(strings = {"", "5", "-1", "04", "none"})
void shouldSend400AndStoreNothing_whenValueIsNotALevel(String value)   // verify(propertyDao, never()).saveProp(any())

@Test void shouldThrowSecurityException_whenPrefWriteMissing()
```

Filter test, in `MismatchedActionNames`: `shouldBlock_forGetToRxInteractionWarningLevel` (GET `/carlos/provider/rxInteractionWarningLevel`, no `method` parameter, expect 405).

- [ ] **Step 2: Run to verify they fail.** `mvn test -Dtest='ProviderRxInteractionWarningLevel2ActionUnitTest,HttpMethodGuardFilterUnitTest'`.

- [ ] **Step 3: Implement** the decisions above.

- [ ] **Step 4: Run to verify they pass.** Add `MutatorActionGetRejectionContractUnitTest` to the command. Expected: PASS.

- [ ] **Step 5: Commit.** `fix(security): make the Rx interaction warning level POST-only and validated (AUTH-HIGH-11)`

---

### Task 7: PMmodule staff and program managers — POST-only write dispatches

**Files:**
- Modify: `src/main/java/io/github/carlos_emr/carlos/PMmodule/web/admin/StaffManager2Action.java`, `ProgramManager2Action.java`
- Modify: `HttpMethodGuardFilter.java` (`MUTATOR_METHOD_PARAMS`), `HttpMethodGuardFilterUnitTest.java`, `MutatorActionGetRejectionContractUnitTest.java`

**Decisions:**
- Each action gets `private static final Set<String> POST_ONLY_METHODS` and, straight after its `_pmm_management w` check: a `method` in the set on a non-POST request gets `Allow: POST`, `sendError(405)`, `NONE`.
  - `StaffManager2Action`: `add_to_facility`, `remove_from_facility`, `assign_team`, `remove_team`, `assign_role`, `remove_entry`.
  - `ProgramManager2Action`: `assign_role`, `assign_team`, `assign_team_client`, `assign_status_client`, `delete`, `delete_access`, `delete_function`, `delete_provider`, `delete_team`, `delete_status`, `remove_queue`, `remove_team`, `save`, `save_restriction_settings`, `save_vacancy`, `save_vacancy_template`, `save_access`, `save_function`, `save_provider`, `save_team`, `save_status`, `saveVacancyStatus`, `disable_restriction`, `enable_restriction`, `activeTmplStatus`, `inactiveTmplStatus`.
  - Only `add_to_facility` and the last four reach the action on GET today; the filter already refuses the rest by verb prefix, so listing them changes nothing for users and gives the action its own guard.
- `ProgramManager2Action`: make the three `private static` DAO fields (`vacancyTemplateDAO`, `criteriaDAO`, `criteriaTypeOptionDAO`) instance fields. They are used only from instance methods, and as statics they call the real `SpringUtils` at class load, which makes the class impossible to load in the contract harness.
- Filter: add to `MUTATOR_METHOD_PARAMS` the lowercase names `"add_to_facility"`, `"disable_restriction"`, `"enable_restriction"`, `"activetmplstatus"`, `"inactivetmplstatus"`. Do **not** add `"add"`, `"enable"` or `"disable"`: `method=add` opens forms across the application.
- Contract test: add both classes to `CONDITIONAL_MUTATORS` and `IN_SCOPE_EXPLICIT_CLASSES`.

- [ ] **Step 1: Write the failing tests.** In the contract test, beside `shouldRejectGet_forClientManageMutationDispatch`:

```java
@ParameterizedTest
@ValueSource(strings = {"add_to_facility", "remove_from_facility", "assign_team", "remove_team", "assign_role", "remove_entry"})
void shouldRejectGetAndHead_forStaffManagerWriteDispatch(String method) throws Exception {
    for (String verb : List.of("GET", "HEAD")) {
        assertRejectsUnsafeMethod("io.github.carlos_emr.carlos.PMmodule.web.admin.StaffManager2Action",
                "_pmm_management", "w", verb, Map.of("method", method));
    }
}

// shouldRejectGetAndHead_forProgramManagerWriteDispatch: same shape, ProgramManager2Action, all 26 names above
```

In `HttpMethodGuardFilterUnitTest.CompoundMutatorMethodParams`:

```java
@ParameterizedTest
@ValueSource(strings = {"add_to_facility", "disable_restriction", "enable_restriction", "activeTmplStatus", "inactiveTmplStatus"})
void shouldBlock_forGetWithPmmoduleWriteMethod(String method)        // /carlos/PMmodule/ProgramManager -> 405

@ParameterizedTest @ValueSource(strings = {"add", "edit", "edit_access", "list", "search"})
void shouldPassThrough_forGetWithPmmoduleReadMethod(String method)   // chain called
```

- [ ] **Step 2: Run to verify they fail.** `mvn test -Dtest='MutatorActionGetRejectionContractUnitTest,HttpMethodGuardFilterUnitTest'`. Expected: five method names fail in each file; `ProgramManager2Action` fails to load until its statics are instance fields.

- [ ] **Step 3: Implement** the decisions above.

- [ ] **Step 4: Run to verify they pass.** Same command, plus `PmmoduleJspMigrationActionRoutingTest`. Expected: PASS.

- [ ] **Step 5: Commit.** `fix(security): refuse PMmodule staff and program writes on GET (AUTH-HIGH-11)`

---

### Task 8: Demographic extension service — POST-only

**Files:**
- Modify: `src/main/java/io/github/carlos_emr/carlos/commn/web/DemographicExtService2Action.java`
- Modify: `HttpMethodGuardFilter.java` (`MUTATOR_ACTION_NAMES`), `HttpMethodGuardFilterUnitTest.java`, `MutatorActionGetRejectionContractUnitTest.java`
- Create: `src/test/java/io/github/carlos_emr/carlos/commn/web/DemographicExtService2ActionUnitTest.java`

**Decisions:**
- `execute()`: non-POST gets `Allow: POST`, `sendError(405)`, `NONE`. In `saveNewValue()`, move the `_demographic w` check ahead of `loggedInInfo.getLoggedInProviderNo()` (today a missing session is a `NullPointerException` before the check runs) and treat a null `loggedInInfo` as the same `SecurityException`. End with `return NONE`.
- Filter: add `"demographicextservice"` to `MUTATOR_ACTION_NAMES`.
- Contract test: `Arguments.of("...commn.web.DemographicExtService2Action", "_demographic", "w")` in `unconditionalMutators()`; class in `IN_SCOPE_EXPLICIT_CLASSES`.
- Its only caller, `js/newCaseManagementView.js.jsp`, already uses `jQuery.post`.

- [ ] **Step 1: Write the failing tests.**

```java
@ParameterizedTest @ValueSource(strings = {"GET", "HEAD"})
void shouldSend405_whenRequestIsNotPost(String verb)
    // demographicNo=1&key=k&value=v -> NONE, 405, verifyNoInteractions(demographicExtDao); LogAction.addLog never called
    // (open a MockedStatic<LogAction> in every test here: the real addLog writes to the database)

@Test void shouldPersistNewValue_whenPosted()
    // dao.getDemographicExt(1,"k") null -> verify(dao).persist(ext): demographicNo 1, key "k", value "v", providerNo "999998"; result NONE

@Test void shouldThrowSecurityException_whenNoSession()   // LoggedInInfo null -> SecurityException, not NullPointerException
```

Filter test: `shouldBlock_forGetToDemographicExtService` (GET `/carlos/DemographicExtService`, expect 405).

- [ ] **Step 2: Run to verify they fail.** `mvn test -Dtest='DemographicExtService2ActionUnitTest,HttpMethodGuardFilterUnitTest'`.

- [ ] **Step 3: Implement** the decisions above.

- [ ] **Step 4: Run to verify they pass.** Add `MutatorActionGetRejectionContractUnitTest`. Expected: PASS.

- [ ] **Step 5: Commit.** `fix(security): make the demographic extension service POST-only (AUTH-HIGH-11)`

---

### Task 9: Provider Rx address — GET renders, only POST saves

**Files:**
- Modify: `src/main/java/io/github/carlos_emr/carlos/providers/pageUtil/ProEditAddress2Action.java`
- Modify: `HttpMethodGuardFilter.java` (`MUTATION_INTENT_PARAMS_BY_ROUTE`), `HttpMethodGuardFilterUnitTest.java`, `MutatorActionGetRejectionContractUnitTest.java`
- Create: `src/test/java/io/github/carlos_emr/carlos/providers/pageUtil/ProEditAddress2ActionUnitTest.java`

**Decisions:** copy the shape of the sibling `ProEditPhoneNum2Action.execute()`.
- A verb other than GET, HEAD or POST: `Allow: GET, HEAD, POST`, status 405, `NONE`.
- GET/HEAD carrying any of `address`, `city`, `province`, `postal` (checked with `request.getParameter(name) != null`): `Allow: POST`, status 405, `NONE`.
- GET/HEAD with none of them: `_pref w` check, then `SUCCESS` with no write and no `status` attribute, so `providerAddress.jsp` shows its form. Today a bare GET overwrites all four properties with null.
- POST: existing save. Null `loggedInInfo`: `"eject"`.
- Filter: add `Map.entry("/EditAddress", Set.of("address", "city", "province", "postal"))`.
- Contract test: `FILTER_LISTED_ROUTE_PRIVILEGES` entry `{"_pref", "w"}`; class in `CONDITIONAL_MUTATORS` and `IN_SCOPE_EXPLICIT_CLASSES`.

- [ ] **Step 1: Write the failing tests.**

```java
@ParameterizedTest @CsvSource({"GET,address", "GET,city", "GET,province", "GET,postal", "HEAD,address"})
void shouldSend405_whenAddressFieldArrivesByGetOrHead(String verb, String param)
    // -> NONE, 405, Allow=POST, verify(propertyDao, never()).saveProp(any())

@Test void shouldRenderEditorWithoutSaving_whenGetCarriesNoAddressField()
    // -> SUCCESS; request.getAttribute("status") null; never saveProp

@Test void shouldSaveAllFourProperties_whenPosted()
    // setters: "1 FAKE St","FAKEVILLE","ON","A1A 1A1" -> saveProp x4 named rxAddress, rxCity, rxProvince, rxPostal; status "complete"

@Test void shouldSend405_whenVerbIsUnsupported()   // DELETE -> 405, Allow "GET, HEAD, POST"
```

Filter tests in `RouteWriteParameters`: `shouldBlock_forEditAddressFieldOnGet` (GET `/EditAddress` with `address=x`, expect 405) and add `/EditAddress` to the `shouldPassThrough_forBareGet` value source.

- [ ] **Step 2: Run to verify they fail.** `mvn test -Dtest='ProEditAddress2ActionUnitTest,HttpMethodGuardFilterUnitTest'`.

- [ ] **Step 3: Implement** the decisions above.

- [ ] **Step 4: Run to verify they pass.** Add `MutatorActionGetRejectionContractUnitTest`. Expected: PASS, with four new `filterListedWriteParameters` cases for `/EditAddress`.

- [ ] **Step 5: Commit.** `fix(security): stop the provider Rx address editor saving on GET (AUTH-HIGH-11)`

---

### Task 10: Messenger restore — POST-only

**Files:**
- Modify: `src/main/java/io/github/carlos_emr/carlos/messenger/pageUtil/MsgReDisplayMessages2Action.java`
- Modify: `HttpMethodGuardFilter.java` (`MUTATOR_ACTION_NAMES`), `HttpMethodGuardFilterUnitTest.java`, `MutatorActionGetRejectionContractUnitTest.java`
- Test: `src/test/java/io/github/carlos_emr/carlos/messenger/pageUtil/MsgReDisplayMessages2ActionTest.java`

**Decisions:**
- First statement of `execute()`: non-POST gets `Allow: POST`, `sendError(405)`, `NONE`. Unconditional: the only caller is the `msgList` form in `DisplayMessages.jsp`, which posts; sort and paging links go to `messenger/DisplayMessages`.
- Filter: add `"redisplaymessages"` to `MUTATOR_ACTION_NAMES`.
- Contract test: `Arguments.of("...messenger.pageUtil.MsgReDisplayMessages2Action", "_msg", "w")` in `unconditionalMutators()`. The messenger package is already in scope, so the discovery scan fails until this is registered.

- [ ] **Step 1: Write the failing tests.** In `MsgReDisplayMessages2ActionTest`, set the request method to `POST` in `setUp()` (all six existing tests assume a posted form). Add:

```java
@ParameterizedTest @ValueSource(strings = {"GET", "HEAD"})
void shouldSend405_whenRequestIsNotPost(String verb)
    // valid session bean, messageNo {"1"} -> NONE, 405, Allow=POST; verifyNoInteractions(mockMessageListDao)
```

Filter test: `shouldBlock_forGetToReDisplayMessages` (GET `/carlos/messenger/ReDisplayMessages`, expect 405).

- [ ] **Step 2: Run to verify they fail.** `mvn test -Dtest='MsgReDisplayMessages2ActionTest,HttpMethodGuardFilterUnitTest'`.

- [ ] **Step 3: Implement** the decisions above.

- [ ] **Step 4: Run to verify they pass.** Add `MutatorActionGetRejectionContractUnitTest`. Expected: PASS, including `discoveryCandidatesMustBeRegistered`.

- [ ] **Step 5: Commit.** `fix(security): make messenger restore POST-only (AUTH-HIGH-11)`

---

### Task 11: Whole-change verification

- [ ] **Step 1: Run the unit suite.** `make install --run-unit-tests` in the devcontainer (or `mvn test -Dgroups="unit"`). Expected: BUILD SUCCESS.
- [ ] **Step 2: Run the lints the change can trip.** `bash scripts/lint/check-encoder-null-safety.sh`. Expected: no findings.
- [ ] **Step 3: Check each fixed flow in a browser** against the devcontainer (`carlosdoc` / `carlos2026` / `2026`, synthetic data only). For each: the legitimate path still works, and the listed GET now answers 405 (or 403) and changes nothing.

| Flow | Legitimate path | Must now be refused |
|------|-----------------|---------------------|
| Document popup delete | Delete button closes the popup, parent list reloads, document is gone | `GET /documentManager/ViewMultiPageDocDisplay?delDocumentNo=<id>` (400, document intact) |
| Document popup save | Edit the description and save: the popup re-renders | n/a |
| Lab forwarding | Inbox "Forwarding Rules": add, remove, clear own rules. Admin page: same for a chosen provider | `GET /oscarMDS/ForwardingRules?operation=update&providerNo=<other>&status=F` |
| Rx warning level | Preferences: change the level, reload, value kept | `GET /provider/rxInteractionWarningLevel?value=4` |
| Program restrictions | PMmodule program editor: disable and enable a service restriction | `GET /PMmodule/ProgramManager?method=disable_restriction&restriction.id=<id>` |
| Messenger | Deleted box: restore a message | `GET /messenger/ReDisplayMessages?messageNo=<id>` |
| eChart | The control in `newCaseManagementView.js.jsp` that posts to `DemographicExtService` | `GET /DemographicExtService?demographicNo=<id>&key=k&value=v` |
| Rx address | `GET /EditAddress` shows the form with the stored address, posting saves it | `GET /EditAddress?address=x` |
| Provider admin | Add and update a provider as `carlosdoc` | n/a |
| BC only | Billing Settings save; Teleplan page as superuser and as a non-superuser (no Change Password form) | n/a |

- [ ] **Step 4:** Record any flow that could not be exercised (BC flows need `billregion=BC`) in the PR description rather than marking it checked.

---

## Not in this plan

Found while verifying, outside the three findings. Each deserves its own issue.

- `DemographicExtService2Action` checks `_demographic w` globally and never checks access to the patient it writes.
- `ProEditFaxNum2Action` (`/EditFaxNum`) and `ProEditColour2Action` (`/setProviderColour`) have no method check either. A GET with a `faxNumber` or `colour` value saves it.
- `ManageTeleplan2Action.changePass` ignores the "Current Password" field the form collects.
- AUTH-HIGH-12 (stored XSS in admin provider views), which AUTH-HIGH-10 mentions as the chained impact.
- `MultiPageDocDisplay.jsp` shows Delete only to the document's creator or `_admin`/`_admin.edocdelete`, but no server-side code enforces that rule. `documentReport.jsp` offers Delete to everyone with access, so this plan leaves the rule as it is.

## Appendix A: Findings as verified against the code

Verified on `main` at `c516ede1`.

**AUTH-HIGH-09.** `documentManager/ViewMultiPageDocDisplay` maps to `ViewDocumentRead2Action` (global `_edoc r`, any verb). `MultiPageDocDisplay.jsp:100` loads any document's metadata by `segmentID`; `:223-225` runs `EDocUtil.deleteDocument(request.getParameter("delDocumentNo"))` on any verb. Confirmed. Two things the finding does not say: a POST-only `DocumentDelete2Action` (`_edoc w`) already exists and `documentReport.jsp` uses it, but it has no per-document check, so any `_edoc w` user can delete any document by id; and `IncomingDocumentCapacityResponse.requireStoredDocumentWriteAccess` already implements the per-document rule. The fix reuses both.

**AUTH-HIGH-10.** `ProviderAddARecord2Action`, `ProviderUpdate2Action` and their JSPs check `_admin`/`_admin.userAdmin` at `r`; both are already POST-only. `BillingSettings2Action` and `billingSettings.jsp` check `_admin r`; the JSP saves when `dboperation=Save`, POST, `billregion=BC`. `ManageTeleplan2Action` checks only `_billing r`, and `SUPERUSER_METHODS` omits `changePass`. Confirmed. Its GET rejection (`POST_ONLY_METHODS`) is already in place.

**AUTH-HIGH-11.** All seven confirmed, with these specifics:

| Action | Route | What escapes today |
|--------|-------|--------------------|
| `ForwardingRules2Action` | `/oscarMDS/ForwardingRules`, `/admin/ForwardingRules` | dispatches on `operation`, no method check, no ownership check. Also a legitimate GET view. |
| `ProviderRxInteractionWarningLevel2Action` | `/provider/rxInteractionWarningLevel` | every request writes; the page posts `method=update`, so only a GET without `method` slips past the filter |
| `StaffManager2Action` | `/PMmodule/StaffManager` | `method=add_to_facility` (`add` is deliberately not a filter verb). No caller in the UI. |
| `ProgramManager2Action` | `/PMmodule/ProgramManager` | `disable_restriction`, `enable_restriction`, `activeTmplStatus`, `inactiveTmplStatus`. The form posts. |
| `DemographicExtService2Action` | `/DemographicExtService` | every request writes. Caller uses `jQuery.post`. |
| `ProEditAddress2Action` | `/EditAddress` | every request writes, a bare GET writes nulls. No link in the UI reaches it; the preferences page edits the same fields. |
| `MsgReDisplayMessages2Action` | `/messenger/ReDisplayMessages` | writes when `messageNo` is present. The form posts. |

No UI caller needs converting from GET to POST: every legitimate caller of these seven writes already posts.
