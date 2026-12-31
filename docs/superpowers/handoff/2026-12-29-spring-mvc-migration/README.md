<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# From Struts to Spring MVC, updated 31 December 2026

Pull request [#7678](https://github.com/carlos-emr/carlos/pull/7678), branch `claude/fervent-wozniak-c3t9dk`, target `release/xray`. This folder goes before the pull request leaves draft.

## Start here on 31 December

**What is still to be done, part by part, with the unfinished patches: [remaining/README.md](remaining/README.md).** It is newer than everything else in this folder but [SCOPE.md](SCOPE.md).

**The scope is the whole web layer, all of it in this pull request: [SCOPE.md](SCOPE.md).** It is binding and goes before every older text here.

**Keep #7678 in draft.** Read the live PR first, then [SCOPE.md](SCOPE.md), this README, [rules](rules.md), [answers](answers.md), [access findings](security-findings.md) and [Web pages](../../../web-pages.md), in that order. Continue with these three files.

1. [Restart, history and ordered plan](CONTINUE.md) identifies the code through `a6ef7ce9ce5` and gives the checksums and extraction commands for **both** [work.tar.xz](work.tar.xz) and [resume.tar.xz](resume.tar.xz).
2. [Validation and open comparisons](VALIDATION.md) distinguishes old results from current gates. Five of the 30 HTTP groups have reconciled historical Ontario evidence. The other 25 and D164’s model checks remain. All final proofs are still due.
3. [Design and independent review criteria](DESIGN.md) covers per-operation handlers, stateless controllers, private views and narrow compatibility adapters. The document trial has overlapping routing and must stay isolated until the old owner retires.

The following sections preserve the 29 December plan and open owner decisions. The newer files above supersede historical counts, CI, release position and evidence. The prompt at the end is current.

## Where it stood on 29 December

- **Struts is gone.** Library, configuration, filters, tags and all 965 action classes. Every address is answered by Spring MVC, with its HTTP methods and its right declared at the handler. `scripts/lint/check-no-struts.sh` keeps it so.
- **1,315 addresses** in `src/test/resources/mvc/page-routes.tsv`. **37 of about 790** operations behind `?method=` have an address of their own in the branch; most of the others wait in the patches below.
- **13 controllers have the finished form** (`@Controller`, one object for all requests), 936 still the older one (`@PageController`, `@Outcome`), which works and goes class by class.
- Contains `release/2026.08` up to 5b1470c031. **Not** in it: 75114ad4de (#7683, #7684), with conflicts in `pom.xml`, `dependencies-lock.json`, `docs/dependency-convergence.md`.
- **Checked for the last push:** build with all pages; all local checks that `notes/push.md` lists; 34 changed Node test files, 818 tests; 302 test classes in one run, 6,314 passed, 132 failed: 113 of them in three classes repaired since (315 passed afterwards), 6 repaired in the test server, 13 need MariaDB; 41 classes after the last merges, 780 passed; firewall, 211 requests for the 37 moved operations, no difference.
- **Not checked:** nothing after 2d758bd153 has been compared with the Struts version (the 37 operations, 61 classes, 42 pages). SpotBugs and Semgrep have not run on what came after c0192153b0. The complete browser suite (1,149 checks) has never run; CI runs 40 of them. Packages: Ontario tested, British Columbia and published beta 12 not.

## What the owner decided

- "Do this in one pr using an intermediate branch called release/xray"; base is `release/2026.08`, "No! Not develop". The owner merges, with a merge commit.
- "no we do it all here": services, declared validation, pages without Java, scripts as files and tracing belong to this pull request, with nothing left for later. External contracts stay: "we can do the right implementation if needed beside", with thin wrappers that keep the contract. [SCOPE.md](SCOPE.md) has both in full.
- "Unless used by eforms or is an external api, paths can change for best practice." Every `?method=` operation gets its own address, method and right in this pull request: "Get the method work etc done", "Keep finishing the method stuff too".
- "If you find something clearly a defect, don't replicate, fix it"; "Please fix bad code smells encountered while doing this where possible".
- ChartSpace, CARLOS Rx and the new schedule stay beside their old counterparts "pending opt in and migration". Of `name` and `name2` the plain name stays.
- "if you find real defects unrelated to the conversation, fix them anyways", and "if that is something to fix on release make an issue for it" (both 31 December).
- Browser checks run on a server from now on, not only at the end: baseline, before the first push, with every portion, complete at the end ([SCOPE.md](SCOPE.md)).
- Standard Spring controllers, rights checked by Spring Security, filters by Spring practice: "Yes please fix in this pr". "Can you drop the 2 in the name unless an contract needs it?" Only `Login2Action` is left (carlos-ctl names it).
- New files AGPL-3.0-or-later, derived ones GPL-3.0-or-later. `.github` may be changed for this work; `database/`, `CLAUDE.md`, `GEMINI.md` and `.claude/` only when the owner says so.
- "Remember to drive ci green." "Be sure to review this work when done is well organized and designed, not ai slop."

## What is here

| | |
|---|---|
| [rules.md](rules.md), [answers.md](answers.md) | the rules for the code, and the decisions on single operations. **Read first**, with [`docs/web-pages.md`](../../../web-pages.md) |
| `plans/`, `tables/` | plan and table of all operations for each module: old address, new address, right, callers. `frozen.tsv`: addresses that must not change. `gone.json`: 200 addresses that go |
| `notes/` | state, traps and next steps for each piece of work |
| [differences.md](differences.md), `differences/` | the deliberate differences |
| [security-findings.md](security-findings.md) | findings about access and security, put here on the owner's word. Read the area of a module before you change it |
| `work.tar.xz` | `wip/` (the patches), `drafts/`, `tools/` (comparison with the old version, firewall engine, local checks, conversion program, package test). Unpack outside the clone: `tar -xJf work.tar.xz -C <directory>` |
| [apply-order.txt](apply-order.txt) | all patches applied one after the other: which files need a hand |

## The patches of 29 December

**Outdated:** all but `filter-out`, the last step, are on the branch or worked into the line of their module, see [CONTINUE](CONTINUE.md). The table stays as a record until this folder goes.

Each applies alone to e9dbbbf60b, numbered ones in their order. After each: write the generated tables again (`rules.md`, section 6), run the tests of the portion and the list tests (`rules.md`, section 8), one commit per portion.

| Patch | State |
|---|---|
| `frame` | finished, 424 tests passed; run SpotBugs once |
| `std-1-page-fault`, `std-2-state-free-controllers` | finished, tests ran on an older base (914 passed). Then the conversion program for 253 classes, 20 by hand (`notes/std-5.md`) |
| `rx-1-drugref`, `rx-2-pharmacy-service` | finished: 1,010 passed. Browser checks open |
| `rx-3-allergies-draft` | draft, Java only |
| `group-2` | finished: 1,028 passed. Browser checks open, 24 more controllers to do |
| `on-billing-1`, `-2`, `-3` | 1 finished, not run on this base; 2 lacks two generated tables; 3 draft |
| `group-1-simulation`, `group-2-ontario-billing` | after on-billing 1 and 2, with `--3way`. 57 one-page classes become 14 controllers. 1,001 passed, 25 failed, all repaired but not run again |
| `chart-1-readings`, `chart-2-graphs-flowsheets-directory` | 1 finished, four failures to run again; 2 untested |
| `documents-1-laboratory`, `documents-2-email-unfinished` | 1 finished, twelve failures repaired, to run again; 2 untested |
| `demographic` | ten portions, compiles, 23 test classes never ran |
| `admin` with `admin-tables`, `admin-2` | admin: 2,737 passed, 4 failed, repairs described; admin-2: seven to run again. Schedule and appointments not begun |
| `bc-commn-1`, `bc-commn-2-…-draft`, `bc-2` | 1 and `bc-2` complete, to run again; 2 draft |
| `integration-1-mcedt`, `integration-2-hrm-administration` | code complete, tests to run |
| `filter-out` | last of all: removes the filter that guesses writes from words |
| `tools/waf/ci/*.patch` | three small tests for the firewall lists, finished |

## Plan

[SCOPE.md](SCOPE.md) says what is finished at the end and in which order; steps 4a and 5a below come from it. Follow this sequence using the current commits and progress in [CONTINUE.md](CONTINUE.md). Step 1 already includes 75114ad4de. Check the latest release head before any further integration.

1. **CI of the last push green.** Read CodeQL, SonarCloud and GitGuardian first. Then take in `release/2026.08` at 75114ad4de: move `release/xray` forward, merge, `make lock`, checksums. *Done when all checks but GitGuardian are green.*
2. **Compare the branch with the Struts version** (`notes/golden.md`): both provinces, then Ontario with one right missing. The recordings are gone, the tools are here. *Done when every difference is in the register or repaired.*
3. **Put the finished patches in**: frame, std-1, std-2, rx-1, rx-2, group-2, on-billing-1, the firewall tests. Their browser checks run on a server before the push. Push, CI.
4. **Finish the others**, one module at a time or several in work trees of their own: admin, demographic, integration, bc-commn, rx, on-billing, documents, chart. Order where they meet: chart before documents at the fax cover page; `addappointment.jsp` and `editappointment.jsp` last; everything that saves a chart note in ONE commit, at the end; the saving of forms and its autosave in a commit of its own. Firewall lines for every address: `tools/waf/<module>.md`. *Done when no parameter chooses an operation any more, but for `frozen.tsv`.*
   **4a. Together with step 4, for each feature:** writes and business rules into services with a transaction, the checks of a form declared, no write through a DAO in a controller (SCOPE.md, rows 4 and 5). First the common parts: validation, tracing (row 8) and the tests that enforce the rows.
5. **Bring all controllers to the finished form** and join 262 one-page classes to about 69 controllers (`drafts/group/controller-table.tsv`). Then remove `PageSupport`, `@Outcome`, `@PageController` and the rest of the older form; two duties of `FormInterceptor` stay (`rules.md`, section 1). Renames in `app/mvc` as one last commit (`notes/frame.md`).
   **5a. Rewrite the pages**, after the comparison of step 2 was repeated on the converted controllers: no Java and no inline script in any JSP or JSPF, scripts as files with integrity values, a strict script policy for each page (SCOPE.md, rows 6 and 7). *Done when the tests over all pages pass without a list of exceptions and the pages draw the same HTML as before.*
6. **Remove the guessing filter** (`notes/filter-out.md`), after `/provider/CppPreferences` and `/CaseManagementEntry` have POST-only addresses for save and cancel.
7. **Leftovers**: texts about Struts (`notes/words.md`), `Login2Action` once `debian/carlos-ctl.pin` contains carlos-ctl#64.
8. **Prove the end state**: complete comparison in both provinces (about eight hours of machine time), rights with one missing, planted faults, two users at once, the complete browser suite (`drafts/browser-suite/design.md`), packages in BC and from beta 12, load. Repeat `contact-lifecycle`, which failed once without an explanation.
9. **Documents**: rows and numbers in `docs/spring-mvc-migration.md` (missing: the BC code lists and the appointment slot lock, wording in `notes/bc-commn.md`), the addresses that go with their reasons, real numbers in "How it was checked".
10. **Last commits**: coverage floors, inventory of the Node tests, line numbers of the log baseline, checksums; delete this folder. Then a review of organization and design by somebody who wrote none of it (`rules.md`, sections 2, 3, 9), repair what they find, and only then leave draft.

## Questions for the owner

1. A separate pull request against `release/2026.08` with the two repairs that clinics need now (the "Update" button beside BC billing codes can erase another code's description; behind the packaged firewall a chart can open without its notes, 21 of 42 usual reasons for a visit), the tickler migration (`creation_date` is overwritten) and the firewall rule? `database/` stays untouched until then.
2. May the five open Semgrep threads be closed?
3. GitGuardian dashboard: 29763331 is a false alarm, 38744145 a test credential.
4. May `debian/carlos-ctl.pin` point at a carlos-ctl commit that contains carlos-ctl#64?
5. About 470 public eForms open OSCAR 19 pages that CARLOS never answered (`../dms/documentReport.jsp` in 358 forms, `../lab/CumulativeLabValues.jsp` 343, `../lab/DemographicLab.jsp` 264, `/oscarRx/choosePatient.do` 108). A separate piece of work?
6. The 18 old preference pages without a link go, with `/provider/UserPreference`, `/Provider/showPersonal`, `/provider/ViewProviderColourErr`, `/provider/ViewProviderFaxErr`; their settings are on the combined page. Objections?
7. The older MCEDT interface has silently lost added files since 2019: remove it? MCEDT pages also answer in BC, where no menu leads to them: Ontario only?
8. About 40 repaired translations need a native speaker; 85 Portuguese keys carry a neighbour's text. `?request_locale=fr` works but no page offers it.
9. Spring 7.0.12 and Tomcat 11.0.30 are out and not taken here. A fix to the older inbox on `main` (c413227920) is missing from `release/2026.08`.
10. The proposed text for `CLAUDE.md` without the old filter is in `drafts/filter-out/`.
11. Answered on 31 December: the open points in [security-findings.md](security-findings.md) that are defects are repaired here. Open: which of them does `release/2026.08` need at once?

## Working rules

Push only to `claude/fervent-wozniak-c3t9dk`; `release/xray` only moves forward to newer `release/2026.08` commits. No force push, no rewriting of history, no merge of the pull request. Never skip or weaken a test. Conventional Commits with sign-off. What you find about access is repaired and told to the owner; what is known so far is in [security-findings.md](security-findings.md). FAKE data only.

## Prompt for the next agent

```text
Continue CARLOS EMR’s Struts-to-Spring MVC migration to verified completion on carlos-emr/carlos draft PR #7678. Use only the existing claude/fervent-wozniak-c3t9dk branch targeting release/xray. Read the live PR body first, then docs/superpowers/handoff/2026-12-29-spring-mvc-migration/SCOPE.md, README.md, rules.md, answers.md and security-findings.md, then docs/web-pages.md. Read CONTINUE.md, VALIDATION.md and DESIGN.md in the handover folder. Verify and extract BOTH archives outside the checkout. Confirm the handoff and a6ef7ce9ce5 are in your history. Use the supplied Git bundle if necessary. Check the actual refs, open reviews and current CI before acting.

Follow the checkpoint in order. Finish CI, track and integrate the latest release/2026.08 via a fast-forward-only release/xray, complete the Struts comparisons, integrate and finish the operation patches, convert whole features to stateless Spring controllers with services and declared validation, rewrite every page without Java and inline scripts, add request tracing, remove the transitional framework and guessed-write filter, and prove the final design. Preserve the clinical UI and published eForm and API contracts. One canonical handler per verb and path. SCOPE.md is the complete scope and all of it belongs to this PR; nothing is left for a follow-up. External contracts stay whole: put the right implementation beside and keep each proven contract with a thin compatibility adapter. No business endpoints in JSPs. Validate both provinces, the complete browser suite, package lifecycles, concurrency, rights, failures, load and all differences. Get independent non-author reviews, repair and rerun, update the PR and enduring docs, then remove the handover folder. Leave draft only when all gates are verified. Do not merge the PR.

Use multiple agents and detached worktrees. FAKE data only. Never skip or weaken tests. Fix every proven defect you find, also unrelated ones, with tests and registered differences. Run the Playwright checks of each changed page against a server; a syntax check proves nothing. Leave database/, CLAUDE.md, GEMINI.md and .claude/ untouched. No develop, new branches or PRs, force push or history rewriting. Sign off commits. Push only to the specified PR branch after checks. Keep going without routine questions. Report exact revisions, actual results, blockers and anything unchecked.
```
