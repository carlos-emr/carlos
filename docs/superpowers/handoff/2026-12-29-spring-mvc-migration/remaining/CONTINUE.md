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

At the last comparison (`2027-01-01`), `release/xray` was at `34d7cf4b22` and `release/2026.08` stood at `98488d1d41` (includes `database/` changes not yet integrated under the protected-path constraint).

## Published and verified locally

- [46794c1a99](https://github.com/carlos-emr/carlos/commit/46794c1a99cf2fd73ad02d711e77d05326f37174) repaired the seven reproduced H2 failures at 488432bfa2. Encoded the WorkSafeBC base URL. Strengthened tests of consultation preview links, committed APCache refusals including a role-restricted eForm, and the resolution of a concurrently replaced diagnosis. Passed 685 Java and 122 Node cases. Chromium checked a rendered FAKE WorkSafeBC page at a nonstandard port. [DCO](https://github.com/carlos-emr/carlos/pull/7678#issuecomment-8267837920).
- [aaa2ce5ee0](https://github.com/carlos-emr/carlos/commit/aaa2ce5ee0b335c38491edc472c0137a21a2e697) integrated the first Ontario forms draft with corrections. Both OHIP extraction paths roll back the whole batch when the second read fails. The test showed the first claim remained billed before the repair. Preserved provider scope, bill numbers with leading zeros, refusal reasons and existing transaction tests. Passed 603 related Java and common tests, 19 Ontario Flyway/MariaDB 11.8.8 cases and 165 Node cases. Six Chromium checks used embedded Tomcat, mocked writes, local scripts and a FAKE CSRF response. [DCO](https://github.com/carlos-emr/carlos/pull/7678#issuecomment-8268035651).
- [6574dcbc4f](https://github.com/carlos-emr/carlos/commit/6574dcbc4fac9e1f0a95ac3250b1ad7d1c973a6c) completed the older document inbox: retired `DmsInboxManageController.java` (24 -> 23 `@PageController`, 503 -> 506 `@Controller`, `moved-operations.tsv` 743 -> 750 rows, `unfinished-writes.txt` 161 -> 158 rows, `oscarMDS/Search.jsp` dropped from `jsp-raw-scriptlet-baseline.txt`). Added `DocumentInboxController`, `DocumentInboxLoader`, `DocumentInboxSearchForm`, `QueuedDocumentsController` (rejects duplicate `docid` on direct and dispatched calls), `QueuedDocumentsLoader`, `QueuedDocumentsViewModel`, `InboxPatientLinkController`, `DocumentQueueService`, `ConfirmedTransaction`, and `DocumentQueueController#addQueue` (`_edoc` write). Preserved DEF-066 `_lab` read check without adding a new per-patient lock. Fixed `admin/addQueue.jsp` premature clear/success and filed [#8003](https://github.com/carlos-emr/carlos/issues/8003) against `release/2026.08` (`857a4998ab`). [DCO](https://github.com/carlos-emr/carlos/pull/7678#issuecomment-8269355727).
- [b7f599155e](https://github.com/carlos-emr/carlos/commit/b7f599155e53f1be8aa9613d05997806dfd1ec05) shortened `src/test/resources/mvc/unfinished-writes.txt` from `158` to `133` rows (`-25`, `0` added, `0` `no proxy`). Added `@Transactional` / `TransactionTemplate` boundaries and extracted `MeasurementEntryPersister`, `MeasurementMapService`, and `StoredDocumentLifecycleService` (`test-context-full.xml`), documenting 5 multi-step boundaries in `ControllerWritesUnitTest.IN_STEPS`. Deferred `ManagedFlowsheetLoader.load` and `FlowsheetDefinitionService.copyOf` to §3.6 (`MeasurementTemplateFlowSheetConfig`). [DCO](https://github.com/carlos-emr/carlos/pull/7678#issuecomment-8269712266).
- **Phase 3A+B review repairs and older defects (this commit):** settled all 11 small findings and 4 of 5 older defects from [review.md](review.md), updated [enter-key.md](enter-key.md), and recorded completion of all 5 second-time reviews + supplemental audits (0 Critical, 19 Important queued for the next batch).
  - Rx & Messenger: bare hidden submit `<button>` Enter guard in `rx/CopyFavorites2.jsp` and `carlosrx/CopyFavorites2.jsp` (no inline handlers; verified in headless Chrome); `CopyFavoritesController` preserves non-blank `ddl_provider` after `saveFavoriteSharing`; `MessageListController` stores one-shot `unchanged` notice in `HttpSession` (synchronized on `WebUtils.getSessionMutex(session)`); `RxEncounterNoteService.append` throws `StaleNoteRevisionException` (HTTP 409) when `removeCaptured(draftId) == 0 && source == null` while preserving newer autosave replacement on revision saves, plus H2 `casemgmt_tmpsave` rollback integration tests.
  - eForm, WAF & Docs: `EFormLibraryService`/`EFormEditorController` preserve stored `eform.file_name` when `formFileName` is omitted/empty; `EFormLibraryController` and `eform/partials/upload.jsp` repopulate refused/error fields with OWASP encoding (`EFormUploadJspIntegrationTest`); `EFormGroupController#removeFromGroup` rejects `fid <= 0` with HTTP 400; removed obsolete `ScatterPlotChartServlet` from `playwright-coverage-plan-2026.08.md`; fixed WAF rule `1050` comment and removed dead rule `1119` plus `documentManager/ViewIncomingDocs|` from rule `1099`; confirmed `schedule/workspace` (`746a14da4` vs `1ad459a1737`) lost zero behaviour.
  - WorkSafeBC: `@WholeNumber` on `WcbReportForm.duration` rejects empty/blank/non-numeric/overflowing `w_duration=` with HTTP 400; 44-field SHA-256 `LegacyBillingCorrectionVersion.bcWcbCorrection` checked under pessimistic locks (`WcbDao.findForUpdate`, `WcbCorrectionService.openedReport`, `WcbCorrectionConcurrencyIntegrationTest`); `FormSubmissionGuard.Scope.WCB_REPORT_ADD` in `WcbReportController`/`WcbReportService.add`/`formwcb.jsp` using `BillingmasterDAO.saveInTransaction(WCB)` (`Propagation.MANDATORY`, keeping legacy `save(WCB)` on `REQUIRES_NEW`); fixed `GOBACKWCB` link encoding in `billingCreated.jsp`.
  - Updated MVC snapshots (`page-routes.tsv`, `page-data.tsv`) and lowered `src/test/resources/policy/unfinished-pages.tsv` (`oscarMDS/Page.jsp` inline `1 -> 0`, `oscarMDS/Search.jsp` java `13 -> 10`).
  - Filed 4 FAKE-data issues against `release/2026.08` (`98488d1d41`): [#8006](https://github.com/carlos-emr/carlos/issues/8006) (eForm `file_name`), [#8007](https://github.com/carlos-emr/carlos/issues/8007) (WCB correction concurrency), [#8008](https://github.com/carlos-emr/carlos/issues/8008) (WCB report double-click), [#8009](https://github.com/carlos-emr/carlos/issues/8009) (Rx-to-encounter concurrent new-note append).
  - Verified locally (JDK 25, Maven, Chrome headless): incremental `javac` clean; 18-class Surefire batch (`817` tests: `815` passed, `2` fixed) followed by 6-class re-run (`320/320` passed, `0` failures, `0` errors, `0` skipped); Checkstyle XML `0` errors; WAF self-test `24/24` OK; `relicense_gpl3_headers.py --check`, `schema-contract.py --verify-files`, encoder null-safety (`0` violations), `release-scope-audit.py --inventory-only` (`unresolvedMainOnlyMigrations: 0`), and `PROTECTED_PATHS_CLEAN`; headless Chrome confirmed `CopyFavorites2.jsp` Enter submits `copyFavorite` and button submits `saveFavoriteSharing`.
- All signed pushes passed their local gates. No skipped tests in the selected final runs. Scope inventory ran in inventory-only mode. It does not certify release readiness. No push changed a protected path.

See [Ontario billing](billing-on.md) and [documents](documents.md) for details. Overlapping test runs should be counted once per case.

## 2. Next steps in section 3

- Repair the 19 Important findings (+ WCB JSP, `oscarMDS/Search.jsp`, `FieldNoteService` NPE, and 4 dropped test assertion gaps) from the completed second-time reviews in [review.md](review.md), in parallel with [SonarCloud](sonar.md) (§3.4) once CI finishes a green Java suite.
- Convert the remaining 23 `@PageController` classes (22 non-login in 2 parallel waves: 11 document/signature/dx-research classes, then `AddEditDocument`/`AddEditHtml`, 5 forms, 3 BC billing clearing `controllers-used-by-controllers.txt` `2 -> 0`, and `CaseManagementEntryController` split; `Login2Action` waits for §3.10), plus `ManageDocumentController`'s 4 write endpoints, 5 eForm PDF servlets + `FrmPDFServlet` + `ImageRenderingServlet`, service-fetching helpers (`330`), remaining writes (`133`, including filing an incoming document atomically), declared checks and tracing (`security-recording.patch` waits for §3.10 Spring Security).
- Complete the [Struts comparison](../VALIDATION.md) for both provinces before page work. Then complete pages and scripts (`1,032` files), Spring Security, transitional removal and every row of [SCOPE.md](../SCOPE.md).
- DEF-072 remains open (download/attachment helper vs browser renderer differ in author access).

## Verification still needed

The full Java suite, full browser and Struts comparisons, MariaDB DAO suite, packaged firewall, upgrade and rollback, coverage and load proof remain unverified for these changes. Local browser checks used FAKE fixtures and mocked server responses. Recheck hosted CI results and SonarCloud on the latest head.

## Copyable prompt

```text
Continue carlos-emr/carlos draft PR #7678 to completion. Work only on claude/fervent-wozniak-c3t9dk targeting release/xray. I merge. Preserve any local work. Read docs/superpowers/handoff/2026-12-29-spring-mvc-migration/HANDOVER.md first, then remaining/CONTINUE.md in that directory and the referenced material. Follow section 3 in order.

Check the live head and GitHub checks first. The last code commit at handoff was aaa2ce5ee0. The Ontario forms and negative controls for 14 earlier repairs are done. Resume the older document inbox. Preserve the 12 local work-in-progress files if present. Use inbox-WIP.patch only once if supplied and absent from the checkout. Otherwise start from documents-older-inbox.patch in remaining/patches.tar.xz. Fix duplicate docid rejection and migrate the callers first. Keep all assertions.

Compile, run affected and common tests and local gates, then sign off and push each finished part promptly. Run reviews and browser comparisons alongside. Keep the PR in draft and its text and remaining/ accurate. Immediately after every push comment on #7678 on my behalf with "Confirming DCO sign off for all commits at <full SHA>" using the actual SHA. Drive GitHub green and reduce SonarCloud findings. Document any incorrect findings with reasons.

Repair the public findings in remaining/access-findings.md and remaining/register.md as you reach each part. Preserve existing access by role. Use FAKE data only. Never use develop, force push, skip or weaken a test, or edit database/, .github/, CLAUDE.md, GEMINI.md or .claude/. Report everything still unchecked. Do not merge or mark ready.
```
