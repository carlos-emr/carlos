# AspectJ Weaver Removal Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Remove `org.aspectj:aspectjweaver` 1.9.25.1 from CARLOS (EPL-2.0 without the Secondary
License notice) by rewriting its two `@Aspect` classes as Spring advisors, with the same methods
advised exactly once per call, the same position in the advice chain, a refused start-up instead
of a silently missing advice, and a build that refuses AspectJ in any scope.

**Architecture:** One abstract base class, `config.InfrastructureMethodAdvisor`, is a Spring
`StaticMethodMatcherPointcutAdvisor` that is also its own `MethodInterceptor`. Its order and advice
are fixed in code, its method matcher reproduces `execution(public * <type>.*(..))` as Spring
applies it, and at start-up it refuses a context where it would be applied zero times or twice.
`WebServiceLoggingAdvice` and `CdsFreshAuthorizationReadAspect` keep their names and paths and
extend it with the infrastructure role, so the auto-proxy creator that `<tx:annotation-driven>` and
`@EnableTransactionManagement` already register applies them. The six AspectJ auto-proxy
declarations and the dependency then go. Equivalence is proven by an oracle test that evaluates
the real AspectJ pointcuts over every compiled main class while the jar is still present.

**Tech Stack:** Java 25, Spring Framework 7.0.11 (`spring-aop`, `spring-beans`), JUnit 5,
AssertJ, Mockito, Maven enforcer `bannedDependencies`, `dependency-lock-maven-plugin`, Python 3
(WAR check).

**Spec:** Issue [#7435](https://github.com/carlos-emr/carlos/issues/7435). Its findings 2 to 5 are
the evidence for every decision below; read them before starting. Measurements and line numbers
are from `release/2026.08` at `4c13d854590d`. The owner's decisions of 2026-12-21: target
`release/2026.08`; one pull request; the base-class name and the `*Advisor` naming row as planned;
new files "agpl 3+ if originality allows else gpl 3+".

## Global Constraints

- Branch from `origin/release/2026.08` (`4c13d854590d` when planned); every task lands in one pull
  request to `release/2026.08`. No version or SCM metadata change. Nothing under `.github/`,
  `database/` or `docs/static/` is edited.
- No new dependency. After Task 6 no `org.aspectj` class is resolvable in any scope.
- **No AspectJ source.** Do not open or decompile AspectJ's source or classes. The method rule is
  implemented from issue finding 4 and checked against AspectJ's observable selection (the oracle);
  this is what lets the new code be original CARLOS work.
- `WebServiceLoggingAdvice.ORDER` stays `Ordered.HIGHEST_PRECEDENCE + 100`; the CDS advisor's order
  stays `Ordered.HIGHEST_PRECEDENCE + 100`; both `<tx:annotation-driven order="2147483647">` stay.
- Audit actions stay byte-identical: `REST WS: <declaring class simple name>.<method name>` and
  `REST WS: FAILURE: <same>`, written through `LogAction.addLogSynchronousInNewTransaction`.
- Class names, packages and paths of `WebServiceLoggingAdvice` and
  `CdsFreshAuthorizationReadAspect` are unchanged. Renaming the CDS class is out of scope.
- Refusal messages (exact; `<name>` is the advisor's bean name), each an `IllegalStateException`:
  - `<name> is registered without ROLE_INFRASTRUCTURE, so the auto-proxy creator would never apply it`
  - `<name> is registered in a context with no auto-proxy creator, so nothing would apply it`
  - `<name> needs exactly one auto-proxy creator in its context, found [<bean names>]`
- **Licence.** Every new `.java` file written for this change starts with exactly:
  ```java
  /*
   * SPDX-License-Identifier: AGPL-3.0-or-later
   * Copyright (C) 2026 CARLOS Contributors
   */
  ```
  and every new `.py` file, after its shebang line if any, with
  `# SPDX-License-Identifier: AGPL-3.0-or-later` and `# Copyright (C) 2026 CARLOS Contributors`.
  A new file that copies code from an existing GPL file takes `GPL-3.0-or-later` instead (the
  short form in `docs/copyright-header-carlos.md`); none is expected, because no task copies code.
  Existing files, including the two rewritten classes, keep their notices untouched. New Markdown
  files carry no header. `python3 scripts/legal/relicense_gpl3_headers.py --check` must pass.
- Test names `should<Action>_<context><Condition>` (one underscore); no `@author`; any
  `@SuppressFBWarnings` gets the adjacent `//` reason comment.
- Commits: Conventional Commits, signed off (`git commit -s`), referencing `#7435`. Never amend,
  rebase, force-push or use `--no-verify`. Tests are never skipped or disabled to get green.
- Each task ends green: `mvn -B -ntp test -Dtest=<that task's tests>` passes at its commit.

## Review Focus

1. **A site lists optional modules in `ModuleNames`** (`Fax`, `Jobs`, `HrmSftp`, `OneId`): each
   shipped module file adds no auto-proxy creator, so the site starts as before. A file that does
   add one (JavaMelody's `monitoring-spring.xml`) stops start-up with the one-creator message.
   Pinned by Task 1 (`shouldHaveOneProxyCreator_withEachShippedModule`) and Task 2.
2. **REST methods reached through inheritance or an interface** (an override of a package type's
   method from another package, an inherited implementation whose superclass implements a package
   interface, a generic bridge): audited exactly as AspectJ selects them today. Pinned by Task 2's
   fixtures and its AspectJ parity test.
3. **A REST call refused by an inner advisor** (method security) still gets one `FAILURE` row,
   written outside the transaction. Pinned by Task 1
   (`shouldWriteFailureAuditRow_whenInnerAdvisorRefusesCall`).
4. **A CDS access check entered inside an active transaction or synchronization, or with no view
   bound** passes through untouched; on failure the view holder is bound again. Pinned by Task 4's
   unit tests.
5. **Any other context that scans one of the two classes but has no auto-proxy creator** (a test
   context, a future command-line context) refuses to start instead of running unadvised. Pinned by
   Task 2 (`shouldRefuseToStart_whenContextHasNoAutoProxyCreator`) and the full suite in Task 8.

---

## File structure

| Path | Responsibility |
|---|---|
| `src/main/java/io/github/carlos_emr/carlos/config/InfrastructureMethodAdvisor.java` (new) | Advisor + interceptor in one; fixed order and advice; the method rule; the three start-up checks |
| `src/main/java/io/github/carlos_emr/carlos/webserv/rest/util/WebServiceLoggingAdvice.java` | REST audit advisor (rewritten in place) |
| `src/main/java/io/github/carlos_emr/carlos/demographic/cds/security/CdsFreshAuthorizationReadAspect.java` | CDS fresh-read advisor (rewritten in place) |
| `src/main/resources/{applicationContext,spring_jpa,spring_ws,applicationContextREST,applicationContextJobs}.xml` | Declarations and unused `aop` namespace removed |
| `demographic/cdsexport/cli/CdsExportCliSpringConfiguration.java`, `demographic/cdsimport/cli/CdsCliSpringConfiguration.java` | `@EnableAspectJAutoProxy` removed |
| `demographic/cdsimport/service/CdsRulesetFingerprint.java` | `NATIVE` names the base class |
| `pom.xml`, `dependencies-lock.json` | Dependency removed; `ban-aspectj` enforcer execution |
| `debian/check-war-banned-packages.py` (new), `debian/rules` | Refuses a WAR with a class under `org/aspectj/` |
| `src/test/java/io/github/carlos_emr/carlos/config/AspectJPointcutParityUnitTest.java` (new, deleted in Task 6) | Oracle: AspectJ's selection over every main class and the fixtures |
| `src/test/java/io/github/carlos_emr/carlos/config/InfrastructureMethodAdvisorUnitTest.java` (new) | Rule, fixed values, refusals, single application |
| `src/test/java/io/github/carlos_emr/carlos/config/advisorfixture/**` (new) | Edge-case classes for the rule |
| `src/test/java/io/github/carlos_emr/carlos/commn/web/RootContextAdviceWiringUnitTest.java` (new) | Real definitions of the web root and both CLI contexts: one creator, advisor roles |
| `src/test/java/io/github/carlos_emr/carlos/webserv/rest/RestAuditControlResource.java` (new) | Fixture resource for the positive control |
| `src/test/java/io/github/carlos_emr/carlos/demographic/cds/security/CdsFreshAuthorizationReadAspectUnitTest.java` (new) | CDS advice branches and start-up |
| `src/test/java/io/github/carlos_emr/carlos/config/AspectJRemovalPolicyUnitTest.java` (new) | Source and build policy |
| `docs/spring-advisors.md` (new), `CLAUDE.md`, `docs/architecture/layer-names.md`, release notes, upgrade guide | Documentation |

---

### Task 0: Branch and baseline

- [ ] **Step 1:** `git fetch origin release/2026.08 && git switch -c <work-branch> origin/release/2026.08`.
  Record `git rev-parse HEAD`. If it is not `4c13d854590d`, re-run the inventory of issue finding 1
  (`git grep -n -E "org\.aspectj|aspectj-autoproxy|EnableAspectJAutoProxy" -- src pom.xml`) and
  stop to report any difference from the list in Task 5 and the issue.
- [ ] **Step 2:** `mvn -B -ntp -DskipTests test-compile`. Expected: BUILD SUCCESS.

---

### Task 1: Pin today's behaviour

No production change. The three tests describe what production does today and must pass at the
base commit.

**Files:**
- Create: `src/test/java/io/github/carlos_emr/carlos/config/AspectJPointcutParityUnitTest.java`
- Create: `src/test/java/io/github/carlos_emr/carlos/commn/web/RootContextAdviceWiringUnitTest.java`
- Create: `src/test/java/io/github/carlos_emr/carlos/webserv/rest/RestAuditControlResource.java`
- Modify: `src/test/java/io/github/carlos_emr/carlos/webserv/rest/util/RestProviderLoggingAdviceScopeUnitTest.java`

**Interfaces:**
- Produces: `AspectJPointcutParityUnitTest.REST_POINTCUT`, `CDS_POINTCUT` (the two expressions copied
  verbatim from the classes); `static List<Class<?>> mainClasses()`;
  `static SortedSet<String> advisedPairs(MethodMatcher matcher, Collection<Class<?>> classes)`.
  `RestAuditControlResource` (top-level, in `io.github.carlos_emr.carlos.webserv.rest` so the REST
  rule selects it) with `public String ping()` returning `"pong"`; no JAX-RS annotations.

- [ ] **Step 1: Write the oracle test.** `@Tag("unit")`. `mainClasses()` lists every `.class` file
  under `target/classes/io/github/carlos_emr/carlos`, loads each with
  `Class.forName(name, false, loader)` and collects every `Throwable` from loading or from
  `getDeclaredMethods()`; it asserts that list is empty (a class that cannot be inspected is a class
  whose audit status is unknown). `advisedPairs` evaluates, for each class `c`, every method of
  `ReflectionUtils.getAllDeclaredMethods(c)` and of each interface in
  `ClassUtils.getAllInterfacesForClassAsSet(c)` with `matcher.matches(m, c)`, and records
  `c.getName() + " " + AopUtils.getMostSpecificMethod(m, c)` for each match. The AspectJ matcher is
  `new AspectJExpressionPointcut()` with `setExpression(...)`, read through `getMethodMatcher()`.
  Tests (the pair lists are also written to `target/aop-oracle/{rest,cds}.txt` for the PR record):
  ```java
  @Test void shouldSelectTheRecordedRestMethods_withAspectJPointcut()
      // pairs.size() == 270; distinct classes == 37 (34 in webserv.rest, 3 anonymous StreamingOutput)
  @Test void shouldSelectTheRecordedCdsMethods_withAspectJPointcut()
      // pairs.size() == 30; classes == {CdsExportAccessService (24), CdsImportAccessService (6)}
  ```
- [ ] **Step 2: Run it.** `mvn -B -ntp test -Dtest=AspectJPointcutParityUnitTest`. Expected: PASS.
  If the class counts are 37 and 2 but a pair count differs, the enumeration differs from the
  issue's harness: stop and report both lists before continuing. Never adjust a number to pass.
- [ ] **Step 3: Write the wiring test** in package `commn.web` (to reach the package-private
  `OscarSpringContextLoader.resolveConfigLocations`). Definitions only, nothing instantiated, as
  `OAuthRestContextIsolationUnitTest` does: a `GenericApplicationContext` that is never refreshed,
  an `XmlBeanDefinitionReader` over `resolveConfigLocations(moduleNames)`, then one
  `ConfigurationClassPostProcessor` (environment, resource loader and class loader taken from that
  context) run with `postProcessBeanDefinitionRegistry`. The CLI contexts: the same, with the
  profile `cds-export-cli` / `cds-import-cli` active and the configuration class registered through
  an `AnnotatedBeanDefinitionReader`. Use `getBeanNamesForType(type, true, false)` throughout.
  ```java
  @ParameterizedTest @MethodSource("contexts") // web root, CDS export CLI, CDS import CLI
  void shouldHaveOneProxyCreator_inEachProductionContext(...)
      // ProxyProcessorSupport names == [AopConfigUtils.AUTO_PROXY_CREATOR_BEAN_NAME]
      // its definition's class == EXPECTED_CREATOR ("org.springframework.aop.aspectj.annotation.
      //   AnnotationAwareAspectJAutoProxyCreator" in this task; Task 5 changes the constant)
      // its "proxyTargetClass" property value == TRUE
  @ParameterizedTest @MethodSource("contexts")
  void shouldGiveEveryAdvisorTheInfrastructureRole_inEachProductionContext(...)
      // every Advisor definition has ROLE_INFRASTRUCTURE
      // the Advisor bean names equal the recorded set for that context
      // web root: the transaction advisor definition's "order" property is "2147483647"
  @ParameterizedTest @ValueSource(strings = {"Fax", "Jobs", "HrmSftp", "OneId"})
  void shouldHaveOneProxyCreator_withEachShippedModule(String module)
      // resolveConfigLocations(module): still exactly one ProxyProcessorSupport
  ```
  The recorded advisor sets are what the first run prints at the base commit: the issue counted 8
  in the web root (transaction, two cache, five method security) and 1 in each CLI context. If the
  counts differ, stop and report.
- [ ] **Step 4: Add the positive controls** to `RestProviderLoggingAdviceScopeUnitTest`, built with
  the file's current creator setup, `RestAuditControlResource` as bean `restAuditControlResource`,
  `MockedStatic<PhaseInterceptorChain>` returning a message whose `"HTTP.REQUEST"` is a mocked
  request (`getRequestURL()` a fixed `FAKE` URL, empty parameter map), and
  `MockedStatic<LogAction>`:
  ```java
  @Test void shouldAuditFixtureResource_withRestLoggingAdviceActive()
      // bean is an AOP proxy; ping() returns "pong";
      // addLogSynchronousInNewTransaction called once, action "REST WS: RestAuditControlResource.ping"
  @Test void shouldWriteFailureAuditRow_whenInnerAdvisorRefusesCall()
      // plus an infrastructure-role DefaultPointcutAdvisor, order 200, whose interceptor throws
      //   AccessDeniedException("FAKE denied") (the position of method security);
      // ping() throws that exception; one call, action "REST WS: FAILURE: RestAuditControlResource.ping"
  ```
  Without these, the class passes when no advice is applied at all (issue finding 2).
- [ ] **Step 5: Run** `mvn -B -ntp test -Dtest='AspectJPointcutParityUnitTest,RootContextAdviceWiringUnitTest,RestProviderLoggingAdviceScopeUnitTest,OAuthRestContextIsolationUnitTest'`.
  Expected: PASS. Then confirm the positive control can fail: comment out the advice registration
  locally, re-run, see both new tests FAIL, restore. Run `mvn -B -ntp test -Dgroups=rest`: a test
  that inventories the classes of `webserv.rest` must not pick up the fixture (if one does, exclude
  the fixture there by name). Expected: PASS.
- [ ] **Step 6: Commit** `test: pin the advised methods and the auto-proxy wiring before removing AspectJ (#7435)`.

---

### Task 2: The shared advisor base class

**Files:**
- Create: `src/main/java/io/github/carlos_emr/carlos/config/InfrastructureMethodAdvisor.java`
- Create: `src/test/java/io/github/carlos_emr/carlos/config/InfrastructureMethodAdvisorUnitTest.java`
- Create: `src/test/java/io/github/carlos_emr/carlos/config/advisorfixture/*.java` and `.../advisorfixture/elsewhere/*.java`
- Modify: `AspectJPointcutParityUnitTest.java`, `docs/architecture/layer-names.md`

**Interfaces:**
- Produces:
  ```java
  public abstract class InfrastructureMethodAdvisor extends StaticMethodMatcherPointcutAdvisor
          implements MethodInterceptor, BeanFactoryAware, BeanNameAware, InitializingBean {
      protected InfrastructureMethodAdvisor(int order)
      public final int getOrder()                                // the constructor's value
      public final Advice getAdvice()                            // this
      public final void setOrder(int order)                      // UnsupportedOperationException
      public final void setAdvice(Advice advice)                 // UnsupportedOperationException
      public final void setClassFilter(ClassFilter classFilter)  // UnsupportedOperationException
      public final boolean matches(Method method, Class<?> targetClass)
      protected abstract boolean isAdvisedDeclaringType(Class<?> type)
      static boolean isPublicAndDeclaredBy(Method method, Class<?> targetClass,
              Predicate<Class<?>> declaringType)
      public final void setBeanFactory(BeanFactory beanFactory)
      public final void setBeanName(String name)
      public final void afterPropertiesSet()                     // the three checks
  }
  ```

- [ ] **Step 1: Write the fixtures.** `P` = `io.github.carlos_emr.carlos.config.advisorfixture`,
  `Q` = `P.elsewhere`. Methods return a constant string.
  - `P.PlainResource`: `public read()`, `protected helper()`, `packagePrivate()`,
    `public static create()`, `public varargs(String...)`, `public int[] arrays(int[][])`, and an
    override of `toString()`.
  - `P.PackageApi` (interface): `fromInterface()`. `P.GenericApi<T>` (interface): `void save(T)`.
  - `P.PackageBase`: `public inherited()`, `public overridden()`.
  - `P.Outer`: member class `public static class Inner { public member() }`; `public static Object
    localInstance()` returning an instance of a local class with `public local()`;
    `public static final Object ANONYMOUS` an anonymous class with `public anonymous()`.
  - `P.PackageSubOfOutside extends Q.OutsideBase` (no overrides).
  - `Q.OutsideBase`: `public outside()`. `Q.ExtendsPackageBase extends P.PackageBase`: overrides
    `overridden()`, adds `public own()`. `Q.ImplementsPackageApi implements P.PackageApi`.
    `Q.InheritsImplementation extends Q.ImplementsPackageApi` (no overrides).
    `Q.StringRepository implements P.GenericApi<String>`: `save(String)` and an overload
    `save(Integer)`. `Q.Unrelated`: `public fromInterface()` with no relation to `P`.
- [ ] **Step 2: Write the failing tests** in `InfrastructureMethodAdvisorUnitTest` (`@Tag("unit")`),
  with a private concrete `FixtureAdvisor` whose predicate is
  `type -> !type.isMemberClass() && P.equals(type.getPackageName())` and whose `invoke` counts calls
  and proceeds.
  ```java
  @ParameterizedTest @MethodSource("ruleCases")  // (target class, method, expected)
  void shouldSelectAsExecutionPointcutDoes_forEdgeCaseFixtures(...)
      // true:  PlainResource.read, create, varargs, arrays, toString; local(); anonymous();
      //        ExtendsPackageBase.overridden, .inherited; ImplementsPackageApi.fromInterface;
      //        InheritsImplementation.fromInterface; StringRepository.save(String)
      // false: PlainResource.helper, packagePrivate; Outer.Inner.member; ExtendsPackageBase.own;
      //        StringRepository.save(Integer); Unrelated.fromInterface;
      //        PackageSubOfOutside.outside; PackageSubOfOutside.hashCode
  @Test void shouldKeepOrderAndAdviceFixed_forConstructorValues()
      // getOrder() == constructor value; getAdvice() is the advisor; getPointcut() is the advisor;
      // setOrder, setAdvice, setClassFilter throw UnsupportedOperationException
  @Test void shouldApplyOnceInOneProxyLayer_whenWiredWithOneCreator()
      // GenericApplicationContext; AopConfigUtils.registerAutoProxyCreatorIfNecessary + class proxying;
      // advisor registered with d -> d.setRole(ROLE_INFRASTRUCTURE); a P.PlainResource bean:
      // isAopProxy; the advisor appears once in ((Advised) bean).getAdvisors(); the target is no proxy;
      // read() runs invoke once; helper() is not intercepted
  @Test void shouldRefuseToStart_whenRegisteredWithoutInfrastructureRole()   // registerBean(Class)
  @Test void shouldRefuseToStart_whenDeclaredAsXmlBean()                     // <bean class=...> via XmlBeanDefinitionReader
  @Test void shouldRefuseToStart_whenContextHasNoAutoProxyCreator()
  @Test void shouldRefuseToStart_whenContextHasTwoAutoProxyCreators()        // plus a DefaultAdvisorAutoProxyCreator bean
  @Test void shouldRefuseToStart_whenSecondCreatorIsRegisteredLate()         // added by a BeanDefinitionRegistryPostProcessor
      // each refusal: assertThatThrownBy(context::refresh).rootCause()
      //   .isInstanceOf(IllegalStateException.class).hasMessage(<exact Global Constraints text>)
  ```
- [ ] **Step 3: Run** `mvn -B -ntp test -Dtest=InfrastructureMethodAdvisorUnitTest`. Expected:
  compilation FAIL (class missing).
- [ ] **Step 4: Implement `InfrastructureMethodAdvisor`.** `matches` is
  `isPublicAndDeclaredBy(method, targetClass, this::isAdvisedDeclaringType)`;
  `isPublicAndDeclaredBy` with its private `declares` and `hasParametersOf` is the helper in issue
  finding 5 ("The matcher helper as measured"), worked out from what the pointcuts select, not from
  AspectJ source. `afterPropertiesSet` checks, in this order: the bean factory is a
  `ConfigurableListableBeanFactory` holding a definition named `beanName` whose role is
  `ROLE_INFRASTRUCTURE`; `getBeanNamesForType(AbstractAutoProxyCreator.class, true, false)` is not
  empty; it has exactly one name. Fields: `private final int order`;
  `private transient ConfigurableListableBeanFactory beanFactory` (the Spring advisor base class is
  `Serializable`; Spring's own advisors mark such fields `transient`); `private String beanName`;
  `private static final long serialVersionUID = 1L`. Class Javadoc: why advisors and not
  `@Aspect` (#7435), the three refusals and what each prevents, that `@Order` is not read on an
  `Ordered` class, that subclasses carry `@Component @Role(BeanDefinition.ROLE_INFRASTRUCTURE)`
  themselves (`@Role` is not inherited), and that a dependency resolved early must be an
  `ObjectProvider` (the creator instantiates advisors before most beans).
- [ ] **Step 5: Run** the test again. Expected: PASS. If a `ruleCases` expectation fails, check it
  against Step 6 before touching the implementation: AspectJ is the authority.
- [ ] **Step 6: Extend the oracle.**
  `@Test void shouldAgreeWithAspectJ_onEdgeCaseFixtures()`: every fixture class, AspectJ with
  `execution(public * io.github.carlos_emr.carlos.config.advisorfixture.*.*(..))` against the
  `FixtureAdvisor` rule (`isPublicAndDeclaredBy` with the same predicate): identical pair sets.
  Run `mvn -B -ntp test -Dtest='AspectJPointcutParityUnitTest,InfrastructureMethodAdvisorUnitTest'`.
  Expected: PASS. A disagreement is fixed in the expectation table, with AspectJ's answer.
- [ ] **Step 7: Naming policy.** In `docs/architecture/layer-names.md`, add a row to "The
  sanctioned suffixes": `*Advisor` | infrastructure-role `@Component` | A Spring AOP advisor that
  carries its own pointcut and advice, extends `InfrastructureMethodAdvisor`, and is applied by the
  context's single auto-proxy creator. Never `@Aspect`. | `InfrastructureMethodAdvisor`.
  The two rewritten classes keep their names: renaming the CDS class touches one floor record and
  54 coverage evidence files and is left for a separate change.
- [ ] **Step 8: Commit** `feat(aop): add InfrastructureMethodAdvisor with wiring refusals (#7435)`.

---

### Task 3: Rewrite `WebServiceLoggingAdvice` in place

**Files:**
- Modify: `src/main/java/io/github/carlos_emr/carlos/webserv/rest/util/WebServiceLoggingAdvice.java`
- Modify: `WebServiceLoggingAdviceUnitTest`, `WebServiceLoggingAdviceTransactionIntegrationTest`,
  `RestProviderLoggingAdviceScopeUnitTest`, `ScheduleServiceProxiedWriteModeEndpointTest`,
  `AspectJPointcutParityUnitTest`

**Interfaces:**
- Consumes: `InfrastructureMethodAdvisor` (Task 2).
- Produces: `@Component @Role(ROLE_INFRASTRUCTURE) public class WebServiceLoggingAdvice extends
  InfrastructureMethodAdvisor`; `public static final int ORDER` (unchanged);
  `static final String REST_PACKAGE = "io.github.carlos_emr.carlos.webserv.rest"`;
  `public WebServiceLoggingAdvice()`; `public Object invoke(MethodInvocation invocation) throws Throwable`.
  Removed: `pointcut()`, `logAccess(ProceedingJoinPoint)`.

- [ ] **Step 1: Update the tests first.**
  - `WebServiceLoggingAdviceUnitTest`: `mockJoinPoint(name)` becomes `mockInvocation(name)`, a
    mocked `MethodInvocation` whose `getMethod()` is `PharmacyService.class.getMethod(name)` (the
    stand-in interface declares `getPharmacies()`); `logAccess(joinpoint)` becomes `invoke(...)`.
    `shouldCarryItsOrder_forSpringAdviceChain` asserts
    `new WebServiceLoggingAdvice().getOrder() == WebServiceLoggingAdvice.ORDER` (DisplayName: "is
    ordered by getOrder(), which is what Spring reads for an Ordered advisor"). Add
    `shouldSelectRestPackageMethods_forRestRule()`: `isAdvisedDeclaringType` is true for
    `StatusService.class`, false for `WebServiceLoggingAdvice.class` (subpackage) and for a member
    class of a REST class.
  - The three hand-built contexts register the class with
    `registerBean(WebServiceLoggingAdvice.class, d -> d.setRole(BeanDefinition.ROLE_INFRASTRUCTURE))`.
    `RestProviderLoggingAdviceScopeUnitTest` and `ScheduleServiceProxiedWriteModeEndpointTest`
    call `AopConfigUtils.registerAutoProxyCreatorIfNecessary` in place of
    `registerAspectJAnnotationAutoProxyCreatorIfNecessary`; their comments that quote
    `<aop:aspectj-autoproxy ...>` (lines 45 and 63; line 101) now describe the creator
    `<tx:annotation-driven proxy-target-class="true">` registers.
    `WebServiceLoggingAdviceTransactionIntegrationTest.adviceInfrastructure()` drops the `aop`
    namespace, its schema location and `<aop:aspectj-autoproxy>`.
  - Oracle: `shouldSelectTheSameRestMethods_withReplacementMatcher()`: `advisedPairs` of
    `new WebServiceLoggingAdvice()` equals the AspectJ REST set.
- [ ] **Step 2: Run** them. Expected: compilation FAIL (`invoke` missing).
- [ ] **Step 3: Rewrite the class.** Drop `@Aspect`, `@Order`, the `@Pointcut` marker and the
  `org.aspectj` imports. `invoke` is the old `logAccess` body with `joinpoint.proceed()` as
  `invocation.proceed()`; the description is
  `invocation.getMethod().getDeclaringClass().getSimpleName() + "." + invocation.getMethod().getName()`,
  which is what Spring's join point returned. Delete the two TODO lines (54-55) and the stale
  output sample (56-58). Javadoc: "advisor" for "aspect"; item 1 says an `Ordered` advisor is
  placed by `getOrder()`. Keep the McMaster header.
- [ ] **Step 4: Run** `mvn -B -ntp test -Dtest='WebServiceLoggingAdvice*Test,RestProviderLoggingAdviceScopeUnitTest,ScheduleServiceProxiedWriteModeEndpointTest,AspectJPointcutParityUnitTest,RootContextAdviceWiringUnitTest'`.
  Expected: PASS, including `WithTransactionAdvisorOutermost`. `RootContextAdviceWiringUnitTest`
  now fails on the advisor-name set for the web root only: add the scanned bean name
  `webServiceLoggingAdvice` to that set (9 advisors) and re-run.
- [ ] **Step 5: Commit** `refactor(rest): write the REST audit advice as an infrastructure advisor (#7435)`.

---

### Task 4: Rewrite `CdsFreshAuthorizationReadAspect` in place

**Files:**
- Modify: `src/main/java/io/github/carlos_emr/carlos/demographic/cds/security/CdsFreshAuthorizationReadAspect.java`
- Create: `src/test/java/io/github/carlos_emr/carlos/demographic/cds/security/CdsFreshAuthorizationReadAspectUnitTest.java`
- Modify: `CdsExportFreshAuthorizationIntegrationTest`, `AspectJPointcutParityUnitTest`,
  `RootContextAdviceWiringUnitTest`, `demographic/cdsimport/service/CdsRulesetFingerprint.java`,
  `CdsRulesetFingerprintMappingUnitTest`, `docs/cds-spec-review.json` and its generated fixtures

**Interfaces:**
- Consumes: `InfrastructureMethodAdvisor`.
- Produces: `@Component @Role(ROLE_INFRASTRUCTURE) public class CdsFreshAuthorizationReadAspect
  extends InfrastructureMethodAdvisor implements SmartInitializingSingleton`;
  `static final int ORDER = Ordered.HIGHEST_PRECEDENCE + 100`;
  `public CdsFreshAuthorizationReadAspect(@Qualifier("entityManagerFactory") ObjectProvider<EntityManagerFactory> factories)`;
  `public Object invoke(MethodInvocation operation) throws Throwable`;
  `public void afterSingletonsInstantiated()`. Removed: `freshViewRead(ProceedingJoinPoint)`.

- [ ] **Step 1: Write the failing unit tests** (`@Tag("unit")`, real
  `TransactionSynchronizationManager`, a mocked `EntityManagerFactory` as the key, a mocked
  `ObjectProvider` returning it, every bound resource and synchronization cleared in `@AfterEach`):
  ```java
  @Test void shouldProceedWithoutUnbinding_whenTransactionActive()
  @Test void shouldProceedWithoutUnbinding_whenSynchronizationActive()
  @Test void shouldProceedUntouched_whenNoViewHolderBound()
  @Test void shouldUnbindViewDuringCallAndRebindAfter_whenViewHolderBound()
      // inside proceed(): hasResource(factory) is false; afterwards the same holder is bound
  @Test void shouldRebindView_whenCallFails()                       // the original exception, same holder
  @Test void shouldCloseLeakedHolderAndRefuse_whenCallLeavesContextBound()
      // proceed() binds a second EntityManagerHolder: its EntityManager is closed;
      // IllegalStateException "CDS_AUTHORIZATION_CONTEXT_NOT_RETIRED"; the view holder is bound again
  @Test void shouldSuppressLeakRefusal_onPrimaryFailure()          // thrown: primary; suppressed: the refusal
  @Test void shouldResolveFactoryOnEachCall_notAtConstruction()    // getObject(): 0 after new, 1 per invoke
  @Test void shouldSelectAccessServiceMethods_forCdsRule()
      // a public CdsExportAccessService method: true; CdsImportAccessService: true;
      // a public method of CdsExportJobService (or any other CDS class): false
  @Test void shouldRefuseToStart_whenNoEntityManagerFactory()
      // context with one creator and the advisor with the role, no factory:
      // refresh() fails with root cause NoSuchBeanDefinitionException
  ```
- [ ] **Step 2: Run** `mvn -B -ntp test -Dtest=CdsFreshAuthorizationReadAspectUnitTest`. Expected:
  compilation FAIL.
- [ ] **Step 3: Rewrite the class.** `isAdvisedDeclaringType` is
  `type == CdsExportAccessService.class || type == CdsImportAccessService.class`. `invoke` is the
  old `freshViewRead` body with `factories.getObject()` read once at its start, and
  `operation.proceed()` on the `MethodInvocation`; keep `@SuppressWarnings("java:S1143")` and its
  comment. `afterSingletonsInstantiated()` calls `factories.getObject()` so that a missing factory
  still stops start-up. The field is `private final transient ObjectProvider<EntityManagerFactory>
  factories`. Never a `@Lazy` factory: a lazy proxy is not the key the view's holder is bound under
  (issue finding 3). Javadoc: add why the provider (the creator instantiates advisors before the
  factory exists; resolving it eagerly would change bean creation order).
- [ ] **Step 4: Update the other tests.** `CdsExportFreshAuthorizationIntegrationTest.Config` drops
  `@EnableAspectJAutoProxy` and its import (`AnnotationConfigApplicationContext.register` reads
  `@Role`). Oracle: `shouldSelectTheSameCdsMethods_withReplacementMatcher()`, the advisor built with
  a mocked provider. Wiring test: add the CDS advisor's bean name to the web-root set (10) and to both
  CLI sets (2 each).
- [ ] **Step 5: Fingerprint.** Add `"config/InfrastructureMethodAdvisor"` to
  `CdsRulesetFingerprint.NATIVE` after `"utility/OscarTrackingBasicDataSource"` (the CDS advisor's
  behaviour lives partly in its base class, which the `demographic/cds/**` pattern does not cover),
  and to the list in `CdsRulesetFingerprintMappingUnitTest.shouldChangeFullFingerprint_whenActualProgramOrAuthorizationMappingBytesChange`.
  `CdsRulesetFingerprint.java` is referenced from `docs/cds-spec-review.json`: update its
  `reviewedImplementationSha256`, add a `reviewNotes` line ("#7435: NATIVE names the CDS advisor's
  base class"), run `python3 scripts/cds-spec-crosswalk.py --write-fixtures`, then `--check`.
- [ ] **Step 6: Run** `mvn -B -ntp test -Dtest='CdsFreshAuthorizationReadAspectUnitTest,CdsExportFreshAuthorizationIntegrationTest,CdsRulesetFingerprint*Test,AspectJPointcutParityUnitTest,RootContextAdviceWiringUnitTest'`
  and `python3 scripts/cds-spec-crosswalk.py --check`. Expected: PASS. Save
  `target/aop-oracle/*.txt` from this run: it is the last run with both matchers, and its result
  goes in the PR description (270 and 30 pairs, both matchers equal).
- [ ] **Step 7: Commit** `refactor(cds): write the fresh-authorization read advice as an infrastructure advisor (#7435)`.

---

### Task 5: Remove the AspectJ auto-proxy declarations

**Files:**
- Modify: `src/main/resources/applicationContext.xml` (line 39 element; `xmlns:aop` line 20;
  schema-location pair lines 29-30; comment lines 78-90), `spring_jpa.xml` (24; 11; 18),
  `spring_ws.xml` (35 and 275; 5; 13), `applicationContextREST.xml` (5; 13),
  `applicationContextJobs.xml` (12; 20)
- Modify: `CdsExportCliSpringConfiguration.java` (line 60), `CdsCliSpringConfiguration.java` (line 85),
  `config/CacheConfig.java` (comment, line 56)
- Modify: `src/test/resources/test-context-full.xml` (45; 6; 14), `test-spring_jpa.xml` (15; 4; 11),
  `test-applicationContext.xml` (namespace 6 and its schema location, 15)
- Modify: `RootContextAdviceWiringUnitTest`

- [ ] **Step 1: Change the expectation first.** `EXPECTED_CREATOR` becomes
  `"org.springframework.aop.framework.autoproxy.InfrastructureAdvisorAutoProxyCreator"`. Run the
  wiring test. Expected: FAIL in all three contexts.
- [ ] **Step 2: Remove** the four `<aop:aspectj-autoproxy>` elements, the two
  `@EnableAspectJAutoProxy` annotations and the two in the test XML files; then each live
  `xmlns:aop` attribute and its schema-location pair (where the removed pair ends the attribute,
  move the closing `"` or `">` to the new last entry). Leave the commented-out legacy `<beans>`
  headers at the top of `applicationContext.xml`, `spring_jpa.xml` and `applicationContextJobs.xml`.
  Confirm `git grep -n "<aop:" -- src` prints nothing (nothing else uses the namespace). Rewrite
  the `applicationContext.xml` comment so it names "the REST audit advisor" and says both advisors
  are applied by the one creator that `<tx:annotation-driven>` registers; rewrite the `CacheConfig`
  comment to "consistent with proxy-target-class=true on `<tx:annotation-driven>` in
  applicationContext.xml".
- [ ] **Step 3: Run** `mvn -B -ntp test -Dtest='RootContextAdviceWiringUnitTest,OAuthRestContextIsolationUnitTest,SpringXmlClassReferenceUnitTest,OscarSpringContextLoaderUnitTest,WebServiceLoggingAdvice*Test,RestProviderLoggingAdviceScopeUnitTest,CdsExportFreshAuthorizationIntegrationTest,CdsCliProtocolUnitTest'`.
  Expected: PASS: one `InfrastructureAdvisorAutoProxyCreator`, class proxying on, the same advisor
  sets as Task 4. Then one integration test on `test-context-full.xml`, for example
  `mvn -B -ntp test -Dtest=SecroleDaoIntegrationTest`. Expected: PASS.
- [ ] **Step 4: Commit** `refactor: drop the AspectJ auto-proxy declarations (#7435)`.

---

### Task 6: Remove the dependency and guard against its return

**Files:**
- Modify: `pom.xml` (delete lines 1020-1026; add an enforcer execution), `dependencies-lock.json`
- Delete: `src/test/java/io/github/carlos_emr/carlos/config/AspectJPointcutParityUnitTest.java`
- Create: `src/test/java/io/github/carlos_emr/carlos/config/AspectJRemovalPolicyUnitTest.java`
- Create: `debian/check-war-banned-packages.py`, `debian/assets/tests/test_war_banned_packages.py`
- Modify: `debian/rules` (after the `check-war-jaxb.py` line, 149)

**Interfaces:**
- Produces: `check-war-banned-packages.py WAR`: exit 0 clean, 1 a banned class found (one line per
  archive and package on stderr), 2 unusable input. `BANNED_PACKAGES = {"org/aspectj/": "EPL-2.0
  without the Secondary License notice (#7435)"}`, a table later licence removals add to.

- [ ] **Step 1: Write the policy test** (`@Tag("unit")`):
  ```java
  @Test void shouldFindNoAspectJReference_inSourcesOrBuild()
      // walk src/main/{java,resources,webapp} and src/test/{java,resources}, skipping this file:
      // no file contains "org.aspectj", "aspectj-autoproxy" or "EnableAspectJAutoProxy";
      // pom.xml contains "org.aspectj" exactly once, as <exclude>org.aspectj:*</exclude>;
      // dependencies-lock.json does not contain "org.aspectj"
  @Test void shouldNotResolveAspectJ_onTestClassPath()
      // ClassUtils.isPresent("org.aspectj.lang.ProceedingJoinPoint", loader) is false,
      // and so for "org.aspectj.weaver.tools.PointcutParser"
  ```
  Run it. Expected: FAIL, naming `pom.xml`, `dependencies-lock.json` and
  `AspectJPointcutParityUnitTest.java`.
- [ ] **Step 2: Remove.** `git rm` the oracle test (its last output was saved in Task 4). Delete
  the dependency and its comment from `pom.xml`. Add an enforcer execution next to
  `ban-obsolete-jdom`, id `ban-aspectj`, one `<exclude>org.aspectj:*</exclude>`, message: "CARLOS
  no longer ships AspectJ: it is EPL-2.0 without the Secondary License notice (#7435). Write
  Spring advice as an InfrastructureMethodAdvisor; see docs/spring-advisors.md." Then
  `mvn -B -ntp se.vandmo:dependency-lock-maven-plugin:lock` (`make lock` in the devcontainer).
- [ ] **Step 3: Verify the removal.**
  ```bash
  mvn -B -ntp validate                              # enforcer passes
  mvn -B -ntp -DskipTests test-compile              # compiles without the jar
  git diff --stat dependencies-lock.json            # only the aspectjweaver entry removed
  mvn -B -ntp dependency:tree -Dincludes=org.aspectj   # no match
  mvn -B -ntp test -Dtest='AspectJRemovalPolicyUnitTest,InfrastructureMethodAdvisorUnitTest,RootContextAdviceWiringUnitTest,WebServiceLoggingAdvice*Test,CdsFreshAuthorizationReadAspectUnitTest'   # PASS
  ```
  Then prove the ban covers every scope: add `org.aspectj:aspectjrt:1.9.25.1` with
  `<scope>test</scope>` to `pom.xml`, run `mvn -B -ntp validate`. Expected: FAIL with the
  `ban-aspectj` message. Revert that edit.
- [ ] **Step 4: Write the WAR check, tests first.** Write both files new, with the AGPL header:
  `debian/check-war-jaxb.py` and its test show the shape (arguments, exit codes, how the tests
  build archives), but copy no code from them. Tests (`unittest`, archives built in a temporary
  directory):
  `test_clean_war_passes`; `test_jar_with_aspectj_class_fails` (names the jar and
  `org.aspectj.lang`); `test_multi_release_entry_fails` (`META-INF/versions/21/org/aspectj/...`);
  `test_loose_class_under_web_inf_classes_fails`; `test_non_war_input_is_unusable` (exit 2). Run
  `python3 -m unittest discover -s debian/assets/tests -p 'test_war_banned_packages.py'`: FAIL,
  then implement until PASS. In `debian/rules`, after line 149:
  `python3 $(CURDIR)/debian/check-war-banned-packages.py $(BUILDDIR)/carlos.war` with a one-line
  comment naming #7435.
- [ ] **Step 5: Commit** `build: remove aspectjweaver and ban AspectJ from the build and the WAR (#7435)`.

---

### Task 7: Documents and release records

**Files:**
- Create: `docs/spring-advisors.md`
- Modify: `CLAUDE.md`, `docs/release-notes-2026.08.md`, `docs/upgrade-2026.08-java-api.md`,
  `docs/unused-classes-report.md` (line 64), `scripts/coverage/floors/**`,
  `docs/testing/release-2026.08-verification.json`

- [ ] **Step 1: `docs/spring-advisors.md`.** Why CARLOS has no `@Aspect` (licence, #7435); how a
  proxy is built (one creator, registered by `<tx:annotation-driven>` /
  `@EnableTransactionManagement`, applies only infrastructure-role advisors); the chain on a REST
  proxy (audit, method security 200, transaction and cache 2147483647) and why the audit row is
  written outside the transaction; the three refusals and what each means for an operator (a second
  auto-proxy creator, for example JavaMelody's `monitoring-spring.xml`, stops start-up); how to add
  an advisor (extend `InfrastructureMethodAdvisor`, `@Component @Role(ROLE_INFRASTRUCTURE)`,
  `ObjectProvider` for early dependencies, a test that registers it with the role); how
  equivalence with the old pointcuts was proven (Tasks 1 to 4 of this plan, the oracle output in the
  PR).
- [ ] **Step 2: `CLAUDE.md`.** A short "Spring AOP Advisors" section in the style of its
  neighbours: no AspectJ (banned by `ban-aspectj`, `AspectJRemovalPolicyUnitTest` and the WAR
  check); advice is an `InfrastructureMethodAdvisor` subclass with the infrastructure role; the
  context must have exactly one auto-proxy creator or the advisors refuse to start; register it in
  hand-built test contexts with `d -> d.setRole(BeanDefinition.ROLE_INFRASTRUCTURE)`; see
  `docs/spring-advisors.md`.
- [ ] **Step 3: Release notes and upgrade guide.** In `docs/release-notes-2026.08.md`, after the
  "Each library family now ships at one version" paragraph: AspectJ is no longer in the WAR; the
  same REST calls are audited, once each, after the resource transaction, and the CDS access checks
  still read fresh data; a second Spring auto-proxy creator now stops start-up with "... needs
  exactly one auto-proxy creator ..."; a site-local `@Aspect`, `<aop:aspectj-autoproxy>` or
  `<aop:config>` no longer works and must be ported; "The CDS advisor is part of the CDS ruleset
  fingerprint, so finish or cancel CDS imports before upgrading, as for any upgrade." In
  `docs/upgrade-2026.08-java-api.md` "Subsequent removals and dependency changes": a row for
  `org.aspectj` (aspectjweaver), naming the removed `WebServiceLoggingAdvice.logAccess(ProceedingJoinPoint)`
  and `pointcut()`, `CdsFreshAuthorizationReadAspect.freshViewRead(ProceedingJoinPoint)`, the new
  `invoke(MethodInvocation)` methods and the `ObjectProvider` constructor, with a link to
  `spring-advisors.md`.
- [ ] **Step 4: `docs/unused-classes-report.md:64`**: "`@Component` infrastructure advisor
  (`InfrastructureMethodAdvisor`) on REST services". Do not edit `docs/static/javadoc` (generated,
  and already on the pre-rename `ca/openosp` paths).
- [ ] **Step 5: Coverage floors.** Run the Java lane with JaCoCo as `docs/testing/coverage-floor-policy.md`
  requires, then `python3 scripts/coverage/manage-coverage-floors.py --import-from <run.json>` with
  one `--source` for each changed Java source: `InfrastructureMethodAdvisor` (new record),
  `WebServiceLoggingAdvice` (must stay 100% lines, instructions and branches),
  `CdsFreshAuthorizationReadAspect` (expected to rise above 76.19 / 66.15 / 50.0 with Task 4's
  tests), `CdsExportCliSpringConfiguration`, `CdsCliSpringConfiguration`, `CacheConfig`,
  `CdsRulesetFingerprint`. No floor is lowered and no waiver is added; a refusal-line mapping is
  written if a changed source has one. Then
  `python3 scripts/coverage/check-coverage-floors.py --freshness-only --floors scripts/coverage/release-coverage-floors.json --base <reviewed base> --output target/freshness.json`.
  Expected: fresh.
- [ ] **Step 6: Path bindings.** In `docs/testing/release-2026.08-verification.json`, add a
  binding (workstream `T21`, check `java-all`; `debian-python` for the `debian/` paths;
  `java-cds-transfer-import` and `java-cds-transfer-export` for the CDS paths) for each changed
  production path without one: `InfrastructureMethodAdvisor.java`, `WebServiceLoggingAdvice.java`,
  `CdsFreshAuthorizationReadAspect.java`, `CdsExportCliSpringConfiguration.java`,
  `CacheConfig.java`, `spring_ws.xml`, `applicationContextREST.xml`,
  `debian/check-war-banned-packages.py`. Add the tests of this plan to the `tests` of the existing
  bindings this change touches (`pom.xml`, `applicationContext.xml`, `spring_jpa.xml`,
  `applicationContextJobs.xml`, `debian/rules`, `CdsCliSpringConfiguration.java`,
  `CdsRulesetFingerprint.java`). Run
  `python3 scripts/ci/release-scope-audit.py --inventory-only --output target/verification-tooling/scope.json`.
  Expected: no unbound path.
- [ ] **Step 7: Commit** `docs: record the AspectJ removal and the advisor wiring rules (#7435)`.

---

### Task 8: Whole-change verification

No step here changes code. A failure goes back to the task that owns the code.

- [ ] **Step 1: Static checks.**
  ```bash
  python3 scripts/legal/relicense_gpl3_headers.py --check
  for f in $(git diff --name-only --diff-filter=A origin/release/2026.08 -- '*.java' '*.py'); do head -3 "$f" | grep -q "AGPL-3.0-or-later" || echo "MISSING AGPL: $f"; done   # no output
  bash scripts/lint/check-bdd-test-naming.sh
  git grep -n -E "org\.aspectj|aspectj-autoproxy|EnableAspectJAutoProxy" -- src dependencies-lock.json   # only AspectJRemovalPolicyUnitTest
  git grep -n "org.aspectj" -- pom.xml                                     # only the ban-aspectj exclude
  git diff --stat origin/release/2026.08 -- .github database docs/static  # no output
  python3 scripts/cds-spec-crosswalk.py --check
  mvn -B -ntp compile spotbugs:spotbugs -Pspotbugs   # no finding on the three advisor classes in target/spotbugsXml.xml
  ```
- [ ] **Step 2: Full Java suite, WAR and package checks on JDK 25.**
  ```bash
  mvn -B -ntp test                                         # all unit and integration tests
  mvn -B -ntp -DskipTests clean package
  unzip -l target/*.war | grep -i aspectj                  # no output
  python3 debian/check-war-banned-packages.py target/*.war   # passes
  python3 scripts/check-war-container-apis.py target/*.war
  python3 scripts/ci/run-python-release-tests.py --start debian/assets/tests --output target/debian-python.json
  ```
- [ ] **Step 3: The real command-line contexts.** `python3 scripts/ci/run-cds-native-tier.py --maven mvn`
  (the MariaDB tier, which starts both real CLI configurations, including
  `CdsExportCliBootstrapMariaDbIntegrationTest` and `CdsImportCoordinatorMariaDbIntegrationTest`).
  Expected: PASS.
- [ ] **Step 4: A running CARLOS.** Deploy the WAR (devcontainer: `make install`, `server log`).
  Expected in the log: the root context starts, no "auto-proxy creator" refusal. Signed in as
  `carlosdoc`, call `GET /carlos/ws/rs/status/checkIfAuthed` (an inner service bean of the `/rs`
  JAX-RS server, which no model context covered) twice, then
  `SELECT action, provider_no FROM log WHERE action LIKE 'REST WS:%' ORDER BY dateTime DESC LIMIT 3`:
  exactly two new rows `REST WS: StatusService.checkIfAuthed` with `carlosdoc`'s provider number.
  Open a CDS export page as an administrator (the access check path) and confirm it loads. Run
  `npm run test:login-playwright` (environment variables as `CLAUDE.md` describes).
- [ ] **Step 5: Pull request text** for the one PR to `release/2026.08`: what was removed and why;
  the oracle's last result from Task 4 (pair counts, both matchers equal), which stands in for the
  issue's "oracle merged first" because the oracle cannot outlive the jar in a single PR; the
  wiring test's creator before and after; the operator-facing effects (a second creator refuses to
  start, a site `@Aspect` must be ported, the CDS fingerprint changes); the AGPL header on new
  files; what was not run, if anything.

---

## Owner decisions

Decided on 2026-12-21:

1. **Target branch:** `release/2026.08`.
2. **Pull requests:** one. The Task 4 oracle result goes in its description (Task 8 step 5).
3. **Base class:** `config.InfrastructureMethodAdvisor` and the `*Advisor` naming row, as planned.
4. **Licence of new files:** `AGPL-3.0-or-later` where the file is original, otherwise
   `GPL-3.0-or-later` (Global Constraints).

Still open:

5. **What guards the list of audited REST methods once AspectJ is gone.** Until Task 6 the oracle
   compares the new rule with AspectJ over every class. Without the jar it cannot run, so Task 6
   deletes it. The choices for what replaces it:
   - **A. Nothing beyond the rule's own tests (this plan as written).** The edge-case fixtures pin
     the rule. A new REST method is audited automatically. A REST class moved out of
     `webserv.rest` (into a subpackage, say) stops being audited without any test failing, as it
     would today.
   - **B. A method list.** Save the oracle's last output (about 300 lines) as a test fixture; a test
     fails whenever the advised methods differ from it. Every added, renamed or removed REST
     method then needs a matching line in the list.
   - **C. A class list.** A test reads the JAX-RS servers in `spring_ws.xml` and
     `applicationContextREST.xml` and requires every published resource class to be either audited
     or named on a short "not audited" list. Today that list holds four: `webserv.oauth.OAuthStatusService`
     (published at `/ws/services`) and the three OAuth handshake endpoints at `/ws/oauth`. Only a
     new resource class touches the test, not a new method. Whether those four should be audited
     is a separate question; this change keeps today's behaviour.
