<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# What is still to be done on #7678

Read the [continuation notes](CONTINUE.md) after HANDOVER.md for results through `aaa2ce5ee0` and the older inbox draft. The inventory below dates from 31 December 2026, 22:00 UTC, code at `432b1b74b98`. Written for somebody who was not here. **[HANDOVER.md](../HANDOVER.md) comes first**: it has the owner's rules, the way of working and the state of GitHub. This page says more about each step. The scope is [SCOPE.md](../SCOPE.md), the rules are in [rules.md](../rules.md), and [web-pages.md](../../../../web-pages.md) and [mvc.md](../../../../architecture/mvc.md) say how the code must look.

**What you need to know first:** on the owner's word finished work is pushed first and checked afterwards. So the last parts were compiled and tested with their own classes and the tests over all pages, and not every part has been read a second time. [review.md](review.md) names what the readers found and what nobody has read. The complete Java suite runs on GitHub: read its result before you build on this.

## 31 December 2026, after 46794c1a99

The first push fixed the seven H2 cases locally and restarted CI. GitHub cancelled the preceding MariaDB run before it finished. [Ontario billing](billing-on.md) records the forms and OHIP transaction changes and the negative controls for the fourteen earlier repairs. The next archived change is the older document inbox. Read the current GitHub checks before taking up the next part.

## 31 December 2026, after 488432bfa2

The H2 job failed seven cases. Its aggregate check also failed. All seven reproduced locally. The WorkSafeBC correction page now encodes its context path in the base URL. The tests cover the rendered base, complete encoded consultation preview links, committed APCache refusals including a role-restricted form, and a replacement diagnosis retaining its own resolution. No role rule changed.

The four affected classes passed 46 cases on H2 and in the web tests. Another 160 cross-page, 196 related controller and JSP, 283 chart and 122 Node cases passed. Chromium checked the base and both form destinations at a nonstandard port on a locally rendered FAKE claim. The packaged firewall, the Struts comparison and the complete suites remain open. All main and test sources compiled with JDK 25 directly. Maven could not retrieve the Shibboleth and OpenSAML dependencies, so that integration remains unchecked.

The target still points to `34d7cf4b22`. The observed `release/2026.08` head `19c603e1d1` had 12 further commits including database changes. They have not been joined here. Check the latest GitHub results before moving on.

## The parts

| Part | On the branch | Its own tests | Review | What is left |
|---|---|---|---|---|
| Chart: notes, encounter, measurements, consultations, form pages | yes; the note entry is still one class for each request, five form classes in the old form | each class green once | four readers; **the note entry nobody** | [chart.md](chart.md) |
| Prescriptions, allergies, ticklers, preventions, phone review | yes, every class | 168 classes, 6,227 tests | four readers, the last commits one | [rx.md](rx.md) |
| Messenger, chart attachments, five old servlets | yes | 91 classes, 1,425 tests | one reader | [messenger-servlets.md](messenger-servlets.md) |
| Administration, preferences, schedule, appointments | yes, every class | each class green once | four readers; the last commits of the schedule nobody | [admin.md](admin.md) |
| Demographics, reports, dashboards, diagnosis registry | yes, without `ViewDxResearchController` | 87 classes, 1,551 tests, 6 repaired | one reader; the last commit nobody | [demographic.md](demographic.md) |
| Sign-in pages, ONE ID, MCEDT, HRM, OLIS, SMART, eReferral, DHDR | yes, without `Login2Action`, which goes with Spring Security | 3,376 tests once, 4 red and repaired | first set twice, second set once | [integration.md](integration.md) |
| BC billing, contacts, clinic, flowsheet settings | yes, without the bill itself (3 classes) | each class green once | one to three readers; Adjust Bill nobody | [bc-common.md](bc-common.md) |
| Ontario billing | yes, every class | 210 tests of the last commit green | three readers, last commit one | [billing-on.md](billing-on.md) |
| Documents, fax, e-mail, laboratory | yes, without 13 classes of the documents | each class green once | one reader; previews, attachments, Inbox Hub and the fax page of a document nobody | [documents.md](documents.md) |
| eForms | yes, without the five servlets of the PDF | 59 classes, 1,025 tests | the library one reader, **the eForms of a patient nobody** | [eform.md](eform.md) |
| Declared checks, request numbers, writes in one transaction | the common parts, and some modules | 59 classes, 2,295 tests | approved | [common-parts.md](common-parts.md) |
| Standard for pages without Java, tools, three pages | the standard, the checking tools and the first pages | 89 classes, 1,683 tests | once, repairs not | [pages.md](pages.md) |
| SonarCloud | the 15 findings that held the gate | 120 tests | no | [sonar.md](sonar.md) |
| Spring Security's web part | designed, nothing built | - | the design twice | [spring-security.md](spring-security.md), [spring-security-design.md](spring-security-design.md), [spring-security-recording.md](spring-security-recording.md) |
| Access and security | many repaired, the open ones listed | - | - | [access-findings.md](access-findings.md), [register.md](register.md) with all findings by number, [work-log.md](work-log.md) |

Unfinished work is in `patches.tar.xz` (`tar -xJf patches.tar.xz -C <directory outside the clone>`): `patches/` and, in `tools/`, the scripts used here for joining, testing and the checks before a push. Each note says to which commit its patch applies. A patch need not compile.

## What to do, in this order

1. **Get GitHub green on the head.** "DCO Sign-Off" needs the confirmation right after each push (five merge commits without sign-off: bf12c8f1de5, f30562bb3b4, 6c975dd68e3, 0622cf524a3, 15e33c429fe; on the owner's instruction of 31 December the confirmation is posted after every push: a comment with the line `Confirming DCO sign off for all commits at <full head commit>`). Sign off merges as well (`git merge --signoff`). Everything else that is red comes from here. `PageControllerWiringUnitTest` asks for every service as well since 31 December: a pushed commit had compiled and passed its tests, and the server did not start because two beans fitted one argument.
2. **SonarCloud.** The owner: "we need to keep clearing sonarcloud unless it is wrong". The gate first (reliability B or better on new code), then what is left by severity. Findings that are wrong stay as they are in the code and are listed with the reason in [sonar.md](sonar.md), so that the owner can mark them there.
3. **Follow the release.** `34d7cf4b228` of `release/2026.08` is in, with #7932, #7945, #7946 and #7949. When it moves: first move `release/xray` forward to its exact commit, never forced, then merge it here. A repair in a class that this branch has replaced has to be carried over by hand, with its test.
4. **Finish the open points of the modules**, faults first. The notes name them, the most important first.
5. **Convert the rest of the old form.** `git grep -l "^@PageController" -- src/main/java` lists 23 classes; 506 have the finished form:
   - documents, 12: `AddEditDocument`, `AddEditHtml`, `AnnotateDocument`, `CombinePDF`, `DocumentDelete`, `DocumentRefile`, `DocumentTextBoxes`, `DocumentUndelete`, `RemoveUnavailableHrm`, `SaveAnnotatedDocument`, `StoredDocumentPageMutation`, `SaveSignatureUpload` (`DmsInboxManage` is finished; see [documents.md](documents.md));
   - forms, 5: `FrmController`, `FrmFormController`, `FrmBCAR2020Controller`, `FormForwardNamedController`, `BpmhFormRetrieveController` ([eform.md](eform.md), point 4);
   - the bill of British Columbia, 3: `BillingBCSetup`, `BillingCreateBilling`, `BillingSaveBilling` ([bc-common.md](bc-common.md), "The bill: what to keep");
   - one each: `CaseManagementEntryController` ([chart.md](chart.md), point 1), `ViewDxResearchController` ([demographic.md](demographic.md), point 4), `Login2Action` (with step 5 of Spring Security).

   Then the last five of the 17 old servlets, all for the PDF of an eForm ([eform.md](eform.md), point 3; the terminal servlet of the FHIR protocol stays), and the helper classes that fetch their own services (SCOPE rows 10 and 11).
6. **Declared checks, tracing, writes only in services**: [common-parts.md](common-parts.md) lists class by class what each module still has to do (`unfinished-writes.txt` now has `133` entries; `ManagedFlowsheetLoader.load` and `FlowsheetDefinitionService.copyOf` wait for `MeasurementTemplateFlowSheetConfig`).
7. **Compare with the Struts version again**, both provinces, on the converted controllers and before pages are rewritten ([VALIDATION.md](../VALIDATION.md)). The first comparison covered 5 of 30 Ontario groups; the other 25, the checks of D164 and all of British Columbia are open.
8. **Rewrite the pages**: about 1,032 files in 123 portions, [pages.md](pages.md) and [page-portions.tsv](page-portions.tsv).
9. **Spring Security's web part** in five steps, each proven alone ([design](spring-security-design.md)): the chain carries today's filters, headers, sessions and sign-out, forged requests, and last sign-in with second factor and ONE ID. Record today's behaviour before any code changes. The order in detail, with the rules and what must not change: [spring-security.md](spring-security.md).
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

Filed on 31 December / 1 January for faults that `release/2026.08` has as well and that are repaired on this branch: #7950 ("Unbill" can delete a bill of another patient), #7951 (group appointments show a booked provider as free), #7952 (BC bills with the wrong fee), #7953 (chronic disease reports), #7954 (alternating weeks), #8003 (Add New Queue clears typed name and flashes success before confirming `addNewQueue`). Earlier ones: #7900, #7914, #7915, #7926, #7940, #7941, #7947, #7948.

## For the owner

- The DCO comment on the final head.
- Patches for `.github/`, which stays closed to Claude: `patches/owner-*.patch` in `patches.tar.xz` (CodeQL model, SpotBugs exclusions of classes that got new names).
- The questions in the text of the pull request, and the questions about access in [access-findings.md](access-findings.md).
- Findings of SonarCloud that are wrong: [sonar.md](sonar.md).
