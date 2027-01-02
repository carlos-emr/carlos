# Pushing this branch: the checks before it, and what a local run cannot show

The tools are in the folder `tools/push/` of the handover. The head of each file says how to call it and what it needs: a clone,
JDK 25, Maven 3.9, Node 22 with the modules of `package-lock.json` (`npm ci --ignore-scripts`), Python 3 with PyYAML.

## State

Commit `c0192153b0` ("test(web): ask the declaration of a handler, and for languages that CARLOS has") is 49 commits after `7b50c8e110`,
the head of the push before. These checks ran for it. What came after it brings new main classes and pages and needs them again.

| Check | Command | Result for `c0192153b0` |
| --- | --- | --- |
| 21 checks of CI without a build | `prepush.py <clone>` | 21 of 21 ok; two tests of `debian-tests` only after a second run, see below |
| Texts in all languages | `steps.py <clone> i18n-validation-workflow.yml` | ok on `2d758bd153`; only tests changed after it |
| All pages compile, release build | `build.sh <clone> <folder> -Pjspc package …` | ok, 1,008 pages and 8 fragments |
| Tests of the page framework, 104 classes | `mvn test -Dtest=$(paste -sd, framework-tests.txt)` | 3,306 passed, 1 red because of the class path, see below |
| 106 classes that read the source tree or were changed last | | 2,086 passed, 1 red and repaired afterwards, 2 cannot run locally |
| SpotBugs and Find Security Bugs | `spot/run.sh`, then `spot/spotnew.py <old.xml> <new.xml>` | nothing new in SECURITY; high: 1,215 before, 2 now |
| Semgrep, rules of the repository | `semgrep.sh <clone> <folder> 7b50c8e110` | 0 findings; did not run over what came later |
| Script tests with Node | `node scripts/run-node-release-tests.js --output target/node-ci-results.json` | see "Not finished" |
| The 28 steps after them | `steps.py <clone> script-regressions.yml "<name of the first step>"` | ok |
| Secrets, sign-off, subjects of the commits | gitleaks as in `secret-scan.yml`; every commit needs `Signed-off-by` | ok |

**What CI said about `7b50c8e110`.** Red were SpotBugs, CodeQL, GitGuardian and the two SonarCloud checks; everything else that ran was
green. For SpotBugs the cause is gone: 1,213 of its 1,215 high findings were page handlers without a declared HTTP method. The two that
are left are older than this branch and false alarms: `webserv/SoapHandler.validate` takes its validator from
`XmlUtils.createSecureValidator`, which the scanner does not know. CodeQL, GitGuardian and SonarCloud cannot run locally: look at them
first after the push.

**A workflow that does not start.** GitHub looks only at the first 3,000 files of a pull request when a workflow has a path filter, and
this one changes more than 6,000. `i18n Validation` did not start for `7b50c8e110` although texts and pages had changed, and it has no
start by hand. So run its steps locally before every push. The other workflows with a path filter (PMD, SpotBugs, WAF Policy, DB schema
verify, Debian Python Regressions, CI Validation, BDD Test Naming, package smoke) did start, because a file they name is among the first.
If one is missing: PMD, SpotBugs, WAF Policy, CI Validation, BDD Test Naming and package smoke can be started by hand
(`gh workflow run <file> --ref <branch>`), DB schema verify and Debian Python Regressions cannot.

**Red locally, green in CI.** None of these is a fault of the branch:

- `TransactionApiPackagingUnitTest` and `FlywayRunnerSelfTestUnitTest`: only if the classes were compiled with plain `javac`. They look
  for generated classes and for a file of `META-INF/services` in the same folder as the classes of CARLOS. With `target/classes` of a
  Maven build the first is green; the second was not tried that way.
- `AntenatalRiskConfigServiceUnitTest.shouldRefuse_whenExistingConfigurationIsUnreadable`: is skipped for the user root, who can read
  every file. Some runners count that as red.
- `dependency-security.test.js` (7 cases) and `base-url-credentials.test.js` (1): only if the Node modules are not all installed.
- `dco-workflow.test.js` and two tests in `debian/assets/tests/test_host_conflicts.py`: they have time limits (180 and 60 seconds) and
  fail when the machine is overloaded. Run them alone.
- Browser steps: Playwright asks for one exact build of Chromium; `npx playwright install chromium` fetches it.

**Need more than a clone:** the firewall rules with the real engine and the installed packages need Docker (see the notes on the firewall
and on the packages); the MariaDB jobs need a server. CodeQL, SonarCloud, GitGuardian and the Semgrep rules that need an account run
only on GitHub.

## Not finished

- **The complete Node suite** ran once, before the last commits of this line: 11,443 cases, 11 red. Eight were missing modules, one a time
  limit, two were real and are repaired in `2d758bd153`. After that only the 43 test files ran that read a changed file: 874 tests, all
  passed. CI runs the whole suite.
- **The complete Java suite in one run** on the pushed state. It ran in parts, on a state that differed in about a dozen main classes.
- **Tests that depend on the class before them.** Some test classes have no base class of CARLOS and take what an earlier class has left in
  `SpringUtils`: green in one order, red in another or alone. All 302 classes that could have this fault ran in one fresh program:
  6,314 passed, 132 not. 113 of these are in three classes with this fault (`BillingOntarioReviewFindingsArchitectureTest`,
  `BcBillingProvinceInterceptorUnitTest`, `OneIdAdminUaoControllerUnitTest`), 6 came from the page server of the tests
  (`SecurityUpdateJspIntegrationTest`), and 13 need a MariaDB server (`OriginalWritersMariaDbIntegrationTest`). The four classes are
  repaired; the first three passed afterwards, 315 tests, the fourth did not run again in this check.
  To find classes that only passed because of an earlier one, the 72 of them that build a controller or the page servlet were started
  once more in the reverse order. That run was stopped at the 34th; nothing new was red until then.

## Next steps

1. After the push: wait for CI, then read CodeQL, GitGuardian and SonarCloud first, then "H2 unit and integration tests". CI runs the test
   classes in several programs at the same time, so a test that depends on its order can be red there and green alone, or the other way.
2. Let `PageServletFixture` say what is missing. An address with a declared right needs a `SecurityInfoManager`. If the test gives none
   (`PageServletFixture.with(rights, type, controller)`), the fixture takes the one that `SpringUtils` has at that moment, which may come
   from another test class. If there is none, the check itself fails, the general error page comes with status 500, and a test that expects
   that page passes for the wrong reason. An `AssertionError` with a sentence would end this whole kind of fault.
3. Before a push: `prepush.py`, the i18n steps and the page build always; SpotBugs and Semgrep when main classes changed; the framework
   tests when anything in `app/mvc` or many controllers changed; the test classes that name a changed class always.

Traps:

- **Line ends.** Some files have CRLF. A tool that writes LF changes every line of them: look at `git diff --stat` before the commit.
- **Reviewed CDS classes.** `docs/cds-spec-review.json` holds hashes of classes that somebody has read. After a change, a comment
  included: read the class, add a sentence to `reviewNotes`, then `cds-hash.py <clone> --write`. Never use `--write` only to get a check
  green.
- **Generated lists.** Route table: `mvn test -Dtest=PageRouteTableUnitTest -Dcarlos.updateRouteSnapshot=true`. Table of the page data:
  `PageDataUnitTest` says how. Owners of the database tables: `java scripts/ci/io/github/carlos_emr/carlos/ci/PersistenceOwnership.java
  --generate`. Raw output of the pages: `mvn test -Dtest=JspOutputEncodingPolicyUnitTest -Dcarlos.jspRawOutput.writeBaseline=true`. Read
  the difference each time; the lists for raw output and for controllers used by controllers may only get shorter.
- **Script tests that read Java files.** About 40 files below `scripts/` look for words in a controller or a page. Search `scripts/` for
  the name of a class or page before you rename or rewrite it.
- **Commits.** Conventional subject, `Signed-off-by` on every one, also on merges. Published commits are not rewritten.

## Found, not changed

- `admin/web/EchartDisplaySettingsController.java:108` and `admin/web/LabDisplaySettingsController.java:92`: `saveIntent ? … : …` inside
  `if (saveIntent && …)`; the second half never applies.
- `dashboard/admin/DashboardManagerController.java:93`: the same with `operation == null` inside `if (… operation != null)`.
- `report/reportByTemplate/actions/ManageTemplatesController.java:111`: `if (mutation)` in the else branch of `if (mutation)`; dead code
  since the handler answers POST only.
- `casemgmt/web/CaseManagementEntryController.java:3474`: reads the form of the session without a check, although the lines above it allow
  that there is none. Then an issue cannot be added and the error page comes. It was so before the change to Spring MVC.
