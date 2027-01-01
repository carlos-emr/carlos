<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# Continuing draft PR #7678 after the Ontario changes

Read [HANDOVER.md](../HANDOVER.md) first. Follow section 3 in order. This note updates the starting point for [the draft PR](https://github.com/carlos-emr/carlos/pull/7678). Only the owner merges. Work on `claude/fervent-wozniak-c3t9dk` targeting `release/xray`.

## 1. Check GitHub again

At 23:58 UTC on 31 December 2026 the last code commit was `aaa2ce5ee0`. GitHub reported 3 successful checks, 24 queued including DCO and 8 skipped by GitHub. The earlier MariaDB run on `488432bfa2` was cancelled. There was no current SonarCloud result. The documentation push will trigger new checks. Look up the live head, read the check runs and annotations, and fix any failures.

```sh
gh api "repos/carlos-emr/carlos/commits/$(git rev-parse HEAD)/check-runs?per_page=100" --paginate --jq '.check_runs[] | [.name,.status,.conclusion,.html_url] | @tsv'
```

At the last comparison (`2027-01-01`), `release/xray` was at `34d7cf4b22` and `release/2026.08` stood at `857a4998ab` (30 commits ahead, including `database/` changes not yet integrated under the protected-path constraint).

## Published and verified locally

- [46794c1a99](https://github.com/carlos-emr/carlos/commit/46794c1a99cf2fd73ad02d711e77d05326f37174) repaired the seven reproduced H2 failures at 488432bfa2. Encoded the WorkSafeBC base URL. Strengthened tests of consultation preview links, committed APCache refusals including a role-restricted eForm, and the resolution of a concurrently replaced diagnosis. Passed 685 Java and 122 Node cases. Chromium checked a rendered FAKE WorkSafeBC page at a nonstandard port. [DCO](https://github.com/carlos-emr/carlos/pull/7678#issuecomment-8267837920).
- [aaa2ce5ee0](https://github.com/carlos-emr/carlos/commit/aaa2ce5ee0b335c38491edc472c0137a21a2e697) integrated the first Ontario forms draft with corrections. Both OHIP extraction paths roll back the whole batch when the second read fails. The test showed the first claim remained billed before the repair. Preserved provider scope, bill numbers with leading zeros, refusal reasons and existing transaction tests. Passed 603 related Java and common tests, 19 Ontario Flyway/MariaDB 11.8.8 cases and 165 Node cases. Six Chromium checks used embedded Tomcat, mocked writes, local scripts and a FAKE CSRF response. [DCO](https://github.com/carlos-emr/carlos/pull/7678#issuecomment-8268035651).
- The second archive patch, undoing 14 Ontario fixes, ran ONLY outside the repository. 23 failures plus a blocked route registration, and a separate failure for DEF-153 with only its old alias restored. All 369 selected cases passed on the real branch. Do not apply the undo patch to the PR. Four separate later repairs still need negative controls.
- **Older document inbox completed (this commit):** retired `DmsInboxManageController.java` (24 -> 23 `@PageController`, 503 -> 506 `@Controller`, `moved-operations.tsv` 743 -> 750 rows, `unfinished-writes.txt` 161 -> 158 rows, `oscarMDS/Search.jsp` dropped from `jsp-raw-scriptlet-baseline.txt`). Added `DocumentInboxController`, `DocumentInboxLoader`, `DocumentInboxSearchForm` (trims patient fields), `QueuedDocumentsController` (`getParameterValues("docid")` single positive id check fixing duplicate `docid` on direct and dispatched calls; `userNo` coalesced to `""`), `QueuedDocumentsLoader` (`LinkedHashMap`), `QueuedDocumentsViewModel`, `InboxPatientLinkController`, `DocumentQueueService` (explicit `TransactionTemplate`), `ConfirmedTransaction`, and `DocumentQueueController#addQueue` (`@RequiresPrivilege(value = "_edoc", level = SecurityInfoManager.WRITE)`). Verified DEF-066 `_lab` read check preserved without adding a new per-patient lock. Fixed `admin/addQueue.jsp` clearing `#newQueueName` / flashing `.alert-success` before confirming `data.addNewQueue === true` and filed issue [#8003](https://github.com/carlos-emr/carlos/issues/8003) against `release/2026.08` (`857a4998ab`).
  - Verified locally (JDK 25.0.5.1, Maven 3.9.15, Chrome headless): `mvn -B -o -T 2 compile` (0 Checkstyle findings, all Enforcer rules passed), `mvn -B -o -T 2 test-compile -Dcheckstyle.skip=true`, 19 Java classes (274 tests, 0 failed, 0 skipped: all 7 affected + all 13 common MVC tests), 171 Node unit tests, 31 `logout-journal-log` tests, 33 `inbox-classic-list-browser-checks.js` Chrome checks, `schema-contract --verify-files`, encoder null-safety (0 violations), integrity scripts, GPL-3 headers, and `release-scope-audit.py --inventory-only` (`unresolvedMainOnlyMigrations: 0`). Independent review: 0 Critical, 0 remaining Important (both minor code catches applied).
- Both earlier signed pushes passed their local gates. No skipped tests in the selected final runs. Scope inventory ran in inventory-only mode. It does not certify release readiness. Neither push changed a protected path.

See [Ontario billing](billing-on.md) and [documents](documents.md) for details. The 369 cases overlap the 603 Java cases. Count each once.

## 2. Next steps in section 3

- Continue with the remaining patches (`unfinished-writes.new-lines.txt`; `security-recording.patch` at Spring Security step), [reviews](review.md), [SonarCloud](sonar.md), remaining 23 `@PageController` classes (12 documents, 5 forms, 3 BC billing, `CaseManagementEntryController`, `ViewDxResearchController`, `Login2Action`), 5 eForm PDF servlets, service-fetching helpers, writes, declared checks and tracing.
- Complete the [Struts comparison](../VALIDATION.md) for both provinces before page work. Then complete pages and scripts (`1,032` files), Spring Security, transitional removal and every row of [SCOPE.md](../SCOPE.md).
- DEF-072 remains open (download/attachment helper vs browser renderer differ in author access).

## Verification still needed

The full Java suite, full browser and Struts comparisons, MariaDB DAO suite, independent review of unreviewed areas listed in [review.md](review.md), packaged firewall, upgrade and rollback, coverage and load proof remain unverified for these changes. Local `inbox-classic-list-browser-checks.js` used FAKE fixtures and mocked server responses. Recheck hosted CI results and SonarCloud on the latest head.

## Copyable prompt

```text
Continue carlos-emr/carlos draft PR #7678 to completion. Work only on claude/fervent-wozniak-c3t9dk targeting release/xray. I merge. Preserve any local work. Read docs/superpowers/handoff/2026-12-29-spring-mvc-migration/HANDOVER.md first, then remaining/CONTINUE.md in that directory and the referenced material. Follow section 3 in order.

Check the live head and GitHub checks first. The last code commit at handoff was aaa2ce5ee0. The Ontario forms and negative controls for 14 earlier repairs are done. Resume the older document inbox. Preserve the 12 local work-in-progress files if present. Use inbox-WIP.patch only once if supplied and absent from the checkout. Otherwise start from documents-older-inbox.patch in remaining/patches.tar.xz. Fix duplicate docid rejection and migrate the callers first. Keep all assertions.

Compile, run affected and common tests and local gates, then sign off and push each finished part promptly. Run reviews and browser comparisons alongside. Keep the PR in draft and its text and remaining/ accurate. Immediately after every push comment on #7678 on my behalf with "Confirming DCO sign off for all commits at <full SHA>" using the actual SHA. Drive GitHub green and reduce SonarCloud findings. Document any incorrect findings with reasons.

Repair the public findings in remaining/access-findings.md and remaining/register.md as you reach each part. Preserve existing access by role. Use FAKE data only. Never use develop, force push, skip or weaken a test, or edit database/, .github/, CLAUDE.md, GEMINI.md or .claude/. Report everything still unchecked. Do not merge or mark ready.
```
