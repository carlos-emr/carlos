# AUTH-HIGH-06 FacilityManager Privilege Escalation Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

> **Status:** the 2026.08 line is still exploitable until PR 1 merges. The defect itself is already public as issue #2342 and PR #2375; see Decision 2 before opening PR 1.

**Goal:** Stop any authenticated user from creating, overwriting or disabling Facility records through `/FacilityManager`, then remove the duplicate action that caused the gap.

**Architecture:** Two pull requests. PR 1 closes the hole on the 2026.08 release line by backporting the guard `develop` already carries (#2375, commit `4412a5e9`): `_admin` read for the pages, `_admin` write plus POST-only for `delete` and `save`. PR 2, on `develop`, deletes the legacy `facility.FacilityManager2Action` with its JSPs and route, and points its one menu link and two browser checks at the surviving `/PMmodule/FacilityManager`.

**Tech Stack:** Java 25, Struts 7.1.1 (`*2Action`, Spring object factory), Spring 7, JUnit 5 + Mockito + AssertJ, Playwright browser checks (`scripts/*-playwright-checks.js`, manifest `scripts/playwright-suite.json`).

**Spec:** the AUTH-HIGH-06 finding, reproduced in [Appendix A](#appendix-a-the-finding).

## What the survey found

| Branch | `/FacilityManager` (legacy) | `/PMmodule/FacilityManager` |
| --- | --- | --- |
| `release/2026.08` (`f493bf71`) and `main` (`c516ede1`, published `2026.08.0-beta10`) | **No privilege check. Exploitable as the finding describes.** | `_admin` r/w + POST-only (#6259) |
| `develop` (`71f8b8eb`, `2026.09.0-alpha1-SNAPSHOT`) | Already fixed: `_admin` r/w + POST-only (#2375, 2026-09-13, closed issue #2342) | `_admin` r/w; in-action POST-only arrives when `release/2026.08` is forward-merged |

- The finding is issue #2342 again. Its fix landed on `develop` after the 2026.08 line was cut and was never carried to that line.
- A trial `git cherry-pick -n 4412a5e9` onto `origin/release/2026.08` applied cleanly to the action, the Struts mapping and the new unit test; the action and the test came out byte-identical to `develop`'s. Only the contract-test file conflicted (it has drifted between the lines).
- The release line can wire the backported action: `spring_managers.xml` scans `io.github.carlos_emr.carlos` broadly, and 21 actions there are already mapped by Spring bean name.
- No `_admin.facility` security object exists or is seeded; `_admin` is the object both the legacy JSPs and the PMmodule action use.
- The legacy route has one live caller, `WEB-INF/jsp/admin/admin.jsp:734` ("Manage Facilities"). The entry in the current Administration shell (`administration/leftNav.jspf:695`) is commented out.
- Two core-tier browser checks, both run with CAISI off, read `/FacilityManager`: `el-jstl-pages` and `login-facility-chooser`.
- Not verified here: nothing was compiled or run. This cloud container has JDK 21 and the build needs 25, so every Maven and browser step below runs in the devcontainer or CI.

## Decisions needed before Task 1

1. **Target branch for PR 1.** `docs/release-process.md` and `SECURITY.md` say a security fix for a supported release starts from and targets `release/2026.08`, then is forward-merged. The plan assumes that. This session's branch `claude/tender-galileo-tnf95g` was cut from `main`, which is ahead of `release/2026.08`, and it cannot be re-pointed without a force push. Starting from the release line therefore needs approval for a new branch, `claude/auth-high-06-facility-manager`. If fixes for this beta are being landed on `main` directly (as #6492 was), the same three-file change applies unchanged there; set `BASE=main` in Task 1 and keep this session's branch.
2. **Embargo.** The repository is public. A normal PR discloses the bug the moment it is pushed. If any site runs a 2026.08 beta with untrusted low-privilege logins, land PR 1 through the private security-advisory workflow instead; the tasks are the same.

## Global Constraints

- Security object `_admin`: right `r` for `list`, `edit`, `add` (and PMmodule `view`); right `w` for `delete` and `save`.
- Failed checks throw `SecurityException("missing required sec object (_admin)")` (paren form).
- `delete` and `save` accept POST only. Any other verb answers 405 with `Allow: POST` before any DAO call.
- PR 1 keeps `FacilityManager2Action.java` and `FacilityManager2ActionUnitTest.java` byte-identical to commit `4412a5e98f8dc37763f1b0dc0845f2eed5d673e3`, so the forward merge into `develop` is a no-op for them.
- PR 1 does not touch `MutatorActionGetRejectionContractUnitTest.java`. `develop` already registers the class there, and a second registration arriving by forward merge would put a duplicate element in a `Set.of(...)`, which throws at class initialisation.
- PR 1 leaves the target branch's `pom.xml` version and SCM tag untouched.
- No force push, amend or rebase. Stage files by name; never `git add -A`.
- Test names: `should<Action>_<context>`, exactly one underscore. Fixture names start with `FAKE`.
- Commit messages: Conventional Commits, ending with the session's attribution lines.

## Review Focus

1. A login without `_admin` POSTs `method=save` with its own valid CSRF token and the `facility.id` of an existing facility. Expected: the application's 403, the row unchanged, no new row. Pinned by Task 3 (deployed server) and by `shouldDenyMutation_whenAdminWriteMissing` in Task 2.
2. A read-only administrator (`_admin` r, no w) opens list, edit and add, then tries save and delete. Expected: pages render; both writes are refused with no DAO call. Pinned by Task 2's backported tests and Task 5's new ones.
3. `method` spelled `SAVE`, `Delete` or `save ` by a login holding only `_admin` r. Expected: the list page, never a write. The guard and the dispatch use the same exact-match test today; Task 5 pins that on the surviving action so neither can be loosened alone.
4. A real administrator opens the facility list after the route's wiring changes: Spring bean name on the release line (Task 2), `/PMmodule/FacilityManager` with CAISI off on `develop` (Task 6). Expected: HTTP 200 with the facility table. Unit tests with mocks cannot show this; the `el-jstl-pages` and `login-facility-chooser` browser checks do, and each task runs them.
5. A bookmark to `/FacilityManager` after PR 2. Expected: HTTP 404 from the application, no write. Pinned by Task 7's update to the Task 3 check.

---

# Part A: PR 1, security fix on the release line

### Task 1: Start the topic branch

**Files:** none.

**Interfaces:**
- Produces: a local branch based on `BASE` (default `release/2026.08`) with commit `4412a5e9` fetched.

- [ ] **Step 1: Fetch the lines and the reference commit**

```bash
git fetch origin release/2026.08 develop 4412a5e98f8dc37763f1b0dc0845f2eed5d673e3
```

- [ ] **Step 2: Create the branch from `BASE`**

With Decision 1 = `release/2026.08`:

```bash
git checkout -b claude/auth-high-06-facility-manager origin/release/2026.08
```

With Decision 1 = `main`: stay on `claude/tender-galileo-tnf95g`.

- [ ] **Step 3: Confirm the starting state is the vulnerable one**

Run: `grep -c "hasPrivilege" src/main/java/io/github/carlos_emr/carlos/facility/FacilityManager2Action.java`
Expected: `0`

### Task 2: Backport the guard from #2375

**Files:**
- Create: `src/test/java/io/github/carlos_emr/carlos/facility/FacilityManager2ActionUnitTest.java` (blob from `4412a5e9`)
- Modify: `src/main/java/io/github/carlos_emr/carlos/facility/FacilityManager2Action.java` (whole file replaced by the blob from `4412a5e9`)
- Modify: `src/main/webapp/WEB-INF/classes/struts-login.xml:113`

**Interfaces:**
- Produces: `FacilityManager2Action(FacilityDao facilityDao, SecurityInfoManager securityInfoManager)`, a prototype-scoped Spring bean named `facilityManager2Action` (`FacilityManager2Action.SPRING_BEAN_NAME`). `execute()` checks `_admin` `r`, or `w` when `method` is exactly `delete` or `save`; a non-POST `delete`/`save` returns `NONE` after `sendError(405)` with `Allow: POST`.

- [ ] **Step 1: Bring in the failing test**

```bash
git checkout 4412a5e98f8dc37763f1b0dc0845f2eed5d673e3 -- \
  src/test/java/io/github/carlos_emr/carlos/facility/FacilityManager2ActionUnitTest.java
```

It holds six tests: `shouldDenyList_whenAdminReadMissing`, `shouldDenyMutation_whenAdminWriteMissing` (`delete`, `save`), `shouldRejectMutation_whenHttpMethodIsNotPost` (`delete`/`save` × `GET`/`HEAD`), `shouldRenderAddForm_whenRequestedByGet`, `shouldRenderList_forBareGet`, `shouldDisableFacility_onAuthorizedDeletePost`.

- [ ] **Step 2: Run it to see it fail**

Run: `mvn -q test -Dtest=FacilityManager2ActionUnitTest`
Expected: test compilation fails; the action has no `(FacilityDao, SecurityInfoManager)` constructor.

- [ ] **Step 3: Bring in the guarded action**

```bash
git checkout 4412a5e98f8dc37763f1b0dc0845f2eed5d673e3 -- \
  src/main/java/io/github/carlos_emr/carlos/facility/FacilityManager2Action.java
```

- [ ] **Step 4: Map the route to the Spring bean**

In `src/main/webapp/WEB-INF/classes/struts-login.xml`, change only the `class` attribute of the `FacilityManager` action:

```xml
<action name="FacilityManager" class="facilityManager2Action" method="execute">
```

Struts would otherwise instantiate the class itself and fail: it no longer has a no-arg constructor.

- [ ] **Step 5: Run the test to see it pass**

Run: `mvn -q test -Dtest=FacilityManager2ActionUnitTest`
Expected: 10 tests run (six methods, two parameterized), 0 failures.

- [ ] **Step 6: Confirm parity with `develop`**

```bash
git diff --stat origin/develop -- \
  src/main/java/io/github/carlos_emr/carlos/facility/FacilityManager2Action.java \
  src/test/java/io/github/carlos_emr/carlos/facility/FacilityManager2ActionUnitTest.java
git diff origin/develop -- src/main/webapp/WEB-INF/classes/struts-login.xml | grep 'name="FacilityManager"'
```

Expected: both commands print nothing.

- [ ] **Step 7: Run the wider suites that load Struts and Spring configuration**

Run: `make install --run-unit-tests`
Expected: BUILD SUCCESS. This also deploys the WAR for Step 8.

- [ ] **Step 8: Confirm an administrator still reaches the page on the deployed build**

Run: `node scripts/el-jstl-pages-playwright-checks.js && node scripts/login-facility-chooser-playwright-checks.js`
Expected: both report success; each requests `/FacilityManager` as `carlosdoc` and requires HTTP 200 with the facility rows. A failure here with a `NoSuchBeanDefinitionException` in `server log` means the bean was not scanned.

- [ ] **Step 9: Commit**

```bash
git add src/main/java/io/github/carlos_emr/carlos/facility/FacilityManager2Action.java \
        src/test/java/io/github/carlos_emr/carlos/facility/FacilityManager2ActionUnitTest.java \
        src/main/webapp/WEB-INF/classes/struts-login.xml
git commit -m "fix(facility): require _admin and POST for FacilityManager writes

Backport of #2375 (4412a5e9) to the 2026.08 line. The action and its unit
test are identical to develop's so the forward merge is a no-op for them."
```

### Task 3: Prove the refusal on a deployed server

**Files:**
- Create: `scripts/authz-facility-manager-playwright-checks.js`
- Modify: `scripts/playwright-suite.json` (one entry, inserted directly after the `admin-facility-disable` entry)

**Interfaces:**
- Consumes: `authzReadFixture({sql, marker, provider, testUser})` with `addLogin(roleName)`, `addFacility(label)` (returns `{id, name}`; the row's `description` is the run marker) and `cleanup()`; `signIn(session, login)`, `probe(context, url, {method, allowPost})`, `refusedByApp(result)`, `classify(result)` and `urlFor(config, route)` from `scripts/lib/authz-read-probe.js`. `scripts/authz-read-admin-objects-playwright-checks.js` shows the sign-in and probe calls; `scripts/flowsheet-patient-customization-playwright-checks.js` shows a POST probe with `allowPost: true`.
- Produces: `ROUTES`, an exported array; Task 7 edits it.

- [ ] **Step 1: Write the check**

Structure, with `runWorkflow('authz-facility-manager', workflow, {openPatient: false})`:

```js
const ROUTES = ['FacilityManager', 'PMmodule/FacilityManager'];
```

Fixtures: `owned = fixture.addFacility('D')`; `nurse = await signIn(s, fixture.addLogin('nurse'))` (the seeded `nurse` role holds no `_admin` object); `created = owned.name + 'X'`. Register cleanup first: `fixture.cleanup()` plus `DELETE FROM Facility WHERE name=<created> AND description=<marker>`, so a vulnerable build leaves nothing behind.

Steps and assertions, each run for every entry of `ROUTES`:

| Step name | Request as the nurse | Assert |
| --- | --- | --- |
| `a login without _admin is refused the facility pages` | GET `<route>`, `<route>?method=edit&id=<owned.id>`, `<route>?method=add` | `refusedByApp(result)` for each |
| `a login without _admin cannot disable a facility` | POST `<route>?method=delete&id=<owned.id>` | `refusedByApp(result)`; `SELECT disabled FROM Facility WHERE id=<owned.id>` is `0` |
| `a login without _admin cannot create a facility` | POST `<route>?method=save&facility.name=<created>&facility.description=<marker>` | `refusedByApp(result)`; `SELECT COUNT(*) FROM Facility WHERE name=<created>` is `0` |
| `a login without _admin cannot overwrite a facility` | POST `<route>?method=save&facility.id=<owned.id>&facility.name=<created>&facility.description=<marker>` | `refusedByApp(result)`; `SELECT name FROM Facility WHERE id=<owned.id>` is `owned.name` |

Assert the database after every write, not only the response. On a vulnerable build the legacy route performs the write and then its JSP redirects to `/securityError`, so the response alone looks like a refusal.

If `probe` does not suit a POST that may write, call `authenticatedProbe` from `scripts/lib/authenticated-probe.js` directly, as the flowsheet check does.

Final step, `the full-privilege login is served the legacy list`: `classify(await probe(s.context, urlFor(s.config, 'FacilityManager')))` is `'served'`. It is the control that shows the refusals above are about the role.

Export `{workflow, ROUTES}`.

- [ ] **Step 2: Register it**

Add to `scripts/playwright-suite.json`, after `admin-facility-disable`:

```json
{
  "name": "authz-facility-manager",
  "script": "scripts/authz-facility-manager-playwright-checks.js",
  "tiers": ["core"],
  "assertsDatabase": true,
  "mutates": ["Facility"],
  "provinces": ["all"],
  "timeoutSec": 300,
  "env": ["TEST_PASSWORD", "TEST_PIN", "MYSQL_PASSWORD"],
  "fixtures": "One marker-owned enabled Facility and one throwaway nurse login, both removed and verified by authzReadFixture.cleanup(); a row a vulnerable build would create is deleted by marker.",
  "notes": "AUTH-HIGH-06 / #2342: a login without _admin is refused the facility list, edit and add pages and cannot disable, create or overwrite a Facility through /FacilityManager or /PMmodule/FacilityManager, each write sent with the login's own CSRF token; the full-privilege login is served the list as the control."
}
```

- [ ] **Step 3: See it fail against the unfixed build**

Deploy the commit before Task 2 (`git stash` is not needed: check out `BASE` in a second worktree and `make install` there), then run `node scripts/authz-facility-manager-playwright-checks.js`.
Expected: FAIL at `a login without _admin cannot disable a facility` for route `FacilityManager`.

- [ ] **Step 4: See it pass against the Task 2 build**

Run: `make install && node scripts/authz-facility-manager-playwright-checks.js`
Expected: every step passes; the cleanup step reports no owned rows left.

- [ ] **Step 5: Run the manifest validation**

Run: `node --test scripts/playwright-pin-validation.test.js`
Expected: pass.

- [ ] **Step 6: Commit**

```bash
git add scripts/authz-facility-manager-playwright-checks.js scripts/playwright-suite.json
git commit -m "test(facility): browser check that facility administration refuses a login without _admin"
```

### Task 4: Open PR 1

**Files:** none.

- [ ] **Step 1: Check the forward merge will not conflict on these paths**

```bash
git merge-tree --write-tree --name-only --no-messages origin/develop HEAD \
  | grep -E "facility/FacilityManager2Action|struts-login.xml" || echo "clean on the fix's paths"
```

Expected: `clean on the fix's paths`. The command lists conflicted files only; conflicts elsewhere belong to changes already on the release line. It needs full history (`git fetch --unshallow origin` in a shallow clone).

- [ ] **Step 2: Push and open the PR against `BASE`**

Title: `fix(facility): require _admin and POST for FacilityManager writes`. Body: what the route allowed, the two commits, the test evidence from Tasks 2 and 3, that it backports #2375 for the 2026.08 line, that the contract-manifest registration is left to `develop` on purpose, and that PR 2 will remove the duplicate on `develop`. End with the session's PR attribution. Opening the PR needs the user's go-ahead (Decision 2).

---

# Part B: PR 2, remove the duplicate on `develop`

**Precondition:** PR 1 is merged and `release/2026.08` has been forward-merged into `develop`. Branch from the resulting `develop`.

### Task 5: Pin the surviving action

**Files:**
- Modify: `src/test/java/io/github/carlos_emr/carlos/PMmodule/web/admin/PmmoduleJspMigrationActionRoutingTest.java`
- Modify: `src/test/java/io/github/carlos_emr/carlos/app/contract/MutatorActionGetRejectionContractUnitTest.java`

**Interfaces:**
- Consumes: the test class's existing `newFacilityManagerAction()`, `executeAction(action)`, `denyPrivilege(object, right)`, `verifySecurityCheck(object, right)`, `addRequestParameter(name, value)` and its `facilityDao` mock.

- [ ] **Step 1: Confirm the precondition**

Run: `grep -c '"POST".equals(request.getMethod())' src/main/java/io/github/carlos_emr/carlos/PMmodule/web/admin/FacilityManager2Action.java`
Expected: `1`. If `0`, the forward merge has not landed; stop.

- [ ] **Step 2: Add the three tests**

```java
@Test
@DisplayName("FacilityManager should reject save for read-only admin access")
void shouldRejectFacilitySave_withoutWritePrivilege() {
    getMockRequest().setMethod("POST");
    addRequestParameter("method", "save");
    denyPrivilege("_admin", "w");
    FacilityManager2Action action = newFacilityManagerAction();
    Facility posted = new Facility("FAKE facility", "FAKE contact");
    posted.setId(5);
    action.setFacility(posted);

    assertThatThrownBy(() -> executeAction(action))
        .isInstanceOf(SecurityException.class)
        .hasMessage("missing required sec object (_admin)");
    verifyNoInteractions(facilityDao);
    verifySecurityCheck("_admin", "w");
}

@Test
@DisplayName("FacilityManager should reject the list without admin read access")
void shouldRejectFacilityList_withoutReadPrivilege() {
    denyPrivilege("_admin", "r");

    assertThatThrownBy(() -> executeAction(newFacilityManagerAction()))
        .isInstanceOf(SecurityException.class)
        .hasMessage("missing required sec object (_admin)");
    verifyNoInteractions(facilityDao);
}

@ParameterizedTest(name = "method={0} must not write under read-only access")
@ValueSource(strings = {"SAVE", "Save", "save ", "Delete", "DELETE", "delete "})
void shouldRenderList_forNonCanonicalMutationMethod(String method) throws Exception {
    getMockRequest().setMethod("POST");
    addRequestParameter("method", method);
    addRequestParameter("id", "5");
    denyPrivilege("_admin", "w");

    assertThat(executeAction(newFacilityManagerAction())).isEqualTo("list");
    verify(facilityDao, never()).merge(any());
    verify(facilityDao, never()).persist(any());
    verifySecurityCheck("_admin", "r");
}
```

- [ ] **Step 3: Run them**

Run: `mvn -q test -Dtest=PmmoduleJspMigrationActionRoutingTest`
Expected: pass. These pin behaviour the action already has; a failure means the action differs from what this plan read, so stop and report.

- [ ] **Step 4: Register the action in the GET-rejection contract**

In `MutatorActionGetRejectionContractUnitTest.java`, add `"io.github.carlos_emr.carlos.PMmodule.web.admin.FacilityManager2Action"` to `CONDITIONAL_MUTATORS` and to `IN_SCOPE_EXPLICIT_CLASSES`, each with the comment:

```java
// Facility administration: list/view/edit/add render on GET; method=delete and
// method=save are POST-only. Focused cases in PmmoduleJspMigrationActionRoutingTest.
```

Leave the legacy class's two entries in place until Task 7.

- [ ] **Step 5: Run the contract**

Run: `mvn -q test -Dtest=MutatorActionGetRejectionContractUnitTest`
Expected: pass.

- [ ] **Step 6: Commit**

```bash
git add src/test/java/io/github/carlos_emr/carlos/PMmodule/web/admin/PmmoduleJspMigrationActionRoutingTest.java \
        src/test/java/io/github/carlos_emr/carlos/app/contract/MutatorActionGetRejectionContractUnitTest.java
git commit -m "test(facility): pin the PMmodule facility action's privilege and POST contract"
```

### Task 6: Move the callers and browser checks to `/PMmodule/FacilityManager`

**Files:**
- Modify: `src/main/webapp/WEB-INF/jsp/admin/admin.jsp` (the `manageFacilities` link)
- Modify: `src/main/webapp/WEB-INF/jsp/administration/leftNav.jspf` (the commented-out `manageFacilities` line)
- Modify: `scripts/el-jstl-pages-playwright-checks.js` (`checkFacilityManager` and header-comment item 3)
- Modify: `scripts/login-facility-chooser-playwright-checks.js` (the stale-facility-cache step)
- Modify: `scripts/authz-facility-manager-playwright-checks.js` (control step)

- [ ] **Step 1: Retarget the two read checks first, so they fail if the route does not serve with CAISI off**

`el-jstl-pages-playwright-checks.js`, `checkFacilityManager`: request `/PMmodule/FacilityManager`. The PMmodule table's first three header cells are blank action columns, so replace the header assertion with: the non-blank header texts start with `Name`, `Description`. Keep the row and Edit-link assertions; the Edit pattern becomes `/\/PMmodule\/FacilityManager\?method=edit&id=\d+$/`. Reword header-comment item 3 to "Facility management (PMmodule/FacilityManager): a `<c:forEach>` table with EL-built Edit links, or its empty-list message"; `<fmt:message>` coverage stays with item 1.

`login-facility-chooser-playwright-checks.js`: `servedAfterRedirects(s.context, '/PMmodule/FacilityManager')`; the body pattern is unchanged.

`authz-facility-manager-playwright-checks.js`: the control step probes `PMmodule/FacilityManager` and is renamed `the full-privilege login is served the facility list`.

- [ ] **Step 2: Run them against the current build, default properties (CAISI off)**

Run: `node scripts/el-jstl-pages-playwright-checks.js && node scripts/login-facility-chooser-playwright-checks.js && node scripts/authz-facility-manager-playwright-checks.js`
Expected: all pass. **If `/PMmodule/FacilityManager` is not served to `carlosdoc` with CAISI off, stop and report:** the consolidation target then depends on the CAISI module and PR 2 must not proceed as written.

- [ ] **Step 3: Repoint the menu link**

`admin.jsp`: the link's URL becomes `${pageContext.request.contextPath}/PMmodule/FacilityManager`; nothing else on the line changes. `leftNav.jspf`: change the commented-out entry's `rel` to `${ctx}/PMmodule/FacilityManager` so re-enabling it later does not revive a removed route.

- [ ] **Step 4: Confirm in the browser**

`make install`, sign in as `carlosdoc`, open `/admin/ViewAdmin`, click Manage Facilities.
Expected: the popup shows "Facilities management" with Details, Edit and Disable links.

- [ ] **Step 5: Commit**

```bash
git add src/main/webapp/WEB-INF/jsp/admin/admin.jsp src/main/webapp/WEB-INF/jsp/administration/leftNav.jspf \
        scripts/el-jstl-pages-playwright-checks.js scripts/login-facility-chooser-playwright-checks.js \
        scripts/authz-facility-manager-playwright-checks.js
git commit -m "refactor(facility): send Manage Facilities and its browser checks to PMmodule/FacilityManager"
```

### Task 7: Delete the legacy action

**Files:**
- Delete: `src/main/java/io/github/carlos_emr/carlos/facility/FacilityManager2Action.java` (the package's only class)
- Delete: `src/test/java/io/github/carlos_emr/carlos/facility/FacilityManager2ActionUnitTest.java`
- Delete: `src/main/webapp/WEB-INF/jsp/admin/facility/ListFacilities.jsp`, `src/main/webapp/WEB-INF/jsp/admin/facility/EditFacility.jsp`
- Modify: `src/main/webapp/WEB-INF/classes/struts-login.xml` (remove the `FacilityManager` action element)
- Modify: `src/test/java/io/github/carlos_emr/carlos/app/contract/MutatorActionGetRejectionContractUnitTest.java` (remove the two `carlos.facility.FacilityManager2Action` entries and their comments)
- Modify: `src/test/java/io/github/carlos_emr/carlos/web/JspRequestContextPathRegressionTest.java` (drop the two `admin/facility/*.jsp` values from `shouldLinkShippedStylesheets_forFixedPage`)
- Modify: `src/main/resources/oscarResources_{en,fr,es,pl,pt_BR}.properties` (remove the 23 `admin.facility.list.*` and `admin.facility.edit.*` keys from each; keep `facility.saved` and `admin.admin.manageFacilities`)
- Modify: `docs/struts-actions-detailed.md` (remove the `FacilityManager` row; correct the `PMmodule/FacilityManager` row's class to `io.github.carlos_emr.carlos.PMmodule.web.admin.FacilityManager2Action`)
- Modify: `scripts/authz-facility-manager-playwright-checks.js`
- Test: `src/test/java/io/github/carlos_emr/carlos/PMmodule/web/admin/PmmoduleJspMigrationActionRoutingTest.java`

- [ ] **Step 1: Write the failing pin**

```java
@Test
@DisplayName("Facility administration should have exactly one mapped action")
void shouldMapFacilityAdministration_toSinglePmmoduleAction() throws IOException {
    Pattern mapping = Pattern.compile(
            "<action\\s+name=\"((?:[^\"]*/)?FacilityManager)\"\\s+class=\"([^\"]+)\"");
    List<String> found = new ArrayList<>();
    try (Stream<Path> files = Files.list(Path.of("src/main/webapp/WEB-INF/classes"))) {
        for (Path file : files.filter(p -> p.getFileName().toString().matches("struts.*\\.xml")).toList()) {
            Matcher m = mapping.matcher(Files.readString(file));
            while (m.find()) {
                found.add(m.group(1) + " -> " + m.group(2));
            }
        }
    }
    assertThat(found).containsExactly(
            "PMmodule/FacilityManager -> io.github.carlos_emr.carlos.PMmodule.web.admin.FacilityManager2Action");
    assertThat(Path.of("src/main/java/io/github/carlos_emr/carlos/facility")).doesNotExist();
    assertThat(Path.of("src/main/webapp/WEB-INF/jsp/admin/facility")).doesNotExist();
}
```

- [ ] **Step 2: Run it to see it fail**

Run: `mvn -q test -Dtest=PmmoduleJspMigrationActionRoutingTest#shouldMapFacilityAdministration_toSinglePmmoduleAction`
Expected: FAIL; `found` also holds `FacilityManager -> facilityManager2Action`.

- [ ] **Step 3: Delete and edit the files listed above**

Use `git rm` for the four deletions.

- [ ] **Step 4: Update the deployed-server check for the removed route**

In `scripts/authz-facility-manager-playwright-checks.js`, set `ROUTES = ['PMmodule/FacilityManager']` and add a step `the removed /FacilityManager route answers 404 and writes nothing`: as the nurse and as the full-privilege login, GET `FacilityManager` and POST `FacilityManager?method=save&facility.name=<created>&facility.description=<marker>`; each answers status `404`, the same status the application gives the unmapped control route `NoSuchFacilityRoute`, and `SELECT COUNT(*) FROM Facility WHERE name=<created>` is `0`. Update the manifest entry's `notes` to say the legacy route is gone.

- [ ] **Step 5: Run the unit, contract and i18n checks**

```bash
mvn -q test -Dtest='PmmoduleJspMigrationActionRoutingTest,MutatorActionGetRejectionContractUnitTest,JspRequestContextPathRegressionTest'
./scripts/check-i18n-properties.sh
git grep -nE '[^e]/FacilityManager\b' -- src/main scripts docs ':!docs/static/javadoc' ':!docs/superpowers' | grep -v 'PMmodule/FacilityManager'
```

Expected: tests pass; the i18n check exits 0; the grep prints only `scripts/el-jstl-pages.test.js:44` (an inert markup sample for a regex test, left as is).

- [ ] **Step 6: Full build and browser checks**

Run: `make install --run-tests`, then the four checks: `el-jstl-pages`, `login-facility-chooser`, `authz-facility-manager`, and `admin-facility-disable` under the `caisi-admin` profile.
Expected: BUILD SUCCESS; all four pass.

- [ ] **Step 7: Commit**

```bash
git add src/main/webapp/WEB-INF/classes/struts-login.xml \
        src/main/resources/oscarResources_en.properties src/main/resources/oscarResources_fr.properties \
        src/main/resources/oscarResources_es.properties src/main/resources/oscarResources_pl.properties \
        src/main/resources/oscarResources_pt_BR.properties \
        src/test/java/io/github/carlos_emr/carlos/app/contract/MutatorActionGetRejectionContractUnitTest.java \
        src/test/java/io/github/carlos_emr/carlos/web/JspRequestContextPathRegressionTest.java \
        src/test/java/io/github/carlos_emr/carlos/PMmodule/web/admin/PmmoduleJspMigrationActionRoutingTest.java \
        docs/struts-actions-detailed.md \
        scripts/authz-facility-manager-playwright-checks.js scripts/playwright-suite.json
git status --short   # the four `git rm` deletions are already staged; nothing else should be
git commit -m "refactor(facility): remove the duplicate legacy FacilityManager action

/PMmodule/FacilityManager is now the only facility administration route."
```

### Task 8: Open PR 2

- [ ] **Step 1: Push and open the PR against `develop`**

Title: `refactor(facility): remove the duplicate legacy FacilityManager action`. Body: the three commits, why PMmodule is the one kept (superset of the legacy screens, already browser-checked), the CAISI-off evidence from Task 6, and the items under "Found on the way" as follow-ups.

---

## Found on the way, not part of this plan

- **Edit then Save does not update a facility on either screen.** Neither edit form posts `facility.id`, so `save()` sees a new Facility and calls `persist`: an unchanged name hits the `UNIQUE KEY name` on `Facility`, a changed name inserts a second row. The legacy form also renders its fields empty. Read from the code, not reproduced. Worth its own issue before Manage Facilities is promoted in the Administration shell.
- **The release line may be missing other fixes.** This one was closed on `develop` in September and still shipped in `2026.08.0-beta10`. An audit of security PRs merged to `develop` since the 2026.08 line was cut would show whether it is alone.
- **Two `nosemgrep` comments cite a check that does not exist.** `PMmodule/web/admin/FacilityManager2Action.java:282-283` justify a suppression with "`_admin.facility` hasPrivilege checked"; the check is on `_admin`.

## Appendix A: the finding

> **AUTH-HIGH-06 [HIGH] Vertical Privilege Escalation to Clinic Facility Administration via Duplicate facility.FacilityManager2Action (/FacilityManager)**
>
> Minimum Required Privilege: Any authenticated user (zero _admin or _admin.facility privilege required).
> Locations: FacilityManager2Action.java (mapped at /FacilityManager in struts-login.xml); forwarded JSPs ListFacilities.jsp & EditFacility.jsp. Contrast hardened duplicate: PMmodule/web/admin/FacilityManager2Action.java (_admin r/w + POST-only).
> Root Cause & Impact: Legacy io.github.carlos_emr.carlos.facility.FacilityManager2Action contains zero SecurityInfoManager checks across list(), edit(), delete(), add(), and save(). While ListFacilities.jsp and EditFacility.jsp enforce `<security:oscarSec objectName="_admin" rights="r">` (blocking non-_admin GET reads) and HttpMethodGuardFilter blocks GET/HEAD on ?method=delete and ?method=save (HTTP 405), delete() (L95-100) and save() (L111-129, binding facility.* via @StrutsParameter(depth = 1)) commit DB mutations via facilityDao before forwarding to ListFacilities.jsp, allowing any low-privilege authenticated user to blindly disable, create, or overwrite clinic Facility records (HIC flags, digital signature settings, integrator config) via POST.
> Remediation: Delete io.github.carlos_emr.carlos.facility.FacilityManager2Action and consolidate onto PMmodule/web/admin/FacilityManager2Action (or enforce _admin r/w + POST-only immediately).
