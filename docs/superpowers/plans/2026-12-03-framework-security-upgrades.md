# Framework Security Upgrades (Struts 7.5.1, Spring 7.0.11, Spring Security 7.1.3, Tomcat 11.0.29) Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Close the framework security advisories (Struts CVE-2026-133642/-133637, Tomcat CVE-2026-116830/-121649, the Spring 7.0.11 and Spring Security 7.1.3 advisories) in CARLOS and its podman image, without a behaviour change that fails silently.

**Architecture:** Version bumps go through the existing build guards: the property in `pom.xml`, `make lock`, the `require-converged-dependencies` enforcer and `StrutsGlobalConfigUnitTest`. Struts 7.5 now selects the action from the container-decoded servlet path (S2-086). The two filters that make path-keyed security decisions currently read the raw request URI, so they move to the same container path through one shared helper. Podman and the Debian package move their Tomcat runtimes to the newest release each channel actually offers.

**Tech Stack:** Maven 3, Java 25, Struts 7.5.1, Spring 7.0.11, Spring Security 7.1.3, Tomcat 11.0.29, JUnit 5, Mockito, Spring `MockHttpServletRequest`, Debian packaging, Podman Containerfiles.

**Spec:** the framework upgrade request in this session (upgrade Struts 7.4.0 → 7.5.0+, Tomcat 11.0.27 → 11.0.30+, Spring 7.0.10 → 7.0.11+, Spring Security 7.1.2 → 7.1.3+), the user's decisions (Tomcat 11.0.29 is acceptable; one PR each to `carlos-emr/carlos` targeting `main` and to `carlos-emr/carlos-podman`; include podman and the deb), and the release facts recorded below.

## Global Constraints

- Struts `7.5.1`, not `7.5.0`: 7.5.0 trims whitespace from String parameters (WW-5871), and 7.5.1 reverts that.
- Spring Framework `7.0.11`; Spring Security `7.1.3`; `micrometer-bom` `1.17.3` (the version Spring Security 7.1.3 declares).
- Caffeine `3.3.1` (the version Struts 7.5.1 declares). OGNL stays `3.4.17`, which Struts 7.5.1 now ships itself.
- Tomcat `11.0.29`. 11.0.30 is not published to Maven Central, the Apache archive or Docker Hub. Its only CVE (CVE-2026-133325, TLS-PSK clustering) does not affect 11.0.27 and is not configured by CARLOS.
- `.github/**` is write-denied for agents (`.claude/settings.json`). The CI evidence pins of Tomcat 11.0.27 in `.github/workflows/maven-project.yml` and `scripts/ci/run-main-release-wire-compatibility.py` are a fixed, hash-reviewed comparison runtime, not `tomcat.version`. Leave them and say so in the PR.
- Debian: Ubuntu 26.04's newest `tomcat11` is `11.0.27~us1-0ubuntu1~26.04.1` (resolute-security, 2026-11-23). The floor may not exceed a version the archive serves.
- Podman: the CARLOS image builds and runs CARLOS `main`, which targets Java 25 (`<release>25</release>`, #3802). The drugref image runs drugref2026, which targets Java 21.
- Every PR body ends with the Claude Code footer. Commits use Conventional Commits.

## Review Focus

1. A GET to a percent-encoded mutator route (`/carlos/tickler/%61ddTickler`) must still be refused by `HttpMethodGuardFilter`; Struts 7.5 now decodes and dispatches it. → Task 4 test.
2. An unauthenticated request whose raw URI starts with an exempt prefix but decodes elsewhere (`/carlos/ws/%2e%2e/admin/x`) must not skip `LoginFilter`. → Task 4 test.
3. A cross-site POST navigation to an action now gets 403 from `fetchMetadata` (S2-080). No inbound cross-site POST flow (SSO, payment return) exists in `web.xml` or the `struts*.xml` files, so the stricter default is kept. → Task 3 note in the PR.
4. Whitespace-only input bound to a boxed `Integer`/`Boolean` property now becomes `null` (WW-3666). Of the 1,413 `@StrutsParameter` sites, 25 are boxed; String targets keep their whitespace on 7.5.1. → Task 3 runs the existing `*StrutsBinding*` tests.
5. A refreshed podman image must still build CARLOS `main`; a JDK 21 builder cannot compile `release 25`. → Task 6.

---

### Task 1: Spring Framework 7.0.11, Spring Security 7.1.3

**Files:**
- Modify: `pom.xml` (`spring.version`, `spring-security.version`, `micrometer-bom` version and its comment)
- Modify: `dependencies-lock.json` (regenerated)

- [ ] **Step 1:** Set `<spring.version>7.0.11</spring.version>`, `<spring-security.version>7.1.3</spring-security.version>`, and `micrometer-bom` to `1.17.3`; the comment names "Spring Security 7.1.3".
- [ ] **Step 2:** Run `mvn se.vandmo:dependency-lock-maven-plugin:lock`. Expected: the lock diff contains only `org.springframework*` → 7.0.11 / 7.1.3 and `io.micrometer*` → 1.17.3.
- [ ] **Step 3:** Run `mvn -q validate`. Expected: BUILD SUCCESS (convergence rules hold).
- [ ] **Step 4:** Commit `fix(deps): upgrade Spring Framework to 7.0.11 and Spring Security to 7.1.3`.

### Task 2: Tomcat 11.0.29 compile/test pin

**Files:**
- Modify: `pom.xml` (`tomcat.version` and its comment)
- Modify: `dependencies-lock.json`

- [ ] **Step 1:** Set `<tomcat.version>11.0.29</tomcat.version>`.
- [ ] **Step 2:** Run `make lock` (the same plugin goal as Task 1) and `mvn -q validate`. Expected: only `org.apache.tomcat*` entries move, and validate succeeds.
- [ ] **Step 3:** Commit `fix(deps): compile and test against Tomcat 11.0.29`.

### Task 3: Struts 7.5.1

**Files:**
- Modify: `pom.xml` (`struts.version`, `caffeine` 3.3.1, OGNL comment)
- Modify: `src/main/webapp/WEB-INF/classes/struts.xml` (`carlosDefaultStack`, `carlosBasicStack`)
- Modify: `dependencies-lock.json`
- Test: `src/test/java/io/github/carlos_emr/carlos/app/StrutsGlobalConfigUnitTest.java` (existing; it is the failing test)

- [ ] **Step 1:** Set `<struts.version>7.5.1</struts.version>` and Caffeine `3.3.1`. Run `mvn -Dtest=StrutsGlobalConfigUnitTest test`. Expected: FAIL in `shouldInheritExceptionLogging_fromCarlosDefaultPackage`, because the stock `defaultStack`/`basicStack` now carry `actionExtension`.
- [ ] **Step 2:** Add `<interceptor-ref name="actionExtension"/>` directly after `httpMethod` in both CARLOS stacks, mirroring the stock stacks. Update the OGNL comment: Struts 7.5.1 itself ships 3.4.17, and the pin stays as a floor.
- [ ] **Step 3:** Re-run `StrutsGlobalConfigUnitTest`, every `*StrutsBinding*IntegrationTest`, every test that builds a real `Dispatcher` (`CdsWebContractUnitTest`, `BcCompatibilityRoutesUnitTest`, `GroupNoteSelect2ActionUnitTest`, `NoteBrowserDocumentMutationStrutsConfigUnitTest`, `Pregnancy2ActionUnitTest`), `MutatorActionGetRejectionContractUnitTest` and `RequestBoundaryFilterOrderIntegrationTest`. Expected: PASS.
- [ ] **Step 4:** Regenerate the lock and run `validate`. Commit `fix(deps): upgrade Struts to 7.5.1 (S2-080..S2-088)`.

### Task 4: Key path-based security filters on the container path Struts 7.5 dispatches

**Files:**
- Create: `src/main/java/io/github/carlos_emr/carlos/app/ContainerRequestPath.java`
- Create: `src/test/java/io/github/carlos_emr/carlos/app/ContainerRequestPathUnitTest.java`
- Modify: `src/main/java/io/github/carlos_emr/carlos/app/HttpMethodGuardFilter.java` (path derivation around line 453)
- Modify: `src/main/java/io/github/carlos_emr/carlos/sec/LoginFilter.java` (`requestURI` at line 389)
- Test: `src/test/java/io/github/carlos_emr/carlos/app/HttpMethodGuardFilterUnitTest.java`, `src/test/java/io/github/carlos_emr/carlos/sec/LoginFilterUnitTest.java`
- Added by the final review and the PR review (same helper, same class of bug):
  - `CarlosCsrfGuardFilter.java`: CSRF validation sees the container path (`;.ico` and `/ws/..;` exemption bypasses). Tests: `CsrfGuardContainerPathIntegrationTest`, `CsrfGuardContainerPathTomcatIntegrationTest`.
  - `RateLimitFilter.java`: the rate tier is chosen from the container path (`/%6cogin`). Test: `RateLimitFilterTest.shouldMatchLoginRate_whenLoginPathIsPercentEncoded`.
  - `ResponseDefaultsFilter.java`: `no-store` is decided from the container path (`action;x.png`). Test: `ResponseDefaultsFilterUnitTest`.
  - `UserActivityFilter.java`: asks `LoginFilter` about the container path so the two timers agree (#5305). Test: `UserActivityFilterUnitTest.shouldNotRecordActivity_whenExemptPathIsPercentEncoded`.
  - `struts.xml`: `carlos-default` maps the fetchMetadata `"403"` result to an HTTP 403. Tests: `StrutsGlobalConfigUnitTest.shouldMapFetchMetadataRefusal_toForbiddenStatus`, `EncodedPathGuardStrutsIntegrationTest.shouldRefuseWithForbidden_forCrossSitePostNavigation`.

**Interfaces:**
- Produces: `public static String ContainerRequestPath.of(HttpServletRequest request)`. Returns `servletPath + pathInfo` (each null → ""), the decoded and normalised in-context path that Tomcat mapped and Struts 7.5 `RequestUtils.getUri` reads. When the container supplied neither (mocks, which never happens in Tomcat), it returns `getRequestURI()` with the context path removed.

- [ ] **Step 1: Write the failing tests**
  - `ContainerRequestPathUnitTest.shouldReturnDecodedContainerPath_forDefaultServletRequest`: requestURI `/carlos/tickler/%61ddTickler`, servletPath `/tickler/addTickler` → `/tickler/addTickler`.
  - `shouldJoinServletPathAndPathInfo_forPrefixMappedServlet`: servletPath `/ws`, pathInfo `/rs/status` → `/ws/rs/status`.
  - `shouldFallBackToRawPathWithoutContext_whenContainerPathMissing`: requestURI `/carlos/login`, servletPath `""`, pathInfo null → `/login`.
  - `HttpMethodGuardFilterUnitTest.shouldBlockGet_whenMutatorActionNameIsPercentEncoded`: GET, requestURI `/carlos/tickler/%61ddTickler`, servletPath `/tickler/addTickler` → same rejection the plain `/carlos/tickler/addTickler` GET gets; `chain` is never invoked.
  - `LoginFilterUnitTest.shouldRejectUnauthenticatedRequest_whenEncodedDotSegmentLeavesExemptPrefix`: GET with no session, requestURI `/carlos/ws/%2e%2e/admin/secret`, servletPath `/admin/secret` → chain not invoked.
- [ ] **Step 2:** Run the three test classes. Expected: FAIL (the class is missing, and both filters pass the request through).
- [ ] **Step 3:** Implement `ContainerRequestPath.of`. In `HttpMethodGuardFilter`, derive `path` from it; keep the null-byte rejection, applied to both the raw URI and the container path, and keep `normalizePath`. In `LoginFilter`, set `requestURI = contextPath + ContainerRequestPath.of(httpRequest)`. Comment why: Struts 7.5 (S2-086) dispatches the container path.
- [ ] **Step 4:** Run the three classes, `UserActivityFilter*Test` and `RequestBoundaryFilterOrderIntegrationTest`. Expected: PASS.
- [ ] **Step 5:** Commit `fix(security): key method and login guards on the container path Struts 7.5 dispatches`.

### Task 5: Debian package Tomcat floor

**Files:**
- Modify: `debian/control` (`tomcat11-common`, `libtomcat11-java` floors)
- Modify: `debian/carlos-emr.README.Debian` (Tomcat source and update note)
- Test: any `debian/assets/tests/` contract that reads `debian/control`

- [ ] **Step 1:** Raise both floors to `(>= 11.0.27~us1-0ubuntu1~26.04.1)`. Debian-proper `11.0.27-1` and later still satisfy it, because `11.0.27` sorts after `11.0.27~us1`.
- [ ] **Step 2:** Add a README.Debian note: Tomcat comes from Ubuntu's `libtomcat11-java`; upstream 11.0.29's fixes arrive through Ubuntu security updates; keep `resolute-security` enabled; `apt-get install --only-upgrade libtomcat11-java tomcat11-common`.
- [ ] **Step 3:** Run `python3 -m pytest debian/assets/tests -q` (or the suite's documented runner). Expected: PASS. Commit `fix(debian): require Ubuntu's patched Tomcat 11.0.27 security update`.

### Task 6: carlos-podman image refresh (separate repository and PR)

**Files:**
- Modify: `carlos-podman/Containerfile` (build stage `maven:3.9-eclipse-temurin-25@…`, `download` and runtime stages `tomcat:11.0-jdk25-temurin@…`, header comment)
- Modify: `carlos-podman/Containerfile.drugref` (`tomcat:11.0-jre21-temurin@…` refreshed digest only)
- Modify: `carlos-podman/README.md` (stack lines that name JDK 21 for the CARLOS image)

- [ ] **Step 1:** Resolve the current multi-arch index digests of `tomcat:11.0-jdk25-temurin`, `maven:3.9-eclipse-temurin-25` and `tomcat:11.0-jre21-temurin`, and confirm each image's `TOMCAT_VERSION=11.0.29`. Keep the floating `11.0-…` tag so the weekly freshness job still reports 11.0.30.
- [ ] **Step 2:** Check the JVM options the image or ansible templates pass for flags JDK 25 removed. Expected: none, or each removed flag dropped.
- [ ] **Step 3:** Run `tests/run-tests.sh` (ruff, mypy, pytest unit). Expected: PASS.
- [ ] **Step 4:** Commit `fix(image): run CARLOS on Tomcat 11.0.29 with JDK 25`, push, and open a PR to `main`.

### Task 7: Verification gate and PR for carlos

- [ ] **Step 1:** Run `mvn -q validate`, `mvn test-compile`, then the full unit suite `mvn test -Dgroups=unit` and the targeted integration tests from Tasks 3–4. Record failures verbatim; compare any failure against `main` before attributing it.
- [ ] **Step 2:** Run `mvn -Pjspc package -DskipTests` and `python3 scripts/check-war-container-apis.py <war>`. Expected: PASS.
- [ ] **Step 3:** Update the stated framework versions in `CLAUDE.md` and `GEMINI.md` (Struts, Spring, Spring Security only). `.github/` agent files are write-denied; list them in the PR.
- [ ] **Step 4:** Push `claude/serene-carson-cntcwj` and open the PR to `main`. The body lists the CVEs, every behaviour change, what was verified, and what was not run here (Tomcat/Playwright login check, UI suite).
