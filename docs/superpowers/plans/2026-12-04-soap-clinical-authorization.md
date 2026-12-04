# SOAP Clinical Web Service Authorization (AUTH-HIGH-05) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Every authenticated SOAP operation under `/ws/*Service` checks the caller's role privilege and the patient's chart access before it reads or writes clinical data, accounts that the web login would refuse are refused on SOAP too, and an operator can switch off SOAP services the clinic does not use.

**Architecture:** Authorization lives in the `*Ws` classes on top of shared primitives in `AbstractWs` (global privilege, patient scope, row filter, non-stalling page filter), with the same check repeated inside manager methods that only SOAP calls. Account state is one pure function consulted by `WsUtils.checkAuthenticationAndSetLoggedInInfo`. The endpoint switch is a CXF in-interceptor ahead of authentication. A contract test drives every `@WebService` operation with a caller who holds nothing and fails the build when one of them reaches a dependency.

**Tech Stack:** Java 25, Spring 7, Apache CXF 4.1.8 (JAX-WS, WSS4J UsernameToken), JUnit 5, AssertJ, Mockito. Tests extend `CarlosUnitTestBase` or `CarlosSoapTestBase`.

**Tracking issue:** #6521

**Spec:** `docs/superpowers/specs/2026-12-04-soap-clinical-authorization-design.md`. Section 4 of it is the access-rule table every service task implements; sections D1–D11 are the decisions this plan argues from.

## Global Constraints

- **Branch and target.** Work on `claude/wonderful-knuth-nago3x`. The pull request targets `release/2026.08`, never `main` or `develop`. Before opening it, confirm `git merge-base --is-ancestor origin/main origin/release/2026.08` succeeds (the beta10 back-merge has landed); if it does not, stop and ask the maintainer.
- **No wire change.** Do not edit `src/main/resources/wsdl/published/*.wsdl`, any `@WebMethod`/`@WebParam`, a transfer object's fields, or an operation's signature. `PublishedWsdlContractUnitTest` must pass untouched.
- **Deny shape.** `SecurityException` with the exact message `missing required sec object (<object>)`. No patient id, name or clinical text in any exception message or log line; identifiers in logs go through `LogSafe`.
- **Check order.** The global check is the first statement of the operation and sits outside every `try`. No manager, DAO or file call may precede it.
- **Security objects.** Only `_lab`, `_edoc`, `_measurement`, `_allergy`, `_prevention`, `_rx`, `_appointment`, `_demographic`, `_pmm.programList`, `_pmm.staffList`, `_admin`, `_pref`. Never `_pmm_management`. No file under `database/` changes.
- **Names shared with `develop`.** `AbstractWs.requirePrivilege`, `AbstractWs.hasPrivilege`, the audit action `ws.accessDenied`, `AllergyManagerImpl.requireAllergyReadPrivilege`, and `docs/soap-rbac-hardening.md` keep the names `develop` uses.
- **New class names** follow `docs/architecture/layer-names.md`: no `*Helper`, `*Utils`, `*Manager`.
- **Tests.** BDD names with exactly one underscore (`should<Action>_<context>`), `@Tag("unit")` plus `@Tag("security")` and `@Tag("webservice")` for SOAP classes. New Java files carry the CARLOS copyright header (`docs/copyright-header-carlos.md`), no `@author`.
- **Commits.** Conventional Commits. No model identifier anywhere in a commit, comment or document.
- Run a single test class with `mvn -q test -Dtest=<ClassName>`.

## Review Focus

1. **A wholly unreadable page stalls a sync client.** Cross-patient feed, every row of one page belongs to a locked chart: the client must still receive later readable rows. Pinned in Task 1 (`shouldReturnLaterReadableRows_whenFirstPageIsWhollyBlocked`) and used by Tasks 5–8.
2. **An integration's expired token or stale password locks the clinic out.** An expired token must not count toward the login lockout; a stale password must. (Failures from an address in `login_local_ip` are never counted: that is `LoginCheckLogin`'s existing rule, documented in Task 12.) Pinned in Task 2.
3. **A denial is swallowed into a normal-looking reply.** `LabUploadWs` and `BookingWs.bookAppointment` catch broadly and return a failure payload; a denied caller must get a fault and nothing may be written. Pinned in Tasks 4 and 10.
4. **Appointments with patient 0.** An unassigned or blocked slot has no patient; it must still be readable, bookable and editable by a caller with `_appointment`. Pinned in Tasks 9 and 10.
5. **Callers with no session, no provider or no caller identity.** SOAP has no `HttpSession`; a `Security` row may have no provider; `getLoggedInInfo()` may be null. Each must deny cleanly, never throw `NullPointerException`. Pinned in Tasks 1 and 2.

---

## File Structure

| File | Responsibility |
|---|---|
| `webserv/AbstractWs.java` (modify) | Privilege primitives every `*Ws` calls |
| `webserv/SoapPatientAccess.java` (create) | Patient-scope decision, row predicate, non-stalling page filter |
| `webserv/SoapAccountState.java` (create) | Why an authenticated account may still not use SOAP |
| `webserv/WsUtils.java` (modify) | Applies lockout and `SoapAccountState` during authentication |
| `webserv/SoapEndpointSwitchInInterceptor.java` (create) | Refuses requests to services named in `soap.endpoints.disabled` |
| `src/main/resources/spring_ws.xml`, `carlos.properties` (modify) | Wire and document the switch |
| `webserv/*Ws.java` (modify, 12 classes) | Apply spec section 4 |
| `managers/{Measurement,Allergy,Prevention,Prescription,Schedule,Document}ManagerImpl.java`, `ScheduleManager.java` (modify) | Same check inside SOAP-only methods; delete the unhardened update overload |
| `src/test/.../webserv/SoapCallerFixture.java` (create) | Test fixture: a `*Ws` instance with a chosen caller and policy |
| `src/test/.../webserv/SoapOperationAccessContractUnitTest.java` (create) | Every operation denies a caller who holds nothing |
| `docs/soap-rbac-hardening.md` (create), `docs/rest-soap-release-hardening-ledger.md` (modify) | Operator privilege map and upgrade checklist |

All Java paths are under `src/main/java/io/github/carlos_emr/carlos/`; tests mirror them under `src/test/java/io/github/carlos_emr/carlos/`.

---

### Task 1: Privilege primitives and the test fixture

**Files:**
- Modify: `webserv/AbstractWs.java`
- Create: `webserv/SoapPatientAccess.java`
- Create (test): `webserv/SoapCallerFixture.java`, `webserv/AbstractWsPrivilegeUnitTest.java`, `webserv/SoapPatientAccessUnitTest.java`
- Modify (test): `test/base/CarlosSoapTestBase.java`

**Interfaces:**
- Consumes: `SecurityInfoManager.hasPrivilege(LoggedInInfo, String, String, String)`, `hasPrivilegeReadOnly(LoggedInInfo, String, String, String)`, `isAllowedAccessToPatientRecord(LoggedInInfo, Integer)`.
- Produces, in `AbstractWs` (all `protected`):
  - `SecurityInfoManager getSecurityInfoManager()`
  - `boolean hasPrivilege(String objectName, String privilege, String demographicNo)` and `(String, String, Integer)`
  - `void requirePrivilege(String objectName, String privilege)`
  - `void requirePrivilege(String objectName, String privilege, String demographicNo)`
  - `void requirePrivilege(LoggedInInfo loggedInInfo, String objectName, String privilege)` and `(LoggedInInfo, String, String, String demographicNo)`
  - `void requirePatientAccess(String objectName, String privilege, Integer demographicNo)`
  - `<T> List<T> readableRows(String objectName, List<T> rows, Function<T, Integer> demographicNo)`
  - `<T> List<T> readablePage(Date after, boolean inclusive, int itemsToReturn, BiFunction<Date, Integer, List<T>> fetch, Predicate<T> readable, Function<T, Date> cursor)`
  - `<T> Predicate<T> patientRows(String objectName, Function<T, Integer> demographicNo)`
- Produces, in `SoapPatientAccess` (all `public static`):
  - `boolean allowed(LoggedInInfo actor, SecurityInfoManager policy, String objectName, String privilege, Integer demographicNo)`
  - `<T> Predicate<T> patientRows(LoggedInInfo actor, SecurityInfoManager policy, String objectName, Function<T, Integer> demographicNo)`
  - `<T> List<T> readablePage(Date after, boolean inclusive, int itemsToReturn, BiFunction<Date, Integer, List<T>> fetch, Predicate<T> readable, Function<T, Date> cursor)`
  - `int MAX_BLOCKED_PAGES = 20`
- Produces, for tests:
  - `SoapCallerFixture.call(T ws, LoggedInInfo caller, SecurityInfoManager policy)` returns a Mockito spy of `ws` whose `getLoggedInInfo()`, `getLoggedInProvider()` and `getLoggedInSecurity()` answer from `caller`, with `policy` set on the `securityInfoManager` field.
  - `SoapCallerFixture.denyAll()` returns a `SecurityInfoManager` mock answering `false` to `hasPrivilege` and `hasPrivilegeReadOnly` and `true` to `isAllowedAccessToPatientRecord`.
  - `SoapCallerFixture.grant(SecurityInfoManager policy, String object, String privilege)` stubs both privilege methods to `true` for that object and privilege with any patient argument.
  - `CarlosSoapTestBase.authorizeSoap(String privilege, String... objects)` returns a registered `SecurityInfoManager` mock granting those objects (global and scoped, both privilege methods) and allowing every chart.

- [ ] **Step 1: Write the failing tests**

`SoapPatientAccessUnitTest`:

```java
@Test void shouldDeny_whenPatientSpecificPrivilegeIsMissing()   // hasPrivilege(info,"_rx","r","42") false -> allowed(...) false
@Test void shouldDeny_whenChartIsLockedForCaller()              // hasPrivilege true, isAllowedAccessToPatientRecord(info,42) false -> false
@Test void shouldDeny_forNullOrNonPositivePatient()             // null, 0, -1 -> false, policy never consulted
@Test void shouldDeny_forNullCaller()                           // actor null -> false, no NullPointerException
@Test void shouldAskPolicyOncePerPatient_whenFilteringRows()    // 3 rows for patient 7, 1 for 8 -> hasPrivilegeReadOnly called once each
@Test void shouldDropRows_withoutPatient()                      // row whose demographicNo is null is not readable
@Test void shouldReturnLaterReadableRows_whenFirstPageIsWhollyBlocked()
@Test void shouldAdvancePastTimestamp_whenInclusiveFeedPageIsWhollyBlocked()
@Test void shouldReturnEmpty_afterMaxBlockedPages()
```

The page test, with the exact contract:

```java
// fetch(after, 2): page 1 = [a(t=10,p=1), b(t=20,p=1)], page 2 (after t=20) = [c(t=30,p=2)], then [].
// Patient 1 is unreadable, patient 2 readable.
List<Row> out = SoapPatientAccess.readablePage(new Date(0), false, 2, fetch, readable, Row::updated);
assertThat(out).extracting(Row::id).containsExactly("c");
assertThat(fetchCalls).containsExactly(new Date(0), new Date(20));
// inclusive=true: the second fetch asks for new Date(21), not new Date(20).
// A page with at least one readable row is returned as is, with no second fetch.
// fetch is never called more than 1 + MAX_BLOCKED_PAGES times.
```

`AbstractWsPrivilegeUnitTest` (a private `TestWs extends AbstractWs` built with `SoapCallerFixture.call`):

```java
@Test void shouldThrowSecurityException_whenPrivilegeIsMissing()
//  assertThatThrownBy(() -> ws.requirePrivilege("_lab", "w"))
//      .isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_lab)");
@Test void shouldDenyWithoutConsultingPolicy_whenCallerIsMissing()   // caller null -> SecurityException, verifyNoInteractions(policy)
@Test void shouldDeny_whenChartIsLocked()                            // requirePatientAccess("_rx","r",42) -> "missing required sec object (_rx)"
@Test void shouldKeepPatientIdOutOfMessage_whenPatientScopeDenies()  // message does not contain "42"
@Test void shouldStillDeny_whenAuditWriteFails()                     // audit collaborator throws -> SecurityException still raised
```

- [ ] **Step 2: Run to verify failure**

Run: `mvn -q test -Dtest='SoapPatientAccessUnitTest,AbstractWsPrivilegeUnitTest'`
Expected: compilation failure, `SoapPatientAccess` and `requirePrivilege` not found.

- [ ] **Step 3: Implement**

Take `AbstractWs.java` from `develop` as the starting text so the forward merge sees identical lines:
`git show origin/develop:src/main/java/io/github/carlos_emr/carlos/webserv/AbstractWs.java > src/main/java/io/github/carlos_emr/carlos/webserv/AbstractWs.java`, then add `requirePatientAccess`, `readableRows`, `readablePage` and `patientRows`, each delegating to `SoapPatientAccess`. `requirePatientAccess` denies through the same private path as `requirePrivilege` (one audit row, same message).

`SoapPatientAccess.allowed` uses `policy.hasPrivilege` (scoped) then `isAllowedAccessToPatientRecord`; `patientRows` uses `hasPrivilegeReadOnly` and memoises one decision per patient id for the life of the predicate. `readablePage`: fetch, filter, return the filtered rows if any or if the fetch was empty; otherwise set `after` to the greatest `cursor` value of the blocked page (plus one millisecond when `inclusive`) and fetch again, up to `MAX_BLOCKED_PAGES` extra fetches.

- [ ] **Step 4: Run to verify pass**

Run: `mvn -q test -Dtest='SoapPatientAccessUnitTest,AbstractWsPrivilegeUnitTest'`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add src/main/java/io/github/carlos_emr/carlos/webserv/AbstractWs.java \
        src/main/java/io/github/carlos_emr/carlos/webserv/SoapPatientAccess.java \
        src/test/java/io/github/carlos_emr/carlos/webserv/ src/test/java/io/github/carlos_emr/carlos/test/base/CarlosSoapTestBase.java
git commit -m "feat(webserv): add SOAP privilege and patient-access primitives"
```

---

### Task 2: Account state and lockout in SOAP authentication

**Files:**
- Create: `webserv/SoapAccountState.java`
- Modify: `webserv/WsUtils.java` (the body of `checkAuthenticationAndSetLoggedInInfo`, about lines 45–75)
- Create (test): `webserv/SoapAccountStateUnitTest.java`
- Modify (test): `webserv/WsUtilsAuthenticationUnitTest.java`

**Interfaces:**
- Consumes: `LoginCheckLogin.isBlock(String ip, String userName)`, `LoginCheckLogin.updateLoginList(String ip, String userName)`, `MfaManager.isOscarMfaEnabled()`, `SoapTokenService.looksLikeToken(String)`, `Security.isForcePasswordReset()`, `Security.isUsingMfa()`, `Provider.getStatus()`.
- Produces:
  - `public enum SoapAccountState.Denial { PROVIDER_MISSING, PROVIDER_INACTIVE, PASSWORD_RESET_REQUIRED, MFA_REQUIRED }`
  - `public static Optional<SoapAccountState.Denial> SoapAccountState.denialFor(Security security, Provider provider, boolean mandatoryResetEnabled, boolean mfaEnabled)`
  - `WsUtils.checkAuthenticationAndSetLoggedInInfo(HttpServletRequest, Security, String)` keeps its signature and its `boolean` result.
  - `static Supplier<LoginCheckLogin> WsUtils.lockoutFactory` (package-private, default `LoginCheckLogin::new`): the seam tests replace with a mock and restore in `@AfterEach`.

- [ ] **Step 1: Write the failing tests**

`SoapAccountStateUnitTest`:

```java
@Test void shouldDeny_whenSecurityHasNoProvider()          // provider null -> PROVIDER_MISSING
@Test void shouldDeny_whenProviderStatusIsZero()           // status "0" -> PROVIDER_INACTIVE
@Test void shouldAllow_whenProviderStatusIsNull()          // the web login treats null status as active
@Test void shouldDeny_whenForcedResetIsPending()           // forcePasswordReset TRUE, mandatoryResetEnabled true -> PASSWORD_RESET_REQUIRED
@Test void shouldAllow_whenForcedResetFlagIsNull()         // column default NULL -> empty
@Test void shouldAllow_whenMandatoryResetIsSwitchedOff()   // flag TRUE, mandatoryResetEnabled false -> empty
@Test void shouldDeny_whenAccountUsesMfa()                 // usingMfa true, mfaEnabled true -> MFA_REQUIRED
@Test void shouldAllow_whenMfaIsDisabledSystemWide()       // usingMfa true, mfaEnabled false -> empty
```

Add to `WsUtilsAuthenticationUnitTest` (register a mock `ProviderDao`; set `WsUtils.lockoutFactory = () -> lockout` with a Mockito mock `lockout`; the request's `getRemoteAddr()` is `"203.0.113.5"`, the account's user name `"alice"`):

```java
@Test void shouldRejectValidPassword_whenProviderIsInactive()      // returns false; LoggedInInfo not set on the request
@Test void shouldRejectValidToken_whenAccountUsesMfa()             // a token issued earlier stops working
@Test void shouldRejectBeforeVerifying_whenUserIsLockedOut()       // lockout.isBlock("203.0.113.5","alice") true -> false; verify(securityManager, never()).validatePassword(any(), any())
@Test void shouldCountFailure_whenPasswordIsWrong()                // verify(lockout).updateLoginList("203.0.113.5", "alice")
@Test void shouldNotCountFailure_whenTokenShapedCredentialFails()  // credential "ct1." + 43 url-safe chars, invalid -> verify(lockout, never()).updateLoginList(any(), any())
@Test void shouldNotCountFailure_whenAccountStateDenies()          // right password, inactive provider -> updateLoginList never called
@Test void shouldReturnFalse_whenRequestIsNull()                   // no NullPointerException reading the address
```

- [ ] **Step 2: Run to verify failure**

Run: `mvn -q test -Dtest='SoapAccountStateUnitTest,WsUtilsAuthenticationUnitTest'`
Expected: FAIL (class missing; inactive provider currently authenticates).

- [ ] **Step 3: Implement**

`denialFor` is a pure function with the rules in spec D7. In `WsUtils`, keep the existing expiry check, then in this order: refuse when `lockoutFactory.get().isBlock(ip, security.getUserName())`; verify token or password as today; on failure call `updateLoginList(ip, userName)` only when `!SoapTokenService.looksLikeToken(securityToken)`; on success load the provider and return `false` when `denialFor(...)` is present. `ip` is `request.getRemoteAddr()`, as in `Login2Action`. `mandatoryResetEnabled` reads `mandatory_password_reset` exactly as `Login2Action.isMandatoryPasswordResetEnabled()` does (absent means enabled). Log each account-state refusal once at WARN with the security id through `LogSafe` and the `Denial` name, and add a `LogAction` row with action `ws.accountDenied`; neither names the provider or carries the credential.

- [ ] **Step 4: Run to verify pass**

Run: `mvn -q test -Dtest='SoapAccountStateUnitTest,WsUtilsAuthenticationUnitTest,SoapToken*'`
Expected: PASS, including the existing token tests.

- [ ] **Step 5: Commit**

```bash
git add src/main/java/io/github/carlos_emr/carlos/webserv/SoapAccountState.java \
        src/main/java/io/github/carlos_emr/carlos/webserv/WsUtils.java src/test/java/io/github/carlos_emr/carlos/webserv/
git commit -m "fix(webserv): refuse inactive, locked, MFA and forced-reset accounts on SOAP"
```

---

### Task 3: Configuration switch for unused SOAP services

**Files:**
- Create: `webserv/SoapEndpointSwitchInInterceptor.java`
- Modify: `src/main/resources/spring_ws.xml` (bean near line 94; every `<jaxws:endpoint>`)
- Modify: `src/main/resources/carlos.properties` (next to `soap.token.ttl.minutes`)
- Create (test): `webserv/SoapEndpointSwitchInInterceptorUnitTest.java`
- Modify (test): `webserv/AuthenticationInterceptorWiringUnitTest.java`

**Interfaces:**
- Consumes: the pattern of `webserv/LoopbackOnlyInInterceptor` (`AbstractPhaseInterceptor<Message>` at `Phase.RECEIVE`, request from `AbstractHTTPDestination.HTTP_REQUEST`, `Fault.setStatusCode`).
- Produces:
  - Property `soap.endpoints.disabled`: comma-separated service names, case-insensitive, surrounding spaces ignored; `*` means all; default empty.
  - Bean id `soapEndpointSwitchInInterceptor`.
  - `static boolean SoapEndpointSwitchInInterceptor.isDisabled(String configured, String pathInfo)`.

- [ ] **Step 1: Write the failing tests**

```java
// SoapEndpointSwitchInInterceptorUnitTest
@Test void shouldAllowEveryService_whenPropertyIsEmptyOrMissing()   // isDisabled(null, "/LabUploadService") false; isDisabled("", ...) false
@Test void shouldRefuseNamedService_whenListed()                    // isDisabled("LabUploadService, BookingService", "/BookingService") true
@Test void shouldMatchCaseInsensitively_forServiceName()            // "labuploadservice" disables "/LabUploadService"
@Test void shouldRefuseEveryService_whenWildcardIsSet()             // "*" disables "/LoginService" too
@Test void shouldNotMatchPartialNames_forSimilarServices()          // "Service" does not disable "/ScheduleService"
@Test void shouldAnswer404Fault_whenServiceIsDisabled()             // handleMessage throws Fault with getStatusCode() == 404
@Test void shouldRefuseWsdlRequest_whenServiceIsDisabled()          // GET with query "wsdl" is refused as well

// AuthenticationInterceptorWiringUnitTest, against the real spring_ws.xml
@Test void shouldListEndpointSwitchFirst_forEveryEndpoint()
@Test void shouldKeepAuthentication_forEveryServiceExceptLoginAndSystemInfo()
```

- [ ] **Step 2: Run to verify failure**

Run: `mvn -q test -Dtest='SoapEndpointSwitchInInterceptorUnitTest,AuthenticationInterceptorWiringUnitTest'`
Expected: FAIL (class and bean missing).

- [ ] **Step 3: Implement**

The interceptor reads the property through `CarlosProperties.getInstance()` on each request and compares the last segment of `HttpServletRequest.getPathInfo()`. In `spring_ws.xml`, declare the bean and put `<ref bean="soapEndpointSwitchInInterceptor"/>` as the first in-interceptor of all fourteen endpoints, adding a `<jaxws:inInterceptors>` block to `LoginService`. In `carlos.properties` add the key commented out, with one line saying what it does and the list of service names.

- [ ] **Step 4: Run to verify pass**

Run: `mvn -q test -Dtest='SoapEndpointSwitchInInterceptorUnitTest,AuthenticationInterceptorWiringUnitTest,PublishedWsdlContractUnitTest'`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add src/main/java/io/github/carlos_emr/carlos/webserv/SoapEndpointSwitchInInterceptor.java \
        src/main/resources/spring_ws.xml src/main/resources/carlos.properties src/test/java/io/github/carlos_emr/carlos/webserv/
git commit -m "feat(webserv): allow disabling unused SOAP services by configuration"
```

---

### Task 4: Contract test, and LabUploadWs as its first subject

**Files:**
- Create (test): `webserv/SoapOperationAccessContractUnitTest.java`
- Modify: `webserv/LabUploadWs.java` (the nine operations at lines 76–265)
- Create (test): `webserv/LabUploadWsSecurityUnitTest.java`
- Modify (test): `webserv/LabUploadWsEndpointTest.java`, `webserv/LabUploadWsRegressionTest.java`

**Interfaces:**
- Consumes: Task 1's `AbstractWs.requirePrivilege(String, String)`, `SoapCallerFixture`, `CarlosSoapTestBase.authorizeSoap`.
- Produces, in the contract test:
  - `static final List<Class<? extends AbstractWs>> IN_SCOPE` (this task: `LabUploadWs.class` only; Tasks 5–11 append their classes).
  - `static final Map<String, String> EXEMPT_OPERATIONS`, keyed `"<SimpleClassName>.<method>"` with the reason as value (empty until Task 11).
  - `@ParameterizedTest void shouldDenyBeforeTouchingDependencies_whenCallerHoldsNothing(Class<? extends AbstractWs> ws, Method operation)`.

- [ ] **Step 1: Write the failing tests**

The contract test, for every public method declared on each `IN_SCOPE` class that is not a setter and not in `EXEMPT_OPERATIONS`: instantiate the class; set a Mockito mock on every `@Autowired` field; wrap it with `SoapCallerFixture.call(ws, caller, SoapCallerFixture.denyAll())`; invoke with default arguments (`null`, `0`, `false`; a no-argument instance for transfer-object parameters); then

```java
assertThat(thrown).isInstanceOf(SecurityException.class);
assertThat(thrown.getMessage()).matches("missing required sec object \\(_[A-Za-z.]+\\)");
for (Object dependency : injectedMocks) {
    assertThat(mockingDetails(dependency).getInvocations())
            .as("%s.%s reached %s before its privilege check", ws.getSimpleName(), operation.getName(), dependency)
            .isEmpty();
}
```

`LabUploadWsSecurityUnitTest`:

```java
@ParameterizedTest @ValueSource(strings = {"uploadCLS","uploadCML","uploadLifelabs","uploadExcelleris","uploadIHA","uploadGammaDynacare","uploadCDL"})
void shouldRequireLabWrite_forHl7Upload(String operation)
//  caller granted only "_edoc" w -> SecurityException "missing required sec object (_lab)"; result is not a {"success":0} string
@ParameterizedTest @ValueSource(strings = {"uploadPDF","uploadDocumentReference"})
void shouldRequireDocumentWrite_forDocumentUpload(String operation)
//  caller granted only "_lab" w -> SecurityException "missing required sec object (_edoc)"
@Test void shouldWriteNoFile_whenUploadIsDenied()   // the incoming-document directory (a @TempDir) stays empty
@Test void shouldProceed_whenCallerHoldsLabAndDocumentWrite()
```

- [ ] **Step 2: Run to verify failure**

Run: `mvn -q test -Dtest='SoapOperationAccessContractUnitTest,LabUploadWsSecurityUnitTest'`
Expected: FAIL for all nine operations (no `SecurityException`).

- [ ] **Step 3: Implement**

First statement of each of the seven HL7 operations: `requirePrivilege("_lab", "w");`. First two statements of `uploadPDF` and `uploadDocumentReference`: `requirePrivilege("_lab", "w"); requirePrivilege("_edoc", "w");`. All above the existing `try`.

- [ ] **Step 4: Update the existing endpoint tests and run**

In `LabUploadWsEndpointTest` and `LabUploadWsRegressionTest` setup: `injectDependency(ws, "securityInfoManager", authorizeSoap("w", "_lab", "_edoc"));`.

Run: `mvn -q test -Dtest='SoapOperationAccessContractUnitTest,LabUploadWs*'`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add src/main/java/io/github/carlos_emr/carlos/webserv/LabUploadWs.java src/test/java/io/github/carlos_emr/carlos/webserv/
git commit -m "fix(webserv): require _lab and _edoc write for SOAP lab uploads"
```

---

### Task 5: MeasurementWs and MeasurementManagerImpl

**Files:**
- Modify: `webserv/MeasurementWs.java` (lines 65–105), `managers/MeasurementManagerImpl.java`
- Create (test): `webserv/MeasurementWsSecurityUnitTest.java`
- Modify (test): `webserv/SoapOperationAccessContractUnitTest.java` (`IN_SCOPE`), `webserv/MeasurementWsEndpointTest.java`, `managers/MeasurementManagerUnitTest.java`

**Interfaces:**
- Consumes: Task 1's `requirePrivilege`, `requirePatientAccess`, `readablePage`, `patientRows`.
- Produces: `MeasurementManagerImpl` gains a `SecurityInfoManager` dependency and a private `requireMeasurementPrivilege(LoggedInInfo loggedInInfo, String privilege)` throwing `SecurityException("missing required sec object (_measurement)")`.

- [ ] **Step 1: Write the failing tests**

Add `MeasurementWs.class` to `IN_SCOPE`. `MeasurementWsSecurityUnitTest`:

```java
@Test void shouldDeny_whenMeasurementBelongsToLockedChart()        // getMeasurement(5): record for patient 42, chart locked -> SecurityException; no transfer returned
@Test void shouldReturnNull_whenMeasurementDoesNotExist()          // unchanged legacy answer, after the global check
@Test void shouldRequireWriteOnPatient_beforeAddingMeasurement()   // "_measurement" w granted globally, denied for "42" -> SecurityException; verify(manager, never()).addMeasurement(any(), any())
@Test void shouldReturnEmpty_whenFeedPatientIdIsNull()             // ...ByProgramProviderDemographicDate(1,"9",null,cal,10) -> empty array, manager not called
@Test void shouldDeny_whenSinglePatientFeedNamesLockedChart()      // getMeasurementsByDemographicIdAfter(cal, 42)
@Test void shouldOmitUnreadableRows_fromCreatedAfterFeed()         // rows for patients 1 (unreadable) and 2 -> only patient 2
@Test void shouldContinuePastBlockedPage_inCreatedAfterFeed()      // first manager page all patient 1, second has patient 2 -> patient 2 returned
```

In `MeasurementManagerUnitTest`, a `@Nested class SoapAccess`:

```java
@Test void shouldThrow_whenReadPrivilegeIsMissing()    // each of getCreatedAfterDate, getMeasurement, getMeasurementsByProgramProviderDemographicDate, getMeasurementByDemographicIdAfter; DAO never called
@Test void shouldThrow_whenWritePrivilegeIsMissing()   // addMeasurement; DAO never called
```

- [ ] **Step 2: Run to verify failure**

Run: `mvn -q test -Dtest='SoapOperationAccessContractUnitTest,MeasurementWsSecurityUnitTest,MeasurementManagerUnitTest'`
Expected: FAIL.

- [ ] **Step 3: Implement**

Apply the MeasurementWs rows of spec section 4. The created-after feed passes `(after, n) -> measurementManager.getCreatedAfterDate(info, after, n)` to `readablePage` with `inclusive = false` and the measurement's create date as cursor (the column `MeasurementDaoImpl.findByCreateDate` orders by). In the manager, call `requireMeasurementPrivilege(loggedInInfo, "r")` first in the four read methods and `requireMeasurementPrivilege(loggedInInfo, "w")` first in `addMeasurement`; existing tests of those methods get a granting `SecurityInfoManager` mock.

- [ ] **Step 4: Run to verify pass**

In `MeasurementWsEndpointTest` setup: `injectDependency(ws, "securityInfoManager", authorizeSoap("r", "_measurement"));` plus `"w"` where the test adds a measurement.

Run: `mvn -q test -Dtest='SoapOperationAccessContractUnitTest,MeasurementWs*,MeasurementManagerUnitTest'`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add src/main/java/io/github/carlos_emr/carlos/webserv/MeasurementWs.java \
        src/main/java/io/github/carlos_emr/carlos/managers/MeasurementManagerImpl.java src/test/java/io/github/carlos_emr/carlos/
git commit -m "fix(webserv): enforce _measurement privilege and chart access on MeasurementWs"
```

---

### Task 6: AllergyWs and PreventionWs with their managers

**Files:**
- Modify: `webserv/AllergyWs.java` (63–90), `webserv/PreventionWs.java` (67–105), `managers/AllergyManagerImpl.java` (about 94–133), `managers/PreventionManagerImpl.java` (about 218–228 and the sync methods)
- Create (test): `webserv/AllergyWsSecurityUnitTest.java`, `webserv/PreventionWsSecurityUnitTest.java`
- Modify (test): contract `IN_SCOPE`, `webserv/AllergyWsEndpointTest.java`, `webserv/PreventionWsEndpointTest.java`, `managers/AllergyManagerUnitTest.java`, `managers/PreventionManagerUnitTest.java`

**Interfaces:**
- Consumes: Task 1 primitives.
- Produces: private `AllergyManagerImpl.requireAllergyReadPrivilege(LoggedInInfo)` (the name `develop` uses) and private `PreventionManagerImpl.requirePreventionReadPrivilege(LoggedInInfo)`, each throwing the paren-form `SecurityException` for its object.

- [ ] **Step 1: Write the failing tests**

Add both classes to `IN_SCOPE`. In each `*WsSecurityUnitTest`, the same five cases as Task 5 minus the write case, with `_allergy` / `_prevention` and these names:

```java
@Test void shouldDeny_whenRecordBelongsToLockedChart()
@Test void shouldReturnEmpty_whenFeedPatientIdIsNull()
@Test void shouldDeny_whenSinglePatientFeedNamesLockedChart()
@Test void shouldOmitUnreadableRows_fromUpdatedAfterFeed()
@Test void shouldContinuePastBlockedPage_inUpdatedAfterFeed()
```

`PreventionWsSecurityUnitTest` adds:

```java
@Test void shouldNotLoadExtensions_whenPreventionIsDenied()   // verify(preventionManager, never()).getPreventionExtByPrevention(any(), any())
```

Manager tests, a `@Nested class SoapAccess` in each: `shouldThrow_whenReadPrivilegeIsMissing` over `getAllergy`, `getUpdatedAfterDate`, `getByDemographicIdUpdatedAfterDate`, `getAllergiesByProgramProviderDemographicDate`; and over `getPrevention`, `getUpdatedAfterDate`, `getByDemographicIdUpdatedAfterDate`, `getPreventionsByProgramProviderDemographicDate`, `getPreventionExtByPrevention`; DAO never called.

- [ ] **Step 2: Run to verify failure**

Run: `mvn -q test -Dtest='SoapOperationAccessContractUnitTest,AllergyWsSecurityUnitTest,PreventionWsSecurityUnitTest,AllergyManagerUnitTest,PreventionManagerUnitTest'`
Expected: FAIL.

- [ ] **Step 3: Implement**

Apply the AllergyWs and PreventionWs rows of spec section 4. The allergy feed is inclusive (`AllergyDaoImpl.findByUpdateDate` uses `>=`), so `readablePage(..., inclusive = true, ...)`; the prevention feed is exclusive. Cursor is the last-update date each DAO orders by.

- [ ] **Step 4: Run to verify pass**

Endpoint test setups: `authorizeSoap("r", "_allergy")` and `authorizeSoap("r", "_prevention")`.

Run: `mvn -q test -Dtest='SoapOperationAccessContractUnitTest,AllergyWs*,PreventionWs*,AllergyManagerUnitTest,PreventionManagerUnitTest'`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add src/main/java/io/github/carlos_emr/carlos/webserv/AllergyWs.java src/main/java/io/github/carlos_emr/carlos/webserv/PreventionWs.java \
        src/main/java/io/github/carlos_emr/carlos/managers/AllergyManagerImpl.java \
        src/main/java/io/github/carlos_emr/carlos/managers/PreventionManagerImpl.java src/test/java/io/github/carlos_emr/carlos/
git commit -m "fix(webserv): enforce _allergy and _prevention privilege and chart access on SOAP"
```

---

### Task 7: PrescriptionWs

**Files:**
- Modify: `webserv/PrescriptionWs.java` (55–90), `managers/PrescriptionManagerImpl.java` (three sync methods only)
- Create (test): `webserv/PrescriptionWsSecurityUnitTest.java`
- Modify (test): contract `IN_SCOPE`, `webserv/PrescriptionWsEndpointTest.java`, `managers/PrescriptionManagerUnitTest.java`

**Interfaces:**
- Consumes: Task 1 primitives.
- Produces: private `PrescriptionManagerImpl.requireRxReadPrivilege(LoggedInInfo)` used by `getPrescriptionUpdatedAfterDate`, `getPrescriptionByDemographicIdUpdatedAfterDate` and `getPrescriptionsByProgramProviderDemographicDate`. `getPrescription` and `getDrugsByScriptNo` are **not** changed in the manager: `RxWebService` (line 1137) and `RxRePrescribe2Action` (line 443) call them and apply their own patient check afterwards.

- [ ] **Step 1: Write the failing tests**

Add `PrescriptionWs.class` to `IN_SCOPE`. `PrescriptionWsSecurityUnitTest`: the five read cases of Task 6 with `_rx`, plus

```java
@Test void shouldNotLoadDrugs_whenPrescriptionIsDenied()   // verify(prescriptionManager, never()).getDrugsByScriptNo(any(), any(), any())
@Test void shouldLoadDrugsOnlyForReadableRows_inFeed()     // feed of scripts for patients 1 (blocked) and 2 -> getDrugsByScriptNo called for patient 2's script only
```

`PrescriptionManagerUnitTest`, `@Nested class SoapAccess`: `shouldThrow_whenReadPrivilegeIsMissing` over the three sync methods; `shouldLeaveSharedReadsUnchanged_forWebCallers` asserts `getPrescription` consults no `SecurityInfoManager`.

- [ ] **Step 2: Run to verify failure**

Run: `mvn -q test -Dtest='SoapOperationAccessContractUnitTest,PrescriptionWsSecurityUnitTest,PrescriptionManagerUnitTest'`
Expected: FAIL.

- [ ] **Step 3: Implement**

Apply the PrescriptionWs rows of spec section 4. Filter prescriptions first, then build transfers from the filtered list so drug rows are fetched only for readable scripts. Feed is exclusive; cursor is the prescription's last-update date.

- [ ] **Step 4: Run to verify pass**

Endpoint test setup: `authorizeSoap("r", "_rx")`.

Run: `mvn -q test -Dtest='SoapOperationAccessContractUnitTest,PrescriptionWs*,PrescriptionManagerUnitTest,RxWebService*'`
Expected: PASS, REST prescription tests included.

- [ ] **Step 5: Commit**

```bash
git add src/main/java/io/github/carlos_emr/carlos/webserv/PrescriptionWs.java \
        src/main/java/io/github/carlos_emr/carlos/managers/PrescriptionManagerImpl.java src/test/java/io/github/carlos_emr/carlos/
git commit -m "fix(webserv): enforce _rx privilege and chart access on PrescriptionWs"
```

---

### Task 8: DocumentWs

**Files:**
- Modify: `webserv/DocumentWs.java` (66–110), `managers/DocumentManagerImpl.java` (`getDocumentsByDemographicIdUpdateAfterDate` only)
- Create (test): `webserv/DocumentWsSecurityUnitTest.java`
- Modify (test): contract `IN_SCOPE`, `webserv/DocumentWsEndpointTest.java`, `webserv/DocumentListContentEndpointTest.java`

**Interfaces:**
- Consumes: Task 1 primitives; `IncomingDocumentCapacityResponse.requireStoredDocumentReadAccess(SecurityInfoManager, LoggedInInfo, int documentNo)` and `requireStoredDocumentListReadAccess(SecurityInfoManager, LoggedInInfo, int documentNo)`, both throwing `SecurityException`.
- Produces: nothing later tasks use.

- [ ] **Step 1: Write the failing tests**

Add `DocumentWs.class` to `IN_SCOPE`. `DocumentWsSecurityUnitTest` (static-mock `IncomingDocumentCapacityResponse`, closed in `@AfterEach`):

```java
@Test void shouldCheckStoredDocumentAccess_beforeReadingContent()
//  requireStoredDocumentReadAccess throws -> SecurityException propagates;
//  verify(documentManager, never()).getDocument(any(), any()); no file content read
@Test void shouldDeny_whenDocumentIdIsNull()                   // SecurityException, not NullPointerException
@Test void shouldOmitDocuments_failingListReadAccess()         // feed of docs 1,2,3; list check throws for 2 -> transfers for 1 and 3
@Test void shouldContinuePastBlockedPage_inUpdateAfterFeed()
@Test void shouldDeny_whenSinglePatientFeedNamesLockedChart()  // getDocumentsByDemographicIdAfter(cal, 42)
@Test void shouldReturnEmpty_whenFeedPatientIdIsNull()
```

- [ ] **Step 2: Run to verify failure**

Run: `mvn -q test -Dtest='SoapOperationAccessContractUnitTest,DocumentWsSecurityUnitTest'`
Expected: FAIL.

- [ ] **Step 3: Implement**

Apply the DocumentWs rows of spec section 4. The row predicate for feeds calls `requireStoredDocumentListReadAccess` and treats `SecurityException` as "not readable". `getDocumentsUpdateAfterDate` uses `readablePage` (exclusive; cursor is the column `DocumentDaoImpl.findByUpdateDate` orders by). Add the global `_edoc r` check `DocumentManagerImpl.getDocumentsByDemographicIdUpdateAfterDate` lacks, in the same form its sibling methods use.

- [ ] **Step 4: Run to verify pass**

Endpoint test setups: `authorizeSoap("r", "_edoc")`, with `IncomingDocumentCapacityResponse` access stubbed to pass.

Run: `mvn -q test -Dtest='SoapOperationAccessContractUnitTest,DocumentWs*,DocumentListContentEndpointTest'`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add src/main/java/io/github/carlos_emr/carlos/webserv/DocumentWs.java \
        src/main/java/io/github/carlos_emr/carlos/managers/DocumentManagerImpl.java src/test/java/io/github/carlos_emr/carlos/
git commit -m "fix(webserv): apply stored-document access rules to DocumentWs"
```

---

### Task 9: Schedule writes through the hardened path

**Files:**
- Modify: `webserv/ScheduleWs.java` (`addAppointment` 130–135, `updateAppointment` 137–144)
- Modify: `managers/ScheduleManager.java` (remove line 89), `managers/ScheduleManagerImpl.java` (remove the 2-argument `updateAppointment` at about line 260; guard `addAppointment(LoggedInInfo, Security, Appointment)`)
- Create (test): `webserv/ScheduleWsWriteSecurityUnitTest.java`
- Modify (test): `managers/ScheduleManagerUnitTest.java`, `webserv/ScheduleWsEndpointTest.java`

**Interfaces:**
- Consumes: `ScheduleManager.updateAppointment(LoggedInInfo, Integer appointmentId, String expectedVersion, ScheduleManager.AppointmentUpdateAction auditAction, Consumer<Appointment> edit)`; `AppointmentPatientAccess.require(LoggedInInfo, SecurityInfoManager, int patient, String right)` (patient 0 passes; throws `jakarta.ws.rs.ForbiddenException`).
- Produces: `ScheduleManager.updateAppointment(LoggedInInfo, Appointment)` no longer exists. `ScheduleWs` has `private <R> R asSoapDenial(Supplier<R> call)`, which runs `call` and turns a `jakarta.ws.rs.ForbiddenException` from the appointment helpers into `SecurityException("missing required sec object (_appointment)")`; Task 10 reuses it.

- [ ] **Step 1: Write the failing tests**

`ScheduleWsWriteSecurityUnitTest`:

```java
@Test void shouldUpdateThroughHardenedOverload_forSoapUpdate()
//  verify(scheduleManager).updateAppointment(eq(info), eq(77), isNull(), eq(AppointmentUpdateAction.UPDATE), any());
//  the captured Consumer applied to an Appointment copies the transfer's fields and sets lastUpdateUser to the caller
@Test void shouldTranslateForbidden_whenManagerRefusesPatient()   // manager throws ForbiddenException -> SecurityException "missing required sec object (_appointment)"
@Test void shouldRequireWriteOnPatient_beforeAddingAppointment()  // transfer for patient 42, scoped "w" denied -> SecurityException; addAppointment never called
@Test void shouldAllowAdd_forUnassignedSlot()                     // transfer with demographicNo 0 and global "w" -> manager called
@Test void shouldRejectUpdate_whenAppointmentIdIsNull()           // global "w" granted, transfer without id -> IllegalArgumentException("Appointment id is required"); manager never called
```

`ScheduleManagerUnitTest`, `@Nested class SoapWrites`:

```java
@Test void shouldRefuseUpdate_whenEditMovesAppointmentToLockedChart()   // edit sets demographicNo 42 (locked) -> ForbiddenException; row not saved
@Test void shouldRefuseAdd_whenWritePrivilegeIsMissing()                // addAppointment(info, security, appt) -> SecurityException; DAO never called
@Test void shouldExposeNoUnhardenedUpdate_forTypeContract()
//  assertThat(ScheduleManager.class.getMethods()).noneMatch(m -> m.getName().equals("updateAppointment")
//      && Arrays.equals(m.getParameterTypes(), new Class<?>[]{LoggedInInfo.class, Appointment.class}));
```

- [ ] **Step 2: Run to verify failure**

Run: `mvn -q test -Dtest='ScheduleWsWriteSecurityUnitTest,ScheduleManagerUnitTest'`
Expected: FAIL.

- [ ] **Step 3: Implement**

`ScheduleWs.updateAppointment`: `requirePrivilege("_appointment", "w")`, then (after rejecting a null id) one call to the hardened overload with `expectedVersion = null`, `ScheduleManager.AppointmentUpdateAction.UPDATE`, and an edit that does what lines 140–141 do today. `addAppointment`: global check, then patient check on the transfer's demographic number unless it is 0. Delete the 2-argument overload from interface and implementation (its only caller was `ScheduleWs` line 143). In `ScheduleManagerImpl.addAppointment(LoggedInInfo, Security, Appointment)`, whose only callers are `ScheduleWs` and `BookingWs`, require `_appointment w` and `AppointmentPatientAccess.require(..., "w")` first.

- [ ] **Step 4: Run to verify pass**

Run: `mvn -q test -Dtest='ScheduleWsWriteSecurityUnitTest,ScheduleManagerUnitTest,ScheduleWsEndpointTest,ScheduleService*'`
Expected: PASS (`ScheduleWsEndpointTest` setup gets `authorizeSoap("w", "_appointment")`).

- [ ] **Step 5: Commit**

```bash
git add src/main/java/io/github/carlos_emr/carlos/webserv/ScheduleWs.java src/main/java/io/github/carlos_emr/carlos/managers/ScheduleManager.java \
        src/main/java/io/github/carlos_emr/carlos/managers/ScheduleManagerImpl.java src/test/java/io/github/carlos_emr/carlos/
git commit -m "fix(webserv): route SOAP appointment writes through the hardened manager path"
```

---

### Task 10: Schedule reads, sync feeds and BookingWs

**Files:**
- Modify: `webserv/ScheduleWs.java` (every read operation, lines 69–240), `webserv/BookingWs.java` (87–215)
- Modify: `managers/ScheduleManagerImpl.java` (`currentUpdates` ~579, `archiveUpdates` ~604, `filteredUpdates` ~617, and the four sync entry points at ~244, ~395, ~414, ~573–612)
- Create (test): `webserv/ScheduleWsReadSecurityUnitTest.java`, `webserv/BookingWsSecurityUnitTest.java`
- Modify (test): contract `IN_SCOPE` (`ScheduleWs`, `BookingWs`), `managers/ScheduleManagerUnitTest.java`, `webserv/ScheduleSyncEndpointTest.java`, `webserv/ScheduleLegacySyncEndpointTest.java`, `webserv/ScheduleWsEndpointTest.java`, `webserv/BookingWsEndpointTest.java`

**Interfaces:**
- Consumes: Task 1 primitives; Task 9's `asSoapDenial(Supplier<R>)`; `AppointmentPatientAccess.readable(LoggedInInfo, SecurityInfoManager, List<T>, ToIntFunction<T>)`; `AppointmentUpdatePages.Source<T>(fetch, filter, updated, identity)`; `SecurityInfoManager.getReadableDemographicIds(LoggedInInfo, Collection<Integer>)`.
- Produces: private `<T> Function<List<T>, List<T>> ScheduleManagerImpl.patientReadable(LoggedInInfo actor, ToIntFunction<T> patientId)`, which the three `Source` factories compose into their `filter` argument (it must return a sub-list of the same row objects in the same order: `AppointmentUpdatePages.read` rejects anything else); `archiveUpdates` and `filteredUpdates` gain a `LoggedInInfo actor` parameter.

- [ ] **Step 1: Write the failing tests**

Add both classes to `IN_SCOPE`. `ScheduleWsReadSecurityUnitTest`:

```java
@Test void shouldDeny_whenAppointmentBelongsToLockedChart()        // getAppointment2(5, true)
@Test void shouldReturnAppointment_forUnassignedSlot()             // demographicNo 0 -> returned with only global "r"
@Test void shouldOmitLockedPatients_fromProviderDayList()          // getAppointmentsForProvider2: patients 0, 1 (locked), 2 -> 0 and 2
@Test void shouldOmitLockedPatients_fromDateRangeList()
@Test void shouldDeny_whenPatientListNamesLockedChart()            // getAppointmentsForPatient2(42, 0, 10, true); manager never called
@Test void shouldReturnOnlyReadablePatientIds_forProgramProvider() // getAllDemographicIdByProgramProvider -> locked id absent
@Test void shouldRequireAppointmentRead_forTimeZoneProbe()         // testTimeZone_1492_05_12_18_26_32(true) with deny-all -> SecurityException
```

`ScheduleManagerUnitTest`, `@Nested class SoapSyncAccess`:

```java
@Test void shouldThrow_whenAppointmentReadIsMissing()              // each sync entry point; DAO never called
@Test void shouldSkipLockedPatients_inUpdatedAfterFeed()
@Test void shouldSkipLockedPatients_inArchiveFeed()
@Test void shouldKeepPaging_whenWholePageIsLocked()                // limit 2, first two rows locked, third readable -> third row returned
@Test void shouldApplyChartLockout_whenCallerHoldsConsentBypass()  // "_appointment.UpdatedAfterDate" x granted: consent filter skipped, locked chart still omitted
@Test void shouldStillServeNullCaller_forDayAppointments()         // getDayAppointments(null, "9", date) returns the DAO rows, as ExistingAppointmentFilter needs
```

`BookingWsSecurityUnitTest`:

```java
@Test void shouldRequireAppointmentWrite_beforeDecryptingSlot()    // deny-all -> SecurityException; verifyNoInteractions(appointmentSearchManager)
@Test void shouldFault_whenSlotPatientIsLocked()                   // not swallowed into a failed AppointmentConfirmationTransfer; addAppointment never called
@Test void shouldDeny_whenSearchNamesLockedChart()                 // findAppointment(42, "type", cal)
@Test void shouldDeny_whenExternalTypesNameLockedChart()           // getExternalAppointmentTypes(42)
```

- [ ] **Step 2: Run to verify failure**

Run: `mvn -q test -Dtest='SoapOperationAccessContractUnitTest,ScheduleWsReadSecurityUnitTest,BookingWsSecurityUnitTest,ScheduleManagerUnitTest'`
Expected: FAIL.

- [ ] **Step 3: Implement**

Apply the ScheduleWs and BookingWs rows of spec section 4. List reads pass the manager's result through `AppointmentPatientAccess.readable(..., a -> a.getDemographicNo())`, inside `asSoapDenial`. `getDayAppointments`, `getAppointment`, `getAppointmentsForPatient` and `getAppointmentsForDateRangeAndProvider` stay unguarded in the manager (`ExistingAppointmentFilter` line 56 calls `getDayAppointments(null, …)`). In the manager's sync entry points, require `_appointment r` first, and compose `patientReadable(actor, …)` after the existing consent filter in all three `Source` factories; `AppointmentUpdatePages.read` already keeps fetching batches until it has enough readable rows. In `BookingWs.bookAppointment`, the global check goes above the `try`; the patient check follows `decryptTimeSlot`; add `catch (SecurityException e) { throw e; }` ahead of any broader catch.

- [ ] **Step 4: Run to verify pass**

Endpoint test setups: `authorizeSoap("r", "_appointment")`, plus `"w"` where a test books or edits.

Run: `mvn -q test -Dtest='SoapOperationAccessContractUnitTest,ScheduleWs*,ScheduleSync*,ScheduleLegacySync*,BookingWs*,ScheduleManagerUnitTest'`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add src/main/java/io/github/carlos_emr/carlos/webserv/ScheduleWs.java src/main/java/io/github/carlos_emr/carlos/webserv/BookingWs.java \
        src/main/java/io/github/carlos_emr/carlos/managers/ScheduleManagerImpl.java src/test/java/io/github/carlos_emr/carlos/
git commit -m "fix(webserv): enforce _appointment privilege and chart access on schedule and booking reads"
```

---

### Task 11: Directory services, DemographicWs, and closing the contract

**Files:**
- Modify: `webserv/ProgramWs.java` (53–70), `webserv/FacilityWs.java` (54–70), `webserv/ProviderWs.java` (53–80), `webserv/DemographicWs.java` (68–160)
- Create (test): `webserv/DirectoryWsSecurityUnitTest.java`, `webserv/DemographicWsSecurityUnitTest.java`
- Modify (test): `webserv/SoapOperationAccessContractUnitTest.java`, and the `ProgramWs`, `FacilityWs`, `ProviderWs`, `DemographicWs` endpoint tests

**Interfaces:**
- Consumes: Task 1 primitives; `ProgramManager2.getProgramDomain(LoggedInInfo, String providerNo)` returning `List<ProgramProvider>`; `SecurityInfoManager.getReadableDemographicIds`.
- Produces: the contract test's final form: `IN_SCOPE` holds the twelve authenticated services, and a discovery test fails when a class under `io.github.carlos_emr.carlos.webserv` annotated `@WebService` is neither in `IN_SCOPE` nor in `OUT_OF_SCOPE_SERVICES` (`SystemInfoWs`: loopback only; `LoginWs`: the unauthenticated entry point).

- [ ] **Step 1: Write the failing tests**

Add the four classes to `IN_SCOPE`; set

```java
static final Map<String, String> EXEMPT_OPERATIONS = Map.of(
        "ProviderWs.getProviders", "AUTH-HIGH-14",
        "ProviderWs.getProviders2", "AUTH-HIGH-14",
        "DemographicWs.getConsentedDemographicIdsAfter", "already gated by _demographic r before this plan");
```

and add to the contract test:

```java
@Test void shouldClassifyEveryWebService_forDiscoveryContract()   // classpath scan of the webserv package as described above
@Test void shouldNameAFinding_forEveryExemptOperation()           // every value is non-blank; every key resolves to a real method
```

`DirectoryWsSecurityUnitTest`:

```java
@Test void shouldLimitProgramsToCallerDomain_withoutAdminRead()   // programs 1,2,3; domain {2} -> only program 2
@Test void shouldReturnAllPrograms_withAdminRead()
@Test void shouldLimitProgramProvidersToCallerDomain_withoutAdminRead()
@Test void shouldRequireAdminRead_forEveryFacilityOperation()     // getAllFacilities(true), getDefaultFacility(), getDefaultFacilities()
@Test void shouldAllowOwnProperties_withPrefRead()                // providerNo equals the caller's
@Test void shouldRequireAdminRead_forAnotherProvidersProperties()
@Test void shouldRequireAdminRead_whenProviderNoIsNull()          // null is not "self"
```

`DemographicWsSecurityUnitTest`:

```java
@Test void shouldDeny_whenDemographicChartIsLocked()              // getDemographic(42), getDemographic2(42)
@Test void shouldDenyWholeBatch_whenOneIdIsUnreadable()           // getDemographics({1,42}); manager never called
@Test void shouldOmitUnreadablePatients_fromSearchResults()       // both search operations
@Test void shouldOmitUnreadablePatients_fromActiveAfterFeeds()    // getActiveDemographicsAfter and ...After2
@Test void shouldOmitUnreadableIds_fromAdmittedList()
```

- [ ] **Step 2: Run to verify failure**

Run: `mvn -q test -Dtest='SoapOperationAccessContractUnitTest,DirectoryWsSecurityUnitTest,DemographicWsSecurityUnitTest'`
Expected: FAIL.

- [ ] **Step 3: Implement**

Apply the ProgramWs, FacilityWs, ProviderWs and DemographicWs rows of spec section 4. For ProviderWs and DemographicWs, write the checks the way `develop` does (`git show origin/develop:src/main/java/io/github/carlos_emr/carlos/webserv/ProviderWs.java`, likewise `DemographicWs.java`) and replace its scoped `requirePrivilege(..., demographicId)` calls with `requirePatientAccess` so the chart lockout applies; do **not** copy develop's `@WebMethod(exclude = true)` on `getConsentedDemographicIdsAfter` (that would change the published WSDL). `getProviders` and `getProviders2` are left as they are.

- [ ] **Step 4: Prove the contract test bites, then run everything**

Temporarily delete the `requirePrivilege` line from `ProgramWs.getAllPrograms`, run `mvn -q test -Dtest=SoapOperationAccessContractUnitTest`, and confirm it fails naming `ProgramWs.getAllPrograms`. Restore the line.

Endpoint test setups: `authorizeSoap("r", "_pmm.programList", "_pmm.staffList", "_admin")`, `authorizeSoap("r", "_admin")`, `authorizeSoap("r", "_pref", "_admin")`, `authorizeSoap("r", "_demographic")`.

Run: `mvn -q test -Dtest='*Ws*Test,Soap*Test,Schedule*Test,AuthenticationInterceptorWiringUnitTest,PublishedWsdlContractUnitTest'` then `mvn -q test -Dgroups=unit`
Expected: PASS, `PublishedWsdlContractUnitTest` included and unmodified.

- [ ] **Step 5: Commit**

```bash
git add src/main/java/io/github/carlos_emr/carlos/webserv/ src/test/java/io/github/carlos_emr/carlos/webserv/
git commit -m "fix(webserv): gate SOAP directory and demographic services and close the access contract"
```

---

### Task 12: Operator documentation and release ledger

**Files:**
- Create: `docs/soap-rbac-hardening.md`
- Modify: `docs/rest-soap-release-hardening-ledger.md`, `docs/soap-token-lifecycle.md`, `CLAUDE.md` (one short section pointing at the new doc and the contract test)

**Interfaces:**
- Consumes: the access rules as implemented, the property name `soap.endpoints.disabled`, the `Denial` names from Task 2.
- Produces: the page operators read before upgrading.

- [ ] **Step 1: Check the seed facts the page will state**

Run for both provinces and record the role list per object:

```bash
for f in on bc; do for o in _lab _edoc _measurement _rx _allergy _prevention _appointment _demographic _pmm.programList _pmm.staffList _admin _pref; do
  printf '%s %-18s' "$f" "$o"
  grep -ohE "\('[A-Za-z0-9 _-]+','$o','[a-z]+'" database/mysql/migration/$f/V1.0.2__${f}_data.sql | sed -E "s/\('([^']+)','[^']+','([a-z]+)'/\1=\2/" | sort -u | tr '\n' ' '; echo
done; done
```

Expected: every object is granted to at least one role in both files. If one is not, stop: the gate would deny everyone on that province, and the rule needs the maintainer's decision.

- [ ] **Step 2: Write `docs/soap-rbac-hardening.md`**

Start from `develop`'s page (`git show origin/develop:docs/soap-rbac-hardening.md`) so the forward merge is a small diff, then make it match this release. It must contain, in this order: the privilege map (spec section 4, one row per operation); the patient-scope rule (override plus chart lockout) and what a feed does with a row the caller may not read; the account-state rules and the lockout behaviour, including that a token-shaped failure is not counted; the `soap.endpoints.disabled` reference with the fourteen service names; an **upgrade checklist** telling an operator to (a) list the accounts that call `/ws/` from the access log, (b) give each a dedicated account with no MFA and a completed first-login password change, (c) grant it a role holding only the objects its operations need, using the seed table from Step 1 to show which stock roles already qualify, (d) put a trusted integration host in `login_local_ip`, (e) disable the services nobody calls; and the two items still open (`ProviderWs.getProviders*` under AUTH-HIGH-14, and the FacilityWs directory object).

- [ ] **Step 3: Record the release decision**

In `docs/rest-soap-release-hardening-ledger.md`, add an entry stating that the wire contract is unchanged, that authorization now requires grants, and linking the new page. In `docs/soap-token-lifecycle.md`, add that a token stops working as soon as its account fails an account-state rule.

- [ ] **Step 4: Verify the documents against the code**

Run: `grep -c "requirePrivilege\|requirePatientAccess" src/main/java/io/github/carlos_emr/carlos/webserv/*Ws.java` and read each operation named in the privilege map against its source once.
Expected: no row in the map disagrees with the code; every public operation appears in the map.

- [ ] **Step 5: Commit**

```bash
git add docs/soap-rbac-hardening.md docs/rest-soap-release-hardening-ledger.md docs/soap-token-lifecycle.md CLAUDE.md
git commit -m "docs: document SOAP authorization rules and the operator upgrade checklist"
```

---

## After the last task

- Full check before the pull request: `mvn -q test -Dgroups=unit`, then the SOAP integration tier (`mvn -q test -Dtest='ScheduleLegacySyncIntegrationTest,ScheduleSyncMariaDbIntegrationTest'` where a MariaDB is available; say so in the pull request if it was not run).
- Pull request to `release/2026.08`, title `fix(webserv): enforce authorization on SOAP clinical services (AUTH-HIGH-05)`, body with `fixes #6521` and references to #4223 and #3047, listing the operator impact from the upgrade checklist, and noting for the forward merge that `develop` carries PR #2981 in the same files and the release-line text supersedes it.
- Not in this plan: `ProviderWs.getProviders*` (AUTH-HIGH-14), a dedicated directory security object, enforcing the PIN lockset on SOAP.
