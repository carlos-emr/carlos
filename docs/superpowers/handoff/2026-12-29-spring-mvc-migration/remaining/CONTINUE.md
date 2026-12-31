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

At the last comparison, `release/xray` was at `34d7cf4b22`. The twelve later commits on `release/2026.08` through `19c603e1d1` include database changes. They have not been integrated. The owner's branch and protected path restrictions still apply.

## Published and verified locally

- [46794c1a99](https://github.com/carlos-emr/carlos/commit/46794c1a99cf2fd73ad02d711e77d05326f37174) repaired the seven reproduced H2 failures at 488432bfa2. Encoded the WorkSafeBC base URL. Strengthened tests of consultation preview links, committed APCache refusals including a role-restricted eForm, and the resolution of a concurrently replaced diagnosis. Passed 685 Java and 122 Node cases. Chromium checked a rendered FAKE WorkSafeBC page at a nonstandard port. [DCO](https://github.com/carlos-emr/carlos/pull/7678#issuecomment-8267837920).
- [aaa2ce5ee0](https://github.com/carlos-emr/carlos/commit/aaa2ce5ee0b335c38491edc472c0137a21a2e697) integrated the first Ontario forms draft with corrections. Both OHIP extraction paths roll back the whole batch when the second read fails. The test showed the first claim remained billed before the repair. Preserved provider scope, bill numbers with leading zeros, refusal reasons and existing transaction tests. Passed 603 related Java and common tests, 19 Ontario Flyway/MariaDB 11.8.8 cases and 165 Node cases. Six Chromium checks used embedded Tomcat, mocked writes, local scripts and a FAKE CSRF response. [DCO](https://github.com/carlos-emr/carlos/pull/7678#issuecomment-8268035651).
- The second archive patch, undoing 14 Ontario fixes, ran ONLY outside the repository. 23 failures plus a blocked route registration, and a separate failure for DEF-153 with only its old alias restored. All 369 selected cases passed on the real branch. Do not apply the undo patch to the PR. Four separate later repairs still need negative controls.
- Both signed pushes passed their local gates. No skipped tests in the selected final runs. Scope inventory ran in inventory-only mode. It does not certify release readiness. Both DCO comments were posted and PR text updated. Neither push changed a protected path.

See [Ontario billing](billing-on.md) for details. The 369 cases overlap the 603 Java cases. Count each once.

## 2. Resume the older document inbox

Read [documents](documents.md), especially the older inbox section, the [access findings](access-findings.md) and the [register](register.md). Repair findings as their components come up. Preserve the existing role boundaries.

### Recover the draft once

The shared checkout had 12 unstaged files, including three new Java sources. They are incomplete and are **outside this commit**. The optional `inbox-WIP.patch` was saved separately against `aaa2ce5ee0`. Check `git status --short` including untracked files. If `git apply --check --reverse inbox-WIP.patch` succeeds, the work is already present. In a clean checkout without these changes, inspect the patch and run `git apply --check inbox-WIP.patch` before applying it once. Reconcile any partial or newer changes by hand.

With only the branch available, extract `documents-older-inbox.patch` from [patches.tar.xz](patches.tar.xz) outside the checkout. Use it as the starting draft and reproduce the corrections below. Do not overlay it on the partial work or reuse archive author metadata.

### Finish the two writes

- The partial draft leaves reads in `DmsInboxManageController`. It moves addition to `DocumentQueueController.addQueue` with the existing `_edoc` write check and a transaction covering the queue and security object. Removal moves to `QueuedDocumentsController.removeFromQueues` with `DocumentQueueService` and `ConfirmedTransaction`. Keep document and patient checks, the locked reread, every queue privilege and the distinction between confirmed and unconfirmed JSON responses.
- **First failure**. Java compiled. `DmsInboxManageControllerUnitTest` passed 75 of 77. Both direct and dispatched duplicate `docid` tests near line 745 got HTTP 200 for values 42 and 43 where 400 was required. Missing ID already fails correctly. A scalar `@RequestParam` loses multiplicity. Validate exactly one original value before calling a service. Retain rejection of padding, nonnumeric values, nonpositive values, overflow and commas. Test both servlet dispatch and direct calls. Run `DmsQueueFilingPersistenceIntegrationTest`, `DocumentQueueJspIntegrationTest`, `Batch6bCharacterizationTest` and other affected cases. These suites have not run against the draft.
- **Callers still need migration**. Four Node tests were changed first. The run below passed 141 of 153. Update `admin/addQueue.jsp` to POST to `/documentManager/InboxManageAddQueue` with only `newQueueName` as business data. Preserve the typed name through a failure. Show success only when `addNewQueue` is true. Preserve admin page and queue write rights. The earlier release also clears the name too soon. Issues #6015 and #6940 concern encoding and Enter respectively. No exact match was found or filed for clearing on failure. Recheck per the handover issue rule.
- Update `documentMetadataSave.js` to POST to `/documentManager/InboxManageRemoveDocumentFromQueues` with one `docid` and the existing CSRF token. Search for all callers, including `scripts/lib/document-metadata-{installed,check}.js` and the Playwright checks for document viewer review actions, document queue identity and GET rejection. Reject unexpected method fields. Preserve token, provider, session and document checks. Review `MutatorActionGetRejectionContractUnitTest` and policy inventories. Refresh generated lists through their tests and inspect every change.

```sh
node --test scripts/{add-queue-encoding,document-metadata-save,document-metadata-installed,document-metadata-check,playwright-navigation-race}.test.js
```

### Finish the reads and continue section 3

The partial `QueuedDocumentsController` contains only the write. Integrate the archived show handler, index and content loader, queued documents view, patient links and callers. Preserve filtered paging, date boundaries, permissions, audit text, locking and external contracts. Verify the existing DEF-066 lab-read check survives. DEF-072 is open. The download and attachment helper and browser renderer differ in author access. Do not broaden or narrow role access.

Continue with the remaining patches, [reviews](review.md), [SonarCloud](sonar.md), remaining controllers, servlets, helpers, writes, declared checks and tracing. Recount the original 24 page controllers and 1,032 page files. Complete the [Struts comparison](../VALIDATION.md) for both provinces before page work. Then complete pages and scripts, Spring Security, transitional removal and every row of [SCOPE.md](../SCOPE.md).

## Verification still needed

The local environment used JDK 25.0.2 and Maven 3.9.12. Maven could not fetch 18 Shibboleth/OpenSAML artifacts. Main and test sources compiled directly with 244 checksum-verified jars from the lock. Retry the normal locked Maven build. Follow HANDOVER section 5 for the common tests and local gates. Do not bypass dependency checks or tests.

The full suite, full browser and Struts comparisons, independent review, packaged firewall, upgrade and rollback, coverage and load proof remain unverified for these changes. Local browser checks used FAKE fixtures and mocked writes. Recheck hosted results and SonarCloud on the latest head.

## Copyable prompt

```text
Continue carlos-emr/carlos draft PR #7678 to completion. Work only on claude/fervent-wozniak-c3t9dk targeting release/xray. I merge. Preserve any local work. Read docs/superpowers/handoff/2026-12-29-spring-mvc-migration/HANDOVER.md first, then remaining/CONTINUE.md in that directory and the referenced material. Follow section 3 in order.

Check the live head and GitHub checks first. The last code commit at handoff was aaa2ce5ee0. The Ontario forms and negative controls for 14 earlier repairs are done. Resume the older document inbox. Preserve the 12 local work-in-progress files if present. Use inbox-WIP.patch only once if supplied and absent from the checkout. Otherwise start from documents-older-inbox.patch in remaining/patches.tar.xz. Fix duplicate docid rejection and migrate the callers first. Keep all assertions.

Compile, run affected and common tests and local gates, then sign off and push each finished part promptly. Run reviews and browser comparisons alongside. Keep the PR in draft and its text and remaining/ accurate. Immediately after every push comment on #7678 on my behalf with "Confirming DCO sign off for all commits at <full SHA>" using the actual SHA. Drive GitHub green and reduce SonarCloud findings. Document any incorrect findings with reasons.

Repair the public findings in remaining/access-findings.md and remaining/register.md as you reach each part. Preserve existing access by role. Use FAKE data only. Never use develop, force push, skip or weaken a test, or edit database/, .github/, CLAUDE.md, GEMINI.md or .claude/. Report everything still unchecked. Do not merge or mark ready.
```
