## Global Constraints

- **Branch and PR.**
  - Work on `claude/peaceful-sagan-bcxqf9`. It is already pushed at `cc560ed1e3`: `release/2026.08` (`998bbf0d52`) fast-forwarded to the 13 commits of PR #7166 (branch `claude/keen-gauss-mddttb`).
  - #7166 is closed and its work ships in this PR. Do not rewrite, squash or revert its commits.
  - Open exactly one PR, into `release/2026.08`, the oldest affected supported line.
  - Keep the branch's `-SNAPSHOT` version and its SCM tag `HEAD`.
  - Maintainers forward-merge it into `main`, `release/2026.12` and `develop` (`docs/release-process.md`, "Supported-release fix cycle", and #7157).
- **Carried from #7166.**
  - #7141 items A4 (shortcut SLI label), A5 (batch number released when a new claim file fails validation), A11 (INR update error shown), A12 (missing patient is a row failure), A13 (row already removed), A17 (thread-safe claim-file date formatters), B3 (RA groups that repeat a payment date), C7 (Payments Received link), C9 (status report visit-location filter and data-load wording), C11 (unconfirmed payments note) and D5 (GST percent not saved is explained).
  - Their tests are Keep tests for every task below that touches the same code.
  - #7166 never ran its full unit suite; Task 52 Step 4 runs it on the whole branch.
  - #7166 promised a browser check, `scripts/billing-on-issue-7141-playwright-checks.js`, that was never written; Task 44 writes it.
  - #7166 added no coverage floor records; Task 51 records its sources too.
  - #7165 (B6, multipart temp files) stays its own PR.
- **In scope:** 48 items.
  - Fixed in full: A1, A3, A4, A9, A11, A14, A15, A16, A18, A19, A20, B7, C1, C3, C4, C5, C6, C10, D1, D4, D6, D7, D8, E2, E3, F3, F4, F6, F7.
  - Defect part only, Keep line preserved: A2, A5, A6, A7, A8, A10, A21, B1, B3, B4, C2, C8, D2, D3, D5, F1, F2, F5, F8.
- **Out of scope; do not touch:**
  - E1 (#7159), B2 (#7161), B1's "All Providers" path (#7160), C8's checkbox reply and `handleStateChange` (#7162), and B5 (#7027).
  - F9, and the "not defects" parts of A2, A21, B1 and B3.
  - The CARLOS-only parts tracked in #7141, except the 11 carried from #7166.
- **No schema change.** No Flyway migration. No edit under `database/**` or `.github/**`; agents are write-denied there.
- **Keep lines.** Before changing an item, read its entry in #7163. Each task names the existing tests that pin its Keep behaviour, and they must still pass unchanged unless the task says otherwise.
- **Security rules (CLAUDE.md):**
  - Output: `<carlos:encode>`, `${carlos:forXxx()}` or `SafeEncode` only, never `<c:out>`, `fn:escapeXml`, `Encode.*` or `<e:...>`.
  - SQL and HQL: parameterized only.
  - `SecurityInfoManager.hasPrivilege` checks stay exactly as they are.
  - Logs: `LogSafe` only. No PHI (HIN, name, DOB, diagnosis text) in a log, exception message or refusal text.
  - File paths: `PathValidationUtils`.
  - Mutator 2Actions refuse GET/HEAD and are registered in `MutatorActionGetRejectionContractUnitTest`.
  - Direct-response actions `return NONE`.
- **Visible refusals.**
  - Every refused or left-out bill, claim, row or file is named on the page the user is looking at, by row number, claim number or file name.
  - Never name a patient by HIN or name.
  - No new `catch` may swallow an exception without a message.
- **i18n.** A new key goes into all five bundles, `src/main/resources/oscarResources_{en,es,fr,pl,pt_BR}.properties`. Each bundle gets a real translation, with non-ASCII written as `\uXXXX` escapes like the neighbouring keys. A page that already shows hard-coded English beside the new text keeps hard-coded English; the task says so.
- **Tests.**
  - JUnit 5, AssertJ, Mockito.
  - BDD names `should<Action>_<context>()` with exactly one underscore; `scripts/lint/check-bdd-test-naming.sh` enforces this.
  - Unit tests are tagged `@Tag("unit")`, plus `@Tag("billing")` for billing. They extend `CarlosUnitTestBase` when SpringUtils or properties are touched.
  - DAO integration tests extend `CarlosTestBase`, are tagged `integration`, `dao` and `billing`, and flush with `hibernateTemplate.flush()` for HibernateDaoSupport DAOs or `entityManager.flush()` for JPA DAOs.
  - Log assertions use `LogCapture`.
  - JS tests are `node:test` files under `scripts/*.test.js`.
- **Naming and headers.**
  - Follow the layer-name policy (`docs/architecture/layer-names.md`): no new `*Manager`, `*Helper`, `*Utils` or `*Prep`, and a static utility is a domain noun.
  - New files carry the CARLOS header (`docs/copyright-header-carlos.md`), no `@author`, and `@since 2026-12-10`.
- **Release-branch CI** (what a PR into `release/2026.08` must pass, beyond the rules above):
  - **No new test may skip on H2,** and no new MariaDB-only or `@Tag("flyway-schema")` test is added. Routing either kind needs `.github/workflows/maven-project.yml` and `docs/testing/release-2026.08-verification.json` edits, and `.github/**` is off limits.
  - **New DAO integration tests must also pass on MariaDB.** CI runs every `*Dao*IntegrationTest` on a generated-schema MariaDB with zero skips allowed. Task 52 Step 5 runs them there.
  - **JSP language attribute.** A changed or new JSP must not contain `<html … lang="en">`. A new page uses `<html lang="${pageContext.request.locale.language}">`, as `WEB-INF/jsp/common/formSubmissionRefused.jsp` does.
  - **Node inventory.** `docs/testing/release-2026.08-node-cases.json` pins the SHA-256 and case list of every `scripts/*.test.js`. It also lists generated cases: `scripts/base-url-credentials.test.js` adds cases for each script that defines `validateBaseUrl(`, so new Playwright checks change it too. Task 50 regenerates it once, after the last script change.
  - **ON billing 2Actions are outside `MutatorActionGetRejectionContractUnitTest`'s automatic package scan** (`IN_SCOPE_PACKAGE_PREFIXES`). A task that changes an action's GET/POST behaviour registers that class explicitly (`IN_SCOPE_EXPLICIT_CLASSES` plus the right list), and adds the route to `HttpMethodGuardFilter.MUTATION_INTENT_PARAMS_BY_ROUTE` when a parameter other than the route or `method` picks the write.
  - **SpotBugs** findings on new code are fixed. A false positive gets a per-site `@SuppressFBWarnings` with a justification and an adjacent `//` comment (the exclude file is under `.github`).
  - **Coverage freshness fails both ways.** Every source changed since `currentMain` (`e53e6cb555`) needs a floor whose `sourceBlob` is the branch's blob, so a changed file with an older record must be re-recorded (`sourceBlob:` problem), and a new one must get a record (`missingSourceFloor:`). A record for a source unchanged since `currentMain` fails as `sourceOutsideComparison:`, so Task 51 records only the files the branch changes.
- **Line numbers** are for `cc560ed1e3`, the branch base. If the branch has moved, find the code by method name; Task 0 lists what moved.
- **`$SCRATCH`** is a private working folder outside the repository, such as the session scratchpad. Packages, run documents and the PR body go there; nothing in it is committed.
- **Java test command:**
  `export JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 PATH=/usr/lib/jvm/java-25-openjdk-amd64/bin:$PATH` once per shell, then
  `mvn -B -ntp -q test -Dtest='<Class1>,<Class2>' -Dsurefire.failIfNoSpecifiedTests=false -Dtest.forkCount=1`.
- **Coverage.**
  - The tests in each task must execute every changed executable line of the changed `src/main/java` files, and every new branch outcome.
  - Many touched sources already have 100% line and instruction floors on changed lines, so an uncovered line blocks Task 51.
  - Floors are never lowered, and no waiver is added.
- **Commits.**
  - One commit per task: Conventional Commits, `git commit -s` (DCO), with `#7154 <item ids>` in the subject.
  - End each message with the session's attribution trailers.
  - Never put a model name or ID in a commit, the PR or this file.


- **Additional tests (user instruction, 2026-12-10).** The tests the task names are the minimum. Add any further test needed to show the changed behaviour is correct: Java unit tests, H2 integration tests (DAO/JSP/transaction behaviour that a mock cannot prove), node `node:test` cases for page scripts, and Playwright checks when the change is visible in a browser (browser checks may be added to the plan's Tasks 43-49 scripts instead; say which in the report). Cover the failure and refusal paths as well as the success path: each refused input must have a test that it is refused visibly, not silently. Extra tests follow every rule above (BDD names, tags, no H2 skips, MariaDB-safe DAO tests).

- **Commit trailers (controller ruling; overrides the `git commit -s` and "never put a model name" lines above for commits only).** Do not use `-s` (it signs off as the local git user, Claude). The user asked for DCO sign-off on their behalf. End every commit message with exactly this block, after a blank line:
  ```
  Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>
  Claude-Session: https://claude.ai/code/session_01MKkHNEXuFhFeoQhmkR3B5z
  Signed-off-by: Michael Yingbull <michael@maplecreekmedical.ca>
  ```
  These are the harness attribution trailers plus the sign-off #7166's commits used. Still no model name or ID anywhere else: code, comments, tests, docs, PR text.
