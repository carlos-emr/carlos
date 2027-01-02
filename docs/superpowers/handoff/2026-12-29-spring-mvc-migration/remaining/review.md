<!--
SPDX-FileCopyrightText: 2026 CARLOS Contributors
SPDX-License-Identifier: CC-BY-4.0
-->
# What the last reviews found, and what nobody has read a second time

31 December 2026. Three reviewers read what was joined after `e8ea1d6a0a9`, each a part that somebody else had written. They read code and compared each old operation with its new handler; they built and ran nothing. **All three approved. No critical and no important finding.** What follows is small and not repaired yet, unless it says so.

## To repair (remaining minors from completed second-time reviews)

All 19 Important findings, Chart/eForm/Preview/Fax/Billing/Prevention fixes, `billType_frag.jsp`, `oscarMDS/Search.jsp`, `FieldNoteService` NPE, and all 4 restored test assertion gaps are settled (see below). What remains from the second-time reviews:

- **Chart Note Entry**: remaining Minor items (e.g., `Dnew-chart-62` mismatch on `issueChange`, `sessionFrm` pre-commit mutation, `cancel` raw param/swallowed exception, `changeDiagnosis` null `replacement.getDescription()` & unlocked CPP row).
- **Patient eForms**: remaining 5 pre-existing Minor items.
- **Previews & Uploads**: remaining 8 Minor items (incl. `DocumentDisplayController` null/empty `docfilename`, `PreparedPdfController` `Range`/`IOException`, `Content-Length`/`Content-disposition` parity).
- **Reports, Hub & Billing**: remaining 11 Minor items (incl. `PreventionReportController` raw `asofDate` + `PreventionReporting.jsp:256` POST to GET-only route, `InboxhubPageForm` unbounded `pageSize`, `AdjustBillService` null checks).
- **WCB Boxes, WAF & Document JSPs**: missing date validation on `w_doi`/`w_workdate`/`w_estimatedate`, `w_icd9` clearing asymmetry, 10 `<select>`s dropping unlisted legacy values, `serviceLocation` divergence, negative `adjAmount` `Math.abs`, malformed `</tr>` and missing `<label for>` in `billingTeleplanCorrectionWCB.jsp`; `scripts/waf/check-clinical-policy.py` method/sender drift checks; `scripts/waf/generate-form-prose-exclusions.py:111` regex mirror; `admin/addQueue.jsp:86-88` Enter trap; `incomingDocs.jsp:990` JS escaping; `showDocument.jsp`/`labDisplay.jsp` missing `response.ok` before `.json()`.
- **Minor follow-ups from Phase 3C review**: `EFormImageLibraryService.java:115-125` `NOFOLLOW_LINKS` metadata ordering; `FaxPreparationService.requireReadable` / `FaxSourceService.whyNotToSendEForm` lookup-before-auth ordering; `UserPropertyDAOImpl` `getProp(String)` / `getDemographicProperties(String)` cache guards; `AgeSexReportService` multi-JVM DB lock (currently single-JVM `ReentrantLock`); `PreventionData.getPreventionData(...)` log line pinned by `PreventionPageDataUnitTest:552`.
- **Minor follow-up from Wave 2A review**: `CaseManagementEntryController.leaveSavedChart` keeps pre-existing unencoded query parameters in the billing redirect.

## Older defects still open

None from Wave 2A (`ManageDocument` incoming filing now runs in `IncomingDocumentFilingService` reusing `ConfirmedTransaction`, and `AddEditDocument` document/link/note creation runs in `DocumentCreationService`).

## Settled

- `RxRePrescribeControllerUnitTest`, case 5: the changed fixture hides no change of behaviour. The old test did not look at the directions in this case.
- The two removed addresses (`/servlet/OscarDownload`, the scatter chart): no caller in CARLOS, its sister repositories or 554 eForm archives.
- The commit text of `b40c94121f0` says that the old controller wrote four records without a transaction. It had one.
- `/billing/CA/BC/ViewGenTA` in `frozen.tsv` has no route any more: it was only the inner step after the upload of a remittance, which `POST /billing/CA/BC/TeleplanReportUpload` does now (`Dnew-bc-commn-47`). The three names `form/formmh…print` of WAF rule 1099 are answered through the closed list in `FormViewRoutes`.
- `WEB-INF/jsp/rx/CopyFavorites2.jsp` and `carlosrx/CopyFavorites2.jsp`: bare hidden `<button type="submit" hidden aria-hidden="true" tabindex="-1"></button>` added as first element of `<form>` so Enter safely triggers the reload action instead of `saveFavoriteSharing` without adding inline handlers (verified in headless Chrome).
- `prescript/web/CopyFavoritesController.java`: non-blank `ddl_provider` is preserved after `saveFavoriteSharing`.
- `messenger/pageUtil/MessageListController.java`: one-shot `HttpSession` attribute (synchronized on `WebUtils.getSessionMutex(session)`) replaces the `unchanged` query parameter and clears when zero.
- `billings/ca/bc/wcb/WcbReportForm.java`: `@WholeNumber` on `String duration` defaults `null` to `"1"` and rejects empty, blank, non-numeric, or overflowing `w_duration=` with HTTP 400.
- `eform/service/EFormLibraryService.java` and `EFormEditorController.java`: stored `eform.file_name` is preserved when the editor sends no/empty `formFileName` (release issue [#8006](https://github.com/carlos-emr/carlos/issues/8006)).
- `WEB-INF/jsp/eform/partials/upload.jsp` and `EFormLibraryController.java`: refused/error uploads expose `uploadForm` and repopulate fields with OWASP encoding (`EFormUploadJspIntegrationTest`).
- `eform/web/EFormGroupController.java`: `/eforms/removeFromGroup` rejects `fid <= 0` with HTTP 400.
- `docs/ui-tests/playwright-coverage-plan-2026.08.md:504`: obsolete `ScatterPlotChartServlet` reference removed.
- `schedule/workspace` (`746a14da4` vs `1ad459a1737`): line-by-line comparison confirmed zero behaviour lost.
- WAF rules 1050, 1119, and 1099 (`debian/assets/modsecurity/REQUEST-900-EXCLUSION-RULES-BEFORE-CRS.conf`): rule 1050 comment corrected to `_admin.eform` or `_admin` WRITE; dead rule 1119 removed together with `documentManager/ViewIncomingDocs|` from rule 1099.
- `RxEncounterNoteServiceIntegrationTest`: expanded with real H2 `casemgmt_tmpsave` and revision rollback integration cases.
- WorkSafeBC claim correction optimistic concurrency (`LegacyBillingCorrectionVersion.bcWcbCorrection`, `WcbDao.findForUpdate`, `WcbCorrectionService.openedReport`, `WcbCorrectionConcurrencyIntegrationTest`): 44-field SHA-256 `correctionVersion` checked under pessimistic write locks; stale or missing version returns HTTP 409 (release issue [#8007](https://github.com/carlos-emr/carlos/issues/8007)).
- WorkSafeBC report duplicate submission guard (`FormSubmissionGuard.Scope.WCB_REPORT_ADD`, `WcbReportController`, `WcbReportService.add`, `BillingmasterDAO.saveInTransaction(WCB)` `Propagation.MANDATORY`, `formwcb.jsp`): replays saved outcome on double-click/retry across Save, Save and Close, and Save and Bill in the same transaction as `claim.storageStarted()` (release issue [#8008](https://github.com/carlos-emr/carlos/issues/8008)).
- `WEB-INF/jsp/billing/CA/BC/billingCreated.jsp`: `GOBACKWCB` Go Back link now encodes `demographic_no` and `formId` (default `"0"`).
- Concurrent Rx-to-encounter new-note append (`RxEncounterNoteService.append`): throws `StaleNoteRevisionException` (HTTP 409) when `removeCaptured(draftId) == 0 && source == null`, while preserving newer autosave replacement on serialized revision saves (release issue [#8009](https://github.com/carlos-emr/carlos/issues/8009)).
- **Phase 3C — Chart Note Entry (`6ac0ecd8b80`)**: `CaseManagementIssueDAOImpl.saveAndUpdateCaseIssues` throws `PatientIssuesChangedException` when a detached existing issue was concurrently deleted (no resurrection/merge); `CaseManagementManagerImpl.persistEditorRevision` locks `Appointment` before `Issues` and locks `removedIssue ∪ issuelist` in canonical ascending ID order; `CaseManagementEntryController.ajaxsave` deduplicates repeated issues via `indexOfIssue` and routes `PatientIssuesChangedException` to HTTP 409 + `X-Carlos-Issues-Changed: true`; `ajaxChangeDiagnosis` validates positive numeric `newIssueId` (400); `issueNoteSave` returns 400 on missing `sessionFrm`.
- **Phase 3C — Patient eForms (`e642373fc33`)**: `ApprovedEFormPdfController#addToDocuments` enforces `requirePatientAndRole` before consuming approval tokens; `EFormPreviewController` deletes temp PDFs in `finally`, checks lockout before `eForms.find`, enforces `SavedEFormAccess.requireRole`, and rejects non-`POST` requests carrying `renderApproval` with 405; `EFormAttachmentController#attach` aligns `@RequiresPrivilege` to `_eform:w` (matching `DocumentAttachmentManagerImpl.attachToEForm`, confirmed no shipped role has `_eform:u` without `_eform:w`) and `page-routes.tsv:873` updated; `EFormAttachmentService.replace` verifies `demographicNo` before `SavedEFormAccess.requireRole`; `EFormOpenerLinks` synchronizes `results`/`answer` on `WebUtils.getSessionMutex(session)` (Javadoc updated); `FieldNoteService.select` ignores `null` inputs/elements.
- **Phase 3C — Previews & Uploads (`eb8a7243cf8`)**: `AttachmentPreviewController` checks `requirePatientRecord` before `EDocUtil.getEDocFromDocId` and `labPatients.findByLabNoAndLabType`; `RxPrescriptionQrController` sets `Cache-Control: no-store`; `UserPropertyDAO.getPropUncached` + `DocumentUploadPreferencesService.store` avoid stale cached reads under provider lock; `DocumentUploadService` rejects malformed/non-positive `queueId`, bounds `source` to 60 code points, enforces `%PDF-` magic bytes on `.pdf` uploads, normalizes dangerous/CRLF/malformed client MIME types, and downgrades non-`.pdf` uploads claiming `application/pdf` with non-PDF bytes to `application/octet-stream`.
- **Phase 3C — Reports, Billing, Fax, Prevention & JSPs**: `FaxSourceService.requireSendable` re-checks `_eform:r` and patient record access for `EFORM`; `FaxPreparationService.requireReadable` checks `isAllowedAccessToPatientRecord` and `ready` discards temp PDFs on failure; `SelectedBillsForm.claims()` sorts numerically by `(invoice, claim)`; `AgeSexReportService.rebuild()` serializes rebuilds via `ReentrantLock` across the full `TransactionTemplate` boundary (single constructor, fails fast on unsynchronized outer tx); `AdjustBillService.archive` flushes before `createBillingHistoryArchive`; `DocumentFaxValidator` aligns `DOCUMENT_DIR` resolution with `FaxSourceService`; `PreventionData.logUnreadable`, `PreventionPrintController`, and `PreventionReportController` no longer log `demographicNo`; `billType_frag.jsp` guards `typeof toggleWCB === 'function'`; `oscarMDS/Search.jsp` removes stray `<td>` and premature `</label>`.
- **Phase 3C — Restored dropped tests & SonarCloud**: restored `StoredFileDownloadUnitTest`, `AddEFormControllerFaxRedirectTest` (5 tests), `EFormUploadFilenameValidationUnitTest`, and `BcBillingProvinceGuardUnitTest`; settled `StandardControllerUnitTest` (`S5841`), `ProgramReportController` (`S8688`), `FormProseWafExclusionRegressionTest` and `PageServletTomcatIntegrationTest` (`S5852`/`S5998`).

## Second-time reviews status

Completed on 1 January 2027 (read-only audits, 0 Critical findings):

1. Saving a chart note (`6ac0ecd8b80`): complete — 3 Important, 9 Minor queued.
2. Patient eForms (`e642373fc33`): complete — 4 Important, 1 regression + 5 Minor queued.
3. Previews, attachments and upload routing (`eb8a7243cf8`): complete — 6 Important, 8 Minor queued; 22-endpoint header parity table recorded.
4. Reports, registry windows, prevention, schedule workspace, Inbox Hub, Adjust Bill and Bill Status (`b61468f6f89`, `f6fecb5384f`, `8709e45a8cc`, schedule/fax): complete — 6 Important, 11 Minor queued.
5. WCB boxes (`billingTeleplanCorrectionWCB.jsp:102-520`), `scripts/waf/check-clinical-policy.py`, deleted tests since `e8ea1d6a0a9`, and document JSPs: complete — findings queued above.
6. Changed browser checks against live Struts vs Spring servers: still pending (§3.8 / §3.9).
