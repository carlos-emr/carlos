<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# Handover of pull request #7678, 31 December 2026, 22:00 UTC

You take over the move of CARLOS EMR from Struts to modern Spring MVC. **Start with this page.** For the latest checks and the unfinished document inbox, read [remaining/CONTINUE.md](remaining/CONTINUE.md) next. This handover sets the order of work. See [remaining/README.md](remaining/README.md) and [SCOPE.md](SCOPE.md) for the individual parts and their acceptance criteria.

| | |
|---|---|
| Pull request | https://github.com/carlos-emr/carlos/pull/7678, a **draft**. Only the owner (GitHub `yingbull`) merges |
| Branch to work on | `claude/fervent-wozniak-c3t9dk`, for the code and for these notes |
| Target | `release/xray`, a branch that exists only for this change. Never `develop`, never `main` |
| Original snapshot | `87a57ca7f29`. The [continuation notes](remaining/CONTINUE.md) cover later work through `56a8aef8e` (legacy form retirement), `2ad51a862a` (tier-1 UI retirements), `478d334fd` (`isNewONbilling=false` + classic-inbox shell retirements), and `4e3cb027f` (declarative JS helpers + 30 micro-JS files collapsed). |
| Release inside | `release/2026.08` up to `34d7cf4b228`; `release/xray` stands there too |
| Finished means | every row of [SCOPE.md](SCOPE.md) proven, GitHub green, then the owner is told. All of it in this one pull request |

## 1. What is true now

- Struts is gone. Spring MVC answers all 1,802 routes of `src/test/resources/mvc/page-routes.tsv`.
- **503 controllers have the finished form** (`@Controller`, one object for all requests, collaborators in the constructor, one address, method and right for each operation). **24 classes still have the transitional form** (`@PageController`, `PageSupport`, `@Outcome`).
- Twelve of the 17 old servlets are controllers now or gone. The five for the PDF of an eForm are left ([remaining/eform.md](remaining/eform.md), point 3).
- `src/test/resources/mvc/unfinished-writes.txt` still names 161 writes outside a service, `classes-that-fetch-beans.txt` 330 classes that fetch their own services, `src/test/resources/policy/unfinished-pages.tsv` 1,032 page files with Java or scripts inside.
- The pages themselves (scope rows 6 and 7) are not begun beyond the standard, its tools and the first examples. Spring Security's web part (row 13) is designed, not begun in code. The complete comparison with the Struts version has not been repeated on the converted controllers.

### What was checked on this state, and what was not

| What | Result |
|---|---|
| Compile, main and test sources | pass |
| Java, the classes of everything that was joined last | 138 classes, 3,751 tests, 0 failed; 107 of them skipped here because they need MariaDB or a special server |
| Java, the lists and the tests over all pages | 10 classes, 155 tests, 0 failed after the last repair |
| Seven tests that were red on GitHub for the push before this one | repaired; 21 classes with 334 tests ran again with them, 0 failed after the last repair |
| Local gates: licences, ownership, encoders, texts, addresses, integrity values, release plan, schema files, browser fixtures, clinical data exports, packaging tests, style | pass |
| Node tests (11,708) | 3 failed: one wanted a servlet that is a controller now (repaired), one window test passed when repeated, and one needs `parse5` 8.1.1 while this container has 7.3.0 |
| Browser, on a running server with the packaged firewall in front (commit `45720be82ba`; after it only tests, lists and two unused imports of one page changed) | Ontario 10 of 11, British Columbia 4 of 4. The one that fails fails the same on Struts: [remaining/browser.md](remaining/browser.md) |

**Not checked, and to be told to the owner as open:**

- The complete Java suite on this state. It runs on GitHub with the push (section 6). Tests that need MariaDB run only there.
- Nobody has read these last parts a second time: saving a chart note, the eForms of a patient with their printing and sending, previews with the upload of attachments, Adjust Bill, the Inbox Hub, the last commits of the schedule, the page that faxes a document. The other parts were read by three reviewers who wrote none of them: no critical and no important finding, the small ones are in [remaining/review.md](remaining/review.md).
- The complete browser suite (1,043 checks for Ontario, 833 for British Columbia) on both versions.
- The complete comparison with the Struts version, both provinces, on the converted controllers. Of 30 Ontario groups, 25 were never explained request by request; British Columbia is open.
- Upgrade, way back and load on this state; the upgrade from the published beta 12; British Columbia packages by hand.
- Four fax checks that need a real SRFax account. No check may reach an outside system.

## 2. Rules that hold for everything you do

The owner's words, the newest last. They decide when a text here leaves something open.

- "Use the existing branch claude/fervent-wozniak-c3t9dk targeting release/xray." "Everything stays on this one PR. Never use develop, rewrite history, force push, skip or weaken tests, or merge the PR. Leave database/, CLAUDE.md, GEMINI.md and .claude/ untouched. FAKE data only. Sign off commits." "Keep the PR in draft until every acceptance requirement is proven. Report anything unchecked. The owner merges."
- "no we do it all here"; "this was always meant to be all of it".
- "we don't want to break existing external contracts as detailed in those notes, but we can do the right implementation if needed beside, add compatibility shins to keep contract and wrap".
- "if you find real defects unrelated to the conversation, fix them anyways"; "if that is something to fix on release make an issue for it".
- "clinics have a circle of care, etc, receptionists have to see everyone"; "we do not need to get granular by patient, yet"; "doctors and moas nurses and emr admins different rights"; "make it secure but don't break what was working"; "look at the existing rights model". In practice: the ROLE decides, for any patient. No new check for a single patient. Existing ones stay. Close real holes narrowly.
- "truly new work is agpl 3+, but if derived from a gpl 2+ file either technically, creative expression, etc, then gpl3+". Notices of the original stay. Something derived from a file under GPL version 2 ONLY: stop and ask.
- "yes address the servlets to modern design"; "drive ci green fix sonarcloud issues"; "we need to keep clearing sonarcloud unless it is wrong"; Spring Security: "we should integrate it and validate it now".
- "you check both this and the old version with playwright?" Yes: browser checks run on both versions, a failure is compared with Struts before it is explained.
- "might be good to push and then keep checking"; "you can keep working on unfinished but get the finished in"; "sign off on dco my behalf"; "i'll get another session to run the full browser checks".
- "else backports from develop can wait".

And from the work itself:

- **Access and security findings are public** since the evening of 31 December: "post the notes on branch this is all development I am the maintainer make it public". The open ones are in [remaining/access-findings.md](remaining/access-findings.md), all findings by number in [remaining/register.md](remaining/register.md), the older ones in [security-findings.md](security-findings.md). Treat them like every other defect: a test that fails first, the repair, a line in the notes, and an issue when `release/2026.08` has the defect as well. Where an older text says "tell the owner only" or "not in the repository", this line replaces it.
- A defect that `release/2026.08` has as well is repaired here and gets an issue, after a search for an existing one. Write defects as defects of CARLOS, with FAKE examples.
- `.github/` stays closed too: prepare a patch for the owner.
- No model name in commits, code or the pull request beyond the trailer that your harness gives you. Nothing about local paths.
- Do not close the owner's review threads. Do not close #7289, #7926 or #6940 from here. No new branches or pull requests, unless the owner asks.

## 3. What is left, in the order to do it

[remaining/README.md](remaining/README.md) has the same list in more detail, with one note for each part. The definition of "finished" for each row is in [SCOPE.md](SCOPE.md).

1. **Read what GitHub says about the head** (section 6) and repair the cause of every red check. "DCO Sign-Off" is green only when the confirmation stands before the check reads the comments (section 5), as it did for the last push.
2. **Take in the unfinished patches** (section 4), one at a time: read, complete, test, commit.
3. **Repair what the last reviews found**: [remaining/review.md](remaining/review.md). It also names what nobody has read a second time.
4. **SonarCloud** ([remaining/sonar.md](remaining/sonar.md)): it runs only when the Java suite is green. The gate first, then reliability and security, then the rest by severity. A wrong finding stays in the code and is listed with its reason for the owner.
5. **Convert the last 24 classes** and their operations: `git grep -l "^@PageController" -- src/main/java`. The list by module is in [remaining/README.md](remaining/README.md). Each note says what the old class does that must stay.
6. **Old servlets, helper classes and writes** (rows 4, 10 and 11): the three lists named in section 1 shrink to nothing, or to entries with a reason.
7. **Declared checks and tracing** ([remaining/common-parts.md](remaining/common-parts.md), row 5): class by class.
8. **The complete comparison with Struts**, both provinces, on the converted controllers and BEFORE any page is rewritten ([VALIDATION.md](VALIDATION.md)).
9. **The pages** ([remaining/pages.md](remaining/pages.md), rows 6 and 7), feature by feature, each with its browser checks on both versions. This is the largest part by far.
10. **Spring Security's web part** ([remaining/spring-security.md](remaining/spring-security.md), row 13): first record how sign-in, sessions, forged requests and headers behave today (`security-recording.patch`), then five steps, each proven alone, sign-in last. Have the design and each step reviewed by somebody who did not write it.
11. **Take out the transitional form and the guessing filter** (rows 1 and 9; [notes/filter-out.md](notes/filter-out.md), last patch in `work.tar.xz`).
12. **The complete proof** (SCOPE.md, last part): whole Java suite, MariaDB, both provinces, all browser checks on both versions, packages with upgrade and way back, load, coverage records of the renamed classes, `release-2026.08-node-cases.json` made anew, an independent review of the whole. Then this folder goes, the pull request text gets its last version, and the owner decides about leaving draft.

Beside all of it: follow `release/2026.08`. When it moves, look at each change; move `release/xray` forward to that exact commit (never forced), merge it with `git merge --signoff`, and carry a repair by hand into the class that replaced the one it touches, with its test. Git reports no conflict for a file that this branch has deleted.

## 4. Unfinished work that is not in the code

`remaining/patches.tar.xz`. Unpack it outside the clone: `mkdir -p <dir> && tar -xJf remaining/patches.tar.xz -C <dir>`. It holds `patches/` and `tools/`.

All were tried on the code of this page: they still apply, `billing-on-forms.patch` only with `--3way`.

| File in `patches/` | What it is | What is missing |
|---|---|---|
| `billing-on-forms.patch` | 56 files: the checks of 13 Ontario billing forms move from the handlers onto the form classes, with texts in five languages; the OHIP claim extract in one transaction with its test | never compiled; the point "Validation on the forms" in [remaining/billing-on.md](remaining/billing-on.md) |
| `billing-on-undo-fourteen-repairs.patch` | takes fourteen repairs of Ontario billing **out** again. Only a tool: apply it in a scratch worktree and see that their tests fail without the repair. Never commit it | nobody has seen those tests fail |
| `documents-older-inbox.patch` | new classes for the older inbox (`DmsInboxManageController`); compiles, nobody calls them yet. Apply with `git am --3way` | controller and loader of the two inbox pages, the address for a new queue, all callers, tests, lists: the table in [remaining/documents.md](remaining/documents.md) |
| `security-recording.patch` | `scripts/security_recording/`: asks a running CARLOS the same questions on the Struts and the Spring version and compares the answers. Only adds files | two parts are begun, the cases of [remaining/spring-security-recording.md](remaining/spring-security-recording.md), and the recording itself |
| `unfinished-writes.new-lines.txt` | not a patch: writes in services and helpers that the test does not name yet, one a line | look at each: give it a transaction or a reason |
| `owner-*.patch`, `rx-owner-spotbugs-exclude.patch` | for the owner, because `.github/` is closed: a CodeQL model for the page annotations, SpotBugs exclusions that name classes which are gone | more lines are ready to go, see [remaining/owner-decisions.md](remaining/owner-decisions.md) |

`tools/` holds the scripts of the session that wrote this: `qt.py` (fast compile and test), `join-gates.sh`, `last-look.sh`, `push.sh` with `dco.sh`, `hosted.sh` (what GitHub says about a commit), `sonar.py`, the helpers for joining (`mj.sh`, `merge-union.sh`, `settle.py`, `altmerge.py`, `set3.py`, `writes3.py`, `movedsort.py`), `pagelist.py`, `browser/` and `browser.sh` (a server made from a compiled worktree without packages), `briefs/` (what the agents were told) and `pr-text/`. They expect `S` (a scratch folder) and `CARLOS_REPO` (the clone) in the environment, and some expect folders that you have to make first. Read a script before you run it.

A patch need not compile. Apply with `git am --3way` when it begins with "From ", otherwise with `git apply --3way`. Read it as a draft by somebody else.

## 5. How to work here

**Machine.** JDK 25 (`temurin-25-jdk`), Maven 3.9, Node 20.19 or 22.12 and newer, `ripgrep`, Docker for MariaDB and the browser server. Before the first Maven run set `ulimit -c 0` if the disk is small. If Maven Central answers 429, use the Google Cloud mirror in `~/.m2/settings.xml` (`https://maven-central.storage-download.googleapis.com/maven2/`, repository id `central`); that is a setting of the machine, never of the repository. A cloud container has 4 processors, 16 GB of memory and no swap: two test JVMs at a time, no second build beside a browser server. It was restarted three times for lack of memory. Commit often; a stopped container keeps nothing that is not pushed.

**Agents.** One detached worktree for each writer (`git worktree add --detach <dir> <commit>`), disjoint modules, one person who joins. Who reviews has written none of it. Give each agent [rules.md](rules.md), [docs/web-pages.md](../../../web-pages.md), the note of its part and `tools/guide.md` from the archive (the rules that the writers here worked by).

**Compile and test.** The whole build with plain Maven takes long, so `tools/qt.py` compiles only what changed against a finished build and runs named classes (its head says how; it needs `$S` with a finished build in `$S/base/current`: `target/`, `COMMIT`, `cp.txt`). Without it: `mvn -o test -Dtest=ClassA,ClassB`. After each portion run the classes that name what you changed plus the tests over all pages:

`PageRouteTableUnitTest PageDataUnitTest JspOutputEncodingPolicyUnitTest PageControllerWiringUnitTest ControllerStateUnitTest MovedOperationsUnitTest MutatorActionGetRejectionContractUnitTest ControllerWritesUnitTest BeanLookupsUnitTest PageControllerUsersUnitTest PageSourcePolicyUnitTest`

- `PageControllerWiringUnitTest` is the one that shows whether the server starts. A commit once compiled, passed its tests and did not start.
- Lists that a test keeps are written by the test: `-Dcarlos.updateRouteSnapshot=true` (routes and form fields), `-Dcarlos.jspRawOutput.writeBaseline=true`, `-Dcarlos.shortenLists=true -Dcarlos.renameInLists=true`. **Read the difference afterwards**: joining text files loses or doubles rows, and a row that is gone is an address that is gone.
- Node: `node --test scripts/<name>.test.js`; the suite as on GitHub: `node scripts/run-node-release-tests.js --output <file>`. After a change of a browser check also run `scripts/playwright-navigation-race.test.js`.

**Before a push**, in this order: compile; the tests above; the Node tests that name what changed; the local gates (`tools/join-gates.sh`, among them `python3 scripts/ci/release-scope-audit.py --inventory-only --output <file>`, because `docs/testing/release-2026.08-verification.json` must not name a test that is gone); the CDS review hashes (`tools/cds-hash.sh`); Checkstyle on the changed files; the secret scan; `tools/last-look.sh`, which refuses a commit without sign-off, a closed folder or a private path. `tools/jsparse.sh` and `tools/javaparse.sh` let Semgrep's parser read the changed scripts and classes.

**A push** goes only to `claude/fervent-wozniak-c3t9dk`, never forced, and it stops the checks that still run on the older head. At once afterwards post the DCO confirmation as a comment on the pull request, with this line and the full commit: `Confirming DCO sign off for all commits at <commit>` (`tools/dco.sh`; the owner ordered it). Five merges have no sign-off line and never will: bf12c8f1de5, f30562bb3b4, 6c975dd68e3, 0622cf524a3, 15e33c429fe. Then bring the text of the pull request up to date (`tools/pr-text/`: parts and `fill.py`, which counts the numbers).

**GitHub from a cloud session**: `gh api` with REST addresses only; `gh pr` and GraphQL are refused. Jobs cannot be started again from there. Job logs: `gh api repos/carlos-emr/carlos/actions/jobs/<check run id>/logs`.

## 6. GitHub at the moment of the handover

Of the push before this one (`e8ea1d6a0a9`) every check has ended but the tests on MariaDB, which were still running. Three were red, and the cause of each is repaired in the code of this page:

| Check | What was red | Now |
|---|---|---|
| H2 unit and integration tests | 7 of 90,678 tests | four were repaired by joining the last parts, three tests looked for code that had moved. All seven classes pass |
| Node Script Regressions | 2 tests about the order of steps in browser checks | repaired |
| Semgrep SAST Analysis | its parser could not read a `case` label; no finding | written so that it can |

Green there: DCO, compile, all JSPs, PMD, SpotBugs, CodeQL, Gitleaks, firewall, schema of both provinces, clinical data exports, the packages installed on Ubuntu 26.04 with the browser checks of both provinces. **SonarCloud has not run since `cd744848d34`** (31 December), because it waits for a green Java suite; the counts in [remaining/sonar.md](remaining/sonar.md) are from before the last joins.

The push that brings this page starts all checks again. Read them first: `gh api "repos/carlos-emr/carlos/commits/<head>/check-runs?per_page=100"` (or `tools/hosted.sh`).

The packages for a browser server are the artifact `pr-debs` of the head. The owner runs the complete browser suite in a session of its own, by [remaining/browser-suite.md](remaining/browser-suite.md); its results arrive in `browser-results/<commit>/` on that session's branch or in the chat. Do not run the whole suite a second time; run the checks for the pages that you change.

## 7. Traps that cost time here

- **Joining.** A union of two lists doubles rows. The firewall rule with the long list of addresses (`REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf`) has to be merged address by address (`tools/altmerge.py`), `sonar.issue.ignore.multicriteria` in `pom.xml` as well, and `MutatorActionGetRejectionContractUnitTest` entry by entry. A script that changes needs its new `integrity` value in every page that loads it. An address that one line has moved is still named by the other line's new code: search for the old address after every join.
- **An address that goes** has callers in Java, JSPs, `.js` files, `scripts/` (checks, fixtures), the firewall rules, `HttpMethodGuardFilter`, `moved-operations.tsv`, texts and the lists in `docs/web-pages.md`. A duplicate in one of the `Set.of` lists of the filter stops the server from starting.
- **Names of tests are used elsewhere.** The MariaDB job in `.github/workflows/maven-project.yml` and `scripts/ci/verify-mariadb-dao-reports.py` run test classes by name, and `docs/testing/release-2026.08-verification.json` names tests for each path. Rename a test only after `git grep` for its name. `docs/testing/release-2026.08-ci-browser-fixtures.json` has the hash of every inbox check.
- **A transaction around a loop** can undo what somebody else stores in between: MariaDB answers every read of a transaction from the moment of its first read. Lock the row that stands for the record first, then read. H2 does not show the fault; such classes need a test on MariaDB with two connections. The notes name the ones that never had it.
- **Enter in a text field** sends the first submit button of a form. A form whose write got its own address must not send it: [remaining/enter-key.md](remaining/enter-key.md).
- **Semgrep on GitHub** is red when its parser cannot read a file, without any finding. Known: a record pattern as a `case` label (`case Result.Ready(String file) ->`; write `case Result.Ready ready ->`), and `/<!--` in an expression of a script. `tools/javaparse.sh` and `tools/jsparse.sh` show it before the push.
- **Failures are logged** with `LogSafe.exceptionTrace(failure)`: types and places, never the text of an exception.
- **An `@ExceptionHandler`** that takes `RuntimeException` would swallow a refused right; the start refuses it.
- **Dates in tests**: the clinic's time zone is America/Toronto, and near midnight or on the 31st a test can fail for that reason alone.
- **Local browser runs** have an empty build number, so a check that reads it on the About page fails there only.
- **`git diff` against a merge** shows the made-up health number of a test to the secret scan twice; `.gitleaksignore` has both lines. GitGuardian incidents 29763331 and 38744145 are false and belong to the owner's dashboard.

## 8. Outside this branch

- Issues filed on the release for defects that are repaired here: #7950 to #7954, earlier #7900, #7914, #7915, #7941, #7947, #7948. #7940 is done. Merged by the owner into the release: #7945, #7946, #7949.
- Another repository: `carlos-ctl` names `Login2Action`, the last old name; it can go when `debian/carlos-ctl.pin` points at a version with carlos-ctl#64. A question to the owner.
- What the earlier session did and decided, step by step: [remaining/work-log.md](remaining/work-log.md). Its agents have ended. No scheduled task or running job is left behind.

## 9. Waiting for the owner

[remaining/owner-decisions.md](remaining/owner-decisions.md), with a proposal for each point. Nothing there stops the work above.

## 10. A prompt for the next session

> Continue pull request #7678 in carlos-emr/carlos to the end. Check out the branch `claude/fervent-wozniak-c3t9dk` and read `docs/superpowers/handoff/2026-12-29-spring-mvc-migration/HANDOVER.md` first, then what it names. Work through its section 3 in order, on this branch only, target `release/xray`. Finished parts go up as soon as they compile, pass their tests and the local gates; reviews and browser checks go on beside. Keep the pull request in draft, keep its text and `remaining/` true, post the DCO confirmation after each push, drive GitHub green and SonarCloud down unless a finding is wrong. Never use develop, never force push, never skip or weaken a test, leave `database/`, `.github/`, `CLAUDE.md`, `GEMINI.md` and `.claude/` alone, FAKE data only. The open access and security findings are public, in `remaining/access-findings.md` and `remaining/register.md`: repair them as you come to each part, and keep access by role as it is. Tell me what is not checked. I merge.
