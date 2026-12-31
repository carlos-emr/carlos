<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# What is still to be done on #7678

State of 31 December 2026, 20:48 UTC, branch at 061e6d0debe. Written for somebody who was not here. The scope is [SCOPE.md](../SCOPE.md), the rules are in [rules.md](../rules.md), and [web-pages.md](../../../../web-pages.md) and [mvc.md](../../../../architecture/mvc.md) say how the code must look.

**What you need to know first:** the owner decided on 31 December that finished work is pushed first and checked afterwards, and then that everything has to land with notes before the usage runs out. So the last joins on this branch were compiled and tested with the start-up and list tests only. The complete Java suite runs on GitHub. Read its result before you build on this.

## The parts

| Part | On the branch | Its own tests | Review | What is left |
|---|---|---|---|---|
| Chart: notes, encounter, measurements, consultations, form pages | yes, without the note entry itself (`CaseManagementEntryController`, one class) | each class green once | four readers, later commits one | [chart.md](chart.md) |
| Prescriptions, allergies, messenger, ticklers, preventions, phone review | yes, without 13 classes of the prescriptions and 28 of the eForms | each class green once | four readers, later commits one | [rx.md](rx.md) |
| Administration, preferences, schedule | yes, without the 4 classes that add and change an appointment | each class green once | four readers, later commits one; the last commits of the schedule not yet | [admin.md](admin.md) |
| Demographics, reports, dashboards, diagnosis registry | yes, with waiting lists, registration and master record; without 10 classes of reports and the diagnosis registry | each class green once | one reader | [demographic.md](demographic.md) |
| Sign-in pages, ONE ID, MCEDT, HRM, OLIS, SMART, eReferral, DHDR | yes | 3,376 tests once, 4 red and repaired | first set twice, second set once | [integration.md](integration.md) |
| BC billing, contacts, clinic, flowsheet settings, messenger | yes, without 7 classes of the BC bill flow | each class green once | one to three readers | [bc-common.md](bc-common.md), [messenger-servlets.md](messenger-servlets.md) |
| Ontario billing | yes, every class | 210 tests of the last commit green | three readers, last commit one | [billing-on.md](billing-on.md) |
| Documents, fax, e-mail, laboratory | yes, without 18 classes of the documents | each class green once | one reader; the fax page of a document not yet | [documents.md](documents.md) |
| Declared checks, request numbers, writes in one transaction | yes | 59 classes, 2,295 tests | approved | [common-parts.md](common-parts.md) |
| Standard for pages without Java, tools, three pages | yes: the standard, the checking tools and the first pages | 89 classes, 1,683 tests | once, repairs not | [pages.md](pages.md) |
| SonarCloud | the 15 findings that held the gate | 120 tests | no | [sonar.md](sonar.md) |
| Spring Security's web part | not begun | - | - | [spring-security.md](spring-security.md) |

Unfinished work is in `patches.tar.xz` (`tar -xJf patches.tar.xz -C <directory outside the clone>`): `patches/` and, in `tools/`, the scripts used here for joining, testing and the checks before a push. Each note says to which commit its patch applies. A patch need not compile.

## What to do, in this order

1. **Get GitHub green on the head.** Known and explained: only DCO (five merge commits without sign-off: bf12c8f1de5, f30562bb3b4, 6c975dd68e3, 0622cf524a3, 15e33c429fe; on the owner's instruction of 31 December the confirmation is posted after every push: a comment with the line `Confirming DCO sign off for all commits at <full head commit>`). Sign off merges as well (`git merge --signoff`). Everything else that is red comes from here. `PageControllerWiringUnitTest` asks for every service as well since 31 December: a pushed commit had compiled and passed its tests, and the server did not start because two beans fitted one argument.
2. **SonarCloud.** The owner: "we need to keep clearing sonarcloud unless it is wrong". The gate first (reliability B or better on new code), then what is left by severity. Findings that are wrong stay as they are in the code and are listed with the reason in [sonar.md](sonar.md), so that the owner can mark them there.
3. **Follow the release.** `34d7cf4b228` of `release/2026.08` is in, with #7932, #7945, #7946 and #7949. When it moves: first move `release/xray` forward to its exact commit, never forced, then merge it here. A repair in a class that this branch has replaced has to be carried over by hand, with its test.
4. **Finish the open points of the modules**, faults first. The notes name them, the most important first.
5. **Convert the rest of the old form.** `git grep -l "^@PageController" -- src/main/java` lists the 90 classes; 448 have the finished form. Then the 12 old servlets that are left in `web.xml` (forms, prescriptions and eForms as PDF, `OscarDownload`, the scatter chart, the two that send pictures and contents, four that serve an eForm while it is printed, and the SMART terminal) and the helper classes that fetch their own services (SCOPE rows 10 and 11). [documents.md](documents.md) and [integration.md](integration.md) have started on them.
6. **Declared checks, tracing, writes only in services**: [common-parts.md](common-parts.md) lists class by class what each module still has to do.
7. **Compare with the Struts version again**, both provinces, on the converted controllers and before pages are rewritten ([VALIDATION.md](../VALIDATION.md)). 25 of the 30 Ontario groups and the checks of D164 are open.
8. **Rewrite the pages**: 1,093 files in 123 portions, [pages.md](pages.md) and [page-portions.tsv](page-portions.tsv).
9. **Spring Security's web part** in five steps, each proven alone: the chain carries today's filters, headers, sessions and sign-out, forged requests, and last sign-in with second factor and ONE ID. Record today's behaviour before any code changes. The order in detail, with the rules and what must not change: [spring-security.md](spring-security.md).
10. **Take the transitional form out**: `@PageController`, `PageSupport`, `@Outcome`, `HttpMethodGuardFilter` (last patch `filter-out` in `work.tar.xz`), then the names in `app/mvc`.
11. **The complete proof**: both provinces, all browser checks (1,154) on both versions, upgrade and way back, load, coverage records of about 939 renamed classes, `release-2026.08-node-cases.json` made anew, documents, an independent review of the whole. Then this folder goes and the pull request leaves draft. The owner merges.

## Every push

- Only to `claude/fervent-wozniak-c3t9dk`, never forced, nothing from `develop`, no history rewritten. `database/`, `.github/`, `CLAUDE.md`, `GEMINI.md` and `.claude/` stay closed. FAKE data only. Commits signed off.
- After each join write the lists anew and **read the difference**: `page-routes.tsv` (`-Dcarlos.updateRouteSnapshot=true`), `page-data.tsv`, the raw output baseline, `persistence-ownership.tsv`, the CDS review hashes. Joining loses GET rows in `page-routes.tsv`.
- Run `python3 scripts/ci/release-scope-audit.py --inventory-only --output <file>`: `release-2026.08-verification.json` must not name a test that is gone. That was red on GitHub once, and again in the last join.
- Run the secret scan (`gitleaks`, version and options as in `.github/workflows/secret-scan.yml`) over the new commits, and let Semgrep's parser read every changed script (`semgrep-core -lang js -dump_ast <file>`, `tools/jsparse.sh`): it gives up at `/<!--` in an expression. Both were red on GitHub after the push of 31 December, for no real fault.
- A form that got a write address of its own must not send it when somebody presses Enter: [enter-key.md](enter-key.md).
- A new address needs its row in the firewall tables, the method guard (while it exists) and, for a write, the list of `MutatorActionGetRejectionContractUnitTest`.

## Browser checks

[browser-suite.md](browser-suite.md): how a session of its own runs all browser checks and compares failures with Struts.

[browser.md](browser.md): what ran, what failed and why, what has not run. Every changed page still needs its checks on a running server; hosted CI runs only a small part of them.

## Issues on the release

Filed on 31 December for faults that `release/2026.08` has as well and that are repaired on this branch: #7950 ("Unbill" can delete a bill of another patient), #7951 (group appointments show a booked provider as free), #7952 (BC bills with the wrong fee), #7953 (chronic disease reports), #7954 (alternating weeks). Earlier ones: #7900, #7914, #7915, #7926, #7940, #7941, #7947, #7948.

## For the owner

- The DCO comment on the final head.
- Patches for `.github/`, which stays closed to Claude: `patches/owner-*.patch` in `patches.tar.xz` (CodeQL model, SpotBugs exclusions of classes that got new names).
- The questions in the text of the pull request, and the findings about access that were told to the owner directly and are not written down here.
- Findings of SonarCloud that are wrong: [sonar.md](sonar.md).
